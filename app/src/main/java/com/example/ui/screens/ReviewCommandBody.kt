package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ai.CommandType
import com.example.ai.ProposedCommand
import com.example.data.local.BuyDueType
import com.example.data.local.BuyItemEntity
import com.example.data.local.LedgerEntryEntity
import com.example.data.local.PersonEntity
import com.example.data.local.RecurringFrequency
import com.example.data.local.ReminderRepeat
import com.example.data.local.TransactionEntity
import com.example.domain.AutoOffsetCandidate
import com.example.domain.SmartInsightsEngine
import com.example.domain.util.DateUtils
import com.example.domain.util.MoneyUtils
import com.example.ui.components.XBadge
import com.example.ui.components.XBadgeVariant
import com.example.ui.components.XButton
import com.example.ui.components.XButtonSize
import com.example.ui.components.XButtonVariant
import com.example.ui.components.XChip
import com.example.ui.theme.TabularNumberStyle
import com.example.ui.theme.XTheme

@Composable
internal fun ReviewEditLastBody(
    cmd: ProposedCommand,
    latestTransaction: TransactionEntity?,
    emptyRequired: List<String>,
    focusedField: String?,
    focusRequester: FocusRequester,
    onEditValueChange: (String) -> Unit,
    onPickEditField: () -> Unit
) {
    val colors = XTheme.colors
    if (latestTransaction == null) {
        Text(
            "No recent transaction found to edit.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.destructive
        )
        return
    }
    val isDelete = cmd.editField.equals("delete", ignoreCase = true)
    val beforeVal = when (cmd.editField?.lowercase()) {
        "amount" -> MoneyUtils.formatInr(latestTransaction.amountPaise)
        "note" -> latestTransaction.note ?: "(empty)"
        "date" -> DateUtils.formatShortDate(latestTransaction.dateEpochDay)
        "delete" -> "${MoneyUtils.formatInr(latestTransaction.amountPaise)} · ${latestTransaction.note ?: latestTransaction.type}"
        else -> latestTransaction.note ?: MoneyUtils.formatInr(latestTransaction.amountPaise)
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ReviewFieldPill(
            label = "Field",
            value = cmd.editField?.replaceFirstChar { it.uppercase() },
            missing = "edit_field" in emptyRequired,
            isFirstMissing = focusedField == "edit_field",
            focusRequester = focusRequester,
            onClick = onPickEditField,
            modifier = Modifier.weight(1f)
        )
        if (!isDelete) {
            ReviewInlineTextField(
                label = "New value",
                value = cmd.editNewValue.orEmpty(),
                onValueChange = onEditValueChange,
                placeholder = "Enter value",
                missing = "edit_value" in emptyRequired,
                isFirstMissing = focusedField == "edit_value",
                focusRequester = focusRequester,
                modifier = Modifier.weight(1.4f)
            )
        }
    }
    Spacer(Modifier.height(8.dp))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(colors.muted)
            .padding(10.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = if (isDelete) "Will delete: $beforeVal" else "Before: $beforeVal",
            style = MaterialTheme.typography.bodySmall,
            color = colors.mutedForeground
        )
        if (!isDelete && !cmd.editNewValue.isNullOrBlank()) {
            Text(
                text = "After: ${cmd.editNewValue}",
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                color = colors.foreground
            )
        }
    }
}

