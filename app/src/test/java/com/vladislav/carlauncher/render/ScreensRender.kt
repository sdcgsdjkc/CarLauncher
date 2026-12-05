package com.vladislav.carlauncher.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.captureRoboImage
import com.vladislav.carlauncher.data.*
import com.vladislav.carlauncher.ui.*
import com.vladislav.carlauncher.ui.components.AnimatedBackground
import com.vladislav.carlauncher.ui.components.WALLPAPER_WEATHER
import com.vladislav.carlauncher.ui.components.WeatherEffectOverlay
import com.vladislav.carlauncher.ui.components.QuickSettingsPanel
import com.vladislav.carlauncher.ui.theme.CarLauncherTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w1280dp-h720dp-land-mdpi")
class ScreensRender {
    @get:Rule val rule = createComposeRule()
    private val out = "build/render"

    private fun art(): Bitmap {
        val b = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
        val p = Paint().apply { shader = LinearGradient(0f, 0f, 256f, 256f,
            intArrayOf(0xFFFF7A45.toInt(), 0xFFB5179E.toInt(), 0xFF3A0CA3.toInt()), null, Shader.TileMode.CLAMP) }
        Canvas(b).drawRect(0f, 0f, 256f, 256f, p); return b
    }
    private fun app(n: String, c: Int) = AppInfo(n, "pkg.$n",
        GradientDrawable().apply { cornerRadius = 24f; setColor(c); setSize(96, 96) })
    private val apps = listOf("Навигатор" to 0xFFFFCC00, "Музыка" to 0xFFFF3B30, "2ГИС" to 0xFF34C759,
        "YouTube" to 0xFFE53935, "Telegram" to 0xFF2AABEE, "Настройки" to 0xFF8E8E93, "Браузер" to 0xFF4A90E2,
        "Радио" to 0xFFAF52DE, "Камера" to 0xFF555555, "Файлы" to 0xFFFF9500, "Погода" to 0xFF5AC8FA,
        "Bluetooth" to 0xFF007AFF, "Видео" to 0xFFFF2D55, "Калькулятор" to 0xFF8E8E93, "Почта" to 0xFF0A84FF,
        "Яндекс Музыка" to 0xFFFFDB4D, "Telegram X" to 0xFF2AABEE, "Spotify" to 0xFF1DB954)
        .map { app(it.first, it.second.toInt()) }

    private fun shot(name: String, content: @Composable () -> Unit) {
        rule.setContent {
            CarLauncherTheme(isDark = true) {
                Box(Modifier.fillMaxSize()) {
                    AnimatedBackground(isDark = true, modifier = Modifier.fillMaxSize())
                    content()
                }
            }
        }
        rule.onRoot().captureRoboImage("$out/$name.png")
    }

