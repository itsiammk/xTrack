package com.example.ui.screens

import androidx.compose.runtime.Composable
import com.example.ui.XTrackUiState
import com.example.ui.components.SelectOption
import com.example.ui.components.XDatePickerSheet
import com.example.ui.components.XSelectSheet
import com.example.ui.components.XTimePickerSheet

internal data class EditableLineItem(
    val id: Long = System.nanoTime(),
    val name: String = "",
    val amountText: String = ""
)

@Composable
internal fun AddSheetPickers(
    state: XTrackUiState,
    desiredCategoryKind: String,
    accountId: Long,
    toAccountId: Long,
    selectedCategoryId: Long?,
    personId: Long,
    dateEpochDay: Long,
    reminderTime: String,
    showAccountPicker: Boolean,
    showToAccountPicker: Boolean,
    showCategoryPicker: Boolean,
    showPersonPicker: Boolean,
    showDatePicker: Boolean,
    showTimePicker: Boolean,
    onAccountSelected: (Long) -> Unit,
    onToAccountSelected: (Long) -> Unit,
    onCategorySelected: (Long) -> Unit,
    onPersonSelected: (Long) -> Unit,
    onDateSelected: (Long) -> Unit,
    onTimeSelected: (String) -> Unit,
    onCreateCategoryQuick: (String, String, (Long) -> Unit) -> Unit,
    onCreatePersonQuick: (String, (Long) -> Unit) -> Unit,
    onDismissAccountPicker: () -> Unit,
    onDismissToAccountPicker: () -> Unit,
    onDismissCategoryPicker: () -> Unit,
    onDismissPersonPicker: () -> Unit,
    onDismissDatePicker: () -> Unit,
    onDismissTimePicker: () -> Unit
) {
    if (showAccountPicker) {
        XSelectSheet(
            title = "Choose account",
            options = state.activeAccounts.map { SelectOption(it.id, it.name, it.type.replace("_", " "), it.type.lowercase()) },
            selectedValue = accountId,
            onSelect = onAccountSelected,
            onDismiss = onDismissAccountPicker
        )
    }
    if (showToAccountPicker) {
        XSelectSheet(
            title = "Destination account",
            options = state.activeAccounts.map { SelectOption(it.id, it.name, it.type.replace("_", " "), it.type.lowercase()) },
            selectedValue = toAccountId,
            onSelect = onToAccountSelected,
            onDismiss = onDismissToAccountPicker
        )
    }
    if (showCategoryPicker) {
        XSelectSheet(
            title = "Choose category",
            options = state.categories.filter { it.kind == desiredCategoryKind }.map {
                SelectOption(it.id, it.name, iconKey = it.icon)
            },
            selectedValue = selectedCategoryId,
            searchable = true,
            createLabel = "New category",
            onCreate = { newName ->
                if (newName.isNotBlank()) {
                    onCreateCategoryQuick(newName, desiredCategoryKind, onCategorySelected)
                }
            },
            onSelect = onCategorySelected,
            onDismiss = onDismissCategoryPicker
        )
    }
    if (showPersonPicker) {
        XSelectSheet(
            title = "Choose person",
            options = state.people.map { SelectOption(it.id, it.name, it.aliases.takeIf { a -> a.isNotBlank() }) },
            selectedValue = personId,
            searchable = true,
            createLabel = "Add person",
            onCreate = { newName ->
                if (newName.isNotBlank()) {
                    onCreatePersonQuick(newName, onPersonSelected)
                }
            },
            onSelect = onPersonSelected,
            onDismiss = onDismissPersonPicker
        )
    }
    if (showDatePicker) {
        XDatePickerSheet(
            initialEpochDay = dateEpochDay,
            onSelect = onDateSelected,
            onDismiss = onDismissDatePicker
        )
    }
    if (showTimePicker) {
        XTimePickerSheet(
            title = "Reminder time",
            initialTime24h = reminderTime,
            onSelect = onTimeSelected,
            onDismiss = onDismissTimePicker
        )
    }
}
