package com.example.rewards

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.CardGiftcard
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.util.MoneyUtils
import com.example.ui.components.XCard
import com.example.ui.components.XChip
import com.example.ui.components.XEmptyState
import com.example.ui.components.privacyMaskedMoney
import com.example.ui.theme.XTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Emits all LazyColumn items for the Plan -> Rewards tab.
 * Designed to plug cleanly into the existing PlanScreen LazyColumn without nested vertical scrolls.
 */
fun LazyListScope.rewardsTabItems(
    headerItemCount: Int,
    state: RewardsUiState,
    listState: LazyListState,
    coroutineScope: CoroutineScope,
    collapsedAccounts: Set<Long>,
    collapsedCards: Set<Long>,
    historyExpanded: Boolean,
    onToggleAccountCollapsed: (Long) -> Unit,
    onEnsureAccountExpanded: (Long) -> Unit,
    onToggleCardCollapsed: (Long) -> Unit,
    onToggleHistoryExpanded: () -> Unit,
    onSelectFilter: (RewardFilter) -> Unit,
    onAddAccount: () -> Unit,
    onAddCardForAccount: (Long) -> Unit,
    onAddOfferForCard: (Long) -> Unit,
    onEditAccount: (RewardAccountEntity) -> Unit,
    onDuplicateAccountBlueprint: (RewardAccountUi) -> Unit,
    onMoveAccount: (Long, Int) -> Unit,
    onDeleteAccount: (RewardAccountEntity) -> Unit,
    onEditCard: (RewardCardEntity) -> Unit,
    onDeleteCard: (RewardCardEntity) -> Unit,
    onEditOffer: (RewardOfferEntity) -> Unit,
    onDuplicateOfferToCard: (RewardOfferUi) -> Unit = {},
    onDeleteOffer: (RewardOfferEntity) -> Unit,
    onRedeemOffer: (RewardOfferUi) -> Unit,
    onOpenOfferDetail: (RewardOfferUi) -> Unit,
    onDecryptCode: suspend (RewardRedemptionEntity) -> String?,
    onToggleCodeUsed: (RewardRedemptionEntity, Boolean) -> Unit,
    onToast: (String) -> Unit,
    searchQuery: String = "",
    onOpenBlueprint: (RewardAccountEntity?, Int) -> Unit = { _, _ -> }
) {
    // Cold-start empty state: no accounts yet
    if (state.accounts.isEmpty()) {
        item(key = "rewards_empty") {
            XEmptyState(
                icon = Icons.Outlined.AccountBalance,
                title = "No reward accounts yet",
                description = "Add an account & card to track monthly, quarterly, or yearly card perks and encrypted voucher codes.",
                actionLabel = "Add your first account",
                onAction = onAddAccount
            )
            Spacer(Modifier.height(8.dp))
            XChip(
                label = "Import Blueprint ID",
                selected = false,
                onClick = { onOpenBlueprint(null, 1) },
                leadingIcon = Icons.Outlined.QrCode2,
                modifier = Modifier.testTag("rewards_empty_import_blueprint")
            )
        }
        return
    }

    val hasAnyOffers = state.allOffersUi.isNotEmpty()
    val filter = state.selectedFilter
    val trimmedQuery = searchQuery.trim().lowercase()
    val isSearching = trimmedQuery.isNotEmpty()
    val isFilteredTree = isSearching || (filter != RewardFilter.ALL && filter != RewardFilter.UNUSED_CODES)

    fun matchesQuery(offerUi: RewardOfferUi): Boolean {
        if (!isSearching) return true
        val hay = listOf(
            offerUi.offer.title,
            offerUi.offer.notes,
            offerUi.card.name,
            offerUi.account.name
        ).joinToString(" ").lowercase()
        return trimmedQuery in hay
    }

    // Hide empty chrome (summary, strip, filters) until at least 1 offer exists
    val accountHeaderIndices = mutableMapOf<Long, Int>()
    var runningIndex = headerItemCount

    if (hasAnyOffers) {
        // 1. Summary card
        item(key = "rewards_summary") {
            RewardsSummaryCard(
                state = state,
                onSelectFilter = onSelectFilter
            )
        }
        runningIndex += 1

        // 2. Account strip (auto-expands & scrolls to tapped account)
        if (filter != RewardFilter.UNUSED_CODES) {
            item(key = "rewards_account_strip") {
                RewardsAccountStrip(
                    accounts = state.accounts,
                    onSelectAccount = { accId ->
                        onEnsureAccountExpanded(accId)
                        if (filter != RewardFilter.ALL) {
                            onSelectFilter(RewardFilter.ALL)
                        }
                        val target = accountHeaderIndices[accId]
                        if (target != null) {
                            coroutineScope.launch {
                                listState.animateScrollToItem(target)
                            }
                        }
                    }
                )
            }
            runningIndex += 1
        }

        // 3. Filter chips (including first-class Unused codes filter)
        item(key = "rewards_filters") {
            RewardsFilterRow(
                selected = filter,
                missedCount = state.missedCount,
                unusedCodesCount = state.unusedCodes.size,
                onSelect = onSelectFilter
            )
        }
        runningIndex += 1
        // Blueprint ID toolbar row (always handy to share or import reward infrastructure)
        item(key = "rewards_blueprint_bar") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                XChip(
                    label = "Share Blueprint",
                    selected = false,
                    onClick = { onOpenBlueprint(null, 0) },
                    leadingIcon = Icons.Outlined.QrCode2,
                    modifier = Modifier.testTag("rewards_share_blueprint_chip")
                )
                XChip(
                    label = "Import ID",
                    selected = false,
                    onClick = { onOpenBlueprint(null, 1) },
                    modifier = Modifier.testTag("rewards_import_blueprint_chip")
                )
            }
        }
        runningIndex += 1
    } else {
        item(key = "rewards_setup_hint") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Tap + on an account to add a card, then + on a card to add recurring offers.",
                    style = MaterialTheme.typography.bodySmall,
                    color = XTheme.colors.mutedForeground,
                    modifier = Modifier.padding(vertical = 2.dp)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    XChip(
                        label = "Share Blueprint",
                        selected = false,
                        onClick = { onOpenBlueprint(null, 0) },
                        leadingIcon = Icons.Outlined.QrCode2
                    )
                    XChip(
                        label = "Import ID",
                        selected = false,
                        onClick = { onOpenBlueprint(null, 1) }
                    )
                }
            }
        }
        runningIndex += 1
    }

    // Dedicated Unused Codes view when UNUSED_CODES filter is active
    if (hasAnyOffers && filter == RewardFilter.UNUSED_CODES) {
        val visibleUnusedCodes = if (isSearching) {
            state.unusedCodes.filter { matchesQuery(it.offerUi) }
        } else {
            state.unusedCodes
        }
        if (visibleUnusedCodes.isEmpty()) {
            item(key = "rewards_no_unused_codes") {
                XEmptyState(
                    icon = Icons.Outlined.Lock,
                    title = if (isSearching) "No matching unused codes" else "No unused codes right now",
                    description = if (isSearching) "Try a different keyword." else "Saved voucher codes marked as Not used will appear here for quick reveal and copy.",
                    actionLabel = if (isSearching) null else "Show all",
                    onAction = if (isSearching) null else ({ onSelectFilter(RewardFilter.ALL) })
                )
            }
        } else {
            items(visibleUnusedCodes, key = { "reward_unused_${it.redemption.id}" }) { codeUi ->
                UnusedCodeCard(
                    modifier = Modifier.animateItem(),
                    item = codeUi,
                    onDecryptCode = onDecryptCode,
                    onToggleCodeUsed = onToggleCodeUsed,
                    onOpenOfferDetail = onOpenOfferDetail,
                    onToast = onToast
                )
            }
        }
    } else {
        // 4. Distinct horizontal Expiring soon carousel (shown on All view when not searching)
        if (hasAnyOffers && !isSearching && filter == RewardFilter.ALL && state.expiringSoonOffers.isNotEmpty()) {
            item(key = "rewards_expiring_carousel") {
                ExpiringSoonCarousel(
                    offers = state.expiringSoonOffers,
                    onRedeem = onRedeemOffer,
                    onOpenDetail = onOpenOfferDetail
                )
            }
            runningIndex += 1
        }

        // 5. Account -> Card -> Offer tree
        val visibleAccounts = if (isFilteredTree) {
            state.accounts.mapNotNull { accUi ->
                val accountMatchesSearch = isSearching && (trimmedQuery in accUi.account.name.lowercase())
                val filteredCards = accUi.cards.mapNotNull { cardUi ->
                    val cardMatchesSearch = isSearching && (trimmedQuery in cardUi.card.name.lowercase())
                    val matching = cardUi.offers.filter { offerUi ->
                        matchesRewardFilter(offerUi, filter) &&
                            (!isSearching || accountMatchesSearch || cardMatchesSearch || matchesQuery(offerUi))
                    }
                    if (matching.isEmpty()) null else cardUi.copy(offers = matching)
                }
                if (filteredCards.isEmpty()) null else accUi.copy(cards = filteredCards)
            }
        } else {
            state.accounts
        }

        if (isFilteredTree && visibleAccounts.isEmpty()) {
            val filterLabel = when (filter) {
                RewardFilter.AVAILABLE -> "available"
                RewardFilter.EXPIRING -> "expiring"
                RewardFilter.REDEEMED -> "redeemed"
                RewardFilter.MISSED -> "missed"
                else -> "matching"
            }
            item(key = "rewards_filter_empty") {
                XEmptyState(
                    icon = Icons.Outlined.CardGiftcard,
                    title = if (isSearching) "No matching rewards" else "No $filterLabel offers right now",
                    description = if (isSearching) "Try another card, account, or offer keyword." else "Try switching back to All to see your cards and offers.",
                    actionLabel = if (isSearching) null else "Show all",
                    onAction = if (isSearching) null else ({ onSelectFilter(RewardFilter.ALL) })
                )
            }
        } else {
            visibleAccounts.forEachIndexed { accIndex, accUi ->
                accountHeaderIndices[accUi.account.id] = runningIndex
                // Auto-expand when a specific filter is active so matching offers are immediately visible
                val accCollapsed = !isFilteredTree && (accUi.account.id in collapsedAccounts)

                item(key = "reward_acc_${accUi.account.id}") {
                    RewardAccountHeaderRow(
                        accountUi = accUi,
                        collapsed = accCollapsed,
                        canMoveUp = !isFilteredTree && accIndex > 0,
                        canMoveDown = !isFilteredTree && accIndex < visibleAccounts.lastIndex,
                        onToggleCollapse = { onToggleAccountCollapsed(accUi.account.id) },
                        onAddCard = { onAddCardForAccount(accUi.account.id) },
                        onEdit = { onEditAccount(accUi.account) },
                        onDuplicateBlueprint = { onDuplicateAccountBlueprint(accUi) },
                        onShareBlueprint = { onOpenBlueprint(accUi.account, 0) },
                        onMoveUp = { onMoveAccount(accUi.account.id, -1) },
                        onMoveDown = { onMoveAccount(accUi.account.id, +1) },
                        onDelete = { onDeleteAccount(accUi.account) }
                    )
                }
                runningIndex += 1

                if (!accCollapsed) {
                    if (accUi.cards.isEmpty()) {
                        item(key = "reward_acc_empty_${accUi.account.id}") {
                            Text(
                                text = "No cards yet · tap + to add a card",
                                style = MaterialTheme.typography.bodySmall,
                                color = XTheme.colors.mutedForeground,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onAddCardForAccount(accUi.account.id) }
                                    .padding(horizontal = 14.dp, vertical = 6.dp)
                            )
                        }
                        runningIndex += 1
                    } else {
                        accUi.cards.forEach { cardUi ->
                            val cardCollapsed = !isFilteredTree && (cardUi.card.id in collapsedCards)
                            item(key = "reward_card_${cardUi.card.id}") {
                                RewardCardHeaderRow(
                                    cardUi = cardUi,
                                    collapsed = cardCollapsed,
                                    onToggleCollapse = { onToggleCardCollapsed(cardUi.card.id) },
                                    onAddOffer = { onAddOfferForCard(cardUi.card.id) },
                                    onEdit = { onEditCard(cardUi.card) },
                                    onDelete = { onDeleteCard(cardUi.card) }
                                )
                            }
                            runningIndex += 1

                            if (!cardCollapsed) {
                                if (cardUi.offers.isEmpty()) {
                                    item(key = "reward_card_empty_${cardUi.card.id}") {
                                        Text(
                                            text = "No offers yet · tap + to add an offer",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = XTheme.colors.mutedForeground,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable { onAddOfferForCard(cardUi.card.id) }
                                                .padding(start = 24.dp, end = 12.dp, top = 4.dp, bottom = 6.dp)
                                        )
                                    }
                                    runningIndex += 1
                                } else {
                                    items(cardUi.offers, key = { "reward_offer_${it.offer.id}" }) { offerUi ->
                                        RewardOfferRow(
                                            modifier = Modifier.animateItem(),
                                            offerUi = offerUi,
                                            onCheckboxClick = {
                                                if (offerUi.status == RewardOfferStatus.REDEEMED) {
                                                    onOpenOfferDetail(offerUi)
                                                } else {
                                                    onRedeemOffer(offerUi)
                                                }
                                            },
                                            onRowClick = { onOpenOfferDetail(offerUi) },
                                            onEdit = { onEditOffer(offerUi.offer) },
                                            onDuplicateToCard = { onDuplicateOfferToCard(offerUi) },
                                            onDelete = { onDeleteOffer(offerUi.offer) }
                                        )
                                    }
                                    runningIndex += cardUi.offers.size
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // 6. Collapsible Completed history (same pattern as Reminders)
    if (state.completedHistory.isNotEmpty()) {
        item(key = "rewards_history_header") {
            val colors = XTheme.colors
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clickable(onClick = onToggleHistoryExpanded)
                    .padding(vertical = 8.dp)
                    .testTag("rewards_history_toggle"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Completed history (${state.completedHistory.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.mutedForeground
                )
                Icon(
                    imageVector = if (historyExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = if (historyExpanded) "Collapse history" else "Expand history",
                    tint = colors.mutedForeground
                )
            }
        }
        if (historyExpanded) {
            items(state.completedHistory, key = { "reward_hist_${it.redemption.id}" }) { item ->
                RewardHistoryRow(
                    modifier = Modifier.animateItem(),
                    item = item,
                    onClick = {
                        state.allOffersUi.firstOrNull { it.offer.id == item.offer.id }?.let(onOpenOfferDetail)
                    }
                )
            }
        }
    }
}

private fun matchesRewardFilter(offerUi: RewardOfferUi, filter: RewardFilter): Boolean = when (filter) {
    RewardFilter.ALL -> true
    RewardFilter.AVAILABLE -> offerUi.offer.isActive &&
        (offerUi.status == RewardOfferStatus.AVAILABLE || offerUi.status == RewardOfferStatus.EXPIRING_SOON)
    RewardFilter.EXPIRING -> offerUi.offer.isActive && offerUi.status == RewardOfferStatus.EXPIRING_SOON
    RewardFilter.REDEEMED -> offerUi.status == RewardOfferStatus.REDEEMED
    RewardFilter.MISSED -> offerUi.offer.isActive && offerUi.missedPreviousCycle
    RewardFilter.UNUSED_CODES -> offerUi.unusedCodesCount > 0
}

@Composable
private fun RewardsSummaryCard(
    state: RewardsUiState,
    onSelectFilter: (RewardFilter) -> Unit
) {
    val colors = XTheme.colors
    val progress = if (state.totalActiveCount > 0) {
        (state.redeemedCount.toFloat() / state.totalActiveCount.toFloat()).coerceIn(0f, 1f)
    } else 0f

    XCard(modifier = Modifier.testTag("rewards_summary_card")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SummaryStatChip(
                label = "Available",
                count = state.availableCount,
                accentColor = colors.foreground,
                selected = state.selectedFilter == RewardFilter.AVAILABLE,
                onClick = {
                    onSelectFilter(
                        if (state.selectedFilter == RewardFilter.AVAILABLE) RewardFilter.ALL else RewardFilter.AVAILABLE
                    )
                },
                modifier = Modifier.weight(1f).testTag("reward_stat_available")
            )
            SummaryStatChip(
                label = "Redeemed",
                count = state.redeemedCount,
                accentColor = colors.success,
                selected = state.selectedFilter == RewardFilter.REDEEMED,
                onClick = {
                    onSelectFilter(
                        if (state.selectedFilter == RewardFilter.REDEEMED) RewardFilter.ALL else RewardFilter.REDEEMED
                    )
                },
                modifier = Modifier.weight(1f).testTag("reward_stat_redeemed")
            )
            SummaryStatChip(
                label = "Expiring",
                count = state.expiringCount,
                accentColor = colors.warning,
                selected = state.selectedFilter == RewardFilter.EXPIRING,
                onClick = {
                    onSelectFilter(
                        if (state.selectedFilter == RewardFilter.EXPIRING) RewardFilter.ALL else RewardFilter.EXPIRING
                    )
                },
                modifier = Modifier.weight(1f).testTag("reward_stat_expiring")
            )
            SummaryStatChip(
                label = "Missed",
                count = state.missedCount,
                accentColor = colors.destructive,
                selected = state.selectedFilter == RewardFilter.MISSED,
                onClick = {
                    onSelectFilter(
                        if (state.selectedFilter == RewardFilter.MISSED) RewardFilter.ALL else RewardFilter.MISSED
                    )
                },
                modifier = Modifier.weight(1f).testTag("reward_stat_missed")
            )
        }

        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${state.redeemedCount} of ${state.totalActiveCount} redeemed this cycle",
                style = MaterialTheme.typography.labelMedium,
                color = colors.foreground
            )
            Text(
                text = "${(progress * 100).toInt()}%",
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum"
                ),
                color = colors.mutedForeground
            )
        }
        Spacer(Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(colors.secondary)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress)
                    .height(6.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(colors.success)
            )
        }

        if (state.hasAnyValueEntered) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Redeemed this year ${privacyMaskedMoney("₹${MoneyUtils.groupIndian(state.redeemedThisYearInr)}")} · Missed ${privacyMaskedMoney("₹${MoneyUtils.groupIndian(state.missedThisYearInr)}")}",
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = colors.mutedForeground
            )
        }
    }
}

@Composable
private fun SummaryStatChip(
    label: String,
    count: Int,
    accentColor: Color,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = XTheme.colors
    val bg = if (selected) accentColor.copy(alpha = 0.16f) else colors.secondary
    val border = if (selected) accentColor else colors.border
    Column(
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.Bold,
                fontFeatureSettings = "tnum"
            ),
            color = accentColor
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = colors.mutedForeground,
            maxLines = 1
        )
    }
}

