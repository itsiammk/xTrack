package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.ui.theme.XTheme

enum class XButtonVariant { Default, Secondary, Tonal, Outline, Ghost, Text, Destructive }
enum class XButtonSize { Sm, Md, Lg, Icon }

@Composable
fun XButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: XButtonVariant = XButtonVariant.Default,
    size: XButtonSize = XButtonSize.Md,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit
) {
    val colors = XTheme.colors
    val dimens = XTheme.dimens
    val reducedMotion = rememberReducedMotion()
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val baseBg = when (variant) {
        XButtonVariant.Default -> colors.primary
        XButtonVariant.Secondary -> colors.secondary
        XButtonVariant.Tonal -> colors.primary.copy(alpha = 0.14f)
        XButtonVariant.Outline -> colors.inputBackground
        XButtonVariant.Ghost, XButtonVariant.Text -> Color.Transparent
        XButtonVariant.Destructive -> colors.destructive
    }
    val pressedBg = when (variant) {
        XButtonVariant.Default -> colors.primary.copy(alpha = 0.86f)
        XButtonVariant.Secondary -> colors.muted.copy(alpha = 0.72f)
        XButtonVariant.Tonal -> colors.primary.copy(alpha = 0.24f)
        XButtonVariant.Outline -> colors.muted
        XButtonVariant.Ghost -> colors.muted
        XButtonVariant.Text -> colors.primary.copy(alpha = 0.10f)
        XButtonVariant.Destructive -> colors.destructive.copy(alpha = 0.86f)
    }
    val fg = when (variant) {
        XButtonVariant.Default -> colors.primaryForeground
        XButtonVariant.Secondary -> colors.secondaryForeground
        XButtonVariant.Tonal -> colors.primary
        XButtonVariant.Outline -> colors.foreground
        XButtonVariant.Ghost -> colors.foreground
        XButtonVariant.Text -> colors.primary
        XButtonVariant.Destructive -> colors.destructiveForeground
    }
    val borderStroke = when (variant) {
        XButtonVariant.Outline -> BorderStroke(0.75.dp, colors.border.copy(alpha = 0.85f))
        else -> null
    }

    val bg by animateColorAsState(
        targetValue = if (pressed && enabled) pressedBg else baseBg,
        animationSpec = tween(if (reducedMotion) 0 else dimens.animFastMs),
        label = "xbutton_bg"
    )
    val pressScale by animateFloatAsState(
        targetValue = if (!reducedMotion && pressed && enabled) 0.97f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 520f),
        label = "xbutton_scale"
    )

    val shape = RoundedCornerShape(dimens.controlRadius)
    val contentPadding = when (size) {
        XButtonSize.Sm -> PaddingValues(horizontal = dimens.buttonHorizontalPadSm, vertical = dimens.buttonVerticalPadSm)
        XButtonSize.Md -> PaddingValues(horizontal = dimens.buttonHorizontalPadMd, vertical = dimens.buttonVerticalPadMd)
        XButtonSize.Lg -> PaddingValues(horizontal = dimens.buttonHorizontalPadLg, vertical = dimens.buttonVerticalPadLg)
        XButtonSize.Icon -> PaddingValues(0.dp)
    }

    val sizeModifier = when (size) {
        XButtonSize.Icon -> Modifier.size(dimens.minTouchTarget)
        XButtonSize.Sm -> Modifier.defaultMinSize(minWidth = dimens.minTouchTarget, minHeight = dimens.minTouchTarget)
        XButtonSize.Md -> Modifier.defaultMinSize(minWidth = dimens.minTouchTarget, minHeight = dimens.buttonHeightMd)
        XButtonSize.Lg -> Modifier.defaultMinSize(minWidth = dimens.minTouchTarget, minHeight = dimens.buttonHeightLg)
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .then(sizeModifier)
            .alpha(if (enabled) 1f else dimens.disabledAlpha)
            .clip(shape)
            .background(bg)
            .then(if (borderStroke != null) Modifier.border(borderStroke, shape) else Modifier)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(),
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            )
            .padding(contentPadding),
        contentAlignment = Alignment.Center
    ) {
        CompositionLocalProvider(LocalContentColor provides fg) {
            ProvideTextStyle(MaterialTheme.typography.labelLarge) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy((6f * dimens.scale).dp),
                    verticalAlignment = Alignment.CenterVertically,
                    content = content
                )
            }
        }
    }
}
