package com.example.ui.components

import android.animation.ValueAnimator
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.domain.util.MoneyUtils
import com.example.ui.theme.LocalPrivacyMasked
import com.example.ui.theme.TabularNumberStyle
import com.example.ui.theme.XTheme

/**
 * Returns true when the user has disabled system animations ("Remove animations" / animator scale = 0).
 */
@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            val scale = Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            )
            scale == 0f || !ValueAnimator.areAnimatorsEnabled()
        }.getOrDefault(false)
    }
}

/**
 * Semantic haptic feedback language shared across xTrack:
 * - [tick]: subtle detent for tabs, chips, selection changes, swipe threshold crossings.
 * - [confirm]: soft positive pulse for saves, approvals, completions, settled balances.
 * - [destructive]: firm warning pulse for deletes and discard actions.
 */
class XHaptics internal constructor(private val view: View) {
    fun tick() {
        runCatching { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
    }

    fun confirm() {
        runCatching {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
            } else {
                view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            }
        }
    }

    fun destructive() {
        runCatching {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                view.performHapticFeedback(HapticFeedbackConstants.REJECT)
            } else {
                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            }
        }
    }
}

@Composable
fun rememberXHaptics(): XHaptics {
    val view = LocalView.current
    return remember(view) { XHaptics(view) }
}

/**
 * Rolling odometer rupee readout that respects [LocalPrivacyMasked] and reduced motion.
 * Animates changed digits vertically while keeping tabular width steady.
 */
@Composable
fun AnimatedRupeeText(
    amountPaise: Long,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.headlineLarge,
    color: Color = XTheme.colors.foreground,
    showPlus: Boolean = false,
    prefix: String = "",
    suffix: String = "",
    maxLines: Int = 1,
    formattedOverride: String? = null
) {
    val privacyMasked = LocalPrivacyMasked.current
    val resolvedStyle = style.merge(TabularNumberStyle)

    if (privacyMasked) {
        val colors = XTheme.colors
        Row(
            modifier = modifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            if (prefix.isNotEmpty()) {
                Text(text = prefix, style = resolvedStyle, color = color, maxLines = 1)
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(color.copy(alpha = 0.12f).takeIf { it != Color.Unspecified } ?: colors.muted)
                    .padding(horizontal = 6.dp, vertical = 1.dp)
            ) {
                Text(
                    text = "₹••••",
                    style = resolvedStyle.copy(color = color.copy(alpha = 0.72f)),
                    maxLines = 1
                )
            }
            if (suffix.isNotEmpty()) {
                Text(text = suffix, style = resolvedStyle, color = color, maxLines = 1)
            }
        }
        return
    }

    val fullText = formattedOverride ?: (prefix + MoneyUtils.formatInr(amountPaise, showPlus = showPlus) + suffix)
    val reducedMotion = rememberReducedMotion()
    if (reducedMotion) {
        Text(
            text = fullText,
            style = resolvedStyle,
            color = color,
            maxLines = maxLines,
            overflow = TextOverflow.Clip,
            modifier = modifier
        )
        return
    }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        fullText.forEachIndexed { idx, ch ->
            // Key each character by position from the right so changing 999 -> 1,000 animates cleanly.
            val rightKey = fullText.length - idx
            AnimatedContent(
                targetState = ch,
                transitionSpec = {
                    val goingUp = targetState >= initialState
                    (slideInVertically(tween(220, easing = FastOutSlowInEasing)) { h ->
                        if (goingUp) h / 2 else -h / 2
                    } + fadeIn(tween(180))) togetherWith
                        (slideOutVertically(tween(180, easing = FastOutSlowInEasing)) { h ->
                            if (goingUp) -h / 2 else h / 2
                        } + fadeOut(tween(140)))
                },
                label = "odo_$rightKey"
            ) { digit ->
                Text(
                    text = digit.toString(),
                    style = resolvedStyle,
                    color = color,
                    maxLines = maxLines,
                    overflow = TextOverflow.Clip
                )
            }
        }
    }
}

/** Lightweight helper to mask any formatted INR string when Privacy Glance mode is on. */
@Composable
fun privacyMaskedMoney(value: String): String =
    if (LocalPrivacyMasked.current) "₹••••" else value

/**
 * Calm, adult micro-celebration: a 1-second emerald hairline sweep with an animated
 * vector checkmark draw and subtle positive haptic confirm.
 */
