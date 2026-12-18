package com.example.platform

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.XTrackApp
import com.example.domain.util.DateUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

private const val TAG = "SmsCaptureReceiver"

/**
 * Listens for real-time incoming SMS broadcasts and immediately processes + persists them via WorkManager
 * so capture continues reliably even when the app process is closed or restarted.
 */
class SmsCaptureReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        if (messages.isEmpty()) return

        // Stitch multi-part PDUs grouped by originating sender
        val grouped = linkedMapOf<String, Pair<StringBuilder, Long>>()
        for (msg in messages) {
            val sender = msg.displayOriginatingAddress?.trim().orEmpty().ifBlank {
                msg.originatingAddress?.trim().orEmpty()
            }
            val part = msg.displayMessageBody ?: msg.messageBody ?: ""
            val ts = msg.timestampMillis.takeIf { it > 0L } ?: System.currentTimeMillis()
            val entry = grouped[sender]
            if (entry == null) {
                grouped[sender] = StringBuilder(part) to ts
            } else {
                entry.first.append(part)
            }
        }

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val app = context.applicationContext as? XTrackApp
                val prefs = app?.container?.prefs?.getCurrent()
                if (prefs != null && !prefs.smsAutoCaptureEnabled) {
                    return@launch
                }

                val wm = WorkManager.getInstance(context.applicationContext)
                grouped.forEach { (sender, pair) ->
                    val body = pair.first.toString().trim()
                    val ts = pair.second
                    if (sender.isNotBlank() && body.isNotBlank()) {
                        val inputData = Data.Builder()
                            .putString(SmsProcessWorker.KEY_SENDER, sender)
                            .putString(SmsProcessWorker.KEY_BODY, body)
                            .putLong(SmsProcessWorker.KEY_RECEIVED_AT, ts)
                            .build()
                        val req = OneTimeWorkRequestBuilder<SmsProcessWorker>()
                            .setInputData(inputData)
                            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30L, TimeUnit.SECONDS)
                            .build()
                        val uniqueName = "sms_${sender}_${ts}_${body.hashCode()}"
                        wm.enqueueUniqueWork(uniqueName, ExistingWorkPolicy.KEEP, req)
                    }
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Failed enqueueing SMS worker", t)
            } finally {
                pendingResult.finish()
            }
        }
    }
}

class SmsProcessWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as? XTrackApp)?.container ?: return Result.success()
        val sender = inputData.getString(KEY_SENDER)?.trim().orEmpty()
        val body = inputData.getString(KEY_BODY)?.trim().orEmpty()
        val receivedAt = inputData.getLong(KEY_RECEIVED_AT, System.currentTimeMillis())
        if (sender.isEmpty() || body.isEmpty()) return Result.success()

        return try {
            val userPrefs = container.prefs.getCurrent()
            DateUtils.setTimeZoneId(userPrefs.timeZoneMode.zoneId)
            container.smsProcessorPipeline.processIncomingSms(
                sender = sender,
                body = body,
                receivedAtMillis = receivedAt,
                requireAutoCaptureEnabled = true,
                notifySummary = true
            )
            Result.success()
        } catch (t: Throwable) {
            Log.e(TAG, "SmsProcessWorker failed", t)
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }

    companion object {
        const val KEY_SENDER = "sender"
        const val KEY_BODY = "body"
        const val KEY_RECEIVED_AT = "received_at"
    }
}
