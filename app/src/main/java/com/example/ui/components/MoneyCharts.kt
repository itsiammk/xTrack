package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.util.DateUtils
import com.example.domain.util.MoneyUtils
import com.example.ui.theme.TabularNumberStyle
import com.example.ui.theme.XTheme
import kotlin.math.atan2
import kotlin.math.hypot

data class CategorySlice(
    val categoryId: Long?,
    val name: String,
    val amountPaise: Long,
    val color: Color
)

data class DayBarPoint(
    val epochDay: Long,
    val label: String,
    val amountPaise: Long
)

private const val OTHER_ROLLUP_CATEGORY_ID = -9999L

@Composable
fun CategoryDonutChart(
    slices: List<CategorySlice>,
    selectedCategoryId: Long?,
    onSelectCategory: (Long?) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = XTheme.colors
    val haptics = rememberXHaptics()
    val total = slices.sumOf { it.amountPaise }
    if (slices.isEmpty() || total <= 0L) {
        Text(
            text = "No expense data in this period.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.mutedForeground,
            modifier = Modifier.padding(vertical = 16.dp)
        )
        return
    }

    val displaySlices = remember(slices, colors.mutedForeground) {
        if (slices.size <= 6) {
            slices
        } else {
            val head = slices.take(5)
            val tailAmount = slices.drop(5).sumOf { it.amountPaise }
            if (tailAmount > 0L) {
                head + CategorySlice(
                    categoryId = OTHER_ROLLUP_CATEGORY_ID,
                    name = "Other (${slices.size - 5})",
                    amountPaise = tailAmount,
                    color = colors.mutedForeground
                )
            } else {
                head
            }
        }
    }

    var localOtherSelected by remember(slices) { mutableStateOf(false) }
    LaunchedEffect(selectedCategoryId) {
        if (selectedCategoryId != null) {
            localOtherSelected = false
        }
    }

    val sweepProgress = remember(displaySlices) { Animatable(0f) }
    LaunchedEffect(displaySlices) {
        sweepProgress.snapTo(0f)
        sweepProgress.animateTo(1f, tween(520))
    }

    val selectedSlice = when {
        localOtherSelected -> displaySlices.firstOrNull { it.categoryId == OTHER_ROLLUP_CATEGORY_ID }
        selectedCategoryId != null -> displaySlices.firstOrNull { it.categoryId == selectedCategoryId }
        else -> null
    }

    fun toggleSlice(slice: CategorySlice) {
        haptics.tick()
        if (slice.categoryId == OTHER_ROLLUP_CATEGORY_ID) {
            localOtherSelected = !localOtherSelected
            onSelectCategory(null)
        } else {
            localOtherSelected = false
            val currentlySelected = selectedCategoryId == slice.categoryId
            onSelectCategory(if (currentlySelected) null else slice.categoryId)
        }
    }

    val hasAnySelection = localOtherSelected || selectedCategoryId != null
    val sliceAlphas = displaySlices.map { slice ->
        val isSliceSelected = when {
            localOtherSelected -> slice.categoryId == OTHER_ROLLUP_CATEGORY_ID
            selectedCategoryId != null -> slice.categoryId == selectedCategoryId
            else -> false
        }
        val a by animateFloatAsState(
            targetValue = if (!hasAnySelection || isSliceSelected) 1f else 0.25f,
            animationSpec = tween(240),
            label = "donut_alpha_${slice.categoryId}"
        )
        a
    }
    val sliceStrokes = displaySlices.map { slice ->
        val isSliceSelected = when {
            localOtherSelected -> slice.categoryId == OTHER_ROLLUP_CATEGORY_ID
            selectedCategoryId != null -> slice.categoryId == selectedCategoryId
            else -> false
        }
        val s by animateFloatAsState(
            targetValue = if (isSliceSelected) 22f else 18f,
            animationSpec = tween(240),
            label = "donut_stroke_${slice.categoryId}"
        )
        s
    }

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(modifier = Modifier.size(132.dp), contentAlignment = Alignment.Center) {
            Canvas(
                modifier = Modifier
                    .size(124.dp)
                    .pointerInput(displaySlices, total, selectedCategoryId, localOtherSelected) {
                        detectTapGestures { offset ->
                            val cx = size.width / 2f
                            val cy = size.height / 2f
                            val dx = offset.x - cx
                            val dy = offset.y - cy
                            val dist = hypot(dx, dy)
                            val strokePx = 19.dp.toPx()
                            val radius = (size.width - strokePx) / 2f
                            val innerBound = (radius - strokePx / 2f - 8.dp.toPx()).coerceAtLeast(0f)
                            val outerBound = radius + strokePx / 2f + 8.dp.toPx()
                            if (dist < innerBound || dist > outerBound) {
                                localOtherSelected = false
                                onSelectCategory(null)
                                return@detectTapGestures
                            }
                            var angle = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat() + 90f
                            if (angle < 0f) angle += 360f
                            var acc = 0f
                            for (slice in displaySlices) {
                                val sweep = (slice.amountPaise.toFloat() / total.toFloat()) * 360f
                                if (angle >= acc && angle <= acc + sweep) {
                                    toggleSlice(slice)
                                    break
                                }
                                acc += sweep
                            }
                        }
                    }
            ) {
                val baseStroke = 18.dp.toPx()
                val arcSize = Size(size.width - baseStroke, size.height - baseStroke)
                val topLeft = Offset(baseStroke / 2f, baseStroke / 2f)
                var startAngle = -90f
                val progress = sweepProgress.value
                displaySlices.forEachIndexed { idx, slice ->
                    val rawSweep = (slice.amountPaise.toFloat() / total.toFloat()) * 360f
                    val sweep = rawSweep * progress
                    val alpha = sliceAlphas.getOrElse(idx) { 1f }
                    val strokeW = sliceStrokes.getOrElse(idx) { 18f }.dp.toPx()
                    if (sweep > 0.5f) {
                        drawArc(
                            color = slice.color.copy(alpha = alpha),
                            startAngle = startAngle,
                            sweepAngle = (sweep - 1.5f).coerceAtLeast(1f),
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokeW, cap = StrokeCap.Butt)
                        )
                    }
                    startAngle += rawSweep
                }
            }
            AnimatedContent(
                targetState = selectedSlice,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                label = "donut_center"
            ) { activeSlice ->
                Column(
                    modifier = Modifier.padding(horizontal = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (activeSlice != null) {
                        val pct = ((activeSlice.amountPaise * 100L) / total).toInt()
                        Text(
                            text = activeSlice.name,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.mutedForeground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = privacyMaskedMoney(MoneyUtils.formatInr(activeSlice.amountPaise)),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold).merge(TabularNumberStyle),
                            color = colors.foreground,
                            maxLines = 1
                        )
                        Text(
                            text = "$pct%",
                            style = MaterialTheme.typography.labelSmall.merge(TabularNumberStyle),
                            color = colors.primary
                        )
                    } else {
                        Text("Total", style = MaterialTheme.typography.labelSmall, color = colors.mutedForeground)
                        Text(
                            text = privacyMaskedMoney(MoneyUtils.formatInr(total)),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold).merge(TabularNumberStyle),
                            color = colors.foreground,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            displaySlices.forEach { slice ->
                val isSelected = when {
                    localOtherSelected -> slice.categoryId == OTHER_ROLLUP_CATEGORY_ID
                    else -> selectedCategoryId == slice.categoryId
                }
                val pct = ((slice.amountPaise * 100L) / total).toInt()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isSelected) colors.muted else Color.Transparent)
                        .clickable { toggleSlice(slice) }
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(slice.color)
                    )
                    Text(
                        text = slice.name,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                        ),
                        color = colors.foreground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "$pct%",
                        style = MaterialTheme.typography.labelSmall.merge(TabularNumberStyle),
                        color = colors.mutedForeground
                    )
                }
            }
        }
    }
}

