package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.DashboardCustomize
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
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
import com.example.data.local.BuyItemEntity
import com.example.data.local.ReminderEntity
import com.example.data.local.TodoEntity
import com.example.data.local.TransactionEntity
import com.example.data.local.TransactionType
import com.example.data.prefs.AiModelTier
import com.example.domain.HomeLayoutCodec
import com.example.domain.HomeSectionId
import com.example.domain.HomeSummaryMetric
import com.example.domain.SafeToSpendHealth
import com.example.domain.SafeToSpendSummary
import com.example.domain.SmartNudge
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
import com.example.ui.components.AnimatedRupeeText
import com.example.ui.components.TrendSparkline
import com.example.ui.components.XBadge
import com.example.ui.components.XBadgeVariant
import com.example.ui.components.XButton
import com.example.ui.components.XButtonSize
import com.example.ui.components.XButtonVariant
import com.example.ui.components.XCard
import com.example.ui.components.XCardVariant
import com.example.ui.components.XCelebrationSweep
import com.example.ui.components.XDialog
import com.example.ui.components.XLoadingState
import com.example.ui.components.XSeparator
import com.example.ui.components.privacyMaskedMoney
import com.example.ui.components.rememberXHaptics
import com.example.ui.theme.LocalPrivacyMasked
import com.example.ui.theme.LocalTogglePrivacyMasked
import com.example.ui.theme.TabularNumberStyle
import com.example.ui.theme.XTheme

