package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.prefs.AiModelTier
import com.example.data.prefs.AppTimeZoneMode
import com.example.data.prefs.LockTimeout
import com.example.domain.util.DateUtils
import com.example.rewards.authenticateToExportCodes
import com.example.ui.XTrackUiState
import com.example.ui.components.XBadge
import com.example.ui.components.XBadgeVariant
import com.example.ui.components.XButton
import com.example.ui.components.XButtonSize
import com.example.ui.components.XButtonVariant
import com.example.ui.components.XCard
import com.example.ui.components.XChip
import com.example.ui.components.XSegmentedControl
import com.example.ui.components.XSeparator
import com.example.ui.components.XSwitch
import com.example.ui.theme.AppColorTheme
import com.example.ui.theme.AppFont
import com.example.ui.theme.AppFontSize
import com.example.ui.theme.ColorThemeMode
import com.example.ui.theme.TabularNumberStyle
import com.example.ui.theme.ThemeMode
import com.example.ui.theme.XTheme
import com.example.ui.theme.fontFamilyFor

@Composable
internal fun CollapsibleSettingsSection(
    icon: ImageVector,
    title: String,
    summary: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    testTag: String,
    badge: Pair<String, XBadgeVariant>? = null,
    contentPadding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = XTheme.colors
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        label = "settings_chevron"
    )

    val dimens = XTheme.dimens
    XCard(
        contentPadding = 0.dp,
        modifier = Modifier.testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = (56f * dimens.scale).coerceAtLeast(48f).dp)
                .clickable(onClick = onToggle)
                .padding(horizontal = dimens.cardPaddingLg, vertical = (13f * dimens.scale).dp)
                .testTag("${testTag}_header"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(dimens.cardPadding)
        ) {
            Box(
                modifier = Modifier
                    .size(dimens.headerLogoSize)
                    .clip(RoundedCornerShape(dimens.chipRadius))
                    .background(if (expanded) colors.primary.copy(alpha = 0.14f) else colors.muted),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (expanded) colors.primary else colors.foreground,
                    modifier = Modifier.size(dimens.iconMd)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.foreground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!expanded && summary.isNotBlank()) {
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.mutedForeground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (badge != null && !expanded) {
                XBadge(text = badge.first, variant = badge.second)
            }
            Icon(
                imageVector = Icons.Outlined.ExpandMore,
                contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                tint = colors.mutedForeground,
                modifier = Modifier
                    .size(20.dp)
                    .rotate(chevronRotation)
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                XSeparator()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(contentPadding),
                    content = content
                )
            }
        }
    }
}

@Composable
internal fun SettingsLinkRow(title: String, trailing: String, onClick: () -> Unit) {
    val colors = XTheme.colors
    val dimens = XTheme.dimens
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = dimens.sheetHorizontalPad, vertical = dimens.cardPaddingLg),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(title, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = colors.foreground)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy((6f * dimens.scale).dp)) {
            Text(trailing, style = MaterialTheme.typography.bodySmall, color = colors.mutedForeground)
            Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = colors.mutedForeground, modifier = Modifier.size(dimens.iconMd))
        }
    }
}

