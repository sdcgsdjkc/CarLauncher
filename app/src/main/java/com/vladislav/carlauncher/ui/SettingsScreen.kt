package com.vladislav.carlauncher.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.graphics.Brush
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import kotlin.math.roundToInt
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vladislav.carlauncher.CarNotificationListener
import com.vladislav.carlauncher.data.*
import com.vladislav.carlauncher.ui.components.WALLPAPER_COUNT
import com.vladislav.carlauncher.ui.components.WALLPAPER_CUSTOM
import com.vladislav.carlauncher.ui.components.WALLPAPER_NAMES
import com.vladislav.carlauncher.ui.components.WallpaperPreview
import com.vladislav.carlauncher.ui.theme.*

// Порядок = номер раздела (startSection). Новые разделы — только в конец, иначе съедут рендер-тесты.
private enum class SettingsCategory { THEME, WALLPAPER, HOMESCREEN, LAUNCHER, DISPLAY, SOUND, OBD, THERMOMETER, SYSTEM, ABOUT, HOME_ASSISTANT, STARLINE }

/** Номера разделов для перехода из виджетов и режима правки (аудит 2, #25, #27). */
object SettingsSection {
    const val HOMESCREEN = 2
    const val OBD = 6
    const val THERMOMETER = 7
    const val SYSTEM = 8
    const val HOME_ASSISTANT = 10
    const val STARLINE = 11
}

/** Только для показа в разделе «StarLine»: сколько запросов ушло сегодня и как часто опрашиваем. */
data class StarlineStatusInfo(
    val configured: Boolean,
    val requestsToday: Int,
    val budget: Int,
    val intervalMs: Long
)

@Composable
fun SettingsScreen(
    isDark: Boolean,
    showLabels: Boolean,
    autoTheme: Boolean,
    wallpaperIndex: Int,
    homeWidgets: List<HomeWidgetConfig>,
    allApps: List<AppInfo>,
    onThemeChange: (Boolean) -> Unit,
    onShowLabelsChange: (Boolean) -> Unit,
    pinnedCount: Int,
    onPinnedCountChange: (Int) -> Unit,
    drawerIconSize: Int,
    onDrawerIconSizeChange: (Int) -> Unit,
    hideSystemApps: Boolean,
    onHideSystemAppsChange: (Boolean) -> Unit,
    onAutoThemeChange: (Boolean) -> Unit,
    onWallpaperChange: (Int) -> Unit,
    onHomeWidgetsChange: (List<HomeWidgetConfig>) -> Unit,
    onOpenEqualizer: () -> Unit,
    eqApp: String?,
    onEqAppChange: (String?) -> Unit,
    btMusicApp: String?,
    onBtMusicAppChange: (String?) -> Unit,
    obdState: Obd2State,
    obdIp: String,
    obdPort: Int,
    obdElmVersion: String,
    obdAutoConnect: Boolean = false,
    obdSupportedPids: Int = 0,
    onObdIpChange: (String) -> Unit,
    onObdPortChange: (Int) -> Unit,
    onObdConnect: () -> Unit,
    onObdDisconnect: () -> Unit,
    onObdAutoConnectChange: (Boolean) -> Unit = {},
    thermometers: List<BleThermometer>,
    bleScanning: Boolean,
    bleFoundDevices: List<Pair<String, String>>,
    onStartBleScan: () -> Unit,
    onStopBleScan: () -> Unit,
    onAddThermometer: (mac: String, name: String, zone: String) -> Unit,
    onRemoveThermometer: (mac: String) -> Unit,
    uiScale: Float = 1f,
    onUiScaleChange: (Float) -> Unit = {},
    liteMode: Int = 0,
    onLiteModeChange: (Int) -> Unit = {},
    customWallpaper: androidx.compose.ui.graphics.ImageBitmap? = null,
    wallpaperDim: Float = 0.45f,
    onPickCustomWallpaper: (android.net.Uri) -> Unit = {},
    onWallpaperDimChange: (Float) -> Unit = {},
    wallpaperPosY: Float = 0.5f,
    onWallpaperPosYChange: (Float) -> Unit = {},
    snowEnabled: Boolean = false,
    onSnowChange: (Boolean) -> Unit = {},
    haAllLights: com.vladislav.carlauncher.data.HaState? = null,
    haSelected: List<String> = emptyList(),
    onHaLoadLights: () -> Unit = {},
    onHaSelectedChange: (String, Boolean) -> Unit = { _, _ -> },
    starline: StarlineState? = null,
    starlineInfo: StarlineStatusInfo? = null,
    /** Номер раздела при открытии (SettingsSection.*) */
    startSection: Int = 0,
    /** Раздел «Главный экран»: какой виджет сразу раскрыть (−1 — никакой) */
    focusWidget: Int = -1,
    /** Раздел «Главный экран»: сразу прокрутить к «Добавить виджет» */
    focusAddWidget: Boolean = false,
    onDismiss: () -> Unit
) {
    var selected by remember(startSection) {
        mutableStateOf(SettingsCategory.entries.getOrElse(startSection) { SettingsCategory.THEME }
            .let { if (it == SettingsCategory.ABOUT) SettingsCategory.SYSTEM else it })
    }
    // Плашка «Отменить» для удалений в настройках (аудит 2, #5)
    var undo by remember { mutableStateOf<com.vladislav.carlauncher.ui.components.UndoAction?>(null) }
    val contentScroll = rememberScrollState()
    LaunchedEffect(focusAddWidget, selected) {
        if (focusAddWidget && selected == SettingsCategory.HOMESCREEN) {
            kotlinx.coroutines.delay(150); contentScroll.scrollTo(contentScroll.maxValue)
        }
    }
    var pickingAppForWidget by remember { mutableStateOf(false) }
    var pickingBtApp by remember { mutableStateOf(false) }
    var pickingEqApp by remember { mutableStateOf(false) }
    // «Назад» сначала закрывает открытый список выбора, а не выходит из настроек
    androidx.activity.compose.BackHandler(enabled = pickingAppForWidget || pickingBtApp || pickingEqApp) {
        pickingAppForWidget = false; pickingBtApp = false; pickingEqApp = false
    }

    val sidebarBg  = if (isDark) Surface else LightSurface
    val contentBg  = if (isDark) Bg else LightBg
    val divColor   = if (isDark) Divider else LightDivider
    val titleColor = if (isDark) White else LightText

    Box(modifier = Modifier.fillMaxSize()) {
        Row(modifier = Modifier.fillMaxSize()) {
            // ── Left sidebar ──────────────────────────────────────────
            Column(
                modifier = Modifier.width(230.dp).fillMaxHeight().background(sidebarBg)
                    .verticalScroll(rememberScrollState())
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier.size(TouchMin).clip(CircleShape)
                            .background(Accent.copy(alpha = 0.15f)).clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Назад", tint = accentText(isDark), modifier = Modifier.size(24.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Text("Настройки", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = titleColor)
                }

                Box(Modifier.fillMaxWidth().height(1.dp).background(divColor))

                // Группы с заголовками (аудит 2, #30). «О приложении» — внизу раздела «Система».
                SidebarGroup("Оформление", isDark)
                SidebarItem(Icons.Rounded.Palette, "Тема", selected == SettingsCategory.THEME, isDark) { selected = SettingsCategory.THEME }
                SidebarItem(Icons.Rounded.Wallpaper, "Обои", selected == SettingsCategory.WALLPAPER, isDark) { selected = SettingsCategory.WALLPAPER }
                SidebarItem(Icons.Rounded.ZoomIn, "Дисплей", selected == SettingsCategory.DISPLAY, isDark) { selected = SettingsCategory.DISPLAY }
                SidebarGroup("Главный экран", isDark)
                SidebarItem(Icons.Rounded.Dashboard, "Виджеты", selected == SettingsCategory.HOMESCREEN, isDark) { selected = SettingsCategory.HOMESCREEN }
                SidebarItem(Icons.Rounded.GridView, "Приложения", selected == SettingsCategory.LAUNCHER, isDark) { selected = SettingsCategory.LAUNCHER }
                SidebarGroup("Звук и устройства", isDark)
                SidebarItem(Icons.Rounded.VolumeUp, "Звук", selected == SettingsCategory.SOUND, isDark) { selected = SettingsCategory.SOUND }
                SidebarItem(Icons.Rounded.DirectionsCar, "OBD-II", selected == SettingsCategory.OBD, isDark) { selected = SettingsCategory.OBD }
                SidebarItem(Icons.Rounded.Thermostat, "Термометры", selected == SettingsCategory.THERMOMETER, isDark) { selected = SettingsCategory.THERMOMETER }
                SidebarItem(Icons.Rounded.Home, "Дом", selected == SettingsCategory.HOME_ASSISTANT, isDark) { selected = SettingsCategory.HOME_ASSISTANT }
                SidebarItem(Icons.Rounded.Key, "StarLine", selected == SettingsCategory.STARLINE, isDark) { selected = SettingsCategory.STARLINE }
                Box(Modifier.padding(horizontal = 20.dp, vertical = 6.dp).fillMaxWidth().height(1.dp).background(divColor))
                SidebarItem(Icons.Rounded.PhoneAndroid, "Система", selected == SettingsCategory.SYSTEM, isDark) { selected = SettingsCategory.SYSTEM }
                Spacer(Modifier.height(8.dp))
            }

            Box(Modifier.width(1.dp).fillMaxHeight().background(divColor))

            // ── Right content ─────────────────────────────────────────
            Column(
                modifier = Modifier.weight(1f).fillMaxHeight().background(contentBg)
                    .verticalScroll(contentScroll).padding(28.dp)
            ) {
                when (selected) {
                    SettingsCategory.THEME -> ThemeSection(isDark, autoTheme, onThemeChange, onAutoThemeChange)
                    SettingsCategory.WALLPAPER -> WallpaperSection(isDark, wallpaperIndex, onWallpaperChange,
                        customWallpaper, wallpaperDim, onPickCustomWallpaper, onWallpaperDimChange,
                        wallpaperPosY, onWallpaperPosYChange)
                    SettingsCategory.HOMESCREEN -> HomeScreenSection(isDark, homeWidgets, allApps, onHomeWidgetsChange,
                        focusWidget = focusWidget, onRemoved = { undo = it }) { pickingAppForWidget = true }
                    SettingsCategory.LAUNCHER -> LauncherSection(isDark, showLabels, onShowLabelsChange,
                        pinnedCount, onPinnedCountChange, drawerIconSize, onDrawerIconSizeChange,
                        hideSystemApps, onHideSystemAppsChange)
                    SettingsCategory.DISPLAY -> DisplaySection(isDark, uiScale, onUiScaleChange, liteMode, onLiteModeChange,
                        snowEnabled, onSnowChange)
                    SettingsCategory.SOUND -> SoundSection(isDark, btMusicApp, eqApp, allApps, onOpenEqualizer,
                        onPickBtApp = { pickingBtApp = true }, onResetBtApp = { onBtMusicAppChange(null) },
                        onPickEqApp = { pickingEqApp = true }, onResetEqApp = { onEqAppChange(null) })
                    SettingsCategory.OBD -> ObdSection(isDark, obdState, obdIp, obdPort, obdElmVersion,
                        obdAutoConnect, obdSupportedPids, onObdIpChange, onObdPortChange, onObdConnect, onObdDisconnect, onObdAutoConnectChange)
                    SettingsCategory.THERMOMETER -> ThermometerSection(isDark, thermometers, bleScanning,
                        bleFoundDevices, onStartBleScan, onStopBleScan, onAddThermometer, onRemoveThermometer,
                        onRemoved = { undo = it })
                    SettingsCategory.SYSTEM, SettingsCategory.ABOUT -> { SystemSettingsSection(isDark); Spacer(Modifier.height(28.dp)); AboutSection(isDark) }
                    SettingsCategory.STARLINE -> StarlineSection(isDark, starline, starlineInfo)
                    SettingsCategory.HOME_ASSISTANT -> HomeAssistantSection(isDark, haAllLights, haSelected, onHaLoadLights, onHaSelectedChange)
                }
            }
        }

        com.vladislav.carlauncher.ui.components.UndoBar(undo, isDark, onDone = { undo = null },
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp, start = 230.dp))

        // App picker overlay for BT music app
        if (pickingBtApp) {
            AppPickerOverlay(
                apps = allApps,
                isDark = isDark,
                slotIndex = -1,
                onSelect = { _, pkg ->
                    onBtMusicAppChange(pkg)
                    pickingBtApp = false
                },
                onDismiss = { pickingBtApp = false }
            )
        }

        // App picker overlay for EQ app
        if (pickingEqApp) {
            AppPickerOverlay(
                apps = allApps,
                isDark = isDark,
                slotIndex = -1,
                onSelect = { _, pkg ->
                    onEqAppChange(pkg)
                    pickingEqApp = false
                },
                onDismiss = { pickingEqApp = false }
            )
        }

        // App picker overlay for APP widget
        if (pickingAppForWidget) {
            AppPickerOverlay(
                apps = allApps,
                isDark = isDark,
                slotIndex = -1,
                onSelect = { _, pkg ->
                    val updated = homeWidgets + HomeWidgetConfig(WidgetType.APP, extra = pkg)
                    onHomeWidgetsChange(updated)
                    pickingAppForWidget = false
                },
                onDismiss = { pickingAppForWidget = false }
            )
        }
    }
}

