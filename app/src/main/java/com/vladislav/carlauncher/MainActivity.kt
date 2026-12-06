package com.vladislav.carlauncher

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.vladislav.carlauncher.ui.AppDrawerScreen
import com.vladislav.carlauncher.ui.AppPickerOverlay
import com.vladislav.carlauncher.ui.FullscreenPlayerScreen
import com.vladislav.carlauncher.ui.HomeScreen
import com.vladislav.carlauncher.ui.SettingsScreen
import com.vladislav.carlauncher.ui.components.AnimatedBackground
import com.vladislav.carlauncher.ui.components.BottomBar
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.vladislav.carlauncher.ui.theme.*
import com.vladislav.carlauncher.viewmodel.HomeViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: HomeViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge()

        setContent {
            val isDark by viewModel.isDark.collectAsState()
            val uiScale by viewModel.uiScale.collectAsState()
            val liteMode by viewModel.liteMode.collectAsState()
            val baseDensity = LocalDensity.current
            val scaledDensity = remember(baseDensity, uiScale) {
                Density(baseDensity.density * uiScale, baseDensity.fontScale * uiScale)
            }
            CompositionLocalProvider(LocalDensity provides scaledDensity,
                com.vladislav.carlauncher.ui.theme.LocalLiteMode provides liteMode) {
                CarLauncherTheme(isDark = isDark) {
                    LauncherRoot(viewModel = viewModel, isDark = isDark)
                }
            }
        }
    }

    /** «Домой», когда лаунчер уже открыт (singleTask) → закрыть всё и вернуться на первую страницу */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME)) viewModel.onHomePressed()
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshBtState(this)
        viewModel.refreshMediaState(this)
        viewModel.updateSystemInfo()
        viewModel.onLauncherResumed()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val isNight = (newConfig.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        viewModel.onSystemNightModeChanged(isNight)
    }
}

private enum class Screen { HOME, SETTINGS }

/**
 * Порядок: приложение, выбранное в настройках → штатный (системная панель эффектов, на FYT — эквалайзер FYT)
 * → встроенный.
 * @return true, если открыто внешнее приложение; false — показать встроенный эквалайзер
 */
private fun openExternalEqualizer(context: Context, savedPkg: String?): Boolean {
    fun launch(pkg: String): Boolean = try {
        context.packageManager.getLaunchIntentForPackage(pkg)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)?.let { context.startActivity(it); true } ?: false
    } catch (_: Exception) { false }

    if (savedPkg != null && launch(savedPkg)) return true
    // Штатный: системная панель эффектов (на FYT — эквалайзер FYT)
    val eqIntent = Intent("android.media.action.DISPLAY_AUDIO_EFFECT_CONTROL_PANEL").apply {
        putExtra("android.media.extra.AUDIO_SESSION", 0)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
        if (eqIntent.resolveActivity(context.packageManager) != null) { context.startActivity(eqIntent); return true }
    } catch (_: Exception) {}
    return false
}

