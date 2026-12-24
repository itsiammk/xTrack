package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Font-responsive spacing, sizing, and shape radii so changing Font Style or Font Size
 * adapts the entire app's proportions — not just text glyph size.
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
    val controlRadius: Dp,
    val chipRadius: Dp,
    val tabPillMinHeight: Dp,
    val tabVerticalPad: Dp,
    val tabTrackHeight: Dp,
    val chipMinHeight: Dp,
    val chipHorizontalPad: Dp,
    val chipVerticalPad: Dp,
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

    val tabPillHeight = (28f * s).coerceIn(22f, 38f)
    val cardR = ((12f + radiusDelta) * (0.94f + 0.06f * s)).coerceIn(8f, 18f)
    val ctrlR = ((8f + radiusDelta * 0.5f) * (0.94f + 0.06f * s)).coerceIn(5f, 12f)
    val chipR = ((10f + radiusDelta * 0.5f) * (0.94f + 0.06f * s)).coerceIn(6f, 14f)

    return XDimens(
        scale = s,
        widthFactor = widthFactor,
        screenHorizontalPad = scaledDp(16f, s * widthFactor, min = 10f),
        screenTopPad = scaledDp(10f, s, min = 6f),
        screenBottomPad = scaledDp(84f, s, min = 72f),
        sectionSpacing = scaledDp(14f, s, min = 10f),
        itemSpacing = scaledDp(10f, s, min = 6f),
        tightSpacing = scaledDp(4f, s, min = 2f),
        cardPadding = scaledDp(14f, s, min = 10f),
        cardPaddingLg = scaledDp(16f, s, min = 12f),
        sheetHorizontalPad = scaledDp(16f, s, min = 12f),
        sheetBottomPad = scaledDp(14f, s, min = 10f),
        cardRadius = cardR.dp,
        controlRadius = ctrlR.dp,
        chipRadius = chipR.dp,
        tabPillMinHeight = tabPillHeight.dp,
        tabVerticalPad = (4f * s).coerceIn(2.5f, 7f).dp,
        tabTrackHeight = (tabPillHeight + 6f).dp,
        chipMinHeight = (34f * s).coerceIn(28f, 44f).dp,
        chipHorizontalPad = (11f * s * widthFactor).coerceIn(8f, 16f).dp,
        chipVerticalPad = (5.5f * s).coerceIn(3.5f, 9f).dp,
        buttonHorizontalPadSm = (12f * s * widthFactor).coerceIn(9f, 16f).dp,
        buttonVerticalPadSm = (6f * s).coerceIn(4f, 10f).dp,
        buttonHorizontalPadMd = (16f * s * widthFactor).coerceIn(12f, 22f).dp,
        buttonVerticalPadMd = (8f * s).coerceIn(5f, 12f).dp,
        buttonHorizontalPadLg = (20f * s * widthFactor).coerceIn(15f, 26f).dp,
        buttonVerticalPadLg = (10f * s).coerceIn(7f, 14f).dp,
        inputHorizontalPad = (12f * s * widthFactor).coerceIn(9f, 16f).dp,
        inputTextVerticalPad = (5f * s).coerceIn(3f, 8f).dp,
        selectVerticalPad = (7f * s).coerceIn(4.5f, 11f).dp,
        textareaMinHeight = (54f * s).coerceIn(44f, 70f).dp,
        iconXs = (14f * s).coerceIn(12f, 18f).dp,
        iconSm = (16f * s).coerceIn(13f, 20f).dp,
        iconMd = (19f * s).coerceIn(16f, 24f).dp,
        iconLg = (22f * s).coerceIn(18f, 28f).dp,
        headerLogoSize = (36f * s).coerceIn(30f, 44f).dp,
        headerActionBoxSize = (40f * s).coerceIn(34f, 46f).dp,
        avatarSize = (34f * s).coerceIn(28f, 42f).dp,
        navBarHeight = (56f * s).coerceIn(50f, 66f).dp,
        navRailWidth = (86f * s * widthFactor).coerceIn(74f, 102f).dp,
        fabSize = (54f * s).coerceIn(48f, 62f).dp,
        sparklineWidth = (88f * s).coerceIn(72f, 108f).dp,
        sparklineHeight = (24f * s).coerceIn(18f, 30f).dp,
        maxContentWidth = (840f * (0.94f + 0.06f * s)).dp
    )
}

val DefaultXDimens: XDimens = xDimensFor(AppFont.MACBOOK, AppFontSize.M)
