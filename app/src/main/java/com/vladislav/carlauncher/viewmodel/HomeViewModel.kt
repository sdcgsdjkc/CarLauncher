package com.vladislav.carlauncher.viewmodel

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.Application
import android.app.Instrumentation
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.appwidget.AppWidgetHostView
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.view.KeyEvent
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.app.NotificationCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.vladislav.carlauncher.CarNotificationListener
import com.vladislav.carlauncher.FytMusicService
import com.vladislav.carlauncher.data.AppInfo
import com.vladislav.carlauncher.data.AppRepository
import com.vladislav.carlauncher.data.BleThermometer
import com.vladislav.carlauncher.data.BleThermometerManager
import com.vladislav.carlauncher.data.DebugLog
import com.vladislav.carlauncher.data.FytMcuBridge
import com.vladislav.carlauncher.data.StarlineRepository
import com.vladislav.carlauncher.data.StarlineState
import com.vladislav.carlauncher.data.HaState
import com.vladislav.carlauncher.data.HomeAssistantRepository
import com.vladislav.carlauncher.data.FytMediaBridge
import com.vladislav.carlauncher.data.HomeWidgetConfig
import com.vladislav.carlauncher.data.Obd2Data
import com.vladislav.carlauncher.data.Obd2Repository
import com.vladislav.carlauncher.data.Obd2State
import com.vladislav.carlauncher.data.WeatherInfo
import com.vladislav.carlauncher.data.WeatherRepository
import com.vladislav.carlauncher.ui.VolumeOverlay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import org.json.JSONArray
import org.json.JSONObject

class HomeViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = AppRepository(application)
    private val weatherRepo = WeatherRepository()
    private val obdRepo = Obd2Repository()
    private val bleManager = BleThermometerManager(application)
    private val prefs: SharedPreferences = application.getSharedPreferences("launcher", 0)

    private val connectivityManager =
        application.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val wifiCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            _wifiConnected.value = true
        }

        override fun onLost(network: Network) {
            _wifiConnected.value = false
        }
    }

    private val _internetOnline = MutableStateFlow(false)
    val internetOnline: StateFlow<Boolean> = _internetOnline.asStateFlow()

    private val _onCellular = MutableStateFlow(false)
    val onCellular: StateFlow<Boolean> = _onCellular.asStateFlow()

    private val defaultNetCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            val online = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            val wasOnline = _internetOnline.value
            _internetOnline.value = online
            _onCellular.value = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
            if (online && !wasOnline && _weatherInfo.value == null) {
                lastWeatherFetchMs.set(0L)
            }
        }

        override fun onLost(network: Network) {
            _internetOnline.value = false
            _onCellular.value = false
        }
    }

    private val _allApps = MutableStateFlow<List<AppInfo>>(emptyList())
    val allApps: StateFlow<List<AppInfo>> = _allApps.asStateFlow()

    private val _isLoading = MutableStateFlow(true)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _pinnedCount = MutableStateFlow(prefs.getInt("pinned_count", 5))
    val pinnedCount: StateFlow<Int> = _pinnedCount.asStateFlow()

    private val _pinnedSlots = MutableStateFlow(loadPinnedSlots())
    val pinnedSlots: StateFlow<List<String?>> = _pinnedSlots.asStateFlow()

    private val _pinnedApps = MutableStateFlow<List<AppInfo?>>(List(_pinnedCount.value) { null })
    val pinnedApps: StateFlow<List<AppInfo?>> = _pinnedApps.asStateFlow()

    private val _drawerIconSize = MutableStateFlow(prefs.getInt("drawer_icon_size", 1))
    val drawerIconSize: StateFlow<Int> = _drawerIconSize.asStateFlow()

    private val _hideSystemApps = MutableStateFlow(prefs.getBoolean("hide_system_apps", false))
    val hideSystemApps: StateFlow<Boolean> = _hideSystemApps.asStateFlow()

    private val _isDark = MutableStateFlow(prefs.getBoolean("dark_theme", true))
    val isDark: StateFlow<Boolean> = _isDark.asStateFlow()

    private val _showLabels = MutableStateFlow(prefs.getBoolean("show_labels", true))
    val showLabels: StateFlow<Boolean> = _showLabels.asStateFlow()

    // -2 (старый режим «по погоде») больше не выбирается в обоях → мигрируем на обычную тему
    private val _wallpaperIndex = MutableStateFlow(prefs.getInt("wallpaper", 0).let { if (it == -2) 0 else it })
    val wallpaperIndex: StateFlow<Int> = _wallpaperIndex.asStateFlow()

    private val _autoTheme = MutableStateFlow(prefs.getBoolean("auto_theme", false))
    val autoTheme: StateFlow<Boolean> = _autoTheme.asStateFlow()

    private val _uiScale = MutableStateFlow(prefs.getFloat("ui_scale", 1.0f))
    val uiScale: StateFlow<Float> = _uiScale.asStateFlow()

    private val _btConnected = MutableStateFlow(false)
    val btConnected: StateFlow<Boolean> = _btConnected.asStateFlow()

    private val _wifiConnected = MutableStateFlow(false)
    val wifiConnected: StateFlow<Boolean> = _wifiConnected.asStateFlow()

    private val _gpsHasFix = MutableStateFlow(false)
    val gpsHasFix: StateFlow<Boolean> = _gpsHasFix.asStateFlow()

    private val _gpsSpeedKmh = MutableStateFlow(-1)
    val gpsSpeedKmh: StateFlow<Int> = _gpsSpeedKmh.asStateFlow()

    private val _gpsBearing = MutableStateFlow(0.0f)
    val gpsBearing: StateFlow<Float> = _gpsBearing.asStateFlow()

    private val _weatherInfo = MutableStateFlow<WeatherInfo?>(null)
    val weatherInfo: StateFlow<WeatherInfo?> = _weatherInfo.asStateFlow()

    private val lastWeatherFetchMs = AtomicLong(0L)

    private val _btDeviceName = MutableStateFlow<String?>(null)
    val btDeviceName: StateFlow<String?> = _btDeviceName.asStateFlow()

    private val _btMusicApp = MutableStateFlow(prefs.getString("bt_music_app", null))
    val btMusicApp: StateFlow<String?> = _btMusicApp.asStateFlow()

    private val _eqApp = MutableStateFlow(prefs.getString("eq_app", null))
    val eqApp: StateFlow<String?> = _eqApp.asStateFlow()

    private val _mediaTitle = MutableStateFlow("Воспроизведение")
    val mediaTitle: StateFlow<String> = _mediaTitle.asStateFlow()

    private val _mediaArtist = MutableStateFlow("Нет медиа")
    val mediaArtist: StateFlow<String> = _mediaArtist.asStateFlow()

    private val _mediaArtwork = MutableStateFlow<Bitmap?>(null)
    val mediaArtwork: StateFlow<Bitmap?> = _mediaArtwork.asStateFlow()

    private val _mediaPlaying = MutableStateFlow(false)
    val mediaPlaying: StateFlow<Boolean> = _mediaPlaying.asStateFlow()

    private val _mediaPositionMs = MutableStateFlow(0L)
    val mediaPositionMs: StateFlow<Long> = _mediaPositionMs.asStateFlow()

    private val _mediaDurationMs = MutableStateFlow(0L)
    val mediaDurationMs: StateFlow<Long> = _mediaDurationMs.asStateFlow()

    private var mediaCallback: MediaController.Callback? = null
    private var mediaController: MediaController? = null
    @Volatile private var mcuBtLastMs = 0L
    private fun mcuBtFresh(): Boolean = System.currentTimeMillis() - mcuBtLastMs < 15000L

    private var legacyMediaRegistered = false
    private var btWakeJob: Job? = null

    private val fytBridge = FytMediaBridge(application)
    private val mcuBridge = FytMcuBridge(application)

    val fytWidgetView: AppWidgetHostView?
        get() = fytBridge.hostView

    private var equalizer: Equalizer? = null
    private var bassBoostEffect: BassBoost? = null

    private val _eqSupported = MutableStateFlow<Boolean?>(null)
    val eqSupported: StateFlow<Boolean?> = _eqSupported.asStateFlow()

    private val _eqEnabled = MutableStateFlow(prefs.getBoolean("eq_enabled", false))
    val eqEnabled: StateFlow<Boolean> = _eqEnabled.asStateFlow()

    private val _eqBandCount = MutableStateFlow(0)
    val eqBandCount: StateFlow<Int> = _eqBandCount.asStateFlow()

    private val _eqBandLevels = MutableStateFlow(loadBandLevels())
    val eqBandLevels: StateFlow<List<Int>> = _eqBandLevels.asStateFlow()

    private val _eqLevelRange = MutableStateFlow(Pair(-1500, 1500))
    val eqLevelRange: StateFlow<Pair<Int, Int>> = _eqLevelRange.asStateFlow()

    private val _eqCenterFreqs = MutableStateFlow<List<Int>>(emptyList())
    val eqCenterFreqs: StateFlow<List<Int>> = _eqCenterFreqs.asStateFlow()

    private val _eqPresetNames = MutableStateFlow<List<String>>(emptyList())
    val eqPresetNames: StateFlow<List<String>> = _eqPresetNames.asStateFlow()

    private val _bassBoostLevel = MutableStateFlow(prefs.getInt("eq_bass", 0))
    val bassBoostLevel: StateFlow<Int> = _bassBoostLevel.asStateFlow()

    private val _selectedPreset = MutableStateFlow(-1)
    val selectedPreset: StateFlow<Int> = _selectedPreset.asStateFlow()

    private var virtualizerEffect: Virtualizer? = null

    private val _virtualizerLevel = MutableStateFlow(prefs.getInt("eq_virtualizer", 0))
    val virtualizerLevel: StateFlow<Int> = _virtualizerLevel.asStateFlow()

    private var loudnessEffect: LoudnessEnhancer? = null

    private val _loudnessGain = MutableStateFlow(prefs.getInt("eq_loudness", 0))
    val loudnessGain: StateFlow<Int> = _loudnessGain.asStateFlow()

    private val _homeWidgets = MutableStateFlow(loadHomeWidgets())
    val homeWidgets: StateFlow<List<HomeWidgetConfig>> = _homeWidgets.asStateFlow()

    private val _batteryLevel = MutableStateFlow(-1)
    val batteryLevel: StateFlow<Int> = _batteryLevel.asStateFlow()

    private val _batteryTemp = MutableStateFlow(0.0f)
    val batteryTemp: StateFlow<Float> = _batteryTemp.asStateFlow()

    private val _ramUsedMb = MutableStateFlow(0)
    val ramUsedMb: StateFlow<Int> = _ramUsedMb.asStateFlow()

    private val _ramTotalMb = MutableStateFlow(0)
    val ramTotalMb: StateFlow<Int> = _ramTotalMb.asStateFlow()

    private val _cpuTemp = MutableStateFlow(-1.0f)
    val cpuTemp: StateFlow<Float> = _cpuTemp.asStateFlow()

    private val _obdState = MutableStateFlow(Obd2State.DISCONNECTED)
    val obdState: StateFlow<Obd2State> = _obdState.asStateFlow()

    private val _obdData = MutableStateFlow(Obd2Data())
    val obdData: StateFlow<Obd2Data> = _obdData.asStateFlow()

    private val _obdIp = MutableStateFlow(prefs.getString("obd_ip", "192.168.0.10") ?: "192.168.0.10")
    val obdIp: StateFlow<String> = _obdIp.asStateFlow()

    private val _obdPort = MutableStateFlow(prefs.getInt("obd_port", 35000))
    val obdPort: StateFlow<Int> = _obdPort.asStateFlow()

    private val _obdElmVersion = MutableStateFlow("")
    val obdElmVersion: StateFlow<String> = _obdElmVersion.asStateFlow()

    private val _obdSupportedPids = MutableStateFlow(0)
    val obdSupportedPids: StateFlow<Int> = _obdSupportedPids.asStateFlow()

    private val _obdAutoConnect = MutableStateFlow(prefs.getBoolean("obd_auto_connect", false))
    val obdAutoConnect: StateFlow<Boolean> = _obdAutoConnect.asStateFlow()

    private var obdPollingJob: Job? = null
    private var mediaPollingJob: Job? = null

    private var lastUiNightMode =
        getApplication<Application>().resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK

    @Volatile private var mcuReportsBt = false

    private val nightModeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (!_autoTheme.value) return
            DebugLog.d("AutoTheme", "Broadcast: ${intent.action}")
            intent.extras?.keySet()?.forEach { key ->
                DebugLog.d("AutoTheme", "  $key = ${intent.extras?.get(key)}")
            }
            when (intent.action) {
                "android.car.intent.action.CAR_NIGHT_MODE_CHANGED",
                "com.fyt.car.ACC_LIGHT" -> {
                    val isNight = intent.getBooleanExtra("night_mode", false) ||
                        intent.getBooleanExtra("state", false) ||
                        intent.getIntExtra("light_status", 1) == 0
                    DebugLog.d("AutoTheme", "FYT legacy isNight=$isNight")
                    if (_isDark.value != isNight) setDarkTheme(isNight)
                }
                "android.intent.action.CONFIGURATION_CHANGED" -> {
                    val nightMode = context.resources.configuration.uiMode and
                        android.content.res.Configuration.UI_MODE_NIGHT_MASK
                    if (nightMode == lastUiNightMode) return
                    lastUiNightMode = nightMode
                    val shouldBeDark = nightMode == android.content.res.Configuration.UI_MODE_NIGHT_YES
                    DebugLog.d("AutoTheme", "uiMode night=$shouldBeDark")
                    if (_isDark.value != shouldBeDark) setDarkTheme(shouldBeDark)
                }
                "com.syu.intent.action.ILLMINATION",
                "com.syu.intent.action.ILL",
                "com.syu.intent.action.LAMPLET",
                "com.fyt.intent.action.LAMPLET",
                "com.fyt.intent.action.ILL",
                "com.fyt.intent.action.NIGHT_MODE" -> {
                    val state = intent.getIntExtra("com.syu.intent.extra.ILLMINATION", -1).takeIf { it != -1 }
                        ?: intent.getIntExtra("status", -1).takeIf { it != -1 }
                        ?: intent.getIntExtra("state", -1).takeIf { it != -1 }
                        ?: intent.getIntExtra("lamplet", -1).takeIf { it != -1 }
                        ?: intent.getIntExtra("value", -1).takeIf { it != -1 }
                        ?: if (intent.getBooleanExtra("night_mode", false)) 1 else -1
                    DebugLog.d("AutoTheme", "ILL state=$state action=${intent.action}")
                    when (state) {
                        1 -> if (!_isDark.value) setDarkTheme(true)
                        0 -> if (_isDark.value) setDarkTheme(false)
                    }
                }
            }
        }
    }

    private val illumObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean, uri: Uri?) {
            super.onChange(selfChange, uri)
            if (!_autoTheme.value) return
            checkFytIllumSetting()
        }
    }

    private val _thermometers = MutableStateFlow<List<BleThermometer>>(emptyList())
    val thermometers: StateFlow<List<BleThermometer>> = _thermometers.asStateFlow()

    private val _bleScanning = MutableStateFlow(false)
    val bleScanning: StateFlow<Boolean> = _bleScanning.asStateFlow()

    private val _bleFoundDevices = MutableStateFlow<List<Pair<String, String>>>(emptyList())
    val bleFoundDevices: StateFlow<List<Pair<String, String>>> = _bleFoundDevices.asStateFlow()

    private var locationManager: LocationManager? = null

    private val locationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            lastFixMs = System.currentTimeMillis()
            _gpsHasFix.value = true
            _gpsSpeedKmh.value = if (location.hasSpeed()) (location.speed * 3.6f).toInt() else -1
            if (location.hasBearing()) {
                _gpsBearing.value = location.bearing
            }
            val now = System.currentTimeMillis()
            val last = lastWeatherFetchMs.get()
            if (now - last > 1800000L && lastWeatherFetchMs.compareAndSet(last, now)) {
                fetchWeather(location.latitude, location.longitude)
            }
        }

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {
        }

        override fun onProviderEnabled(provider: String) {
        }

        override fun onProviderDisabled(provider: String) {
        }
    }

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            loadApps()
        }
    }

    private val btReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (context == null) return
            refreshBtState(context)
            if (intent?.action == "android.bluetooth.device.action.ACL_CONNECTED") {
                viewModelScope.launch {
                    delay(1500L)
                    autoLaunchBtApp(context)
                    delay(2500L)
                    refreshMediaState(context)
                }
            }
        }
    }

    private val legacyMediaReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent == null) return
            DebugLog.d("LegacyMedia", "Broadcast: action=${intent.action}")
            intent.extras?.let { extras ->
                DebugLog.d("LegacyMedia", "  extras: ${extras.keySet().joinToString()}")
                extras.keySet().forEach { key ->
                    DebugLog.d("LegacyMedia", "  $key = ${extras.get(key)}")
                }
            }
            val hasRealSession = mediaController?.let { mc ->
                val pkg = mc.packageName ?: ""
                if (pkg.startsWith("com.syu.")) {
                    false
                } else {
                    mc.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)?.isNotBlank() == true
                }
            } ?: false

            val track = intent.getStringExtra("track")
                ?: intent.getStringExtra("android.media.extra.TITLE")
                ?: intent.getStringExtra("title")
                ?: intent.getStringExtra("song")
                ?: intent.getStringExtra("name")
                ?: intent.getStringExtra("a2dp_song_name")
                ?: intent.getStringExtra("music_name")
                ?: intent.getStringExtra("bt_song")
            val artist = intent.getStringExtra("artist")
                ?: intent.getStringExtra("android.media.extra.ARTIST")
                ?: intent.getStringExtra("singer")
                ?: intent.getStringExtra("author")
                ?: intent.getStringExtra("a2dp_artist_name")
                ?: intent.getStringExtra("music_artist")
                ?: intent.getStringExtra("bt_artist")

            when (intent.action) {
                "com.fyt.bt.metachanged", "com.syu.music.status", "com.syu.bt.music.metachanged",
                "com.android.music.metadatachanged", "com.wits.media.metachanged",
                "com.android.music.metachanged", "com.wits.media.status",
                "com.syu.music.metachanged", "com.syu.bt.metachanged", "com.fyt.music.metachanged" -> {
                    if (!hasRealSession) {
                        track?.let { _mediaTitle.value = it }
                        artist?.let { _mediaArtist.value = it }
                        _mediaPlaying.value = true
                        _mediaArtwork.value = null
                        fetchArtworkIfNeeded()
                        DebugLog.d("LegacyMedia", "Meta applied: title=$track artist=$artist")
                    }
                }
                "com.syu.bt.a2dp.status", "com.syu.bt.playstatechanged",
                "com.wits.media.playstatechanged", "com.syu.bt.status",
                "com.android.music.playstatechanged", "com.fyt.bt.a2dp.status" -> {
                    if (!hasRealSession) {
                        val playing = intent.getBooleanExtra("playing", false) ||
                            intent.getBooleanExtra("isPlaying", false) ||
                            intent.getIntExtra("playstate", 0) == 1 ||
                            intent.getIntExtra("status", 0) == 1 ||
                            intent.getIntExtra("a2dp_status", 0) == 1
                        _mediaPlaying.value = playing
                        track?.let { _mediaTitle.value = it }
                        artist?.let { _mediaArtist.value = it }
                        DebugLog.d("LegacyMedia", "PlayState: playing=$playing")
                    }
                }
                "com.android.music.playbackcomplete", "com.wits.media.playbackcomplete" -> {
                    if (!hasRealSession) _mediaPlaying.value = false
                }
                else -> {
                    val action = intent.action ?: ""
                    if (!hasRealSession && (action.startsWith("com.syu.") || action.startsWith("com.fyt."))) {
                        track?.let { _mediaTitle.value = it }
                        artist?.let { _mediaArtist.value = it }
                        if (track != null || artist != null) {
                            _mediaPlaying.value = true
                            _mediaArtwork.value = null
                            fetchArtworkIfNeeded()
                            DebugLog.d("LegacyMedia", "Fallback meta: action=$action title=$track artist=$artist")
                        }
                    }
                }
            }
        }
    }

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val level = intent?.getIntExtra("level", -1) ?: -1
            val scale = intent?.getIntExtra("scale", 100) ?: 100
            if (level >= 0) {
                _batteryLevel.value = level * 100 / scale
            }
            val temp = intent?.getIntExtra("temperature", 0) ?: 0
            _batteryTemp.value = temp / 10.0f
        }
    }

    private val customWallpaperFile: File by lazy {
        File(getApplication<Application>().filesDir, "wallpaper_custom.jpg")
    }

    private val _customWallpaper = MutableStateFlow<ImageBitmap?>(null)
    val customWallpaper: StateFlow<ImageBitmap?> = _customWallpaper.asStateFlow()

    private val _wallpaperDim = MutableStateFlow(prefs.getFloat("wallpaper_dim", 0.45f))
    val wallpaperDim: StateFlow<Float> = _wallpaperDim.asStateFlow()

    private val _wallpaperPosY = MutableStateFlow(prefs.getFloat("wallpaper_pos_y", 0.35f))
    val wallpaperPosY: StateFlow<Float> = _wallpaperPosY.asStateFlow()

    private val volumeOverlay: VolumeOverlay by lazy {
        VolumeOverlay(getApplication())
    }

    private var mcuVolume = -1
    private var mcuMuted = false
    private var mcuVolumeMax = 36
    private var hideStockBarJob: Job? = null

    private val _customVolumeBar = MutableStateFlow(prefs.getBoolean("custom_volume_bar", true))
    val customVolumeBar: StateFlow<Boolean> = _customVolumeBar.asStateFlow()

    private val _homeSignal = MutableStateFlow(0)
    val homeSignal: StateFlow<Int> = _homeSignal.asStateFlow()

    private val _liteMode = MutableStateFlow(prefs.getInt("lite_mode", 0).coerceIn(0, 2))
    val liteMode: StateFlow<Int> = _liteMode.asStateFlow()

    @Volatile private var lastFixMs = 0L
    private var gpsStaleJob: Job? = null
    private var weatherFallbackJob: Job? = null

    private val effectsDispatcher: CoroutineDispatcher by lazy {
        Dispatchers.IO.limitedParallelism(1)
    }

    @Volatile private var btMusicAppCache: String? = null
    private var btLinkJob: Job? = null
    private var lastArtworkQuery = ""

    private val artCacheDir: File by lazy {
        File(getApplication<Application>().cacheDir, "artwork").also { it.mkdirs() }
    }

    private var artworkJob: Job? = null
    private var trackedSessionToken: MediaSession.Token? = null
    private var lastMcuFixMs = 0L
    @Volatile private var mcuSaysPlaying = false

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT < 26) return
        val channel = NotificationChannel("obd_alerts", "OBD-II оповещения", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Ошибки двигателя (Check Engine)"
        }
        val nm = getApplication<Application>().getSystemService(NotificationManager::class.java)
        nm?.createNotificationChannel(channel)
    }

    private fun showMilNotification(dtcCount: Int, dtcCodes: List<String>) {
        val app = getApplication<Application>()
        val codesText = if (dtcCodes.isNotEmpty()) "\nКоды: " + dtcCodes.joinToString(", ") else ""
        val notification = NotificationCompat.Builder(app, "obd_alerts")
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle("Check Engine")
            .setContentText("Обнаружено ошибок: $dtcCount. Рекомендуется диагностика.")
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    "Обнаружено ошибок: $dtcCount.$codesText\nРекомендуется диагностика."
                )
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        val nm = app.getSystemService(NotificationManager::class.java) ?: return
        nm.notify(1001, notification)
    }

    private fun loadApps() {
        viewModelScope.launch(Dispatchers.IO) {
            _isLoading.value = true
            var apps = repository.getInstalledApps()
            if (_hideSystemApps.value) {
                val pm = getApplication<Application>().packageManager
                apps = apps.filter { app ->
                    try {
                        val ai = pm.getApplicationInfo(app.packageName, 0)
                        (ai.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) == 0
                    } catch (e: Exception) {
                        true
                    }
                }
            }
            _allApps.value = apps
            resolvePinnedApps(apps)
            _isLoading.value = false
        }
    }

    private fun resolvePinnedApps(apps: List<AppInfo>) {
        val slots = _pinnedSlots.value
        _pinnedApps.value = slots.map { pkg ->
            if (pkg == null) null else apps.firstOrNull { it.packageName == pkg }
        }
    }

    fun launchApp(packageName: String) {
        repository.launchApp(packageName)
    }

    fun setPinnedSlot(index: Int, packageName: String?) {
        val current = _pinnedSlots.value.toMutableList()
        if (index !in current.indices) return
        current[index] = packageName
        _pinnedSlots.value = current
        savePinnedSlots(current)
        resolvePinnedApps(_allApps.value)
    }

    private fun loadPinnedSlots(): List<String?> {
        val count = prefs.getInt("pinned_count", 5)
        val saved = prefs.getString("pinned_slots", null)
            ?: return List(count) { null }
        val parts = saved.split("||").map { if (it.isEmpty()) null else it }
        return (parts + List(count) { null }).take(count)
    }

    private fun savePinnedSlots(slots: List<String?>) {
        prefs.edit().putString("pinned_slots", slots.joinToString("||") { it ?: "" }).apply()
    }

    fun setDarkTheme(dark: Boolean) {
        _isDark.value = dark
        prefs.edit().putBoolean("dark_theme", dark).apply()
    }

    fun setShowLabels(show: Boolean) {
        _showLabels.value = show
        prefs.edit().putBoolean("show_labels", show).apply()
    }

    fun setWallpaperPosY(v: Float) {
        _wallpaperPosY.value = v.coerceIn(0.0f, 1.0f)
        prefs.edit().putFloat("wallpaper_pos_y", _wallpaperPosY.value).apply()
    }

    fun setWallpaperDim(v: Float) {
        _wallpaperDim.value = v.coerceIn(0.0f, 0.8f)
        prefs.edit().putFloat("wallpaper_dim", _wallpaperDim.value).apply()
    }

    private fun loadCustomWallpaper() {
        viewModelScope.launch(Dispatchers.IO) {
            val f = customWallpaperFile
            _customWallpaper.value = if (f.exists()) {
                BitmapFactory.decodeFile(f.path)?.let { asImageBitmapSafe(fitToScreen(it)) }
            } else {
                null
            }
        }
    }

    fun setCustomWallpaper(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val cr = getApplication<Application>().contentResolver
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                var sample = 1
                while (bounds.outWidth / (sample * 2) >= 1280 && bounds.outHeight / (sample * 2) >= 720) {
                    sample *= 2
                }
                val bitmap = (cr.openInputStream(uri) ?: return@launch).use {
                    BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
                } ?: return@launch
                val fitted = fitToScreen(bitmap)
                FileOutputStream(customWallpaperFile).use { fitted.compress(Bitmap.CompressFormat.JPEG, 90, it) }
                _customWallpaper.value = asImageBitmapSafe(fitted)
                withContext(Dispatchers.Main) {
                    setWallpaper(-1)
                }
            } catch (e: Exception) {
                DebugLog.e("Wallpaper", "custom wallpaper failed: ${e.message}")
            }
        }
    }

    private fun fitToScreen(src: Bitmap): Bitmap {
        val dm = getApplication<Application>().resources.displayMetrics
        val sw = Math.max(dm.widthPixels, dm.heightPixels).coerceAtLeast(1280)
        val sh = Math.min(dm.widthPixels, dm.heightPixels).coerceAtLeast(720)
        val scale = Math.max(sw.toFloat() / src.width, sh.toFloat() / src.height)
        if (scale >= 0.95f) return src
        return Bitmap.createScaledBitmap(
            src,
            (src.width * scale).toInt().coerceAtLeast(1),
            (src.height * scale).toInt().coerceAtLeast(1),
            true
        )
    }

    private fun asImageBitmapSafe(bitmap: Bitmap): ImageBitmap = bitmap.asImageBitmap()

    fun setWallpaper(index: Int) {
        _wallpaperIndex.value = index
        prefs.edit().putInt("wallpaper", index).apply()
    }

    fun setAutoTheme(auto: Boolean) {
        _autoTheme.value = auto
        prefs.edit().putBoolean("auto_theme", auto).apply()
        if (auto) checkFytIllumSetting()
    }

    private fun checkFytIllumSetting() {
        try {
            val resolver = getApplication<Application>().contentResolver
            var state = Settings.System.getInt(resolver, "fyt_mcu_illum", -1)
            if (state == -1) {
                state = Settings.System.getInt(resolver, "fyt.mcu.illum", -1)
            }
            DebugLog.d("AutoTheme", "Settings fyt_mcu_illum=$state")
            when (state) {
                1 -> if (!_isDark.value) setDarkTheme(true)
                0 -> if (_isDark.value) setDarkTheme(false)
            }
        } catch (e: Exception) {
        }
    }

    fun onSystemNightModeChanged(isNight: Boolean) {
        if (_autoTheme.value) {
            setDarkTheme(isNight)
        }
    }

    fun setPinnedCount(count: Int) {
        val c = count.coerceIn(3, 12)
        _pinnedCount.value = c
        prefs.edit().putInt("pinned_count", c).apply()
        val current = _pinnedSlots.value
        val resized = if (current.size > c) {
            current.take(c)
        } else {
            current + List(c - current.size) { null }
        }
        _pinnedSlots.value = resized
        savePinnedSlots(resized)
        resolvePinnedApps(_allApps.value)
    }

    fun setDrawerIconSize(size: Int) {
        val clamped = size.coerceIn(0, 2)
        _drawerIconSize.value = clamped
        prefs.edit().putInt("drawer_icon_size", clamped).apply()
    }

    fun setHideSystemApps(hide: Boolean) {
        _hideSystemApps.value = hide
        prefs.edit().putBoolean("hide_system_apps", hide).apply()
        loadApps()
    }

    fun setCustomVolumeBar(on: Boolean) {
        _customVolumeBar.value = on
        prefs.edit().putBoolean("custom_volume_bar", on).apply()
    }

    /** MCU режет длинные названия посреди UTF-8-символа → в конце остаётся «битый» знак U+FFFD.
     *  Убираем такие знаки и лишние пробелы. */
    private fun cleanMcuText(s: String): String = s.replace("�", "").trim()

    private fun onMcuSound(code: Int, ints: IntArray?) {
        val v = ints?.getOrNull(0) ?: return
        val first = mcuVolume < 0
        when (code) {
            2 -> {
                if (v == mcuVolume) return
                mcuVolume = v
                if (v > mcuVolumeMax) mcuVolumeMax = v
            }
            3 -> {
                val m = v != 0
                if (m == mcuMuted && !first) return
                mcuMuted = m
            }
            else -> return
        }
        DebugLog.d("Volume", "MCU sound code=$code value=$v")
        if (first && code == 2) return
        if (!_customVolumeBar.value || !volumeOverlay.canShow() || mcuVolume < 0) return
        volumeOverlay.show(mcuVolume, mcuVolumeMax, mcuMuted, _isDark.value)
        // Стоковая плашка (com.syu.ms) показывается на каждое нажатие и мелькает при частых тапах.
        // Держим её скрытой плотным циклом ~1.1с: каждое новое событие громкости перезапускает цикл,
        // поэтому «скрыть» летит каждые ~18мс всё время, пока крутят громкость → мелькать нечему.
        hideStockBarJob?.cancel()
        hideStockBarJob = viewModelScope.launch {
            var t = 0
            while (t <= 1100) {
                mcuBridge.soundCmd(-7)
                delay(18L)
                t += 18
            }
        }
    }

    fun onHomePressed() {
        _homeSignal.value = _homeSignal.value + 1
    }

    fun setLiteMode(mode: Int) {
        _liteMode.value = mode.coerceIn(0, 2)
        prefs.edit().putInt("lite_mode", _liteMode.value).apply()
    }

    // ── Эффекты по погоде (тумблер): снег/дождь/гроза по реальной погоде ──
    private val _weatherFx = MutableStateFlow(prefs.getBoolean("weather_fx", false))
    val weatherFx: StateFlow<Boolean> = _weatherFx.asStateFlow()
    fun setWeatherFx(on: Boolean) { _weatherFx.value = on; prefs.edit().putBoolean("weather_fx", on).apply() }

    // ── StarLine (двигатель/салон/вольтаж через облако StarLine). Данные зашиты через BuildConfig/local.properties. ──
    private val starlineRepo = StarlineRepository()
    private val _starline = MutableStateFlow<StarlineState?>(null)
    val starline: StateFlow<StarlineState?> = _starline.asStateFlow()
    private var starlineJob: Job? = null
    private fun starlineConfigured(): Boolean =
        com.vladislav.carlauncher.BuildConfig.STARLINE_APP_ID.isNotBlank() &&
        com.vladislav.carlauncher.BuildConfig.STARLINE_LOGIN.isNotBlank() &&
        com.vladislav.carlauncher.BuildConfig.STARLINE_PASS.isNotBlank()

    /**
     * Лимит StarLine — 1000 запросов/сутки на аккаунт (пользователя). iPhone-приложение «Сандеро» больше
     * не используется (2026-12-15), поэтому весь лимит — лаунчеру.
     */
    private val starlineDailyBudget = 1000
    private fun starlineDay(): String = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date())
    @Synchronized private fun starlineCountRequest() {
        val day = starlineDay()
        val cnt = if (prefs.getString("sl_req_day", null) == day) prefs.getInt("sl_req_count", 0) else 0
        prefs.edit().putString("sl_req_day", day).putInt("sl_req_count", cnt + 1).apply()
    }
    private fun starlineRequestsToday(): Int =
        if (prefs.getString("sl_req_day", null) == starlineDay()) prefs.getInt("sl_req_count", 0) else 0

    /** Пауза между опросами StarLine по числу запросов за сутки (вынесено без изменений для показа в настройках). */
    private fun starlineIntervalMs(used: Int): Long = when {
        used < 700 -> 60_000L
        used < 900 -> 120_000L
        else -> 300_000L
    }

    /** Только чтение: состояние опроса StarLine для раздела настроек (аудит 2, #25). */
    fun starlineStatusInfo(): com.vladislav.carlauncher.ui.StarlineStatusInfo {
        val used = starlineRequestsToday()
        return com.vladislav.carlauncher.ui.StarlineStatusInfo(
            configured = starlineConfigured(), requestsToday = used,
            budget = starlineDailyBudget, intervalMs = starlineIntervalMs(used))
    }

    private fun startStarlinePolling() {
        starlineJob?.cancel()
        if (!starlineConfigured()) { _starline.value = null; return }
        starlineRepo.onRequest = ::starlineCountRequest
        starlineRepo.restore(prefs.getString("sl_slnet", null), prefs.getString("sl_uid", null),
            prefs.getString("sl_slid", null), prefs.getLong("sl_time", 0L))
        starlineRepo.persist = { slnet, uid, slid, time ->
            prefs.edit().putString("sl_slnet", slnet).putString("sl_uid", uid)
                .putString("sl_slid", slid).putLong("sl_time", time).apply()
        }
        starlineJob = viewModelScope.launch {
            while (true) {
                if (starlineRequestsToday() >= starlineDailyBudget) {
                    // Суточная доля исчерпана — ждём следующих суток, проверяя раз в 10 минут
                    delay(600_000L); continue
                }
                _starline.value = starlineRepo.fetch(
                    com.vladislav.carlauncher.BuildConfig.STARLINE_APP_ID,
                    com.vladislav.carlauncher.BuildConfig.STARLINE_SECRET,
                    com.vladislav.carlauncher.BuildConfig.STARLINE_LOGIN,
                    com.vladislav.carlauncher.BuildConfig.STARLINE_PASS)
                // Чаще, пока лимита много: раз в минуту (~60/час — 10+ ч езды в сутки), ближе к лимиту реже
                delay(starlineIntervalMs(starlineRequestsToday()))
            }
        }
    }

    // ── Home Assistant (виджет «Дом»: свет). Адрес и токен — BuildConfig/local.properties (ha.url, ha.token). ──
    private val haRepo = HomeAssistantRepository()
    private val _ha = MutableStateFlow<HaState?>(null)
    val ha: StateFlow<HaState?> = _ha.asStateFlow()
    /** Все светильники HA — для выбора в настройках (грузится по запросу). */
    private val _haAllLights = MutableStateFlow<HaState?>(null)
    val haAllLights: StateFlow<HaState?> = _haAllLights.asStateFlow()
    /** Какие светильники показывать в виджете (порядок = порядок кнопок). */
    private val _haEntities = MutableStateFlow(
        prefs.getString("ha_entities", null)?.split(",")?.filter { it.isNotBlank() } ?: DEFAULT_HA_ENTITIES
    )
    val haEntities: StateFlow<List<String>> = _haEntities.asStateFlow()
    private var haJob: Job? = null
    /** Время последнего нажатия: пока команда идёт, опрос не затирает оптимистичное состояние. */
    @Volatile private var haLastToggle = 0L
    private val haUrl get() = com.vladislav.carlauncher.BuildConfig.HA_URL.trimEnd('/')
    private val haToken get() = com.vladislav.carlauncher.BuildConfig.HA_TOKEN
    private fun haConfigured() = haUrl.isNotBlank() && haToken.isNotBlank()

    private fun startHaPolling() {
        haJob?.cancel()
        if (!haConfigured()) { _ha.value = null; return }
        haJob = viewModelScope.launch {
            while (isActive) {
                refreshHa()
                // Онлайн — раз в 20с; при ошибке реже, чтобы не жечь трафик впустую
                delay(if (_ha.value?.ok == true) 20_000L else 60_000L)
            }
        }
    }

    private suspend fun refreshHa() {
        val ids = _haEntities.value
        if (ids.isEmpty()) { _ha.value = HaState(ok = true); return }
        val started = System.currentTimeMillis()
        val st = haRepo.fetch(haUrl, haToken, ids)
        if (haLastToggle >= started) return
        val prev = _ha.value
        // Пропала связь — оставляем последние известные лампы, виджет покажет «нет связи»
        _ha.value = if (!st.ok && prev != null && prev.lights.isNotEmpty())
            prev.copy(ok = false, error = st.error) else st
    }

    fun toggleHaLight(entityId: String) {
        if (!haConfigured()) return
        haLastToggle = System.currentTimeMillis()
        _ha.update { s -> s?.copy(lights = s.lights.map { if (it.entityId == entityId) it.copy(on = !it.on) else it }) }
        viewModelScope.launch {
            val ok = haRepo.toggle(haUrl, haToken, entityId)
            if (!ok) DebugLog.e("HA", "toggle failed: $entityId")
            delay(800L)                       // Tuya отвечает с задержкой — даём состоянию обновиться
            haLastToggle = 0L
            refreshHa()
        }
    }

    fun loadHaAllLights() {
        viewModelScope.launch {
            _haAllLights.value = if (!haConfigured()) HaState(error = "Не заданы адрес и токен (local.properties)")
                                 else haRepo.fetchAllLights(haUrl, haToken)
        }
    }

    fun setHaEntitySelected(entityId: String, selected: Boolean) {
        val cur = _haEntities.value
        val next = if (selected) (if (entityId in cur) cur else cur + entityId) else cur - entityId
        _haEntities.value = next
        prefs.edit().putString("ha_entities", next.joinToString(",")).apply()
        viewModelScope.launch { refreshHa() }
    }


    // ── Подсветка кнопок (RGB через MCU: модуль 0, код 123) ──
    private val _buttonLightColor = MutableStateFlow(prefs.getInt("btn_light_color", 0))   // 0 = не трогаем
    val buttonLightColor: StateFlow<Int> = _buttonLightColor.asStateFlow()
    private val _buttonLightAuto = MutableStateFlow(prefs.getBoolean("btn_light_auto", false))
    val buttonLightAuto: StateFlow<Boolean> = _buttonLightAuto.asStateFlow()

    // Цвет кнопок: на чипе 8541 — нативная библиотека syu_jni (ButtonLight), иначе — IPC MCU (код 123).
    private fun applyButtonColor(argb: Int, save: Boolean) {
        if (!com.vladislav.carlauncher.data.ButtonLight.setColor(argb, save)) mcuBridge.setButtonBacklight(argb)
    }

    /** Живое превью при перетаскивании ползунка. На 8541 цвет применяется только при save=1,
     *  поэтому превью тоже шлём с save=1 (в prefs не сохраняем — это делает setButtonLight). */
    fun previewButtonLight(argb: Int) { applyButtonColor(argb, save = true) }

    fun setButtonLight(argb: Int) {
        _buttonLightColor.value = argb
        _buttonLightAuto.value = false
        prefs.edit().putInt("btn_light_color", argb).putBoolean("btn_light_auto", false).apply()
        applyButtonColor(argb, save = true)
    }

    fun setButtonLightAuto() {
        _buttonLightAuto.value = true
        prefs.edit().putBoolean("btn_light_auto", true).apply()
        mcuBridge.setButtonBacklight(0, auto = true)
    }

    private fun applyButtonLightOnBoot() {
        if (_buttonLightAuto.value) mcuBridge.setButtonBacklight(0, auto = true)
        else if (_buttonLightColor.value != 0) applyButtonColor(_buttonLightColor.value, save = true)
    }

    fun setUiScale(scale: Float) {
        val clamped = scale.coerceIn(0.8f, 1.5f)
        _uiScale.value = clamped
        prefs.edit().putFloat("ui_scale", clamped).apply()
    }

    private fun loadHomeWidgets(): List<HomeWidgetConfig> {
        val saved = prefs.getString("home_widgets_v2", null)
            ?: return HomeWidgetConfig.DEFAULT
        val list = saved.split(",").mapNotNull { HomeWidgetConfig.deserialize(it.trim()) }
        return list.ifEmpty { HomeWidgetConfig.DEFAULT }
    }

    private fun saveHomeWidgets(widgets: List<HomeWidgetConfig>) {
        prefs.edit().putString("home_widgets_v2", widgets.joinToString(",") { it.serialize() }).apply()
    }

    fun setHomeWidgets(widgets: List<HomeWidgetConfig>) {
        _homeWidgets.value = widgets
        saveHomeWidgets(widgets)
    }

    fun addWidget(config: HomeWidgetConfig) {
        setHomeWidgets(_homeWidgets.value + config)
    }

    fun removeWidgetAt(index: Int) {
        val list = _homeWidgets.value.toMutableList()
        if (index in list.indices) {
            list.removeAt(index)
            setHomeWidgets(list)
        }
    }

    fun moveWidget(from: Int, to: Int) {
        val list = _homeWidgets.value.toMutableList()
        if (from in list.indices && to in list.indices) {
            val item = list.removeAt(from)
            list.add(to, item)
            setHomeWidgets(list)
        }
    }

    fun swapWidgets(a: Int, b: Int) {
        val list = _homeWidgets.value.toMutableList()
        if (a in list.indices && b in list.indices && a != b) {
            val wa = list[a]
            val wb = list[b]
            list[a] = wb.copy(pos = wa.pos)
            list[b] = wa.copy(pos = wb.pos)
            setHomeWidgets(list)
        }
    }

    fun swapPinnedSlots(from: Int, to: Int) {
        val slots = _pinnedSlots.value.toMutableList()
        if (from in slots.indices && to in slots.indices) {
            val temp = slots[from]
            slots[from] = slots[to]
            slots[to] = temp
            _pinnedSlots.value = slots
            savePinnedSlots(slots)
            resolvePinnedApps(_allApps.value)
        }
    }

    // Домашний город (Усть-Каменогорск) — запасные координаты для погоды, пока GPS без фикса
    private val HOME_LAT = 49.9714
    private val HOME_LON = 82.6059

    @SuppressLint("MissingPermission")
    fun startLocationUpdates(context: Context) {
        try {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            locationManager = lm
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0.0f, locationListener)
            val known = try {
                listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
                    .mapNotNull { lm.getLastKnownLocation(it) }.maxByOrNull { it.time }
            } catch (e: SecurityException) { null }
            if (known != null && known.hasBearing()) _gpsBearing.value = known.bearing
            if (lastWeatherFetchMs.get() == 0L) {
                lastWeatherFetchMs.set(System.currentTimeMillis())
                // есть последняя известная точка — по ней; нет фикса GPS — грузим погоду по домашнему городу, GPS уточнит позже
                if (known != null) fetchWeather(known.latitude, known.longitude)
                else fetchWeather(HOME_LAT, HOME_LON)
            }
        } catch (e: Exception) {
        }
        weatherFallbackJob?.cancel()
        weatherFallbackJob = viewModelScope.launch {
            while (isActive) {
                delay(300000L)
                val now = System.currentTimeMillis()
                val last = lastWeatherFetchMs.get()
                if (_internetOnline.value && now - last > 1800000L) {
                    val loc = try {
                        listOf("gps", "network", "passive")
                            .mapNotNull { p -> locationManager?.getLastKnownLocation(p) }
                            .maxByOrNull { it.time }
                    } catch (e: SecurityException) {
                        null
                    }
                    if (lastWeatherFetchMs.compareAndSet(last, now)) {
                        // есть локация — по ней; нет — по домашнему городу, чтобы обои по погоде не застревали
                        if (loc != null) fetchWeather(loc.latitude, loc.longitude)
                        else fetchWeather(HOME_LAT, HOME_LON)
                    }
                }
            }
        }
        gpsStaleJob?.cancel()
        gpsStaleJob = viewModelScope.launch {
            while (isActive) {
                delay(2000L)
                if (_gpsHasFix.value && System.currentTimeMillis() - lastFixMs > 5000L) {
                    _gpsHasFix.value = false
                    _gpsSpeedKmh.value = -1
                }
            }
        }
    }

    fun stopLocationUpdates() {
        gpsStaleJob?.cancel()
        weatherFallbackJob?.cancel()
        try {
            locationManager?.removeUpdates(locationListener)
        } catch (e: Exception) {
        }
    }

    private fun fetchWeather(lat: Double, lon: Double) {
        viewModelScope.launch {
            DebugLog.d("Weather", "Fetching weather lat=$lat lon=$lon")
            val info = weatherRepo.fetch(lat, lon)
            if (info != null) {
                DebugLog.d("Weather", "OK: ${info.tempC}°C, code=${info.weatherCode}")
                _weatherInfo.value = info
            } else {
                DebugLog.w("Weather", "Fetch failed")
                if (_weatherInfo.value == null) {
                    val retryAt = System.currentTimeMillis() - 1680000L
                    lastWeatherFetchMs.set(retryAt)
                    DebugLog.d("Weather", "Will retry in ~2 min")
                }
            }
        }
    }

    fun updateSystemInfo() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val app = getApplication<Application>()
                val am = app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
                val mi = ActivityManager.MemoryInfo()
                am.getMemoryInfo(mi)
                _ramTotalMb.value = (mi.totalMem / (1024 * 1024)).toInt()
                _ramUsedMb.value = ((mi.totalMem - mi.availMem) / (1024 * 1024)).toInt()
            } catch (e: Exception) {
            }
            try {
                val temp = File("/sys/class/thermal/thermal_zone0/temp").readText().trim().toFloat()
                _cpuTemp.value = temp / 1000.0f
            } catch (e: Exception) {
                _cpuTemp.value = -1.0f
            }
        }
    }

    private fun initEq() {
        viewModelScope.launch(effectsDispatcher) {
            var eq: Equalizer? = null
            try {
                eq = Equalizer(0, 0)
                val count = eq.numberOfBands.toInt()
                _eqBandCount.value = count
                _eqLevelRange.value = Pair(eq.bandLevelRange[0].toInt(), eq.bandLevelRange[1].toInt())
                _eqCenterFreqs.value = (0 until count).map { eq.getCenterFreq(it.toShort()) / 1000 }
                _eqPresetNames.value = (0 until eq.numberOfPresets.toInt()).map { eq.getPresetName(it.toShort()) }
                val saved = _eqBandLevels.value
                if (saved.size < count) {
                    _eqBandLevels.value = (0 until count).map { if (it in saved.indices) saved[it] else 0 }
                }
                eq.release()
                eq = null
                _eqSupported.value = true
                if (_eqEnabled.value) attachAllEffects()
            } catch (e: Exception) {
                try {
                    eq?.release()
                } catch (e2: Exception) {
                }
                _eqSupported.value = false
            }
        }
    }

    private fun attachAllEffects() {
        releaseAllEffects()
        try {
            val eq = Equalizer(0, 0)
            equalizer = eq
            val saved = _eqBandLevels.value
            val count = eq.numberOfBands.toInt()
            for (i in 0 until count) {
                try {
                    eq.setBandLevel(i.toShort(), (if (i in saved.indices) saved[i] else 0).toShort())
                } catch (e: Exception) {
                }
            }
            eq.enabled = true
        } catch (e: Exception) {
        }
        try {
            val bb = BassBoost(0, 0)
            bassBoostEffect = bb
            bb.setStrength(_bassBoostLevel.value.toShort())
            bb.enabled = true
        } catch (e: Exception) {
        }
        try {
            val virt = Virtualizer(0, 0)
            virtualizerEffect = virt
            virt.setStrength(_virtualizerLevel.value.toShort())
            virt.enabled = true
        } catch (e: Exception) {
        }
        try {
            val le = LoudnessEnhancer(0)
            loudnessEffect = le
            le.setTargetGain(_loudnessGain.value)
            le.enabled = true
        } catch (e: Exception) {
        }
    }

    private fun releaseAllEffects() {
        try {
            equalizer?.release()
        } catch (e: Exception) {
        }
        try {
            bassBoostEffect?.release()
        } catch (e: Exception) {
        }
        try {
            virtualizerEffect?.release()
        } catch (e: Exception) {
        }
        try {
            loudnessEffect?.release()
        } catch (e: Exception) {
        }
        equalizer = null
        bassBoostEffect = null
        virtualizerEffect = null
        loudnessEffect = null
    }

    fun setEqEnabled(enabled: Boolean) {
        _eqEnabled.value = enabled
        prefs.edit().putBoolean("eq_enabled", enabled).apply()
        viewModelScope.launch(effectsDispatcher) {
            if (enabled) attachAllEffects() else releaseAllEffects()
        }
    }

    fun setEqBandLevel(band: Int, levelMb: Int) {
        _selectedPreset.value = -1
        val levels = _eqBandLevels.value.toMutableList()
        if (band in levels.indices) {
            levels[band] = levelMb
            _eqBandLevels.value = levels
            saveBandLevels(levels)
            try {
                equalizer?.setBandLevel(band.toShort(), levelMb.toShort())
            } catch (e: Exception) {
            }
        }
    }

    fun applyEqPreset(presetIndex: Int) {
        try {
            val eq = equalizer ?: return
            eq.usePreset(presetIndex.toShort())
            _selectedPreset.value = presetIndex
            val count = eq.numberOfBands.toInt()
            val levels = (0 until count).map { eq.getBandLevel(it.toShort()).toInt() }
            _eqBandLevels.value = levels
            saveBandLevels(levels)
        } catch (e: Exception) {
        }
    }

    fun setBassBoost(strength: Int) {
        _bassBoostLevel.value = strength
        prefs.edit().putInt("eq_bass", strength).apply()
        try {
            bassBoostEffect?.setStrength(strength.toShort())
        } catch (e: Exception) {
        }
    }

    fun setVirtualizer(strength: Int) {
        _virtualizerLevel.value = strength
        prefs.edit().putInt("eq_virtualizer", strength).apply()
        try {
            virtualizerEffect?.setStrength(strength.toShort())
        } catch (e: Exception) {
        }
    }

    fun setLoudnessGain(gainMb: Int) {
        _loudnessGain.value = gainMb
        prefs.edit().putInt("eq_loudness", gainMb).apply()
        try {
            loudnessEffect?.setTargetGain(gainMb)
        } catch (e: Exception) {
        }
    }

    private fun loadBandLevels(): List<Int> {
        val saved = prefs.getString("eq_bands", null)
            ?: return List(10) { 0 }
        return saved.split(",").mapNotNull { it.trim().toIntOrNull() }
    }

    private fun saveBandLevels(levels: List<Int>) {
        prefs.edit().putString("eq_bands", levels.joinToString(",")).apply()
    }

    fun setObdIp(ip: String) {
        _obdIp.value = ip
        prefs.edit().putString("obd_ip", ip).apply()
    }

    fun setObdPort(port: Int) {
        _obdPort.value = port
        prefs.edit().putInt("obd_port", port).apply()
    }

    fun setObdAutoConnect(auto: Boolean) {
        _obdAutoConnect.value = auto
        prefs.edit().putBoolean("obd_auto_connect", auto).apply()
        if (auto && _obdState.value == Obd2State.DISCONNECTED) {
            connectObd()
        }
    }

    fun connectObd() {
        if (obdPollingJob?.isActive == true) return
        _obdState.value = Obd2State.CONNECTING
        startObdPolling()
    }

    fun disconnectObd() {
        val job = obdPollingJob
        obdPollingJob = null
        job?.cancel()
        viewModelScope.launch(Dispatchers.IO) {
            job?.join()
            obdRepo.disconnect()
        }
        _obdState.value = Obd2State.DISCONNECTED
        _obdData.value = Obd2Data()
        _obdSupportedPids.value = 0
        _obdElmVersion.value = ""
    }

    private fun startObdPolling() {
        obdPollingJob?.cancel()
        val app = getApplication<Application>()
        obdPollingJob = viewModelScope.launch(Dispatchers.IO) {
            var reconnectDelay = 0L
            while (isActive) {
                if (!obdRepo.isConnected) {
                    if (_obdState.value != Obd2State.ERROR) {
                        _obdState.value = Obd2State.CONNECTING
                    }
                    delay(reconnectDelay)
                    try {
                        val ok = obdRepo.connect(_obdIp.value, _obdPort.value, app)
                        if (!isActive) {
                            obdRepo.disconnect()
                            break
                        }
                        if (ok) {
                            _obdState.value = Obd2State.CONNECTED
                            _obdElmVersion.value = obdRepo.elmVersion
                            _obdSupportedPids.value = obdRepo.supportedPids.size
                            reconnectDelay = 3000L
                        } else {
                            _obdState.value = Obd2State.ERROR
                            reconnectDelay = (reconnectDelay * 2).coerceIn(3000L, 30000L)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        _obdState.value = Obd2State.ERROR
                        reconnectDelay = (reconnectDelay * 2).coerceIn(3000L, 30000L)
                    }
                } else {
                    try {
                        val data = obdRepo.pollAll()
                        val prev = _obdData.value
                        val merged = data.copy(
                            rpm = if (data.rpm >= 0) data.rpm else prev.rpm,
                            voltage = if (data.voltage > 0.0f) data.voltage else prev.voltage,
                            coolantTemp = if (data.coolantTemp > -40) data.coolantTemp else prev.coolantTemp,
                            intakeTemp = if (data.intakeTemp > -40) data.intakeTemp else prev.intakeTemp,
                            obdSpeed = if (data.obdSpeed >= 0) data.obdSpeed else prev.obdSpeed
                        )
                        val prevMil = prev.milOn
                        _obdData.value = merged
                        reconnectDelay = 3000L
                        if (merged.milOn && !prevMil) {
                            showMilNotification(merged.dtcCount, merged.dtcCodes)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        DebugLog.w("OBD2", "Link lost: ${e.message} — reconnecting")
                        obdRepo.disconnect()
                        _obdState.value = Obd2State.CONNECTING
                        reconnectDelay = 3000L
                    }
                }
                delay(1200L)
            }
        }
    }

    private fun initBleThermometers() {
        bleManager.onDeviceFound = { mac, name ->
            _bleFoundDevices.update { cur ->
                if (cur.none { it.first == mac }) cur + (mac to name) else cur
            }
        }
        bleManager.onDataReceived = { mac, temp, hum ->
            updateThermometer(mac) { it.copy(temperature = temp, humidity = hum) }
        }
        bleManager.onBatteryReceived = { mac, bat ->
            updateThermometer(mac) { it.copy(battery = bat) }
        }
        bleManager.onConnectionChanged = { mac, connected ->
            updateThermometer(mac) { it.copy(connected = connected) }
        }
        loadSavedThermometers().forEach { t ->
            _thermometers.update { it + t }
            bleManager.connect(t.mac)
        }
    }

    private fun updateThermometer(mac: String, update: (BleThermometer) -> BleThermometer) {
        _thermometers.update { list ->
            list.map { if (it.mac == mac) update(it) else it }
        }
    }

    fun startBleScan() {
        _bleFoundDevices.value = emptyList()
        _bleScanning.value = true
        bleManager.startScan(12000L)
        viewModelScope.launch {
            delay(12500L)
            _bleScanning.value = false
        }
    }

    fun stopBleScan() {
        bleManager.stopScan()
        _bleScanning.value = false
    }

    fun addThermometer(mac: String, name: String, zone: String) {
        if (_thermometers.value.any { it.mac == mac }) return
        val t = BleThermometer(mac, name, zone)
        _thermometers.update { it + t }
        saveThermometers()
        bleManager.connect(mac)
    }

    fun removeThermometer(mac: String) {
        bleManager.disconnect(mac)
        _thermometers.update { list -> list.filter { it.mac != mac } }
        saveThermometers()
    }

    private fun loadSavedThermometers(): List<BleThermometer> {
        val saved = prefs.getString("ble_thermometers", null)
            ?: return emptyList()
        return saved.split("||").mapNotNull { entry ->
            val parts = entry.split("|")
            if (parts.size >= 3) BleThermometer(parts[0], parts[1], parts[2]) else null
        }
    }

    private fun saveThermometers() {
        val str = _thermometers.value.joinToString("||") { "${it.mac}|${it.name}|${it.zone}" }
        prefs.edit().putString("ble_thermometers", str).apply()
    }

    @SuppressLint("MissingPermission")
    fun refreshBtState(context: Context) {
        try {
            val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            val adapter = btManager?.adapter ?: BluetoothAdapter.getDefaultAdapter() ?: return
            if (!adapter.isEnabled) {
                if (!mcuReportsBt) {
                    _btDeviceName.value = null
                    _btConnected.value = false
                }
                return
            }
            if (Build.VERSION.SDK_INT >= 31) {
                val granted = context.checkSelfPermission("android.permission.BLUETOOTH_CONNECT") ==
                    PackageManager.PERMISSION_GRANTED
                if (!granted) return
            }
            adapter.getProfileProxy(context, object : BluetoothProfile.ServiceListener {
                @SuppressLint("MissingPermission")
                override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                    try {
                        val dev = proxy.connectedDevices.firstOrNull()
                        if (dev != null) {
                            _btDeviceName.value = dev.name
                            _btConnected.value = true
                        } else if (!mcuReportsBt) {
                            _btDeviceName.value = null
                            _btConnected.value = false
                        }
                        adapter.closeProfileProxy(profile, proxy)
                    } catch (e: Exception) {
                    }
                }

                override fun onServiceDisconnected(profile: Int) {
                }
            }, BluetoothProfile.A2DP)
        } catch (e: Exception) {
        }
    }

    fun setEqApp(pkg: String?) {
        _eqApp.value = pkg
        prefs.edit().apply {
            if (pkg != null) putString("eq_app", pkg) else remove("eq_app")
        }.apply()
    }

    fun launchEqInBackground(context: Context) {
        val pkg = _eqApp.value ?: return
        try {
            val intent = context.packageManager.getLaunchIntentForPackage(pkg) ?: return
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            viewModelScope.launch {
                delay(1000L)
                val homeIntent = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_HOME)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(homeIntent)
            }
        } catch (e: Exception) {
        }
    }

    fun setBtMusicApp(pkg: String?) {
        _btMusicApp.value = pkg
        prefs.edit().apply {
            if (pkg != null) putString("bt_music_app", pkg) else remove("bt_music_app")
        }.apply()
    }

    fun wakeBtApp() {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val pkg = (prefs.getString("bt_music_app", null) ?: findBtMusicAppCached(ctx)) ?: return@launch
            val launchIntent = ctx.packageManager.getLaunchIntentForPackage(pkg) ?: return@launch
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(launchIntent)
            DebugLog.d("BtWake", "Waking BT app: $pkg")
            delay(2500L)
            try {
                val homeIntent = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_HOME)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                ctx.startActivity(homeIntent)
            } catch (e: Exception) {
                DebugLog.w("BtWake", "Wake failed: ${e.message}")
            }
        }
    }

    private fun ensureBtServiceAlive() {
        val ctx = getApplication<Application>()
        val knownServices = listOf(
            ComponentName("com.syu.bt", "com.syu.bt.BTService"),
            ComponentName("com.syu.bt", "com.syu.bt.service.BTService"),
            ComponentName("com.syu.bt", "com.syu.bt.BtMusicService"),
            ComponentName("com.syu.bt", "com.syu.bt.service.BtMusicService")
        )
        for (cn in knownServices) {
            try {
                if (ctx.startService(Intent().setComponent(cn)) != null) {
                    DebugLog.d("BtWake", "Started service: ${cn.shortClassName}")
                    return
                }
            } catch (e: Exception) {
            }
        }
    }

    private suspend fun autoLaunchBtApp(context: Context) {
        val savedPkg = prefs.getString("bt_music_app", null)
        val pkg = savedPkg ?: findBtMusicAppCached(context) ?: return
        try {
            val launchIntent = context.packageManager.getLaunchIntentForPackage(pkg) ?: return
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launchIntent)
            if (savedPkg == null) {
                prefs.edit().putString("bt_music_app", pkg).apply()
            }
            viewModelScope.launch {
                delay(1500L)
                val homeIntent = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_HOME)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(homeIntent)
            }
        } catch (e: Exception) {
        }
    }

    private suspend fun findBtMusicAppCached(context: Context): String? {
        btMusicAppCache?.let { return it }
        return withContext(Dispatchers.IO) { findBtMusicApp(context) }.also { btMusicAppCache = it }
    }

    @SuppressLint("QueryPermissionsNeeded")
    private fun findBtMusicApp(context: Context): String? {
        val pm = context.packageManager
        for (app in pm.getInstalledApplications(0)) {
            val label = try {
                pm.getApplicationLabel(app).toString().lowercase(Locale.ROOT)
            } catch (e: Exception) {
                ""
            }
            val pkg = app.packageName.lowercase(Locale.ROOT)
            if ((label.contains("bluetooth") || label.contains("蓝牙") || label.contains("bt music")) &&
                pkg != "com.android.bluetooth" &&
                pm.getLaunchIntentForPackage(app.packageName) != null
            ) {
                return app.packageName
            }
        }
        return null
    }

    private fun hasRealMediaSession(): Boolean {
        val mc = mediaController ?: return false
        val pkg = mc.packageName ?: return false
        if (pkg.startsWith("com.syu.") || pkg.startsWith("com.fyt.")) return false
        if (_btConnected.value) {
            val ps = mc.playbackState
            if (ps?.state != PlaybackState.STATE_PLAYING) return false
        }
        return true
    }

    private fun onBtLinkChanged(connected: Boolean) {
        detachSession()
        mcuBtLastMs = 0L
        mcuSaysPlaying = false
        btLinkJob?.cancel()
        if (!connected) return
        _mediaTitle.value = "Воспроизведение"
        _mediaArtist.value = "Нет медиа"
        _mediaArtwork.value = null
        _mediaPositionMs.value = 0L
        _mediaDurationMs.value = 0L
        btLinkJob = viewModelScope.launch {
            ensureBtServiceAlive()
            delay(1500L)
            mcuBridge.resubscribeBt()
            delay(4000L)
            if (System.currentTimeMillis() - mcuBridge.lastBtEventMs > 3000L) {
                mcuBridge.resubscribeBt()
            }
        }
    }

    fun playPause() {
        val mc = mediaController
        if (mc != null && hasRealMediaSession()) {
            val state = mc.playbackState?.state
            if (state == PlaybackState.STATE_PLAYING) {
                mc.transportControls.pause()
            } else {
                mc.transportControls.play()
            }
        } else {
            val stateBefore = _mediaPlaying.value
            sendFytBtCommand("com.syu.bt.byav.widgetPlayPause")
            btWakeJob?.cancel()
            btWakeJob = viewModelScope.launch {
                delay(2500L)
                if (_mediaPlaying.value == stateBefore && _btConnected.value) {
                    if (System.currentTimeMillis() - mcuBridge.lastBtEventMs > 10000L) {
                        mcuBridge.resubscribeBt()
                    }
                    delay(1000L)
                    if (_mediaPlaying.value == stateBefore) {
                        DebugLog.w("BtWake", "Play state unchanged after command, waking BT app")
                        wakeBtApp()
                    }
                }
            }
        }
    }

    fun skipToNext() {
        val mc = mediaController
        if (mc != null && hasRealMediaSession()) {
            mc.transportControls.skipToNext()
        } else {
            sendFytBtCommand("com.syu.bt.byav.widgetNext")
        }
    }

    fun skipToPrevious() {
        val mc = mediaController
        if (mc != null && hasRealMediaSession()) {
            mc.transportControls.skipToPrevious()
        } else {
            sendFytBtCommand("com.syu.bt.byav.widgetPrev")
        }
    }

    private fun sendFytBtCommand(action: String) {
        ensureBtServiceAlive()
        try {
            val intent = Intent(action).setPackage("com.syu.bt")
            if (getApplication<Application>().startService(intent) == null) {
                throw IllegalStateException("no service for $action")
            }
            DebugLog.d("Media", "FYT BT command: $action")
        } catch (e: Exception) {
            DebugLog.w("Media", "FYT BT command failed ($action): ${e.message}")
            val keyCode = when {
                action.contains("PlayPause") -> 85
                action.contains("Next") -> 87
                action.contains("Prev") -> 88
                else -> return
            }
            sendMediaKeyEvent(keyCode)
        }
    }

    private fun sendMediaKeyEvent(keyCode: Int) {
        Thread {
            try {
                val inst = Instrumentation()
                inst.sendKeyDownUpSync(keyCode)
                DebugLog.d("Media", "KeyEvent via Instrumentation: $keyCode")
            } catch (e: Exception) {
                DebugLog.w("Media", "Instrumentation failed: ${e.message}")
                try {
                    val am = getApplication<Application>().getSystemService(Context.AUDIO_SERVICE) as AudioManager
                    val downEvent = KeyEvent(KeyEvent.ACTION_DOWN, keyCode)
                    val upEvent = KeyEvent(KeyEvent.ACTION_UP, keyCode)
                    am.dispatchMediaKeyEvent(downEvent)
                    am.dispatchMediaKeyEvent(upEvent)
                    DebugLog.d("Media", "KeyEvent via AudioManager: $keyCode")
                } catch (e2: Exception) {
                    DebugLog.e("Media", "KeyEvent failed entirely: ${e2.message}")
                }
            }
        }.start()
    }

    private fun artCacheKey(query: String): String {
        val md = MessageDigest.getInstance("MD5")
        val digest = md.digest(query.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun fetchArtworkIfNeeded() {
        artworkJob?.cancel()
        artworkJob = viewModelScope.launch(Dispatchers.IO) {
            delay(300L)
            val title = _mediaTitle.value
            val artist = _mediaArtist.value
            if (title == "Воспроизведение" || title.isBlank()) return@launch
            if (artist == "Нет медиа") return@launch
            val query = Regex("[\\p{So}\\p{Cn}]").replace("$artist $title", "").trim()
            if (query == lastArtworkQuery && _mediaArtwork.value != null) return@launch
            lastArtworkQuery = query
            val cacheFile = File(artCacheDir, artCacheKey(query) + ".jpg")
            val cached = if (cacheFile.exists()) BitmapFactory.decodeFile(cacheFile.absolutePath) else null
            if (cached != null && lastArtworkQuery == query) {
                cacheFile.setLastModified(System.currentTimeMillis())
                _mediaArtwork.value = cached
                DebugLog.d("Artwork", "From cache: $query")
                return@launch
            }
            DebugLog.d("Artwork", "Fetching: $query")
            val bitmap = fetchArtworkFromDeezer(query) ?: fetchArtworkFromItunes(query)
            if (bitmap != null && lastArtworkQuery == query) {
                val scaled = scaleBitmap(bitmap, 300)
                _mediaArtwork.value = scaled
                DebugLog.d("Artwork", "OK: $query")
                try {
                    FileOutputStream(cacheFile).use { scaled.compress(Bitmap.CompressFormat.JPEG, 85, it) }
                    trimArtCache()
                } catch (e: Exception) {
                }
            } else {
                DebugLog.w("Artwork", "Not found: $query")
            }
        }
    }

    private fun trimArtCache() {
        try {
            val files = artCacheDir.listFiles() ?: return
            val totalBytes = files.sumOf { it.length() }
            val maxBytes = 0x140000000L
            if (totalBytes <= maxBytes) return
            val sorted = files.sortedBy { it.lastModified() }
            var freed = 0L
            val toFree = totalBytes - maxBytes
            for (f in sorted) {
                f.delete()
                freed += f.length()
                if (freed >= toFree) break
            }
        } catch (e: Exception) {
        }
    }

    private fun fetchArtworkFromDeezer(query: String): Bitmap? {
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val url = URL("https://api.deezer.com/search?q=$encoded&limit=1")
            val conn = url.openConnection() as HttpURLConnection
            conn.connectTimeout = 4000
            conn.readTimeout = 4000
            val json = conn.inputStream.bufferedReader().readText()
            conn.disconnect()
            val data = JSONObject(json).getJSONArray("data")
            if (data.length() > 0) {
                val album = data.getJSONObject(0).getJSONObject("album")
                val artUrl = album.getString("cover_big")
                downloadBitmap(artUrl)
            } else {
                null
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun fetchArtworkFromItunes(query: String): Bitmap? {
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val url = URL("https://itunes.apple.com/search?term=$encoded&media=music&limit=1")
            val conn = url.openConnection() as HttpURLConnection
            conn.connectTimeout = 4000
            conn.readTimeout = 4000
            val json = conn.inputStream.bufferedReader().readText()
            conn.disconnect()
            val results = JSONObject(json).getJSONArray("results")
            if (results.length() > 0) {
                val artUrl = results.getJSONObject(0).getString("artworkUrl100")
                    .replace("100x100", "600x600")
                downloadBitmap(artUrl)
            } else {
                null
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun downloadBitmap(url: String): Bitmap? {
        return try {
            val conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = 4000
            conn.readTimeout = 4000
            val bmp = BitmapFactory.decodeStream(conn.inputStream)
            conn.disconnect()
            bmp
        } catch (e: Exception) {
            null
        }
    }

    fun refreshMediaState(context: Context) {
        viewModelScope.launch(Dispatchers.Main.immediate) {
            try {
                val msm = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
                val cn = ComponentName(context, CarNotificationListener::class.java)
                val sessions = msm.getActiveSessions(cn)
                if (sessions.isEmpty()) {
                    if (!CarNotificationListener.isConnected) {
                        requestNlsRebind(context)
                    }
                    return@launch
                }
                val nonMediaPkgs = setOf(
                    "com.google.android.apps.wellbeing",
                    "com.android.vending",
                    "com.google.android.gms",
                    "com.android.systemui",
                    "com.android.providers.downloads"
                )
                val mediaSessions = sessions.filter { !nonMediaPkgs.contains(it.packageName) }
                val realSessions = mediaSessions.filter {
                    val pkg = it.packageName ?: ""
                    !pkg.startsWith("com.syu.") && !pkg.startsWith("com.fyt.")
                }
                val fytSessions = mediaSessions.filter {
                    val pkg = it.packageName ?: ""
                    pkg.startsWith("com.syu.") || pkg.startsWith("com.fyt.")
                }
                DebugLog.d("Media", "Sessions: total=${sessions.size} real=${realSessions.size} fyt=${fytSessions.size}")
                sessions.forEach { c ->
                    val meta = c.metadata
                    val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)
                    val artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                    DebugLog.d("Media", "  -> ${c.packageName} state=${c.playbackState?.state} title=$title artist=$artist")
                }
                val pool = realSessions.filter { c ->
                    when (c.playbackState?.state) {
                        PlaybackState.STATE_PLAYING -> true
                        PlaybackState.STATE_PAUSED -> {
                            val t = c.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
                            t != null && !t.isBlank() && !mcuBtFresh() && !_btConnected.value
                        }
                        else -> false
                    }
                }
                if (pool.isEmpty()) {
                    detachSession()
                    return@launch
                }
                val active = pool.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
                    ?: pool.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PAUSED }
                    ?: pool.first()
                if (active.sessionToken == trackedSessionToken && mediaCallback != null) {
                    updateFromController(active)
                    return@launch
                }
                attachToSession(active)
            } catch (e: SecurityException) {
                DebugLog.w("Media", "SecurityException — NLS not connected")
                requestNlsRebind(context)
            } catch (e: Exception) {
                DebugLog.e("Media", "Refresh failed: ${e.message}")
            }
        }
    }

    private fun updateFromController(controller: MediaController) {
        val ps = controller.playbackState
        _mediaPlaying.value = ps?.state == PlaybackState.STATE_PLAYING
        ps?.position?.takeIf { it >= 0L }?.let { _mediaPositionMs.value = it }
        val meta = controller.metadata ?: return
        meta.getLong(MediaMetadata.METADATA_KEY_DURATION).takeIf { it > 0L }?.let { _mediaDurationMs.value = it }
        val title = meta.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
        val artist = meta.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: meta.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
        title?.takeIf { it.isNotBlank() }?.let { _mediaTitle.value = it }
        artist?.takeIf { it.isNotBlank() }?.let { _mediaArtist.value = it }
        val art = meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: meta.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: meta.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        if (art != null && _mediaArtwork.value == null) {
            _mediaArtwork.value = scaleBitmap(art, 256)
        }
    }

    private fun detachSession() {
        mediaCallback?.let { cb ->
            try {
                mediaController?.unregisterCallback(cb)
            } catch (e: Exception) {
            }
        }
        mediaCallback = null
        mediaController = null
        trackedSessionToken = null
    }

    private fun attachToSession(controller: MediaController) {
        mediaCallback?.let { cb ->
            try {
                mediaController?.unregisterCallback(cb)
            } catch (e: Exception) {
            }
        }
        val meta = controller.metadata
        _mediaTitle.value = (meta?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE))
            ?.takeIf { it.isNotBlank() } ?: "Воспроизведение"
        _mediaArtist.value = (meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE))
            ?.takeIf { it.isNotBlank() } ?: "Нет медиа"
        val rawArt = meta?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        _mediaArtwork.value = rawArt?.let { scaleBitmap(it, 256) }
        if (_mediaArtwork.value == null) {
            fetchArtworkIfNeeded()
        }
        _mediaPlaying.value = controller.playbackState?.state == PlaybackState.STATE_PLAYING
        val cb = object : MediaController.Callback() {
            override fun onMetadataChanged(metadata: MediaMetadata?) {
                _mediaTitle.value = (metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
                    ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE))
                    ?.takeIf { it.isNotBlank() } ?: "Воспроизведение"
                _mediaArtist.value = (metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                    ?: metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
                    ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE))
                    ?.takeIf { it.isNotBlank() } ?: "Нет медиа"
                val art = metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                    ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
                    ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
                _mediaArtwork.value = art?.let { scaleBitmap(it, 256) }
                if (_mediaArtwork.value == null) {
                    fetchArtworkIfNeeded()
                }
            }

            override fun onPlaybackStateChanged(state: PlaybackState?) {
                _mediaPlaying.value = state?.state == PlaybackState.STATE_PLAYING
                state?.position?.takeIf { it >= 0L }?.let { _mediaPositionMs.value = it }
            }

            override fun onSessionDestroyed() {
                mediaCallback = null
                mediaController = null
                trackedSessionToken = null
                refreshMediaState(getApplication())
            }
        }
        controller.registerCallback(cb)
        mediaCallback = cb
        mediaController = controller
        trackedSessionToken = controller.sessionToken
        DebugLog.d(
            "Media",
            "Attached: pkg=${controller.packageName} state=${controller.playbackState?.state} title=${_mediaTitle.value}"
        )
    }

    private fun requestNlsRebind(context: Context) {
        try {
            val cn = ComponentName(context, CarNotificationListener::class.java)
            NotificationListenerService.requestRebind(cn)
        } catch (e: Exception) {
        }
    }

    private fun checkMcuHealth() {
        val now = System.currentTimeMillis()
        if (now - lastMcuFixMs < 20000L) return
        if (!mcuBridge.isAlive()) {
            lastMcuFixMs = now
            DebugLog.w("FytMCU", "Bridge not alive — reconnect")
            mcuBridge.reconnect()
        } else if (_btConnected.value && mcuSaysPlaying && mediaController == null &&
            now - mcuBridge.lastBtEventMs > 30000L
        ) {
            lastMcuFixMs = now
            mcuBridge.resubscribeBt()
        }
    }

    fun onLauncherResumed() {
        lastMcuFixMs = 0L
        checkMcuHealth()
    }

    private fun startMediaPolling() {
        mediaPollingJob?.cancel()
        mediaPollingJob = viewModelScope.launch {
            while (isActive) {
                delay(5000L)
                val app = getApplication<Application>()
                refreshMediaState(app)
                checkMcuHealth()
                try {
                    val am = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                    val audioPlaying = am.isMusicActive
                    if (mediaController == null && !mcuBtFresh()) {
                        _mediaPlaying.value = audioPlaying
                    }
                } catch (e: Exception) {
                }
            }
        }
    }

    private fun registerPackageChanges() {
        val filter = IntentFilter().apply {
            addAction("android.intent.action.PACKAGE_ADDED")
            addAction("android.intent.action.PACKAGE_REMOVED")
            addAction("android.intent.action.PACKAGE_CHANGED")
            addDataScheme("package")
        }
        getApplication<Application>().registerReceiver(packageReceiver, filter)
    }

    private fun registerBtReceiver() {
        val filter = IntentFilter().apply {
            addAction("android.bluetooth.adapter.action.CONNECTION_STATE_CHANGED")
            addAction("android.bluetooth.adapter.action.STATE_CHANGED")
            addAction("android.bluetooth.device.action.ACL_CONNECTED")
            addAction("android.bluetooth.device.action.ACL_DISCONNECTED")
        }
        getApplication<Application>().registerReceiver(btReceiver, filter)
    }

    private fun registerLegacyMediaReceiver() {
        if (legacyMediaRegistered) return
        val filter = IntentFilter().apply {
            addAction("com.android.music.metachanged")
            addAction("com.android.music.metadatachanged")
            addAction("com.android.music.playstatechanged")
            addAction("com.android.music.playbackcomplete")
            addAction("com.wits.media.metachanged")
            addAction("com.wits.media.status")
            addAction("com.wits.media.playstatechanged")
            addAction("com.wits.media.playbackcomplete")
            addAction("com.syu.bt.a2dp.status")
            addAction("com.syu.bt.status")
            addAction("com.syu.bt.metachanged")
            addAction("com.syu.bt.music.metachanged")
            addAction("com.syu.bt.playstatechanged")
            addAction("com.syu.music.metachanged")
            addAction("com.syu.music.status")
            addAction("com.fyt.bt.metachanged")
            addAction("com.fyt.bt.a2dp.status")
            addAction("com.fyt.music.metachanged")
            addAction("com.syu.intent.action.BT_MUSIC_INFO")
            addAction("com.syu.bluetooth.a2dp.music_info")
            addAction("com.syu.a2dp.MUSIC_INFO")
            addAction("com.syu.action.A2DP_INFO")
            addAction("com.car.bt.a2dp.music.info")
            addAction("action.com.syu.bt.music")
            addAction("com.fyt.car.BT_MUSIC_INFO")
            addAction("com.fyt.intent.action.BT_MUSIC")
        }
        if (Build.VERSION.SDK_INT >= 33) {
            getApplication<Application>().registerReceiver(legacyMediaReceiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            getApplication<Application>().registerReceiver(legacyMediaReceiver, filter)
        }
        legacyMediaRegistered = true
    }

    private fun scaleBitmap(src: Bitmap, maxSide: Int): Bitmap {
        if (src.width <= maxSide && src.height <= maxSide) return src
        val scale = maxSide.toFloat() / Math.max(src.width, src.height)
        val w = (src.width * scale).toInt().coerceAtLeast(1)
        val h = (src.height * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, w, h, true)
    }

    private fun registerBatteryReceiver() {
        val filter = IntentFilter("android.intent.action.BATTERY_CHANGED")
        getApplication<Application>().registerReceiver(batteryReceiver, filter)
    }

    override fun onCleared() {
        super.onCleared()
        obdPollingJob?.cancel()
        mediaPollingJob?.cancel()
        fytBridge.release()
        mcuBridge.unbind()
        try {
            volumeOverlay.destroy()
        } catch (e: Exception) {
        }
        try {
            getApplication<Application>().unregisterReceiver(nightModeReceiver)
        } catch (e: Exception) {
        }
        try {
            getApplication<Application>().contentResolver.unregisterContentObserver(illumObserver)
        } catch (e: Exception) {
        }
        try {
            obdRepo.disconnect()
        } catch (e: Exception) {
        }
        try {
            bleManager.disconnectAll()
        } catch (e: Exception) {
        }
        CarNotificationListener.onSessionsChanged = null
        CarNotificationListener.onNotificationMedia = null
        FytMusicService.onMusicInfo = null
        try {
            mediaCallback?.let { cb -> mediaController?.unregisterCallback(cb) }
        } catch (e: Exception) {
        }
        releaseAllEffects()
        try {
            getApplication<Application>().unregisterReceiver(packageReceiver)
        } catch (e: Exception) {
        }
        try {
            getApplication<Application>().unregisterReceiver(btReceiver)
        } catch (e: Exception) {
        }
        try {
            getApplication<Application>().unregisterReceiver(legacyMediaReceiver)
        } catch (e: Exception) {
        }
        try {
            getApplication<Application>().unregisterReceiver(batteryReceiver)
        } catch (e: Exception) {
        }
        stopLocationUpdates()
        try {
            connectivityManager.unregisterNetworkCallback(wifiCallback)
        } catch (e: Exception) {
        }
        try {
            connectivityManager.unregisterNetworkCallback(defaultNetCallback)
        } catch (e: Exception) {
        }
    }

    init {
        loadCustomWallpaper()
        loadApps()
        registerPackageChanges()
        registerBtReceiver()
        registerBatteryReceiver()
        registerLegacyMediaReceiver()
        refreshBtState(application)
        refreshMediaState(application)
        CarNotificationListener.onSessionsChanged = {
            refreshMediaState(application)
        }
        CarNotificationListener.onNotificationMedia = { title, artist, _ ->
            val hasRealSession = mediaController?.metadata
                ?.getString(MediaMetadata.METADATA_KEY_TITLE)?.isNotBlank() == true
            if (!hasRealSession) {
                title?.let { _mediaTitle.value = it }
                artist?.let { _mediaArtist.value = it }
                _mediaPlaying.value = true
                fetchArtworkIfNeeded()
            }
        }
        FytMusicService.onMusicInfo = { title, artist, _, playing, _ ->
            val mc = mediaController
            val hasRealSession = if (mc != null) {
                val pkg = mc.packageName ?: ""
                if (pkg.startsWith("com.syu.") || pkg.startsWith("com.fyt.")) {
                    false
                } else {
                    mc.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)?.isNotBlank() == true
                }
            } else {
                false
            }
            if (!hasRealSession) {
                title?.let { _mediaTitle.value = it }
                artist?.let { _mediaArtist.value = it }
                _mediaPlaying.value = playing
                if (title != null || artist != null) {
                    _mediaArtwork.value = null
                    fetchArtworkIfNeeded()
                }
                DebugLog.d("FytMusic", "Applied: title=$title artist=$artist playing=$playing")
            }
        }
        initEq()
        updateSystemInfo()
        createNotificationChannel()
        initBleThermometers()
        try {
            val wifiRequest = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .build()
            connectivityManager.registerNetworkCallback(wifiRequest, wifiCallback)
            connectivityManager.registerDefaultNetworkCallback(defaultNetCallback)
            _wifiConnected.value = connectivityManager.allNetworks.any { n ->
                connectivityManager.getNetworkCapabilities(n)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            }
        } catch (e: Exception) {
        }
        val nightFilter = IntentFilter().apply {
            addAction("android.intent.action.CONFIGURATION_CHANGED")
            addAction("com.fyt.car.ACC_LIGHT")
            addAction("android.car.intent.action.CAR_NIGHT_MODE_CHANGED")
            addAction("com.syu.intent.action.ILLMINATION")
            addAction("com.syu.intent.action.ILL")
            addAction("com.syu.intent.action.LAMPLET")
            addAction("com.fyt.intent.action.ILL")
            addAction("com.fyt.intent.action.LAMPLET")
            addAction("com.fyt.intent.action.NIGHT_MODE")
        }
        if (Build.VERSION.SDK_INT >= 33) {
            application.registerReceiver(nightModeReceiver, nightFilter, Context.RECEIVER_EXPORTED)
        } else {
            application.registerReceiver(nightModeReceiver, nightFilter)
        }
        try {
            val resolver = application.contentResolver
            val uri1 = Settings.System.getUriFor("fyt_mcu_illum")
            val uri2 = Settings.System.getUriFor("fyt.mcu.illum")
            resolver.registerContentObserver(uri1, false, illumObserver)
            resolver.registerContentObserver(uri2, false, illumObserver)
            if (_autoTheme.value) {
                checkFytIllumSetting()
            }
        } catch (e: Exception) {
        }
        fytBridge.start()
        mcuBridge.onUpdate = { code, ints, _, _ ->
            when (code) {
                4 -> {
                    val state = ints?.getOrNull(0)
                    if (state != null) {
                        DebugLog.d("AutoTheme", "MCU ILL callback: $state (0=day, 1=night)")
                        if (_autoTheme.value) {
                            when (state) {
                                1 -> if (!_isDark.value) setDarkTheme(true)
                                0 -> if (_isDark.value) setDarkTheme(false)
                            }
                        }
                    }
                }
                60 -> {
                    val speed = ints?.getOrNull(0)
                    if (speed != null) DebugLog.d("FytMCU", "Car speed: $speed km/h")
                }
            }
        }
        mcuBridge.onBtUpdate = { code, ints, _, strs ->
            var proceed = true
            when (code) {
                10 -> {
                    mcuReportsBt = true
                    val connected = ints?.getOrNull(0) == 1
                    val changed = _btConnected.value != connected
                    _btConnected.value = connected
                    DebugLog.d("FytBT", "BT Connected: $connected (changed=$changed)")
                    if (changed) onBtLinkChanged(connected)
                    if (!connected) {
                        _mediaPlaying.value = false
                        _mediaTitle.value = "Воспроизведение"
                        _mediaArtist.value = "Нет медиа"
                        _mediaArtwork.value = null
                        _mediaPositionMs.value = 0L
                        _mediaDurationMs.value = 0L
                    }
                    proceed = false
                }
                0, 1 -> if (!_btConnected.value) _btConnected.value = true
            }
            if (proceed) {
                val mc = mediaController
                val hasRealSession = mc != null &&
                    mc.playbackState?.state == PlaybackState.STATE_PLAYING &&
                    mc.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)?.isNotBlank() == true
                if (!hasRealSession) {
                    if (code == 13 && ints?.getOrNull(0) == 1) {
                        detachSession()
                    }
                    mcuBtLastMs = System.currentTimeMillis()
                    when (code) {
                        0 -> strs?.firstOrNull()?.let { cleanMcuText(it) }?.takeIf { it.isNotBlank() }?.let {
                            val changed = _mediaTitle.value != it
                            _mediaTitle.value = it
                            if (changed) {
                                _mediaPositionMs.value = 0L
                                _mediaArtwork.value = null
                                fetchArtworkIfNeeded()
                            }
                            DebugLog.d("FytBT", "Title: $it")
                        }
                        1 -> strs?.firstOrNull()?.let { cleanMcuText(it) }?.takeIf { it.isNotBlank() }?.let {
                            val changed = _mediaArtist.value != it
                            _mediaArtist.value = it
                            if (changed) {
                                _mediaArtwork.value = null
                                fetchArtworkIfNeeded()
                            }
                            DebugLog.d("FytBT", "Artist: $it")
                        }
                        2 -> {
                            val ms = ints?.getOrNull(0)?.toLong()
                            if (ms != null && ms > 0L) _mediaDurationMs.value = ms
                        }
                        28 -> {
                            val ms = ints?.getOrNull(0)?.toLong()
                            if (ms != null && ms >= 0L) _mediaPositionMs.value = ms
                        }
                        13 -> {
                            val state = ints?.getOrNull(0)
                            if (state != null) {
                                mcuSaysPlaying = state == 1
                                _mediaPlaying.value = state == 1
                                DebugLog.d("FytBT", "PlayState: $state")
                            }
                        }
                        7 -> strs?.firstOrNull()?.takeIf { it.isNotBlank() }?.let {
                            DebugLog.d("FytBT", "Phone: $it")
                        }
                    }
                }
            }
        }
        mcuBridge.onSoundUpdate = { code, ints ->
            onMcuSound(code, ints)
        }
        volumeOverlay.onMuteToggle = {
            mcuBridge.soundCmd(-5)
        }
        volumeOverlay.onVolumeStep = { up ->
            mcuBridge.soundCmd(if (up) -1 else -2)
        }
        volumeOverlay.onVolumeSet = { level ->
            mcuBridge.setVolumeAbs(level)
        }
        mcuBridge.bind()
        viewModelScope.launch { delay(4000L); applyButtonLightOnBoot() }
        startStarlinePolling()
        startHaPolling()
        startMediaPolling()
        if (_obdAutoConnect.value) {
            viewModelScope.launch {
                delay(5000L)
                if (_obdState.value == Obd2State.DISCONNECTED) {
                    _obdState.value = Obd2State.CONNECTING
                    startObdPolling()
                }
            }
        }
    }
}

/** Свет по умолчанию в виджете «Дом» (entity_id в Home Assistant). */
private val DEFAULT_HA_ENTITIES = listOf(
    "light.ves_svet", "light.kukhnia_svet", "light.kukhnia_lenta", "light.spalnia_svet", "light.spalnia_lampa"
)
