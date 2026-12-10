package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.DeleteOutline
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
import androidx.compose.runtime.getValue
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
import com.example.domain.util.DateUtils
import com.example.ui.XTrackUiState
import com.example.ui.components.XBadge
import com.example.ui.components.XBadgeVariant
import com.example.ui.components.XButton
import com.example.ui.components.XButtonSize
import com.example.ui.components.XButtonVariant
import com.example.ui.components.XCard
import com.example.ui.components.XEmptyState
import com.example.ui.components.XSeparator
import com.example.ui.components.XSheet
import com.example.ui.theme.XTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InboxScreen(
    state: XTrackUiState,
    onBack: () -> Unit,
    onOpenReview: (InboxItemEntity) -> Unit,
    onRetryItem: (Long) -> Unit,
    onRetryAll: () -> Unit,
    onFileManually: (InboxItemEntity) -> Unit,
    onDeleteItem: (InboxItemEntity) -> Unit
) {
    BackHandler(onBack = onBack)

    val colors = XTheme.colors
    var doneExpanded by remember { mutableStateOf(false) }
    var actionItem by remember { mutableStateOf<InboxItemEntity?>(null) }

    val ready = remember(state.inboxItems) { state.inboxItems.filter { it.status == InboxStatus.READY_TO_REVIEW } }
    val waiting = remember(state.inboxItems) {
        state.inboxItems.filter { it.status == InboxStatus.UNPARSED || it.status == InboxStatus.PARSING }
    }
    val failed = remember(state.inboxItems) { state.inboxItems.filter { it.status == InboxStatus.FAILED } }
    val done = remember(state.inboxItems) {
        state.inboxItems.filter { it.status == InboxStatus.CONFIRMED || it.status == InboxStatus.DISCARDED }.take(20)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
    ) {
        // Minimal top app bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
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
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (ready.isNotEmpty()) {
                    item { SectionLabel("Ready to review (${ready.size})") }
                    items(ready, key = { it.id }) { item ->
                        InboxRow(
                            item = item,
                            onClick = { onOpenReview(item) },
                            onDelete = { onDeleteItem(item) }
                        )
                    }
                }
                if (waiting.isNotEmpty()) {
                    item { SectionLabel("Waiting (${waiting.size})") }
                    items(waiting, key = { it.id }) { item ->
                        InboxRow(
                            item = item,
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
                                onClick = {
                                    if (item.status == InboxStatus.DISCARDED) actionItem = item
                                },
                                onDelete = { onDeleteItem(item) }
                            )
                        }
                    }
                }
            }
        }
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InboxRow(
    item: InboxItemEntity,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = XTheme.colors
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart) {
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

    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = false,
        backgroundContent = {
            val swipingToDelete = dismissState.dismissDirection == SwipeToDismissBoxValue.EndToStart ||
                dismissState.targetValue == SwipeToDismissBoxValue.EndToStart
            val shape = RoundedCornerShape(if (colors.isGlass) 16.dp else 12.dp)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(shape)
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
        XCard(onClick = onClick, contentPadding = 14.dp) {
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
}
