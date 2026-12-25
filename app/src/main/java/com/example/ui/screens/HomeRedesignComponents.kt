package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.CardGiftcard
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PeopleOutline
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.AccountEntity
import com.example.data.local.CategoryEntity
import com.example.data.local.PersonEntity
import com.example.data.local.ReminderEntity
import com.example.data.local.TransactionEntity
import com.example.data.local.TransactionType
import com.example.domain.BalanceBreakdown
import com.example.domain.HomeSectionId
import com.example.domain.HomeSummaryMetric
import com.example.domain.InboxSummary
import com.example.domain.SafeToSpendHealth
import com.example.domain.SafeToSpendSummary
import com.example.domain.SmartNudge
import com.example.domain.SmartNudgeKind
import com.example.domain.util.AccountTotalsSummary
import com.example.domain.util.CreditCardCycleInfo
import com.example.domain.util.DateUtils
import com.example.domain.util.MoneyUtils
import com.example.rewards.ExpiringRewardSummary
import com.example.ui.components.AmountDirection
import com.example.ui.components.AmountDirectionText
import com.example.ui.components.CategoryIcons
import com.example.ui.components.XBadge
import com.example.ui.components.XBadgeVariant
import com.example.ui.components.XButton
import com.example.ui.components.XButtonSize
import com.example.ui.components.XButtonVariant
import com.example.ui.components.XCard
import com.example.ui.components.XCardVariant
import com.example.ui.components.XChip
import com.example.ui.components.XInput
import com.example.ui.components.XSeparator
import com.example.ui.components.XSheet
import com.example.ui.components.XStatePresets
import com.example.ui.components.privacyMaskedMoney
import com.example.ui.theme.TabularNumberStyle
import com.example.ui.theme.XTheme

internal enum class AttentionSeverity { CRITICAL, HIGH, MEDIUM, LOW }

internal data class AttentionItem(
    val id: String,
    val dedupeKey: String,
    val priorityRank: Int,
    val severity: AttentionSeverity,
    val icon: ImageVector,
    val title: String,
    val subtitle: String,
    val ctaLabel: String,
    val dismissible: Boolean,
    val onAction: () -> Unit,
    val onDismiss: (() -> Unit)? = null
)

@Composable
internal fun HomeNeedsAttentionSection(
    items: List<AttentionItem>,
    onViewAll: () -> Unit
) {
    if (items.isEmpty()) return
    val colors = XTheme.colors
    val dimens = XTheme.dimens
    val visibleItems = items.take(3)
    val hasMore = items.size > visibleItems.size

    Column(
        modifier = Modifier.testTag("home_needs_attention_section"),
        verticalArrangement = Arrangement.spacedBy(dimens.itemSpacing)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(dimens.itemSpacing)
            ) {
                Text(
                    text = "Needs attention",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.foreground
                )
                XBadge(
                    text = items.size.toString(),
                    variant = if (items.any { it.severity == AttentionSeverity.CRITICAL }) {
                        XBadgeVariant.Destructive
                    } else {
                        XBadgeVariant.Warning
                    }
                )
            }
            if (hasMore) {
                XButton(
                    onClick = onViewAll,
                    variant = XButtonVariant.Text,
                    size = XButtonSize.Sm,
                    modifier = Modifier.testTag("home_needs_attention_view_all")
                ) {
                    Text("View all (${items.size})")
                }
            }
        }

        XCard(variant = XCardVariant.Surface, contentPadding = dimens.itemSpacing) {
            Column(verticalArrangement = Arrangement.spacedBy(dimens.tightSpacing)) {
                visibleItems.forEachIndexed { idx, item ->
                    if (idx > 0) XSeparator(modifier = Modifier.padding(horizontal = 8.dp))
                    AttentionRow(item = item)
                }
            }
        }
    }
}

