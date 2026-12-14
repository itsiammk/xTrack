package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
    GRADIENT("Gradient", "Sleek minimal midnight slate gradient")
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
                Canvas(modifier = Modifier.fillMaxSize()) {
                    // Deep Apple wallpaper-grade midnight oceanic obsidian base
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color(0xFF040814),
                                Color(0xFF0A1931),
                                Color(0xFF0C2240),
                                Color(0xFF050B18)
                            ),
                            start = Offset(0f, 0f),
                            end = Offset(size.width, size.height)
                        )
                    )
                    // Luminous sapphire-blue prism light behind top glass panels
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0x9E2563EB), Color(0x470EA5E9), Color.Transparent),
                            center = Offset(size.width * 0.16f, size.height * 0.12f),
                            radius = size.width * 0.85f
                        ),
                        radius = size.width * 0.85f,
                        center = Offset(size.width * 0.16f, size.height * 0.12f)
                    )
                    // Silky aurora cyan-teal refraction mid-right
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0x8A06B6D4), Color(0x3814B8A6), Color.Transparent),
                            center = Offset(size.width * 0.92f, size.height * 0.44f),
                            radius = size.width * 0.78f
                        ),
                        radius = size.width * 0.78f,
                        center = Offset(size.width * 0.92f, size.height * 0.44f)
                    )
                    // Deep royal indigo prism glow lower-left
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0x7A4F46E5), Color(0x2E38BDF8), Color.Transparent),
                            center = Offset(size.width * 0.18f, size.height * 0.82f),
                            radius = size.width * 0.82f
                        ),
                        radius = size.width * 0.82f,
                        center = Offset(size.width * 0.18f, size.height * 0.82f)
                    )
                }
            }
            colors.isGradient -> {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color(0xFF060913),
                                Color(0xFF0E172A),
                                Color(0xFF111C33),
                                Color(0xFF080D18)
                            ),
                            start = Offset(0f, 0f),
                            end = Offset(size.width * 0.85f, size.height)
                        )
                    )
                    // Ultra-minimal architectural top-right slate-cyan glow
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0x3638BDF8), Color.Transparent),
                            center = Offset(size.width * 0.86f, size.height * 0.08f),
                            radius = size.width * 0.75f
                        ),
                        radius = size.width * 0.75f,
                        center = Offset(size.width * 0.86f, size.height * 0.08f)
                    )
                    // Subtle deep indigo counter-balance lower-left
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0x2E6366F1), Color.Transparent),
                            center = Offset(size.width * 0.12f, size.height * 0.78f),
                            radius = size.width * 0.70f
                        ),
                        radius = size.width * 0.70f,
                        center = Offset(size.width * 0.12f, size.height * 0.78f)
                    )
                }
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
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val xColors = when (themeMode) {
        ThemeMode.SYSTEM -> if (systemDark) DarkXColors else LightXColors
        ThemeMode.LIGHT -> LightXColors
        ThemeMode.DARK -> DarkXColors
        ThemeMode.GLASS -> GlassXColors
        ThemeMode.GRADIENT -> GradientXColors
    }
    val materialScheme = when (themeMode) {
        ThemeMode.SYSTEM -> if (systemDark) XDarkMaterialScheme else XLightMaterialScheme
        ThemeMode.LIGHT -> XLightMaterialScheme
        ThemeMode.DARK -> XDarkMaterialScheme
        ThemeMode.GLASS -> XGlassMaterialScheme
        ThemeMode.GRADIENT -> XGradientMaterialScheme
    }
    val typography = remember(appFont) { typographyFor(appFont) }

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
