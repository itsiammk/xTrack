package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ai.CommandType
import com.example.data.local.AccountEntity
import com.example.data.local.CategoryEntity
import com.example.data.local.ParseTemplateEntity
import com.example.data.local.SmsRawEntity
import com.example.domain.sms.SmsEditRule
import com.example.domain.sms.SmsEditRuleKind
import com.example.domain.sms.TesterPreviewResult
import com.example.domain.util.DateUtils
import com.example.domain.util.MoneyUtils
import com.example.ui.components.XBadge
import com.example.ui.components.XBadgeVariant
import com.example.ui.components.XButton
import com.example.ui.components.XButtonSize
import com.example.ui.components.XButtonVariant
import com.example.ui.components.XInput
import com.example.ui.components.XSeparator
import com.example.ui.components.XSheet
import com.example.ui.components.XSwitch
import com.example.ui.theme.XTheme
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IgnoredSmsSheet(
    ignoredLogs: List<SmsRawEntity>,
    onRescue: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = XTheme.colors
    XSheet(
        onDismiss = onDismiss,
        title = "Ignored SMS (${ignoredLogs.size})",
        subtitle = "Messages skipped by the on-device filter. Rescue any valid alert to send it to Inbox."
    ) {
        if (ignoredLogs.isEmpty()) {
            Text(
                text = "No ignored SMS recorded yet.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.mutedForeground
            )
            Spacer(Modifier.height(12.dp))
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ignoredLogs.forEachIndexed { idx, sms ->
                    if (idx > 0) XSeparator()
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = sms.sender,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.foreground
                            )
                            Text(
                                text = DateUtils.formatDateTimeMillis(sms.receivedAt),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.mutedForeground
                            )
                        }
                        if (!sms.dropReason.isNullOrBlank()) {
                            XBadge(text = sms.dropReason, variant = XBadgeVariant.Warning)
                        }
                        Text(
                            text = sms.body,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.mutedForeground,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            XButton(
                                onClick = { onRescue(sms.id) },
                                variant = XButtonVariant.Outline,
                                size = XButtonSize.Sm,
                                modifier = Modifier.testTag("ignored_sms_rescue_${sms.id}")
                            ) {
                                Icon(Icons.Outlined.RestoreFromTrash, contentDescription = null, modifier = Modifier.size(15.dp))
                                Text("Rescue to Inbox")
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        XButton(
            onClick = onDismiss,
            variant = XButtonVariant.Outline,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Close")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmsTesterSheet(
    onTest: suspend (String, String) -> TesterPreviewResult,
    onDismiss: () -> Unit
) {
    val colors = XTheme.colors
    val scope = rememberCoroutineScope()
    var sender by remember { mutableStateOf("VM-HDFCBK") }
    var body by remember { mutableStateOf("") }
    var isRunning by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<TesterPreviewResult?>(null) }

    XSheet(
        onDismiss = onDismiss,
        title = "Test / Paste SMS",
        subtitle = "Runs the local filter, PII scrubber, regex engine, and learned rules without saving anything.",
        scrollable = true
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            XInput(
                value = sender,
                onValueChange = { sender = it.uppercase() },
                label = "Sender ID",
                placeholder = "e.g. VM-HDFCBK",
                modifier = Modifier.testTag("sms_tester_sender_input")
            )
            XInput(
                value = body,
                onValueChange = { body = it },
                label = "SMS body",
                placeholder = "Paste a bank or UPI SMS here…",
                singleLine = false,
                modifier = Modifier.testTag("sms_tester_body_input")
            )
            XButton(
                onClick = {
                    if (body.isNotBlank()) {
                        isRunning = true
                        scope.launch {
                            try {
                                result = onTest(sender.trim(), body.trim())
                            } finally {
                                isRunning = false
                            }
                        }
                    }
                },
                enabled = body.isNotBlank() && !isRunning,
                modifier = Modifier.fillMaxWidth().testTag("sms_tester_run_button")
            ) {
                Icon(Icons.Outlined.BugReport, contentDescription = null, modifier = Modifier.size(16.dp))
                Text(if (isRunning) "Testing…" else "Run parser test")
            }

            result?.let { r ->
                XSeparator()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.muted.copy(alpha = 0.55f))
                        .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        XBadge(
                            text = if (r.filterPassed) "Filter: KEEP" else "Filter: DROP",
                            variant = if (r.filterPassed) XBadgeVariant.Success else XBadgeVariant.Destructive
                        )
                        XBadge(text = r.parseSource, variant = XBadgeVariant.Secondary)
                        XBadge(text = r.commandType, variant = XBadgeVariant.Outline)
                    }
                    Text(
                        text = r.filterReason,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.mutedForeground
                    )
                    r.parsed?.let { p ->
                        Text(
                            text = "${p.direction} · ${MoneyUtils.formatInr(p.amountPaise)} · ${p.mode}",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.foreground
                        )
                        val detail = listOfNotNull(
                            p.merchantRaw?.let { "Merchant: $it" },
                            p.accountLast4?.let { "A/c ••$it" },
                            p.upiRef?.let { "Ref: $it" }
                        ).joinToString(" · ")
                        if (detail.isNotBlank()) {
                            Text(
                                text = detail,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.foreground
                            )
                        }
                    }
                    r.ccBillDue?.let { due ->
                        Text(
                            text = "CC Bill Due: ${MoneyUtils.formatInr(due.totalDuePaise)}" +
                                (due.dueEpochDay?.let { " · Due ${DateUtils.formatShortDate(it)}" }.orEmpty()),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.warning
                        )
                    }
                    val matchLine = listOfNotNull(
                        r.matchedAccountName?.let { "Account: $it" }
                            ?: if (r.isUnknownAccount) "Account: Unknown" else null,
                        r.matchedCategoryName?.let { "Category: $it" },
                        r.appliedRuleLabel?.let { "Rule: $it" }
                    ).joinToString(" · ")
                    if (matchLine.isNotBlank()) {
                        Text(
                            text = matchLine,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.foreground
                        )
                    }
                    if (r.redactedForAi.isNotBlank()) {
                        Text(
                            text = "PII-scrubbed AI preview:",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.mutedForeground
                        )
                        Text(
                            text = r.redactedForAi,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = colors.mutedForeground
                        )
                    }
                    if (r.bodySignature.isNotBlank()) {
                        Text(
                            text = "Body sig: ${r.bodySignature}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = colors.mutedForeground.copy(alpha = 0.85f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TemplateManagerSheet(
    templates: List<ParseTemplateEntity>,
    onToggleEnabled: (Long, Boolean) -> Unit,
    onDelete: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = XTheme.colors
    XSheet(
        onDismiss = onDismiss,
        title = "SMS Templates (${templates.size})",
        subtitle = "Monitor hit/miss health, disable noisy templates, or delete learned templates."
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 420.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (templates.isEmpty()) {
                Text(
                    text = "No templates loaded yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.mutedForeground
                )
            } else {
                templates.forEachIndexed { idx, tpl ->
                    if (idx > 0) XSeparator()
                    val total = tpl.hitCount + tpl.missCount
                    val quarantined = !tpl.isEnabled && tpl.missCount >= 3
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = tpl.templateKey ?: tpl.senderPattern.ifBlank { "Template #${tpl.id}" },
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = colors.foreground,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                XBadge(text = tpl.createdBy, variant = XBadgeVariant.Outline)
                                if (quarantined) {
                                    XBadge(text = "Quarantined", variant = XBadgeVariant.Destructive)
                                }
                            }
                            Text(
                                text = "Hits: ${tpl.hitCount} · Misses: ${tpl.missCount}" +
                                    (if (total > 0) " · ${((tpl.hitCount * 100) / total)}% acc" else "") +
                                    " · v${tpl.version}",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.mutedForeground
                            )
                        }
                        XSwitch(
                            checked = tpl.isEnabled,
                            onCheckedChange = { onToggleEnabled(tpl.id, it) }
                        )
                        IconButton(
                            onClick = { onDelete(tpl.id) },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = "Delete template",
                                tint = colors.mutedForeground,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        XButton(
            onClick = onDismiss,
            variant = XButtonVariant.Outline,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Close")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditSmsRuleDialog(
    rule: SmsEditRule,
    accounts: List<AccountEntity>,
    categories: List<CategoryEntity>,
    onSave: (SmsEditRule) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = XTheme.colors
    var commandType by remember(rule.id) { mutableStateOf(rule.targetCommandType) }
    var payee by remember(rule.id) { mutableStateOf(rule.preferredPayee.orEmpty()) }
    var categoryName by remember(rule.id) { mutableStateOf(rule.preferredCategoryName.orEmpty()) }
    var selectedAccountId by remember(rule.id) { mutableStateOf(rule.preferredAccountId) }

    val typeChoices = listOf(
        CommandType.EXPENSE,
        CommandType.INCOME,
        CommandType.TRANSFER,
        CommandType.LEND,
        CommandType.BORROW
    )

    XSheet(
        onDismiss = onDismiss,
        title = "Edit learned rule",
        subtitle = when (rule.kind) {
            SmsEditRuleKind.ACCOUNT -> "Matches ${rule.sourceAccountLast4?.let { "••$it" } ?: "message body pattern"}"
            SmsEditRuleKind.MESSAGE -> "Matches message wording pattern"
            else -> "Matches merchant pattern"
        },
        scrollable = true
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (rule.kind != SmsEditRuleKind.ACCOUNT) {
                Text(
                    text = "Entry type",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.mutedForeground
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    typeChoices.forEach { t ->
                        XButton(
                            onClick = { commandType = t },
                            variant = if (commandType == t) XButtonVariant.Default else XButtonVariant.Outline,
                            size = XButtonSize.Sm
                        ) {
                            Text(t.replace("_", " "))
                        }
                    }
                }
                XInput(
                    value = payee,
                    onValueChange = { payee = it },
                    label = "Preferred payee / label",
                    placeholder = "Leave blank to keep parsed payee"
                )
                XInput(
                    value = categoryName,
                    onValueChange = { categoryName = it },
                    label = "Preferred category",
                    placeholder = "e.g. Food, Travel, Bills"
                )
                if (categories.isNotEmpty()) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        categories.take(10).forEach { cat ->
                            XButton(
                                onClick = { categoryName = cat.name },
                                variant = if (categoryName.equals(cat.name, true)) XButtonVariant.Secondary else XButtonVariant.Outline,
                                size = XButtonSize.Sm
                            ) {
                                Text(cat.name)
                            }
                        }
                    }
                }
            }
            if (accounts.isNotEmpty()) {
                Text(
                    text = "Assigned account",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.mutedForeground
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    accounts.forEach { acc ->
                        XButton(
                            onClick = { selectedAccountId = acc.id },
                            variant = if (selectedAccountId == acc.id) XButtonVariant.Default else XButtonVariant.Outline,
                            size = XButtonSize.Sm
                        ) {
                            Text(acc.name)
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                XButton(
                    onClick = onDismiss,
                    variant = XButtonVariant.Outline,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Cancel")
                }
                XButton(
                    onClick = {
                        val accObj = accounts.firstOrNull { it.id == selectedAccountId }
                        onSave(
                            rule.copy(
                                targetCommandType = commandType,
                                preferredPayee = payee.trim().ifBlank { null },
                                preferredCategoryName = categoryName.trim().ifBlank { null },
                                preferredAccountId = accObj?.id ?: selectedAccountId,
                                preferredAccountName = accObj?.name ?: rule.preferredAccountName,
                                updatedAtMillis = System.currentTimeMillis()
                            )
                        )
                    },
                    modifier = Modifier.weight(1f).testTag("edit_sms_rule_save_button")
                ) {
                    Text("Save rule")
                }
            }
        }
    }
}