@Composable
internal fun SettingsAppearanceContent(
    state: XTrackUiState,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetAppColorTheme: (AppColorTheme) -> Unit = {},
    onSetColorThemeMode: (ColorThemeMode) -> Unit = {},
    onSetAppFont: (AppFont) -> Unit,
    onSetAppFontSize: (AppFontSize) -> Unit = {}
) {
    val colors = XTheme.colors
    val dimens = XTheme.dimens
    val systemDark = isSystemInDarkTheme()
    val swatchPreviewDark = when (state.prefs.colorThemeMode) {
        ColorThemeMode.LIGHT -> false
        ColorThemeMode.DARK -> true
        ColorThemeMode.SYSTEM -> systemDark
    }

    Text(
        text = state.prefs.themeMode.subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = colors.mutedForeground
    )
    Spacer(Modifier.height(dimens.sectionSpacing))
    XSegmentedControl(
        options = ThemeMode.entries.map { it.label },
        selectedIndex = state.prefs.themeMode.ordinal,
        onSelect = { idx ->
            onSetAppColorTheme(AppColorTheme.DEFAULT)
            onSetThemeMode(ThemeMode.entries[idx])
        },
        scrollable = ThemeMode.entries.size > 5,
        modifier = Modifier.fillMaxWidth().testTag("settings_theme_selector")
    )

    Spacer(Modifier.height(dimens.cardPaddingLg))
    XSeparator()
    Spacer(Modifier.height(dimens.cardPadding))
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = "Color themes",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = colors.foreground
        )
        Text(
            text = if (state.prefs.appColorTheme == AppColorTheme.DEFAULT) {
                "Using ${state.prefs.themeMode.label}"
            } else {
                "${state.prefs.appColorTheme.displayName} · ${state.prefs.colorThemeMode.label}"
            },
            style = MaterialTheme.typography.bodySmall,
            color = colors.mutedForeground
        )
    }
    Spacer(Modifier.height(dimens.sectionSpacing))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(dimens.itemSpacing)
    ) {
        AppColorTheme.entries.forEach { colorTheme ->
            val selected = state.prefs.appColorTheme == colorTheme
            val (dotBg, dotPrimary, dotAccent) = if (colorTheme == AppColorTheme.DEFAULT) {
                Triple(colors.background, colors.primary, colors.accent)
            } else {
                colorTheme.swatchDots(swatchPreviewDark)
            }
            val swatchShape = RoundedCornerShape(dimens.cardRadius)
            Column(
                modifier = Modifier
                    .defaultMinSize(minWidth = (92f * dimens.scale * dimens.widthFactor).dp, minHeight = 48.dp)
                    .clip(swatchShape)
                    .background(
                        if (selected) colors.primary.copy(alpha = 0.14f)
                        else colors.secondary.copy(alpha = 0.55f)
                    )
                    .border(
                        width = if (selected) 1.5.dp else 1.dp,
                        color = if (selected) colors.primary else colors.border,
                        shape = swatchShape
                    )
                    .clickable { onSetAppColorTheme(colorTheme) }
                    .padding(horizontal = dimens.sectionSpacing, vertical = dimens.sectionSpacing)
                    .testTag("settings_color_theme_${colorTheme.idPrefix}"),
                verticalArrangement = Arrangement.spacedBy((6f * dimens.scale).dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(dimens.tightSpacing)) {
                        listOf(dotBg, dotPrimary, dotAccent).forEach { dotColor ->
                            Box(
                                modifier = Modifier
                                    .size((12f * dimens.scale).dp)
                                    .clip(CircleShape)
                                    .background(dotColor)
                                    .border(0.75.dp, colors.border, CircleShape)
                            )
                        }
                    }
                    if (selected) {
                        Icon(
                            imageVector = Icons.Outlined.Check,
                            contentDescription = "Selected ${colorTheme.displayName}",
                            tint = colors.primary,
                            modifier = Modifier.size(dimens.iconSm)
                        )
                    }
                }
                Text(
                    text = colorTheme.displayName,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                    ),
                    color = colors.foreground,
                    maxLines = 1
                )
            }
        }
    }
    Spacer(Modifier.height(dimens.sectionSpacing))
    XSegmentedControl(
        options = ColorThemeMode.entries.map { it.label },
        selectedIndex = state.prefs.colorThemeMode.ordinal,
        onSelect = { onSetColorThemeMode(ColorThemeMode.entries[it]) },
        modifier = Modifier.fillMaxWidth().testTag("settings_color_theme_mode_selector")
    )

    Spacer(Modifier.height(dimens.cardPaddingLg))
    XSeparator()
    Spacer(Modifier.height(dimens.cardPadding))
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = "Font size",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = colors.foreground
        )
        Text(
            text = "${state.prefs.appFontSize.label} · ${state.prefs.appFontSize.subtitle}",
            style = MaterialTheme.typography.bodySmall,
            color = colors.mutedForeground
        )
    }
    Spacer(Modifier.height(dimens.sectionSpacing))
    XSegmentedControl(
        options = AppFontSize.entries.map { it.label },
        selectedIndex = state.prefs.appFontSize.ordinal,
        onSelect = { onSetAppFontSize(AppFontSize.entries[it]) },
        modifier = Modifier.fillMaxWidth().testTag("settings_font_size_selector")
    )

    Spacer(Modifier.height(dimens.cardPaddingLg))
    XSeparator()
    Spacer(Modifier.height(dimens.cardPadding))
    Text(
        text = "Font style",
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        color = colors.foreground
    )
    Spacer(Modifier.height((2f * dimens.scale).dp))
    Text(
        text = "Active: ${state.prefs.appFont.label} · ${state.prefs.appFont.subtitle}",
        style = MaterialTheme.typography.bodySmall,
        color = colors.mutedForeground
    )
    Spacer(Modifier.height(dimens.sectionSpacing))
    val previewShape = RoundedCornerShape(dimens.cardRadius)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(previewShape)
            .background(colors.card)
            .border(1.dp, colors.border, previewShape)
            .padding(horizontal = dimens.cardPadding, vertical = dimens.sectionSpacing)
            .testTag("settings_appearance_preview"),
        verticalArrangement = Arrangement.spacedBy(dimens.tightSpacing)
    ) {
        Text(
            text = "Preview",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
            color = colors.mutedForeground
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(dimens.tightSpacing)
        ) {
            Icon(
                imageVector = Icons.Outlined.ArrowUpward,
                contentDescription = "Sample expense",
                tint = colors.destructive,
                modifier = Modifier.size(dimens.iconSm)
            )
            Text(
                text = "₹1,250 · Sample expense",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold).merge(TabularNumberStyle),
                color = colors.foreground
            )
        }
        Text(
            text = "Groceries · UPI",
            style = MaterialTheme.typography.bodySmall,
            color = colors.mutedForeground
        )
    }
    Spacer(Modifier.height(dimens.sectionSpacing))
    val fontRowShape = RoundedCornerShape(dimens.chipRadius)
    Column(verticalArrangement = Arrangement.spacedBy(dimens.itemSpacing)) {
        AppFont.entries.forEach { fontOption ->
            val selected = state.prefs.appFont == fontOption
            val previewFamily = remember(fontOption) { fontFamilyFor(fontOption) }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(fontRowShape)
                    .background(
                        if (selected) colors.primary.copy(alpha = 0.14f)
                        else colors.secondary.copy(alpha = 0.55f)
                    )
                    .border(
                        width = 1.dp,
                        color = if (selected) colors.primary else colors.border,
                        shape = fontRowShape
                    )
                    .clickable { onSetAppFont(fontOption) }
                    .padding(horizontal = dimens.cardPadding, vertical = dimens.sectionSpacing)
                    .testTag("settings_font_${fontOption.name.lowercase()}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = fontOption.label,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontFamily = previewFamily,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                    ),
                    color = colors.foreground,
                    modifier = Modifier.weight(1f)
                )
                if (selected) {
                    Icon(
                        imageVector = Icons.Outlined.Check,
                        contentDescription = "Selected",
                        tint = colors.primary,
                        modifier = Modifier.size(dimens.iconMd)
                    )
                }
            }
        }
    }
}

