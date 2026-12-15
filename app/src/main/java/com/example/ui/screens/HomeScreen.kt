package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AddShoppingCart
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CardGiftcard
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ai.RuleParser
import com.example.data.local.AccountType
import com.example.data.local.BuyDueType
import com.example.data.local.BuyItemEntity
import com.example.data.local.ReminderEntity
import com.example.data.local.TodoEntity
import com.example.data.local.TransactionType
import com.example.domain.util.CreditCardCycleUtils
import com.example.domain.util.DateUtils
import com.example.domain.util.MoneyUtils
import com.example.rewards.ExpiringRewardSummary
import com.example.ui.AddSheetRequest
import com.example.ui.XTrackUiState
import com.example.ui.components.XBadge
import com.example.ui.components.XBadgeVariant
import com.example.ui.components.XButton
import com.example.ui.components.XButtonSize
import com.example.ui.components.XButtonVariant
import com.example.ui.components.XCard
import com.example.ui.components.XCheckbox
import com.example.ui.components.XChip
import com.example.ui.components.XSeparator
import com.example.ui.components.XSkeleton
import com.example.ui.components.XTextarea
import com.example.ui.theme.TabularNumberStyle
import com.example.ui.theme.XTheme

private sealed interface DueSoonItem {
    val dueEpochDay: Long
    val title: String
    val done: Boolean

    data class Rem(val entity: ReminderEntity) : DueSoonItem {
        override val dueEpochDay: Long get() = entity.epochDay
        override val title: String get() = entity.title
        override val done: Boolean get() = entity.done
    }

    data class Td(val entity: TodoEntity) : DueSoonItem {
        override val dueEpochDay: Long get() = entity.dueEpochDay ?: Long.MAX_VALUE
        override val title: String get() = entity.title
        override val done: Boolean get() = entity.done
    }
}

