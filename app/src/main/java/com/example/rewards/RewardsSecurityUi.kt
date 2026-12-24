package com.example.rewards

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import android.view.WindowManager
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

/**
 * Applies [WindowManager.LayoutParams.FLAG_SECURE] to both the hosting [Activity] window
 * and the current Compose [DialogWindowProvider] window (when inside a sheet/dialog),
 * preventing screenshots and screen recording while coupon codes are shown or entered.
 */
@Composable
fun SecureCodeScreenEffect() {
    val context = LocalContext.current
    val view = LocalView.current

    DisposableEffect(view) {
        val activityWindow = context.findActivity()?.window
        val dialogWindow = (view.parent as? DialogWindowProvider)?.window

        val hadFlagOnActivity = activityWindow != null &&
            (activityWindow.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0

        dialogWindow?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        activityWindow?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)

        onDispose {
            dialogWindow?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            if (!hadFlagOnActivity) {
                activityWindow?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }
}

/**
 * Prompts the user with [BiometricPrompt] (fingerprint, face, or device PIN/pattern)
 * before decrypting and revealing a stored reward code.
 */
fun authenticateToRevealCode(
    context: Context,
    onAuthenticated: () -> Unit,
    onError: (String) -> Unit
) {
    authenticateSensitiveAction(
        context = context,
        title = "Reveal reward code",
        subtitle = "Authenticate to view code for 30 seconds",
        noScreenLockMessage = "Set a screen lock PIN or fingerprint in Android Settings to reveal saved codes.",
        allowWithoutEnrollment = false,
        onAuthenticated = onAuthenticated,
        onError = onError
    )
}

/**
 * Prompts the user with [BiometricPrompt] before exporting decrypted reward codes into a JSON backup.
 * If no screen lock is configured on the device, proceeds cleanly instead of blocking export.
 */
fun authenticateToExportCodes(
    context: Context,
    onAuthenticated: () -> Unit,
    onError: (String) -> Unit
) {
    authenticateSensitiveAction(
        context = context,
        title = "Export reward codes",
        subtitle = "Confirm fingerprint or device PIN to include coupon codes in JSON backup",
        noScreenLockMessage = "Set a screen lock PIN or fingerprint in Android Settings to export saved reward codes.",
        allowWithoutEnrollment = true,
        onAuthenticated = onAuthenticated,
        onError = onError
    )
}

private fun authenticateSensitiveAction(
    context: Context,
    title: String,
    subtitle: String,
    noScreenLockMessage: String,
    allowWithoutEnrollment: Boolean,
    onAuthenticated: () -> Unit,
    onError: (String) -> Unit
) {
    val activity = context.findFragmentActivity()
    if (activity == null) {
        if (allowWithoutEnrollment) {
            onAuthenticated()
        } else {
            onError("Unable to open biometric prompt right now.")
        }
        return
    }

    val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or
        BiometricManager.Authenticators.BIOMETRIC_WEAK or
        BiometricManager.Authenticators.DEVICE_CREDENTIAL

    val status = BiometricManager.from(activity).canAuthenticate(authenticators)
    if (status != BiometricManager.BIOMETRIC_SUCCESS) {
        if (allowWithoutEnrollment && (
                status == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED ||
                    status == BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE ||
                    status == BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE
                )
        ) {
            onAuthenticated()
        } else {
            onError(noScreenLockMessage)
        }
        return
    }

    val executor = ContextCompat.getMainExecutor(activity)
    val prompt = BiometricPrompt(
        activity,
        executor,
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                onAuthenticated()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                if (errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                    errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON &&
                    errorCode != BiometricPrompt.ERROR_CANCELED
                ) {
                    onError(errString.toString())
                }
            }

            override fun onAuthenticationFailed() {
                onError("Not recognized. Try again or use device PIN.")
            }
        }
    )

    val info = BiometricPrompt.PromptInfo.Builder()
        .setTitle(title)
        .setSubtitle(subtitle)
        .setAllowedAuthenticators(authenticators)
        .build()

    runCatching { prompt.authenticate(info) }
        .onFailure { onError("Authentication prompt unavailable.") }
}

private val clipboardHandler by lazy { Handler(Looper.getMainLooper()) }
private var pendingClipboardClear: Runnable? = null

/** Copies sensitive reward code text, marks EXTRA_IS_SENSITIVE on Android 13+, and clears after 45s. */
fun copySensitiveCodeText(context: Context, text: String, autoClearMs: Long = 45_000L) {
    val appCtx = context.applicationContext
    val cm = appCtx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    val clip = ClipData.newPlainText("Reward code", text)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        clip.description.extras = PersistableBundle().apply {
            putBoolean("android.content.extra.IS_SENSITIVE", true)
        }
    }
    cm.setPrimaryClip(clip)
    pendingClipboardClear?.let { clipboardHandler.removeCallbacks(it) }
    val clearTask = Runnable {
        runCatching {
            val current = cm.primaryClip?.getItemAt(0)?.text?.toString()
            if (current == text) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    cm.clearPrimaryClip()
                } else {
                    cm.setPrimaryClip(ClipData.newPlainText("", ""))
                }
            }
        }
    }
    pendingClipboardClear = clearTask
    clipboardHandler.postDelayed(clearTask, autoClearMs)
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private tailrec fun Context.findFragmentActivity(): FragmentActivity? = when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.findFragmentActivity()
    else -> null
}
