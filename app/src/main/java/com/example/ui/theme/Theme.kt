package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

val LocalXColors = staticCompositionLocalOf { LightXColors }

enum class ThemeMode(val label: String, val subtitle: String) {
    SYSTEM("System", "Matches your device appearance"),
    LIGHT("Light", "Clean bright neutral canvas"),
    DARK("Dark", "Deep charcoal minimal dark mode"),
    GLASS("Glass", "Translucent frosted liquid glass surfaces"),
    GRADIENT("Gradient", "Sleek minimal midnight slate gradient"),
    OLED("AMOLED", "Pitch-black OLED with crisp emerald mint"),
    AURORA("Aurora", "Obsidian-plum dusk with violet, rose & amber glow")
}

private val XLightMaterialScheme = lightColorScheme(
    primary = LightPrimary,
    onPrimary = LightPrimaryForeground,
    primaryContainer = LightMuted,
    onPrimaryContainer = LightForeground,
    secondary = LightSecondary,
    onSecondary = LightSecondaryForeground,
    secondaryContainer = LightMuted,
    onSecondaryContainer = LightForeground,
    background = LightBackground,
    onBackground = LightForeground,
    surface = LightCard,
    onSurface = LightForeground,
    surfaceVariant = LightMuted,
    onSurfaceVariant = LightMutedForeground,
    outline = LightBorder,
    outlineVariant = LightBorder,
    error = LightDestructive,
    onError = LightDestructiveForeground,
    errorContainer = LightDestructiveMuted,
    onErrorContainer = LightDestructive,
    surfaceContainerLowest = LightBackground,
    surfaceContainerLow = LightBackground,
    surfaceContainer = LightCard,
    surfaceContainerHigh = LightMuted,
    surfaceContainerHighest = LightMuted
)

private val XDarkMaterialScheme = darkColorScheme(
    primary = DarkPrimary,
    onPrimary = DarkPrimaryForeground,
    primaryContainer = DarkMuted,
    onPrimaryContainer = DarkForeground,
    secondary = DarkSecondary,
    onSecondary = DarkSecondaryForeground,
    secondaryContainer = DarkMuted,
    onSecondaryContainer = DarkForeground,
    background = DarkBackground,
    onBackground = DarkForeground,
    surface = DarkCard,
    onSurface = DarkForeground,
    surfaceVariant = DarkMuted,
    onSurfaceVariant = DarkMutedForeground,
    outline = DarkBorder,
    outlineVariant = DarkBorder,
    error = DarkDestructive,
    onError = DarkDestructiveForeground,
    errorContainer = DarkDestructiveMuted,
    onErrorContainer = DarkDestructive,
    surfaceContainerLowest = DarkBackground,
    surfaceContainerLow = DarkBackground,
    surfaceContainer = DarkCard,
    surfaceContainerHigh = DarkMuted,
    surfaceContainerHighest = DarkMuted
)

private val XGlassMaterialScheme = darkColorScheme(
    primary = GlassPrimary,
    onPrimary = GlassPrimaryForeground,
    primaryContainer = GlassMuted,
    onPrimaryContainer = GlassForeground,
    secondary = GlassSecondary,
    onSecondary = GlassSecondaryForeground,
    secondaryContainer = GlassMuted,
    onSecondaryContainer = GlassForeground,
    background = GlassBackground,
    onBackground = GlassForeground,
    surface = GlassSheet,
    onSurface = GlassForeground,
    surfaceVariant = GlassMuted,
    onSurfaceVariant = GlassMutedForeground,
    outline = GlassInputBorder,
    outlineVariant = GlassBorder,
    error = GlassDestructive,
    onError = GlassDestructiveForeground,
    errorContainer = GlassDestructiveMuted,
    onErrorContainer = GlassDestructive,
    surfaceContainerLowest = GlassBackground,
    surfaceContainerLow = GlassBackground,
    surfaceContainer = GlassSheet,
    surfaceContainerHigh = GlassMuted,
    surfaceContainerHighest = GlassMuted
)

private val XGradientMaterialScheme = darkColorScheme(
    primary = GradientPrimary,
    onPrimary = GradientPrimaryForeground,
    primaryContainer = GradientMuted,
    onPrimaryContainer = GradientForeground,
    secondary = GradientSecondary,
    onSecondary = GradientSecondaryForeground,
    secondaryContainer = GradientMuted,
    onSecondaryContainer = GradientForeground,
    background = GradientBackground,
    onBackground = GradientForeground,
    surface = GradientSheet,
    onSurface = GradientForeground,
    surfaceVariant = GradientMuted,
    onSurfaceVariant = GradientMutedForeground,
    outline = GradientInputBorder,
    outlineVariant = GradientBorder,
    error = GradientDestructive,
    onError = GradientDestructiveForeground,
    errorContainer = GradientDestructiveMuted,
    onErrorContainer = GradientDestructive,
    surfaceContainerLowest = GradientBackground,
    surfaceContainerLow = GradientBackground,
    surfaceContainer = GradientSheet,
    surfaceContainerHigh = GradientMuted,
    surfaceContainerHighest = GradientMuted
)