@Composable
fun HomeScreen(
    state: XTrackUiState,
    onOpenInbox: () -> Unit,
    onSubmitComposer: (String, Boolean) -> Unit,
    onOpenAskAi: () -> Unit = {},
    onOpenAdd: (AddSheetRequest) -> Unit,
    onToggleReminder: (ReminderEntity) -> Unit,
    onToggleTodo: (TodoEntity) -> Unit,
    onToggleBuy: (BuyItemEntity) -> Unit,
    onViewAllBuy: () -> Unit,
    onViewAllPlan: () -> Unit = onViewAllBuy,
    onOpenMoney: () -> Unit = {},
    onToast: (String) -> Unit,
    expiringRewards: List<ExpiringRewardSummary> = emptyList(),
    onOpenRewards: () -> Unit = {}
) {
    val colors = XTheme.colors
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val today = remember(state.transactions.size, state.reminders.size, state.prefs.timeZoneMode) {
        DateUtils.todayEpochDay()
    }

    var composerText by rememberSaveable { mutableStateOf("") }
    var capturedViaVoice by rememberSaveable { mutableStateOf(false) }
    var isListeningInline by remember { mutableStateOf(false) }
    var partialSpeech by remember { mutableStateOf("") }
    val activeRecognizer = remember { mutableStateOf<SpeechRecognizer?>(null) }

    fun appendSpokenText(spoken: String) {
        val clean = spoken.trim()
        if (clean.isNotEmpty()) {
            val prefix = composerText.trim()
            composerText = if (prefix.isBlank()) clean else "$prefix $clean"
            capturedViaVoice = true
        }
    }

    fun stopInlineRecognizer() {
        val rec = activeRecognizer.value
        activeRecognizer.value = null
        isListeningInline = false
        partialSpeech = ""
        if (rec != null) {
            runCatching { rec.stopListening() }
            runCatching { rec.cancel() }
            runCatching { rec.destroy() }
        }
    }

    DisposableEffect(Unit) {
        onDispose { stopInlineRecognizer() }
    }

    // Tier 1: System Speech Recognizer Activity launcher
    val voiceLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                .orEmpty()
            appendSpokenText(spoken)
        }
    }

    // Tier 2: Safe on-demand SpeechRecognizer fallback when no voice Activity exists
    fun startInlineSpeechRecognizer() {
        stopInlineRecognizer()
        val appCtx = context.applicationContext
        val hasOnDevice = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(appCtx) }.getOrDefault(false)
        val hasDefaultRecognition = runCatching {
            SpeechRecognizer.isRecognitionAvailable(appCtx)
        }.getOrDefault(false)
        val hasSafeLegacyService = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            runCatching {
                context.packageManager
                    .queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0)
                    .mapNotNull { it.serviceInfo }
                    .any { it.exported && it.permission.isNullOrBlank() }
            }.getOrDefault(false)
        } else {
            true
        }

        // On Android 12+ (API 31+), the 1-arg SpeechRecognizer uses the OS SpeechRecognitionManager
        // system service safely without app-process bindService SecurityExceptions.
        val canUseDefault = hasDefaultRecognition && hasSafeLegacyService
        if (!canUseDefault && !hasOnDevice) {
            onToast("No speech engine found on this phone. Install Speech Services by Google or use your keyboard mic.")
            return
        }

        val recognizer = runCatching {
            when {
                canUseDefault -> SpeechRecognizer.createSpeechRecognizer(appCtx)
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && hasOnDevice ->
                    SpeechRecognizer.createOnDeviceSpeechRecognizer(appCtx)
                else -> null
            }
        }.getOrNull()

        if (recognizer == null) {
            onToast("Voice recognition is unavailable right now. Please use your keyboard mic or type.")
            return
        }

        activeRecognizer.value = recognizer
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                isListeningInline = true
                partialSpeech = ""
            }

            override fun onBeginningOfSpeech() {
                isListeningInline = true
            }

            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit

            override fun onError(error: Int) {
                stopInlineRecognizer()
                val msg = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH,
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Didn't catch that — tap mic and speak again."
                    SpeechRecognizer.ERROR_AUDIO,
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone access issue — check Permissions in Settings."
                    SpeechRecognizer.ERROR_NETWORK,
                    SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Voice needs internet or an offline speech language pack."
                    SpeechRecognizer.ERROR_CLIENT -> null
                    else -> "Voice input couldn't start. Try your keyboard mic or type instead."
                }
                if (msg != null) onToast(msg)
            }

            override fun onResults(results: Bundle?) {
                val spoken = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    .orEmpty()
                stopInlineRecognizer()
                if (spoken.isNotBlank()) {
                    appendSpokenText(spoken)
                } else {
                    onToast("Didn't catch that — tap mic and try again.")
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (partial.isNotEmpty()) partialSpeech = partial
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })

        val listenIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }

        val started = runCatching {
            isListeningInline = true
            recognizer.startListening(listenIntent)
            true
        }.getOrDefault(false)

        if (!started) {
            stopInlineRecognizer()
            onToast("Couldn't start voice recognition on this device. Try your keyboard mic.")
        }
    }

    fun startVoiceCapture() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak in Hinglish or English…")
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        try {
            voiceLauncher.launch(intent)
        } catch (_: ActivityNotFoundException) {
            startInlineSpeechRecognizer()
        } catch (_: Throwable) {
            startInlineSpeechRecognizer()
        }
    }

    var pendingStartVoice by remember { mutableStateOf(false) }
    LaunchedEffect(pendingStartVoice) {
        if (pendingStartVoice) {
            pendingStartVoice = false
            startVoiceCapture()
        }
    }

    val micPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            pendingStartVoice = true
        } else {
            onToast("Microphone permission is needed for voice input. Allow it in Settings.")
        }
    }

    fun launchVoiceInput() {
        if (isListeningInline) {
            stopInlineRecognizer()
            return
        }
        val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (!hasMic) {
            runCatching { micPermLauncher.launch(Manifest.permission.RECORD_AUDIO) }
                .onFailure {
                    onToast("Allow Microphone permission in Settings to use voice input.")
                }
            return
        }
        startVoiceCapture()
    }

    // Derived Today metrics
    val spentToday = remember(state.transactions, today) {
        state.transactions.filter { it.type == TransactionType.EXPENSE && it.dateEpochDay == today }
            .sumOf { it.amountPaise }
    }
    val receivedToday = remember(state.transactions, today) {
        state.transactions.filter { it.type == TransactionType.INCOME && it.dateEpochDay == today }
            .sumOf { it.amountPaise }
    }
    val accountsTotal = remember(state.activeAccounts, state.accountBalances) {
        state.activeAccounts.filter { it.type != AccountType.CREDIT_CARD }
            .sumOf { state.accountBalances[it.id] ?: 0L }
    }

    // Due soon: ONLY overdue + today + tomorrow reminders and todos
    val dueSoon = remember(state.reminders, state.todos, today) {
        val tomorrow = today + 1L
        val rems = state.reminders.filter { !it.done && it.epochDay <= tomorrow }.map { DueSoonItem.Rem(it) }
        val tds = state.todos.filter { !it.done && it.dueEpochDay != null && it.dueEpochDay <= tomorrow }.map { DueSoonItem.Td(it) }
        (rems + tds).sortedBy { it.dueEpochDay }
    }

    // Upcoming credit card bills due within 5 days
    val dueSoonCards = remember(state.activeAccounts, state.accountBalances, today) {
        state.activeAccounts.mapNotNull { acc ->
            val info = CreditCardCycleUtils.compute(acc, state.accountBalances[acc.id] ?: acc.openingBalancePaise, today)
                ?: return@mapNotNull null
            val days = info.daysUntilDue ?: return@mapNotNull null
            if (days in 0..5) Triple(acc, info, days) else null
        }.sortedBy { it.third }
    }

    // Buy preview: top 4 active items + total remaining count
    val activeBuyItems = remember(state.buyItems) {
        state.buyItems.filter { !it.done }
            .sortedBy {
                when (it.dueType) {
                    BuyDueType.TODAY -> 0
                    BuyDueType.WEEK -> 1
                    BuyDueType.MONTH -> 2
                    BuyDueType.DATE -> 3
                    else -> 4
                }
            }
    }
    val buyPreview = remember(activeBuyItems) { activeBuyItems.take(4) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Header with signature xTrack brand lockup
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(11.dp)
                ) {
                    // Geometric monogram emblem
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(
                                        colors.primary,
                                        colors.primary.copy(alpha = 0.72f)
                                    )
                                )
                            )
                            .border(
                                width = 1.dp,
                                color = colors.foreground.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(11.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "x",
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontSize = 21.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = (-1).sp
                            ),
                            color = colors.primaryForeground
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            text = buildAnnotatedString {
                                withStyle(
                                    SpanStyle(
                                        color = colors.primary,
                                        fontWeight = FontWeight.ExtraBold,
                                        letterSpacing = (-0.8).sp
                                    )
                                ) {
                                    append("x")
                                }
                                withStyle(
                                    SpanStyle(
                                        color = colors.foreground,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = (-0.5).sp
                                    )
                                ) {
                                    append("Track")
                                }
                            },
                            style = MaterialTheme.typography.titleLarge.copy(fontSize = 22.sp),
                            modifier = Modifier.testTag("home_brand_wordmark")
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(if (state.isOnline) colors.success else colors.warning)
                            )
                            Text(
                                text = DateUtils.formatHeaderDate(today),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.Medium,
                                    letterSpacing = 0.2.sp
                                ),
                                color = colors.mutedForeground
                            )
                        }
                    }
                }
                if (!state.isOnline) {
                    XBadge(
                        text = stringResource(R.string.offline_badge),
                        variant = XBadgeVariant.Warning,
                        leadingIcon = Icons.Outlined.CloudOff,
                        modifier = Modifier.padding(end = 8.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .border(1.dp, colors.border, RoundedCornerShape(8.dp))
                        .clickable(onClick = onOpenInbox)
                        .testTag("inbox_button"),
                    contentAlignment = Alignment.Center
                ) {
                    if (state.isParsingInForeground) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = colors.foreground
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.Inbox,
                            contentDescription = "Open Inbox",
                            tint = colors.foreground,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    if (state.pendingInboxCount > 0) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(4.dp)
                                .clip(CircleShape)
                                .background(colors.primary)
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = state.pendingInboxCount.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.primaryForeground
                            )
                        }
                    }
                }
            }
        }

        // 2. Composer card
        item {
            XCard(contentPadding = 12.dp) {
                XTextarea(
                    value = composerText,
                    onValueChange = {
                        composerText = it
                        if (it.isBlank()) capturedViaVoice = false
                    },
                    placeholder = stringResource(R.string.composer_placeholder),
                    minHeight = 76.dp,
                    borderless = true,
                    modifier = Modifier.testTag("composer_input")
                )
                XSeparator(modifier = Modifier.padding(vertical = 8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        XButton(
                            onClick = { launchVoiceInput() },
                            variant = if (isListeningInline) XButtonVariant.Destructive else XButtonVariant.Outline,
                            size = XButtonSize.Icon,
                            modifier = Modifier.testTag("mic_button")
                        ) {
                            Icon(
                                imageVector = if (isListeningInline) Icons.Outlined.Stop else Icons.Outlined.Mic,
                                contentDescription = if (isListeningInline) "Stop listening" else "Start voice input",
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        Text(
                            text = when {
                                isListeningInline && partialSpeech.isNotBlank() -> partialSpeech
                                isListeningInline -> "Listening…"
                                else -> "Speak, type or ask anything"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isListeningInline) colors.foreground else colors.mutedForeground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    XButton(
                        onClick = {
                            val txt = composerText.trim()
                            if (txt.isNotEmpty()) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSubmitComposer(txt, capturedViaVoice)
                                composerText = ""
                                capturedViaVoice = false
                            }
                        },
                        enabled = composerText.isNotBlank(),
                        size = XButtonSize.Sm,
                        modifier = Modifier.testTag("send_button")
                    ) {
                        Text("Send")
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.Send,
                            contentDescription = "Send to Inbox",
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        // 3. Quick-add chips (equal 40dp height, 12dp horizontal padding, horizontally scrollable)
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                XChip(
                    label = "Ask AI",
                    leadingIcon = Icons.Outlined.AutoAwesome,
                    onClick = onOpenAskAi,
                    modifier = Modifier.testTag("quick_chip_ask_ai")
                )
                XChip(
                    label = "Expense",
                    leadingIcon = Icons.Outlined.ArrowUpward,
                    onClick = { onOpenAdd(AddSheetRequest(RuleParser.ManualTab.EXPENSE)) },
                    modifier = Modifier.testTag("quick_chip_expense")
                )
                XChip(
                    label = "Income",
                    leadingIcon = Icons.Outlined.ArrowDownward,
                    onClick = { onOpenAdd(AddSheetRequest(RuleParser.ManualTab.INCOME)) },
                    modifier = Modifier.testTag("quick_chip_income")
                )
                XChip(
                    label = "Reminder",
                    leadingIcon = Icons.Outlined.NotificationsActive,
                    onClick = { onOpenAdd(AddSheetRequest(RuleParser.ManualTab.REMINDER)) },
                    modifier = Modifier.testTag("quick_chip_reminder")
                )
                XChip(
                    label = "Buy",
                    leadingIcon = Icons.Outlined.AddShoppingCart,
                    onClick = { onOpenAdd(AddSheetRequest(RuleParser.ManualTab.BUY)) },
                    modifier = Modifier.testTag("quick_chip_buy")
                )
                XChip(
                    label = "To-do",
                    leadingIcon = Icons.Outlined.CheckBox,
                    onClick = { onOpenAdd(AddSheetRequest(RuleParser.ManualTab.TODO)) },
                    modifier = Modifier.testTag("quick_chip_todo")
                )
            }
        }

        // 4. Today summary card
        item {
            if (state.isLoading) {
                XCard {
                    XSkeleton(Modifier.fillMaxWidth(0.4f), height = 14.dp)
                    Spacer(Modifier.height(12.dp))
                    XSkeleton(Modifier.fillMaxWidth(), height = 36.dp)
                }
            } else {
                XCard {
                    Text(
                        text = "Today",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.foreground
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Spent", style = MaterialTheme.typography.bodySmall, color = colors.mutedForeground)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = if (spentToday > 0L) MoneyUtils.formatExpense(spentToday) else "₹0",
                                style = MaterialTheme.typography.titleMedium.merge(TabularNumberStyle),
                                color = colors.foreground // NEVER red for spent!
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Received", style = MaterialTheme.typography.bodySmall, color = colors.mutedForeground)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = if (receivedToday > 0L) MoneyUtils.formatIncome(receivedToday) else "₹0",
                                style = MaterialTheme.typography.titleMedium.merge(TabularNumberStyle),
                                color = if (receivedToday > 0L) colors.success else colors.foreground
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Accounts", style = MaterialTheme.typography.bodySmall, color = colors.mutedForeground)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = MoneyUtils.formatInr(accountsTotal),
                                style = MaterialTheme.typography.titleMedium.merge(TabularNumberStyle),
                                color = colors.foreground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // 5. Due soon — world-class urgency-coded timeline card
        item {
            val overdueCount = dueSoon.count { it.dueEpochDay < today }
            val totalDueSoon = dueSoon.size + dueSoonCards.size + expiringRewards.size

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // External section header for crisp editorial hierarchy
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    when {
                                        overdueCount > 0 -> colors.destructiveMuted
                                        totalDueSoon > 0 -> colors.warningMuted
                                        else -> colors.successMuted
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (totalDueSoon == 0) Icons.Outlined.EventAvailable else Icons.Outlined.NotificationsActive,
                                contentDescription = null,
                                tint = when {
                                    overdueCount > 0 -> colors.destructive
                                    totalDueSoon > 0 -> colors.warning
                                    else -> colors.success
                                },
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Text(
                            text = "Due soon",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.foreground
                        )
                        if (overdueCount > 0) {
                            XBadge(text = "$overdueCount overdue", variant = XBadgeVariant.Destructive)
                        } else if (totalDueSoon > 0) {
                            XBadge(text = "$totalDueSoon due", variant = XBadgeVariant.Warning)
                        }
                    }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable(onClick = onViewAllPlan)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Plan",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                            color = colors.mutedForeground
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                            contentDescription = "Open Plan",
                            tint = colors.mutedForeground,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                if (totalDueSoon == 0) {
                    XCard(contentPadding = 14.dp) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(colors.successMuted),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.CheckCircleOutline,
                                    contentDescription = null,
                                    tint = colors.success,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "All caught up",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = colors.foreground
                                )
                                Text(
                                    text = "No tasks, bills, or reward perks due soon.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.mutedForeground
                                )
                            }
                        }
                    }
                } else {
                    XCard(contentPadding = 6.dp) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            dueSoon.forEach { item ->
                                val accentColor = when {
                                    item.dueEpochDay < today -> colors.destructive
                                    item.dueEpochDay == today -> colors.warning
                                    else -> colors.primary
                                }
                                val badgeText = when {
                                    item.dueEpochDay < today -> "Overdue"
                                    item.dueEpochDay == today -> "Today"
                                    else -> "Tomorrow"
                                }
                                val badgeVariant = when {
                                    item.dueEpochDay < today -> XBadgeVariant.Destructive
                                    item.dueEpochDay == today -> XBadgeVariant.Warning
                                    else -> XBadgeVariant.Secondary
                                }
                                val metaSubtitle = when (item) {
                                    is DueSoonItem.Rem -> "Reminder · ${DateUtils.formatTime12h(item.entity.timeOfDay)}"
                                    is DueSoonItem.Td -> "To-do · ${DateUtils.formatRelativeDay(item.dueEpochDay)}"
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(colors.secondary.copy(alpha = 0.35f))
                                        .clickable {
                                            when (item) {
                                                is DueSoonItem.Rem -> onOpenAdd(
                                                    AddSheetRequest(RuleParser.ManualTab.REMINDER, editReminder = item.entity)
                                                )
                                                is DueSoonItem.Td -> onOpenAdd(
                                                    AddSheetRequest(RuleParser.ManualTab.TODO, editTodo = item.entity)
                                                )
                                            }
                                        }
                                        .padding(start = 6.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(3.dp)
                                            .height(30.dp)
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(accentColor)
                                    )
                                    XCheckbox(
                                        checked = item.done,
                                        onCheckedChange = {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            when (item) {
                                                is DueSoonItem.Rem -> onToggleReminder(item.entity)
                                                is DueSoonItem.Td -> onToggleTodo(item.entity)
                                            }
                                        },
                                        contentDescription = "Mark ${item.title} done"
                                    )
                                    Column(
                                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                                        verticalArrangement = Arrangement.spacedBy(1.dp)
                                    ) {
                                        Text(
                                            text = item.title,
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                fontWeight = FontWeight.Medium,
                                                textDecoration = if (item.done) TextDecoration.LineThrough else TextDecoration.None
                                            ),
                                            color = colors.foreground,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = metaSubtitle,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.mutedForeground,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    XBadge(text = badgeText, variant = badgeVariant)
                                }
                            }

                            // Credit card due-date alerts (MON-02)
                            dueSoonCards.forEach { (acc, info, days) ->
                                val urgent = days <= 1
                                val accentColor = if (urgent) colors.destructive else colors.warning
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(colors.secondary.copy(alpha = 0.35f))
                                        .clickable(onClick = onOpenMoney)
                                        .padding(start = 6.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(3.dp)
                                            .height(30.dp)
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(accentColor)
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(RoundedCornerShape(9.dp))
                                            .background(if (urgent) colors.destructiveMuted else colors.warningMuted),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.CreditCard,
                                            contentDescription = null,
                                            tint = accentColor,
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(1.dp)
                                    ) {
                                        Text(
                                            text = "${acc.name} bill",
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                            color = colors.foreground,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = if (info.outstandingPaise > 0L) {
                                                "Card due · ${MoneyUtils.formatInr(info.outstandingPaise)} outstanding"
                                            } else {
                                                "Card bill due ${info.nextDueEpochDay?.let { DateUtils.formatRelativeDay(it) } ?: ""}"
                                            },
                                            style = MaterialTheme.typography.labelSmall.merge(TabularNumberStyle),
                                            color = colors.mutedForeground,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    XBadge(
                                        text = CreditCardCycleUtils.dueCountdownLabel(days),
                                        variant = if (urgent) XBadgeVariant.Destructive else XBadgeVariant.Warning
                                    )
                                }
                            }

                            // Expiring reward offers
                            expiringRewards.forEach { reward ->
                                val rewardBadge = when (reward.daysLeft) {
                                    0 -> "Ends today"
                                    1 -> "1d left"
                                    else -> "${reward.daysLeft}d left"
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(colors.secondary.copy(alpha = 0.35f))
                                        .clickable(onClick = onOpenRewards)
                                        .padding(start = 6.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(3.dp)
                                            .height(30.dp)
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(colors.warning)
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(RoundedCornerShape(9.dp))
                                            .background(colors.warningMuted),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.CardGiftcard,
                                            contentDescription = null,
                                            tint = colors.warning,
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(1.dp)
                                    ) {
                                        Text(
                                            text = reward.title,
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                            color = colors.foreground,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "Reward · ${reward.cardName}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.mutedForeground,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    XBadge(text = rewardBadge, variant = XBadgeVariant.Warning)
                                }
                            }
                        }
                    }
                }
            }
        }

        // 6. Buy list — crisp checklist module with quick-add & overflow link
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.primary.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ShoppingBag,
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Text(
                            text = "Buy list",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.foreground
                        )
                        if (activeBuyItems.isNotEmpty()) {
                            XBadge(text = "${activeBuyItems.size}", variant = XBadgeVariant.Secondary)
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(colors.secondary)
                                .border(1.dp, colors.border, RoundedCornerShape(9.dp))
                                .clickable { onOpenAdd(AddSheetRequest(RuleParser.ManualTab.BUY)) }
                                .testTag("home_buy_quick_add"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Add,
                                contentDescription = "Add buy item",
                                tint = colors.foreground,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .clickable(onClick = onViewAllBuy)
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "See all",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                                color = colors.mutedForeground
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                                contentDescription = "See all buy items",
                                tint = colors.mutedForeground,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                if (buyPreview.isEmpty()) {
                    XCard(contentPadding = 14.dp) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(colors.muted),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.AddShoppingCart,
                                    contentDescription = null,
                                    tint = colors.mutedForeground,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "Nothing to pick up",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = colors.foreground
                                )
                                Text(
                                    text = "Jot down groceries or things to buy later.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.mutedForeground
                                )
                            }
                            XButton(
                                onClick = { onOpenAdd(AddSheetRequest(RuleParser.ManualTab.BUY)) },
                                variant = XButtonVariant.Outline,
                                size = XButtonSize.Sm
                            ) {
                                Text("Add")
                            }
                        }
                    }
                } else {
                    XCard(contentPadding = 6.dp) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            buyPreview.forEach { buy ->
                                val (dueLabel, dueVariant) = when (buy.dueType) {
                                    BuyDueType.TODAY -> "Today" to XBadgeVariant.Warning
                                    BuyDueType.WEEK -> "This week" to XBadgeVariant.Secondary
                                    BuyDueType.MONTH -> "This month" to XBadgeVariant.Outline
                                    BuyDueType.DATE -> (buy.dueEpochDay?.let { DateUtils.formatRelativeDay(it) } ?: "") to XBadgeVariant.Outline
                                    else -> "" to XBadgeVariant.Outline
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(colors.secondary.copy(alpha = 0.35f))
                                        .clickable {
                                            onOpenAdd(AddSheetRequest(RuleParser.ManualTab.BUY, editBuyItem = buy))
                                        }
                                        .padding(start = 4.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    XCheckbox(
                                        checked = buy.done,
                                        onCheckedChange = {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onToggleBuy(buy)
                                        },
                                        contentDescription = "Mark ${buy.name} bought"
                                    )
                                    Text(
                                        text = buy.name,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                        color = colors.foreground,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                                    )
                                    if (dueLabel.isNotBlank()) {
                                        XBadge(text = dueLabel, variant = dueVariant)
                                    }
                                }
                            }
                            val remaining = activeBuyItems.size - buyPreview.size
                            if (remaining > 0) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable(onClick = onViewAllBuy)
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Text(
                                        text = "+$remaining more ${if (remaining == 1) "item" else "items"} in Buy list",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                                        color = colors.primary
                                    )
                                    Spacer(Modifier.width(2.dp))
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                                        contentDescription = null,
                                        tint = colors.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
