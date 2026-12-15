package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.data.local.AccountEntity
import com.example.data.local.AccountType
import com.example.data.local.CategoryEntity
import com.example.data.local.CategoryKind
import com.example.data.local.RecurringRuleEntity
import com.example.data.prefs.AppTimeZoneMode
import com.example.data.prefs.LockTimeout
import com.example.domain.export.BackupPreview
import com.example.domain.export.JsonBackupManager
import com.example.domain.util.DateUtils
import com.example.domain.util.MoneyUtils
import com.example.rewards.authenticateToExportCodes
import com.example.ui.XTrackUiState
import com.example.ui.components.XBadge
import com.example.ui.components.XBadgeVariant
import com.example.ui.components.XButton
import com.example.ui.components.XButtonSize
import com.example.ui.components.XButtonVariant
import com.example.ui.components.XCard
import com.example.ui.components.XChip
import com.example.ui.components.XDatePickerSheet
import com.example.ui.components.XDialog
import com.example.ui.components.XInput
import com.example.ui.components.XSegmentedControl
import com.example.ui.components.XSeparator
import com.example.ui.components.XSheet
import com.example.ui.components.XSwitch
import com.example.ui.components.XTimePickerSheet
import com.example.ui.theme.AppFont
import com.example.ui.theme.ThemeMode
import com.example.ui.theme.XTheme
import com.example.ui.theme.fontFamilyFor

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: XTrackUiState,
    hasNotificationPermission: Boolean,
    canScheduleExactAlarms: Boolean,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetAppFont: (AppFont) -> Unit,
    onSetAppLockEnabled: (Boolean) -> Unit,
    onSetLockTimeout: (LockTimeout) -> Unit,
    onSetReminderTime: (String) -> Unit,
    onSetNotifyDayBefore: (Boolean) -> Unit,
    onSetBudgetAlerts: (Boolean) -> Unit,
    onSetTimeZoneMode: (AppTimeZoneMode) -> Unit,
    onSetRepeatPendingAlerts: (Boolean) -> Unit,
    onSetCustomGeminiApiKey: (String) -> Unit,
    onSetAiQuickSave: (Boolean) -> Unit = {},
    onSetAiHybridLocal: (Boolean) -> Unit = {},
    onTestGeminiApiKey: (String) -> Unit = {},
    onClearApiKeyTestResult: () -> Unit = {},
    onRetryWaiting: () -> Unit,
    onOpenExportExcel: () -> Unit,
    onExportJson: (Boolean) -> Unit,
    onImportJson: (String, Boolean) -> Unit,
    onSaveAccount: (AccountEntity) -> Unit,
    onArchiveOrDeleteAccount: (AccountEntity) -> Unit,
    onSaveCategory: (CategoryEntity) -> Unit,
    onDeleteCategory: (CategoryEntity, Long?) -> Unit,
    onToggleRecurringRule: (RecurringRuleEntity) -> Unit,
    onDeleteRecurringRule: (Long) -> Unit,
    onToast: (String) -> Unit
) {
    val colors = XTheme.colors
    val context = LocalContext.current

    var showAccountsSheet by remember { mutableStateOf(false) }
    var showCategoriesSheet by remember { mutableStateOf(false) }
    var showRecurringSheet by remember { mutableStateOf(false) }
    var showApiKeySheet by remember { mutableStateOf(false) }
    var showDefaultTimePicker by remember { mutableStateOf(false) }
    var pendingImportJson by remember { mutableStateOf<String?>(null) }
    var pendingImportPreview by remember { mutableStateOf<BackupPreview?>(null) }
    var confirmReplaceAll by remember { mutableStateOf(false) }
    var includeRewardCodesInBackup by remember { mutableStateOf(false) }

    val (permStatus, refreshPermissions) = rememberLivePermissionStatus()
    var askedNotifOnce by remember { mutableStateOf(false) }
    var askedMicOnce by remember { mutableStateOf(false) }

    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        askedNotifOnce = true
        refreshPermissions()
        onToast(if (granted) "Notifications enabled" else "Notifications denied — you can enable in system settings")
    }

    val micPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        askedMicOnce = true
        refreshPermissions()
        onToast(if (granted) "Microphone enabled for voice input" else "Microphone denied — enable in app settings for voice")
    }

    val multiPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        askedNotifOnce = true
        askedMicOnce = true
        refreshPermissions()
    }

    val jsonPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.onSuccess { text ->
                if (text.isNullOrBlank()) {
                    onToast("Selected file is empty")
                } else {
                    runCatching { JsonBackupManager.inspectBackup(text) }
                        .onSuccess { preview ->
                            pendingImportJson = text
                            pendingImportPreview = preview
                        }
                        .onFailure { err ->
                            onToast("Invalid backup file: ${err.localizedMessage ?: "unrecognized JSON"}")
                        }
                }
            }.onFailure {
                onToast("Could not read backup file")
            }
        }
    }

    val allSectionKeys = remember {
        listOf("appearance", "security", "ai", "lists", "alerts", "backup")
    }
    var expandedSections by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val allExpanded = expandedSections.size == allSectionKeys.size

    fun toggleSection(key: String) {
        expandedSections = if (key in expandedSections) expandedSections - key else expandedSections + key
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "settings_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Settings", style = MaterialTheme.typography.titleLarge, color = colors.foreground)
                XButton(
                    onClick = {
                        expandedSections = if (allExpanded) emptyList() else allSectionKeys
                    },
                    variant = XButtonVariant.Ghost,
                    size = XButtonSize.Sm,
                    modifier = Modifier.testTag("settings_toggle_all_button")
                ) {
                    Text(if (allExpanded) "Collapse all" else "Expand all")
                }
            }
        }

        // 1. Appearance (Theme & Font)
        item(key = "sec_appearance") {
            CollapsibleSettingsSection(
                icon = Icons.Outlined.Palette,
                title = "Appearance",
                summary = "${state.prefs.themeMode.label} · ${state.prefs.appFont.label}",
                expanded = "appearance" in expandedSections,
                onToggle = { toggleSection("appearance") },
                testTag = "settings_section_appearance"
            ) {
                Text(
                    text = state.prefs.themeMode.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.mutedForeground
                )
                Spacer(Modifier.height(10.dp))
                XSegmentedControl(
                    options = ThemeMode.entries.map { it.label },
                    selectedIndex = state.prefs.themeMode.ordinal,
                    onSelect = { onSetThemeMode(ThemeMode.entries[it]) },
                    modifier = Modifier.fillMaxWidth().testTag("settings_theme_selector")
                )

                Spacer(Modifier.height(14.dp))
                XSeparator()
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Font style",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.foreground
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Active: ${state.prefs.appFont.label} · ${state.prefs.appFont.subtitle}",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.mutedForeground
                )
                Spacer(Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppFont.entries.forEach { fontOption ->
                        val selected = state.prefs.appFont == fontOption
                        val previewFamily = remember(fontOption) { fontFamilyFor(fontOption) }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (selected) colors.primary.copy(alpha = 0.14f)
                                    else colors.secondary.copy(alpha = 0.55f)
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (selected) colors.primary else colors.border,
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable { onSetAppFont(fontOption) }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                .testTag("settings_font_${fontOption.name.lowercase()}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = fontOption.label,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontFamily = previewFamily,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = colors.foreground
                                )
                                Text(
                                    text = fontOption.sample,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = previewFamily
                                    ),
                                    color = colors.mutedForeground
                                )
                            }
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Outlined.Check,
                                    contentDescription = "Selected",
                                    tint = colors.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2. Security & Permissions
        item(key = "sec_security") {
            val missingRuntime = remember(permStatus) { missingRuntimePermissions(permStatus) }
            val grantedCount = listOf(permStatus.notifications, permStatus.microphone, permStatus.exactAlarms).count { it }
            val secSummary = "${if (state.prefs.appLockEnabled) "App lock on" else "App lock off"} · $grantedCount/3 permissions"
            CollapsibleSettingsSection(
                icon = Icons.Outlined.Shield,
                title = "Security & permissions",
                summary = secSummary,
                expanded = "security" in expandedSections,
                onToggle = { toggleSection("security") },
                badge = if (permStatus.allGranted) ("All allowed" to XBadgeVariant.Success) else ("Setup" to XBadgeVariant.Warning),
                testTag = "settings_section_security"
            ) {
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
                                    runCatching { multiPermLauncher.launch(missingRuntime) }
                                        .onFailure { openAppDetailsSettings(context) }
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
                            runCatching { notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
                                .onFailure { openAppNotificationSettings(context) }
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
                            runCatching { micPermLauncher.launch(Manifest.permission.RECORD_AUDIO) }
                                .onFailure { openAppDetailsSettings(context) }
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
        }

        // 3. AI & Smart Parsing
        item(key = "sec_ai") {
            val hasCustomKey = state.prefs.hasCustomGeminiApiKey
            val maskedKey = state.prefs.customGeminiApiKeyMask.ifBlank { "Built-in AI" }
            val aiStatusText = when {
                !state.isOnline -> "Offline · entries stay safe in Inbox"
                state.hasQuotaWait -> "Waiting: quota reached, will retry"
                state.waitingInboxCount > 0 -> "Waiting to parse ${state.waitingInboxCount} entries"
                hasCustomKey -> "Ready (Your encrypted Gemini API key)"
                else -> "Ready (Built-in Firebase AI Logic)"
            }
            val aiVariant = when {
                !state.isOnline || state.hasQuotaWait -> XBadgeVariant.Warning
                else -> XBadgeVariant.Success
            }
            val aiSummary = "${if (hasCustomKey) "Custom API key" else "Built-in AI"} · ${if (state.prefs.aiHybridLocalEnabled) "Offline parse on" else "Cloud parse"}"
            CollapsibleSettingsSection(
                icon = Icons.Outlined.AutoAwesome,
                title = "AI & smart parsing",
                summary = aiSummary,
                expanded = "ai" in expandedSections,
                onToggle = { toggleSection("ai") },
                badge = (if (state.isOnline && !state.hasQuotaWait) "Ready" else "Waiting") to aiVariant,
                testTag = "settings_section_ai"
            ) {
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
                        enabled = state.waitingInboxCount > 0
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
                            text = "Auto-save single 95%+ matches with 6s Undo toast",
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
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onClearApiKeyTestResult()
                            showApiKeySheet = true
                        }
                        .padding(vertical = 2.dp)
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
        }

        // 4. Accounts, Categories & Recurring
        item(key = "sec_lists") {
            CollapsibleSettingsSection(
                icon = Icons.Outlined.AccountBalanceWallet,
                title = "Accounts, categories & rules",
                summary = "${state.activeAccounts.size} accounts · ${state.categories.size} categories · ${state.recurringRules.count { it.active }} rules",
                expanded = "lists" in expandedSections,
                onToggle = { toggleSection("lists") },
                contentPadding = 0.dp,
                testTag = "settings_section_lists"
            ) {
                SettingsLinkRow("Accounts", "${state.activeAccounts.size} active") { showAccountsSheet = true }
                XSeparator()
                SettingsLinkRow("Categories", "${state.categories.size} total") { showCategoriesSheet = true }
                XSeparator()
                SettingsLinkRow("Recurring rules", "${state.recurringRules.count { it.active }} active") { showRecurringSheet = true }
            }
        }

        // 5. Reminders & Time Zone
        item(key = "sec_alerts") {
            CollapsibleSettingsSection(
                icon = Icons.Outlined.NotificationsActive,
                title = "Reminders & time zone",
                summary = "${DateUtils.formatTime12h(state.prefs.defaultReminderTime)} · ${state.prefs.timeZoneMode.label}",
                expanded = "alerts" in expandedSections,
                onToggle = { toggleSection("alerts") },
                testTag = "settings_section_alerts"
            ) {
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
                        onClick = { showDefaultTimePicker = true }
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
        }

        // 6. Backup & Export
        item(key = "sec_backup") {
            val backupSummary = if (state.prefs.lastBackupAtMillis > 0L) {
                "Last export ${DateUtils.formatDateTimeMillis(state.prefs.lastBackupAtMillis)}"
            } else {
                "Excel (.xlsx) & JSON backups"
            }
            CollapsibleSettingsSection(
                icon = Icons.Outlined.CloudDone,
                title = "Backup & export",
                summary = backupSummary,
                expanded = "backup" in expandedSections,
                onToggle = { toggleSection("backup") },
                testTag = "settings_section_backup"
            ) {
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
                                        onAuthenticated = { onExportJson(true) },
                                        onError = onToast
                                    )
                                } else {
                                    onExportJson(false)
                                }
                            },
                            variant = XButtonVariant.Outline,
                            modifier = Modifier.weight(1f).testTag("settings_export_json_button")
                        ) {
                            Icon(Icons.Outlined.Upload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text("Export JSON")
                        }
                        XButton(
                            onClick = {
                                runCatching {
                                    jsonPickerLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                                }.onFailure {
                                    onToast("Could not open file picker on this device")
                                }
                            },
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
                                    "Warning: exported JSON will contain readable voucher codes after fingerprint/PIN check. Store the file safely."
                                } else {
                                    "Off by default. Rewards cards & offers are backed up, while coupon codes stay excluded unless you turn this on."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (includeRewardCodesInBackup) colors.warning else colors.mutedForeground
                            )
                        }
                        XSwitch(
                            checked = includeRewardCodesInBackup,
                            onCheckedChange = { includeRewardCodesInBackup = it },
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
        }

        // About
        item(key = "sec_about") {
            XCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Outlined.Info, contentDescription = null, tint = colors.mutedForeground, modifier = Modifier.size(18.dp))
                    Column {
                        Text("xTrack v${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = colors.foreground)
                        Text(stringResource(R.string.about_privacy), style = MaterialTheme.typography.bodySmall, color = colors.mutedForeground)
                    }
                }
            }
        }
    }

    // Import mode sheet with full backup preview
    pendingImportJson?.let { raw ->
        val preview = pendingImportPreview
        val summaryParts = remember(preview) {
            if (preview == null) emptyList()
            else buildList {
                if (preview.transactionsCount > 0) add("${preview.transactionsCount} transactions")
                if (preview.ledgerEntriesCount > 0) add("${preview.ledgerEntriesCount} ledger entries")
                if (preview.peopleCount > 0) add("${preview.peopleCount} people")
                if (preview.accountsCount > 0) add("${preview.accountsCount} accounts")
                if (preview.remindersCount > 0) add("${preview.remindersCount} reminders")
                if (preview.todosCount > 0) add("${preview.todosCount} to-dos")
                if (preview.buyItemsCount > 0) add("${preview.buyItemsCount} buy items")
                if (preview.budgetsCount > 0) add("${preview.budgetsCount} budgets")
                if (preview.recurringRulesCount > 0) add("${preview.recurringRulesCount} recurring rules")
                if (preview.inboxItemsCount > 0) add("${preview.inboxItemsCount} inbox items")
                if (preview.rewardAccountsCount > 0) add("${preview.rewardAccountsCount} reward accounts")
                if (preview.rewardCardsCount > 0) add("${preview.rewardCardsCount} reward cards")
                if (preview.rewardOffersCount > 0) add("${preview.rewardOffersCount} reward offers")
                if (preview.rewardRedemptionsCount > 0) add("${preview.rewardRedemptionsCount} redemptions")
                if (preview.rewardCodesCount > 0) add("${preview.rewardCodesCount} reward codes (re-encrypted)")
            }
        }
        val exportedSubtitle = preview?.exportedAtMillis?.let {
            "Backup saved ${DateUtils.formatDateTimeMillis(it)}"
        } ?: "Choose Restore exact backup to view everything identically to this file."

        XSheet(
            onDismiss = {
                pendingImportJson = null
                pendingImportPreview = null
            },
            title = "Import JSON backup",
            subtitle = exportedSubtitle
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (summaryParts.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.muted.copy(alpha = 0.55f))
                            .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Found in backup",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.foreground
                        )
                        Text(
                            text = summaryParts.joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.mutedForeground
                        )
                    }
                }
                XButton(
                    onClick = { confirmReplaceAll = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("import_replace_all_button")
                ) { Text("Restore exact backup (Replace all)") }
                XButton(
                    onClick = {
                        onImportJson(raw, false)
                        pendingImportJson = null
                        pendingImportPreview = null
                    },
                    variant = XButtonVariant.Outline,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("import_merge_button")
                ) { Text("Merge with existing data") }
            }
        }
    }

    if (confirmReplaceAll && pendingImportJson != null) {
        val raw = pendingImportJson!!
        XDialog(
            title = "Restore exact backup?",
            description = "Every local transaction, ledger entry, person, account, reminder, and plan item will be replaced so the app matches this backup exactly.",
            confirmLabel = "Restore backup",
            destructive = true,
            onConfirm = {
                confirmReplaceAll = false
                pendingImportJson = null
                pendingImportPreview = null
                onImportJson(raw, true)
            },
            onDismiss = { confirmReplaceAll = false }
        )
    }

    // Accounts management sheet
    if (showAccountsSheet) {
        var newAccName by remember { mutableStateOf("") }
        var newAccType by remember { mutableIntStateOf(0) }
        var newCcLimit by remember { mutableStateOf("") }
        var newCcStmt by remember { mutableStateOf("") }
        var newCcDue by remember { mutableStateOf("") }
        val isNewCard = AccountType.all[newAccType] == AccountType.CREDIT_CARD
        XSheet(onDismiss = { showAccountsSheet = false }, title = "Manage accounts") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                state.accounts.forEach { acc ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(acc.name + if (acc.archived) " (Archived)" else "", style = MaterialTheme.typography.bodyMedium, color = colors.foreground)
                            val meta = buildList {
                                add(acc.type.replace("_", " "))
                                if (acc.type == AccountType.CREDIT_CARD && acc.dueDay != null) {
                                    add("Due ${DateUtils.formatOrdinalDay(acc.dueDay)}")
                                }
                            }.joinToString(" · ")
                            Text(meta, style = MaterialTheme.typography.bodySmall, color = colors.mutedForeground)
                        }
                        XButton(
                            onClick = { onArchiveOrDeleteAccount(acc) },
                            variant = XButtonVariant.Outline,
                            size = XButtonSize.Sm
                        ) { Text(if (acc.archived) "Restore" else "Archive / Delete") }
                    }
                    XSeparator()
                }
                Spacer(Modifier.height(4.dp))
                XInput(value = newAccName, onValueChange = { newAccName = it }, label = "Add new account", placeholder = "Account name")
                XSegmentedControl(listOf("Bank", "Cash", "UPI", "Card"), newAccType, { newAccType = it })
                if (isNewCard) {
                    XInput(value = newCcLimit, onValueChange = { newCcLimit = it }, label = "Credit limit (INR, optional)", placeholder = "e.g. 1,50,000")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        XInput(
                            value = newCcStmt,
                            onValueChange = { newCcStmt = it.filter { ch -> ch.isDigit() }.take(2) },
                            label = "Stmt day",
                            placeholder = "1–31",
                            modifier = Modifier.weight(1f)
                        )
                        XInput(
                            value = newCcDue,
                            onValueChange = { newCcDue = it.filter { ch -> ch.isDigit() }.take(2) },
                            label = "Due day",
                            placeholder = "1–31",
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                XButton(
                    onClick = {
                        if (newAccName.isNotBlank()) {
                            val type = AccountType.all[newAccType]
                            onSaveAccount(
                                AccountEntity(
                                    name = newAccName.trim(),
                                    type = type,
                                    creditLimitPaise = if (type == AccountType.CREDIT_CARD) MoneyUtils.parseHinglishAmountToPaise(newCcLimit)?.takeIf { it > 0L } else null,
                                    statementDay = if (type == AccountType.CREDIT_CARD) newCcStmt.toIntOrNull()?.takeIf { it in 1..31 } else null,
                                    dueDay = if (type == AccountType.CREDIT_CARD) newCcDue.toIntOrNull()?.takeIf { it in 1..31 } else null
                                )
                            )
                            newAccName = ""
                            newCcLimit = ""
                            newCcStmt = ""
                            newCcDue = ""
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Add account") }
            }
        }
    }

    // Categories management sheet
    if (showCategoriesSheet) {
        var newCatName by remember { mutableStateOf("") }
        var newCatKindIdx by remember { mutableIntStateOf(0) }
        XSheet(onDismiss = { showCategoriesSheet = false }, title = "Manage categories") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                XInput(value = newCatName, onValueChange = { newCatName = it }, label = "Add category", placeholder = "e.g. Construction, Pets")
                XSegmentedControl(listOf("Expense", "Income"), newCatKindIdx, { newCatKindIdx = it })
                XButton(
                    onClick = {
                        if (newCatName.isNotBlank()) {
                            onSaveCategory(
                                CategoryEntity(
                                    name = newCatName.trim(),
                                    icon = "other",
                                    colorHex = "#52525B",
                                    kind = if (newCatKindIdx == 0) CategoryKind.EXPENSE else CategoryKind.INCOME
                                )
                            )
                            newCatName = ""
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Add category") }
                XSeparator()
                state.categories.take(12).forEach { cat ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("${cat.name} (${cat.kind.lowercase()})", style = MaterialTheme.typography.bodySmall, color = colors.foreground)
                        if (!cat.isDefault) {
                            val fallbackOther = state.categories.firstOrNull { it.kind == cat.kind && it.name.contains("Other", true) }?.id
                            IconButton(onClick = { onDeleteCategory(cat, fallbackOther) }, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete category", tint = colors.mutedForeground, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    // Recurring rules sheet
    if (showRecurringSheet) {
        XSheet(onDismiss = { showRecurringSheet = false }, title = "Recurring rules") {
            if (state.recurringRules.isEmpty()) {
                Text(
                    "No recurring rules yet. Say \"rent 5500 auto debit hua\" to create one — due payments appear in Inbox for confirmation.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.mutedForeground
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.recurringRules.forEach { rule ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(rule.title, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = colors.foreground)
                                Text(
                                    "${MoneyUtils.formatInr(rule.amountPaise)} · ${rule.frequency.lowercase()} · Next ${DateUtils.formatShortDate(rule.nextDueEpochDay)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.mutedForeground
                                )
                            }
                            XSwitch(checked = rule.active, onCheckedChange = { onToggleRecurringRule(rule) })
                            IconButton(onClick = { onDeleteRecurringRule(rule.id) }) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete rule", tint = colors.mutedForeground)
                            }
                        }
                        XSeparator()
                    }
                }
            }
        }
    }

    // Optional custom Gemini API key sheet (Keystore AES-256-GCM + Test Connection)
    if (showApiKeySheet) {
        val hasSavedKey = state.prefs.hasCustomGeminiApiKey
        val savedMask = state.prefs.customGeminiApiKeyMask
        var keyDraft by remember(showApiKeySheet) { mutableStateOf("") }
        var showKeyPlain by remember { mutableStateOf(false) }

        XSheet(
            onDismiss = {
                showApiKeySheet = false
                onClearApiKeyTestResult()
            },
            title = "Gemini API key",
            subtitle = "Optional. Encrypted with Android Keystore AES-256-GCM and excluded from all backups."
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (hasSavedKey) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.successMuted)
                            .border(1.dp, colors.success.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = null,
                            tint = colors.success,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Key encrypted in Android Keystore ($savedMask)",
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            color = colors.foreground
                        )
                    }
                }
                XInput(
                    value = if (showKeyPlain || keyDraft.isEmpty()) keyDraft else "•".repeat(keyDraft.length.coerceAtMost(32)),
                    onValueChange = { typed ->
                        if (showKeyPlain || keyDraft.isEmpty()) {
                            keyDraft = typed
                        } else {
                            showKeyPlain = true
                            keyDraft = typed.replace("•", "")
                        }
                    },
                    label = if (hasSavedKey) "Replace Gemini API key" else "Your Gemini API key",
                    placeholder = if (hasSavedKey) "Paste new key to replace ($savedMask)" else "Paste key from Google AI Studio (AIza…)",
                    trailingContent = {
                        IconButton(
                            onClick = { showKeyPlain = !showKeyPlain },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = if (showKeyPlain) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = if (showKeyPlain) "Hide API key" else "Show API key",
                                tint = colors.mutedForeground,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    },
                    modifier = Modifier.testTag("settings_gemini_api_key_input")
                )

                // Connection test result diagnostic box
                state.apiKeyTestResult?.let { testRes ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (testRes.success) colors.successMuted else colors.destructiveMuted)
                            .border(
                                1.dp,
                                if (testRes.success) colors.success.copy(alpha = 0.45f) else colors.destructive.copy(alpha = 0.45f),
                                RoundedCornerShape(8.dp)
                            )
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (testRes.success) Icons.Outlined.Check else Icons.Outlined.Info,
                            contentDescription = null,
                            tint = if (testRes.success) colors.success else colors.destructive,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = testRes.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.foreground
                        )
                    }
                }

                XButton(
                    onClick = { onTestGeminiApiKey(keyDraft.trim()) },
                    enabled = !state.isTestingApiKey,
                    variant = XButtonVariant.Outline,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_gemini_api_key_test")
                ) {
                    if (state.isTestingApiKey) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = colors.foreground
                        )
                        Text("Testing connection…")
                    } else {
                        Text(
                            when {
                                keyDraft.isNotBlank() -> "Test pasted key"
                                hasSavedKey -> "Test saved key"
                                else -> "Test built-in AI"
                            }
                        )
                    }
                }

                XButton(
                    onClick = {
                        val trimmed = keyDraft.trim()
                        if (trimmed.isNotBlank()) {
                            onSetCustomGeminiApiKey(trimmed)
                        } else if (!hasSavedKey) {
                            onSetCustomGeminiApiKey("")
                        }
                        showApiKeySheet = false
                        onClearApiKeyTestResult()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_gemini_api_key_save")
                ) {
                    Text(
                        when {
                            keyDraft.isNotBlank() -> "Encrypt & save API key"
                            hasSavedKey -> "Keep existing key"
                            else -> "Use built-in AI"
                        }
                    )
                }
                if (hasSavedKey) {
                    XButton(
                        onClick = {
                            onSetCustomGeminiApiKey("")
                            showApiKeySheet = false
                            onClearApiKeyTestResult()
                        },
                        variant = XButtonVariant.Outline,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_gemini_api_key_clear")
                    ) {
                        Text("Remove key & use built-in AI")
                    }
                }
            }
        }
    }

    if (showDefaultTimePicker) {
        XTimePickerSheet(
            title = "Default reminder time",
            initialTime24h = state.prefs.defaultReminderTime,
            onSelect = { onSetReminderTime(it) },
            onDismiss = { showDefaultTimePicker = false }
        )
    }
}

