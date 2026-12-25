package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.AccountEntity
import com.example.data.local.AccountType
import com.example.data.local.BudgetEntity
import com.example.data.local.CategoryEntity
import com.example.data.local.ExpenseItemEntity
import com.example.data.local.PersonEntity
import com.example.data.local.TransactionEntity
import com.example.data.local.TransactionSource
import com.example.data.local.TransactionType
import com.example.domain.util.DateUtils
import com.example.domain.util.MoneyUtils
import com.example.ui.AddSheetRequest
import com.example.ui.components.AmountDirection
import com.example.ui.components.AmountDirectionText
import com.example.ui.components.XButton
import com.example.ui.components.XButtonSize
import com.example.ui.components.XButtonVariant
import com.example.ui.components.XCard
import com.example.ui.components.XChip
import com.example.ui.components.XDatePickerSheet
import com.example.ui.components.XDialog
import com.example.ui.components.XInput
import com.example.ui.components.XSegmentedControl
import com.example.ui.components.XSeparator
import com.example.ui.components.XSheet
import com.example.ui.components.privacyMaskedMoney
import com.example.ui.theme.TabularNumberStyle
import com.example.ui.theme.XTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MoneyDialogsAndSheets(
    detailTx: TransactionEntity?,
    onDismissDetailTx: () -> Unit,
    deleteConfirmTx: TransactionEntity?,
    onRequestDeleteTx: (TransactionEntity) -> Unit,
    onDismissDeleteTx: () -> Unit,
    budgetCategory: CategoryEntity?,
    onDismissBudget: () -> Unit,
    showAddAccountSheet: Boolean,
    editingAccount: AccountEntity?,
    onDismissAccountSheet: () -> Unit,
    showFilterSheet: Boolean,
    onDismissFilterSheet: () -> Unit,
    filterType: String?,
    onFilterTypeChange: (String?) -> Unit,
    filterSource: String? = null,
    onFilterSourceChange: (String?) -> Unit = {},
    filterAccountId: Long?,
    onFilterAccountIdChange: (Long?) -> Unit,
    filterMinRupees: String,
    onFilterMinRupeesChange: (String) -> Unit,
    filterMaxRupees: String,
    onFilterMaxRupeesChange: (String) -> Unit,
    onResetAllFilters: () -> Unit,
    showCustomStartPicker: Boolean,
    customStart: Long,
    onCustomStartSelect: (Long) -> Unit,
    onDismissCustomStart: () -> Unit,
    showCustomEndPicker: Boolean,
    customEnd: Long,
    onCustomEndSelect: (Long) -> Unit,
    onDismissCustomEnd: () -> Unit,
    activeAccounts: List<AccountEntity>,
    itemsByTxId: Map<Long, List<ExpenseItemEntity>>,
    categoriesById: Map<Long, CategoryEntity>,
    accountsById: Map<Long, AccountEntity>,
    peopleById: Map<Long, PersonEntity>,
    budgetsByCategory: Map<Long, BudgetEntity>,
    onOpenAdd: (AddSheetRequest) -> Unit,
    onDeleteTransaction: (Long) -> Unit,
    onDuplicateTransaction: (TransactionEntity, List<ExpenseItemEntity>) -> Unit,
    onSetBudget: (Long, Long) -> Unit,
    onSaveAccount: (AccountEntity) -> Unit,
    onViewSourceSms: (Long) -> Unit = {}
) {
    val colors = XTheme.colors

    // Transaction detail sheet (shared with Home Recent Transactions)
    detailTx?.let { tx ->
        TransactionDetailSheet(
            tx = tx,
            items = itemsByTxId[tx.id].orEmpty(),
            category = categoriesById[tx.categoryId],
            account = accountsById[tx.accountId],
            toAccount = accountsById[tx.toAccountId],
            person = peopleById[tx.personId],
            onDismiss = onDismissDetailTx,
            onViewSourceSms = onViewSourceSms,
            onEdit = {
                onDismissDetailTx()
                onOpenAdd(AddSheetRequest(editTransaction = tx, editTransactionItems = itemsByTxId[tx.id].orEmpty()))
            },
            onDuplicate = {
                onDismissDetailTx()
                onDuplicateTransaction(tx, itemsByTxId[tx.id].orEmpty())
            },
            onDeleteRequest = {
                onDismissDetailTx()
                onRequestDeleteTx(tx)
            }
        )
    }

    deleteConfirmTx?.let { tx ->
        XDialog(
            title = "Delete transaction?",
            description = "This removes ${MoneyUtils.formatInr(tx.amountPaise)} from your records. You can undo right after.",
            confirmLabel = "Delete",
            destructive = true,
            onConfirm = {
                onDeleteTransaction(tx.id)
                onDismissDeleteTx()
            },
            onDismiss = onDismissDeleteTx
        )
    }

    // Set budget sheet
    budgetCategory?.let { cat ->
        var limitText by remember(cat.id) {
            val cur = budgetsByCategory[cat.id]?.monthlyLimitPaise
            mutableStateOf(cur?.let { MoneyUtils.formatRupeesPlain(it) }.orEmpty())
        }
        XSheet(onDismiss = onDismissBudget, title = "Monthly budget · ${cat.name}", scrollable = true) {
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
                        onClick = { onSetBudget(cat.id, 0L); onDismissBudget() },
                        variant = XButtonVariant.Outline,
                        modifier = Modifier.weight(1f)
                    ) { Text("Clear") }
                }
                XButton(
                    onClick = {
                        val paise = MoneyUtils.parseHinglishAmountToPaise(limitText) ?: 0L
                        onSetBudget(cat.id, paise)
                        onDismissBudget()
                    },
                    modifier = Modifier.weight(1.4f)
                ) { Text("Save budget") }
            }
        }
    }

    // Add / Edit account sheet (with credit card cycle & limit fields)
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
        var accLast4 by remember(initial?.id) {
            mutableStateOf(initial?.last4.orEmpty())
        }
        var err by remember(initial?.id) { mutableStateOf<String?>(null) }

        val isCreditCard = AccountType.all[accTypeIdx] == AccountType.CREDIT_CARD
        XSheet(
            onDismiss = onDismissAccountSheet,
            title = if (initial != null) "Edit account" else "Add account",
            scrollable = true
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
                    value = accLast4,
                    onValueChange = { accLast4 = it.filter { ch -> ch.isDigit() }.take(4) },
                    label = "Last 4 digits (optional, for SMS matching)",
                    placeholder = "e.g. 4821"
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
                                dueDay = parsedDue,
                                last4 = accLast4.takeIf { it.length == 4 }
                            )
                        )
                        onDismissAccountSheet()
                    },
                    modifier = Modifier.fillMaxWidth().testTag("account_sheet_save_button")
                ) { Text(if (initial != null) "Save changes" else "Add account") }
            }
        }
    }

    // Filter sheet
    if (showFilterSheet) {
        XSheet(onDismiss = onDismissFilterSheet, title = "Filter transactions", scrollable = true) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Source", style = MaterialTheme.typography.labelMedium, color = colors.foreground)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    XChip("All", selected = filterSource == null, onClick = { onFilterSourceChange(null) })
                    XChip("Auto (SMS)", selected = filterSource == TransactionSource.SMS, onClick = { onFilterSourceChange(TransactionSource.SMS) })
                    XChip("Manual", selected = filterSource == TransactionSource.MANUAL, onClick = { onFilterSourceChange(TransactionSource.MANUAL) })
                }
                Text("Type", style = MaterialTheme.typography.labelMedium, color = colors.foreground)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    XChip("All", selected = filterType == null, onClick = { onFilterTypeChange(null) })
                    XChip("Expense", selected = filterType == TransactionType.EXPENSE, onClick = { onFilterTypeChange(TransactionType.EXPENSE) })
                    XChip("Income", selected = filterType == TransactionType.INCOME, onClick = { onFilterTypeChange(TransactionType.INCOME) })
                    XChip("Transfer", selected = filterType == TransactionType.TRANSFER, onClick = { onFilterTypeChange(TransactionType.TRANSFER) })
                }
                Text("Account", style = MaterialTheme.typography.labelMedium, color = colors.foreground)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    XChip("All", selected = filterAccountId == null, onClick = { onFilterAccountIdChange(null) })
                    activeAccounts.forEach { acc ->
                        XChip(acc.name, selected = filterAccountId == acc.id, onClick = { onFilterAccountIdChange(acc.id) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    XInput(
                        value = filterMinRupees,
                        onValueChange = onFilterMinRupeesChange,
                        label = "Min ₹",
                        placeholder = "0",
                        modifier = Modifier.weight(1f)
                    )
                    XInput(
                        value = filterMaxRupees,
                        onValueChange = onFilterMaxRupeesChange,
                        label = "Max ₹",
                        placeholder = "Any",
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    XButton(
                        onClick = onResetAllFilters,
                        variant = XButtonVariant.Outline,
                        modifier = Modifier.weight(1f)
                    ) { Text("Reset") }
                    XButton(onClick = onDismissFilterSheet, modifier = Modifier.weight(1.4f)) { Text("Apply") }
                }
            }
        }
    }

    if (showCustomStartPicker) {
        XDatePickerSheet(
            title = "Start date",
            initialEpochDay = customStart,
            onSelect = onCustomStartSelect,
            onDismiss = onDismissCustomStart
        )
    }
    if (showCustomEndPicker) {
        XDatePickerSheet(
            title = "End date",
            initialEpochDay = customEnd,
            onSelect = onCustomEndSelect,
            onDismiss = onDismissCustomEnd
        )
    }
}

