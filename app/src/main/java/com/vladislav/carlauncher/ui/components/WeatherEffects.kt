package com.vladislav.carlauncher.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import com.vladislav.carlauncher.ui.theme.LocalLiteMode
import kotlin.math.sin
import kotlin.random.Random

private val SNOW_CODES = intArrayOf(71, 73, 75, 77, 85, 86)
private val RAIN_CODES = intArrayOf(51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82)
private val THUNDER_CODES = intArrayOf(95, 96, 99)

/** Живые эффекты для режима «обои по погоде»: снег / дождь каплями / гроза со вспышками. Ненавязчиво. */
@Composable
fun WeatherEffectOverlay(code: Int, isDark: Boolean, modifier: Modifier = Modifier) {
    if (LocalLiteMode.current >= 2) return
    when (code) {
        in SNOW_CODES -> SnowOverlay(isDark, modifier)
        in RAIN_CODES -> RainOverlay(isDark, thunder = false, modifier = modifier)
        in THUNDER_CODES -> RainOverlay(isDark, thunder = true, modifier = modifier)
        else -> {}
    }
}

fun isSnowCode(code: Int?) = code != null && code in SNOW_CODES

private class Streak {
    var x = Random.nextFloat(); var y = Random.nextFloat()
    var len = 0.03f + Random.nextFloat() * 0.05f
    var speed = 0.75f + Random.nextFloat() * 0.5f
    var alpha = 0.10f + Random.nextFloat() * 0.18f
    fun update(dt: Float) { y += speed * dt; if (y > 1.05f) { y = -0.05f; x = Random.nextFloat() } }
}

/** Струйка, стекающая «по стеклу»: медленно ползёт вниз, слегка виляет, оставляет короткий след. */
private class Trickle {
    var x = Random.nextFloat(); var y = Random.nextFloat()
    var speed = 0.06f + Random.nextFloat() * 0.12f
    var tail = 0.04f + Random.nextFloat() * 0.06f
    var r = 1.4f + Random.nextFloat() * 1.3f
    var phase = Random.nextFloat() * 6.28f
    var alpha = 0.12f + Random.nextFloat() * 0.18f
    fun update(dt: Float) {
        y += speed * dt
        phase += dt * 1.6f
        x += sin(phase) * 0.0025f
        if (y > 1.12f) { y = -0.1f; x = Random.nextFloat(); speed = 0.06f + Random.nextFloat() * 0.12f }
    }
}

@Composable
private fun RainOverlay(isDark: Boolean, thunder: Boolean, modifier: Modifier = Modifier) {
    val lite = LocalLiteMode.current
    val nStreak = if (lite >= 1) 16 else 26
    val nTrickle = if (lite >= 1) 4 else 6
    val streaks = remember(nStreak) { Array(nStreak) { Streak() } }
    val trickles = remember(nTrickle) { Array(nTrickle) { Trickle() } }
    var tick by remember { mutableLongStateOf(0L) }
    // гроза: редкие мягкие вспышки
    val flash = remember { floatArrayOf(0f) }          // текущая яркость вспышки
    val nextFlash = remember { longArrayOf(0L) }

    LaunchedEffect(nStreak, thunder) {
        var last = 0L
        val minStepNs = 50_000_000L   // ~20 кадров/с — щадим слабый PowerVR
        while (true) {
            withFrameNanos { now ->
                if (last == 0L || now - last >= minStepNs) {
                    val dt = if (last == 0L) 0f else ((now - last) / 1_000_000_000f).coerceAtMost(0.08f)
                    last = now
                    for (s in streaks) s.update(dt)
                    for (t in trickles) t.update(dt)
                    if (thunder) {
                        flash[0] *= 0.82f
                        if (now >= nextFlash[0]) {
                            nextFlash[0] = now + (7_000L + Random.nextLong(9_000L)) * 1_000_000L
                            flash[0] = 0.10f + Random.nextFloat() * 0.05f   // неярко
                        }
                    }
                    tick = now
                }
            }
        }
    }

    val line = if (isDark) Color(0xFFBFD4F0) else Color(0xFF5E7BA8)
    Canvas(modifier) {
        tick
        val w = size.width; val h = size.height
        // струйки по стеклу — рисуем первыми, под каплями
        for (t in trickles) {
            val cx = t.x * w; val cy = t.y * h
            drawLine(line.copy(alpha = t.alpha * 0.5f), Offset(cx, cy - t.tail * h), Offset(cx, cy),
                strokeWidth = t.r * density * 0.9f, cap = StrokeCap.Round)
            drawCircle(line.copy(alpha = t.alpha), radius = t.r * density, center = Offset(cx, cy))
        }
        // падающие капли-штрихи (чуть по диагонали)
        for (s in streaks) {
            val x0 = s.x * w; val y0 = s.y * h
            drawLine(line.copy(alpha = s.alpha), Offset(x0, y0), Offset(x0 - 3f * density, y0 + s.len * h),
                strokeWidth = 1.4f * density, cap = StrokeCap.Round)
        }
        // мягкая вспышка грозы на весь экран
        if (thunder && flash[0] > 0.003f) {
            drawRect(Color(0xFFCFE0FF).copy(alpha = flash[0].coerceAtMost(0.16f)), size = Size(w, h))
        }
    }
}
