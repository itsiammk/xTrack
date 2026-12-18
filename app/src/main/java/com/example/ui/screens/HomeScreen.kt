package com.example.ui.screens

import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ai.RuleParser
import com.example.data.local.BuyDueType
import com.example.data.local.BuyItemEntity
import com.example.data.local.ReminderEntity
import com.example.data.local.TodoEntity
import com.example.data.local.TransactionType
import com.example.data.prefs.AiModelTier
import com.example.domain.util.AccountTotalsSummary
import com.example.domain.util.CreditCardCycleUtils
import com.example.domain.util.DailySpendPace
import com.example.domain.util.DateUtils
import com.example.domain.util.LedgerCalculator
import com.example.domain.util.MoneyUtils
import com.example.rewards.ExpiringRewardSummary
import com.example.ui.AddSheetRequest
import com.example.ui.XTrackUiState
import com.example.ui.components.AmountDirection
import com.example.ui.components.AmountDirectionText
import com.example.ui.components.CategoryIcons
import com.example.ui.components.TrendSparkline
import com.example.ui.components.XBadge
import com.example.ui.components.XBadgeVariant
import com.example.ui.components.XButton
import com.example.ui.components.XButtonVariant
import com.example.ui.components.XCard
import com.example.ui.components.XChip
import com.example.ui.components.XSeparator
import com.example.ui.components.XSheet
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
    var showAccountsBreakdown by remember { mutableStateOf(false) }

    val dailyPace = remember(state.transactions, today) {
        LedgerCalculator.computeDailySpendPace(state.transactions, today)
    }
    val accountsSummary = remember(state.activeAccounts, state.accountBalances) {
        LedgerCalculator.computeAccountTotalsBreakdown(state.activeAccounts, state.accountBalances)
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

    val dimens = XTheme.dimens
    BoxWithConstraints(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = dimens.maxContentWidth),
            contentPadding = PaddingValues(
                start = dimens.screenHorizontalPad,
                end = dimens.screenHorizontalPad,
                top = dimens.screenTopPad,
                bottom = dimens.screenBottomPad
            ),
            verticalArrangement = Arrangement.spacedBy(dimens.sectionSpacing)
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
                    onOpenAdd = onOpenAdd,
                    onOpenAskAi = onOpenAskAi
                )
            }

            item {
                HomeTodaySummaryCard(
                    isLoading = state.isLoading,
                    pace = dailyPace,
                    accountsSummary = accountsSummary,
                    onTapSpent = { onOpenMoneyDrilldown(0, today, TransactionType.EXPENSE) },
                    onTapReceived = { onOpenMoneyDrilldown(0, today, TransactionType.INCOME) },
                    onTapAccounts = { showAccountsBreakdown = true }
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

    if (showAccountsBreakdown) {
        HomeAccountsBreakdownSheet(
            summary = accountsSummary,
            onDismiss = { showAccountsBreakdown = false },
            onOpenAccountsTab = {
                showAccountsBreakdown = false
                onOpenMoneyDrilldown(2, null, null)
            }
        )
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
    val dimens = XTheme.dimens
    val logoShape = RoundedCornerShape(dimens.chipRadius)
    val actionBoxShape = RoundedCornerShape(dimens.chipRadius)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(dimens.tightSpacing)
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(dimens.sectionSpacing)
        ) {
            Box(
                modifier = Modifier
                    .size(dimens.headerLogoSize)
                    .clip(logoShape)
                    .border(1.dp, colors.border, logoShape)
                    .testTag("home_app_logo"),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(R.drawable.xtrack_logo_mark_1796919118629),
                    contentDescription = "xTrack app logo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy((1f * dimens.scale).dp)) {
                Text(
                    text = buildAnnotatedString {
                        withStyle(SpanStyle(color = colors.primary, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.6).sp)) {
                            append("x")
                        }
                        withStyle(SpanStyle(color = colors.foreground, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp)) {
                            append("Track")
                        }
                    },
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.testTag("home_brand_wordmark")
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy((5f * dimens.scale).dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size((6f * dimens.scale).dp)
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
                .clip(actionBoxShape)
                .clickable(onClick = onOpenSearch)
                .testTag("home_search_button"),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(dimens.headerActionBoxSize)
                    .clip(actionBoxShape)
                    .background(colors.inputBackground)
                    .border(1.dp, colors.border, actionBoxShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = "Search xTrack",
                    tint = colors.foreground,
                    modifier = Modifier.size(dimens.iconMd)
                )
            }
        }
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(actionBoxShape)
                .clickable(onClick = onOpenInbox)
                .testTag("inbox_button"),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(dimens.headerActionBoxSize)
                    .clip(actionBoxShape)
                    .background(colors.inputBackground)
                    .border(1.dp, colors.border, actionBoxShape),
                contentAlignment = Alignment.Center
            ) {
                if (state.isParsingInForeground) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(dimens.iconSm),
                        strokeWidth = 2.dp,
                        color = colors.foreground
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.Inbox,
                        contentDescription = "Open Inbox",
                        tint = colors.foreground,
                        modifier = Modifier.size(dimens.iconMd)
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
                        .padding(horizontal = (5f * dimens.scale).dp, vertical = 1.dp)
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
    onOpenAdd: (AddSheetRequest) -> Unit,
    onOpenAskAi: () -> Unit
) {
    val colors = XTheme.colors
    val dimens = XTheme.dimens
    val scrollState = rememberScrollState()
    val expenseChipShape = RoundedCornerShape(dimens.chipRadius + 1.dp)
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
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(dimens.itemSpacing)
    ) {
        // 1st position: Ask AI
        XChip(
            label = "Ask AI",
            leadingIcon = Icons.Outlined.AutoAwesome,
            onClick = onOpenAskAi,
            modifier = Modifier.testTag("quick_chip_ask_ai")
        )
        // Primary filled Expense chip (slightly larger than secondary chips)
        Box(
            modifier = Modifier
                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                .clip(expenseChipShape)
                .clickable(role = Role.Button) {
                    onOpenAdd(AddSheetRequest(RuleParser.ManualTab.EXPENSE))
                }
                .testTag("quick_chip_expense"),
            contentAlignment = Alignment.Center
        ) {
            Row(
                modifier = Modifier
                    .defaultMinSize(minHeight = (dimens.chipMinHeight + 4.dp))
                    .clip(expenseChipShape)
                    .background(colors.primary)
                    .border(1.dp, colors.primary, expenseChipShape)
                    .padding(
                        horizontal = (dimens.chipHorizontalPad + 4.dp),
                        vertical = (dimens.chipVerticalPad + 1.5.dp)
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy((5f * dimens.scale).dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.ArrowUpward,
                    contentDescription = null,
                    tint = colors.primaryForeground,
                    modifier = Modifier.size(dimens.iconSm)
                )
                Text(
                    text = "Expense",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.primaryForeground,
                    maxLines = 1
                )
            }
        }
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
    }
}

@Composable
private fun HomeTodaySummaryCard(
    isLoading: Boolean,
    pace: DailySpendPace,
    accountsSummary: AccountTotalsSummary,
    onTapSpent: () -> Unit,
    onTapReceived: () -> Unit,
    onTapAccounts: () -> Unit
) {
    val colors = XTheme.colors
    val dimens = XTheme.dimens
    val subCardShape = RoundedCornerShape(dimens.chipRadius)

    if (isLoading) {
        XCard(contentPadding = dimens.cardPadding) {
            XSkeleton(Modifier.fillMaxWidth(0.4f), height = (14f * dimens.scale).dp)
            Spacer(Modifier.height(dimens.sectionSpacing))
            XSkeleton(Modifier.fillMaxWidth(), height = (42f * dimens.scale).dp)
        }
    } else {
        val avg7d = pace.avgPrevious6DaysPaise
        val spentToday = pace.spentTodayPaise
        val receivedToday = pace.receivedTodayPaise
        val paceText = remember(pace) {
            when {
                avg7d <= 0L -> "7-day pulse"
                spentToday == 0L -> "Avg ${MoneyUtils.formatInr(avg7d)}/d"
                spentToday == avg7d -> "On 7d avg"
                pace.isUnderOrEqualAvg -> "${pace.percentDeltaVsAvg}% under avg"
                else -> "${pace.percentDeltaVsAvg}% over avg"
            }
        }
        val paceVariant = when {
            avg7d <= 0L || spentToday == 0L -> XBadgeVariant.Secondary
            pace.isUnderOrEqualAvg -> XBadgeVariant.Success
            else -> XBadgeVariant.Warning
        }

        XCard(contentPadding = 0.dp) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (colors.isFlatTheme) {
                            Modifier.background(colors.card)
                        } else {
                            Modifier.background(
                                Brush.linearGradient(
                                    colors = listOf(
                                        colors.primary.copy(alpha = if (colors.isDark) 0.14f else 0.06f),
                                        Color.Transparent
                                    )
                                )
                            )
                        }
                    )
                    .padding(dimens.cardPadding),
                verticalArrangement = Arrangement.spacedBy(dimens.sectionSpacing)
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
                            .clip(subCardShape)
                            .clickable(role = Role.Button, onClick = onTapSpent)
                            .padding(end = dimens.itemSpacing)
                            .testTag("home_today_spent_cell"),
                        verticalArrangement = Arrangement.spacedBy((2f * dimens.scale).dp)
                    ) {
                        Text(
                            text = "Spent today",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            color = colors.mutedForeground
                        )
                        AmountDirectionText(
                            amountPaise = spentToday,
                            direction = AmountDirection.SPENT,
                            style = MaterialTheme.typography.displaySmall,
                            iconSize = dimens.iconLg,
                            showZeroNeutral = true,
                            neutralColor = colors.foreground
                        )
                    }

                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(dimens.tightSpacing)
                    ) {
                        XBadge(text = paceText, variant = paceVariant)
                        if (pace.last7DaysSpend.any { it > 0L }) {
                            TrendSparkline(
                                values = pace.last7DaysSpend,
                                lineColor = if (colors.isFlatTheme) colors.destructive else colors.primary,
                                modifier = Modifier
                                    .width(dimens.sparklineWidth)
                                    .height(dimens.sparklineHeight)
                            )
                        }
                    }
                }

                // Received today strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(subCardShape)
                        .background(colors.secondary.copy(alpha = if (colors.isFlatTheme) 0.7f else 0.45f))
                        .border(1.dp, colors.border.copy(alpha = 0.8f), subCardShape)
                        .clickable(role = Role.Button, onClick = onTapReceived)
                        .padding(horizontal = dimens.cardPadding, vertical = dimens.sectionSpacing)
                        .testTag("home_today_received_cell"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Received today",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.mutedForeground
                    )
                    AmountDirectionText(
                        amountPaise = receivedToday,
                        direction = AmountDirection.RECEIVED,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        iconSize = dimens.iconSm,
                        showZeroNeutral = true,
                        neutralColor = colors.foreground
                    )
                }

                // Bank & cash | Card due + Net summary card (tapping opens account breakdown)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(subCardShape)
                        .background(colors.secondary.copy(alpha = if (colors.isFlatTheme) 0.7f else 0.45f))
                        .border(1.dp, colors.border.copy(alpha = 0.8f), subCardShape)
                        .clickable(role = Role.Button, onClick = onTapAccounts)
                        .padding(horizontal = dimens.cardPadding, vertical = dimens.sectionSpacing)
                        .testTag("home_today_accounts_cell"),
                    verticalArrangement = Arrangement.spacedBy(dimens.itemSpacing)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Bank & cash",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.mutedForeground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = MoneyUtils.formatInr(accountsSummary.bankAndCashPaise),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold).merge(TabularNumberStyle),
                                color = if (accountsSummary.bankAndCashPaise < 0L) colors.destructive else colors.foreground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 10.dp)
                                .width(1.dp)
                                .height(28.dp)
                                .background(colors.border)
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Card due",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.mutedForeground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = MoneyUtils.formatInr(accountsSummary.cardDuePaise),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold).merge(TabularNumberStyle),
                                color = if (accountsSummary.cardDuePaise > 0L) colors.warning else colors.foreground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    XSeparator()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Net",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                color = colors.mutedForeground
                            )
                            Text(
                                text = MoneyUtils.formatInr(accountsSummary.netPaise),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold).merge(TabularNumberStyle),
                                color = when {
                                    accountsSummary.netPaise < 0L -> colors.destructive
                                    accountsSummary.netPaise > 0L -> colors.success
                                    else -> colors.foreground
                                },
                                maxLines = 1
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Accounts",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.mutedForeground
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                                contentDescription = "Open accounts breakdown",
                                tint = colors.mutedForeground,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeAccountsBreakdownSheet(
    summary: AccountTotalsSummary,
    onDismiss: () -> Unit,
    onOpenAccountsTab: () -> Unit
) {
    val colors = XTheme.colors
    XSheet(
        onDismiss = onDismiss,
        title = "Accounts breakdown",
        subtitle = "Bank & cash minus card due"
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            XCard(contentPadding = 12.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Bank & cash", style = MaterialTheme.typography.bodySmall, color = colors.mutedForeground)
                        Text(
                            text = MoneyUtils.formatInr(summary.bankAndCashPaise),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold).merge(TabularNumberStyle),
                            color = colors.foreground
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Card due", style = MaterialTheme.typography.bodySmall, color = colors.mutedForeground)
                        Text(
                            text = MoneyUtils.formatInr(summary.cardDuePaise),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold).merge(TabularNumberStyle),
                            color = if (summary.cardDuePaise > 0L) colors.warning else colors.foreground
                        )
                    }
                    XSeparator()
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Net balance", style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold), color = colors.foreground)
                        Text(
                            text = MoneyUtils.formatInr(summary.netPaise),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold).merge(TabularNumberStyle),
                            color = when {
                                summary.netPaise < 0L -> colors.destructive
                                summary.netPaise > 0L -> colors.success
                                else -> colors.foreground
                            }
                        )
                    }
                }
            }

            summary.items.forEach { row ->
                val acc = row.account
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.secondary.copy(alpha = 0.55f))
                        .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(colors.muted),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = CategoryIcons.iconFor(acc.type.lowercase()),
                            contentDescription = null,
                            tint = colors.foreground,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = acc.name,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = colors.foreground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = when {
                                row.isCreditCard -> "Credit card · Due"
                                row.balancePaise < 0L -> "${acc.type.replace("_", " ")} · Overdrawn"
                                else -> acc.type.replace("_", " ")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.mutedForeground
                        )
                    }
                    Text(
                        text = if (row.isCreditCard) MoneyUtils.formatInr(row.cardDuePaise) else MoneyUtils.formatInr(row.balancePaise),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold).merge(TabularNumberStyle),
                        color = when {
                            row.isCreditCard && row.cardDuePaise > 0L -> colors.warning
                            !row.isCreditCard && row.balancePaise < 0L -> colors.destructive
                            else -> colors.foreground
                        }
                    )
                }
            }

            Spacer(Modifier.height(4.dp))
            XButton(
                onClick = onOpenAccountsTab,
                variant = XButtonVariant.Outline,
                modifier = Modifier.fillMaxWidth().testTag("home_accounts_manage_button")
            ) {
                Text("Manage accounts in Money")
            }
        }
    }
}

