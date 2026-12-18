package com.example.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AddShoppingCart
import androidx.compose.material.icons.outlined.CardGiftcard
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.example.ai.RuleParser
import com.example.data.local.AccountEntity
import com.example.data.local.BuyDueType
import com.example.data.local.BuyItemEntity
import com.example.data.local.ReminderEntity
import com.example.data.local.TodoEntity
import com.example.domain.util.CreditCardCycleInfo
import com.example.domain.util.CreditCardCycleUtils
import com.example.domain.util.DateUtils
import com.example.domain.util.MoneyUtils
import com.example.rewards.ExpiringRewardSummary
import com.example.ui.AddSheetRequest
import com.example.ui.components.XBadge
import com.example.ui.components.XBadgeVariant
import com.example.ui.components.XButton
import com.example.ui.components.XButtonSize
import com.example.ui.components.XButtonVariant
import com.example.ui.components.XCard
import com.example.ui.components.XCheckbox
import com.example.ui.theme.TabularNumberStyle
import com.example.ui.theme.XTheme

internal sealed interface DueSoonItem {
    val dueEpochDay: Long
    val title: String
    val done: Boolean

    data class Rem(val entity: ReminderEntity) : DueSoonItem {
        override val dueEpochDay: Long get() = entity.epochDay
        override val title: String get() = entity.title
        override val done: Boolean get() = entity.done
    }

    data class Td(val entity: TodoEntity) : DueSoonItem {
        override val dueEpochDay: Long get() = entity.dueEpochDay ?: Long.MAX_VALUE
        override val title: String get() = entity.title
        override val done: Boolean get() = entity.done
    }
}