@Composable
fun XCelebrationSweep(
    title: String,
    subtitle: String? = null,
    triggerKey: Any? = Unit,
    modifier: Modifier = Modifier
) {
    val colors = XTheme.colors
    val haptics = rememberXHaptics()
    val reducedMotion = rememberReducedMotion()
    val sweepProgress = remember(triggerKey) { Animatable(if (reducedMotion) 1f else 0f) }
    val checkProgress = remember(triggerKey) { Animatable(if (reducedMotion) 1f else 0f) }

    LaunchedEffect(triggerKey, reducedMotion) {
        haptics.confirm()
        if (reducedMotion) {
            sweepProgress.snapTo(1f)
            checkProgress.snapTo(1f)
        } else {
            sweepProgress.snapTo(0f)
            checkProgress.snapTo(0f)
            sweepProgress.animateTo(1f, tween(250, easing = FastOutSlowInEasing))
            checkProgress.animateTo(1f, tween(200, easing = FastOutSlowInEasing))
        }
    }

    val shape = RoundedCornerShape(XTheme.dimens.cardRadius)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.success.copy(alpha = 0.08f))
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .align(Alignment.TopStart)
        ) {
            val endX = size.width * sweepProgress.value
            if (endX > 0f) {
                drawLine(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            colors.success.copy(alpha = 0.2f),
                            colors.success,
                            colors.success.copy(alpha = 0.5f)
                        ),
                        startX = 0f,
                        endX = endX.coerceAtLeast(1f)
                    ),
                    start = Offset(0f, size.height / 2f),
                    end = Offset(endX, size.height / 2f),
                    strokeWidth = size.height,
                    cap = StrokeCap.Round
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Canvas(modifier = Modifier.size(20.dp)) {
                val p = Path().apply {
                    moveTo(size.width * 0.16f, size.height * 0.54f)
                    lineTo(size.width * 0.40f, size.height * 0.78f)
                    lineTo(size.width * 0.84f, size.height * 0.26f)
                }
                val out = Path()
                val pm = PathMeasure()
                pm.setPath(p, false)
                pm.getSegment(0f, pm.length * checkProgress.value, out, true)
                drawPath(
                    path = out,
                    color = colors.success,
                    style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.success,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = "· $subtitle",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.mutedForeground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/** Subtle shimmer skeleton bar for in-place draft choreography while parsing. */
@Composable
fun XShimmerBar(
    widthFraction: Float = 1f,
    height: Dp = 12.dp,
    modifier: Modifier = Modifier
) {
    val colors = XTheme.colors
    val reducedMotion = rememberReducedMotion()
    val brush = if (reducedMotion) {
        Brush.horizontalGradient(
            colors = listOf(colors.muted.copy(alpha = 0.65f), colors.muted.copy(alpha = 0.65f))
        )
    } else {
        val transition = rememberInfiniteTransition(label = "x_shimmer")
        val shift by transition.animateFloat(
            initialValue = -1f,
            targetValue = 2f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1050, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "x_shimmer_shift"
        )
        Brush.horizontalGradient(
            colors = listOf(
                colors.muted.copy(alpha = 0.5f),
                colors.mutedForeground.copy(alpha = 0.22f),
                colors.muted.copy(alpha = 0.5f)
            ),
            startX = shift * 400f,
            endX = (shift + 1f) * 400f
        )
    }
    Box(
        modifier = modifier
            .fillMaxWidth(widthFraction)
            .height(height)
            .clip(RoundedCornerShape(height / 2))
            .background(brush)
    )
}

/** Compact calm inline sweep badge for settled/under-average moments. */
@Composable
fun XHairlineSweepDivider(
    visible: Boolean,
    color: Color = XTheme.colors.success,
    modifier: Modifier = Modifier
) {
    val reducedMotion = rememberReducedMotion()
    val progress = remember(visible) { Animatable(if (reducedMotion && visible) 1f else 0f) }
    LaunchedEffect(visible, reducedMotion) {
        if (visible) {
            if (reducedMotion) {
                progress.snapTo(1f)
            } else {
                progress.snapTo(0f)
                progress.animateTo(1f, tween(250, easing = FastOutSlowInEasing))
            }
        }
    }
    AnimatedVisibility(visible = visible, enter = fadeIn(), exit = fadeOut()) {
        Canvas(modifier = modifier.fillMaxWidth().height(2.dp)) {
            drawLine(
                color = color.copy(alpha = 0.7f),
                start = Offset(0f, size.height / 2f),
                end = Offset(size.width * progress.value, size.height / 2f),
                strokeWidth = size.height,
                cap = StrokeCap.Round
            )
        }
    }
}
