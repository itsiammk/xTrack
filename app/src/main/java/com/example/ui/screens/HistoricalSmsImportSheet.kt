package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.sms.HistoricalSmsPreview
import com.example.domain.sms.HistoricalSmsProgress
import com.example.domain.util.DateUtils
import com.example.ui.components.XBadge
import com.example.ui.components.XBadgeVariant
import com.example.ui.components.XButton
import com.example.ui.components.XButtonVariant
import com.example.ui.components.XCard
import com.example.ui.components.XDatePickerSheet
import com.example.ui.components.XSegmentedControl
import com.example.ui.components.XSeparator
import com.example.ui.components.XSheet
import com.example.ui.components.XSwitch
import com.example.ui.theme.TabularNumberStyle
import com.example.ui.theme.XTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoricalSmsImportSheet(
    todayEpochDay: Long = DateUtils.todayEpochDay(),
    isScanningPreview: Boolean,
    preview: HistoricalSmsPreview?,
    progress: HistoricalSmsProgress?,
    errorMessage: String?,
    onPreview: (monthsBack: Int) -> Unit,
    onPreviewCustomRange: (startEpochDay: Long, endEpochDay: Long) -> Unit,
    onStartImport: (allowGeminiFallback: Boolean) -> Unit,
    onResetPreview: () -> Unit,
    onOpenInbox: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = XTheme.colors
    // 0 = 3 months, 1 = 6 months, 2 = Custom range
    var rangeModeIdx by remember { mutableIntStateOf(0) }
    var customStartDay by remember(todayEpochDay) {
        mutableLongStateOf(DateUtils.addMonths(todayEpochDay, -1))
    }
    var customEndDay by remember(todayEpochDay) { mutableLongStateOf(todayEpochDay) }
    var pickingStartDate by remember { mutableStateOf(false) }
    var pickingEndDate by remember { mutableStateOf(false) }
    var allowGeminiFallback by remember { mutableStateOf(true) }

    val normalizedStart = minOf(customStartDay, customEndDay)
    val normalizedEnd = maxOf(customStartDay, customEndDay)

    val subtitleText = when {
        progress != null && progress.isFinished -> "Historical scan complete · ready in Inbox"
        progress != null -> "Preparing SMS drafts for Inbox approval…"
        preview != null -> "Review matched counts before queuing in Inbox"
        else -> "Scan the last 3 months, 6 months, or any custom date range"
    }

    XSheet(
        onDismiss = {
            if (progress == null || progress.isFinished) onDismiss()
        },
        title = "Scan Old SMS",
        subtitle = subtitleText,
        scrollable = true
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!errorMessage.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.destructiveMuted)
                        .border(1.dp, colors.destructive.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                        .padding(12.dp)
                ) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.destructive
                    )
                }
            }

            when {
                // 3. Importing or Complete state
                progress != null -> {
                    val ratio = if (progress.total > 0) {
                        (progress.processed.toFloat() / progress.total.toFloat()).coerceIn(0f, 1f)
                    } else if (progress.isFinished) 1f else 0f

                    XCard {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    if (progress.isFinished) {
                                        Icon(
                                            imageVector = Icons.Outlined.CheckCircleOutline,
                                            contentDescription = null,
                                            tint = colors.success,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    } else {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp,
                                            color = colors.primary
                                        )
                                    }
                                    Text(
                                        text = progress.phase,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = colors.foreground
                                    )
                                }
                                Text(
                                    text = "${progress.processed}/${progress.total}",
                                    style = MaterialTheme.typography.labelMedium.merge(TabularNumberStyle),
                                    color = colors.mutedForeground
                                )
                            }

                            LinearProgressIndicator(
                                progress = { ratio },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                                color = if (progress.isFinished) colors.success else colors.primary,
                                trackColor = colors.muted
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                HistoricalStatTile(
                                    label = "In Inbox",
                                    value = progress.needsReview.toString(),
                                    color = if (progress.needsReview > 0) colors.primary else colors.foreground,
                                    modifier = Modifier.weight(1f)
                                )
                                HistoricalStatTile(
                                    label = "Dup merged",
                                    value = progress.mergedDuplicates.toString(),
                                    color = colors.mutedForeground,
                                    modifier = Modifier.weight(1f)
                                )
                                HistoricalStatTile(
                                    label = "Templates",
                                    value = progress.templatesLearned.toString(),
                                    color = colors.success,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    if (progress.isFinished) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (progress.needsReview > 0) {
                                XButton(
                                    onClick = onOpenInbox,
                                    variant = XButtonVariant.Outline,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("historical_sms_open_inbox_button")
                                ) {
                                    Text("Approve in Inbox (${progress.needsReview})")
                                }
                            }
                            XButton(
                                onClick = onDismiss,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("historical_sms_done_button")
                            ) {
                                Text("Done")
                            }
                        }
                    }
                }

                // 2. Preview ready state
                preview != null -> {
                    XCard {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${preview.rangeLabel} scan",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = colors.foreground,
                                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                XBadge(
                                    text = "${preview.candidates.size} ready",
                                    variant = if (preview.candidates.isNotEmpty()) XBadgeVariant.Success else XBadgeVariant.Secondary
                                )
                            }

                            PreviewMetricRow("Total SMS inspected", preview.totalSmsRead.toString())
                            PreviewMetricRow("Bank / UPI transaction alerts", preview.bankUpiMatched.toString())
                            PreviewMetricRow("Already imported (skipped)", preview.alreadyImportedOrDup.toString())
                            XSeparator()
                            PreviewMetricRow(
                                label = "Matched offline by templates",
                                value = preview.readyLocalCount.toString(),
                                valueColor = colors.success
                            )
                            PreviewMetricRow(
                                label = if (allowGeminiFallback) "New formats (Gemini AI + learn)" else "Unmatched (queued in Inbox)",
                                value = preview.needsAiCount.toString(),
                                valueColor = if (preview.needsAiCount > 0) colors.primary else colors.mutedForeground
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.muted.copy(alpha = 0.5f))
                            .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AutoAwesome,
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Column {
                                Text(
                                    text = "Use Gemini AI for unmatched formats",
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                    color = colors.foreground
                                )
                                Text(
                                    text = "Learns local templates; OTPs never leave device",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.mutedForeground
                                )
                            }
                        }
                        XSwitch(
                            checked = allowGeminiFallback,
                            onCheckedChange = { allowGeminiFallback = it },
                            modifier = Modifier.testTag("historical_sms_ai_switch")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        XButton(
                            onClick = onResetPreview,
                            variant = XButtonVariant.Outline,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("historical_sms_change_range_button")
                        ) {
                            Text("Change range")
                        }
                        XButton(
                            onClick = { onStartImport(allowGeminiFallback) },
                            enabled = preview.candidates.isNotEmpty(),
                            modifier = Modifier
                                .weight(1.4f)
                                .testTag("historical_sms_start_import_button")
                        ) {
                            Text(
                                if (preview.candidates.isNotEmpty()) {
                                    "Import ${preview.candidates.size} SMS"
                                } else {
                                    "Nothing new"
                                }
                            )
                        }
                    }
                }

                // 1. Config & Range Selection state
                else -> {
                    Text(
                        text = "Select time range",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.foreground
                    )
                    XSegmentedControl(
                        options = listOf("Last 3 months", "Last 6 months", "Custom"),
                        selectedIndex = rangeModeIdx,
                        onSelect = { rangeModeIdx = it },
                        modifier = Modifier.testTag("historical_sms_range_segment")
                    )

                    if (rangeModeIdx == 2) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            DateRangePickBox(
                                label = "From date",
                                dateText = DateUtils.formatShortDate(normalizedStart),
                                onClick = { pickingStartDate = true },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("historical_sms_from_date_button")
                            )
                            DateRangePickBox(
                                label = "To date",
                                dateText = DateUtils.formatShortDate(normalizedEnd),
                                onClick = { pickingEndDate = true },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("historical_sms_to_date_button")
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.successMuted)
                            .border(1.dp, colors.success.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = null,
                            tint = colors.success,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Queue in Inbox before saving",
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.foreground
                            )
                            Text(
                                text = "Personal chats, OTPs, and promo SMS are filtered out on your phone. Matched alerts go to Inbox for your approval.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.mutedForeground
                            )
                        }
                    }

                    Spacer(Modifier.height(2.dp))
                    XButton(
                        onClick = {
                            when (rangeModeIdx) {
                                0 -> onPreview(3)
                                1 -> onPreview(6)
                                else -> onPreviewCustomRange(normalizedStart, normalizedEnd)
                            }
                        },
                        enabled = !isScanningPreview,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("historical_sms_preview_button")
                    ) {
                        if (isScanningPreview) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = colors.primaryForeground
                            )
                            Text("Scanning SMS inbox…")
                        } else {
                            Icon(Icons.Outlined.History, contentDescription = null, modifier = Modifier.size(18.dp))
                            val btnLabel = when (rangeModeIdx) {
                                0 -> "Preview 3-month SMS"
                                1 -> "Preview 6-month SMS"
                                else -> "Preview ${DateUtils.formatShortDate(normalizedStart)} – ${DateUtils.formatShortDate(normalizedEnd)}"
                            }
                            Text(btnLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }

    if (pickingStartDate) {
        XDatePickerSheet(
            title = "Scan from date",
            initialEpochDay = normalizedStart,
            onSelect = { day ->
                val clamped = day.coerceAtMost(todayEpochDay)
                customStartDay = clamped
                if (clamped > customEndDay) customEndDay = clamped
            },
            onDismiss = { pickingStartDate = false }
        )
    }
    if (pickingEndDate) {
        XDatePickerSheet(
            title = "Scan to date",
            initialEpochDay = normalizedEnd,
            onSelect = { day ->
                val clamped = day.coerceAtMost(todayEpochDay)
                customEndDay = clamped
                if (clamped < customStartDay) customStartDay = clamped
            },
            onDismiss = { pickingEndDate = false }
        )
    }
}

@Composable
private fun DateRangePickBox(
    label: String,
    dateText: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = XTheme.colors
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(shape)
            .background(colors.inputBackground)
            .border(1.dp, colors.border, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = Icons.Outlined.CalendarToday,
            contentDescription = label,
            tint = colors.primary,
            modifier = Modifier.size(16.dp)
        )
        Column {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = colors.mutedForeground
            )
            Text(
                text = dateText,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                color = colors.foreground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PreviewMetricRow(
    label: String,
    value: String,
    valueColor: Color = XTheme.colors.foreground
) {
    val colors = XTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = colors.mutedForeground
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold).merge(TabularNumberStyle),
            color = valueColor
        )
    }
}

@Composable
private fun HistoricalStatTile(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    val colors = XTheme.colors
    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(colors.muted.copy(alpha = 0.5f))
            .border(1.dp, colors.border, shape)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold).merge(TabularNumberStyle),
            color = color
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = colors.mutedForeground
        )
    }
}
