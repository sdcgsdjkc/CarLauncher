package com.vladislav.carlauncher.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val DarkColorScheme = darkColorScheme(
    primary          = Accent,
    onPrimary        = White,
    background       = Bg,
    onBackground     = White,
    surface          = Surface,
    onSurface        = White,
    onSurfaceVariant = Gray60,
    outline          = Divider,
)

private val LightColorScheme = lightColorScheme(
    primary          = Accent,
    onPrimary        = White,
    background       = LightBg,
    onBackground     = LightText,
    surface          = LightSurface,
    onSurface        = LightText,
    onSurfaceVariant = LightTextSub,
    outline          = LightDivider,
)

@Composable
fun CarLauncherTheme(isDark: Boolean = true, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isDark) DarkColorScheme else LightColorScheme,
        typography  = CarTypography,
        content     = content
    )
}

/**
 * Ночью (тёмная тема) обложки приглушаются: яркость ×0.55 и лёгкое снижение насыщенности.
 * Это статический ColorFilter — считается один раз при отрисовке, на GPU почти бесплатно.
 */
private val NightArtworkFilter: androidx.compose.ui.graphics.ColorFilter by lazy {
    val m = androidx.compose.ui.graphics.ColorMatrix().apply { setToSaturation(0.8f) }
    val dim = androidx.compose.ui.graphics.ColorMatrix(floatArrayOf(
        0.55f, 0f, 0f, 0f, 0f,
        0f, 0.55f, 0f, 0f, 0f,
        0f, 0f, 0.55f, 0f, 0f,
        0f, 0f, 0f, 1f, 0f
    ))
    m.timesAssign(dim)
    androidx.compose.ui.graphics.ColorFilter.colorMatrix(m)
}

fun artworkFilter(isDark: Boolean): androidx.compose.ui.graphics.ColorFilter? =
    if (isDark) NightArtworkFilter else null


/**
 * Облегчённый режим для слабой магнитолы: 0 — нет, 1 — средний (без размытия и свечений),
 * 2 — сильный (плюс однотонные карточки и без плавных анимаций текста/нажатий).
 */
val LocalLiteMode = androidx.compose.runtime.staticCompositionLocalOf { 0 }

/**
 * Единые цвета переключателей (аудит #12): у выключенного — заметная рамка и ползунок
 * (по умолчанию в светлой теме они были 1.4:1 к белой карточке).
 */
@Composable
fun carSwitchColors(isDark: Boolean) = androidx.compose.material3.SwitchDefaults.colors(
    checkedThumbColor = White, checkedTrackColor = Accent, checkedBorderColor = Accent,
    uncheckedThumbColor = if (isDark) Gray60 else LightTextSub,
    uncheckedTrackColor = if (isDark) Gray20 else LightPress,
    uncheckedBorderColor = if (isDark) Gray60 else LightTextSub,
)