@SuppressLint("WrongConstant")
@Composable
private fun LauncherRoot(viewModel: HomeViewModel, isDark: Boolean) {
    val context        = LocalContext.current
    val allApps        by viewModel.allApps.collectAsState()
    val pinnedApps     by viewModel.pinnedApps.collectAsState()
    val isLoading      by viewModel.isLoading.collectAsState()
    val showLabels     by viewModel.showLabels.collectAsState()
    val pinnedCount    by viewModel.pinnedCount.collectAsState()
    val drawerIconSize by viewModel.drawerIconSize.collectAsState()
    val hideSystemApps by viewModel.hideSystemApps.collectAsState()
    // Часто меняющиеся значения (≈1 Гц): НЕ читаем в корне, иначе весь экран перекомпоновывается
    // каждую секунду. Передаём вниз State, читают только виджеты, которые их показывают.
    val gpsSpeedState   = viewModel.gpsSpeedKmh.collectAsState()
    val gpsBearingState = viewModel.gpsBearing.collectAsState()
    val btDevice       by viewModel.btDeviceName.collectAsState()
    val btConnected    by viewModel.btConnected.collectAsState()
    val wifiConnected  by viewModel.wifiConnected.collectAsState()
    val internetOnline by viewModel.internetOnline.collectAsState()
    val onCellular     by viewModel.onCellular.collectAsState()
    val gpsHasFix      by viewModel.gpsHasFix.collectAsState()
    val btMusicApp     by viewModel.btMusicApp.collectAsState()
    val eqApp          by viewModel.eqApp.collectAsState()
    val mediaTitle     by viewModel.mediaTitle.collectAsState()
    val mediaArtist    by viewModel.mediaArtist.collectAsState()
    val mediaArtwork   by viewModel.mediaArtwork.collectAsState()
    val mediaPlaying   by viewModel.mediaPlaying.collectAsState()
    val mediaPositionState = viewModel.mediaPositionMs.collectAsState()
    val mediaDurationMs by viewModel.mediaDurationMs.collectAsState()
    val wallpaperIndex by viewModel.wallpaperIndex.collectAsState()
    val autoTheme      by viewModel.autoTheme.collectAsState()
    val weatherInfo    by viewModel.weatherInfo.collectAsState()
    val homeWidgets    by viewModel.homeWidgets.collectAsState()
    val uiScale        by viewModel.uiScale.collectAsState()


    // System state
    val batteryLevel   by viewModel.batteryLevel.collectAsState()
    val batteryTemp    by viewModel.batteryTemp.collectAsState()
    val ramUsedMb      by viewModel.ramUsedMb.collectAsState()
    val ramTotalMb     by viewModel.ramTotalMb.collectAsState()
    val cpuTemp        by viewModel.cpuTemp.collectAsState()

    // OBD state
    val obdState       by viewModel.obdState.collectAsState()
    val obdDataState   = viewModel.obdData.collectAsState()
    val obdIp          by viewModel.obdIp.collectAsState()
    val obdPort        by viewModel.obdPort.collectAsState()
    val obdElmVersion  by viewModel.obdElmVersion.collectAsState()
    val obdAutoConnect by viewModel.obdAutoConnect.collectAsState()
    val obdSupportedPids by viewModel.obdSupportedPids.collectAsState()

    // BLE Thermometers
    val thermometers    by viewModel.thermometers.collectAsState()
    val bleScanning     by viewModel.bleScanning.collectAsState()
    val bleFoundDevices by viewModel.bleFoundDevices.collectAsState()

    var currentScreen       by remember { mutableStateOf(Screen.HOME) }
    var showDrawer          by remember { mutableStateOf(false) }
    var pickingSlotIdx      by remember { mutableStateOf<Int?>(null) }
    var mediaWidgetOnScreen by remember { mutableStateOf(false) }
    var showFullscreenPlayer by remember { mutableStateOf(false) }
    var showEqualizer by remember { mutableStateOf(false) }
    val openEq: () -> Unit = { if (!openExternalEqualizer(context, eqApp)) showEqualizer = true }
    var showSetup by remember { mutableStateOf(false) }
    // Кнопка «Домой» (на панели магнитолы или на экране): закрыть всё открытое
    val homeSignal by viewModel.homeSignal.collectAsState()
    LaunchedEffect(homeSignal) {
        if (homeSignal != 0) {
            showDrawer = false; pickingSlotIdx = null; showFullscreenPlayer = false
            showEqualizer = false; currentScreen = Screen.HOME
        }
    }
    var setupDone by remember { mutableStateOf(false) }

    // First launch setup check
    LaunchedEffect(Unit) {
        val prefs = context.getSharedPreferences("launcher", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("setup_done_v1", false)) {
            showSetup = true
        } else {
            setupDone = true
        }
    }

    // Request location permission (after setup dismissed)
    val locationPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) viewModel.startLocationUpdates(context)
    }
    LaunchedEffect(setupDone) {
        if (!setupDone) return@LaunchedEffect
        if (ContextCompat.checkSelfPermission(
                context, Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            viewModel.startLocationUpdates(context)
        } else {
            locationPermLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    // Auto-launch EQ app in background
    LaunchedEffect(setupDone) {
        if (setupDone) viewModel.launchEqInBackground(context)
    }

    BackHandler(enabled = showFullscreenPlayer) { showFullscreenPlayer = false }
    BackHandler(enabled = pickingSlotIdx != null && !showFullscreenPlayer) { pickingSlotIdx = null }
    BackHandler(enabled = showDrawer && pickingSlotIdx == null && !showFullscreenPlayer) { showDrawer = false }
    BackHandler(enabled = currentScreen == Screen.SETTINGS && !showDrawer && pickingSlotIdx == null && !showFullscreenPlayer) { currentScreen = Screen.HOME }
    BackHandler(enabled = currentScreen == Screen.HOME && !showDrawer && pickingSlotIdx == null && !showFullscreenPlayer) { /* launcher stays */ }

    Box(modifier = Modifier.fillMaxSize()) {

        // FYT/SYU: invisible BT Audio widget keeps metadata broadcasts alive
        // 1x1dp, alpha=0 — stays in layout bounds (clipChildren won't kill it)
        viewModel.fytWidgetView?.let { wv ->
            AndroidView(
                // При пересоздании Activity view ещё висит в старом родителе → "child already has a parent"
                factory = { (wv.parent as? android.view.ViewGroup)?.removeView(wv); wv },
                modifier = Modifier.size(1.dp),
                update = { it.alpha = 0f }
            )
        }

        Column(modifier = Modifier.fillMaxSize()) {

            Box(modifier = Modifier.weight(1f).fillMaxSize()) {

                val weather = viewModel.weatherInfo.collectAsState().value
                AnimatedBackground(isDark = isDark, wallpaperIndex = wallpaperIndex, modifier = Modifier.fillMaxSize(),
                    customImage = viewModel.customWallpaper.collectAsState().value,
                    customDim = viewModel.wallpaperDim.collectAsState().value,
                    customPosY = viewModel.wallpaperPosY.collectAsState().value,
                    weatherCode = weather?.weatherCode,
                    weatherNight = weather?.isDay?.not() ?: false)

                // Единый тумблер: эффекты (снег/дождь/гроза) по реальной погоде, на любых обоях
                if (viewModel.weatherFx.collectAsState().value && weather?.weatherCode != null) {
                    com.vladislav.carlauncher.ui.components.WeatherEffectOverlay(
                        weather.weatherCode, isDark, Modifier.fillMaxSize())
                }

                AnimatedContent(
                    targetState = currentScreen,
                    transitionSpec = {
                        (fadeIn(tween(200)) + slideInHorizontally { it / 10 })
                            .togetherWith(fadeOut(tween(150)) + slideOutHorizontally { -it / 10 })
                    },
                    label = "screen"
                ) { screen ->
                    when (screen) {
                        Screen.SETTINGS -> {
                            SettingsScreen(
                                isDark             = isDark,
                                showLabels         = showLabels,
                                autoTheme          = autoTheme,
                                wallpaperIndex     = wallpaperIndex,
                                homeWidgets        = homeWidgets,
                                allApps            = allApps,
                                onThemeChange      = viewModel::setDarkTheme,
                                onShowLabelsChange = viewModel::setShowLabels,
                                pinnedCount        = pinnedCount,
                                onPinnedCountChange = viewModel::setPinnedCount,
                                drawerIconSize     = drawerIconSize,
                                onDrawerIconSizeChange = viewModel::setDrawerIconSize,
                                hideSystemApps     = hideSystemApps,
                                onHideSystemAppsChange = viewModel::setHideSystemApps,
                                onAutoThemeChange  = viewModel::setAutoTheme,
                                onWallpaperChange  = viewModel::setWallpaper,
                                onHomeWidgetsChange = viewModel::setHomeWidgets,
                                onOpenEqualizer    = openEq,
                                eqApp              = eqApp,
                                onEqAppChange      = viewModel::setEqApp,
                                btMusicApp         = btMusicApp,
                                onBtMusicAppChange = viewModel::setBtMusicApp,
                                obdState           = obdState,
                                obdIp              = obdIp,
                                obdPort            = obdPort,
                                obdElmVersion      = obdElmVersion,
                                obdAutoConnect     = obdAutoConnect,
                                obdSupportedPids   = obdSupportedPids,
                                onObdIpChange      = viewModel::setObdIp,
                                onObdPortChange    = viewModel::setObdPort,
                                onObdConnect       = viewModel::connectObd,
                                onObdDisconnect    = viewModel::disconnectObd,
                                onObdAutoConnectChange = viewModel::setObdAutoConnect,
                                thermometers       = thermometers,
                                bleScanning        = bleScanning,
                                bleFoundDevices    = bleFoundDevices,
                                onStartBleScan     = viewModel::startBleScan,
                                onStopBleScan      = viewModel::stopBleScan,
                                onAddThermometer   = viewModel::addThermometer,
                                onRemoveThermometer = viewModel::removeThermometer,
                                uiScale            = uiScale,
                                onUiScaleChange    = viewModel::setUiScale,
                                liteMode           = viewModel.liteMode.collectAsState().value,
                                onLiteModeChange   = viewModel::setLiteMode,
                                customWallpaper    = viewModel.customWallpaper.collectAsState().value,
                                wallpaperDim       = viewModel.wallpaperDim.collectAsState().value,
                                onPickCustomWallpaper = viewModel::setCustomWallpaper,
                                onWallpaperDimChange  = viewModel::setWallpaperDim,
                                wallpaperPosY      = viewModel.wallpaperPosY.collectAsState().value,
                                onWallpaperPosYChange = viewModel::setWallpaperPosY,
                                snowEnabled        = viewModel.weatherFx.collectAsState().value,
                                onSnowChange       = viewModel::setWeatherFx,
                                onDismiss          = { currentScreen = Screen.HOME }
                            )
                        }
                        Screen.HOME -> {
                            HomeScreen(
                                widgets        = homeWidgets,
                                pinnedApps     = pinnedApps,
                                isLoading      = isLoading,
                                isDark         = isDark,
                                showLabels     = showLabels,
                                gpsSpeedKmh    = { gpsSpeedState.value },
                                gpsBearing     = { gpsBearingState.value },
                                weatherInfo    = weatherInfo,
                                mediaTitle     = mediaTitle,
                                mediaArtist    = mediaArtist,
                                mediaArtwork   = mediaArtwork,
                                mediaPlaying   = mediaPlaying,
                                mediaPositionMs = { mediaPositionState.value },
                                mediaDurationMs = mediaDurationMs,
                                batteryLevel   = batteryLevel,
                                batteryTemp    = batteryTemp,
                                ramUsedMb      = ramUsedMb,
                                ramTotalMb     = ramTotalMb,
                                cpuTemp        = cpuTemp,
                                obdState       = obdState,
                                obdData        = { obdDataState.value },
                                thermometers   = thermometers,
                                starline       = viewModel.starline.collectAsState().value,
                                allApps        = allApps,
                                onAppClick     = { pkg -> viewModel.launchApp(pkg) },
                                onOpenDrawer   = { showDrawer = true },
                                onSlotLongPress = { idx -> viewModel.setPinnedSlot(idx, null) },
                                onSlotTap      = { idx -> pickingSlotIdx = idx },
                                onSwapSlots    = { from, to -> viewModel.swapPinnedSlots(from, to) },
                                onSwipeDown    = {},
                                onMoveWidget   = { from, to -> viewModel.swapWidgets(from, to) },
                                onRemoveWidget = { idx -> viewModel.removeWidgetAt(idx) },
                                onMediaWidgetVisible = { mediaWidgetOnScreen = it },
                                onPlayPause = { viewModel.playPause() },
                                onSkipNext  = { viewModel.skipToNext() },
                                onSkipPrev  = { viewModel.skipToPrevious() },
                                onWakeBt    = { viewModel.wakeBtApp() },
                                homeSignal = homeSignal,
                                onOpenFullscreenPlayer = { showFullscreenPlayer = true },
                            )
                        }
                    }
                }
            }

            BottomBar(
                isDark         = isDark,
                onOpenDrawer   = { showDrawer = true },
                onGoHome       = { viewModel.onHomePressed() },
                onOpenSettings = {
                    currentScreen = if (currentScreen == Screen.SETTINGS) Screen.HOME else Screen.SETTINGS
                },
                hideMusic      = currentScreen == Screen.HOME && mediaWidgetOnScreen,
                mediaTitle     = mediaTitle,
                mediaArtist    = mediaArtist,
                mediaArtwork   = mediaArtwork,
                mediaPlaying   = mediaPlaying,
                btDeviceName   = btDevice,
                btConnected    = btConnected,
                obdData        = { obdDataState.value },
                obdConnected   = obdState == com.vladislav.carlauncher.data.Obd2State.CONNECTED,
                starline       = viewModel.starline.collectAsState().value,
                wifiConnected  = wifiConnected,
                internetOnline = internetOnline,
                onCellular     = onCellular,
                gpsHasFix      = gpsHasFix,
                onOpenEqualizer = openEq,
                onPlayPause    = { viewModel.playPause() },
                onSkipPrevious = { viewModel.skipToPrevious() },
                onSkipNext     = { viewModel.skipToNext() },
                onExpandPlayer = { showFullscreenPlayer = true }
            )
        }

        if (showDrawer) {
            AppDrawerScreen(
                apps       = allApps,
                isDark     = isDark,
                iconSizeMode = drawerIconSize,
                onAppClick = { pkg -> viewModel.launchApp(pkg) },
                onDismiss  = { showDrawer = false }
            )
        }


        pickingSlotIdx?.let { slotIdx ->
            val pinnedPkgs = remember(pinnedApps) {
                pinnedApps.mapNotNull { it?.packageName }.toSet()
            }
            AppPickerOverlay(
                apps      = allApps,
                isDark    = isDark,
                slotIndex = slotIdx,
                pinnedPackages = pinnedPkgs,
                onSelect  = { idx, pkg -> viewModel.setPinnedSlot(idx, pkg) },
                onDismiss = { pickingSlotIdx = null }
            )
        }

        if (showFullscreenPlayer) {
            FullscreenPlayerScreen(
                title       = mediaTitle,
                artist      = mediaArtist,
                artwork     = mediaArtwork,
                playing     = mediaPlaying,
                positionMs  = { mediaPositionState.value },
                durationMs  = mediaDurationMs,
                isDark      = isDark,
                onPlayPause = { viewModel.playPause() },
                onSkipNext  = { viewModel.skipToNext() },
                onSkipPrev  = { viewModel.skipToPrevious() },
                onWakeBt    = { viewModel.wakeBtApp() },
                onDismiss   = { showFullscreenPlayer = false }
            )
        }

        if (showEqualizer) {
            androidx.activity.compose.BackHandler { showEqualizer = false }
            com.vladislav.carlauncher.ui.EqualizerScreen(
                isDark = isDark,
                eqSupported = viewModel.eqSupported.collectAsState().value,
                eqEnabled = viewModel.eqEnabled.collectAsState().value,
                bandCount = viewModel.eqBandCount.collectAsState().value,
                bandLevels = viewModel.eqBandLevels.collectAsState().value,
                levelRange = viewModel.eqLevelRange.collectAsState().value,
                centerFreqs = viewModel.eqCenterFreqs.collectAsState().value,
                presetNames = viewModel.eqPresetNames.collectAsState().value,
                selectedPreset = viewModel.selectedPreset.collectAsState().value,
                bassBoostLevel = viewModel.bassBoostLevel.collectAsState().value,
                virtualizerLevel = viewModel.virtualizerLevel.collectAsState().value,
                loudnessGain = viewModel.loudnessGain.collectAsState().value,
                onEqEnabledChange = viewModel::setEqEnabled,
                onBandLevelChange = viewModel::setEqBandLevel,
                onPresetSelect = viewModel::applyEqPreset,
                onBassBoostChange = viewModel::setBassBoost,
                onVirtualizerChange = viewModel::setVirtualizer,
                onLoudnessChange = viewModel::setLoudnessGain,
                onDismiss = { showEqualizer = false }
            )
        }

        if (showSetup) {
            SetupOverlay(
                isDark = isDark,
                onDismiss = {
                    showSetup = false
                    setupDone = true
                    context.getSharedPreferences("launcher", Context.MODE_PRIVATE)
                        .edit().putBoolean("setup_done_v1", true).apply()
                    viewModel.refreshMediaState(context)
                }
            )
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════
// First-launch setup overlay
// ═══════════════════════════════════════════════════════════════════════════
@Composable
internal fun SetupOverlay(isDark: Boolean, onDismiss: () -> Unit) {
    val context = LocalContext.current

    // Re-evaluate on every recomposition (onResume triggers ViewModel state → recompose)
    val nlsEnabled = Settings.Secure.getString(
        context.contentResolver, "enabled_notification_listeners"
    )?.contains(context.packageName) == true

    val canWrite = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
        Settings.System.canWrite(context) else true

    val hasLocation = ContextCompat.checkSelfPermission(
        context, Manifest.permission.ACCESS_FINE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED

    val bg = if (isDark) Color(0xFF0C0C1A) else Color.White
    val cardBg = if (isDark) Color(0xFF151530) else Color(0xFFF2F2F8)
    val textCol = if (isDark) White else LightText
    val subCol = if (isDark) Gray60 else LightTextSub

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.75f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null, onClick = {}
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier
                .fillMaxWidth(0.7f)
                .clip(RoundedCornerShape(24.dp))
                .background(bg)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(Icons.Rounded.Settings, null, tint = Accent,
                modifier = Modifier.size(36.dp))
            Spacer(Modifier.height(8.dp))
            Text("Настройка CarLauncher",
                fontSize = 18.sp, fontWeight = FontWeight.Bold, color = textCol)
            Spacer(Modifier.height(4.dp))
            Text("Выдайте разрешения для полной работы",
                fontSize = 12.sp, color = subCol, textAlign = TextAlign.Center)

            Spacer(Modifier.height(16.dp))

            // ── Permission items ──
            PermissionItem(
                title = "Доступ к уведомлениям",
                desc = "Управление музыкой, треки",
                granted = nlsEnabled,
                isDark = isDark
            ) {
                try {
                    context.startActivity(
                        Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                } catch (_: Exception) {}
            }

            Spacer(Modifier.height(10.dp))

            PermissionItem(
                title = "Изменение настроек",
                desc = "Яркость экрана в шторке",
                granted = canWrite,
                isDark = isDark
            ) {
                try {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_MANAGE_WRITE_SETTINGS,
                            Uri.parse("package:${context.packageName}")
                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                } catch (_: Exception) {}
            }

            Spacer(Modifier.height(10.dp))

            PermissionItem(
                title = "Геолокация",
                desc = "Скорость GPS и погода",
                granted = hasLocation,
                isDark = isDark
            ) {
                // Will be requested after setup closes
            }

            Spacer(Modifier.height(14.dp))

            // ── Default launcher tip ──
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(cardBg)
                    .padding(14.dp)
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Home, null, tint = Accent,
                            modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Лаунчер по умолчанию",
                            fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = textCol)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Нажмите HOME и выберите CarLauncher.\n" +
                        "Или: Factory Settings \u2192 Launcher App (8086)",
                        fontSize = 11.sp, color = subCol, lineHeight = 16.sp
                    )
                }
            }

            Spacer(Modifier.height(18.dp))

            // ── Done button ──
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Accent)
                    .clickable(onClick = onDismiss)
                    .padding(vertical = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("Готово", fontSize = 16.sp, fontWeight = FontWeight.Bold,
                    color = Color.White)
            }
        }
    }
}

@Composable
private fun PermissionItem(
    title: String,
    desc: String,
    granted: Boolean,
    isDark: Boolean,
    onRequest: () -> Unit
) {
    val cardBg = if (isDark) Color(0xFF151530) else Color(0xFFF2F2F8)
    val textCol = if (isDark) White else LightText
    val subCol = if (isDark) Gray60 else LightTextSub

    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(cardBg)
            .clickable(enabled = !granted, onClick = onRequest)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.Error,
            null,
            tint = if (granted) Color(0xFF4CAF50) else Accent,
            modifier = Modifier.size(24.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = textCol)
            Text(desc, fontSize = 11.sp, color = subCol)
        }
        if (!granted) {
            Text("Открыть", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Accent)
        }
    }
}
