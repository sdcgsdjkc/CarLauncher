package com.vladislav.carlauncher.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.drawText
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import com.google.accompanist.drawablepainter.rememberDrawablePainter
import com.vladislav.carlauncher.data.*
import com.vladislav.carlauncher.ui.components.AppIconCard
import com.vladislav.carlauncher.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.graphics.SolidColor
import java.util.Calendar

// ── Grid placement ──────────────────────────────────────────────────────
// idx — позиция виджета во входном списке (а не indexOf: одинаковые виджеты равны как data class)
internal data class WidgetPlacement(val config: HomeWidgetConfig, val col: Int, val row: Int, val idx: Int)

internal const val GRID_COLS = 4
internal const val GRID_ROWS = 2
private const val CELLS_PER_PAGE = GRID_COLS * GRID_ROWS

/**
 * Раскладка: сначала виджеты с закреплённым местом (pos), если помещаются и не пересекаются;
 * затем остальные — в первую свободную клетку (страница за страницей, слева направо, сверху вниз).
 */
internal fun placeWidgetsPages(widgets: List<HomeWidgetConfig>): List<List<WidgetPlacement>> {
    val grids = mutableListOf<Array<BooleanArray>>()
    val placed = mutableListOf<Pair<Int, WidgetPlacement>>()   // page to placement
    fun grid(p: Int): Array<BooleanArray> { while (grids.size <= p) grids.add(Array(GRID_ROWS) { BooleanArray(GRID_COLS) }); return grids[p] }
    fun fits(p: Int, c: Int, r: Int, cs: Int, rs: Int): Boolean {
        if (c < 0 || r < 0 || c + cs > GRID_COLS || r + rs > GRID_ROWS) return false
        val g = grid(p); for (dr in 0 until rs) for (dc in 0 until cs) if (g[r + dr][c + dc]) return false
        return true
    }
    fun occupy(p: Int, c: Int, r: Int, cs: Int, rs: Int) { val g = grid(p); for (dr in 0 until rs) for (dc in 0 until cs) g[r + dr][c + dc] = true }

    val flow = mutableListOf<Int>()
    widgets.forEachIndexed { i, w ->
        val cs = w.colSpan.coerceIn(1, GRID_COLS); val rs = w.rowSpan.coerceIn(1, GRID_ROWS)
        val pos = w.pos
        if (pos != null) {
            val p = pos / CELLS_PER_PAGE; val r = (pos % CELLS_PER_PAGE) / GRID_COLS; val c = pos % GRID_COLS
            if (p < 20 && fits(p, c, r, cs, rs)) { occupy(p, c, r, cs, rs); placed += p to WidgetPlacement(w, c, r, i); return@forEachIndexed }
        }
        flow += i
    }
    for (i in flow) {
        val w = widgets[i]; val cs = w.colSpan.coerceIn(1, GRID_COLS); val rs = w.rowSpan.coerceIn(1, GRID_ROWS)
        var p = 0
        while (true) {
            var done = false
            loop@ for (r in 0 until GRID_ROWS) for (c in 0 until GRID_COLS) {
                if (fits(p, c, r, cs, rs)) { occupy(p, c, r, cs, rs); placed += p to WidgetPlacement(w, c, r, i); done = true; break@loop }
            }
            if (done) break
            p++
        }
    }
    // Пустые страницы (например, после переноса) не показываем
    val usedPages = placed.map { it.first }.distinct().sorted()
    val pages = usedPages.map { pg -> placed.filter { it.first == pg }.map { it.second }.sortedBy { it.row * GRID_COLS + it.col } }
    return pages.ifEmpty { listOf(emptyList()) }
}

/** Текущие места всех виджетов: idx → (страница по порядку показа, placement). */
private fun currentPlaces(widgets: List<HomeWidgetConfig>): Map<Int, Pair<Int, WidgetPlacement>> {
    val m = mutableMapOf<Int, Pair<Int, WidgetPlacement>>()
    placeWidgetsPages(widgets).forEachIndexed { pi, pl -> pl.forEach { m[it.idx] = pi to it } }
    return m
}

private fun freezeAll(widgets: List<HomeWidgetConfig>, places: Map<Int, Pair<Int, WidgetPlacement>>) =
    widgets.mapIndexed { i, w -> places[i]?.let { (p, pl) -> w.copy(pos = p * CELLS_PER_PAGE + pl.row * GRID_COLS + pl.col) } ?: w }.toMutableList()

/** Помещается ли виджет [index] в клетку (page, c, r), не считая его самого. */
private fun canPlace(widgets: List<HomeWidgetConfig>, places: Map<Int, Pair<Int, WidgetPlacement>>, index: Int, page: Int, c: Int, r: Int): Boolean {
    val w = widgets[index]; val cs = w.colSpan.coerceIn(1, GRID_COLS); val rs = w.rowSpan.coerceIn(1, GRID_ROWS)
    if (c < 0 || r < 0 || c + cs > GRID_COLS || r + rs > GRID_ROWS || page < 0) return false
    return places.none { (i, pp) ->
        val (p, o) = pp
        i != index && p == page &&
            o.col < c + cs && c < o.col + o.config.colSpan.coerceIn(1, GRID_COLS) &&
            o.row < r + rs && r < o.row + o.config.rowSpan.coerceIn(1, GRID_ROWS)
    }
}

/**
 * Перенести виджет [index] в клетку (page, c, r) — для тапа по пустой клетке на схеме.
 * Если виджет не влезает с этой клетки, пробуем сдвинуть его влево/вверх, чтобы влез. null — некуда.
 */
internal fun moveWidgetTo(widgets: List<HomeWidgetConfig>, index: Int, page: Int, c: Int, r: Int): List<HomeWidgetConfig>? {
    val places = currentPlaces(widgets)
    val w = widgets[index]; val cs = w.colSpan.coerceIn(1, GRID_COLS); val rs = w.rowSpan.coerceIn(1, GRID_ROWS)
    val candidates = (0 until cs).flatMap { dc -> (0 until rs).map { dr -> (c - dc) to (r - dr) } }
    val (tc, tr) = candidates.firstOrNull { (cc, rr) -> canPlace(widgets, places, index, page, cc, rr) } ?: return null
    return freezeAll(widgets, places).also { it[index] = it[index].copy(pos = page * CELLS_PER_PAGE + tr * GRID_COLS + tc) }
}

/** Ближайшее свободное место для виджета на странице [page] к клетке (c, r). */
private fun nearestFit(widgets: List<HomeWidgetConfig>, places: Map<Int, Pair<Int, WidgetPlacement>>, index: Int, page: Int, c: Int, r: Int): Pair<Int, Int>? {
    val spots = (0 until GRID_ROWS).flatMap { rr -> (0 until GRID_COLS).map { cc -> cc to rr } }
        .filter { (cc, rr) -> canPlace(widgets, places, index, page, cc, rr) }
    return spots.minByOrNull { (cc, rr) -> kotlin.math.abs(cc - c) * 2 + kotlin.math.abs(rr - r) * 3 }
}

/**
 * Сдвиг виджета стрелкой.
 * ← → — по ряду на ближайшее место (перешагивая мешающие виджеты); упёрлись в край экрана — на предыдущую/
 *       следующую страницу (страницы листаются влево-вправо), в ближайшее подходящее место; → с последней
 *       страницы создаёт новую.
 * ↑ ↓ — только в пределах страницы.
 * Виджет того же размера ровно на соседнем месте — меняемся местами. Остальные виджеты не сдвигаются.
 * @return новый список или null, если сдвигать некуда (стрелка серая).
 */
internal fun moveWidgetOnGrid(widgets: List<HomeWidgetConfig>, index: Int, dc: Int, dr: Int): List<HomeWidgetConfig>? {
    val places = currentPlaces(widgets)
    val (p, me) = places[index] ?: return null
    val cs = me.config.colSpan.coerceIn(1, GRID_COLS); val rs = me.config.rowSpan.coerceIn(1, GRID_ROWS)
    val pageCount = places.values.maxOf { it.first } + 1
    fun place(page: Int, c: Int, r: Int) = freezeAll(widgets, places).also {
        it[index] = it[index].copy(pos = page * CELLS_PER_PAGE + r * GRID_COLS + c)
    }
    // Обмен с соседом того же размера, стоящим вплотную в направлении движения
    places.entries.firstOrNull { (i, pp) ->
        val o = pp.second
        i != index && pp.first == p &&
            o.config.colSpan.coerceIn(1, GRID_COLS) == cs && o.config.rowSpan.coerceIn(1, GRID_ROWS) == rs &&
            o.col == me.col + dc * cs && o.row == me.row + dr * rs
    }?.let { (o, _) ->
        val frozen = freezeAll(widgets, places)
        val myPos = frozen[index].pos; frozen[index] = frozen[index].copy(pos = frozen[o].pos); frozen[o] = frozen[o].copy(pos = myPos)
        return frozen
    }
    if (dr != 0) {
        val r = me.row + dr
        return if (r >= 0 && r + rs <= GRID_ROWS && canPlace(widgets, places, index, p, me.col, r)) place(p, me.col, r) else null
    }
    // По ряду в сторону dc
    var c = me.col + dc
    while (c >= 0 && c + cs <= GRID_COLS) {
        if (canPlace(widgets, places, index, p, c, me.row)) return place(p, c, me.row)
        c += dc
    }
    // Край экрана → соседние страницы по очереди (вправо — вплоть до новой пустой)
    val targets = if (dc < 0) (p - 1 downTo 0) else (p + 1..pageCount)
    for (np in targets) {
        val fit = nearestFit(widgets, places, index, np, if (dc < 0) GRID_COLS - cs else 0, me.row)
        if (fit != null) return place(np, fit.first, fit.second)
    }
    return null
}

private enum class WidgetShape { SQUARE, WIDE, TALL, LARGE }