// ── Sidebar item ──────────────────────────────────────────────────────────
@Composable
private fun SidebarGroup(title: String, isDark: Boolean) {
    Text(title, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = if (isDark) Gray60 else LightTextSub,
        modifier = Modifier.padding(start = 22.dp, top = 8.dp, bottom = 2.dp))
}

@Composable
private fun SidebarItem(icon: ImageVector, label: String, selected: Boolean, isDark: Boolean, onClick: () -> Unit) {
    val selectedBg = if (isDark) SurfacePress else Color(0xFFE8E8F2)
    val iconCol    = if (selected) Accent else (if (isDark) Gray60 else LightTextSub)
    val labelCol   = if (selected) (if (isDark) White else LightText) else (if (isDark) Gray80 else LightTextSub)

    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp)
            .heightIn(min = TouchMin)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) selectedBg else Color.Transparent)
            .clickable(onClick = onClick).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = iconCol, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(12.dp))
        Text(label, fontSize = 14.sp, fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal, color = labelCol)
        if (selected) {
            Spacer(Modifier.weight(1f))
            Box(Modifier.size(4.dp).clip(CircleShape).background(Accent))
        }
    }
}

// ── Section: Тема ─────────────────────────────────────────────────────────
@Composable
private fun ThemeSection(isDark: Boolean, autoTheme: Boolean, onThemeChange: (Boolean) -> Unit, onAutoThemeChange: (Boolean) -> Unit) {
    SectionTitle("Тема оформления", isDark)
    Spacer(Modifier.height(6.dp))
    // При авто-теме ручной выбор перебивают фары — показываем это и не даём «выбрать» впустую (аудит 2, #8)
    SectionSubtitle(if (autoTheme) "Тема переключается по фарам. Сейчас: ${if (isDark) "тёмная" else "светлая"}"
        else "Выберите тему для лаунчера", isDark)
    Spacer(Modifier.height(20.dp))

    Row(horizontalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.graphicsLayer { alpha = if (autoTheme) 0.45f else 1f }) {
        ThemeCard("Тёмная", "Ночная палитра", isDark, true, enabled = !autoTheme) { onThemeChange(true) }
        ThemeCard("Светлая", "Дневная палитра", !isDark, false, enabled = !autoTheme) { onThemeChange(false) }
    }
    if (autoTheme) {
        Spacer(Modifier.height(8.dp))
        Text("Чтобы выбрать вручную, выключите «Тёмная тема с фарами»", fontSize = 13.sp,
            color = if (isDark) Gray60 else LightTextSub)
    }

    Spacer(Modifier.height(20.dp))

    SettingToggle(Icons.Rounded.Brightness4, "Тёмная тема с фарами",
        "Включается вместе с фарами", autoTheme, isDark, onAutoThemeChange)
}

