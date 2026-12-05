package com.vladislav.carlauncher.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale

/** Индекс «своё фото» вместо встроенной темы */
const val WALLPAPER_CUSTOM = -1

/** Мягкое свечение: центр и радиус в долях ширины/высоты экрана. */
private data class Glow(val x: Float, val y: Float, val r: Float, val color: Long)

/** Тема обоев: вертикальный градиент + несколько свечений. Всё статично — рисуется один раз. */
private data class WallSpec(val name: String, val top: Long, val bottom: Long, val glows: List<Glow>)

private val DARK = listOf(
    WallSpec("Космос", 0xFF0B0D22, 0xFF05060F, listOf(
        Glow(0.15f, 0.10f, 0.55f, 0x553D5BFF), Glow(0.90f, 0.95f, 0.60f, 0x447B3DFF))),
    WallSpec("Ночной город", 0xFF070A18, 0xFF0B0B16, listOf(
        Glow(0.50f, 1.15f, 0.80f, 0x66FF8A3D), Glow(0.18f, 1.10f, 0.40f, 0x44FF3D7B), Glow(0.85f, 1.10f, 0.40f, 0x443DA0FF))),
    WallSpec("Аврора", 0xFF04111A, 0xFF050810, listOf(
        Glow(0.30f, 0.00f, 0.60f, 0x5532E6B4), Glow(0.75f, 0.05f, 0.50f, 0x443DB4FF), Glow(0.55f, 0.10f, 0.35f, 0x339B5CFF))),
    WallSpec("Закат", 0xFF120A24, 0xFF1A0A14, listOf(
        Glow(0.50f, 1.10f, 0.75f, 0x77FF6B3D), Glow(0.15f, 0.90f, 0.40f, 0x55FF3D8A), Glow(0.80f, 0.00f, 0.50f, 0x333D5BFF))),
    WallSpec("Океан", 0xFF031422, 0xFF020A12, listOf(
        Glow(0.50f, 1.20f, 0.90f, 0x5500B4D8), Glow(0.10f, 0.00f, 0.40f, 0x332D7BFF))),
    WallSpec("Неон", 0xFF0A0614, 0xFF06040C, listOf(
        Glow(0.00f, 0.00f, 0.55f, 0x55FF2EC8), Glow(1.00f, 1.00f, 0.60f, 0x5500E5FF))),
    WallSpec("Графит", 0xFF16171C, 0xFF0A0A0D, listOf(
        Glow(0.50f, -0.10f, 0.70f, 0x22FFFFFF))),
    WallSpec("Изумруд", 0xFF03140E, 0xFF020A07, listOf(
        Glow(0.80f, 0.20f, 0.50f, 0x4434D399), Glow(0.10f, 1.00f, 0.50f, 0x2210B981))),
    WallSpec("Вино", 0xFF1A0610, 0xFF0A0307, listOf(
        Glow(0.20f, 0.20f, 0.50f, 0x44E11D48), Glow(0.90f, 0.90f, 0.50f, 0x33A21CAF))),
    WallSpec("Янтарь", 0xFF1A1004, 0xFF0A0703, listOf(
        Glow(0.50f, 1.10f, 0.70f, 0x55F59E0B), Glow(0.90f, 0.00f, 0.40f, 0x33FB923C))),
    WallSpec("Сапфир", 0xFF06102A, 0xFF030816, listOf(
        Glow(0.70f, 0.30f, 0.60f, 0x553B82F6), Glow(0.10f, 0.90f, 0.40f, 0x3360A5FA))),
    WallSpec("Сумерки", 0xFF10122E, 0xFF1C0F24, listOf(
        Glow(0.20f, 0.10f, 0.50f, 0x446366F1), Glow(0.85f, 0.85f, 0.55f, 0x44EC4899))),
)

const val WALLPAPER_COUNT = 12
val WALLPAPER_NAMES: List<String> = DARK.map { it.name }

/** Режим «обои по реальной погоде» */
const val WALLPAPER_WEATHER = -2

/** Из тёмной темы делает светлую: светлый фон с лёгким оттенком и нежные свечения. */
private fun toLight(d: WallSpec): WallSpec {
    val tint = Color(d.glows.first().color).copy(alpha = 1f)
    val top = lerp(Color(0xFFF4F5FA), tint, 0.10f)
    val bottom = lerp(Color(0xFFE4E7F0), tint, 0.16f)
    return WallSpec(d.name, top.toArgb().toLong() and 0xFFFFFFFFL, bottom.toArgb().toLong() and 0xFFFFFFFFL,
        d.glows.map { it.copy(color = (it.color and 0x00FFFFFF) or 0x30000000) })
}

/** Светлая тема: светлый фон с лёгким оттенком цвета темы и те же свечения, только нежнее. */
private fun spec(isDark: Boolean, index: Int): WallSpec {
    val d = DARK[index.mod(DARK.size)]
    return if (isDark) d else toLight(d)
}

