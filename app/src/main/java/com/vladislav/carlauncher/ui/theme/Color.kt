package com.vladislav.carlauncher.ui.theme

import androidx.compose.ui.graphics.Color

// ── Dark palette ──────────────────────────────────────────────────────────
val Bg           = Color(0xFF050510)
val BgBar        = Color(0xFF07070F)
val Surface      = Color(0xFF0F0F20)
val SurfacePress = Color(0xFF1A1A35)
val Divider      = Color(0xFF1A1A30)

val White        = Color(0xFFFFFFFF)
val Gray80       = Color(0xFFD0D0DC)
val Gray60       = Color(0xFF9294AE)   // вторичный текст: ~6:1 на тёмных карточках (аудит #20)
val Gray40       = Color(0xFF4A4A60)
val Gray20       = Color(0xFF252540)

val Accent       = Color(0xFF3D8BFF)
val AccentGlow   = Color(0x403D8BFF)

// ── Light palette ──────────────────────────────────────────────────────────
val LightBg      = Color(0xFFF0F1F6)
val LightSurface = Color(0xFFFFFFFF)
val LightBar     = Color(0xFFF8F8FC)
val LightDivider = Color(0xFFD8D8E2)
val LightText    = Color(0xFF14142B)
val LightTextSub = Color(0xFF6B6B88)
val LightCard    = Color(0xFFFFFFFF)
val LightPress   = Color(0xFFE8E8F0)
val LightAccentGlow = Color(0x203D8BFF)

// ── Текстовые токены (аудит UI/UX, 2026-12-15) ────────────────────────────
/** Акцент для МЕЛКОГО ТЕКСТА в светлой теме: #3D8BFF на белом даёт лишь 3.1:1, этот — ~5:1. Заливки — по-прежнему Accent. */
val AccentTextLight = Color(0xFF1F66E0)
fun accentText(isDark: Boolean): Color = if (isDark) Accent else AccentTextLight

/** Цвет текста-предупреждения: в светлой теме затемняем (жёлтый/зелёный/красный на белом иначе < 3:1). */
fun warnText(c: Color, isDark: Boolean): Color =
    if (isDark) c else androidx.compose.ui.graphics.lerp(c, Color.Black, 0.45f)

/** Вторичный текст поверх окрашенного фона (плеер): белый 72% вместо фиксированного серого. */
val OnTintSub = Color(0xB8FFFFFF)

// ── Icon background palette ───────────────────────────────────────────────
val IconBlue      = Color(0xFF3B82F6)
val IconPurple    = Color(0xFF8B5CF6)
val IconEmerald   = Color(0xFF10B981)
val IconAmber     = Color(0xFFF59E0B)
val IconRed       = Color(0xFFEF4444)
val IconCyan      = Color(0xFF06B6D4)
val IconOrange    = Color(0xFFF97316)
val IconPink      = Color(0xFFEC4899)
val IconIndigo    = Color(0xFF6366F1)
val IconTeal      = Color(0xFF14B8A6)
val IconLime      = Color(0xFF84CC16)
val IconRose      = Color(0xFFF43F5E)

val iconPalette = listOf(
    IconBlue, IconPurple, IconEmerald, IconAmber,
    IconRed, IconCyan, IconOrange, IconPink,
    IconIndigo, IconTeal, IconLime, IconRose
)

fun packageIconColor(packageName: String): Color =
    iconPalette[Math.abs(packageName.hashCode()) % iconPalette.size]
