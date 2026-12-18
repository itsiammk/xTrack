package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.InboxItemEntity
import com.example.data.local.InboxStatus
import com.example.data.local.ParseErrorCode
import com.example.domain.sms.SmsInboxMetaCodec
import com.example.domain.util.DateUtils
import com.example.ui.XTrackUiState
import com.example.ui.components.XBadge
import com.example.ui.components.XBadgeVariant
import com.example.ui.components.XButton
import com.example.ui.components.XButtonSize
import com.example.ui.components.XButtonVariant
import com.example.ui.components.XCard
import com.example.ui.components.XCheckbox
import com.example.ui.components.XDialog
import com.example.ui.components.XEmptyState
import com.example.ui.components.XInput
import com.example.ui.components.XSegmentedControl
import com.example.ui.components.XSeparator
import com.example.ui.components.XSheet
import com.example.ui.theme.XTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InboxScreen(
    state: XTrackUiState,
    onBack: () -> Unit,
    onOpenReview: (InboxItemEntity) -> Unit,
    onConfirmSmsQuick: (InboxItemEntity) -> Unit = {},
    onResolveSmsP2p: (InboxItemEntity, String) -> Unit = { _, _ -> },
    onLinkUnknownSmsAccount: (InboxItemEntity, Long?, String?, String?, String?) -> Unit = { _, _, _, _, _ -> },
    onRetryItem: (Long) -> Unit,
    onRetryAll: () -> Unit,
    onFileManually: (InboxItemEntity) -> Unit,
    onDeleteItem: (InboxItemEntity) -> Unit,
    onDeleteItemsBulk: (Set<Long>) -> Unit = {}
) {
    val colors = XTheme.colors
    var doneExpanded by remember { mutableStateOf(false) }
    var actionItem by remember { mutableStateOf<InboxItemEntity?>(null) }
    var unknownAccountSheetItem by remember { mutableStateOf<InboxItemEntity?>(null) }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var confirmBulkDelete by remember { mutableStateOf(false) }

    BackHandler(onBack = onBack)
    BackHandler(enabled = selectionMode) {
        selectionMode = false
        selectedIds = emptySet()
    }

    LaunchedEffect(state.inboxItems) {
        val validIds = state.inboxItems.mapTo(hashSetOf()) { it.id }
        val filtered = selectedIds.intersect(validIds)
        if (filtered.size != selectedIds.size) {
            selectedIds = filtered
        }
        if (state.inboxItems.isEmpty()) {
            selectionMode = false
        }
    }

    val ready = remember(state.inboxItems) { state.inboxItems.filter { it.status == InboxStatus.READY_TO_REVIEW } }
    val waiting = remember(state.inboxItems) {
        state.inboxItems.filter { it.status == InboxStatus.UNPARSED || it.status == InboxStatus.PARSING }
    }
    val failed = remember(state.inboxItems) { state.inboxItems.filter { it.status == InboxStatus.FAILED } }
    val done = remember(state.inboxItems) {
        state.inboxItems.filter { it.status == InboxStatus.CONFIRMED || it.status == InboxStatus.DISCARDED }.take(20)
    }

    val selectableIds = remember(ready, waiting, failed, done, doneExpanded) {
        buildList {
            addAll(ready)
            addAll(waiting)
            addAll(failed)
            if (doneExpanded) addAll(done)
        }.map { it.id }.toSet()
    }
    val allVisibleSelected = selectableIds.isNotEmpty() && selectableIds.all { it in selectedIds }

    fun toggleSelect(id: Long) {
        selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
    ) {
        // Top bar (normal vs bulk select)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (selectionMode) {
                IconButton(
                    onClick = {
                        selectionMode = false
                        selectedIds = emptySet()
                    },
                    modifier = Modifier.testTag("inbox_select_close_button")
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = "Cancel selection", tint = colors.foreground)
                }
                Text(
                    text = "${selectedIds.size} selected",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.foreground,
                    modifier = Modifier.weight(1f)
                )
                XButton(
                    onClick = {
                        selectedIds = if (allVisibleSelected) emptySet() else selectableIds
                    },
                    variant = XButtonVariant.Outline,
                    size = XButtonSize.Sm,
                    modifier = Modifier.testTag("inbox_select_all_button")
                ) {
                    Text(if (allVisibleSelected) "Deselect all" else "Select all")
                }
            } else {
                IconButton(onClick = onBack, modifier = Modifier.testTag("inbox_back_button")) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = colors.foreground)
                }
                Text(
                    text = "Inbox",
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.foreground,
                    modifier = Modifier.weight(1f)
                )
                if (waiting.isNotEmpty() || failed.isNotEmpty()) {
                    XButton(
                        onClick = onRetryAll,
                        variant = XButtonVariant.Outline,
                        size = XButtonSize.Sm,
                        modifier = Modifier.testTag("inbox_retry_all_button")
                    ) {
                        Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text("Retry all")
                    }
                }
                if (state.inboxItems.isNotEmpty()) {
                    XButton(
                        onClick = {
                            selectionMode = true
                            selectedIds = emptySet()
                        },
                        variant = XButtonVariant.Outline,
                        size = XButtonSize.Sm,
                        modifier = Modifier.testTag("inbox_select_mode_button")
                    ) {
                        Text("Select")
                    }
                }
            }
        }
        XSeparator()

        if (state.inboxItems.isEmpty()) {
            XEmptyState(
                icon = Icons.Outlined.Inbox,
                title = "Inbox is empty",
                description = "Anything you type or speak on Home lands safely here first."
            )
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (ready.isNotEmpty()) {
                    item { SectionLabel("Ready to review (${ready.size})") }
                    items(ready, key = { it.id }) { item ->
                        InboxRow(
                            item = item,
                            selectionMode = selectionMode,
                            selected = item.id in selectedIds,
                            onToggleSelect = { toggleSelect(item.id) },
                            onLongClick = {
                                selectionMode = true
                                selectedIds = selectedIds + item.id
                            },
                            onClick = { onOpenReview(item) },
                            onConfirmQuick = { onConfirmSmsQuick(item) },
                            onResolveP2p = { choice -> onResolveSmsP2p(item, choice) },
                            onLinkUnknownAccount = { unknownAccountSheetItem = item },
                            onEditClick = { onOpenReview(item) },
                            onDelete = { onDeleteItem(item) }
                        )
                    }
                }
                if (waiting.isNotEmpty()) {
                    item { SectionLabel("Waiting (${waiting.size})") }
                    items(waiting, key = { it.id }) { item ->
                        InboxRow(
                            item = item,
                            selectionMode = selectionMode,
                            selected = item.id in selectedIds,
                            onToggleSelect = { toggleSelect(item.id) },
                            onLongClick = {
                                selectionMode = true
                                selectedIds = selectedIds + item.id
                            },
                            onClick = { actionItem = item },
                            onDelete = { onDeleteItem(item) }
                        )
                    }
                }
                if (failed.isNotEmpty()) {
                    item { SectionLabel("Needs attention (${failed.size})") }
                    items(failed, key = { it.id }) { item ->
                        InboxRow(
                            item = item,
                            selectionMode = selectionMode,
                            selected = item.id in selectedIds,
                            onToggleSelect = { toggleSelect(item.id) },
                            onLongClick = {
                                selectionMode = true
                                selectedIds = selectedIds + item.id
                            },
                            onClick = { actionItem = item },
                            onDelete = { onDeleteItem(item) }
                        )
                    }
                }
                if (done.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clickable { doneExpanded = !doneExpanded }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Done (last ${done.size})",
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.mutedForeground
                            )
                            Icon(
                                imageVector = if (doneExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                contentDescription = "Toggle done items",
                                tint = colors.mutedForeground
                            )
                        }
                    }
                    if (doneExpanded) {
                        items(done, key = { it.id }) { item ->
                            InboxRow(
                                item = item,
                                selectionMode = selectionMode,
                                selected = item.id in selectedIds,
                                onToggleSelect = { toggleSelect(item.id) },
                                onLongClick = {
                                    selectionMode = true
                                    selectedIds = selectedIds + item.id
                                },
                                onClick = {
                                    if (item.status == InboxStatus.DISCARDED) actionItem = item
                                },
                                onDelete = { onDeleteItem(item) }
                            )
                        }
                    }
                }
            }

            if (selectionMode) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.background)
                        .navigationBarsPadding()
                ) {
                    XSeparator()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        XButton(
                            onClick = {
                                selectionMode = false
                                selectedIds = emptySet()
                            },
                            variant = XButtonVariant.Outline,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Cancel")
                        }
                        XButton(
                            onClick = { confirmBulkDelete = true },
                            enabled = selectedIds.isNotEmpty(),
                            variant = XButtonVariant.Destructive,
                            modifier = Modifier.weight(1.4f).testTag("inbox_bulk_delete_button")
                        ) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("Delete (${selectedIds.size})")
                        }
                    }
                }
            }
        }
    }

    if (confirmBulkDelete && selectedIds.isNotEmpty()) {
        val count = selectedIds.size
        XDialog(
            title = if (count == 1) "Delete 1 inbox item?" else "Delete $count inbox items?",
            description = "Removes the selected drafts from Inbox. You can tap Undo right after deleting.",
            confirmLabel = "Delete ($count)",
            destructive = true,
            onConfirm = {
                val ids = selectedIds
                confirmBulkDelete = false
                selectionMode = false
                selectedIds = emptySet()
                onDeleteItemsBulk(ids)
            },
            onDismiss = { confirmBulkDelete = false }
        )
    }

    actionItem?.let { item ->
        XSheet(
            onDismiss = { actionItem = null },
            title = "Inbox item",
            subtitle = item.rawText
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                XButton(
                    onClick = {
                        actionItem = null
                        onRetryItem(item.id)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("Retry now")
                }
                XButton(
                    onClick = {
                        actionItem = null
                        onFileManually(item)
                    },
                    variant = XButtonVariant.Outline,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.EditNote, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("File manually")
                }
                XButton(
                    onClick = {
                        actionItem = null
                        onDeleteItem(item)
                    },
                    variant = XButtonVariant.Destructive,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("Delete")
                }
            }
        }
    }

    unknownAccountSheetItem?.let { item ->
        val meta = remember(item.parsedJson) { SmsInboxMetaCodec.extractFromCommandJson(item.parsedJson) }
        val last4 = meta?.accountLast4.orEmpty()
        var sheetTab by remember(item.id) {
            mutableIntStateOf(if (state.activeAccounts.isNotEmpty()) 0 else 1)
        }
        var searchQuery by remember(item.id) { mutableStateOf("") }
        var newName by remember(item.id) { mutableStateOf(meta?.suggestedAccountLabel ?: "Account ••$last4") }
        val isCard = meta?.paymentMode == com.example.data.local.SmsPaymentMode.CARD
        var selectedNewType by remember(item.id) {
            mutableStateOf(
                if (isCard) com.example.data.local.AccountType.CREDIT_CARD
                else com.example.data.local.AccountType.BANK
            )
        }
        val filteredAccounts = remember(state.activeAccounts, searchQuery) {
            val q = searchQuery.trim()
            if (q.isEmpty()) state.activeAccounts
            else state.activeAccounts.filter {
                it.name.contains(q, ignoreCase = true) ||
                    (it.last4?.contains(q, ignoreCase = true) == true) ||
                    it.type.replace("_", " ").contains(q, ignoreCase = true)
            }
        }
        XSheet(
            onDismiss = { unknownAccountSheetItem = null },
            title = if (last4.isNotBlank()) "Unknown account ••$last4" else "Select account for SMS",
            subtitle = "Remembered automatically for all other matching SMS in Inbox & future alerts.",
            scrollable = true
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (state.activeAccounts.isNotEmpty()) {
                    XSegmentedControl(
                        options = listOf("Link existing (${state.activeAccounts.size})", "New account"),
                        selectedIndex = sheetTab,
                        onSelect = { sheetTab = it }
                    )
                }

                if (sheetTab == 0 && state.activeAccounts.isNotEmpty()) {
                    if (state.activeAccounts.size > 4) {
                        XInput(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = "Search accounts…",
                            modifier = Modifier.testTag("unknown_account_search_input")
                        )
                    }
                    if (filteredAccounts.isEmpty()) {
                        Text(
                            text = "No accounts match \"$searchQuery\".",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.mutedForeground
                        )
                    } else {
                        filteredAccounts.forEach { acc ->
                            XButton(
                                onClick = {
                                    unknownAccountSheetItem = null
                                    onLinkUnknownSmsAccount(item, acc.id, null, null, last4)
                                },
                                variant = XButtonVariant.Outline,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                val last4Badge = acc.last4?.let { " · ••$it" }.orEmpty()
                                Text("${acc.name} (${acc.type.replace("_", " ")})$last4Badge")
                            }
                        }
                    }
                    XButton(
                        onClick = { sheetTab = 1 },
                        variant = XButtonVariant.Secondary,
                        modifier = Modifier.fillMaxWidth().testTag("unknown_account_switch_new_button")
                    ) {
                        Text("Create new account instead")
                    }
                } else {
                    XInput(
                        value = newName,
                        onValueChange = { newName = it },
                        label = "Account name",
                        placeholder = if (last4.isNotBlank()) "e.g. HDFC ••$last4" else "e.g. HDFC Bank",
                        modifier = Modifier.testTag("unknown_account_name_input")
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            com.example.data.local.AccountType.BANK to "Bank",
                            com.example.data.local.AccountType.CREDIT_CARD to "Credit Card",
                            com.example.data.local.AccountType.UPI to "UPI"
                        ).forEach { (tKey, tLabel) ->
                            XButton(
                                onClick = { selectedNewType = tKey },
                                variant = if (selectedNewType == tKey) XButtonVariant.Default else XButtonVariant.Outline,
                                size = XButtonSize.Sm,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(tLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    XButton(
                        onClick = {
                            if (newName.isNotBlank()) {
                                unknownAccountSheetItem = null
                                onLinkUnknownSmsAccount(item, null, newName, selectedNewType, last4)
                            }
                        },
                        enabled = newName.isNotBlank(),
                        modifier = Modifier.fillMaxWidth().testTag("unknown_account_create_button")
                    ) {
                        Text("Create, remember & save")
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
        color = XTheme.colors.mutedForeground,
        modifier = Modifier.padding(top = 4.dp)
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun InboxRow(
    item: InboxItemEntity,
    selectionMode: Boolean = false,
    selected: Boolean = false,
    onToggleSelect: () -> Unit = {},
    onLongClick: () -> Unit = {},
    onClick: () -> Unit,
    onConfirmQuick: (() -> Unit)? = null,
    onResolveP2p: ((String) -> Unit)? = null,
    onLinkUnknownAccount: (() -> Unit)? = null,
    onEditClick: (() -> Unit)? = null,
    onDelete: () -> Unit
) {
    val colors = XTheme.colors
    val smsMeta = remember(item.parsedJson, item.smsId, item.confidence) {
        if (item.smsId != null) SmsInboxMetaCodec.extractFromCommandJson(item.parsedJson) else null
    }
    val isSms = item.smsId != null
    val confPct = item.confidence ?: smsMeta?.confidence
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (!selectionMode && value == SwipeToDismissBoxValue.EndToStart) {
                onDelete()
                true
            } else false
        }
    )

    val (badgeText, badgeVariant) = when (item.status) {
        InboxStatus.READY_TO_REVIEW -> "Ready to review" to XBadgeVariant.Success
        InboxStatus.PARSING -> "Understanding…" to XBadgeVariant.Secondary
        InboxStatus.UNPARSED -> when (item.errorCode) {
            ParseErrorCode.OFFLINE -> "Waiting for internet" to XBadgeVariant.Warning
            ParseErrorCode.QUOTA -> "AI limit reached" to XBadgeVariant.Warning
            ParseErrorCode.TIMEOUT -> "Timed out · retrying" to XBadgeVariant.Warning
            else -> "Waiting" to XBadgeVariant.Secondary
        }
        InboxStatus.FAILED -> "Failed · file manually" to XBadgeVariant.Destructive
        InboxStatus.CONFIRMED -> "Confirmed" to XBadgeVariant.Outline
        InboxStatus.DISCARDED -> "Discarded" to XBadgeVariant.Outline
        else -> item.status to XBadgeVariant.Outline
    }

    val cardShape = RoundedCornerShape(if (colors.isGlass) 20.dp else 12.dp)

    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = false,
        enableDismissFromEndToStart = !selectionMode,
        backgroundContent = {
            val swipingToDelete = !selectionMode && (
                dismissState.dismissDirection == SwipeToDismissBoxValue.EndToStart ||
                    dismissState.targetValue == SwipeToDismissBoxValue.EndToStart
                )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(cardShape)
                    .background(if (swipingToDelete) colors.destructiveMuted else Color.Transparent)
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.CenterEnd
            ) {
                if (swipingToDelete) {
                    Icon(
                        Icons.Outlined.DeleteOutline,
                        contentDescription = "Delete",
                        tint = colors.destructive
                    )
                }
            }
        }
    ) {
        XCard(
            onClick = null,
            contentPadding = 14.dp,
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .then(
                    if (selectionMode && selected) {
                        Modifier.border(1.5.dp, colors.primary, cardShape)
                    } else Modifier
                )
                .combinedClickable(
                    onClick = { if (selectionMode) onToggleSelect() else onClick() },
                    onLongClick = onLongClick
                )
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (selectionMode) {
                    XCheckbox(
                        checked = selected,
                        onCheckedChange = { onToggleSelect() },
                        contentDescription = "Select inbox item",
                        modifier = Modifier.testTag("inbox_item_checkbox_${item.id}")
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    if (isSms) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            XBadge(text = "SMS", variant = XBadgeVariant.Secondary)
                            confPct?.let { pct ->
                                XBadge(
                                    text = "$pct%",
                                    variant = if (pct >= 75) XBadgeVariant.Success else XBadgeVariant.Warning
                                )
                            }
                            if (smsMeta?.appliedLearnedRule == true) {
                                XBadge(text = "Learned rule", variant = XBadgeVariant.Success)
                            }
                            smsMeta?.sender?.takeIf { it.isNotBlank() }?.let { sender ->
                                Text(
                                    text = sender,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.mutedForeground,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    Text(
                        text = item.rawText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.foreground,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = DateUtils.formatDateTimeMillis(item.createdAt),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.mutedForeground
                        )
                        XBadge(text = badgeText, variant = badgeVariant)
                    }
                }
            }
            if (!selectionMode && isSms && item.status == InboxStatus.READY_TO_REVIEW && onEditClick != null) {
                if (smsMeta?.isUnknownAccount == true && onLinkUnknownAccount != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "New account detected: ${smsMeta.suggestedAccountLabel ?: "••${smsMeta.accountLast4.orEmpty()}"}",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.warning
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        XButton(
                            onClick = onLinkUnknownAccount,
                            size = XButtonSize.Sm,
                            modifier = Modifier.weight(1f).testTag("inbox_link_account_${item.id}")
                        ) {
                            Text("Link / Add account")
                        }
                        XButton(
                            onClick = onEditClick,
                            variant = XButtonVariant.Outline,
                            size = XButtonSize.Sm,
                            modifier = Modifier.testTag("inbox_sms_edit_${item.id}")
                        ) {
                            Icon(Icons.Outlined.Edit, contentDescription = "Edit", modifier = Modifier.size(15.dp))
                        }
                    }
                } else if (smsMeta?.isP2pCandidate == true && onResolveP2p != null) {
                    val isCredit = smsMeta.direction == com.example.domain.sms.SmsDirection.CREDIT
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = if (isCredit) "Received from person · Income or Ledger?" else "Paid to person · Expense or Ledger?",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.primary
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        XButton(
                            onClick = {
                                onResolveP2p(
                                    if (isCredit) com.example.data.local.MerchantMemoryType.INCOME
                                    else com.example.data.local.MerchantMemoryType.EXPENSE
                                )
                            },
                            size = XButtonSize.Sm,
                            modifier = Modifier.weight(1f).testTag("inbox_p2p_expense_${item.id}")
                        ) {
                            Text(if (isCredit) "Income" else "Expense")
                        }
                        XButton(
                            onClick = {
                                onResolveP2p(
                                    if (isCredit) com.example.data.local.MerchantMemoryType.LEDGER_BORROW
                                    else com.example.data.local.MerchantMemoryType.LEDGER_LEND
                                )
                            },
                            variant = XButtonVariant.Secondary,
                            size = XButtonSize.Sm,
                            modifier = Modifier.weight(1f).testTag("inbox_p2p_ledger_${item.id}")
                        ) {
                            Text(if (isCredit) "Borrow" else "Lend")
                        }
                        XButton(
                            onClick = onEditClick,
                            variant = XButtonVariant.Outline,
                            size = XButtonSize.Sm,
                            modifier = Modifier.testTag("inbox_sms_edit_${item.id}")
                        ) {
                            Icon(Icons.Outlined.Edit, contentDescription = "Edit", modifier = Modifier.size(15.dp))
                        }
                    }
                } else if (onConfirmQuick != null) {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        XButton(
                            onClick = onConfirmQuick,
                            size = XButtonSize.Sm,
                            modifier = Modifier.weight(1f).testTag("inbox_sms_confirm_${item.id}")
                        ) {
                            Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text("Confirm")
                        }
                        XButton(
                            onClick = onEditClick,
                            variant = XButtonVariant.Outline,
                            size = XButtonSize.Sm,
                            modifier = Modifier.weight(1f).testTag("inbox_sms_edit_${item.id}")
                        ) {
                            Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text("Edit")
                        }
                    }
                }
            }
        }
    }
}
