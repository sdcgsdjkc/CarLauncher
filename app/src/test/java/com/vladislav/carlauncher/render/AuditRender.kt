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
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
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

/**
 * Временные рендеры для UI/UX-аудита (состояния «нет связи/нет данных», светлая тема, режим правки).
 * Отдельный файл — легко удалить. Только фейковые данные, без сети.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w1280dp-h720dp-land-mdpi")
class AuditRender {
    @get:Rule val rule = createComposeRule()
    private val out = System.getProperty("render.out") ?: "build/render"

    private fun fakeArt(): Bitmap {
        val b = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint().apply { shader = LinearGradient(0f, 0f, 256f, 256f,
            intArrayOf(0xFFFF7A45.toInt(), 0xFFB5179E.toInt(), 0xFF3A0CA3.toInt()), null, Shader.TileMode.CLAMP) }
        c.drawRect(0f, 0f, 256f, 256f, p)
        return b
    }

    private fun app(name: String, color: Int) = AppInfo(name, "pkg.$name",
        GradientDrawable().apply { shape = GradientDrawable.RECTANGLE; cornerRadius = 24f; setColor(color); setSize(96, 96) })

    private val apps = listOf(
        app("Навигатор", 0xFFFFCC00.toInt()), app("Музыка", 0xFFFF3B30.toInt()),
        app("2ГИС", 0xFF34C759.toInt()), app("YouTube", 0xFFE53935.toInt()))

    private fun render(
        name: String, widgets: List<HomeWidgetConfig>, dark: Boolean,
        starline: StarlineState? = null, ha: HaState? = null,
        obdState: Obd2State = Obd2State.CONNECTED, obd: Obd2Data = Obd2Data(rpm = 2350, voltage = 14.2f, coolantTemp = 89,
            engineLoad = 34, throttle = 18, intakeTemp = 12, fuelLevel = 41, obdSpeed = 64, runTimeSecs = 1520),
        speed: Int = 64, btConnected: Boolean = true, playing: Boolean = true, edit: Boolean = false,
        weather: WeatherInfo? = WeatherInfo(-7.4f, 71, 14f, isDay = false, feelsC = -13f), wall: Int = 0
    ) {
        val art = fakeArt()
        rule.setContent {
            CarLauncherTheme(isDark = dark) {
                Box(Modifier.fillMaxSize()) {
                    AnimatedBackground(isDark = dark, wallpaperIndex = wall, modifier = Modifier.fillMaxSize())
                    Column(Modifier.fillMaxSize()) {
                        Box(Modifier.weight(1f).fillMaxWidth()) {
                            HomeScreen(
                                widgets = widgets, pinnedApps = apps, isLoading = false, isDark = dark,
                                showLabels = true, gpsSpeedKmh = { speed }, gpsBearing = { 135f },
                                weatherInfo = weather,
                                mediaTitle = "Blinding Lights", mediaArtist = "The Weeknd",
                                mediaArtwork = art, mediaPlaying = playing,
                                mediaPositionMs = { 95_000L }, mediaDurationMs = 200_000L,
                                batteryLevel = 100, batteryTemp = 31f, ramUsedMb = 2140, ramTotalMb = 3780, cpuTemp = 47f,
                                obdState = obdState, obdData = { obd },
                                thermometers = emptyList(),
                                starline = starline, ha = ha,
                                allApps = apps, onAppClick = {}, onOpenDrawer = {}, onSlotLongPress = {},
                                onSlotTap = {}, onSwapSlots = { _, _ -> }, onSwipeDown = {}
                            )
                        }
                        BottomBar(isDark = dark, onOpenDrawer = {}, onOpenSettings = {},
                            hideMusic = widgets.any { it.type == WidgetType.MEDIA },
                            mediaTitle = "Blinding Lights", mediaArtist = "The Weeknd", mediaArtwork = art,
                            mediaPlaying = playing, btConnected = btConnected, btDeviceName = if (btConnected) "iPhone" else null,
                            obdConnected = obdState == Obd2State.CONNECTED, obdData = { obd },
                            wifiConnected = false, internetOnline = true, onCellular = true, gpsHasFix = true)
                    }
                }
            }
        }
        if (edit) {
            rule.onRoot().performTouchInput { longClick(androidx.compose.ui.geometry.Offset(160f, 150f)) }
            rule.waitForIdle()
        }
        rule.onRoot().captureRoboImage("$out/$name.png")
    }

    // Все состояния «нет связи / нет данных» рядом — сравнить стиль
    private val offline = listOf(
        HomeWidgetConfig(WidgetType.CAR, 1, 1), HomeWidgetConfig(WidgetType.STARLINE, 1, 1),
        HomeWidgetConfig(WidgetType.OBD, 2, 1), HomeWidgetConfig(WidgetType.HOME_ASSISTANT, 1, 1),
        HomeWidgetConfig(WidgetType.SPEED, 1, 1), HomeWidgetConfig(WidgetType.WEATHER, 1, 1),
        HomeWidgetConfig(WidgetType.MEDIA, 1, 1))
    private val slErr = StarlineState(ok = false, error = "Нет связи")
    private val haErr = HaState(ok = false, error = "Нет связи с домом")

    @Test fun audit_offline_dark() = render("audit_offline_dark", offline, true, starline = slErr, ha = haErr,
        obdState = Obd2State.DISCONNECTED, speed = -1, btConnected = false, playing = false, weather = null)
    @Test fun audit_offline_light() = render("audit_offline_light", offline, false, starline = slErr, ha = haErr,
        obdState = Obd2State.DISCONNECTED, speed = -1, btConnected = false, playing = false, weather = null)

    // Светлая тема: предупреждения (дверь, АКБ, Check Engine), чипы
    private val alerts = listOf(HomeWidgetConfig(WidgetType.CAR, 2, 2), HomeWidgetConfig(WidgetType.OBD, 2, 2))
    private val slAlert = StarlineState(engineTempC = 86, cabinTempC = 21, voltage = 11.6f, doorsOpen = true, ok = true)
    private val obdMil = Obd2Data(rpm = 2350, voltage = 14.2f, coolantTemp = 89, engineLoad = 34, throttle = 18,
        intakeTemp = 12, fuelLevel = 11, runTimeSecs = 1520, milOn = true, dtcCount = 1, dtcCodes = listOf("P0301"))
    @Test fun audit_alerts_light() = render("audit_alerts_light", alerts, false, starline = slAlert, obd = obdMil)
    @Test fun audit_alerts_dark() = render("audit_alerts_dark", alerts, true, starline = slAlert, obd = obdMil)

    // Маленькие размеры в светлой теме: музыка 1×1, машина 1×1, Дом 2×1
    private val smallSet = listOf(
        HomeWidgetConfig(WidgetType.MEDIA, 1, 1), HomeWidgetConfig(WidgetType.CAR, 1, 1),
        HomeWidgetConfig(WidgetType.HOME_ASSISTANT, 2, 1), HomeWidgetConfig(WidgetType.SPEED, 1, 1),
        HomeWidgetConfig(WidgetType.NAV, 1, 1), HomeWidgetConfig(WidgetType.SYSTEM, 1, 1), HomeWidgetConfig(WidgetType.OBD, 1, 1))
    private val haDemo = HaState(ok = true, lights = listOf(
        HaLight("light.ves_svet", "Весь свет", true), HaLight("light.kukhnia_svet", "Свет кухня", false),
        HaLight("light.kukhnia_lenta", "Лента тёплая", false), HaLight("light.spalnia_lampa", "Лампа", true)))
    private val slOk = StarlineState(engineTempC = 86, cabinTempC = 21, voltage = 11.6f, doorsOpen = true, ok = true)
    @Test fun audit_small_light() = render("audit_small_light", smallSet, false, starline = slOk, ha = haDemo)
    @Test fun audit_small_dark() = render("audit_small_dark", smallSet, true, starline = slOk, ha = haDemo)

    // Режим редактирования (долгое нажатие)
    @Test fun audit_edit_mode() = render("audit_edit_mode", listOf(
        HomeWidgetConfig(WidgetType.SPEED, 1, 1), HomeWidgetConfig(WidgetType.MEDIA, 2, 2),
        HomeWidgetConfig(WidgetType.CLOCK, 1, 1), HomeWidgetConfig(WidgetType.WEATHER, 1, 1)), true, edit = true)
}