@Composable
private fun RewardsAccountStrip(
    accounts: List<RewardAccountUi>,
    onSelectAccount: (Long) -> Unit
) {
    val colors = XTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        accounts.forEach { acc ->
            val summary = buildString {
                append(acc.account.name)
                append(" · ")
                append("${acc.availableCount} available")
                if (acc.expiringCount > 0) {
                    append(" · ${acc.expiringCount} expiring")
                }
            }
            Row(
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(colors.card)
                    .border(
                        width = 1.dp,
                        color = if (acc.expiringCount > 0) colors.warning.copy(alpha = 0.55f) else colors.border,
                        shape = RoundedCornerShape(999.dp)
                    )
                    .clickable { onSelectAccount(acc.account.id) }
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .testTag("reward_account_strip_${acc.account.id}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.AccountBalance,
                    contentDescription = null,
                    tint = colors.mutedForeground,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = summary,
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.foreground
                )
            }
        }
    }
}

@Composable
private fun RewardsFilterRow(
    selected: RewardFilter,
    missedCount: Int,
    unusedCodesCount: Int,
    onSelect: (RewardFilter) -> Unit
) {
    val chips = buildList {
        add(RewardFilter.ALL to "All")
        add(RewardFilter.AVAILABLE to "Available")
        add(RewardFilter.EXPIRING to "Expiring")
        add(RewardFilter.REDEEMED to "Redeemed")
        if (unusedCodesCount > 0 || selected == RewardFilter.UNUSED_CODES) {
            add(RewardFilter.UNUSED_CODES to "Unused codes ($unusedCodesCount)")
        }
        if (missedCount > 0 || selected == RewardFilter.MISSED) {
            add(RewardFilter.MISSED to "Missed")
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        chips.forEach { (filter, label) ->
            XChip(
                label = label,
                selected = selected == filter,
                onClick = { onSelect(filter) },
                modifier = Modifier.testTag("reward_filter_${filter.name.lowercase()}")
            )
        }
    }
}
