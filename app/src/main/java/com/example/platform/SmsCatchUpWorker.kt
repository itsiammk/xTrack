package com.example.platform

import android.content.Context
import android.provider.Telephony
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.XTrackApp
import com.example.domain.util.DateUtils

private const val TAG = "SmsCatchUpWorker"
private const val SEVEN_DAYS_MILLIS = 7L * 86_400_000L
private const val OVERLAP_MILLIS = 5L * 60_000L

/**
 * Lightweight catch-up scanner that reconciles any SMS missed when OEM battery savers
 * killed background receivers, and retries FAILED/PENDING sms_raw rows.
 */
class SmsCatchUpWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as? XTrackApp)?.container ?: return Result.success()
        val prefs = container.prefs.getCurrent()
        if (!prefs.smsAutoCaptureEnabled) return Result.success()
        if (!SmsPermissionHelper.readStatus(applicationContext).readSms) return Result.success()

        return try {
            DateUtils.setTimeZoneId(prefs.timeZoneMode.zoneId)
            container.smsProcessorPipeline.retryRetryableSms()

            val now = System.currentTimeMillis()
            val latestRaw = container.db.smsRawDao().getLatestReceivedAt() ?: 0L
            val sinceMillis = maxOf(latestRaw - OVERLAP_MILLIS, now - SEVEN_DAYS_MILLIS)

            val messages = mutableListOf<Triple<String, String, Long>>()
            runCatching {
                val projection = arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE)
                val selection = "${Telephony.Sms.DATE} >= ?"
                val selectionArgs = arrayOf(sinceMillis.toString())
                applicationContext.contentResolver.query(
                    Telephony.Sms.Inbox.CONTENT_URI,
                    projection,
                    selection,
                    selectionArgs,
                    "${Telephony.Sms.DATE} ASC"
                )?.use { cursor ->
                    val addrIdx = cursor.getColumnIndex(Telephony.Sms.ADDRESS)
                    val bodyIdx = cursor.getColumnIndex(Telephony.Sms.BODY)
                    val dateIdx = cursor.getColumnIndex(Telephony.Sms.DATE)
                    while (cursor.moveToNext()) {
                        val s = if (addrIdx >= 0) cursor.getString(addrIdx).orEmpty().trim() else ""
                        val b = if (bodyIdx >= 0) cursor.getString(bodyIdx).orEmpty().trim() else ""
                        val d = if (dateIdx >= 0) cursor.getLong(dateIdx) else 0L
                        if (s.isNotEmpty() && b.isNotEmpty() && d > 0L) {
                            messages.add(Triple(s, b, d))
                        }
                    }
                }
            }.onFailure { err ->
                Log.w(TAG, "Catch-up SMS query failed", err)
            }

            var queued = 0
            for ((sender, body, ts) in messages.take(150)) {
                val outcome = container.smsProcessorPipeline.processIncomingSms(
                    sender = sender,
                    body = body,
                    receivedAtMillis = ts,
                    requireAutoCaptureEnabled = true,
                    notifySummary = false,
                    allowGeminiFallback = false,
                    source = "LIVE",
                    channel = "SMS"
                )
                if (outcome is com.example.domain.sms.SmsProcessOutcome.NeedsReview) {
                    queued++
                }
            }
            if (queued > 0) {
                container.smsProcessorPipeline.refreshDailySummaryNotification()
            }
            Result.success()
        } catch (t: Throwable) {
            Log.e(TAG, "SmsCatchUpWorker failed", t)
            Result.success()
        }
    }

    companion object {
        private const val UNIQUE_NAME = "xtrack_sms_catchup"

        fun enqueueNow(context: Context) {
            val req = OneTimeWorkRequestBuilder<SmsCatchUpWorker>().build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(UNIQUE_NAME, ExistingWorkPolicy.KEEP, req)
        }
    }
}