// ── Section: Обои ─────────────────────────────────────────────────────────
@Composable
private fun WallpaperSection(
    isDark: Boolean, wallpaperIndex: Int, onWallpaperChange: (Int) -> Unit,
    customWallpaper: androidx.compose.ui.graphics.ImageBitmap?, wallpaperDim: Float,
    onPickCustom: (android.net.Uri) -> Unit, onDimChange: (Float) -> Unit,
    wallpaperPosY: Float = 0.5f, onPosYChange: (Float) -> Unit = {}
) {
    val textCol = if (isDark) White else LightText
    val textSub = if (isDark) Gray60 else LightTextSub
    val cardBg  = if (isDark) Surface else LightCard
    // Системный файловый менеджер («Файлы»): внутренняя память, Загрузки, флешка
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) onPickCustom(uri) }

    SectionTitle("Обои", isDark)
    Spacer(Modifier.height(6.dp))
    SectionSubtitle("Фон главного экрана. Спокойные фоны — не нагружают магнитолу", isDark)
    Spacer(Modifier.height(20.dp))

    // «По погоде» убрано из выбора обоев — есть отдельный тумблер эффектов по погоде
    val tiles = (0 until WALLPAPER_COUNT).toList() + WALLPAPER_CUSTOM
    tiles.chunked(4).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            row.forEach { idx ->
                val sel = wallpaperIndex == idx
                Column(Modifier.weight(1f).clickable {
                    if (idx == WALLPAPER_CUSTOM && customWallpaper == null) picker.launch(arrayOf("image/*"))
                    else onWallpaperChange(idx)
                }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp))
                        .border(if (sel) 2.dp else 0.5.dp, if (sel) Accent else (if (isDark) Color(0xFF2A2C4E) else Color(0xFFD0D0E0)), RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center) {
                        if (idx == com.vladislav.carlauncher.ui.components.WALLPAPER_WEATHER) {
                            Box(Modifier.fillMaxSize().background(cardBg), contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.Cloud, null, tint = Accent, modifier = Modifier.size(30.dp))
                            }
                        } else if (idx == WALLPAPER_CUSTOM) {
                            if (customWallpaper != null) {
                                com.vladislav.carlauncher.ui.components.AnimatedBackground(isDark, WALLPAPER_CUSTOM,
                                    Modifier.fillMaxSize(), customWallpaper, wallpaperDim, wallpaperPosY)
                            } else {
                                Box(Modifier.fillMaxSize().background(cardBg), contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.AddPhotoAlternate, null, tint = Accent, modifier = Modifier.size(30.dp))
                                }
                            }
                        } else {
                            WallpaperPreview(isDark, idx, Modifier.fillMaxSize())
                        }
                        if (sel) Icon(Icons.Rounded.CheckCircle, null, tint = Accent, modifier = Modifier.size(24.dp))
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(when (idx) {
                        com.vladislav.carlauncher.ui.components.WALLPAPER_WEATHER -> "По погоде"
                        WALLPAPER_CUSTOM -> "Своё фото"
                        else -> WALLPAPER_NAMES[idx]
                    }, fontSize = 13.sp, color = if (sel) Accent else textSub, maxLines = 1)
                }
            }
            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
        }
        Spacer(Modifier.height(14.dp))
    }

    if (wallpaperIndex == WALLPAPER_CUSTOM && customWallpaper != null) {
        Spacer(Modifier.height(6.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cardBg).padding(16.dp)) {
            // Живое превью главного экрана: фото + силуэты виджетов, меняется сразу при движении ползунков
            Box(Modifier.fillMaxWidth(0.62f).aspectRatio(1280f / 610f).clip(RoundedCornerShape(12.dp))
                .align(Alignment.CenterHorizontally)) {
                com.vladislav.carlauncher.ui.components.AnimatedBackground(isDark, WALLPAPER_CUSTOM,
                    Modifier.fillMaxSize(), customWallpaper, wallpaperDim, wallpaperPosY)
                Row(Modifier.fillMaxSize().padding(6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(1f, 2f, 1f).forEach { w ->
                        Box(Modifier.weight(w).fillMaxHeight().clip(RoundedCornerShape(7.dp))
                            .background(if (isDark) Color(0xD912142A) else Color(0xE6FFFFFF)))
                    }
                }
            }
            Text("Так будет выглядеть главный экран", fontSize = 12.sp, color = textSub,
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp, bottom = 12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Затемнение фото", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = textCol, modifier = Modifier.weight(1f))
                Text("${(wallpaperDim * 100).roundToInt()}%", fontSize = 13.sp, color = textSub)
            }
            Text("Чтобы виджеты хорошо читались на светлых фото", fontSize = 12.sp, color = textSub)
            Slider(value = wallpaperDim, onValueChange = onDimChange, valueRange = 0f..0.8f,
                colors = SliderDefaults.colors(thumbColor = Accent, activeTrackColor = Accent,
                    inactiveTrackColor = if (isDark) Color(0xFF2A2C4E) else Color(0xFFD8D8E4)))
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Положение", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = textCol, modifier = Modifier.weight(1f))
                Text(when { wallpaperPosY < 0.25f -> "верх"; wallpaperPosY > 0.75f -> "низ"; else -> "середина" }, fontSize = 13.sp, color = textSub)
            }
            Text("Какая часть фото видна, если фото вертикальное", fontSize = 12.sp, color = textSub)
            Slider(value = wallpaperPosY, onValueChange = onPosYChange, valueRange = 0f..1f,
                colors = SliderDefaults.colors(thumbColor = Accent, activeTrackColor = Accent,
                    inactiveTrackColor = if (isDark) Color(0xFF2A2C4E) else Color(0xFFD8D8E4)))
            Row(Modifier.clip(RoundedCornerShape(10.dp)).background(Accent.copy(alpha = 0.12f))
                .clickable { picker.launch(arrayOf("image/*")) }.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Image, null, tint = Accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Выбрать другой файл", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = accentText(isDark))
            }
        }
    }
}

