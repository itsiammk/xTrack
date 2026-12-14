package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Brush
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

// Glass (Apple iOS 26 Liquid Glass — deep oceanic smoked crystal & optical specular highlights)
val GlassBackground = Color(0xFF060E1F)
val GlassForeground = Color(0xFFFFFFFF)
val GlassCard = Color(0x26FFFFFF)
val GlassSheet = Color(0xF20B162C)
val GlassNavBar = Color(0x30FFFFFF)
val GlassInputBg = Color(0x1EFFFFFF)
val GlassBorder = Color(0x52FFFFFF)
val GlassInputBorder = Color(0x4DFFFFFF)
val GlassMuted = Color(0x24FFFFFF)
val GlassMutedForeground = Color(0xFFCBD5E1)
val GlassPrimary = Color(0xFFF8FAFC)
val GlassPrimaryForeground = Color(0xFF071124)
val GlassSecondary = Color(0x2BFFFFFF)
val GlassSecondaryForeground = Color(0xFFFFFFFF)
val GlassDestructive = Color(0xFFFB7185)
val GlassDestructiveForeground = Color(0xFF071124)
val GlassDestructiveMuted = Color(0x47BE123C)
val GlassRing = Color(0xFF7DD3FC)
val GlassSuccess = Color(0xFF4ADE80)
val GlassSuccessMuted = Color(0x3D15803D)
val GlassWarning = Color(0xFFFBBF24)
val GlassWarningMuted = Color(0x40B45309)

// Gradient (Sleek Minimal Midnight Gradient) tokens
val GradientBackground = Color(0xFF0B1120)
val GradientForeground = Color(0xFFF8FAFC)
val GradientCard = Color(0xCC131C2E)
val GradientSheet = Color(0xFF11192B)
val GradientNavBar = Color(0xE80A0F1D)
val GradientInputBg = Color(0xB30F172A)
val GradientBorder = Color(0x3694A3B8)
val GradientInputBorder = Color(0x4764748B)
val GradientMuted = Color(0x991E293B)
val GradientMutedForeground = Color(0xFF94A3B8)
val GradientPrimary = Color(0xFFF1F5F9)
val GradientPrimaryForeground = Color(0xFF0B1120)
val GradientSecondary = Color(0xB31E293B)
val GradientSecondaryForeground = Color(0xFFF1F5F9)
val GradientDestructive = Color(0xFFFB7185)
val GradientDestructiveForeground = Color(0xFF0B1120)
val GradientDestructiveMuted = Color(0x52881337)
val GradientRing = Color(0xFF38BDF8)
val GradientSuccess = Color(0xFF34D399)
val GradientSuccessMuted = Color(0x4D064E3B)
val GradientWarning = Color(0xFFFBBF24)
val GradientWarningMuted = Color(0x4D78350F)

// Chart palettes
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

val ChartPaletteGlass = listOf(
    Color(0xFF7DD3FC),
    Color(0xFF4ADE80),
    Color(0xFFC4B5FD),
    Color(0xFFFDE047),
    Color(0xFFFB7185),
    Color(0xFF2DD4BF),
    Color(0xFFF8FAFC),
    Color(0xFF60A5FA)
)

val ChartPaletteGradient = listOf(
    Color(0xFF38BDF8),
    Color(0xFF34D399),
    Color(0xFFA78BFA),
    Color(0xFFFBBF24),
    Color(0xFFFB7185),
    Color(0xFF818CF8),
    Color(0xFF2DD4BF),
    Color(0xFFCBD5E1)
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
    val isDark: Boolean,
    val sheetBackground: Color = background,
    val navBarBackground: Color = background,
    val inputBackground: Color = background,
    val cardBrush: Brush? = null,
    val cardBorderBrush: Brush? = null,
    val isGlass: Boolean = false,
    val isGradient: Boolean = false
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

val GlassXColors = XColors(
    background = GlassBackground,
    foreground = GlassForeground,
    card = GlassCard,
    border = GlassBorder,
    input = GlassInputBorder,
    muted = GlassMuted,
    mutedForeground = GlassMutedForeground,
    primary = GlassPrimary,
    primaryForeground = GlassPrimaryForeground,
    secondary = GlassSecondary,
    secondaryForeground = GlassSecondaryForeground,
    accent = GlassSecondary,
    destructive = GlassDestructive,
    destructiveForeground = GlassDestructiveForeground,
    destructiveMuted = GlassDestructiveMuted,
    ring = GlassRing,
    success = GlassSuccess,
    successMuted = GlassSuccessMuted,
    warning = GlassWarning,
    warningMuted = GlassWarningMuted,
    chartPalette = ChartPaletteGlass,
    isDark = true,
    sheetBackground = GlassSheet,
    navBarBackground = GlassNavBar,
    inputBackground = GlassInputBg,
    cardBrush = Brush.linearGradient(
        colors = listOf(
            Color(0x33FFFFFF),
            Color(0x17FFFFFF),
            Color(0x227DD3FC)
        )
    ),
    cardBorderBrush = Brush.linearGradient(
        colors = listOf(
            Color(0xBAFFFFFF),
            Color(0x33FFFFFF),
            Color(0x1CFFFFFF),
            Color(0x617DD3FC)
        )
    ),
    isGlass = true
)

val GradientXColors = XColors(
    background = GradientBackground,
    foreground = GradientForeground,
    card = GradientCard,
    border = GradientBorder,
    input = GradientInputBorder,
    muted = GradientMuted,
    mutedForeground = GradientMutedForeground,
    primary = GradientPrimary,
    primaryForeground = GradientPrimaryForeground,
    secondary = GradientSecondary,
    secondaryForeground = GradientSecondaryForeground,
    accent = GradientSecondary,
    destructive = GradientDestructive,
    destructiveForeground = GradientDestructiveForeground,
    destructiveMuted = GradientDestructiveMuted,
    ring = GradientRing,
    success = GradientSuccess,
    successMuted = GradientSuccessMuted,
    warning = GradientWarning,
    warningMuted = GradientWarningMuted,
    chartPalette = ChartPaletteGradient,
    isDark = true,
    sheetBackground = GradientSheet,
    navBarBackground = GradientNavBar,
    inputBackground = GradientInputBg,
    cardBrush = Brush.linearGradient(
        colors = listOf(
            Color(0xDE162033),
            Color(0xCC0F172A),
            Color(0xD6121C2E)
        )
    ),
    cardBorderBrush = Brush.linearGradient(
        colors = listOf(
            Color(0x45E2E8F0),
            Color(0x1C64748B),
            Color(0x3038BDF8)
        )
    ),
    isGradient = true
)
