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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Stop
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.ui.components.XButton
import com.example.ui.components.XButtonSize
import com.example.ui.components.XButtonVariant
import com.example.ui.components.XCard
import com.example.ui.components.XSeparator
import com.example.ui.components.XTextarea
import com.example.ui.theme.XTheme

@Composable
internal fun HomeVoiceComposerCard(
    onSubmitComposer: (String, Boolean) -> Unit,
    onToast: (String) -> Unit
) {
    val colors = XTheme.colors
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current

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
