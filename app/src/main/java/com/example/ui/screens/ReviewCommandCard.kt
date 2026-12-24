package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ai.CommandType
import com.example.ai.ProposedCommand
import com.example.data.local.BuyItemEntity
import com.example.data.local.LedgerEntryEntity
import com.example.data.local.PersonEntity
import com.example.data.local.TransactionEntity
import com.example.domain.AutoOffsetCandidate
import com.example.ui.components.XBadge
import com.example.ui.components.XBadgeVariant
import com.example.ui.components.XCard
import com.example.ui.theme.XTheme

@Composable
internal fun ReviewCommandCard(
    cmd: ProposedCommand,
    todayEpochDay: Long,
    emptyRequired: List<String>,
    focusedField: String?,
    focusRequester: FocusRequester,
    latestTransaction: TransactionEntity?,
    people: List<PersonEntity> = emptyList(),
    personBalances: Map<Long, Long> = emptyMap(),
    buyItems: List<BuyItemEntity> = emptyList(),
    ledgerEntries: List<LedgerEntryEntity> = emptyList(),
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
    onUseOtherCategory: () -> Unit,
    onSelectDisambiguatedPerson: (PersonEntity) -> Unit = {},
    onToggleSplitPerson: (String) -> Unit = {},
    onToggleLinkedBuyId: (Long?) -> Unit = {},
    onVoucherSavedChange: (Long) -> Unit = {},
    onConvertIncomeToRepayment: (AutoOffsetCandidate) -> Unit = {}
) {
    val colors = XTheme.colors
    var itemsExpanded by rememberSaveable(cmd.localId) { mutableStateOf(false) }
    val typeLabel = CommandType.displayLabel(cmd.type)

    XCard(contentPadding = 12.dp) {
        // Header row: type badge + "Change type" link + flags + remove
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            XBadge(text = typeLabel, variant = XBadgeVariant.Default)
            Box(
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(role = Role.Button, onClick = onChangeTypeClick)
                    .padding(horizontal = 6.dp)
                    .testTag("review_change_type_${cmd.localId}"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Change type",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                    color = colors.mutedForeground,
                    textDecoration = TextDecoration.Underline
                )
            }
            if (cmd.possibleDuplicate) {
                XBadge(
                    text = "Duplicate?",
                    variant = XBadgeVariant.Warning,
                    leadingIcon = Icons.Outlined.WarningAmber
                )
            }
            if (cmd.dateEpochDay != null && cmd.dateEpochDay > todayEpochDay && cmd.type == CommandType.EXPENSE) {
                XBadge(text = "Future", variant = XBadgeVariant.Outline)
            }
            Spacer(Modifier.weight(1f))
            IconButton(
                onClick = onRemove,
                modifier = Modifier
                    .size(48.dp)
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

        if (cmd.understood.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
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

        val altType = cmd.alternativeType
        if (cmd.confidence < 0.8 && !altType.isNullOrBlank() && altType != cmd.type) {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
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

        Spacer(Modifier.height(8.dp))

        when (cmd.type) {
            CommandType.EDIT_LAST -> ReviewEditLastBody(
                cmd = cmd,
                latestTransaction = latestTransaction,
                emptyRequired = emptyRequired,
                focusedField = focusedField,
                focusRequester = focusRequester,
                onEditValueChange = onEditValueChange,
                onPickEditField = onPickEditField
            )

            CommandType.BUY_ITEM,
            CommandType.TODO,
            CommandType.REMINDER,
            CommandType.RECURRING,
            CommandType.REWARD_REDEEM -> ReviewPlanAndRewardBody(
                cmd = cmd,
                emptyRequired = emptyRequired,
                focusedField = focusedField,
                focusRequester = focusRequester,
                onAmountChange = onAmountChange,
                onTitleChange = onTitleChange,
                onNoteChange = onNoteChange,
                onRewardCodeChange = onRewardCodeChange,
                onPickAccount = onPickAccount,
                onPickCategory = onPickCategory,
                onPickDate = onPickDate,
                onPickDueType = onPickDueType,
                onPickFrequency = onPickFrequency,
                onPickRepeat = onPickRepeat,
                onPickTime = onPickTime,
                onPickRewardOffer = onPickRewardOffer,
                onPickRewardExpiry = onPickRewardExpiry
            )

            else -> ReviewMoneyAndPersonBody(
                cmd = cmd,
                emptyRequired = emptyRequired,
                focusedField = focusedField,
                focusRequester = focusRequester,
                itemsExpanded = itemsExpanded,
                onToggleItemsExpanded = { itemsExpanded = !itemsExpanded },
                people = people,
                personBalances = personBalances,
                buyItems = buyItems,
                ledgerEntries = ledgerEntries,
                onAmountChange = onAmountChange,
                onPayeeChange = onPayeeChange,
                onNoteChange = onNoteChange,
                onPickAccount = onPickAccount,
                onPickCategory = onPickCategory,
                onPickPerson = onPickPerson,
                onPickDate = onPickDate,
                onAcceptNewCategory = onAcceptNewCategory,
                onUseOtherCategory = onUseOtherCategory,
                onSelectDisambiguatedPerson = onSelectDisambiguatedPerson,
                onToggleSplitPerson = onToggleSplitPerson,
                onToggleLinkedBuyId = onToggleLinkedBuyId,
                onVoucherSavedChange = onVoucherSavedChange,
                onConvertIncomeToRepayment = onConvertIncomeToRepayment
            )
        }
    }
}
