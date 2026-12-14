package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ai.CommandType
import com.example.ai.ProposedCommand
import com.example.data.local.BuyDueType
import com.example.data.local.CategoryKind
import com.example.data.local.RecurringFrequency
import com.example.data.local.ReminderRepeat
import com.example.data.local.TransactionEntity
import com.example.domain.util.DateUtils
import com.example.domain.util.MoneyUtils
import com.example.rewards.RewardOfferUi
import com.example.ui.ReviewSession
import com.example.ui.XTrackUiState
import com.example.ui.components.SelectOption
import com.example.ui.components.XBadge
import com.example.ui.components.XBadgeVariant
import com.example.ui.components.XButton
import com.example.ui.components.XButtonSize
import com.example.ui.components.XButtonVariant
import com.example.ui.components.XCard
import com.example.ui.components.XDatePickerSheet
import com.example.ui.components.XDialog
import com.example.ui.components.XInput
import com.example.ui.components.XSelectSheet
import com.example.ui.components.XSeparator
import com.example.ui.components.XSheet
import com.example.ui.components.XTimePickerSheet
import com.example.ui.theme.TabularNumberStyle
import com.example.ui.theme.XTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewSheet(
    session: ReviewSession,
    state: XTrackUiState,
    rewardOffers: List<RewardOfferUi> = emptyList(),
    onRefineWithAi: () -> Unit = {},
    onUpdateCommands: (List<ProposedCommand>) -> Unit,
    onConfirm: () -> Unit,
    onDiscardAll: () -> Unit,
    onKeepForLater: () -> Unit,
    onFileManually: () -> Unit,
    onEditAndRetry: (String) -> Unit,
    onCreateCategoryQuick: (String, String, (Long) -> Unit) -> Unit,
    onCreatePersonQuick: (String, (Long) -> Unit) -> Unit
) {
    val colors = XTheme.colors
    val haptics = LocalHapticFeedback.current
    val commands = session.commands
    val hasRecentTx = session.latestTransaction != null

    var showKeepDialog by remember { mutableStateOf(false) }
    var showEditRetryInput by remember { mutableStateOf(false) }
    var retryText by remember(session.inboxItem.id) { mutableStateOf(session.inboxItem.rawText) }

    // Picker sheet states
    var pickTypeForId by remember { mutableStateOf<Long?>(null) }
    var pickAccountForId by remember { mutableStateOf<Pair<Long, Boolean>?>(null) } // localId to isToAccount
    var pickCategoryForId by remember { mutableStateOf<Pair<Long, String>?>(null) } // localId to kind
    var pickPersonForId by remember { mutableStateOf<Long?>(null) }
    var pickDateForId by remember { mutableStateOf<Long?>(null) }
    var pickDueTypeForId by remember { mutableStateOf<Long?>(null) }
    var pickFrequencyForId by remember { mutableStateOf<Long?>(null) }
    var pickRepeatForId by remember { mutableStateOf<Long?>(null) }
    var pickEditFieldForId by remember { mutableStateOf<Long?>(null) }
    var editTimeForId by remember { mutableStateOf<Long?>(null) }
    var pickRewardOfferForId by remember { mutableStateOf<Long?>(null) }
    var pickRewardExpiryForId by remember { mutableStateOf<Long?>(null) }

    fun updateOne(localId: Long, transform: (ProposedCommand) -> ProposedCommand) {
        onUpdateCommands(commands.map { if (it.localId == localId) transform(it) else it })
    }

    /** Locally re-maps a command to a new type with zero AI calls and zero auto-fill guessing. */
    fun remapCommandLocally(localId: Long, newType: String) {
        updateOne(localId) { existing ->
            val remapped = existing.remapToType(newType)
            // Locally reconcile person match if switched into a person-based type
            val withPerson = if (
                newType in setOf(
                    CommandType.LEND,
                    CommandType.BORROW,
                    CommandType.REPAYMENT_RECEIVED,
                    CommandType.REPAYMENT_PAID
                ) && remapped.personId == null && !remapped.personName.isNullOrBlank()
            ) {
                val pLower = remapped.personName.trim().lowercase()
                val matched = state.people.firstOrNull { p ->
                    p.name.equals(pLower, ignoreCase = true) ||
                        p.aliases.split(",").any { it.trim().equals(pLower, ignoreCase = true) }
                }
                if (matched != null) {
                    remapped.copy(personId = matched.id, personName = matched.name, personIsNew = false)
                } else {
                    remapped.copy(personIsNew = true)
                }
            } else {
                remapped
            }
            // Locally ensure category kind matches if switching between expense and income
            val expectedKind = when (newType) {
                CommandType.INCOME -> CategoryKind.INCOME
                CommandType.EXPENSE, CommandType.RECURRING -> CategoryKind.EXPENSE
                else -> null
            }
            if (expectedKind != null && withPerson.categoryId != null) {
                val currentCat = state.categories.firstOrNull { it.id == withPerson.categoryId }
                if (currentCat != null && currentCat.kind != expectedKind) {
                    withPerson.copy(categoryId = null, categoryName = null)
                } else {
                    withPerson
                }
            } else {
                withPerson
            }
        }
    }

    val confirmable = commands.filter { it.type != CommandType.UNKNOWN }
    val missingByCommand: Map<Long, List<String>> = remember(commands, hasRecentTx) {
        commands.associate { cmd ->
            cmd.localId to if (cmd.type == CommandType.UNKNOWN) emptyList() else cmd.computeEmptyRequiredFields(hasRecentTx)
        }
    }
    val allValid = confirmable.isNotEmpty() && confirmable.all { (missingByCommand[it.localId].orEmpty()).isEmpty() }

    // Identify the first empty required field across all cards and focus it
    val firstMissingTarget: Pair<Long, String>? = remember(commands, missingByCommand) {
        commands.firstNotNullOfOrNull { cmd ->
            missingByCommand[cmd.localId]?.firstOrNull()?.let { fieldKey -> cmd.localId to fieldKey }
        }
    }
    val firstMissingFocusRequester = remember(session.inboxItem.id) { FocusRequester() }
    LaunchedEffect(session.inboxItem.id, firstMissingTarget) {
        if (firstMissingTarget != null) {
            try {
                firstMissingFocusRequester.requestFocus()
            } catch (_: Exception) {
                // Ignore if target isn't attached yet during initial sheet animation
            }
        }
    }

    XSheet(
        onDismiss = { showKeepDialog = true },
        title = "Review entries"
    ) {
        // Original text muted quote box
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(colors.muted)
                .border(1.dp, colors.border, RoundedCornerShape(8.dp))
                .padding(12.dp)
        ) {
            Text(
                text = "“${session.inboxItem.rawText}”",
                style = MaterialTheme.typography.bodySmall,
                color = colors.mutedForeground
            )
        }
        if (commands.any { it.isLocalFastDraft }) {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.muted.copy(alpha = 0.65f))
                    .border(1.dp, colors.border, RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Bolt,
                        contentDescription = null,
                        tint = colors.success,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Instant offline draft",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.foreground
                    )
                }
                XButton(
                    onClick = onRefineWithAi,
                    variant = XButtonVariant.Outline,
                    size = XButtonSize.Sm,
                    modifier = Modifier.testTag("review_refine_with_ai")
                ) {
                    Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(14.dp))
                    Text("Refine with AI")
                }
            }
        }
        Spacer(Modifier.height(12.dp))

        if (commands.isEmpty() || commands.all { it.type == CommandType.UNKNOWN }) {
            val unknownCmd = commands.firstOrNull()
            XCard {
                Text(
                    text = unknownCmd?.understood?.takeIf { it.isNotBlank() }
                        ?: "I couldn't find anything to save",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.foreground
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = unknownCmd?.reason?.takeIf { it.isNotBlank() }
                        ?: "You can pick a type, file this manually, or tweak the text and let AI try again.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.mutedForeground
                )
                if (showEditRetryInput) {
                    Spacer(Modifier.height(12.dp))
                    XInput(value = retryText, onValueChange = { retryText = it }, label = "Edit text")
                }
                Spacer(Modifier.height(14.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (unknownCmd != null) {
                        XButton(
                            onClick = { pickTypeForId = unknownCmd.localId },
                            size = XButtonSize.Sm,
                            modifier = Modifier.testTag("review_unknown_change_type")
                        ) {
                            Icon(Icons.Outlined.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text("Change type")
                        }
                    } else {
                        XButton(onClick = onFileManually, size = XButtonSize.Sm) {
                            Icon(Icons.Outlined.EditNote, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text("File manually")
                        }
                    }
                    XButton(
                        onClick = {
                            if (!showEditRetryInput) showEditRetryInput = true
                            else onEditAndRetry(retryText)
                        },
                        variant = XButtonVariant.Outline,
                        size = XButtonSize.Sm
                    ) {
                        Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(if (showEditRetryInput) "Retry now" else "Edit & retry")
                    }
                }
                if (unknownCmd != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Or file manually",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.mutedForeground,
                        textDecoration = TextDecoration.Underline,
                        modifier = Modifier
                            .clickable(onClick = onFileManually)
                            .padding(vertical = 4.dp)
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                commands.forEach { cmd ->
                    val emptyRequired = missingByCommand[cmd.localId].orEmpty()
                    val focusedField = if (firstMissingTarget?.first == cmd.localId) firstMissingTarget.second else null
                    ReviewCommandCard(
                        cmd = cmd,
                        emptyRequired = emptyRequired,
                        focusedField = focusedField,
                        focusRequester = firstMissingFocusRequester,
                        latestTransaction = session.latestTransaction,
                        onRemove = { onUpdateCommands(commands.filterNot { it.localId == cmd.localId }) },
                        onChangeTypeClick = { pickTypeForId = cmd.localId },
                        onApplyAlternativeType = { alt -> remapCommandLocally(cmd.localId, alt) },
                        onAmountChange = { newPaise ->
                            updateOne(cmd.localId) { it.copy(amountPaise = newPaise) }
                        },
                        onTitleChange = { newTitle ->
                            updateOne(cmd.localId) { it.copy(title = newTitle.ifBlank { null }) }
                        },
                        onNoteChange = { newNote ->
                            updateOne(cmd.localId) { it.copy(note = newNote.ifBlank { null }) }
                        },
                        onPayeeChange = { newPayee ->
                            updateOne(cmd.localId) { it.copy(payee = newPayee.ifBlank { null }) }
                        },
                        onEditValueChange = { newVal ->
                            updateOne(cmd.localId) { it.copy(editNewValue = newVal.ifBlank { null }) }
                        },
                        onRewardCodeChange = { newCode ->
                            updateOne(cmd.localId) { it.copy(rewardCode = newCode.ifBlank { null }) }
                        },
                        onPickAccount = { isTo -> pickAccountForId = cmd.localId to isTo },
                        onPickCategory = {
                            val kind = if (cmd.type == CommandType.INCOME) CategoryKind.INCOME else CategoryKind.EXPENSE
                            pickCategoryForId = cmd.localId to kind
                        },
                        onPickPerson = { pickPersonForId = cmd.localId },
                        onPickDate = { pickDateForId = cmd.localId },
                        onPickDueType = { pickDueTypeForId = cmd.localId },
                        onPickFrequency = { pickFrequencyForId = cmd.localId },
                        onPickRepeat = { pickRepeatForId = cmd.localId },
                        onPickTime = { editTimeForId = cmd.localId },
                        onPickEditField = { pickEditFieldForId = cmd.localId },
                        onPickRewardOffer = { pickRewardOfferForId = cmd.localId },
                        onPickRewardExpiry = { pickRewardExpiryForId = cmd.localId },
                        onAcceptNewCategory = {
                            val name = cmd.suggestedNewCategory ?: cmd.categoryName ?: return@ReviewCommandCard
                            val kind = if (cmd.type == CommandType.INCOME) CategoryKind.INCOME else CategoryKind.EXPENSE
                            onCreateCategoryQuick(name, kind) { newId ->
                                updateOne(cmd.localId) {
                                    it.copy(
                                        categoryId = newId,
                                        categoryName = name,
                                        suggestedNewCategory = null,
                                        isSuggestedNewCategory = false
                                    )
                                }
                            }
                        },
                        onUseOtherCategory = {
                            val kind = if (cmd.type == CommandType.INCOME) CategoryKind.INCOME else CategoryKind.EXPENSE
                            val other = state.categories.firstOrNull { it.kind == kind && it.name.contains("Other", true) }
                            updateOne(cmd.localId) {
                                it.copy(
                                    categoryId = other?.id,
                                    categoryName = other?.name ?: "Other",
                                    suggestedNewCategory = null,
                                    isSuggestedNewCategory = false
                                )
                            }
                        }
                    )
                }
            }
        }

        if (confirmable.isNotEmpty() && !allValid) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Fill the amber highlighted fields to confirm.",
                style = MaterialTheme.typography.labelSmall,
                color = colors.warning
            )
        }

        Spacer(Modifier.height(12.dp))
        XSeparator()
        Spacer(Modifier.height(12.dp))

        // Sticky footer
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            XButton(
                onClick = onDiscardAll,
                variant = XButtonVariant.Ghost,
                modifier = Modifier.testTag("review_discard_button")
            ) {
                Text("Discard all")
            }
            Spacer(Modifier.weight(1f))
            XButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onConfirm()
                },
                enabled = allValid,
                modifier = Modifier.testTag("review_confirm_button")
            ) {
                val n = confirmable.size
                Text(if (n == 1) "Confirm 1 entry" else "Confirm $n entries")
            }
        }
    }

    if (showKeepDialog) {
        XDialog(
            title = "Keep for later?",
            description = "This entry stays ready to review in your Inbox whenever you want to finish.",
            confirmLabel = "Keep in Inbox",
            dismissLabel = "Stay here",
            onConfirm = {
                showKeepDialog = false
                onKeepForLater()
            },
            onDismiss = { showKeepDialog = false }
        )
    }

    // Type Switcher Picker (local remap, no AI call)
    pickTypeForId?.let { localId ->
        val current = commands.firstOrNull { it.localId == localId }
        XSelectSheet(
            title = "Change entry type",
            options = CommandType.allEditableTypes.map { t ->
                SelectOption(value = t, label = CommandType.displayLabel(t))
            },
            selectedValue = current?.type,
            onSelect = { newType ->
                remapCommandLocally(localId, newType)
            },
            onDismiss = { pickTypeForId = null }
        )
    }

    // Account Picker
    pickAccountForId?.let { (localId, isTo) ->
        val current = commands.firstOrNull { it.localId == localId }
        XSelectSheet(
            title = if (isTo) "Destination account" else "Choose account",
            options = state.activeAccounts.map { SelectOption(it.id, it.name, it.type.replace("_", " "), it.type.lowercase()) },
            selectedValue = if (isTo) current?.toAccountId else current?.accountId,
            onSelect = { accId ->
                val acc = state.activeAccounts.firstOrNull { it.id == accId }
                updateOne(localId) {
                    if (isTo) it.copy(toAccountId = accId, toAccountName = acc?.name)
                    else it.copy(accountId = accId, accountName = acc?.name)
                }
            },
            onDismiss = { pickAccountForId = null }
        )
    }

    // Category Picker
    pickCategoryForId?.let { (localId, kind) ->
        val current = commands.firstOrNull { it.localId == localId }
        XSelectSheet(
            title = "Choose category",
            options = state.categories.filter { it.kind == kind }.map {
                SelectOption(it.id, it.name, iconKey = it.icon)
            },
            selectedValue = current?.categoryId,
            searchable = true,
            createLabel = "Create category",
            onCreate = { newName ->
                if (newName.isNotBlank()) {
                    onCreateCategoryQuick(newName, kind) { newId ->
                        updateOne(localId) {
                            it.copy(
                                categoryId = newId,
                                categoryName = newName,
                                suggestedNewCategory = null,
                                isSuggestedNewCategory = false
                            )
                        }
                    }
                }
            },
            onSelect = { catId ->
                val cat = state.categories.firstOrNull { it.id == catId }
                updateOne(localId) {
                    it.copy(
                        categoryId = catId,
                        categoryName = cat?.name,
                        suggestedNewCategory = null,
                        isSuggestedNewCategory = false
                    )
                }
            },
            onDismiss = { pickCategoryForId = null }
        )
    }

    // Person Picker
    pickPersonForId?.let { localId ->
        val current = commands.firstOrNull { it.localId == localId }
        XSelectSheet(
            title = "Choose person",
            options = state.people.map { SelectOption(it.id, it.name, it.aliases.takeIf { a -> a.isNotBlank() }) },
            selectedValue = current?.personId,
            searchable = true,
            createLabel = "Add person",
            onCreate = { newName ->
                if (newName.isNotBlank()) {
                    onCreatePersonQuick(newName) { newId ->
                        updateOne(localId) { it.copy(personId = newId, personName = newName, personIsNew = false) }
                    }
                }
            },
            onSelect = { pId ->
                val p = state.people.firstOrNull { it.id == pId }
                updateOne(localId) { it.copy(personId = pId, personName = p?.name, personIsNew = false) }
            },
            onDismiss = { pickPersonForId = null }
        )
    }

    // Date Picker
    pickDateForId?.let { localId ->
        val current = commands.firstOrNull { it.localId == localId }
        XDatePickerSheet(
            initialEpochDay = current?.dateEpochDay ?: DateUtils.todayEpochDay(),
            onSelect = { day ->
                updateOne(localId) {
                    when (it.type) {
                        CommandType.BUY_ITEM -> it.copy(dateEpochDay = day, dueType = BuyDueType.DATE)
                        CommandType.REMINDER, CommandType.RECURRING -> it.copy(
                            dateEpochDay = day,
                            dayOfPeriod = DateUtils.epochDayToYmd(day).third
                        )
                        else -> it.copy(dateEpochDay = day)
                    }
                }
            },
            onDismiss = { pickDateForId = null }
        )
    }

    // Buy Item Due Type Picker
    pickDueTypeForId?.let { localId ->
        val current = commands.firstOrNull { it.localId == localId }
        XSelectSheet(
            title = "When to buy",
            options = listOf(
                SelectOption(BuyDueType.TODAY, "Today"),
                SelectOption(BuyDueType.WEEK, "This week"),
                SelectOption(BuyDueType.MONTH, "This month"),
                SelectOption(BuyDueType.DATE, "Specific date"),
                SelectOption(BuyDueType.NONE, "No deadline")
            ),
            selectedValue = current?.dueType,
            onSelect = { due ->
                updateOne(localId) {
                    it.copy(
                        dueType = due,
                        dateEpochDay = if (due == BuyDueType.DATE) it.dateEpochDay else null
                    )
                }
                if (due == BuyDueType.DATE) {
                    pickDateForId = localId
                }
            },
            onDismiss = { pickDueTypeForId = null }
        )
    }

    // Recurring Frequency Picker
    pickFrequencyForId?.let { localId ->
        val current = commands.firstOrNull { it.localId == localId }
        XSelectSheet(
            title = "Frequency",
            options = listOf(
                SelectOption(RecurringFrequency.WEEKLY, "Weekly"),
                SelectOption(RecurringFrequency.MONTHLY, "Monthly"),
                SelectOption(RecurringFrequency.YEARLY, "Yearly")
            ),
            selectedValue = current?.frequency,
            onSelect = { freq -> updateOne(localId) { it.copy(frequency = freq) } },
            onDismiss = { pickFrequencyForId = null }
        )
    }

    // Reminder Repeat Picker
    pickRepeatForId?.let { localId ->
        val current = commands.firstOrNull { it.localId == localId }
        XSelectSheet(
            title = "Repeat",
            options = listOf(
                SelectOption(ReminderRepeat.NONE, "Does not repeat"),
                SelectOption(ReminderRepeat.DAILY, "Daily"),
                SelectOption(ReminderRepeat.WEEKLY, "Weekly"),
                SelectOption(ReminderRepeat.MONTHLY, "Monthly"),
                SelectOption(ReminderRepeat.YEARLY, "Yearly")
            ),
            selectedValue = current?.repeat,
            onSelect = { rep -> updateOne(localId) { it.copy(repeat = rep) } },
            onDismiss = { pickRepeatForId = null }
        )
    }

    // Edit Last Field Picker
    pickEditFieldForId?.let { localId ->
        val current = commands.firstOrNull { it.localId == localId }
        XSelectSheet(
            title = "Field to change",
            options = listOf(
                SelectOption("amount", "Amount"),
                SelectOption("category", "Category"),
                SelectOption("account", "Account"),
                SelectOption("date", "Date"),
                SelectOption("note", "Note"),
                SelectOption("delete", "Delete last entry")
            ),
            selectedValue = current?.editField?.lowercase(),
            onSelect = { field ->
                updateOne(localId) {
                    it.copy(
                        editField = field,
                        editNewValue = if (field == "delete") "true" else it.editNewValue
                    )
                }
            },
            onDismiss = { pickEditFieldForId = null }
        )
    }

    // Reminder Time Picker Sheet
    editTimeForId?.let { localId ->
        val current = commands.firstOrNull { it.localId == localId }
        XTimePickerSheet(
            title = "Reminder time",
            initialTime24h = current?.timeOfDay ?: state.prefs.defaultReminderTime,
            onSelect = { normalized ->
                updateOne(localId) { it.copy(timeOfDay = normalized) }
            },
            onClear = {
                updateOne(localId) { it.copy(timeOfDay = null) }
            },
            onDismiss = { editTimeForId = null }
        )
    }

    // Reward Offer Picker
    pickRewardOfferForId?.let { localId ->
        val current = commands.firstOrNull { it.localId == localId }
        val activeOffers = rewardOffers.filter { it.offer.isActive }
        XSelectSheet(
            title = "Choose reward offer",
            options = activeOffers.map { o ->
                SelectOption(
                    value = o.offer.id,
                    label = "${o.offer.title} · ${o.card.name}",
                    subtitle = o.account.name
                )
            },
            selectedValue = current?.rewardOfferId,
            searchable = true,
            onSelect = { offerId ->
                val chosen = activeOffers.firstOrNull { it.offer.id == offerId }
                if (chosen != null) {
                    updateOne(localId) {
                        it.copy(
                            rewardOfferId = chosen.offer.id,
                            rewardOfferTitle = chosen.offer.title,
                            rewardCardName = chosen.card.name,
                            amountPaise = it.amountPaise ?: chosen.offer.valueInr?.let { v -> v * 100L }
                        )
                    }
                }
            },
            onDismiss = { pickRewardOfferForId = null }
        )
    }

    // Reward Code Expiry Picker
    pickRewardExpiryForId?.let { localId ->
        val current = commands.firstOrNull { it.localId == localId }
        XDatePickerSheet(
            title = "Voucher expiry date",
            initialEpochDay = current?.rewardExpiryEpochDay ?: DateUtils.todayEpochDay(),
            onSelect = { day ->
                updateOne(localId) { it.copy(rewardExpiryEpochDay = day) }
            },
            onDismiss = { pickRewardExpiryForId = null }
        )
    }
}

