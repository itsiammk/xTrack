package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PeopleOutline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ai.RuleParser
import com.example.data.local.LedgerEntryEntity
import com.example.data.local.LedgerKind
import com.example.data.local.PersonEntity
import com.example.domain.util.DateUtils
import com.example.domain.util.MoneyUtils
import com.example.ui.AddSheetRequest
import com.example.ui.XTrackUiState
import com.example.ui.components.SelectOption
import com.example.ui.components.XBadge
import com.example.ui.components.XBadgeVariant
import com.example.ui.components.XButton
import com.example.ui.components.XButtonSize
import com.example.ui.components.XButtonVariant
import com.example.ui.components.XCard
import com.example.ui.components.XDatePickerSheet
import com.example.ui.components.XDialog
import com.example.ui.components.XEmptyState
import com.example.ui.components.XInput
import com.example.ui.components.XSelectSheet
import com.example.ui.components.XSelectTrigger
import com.example.ui.components.XSeparator
import com.example.ui.components.XSheet
import com.example.ui.theme.TabularNumberStyle
import com.example.ui.theme.XTheme
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PeopleScreen(
    state: XTrackUiState,
    showAddPersonTrigger: Boolean,
    onDismissAddPerson: () -> Unit,
    onSelectPerson: (Long?) -> Unit,
    onCreatePerson: (String, String) -> Unit,
    onUpdatePerson: (PersonEntity, String, String) -> Unit = { _, _, _ -> },
    onDeletePerson: (PersonEntity) -> Unit = {},
    onOpenAddLedger: (AddSheetRequest) -> Unit,
    onSaveLedgerEntry: (LedgerEntryEntity) -> Unit,
    onDeleteLedgerEntry: (LedgerEntryEntity) -> Unit
) {
    val colors = XTheme.colors
    val selectedPerson = state.people.firstOrNull { it.id == state.selectedPersonId }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isTwoPane = maxWidth >= 700.dp

        if (isTwoPane) {
            Row(modifier = Modifier.fillMaxSize()) {
                Box(modifier = Modifier.weight(0.42f).fillMaxHeight()) {
                    PeopleListPane(
                        state = state,
                        selectedPersonId = selectedPerson?.id,
                        onSelectPerson = onSelectPerson,
                        onOpenAddLedger = onOpenAddLedger
                    )
                }
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .fillMaxHeight()
                        .background(colors.border)
                )
                Box(modifier = Modifier.weight(0.58f).fillMaxHeight()) {
                    if (selectedPerson != null) {
                        PersonDetailView(
                            person = selectedPerson,
                            state = state,
                            showBackButton = false,
                            onBack = { onSelectPerson(null) },
                            onUpdatePerson = { name, aliases -> onUpdatePerson(selectedPerson, name, aliases) },
                            onDeletePerson = {
                                onDeletePerson(selectedPerson)
                                onSelectPerson(null)
                            },
                            onOpenAddLedger = {
                                onOpenAddLedger(
                                    AddSheetRequest(
                                        initialTab = RuleParser.ManualTab.LEND_BORROW,
                                        preselectedPersonId = selectedPerson.id
                                    )
                                )
                            },
                            onSaveLedgerEntry = onSaveLedgerEntry,
                            onDeleteLedgerEntry = onDeleteLedgerEntry
                        )
                    } else {
                        Box(
                            modifier = Modifier.fillMaxSize().padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            XEmptyState(
                                icon = Icons.Outlined.PeopleOutline,
                                title = "Select a person",
                                description = "Choose someone from the list to inspect their udhaar ledger, settle balances, or add an entry."
                            )
                        }
                    }
                }
            }
        } else if (selectedPerson != null) {
            PersonDetailView(
                person = selectedPerson,
                state = state,
                showBackButton = true,
                onBack = { onSelectPerson(null) },
                onUpdatePerson = { name, aliases -> onUpdatePerson(selectedPerson, name, aliases) },
                onDeletePerson = {
                    onDeletePerson(selectedPerson)
                    onSelectPerson(null)
                },
                onOpenAddLedger = {
                    onOpenAddLedger(
                        AddSheetRequest(
                            initialTab = RuleParser.ManualTab.LEND_BORROW,
                            preselectedPersonId = selectedPerson.id
                        )
                    )
                },
                onSaveLedgerEntry = onSaveLedgerEntry,
                onDeleteLedgerEntry = onDeleteLedgerEntry
            )
        } else {
            PeopleListPane(
                state = state,
                selectedPersonId = null,
                onSelectPerson = onSelectPerson,
                onOpenAddLedger = onOpenAddLedger
            )
        }
    }

    if (showAddPersonTrigger) {
        var name by remember { mutableStateOf("") }
        var aliases by remember { mutableStateOf("") }
        var err by remember { mutableStateOf<String?>(null) }
        XSheet(onDismiss = onDismissAddPerson, title = "Add person") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                XInput(value = name, onValueChange = { name = it; err = null }, label = "Name", placeholder = "e.g. Kamlesh", errorText = err)
                XInput(value = aliases, onValueChange = { aliases = it }, label = "Aliases (optional)", placeholder = "Comma-separated nicknames")
                XButton(
                    onClick = {
                        if (name.isBlank()) { err = "Enter a name"; return@XButton }
                        onCreatePerson(name.trim(), aliases.trim())
                        onDismissAddPerson()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Add person") }
            }
        }
    }
}

