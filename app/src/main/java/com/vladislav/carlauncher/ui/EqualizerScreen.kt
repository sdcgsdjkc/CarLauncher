package com.vladislav.carlauncher.ui

import android.graphics.Paint as NativePaint
import android.graphics.Typeface
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vladislav.carlauncher.ui.theme.*

@Composable
fun EqualizerScreen(
    isDark: Boolean,
    eqSupported: Boolean?,
    eqEnabled: Boolean,
    bandCount: Int,
    bandLevels: List<Int>,
    levelRange: Pair<Int, Int>,
    centerFreqs: List<Int>,
    presetNames: List<String>,
    selectedPreset: Int,
    bassBoostLevel: Int,
    virtualizerLevel: Int,
    loudnessGain: Int,
    onEqEnabledChange: (Boolean) -> Unit,
    onBandLevelChange: (Int, Int) -> Unit,
    onPresetSelect: (Int) -> Unit,
    onBassBoostChange: (Int) -> Unit,
    onVirtualizerChange: (Int) -> Unit,
    onLoudnessChange: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val bg       = if (isDark) Color(0xFF0A0A18) else LightBg
    val textCol  = if (isDark) White else LightText
    val textSub  = if (isDark) Gray60 else LightTextSub
    val divColor = if (isDark) Divider else LightDivider

    Box(modifier = Modifier.fillMaxSize().background(bg)) {
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 14.dp)) {

            // ── Header ──────────────────────────────────────────────
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(TouchMin)
                        .clip(CircleShape)
                        .background(Accent.copy(alpha = 0.15f))
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Назад", tint = accentText(isDark), modifier = Modifier.size(24.dp))
                }
                Spacer(Modifier.width(14.dp))
                Text(
                    "Эквалайзер", fontSize = 22.sp, fontWeight = FontWeight.SemiBold,
                    color = textCol
                )
                Spacer(Modifier.weight(1f))

                if (eqSupported == true) {
                    // «Сбросить» — все полосы в 0 дБ (аудит 2, #17)
                    val flat = bandLevels.take(bandCount).all { it == 0 }
                    Row(
                        Modifier.heightIn(min = TouchMin)
                            .graphicsLayer { alpha = if (eqEnabled && !flat) 1f else 0.45f }
                            .clip(RoundedCornerShape(RadiusInner))
                            .background(Accent.copy(alpha = if (isDark) 0.15f else 0.12f))
                            .clickable(enabled = eqEnabled && !flat) {
                                for (i in 0 until bandCount.coerceAtMost(bandLevels.size)) onBandLevelChange(i, 0)
                            }
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.RestartAlt, null, tint = accentText(isDark), modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Сбросить", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = accentText(isDark))
                    }
                    Spacer(Modifier.width(20.dp))
                    Text(
                        if (eqEnabled) "Вкл" else "Выкл",
                        fontSize = 15.sp, color = if (eqEnabled) accentText(isDark) else textSub
                    )
                    Spacer(Modifier.width(8.dp))
                    Switch(
                        checked = eqEnabled,
                        onCheckedChange = onEqEnabledChange,
                        colors = carSwitchColors(isDark)
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().height(0.5.dp).background(divColor))
            Spacer(Modifier.height(10.dp))

            when (eqSupported) {
                null -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Accent, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
                    }
                }
                false -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Rounded.Warning, null, tint = textSub, modifier = Modifier.size(40.dp))
                            Spacer(Modifier.height(12.dp))
                            Text("Эквалайзер не поддерживается", color = textCol, fontSize = 15.sp)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "Звуковой чип магнитолы его не поддерживает. Можно выбрать приложение-эквалайзер: Настройки → Звук",
                                color = textSub, fontSize = 12.sp, textAlign = TextAlign.Center,
                                modifier = Modifier.widthIn(max = 400.dp)
                            )
                        }
                    }
                }
                true -> {
                    Row(modifier = Modifier.weight(1f)) {

                        // ── Band sliders ────────────────────────
                            Row(
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val cnt = bandCount.coerceAtMost(bandLevels.size)
                                for (i in 0 until cnt) {
                                    val level = bandLevels[i]
                                    val minLvl = levelRange.first.toFloat()
                                    val maxLvl = levelRange.second.toFloat()
                                    val norm = if (maxLvl > minLvl) (level - minLvl) / (maxLvl - minLvl) else 0.5f
                                    val db = level / 100f

                                    Column(
                                        modifier = Modifier.weight(1f),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(
                                            text = "${if (db > 0) "+" else ""}${String.format(java.util.Locale("ru"), "%.1f", db)} дБ",
                                            fontSize = 13.sp,
                                            color = if (eqEnabled) Accent else textSub,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        VerticalSlider(
                                            value = norm,
                                            onValueChange = { v ->
                                                val newLevel = (minLvl + v * (maxLvl - minLvl)).toInt()
                                                onBandLevelChange(i, newLevel)
                                            },
                                            enabled = eqEnabled,
                                            isDark = isDark,
                                            modifier = Modifier.weight(1f).width(40.dp)
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = freqLabel(if (i < centerFreqs.size) centerFreqs[i] else 0),
                                            fontSize = 12.sp,
                                            color = textSub,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }
                            }

                        // ── Right panel ─────────────────────────
                        Column(
                            modifier = Modifier
                                .width(220.dp)
                                .fillMaxHeight()
                                .padding(start = 14.dp)
                        ) {
                                // ── Presets ─────────────────────────
                                Text("Пресеты", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = textSub)
                                Spacer(Modifier.height(6.dp))

                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    presetNames.forEachIndexed { idx, name ->
                                        PresetChip(
                                            name = eqPresetRu(name),
                                            isDark = isDark,
                                            enabled = eqEnabled,
                                            selected = idx == selectedPreset,
                                            onClick = { onPresetSelect(idx) }
                                        )
                                    }
                                }

                                Spacer(Modifier.height(8.dp))
                                Box(Modifier.fillMaxWidth().height(0.5.dp).background(divColor))
                                Spacer(Modifier.height(8.dp))

                                // ── Effects ─────────────────────────
                                Text("Эффекты", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = textSub)
                                Spacer(Modifier.height(6.dp))

                                EffectSlider(
                                    icon = Icons.Rounded.GraphicEq,
                                    label = "Бас",
                                    value = bassBoostLevel / 1000f,
                                    valueText = "${bassBoostLevel / 10}%",
                                    enabled = eqEnabled,
                                    isDark = isDark,
                                    onValueChange = { onBassBoostChange((it * 1000).toInt()) }
                                )
                                Spacer(Modifier.height(4.dp))
                                EffectSlider(
                                    icon = Icons.Rounded.SurroundSound,
                                    label = "3D",
                                    value = virtualizerLevel / 1000f,
                                    valueText = "${virtualizerLevel / 10}%",
                                    enabled = eqEnabled,
                                    isDark = isDark,
                                    onValueChange = { onVirtualizerChange((it * 1000).toInt()) }
                                )
                                Spacer(Modifier.height(4.dp))
                                EffectSlider(
                                    icon = Icons.Rounded.VolumeUp,
                                    label = "Громче",
                                    value = loudnessGain / 1000f,
                                    valueText = "${loudnessGain / 10}%",
                                    enabled = eqEnabled,
                                    isDark = isDark,
                                    onValueChange = { onLoudnessChange((it * 1000).toInt()) }
                                )
                            }
                    }
                }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════
// Effect slider row
// ═══════════════════════════════════════════════════════════════════
@Composable
private fun EffectSlider(
    icon: ImageVector,
    label: String,
    value: Float,
    valueText: String,
    enabled: Boolean,
    isDark: Boolean,
    onValueChange: (Float) -> Unit
) {
    val textSub = if (isDark) Gray60 else LightTextSub

    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            icon, null,
            tint = if (enabled) Accent else textSub,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(6.dp))
        Text(label, fontSize = 13.sp, color = textSub, maxLines = 1, modifier = Modifier.width(54.dp))
        Slider(
            value = value.coerceIn(0f, 1f),
            onValueChange = onValueChange,
            enabled = enabled,
            colors = SliderDefaults.colors(
                thumbColor = Accent,
                activeTrackColor = Accent,
                inactiveTrackColor = if (isDark) Gray20 else LightDivider,
                disabledThumbColor = textSub,
                disabledActiveTrackColor = textSub.copy(alpha = 0.4f),
                disabledInactiveTrackColor = if (isDark) Gray20 else LightDivider
            ),
            modifier = Modifier.weight(1f).height(TouchMin)   // было 24 dp (аудит #13)
        )
        Text(valueText, fontSize = 13.sp, color = textSub, modifier = Modifier.width(42.dp))
    }
}

