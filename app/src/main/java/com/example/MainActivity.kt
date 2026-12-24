package com.example

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.example.ai.configureAppCheck
import com.example.platform.NotificationConstants
import com.example.ui.XTrackAppRoot
import com.example.ui.XTrackViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {

    private val viewModel: XTrackViewModel by viewModels()

    private var isLocked by mutableStateOf(false)
    private var lockError by mutableStateOf<String?>(null)
    private var lastBackgroundedAt by mutableStateOf(0L)
    private var pendingDeepLinkInbox by mutableStateOf(false)
    private var pendingDeepLinkPlan by mutableStateOf(false)
    private var pendingDeepLinkRewards by mutableStateOf(false)
    private var pendingDeepLinkAutoCapture by mutableStateOf(false)
    private var pendingDeepLinkReminderId by mutableStateOf<Long?>(null)
    private var pendingSharedText by mutableStateOf<String?>(null)
    private var pendingSharedImageUri by mutableStateOf<Uri?>(null)
    private var pendingSharedImageHint by mutableStateOf<String?>(null)
    private var pendingTriggerVoiceBrainDump by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent BEFORE any UI, ViewModel, or Firebase calls
        configureAppCheck(this, intent)

        // Hide app contents in recent apps switcher on release builds.
        // Avoid setting FLAG_SECURE in debug builds so streaming preview / virtual displays render normally.
        if (!BuildConfig.DEBUG) {
            window.setFlags(
                WindowManager.LayoutParams.FLAG_SECURE,
                WindowManager.LayoutParams.FLAG_SECURE
            )
        }
        enableEdgeToEdge()

        handleNotificationIntent(intent)

        // Sync app lock state immediately before setContent so LockScreen shows on frame 0 without flashing Home
        val fastPrefs = (application as XTrackApp).container.prefs
        if (fastPrefs.isAppLockEnabledSync()) {
            isLocked = true
        }
        lifecycleScope.launch {
            val prefs = fastPrefs.prefsFlow.first()
            if (prefs.appLockEnabled) {
                isLocked = true
            }
        }

        setContent {
            XTrackAppRoot(
                viewModel = viewModel,
                isLocked = isLocked,
                lockError = lockError,
                onRequestUnlock = { triggerBiometricPrompt() },
                pendingDeepLinkInbox = pendingDeepLinkInbox,
                pendingDeepLinkPlan = pendingDeepLinkPlan,
                pendingDeepLinkRewards = pendingDeepLinkRewards,
                pendingDeepLinkAutoCapture = pendingDeepLinkAutoCapture,
                pendingDeepLinkReminderId = pendingDeepLinkReminderId,
                pendingSharedText = pendingSharedText,
                pendingSharedImageUri = pendingSharedImageUri,
                pendingSharedImageHint = pendingSharedImageHint,
                pendingTriggerVoiceBrainDump = pendingTriggerVoiceBrainDump,
                onDeepLinksConsumed = {
                    pendingDeepLinkInbox = false
                    pendingDeepLinkPlan = false
                    pendingDeepLinkRewards = false
                    pendingDeepLinkAutoCapture = false
                    pendingDeepLinkReminderId = null
                    pendingSharedText = null
                    pendingSharedImageUri = null
                    pendingSharedImageHint = null
                    pendingTriggerVoiceBrainDump = false
                }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleNotificationIntent(intent)
    }

    override fun onStop() {
        super.onStop()
        lastBackgroundedAt = System.currentTimeMillis()
    }

    override fun onStart() {
        super.onStart()
        val prefs = viewModel.uiState.value.prefs
        if (prefs.appLockEnabled && lastBackgroundedAt > 0L) {
            val elapsed = System.currentTimeMillis() - lastBackgroundedAt
            if (elapsed >= prefs.lockTimeout.millis) {
                (application as XTrackApp).container.prefs.clearCachedApiKey()
                isLocked = true
            }
        }
    }

    private fun handleNotificationIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.action == "com.example.action.BRAIN_DUMP") {
            pendingTriggerVoiceBrainDump = true
            return
        }
        if (intent.action == Intent.ACTION_SEND) {
            val mime = intent.type.orEmpty()
            if (mime.startsWith("image/")) {
                val streamUri = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                val caption = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()
                if (streamUri != null) {
                    pendingSharedImageUri = streamUri
                    pendingSharedImageHint = caption
                }
            } else if (mime.startsWith("text/")) {
                val shared = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()
                if (!shared.isNullOrEmpty()) {
                    pendingSharedText = shared
                }
            }
            return
        }
        if (intent.getBooleanExtra(NotificationConstants.EXTRA_OPEN_INBOX, false)) {
            pendingDeepLinkInbox = true
        }
        if (intent.getBooleanExtra(NotificationConstants.EXTRA_OPEN_PLAN, false)) {
            pendingDeepLinkPlan = true
        }
        if (intent.getBooleanExtra(NotificationConstants.EXTRA_OPEN_REWARDS, false)) {
            pendingDeepLinkRewards = true
        }
        if (intent.getBooleanExtra(NotificationConstants.EXTRA_OPEN_AUTO_CAPTURE, false)) {
            pendingDeepLinkAutoCapture = true
        }
        val remId = intent.getLongExtra(NotificationConstants.EXTRA_OPEN_REMINDER_ID, -1L)
        if (remId > 0L) {
            pendingDeepLinkReminderId = remId
        }
    }

    private fun triggerBiometricPrompt() {
        lockError = null
        val bm = BiometricManager.from(this)
        val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.BIOMETRIC_WEAK or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL

        val canAuth = bm.canAuthenticate(authenticators)
        if (canAuth != BiometricManager.BIOMETRIC_SUCCESS) {
            // Device has no biometric or PIN enrolled; unlock safely so user is not trapped
            isLocked = false
            viewModel.emitToast("Set a device PIN or fingerprint in Android Settings to lock xTrack.")
            return
        }

        val executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(
            this,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    isLocked = false
                    lockError = null
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                        errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON
                    ) {
                        lockError = errString.toString()
                    }
                }

                override fun onAuthenticationFailed() {
                    lockError = "Not recognized. Try again or use device PIN."
                }
            }
        )

        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock xTrack")
            .setSubtitle("Use fingerprint or device PIN")
            .setAllowedAuthenticators(authenticators)
            .build()

        runCatching { prompt.authenticate(promptInfo) }.onFailure {
            lockError = "Authentication prompt unavailable. Tap Unlock to retry."
        }
    }
}
