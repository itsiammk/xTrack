package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.example.ai.CommandType
import com.example.ai.ProposedCommand
import com.example.data.local.CategoryKind
import com.example.rewards.RewardOfferUi
import com.example.ui.ReviewSession
import com.example.ui.XTrackUiState
import com.example.ui.components.XButton
import com.example.ui.components.XButtonSize
import com.example.ui.components.XButtonVariant
import com.example.ui.components.XCard
import com.example.ui.components.XDialog
import com.example.ui.components.XInput
import com.example.ui.components.XSeparator
import com.example.ui.components.XSheet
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

    var pickTypeForId by remember { mutableStateOf<Long?>(null) }
    var pickAccountForId by remember { mutableStateOf<Pair<Long, Boolean>?>(null) }
    var pickCategoryForId by remember { mutableStateOf<Pair<Long, String>?>(null) }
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
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .clickable(onClick = onFileManually)
                            .padding(horizontal = 4.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Text(
                            text = "Or file manually",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.mutedForeground,
                            textDecoration = TextDecoration.Underline
                        )
                    }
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
                        todayEpochDay = state.todayEpochDay,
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

    ReviewPickersHost(
        commands = commands,
        state = state,
        rewardOffers = rewardOffers,
        pickTypeForId = pickTypeForId,
        onDismissTypePicker = { pickTypeForId = null },
        pickAccountForId = pickAccountForId,
        onDismissAccountPicker = { pickAccountForId = null },
        pickCategoryForId = pickCategoryForId,
        onDismissCategoryPicker = { pickCategoryForId = null },
        pickPersonForId = pickPersonForId,
        onDismissPersonPicker = { pickPersonForId = null },
        pickDateForId = pickDateForId,
        onRequestDatePicker = { pickDateForId = it },
        onDismissDatePicker = { pickDateForId = null },
        pickDueTypeForId = pickDueTypeForId,
        onDismissDueTypePicker = { pickDueTypeForId = null },
        pickFrequencyForId = pickFrequencyForId,
        onDismissFrequencyPicker = { pickFrequencyForId = null },
        pickRepeatForId = pickRepeatForId,
        onDismissRepeatPicker = { pickRepeatForId = null },
        pickEditFieldForId = pickEditFieldForId,
        onDismissEditFieldPicker = { pickEditFieldForId = null },
        editTimeForId = editTimeForId,
        onDismissTimePicker = { editTimeForId = null },
        pickRewardOfferForId = pickRewardOfferForId,
        onDismissRewardOfferPicker = { pickRewardOfferForId = null },
        pickRewardExpiryForId = pickRewardExpiryForId,
        onDismissRewardExpiryPicker = { pickRewardExpiryForId = null },
        onRemapCommandLocally = ::remapCommandLocally,
        onUpdateOne = ::updateOne,
        onCreateCategoryQuick = onCreateCategoryQuick,
        onCreatePersonQuick = onCreatePersonQuick
    )
}