/** Варианты размера: (колонки, строки, название). Экран — 4 колонки × 2 строки. */
private val SIZE_PRESETS = listOf(
    Triple(1, 1, "Маленький · 1×1"), Triple(1, 2, "Высокий · 1×2"), Triple(2, 1, "Широкий · 2×1"),
    Triple(2, 2, "Большой · 2×2"), Triple(3, 1, "Длинный · 3×1"), Triple(3, 2, "Огромный · 3×2"), Triple(4, 1, "Полоса · 4×1"), Triple(4, 2, "Весь экран · 4×2")
)
private fun sizeName(cs: Int, rs: Int) = SIZE_PRESETS.firstOrNull { it.first == cs && it.second == rs }?.third
    ?: "${cs}×${rs}"

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun HomeScreenSection(
    isDark: Boolean,
    homeWidgets: List<HomeWidgetConfig>,
    allApps: List<AppInfo>,
    onHomeWidgetsChange: (List<HomeWidgetConfig>) -> Unit,
    focusWidget: Int = -1,
    onRemoved: (com.vladislav.carlauncher.ui.components.UndoAction) -> Unit = {},
    onPickApp: () -> Unit
) {
    val cardBg   = if (isDark) Surface else LightCard
    val textCol  = if (isDark) White else LightText
    val textSub  = if (isDark) Gray60 else LightTextSub
    var selected by remember(focusWidget) { mutableStateOf(focusWidget) }
    if (selected >= homeWidgets.size) selected = -1

    fun update(list: List<HomeWidgetConfig>) = onHomeWidgetsChange(list)
    fun appNameOf(c: HomeWidgetConfig) = if (c.type == WidgetType.APP)
        allApps.find { it.packageName == c.extra }?.name ?: c.extra?.substringAfterLast('.') else null

    SectionTitle("Виджеты главного экрана", isDark)
    Spacer(Modifier.height(6.dp))
    SectionSubtitle("Нажмите на виджет на схеме или в списке, чтобы изменить его размер и место", isDark)
    Spacer(Modifier.height(20.dp))

    // ── Превью экрана по страницам ──
    val pages = remember(homeWidgets) { placeWidgetsPages(homeWidgets) }
    if (selected >= 0) {
        Text("Нажмите на свободную клетку, чтобы перенести виджет туда", fontSize = 13.sp, color = accentText(isDark))
        Spacer(Modifier.height(8.dp))
    }
    // Когда виджет выбран — добавляем пустую «новую страницу», чтобы можно было перенести туда
    val shownPages = if (selected >= 0) pages + listOf(emptyList()) else pages
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        shownPages.forEachIndexed { pi, page ->
            Column {
                Text(if (pi >= pages.size) "Новая страница" else "Страница ${pi + 1}", fontSize = 12.sp, color = textSub)
                Spacer(Modifier.height(6.dp))
                BoxWithConstraints(Modifier.width(380.dp).height(180.dp).clip(RoundedCornerShape(14.dp))
                    .background(if (isDark) Color(0xFF07081A) else Color(0xFFE6E6EE)).padding(6.dp)) {
                    val gap = 4.dp
                    val cw = (maxWidth - gap * 3) / 4
                    val ch = (maxHeight - gap) / 2
                    // Свободные клетки — цели для переноса выбранного виджета
                    if (selected >= 0) {
                        val busy = Array(2) { BooleanArray(4) }
                        page.forEach { p -> for (r in p.row until p.row + p.config.rowSpan.coerceIn(1, 2))
                            for (c in p.col until p.col + p.config.colSpan.coerceIn(1, 4)) busy[r][c] = true }
                        for (r in 0 until 2) for (c in 0 until 4) if (!busy[r][c]) {
                            val target = moveWidgetTo(homeWidgets, selected, pi, c, r)
                            Box(Modifier.offset(x = (cw + gap) * c, y = (ch + gap) * r).size(cw, ch)
                                .clip(RoundedCornerShape(9.dp))
                                .border(1.dp, if (target != null) Accent.copy(alpha = 0.5f) else Color.Transparent, RoundedCornerShape(9.dp))
                                .background(if (target != null) Accent.copy(alpha = 0.06f) else Color.Transparent)
                                .clickable(enabled = target != null) { target?.let { update(it) } },
                                contentAlignment = Alignment.Center) {
                                if (target != null) Icon(Icons.Rounded.Add, null, tint = Accent.copy(alpha = 0.7f), modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                    page.forEach { p ->
                        val idx = p.idx
                        val sel = idx == selected
                        Box(Modifier.offset(x = (cw + gap) * p.col, y = (ch + gap) * p.row)
                            .size(cw * p.config.colSpan + gap * (p.config.colSpan - 1), ch * p.config.rowSpan + gap * (p.config.rowSpan - 1))
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (sel) Accent.copy(alpha = 0.28f) else cardBg)
                            .border(if (sel) 2.dp else 0.5.dp, if (sel) Accent else (if (isDark) Color(0xFF2A2C4E) else Color(0xFFD0D0E0)), RoundedCornerShape(9.dp))
                            .clickable { selected = if (sel) -1 else idx },
                            contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(p.config.type.icon(), null, tint = if (sel) Accent else textSub, modifier = Modifier.size(20.dp))
                                Text(appNameOf(p.config) ?: p.config.type.label(), fontSize = 12.sp,
                                    color = if (sel) textCol else textSub, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }

    Spacer(Modifier.height(20.dp))
    Text("Виджеты на экране", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = textSub)
    Spacer(Modifier.height(10.dp))

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (homeWidgets.isEmpty()) Text("Пока пусто — добавьте виджет ниже", fontSize = 13.sp, color = textSub)
        homeWidgets.forEachIndexed { index, config ->
            val sel = index == selected
            // Пришли из режима правки («Размер») — прокрутить к раскрытому виджету (аудит 2, #27)
            val bring = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
            if (sel && index == focusWidget) LaunchedEffect(Unit) { kotlinx.coroutines.delay(150); bring.bringIntoView() }
            Column(Modifier.fillMaxWidth().bringIntoViewRequester(bring).clip(RoundedCornerShape(14.dp)).background(cardBg)
                .border(if (sel) 1.5.dp else 0.dp, if (sel) Accent else Color.Transparent, RoundedCornerShape(14.dp))) {
                Row(Modifier.fillMaxWidth().clickable { selected = if (sel) -1 else index }
                    .padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(Accent.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center) {
                        Icon(config.type.icon(), null, tint = Accent, modifier = Modifier.size(20.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(appNameOf(config)?.let { "${config.type.label()} — $it" } ?: config.type.label(),
                            fontSize = 15.sp, fontWeight = FontWeight.Medium, color = textCol, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(sizeName(config.colSpan, config.rowSpan), fontSize = 12.sp, color = textSub)
                    }
                    Icon(if (sel) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = textSub)
                }
                if (sel) {
                    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                        fun setSize(cs: Int, rs: Int) {
                            if (cs != config.colSpan || rs != config.rowSpan)
                                update(homeWidgets.toMutableList().also { it[index] = config.copy(colSpan = cs, rowSpan = rs) })
                        }
                        // Размер = область сетки: тыкаешь клетку, виджет занимает от левого-верхнего угла до неё
                        Text("Размер — нажмите клетку", fontSize = 13.sp, color = textSub)
                        Spacer(Modifier.height(8.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                SizeGridPicker(config.colSpan, config.rowSpan, isDark) { cs, rs -> setSize(cs, rs) }
                                Spacer(Modifier.height(8.dp))
                                Text(sizeName(config.colSpan, config.rowSpan), fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold, color = accentText(isDark))
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        // Сдвиг на одну клетку сетки; null — некуда (стрелка серая)
                        val moves = remember(homeWidgets, index) {
                            listOf(-1 to 0, 0 to -1, 0 to 1, 1 to 0).map { (dc, dr) -> moveWidgetOnGrid(homeWidgets, index, dc, dr) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            listOf(Icons.Rounded.ArrowBack, Icons.Rounded.ArrowUpward, Icons.Rounded.ArrowDownward, Icons.Rounded.ArrowForward)
                                .forEachIndexed { k, icon ->
                                    ActionBtn(icon, "", enabled = moves[k] != null, isDark = isDark,
                                        desc = listOf("Влево", "Вверх", "Вниз", "Вправо")[k]) { moves[k]?.let { update(it) } }
                                }
                            Spacer(Modifier.weight(1f))
                            ActionBtn(Icons.Rounded.Delete, "Убрать", enabled = true, isDark = isDark, danger = true) {
                                val before = homeWidgets
                                update(homeWidgets.toMutableList().also { it.removeAt(index) }); selected = -1
                                onRemoved(com.vladislav.carlauncher.ui.components.UndoAction("Виджет удалён") { update(before) })
                            }
                        }
                    }
                }
            }
        }
    }

    // ── Добавить ──
    val usedTypes = homeWidgets.map { it.type }.toSet()
    val available = WidgetType.entries.filter { it == WidgetType.APP || it !in usedTypes }
    if (available.isNotEmpty()) {
        Spacer(Modifier.height(24.dp))
        Text("Добавить виджет", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = textSub)
        Spacer(Modifier.height(10.dp))
        available.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { wType ->
                    Row(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(cardBg)
                        .clickable {
                            if (wType == WidgetType.APP) onPickApp()
                            else { update(homeWidgets + HomeWidgetConfig(wType)); selected = homeWidgets.size }
                        }.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(wType.icon(), null, tint = Accent, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(wType.label(), fontSize = 14.sp, fontWeight = FontWeight.Medium, color = textCol, maxLines = 1)
                            Text(wType.description(), fontSize = 12.sp, color = textSub, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Icon(Icons.Rounded.Add, null, tint = textSub, modifier = Modifier.size(20.dp))
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

/** Схема экрана 4×2 с закрашенной областью виджета. */
@Composable
private fun SizeGridPicker(cs: Int, rs: Int, isDark: Boolean, onPick: (Int, Int) -> Unit) {
    val cellOff = if (isDark) Color(0xFF1A1C33) else Color(0xFFE4E4EE)
    val border = if (isDark) Color(0xFF2A2C4E) else Color(0xFFCFCFDD)
    val cell = 58.dp; val gap = 6.dp
    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
        for (r in 0 until 2) {
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                for (c in 0 until 4) {
                    val on = c < cs && r < rs
                    Box(Modifier.size(cell).clip(RoundedCornerShape(9.dp))
                        .background(if (on) Accent else cellOff)
                        .border(1.dp, if (on) Accent else border, RoundedCornerShape(9.dp))
                        .semantics { contentDescription = "${c + 1}×${r + 1}" }
                        .clickable { onPick(c + 1, r + 1) })
                }
            }
        }
    }
}

@Composable
private fun ActionBtn(icon: ImageVector, label: String, enabled: Boolean, isDark: Boolean, danger: Boolean = false,
                      desc: String? = null, onClick: () -> Unit) {
    val c = when { !enabled -> (if (isDark) Gray40 else LightDivider); danger -> warnText(Color(0xFFFF453A), isDark); else -> accentText(isDark) }
    Row(Modifier.heightIn(min = TouchMin).clip(RoundedCornerShape(RadiusInner)).background(c.copy(alpha = 0.12f))
        .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, desc, tint = c, modifier = Modifier.size(if (label.isEmpty()) 22.dp else 18.dp))
        if (label.isNotEmpty()) {
            Spacer(Modifier.width(6.dp))
            Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = c)
        }
    }
}

@Composable
private fun ThemeCard(title: String, subtitle: String, selected: Boolean, previewDark: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    val borderCol = if (selected) Accent else Color(0xFF444460)
    Column(
        modifier = Modifier.width(220.dp).clip(RoundedCornerShape(14.dp))
            .border(2.dp, borderCol, RoundedCornerShape(14.dp))
            .background(if (previewDark) Color(0xFF16162A) else LightSurface)
            .clickable(enabled = enabled, onClick = onClick).padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(modifier = Modifier.fillMaxWidth().height(100.dp).clip(RoundedCornerShape(8.dp))
            .background(if (previewDark) Color(0xFF0C0C18) else Color(0xFFF2F2F7))) {
            Column(modifier = Modifier.align(Alignment.Center),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(IconBlue, IconPurple, IconEmerald, IconAmber).forEach { c ->
                        Box(Modifier.size(18.dp).clip(RoundedCornerShape(5.dp)).background(c))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(IconRed, IconCyan, IconOrange, IconPink).forEach { c ->
                        Box(Modifier.size(18.dp).clip(RoundedCornerShape(5.dp)).background(c))
                    }
                }
            }
            Box(modifier = Modifier.fillMaxWidth().height(14.dp)
                .background(if (previewDark) Color(0xFF08080F) else LightBar).align(Alignment.BottomCenter))
        }
        Spacer(Modifier.height(10.dp))
        Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
            color = if (selected) accentText(previewDark) else (if (previewDark) White else LightText))
        Spacer(Modifier.height(2.dp))
        Text(subtitle, fontSize = 12.sp, color = if (previewDark) Gray60 else LightTextSub)
        if (selected) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.CheckCircle, null, tint = Accent, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text("Активна", fontSize = 12.sp, color = accentText(previewDark))
            }
        }
    }
}

// ── Section: Лаунчер ─────────────────────────────────────────────────────
@Composable
private fun LauncherSection(
    isDark: Boolean, showLabels: Boolean, onShowLabelsChange: (Boolean) -> Unit,
    pinnedCount: Int, onPinnedCountChange: (Int) -> Unit,
    drawerIconSize: Int, onDrawerIconSizeChange: (Int) -> Unit,
    hideSystemApps: Boolean, onHideSystemAppsChange: (Boolean) -> Unit
) {
    val cardBg  = if (isDark) Surface else LightCard
    val textCol = if (isDark) White else LightText
    val textSub = if (isDark) Gray60 else LightTextSub

    SectionTitle("Приложения", isDark)
    Spacer(Modifier.height(6.dp))
    SectionSubtitle("Виджет «Приложения» и список всех приложений", isDark)
    Spacer(Modifier.height(20.dp))

    // Pinned slot count
    Row(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cardBg).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(Accent.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.PushPin, null, tint = Accent, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text("Приложения в виджете", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = textCol)
            Text("Сколько иконок показывать", fontSize = 12.sp, color = textSub, lineHeight = 15.sp)
        }
        Spacer(Modifier.width(8.dp))
        SegmentRow(items = listOf(4, 5, 6, 8, 9, 12), selected = pinnedCount, isDark = isDark,
            label = { it.toString() }, onSelect = onPinnedCountChange)
    }

    Spacer(Modifier.height(12.dp))
    SettingToggle(Icons.Rounded.Label, "Подписи иконок",
        "Отображать название приложения под иконкой", showLabels, isDark, onShowLabelsChange)

    Spacer(Modifier.height(12.dp))

    // Drawer icon size
    Row(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cardBg).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(Accent.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.PhotoSizeSelectLarge, null, tint = Accent, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text("Размер иконок в списке", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = textCol)
            Text("Влияет на количество колонок", fontSize = 12.sp, color = textSub, lineHeight = 15.sp)
        }
        Spacer(Modifier.width(8.dp))
        SegmentRow(items = listOf(0, 1, 2), selected = drawerIconSize, isDark = isDark,
            label = { when (it) { 0 -> "Мелкие"; 2 -> "Крупные"; else -> "Средние" } }, onSelect = onDrawerIconSizeChange)
    }

    Spacer(Modifier.height(12.dp))
    SettingToggle(Icons.Rounded.VisibilityOff, "Скрыть системные приложения",
        "Не показывать предустановленные приложения в списке", hideSystemApps, isDark, onHideSystemAppsChange)
}

@Composable
private fun <T> SegmentRow(items: List<T>, selected: T, isDark: Boolean, label: (T) -> String, onSelect: (T) -> Unit) {
    val bgCol = if (isDark) Gray20 else Color(0xFFE5E5EA)
    val textSub = if (isDark) Gray60 else LightTextSub
    Row(
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(bgCol).padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        items.forEach { item ->
            val sel = item == selected
            Box(
                // 48 dp и по ширине, и по высоте (аудит 2, #3)
                modifier = Modifier.sizeIn(minWidth = TouchMin, minHeight = TouchMin).clip(RoundedCornerShape(6.dp))
                    .background(if (sel) Accent else Color.Transparent)
                    .clickable { onSelect(item) }
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(label(item), fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    color = if (sel) White else textSub)
            }
        }
    }
}

// ── Section: Дисплей ──────────────────────────────────────────────────────
@Composable
private fun DisplaySection(isDark: Boolean, uiScale: Float, onUiScaleChange: (Float) -> Unit,
                           liteMode: Int = 0, onLiteModeChange: (Int) -> Unit = {},
                           snowEnabled: Boolean = false, onSnowChange: (Boolean) -> Unit = {}) {
    val context = LocalContext.current
    val textCol = if (isDark) Gray80 else LightText
    val textSub = if (isDark) Gray60 else LightTextSub
    val cardBg  = if (isDark) Surface else LightCard

    SectionTitle("Дисплей", isDark)
    Spacer(Modifier.height(6.dp))
    SectionSubtitle("Масштаб интерфейса и яркость", isDark)
    Spacer(Modifier.height(20.dp))

    // ── UI Scale slider ──
    Row(
        modifier = Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(cardBg)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.ZoomIn, null, tint = Accent, modifier = Modifier.size(28.dp))
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text("Масштаб интерфейса", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = textCol)
            // Масштаб меняет плотность всего UI — применяем, когда палец отпущен, иначе ползунок
            // «уезжает» из-под пальца и весь экран перекладывается на каждом шаге (аудит 2, #2)
            var draft by remember(uiScale) { mutableFloatStateOf(uiScale) }
            Text("${(draft * 100).roundToInt()}%" + if (draft != uiScale) " — применится, когда отпустите" else "",
                fontSize = 12.sp, color = textSub)
            Spacer(Modifier.height(4.dp))
            Slider(
                value = draft,
                onValueChange = { draft = it },
                onValueChangeFinished = { if (draft != uiScale) onUiScaleChange(draft) },
                valueRange = 0.8f..1.5f,
                steps = 13,
                colors = SliderDefaults.colors(
                    thumbColor = Accent,
                    activeTrackColor = Accent,
                    inactiveTrackColor = if (isDark) Gray20 else Color(0xFFD8D8E4)
                )
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("80%", fontSize = 12.sp, color = textSub)
                Text("150%", fontSize = 12.sp, color = textSub)
            }
        }
    }

    Spacer(Modifier.height(12.dp))
    // ── Облегчённый режим ──
    Column(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cardBg)
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Speed, null, tint = Accent, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Облегчённый режим", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = textCol)
                Text(when (liteMode) {
                    1 -> "Без размытых обложек и свечений — оформление почти не меняется"
                    2 -> "Плюс однотонные карточки и без плавных анимаций"
                    else -> "Все эффекты включены"
                }, fontSize = 12.sp, color = textSub)
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(if (isDark) Color(0xFF0B0C1C) else Color(0xFFE2E2EA)).padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf("Нет", "Средний", "Сильный").forEachIndexed { i, label ->
                val sel = liteMode == i
                Box(Modifier.weight(1f).clip(RoundedCornerShape(9.dp))
                    .background(if (sel) Accent else Color.Transparent)
                    .clickable { onLiteModeChange(i) }.padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center) {
                    Text(label, fontSize = 14.sp, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (sel) Color.White else textCol)
                }
            }
        }
    }

    Spacer(Modifier.height(12.dp))
    // Снежинки на фоне
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cardBg)
        .padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.Cloud, null, tint = Accent, modifier = Modifier.size(28.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("Эффекты по погоде", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = textCol)
            Text("Снег, дождь и гроза по реальной погоде", fontSize = 12.sp, color = textSub)
        }
        Switch(checked = snowEnabled, onCheckedChange = onSnowChange,
            colors = carSwitchColors(isDark))
    }

    Spacer(Modifier.height(12.dp))
    SettingLink(Icons.Rounded.Brightness6, "Яркость и экран", "Яркость, таймаут, режим сна", isDark) {
        context.startActivity(Intent(Settings.ACTION_DISPLAY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

// ── Section: Звук ────────────────────────────────────────────────────────
@Composable
private fun SoundSection(
    isDark: Boolean,
    btMusicApp: String?,
    eqApp: String?,
    allApps: List<AppInfo>,
    onOpenEqualizer: () -> Unit,
    onPickBtApp: () -> Unit,
    onResetBtApp: () -> Unit,
    onPickEqApp: () -> Unit,
    onResetEqApp: () -> Unit
) {
    val context = LocalContext.current
    val btAppName = remember(btMusicApp, allApps) {
        if (btMusicApp == null) "Автоматически"
        else allApps.find { it.packageName == btMusicApp }?.name
            ?: btMusicApp.substringAfterLast('.')
    }

    SectionTitle("Звук", isDark)
    Spacer(Modifier.height(6.dp))
    SectionSubtitle("Громкость, плеер и эквалайзер", isDark)
    Spacer(Modifier.height(20.dp))
    SettingLink(Icons.Rounded.VolumeUp, "Громкость и звук", "Системные настройки звука", isDark) {
        context.startActivity(Intent(Settings.ACTION_SOUND_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
    Spacer(Modifier.height(12.dp))

    // BT music app selector — кнопки сброса/открытия вынесены из кликабельной строки и стали 48 dp (аудит 2, #4)
    PickerRow(Icons.Rounded.PhoneAndroid, Accent, "Плеер для телефона",
        "Открывать при подключении: ${if (btMusicApp == null) "выбирается сам" else btAppName}", isDark, onPickBtApp) {
        if (btMusicApp != null) RowIconBtn(Icons.Rounded.Close, "Сбросить выбор плеера", Color(0xFFFF3B30), isDark, onResetBtApp)
    }

    Spacer(Modifier.height(12.dp))
    SettingLink(Icons.Rounded.MusicNote, "Музыкальное приложение", "Открыть музыкальное приложение", isDark) {
        val intent = Intent(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_APP_MUSIC); addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        try { context.startActivity(intent) } catch (_: Exception) {}
    }
    Spacer(Modifier.height(12.dp))

    // EQ app selector
    val eqAppName = remember(eqApp, allApps) {
        if (eqApp == null) "встроенный"
        else allApps.find { it.packageName == eqApp }?.name
            ?: eqApp.substringAfterLast('.')
    }
    PickerRow(Icons.Rounded.GraphicEq, Color(0xFF8E44AD), "Приложение эквалайзера",
        "Кнопка эквалайзера открывает: $eqAppName", isDark, onPickEqApp) {
        if (eqApp != null) {
            RowIconBtn(Icons.Rounded.Close, "Сбросить выбор эквалайзера", Color(0xFFFF3B30), isDark, onResetEqApp)
            RowIconBtn(Icons.Rounded.OpenInNew, "Открыть эквалайзер", Accent, isDark, onOpenEqualizer)
        }
    }
}

/** Строка выбора: основная часть кликабельна, дополнительные кнопки — отдельно справа (аудит 2, #4). */
@Composable
private fun PickerRow(icon: ImageVector, iconTint: Color, title: String, subtitle: String, isDark: Boolean,
                      onClick: () -> Unit, trailing: @Composable RowScope.() -> Unit) {
    val cardBg  = if (isDark) Surface else LightCard
    val textCol = if (isDark) White else LightText
    val subCol  = if (isDark) Gray60 else LightTextSub
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cardBg),
        verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).clickable(onClick = onClick).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(iconTint.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = iconTint, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = textCol)
                Text(subtitle, fontSize = 12.sp, color = subCol, lineHeight = 15.sp)
            }
            Icon(Icons.Rounded.ChevronRight, null, tint = subCol, modifier = Modifier.size(22.dp))
        }
        trailing()
        Spacer(Modifier.width(8.dp))
    }
}

@Composable
private fun RowIconBtn(icon: ImageVector, desc: String, tint: Color, isDark: Boolean, onClick: () -> Unit) {
    Box(Modifier.padding(start = 4.dp).size(TouchMin).clip(RoundedCornerShape(RadiusInner))
        .background(tint.copy(alpha = if (isDark) 0.14f else 0.10f)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center) {
        Icon(icon, desc, tint = warnText(tint, isDark), modifier = Modifier.size(22.dp))
    }
}


// ── Section: OBD-II ──────────────────────────────────────────────────────
@Composable
private fun ObdSection(
    isDark: Boolean,
    obdState: Obd2State,
    obdIp: String,
    obdPort: Int,
    elmVersion: String,
    autoConnect: Boolean,
    supportedPids: Int,
    onIpChange: (String) -> Unit,
    onPortChange: (Int) -> Unit,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onAutoConnectChange: (Boolean) -> Unit
) {
    val cardBg  = if (isDark) Surface else LightCard
    val textCol = if (isDark) White else LightText
    val textSub = if (isDark) Gray60 else LightTextSub
    val connected = obdState == Obd2State.CONNECTED

    var ipText by remember(obdIp) { mutableStateOf(obdIp) }
    var portText by remember(obdPort) { mutableStateOf(obdPort.toString()) }

    SectionTitle("OBD-II (адаптер ELM327 Wi‑Fi)", isDark)
    Spacer(Modifier.height(6.dp))
    SectionSubtitle("Подключение к диагностическому адаптеру", isDark)
    Spacer(Modifier.height(20.dp))

    // Status card
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cardBg).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val statusColor = when (obdState) {
            Obd2State.CONNECTED -> Color(0xFF34C759)
            Obd2State.CONNECTING -> Color(0xFFFFCC00)
            Obd2State.ERROR -> Color(0xFFFF3B30)
            Obd2State.DISCONNECTED -> textSub
        }
        Box(modifier = Modifier.size(12.dp).clip(CircleShape).background(statusColor))
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            // Статус живёт здесь, а не в кнопке; при ошибке — что проверить (аудит 2, #7, #14)
            Text(
                when (obdState) {
                    Obd2State.CONNECTED -> "Подключён"
                    Obd2State.CONNECTING -> "Подключаемся…"
                    Obd2State.ERROR -> "Адаптер не отвечает — пробуем снова"
                    Obd2State.DISCONNECTED -> "Не подключён"
                },
                fontSize = 14.sp, fontWeight = FontWeight.Medium, color = textCol
            )
            when {
                connected && elmVersion.isNotEmpty() ->
                    Text("$elmVersion  •  данных: $supportedPids", fontSize = 12.sp, color = textSub)
                obdState == Obd2State.ERROR ->
                    Text("Проверьте Wi‑Fi «WiFi_OBDII» и зажигание", fontSize = 12.sp, color = textSub)
            }
        }
    }

    Spacer(Modifier.height(16.dp))

    // IP input
    Column(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cardBg).padding(16.dp)
    ) {
        // Цифровая клавиатура, «Готово», подпись внутри поля и подсказка при ошибке (аудит 2, #6)
        val focus = androidx.compose.ui.platform.LocalFocusManager.current
        val ipOk = ipText.matches(Regex("""^(\d{1,3})(\.\d{1,3}){3}$""")) &&
            ipText.split('.').all { (it.toIntOrNull() ?: 999) <= 255 }
        val fieldColors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Accent,
            unfocusedBorderColor = if (isDark) Divider else LightDivider,
            cursorColor = Accent,
            focusedLabelColor = accentText(isDark),
            unfocusedLabelColor = textSub,
            disabledLabelColor = textSub,
            disabledTextColor = textSub,
            disabledBorderColor = if (isDark) Divider else LightDivider,
            focusedTextColor = textCol,
            unfocusedTextColor = textCol
        )
        androidx.compose.material3.OutlinedTextField(
            value = ipText,
            onValueChange = { ipText = it.filter { c -> c.isDigit() || c == '.' }.take(15) },
            modifier = Modifier.fillMaxWidth(),
            enabled = !connected,
            singleLine = true,
            label = { Text("IP-адрес адаптера") },
            isError = !ipOk && ipText.isNotEmpty(),
            supportingText = if (!ipOk && ipText.isNotEmpty()) {{ Text("Пример: 192.168.0.10") }} else null,
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                keyboardType = androidx.compose.ui.text.input.KeyboardType.Uri,
                imeAction = androidx.compose.ui.text.input.ImeAction.Next),
            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 16.sp, color = textCol),
            colors = fieldColors
        )

        Spacer(Modifier.height(12.dp))

        androidx.compose.material3.OutlinedTextField(
            value = portText,
            onValueChange = { portText = it.filter { c -> c.isDigit() }.take(5) },
            modifier = Modifier.fillMaxWidth(),
            enabled = !connected,
            singleLine = true,
            label = { Text("Порт") },
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                keyboardType = androidx.compose.ui.text.input.KeyboardType.Number,
                imeAction = androidx.compose.ui.text.input.ImeAction.Done),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { focus.clearFocus() }),
            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 16.sp, color = textCol),
            colors = fieldColors
        )
    }

    Spacer(Modifier.height(16.dp))

    // Connect/Disconnect button
    // В CONNECTING/ERROR работает цикл переподключения — его тоже можно остановить
    val active = obdState != Obd2State.DISCONNECTED
    // Кнопка — только действие; «стоп» — не разрушительное, поэтому не красный (аудит 2, #7)
    val btnColor = if (active) (if (isDark) Gray20 else Color(0xFFE2E2EA)) else Accent
    val btnTextCol = if (active) textCol else White
    val btnText = when (obdState) {
        Obd2State.CONNECTED -> "Отключить"
        Obd2State.CONNECTING, Obd2State.ERROR -> "Остановить"
        else -> "Подключить"
    }

    Box(
        modifier = Modifier.fillMaxWidth().height(TouchPrimary)
            .clip(RoundedCornerShape(12.dp)).background(btnColor)
            .clickable {
                if (active) {
                    onDisconnect()
                } else {
                    onIpChange(ipText)
                    onPortChange(portText.toIntOrNull() ?: 35000)
                    onConnect()
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Text(btnText, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = btnTextCol)
    }

    Spacer(Modifier.height(16.dp))

    // Auto-connect toggle
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cardBg)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.SyncAlt, null, tint = if (isDark) Gray40 else LightTextSub, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text("Автоподключение", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = textCol)
            Text("Подключаться к адаптеру при запуске", fontSize = 12.sp, color = textSub)
        }
        Switch(
            checked = autoConnect,
            onCheckedChange = onAutoConnectChange,
            colors = carSwitchColors(isDark)
        )
    }

    Spacer(Modifier.height(20.dp))

    SettingInfo(Icons.Rounded.Info, "Данные",
        "Обороты, напряжение, температура двигателя, нагрузка, топливо, ошибки Check Engine и др. Чего машина не отдаёт — просто не показывается.", isDark)

    Spacer(Modifier.height(12.dp))

    SettingInfo(Icons.Rounded.Wifi, "Подключение",
        "Подключите магнитолу к Wi‑Fi адаптера (обычно WiFi_OBDII). Мобильный интернет продолжит работать.", isDark)
}