@Composable
private fun PeopleListPane(
    state: XTrackUiState,
    selectedPersonId: Long?,
    onSelectPerson: (Long?) -> Unit,
    onOpenAddLedger: (AddSheetRequest) -> Unit
) {
    val colors = XTheme.colors
    val totalOwedToMe = remember(state.personBalances) {
        state.personBalances.values.filter { it > 0L }.sum()
    }
    val totalIOwe = remember(state.personBalances) {
        state.personBalances.values.filter { it < 0L }.sumOf { -it }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text("People", style = MaterialTheme.typography.titleLarge, color = colors.foreground)
        }

        item {
            XCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("You are owed", style = MaterialTheme.typography.bodySmall, color = colors.mutedForeground)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = MoneyUtils.formatInr(totalOwedToMe),
                            style = MaterialTheme.typography.titleLarge.merge(TabularNumberStyle),
                            color = if (totalOwedToMe > 0L) colors.success else colors.foreground
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("You owe", style = MaterialTheme.typography.bodySmall, color = colors.mutedForeground)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = MoneyUtils.formatInr(totalIOwe),
                            style = MaterialTheme.typography.titleLarge.merge(TabularNumberStyle),
                            color = if (totalIOwe > 0L) colors.destructive else colors.foreground
                        )
                    }
                }
            }
        }

        if (state.people.isEmpty()) {
            item {
                XEmptyState(
                    icon = Icons.Outlined.PeopleOutline,
                    title = "No people yet",
                    description = "Track money you lend or borrow — it stays separate from Spent and Received.",
                    actionLabel = "Add person",
                    onAction = {
                        onOpenAddLedger(AddSheetRequest(RuleParser.ManualTab.LEND_BORROW))
                    }
                )
            }
        } else {
            items(state.people, key = { it.id }) { person ->
                val bal = state.personBalances[person.id] ?: 0L
                val isSelected = selectedPersonId == person.id
                val initials = person.name.split(" ").filter { it.isNotBlank() }.take(2)
                    .joinToString("") { it.first().uppercase() }.ifBlank { "?" }
                XCard(
                    onClick = { onSelectPerson(person.id) },
                    contentPadding = 14.dp,
                    modifier = if (isSelected) {
                        Modifier.border(1.5.dp, colors.primary, androidx.compose.foundation.shape.RoundedCornerShape(if (colors.isGlass) 20.dp else 12.dp))
                    } else Modifier
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(if (isSelected) colors.primary.copy(alpha = 0.16f) else colors.muted)
                                .border(1.dp, if (isSelected) colors.primary else colors.border, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = initials,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = if (isSelected) colors.primary else colors.foreground
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = person.name,
                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                                color = colors.foreground
                            )
                            if (person.aliases.isNotBlank()) {
                                Text(
                                    text = person.aliases,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.mutedForeground
                                )
                            }
                        }
                        when {
                            bal > 0L -> XBadge(
                                text = "owes you ${MoneyUtils.formatInr(bal)}",
                                variant = XBadgeVariant.Success
                            )
                            bal < 0L -> XBadge(
                                text = "you owe ${MoneyUtils.formatInr(-bal)}",
                                variant = XBadgeVariant.Destructive
                            )
                            else -> XBadge(text = "settled", variant = XBadgeVariant.Secondary)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PersonDetailView(
    person: PersonEntity,
    state: XTrackUiState,
    showBackButton: Boolean,
    onBack: () -> Unit,
    onUpdatePerson: (String, String) -> Unit,
    onDeletePerson: () -> Unit,
    onOpenAddLedger: () -> Unit,
    onSaveLedgerEntry: (LedgerEntryEntity) -> Unit,
    onDeleteLedgerEntry: (LedgerEntryEntity) -> Unit
) {
    if (showBackButton) {
        BackHandler(onBack = onBack)
    }
    val colors = XTheme.colors
    val balance = state.personBalances[person.id] ?: 0L
    val entries = remember(state.ledgerEntries, person.id) {
        state.ledgerEntries.filter { it.personId == person.id }
    }
    val accountsById = remember(state.accounts) { state.accounts.associateBy { it.id } }

    var showSettleSheet by remember { mutableStateOf(false) }
    var showEditPersonSheet by remember { mutableStateOf(false) }
    var showDeletePersonDialog by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (showBackButton) 8.dp else 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (showBackButton) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back to People", tint = colors.foreground)
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = person.name,
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.foreground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (person.aliases.isNotBlank()) {
                    Text(
                        text = person.aliases,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.mutedForeground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            IconButton(
                onClick = { showEditPersonSheet = true },
                modifier = Modifier.testTag("person_edit_button")
            ) {
                Icon(Icons.Outlined.Edit, contentDescription = "Edit ${person.name}", tint = colors.foreground)
            }
            IconButton(
                onClick = { showDeletePersonDialog = true },
                modifier = Modifier.testTag("person_delete_button")
            ) {
                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete ${person.name}", tint = colors.destructive)
            }
        }
        XSeparator()

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                XCard {
                    Text(
                        text = when {
                            balance > 0L -> "Owes you"
                            balance < 0L -> "You owe"
                            else -> "All settled"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.mutedForeground
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = MoneyUtils.formatInr(abs(balance)),
                        style = MaterialTheme.typography.headlineLarge.merge(TabularNumberStyle),
                        color = when {
                            balance > 0L -> colors.success
                            balance < 0L -> colors.destructive
                            else -> colors.foreground
                        }
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        XButton(
                            onClick = onOpenAddLedger,
                            variant = XButtonVariant.Outline,
                            size = XButtonSize.Sm,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text("Add entry")
                        }
                        if (balance != 0L) {
                            XButton(
                                onClick = { showSettleSheet = true },
                                size = XButtonSize.Sm,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.CheckCircleOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text("Settle up")
                            }
                        }
                    }
                }
            }

            if (entries.isEmpty()) {
                item {
                    XEmptyState(
                        icon = Icons.Outlined.PeopleOutline,
                        title = "No entries yet",
                        description = "Record money lent, borrowed, or repaid with ${person.name}."
                    )
                }
            } else {
                items(entries, key = { it.id }) { le ->
                    val kindLabel = when (le.kind) {
                        LedgerKind.LEND -> "You gave"
                        LedgerKind.BORROW -> "You took"
                        LedgerKind.REPAY_RECEIVED -> "They repaid"
                        LedgerKind.REPAY_PAID -> "You repaid"
                        else -> le.kind
                    }
                    val amtColor = when (le.kind) {
                        LedgerKind.LEND, LedgerKind.REPAY_RECEIVED -> colors.success
                        else -> colors.destructive
                    }
                    XCard(contentPadding = 12.dp) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(kindLabel, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = colors.foreground)
                                Text(
                                    text = listOfNotNull(
                                        DateUtils.formatShortDate(le.dateEpochDay),
                                        accountsById[le.accountId]?.name,
                                        le.note
                                    ).joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.mutedForeground
                                )
                            }
                            Text(
                                text = MoneyUtils.formatInr(le.amountPaise),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold).merge(TabularNumberStyle),
                                color = amtColor
                            )
                            IconButton(onClick = { onDeleteLedgerEntry(le) }) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete entry", tint = colors.mutedForeground, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSettleSheet) {
        val isReceiving = balance > 0L
        var amtText by remember(balance) { mutableStateOf(MoneyUtils.formatRupeesPlain(abs(balance))) }
        var accId by remember {
            mutableLongStateOf(
                state.activeAccounts.firstOrNull { it.id == state.prefs.defaultAccountId }?.id
                    ?: state.activeAccounts.firstOrNull()?.id ?: 0L
            )
        }
        var dateDay by remember(state.todayEpochDay) { mutableLongStateOf(state.todayEpochDay) }
        var err by remember { mutableStateOf<String?>(null) }
        var showAccPicker by remember { mutableStateOf(false) }
        var showDatePicker by remember { mutableStateOf(false) }

        XSheet(
            onDismiss = { showSettleSheet = false },
            title = if (isReceiving) "Settle · ${person.name} pays you" else "Settle · You pay ${person.name}"
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                XInput(
                    value = amtText,
                    onValueChange = { amtText = it; err = null },
                    label = "Amount (partial allowed)",
                    errorText = err,
                    leadingContent = { Text("₹", style = MaterialTheme.typography.titleMedium, color = colors.mutedForeground) }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    XSelectTrigger(
                        label = "Account",
                        valueText = state.activeAccounts.firstOrNull { it.id == accId }?.name.orEmpty(),
                        placeholder = "Choose account",
                        onClick = { showAccPicker = true },
                        modifier = Modifier.weight(1f)
                    )
                    XSelectTrigger(
                        label = "Date",
                        valueText = DateUtils.formatRelativeDay(dateDay),
                        placeholder = "Date",
                        leadingIcon = Icons.Outlined.CalendarToday,
                        onClick = { showDatePicker = true },
                        modifier = Modifier.weight(1f)
                    )
                }
                XButton(
                    onClick = {
                        val paise = MoneyUtils.parseHinglishAmountToPaise(amtText)
                        if (paise == null) { err = "Enter a valid positive amount"; return@XButton }
                        onSaveLedgerEntry(
                            LedgerEntryEntity(
                                personId = person.id,
                                kind = if (isReceiving) LedgerKind.REPAY_RECEIVED else LedgerKind.REPAY_PAID,
                                amountPaise = paise,
                                accountId = accId,
                                dateEpochDay = dateDay,
                                note = "Settled up"
                            )
                        )
                        showSettleSheet = false
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Record repayment") }
            }
        }

        if (showAccPicker) {
            XSelectSheet(
                title = "Choose account",
                options = state.activeAccounts.map { SelectOption(it.id, it.name, it.type.replace("_", " "), it.type.lowercase()) },
                selectedValue = accId,
                onSelect = { accId = it },
                onDismiss = { showAccPicker = false }
            )
        }
        if (showDatePicker) {
            XDatePickerSheet(initialEpochDay = dateDay, onSelect = { dateDay = it }, onDismiss = { showDatePicker = false })
        }
    }

    if (showEditPersonSheet) {
        var editName by remember(person.id, person.name) { mutableStateOf(person.name) }
        var editAliases by remember(person.id, person.aliases) { mutableStateOf(person.aliases) }
        var editErr by remember { mutableStateOf<String?>(null) }
        XSheet(onDismiss = { showEditPersonSheet = false }, title = "Edit person") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                XInput(
                    value = editName,
                    onValueChange = { editName = it; editErr = null },
                    label = "Name",
                    placeholder = "e.g. Kamlesh",
                    errorText = editErr,
                    modifier = Modifier.testTag("person_edit_name_input")
                )
                XInput(
                    value = editAliases,
                    onValueChange = { editAliases = it },
                    label = "Aliases (optional)",
                    placeholder = "Comma-separated nicknames for voice/AI matching",
                    modifier = Modifier.testTag("person_edit_aliases_input")
                )
                XButton(
                    onClick = {
                        if (editName.isBlank()) {
                            editErr = "Enter a name"
                            return@XButton
                        }
                        onUpdatePerson(editName.trim(), editAliases.trim())
                        showEditPersonSheet = false
                    },
                    modifier = Modifier.fillMaxWidth().testTag("person_edit_save_button")
                ) { Text("Save changes") }
            }
        }
    }

    if (showDeletePersonDialog) {
        val entryCount = entries.size
        val desc = if (entryCount == 0) {
            "Remove ${person.name} from People? They have no ledger entries."
        } else {
            val word = if (entryCount == 1) "1 ledger entry" else "$entryCount ledger entries"
            "Deleting ${person.name} will also permanently delete $word. Any regular transactions will be kept without the person tag."
        }
        XDialog(
            title = "Delete ${person.name}?",
            description = desc,
            confirmLabel = "Delete",
            destructive = true,
            onConfirm = {
                showDeletePersonDialog = false
                onDeletePerson()
            },
            onDismiss = { showDeletePersonDialog = false }
        )
    }
}
