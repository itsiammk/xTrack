package com.example.ui.screens

import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.ai.HybridLocalParser
import com.example.ui.components.XButton
import com.example.ui.components.XButtonSize
import com.example.ui.components.XButtonVariant
import com.example.ui.components.XCard
import com.example.ui.components.XSeparator
import com.example.ui.components.XShimmerBar
import com.example.ui.components.XTextarea
import com.example.ui.components.rememberXHaptics
import com.example.ui.theme.XTheme

private val sampleComposerPrompts = listOf(
    "Spent 250 on petrol",
    "Rahul ko 5000 udhaar diye",
    "Kal 10 baje electricity bill",
    "How much spent on food?"
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun HomeVoiceComposerCard(
    onSubmitComposer: (String, Boolean) -> Unit,
    onToast: (String) -> Unit,
    isParsingInForeground: Boolean = false,
    waitingInboxCount: Int = 0,
    inboxSummary: com.example.domain.InboxSummary? = null,
    isOnline: Boolean = true,
    activeModelLabel: String = "Gemini 3.5 Flash Lite",
    onOpenInbox: () -> Unit = {},
    voiceLanguageTag: String = "en-IN",
    onToggleVoiceLanguage: (String) -> Unit = {},
    onPickReceiptImage: (() -> Unit)? = null,
    onAskAiDirect: ((String) -> Unit)? = null,
    onOpenAskAi: (() -> Unit)? = null,
    triggerVoiceNonce: Int = 0,
    compactDock: Boolean = false
) {
    val colors = XTheme.colors
    val context = LocalContext.current
    val xHaptics = rememberXHaptics()

    var composerText by rememberSaveable { mutableStateOf("") }
    var lastSubmittedText by rememberSaveable { mutableStateOf("") }
    var capturedViaVoice by rememberSaveable { mutableStateOf(false) }
    var isFocused by remember { mutableStateOf(false) }
    var isListeningInline by remember { mutableStateOf(false) }
    var moreMenuExpanded by remember { mutableStateOf(false) }
    var partialSpeech by remember { mutableStateOf("") }
    var rawRms by remember { mutableFloatStateOf(0f) }
    val smoothedRms by animateFloatAsState(
        targetValue = if (isListeningInline) rawRms else 0f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 420f),
        label = "mic_rms_pulse"
    )
    val activeRecognizer = remember { mutableStateOf<SpeechRecognizer?>(null) }
    val isQuestionIntent = remember(composerText) {
        HybridLocalParser.looksLikeDataQuestion(composerText)
    }

    fun submitCurrent() {
        val txt = composerText.trim()
        if (txt.isNotEmpty()) {
            xHaptics.confirm()
            lastSubmittedText = txt
            if (isQuestionIntent && onAskAiDirect != null) {
                onAskAiDirect(txt)
            } else {
                onSubmitComposer(txt, capturedViaVoice)
            }
            composerText = ""
            capturedViaVoice = false
        }
    }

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
        rawRms = 0f
        if (rec != null) {
            runCatching { rec.stopListening() }
            runCatching { rec.cancel() }
            runCatching { rec.destroy() }
        }
    }

    DisposableEffect(Unit) {
        onDispose { stopInlineRecognizer() }
    }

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

            override fun onRmsChanged(rmsdB: Float) {
                rawRms = ((rmsdB + 2f) / 10f).coerceIn(0f, 1f)
            }

            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() {
                rawRms = 0f
            }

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
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, voiceLanguageTag.ifBlank { "en-IN" })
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
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, voiceLanguageTag.ifBlank { "en-IN" })
            putExtra(
                RecognizerIntent.EXTRA_PROMPT,
                if (voiceLanguageTag.startsWith("hi")) "Hinglish / Hindi mein boliye…" else "Speak in Hinglish or English…"
            )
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

    LaunchedEffect(triggerVoiceNonce) {
        if (triggerVoiceNonce > 0) {
            launchVoiceInput()
        }
    }

    val isExpanded = isFocused || composerText.isNotBlank() || isListeningInline
    val dimens = XTheme.dimens

    Column(verticalArrangement = Arrangement.spacedBy((6f * dimens.scale).dp)) {
        // Live in-place choreography: keep user's text context + shimmering draft preview visible while parsing.
        AnimatedVisibility(
            visible = isParsingInForeground || waitingInboxCount > 0,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            val statusShape = RoundedCornerShape(dimens.cardRadius)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(statusShape)
                    .background(if (!isOnline && waitingInboxCount > 0) colors.warningMuted else colors.card.copy(alpha = 0.94f))
                    .border(
                        0.75.dp,
                        if (!isOnline && waitingInboxCount > 0) colors.warning.copy(alpha = 0.35f) else colors.border.copy(alpha = 0.72f),
                        statusShape
                    )
                    .clickable(onClick = onOpenInbox)
                    .padding(horizontal = dimens.cardPadding, vertical = 10.dp)
                    .testTag("composer_status_strip"),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isParsingInForeground) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(dimens.itemSpacing)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = colors.primary
                        )
                        Text(
                            text = if (lastSubmittedText.isNotBlank()) "Drafting “$lastSubmittedText”" else "Parsing with $activeModelLabel…",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                            color = colors.foreground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "Inbox",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.primary
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        XShimmerBar(widthFraction = 0.42f, height = 10.dp, modifier = Modifier.weight(1f))
                        XShimmerBar(widthFraction = 0.28f, height = 10.dp)
                        XShimmerBar(widthFraction = 0.20f, height = 10.dp)
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 28.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(dimens.itemSpacing)
                    ) {
                        if (!isOnline) {
                            Icon(
                                imageVector = Icons.Outlined.CloudOff,
                                contentDescription = null,
                                tint = colors.warning,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        val effectiveWaiting = inboxSummary?.waitingCount ?: waitingInboxCount
                        val waitingLabel = when {
                            !isOnline -> "$effectiveWaiting saved offline · parses when online"
                            inboxSummary != null && inboxSummary.waitingCount > 0 ->
                                "${inboxSummary.waitingCount} waiting to parse${if (inboxSummary.readyToReviewCount > 0) " · ${inboxSummary.readyToReviewCount} ready" else ""}"
                            else -> "$effectiveWaiting ${if (effectiveWaiting == 1) "entry" else "entries"} waiting in Inbox"
                        }
                        Text(
                            text = waitingLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.foreground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "Inbox",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.primary
                        )
                    }
                }
            }
        }

        XCard(contentPadding = 0.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = dimens.itemSpacing, vertical = if (compactDock) 6.dp else dimens.tightSpacing),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy((6f * dimens.scale).dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (isListeningInline) {
                        Box(
                            modifier = Modifier
                                .size((44f * dimens.scale).dp)
                                .graphicsLayer {
                                    val pulse = 1.0f + smoothedRms * 0.28f
                                    scaleX = pulse
                                    scaleY = pulse
                                }
                                .clip(CircleShape)
                                .background(colors.destructive.copy(alpha = 0.14f + smoothedRms * 0.18f))
                                .border(
                                    1.5.dp,
                                    colors.destructive.copy(alpha = 0.45f + smoothedRms * 0.35f),
                                    CircleShape
                                )
                        )
                    }
                    val micShape = RoundedCornerShape(dimens.controlRadius)
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .clip(micShape)
                            .background(if (isListeningInline) colors.destructive else colors.secondary.copy(alpha = 0.72f))
                            .border(
                                0.75.dp,
                                if (isListeningInline) colors.destructive else colors.border.copy(alpha = 0.72f),
                                micShape
                            )
                            .combinedClickable(
                                onClick = {
                                    xHaptics.tick()
                                    launchVoiceInput()
                                },
                                onLongClick = {
                                    xHaptics.confirm()
                                    if (!isListeningInline) launchVoiceInput() else stopInlineRecognizer()
                                }
                            )
                            .testTag("mic_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isListeningInline) Icons.Outlined.Stop else Icons.Outlined.Mic,
                            contentDescription = if (isListeningInline) "Stop listening" else "Tap or hold to speak",
                            tint = if (isListeningInline) colors.destructiveForeground else colors.foreground,
                            modifier = Modifier.size(dimens.iconMd)
                        )
                    }
                }

                XTextarea(
                    value = composerText,
                    onValueChange = {
                        composerText = it
                        if (it.isBlank()) capturedViaVoice = false
                    },
                    placeholder = when {
                        isListeningInline && partialSpeech.isNotBlank() -> partialSpeech
                        isListeningInline -> "Listening…"
                        else -> stringResource(R.string.composer_placeholder)
                    },
                    minHeight = (20f * dimens.scale).dp,
                    maxLines = if (isExpanded) 4 else 2,
                    borderless = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { submitCurrent() }),
                    inputModifier = Modifier.onFocusChanged { isFocused = it.isFocused },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("composer_input")
                )

                AnimatedVisibility(
                    visible = composerText.isNotBlank(),
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    XButton(
                        onClick = { submitCurrent() },
                        enabled = composerText.isNotBlank(),
                        size = XButtonSize.Sm,
                        modifier = Modifier.testTag("send_button")
                    ) {
                        Icon(
                            imageVector = if (isQuestionIntent) Icons.Outlined.AutoAwesome else Icons.AutoMirrored.Outlined.Send,
                            contentDescription = if (isQuestionIntent) "Ask xTrack AI" else "Send to Inbox",
                            modifier = Modifier.size(dimens.iconSm)
                        )
                    }
                }
            }

            // Compact capture toolbar: most-used actions directly visible, less-used inside More menu.
            AnimatedVisibility(
                visible = !compactDock || isExpanded,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                val isHindi = voiceLanguageTag.startsWith("hi", ignoreCase = true)
                fun pasteFromClipboard() {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    val clip = cm?.takeIf { it.hasPrimaryClip() }
                        ?.primaryClip
                        ?.takeIf { it.itemCount > 0 }
                        ?.getItemAt(0)
                        ?.coerceToText(context)
                        ?.toString()
                        ?.trim()
                        .orEmpty()
                    if (clip.isBlank()) {
                        onToast("Clipboard is empty")
                    } else {
                        xHaptics.tick()
                        composerText = clip
                        capturedViaVoice = false
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = dimens.itemSpacing)
                        .padding(bottom = (4f * dimens.scale).dp)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy((6f * dimens.scale).dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onOpenAskAi != null) {
                        ComposerToolbarPill(
                            icon = Icons.Outlined.AutoAwesome,
                            label = "Ask AI",
                            contentDescription = "Ask xTrack AI",
                            highlighted = true,
                            modifier = Modifier.testTag("quick_chip_ask_ai"),
                            onClick = {
                                xHaptics.tick()
                                onOpenAskAi()
                            }
                        )
                    }
                    if (onPickReceiptImage != null) {
                        ComposerToolbarPill(
                            icon = Icons.Outlined.ReceiptLong,
                            label = "Scan receipt",
                            contentDescription = "Pick receipt or payment screenshot",
                            modifier = Modifier.testTag("composer_scan_receipt_pill"),
                            onClick = {
                                xHaptics.tick()
                                onPickReceiptImage()
                            }
                        )
                    }
                    Box {
                        ComposerToolbarPill(
                            icon = Icons.Outlined.MoreHoriz,
                            label = "More",
                            contentDescription = "More capture options",
                            modifier = Modifier.testTag("composer_more_button"),
                            onClick = {
                                xHaptics.tick()
                                moreMenuExpanded = true
                            }
                        )
                        DropdownMenu(
                            expanded = moreMenuExpanded,
                            onDismissRequest = { moreMenuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(if (isHindi) "Voice language: HI-IN (Switch to EN-IN)" else "Voice language: EN-IN (Switch to HI-IN)")
                                },
                                leadingIcon = {
                                    Icon(Icons.Outlined.Language, contentDescription = null, modifier = Modifier.size(18.dp))
                                },
                                modifier = Modifier.testTag("composer_voice_lang_pill"),
                                onClick = {
                                    moreMenuExpanded = false
                                    val next = if (isHindi) "en-IN" else "hi-IN"
                                    onToggleVoiceLanguage(next)
                                    onToast(
                                        if (next == "hi-IN") "Voice language: Hindi / Hinglish (hi-IN)"
                                        else "Voice language: Indian English (en-IN)"
                                    )
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Smart paste") },
                                leadingIcon = {
                                    Icon(Icons.Outlined.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                                },
                                modifier = Modifier.testTag("composer_smart_paste_pill"),
                                onClick = {
                                    moreMenuExpanded = false
                                    pasteFromClipboard()
                                }
                            )
                            if (onPickReceiptImage != null) {
                                DropdownMenuItem(
                                    text = { Text("Screenshot import") },
                                    leadingIcon = {
                                        Icon(Icons.Outlined.ReceiptLong, contentDescription = null, modifier = Modifier.size(18.dp))
                                    },
                                    modifier = Modifier.testTag("composer_screenshot_import_item"),
                                    onClick = {
                                        moreMenuExpanded = false
                                        onPickReceiptImage()
                                    }
                                )
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = isExpanded && composerText.isBlank() && !isListeningInline,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = dimens.itemSpacing, end = dimens.itemSpacing, bottom = (6f * dimens.scale).dp)
                ) {
                    XSeparator(modifier = Modifier.padding(vertical = (2f * dimens.scale).dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy((6f * dimens.scale).dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        sampleComposerPrompts.forEach { sample ->
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable {
                                        xHaptics.tick()
                                        composerText = sample
                                        capturedViaVoice = false
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = (28f * dimens.scale).dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(colors.secondary.copy(alpha = 0.72f))
                                        .border(1.dp, colors.border.copy(alpha = 0.85f), RoundedCornerShape(999.dp))
                                        .padding(horizontal = dimens.chipHorizontalPad, vertical = dimens.tightSpacing),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = sample,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.mutedForeground,
                                        maxLines = 1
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

@Composable
private fun ComposerToolbarPill(
    icon: ImageVector,
    label: String,
    contentDescription: String,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    onClick: () -> Unit
) {
    val colors = XTheme.colors
    val dimens = XTheme.dimens
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .defaultMinSize(minHeight = (28f * dimens.scale).dp)
                .clip(RoundedCornerShape(999.dp))
                .background(if (highlighted) colors.primary.copy(alpha = 0.14f) else colors.secondary.copy(alpha = 0.65f))
                .border(
                    1.dp,
                    if (highlighted) colors.primary.copy(alpha = 0.45f) else colors.border.copy(alpha = 0.85f),
                    RoundedCornerShape(999.dp)
                )
                .padding(horizontal = dimens.chipHorizontalPad, vertical = dimens.tightSpacing),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = colors.primary,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = if (highlighted) colors.primary else colors.foreground,
                maxLines = 1
            )
        }
    }
}