@Composable
internal fun SettingsSecurityContent(
    state: XTrackUiState,
    permStatus: AppPermissionStatus,
    missingRuntime: Array<String>,
    askedNotifOnce: Boolean,
    askedMicOnce: Boolean,
    context: Context,
    onSetAppLockEnabled: (Boolean) -> Unit,
    onSetLockTimeout: (LockTimeout) -> Unit,
    onRequestMultiPerms: (Array<String>) -> Unit,
    onRequestNotifPerm: () -> Unit,
    onRequestMicPerm: () -> Unit
) {
    val colors = XTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text("App lock", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = colors.foreground)
            Text("Require fingerprint or device PIN", style = MaterialTheme.typography.bodySmall, color = colors.mutedForeground)
        }
        XSwitch(
            checked = state.prefs.appLockEnabled,
            onCheckedChange = onSetAppLockEnabled,
            modifier = Modifier.testTag("settings_lock_switch")
        )
    }
    if (state.prefs.appLockEnabled) {
        Spacer(Modifier.height(10.dp))
        Text("Lock timeout", style = MaterialTheme.typography.labelMedium, color = colors.mutedForeground)
        Spacer(Modifier.height(6.dp))
        XSegmentedControl(
            options = LockTimeout.entries.map { it.label },
            selectedIndex = state.prefs.lockTimeout.ordinal,
            onSelect = { onSetLockTimeout(LockTimeout.entries[it]) }
        )
    }

    Spacer(Modifier.height(14.dp))
    XSeparator()
    Spacer(Modifier.height(12.dp))

    Row(
        modifier = Modifier.fillMaxWidth().testTag("settings_permissions_card"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            "Permissions",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = colors.foreground
        )
        if (permStatus.allGranted) {
            XBadge(text = "All allowed", variant = XBadgeVariant.Success)
        } else {
            XButton(
                onClick = {
                    if (missingRuntime.isNotEmpty()) {
                        onRequestMultiPerms(missingRuntime)
                    } else if (!permStatus.exactAlarms) {
                        openExactAlarmSettings(context)
                    } else {
                        openAppNotificationSettings(context)
                    }
                },
                variant = XButtonVariant.Outline,
                size = XButtonSize.Sm,
                modifier = Modifier.testTag("settings_permissions_allow_all")
            ) {
                Text("Allow all")
            }
        }
    }
    Spacer(Modifier.height(6.dp))
    PermissionStatusRow(
        icon = Icons.Outlined.NotificationsActive,
        title = "Notifications",
        subtitle = "Alerts for reminders, birthdays & budgets",
        granted = permStatus.notifications,
        onAction = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                canShowSystemPermissionPrompt(context, Manifest.permission.POST_NOTIFICATIONS, askedNotifOnce)
            ) {
                onRequestNotifPerm()
            } else {
                openAppNotificationSettings(context)
            }
        },
        modifier = Modifier.testTag("settings_perm_notifications")
    )
    XSeparator()
    PermissionStatusRow(
        icon = Icons.Outlined.Mic,
        title = "Microphone",
        subtitle = "Speak expenses, to-dos & reminders",
        granted = permStatus.microphone,
        onAction = {
            if (canShowSystemPermissionPrompt(context, Manifest.permission.RECORD_AUDIO, askedMicOnce)) {
                onRequestMicPerm()
            } else {
                openAppDetailsSettings(context)
            }
        },
        modifier = Modifier.testTag("settings_perm_microphone")
    )
    XSeparator()
    PermissionStatusRow(
        icon = Icons.Outlined.Alarm,
        title = "Exact alarms",
        subtitle = "Deliver reminders at the exact minute",
        granted = permStatus.exactAlarms,
        onAction = { openExactAlarmSettings(context) },
        modifier = Modifier.testTag("settings_perm_exact_alarms")
    )
}