private fun widgetShape(cs: Int, rs: Int): WidgetShape = when {
    cs >= 2 && rs >= 2 -> WidgetShape.LARGE
    cs >= 2 -> WidgetShape.WIDE
    rs >= 2 -> WidgetShape.TALL
    else -> WidgetShape.SQUARE
}

// ── Panel wrapper — passes available dimensions to content ───────────────
@Composable
private fun WidgetPanel(
    modifier: Modifier,
    isDark: Boolean,
    padding: Dp = 14.dp,
    background: Brush? = null,
    glow: Color? = null,
    content: @Composable (w: Dp, h: Dp) -> Unit
) {
    val shape = RoundedCornerShape(20.dp)
    val lite = LocalLiteMode.current
    val glowOn = glow != null && lite == 0
    // Полупрозрачные карточки (~85%): обои мягко просвечивают, текст читается так же
    val bgBrush = background ?: if (lite >= 2) {
        SolidColor(if (isDark) Color(0xD90F1124) else Color(0xE6FAFAFD))   // однотонно — дешевле градиента
    } else if (isDark) {
        Brush.linearGradient(
            colors = listOf(Color(0xD912142A), Color(0xD90B0C1C)),
            start = Offset.Zero, end = Offset(0f, 600f)
        )
    } else {
        Brush.linearGradient(
            colors = listOf(Color(0xE6FFFFFF), Color(0xE6F4F4FA)),
            start = Offset.Zero, end = Offset(0f, 600f)
        )
    }
    val borderColor = if (isDark) Color(0xFF2A2C4E).copy(alpha = 0.7f)
                      else Color(0xFFD0D0E0).copy(alpha = 0.5f)

    BoxWithConstraints(
        modifier = modifier
            .clip(shape)
            .background(bgBrush)
            .then(if (glowOn) Modifier.drawBehind {
                // мягкое круглое свечение в правом верхнем углу (солнце/луна)
                val r = size.maxDimension * 0.75f
                drawCircle(Brush.radialGradient(listOf(glow!!, Color.Transparent),
                    center = Offset(size.width, 0f), radius = r), radius = r, center = Offset(size.width, 0f))
                // glow гарантированно не null внутри glowOn
            } else Modifier)
            .border(0.5.dp, borderColor, shape)
            .padding(padding)
    ) {
        content(maxWidth, maxHeight)
    }
}

/** Заголовок карточки в едином стиле: иконка + подпись, справа — необязательная метка. */
@Composable
private fun WidgetHeader(
    icon: ImageVector, title: String, isDark: Boolean,
    tint: Color? = null, trailing: (@Composable () -> Unit)? = null
) {
    val c = tint ?: if (isDark) Color(0xFF8A8DB0) else LightTextSub
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = c, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(6.dp))
        Text(title, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = c,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        trailing?.invoke()
    }
}

/** Маленькая «пилюля» (источник данных, статус). */
@Composable
private fun Chip(text: String, color: Color) {
    Box(Modifier.clip(RoundedCornerShape(8.dp)).background(color.copy(alpha = 0.16f))
        .padding(horizontal = 7.dp, vertical = 2.dp)) {
        Text(text, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = color, letterSpacing = 0.5.sp)
    }
}

// ═════════════════════════════════════════════════════════════════════════
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    widgets: List<HomeWidgetConfig>,
    /** Индексы виджетов в полном списке ViewModel (если часть скрыта фильтром). null = совпадают. */
    widgetSourceIndices: List<Int>? = null,
    pinnedApps: List<AppInfo?>,
    isLoading: Boolean,
    isDark: Boolean,
    showLabels: Boolean,
    gpsSpeedKmh: () -> Int,
    gpsBearing: () -> Float,
    weatherInfo: WeatherInfo?,
    mediaTitle: String,
    mediaArtist: String,
    mediaArtwork: Bitmap?,
    mediaPlaying: Boolean,
    mediaPositionMs: () -> Long = { 0L },
    mediaDurationMs: Long = 0L,
    batteryLevel: Int,
    batteryTemp: Float,
    ramUsedMb: Int,
    ramTotalMb: Int,
    cpuTemp: Float,
    obdState: Obd2State,
    obdData: () -> Obd2Data,
    thermometers: List<BleThermometer>,
    starline: com.vladislav.carlauncher.data.StarlineState? = null,
    allApps: List<AppInfo>,
    onAppClick: (String) -> Unit,
    onOpenDrawer: () -> Unit,
    onSlotLongPress: (Int) -> Unit,
    onSlotTap: (Int) -> Unit,
    onSwapSlots: (Int, Int) -> Unit,
    onSwipeDown: () -> Unit,
    onMoveWidget: (Int, Int) -> Unit = { _, _ -> },
    onRemoveWidget: (Int) -> Unit = {},
    onMediaWidgetVisible: (Boolean) -> Unit = {},
    onPlayPause: () -> Unit = {},
    onSkipNext: () -> Unit = {},
    onSkipPrev: () -> Unit = {},
    onWakeBt: () -> Unit = {},
    onOpenFullscreenPlayer: () -> Unit = {},
    /** Меняется при нажатии «Домой»: выйти из редактирования и вернуться на первую страницу */
    homeSignal: Int = 0,
    modifier: Modifier = Modifier
) {
    val pages = remember(widgets) { placeWidgetsPages(widgets) }
    val pagerState = rememberPagerState(pageCount = { pages.size })

    // Track whether MEDIA widget is on the current page
    val currentPage = pagerState.currentPage
    LaunchedEffect(currentPage, pages) {
        val hasMedia = pages.getOrNull(currentPage)
            ?.any { it.config.type == WidgetType.MEDIA } == true
        onMediaWidgetVisible(hasMedia)
    }

    // Edit mode: long-press on empty area or widget to enter
    var editMode by remember { mutableStateOf(false) }
    // Selected widget index (in the flat widgets list) for swap
    var selectedIdx by remember { mutableStateOf(-1) }
    // Аппаратная/экранная «Назад» выходит из режима редактирования
    androidx.activity.compose.BackHandler(enabled = editMode) { editMode = false; selectedIdx = -1 }
    LaunchedEffect(homeSignal) {
        if (homeSignal != 0) {
            editMode = false; selectedIdx = -1
            if (pagerState.currentPage != 0) pagerState.animateScrollToPage(0)
        }
    }

    // Build a mapping from (pageIndex, placementIndex) to flat widget index
    val flatIndexMap = remember(pages, widgetSourceIndices) {
        val map = mutableMapOf<Pair<Int, Int>, Int>()
        pages.forEachIndexed { pi, placements ->
            placements.forEachIndexed { pli, placement ->
                map[pi to pli] = widgetSourceIndices?.getOrNull(placement.idx) ?: placement.idx
            }
        }
        map
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(editMode) {
                if (!editMode) {
                    detectVerticalDragGestures { _, d -> if (d > 40) onSwipeDown() }
                }
            }
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            userScrollEnabled = !editMode
        ) { pageIndex ->
            BoxWithConstraints(modifier = Modifier.fillMaxSize().padding(8.dp)) {
                val gap = 6.dp
                val cellW = (maxWidth - gap * 3) / 4
                val cellH = (maxHeight - gap) / 2

                (pages.getOrNull(pageIndex) ?: return@BoxWithConstraints).forEachIndexed { pli, p ->
                    val cs = p.config.colSpan.coerceIn(1, 4)
                    val rs = p.config.rowSpan.coerceIn(1, 2)
                    val x = (cellW + gap) * p.col
                    val y = (cellH + gap) * p.row
                    val w = cellW * cs + gap * (cs - 1)
                    val h = cellH * rs + gap * (rs - 1)
                    val shape = widgetShape(cs, rs)
                    val flatIdx = flatIndexMap[pageIndex to pli] ?: -1
                    val isSelected = editMode && selectedIdx == flatIdx

                    val editScale by animateFloatAsState(
                        if (editMode) 0.93f else 1f, tween(200), label = "es"
                    )

                    Box(
                        modifier = Modifier
                            .offset(x = x, y = y)
                            .size(width = w, height = h)
                            .graphicsLayer { scaleX = editScale; scaleY = editScale }
                            .combinedClickable(
                                onClick = {},
                                onLongClick = {
                                    if (!editMode) {
                                        editMode = true
                                        selectedIdx = -1
                                    }
                                }
                            )
                    ) {
                        // Inner box with border (so border doesn't overlap delete button)
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .then(
                                    if (editMode && isSelected)
                                        Modifier.border(2.dp, Accent, RoundedCornerShape(18.dp))
                                    else if (editMode)
                                        Modifier.border(
                                            1.dp,
                                            (if (isDark) Gray40 else LightDivider).copy(alpha = 0.5f),
                                            RoundedCornerShape(18.dp)
                                        )
                                    else Modifier
                                )
                                .padding(if (editMode) 3.dp else 0.dp)
                        ) {
                            val wMod = Modifier.fillMaxSize()
                            when (p.config.type) {
                                WidgetType.SPEED   -> SpeedWidgetLive(obdState, obdData, gpsSpeedKmh, isDark, shape, wMod)
                                WidgetType.WEATHER -> WeatherWidget(weatherInfo, isDark, shape, wMod)
                                WidgetType.APPS    -> AppsWidget(pinnedApps, isLoading, isDark, showLabels, onAppClick, onSlotLongPress, onSlotTap, onSwapSlots, shape, wMod)
                                WidgetType.MEDIA   -> MediaWidget(mediaTitle, mediaArtist, mediaArtwork, mediaPlaying, mediaPositionMs, mediaDurationMs, isDark, shape, onPlayPause, onSkipNext, onSkipPrev, onWakeBt, onOpenFullscreenPlayer, wMod)
                                WidgetType.CLOCK   -> ClockWidget(isDark, shape, wMod)
                                WidgetType.APP     -> AppShortcutWidget(p.config.extra, isDark, allApps, onAppClick, shape, wMod)
                                WidgetType.NAV     -> NavWidget(gpsBearing, isDark, shape, wMod)
                                WidgetType.SYSTEM  -> SystemWidget(batteryLevel, batteryTemp, ramUsedMb, ramTotalMb, cpuTemp, isDark, shape, wMod)
                                WidgetType.OBD     -> ObdWidget(obdState, obdData, isDark, shape, wMod)
                                WidgetType.THERMOMETER -> ThermometerWidget(thermometers, isDark, shape, wMod)
                                WidgetType.STARLINE -> StarlineWidget(starline, isDark, shape, wMod)
                                WidgetType.CAR -> CarStatusWidget(starline, isDark, shape, wMod)
                            }

                            // Edit mode: intercept all internal touches
                            if (editMode) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clickable {
                                            if (flatIdx >= 0) {
                                                if (selectedIdx >= 0 && selectedIdx != flatIdx) {
                                                    onMoveWidget(selectedIdx, flatIdx)
                                                    selectedIdx = -1
                                                } else if (selectedIdx == flatIdx) {
                                                    selectedIdx = -1
                                                } else {
                                                    selectedIdx = flatIdx
                                                }
                                            }
                                        }
                                )
                            }
                        }

                        // Edit mode overlay: delete button (outside the border)
                        if (editMode && flatIdx >= 0) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFFF3B30))
                                    .clickable {
                                        onRemoveWidget(flatIdx)
                                        selectedIdx = -1
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.Close, null, tint = White,
                                    modifier = Modifier.size(20.dp))
                            }

                            // Widget type label
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 6.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color.Black.copy(alpha = 0.6f))
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    p.config.type.label(),
                                    fontSize = 10.sp,
                                    color = White,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            }
        }

        // Edit mode controls
        if (editMode) {
            // "Done" button
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 8.dp, end = 12.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Accent)
                    .clickable {
                        editMode = false
                        selectedIdx = -1
                    }
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text("Готово", fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    color = White)
            }

            // Hint text
            if (selectedIdx < 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(top = 10.dp, start = 12.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.Black.copy(alpha = 0.55f))
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text("Нажмите виджет для перемещения",
                        fontSize = 11.sp, color = White.copy(alpha = 0.8f))
                }
            } else {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(top = 10.dp, start = 12.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Accent.copy(alpha = 0.7f))
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text("Нажмите второй виджет для замены",
                        fontSize = 11.sp, color = White)
                }
            }
        }
    }
}

