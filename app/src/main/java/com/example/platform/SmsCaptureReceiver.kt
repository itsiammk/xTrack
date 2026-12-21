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
import com.example.data.local.SmsProcessStatus
import com.example.data.local.SmsRawEntity
import com.example.domain.sms.SmsInboxMetaCodec
import com.example.domain.util.DateUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit
import kotlin.math.abs

private const val TAG = "SmsCaptureReceiver"
private const val PDU_BURST_GAP_MILLIS = 10_000L

/**
 * Listens for real-time incoming SMS broadcasts and immediately queues them via WorkManager
 * into the Inbox-first review pipeline so capture continues reliably even when the app is closed.
 */
class SmsCaptureReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        if (messages.isEmpty()) return

        val simSlot = extractSimSlot(intent)

        // Safely stitch multi-part PDUs only when originating sender matches AND timestamps are within 10s
        data class Burst(val sender: String, val text: StringBuilder, var firstTs: Long, var lastTs: Long)
        val bursts = mutableListOf<Burst>()
        for (msg in messages) {
            val sender = msg.displayOriginatingAddress?.trim().orEmpty().ifBlank {
                msg.originatingAddress?.trim().orEmpty()
            }
            val part = msg.displayMessageBody ?: msg.messageBody ?: ""
            val ts = msg.timestampMillis.takeIf { it > 0L } ?: System.currentTimeMillis()
            val match = bursts.lastOrNull {
                it.sender.equals(sender, ignoreCase = true) && abs(ts - it.lastTs) <= PDU_BURST_GAP_MILLIS
            }
            if (match == null) {
                bursts.add(Burst(sender, StringBuilder(part), ts, ts))
            } else {
                match.text.append(part)
                if (ts < match.firstTs) match.firstTs = ts
                if (ts > match.lastTs) match.lastTs = ts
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
                for (burst in bursts) {
                    val body = burst.text.toString().trim()
                    if (burst.sender.isNotBlank() && body.isNotBlank()) {
                        val inputData = Data.Builder()
                            .putString(SmsProcessWorker.KEY_SENDER, burst.sender)
                            .putString(SmsProcessWorker.KEY_BODY, body)
                            .putLong(SmsProcessWorker.KEY_RECEIVED_AT, burst.firstTs)
                            .putInt(SmsProcessWorker.KEY_SIM_SLOT, simSlot)
                            .build()
                        val req = OneTimeWorkRequestBuilder<SmsProcessWorker>()
                            .setInputData(inputData)
                            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30L, TimeUnit.SECONDS)
                            .build()
                        val hash = SmsInboxMetaCodec.computeContentHash(burst.sender, body, burst.firstTs)
                        val uniqueName = "sms_${hash}"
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

    private fun extractSimSlot(intent: Intent): Int {
        val extras = intent.extras ?: return -1
        for (key in listOf("slot", "android.telephony.extra.SLOT_INDEX", "simSlot", "sim_id")) {
            val v = extras.getInt(key, -1)
            if (v >= 0) return v
        }
        return -1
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
        val simSlot = inputData.getInt(KEY_SIM_SLOT, -1)
        if (sender.isEmpty() || body.isEmpty()) return Result.success()

        return try {
            val userPrefs = container.prefs.getCurrent()
            DateUtils.setTimeZoneId(userPrefs.timeZoneMode.zoneId)
            container.smsProcessorPipeline.processIncomingSms(
                sender = sender,
                body = body,
                receivedAtMillis = receivedAt,
                requireAutoCaptureEnabled = true,
                notifySummary = true,
                simSlot = simSlot,
                source = "LIVE",
                channel = "SMS"
            )
            Result.success()
        } catch (t: Throwable) {
            Log.e(TAG, "SmsProcessWorker failed (attempt $runAttemptCount)", t)
            if (runAttemptCount < 3) {
                Result.retry()
            } else {
                runCatching {
                    val hash = SmsInboxMetaCodec.computeContentHash(sender, body, receivedAt)
                    val existing = container.db.smsRawDao().findByContentHash(hash)
                        ?: container.db.smsRawDao().findDuplicateRaw(sender, body, receivedAt)
                    val errText = t.message?.take(140) ?: t.javaClass.simpleName
                    if (existing != null) {
                        container.db.smsRawDao().markFailed(existing.id, errText)
                    } else {
                        container.db.smsRawDao().insert(
                            SmsRawEntity(
                                sender = sender,
                                body = body,
                                receivedAt = receivedAt,
                                processedStatus = SmsProcessStatus.FAILED,
                                contentHash = hash,
                                simSlot = simSlot,
                                source = "LIVE",
                                retryCount = runAttemptCount,
                                lastError = errText
                            )
                        )
                    }
                }
                Result.failure()
            }
        }
    }

    companion object {
        const val KEY_SENDER = "sender"
        const val KEY_BODY = "body"
        const val KEY_RECEIVED_AT = "received_at"
        const val KEY_SIM_SLOT = "sim_slot"
    }
}
