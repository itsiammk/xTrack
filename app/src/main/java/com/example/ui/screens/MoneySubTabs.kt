package com.example.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ai.RuleParser
import com.example.data.local.AccountEntity
import com.example.data.local.AccountType
import com.example.data.local.BudgetEntity
import com.example.data.local.CategoryEntity
import com.example.data.local.CategoryKind
import com.example.data.local.ExpenseItemEntity
import com.example.data.local.TransactionEntity
import com.example.data.local.TransactionSource
import com.example.data.local.TransactionType
import com.example.domain.util.CreditCardCycleUtils
import com.example.domain.util.DateUtils
import com.example.domain.util.LedgerCalculator
import com.example.domain.util.MoneyUtils
import com.example.ui.AddSheetRequest
import com.example.ui.components.AmountDirection
import com.example.ui.components.AmountDirectionText
import com.example.ui.components.CategoryIcons
import com.example.ui.components.XBadge
import com.example.ui.components.XBadgeVariant
import com.example.ui.components.XButton
import com.example.ui.components.XButtonSize
import com.example.ui.components.XButtonVariant
import com.example.ui.components.XCard
import com.example.ui.components.XEmptyState
import com.example.ui.components.XInput
import com.example.ui.components.XProgress
import com.example.ui.components.XSeparator
import com.example.ui.components.privacyMaskedMoney
import com.example.ui.components.rememberXHaptics
import com.example.ui.components.xSurfaceBackgroundAndSheen
import com.example.ui.theme.TabularNumberStyle
import com.example.ui.theme.XTheme

