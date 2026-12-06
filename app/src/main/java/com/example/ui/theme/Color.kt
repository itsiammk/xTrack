package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

// Light shadcn/ui zinc tokens
val LightBackground = Color(0xFFFFFFFF)
val LightForeground = Color(0xFF09090B)
val LightCard = Color(0xFFFFFFFF)
val LightBorder = Color(0xFFE4E4E7)
val LightMuted = Color(0xFFF4F4F5)
val LightMutedForeground = Color(0xFF71717A)
val LightPrimary = Color(0xFF18181B)
val LightPrimaryForeground = Color(0xFFFAFAFA)
val LightSecondary = Color(0xFFF4F4F5)
val LightSecondaryForeground = Color(0xFF18181B)
val LightDestructive = Color(0xFFEF4444)
val LightDestructiveForeground = Color(0xFFFAFAFA)
val LightRing = Color(0xFFA1A1AA)
val LightSuccess = Color(0xFF16A34A)
val LightSuccessMuted = Color(0xFFDCFCE7)
val LightWarning = Color(0xFFD97706)
val LightWarningMuted = Color(0xFFFEF3C7)
val LightDestructiveMuted = Color(0xFFFEE2E2)

// Dark shadcn/ui zinc tokens
val DarkBackground = Color(0xFF09090B)
val DarkForeground = Color(0xFFFAFAFA)
val DarkCard = Color(0xFF09090B)
val DarkBorder = Color(0xFF27272A)
val DarkMuted = Color(0xFF27272A)
val DarkMutedForeground = Color(0xFFA1A1AA)
val DarkPrimary = Color(0xFFFAFAFA)
val DarkPrimaryForeground = Color(0xFF18181B)
val DarkSecondary = Color(0xFF27272A)
val DarkSecondaryForeground = Color(0xFFFAFAFA)
val DarkDestructive = Color(0xFFF87171)
val DarkDestructiveForeground = Color(0xFF09090B)
val DarkRing = Color(0xFF52525B)
val DarkSuccess = Color(0xFF22C55E)
val DarkSuccessMuted = Color(0xFF052E16)
val DarkWarning = Color(0xFFF59E0B)
val DarkWarningMuted = Color(0xFF451A03)
val DarkDestructiveMuted = Color(0xFF450A0A)

// Chart palette: neutral-leaning zinc + clean accents
val ChartPaletteLight = listOf(
    Color(0xFF18181B),
    Color(0xFF3B82F6),
    Color(0xFF16A34A),
    Color(0xFFD97706),
    Color(0xFFE11D48),
    Color(0xFF7C3AED),
    Color(0xFF52525B),
    Color(0xFF0891B2)
)

val ChartPaletteDark = listOf(
    Color(0xFFE4E4E7),
    Color(0xFF60A5FA),
    Color(0xFF22C55E),
    Color(0xFFF59E0B),
    Color(0xFFFB7185),
    Color(0xFFA78BFA),
    Color(0xFFA1A1AA),
    Color(0xFF22D3EE)
)

@Immutable
data class XColors(
    val background: Color,
    val foreground: Color,
    val card: Color,
    val border: Color,
    val input: Color,
    val muted: Color,
    val mutedForeground: Color,
    val primary: Color,
    val primaryForeground: Color,
    val secondary: Color,
    val secondaryForeground: Color,
    val accent: Color,
    val destructive: Color,
    val destructiveForeground: Color,
    val destructiveMuted: Color,
    val ring: Color,
    val success: Color,
    val successMuted: Color,
    val warning: Color,
    val warningMuted: Color,
    val chartPalette: List<Color>,
    val isDark: Boolean
)

val LightXColors = XColors(
    background = LightBackground,
    foreground = LightForeground,
    card = LightCard,
    border = LightBorder,
    input = LightBorder,
    muted = LightMuted,
    mutedForeground = LightMutedForeground,
    primary = LightPrimary,
    primaryForeground = LightPrimaryForeground,
    secondary = LightSecondary,
    secondaryForeground = LightSecondaryForeground,
    accent = LightSecondary,
    destructive = LightDestructive,
    destructiveForeground = LightDestructiveForeground,
    destructiveMuted = LightDestructiveMuted,
    ring = LightRing,
    success = LightSuccess,
    successMuted = LightSuccessMuted,
    warning = LightWarning,
    warningMuted = LightWarningMuted,
    chartPalette = ChartPaletteLight,
    isDark = false
)

val DarkXColors = XColors(
    background = DarkBackground,
    foreground = DarkForeground,
    card = DarkCard,
    border = DarkBorder,
    input = DarkBorder,
    muted = DarkMuted,
    mutedForeground = DarkMutedForeground,
    primary = DarkPrimary,
    primaryForeground = DarkPrimaryForeground,
    secondary = DarkSecondary,
    secondaryForeground = DarkSecondaryForeground,
    accent = DarkSecondary,
    destructive = DarkDestructive,
    destructiveForeground = DarkDestructiveForeground,
    destructiveMuted = DarkDestructiveMuted,
    ring = DarkRing,
    success = DarkSuccess,
    successMuted = DarkSuccessMuted,
    warning = DarkWarning,
    warningMuted = DarkWarningMuted,
    chartPalette = ChartPaletteDark,
    isDark = true
)
