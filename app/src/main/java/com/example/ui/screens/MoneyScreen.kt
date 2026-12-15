package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ai.RuleParser
import com.example.data.local.AccountEntity
import com.example.data.local.AccountType
import com.example.data.local.CategoryEntity
import com.example.data.local.CategoryKind
import com.example.data.local.ExpenseItemEntity
import com.example.data.local.LedgerKind
import com.example.data.local.TransactionEntity
import com.example.data.local.TransactionType
import com.example.domain.util.CreditCardCycleUtils
import com.example.domain.util.DateUtils
import com.example.domain.util.MoneyUtils
import com.example.ui.AddSheetRequest
import com.example.ui.XTrackUiState
import com.example.ui.components.CategoryDonutChart
import com.example.ui.components.CategoryIcons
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
import com.example.ui.components.XDatePickerSheet
import com.example.ui.components.XDialog
import com.example.ui.components.XEmptyState
import com.example.ui.components.XInput
import com.example.ui.components.XProgress
import com.example.ui.components.XSegmentedControl
import com.example.ui.components.XSeparator
import com.example.ui.components.XSheet
import com.example.ui.theme.TabularNumberStyle
import com.example.ui.theme.XTheme

enum class MoneyRange(val label: String) {
    DAY("Day"), WEEK("Week"), MONTH("Month"), YEAR("Year"), CUSTOM("Custom")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoneyScreen(
    state: XTrackUiState,
    onOpenExport: () -> Unit,
    onOpenAskAi: () -> Unit = {},
    onRefreshMonthlyBrief: () -> Unit = {},
    onOpenAdd: (AddSheetRequest) -> Unit,
    onDeleteTransaction: (Long) -> Unit,
    onDuplicateTransaction: (TransactionEntity, List<ExpenseItemEntity>) -> Unit,
    onSetBudget: (Long, Long) -> Unit,
    onSaveAccount: (AccountEntity) -> Unit,
    onClearExternalAccountFilter: () -> Unit
) {
    val colors = XTheme.colors
    val today = remember(state.prefs.timeZoneMode) { DateUtils.todayEpochDay() }

    var rangeIndex by rememberSaveable { mutableIntStateOf(MoneyRange.MONTH.ordinal) }
    var anchorDay by rememberSaveable { mutableLongStateOf(today) }
    var customStart by rememberSaveable { mutableLongStateOf(DateUtils.startOfMonth(today)) }
    var customEnd by rememberSaveable { mutableLongStateOf(today) }
    var chartMode by rememberSaveable { mutableIntStateOf(0) } // 0=By category, 1=By day
    var subTab by rememberSaveable { mutableIntStateOf(0) } // 0=Transactions, 1=Categories, 2=Accounts

    // Filters
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var filterType by remember { mutableStateOf<String?>(null) }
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

    var lastResetImportGen by rememberSaveable { mutableIntStateOf(state.importGeneration) }
    var lastSnappedImportGen by rememberSaveable { mutableIntStateOf(state.importGeneration) }

    LaunchedEffect(state.importGeneration) {
        if (state.importGeneration > lastResetImportGen) {
            lastResetImportGen = state.importGeneration
            searchQuery = ""
            filterType = null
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
                Triple(s, e, "${DateUtils.formatRelativeDay(s)} – ${DateUtils.formatRelativeDay(e)}")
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

    val spentTotal = remember(periodTx) { periodTx.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amountPaise } }
    val receivedTotal = remember(periodTx) { periodTx.filter { it.type == TransactionType.INCOME }.sumOf { it.amountPaise } }
    val lentTotal = remember(periodLedger) { periodLedger.filter { it.kind == LedgerKind.LEND }.sumOf { it.amountPaise } }
    val borrowedTotal = remember(periodLedger) { periodLedger.filter { it.kind == LedgerKind.BORROW }.sumOf { it.amountPaise } }
    val netTotal = receivedTotal - spentTotal

    // Category slices for donut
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

    // Daily points for bar chart & sparkline
    val dailyPoints = remember(periodTx) {
        periodTx.filter { it.type == TransactionType.EXPENSE }
            .groupBy { it.dateEpochDay }
            .entries.sortedBy { it.key }
            .map { (day, list) ->
                val (_, _, d) = DateUtils.epochDayToYmd(day)
                DayBarPoint(epochDay = day, label = d.toString(), amountPaise = list.sumOf { it.amountPaise })
            }
    }

    // 6-month cashflow trend ending at anchorDay's month (MON-01)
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

    // Filtered transactions
    val filteredTx = remember(
        periodTx, searchQuery, filterType, filterCategoryId, filterAccountId,
        filterDay, filterMinRupees, filterMaxRupees, categoriesById, accountsById
    ) {
        val q = searchQuery.trim().lowercase()
        val minP = MoneyUtils.parseHinglishAmountToPaise(filterMinRupees)
        val maxP = MoneyUtils.parseHinglishAmountToPaise(filterMaxRupees)
        periodTx.filter { tx ->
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

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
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
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    XButton(
                        onClick = onOpenAskAi,
                        variant = XButtonVariant.Outline,
                        size = XButtonSize.Sm,
                        modifier = Modifier.testTag("money_ask_ai_button")
                    ) {
                        Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text("Ask AI")
                    }
                    XButton(
                        onClick = onOpenExport,
                        variant = XButtonVariant.Outline,
                        size = XButtonSize.Sm,
                        modifier = Modifier.testTag("money_export_button")
                    ) {
                        Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text("Export")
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
                    onSelect = { rangeIndex = it; filterDay = null }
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
                        IconButton(onClick = { shiftPeriod(-1) }) {
                            Icon(Icons.Outlined.ChevronLeft, contentDescription = "Previous period", tint = colors.foreground)
                        }
                        Text(
                            text = rangeLabel,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.foreground
                        )
                        IconButton(onClick = { shiftPeriod(1) }) {
                            Icon(Icons.Outlined.ChevronRight, contentDescription = "Next period", tint = colors.foreground)
                        }
                    }
                }
            }
        }

        // 2x2 Summary cards + Net & Sparkline
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SummaryStatCard(
                        label = "Spent",
                        value = if (spentTotal > 0L) MoneyUtils.formatExpense(spentTotal) else "₹0",
                        valueColor = colors.foreground, // NEVER red for Spent
                        modifier = Modifier.weight(1f)
                    )
                    SummaryStatCard(
                        label = "Received",
                        value = if (receivedTotal > 0L) MoneyUtils.formatIncome(receivedTotal) else "₹0",
                        valueColor = if (receivedTotal > 0L) colors.success else colors.foreground,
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
                            Text(
                                text = MoneyUtils.formatInr(netTotal, showPlus = netTotal > 0L),
                                style = MaterialTheme.typography.titleMedium.merge(TabularNumberStyle),
                                color = if (netTotal > 0L) colors.success else colors.foreground
                            )
                        }
                        if (dailyPoints.size >= 2) {
                            Box(modifier = Modifier.weight(1f).padding(start = 24.dp)) {
                                TrendSparkline(values = dailyPoints.map { it.amountPaise })
                            }
                        }
                    }
                }
            }
        }

        // On-demand Monthly AI Brief card (cached in DataStore; never auto-fetches on open)
        item {
            MonthlyBriefCard(
                brief = state.monthlyBrief,
                isLoading = state.isGeneratingBrief,
                errorMessage = state.monthlyBriefError,
                onRefresh = onRefreshMonthlyBrief
            )
        }

        // Chart card
        item {
            XCard(contentPadding = 14.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                Spacer(Modifier.height(12.dp))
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

        // Sub-tabs: Transactions | Categories | Accounts
        item {
            XSegmentedControl(
                options = listOf("Transactions", "Categories", "Accounts"),
                selectedIndex = subTab,
                onSelect = { subTab = it }
            )
        }

        when (subTab) {
            0 -> { // Transactions
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            XInput(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = "Search notes, payees, categories…",
                                leadingContent = {
                                    Icon(Icons.Outlined.Search, contentDescription = null, tint = colors.mutedForeground, modifier = Modifier.size(18.dp))
                                },
                                modifier = Modifier.weight(1f)
                            )
                            XButton(
                                onClick = { showFilterSheet = true },
                                variant = XButtonVariant.Outline,
                                size = XButtonSize.Icon
                            ) {
                                Icon(Icons.Outlined.FilterList, contentDescription = "Filter transactions", modifier = Modifier.size(20.dp))
                            }
                        }

                        // Dismissible active filter badges
                        val hasFilters = filterType != null || filterCategoryId != null || filterAccountId != null ||
                            filterDay != null || filterMinRupees.isNotBlank() || filterMaxRupees.isNotBlank()
                        if (hasFilters) {
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                filterType?.let { t ->
                                    DismissibleFilterBadge("Type: ${t.lowercase()}") { filterType = null }
                                }
                                filterCategoryId?.let { cid ->
                                    DismissibleFilterBadge("Category: ${categoriesById[cid]?.name ?: "Other"}") { filterCategoryId = null }
                                }
                                filterAccountId?.let { aid ->
                                    DismissibleFilterBadge("Account: ${accountsById[aid]?.name ?: ""}") { filterAccountId = null }
                                }
                                filterDay?.let { d ->
                                    DismissibleFilterBadge("Date: ${DateUtils.formatRelativeDay(d)}") { filterDay = null }
                                }
                                if (filterMinRupees.isNotBlank() || filterMaxRupees.isNotBlank()) {
                                    DismissibleFilterBadge("₹${filterMinRupees.ifBlank { "0" }}–${filterMaxRupees.ifBlank { "∞" }}") {
                                        filterMinRupees = ""; filterMaxRupees = ""
                                    }
                                }
                            }
                        }
                    }
                }

                if (groupedTx.isEmpty()) {
                    item {
                        XEmptyState(
                            icon = Icons.Outlined.ReceiptLong,
                            title = "No transactions found",
                            description = "Log an expense, income, or transfer manually or via Home.",
                            actionLabel = "Add entry",
                            onAction = { onOpenAdd(AddSheetRequest(RuleParser.ManualTab.EXPENSE)) }
                        )
                    }
                } else {
                    groupedTx.forEach { (day, dayList) ->
                        val dayNetExpense = dayList.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amountPaise }
                        val dayNetIncome = dayList.filter { it.type == TransactionType.INCOME }.sumOf { it.amountPaise }
                        item(key = "hdr_$day") {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = DateUtils.formatRelativeDay(day),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = colors.mutedForeground
                                )
                                val daySummary = when {
                                    dayNetExpense > 0L -> MoneyUtils.formatExpense(dayNetExpense)
                                    dayNetIncome > 0L -> MoneyUtils.formatIncome(dayNetIncome)
                                    else -> ""
                                }
                                if (daySummary.isNotBlank()) {
                                    Text(
                                        text = daySummary,
                                        style = MaterialTheme.typography.labelMedium.merge(TabularNumberStyle),
                                        color = if (dayNetExpense == 0L && dayNetIncome > 0L) colors.success else colors.mutedForeground
                                    )
                                }
                            }
                        }
                        item(key = "grp_$day") {
                            XCard(contentPadding = 0.dp) {
                                dayList.forEachIndexed { idx, tx ->
                                    if (idx > 0) XSeparator()
                                    val cat = categoriesById[tx.categoryId]
                                    val acc = accountsById[tx.accountId]
                                    val toAcc = accountsById[tx.toAccountId]
                                    val title = when (tx.type) {
                                        TransactionType.TRANSFER -> "${acc?.name ?: "Account"} → ${toAcc?.name ?: "Account"}"
                                        else -> tx.payee ?: tx.note ?: cat?.name ?: "Transaction"
                                    }
                                    val caption = when (tx.type) {
                                        TransactionType.TRANSFER -> tx.note?.ifBlank { "Transfer" } ?: "Transfer"
                                        else -> listOfNotNull(cat?.name, acc?.name).joinToString(" · ")
                                    }
                                    val amountDisplay = when (tx.type) {
                                        TransactionType.EXPENSE -> MoneyUtils.formatExpense(tx.amountPaise)
                                        TransactionType.INCOME -> MoneyUtils.formatIncome(tx.amountPaise)
                                        else -> MoneyUtils.formatInr(tx.amountPaise)
                                    }
                                    val amountColor = when (tx.type) {
                                        TransactionType.INCOME -> colors.success
                                        else -> colors.foreground // Expense uses normal foreground, NEVER red!
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { detailTx = tx }
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(38.dp)
                                                .clip(CircleShape)
                                                .background(colors.muted),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = if (tx.type == TransactionType.TRANSFER) Icons.Outlined.SwapHoriz
                                                else CategoryIcons.iconFor(cat?.icon),
                                                contentDescription = null,
                                                tint = colors.foreground,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Text(
                                                    text = title,
                                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                                    color = colors.foreground,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                if (tx.dateEpochDay > today) {
                                                    XBadge("Future", variant = XBadgeVariant.Outline)
                                                }
                                            }
                                            Text(
                                                text = caption,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = colors.mutedForeground,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Text(
                                            text = amountDisplay,
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold).merge(TabularNumberStyle),
                                            color = amountColor
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            1 -> { // Categories + Budgets
                val expenseCats = state.categories.filter { it.kind == CategoryKind.EXPENSE }
                items(expenseCats, key = { it.id }) { cat ->
                    val catSpent = periodTx.filter { it.type == TransactionType.EXPENSE && it.categoryId == cat.id }
                        .sumOf { it.amountPaise }
                    val budget = budgetsByCategory[cat.id]
                    val limit = budget?.monthlyLimitPaise ?: 0L
                    val ratio = if (limit > 0L) catSpent.toFloat() / limit.toFloat() else 0f
                    val barColor = when {
                        ratio >= 1f -> colors.destructive
                        ratio >= 0.8f -> colors.warning
                        else -> colors.success
                    }
                    XCard(contentPadding = 14.dp) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier.size(36.dp).clip(CircleShape).background(colors.muted),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(CategoryIcons.iconFor(cat.icon), contentDescription = null, tint = colors.foreground, modifier = Modifier.size(18.dp))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(cat.name, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = colors.foreground)
                                Text(
                                    text = if (limit > 0L) "${MoneyUtils.formatInr(catSpent)} of ${MoneyUtils.formatInr(limit)}"
                                    else "${MoneyUtils.formatInr(catSpent)} spent · No budget",
                                    style = MaterialTheme.typography.bodySmall.merge(TabularNumberStyle),
                                    color = if (ratio >= 1f) colors.destructive else if (ratio >= 0.8f) colors.warning else colors.mutedForeground
                                )
                            }
                            XButton(
                                onClick = { budgetCategory = cat },
                                variant = XButtonVariant.Outline,
                                size = XButtonSize.Sm
                            ) { Text(if (limit > 0L) "Edit" else "Set budget") }
                        }
                        if (limit > 0L) {
                            Spacer(Modifier.height(10.dp))
                            XProgress(progress = ratio.coerceAtMost(1f), color = barColor)
                        }
                    }
                }
            }

            2 -> { // Accounts (with MON-02 credit card billing cycle & utilization)
                items(state.activeAccounts, key = { it.id }) { acc ->
                    val bal = state.accountBalances[acc.id] ?: acc.openingBalancePaise
                    val isCard = acc.type == AccountType.CREDIT_CARD
                    val ccInfo = remember(acc, bal, today) {
                        CreditCardCycleUtils.compute(acc, bal, today)
                    }
                    val displayBal = if (isCard) {
                        val outstanding = ccInfo?.outstandingPaise ?: (-bal).coerceAtLeast(0L)
                        "Outstanding ${MoneyUtils.formatInr(outstanding)}"
                    } else {
                        MoneyUtils.formatInr(bal)
                    }
                    XCard(
                        onClick = {
                            filterAccountId = acc.id
                            subTab = 0
                        },
                        contentPadding = 14.dp
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier.size(38.dp).clip(CircleShape).background(colors.muted),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(CategoryIcons.iconFor(acc.type.lowercase()), contentDescription = null, tint = colors.foreground, modifier = Modifier.size(18.dp))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = acc.name,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = colors.foreground,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (isCard) "Credit card" else acc.type.replace("_", " "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.mutedForeground
                                )
                            }
                            Text(
                                text = displayBal,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold).merge(TabularNumberStyle),
                                color = if (isCard && bal < 0L) colors.destructive else colors.foreground
                            )
                            IconButton(
                                onClick = {
                                    editingAccount = acc
                                    showAddAccountSheet = true
                                },
                                modifier = Modifier.testTag("account_edit_${acc.id}")
                            ) {
                                Icon(
                                    Icons.Outlined.Edit,
                                    contentDescription = "Edit ${acc.name}",
                                    tint = colors.mutedForeground,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        if (ccInfo != null) {
                            val hasLimit = ccInfo.creditLimitPaise != null && ccInfo.utilizationRatio != null
                            val hasCycle = ccInfo.statementDay != null || ccInfo.dueDay != null
                            if (hasLimit) {
                                val ratio = ccInfo.utilizationRatio!!
                                val pct = (ratio * 100f).toInt()
                                val utilColor = when {
                                    ratio >= 0.70f -> colors.destructive
                                    ratio >= 0.30f -> colors.warning
                                    else -> colors.success
                                }
                                Spacer(Modifier.height(10.dp))
                                XProgress(progress = ratio.coerceAtMost(1f), color = utilColor)
                                Spacer(Modifier.height(4.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "${MoneyUtils.formatInr(ccInfo.outstandingPaise)} of ${MoneyUtils.formatInr(ccInfo.creditLimitPaise!!)}",
                                        style = MaterialTheme.typography.labelSmall.merge(TabularNumberStyle),
                                        color = colors.mutedForeground
                                    )
                                    Text(
                                        text = "$pct% used",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold).merge(TabularNumberStyle),
                                        color = utilColor
                                    )
                                }
                            }
                            if (hasCycle) {
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    ccInfo.statementDay?.let { sDay ->
                                        XBadge(
                                            text = "Stmt ${DateUtils.formatOrdinalDay(sDay)}",
                                            variant = XBadgeVariant.Secondary
                                        )
                                    }
                                    val daysLeft = ccInfo.daysUntilDue
                                    val nextDue = ccInfo.nextDueEpochDay
                                    if (daysLeft != null && nextDue != null) {
                                        val dueVariant = when {
                                            daysLeft <= 2 -> XBadgeVariant.Destructive
                                            daysLeft <= 5 -> XBadgeVariant.Warning
                                            else -> XBadgeVariant.Outline
                                        }
                                        val datePart = DateUtils.formatRelativeDay(nextDue)
                                        val countdown = CreditCardCycleUtils.dueCountdownLabel(daysLeft)
                                        val dueText = if (daysLeft <= 1) countdown else "$countdown · $datePart"
                                        XBadge(text = dueText, variant = dueVariant)
                                    }
                                }
                            } else if (!hasLimit) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = "Tap edit to add credit limit & bill due date",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.mutedForeground
                                )
                            }
                        }
                    }
                }
                item {
                    XButton(
                        onClick = {
                            editingAccount = null
                            showAddAccountSheet = true
                        },
                        variant = XButtonVariant.Outline,
                        modifier = Modifier.fillMaxWidth().testTag("money_add_account_button")
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("Add account")
                    }
                }
            }
        }
    }

    // Transaction detail sheet
    detailTx?.let { tx ->
        val items = itemsByTxId[tx.id].orEmpty()
        val cat = categoriesById[tx.categoryId]
        val acc = accountsById[tx.accountId]
        val toAcc = accountsById[tx.toAccountId]
        val person = peopleById[tx.personId]
        XSheet(onDismiss = { detailTx = null }, title = "Transaction details") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = when (tx.type) {
                        TransactionType.EXPENSE -> MoneyUtils.formatExpense(tx.amountPaise)
                        TransactionType.INCOME -> MoneyUtils.formatIncome(tx.amountPaise)
                        else -> MoneyUtils.formatInr(tx.amountPaise)
                    },
                    style = MaterialTheme.typography.headlineLarge.merge(TabularNumberStyle),
                    color = if (tx.type == TransactionType.INCOME) colors.success else colors.foreground
                )
                DetailRow("Type", tx.type.lowercase().replaceFirstChar { it.uppercase() })
                DetailRow("Date", DateUtils.formatShortDate(tx.dateEpochDay))
                DetailRow("Account", acc?.name ?: "-")
                if (toAcc != null) DetailRow("To account", toAcc.name)
                if (cat != null) DetailRow("Category", cat.name)
                if (!tx.payee.isNullOrBlank()) DetailRow("Payee", tx.payee)
                if (person != null) DetailRow("Person", person.name)
                if (!tx.note.isNullOrBlank()) DetailRow("Note", tx.note)
                if (items.isNotEmpty()) {
                    XSeparator()
                    Text("Line items", style = MaterialTheme.typography.labelMedium, color = colors.mutedForeground)
                    items.forEach { li ->
                        DetailRow(li.name, MoneyUtils.formatInr(li.amountPaise))
                    }
                }
                Spacer(Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        XButton(
                            onClick = {
                                detailTx = null
                                onOpenAdd(AddSheetRequest(editTransaction = tx, editTransactionItems = items))
                            },
                            variant = XButtonVariant.Outline,
                            size = XButtonSize.Sm,
                            modifier = Modifier.weight(1f).testTag("tx_detail_edit_button")
                        ) {
                            Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text("Edit", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        }
                        XButton(
                            onClick = {
                                detailTx = null
                                onDuplicateTransaction(tx, items)
                            },
                            variant = XButtonVariant.Outline,
                            size = XButtonSize.Sm,
                            modifier = Modifier.weight(1f).testTag("tx_detail_duplicate_button")
                        ) {
                            Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text("Duplicate", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    XButton(
                        onClick = {
                            detailTx = null
                            deleteConfirmTx = tx
                        },
                        variant = XButtonVariant.Destructive,
                        size = XButtonSize.Sm,
                        modifier = Modifier.fillMaxWidth().testTag("tx_detail_delete_button")
                    ) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text("Delete transaction", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }

    deleteConfirmTx?.let { tx ->
        XDialog(
            title = "Delete transaction?",
            description = "This removes ${MoneyUtils.formatInr(tx.amountPaise)} from your records. You can undo right after.",
            confirmLabel = "Delete",
            destructive = true,
            onConfirm = {
                onDeleteTransaction(tx.id)
                deleteConfirmTx = null
            },
            onDismiss = { deleteConfirmTx = null }
        )
    }

    // Set budget sheet
    budgetCategory?.let { cat ->
        var limitText by remember(cat.id) {
            val cur = budgetsByCategory[cat.id]?.monthlyLimitPaise
            mutableStateOf(cur?.let { MoneyUtils.formatRupeesPlain(it) }.orEmpty())
        }
        XSheet(onDismiss = { budgetCategory = null }, title = "Monthly budget · ${cat.name}") {
            XInput(
                value = limitText,
                onValueChange = { limitText = it },
                label = "Monthly limit (INR)",
                placeholder = "e.g. 10,000 or leave empty to clear"
            )
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                if (budgetsByCategory[cat.id] != null) {
                    XButton(
                        onClick = { onSetBudget(cat.id, 0L); budgetCategory = null },
                        variant = XButtonVariant.Outline,
                        modifier = Modifier.weight(1f)
                    ) { Text("Clear") }
                }
                XButton(
                    onClick = {
                        val paise = MoneyUtils.parseHinglishAmountToPaise(limitText) ?: 0L
                        onSetBudget(cat.id, paise)
                        budgetCategory = null
                    },
                    modifier = Modifier.weight(1.4f)
                ) { Text("Save budget") }
            }
        }
    }

    // Add / Edit account sheet (with MON-02 credit card cycle & limit fields)
    if (showAddAccountSheet) {
        val initial = editingAccount
        var accName by remember(initial?.id) { mutableStateOf(initial?.name.orEmpty()) }
        var accTypeIdx by remember(initial?.id) {
            mutableIntStateOf(
                initial?.let { AccountType.all.indexOf(it.type).coerceAtLeast(0) } ?: 0
            )
        }
        var openingText by remember(initial?.id) {
            val rawPaise = initial?.let {
                if (it.type == AccountType.CREDIT_CARD) (-it.openingBalancePaise).coerceAtLeast(0L)
                else it.openingBalancePaise
            }
            mutableStateOf(
                if (rawPaise != null && rawPaise != 0L) MoneyUtils.formatRupeesPlain(rawPaise) else ""
            )
        }
        var limitText by remember(initial?.id) {
            mutableStateOf(initial?.creditLimitPaise?.let { MoneyUtils.formatRupeesPlain(it) }.orEmpty())
        }
        var stmtDayText by remember(initial?.id) {
            mutableStateOf(initial?.statementDay?.toString().orEmpty())
        }
        var dueDayText by remember(initial?.id) {
            mutableStateOf(initial?.dueDay?.toString().orEmpty())
        }
        var err by remember(initial?.id) { mutableStateOf<String?>(null) }

        val isCreditCard = AccountType.all[accTypeIdx] == AccountType.CREDIT_CARD
        XSheet(
            onDismiss = {
                showAddAccountSheet = false
                editingAccount = null
            },
            title = if (initial != null) "Edit account" else "Add account"
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                XInput(
                    value = accName,
                    onValueChange = { accName = it; err = null },
                    label = "Name",
                    placeholder = "e.g. HDFC Bank, ICICI Card",
                    errorText = err
                )
                XSegmentedControl(
                    options = listOf("Bank", "Cash", "UPI", "Credit card"),
                    selectedIndex = accTypeIdx,
                    onSelect = { accTypeIdx = it }
                )
                XInput(
                    value = openingText,
                    onValueChange = { openingText = it },
                    label = if (isCreditCard) "Opening outstanding (INR)" else "Opening balance (INR)",
                    placeholder = "0"
                )
                if (isCreditCard) {
                    XInput(
                        value = limitText,
                        onValueChange = { limitText = it },
                        label = "Credit limit (INR, optional)",
                        placeholder = "e.g. 1,50,000"
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        XInput(
                            value = stmtDayText,
                            onValueChange = { stmtDayText = it.filter { ch -> ch.isDigit() }.take(2) },
                            label = "Statement day",
                            placeholder = "1–31",
                            modifier = Modifier.weight(1f)
                        )
                        XInput(
                            value = dueDayText,
                            onValueChange = { dueDayText = it.filter { ch -> ch.isDigit() }.take(2) },
                            label = "Bill due day",
                            placeholder = "1–31",
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Text(
                        text = "Bill due reminders fire at 9:00 AM three days before and on due day.",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.mutedForeground
                    )
                }
                XButton(
                    onClick = {
                        if (accName.isBlank()) { err = "Enter an account name"; return@XButton }
                        val openP = MoneyUtils.parseHinglishAmountToPaise(openingText) ?: 0L
                        val type = AccountType.all[accTypeIdx]
                        val parsedLimit = if (type == AccountType.CREDIT_CARD) {
                            MoneyUtils.parseHinglishAmountToPaise(limitText)?.takeIf { it > 0L }
                        } else null
                        val parsedStmt = if (type == AccountType.CREDIT_CARD) {
                            stmtDayText.toIntOrNull()?.takeIf { it in 1..31 }
                        } else null
                        val parsedDue = if (type == AccountType.CREDIT_CARD) {
                            dueDayText.toIntOrNull()?.takeIf { it in 1..31 }
                        } else null

                        onSaveAccount(
                            AccountEntity(
                                id = initial?.id ?: 0L,
                                name = accName.trim(),
                                type = type,
                                openingBalancePaise = if (type == AccountType.CREDIT_CARD) -openP else openP,
                                archived = initial?.archived ?: false,
                                creditLimitPaise = parsedLimit,
                                statementDay = parsedStmt,
                                dueDay = parsedDue
                            )
                        )
                        showAddAccountSheet = false
                        editingAccount = null
                    },
                    modifier = Modifier.fillMaxWidth().testTag("account_sheet_save_button")
                ) { Text(if (initial != null) "Save changes" else "Add account") }
            }
        }
    }

    // Filter sheet
    if (showFilterSheet) {
        XSheet(onDismiss = { showFilterSheet = false }, title = "Filter transactions") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Type", style = MaterialTheme.typography.labelMedium, color = colors.foreground)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    XChip("All", selected = filterType == null, onClick = { filterType = null })
                    XChip("Expense", selected = filterType == TransactionType.EXPENSE, onClick = { filterType = TransactionType.EXPENSE })
                    XChip("Income", selected = filterType == TransactionType.INCOME, onClick = { filterType = TransactionType.INCOME })
                    XChip("Transfer", selected = filterType == TransactionType.TRANSFER, onClick = { filterType = TransactionType.TRANSFER })
                }
                Text("Account", style = MaterialTheme.typography.labelMedium, color = colors.foreground)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    XChip("All", selected = filterAccountId == null, onClick = { filterAccountId = null })
                    state.activeAccounts.forEach { acc ->
                        XChip(acc.name, selected = filterAccountId == acc.id, onClick = { filterAccountId = acc.id })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    XInput(value = filterMinRupees, onValueChange = { filterMinRupees = it }, label = "Min ₹", placeholder = "0", modifier = Modifier.weight(1f))
                    XInput(value = filterMaxRupees, onValueChange = { filterMaxRupees = it }, label = "Max ₹", placeholder = "Any", modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    XButton(
                        onClick = {
                            filterType = null; filterCategoryId = null; filterAccountId = null
                            filterDay = null; filterMinRupees = ""; filterMaxRupees = ""
                            showFilterSheet = false
                        },
                        variant = XButtonVariant.Outline,
                        modifier = Modifier.weight(1f)
                    ) { Text("Reset") }
                    XButton(onClick = { showFilterSheet = false }, modifier = Modifier.weight(1.4f)) { Text("Apply") }
                }
            }
        }
    }

    if (showCustomStartPicker) {
        XDatePickerSheet(title = "Start date", initialEpochDay = customStart, onSelect = { customStart = it }, onDismiss = { showCustomStartPicker = false })
    }
    if (showCustomEndPicker) {
        XDatePickerSheet(title = "End date", initialEpochDay = customEnd, onSelect = { customEnd = it }, onDismiss = { showCustomEndPicker = false })
    }
}

@Composable
private fun SummaryStatCard(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    XCard(modifier = modifier, contentPadding = 12.dp) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = XTheme.colors.mutedForeground)
        Spacer(Modifier.height(4.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.merge(TabularNumberStyle),
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun DismissibleFilterBadge(text: String, onDismiss: () -> Unit) {
    val colors = XTheme.colors
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(colors.muted)
            .border(1.dp, colors.border, CircleShape)
            .clickable(onClick = onDismiss)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(text, style = MaterialTheme.typography.labelSmall, color = colors.foreground)
        Icon(Icons.Outlined.Close, contentDescription = "Remove filter", tint = colors.mutedForeground, modifier = Modifier.size(13.dp))
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = XTheme.colors.mutedForeground)
        Text(value, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = XTheme.colors.foreground)
    }
}