@Composable
internal fun HomeDueSoonSection(
    today: Long,
    dueSoon: List<DueSoonItem>,
    dueSoonCards: List<Triple<AccountEntity, CreditCardCycleInfo, Int>>,
    expiringRewards: List<ExpiringRewardSummary>,
    onViewAllPlan: () -> Unit,
    onOpenAdd: (AddSheetRequest) -> Unit,
    onToggleReminder: (ReminderEntity) -> Unit,
    onToggleTodo: (TodoEntity) -> Unit,
    onOpenMoney: () -> Unit,
    onOpenRewards: () -> Unit
) {
    val colors = XTheme.colors
    val dimens = XTheme.dimens
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val completingKeys = remember { mutableStateListOf<String>() }
    val overdueCount = dueSoon.count { it.dueEpochDay < today }
    val totalDueSoon = dueSoon.size + dueSoonCards.size + expiringRewards.size

    LaunchedEffect(dueSoon) {
        val activeKeys = dueSoon.map { item ->
            when (item) {
                is DueSoonItem.Rem -> "r_${item.entity.id}"
                is DueSoonItem.Td -> "t_${item.entity.id}"
            }
        }.toSet()
        completingKeys.removeAll { it !in activeKeys }
    }

    Column(verticalArrangement = Arrangement.spacedBy((6f * dimens.scale).dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(dimens.itemSpacing)
            ) {
                Box(
                    modifier = Modifier
                        .size((26f * dimens.scale).dp)
                        .clip(RoundedCornerShape(dimens.controlRadius))
                        .background(
                            when {
                                overdueCount > 0 -> colors.destructiveMuted
                                totalDueSoon > 0 -> colors.warningMuted
                                else -> colors.successMuted
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (totalDueSoon == 0) Icons.Outlined.EventAvailable else Icons.Outlined.NotificationsActive,
                        contentDescription = null,
                        tint = when {
                            overdueCount > 0 -> colors.destructive
                            totalDueSoon > 0 -> colors.warning
                            else -> colors.success
                        },
                        modifier = Modifier.size(dimens.iconSm)
                    )
                }
                Text(
                    text = "Due soon",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.foreground
                )
                if (overdueCount > 0) {
                    XBadge(text = "$overdueCount overdue", variant = XBadgeVariant.Destructive)
                } else if (totalDueSoon > 0) {
                    XBadge(text = "$totalDueSoon due", variant = XBadgeVariant.Warning)
                }
            }
            Row(
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .clickable(onClick = onViewAllPlan)
                    .padding(horizontal = dimens.chipHorizontalPad, vertical = dimens.tightSpacing),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy((2f * dimens.scale).dp)
            ) {
                Text(
                    text = "Plan",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                    color = colors.mutedForeground
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = "Open Plan",
                    tint = colors.mutedForeground,
                    modifier = Modifier.size(dimens.iconSm)
                )
            }
        }

        if (totalDueSoon == 0) {
            XCard(contentPadding = dimens.cardPadding) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(dimens.sectionSpacing)
                ) {
                    Box(
                        modifier = Modifier
                            .size((30f * dimens.scale).dp)
                            .clip(CircleShape)
                            .background(colors.successMuted),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircleOutline,
                            contentDescription = null,
                            tint = colors.success,
                            modifier = Modifier.size(dimens.iconSm)
                        )
                    }
                    Text(
                        text = "All caught up · No bills or tasks due soon",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.mutedForeground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        } else {
            XCard(contentPadding = (6f * dimens.scale).dp) {
                Column(
                    modifier = Modifier.animateContentSize(animationSpec = tween(220)),
                    verticalArrangement = Arrangement.spacedBy(dimens.tightSpacing)
                ) {
                    dueSoon.forEach { item ->
                        val itemKey = when (item) {
                            is DueSoonItem.Rem -> "r_${item.entity.id}"
                            is DueSoonItem.Td -> "t_${item.entity.id}"
                        }
                        val isCompleting = itemKey in completingKeys
                        val visualChecked = item.done || isCompleting
                        val rowAlpha by animateFloatAsState(
                            targetValue = if (isCompleting) 0.42f else 1f,
                            animationSpec = tween(190),
                            label = "due_row_alpha"
                        )
                        val accentColor = when {
                            item.dueEpochDay < today -> colors.destructive
                            item.dueEpochDay == today -> colors.warning
                            else -> colors.primary
                        }
                        val badgeText = when {
                            item.dueEpochDay < today -> "Overdue"
                            item.dueEpochDay == today -> "Today"
                            else -> "Tomorrow"
                        }
                        val badgeVariant = when {
                            item.dueEpochDay < today -> XBadgeVariant.Destructive
                            item.dueEpochDay == today -> XBadgeVariant.Warning
                            else -> XBadgeVariant.Secondary
                        }
                        val metaSubtitle = when (item) {
                            is DueSoonItem.Rem -> "Reminder · ${DateUtils.formatTime12h(item.entity.timeOfDay)}"
                            is DueSoonItem.Td -> "To-do · ${DateUtils.formatRelativeDay(item.dueEpochDay, today)}"
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer { alpha = rowAlpha }
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.secondary.copy(alpha = 0.35f))
                                .clickable {
                                    when (item) {
                                        is DueSoonItem.Rem -> onOpenAdd(
                                            AddSheetRequest(RuleParser.ManualTab.REMINDER, editReminder = item.entity)
                                        )
                                        is DueSoonItem.Td -> onOpenAdd(
                                            AddSheetRequest(RuleParser.ManualTab.TODO, editTodo = item.entity)
                                        )
                                    }
                                }
                                .padding(start = 6.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height(30.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(accentColor)
                            )
                            XCheckbox(
                                checked = visualChecked,
                                onCheckedChange = {
                                    if (isCompleting) return@XCheckbox
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    completingKeys.add(itemKey)
                                    scope.launch {
                                        delay(210)
                                        when (item) {
                                            is DueSoonItem.Rem -> onToggleReminder(item.entity)
                                            is DueSoonItem.Td -> onToggleTodo(item.entity)
                                        }
                                        completingKeys.remove(itemKey)
                                    }
                                },
                                contentDescription = "Mark ${item.title} done"
                            )
                            Column(
                                modifier = Modifier.weight(1f).padding(end = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(1.dp)
                            ) {
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = FontWeight.Medium,
                                        textDecoration = if (visualChecked) TextDecoration.LineThrough else TextDecoration.None
                                    ),
                                    color = if (visualChecked) colors.mutedForeground else colors.foreground,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = metaSubtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.mutedForeground,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            XBadge(text = badgeText, variant = badgeVariant)
                        }
                    }

                    dueSoonCards.forEach { (acc, info, days) ->
                        val urgent = days <= 1
                        val accentColor = if (urgent) colors.destructive else colors.warning
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.secondary.copy(alpha = 0.35f))
                                .clickable(onClick = onOpenMoney)
                                .padding(start = 6.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height(30.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(accentColor)
                            )
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(if (urgent) colors.destructiveMuted else colors.warningMuted),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.CreditCard,
                                    contentDescription = null,
                                    tint = accentColor,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(1.dp)
                            ) {
                                Text(
                                    text = "${acc.name} bill",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = colors.foreground,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (info.outstandingPaise > 0L) {
                                        "Card due · ${MoneyUtils.formatInr(info.outstandingPaise)} outstanding"
                                    } else {
                                        "Card bill due ${info.nextDueEpochDay?.let { DateUtils.formatRelativeDay(it, today) } ?: ""}"
                                    },
                                    style = MaterialTheme.typography.labelSmall.merge(TabularNumberStyle),
                                    color = colors.mutedForeground,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            XBadge(
                                text = CreditCardCycleUtils.dueCountdownLabel(days),
                                variant = if (urgent) XBadgeVariant.Destructive else XBadgeVariant.Warning
                            )
                        }
                    }

                    expiringRewards.forEach { reward ->
                        val rewardBadge = when (reward.daysLeft) {
                            0 -> "Ends today"
                            1 -> "1d left"
                            else -> "${reward.daysLeft}d left"
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.secondary.copy(alpha = 0.35f))
                                .clickable(onClick = onOpenRewards)
                                .padding(start = 6.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height(30.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(colors.warning)
                            )
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(colors.warningMuted),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.CardGiftcard,
                                    contentDescription = null,
                                    tint = colors.warning,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(1.dp)
                            ) {
                                Text(
                                    text = reward.title,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = colors.foreground,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Reward · ${reward.cardName}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.mutedForeground,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            XBadge(text = rewardBadge, variant = XBadgeVariant.Warning)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun HomeBuyListSection(
    today: Long = DateUtils.todayEpochDay(),
    activeBuyItems: List<BuyItemEntity>,
    buyPreview: List<BuyItemEntity>,
    onViewAllBuy: () -> Unit,
    onOpenAdd: (AddSheetRequest) -> Unit,
    onToggleBuy: (BuyItemEntity) -> Unit
) {
    val colors = XTheme.colors
    val dimens = XTheme.dimens
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val completingBuyIds = remember { mutableStateListOf<Long>() }

    LaunchedEffect(buyPreview) {
        val visibleIds = buyPreview.map { it.id }.toSet()
        completingBuyIds.removeAll { it !in visibleIds }
    }

    Column(verticalArrangement = Arrangement.spacedBy((6f * dimens.scale).dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(dimens.itemSpacing)
            ) {
                Box(
                    modifier = Modifier
                        .size((26f * dimens.scale).dp)
                        .clip(RoundedCornerShape(dimens.controlRadius))
                        .background(colors.primary.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ShoppingBag,
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(dimens.iconSm)
                    )
                }
                Text(
                    text = "Buy list",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.foreground
                )
                if (activeBuyItems.isNotEmpty()) {
                    XBadge(text = "${activeBuyItems.size}", variant = XBadgeVariant.Secondary)
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy((2f * dimens.scale).dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(dimens.chipRadius))
                        .clickable { onOpenAdd(AddSheetRequest(RuleParser.ManualTab.BUY)) }
                        .testTag("home_buy_quick_add"),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(dimens.avatarSize)
                            .clip(RoundedCornerShape(dimens.controlRadius))
                            .background(colors.secondary)
                            .border(1.dp, colors.border, RoundedCornerShape(dimens.controlRadius)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Add,
                            contentDescription = "Add buy item",
                            tint = colors.foreground,
                            modifier = Modifier.size(dimens.iconSm)
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(onClick = onViewAllBuy)
                        .padding(horizontal = dimens.chipHorizontalPad, vertical = dimens.tightSpacing),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy((2f * dimens.scale).dp)
                ) {
                    Text(
                        text = "See all",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                        color = colors.mutedForeground
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                        contentDescription = "See all buy items",
                        tint = colors.mutedForeground,
                        modifier = Modifier.size(dimens.iconSm)
                    )
                }
            }
        }

        if (buyPreview.isEmpty()) {
            XCard(contentPadding = 10.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(colors.muted),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AddShoppingCart,
                            contentDescription = null,
                            tint = colors.mutedForeground,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Text(
                        text = "Nothing to pick up right now",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.mutedForeground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    XButton(
                        onClick = { onOpenAdd(AddSheetRequest(RuleParser.ManualTab.BUY)) },
                        variant = XButtonVariant.Outline,
                        size = XButtonSize.Sm
                    ) {
                        Text("Add")
                    }
                }
            }
        } else {
            XCard(contentPadding = 6.dp) {
                Column(
                    modifier = Modifier.animateContentSize(animationSpec = tween(220)),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    buyPreview.forEach { buy ->
                        val isCompleting = buy.id in completingBuyIds
                        val visualChecked = buy.done || isCompleting
                        val rowAlpha by animateFloatAsState(
                            targetValue = if (isCompleting) 0.42f else 1f,
                            animationSpec = tween(190),
                            label = "buy_row_alpha"
                        )
                        val (dueLabel, dueVariant) = when (buy.dueType) {
                            BuyDueType.TODAY -> "Today" to XBadgeVariant.Warning
                            BuyDueType.WEEK -> "This week" to XBadgeVariant.Secondary
                            BuyDueType.MONTH -> "This month" to XBadgeVariant.Outline
                            BuyDueType.DATE -> (buy.dueEpochDay?.let { DateUtils.formatRelativeDay(it, today) } ?: "") to XBadgeVariant.Outline
                            else -> "" to XBadgeVariant.Outline
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer { alpha = rowAlpha }
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.secondary.copy(alpha = 0.35f))
                                .clickable {
                                    onOpenAdd(AddSheetRequest(RuleParser.ManualTab.BUY, editBuyItem = buy))
                                }
                                .padding(start = 4.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            XCheckbox(
                                checked = visualChecked,
                                onCheckedChange = {
                                    if (isCompleting) return@XCheckbox
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    completingBuyIds.add(buy.id)
                                    scope.launch {
                                        delay(210)
                                        onToggleBuy(buy)
                                        completingBuyIds.remove(buy.id)
                                    }
                                },
                                contentDescription = "Mark ${buy.name} bought"
                            )
                            Text(
                                text = buy.name,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = FontWeight.Medium,
                                    textDecoration = if (visualChecked) TextDecoration.LineThrough else TextDecoration.None
                                ),
                                color = if (visualChecked) colors.mutedForeground else colors.foreground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            )
                            if (dueLabel.isNotBlank()) {
                                XBadge(text = dueLabel, variant = dueVariant)
                            }
                        }
                    }
                    val remaining = activeBuyItems.size - buyPreview.size
                    if (remaining > 0) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onViewAllBuy)
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = "+$remaining more ${if (remaining == 1) "item" else "items"} in Buy list",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                                color = colors.primary
                            )
                            Spacer(Modifier.width(2.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
