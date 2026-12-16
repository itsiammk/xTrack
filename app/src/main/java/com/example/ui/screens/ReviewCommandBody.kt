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
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ai.CommandType
import com.example.ai.ProposedCommand
import com.example.data.local.BuyDueType
import com.example.data.local.RecurringFrequency
import com.example.data.local.ReminderRepeat
import com.example.data.local.TransactionEntity
import com.example.domain.util.DateUtils
import com.example.domain.util.MoneyUtils
import com.example.ui.components.XBadge
import com.example.ui.components.XBadgeVariant
import com.example.ui.components.XButton
import com.example.ui.components.XButtonSize
import com.example.ui.components.XButtonVariant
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

@Composable
internal fun ReviewMoneyAndPersonBody(
    cmd: ProposedCommand,
    emptyRequired: List<String>,
    focusedField: String?,
    focusRequester: FocusRequester,
    itemsExpanded: Boolean,
    onToggleItemsExpanded: () -> Unit,
    onAmountChange: (Long?) -> Unit,
    onPayeeChange: (String) -> Unit,
    onNoteChange: (String) -> Unit,
    onPickAccount: (Boolean) -> Unit,
    onPickCategory: () -> Unit,
    onPickPerson: () -> Unit,
    onPickDate: () -> Unit,
    onAcceptNewCategory: () -> Unit,
    onUseOtherCategory: () -> Unit
) {
    val colors = XTheme.colors
    val isCredit = cmd.type == CommandType.INCOME || cmd.type == CommandType.REPAYMENT_RECEIVED
    val isPersonType = cmd.type in setOf(
        CommandType.LEND,
        CommandType.BORROW,
        CommandType.REPAYMENT_RECEIVED,
        CommandType.REPAYMENT_PAID
    )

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
