package com.example.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.R

enum class AppFont(
    val label: String,
    val subtitle: String,
    val sample: String
) {
    MACBOOK("MacBook", "Clean Apple-style UI sans (Inter)", "₹12,450 · Crisp & modern"),
    UBUNTU("Ubuntu", "Warm humanist Linux sans (Ubuntu)", "₹12,450 · Smooth & clear"),
    CONSOLE("Console", "Monospace terminal style (JetBrains Mono)", "₹12,450 · Code & data"),
    CLASSIC("Classic", "Timeless editorial serif (Lora)", "₹12,450 · Refined serif"),
    ELEGANT("Elegant", "Sculpted geometric beauty (Outfit)", "₹12,450 · Soft & stylish")
}

enum class AppFontSize(
    val label: String,
    val subtitle: String,
    val scale: Float,
    val uiScale: Float
) {
    XS("XS", "Compact & dense", 0.85f, 0.84f),
    S("S", "Slightly smaller", 0.93f, 0.92f),
    M("M", "Standard balanced", 1.0f, 1.0f),
    L("L", "Larger & easier to read", 1.12f, 1.14f)
}

/**
 * Bundled TTF files are static single-weight fonts (no `fvar` axis table).
 * Registering only FontWeight.Normal lets Compose/Android synthesize true
 * Medium/SemiBold/Bold weights cleanly instead of suppressing faux bold.
 */
private fun singleFileFontFamily(resId: Int): FontFamily = FontFamily(
    Font(resId, FontWeight.Normal)
)

val InterFontFamily = singleFileFontFamily(R.font.inter)
val UbuntuFontFamily = singleFileFontFamily(R.font.ubuntu)
val ConsoleFontFamily = singleFileFontFamily(R.font.jetbrains_mono)
val ClassicFontFamily = singleFileFontFamily(R.font.lora)
val ElegantFontFamily = singleFileFontFamily(R.font.outfit)

fun fontFamilyFor(appFont: AppFont): FontFamily = when (appFont) {
    AppFont.MACBOOK -> InterFontFamily
    AppFont.UBUNTU -> UbuntuFontFamily
    AppFont.CONSOLE -> ConsoleFontFamily
    AppFont.CLASSIC -> ClassicFontFamily
    AppFont.ELEGANT -> ElegantFontFamily
}

/** Keeps tabular numerals without overriding the user's selected FontFamily when merged. */
val TabularNumberStyle = TextStyle(
    fontFeatureSettings = "tnum"
)

private val CompactPlatformStyle = PlatformTextStyle(includeFontPadding = false)

fun typographyFor(appFont: AppFont, fontSize: AppFontSize = AppFontSize.M): Typography {
    val family = fontFamilyFor(appFont)
    val isMono = appFont == AppFont.CONSOLE
    val sizeScale = fontSize.scale
    val scale = (if (isMono) 0.94f else 1f) * sizeScale
    val tightTracking = if (isMono) (-0.2).sp else (-0.4).sp
    val mediumTracking = if (isMono) (-0.1).sp else (-0.3).sp

    return Typography(
        displaySmall = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Bold,
            fontSynthesis = FontSynthesis.All,
            fontSize = (34f * scale).sp,
            lineHeight = (40f * sizeScale).sp,
            letterSpacing = if (isMono) (-0.4).sp else (-0.8).sp,
            fontFeatureSettings = "tnum",
            platformStyle = CompactPlatformStyle
        ),
        headlineLarge = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.SemiBold,
            fontSynthesis = FontSynthesis.All,
            fontSize = (24f * scale).sp,
            lineHeight = (32f * sizeScale).sp,
            letterSpacing = tightTracking,
            fontFeatureSettings = "tnum",
            platformStyle = CompactPlatformStyle
        ),
        titleLarge = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.SemiBold,
            fontSynthesis = FontSynthesis.All,
            fontSize = (20f * scale).sp,
            lineHeight = (28f * sizeScale).sp,
            letterSpacing = mediumTracking,
            platformStyle = CompactPlatformStyle
        ),
        titleMedium = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.SemiBold,
            fontSynthesis = FontSynthesis.All,
            fontSize = (16f * scale).sp,
            lineHeight = (24f * sizeScale).sp,
            letterSpacing = (-0.15).sp,
            platformStyle = CompactPlatformStyle
        ),
        titleSmall = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.SemiBold,
            fontSynthesis = FontSynthesis.All,
            fontSize = (15f * scale).sp,
            lineHeight = (20f * sizeScale).sp,
            platformStyle = CompactPlatformStyle
        ),
        bodyLarge = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Normal,
            fontSynthesis = FontSynthesis.All,
            fontSize = (15f * scale).sp,
            lineHeight = (22f * sizeScale).sp,
            platformStyle = CompactPlatformStyle
        ),
        bodyMedium = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Normal,
            fontSynthesis = FontSynthesis.All,
            fontSize = (14f * scale).sp,
            lineHeight = (20f * sizeScale).sp,
            platformStyle = CompactPlatformStyle
        ),
        bodySmall = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Normal,
            fontSynthesis = FontSynthesis.All,
            fontSize = (13f * scale).sp,
            lineHeight = (18f * sizeScale).sp,
            platformStyle = CompactPlatformStyle
        ),
        labelLarge = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Medium,
            fontSynthesis = FontSynthesis.All,
            fontSize = (14f * scale).sp,
            lineHeight = (20f * sizeScale).sp,
            platformStyle = CompactPlatformStyle
        ),
        labelMedium = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Medium,
            fontSynthesis = FontSynthesis.All,
            fontSize = (12f * scale).sp,
            lineHeight = (16f * sizeScale).sp,
            platformStyle = CompactPlatformStyle
        ),
        labelSmall = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Medium,
            fontSynthesis = FontSynthesis.All,
            fontSize = (12f * scale).coerceAtLeast(11f).sp,
            lineHeight = (16f * sizeScale).sp,
            platformStyle = CompactPlatformStyle
        )
    )
}

val XTypography: Typography = typographyFor(AppFont.MACBOOK, AppFontSize.M)
