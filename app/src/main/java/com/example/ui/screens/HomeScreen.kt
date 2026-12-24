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
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.graphicsLayer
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
import com.example.data.local.TransactionType
import com.example.data.prefs.AiModelTier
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
import com.example.ui.components.CategoryIcons
import com.example.ui.components.TrendSparkline
import com.example.ui.components.XBadge
import com.example.ui.components.XBadgeVariant
import com.example.ui.components.XButton
import com.example.ui.components.XButtonVariant
import com.example.ui.components.XCard
import com.example.ui.components.XCelebrationSweep
import com.example.ui.components.XSeparator
import com.example.ui.components.XSheet
import com.example.ui.components.XSkeleton
import com.example.ui.components.privacyMaskedMoney
import com.example.ui.components.rememberXHaptics
import com.example.ui.theme.LocalPrivacyMasked
import com.example.ui.theme.LocalTogglePrivacyMasked
import com.example.ui.theme.TabularNumberStyle
import com.example.ui.theme.XTheme
import java.util.Calendar
import java.util.TimeZone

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
    onToast: (String) -> Unit,
    expiringRewards: List<ExpiringRewardSummary> = emptyList(),
    onOpenRewards: () -> Unit = {}
) {
    val context = LocalContext.current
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

    // Upcoming credit card bills due within 5 days
    val dueSoonCards = remember(state.activeAccounts, state.accountBalances, today) {
        state.activeAccounts.mapNotNull { acc ->
            val info = CreditCardCycleUtils.compute(acc, state.accountBalances[acc.id] ?: acc.openingBalancePaise, today)
                ?: return@mapNotNull null
            val days = info.daysUntilDue ?: return@mapNotNull null
            if (days in 0..5) Triple(acc, info, days) else null
        }.sortedBy { it.third }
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
            val summaryItem = info.visibleItemsInfo.firstOrNull { it.key == "home_summary" }
            if (summaryItem != null) {
                summaryItem.offset + summaryItem.size / 2 < info.viewportStartOffset
            } else {
                info.visibleItemsInfo.firstOrNull()?.let { first -> first.index >= 3 } ?: false
            }
        }
    }

    // Time-of-Day Adaptive Cockpit (IST):
    // Sunday evening (Sun >= 17h): Float smart nudges / weekly reset right to top.
    val istCal = remember(today) {
        Calendar.getInstance(TimeZone.getTimeZone("Asia/Kolkata"))
    }
    val istHour = istCal.get(Calendar.HOUR_OF_DAY)
    val isSundayEvening = istCal.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY && istHour >= 17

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

                // Quick Entry Composer at the top of Home (never hidden behind bottom bar or keyboard)
                item(key = "home_composer") {
                    HomeVoiceComposerCard(
                        onSubmitComposer = onSubmitComposer,
                        onToast = onToast,
                        isParsingInForeground = state.isParsingInForeground,
                        waitingInboxCount = state.waitingInboxCount,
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

                if (isSundayEvening && state.smartNudges.isNotEmpty()) {
                    item(key = "home_nudges_top") {
                        HomeSmartNudgesStrip(
                            nudges = state.smartNudges,
                            onNudgeAction = onNudgeAction,
                            onDismissNudge = onDismissNudge
                        )
                    }
                }

                // Zone 1: Hero Safe to Spend card
                item(key = "home_summary") {
                    HomeTodaySummaryCard(
                        isLoading = state.isLoading,
                        pace = dailyPace,
                        accountsSummary = accountsSummary,
                        safeToSpendSummary = state.safeToSpendSummary,
                        onTapSpent = { onOpenMoneyDrilldown(0, today, TransactionType.EXPENSE) },
                        onTapReceived = { onOpenMoneyDrilldown(0, today, TransactionType.INCOME) },
                        onTapAccounts = { showAccountsBreakdown = true },
                        onDoubleTapPrivacy = {
                            haptics.tick()
                            togglePrivacy()
                        }
                    )
                }

                // Calm micro-celebration when today's spend is under/at 7-day average
                if (!state.isLoading && dailyPace.spentTodayPaise > 0L && dailyPace.avgPrevious6DaysPaise > 0L && dailyPace.isUnderOrEqualAvg) {
                    item(key = "home_under_avg_celebration") {
                        XCelebrationSweep(
                            title = if (dailyPace.percentDeltaVsAvg > 0) {
                                "${dailyPace.percentDeltaVsAvg}% under your 7-day avg"
                            } else {
                                "Right on your 7-day avg"
                            },
                            subtitle = "Steady pace today",
                            triggerKey = "pace_${today}_${dailyPace.percentDeltaVsAvg}"
                        )
                    }
                }

                if (!isSundayEvening && state.smartNudges.isNotEmpty()) {
                    item(key = "home_nudges") {
                        HomeSmartNudgesStrip(
                            nudges = state.smartNudges,
                            onNudgeAction = onNudgeAction,
                            onDismissNudge = onDismissNudge
                        )
                    }
                }

                // Zone 3: Unified Today list (Now | Buy | To-do | Reminders) capped at 5 rows + View all
                item(key = "home_today_unified") {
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
            }

            // Scroll-linked collapsing money pill at top when hero card scrolls away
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
                            .border(0.75.dp, colors.border.copy(alpha = 0.72f), RoundedCornerShape(999.dp))
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(if (safePaise < 0L) colors.destructive else colors.success)
                        )
                        Text(
                            text = "${privacyMaskedMoney(MoneyUtils.formatInr(safePaise))} safe",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold).merge(TabularNumberStyle),
                            color = colors.foreground,
                            maxLines = 1
                        )
                    }
                }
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
    privacyMasked: Boolean,
    onTogglePrivacy: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenInbox: () -> Unit,
    onOpenSettings: () -> Unit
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
                .clickable(onClick = onTogglePrivacy)
                .testTag("home_privacy_toggle"),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(dimens.headerActionBoxSize)
                    .clip(actionBoxShape)
                    .background(if (privacyMasked) colors.primary.copy(alpha = 0.14f) else colors.inputBackground)
                    .border(0.75.dp, if (privacyMasked) colors.primary.copy(alpha = 0.4f) else colors.border.copy(alpha = 0.72f), actionBoxShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (privacyMasked) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                    contentDescription = if (privacyMasked) "Show balances" else "Hide balances",
                    tint = if (privacyMasked) colors.primary else colors.foreground,
                    modifier = Modifier.size(dimens.iconMd)
                )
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
                    .border(0.75.dp, colors.border.copy(alpha = 0.72f), actionBoxShape),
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
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(actionBoxShape)
                .clickable(onClick = onOpenSettings)
                .testTag("home_settings_button"),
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
                    imageVector = Icons.Outlined.Settings,
                    contentDescription = "Open Settings",
                    tint = colors.foreground,
                    modifier = Modifier.size(dimens.iconMd)
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HomeTodaySummaryCard(
    isLoading: Boolean,
    pace: DailySpendPace,
    accountsSummary: AccountTotalsSummary,
    safeToSpendSummary: SafeToSpendSummary?,
    onTapSpent: () -> Unit,
    onTapReceived: () -> Unit,
    onTapAccounts: () -> Unit,
    onDoubleTapPrivacy: () -> Unit = {}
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
        val safePaise = safeToSpendSummary?.safeToSpendPaise ?: accountsSummary.netPaise
        val upcomingBillsPaise = safeToSpendSummary?.upcomingBills7DaysPaise ?: 0L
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
                // Hero top row: Safe to Spend + 7d sparkline & pace badge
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
                            .combinedClickable(
                                role = Role.Button,
                                onClick = onTapAccounts,
                                onDoubleClick = onDoubleTapPrivacy
                            )
                            .padding(end = dimens.itemSpacing)
                            .testTag("home_safe_to_spend_cell"),
                        verticalArrangement = Arrangement.spacedBy((2f * dimens.scale).dp)
                    ) {
                        Text(
                            text = "Safe to spend",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            color = colors.mutedForeground
                        )
                        AnimatedRupeeText(
                            amountPaise = safePaise,
                            style = MaterialTheme.typography.displaySmall,
                            color = if (safePaise < 0L) colors.destructive else colors.foreground
                        )
                        Text(
                            text = if (upcomingBillsPaise > 0L) {
                                "Net ${privacyMaskedMoney(MoneyUtils.formatInr(accountsSummary.netPaise))} − ${privacyMaskedMoney(MoneyUtils.formatInr(upcomingBillsPaise))} bills (7d)"
                            } else {
                                "Bank & cash minus card due · double-tap to hide"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.mutedForeground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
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

                XSeparator()

                // Flattened Spent today & Received today row (no nested bordered boxes)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(subCardShape)
                            .clickable(role = Role.Button, onClick = onTapSpent)
                            .padding(horizontal = 6.dp, vertical = dimens.tightSpacing)
                            .testTag("home_today_spent_cell"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Spent",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.mutedForeground
                        )
                        AmountDirectionText(
                            amountPaise = spentToday,
                            direction = AmountDirection.SPENT,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            iconSize = dimens.iconXs,
                            showZeroNeutral = true,
                            neutralColor = colors.foreground
                        )
                    }
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 8.dp)
                            .width(0.5.dp)
                            .height(24.dp)
                            .background(colors.border.copy(alpha = 0.7f))
                    )
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(subCardShape)
                            .clickable(role = Role.Button, onClick = onTapReceived)
                            .padding(horizontal = 6.dp, vertical = dimens.tightSpacing)
                            .testTag("home_today_received_cell"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Received",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.mutedForeground
                        )
                        AmountDirectionText(
                            amountPaise = receivedToday,
                            direction = AmountDirection.RECEIVED,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            iconSize = dimens.iconXs,
                            showZeroNeutral = true,
                            neutralColor = colors.foreground
                        )
                    }
                }

                // Soft tonal Bank & cash | Card due + Net strip (no heavy nested border)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(subCardShape)
                        .background(colors.secondary.copy(alpha = if (colors.isFlatTheme) 0.5f else 0.34f))
                        .clickable(role = Role.Button, onClick = onTapAccounts)
                        .padding(horizontal = dimens.cardPadding, vertical = dimens.itemSpacing)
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
                            AnimatedRupeeText(
                                amountPaise = accountsSummary.bankAndCashPaise,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = if (accountsSummary.bankAndCashPaise < 0L) colors.destructive else colors.foreground
                            )
                        }
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 10.dp)
                                .width(0.5.dp)
                                .height(26.dp)
                                .background(colors.border.copy(alpha = 0.7f))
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
                            AnimatedRupeeText(
                                amountPaise = accountsSummary.cardDuePaise,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = if (accountsSummary.cardDuePaise > 0L) colors.warning else colors.foreground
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
                            AnimatedRupeeText(
                                amountPaise = accountsSummary.netPaise,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = when {
                                    accountsSummary.netPaise < 0L -> colors.destructive
                                    accountsSummary.netPaise > 0L -> colors.success
                                    else -> colors.foreground
                                }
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
        subtitle = "Bank & cash minus card due",
        scrollable = true
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            XCard(contentPadding = 12.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Bank & cash", style = MaterialTheme.typography.bodySmall, color = colors.mutedForeground)
                        Text(
                            text = privacyMaskedMoney(MoneyUtils.formatInr(summary.bankAndCashPaise)),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold).merge(TabularNumberStyle),
                            color = colors.foreground
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Card due", style = MaterialTheme.typography.bodySmall, color = colors.mutedForeground)
                        Text(
                            text = privacyMaskedMoney(MoneyUtils.formatInr(summary.cardDuePaise)),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold).merge(TabularNumberStyle),
                            color = if (summary.cardDuePaise > 0L) colors.warning else colors.foreground
                        )
                    }
                    XSeparator()
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Net balance", style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold), color = colors.foreground)
                        Text(
                            text = privacyMaskedMoney(MoneyUtils.formatInr(summary.netPaise)),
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
                        text = privacyMaskedMoney(
                            if (row.isCreditCard) MoneyUtils.formatInr(row.cardDuePaise) else MoneyUtils.formatInr(row.balancePaise)
                        ),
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