/** Обои под реальную погоду: градиент + свечения по условию и времени суток. */
private fun weatherWall(code: Int, night: Boolean, isDark: Boolean): WallSpec {
    val d = when {
        code == 0 || code == 1 ->                                   // ясно
            if (night) WallSpec("Ясно", 0xFF070C20, 0xFF03040C, listOf(
                Glow(0.80f, 0.12f, 0.45f, 0x3A3D5BFF), Glow(0.20f, 0.08f, 0.30f, 0x282D7BFF)))
            else WallSpec("Ясно", 0xFF0E2A48, 0xFF091624, listOf(   // приглушённое небо, не бьёт в глаза
                Glow(0.85f, 0.12f, 0.5f, 0x3EFFC98A), Glow(0.15f, 0.9f, 0.45f, 0x242D7BFF)))
        code in intArrayOf(2, 3) ->                                 // облачно
            WallSpec("Облачно", 0xFF1A1F2A, 0xFF0C0E14, listOf(
                Glow(0.5f, -0.05f, 0.7f, 0x33A8B4CC), Glow(0.8f, 1.05f, 0.5f, 0x22808CA8)))
        code in intArrayOf(45, 48) ->                               // туман
            WallSpec("Туман", 0xFF171A1F, 0xFF101216, listOf(
                Glow(0.5f, 0.3f, 0.9f, 0x2AB4BCC8), Glow(0.3f, 0.9f, 0.5f, 0x1EA0A8B4)))
        code in intArrayOf(51,53,55,56,57,61,63,65,66,67,80,81,82) -> // дождь
            WallSpec("Дождь", 0xFF0A1622, 0xFF05080E, listOf(
                Glow(0.5f, 1.15f, 0.8f, 0x4400B4D8), Glow(0.2f, 0.05f, 0.4f, 0x332D7BFF)))
        code in intArrayOf(71,73,75,77,85,86) ->                    // снег
            WallSpec("Снег", 0xFF111726, 0xFF0A0D16, listOf(
                Glow(0.5f, -0.05f, 0.8f, 0x44BCE0FF), Glow(0.15f, 1.0f, 0.5f, 0x2A8FB8E6)))
        code in intArrayOf(95,96,99) ->                             // гроза
            WallSpec("Гроза", 0xFF0D0A1A, 0xFF060509, listOf(
                Glow(0.3f, 0.15f, 0.6f, 0x557B5CFF), Glow(0.8f, 0.9f, 0.5f, 0x33FFD37B)))
        else -> DARK[0]
    }
    return if (isDark) d else toLight(d)
}

/**
 * Фон главного экрана.
 * customImage != null и wallpaperIndex == WALLPAPER_CUSTOM → своё фото с затемнением customDim (0..0.8).
 */
@Composable
fun AnimatedBackground(
    isDark: Boolean = true,
    wallpaperIndex: Int = 0,
    modifier: Modifier = Modifier,
    customImage: ImageBitmap? = null,
    customDim: Float = 0.45f,
    /** Какая часть фото видна при обрезке: 0 — верх, 0.5 — центр, 1 — низ (для вертикальных фото) */
    customPosY: Float = 0.5f,
    /** Реальная погода для режима WALLPAPER_WEATHER (код, день/ночь) */
    weatherCode: Int? = null,
    weatherNight: Boolean = false
) {
    if (wallpaperIndex == WALLPAPER_CUSTOM && customImage != null) {
        Box(modifier.fillMaxSize()) {
            Image(customImage, null, contentScale = ContentScale.Crop,
                alignment = androidx.compose.ui.BiasAlignment(0f, customPosY.coerceIn(0f, 1f) * 2f - 1f),
                modifier = Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(
                (if (isDark) Color.Black else Color.White).copy(alpha = customDim.coerceIn(0f, 0.85f))))
        }
        return
    }
    if (wallpaperIndex == WALLPAPER_WEATHER) {
        // Пока погода не загрузилась — обычная тема, чтобы не было пустого экрана
        val s = if (weatherCode != null) weatherWall(weatherCode, weatherNight, isDark) else spec(isDark, 0)
        WallpaperSpecDraw(s, modifier.fillMaxSize())
        return
    }
    WallpaperPreview(isDark, if (wallpaperIndex < 0) 0 else wallpaperIndex, modifier.fillMaxSize())
}

/** Рисует тему обоев в любом размере (главный экран и превью в настройках). */
@Composable
fun WallpaperPreview(isDark: Boolean, index: Int, modifier: Modifier) {
    WallpaperSpecDraw(spec(isDark, index), modifier)
}

@Composable
private fun WallpaperSpecDraw(s: WallSpec, modifier: Modifier) {
    Spacer(modifier.drawWithCache {
        val base = Brush.verticalGradient(listOf(Color(s.top), Color(s.bottom)))
        val glows = s.glows.map { g ->
            val c = Offset(size.width * g.x, size.height * g.y)
            val r = size.width * g.r
            Triple(Brush.radialGradient(listOf(Color(g.color), Color.Transparent), center = c, radius = r), c, r)
        }
        onDrawBehind {
            drawRect(base)
            glows.forEach { (b, c, r) -> drawCircle(b, radius = r, center = c) }
        }
    })
}
