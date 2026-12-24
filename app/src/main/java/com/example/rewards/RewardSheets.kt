package com.example.rewards

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.CardGiftcard
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.EventRepeat
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.domain.util.DateUtils
import com.example.ui.components.SelectOption
import com.example.ui.components.XBadge
import com.example.ui.components.XBadgeVariant
import com.example.ui.components.XButton
import com.example.ui.components.XButtonSize
import com.example.ui.components.XButtonVariant
import com.example.ui.components.XChip
import com.example.ui.components.XDatePickerSheet
import com.example.ui.components.XInput
import com.example.ui.components.XSegmentedControl
import com.example.ui.components.XSelectSheet
import com.example.ui.components.XSelectTrigger
import com.example.ui.components.XSeparator
import com.example.ui.components.XSheet
import com.example.ui.components.XSwitch
import com.example.ui.components.XTextarea
import com.example.ui.theme.XTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RewardFabMenuSheet(
    hasAccounts: Boolean,
    hasCards: Boolean,
    onAddAccount: () -> Unit,
    onAddCard: () -> Unit,
    onAddOffer: () -> Unit,
    onDismiss: () -> Unit
) {
    XSheet(onDismiss = onDismiss, title = "Add to Rewards", scrollable = true) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            FabMenuOptionRow(
                icon = Icons.Outlined.AccountBalance,
                title = "Add Account",
                subtitle = "Group cards by person or profile",
                onClick = { onDismiss(); onAddAccount() },
                tag = "reward_fab_add_account"
            )
            XSeparator()
            FabMenuOptionRow(
                icon = Icons.Outlined.CreditCard,
                title = "Add Card",
                subtitle = if (hasAccounts) "Credit or debit card under an account" else "Add an account first, or create one inside",
                onClick = { onDismiss(); onAddCard() },
                tag = "reward_fab_add_card"
            )
            XSeparator()
            FabMenuOptionRow(
                icon = Icons.Outlined.CardGiftcard,
                title = "Add Offer",
                subtitle = if (hasCards) "Recurring voucher, cashback, or OTT perk" else "Add a card first to attach an offer",
                enabled = hasCards,
                onClick = { onDismiss(); onAddOffer() },
                tag = "reward_fab_add_offer"
            )
        }
    }
}