internal fun LazyListScope.moneyTransactionsTab(
    today: Long,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    filterType: String?,
    onClearFilterType: () -> Unit,
    filterCategoryId: Long?,
    onClearFilterCategory: () -> Unit,
    filterAccountId: Long?,
    onClearFilterAccount: () -> Unit,
    filterDay: Long?,
    onClearFilterDay: () -> Unit,
    filterSource: String? = null,
    onClearFilterSource: () -> Unit = {},
    filterMinRupees: String,
    filterMaxRupees: String,
    onClearAmountFilter: () -> Unit,
    onShowFilterSheet: () -> Unit,
    groupedTx: List<Map.Entry<Long, List<TransactionEntity>>>,
    categoriesById: Map<Long, CategoryEntity>,
    accountsById: Map<Long, AccountEntity>,
    itemsByTxId: Map<Long, List<ExpenseItemEntity>> = emptyMap(),
    onSelectTransaction: (TransactionEntity) -> Unit,
    onDeleteTransaction: (TransactionEntity) -> Unit = {},
    onDuplicateTransaction: (TransactionEntity, List<ExpenseItemEntity>) -> Unit = { _, _ -> },
    onOpenAdd: (AddSheetRequest) -> Unit
) {
    item {
        val colors = XTheme.colors
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                XInput(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = "Search notes, payees, categories…",
                    leadingContent = {
                        Icon(
                            Icons.Outlined.Search,
                            contentDescription = null,
                            tint = colors.mutedForeground,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    modifier = Modifier.weight(1f)
                )
                XButton(
                    onClick = onShowFilterSheet,
                    variant = XButtonVariant.Outline,
                    size = XButtonSize.Icon
                ) {
                    Icon(
                        Icons.Outlined.FilterList,
                        contentDescription = "Filter transactions",
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            val hasFilters = filterType != null || filterCategoryId != null || filterAccountId != null ||
                filterDay != null || filterSource != null || filterMinRupees.isNotBlank() || filterMaxRupees.isNotBlank()
            if (hasFilters) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    filterSource?.let { s ->
                        DismissibleFilterBadge(
                            if (s == TransactionSource.SMS) "Source: Auto (SMS)" else "Source: Manual",
                            onClearFilterSource
                        )
                    }
                    filterType?.let { t ->
                        DismissibleFilterBadge("Type: ${t.lowercase()}", onClearFilterType)
                    }
                    filterCategoryId?.let { cid ->
                        DismissibleFilterBadge("Category: ${categoriesById[cid]?.name ?: "Other"}", onClearFilterCategory)
                    }
                    filterAccountId?.let { aid ->
                        DismissibleFilterBadge("Account: ${accountsById[aid]?.name ?: ""}", onClearFilterAccount)
                    }
                    filterDay?.let { d ->
                        DismissibleFilterBadge("Date: ${DateUtils.formatRelativeDay(d, today)}", onClearFilterDay)
                    }
                    if (filterMinRupees.isNotBlank() || filterMaxRupees.isNotBlank()) {
                        DismissibleFilterBadge(
                            "₹${filterMinRupees.ifBlank { "0" }}–${filterMaxRupees.ifBlank { "∞" }}",
                            onClearAmountFilter
                        )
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
            val daySummaryTotals = LedgerCalculator.summarizeTransactionsForDay(dayList, day)
            val dayNetExpense = daySummaryTotals.spentPaise
            val dayNetIncome = daySummaryTotals.receivedPaise
            item(key = "hdr_$day", contentType = "tx_day_header") {
                val colors = XTheme.colors
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = DateUtils.formatRelativeDay(day, today),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.mutedForeground
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (dayNetIncome > 0L) {
                            AmountDirectionText(
                                amountPaise = dayNetIncome,
                                direction = AmountDirection.RECEIVED,
                                style = MaterialTheme.typography.labelMedium,
                                iconSize = 13.dp,
                                showZeroNeutral = false
                            )
                        }
                        if (dayNetExpense > 0L) {
                            AmountDirectionText(
                                amountPaise = dayNetExpense,
                                direction = AmountDirection.SPENT,
                                style = MaterialTheme.typography.labelMedium,
                                iconSize = 13.dp,
                                showZeroNeutral = false
                            )
                        }
                    }
                }
            }
            itemsIndexed(
                items = dayList,
                key = { _, tx -> tx.id },
                contentType = { _, _ -> "tx_row" }
            ) { idx, tx ->
                val colors = XTheme.colors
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
                val isFirst = idx == 0
                val isLast = idx == dayList.lastIndex
                val rowShape = when {
                    isFirst && isLast -> RoundedCornerShape(12.dp)
                    isFirst -> RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)
                    isLast -> RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp)
                    else -> RoundedCornerShape(0.dp)
                }
                val xHaptics = rememberXHaptics()
                val dismissState = rememberSwipeToDismissBoxState(
                    confirmValueChange = { target ->
                        when (target) {
                            SwipeToDismissBoxValue.EndToStart -> {
                                xHaptics.destructive()
                                onDeleteTransaction(tx)
                                true
                            }
                            SwipeToDismissBoxValue.StartToEnd -> {
                                xHaptics.confirm()
                                onDuplicateTransaction(tx, itemsByTxId[tx.id].orEmpty())
                                false
                            }
                            else -> false
                        }
                    },
                    positionalThreshold = { totalDistance -> totalDistance * 0.45f }
                )
                val crossedThreshold = dismissState.targetValue != SwipeToDismissBoxValue.Settled
                LaunchedEffect(crossedThreshold) {
                    if (crossedThreshold) xHaptics.tick()
                }
                val iconScale by animateFloatAsState(
                    targetValue = if (crossedThreshold) 1.22f else 0.9f,
                    animationSpec = spring(dampingRatio = 0.6f, stiffness = 460f),
                    label = "tx_swipe_icon_scale"
                )

                SwipeToDismissBox(
                    state = dismissState,
                    modifier = Modifier.animateItem(),
                    backgroundContent = {
                        val isDelete = dismissState.dismissDirection == SwipeToDismissBoxValue.EndToStart ||
                            dismissState.targetValue == SwipeToDismissBoxValue.EndToStart
                        val isDuplicate = dismissState.dismissDirection == SwipeToDismissBoxValue.StartToEnd ||
                            dismissState.targetValue == SwipeToDismissBoxValue.StartToEnd
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(rowShape)
                                .background(
                                    when {
                                        isDelete -> colors.destructiveMuted
                                        isDuplicate -> colors.successMuted
                                        else -> Color.Transparent
                                    }
                                )
                                .padding(horizontal = 20.dp),
                            contentAlignment = if (isDuplicate) Alignment.CenterStart else Alignment.CenterEnd
                        ) {
                            if (isDelete) {
                                Icon(
                                    Icons.Outlined.DeleteOutline,
                                    contentDescription = "Delete transaction",
                                    tint = colors.destructive,
                                    modifier = Modifier.graphicsLayer {
                                        scaleX = iconScale
                                        scaleY = iconScale
                                    }
                                )
                            } else if (isDuplicate) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.graphicsLayer {
                                        scaleX = iconScale
                                        scaleY = iconScale
                                    }
                                ) {
                                    Icon(
                                        Icons.Outlined.ContentCopy,
                                        contentDescription = "Duplicate transaction",
                                        tint = colors.success
                                    )
                                    Text(
                                        text = "Duplicate",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = colors.success
                                    )
                                }
                            }
                        }
                    }
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(rowShape)
                            .xSurfaceBackgroundAndSheen(colors)
                            .then(
                                if (colors.cardBorderBrush != null) Modifier.border(1.dp, colors.cardBorderBrush, rowShape)
                                else Modifier.border(1.dp, colors.border, rowShape)
                            )
                    ) {
                        if (idx > 0) XSeparator()
                        val dimens = XTheme.dimens
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = (52f * dimens.scale).coerceAtLeast(48f).dp)
                                .clickable { onSelectTransaction(tx) }
                                .padding(horizontal = dimens.cardPaddingLg, vertical = dimens.cardPadding),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(dimens.cardPadding)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(dimens.avatarSize)
                                    .clip(CircleShape)
                                    .background(colors.muted),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (tx.type == TransactionType.TRANSFER) Icons.Outlined.SwapHoriz
                                    else CategoryIcons.iconFor(cat?.icon),
                                    contentDescription = null,
                                    tint = colors.foreground,
                                    modifier = Modifier.size(dimens.iconMd)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = title,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                        color = colors.foreground,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (tx.autoSaved || tx.source == TransactionSource.SMS) {
                                        XBadge("Auto", variant = XBadgeVariant.Secondary)
                                    }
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
                            when (tx.type) {
                                TransactionType.EXPENSE -> AmountDirectionText(
                                    amountPaise = tx.amountPaise,
                                    direction = AmountDirection.SPENT,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    iconSize = 14.dp,
                                    showZeroNeutral = false
                                )
                                TransactionType.INCOME -> AmountDirectionText(
                                    amountPaise = tx.amountPaise,
                                    direction = AmountDirection.RECEIVED,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    iconSize = 14.dp,
                                    showZeroNeutral = false
                                )
                                else -> Text(
                                    text = privacyMaskedMoney(MoneyUtils.formatInr(tx.amountPaise)),
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold).merge(TabularNumberStyle),
                                    color = colors.foreground
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

internal fun LazyListScope.moneyCategoriesTab(
    categories: List<CategoryEntity>,
    periodTx: List<TransactionEntity>,
    budgetsByCategory: Map<Long, BudgetEntity>,
    onEditBudget: (CategoryEntity) -> Unit
) {
    val expenseCats = categories.filter { it.kind == CategoryKind.EXPENSE }
    val spentByCategory = buildMap<Long?, Long> {
        periodTx.forEach { tx ->
            if (tx.type == TransactionType.EXPENSE) {
                put(tx.categoryId, (get(tx.categoryId) ?: 0L) + tx.amountPaise)
            }
        }
    }
    items(expenseCats, key = { it.id }) { cat ->
        val colors = XTheme.colors
        val catSpent = spentByCategory[cat.id] ?: 0L
        val budget = budgetsByCategory[cat.id]
        val limit = budget?.monthlyLimitPaise ?: 0L
        val ratio = if (limit > 0L) catSpent.toFloat() / limit.toFloat() else 0f
        val barColor = when {
            ratio >= 1f -> colors.destructive
            ratio >= 0.8f -> colors.warning
            else -> colors.success
        }
        val dimens = XTheme.dimens
        XCard(
            contentPadding = dimens.cardPaddingLg,
            modifier = Modifier.animateItem()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(dimens.sectionSpacing)
            ) {
                Box(
                    modifier = Modifier.size(dimens.avatarSize).clip(CircleShape).background(colors.muted),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(CategoryIcons.iconFor(cat.icon), contentDescription = null, tint = colors.foreground, modifier = Modifier.size(dimens.iconMd))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(cat.name, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = colors.foreground)
                    Text(
                        text = if (limit > 0L) "${privacyMaskedMoney(MoneyUtils.formatInr(catSpent))} of ${privacyMaskedMoney(MoneyUtils.formatInr(limit))}"
                        else "${privacyMaskedMoney(MoneyUtils.formatInr(catSpent))} spent · No budget",
                        style = MaterialTheme.typography.bodySmall.merge(TabularNumberStyle),
                        color = if (ratio >= 1f) colors.destructive else if (ratio >= 0.8f) colors.warning else colors.mutedForeground
                    )
                }
                XButton(
                    onClick = { onEditBudget(cat) },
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

internal fun LazyListScope.moneyAccountsTab(
    activeAccounts: List<AccountEntity>,
    accountBalances: Map<Long, Long>,
    today: Long,
    onSelectAccountFilter: (Long) -> Unit,
    onEditAccount: (AccountEntity) -> Unit,
    onAddAccount: () -> Unit
) {
    items(activeAccounts, key = { it.id }) { acc ->
        val colors = XTheme.colors
        val bal = accountBalances[acc.id] ?: acc.openingBalancePaise
        val isCard = acc.type == AccountType.CREDIT_CARD
        val ccInfo = remember(acc, bal, today) {
            CreditCardCycleUtils.compute(acc, bal, today)
        }
        val displayBal = if (isCard) {
            val outstanding = ccInfo?.outstandingPaise ?: (-bal).coerceAtLeast(0L)
            "Outstanding ${privacyMaskedMoney(MoneyUtils.formatInr(outstanding))}"
        } else {
            privacyMaskedMoney(MoneyUtils.formatInr(bal))
        }
        val dimens = XTheme.dimens
        XCard(
            onClick = { onSelectAccountFilter(acc.id) },
            contentPadding = dimens.cardPaddingLg,
            modifier = Modifier.animateItem()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(dimens.sectionSpacing)
            ) {
                Box(
                    modifier = Modifier.size(dimens.avatarSize).clip(CircleShape).background(colors.muted),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(CategoryIcons.iconFor(acc.type.lowercase()), contentDescription = null, tint = colors.foreground, modifier = Modifier.size(dimens.iconMd))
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
                    onClick = { onEditAccount(acc) },
                    modifier = Modifier.size(48.dp).testTag("account_edit_${acc.id}")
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
                            text = "${privacyMaskedMoney(MoneyUtils.formatInr(ccInfo.outstandingPaise))} of ${privacyMaskedMoney(MoneyUtils.formatInr(ccInfo.creditLimitPaise!!))}",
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
                            val datePart = DateUtils.formatRelativeDay(nextDue, today)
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
            onClick = onAddAccount,
            variant = XButtonVariant.Outline,
            modifier = Modifier.fillMaxWidth().testTag("money_add_account_button")
        ) {
            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Text("Add account")
        }
    }
}

@Composable
private fun DismissibleFilterBadge(text: String, onDismiss: () -> Unit) {
    val colors = XTheme.colors
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(CircleShape)
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .defaultMinSize(minHeight = 36.dp)
                .clip(CircleShape)
                .background(colors.muted)
                .border(1.dp, colors.border, CircleShape)
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(text, style = MaterialTheme.typography.labelSmall, color = colors.foreground)
            Icon(Icons.Outlined.Close, contentDescription = "Remove filter", tint = colors.mutedForeground, modifier = Modifier.size(14.dp))
        }
    }
}
