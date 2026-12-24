package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.local.AccountEntity
import com.example.data.local.AccountType
import com.example.data.local.CategoryEntity
import com.example.data.local.CategoryKind
import com.example.data.local.RecurringRuleEntity
import com.example.data.prefs.AiModelTier
import com.example.domain.export.BackupPreview
import com.example.domain.util.DateUtils
import com.example.domain.util.MoneyUtils
import com.example.ui.XTrackUiState
import com.example.ui.components.XButton
import com.example.ui.components.XButtonSize
import com.example.ui.components.XButtonVariant
import com.example.ui.components.XChip
import com.example.ui.components.XDatePickerSheet
import com.example.ui.components.XDialog
import com.example.ui.components.XInput
import com.example.ui.components.XSegmentedControl
import com.example.ui.components.XSeparator
import com.example.ui.components.XSheet
import com.example.ui.components.XSwitch
import com.example.ui.components.XTimePickerSheet
import com.example.ui.theme.XTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsSheetsHost(
    state: XTrackUiState,
    pendingImportJson: String?,
    pendingImportPreview: BackupPreview?,
    confirmReplaceAll: Boolean,
    onConfirmReplaceAllChange: (Boolean) -> Unit,
    onDismissPendingImport: () -> Unit,
    onImportJson: (String, Boolean, String?) -> Unit,
    showExportPassphraseSheet: Boolean = false,
    onDismissExportPassphraseSheet: () -> Unit = {},
    onConfirmPassphraseExport: (String) -> Unit = {},
    showMonthlyIncomeSheet: Boolean = false,
    onDismissMonthlyIncomeSheet: () -> Unit = {},
    onSaveMonthlyIncomeHintPaise: (Long) -> Unit = {},
    showAccountsSheet: Boolean,
    onDismissAccountsSheet: () -> Unit,
    onSaveAccount: (AccountEntity) -> Unit,
    onArchiveOrDeleteAccount: (AccountEntity) -> Unit,
    showCategoriesSheet: Boolean,
    onDismissCategoriesSheet: () -> Unit,
    onSaveCategory: (CategoryEntity) -> Unit,
    onDeleteCategory: (CategoryEntity, Long?) -> Unit,
    showRecurringSheet: Boolean,
    onDismissRecurringSheet: () -> Unit,
    onToggleRecurringRule: (RecurringRuleEntity) -> Unit,
    onDeleteRecurringRule: (Long) -> Unit,
    showApiKeySheet: Boolean,
    onDismissApiKeySheet: () -> Unit,
    onSetCustomGeminiApiKey: (String) -> Unit,
    onTestGeminiApiKey: (String) -> Unit,
    onClearApiKeyTestResult: () -> Unit,
    showAiModelSheet: Boolean,
    onDismissAiModelSheet: () -> Unit,
    onSetAiModelTier: (AiModelTier) -> Unit,
    onSetCustomAiModelId: (String) -> Unit,
    showDefaultTimePicker: Boolean,
    onDismissDefaultTimePicker: () -> Unit,
    onSetReminderTime: (String) -> Unit
) {
    val colors = XTheme.colors
    var importPassphrase by rememberSaveable(pendingImportJson.hashCode()) { mutableStateOf("") }
    var showImportPass by rememberSaveable { mutableStateOf(false) }

    pendingImportJson?.let { raw ->
        val preview = pendingImportPreview
        val needsPassphrase = preview?.hasEncryptedRewardCodes == true
        val canSubmitImport = !needsPassphrase || importPassphrase.isNotEmpty()
        val summaryParts = remember(preview) {
            if (preview == null) emptyList()
            else buildList {
                if (preview.transactionsCount > 0) add("${preview.transactionsCount} transactions")
                if (preview.ledgerEntriesCount > 0) add("${preview.ledgerEntriesCount} ledger entries")
                if (preview.peopleCount > 0) add("${preview.peopleCount} people")
                if (preview.accountsCount > 0) add("${preview.accountsCount} accounts")
                if (preview.remindersCount > 0) add("${preview.remindersCount} reminders")
                if (preview.todosCount > 0) add("${preview.todosCount} to-dos")
                if (preview.buyItemsCount > 0) add("${preview.buyItemsCount} buy items")
                if (preview.budgetsCount > 0) add("${preview.budgetsCount} budgets")
                if (preview.recurringRulesCount > 0) add("${preview.recurringRulesCount} recurring rules")
                if (preview.inboxItemsCount > 0) add("${preview.inboxItemsCount} inbox items")
                if (preview.rewardAccountsCount > 0) add("${preview.rewardAccountsCount} reward accounts")
                if (preview.rewardCardsCount > 0) add("${preview.rewardCardsCount} reward cards")
                if (preview.rewardOffersCount > 0) add("${preview.rewardOffersCount} reward offers")
                if (preview.rewardRedemptionsCount > 0) add("${preview.rewardRedemptionsCount} redemptions")
                if (preview.rewardCodesCount > 0) add("${preview.rewardCodesCount} reward codes (re-encrypted)")
            }
        }
        val exportedSubtitle = preview?.exportedAtMillis?.let {
            "Backup saved ${DateUtils.formatDateTimeMillis(it)}"
        } ?: "Choose Restore exact backup to view everything identically to this file."

        XSheet(
            onDismiss = onDismissPendingImport,
            title = "Import JSON backup",
            subtitle = exportedSubtitle,
            scrollable = true
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (summaryParts.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.muted.copy(alpha = 0.55f))
                            .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Found in backup",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.foreground
                        )
                        Text(
                            text = summaryParts.joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.mutedForeground
                        )
                    }
                }
                if (needsPassphrase) {
                    XInput(
                        value = importPassphrase,
                        onValueChange = { importPassphrase = it },
                        label = "Reward codes passphrase",
                        placeholder = "Enter backup passphrase",
                        helperText = "Required to decrypt ${preview?.rewardCodesCount ?: 0} reward voucher codes",
                        visualTransformation = if (showImportPass) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingContent = {
                            IconButton(
                                onClick = { showImportPass = !showImportPass },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = if (showImportPass) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    contentDescription = if (showImportPass) "Hide passphrase" else "Show passphrase",
                                    tint = colors.mutedForeground,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        },
                        modifier = Modifier.testTag("import_backup_passphrase_input")
                    )
                }
                XButton(
                    onClick = { onConfirmReplaceAllChange(true) },
                    enabled = canSubmitImport,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("import_replace_all_button")
                ) { Text("Restore exact backup (Replace all)") }
                XButton(
                    onClick = {
                        val pass = importPassphrase.takeIf { it.isNotEmpty() }
                        onImportJson(raw, false, pass)
                        onDismissPendingImport()
                    },
                    enabled = canSubmitImport,
                    variant = XButtonVariant.Outline,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("import_merge_button")
                ) { Text("Merge with existing data") }
            }
        }
    }

    if (confirmReplaceAll && pendingImportJson != null) {
        val raw = pendingImportJson
        val pass = importPassphrase.takeIf { it.isNotEmpty() }
        XDialog(
            title = "Restore exact backup?",
            description = "Every local transaction, ledger entry, person, account, reminder, reward, and plan item will be replaced so the app matches this backup exactly.",
            confirmLabel = "Restore backup",
            destructive = true,
            onConfirm = {
                onConfirmReplaceAllChange(false)
                onDismissPendingImport()
                onImportJson(raw, true, pass)
            },
            onDismiss = { onConfirmReplaceAllChange(false) }
        )
    }

    if (showExportPassphraseSheet) {
        var pass by rememberSaveable { mutableStateOf("") }
        var confirmPass by rememberSaveable { mutableStateOf("") }
        var showPass by rememberSaveable { mutableStateOf(false) }
        val mismatch = confirmPass.isNotEmpty() && pass != confirmPass
        val tooShort = pass.isNotEmpty() && pass.length < 4
        XSheet(
            onDismiss = onDismissExportPassphraseSheet,
            title = "Encrypt reward codes",
            subtitle = "Set a passphrase to AES-256-GCM encrypt reward voucher codes inside your JSON backup.",
            scrollable = true
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                XInput(
                    value = pass,
                    onValueChange = { pass = it },
                    label = "Backup passphrase",
                    placeholder = "At least 4 characters",
                    errorText = if (tooShort) "Use at least 4 characters" else null,
                    visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingContent = {
                        IconButton(
                            onClick = { showPass = !showPass },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = if (showPass) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = if (showPass) "Hide passphrase" else "Show passphrase",
                                tint = colors.mutedForeground,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    },
                    modifier = Modifier.testTag("export_passphrase_input")
                )
                XInput(
                    value = confirmPass,
                    onValueChange = { confirmPass = it },
                    label = "Confirm passphrase",
                    placeholder = "Re-enter passphrase",
                    errorText = if (mismatch) "Passphrases do not match" else null,
                    visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                    modifier = Modifier.testTag("export_passphrase_confirm_input")
                )
                XButton(
                    onClick = { onConfirmPassphraseExport(pass) },
                    enabled = pass.length >= 4 && pass == confirmPass,
                    modifier = Modifier.fillMaxWidth().testTag("export_passphrase_submit")
                ) { Text("Encrypt & share JSON") }
            }
        }
    }

    if (showMonthlyIncomeSheet) {
        var incomeDraft by rememberSaveable(state.prefs.monthlyIncomeHintPaise) {
            mutableStateOf(
                state.prefs.monthlyIncomeHintPaise.takeIf { it > 0L }?.let { MoneyUtils.formatRupeesPlain(it) }.orEmpty()
            )
        }
        val parsed = MoneyUtils.parseHinglishAmountToPaise(incomeDraft)
        XSheet(
            onDismiss = onDismissMonthlyIncomeSheet,
            title = "Monthly income hint",
            subtitle = "Used offline to estimate work-hours for Cooling-Off purchase pauses.",
            scrollable = true
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                XInput(
                    value = incomeDraft,
                    onValueChange = { incomeDraft = it },
                    label = "Monthly take-home (₹)",
                    placeholder = "e.g. 85000 or 1.2 lakh",
                    helperText = parsed?.let { "= ${MoneyUtils.formatInr(it)} / month" },
                    modifier = Modifier.testTag("settings_monthly_income_input")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    if (state.prefs.monthlyIncomeHintPaise > 0L) {
                        XButton(
                            onClick = { onSaveMonthlyIncomeHintPaise(0L) },
                            variant = XButtonVariant.Outline,
                            modifier = Modifier.weight(1f)
                        ) { Text("Clear") }
                    }
                    XButton(
                        onClick = { onSaveMonthlyIncomeHintPaise(parsed ?: 0L) },
                        enabled = incomeDraft.isBlank() || (parsed != null && parsed > 0L),
                        modifier = Modifier.weight(1.4f).testTag("settings_monthly_income_save")
                    ) { Text("Save") }
                }
            }
        }
    }

    if (showAccountsSheet) {
        var accSheetTab by rememberSaveable { mutableIntStateOf(if (state.accounts.isEmpty()) 1 else 0) }
        var newAccName by rememberSaveable { mutableStateOf("") }
        var newAccType by rememberSaveable { mutableIntStateOf(0) }
        var newAccLast4 by rememberSaveable { mutableStateOf("") }
        var newCcLimit by rememberSaveable { mutableStateOf("") }
        var newCcStmt by rememberSaveable { mutableStateOf("") }
        var newCcDue by rememberSaveable { mutableStateOf("") }
        val isNewCard = AccountType.all[newAccType] == AccountType.CREDIT_CARD
        XSheet(
            onDismiss = onDismissAccountsSheet,
            title = "Manage accounts",
            scrollable = true
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                XSegmentedControl(
                    options = listOf("Existing (${state.accounts.size})", "Add new"),
                    selectedIndex = accSheetTab,
                    onSelect = { accSheetTab = it }
                )
                if (accSheetTab == 0) {
                    if (state.accounts.isEmpty()) {
                        Text(
                            text = "No accounts yet. Tap Add new to create one.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.mutedForeground
                        )
                    } else {
                        state.accounts.forEachIndexed { idx, acc ->
                            if (idx > 0) XSeparator()
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(
                                        text = acc.name + if (acc.archived) " (Archived)" else "",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.foreground
                                    )
                                    val meta = buildList {
                                        add(acc.type.replace("_", " "))
                                        acc.last4?.let { add("••$it") }
                                        if (acc.type == AccountType.CREDIT_CARD && acc.dueDay != null) {
                                            add("Due ${DateUtils.formatOrdinalDay(acc.dueDay)}")
                                        }
                                    }.joinToString(" · ")
                                    Text(meta, style = MaterialTheme.typography.bodySmall, color = colors.mutedForeground)
                                }
                                XButton(
                                    onClick = { onArchiveOrDeleteAccount(acc) },
                                    variant = XButtonVariant.Outline,
                                    size = XButtonSize.Sm
                                ) { Text(if (acc.archived) "Restore" else "Archive / Delete") }
                            }
                        }
                    }
                    XButton(
                        onClick = { accSheetTab = 1 },
                        variant = XButtonVariant.Outline,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Add new account") }
                } else {
                    XInput(
                        value = newAccName,
                        onValueChange = { newAccName = it },
                        label = "Account name",
                        placeholder = "e.g. HDFC Bank, ICICI Card"
                    )
                    XSegmentedControl(listOf("Bank", "Cash", "UPI", "Card"), newAccType, { newAccType = it })
                    XInput(
                        value = newAccLast4,
                        onValueChange = { newAccLast4 = it.filter { ch -> ch.isDigit() }.take(4) },
                        label = "Account / Card last 4 digits (optional, for SMS matching)",
                        placeholder = "e.g. 4821"
                    )
                    if (isNewCard) {
                        XInput(
                            value = newCcLimit,
                            onValueChange = { newCcLimit = it },
                            label = "Credit limit (INR, optional)",
                            placeholder = "e.g. 1,50,000"
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            XInput(
                                value = newCcStmt,
                                onValueChange = { newCcStmt = it.filter { ch -> ch.isDigit() }.take(2) },
                                label = "Stmt day",
                                placeholder = "1–31",
                                modifier = Modifier.weight(1f)
                            )
                            XInput(
                                value = newCcDue,
                                onValueChange = { newCcDue = it.filter { ch -> ch.isDigit() }.take(2) },
                                label = "Due day",
                                placeholder = "1–31",
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    XButton(
                        onClick = {
                            if (newAccName.isNotBlank()) {
                                val type = AccountType.all[newAccType]
                                onSaveAccount(
                                    AccountEntity(
                                        name = newAccName.trim(),
                                        type = type,
                                        creditLimitPaise = if (type == AccountType.CREDIT_CARD) MoneyUtils.parseHinglishAmountToPaise(newCcLimit)?.takeIf { it > 0L } else null,
                                        statementDay = if (type == AccountType.CREDIT_CARD) newCcStmt.toIntOrNull()?.takeIf { it in 1..31 } else null,
                                        dueDay = if (type == AccountType.CREDIT_CARD) newCcDue.toIntOrNull()?.takeIf { it in 1..31 } else null,
                                        last4 = newAccLast4.takeIf { it.length == 4 }
                                    )
                                )
                                newAccName = ""
                                newAccLast4 = ""
                                newCcLimit = ""
                                newCcStmt = ""
                                newCcDue = ""
                                accSheetTab = 0
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Add account") }
                }
            }
        }
    }

    if (showCategoriesSheet) {
        var newCatName by rememberSaveable { mutableStateOf("") }
        var newCatKindIdx by rememberSaveable { mutableIntStateOf(0) }
        XSheet(onDismiss = onDismissCategoriesSheet, title = "Manage categories", scrollable = true) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                XInput(value = newCatName, onValueChange = { newCatName = it }, label = "Add category", placeholder = "e.g. Construction, Pets")
                XSegmentedControl(listOf("Expense", "Income"), newCatKindIdx, { newCatKindIdx = it })
                XButton(
                    onClick = {
                        if (newCatName.isNotBlank()) {
                            onSaveCategory(
                                CategoryEntity(
                                    name = newCatName.trim(),
                                    icon = "other",
                                    colorHex = "#52525B",
                                    kind = if (newCatKindIdx == 0) CategoryKind.EXPENSE else CategoryKind.INCOME
                                )
                            )
                            newCatName = ""
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Add category") }
                XSeparator()
                state.categories.take(12).forEach { cat ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("${cat.name} (${cat.kind.lowercase()})", style = MaterialTheme.typography.bodySmall, color = colors.foreground)
                        if (!cat.isDefault) {
                            val fallbackOther = state.categories.firstOrNull { it.kind == cat.kind && it.name.contains("Other", true) }?.id
                            IconButton(onClick = { onDeleteCategory(cat, fallbackOther) }, modifier = Modifier.size(48.dp)) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete category", tint = colors.mutedForeground, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showRecurringSheet) {
        XSheet(onDismiss = onDismissRecurringSheet, title = "Recurring rules", scrollable = true) {
            if (state.recurringRules.isEmpty()) {
                Text(
                    "No recurring rules yet. Say \"rent 5500 auto debit hua\" to create one — due payments appear in Inbox for confirmation.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.mutedForeground
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.recurringRules.forEach { rule ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(rule.title, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = colors.foreground)
                                Text(
                                    "${MoneyUtils.formatInr(rule.amountPaise)} · ${rule.frequency.lowercase()} · Next ${DateUtils.formatShortDate(rule.nextDueEpochDay)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.mutedForeground
                                )
                            }
                            XSwitch(checked = rule.active, onCheckedChange = { onToggleRecurringRule(rule) })
                            IconButton(onClick = { onDeleteRecurringRule(rule.id) }, modifier = Modifier.size(48.dp)) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete rule", tint = colors.mutedForeground)
                            }
                        }
                        XSeparator()
                    }
                }
            }
        }
    }

    if (showApiKeySheet) {
        val hasSavedKey = state.prefs.hasCustomGeminiApiKey
        val savedMask = state.prefs.customGeminiApiKeyMask
        var keyDraft by rememberSaveable(showApiKeySheet) { mutableStateOf("") }
        var showKeyPlain by rememberSaveable { mutableStateOf(false) }

        val focusManager = LocalFocusManager.current
        XSheet(
            onDismiss = {
                onDismissApiKeySheet()
                onClearApiKeyTestResult()
            },
            title = "Gemini API key",
            subtitle = "Optional. Encrypted with Android Keystore AES-256-GCM and excluded from all backups.",
            scrollable = true
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (hasSavedKey) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.successMuted)
                            .border(1.dp, colors.success.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = null,
                            tint = colors.success,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Key encrypted in Android Keystore ($savedMask)",
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            color = colors.foreground
                        )
                    }
                }
                XInput(
                    value = if (showKeyPlain || keyDraft.isEmpty()) keyDraft else "•".repeat(keyDraft.length.coerceAtMost(32)),
                    onValueChange = { typed ->
                        if (showKeyPlain || keyDraft.isEmpty()) {
                            keyDraft = typed
                        } else {
                            showKeyPlain = true
                            keyDraft = typed.replace("•", "")
                        }
                    },
                    label = if (hasSavedKey) "Replace Gemini API key" else "Your Gemini API key",
                    placeholder = if (hasSavedKey) "Paste new key to replace ($savedMask)" else "Paste key from Google AI Studio (AIza…)",
                    trailingContent = {
                        IconButton(
                            onClick = { showKeyPlain = !showKeyPlain },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = if (showKeyPlain) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = if (showKeyPlain) "Hide API key" else "Show API key",
                                tint = colors.mutedForeground,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                    modifier = Modifier.testTag("settings_gemini_api_key_input")
                )

                state.apiKeyTestResult?.let { testRes ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (testRes.success) colors.successMuted else colors.destructiveMuted)
                            .border(
                                1.dp,
                                if (testRes.success) colors.success.copy(alpha = 0.45f) else colors.destructive.copy(alpha = 0.45f),
                                RoundedCornerShape(8.dp)
                            )
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (testRes.success) Icons.Outlined.Check else Icons.Outlined.Info,
                            contentDescription = null,
                            tint = if (testRes.success) colors.success else colors.destructive,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = testRes.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.foreground
                        )
                    }
                }

                XButton(
                    onClick = { onTestGeminiApiKey(keyDraft.trim()) },
                    enabled = !state.isTestingApiKey,
                    variant = XButtonVariant.Outline,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_gemini_api_key_test")
                ) {
                    if (state.isTestingApiKey) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = colors.foreground
                        )
                        Text("Testing connection…")
                    } else {
                        Text(
                            when {
                                keyDraft.isNotBlank() -> "Test pasted key"
                                hasSavedKey -> "Test saved key"
                                else -> "Test built-in AI"
                            }
                        )
                    }
                }

                XButton(
                    onClick = {
                        val trimmed = keyDraft.trim()
                        if (trimmed.isNotBlank()) {
                            onSetCustomGeminiApiKey(trimmed)
                        } else if (!hasSavedKey) {
                            onSetCustomGeminiApiKey("")
                        }
                        onDismissApiKeySheet()
                        onClearApiKeyTestResult()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_gemini_api_key_save")
                ) {
                    Text(
                        when {
                            keyDraft.isNotBlank() -> "Encrypt & save API key"
                            hasSavedKey -> "Keep existing key"
                            else -> "Use built-in AI"
                        }
                    )
                }
                if (hasSavedKey) {
                    XButton(
                        onClick = {
                            onSetCustomGeminiApiKey("")
                            onDismissApiKeySheet()
                            onClearApiKeyTestResult()
                        },
                        variant = XButtonVariant.Outline,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_gemini_api_key_clear")
                    ) {
                        Text("Remove key & use built-in AI")
                    }
                }
            }
        }
    }

    if (showAiModelSheet) {
        var customDraft by rememberSaveable(showAiModelSheet, state.prefs.customAiModelId) {
            mutableStateOf(state.prefs.customAiModelId)
        }
        XSheet(
            onDismiss = onDismissAiModelSheet,
            title = "AI model",
            subtitle = "Choose speed vs reasoning depth. Automatic fallback activates if a model hits quota or timeout.",
            scrollable = true
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AiModelTier.entries.forEach { tier ->
                    val selected = state.prefs.aiModelTier == tier
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (selected) colors.primary.copy(alpha = 0.14f)
                                else colors.secondary.copy(alpha = 0.55f)
                            )
                            .border(
                                width = 1.dp,
                                color = if (selected) colors.primary else colors.border,
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable {
                                onSetAiModelTier(tier)
                                if (tier != AiModelTier.CUSTOM) {
                                    onDismissAiModelSheet()
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .testTag("settings_ai_model_${tier.name.lowercase()}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = tier.label,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.foreground
                            )
                            Text(
                                text = tier.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.mutedForeground
                            )
                        }
                        if (selected) {
                            Icon(
                                imageVector = Icons.Outlined.Check,
                                contentDescription = "Selected",
                                tint = colors.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
                if (state.prefs.aiModelTier == AiModelTier.CUSTOM) {
                    Spacer(Modifier.height(4.dp))
                    XInput(
                        value = customDraft,
                        onValueChange = { customDraft = it },
                        label = "Gemini model ID",
                        placeholder = "e.g. gemini-3.5-flash-lite",
                        modifier = Modifier.testTag("settings_custom_ai_model_input")
                    )
                    XButton(
                        onClick = {
                            onSetCustomAiModelId(customDraft.trim())
                            onDismissAiModelSheet()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_custom_ai_model_save")
                    ) {
                        Text("Save custom model")
                    }
                }
            }
        }
    }

    if (showDefaultTimePicker) {
        XTimePickerSheet(
            title = "Default reminder time",
            initialTime24h = state.prefs.defaultReminderTime,
            onSelect = onSetReminderTime,
            onDismiss = onDismissDefaultTimePicker
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportExcelSheet(
    todayEpochDay: Long = DateUtils.todayEpochDay(),
    isExporting: Boolean,
    onExport: (Long?, Long?) -> Unit,
    onDismiss: () -> Unit
) {
    var presetIdx by rememberSaveable { mutableIntStateOf(0) } // 0=This month, 1=Last month, 2=This year, 3=All, 4=Custom
    var customStart by rememberSaveable(todayEpochDay) { mutableLongStateOf(DateUtils.startOfMonth(todayEpochDay)) }
    var customEnd by rememberSaveable(todayEpochDay) { mutableLongStateOf(todayEpochDay) }
    var pickStart by rememberSaveable { mutableStateOf(false) }
    var pickEnd by rememberSaveable { mutableStateOf(false) }

    val presets = listOf("This month", "Last month", "This year", "All time", "Custom")

    XSheet(
        onDismiss = onDismiss,
        title = "Export Excel (.xlsx)",
        subtitle = "Includes Expenses (with line items), Income, Transfers, Ledger, People balances, Buy, To-do, Reminders, Monthly summary, Rewards Status & Reward History.",
        scrollable = true
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            XSegmentedControl(
                options = presets,
                selectedIndex = presetIdx,
                onSelect = { presetIdx = it },
                scrollable = true
            )
            if (presetIdx == 4) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    XChip("From: ${DateUtils.formatShortDate(customStart)}", onClick = { pickStart = true })
                    XChip("To: ${DateUtils.formatShortDate(customEnd)}", onClick = { pickEnd = true })
                }
            }
            XButton(
                onClick = {
                    val (s, e) = when (presetIdx) {
                        0 -> DateUtils.startOfMonth(todayEpochDay) to DateUtils.endOfMonth(todayEpochDay)
                        1 -> {
                            val prev = DateUtils.addMonths(todayEpochDay, -1)
                            DateUtils.startOfMonth(prev) to DateUtils.endOfMonth(prev)
                        }
                        2 -> DateUtils.startOfYear(todayEpochDay) to DateUtils.endOfYear(todayEpochDay)
                        3 -> null to null
                        else -> minOf(customStart, customEnd) to maxOf(customStart, customEnd)
                    }
                    onExport(s, e)
                },
                enabled = !isExporting,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (isExporting) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = XTheme.colors.primaryForeground)
                    Text("Generating workbook…")
                } else {
                    Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("Generate & Share .xlsx")
                }
            }
        }
    }

    if (pickStart) {
        XDatePickerSheet(title = "Start date", initialEpochDay = customStart, onSelect = { customStart = it }, onDismiss = { pickStart = false })
    }
    if (pickEnd) {
        XDatePickerSheet(title = "End date", initialEpochDay = customEnd, onSelect = { customEnd = it }, onDismiss = { pickEnd = false })
    }
}
