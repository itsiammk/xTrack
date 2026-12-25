package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.CallMade
import androidx.compose.material.icons.automirrored.outlined.CallReceived
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.domain.util.MoneyUtils
import com.example.ui.theme.LocalPrivacyMasked
import com.example.ui.theme.TabularNumberStyle
import com.example.ui.theme.XColors
import com.example.ui.theme.XTheme

enum class AmountDirection { SPENT, RECEIVED, TRANSFER, UPCOMING, OVERDUE, LEND, BORROW }

@Composable
fun AmountDirectionText(
    amountPaise: Long,
    direction: AmountDirection,
    style: TextStyle,
    modifier: Modifier = Modifier,
    iconSize: Dp = XTheme.dimens.iconXs,
    showZeroNeutral: Boolean = true,
    neutralColor: Color = XTheme.colors.foreground,
    neutralText: String = "₹0"
) {
    val colors = XTheme.colors
    val dimens = XTheme.dimens
    val privacyMasked = LocalPrivacyMasked.current
    if (amountPaise == 0L && showZeroNeutral) {
        Text(
            text = if (privacyMasked) "₹••••" else neutralText,
            style = style.merge(TabularNumberStyle),
            color = neutralColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = modifier
        )
        return
    }
    val tint = when (direction) {
        AmountDirection.SPENT -> colors.destructive
        AmountDirection.RECEIVED -> colors.success
        AmountDirection.TRANSFER -> colors.transfer
        AmountDirection.UPCOMING -> colors.upcoming
        AmountDirection.OVERDUE -> colors.overdue
        AmountDirection.LEND -> colors.lend
        AmountDirection.BORROW -> colors.borrow
    }
    val icon = when (direction) {
        AmountDirection.SPENT -> Icons.Outlined.ArrowUpward
        AmountDirection.RECEIVED -> Icons.Outlined.ArrowDownward
        AmountDirection.TRANSFER -> Icons.Outlined.SwapHoriz
        AmountDirection.UPCOMING -> Icons.Outlined.Schedule
        AmountDirection.OVERDUE -> Icons.Outlined.ErrorOutline
        AmountDirection.LEND -> Icons.AutoMirrored.Outlined.CallMade
        AmountDirection.BORROW -> Icons.AutoMirrored.Outlined.CallReceived
    }
    val label = when (direction) {
        AmountDirection.SPENT -> "Spent"
        AmountDirection.RECEIVED -> "Received"
        AmountDirection.TRANSFER -> "Transfer"
        AmountDirection.UPCOMING -> "Upcoming"
        AmountDirection.OVERDUE -> "Overdue"
        AmountDirection.LEND -> "Lent"
        AmountDirection.BORROW -> "Borrowed"
    }
    val formatted = if (privacyMasked) {
        "₹••••"
    } else when (direction) {
        AmountDirection.SPENT -> MoneyUtils.formatExpense(amountPaise)
        AmountDirection.RECEIVED -> MoneyUtils.formatIncome(amountPaise)
        else -> MoneyUtils.formatInr(amountPaise)
    }
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy((3f * dimens.scale).dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(iconSize)
        )
        Text(
            text = formatted,
            style = style.merge(TabularNumberStyle),
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

fun Modifier.xSurfaceBackgroundAndSheen(colors: XColors): Modifier {
    val bgMod = if (colors.cardBrush != null) {
        Modifier.background(colors.cardBrush)
    } else {
        Modifier.background(colors.card)
    }
    val sheenMod = if (colors.isGlass || colors.isAurora) {
        Modifier.drawWithCache {
            val topAlpha = if (colors.isGlass) 0x26FFFFFF else 0x18FFFFFF
            val midAlpha = if (colors.isGlass) 0x08FFFFFF else 0x05FFFFFF
            val brush = Brush.verticalGradient(
                colors = listOf(Color(topAlpha), Color(midAlpha), Color.Transparent),
                startY = 0f,
                endY = (size.height * 0.42f).coerceAtLeast(1f)
            )
            onDrawWithContent {
                drawRect(brush = brush)
                drawContent()
            }
        }
    } else Modifier
    return this.then(bgMod).then(sheenMod)
}

enum class XCardVariant { Surface, Tonal, Outlined, Elevated }

@Composable
fun XCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    variant: XCardVariant = XCardVariant.Surface,
    contentPadding: Dp = XTheme.dimens.cardPaddingLg,
    header: (@Composable () -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = XTheme.colors
    val dimens = XTheme.dimens
    val reducedMotion = rememberReducedMotion()
    val haptics = rememberXHaptics()
    val shape = RoundedCornerShape(
        if (colors.isGlass || colors.isAurora) dimens.cardRadiusLg else dimens.cardRadius
    )
    // Prefer tonal surface separation & ultra-subtle hairlines over heavy bordered boxes.
    val borderMod = when {
        variant == XCardVariant.Tonal -> Modifier
        colors.cardBorderBrush != null -> Modifier.border(0.65.dp, colors.cardBorderBrush, shape)
        variant == XCardVariant.Outlined -> Modifier.border(0.75.dp, colors.border.copy(alpha = 0.85f), shape)
        else -> Modifier.border(0.5.dp, colors.border.copy(alpha = 0.42f), shape)
    }
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (!reducedMotion && onClick != null && pressed) 0.985f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 620f),
        label = "xcard_press_scale"
    )
    val baseMod = modifier
        .graphicsLayer {
            if (onClick != null) {
                scaleX = pressScale
                scaleY = pressScale
            }
        }
        .clip(shape)
        .then(
            if (variant == XCardVariant.Tonal) {
                Modifier.background(colors.secondary.copy(alpha = if (colors.isFlatTheme) 0.55f else 0.36f))
            } else {
                Modifier.xSurfaceBackgroundAndSheen(colors)
            }
        )
        .then(borderMod)
        .then(
            if (onClick != null) {
                Modifier.clickable(
                    interactionSource = interactionSource,
                    indication = ripple(),
                    onClick = {
                        haptics.tick()
                        onClick()
                    }
                )
            } else Modifier
        )

    Column(modifier = baseMod) {
        if (header != null) {
            Box(
                modifier = Modifier.padding(
                    start = contentPadding,
                    end = contentPadding,
                    top = contentPadding,
                    bottom = dimens.itemSpacing
                )
            ) {
                header()
            }
        }
        Column(
            modifier = Modifier.padding(
                start = contentPadding,
                end = contentPadding,
                top = if (header != null) dimens.tightSpacing else contentPadding,
                bottom = if (footer != null) dimens.itemSpacing else contentPadding
            ),
            content = content
        )
        if (footer != null) {
            XSeparator()
            Box(modifier = Modifier.padding(horizontal = contentPadding, vertical = dimens.cardPadding)) {
                footer()
            }
        }
    }
}

