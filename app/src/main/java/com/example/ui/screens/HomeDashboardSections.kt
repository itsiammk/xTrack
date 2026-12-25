package com.example.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AlarmOff
import androidx.compose.material.icons.outlined.CardGiftcard
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.HourglassBottom
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ai.RuleParser
import com.example.data.local.AccountEntity
import com.example.data.local.BuyDueType
import com.example.data.local.BuyItemEntity
import com.example.data.local.ReminderEntity
import com.example.data.local.TodoEntity
import com.example.domain.BeforeYouPayHint
import com.example.domain.BuyVoucherMatch
import com.example.domain.SmartInsightsEngine
import com.example.domain.SmartNudge
import com.example.domain.SmartNudgeKind
import com.example.domain.util.CreditCardCycleInfo
import com.example.domain.util.CreditCardCycleUtils
import com.example.domain.util.DateUtils
import com.example.domain.util.MoneyUtils
import com.example.rewards.ExpiringRewardSummary
import com.example.ui.AddSheetRequest
import com.example.ui.components.XBadge
import com.example.ui.components.XBadgeVariant
import com.example.ui.components.XButton
import com.example.ui.components.XButtonSize
import com.example.ui.components.XButtonVariant
import com.example.ui.components.XCard
import com.example.ui.components.XCheckbox
import com.example.ui.components.XChip
import com.example.ui.components.XCelebrationSweep
import com.example.ui.components.XSeparator
import com.example.ui.components.privacyMaskedMoney
import com.example.ui.components.rememberXHaptics
import com.example.ui.theme.TabularNumberStyle
import com.example.ui.theme.XTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.Locale

internal sealed interface TodayUnifiedRow {
    val key: String

    data class Rem(val entity: ReminderEntity) : TodayUnifiedRow {
        override val key: String get() = "r_${entity.id}"
    }

    data class Td(val entity: TodoEntity) : TodayUnifiedRow {
        override val key: String get() = "t_${entity.id}"
    }

    data class Buy(val entity: BuyItemEntity) : TodayUnifiedRow {
        override val key: String get() = "b_${entity.id}"
    }

    data class CardDue(val account: AccountEntity, val info: CreditCardCycleInfo, val daysLeft: Int) : TodayUnifiedRow {
        override val key: String get() = "c_${account.id}"
    }

    data class ExpiringPerk(val summary: ExpiringRewardSummary) : TodayUnifiedRow {
        override val key: String get() = "p_${summary.offerId}"
    }
}

@Composable
internal fun HomeExactAlarmBanner(
    onEnableClick: () -> Unit
) {
    val colors = XTheme.colors
    XCard(contentPadding = 12.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.warningMuted),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.AlarmOff,
                    contentDescription = null,
                    tint = colors.warning,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Exact reminder permission off",
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.foreground
                )
                Text(
                    text = "Allow exact alarms so bill & medicine alerts fire on time.",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.mutedForeground
                )
            }
            XButton(
                onClick = onEnableClick,
                variant = XButtonVariant.Outline,
                size = XButtonSize.Sm,
                modifier = Modifier.testTag("home_enable_exact_alarm_btn")
            ) {
                Text("Enable")
            }
        }
    }
}

