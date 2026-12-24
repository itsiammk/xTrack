package com.example.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Autorenew
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.TrendingUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.AccountEntity
import com.example.data.local.CategoryEntity
import com.example.data.local.ExpenseItemEntity
import com.example.data.local.LedgerKind
import com.example.data.local.TransactionEntity
import com.example.data.local.TransactionType
import com.example.domain.util.DateUtils
import com.example.domain.util.LedgerCalculator
import com.example.domain.util.MoneyUtils
import com.example.ui.AddSheetRequest
import com.example.ui.XTrackUiState
import com.example.ui.components.AmountDirection
import com.example.ui.components.AnimatedRupeeText
import com.example.ui.components.CategoryDonutChart
import com.example.ui.components.privacyMaskedMoney
import com.example.ui.components.CategorySlice
import com.example.ui.components.DailyBarsChart
import com.example.ui.components.DayBarPoint
import com.example.ui.components.MonthlyCashflowPoint
import com.example.ui.components.SixMonthCashflowChart
import com.example.ui.components.TrendSparkline
import com.example.ui.components.XBadge
import com.example.ui.components.XBadgeVariant
import com.example.ui.components.XButton
import com.example.ui.components.XButtonSize
import com.example.ui.components.XButtonVariant
import com.example.ui.components.XCard
import com.example.ui.components.XChip
import com.example.ui.components.XSegmentedControl
import com.example.ui.theme.TabularNumberStyle
import com.example.ui.theme.XTheme