enum class XBadgeVariant { Default, Secondary, Outline, Destructive, Success, Warning, Info }

@Composable
fun XBadge(
    text: String,
    modifier: Modifier = Modifier,
    variant: XBadgeVariant = XBadgeVariant.Secondary,
    leadingIcon: ImageVector? = null
) {
    val colors = XTheme.colors
    val dimens = XTheme.dimens
    val bg = when (variant) {
        XBadgeVariant.Default -> colors.primary
        XBadgeVariant.Secondary -> colors.muted
        XBadgeVariant.Outline -> Color.Transparent
        XBadgeVariant.Destructive -> colors.destructiveMuted
        XBadgeVariant.Success -> colors.successMuted
        XBadgeVariant.Warning -> colors.warningMuted
        XBadgeVariant.Info -> colors.infoMuted
    }
    val fg = when (variant) {
        XBadgeVariant.Default -> colors.primaryForeground
        XBadgeVariant.Secondary -> colors.foreground
        XBadgeVariant.Outline -> colors.mutedForeground
        XBadgeVariant.Destructive -> colors.destructive
        XBadgeVariant.Success -> colors.success
        XBadgeVariant.Warning -> colors.warning
        XBadgeVariant.Info -> colors.info
    }
    val border = when (variant) {
        XBadgeVariant.Outline -> BorderStroke(0.75.dp, colors.border.copy(alpha = 0.8f))
        XBadgeVariant.Destructive -> BorderStroke(0.75.dp, colors.destructive.copy(alpha = 0.25f))
        XBadgeVariant.Success -> BorderStroke(0.75.dp, colors.success.copy(alpha = 0.25f))
        XBadgeVariant.Warning -> BorderStroke(0.75.dp, colors.warning.copy(alpha = 0.3f))
        XBadgeVariant.Info -> BorderStroke(0.75.dp, colors.info.copy(alpha = 0.28f))
        else -> null
    }
    val shape = CircleShape
    Row(
        modifier = modifier
            .clip(shape)
            .background(bg)
            .then(if (border != null) Modifier.border(border, shape) else Modifier)
            .padding(
                horizontal = (8f * dimens.scale * dimens.widthFactor).dp,
                vertical = (2.5f * dimens.scale).dp
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(dimens.tightSpacing)
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size((12f * dimens.scale).dp)
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun XInput(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String = "",
    helperText: String? = null,
    errorText: String? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    singleLine: Boolean = true,
    enabled: Boolean = true,
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    inputModifier: Modifier = Modifier
) {
    val colors = XTheme.colors
    val dimens = XTheme.dimens
    var focused by remember { mutableStateOf(false) }
    val borderColor by animateColorAsState(
        targetValue = when {
            errorText != null -> colors.destructive
            focused -> colors.ring
            else -> colors.input
        },
        animationSpec = tween(150),
        label = "xinput_border"
    )
    val shape = RoundedCornerShape(dimens.controlRadius)
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    LaunchedEffect(focused) {
        if (focused) {
            delay(140)
            runCatching { bringIntoViewRequester.bringIntoView() }
            delay(240)
            runCatching { bringIntoViewRequester.bringIntoView() }
        }
    }

    Column(modifier = modifier.bringIntoViewRequester(bringIntoViewRequester)) {
        if (!label.isNullOrBlank()) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (errorText != null) colors.destructive else colors.foreground,
                modifier = Modifier.padding(bottom = dimens.tightSpacing)
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .clip(shape)
                .background(if (enabled) colors.inputBackground else colors.muted)
                .border(if (focused || errorText != null) 1.5.dp else 1.dp, borderColor, shape)
                .padding(start = dimens.inputHorizontalPad, end = if (trailingContent != null) dimens.tightSpacing else dimens.inputHorizontalPad),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(dimens.itemSpacing)
        ) {
            if (leadingContent != null) leadingContent()
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = dimens.inputTextVerticalPad),
                contentAlignment = Alignment.CenterStart
            ) {
                if (value.isEmpty() && placeholder.isNotEmpty()) {
                    Text(
                        text = placeholder,
                        style = textStyle,
                        color = colors.mutedForeground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    enabled = enabled,
                    singleLine = singleLine,
                    textStyle = textStyle.copy(color = colors.foreground),
                    cursorBrush = SolidColor(colors.foreground),
                    keyboardOptions = keyboardOptions,
                    keyboardActions = keyboardActions,
                    visualTransformation = visualTransformation,
                    modifier = inputModifier
                        .fillMaxWidth()
                        .onFocusChanged { focused = it.isFocused }
                )
            }
            if (trailingContent != null) trailingContent()
        }
        if (errorText != null) {
            Text(
                text = errorText,
                style = MaterialTheme.typography.bodySmall,
                color = colors.destructive,
                modifier = Modifier.padding(top = (3f * dimens.scale).dp)
            )
        } else if (helperText != null) {
            Text(
                text = helperText,
                style = MaterialTheme.typography.bodySmall,
                color = colors.mutedForeground,
                modifier = Modifier.padding(top = (3f * dimens.scale).dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun XTextarea(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String = "",
    minHeight: Dp = XTheme.dimens.textareaMinHeight,
    maxLines: Int = 5,
    errorText: String? = null,
    borderless: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    inputModifier: Modifier = Modifier
) {
    val colors = XTheme.colors
    val dimens = XTheme.dimens
    var focused by remember { mutableStateOf(false) }
    val borderColor by animateColorAsState(
        targetValue = when {
            errorText != null -> colors.destructive
            focused -> colors.ring
            else -> colors.input
        },
        animationSpec = tween(150),
        label = "xtextarea_border"
    )
    val shape = RoundedCornerShape(dimens.controlRadius)
    val vPad = dimens.selectVerticalPad
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    LaunchedEffect(focused) {
        if (focused) {
            delay(140)
            runCatching { bringIntoViewRequester.bringIntoView() }
            delay(240)
            runCatching { bringIntoViewRequester.bringIntoView() }
        }
    }

    Column(modifier = modifier.bringIntoViewRequester(bringIntoViewRequester)) {
        if (!label.isNullOrBlank()) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (errorText != null) colors.destructive else colors.foreground,
                modifier = Modifier.padding(bottom = dimens.tightSpacing)
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = minHeight)
                .then(
                    if (borderless) Modifier
                    else Modifier
                        .clip(shape)
                        .background(colors.inputBackground)
                        .border(if (focused || errorText != null) 1.5.dp else 1.dp, borderColor, shape)
                        .padding(horizontal = dimens.inputHorizontalPad, vertical = vPad)
                )
        ) {
            if (value.isEmpty() && placeholder.isNotEmpty()) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.mutedForeground
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                maxLines = maxLines,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.foreground),
                cursorBrush = SolidColor(colors.foreground),
                keyboardOptions = keyboardOptions,
                keyboardActions = keyboardActions,
                modifier = inputModifier
                    .fillMaxWidth()
                    .heightIn(min = if (borderless) minHeight else (minHeight - vPad * 2).coerceAtLeast(20.dp))
                    .onFocusChanged { focused = it.isFocused }
            )
        }
        if (errorText != null) {
            Text(
                text = errorText,
                style = MaterialTheme.typography.bodySmall,
                color = colors.destructive,
                modifier = Modifier.padding(top = (3f * dimens.scale).dp)
            )
        }
    }
}

@Composable
fun XSelectTrigger(
    label: String?,
    valueText: String,
    placeholder: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    errorText: String? = null,
    leadingIcon: ImageVector? = null
) {
    val colors = XTheme.colors
    val dimens = XTheme.dimens
    val shape = RoundedCornerShape(dimens.controlRadius)
    val borderColor = if (errorText != null) colors.destructive else colors.input

    Column(modifier = modifier) {
        if (!label.isNullOrBlank()) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (errorText != null) colors.destructive else colors.foreground,
                modifier = Modifier.padding(bottom = dimens.tightSpacing)
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .clip(shape)
                .background(colors.inputBackground)
                .border(1.dp, borderColor, shape)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = dimens.inputHorizontalPad, vertical = dimens.selectVerticalPad),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(dimens.itemSpacing)
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = colors.mutedForeground,
                    modifier = Modifier.size(dimens.iconMd)
                )
            }
            Text(
                text = valueText.ifBlank { placeholder },
                style = MaterialTheme.typography.bodyLarge,
                color = if (valueText.isBlank()) colors.mutedForeground else colors.foreground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = Icons.Outlined.KeyboardArrowDown,
                contentDescription = "Select",
                tint = colors.mutedForeground,
                modifier = Modifier.size(dimens.iconMd)
            )
        }
        if (errorText != null) {
            Text(
                text = errorText,
                style = MaterialTheme.typography.bodySmall,
                color = colors.destructive,
                modifier = Modifier.padding(top = (3f * dimens.scale).dp)
            )
        }
    }
}