    @Test fun player() = shot("player") {
        FullscreenPlayerScreen("Blinding Lights", "The Weeknd", art(), true, { 95_000L }, 200_000L, true,
            {}, {}, {}, {}, {})
    }
    @Test fun drawer() = shot("drawer") { AppDrawerScreen(apps, true, 1, {}, {}) }
    @Test fun quick() = shot("quick") { QuickSettingsPanel(true, {}, {}) }
    @Test fun eq() = shot("eq") {
        EqualizerScreen(true, true, true, 5, listOf(300, 150, 0, -100, 250), -1500 to 1500,
            listOf(60, 230, 910, 3600, 14000), listOf("Normal", "Rock", "Pop", "Jazz"), 1, 400, 200, 0,
            {}, { _, _ -> }, {}, {}, {}, {}, {})
    }
    @Test fun settings2_open() {
        settingsContent(2)
        rule.onAllNodes(androidx.compose.ui.test.hasText("Медиаплеер"))[1].performClick()
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("$out/settings_2_open.png")
    }
    private fun settingsContent(section: Int) = rule.setContent {
        CarLauncherTheme(isDark = true) { Box(Modifier.fillMaxSize()) { settingsUi(section) } }
    }
    private fun settings(section: Int) = shot("settings_$section") { settingsUi(section) }
    @Composable private fun settingsUi(section: Int, dark: Boolean = true) {
        SettingsScreen(isDark = dark, showLabels = true, autoTheme = true, wallpaperIndex = 0,
            homeWidgets = listOf(HomeWidgetConfig(WidgetType.SPEED, 1, 2), HomeWidgetConfig(WidgetType.MEDIA, 2, 2), HomeWidgetConfig(WidgetType.APPS, 1, 2), HomeWidgetConfig(WidgetType.WEATHER, 1, 1), HomeWidgetConfig(WidgetType.CLOCK, 1, 1), HomeWidgetConfig(WidgetType.OBD, 2, 2)), allApps = apps, onThemeChange = {}, onShowLabelsChange = {},
            pinnedCount = 6, onPinnedCountChange = {}, drawerIconSize = 1, onDrawerIconSizeChange = {},
            hideSystemApps = true, onHideSystemAppsChange = {}, onAutoThemeChange = {}, onWallpaperChange = {},
            onHomeWidgetsChange = {}, onOpenEqualizer = {}, eqApp = null, onEqAppChange = {}, btMusicApp = null,
            onBtMusicAppChange = {}, obdState = Obd2State.CONNECTED, obdIp = "192.168.0.10", obdPort = 35000,
            obdElmVersion = "ELM327 v1.5", obdSupportedPids = 24, onObdIpChange = {}, onObdPortChange = {},
            onObdConnect = {}, onObdDisconnect = {},
            thermometers = listOf(BleThermometer("A4:C1:38:00:11:22", "LYWSD03", "Салон", 21.6f, 38, 87, true)),
            bleScanning = false, bleFoundDevices = emptyList(), onStartBleScan = {}, onStopBleScan = {},
            onAddThermometer = { _, _, _ -> }, onRemoveThermometer = {}, startSection = section, onDismiss = {})
    }
    @Test fun audit_launcher() = settings(3)
    @Test fun audit_thermo() = settings(7)
    @Test fun audit_system() = settings(8)
    @Test fun audit_about() = settings(9)
    private fun weatherShot(name: String, code: Int, night: Boolean = false, dark: Boolean = true) {
        rule.setContent {
            CarLauncherTheme(isDark = dark) {
                Box(Modifier.fillMaxSize()) {
                    AnimatedBackground(isDark = dark, wallpaperIndex = WALLPAPER_WEATHER,
                        modifier = Modifier.fillMaxSize(), weatherCode = code, weatherNight = night)
                }
            }
        }
        rule.onRoot().captureRoboImage("$out/$name.png")
    }
    @Test fun w_clear_day() = weatherShot("w_clear_day", 0, night = false)
    @Test fun w_clear_night() = weatherShot("w_clear_night", 0, night = true)
    @Test fun w_clouds() = weatherShot("w_clouds", 3)
    @Test fun w_rain() = weatherShot("w_rain", 63)
    @Test fun w_snow() = weatherShot("w_snow", 73)
    @Test fun w_fog() = weatherShot("w_fog", 45)
    @Test fun w_thunder() = weatherShot("w_thunder", 95)
    @Test fun w_rain_light() = weatherShot("w_rain_light", 63, dark = false)
    @Test fun w_display() = settings(4)
    @Test fun w_display_light() = shotLight("w_display_light") { settingsUi(4, dark = false) }
    @Test fun w_clear_day_light() = weatherShot("w_clear_day_light", 0, night = false, dark = false)
    @Test fun w_snow_light() = weatherShot("w_snow_light", 73, dark = false)
    @Test fun w_clouds_light() = weatherShot("w_clouds_light", 3, dark = false)

    private fun volumeShot(name: String, vol: Int, muted: Boolean, dark: Boolean, bg: Int) {
        val d = 2f; val m = 16 * d
        val w = ((560 + 32) * d).toInt(); val h = ((84 + 32) * d).toInt()
        val bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp); cv.drawColor(bg)
        com.vladislav.carlauncher.ui.drawVolumeBar(cv, w.toFloat(), h.toFloat(), d, m, vol, 36, muted, dark)
        java.io.File(out).mkdirs()
        java.io.FileOutputStream("$out/$name.png").use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
    @Test fun volume_dark() = volumeShot("volume_dark", 16, false, true, 0xFF0B0D22.toInt())
    @Test fun volume_light() = volumeShot("volume_light", 22, false, false, 0xFFEAECF4.toInt())
    @Test fun volume_muted() = volumeShot("volume_muted", 8, true, true, 0xFF0B0D22.toInt())

    @Test fun audit_picker() = shot("audit_picker") { AppPickerOverlay(apps, true, 2, emptySet(), { _, _ -> }, {}) }
    @Test fun audit_setup() = shot("audit_setup") { com.vladislav.carlauncher.SetupOverlay(true) {} }
    @Test fun audit_drawer_light() = shotLight("audit_drawer_light") { AppDrawerScreen(apps, false, 1, {}, {}) }
    @Test fun audit_player_light() = shotLight("audit_player_light") {
        FullscreenPlayerScreen("Blinding Lights", "The Weeknd", art(), true, { 95_000L }, 200_000L, false, {}, {}, {}, {}, {})
    }
    @Test fun audit_eq_light() = shotLight("audit_eq_light") {
        EqualizerScreen(false, true, true, 5, listOf(300, 150, 0, -100, 250), -1500 to 1500,
            listOf(60, 230, 910, 3600, 14000), listOf("Normal", "Rock", "Pop", "Jazz"), 1, 400, 200, 0,
            {}, { _, _ -> }, {}, {}, {}, {}, {})
    }
    private fun shotLight(name: String, content: @Composable () -> Unit) {
        rule.setContent {
            CarLauncherTheme(isDark = false) {
                Box(Modifier.fillMaxSize()) {
                    AnimatedBackground(isDark = false, modifier = Modifier.fillMaxSize())
                    content()
                }
            }
        }
        rule.onRoot().captureRoboImage("$out/$name.png")
    }
    @Test fun settings0() = settings(0)
    @Test fun settings1() = settings(1)
    @Test fun settings2() = settings(2)
    @Test fun settings4() = settings(4)
    @Test fun settings5() = settings(5)
    @Test fun settings6() = settings(6)
}
