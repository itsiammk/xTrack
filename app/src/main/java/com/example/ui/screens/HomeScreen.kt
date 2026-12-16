package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddShoppingCart
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ai.RuleParser
import com.example.data.local.AccountType
import com.example.data.local.BuyDueType
import com.example.data.local.BuyItemEntity
import com.example.data.local.ReminderEntity
import com.example.data.local.TodoEntity
import com.example.data.local.TransactionType
import com.example.domain.util.CreditCardCycleUtils
import com.example.domain.util.DateUtils
import com.example.domain.util.MoneyUtils
import com.example.rewards.ExpiringRewardSummary
import com.example.ui.AddSheetRequest
import com.example.ui.XTrackUiState
import com.example.ui.components.XBadge
import com.example.ui.components.XBadgeVariant
import com.example.ui.components.XCard
import com.example.ui.components.XChip
import com.example.ui.components.XSkeleton
import com.example.ui.theme.TabularNumberStyle
import com.example.ui.theme.XTheme

@Composable
fun HomeScreen(
    state: XTrackUiState,
    onOpenInbox: () -> Unit,
    onOpenSearch: () -> Unit = {},
    onSubmitComposer: (String, Boolean) -> Unit,
    onOpenAskAi: () -> Unit = {},
    onOpenAdd: (AddSheetRequest) -> Unit,
    onToggleReminder: (ReminderEntity) -> Unit,
    onToggleTodo: (TodoEntity) -> Unit,
    onToggleBuy: (BuyItemEntity) -> Unit,
    onViewAllBuy: () -> Unit,
    onViewAllPlan: () -> Unit = onViewAllBuy,
    onOpenMoney: () -> Unit = {},
    onToast: (String) -> Unit,
    expiringRewards: List<ExpiringRewardSummary> = emptyList(),
    onOpenRewards: () -> Unit = {}
) {
    val today = state.todayEpochDay

    // Derived Today metrics in a single pass
    val (spentToday, receivedToday) = remember(state.transactions, today) {
        var spent = 0L
        var received = 0L
        state.transactions.forEach { tx ->
            if (tx.dateEpochDay == today) {
                when (tx.type) {
                    TransactionType.EXPENSE -> spent += tx.amountPaise
                    TransactionType.INCOME -> received += tx.amountPaise
                }
            }
        }
        spent to received
    }
    val accountsTotal = remember(state.activeAccounts, state.accountBalances) {
        state.activeAccounts.filter { it.type != AccountType.CREDIT_CARD }
            .sumOf { state.accountBalances[it.id] ?: 0L }
    }

    // Due soon: overdue + today + tomorrow reminders and todos
    val dueSoon = remember(state.reminders, state.todos, today) {
        val tomorrow = today + 1L
        val rems = state.reminders.filter { !it.done && it.epochDay <= tomorrow }.map { DueSoonItem.Rem(it) }
        val tds = state.todos.filter { !it.done && it.dueEpochDay != null && it.dueEpochDay <= tomorrow }.map { DueSoonItem.Td(it) }
        (rems + tds).sortedBy { it.dueEpochDay }
    }

    // Upcoming credit card bills due within 5 days
    val dueSoonCards = remember(state.activeAccounts, state.accountBalances, today) {
        state.activeAccounts.mapNotNull { acc ->
            val info = CreditCardCycleUtils.compute(acc, state.accountBalances[acc.id] ?: acc.openingBalancePaise, today)
                ?: return@mapNotNull null
            val days = info.daysUntilDue ?: return@mapNotNull null
            if (days in 0..5) Triple(acc, info, days) else null
        }.sortedBy { it.third }
    }

    // Buy preview: top 4 active items
    val activeBuyItems = remember(state.buyItems) {
        state.buyItems.filter { !it.done }
            .sortedBy {
                when (it.dueType) {
                    BuyDueType.TODAY -> 0
                    BuyDueType.WEEK -> 1
                    BuyDueType.MONTH -> 2
                    BuyDueType.DATE -> 3
                    else -> 4
                }
            }
    }
    val buyPreview = remember(activeBuyItems) { activeBuyItems.take(4) }

    BoxWithConstraints(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 840.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                HomeHeaderRow(
                    state = state,
                    today = today,
                    onOpenSearch = onOpenSearch,
                    onOpenInbox = onOpenInbox
                )
            }

            item {
                HomeVoiceComposerCard(
                    onSubmitComposer = onSubmitComposer,
                    onToast = onToast
                )
            }

            item {
                HomeQuickChipsRow(
                    onOpenAskAi = onOpenAskAi,
                    onOpenAdd = onOpenAdd
                )
            }

            item {
                HomeTodaySummaryCard(
                    isLoading = state.isLoading,
                    spentToday = spentToday,
                    receivedToday = receivedToday,
                    accountsTotal = accountsTotal
                )
            }

            item {
                HomeDueSoonSection(
                    today = today,
                    dueSoon = dueSoon,
                    dueSoonCards = dueSoonCards,
                    expiringRewards = expiringRewards,
                    onViewAllPlan = onViewAllPlan,
                    onOpenAdd = onOpenAdd,
                    onToggleReminder = onToggleReminder,
                    onToggleTodo = onToggleTodo,
                    onOpenMoney = onOpenMoney,
                    onOpenRewards = onOpenRewards
                )
            }

            item {
                HomeBuyListSection(
                    today = today,
                    activeBuyItems = activeBuyItems,
                    buyPreview = buyPreview,
                    onViewAllBuy = onViewAllBuy,
                    onOpenAdd = onOpenAdd,
                    onToggleBuy = onToggleBuy
                )
            }
        }
    }
}