@Composable
fun DailyBarsChart(
    points: List<DayBarPoint>,
    selectedEpochDay: Long?,
    onSelectDay: (Long?) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = XTheme.colors
    val maxVal = points.maxOfOrNull { it.amountPaise } ?: 0L
    if (points.isEmpty() || maxVal <= 0L) {
        Text(
            text = "No daily spending in this period.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.mutedForeground,
            modifier = Modifier.padding(vertical = 16.dp)
        )
        return
    }

    val listState = rememberLazyListState()
    LaunchedEffect(points) {
        if (points.isNotEmpty()) {
            listState.scrollToItem(points.lastIndex)
        }
    }

    val avgPaise = remember(points) {
        points.sumOf { it.amountPaise } / points.size.coerceAtLeast(1)
    }
    val avgRatio = (avgPaise.toFloat() / maxVal.toFloat()).coerceIn(0f, 1f)
    val selectedPoint = remember(points, selectedEpochDay) {
        selectedEpochDay?.let { day -> points.firstOrNull { it.epochDay == day } }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Daily avg ${privacyMaskedMoney(MoneyUtils.formatInr(avgPaise))}",
                style = MaterialTheme.typography.labelSmall.merge(TabularNumberStyle),
                color = colors.mutedForeground
            )
            if (points.size > 6) {
                Text(
                    text = "${points.size} active days · Swipe",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.mutedForeground
                )
            }
        }

        AnimatedVisibility(visible = selectedPoint != null) {
            selectedPoint?.let { pt ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.muted.copy(alpha = 0.7f))
                        .border(1.dp, colors.border, RoundedCornerShape(8.dp))
                        .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "${DateUtils.formatShortDate(pt.epochDay)} · ${privacyMaskedMoney(MoneyUtils.formatInr(pt.amountPaise))}",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold).merge(TabularNumberStyle),
                        color = colors.foreground
                    )
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .clickable { onSelectDay(null) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Clear day filter",
                            tint = colors.mutedForeground,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(104.dp)
                    .align(Alignment.TopStart)
            ) {
                if (avgRatio > 0f) {
                    val y = size.height * (1f - avgRatio)
                    drawLine(
                        color = colors.mutedForeground.copy(alpha = 0.45f),
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                    )
                }
            }

            LazyRow(
                state = listState,
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                items(points, key = { it.epochDay }) { pt ->
                    val targetRatio = (pt.amountPaise.toFloat() / maxVal.toFloat()).coerceIn(0.05f, 1f)
                    val animatedRatio by animateFloatAsState(
                        targetValue = targetRatio,
                        animationSpec = tween(340),
                        label = "day_bar_${pt.epochDay}"
                    )
                    val isSelected = selectedEpochDay == pt.epochDay
                    val barColor = when {
                        isSelected -> colors.destructive
                        selectedEpochDay != null -> colors.border
                        else -> colors.destructive.copy(alpha = 0.72f)
                    }
                    Column(
                        modifier = Modifier
                            .widthIn(min = 48.dp)
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isSelected) colors.muted.copy(alpha = 0.55f) else Color.Transparent)
                            .clickable { onSelectDay(if (isSelected) null else pt.epochDay) }
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Bottom
                    ) {
                        Box(
                            modifier = Modifier
                                .width(20.dp)
                                .height(100.dp),
                            contentAlignment = Alignment.BottomCenter
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(18.dp)
                                    .height((96f * animatedRatio).dp)
                                    .clip(RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp))
                                    .background(barColor)
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = pt.label,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                            ),
                            color = if (isSelected) colors.foreground else colors.mutedForeground,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

