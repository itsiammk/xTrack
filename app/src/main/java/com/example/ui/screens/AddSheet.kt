package com.example.ui.screens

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import com.example.data.local.BuyDueType
import com.example.data.local.BuyItemEntity
import com.example.data.local.CategoryKind
import com.example.data.local.ExpenseItemEntity
import com.example.data.local.LedgerEntryEntity
import com.example.data.local.LedgerKind
import com.example.data.local.ReminderEntity
import com.example.data.local.ReminderRepeat
import com.example.data.local.TodoEntity
import com.example.data.local.TransactionEntity
import com.example.data.local.TransactionType
import com.example.domain.util.DateUtils
import com.example.domain.util.MoneyUtils
import com.example.ui.AddSheetRequest
import com.example.ui.XTrackUiState
import com.example.ui.components.XBadge
import com.example.ui.components.XBadgeVariant
import com.example.ui.components.XButton
import com.example.ui.components.XButtonSize
import com.example.ui.components.XButtonVariant
import com.example.ui.components.XInput
import com.example.ui.components.XSegmentedControl
import com.example.ui.components.XSelectTrigger
import com.example.ui.components.XSeparator
import com.example.ui.components.XSheet
import com.example.ui.components.XSwitch
import com.example.ui.theme.TabularNumberStyle
import com.example.ui.theme.XTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddSheet(
    request: AddSheetRequest,
    state: XTrackUiState,
    onDismiss: () -> Unit,
    onSaveTransaction: (TransactionEntity, List<ExpenseItemEntity>, Long?) -> Unit,
    onSaveLedger: (LedgerEntryEntity, Long?) -> Unit,
    onSaveBuy: (BuyItemEntity, Long?) -> Unit,
    onSaveTodo: (TodoEntity, Long?) -> Unit,
    onSaveReminder: (ReminderEntity, Long?) -> Unit,
    onCreateCategoryQuick: (String, String, (Long) -> Unit) -> Unit,
    onCreatePersonQuick: (String, (Long) -> Unit) -> Unit
) {
    val colors = XTheme.colors
    val haptics = LocalHapticFeedback.current
    val focusManager = LocalFocusManager.current
    val amountFocusRequester = remember { FocusRequester() }
    val titleFocusRequester = remember { FocusRequester() }
    val tabs = listOf("Expense", "Income", "Transfer", "Lend/Borrow", "Buy", "To-do", "Reminder")
    val isEditingExisting = request.editTransaction != null || request.editBuyItem != null ||
        request.editTodo != null || request.editReminder != null || request.editLedgerEntry != null

    val defaultTabIndex = remember(request) {
        when {
            request.editTransaction != null -> when (request.editTransaction.type) {
                TransactionType.INCOME -> 1
                TransactionType.TRANSFER -> 2
                else -> 0
            }
            request.editLedgerEntry != null -> 3
            request.editBuyItem != null -> 4
            request.editTodo != null -> 5
            request.editReminder != null -> 6
            else -> request.initialTab.ordinal
        }
    }

    var selectedTab by rememberSaveable(request) { mutableIntStateOf(defaultTabIndex) }

    val defaultAccId = remember(state.activeAccounts, state.prefs.defaultAccountId) {
        state.activeAccounts.firstOrNull { it.id == state.prefs.defaultAccountId }?.id
            ?: state.activeAccounts.firstOrNull()?.id ?: 0L
    }
    val secondAccId = remember(state.activeAccounts, defaultAccId) {
        state.activeAccounts.firstOrNull { it.type == "CREDIT_CARD" && it.id != defaultAccId }?.id
            ?: state.activeAccounts.firstOrNull { it.id != defaultAccId }?.id ?: defaultAccId
    }

    var amountText by rememberSaveable(request) {
        mutableStateOf(
            request.editTransaction?.amountPaise?.let { MoneyUtils.formatRupeesPlain(it) }
                ?: request.editLedgerEntry?.amountPaise?.let { MoneyUtils.formatRupeesPlain(it) }
                ?: request.prefill?.amountText.orEmpty()
        )
    }
    var accountId by rememberSaveable(request) {
        val hintAcc = request.prefill?.fromAccountTypeHint?.let { hintType ->
            state.activeAccounts.firstOrNull { it.type == hintType }?.id
        }
        mutableLongStateOf(request.editTransaction?.accountId ?: request.editLedgerEntry?.accountId ?: hintAcc ?: defaultAccId)
    }
    var toAccountId by rememberSaveable(request) {
        val hintToAcc = request.prefill?.toAccountTypeHint?.let { hintType ->
            state.activeAccounts.firstOrNull { it.type == hintType }?.id
        }
        mutableLongStateOf(request.editTransaction?.toAccountId ?: hintToAcc ?: secondAccId)
    }
    var categoryId by rememberSaveable(request) {
        mutableLongStateOf(
            request.editTransaction?.categoryId
                ?: state.categories.firstOrNull { it.kind == CategoryKind.EXPENSE }?.id ?: 0L
        )
    }
    var dateEpochDay by rememberSaveable(request) {
        mutableLongStateOf(
            request.editTransaction?.dateEpochDay
                ?: request.editLedgerEntry?.dateEpochDay
                ?: request.editReminder?.epochDay
                ?: request.editTodo?.dueEpochDay
                ?: request.editBuyItem?.dueEpochDay
                ?: request.prefill?.dateEpochDay
                ?: state.todayEpochDay
        )
    }
    var noteOrTitle by rememberSaveable(request) {
        mutableStateOf(
            request.editTransaction?.note
                ?: request.editLedgerEntry?.note
                ?: request.editBuyItem?.name
                ?: request.editTodo?.title
                ?: request.editReminder?.title
                ?: request.prefill?.titleOrNote.orEmpty()
        )
    }
    var payeeText by rememberSaveable(request) {
        mutableStateOf(request.editTransaction?.payee.orEmpty())
    }
    var lendSubKind by rememberSaveable(request) {
        val editSub = when (request.editLedgerEntry?.kind) {
            LedgerKind.BORROW -> 1
            LedgerKind.REPAY_RECEIVED -> 2
            LedgerKind.REPAY_PAID -> 3
            LedgerKind.LEND -> 0
            else -> null
        }
        mutableIntStateOf(editSub ?: request.prefill?.lendSubKind ?: 0)
    }
    var personId by rememberSaveable(request) {
        val hintMatch = request.prefill?.personHint?.takeIf { it.isNotBlank() }?.let { hint ->
            state.people.firstOrNull { it.name.equals(hint, true) }?.id
        }
        mutableLongStateOf(request.editLedgerEntry?.personId ?: request.preselectedPersonId ?: hintMatch ?: 0L)
    }
    var buyDueType by rememberSaveable(request) {
        mutableStateOf(request.editBuyItem?.dueType ?: request.prefill?.dueType ?: BuyDueType.NONE)
    }
    var buyEstimatedPriceText by rememberSaveable(request) {
        mutableStateOf(
            request.editBuyItem?.estimatedPricePaise?.let { MoneyUtils.formatRupeesPlain(it) }.orEmpty()
        )
    }
    var buyCoolingOff by rememberSaveable(request) {
        mutableStateOf((request.editBuyItem?.impulseWaitUntilMillis ?: 0L) > System.currentTimeMillis())
    }
    var todoHasDue by rememberSaveable(request) {
        mutableStateOf(request.editTodo?.dueEpochDay != null)
    }
    var reminderTime by rememberSaveable(request) {
        mutableStateOf(
            request.editReminder?.timeOfDay
                ?: request.prefill?.reminderTime
                ?: state.prefs.defaultReminderTime
        )
    }
    var reminderRepeat by rememberSaveable(request) {
        mutableStateOf(
            request.editReminder?.repeat
                ?: request.prefill?.reminderRepeat
                ?: ReminderRepeat.NONE
        )
    }
    var reminderDayBefore by rememberSaveable(request) {
        mutableStateOf(request.editReminder?.notifyDayBefore ?: state.prefs.defaultNotifyDayBefore)
    }
    var reminderNote by rememberSaveable(request) {
        mutableStateOf(request.editReminder?.note.orEmpty())
    }
    var lineItems by rememberSaveable(
        request,
        stateSaver = listSaver(
            save = { list -> list.flatMap { listOf(it.id.toString(), it.name, it.amountText) } },
            restore = { flat ->
                flat.chunked(3).mapNotNull { chunk ->
                    if (chunk.size < 3) null
                    else EditableLineItem(
                        id = chunk[0].toLongOrNull() ?: System.nanoTime(),
                        name = chunk[1],
                        amountText = chunk[2]
                    )
                }
            }
        )
    ) {
        mutableStateOf(
            request.editTransactionItems.map {
                EditableLineItem(name = it.name, amountText = MoneyUtils.formatRupeesPlain(it.amountPaise))
            }
        )
    }

    var amountError by rememberSaveable { mutableStateOf<String?>(null) }
    var titleError by rememberSaveable { mutableStateOf<String?>(null) }
    var accountError by rememberSaveable { mutableStateOf<String?>(null) }
    var personError by rememberSaveable { mutableStateOf<String?>(null) }

    var showAccountPicker by rememberSaveable { mutableStateOf(false) }
    var showToAccountPicker by rememberSaveable { mutableStateOf(false) }
    var showCategoryPicker by rememberSaveable { mutableStateOf(false) }
    var showPersonPicker by rememberSaveable { mutableStateOf(false) }
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    var showTimePicker by rememberSaveable { mutableStateOf(false) }

    val desiredCategoryKind = if (selectedTab == 1) CategoryKind.INCOME else CategoryKind.EXPENSE
    val currentCategory = state.categories.firstOrNull { it.id == categoryId && it.kind == desiredCategoryKind }
        ?: state.categories.firstOrNull { it.kind == desiredCategoryKind }
    val currentAccount = state.activeAccounts.firstOrNull { it.id == accountId } ?: state.activeAccounts.firstOrNull()
    val currentToAccount = state.activeAccounts.firstOrNull { it.id == toAccountId }
    val currentPerson = state.people.firstOrNull { it.id == personId }
    val isSameTransferAccount = selectedTab == 2 &&
        currentAccount != null &&
        currentToAccount != null &&
        currentAccount.id == currentToAccount.id

    fun handleSave() {
        amountError = null; titleError = null; accountError = null; personError = null

        when (selectedTab) {
            0, 1 -> {
                val paise = MoneyUtils.parseHinglishAmountToPaise(amountText)
                if (paise == null) { amountError = "Enter a positive amount (e.g. 200, 2k, 1.5 lakh)"; return }
                val acc = currentAccount
                if (acc == null) { accountError = "Choose an account"; return }
                val parsedItems = if (selectedTab == 0) {
                    lineItems.mapNotNull { li ->
                        val p = MoneyUtils.parseHinglishAmountToPaise(li.amountText)
                        if (li.name.isNotBlank() && p != null) {
                            ExpenseItemEntity(transactionId = 0L, name = li.name.trim(), amountPaise = p)
                        } else null
                    }
                } else emptyList()

                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                onSaveTransaction(
                    TransactionEntity(
                        id = request.editTransaction?.id ?: 0L,
                        type = if (selectedTab == 0) TransactionType.EXPENSE else TransactionType.INCOME,
                        amountPaise = paise,
                        accountId = acc.id,
                        categoryId = currentCategory?.id,
                        payee = payeeText.trim().ifBlank { null },
                        note = noteOrTitle.trim().ifBlank { null },
                        dateEpochDay = dateEpochDay,
                        createdAt = request.editTransaction?.createdAt ?: System.currentTimeMillis(),
                        sourceInboxId = request.sourceInboxId
                    ),
                    parsedItems,
                    request.sourceInboxId
                )
            }

            2 -> {
                val paise = MoneyUtils.parseHinglishAmountToPaise(amountText)
                if (paise == null) { amountError = "Enter a positive amount"; return }
                val fromAcc = currentAccount
                val toAcc = currentToAccount
                if (fromAcc == null || toAcc == null || fromAcc.id == toAcc.id) {
                    accountError = "Choose two different accounts"; return
                }
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                onSaveTransaction(
                    TransactionEntity(
                        id = request.editTransaction?.id ?: 0L,
                        type = TransactionType.TRANSFER,
                        amountPaise = paise,
                        accountId = fromAcc.id,
                        toAccountId = toAcc.id,
                        note = noteOrTitle.trim().ifBlank { null },
                        dateEpochDay = dateEpochDay,
                        createdAt = request.editTransaction?.createdAt ?: System.currentTimeMillis(),
                        sourceInboxId = request.sourceInboxId
                    ),
                    emptyList(),
                    request.sourceInboxId
                )
            }

            3 -> {
                val paise = MoneyUtils.parseHinglishAmountToPaise(amountText)
                if (paise == null) { amountError = "Enter a positive amount"; return }
                val acc = currentAccount
                if (acc == null) { accountError = "Choose an account"; return }
                val p = currentPerson
                if (p == null) { personError = "Select or add a person"; return }
                val kind = when (lendSubKind) {
                    1 -> LedgerKind.BORROW
                    2 -> LedgerKind.REPAY_RECEIVED
                    3 -> LedgerKind.REPAY_PAID
                    else -> LedgerKind.LEND
                }
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                onSaveLedger(
                    LedgerEntryEntity(
                        id = request.editLedgerEntry?.id ?: 0L,
                        personId = p.id,
                        kind = kind,
                        amountPaise = paise,
                        accountId = acc.id,
                        dateEpochDay = dateEpochDay,
                        note = noteOrTitle.trim().ifBlank { null },
                        createdAt = request.editLedgerEntry?.createdAt ?: System.currentTimeMillis(),
                        sourceInboxId = request.sourceInboxId
                    ),
                    request.sourceInboxId
                )
            }

            4 -> {
                if (noteOrTitle.isBlank()) { titleError = "Enter what to buy"; return }
                val estPaise = MoneyUtils.parseHinglishAmountToPaise(buyEstimatedPriceText)?.takeIf { it > 0L }
                val waitUntil = if (buyCoolingOff) {
                    request.editBuyItem?.impulseWaitUntilMillis?.takeIf { it > System.currentTimeMillis() }
                        ?: (System.currentTimeMillis() + 72L * 3600_000L)
                } else {
                    null
                }
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                onSaveBuy(
                    BuyItemEntity(
                        id = request.editBuyItem?.id ?: 0L,
                        name = noteOrTitle.trim(),
                        dueType = buyDueType,
                        dueEpochDay = if (buyDueType == BuyDueType.DATE) dateEpochDay else null,
                        done = request.editBuyItem?.done ?: false,
                        createdAt = request.editBuyItem?.createdAt ?: System.currentTimeMillis(),
                        sourceInboxId = request.sourceInboxId,
                        estimatedPricePaise = estPaise,
                        impulseWaitUntilMillis = waitUntil,
                        linkedOfferId = request.editBuyItem?.linkedOfferId
                    ),
                    request.sourceInboxId
                )
            }

            5 -> {
                if (noteOrTitle.isBlank()) { titleError = "Enter a to-do title"; return }
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                onSaveTodo(
                    TodoEntity(
                        id = request.editTodo?.id ?: 0L,
                        title = noteOrTitle.trim(),
                        dueEpochDay = if (todoHasDue) dateEpochDay else null,
                        done = request.editTodo?.done ?: false,
                        createdAt = request.editTodo?.createdAt ?: System.currentTimeMillis(),
                        sourceInboxId = request.sourceInboxId
                    ),
                    request.sourceInboxId
                )
            }

            6 -> {
                if (noteOrTitle.isBlank()) { titleError = "Enter a reminder title"; return }
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                val initialEpochDay = request.editReminder?.epochDay ?: request.prefill?.dateEpochDay
                val preservedAnchor = when {
                    initialEpochDay != null && dateEpochDay == initialEpochDay -> {
                        request.editReminder?.anchorDay?.takeIf { it in 1..31 }
                            ?: request.prefill?.anchorDay?.takeIf { it in 1..31 }
                            ?: DateUtils.epochDayToYmd(dateEpochDay).third
                    }
                    else -> DateUtils.epochDayToYmd(dateEpochDay).third
                }
                onSaveReminder(
                    ReminderEntity(
                        id = request.editReminder?.id ?: 0L,
                        title = noteOrTitle.trim(),
                        epochDay = dateEpochDay,
                        timeOfDay = DateUtils.normalizeTimeTo24h(reminderTime) ?: state.prefs.defaultReminderTime,
                        repeat = reminderRepeat,
                        note = reminderNote.trim().ifBlank { null },
                        done = request.editReminder?.done ?: false,
                        notifyDayBefore = reminderDayBefore,
                        createdAt = request.editReminder?.createdAt ?: System.currentTimeMillis(),
                        sourceInboxId = request.sourceInboxId,
                        anchorDay = preservedAnchor,
                        completedAt = request.editReminder?.completedAt
                    ),
                    request.sourceInboxId
                )
            }
        }
    }

    LaunchedEffect(request) {
        if (!isEditingExisting) {
            delay(140)
            runCatching {
                if (selectedTab in 0..3) {
                    amountFocusRequester.requestFocus()
                } else {
                    titleFocusRequester.requestFocus()
                }
            }
        }
    }

    XSheet(
        onDismiss = onDismiss,
        title = if (isEditingExisting) "Edit ${tabs[selectedTab]}" else "Add entry"
    ) {
        if (!isEditingExisting) {
            XSegmentedControl(
                options = tabs,
                selectedIndex = selectedTab,
                onSelect = { selectedTab = it; amountError = null; titleError = null },
                scrollable = true
            )
            Spacer(Modifier.height(14.dp))
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (selectedTab) {
                0, 1 -> {
                    val parsedPreview = remember(amountText) { MoneyUtils.parseHinglishAmountToPaise(amountText) }
                    XInput(
                        value = amountText,
                        onValueChange = { amountText = it; amountError = null },
                        label = "Amount",
                        placeholder = "0 (supports 2k, 1.5 lakh)",
                        errorText = amountError,
                        helperText = parsedPreview?.let { "= ${MoneyUtils.formatInr(it)}" },
                        leadingContent = {
                            Text("₹", style = MaterialTheme.typography.titleLarge, color = colors.mutedForeground)
                        },
                        textStyle = MaterialTheme.typography.headlineLarge.merge(TabularNumberStyle),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Next),
                        keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
                        inputModifier = Modifier.focusRequester(amountFocusRequester),
                        modifier = Modifier.testTag("add_amount_input")
                    )
                    QuickAmountHelpersRow(
                        amountText = amountText,
                        onAmountChange = { amountText = it; amountError = null }
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        XSelectTrigger(
                            label = "Account",
                            valueText = currentAccount?.name.orEmpty(),
                            placeholder = "Choose account",
                            errorText = accountError,
                            onClick = { showAccountPicker = true },
                            modifier = Modifier.weight(1f)
                        )
                        XSelectTrigger(
                            label = "Category",
                            valueText = currentCategory?.name.orEmpty(),
                            placeholder = "Choose category",
                            onClick = { showCategoryPicker = true },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    XSelectTrigger(
                        label = "Date",
                        valueText = "${DateUtils.formatRelativeDay(dateEpochDay)} · ${DateUtils.formatShortDate(dateEpochDay)}",
                        placeholder = "Select date",
                        leadingIcon = Icons.Outlined.CalendarToday,
                        onClick = { showDatePicker = true }
                    )

                    if (selectedTab == 0) {
                        XInput(
                            value = payeeText,
                            onValueChange = { payeeText = it },
                            label = "Payee (optional)",
                            placeholder = "e.g. Tiles shop, BigBasket",
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                            keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) })
                        )
                    }

                    XInput(
                        value = noteOrTitle,
                        onValueChange = { noteOrTitle = it },
                        label = "Note (optional)",
                        placeholder = "Add details…",
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { handleSave() })
                    )

                    if (selectedTab == 0) {
                        XSeparator()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Line items", style = MaterialTheme.typography.labelMedium, color = colors.foreground)
                            XButton(
                                onClick = { lineItems = lineItems + EditableLineItem() },
                                variant = XButtonVariant.Outline,
                                size = XButtonSize.Sm
                            ) {
                                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text("Add item")
                            }
                        }
                        if (lineItems.isNotEmpty()) {
                            val totalPaise = MoneyUtils.parseHinglishAmountToPaise(amountText) ?: 0L
                            val itemsSum = lineItems.sumOf { MoneyUtils.parseHinglishAmountToPaise(it.amountText) ?: 0L }
                            lineItems.forEach { li ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    XInput(
                                        value = li.name,
                                        onValueChange = { v ->
                                            lineItems = lineItems.map { if (it.id == li.id) it.copy(name = v) else it }
                                        },
                                        placeholder = "Item name",
                                        modifier = Modifier.weight(1.3f)
                                    )
                                    XInput(
                                        value = li.amountText,
                                        onValueChange = { v ->
                                            lineItems = lineItems.map { if (it.id == li.id) it.copy(amountText = v) else it }
                                        },
                                        placeholder = "₹",
                                        modifier = Modifier.weight(0.9f)
                                    )
                                    IconButton(
                                        onClick = { lineItems = lineItems.filterNot { it.id == li.id } },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(Icons.Outlined.Close, contentDescription = "Remove item", tint = colors.mutedForeground)
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Items total: ${MoneyUtils.formatInr(itemsSum)}",
                                    style = MaterialTheme.typography.bodySmall.merge(TabularNumberStyle),
                                    color = colors.mutedForeground
                                )
                                if (totalPaise > 0L && itemsSum != totalPaise) {
                                    XBadge(text = "Doesn't match total", variant = XBadgeVariant.Warning)
                                }
                            }
                        }
                    }
                }

                2 -> {
                    val parsedPreview = remember(amountText) { MoneyUtils.parseHinglishAmountToPaise(amountText) }
                    XInput(
                        value = amountText,
                        onValueChange = { amountText = it; amountError = null },
                        label = "Amount",
                        placeholder = "e.g. 1 lakh",
                        errorText = amountError,
                        helperText = parsedPreview?.let { "= ${MoneyUtils.formatInr(it)} (not counted in Spent)" },
                        leadingContent = { Text("₹", style = MaterialTheme.typography.titleLarge, color = colors.mutedForeground) },
                        textStyle = MaterialTheme.typography.headlineLarge.merge(TabularNumberStyle),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Next),
                        keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
                        inputModifier = Modifier.focusRequester(amountFocusRequester)
                    )
                    QuickAmountHelpersRow(
                        amountText = amountText,
                        onAmountChange = { amountText = it; amountError = null }
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        XSelectTrigger(
                            label = "From account",
                            valueText = currentAccount?.name.orEmpty(),
                            placeholder = "From",
                            errorText = accountError,
                            onClick = { showAccountPicker = true },
                            modifier = Modifier.weight(1f)
                        )
                        XSelectTrigger(
                            label = "To account",
                            valueText = currentToAccount?.name.orEmpty(),
                            placeholder = "To",
                            errorText = if (isSameTransferAccount) "Must differ from source" else null,
                            onClick = { showToAccountPicker = true },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (isSameTransferAccount) {
                        Text(
                            text = "Choose two different accounts for a transfer.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.destructive
                        )
                    }
                    XSelectTrigger(
                        label = "Date",
                        valueText = DateUtils.formatShortDate(dateEpochDay),
                        placeholder = "Select date",
                        leadingIcon = Icons.Outlined.CalendarToday,
                        onClick = { showDatePicker = true }
                    )
                    XInput(value = noteOrTitle, onValueChange = { noteOrTitle = it }, label = "Note (optional)", placeholder = "e.g. Credit card bill payment")
                }

                3 -> {
                    XSegmentedControl(
                        options = listOf("I gave", "I took", "They repaid", "I repaid"),
                        selectedIndex = lendSubKind,
                        onSelect = { lendSubKind = it }
                    )
                    XSelectTrigger(
                        label = "Person",
                        valueText = currentPerson?.name.orEmpty(),
                        placeholder = "Select or add person",
                        errorText = personError,
                        onClick = { showPersonPicker = true }
                    )
                    val parsedPreview = remember(amountText) { MoneyUtils.parseHinglishAmountToPaise(amountText) }
                    XInput(
                        value = amountText,
                        onValueChange = { amountText = it; amountError = null },
                        label = "Amount",
                        placeholder = "e.g. 20k",
                        errorText = amountError,
                        helperText = parsedPreview?.let { "= ${MoneyUtils.formatInr(it)}" },
                        leadingContent = { Text("₹", style = MaterialTheme.typography.titleLarge, color = colors.mutedForeground) },
                        textStyle = MaterialTheme.typography.headlineLarge.merge(TabularNumberStyle),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Next),
                        keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
                        inputModifier = Modifier.focusRequester(amountFocusRequester)
                    )
                    QuickAmountHelpersRow(
                        amountText = amountText,
                        onAmountChange = { amountText = it; amountError = null }
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        XSelectTrigger(
                            label = "Account",
                            valueText = currentAccount?.name.orEmpty(),
                            placeholder = "Choose account",
                            errorText = accountError,
                            onClick = { showAccountPicker = true },
                            modifier = Modifier.weight(1f)
                        )
                        XSelectTrigger(
                            label = "Date",
                            valueText = DateUtils.formatRelativeDay(dateEpochDay),
                            placeholder = "Date",
                            onClick = { showDatePicker = true },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    XInput(value = noteOrTitle, onValueChange = { noteOrTitle = it }, label = "Note (optional)", placeholder = "Reason or reference…")
                }

                4 -> {
                    XInput(
                        value = noteOrTitle,
                        onValueChange = { noteOrTitle = it; titleError = null },
                        label = "Item to buy",
                        placeholder = "e.g. Black pant, AAA batteries",
                        errorText = titleError,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { handleSave() }),
                        inputModifier = Modifier.focusRequester(titleFocusRequester),
                        modifier = Modifier.testTag("add_buy_input")
                    )
                    Text("When", style = MaterialTheme.typography.labelMedium, color = colors.foreground)
                    val dueOptions = listOf(
                        BuyDueType.TODAY to "Today",
                        BuyDueType.WEEK to "This week",
                        BuyDueType.MONTH to "This month",
                        BuyDueType.DATE to "Pick date",
                        BuyDueType.NONE to "No date"
                    )
                    XSegmentedControl(
                        options = dueOptions.map { it.second },
                        selectedIndex = dueOptions.indexOfFirst { it.first == buyDueType }.coerceAtLeast(0),
                        onSelect = { idx -> buyDueType = dueOptions[idx].first },
                        scrollable = true
                    )
                    if (buyDueType == BuyDueType.DATE) {
                        XSelectTrigger(
                            label = "Target date",
                            valueText = DateUtils.formatShortDate(dateEpochDay),
                            placeholder = "Select date",
                            leadingIcon = Icons.Outlined.CalendarToday,
                            onClick = { showDatePicker = true }
                        )
                    }
                    val parsedBuyPrice = remember(buyEstimatedPriceText) {
                        MoneyUtils.parseHinglishAmountToPaise(buyEstimatedPriceText)?.takeIf { it > 0L }
                    }
                    XInput(
                        value = buyEstimatedPriceText,
                        onValueChange = { buyEstimatedPriceText = it },
                        label = "Estimated price (₹, optional)",
                        placeholder = "e.g. 2500 or 12k",
                        helperText = parsedBuyPrice?.let { "= ${MoneyUtils.formatInr(it)} · matches card perks & cooling-off" },
                        leadingContent = { Text("₹", style = MaterialTheme.typography.titleMedium, color = colors.mutedForeground) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Done),
                        modifier = Modifier.testTag("add_buy_price_input")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                            Text("Wait 72h Cooling-Off", style = MaterialTheme.typography.bodyMedium, color = colors.foreground)
                            Text("Hold impulse buys for 3 days before committing", style = MaterialTheme.typography.bodySmall, color = colors.mutedForeground)
                        }
                        XSwitch(
                            checked = buyCoolingOff,
                            onCheckedChange = { buyCoolingOff = it },
                            modifier = Modifier.testTag("add_buy_cooling_off_switch")
                        )
                    }
                }

                5 -> {
                    XInput(
                        value = noteOrTitle,
                        onValueChange = { noteOrTitle = it; titleError = null },
                        label = "To-do",
                        placeholder = "e.g. Renew vehicle insurance",
                        errorText = titleError,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { handleSave() }),
                        inputModifier = Modifier.focusRequester(titleFocusRequester),
                        modifier = Modifier.testTag("add_todo_input")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Set due date", style = MaterialTheme.typography.bodyMedium, color = colors.foreground)
                        XSwitch(checked = todoHasDue, onCheckedChange = { todoHasDue = it })
                    }
                    if (todoHasDue) {
                        XSelectTrigger(
                            label = "Due date",
                            valueText = DateUtils.formatShortDate(dateEpochDay),
                            placeholder = "Select date",
                            leadingIcon = Icons.Outlined.CalendarToday,
                            onClick = { showDatePicker = true }
                        )
                    }
                }

                6 -> {
                    if (request.editReminder?.done == true) {
                        val doneAt = request.editReminder.completedAt ?: request.editReminder.createdAt
                        XBadge(
                            text = "Completed · ${DateUtils.formatDateTimeMillis(doneAt)}",
                            variant = XBadgeVariant.Secondary
                        )
                    }
                    XInput(
                        value = noteOrTitle,
                        onValueChange = { noteOrTitle = it; titleError = null },
                        label = "Reminder title",
                        placeholder = "e.g. Pay credit card bill",
                        errorText = titleError,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { handleSave() }),
                        inputModifier = Modifier.focusRequester(titleFocusRequester),
                        modifier = Modifier.testTag("add_reminder_input")
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        XSelectTrigger(
                            label = "Date",
                            valueText = DateUtils.formatShortDate(dateEpochDay),
                            placeholder = "Date",
                            leadingIcon = Icons.Outlined.CalendarToday,
                            onClick = { showDatePicker = true },
                            modifier = Modifier.weight(1.2f)
                        )
                        XSelectTrigger(
                            label = "Time",
                            valueText = DateUtils.formatTime12h(reminderTime),
                            placeholder = "Select time",
                            leadingIcon = Icons.Outlined.Schedule,
                            onClick = { showTimePicker = true },
                            modifier = Modifier.weight(0.95f)
                        )
                    }
                    val normalizedRemTime = DateUtils.normalizeTimeTo24h(reminderTime) ?: state.prefs.defaultReminderTime
                    val isPastReminder = remember(dateEpochDay, normalizedRemTime) {
                        DateUtils.toLocalTriggerMillis(dateEpochDay, normalizedRemTime) < System.currentTimeMillis()
                    }
                    if (isPastReminder && request.editReminder?.done != true) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.warningMuted)
                                .border(1.dp, colors.warning.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                                .testTag("add_reminder_past_warning"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.WarningAmber,
                                contentDescription = null,
                                tint = colors.warning,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Selected time is in the past.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.foreground,
                                modifier = Modifier.weight(1f)
                            )
                            XButton(
                                onClick = { dateEpochDay = state.todayEpochDay + 1L },
                                variant = XButtonVariant.Outline,
                                size = XButtonSize.Sm,
                                modifier = Modifier.testTag("add_reminder_shift_tomorrow")
                            ) { Text("Tomorrow") }
                        }
                    }
                    Text("Recurrence", style = MaterialTheme.typography.labelMedium, color = colors.foreground)
                    val repeats = listOf(
                        ReminderRepeat.NONE to "Once",
                        ReminderRepeat.DAILY to "Daily",
                        ReminderRepeat.WEEKLY to "Weekly",
                        ReminderRepeat.MONTHLY to "Monthly",
                        ReminderRepeat.YEARLY to "Yearly"
                    )
                    XSegmentedControl(
                        options = repeats.map { it.second },
                        selectedIndex = repeats.indexOfFirst { it.first == reminderRepeat }.coerceAtLeast(0),
                        onSelect = { idx -> reminderRepeat = repeats[idx].first },
                        scrollable = true,
                        modifier = Modifier.fillMaxWidth().testTag("reminder_recurrence_selector")
                    )
                    val (_, _, selectedDayOfMonth) = DateUtils.epochDayToYmd(dateEpochDay)
                    val recurrenceHint = when (reminderRepeat) {
                        ReminderRepeat.DAILY -> "Repeats every day at ${DateUtils.formatTime12h(reminderTime)} · repopulates automatically when completed"
                        ReminderRepeat.WEEKLY -> "Repeats every ${DateUtils.dayOfWeekFullName(dateEpochDay)} · repopulates automatically when completed"
                        ReminderRepeat.MONTHLY -> {
                            val ord = DateUtils.formatOrdinalDay(selectedDayOfMonth)
                            if (selectedDayOfMonth >= 29) {
                                "Repeats on the $ord of every month (last day in shorter months) · auto-repopulates when done"
                            } else {
                                "Repeats on the $ord of every month · auto-repopulates for next month when done"
                            }
                        }
                        ReminderRepeat.YEARLY -> "Repeats every year on ${DateUtils.formatRelativeDay(dateEpochDay).takeIf { it !in setOf("Today", "Tomorrow", "Yesterday") } ?: DateUtils.formatShortDate(dateEpochDay).substringBeforeLast(" ")} · auto-repopulates when done"
                        else -> null
                    }
                    if (recurrenceHint != null) {
                        Text(
                            text = recurrenceHint,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.mutedForeground
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Also remind 1 day before", style = MaterialTheme.typography.bodyMedium, color = colors.foreground)
                            Text("Sends an advance alert the morning before", style = MaterialTheme.typography.bodySmall, color = colors.mutedForeground)
                        }
                        XSwitch(checked = reminderDayBefore, onCheckedChange = { reminderDayBefore = it })
                    }
                    XInput(value = reminderNote, onValueChange = { reminderNote = it }, label = "Note (optional)", placeholder = "Extra details…")
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        XSeparator()
        Spacer(Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            XButton(
                onClick = onDismiss,
                variant = XButtonVariant.Outline,
                modifier = Modifier.weight(1f)
            ) { Text("Cancel") }
            XButton(
                onClick = { handleSave() },
                enabled = !isSameTransferAccount,
                modifier = Modifier.weight(1.4f).testTag("add_save_button")
            ) { Text("Save") }
        }
    }

    AddSheetPickers(
        state = state,
        desiredCategoryKind = desiredCategoryKind,
        accountId = accountId,
        toAccountId = toAccountId,
        selectedCategoryId = currentCategory?.id,
        personId = personId,
        dateEpochDay = dateEpochDay,
        reminderTime = reminderTime,
        showAccountPicker = showAccountPicker,
        showToAccountPicker = showToAccountPicker,
        showCategoryPicker = showCategoryPicker,
        showPersonPicker = showPersonPicker,
        showDatePicker = showDatePicker,
        showTimePicker = showTimePicker,
        onAccountSelected = { accountId = it; accountError = null },
        onToAccountSelected = { toAccountId = it; accountError = null },
        onCategorySelected = { categoryId = it },
        onPersonSelected = { personId = it; personError = null },
        onDateSelected = { dateEpochDay = it },
        onTimeSelected = { reminderTime = it },
        onCreateCategoryQuick = onCreateCategoryQuick,
        onCreatePersonQuick = onCreatePersonQuick,
        onDismissAccountPicker = { showAccountPicker = false },
        onDismissToAccountPicker = { showToAccountPicker = false },
        onDismissCategoryPicker = { showCategoryPicker = false },
        onDismissPersonPicker = { showPersonPicker = false },
        onDismissDatePicker = { showDatePicker = false },
        onDismissTimePicker = { showTimePicker = false }
    )
}

