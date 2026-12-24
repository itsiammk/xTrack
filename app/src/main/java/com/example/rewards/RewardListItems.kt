package com.example.rewards

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.util.DateUtils
import com.example.domain.util.MoneyUtils
import com.example.ui.components.XBadge
import com.example.ui.components.XBadgeVariant
import com.example.ui.components.XButton
import com.example.ui.components.XButtonSize
import com.example.ui.components.XButtonVariant
import com.example.ui.components.XCard
import com.example.ui.components.XCheckbox
import com.example.ui.components.XSeparator
import com.example.ui.components.XSwitch
import com.example.ui.components.privacyMaskedMoney
import com.example.ui.components.rememberXHaptics
import com.example.ui.theme.XTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Distinct compact horizontal strip for urgent offers expiring within 7 days. */
@Composable
fun ExpiringSoonCarousel(
    offers: List<RewardOfferUi>,
    onRedeem: (RewardOfferUi) -> Unit,
    onOpenDetail: (RewardOfferUi) -> Unit
) {
    val colors = XTheme.colors
    val rowState = rememberLazyListState()
    val snapFling = rememberSnapFlingBehavior(lazyListState = rowState)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Expiring soon (${offers.size})",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = colors.warning,
            modifier = Modifier.padding(top = 2.dp)
        )
        LazyRow(
            state = rowState,
            flingBehavior = snapFling,
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(offers, key = { it.offer.id }) { offerUi ->
                val daysText = when (offerUi.daysLeft) {
                    0 -> "Ends today"
                    1 -> "1d left"
                    else -> "${offerUi.daysLeft}d left"
                }
                Column(
                    modifier = Modifier
                        .animateItem()
                        .width(232.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.card)
                        .border(0.75.dp, colors.warning.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                        .clickable { onOpenDetail(offerUi) }
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        XBadge(text = daysText, variant = XBadgeVariant.Warning)
                        offerUi.offer.valueInr?.takeIf { it > 0L }?.let { v ->
                            Text(
                                text = privacyMaskedMoney("₹${MoneyUtils.groupIndian(v)}"),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = colors.foreground
                            )
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = offerUi.offer.title,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.foreground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${offerUi.card.name} · ${offerUi.account.name}",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.mutedForeground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    XButton(
                        onClick = { onRedeem(offerUi) },
                        size = XButtonSize.Sm,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reward_expiring_redeem_${offerUi.offer.id}")
                    ) {
                        Text("Redeem now")
                    }
                }
            }
        }
    }
}

