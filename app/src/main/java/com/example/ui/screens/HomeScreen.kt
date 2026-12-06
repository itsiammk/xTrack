package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.AddShoppingCart
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.ai.RuleParser
import com.example.data.local.AccountType
import com.example.data.local.BuyDueType
import com.example.data.local.BuyItemEntity
import com.example.data.local.ReminderEntity
import com.example.data.local.TodoEntity
import com.example.data.local.TransactionType
import com.example.domain.util.DateUtils
import com.example.domain.util.MoneyUtils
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
    onOpenAdd: (AddSheetRequest) -> Unit,
    onToggleReminder: (ReminderEntity) -> Unit,
    onToggleTodo: (TodoEntity) -> Unit,
    onToggleBuy: (BuyItemEntity) -> Unit,
    onViewAllBuy: () -> Unit,
    onToast: (String) -> Unit
) {
    val colors = XTheme.colors
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val today = remember(state.transactions.size, state.reminders.size) { DateUtils.todayEpochDay() }

    var composerText by rememberSaveable { mutableStateOf("") }
    var capturedViaVoice by rememberSaveable { mutableStateOf(false) }
    var isListening by remember { mutableStateOf(false) }
    var preVoicePrefix by remember { mutableStateOf("") }

    // SpeechRecognizer setup
    val speechRecognizer = remember {
        if (SpeechRecognizer.isRecognitionAvailable(context)) {
            SpeechRecognizer.createSpeechRecognizer(context)
        } else null
    }

    DisposableEffect(speechRecognizer) {
        onDispose {
            runCatching { speechRecognizer?.destroy() }
        }
    }

    fun startVoiceRecognition() {
        if (!state.isOnline || speechRecognizer == null) {
            onToast(context.getString(R.string.voice_offline_toast))
            return
        }
        preVoicePrefix = composerText.trim()
        speechRecognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { isListening = true }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { isListening = false }
            override fun onError(error: Int) {
                isListening = false
                if (error == SpeechRecognizer.ERROR_NETWORK || error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT) {
                    onToast(context.getString(R.string.voice_offline_toast))
                }
            }
            override fun onResults(results: Bundle?) {
                isListening = false
                val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                if (spoken.isNotBlank()) {
                    composerText = if (preVoicePrefix.isBlank()) spoken else "$preVoicePrefix $spoken"
                    capturedViaVoice = true
                }
            }
            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                if (partial.isNotBlank()) {
                    composerText = if (preVoicePrefix.isBlank()) partial else "$preVoicePrefix $partial"
                    capturedViaVoice = true
                }
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        }
        isListening = true
        runCatching { speechRecognizer.startListening(intent) }.onFailure {
            isListening = false
            onToast(context.getString(R.string.voice_offline_toast))
        }
    }

    val audioPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startVoiceRecognition()
        else onToast("Microphone permission denied. Type instead.")
    }

    fun toggleMic() {
        if (isListening) {
            runCatching { speechRecognizer?.stopListening() }
            isListening = false
            return
        }
        val hasPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (hasPerm) startVoiceRecognition() else audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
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

    // Buy preview: top 3 active items for this week/month/today
    val buyPreview = remember(state.buyItems) {
        state.buyItems.filter { !it.done }
            .sortedBy {
                when (it.dueType) {
                    BuyDueType.TODAY -> 0
                    BuyDueType.WEEK -> 1
                    BuyDueType.MONTH -> 2
                    BuyDueType.DATE -> 3
                    else -> 4
                }
            }.take(3)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(colors.background),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.foreground
                    )
                    Text(
                        text = DateUtils.formatHeaderDate(today),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.mutedForeground
                    )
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
            val pulseTransition = rememberInfiniteTransition(label = "mic_pulse")
            val pulseScale by pulseTransition.animateFloat(
                initialValue = 1f,
                targetValue = 1.14f,
                animationSpec = infiniteRepeatable(tween(550), RepeatMode.Reverse),
                label = "mic_scale"
            )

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
                AnimatedVisibility(visible = isListening) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(colors.muted)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .scale(pulseScale)
                                .clip(CircleShape)
                                .background(colors.destructive)
                        )
                        Text(
                            text = "Listening… tap stop when done",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.foreground
                        )
                    }
                }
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
                            onClick = { toggleMic() },
                            variant = if (isListening) XButtonVariant.Destructive else XButtonVariant.Outline,
                            size = XButtonSize.Icon,
                            modifier = Modifier
                                .scale(if (isListening) pulseScale else 1f)
                                .testTag("mic_button")
                        ) {
                            Icon(
                                imageVector = if (isListening) Icons.Outlined.Stop else Icons.Outlined.Mic,
                                contentDescription = if (isListening) "Stop voice input" else "Start voice input",
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Text(
                            text = stringResource(R.string.composer_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.mutedForeground,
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

        // 5. Due soon (ONLY overdue + today + tomorrow)
        item {
            XCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Due soon", style = MaterialTheme.typography.titleMedium, color = colors.foreground)
                    if (dueSoon.isNotEmpty()) {
                        XBadge(text = "${dueSoon.size}", variant = XBadgeVariant.Secondary)
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (dueSoon.isEmpty()) {
                    Text(
                        text = "Nothing due today or tomorrow. You're clear.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.mutedForeground,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                } else {
                    dueSoon.forEachIndexed { idx, item ->
                        if (idx > 0) XSeparator()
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
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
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
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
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
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    textDecoration = if (item.done) TextDecoration.LineThrough else TextDecoration.None
                                ),
                                color = colors.foreground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            )
                            XBadge(text = badgeText, variant = badgeVariant)
                        }
                    }
                }
            }
        }

        // 6. Buy list preview (top 3)
        item {
            XCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Buy list", style = MaterialTheme.typography.titleMedium, color = colors.foreground)
                    Text(
                        text = "View all",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.mutedForeground,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(onClick = onViewAllBuy)
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                    )
                }
                Spacer(Modifier.height(6.dp))
                if (buyPreview.isEmpty()) {
                    Text(
                        text = "Nothing on your buy list yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.mutedForeground,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                } else {
                    buyPreview.forEachIndexed { idx, buy ->
                        if (idx > 0) XSeparator()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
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
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.foreground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            )
                            val dueLabel = when (buy.dueType) {
                                BuyDueType.TODAY -> "Today"
                                BuyDueType.WEEK -> "This week"
                                BuyDueType.MONTH -> "This month"
                                BuyDueType.DATE -> buy.dueEpochDay?.let { DateUtils.formatRelativeDay(it) } ?: ""
                                else -> ""
                            }
                            if (dueLabel.isNotBlank()) {
                                XBadge(text = dueLabel, variant = XBadgeVariant.Outline)
                            }
                        }
                    }
                }
            }
        }
    }
}