@Composable
private fun FabMenuOptionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    tag: String,
    enabled: Boolean = true
) {
    val colors = XTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 12.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (enabled) colors.foreground else colors.mutedForeground.copy(alpha = 0.5f),
            modifier = Modifier.size(22.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = if (enabled) colors.foreground else colors.mutedForeground
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.mutedForeground
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddEditRewardAccountSheet(
    editing: RewardAccountEntity?,
    onSave: (RewardAccountEntity) -> Unit,
    onSaveAndAddCard: ((RewardAccountEntity) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    var name by rememberSaveable(editing?.id) { mutableStateOf(editing?.name.orEmpty()) }

    fun submit(addCardNext: Boolean) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        val entity = editing?.copy(name = clean) ?: RewardAccountEntity(name = clean)
        if (addCardNext && onSaveAndAddCard != null) {
            onSaveAndAddCard(entity)
        } else {
            onSave(entity)
        }
        onDismiss()
    }

    XSheet(
        onDismiss = onDismiss,
        title = if (editing == null) "Add account" else "Rename account",
        scrollable = true
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            XInput(
                value = name,
                onValueChange = { name = it },
                label = "Account name",
                placeholder = "e.g. Self, Family, Business",
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit(addCardNext = false) }),
                modifier = Modifier.testTag("reward_account_name_input")
            )
            XButton(
                onClick = { submit(addCardNext = false) },
                enabled = name.isNotBlank(),
                modifier = Modifier.fillMaxWidth().testTag("reward_account_save_button")
            ) {
                Text(if (editing == null) "Add account" else "Save changes")
            }
            if (editing == null && onSaveAndAddCard != null) {
                XButton(
                    onClick = { submit(addCardNext = true) },
                    enabled = name.isNotBlank(),
                    variant = XButtonVariant.Outline,
                    modifier = Modifier.fillMaxWidth().testTag("reward_account_save_and_add_card")
                ) {
                    Text("Save & add card")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DuplicateAccountBlueprintSheet(
    sourceAccountUi: RewardAccountUi,
    onConfirm: (newName: String, keepLast4: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = XTheme.colors
    val cardCount = sourceAccountUi.cards.size
    val offerCount = sourceAccountUi.cards.sumOf { it.offers.size }
    val cardWord = if (cardCount == 1) "card" else "cards"
    val offerWord = if (offerCount == 1) "offer" else "offers"

    var newName by rememberSaveable(sourceAccountUi.account.id) {
        mutableStateOf("${sourceAccountUi.account.name} (Copy)")
    }
    var keepLast4 by rememberSaveable(sourceAccountUi.account.id) { mutableStateOf(false) }

    fun submit() {
        val clean = newName.trim()
        if (clean.isEmpty()) return
        onConfirm(clean, keepLast4)
        onDismiss()
    }

    XSheet(
        onDismiss = onDismiss,
        title = "Copy account blueprint",
        subtitle = "From ${sourceAccountUi.account.name} · $cardCount $cardWord, $offerCount $offerWord",
        scrollable = true
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = "Creates a new account with the same cards and offers, starting fresh with no redemption history, dates, or saved codes.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.mutedForeground
            )
            XInput(
                value = newName,
                onValueChange = { newName = it },
                label = "New account name",
                placeholder = "e.g. Account 2, Spouse, Business",
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                modifier = Modifier.testTag("reward_duplicate_account_name_input")
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                    Text(
                        text = "Keep card last 4 digits",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.foreground
                    )
                    Text(
                        text = "Off by default since the new account usually has different card numbers",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.mutedForeground
                    )
                }
                XSwitch(
                    checked = keepLast4,
                    onCheckedChange = { keepLast4 = it },
                    modifier = Modifier.testTag("reward_duplicate_keep_last4_switch")
                )
            }
            XButton(
                onClick = { submit() },
                enabled = newName.isNotBlank(),
                modifier = Modifier.fillMaxWidth().testTag("reward_duplicate_account_confirm_button")
            ) {
                Text("Create copy")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddEditRewardCardSheet(
    editing: RewardCardEntity?,
    accounts: List<RewardAccountEntity>,
    preselectedAccountId: Long? = null,
    onCreateAccountInline: (String, (Long) -> Unit) -> Unit = { _, _ -> },
    onSave: (RewardCardEntity) -> Unit,
    onSaveAndAddOffer: ((RewardCardEntity) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    // Do NOT key on `accounts` so creating an account inline doesn't wipe out the selected accountId!
    var accountId by rememberSaveable(editing?.id, preselectedAccountId) {
        mutableLongStateOf(
            editing?.accountId
                ?: preselectedAccountId
                ?: accounts.firstOrNull()?.id
                ?: 0L
        )
    }
    LaunchedEffect(accounts) {
        if (accountId == 0L && accounts.isNotEmpty()) {
            accountId = accounts.first().id
        }
    }

    var name by rememberSaveable(editing?.id) { mutableStateOf(editing?.name.orEmpty()) }
    var cardType by rememberSaveable(editing?.id) { mutableStateOf(editing?.type ?: RewardCardType.CREDIT) }
    var last4 by rememberSaveable(editing?.id) { mutableStateOf(editing?.last4.orEmpty()) }
    var showAccountPicker by rememberSaveable { mutableStateOf(false) }

    val selectedAccName = accounts.firstOrNull { it.id == accountId }?.name.orEmpty()

    fun submit(addOfferNext: Boolean) {
        val clean = name.trim()
        if (clean.isEmpty() || accountId <= 0L) return
        val entity = RewardCardEntity(
            id = editing?.id ?: 0L,
            accountId = accountId,
            name = clean,
            type = cardType,
            last4 = last4.ifBlank { null }
        )
        if (addOfferNext && onSaveAndAddOffer != null) {
            onSaveAndAddOffer(entity)
        } else {
            onSave(entity)
        }
        onDismiss()
    }

    XSheet(
        onDismiss = onDismiss,
        title = if (editing == null) "Add card" else "Edit card"
    ) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            XSelectTrigger(
                label = "Account",
                valueText = selectedAccName,
                placeholder = if (accounts.isEmpty()) "Tap to create an account" else "Select account",
                onClick = { showAccountPicker = true },
                leadingIcon = Icons.Outlined.AccountBalance
            )
            XInput(
                value = name,
                onValueChange = { name = it },
                label = "Card name",
                placeholder = "e.g. HDFC Millennia, Axis Magnus",
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit(addOfferNext = false) }),
                modifier = Modifier.testTag("reward_card_name_input")
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Card type",
                    style = MaterialTheme.typography.labelMedium,
                    color = XTheme.colors.foreground
                )
                XSegmentedControl(
                    options = listOf("Credit", "Debit"),
                    selectedIndex = if (cardType == RewardCardType.DEBIT) 1 else 0,
                    onSelect = { cardType = if (it == 1) RewardCardType.DEBIT else RewardCardType.CREDIT }
                )
            }
            XInput(
                value = last4,
                onValueChange = { raw -> last4 = raw.filter { it.isDigit() }.take(4) },
                label = "Last 4 digits (optional)",
                placeholder = "1234",
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { submit(addOfferNext = false) })
            )
            XButton(
                onClick = { submit(addOfferNext = false) },
                enabled = name.isNotBlank() && accountId > 0L,
                modifier = Modifier.fillMaxWidth().testTag("reward_card_save_button")
            ) {
                Text(if (editing == null) "Add card" else "Save changes")
            }
            if (editing == null && onSaveAndAddOffer != null) {
                XButton(
                    onClick = { submit(addOfferNext = true) },
                    enabled = name.isNotBlank() && accountId > 0L,
                    variant = XButtonVariant.Outline,
                    modifier = Modifier.fillMaxWidth().testTag("reward_card_save_and_add_offer")
                ) {
                    Text("Save & add offer")
                }
            }
        }
    }

    if (showAccountPicker) {
        XSelectSheet(
            title = "Select account",
            options = accounts.map { SelectOption(it.id, it.name) },
            selectedValue = accountId,
            onSelect = { accountId = it },
            onDismiss = { showAccountPicker = false },
            createLabel = "New account",
            onCreate = { newName ->
                onCreateAccountInline(newName) { createdId ->
                    accountId = createdId
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddEditRewardOfferSheet(
    editing: RewardOfferEntity?,
    accounts: List<RewardAccountEntity>,
    cards: List<RewardCardEntity>,
    preselectedCardId: Long? = null,
    onSave: (RewardOfferEntity) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = XTheme.colors
    val today = remember { RewardCycleCalculator.todayEpochDay() }
    val accountNameById = remember(accounts) { accounts.associate { it.id to it.name } }

    var cardId by rememberSaveable(editing?.id, preselectedCardId) {
        mutableLongStateOf(
            editing?.cardId
                ?: preselectedCardId
                ?: cards.firstOrNull()?.id
                ?: 0L
        )
    }
    LaunchedEffect(cards) {
        if (cardId == 0L && cards.isNotEmpty()) {
            cardId = cards.first().id
        }
    }

    var title by rememberSaveable(editing?.id) { mutableStateOf(editing?.title.orEmpty()) }
    var frequency by rememberSaveable(editing?.id) { mutableStateOf(editing?.frequency ?: RewardFrequency.MONTHLY) }
    var customMonthsText by rememberSaveable(editing?.id) {
        mutableStateOf((editing?.customIntervalMonths ?: 2).toString())
    }
    var cycleBasis by rememberSaveable(editing?.id) { mutableStateOf(editing?.cycleBasis ?: RewardCycleBasis.CALENDAR) }
    var anchorDate by rememberSaveable(editing?.id) {
        mutableStateOf<Long?>(editing?.anchorDate ?: today)
    }
    var valueText by rememberSaveable(editing?.id) {
        mutableStateOf(editing?.valueInr?.toString().orEmpty())
    }
    var notes by rememberSaveable(editing?.id) { mutableStateOf(editing?.notes.orEmpty()) }
    var isActive by rememberSaveable(editing?.id) { mutableStateOf(editing?.isActive ?: true) }

    var showCardPicker by rememberSaveable { mutableStateOf(false) }
    var showDatePicker by rememberSaveable { mutableStateOf(false) }

    val selectedCard = cards.firstOrNull { it.id == cardId }
    val selectedCardLabel = selectedCard?.let { c ->
        val accName = accountNameById[c.accountId] ?: ""
        if (accName.isNotBlank()) "${c.name} ($accName)" else c.name
    }.orEmpty()

    val isCustom = frequency == RewardFrequency.CUSTOM
    val effectiveBasis = if (isCustom) RewardCycleBasis.ANNIVERSARY else cycleBasis
    val effectiveCustomMonths = if (isCustom) customMonthsText.toIntOrNull()?.coerceAtLeast(1) ?: 2 else null

    // Live cycle preview so users can verify schedule math before saving
    val previewCycle = remember(frequency, effectiveCustomMonths, effectiveBasis, anchorDate, today) {
        RewardCycleCalculator.cycleForDate(
            frequency = frequency,
            customIntervalMonths = effectiveCustomMonths,
            cycleBasis = effectiveBasis,
            anchorDate = if (effectiveBasis == RewardCycleBasis.ANNIVERSARY) (anchorDate ?: today) else anchorDate,
            referenceEpochDay = today
        )
    }

    XSheet(
        onDismiss = onDismiss,
        title = if (editing == null) "Add offer" else "Edit offer"
    ) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            XSelectTrigger(
                label = "Card",
                valueText = selectedCardLabel,
                placeholder = "Select card",
                onClick = { showCardPicker = true },
                leadingIcon = Icons.Outlined.CreditCard
            )
            XInput(
                value = title,
                onValueChange = { title = it },
                label = "Offer title",
                placeholder = "e.g. Nykaa ₹500 gift card, SonyLIV yearly",
                modifier = Modifier.testTag("reward_offer_title_input")
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Frequency",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.foreground
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val freqs = listOf(
                        RewardFrequency.MONTHLY to "Monthly",
                        RewardFrequency.QUARTERLY to "Quarterly",
                        RewardFrequency.HALF_YEARLY to "Half-yearly",
                        RewardFrequency.YEARLY to "Yearly",
                        RewardFrequency.CUSTOM to "Custom"
                    )
                    freqs.forEach { (key, label) ->
                        XChip(
                            label = label,
                            selected = frequency == key,
                            onClick = { frequency = key }
                        )
                    }
                }
            }

            if (isCustom) {
                XInput(
                    value = customMonthsText,
                    onValueChange = { customMonthsText = it.filter { ch -> ch.isDigit() }.take(2) },
                    label = "Repeat every (months)",
                    placeholder = "2",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Cycle basis",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.foreground
                    )
                    XSegmentedControl(
                        options = listOf("Calendar", "Anniversary"),
                        selectedIndex = if (cycleBasis == RewardCycleBasis.ANNIVERSARY) 1 else 0,
                        onSelect = {
                            cycleBasis = if (it == 1) RewardCycleBasis.ANNIVERSARY else RewardCycleBasis.CALENDAR
                        }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                XSelectTrigger(
                    label = if (effectiveBasis == RewardCycleBasis.ANNIVERSARY) {
                        if (isCustom) "Start anchor date" else "Anniversary anchor date"
                    } else {
                        "Track from date (optional)"
                    },
                    valueText = anchorDate?.let { DateUtils.formatShortDate(it) } ?: "",
                    placeholder = "No start date",
                    onClick = { showDatePicker = true },
                    leadingIcon = Icons.Outlined.CalendarToday,
                    modifier = Modifier.weight(1f)
                )
                if (effectiveBasis == RewardCycleBasis.CALENDAR && anchorDate != null) {
                    XButton(
                        onClick = { anchorDate = null },
                        variant = XButtonVariant.Outline,
                        size = XButtonSize.Sm
                    ) {
                        Text("Clear")
                    }
                }
            }

            // Live 1-line cycle preview
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.muted.copy(alpha = 0.65f))
                    .border(1.dp, colors.border, RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.EventRepeat,
                    contentDescription = null,
                    tint = colors.mutedForeground,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = "Current cycle: ${DateUtils.formatShortDate(previewCycle.cycleStart)} – ${DateUtils.formatShortDate(previewCycle.cycleEnd)} · Resets ${DateUtils.formatShortDate(previewCycle.cycleEnd + 1L)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.foreground
                )
            }

            XInput(
                value = valueText,
                onValueChange = { valueText = it.filter { ch -> ch.isDigit() }.take(8) },
                label = "Estimated value ₹ (optional)",
                placeholder = "e.g. 500",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
            )

            XTextarea(
                value = notes,
                onValueChange = { notes = it },
                label = "Notes (optional)",
                placeholder = "e.g. Claim via HDFC SmartBuy portal",
                minHeight = 52.dp
            )

            if (editing != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Offer active",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.foreground
                        )
                        Text(
                            text = "Paused offers won't send reminders or count toward cycle progress",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.mutedForeground
                        )
                    }
                    XSwitch(checked = isActive, onCheckedChange = { isActive = it })
                }
            }

            Spacer(Modifier.height(2.dp))
            XButton(
                onClick = {
                    val clean = title.trim()
                    if (clean.isNotEmpty() && cardId > 0L) {
                        val effectiveAnchor = if (effectiveBasis == RewardCycleBasis.ANNIVERSARY) {
                            anchorDate ?: today
                        } else {
                            anchorDate
                        }
                        onSave(
                            RewardOfferEntity(
                                id = editing?.id ?: 0L,
                                cardId = cardId,
                                title = clean,
                                frequency = frequency,
                                customIntervalMonths = effectiveCustomMonths,
                                cycleBasis = effectiveBasis,
                                anchorDate = effectiveAnchor,
                                valueInr = valueText.toLongOrNull()?.takeIf { it > 0L },
                                notes = notes.trim(),
                                isActive = isActive
                            )
                        )
                        onDismiss()
                    }
                },
                enabled = title.isNotBlank() && cardId > 0L,
                modifier = Modifier.fillMaxWidth().testTag("reward_offer_save_button")
            ) {
                Text(if (editing == null) "Add offer" else "Save changes")
            }
        }
    }

    if (showCardPicker) {
        XSelectSheet(
            title = "Select card",
            options = cards.map { c ->
                val accName = accountNameById[c.accountId]
                SelectOption(
                    value = c.id,
                    label = c.name,
                    subtitle = listOfNotNull(
                        accName,
                        if (c.type == RewardCardType.DEBIT) "Debit" else "Credit",
                        c.last4?.let { "••$it" }
                    ).joinToString(" · ")
                )
            },
            selectedValue = cardId,
            onSelect = { cardId = it },
            onDismiss = { showCardPicker = false }
        )
    }

    if (showDatePicker) {
        XDatePickerSheet(
            title = if (effectiveBasis == RewardCycleBasis.ANNIVERSARY) "Anchor date" else "Start tracking date",
            initialEpochDay = anchorDate ?: today,
            onSelect = { anchorDate = it },
            onDismiss = { showDatePicker = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DuplicateOfferToCardSheet(
    offerUi: RewardOfferUi,
    accounts: List<RewardAccountEntity>,
    cards: List<RewardCardEntity>,
    onConfirm: (RewardCardEntity) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = XTheme.colors
    val accountNameById = remember(accounts) { accounts.associate { it.id to it.name } }
    val orderedCards = remember(cards, offerUi.card.id) {
        cards.sortedWith(
            compareBy<RewardCardEntity> { it.id == offerUi.card.id }
                .thenBy { accountNameById[it.accountId].orEmpty() }
                .thenBy { it.name }
        )
    }

    XSheet(
        onDismiss = onDismiss,
        title = "Copy offer to card",
        subtitle = "${offerUi.offer.title} · starts fresh with no history"
    ) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (orderedCards.isEmpty()) {
                Text(
                    text = "Add another card first to copy this offer.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.mutedForeground
                )
            } else {
                orderedCards.forEach { card ->
                    val isCurrent = card.id == offerUi.card.id
                    val accName = accountNameById[card.accountId].orEmpty()
                    val meta = listOfNotNull(
                        accName.ifBlank { null },
                        if (card.type == RewardCardType.DEBIT) "Debit" else "Credit",
                        card.last4?.takeIf { it.isNotBlank() }?.let { "••$it" }
                    ).joinToString(" · ")
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.card)
                            .border(1.dp, colors.border, RoundedCornerShape(12.dp))
                            .clickable {
                                onConfirm(card)
                                onDismiss()
                            }
                            .padding(horizontal = 12.dp, vertical = 12.dp)
                            .testTag("reward_copy_offer_target_${card.id}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CreditCard,
                            contentDescription = null,
                            tint = colors.mutedForeground,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = card.name,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.foreground
                            )
                            if (meta.isNotBlank()) {
                                Text(
                                    text = meta,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.mutedForeground
                                )
                            }
                        }
                        if (isCurrent) {
                            XBadge(text = "Current", variant = XBadgeVariant.Secondary)
                        }
                    }
                }
            }
        }
    }
}