/** First-class card for an unused saved code with 1-tap biometric reveal, copy, and mark-used switch. */
@Composable
fun UnusedCodeCard(
    item: RewardUnusedCodeUi,
    onDecryptCode: suspend (RewardRedemptionEntity) -> String?,
    onToggleCodeUsed: (RewardRedemptionEntity, Boolean) -> Unit,
    onOpenOfferDetail: (RewardOfferUi) -> Unit,
    modifier: Modifier = Modifier,
    onToast: (String) -> Unit
) {
    val colors = XTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var revealedPlaintext by remember(item.redemption.id) { mutableStateOf<String?>(null) }
    var secondsLeft by remember(item.redemption.id) { mutableIntStateOf(0) }

    if (revealedPlaintext != null) {
        SecureCodeScreenEffect()
    }

    LaunchedEffect(revealedPlaintext) {
        if (revealedPlaintext != null) {
            secondsLeft = 30
            while (secondsLeft > 0 && revealedPlaintext != null) {
                delay(1000L)
                secondsLeft--
            }
            revealedPlaintext = null
        }
    }

    DisposableEffect(Unit) {
        onDispose { revealedPlaintext = null }
    }

    val expiryBadge: Pair<String, XBadgeVariant>? = item.daysUntilExpiry?.let { d ->
        when {
            d < 0 -> "Expired" to XBadgeVariant.Destructive
            d == 0 -> "Expires today" to XBadgeVariant.Destructive
            d <= 7 -> "Exp in ${d}d" to XBadgeVariant.Warning
            else -> "Exp ${DateUtils.formatShortDate(item.redemption.codeExpiry!!)}" to XBadgeVariant.Outline
        }
    }

    XCard(
        contentPadding = 12.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("reward_unused_code_${item.redemption.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .clickable { onOpenOfferDetail(item.offerUi) },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = item.offerUi.offer.title,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.foreground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${item.offerUi.card.name} · ${item.offerUi.account.name} · ${item.redemption.cycleKey}",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.mutedForeground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            expiryBadge?.let { (label, variant) ->
                Spacer(Modifier.width(8.dp))
                XBadge(text = label, variant = variant)
            }
        }

        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(colors.inputBackground)
                .border(1.dp, colors.border, RoundedCornerShape(8.dp))
                .padding(horizontal = 12.dp, vertical = 9.dp)
        ) {
            Text(
                text = revealedPlaintext ?: "••••  ••••  ••••",
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium
                ),
                color = colors.foreground
            )
        }

        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (revealedPlaintext != null) {
                XButton(
                    onClick = { revealedPlaintext = null },
                    variant = XButtonVariant.Outline,
                    size = XButtonSize.Sm
                ) {
                    Icon(Icons.Outlined.VisibilityOff, contentDescription = null, modifier = Modifier.size(15.dp))
                    Text("Hide (${secondsLeft}s)")
                }
                XButton(
                    onClick = {
                        copySensitiveCodeText(context, revealedPlaintext.orEmpty())
                        onToast("Code copied (marked sensitive)")
                    },
                    variant = XButtonVariant.Secondary,
                    size = XButtonSize.Sm
                ) {
                    Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                    Text("Copy")
                }
            } else {
                XButton(
                    onClick = {
                        authenticateToRevealCode(
                            context = context,
                            onAuthenticated = {
                                scope.launch {
                                    val dec = onDecryptCode(item.redemption)
                                    if (dec != null) {
                                        revealedPlaintext = dec
                                    } else {
                                        onToast("Encrypted code unavailable on this device.")
                                    }
                                }
                            },
                            onError = onToast
                        )
                    },
                    variant = XButtonVariant.Outline,
                    size = XButtonSize.Sm
                ) {
                    Icon(Icons.Outlined.Visibility, contentDescription = null, modifier = Modifier.size(15.dp))
                    Text("Reveal")
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        XSeparator()
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Code status",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.mutedForeground
                )
                XBadge(
                    text = if (item.redemption.isCodeUsed) "Used" else "Not used",
                    variant = if (item.redemption.isCodeUsed) XBadgeVariant.Outline else XBadgeVariant.Warning
                )
            }
            XSwitch(
                checked = item.redemption.isCodeUsed,
                onCheckedChange = { used ->
                    if (used) revealedPlaintext = null
                    onToggleCodeUsed(item.redemption, used)
                }
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RewardAccountHeaderRow(
    accountUi: RewardAccountUi,
    collapsed: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onToggleCollapse: () -> Unit,
    onAddCard: () -> Unit,
    onEdit: () -> Unit,
    onDuplicateBlueprint: () -> Unit,
    onShareBlueprint: () -> Unit = {},
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = XTheme.colors
    var menuExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(colors.secondary.copy(alpha = 0.55f))
            .combinedClickable(
                onClick = onToggleCollapse,
                onLongClick = { menuExpanded = true }
            )
            .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)
            .testTag("reward_account_row_${accountUi.account.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Outlined.AccountBalance,
            contentDescription = null,
            tint = colors.mutedForeground,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = accountUi.account.name,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = colors.foreground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val cardCountText = "${accountUi.cards.size} ${if (accountUi.cards.size == 1) "card" else "cards"}"
            val subText = if (accountUi.availableCount > 0) {
                "$cardCountText · ${accountUi.availableCount} available"
            } else {
                cardCountText
            }
            val bpSuffix = accountUi.account.blueprintId?.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
            Text(
                text = subText + bpSuffix,
                style = MaterialTheme.typography.labelSmall,
                color = colors.mutedForeground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (accountUi.expiringCount > 0) {
            XBadge(text = "${accountUi.expiringCount} exp", variant = XBadgeVariant.Warning)
        }
        IconButton(
            onClick = onAddCard,
            modifier = Modifier.testTag("reward_account_add_card_${accountUi.account.id}")
        ) {
            Icon(
                imageVector = Icons.Outlined.Add,
                contentDescription = "Add card to ${accountUi.account.name}",
                tint = colors.foreground,
                modifier = Modifier.size(18.dp)
            )
        }
        Icon(
            imageVector = if (collapsed) Icons.Outlined.ExpandMore else Icons.Outlined.ExpandLess,
            contentDescription = if (collapsed) "Expand account" else "Collapse account",
            tint = colors.mutedForeground,
            modifier = Modifier.size(20.dp)
        )
        Box {
            IconButton(
                onClick = { menuExpanded = true },
                modifier = Modifier.testTag("reward_account_menu_${accountUi.account.id}")
            ) {
                Icon(
                    imageVector = Icons.Outlined.MoreVert,
                    contentDescription = "Account options",
                    tint = colors.mutedForeground,
                    modifier = Modifier.size(18.dp)
                )
            }
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false }
            ) {
                DropdownMenuItem(
                    text = { Text("Add card") },
                    leadingIcon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                    onClick = { menuExpanded = false; onAddCard() }
                )
                DropdownMenuItem(
                    text = { Text("Rename account") },
                    leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                    onClick = { menuExpanded = false; onEdit() }
                )
                DropdownMenuItem(
                    text = { Text("Copy blueprint") },
                    leadingIcon = { Icon(Icons.Outlined.ContentCopy, contentDescription = null) },
                    onClick = { menuExpanded = false; onDuplicateBlueprint() }
                )
                DropdownMenuItem(
                    text = { Text("Share blueprint ID") },
                    leadingIcon = { Icon(Icons.Outlined.QrCode2, contentDescription = null) },
                    onClick = { menuExpanded = false; onShareBlueprint() }
                )
                if (canMoveUp) {
                    DropdownMenuItem(
                        text = { Text("Move up") },
                        leadingIcon = { Icon(Icons.Outlined.ArrowUpward, contentDescription = null) },
                        onClick = { menuExpanded = false; onMoveUp() }
                    )
                }
                if (canMoveDown) {
                    DropdownMenuItem(
                        text = { Text("Move down") },
                        leadingIcon = { Icon(Icons.Outlined.ArrowDownward, contentDescription = null) },
                        onClick = { menuExpanded = false; onMoveDown() }
                    )
                }
                DropdownMenuItem(
                    text = { Text("Delete account", color = colors.destructive) },
                    leadingIcon = { Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = colors.destructive) },
                    onClick = { menuExpanded = false; onDelete() }
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RewardCardHeaderRow(
    cardUi: RewardCardUi,
    collapsed: Boolean,
    onToggleCollapse: () -> Unit,
    onAddOffer: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = XTheme.colors
    var menuExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .padding(start = 8.dp)
            .clip(RoundedCornerShape(10.dp))
            .combinedClickable(
                onClick = onToggleCollapse,
                onLongClick = { menuExpanded = true }
            )
            .padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
            .testTag("reward_card_row_${cardUi.card.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Outlined.CreditCard,
            contentDescription = null,
            tint = colors.mutedForeground,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = cardUi.card.name,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = colors.foreground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        val typeLabel = if (cardUi.card.type == RewardCardType.DEBIT) "Debit" else "Credit"
        val suffix = cardUi.card.last4?.takeIf { it.isNotBlank() }?.let { " ••$it" } ?: ""
        XBadge(text = "$typeLabel$suffix", variant = XBadgeVariant.Outline)
        IconButton(
            onClick = onAddOffer,
            modifier = Modifier.testTag("reward_card_add_offer_${cardUi.card.id}")
        ) {
            Icon(
                imageVector = Icons.Outlined.Add,
                contentDescription = "Add offer to ${cardUi.card.name}",
                tint = colors.foreground,
                modifier = Modifier.size(18.dp)
            )
        }
        Icon(
            imageVector = if (collapsed) Icons.Outlined.ExpandMore else Icons.Outlined.ExpandLess,
            contentDescription = if (collapsed) "Expand card" else "Collapse card",
            tint = colors.mutedForeground,
            modifier = Modifier.size(18.dp)
        )
        Box {
            IconButton(
                onClick = { menuExpanded = true },
                modifier = Modifier.testTag("reward_card_menu_${cardUi.card.id}")
            ) {
                Icon(
                    imageVector = Icons.Outlined.MoreVert,
                    contentDescription = "Card options",
                    tint = colors.mutedForeground,
                    modifier = Modifier.size(18.dp)
                )
            }
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false }
            ) {
                DropdownMenuItem(
                    text = { Text("Add offer") },
                    leadingIcon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                    onClick = { menuExpanded = false; onAddOffer() }
                )
                DropdownMenuItem(
                    text = { Text("Edit card") },
                    leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                    onClick = { menuExpanded = false; onEdit() }
                )
                DropdownMenuItem(
                    text = { Text("Delete card", color = colors.destructive) },
                    leadingIcon = { Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = colors.destructive) },
                    onClick = { menuExpanded = false; onDelete() }
                )
            }
        }
    }
}