enum class MoneyRange(val label: String) {
    DAY("Day"), WEEK("Week"), MONTH("Month"), YEAR("Year"), CUSTOM("Custom")
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MoneyScreen(
    state: XTrackUiState,
    onOpenExport: () -> Unit,
    onOpenSettings: () -> Unit = {},
    onOpenSubscriptionRadar: () -> Unit = {},
    onRefreshMonthlyBrief: () -> Unit = {},
    onOpenAdd: (AddSheetRequest) -> Unit,
    onDeleteTransaction: (Long) -> Unit,
    onDuplicateTransaction: (TransactionEntity, List<ExpenseItemEntity>) -> Unit,
    onSetBudget: (Long, Long) -> Unit,
    onSaveAccount: (AccountEntity) -> Unit,
    onClearExternalAccountFilter: () -> Unit,
    onClearMoneyNavRequest: () -> Unit = {},
    onViewSourceSms: (Long) -> Unit = {}
) {
    val colors = XTheme.colors
    val today = state.todayEpochDay

    var rangeIndex by rememberSaveable { mutableIntStateOf(MoneyRange.MONTH.ordinal) }
    var anchorDay by rememberSaveable { mutableLongStateOf(today) }
    var customStart by rememberSaveable { mutableLongStateOf(DateUtils.startOfMonth(today)) }
    var customEnd by rememberSaveable { mutableLongStateOf(today) }
    var chartMode by rememberSaveable { mutableIntStateOf(0) } // 0=By category, 1=By day, 2=6-mo trend
    var subTab by rememberSaveable { mutableIntStateOf(0) } // 0=Transactions, 1=Categories, 2=Accounts

    // Filters
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var filterType by remember { mutableStateOf<String?>(null) }
    var filterSource by remember { mutableStateOf<String?>(null) }
    var filterCategoryId by remember { mutableStateOf<Long?>(null) }
    var filterAccountId by remember { mutableStateOf<Long?>(null) }
    var filterDay by remember { mutableStateOf<Long?>(null) }
    var filterMinRupees by remember { mutableStateOf("") }
    var filterMaxRupees by remember { mutableStateOf("") }

    var showFilterSheet by remember { mutableStateOf(false) }
    var showCustomStartPicker by remember { mutableStateOf(false) }
    var showCustomEndPicker by remember { mutableStateOf(false) }
    var detailTx by remember { mutableStateOf<TransactionEntity?>(null) }
    var deleteConfirmTx by remember { mutableStateOf<TransactionEntity?>(null) }
    var budgetCategory by remember { mutableStateOf<CategoryEntity?>(null) }
    var showAddAccountSheet by remember { mutableStateOf(false) }
    var editingAccount by remember { mutableStateOf<AccountEntity?>(null) }

    LaunchedEffect(state.moneyFilterAccountId) {
        if (state.moneyFilterAccountId != null) {
            filterAccountId = state.moneyFilterAccountId
            subTab = 0
            onClearExternalAccountFilter()
        }
    }

    LaunchedEffect(state.moneyNavRequest) {
        val req = state.moneyNavRequest ?: return@LaunchedEffect
        subTab = req.subTab
        filterDay = req.dayFilter
        filterType = req.typeFilter
        filterAccountId = null
        filterCategoryId = null
        if (req.dayFilter != null) {
            rangeIndex = req.rangeIndex ?: MoneyRange.MONTH.ordinal
            anchorDay = req.dayFilter
        }
        onClearMoneyNavRequest()
    }

    var lastResetImportGen by rememberSaveable { mutableIntStateOf(state.importGeneration) }
    var lastSnappedImportGen by rememberSaveable { mutableIntStateOf(state.importGeneration) }

    LaunchedEffect(state.importGeneration) {
        if (state.importGeneration > lastResetImportGen) {
            lastResetImportGen = state.importGeneration
            searchQuery = ""
            filterType = null
            filterSource = null
            filterCategoryId = null
            filterAccountId = null
            filterDay = null
            filterMinRupees = ""
            filterMaxRupees = ""
        }
    }

    LaunchedEffect(state.importGeneration, state.transactions) {
        if (state.importGeneration > lastSnappedImportGen && state.transactions.isNotEmpty()) {
            lastSnappedImportGen = state.importGeneration
            val latestDay = state.transactions.maxOfOrNull { it.dateEpochDay }
            val currentStart = DateUtils.startOfMonth(anchorDay)
            val currentEnd = DateUtils.endOfMonth(anchorDay)
            val hasInCurrentMonth = state.transactions.any { it.dateEpochDay in currentStart..currentEnd }
            if (!hasInCurrentMonth && latestDay != null) {
                rangeIndex = MoneyRange.MONTH.ordinal
                anchorDay = latestDay
            }
        }
    }

    val range = MoneyRange.entries[rangeIndex]
    val (startDay, endDay, rangeLabel) = remember(range, anchorDay, customStart, customEnd) {
        when (range) {
            MoneyRange.DAY -> Triple(anchorDay, anchorDay, DateUtils.formatShortDate(anchorDay))
            MoneyRange.WEEK -> {
                val s = DateUtils.startOfWeek(anchorDay)
                val e = DateUtils.endOfWeek(anchorDay)
                Triple(s, e, "${DateUtils.formatRelativeDay(s, today)} – ${DateUtils.formatRelativeDay(e, today)}")
            }
            MoneyRange.MONTH -> {
                Triple(DateUtils.startOfMonth(anchorDay), DateUtils.endOfMonth(anchorDay), DateUtils.formatMonthYear(anchorDay))
            }
            MoneyRange.YEAR -> {
                val y = DateUtils.epochDayToYmd(anchorDay).first
                Triple(DateUtils.startOfYear(anchorDay), DateUtils.endOfYear(anchorDay), "$y")
            }
            MoneyRange.CUSTOM -> {
                val s = minOf(customStart, customEnd)
                val e = maxOf(customStart, customEnd)
                Triple(s, e, "${DateUtils.formatShortDate(s)} – ${DateUtils.formatShortDate(e)}")
            }
        }
    }

    fun shiftPeriod(delta: Int) {
        filterDay = null
        anchorDay = when (range) {
            MoneyRange.DAY -> anchorDay + delta
            MoneyRange.WEEK -> anchorDay + delta * 7L
            MoneyRange.MONTH -> DateUtils.addMonths(anchorDay, delta)
            MoneyRange.YEAR -> DateUtils.addYears(anchorDay, delta)
            MoneyRange.CUSTOM -> anchorDay
        }
    }

    val accountsById = remember(state.accounts) { state.accounts.associateBy { it.id } }
    val categoriesById = remember(state.categories) { state.categories.associateBy { it.id } }
    val peopleById = remember(state.people) { state.people.associateBy { it.id } }
    val budgetsByCategory = remember(state.budgets) { state.budgets.associateBy { it.categoryId } }
    val itemsByTxId = remember(state.expenseItems) { state.expenseItems.groupBy { it.transactionId } }

    val periodTx = remember(state.transactions, startDay, endDay) {
        state.transactions.filter { it.dateEpochDay in startDay..endDay }
    }
    val periodLedger = remember(state.ledgerEntries, startDay, endDay) {
        state.ledgerEntries.filter { it.dateEpochDay in startDay..endDay }
    }

    val periodSummary = remember(state.transactions, startDay, endDay) {
        LedgerCalculator.summarizeTransactionsForRange(state.transactions, startDay, endDay)
    }
    val spentTotal = periodSummary.spentPaise
    val receivedTotal = periodSummary.receivedPaise
    val refundedTotal = remember(periodTx) {
        periodTx.filter { it.type == TransactionType.EXPENSE }.sumOf { it.refundedPaise }
    }
    val voucherSavedTotal = remember(periodTx) {
        periodTx.filter { it.type == TransactionType.EXPENSE }.sumOf { it.voucherSavedPaise }
    }
    val effectiveSpentTotal = (spentTotal - refundedTotal - voucherSavedTotal).coerceAtLeast(0L)
    val lentTotal = remember(periodLedger) { periodLedger.filter { it.kind == LedgerKind.LEND }.sumOf { it.amountPaise } }
    val borrowedTotal = remember(periodLedger) { periodLedger.filter { it.kind == LedgerKind.BORROW }.sumOf { it.amountPaise } }
    val netTotal = receivedTotal - spentTotal

    val categorySlices = remember(periodTx, categoriesById, colors.chartPalette) {
        val grouped = periodTx.filter { it.type == TransactionType.EXPENSE }
            .groupBy { it.categoryId }
            .entries.sortedByDescending { it.value.sumOf { tx -> tx.amountPaise } }
        grouped.mapIndexed { idx, (catId, list) ->
            CategorySlice(
                categoryId = catId,
                name = categoriesById[catId]?.name ?: "Other",
                amountPaise = list.sumOf { it.amountPaise },
                color = colors.chartPalette[idx % colors.chartPalette.size]
            )
        }
    }

    val dailyPoints = remember(periodTx) {
        periodTx.filter { it.type == TransactionType.EXPENSE }
            .groupBy { it.dateEpochDay }
            .entries.sortedBy { it.key }
            .map { (day, list) ->
                val (_, _, d) = DateUtils.epochDayToYmd(day)
                DayBarPoint(epochDay = day, label = d.toString(), amountPaise = list.sumOf { it.amountPaise })
            }
    }

    val sixMonthPoints = remember(state.transactions, anchorDay) {
        val monthShort = arrayOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
        (-5..0).map { offset ->
            val mDay = DateUtils.addMonths(anchorDay, offset)
            val mStart = DateUtils.startOfMonth(mDay)
            val mEnd = DateUtils.endOfMonth(mDay)
            val (_, monthNum, _) = DateUtils.epochDayToYmd(mDay)
            var inc = 0L
            var exp = 0L
            state.transactions.forEach { tx ->
                if (tx.dateEpochDay in mStart..mEnd) {
                    when (tx.type) {
                        TransactionType.INCOME -> inc += tx.amountPaise
                        TransactionType.EXPENSE -> exp += tx.amountPaise
                    }
                }
            }
            MonthlyCashflowPoint(
                monthKey = DateUtils.formatMonthKey(mDay),
                label = monthShort[(monthNum - 1).coerceIn(0, 11)],
                incomePaise = inc,
                expensePaise = exp
            )
        }
    }

    val filteredTx = remember(
        periodTx, searchQuery, filterType, filterSource, filterCategoryId, filterAccountId,
        filterDay, filterMinRupees, filterMaxRupees, categoriesById, accountsById
    ) {
        val q = searchQuery.trim().lowercase()
        val minP = MoneyUtils.parseHinglishAmountToPaise(filterMinRupees)
        val maxP = MoneyUtils.parseHinglishAmountToPaise(filterMaxRupees)
        periodTx.filter { tx ->
            if (filterSource != null && tx.source != filterSource) return@filter false
            if (filterType != null && tx.type != filterType) return@filter false
            if (filterCategoryId != null && tx.categoryId != filterCategoryId) return@filter false
            if (filterAccountId != null && tx.accountId != filterAccountId && tx.toAccountId != filterAccountId) return@filter false
            if (filterDay != null && tx.dateEpochDay != filterDay) return@filter false
            if (minP != null && tx.amountPaise < minP) return@filter false
            if (maxP != null && tx.amountPaise > maxP) return@filter false
            if (q.isNotEmpty()) {
                val hay = listOfNotNull(
                    tx.payee, tx.note,
                    categoriesById[tx.categoryId]?.name,
                    accountsById[tx.accountId]?.name
                ).joinToString(" ").lowercase()
                if (q !in hay) return@filter false
            }
            true
        }
    }

    val groupedTx = remember(filteredTx) {
        filteredTx.groupBy { it.dateEpochDay }.entries.sortedByDescending { it.key }
    }

    val dimens = XTheme.dimens
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWide = maxWidth >= 700.dp

        LazyColumn(
            modifier = Modifier
                .widthIn(max = 960.dp)
                .align(Alignment.TopCenter)
                .fillMaxSize(),
            contentPadding = PaddingValues(
                start = dimens.screenHorizontalPad,
                end = dimens.screenHorizontalPad,
                top = dimens.screenTopPad,
                bottom = dimens.screenBottomPad
            ),
            verticalArrangement = Arrangement.spacedBy(dimens.sectionSpacing)
        ) {
            // Top header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Money", style = MaterialTheme.typography.titleLarge, color = colors.foreground)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        XButton(
                            onClick = onOpenExport,
                            variant = XButtonVariant.Outline,
                            size = XButtonSize.Sm,
                            modifier = Modifier.testTag("money_export_button")
                        ) {
                            Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text("Export")
                        }
                        IconButton(
                            onClick = onOpenSettings,
                            modifier = Modifier.size(48.dp).testTag("money_settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Settings,
                                contentDescription = "Open Settings",
                                tint = colors.foreground
                            )
                        }
                    }
                }
            }

            // Range selector + period stepper
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    XSegmentedControl(
                        options = MoneyRange.entries.map { it.label },
                        selectedIndex = rangeIndex,
                        onSelect = { rangeIndex = it; filterDay = null },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        if (range == MoneyRange.CUSTOM) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                XChip("From: ${DateUtils.formatShortDate(customStart)}", onClick = { showCustomStartPicker = true })
                                XChip("To: ${DateUtils.formatShortDate(customEnd)}", onClick = { showCustomEndPicker = true })
                            }
                        } else {
                            IconButton(onClick = { shiftPeriod(-1) }, modifier = Modifier.size(48.dp)) {
                                Icon(Icons.Outlined.ChevronLeft, contentDescription = "Previous period", tint = colors.foreground)
                            }
                            Text(
                                text = rangeLabel,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.foreground
                            )
                            IconButton(onClick = { shiftPeriod(1) }, modifier = Modifier.size(48.dp)) {
                                Icon(Icons.Outlined.ChevronRight, contentDescription = "Next period", tint = colors.foreground)
                            }
                        }
                    }
                }
            }

            // Summary + Brief (2 columns on tablets, stacked on phones)
            if (isWide) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                SummaryStatCard(
                                    label = "Spent",
                                    value = MoneyUtils.formatExpense(spentTotal),
                                    valueColor = colors.foreground,
                                    direction = AmountDirection.SPENT,
                                    amountPaise = spentTotal,
                                    modifier = Modifier.weight(1f)
                                )
                                SummaryStatCard(
                                    label = "Received",
                                    value = MoneyUtils.formatIncome(receivedTotal),
                                    valueColor = if (receivedTotal > 0L) colors.success else colors.foreground,
                                    direction = AmountDirection.RECEIVED,
                                    amountPaise = receivedTotal,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                SummaryStatCard(
                                    label = "Lent",
                                    value = MoneyUtils.formatInr(lentTotal),
                                    valueColor = if (lentTotal > 0L) colors.success else colors.foreground,
                                    modifier = Modifier.weight(1f)
                                )
                                SummaryStatCard(
                                    label = "Borrowed",
                                    value = MoneyUtils.formatInr(borrowedTotal),
                                    valueColor = if (borrowedTotal > 0L) colors.destructive else colors.foreground,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            XCard(contentPadding = 12.dp) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column {
                                        Text("Net (Received − Spent)", style = MaterialTheme.typography.bodySmall, color = colors.mutedForeground)
                                        AnimatedRupeeText(
                                            amountPaise = netTotal,
                                            showPlus = netTotal > 0L,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = when {
                                                netTotal > 0L -> colors.success
                                                netTotal < 0L -> colors.destructive
                                                else -> colors.foreground
                                            }
                                        )
                                    }
                                    if (dailyPoints.size >= 2) {
                                        Box(modifier = Modifier.weight(1f).padding(start = 24.dp)) {
                                            TrendSparkline(
                                                values = dailyPoints.map { it.amountPaise },
                                                lineColor = if (colors.isFlatTheme) colors.destructive else colors.foreground
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            MonthlyBriefCard(
                                brief = state.monthlyBrief,
                                isLoading = state.isGeneratingBrief,
                                errorMessage = state.monthlyBriefError,
                                onRefresh = onRefreshMonthlyBrief
                            )
                        }
                    }
                }
            } else {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SummaryStatCard(
                                label = "Spent",
                                value = MoneyUtils.formatExpense(spentTotal),
                                valueColor = colors.foreground,
                                direction = AmountDirection.SPENT,
                                amountPaise = spentTotal,
                                modifier = Modifier.weight(1f)
                            )
                            SummaryStatCard(
                                label = "Received",
                                value = MoneyUtils.formatIncome(receivedTotal),
                                valueColor = if (receivedTotal > 0L) colors.success else colors.foreground,
                                direction = AmountDirection.RECEIVED,
                                amountPaise = receivedTotal,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SummaryStatCard(
                                label = "Lent",
                                value = MoneyUtils.formatInr(lentTotal),
                                valueColor = if (lentTotal > 0L) colors.success else colors.foreground,
                                modifier = Modifier.weight(1f)
                            )
                            SummaryStatCard(
                                label = "Borrowed",
                                value = MoneyUtils.formatInr(borrowedTotal),
                                valueColor = if (borrowedTotal > 0L) colors.destructive else colors.foreground,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        XCard(contentPadding = 12.dp) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                    Column {
                                        Text("Net (Received − Spent)", style = MaterialTheme.typography.bodySmall, color = colors.mutedForeground)
                                        AnimatedRupeeText(
                                            amountPaise = netTotal,
                                            showPlus = netTotal > 0L,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = when {
                                                netTotal > 0L -> colors.success
                                                netTotal < 0L -> colors.destructive
                                                else -> colors.foreground
                                            }
                                        )
                                    }
                                    if (dailyPoints.size >= 2) {
                                        Box(modifier = Modifier.weight(1f).padding(start = 24.dp)) {
                                            TrendSparkline(
                                                values = dailyPoints.map { it.amountPaise },
                                                lineColor = if (colors.isFlatTheme) colors.destructive else colors.foreground
                                            )
                                        }
                                    }
                            }
                        }
                    }
                }
                item {
                    MonthlyBriefCard(
                        brief = state.monthlyBrief,
                        isLoading = state.isGeneratingBrief,
                        errorMessage = state.monthlyBriefError,
                        onRefresh = onRefreshMonthlyBrief
                    )
                }
            }

            if (refundedTotal > 0L || voucherSavedTotal > 0L) {
                item(key = "money_effective_cost") {
                    XCard(contentPadding = 12.dp) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "True Effective Spend",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = colors.foreground
                                )
                                Text(
                                    text = buildString {
                                        append("After ")
                                        val parts = mutableListOf<String>()
                                        if (refundedTotal > 0L) parts.add("${privacyMaskedMoney(MoneyUtils.formatInr(refundedTotal))} refunds")
                                        if (voucherSavedTotal > 0L) parts.add("${privacyMaskedMoney(MoneyUtils.formatInr(voucherSavedTotal))} perks")
                                        append(parts.joinToString(" & "))
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.mutedForeground
                                )
                            }
                            AnimatedRupeeText(
                                amountPaise = effectiveSpentTotal,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = colors.success
                            )
                        }
                    }
                }
            }

            if (state.subscriptionRadar.isNotEmpty()) {
                item(key = "money_subscription_radar") {
                    val hikes = state.subscriptionRadar.count { it.isPriceHike }
                    val topSub = state.subscriptionRadar.first()
                    XCard(
                        onClick = onOpenSubscriptionRadar,
                        contentPadding = 12.dp,
                        modifier = Modifier.testTag("money_subscription_radar_card")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = if (hikes > 0) Icons.Outlined.TrendingUp else Icons.Outlined.Autorenew,
                                contentDescription = null,
                                tint = if (hikes > 0) colors.warning else colors.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "Subscription Radar · ${state.subscriptionRadar.size} detected",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = colors.foreground
                                )
                                Text(
                                    text = if (hikes > 0) {
                                        "$hikes price hike${if (hikes == 1) "" else "s"} spotted (e.g. ${topSub.displayName} +${topSub.deltaPercent}%)"
                                    } else {
                                        "Top: ${topSub.displayName} · ${privacyMaskedMoney(MoneyUtils.formatInr(topSub.latestAmountPaise))}/mo"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.mutedForeground
                                )
                            }
                            if (hikes > 0) {
                                XBadge(text = "$hikes hike${if (hikes == 1) "" else "s"}", variant = XBadgeVariant.Warning)
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                                contentDescription = "Open Subscription Radar",
                                tint = colors.mutedForeground,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            // Chart card
            item {
                XCard(contentPadding = dimens.cardPaddingLg) {
                    Column(verticalArrangement = Arrangement.spacedBy(dimens.sectionSpacing)) {
                        Text(
                            text = "Breakdown",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.foreground
                        )
                        XSegmentedControl(
                            options = listOf("By category", "By day", "6-mo trend"),
                            selectedIndex = chartMode.coerceIn(0, 2),
                            onSelect = { chartMode = it },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Spacer(Modifier.height(dimens.cardPadding))
                    when (chartMode) {
                        0 -> CategoryDonutChart(
                            slices = categorySlices,
                            selectedCategoryId = filterCategoryId,
                            onSelectCategory = { filterCategoryId = it; subTab = 0 }
                        )
                        1 -> DailyBarsChart(
                            points = dailyPoints,
                            selectedEpochDay = filterDay,
                            onSelectDay = { filterDay = it; subTab = 0 }
                        )
                        else -> SixMonthCashflowChart(points = sixMonthPoints)
                    }
                }
            }

            // Pinned Sub-tabs: Transactions | Categories | Accounts
            stickyHeader(key = "money_sub_tabs") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(if (colors.isGlass) Color(0xD9081428) else colors.background)
                        .padding(vertical = (2f * dimens.scale).dp)
                ) {
                    XSegmentedControl(
                        options = listOf("Transactions", "Categories", "Accounts"),
                        selectedIndex = subTab,
                        onSelect = { subTab = it },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            when (subTab) {
                0 -> moneyTransactionsTab(
                    today = today,
                    searchQuery = searchQuery,
                    onSearchQueryChange = { searchQuery = it },
                    filterType = filterType,
                    onClearFilterType = { filterType = null },
                    filterCategoryId = filterCategoryId,
                    onClearFilterCategory = { filterCategoryId = null },
                    filterAccountId = filterAccountId,
                    onClearFilterAccount = { filterAccountId = null },
                    filterDay = filterDay,
                    onClearFilterDay = { filterDay = null },
                    filterSource = filterSource,
                    onClearFilterSource = { filterSource = null },
                    filterMinRupees = filterMinRupees,
                    filterMaxRupees = filterMaxRupees,
                    onClearAmountFilter = { filterMinRupees = ""; filterMaxRupees = "" },
                    onShowFilterSheet = { showFilterSheet = true },
                    groupedTx = groupedTx,
                    categoriesById = categoriesById,
                    accountsById = accountsById,
                    itemsByTxId = itemsByTxId,
                    onSelectTransaction = { detailTx = it },
                    onDeleteTransaction = { onDeleteTransaction(it.id) },
                    onDuplicateTransaction = onDuplicateTransaction,
                    onOpenAdd = onOpenAdd
                )

                1 -> moneyCategoriesTab(
                    categories = state.categories,
                    periodTx = periodTx,
                    budgetsByCategory = budgetsByCategory,
                    onEditBudget = { budgetCategory = it }
                )

                else -> moneyAccountsTab(
                    activeAccounts = state.activeAccounts,
                    accountBalances = state.accountBalances,
                    today = today,
                    onSelectAccountFilter = { accId ->
                        filterAccountId = accId
                        subTab = 0
                    },
                    onEditAccount = { acc ->
                        editingAccount = acc
                        showAddAccountSheet = true
                    },
                    onAddAccount = {
                        editingAccount = null
                        showAddAccountSheet = true
                    }
                )
            }
        }
    }

    MoneyDialogsAndSheets(
        detailTx = detailTx,
        onDismissDetailTx = { detailTx = null },
        deleteConfirmTx = deleteConfirmTx,
        onRequestDeleteTx = { deleteConfirmTx = it },
        onDismissDeleteTx = { deleteConfirmTx = null },
        budgetCategory = budgetCategory,
        onDismissBudget = { budgetCategory = null },
        showAddAccountSheet = showAddAccountSheet,
        editingAccount = editingAccount,
        onDismissAccountSheet = {
            showAddAccountSheet = false
            editingAccount = null
        },
        showFilterSheet = showFilterSheet,
        onDismissFilterSheet = { showFilterSheet = false },
        filterType = filterType,
        onFilterTypeChange = { filterType = it },
        filterSource = filterSource,
        onFilterSourceChange = { filterSource = it },
        filterAccountId = filterAccountId,
        onFilterAccountIdChange = { filterAccountId = it },
        filterMinRupees = filterMinRupees,
        onFilterMinRupeesChange = { filterMinRupees = it },
        filterMaxRupees = filterMaxRupees,
        onFilterMaxRupeesChange = { filterMaxRupees = it },
        onResetAllFilters = {
            filterType = null
            filterSource = null
            filterCategoryId = null
            filterAccountId = null
            filterDay = null
            filterMinRupees = ""
            filterMaxRupees = ""
            showFilterSheet = false
        },
        showCustomStartPicker = showCustomStartPicker,
        customStart = customStart,
        onCustomStartSelect = { customStart = it },
        onDismissCustomStart = { showCustomStartPicker = false },
        showCustomEndPicker = showCustomEndPicker,
        customEnd = customEnd,
        onCustomEndSelect = { customEnd = it },
        onDismissCustomEnd = { showCustomEndPicker = false },
        activeAccounts = state.activeAccounts,
        itemsByTxId = itemsByTxId,
        categoriesById = categoriesById,
        accountsById = accountsById,
        peopleById = peopleById,
        budgetsByCategory = budgetsByCategory,
        onOpenAdd = onOpenAdd,
        onDeleteTransaction = onDeleteTransaction,
        onDuplicateTransaction = onDuplicateTransaction,
        onSetBudget = onSetBudget,
        onSaveAccount = onSaveAccount,
        onViewSourceSms = onViewSourceSms
    )
}
