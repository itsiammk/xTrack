package com.example.rewards

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.components.XBadge
import com.example.ui.components.XBadgeVariant
import com.example.ui.components.XButton
import com.example.ui.components.XButtonVariant
import com.example.ui.components.XInput
import com.example.ui.components.XSegmentedControl
import com.example.ui.components.XSheet
import com.example.ui.theme.XTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RewardsBlueprintSheet(
    targetAccount: RewardAccountEntity?, // null = full rewards setup
    hasAccounts: Boolean,
    initialTab: Int = 0, // 0 = Share, 1 = Import
    onExport: suspend (includeLast4: Boolean) -> BlueprintExport?,
    onImport: (String, onDone: (BlueprintImportResult) -> Unit) -> Unit,
    onToast: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val colors = XTheme.colors
    var selectedTab by rememberSaveable { mutableIntStateOf(if (hasAccounts) initialTab else 1) }
    var includeLast4 by rememberSaveable { mutableStateOf(false) }
    var exportData by remember { mutableStateOf<BlueprintExport?>(null) }
    var importText by rememberSaveable { mutableStateOf("") }
    var isImporting by remember { mutableStateOf(false) }

    LaunchedEffect(targetAccount?.id, includeLast4, hasAccounts) {
        if (hasAccounts || targetAccount != null) {
            exportData = onExport(includeLast4)
        }
    }

    val decodedPreview = remember(importText) {
        if (RewardBlueprintCodec.isShortBlueprintId(importText)) null
        else RewardBlueprintCodec.decode(importText)
    }
    val isShortIdInput = remember(importText) {
        RewardBlueprintCodec.isShortBlueprintId(importText)
    }

    XSheet(
        onDismiss = onDismiss,
        title = if (targetAccount != null) "Blueprint · ${targetAccount.name}" else "Rewards Blueprint",
        subtitle = "Share or recreate your reward accounts, cards & offers",
        scrollable = true
    ) {
        XSegmentedControl(
            options = listOf("Share ID", "Import"),
            selectedIndex = selectedTab,
            onSelect = { selectedTab = it },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("rewards_blueprint_tabs")
        )
        Spacer(Modifier.height(12.dp))

        if (selectedTab == 0) {
            if (!hasAccounts && targetAccount == null) {
                Text(
                    text = "Add at least one reward account first to generate a shareable blueprint ID.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.mutedForeground
                )
                Spacer(Modifier.height(12.dp))
                XButton(
                    onClick = { selectedTab = 1 },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Import a blueprint instead")
                }
            } else {
                val exp = exportData
                // Short unique Blueprint ID card
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.secondary.copy(alpha = 0.65f))
                        .border(1.dp, colors.border, RoundedCornerShape(12.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "LOCAL CLONE ID (THIS PHONE ONLY)",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.mutedForeground
                        )
                        if (exp != null) {
                            XBadge(
                                text = "${exp.accountCount} acc · ${exp.cardCount} cards · ${exp.offerCount} offers",
                                variant = XBadgeVariant.Secondary
                            )
                        }
                    }
                    Text(
                        text = exp?.shortId ?: "Generating…",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        ),
                        color = colors.foreground,
                        modifier = Modifier.testTag("rewards_blueprint_short_id")
                    )
                    Text(
                        text = "Short ID clones on this device only. For another phone, use the QR code or portable XTRW1 share code below.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.mutedForeground
                    )
                }

                Spacer(Modifier.height(10.dp))

                // Portable code + offline QR code
                if (exp != null) {
                    val qrMatrix = remember(exp.portableCode) { QrCodeGenerator.encode(exp.portableCode) }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.muted.copy(alpha = 0.5f))
                            .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Outlined.QrCode2, contentDescription = null, tint = colors.primary, modifier = Modifier.size(16.dp))
                            Text(
                                text = "Portable QR & Share Code (works offline across devices)",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                color = colors.mutedForeground
                            )
                        }
                        if (qrMatrix != null) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterHorizontally)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.White)
                                    .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                                    .padding(12.dp)
                                    .testTag("rewards_blueprint_qr_canvas")
                            ) {
                                Canvas(modifier = Modifier.size(152.dp)) {
                                    val cellW = size.width / qrMatrix.size
                                    val cellH = size.height / qrMatrix.size
                                    for (y in 0 until qrMatrix.size) {
                                        for (x in 0 until qrMatrix.size) {
                                            if (qrMatrix[x, y]) {
                                                drawRect(
                                                    color = Color.Black,
                                                    topLeft = Offset(x * cellW, y * cellH),
                                                    size = Size(cellW + 0.4f, cellH + 0.4f)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        Text(
                            text = exp.portableCode,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = colors.foreground,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Include card last-4 digits",
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = colors.foreground
                            )
                            Text(
                                text = "Off by default for privacy",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.mutedForeground
                            )
                        }
                        Switch(
                            checked = includeLast4,
                            onCheckedChange = { includeLast4 = it },
                            modifier = Modifier.testTag("rewards_blueprint_last4_switch")
                        )
                    }

                    Spacer(Modifier.height(6.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.secondary.copy(alpha = 0.45f))
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = null,
                            tint = colors.mutedForeground,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Never shares redemptions, dates, or encrypted coupon codes.",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.mutedForeground
                        )
                    }

                    Spacer(Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        XButton(
                            onClick = {
                                copyText(context, "Blueprint ID", exp.shortId)
                                onToast("Copied ID: ${exp.shortId}")
                            },
                            variant = XButtonVariant.Secondary,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("rewards_blueprint_copy_id")
                        ) {
                            Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text("Copy ID")
                        }
                        XButton(
                            onClick = {
                                copyText(context, "Blueprint Code", exp.portableCode)
                                onToast("Copied shareable blueprint code")
                            },
                            variant = XButtonVariant.Secondary,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("rewards_blueprint_copy_code")
                        ) {
                            Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text("Copy Code")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    XButton(
                        onClick = {
                            val shareText = buildString {
                                append("xTrack Rewards Blueprint (${exp.title})\n")
                                append("Local ID: ${exp.shortId}\n")
                                append("Includes ${exp.accountCount} account(s), ${exp.cardCount} card(s), ${exp.offerCount} offer(s).\n\n")
                                append("Paste this in xTrack → Perks → Blueprint → Import:\n")
                                append(exp.portableCode)
                            }
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "xTrack Rewards Blueprint")
                                putExtra(Intent.EXTRA_TEXT, shareText)
                            }
                            runCatching {
                                context.startActivity(Intent.createChooser(intent, "Share Rewards Blueprint"))
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("rewards_blueprint_share_btn")
                    ) {
                        Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text("Share Blueprint")
                    }
                }
            }
        } else {
            // Import Blueprint tab
            XInput(
                value = importText,
                onValueChange = { importText = it },
                label = "Blueprint ID or XTRW1 share code",
                placeholder = "Paste XTRW1:... code or XTRW-XXXX-XXXX",
                singleLine = false,
                modifier = Modifier.testTag("rewards_blueprint_import_input")
            )
            Spacer(Modifier.height(8.dp))
            XButton(
                onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    val pasted = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                    if (pasted.isNotBlank()) {
                        importText = pasted.trim()
                    } else {
                        onToast("Clipboard is empty")
                    }
                },
                variant = XButtonVariant.Ghost,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("rewards_blueprint_paste_btn")
            ) {
                Icon(Icons.Outlined.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                Text("Paste from clipboard")
            }

            Spacer(Modifier.height(10.dp))

            when {
                decodedPreview != null -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.primary.copy(alpha = 0.08f))
                            .border(1.dp, colors.primary.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Blueprint ready · ${decodedPreview.blueprintId}",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.foreground
                        )
                        Text(
                            text = "${decodedPreview.accounts.size} account(s) · ${decodedPreview.totalCards} card(s) · ${decodedPreview.totalOffers} offer(s)",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.mutedForeground
                        )
                        decodedPreview.accounts.take(4).forEach { acc ->
                            Text(
                                text = "• ${acc.name} (${acc.cards.size} cards, ${acc.cards.sumOf { it.offers.size }} offers)",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.foreground
                            )
                        }
                    }
                }
                isShortIdInput -> {
                    Text(
                        text = "Detected local short ID ${RewardBlueprintCodec.normalizeShortId(importText)}. Tap below to clone it if it exists on this device.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.mutedForeground
                    )
                }
                importText.isNotBlank() -> {
                    Text(
                        text = "Not a recognized XTRW1 blueprint code or XTRW-XXXX-XXXX ID yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.destructive
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            XButton(
                onClick = {
                    if (isImporting || importText.isBlank()) return@XButton
                    isImporting = true
                    onImport(importText) { res ->
                        isImporting = false
                        if (res.accountsCreated > 0) {
                            onDismiss()
                        }
                    }
                },
                enabled = !isImporting && (decodedPreview != null || isShortIdInput),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("rewards_blueprint_import_confirm")
            ) {
                Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                Text(if (isImporting) "Creating structure…" else "Create Reward Structure")
            }
        }
    }
}

private fun copyText(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}
