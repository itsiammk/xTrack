package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ai.CommandJsonCodec
import com.example.ai.CommandType
import com.example.data.local.AccountType
import com.example.data.local.InboxItemEntity
import com.example.data.local.InboxStatus
import com.example.data.local.MerchantMemoryType
import com.example.data.local.ParseErrorCode
import com.example.data.local.SmsPaymentMode
import com.example.domain.sms.SmsDirection
import com.example.domain.sms.SmsInboxMeta
import com.example.domain.sms.SmsInboxMetaCodec
import com.example.domain.sms.SmsParseSource
import com.example.domain.util.DateUtils
import com.example.domain.util.MoneyUtils
import com.example.ui.XTrackUiState
import com.example.ui.components.AmountDirection
import com.example.ui.components.AmountDirectionText
import com.example.ui.components.XBadge
import com.example.ui.components.XBadgeVariant
import com.example.ui.components.XButton
import com.example.ui.components.XButtonSize
import com.example.ui.components.XCelebrationSweep
import com.example.ui.components.rememberXHaptics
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
import kotlin.math.abs

private enum class InboxFilter(val label: String) {
    ALL("All"),
    READY("Ready"),
    UNKNOWN_ACCOUNT("Unknown A/c"),
    P2P("P2P"),
    REFUND_TRANSFER("Refund/Transfer"),
    CC_BILL("CC Bill"),
    UNPARSED("Unparsed")
}

