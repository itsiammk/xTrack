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
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ai.CommandType
import com.example.ai.ProposedCommand
import com.example.data.local.CategoryKind
import com.example.domain.sms.RuleSaveScope
import com.example.domain.sms.SmsInboxMetaCodec
import com.example.domain.sms.SmsParseSource
import com.example.domain.util.MoneyUtils
import com.example.rewards.RewardOfferUi
import com.example.ui.ReviewSession
import com.example.ui.XTrackUiState
import com.example.ui.components.XBadge
import com.example.ui.components.XBadgeVariant
import com.example.ui.components.XButton
import com.example.ui.components.XButtonSize
import com.example.ui.components.XButtonVariant
import com.example.ui.components.XCard
import com.example.ui.components.XDialog
import com.example.ui.components.XInput
import com.example.ui.components.XSegmentedControl
import com.example.ui.components.XSeparator
import com.example.ui.components.XSheet
import com.example.ui.theme.XTheme
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewSheet(
    session: ReviewSession,
    state: XTrackUiState,
    rewardOffers: List<RewardOfferUi> = emptyList(),
    onRefineWithAi: () -> Unit = {},
    onUpdateCommands: (List<ProposedCommand>) -> Unit,
    onConfirm: (RuleSaveScope) -> Unit,
    onNetRefund: (Long) -> Unit = {},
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
    val smsMeta = remember(session.inboxItem.parsedJson, session.inboxItem.smsId) {
        if (session.inboxItem.smsId != null) SmsInboxMetaCodec.extractFromCommandJson(session.inboxItem.parsedJson)
        else null
    }
    var ruleScopeIndex by rememberSaveable(session.inboxItem.id) { mutableIntStateOf(1) } // 0 = just once, 1 = always remember

    var showKeepDialog by rememberSaveable { mutableStateOf(false) }
    var showEditRetryInput by rememberSaveable(session.inboxItem.id) { mutableStateOf(false) }
    var retryText by rememberSaveable(session.inboxItem.id) { mutableStateOf(session.inboxItem.rawText) }

    var pickTypeForId by rememberSaveable { mutableStateOf<Long?>(null) }
    var pickAccountLocalId by rememberSaveable { mutableStateOf<Long?>(null) }
    var pickAccountIsTo by rememberSaveable { mutableStateOf(false) }
    var pickCategoryLocalId by rememberSaveable { mutableStateOf<Long?>(null) }
    var pickCategoryKind by rememberSaveable { mutableStateOf(CategoryKind.EXPENSE) }
    var pickPersonForId by rememberSaveable { mutableStateOf<Long?>(null) }
    var pickDateForId by rememberSaveable { mutableStateOf<Long?>(null) }
    var pickDueTypeForId by rememberSaveable { mutableStateOf<Long?>(null) }
    var pickFrequencyForId by rememberSaveable { mutableStateOf<Long?>(null) }
    var pickRepeatForId by rememberSaveable { mutableStateOf<Long?>(null) }
    var pickEditFieldForId by rememberSaveable { mutableStateOf<Long?>(null) }
    var editTimeForId by rememberSaveable { mutableStateOf<Long?>(null) }
    var pickRewardOfferForId by rememberSaveable { mutableStateOf<Long?>(null) }
    var pickRewardExpiryForId by rememberSaveable { mutableStateOf<Long?>(null) }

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
        if (smsMeta != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val sourceLabel = when (smsMeta.parseSource) {
                    SmsParseSource.GEMINI -> "GEMINI"
                    SmsParseSource.RULE -> "RULE"
                    SmsParseSource.NOTIFICATION -> "NOTIF"
                    else -> "REGEX"
                }
                XBadge(text = sourceLabel, variant = XBadgeVariant.Secondary)
                XBadge(
                    text = "${smsMeta.confidence}%",
                    variant = if (smsMeta.confidence >= 75) XBadgeVariant.Success else XBadgeVariant.Warning
                )
                if (smsMeta.channel == "NOTIFICATION") {
                    XBadge(text = "Notif", variant = XBadgeVariant.Outline)
                }
                if (smsMeta.simSlot >= 0) {
                    XBadge(text = "SIM ${smsMeta.simSlot + 1}", variant = XBadgeVariant.Outline)
                }
                if (smsMeta.sender.isNotBlank()) {
                    Text(
                        text = smsMeta.sender,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.mutedForeground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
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
        if (smsMeta?.refundOriginalTxId != null) {
            val origTxId = smsMeta.refundOriginalTxId
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.primary.copy(alpha = 0.08f))
                    .border(1.dp, colors.primary.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Possible refund match",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.foreground
                    )
                    Text(
                        text = smsMeta.refundHint ?: "Matches a recent expense. Net it off instead of recording income.",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.mutedForeground
                    )
                }
                XButton(
                    onClick = { onNetRefund(origTxId) },
                    size = XButtonSize.Sm,
                    modifier = Modifier.testTag("review_net_refund_button")
                ) {
                    Text("Net off")
                }
            }
        }
        val balanceDiff = smsMeta?.balanceReconcileDiffPaise
        val anomalyAlert = smsMeta?.anomalyAlert
        if ((balanceDiff != null && balanceDiff != 0L) || !anomalyAlert.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.warning.copy(alpha = 0.1f))
                    .border(1.dp, colors.warning.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.WarningAmber,
                    contentDescription = null,
                    tint = colors.warning,
                    modifier = Modifier.size(16.dp)
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (balanceDiff != null && balanceDiff != 0L) {
                        Text(
                            text = "Bank balance differs by ${MoneyUtils.formatInr(abs(balanceDiff))}",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.foreground
                        )
                    }
                    if (!anomalyAlert.isNullOrBlank()) {
                        Text(
                            text = anomalyAlert,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.mutedForeground
                        )
                    }
                }
            }
        }
        if (commands.any { it.isLocalFastDraft } || smsMeta != null) {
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
                    modifier = Modifier.weight(1f).padding(end = 6.dp)
                ) {
                    Icon(
                        imageVector = if (smsMeta != null) Icons.Outlined.Shield else Icons.Outlined.Bolt,
                        contentDescription = null,
                        tint = colors.success,
                        modifier = Modifier.size(16.dp)
                    )
                    Column {
                        Text(
                            text = if (smsMeta != null) "Review parsed SMS" else "Instant offline draft",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.foreground
                        )
                        if (smsMeta != null) {
                            Text(
                                text = "PII scrubbed locally before AI",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.mutedForeground
                            )
                        }
                    }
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
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
            ) {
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
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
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
                        people = state.people,
                        personBalances = state.personBalances,
                        buyItems = state.buyItems,
                        ledgerEntries = state.ledgerEntries,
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
                        onPickAccount = { isTo ->
                            pickAccountLocalId = cmd.localId
                            pickAccountIsTo = isTo
                        },
                        onPickCategory = {
                            val kind = if (cmd.type == CommandType.INCOME) CategoryKind.INCOME else CategoryKind.EXPENSE
                            pickCategoryLocalId = cmd.localId
                            pickCategoryKind = kind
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
                        },
                        onSelectDisambiguatedPerson = { person ->
                            updateOne(cmd.localId) {
                                it.copy(
                                    personId = person.id,
                                    personName = person.name,
                                    personIsNew = false,
                                    ambiguousPeopleNames = emptyList()
                                )
                            }
                        },
                        onToggleSplitPerson = { personName ->
                            updateOne(cmd.localId) { existing ->
                                val next = if (personName in existing.splitPeopleNames) {
                                    existing.splitPeopleNames - personName
                                } else {
                                    existing.splitPeopleNames + personName
                                }
                                existing.copy(splitPeopleNames = next)
                            }
                        },
                        onToggleLinkedBuyId = { buyId ->
                            updateOne(cmd.localId) { it.copy(linkedBuyId = buyId) }
                        },
                        onVoucherSavedChange = { paise ->
                            updateOne(cmd.localId) { it.copy(voucherSavedPaise = paise.coerceAtLeast(0L)) }
                        },
                        onConvertIncomeToRepayment = { cand ->
                            updateOne(cmd.localId) {
                                it.remapToType(CommandType.REPAYMENT_RECEIVED).copy(
                                    personId = cand.personId,
                                    personName = cand.personName,
                                    personIsNew = false,
                                    ambiguousPeopleNames = emptyList()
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

        if (smsMeta != null && confirmable.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            XSegmentedControl(
                options = listOf("Just this once", "Always remember"),
                selectedIndex = ruleScopeIndex,
                onSelect = { ruleScopeIndex = it },
                modifier = Modifier.testTag("review_rule_scope_toggle")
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
                    if (!state.isConfirmingReview) {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        val scope = if (smsMeta != null && ruleScopeIndex == 0) {
                            RuleSaveScope.JUST_THIS_ONCE
                        } else {
                            RuleSaveScope.ALWAYS_APPLY
                        }
                        onConfirm(scope)
                    }
                },
                enabled = allValid && !state.isConfirmingReview,
                modifier = Modifier.testTag("review_confirm_button")
            ) {
                val n = confirmable.size
                Text(
                    when {
                        state.isConfirmingReview -> "Saving…"
                        n == 1 -> "Confirm 1 entry"
                        else -> "Confirm $n entries"
                    }
                )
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
        pickAccountForId = pickAccountLocalId?.let { it to pickAccountIsTo },
        onDismissAccountPicker = { pickAccountLocalId = null },
        pickCategoryForId = pickCategoryLocalId?.let { it to pickCategoryKind },
        onDismissCategoryPicker = { pickCategoryLocalId = null },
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