@Composable
internal fun SettingsAiContent(
    state: XTrackUiState,
    aiStatusText: String,
    hasCustomKey: Boolean,
    maskedKey: String,
    onRetryWaiting: () -> Unit,
    onSetAiHybridLocal: (Boolean) -> Unit,
    onSetAiQuickSave: (Boolean) -> Unit,
    onSetOfflineOnlyMode: (Boolean) -> Unit = {},
    onOpenAiModelSheet: () -> Unit,
    onOpenApiKeySheet: () -> Unit
) {
    val colors = XTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(colors.successMuted)
            .border(1.dp, colors.success.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag("settings_ai_privacy_badge"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = Icons.Outlined.Shield,
            contentDescription = null,
            tint = colors.success,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = "PII scrubbed locally · Financial data never trains models · Toggle Offline-Only anytime",
            style = MaterialTheme.typography.bodySmall,
            color = colors.foreground
        )
    }
    Spacer(Modifier.height(10.dp))
    Text(aiStatusText, style = MaterialTheme.typography.bodySmall, color = colors.mutedForeground)
    Spacer(Modifier.height(10.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = "${state.waitingInboxCount} waiting in Inbox",
            style = MaterialTheme.typography.bodySmall,
            color = colors.foreground
        )
        XButton(
            onClick = onRetryWaiting,
            variant = XButtonVariant.Outline,
            size = XButtonSize.Sm,
            enabled = state.waitingInboxCount > 0 && !state.prefs.offlineOnlyMode
        ) {
            Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
            Text("Retry now")
        }
    }
    Spacer(Modifier.height(10.dp))
    XSeparator()
    Spacer(Modifier.height(10.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(
                text = "Offline-Only AI Mode",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = colors.foreground
            )
            Text(
                text = "Never send text, SMS, or queries to cloud AI; parse strictly on-device",
                style = MaterialTheme.typography.bodySmall,
                color = colors.mutedForeground
            )
        }
        XSwitch(
            checked = state.prefs.offlineOnlyMode,
            onCheckedChange = onSetOfflineOnlyMode,
            modifier = Modifier.testTag("settings_ai_offline_only_switch")
        )
    }
    Spacer(Modifier.height(10.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(
                text = "Instant offline parse",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = colors.foreground
            )
            Text(
                text = "Parse simple entries in 0ms offline; tap Refine with AI anytime",
                style = MaterialTheme.typography.bodySmall,
                color = colors.mutedForeground
            )
        }
        XSwitch(
            checked = state.prefs.aiHybridLocalEnabled,
            onCheckedChange = onSetAiHybridLocal,
            modifier = Modifier.testTag("settings_ai_hybrid_switch")
        )
    }
    Spacer(Modifier.height(10.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(
                text = "Quick-save high-confidence AI",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = colors.foreground
            )
            Text(
                text = "Auto-saves single text/voice commands >= 95% confidence. Bank/UPI SMS always go to Inbox.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.mutedForeground
            )
        }
        XSwitch(
            checked = state.prefs.aiQuickSaveEnabled,
            onCheckedChange = onSetAiQuickSave,
            modifier = Modifier.testTag("settings_ai_quicksave_switch")
        )
    }
    Spacer(Modifier.height(10.dp))
    XSeparator()
    Spacer(Modifier.height(6.dp))
    val activeTierSubtitle = if (state.prefs.aiModelTier == AiModelTier.CUSTOM && state.prefs.customAiModelId.isNotBlank()) {
        "Custom · ${state.prefs.customAiModelId}"
    } else {
        state.prefs.aiModelTier.label
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clickable(onClick = onOpenAiModelSheet)
            .padding(vertical = 6.dp)
            .testTag("settings_ai_model_row"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
        ) {
            Icon(
                imageVector = Icons.Outlined.Tune,
                contentDescription = null,
                tint = colors.mutedForeground,
                modifier = Modifier.size(18.dp)
            )
            Column {
                Text(
                    text = "AI model",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = colors.foreground
                )
                Text(
                    text = activeTierSubtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.mutedForeground
                )
            }
        }
        Icon(
            imageVector = Icons.Outlined.ChevronRight,
            contentDescription = "Choose AI model",
            tint = colors.mutedForeground,
            modifier = Modifier.size(18.dp)
        )
    }
    XSeparator()
    Spacer(Modifier.height(6.dp))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clickable(onClick = onOpenApiKeySheet)
            .padding(vertical = 6.dp)
            .testTag("settings_gemini_api_key_row"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
        ) {
            Icon(
                imageVector = Icons.Outlined.Key,
                contentDescription = null,
                tint = colors.mutedForeground,
                modifier = Modifier.size(18.dp)
            )
            Column {
                Text(
                    text = "Gemini API key (optional)",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = colors.foreground
                )
                Text(
                    text = if (hasCustomKey) "Keystore encrypted ($maskedKey)" else "Use your own Gemini API key",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.mutedForeground
                )
            }
        }
        Icon(
            imageVector = Icons.Outlined.ChevronRight,
            contentDescription = "Configure Gemini API key",
            tint = colors.mutedForeground,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
internal fun SettingsAlertsContent(
    state: XTrackUiState,
    onOpenTimePicker: () -> Unit,
    onSetNotifyDayBefore: (Boolean) -> Unit,
    onSetRepeatPendingAlerts: (Boolean) -> Unit,
    onSetBudgetAlerts: (Boolean) -> Unit,
    onSetTimeZoneMode: (AppTimeZoneMode) -> Unit
) {
    val colors = XTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text("Default reminder time", style = MaterialTheme.typography.bodyMedium, color = colors.foreground)
            Text("Used when no time is specified", style = MaterialTheme.typography.bodySmall, color = colors.mutedForeground)
        }
        XChip(
            label = DateUtils.formatTime12h(state.prefs.defaultReminderTime),
            leadingIcon = Icons.Outlined.Schedule,
            selected = true,
            onClick = onOpenTimePicker
        )
    }
    Spacer(Modifier.height(10.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text("Remind 1 day before", style = MaterialTheme.typography.bodyMedium, color = colors.foreground)
        XSwitch(checked = state.prefs.defaultNotifyDayBefore, onCheckedChange = onSetNotifyDayBefore)
    }
    Spacer(Modifier.height(6.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text("Repeat pending task alerts", style = MaterialTheme.typography.bodyMedium, color = colors.foreground)
            Text(
                "Re-notify periodically until today's tasks are done",
                style = MaterialTheme.typography.bodySmall,
                color = colors.mutedForeground
            )
        }
        XSwitch(
            checked = state.prefs.repeatPendingAlertsEnabled,
            onCheckedChange = onSetRepeatPendingAlerts,
            modifier = Modifier.testTag("settings_repeat_alerts_switch")
        )
    }
    Spacer(Modifier.height(6.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text("Budget alerts (80% & 100%)", style = MaterialTheme.typography.bodyMedium, color = colors.foreground)
        XSwitch(checked = state.prefs.budgetAlertsEnabled, onCheckedChange = onSetBudgetAlerts)
    }
    Spacer(Modifier.height(10.dp))
    XSeparator()
    Spacer(Modifier.height(10.dp))
    val activeTzSummary = remember(state.prefs.timeZoneMode) {
        "Active: ${DateUtils.appTimeZoneShortLabel()} · ${DateUtils.formatTimeMillis(System.currentTimeMillis())}"
    }
    Text("Time zone", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = colors.foreground)
    Text(activeTzSummary, style = MaterialTheme.typography.bodySmall, color = colors.mutedForeground)
    Spacer(Modifier.height(8.dp))
    XSegmentedControl(
        options = AppTimeZoneMode.entries.map { it.label },
        selectedIndex = state.prefs.timeZoneMode.ordinal,
        onSelect = { onSetTimeZoneMode(AppTimeZoneMode.entries[it]) },
        modifier = Modifier.fillMaxWidth().testTag("settings_timezone_selector")
    )
}

@Composable
internal fun SettingsBackupContent(
    state: XTrackUiState,
    includeRewardCodesInBackup: Boolean,
    onToggleIncludeRewardCodes: (Boolean) -> Unit,
    context: Context,
    onOpenExportExcel: () -> Unit,
    onExportJson: (Boolean, String?) -> Unit,
    onRequestPassphraseExport: () -> Unit = {},
    onTriggerImportPicker: () -> Unit,
    onToast: (String) -> Unit
) {
    val colors = XTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        XButton(
            onClick = onOpenExportExcel,
            modifier = Modifier.fillMaxWidth().testTag("settings_export_excel_button")
        ) {
            Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
            Text("Export Excel (.xlsx)")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            XButton(
                onClick = {
                    if (includeRewardCodesInBackup) {
                        authenticateToExportCodes(
                            context = context,
                            onAuthenticated = onRequestPassphraseExport,
                            onError = onToast
                        )
                    } else {
                        onExportJson(false, null)
                    }
                },
                variant = XButtonVariant.Outline,
                modifier = Modifier.weight(1f).testTag("settings_export_json_button")
            ) {
                Icon(Icons.Outlined.Upload, contentDescription = null, modifier = Modifier.size(16.dp))
                Text("Export JSON")
            }
            XButton(
                onClick = onTriggerImportPicker,
                variant = XButtonVariant.Outline,
                modifier = Modifier.weight(1f).testTag("settings_import_json_button")
            ) {
                Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                Text("Import JSON")
            }
        }

        Spacer(Modifier.height(2.dp))
        XSeparator()
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                Text(
                    text = "Include reward codes in JSON backup",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = colors.foreground
                )
                Text(
                    text = if (includeRewardCodesInBackup) {
                        "AES-256-GCM passphrase encrypted in backup after fingerprint/PIN verification."
                    } else {
                        "Excluded. Rewards accounts, cards, offers & redemption statuses still export, without secret coupon codes."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (includeRewardCodesInBackup) colors.primary else colors.mutedForeground
                )
            }
            XSwitch(
                checked = includeRewardCodesInBackup,
                onCheckedChange = onToggleIncludeRewardCodes,
                modifier = Modifier.testTag("settings_include_reward_codes_switch")
            )
        }
    }
    Spacer(Modifier.height(10.dp))
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(Icons.Outlined.CloudDone, contentDescription = null, tint = colors.mutedForeground, modifier = Modifier.size(16.dp))
        val lastText = if (state.prefs.lastBackupAtMillis > 0L) {
            "Android Auto Backup enabled · Last export ${DateUtils.formatDateTimeMillis(state.prefs.lastBackupAtMillis)}"
        } else {
            "Android Auto Backup enabled for local database"
        }
        Text(lastText, style = MaterialTheme.typography.bodySmall, color = colors.mutedForeground)
    }
}
