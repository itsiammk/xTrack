package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Font-responsive 4dp-aligned spacing, sizing, elevation, opacity, and motion tokens
 * so changing Font Style or Font Size adapts the entire app's proportions smoothly.
 */
@Immutable
data class XDimens(
    val scale: Float,
    val widthFactor: Float,
    val screenHorizontalPad: Dp,
    val screenTopPad: Dp,
    val screenBottomPad: Dp,
    val sectionSpacing: Dp,
    val itemSpacing: Dp,
    val tightSpacing: Dp,
    val cardPadding: Dp,
    val cardPaddingLg: Dp,
    val sheetHorizontalPad: Dp,
    val sheetBottomPad: Dp,
    val cardRadius: Dp,
    val cardRadiusLg: Dp,
    val controlRadius: Dp,
    val chipRadius: Dp,
    val tabPillMinHeight: Dp,
    val tabVerticalPad: Dp,
    val tabTrackHeight: Dp,
    val chipMinHeight: Dp,
    val chipHorizontalPad: Dp,
    val chipVerticalPad: Dp,
    val buttonHeightMd: Dp,
    val buttonHeightLg: Dp,
    val buttonHorizontalPadSm: Dp,
    val buttonVerticalPadSm: Dp,
    val buttonHorizontalPadMd: Dp,
    val buttonVerticalPadMd: Dp,
    val buttonHorizontalPadLg: Dp,
    val buttonVerticalPadLg: Dp,
    val inputHorizontalPad: Dp,
    val inputTextVerticalPad: Dp,
    val selectVerticalPad: Dp,
    val textareaMinHeight: Dp,
    val iconXs: Dp,
    val iconSm: Dp,
    val iconMd: Dp,
    val iconLg: Dp,
    val headerLogoSize: Dp,
    val headerActionBoxSize: Dp,
    val avatarSize: Dp,
    val navBarHeight: Dp,
    val navRailWidth: Dp,
    val fabSize: Dp,
    val minTouchTarget: Dp,
    val elevationNone: Dp,
    val elevationSm: Dp,
    val elevationMd: Dp,
    val disabledAlpha: Float,
    val mutedAlpha: Float,
    val animFastMs: Int,
    val animNormalMs: Int,
    val animSlowMs: Int,
    val sparklineWidth: Dp,
    val sparklineHeight: Dp,
    val maxContentWidth: Dp
)

private fun scaledDp(base: Float, scale: Float, min: Float = 2f): Dp =
    (base * scale).coerceAtLeast(min).dp