@Composable
private fun ReviewCommandCard(
    cmd: ProposedCommand,
    emptyRequired: List<String>,
    focusedField: String?,
    focusRequester: FocusRequester,
    latestTransaction: TransactionEntity?,
    onRemove: () -> Unit,
    onChangeTypeClick: () -> Unit,
    onApplyAlternativeType: (String) -> Unit,
    onAmountChange: (Long?) -> Unit,
    onTitleChange: (String) -> Unit,
    onNoteChange: (String) -> Unit,
    onPayeeChange: (String) -> Unit,
    onEditValueChange: (String) -> Unit,
    onRewardCodeChange: (String) -> Unit,
    onPickAccount: (Boolean) -> Unit,
    onPickCategory: () -> Unit,
    onPickPerson: () -> Unit,
    onPickDate: () -> Unit,
    onPickDueType: () -> Unit,
    onPickFrequency: () -> Unit,
    onPickRepeat: () -> Unit,
    onPickTime: () -> Unit,
    onPickEditField: () -> Unit,
    onPickRewardOffer: () -> Unit,
    onPickRewardExpiry: () -> Unit,
    onAcceptNewCategory: () -> Unit,
    onUseOtherCategory: () -> Unit
) {
    val colors = XTheme.colors
    var itemsExpanded by remember { mutableStateOf(false) }

    val typeLabel = CommandType.displayLabel(cmd.type)

    XCard(contentPadding = 12.dp) {
        // Header row: type badge + "Change type" link + flags + remove
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            XBadge(text = typeLabel, variant = XBadgeVariant.Default)
            Text(
                text = "Change type",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                color = colors.mutedForeground,
                textDecoration = TextDecoration.Underline,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .clickable(role = Role.Button, onClick = onChangeTypeClick)
                    .padding(horizontal = 4.dp, vertical = 4.dp)
                    .testTag("review_change_type_${cmd.localId}")
            )
            if (cmd.possibleDuplicate) {
                XBadge(
                    text = "Duplicate?",
                    variant = XBadgeVariant.Warning,
                    leadingIcon = Icons.Outlined.WarningAmber
                )
            }
            if (cmd.dateEpochDay != null && cmd.dateEpochDay > DateUtils.todayEpochDay() && cmd.type == CommandType.EXPENSE) {
                XBadge(text = "Future", variant = XBadgeVariant.Outline)
            }
            Spacer(Modifier.weight(1f))
            IconButton(
                onClick = onRemove,
                modifier = Modifier
                    .size(32.dp)
                    .testTag("review_remove_${cmd.localId}")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = "Remove entry",
                    tint = colors.mutedForeground,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        // One-line AI "understood" sentence
        if (cmd.understood.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = cmd.understood,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = colors.foreground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("review_understood_${cmd.localId}")
            )
        }
        if (!cmd.reason.isNullOrBlank() && cmd.confidence < 0.8) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = cmd.reason,
                style = MaterialTheme.typography.labelSmall,
                color = colors.mutedForeground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        // One-tap alternative_type suggestion when confidence < 0.8
        val altType = cmd.alternativeType
        if (cmd.confidence < 0.8 && !altType.isNullOrBlank() && altType != cmd.type) {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.warningMuted)
                    .border(1.dp, colors.warning.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button) { onApplyAlternativeType(altType) }
                    .padding(horizontal = 10.dp, vertical = 8.dp)
                    .testTag("review_alt_type_${cmd.localId}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.SwapHoriz,
                    contentDescription = null,
                    tint = colors.warning,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Did you mean ${CommandType.displayLabel(altType)}?",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.foreground,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "Switch",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.warning
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        when (cmd.type) {
            CommandType.EDIT_LAST -> {
                if (latestTransaction == null) {
                    Text(
                        "No recent transaction found to edit.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.destructive
                    )
                } else {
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
            }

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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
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

            else -> {
                // Expense, Income, Transfer, Lend, Borrow, Repayment in/out
                val isCredit = cmd.type == CommandType.INCOME || cmd.type == CommandType.REPAYMENT_RECEIVED
                val isPersonType = cmd.type in setOf(
                    CommandType.LEND,
                    CommandType.BORROW,
                    CommandType.REPAYMENT_RECEIVED,
                    CommandType.REPAYMENT_PAID
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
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

                // Inline new category suggestion box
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

                // Payee (expense/income) and Note editable fields
                Spacer(Modifier.height(8.dp))
                if (cmd.type == CommandType.EXPENSE || cmd.type == CommandType.INCOME) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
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

                // Line items expandable section + sum mismatch check
                if (cmd.items.isNotEmpty()) {
                    val pricedItems = cmd.items.filter { it.amountPaise != null }
                    val itemsSum = pricedItems.sumOf { it.amountPaise ?: 0L }
                    val mismatch = cmd.amountPaise != null && pricedItems.size == cmd.items.size && itemsSum > 0L && itemsSum != cmd.amountPaise
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { itemsExpanded = !itemsExpanded }
                            .padding(vertical = 4.dp),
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
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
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
        }
    }
}

@Composable
private fun ReviewInlineAmountField(
    localId: Long,
    amountPaise: Long?,
    isCredit: Boolean,
    missing: Boolean,
    isFirstMissing: Boolean,
    focusRequester: FocusRequester,
    onAmountChange: (Long?) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = XTheme.colors
    var isFocused by remember { mutableStateOf(false) }
    var draftText by remember(localId) {
        mutableStateOf(amountPaise?.let { MoneyUtils.formatRupeesPlain(it) }.orEmpty())
    }
    LaunchedEffect(amountPaise) {
        if (!isFocused) {
            val formatted = amountPaise?.let { MoneyUtils.formatRupeesPlain(it) }.orEmpty()
            if (formatted != draftText) {
                draftText = formatted
            }
        }
    }

    val shape = RoundedCornerShape(8.dp)
    val bgColor = if (missing) colors.warningMuted else colors.background
    val borderColor = when {
        missing -> colors.warning
        isFocused -> colors.ring
        else -> colors.border
    }
    val borderWidth = when {
        missing && (isFirstMissing || isFocused) -> 2.dp
        missing || isFocused -> 1.5.dp
        else -> 1.dp
    }

    Column(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(shape)
            .background(bgColor)
            .border(borderWidth, borderColor, shape)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Amount",
                style = MaterialTheme.typography.labelSmall,
                color = if (missing) colors.warning else colors.mutedForeground
            )
            if (missing) {
                Text(
                    text = "Fill this",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.warning
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "₹",
                style = MaterialTheme.typography.titleMedium.merge(TabularNumberStyle),
                color = when {
                    missing -> colors.warning
                    isCredit -> colors.success
                    else -> colors.foreground
                }
            )
            Box(modifier = Modifier.weight(1f)) {
                if (draftText.isEmpty()) {
                    Text(
                        text = if (missing) "Fill this" else "0",
                        style = MaterialTheme.typography.titleMedium.merge(TabularNumberStyle),
                        color = if (missing) colors.warning.copy(alpha = 0.8f) else colors.mutedForeground
                    )
                }
                BasicTextField(
                    value = draftText,
                    onValueChange = { raw ->
                        draftText = raw
                        val parsed = if (raw.isBlank()) null else MoneyUtils.parseHinglishAmountToPaise(raw)
                        onAmountChange(parsed)
                    },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.titleMedium.merge(TabularNumberStyle).copy(
                        color = if (isCredit && !missing) colors.success else colors.foreground
                    ),
                    cursorBrush = SolidColor(if (missing) colors.warning else colors.foreground),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (isFirstMissing) Modifier.focusRequester(focusRequester) else Modifier)
                        .onFocusChanged { isFocused = it.isFocused }
                        .testTag("review_amount_input_$localId")
                )
            }
        }
    }
}

@Composable
private fun ReviewInlineTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    missing: Boolean,
    isFirstMissing: Boolean,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier
) {
    val colors = XTheme.colors
    var isFocused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(8.dp)
    val bgColor = if (missing) colors.warningMuted else colors.background
    val borderColor = when {
        missing -> colors.warning
        isFocused -> colors.ring
        else -> colors.border
    }
    val borderWidth = when {
        missing && (isFirstMissing || isFocused) -> 2.dp
        missing || isFocused -> 1.5.dp
        else -> 1.dp
    }

    Column(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(shape)
            .background(bgColor)
            .border(borderWidth, borderColor, shape)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (missing) colors.warning else colors.mutedForeground
            )
            if (missing) {
                Text(
                    text = "Fill this",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.warning
                )
            }
        }
        Box(modifier = Modifier.fillMaxWidth()) {
            if (value.isEmpty()) {
                Text(
                    text = if (missing) "Fill this" else placeholder,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (missing) colors.warning.copy(alpha = 0.8f) else colors.mutedForeground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall.copy(
                    fontWeight = FontWeight.Medium,
                    color = colors.foreground
                ),
                cursorBrush = SolidColor(if (missing) colors.warning else colors.foreground),
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (isFirstMissing) Modifier.focusRequester(focusRequester) else Modifier)
                    .onFocusChanged { isFocused = it.isFocused }
            )
        }
    }
}