@Composable
fun XSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val colors = XTheme.colors
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        enabled = enabled,
        modifier = modifier,
        colors = SwitchDefaults.colors(
            checkedThumbColor = colors.primaryForeground,
            checkedTrackColor = colors.primary,
            checkedBorderColor = colors.primary,
            uncheckedThumbColor = colors.background,
            uncheckedTrackColor = colors.muted,
            uncheckedBorderColor = colors.border
        )
    )
}

@Composable
fun XCheckbox(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String = "Toggle"
) {
    val colors = XTheme.colors
    val bg by animateColorAsState(
        targetValue = if (checked) colors.primary else colors.background,
        animationSpec = tween(150),
        label = "xcheckbox_bg"
    )
    val border by animateColorAsState(
        targetValue = if (checked) colors.primary else colors.ring,
        animationSpec = tween(150),
        label = "xcheckbox_border"
    )
    val boxScale by animateFloatAsState(
        targetValue = if (checked) 1.05f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 500f),
        label = "xcheckbox_scale"
    )

    Box(
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = false, radius = 22.dp),
                role = Role.Checkbox,
                onClickLabel = contentDescription,
                onClick = { onCheckedChange(!checked) }
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .graphicsLayer {
                    scaleX = boxScale
                    scaleY = boxScale
                }
                .size(20.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(bg)
                .border(1.5.dp, border, RoundedCornerShape(5.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (checked) {
                Icon(
                    imageVector = Icons.Outlined.Check,
                    contentDescription = contentDescription,
                    tint = colors.primaryForeground,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
fun XSegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    scrollable: Boolean = false
) {
    val colors = XTheme.colors
    val dimens = XTheme.dimens
    val fontScale = LocalDensity.current.fontScale
    val useScrollable = scrollable
    val itemRadius = (dimens.controlRadius - 2.dp).coerceAtLeast(4.dp)
    val itemShape = RoundedCornerShape(itemRadius)
    val hasLongLabels = options.size >= 4 &&
        ((fontScale * dimens.scale * dimens.widthFactor) > 1.05f || options.any { it.length > 9 })
    val trackColor = colors.muted
    val trackBorderColor = colors.border
    val showTrackBorder = colors.isFlatTheme
    val outerRadius = dimens.controlRadius
    val trackVisualHeight = dimens.tabTrackHeight

    val rowMod = modifier
        .fillMaxWidth()
        .drawBehind {
            val trackH = trackVisualHeight.toPx().coerceAtMost(size.height)
            val topY = (size.height - trackH) / 2f
            val rPx = outerRadius.toPx()
            drawRoundRect(
                color = trackColor,
                topLeft = Offset(0f, topY),
                size = Size(size.width, trackH),
                cornerRadius = CornerRadius(rPx, rPx)
            )
            if (showTrackBorder) {
                drawRoundRect(
                    color = trackBorderColor,
                    topLeft = Offset(0f, topY),
                    size = Size(size.width, trackH),
                    cornerRadius = CornerRadius(rPx, rPx),
                    style = Stroke(width = 1.dp.toPx())
                )
            }
        }
        .padding(horizontal = 3.dp)
        .then(if (useScrollable) Modifier.horizontalScroll(rememberScrollState()) else Modifier)

    Row(
        modifier = rowMod,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        options.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            val targetBg = when {
                selected && colors.isFlatTheme -> colors.primary
                selected -> colors.inputBackground
                else -> Color.Transparent
            }
            val bg by animateColorAsState(
                targetValue = targetBg,
                animationSpec = tween(150),
                label = "xseg_bg"
            )
            val basePad = when {
                useScrollable -> 12f
                options.size >= 5 -> 4f
                options.size == 4 -> 5f
                else -> 10f
            }
            val horizontalPad = (basePad * dimens.scale * dimens.widthFactor).dp
            val labelStyle = if (!useScrollable && (hasLongLabels || options.size >= 5)) {
                MaterialTheme.typography.labelSmall
            } else {
                MaterialTheme.typography.labelMedium
            }
            val selectedTextColor = if (colors.isFlatTheme) colors.primaryForeground else colors.foreground
            Box(
                modifier = (if (useScrollable) Modifier else Modifier.weight(1f))
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .clip(itemShape)
                    .clickable(role = Role.Tab) { onSelect(index) },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = (if (useScrollable) Modifier else Modifier.fillMaxWidth())
                        .defaultMinSize(minHeight = dimens.tabPillMinHeight)
                        .clip(itemShape)
                        .background(bg)
                        .then(
                            when {
                                selected && colors.isFlatTheme -> Modifier.border(0.75.dp, colors.primary, itemShape)
                                selected -> Modifier.border(0.75.dp, colors.border, itemShape)
                                else -> Modifier
                            }
                        )
                        .padding(horizontal = horizontalPad, vertical = dimens.tabVerticalPad),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = labelStyle.copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                        ),
                        color = if (selected) selectedTextColor else colors.mutedForeground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun XProgress(
    progress: Float,
    modifier: Modifier = Modifier,
    color: Color = XTheme.colors.primary,
    trackColor: Color = XTheme.colors.muted
) {
    val clamped = progress.coerceIn(0f, 1f)
    val animatedProgress by animateFloatAsState(
        targetValue = clamped,
        animationSpec = tween(durationMillis = 420),
        label = "xprogress"
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(CircleShape)
            .background(trackColor)
    ) {
        if (animatedProgress > 0.002f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(animatedProgress)
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(color)
            )
        }
    }
}

@Composable
fun XSkeleton(
    modifier: Modifier = Modifier,
    height: Dp = 16.dp,
    radius: Dp = 8.dp
) {
    val colors = XTheme.colors
    val reducedMotion = rememberReducedMotion()
    val alpha = if (reducedMotion) {
        0.65f
    } else {
        val transition = rememberInfiniteTransition(label = "skeleton")
        val animated by transition.animateFloat(
            initialValue = 0.45f,
            targetValue = 0.9f,
            animationSpec = infiniteRepeatable(
                animation = tween(900, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "skeleton_alpha"
        )
        animated
    }
    Box(
        modifier = modifier
            .height(height)
            .clip(RoundedCornerShape(radius))
            .background(colors.muted.copy(alpha = alpha))
    )
}

@Composable
fun XSeparator(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier.fillMaxWidth(),
        thickness = 0.5.dp,
        color = XTheme.colors.border.copy(alpha = 0.55f)
    )
}

@Composable
fun XEmptyState(
    icon: ImageVector,
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    val colors = XTheme.colors
    val dimens = XTheme.dimens
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = (28f * dimens.scale).dp, horizontal = dimens.sheetHorizontalPad),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size((44f * dimens.scale).dp)
                .clip(CircleShape)
                .background(colors.muted)
                .border(1.dp, colors.border, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.mutedForeground,
                modifier = Modifier.size(dimens.iconMd)
            )
        }
        Spacer(Modifier.height(dimens.cardPadding))
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = colors.foreground
        )
        Spacer(Modifier.height(dimens.tightSpacing))
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = colors.mutedForeground
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(dimens.cardPaddingLg))
            XButton(onClick = onAction, size = XButtonSize.Sm) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
fun XChip(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    leadingIcon: ImageVector? = null
) {
    val colors = XTheme.colors
    val dimens = XTheme.dimens
    val shape = RoundedCornerShape(dimens.chipRadius)
    val bg = if (selected) colors.primary else colors.inputBackground
    val fg = if (selected) colors.primaryForeground else colors.foreground
    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clip(shape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .defaultMinSize(minHeight = dimens.chipMinHeight)
                .clip(shape)
                .background(bg)
                .border(1.dp, if (selected) colors.primary else colors.border, shape)
                .padding(horizontal = dimens.chipHorizontalPad, vertical = dimens.chipVerticalPad),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy((5f * dimens.scale).dp)
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = if (selected) fg else colors.mutedForeground,
                    modifier = Modifier.size(dimens.iconSm)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = fg,
                maxLines = 1
            )
        }
    }
}