// ── Speed widget ────────────────────────────────────────────────────────
@Composable
private fun SpeedWidget(speed: Int, fromObd: Boolean, isDark: Boolean, shape: WidgetShape, modifier: Modifier) {
    val textCol = if (isDark) White else LightText
    val textSub = if (isDark) Gray60 else LightTextSub
    val hasData = speed >= 0
    val chip: @Composable () -> Unit = {
        Chip(if (fromObd) "OBD" else "GPS", if (fromObd) Color(0xFF34C759) else if (hasData) Accent else textSub)
    }
    WidgetPanel(modifier, isDark) { w, h ->
        Column(Modifier.fillMaxSize()) {
            WidgetHeader(Icons.Rounded.Speed, "Скорость", isDark, trailing = chip)
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                val isWide = shape == WidgetShape.WIDE || shape == WidgetShape.LARGE
                val gSz = if (isWide) min(w * 0.5f, h * 0.8f) else min(w * 0.92f, (h - 24.dp) * 0.92f)
                SpeedGauge(speed, isDark, gSz)
            }
        }
    }
}

// ── Weather widget ──────────────────────────────────────────────────────
private fun isNightNow(): Boolean {
    val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    return h < 6 || h >= 19
}

/** Монохромная иконка вместо цветных эмодзи. */
private fun weatherIcon(code: Int, night: Boolean): ImageVector = when (code) {
    0, 1 -> if (night) Icons.Rounded.Bedtime else Icons.Rounded.WbSunny
    2 -> Icons.Rounded.WbCloudy
    3, in 45..48 -> Icons.Rounded.Cloud
    in 51..67, in 80..82 -> Icons.Rounded.Umbrella
    in 71..77, 85, 86 -> Icons.Rounded.AcUnit
    in 95..99 -> Icons.Rounded.Thunderstorm
    else -> Icons.Rounded.Cloud
}

/**
 * «Небо» карточки погоды. Яркость — как у остальных карточек: в тёмной теме цвет неба смешан с фоном
 * карточек, в светлой — свои пастельные варианты. Возвращает (верх, низ) градиента и цвет свечения.
 */
private fun weatherSky(code: Int, night: Boolean, isDark: Boolean): Pair<List<Color>, Color> {
    val thunder = code in 95..99
    val snow = code in 71..77 || code == 85 || code == 86
    val rain = code in 51..67 || code in 80..82
    val cloudy = code == 3 || code in 45..48
    if (!isDark) {
        // Светлая тема: пастельное небо (полупрозрачное, как остальные карточки)
        val top = when {
            thunder -> Color(0xFFE3DCF2); snow -> Color(0xFFE4EEF9); rain -> Color(0xFFD9E3EC)
            cloudy -> Color(0xFFE5E8EE); night -> Color(0xFFDCDDF2); else -> Color(0xFFD3E5FA)
        }
        val glow = when { night || thunder -> Color(0x30A0B4FF); cloudy || rain -> Color(0x20FFFFFF); else -> Color(0x50FFD27A) }
        return listOf(top.copy(alpha = 0.9f), Color(0xE6F4F4FA)) to glow
    }
    val (sky, glow) = when {
        thunder -> listOf(Color(0xFF2B2140), Color(0xFF151324)) to Color(0x28A78BFA)
        snow -> if (night) listOf(Color(0xFF233049), Color(0xFF121A2B)) to Color(0x28BFE3FF)
                else listOf(Color(0xFF4D6A8C), Color(0xFF26364D)) to Color(0x30E8F4FF)
        rain -> listOf(Color(0xFF263447), Color(0xFF131B27)) to Color(0x205AC8FA)
        cloudy -> if (night) listOf(Color(0xFF242A38), Color(0xFF14171F)) to Color(0x149BA6BF)
                  else listOf(Color(0xFF4A5568), Color(0xFF2A303C)) to Color(0x20D0D8E6)
        night -> listOf(Color(0xFF1B2450), Color(0xFF0D1229)) to Color(0x28A0B4FF)
        else -> listOf(Color(0xFF2F6FB5), Color(0xFF1B3D6E)) to Color(0x48FFD27A)
    }
    // Тёмная тема: небо наполовину смешано с фоном карточек и с той же прозрачностью (~85%)
    val base = listOf(Color(0xFF12142A), Color(0xFF0B0C1C))
    return sky.mapIndexed { k, c -> androidx.compose.ui.graphics.lerp(base[k], c, 0.5f).copy(alpha = 0.85f) } to glow
}

@Composable
/** Риск гололёда: ледяной дождь, либо осадки у нуля, либо температура в «чёрной» зоне около 0°C. */
private fun iceWarning(info: WeatherInfo): Boolean {
    val c = info.weatherCode
    if (c == 56 || c == 57 || c == 66 || c == 67) return true          // ледяная морось/дождь — точно
    val precip = c in intArrayOf(51, 53, 55, 61, 63, 65, 71, 73, 75, 77, 80, 81, 82, 85, 86)
    return (info.tempC in -5f..2f && precip) || info.tempC in -2f..1f  // у нуля — наледь
}

@Composable
private fun WeatherWidget(info: WeatherInfo?, isDark: Boolean, shape: WidgetShape, modifier: Modifier) {
    if (info == null) {
        val textSub = if (isDark) Gray60 else LightTextSub
        WidgetPanel(modifier, isDark) { _, _ ->
            Column(Modifier.fillMaxSize()) {
                WidgetHeader(Icons.Rounded.Cloud, "Погода", isDark)
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    Text("Ждём GPS и интернет…", fontSize = 13.sp, color = textSub, textAlign = TextAlign.Center)
                }
            }
        }
        return
    }
    val night = remember(info.fetchTime, info.isDay) { info.isDay?.not() ?: isNightNow() }
    val (sky, glow) = remember(info.weatherCode, night, isDark) { weatherSky(info.weatherCode, night, isDark) }
    val lite = LocalLiteMode.current
    val bg = remember(sky, lite) { if (lite >= 2) SolidColor(sky[1]) else Brush.verticalGradient(sky) }
    val icon = weatherIcon(info.weatherCode, night)
    // Цвет текста — по теме (в светлой теме небо пастельное, текст тёмный)
    val white = if (isDark) White else LightText
    val sub = if (isDark) Gray60 else LightTextSub

    // Фон — как у всех карточек; погоду передаёт только иконка
    WidgetPanel(modifier, isDark) { w, h ->
        val isWide = shape == WidgetShape.WIDE || shape == WidgetShape.LARGE
        val compact = shape == WidgetShape.SQUARE
        Column(Modifier.fillMaxSize()) {
            WidgetHeader(Icons.Rounded.Place, "Погода", isDark)
            Row(Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    val tSz = if (isWide) (h.value * 0.36f) else if (compact) (h.value * 0.3f) else (w.value * 0.32f)
                    Text("${info.tempC.roundToInt()}°", fontSize = tSz.sp, fontWeight = FontWeight.Light,
                        color = white, letterSpacing = (-2).sp, lineHeight = tSz.sp)
                    Text(info.condition(), fontSize = if (compact) 13.sp else 16.sp, color = sub, maxLines = 1)
                    if (!compact) {
                        info.feelsC?.let { f ->
                            if (kotlin.math.abs(f - info.tempC) >= 1f)
                                Text("ощущается как ${f.roundToInt()}°", fontSize = 13.sp, color = sub)
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Air, null, tint = sub, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("${info.windKmh.roundToInt()} км/ч", fontSize = 13.sp, color = sub)
                        }
                        if (iceWarning(info)) {
                            Spacer(Modifier.height(8.dp))
                            Row(Modifier.clip(RoundedCornerShape(8.dp)).background(Color(0x33FF9500))
                                .padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Warning, null, tint = Color(0xFFFFB04D), modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Осторожно, гололёд", fontSize = 12.sp, fontWeight = FontWeight.Medium,
                                    color = if (isDark) Color(0xFFFFCB80) else Color(0xFFB36A00))
                            }
                        }
                    }
                }
                if (!compact || isWide) {
                    Icon(icon, null, tint = white.copy(alpha = 0.9f),
                        modifier = Modifier.size(min(w, h) * (if (isWide) 0.42f else 0.34f)))
                }
            }
            if (compact) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, null, tint = sub, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("${info.windKmh.roundToInt()} км/ч", fontSize = 12.sp, color = sub)
                }
            }
        }
    }
}

