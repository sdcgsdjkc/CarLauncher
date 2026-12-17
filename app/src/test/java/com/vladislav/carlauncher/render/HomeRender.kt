package com.vladislav.carlauncher.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.vladislav.carlauncher.data.*
import com.vladislav.carlauncher.ui.HomeScreen
import com.vladislav.carlauncher.ui.components.AnimatedBackground
import com.vladislav.carlauncher.ui.components.BottomBar
import com.vladislav.carlauncher.ui.theme.CarLauncherTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Рендер главного экрана 1280×720 (как на магнитоле) в PNG: ./gradlew testDebugUnitTest */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w1280dp-h720dp-land-mdpi")
class HomeRender {
    @get:Rule val rule = createComposeRule()

    private val out = System.getProperty("render.out") ?: "build/render"

    private fun fakeArt(): Bitmap {
        val b = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint().apply { shader = LinearGradient(0f, 0f, 256f, 256f,
            intArrayOf(0xFFFF7A45.toInt(), 0xFFB5179E.toInt(), 0xFF3A0CA3.toInt()), null, Shader.TileMode.CLAMP) }
        c.drawRect(0f, 0f, 256f, 256f, p)
        p.shader = null; p.color = 0x55FFFFFF; c.drawCircle(170f, 90f, 60f, p)
        return b
    }

    private fun app(name: String, color: Int) = AppInfo(name, "pkg.$name",
        GradientDrawable().apply { shape = GradientDrawable.RECTANGLE; cornerRadius = 24f; setColor(color); setSize(96, 96) })

    private val apps = listOf(
        app("Навигатор", 0xFFFFCC00.toInt()), app("Музыка", 0xFFFF3B30.toInt()),
        app("2ГИС", 0xFF34C759.toInt()), app("YouTube", 0xFFE53935.toInt()),
        app("Telegram", 0xFF2AABEE.toInt()), app("Настройки", 0xFF8E8E93.toInt()),
        app("Браузер", 0xFF4A90E2.toInt()), app("Радио", 0xFFAF52DE.toInt())
    )

    private fun render(name: String, widgets: List<HomeWidgetConfig>, dark: Boolean, lite: Int = 0, wall: Int = 0, starline: com.vladislav.carlauncher.data.StarlineState? = null, ha: com.vladislav.carlauncher.data.HaState? = null) {
        val art = fakeArt()
        rule.setContent {
            androidx.compose.runtime.CompositionLocalProvider(com.vladislav.carlauncher.ui.theme.LocalLiteMode provides lite) {
            CarLauncherTheme(isDark = dark) {
                Box(Modifier.fillMaxSize()) {
                    AnimatedBackground(isDark = dark, wallpaperIndex = wall, modifier = Modifier.fillMaxSize())
                    Column(Modifier.fillMaxSize()) {
                        Box(Modifier.weight(1f).fillMaxWidth()) {
                            HomeScreen(
                                widgets = widgets, pinnedApps = apps, isLoading = false, isDark = dark,
                                showLabels = true, gpsSpeedKmh = { 64 }, gpsBearing = { 135f },
                                weatherInfo = WeatherInfo(-7.4f, 71, 14f, isDay = false, feelsC = -13f),
                                mediaTitle = "Blinding Lights", mediaArtist = "The Weeknd",
                                mediaArtwork = art, mediaPlaying = true,
                                mediaPositionMs = { 95_000L }, mediaDurationMs = 200_000L,
                                batteryLevel = 100, batteryTemp = 31f, ramUsedMb = 2140, ramTotalMb = 3780, cpuTemp = 47f,
                                obdState = Obd2State.CONNECTED,
                                obdData = { Obd2Data(rpm = 2350, voltage = 14.2f, coolantTemp = 89, engineLoad = 34,
                                    throttle = 18, intakeTemp = 12, fuelLevel = 41, obdSpeed = 64, runTimeSecs = 1520) },
                                thermometers = listOf(
                                    BleThermometer("A", "LYWSD03", "Салон", 21.6f, 38, 87, true),
                                    BleThermometer("B", "LYWSD03", "Улица", -7.9f, 81, 64, true)),
                                starline = starline, ha = ha,
                                allApps = apps, onAppClick = {}, onOpenDrawer = {}, onSlotLongPress = {},
                                onSlotTap = {}, onSwapSlots = { _, _ -> }, onSwipeDown = {}
                            )
                        }
                        BottomBar(isDark = dark, onOpenDrawer = {}, onOpenSettings = {},
                            hideMusic = widgets.any { it.type == WidgetType.MEDIA },
                            mediaTitle = "Blinding Lights", mediaArtist = "The Weeknd", mediaArtwork = art,
                            mediaPlaying = true, btConnected = true, btDeviceName = "iPhone",
                            obdConnected = true, obdData = { Obd2Data(voltage = 14.2f, coolantTemp = 89) },
                            wifiConnected = false, internetOnline = true, onCellular = true, gpsHasFix = true)
                    }
                }
            }
        }
        }
        rule.onRoot().captureRoboImage("$out/$name.png")
    }