@Composable
internal fun ReviewPlanAndRewardBody(
    cmd: ProposedCommand,
    emptyRequired: List<String>,
    focusedField: String?,
    focusRequester: FocusRequester,
    onAmountChange: (Long?) -> Unit,
    onTitleChange: (String) -> Unit,
    onNoteChange: (String) -> Unit,
    onRewardCodeChange: (String) -> Unit,
    onPickAccount: (Boolean) -> Unit,
    onPickCategory: () -> Unit,
    onPickDate: () -> Unit,
    onPickDueType: () -> Unit,
    onPickFrequency: () -> Unit,
    onPickRepeat: () -> Unit,
    onPickTime: () -> Unit,
    onPickRewardOffer: () -> Unit,
    onPickRewardExpiry: () -> Unit
) {
    when (cmd.type) {
        CommandType.BUY_ITEM -> {
            ReviewInlineTextField(
                label = "Item to buy",
                value = cmd.title.orEmpty(),
                onValueChange = onTitleChange,
                placeholder = "What to buy",
                missing = "title" in emptyRequired,
                isFirstMissing = focusedField == "title",
                focusRequester = focusRequester,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val dueLabel = when (cmd.dueType) {
                    BuyDueType.TODAY -> "Today"
                    BuyDueType.WEEK -> "This week"
                    BuyDueType.MONTH -> "This month"
                    BuyDueType.DATE -> cmd.dateEpochDay?.let { DateUtils.formatRelativeDay(it) } ?: "Pick date"
                    BuyDueType.NONE -> "No deadline"
                    else -> null
                }
                ReviewFieldPill(
                    label = "Due",
                    value = dueLabel,
                    emptyPlaceholder = "Not set",
                    missing = false,
                    isFirstMissing = false,
                    focusRequester = focusRequester,
                    onClick = onPickDueType,
                    modifier = Modifier.weight(1f)
                )
                if (cmd.dueType == BuyDueType.DATE) {
                    ReviewFieldPill(
                        label = "Date",
                        value = cmd.dateEpochDay?.let { DateUtils.formatRelativeDay(it) },
                        emptyPlaceholder = "Pick date",
                        missing = "date" in emptyRequired,
                        isFirstMissing = focusedField == "date",
                        focusRequester = focusRequester,
                        onClick = onPickDate,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            ReviewInlineTextField(
                label = "Note",
                value = cmd.note.orEmpty(),
                onValueChange = onNoteChange,
                placeholder = "Optional note",
                missing = false,
                isFirstMissing = false,
                focusRequester = focusRequester,
                modifier = Modifier.fillMaxWidth()
            )
        }

        CommandType.TODO -> {
            ReviewInlineTextField(
                label = "Task",
                value = cmd.title.orEmpty(),
                onValueChange = onTitleChange,
                placeholder = "What to do",
                missing = "title" in emptyRequired,
                isFirstMissing = focusedField == "title",
                focusRequester = focusRequester,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ReviewFieldPill(
                    label = "Due date",
                    value = cmd.dateEpochDay?.let { DateUtils.formatRelativeDay(it) },
                    emptyPlaceholder = "No due date",
                    missing = "date" in emptyRequired,
                    isFirstMissing = focusedField == "date",
                    focusRequester = focusRequester,
                    onClick = onPickDate,
                    modifier = Modifier.weight(1f)
                )
                ReviewInlineTextField(
                    label = "Note",
                    value = cmd.note.orEmpty(),
                    onValueChange = onNoteChange,
                    placeholder = "Optional note",
                    missing = false,
                    isFirstMissing = false,
                    focusRequester = focusRequester,
                    modifier = Modifier.weight(1.3f)
                )
            }
        }

        CommandType.REMINDER -> {
            ReviewInlineTextField(
                label = "Reminder",
                value = cmd.title.orEmpty(),
                onValueChange = onTitleChange,
                placeholder = "What to remember",
                missing = "title" in emptyRequired,
                isFirstMissing = focusedField == "title",
                focusRequester = focusRequester,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val dateDisplay = cmd.dateEpochDay?.let { d ->
                    val rel = DateUtils.formatRelativeDay(d)
                    if (rel in setOf("Today", "Tomorrow", "Yesterday")) rel else DateUtils.formatShortDate(d)
                }
                ReviewFieldPill(
                    label = "Date",
                    value = dateDisplay,
                    missing = "date" in emptyRequired,
                    isFirstMissing = focusedField == "date",
                    focusRequester = focusRequester,
                    onClick = onPickDate,
                    modifier = Modifier.weight(1f)
                )
                ReviewFieldPill(
                    label = "Time",
                    value = cmd.timeOfDay?.let { DateUtils.formatTime12h(it) },
                    emptyPlaceholder = "Default",
                    missing = "time" in emptyRequired,
                    isFirstMissing = focusedField == "time",
                    focusRequester = focusRequester,
                    onClick = onPickTime,
                    modifier = Modifier.weight(0.9f)
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val anchorDay = cmd.dayOfPeriod?.takeIf { it in 1..31 }
                    ?: cmd.dateEpochDay?.let { DateUtils.epochDayToYmd(it).third }
                val repeatLabel = when (cmd.repeat) {
                    ReminderRepeat.DAILY -> "Daily"
                    ReminderRepeat.WEEKLY -> cmd.dateEpochDay?.let { "Weekly · ${DateUtils.dayOfWeekShortName(it)}" } ?: "Weekly"
                    ReminderRepeat.MONTHLY -> anchorDay?.let { "Monthly · ${DateUtils.formatOrdinalDay(it)}" } ?: "Monthly"
                    ReminderRepeat.YEARLY -> "Yearly"
                    ReminderRepeat.NONE -> "Once"
                    else -> null
                }
                ReviewFieldPill(
                    label = "Repeat",
                    value = repeatLabel,
                    emptyPlaceholder = "Once",
                    missing = false,
                    isFirstMissing = false,
                    focusRequester = focusRequester,
                    onClick = onPickRepeat,
                    modifier = Modifier.weight(1f)
                )
                ReviewInlineTextField(
                    label = "Note",
                    value = cmd.note.orEmpty(),
                    onValueChange = onNoteChange,
                    placeholder = "Optional note",
                    missing = false,
                    isFirstMissing = false,
                    focusRequester = focusRequester,
                    modifier = Modifier.weight(1.2f)
                )
            }
        }

        CommandType.RECURRING -> {
            ReviewInlineTextField(
                label = "Title",
                value = cmd.title.orEmpty(),
                onValueChange = onTitleChange,
                placeholder = "e.g. House rent, Netflix",
                missing = "title" in emptyRequired,
                isFirstMissing = focusedField == "title",
                focusRequester = focusRequester,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ReviewInlineAmountField(
                    localId = cmd.localId,
                    amountPaise = cmd.amountPaise,
                    isCredit = false,
                    missing = "amount" in emptyRequired,
                    isFirstMissing = focusedField == "amount",
                    focusRequester = focusRequester,
                    onAmountChange = onAmountChange,
                    modifier = Modifier.weight(1.1f)
                )
                val freqLabel = when (cmd.frequency) {
                    RecurringFrequency.WEEKLY -> "Weekly"
                    RecurringFrequency.MONTHLY -> "Monthly"
                    RecurringFrequency.YEARLY -> "Yearly"
                    else -> null
                }
                ReviewFieldPill(
                    label = "Frequency",
                    value = freqLabel,
                    missing = "frequency" in emptyRequired,
                    isFirstMissing = focusedField == "frequency",
                    focusRequester = focusRequester,
                    onClick = onPickFrequency,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ReviewFieldPill(
                    label = "Account",
                    value = cmd.accountName?.takeIf { cmd.accountId != null },
                    missing = "account" in emptyRequired,
                    isFirstMissing = focusedField == "account",
                    focusRequester = focusRequester,
                    onClick = { onPickAccount(false) },
                    modifier = Modifier.weight(1f)
                )
                ReviewFieldPill(
                    label = "Category",
                    value = cmd.categoryName?.takeIf { cmd.categoryId != null },
                    emptyPlaceholder = "Not set",
                    missing = "category" in emptyRequired,
                    isFirstMissing = focusedField == "category",
                    focusRequester = focusRequester,
                    onClick = onPickCategory,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(8.dp))
            ReviewFieldPill(
                label = "Next due date",
                value = cmd.dateEpochDay?.let { DateUtils.formatRelativeDay(it) },
                emptyPlaceholder = "Not set",
                missing = "date" in emptyRequired,
                isFirstMissing = focusedField == "date",
                focusRequester = focusRequester,
                onClick = onPickDate,
                modifier = Modifier.fillMaxWidth()
            )
        }

        CommandType.REWARD_REDEEM -> {
            val offerDisplay = cmd.rewardOfferTitle?.takeIf { it.isNotBlank() }?.let { title ->
                val card = cmd.rewardCardName?.takeIf { it.isNotBlank() }
                if (card != null) "$title · $card" else title
            }
            ReviewFieldPill(
                label = "Reward offer",
                value = offerDisplay,
                emptyPlaceholder = "Pick offer",
                missing = "reward_offer" in emptyRequired,
                isFirstMissing = focusedField == "reward_offer",
                focusRequester = focusRequester,
                onClick = onPickRewardOffer,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ReviewInlineAmountField(
                    localId = cmd.localId,
                    amountPaise = cmd.amountPaise,
                    isCredit = true,
                    missing = false,
                    isFirstMissing = false,
                    focusRequester = focusRequester,
                    onAmountChange = onAmountChange,
                    modifier = Modifier.weight(1.1f)
                )
                ReviewFieldPill(
                    label = "Redeemed date",
                    value = cmd.dateEpochDay?.let { DateUtils.formatRelativeDay(it) },
                    missing = "date" in emptyRequired,
                    isFirstMissing = focusedField == "date",
                    focusRequester = focusRequester,
                    onClick = onPickDate,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ReviewInlineTextField(
                    label = "Voucher code (optional)",
                    value = cmd.rewardCode.orEmpty(),
                    onValueChange = onRewardCodeChange,
                    placeholder = "Encrypted on save",
                    missing = false,
                    isFirstMissing = false,
                    focusRequester = focusRequester,
                    modifier = Modifier.weight(1.3f)
                )
                ReviewFieldPill(
                    label = "Code expiry",
                    value = cmd.rewardExpiryEpochDay?.let { DateUtils.formatShortDate(it) },
                    emptyPlaceholder = "Optional",
                    missing = false,
                    isFirstMissing = false,
                    focusRequester = focusRequester,
                    onClick = onPickRewardExpiry,
                    modifier = Modifier.weight(0.9f)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReviewMoneyAndPersonBody(
    cmd: ProposedCommand,
    emptyRequired: List<String>,
    focusedField: String?,
    focusRequester: FocusRequester,
    itemsExpanded: Boolean,
    onToggleItemsExpanded: () -> Unit,
    people: List<PersonEntity> = emptyList(),
    personBalances: Map<Long, Long> = emptyMap(),
    buyItems: List<BuyItemEntity> = emptyList(),
    ledgerEntries: List<LedgerEntryEntity> = emptyList(),
    onAmountChange: (Long?) -> Unit,
    onPayeeChange: (String) -> Unit,
    onNoteChange: (String) -> Unit,
    onPickAccount: (Boolean) -> Unit,
    onPickCategory: () -> Unit,
    onPickPerson: () -> Unit,
    onPickDate: () -> Unit,
    onAcceptNewCategory: () -> Unit,
    onUseOtherCategory: () -> Unit,
    onSelectDisambiguatedPerson: (PersonEntity) -> Unit = {},
    onToggleSplitPerson: (String) -> Unit = {},
    onToggleLinkedBuyId: (Long?) -> Unit = {},
    onVoucherSavedChange: (Long) -> Unit = {},
    onConvertIncomeToRepayment: (AutoOffsetCandidate) -> Unit = {}
) {
    val colors = XTheme.colors
    val isCredit = cmd.type == CommandType.INCOME || cmd.type == CommandType.REPAYMENT_RECEIVED
    val isPersonType = cmd.type in setOf(
        CommandType.LEND,
        CommandType.BORROW,
        CommandType.REPAYMENT_RECEIVED,
        CommandType.REPAYMENT_PAID
    )
    var splitExpanded by rememberSaveable(cmd.localId) { mutableStateOf(cmd.splitPeopleNames.isNotEmpty()) }
    var voucherExpanded by rememberSaveable(cmd.localId) { mutableStateOf(cmd.voucherSavedPaise > 0L) }
    var voucherDraft by rememberSaveable(cmd.localId) {
        mutableStateOf(if (cmd.voucherSavedPaise > 0L) MoneyUtils.formatRupeesPlain(cmd.voucherSavedPaise) else "")
    }

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ReviewInlineAmountField(
            localId = cmd.localId,
            amountPaise = cmd.amountPaise,
            isCredit = isCredit,
            missing = "amount" in emptyRequired,
            isFirstMissing = focusedField == "amount",
            focusRequester = focusRequester,
            onAmountChange = onAmountChange,
            modifier = Modifier.weight(1.15f)
        )
        ReviewFieldPill(
            label = "Date",
            value = cmd.dateEpochDay?.let { DateUtils.formatRelativeDay(it) },
            missing = "date" in emptyRequired,
            isFirstMissing = focusedField == "date",
            focusRequester = focusRequester,
            onClick = onPickDate,
            modifier = Modifier.weight(0.95f)
        )
    }
    Spacer(Modifier.height(8.dp))
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ReviewFieldPill(
            label = if (cmd.type == CommandType.TRANSFER) "From account" else "Account",
            value = cmd.accountName?.takeIf { cmd.accountId != null },
            missing = "account" in emptyRequired,
            isFirstMissing = focusedField == "account",
            focusRequester = focusRequester,
            onClick = { onPickAccount(false) },
            modifier = Modifier.weight(1f)
        )
        when {
            cmd.type == CommandType.TRANSFER -> {
                ReviewFieldPill(
                    label = "To account",
                    value = cmd.toAccountName?.takeIf { cmd.toAccountId != null && cmd.toAccountId != cmd.accountId },
                    missing = "to_account" in emptyRequired,
                    isFirstMissing = focusedField == "to_account",
                    focusRequester = focusRequester,
                    onClick = { onPickAccount(true) },
                    modifier = Modifier.weight(1f)
                )
            }
            isPersonType -> {
                ReviewFieldPill(
                    label = if (cmd.personIsNew && cmd.personId == null && !cmd.personName.isNullOrBlank()) "Person · New" else "Person",
                    value = cmd.personName?.takeIf { it.isNotBlank() },
                    missing = "person" in emptyRequired,
                    isFirstMissing = focusedField == "person",
                    focusRequester = focusRequester,
                    onClick = onPickPerson,
                    modifier = Modifier.weight(1f)
                )
            }
            else -> {
                ReviewFieldPill(
                    label = "Category",
                    value = cmd.categoryName?.takeIf { cmd.categoryId != null },
                    emptyPlaceholder = "Not set",
                    missing = "category" in emptyRequired,
                    isFirstMissing = focusedField == "category",
                    focusRequester = focusRequester,
                    onClick = onPickCategory,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    if (isPersonType && cmd.ambiguousPeopleNames.isNotEmpty()) {
        val candidates = remember(cmd.ambiguousPeopleNames, cmd.personName, people) {
            val matchKeys = (cmd.ambiguousPeopleNames + listOfNotNull(cmd.personName))
                .map { it.trim().lowercase() }
                .filter { it.isNotBlank() }
                .toSet()
            val filtered = people.filter { p ->
                val pLower = p.name.trim().lowercase()
                val aliases = p.aliases.split(",").map { it.trim().lowercase() }.filter { it.isNotBlank() }
                pLower in matchKeys ||
                    aliases.any { it in matchKeys } ||
                    matchKeys.any { k -> pLower.contains(k) }
            }
            if (filtered.isNotEmpty()) filtered else people
        }
        if (candidates.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.warningMuted)
                    .border(1.dp, colors.warning.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                    .padding(10.dp)
                    .testTag("review_ambiguous_person_banner_${cmd.localId}"),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.WarningAmber,
                        contentDescription = null,
                        tint = colors.warning,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Multiple people match '${cmd.personName ?: "this name"}' — pick the right one:",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.foreground
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    candidates.take(6).forEach { person ->
                        val bal = personBalances[person.id] ?: 0L
                        val balSuffix = if (bal != 0L) " · ${MoneyUtils.formatInr(kotlin.math.abs(bal))}" else ""
                        XChip(
                            label = "${person.name}$balSuffix",
                            selected = cmd.personId == person.id,
                            onClick = { onSelectDisambiguatedPerson(person) },
                            modifier = Modifier.testTag("review_disambiguate_person_${person.id}")
                        )
                    }
                }
            }
        }
    }

    if (cmd.type == CommandType.INCOME) {
        val offsetCand = remember(cmd.payee, cmd.note, cmd.amountPaise, people, ledgerEntries) {
            SmartInsightsEngine.findAutoOffsetCandidates(
                payeeOrNote = cmd.payee ?: cmd.note,
                amountPaise = cmd.amountPaise,
                people = people,
                ledgerEntries = ledgerEntries
            ).firstOrNull()
        }
        if (offsetCand != null) {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.primary.copy(alpha = 0.08f))
                    .border(1.dp, colors.primary.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp)
                    .testTag("review_auto_offset_banner_${cmd.localId}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Repayment from ${offsetCand.personName}?",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.foreground
                    )
                    Text(
                        text = "Owes ${MoneyUtils.formatInr(offsetCand.currentOwedToMePaise)} → ${MoneyUtils.formatInr(offsetCand.resultingBalancePaise)} after this",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.mutedForeground
                    )
                }
                XButton(
                    onClick = { onConvertIncomeToRepayment(offsetCand) },
                    size = XButtonSize.Sm,
                    modifier = Modifier.testTag("review_auto_offset_button_${cmd.localId}")
                ) {
                    Text("Switch")
                }
            }
        }
    }

    val suggestedCat = cmd.suggestedNewCategory?.takeIf { it.isNotBlank() }
        ?: if (cmd.isSuggestedNewCategory) cmd.categoryName?.takeIf { it.isNotBlank() } else null
    if (suggestedCat != null && cmd.categoryId == null && (cmd.type == CommandType.EXPENSE || cmd.type == CommandType.INCOME)) {
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(colors.muted)
                .border(1.dp, colors.border, RoundedCornerShape(8.dp))
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Suggested new category: '$suggestedCat'",
                style = MaterialTheme.typography.bodySmall,
                color = colors.foreground,
                modifier = Modifier.weight(1f)
            )
            XButton(onClick = onAcceptNewCategory, size = XButtonSize.Sm) { Text("Create") }
            XButton(onClick = onUseOtherCategory, variant = XButtonVariant.Outline, size = XButtonSize.Sm) {
                Text("Use Other")
            }
        }
    }

    Spacer(Modifier.height(8.dp))
    if (cmd.type == CommandType.EXPENSE || cmd.type == CommandType.INCOME) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ReviewInlineTextField(
                label = if (cmd.type == CommandType.INCOME) "From / Source" else "Merchant / Payee",
                value = cmd.payee.orEmpty(),
                onValueChange = onPayeeChange,
                placeholder = "Optional",
                missing = false,
                isFirstMissing = false,
                focusRequester = focusRequester,
                modifier = Modifier.weight(1f)
            )
            ReviewInlineTextField(
                label = "Note",
                value = cmd.note.orEmpty(),
                onValueChange = onNoteChange,
                placeholder = "Optional",
                missing = false,
                isFirstMissing = false,
                focusRequester = focusRequester,
                modifier = Modifier.weight(1f)
            )
        }
    } else {
        ReviewInlineTextField(
            label = "Note",
            value = cmd.note.orEmpty(),
            onValueChange = onNoteChange,
            placeholder = "Optional note",
            missing = false,
            isFirstMissing = false,
            focusRequester = focusRequester,
            modifier = Modifier.fillMaxWidth()
        )
    }

    if (cmd.type == CommandType.EXPENSE) {
        val buyMatch = remember(cmd.payee, cmd.note, cmd.title, buyItems) {
            SmartInsightsEngine.findMatchingBuyItemForExpense(
                payeeOrNote = listOfNotNull(cmd.payee, cmd.note, cmd.title).joinToString(" "),
                buyItems = buyItems
            )
        }
        val matchedBuyItem = cmd.linkedBuyId?.let { id -> buyItems.firstOrNull { it.id == id } } ?: buyMatch?.buyItem
        if (matchedBuyItem != null) {
            val isLinked = cmd.linkedBuyId == matchedBuyItem.id
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (isLinked) colors.successMuted else colors.muted.copy(alpha = 0.65f))
                    .border(1.dp, if (isLinked) colors.success.copy(alpha = 0.45f) else colors.border, RoundedCornerShape(8.dp))
                    .clickable { onToggleLinkedBuyId(if (isLinked) null else matchedBuyItem.id) }
                    .padding(horizontal = 10.dp, vertical = 8.dp)
                    .testTag("review_link_buy_${cmd.localId}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (isLinked) Icons.Outlined.Check else Icons.Outlined.ShoppingBag,
                    contentDescription = null,
                    tint = if (isLinked) colors.success else colors.primary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = if (isLinked) {
                        "Will tick off Buy item: '${matchedBuyItem.name}'"
                    } else {
                        "Also tick off Buy: '${matchedBuyItem.name}'?"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.foreground,
                    modifier = Modifier.weight(1f)
                )
                XBadge(
                    text = if (isLinked) "Linked" else "Link",
                    variant = if (isLinked) XBadgeVariant.Success else XBadgeVariant.Outline
                )
            }
        }

        if (people.isNotEmpty() || voucherExpanded || cmd.splitPeopleNames.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (people.isNotEmpty()) {
                    XChip(
                        label = if (cmd.splitPeopleNames.isEmpty()) "Solo · Split?" else "Split (${cmd.splitPeopleNames.size})",
                        leadingIcon = Icons.Outlined.Group,
                        selected = splitExpanded || cmd.splitPeopleNames.isNotEmpty(),
                        onClick = { splitExpanded = !splitExpanded },
                        modifier = Modifier.testTag("review_split_toggle_${cmd.localId}")
                    )
                }
                XChip(
                    label = if (cmd.voucherSavedPaise > 0L) {
                        "Saved ${MoneyUtils.formatInr(cmd.voucherSavedPaise)}"
                    } else {
                        "Voucher saved?"
                    },
                    leadingIcon = Icons.Outlined.LocalOffer,
                    selected = voucherExpanded || cmd.voucherSavedPaise > 0L,
                    onClick = { voucherExpanded = !voucherExpanded },
                    modifier = Modifier.testTag("review_voucher_toggle_${cmd.localId}")
                )
            }
        }

        if (splitExpanded && people.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.muted.copy(alpha = 0.55f))
                    .border(1.dp, colors.border, RoundedCornerShape(8.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val totalCount = cmd.splitPeopleNames.size + 1
                val eachPaise = cmd.amountPaise?.takeIf { it > 0L && cmd.splitPeopleNames.isNotEmpty() }?.let { it / totalCount }
                Text(
                    text = if (cmd.splitPeopleNames.isEmpty()) {
                        "Tap people to auto-log their split share as Lend:"
                    } else {
                        "Split $totalCount ways" + (eachPaise?.let { " (~${MoneyUtils.formatInr(it)} each)" }.orEmpty())
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.mutedForeground
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    people.take(12).forEach { person ->
                        val picked = person.name in cmd.splitPeopleNames
                        XChip(
                            label = person.name,
                            selected = picked,
                            onClick = { onToggleSplitPerson(person.name) },
                            modifier = Modifier.testTag("review_split_person_${person.id}")
                        )
                    }
                }
            }
        }

        if (voucherExpanded) {
            Spacer(Modifier.height(8.dp))
            ReviewInlineTextField(
                label = "Voucher / offer saved (₹)",
                value = voucherDraft,
                onValueChange = { raw ->
                    voucherDraft = raw
                    val parsed = if (raw.isBlank()) 0L else (MoneyUtils.parseHinglishAmountToPaise(raw) ?: 0L)
                    onVoucherSavedChange(parsed)
                },
                placeholder = "e.g. 150",
                missing = false,
                isFirstMissing = false,
                focusRequester = focusRequester,
                modifier = Modifier.fillMaxWidth().testTag("review_voucher_saved_input_${cmd.localId}")
            )
        }
    }

    if (cmd.items.isNotEmpty()) {
        val pricedItems = cmd.items.filter { it.amountPaise != null }
        val itemsSum = pricedItems.sumOf { it.amountPaise ?: 0L }
        val mismatch = cmd.amountPaise != null && pricedItems.size == cmd.items.size && itemsSum > 0L && itemsSum != cmd.amountPaise
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .clip(RoundedCornerShape(6.dp))
                .clickable(onClick = onToggleItemsExpanded)
                .padding(vertical = 8.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Items (${cmd.items.size})",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.foreground
                )
                if (mismatch) {
                    XBadge(
                        text = "Sum ${MoneyUtils.formatInr(itemsSum)} ≠ ${MoneyUtils.formatInr(cmd.amountPaise ?: 0L)}",
                        variant = XBadgeVariant.Warning
                    )
                }
            }
            Icon(
                imageVector = if (itemsExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = "Toggle items",
                tint = colors.mutedForeground,
                modifier = Modifier.size(18.dp)
            )
        }
        if (itemsExpanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(colors.muted)
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                cmd.items.forEach { li ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        val label = if (!li.quantity.isNullOrBlank()) "${li.name} (${li.quantity})" else li.name
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.foreground,
                            modifier = Modifier.weight(1f)
                        )
                        li.amountPaise?.let { amt ->
                            Text(
                                text = MoneyUtils.formatInr(amt),
                                style = MaterialTheme.typography.bodySmall.merge(TabularNumberStyle),
                                color = colors.mutedForeground
                            )
                        }
                    }
                }
            }
        }
    }
}