// ── Section: Термометры ──────────────────────────────────────────────────
@Composable
private fun ThermometerSection(
    isDark: Boolean,
    thermometers: List<BleThermometer>,
    scanning: Boolean,
    foundDevices: List<Pair<String, String>>,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit,
    onAdd: (mac: String, name: String, zone: String) -> Unit,
    onRemove: (mac: String) -> Unit,
    onRemoved: (com.vladislav.carlauncher.ui.components.UndoAction) -> Unit = {}
) {
    val cardBg  = if (isDark) Surface else LightCard
    val textCol = if (isDark) White else LightText
    val textSub = if (isDark) Gray60 else LightTextSub
    val divColor = if (isDark) Divider else LightDivider
    var pickingZoneFor by remember { mutableStateOf<Pair<String, String>?>(null) } // mac, name
    androidx.activity.compose.BackHandler(enabled = pickingZoneFor != null) { pickingZoneFor = null }

    SectionTitle("Bluetooth-термометры", isDark)
    Spacer(Modifier.height(6.dp))
    SectionSubtitle("Xiaomi Mijia LYWSD03MMC и совместимые", isDark)
    Spacer(Modifier.height(20.dp))

    // Saved thermometers
    if (thermometers.isNotEmpty()) {
        Text("Подключённые", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = textSub)
        Spacer(Modifier.height(10.dp))
        Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cardBg)) {
            thermometers.forEachIndexed { index, t ->
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = Modifier.size(8.dp).clip(CircleShape)
                        .background(if (t.connected) Color(0xFF34C759) else Color(0xFFFF3B30)))
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${t.zone} — ${t.name}", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = textCol)
                        Row {
                            if (!t.temperature.isNaN()) {
                                Text("${String.format("%.1f", t.temperature)}°C", fontSize = 12.sp, color = accentText(isDark))
                                Spacer(Modifier.width(8.dp))
                            }
                            if (t.humidity >= 0) Text("${t.humidity}%", fontSize = 12.sp, color = textSub)
                            if (t.battery >= 0) { Spacer(Modifier.width(8.dp)); Text("Батарея ${t.battery}%", fontSize = 12.sp, color = textSub) }
                        }
                        Text(t.mac, fontSize = 12.sp, color = textSub)
                    }
                    // 48 dp + «Отменить» (аудит 2, #4, #5)
                    RowIconBtn(Icons.Rounded.Delete, "Удалить термометр", Color(0xFFFF3B30), isDark) {
                        onRemove(t.mac)
                        onRemoved(com.vladislav.carlauncher.ui.components.UndoAction("Термометр удалён") { onAdd(t.mac, t.name, t.zone) })
                    }
                }
                if (index < thermometers.size - 1) {
                    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(1.dp).background(divColor))
                }
            }
        }
        Spacer(Modifier.height(20.dp))
    }

    // Scan button
    val btnColor = if (scanning) Color(0xFFFF3B30) else Accent
    Box(modifier = Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(12.dp)).background(btnColor)
        .clickable { if (scanning) onStopScan() else onStartScan() },
        contentAlignment = Alignment.Center) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (scanning) {
                CircularProgressIndicator(color = White, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                Text("Ищем… — нажмите, чтобы остановить", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = White)
            } else {
                Icon(Icons.Rounded.BluetoothSearching, null, tint = White, modifier = Modifier.size(18.dp))
                Text("Найти термометры", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = White)
            }
        }
    }

    // Found devices
    val savedMacs = thermometers.map { it.mac }.toSet()
    val newDevices = foundDevices.filter { it.first !in savedMacs }
    if (newDevices.isNotEmpty()) {
        Spacer(Modifier.height(16.dp))
        Text("Найденные", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = textSub)
        Spacer(Modifier.height(10.dp))
        Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cardBg)) {
            newDevices.forEachIndexed { index, (mac, name) ->
                Row(modifier = Modifier.fillMaxWidth().clickable { pickingZoneFor = mac to name }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Thermostat, null, tint = Accent, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(name, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = textCol)
                        Text(mac, fontSize = 12.sp, color = textSub)
                    }
                    Icon(Icons.Rounded.Add, null, tint = Accent, modifier = Modifier.size(20.dp))
                }
                if (index < newDevices.size - 1) {
                    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(1.dp).background(divColor))
                }
            }
        }
    }

    // Zone picker dialog
    pickingZoneFor?.let { (mac, name) ->
        Spacer(Modifier.height(16.dp))
        Text("Выберите зону", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = textSub)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BleThermometer.ZONES.forEach { zone ->
                Box(modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(cardBg)
                    .clickable { onAdd(mac, name, zone); pickingZoneFor = null }
                    .padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Text(zone, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = textCol)
                }
            }
        }
    }

    Spacer(Modifier.height(20.dp))

    // Compatibility card with device illustration
    Row(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cardBg).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically) {
        // LYWSD03MMC mini illustration
        val bodyColor = if (isDark) Color(0xFFE8E8EC) else Color(0xFFF5F5F7)
        val screenBg = Color(0xFFD8DFD8)
        val screenTxt = Color(0xFF2A2A2A)
        Box(modifier = Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)).background(bodyColor),
            contentAlignment = Alignment.Center) {
            Column(modifier = Modifier.size(42.dp, 34.dp).clip(RoundedCornerShape(4.dp))
                .background(screenBg).padding(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center) {
                Text("23.4°", fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    color = screenTxt, letterSpacing = (-0.5).sp, lineHeight = 13.sp)
                Row(verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    Icon(Icons.Rounded.WaterDrop, null, tint = screenTxt.copy(alpha = 0.5f),
                        modifier = Modifier.size(6.dp))
                    Text("52%", fontSize = 7.sp, color = screenTxt.copy(alpha = 0.6f))
                }
            }
            Box(modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 3.dp)
                .size(3.dp).clip(CircleShape).background(Color(0xFFFF6900).copy(alpha = 0.6f)))
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text("Совместимость", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = textCol)
            Text("Xiaomi LYWSD03MMC, MHO-C401, CGG1 и другие Bluetooth-термометры Mijia",
                fontSize = 12.sp, color = textSub, lineHeight = 15.sp)
        }
    }
}

