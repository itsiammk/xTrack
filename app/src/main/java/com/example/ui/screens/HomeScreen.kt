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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ai.RuleParser
import com.example.data.local.AccountType
import com.example.data.local.BuyDueType
import com.example.data.local.BuyItemEntity
import com.example.data.local.ReminderEntity
import com.example.data.local.TodoEntity
import com.example.data.local.TransactionType
import com.example.data.prefs.AiModelTier
import com.example.domain.util.CreditCardCycleUtils
import com.example.domain.util.DateUtils
import com.example.domain.util.MoneyUtils
import com.example.rewards.ExpiringRewardSummary
import com.example.ui.AddSheetRequest
import com.example.ui.XTrackUiState
import com.example.ui.components.TrendSparkline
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
    onOpenMoneyDrilldown: (subTab: Int, dayFilter: Long?, typeFilter: String?) -> Unit = { _, _, _ -> onOpenMoney() },
    onToast: (String) -> Unit,
    expiringRewards: List<ExpiringRewardSummary> = emptyList(),
    onOpenRewards: () -> Unit = {}
) {
    val today = state.todayEpochDay

    val (spentToday, receivedToday, last7DaysSpend) = remember(state.transactions, today) {
        var spent = 0L
        var received = 0L
        val windowStart = today - 6L
        val dailySums = LongArray(7)
        state.transactions.forEach { tx ->
            if (tx.dateEpochDay == today) {
                when (tx.type) {
                    TransactionType.EXPENSE -> spent += tx.amountPaise
                    TransactionType.INCOME -> received += tx.amountPaise
                }
            }
            if (tx.type == TransactionType.EXPENSE && tx.dateEpochDay in windowStart..today) {
                val idx = (tx.dateEpochDay - windowStart).toInt().coerceIn(0, 6)
                dailySums[idx] += tx.amountPaise
            }
        }
        Triple(spent, received, dailySums.toList())
    }
    val accountsTotal = remember(state.activeAccounts, state.accountBalances) {
        state.activeAccounts.filter { it.type != AccountType.CREDIT_CARD }
            .sumOf { state.accountBalances[it.id] ?: 0L }
    }

    val activeModelLabel = remember(state.prefs.aiModelTier, state.prefs.customAiModelId) {
        if (state.prefs.aiModelTier == AiModelTier.CUSTOM && state.prefs.customAiModelId.isNotBlank()) {
            state.prefs.customAiModelId
        } else {
            state.prefs.aiModelTier.primaryModelId ?: state.prefs.aiModelTier.label
        }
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
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 72.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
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
                    onToast = onToast,
                    isParsingInForeground = state.isParsingInForeground,
                    waitingInboxCount = state.waitingInboxCount,
                    isOnline = state.isOnline,
                    activeModelLabel = activeModelLabel,
                    onOpenInbox = onOpenInbox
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
                    accountsTotal = accountsTotal,
                    last7DaysSpend = last7DaysSpend,
                    onTapSpent = { onOpenMoneyDrilldown(0, today, TransactionType.EXPENSE) },
                    onTapReceived = { onOpenMoneyDrilldown(0, today, TransactionType.INCOME) },
                    onTapAccounts = { onOpenMoneyDrilldown(2, null, null) }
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
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(colors.primary, colors.primary.copy(alpha = 0.72f))
                        )
                    )
                    .border(1.dp, colors.foreground.copy(alpha = 0.16f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "x",
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontSize = 19.sp,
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
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp),
                    modifier = Modifier.testTag("home_brand_wordmark")
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(if (state.isOnline) colors.success else colors.warning)
                    )
                    val dateLabel = DateUtils.formatHeaderDate(today)
                    Text(
                        text = if (state.isOnline) dateLabel else "$dateLabel · Offline",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium, letterSpacing = 0.2.sp),
                        color = if (state.isOnline) colors.mutedForeground else colors.warning,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onOpenSearch)
                .testTag("home_search_button"),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.inputBackground)
                    .border(1.dp, colors.border, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = "Search xTrack",
                    tint = colors.foreground,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onOpenInbox)
                .testTag("inbox_button"),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.inputBackground)
                    .border(1.dp, colors.border, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (state.isParsingInForeground) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(17.dp),
                        strokeWidth = 2.dp,
                        color = colors.foreground
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.Inbox,
                        contentDescription = "Open Inbox",
                        tint = colors.foreground,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
            if (state.pendingInboxCount > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(2.dp)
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
    val colors = XTheme.colors
    val scrollState = rememberScrollState()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                if (scrollState.canScrollForward) {
                    val fadePx = 28.dp.toPx()
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(Color.Black, Color.Transparent),
                            startX = (size.width - fadePx).coerceAtLeast(0f),
                            endX = size.width
                        ),
                        blendMode = BlendMode.DstIn
                    )
                }
            }
            .horizontalScroll(scrollState),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                .clip(RoundedCornerShape(10.dp))
                .clickable(role = Role.Button, onClick = onOpenAskAi)
                .testTag("quick_chip_ask_ai"),
            contentAlignment = Alignment.Center
        ) {
            Row(
                modifier = Modifier
                    .defaultMinSize(minHeight = 36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.primary.copy(alpha = 0.14f))
                    .border(1.dp, colors.primary.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 11.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.AutoAwesome,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = "Ask AI",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.primary,
                    maxLines = 1
                )
            }
        }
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
    accountsTotal: Long,
    last7DaysSpend: List<Long>,
    onTapSpent: () -> Unit,
    onTapReceived: () -> Unit,
    onTapAccounts: () -> Unit
) {
    val colors = XTheme.colors

    if (isLoading) {
        XCard(contentPadding = 12.dp) {
            XSkeleton(Modifier.fillMaxWidth(0.4f), height = 14.dp)
            Spacer(Modifier.height(10.dp))
            XSkeleton(Modifier.fillMaxWidth(), height = 42.dp)
        }
    } else {
        val avg7d = remember(last7DaysSpend) {
            val activeDays = last7DaysSpend.dropLast(1).filter { it > 0L }
            if (activeDays.isNotEmpty()) activeDays.average().toLong() else 0L
        }
        val paceText = remember(spentToday, avg7d) {
            when {
                avg7d <= 0L -> "7-day pulse"
                spentToday == 0L -> "Avg ${MoneyUtils.formatInr(avg7d)}/d"
                spentToday <= avg7d -> {
                    val pct = (((avg7d - spentToday) * 100L) / avg7d).coerceAtLeast(1L)
                    "$pct% under avg"
                }
                else -> {
                    val pct = (((spentToday - avg7d) * 100L) / avg7d).coerceAtLeast(1L)
                    "$pct% over avg"
                }
            }
        }
        val paceVariant = when {
            avg7d <= 0L || spentToday == 0L -> XBadgeVariant.Secondary
            spentToday <= avg7d -> XBadgeVariant.Success
            else -> XBadgeVariant.Warning
        }

        XCard(contentPadding = 0.dp) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                colors.primary.copy(alpha = if (colors.isDark) 0.14f else 0.06f),
                                Color.Transparent
                            )
                        )
                    )
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Hero top row: Spent today + 7d sparkline & pace badge
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(role = Role.Button, onClick = onTapSpent)
                            .padding(end = 8.dp)
                            .testTag("home_today_spent_cell"),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Spent today",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            color = colors.mutedForeground
                        )
                        Text(
                            text = if (spentToday > 0L) MoneyUtils.formatExpense(spentToday) else "₹0",
                            style = MaterialTheme.typography.displaySmall.merge(TabularNumberStyle),
                            color = colors.foreground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        XBadge(text = paceText, variant = paceVariant)
                        if (last7DaysSpend.any { it > 0L }) {
                            TrendSparkline(
                                values = last7DaysSpend,
                                lineColor = colors.primary,
                                modifier = Modifier
                                    .width(88.dp)
                                    .height(24.dp)
                            )
                        }
                    }
                }

                // Compact Bento bottom strip: Received | Accounts Balance
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.secondary.copy(alpha = 0.45f))
                        .border(1.dp, colors.border.copy(alpha = 0.7f), RoundedCornerShape(10.dp)),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TodayMetricCell(
                        label = "Received today",
                        value = if (receivedToday > 0L) MoneyUtils.formatIncome(receivedToday) else "₹0",
                        valueColor = if (receivedToday > 0L) colors.success else colors.foreground,
                        valueStyle = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold).merge(TabularNumberStyle),
                        onClick = onTapReceived,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("home_today_received_cell")
                    )
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(28.dp)
                            .background(colors.border)
                    )
                    TodayMetricCell(
                        label = "Accounts balance",
                        value = MoneyUtils.formatInr(accountsTotal),
                        valueColor = colors.foreground,
                        valueStyle = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold).merge(TabularNumberStyle),
                        onClick = onTapAccounts,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("home_today_accounts_cell")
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
    valueColor: Color,
    valueStyle: TextStyle,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = XTheme.colors
    Column(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = colors.mutedForeground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(1.dp))
        Text(
            text = value,
            style = valueStyle,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