@Composable
private fun ReviewFieldPill(
    label: String,
    value: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    emptyPlaceholder: String = "Fill this",
    missing: Boolean = false,
    isFirstMissing: Boolean = false,
    focusRequester: FocusRequester? = null
) {
    val colors = XTheme.colors
    val shape = RoundedCornerShape(8.dp)
    val bgColor = if (missing) colors.warningMuted else colors.background
    val borderColor = if (missing) colors.warning else colors.border
    val borderWidth = when {
        missing && isFirstMissing -> 2.dp
        missing -> 1.5.dp
        else -> 1.dp
    }
    val displayText = value?.takeIf { it.isNotBlank() } ?: if (missing) "Fill this" else emptyPlaceholder
    val isEmpty = value.isNullOrBlank()

    Column(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(shape)
            .background(bgColor)
            .border(borderWidth, borderColor, shape)
            .then(
                if (isFirstMissing && focusRequester != null) {
                    Modifier
                        .focusRequester(focusRequester)
                        .focusable()
                } else {
                    Modifier
                }
            )
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (missing) colors.warning else colors.mutedForeground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = displayText,
            style = MaterialTheme.typography.bodySmall.copy(
                fontWeight = if (missing) FontWeight.SemiBold else FontWeight.Medium
            ),
            color = when {
                missing -> colors.warning
                isEmpty -> colors.mutedForeground
                else -> colors.foreground
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