fun xDimensFor(
    appFont: AppFont = AppFont.MACBOOK,
    fontSize: AppFontSize = AppFontSize.M
): XDimens {
    val s = fontSize.uiScale
    val widthFactor = when (appFont) {
        AppFont.MACBOOK -> 1.0f
        AppFont.UBUNTU -> 1.02f
        AppFont.CONSOLE -> 1.05f
        AppFont.CLASSIC -> 1.0f
        AppFont.ELEGANT -> 1.01f
    }
    val radiusDelta = when (appFont) {
        AppFont.MACBOOK -> 0f
        AppFont.UBUNTU -> 1f
        AppFont.CONSOLE -> -2f
        AppFont.CLASSIC -> -1f
        AppFont.ELEGANT -> 2f
    }

    val tabPillHeight = (28f * s).coerceIn(24f, 38f)
    val cardR = ((16f + radiusDelta) * (0.94f + 0.06f * s)).coerceIn(12f, 20f)
    val cardRLg = ((20f + radiusDelta) * (0.94f + 0.06f * s)).coerceIn(16f, 24f)
    val ctrlR = ((12f + radiusDelta * 0.5f) * (0.94f + 0.06f * s)).coerceIn(8f, 16f)
    val chipR = ((12f + radiusDelta * 0.5f) * (0.94f + 0.06f * s)).coerceIn(8f, 16f)

    return XDimens(
        scale = s,
        widthFactor = widthFactor,
        screenHorizontalPad = scaledDp(16f, s * widthFactor, min = 12f),
        screenTopPad = scaledDp(12f, s, min = 8f),
        // Reserves clearance for the 54dp FAB + 16dp bottom margin + breathing room so last rows are never obstructed.
        screenBottomPad = scaledDp(100f, s, min = 92f),
        sectionSpacing = scaledDp(20f, s, min = 16f),
        itemSpacing = scaledDp(8f, s, min = 6f),
        tightSpacing = scaledDp(4f, s, min = 2f),
        cardPadding = scaledDp(16f, s, min = 12f),
        cardPaddingLg = scaledDp(16f, s, min = 12f),
        sheetHorizontalPad = scaledDp(16f, s, min = 12f),
        sheetBottomPad = scaledDp(16f, s, min = 12f),
        cardRadius = cardR.dp,
        cardRadiusLg = cardRLg.dp,
        controlRadius = ctrlR.dp,
        chipRadius = chipR.dp,
        tabPillMinHeight = tabPillHeight.dp,
        tabVerticalPad = (4f * s).coerceIn(2.5f, 7f).dp,
        tabTrackHeight = (tabPillHeight + 8f).dp,
        chipMinHeight = (36f * s).coerceIn(32f, 44f).dp,
        chipHorizontalPad = (12f * s * widthFactor).coerceIn(8f, 16f).dp,
        chipVerticalPad = (6f * s).coerceIn(4f, 10f).dp,
        buttonHeightMd = (48f * s).coerceAtLeast(48f).dp,
        buttonHeightLg = (52f * s).coerceAtLeast(48f).dp,
        buttonHorizontalPadSm = (12f * s * widthFactor).coerceIn(10f, 16f).dp,
        buttonVerticalPadSm = (6f * s).coerceIn(4f, 10f).dp,
        buttonHorizontalPadMd = (16f * s * widthFactor).coerceIn(12f, 22f).dp,
        buttonVerticalPadMd = (8f * s).coerceIn(6f, 12f).dp,
        buttonHorizontalPadLg = (20f * s * widthFactor).coerceIn(16f, 26f).dp,
        buttonVerticalPadLg = (12f * s).coerceIn(8f, 14f).dp,
        inputHorizontalPad = (12f * s * widthFactor).coerceIn(10f, 16f).dp,
        inputTextVerticalPad = (6f * s).coerceIn(4f, 10f).dp,
        selectVerticalPad = (8f * s).coerceIn(6f, 12f).dp,
        textareaMinHeight = (56f * s).coerceIn(48f, 72f).dp,
        iconXs = (14f * s).coerceIn(12f, 18f).dp,
        iconSm = (16f * s).coerceIn(14f, 20f).dp,
        iconMd = (20f * s).coerceIn(18f, 24f).dp,
        iconLg = (24f * s).coerceIn(20f, 28f).dp,
        headerLogoSize = (36f * s).coerceIn(32f, 44f).dp,
        headerActionBoxSize = (36f * s).coerceIn(32f, 44f).dp,
        avatarSize = (36f * s).coerceIn(32f, 44f).dp,
        navBarHeight = (56f * s).coerceIn(48f, 68f).dp,
        navRailWidth = (86f * s * widthFactor).coerceIn(76f, 104f).dp,
        fabSize = (54f * s).coerceIn(48f, 62f).dp,
        minTouchTarget = 48.dp,
        elevationNone = 0.dp,
        elevationSm = 2.dp,
        elevationMd = 6.dp,
        disabledAlpha = 0.45f,
        mutedAlpha = 0.72f,
        animFastMs = 150,
        animNormalMs = 200,
        animSlowMs = 250,
        sparklineWidth = (88f * s).coerceIn(72f, 108f).dp,
        sparklineHeight = (24f * s).coerceIn(18f, 30f).dp,
        maxContentWidth = (840f * (0.94f + 0.06f * s)).dp
    )
}

val DefaultXDimens: XDimens = xDimensFor(AppFont.MACBOOK, AppFontSize.M)