// ── Apps widget ─────────────────────────────────────────────────────────
@Composable
private fun AppsWidget(
    pinnedApps: List<AppInfo?>, isLoading: Boolean, isDark: Boolean, showLabels: Boolean,
    onAppClick: (String) -> Unit, onSlotLongPress: (Int) -> Unit, onSlotTap: (Int) -> Unit,
    onSwapSlots: (Int, Int) -> Unit,
    shape: WidgetShape, modifier: Modifier
) {
    var swapIdx by remember { mutableStateOf(-1) }

    WidgetPanel(modifier, isDark) { w, hFull ->
        val h = hFull - 26.dp   // место под заголовок
        Column(Modifier.fillMaxSize()) {
        WidgetHeader(Icons.Rounded.Apps, "Приложения", isDark)
        if (isLoading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Accent, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
            }
        } else {
            // Раскладка подбирается под размер виджета: перебираем число колонок и берём вариант
            // с самыми крупными иконками (на весь экран — 2–3 ряда, в узкой полосе — один ряд)
            val n = pinnedApps.size.coerceAtLeast(1)
            val labelsWanted = showLabels && shape != WidgetShape.SQUARE
            val (cols, rows) = (1..n).map { c -> c to (n + c - 1) / c }
                .maxByOrNull { (c, r) ->
                    val cw = w.value / c
                    val ch = h.value / r * (if (labelsWanted) 0.75f else 1f)   // часть высоты уходит под подпись
                    minOf(cw, ch) - (c * r - n) * 0.5f                        // лёгкий штраф за пустые ячейки
                } ?: (1 to 1)

            val cellW = w / cols
            val cellH = h / rows
            val labels = labelsWanted
            val contSz = min(cellW * 0.66f, cellH * (if (labels) 0.6f else 0.72f))
            val iconSz = contSz * 0.72f

            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly,
                horizontalAlignment = Alignment.CenterHorizontally) {
                var idx = 0
                repeat(rows) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically) {
                        repeat(cols) {
                            if (idx < pinnedApps.size) {
                                val i = idx
                                val app = pinnedApps[i]
                                val isSwapSelected = swapIdx == i

                                Box(contentAlignment = Alignment.Center) {
                                    if (app != null) {
                                        Box(
                                            modifier = if (isSwapSelected) Modifier
                                                .border(2.dp, Accent, RoundedCornerShape(14.dp))
                                                .padding(1.dp)
                                            else Modifier
                                        ) {
                                            AppIconCard(
                                                app = app, isDark = isDark,
                                                showLabel = labels,
                                                cardWidth = cellW, containerSize = contSz, iconSize = iconSz,
                                                onClick = {
                                                    if (swapIdx >= 0 && swapIdx != i) {
                                                        onSwapSlots(swapIdx, i)
                                                        swapIdx = -1
                                                    } else if (swapIdx == i) {
                                                        swapIdx = -1
                                                    } else {
                                                        onAppClick(app.packageName)
                                                    }
                                                },
                                                onLongClick = {
                                                    swapIdx = if (swapIdx == i) -1 else i
                                                }
                                            )
                                        }

                                        // Remove button in swap mode
                                        if (isSwapSelected) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .offset(x = 8.dp, y = (-8).dp)
                                                    .size(36.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(0xFFFF3B30))
                                                    .clickable {
                                                        onSlotLongPress(i)
                                                        swapIdx = -1
                                                    },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(Icons.Rounded.Close, null, tint = White, modifier = Modifier.size(20.dp))
                                            }
                                        }
                                    } else {
                                        EmptySlot(isDark, contSz, cellW) {
                                            if (swapIdx >= 0) {
                                                onSwapSlots(swapIdx, i)
                                                swapIdx = -1
                                            } else {
                                                onSlotTap(i)
                                            }
                                        }
                                    }
                                }
                                idx++
                            } else {
                                Spacer(Modifier.width(cellW))
                            }
                        }
                    }
                }
            }
        }
    }
    }
}

// ── Media widget ────────────────────────────────────────────────────────
@Composable
private fun MediaWidget(
    title: String, artist: String, artwork: Bitmap?, playing: Boolean,
    positionMs: () -> Long, durationMs: Long,
    isDark: Boolean, shape: WidgetShape,
    onPlayPause: () -> Unit, onNext: () -> Unit, onPrev: () -> Unit,
    onWakeBt: () -> Unit, onExpand: () -> Unit,
    modifier: Modifier
) {
    val textCol = if (isDark) White else LightText
    val textSub = if (isDark) Gray60 else LightTextSub
    val albumBg = if (isDark) Color(0xFF12122A) else Color(0xFFECECF5)

    // Alpha animation: fade new artwork in smoothly
    val artAlpha by animateFloatAsState(
        targetValue = if (artwork != null) 1f else 0f,
        animationSpec = tween(200), label = "artAlpha"
    )

    val isWide = shape == WidgetShape.WIDE || shape == WidgetShape.LARGE

    // Карточка — ровно как у остальных виджетов; цвет трека живёт только в свечении вокруг обложки
    Box(modifier) {
        WidgetPanel(Modifier.matchParentSize(), isDark) { w, h ->
            Column(Modifier.fillMaxSize()) {
                WidgetHeader(Icons.Rounded.MusicNote, "Музыка", isDark, trailing = {
                    if (playing) Chip("ИГРАЕТ", Accent)
                })
                Spacer(Modifier.height(10.dp))
                if (isWide) {
                    Row(Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        val cover = min(h - 40.dp, w * 0.42f)
                        MediaCover(artwork, artAlpha, isDark, cover, onExpand)
                        Spacer(Modifier.width(20.dp))
                        Column(Modifier.weight(1f)) {
                            MediaTitles(title, artist, textCol, textSub, big = shape == WidgetShape.LARGE)
                            Spacer(Modifier.height(14.dp))
                            if (durationMs > 0) { MediaProgress(positionMs, durationMs, isDark, textSub); Spacer(Modifier.height(14.dp)) }
                            // Кнопки как в полноэкранном плеере (112 dp), но не шире доступного места:
                            // три кнопки + промежутки ≈ 3.24 × размер «Паузы»
                            val ctrl = min(112.dp, min((w - cover - 20.dp) / 3.24f, h - 150.dp)).coerceAtLeast(52.dp)
                            MediaControls(playing, isDark, ctrl, onPlayPause, onNext, onPrev, onWakeBt)
                        }
                    }
                } else {
                    val tall = shape == WidgetShape.TALL
                    // Обложка занимает всё свободное место над названием и кнопками (квадрат по меньшей стороне)
                    BoxWithConstraints(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        MediaCover(artwork, artAlpha, isDark, min(maxWidth, maxHeight), onExpand)
                    }
                    Spacer(Modifier.height(10.dp))
                    MediaTitles(title, artist, textCol, textSub, big = false)
                    if (durationMs > 0 && shape == WidgetShape.TALL) {
                        Spacer(Modifier.height(10.dp)); MediaProgress(positionMs, durationMs, isDark, textSub)
                    }
                    Spacer(Modifier.height(10.dp))
                    // Высокий: максимально крупные кнопки по ширине колонки (до размера полноэкранного плеера)
                    val ctrl = if (tall) min(112.dp, w / 3.24f) else min(48.dp, w / 3.24f)
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        MediaControls(playing, isDark, ctrl, onPlayPause, onNext, onPrev, onWakeBt)
                    }
                }
            }
        }
    }
}

/** Цвета четырёх краёв обложки — для амбиентной подсветки «по картинке» (как подсветка ТВ). */
private class CoverEdges(val top: Color, val right: Color, val bottom: Color, val left: Color)

private fun edgeColor(sum: IntArray, n: Int): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.RGBToHSV(sum[0] / n, sum[1] / n, sum[2] / n, hsv)
    // Берём цвет честно: НЕ придумываем насыщенность (иначе серые обложки «розовеют»).
    // Чем ближе к серому, тем приглушённее свечение — так и должно быть у амбиентной подсветки.
    if (hsv[1] < 0.18f) hsv[1] = 0f                 // почти серое — оставляем серым, не красим
    else hsv[1] = (hsv[1] * 1.1f).coerceAtMost(1f)  // лёгкий подъём живым цветам
    hsv[2] = hsv[2].coerceIn(0.35f, 0.92f)          // не чёрное и не выбеленное, яркость не форсим
    return Color(android.graphics.Color.HSVToColor(hsv))
}

/** Средний цвет каждого края обложки (по полоске в 2 ряда/колонки на копии 16×16). */
private fun coverEdges(bmp: Bitmap): CoverEdges {
    val n = 16
    val small = Bitmap.createScaledBitmap(bmp, n, n, true)
    val top = IntArray(3); val bot = IntArray(3); val left = IntArray(3); val right = IntArray(3)
    fun add(acc: IntArray, c: Int) { acc[0] += (c shr 16) and 0xFF; acc[1] += (c shr 8) and 0xFF; acc[2] += c and 0xFF }
    for (i in 0 until n) for (d in 0..1) {
        add(top, small.getPixel(i, d)); add(bot, small.getPixel(i, n - 1 - d))
        add(left, small.getPixel(d, i)); add(right, small.getPixel(n - 1 - d, i))
    }
    val m = n * 2
    return CoverEdges(edgeColor(top, m), edgeColor(right, m), edgeColor(bot, m), edgeColor(left, m))
}