@Composable
fun HomeScreen(
    state: XTrackUiState,
    onOpenInbox: () -> Unit,
    onOpenSearch: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onSubmitComposer: (String, Boolean) -> Unit,
    onAskAiDirect: (String) -> Unit = { onSubmitComposer(it, false) },
    onPickReceiptImage: (() -> Unit)? = null,
    onToggleVoiceLanguage: (String) -> Unit = {},
    triggerVoiceNonce: Int = 0,
    onOpenAskAi: () -> Unit = {},
    onOpenAdd: (AddSheetRequest) -> Unit,
    onToggleReminder: (ReminderEntity) -> Unit,
    onSnoozeReminder: (ReminderEntity, Long, String) -> Unit = { _, _, _ -> },
    onToggleTodo: (TodoEntity) -> Unit,
    onToggleBuy: (BuyItemEntity) -> Unit,
    onOpenCooldownDialog: (BuyItemEntity) -> Unit = {},
    onNudgeAction: (SmartNudge) -> Unit = {},
    onDismissNudge: (String) -> Unit = {},
    canScheduleExactAlarms: Boolean = true,
    onViewAllBuy: () -> Unit,
    onViewAllPlan: () -> Unit = onViewAllBuy,
    onOpenMoney: () -> Unit = {},
    onOpenMoneyDrilldown: (subTab: Int, dayFilter: Long?, typeFilter: String?) -> Unit = { _, _, _ -> onOpenMoney() },
    onDuplicateTransaction: (TransactionEntity, List<com.example.data.local.ExpenseItemEntity>) -> Unit = { _, _ -> },
    onDeleteTransaction: (Long) -> Unit = {},
    onViewSourceSms: (Long) -> Unit = {},
    onSaveMinBalanceBuffer: (Long) -> Unit = {},
    onUpdateHomeLayoutOrder: (List<HomeSectionId>) -> Unit = {},
    onToggleHomeSectionVisible: (HomeSectionId, Boolean) -> Unit = { _, _ -> },
    onSelectHomeSummaryMetric: (HomeSummaryMetric) -> Unit = {},
    onSelectHomeRecentTxCount: (Int) -> Unit = {},
    onResetHomeLayout: () -> Unit = {},
    onToast: (String) -> Unit,
    expiringRewards: List<ExpiringRewardSummary> = emptyList(),
    onOpenRewards: () -> Unit = {}
) {
    val context = LocalContext.current
    val today = state.todayEpochDay
    var showBalanceBreakdown by remember { mutableStateOf(false) }
    var showAllAttentionSheet by remember { mutableStateOf(false) }
    var showCustomizeSheet by remember { mutableStateOf(false) }
    var selectedDetailTx by remember { mutableStateOf<TransactionEntity?>(null) }
    var pendingDeleteTx by remember { mutableStateOf<TransactionEntity?>(null) }

    val dailyPace = remember(state.transactions, today) {
        LedgerCalculator.computeDailySpendPace(state.transactions, today)
    }
    val accountsSummary = remember(state.activeAccounts, state.accountBalances) {
        LedgerCalculator.computeAccountTotalsBreakdown(state.activeAccounts, state.accountBalances)
    }
    val categoriesById = remember(state.categories) { state.categories.associateBy { it.id } }
    val accountsById = remember(state.accounts) { state.accounts.associateBy { it.id } }
    val peopleById = remember(state.people) { state.people.associateBy { it.id } }
    val itemsByTxId = remember(state.expenseItems) { state.expenseItems.groupBy { it.transactionId } }

    val sectionOrder = remember(state.prefs.homeLayoutOrderCsv) {
        HomeLayoutCodec.decodeOrder(state.prefs.homeLayoutOrderCsv)
    }
    val hiddenSections = remember(state.prefs.homeHiddenSectionsCsv) {
        HomeLayoutCodec.decodeHidden(state.prefs.homeHiddenSectionsCsv)
    }
    val preferredMetric = remember(state.prefs.homePreferredSummaryMetric) {
        runCatching { HomeSummaryMetric.valueOf(state.prefs.homePreferredSummaryMetric) }
            .getOrDefault(HomeSummaryMetric.AVAILABLE_TO_SPEND)
    }
    val recentCount = state.prefs.homeRecentTxCount.coerceIn(3, 5)
    val recentTransactions = remember(state.transactions, recentCount) {
        state.transactions
            .sortedWith(compareByDescending<TransactionEntity> { it.dateEpochDay }.thenByDescending { it.id })
            .take(recentCount)
    }

    val activeModelLabel = remember(state.prefs.aiModelTier, state.prefs.customAiModelId) {
        if (state.prefs.aiModelTier == AiModelTier.CUSTOM && state.prefs.customAiModelId.isNotBlank()) {
            state.prefs.customAiModelId
        } else {
            state.prefs.aiModelTier.primaryModelId ?: state.prefs.aiModelTier.label
        }
    }

    val dueSoonCards = remember(state.activeAccounts, state.accountBalances, today) {
        state.activeAccounts.mapNotNull { acc ->
            val info = CreditCardCycleUtils.compute(acc, state.accountBalances[acc.id] ?: acc.openingBalancePaise, today)
                ?: return@mapNotNull null
            val days = info.daysUntilDue ?: return@mapNotNull null
            if (days in 0..5) Triple(acc, info, days) else null
        }.sortedBy { it.third }
    }
    val overdueReminders = remember(state.reminders, today) {
        state.reminders.filter { !it.done && it.epochDay < today }
            .sortedWith(compareBy<ReminderEntity> { it.epochDay }.thenBy { it.timeOfDay })
    }

    val attentionItems = remember(
        today,
        state.safeToSpendSummary,
        state.inboxSummary,
        dueSoonCards,
        expiringRewards,
        overdueReminders,
        state.smartNudges
    ) {
        buildPrioritizedAttentionItems(
            today = today,
            safeSummary = state.safeToSpendSummary,
            inboxSummary = state.inboxSummary,
            dueSoonCards = dueSoonCards,
            expiringRewards = expiringRewards,
            overdueReminders = overdueReminders,
            smartNudges = state.smartNudges,
            onOpenAccounts = { onOpenMoneyDrilldown(2, null, null) },
            onOpenInbox = onOpenInbox,
            onOpenMoney = onOpenMoney,
            onOpenRewards = onOpenRewards,
            onOpenPlan = onViewAllPlan,
            onNudgeAction = onNudgeAction,
            onDismissNudge = onDismissNudge
        )
    }

    val colors = XTheme.colors
    val dimens = XTheme.dimens
    val listState = rememberLazyListState()
    val privacyMasked = LocalPrivacyMasked.current
    val togglePrivacy = LocalTogglePrivacyMasked.current
    val haptics = rememberXHaptics()
    val safePaise = state.safeToSpendSummary?.safeToSpendPaise ?: accountsSummary.netPaise

    val showCollapsingMoneyPill by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val summaryItem = info.visibleItemsInfo.firstOrNull { it.key == "home_overview" }
            if (summaryItem != null) {
                summaryItem.offset + summaryItem.size / 2 < info.viewportStartOffset
            } else {
                info.visibleItemsInfo.firstOrNull()?.let { first -> first.index >= 3 } ?: false
            }
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = dimens.maxContentWidth)
                    .align(Alignment.TopCenter),
                contentPadding = PaddingValues(
                    start = dimens.screenHorizontalPad,
                    end = dimens.screenHorizontalPad,
                    top = dimens.screenTopPad,
                    bottom = dimens.screenBottomPad
                ),
                verticalArrangement = Arrangement.spacedBy(dimens.sectionSpacing)
            ) {
                // 1. Compact Header
                item(key = "home_header") {
                    HomeHeaderRow(
                        state = state,
                        today = today,
                        privacyMasked = privacyMasked,
                        onTogglePrivacy = {
                            haptics.tick()
                            togglePrivacy()
                        },
                        onOpenSearch = onOpenSearch,
                        onOpenInbox = onOpenInbox,
                        onOpenSettings = onOpenSettings
                    )
                }

                if (!canScheduleExactAlarms && state.reminders.any { !it.done }) {
                    item(key = "home_exact_alarm") {
                        HomeExactAlarmBanner(
                            onEnableClick = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                    val i = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                                        data = Uri.parse("package:${context.packageName}")
                                    }
                                    runCatching { context.startActivity(i) }
                                } else {
                                    onOpenSettings()
                                }
                            }
                        )
                    }
                }

                // Customizable Home Sections (defaults to [011] order: Overview -> Composer -> Needs Attention -> Recent Tx -> Today & Upcoming -> Insights)
                sectionOrder.forEach { section ->
                    if (section.canHide && section in hiddenSections) return@forEach
                    when (section) {
                        HomeSectionId.OVERVIEW -> item(key = "home_overview") {
                            HomeFinancialOverviewCard(
                                isLoading = state.isLoading,
                                pace = dailyPace,
                                accountsSummary = accountsSummary,
                                safeSummary = state.safeToSpendSummary,
                                preferredMetric = preferredMetric,
                                onTapSpentToday = { onOpenMoneyDrilldown(0, today, TransactionType.EXPENSE) },
                                onTapMonthSpent = { onOpenMoneyDrilldown(0, null, TransactionType.EXPENSE) },
                                onTapUpcomingBills = onViewAllPlan,
                                onTapBreakdown = { showBalanceBreakdown = true },
                                onDoubleTapPrivacy = {
                                    haptics.tick()
                                    togglePrivacy()
                                }
                            )
                        }

                        HomeSectionId.COMPOSER -> item(key = "home_composer") {
                            HomeVoiceComposerCard(
                                onSubmitComposer = onSubmitComposer,
                                onToast = onToast,
                                isParsingInForeground = state.isParsingInForeground,
                                waitingInboxCount = state.waitingInboxCount,
                                inboxSummary = state.inboxSummary,
                                isOnline = state.isOnline,
                                activeModelLabel = activeModelLabel,
                                onOpenInbox = onOpenInbox,
                                voiceLanguageTag = state.prefs.voiceLanguageTag,
                                onToggleVoiceLanguage = onToggleVoiceLanguage,
                                onPickReceiptImage = onPickReceiptImage,
                                onAskAiDirect = onAskAiDirect,
                                onOpenAskAi = onOpenAskAi,
                                triggerVoiceNonce = triggerVoiceNonce,
                                compactDock = false
                            )
                        }

                        HomeSectionId.NEEDS_ATTENTION -> if (attentionItems.isNotEmpty()) {
                            item(key = "home_needs_attention") {
                                HomeNeedsAttentionSection(
                                    items = attentionItems,
                                    onViewAll = { showAllAttentionSheet = true }
                                )
                            }
                        }

                        HomeSectionId.RECENT_TX -> item(key = "home_recent_tx") {
                            HomeRecentTransactionsSection(
                                transactions = recentTransactions,
                                categoriesById = categoriesById,
                                accountsById = accountsById,
                                peopleById = peopleById,
                                today = today,
                                onSelectTransaction = { selectedDetailTx = it },
                                onViewAll = onOpenMoney,
                                onAddTransaction = { onOpenAdd(AddSheetRequest(com.example.ai.RuleParser.ManualTab.EXPENSE)) }
                            )
                        }

                        HomeSectionId.TODAY_UPCOMING -> item(key = "home_today_unified") {
                            HomeTodayUnifiedSection(
                                today = today,
                                reminders = state.reminders,
                                todos = state.todos,
                                buyItems = state.buyItems,
                                dueSoonCards = dueSoonCards,
                                expiringRewards = expiringRewards,
                                buyVoucherMatches = state.buyVoucherMatches,
                                beforeYouPayHints = state.beforeYouPayHints,
                                monthlyIncomeHintPaise = state.prefs.monthlyIncomeHintPaise,
                                onViewAllPlan = onViewAllPlan,
                                onViewAllBuy = onViewAllBuy,
                                onOpenAdd = onOpenAdd,
                                onToggleReminder = onToggleReminder,
                                onSnoozeReminder = onSnoozeReminder,
                                onToggleTodo = onToggleTodo,
                                onToggleBuy = onToggleBuy,
                                onOpenCooldownDialog = onOpenCooldownDialog,
                                onOpenMoney = onOpenMoney,
                                onOpenRewards = onOpenRewards
                            )
                        }

                        HomeSectionId.INSIGHTS -> {
                            val canCelebrate = state.safeToSpendSummary?.suppressCelebration != true &&
                                !state.isLoading &&
                                dailyPace.spentTodayPaise > 0L &&
                                dailyPace.avgPrevious6DaysPaise > 0L &&
                                dailyPace.isUnderOrEqualAvg
                            if (canCelebrate) {
                                item(key = "home_insights") {
                                    XCelebrationSweep(
                                        title = if (dailyPace.percentDeltaVsAvg > 0) {
                                            "${dailyPace.percentDeltaVsAvg}% under your 7-day avg"
                                        } else {
                                            "Right on your 7-day avg"
                                        },
                                        subtitle = "Steady spending pace today",
                                        triggerKey = "pace_${today}_${dailyPace.percentDeltaVsAvg}"
                                    )
                                }
                            }
                        }
                    }
                }

                // Optional subtle Customize Home affordance
                item(key = "home_customize_footer") {
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        XButton(
                            onClick = { showCustomizeSheet = true },
                            variant = XButtonVariant.Text,
                            size = XButtonSize.Sm,
                            modifier = Modifier.testTag("home_customize_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DashboardCustomize,
                                contentDescription = null,
                                modifier = Modifier.size(dimens.iconSm)
                            )
                            Text("Customize Home")
                        }
                    }
                }
            }

            // Scroll-linked collapsing pill when overview card scrolls away
            AnimatedVisibility(
                visible = showCollapsingMoneyPill && !state.isLoading,
                enter = fadeIn() + slideInVertically { -it / 2 },
                exit = fadeOut() + slideOutVertically { -it / 2 },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = dimens.screenTopPad)
            ) {
                Row(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .clickable {
                            haptics.tick()
                            togglePrivacy()
                        }
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(colors.card.copy(alpha = 0.94f))
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(if (safePaise < 0L) colors.overdue else colors.success)
                        )
                        Text(
                            text = if (safePaise < 0L) {
                                "${privacyMaskedMoney(MoneyUtils.formatInr(kotlin.math.abs(safePaise)))} shortfall"
                            } else {
                                "${privacyMaskedMoney(MoneyUtils.formatInr(safePaise))} available"
                            },
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold).merge(TabularNumberStyle),
                            color = colors.foreground,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }

    if (showBalanceBreakdown) {
        HomeBalanceBreakdownSheet(
            summary = accountsSummary,
            breakdown = state.safeToSpendSummary?.breakdown,
            today = today,
            onDismiss = { showBalanceBreakdown = false },
            onOpenAccountsTab = {
                showBalanceBreakdown = false
                onOpenMoneyDrilldown(2, null, null)
            },
            onOpenPlanTab = {
                showBalanceBreakdown = false
                onViewAllPlan()
            }
        )
    }

    if (showAllAttentionSheet) {
        HomeAllAttentionSheet(
            items = attentionItems,
            onDismiss = { showAllAttentionSheet = false }
        )
    }

    if (showCustomizeSheet) {
        HomeCustomizationSheet(
            currentOrder = sectionOrder,
            hiddenSections = hiddenSections,
            preferredMetric = preferredMetric,
            recentTxCount = recentCount,
            minBalanceBufferPaise = state.prefs.minBalanceBufferPaise,
            onMoveSection = { from, to ->
                if (to in sectionOrder.indices && from != to) {
                    val mutable = sectionOrder.toMutableList()
                    val moved = mutable.removeAt(from)
                    mutable.add(to, moved)
                    onUpdateHomeLayoutOrder(mutable)
                }
            },
            onToggleSectionVisible = onToggleHomeSectionVisible,
            onSelectSummaryMetric = onSelectHomeSummaryMetric,
            onSelectRecentTxCount = onSelectHomeRecentTxCount,
            onSaveMinBalanceBuffer = onSaveMinBalanceBuffer,
            onResetDefault = onResetHomeLayout,
            onDismiss = { showCustomizeSheet = false }
        )
    }

    selectedDetailTx?.let { tx ->
        TransactionDetailSheet(
            tx = tx,
            items = itemsByTxId[tx.id].orEmpty(),
            category = categoriesById[tx.categoryId],
            account = accountsById[tx.accountId],
            toAccount = accountsById[tx.toAccountId],
            person = peopleById[tx.personId],
            onDismiss = { selectedDetailTx = null },
            onViewSourceSms = onViewSourceSms,
            onEdit = {
                selectedDetailTx = null
                onOpenAdd(AddSheetRequest(editTransaction = tx, editTransactionItems = itemsByTxId[tx.id].orEmpty()))
            },
            onDuplicate = {
                selectedDetailTx = null
                onDuplicateTransaction(tx, itemsByTxId[tx.id].orEmpty())
            },
            onDeleteRequest = {
                selectedDetailTx = null
                pendingDeleteTx = tx
            }
        )
    }

    pendingDeleteTx?.let { tx ->
        XDialog(
            title = "Delete transaction?",
            description = "This removes ${MoneyUtils.formatInr(tx.amountPaise)} from your ledger.",
            confirmLabel = "Delete",
            destructive = true,
            onConfirm = {
                pendingDeleteTx = null
                onDeleteTransaction(tx.id)
            },
            onDismiss = { pendingDeleteTx = null }
        )
    }
}