private fun isQuickApprovableSms(item: InboxItemEntity, meta: SmsInboxMeta?): Boolean {
    if (item.smsId == null || item.status != InboxStatus.READY_TO_REVIEW) return false
    if (meta == null) return false
    if (meta.isUnknownAccount || meta.isP2pCandidate || meta.isCreditCardBillDue) return false
    return true
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InboxScreen(
    state: XTrackUiState,
    onBack: () -> Unit,
    onOpenReview: (InboxItemEntity) -> Unit,
    onConfirmSmsQuick: (InboxItemEntity) -> Unit = {},
    onBulkApproveSms: (Set<Long>) -> Unit = {},
    onNetRefundSms: (InboxItemEntity, Long) -> Unit = { _, _ -> },
    onResolveSmsP2p: (InboxItemEntity, String) -> Unit = { _, _ -> },
    onLinkUnknownSmsAccount: (InboxItemEntity, Long?, String?, String?, String?) -> Unit = { _, _, _, _, _ -> },
    onRetryItem: (Long) -> Unit,
    onRetryAll: () -> Unit,
    onFileManually: (InboxItemEntity) -> Unit,
    onDeleteItem: (InboxItemEntity) -> Unit,
    onDeleteItemsBulk: (Set<Long>) -> Unit = {}
) {
    val colors = XTheme.colors
    var doneExpanded by rememberSaveable { mutableStateOf(false) }
    var actionItem by remember { mutableStateOf<InboxItemEntity?>(null) }
    var unknownAccountSheetItem by remember { mutableStateOf<InboxItemEntity?>(null) }
    var selectionMode by rememberSaveable { mutableStateOf(false) }
    var selectedIds by rememberSaveable(
        stateSaver = listSaver(
            save = { it.toList() },
            restore = { it.toSet() }
        )
    ) { mutableStateOf(emptySet<Long>()) }
    var confirmBulkDelete by rememberSaveable { mutableStateOf(false) }
    var activeFilterName by rememberSaveable { mutableStateOf(InboxFilter.ALL.name) }
    val activeFilter = InboxFilter.entries.firstOrNull { it.name == activeFilterName } ?: InboxFilter.ALL
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var focusMode by rememberSaveable { mutableStateOf(false) }
    var focusIndex by rememberSaveable { mutableIntStateOf(0) }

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

    val metaById = remember(state.inboxItems) {
        state.inboxItems.associate { item ->
            item.id to if (item.smsId != null) SmsInboxMetaCodec.extractFromCommandJson(item.parsedJson) else null
        }
    }
    val cmdById = remember(state.inboxItems) {
        state.inboxItems.associate { item ->
            item.id to item.parsedJson?.let { CommandJsonCodec.decodeStrict(it)?.firstOrNull() }
        }
    }

    val filteredItems = remember(state.inboxItems, metaById, cmdById, activeFilter, searchQuery) {
        val q = searchQuery.trim().lowercase()
        state.inboxItems.filter { item ->
            val meta = metaById[item.id]
            val cmd = cmdById[item.id]
            val matchesFilter = when (activeFilter) {
                InboxFilter.ALL -> true
                InboxFilter.READY -> item.status == InboxStatus.READY_TO_REVIEW
                InboxFilter.UNKNOWN_ACCOUNT -> item.status == InboxStatus.READY_TO_REVIEW && meta?.isUnknownAccount == true
                InboxFilter.P2P -> item.status == InboxStatus.READY_TO_REVIEW && meta?.isP2pCandidate == true
                InboxFilter.REFUND_TRANSFER -> {
                    item.status == InboxStatus.READY_TO_REVIEW && (
                        meta?.refundOriginalTxId != null ||
                            !meta?.refundHint.isNullOrBlank() ||
                            cmd?.type == CommandType.TRANSFER
                        )
                }
                InboxFilter.CC_BILL -> item.status == InboxStatus.READY_TO_REVIEW && meta?.isCreditCardBillDue == true
                InboxFilter.UNPARSED -> item.status in setOf(
                    InboxStatus.UNPARSED, InboxStatus.PARSING, InboxStatus.FAILED
                )
            }
            if (!matchesFilter) return@filter false
            if (q.isEmpty()) return@filter true
            item.rawText.lowercase().contains(q) ||
                meta?.sender?.lowercase()?.contains(q) == true ||
                meta?.merchantDisplay?.lowercase()?.contains(q) == true ||
                meta?.accountLast4?.contains(q) == true ||
                cmd?.payee?.lowercase()?.contains(q) == true ||
                cmd?.categoryName?.lowercase()?.contains(q) == true
        }
    }

    val ready = remember(filteredItems) { filteredItems.filter { it.status == InboxStatus.READY_TO_REVIEW } }
    val waiting = remember(filteredItems) {
        filteredItems.filter { it.status == InboxStatus.UNPARSED || it.status == InboxStatus.PARSING }
    }
    val failed = remember(filteredItems) { filteredItems.filter { it.status == InboxStatus.FAILED } }
    val done = remember(filteredItems) {
        filteredItems.filter { it.status == InboxStatus.CONFIRMED || it.status == InboxStatus.DISCARDED }.take(20)
    }

    val quickApprovableReadyIds = remember(ready, metaById) {
        ready.filter { isQuickApprovableSms(it, metaById[it.id]) }.map { it.id }.toSet()
    }
    val selectedApprovableIds = remember(selectedIds, quickApprovableReadyIds) {
        selectedIds.intersect(quickApprovableReadyIds)
    }

    // Group unknown-account ready SMS drafts so users can link once and resolve the batch.
    val topUnknownBatch = remember(state.inboxItems, metaById) {
        val grouped = state.inboxItems
            .filter { it.status == InboxStatus.READY_TO_REVIEW && metaById[it.id]?.isUnknownAccount == true }
            .groupBy { item ->
                val m = metaById[item.id]
                val l4 = m?.accountLast4.orEmpty().trim()
                if (l4.isNotBlank()) "last4:$l4" else "sig:${m?.bodySignature ?: item.id}"
            }
        grouped.values.maxByOrNull { it.size }?.takeIf { it.size >= 2 }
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

    Column(modifier = Modifier.fillMaxSize()) {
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
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                XCelebrationSweep(
                    title = "Inbox zero",
                    subtitle = "Everything reviewed",
                    triggerKey = "inbox_zero"
                )
                XEmptyState(
                    icon = Icons.Outlined.Inbox,
                    title = "All caught up",
                    description = "Anything you type, speak, or capture from bank SMS lands safely here first."
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (state.inboxSummary.totalActionableCount > 0) {
                    item(key = "inbox_authoritative_summary") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.secondary.copy(alpha = 0.6f))
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                .testTag("inbox_summary_strip"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (state.inboxSummary.failedCount > 0) {
                                    Icons.Outlined.WarningAmber
                                } else {
                                    Icons.Outlined.Inbox
                                },
                                contentDescription = null,
                                tint = if (state.inboxSummary.failedCount > 0) colors.warning else colors.info,
                                modifier = Modifier.size(18.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = state.inboxSummary.summaryHeadline,
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = colors.foreground
                                )
                                if (state.inboxSummary.summaryDetail.isNotBlank()) {
                                    Text(
                                        text = state.inboxSummary.summaryDetail,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.mutedForeground
                                    )
                                }
                            }
                            XBadge(
                                text = "${state.inboxSummary.totalActionableCount}",
                                variant = if (state.inboxSummary.readyToReviewCount > 0) XBadgeVariant.Info else XBadgeVariant.Secondary
                            )
                        }
                    }
                }
                if (state.inboxItems.size > 4) {
                    item(key = "inbox_search") {
                        XInput(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = "Search sender, payee, amount, or ••last4…",
                            modifier = Modifier.testTag("inbox_search_input")
                        )
                    }
                }

                item(key = "inbox_filters") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            InboxFilter.entries.forEach { filter ->
                                FilterChip(
                                    selected = activeFilter == filter,
                                    onClick = { activeFilterName = filter.name },
                                    label = { Text(filter.label, maxLines = 1) },
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("inbox_filter_${filter.name.lowercase()}")
                                )
                            }
                        }
                        if (!selectionMode && ready.isNotEmpty()) {
                            XSegmentedControl(
                                options = listOf("List view", "Focus queue (${ready.size})"),
                                selectedIndex = if (focusMode) 1 else 0,
                                onSelect = { idx ->
                                    focusMode = idx == 1
                                    focusIndex = 0
                                },
                                modifier = Modifier.testTag("inbox_mode_toggle")
                            )
                        }
                    }
                }

                if (!selectionMode && topUnknownBatch != null) {
                    val sample = topUnknownBatch.first()
                    val sampleMeta = metaById[sample.id]
                    val label = sampleMeta?.accountLast4?.takeIf { it.isNotBlank() }?.let { "••$it" }
                        ?: sampleMeta?.sender?.takeIf { it.isNotBlank() }
                        ?: "same sender"
                    item(key = "unknown_account_batch_banner") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.warning.copy(alpha = 0.1f))
                                .border(1.dp, colors.warning.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AccountBalance,
                                contentDescription = null,
                                tint = colors.warning,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "${topUnknownBatch.size} drafts from $label — link once to update all",
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = colors.foreground,
                                modifier = Modifier.weight(1f)
                            )
                            XButton(
                                onClick = { unknownAccountSheetItem = sample },
                                size = XButtonSize.Sm,
                                modifier = Modifier.testTag("inbox_batch_link_account_button")
                            ) {
                                Text("Link")
                            }
                        }
                    }
                }

                if (focusMode && !selectionMode && ready.isNotEmpty()) {
                    val safeIdx = focusIndex.coerceIn(0, ready.lastIndex)
                    val focusedItem = ready[safeIdx]
                    val focusedMeta = metaById[focusedItem.id]
                    val canQuickApprove = isQuickApprovableSms(focusedItem, focusedMeta)
                    item(key = "focus_header") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            SectionLabel("Focus · ${safeIdx + 1} of ${ready.size} ready")
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                IconButton(
                                    onClick = { if (safeIdx > 0) focusIndex = safeIdx - 1 },
                                    enabled = safeIdx > 0,
                                    modifier = Modifier.size(48.dp).testTag("inbox_focus_prev")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                                        contentDescription = "Previous item",
                                        tint = if (safeIdx > 0) colors.foreground else colors.mutedForeground.copy(alpha = 0.4f)
                                    )
                                }
                                IconButton(
                                    onClick = { if (safeIdx < ready.lastIndex) focusIndex = safeIdx + 1 },
                                    enabled = safeIdx < ready.lastIndex,
                                    modifier = Modifier.size(48.dp).testTag("inbox_focus_next")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                                        contentDescription = "Next item",
                                        tint = if (safeIdx < ready.lastIndex) colors.foreground else colors.mutedForeground.copy(alpha = 0.4f)
                                    )
                                }
                            }
                        }
                    }
                    item(key = "focus_card_${focusedItem.id}") {
                        InboxRow(
                            item = focusedItem,
                            smsMeta = focusedMeta,
                            parsedCommand = cmdById[focusedItem.id],
                            selectionMode = false,
                            selected = false,
                            onClick = { onOpenReview(focusedItem) },
                            onConfirmQuick = { onConfirmSmsQuick(focusedItem) },
                            onNetRefund = { origTxId -> onNetRefundSms(focusedItem, origTxId) },
                            onResolveP2p = { choice -> onResolveSmsP2p(focusedItem, choice) },
                            onLinkUnknownAccount = { unknownAccountSheetItem = focusedItem },
                            onEditClick = { onOpenReview(focusedItem) },
                            onDelete = { onDeleteItem(focusedItem) }
                        )
                    }
                    item(key = "focus_actions") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            XButton(
                                onClick = {
                                    if (canQuickApprove) onConfirmSmsQuick(focusedItem)
                                    else onOpenReview(focusedItem)
                                },
                                modifier = Modifier.weight(1.3f).testTag("inbox_focus_primary_button")
                            ) {
                                Icon(
                                    imageVector = if (canQuickApprove) Icons.Outlined.Check else Icons.Outlined.Edit,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(if (canQuickApprove) "Approve & next" else "Review & save")
                            }
                            if (ready.size > 1) {
                                XButton(
                                    onClick = { focusIndex = (safeIdx + 1) % ready.size },
                                    variant = XButtonVariant.Outline,
                                    modifier = Modifier.weight(0.9f).testTag("inbox_focus_skip_button")
                                ) {
                                    Icon(Icons.Outlined.SkipNext, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Text("Skip")
                                }
                            }
                            XButton(
                                onClick = { onDeleteItem(focusedItem) },
                                variant = XButtonVariant.Destructive,
                                modifier = Modifier.testTag("inbox_focus_delete_button")
                            ) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete item", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                } else {
                    if (ready.isNotEmpty()) {
                        item(key = "header_ready") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                SectionLabel("Ready to review (${ready.size})")
                                if (!selectionMode && quickApprovableReadyIds.isNotEmpty()) {
                                    XButton(
                                        onClick = { onBulkApproveSms(quickApprovableReadyIds) },
                                        variant = XButtonVariant.Outline,
                                        size = XButtonSize.Sm,
                                        modifier = Modifier.testTag("inbox_approve_ready_button")
                                    ) {
                                        Icon(Icons.Outlined.DoneAll, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Text("Approve Ready (${quickApprovableReadyIds.size})")
                                    }
                                }
                            }
                        }
                        items(ready, key = { it.id }) { item ->
                            InboxRow(
                                modifier = Modifier.animateItem(),
                                item = item,
                                smsMeta = metaById[item.id],
                                parsedCommand = cmdById[item.id],
                                selectionMode = selectionMode,
                                selected = item.id in selectedIds,
                                onToggleSelect = { toggleSelect(item.id) },
                                onLongClick = {
                                    selectionMode = true
                                    selectedIds = selectedIds + item.id
                                },
                                onClick = { onOpenReview(item) },
                                onConfirmQuick = { onConfirmSmsQuick(item) },
                                onNetRefund = { origTxId -> onNetRefundSms(item, origTxId) },
                                onResolveP2p = { choice -> onResolveSmsP2p(item, choice) },
                                onLinkUnknownAccount = { unknownAccountSheetItem = item },
                                onEditClick = { onOpenReview(item) },
                                onDelete = { onDeleteItem(item) }
                            )
                        }
                    }
                    if (waiting.isNotEmpty()) {
                        item(key = "header_waiting") { SectionLabel("Waiting (${waiting.size})") }
                        items(waiting, key = { it.id }) { item ->
                            InboxRow(
                                modifier = Modifier.animateItem(),
                                item = item,
                                smsMeta = metaById[item.id],
                                parsedCommand = cmdById[item.id],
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
                        item(key = "header_failed") { SectionLabel("Needs attention (${failed.size})") }
                        items(failed, key = { it.id }) { item ->
                            InboxRow(
                                modifier = Modifier.animateItem(),
                                item = item,
                                smsMeta = metaById[item.id],
                                parsedCommand = cmdById[item.id],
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
                        item(key = "header_done") {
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
                                    modifier = Modifier.animateItem(),
                                    item = item,
                                    smsMeta = metaById[item.id],
                                    parsedCommand = cmdById[item.id],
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
                if (filteredItems.isEmpty()) {
                    item(key = "inbox_filter_empty") {
                        XEmptyState(
                            icon = Icons.Outlined.Inbox,
                            title = "No matching items",
                            description = "Try clearing your search or switching the filter chip."
                        )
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
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (selectedApprovableIds.isNotEmpty()) {
                            XButton(
                                onClick = {
                                    val ids = selectedApprovableIds
                                    selectionMode = false
                                    selectedIds = emptySet()
                                    onBulkApproveSms(ids)
                                },
                                modifier = Modifier.weight(1.2f).testTag("inbox_bulk_approve_button")
                            ) {
                                Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text("Approve (${selectedApprovableIds.size})")
                            }
                        } else {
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
                        }
                        XButton(
                            onClick = { confirmBulkDelete = true },
                            enabled = selectedIds.isNotEmpty(),
                            variant = XButtonVariant.Destructive,
                            modifier = Modifier.weight(1.2f).testTag("inbox_bulk_delete_button")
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
            subtitle = item.rawText,
            scrollable = true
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
        var sheetTab by rememberSaveable(item.id) {
            mutableIntStateOf(if (state.activeAccounts.isNotEmpty()) 0 else 1)
        }
        var searchQuery by rememberSaveable(item.id) { mutableStateOf("") }
        var newName by rememberSaveable(item.id) { mutableStateOf(meta?.suggestedAccountLabel ?: "Account ••$last4") }
        val isCard = meta?.paymentMode == SmsPaymentMode.CARD
        var selectedNewType by rememberSaveable(item.id) {
            mutableStateOf(
                if (isCard) AccountType.CREDIT_CARD
                else AccountType.BANK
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
            subtitle = "Remembered for this sender/last4 and matching message bodies in Inbox & future alerts.",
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
                            AccountType.BANK to "Bank",
                            AccountType.CREDIT_CARD to "Credit Card",
                            AccountType.UPI to "UPI"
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
    smsMeta: SmsInboxMeta?,
    parsedCommand: com.example.ai.ProposedCommand?,
    selectionMode: Boolean = false,
    selected: Boolean = false,
    onToggleSelect: () -> Unit = {},
    onLongClick: () -> Unit = {},
    onClick: () -> Unit,
    onConfirmQuick: (() -> Unit)? = null,
    onNetRefund: ((Long) -> Unit)? = null,
    onResolveP2p: ((String) -> Unit)? = null,
    onLinkUnknownAccount: (() -> Unit)? = null,
    onEditClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    onDelete: () -> Unit
) {
    val colors = XTheme.colors
    val xHaptics = rememberXHaptics()
    val isSms = item.smsId != null
    val confPct = item.confidence ?: smsMeta?.confidence
    val canSwipeApprove = !selectionMode && onConfirmQuick != null && isQuickApprovableSms(item, smsMeta)
    var showRawSms by remember(item.id) { mutableStateOf(false) }

    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            when {
                !selectionMode && value == SwipeToDismissBoxValue.EndToStart -> {
                    xHaptics.destructive()
                    onDelete()
                    true
                }
                canSwipeApprove && value == SwipeToDismissBoxValue.StartToEnd -> {
                    xHaptics.confirm()
                    onConfirmQuick?.invoke()
                    true
                }
                else -> false
            }
        }
    )
    val crossedThreshold = dismissState.targetValue != SwipeToDismissBoxValue.Settled
    LaunchedEffect(crossedThreshold) {
        if (crossedThreshold) xHaptics.tick()
    }
    val swipeIconScale by animateFloatAsState(
        targetValue = if (crossedThreshold) 1.22f else 0.88f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 460f),
        label = "inbox_swipe_icon_scale"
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
        enableDismissFromStartToEnd = canSwipeApprove,
        enableDismissFromEndToStart = !selectionMode,
        modifier = modifier,
        backgroundContent = {
            val swipingToDelete = !selectionMode && (
                dismissState.dismissDirection == SwipeToDismissBoxValue.EndToStart ||
                    dismissState.targetValue == SwipeToDismissBoxValue.EndToStart
                )
            val swipingToApprove = canSwipeApprove && (
                dismissState.dismissDirection == SwipeToDismissBoxValue.StartToEnd ||
                    dismissState.targetValue == SwipeToDismissBoxValue.StartToEnd
                )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(cardShape)
                    .background(
                        when {
                            swipingToDelete -> colors.destructiveMuted
                            swipingToApprove -> colors.success.copy(alpha = 0.16f)
                            else -> Color.Transparent
                        }
                    )
                    .padding(horizontal = 20.dp),
                contentAlignment = if (swipingToApprove) Alignment.CenterStart else Alignment.CenterEnd
            ) {
                when {
                    swipingToApprove -> Icon(
                        Icons.Outlined.Check,
                        contentDescription = "Approve",
                        tint = colors.success,
                        modifier = Modifier.graphicsLayer {
                            scaleX = swipeIconScale
                            scaleY = swipeIconScale
                        }
                    )
                    swipingToDelete -> Icon(
                        Icons.Outlined.DeleteOutline,
                        contentDescription = "Delete",
                        tint = colors.destructive,
                        modifier = Modifier.graphicsLayer {
                            scaleX = swipeIconScale
                            scaleY = swipeIconScale
                        }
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
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val srcLabel = when (smsMeta?.parseSource) {
                                SmsParseSource.GEMINI -> "GEMINI"
                                SmsParseSource.RULE -> "RULE"
                                SmsParseSource.NOTIFICATION -> "NOTIF"
                                else -> "REGEX"
                            }
                            XBadge(text = srcLabel, variant = XBadgeVariant.Secondary)
                            confPct?.let { pct ->
                                XBadge(
                                    text = "$pct%",
                                    variant = if (pct >= 75) XBadgeVariant.Success else XBadgeVariant.Warning
                                )
                            }
                            if (smsMeta?.appliedLearnedRule == true) {
                                XBadge(text = "Learned", variant = XBadgeVariant.Success)
                            }
                            if (smsMeta?.simSlot != null && smsMeta.simSlot >= 0) {
                                XBadge(text = "SIM ${smsMeta.simSlot + 1}", variant = XBadgeVariant.Outline)
                            }
                            if (smsMeta?.isCreditCardBillDue == true) {
                                XBadge(text = "CC Bill", variant = XBadgeVariant.Warning)
                            }
                            if (smsMeta?.refundOriginalTxId != null) {
                                XBadge(text = "Refund match", variant = XBadgeVariant.Success)
                            }
                            smsMeta?.sender?.takeIf { it.isNotBlank() }?.let { sender ->
                                Text(
                                    text = sender,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.mutedForeground,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    if (isSms && parsedCommand != null && parsedCommand.type != CommandType.UNKNOWN) {
                        val isIncome = parsedCommand.type == CommandType.INCOME ||
                            smsMeta?.direction == SmsDirection.CREDIT
                        val amount = parsedCommand.amountPaise ?: smsMeta?.ccDueAmountPaise
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = parsedCommand.payee
                                    ?: parsedCommand.title
                                    ?: parsedCommand.personName
                                    ?: smsMeta?.merchantDisplay
                                    ?: parsedCommand.note
                                    ?: parsedCommand.type.replace("_", " "),
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.foreground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            )
                            if (amount != null && amount > 0L) {
                                if (parsedCommand.type == CommandType.TRANSFER) {
                                    Text(
                                        text = MoneyUtils.formatInr(amount),
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = colors.foreground
                                    )
                                } else {
                                    AmountDirectionText(
                                        amountPaise = amount,
                                        direction = if (isIncome) AmountDirection.RECEIVED else AmountDirection.SPENT,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        iconSize = 14.dp,
                                        showZeroNeutral = false
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val accLabel = parsedCommand.accountName
                                ?: smsMeta?.accountLast4?.takeIf { it.isNotBlank() }?.let { "••$it" }
                            if (!accLabel.isNullOrBlank()) {
                                XBadge(
                                    text = accLabel,
                                    variant = if (smsMeta?.isUnknownAccount == true) XBadgeVariant.Warning else XBadgeVariant.Outline
                                )
                            }
                            parsedCommand.categoryName?.takeIf { it.isNotBlank() }?.let { cat ->
                                XBadge(text = cat, variant = XBadgeVariant.Outline)
                            }
                            val dueDay = smsMeta?.ccDueEpochDay
                            if (smsMeta?.isCreditCardBillDue == true && dueDay != null) {
                                XBadge(text = "Due ${DateUtils.formatShortDate(dueDay)}", variant = XBadgeVariant.Warning)
                            }
                        }
                        val balDiff = smsMeta?.balanceReconcileDiffPaise
                        val anomaly = smsMeta?.anomalyAlert
                        if ((balDiff != null && balDiff != 0L) || !anomaly.isNullOrBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.WarningAmber,
                                    contentDescription = null,
                                    tint = colors.warning,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = buildString {
                                        if (balDiff != null && balDiff != 0L) {
                                            append("Bal diff ${MoneyUtils.formatInr(abs(balDiff))}")
                                        }
                                        if (!anomaly.isNullOrBlank()) {
                                            if (isNotEmpty()) append(" · ")
                                            append(anomaly)
                                        }
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.warning,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (showRawSms) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = item.rawText,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.mutedForeground
                            )
                        }
                        Row(
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .clickable { showRawSms = !showRawSms },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = if (showRawSms) "Hide raw SMS" else "Show raw SMS",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.mutedForeground
                            )
                            Icon(
                                imageVector = if (showRawSms) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                contentDescription = null,
                                tint = colors.mutedForeground,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    } else {
                        Text(
                            text = item.rawText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.foreground,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(Modifier.height(6.dp))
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
                val origTxId = smsMeta?.refundOriginalTxId
                if (origTxId != null && onNetRefund != null) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        XButton(
                            onClick = { onNetRefund(origTxId) },
                            size = XButtonSize.Sm,
                            modifier = Modifier.weight(1f).testTag("inbox_net_refund_${item.id}")
                        ) {
                            Text("Net off refund")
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
                } else if (smsMeta?.isUnknownAccount == true && onLinkUnknownAccount != null) {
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
                    val isCredit = smsMeta.direction == SmsDirection.CREDIT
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
                                    if (isCredit) MerchantMemoryType.INCOME
                                    else MerchantMemoryType.EXPENSE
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
                                    if (isCredit) MerchantMemoryType.LEDGER_BORROW
                                    else MerchantMemoryType.LEDGER_LEND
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
