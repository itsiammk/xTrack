package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddShoppingCart
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ai.RuleParser
import com.example.data.local.BuyDueType
import com.example.data.local.BuyItemEntity
import com.example.data.local.ReminderEntity
import com.example.data.local.ReminderRepeat
import com.example.data.local.TodoEntity
import com.example.domain.util.DateUtils
import com.example.ui.AddSheetRequest
import com.example.ui.XTrackUiState
import com.example.ui.components.XBadge
import com.example.ui.components.XBadgeVariant
import com.example.ui.components.XCard
import com.example.ui.components.XCheckbox
import com.example.ui.components.XEmptyState
import com.example.ui.components.XSegmentedControl
import com.example.rewards.RewardFilter
import com.example.rewards.RewardRedemptionEntity
import com.example.rewards.RewardsOverlayController
import com.example.rewards.RewardsUiState
import com.example.rewards.rewardsTabItems
import com.example.ui.theme.XTheme

@Composable
fun PlanScreen(
    state: XTrackUiState,
    initialTab: Int = 0,
    onOpenAdd: (AddSheetRequest) -> Unit,
    onToggleBuy: (BuyItemEntity) -> Unit,
    onDeleteBuy: (BuyItemEntity) -> Unit,
    onToggleTodo: (TodoEntity) -> Unit,
    onDeleteTodo: (TodoEntity) -> Unit,
    onToggleReminder: (ReminderEntity) -> Unit,
    onDeleteReminder: (ReminderEntity) -> Unit,
    rewardsState: RewardsUiState = RewardsUiState(),
    rewardsOverlay: RewardsOverlayController? = null,
    onSelectRewardFilter: (RewardFilter) -> Unit = {},
    onMoveRewardAccount: (Long, Int) -> Unit = { _, _ -> },
    onDecryptRewardCode: suspend (RewardRedemptionEntity) -> String? = { null },
    onToggleRewardCodeUsed: (RewardRedemptionEntity, Boolean) -> Unit = { _, _ -> },
    onRewardToast: (String) -> Unit = {},
    onTabChanged: (Int) -> Unit = {}
) {
    val colors = XTheme.colors
    val today = remember(state.prefs.timeZoneMode) { DateUtils.todayEpochDay() }
    val endWeek = remember(today) { DateUtils.endOfWeek(today) }
    val endMonth = remember(today) { DateUtils.endOfMonth(today) }

    var selectedTab by rememberSaveable(initialTab) { mutableIntStateOf(initialTab) }
    var doneExpanded by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var collapsedAccounts by remember { mutableStateOf(emptySet<Long>()) }
    var collapsedCards by remember { mutableStateOf(emptySet<Long>()) }

    LaunchedEffect(selectedTab) {
        onTabChanged(selectedTab)
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Plan", style = MaterialTheme.typography.titleLarge, color = colors.foreground)
        }
        item {
            XSegmentedControl(
                options = listOf("Buy", "To-do", "Reminders", "Rewards"),
                selectedIndex = selectedTab,
                onSelect = { selectedTab = it; doneExpanded = false }
            )
        }

        when (selectedTab) {
            0 -> { // Buy
                val active = state.buyItems.filter { !it.done }
                val done = state.buyItems.filter { it.done }
                if (state.buyItems.isEmpty()) {
                    item {
                        XEmptyState(
                            icon = Icons.Outlined.AddShoppingCart,
                            title = "Buy list is empty",
                            description = "Say \"is mahine black pant lena hai\" or add an item manually.",
                            actionLabel = "Add item",
                            onAction = { onOpenAdd(AddSheetRequest(RuleParser.ManualTab.BUY)) }
                        )
                    }
                } else {
                    val groups = listOf(
                        "Today" to active.filter { it.dueType == BuyDueType.TODAY || (it.dueEpochDay != null && it.dueEpochDay <= today) },
                        "This week" to active.filter { it.dueType == BuyDueType.WEEK || (it.dueEpochDay != null && it.dueEpochDay in (today + 1)..endWeek) },
                        "This month" to active.filter { it.dueType == BuyDueType.MONTH || (it.dueEpochDay != null && it.dueEpochDay in (endWeek + 1)..endMonth) },
                        "Later" to active.filter { it.dueType == BuyDueType.NONE || (it.dueEpochDay != null && it.dueEpochDay > endMonth) }
                    ).filter { it.second.isNotEmpty() }

                    groups.forEach { (label, list) ->
                        item(key = "buy_hdr_$label") { PlanGroupHeader(label) }
                        items(list, key = { "buy_${it.id}" }) { buy ->
                            val badge = when (buy.dueType) {
                                BuyDueType.TODAY -> "Today" to XBadgeVariant.Warning
                                BuyDueType.WEEK -> "This week" to XBadgeVariant.Secondary
                                BuyDueType.MONTH -> "This month" to XBadgeVariant.Secondary
                                BuyDueType.DATE -> (buy.dueEpochDay?.let { DateUtils.formatRelativeDay(it) } ?: "") to XBadgeVariant.Outline
                                else -> null
                            }
                            PlanSwipeRow(
                                title = buy.name,
                                checked = buy.done,
                                badge = badge,
                                onToggle = { onToggleBuy(buy) },
                                onClick = { onOpenAdd(AddSheetRequest(RuleParser.ManualTab.BUY, editBuyItem = buy)) },
                                onDelete = { onDeleteBuy(buy) }
                            )
                        }
                    }

                    if (done.isNotEmpty()) {
                        item { DoneToggleHeader(done.size, doneExpanded) { doneExpanded = !doneExpanded } }
                        if (doneExpanded) {
                            items(done, key = { "buy_done_${it.id}" }) { buy ->
                                PlanSwipeRow(
                                    title = buy.name,
                                    checked = true,
                                    badge = null,
                                    onToggle = { onToggleBuy(buy) },
                                    onClick = { onOpenAdd(AddSheetRequest(RuleParser.ManualTab.BUY, editBuyItem = buy)) },
                                    onDelete = { onDeleteBuy(buy) }
                                )
                            }
                        }
                    }
                }
            }

            1 -> { // To-do
                val active = state.todos.filter { !it.done }
                val done = state.todos.filter { it.done }
                if (state.todos.isEmpty()) {
                    item {
                        XEmptyState(
                            icon = Icons.Outlined.CheckBox,
                            title = "No to-dos yet",
                            description = "Capture quick tasks by voice or add them here.",
                            actionLabel = "Add to-do",
                            onAction = { onOpenAdd(AddSheetRequest(RuleParser.ManualTab.TODO)) }
                        )
                    }
                } else {
                    val groups = listOf(
                        "Today & Overdue" to active.filter { it.dueEpochDay != null && it.dueEpochDay <= today },
                        "This week" to active.filter { it.dueEpochDay != null && it.dueEpochDay in (today + 1)..endWeek },
                        "This month" to active.filter { it.dueEpochDay != null && it.dueEpochDay in (endWeek + 1)..endMonth },
                        "Later" to active.filter { it.dueEpochDay == null || it.dueEpochDay > endMonth }
                    ).filter { it.second.isNotEmpty() }

                    groups.forEach { (label, list) ->
                        item(key = "todo_hdr_$label") { PlanGroupHeader(label) }
                        items(list, key = { "todo_${it.id}" }) { todo ->
                            val badge = todo.dueEpochDay?.let { d ->
                                when {
                                    d < today -> "Overdue" to XBadgeVariant.Destructive
                                    d == today -> "Today" to XBadgeVariant.Warning
                                    else -> DateUtils.formatRelativeDay(d) to XBadgeVariant.Secondary
                                }
                            }
                            PlanSwipeRow(
                                title = todo.title,
                                checked = todo.done,
                                badge = badge,
                                onToggle = { onToggleTodo(todo) },
                                onClick = { onOpenAdd(AddSheetRequest(RuleParser.ManualTab.TODO, editTodo = todo)) },
                                onDelete = { onDeleteTodo(todo) }
                            )
                        }
                    }

                    if (done.isNotEmpty()) {
                        item { DoneToggleHeader(done.size, doneExpanded) { doneExpanded = !doneExpanded } }
                        if (doneExpanded) {
                            items(done, key = { "todo_done_${it.id}" }) { todo ->
                                PlanSwipeRow(
                                    title = todo.title,
                                    checked = true,
                                    badge = null,
                                    onToggle = { onToggleTodo(todo) },
                                    onClick = { onOpenAdd(AddSheetRequest(RuleParser.ManualTab.TODO, editTodo = todo)) },
                                    onDelete = { onDeleteTodo(todo) }
                                )
                            }
                        }
                    }
                }
            }

            2 -> { // Reminders
                val active = state.reminders.filter { !it.done }
                val done = state.reminders
                    .filter { it.done }
                    .sortedByDescending { it.completedAt ?: it.createdAt }
                if (state.reminders.isEmpty()) {
                    item {
                        XEmptyState(
                            icon = Icons.Outlined.NotificationsActive,
                            title = "No reminders yet",
                            description = "Anniversaries, bills, and follow-ups alert you on the day and 1 day before.",
                            actionLabel = "Add reminder",
                            onAction = { onOpenAdd(AddSheetRequest(RuleParser.ManualTab.REMINDER)) }
                        )
                    }
                } else {
                    val groups = listOf(
                        "Today & Overdue" to active.filter { it.epochDay <= today },
                        "This week" to active.filter { it.epochDay in (today + 1)..endWeek },
                        "This month" to active.filter { it.epochDay in (endWeek + 1)..endMonth },
                        "Later" to active.filter { it.epochDay > endMonth }
                    ).filter { it.second.isNotEmpty() }

                    groups.forEach { (label, list) ->
                        item(key = "rem_hdr_$label") { PlanGroupHeader(label) }
                        items(list, key = { "rem_${it.id}" }) { rem ->
                            val time12 = DateUtils.formatTime12h(rem.timeOfDay)
                            val badge = when {
                                rem.epochDay < today -> "Overdue · ${DateUtils.formatRelativeDay(rem.epochDay)}" to XBadgeVariant.Destructive
                                rem.epochDay == today -> "Today · $time12" to XBadgeVariant.Warning
                                else -> "${DateUtils.formatRelativeDay(rem.epochDay)} · $time12" to XBadgeVariant.Secondary
                            }
                            val anchor = if (rem.anchorDay in 1..31) rem.anchorDay else DateUtils.epochDayToYmd(rem.epochDay).third
                            val repLabel = when (rem.repeat) {
                                ReminderRepeat.DAILY -> "Every day"
                                ReminderRepeat.WEEKLY -> "Every ${DateUtils.dayOfWeekShortName(rem.epochDay)}"
                                ReminderRepeat.MONTHLY -> "Monthly · ${DateUtils.formatOrdinalDay(anchor)}"
                                ReminderRepeat.YEARLY -> "Yearly"
                                else -> null
                            }
                            PlanSwipeRow(
                                title = rem.title,
                                subtitle = rem.note,
                                checked = rem.done,
                                badge = badge,
                                repeatBadge = repLabel,
                                onToggle = { onToggleReminder(rem) },
                                onClick = { onOpenAdd(AddSheetRequest(RuleParser.ManualTab.REMINDER, editReminder = rem)) },
                                onDelete = { onDeleteReminder(rem) }
                            )
                        }
                    }

                    if (done.isNotEmpty()) {
                        item {
                            DoneToggleHeader(
                                count = done.size,
                                expanded = doneExpanded,
                                title = "Completed history",
                                onToggle = { doneExpanded = !doneExpanded }
                            )
                        }
                        if (doneExpanded) {
                            items(done, key = { "rem_done_${it.id}" }) { rem ->
                                val time12 = DateUtils.formatTime12h(rem.timeOfDay)
                                val anchor = if (rem.anchorDay in 1..31) rem.anchorDay else DateUtils.epochDayToYmd(rem.epochDay).third
                                val repLabel = when (rem.repeat) {
                                    ReminderRepeat.DAILY -> "Every day"
                                    ReminderRepeat.WEEKLY -> "Every ${DateUtils.dayOfWeekShortName(rem.epochDay)}"
                                    ReminderRepeat.MONTHLY -> "Monthly · ${DateUtils.formatOrdinalDay(anchor)}"
                                    ReminderRepeat.YEARLY -> "Yearly"
                                    else -> null
                                }
                                val doneTimeLabel = "Completed ${DateUtils.formatDateTimeMillis(rem.completedAt ?: rem.createdAt)}"
                                val historySubtitle = if (!rem.note.isNullOrBlank()) {
                                    "${rem.note} · $doneTimeLabel"
                                } else {
                                    doneTimeLabel
                                }
                                PlanSwipeRow(
                                    title = rem.title,
                                    subtitle = historySubtitle,
                                    checked = true,
                                    badge = "${DateUtils.formatShortDate(rem.epochDay)} · $time12" to XBadgeVariant.Outline,
                                    repeatBadge = repLabel,
                                    onToggle = { onToggleReminder(rem) },
                                    onClick = { onOpenAdd(AddSheetRequest(RuleParser.ManualTab.REMINDER, editReminder = rem)) },
                                    onDelete = { onDeleteReminder(rem) }
                                )
                            }
                        }
                    }
                }
            }

            3 -> { // Rewards
                rewardsTabItems(
                    headerItemCount = 2,
                    state = rewardsState,
                    listState = listState,
                    coroutineScope = scope,
                    collapsedAccounts = collapsedAccounts,
                    collapsedCards = collapsedCards,
                    historyExpanded = doneExpanded,
                    onToggleAccountCollapsed = { id ->
                        collapsedAccounts = if (id in collapsedAccounts) collapsedAccounts - id else collapsedAccounts + id
                    },
                    onEnsureAccountExpanded = { id ->
                        if (id in collapsedAccounts) collapsedAccounts = collapsedAccounts - id
                    },
                    onToggleCardCollapsed = { id ->
                        collapsedCards = if (id in collapsedCards) collapsedCards - id else collapsedCards + id
                    },
                    onToggleHistoryExpanded = { doneExpanded = !doneExpanded },
                    onSelectFilter = onSelectRewardFilter,
                    onAddAccount = { rewardsOverlay?.openAddAccount() },
                    onAddCardForAccount = { accId -> rewardsOverlay?.openAddCard(accId) },
                    onAddOfferForCard = { cardId -> rewardsOverlay?.openAddOffer(cardId) },
                    onEditAccount = { rewardsOverlay?.openEditAccount(it) },
                    onDuplicateAccountBlueprint = { rewardsOverlay?.duplicatingAccount = it },
                    onMoveAccount = onMoveRewardAccount,
                    onDeleteAccount = { rewardsOverlay?.confirmDeleteAccount = it },
                    onEditCard = { rewardsOverlay?.openEditCard(it) },
                    onDeleteCard = { rewardsOverlay?.confirmDeleteCard = it },
                    onEditOffer = { rewardsOverlay?.openEditOffer(it) },
                    onDeleteOffer = { rewardsOverlay?.confirmDeleteOffer = it },
                    onRedeemOffer = { rewardsOverlay?.redeemingOffer = it },
                    onOpenOfferDetail = { rewardsOverlay?.detailOfferId = it.offer.id },
                    onDecryptCode = onDecryptRewardCode,
                    onToggleCodeUsed = onToggleRewardCodeUsed,
                    onToast = onRewardToast
                )
            }
        }
    }
}