@Composable
private fun MediaCover(artwork: Bitmap?, alpha: Float, isDark: Boolean, sz: Dp, onClick: () -> Unit) {
    val lite = LocalLiteMode.current
    val edges = remember(artwork) { artwork?.let { try { coverEdges(it) } catch (_: Exception) { null } } }
    // Амбиентная подсветка: каждая сторона ореола светится цветом ближайшего края обложки,
    // мягко затухая наружу. Статично (без анимации/размытия) — дёшево для слабого GPU.
    val halo = if (edges == null || lite >= 1) Modifier else Modifier.drawBehind {
        val w = size.width; val h = size.height
        val spread = 26.dp.toPx()
        val r0 = 16.dp.toPx()
        val layers = 12
        // Мягкий скруглённый ореол: вертикальный градиент = верх/низ обложки, горизонтальный = лево/право.
        // Два прохода накладываются → в углах цвета смешиваются, края мягко затухают наружу.
        val vBrush = Brush.verticalGradient(listOf(edges.top, edges.bottom), startY = 0f, endY = h)
        val hBrush = Brush.horizontalGradient(listOf(edges.left, edges.right), startX = 0f, endX = w)
        val base = if (isDark) 0.050f else 0.038f
        for (k in layers downTo 1) {
            val d = spread * k / layers
            val a = base * (1f - (k - 1f) / layers)
            val tl = Offset(-d, -d); val sz2 = Size(w + 2 * d, h + 2 * d)
            val cr = androidx.compose.ui.geometry.CornerRadius(r0 + d)
            drawRoundRect(vBrush, topLeft = tl, size = sz2, cornerRadius = cr, alpha = a)
            drawRoundRect(hBrush, topLeft = tl, size = sz2, cornerRadius = cr, alpha = a * 0.9f)
        }
    }
    Box(Modifier.size(sz).then(halo)) {
        Box(Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp))
            .background(if (isDark) Color(0xFF1C1F3C) else Color(0xFFE9E9F1)).clickable(onClick = onClick),
            contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.MusicNote, null, tint = if (isDark) Gray40 else LightDivider, modifier = Modifier.size(sz * 0.3f))
            if (artwork != null) {
                Image(bitmap = artwork.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop,
                    colorFilter = artworkFilter(isDark), modifier = Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha })
            }
        }
    }
}

@Composable
private fun MediaTitles(title: String, artist: String, textCol: Color, textSub: Color, big: Boolean) {
    if (LocalLiteMode.current >= 2) {
        Text(title, fontSize = if (big) 24.sp else 17.sp, fontWeight = FontWeight.SemiBold, color = textCol,
            maxLines = if (big) 2 else 1, overflow = TextOverflow.Ellipsis, lineHeight = if (big) 28.sp else 20.sp)
        Text(artist, fontSize = if (big) 16.sp else 13.sp, color = textSub, maxLines = 1, overflow = TextOverflow.Ellipsis)
        return
    }
    Crossfade(targetState = title, animationSpec = tween(150), label = "title") { t ->
        Text(t, fontSize = if (big) 24.sp else 17.sp, fontWeight = FontWeight.SemiBold, color = textCol,
            maxLines = if (big) 2 else 1, overflow = TextOverflow.Ellipsis, lineHeight = if (big) 28.sp else 20.sp)
    }
    Crossfade(targetState = artist, animationSpec = tween(150), label = "artist") { a ->
        Text(a, fontSize = if (big) 16.sp else 13.sp, color = textSub, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Прогресс + время: полоска читает позицию в draw-фазе, время — в отдельной маленькой composable. */
@Composable
private fun MediaProgress(positionMs: () -> Long, durationMs: Long, isDark: Boolean, textSub: Color) {
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp))
            .background(if (isDark) Color(0x33FFFFFF) else Color(0x22000000))
            .drawBehind {
                val f = (positionMs().toFloat() / durationMs).coerceIn(0f, 1f)
                drawRect(Accent, size = Size(size.width * f, size.height))
            })
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth()) {
            MediaTimeText(positionMs, textSub)
            Spacer(Modifier.weight(1f))
            Text(fmtTime(durationMs), fontSize = 11.sp, color = textSub)
        }
    }
}

@Composable
private fun MediaTimeText(positionMs: () -> Long, color: Color) {
    Text(fmtTime(positionMs()), fontSize = 11.sp, color = color)
}

private fun fmtTime(ms: Long): String { val s = ms / 1000; return "%d:%02d".format(s / 60, s % 60) }

@Composable
private fun MediaControls(playing: Boolean, isDark: Boolean, sz: Dp,
                          onPlayPause: () -> Unit, onNext: () -> Unit, onPrev: () -> Unit, onWakeBt: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(sz * 0.3f)) {
        MediaControlBtn(Icons.Rounded.SkipPrevious, isDark, sz * 0.82f, onPrev)
        PlayPauseBtn(playing, isDark, sz, onPlayPause, onLongClick = onWakeBt)
        MediaControlBtn(Icons.Rounded.SkipNext, isDark, sz * 0.82f, onNext)
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun PlayPauseBtn(playing: Boolean, isDark: Boolean, sz: Dp, onClick: () -> Unit, onLongClick: (() -> Unit)? = null) {
    Box(Modifier.size(sz).clip(CircleShape).background(Accent)
        .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        contentAlignment = Alignment.Center) {
        Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null,
            tint = White, modifier = Modifier.size(sz * 0.52f))
    }
}

@Composable
private fun MediaControlBtn(icon: ImageVector, isDark: Boolean, sz: Dp, onClick: () -> Unit) {
    Box(Modifier.size(sz).clip(CircleShape)
        .background(if (isDark) Color(0x1FFFFFFF) else Color(0x14000000)).clickable { onClick() },
        contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = if (isDark) White else LightText, modifier = Modifier.size(sz * 0.5f))
    }
}

// ── Clock widget ────────────────────────────────────────────────────────
private fun greetingStr(): String {
    return when (java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)) {
        in 5..11 -> "Доброе утро"
        in 12..17 -> "Добрый день"
        in 18..22 -> "Добрый вечер"
        else -> "Доброй ночи"
    }
}

@Composable
private fun ClockWidget(isDark: Boolean, shape: WidgetShape, modifier: Modifier) {
    val textCol = if (isDark) White else LightText
    val textSub = if (isDark) Gray60 else LightTextSub
    var timeStr by remember { mutableStateOf(clockStr()) }
    var dateStr by remember { mutableStateOf(longDateStr()) }
    var greet by remember { mutableStateOf(greetingStr()) }
    LaunchedEffect(Unit) { while (true) { timeStr = clockStr(); dateStr = longDateStr(); greet = greetingStr(); delay(10_000) } }

    WidgetPanel(modifier, isDark) { w, h ->
        val isWide = shape == WidgetShape.WIDE || shape == WidgetShape.LARGE
        val (weekday, date) = dateStr
        if (isWide) {
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                val tSz = (h.value * 0.55f).coerceAtMost(w.value * 0.16f)
                Text(timeStr, fontSize = tSz.sp, fontWeight = FontWeight.Thin,
                    color = textCol, letterSpacing = (-3).sp, lineHeight = tSz.sp)
                Spacer(Modifier.width(22.dp))
                Box(Modifier.width(2.dp).height(h * 0.4f).clip(RoundedCornerShape(1.dp)).background(Accent))
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(greet, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Accent)
                    Spacer(Modifier.height(2.dp))
                    Text(weekday, fontSize = 20.sp, fontWeight = FontWeight.Medium, color = textCol)
                    Text(date, fontSize = 16.sp, color = textSub)
                }
            }
        } else {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
                val tSz = (w.value * 0.3f).coerceAtMost(h.value * 0.36f)
                Text(greet, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Accent)
                Spacer(Modifier.height(4.dp))
                Text(timeStr, fontSize = tSz.sp, fontWeight = FontWeight.Thin,
                    color = textCol, letterSpacing = (-2).sp, lineHeight = tSz.sp)
                Spacer(Modifier.height(8.dp))
                Box(Modifier.width(28.dp).height(2.dp).clip(RoundedCornerShape(1.dp)).background(Accent))
                Spacer(Modifier.height(8.dp))
                Text(weekday, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = textCol)
                Text(date, fontSize = 13.sp, color = textSub)
            }
        }
    }
}

