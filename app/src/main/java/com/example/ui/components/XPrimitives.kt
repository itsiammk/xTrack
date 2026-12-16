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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.XColors
import com.example.ui.theme.XTheme

fun Modifier.xSurfaceBackgroundAndSheen(colors: XColors): Modifier {
    val bgMod = if (colors.cardBrush != null) {
        Modifier.background(colors.cardBrush)
    } else {
        Modifier.background(colors.card)
    }
    val sheenMod = if (colors.isGlass || colors.isAurora) {
        Modifier.drawWithContent {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(if (colors.isGlass) 0x28FFFFFF else 0x1AFFFFFF),
                        Color(if (colors.isGlass) 0x08FFFFFF else 0x05FFFFFF),
                        Color.Transparent
                    ),
                    startY = 0f,
                    endY = size.height * 0.42f
                )
            )
            drawContent()
        }
    } else Modifier
    return this.then(bgMod).then(sheenMod)
}

@Composable
fun XCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contentPadding: Dp = 14.dp,
    header: (@Composable () -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = XTheme.colors
    val shape = RoundedCornerShape(if (colors.isGlass || colors.isAurora) 18.dp else 12.dp)
    val borderMod = if (colors.cardBorderBrush != null) {
        Modifier.border(1.dp, colors.cardBorderBrush, shape)
    } else {
        Modifier.border(1.dp, colors.border, shape)
    }
    val baseMod = modifier
        .clip(shape)
        .xSurfaceBackgroundAndSheen(colors)
        .then(borderMod)
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)

    Column(modifier = baseMod) {
        if (header != null) {
            Box(modifier = Modifier.padding(start = contentPadding, end = contentPadding, top = contentPadding, bottom = 8.dp)) {
                header()
            }
        }
        Column(
            modifier = Modifier.padding(
                start = contentPadding,
                end = contentPadding,
                top = if (header != null) 4.dp else contentPadding,
                bottom = if (footer != null) 8.dp else contentPadding
            ),
            content = content
        )
        if (footer != null) {
            XSeparator()
            Box(modifier = Modifier.padding(horizontal = contentPadding, vertical = 12.dp)) {
                footer()
            }
        }
    }
}

enum class XBadgeVariant { Default, Secondary, Outline, Destructive, Success, Warning }

