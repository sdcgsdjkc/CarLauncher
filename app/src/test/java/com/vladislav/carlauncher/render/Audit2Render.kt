package com.vladislav.carlauncher.render

import android.graphics.drawable.GradientDrawable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.click
import com.github.takahirom.roborazzi.captureRoboImage
import com.vladislav.carlauncher.data.*
import com.vladislav.carlauncher.ui.HomeScreen
import com.vladislav.carlauncher.ui.SettingsScreen
import com.vladislav.carlauncher.ui.components.AnimatedBackground
import com.vladislav.carlauncher.ui.components.BottomBar
import com.vladislav.carlauncher.ui.theme.CarLauncherTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Аудит 2: экраны, не покрытые другими рендерами (ненастроенные виджеты, раздел Home Assistant). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w1280dp-h720dp-land-mdpi")
class Audit2Render {
    @get:Rule val rule = createComposeRule()
    private val out = System.getProperty("render.out") ?: "build/render"

    private fun app(name: String, color: Int) = AppInfo(name, "pkg.$name",
        GradientDrawable().apply { cornerRadius = 24f; setColor(color); setSize(96, 96) })
    private val apps = listOf(app("Навигатор", 0xFFFFCC00.toInt()), app("Музыка", 0xFFFF3B30.toInt()),
        app("2ГИС", 0xFF34C759.toInt()), app("YouTube", 0xFFE53935.toInt()))

    private fun home(name: String, widgets: List<HomeWidgetConfig>, starline: StarlineState?, ha: HaState?,
                     dark: Boolean = true, longPressAt: androidx.compose.ui.geometry.Offset? = null) {
        rule.setContent {
            CarLauncherTheme(isDark = dark) {
                Box(Modifier.fillMaxSize()) {
                    AnimatedBackground(isDark = dark, modifier = Modifier.fillMaxSize())
                    Column(Modifier.fillMaxSize()) {
                        Box(Modifier.weight(1f).fillMaxWidth()) {
                            HomeScreen(
                                widgets = widgets, pinnedApps = apps, isLoading = false, isDark = dark,
                                showLabels = true, gpsSpeedKmh = { 64 }, gpsBearing = { 135f },
                                weatherInfo = WeatherInfo(-7.4f, 71, 14f, isDay = false, feelsC = -13f),
                                mediaTitle = "Воспроизведение", mediaArtist = "", mediaArtwork = null, mediaPlaying = false,
                                mediaPositionMs = { 0L }, mediaDurationMs = 0L,
                                batteryLevel = 100, batteryTemp = 31f, ramUsedMb = 2140, ramTotalMb = 3780, cpuTemp = 47f,
                                obdState = Obd2State.DISCONNECTED, obdData = { Obd2Data() },
                                thermometers = emptyList(),
                                starline = starline, ha = ha,
                                allApps = apps, onAppClick = {}, onOpenDrawer = {}, onSlotLongPress = {},
                                onSlotTap = {}, onSwapSlots = { _, _ -> }, onSwipeDown = {}
                            )
                        }
                        BottomBar(isDark = dark, onOpenDrawer = {}, onOpenSettings = {}, backEnabled = longPressAt != null,
                            hideMusic = false, mediaTitle = "Воспроизведение", mediaArtist = "Нет медиа", mediaArtwork = null,
                            mediaPlaying = false, btConnected = false, btDeviceName = "",
                            obdConnected = false, obdData = { Obd2Data() },
                            wifiConnected = false, internetOnline = true, onCellular = true, gpsHasFix = true)
                    }
                }
            }
        }
        if (longPressAt != null) {
            rule.onRoot().performTouchInput { longClick(longPressAt) }
            rule.waitForIdle()
        }
        rule.onRoot().captureRoboImage("$out/$name.png")
    }

