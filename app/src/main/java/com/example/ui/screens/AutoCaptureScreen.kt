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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.BatterySaver
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Rule
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.SmsProcessStatus
import com.example.data.local.SmsRawEntity
import com.example.data.local.TransactionEntity
import com.example.domain.sms.SmsEditRule
import com.example.domain.sms.SmsEditRuleCodec
import com.example.domain.sms.SmsEditRuleKind
import com.example.domain.sms.SmsTrackedSenderCodec
import com.example.domain.sms.TesterPreviewResult
import com.example.domain.util.DateUtils
import com.example.platform.SmsPermissionHelper
import com.example.platform.XTrackNotificationListener
import com.example.ui.XTrackUiState
import com.example.ui.components.AmountDirection
import com.example.ui.components.AmountDirectionText
import com.example.ui.components.XBadge
import com.example.ui.components.XBadgeVariant
import com.example.ui.components.XButton
import com.example.ui.components.XButtonSize
import com.example.ui.components.XButtonVariant
import com.example.ui.components.XCard
import com.example.ui.components.XCheckbox
import com.example.ui.components.XChip
import com.example.ui.components.XDialog
import com.example.ui.components.XInput
import com.example.ui.components.XSeparator
import com.example.ui.components.XSheet
import com.example.ui.components.XSwitch
import com.example.ui.theme.TabularNumberStyle
import com.example.ui.theme.XTheme

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun AutoCaptureScreen(
    state: XTrackUiState,
    onBack: () -> Unit,
    onSetEnabled: (Boolean) -> Unit,
    onSetThreshold: (Int) -> Unit,
    onToggleTrackedSender: (String) -> Unit,
    onAddTrackedSender: (String, String) -> Unit,
    onRemoveTrackedSender: (String) -> Unit,
    onUndoAutoSaved: (Long) -> Unit,
    onOpenTransaction: (TransactionEntity) -> Unit,
    onViewSourceSms: (Long) -> Unit,
    onOpenInbox: () -> Unit,
    onOpenHistoricalImport: () -> Unit,
    onWipeRawSms: () -> Unit,
    onDeleteMerchantRule: (String) -> Unit = {},
    onDeleteEditRule: (String) -> Unit = {},
    onUpdateEditRule: (SmsEditRule) -> Unit = {},
    onDeleteTransactionsBulk: (Set<Long>) -> Unit = {},
    onDeleteRulesBulk: (Set<String>, Set<String>) -> Unit = { _, _ -> },
    onRescueDroppedSms: (Long) -> Unit = {},
    onRunCatchUpNow: () -> Unit = {},
    onParsePreviewForTester: (suspend (String, String) -> TesterPreviewResult)? = null,
    onSetTemplateEnabled: (Long, Boolean) -> Unit = { _, _ -> },
    onDeleteTemplate: (Long) -> Unit = {},
    onSetNotificationCaptureEnabled: (Boolean) -> Unit = {},
    onToggleNotificationAllowlistPackage: (String) -> Unit = {}
) {
    val colors = XTheme.colors
    val dimens = XTheme.dimens
    val context = LocalContext.current
    val (permStatus, _) = rememberLiveSmsPermissionStatus()
    val notifAccessGranted = remember(state.prefs.smsNotificationCaptureEnabled, permStatus) {
        XTrackNotificationListener.isEnabled(context)
    }
    val allowedPackages = remember(state.prefs.notificationAllowlistPackages) {
        XTrackNotificationListener.allowedPackagesFromCsv(state.prefs.notificationAllowlistPackages)
    }

    var showPermissionSheet by rememberSaveable { mutableStateOf(false) }
    var showAddSenderSheet by rememberSaveable { mutableStateOf(false) }
    var showIgnoredSheet by rememberSaveable { mutableStateOf(false) }
    var showTesterSheet by rememberSaveable { mutableStateOf(false) }
    var showTemplatesSheet by rememberSaveable { mutableStateOf(false) }
    var advancedExpanded by rememberSaveable { mutableStateOf(false) }
    var allowlistExpanded by rememberSaveable { mutableStateOf(false) }
    var editingRule by remember { mutableStateOf<SmsEditRule?>(null) }
    var confirmWipeRaw by rememberSaveable { mutableStateOf(false) }
    var txSelectionMode by rememberSaveable { mutableStateOf(false) }
    var selectedTxIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var confirmBulkDeleteTx by rememberSaveable { mutableStateOf(false) }
    var ruleSelectionMode by rememberSaveable { mutableStateOf(false) }
    var selectedRuleIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selectedMerchantKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    var confirmBulkDeleteRules by rememberSaveable { mutableStateOf(false) }

    BackHandler(onBack = onBack)
    BackHandler(enabled = txSelectionMode || ruleSelectionMode) {
        txSelectionMode = false
        selectedTxIds = emptySet()
        ruleSelectionMode = false
        selectedRuleIds = emptySet()
        selectedMerchantKeys = emptySet()
    }

    val todayStart = remember(state.todayEpochDay) { DateUtils.epochDayToStartMillis(state.todayEpochDay) }
    val todayEnd = remember(todayStart) { todayStart + 86_400_000L - 1L }

    val todayLogs = remember(state.smsRawLogs, todayStart, todayEnd) {
        state.smsRawLogs.filter { it.receivedAt in todayStart..todayEnd }
    }
    val todayApproved = remember(todayLogs) {
        todayLogs.count {
            it.processedStatus == SmsProcessStatus.CONFIRMED ||
                it.processedStatus == SmsProcessStatus.AUTO_SAVED
        }
    }
    val todayNeedsReview = remember(state.inboxItems) {
        state.inboxItems.count { it.smsId != null && it.status in setOf("READY_TO_REVIEW", "UNPARSED") }
    }
    val todayIgnored = remember(todayLogs) {
        todayLogs.count { it.processedStatus == SmsProcessStatus.IGNORED }
    }

    val recentSmsTransactions = remember(state.transactions) {
        state.transactions
            .filter { it.autoSaved || it.source == "SMS" }
            .sortedByDescending { it.createdAt }
    }
    val smsInboxIds = remember(state.inboxItems) {
        state.inboxItems.filter { it.smsId != null }.mapTo(hashSetOf()) { it.id }
    }
    val recentSmsLedgerEntries = remember(state.ledgerEntries, smsInboxIds) {
        state.ledgerEntries
            .filter { it.sourceInboxId != null && it.sourceInboxId in smsInboxIds }
            .sortedByDescending { it.createdAt }
            .take(15)
    }
    val peopleById = remember(state.people) { state.people.associateBy { it.id } }

    val trackedSenders = remember(state.prefs.smsTrackedSendersJson) {
        SmsTrackedSenderCodec.decode(state.prefs.smsTrackedSendersJson)
    }
    val learnedEditRules = remember(state.smsEditRules, state.prefs.smsEditRulesJson) {
        if (state.smsEditRules.isNotEmpty()) state.smsEditRules
        else SmsEditRuleCodec.decode(state.prefs.smsEditRulesJson)
    }
    val unmirroredMerchantMemories = remember(state.merchantMemories, learnedEditRules) {
        val ruleMerIds = learnedEditRules.mapTo(hashSetOf()) { it.id }
        state.merchantMemories.filter { "mer:${it.merchantKey}" !in ruleMerIds }
    }

    LaunchedEffect(recentSmsTransactions) {
        val validIds = recentSmsTransactions.mapTo(hashSetOf()) { it.id }
        val filtered = selectedTxIds.intersect(validIds)
        if (filtered.size != selectedTxIds.size) selectedTxIds = filtered
        if (recentSmsTransactions.isEmpty()) txSelectionMode = false
    }

    LaunchedEffect(learnedEditRules, unmirroredMerchantMemories) {
        val validRuleIds = learnedEditRules.mapTo(hashSetOf()) { it.id }
        val validMerKeys = unmirroredMerchantMemories.mapTo(hashSetOf()) { it.merchantKey }
        selectedRuleIds = selectedRuleIds.intersect(validRuleIds)
        selectedMerchantKeys = selectedMerchantKeys.intersect(validMerKeys)
        if (validRuleIds.isEmpty() && validMerKeys.isEmpty()) ruleSelectionMode = false
    }

    val accountsById = remember(state.accounts) { state.accounts.associateBy { it.id } }
    val categoriesById = remember(state.categories) { state.categories.associateBy { it.id } }
    val allTxSelected = recentSmsTransactions.isNotEmpty() && recentSmsTransactions.all { it.id in selectedTxIds }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(modifier = Modifier.widthIn(max = dimens.maxContentWidth).fillMaxSize()) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (txSelectionMode) {
                    IconButton(
                        onClick = {
                            txSelectionMode = false
                            selectedTxIds = emptySet()
                        },
                        modifier = Modifier.testTag("autocapture_tx_select_close_button")
                    ) {
                        Icon(Icons.Outlined.Close, contentDescription = "Cancel selection", tint = colors.foreground)
                    }
                    Text(
                        text = "${selectedTxIds.size} selected",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.foreground,
                        modifier = Modifier.weight(1f)
                    )
                    XButton(
                        onClick = {
                            selectedTxIds = if (allTxSelected) emptySet()
                            else recentSmsTransactions.mapTo(hashSetOf()) { it.id }
                        },
                        variant = XButtonVariant.Outline,
                        size = XButtonSize.Sm,
                        modifier = Modifier.testTag("autocapture_top_select_all_button")
                    ) {
                        Text(if (allTxSelected) "Deselect all" else "Select all")
                    }
                } else {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("autocapture_back_button")) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = colors.foreground)
                    }
                    Text(
                        text = "Auto Capture (SMS)",
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.foreground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (recentSmsTransactions.isNotEmpty()) {
                        XButton(
                            onClick = {
                                ruleSelectionMode = false
                                selectedRuleIds = emptySet()
                                selectedMerchantKeys = emptySet()
                                txSelectionMode = true
                                selectedTxIds = emptySet()
                            },
                            variant = XButtonVariant.Outline,
                            size = XButtonSize.Sm,
                            modifier = Modifier.testTag("autocapture_top_select_button")
                        ) {
                            Text("Select")
                        }
                    }
                    XButton(
                        onClick = {
                            if (!permStatus.readSms) {
                                showPermissionSheet = true
                            } else {
                                onOpenHistoricalImport()
                            }
                        },
                        variant = XButtonVariant.Outline,
                        size = XButtonSize.Sm,
                        modifier = Modifier.testTag("autocapture_scan_old_top_button")
                    ) {
                        Icon(Icons.Outlined.History, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text("Scan")
                    }
                }
            }
            XSeparator()

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(
                    start = dimens.screenHorizontalPad,
                    end = dimens.screenHorizontalPad,
                    top = dimens.screenTopPad,
                    bottom = 28.dp
                ),
                verticalArrangement = Arrangement.spacedBy(dimens.sectionSpacing)
            ) {
                // Status + Master Toggle card
                item(key = "master_status") {
                    XCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Sms,
                                    contentDescription = null,
                                    tint = if (state.prefs.smsAutoCaptureEnabled && permStatus.allSmsPermissionsGranted) {
                                        colors.primary
                                    } else {
                                        colors.mutedForeground
                                    },
                                    modifier = Modifier.size(22.dp)
                                )
                                Column {
                                    Text(
                                        text = "Auto-track bank & UPI SMS",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = colors.foreground
                                    )
                                    Text(
                                        text = when {
                                            !state.prefs.smsAutoCaptureEnabled -> "Paused · no SMS are being read automatically"
                                            !permStatus.allSmsPermissionsGranted -> "Waiting for SMS permissions"
                                            else -> "Active · SMS drafts go to Inbox for approval (${state.parseTemplates.size} templates)"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.mutedForeground
                                    )
                                }
                            }
                            XSwitch(
                                checked = state.prefs.smsAutoCaptureEnabled,
                                onCheckedChange = { wantEnable ->
                                    if (wantEnable && !permStatus.allSmsPermissionsGranted) {
                                        showPermissionSheet = true
                                    } else {
                                        onSetEnabled(wantEnable)
                                    }
                                },
                                modifier = Modifier.testTag("autocapture_master_switch")
                            )
                        }

                        if (!permStatus.allSmsPermissionsGranted || !permStatus.ignoringBatteryOptimizations) {
                            Spacer(Modifier.height(10.dp))
                            XSeparator()
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.BatterySaver,
                                        contentDescription = null,
                                        tint = colors.warning,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = if (!permStatus.allSmsPermissionsGranted) {
                                            "Grant READ_SMS & RECEIVE_SMS to start"
                                        } else {
                                            "Allow unrestricted battery so capture works when closed"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.foreground
                                    )
                                }
                                XButton(
                                    onClick = {
                                        if (!permStatus.allSmsPermissionsGranted) {
                                            showPermissionSheet = true
                                        } else {
                                            SmsPermissionHelper.requestIgnoreBatteryOptimizations(context)
                                        }
                                    },
                                    variant = XButtonVariant.Outline,
                                    size = XButtonSize.Sm,
                                    modifier = Modifier.testTag("autocapture_fix_perms_button")
                                ) {
                                    Text(if (!permStatus.allSmsPermissionsGranted) "Grant" else "Allow")
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        XSeparator()
                        Spacer(Modifier.height(10.dp))
                        // Optional Notification Capture (UPI / Bank / RCS)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.NotificationsActive,
                                    contentDescription = null,
                                    tint = if (state.prefs.smsNotificationCaptureEnabled && notifAccessGranted) colors.success else colors.mutedForeground,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column {
                                    Text(
                                        text = "UPI & RCS notification capture",
                                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                        color = colors.foreground
                                    )
                                    Text(
                                        text = if (notifAccessGranted) "Access granted · optional backup for GPay/PhonePe/RCS"
                                        else "Optional · catches alerts that bypass SMS",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.mutedForeground
                                    )
                                }
                            }
                            if (!notifAccessGranted) {
                                XButton(
                                    onClick = { XTrackNotificationListener.openSettings(context) },
                                    variant = XButtonVariant.Outline,
                                    size = XButtonSize.Sm,
                                    modifier = Modifier.testTag("autocapture_notif_access_button")
                                ) {
                                    Text("Enable")
                                }
                            } else {
                                XSwitch(
                                    checked = state.prefs.smsNotificationCaptureEnabled,
                                    onCheckedChange = onSetNotificationCaptureEnabled,
                                    modifier = Modifier.testTag("autocapture_notif_capture_switch")
                                )
                            }
                        }
                        if (notifAccessGranted && state.prefs.smsNotificationCaptureEnabled) {
                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clickable { allowlistExpanded = !allowlistExpanded }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "App allowlist (${allowedPackages.size}/${XTrackNotificationListener.ALLOWLIST_APP_LABELS.size} enabled)",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.mutedForeground
                                )
                                Icon(
                                    imageVector = if (allowlistExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                    contentDescription = if (allowlistExpanded) "Hide allowlist" else "Show allowlist",
                                    tint = colors.mutedForeground,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            if (allowlistExpanded) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(top = 4.dp)
                                ) {
                                    XTrackNotificationListener.ALLOWLIST_APP_LABELS.forEach { (pkg, appLabel) ->
                                        XChip(
                                            label = appLabel,
                                            selected = pkg in allowedPackages,
                                            onClick = { onToggleNotificationAllowlistPackage(pkg) },
                                            modifier = Modifier.testTag("notif_allowlist_${pkg.substringAfterLast('.')}")
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Today's summary counts
                item(key = "today_counts") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CountStatBox(
                            label = "In Inbox",
                            value = todayNeedsReview.toString(),
                            highlightColor = if (todayNeedsReview > 0) colors.primary else colors.foreground,
                            modifier = Modifier.weight(1f).clickable(onClick = onOpenInbox)
                        )
                        CountStatBox(
                            label = "Approved today",
                            value = todayApproved.toString(),
                            highlightColor = colors.success,
                            modifier = Modifier.weight(1f)
                        )
                        CountStatBox(
                            label = "Ignored",
                            value = maxOf(todayIgnored, state.ignoredSmsLogs.size).toString(),
                            highlightColor = colors.mutedForeground,
                            modifier = Modifier
                                .weight(1f)
                                .clickable { showIgnoredSheet = true }
                                .testTag("autocapture_ignored_stat_box")
                        )
                    }
                }

                // Collapsible Advanced & Diagnostics (keeps main Auto Capture calm for daily use)
                item(key = "tools_row") {
                    XCard(contentPadding = 12.dp) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clickable { advancedExpanded = !advancedExpanded }
                                .testTag("autocapture_advanced_toggle"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Advanced & Diagnostics",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = colors.foreground
                                )
                                Text(
                                    text = "${state.ignoredSmsLogs.size} ignored · ${state.parseTemplates.size} templates · SMS tester",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.mutedForeground
                                )
                            }
                            Icon(
                                imageVector = if (advancedExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                contentDescription = if (advancedExpanded) "Collapse advanced tools" else "Expand advanced tools",
                                tint = colors.mutedForeground
                            )
                        }
                        if (advancedExpanded) {
                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                XButton(
                                    onClick = { showIgnoredSheet = true },
                                    variant = XButtonVariant.Outline,
                                    size = XButtonSize.Sm,
                                    modifier = Modifier.weight(1f).testTag("autocapture_tools_ignored")
                                ) {
                                    Text("Ignored (${state.ignoredSmsLogs.size})", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                if (onParsePreviewForTester != null) {
                                    XButton(
                                        onClick = { showTesterSheet = true },
                                        variant = XButtonVariant.Outline,
                                        size = XButtonSize.Sm,
                                        modifier = Modifier.weight(1f).testTag("autocapture_tools_tester")
                                    ) {
                                        Icon(Icons.Outlined.BugReport, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Text("Tester", maxLines = 1)
                                    }
                                }
                                XButton(
                                    onClick = { showTemplatesSheet = true },
                                    variant = XButtonVariant.Outline,
                                    size = XButtonSize.Sm,
                                    modifier = Modifier.weight(1f).testTag("autocapture_tools_templates")
                                ) {
                                    Icon(Icons.Outlined.Rule, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Text("Templates", maxLines = 1)
                                }
                            }
                        }
                    }
                }

                // Approval & Edit Learning + Historical Scan Actions
                item(key = "threshold_and_scan") {
                    XCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    text = "Approval & edit learning",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = colors.foreground
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "All captured SMS go to Inbox for your approval. Any edit (type, payee, category, account) is remembered for future messages of that kind.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.mutedForeground
                                )
                            }
                            XBadge(text = "Inbox-first", variant = XBadgeVariant.Success)
                        }
                        if (todayNeedsReview > 0) {
                            Spacer(Modifier.height(10.dp))
                            XButton(
                                onClick = onOpenInbox,
                                modifier = Modifier.fillMaxWidth().testTag("autocapture_open_inbox_button")
                            ) {
                                Text("Open Inbox ($todayNeedsReview awaiting approval)")
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        XSeparator()
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            XButton(
                                onClick = {
                                    if (!permStatus.readSms) showPermissionSheet = true
                                    else onOpenHistoricalImport()
                                },
                                variant = XButtonVariant.Outline,
                                modifier = Modifier.weight(1.3f).testTag("autocapture_scan_old_sms_button")
                            ) {
                                Icon(Icons.Outlined.History, contentDescription = null, modifier = Modifier.size(18.dp))
                                Text("Scan old SMS", maxLines = 1)
                            }
                            XButton(
                                onClick = {
                                    if (!permStatus.readSms) showPermissionSheet = true
                                    else onRunCatchUpNow()
                                },
                                variant = XButtonVariant.Outline,
                                modifier = Modifier.weight(1f).testTag("autocapture_catch_up_button")
                            ) {
                                Icon(Icons.Outlined.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                                Text("Catch up", maxLines = 1)
                            }
                        }
                        if (state.prefs.smsLastScanSummary.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Last scan: ${state.prefs.smsLastScanSummary}",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.mutedForeground
                            )
                        }
                    }
                }

                // Approved SMS transactions list with Select / Select all, Undo & Source SMS viewer
                item(key = "recent_auto_header") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Approved SMS transactions (${recentSmsTransactions.size})",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.foreground
                            )
                        }
                        if (recentSmsTransactions.isNotEmpty()) {
                            if (txSelectionMode) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    XButton(
                                        onClick = {
                                            selectedTxIds = if (allTxSelected) emptySet()
                                            else recentSmsTransactions.mapTo(hashSetOf()) { it.id }
                                        },
                                        variant = XButtonVariant.Outline,
                                        size = XButtonSize.Sm,
                                        modifier = Modifier.testTag("autocapture_tx_select_all_button")
                                    ) {
                                        Text(if (allTxSelected) "Deselect" else "Select all")
                                    }
                                    XButton(
                                        onClick = {
                                            txSelectionMode = false
                                            selectedTxIds = emptySet()
                                        },
                                        variant = XButtonVariant.Secondary,
                                        size = XButtonSize.Sm
                                    ) {
                                        Text("Done")
                                    }
                                }
                            } else {
                                XButton(
                                    onClick = {
                                        ruleSelectionMode = false
                                        selectedRuleIds = emptySet()
                                        selectedMerchantKeys = emptySet()
                                        txSelectionMode = true
                                        selectedTxIds = emptySet()
                                    },
                                    variant = XButtonVariant.Outline,
                                    size = XButtonSize.Sm,
                                    modifier = Modifier.testTag("autocapture_tx_select_button")
                                ) {
                                    Text("Select")
                                }
                            }
                        }
                    }
                }

                if (recentSmsTransactions.isEmpty()) {
                    item(key = "recent_auto_empty") {
                        XCard {
                            Text(
                                text = "No approved SMS transactions yet. Captured bank & UPI alerts land in Inbox for your review and 1-tap approval.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.mutedForeground
                            )
                        }
                    }
                } else {
                    items(recentSmsTransactions, key = { "auto_tx_${it.id}" }) { tx ->
                        val cat = categoriesById[tx.categoryId]
                        val acc = accountsById[tx.accountId]
                        val isSelected = tx.id in selectedTxIds
                        val cardShape = RoundedCornerShape(dimens.cardRadius)
                        val toggleTx = {
                            selectedTxIds = if (tx.id in selectedTxIds) selectedTxIds - tx.id else selectedTxIds + tx.id
                        }
                        XCard(
                            onClick = null,
                            contentPadding = 12.dp,
                            modifier = Modifier
                                .animateItem()
                                .fillMaxWidth()
                                .clip(cardShape)
                                .then(
                                    if (txSelectionMode && isSelected) {
                                        Modifier.border(1.5.dp, colors.primary, cardShape)
                                    } else Modifier
                                )
                                .combinedClickable(
                                    onClick = {
                                        if (txSelectionMode) toggleTx() else onOpenTransaction(tx)
                                    },
                                    onLongClick = {
                                        ruleSelectionMode = false
                                        selectedRuleIds = emptySet()
                                        selectedMerchantKeys = emptySet()
                                        txSelectionMode = true
                                        selectedTxIds = selectedTxIds + tx.id
                                    }
                                )
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (txSelectionMode) {
                                    XCheckbox(
                                        checked = isSelected,
                                        onCheckedChange = { toggleTx() },
                                        contentDescription = "Select SMS transaction",
                                        modifier = Modifier.testTag("autocapture_tx_checkbox_${tx.id}")
                                    )
                                }
                                Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = tx.payee ?: tx.note ?: cat?.name ?: "SMS transaction",
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = colors.foreground,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (tx.autoSaved) {
                                            XBadge(text = "Auto", variant = XBadgeVariant.Success)
                                        }
                                        if (tx.source == "SMS") {
                                            XBadge(text = "${tx.confidence}%", variant = XBadgeVariant.Outline)
                                        }
                                    }
                                    val sub = listOfNotNull(
                                        DateUtils.formatRelativeDay(tx.dateEpochDay, state.todayEpochDay),
                                        acc?.name,
                                        cat?.name
                                    ).joinToString(" · ")
                                    Text(
                                        text = sub,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.mutedForeground,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                AmountDirectionText(
                                    amountPaise = tx.amountPaise,
                                    direction = if (tx.type == "INCOME") AmountDirection.RECEIVED else AmountDirection.SPENT,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    iconSize = 14.dp,
                                    showZeroNeutral = false
                                )
                            }
                            if (!txSelectionMode) {
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (tx.smsId != null) {
                                        XButton(
                                            onClick = { onViewSourceSms(tx.smsId) },
                                            variant = XButtonVariant.Outline,
                                            size = XButtonSize.Sm,
                                            modifier = Modifier.weight(1f).testTag("autocapture_view_sms_${tx.id}")
                                        ) {
                                            Icon(Icons.Outlined.Visibility, contentDescription = null, modifier = Modifier.size(15.dp))
                                            Text("Source SMS")
                                        }
                                    }
                                    XButton(
                                        onClick = { onUndoAutoSaved(tx.id) },
                                        variant = XButtonVariant.Outline,
                                        size = XButtonSize.Sm,
                                        modifier = Modifier.weight(1f).testTag("autocapture_undo_tx_${tx.id}")
                                    ) {
                                        Icon(Icons.AutoMirrored.Outlined.Undo, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Text("Undo")
                                    }
                                }
                            }
                        }
                    }
                }

                if (recentSmsLedgerEntries.isNotEmpty()) {
                    item(key = "recent_sms_ledger_card") {
                        XCard {
                            Text(
                                text = "SMS ledger entries (${recentSmsLedgerEntries.size})",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.foreground
                            )
                            Spacer(Modifier.height(6.dp))
                            recentSmsLedgerEntries.forEachIndexed { idx, le ->
                                if (idx > 0) XSeparator()
                                val person = peopleById[le.personId]
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                        Text(
                                            text = "${person?.name ?: "Person"} · ${le.kind.replace("_", " ")}",
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                            color = colors.foreground,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = DateUtils.formatRelativeDay(le.dateEpochDay, state.todayEpochDay),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.mutedForeground
                                        )
                                    }
                                    AmountDirectionText(
                                        amountPaise = le.amountPaise,
                                        direction = if (le.kind == "BORROW" || le.kind == "REPAY_RECEIVED") AmountDirection.RECEIVED else AmountDirection.SPENT,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        iconSize = 13.dp,
                                        showZeroNeutral = false
                                    )
                                }
                            }
                        }
                    }
                }

                // Tracked Senders card (auto-detected & editable)
                item(key = "tracked_senders_card") {
                    XCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Tracked senders (${trackedSenders.size})",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = colors.foreground
                                )
                                Text(
                                    text = "Auto-detected from bank/UPI SMS. Toggle off to mute a sender.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.mutedForeground
                                )
                            }
                            XButton(
                                onClick = { showAddSenderSheet = true },
                                variant = XButtonVariant.Outline,
                                size = XButtonSize.Sm,
                                modifier = Modifier.testTag("autocapture_add_sender_button")
                            ) {
                                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text("Add")
                            }
                        }
                        if (trackedSenders.isNotEmpty()) {
                            Spacer(Modifier.height(10.dp))
                            trackedSenders.forEachIndexed { idx, rule ->
                                if (idx > 0) XSeparator()
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                        Text(
                                            text = rule.displayName,
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                            color = colors.foreground
                                        )
                                        Text(
                                            text = rule.pattern,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.mutedForeground
                                        )
                                    }
                                    XSwitch(
                                        checked = rule.enabled,
                                        onCheckedChange = { onToggleTrackedSender(rule.pattern) }
                                    )
                                    IconButton(
                                        onClick = { onRemoveTrackedSender(rule.pattern) },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.DeleteOutline,
                                            contentDescription = "Remove ${rule.pattern}",
                                            tint = colors.mutedForeground,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Learned merchant, account & edit rules card
                val totalLearnedCount = learnedEditRules.size + unmirroredMerchantMemories.size
                if (totalLearnedCount > 0) {
                    item(key = "learned_merchants_card") {
                        var expanded by remember { mutableStateOf(false) }
                        val allRulesSelected = totalLearnedCount > 0 &&
                            learnedEditRules.all { it.id in selectedRuleIds } &&
                            unmirroredMerchantMemories.all { it.merchantKey in selectedMerchantKeys }
                        val selectedRulesCount = selectedRuleIds.size + selectedMerchantKeys.size

                        XCard {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clickable { expanded = !expanded },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Smart Rules ($totalLearnedCount)",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = colors.foreground
                                    )
                                    Text(
                                        text = if (expanded) "Tap to collapse" else "Unified rules · e.g. When I see Swiggy → Food · HDFC",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.mutedForeground
                                    )
                                }
                                XBadge(text = if (expanded) "Hide" else "Show", variant = XBadgeVariant.Outline)
                            }
                            if (expanded) {
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (ruleSelectionMode) {
                                        XButton(
                                            onClick = {
                                                if (allRulesSelected) {
                                                    selectedRuleIds = emptySet()
                                                    selectedMerchantKeys = emptySet()
                                                } else {
                                                    selectedRuleIds = learnedEditRules.mapTo(hashSetOf()) { it.id }
                                                    selectedMerchantKeys = unmirroredMerchantMemories.mapTo(hashSetOf()) { it.merchantKey }
                                                }
                                            },
                                            variant = XButtonVariant.Outline,
                                            size = XButtonSize.Sm,
                                            modifier = Modifier.testTag("autocapture_rules_select_all_button")
                                        ) {
                                            Text(if (allRulesSelected) "Deselect all" else "Select all")
                                        }
                                        XButton(
                                            onClick = { confirmBulkDeleteRules = true },
                                            enabled = selectedRulesCount > 0,
                                            variant = XButtonVariant.Destructive,
                                            size = XButtonSize.Sm,
                                            modifier = Modifier.testTag("autocapture_rules_bulk_delete_button")
                                        ) {
                                            Text("Delete ($selectedRulesCount)")
                                        }
                                        Spacer(Modifier.weight(1f))
                                        XButton(
                                            onClick = {
                                                ruleSelectionMode = false
                                                selectedRuleIds = emptySet()
                                                selectedMerchantKeys = emptySet()
                                            },
                                            variant = XButtonVariant.Secondary,
                                            size = XButtonSize.Sm
                                        ) {
                                            Text("Done")
                                        }
                                    } else {
                                        XButton(
                                            onClick = {
                                                txSelectionMode = false
                                                selectedTxIds = emptySet()
                                                ruleSelectionMode = true
                                                selectedRuleIds = emptySet()
                                                selectedMerchantKeys = emptySet()
                                            },
                                            variant = XButtonVariant.Outline,
                                            size = XButtonSize.Sm,
                                            modifier = Modifier.testTag("autocapture_rules_select_button")
                                        ) {
                                            Text("Select rules")
                                        }
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                XSeparator()

                                learnedEditRules.forEachIndexed { idx, rule ->
                                    if (idx > 0) XSeparator()
                                    val titleLabel = rule.preferredAccountName?.takeIf { rule.kind == SmsEditRuleKind.ACCOUNT }
                                        ?: rule.preferredPayee
                                        ?: rule.preferredPersonName
                                        ?: rule.preferredCategoryName
                                        ?: rule.targetCommandType
                                    val detailParts = buildString {
                                        append("When I see ")
                                        append(
                                            when (rule.kind) {
                                                SmsEditRuleKind.ACCOUNT -> rule.sourceAccountLast4?.let { "••$it" } ?: titleLabel
                                                else -> titleLabel
                                            }
                                        )
                                        append(" → ")
                                        append(
                                            listOfNotNull(
                                                rule.preferredCategoryName ?: rule.targetCommandType.lowercase().replaceFirstChar { it.uppercase() },
                                                rule.preferredAccountName
                                            ).joinToString(" · ")
                                        )
                                    }
                                    val ruleSelected = rule.id in selectedRuleIds
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = 48.dp)
                                            .then(
                                                if (ruleSelectionMode) {
                                                    Modifier.clickable {
                                                        selectedRuleIds = if (ruleSelected) selectedRuleIds - rule.id else selectedRuleIds + rule.id
                                                    }
                                                } else Modifier
                                            )
                                            .padding(vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        if (ruleSelectionMode) {
                                            XCheckbox(
                                                checked = ruleSelected,
                                                onCheckedChange = {
                                                    selectedRuleIds = if (ruleSelected) selectedRuleIds - rule.id else selectedRuleIds + rule.id
                                                },
                                                contentDescription = "Select $titleLabel rule"
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                                            Text(
                                                text = titleLabel,
                                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                                color = colors.foreground,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = detailParts,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = colors.mutedForeground,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            rule.sampleSnippet?.takeIf { it.isNotBlank() }?.let { snip ->
                                                Text(
                                                    text = snip,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = colors.mutedForeground.copy(alpha = 0.78f),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        if (!ruleSelectionMode) {
                                            IconButton(
                                                onClick = { editingRule = rule },
                                                modifier = Modifier.size(48.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.Edit,
                                                    contentDescription = "Edit $titleLabel rule",
                                                    tint = colors.mutedForeground,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                            IconButton(
                                                onClick = { onDeleteEditRule(rule.id) },
                                                modifier = Modifier.size(48.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.DeleteOutline,
                                                    contentDescription = "Remove $titleLabel edit rule",
                                                    tint = colors.mutedForeground,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                                unmirroredMerchantMemories.forEachIndexed { idx, mem ->
                                    if (learnedEditRules.isNotEmpty() || idx > 0) XSeparator()
                                    val memSelected = mem.merchantKey in selectedMerchantKeys
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = 48.dp)
                                            .then(
                                                if (ruleSelectionMode) {
                                                    Modifier.clickable {
                                                        selectedMerchantKeys = if (memSelected) selectedMerchantKeys - mem.merchantKey else selectedMerchantKeys + mem.merchantKey
                                                    }
                                                } else Modifier
                                            )
                                            .padding(vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        if (ruleSelectionMode) {
                                            XCheckbox(
                                                checked = memSelected,
                                                onCheckedChange = {
                                                    selectedMerchantKeys = if (memSelected) selectedMerchantKeys - mem.merchantKey else selectedMerchantKeys + mem.merchantKey
                                                },
                                                contentDescription = "Select ${mem.displayName} rule"
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                                            Text(
                                                text = mem.displayName,
                                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                                color = colors.foreground
                                            )
                                            Text(
                                                text = "${mem.category} · ${mem.type}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = colors.mutedForeground
                                            )
                                        }
                                        if (!ruleSelectionMode) {
                                            IconButton(
                                                onClick = { onDeleteMerchantRule(mem.merchantKey) },
                                                modifier = Modifier.size(48.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.DeleteOutline,
                                                    contentDescription = "Remove ${mem.displayName} rule",
                                                    tint = colors.mutedForeground,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Clear raw SMS logs (privacy maintenance — preserves transactions)
                item(key = "wipe_raw_sms_card") {
                    XCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    text = "Raw SMS log history",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = colors.foreground
                                )
                                Text(
                                    text = "${state.smsRawLogs.size} raw SMS cached locally · Transactions remain untouched",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.mutedForeground
                                )
                            }
                            XButton(
                                onClick = { confirmWipeRaw = true },
                                enabled = state.smsRawLogs.isNotEmpty(),
                                variant = XButtonVariant.Outline,
                                size = XButtonSize.Sm,
                                modifier = Modifier.testTag("autocapture_wipe_raw_button")
                            ) {
                                Text("Clear")
                            }
                        }
                    }
                }
            }

            if (txSelectionMode) {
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
                                txSelectionMode = false
                                selectedTxIds = emptySet()
                            },
                            variant = XButtonVariant.Outline,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Cancel")
                        }
                        XButton(
                            onClick = { confirmBulkDeleteTx = true },
                            enabled = selectedTxIds.isNotEmpty(),
                            variant = XButtonVariant.Destructive,
                            modifier = Modifier.weight(1.4f).testTag("autocapture_tx_bulk_delete_button")
                        ) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("Delete (${selectedTxIds.size})")
                        }
                    }
                }
            }
        }
    }

    if (showPermissionSheet) {
        SmsPermissionOnboardingSheet(
            onEnabledAndContinue = {
                showPermissionSheet = false
                onSetEnabled(true)
            },
            onDismiss = { showPermissionSheet = false }
        )
    }

    if (showAddSenderSheet) {
        var patDraft by remember { mutableStateOf("") }
        var labelDraft by remember { mutableStateOf("") }
        XSheet(
            onDismiss = { showAddSenderSheet = false },
            title = "Add tracked sender",
            subtitle = "Enter the SMS sender code (e.g. HDFCBK, UBOI, SBIINB).",
            scrollable = true
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                XInput(
                    value = patDraft,
                    onValueChange = { patDraft = it.uppercase() },
                    label = "Sender code",
                    placeholder = "e.g. HDFCBK",
                    modifier = Modifier.testTag("autocapture_add_sender_pattern_input")
                )
                XInput(
                    value = labelDraft,
                    onValueChange = { labelDraft = it },
                    label = "Bank / App label (optional)",
                    placeholder = "e.g. HDFC Bank",
                    modifier = Modifier.testTag("autocapture_add_sender_label_input")
                )
                XButton(
                    onClick = {
                        if (patDraft.isNotBlank()) {
                            onAddTrackedSender(patDraft, labelDraft)
                            showAddSenderSheet = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth().testTag("autocapture_add_sender_save_button")
                ) {
                    Text("Save sender")
                }
            }
        }
    }

    if (confirmWipeRaw) {
        XDialog(
            title = "Clear raw SMS logs?",
            description = "Deletes cached SMS text from xTrack. Your saved transactions, accounts, and learned merchant rules are NOT deleted.",
            confirmLabel = "Clear logs",
            destructive = true,
            onConfirm = {
                confirmWipeRaw = false
                onWipeRawSms()
            },
            onDismiss = { confirmWipeRaw = false }
        )
    }

    if (confirmBulkDeleteTx && selectedTxIds.isNotEmpty()) {
        val count = selectedTxIds.size
        XDialog(
            title = if (count == 1) "Delete 1 SMS transaction?" else "Delete $count SMS transactions?",
            description = "Deletes these saved SMS transactions and updates account balances. You can tap Undo right after deleting.",
            confirmLabel = "Delete ($count)",
            destructive = true,
            onConfirm = {
                val ids = selectedTxIds
                confirmBulkDeleteTx = false
                txSelectionMode = false
                selectedTxIds = emptySet()
                onDeleteTransactionsBulk(ids)
            },
            onDismiss = { confirmBulkDeleteTx = false }
        )
    }

    if (confirmBulkDeleteRules && (selectedRuleIds.isNotEmpty() || selectedMerchantKeys.isNotEmpty())) {
        val total = selectedRuleIds.size + selectedMerchantKeys.size
        XDialog(
            title = if (total == 1) "Delete 1 learned rule?" else "Delete $total learned rules?",
            description = "Future SMS will no longer auto-apply these category, payee, or account rules.",
            confirmLabel = "Delete ($total)",
            destructive = true,
            onConfirm = {
                val rIds = selectedRuleIds
                val mKeys = selectedMerchantKeys
                confirmBulkDeleteRules = false
                ruleSelectionMode = false
                selectedRuleIds = emptySet()
                selectedMerchantKeys = emptySet()
                onDeleteRulesBulk(rIds, mKeys)
            },
            onDismiss = { confirmBulkDeleteRules = false }
        )
    }

    if (showIgnoredSheet) {
        IgnoredSmsSheet(
            ignoredLogs = state.ignoredSmsLogs,
            onRescue = { smsId -> onRescueDroppedSms(smsId) },
            onDismiss = { showIgnoredSheet = false }
        )
    }

    if (showTesterSheet && onParsePreviewForTester != null) {
        SmsTesterSheet(
            onTest = onParsePreviewForTester,
            onDismiss = { showTesterSheet = false }
        )
    }

    if (showTemplatesSheet) {
        TemplateManagerSheet(
            templates = state.parseTemplates,
            onToggleEnabled = onSetTemplateEnabled,
            onDelete = onDeleteTemplate,
            onDismiss = { showTemplatesSheet = false }
        )
    }

    editingRule?.let { rule ->
        EditSmsRuleDialog(
            rule = rule,
            accounts = state.activeAccounts,
            categories = state.categories,
            onSave = { updated ->
                onUpdateEditRule(updated)
                editingRule = null
            },
            onDismiss = { editingRule = null }
        )
    }
}

@Composable
private fun CountStatBox(
    label: String,
    value: String,
    highlightColor: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    val colors = XTheme.colors
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(colors.card)
            .border(1.dp, colors.border, shape)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold).merge(TabularNumberStyle),
            color = highlightColor
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = colors.mutedForeground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SourceSmsViewerSheet(
    sms: SmsRawEntity,
    onDismiss: () -> Unit
) {
    val colors = XTheme.colors
    XSheet(
        onDismiss = onDismiss,
        title = "Source SMS · ${sms.sender}",
        subtitle = DateUtils.formatDateTimeMillis(sms.receivedAt),
        scrollable = true
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                XBadge(text = sms.processedStatus, variant = XBadgeVariant.Secondary)
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.muted.copy(alpha = 0.55f))
                    .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                    .padding(12.dp)
            ) {
                Text(
                    text = sms.body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.foreground
                )
            }
            XButton(
                onClick = onDismiss,
                variant = XButtonVariant.Outline,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Close")
            }
        }
    }
}