@Composable
internal fun HomeSmartNudgesStrip(
    nudges: List<SmartNudge>,
    onNudgeAction: (SmartNudge) -> Unit,
    onDismissNudge: (String) -> Unit
) {
    if (nudges.isEmpty()) return
    val colors = XTheme.colors
    val dimens = XTheme.dimens
    Column(verticalArrangement = Arrangement.spacedBy(dimens.itemSpacing)) {
        nudges.take(2).forEach { nudge ->
            val accent = when (nudge.kind) {
                SmartNudgeKind.EXPIRY_RESCUE -> colors.warning
                SmartNudgeKind.SALARY_RESET -> colors.success
                SmartNudgeKind.SUBSCRIPTION_RADAR -> colors.destructive
                else -> colors.primary
            }
            val mutedBg = when (nudge.kind) {
                SmartNudgeKind.EXPIRY_RESCUE -> colors.warningMuted
                SmartNudgeKind.SALARY_RESET -> colors.successMuted
                SmartNudgeKind.SUBSCRIPTION_RADAR -> colors.destructiveMuted
                else -> colors.primary.copy(alpha = 0.12f)
            }
            XCard(contentPadding = 12.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height(38.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(accent)
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = nudge.title,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.foreground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = nudge.subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.mutedForeground,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .clip(RoundedCornerShape(dimens.controlRadius))
                            .clickable { onNudgeAction(nudge) }
                            .testTag("nudge_cta_${nudge.kind.name.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(dimens.controlRadius))
                                .background(mutedBg)
                                .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(dimens.controlRadius))
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = nudge.ctaLabel,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = accent,
                                maxLines = 1
                            )
                        }
                    }
                    if (nudge.dismissible) {
                        IconButton(
                            onClick = { onDismissNudge(nudge.id) },
                            modifier = Modifier.size(48.dp).testTag("nudge_dismiss_${nudge.kind.name.lowercase()}")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Dismiss nudge",
                                tint = colors.mutedForeground,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun HomeTodayUnifiedSection(
    today: Long,
    reminders: List<ReminderEntity>,
    todos: List<TodoEntity>,
    buyItems: List<BuyItemEntity>,
    dueSoonCards: List<Triple<AccountEntity, CreditCardCycleInfo, Int>>,
    expiringRewards: List<ExpiringRewardSummary>,
    buyVoucherMatches: Map<Long, BuyVoucherMatch>,
    beforeYouPayHints: Map<Long, BeforeYouPayHint>,
    monthlyIncomeHintPaise: Long,
    onViewAllPlan: () -> Unit,
    onViewAllBuy: () -> Unit,
    onOpenAdd: (AddSheetRequest) -> Unit,
    onToggleReminder: (ReminderEntity) -> Unit,
    onSnoozeReminder: (ReminderEntity, Long, String) -> Unit,
    onToggleTodo: (TodoEntity) -> Unit,
    onToggleBuy: (BuyItemEntity) -> Unit,
    onOpenCooldownDialog: (BuyItemEntity) -> Unit,
    onOpenMoney: () -> Unit,
    onOpenRewards: () -> Unit
) {
    val colors = XTheme.colors
    val dimens = XTheme.dimens
    val xHaptics = rememberXHaptics()
    val scope = rememberCoroutineScope()
    val completingKeys = remember { mutableStateListOf<String>() }
    var filterTab by rememberSaveable { mutableIntStateOf(0) } // 0=Now, 1=Buy, 2=To-do, 3=Reminders

    val tomorrow = today + 1L
    val activeReminders = remember(reminders) {
        reminders.filter { !it.done }.sortedWith(compareBy<ReminderEntity> { it.epochDay }.thenBy { it.timeOfDay })
    }
    val dueSoonReminders = remember(activeReminders, tomorrow) {
        activeReminders.filter { it.epochDay <= tomorrow }
    }
    val activeTodos = remember(todos) {
        todos.filter { !it.done }.sortedBy { it.dueEpochDay ?: Long.MAX_VALUE }
    }
    val dueSoonTodos = remember(activeTodos, tomorrow) {
        activeTodos.filter { it.dueEpochDay != null && it.dueEpochDay <= tomorrow }
    }
    val activeBuys = remember(buyItems) {
        buyItems.filter { !it.done }.sortedBy {
            when (it.dueType) {
                BuyDueType.TODAY -> 0
                BuyDueType.WEEK -> 1
                BuyDueType.MONTH -> 2
                BuyDueType.DATE -> 3
                else -> 4
            }
        }
    }

    val allNowRows = remember(dueSoonReminders, dueSoonTodos, dueSoonCards, expiringRewards, activeBuys) {
        buildList<TodayUnifiedRow> {
            dueSoonReminders.forEach { add(TodayUnifiedRow.Rem(it)) }
            dueSoonTodos.forEach { add(TodayUnifiedRow.Td(it)) }
            dueSoonCards.forEach { (acc, info, days) -> add(TodayUnifiedRow.CardDue(acc, info, days)) }
            expiringRewards.forEach { add(TodayUnifiedRow.ExpiringPerk(it)) }
            activeBuys.filter { it.dueType == BuyDueType.TODAY || (it.dueEpochDay != null && it.dueEpochDay <= today) }
                .forEach { add(TodayUnifiedRow.Buy(it)) }
            if (size < 5) {
                activeBuys.filter { it.dueType != BuyDueType.TODAY && (it.dueEpochDay == null || it.dueEpochDay > today) }
                    .forEach { add(TodayUnifiedRow.Buy(it)) }
            }
        }
    }

    val selectedRows: List<TodayUnifiedRow> = remember(filterTab, allNowRows, activeBuys, activeTodos, activeReminders) {
        when (filterTab) {
            1 -> activeBuys.map { TodayUnifiedRow.Buy(it) }
            2 -> activeTodos.map { TodayUnifiedRow.Td(it) }
            3 -> activeReminders.map { TodayUnifiedRow.Rem(it) }
            else -> allNowRows
        }
    }
    val visibleRows = remember(selectedRows) { selectedRows.take(5) }
    val remainingCount = (selectedRows.size - visibleRows.size).coerceAtLeast(0)

    LaunchedEffect(visibleRows) {
        val activeKeys = visibleRows.map { it.key }.toSet()
        completingKeys.removeAll { it !in activeKeys }
    }

    Column(verticalArrangement = Arrangement.spacedBy((6f * dimens.scale).dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(dimens.itemSpacing)
            ) {
                Box(
                    modifier = Modifier
                        .size((26f * dimens.scale).dp)
                        .clip(RoundedCornerShape(dimens.controlRadius))
                        .background(if (allNowRows.isEmpty()) colors.successMuted else colors.primary.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (allNowRows.isEmpty()) Icons.Outlined.EventAvailable else Icons.Outlined.NotificationsActive,
                        contentDescription = null,
                        tint = if (allNowRows.isEmpty()) colors.success else colors.primary,
                        modifier = Modifier.size(dimens.iconSm)
                    )
                }
                Text(
                    text = "Today",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.foreground
                )
                if (allNowRows.isNotEmpty()) {
                    XBadge(text = "${allNowRows.size}", variant = XBadgeVariant.Secondary)
                }
            }
            Row(
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .clickable {
                        if (filterTab == 1) onViewAllBuy() else onViewAllPlan()
                    }
                    .padding(horizontal = dimens.chipHorizontalPad, vertical = dimens.tightSpacing)
                    .testTag("home_today_view_all"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy((2f * dimens.scale).dp)
            ) {
                Text(
                    text = "View all",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                    color = colors.mutedForeground
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = "View all in Plan",
                    tint = colors.mutedForeground,
                    modifier = Modifier.size(dimens.iconSm)
                )
            }
        }

        // Unified filter pills: Now | Buy | To-do | Reminders
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(
                "Now" to allNowRows.size,
                "Buy" to activeBuys.size,
                "To-do" to activeTodos.size,
                "Reminders" to activeReminders.size
            ).forEachIndexed { idx, (label, count) ->
                XChip(
                    label = if (count > 0) "$label ($count)" else label,
                    selected = filterTab == idx,
                    onClick = { filterTab = idx },
                    modifier = Modifier.testTag("today_filter_${label.lowercase()}")
                )
            }
        }

        if (visibleRows.isEmpty()) {
            if (filterTab == 0) {
                XCelebrationSweep(
                    title = "All caught up",
                    subtitle = "Nothing urgent right now",
                    triggerKey = "today_caught_up_$today"
                )
            } else {
                XCard(contentPadding = dimens.cardPadding) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(dimens.sectionSpacing)
                    ) {
                        Box(
                            modifier = Modifier
                                .size((30f * dimens.scale).dp)
                                .clip(CircleShape)
                                .background(colors.successMuted),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CheckCircleOutline,
                                contentDescription = null,
                                tint = colors.success,
                                modifier = Modifier.size(dimens.iconSm)
                            )
                        }
                        Text(
                            text = when (filterTab) {
                                1 -> "Buy list is empty"
                                2 -> "No pending to-dos"
                                else -> "No upcoming reminders"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.mutedForeground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        XButton(
                            onClick = {
                                val tab = when (filterTab) {
                                    1 -> RuleParser.ManualTab.BUY
                                    2 -> RuleParser.ManualTab.TODO
                                    else -> RuleParser.ManualTab.REMINDER
                                }
                                onOpenAdd(AddSheetRequest(tab))
                            },
                            variant = XButtonVariant.Outline,
                            size = XButtonSize.Sm,
                            modifier = Modifier.testTag("today_empty_add_btn")
                        ) {
                            Text("Add")
                        }
                    }
                }
            }
        } else {
            Text(
                text = "Today & upcoming",
                style = MaterialTheme.typography.titleMedium,
                color = colors.foreground,
                modifier = Modifier.padding(horizontal = 2.dp)
            )
            XCard(contentPadding = (4f * dimens.scale).dp) {
                Column(
                    modifier = Modifier.animateContentSize(animationSpec = tween(220))
                ) {
                    var lastGroup: String? = null
                    visibleRows.forEachIndexed { rowIdx, row ->
                        val groupLabel = when (row) {
                            is TodayUnifiedRow.Rem -> when {
                                row.entity.epochDay < today -> "Overdue"
                                row.entity.epochDay == today -> "Today"
                                row.entity.epochDay == today + 1L -> "Tomorrow"
                                else -> "Upcoming"
                            }
                            is TodayUnifiedRow.Td -> {
                                val d = row.entity.dueEpochDay
                                when {
                                    d != null && d < today -> "Overdue"
                                    d == today -> "Today"
                                    d == today + 1L -> "Tomorrow"
                                    else -> "Upcoming"
                                }
                            }
                            is TodayUnifiedRow.Buy -> when {
                                row.entity.dueType == BuyDueType.TODAY || (row.entity.dueEpochDay != null && row.entity.dueEpochDay <= today) -> "Today"
                                row.entity.dueEpochDay == today + 1L -> "Tomorrow"
                                else -> "Upcoming"
                            }
                            is TodayUnifiedRow.CardDue -> when {
                                row.daysLeft < 0 -> "Overdue"
                                row.daysLeft == 0 -> "Today"
                                row.daysLeft == 1 -> "Tomorrow"
                                else -> "Upcoming"
                            }
                            is TodayUnifiedRow.ExpiringPerk -> when {
                                row.summary.daysLeft < 0 -> "Overdue"
                                row.summary.daysLeft == 0 -> "Today"
                                row.summary.daysLeft == 1 -> "Tomorrow"
                                else -> "Upcoming"
                            }
                        }
                        if (groupLabel != lastGroup) {
                            lastGroup = groupLabel
                            if (rowIdx > 0) XSeparator(modifier = Modifier.padding(horizontal = 12.dp))
                            Text(
                                text = groupLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = when (groupLabel) {
                                    "Overdue" -> colors.overdue
                                    "Today" -> colors.upcoming
                                    else -> colors.mutedForeground
                                },
                                modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 2.dp)
                            )
                        } else if (rowIdx > 0) {
                            XSeparator(modifier = Modifier.padding(horizontal = 12.dp))
                        }
                        when (row) {
                            is TodayUnifiedRow.Rem -> {
                                val rem = row.entity
                                val isCompleting = row.key in completingKeys
                                val visualChecked = rem.done || isCompleting
                                val rowAlpha by animateFloatAsState(
                                    targetValue = if (isCompleting) 0.42f else 1f,
                                    animationSpec = tween(190),
                                    label = "rem_row_alpha"
                                )
                                val accentColor = when {
                                    rem.epochDay < today -> colors.destructive
                                    rem.epochDay == today -> colors.warning
                                    else -> colors.primary
                                }
                                val badgeText = when {
                                    rem.epochDay < today -> "Overdue"
                                    rem.epochDay == today -> "Today"
                                    else -> DateUtils.formatRelativeDay(rem.epochDay, today)
                                }
                                val badgeVariant = when {
                                    rem.epochDay < today -> XBadgeVariant.Destructive
                                    rem.epochDay == today -> XBadgeVariant.Warning
                                    else -> XBadgeVariant.Secondary
                                }
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .graphicsLayer { alpha = rowAlpha }
                                        .clickable {
                                            onOpenAdd(AddSheetRequest(RuleParser.ManualTab.REMINDER, editReminder = rem))
                                        }
                                        .padding(start = 6.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .width(3.dp)
                                                .height(30.dp)
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(accentColor)
                                        )
                                        XCheckbox(
                                            checked = visualChecked,
                                            onCheckedChange = {
                                                if (isCompleting) return@XCheckbox
                                                xHaptics.confirm()
                                                completingKeys.add(row.key)
                                                scope.launch {
                                                    delay(200)
                                                    onToggleReminder(rem)
                                                    completingKeys.remove(row.key)
                                                }
                                            },
                                            contentDescription = "Mark ${rem.title} done"
                                        )
                                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                            Text(
                                                text = rem.title,
                                                style = MaterialTheme.typography.bodyMedium.copy(
                                                    fontWeight = FontWeight.Medium,
                                                    textDecoration = if (visualChecked) TextDecoration.LineThrough else TextDecoration.None
                                                ),
                                                color = if (visualChecked) colors.mutedForeground else colors.foreground,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "Reminder · ${DateUtils.formatTime12h(rem.timeOfDay)}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = colors.mutedForeground,
                                                maxLines = 1
                                            )
                                        }
                                        XBadge(text = badgeText, variant = badgeVariant)
                                    }
                                    // Feature #13: Exact-Time 1-tap Smart Snooze chips for Today / Overdue reminders
                                    if (rem.epochDay <= today) {
                                        val currentHour = remember { DateUtils.hourOfDayMillis() }
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(start = 36.dp)
                                                .horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            SmartSnoozeChip(
                                                label = "+1h",
                                                onClick = {
                                                    val cal = Calendar.getInstance(DateUtils.appTimeZone()).apply {
                                                        timeInMillis = System.currentTimeMillis() + 60L * 60_000L
                                                    }
                                                    val tDay = DateUtils.epochDayFromMillis(cal.timeInMillis)
                                                    val tTime = String.format(
                                                        Locale.US,
                                                        "%02d:%02d",
                                                        cal.get(Calendar.HOUR_OF_DAY),
                                                        cal.get(Calendar.MINUTE)
                                                    )
                                                    onSnoozeReminder(rem, tDay, tTime)
                                                }
                                            )
                                            if (currentHour < 20) {
                                                SmartSnoozeChip(
                                                    label = "8 PM",
                                                    onClick = { onSnoozeReminder(rem, today, "20:00") }
                                                )
                                            }
                                            SmartSnoozeChip(
                                                label = "Tmrw 9 AM",
                                                onClick = { onSnoozeReminder(rem, today + 1L, "09:00") }
                                            )
                                        }
                                    }
                                }
                            }

                            is TodayUnifiedRow.Td -> {
                                val todo = row.entity
                                val isCompleting = row.key in completingKeys
                                val visualChecked = todo.done || isCompleting
                                val dueDay = todo.dueEpochDay
                                val badgeText = dueDay?.let { d ->
                                    when {
                                        d < today -> "Overdue"
                                        d == today -> "Today"
                                        else -> DateUtils.formatRelativeDay(d, today)
                                    }
                                }
                                val badgeVariant = when {
                                    dueDay != null && dueDay < today -> XBadgeVariant.Destructive
                                    dueDay == today -> XBadgeVariant.Warning
                                    else -> XBadgeVariant.Secondary
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            onOpenAdd(AddSheetRequest(RuleParser.ManualTab.TODO, editTodo = todo))
                                        }
                                        .padding(start = 6.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    XCheckbox(
                                        checked = visualChecked,
                                        onCheckedChange = {
                                            if (isCompleting) return@XCheckbox
                                            xHaptics.confirm()
                                            completingKeys.add(row.key)
                                            scope.launch {
                                                delay(200)
                                                onToggleTodo(todo)
                                                completingKeys.remove(row.key)
                                            }
                                        },
                                        contentDescription = "Mark ${todo.title} done"
                                    )
                                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                        Text(
                                            text = todo.title,
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                fontWeight = FontWeight.Medium,
                                                textDecoration = if (visualChecked) TextDecoration.LineThrough else TextDecoration.None
                                            ),
                                            color = if (visualChecked) colors.mutedForeground else colors.foreground,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = dueDay?.let { "To-do · ${DateUtils.formatRelativeDay(it, today)}" } ?: "To-do",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.mutedForeground
                                        )
                                    }
                                    if (badgeText != null) {
                                        XBadge(text = badgeText, variant = badgeVariant)
                                    }
                                }
                            }

                            is TodayUnifiedRow.Buy -> {
                                val buy = row.entity
                                val isCompleting = row.key in completingKeys
                                val visualChecked = buy.done || isCompleting
                                val voucher = buyVoucherMatches[buy.id]
                                val hint = beforeYouPayHints[buy.id]
                                val cooldown = remember(buy, monthlyIncomeHintPaise) {
                                    SmartInsightsEngine.evaluateCooldown(buy, monthlyIncomeHintPaise)
                                }
                                val dueLabel = SmartInsightsEngine.formatDueBadge(buy, today)
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            onOpenAdd(AddSheetRequest(RuleParser.ManualTab.BUY, editBuyItem = buy))
                                        }
                                        .padding(start = 4.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        XCheckbox(
                                            checked = visualChecked,
                                            onCheckedChange = {
                                                if (isCompleting) return@XCheckbox
                                                xHaptics.confirm()
                                                completingKeys.add(row.key)
                                                scope.launch {
                                                    delay(200)
                                                    onToggleBuy(buy)
                                                    completingKeys.remove(row.key)
                                                }
                                            },
                                            contentDescription = "Mark ${buy.name} bought"
                                        )
                                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.ShoppingBag,
                                                    contentDescription = null,
                                                    tint = colors.primary,
                                                    modifier = Modifier.size(13.dp)
                                                )
                                                Text(
                                                    text = buy.name,
                                                    style = MaterialTheme.typography.bodyMedium.copy(
                                                        fontWeight = FontWeight.Medium,
                                                        textDecoration = if (visualChecked) TextDecoration.LineThrough else TextDecoration.None
                                                    ),
                                                    color = if (visualChecked) colors.mutedForeground else colors.foreground,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f, fill = false)
                                                )
                                            }
                                            // Feature #1 & #6: Before You Pay / Voucher Match subline
                                            if (hint != null) {
                                                Text(
                                                    text = "${hint.headline}${if (hint.detail.isNotBlank()) " · ${hint.detail}" else ""}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (voucher != null) colors.success else colors.primary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            } else if (buy.estimatedPricePaise != null && buy.estimatedPricePaise > 0L) {
                                                Text(
                                                    text = "Est. ${privacyMaskedMoney(MoneyUtils.formatInr(buy.estimatedPricePaise))}",
                                                    style = MaterialTheme.typography.labelSmall.merge(TabularNumberStyle),
                                                    color = colors.mutedForeground
                                                )
                                            }
                                        }
                                        XBadge(
                                            text = dueLabel,
                                            variant = if (buy.dueType == BuyDueType.TODAY) XBadgeVariant.Warning else XBadgeVariant.Outline
                                        )
                                    }

                                    // Cooling-off / Voucher action pills
                                    if (voucher != null || cooldown.isCoolingOff || cooldown.isCompleted) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(start = 42.dp)
                                                .horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            if (voucher != null) {
                                                Row(
                                                    modifier = Modifier
                                                        .minimumInteractiveComponentSize()
                                                        .clip(RoundedCornerShape(999.dp))
                                                        .clickable(onClick = onOpenRewards),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    XBadge(
                                                        text = voucher.valueInr?.let { "₹$it perk ready" } ?: "Perk match",
                                                        variant = XBadgeVariant.Success,
                                                        leadingIcon = Icons.Outlined.LocalOffer
                                                    )
                                                }
                                            }
                                            if (cooldown.isCoolingOff || cooldown.isCompleted) {
                                                Row(
                                                    modifier = Modifier
                                                        .minimumInteractiveComponentSize()
                                                        .clip(RoundedCornerShape(999.dp))
                                                        .clickable { onOpenCooldownDialog(buy) },
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    XBadge(
                                                        text = cooldown.label,
                                                        variant = if (cooldown.isCompleted) XBadgeVariant.Success else XBadgeVariant.Warning,
                                                        leadingIcon = Icons.Outlined.HourglassBottom
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            is TodayUnifiedRow.CardDue -> {
                                val urgent = row.daysLeft <= 1
                                val accentColor = if (urgent) colors.destructive else colors.warning
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .clickable(onClick = onOpenMoney)
                                        .padding(start = 6.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(3.dp)
                                            .height(30.dp)
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(accentColor)
                                    )
                                    Icon(
                                        imageVector = Icons.Outlined.CreditCard,
                                        contentDescription = null,
                                        tint = accentColor,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${row.account.name} bill",
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                            color = colors.foreground,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = if (row.info.outstandingPaise > 0L) {
                                                "${privacyMaskedMoney(MoneyUtils.formatInr(row.info.outstandingPaise))} outstanding"
                                            } else {
                                                "Card bill due"
                                            },
                                            style = MaterialTheme.typography.labelSmall.merge(TabularNumberStyle),
                                            color = colors.mutedForeground
                                        )
                                    }
                                    XBadge(
                                        text = CreditCardCycleUtils.dueCountdownLabel(row.daysLeft),
                                        variant = if (urgent) XBadgeVariant.Destructive else XBadgeVariant.Warning
                                    )
                                }
                            }

                            is TodayUnifiedRow.ExpiringPerk -> {
                                val reward = row.summary
                                val rewardBadge = when (reward.daysLeft) {
                                    0 -> "Ends today"
                                    1 -> "1d left"
                                    else -> "${reward.daysLeft}d left"
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .clickable(onClick = onOpenRewards)
                                        .padding(start = 6.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(3.dp)
                                            .height(30.dp)
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(colors.warning)
                                    )
                                    Icon(
                                        imageVector = Icons.Outlined.CardGiftcard,
                                        contentDescription = null,
                                        tint = colors.warning,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = reward.title,
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                            color = colors.foreground,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "Perk · ${reward.cardName}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.mutedForeground
                                        )
                                    }
                                    XBadge(text = rewardBadge, variant = XBadgeVariant.Warning)
                                }
                            }
                        }
                    }

                    if (remainingCount > 0) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    if (filterTab == 1) onViewAllBuy() else onViewAllPlan()
                                }
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = "+$remainingCount more in Plan",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                                color = colors.primary
                            )
                            Spacer(Modifier.width(2.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SmartSnoozeChip(
    label: String,
    onClick: () -> Unit
) {
    val colors = XTheme.colors
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .defaultMinSize(minHeight = 26.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(colors.primary.copy(alpha = 0.1f))
                .border(1.dp, colors.primary.copy(alpha = 0.28f), RoundedCornerShape(999.dp))
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Schedule,
                contentDescription = "Snooze $label",
                tint = colors.primary,
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                color = colors.primary
            )
        }
    }
}
