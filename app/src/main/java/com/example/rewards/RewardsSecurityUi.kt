package com.example.rewards

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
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
import com.example.BuildConfig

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
        if (BuildConfig.DEBUG) {
            // Avoid setting FLAG_SECURE in debug builds so streaming preview / virtual displays render normally.
            return@DisposableEffect onDispose {}
        }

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

/** Copies sensitive reward code text and marks the clipboard entry as sensitive on Android 13+. */
fun copySensitiveCodeText(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    val clip = ClipData.newPlainText("Reward code", text)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        clip.description.extras = PersistableBundle().apply {
            putBoolean("android.content.extra.IS_SENSITIVE", true)
        }
    }
    cm.setPrimaryClip(clip)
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
