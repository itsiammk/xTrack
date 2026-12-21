package com.example.platform

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import com.example.XTrackApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Optional notification capture service for UPI/bank apps and RCS messages (GPay, PhonePe, Paytm, CRED, banks).
 * Strictly gated by user toggle [prefs.smsNotificationCaptureEnabled] and Android's explicit Notification Access grant.
 * All captures flow through the exact same Inbox-first dedup pipeline as SMS.
 */
class XTrackNotificationListener : NotificationListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val pkg = sbn?.packageName ?: return
        val label = SUPPORTED_PACKAGES[pkg] ?: return
        val extras = sbn.notification?.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val body = listOf(title, bigText.ifBlank { text })
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(" — ")
            .trim()
        if (body.length < 12) return

        val postedAt = sbn.postTime.takeIf { it > 0L } ?: System.currentTimeMillis()
        scope.launch {
            val container = (applicationContext as? XTrackApp)?.container ?: return@launch
            val prefs = container.prefs.getCurrent()
            if (!prefs.smsNotificationCaptureEnabled) return@launch
            container.smsProcessorPipeline.processIncomingSms(
                sender = label,
                body = body,
                receivedAtMillis = postedAt,
                requireAutoCaptureEnabled = false,
                notifySummary = true,
                allowGeminiFallback = false,
                source = "NOTIFICATION",
                channel = "NOTIFICATION"
            )
        }
    }

    companion object {
        val SUPPORTED_PACKAGES = mapOf(
            "com.google.android.apps.nbu.paisa.user" to "GPAY",
            "com.phonepe.app" to "PHONEPE",
            "net.one97.paytm" to "PAYTM",
            "com.dreamplug.androidapp" to "CRED",
            "com.snapwork.hdfc" to "HDFCBK",
            "com.hdfcbank.payzapp" to "HDFCBK",
            "com.csam.icici.bank.imobile" to "ICICIB",
            "com.sbi.lotusintouch" to "SBIINB",
            "com.sbi.upi" to "SBIUPI",
            "com.axis.mobile" to "AXISBK",
            "com.msf.kbank.mobile" to "KOTAKB",
            "com.epifi.paisa" to "FIMONEY",
            "money.jupiter" to "JUPITER",
            "in.amazon.mShop.android.shopping" to "AMAZONPAY",
            "com.onecard.app" to "ONECARD",
            "com.google.android.apps.messaging" to "RCS"
        )

        fun isEnabled(context: Context): Boolean {
            return NotificationManagerCompat.getEnabledListenerPackages(context)
                .contains(context.packageName)
        }

        fun openSettings(context: Context): Boolean {
            val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return runCatching {
                context.startActivity(intent)
                true
            }.getOrDefault(false)
        }

        fun componentName(context: Context): ComponentName =
            ComponentName(context, XTrackNotificationListener::class.java)
    }
}