private val XOledMaterialScheme = darkColorScheme(
    primary = OledPrimary,
    onPrimary = OledPrimaryForeground,
    primaryContainer = OledMuted,
    onPrimaryContainer = OledForeground,
    secondary = OledSecondary,
    onSecondary = OledSecondaryForeground,
    secondaryContainer = OledMuted,
    onSecondaryContainer = OledForeground,
    background = OledBackground,
    onBackground = OledForeground,
    surface = OledSheet,
    onSurface = OledForeground,
    surfaceVariant = OledMuted,
    onSurfaceVariant = OledMutedForeground,
    outline = OledInputBorder,
    outlineVariant = OledBorder,
    error = OledDestructive,
    onError = OledDestructiveForeground,
    errorContainer = OledDestructiveMuted,
    onErrorContainer = OledDestructive,
    surfaceContainerLowest = OledBackground,
    surfaceContainerLow = OledBackground,
    surfaceContainer = OledCard,
    surfaceContainerHigh = OledMuted,
    surfaceContainerHighest = OledMuted
)

private val XAuroraMaterialScheme = darkColorScheme(
    primary = AuroraPrimary,
    onPrimary = AuroraPrimaryForeground,
    primaryContainer = AuroraMuted,
    onPrimaryContainer = AuroraForeground,
    secondary = AuroraSecondary,
    onSecondary = AuroraSecondaryForeground,
    secondaryContainer = AuroraMuted,
    onSecondaryContainer = AuroraForeground,
    background = AuroraBackground,
    onBackground = AuroraForeground,
    surface = AuroraSheet,
    onSurface = AuroraForeground,
    surfaceVariant = AuroraMuted,
    onSurfaceVariant = AuroraMutedForeground,
    outline = AuroraInputBorder,
    outlineVariant = AuroraBorder,
    error = AuroraDestructive,
    onError = AuroraDestructiveForeground,
    errorContainer = AuroraDestructiveMuted,
    onErrorContainer = AuroraDestructive,
    surfaceContainerLowest = AuroraBackground,
    surfaceContainerLow = AuroraBackground,
    surfaceContainer = AuroraSheet,
    surfaceContainerHigh = AuroraMuted,
    surfaceContainerHighest = AuroraMuted
)

val XShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(12.dp),
    extraLarge = RoundedCornerShape(16.dp)
)

object XTheme {
    val colors: XColors
        @Composable
        @ReadOnlyComposable
        get() = LocalXColors.current
}

/**
 * Full-screen ambient backdrop for xTrack themes:
 * - Light/Dark: clean solid neutral canvas
 * - Glass: Apple iOS Liquid Glass luminous sky/pearl/aqua ambient backdrop so frosted cards shine
 * - Gradient: sleek minimal obsidian-to-midnight-slate backdrop with subtle top sheen
 */