    private val set1 = listOf(
        HomeWidgetConfig(WidgetType.SPEED, 1, 2), HomeWidgetConfig(WidgetType.MEDIA, 2, 2),
        HomeWidgetConfig(WidgetType.APPS, 1, 2))
    private val set2 = listOf(
        HomeWidgetConfig(WidgetType.WEATHER, 1, 1), HomeWidgetConfig(WidgetType.CLOCK, 1, 1),
        HomeWidgetConfig(WidgetType.OBD, 2, 2), HomeWidgetConfig(WidgetType.NAV, 1, 1),
        HomeWidgetConfig(WidgetType.SYSTEM, 1, 1))
    private val set3 = listOf(
        HomeWidgetConfig(WidgetType.THERMOMETER, 1, 2), HomeWidgetConfig(WidgetType.WEATHER, 1, 2),
        HomeWidgetConfig(WidgetType.CLOCK, 2, 1), HomeWidgetConfig(WidgetType.SPEED, 1, 1),
        HomeWidgetConfig(WidgetType.NAV, 1, 1))

    @Test fun home1_dark() = render("home1_dark", set1, true)
    @Test fun home2_dark() = render("home2_dark", set2, true)
    @Test fun home3_dark() = render("home3_dark", set3, true)
    @Test fun home1_light() = render("home1_light", set1, false)
    @Test fun media_tall() = render("media_tall_wide", listOf(HomeWidgetConfig(WidgetType.MEDIA, 1, 2), HomeWidgetConfig(WidgetType.MEDIA, 2, 1), HomeWidgetConfig(WidgetType.MEDIA, 1, 1)), true)
    @Test fun apps_full() = render("apps_full_4x2", listOf(HomeWidgetConfig(WidgetType.APPS, 4, 2)), true)
    @Test fun starline_wide() = render("starline_wide", listOf(HomeWidgetConfig(WidgetType.STARLINE, 2, 1), HomeWidgetConfig(WidgetType.SPEED, 1, 1), HomeWidgetConfig(WidgetType.APPS, 1, 2)), true,
        starline = com.vladislav.carlauncher.data.StarlineState(engineTempC = 59, cabinTempC = 23, voltage = 12.9f, ok = true))
    @Test fun starline_small() = render("starline_small", listOf(HomeWidgetConfig(WidgetType.STARLINE, 1, 1), HomeWidgetConfig(WidgetType.SPEED, 1, 1), HomeWidgetConfig(WidgetType.CLOCK, 2, 1), HomeWidgetConfig(WidgetType.APPS, 1, 2), HomeWidgetConfig(WidgetType.WEATHER, 1, 1)), true, starline = com.vladislav.carlauncher.data.StarlineState(engineTempC = 59, cabinTempC = 23, voltage = 12.9f, ok = true))
    @Test fun starline_large() = render("starline_large", listOf(HomeWidgetConfig(WidgetType.STARLINE, 2, 2), HomeWidgetConfig(WidgetType.APPS, 1, 2), HomeWidgetConfig(WidgetType.SPEED, 1, 2)), true, starline = com.vladislav.carlauncher.data.StarlineState(engineTempC = 59, cabinTempC = 23, voltage = 12.9f, ok = true))
    @Test fun starline_tall() = render("starline_tall", listOf(HomeWidgetConfig(WidgetType.STARLINE, 1, 2), HomeWidgetConfig(WidgetType.MEDIA, 2, 2), HomeWidgetConfig(WidgetType.CLOCK, 1, 2)), true,
        starline = com.vladislav.carlauncher.data.StarlineState(engineTempC = 59, cabinTempC = 23, voltage = 12.9f, ok = true))
    private val haDemo = com.vladislav.carlauncher.data.HaState(ok = true, lights = listOf(
        com.vladislav.carlauncher.data.HaLight("light.ves_svet", "Весь свет", true),
        com.vladislav.carlauncher.data.HaLight("light.kukhnia_svet", "Свет кухня", true),
        com.vladislav.carlauncher.data.HaLight("light.kukhnia_lenta", "Лента тёплая", false),
        com.vladislav.carlauncher.data.HaLight("light.spalnia_svet", "Свет комната", false),
        com.vladislav.carlauncher.data.HaLight("light.spalnia_lampa", "Прикроватная лампа", true)))
    @Test fun ha_large() = render("ha_large", listOf(HomeWidgetConfig(WidgetType.HOME_ASSISTANT, 2, 2), HomeWidgetConfig(WidgetType.MEDIA, 2, 2)), true, ha = haDemo)
    @Test fun ha_wide() = render("ha_wide", listOf(HomeWidgetConfig(WidgetType.HOME_ASSISTANT, 2, 1), HomeWidgetConfig(WidgetType.SPEED, 1, 1), HomeWidgetConfig(WidgetType.APPS, 1, 2), HomeWidgetConfig(WidgetType.CLOCK, 2, 1)), true, ha = haDemo)
    @Test fun ha_tall() = render("ha_tall", listOf(HomeWidgetConfig(WidgetType.HOME_ASSISTANT, 1, 2), HomeWidgetConfig(WidgetType.MEDIA, 2, 2), HomeWidgetConfig(WidgetType.APPS, 1, 2)), true, ha = haDemo)
    @Test fun ha_light_theme() = render("ha_light_theme", listOf(HomeWidgetConfig(WidgetType.HOME_ASSISTANT, 2, 2), HomeWidgetConfig(WidgetType.WEATHER, 1, 2), HomeWidgetConfig(WidgetType.CLOCK, 1, 2)), false, ha = haDemo)
    @Test fun ha_small() = render("ha_small", listOf(HomeWidgetConfig(WidgetType.HOME_ASSISTANT, 1, 1), HomeWidgetConfig(WidgetType.SPEED, 1, 1), HomeWidgetConfig(WidgetType.MEDIA, 2, 2), HomeWidgetConfig(WidgetType.CLOCK, 1, 1), HomeWidgetConfig(WidgetType.WEATHER, 1, 1)), true, ha = haDemo)
    @Test fun ha_offline() = render("ha_offline", listOf(HomeWidgetConfig(WidgetType.HOME_ASSISTANT, 1, 1), HomeWidgetConfig(WidgetType.SPEED, 1, 1), HomeWidgetConfig(WidgetType.MEDIA, 2, 2)), true,
        ha = com.vladislav.carlauncher.data.HaState(ok = false, error = "Нет связи с домом"))
    @Test fun apps_big() = render("apps_big_2x2", listOf(HomeWidgetConfig(WidgetType.APPS, 2, 2), HomeWidgetConfig(WidgetType.APPS, 2, 1), HomeWidgetConfig(WidgetType.APPS, 1, 1)), true)
    private val slCar = com.vladislav.carlauncher.data.StarlineState(engineTempC = 86, cabinTempC = 21, voltage = 14.1f, ok = true)
    @Test fun car_large() = render("car_large", listOf(HomeWidgetConfig(WidgetType.CAR, 2, 2), HomeWidgetConfig(WidgetType.MEDIA, 2, 2)), true, starline = slCar)
    @Test fun car_large_open() = render("car_large_open", listOf(HomeWidgetConfig(WidgetType.CAR, 2, 2), HomeWidgetConfig(WidgetType.MEDIA, 2, 2)), true, starline = slCar.copy(doorsOpen = true))
    @Test fun car_wide() = render("car_wide", listOf(HomeWidgetConfig(WidgetType.CAR, 2, 1), HomeWidgetConfig(WidgetType.SPEED, 1, 1), HomeWidgetConfig(WidgetType.APPS, 1, 2), HomeWidgetConfig(WidgetType.CLOCK, 2, 1)), true, starline = slCar)
    @Test fun car_tall() = render("car_tall", listOf(HomeWidgetConfig(WidgetType.CAR, 1, 2), HomeWidgetConfig(WidgetType.MEDIA, 2, 2), HomeWidgetConfig(WidgetType.CLOCK, 1, 2)), true, starline = slCar)
    @Test fun car_small() = render("car_small", listOf(HomeWidgetConfig(WidgetType.CAR, 1, 1), HomeWidgetConfig(WidgetType.SPEED, 1, 1), HomeWidgetConfig(WidgetType.MEDIA, 2, 2)), true, starline = slCar)
    @Test fun car_light() = render("car_light", listOf(HomeWidgetConfig(WidgetType.CAR, 2, 2), HomeWidgetConfig(WidgetType.WEATHER, 1, 2), HomeWidgetConfig(WidgetType.CLOCK, 1, 2)), false, starline = slCar.copy(doorsOpen = true))
    @Test fun home2_light() = render("home2_light", set2, false)
    @Test fun home3_light() = render("home3_light", set3, false)
    @Test fun wall_city() = render("wall_1_city", set3, true, wall = 1)
    @Test fun wall_aurora() = render("wall_2_aurora", set2, true, wall = 2)
    @Test fun wall_sunset() = render("wall_3_sunset", set1, true, wall = 3)
    @Test fun wall_neon_light() = render("wall_5_neon_light", set2, false, wall = 5)
    @Test fun home1_lite1() = render("home1_lite1", set1, true, lite = 1)
    @Test fun home2_lite2() = render("home2_lite2", set2, true, lite = 2)
}
