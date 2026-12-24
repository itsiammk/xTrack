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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Autorenew
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.HourglassBottom
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.PeopleOutline
import androidx.compose.material.icons.outlined.Redeem
import androidx.compose.material.icons.outlined.TrendingUp
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.AccountEntity
import com.example.data.local.AccountType
import com.example.data.local.BudgetEntity
import com.example.data.local.BuyItemEntity
import com.example.data.local.CategoryEntity
import com.example.domain.SalaryResetCandidate
import com.example.domain.SmartInsightsEngine
import com.example.domain.SubscriptionRadarItem
import com.example.domain.WeeklyResetSummary
import com.example.domain.util.DateUtils
import com.example.domain.util.MoneyUtils
import com.example.ui.components.SelectOption
import com.example.ui.components.XBadge
import com.example.ui.components.XBadgeVariant
import com.example.ui.components.XButton
import com.example.ui.components.XButtonSize
import com.example.ui.components.XButtonVariant
import com.example.ui.components.XCard
import com.example.ui.components.XInput
import com.example.ui.components.XSelectSheet
import com.example.ui.components.XSelectTrigger
import com.example.ui.components.XSeparator
import com.example.ui.components.XSheet
import com.example.ui.theme.TabularNumberStyle
import com.example.ui.theme.XTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SalaryResetModal(
    candidate: SalaryResetCandidate,
    activeAccounts: List<AccountEntity>,
    accountBalances: Map<Long, Long>,
    budgets: List<BudgetEntity>,
    categories: List<CategoryEntity>,
    onComplete: (settleCardAmountPaise: Long?, fromAccountId: Long?, toCardAccountId: Long?) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = XTheme.colors
    var step by rememberSaveable(candidate.transaction.id) {
        mutableIntStateOf(if (candidate.cardDuePaise > 0L) 0 else 1)
    }

    val cardAccounts = remember(activeAccounts, accountBalances) {
        activeAccounts.filter { acc ->
            acc.type == AccountType.CREDIT_CARD && ((accountBalances[acc.id] ?: acc.openingBalancePaise) < 0L)
        }
    }
    val bankAccounts = remember(activeAccounts) {
        activeAccounts.filter { it.type != AccountType.CREDIT_CARD }
    }

    var settleCard by rememberSaveable(candidate.transaction.id) {
        mutableStateOf(candidate.cardDuePaise > 0L && cardAccounts.isNotEmpty() && bankAccounts.isNotEmpty())
    }
    var selectedFromId by rememberSaveable(candidate.transaction.id) {
        mutableLongStateOf(
            bankAccounts.firstOrNull { it.id == candidate.transaction.accountId }?.id
                ?: bankAccounts.firstOrNull()?.id
                ?: 0L
        )
    }
    var selectedCardId by rememberSaveable(candidate.transaction.id) {
        mutableLongStateOf(cardAccounts.firstOrNull()?.id ?: 0L)
    }
    val selectedCardDue = remember(selectedCardId, accountBalances, cardAccounts) {
        val acc = cardAccounts.firstOrNull { it.id == selectedCardId }
        val bal = acc?.let { accountBalances[it.id] ?: it.openingBalancePaise } ?: 0L
        (-bal).coerceAtLeast(0L)
    }
    var settleAmountText by rememberSaveable(selectedCardId, candidate.transaction.id) {
        mutableStateOf(MoneyUtils.formatRupeesPlain(selectedCardDue.takeIf { it > 0L } ?: candidate.cardDuePaise))
    }
    var savingsTargetText by rememberSaveable(candidate.transaction.id) {
        mutableStateOf(MoneyUtils.formatRupeesPlain((candidate.transaction.amountPaise * 20L) / 100L))
    }
    var showFromPicker by rememberSaveable { mutableStateOf(false) }
    var showCardPicker by rememberSaveable { mutableStateOf(false) }

    XSheet(
        onDismiss = onDismiss,
        title = "Salary-Day 3-Step Reset",
        subtitle = "Credited ${MoneyUtils.formatInr(candidate.transaction.amountPaise)} · Step ${step + 1} of 3",
        scrollable = true
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("1. Card bill", "2. Budgets", "3. Save goal").forEachIndexed { idx, label ->
                    val active = idx == step
                    val done = idx < step
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                when {
                                    active -> colors.primary.copy(alpha = 0.16f)
                                    done -> colors.successMuted
                                    else -> colors.secondary.copy(alpha = 0.5f)
                                }
                            )
                            .border(
                                1.dp,
                                if (active) colors.primary else colors.border,
                                RoundedCornerShape(8.dp)
                            )
                            .padding(vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = if (active) colors.primary else colors.foreground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            when (step) {
                0 -> {
                    XCard(contentPadding = 12.dp) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Outlined.CreditCard, contentDescription = null, tint = colors.warning, modifier = Modifier.size(18.dp))
                                Text(
                                    text = if (candidate.cardDuePaise > 0L) {
                                        "Credit card bill due: ${MoneyUtils.formatInr(candidate.cardDuePaise)}"
                                    } else {
                                        "No pending credit card dues right now"
                                    },
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = colors.foreground
                                )
                            }
                            if (cardAccounts.isNotEmpty() && bankAccounts.isNotEmpty()) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    XButton(
                                        onClick = { settleCard = true },
                                        variant = if (settleCard) XButtonVariant.Default else XButtonVariant.Outline,
                                        size = XButtonSize.Sm,
                                        modifier = Modifier.weight(1f)
                                    ) { Text("Record bill payment") }
                                    XButton(
                                        onClick = { settleCard = false },
                                        variant = if (!settleCard) XButtonVariant.Default else XButtonVariant.Outline,
                                        size = XButtonSize.Sm,
                                        modifier = Modifier.weight(1f)
                                    ) { Text("Skip for now") }
                                }
                                if (settleCard) {
                                    XSelectTrigger(
                                        label = "Pay from bank",
                                        valueText = bankAccounts.firstOrNull { it.id == selectedFromId }?.name.orEmpty(),
                                        placeholder = "Choose bank account",
                                        onClick = { showFromPicker = true }
                                    )
                                    XSelectTrigger(
                                        label = "Card to settle",
                                        valueText = cardAccounts.firstOrNull { it.id == selectedCardId }?.name.orEmpty(),
                                        placeholder = "Choose card",
                                        onClick = { showCardPicker = true }
                                    )
                                    XInput(
                                        value = settleAmountText,
                                        onValueChange = { settleAmountText = it },
                                        label = "Settlement amount (₹)",
                                        leadingContent = { Text("₹", color = colors.mutedForeground) }
                                    )
                                }
                            }
                        }
                    }
                    XButton(
                        onClick = { step = 1 },
                        modifier = Modifier.fillMaxWidth().testTag("salary_reset_step1_next")
                    ) { Text("Next: Review budgets") }
                }

                1 -> {
                    val catsById = remember(categories) { categories.associateBy { it.id } }
                    XCard(contentPadding = 12.dp) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Active monthly budgets (${budgets.size})",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.foreground
                            )
                            if (budgets.isEmpty()) {
                                Text(
                                    text = "No category limits set yet. You can set category budgets anytime in Money → Categories.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.mutedForeground
                                )
                            } else {
                                budgets.take(5).forEach { b ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = catsById[b.categoryId]?.name ?: "Category",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.foreground
                                        )
                                        Text(
                                            text = MoneyUtils.formatInr(b.monthlyLimitPaise),
                                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold).merge(TabularNumberStyle),
                                            color = colors.primary
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        XButton(
                            onClick = { step = 0 },
                            variant = XButtonVariant.Outline,
                            modifier = Modifier.weight(1f)
                        ) { Text("Back") }
                        XButton(
                            onClick = { step = 2 },
                            modifier = Modifier.weight(1f).testTag("salary_reset_step2_next")
                        ) { Text("Next: Save goal") }
                    }
                }

                else -> {
                    val parsedSettle = if (settleCard) MoneyUtils.parseHinglishAmountToPaise(settleAmountText) else null
                    val estTarget = MoneyUtils.parseHinglishAmountToPaise(savingsTargetText) ?: 0L
                    val remainingSafe = (candidate.transaction.amountPaise - (parsedSettle ?: 0L) - estTarget).coerceAtLeast(0L)
                    XCard(contentPadding = 12.dp) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = "Confirm this month's target savings",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.foreground
                            )
                            XInput(
                                value = savingsTargetText,
                                onValueChange = { savingsTargetText = it },
                                label = "Pay yourself first (suggested 20%)",
                                leadingContent = { Text("₹", color = colors.mutedForeground) }
                            )
                            XSeparator()
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Est. discretionary budget", style = MaterialTheme.typography.bodySmall, color = colors.mutedForeground)
                                Text(
                                    text = MoneyUtils.formatInr(remainingSafe),
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold).merge(TabularNumberStyle),
                                    color = colors.success
                                )
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        XButton(
                            onClick = { step = 1 },
                            variant = XButtonVariant.Outline,
                            modifier = Modifier.weight(1f)
                        ) { Text("Back") }
                        XButton(
                            onClick = {
                                onComplete(
                                    if (settleCard && parsedSettle != null && parsedSettle > 0L) parsedSettle else null,
                                    if (settleCard && selectedFromId > 0L) selectedFromId else null,
                                    if (settleCard && selectedCardId > 0L) selectedCardId else null
                                )
                            },
                            modifier = Modifier.weight(1f).testTag("salary_reset_complete_btn")
                        ) {
                            Icon(Icons.Outlined.CheckCircleOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text("Complete")
                        }
                    }
                }
            }
        }
    }

    if (showFromPicker) {
        XSelectSheet(
            title = "Pay from account",
            options = bankAccounts.map { SelectOption(it.id, it.name, it.type.replace("_", " "), it.type.lowercase()) },
            selectedValue = selectedFromId,
            onSelect = { selectedFromId = it },
            onDismiss = { showFromPicker = false }
        )
    }
    if (showCardPicker) {
        XSelectSheet(
            title = "Card to settle",
            options = cardAccounts.map { acc ->
                val due = (-(accountBalances[acc.id] ?: acc.openingBalancePaise)).coerceAtLeast(0L)
                SelectOption(acc.id, acc.name, "Due ${MoneyUtils.formatInr(due)}", "credit_card")
            },
            selectedValue = selectedCardId,
            onSelect = {
                selectedCardId = it
                val due = (-(accountBalances[it] ?: 0L)).coerceAtLeast(0L)
                if (due > 0L) settleAmountText = MoneyUtils.formatRupeesPlain(due)
            },
            onDismiss = { showCardPicker = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeeklyResetSheet(
    summary: WeeklyResetSummary,
    onOpenInbox: () -> Unit,
    onOpenPeople: () -> Unit,
    onOpenPerks: () -> Unit,
    onOpenPlan: () -> Unit,
    onComplete: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = XTheme.colors
    XSheet(
        onDismiss = onDismiss,
        title = "Sunday 60-Second Reset",
        subtitle = "7-day spend: ${MoneyUtils.formatInr(summary.spentLast7DaysPaise)}",
        scrollable = true
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ResetChecklistRow(
                icon = Icons.Outlined.Inbox,
                title = "Inbox drafts waiting",
                subtitle = if (summary.pendingInboxCount > 0) "${summary.pendingInboxCount} items to confirm" else "Inbox is clear",
                badgeText = if (summary.pendingInboxCount > 0) "${summary.pendingInboxCount}" else "Clean",
                badgeVariant = if (summary.pendingInboxCount > 0) XBadgeVariant.Warning else XBadgeVariant.Success,
                onClick = { onDismiss(); onOpenInbox() }
            )
            ResetChecklistRow(
                icon = Icons.Outlined.PeopleOutline,
                title = "Udhaar & ghost money",
                subtitle = if (summary.unsettledOwedToMePaise > 0L) {
                    "${MoneyUtils.formatInr(summary.unsettledOwedToMePaise)} owed to you"
                } else {
                    "No open receivables"
                },
                badgeText = if (summary.unsettledOwedToMePaise > 0L) "Follow up" else "Settled",
                badgeVariant = if (summary.unsettledOwedToMePaise > 0L) XBadgeVariant.Secondary else XBadgeVariant.Success,
                onClick = { onDismiss(); onOpenPeople() }
            )
            ResetChecklistRow(
                icon = Icons.Outlined.Redeem,
                title = "Unredeemed card perks",
                subtitle = if (summary.unredeemedPerksInr > 0L) {
                    "₹${summary.unredeemedPerksInr} in active perks ready this cycle"
                } else {
                    "All current cycle perks handled"
                },
                badgeText = if (summary.unredeemedPerksInr > 0L) "₹${summary.unredeemedPerksInr}" else "Done",
                badgeVariant = if (summary.unredeemedPerksInr > 0L) XBadgeVariant.Default else XBadgeVariant.Success,
                onClick = { onDismiss(); onOpenPerks() }
            )
            ResetChecklistRow(
                icon = Icons.Outlined.AccountBalanceWallet,
                title = "Overdue tasks & reminders",
                subtitle = if (summary.overdueTasksCount > 0) "${summary.overdueTasksCount} overdue items in Plan" else "No overdue tasks",
                badgeText = if (summary.overdueTasksCount > 0) "${summary.overdueTasksCount}" else "On track",
                badgeVariant = if (summary.overdueTasksCount > 0) XBadgeVariant.Destructive else XBadgeVariant.Success,
                onClick = { onDismiss(); onOpenPlan() }
            )

            Spacer(Modifier.height(4.dp))
            XButton(
                onClick = onComplete,
                modifier = Modifier.fillMaxWidth().testTag("weekly_reset_mark_done_btn")
            ) {
                Icon(Icons.Outlined.CheckCircleOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                Text("Mark week reviewed")
            }
        }
    }
}

@Composable
private fun ResetChecklistRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    badgeText: String,
    badgeVariant: XBadgeVariant,
    onClick: () -> Unit
) {
    val colors = XTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(colors.secondary.copy(alpha = 0.55f))
            .border(1.dp, colors.border, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(icon, contentDescription = null, tint = colors.primary, modifier = Modifier.size(20.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = colors.foreground)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = colors.mutedForeground)
        }
        XBadge(text = badgeText, variant = badgeVariant)
        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = "Open", tint = colors.mutedForeground, modifier = Modifier.size(16.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubscriptionRadarSheet(
    items: List<SubscriptionRadarItem>,
    onOpenTransactionSearch: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = XTheme.colors
    XSheet(
        onDismiss = onDismiss,
        title = "Subscription Creep & Renewal Radar",
        subtitle = "Detected locally from your recurring 18–45 day merchant charges",
        scrollable = true
    ) {
        if (items.isEmpty()) {
            Text(
                text = "No recurring subscriptions detected yet. At least 2 monthly charges to the same merchant are needed.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.mutedForeground
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items.forEach { sub ->
                    XCard(
                        onClick = { onDismiss(); onOpenTransactionSearch(sub.displayName) },
                        contentPadding = 12.dp
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (sub.isPriceHike) colors.warningMuted else colors.secondary),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (sub.isPriceHike) Icons.Outlined.TrendingUp else Icons.Outlined.Autorenew,
                                    contentDescription = null,
                                    tint = if (sub.isPriceHike) colors.warning else colors.foreground,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = sub.displayName,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = colors.foreground,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Last: ${DateUtils.formatShortDate(sub.lastDateEpochDay)} · Next est: ${DateUtils.formatShortDate(sub.estimatedNextEpochDay)} · ${sub.occurrences}x",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.mutedForeground
                                )
                            }
                            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = MoneyUtils.formatInr(sub.latestAmountPaise),
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold).merge(TabularNumberStyle),
                                    color = colors.foreground
                                )
                                if (sub.isPriceHike) {
                                    XBadge(text = "+${sub.deltaPercent}% hike", variant = XBadgeVariant.Warning)
                                } else if (sub.isRenewalSoon) {
                                    XBadge(text = "Due soon", variant = XBadgeVariant.Secondary)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CooldownActionDialog(
    item: BuyItemEntity,
    monthlyIncomeHintPaise: Long,
    onKeepWaiting: () -> Unit,
    onBoughtNow: () -> Unit,
    onSkipAndSave: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = XTheme.colors
    val status = remember(item, monthlyIncomeHintPaise) {
        SmartInsightsEngine.evaluateCooldown(item, monthlyIncomeHintPaise)
    }

    XSheet(
        onDismiss = onDismiss,
        title = item.name,
        subtitle = if (status.isCompleted) "72-hour cool-off complete" else "Cooling-off wishlist check",
        scrollable = true
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            XCard(contentPadding = 12.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.HourglassBottom,
                            contentDescription = null,
                            tint = if (status.isCompleted) colors.success else colors.warning,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (status.label.isNotBlank()) status.label else "Start or resolve your 72h cooling-off timer",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.foreground
                        )
                    }
                    item.estimatedPricePaise?.takeIf { it > 0L }?.let { price ->
                        Text(
                            text = "Estimated spend: ${MoneyUtils.formatInr(price)}",
                            style = MaterialTheme.typography.bodySmall.merge(TabularNumberStyle),
                            color = colors.mutedForeground
                        )
                    }
                    status.workEffortLabel?.let { effort ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Outlined.WorkOutline, contentDescription = null, tint = colors.primary, modifier = Modifier.size(15.dp))
                            Text(
                                text = "Costs $effort based on your monthly income hint",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.primary
                            )
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                XButton(
                    onClick = onSkipAndSave,
                    variant = XButtonVariant.Default,
                    modifier = Modifier.fillMaxWidth().testTag("cooldown_skip_save_btn")
                ) {
                    val savedText = item.estimatedPricePaise?.takeIf { it > 0L }?.let { " & save ${MoneyUtils.formatInr(it)}" }.orEmpty()
                    Text("Skip it$savedText")
                }
                XButton(
                    onClick = onBoughtNow,
                    variant = XButtonVariant.Outline,
                    modifier = Modifier.fillMaxWidth().testTag("cooldown_bought_now_btn")
                ) {
                    Text("Still want it — log expense")
                }
                if (!status.isCoolingOff) {
                    XButton(
                        onClick = onKeepWaiting,
                        variant = XButtonVariant.Secondary,
                        modifier = Modifier.fillMaxWidth().testTag("cooldown_restart_btn")
                    ) {
                        Text(if (status.isCompleted) "Wait another 72 hours" else "Start 72-hour cool-off")
                    }
                }
            }
        }
    }
}
