package com.example.ui.theme

import android.app.Activity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

val LocalXColors = staticCompositionLocalOf { LightXColors }
val LocalXDimens = staticCompositionLocalOf { DefaultXDimens }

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

private fun buildFlatMaterialScheme(c: XColors): ColorScheme =
    if (c.isDark) {
        darkColorScheme(
            primary = c.primary,
            onPrimary = c.primaryForeground,
            primaryContainer = c.muted,
            onPrimaryContainer = c.foreground,
            secondary = c.accent,
            onSecondary = c.primaryForeground,
            secondaryContainer = c.secondary,
            onSecondaryContainer = c.secondaryForeground,
            background = c.background,
            onBackground = c.foreground,
            surface = c.card,
            onSurface = c.foreground,
            surfaceVariant = c.muted,
            onSurfaceVariant = c.mutedForeground,
            outline = c.border,
            outlineVariant = c.border,
            error = c.destructive,
            onError = c.destructiveForeground,
            errorContainer = c.destructiveMuted,
            onErrorContainer = c.destructive,
            surfaceContainerLowest = c.background,
            surfaceContainerLow = c.background,
            surfaceContainer = c.card,
            surfaceContainerHigh = c.muted,
            surfaceContainerHighest = c.muted
        )
    } else {
        lightColorScheme(
            primary = c.primary,
            onPrimary = c.primaryForeground,
            primaryContainer = c.muted,
            onPrimaryContainer = c.foreground,
            secondary = c.accent,
            onSecondary = c.primaryForeground,
            secondaryContainer = c.secondary,
            onSecondaryContainer = c.secondaryForeground,
            background = c.background,
            onBackground = c.foreground,
            surface = c.card,
            onSurface = c.foreground,
            surfaceVariant = c.muted,
            onSurfaceVariant = c.mutedForeground,
            outline = c.border,
            outlineVariant = c.border,
            error = c.destructive,
            onError = c.destructiveForeground,
            errorContainer = c.destructiveMuted,
            onErrorContainer = c.destructive,
            surfaceContainerLowest = c.background,
            surfaceContainerLow = c.background,
            surfaceContainer = c.card,
            surfaceContainerHigh = c.muted,
            surfaceContainerHighest = c.muted
        )
    }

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

    val dimens: XDimens
        @Composable
        @ReadOnlyComposable
        get() = LocalXDimens.current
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
            colors.subtleBackdropGradient -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(colors.background, colors.card)
                            )
                        )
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
private fun rememberAnimatedXColors(target: XColors): XColors {
    val spec = remember { tween<Color>(durationMillis = 180) }
    val background by animateColorAsState(target.background, spec, label = "theme_bg")
    val foreground by animateColorAsState(target.foreground, spec, label = "theme_fg")
    val card by animateColorAsState(target.card, spec, label = "theme_card")
    val border by animateColorAsState(target.border, spec, label = "theme_border")
    val input by animateColorAsState(target.input, spec, label = "theme_input")
    val muted by animateColorAsState(target.muted, spec, label = "theme_muted")
    val mutedForeground by animateColorAsState(target.mutedForeground, spec, label = "theme_muted_fg")
    val primary by animateColorAsState(target.primary, spec, label = "theme_primary")
    val primaryForeground by animateColorAsState(target.primaryForeground, spec, label = "theme_primary_fg")
    val secondary by animateColorAsState(target.secondary, spec, label = "theme_secondary")
    val secondaryForeground by animateColorAsState(target.secondaryForeground, spec, label = "theme_secondary_fg")
    val accent by animateColorAsState(target.accent, spec, label = "theme_accent")
    val destructive by animateColorAsState(target.destructive, spec, label = "theme_destructive")
    val destructiveForeground by animateColorAsState(target.destructiveForeground, spec, label = "theme_destructive_fg")
    val destructiveMuted by animateColorAsState(target.destructiveMuted, spec, label = "theme_destructive_muted")
    val ring by animateColorAsState(target.ring, spec, label = "theme_ring")
    val success by animateColorAsState(target.success, spec, label = "theme_success")
    val successMuted by animateColorAsState(target.successMuted, spec, label = "theme_success_muted")
    val warning by animateColorAsState(target.warning, spec, label = "theme_warning")
    val warningMuted by animateColorAsState(target.warningMuted, spec, label = "theme_warning_muted")
    val sheetBackground by animateColorAsState(target.sheetBackground, spec, label = "theme_sheet_bg")
    val navBarBackground by animateColorAsState(target.navBarBackground, spec, label = "theme_nav_bg")
    val inputBackground by animateColorAsState(target.inputBackground, spec, label = "theme_input_bg")

    return target.copy(
        background = background,
        foreground = foreground,
        card = card,
        border = border,
        input = input,
        muted = muted,
        mutedForeground = mutedForeground,
        primary = primary,
        primaryForeground = primaryForeground,
        secondary = secondary,
        secondaryForeground = secondaryForeground,
        accent = accent,
        destructive = destructive,
        destructiveForeground = destructiveForeground,
        destructiveMuted = destructiveMuted,
        ring = ring,
        success = success,
        successMuted = successMuted,
        warning = warning,
        warningMuted = warningMuted,
        sheetBackground = sheetBackground,
        navBarBackground = navBarBackground,
        inputBackground = inputBackground
    )
}