// ── App shortcut widget ─────────────────────────────────────────────────
@Composable
private fun AppShortcutWidget(
    packageName: String?, isDark: Boolean, allApps: List<AppInfo>,
    onAppClick: (String) -> Unit, shape: WidgetShape, modifier: Modifier
) {
    val textCol = if (isDark) White else LightText
    val textSub = if (isDark) Gray60 else LightTextSub
    val context = LocalContext.current
    val appInfo = remember(packageName, allApps) { allApps.find { it.packageName == packageName } }
    val icon: Drawable? = remember(packageName) {
        try { packageName?.let { context.packageManager.getApplicationIcon(it) } } catch (_: Exception) { null }
    }

    WidgetPanel(modifier.clickable { packageName?.let { onAppClick(it) } }, isDark) { w, h ->
        val iconSz = min(w, h) * 0.45f
        val isWide = shape == WidgetShape.WIDE || shape == WidgetShape.LARGE
        if (isWide) {
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                AppIcon(icon, isDark, iconSz)
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(appInfo?.name ?: packageName?.substringAfterLast('.') ?: "Приложение",
                        fontSize = 16.sp, fontWeight = FontWeight.Medium, color = textCol,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(2.dp))
                    Text("Нажмите для запуска", fontSize = 11.sp, color = textSub)
                }
            }
        } else {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally) {
                AppIcon(icon, isDark, iconSz)
                Spacer(Modifier.height(8.dp))
                Text(appInfo?.name ?: packageName?.substringAfterLast('.') ?: "Приложение",
                    fontSize = 12.sp, fontWeight = FontWeight.Medium, color = textCol,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun AppIcon(icon: Drawable?, isDark: Boolean, sz: Dp) {
    if (icon != null) {
        Image(painter = rememberDrawablePainter(drawable = icon), contentDescription = null,
            modifier = Modifier.size(sz).clip(RoundedCornerShape(sz * 0.22f)))
    } else {
        Box(Modifier.size(sz).clip(RoundedCornerShape(sz * 0.22f))
            .background(if (isDark) Color(0xFF1A1A35) else Color(0xFFE5E5EA)),
            contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Apps, null, tint = if (isDark) Gray40 else LightTextSub,
                modifier = Modifier.size(sz * 0.45f))
        }
    }
}

// ── Navigation widget ───────────────────────────────────────────────────
@Composable
private fun NavWidget(gpsBearing: () -> Float, isDark: Boolean, shape: WidgetShape, modifier: Modifier) {
    val textCol = if (isDark) White else LightText
    val textSub = if (isDark) Gray60 else LightTextSub
    val context = LocalContext.current
    val bearing = gpsBearing()
    val dir = remember(bearing) { bearingToDirection(bearing) }
    val trackCol = if (isDark) Color(0xFF23264A) else Color(0xFFDDDDE8)
    val open2gis = { launchPkg(context, "ru.dublgis.dgismobile") }

    WidgetPanel(modifier, isDark) { w, h ->
        val isWide = shape == WidgetShape.WIDE || shape == WidgetShape.LARGE
        Column(Modifier.fillMaxSize()) {
            WidgetHeader(Icons.Rounded.Navigation, "Навигация", isDark)
            if (isWide) {
                Row(Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    CompassCanvas(bearing, min(h * 0.72f, w * 0.4f), trackCol, textSub)
                    Spacer(Modifier.width(18.dp))
                    Column {
                        Text(dir, fontSize = 40.sp, fontWeight = FontWeight.Light, color = textCol, lineHeight = 42.sp)
                        Text("курс ${bearing.roundToInt()}°", fontSize = 14.sp, color = textSub)
                        Spacer(Modifier.height(12.dp))
                        NavBtn(Icons.Rounded.Navigation, "Открыть 2ГИС", isDark, open2gis)
                    }
                }
            } else {
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    CompassCanvas(bearing, min(w * 0.8f, h * 0.55f), trackCol, textSub)
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(dir, fontSize = 22.sp, fontWeight = FontWeight.Medium, color = textCol)
                        Text("${bearing.roundToInt()}°", fontSize = 12.sp, color = textSub)
                    }
                }
                NavBtn(Icons.Rounded.Navigation, "2ГИС", isDark, open2gis, Modifier.fillMaxWidth())
            }
        }
    }
}

/** Кольцо с делениями и буквами сторон света; поворачивается только стрелка (graphicsLayer, без перерисовки кольца). */
@Composable
private fun CompassCanvas(bearing: Float, sz: Dp, trackCol: Color, labelCol: Color) {
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    Box(Modifier.size(sz), contentAlignment = Alignment.Center) {
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2
            val c = Offset(size.width / 2, size.height / 2)
            drawCircle(trackCol, radius = r - 1.dp.toPx(), center = c, style = Stroke(1.5.dp.toPx()))
            for (i in 0 until 36) {
                val a = Math.toRadians(i * 10.0 - 90)
                val major = i % 9 == 0
                val len = (if (major) 9.dp else 5.dp).toPx()
                val r1 = r - 4.dp.toPx(); val r0 = r1 - len
                drawLine(if (major) labelCol else trackCol,
                    Offset(c.x + (r0 * kotlin.math.cos(a)).toFloat(), c.y + (r0 * kotlin.math.sin(a)).toFloat()),
                    Offset(c.x + (r1 * kotlin.math.cos(a)).toFloat(), c.y + (r1 * kotlin.math.sin(a)).toFloat()),
                    strokeWidth = (if (major) 2.dp else 1.dp).toPx())
            }
            if (size.minDimension > 110.dp.toPx()) {
                listOf("С" to -90.0, "В" to 0.0, "Ю" to 90.0, "З" to 180.0).forEach { (l, deg) ->
                    val rr = r - 24.dp.toPx(); val a = Math.toRadians(deg)
                    val t = measurer.measure(l, androidx.compose.ui.text.TextStyle(fontSize = 11.sp,
                        color = if (l == "С") Color(0xFFFF453A) else labelCol, fontWeight = FontWeight.SemiBold))
                    drawText(t, topLeft = Offset(c.x + (rr * kotlin.math.cos(a)).toFloat() - t.size.width / 2,
                        c.y + (rr * kotlin.math.sin(a)).toFloat() - t.size.height / 2))
                }
            }
        }
        // Стрелка курса: показывает, куда едем относительно севера
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize().graphicsLayer { rotationZ = bearing }) {
            val r = size.minDimension / 2
            val cx = size.width / 2; val cy = size.height / 2
            val path = androidx.compose.ui.graphics.Path().apply {
                moveTo(cx, cy - r + 2.dp.toPx())
                lineTo(cx - 6.dp.toPx(), cy - r + 15.dp.toPx())
                lineTo(cx + 6.dp.toPx(), cy - r + 15.dp.toPx()); close()
            }
            drawPath(path, Accent)
        }
    }
}

@Composable
private fun NavBtn(icon: ImageVector, label: String, isDark: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.clip(RoundedCornerShape(12.dp))
        .background(if (isDark) Color(0xFF1A1D3A) else Color(0xFFE8E8F0))
        .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        Icon(icon, null, tint = Accent, modifier = Modifier.size(17.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, fontSize = 13.sp, color = if (isDark) Gray80 else LightText, maxLines = 1)
    }
}

// ── System widget ───────────────────────────────────────────────────────
@Composable
private fun SystemWidget(
    batteryLevel: Int, batteryTemp: Float, ramUsedMb: Int, ramTotalMb: Int, cpuTemp: Float,
    isDark: Boolean, shape: WidgetShape, modifier: Modifier
) {
    val textCol = if (isDark) White else LightText
    val trackCol = if (isDark) Color(0xFF1E2142) else Color(0xFFDDDDE8)
    val ramFrac = if (ramTotalMb > 0) ramUsedMb.toFloat() / ramTotalMb else 0f
    val ramColor = when { ramFrac > 0.85f -> Color(0xFFFF453A); ramFrac > 0.7f -> Color(0xFFFF9F0A); else -> Accent }
    WidgetPanel(modifier, isDark) { w, h ->
        Column(Modifier.fillMaxSize()) {
            WidgetHeader(Icons.Rounded.Memory, "Система", isDark)
            val isWide = shape == WidgetShape.WIDE || shape == WidgetShape.LARGE
            if (isWide) {
                Row(Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    val gSz = (h - 30.dp) * 0.85f
                    RamGauge(ramFrac, ramColor, trackCol, textCol, gSz)
                    Spacer(Modifier.width(18.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SysRow(Icons.Rounded.Memory, "Память", String.format("%.1f / %.1f ГБ", ramUsedMb / 1024f, ramTotalMb / 1024f), isDark)
                        if (cpuTemp > 0) SysRow(Icons.Rounded.DeviceThermostat, "Процессор", "${cpuTemp.roundToInt()}°C", isDark)
                        SysRow(Icons.Rounded.Thermostat, "Корпус", "${batteryTemp.roundToInt()}°C", isDark)
                    }
                }
            } else {
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    RamGauge(ramFrac, ramColor, trackCol, textCol, min(w * 0.7f, (h - 30.dp) * 0.62f))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    if (cpuTemp > 0) MiniStat("${cpuTemp.roundToInt()}°", "CPU", isDark)
                    MiniStat(String.format("%.1f", ramUsedMb / 1024f), "ГБ", isDark)
                }
            }
        }
    }
}

@Composable
private fun RamGauge(frac: Float, color: Color, trackCol: Color, textCol: Color, sz: Dp) {
    Box(Modifier.size(sz), contentAlignment = Alignment.Center) {
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            val stroke = 6.dp.toPx(); val inset = stroke / 2f
            val o = Offset(inset, inset); val sz2 = Size(size.width - stroke, size.height - stroke)
            drawArc(trackCol, 135f, 270f, false, o, sz2, style = Stroke(stroke, cap = StrokeCap.Round))
            if (frac > 0f) drawArc(color, 135f, 270f * frac.coerceIn(0f, 1f), false, o, sz2, style = Stroke(stroke, cap = StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${(frac * 100).roundToInt()}%", fontSize = (sz.value * 0.22f).sp, fontWeight = FontWeight.Light,
                color = textCol, lineHeight = (sz.value * 0.22f).sp)
            Text("RAM", fontSize = 11.sp, color = Gray60, letterSpacing = 1.sp)
        }
    }
}

@Composable
private fun MiniStat(value: String, label: String, isDark: Boolean, valueColor: Color? = null) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 18.sp, fontWeight = FontWeight.Light, color = valueColor ?: if (isDark) White else LightText)
        Text(label, fontSize = 11.sp, color = if (isDark) Gray60 else LightTextSub)
    }
}

@Composable
private fun SysRow(icon: ImageVector, label: String, value: String, isDark: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = if (isDark) Gray40 else LightTextSub, modifier = Modifier.size(13.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, fontSize = 11.sp, color = if (isDark) Gray60 else LightTextSub)
        Spacer(Modifier.width(8.dp))
        Text(value, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = if (isDark) Gray80 else LightText)
    }
}

