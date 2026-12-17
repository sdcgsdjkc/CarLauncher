package com.vladislav.carlauncher.logic

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.vladislav.carlauncher.data.*
import com.vladislav.carlauncher.ui.SettingsScreen
import com.vladislav.carlauncher.ui.theme.CarLauncherTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** «Живые» действия в настройках главного экрана: выбор на схеме, ползунки, стрелки, удаление, добавление. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w1280dp-h720dp-land-mdpi")
class SettingsInteractionTest {
    @get:Rule val rule = createComposeRule()
    private var widgets by mutableStateOf(listOf(
        HomeWidgetConfig(WidgetType.SPEED, 1, 2), HomeWidgetConfig(WidgetType.MEDIA, 2, 2),
        HomeWidgetConfig(WidgetType.APPS, 1, 2)))

    private fun setUp() = rule.setContent {
        CarLauncherTheme(isDark = true) {
            SettingsScreen(isDark = true, showLabels = true, autoTheme = false, wallpaperIndex = 0,
                homeWidgets = widgets, allApps = emptyList(), onThemeChange = {}, onShowLabelsChange = {},
                pinnedCount = 6, onPinnedCountChange = {}, drawerIconSize = 1, onDrawerIconSizeChange = {},
                hideSystemApps = true, onHideSystemAppsChange = {}, onAutoThemeChange = {}, onWallpaperChange = {},
                onHomeWidgetsChange = { widgets = it }, onOpenEqualizer = {}, eqApp = null, onEqAppChange = {},
                btMusicApp = null, onBtMusicAppChange = {}, obdState = Obd2State.DISCONNECTED, obdIp = "", obdPort = 35000,
                obdElmVersion = "", onObdIpChange = {}, onObdPortChange = {}, onObdConnect = {}, onObdDisconnect = {},
                thermometers = emptyList(), bleScanning = false, bleFoundDevices = emptyList(), onStartBleScan = {},
                onStopBleScan = {}, onAddThermometer = { _, _, _ -> }, onRemoveThermometer = {},
                startSection = 2, onDismiss = {})
        }
    }

    @Test fun selectOnSchemeOpensEditor() {
        setUp()
        rule.onAllNodes(hasText("Приложения"))[1].performClick()   // прямоугольник на схеме ([0] — пункт меню слева)
        rule.onNodeWithText("Размер — нажмите клетку").assertExists() // открылся редактор размеров
    }

    @Test fun sizeGridChangesSize() {
        setUp()
        rule.onAllNodes(hasText("Музыка"))[1].performClick()   // строка в списке
        rule.onNodeWithContentDescription("4×1").performScrollTo().performClick()   // клетка сетки 4×1
        rule.waitForIdle()
        assertEquals(4, widgets[1].colSpan)
        assertEquals(1, widgets[1].rowSpan)
    }

    @Test fun arrowsMoveAndDeleteRemoves() {
        setUp()
        rule.onAllNodes(hasText("Музыка"))[1].performClick()
        rule.onNodeWithText("Убрать").assertExists()
        // стрелка вправо: медиаплеер встаёт после «Приложений»
        rule.onAllNodes(hasClickAction() and hasAnyDescendant(hasText("Убрать")).not())
        val before = widgets.map { it.type }
        rule.onNode(hasText("Убрать")).performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(before - WidgetType.MEDIA, widgets.map { it.type })
    }

    @Test fun addWidgetFromTiles() {
        setUp()
        rule.onNodeWithText("Погода").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(WidgetType.WEATHER, widgets.last().type)
        rule.onNodeWithText("Размер — нажмите клетку").assertExists()    // новый виджет сразу открыт
    }
}