data class MonthlyCashflowPoint(
    val monthKey: String,
    val label: String,
    val incomePaise: Long,
    val expensePaise: Long
)

@Composable
fun SixMonthCashflowChart(
    points: List<MonthlyCashflowPoint>,
    modifier: Modifier = Modifier
) {
    val colors = XTheme.colors
    val maxVal = points.maxOfOrNull { maxOf(it.incomePaise, it.expensePaise) } ?: 0L
    if (points.isEmpty() || maxVal <= 0L) {
        Text(
            text = "No income or expense history in the last 6 months.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.mutedForeground,
            modifier = Modifier.padding(vertical = 16.dp)
        )
        return
    }

    var selectedIdx by remember(points) {
        val lastActive = points.indexOfLast { it.incomePaise > 0L || it.expensePaise > 0L }
        mutableIntStateOf(if (lastActive >= 0) lastActive else points.lastIndex)
    }
    val active = points.getOrNull(selectedIdx) ?: points.last()
    val avgExpense = remember(points) {
        val activeMonths = points.filter { it.incomePaise > 0L || it.expensePaise > 0L }
        if (activeMonths.isEmpty()) 0L else activeMonths.map { it.expensePaise }.average().toLong()
    }
    val net = active.incomePaise - active.expensePaise

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("six_month_cashflow_chart"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Selected month readout banner
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(colors.muted.copy(alpha = 0.65f))
                .border(1.dp, colors.border.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = active.label,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.foreground
                )
                Text(
                    text = "Net ${MoneyUtils.formatInr(net, showPlus = net > 0L)}",
                    style = MaterialTheme.typography.labelSmall.merge(TabularNumberStyle),
                    color = if (net >= 0L) colors.success else colors.mutedForeground
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Column(horizontalAlignment = Alignment.End) {
                    Text("In", style = MaterialTheme.typography.labelSmall, color = colors.mutedForeground)
                    Text(
                        text = MoneyUtils.formatInr(active.incomePaise),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold).merge(TabularNumberStyle),
                        color = if (active.incomePaise > 0L) colors.success else colors.mutedForeground
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("Out", style = MaterialTheme.typography.labelSmall, color = colors.mutedForeground)
                    Text(
                        text = MoneyUtils.formatInr(active.expensePaise),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold).merge(TabularNumberStyle),
                        color = if (active.expensePaise > 0L) colors.destructive else colors.mutedForeground
                    )
                }
            }
        }

        // Paired bars for each month
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(142.dp)
                .padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            points.forEachIndexed { idx, pt ->
                val isSelected = idx == selectedIdx
                val targetInc = if (pt.incomePaise > 0L) (pt.incomePaise.toFloat() / maxVal.toFloat()).coerceIn(0.06f, 1f) else 0f
                val targetExp = if (pt.expensePaise > 0L) (pt.expensePaise.toFloat() / maxVal.toFloat()).coerceIn(0.06f, 1f) else 0f
                val incRatio by animateFloatAsState(targetValue = targetInc, animationSpec = tween(340), label = "inc_$idx")
                val expRatio by animateFloatAsState(targetValue = targetExp, animationSpec = tween(340), label = "exp_$idx")
                val barAlpha = if (isSelected) 1f else 0.55f

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isSelected) colors.muted.copy(alpha = 0.55f) else Color.Transparent)
                        .clickable { selectedIdx = idx }
                        .padding(vertical = 4.dp, horizontal = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(104.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        // Income bar
                        Box(
                            modifier = Modifier
                                .width(10.dp)
                                .height(if (incRatio > 0f) (98f * incRatio).dp else 2.dp)
                                .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                                .background(
                                    if (incRatio > 0f) colors.success.copy(alpha = barAlpha)
                                    else colors.border.copy(alpha = 0.45f)
                                )
                        )
                        // Expense bar
                        Box(
                            modifier = Modifier
                                .width(10.dp)
                                .height(if (expRatio > 0f) (98f * expRatio).dp else 2.dp)
                                .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                                .background(
                                    if (expRatio > 0f) colors.destructive.copy(alpha = barAlpha)
                                    else colors.border.copy(alpha = 0.45f)
                                )
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = pt.label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                        ),
                        color = if (isSelected) colors.foreground else colors.mutedForeground,
                        maxLines = 1
                    )
                }
            }
        }

        // Legend + active-month average spend
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(colors.success))
                    Text("Income", style = MaterialTheme.typography.labelSmall, color = colors.mutedForeground)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(colors.destructive))
                    Text("Expense", style = MaterialTheme.typography.labelSmall, color = colors.mutedForeground)
                }
            }
            Text(
                text = "Avg out ${MoneyUtils.formatInr(avgExpense)}/mo",
                style = MaterialTheme.typography.labelSmall.merge(TabularNumberStyle),
                color = colors.mutedForeground
            )
        }
    }
}

@Composable
fun TrendSparkline(
    values: List<Long>,
    modifier: Modifier = Modifier,
    lineColor: Color = XTheme.colors.foreground
) {
    if (values.size < 2) return
    val maxV = values.maxOrNull() ?: 1L
    val minV = values.minOrNull() ?: 0L
    val range = (maxV - minV).coerceAtLeast(1L).toFloat()

    Canvas(modifier = modifier.height(26.dp).fillMaxWidth()) {
        val path = Path()
        val stepX = size.width / (values.size - 1).coerceAtLeast(1)
        values.forEachIndexed { idx, v ->
            val x = idx * stepX
            val y = size.height - ((v - minV).toFloat() / range) * (size.height - 4f) - 2f
            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path = path,
            color = lineColor,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
        )
    }
}