@Composable
private fun HomeHeaderRow(
    state: XTrackUiState,
    today: Long,
    privacyMasked: Boolean,
    onTogglePrivacy: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenInbox: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val colors = XTheme.colors
    val dimens = XTheme.dimens
    val actionableCount = state.inboxSummary.totalActionableCount

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(0.dp)
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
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
                Text(
                    text = buildAnnotatedString {
                        withStyle(SpanStyle(color = colors.primary, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.6).sp)) {
                            append("x")
                        }
                        withStyle(SpanStyle(color = colors.foreground, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp)) {
                            append("Track")
                        }
                    },
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("home_brand_wordmark")
                )
            }

        IconButton(
            onClick = onOpenSearch,
            modifier = Modifier.size(48.dp).testTag("home_search_button")
        ) {
            Icon(
                imageVector = Icons.Outlined.Search,
                contentDescription = "Search xTrack",
                tint = colors.foreground,
                modifier = Modifier.size(dimens.iconMd)
            )
        }
        IconButton(
            onClick = onTogglePrivacy,
            modifier = Modifier.size(48.dp).testTag("home_privacy_toggle")
        ) {
            Icon(
                imageVector = if (privacyMasked) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                contentDescription = if (privacyMasked) "Show balances" else "Hide balances",
                tint = if (privacyMasked) colors.primary else colors.foreground,
                modifier = Modifier.size(dimens.iconMd)
            )
        }
        Box(
            modifier = Modifier.size(48.dp),
            contentAlignment = Alignment.Center
        ) {
            IconButton(
                onClick = onOpenInbox,
                modifier = Modifier.size(48.dp).testTag("inbox_button")
            ) {
                if (state.isParsingInForeground) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(dimens.iconSm),
                        strokeWidth = 2.dp,
                        color = colors.primary
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.Inbox,
                        contentDescription = if (actionableCount > 0) "Open Inbox ($actionableCount items)" else "Open Inbox",
                        tint = colors.foreground,
                        modifier = Modifier.size(dimens.iconMd)
                    )
                }
            }
            if (actionableCount > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 6.dp, end = 6.dp)
                        .clip(CircleShape)
                        .background(if (state.inboxSummary.failedCount > 0) colors.overdue else colors.primary)
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                        .testTag("home_inbox_badge")
                ) {
                    Text(
                        text = if (actionableCount > 99) "99+" else actionableCount.toString(),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 12.sp),
                        color = colors.primaryForeground
                    )
                }
            }
        }
        IconButton(
            onClick = onOpenSettings,
            modifier = Modifier.size(48.dp).testTag("home_settings_button")
        ) {
            Icon(
                imageVector = Icons.Outlined.Settings,
                contentDescription = "Open Settings",
                tint = colors.foreground,
                modifier = Modifier.size(dimens.iconMd)
            )
        }
        }
        Row(
            modifier = Modifier.padding(start = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(if (state.isOnline) colors.success else colors.upcoming)
            )
            val dateLabel = DateUtils.formatHeaderDate(today)
            Text(
                text = if (state.isOnline) dateLabel else "$dateLabel · Offline",
                style = MaterialTheme.typography.labelSmall,
                color = if (state.isOnline) colors.mutedForeground else colors.upcoming,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HomeFinancialOverviewCard(
    isLoading: Boolean,
    pace: DailySpendPace,
    accountsSummary: AccountTotalsSummary,
    safeSummary: SafeToSpendSummary?,
    preferredMetric: HomeSummaryMetric,
    onTapSpentToday: () -> Unit,
    onTapMonthSpent: () -> Unit,
    onTapUpcomingBills: () -> Unit,
    onTapBreakdown: () -> Unit,
    onDoubleTapPrivacy: () -> Unit
) {
    val colors = XTheme.colors
    val dimens = XTheme.dimens

    if (isLoading) {
        XLoadingState(message = "Calculating balances…", rows = 3)
        return
    }

    val safePaise = safeSummary?.safeToSpendPaise ?: accountsSummary.netPaise
    val upcomingBillsPaise = safeSummary?.upcomingBills7DaysPaise ?: 0L
    val spentToday = pace.spentTodayPaise
    val spentMonth = safeSummary?.spentThisMonthPaise ?: 0L
    val health = safeSummary?.health ?: if (safePaise < 0L) SafeToSpendHealth.NEGATIVE else SafeToSpendHealth.HEALTHY

    val heroLabel: String
    val heroAmountPaise: Long
    val heroSubMessage: String
    val heroColor: Color
    val statusBadgeText: String?
    val statusBadgeVariant: XBadgeVariant

    when (preferredMetric) {
        HomeSummaryMetric.TODAY_SPENT -> {
            heroLabel = "Spent today"
            heroAmountPaise = spentToday
            heroSubMessage = "Tap to inspect full account balance breakdown"
            heroColor = if (spentToday > 0L) colors.destructive else colors.foreground
            statusBadgeText = null
            statusBadgeVariant = XBadgeVariant.Secondary
        }
        HomeSummaryMetric.MONTH_SPENT -> {
            heroLabel = "Spent this month"
            heroAmountPaise = spentMonth
            heroSubMessage = "Tap to inspect full account balance breakdown"
            heroColor = if (spentMonth > 0L) colors.foreground else colors.mutedForeground
            statusBadgeText = null
            statusBadgeVariant = XBadgeVariant.Secondary
        }
        HomeSummaryMetric.UPCOMING_OBLIGATIONS -> {
            heroLabel = "Upcoming bills (7d)"
            heroAmountPaise = upcomingBillsPaise
            heroSubMessage = "Tap to view all scheduled commitments"
            heroColor = if (upcomingBillsPaise > 0L) colors.upcoming else colors.foreground
            statusBadgeText = null
            statusBadgeVariant = XBadgeVariant.Warning
        }
        HomeSummaryMetric.AVAILABLE_TO_SPEND -> {
            heroLabel = safeSummary?.statusHeadline ?: "Available to spend"
            heroAmountPaise = if (health == SafeToSpendHealth.NEGATIVE) kotlin.math.abs(safePaise) else safePaise
            heroSubMessage = safeSummary?.statusMessage ?: "Bank & cash minus card due & 7-day bills"
            heroColor = when (health) {
                SafeToSpendHealth.NEGATIVE -> colors.overdue
                SafeToSpendHealth.LOW, SafeToSpendHealth.UNVERIFIED_BALANCES, SafeToSpendHealth.PENDING_TRANSACTIONS -> colors.upcoming
                SafeToSpendHealth.INCOMPLETE_ACCOUNTS -> colors.mutedForeground
                SafeToSpendHealth.HEALTHY -> colors.foreground
            }
            statusBadgeText = when (health) {
                SafeToSpendHealth.NEGATIVE -> "Shortfall"
                SafeToSpendHealth.LOW -> "Low buffer"
                SafeToSpendHealth.INCOMPLETE_ACCOUNTS -> "Setup"
                SafeToSpendHealth.UNVERIFIED_BALANCES -> "Verify"
                SafeToSpendHealth.PENDING_TRANSACTIONS -> "Pending"
                SafeToSpendHealth.HEALTHY -> if (pace.avgPrevious6DaysPaise > 0L && spentToday > 0L) {
                    if (pace.isUnderOrEqualAvg) "${pace.percentDeltaVsAvg}% under avg" else "${pace.percentDeltaVsAvg}% over avg"
                } else null
            }
            statusBadgeVariant = when (health) {
                SafeToSpendHealth.NEGATIVE -> XBadgeVariant.Destructive
                SafeToSpendHealth.LOW, SafeToSpendHealth.UNVERIFIED_BALANCES, SafeToSpendHealth.PENDING_TRANSACTIONS -> XBadgeVariant.Warning
                SafeToSpendHealth.INCOMPLETE_ACCOUNTS -> XBadgeVariant.Info
                SafeToSpendHealth.HEALTHY -> if (pace.isUnderOrEqualAvg) XBadgeVariant.Success else XBadgeVariant.Warning
            }
        }
    }

    XCard(variant = XCardVariant.Surface, contentPadding = 0.dp) {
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
                                    when (health) {
                                        SafeToSpendHealth.NEGATIVE -> colors.overdue.copy(alpha = if (colors.isDark) 0.14f else 0.06f)
                                        SafeToSpendHealth.LOW -> colors.upcoming.copy(alpha = if (colors.isDark) 0.12f else 0.05f)
                                        else -> colors.primary.copy(alpha = if (colors.isDark) 0.12f else 0.05f)
                                    },
                                    Color.Transparent
                                )
                            )
                        )
                    }
                )
                .padding(horizontal = dimens.cardPadding, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(dimens.controlRadius))
                    .combinedClickable(
                        role = Role.Button,
                        onClick = onTapBreakdown,
                        onDoubleClick = onDoubleTapPrivacy
                    )
                    .testTag("home_safe_to_spend_cell"),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (health == SafeToSpendHealth.NEGATIVE && preferredMetric == HomeSummaryMetric.AVAILABLE_TO_SPEND) {
                            Icon(
                                imageVector = Icons.Outlined.ErrorOutline,
                                contentDescription = "Projected shortfall",
                                tint = colors.overdue,
                                modifier = Modifier.size(16.dp)
                            )
                        } else if ((health == SafeToSpendHealth.LOW || health == SafeToSpendHealth.UNVERIFIED_BALANCES) &&
                            preferredMetric == HomeSummaryMetric.AVAILABLE_TO_SPEND
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.WarningAmber,
                                contentDescription = "Balance caution",
                                tint = colors.upcoming,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Text(
                            text = heroLabel,
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            color = colors.mutedForeground,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    AnimatedRupeeText(
                        amountPaise = heroAmountPaise,
                        style = MaterialTheme.typography.displaySmall,
                        color = heroColor
                    )
                    Text(
                        text = heroSubMessage,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.mutedForeground,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (statusBadgeText != null) {
                        XBadge(text = statusBadgeText, variant = statusBadgeVariant)
                    }
                    if (pace.last7DaysSpend.any { it > 0L } && health == SafeToSpendHealth.HEALTHY) {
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

            XSeparator()

            // 3 compact secondary stats: Today | Month | Upcoming bills
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OverviewStatTile(
                    label = "Today",
                    amountPaise = spentToday,
                    direction = AmountDirection.SPENT,
                    modifier = Modifier.weight(1f).testTag("home_today_spent_cell"),
                    onClick = onTapSpentToday
                )
                OverviewStatTile(
                    label = "This month",
                    amountPaise = spentMonth,
                    direction = AmountDirection.SPENT,
                    modifier = Modifier.weight(1f).testTag("home_month_spent_cell"),
                    onClick = onTapMonthSpent
                )
                OverviewStatTile(
                    label = "Bills (7d)",
                    amountPaise = upcomingBillsPaise,
                    direction = AmountDirection.UPCOMING,
                    modifier = Modifier.weight(1f).testTag("home_upcoming_bills_cell"),
                    onClick = onTapUpcomingBills
                )
            }

            // Subtle breakdown trigger row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 40.dp)
                    .clip(RoundedCornerShape(dimens.controlRadius))
                    .background(colors.secondary.copy(alpha = if (colors.isFlatTheme) 0.48f else 0.3f))
                    .clickable(role = Role.Button, onClick = onTapBreakdown)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .testTag("home_today_accounts_cell"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "See balance breakdown & accounts",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.foreground
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = "Open balance breakdown",
                    tint = colors.mutedForeground,
                    modifier = Modifier.size(dimens.iconSm)
                )
            }
        }
    }
}

@Composable
private fun OverviewStatTile(
    label: String,
    amountPaise: Long,
    direction: AmountDirection,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val colors = XTheme.colors
    val dimens = XTheme.dimens
    Column(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(dimens.controlRadius))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = colors.mutedForeground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        AmountDirectionText(
            amountPaise = amountPaise,
            direction = direction,
            style = MaterialTheme.typography.titleSmall,
            iconSize = 13.dp,
            showZeroNeutral = true,
            neutralColor = colors.foreground
        )
    }
}