// ── Section: StarLine (только просмотр; вход задаётся при сборке) ──────────
@Composable
private fun StarlineSection(isDark: Boolean, state: StarlineState?, info: StarlineStatusInfo?) {
    val divColor = if (isDark) Divider else LightDivider
    SectionTitle("StarLine", isDark)
    Spacer(Modifier.height(6.dp))
    SectionSubtitle("Данные для виджетов «Машина» и «Салон». Вход в аккаунт задаётся при сборке — здесь только состояние.", isDark)
    Spacer(Modifier.height(20.dp))

    val configured = info?.configured ?: (state != null)
    val (statusTitle, statusSub) = when {
        !configured -> "Не подключён" to "Данные входа не заданы при сборке"
        state == null -> "Подключаемся…" to "Первый запрос ещё не выполнен"
        state.ok -> "Подключён" to "Данные приходят"
        else -> "Нет связи" to (friendlyError(state.error) ?: "Повторим сами")
    }
    val dot = when {
        !configured -> if (isDark) Gray60 else LightTextSub
        state?.ok == true -> Color(0xFF34C759)
        state == null -> Color(0xFFFFCC00)
        else -> Color(0xFFFF3B30)
    }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (isDark) Surface else LightCard).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(12.dp).clip(CircleShape).background(dot))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(statusTitle, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = if (isDark) White else LightText)
            Text(statusSub, fontSize = 12.sp, color = if (isDark) Gray60 else LightTextSub)
        }
    }
    if (configured && info != null) {
        Spacer(Modifier.height(16.dp))
        val last = state?.fetchTime?.let {
            val today = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US)
            val now = System.currentTimeMillis()
            val fmt = if (today.format(java.util.Date(it)) == today.format(java.util.Date(now))) "HH:mm" else "d MMM, HH:mm"
            java.text.SimpleDateFormat(fmt, java.util.Locale("ru")).format(java.util.Date(it))
        } ?: "—"
        val exhausted = info.requestsToday >= info.budget
        val minutes = info.intervalMs / 60_000L
        val interval = when {
            exhausted -> "лимит исчерпан — до завтра"
            minutes <= 1L -> "раз в минуту"
            else -> "раз в $minutes мин"
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))) {
            InfoRow("Последнее обновление", last, isDark)
            Box(Modifier.fillMaxWidth().height(1.dp).background(divColor))
            InfoRow("Запросов сегодня", "${info.requestsToday} из ${info.budget}", isDark)
            Box(Modifier.fillMaxWidth().height(1.dp).background(divColor))
            InfoRow("Опрос", interval, isDark)
        }
        Spacer(Modifier.height(12.dp))
        Text("Чем больше запросов за день, тем реже опрос: так лимит StarLine не кончается к вечеру.",
            fontSize = 12.sp, color = if (isDark) Gray60 else LightTextSub)
    }
}

