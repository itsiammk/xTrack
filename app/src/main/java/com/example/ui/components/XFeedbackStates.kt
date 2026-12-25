package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.CardGiftcard
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.PeopleOutline
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.ui.theme.XTheme

/**
 * Reusable loading skeleton placeholder for database & screen fetches.
 */
@Composable
fun XLoadingState(
    modifier: Modifier = Modifier,
    message: String = "Loading your data…",
    rows: Int = 3
) {
    val colors = XTheme.colors
    val dimens = XTheme.dimens
    XCard(modifier = modifier.fillMaxWidth(), variant = XCardVariant.Tonal, contentPadding = dimens.cardPadding) {
        Column(verticalArrangement = Arrangement.spacedBy(dimens.itemSpacing)) {
            Text(
                text = message,
                style = MaterialTheme.typography.labelMedium,
                color = colors.mutedForeground
            )
            repeat(rows.coerceIn(1, 6)) { idx ->
                XSkeleton(
                    modifier = Modifier.fillMaxWidth(if (idx == rows - 1) 0.65f else 1f),
                    height = if (idx == 0) 28.dp else 16.dp,
                    radius = 8.dp
                )
            }
        }
    }
}

/**
 * Reusable error/warning feedback card with clear explanation and optional recovery action.
 */
@Composable
fun XErrorState(
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    icon: ImageVector = Icons.Outlined.ErrorOutline,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null
) {
    val colors = XTheme.colors
    val dimens = XTheme.dimens
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(dimens.cardRadius))
            .background(colors.destructiveMuted.copy(alpha = 0.7f))
            .padding(dimens.cardPadding),
        verticalArrangement = Arrangement.spacedBy(dimens.itemSpacing),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(colors.destructive.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.destructive,
                modifier = Modifier.size(dimens.iconLg)
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = colors.foreground,
            textAlign = TextAlign.Center
        )
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = colors.mutedForeground,
            textAlign = TextAlign.Center
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(dimens.tightSpacing))
            XButton(
                onClick = onAction,
                variant = XButtonVariant.Default,
                size = XButtonSize.Sm
            ) {
                Text(actionLabel)
            }
        }
        if (secondaryActionLabel != null && onSecondaryAction != null) {
            XButton(
                onClick = onSecondaryAction,
                variant = XButtonVariant.Text,
                size = XButtonSize.Sm
            ) {
                Text(secondaryActionLabel)
            }
        }
    }
}

/**
 * Standardized feedback state presets covering empty, offline, AI failure, permission, and backup scenarios.
 */
object XStatePresets {
    @Composable
    fun NoTransactions(onAdd: (() -> Unit)? = null, modifier: Modifier = Modifier) = XEmptyState(
        icon = Icons.Outlined.ReceiptLong,
        title = "No transactions yet",
        description = "Type something like \"Spent 250 on petrol\" or tap + to log your first entry.",
        actionLabel = if (onAdd != null) "Add transaction" else null,
        onAction = onAdd,
        modifier = modifier
    )

    @Composable
    fun NoAccounts(onAdd: (() -> Unit)? = null, modifier: Modifier = Modifier) = XEmptyState(
        icon = Icons.Outlined.AccountBalance,
        title = "No accounts added",
        description = "Add your bank, cash, wallet, or credit card to calculate an accurate balance.",
        actionLabel = if (onAdd != null) "Add account" else null,
        onAction = onAdd,
        modifier = modifier
    )

    @Composable
    fun NoPeople(onAdd: (() -> Unit)? = null, modifier: Modifier = Modifier) = XEmptyState(
        icon = Icons.Outlined.PeopleOutline,
        title = "No people yet",
        description = "Track who owes you and whom you owe with calm, clear balances.",
        actionLabel = if (onAdd != null) "Add person" else null,
        onAction = onAdd,
        modifier = modifier
    )

    @Composable
    fun NoRewards(onAdd: (() -> Unit)? = null, modifier: Modifier = Modifier) = XEmptyState(
        icon = Icons.Outlined.CardGiftcard,
        title = "No card rewards yet",
        description = "Add your cards and perks so xTrack reminds you before vouchers expire.",
        actionLabel = if (onAdd != null) "Add card or perk" else null,
        onAction = onAdd,
        modifier = modifier
    )

    @Composable
    fun NoReminders(onAdd: (() -> Unit)? = null, modifier: Modifier = Modifier) = XEmptyState(
        icon = Icons.Outlined.NotificationsNone,
        title = "No reminders scheduled",
        description = "Try \"Kal 10 baje electricity bill\" to get an exact-time alert.",
        actionLabel = if (onAdd != null) "Add reminder" else null,
        onAction = onAdd,
        modifier = modifier
    )

    @Composable
    fun EmptyInbox(modifier: Modifier = Modifier) = XEmptyState(
        icon = Icons.Outlined.Inbox,
        title = "Inbox is clear",
        description = "Anything you type, speak, scan, or capture from alerts lands here safely for review.",
        modifier = modifier
    )

    @Composable
    fun NoSearchResults(onClear: (() -> Unit)? = null, modifier: Modifier = Modifier) = XEmptyState(
        icon = Icons.Outlined.SearchOff,
        title = "No matching results",
        description = "Try a shorter keyword or clear your active filters.",
        actionLabel = if (onClear != null) "Clear filters" else null,
        onAction = onClear,
        modifier = modifier
    )

    @Composable
    fun OfflineMode(onRetry: (() -> Unit)? = null, modifier: Modifier = Modifier) = XEmptyState(
        icon = Icons.Outlined.CloudOff,
        title = "You're offline",
        description = "Local tracking still works. New entries stay safe in Inbox and parse once you reconnect.",
        actionLabel = if (onRetry != null) "Retry now" else null,
        onAction = onRetry,
        modifier = modifier
    )

    @Composable
    fun AiParsingFailure(
        message: String = "Couldn't parse that automatically. You can retry or file it manually.",
        onRetry: (() -> Unit)? = null,
        onManual: (() -> Unit)? = null,
        modifier: Modifier = Modifier
    ) = XErrorState(
        icon = Icons.Outlined.AutoAwesome,
        title = "AI parsing paused",
        description = message,
        actionLabel = if (onRetry != null) "Retry parsing" else null,
        onAction = onRetry,
        secondaryActionLabel = if (onManual != null) "Enter manually" else null,
        onSecondaryAction = onManual,
        modifier = modifier
    )

    @Composable
    fun PermissionDenied(
        permissionName: String,
        description: String,
        onOpenSettings: (() -> Unit)? = null,
        modifier: Modifier = Modifier
    ) = XEmptyState(
        icon = Icons.Outlined.Lock,
        title = "$permissionName permission off",
        description = description,
        actionLabel = if (onOpenSettings != null) "Allow access" else null,
        onAction = onOpenSettings,
        modifier = modifier
    )

    @Composable
    fun BackupFailure(
        message: String = "Backup couldn't finish. Check available storage and try again.",
        onRetry: (() -> Unit)? = null,
        modifier: Modifier = Modifier
    ) = XErrorState(
        icon = Icons.Outlined.Backup,
        title = "Backup failed",
        description = message,
        actionLabel = if (onRetry != null) "Try backup again" else null,
        onAction = onRetry,
        modifier = modifier
    )

    @Composable
    fun DatabaseLoading(modifier: Modifier = Modifier) = XLoadingState(
        message = "Opening your local ledger…",
        rows = 4,
        modifier = modifier
    )
}
