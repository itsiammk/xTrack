package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Stars
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.CardMilestoneHint
import com.example.rewards.RewardFilter
import com.example.rewards.RewardRedemptionEntity
import com.example.rewards.RewardsOverlayController
import com.example.rewards.RewardsUiState
import com.example.rewards.rewardsTabItems
import com.example.ui.components.XBadge
import com.example.ui.components.XBadgeVariant
import com.example.ui.components.XCard
import com.example.ui.components.XInput
import com.example.ui.theme.XTheme

@Composable
fun PerksScreen(
    rewardsState: RewardsUiState,
    rewardsOverlay: RewardsOverlayController,
    milestoneHints: List<CardMilestoneHint> = emptyList(),
    onSelectRewardFilter: (RewardFilter) -> Unit,
    onMoveRewardAccount: (Long, Int) -> Unit,
    onDecryptRewardCode: suspend (RewardRedemptionEntity) -> String?,
    onToggleRewardCodeUsed: (RewardRedemptionEntity, Boolean) -> Unit,
    onRewardToast: (String) -> Unit,
    onOpenSettings: () -> Unit
) {
    val colors = XTheme.colors
    val dimens = XTheme.dimens
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var historyExpanded by rememberSaveable { mutableStateOf(false) }

    val longSetSaver = remember {
        listSaver<Set<Long>, Long>(
            save = { it.toList() },
            restore = { it.toSet() }
        )
    }
    var collapsedAccounts by rememberSaveable(stateSaver = longSetSaver) { mutableStateOf(emptySet()) }
    var collapsedCards by rememberSaveable(stateSaver = longSetSaver) { mutableStateOf(emptySet()) }

    val effectiveQuery = if (searchOpen) searchQuery.trim() else ""
    val headerItemCount = 1 + (if (searchOpen) 1 else 0) + (if (milestoneHints.isNotEmpty()) 1 else 0)

    BoxWithConstraints(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = dimens.maxContentWidth),
            contentPadding = PaddingValues(
                start = dimens.screenHorizontalPad,
                end = dimens.screenHorizontalPad,
                top = dimens.screenTopPad,
                bottom = dimens.screenBottomPad
            ),
            verticalArrangement = Arrangement.spacedBy(dimens.sectionSpacing)
        ) {
            item(key = "perks_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Perks",
                            style = MaterialTheme.typography.titleLarge,
                            color = colors.foreground
                        )
                        Text(
                            text = "Card rewards, milestone targets & encrypted vouchers",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.mutedForeground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                searchOpen = !searchOpen
                                if (!searchOpen) searchQuery = ""
                            },
                            modifier = Modifier.size(48.dp).testTag("perks_search_toggle")
                        ) {
                            Icon(
                                imageVector = if (searchOpen) Icons.Outlined.Close else Icons.Outlined.Search,
                                contentDescription = if (searchOpen) "Close perks search" else "Search perks",
                                tint = if (searchOpen) colors.primary else colors.foreground
                            )
                        }
                        IconButton(
                            onClick = onOpenSettings,
                            modifier = Modifier.size(48.dp).testTag("perks_settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Settings,
                                contentDescription = "Open Settings",
                                tint = colors.foreground
                            )
                        }
                    }
                }
            }

            if (searchOpen) {
                item(key = "perks_search_bar") {
                    XInput(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = "Search cards, accounts, offers…",
                        leadingContent = {
                            Icon(
                                Icons.Outlined.Search,
                                contentDescription = null,
                                tint = colors.mutedForeground,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        trailingContent = if (searchQuery.isNotEmpty()) {
                            {
                                IconButton(
                                    onClick = { searchQuery = "" },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.Close,
                                        contentDescription = "Clear search",
                                        tint = colors.mutedForeground,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        } else null,
                        modifier = Modifier.fillMaxWidth().testTag("perks_search_input")
                    )
                }
            }

            if (milestoneHints.isNotEmpty()) {
                item(key = "perks_milestones_strip") {
                    XCard(contentPadding = dimens.cardPadding) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Stars,
                                    contentDescription = null,
                                    tint = colors.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Card milestones & planned spends",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = colors.foreground
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                milestoneHints.forEach { hint ->
                                    Column(
                                        modifier = Modifier
                                            .widthIn(min = 175.dp, max = 250.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(colors.secondary.copy(alpha = 0.55f))
                                            .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = hint.card.name,
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                                color = colors.foreground,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            if (hint.availableValueInr > 0L) {
                                                XBadge(
                                                    text = "₹${hint.availableValueInr}",
                                                    variant = XBadgeVariant.Success
                                                )
                                            }
                                        }
                                        Text(
                                            text = hint.hintText,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.mutedForeground,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            rewardsTabItems(
                headerItemCount = headerItemCount,
                state = rewardsState,
                listState = listState,
                coroutineScope = scope,
                collapsedAccounts = collapsedAccounts,
                collapsedCards = collapsedCards,
                historyExpanded = historyExpanded,
                onToggleAccountCollapsed = { id ->
                    collapsedAccounts = if (id in collapsedAccounts) collapsedAccounts - id else collapsedAccounts + id
                },
                onEnsureAccountExpanded = { id ->
                    if (id in collapsedAccounts) collapsedAccounts = collapsedAccounts - id
                },
                onToggleCardCollapsed = { id ->
                    collapsedCards = if (id in collapsedCards) collapsedCards - id else collapsedCards + id
                },
                onToggleHistoryExpanded = { historyExpanded = !historyExpanded },
                onSelectFilter = onSelectRewardFilter,
                onAddAccount = { rewardsOverlay.openAddAccount() },
                onAddCardForAccount = { accId -> rewardsOverlay.openAddCard(accId) },
                onAddOfferForCard = { cardId -> rewardsOverlay.openAddOffer(cardId) },
                onEditAccount = { rewardsOverlay.openEditAccount(it) },
                onDuplicateAccountBlueprint = { rewardsOverlay.duplicatingAccount = it },
                onMoveAccount = onMoveRewardAccount,
                onDeleteAccount = { rewardsOverlay.confirmDeleteAccount = it },
                onEditCard = { rewardsOverlay.openEditCard(it) },
                onDeleteCard = { rewardsOverlay.confirmDeleteCard = it },
                onEditOffer = { rewardsOverlay.openEditOffer(it) },
                onDuplicateOfferToCard = { rewardsOverlay.duplicatingOffer = it },
                onDeleteOffer = { rewardsOverlay.confirmDeleteOffer = it },
                onRedeemOffer = { rewardsOverlay.redeemingOffer = it },
                onOpenOfferDetail = { rewardsOverlay.detailOfferId = it.offer.id },
                onDecryptCode = onDecryptRewardCode,
                onToggleCodeUsed = onToggleRewardCodeUsed,
                onToast = onRewardToast,
                searchQuery = effectiveQuery,
                onOpenBlueprint = { acc, tab -> rewardsOverlay.openBlueprintSheet(acc, tab) }
            )
        }
    }
}