// ── OBD widget ──────────────────────────────────────────────────────────
@Composable
private fun ObdWidget(
    obdState: Obd2State, obdDataProvider: () -> Obd2Data, isDark: Boolean, shape: WidgetShape, modifier: Modifier
) {
    val d = obdDataProvider()
    val textCol = if (isDark) White else LightText
    val textSub = if (isDark) Gray60 else LightTextSub
    val trackCol = if (isDark) Color(0xFF1E2142) else Color(0xFFDDDDE8)
    val red = Color(0xFFFF453A); val orange = Color(0xFFFF9F0A)

    WidgetPanel(modifier, isDark) { w, h ->
        Column(Modifier.fillMaxSize()) {
            WidgetHeader(Icons.Rounded.DirectionsCar, "Двигатель", isDark, trailing = {
                when {
                    obdState != Obd2State.CONNECTED -> {}
                    d.milOn -> Chip("CHECK ENGINE", red)
                    d.runTimeSecs > 0 -> Chip(String.format("%d:%02d", d.runTimeSecs / 60, d.runTimeSecs % 60), textSub)
                }
            })
            if (obdState != Obd2State.CONNECTED) {
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    Text(when (obdState) {
                        Obd2State.CONNECTING -> "Подключение к OBD…"
                        Obd2State.ERROR -> "Нет связи с адаптером"
                        else -> "OBD не подключен"
                    }, fontSize = 14.sp, color = if (obdState == Obd2State.ERROR) red else textSub, textAlign = TextAlign.Center)
                }
                return@Column
            }
            val frac = d.rpm.coerceIn(0, 7000) / 7000f
            val rpmCol = when { d.rpm > 5500 -> red; d.rpm > 4000 -> orange; else -> Accent }
            val tiles = buildList {
                add(Triple(String.format("%.1f", d.voltage), "В, сеть", if (d.voltage in 0.1f..12.2f || d.voltage > 14.8f) red else Accent))
                add(Triple("${d.coolantTemp}°", "Охлажд.", if (d.coolantTemp > 105) red else textCol))
                add(Triple("${d.engineLoad}%", "Нагрузка", textCol))
                add(Triple("${d.throttle}%", "Дроссель", textCol))
                if (d.fuelLevel >= 0) add(Triple("${d.fuelLevel}%", "Топливо", if (d.fuelLevel < 15) orange else textCol))
                if (d.intakeTemp > -40) add(Triple("${d.intakeTemp}°", "Впуск", textCol))
            }
            val isWide = shape == WidgetShape.WIDE || shape == WidgetShape.LARGE
            if (isWide) {
                Row(Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    val gSz = min((h - 30.dp) * 0.9f, w * 0.45f)
                    RpmGauge(d.rpm, frac, rpmCol, trackCol, textCol, textSub, gSz)
                    Spacer(Modifier.width(20.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        tiles.chunked(2).forEach { row ->
                            Row { row.forEach { (v, l, c) -> ObdTile(v, l, c, textSub, Modifier.weight(1f)) }
                                  if (row.size == 1) Spacer(Modifier.weight(1f)) }
                        }
                        if (d.dtcCodes.isNotEmpty()) Text(d.dtcCodes.joinToString("  "), fontSize = 12.sp,
                            fontWeight = FontWeight.Medium, color = red, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            } else {
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    RpmGauge(d.rpm, frac, rpmCol, trackCol, textCol, textSub, min(w * 0.8f, (h - 30.dp) * 0.6f))
                }
                Row(Modifier.fillMaxWidth()) {
                    tiles.take(2).forEach { (v, l, c) -> ObdTile(v, l, c, textSub, Modifier.weight(1f), small = true) }
                }
            }
        }
    }
}

@Composable
private fun RpmGauge(rpm: Int, frac: Float, color: Color, trackCol: Color, textCol: Color, textSub: Color, sz: Dp) {
    Box(Modifier.size(sz), contentAlignment = Alignment.Center) {
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            val stroke = 6.dp.toPx(); val inset = stroke / 2f + 2.dp.toPx()
            val o = Offset(inset, inset); val s2 = Size(size.width - inset * 2, size.height - inset * 2)
            drawArc(trackCol, 135f, 270f, false, o, s2, style = Stroke(stroke, cap = StrokeCap.Round))
            // красная зона 5500+
            drawArc(Color(0x55FF453A), 135f + 270f * (5500f / 7000f), 270f * (1500f / 7000f), false, o, s2, style = Stroke(stroke))
            if (frac > 0f) drawArc(color, 135f, 270f * frac, false, o, s2, style = Stroke(stroke, cap = StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$rpm", fontSize = (sz.value * 0.24f).sp, fontWeight = FontWeight.Light, color = textCol,
                letterSpacing = (-1).sp, lineHeight = (sz.value * 0.24f).sp)
            Text("об/мин", fontSize = 12.sp, color = textSub)
        }
    }
}

@Composable
private fun ObdTile(value: String, label: String, valueColor: Color, labelColor: Color, modifier: Modifier, small: Boolean = false) {
    Column(modifier) {
        Text(value, fontSize = if (small) 18.sp else 24.sp, fontWeight = FontWeight.Light, color = valueColor,
            lineHeight = if (small) 20.sp else 26.sp)
        Text(label, fontSize = if (small) 11.sp else 12.sp, color = labelColor)
    }
}

@Composable
private fun ObdRow(value: String, label: String, isDark: Boolean, valueColor: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(value, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = valueColor)
        Spacer(Modifier.width(6.dp))
        Text(label, fontSize = 11.sp, color = if (isDark) Gray60 else LightTextSub)
    }
}

@Composable
private fun ObdVal(value: String, label: String, isDark: Boolean, valueColor: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = valueColor)
        Text(label, fontSize = 8.sp, color = if (isDark) Gray60 else LightTextSub)
    }
}

