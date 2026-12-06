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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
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
