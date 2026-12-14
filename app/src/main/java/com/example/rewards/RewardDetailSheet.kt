package com.example.rewards

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EventRepeat
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.ai.ExtractedRewardCoupon
import com.example.domain.util.DateUtils
import com.example.domain.util.MoneyUtils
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
import com.example.ui.components.XSelectTrigger
import com.example.ui.components.XSeparator
import com.example.ui.components.XSheet
import com.example.ui.components.XSwitch
import com.example.ui.components.XTextarea
import com.example.ui.theme.XTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val CODE_SECURITY_HINT = "Don't store card numbers, CVV or bank passwords here."
private const val CODE_REVEAL_SECONDS = 30

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RedeemOfferSheet(
    offerUi: RewardOfferUi,
    editingRedemption: RewardRedemptionEntity? = null,
    initialDecryptedCode: String = "",
    onExtractFromText: (suspend (String) -> Result<ExtractedRewardCoupon>)? = null,
    onExtractFromImage: (suspend (Uri) -> Result<ExtractedRewardCoupon>)? = null,
    onSave: (redeemedOn: Long, valueInr: Long?, plaintextCode: String?, isCodeUsed: Boolean, codeExpiry: Long?) -> Unit,
    onDismiss: () -> Unit
) {
    val today = remember { RewardCycleCalculator.todayEpochDay() }
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    var redeemedOn by remember(editingRedemption) {
        mutableLongStateOf(editingRedemption?.redeemedOn ?: today)
    }
    var valueText by remember(editingRedemption, offerUi) {
        mutableStateOf((editingRedemption?.valueInr ?: offerUi.offer.valueInr)?.toString().orEmpty())
    }
    var codeText by remember(editingRedemption, initialDecryptedCode) {
        mutableStateOf(initialDecryptedCode)
    }
    var isCodeUsed by remember(editingRedemption) {
        mutableStateOf(editingRedemption?.isCodeUsed ?: false)
    }
    var codeExpiry by remember(editingRedemption) {
        mutableStateOf(editingRedemption?.codeExpiry)
    }

    var isExtractingAi by remember { mutableStateOf(false) }
    var aiExtractStatus by remember { mutableStateOf<String?>(null) }
    var aiExtractError by remember { mutableStateOf(false) }

    var showRedeemedDatePicker by remember { mutableStateOf(false) }
    var showExpiryDatePicker by remember { mutableStateOf(false) }

    fun applyExtracted(result: Result<ExtractedRewardCoupon>) {
        isExtractingAi = false
        result.fold(
            onSuccess = { extracted ->
                var filled = 0
                if (!extracted.code.isNullOrBlank()) {
                    codeText = extracted.code.trim()
                    filled++
                }
                if (extracted.valueInr != null && extracted.valueInr > 0L) {
                    valueText = extracted.valueInr.toString()
                    filled++
                }
                if (extracted.expiryEpochDay != null && extracted.expiryEpochDay > 0L) {
                    codeExpiry = extracted.expiryEpochDay
                    filled++
                }
                aiExtractError = filled == 0
                aiExtractStatus = extracted.summary.ifBlank {
                    if (filled > 0) "Filled $filled field(s) with AI" else "No voucher details detected"
                }
            },
            onFailure = { err ->
                aiExtractError = true
                aiExtractStatus = err.localizedMessage ?: "Couldn't extract voucher details"
            }
        )
    }

    val voucherPhotoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null && onExtractFromImage != null) {
            isExtractingAi = true
            aiExtractError = false
            aiExtractStatus = "Scanning screenshot with AI…"
            scope.launch {
                applyExtracted(onExtractFromImage(uri))
            }
        }
    }

    val colors = XTheme.colors

    // Derive target cycle live from redeemedOn so backdating clearly shows which cycle it logs into
    val targetCycle = remember(offerUi.offer, redeemedOn) {
        RewardCycleCalculator.currentCycle(offerUi.offer, redeemedOn)
    }
    val isBackdatedCycle = editingRedemption == null && targetCycle.cycleKey != offerUi.currentCycle.cycleKey
    val showCodeOptions = codeText.isNotBlank() || codeExpiry != null

    val (baseY, baseM, baseD) = remember(redeemedOn) { RewardCycleCalculator.epochDayToYmd(redeemedOn) }
    val preset30d = redeemedOn + 30L
    val preset90d = redeemedOn + 90L
    val preset6m = remember(baseY, baseM, baseD) { RewardCycleCalculator.addMonthsPreservingDay(baseY, baseM, baseD, 6) }
    val preset1y = remember(baseY, baseM, baseD) { RewardCycleCalculator.addMonthsPreservingDay(baseY, baseM, baseD, 12) }

    XSheet(
        onDismiss = onDismiss,
        title = if (editingRedemption == null) "Redeem offer" else "Edit redemption",
        subtitle = "${offerUi.offer.title} · ${offerUi.card.name}"
    ) {
        // Apply FLAG_SECURE to both the sheet Dialog window and host Activity while visible
        SecureCodeScreenEffect()

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                XSelectTrigger(
                    label = "Redeemed date",
                    valueText = DateUtils.formatShortDate(redeemedOn),
                    placeholder = "Select date",
                    onClick = { showRedeemedDatePicker = true },
                    leadingIcon = Icons.Outlined.CalendarToday
                )

                // Cycle resolution indicator (especially helpful when backdating into a missed cycle)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (isBackdatedCycle) colors.warning.copy(alpha = 0.14f)
                            else colors.muted.copy(alpha = 0.65f)
                        )
                        .border(
                            width = 1.dp,
                            color = if (isBackdatedCycle) colors.warning.copy(alpha = 0.45f) else colors.border,
                            shape = RoundedCornerShape(8.dp)
                        )
                        .padding(horizontal = 10.dp, vertical = 7.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.EventRepeat,
                        contentDescription = null,
                        tint = if (isBackdatedCycle) colors.warning else colors.mutedForeground,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = if (editingRedemption != null) {
                            "Cycle: ${editingRedemption.cycleKey}"
                        } else {
                            "Applies to cycle ${targetCycle.cycleKey} (${DateUtils.formatShortDate(targetCycle.cycleStart)} – ${DateUtils.formatShortDate(targetCycle.cycleEnd)})"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isBackdatedCycle) colors.warning else colors.foreground
                    )
                }

                XInput(
                    value = valueText,
                    onValueChange = { valueText = it.filter { ch -> ch.isDigit() }.take(8) },
                    label = "Value ₹ (optional)",
                    placeholder = "e.g. 500",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (onExtractFromText != null || onExtractFromImage != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (onExtractFromText != null) {
                                XButton(
                                    onClick = {
                                        val clip = clipboard.getText()?.text?.trim().orEmpty()
                                        if (clip.isBlank()) {
                                            aiExtractError = true
                                            aiExtractStatus = "Clipboard is empty — copy a voucher SMS first"
                                        } else {
                                            isExtractingAi = true
                                            aiExtractError = false
                                            aiExtractStatus = "Extracting voucher details…"
                                            scope.launch {
                                                applyExtracted(onExtractFromText(clip))
                                            }
                                        }
                                    },
                                    enabled = !isExtractingAi,
                                    variant = XButtonVariant.Outline,
                                    size = XButtonSize.Sm,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("reward_redeem_paste_sms_ai")
                                ) {
                                    if (isExtractingAi) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(14.dp),
                                            strokeWidth = 2.dp,
                                            color = colors.foreground
                                        )
                                    } else {
                                        Icon(Icons.Outlined.ContentPaste, contentDescription = null, modifier = Modifier.size(15.dp))
                                    }
                                    Text("Paste SMS")
                                }
                            }
                            if (onExtractFromImage != null) {
                                XButton(
                                    onClick = {
                                        voucherPhotoPicker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    enabled = !isExtractingAi,
                                    variant = XButtonVariant.Outline,
                                    size = XButtonSize.Sm,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("reward_redeem_scan_image_ai")
                                ) {
                                    Icon(Icons.Outlined.DocumentScanner, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Text("Scan image")
                                }
                            }
                        }
                        if (!aiExtractStatus.isNullOrBlank()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (aiExtractError) colors.warningMuted else colors.successMuted)
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.AutoAwesome,
                                    contentDescription = null,
                                    tint = if (aiExtractError) colors.warning else colors.success,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = aiExtractStatus.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.foreground
                                )
                            }
                        }
                    }
                    XTextarea(
                        value = codeText,
                        onValueChange = { codeText = it },
                        label = "Coupon code / credentials (optional)",
                        placeholder = "Paste voucher code, PIN, or OTT login note…",
                        minHeight = 84.dp,
                        modifier = Modifier.testTag("reward_redeem_code_input")
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.muted.copy(alpha = 0.7f))
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Shield,
                            contentDescription = null,
                            tint = colors.mutedForeground,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = CODE_SECURITY_HINT,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.mutedForeground
                        )
                    }
                }

                // Progressive disclosure: only show code-used switch & code-expiry controls once a code is entered
                if (showCodeOptions) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "I have used this code",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.foreground
                            )
                            Text(
                                text = "Off by default so expiry reminders stay active",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.mutedForeground
                            )
                        }
                        XSwitch(
                            checked = isCodeUsed,
                            onCheckedChange = { isCodeUsed = it },
                            modifier = Modifier.testTag("reward_redeem_used_switch")
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            XSelectTrigger(
                                label = "Code expiry (optional)",
                                valueText = codeExpiry?.let { DateUtils.formatShortDate(it) } ?: "",
                                placeholder = "No expiry date",
                                onClick = { showExpiryDatePicker = true },
                                leadingIcon = Icons.Outlined.CalendarToday,
                                modifier = Modifier.weight(1f)
                            )
                            if (codeExpiry != null) {
                                XButton(
                                    onClick = { codeExpiry = null },
                                    variant = XButtonVariant.Outline,
                                    size = XButtonSize.Sm
                                ) {
                                    Text("Clear")
                                }
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            XChip(label = "+30d", selected = codeExpiry == preset30d, onClick = { codeExpiry = preset30d })
                            XChip(label = "+90d", selected = codeExpiry == preset90d, onClick = { codeExpiry = preset90d })
                            XChip(label = "+6m", selected = codeExpiry == preset6m, onClick = { codeExpiry = preset6m })
                            XChip(label = "+1yr", selected = codeExpiry == preset1y, onClick = { codeExpiry = preset1y })
                        }
                    }
                }
            }

            // Sticky footer so Save is always 1 tap away without scrolling
            XSeparator()
            XButton(
                onClick = {
                    val v = valueText.toLongOrNull()?.takeIf { it > 0L }
                    val cleanCode = codeText.trim().ifBlank { null }
                    onSave(
                        redeemedOn,
                        v,
                        cleanCode,
                        if (cleanCode != null) isCodeUsed else false,
                        if (cleanCode != null) codeExpiry else null
                    )
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth().testTag("reward_redeem_save_button")
            ) {
                Text("Save")
            }
        }
    }

    if (showRedeemedDatePicker) {
        XDatePickerSheet(
            title = "Redeemed date",
            initialEpochDay = redeemedOn,
            onSelect = { redeemedOn = it },
            onDismiss = { showRedeemedDatePicker = false }
        )
    }
    if (showExpiryDatePicker) {
        XDatePickerSheet(
            title = "Code expiry date",
            initialEpochDay = codeExpiry ?: today,
            onSelect = { codeExpiry = it },
            onDismiss = { showExpiryDatePicker = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RewardOfferDetailSheet(
    offerUi: RewardOfferUi,
    onDecryptCode: suspend (RewardRedemptionEntity) -> String?,
    onToggleCodeUsed: (RewardRedemptionEntity, Boolean) -> Unit,
    onRedeemCurrentCycle: () -> Unit,
    onEditOffer: () -> Unit,
    onEditRedemption: (RewardRedemptionEntity, String) -> Unit,
    onDeleteRedemption: (RewardRedemptionEntity) -> Unit,
    onToast: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = XTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var revealedId by remember { mutableStateOf<Long?>(null) }
    var revealedPlaintext by remember { mutableStateOf<String?>(null) }
    var secondsRemaining by remember { mutableIntStateOf(0) }
    var pendingDeleteRedemption by remember { mutableStateOf<RewardRedemptionEntity?>(null) }

    BackHandler { onDismiss() }

    LaunchedEffect(revealedId) {
        if (revealedId != null) {
            secondsRemaining = CODE_REVEAL_SECONDS
            while (secondsRemaining > 0 && revealedId != null) {
                delay(1000L)
                secondsRemaining--
            }
            revealedId = null
            revealedPlaintext = null
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            revealedId = null
            revealedPlaintext = null
        }
    }

    XSheet(
        onDismiss = onDismiss,
        title = offerUi.offer.title,
        subtitle = "${offerUi.account.name} · ${offerUi.card.name}"
    ) {
        SecureCodeScreenEffect()

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 580.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Current cycle info card
            XCard(contentPadding = 12.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Current cycle: ${DateUtils.formatShortDate(offerUi.currentCycle.cycleStart)} – ${DateUtils.formatShortDate(offerUi.currentCycle.cycleEnd)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.foreground
                        )
                        Text(
                            text = "${RewardFrequency.label(offerUi.offer.frequency, offerUi.offer.customIntervalMonths)} · ${if (offerUi.offer.cycleBasis == RewardCycleBasis.ANNIVERSARY) "Anniversary" else "Calendar"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.mutedForeground
                        )
                    }
                    XButton(
                        onClick = onEditOffer,
                        variant = XButtonVariant.Outline,
                        size = XButtonSize.Sm
                    ) {
                        Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(14.dp))
                        Text("Edit")
                    }
                }
                if (offerUi.offer.notes.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = offerUi.offer.notes,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.mutedForeground
                    )
                }
                if (offerUi.status != RewardOfferStatus.REDEEMED && offerUi.offer.isActive) {
                    Spacer(Modifier.height(10.dp))
                    XButton(
                        onClick = onRedeemCurrentCycle,
                        size = XButtonSize.Sm,
                        modifier = Modifier.fillMaxWidth().testTag("reward_detail_redeem_btn")
                    ) {
                        Text("Redeem for current cycle")
                    }
                }
            }

            // Security notice
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.muted.copy(alpha = 0.65f))
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Lock,
                    contentDescription = null,
                    tint = colors.mutedForeground,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "Codes are encrypted on-device & excluded from cloud Auto Backup. $CODE_SECURITY_HINT",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.mutedForeground
                )
            }

            Text(
                text = "Past redemptions & codes (${offerUi.allRedemptions.size})",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = colors.foreground
            )

            if (offerUi.allRedemptions.isEmpty()) {
                Text(
                    text = "No redemptions recorded yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.mutedForeground,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            } else {
                offerUi.allRedemptions.forEach { redemption ->
                    val hasCode = !redemption.codeEncrypted.isNullOrBlank()
                    val isRevealed = revealedId == redemption.id && revealedPlaintext != null

                    XCard(contentPadding = 12.dp, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Redeemed ${DateUtils.formatShortDate(redemption.redeemedOn)}",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = colors.foreground
                                )
                                Text(
                                    text = buildString {
                                        append("Cycle ${redemption.cycleKey}")
                                        redemption.valueInr?.takeIf { it > 0L }?.let {
                                            append(" · ₹${MoneyUtils.groupIndian(it)}")
                                        }
                                        redemption.codeExpiry?.let {
                                            append(" · Exp ${DateUtils.formatShortDate(it)}")
                                        }
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.mutedForeground
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = {
                                        if (hasCode) {
                                            authenticateToRevealCode(
                                                context = context,
                                                onAuthenticated = {
                                                    scope.launch {
                                                        val dec = onDecryptCode(redemption).orEmpty()
                                                        onEditRedemption(redemption, dec)
                                                    }
                                                },
                                                onError = onToast
                                            )
                                        } else {
                                            onEditRedemption(redemption, "")
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Edit,
                                        contentDescription = "Edit redemption",
                                        tint = colors.mutedForeground,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(onClick = { pendingDeleteRedemption = redemption }) {
                                    Icon(
                                        imageVector = Icons.Outlined.DeleteOutline,
                                        contentDescription = "Delete redemption",
                                        tint = colors.destructive,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        if (hasCode) {
                            Spacer(Modifier.height(8.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(colors.inputBackground)
                                    .border(1.dp, colors.border, RoundedCornerShape(8.dp))
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = if (isRevealed) revealedPlaintext.orEmpty() else "••••  ••••  ••••",
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Medium
                                    ),
                                    color = colors.foreground
                                )
                            }

                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (isRevealed) {
                                    XButton(
                                        onClick = {
                                            revealedId = null
                                            revealedPlaintext = null
                                        },
                                        variant = XButtonVariant.Outline,
                                        size = XButtonSize.Sm,
                                        modifier = Modifier.testTag("reward_hide_code_${redemption.id}")
                                    ) {
                                        Icon(Icons.Outlined.VisibilityOff, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Text("Hide (${secondsRemaining}s)")
                                    }
                                    XButton(
                                        onClick = {
                                            copySensitiveCodeText(context, revealedPlaintext.orEmpty())
                                            onToast("Code copied (marked sensitive)")
                                        },
                                        variant = XButtonVariant.Secondary,
                                        size = XButtonSize.Sm,
                                        modifier = Modifier.testTag("reward_copy_code_${redemption.id}")
                                    ) {
                                        Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Text("Copy")
                                    }
                                } else {
                                    XButton(
                                        onClick = {
                                            authenticateToRevealCode(
                                                context = context,
                                                onAuthenticated = {
                                                    scope.launch {
                                                        val dec = onDecryptCode(redemption)
                                                        if (dec != null) {
                                                            revealedId = redemption.id
                                                            revealedPlaintext = dec
                                                        } else {
                                                            onToast("Encrypted code unavailable on this device.")
                                                        }
                                                    }
                                                },
                                                onError = onToast
                                            )
                                        },
                                        variant = XButtonVariant.Outline,
                                        size = XButtonSize.Sm,
                                        modifier = Modifier.testTag("reward_reveal_code_${redemption.id}")
                                    ) {
                                        Icon(Icons.Outlined.Visibility, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Text("Reveal")
                                    }
                                }
                            }

                            Spacer(Modifier.height(10.dp))
                            XSeparator()
                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "Code status",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.mutedForeground
                                    )
                                    XBadge(
                                        text = if (redemption.isCodeUsed) "Used" else "Not used",
                                        variant = if (redemption.isCodeUsed) XBadgeVariant.Outline else XBadgeVariant.Warning
                                    )
                                }
                                XSwitch(
                                    checked = redemption.isCodeUsed,
                                    onCheckedChange = { onToggleCodeUsed(redemption, it) },
                                    modifier = Modifier.testTag("reward_code_used_switch_${redemption.id}")
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    pendingDeleteRedemption?.let { target ->
        XDialog(
            title = "Delete redemption?",
            description = "This removes the redemption record and permanently deletes its encrypted code from this device.",
            confirmLabel = "Delete",
            destructive = true,
            onConfirm = {
                if (revealedId == target.id) {
                    revealedId = null
                    revealedPlaintext = null
                }
                onDeleteRedemption(target)
                pendingDeleteRedemption = null
            },
            onDismiss = { pendingDeleteRedemption = null }
        )
    }
}