// ── Thermometer widget ──────────────────────────────────────────────────
@Composable
private fun StarlineWidget(
    state: com.vladislav.carlauncher.data.StarlineState?, isDark: Boolean, shape: WidgetShape, modifier: Modifier
) {
    val textCol = if (isDark) White else LightText
    val textSub = if (isDark) Gray60 else LightTextSub
    WidgetPanel(modifier, isDark) { w, h ->
        Column(Modifier.fillMaxSize()) {
            WidgetHeader(Icons.Rounded.Weekend, "Салон", isDark, trailing = {
                if (state?.ok == true) Chip("StarLine", Accent)
            })
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.CenterStart) {
                when {
                    state == null -> Text("Настройте StarLine\nв настройках", fontSize = 13.sp, color = textSub, textAlign = TextAlign.Center)
                    !state.ok -> Text(state.error ?: "Нет данных", fontSize = 13.sp, color = textSub, textAlign = TextAlign.Center)
                    else -> {
                        val t = state.cabinTempC
                        val col = when {
                            t == null -> textCol
                            t >= 30 -> Color(0xFFFF9F0A)
                            t <= 5 -> Color(0xFF64D2FF)
                            else -> textCol
                        }
                        val isWide = shape == WidgetShape.WIDE || shape == WidgetShape.LARGE
                        val tSz = (if (isWide) h.value * 0.5f else minOf(w.value, h.value) * 0.46f).coerceIn(30f, 72f)
                        Text(t?.let { "$it°" } ?: "—", fontSize = tSz.sp, fontWeight = FontWeight.Light,
                            color = col, letterSpacing = (-2).sp, lineHeight = tSz.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun CarStatusWidget(
    state: com.vladislav.carlauncher.data.StarlineState?, isDark: Boolean, shape: WidgetShape, modifier: Modifier
) {
    val textSub = if (isDark) Gray60 else LightTextSub
    val open = state?.ok == true && state.doorsOpen
    val p by animateFloatAsState(if (open) 1f else 0f, tween(600), label = "doors")
    WidgetPanel(modifier, isDark) { _, _ ->
        Column(Modifier.fillMaxSize()) {
            WidgetHeader(Icons.Rounded.DirectionsCar, "Машина", isDark, trailing = {
                when {
                    state?.ok != true -> {}
                    state.doorsOpen -> Chip("Открыто", Color(0xFFFF9F0A))
                    else -> Chip("Закрыто", Accent)
                }
            })
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                if (state?.ok != true) {
                    Text(state?.error ?: "Настройте StarLine", fontSize = 13.sp, color = textSub, textAlign = TextAlign.Center)
                } else {
                    Canvas(Modifier.fillMaxSize()) { drawCar(p, isDark) }
                }
            }
        }
    }
}

/** Вид сверху: корпус + 4 двери (качаются при открытии) + багажник. Сандеро 1 — концевик один на все. */
private fun DrawScope.drawCar(p: Float, isDark: Boolean) {
    val bodyCol = if (isDark) Color(0xFF2B2F52) else Color(0xFFC6CADA)
    val glass = if (isDark) Color(0xFF1B2040) else Color(0xFFDCE0ED)
    val stroke = if (isDark) Color(0xFF3A3E6B) else Color(0xFFAEB4CC)
    val openCol = Color(0xFFFF9F0A)
    // Оставляем поля: двери уезжают вбок, багажник — вниз
    val carH = minOf(size.height * 0.78f, size.width * 1.35f)
    val carW = carH * 0.46f
    val cx = size.width / 2; val cy = size.height / 2 - carH * 0.04f
    val left = cx - carW / 2; val right = cx + carW / 2; val top = cy - carH / 2; val bottom = cy + carH / 2
    val r = carW * 0.26f
    // корпус + стёкла
    drawRoundRect(bodyCol, Offset(left, top), Size(carW, carH), CornerRadius(r))
    drawRoundRect(glass, Offset(left + carW * 0.15f, top + carH * 0.10f), Size(carW * 0.70f, carH * 0.14f), CornerRadius(r * 0.5f)) // лобовое
    drawRoundRect(glass, Offset(left + carW * 0.15f, top + carH * 0.33f), Size(carW * 0.70f, carH * 0.34f), CornerRadius(r * 0.4f)) // крыша
    drawRoundRect(bodyCol, Offset(left + carW * 0.10f, top + carH * 0.38f), Size(carW * 0.80f, carH * 0.24f), CornerRadius(r * 0.3f)) // сиденья/центр
    drawRoundRect(stroke, Offset(left, top), Size(carW, carH), CornerRadius(r), style = Stroke(1.5f * density))
    // багажник сзади (при открытии съезжает назад и подсвечивается)
    val tW = carW * 0.68f; val tH = carH * 0.11f
    val tOff = p * carH * 0.14f
    drawRoundRect(androidx.compose.ui.graphics.lerp(bodyCol, openCol, p),
        Offset(cx - tW / 2, bottom - tH + tOff), Size(tW, tH), CornerRadius(r * 0.4f))
    drawRoundRect(stroke, Offset(cx - tW / 2, bottom - tH + tOff), Size(tW, tH), CornerRadius(r * 0.4f), style = Stroke(1f * density))
    // двери: 2 слева, 2 справа — качаются наружу
    val dThk = carW * 0.14f; val dLen = carH * 0.19f; val ang = p * 74f
    val doorCol = androidx.compose.ui.graphics.lerp(bodyCol, openCol, p)
    fun door(hx: Float, hy: Float, toLeft: Boolean) {
        rotate(if (toLeft) -ang else ang, Offset(hx, hy)) {
            val rx = if (toLeft) hx - dThk else hx
            drawRoundRect(doorCol, Offset(rx, hy), Size(dThk, dLen), CornerRadius(dThk * 0.35f))
            drawRoundRect(stroke, Offset(rx, hy), Size(dThk, dLen), CornerRadius(dThk * 0.35f), style = Stroke(1f * density))
        }
    }
    val yFront = top + carH * 0.33f; val yRear = top + carH * 0.53f
    door(left, yFront, true); door(left, yRear, true)
    door(right, yFront, false); door(right, yRear, false)
}

@Composable
private fun ThermometerWidget(
    thermometers: List<BleThermometer>, isDark: Boolean, shape: WidgetShape, modifier: Modifier
) {
    val textSub = if (isDark) Gray60 else LightTextSub
    val divCol = if (isDark) Color(0xFF23264A) else Color(0xFFE2E2EA)
    WidgetPanel(modifier, isDark) { w, h ->
        Column(Modifier.fillMaxSize()) {
            WidgetHeader(Icons.Rounded.Thermostat, "Климат", isDark)
            if (thermometers.isEmpty()) {
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    Text("Нет датчиков.\nДобавьте в настройках.", fontSize = 13.sp, color = textSub, textAlign = TextAlign.Center)
                }
            } else {
                val isWide = shape == WidgetShape.WIDE || shape == WidgetShape.LARGE
                if (isWide) {
                    Row(Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        thermometers.forEachIndexed { i, t ->
                            if (i > 0) Box(Modifier.width(1.dp).fillMaxHeight(0.6f).background(divCol))
                            ThermoBlock(t, isDark, Modifier.weight(1f).padding(horizontal = 10.dp), big = true)
                        }
                    }
                } else {
                    Column(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.SpaceEvenly) {
                        thermometers.forEachIndexed { i, t ->
                            if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(divCol))
                            ThermoBlock(t, isDark, Modifier.fillMaxWidth(), big = shape == WidgetShape.TALL)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ThermoBlock(t: BleThermometer, isDark: Boolean, modifier: Modifier, big: Boolean) {
    val textCol = if (isDark) White else LightText
    val textSub = if (isDark) Gray60 else LightTextSub
    val tempColor = when {
        t.temperature.isNaN() || !t.connected -> textSub
        t.temperature >= 30 -> Color(0xFFFF9F0A)
        t.temperature <= 0 -> Color(0xFF64D2FF)
        else -> textCol
    }
    Column(modifier.padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(t.zone, fontSize = 13.sp, color = textSub, modifier = Modifier.weight(1f))
            if (!t.connected) Chip("нет связи", Color(0xFFFF453A))
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Text(if (t.temperature.isNaN()) "—" else String.format("%.1f°", t.temperature),
                fontSize = if (big) 38.sp else 28.sp, fontWeight = FontWeight.Light, color = tempColor,
                letterSpacing = (-1).sp, lineHeight = if (big) 40.sp else 30.sp)
            Spacer(Modifier.weight(1f))
            Column(horizontalAlignment = Alignment.End) {
                if (t.humidity >= 0) Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.WaterDrop, null, tint = Color(0xFF64D2FF), modifier = Modifier.size(12.dp))
                    Spacer(Modifier.width(3.dp))
                    Text("${t.humidity}%", fontSize = 12.sp, color = textSub)
                }
                if (t.battery in 0..20) Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.BatteryAlert, null, tint = Color(0xFFFF453A), modifier = Modifier.size(12.dp))
                    Text("${t.battery}%", fontSize = 11.sp, color = Color(0xFFFF453A))
                }
            }
        }
    }
}

// ── Reusable arc gauge ──────────────────────────────────────────────────
@Composable
private fun ArcGauge(fraction: Float, color: Color, trackCol: Color, gaugeSz: Dp,
                     center: @Composable () -> Unit) {
    Box(Modifier.size(gaugeSz), contentAlignment = Alignment.Center) {
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            val s = this.size; val stroke = 7.dp.toPx(); val inset = stroke / 2f
            val arcOffset = Offset(inset, inset)
            val arcSize = Size(s.width - stroke, s.height - stroke)
            drawArc(trackCol, 135f, 270f, false, arcOffset, arcSize,
                style = Stroke(stroke, cap = StrokeCap.Round))
            if (fraction > 0f) drawArc(color, 135f, 270f * fraction, false,
                arcOffset, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
        }
        center()
    }
}

// ── Empty slot ──────────────────────────────────────────────────────────
@Composable
private fun EmptySlot(isDark: Boolean, slotSize: Dp, slotWidth: Dp, onClick: () -> Unit) {
    val dotColor = if (isDark) Color(0xFF2A2A50) else Color(0xFFCCCCDD)
    Column(Modifier.width(slotWidth).clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(slotSize), contentAlignment = Alignment.Center) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(dotColor))
        }
    }
}

// ── Speed gauge ─────────────────────────────────────────────────────────
@Composable
private fun SpeedGauge(speedKmh: Int, isDark: Boolean, gaugeSize: Dp) {
    val trackColor = if (isDark) Color(0xFF1E2142) else Color(0xFFE0E0EA)
    val textCol = if (isDark) White else LightText
    val textSub = if (isDark) Gray60 else LightTextSub
    val hasData = speedKmh >= 0
    val fraction = if (hasData) (speedKmh.coerceIn(0, 200) / 200f) else 0f
    val arcBrush = remember {
        Brush.sweepGradient(colorStops = arrayOf(
            0f to Color(0xFF3D8BFF), 0.45f to Color(0xFF00D4AA), 0.75f to Color(0xFFFFB020), 1f to Color(0xFFFF4D4D)))
    }
    val numSz = (gaugeSize.value * 0.3f).sp
    Box(Modifier.size(gaugeSize), contentAlignment = Alignment.Center) {
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            val stroke = 6.dp.toPx(); val inset = stroke / 2f + 2.dp.toPx()
            val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
            val arcOffset = Offset(inset, inset)
            drawArc(trackColor, 135f, 270f, false, arcOffset, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
            if (fraction > 0f)
                drawArc(arcBrush, 135f, 270f * fraction, false, arcOffset, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (hasData) "$speedKmh" else "--", fontSize = numSz, fontWeight = FontWeight.Light,
                color = textCol, letterSpacing = (-2).sp, lineHeight = numSz)
            Text("км/ч", fontSize = 13.sp, color = textSub, letterSpacing = 1.sp)
        }
    }
}

// ── Helpers ─────────────────────────────────────────────────────────────
private fun currentDateStr(): String {
    val cal = Calendar.getInstance()
    val days = arrayOf("Вс", "Пн", "Вт", "Ср", "Чт", "Пт", "Сб")
    val months = arrayOf("янв", "фев", "мар", "апр", "май", "июн", "июл", "авг", "сен", "окт", "ноя", "дек")
    return "${days[cal.get(Calendar.DAY_OF_WEEK) - 1]}, ${cal.get(Calendar.DAY_OF_MONTH)} ${months[cal.get(Calendar.MONTH)]}"
}

private fun longDateStr(): Pair<String, String> {
    val cal = Calendar.getInstance()
    val days = arrayOf("воскресенье", "понедельник", "вторник", "среда", "четверг", "пятница", "суббота")
    val months = arrayOf("января", "февраля", "марта", "апреля", "мая", "июня", "июля", "августа",
        "сентября", "октября", "ноября", "декабря")
    val wd = days[cal.get(Calendar.DAY_OF_WEEK) - 1].replaceFirstChar { it.uppercase() }
    return wd to "${cal.get(Calendar.DAY_OF_MONTH)} ${months[cal.get(Calendar.MONTH)]}"
}

private fun clockStr(): String {
    val c = Calendar.getInstance()
    return String.format("%02d:%02d", c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE))
}

private fun bearingToDirection(bearing: Float): String {
    val dirs = arrayOf("С", "СВ", "В", "ЮВ", "Ю", "ЮЗ", "З", "СЗ")
    return dirs[(((bearing + 22.5f) / 45f).toInt() % 8 + 8) % 8]
}

private fun launchPkg(context: Context, pkg: String, fallback: String? = null) {
    val intent = context.packageManager.getLaunchIntentForPackage(pkg)
        ?: fallback?.let { context.packageManager.getLaunchIntentForPackage(it) }
    intent?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try { intent?.let { context.startActivity(it) } } catch (_: Exception) {}
}


/** Читает скорость (OBD/GPS) у себя — раз в секунду перекомпоновывается только этот виджет. */
@Composable
private fun SpeedWidgetLive(
    obdState: Obd2State, obdData: () -> Obd2Data, gpsSpeedKmh: () -> Int,
    isDark: Boolean, shape: WidgetShape, modifier: Modifier
) {
    val obdSpeed = obdData().obdSpeed
    val fromObd = obdState == Obd2State.CONNECTED && obdSpeed >= 0
    val speed = if (fromObd) obdSpeed else gpsSpeedKmh()
    SpeedWidget(speed, fromObd, isDark, shape, modifier)
}
