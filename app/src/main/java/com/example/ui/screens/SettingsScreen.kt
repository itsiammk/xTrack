package com.example.ui.screens

import android.Manifest
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.data.local.AccountEntity
import com.example.data.local.CategoryEntity
import com.example.data.local.RecurringRuleEntity
import com.example.data.prefs.AiModelTier
import com.example.data.prefs.AppTimeZoneMode
import com.example.data.prefs.LockTimeout
import com.example.domain.export.BackupPreview
import com.example.domain.export.JsonBackupManager
import com.example.domain.util.DateUtils
import com.example.domain.util.MoneyUtils
import com.example.ui.XTrackUiState
import com.example.ui.components.XBadgeVariant
import com.example.ui.components.XButton
import com.example.ui.components.XButtonSize
import com.example.ui.components.XButtonVariant
import com.example.ui.components.XCard
import com.example.ui.components.XSeparator
import com.example.ui.theme.AppColorTheme
import com.example.ui.theme.AppFont
import com.example.ui.theme.AppFontSize
import com.example.ui.theme.ColorThemeMode
import com.example.ui.theme.ThemeMode
import com.example.ui.theme.XTheme

@Composable
fun SettingsScreen(
    state: XTrackUiState,
    hasNotificationPermission: Boolean,
    canScheduleExactAlarms: Boolean,
    onBack: (() -> Unit)? = null,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetAppColorTheme: (AppColorTheme) -> Unit = {},
    onSetColorThemeMode: (ColorThemeMode) -> Unit = {},
    onSetAppFont: (AppFont) -> Unit,
    onSetAppFontSize: (AppFontSize) -> Unit = {},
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
    onSetOfflineOnlyMode: (Boolean) -> Unit = {},
    onSetMonthlyIncomeHintPaise: (Long) -> Unit = {},
    onSetAiModelTier: (AiModelTier) -> Unit = {},
    onSetCustomAiModelId: (String) -> Unit = {},
    onTestGeminiApiKey: (String) -> Unit = {},
    onClearApiKeyTestResult: () -> Unit = {},
    onRetryWaiting: () -> Unit,
    onOpenExportExcel: () -> Unit,
    onExportJson: (Boolean, String?) -> Unit,
    onImportJson: (String, Boolean, String?) -> Unit,
    onSaveAccount: (AccountEntity) -> Unit,
    onArchiveOrDeleteAccount: (AccountEntity) -> Unit,
    onSaveCategory: (CategoryEntity) -> Unit,
    onDeleteCategory: (CategoryEntity, Long?) -> Unit,
    onToggleRecurringRule: (RecurringRuleEntity) -> Unit,
    onDeleteRecurringRule: (Long) -> Unit,
    onOpenAutoCapture: () -> Unit = {},
    onToast: (String) -> Unit
) {
    val colors = XTheme.colors
    val context = LocalContext.current
    if (onBack != null) {
        BackHandler(onBack = onBack)
    }

    var showAccountsSheet by rememberSaveable { mutableStateOf(false) }
    var showCategoriesSheet by rememberSaveable { mutableStateOf(false) }
    var showRecurringSheet by rememberSaveable { mutableStateOf(false) }
    var showApiKeySheet by rememberSaveable { mutableStateOf(false) }
    var showAiModelSheet by rememberSaveable { mutableStateOf(false) }
    var showDefaultTimePicker by rememberSaveable { mutableStateOf(false) }
    var showExportPassphraseSheet by rememberSaveable { mutableStateOf(false) }
    var showMonthlyIncomeSheet by rememberSaveable { mutableStateOf(false) }
    var pendingImportJson by remember { mutableStateOf<String?>(null) }
    var pendingImportPreview by remember { mutableStateOf<BackupPreview?>(null) }
    var confirmReplaceAll by rememberSaveable { mutableStateOf(false) }
    var includeRewardCodesInBackup by rememberSaveable { mutableStateOf(true) }

    val (permStatus, refreshPermissions) = rememberLivePermissionStatus()
    var askedNotifOnce by rememberSaveable { mutableStateOf(false) }
    var askedMicOnce by rememberSaveable { mutableStateOf(false) }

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

    val dimens = XTheme.dimens
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = dimens.maxContentWidth)
                .fillMaxSize(),
            contentPadding = PaddingValues(
                start = dimens.screenHorizontalPad,
                end = dimens.screenHorizontalPad,
                top = dimens.screenTopPad,
                bottom = (24f * dimens.scale).dp
            ),
            verticalArrangement = Arrangement.spacedBy(dimens.sectionSpacing)
        ) {
            item(key = "settings_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (onBack != null) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.size(48.dp).testTag("settings_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = "Back",
                                tint = colors.foreground
                            )
                        }
                    }
                    Text(
                        text = "Settings",
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.foreground,
                        modifier = Modifier.weight(1f)
                    )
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

            // 1. Appearance (Theme, Color themes, Font & Size)
            item(key = "sec_appearance") {
                val activeThemeSummary = if (state.prefs.appColorTheme != AppColorTheme.DEFAULT) {
                    "${state.prefs.appColorTheme.displayName} (${state.prefs.colorThemeMode.label})"
                } else {
                    state.prefs.themeMode.label
                }
                CollapsibleSettingsSection(
                    icon = Icons.Outlined.Palette,
                    title = "Appearance",
                    summary = "$activeThemeSummary · ${state.prefs.appFont.label} (${state.prefs.appFontSize.label})",
                    expanded = "appearance" in expandedSections,
                    onToggle = { toggleSection("appearance") },
                    testTag = "settings_section_appearance"
                ) {
                    SettingsAppearanceContent(
                        state = state,
                        onSetThemeMode = onSetThemeMode,
                        onSetAppColorTheme = onSetAppColorTheme,
                        onSetColorThemeMode = onSetColorThemeMode,
                        onSetAppFont = onSetAppFont,
                        onSetAppFontSize = onSetAppFontSize
                    )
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
                    SettingsSecurityContent(
                        state = state,
                        permStatus = permStatus,
                        missingRuntime = missingRuntime,
                        askedNotifOnce = askedNotifOnce,
                        askedMicOnce = askedMicOnce,
                        context = context,
                        onSetAppLockEnabled = onSetAppLockEnabled,
                        onSetLockTimeout = onSetLockTimeout,
                        onRequestMultiPerms = { perms ->
                            runCatching { multiPermLauncher.launch(perms) }
                                .onFailure { openAppDetailsSettings(context) }
                        },
                        onRequestNotifPerm = {
                            runCatching { notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
                                .onFailure { openAppNotificationSettings(context) }
                        },
                        onRequestMicPerm = {
                            runCatching { micPermLauncher.launch(Manifest.permission.RECORD_AUDIO) }
                                .onFailure { openAppDetailsSettings(context) }
                        }
                    )
                }
            }

            // 2b. Auto Capture (SMS)
            item(key = "sec_auto_capture") {
                val smsSummary = if (state.prefs.smsAutoCaptureEnabled) {
                    "On · Auto-save ≥${state.prefs.smsAutoSaveThreshold}%"
                } else {
                    "Off · Tap to track bank & UPI SMS automatically"
                }
                XCard(
                    onClick = onOpenAutoCapture,
                    contentPadding = 0.dp,
                    modifier = Modifier.testTag("settings_section_auto_capture")
                ) {
                    SettingsLinkRow(
                        title = "Auto Capture (SMS)",
                        trailing = if (state.prefs.smsAutoCaptureEnabled) "On" else "Setup",
                        onClick = onOpenAutoCapture
                    )
                    XSeparator()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_auto_capture_summary"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        androidx.compose.foundation.layout.Spacer(Modifier.size(14.dp))
                        Icon(
                            imageVector = Icons.Outlined.Sms,
                            contentDescription = null,
                            tint = if (state.prefs.smsAutoCaptureEnabled) colors.primary else colors.mutedForeground,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = smsSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.mutedForeground,
                            modifier = Modifier.weight(1f)
                        )
                        androidx.compose.foundation.layout.Spacer(Modifier.size(14.dp))
                    }
                    androidx.compose.foundation.layout.Spacer(Modifier.size(10.dp))
                }
            }

            // 3. AI & Smart Parsing
            item(key = "sec_ai") {
                val hasCustomKey = state.prefs.hasCustomGeminiApiKey
                val maskedKey = state.prefs.customGeminiApiKeyMask.ifBlank { "Built-in AI" }
                val aiStatusText = when {
                    state.prefs.offlineOnlyMode -> "Offline-Only Mode · strictly local rules (cloud AI disabled)"
                    !state.isOnline -> "Offline · entries stay safe in Inbox"
                    state.hasQuotaWait -> "Waiting: quota reached, will retry"
                    state.waitingInboxCount > 0 -> "Waiting to parse ${state.waitingInboxCount} entries"
                    hasCustomKey -> "Ready (Your encrypted Gemini API key)"
                    else -> "Ready (Built-in Firebase AI Logic)"
                }
                val aiVariant = when {
                    state.prefs.offlineOnlyMode -> XBadgeVariant.Secondary
                    !state.isOnline || state.hasQuotaWait -> XBadgeVariant.Warning
                    else -> XBadgeVariant.Success
                }
                val activeModelLabel = if (state.prefs.aiModelTier == AiModelTier.CUSTOM && state.prefs.customAiModelId.isNotBlank()) {
                    state.prefs.customAiModelId
                } else {
                    state.prefs.aiModelTier.label
                }
                val aiSummary = if (state.prefs.offlineOnlyMode) {
                    "Offline-only · local rules only"
                } else {
                    "${if (hasCustomKey) "Custom key" else "Built-in AI"} · $activeModelLabel"
                }
                CollapsibleSettingsSection(
                    icon = Icons.Outlined.AutoAwesome,
                    title = "AI & smart parsing",
                    summary = aiSummary,
                    expanded = "ai" in expandedSections,
                    onToggle = { toggleSection("ai") },
                    badge = (when {
                        state.prefs.offlineOnlyMode -> "Local"
                        state.isOnline && !state.hasQuotaWait -> "Ready"
                        else -> "Waiting"
                    }) to aiVariant,
                    testTag = "settings_section_ai"
                ) {
                    SettingsAiContent(
                        state = state,
                        aiStatusText = aiStatusText,
                        hasCustomKey = hasCustomKey,
                        maskedKey = maskedKey,
                        onRetryWaiting = onRetryWaiting,
                        onSetAiHybridLocal = onSetAiHybridLocal,
                        onSetAiQuickSave = onSetAiQuickSave,
                        onSetOfflineOnlyMode = onSetOfflineOnlyMode,
                        onOpenAiModelSheet = { showAiModelSheet = true },
                        onOpenApiKeySheet = {
                            onClearApiKeyTestResult()
                            showApiKeySheet = true
                        }
                    )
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
                    XSeparator()
                    SettingsLinkRow(
                        title = "Monthly income hint",
                        trailing = if (state.prefs.monthlyIncomeHintPaise > 0L) {
                            MoneyUtils.formatInr(state.prefs.monthlyIncomeHintPaise)
                        } else {
                            "Optional"
                        }
                    ) { showMonthlyIncomeSheet = true }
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
                    SettingsAlertsContent(
                        state = state,
                        onOpenTimePicker = { showDefaultTimePicker = true },
                        onSetNotifyDayBefore = onSetNotifyDayBefore,
                        onSetRepeatPendingAlerts = onSetRepeatPendingAlerts,
                        onSetBudgetAlerts = onSetBudgetAlerts,
                        onSetTimeZoneMode = onSetTimeZoneMode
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
                    SettingsBackupContent(
                        state = state,
                        includeRewardCodesInBackup = includeRewardCodesInBackup,
                        onToggleIncludeRewardCodes = { includeRewardCodesInBackup = it },
                        context = context,
                        onOpenExportExcel = onOpenExportExcel,
                        onExportJson = { includeCodes, pass -> onExportJson(includeCodes, pass) },
                        onRequestPassphraseExport = { showExportPassphraseSheet = true },
                        onTriggerImportPicker = {
                            runCatching {
                                jsonPickerLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                            }.onFailure {
                                onToast("Could not open file picker on this device")
                            }
                        },
                        onToast = onToast
                    )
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
    }

    SettingsSheetsHost(
        state = state,
        pendingImportJson = pendingImportJson,
        pendingImportPreview = pendingImportPreview,
        confirmReplaceAll = confirmReplaceAll,
        onConfirmReplaceAllChange = { confirmReplaceAll = it },
        onDismissPendingImport = {
            pendingImportJson = null
            pendingImportPreview = null
        },
        onImportJson = onImportJson,
        showExportPassphraseSheet = showExportPassphraseSheet,
        onDismissExportPassphraseSheet = { showExportPassphraseSheet = false },
        onConfirmPassphraseExport = { passphrase ->
            showExportPassphraseSheet = false
            onExportJson(true, passphrase)
        },
        showMonthlyIncomeSheet = showMonthlyIncomeSheet,
        onDismissMonthlyIncomeSheet = { showMonthlyIncomeSheet = false },
        onSaveMonthlyIncomeHintPaise = { paise ->
            showMonthlyIncomeSheet = false
            onSetMonthlyIncomeHintPaise(paise)
        },
        showAccountsSheet = showAccountsSheet,
        onDismissAccountsSheet = { showAccountsSheet = false },
        onSaveAccount = onSaveAccount,
        onArchiveOrDeleteAccount = onArchiveOrDeleteAccount,
        showCategoriesSheet = showCategoriesSheet,
        onDismissCategoriesSheet = { showCategoriesSheet = false },
        onSaveCategory = onSaveCategory,
        onDeleteCategory = onDeleteCategory,
        showRecurringSheet = showRecurringSheet,
        onDismissRecurringSheet = { showRecurringSheet = false },
        onToggleRecurringRule = onToggleRecurringRule,
        onDeleteRecurringRule = onDeleteRecurringRule,
        showApiKeySheet = showApiKeySheet,
        onDismissApiKeySheet = { showApiKeySheet = false },
        onSetCustomGeminiApiKey = onSetCustomGeminiApiKey,
        onTestGeminiApiKey = onTestGeminiApiKey,
        onClearApiKeyTestResult = onClearApiKeyTestResult,
        showAiModelSheet = showAiModelSheet,
        onDismissAiModelSheet = { showAiModelSheet = false },
        onSetAiModelTier = onSetAiModelTier,
        onSetCustomAiModelId = onSetCustomAiModelId,
        showDefaultTimePicker = showDefaultTimePicker,
        onDismissDefaultTimePicker = { showDefaultTimePicker = false },
        onSetReminderTime = onSetReminderTime
    )
}
