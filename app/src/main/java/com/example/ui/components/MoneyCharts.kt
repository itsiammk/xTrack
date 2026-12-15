package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.util.MoneyUtils
import com.example.ui.theme.TabularNumberStyle
import com.example.ui.theme.XTheme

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

@Composable
fun CategoryDonutChart(
    slices: List<CategorySlice>,
    selectedCategoryId: Long?,
    onSelectCategory: (Long?) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = XTheme.colors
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

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(modifier = Modifier.size(124.dp), contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.size(116.dp)) {
                val strokeWidth = 18.dp.toPx()
                val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
                val topLeft = Offset(strokeWidth / 2f, strokeWidth / 2f)
                var startAngle = -90f
                slices.forEach { slice ->
                    val sweep = (slice.amountPaise.toFloat() / total.toFloat()) * 360f
                    val alpha = if (selectedCategoryId == null || selectedCategoryId == slice.categoryId) 1f else 0.25f
                    drawArc(
                        color = slice.color.copy(alpha = alpha),
                        startAngle = startAngle,
                        sweepAngle = (sweep - 1.5f).coerceAtLeast(1f),
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
                    )
                    startAngle += sweep
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Total", style = MaterialTheme.typography.labelSmall, color = colors.mutedForeground)
                Text(
                    text = MoneyUtils.formatInr(total),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold).merge(TabularNumberStyle),
                    color = colors.foreground
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            slices.take(6).forEach { slice ->
                val isSelected = selectedCategoryId == slice.categoryId
                val pct = ((slice.amountPaise * 100L) / total).toInt()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (isSelected) colors.muted else Color.Transparent)
                        .clickable {
                            onSelectCategory(if (isSelected) null else slice.categoryId)
                        }
                        .padding(horizontal = 6.dp, vertical = 4.dp),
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

    val visiblePoints = points.takeLast(14)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(136.dp)
            .padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        visiblePoints.forEach { pt ->
            val ratio = (pt.amountPaise.toFloat() / maxVal.toFloat()).coerceIn(0.05f, 1f)
            val isSelected = selectedEpochDay == pt.epochDay
            val barColor = when {
                isSelected -> colors.primary
                selectedEpochDay != null -> colors.border
                else -> colors.foreground.copy(alpha = 0.78f)
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable { onSelectDay(if (isSelected) null else pt.epochDay) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Bottom
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(104.dp),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.75f)
                            .height((100 * ratio).dp)
                            .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                            .background(barColor)
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = pt.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isSelected) colors.foreground else colors.mutedForeground,
                    maxLines = 1
                )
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
    val avgExpense = points.map { it.expensePaise }.average().toLong()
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
                        color = colors.foreground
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
                val incRatio = if (pt.incomePaise > 0L) (pt.incomePaise.toFloat() / maxVal.toFloat()).coerceIn(0.06f, 1f) else 0f
                val expRatio = if (pt.expensePaise > 0L) (pt.expensePaise.toFloat() / maxVal.toFloat()).coerceIn(0.06f, 1f) else 0f
                val barAlpha = if (isSelected) 1f else 0.55f

                Column(
                    modifier = Modifier
                        .weight(1f)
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
                                    if (expRatio > 0f) colors.primary.copy(alpha = barAlpha)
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

        // Legend + 6-mo average spend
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
                    Box(Modifier.size(8.dp).clip(CircleShape).background(colors.primary))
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
