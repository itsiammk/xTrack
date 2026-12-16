package com.example.ui.screens

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import com.example.ai.CommandType
import com.example.ai.ProposedCommand
import com.example.data.local.BuyDueType
import com.example.data.local.RecurringFrequency
import com.example.data.local.ReminderRepeat
import com.example.domain.util.DateUtils
import com.example.rewards.RewardOfferUi
import com.example.ui.XTrackUiState
import com.example.ui.components.SelectOption
import com.example.ui.components.XDatePickerSheet
import com.example.ui.components.XSelectSheet
import com.example.ui.components.XTimePickerSheet

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReviewPickersHost(
    commands: List<ProposedCommand>,
    state: XTrackUiState,
    rewardOffers: List<RewardOfferUi>,
    pickTypeForId: Long?,
    onDismissTypePicker: () -> Unit,
    pickAccountForId: Pair<Long, Boolean>?,
    onDismissAccountPicker: () -> Unit,
    pickCategoryForId: Pair<Long, String>?,
    onDismissCategoryPicker: () -> Unit,
    pickPersonForId: Long?,
    onDismissPersonPicker: () -> Unit,
    pickDateForId: Long?,
    onRequestDatePicker: (Long) -> Unit,
    onDismissDatePicker: () -> Unit,
    pickDueTypeForId: Long?,
    onDismissDueTypePicker: () -> Unit,
    pickFrequencyForId: Long?,
    onDismissFrequencyPicker: () -> Unit,
    pickRepeatForId: Long?,
    onDismissRepeatPicker: () -> Unit,
    pickEditFieldForId: Long?,
    onDismissEditFieldPicker: () -> Unit,
    editTimeForId: Long?,
    onDismissTimePicker: () -> Unit,
    pickRewardOfferForId: Long?,
    onDismissRewardOfferPicker: () -> Unit,
    pickRewardExpiryForId: Long?,
    onDismissRewardExpiryPicker: () -> Unit,
    onRemapCommandLocally: (Long, String) -> Unit,
    onUpdateOne: (Long, (ProposedCommand) -> ProposedCommand) -> Unit,
    onCreateCategoryQuick: (String, String, (Long) -> Unit) -> Unit,
    onCreatePersonQuick: (String, (Long) -> Unit) -> Unit
) {
    pickTypeForId?.let { localId ->
        val current = commands.firstOrNull { it.localId == localId }
        XSelectSheet(
            title = "Change entry type",
            options = CommandType.allEditableTypes.map { t ->
                SelectOption(value = t, label = CommandType.displayLabel(t))
            },
            selectedValue = current?.type,
            onSelect = { newType -> onRemapCommandLocally(localId, newType) },
            onDismiss = onDismissTypePicker
        )
    }

    pickAccountForId?.let { (localId, isTo) ->
        val current = commands.firstOrNull { it.localId == localId }
        XSelectSheet(
            title = if (isTo) "Destination account" else "Choose account",
            options = state.activeAccounts.map { SelectOption(it.id, it.name, it.type.replace("_", " "), it.type.lowercase()) },
            selectedValue = if (isTo) current?.toAccountId else current?.accountId,
            onSelect = { accId ->
                val acc = state.activeAccounts.firstOrNull { it.id == accId }
                onUpdateOne(localId) {
                    if (isTo) it.copy(toAccountId = accId, toAccountName = acc?.name)
                    else it.copy(accountId = accId, accountName = acc?.name)
                }
            },
            onDismiss = onDismissAccountPicker
        )
    }

    pickCategoryForId?.let { (localId, kind) ->
        val current = commands.firstOrNull { it.localId == localId }
        XSelectSheet(
            title = "Choose category",
            options = state.categories.filter { it.kind == kind }.map {
                SelectOption(it.id, it.name, iconKey = it.icon)
            },
            selectedValue = current?.categoryId,
            searchable = true,
            createLabel = "Create category",
            onCreate = { newName ->
                if (newName.isNotBlank()) {
                    onCreateCategoryQuick(newName, kind) { newId ->
                        onUpdateOne(localId) {
                            it.copy(
                                categoryId = newId,
                                categoryName = newName,
                                suggestedNewCategory = null,
                                isSuggestedNewCategory = false
                            )
                        }
                    }
                }
            },
            onSelect = { catId ->
                val cat = state.categories.firstOrNull { it.id == catId }
                onUpdateOne(localId) {
                    it.copy(
                        categoryId = catId,
                        categoryName = cat?.name,
                        suggestedNewCategory = null,
                        isSuggestedNewCategory = false
                    )
                }
            },
            onDismiss = onDismissCategoryPicker
        )
    }

    pickPersonForId?.let { localId ->
        val current = commands.firstOrNull { it.localId == localId }
        XSelectSheet(
            title = "Choose person",
            options = state.people.map { SelectOption(it.id, it.name, it.aliases.takeIf { a -> a.isNotBlank() }) },
            selectedValue = current?.personId,
            searchable = true,
            createLabel = "Add person",
            onCreate = { newName ->
                if (newName.isNotBlank()) {
                    onCreatePersonQuick(newName) { newId ->
                        onUpdateOne(localId) { it.copy(personId = newId, personName = newName, personIsNew = false) }
                    }
                }
            },
            onSelect = { pId ->
                val p = state.people.firstOrNull { it.id == pId }
                onUpdateOne(localId) { it.copy(personId = pId, personName = p?.name, personIsNew = false) }
            },
            onDismiss = onDismissPersonPicker
        )
    }

    pickDateForId?.let { localId ->
        val current = commands.firstOrNull { it.localId == localId }
        XDatePickerSheet(
            initialEpochDay = current?.dateEpochDay ?: state.todayEpochDay,
            onSelect = { day ->
                onUpdateOne(localId) {
                    when (it.type) {
                        CommandType.BUY_ITEM -> it.copy(dateEpochDay = day, dueType = BuyDueType.DATE)
                        CommandType.REMINDER, CommandType.RECURRING -> it.copy(
                            dateEpochDay = day,
                            dayOfPeriod = DateUtils.epochDayToYmd(day).third
                        )
                        else -> it.copy(dateEpochDay = day)
                    }
                }
            },
            onDismiss = onDismissDatePicker
        )
    }

    pickDueTypeForId?.let { localId ->
        val current = commands.firstOrNull { it.localId == localId }
        XSelectSheet(
            title = "When to buy",
            options = listOf(
                SelectOption(BuyDueType.TODAY, "Today"),
                SelectOption(BuyDueType.WEEK, "This week"),
                SelectOption(BuyDueType.MONTH, "This month"),
                SelectOption(BuyDueType.DATE, "Specific date"),
                SelectOption(BuyDueType.NONE, "No deadline")
            ),
            selectedValue = current?.dueType,
            onSelect = { due ->
                onUpdateOne(localId) {
                    it.copy(
                        dueType = due,
                        dateEpochDay = if (due == BuyDueType.DATE) it.dateEpochDay else null
                    )
                }
                if (due == BuyDueType.DATE) {
                    onRequestDatePicker(localId)
                }
            },
            onDismiss = onDismissDueTypePicker
        )
    }

    pickFrequencyForId?.let { localId ->
        val current = commands.firstOrNull { it.localId == localId }
        XSelectSheet(
            title = "Frequency",
            options = listOf(
                SelectOption(RecurringFrequency.WEEKLY, "Weekly"),
                SelectOption(RecurringFrequency.MONTHLY, "Monthly"),
                SelectOption(RecurringFrequency.YEARLY, "Yearly")
            ),
            selectedValue = current?.frequency,
            onSelect = { freq -> onUpdateOne(localId) { it.copy(frequency = freq) } },
            onDismiss = onDismissFrequencyPicker
        )
    }

    pickRepeatForId?.let { localId ->
        val current = commands.firstOrNull { it.localId == localId }
        XSelectSheet(
            title = "Repeat",
            options = listOf(
                SelectOption(ReminderRepeat.NONE, "Does not repeat"),
                SelectOption(ReminderRepeat.DAILY, "Daily"),
                SelectOption(ReminderRepeat.WEEKLY, "Weekly"),
                SelectOption(ReminderRepeat.MONTHLY, "Monthly"),
                SelectOption(ReminderRepeat.YEARLY, "Yearly")
            ),
            selectedValue = current?.repeat,
            onSelect = { rep -> onUpdateOne(localId) { it.copy(repeat = rep) } },
            onDismiss = onDismissRepeatPicker
        )
    }

    pickEditFieldForId?.let { localId ->
        val current = commands.firstOrNull { it.localId == localId }
        XSelectSheet(
            title = "Field to change",
            options = listOf(
                SelectOption("amount", "Amount"),
                SelectOption("category", "Category"),
                SelectOption("account", "Account"),
                SelectOption("date", "Date"),
                SelectOption("note", "Note"),
                SelectOption("delete", "Delete last entry")
            ),
            selectedValue = current?.editField?.lowercase(),
            onSelect = { field ->
                onUpdateOne(localId) {
                    it.copy(
                        editField = field,
                        editNewValue = if (field == "delete") "true" else it.editNewValue
                    )
                }
            },
            onDismiss = onDismissEditFieldPicker
        )
    }

    editTimeForId?.let { localId ->
        val current = commands.firstOrNull { it.localId == localId }
        XTimePickerSheet(
            title = "Reminder time",
            initialTime24h = current?.timeOfDay ?: state.prefs.defaultReminderTime,
            onSelect = { normalized ->
                onUpdateOne(localId) { it.copy(timeOfDay = normalized) }
            },
            onClear = {
                onUpdateOne(localId) { it.copy(timeOfDay = null) }
            },
            onDismiss = onDismissTimePicker
        )
    }

    pickRewardOfferForId?.let { localId ->
        val current = commands.firstOrNull { it.localId == localId }
        val activeOffers = rewardOffers.filter { it.offer.isActive }
        XSelectSheet(
            title = "Choose reward offer",
            options = activeOffers.map { o ->
                SelectOption(
                    value = o.offer.id,
                    label = "${o.offer.title} · ${o.card.name}",
                    subtitle = o.account.name
                )
            },
            selectedValue = current?.rewardOfferId,
            searchable = true,
            onSelect = { offerId ->
                val chosen = activeOffers.firstOrNull { it.offer.id == offerId }
                if (chosen != null) {
                    onUpdateOne(localId) {
                        it.copy(
                            rewardOfferId = chosen.offer.id,
                            rewardOfferTitle = chosen.offer.title,
                            rewardCardName = chosen.card.name,
                            amountPaise = it.amountPaise ?: chosen.offer.valueInr?.let { v -> v * 100L }
                        )
                    }
                }
            },
            onDismiss = onDismissRewardOfferPicker
        )
    }

    pickRewardExpiryForId?.let { localId ->
        val current = commands.firstOrNull { it.localId == localId }
        XDatePickerSheet(
            title = "Voucher expiry date",
            initialEpochDay = current?.rewardExpiryEpochDay ?: state.todayEpochDay,
            onSelect = { day ->
                onUpdateOne(localId) { it.copy(rewardExpiryEpochDay = day) }
            },
            onDismiss = onDismissRewardExpiryPicker
        )
    }
}