@Composable
internal fun SummaryStatCard(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier,
    direction: AmountDirection? = null,
    amountPaise: Long = 0L
) {
    val dimens = XTheme.dimens
    XCard(modifier = modifier, contentPadding = dimens.cardPadding) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = XTheme.colors.mutedForeground)
        Spacer(Modifier.height(dimens.tightSpacing))
        if (direction != null) {
            AmountDirectionText(
                amountPaise = amountPaise,
                direction = direction,
                style = MaterialTheme.typography.titleMedium,
                iconSize = dimens.iconSm,
                showZeroNeutral = true,
                neutralColor = XTheme.colors.foreground
            )
        } else {
            Text(
                text = privacyMaskedMoney(value),
                style = MaterialTheme.typography.titleMedium.merge(TabularNumberStyle),
                color = valueColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = XTheme.colors.mutedForeground)
        Text(value, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = XTheme.colors.foreground)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TransactionDetailSheet(
    tx: TransactionEntity,
    items: List<ExpenseItemEntity>,
    category: CategoryEntity?,
    account: AccountEntity?,
    toAccount: AccountEntity?,
    person: PersonEntity?,
    onDismiss: () -> Unit,
    onViewSourceSms: (Long) -> Unit = {},
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onDeleteRequest: () -> Unit
) {
    val colors = XTheme.colors
    XSheet(onDismiss = onDismiss, title = "Transaction details", scrollable = true) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when (tx.type) {
                TransactionType.EXPENSE -> AmountDirectionText(
                    amountPaise = tx.amountPaise,
                    direction = AmountDirection.SPENT,
                    style = MaterialTheme.typography.headlineLarge,
                    iconSize = 24.dp,
                    showZeroNeutral = false
                )
                TransactionType.INCOME -> AmountDirectionText(
                    amountPaise = tx.amountPaise,
                    direction = AmountDirection.RECEIVED,
                    style = MaterialTheme.typography.headlineLarge,
                    iconSize = 24.dp,
                    showZeroNeutral = false
                )
                TransactionType.TRANSFER -> AmountDirectionText(
                    amountPaise = tx.amountPaise,
                    direction = AmountDirection.TRANSFER,
                    style = MaterialTheme.typography.headlineLarge,
                    iconSize = 24.dp,
                    showZeroNeutral = false
                )
                else -> Text(
                    text = privacyMaskedMoney(MoneyUtils.formatInr(tx.amountPaise)),
                    style = MaterialTheme.typography.headlineLarge.merge(TabularNumberStyle),
                    color = colors.foreground
                )
            }
            DetailRow("Type", tx.type.lowercase().replaceFirstChar { it.uppercase() })
            DetailRow("Date", DateUtils.formatShortDate(tx.dateEpochDay))
            DetailRow("Account", account?.name ?: "-")
            if (toAccount != null) DetailRow("To account", toAccount.name)
            if (category != null) DetailRow("Category", category.name)
            if (!tx.payee.isNullOrBlank()) DetailRow("Payee", tx.payee)
            if (person != null) DetailRow("Person", person.name)
            if (!tx.note.isNullOrBlank()) DetailRow("Note", tx.note)
            if (tx.source == TransactionSource.SMS || tx.autoSaved || tx.smsId != null) {
                val srcLabel = buildString {
                    append(if (tx.autoSaved) "Auto-captured from SMS" else "Imported from SMS")
                    tx.confidence?.let { append(" ($it%)") }
                }
                DetailRow("Source", srcLabel)
                if (!tx.upiRef.isNullOrBlank()) DetailRow("UPI Ref", tx.upiRef)
            }
            if (items.isNotEmpty()) {
                XSeparator()
                Text("Line items", style = MaterialTheme.typography.labelMedium, color = colors.mutedForeground)
                items.forEach { li ->
                    DetailRow(li.name, MoneyUtils.formatInr(li.amountPaise))
                }
            }
            if (tx.smsId != null) {
                XButton(
                    onClick = {
                        onDismiss()
                        onViewSourceSms(tx.smsId)
                    },
                    variant = XButtonVariant.Outline,
                    size = XButtonSize.Sm,
                    modifier = Modifier.fillMaxWidth().testTag("tx_detail_view_source_sms_button")
                ) {
                    Icon(Icons.Outlined.Sms, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text("View source SMS")
                }
            }
            Spacer(Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    XButton(
                        onClick = onEdit,
                        variant = XButtonVariant.Outline,
                        size = XButtonSize.Sm,
                        modifier = Modifier.weight(1f).testTag("tx_detail_edit_button")
                    ) {
                        Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text("Edit", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                    XButton(
                        onClick = onDuplicate,
                        variant = XButtonVariant.Outline,
                        size = XButtonSize.Sm,
                        modifier = Modifier.weight(1f).testTag("tx_detail_duplicate_button")
                    ) {
                        Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text("Duplicate", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                }
                XButton(
                    onClick = onDeleteRequest,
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