@Composable
internal fun AttentionRow(item: AttentionItem) {
    val colors = XTheme.colors
    val dimens = XTheme.dimens
    val accent: Color = when (item.severity) {
        AttentionSeverity.CRITICAL -> colors.overdue
        AttentionSeverity.HIGH -> colors.upcoming
        AttentionSeverity.MEDIUM -> colors.info
        AttentionSeverity.LOW -> colors.primary
    }
    val mutedBg: Color = when (item.severity) {
        AttentionSeverity.CRITICAL -> colors.overdueMuted
        AttentionSeverity.HIGH -> colors.upcomingMuted
        AttentionSeverity.MEDIUM -> colors.infoMuted
        AttentionSeverity.LOW -> colors.primary.copy(alpha = 0.12f)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 52.dp)
            .clip(RoundedCornerShape(dimens.controlRadius))
            .clickable(onClick = item.onAction)
            .padding(horizontal = 8.dp, vertical = 8.dp)
            .testTag("attention_item_${item.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(dimens.chipRadius))
                .background(mutedBg),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = item.icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(dimens.iconSm)
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = colors.foreground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = item.subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = colors.mutedForeground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        XButton(
            onClick = item.onAction,
            variant = XButtonVariant.Tonal,
            size = XButtonSize.Sm,
            modifier = Modifier.testTag("attention_cta_${item.id}")
        ) {
            Text(item.ctaLabel, maxLines = 1)
        }
        if (item.dismissible && item.onDismiss != null) {
            IconButton(
                onClick = item.onDismiss,
                modifier = Modifier.size(48.dp).testTag("attention_dismiss_${item.id}")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = "Dismiss ${item.title}",
                    tint = colors.mutedForeground,
                    modifier = Modifier.size(dimens.iconSm)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeAllAttentionSheet(
    items: List<AttentionItem>,
    onDismiss: () -> Unit
) {
    XSheet(
        onDismiss = onDismiss,
        title = "Needs attention",
        subtitle = "${items.size} prioritized item${if (items.size == 1) "" else "s"}",
        scrollable = true
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items.forEachIndexed { idx, item ->
                if (idx > 0) XSeparator()
                AttentionRow(item = item)
            }
        }
    }
}

internal fun buildPrioritizedAttentionItems(
    today: Long,
    safeSummary: SafeToSpendSummary?,
    inboxSummary: InboxSummary,
    dueSoonCards: List<Triple<AccountEntity, CreditCardCycleInfo, Int>>,
    expiringRewards: List<ExpiringRewardSummary>,
    overdueReminders: List<ReminderEntity>,
    smartNudges: List<SmartNudge>,
    onOpenAccounts: () -> Unit,
    onOpenInbox: () -> Unit,
    onOpenMoney: () -> Unit,
    onOpenRewards: () -> Unit,
    onOpenPlan: () -> Unit,
    onNudgeAction: (SmartNudge) -> Unit,
    onDismissNudge: (String) -> Unit
): List<AttentionItem> {
    val result = mutableListOf<AttentionItem>()
    val seenKeys = mutableSetOf<String>()

    fun addUnique(item: AttentionItem) {
        if (seenKeys.add(item.dedupeKey)) {
            result.add(item)
        }
    }

    // 1. Critical financial inconsistencies / shortfall
    when (safeSummary?.health) {
        SafeToSpendHealth.INCOMPLETE_ACCOUNTS -> addUnique(
            AttentionItem(
                id = "incomplete_accounts",
                dedupeKey = "health_incomplete",
                priorityRank = 10,
                severity = AttentionSeverity.CRITICAL,
                icon = Icons.Outlined.AccountBalanceWallet,
                title = "Complete account setup",
                subtitle = "Add a bank or cash account to calculate available money.",
                ctaLabel = "Setup",
                dismissible = false,
                onAction = onOpenAccounts
            )
        )
        SafeToSpendHealth.NEGATIVE -> addUnique(
            AttentionItem(
                id = "projected_shortfall",
                dedupeKey = "health_negative",
                priorityRank = 12,
                severity = AttentionSeverity.CRITICAL,
                icon = Icons.Outlined.ErrorOutline,
                title = safeSummary.statusHeadline,
                subtitle = safeSummary.statusMessage,
                ctaLabel = "Inspect",
                dismissible = false,
                onAction = onOpenAccounts
            )
        )
        SafeToSpendHealth.UNVERIFIED_BALANCES -> addUnique(
            AttentionItem(
                id = "unverified_balances",
                dedupeKey = "health_unverified",
                priorityRank = 18,
                severity = AttentionSeverity.HIGH,
                icon = Icons.Outlined.WarningAmber,
                title = "Review account balances",
                subtitle = safeSummary.statusMessage,
                ctaLabel = "Review",
                dismissible = false,
                onAction = onOpenAccounts
            )
        )
        else -> Unit
    }

    // 2. Overdue bills / reminders (deduplicated by title)
    overdueReminders.take(2).forEach { rem ->
        val normTitle = rem.title.trim().lowercase()
        addUnique(
            AttentionItem(
                id = "overdue_rem_${rem.id}",
                dedupeKey = "rem_$normTitle",
                priorityRank = 20,
                severity = AttentionSeverity.CRITICAL,
                icon = Icons.Outlined.NotificationsActive,
                title = rem.title,
                subtitle = "Overdue · ${DateUtils.formatRelativeDay(rem.epochDay, today)} · ${DateUtils.formatTime12h(rem.timeOfDay)}",
                ctaLabel = "View",
                dismissible = false,
                onAction = onOpenPlan
            )
        )
    }

    // 3. Transactions requiring review / Inbox (authoritative counts!)
    if (inboxSummary.hasAnyActionable) {
        addUnique(
            AttentionItem(
                id = "inbox_summary",
                dedupeKey = "inbox_ready",
                priorityRank = 30,
                severity = if (inboxSummary.failedCount > 0 || inboxSummary.needsManualCount > 0) {
                    AttentionSeverity.HIGH
                } else {
                    AttentionSeverity.MEDIUM
                },
                icon = Icons.Outlined.Inbox,
                title = inboxSummary.summaryHeadline,
                subtitle = inboxSummary.summaryDetail.ifBlank { "Open Inbox to review" },
                ctaLabel = "Review",
                dismissible = false,
                onAction = onOpenInbox
            )
        )
    }

    // 4. Upcoming credit card payments
    dueSoonCards.forEach { (acc, info, days) ->
        val dueLabel = when (days) {
            0 -> "Due today"
            1 -> "Due tomorrow"
            else -> "Due in $days days"
        }
        addUnique(
            AttentionItem(
                id = "cc_due_${acc.id}",
                dedupeKey = "cc_${acc.id}",
                priorityRank = if (days <= 1) 25 else 40,
                severity = if (days <= 1) AttentionSeverity.CRITICAL else AttentionSeverity.HIGH,
                icon = Icons.Outlined.CreditCard,
                title = "${acc.name} bill",
                subtitle = if (info.outstandingPaise > 0L) {
                    "$dueLabel · ${MoneyUtils.formatInr(info.outstandingPaise)} outstanding"
                } else {
                    dueLabel
                },
                ctaLabel = "Pay",
                dismissible = false,
                onAction = onOpenMoney
            )
        )
    }

    // 5. Expiring vouchers
    expiringRewards.take(2).forEach { reward ->
        val daysLeft = reward.daysLeft.coerceAtLeast(0)
        val expiryText = when (daysLeft) {
            0 -> "Expires today"
            1 -> "Expires tomorrow"
            else -> "Expires in ${daysLeft}d"
        }
        addUnique(
            AttentionItem(
                id = "exp_perk_${reward.offerId}",
                dedupeKey = "perk_${reward.offerId}",
                priorityRank = if (daysLeft <= 1) 35 else 50,
                severity = if (daysLeft <= 1) AttentionSeverity.HIGH else AttentionSeverity.MEDIUM,
                icon = Icons.Outlined.CardGiftcard,
                title = reward.title,
                subtitle = if (reward.cardName.isNotBlank()) "${reward.cardName} · $expiryText" else expiryText,
                ctaLabel = "Open",
                dismissible = false,
                onAction = onOpenRewards
            )
        )
    }

    // 6-8. Smart nudges (loans, salary reset, subscriptions, weekly check-ins)
    smartNudges.forEach { nudge ->
        if (nudge.kind == SmartNudgeKind.SMS_INBOX_READY) return@forEach // Already represented via authoritative InboxSummary
        val rank = when (nudge.kind) {
            SmartNudgeKind.SALARY_RESET -> 45
            SmartNudgeKind.EXPIRY_RESCUE -> 52
            SmartNudgeKind.GHOST_MONEY_PAYDAY -> 60
            SmartNudgeKind.COOLING_OFF_READY -> 65
            SmartNudgeKind.SUBSCRIPTION_RADAR -> 70
            SmartNudgeKind.WEEKLY_RESET -> 80
            SmartNudgeKind.SMS_INBOX_READY -> 30
        }
        val sev = when (nudge.kind) {
            SmartNudgeKind.EXPIRY_RESCUE, SmartNudgeKind.SUBSCRIPTION_RADAR -> AttentionSeverity.HIGH
            SmartNudgeKind.GHOST_MONEY_PAYDAY -> AttentionSeverity.MEDIUM
            else -> AttentionSeverity.LOW
        }
        val ic = when (nudge.kind) {
            SmartNudgeKind.GHOST_MONEY_PAYDAY -> Icons.Outlined.PeopleOutline
            SmartNudgeKind.EXPIRY_RESCUE -> Icons.Outlined.CardGiftcard
            SmartNudgeKind.SUBSCRIPTION_RADAR -> Icons.Outlined.Schedule
            else -> Icons.Outlined.Info
        }
        addUnique(
            AttentionItem(
                id = nudge.id,
                dedupeKey = if (nudge.kind == SmartNudgeKind.EXPIRY_RESCUE && nudge.relatedId != null) {
                    "perk_${nudge.relatedId}"
                } else {
                    "nudge_${nudge.id}"
                },
                priorityRank = rank,
                severity = sev,
                icon = ic,
                title = nudge.title,
                subtitle = nudge.subtitle,
                ctaLabel = nudge.ctaLabel,
                dismissible = nudge.dismissible,
                onAction = { onNudgeAction(nudge) },
                onDismiss = if (nudge.dismissible) { { onDismissNudge(nudge.id) } } else null
            )
        )
    }

    return result.sortedBy { it.priorityRank }
}

@Composable
internal fun HomeRecentTransactionsSection(
    transactions: List<TransactionEntity>,
    categoriesById: Map<Long, CategoryEntity>,
    accountsById: Map<Long, AccountEntity>,
    peopleById: Map<Long, PersonEntity>,
    today: Long,
    onSelectTransaction: (TransactionEntity) -> Unit,
    onViewAll: () -> Unit,
    onAddTransaction: () -> Unit
) {
    val colors = XTheme.colors
    val dimens = XTheme.dimens

    Column(
        modifier = Modifier.testTag("home_recent_transactions_section"),
        verticalArrangement = Arrangement.spacedBy(dimens.itemSpacing)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Recent transactions",
                style = MaterialTheme.typography.titleMedium,
                color = colors.foreground
            )
            XButton(
                onClick = onViewAll,
                variant = XButtonVariant.Text,
                size = XButtonSize.Sm,
                modifier = Modifier.testTag("home_recent_tx_view_all")
            ) {
                Text("View all")
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = "View all transactions",
                    modifier = Modifier.size(dimens.iconSm)
                )
            }
        }

        if (transactions.isEmpty()) {
            XCard(variant = XCardVariant.Tonal, contentPadding = dimens.cardPadding) {
                XStatePresets.NoTransactions(onAdd = onAddTransaction)
            }
        } else {
            XCard(variant = XCardVariant.Surface, contentPadding = dimens.itemSpacing) {
                Column {
                    transactions.forEachIndexed { idx, tx ->
                        if (idx > 0) XSeparator(modifier = Modifier.padding(horizontal = 8.dp))
                        val cat = categoriesById[tx.categoryId]
                        val acc = accountsById[tx.accountId]
                        val person = peopleById[tx.personId]
                        val title = tx.payee?.takeIf { it.isNotBlank() }
                            ?: person?.name?.takeIf { it.isNotBlank() }
                            ?: cat?.name?.takeIf { it.isNotBlank() }
                            ?: tx.note?.takeIf { it.isNotBlank() }
                            ?: tx.type.lowercase().replaceFirstChar { it.uppercase() }
                        val meta = buildList {
                            cat?.name?.let { if (it != title) add(it) }
                            acc?.name?.let { add(it) }
                            add(DateUtils.formatRelativeDay(tx.dateEpochDay, today))
                        }.joinToString(" · ")
                        val direction = when (tx.type) {
                            TransactionType.INCOME -> AmountDirection.RECEIVED
                            TransactionType.TRANSFER -> AmountDirection.TRANSFER
                            else -> AmountDirection.SPENT
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 52.dp)
                                .clip(RoundedCornerShape(dimens.controlRadius))
                                .clickable { onSelectTransaction(tx) }
                                .padding(horizontal = 8.dp, vertical = 8.dp)
                                .testTag("home_recent_tx_${tx.id}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(colors.secondary.copy(alpha = 0.72f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = CategoryIcons.iconFor(cat?.icon ?: tx.type.lowercase()),
                                    contentDescription = null,
                                    tint = colors.foreground,
                                    modifier = Modifier.size(dimens.iconSm)
                                )
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = colors.foreground,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = meta,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.mutedForeground,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            AmountDirectionText(
                                amountPaise = tx.amountPaise,
                                direction = direction,
                                style = MaterialTheme.typography.titleSmall,
                                iconSize = dimens.iconXs,
                                showZeroNeutral = false
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeBalanceBreakdownSheet(
    summary: AccountTotalsSummary,
    breakdown: BalanceBreakdown?,
    today: Long,
    onDismiss: () -> Unit,
    onOpenAccountsTab: () -> Unit,
    onOpenPlanTab: () -> Unit
) {
    val colors = XTheme.colors
    val dimens = XTheme.dimens
    val net = breakdown?.netBalancePaise ?: summary.netPaise
    val bills = breakdown?.upcomingBills7DaysPaise ?: 0L
    val buffer = breakdown?.minBalanceBufferPaise ?: 0L
    val finalAvailable = breakdown?.finalAvailablePaise ?: summary.netPaise

    XSheet(
        onDismiss = onDismiss,
        title = "Balance breakdown",
        subtitle = "Every figure is calculated directly from your local accounts and scheduled bills",
        scrollable = true
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            XCard(variant = XCardVariant.Tonal, contentPadding = dimens.cardPadding) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BreakdownRow("Bank, cash & wallets", summary.bankAndCashPaise, colors.foreground)
                    BreakdownRow("Credit card dues", -summary.cardDuePaise, if (summary.cardDuePaise > 0L) colors.upcoming else colors.foreground)
                    XSeparator()
                    BreakdownRow("Net account balance", net, if (net < 0L) colors.overdue else colors.foreground, bold = true)
                    if (bills > 0L) {
                        BreakdownRow("Upcoming bills (7 days)", -bills, colors.upcoming)
                    }
                    if (buffer > 0L) {
                        BreakdownRow("Minimum balance buffer", -buffer, colors.info)
                    }
                    XSeparator()
                    BreakdownRow(
                        label = if (finalAvailable < 0L) "Projected shortfall" else "Available to spend",
                        amountPaise = finalAvailable,
                        amountColor = if (finalAvailable < 0L) colors.overdue else colors.success,
                        bold = true
                    )
                }
            }

            if (summary.items.isNotEmpty()) {
                Text(
                    text = "Accounts",
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.foreground
                )
                summary.items.forEach { row ->
                    val acc = row.account
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(dimens.controlRadius))
                            .background(colors.secondary.copy(alpha = 0.4f))
                            .clickable(onClick = onOpenAccountsTab)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = CategoryIcons.iconFor(acc.type.lowercase()),
                            contentDescription = null,
                            tint = colors.foreground,
                            modifier = Modifier.size(dimens.iconSm)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = acc.name,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = colors.foreground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (row.isCreditCard) "Credit card · Due" else acc.type.replace('_', ' '),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.mutedForeground
                            )
                        }
                        Text(
                            text = privacyMaskedMoney(MoneyUtils.formatInr(row.balancePaise)),
                            style = MaterialTheme.typography.titleSmall.merge(TabularNumberStyle),
                            color = if (row.balancePaise < 0L || (row.isCreditCard && row.balancePaise > 0L)) colors.overdue else colors.foreground
                        )
                    }
                }
            }

            if (!breakdown?.upcomingBills.isNullOrEmpty()) {
                Text(
                    text = "Upcoming commitments (next 7 days)",
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.foreground
                )
                breakdown!!.upcomingBills.forEach { bill ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(dimens.controlRadius))
                            .background(colors.upcomingMuted.copy(alpha = 0.55f))
                            .clickable(onClick = onOpenPlanTab)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = bill.title,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = colors.foreground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Due ${DateUtils.formatRelativeDay(bill.dueEpochDay, today)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.mutedForeground
                            )
                        }
                        Text(
                            text = privacyMaskedMoney(MoneyUtils.formatInr(bill.amountPaise)),
                            style = MaterialTheme.typography.titleSmall.merge(TabularNumberStyle),
                            color = colors.upcoming
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                XButton(
                    onClick = onOpenAccountsTab,
                    variant = XButtonVariant.Default,
                    modifier = Modifier.weight(1f).testTag("home_breakdown_open_accounts")
                ) {
                    Text("Manage accounts")
                }
                XButton(
                    onClick = onOpenPlanTab,
                    variant = XButtonVariant.Outline,
                    modifier = Modifier.weight(1f).testTag("home_breakdown_open_plan")
                ) {
                    Text("View bills")
                }
            }
        }
    }
}