@Composable
private fun QuickAmountHelpersRow(
    amountText: String,
    onAmountChange: (String) -> Unit
) {
    val colors = XTheme.colors
    val haptics = LocalHapticFeedback.current
    val addDeltas = listOf("+100" to 100L, "+500" to 500L, "+1k" to 1000L)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        addDeltas.forEach { (label, deltaRupees) ->
            QuickAmountPill(
                label = label,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    val curPaise = MoneyUtils.parseHinglishAmountToPaise(amountText) ?: 0L
                    onAmountChange(MoneyUtils.formatRupeesPlain(curPaise + deltaRupees * 100L))
                }
            )
        }
        QuickAmountPill(
            label = "k",
            onClick = {
                val trimmed = amountText.trim()
                if (trimmed.isNotEmpty() && trimmed.last().isDigit()) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onAmountChange("${trimmed}k")
                }
            }
        )
        QuickAmountPill(
            label = "L",
            onClick = {
                val trimmed = amountText.trim()
                if (trimmed.isNotEmpty() && trimmed.last().isDigit()) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onAmountChange("$trimmed lakh")
                }
            }
        )
    }
}

@Composable
private fun QuickAmountPill(
    label: String,
    onClick: () -> Unit
) {
    val colors = XTheme.colors
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .defaultMinSize(minWidth = 44.dp, minHeight = 32.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(colors.secondary.copy(alpha = 0.72f))
                .border(1.dp, colors.border, RoundedCornerShape(999.dp))
                .padding(horizontal = 12.dp, vertical = 5.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold).merge(TabularNumberStyle),
                color = colors.foreground,
                maxLines = 1
            )
        }
    }
}