    @Test fun a2_unconfigured_light() = home("a2_unconfigured_light", listOf(
        HomeWidgetConfig(WidgetType.STARLINE, 1, 1), HomeWidgetConfig(WidgetType.HOME_ASSISTANT, 1, 1),
        HomeWidgetConfig(WidgetType.THERMOMETER, 1, 1), HomeWidgetConfig(WidgetType.OBD, 1, 1),
        HomeWidgetConfig(WidgetType.CAR, 2, 1), HomeWidgetConfig(WidgetType.MEDIA, 2, 1)), null, null, dark = false)
    // Две страницы — видны точки страниц
    @Test fun a2_pages() = home("a2_pages", listOf(
        HomeWidgetConfig(WidgetType.SPEED, 1, 2), HomeWidgetConfig(WidgetType.MEDIA, 2, 2), HomeWidgetConfig(WidgetType.APPS, 1, 2),
        HomeWidgetConfig(WidgetType.CLOCK, 2, 2), HomeWidgetConfig(WidgetType.WEATHER, 2, 2)), null, null)
    @Test fun a2_pages_light() = home("a2_pages_light", listOf(
        HomeWidgetConfig(WidgetType.SPEED, 1, 2), HomeWidgetConfig(WidgetType.MEDIA, 2, 2), HomeWidgetConfig(WidgetType.APPS, 1, 2),
        HomeWidgetConfig(WidgetType.CLOCK, 2, 2), HomeWidgetConfig(WidgetType.WEATHER, 2, 2)), null, null, dark = false)
    // Долгое нажатие на иконку в «Приложениях» — режим перестановки с подсказкой сверху
    @Test fun a2_slot_swap() = home("a2_slot_swap", listOf(
        HomeWidgetConfig(WidgetType.APPS, 2, 2), HomeWidgetConfig(WidgetType.CLOCK, 2, 2)), null, null,
        longPressAt = androidx.compose.ui.geometry.Offset(170f, 190f))
    // Режим правки с выбранным виджетом: «+ Виджет», «Размер», «Готово»
    @Test fun a2_edit_selected() {
        home("a2_edit_selected", listOf(HomeWidgetConfig(WidgetType.SPEED, 1, 2), HomeWidgetConfig(WidgetType.MEDIA, 2, 2),
            HomeWidgetConfig(WidgetType.CLOCK, 1, 2)), null, null, longPressAt = androidx.compose.ui.geometry.Offset(160f, 300f))
        rule.onRoot().performTouchInput { click(androidx.compose.ui.geometry.Offset(160f, 300f)) }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("$out/a2_edit_selected.png")
    }

    @Test fun a2_unconfigured() = home("a2_unconfigured", listOf(
        HomeWidgetConfig(WidgetType.STARLINE, 1, 1), HomeWidgetConfig(WidgetType.HOME_ASSISTANT, 1, 1),
        HomeWidgetConfig(WidgetType.THERMOMETER, 1, 1), HomeWidgetConfig(WidgetType.OBD, 1, 1),
        HomeWidgetConfig(WidgetType.CAR, 2, 1), HomeWidgetConfig(WidgetType.MEDIA, 2, 1)), null, null)

    @Test fun a2_starline_err() = home("a2_starline_err", listOf(
        HomeWidgetConfig(WidgetType.STARLINE, 1, 1), HomeWidgetConfig(WidgetType.HOME_ASSISTANT, 1, 1),
        HomeWidgetConfig(WidgetType.CAR, 2, 1), HomeWidgetConfig(WidgetType.APPS, 2, 1)),
        StarlineState(ok = false, error = "Нет сессии slnet"), HaState(ok = false, error = "HA недоступен (502)"))