@Composable
fun XBadge(
    text: String,
    modifier: Modifier = Modifier,
    variant: XBadgeVariant = XBadgeVariant.Secondary,
    leadingIcon: ImageVector? = null
) {
    val colors = XTheme.colors
    val bg = when (variant) {
        XBadgeVariant.Default -> colors.primary
        XBadgeVariant.Secondary -> colors.muted
        XBadgeVariant.Outline -> Color.Transparent
        XBadgeVariant.Destructive -> colors.destructiveMuted
        XBadgeVariant.Success -> colors.successMuted
        XBadgeVariant.Warning -> colors.warningMuted
    }
    val fg = when (variant) {
        XBadgeVariant.Default -> colors.primaryForeground
        XBadgeVariant.Secondary -> colors.foreground
        XBadgeVariant.Outline -> colors.mutedForeground
        XBadgeVariant.Destructive -> colors.destructive
        XBadgeVariant.Success -> colors.success
        XBadgeVariant.Warning -> colors.warning
    }
    val border = when (variant) {
        XBadgeVariant.Outline -> BorderStroke(1.dp, colors.border)
        XBadgeVariant.Destructive -> BorderStroke(1.dp, colors.destructive.copy(alpha = 0.25f))
        XBadgeVariant.Success -> BorderStroke(1.dp, colors.success.copy(alpha = 0.25f))
        XBadgeVariant.Warning -> BorderStroke(1.dp, colors.warning.copy(alpha = 0.3f))
        else -> null
    }
    val shape = CircleShape
    Row(
        modifier = modifier
            .clip(shape)
            .background(bg)
            .then(if (border != null) Modifier.border(border, shape) else Modifier)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(12.dp)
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
    inputModifier: Modifier = Modifier
) {
    val colors = XTheme.colors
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
    val shape = RoundedCornerShape(8.dp)

    Column(modifier = modifier) {
        if (!label.isNullOrBlank()) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (errorText != null) colors.destructive else colors.foreground,
                modifier = Modifier.padding(bottom = 6.dp)
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .clip(shape)
                .background(if (enabled) colors.inputBackground else colors.muted)
                .border(if (focused || errorText != null) 1.5.dp else 1.dp, borderColor, shape)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (leadingContent != null) leadingContent()
            Box(modifier = Modifier.weight(1f)) {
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
                modifier = Modifier.padding(top = 4.dp)
            )
        } else if (helperText != null) {
            Text(
                text = helperText,
                style = MaterialTheme.typography.bodySmall,
                color = colors.mutedForeground,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}

@Composable
fun XTextarea(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String = "",
    minHeight: Dp = 84.dp,
    maxLines: Int = 5,
    errorText: String? = null,
    borderless: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    inputModifier: Modifier = Modifier
) {
    val colors = XTheme.colors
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
    val shape = RoundedCornerShape(8.dp)

    Column(modifier = modifier) {
        if (!label.isNullOrBlank()) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (errorText != null) colors.destructive else colors.foreground,
                modifier = Modifier.padding(bottom = 6.dp)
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
                        .padding(12.dp)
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
                    .heightIn(min = (minHeight - 24.dp).coerceAtLeast(22.dp))
                    .onFocusChanged { focused = it.isFocused }
            )
        }
        if (errorText != null) {
            Text(
                text = errorText,
                style = MaterialTheme.typography.bodySmall,
                color = colors.destructive,
                modifier = Modifier.padding(top = 4.dp)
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
    val shape = RoundedCornerShape(8.dp)
    val borderColor = if (errorText != null) colors.destructive else colors.input

    Column(modifier = modifier) {
        if (!label.isNullOrBlank()) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (errorText != null) colors.destructive else colors.foreground,
                modifier = Modifier.padding(bottom = 6.dp)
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
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = colors.mutedForeground,
                    modifier = Modifier.size(18.dp)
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
                modifier = Modifier.size(20.dp)
            )
        }
        if (errorText != null) {
            Text(
                text = errorText,
                style = MaterialTheme.typography.bodySmall,
                color = colors.destructive,
                modifier = Modifier.padding(top = 4.dp)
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
    val fontScale = LocalDensity.current.fontScale
    val useScrollable = scrollable || options.size >= 5 || (options.size >= 3 && fontScale > 1.15f)
    val containerShape = RoundedCornerShape(8.dp)
    val itemShape = RoundedCornerShape(6.dp)
    val rowMod = modifier
        .clip(containerShape)
        .background(colors.muted)
        .padding(3.dp)
        .then(if (useScrollable) Modifier.horizontalScroll(rememberScrollState()) else Modifier.fillMaxWidth())

    Row(
        modifier = rowMod,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        options.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            val bg by animateColorAsState(
                targetValue = if (selected) colors.inputBackground else Color.Transparent,
                animationSpec = tween(150),
                label = "xseg_bg"
            )
            val horizontalPad = when {
                useScrollable -> 14.dp
                options.size == 4 -> 6.dp
                else -> 12.dp
            }
            val labelStyle = if (!useScrollable && options.size >= 4 && fontScale > 1.1f) {
                MaterialTheme.typography.labelSmall
            } else {
                MaterialTheme.typography.labelMedium
            }
            Box(
                modifier = (if (useScrollable) Modifier else Modifier.weight(1f))
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .clip(itemShape)
                    .background(bg)
                    .then(
                        if (selected) Modifier.border(0.75.dp, colors.border, itemShape) else Modifier
                    )
                    .clickable(role = Role.Tab) { onSelect(index) }
                    .padding(horizontal = horizontalPad, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    style = labelStyle.copy(
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                    ),
                    color = if (selected) colors.foreground else colors.mutedForeground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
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
    val transition = rememberInfiniteTransition(label = "skeleton")
    val alpha by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "skeleton_alpha"
    )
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
        thickness = 1.dp,
        color = XTheme.colors.border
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
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 28.dp, horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(colors.muted)
                .border(1.dp, colors.border, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.mutedForeground,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = colors.foreground
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = colors.mutedForeground
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(14.dp))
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
    val shape = RoundedCornerShape(10.dp)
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
                .defaultMinSize(minHeight = 36.dp)
                .clip(shape)
                .background(bg)
                .border(1.dp, if (selected) colors.primary else colors.border, shape)
                .padding(horizontal = 11.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = if (selected) fg else colors.mutedForeground,
                    modifier = Modifier.size(15.dp)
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