@Composable
fun XThemeBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val colors = XTheme.colors
    Box(modifier = modifier.fillMaxSize()) {
        when {
            colors.isGlass -> {
                Spacer(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawWithCache {
                            val baseBrush = Brush.linearGradient(
                                colors = listOf(
                                    Color(0xFF040814),
                                    Color(0xFF0A1931),
                                    Color(0xFF0C2240),
                                    Color(0xFF050B18)
                                ),
                                start = Offset.Zero,
                                end = Offset(size.width, size.height)
                            )
                            val c1 = Offset(size.width * 0.16f, size.height * 0.12f)
                            val r1 = size.width * 0.85f
                            val b1 = Brush.radialGradient(
                                colors = listOf(Color(0x9E2563EB), Color(0x470EA5E9), Color.Transparent),
                                center = c1,
                                radius = r1.coerceAtLeast(1f)
                            )
                            val c2 = Offset(size.width * 0.92f, size.height * 0.44f)
                            val r2 = size.width * 0.78f
                            val b2 = Brush.radialGradient(
                                colors = listOf(Color(0x8A06B6D4), Color(0x3814B8A6), Color.Transparent),
                                center = c2,
                                radius = r2.coerceAtLeast(1f)
                            )
                            val c3 = Offset(size.width * 0.18f, size.height * 0.82f)
                            val r3 = size.width * 0.82f
                            val b3 = Brush.radialGradient(
                                colors = listOf(Color(0x7A4F46E5), Color(0x2E38BDF8), Color.Transparent),
                                center = c3,
                                radius = r3.coerceAtLeast(1f)
                            )
                            onDrawBehind {
                                drawRect(brush = baseBrush)
                                drawCircle(brush = b1, radius = r1, center = c1)
                                drawCircle(brush = b2, radius = r2, center = c2)
                                drawCircle(brush = b3, radius = r3, center = c3)
                            }
                        }
                )
            }
            colors.isGradient -> {
                Spacer(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawWithCache {
                            val baseBrush = Brush.linearGradient(
                                colors = listOf(
                                    Color(0xFF060913),
                                    Color(0xFF0E172A),
                                    Color(0xFF111C33),
                                    Color(0xFF080D18)
                                ),
                                start = Offset.Zero,
                                end = Offset(size.width * 0.85f, size.height)
                            )
                            val c1 = Offset(size.width * 0.86f, size.height * 0.08f)
                            val r1 = size.width * 0.75f
                            val b1 = Brush.radialGradient(
                                colors = listOf(Color(0x3638BDF8), Color.Transparent),
                                center = c1,
                                radius = r1.coerceAtLeast(1f)
                            )
                            val c2 = Offset(size.width * 0.12f, size.height * 0.78f)
                            val r2 = size.width * 0.70f
                            val b2 = Brush.radialGradient(
                                colors = listOf(Color(0x2E6366F1), Color.Transparent),
                                center = c2,
                                radius = r2.coerceAtLeast(1f)
                            )
                            onDrawBehind {
                                drawRect(brush = baseBrush)
                                drawCircle(brush = b1, radius = r1, center = c1)
                                drawCircle(brush = b2, radius = r2, center = c2)
                            }
                        }
                )
            }
            colors.isAurora -> {
                Spacer(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawWithCache {
                            val baseBrush = Brush.linearGradient(
                                colors = listOf(
                                    Color(0xFF080512),
                                    Color(0xFF120A24),
                                    Color(0xFF160B29),
                                    Color(0xFF0A0614)
                                ),
                                start = Offset.Zero,
                                end = Offset(size.width, size.height)
                            )
                            val c1 = Offset(size.width * 0.14f, size.height * 0.10f)
                            val r1 = size.width * 0.85f
                            val b1 = Brush.radialGradient(
                                colors = listOf(Color(0x668B5CF6), Color(0x26C084FC), Color.Transparent),
                                center = c1,
                                radius = r1.coerceAtLeast(1f)
                            )
                            val c2 = Offset(size.width * 0.90f, size.height * 0.42f)
                            val r2 = size.width * 0.78f
                            val b2 = Brush.radialGradient(
                                colors = listOf(Color(0x52EC4899), Color(0x24F472B6), Color.Transparent),
                                center = c2,
                                radius = r2.coerceAtLeast(1f)
                            )
                            val c3 = Offset(size.width * 0.18f, size.height * 0.85f)
                            val r3 = size.width * 0.76f
                            val b3 = Brush.radialGradient(
                                colors = listOf(Color(0x42F59E0B), Color(0x1FFBBF24), Color.Transparent),
                                center = c3,
                                radius = r3.coerceAtLeast(1f)
                            )
                            onDrawBehind {
                                drawRect(brush = baseBrush)
                                drawCircle(brush = b1, radius = r1, center = c1)
                                drawCircle(brush = b2, radius = r2, center = c2)
                                drawCircle(brush = b3, radius = r3, center = c3)
                            }
                        }
                )
            }
            else -> {
                Box(modifier = Modifier.fillMaxSize().background(colors.background))
            }
        }
        content()
    }
}

@Composable
fun XTrackTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    appFont: AppFont = AppFont.MACBOOK,
    appFontSize: AppFontSize = AppFontSize.M,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val xColors = when (themeMode) {
        ThemeMode.SYSTEM -> if (systemDark) DarkXColors else LightXColors
        ThemeMode.LIGHT -> LightXColors
        ThemeMode.DARK -> DarkXColors
        ThemeMode.GLASS -> GlassXColors
        ThemeMode.GRADIENT -> GradientXColors
        ThemeMode.OLED -> OledXColors
        ThemeMode.AURORA -> AuroraXColors
    }
    val materialScheme = when (themeMode) {
        ThemeMode.SYSTEM -> if (systemDark) XDarkMaterialScheme else XLightMaterialScheme
        ThemeMode.LIGHT -> XLightMaterialScheme
        ThemeMode.DARK -> XDarkMaterialScheme
        ThemeMode.GLASS -> XGlassMaterialScheme
        ThemeMode.GRADIENT -> XGradientMaterialScheme
        ThemeMode.OLED -> XOledMaterialScheme
        ThemeMode.AURORA -> XAuroraMaterialScheme
    }
    val typography = remember(appFont, appFontSize) { typographyFor(appFont, appFontSize) }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !xColors.isDark
            controller.isAppearanceLightNavigationBars = !xColors.isDark
        }
    }

    CompositionLocalProvider(LocalXColors provides xColors) {
        MaterialTheme(
            colorScheme = materialScheme,
            typography = typography,
            shapes = XShapes,
            content = content
        )
    }
}
