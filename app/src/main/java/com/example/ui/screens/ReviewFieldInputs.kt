package com.example.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.util.MoneyUtils
import com.example.ui.theme.TabularNumberStyle
import com.example.ui.theme.XTheme

@Composable
private fun rememberMissingPulseAlpha(missing: Boolean): Float {
    if (!missing) return 1f
    val transition = rememberInfiniteTransition(label = "review_missing_pulse")
    val alpha by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "review_missing_alpha"
    )
    return alpha
}

@Composable
internal fun ReviewInlineAmountField(
    localId: Long,
    amountPaise: Long?,
    isCredit: Boolean,
    missing: Boolean,
    isFirstMissing: Boolean,
    focusRequester: FocusRequester,
    onAmountChange: (Long?) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = XTheme.colors
    var isFocused by remember { mutableStateOf(false) }
    var draftText by remember(localId) {
        mutableStateOf(amountPaise?.let { MoneyUtils.formatRupeesPlain(it) }.orEmpty())
    }
    LaunchedEffect(amountPaise) {
        if (!isFocused) {
            val formatted = amountPaise?.let { MoneyUtils.formatRupeesPlain(it) }.orEmpty()
            if (formatted != draftText) {
                draftText = formatted
            }
        }
    }

    val pulseAlpha = rememberMissingPulseAlpha(missing)
    val shape = RoundedCornerShape(8.dp)
    val bgColor = if (missing) colors.warningMuted else colors.background
    val borderColor = when {
        missing -> colors.warning.copy(alpha = pulseAlpha)
        isFocused -> colors.ring
        else -> colors.border
    }
    val borderWidth = when {
        missing && (isFirstMissing || isFocused) -> 2.dp
        missing || isFocused -> 1.5.dp
        else -> 1.dp
    }

    Column(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(shape)
            .background(bgColor)
            .border(borderWidth, borderColor, shape)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Amount",
                style = MaterialTheme.typography.labelSmall,
                color = if (missing) colors.warning else colors.mutedForeground
            )
            if (missing) {
                Text(
                    text = "Fill this",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.warning
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "₹",
                style = MaterialTheme.typography.titleMedium.merge(TabularNumberStyle),
                color = when {
                    missing -> colors.warning
                    isCredit -> colors.success
                    else -> colors.foreground
                }
            )
            Box(modifier = Modifier.weight(1f)) {
                if (draftText.isEmpty()) {
                    Text(
                        text = if (missing) "Fill this" else "0",
                        style = MaterialTheme.typography.titleMedium.merge(TabularNumberStyle),
                        color = if (missing) colors.warning.copy(alpha = 0.8f) else colors.mutedForeground
                    )
                }
                BasicTextField(
                    value = draftText,
                    onValueChange = { raw ->
                        draftText = raw
                        val parsed = if (raw.isBlank()) null else MoneyUtils.parseHinglishAmountToPaise(raw)
                        onAmountChange(parsed)
                    },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.titleMedium.merge(TabularNumberStyle).copy(
                        color = if (isCredit && !missing) colors.success else colors.foreground
                    ),
                    cursorBrush = SolidColor(if (missing) colors.warning else colors.foreground),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (isFirstMissing) Modifier.focusRequester(focusRequester) else Modifier)
                        .onFocusChanged { isFocused = it.isFocused }
                        .testTag("review_amount_input_$localId")
                )
            }
        }
    }
}

@Composable
internal fun ReviewInlineTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    missing: Boolean,
    isFirstMissing: Boolean,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier
) {
    val colors = XTheme.colors
    var isFocused by remember { mutableStateOf(false) }
    val pulseAlpha = rememberMissingPulseAlpha(missing)
    val shape = RoundedCornerShape(8.dp)
    val bgColor = if (missing) colors.warningMuted else colors.background
    val borderColor = when {
        missing -> colors.warning.copy(alpha = pulseAlpha)
        isFocused -> colors.ring
        else -> colors.border
    }
    val borderWidth = when {
        missing && (isFirstMissing || isFocused) -> 2.dp
        missing || isFocused -> 1.5.dp
        else -> 1.dp
    }

    Column(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(shape)
            .background(bgColor)
            .border(borderWidth, borderColor, shape)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (missing) colors.warning else colors.mutedForeground
            )
            if (missing) {
                Text(
                    text = "Fill this",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.warning
                )
            }
        }
        Box(modifier = Modifier.fillMaxWidth()) {
            if (value.isEmpty()) {
                Text(
                    text = if (missing) "Fill this" else placeholder,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (missing) colors.warning.copy(alpha = 0.8f) else colors.mutedForeground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall.copy(
                    fontWeight = FontWeight.Medium,
                    color = colors.foreground
                ),
                cursorBrush = SolidColor(if (missing) colors.warning else colors.foreground),
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (isFirstMissing) Modifier.focusRequester(focusRequester) else Modifier)
                    .onFocusChanged { isFocused = it.isFocused }
            )
        }
    }
}

@Composable
internal fun ReviewFieldPill(
    label: String,
    value: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    emptyPlaceholder: String = "Fill this",
    missing: Boolean = false,
    isFirstMissing: Boolean = false,
    focusRequester: FocusRequester? = null
) {
    val colors = XTheme.colors
    val pulseAlpha = rememberMissingPulseAlpha(missing)
    val shape = RoundedCornerShape(8.dp)
    val bgColor = if (missing) colors.warningMuted else colors.background
    val borderColor = if (missing) colors.warning.copy(alpha = pulseAlpha) else colors.border
    val borderWidth = when {
        missing && isFirstMissing -> 2.dp
        missing -> 1.5.dp
        else -> 1.dp
    }
    val displayText = value?.takeIf { it.isNotBlank() } ?: if (missing) "Fill this" else emptyPlaceholder
    val isEmpty = value.isNullOrBlank()

    Column(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(shape)
            .background(bgColor)
            .border(borderWidth, borderColor, shape)
            .then(
                if (isFirstMissing && focusRequester != null) {
                    Modifier
                        .focusRequester(focusRequester)
                        .focusable()
                } else {
                    Modifier
                }
            )
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (missing) colors.warning else colors.mutedForeground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = displayText,
            style = MaterialTheme.typography.bodySmall.copy(
                fontWeight = if (missing) FontWeight.SemiBold else FontWeight.Medium
            ),
            color = when {
                missing -> colors.warning
                isEmpty -> colors.mutedForeground
                else -> colors.foreground
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
