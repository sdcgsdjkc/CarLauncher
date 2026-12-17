package com.vladislav.carlauncher.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import com.vladislav.carlauncher.ui.theme.LocalLiteMode
import kotlin.math.sin
import kotlin.random.Random

/** Одна снежинка. Координаты нормированные (0..1), чтобы не зависеть от размера. */
private class Flake {
    var x = Random.nextFloat()
    var y = Random.nextFloat()
    var r = 1.2f + Random.nextFloat() * 2.3f          // радиус в dp
    var speed = 0.035f + Random.nextFloat() * 0.06f   // доля высоты в секунду
    var alpha = 0.35f + Random.nextFloat() * 0.5f
    var phase = Random.nextFloat() * 6.28f
    var sway = 0.004f + Random.nextFloat() * 0.01f

    fun update(dtSec: Float) {
        y += speed * dtSec
        phase += dtSec * 1.1f
        x += sin(phase) * sway * dtSec * 6f
        if (y > 1.05f) { y = -0.05f; x = Random.nextFloat() }
    }
}

/**
 * Падающий снег на фоне. Один Canvas, перерисовка по кадрам (без пересборки дерева),
 * ограниченное число флейков — щадит слабый GPU. В сильном облегчённом режиме выключается.
 */
@Composable
fun SnowOverlay(isDark: Boolean, modifier: Modifier = Modifier) {
    val lite = LocalLiteMode.current
    if (lite >= 2) return
    val count = if (lite >= 1) 14 else 22
    val flakes = remember(count) { Array(count) { Flake() } }
    var tick by remember { mutableLongStateOf(0L) }

    LaunchedEffect(count) {
        var last = 0L
        val minStepNs = 55_000_000L   // ~18 кадров/с — заметно щадим слабый PowerVR, для снега глазу хватает
        while (true) {
            androidx.compose.runtime.withFrameNanos { now ->
                if (last == 0L || now - last >= minStepNs) {
                    val dt = if (last == 0L) 0f else ((now - last) / 1_000_000_000f).coerceAtMost(0.08f)
                    last = now
                    for (f in flakes) f.update(dt)
                    tick = now
                }
            }
        }
    }

    val color = if (isDark) Color.White else Color(0xFF6E86AE)   // на светлом фоне — заметный серо-голубой
    Canvas(modifier) {
        tick // чтение состояния — перерисовка каждый кадр (только draw-фаза)
        val w = size.width; val h = size.height
        for (f in flakes) {
            drawCircle(color, radius = f.r * density, center = Offset(f.x * w, f.y * h), alpha = f.alpha)
        }
    }
}