// ═══════════════════════════════════════════════════════════════════
// Frequency response curve
// ═══════════════════════════════════════════════════════════════════
@Composable
private fun FrequencyResponseCurve(
    bandLevels: List<Int>,
    bandCount: Int,
    levelRange: Pair<Int, Int>,
    centerFreqs: List<Int>,
    isDark: Boolean,
    enabled: Boolean,
    modifier: Modifier
) {
    val curveBg = if (isDark) Color(0xFF0D0D22) else Color(0xFFF0F0F8)
    val curveColor = if (enabled) Accent else Gray40
    val gridColor = if (isDark) Color(0xFF1C1C35) else Color(0xFFD0D0E0)

    val labelPaint = remember(isDark) {
        NativePaint().apply {
            color = if (isDark) 0xFF888899.toInt() else 0xFF6E6E88.toInt()
            textSize = 22f
            typeface = Typeface.DEFAULT
            isAntiAlias = true
        }
    }

    val shape = RoundedCornerShape(14.dp)

    Canvas(
        modifier = modifier
            .clip(shape)
            .background(curveBg)
            .then(
                if (isDark) Modifier.border(0.5.dp, Color(0xFF1E1E3A).copy(alpha = 0.5f), shape)
                else Modifier.border(0.5.dp, Color(0x20000030), shape)
            )
            .padding(2.dp)
    ) {
        val w = size.width
        val h = size.height
        val leftPad = 52f
        val rightPad = 16f
        val topPad = 14f
        val bottomPad = 28f
        val graphW = w - leftPad - rightPad
        val graphH = h - topPad - bottomPad

        val minLvl = levelRange.first.toFloat()
        val maxLvl = levelRange.second.toFloat()
        val range = maxLvl - minLvl
        if (range <= 0f) return@Canvas

        fun levelToY(level: Float): Float =
            topPad + graphH - ((level - minLvl) / range) * graphH

        // ── Grid lines + dB labels ──────────────────────────────
        val dbValues = listOf(-15f, -10f, -5f, 0f, 5f, 10f, 15f)
            .filter { it * 100f in minLvl..maxLvl }

        drawIntoCanvas { canvas ->
            for (db in dbValues) {
                val y = levelToY(db * 100f)
                val isZero = db == 0f
                drawLine(
                    color = gridColor.copy(alpha = if (isZero) 0.7f else 0.25f),
                    start = Offset(leftPad, y),
                    end = Offset(leftPad + graphW, y),
                    strokeWidth = if (isZero) 1.5f else 0.5f
                )
                labelPaint.textAlign = NativePaint.Align.RIGHT
                canvas.nativeCanvas.drawText(
                    "${if (db >= 0) "+" else ""}${db.toInt()}",
                    leftPad - 8f, y + 7f, labelPaint
                )
            }

            val cnt = bandCount.coerceAtMost(bandLevels.size).coerceAtMost(centerFreqs.size)
            if (cnt > 0) {
                labelPaint.textAlign = NativePaint.Align.CENTER
                for (i in 0 until cnt) {
                    val x = leftPad + (i.toFloat() / (cnt - 1).coerceAtLeast(1)) * graphW
                    canvas.nativeCanvas.drawText(freqLabel(centerFreqs[i]), x, h - 4f, labelPaint)
                }
            }
        }

        // ── Vertical band lines ─────────────────────────────────
        val cnt = bandCount.coerceAtMost(bandLevels.size)
        for (i in 0 until cnt) {
            val x = leftPad + (i.toFloat() / (cnt - 1).coerceAtLeast(1)) * graphW
            drawLine(
                color = gridColor.copy(alpha = 0.12f),
                start = Offset(x, topPad),
                end = Offset(x, topPad + graphH),
                strokeWidth = 0.5f
            )
        }

        // ── Curve ───────────────────────────────────────────────
        if (cnt >= 2) {
            val points = (0 until cnt).map { i ->
                Offset(
                    x = leftPad + (i.toFloat() / (cnt - 1)) * graphW,
                    y = levelToY(bandLevels[i].toFloat())
                )
            }

            val curvePath = Path()
            curvePath.moveTo(points[0].x, points[0].y)
            for (i in 0 until points.size - 1) {
                val p0 = points[i]
                val p1 = points[i + 1]
                val cx = (p0.x + p1.x) / 2f
                curvePath.cubicTo(cx, p0.y, cx, p1.y, p1.x, p1.y)
            }

            // Fill
            val fillPath = Path()
            fillPath.addPath(curvePath)
            fillPath.lineTo(points.last().x, topPad + graphH)
            fillPath.lineTo(points.first().x, topPad + graphH)
            fillPath.close()

            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(curveColor.copy(alpha = 0.22f), curveColor.copy(alpha = 0.03f)),
                    startY = topPad, endY = topPad + graphH
                )
            )

            // Glow
            drawPath(
                path = curvePath,
                color = curveColor.copy(alpha = 0.2f),
                style = Stroke(width = 10f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )

            // Line
            drawPath(
                path = curvePath,
                color = curveColor,
                style = Stroke(width = 2.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )

            // Dots
            for (pt in points) {
                drawCircle(color = curveColor, radius = 6f, center = pt)
                drawCircle(color = curveBg, radius = 3f, center = pt)
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════
// Vertical slider
// ═══════════════════════════════════════════════════════════════════
@Composable
private fun VerticalSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    enabled: Boolean,
    isDark: Boolean,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Slider(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            colors = SliderDefaults.colors(
                thumbColor = Accent,
                activeTrackColor = Accent,
                inactiveTrackColor = if (isDark) Gray20 else LightDivider,
                disabledThumbColor = if (isDark) Gray40 else LightTextSub,
                disabledActiveTrackColor = (if (isDark) Gray40 else LightTextSub).copy(alpha = 0.4f),
                disabledInactiveTrackColor = if (isDark) Gray20 else LightDivider
            ),
            modifier = Modifier
                .graphicsLayer {
                    rotationZ = 270f
                    transformOrigin = TransformOrigin(0.5f, 0.5f)
                }
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(
                        Constraints(
                            minWidth = constraints.minHeight,
                            maxWidth = constraints.maxHeight,
                            minHeight = constraints.minWidth,
                            maxHeight = constraints.maxWidth
                        )
                    )
                    layout(placeable.height, placeable.width) {
                        placeable.place(
                            x = -(placeable.width - placeable.height) / 2,
                            y = -(placeable.height - placeable.width) / 2
                        )
                    }
                }
        )
    }
}

// ═══════════════════════════════════════════════════════════════════
// Preset chip with selection state
// ═══════════════════════════════════════════════════════════════════
@Composable
private fun PresetChip(
    name: String, isDark: Boolean, enabled: Boolean,
    selected: Boolean, onClick: () -> Unit
) {
    val bg = when {
        selected && isDark -> Accent.copy(alpha = 0.15f)
        selected           -> Accent.copy(alpha = 0.12f)
        isDark             -> Color(0xFF141426)
        else               -> Color(0xFFF2F2F7)
    }
    val text = when {
        selected           -> accentText(isDark)
        !enabled && isDark -> Gray40
        !enabled           -> LightDivider
        isDark             -> Gray80
        else               -> LightText
    }
    val borderMod = if (selected) Modifier.border(1.dp, Accent.copy(alpha = 0.5f), RoundedCornerShape(RadiusChip))
                    else Modifier

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = TouchMin)          // было ~40 dp (аудит #13)
            .clip(RoundedCornerShape(RadiusChip))
            .background(bg)
            .then(borderMod)
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (selected) {
                Icon(Icons.Rounded.CheckCircle, null, tint = Accent, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(name, fontSize = 14.sp, color = text, fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal)
        }
    }
}

private fun freqLabel(hz: Int): String = when {
    hz >= 1000 -> "${String.format(java.util.Locale("ru"), "%.1f", hz / 1000f).removeSuffix(",0")} кГц"
    hz > 0     -> "$hz Гц"
    else       -> "—"
}