@Composable
private fun HomeHeaderRow(
    state: XTrackUiState,
    today: Long,
    onOpenSearch: () -> Unit,
    onOpenInbox: () -> Unit
) {
    val colors = XTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(colors.primary, colors.primary.copy(alpha = 0.72f))
                        )
                    )
                    .border(1.dp, colors.foreground.copy(alpha = 0.16f), RoundedCornerShape(11.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "x",
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = (-1).sp
                    ),
                    color = colors.primaryForeground
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = buildAnnotatedString {
                        withStyle(SpanStyle(color = colors.primary, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.8).sp)) {
                            append("x")
                        }
                        withStyle(SpanStyle(color = colors.foreground, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp)) {
                            append("Track")
                        }
                    },
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = 22.sp),
                    modifier = Modifier.testTag("home_brand_wordmark")
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(if (state.isOnline) colors.success else colors.warning)
                    )
                    Text(
                        text = DateUtils.formatHeaderDate(today),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium, letterSpacing = 0.2.sp),
                        color = colors.mutedForeground
                    )
                }
            }
        }
        if (!state.isOnline) {
            XBadge(
                text = stringResource(R.string.offline_badge),
                variant = XBadgeVariant.Warning,
                leadingIcon = Icons.Outlined.CloudOff
            )
        }
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(8.dp))
                .border(1.dp, colors.border, RoundedCornerShape(8.dp))
                .clickable(onClick = onOpenSearch)
                .testTag("home_search_button"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.Search,
                contentDescription = "Search xTrack",
                tint = colors.foreground,
                modifier = Modifier.size(20.dp)
            )
        }
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(8.dp))
                .border(1.dp, colors.border, RoundedCornerShape(8.dp))
                .clickable(onClick = onOpenInbox)
                .testTag("inbox_button"),
            contentAlignment = Alignment.Center
        ) {
            if (state.isParsingInForeground) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = colors.foreground
                )
            } else {
                Icon(
                    imageVector = Icons.Outlined.Inbox,
                    contentDescription = "Open Inbox",
                    tint = colors.foreground,
                    modifier = Modifier.size(20.dp)
                )
            }
            if (state.pendingInboxCount > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .clip(CircleShape)
                        .background(colors.primary)
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = state.pendingInboxCount.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.primaryForeground
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeQuickChipsRow(
    onOpenAskAi: () -> Unit,
    onOpenAdd: (AddSheetRequest) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        XChip(
            label = "Ask AI",
            leadingIcon = Icons.Outlined.AutoAwesome,
            onClick = onOpenAskAi,
            modifier = Modifier.testTag("quick_chip_ask_ai")
        )
        XChip(
            label = "Expense",
            leadingIcon = Icons.Outlined.ArrowUpward,
            onClick = { onOpenAdd(AddSheetRequest(RuleParser.ManualTab.EXPENSE)) },
            modifier = Modifier.testTag("quick_chip_expense")
        )
        XChip(
            label = "Income",
            leadingIcon = Icons.Outlined.ArrowDownward,
            onClick = { onOpenAdd(AddSheetRequest(RuleParser.ManualTab.INCOME)) },
            modifier = Modifier.testTag("quick_chip_income")
        )
        XChip(
            label = "Reminder",
            leadingIcon = Icons.Outlined.NotificationsActive,
            onClick = { onOpenAdd(AddSheetRequest(RuleParser.ManualTab.REMINDER)) },
            modifier = Modifier.testTag("quick_chip_reminder")
        )
        XChip(
            label = "Buy",
            leadingIcon = Icons.Outlined.AddShoppingCart,
            onClick = { onOpenAdd(AddSheetRequest(RuleParser.ManualTab.BUY)) },
            modifier = Modifier.testTag("quick_chip_buy")
        )
        XChip(
            label = "To-do",
            leadingIcon = Icons.Outlined.CheckBox,
            onClick = { onOpenAdd(AddSheetRequest(RuleParser.ManualTab.TODO)) },
            modifier = Modifier.testTag("quick_chip_todo")
        )
    }
}