@Composable
private fun CollapsibleSettingsSection(
    icon: ImageVector,
    title: String,
    summary: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    testTag: String,
    badge: Pair<String, XBadgeVariant>? = null,
    contentPadding: androidx.compose.ui.unit.Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = XTheme.colors
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        label = "settings_chevron"
    )

    XCard(
        contentPadding = 0.dp,
        modifier = Modifier.testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
                .padding(horizontal = 14.dp, vertical = 13.dp)
                .testTag("${testTag}_header"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (expanded) colors.primary.copy(alpha = 0.14f) else colors.muted),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (expanded) colors.primary else colors.foreground,
                    modifier = Modifier.size(18.dp)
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
private fun SettingsLinkRow(title: String, trailing: String, onClick: () -> Unit) {
    val colors = XTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(title, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = colors.foreground)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(trailing, style = MaterialTheme.typography.bodySmall, color = colors.mutedForeground)
            Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = colors.mutedForeground, modifier = Modifier.size(18.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportExcelSheet(
    isExporting: Boolean,
    onExport: (Long?, Long?) -> Unit,
    onDismiss: () -> Unit
) {
    val today = remember { DateUtils.todayEpochDay() }
    var presetIdx by remember { mutableIntStateOf(0) } // 0=This month, 1=Last month, 2=This year, 3=All, 4=Custom
    var customStart by remember { mutableLongStateOf(DateUtils.startOfMonth(today)) }
    var customEnd by remember { mutableLongStateOf(today) }
    var pickStart by remember { mutableStateOf(false) }
    var pickEnd by remember { mutableStateOf(false) }

    val presets = listOf("This month", "Last month", "This year", "All time", "Custom")

    XSheet(
        onDismiss = onDismiss,
        title = "Export Excel (.xlsx)",
        subtitle = "Includes Expenses (with line items), Income, Transfers, Ledger, People balances, Buy, To-do, Reminders & Monthly summary."
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            XSegmentedControl(
                options = presets,
                selectedIndex = presetIdx,
                onSelect = { presetIdx = it },
                scrollable = true
            )
            if (presetIdx == 4) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    XChip("From: ${DateUtils.formatShortDate(customStart)}", onClick = { pickStart = true })
                    XChip("To: ${DateUtils.formatShortDate(customEnd)}", onClick = { pickEnd = true })
                }
            }
            XButton(
                onClick = {
                    val (s, e) = when (presetIdx) {
                        0 -> DateUtils.startOfMonth(today) to DateUtils.endOfMonth(today)
                        1 -> {
                            val prev = DateUtils.addMonths(today, -1)
                            DateUtils.startOfMonth(prev) to DateUtils.endOfMonth(prev)
                        }
                        2 -> DateUtils.startOfYear(today) to DateUtils.endOfYear(today)
                        3 -> null to null
                        else -> minOf(customStart, customEnd) to maxOf(customStart, customEnd)
                    }
                    onExport(s, e)
                },
                enabled = !isExporting,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (isExporting) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = XTheme.colors.primaryForeground)
                    Text("Generating workbook…")
                } else {
                    Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("Generate & Share .xlsx")
                }
            }
        }
    }

    if (pickStart) {
        XDatePickerSheet(title = "Start date", initialEpochDay = customStart, onSelect = { customStart = it }, onDismiss = { pickStart = false })
    }
    if (pickEnd) {
        XDatePickerSheet(title = "End date", initialEpochDay = customEnd, onSelect = { customEnd = it }, onDismiss = { pickEnd = false })
    }
}
