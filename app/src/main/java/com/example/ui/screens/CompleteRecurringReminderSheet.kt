package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.EventRepeat
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.ReminderEntity
import com.example.data.local.ReminderRepeat
import com.example.domain.util.DateUtils
import com.example.ui.components.XBadge
import com.example.ui.components.XBadgeVariant
import com.example.ui.components.XButton
import com.example.ui.components.XButtonVariant
import com.example.ui.components.XSheet
import com.example.ui.theme.XTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CompleteRecurringReminderSheet(
    reminder: ReminderEntity,
    onConfirm: (scheduleNext: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = XTheme.colors
    var step by remember(reminder.id, reminder.epochDay) { mutableIntStateOf(1) }

    val anchor = remember(reminder) {
        if (reminder.anchorDay in 1..31) reminder.anchorDay
        else DateUtils.epochDayToYmd(reminder.epochDay).third
    }
    val nextEpochDay = remember(reminder, anchor) {
        DateUtils.nextReminderEpochDay(reminder.epochDay, reminder.repeat, anchor)
    }
    val periodWord = when (reminder.repeat) {
        ReminderRepeat.DAILY -> "day"
        ReminderRepeat.WEEKLY -> "week"
        ReminderRepeat.MONTHLY -> "month"
        ReminderRepeat.YEARLY -> "year"
        else -> "cycle"
    }
    val repeatBadge = when (reminder.repeat) {
        ReminderRepeat.DAILY -> "Daily"
        ReminderRepeat.WEEKLY -> "Every ${DateUtils.dayOfWeekShortName(reminder.epochDay)}"
        ReminderRepeat.MONTHLY -> "Monthly · ${DateUtils.formatOrdinalDay(anchor)}"
        ReminderRepeat.YEARLY -> "Yearly"
        else -> "Repeating"
    }
    val currentDateText = "${DateUtils.formatShortDate(reminder.epochDay)} · ${DateUtils.formatTime12h(reminder.timeOfDay)}"
    val nextDateText = "${DateUtils.formatShortDate(nextEpochDay)} · ${DateUtils.formatTime12h(reminder.timeOfDay)}"

    XSheet(
        onDismiss = onDismiss,
        title = if (step == 1) "Complete this reminder?" else "Schedule for upcoming $periodWord?",
        subtitle = if (step == 1) {
            "Verify completion before updating your recurring schedule."
        } else {
            "Choose whether to bring this reminder back for the upcoming $periodWord."
        },
        scrollable = true
    ) {
        if (step == 1) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.muted.copy(alpha = 0.55f))
                        .border(1.dp, colors.border, RoundedCornerShape(12.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = reminder.title,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.foreground,
                            modifier = Modifier.weight(1f)
                        )
                        XBadge(
                            text = repeatBadge,
                            variant = XBadgeVariant.Outline,
                            leadingIcon = Icons.Outlined.Repeat
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CalendarToday,
                            contentDescription = null,
                            tint = colors.mutedForeground,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = currentDateText,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.mutedForeground
                        )
                    }
                    if (!reminder.note.isNullOrBlank()) {
                        Text(
                            text = reminder.note,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.mutedForeground
                        )
                    }
                }

                Text(
                    text = "This occurrence will be saved to Completed history with all details.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.mutedForeground
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    XButton(
                        onClick = onDismiss,
                        variant = XButtonVariant.Outline,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("verify_reminder_cancel")
                    ) {
                        Text("Not yet")
                    }
                    XButton(
                        onClick = { step = 2 },
                        modifier = Modifier
                            .weight(1.35f)
                            .testTag("verify_reminder_continue")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircleOutline,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Text("Yes, completed")
                    }
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.muted.copy(alpha = 0.55f))
                        .border(1.dp, colors.border, RoundedCornerShape(12.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.EventRepeat,
                            contentDescription = null,
                            tint = colors.foreground,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Upcoming $periodWord",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.mutedForeground
                        )
                    }
                    Text(
                        text = reminder.title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.foreground
                    )
                    Text(
                        text = "Next scheduled: $nextDateText",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.foreground
                    )
                }

                Text(
                    text = "Do you want to have this reminder again in the upcoming $periodWord?",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.foreground
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    XButton(
                        onClick = { onConfirm(true) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("confirm_complete_and_repeat")
                    ) {
                        Text("Yes, schedule for ${DateUtils.formatShortDate(nextEpochDay)}")
                    }
                    XButton(
                        onClick = { onConfirm(false) },
                        variant = XButtonVariant.Outline,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("confirm_complete_only")
                    ) {
                        Text("No, complete without repeating")
                    }
                    Spacer(Modifier.height(2.dp))
                }
            }
        }
    }
}