@Composable
private fun HomeTodaySummaryCard(
    isLoading: Boolean,
    spentToday: Long,
    receivedToday: Long,
    accountsTotal: Long
) {
    val colors = XTheme.colors
    val fontScale = LocalDensity.current.fontScale

    if (isLoading) {
        XCard {
            XSkeleton(Modifier.fillMaxWidth(0.4f), height = 14.dp)
            Spacer(Modifier.height(12.dp))
            XSkeleton(Modifier.fillMaxWidth(), height = 36.dp)
        }
    } else {
        XCard {
            Text(
                text = "Today",
                style = MaterialTheme.typography.titleMedium,
                color = colors.foreground
            )
            Spacer(Modifier.height(12.dp))
            if (fontScale > 1.3f) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        TodayMetricCell(
                            label = "Spent",
                            value = if (spentToday > 0L) MoneyUtils.formatExpense(spentToday) else "₹0",
                            valueColor = colors.foreground,
                            modifier = Modifier.weight(1f)
                        )
                        TodayMetricCell(
                            label = "Received",
                            value = if (receivedToday > 0L) MoneyUtils.formatIncome(receivedToday) else "₹0",
                            valueColor = if (receivedToday > 0L) colors.success else colors.foreground,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    TodayMetricCell(
                        label = "Accounts",
                        value = MoneyUtils.formatInr(accountsTotal),
                        valueColor = colors.foreground,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TodayMetricCell(
                        label = "Spent",
                        value = if (spentToday > 0L) MoneyUtils.formatExpense(spentToday) else "₹0",
                        valueColor = colors.foreground,
                        modifier = Modifier.weight(1f)
                    )
                    TodayMetricCell(
                        label = "Received",
                        value = if (receivedToday > 0L) MoneyUtils.formatIncome(receivedToday) else "₹0",
                        valueColor = if (receivedToday > 0L) colors.success else colors.foreground,
                        modifier = Modifier.weight(1f)
                    )
                    TodayMetricCell(
                        label = "Accounts",
                        value = MoneyUtils.formatInr(accountsTotal),
                        valueColor = colors.foreground,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun TodayMetricCell(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = XTheme.colors.mutedForeground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.merge(TabularNumberStyle),
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