// ── Section: Система ─────────────────────────────────────────────────────
@Composable
private fun HomeAssistantSection(
    isDark: Boolean,
    all: com.vladislav.carlauncher.data.HaState?,
    selected: List<String>,
    onLoad: () -> Unit,
    onSelectedChange: (String, Boolean) -> Unit
) {
    val cardBg  = if (isDark) Surface else LightCard
    val textCol = if (isDark) White else LightText
    val textSub = if (isDark) Gray60 else LightTextSub
    val divColor = if (isDark) Divider else LightDivider
    LaunchedEffect(Unit) { onLoad() }

    SectionTitle("Дом (Home Assistant)", isDark)
    Spacer(Modifier.height(6.dp))
    SectionSubtitle("Свет, который показывает виджет «Дом». Сам виджет добавляется в разделе «Виджеты».", isDark)
    Spacer(Modifier.height(20.dp))

    when {
        all == null -> Text("Загрузка…", fontSize = 14.sp, color = textSub)
        !all.ok -> {
            SettingInfo(Icons.Rounded.CloudOff, "Нет связи с домом", friendlyError(all.error) ?: "Причина неизвестна", isDark)
            Spacer(Modifier.height(12.dp))
            // Действие — кнопкой, а не пунктом со стрелкой (аудит 2, #9)
            TonalButton(Icons.Rounded.Refresh, "Проверить снова", isDark, onLoad)
        }
        else -> {
            Text("Показывать в виджете", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = textSub)
            Spacer(Modifier.height(10.dp))
            Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cardBg)) {
                all.lights.forEachIndexed { index, l ->
                    val checked = l.entityId in selected
                    Row(modifier = Modifier.fillMaxWidth().clickable { onSelectedChange(l.entityId, !checked) }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Icon(haLightIcon(l.entityId), null, tint = if (l.on) IconAmber else textSub, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(l.name, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = textCol)
                        }
                        Switch(checked = checked, onCheckedChange = { onSelectedChange(l.entityId, it) },
                            colors = carSwitchColors(isDark))
                    }
                    if (index < all.lights.size - 1) {
                        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(1.dp).background(divColor))
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Text("Кнопки в виджете идут в том порядке, в каком вы их включили.",
                fontSize = 12.sp, color = textSub)
        }
    }
}