@Composable
private fun PlanGroupHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
        color = XTheme.colors.mutedForeground,
        modifier = Modifier.padding(top = 4.dp)
    )
}

@Composable
private fun DoneToggleHeader(
    count: Int,
    expanded: Boolean,
    title: String = "Done",
    onToggle: () -> Unit
) {
    val colors = XTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text("$title ($count)", style = MaterialTheme.typography.labelLarge, color = colors.mutedForeground)
        Icon(
            imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
            contentDescription = "Toggle completed items",
            tint = colors.mutedForeground
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlanSwipeRow(
    title: String,
    checked: Boolean,
    badge: Pair<String, XBadgeVariant>?,
    onToggle: () -> Unit,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    subtitle: String? = null,
    repeatBadge: String? = null
) {
    val colors = XTheme.colors
    val haptics = LocalHapticFeedback.current
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = {
            if (it == SwipeToDismissBoxValue.EndToStart) {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                onDelete()
                true
            } else false
        }
    )

    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = false,
        backgroundContent = {
            val swipingToDelete = dismissState.dismissDirection == SwipeToDismissBoxValue.EndToStart ||
                dismissState.targetValue == SwipeToDismissBoxValue.EndToStart
            val shape = RoundedCornerShape(if (colors.isGlass) 20.dp else 12.dp)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(shape)
                    .background(if (swipingToDelete) colors.destructiveMuted else Color.Transparent)
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.CenterEnd
            ) {
                if (swipingToDelete) {
                    Icon(
                        Icons.Outlined.DeleteOutline,
                        contentDescription = "Delete",
                        tint = colors.destructive
                    )
                }
            }
        }
    ) {
        XCard(onClick = onClick, contentPadding = 10.dp) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                XCheckbox(
                    checked = checked,
                    onCheckedChange = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onToggle()
                    },
                    contentDescription = "Toggle $title"
                )
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            textDecoration = if (checked) TextDecoration.LineThrough else TextDecoration.None
                        ),
                        color = if (checked) colors.mutedForeground else colors.foreground,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.mutedForeground,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (repeatBadge != null) {
                        Spacer(Modifier.size(4.dp))
                        XBadge(text = repeatBadge, variant = XBadgeVariant.Outline, leadingIcon = Icons.Outlined.Repeat)
                    }
                }
                if (badge != null && badge.first.isNotBlank()) {
                    XBadge(text = badge.first, variant = badge.second)
                }
            }
        }
    }
}