@Composable
private fun BreakdownRow(
    label: String,
    amountPaise: Long,
    amountColor: Color,
    bold: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = if (bold) {
                MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
            } else {
                MaterialTheme.typography.bodySmall
            },
            color = if (bold) XTheme.colors.foreground else XTheme.colors.mutedForeground
        )
        Text(
            text = privacyMaskedMoney(MoneyUtils.formatInr(amountPaise)),
            style = MaterialTheme.typography.titleSmall.copy(
                fontWeight = if (bold) FontWeight.Bold else FontWeight.SemiBold
            ).merge(TabularNumberStyle),
            color = amountColor
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeCustomizationSheet(
    currentOrder: List<HomeSectionId>,
    hiddenSections: Set<HomeSectionId>,
    preferredMetric: HomeSummaryMetric,
    recentTxCount: Int,
    minBalanceBufferPaise: Long,
    onMoveSection: (Int, Int) -> Unit,
    onToggleSectionVisible: (HomeSectionId, Boolean) -> Unit,
    onSelectSummaryMetric: (HomeSummaryMetric) -> Unit,
    onSelectRecentTxCount: (Int) -> Unit,
    onSaveMinBalanceBuffer: (Long) -> Unit,
    onResetDefault: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = XTheme.colors
    val dimens = XTheme.dimens
    var bufferText by remember(minBalanceBufferPaise) {
        mutableStateOf(
            if (minBalanceBufferPaise > 0L) (minBalanceBufferPaise / 100L).toString() else ""
        )
    }

    XSheet(
        onDismiss = onDismiss,
        title = "Customize Home",
        subtitle = "Reorder sections, choose your main metric, or set a balance buffer",
        scrollable = true
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Hero summary metric", style = MaterialTheme.typography.titleSmall, color = colors.foreground)
                HomeSummaryMetric.entries.forEach { metric ->
                    val selected = metric == preferredMetric
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(dimens.controlRadius))
                            .background(if (selected) colors.primary.copy(alpha = 0.12f) else colors.secondary.copy(alpha = 0.35f))
                            .clickable { onSelectSummaryMetric(metric) }
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .testTag("customize_metric_${metric.name.lowercase()}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = metric.label,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                ),
                                color = if (selected) colors.primary else colors.foreground
                            )
                            Text(
                                text = metric.subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.mutedForeground
                            )
                        }
                        if (selected) {
                            XBadge(text = "Active", variant = XBadgeVariant.Info)
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Recent transactions shown", style = MaterialTheme.typography.titleSmall, color = colors.foreground)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(3, 4, 5).forEach { count ->
                        XChip(
                            label = "$count items",
                            selected = recentTxCount == count,
                            onClick = { onSelectRecentTxCount(count) },
                            modifier = Modifier.testTag("customize_tx_count_$count")
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Minimum balance buffer (₹)", style = MaterialTheme.typography.titleSmall, color = colors.foreground)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    XInput(
                        value = bufferText,
                        onValueChange = { raw -> bufferText = raw.filter { it.isDigit() }.take(9) },
                        placeholder = "e.g. 5000 (optional)",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f).testTag("customize_buffer_input")
                    )
                    XButton(
                        onClick = {
                            val rupees = bufferText.toLongOrNull() ?: 0L
                            onSaveMinBalanceBuffer(rupees * 100L)
                        },
                        variant = XButtonVariant.Tonal,
                        modifier = Modifier.testTag("customize_buffer_save")
                    ) {
                        Text("Apply")
                    }
                }
                Text(
                    text = "Reserved inside your breakdown so available-to-spend stays conservative.",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.mutedForeground
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Sections & order", style = MaterialTheme.typography.titleSmall, color = colors.foreground)
                Text(
                    text = "Financial overview and Needs attention stay visible so critical alerts are never missed.",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.mutedForeground
                )
                currentOrder.forEachIndexed { idx, section ->
                    val isVisible = !section.canHide || section !in hiddenSections
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 52.dp)
                            .clip(RoundedCornerShape(dimens.controlRadius))
                            .background(colors.secondary.copy(alpha = 0.35f))
                            .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = section.label,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = colors.foreground
                            )
                            Text(
                                text = if (section.canHide) section.description else "${section.description} · Required",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.mutedForeground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(
                            onClick = { onMoveSection(idx, idx - 1) },
                            enabled = idx > 0,
                            modifier = Modifier.size(48.dp).testTag("customize_move_up_${section.key}")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ArrowUpward,
                                contentDescription = "Move ${section.label} up",
                                tint = if (idx > 0) colors.foreground else colors.mutedForeground.copy(alpha = 0.35f),
                                modifier = Modifier.size(dimens.iconSm)
                            )
                        }
                        IconButton(
                            onClick = { onMoveSection(idx, idx + 1) },
                            enabled = idx < currentOrder.lastIndex,
                            modifier = Modifier.size(48.dp).testTag("customize_move_down_${section.key}")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ArrowDownward,
                                contentDescription = "Move ${section.label} down",
                                tint = if (idx < currentOrder.lastIndex) colors.foreground else colors.mutedForeground.copy(alpha = 0.35f),
                                modifier = Modifier.size(dimens.iconSm)
                            )
                        }
                        if (section.canHide) {
                            Switch(
                                checked = isVisible,
                                onCheckedChange = { onToggleSectionVisible(section, it) },
                                modifier = Modifier.testTag("customize_toggle_${section.key}")
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(4.dp))
            XButton(
                onClick = onResetDefault,
                variant = XButtonVariant.Outline,
                modifier = Modifier.fillMaxWidth().testTag("customize_reset_default")
            ) {
                Icon(Icons.Outlined.RestartAlt, contentDescription = null, modifier = Modifier.size(dimens.iconSm))
                Text("Reset to default layout")
            }
        }
    }
}