    @Composable private fun settings(section: Int, ha: HaState?, dark: Boolean = true,
                                     sl: StarlineState? = null, slInfo: com.vladislav.carlauncher.ui.StarlineStatusInfo? = null) {
        SettingsScreen(isDark = dark, showLabels = true, autoTheme = true, wallpaperIndex = 0,
            homeWidgets = listOf(HomeWidgetConfig(WidgetType.SPEED, 1, 2)), allApps = apps, onThemeChange = {}, onShowLabelsChange = {},
            pinnedCount = 6, onPinnedCountChange = {}, drawerIconSize = 1, onDrawerIconSizeChange = {},
            hideSystemApps = true, onHideSystemAppsChange = {}, onAutoThemeChange = {}, onWallpaperChange = {},
            onHomeWidgetsChange = {}, onOpenEqualizer = {}, eqApp = "pkg.Музыка", onEqAppChange = {}, btMusicApp = "pkg.Музыка",
            onBtMusicAppChange = {}, obdState = Obd2State.ERROR, obdIp = "192.168.0.10", obdPort = 35000,
            obdElmVersion = "", obdSupportedPids = 0, onObdIpChange = {}, onObdPortChange = {},
            onObdConnect = {}, onObdDisconnect = {},
            thermometers = emptyList(), bleScanning = false, bleFoundDevices = emptyList(), onStartBleScan = {}, onStopBleScan = {},
            onAddThermometer = { _, _, _ -> }, onRemoveThermometer = {},
            haAllLights = ha, haSelected = listOf("light.kukhnia_svet"),
            starline = sl, starlineInfo = slInfo,
            startSection = section, onDismiss = {})
    }
    private fun shot(name: String, dark: Boolean = true, content: @Composable () -> Unit) {
        rule.setContent { CarLauncherTheme(isDark = dark) { Box(Modifier.fillMaxSize()) { content() } } }
        rule.onRoot().captureRoboImage("$out/$name.png")
    }
    private val haDemo = HaState(ok = true, lights = listOf(
        HaLight("light.ves_svet", "Весь свет", true), HaLight("light.kukhnia_svet", "Свет кухня", true),
        HaLight("light.spalnia_lampa", "Прикроватная лампа", false)))
    @Test fun a2_ha_settings() = shot("a2_ha_settings") { settings(10, haDemo) }
    @Test fun a2_ha_settings_err() = shot("a2_ha_settings_err") { settings(10, HaState(ok = false, error = "Неверный токен")) }
    @Test fun a2_sound_set() = shot("a2_sound_set") { settings(5, null) }
    @Test fun a2_obd_err() = shot("a2_obd_err") { settings(6, null) }
    @Test fun a2_obd_err_light() = shot("a2_obd_err_light", dark = false) { settings(6, null, dark = false) }
    @Test fun a2_sound_light() = shot("a2_sound_light", dark = false) { settings(5, null, dark = false) }
    @Test fun a2_ha_light() = shot("a2_ha_light", dark = false) { settings(10, haDemo, dark = false) }
    @Test fun a2_system() = shot("a2_system") { settings(8, null) }
    @Test fun a2_system_light() = shot("a2_system_light", dark = false) { settings(8, null, dark = false) }
    @Test fun a2_theme_light() = shot("a2_theme_light", dark = false) { settings(0, null, dark = false) }
    @Test fun a2_launcher_light() = shot("a2_launcher_light", dark = false) { settings(3, null, dark = false) }
    private val slOk = StarlineState(engineTempC = 59, cabinTempC = 23, voltage = 12.9f, ok = true)
    private val slInfo = com.vladislav.carlauncher.ui.StarlineStatusInfo(true, 412, 1000, 60_000L)
    @Test fun a2_starline_settings() = shot("a2_starline_settings") { settings(11, null, sl = slOk, slInfo = slInfo) }
    @Test fun a2_starline_settings_light() = shot("a2_starline_settings_light", dark = false) {
        settings(11, null, dark = false, sl = StarlineState(ok = false, error = "Нет сессии slnet"), slInfo = slInfo.copy(requestsToday = 905, intervalMs = 300_000L)) }
    @Test fun a2_starline_settings_none() = shot("a2_starline_settings_none") {
        settings(11, null, slInfo = com.vladislav.carlauncher.ui.StarlineStatusInfo(false, 0, 1000, 60_000L)) }
    // Долгое нажатие в списке приложений — меню
    @Test fun a2_drawer_menu() {
        rule.setContent { CarLauncherTheme(isDark = true) { Box(Modifier.fillMaxSize()) {
            com.vladislav.carlauncher.ui.AppDrawerScreen(apps, true, 1, {}, {}) } } }
        rule.onNodeWithText("Музыка").performTouchInput { longClick() }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("$out/a2_drawer_menu.png")
    }
    @Test fun a2_drawer_menu_light() {
        rule.setContent { CarLauncherTheme(isDark = false) { Box(Modifier.fillMaxSize()) {
            com.vladislav.carlauncher.ui.AppDrawerScreen(apps, false, 1, {}, {}) } } }
        rule.onNodeWithText("Музыка").performTouchInput { longClick() }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("$out/a2_drawer_menu_light.png")
    }
    @Test fun a2_setup_light() = shot("a2_setup_light", dark = false) { com.vladislav.carlauncher.SetupOverlay(false) {} }
}