@Composable
private fun SystemSettingsSection(isDark: Boolean) {
    val context = LocalContext.current
    SectionTitle("Система", isDark)
    Spacer(Modifier.height(6.dp))
    SectionSubtitle("Настройки Android и подключения", isDark)
    Spacer(Modifier.height(20.dp))
    // Разрешения лаунчера с состоянием — то же, что в первой настройке, но доступно всегда (аудит 2, #29)
    Text("Разрешения", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = if (isDark) Gray60 else LightTextSub)
    Spacer(Modifier.height(10.dp))
    com.vladislav.carlauncher.ui.components.PermissionsList(isDark, if (isDark) Surface else LightCard, Modifier.fillMaxWidth())
    Spacer(Modifier.height(20.dp))
    Text("Настройки Android", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = if (isDark) Gray60 else LightTextSub)
    Spacer(Modifier.height(10.dp))
    SettingLink(Icons.Rounded.Wifi, "Wi-Fi", "Беспроводные сети и точка доступа", isDark) {
        context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
    Spacer(Modifier.height(12.dp))
    SettingLink(Icons.Rounded.Bluetooth, "Bluetooth", "Подключённые устройства", isDark) {
        context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
    Spacer(Modifier.height(12.dp))
    SettingLink(Icons.Rounded.LocationOn, "Геолокация", "GPS и службы местоположения", isDark) {
        context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
    Spacer(Modifier.height(12.dp))
    SettingLink(Icons.Rounded.Apps, "Приложения", "Управление установленными приложениями", isDark) {
        context.startActivity(Intent(Settings.ACTION_APPLICATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
    Spacer(Modifier.height(12.dp))
    SettingLink(Icons.Rounded.Storage, "Хранилище", "Память устройства и карта SD", isDark) {
        context.startActivity(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
    Spacer(Modifier.height(12.dp))
    SettingLink(Icons.Rounded.DateRange, "Дата и время", "Часовой пояс и формат", isDark) {
        context.startActivity(Intent(Settings.ACTION_DATE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
    Spacer(Modifier.height(12.dp))
    SettingLink(Icons.Rounded.Language, "Язык и ввод", "Языки, клавиатура, голосовой ввод", isDark) {
        context.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
    Spacer(Modifier.height(12.dp))
    SettingLink(Icons.Rounded.Settings, "Все настройки", "Полный доступ к настройкам Android", isDark) {
        context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

// ── Section: О приложении ────────────────────────────────────────────────
@Composable
private fun AboutSection(isDark: Boolean) {
    val cardBg   = if (isDark) Surface else LightCard
    val textCol  = if (isDark) White else LightText
    val subCol   = if (isDark) Gray60 else LightTextSub
    val divColor = if (isDark) Divider else LightDivider

    SectionTitle("О приложении", isDark)
    Spacer(Modifier.height(20.dp))

    Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cardBg).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Box(modifier = Modifier.size(64.dp).clip(RoundedCornerShape(16.dp)).background(Accent.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.DirectionsCar, null, tint = Accent, modifier = Modifier.size(36.dp))
        }
        Spacer(Modifier.height(12.dp))
        Text("BradOS", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = textCol)
        Spacer(Modifier.height(4.dp))
        val ctx = LocalContext.current
        val version = remember { try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName } catch (_: Exception) { "?" } }
        Text("Версия $version", fontSize = 14.sp, color = subCol)
        Spacer(Modifier.height(4.dp))
        Text("Лаунчер для Android-магнитолы", fontSize = 13.sp, color = subCol)
    }
    val dm = LocalContext.current.resources.displayMetrics

    Spacer(Modifier.height(16.dp))
    // Характеристики — тоже скруглённой карточкой, как всё остальное
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))) {
        InfoRow("Устройство", android.os.Build.MODEL ?: "—", isDark)
        Box(Modifier.fillMaxWidth().height(1.dp).background(divColor))
        InfoRow("Платформа", (android.os.Build.BOARD ?: android.os.Build.HARDWARE ?: "—"), isDark)
        Box(Modifier.fillMaxWidth().height(1.dp).background(divColor))
        InfoRow("Разрешение", "${dm.widthPixels} × ${dm.heightPixels}", isDark)
        Box(Modifier.fillMaxWidth().height(1.dp).background(divColor))
        InfoRow("Android", "${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})", isDark)
    }
}

@Composable
private fun InfoRow(label: String, value: String, isDark: Boolean) {
    val cardBg  = if (isDark) Surface else LightCard
    val textCol = if (isDark) White else LightText
    val subCol  = if (isDark) Gray60 else LightTextSub
    Row(modifier = Modifier.fillMaxWidth().background(cardBg).padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 13.sp, color = subCol)
        Text(value, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = textCol)
    }
}

// ── Reusable setting components ───────────────────────────────────────────
@Composable
private fun SettingToggle(icon: ImageVector, title: String, subtitle: String, checked: Boolean, isDark: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val cardBg  = if (isDark) Surface else LightCard
    val textCol = if (isDark) White else LightText
    val subCol  = if (isDark) Gray60 else LightTextSub

    Row(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cardBg).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(Accent.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Accent, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = textCol)
            Text(subtitle, fontSize = 12.sp, color = subCol, lineHeight = 15.sp)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange,
            colors = carSwitchColors(isDark))
    }
}

@Composable
private fun SettingLink(icon: ImageVector, title: String, subtitle: String, isDark: Boolean, onClick: () -> Unit) {
    val cardBg  = if (isDark) Surface else LightCard
    val textCol = if (isDark) White else LightText
    val subCol  = if (isDark) Gray60 else LightTextSub

    Row(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cardBg)
        .clickable(onClick = onClick).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(Accent.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Accent, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = textCol)
            Text(subtitle, fontSize = 12.sp, color = subCol, lineHeight = 15.sp)
        }
        Icon(Icons.Rounded.ChevronRight, null, tint = if (isDark) Gray60 else LightTextSub, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun SettingInfo(icon: ImageVector, title: String, subtitle: String, isDark: Boolean) {
    val cardBg  = if (isDark) Surface else LightCard
    val textCol = if (isDark) White else LightText
    val subCol  = if (isDark) Gray60 else LightTextSub
    Row(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cardBg).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = Modifier.size(40.dp).clip(RoundedCornerShape(10.dp))
            .background(Gray20.copy(alpha = if (isDark) 1f else 0.5f)),
            contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = if (isDark) Gray60 else LightTextSub, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = textCol)
            Text(subtitle, fontSize = 12.sp, color = subCol, lineHeight = 15.sp)
        }
    }
}

@Composable
private fun TonalButton(icon: ImageVector, label: String, isDark: Boolean, onClick: () -> Unit) {
    Row(Modifier.heightIn(min = TouchPrimary).clip(RoundedCornerShape(RadiusInner))
        .background(Accent.copy(alpha = if (isDark) 0.16f else 0.12f)).clickable(onClick = onClick)
        .padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = accentText(isDark), modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = accentText(isDark))
    }
}

@Composable
private fun SectionTitle(text: String, isDark: Boolean) {
    Text(text, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = if (isDark) White else LightText)
}

@Composable
private fun SectionSubtitle(text: String, isDark: Boolean) {
    Text(text, fontSize = 13.sp, color = if (isDark) Gray60 else LightTextSub)
}