@Suppress("DEPRECATION")
@Composable
fun XTrackTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    appColorTheme: AppColorTheme = AppColorTheme.DEFAULT,
    colorThemeMode: ColorThemeMode = ColorThemeMode.SYSTEM,
    appFont: AppFont = AppFont.MACBOOK,
    appFontSize: AppFontSize = AppFontSize.M,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val resolvedColorDark = when (colorThemeMode) {
        ColorThemeMode.LIGHT -> false
        ColorThemeMode.DARK -> true
        ColorThemeMode.SYSTEM -> systemDark
    }
    val customPalette = remember(appColorTheme, resolvedColorDark) {
        resolveColorThemeXColors(appColorTheme, resolvedColorDark)
    }

    val targetXColors = customPalette ?: when (themeMode) {
        ThemeMode.SYSTEM -> if (systemDark) DarkXColors else LightXColors
        ThemeMode.LIGHT -> LightXColors
        ThemeMode.DARK -> DarkXColors
        ThemeMode.GLASS -> GlassXColors
        ThemeMode.GRADIENT -> GradientXColors
        ThemeMode.OLED -> OledXColors
        ThemeMode.AURORA -> AuroraXColors
    }
    val xColors = rememberAnimatedXColors(targetXColors)
    val materialScheme = remember(targetXColors, appColorTheme, themeMode, systemDark) {
        if (customPalette != null) {
            buildFlatMaterialScheme(customPalette)
        } else {
            when (themeMode) {
                ThemeMode.SYSTEM -> if (systemDark) XDarkMaterialScheme else XLightMaterialScheme
                ThemeMode.LIGHT -> XLightMaterialScheme
                ThemeMode.DARK -> XDarkMaterialScheme
                ThemeMode.GLASS -> XGlassMaterialScheme
                ThemeMode.GRADIENT -> XGradientMaterialScheme
                ThemeMode.OLED -> XOledMaterialScheme
                ThemeMode.AURORA -> XAuroraMaterialScheme
            }
        }
    }
    val typography = remember(appFont, appFontSize) { typographyFor(appFont, appFontSize) }
    val dimens = remember(appFont, appFontSize) { xDimensFor(appFont, appFontSize) }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val barColor = targetXColors.background.toArgb()
            window.statusBarColor = barColor
            window.navigationBarColor = barColor
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !targetXColors.isDark
            controller.isAppearanceLightNavigationBars = !targetXColors.isDark
        }
    }

    CompositionLocalProvider(
        LocalXColors provides xColors,
        LocalXDimens provides dimens
    ) {
        MaterialTheme(
            colorScheme = materialScheme,
            typography = typography,
            shapes = XShapes,
            content = content
        )
    }
}