/** Decluttered offer row: right-aligned tabular ₹ value, crisp metadata line, and actionable badges only. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RewardOfferRow(
    offerUi: RewardOfferUi,
    onCheckboxClick: () -> Unit,
    onRowClick: () -> Unit,
    onEdit: () -> Unit,
    onDuplicateToCard: () -> Unit = {},
    modifier: Modifier = Modifier,
    onDelete: () -> Unit
) {
    val colors = XTheme.colors
    val xHaptics = rememberXHaptics()
    var menuExpanded by remember { mutableStateOf(false) }
    val isRedeemed = offerUi.status == RewardOfferStatus.REDEEMED
    val freqLabel = RewardFrequency.label(offerUi.offer.frequency, offerUi.offer.customIntervalMonths)

    val metaLine = when {
        !offerUi.offer.isActive -> "$freqLabel · Paused"
        isRedeemed -> "$freqLabel · Resets ${DateUtils.formatShortDate(offerUi.currentCycle.cycleEnd + 1L)}"
        offerUi.daysLeft == 0 -> "$freqLabel · Ends today"
        offerUi.daysLeft == 1 -> "$freqLabel · 1d left"
        else -> "$freqLabel · ${offerUi.daysLeft}d left"
    }

    val hasActionBadges = !offerUi.offer.isActive ||
        offerUi.status == RewardOfferStatus.EXPIRING_SOON ||
        offerUi.missedPreviousCycle ||
        offerUi.unusedCodesCount > 0

    val borderColor = when {
        !offerUi.offer.isActive -> colors.border
        offerUi.status == RewardOfferStatus.EXPIRING_SOON -> colors.warning.copy(alpha = 0.45f)
        offerUi.unusedCodesCount > 0 -> colors.warning.copy(alpha = 0.35f)
        else -> colors.border
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 14.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(colors.card)
            .border(0.75.dp, borderColor, RoundedCornerShape(12.dp))
            .combinedClickable(
                onClick = onRowClick,
                onLongClick = { menuExpanded = true }
            )
            .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp)
            .testTag("reward_offer_row_${offerUi.offer.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        XCheckbox(
            checked = isRedeemed,
            onCheckedChange = {
                xHaptics.confirm()
                onCheckboxClick()
            },
            modifier = Modifier.testTag("reward_offer_check_${offerUi.offer.id}")
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = offerUi.offer.title,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.Medium,
                        textDecoration = if (isRedeemed) TextDecoration.LineThrough else TextDecoration.None
                    ),
                    color = if (isRedeemed || !offerUi.offer.isActive) colors.mutedForeground else colors.foreground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                offerUi.offer.valueInr?.takeIf { it > 0L }?.let { v ->
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = privacyMaskedMoney("₹${MoneyUtils.groupIndian(v)}"),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = if (isRedeemed) colors.mutedForeground else colors.foreground
                    )
                }
            }
            Text(
                text = metaLine,
                style = MaterialTheme.typography.bodySmall,
                color = if (offerUi.status == RewardOfferStatus.EXPIRING_SOON) colors.warning else colors.mutedForeground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (hasActionBadges) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!offerUi.offer.isActive) {
                        XBadge(text = "Paused", variant = XBadgeVariant.Outline)
                    } else if (offerUi.status == RewardOfferStatus.EXPIRING_SOON) {
                        XBadge(text = "Expiring", variant = XBadgeVariant.Warning)
                    }
                    if (offerUi.missedPreviousCycle && offerUi.offer.isActive) {
                        XBadge(text = "Prev missed", variant = XBadgeVariant.Destructive)
                    }
                    if (offerUi.unusedCodesCount > 0) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(colors.warning.copy(alpha = 0.14f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Lock,
                                contentDescription = null,
                                tint = colors.warning,
                                modifier = Modifier.size(11.dp)
                            )
                            Text(
                                text = if (offerUi.unusedCodesCount == 1) "1 unused code" else "${offerUi.unusedCodesCount} unused codes",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                color = colors.warning
                            )
                        }
                    }
                }
            }
        }
        Box {
            IconButton(
                onClick = { menuExpanded = true },
                modifier = Modifier.testTag("reward_offer_menu_${offerUi.offer.id}")
            ) {
                Icon(
                    imageVector = Icons.Outlined.MoreVert,
                    contentDescription = "Offer options",
                    tint = colors.mutedForeground,
                    modifier = Modifier.size(18.dp)
                )
            }
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false }
            ) {
                DropdownMenuItem(
                    text = { Text(if (isRedeemed) "View codes & history" else "Redeem offer") },
                    onClick = {
                        menuExpanded = false
                        if (isRedeemed) onRowClick() else onCheckboxClick()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Edit offer") },
                    leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                    onClick = { menuExpanded = false; onEdit() }
                )
                DropdownMenuItem(
                    text = { Text("Copy to another card") },
                    leadingIcon = { Icon(Icons.Outlined.ContentCopy, contentDescription = null) },
                    onClick = { menuExpanded = false; onDuplicateToCard() }
                )
                DropdownMenuItem(
                    text = { Text("Delete offer", color = colors.destructive) },
                    leadingIcon = { Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = colors.destructive) },
                    onClick = { menuExpanded = false; onDelete() }
                )
            }
        }
    }
}

@Composable
fun RewardHistoryRow(
    item: RewardHistoryItem,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val colors = XTheme.colors
    val hasUnusedCode = !item.redemption.codeEncrypted.isNullOrBlank() && !item.redemption.isCodeUsed
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(colors.card)
            .border(0.75.dp, colors.border.copy(alpha = 0.72f), RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = item.offer.title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = colors.foreground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${item.cardName} (${item.accountName}) · ${DateUtils.formatShortDate(item.redemption.redeemedOn)}",
                style = MaterialTheme.typography.bodySmall,
                color = colors.mutedForeground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (hasUnusedCode) {
                Icon(
                    imageVector = Icons.Outlined.Lock,
                    contentDescription = "Unused code",
                    tint = colors.warning,
                    modifier = Modifier.size(14.dp)
                )
            }
            val v = item.redemption.valueInr ?: item.offer.valueInr
            if (v != null && v > 0L) {
                Text(
                    text = privacyMaskedMoney("₹${MoneyUtils.groupIndian(v)}"),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum"
                    ),
                    color = colors.foreground
                )
            }
            XBadge(text = item.redemption.cycleKey, variant = XBadgeVariant.Outline)
        }
    }
}
