package com.example.ui.components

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddShoppingCart
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CardGiftcard
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PeopleOutline
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.BuyItemEntity
import com.example.data.local.PersonEntity
import com.example.data.local.ReminderEntity
import com.example.data.local.TodoEntity
import com.example.data.local.TransactionEntity
import com.example.data.local.TransactionType
import com.example.domain.util.DateUtils
import com.example.domain.util.MoneyUtils
import com.example.rewards.RewardOfferStatus
import com.example.rewards.RewardOfferUi
import com.example.ui.XTrackUiState
import com.example.ui.theme.TabularNumberStyle
import com.example.ui.theme.XTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UniversalSearchSheet(
    state: XTrackUiState,
    rewardOffers: List<RewardOfferUi>,
    onDismiss: () -> Unit,
    onOpenTransaction: (TransactionEntity) -> Unit,
    onOpenPerson: (PersonEntity) -> Unit,
    onOpenBuy: (BuyItemEntity) -> Unit,
    onOpenTodo: (TodoEntity) -> Unit,
    onOpenReminder: (ReminderEntity) -> Unit,
    onOpenReward: (RewardOfferUi) -> Unit,
    onAskAi: (String) -> Unit
) {
    val colors = XTheme.colors
    var query by rememberSaveable { mutableStateOf("") }
    val trimmed = query.trim()
    val q = trimmed.lowercase()

    val accountsById = remember(state.accounts) { state.accounts.associateBy { it.id } }
    val categoriesById = remember(state.categories) { state.categories.associateBy { it.id } }

    val matchedTx = remember(state.transactions, q, accountsById, categoriesById) {
        if (q.isEmpty()) emptyList()
        else state.transactions.filter { tx ->
            val catName = categoriesById[tx.categoryId]?.name.orEmpty()
            val accName = accountsById[tx.accountId]?.name.orEmpty()
            val toAccName = accountsById[tx.toAccountId]?.name.orEmpty()
            val hay = listOfNotNull(
                tx.payee,
                tx.note,
                catName,
                accName,
                toAccName,
                MoneyUtils.formatRupeesPlain(tx.amountPaise)
            ).joinToString(" ").lowercase()
            q in hay
        }.take(8)
    }

    val matchedPeople = remember(state.people, q) {
        if (q.isEmpty()) emptyList()
        else state.people.filter { p ->
            q in p.name.lowercase() || q in p.aliases.lowercase()
        }.take(6)
    }

    val matchedBuy = remember(state.buyItems, q) {
        if (q.isEmpty()) emptyList()
        else state.buyItems.filter { q in it.name.lowercase() }.take(6)
    }

    val matchedTodos = remember(state.todos, q) {
        if (q.isEmpty()) emptyList()
        else state.todos.filter { q in it.title.lowercase() }.take(6)
    }

    val matchedReminders = remember(state.reminders, q) {
        if (q.isEmpty()) emptyList()
        else state.reminders.filter {
            q in it.title.lowercase() || q in it.note.orEmpty().lowercase()
        }.take(6)
    }

    val matchedRewards = remember(rewardOffers, q) {
        if (q.isEmpty()) emptyList()
        else rewardOffers.filter { offerUi ->
            val hay = listOfNotNull(
                offerUi.offer.title,
                offerUi.offer.notes,
                offerUi.card.name,
                offerUi.card.last4,
                offerUi.account.name
            ).joinToString(" ").lowercase()
            q in hay
        }.take(6)
    }

    val totalMatches = matchedTx.size + matchedPeople.size + matchedBuy.size +
        matchedTodos.size + matchedReminders.size + matchedRewards.size

    XSheet(
        onDismiss = onDismiss,
        title = "Search everything",
        subtitle = "Transactions, people, buy list, tasks, reminders & rewards"
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            XInput(
                value = query,
                onValueChange = { query = it },
                placeholder = "Search swiggy, Kamlesh, HDFC, visa, dentist…",
                leadingContent = {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = null,
                        tint = colors.mutedForeground,
                        modifier = Modifier.size(18.dp)
                    )
                },
                trailingContent = if (query.isNotEmpty()) {
                    {
                        IconButton(
                            onClick = { query = "" },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Clear search",
                                tint = colors.mutedForeground,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                } else null,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    if (totalMatches == 0 && trimmed.isNotEmpty()) {
                        onAskAi(trimmed)
                    }
                }),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("universal_search_input")
            )

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (q.isEmpty()) {
                    item {
                        XCard(contentPadding = 14.dp) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "Instant offline search",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = colors.foreground
                                )
                                Text(
                                    text = "Type a merchant, person, amount, item to buy, or card benefit. Tap any result to open or edit it.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.mutedForeground
                                )
                                Text(
                                    text = "${state.transactions.size} transactions · ${state.people.size} people · ${state.buyItems.count { !it.done }} to buy · ${rewardOffers.size} rewards",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.primary
                                )
                            }
                        }
                    }
                } else if (totalMatches == 0) {
                    item {
                        XEmptyState(
                            icon = Icons.Outlined.Search,
                            title = "No local matches for \"$trimmed\"",
                            description = "Try another keyword or ask AI to analyze your records.",
                            actionLabel = "Ask AI about \"$trimmed\"",
                            onAction = { onAskAi(trimmed) }
                        )
                    }
                } else {
                    if (matchedTx.isNotEmpty()) {
                        item { SearchSectionLabel("Transactions", matchedTx.size) }
                        items(matchedTx, key = { "search_tx_${it.id}" }) { tx ->
                            val cat = categoriesById[tx.categoryId]
                            val acc = accountsById[tx.accountId]
                            val toAcc = accountsById[tx.toAccountId]
                            val title = when (tx.type) {
                                TransactionType.TRANSFER -> "${acc?.name ?: "Account"} → ${toAcc?.name ?: "Account"}"
                                else -> tx.payee ?: tx.note ?: cat?.name ?: "Transaction"
                            }
                            val sub = listOfNotNull(
                                DateUtils.formatRelativeDay(tx.dateEpochDay, state.todayEpochDay),
                                cat?.name,
                                acc?.name
                            ).joinToString(" · ")
                            val dir = when (tx.type) {
                                TransactionType.EXPENSE -> AmountDirection.SPENT
                                TransactionType.INCOME -> AmountDirection.RECEIVED
                                else -> null
                            }
                            SearchResultRow(
                                icon = if (tx.type == TransactionType.TRANSFER) Icons.Outlined.SwapHoriz else Icons.Outlined.ReceiptLong,
                                title = title,
                                subtitle = sub,
                                trailingText = MoneyUtils.formatInr(tx.amountPaise),
                                trailingColor = colors.foreground,
                                trailingDirection = dir,
                                trailingAmountPaise = tx.amountPaise,
                                onClick = { onOpenTransaction(tx) }
                            )
                        }
                    }

                    if (matchedPeople.isNotEmpty()) {
                        item { SearchSectionLabel("People", matchedPeople.size) }
                        items(matchedPeople, key = { "search_person_${it.id}" }) { person ->
                            val bal = state.personBalances[person.id] ?: 0L
                            val balText = when {
                                bal > 0L -> "Owes ${MoneyUtils.formatInr(bal)}"
                                bal < 0L -> "Owe ${MoneyUtils.formatInr(-bal)}"
                                else -> "Settled"
                            }
                            SearchResultRow(
                                icon = Icons.Outlined.PeopleOutline,
                                title = person.name,
                                subtitle = person.aliases.ifBlank { "Tap to open ledger" },
                                trailingText = balText,
                                trailingColor = when {
                                    bal > 0L -> colors.success
                                    bal < 0L -> colors.destructive
                                    else -> colors.mutedForeground
                                },
                                onClick = { onOpenPerson(person) }
                            )
                        }
                    }

                    if (matchedRewards.isNotEmpty()) {
                        item { SearchSectionLabel("Card rewards", matchedRewards.size) }
                        items(matchedRewards, key = { "search_reward_${it.offer.id}" }) { offerUi ->
                            val badgeText = when {
                                !offerUi.offer.isActive -> "Paused"
                                offerUi.status == RewardOfferStatus.REDEEMED -> "Redeemed"
                                offerUi.status == RewardOfferStatus.EXPIRING_SOON -> "${offerUi.daysLeft}d left"
                                offerUi.status == RewardOfferStatus.MISSED -> "Missed"
                                else -> "Available"
                            }
                            SearchResultRow(
                                icon = Icons.Outlined.CardGiftcard,
                                title = offerUi.offer.title,
                                subtitle = "${offerUi.card.name} · ${offerUi.account.name}",
                                trailingText = badgeText,
                                trailingColor = if (offerUi.status == RewardOfferStatus.EXPIRING_SOON) colors.warning else colors.foreground,
                                onClick = { onOpenReward(offerUi) }
                            )
                        }
                    }

                    if (matchedReminders.isNotEmpty()) {
                        item { SearchSectionLabel("Reminders", matchedReminders.size) }
                        items(matchedReminders, key = { "search_rem_${it.id}" }) { rem ->
                            SearchResultRow(
                                icon = Icons.Outlined.NotificationsActive,
                                title = rem.title,
                                subtitle = "${DateUtils.formatRelativeDay(rem.epochDay, state.todayEpochDay)} · ${DateUtils.formatTime12h(rem.timeOfDay)}",
                                trailingText = if (rem.done) "Done" else "Active",
                                trailingColor = if (rem.done) colors.mutedForeground else colors.primary,
                                onClick = { onOpenReminder(rem) }
                            )
                        }
                    }

                    if (matchedTodos.isNotEmpty()) {
                        item { SearchSectionLabel("To-dos", matchedTodos.size) }
                        items(matchedTodos, key = { "search_todo_${it.id}" }) { todo ->
                            SearchResultRow(
                                icon = Icons.Outlined.CheckBox,
                                title = todo.title,
                                subtitle = todo.dueEpochDay?.let { DateUtils.formatRelativeDay(it, state.todayEpochDay) } ?: "No date",
                                trailingText = if (todo.done) "Done" else "Open",
                                trailingColor = if (todo.done) colors.mutedForeground else colors.foreground,
                                onClick = { onOpenTodo(todo) }
                            )
                        }
                    }

                    if (matchedBuy.isNotEmpty()) {
                        item { SearchSectionLabel("Buy list", matchedBuy.size) }
                        items(matchedBuy, key = { "search_buy_${it.id}" }) { buy ->
                            SearchResultRow(
                                icon = Icons.Outlined.AddShoppingCart,
                                title = buy.name,
                                subtitle = buy.dueType.lowercase().replaceFirstChar { it.uppercase() },
                                trailingText = if (buy.done) "Bought" else "To buy",
                                trailingColor = if (buy.done) colors.mutedForeground else colors.foreground,
                                onClick = { onOpenBuy(buy) }
                            )
                        }
                    }
                }
            }

            if (trimmed.isNotEmpty() && totalMatches > 0) {
                XButton(
                    onClick = { onAskAi(trimmed) },
                    variant = XButtonVariant.Outline,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("universal_search_ask_ai")
                ) {
                    Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text("Ask AI about \"$trimmed\"", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun SearchSectionLabel(title: String, count: Int) {
    Text(
        text = "$title ($count)",
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
        color = XTheme.colors.mutedForeground,
        modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
    )
}

@Composable
private fun SearchResultRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    trailingText: String,
    trailingColor: androidx.compose.ui.graphics.Color,
    trailingDirection: AmountDirection? = null,
    trailingAmountPaise: Long = 0L,
    onClick: () -> Unit
) {
    val colors = XTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(colors.secondary.copy(alpha = 0.45f))
            .border(1.dp, colors.border, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(colors.muted),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = colors.foreground, modifier = Modifier.size(17.dp))
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = colors.foreground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.mutedForeground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (trailingDirection != null) {
            AmountDirectionText(
                amountPaise = trailingAmountPaise,
                direction = trailingDirection,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                iconSize = 14.dp,
                showZeroNeutral = false
            )
        } else {
            Text(
                text = trailingText,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold).merge(TabularNumberStyle),
                color = trailingColor,
                maxLines = 1
            )
        }
    }
}
