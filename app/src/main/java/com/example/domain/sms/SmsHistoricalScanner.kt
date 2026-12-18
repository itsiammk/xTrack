package com.example.domain.sms

import android.content.Context
import android.provider.Telephony
import com.example.data.local.ParseTemplateEntity
import com.example.data.local.SmsProcessStatus
import com.example.data.local.SmsRawEntity
import com.example.data.local.XTrackDatabase
import com.example.data.prefs.PreferencesRepository
import com.example.platform.SmsPermissionHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import kotlin.math.abs

data class HistoricalRawMessage(
    val sender: String,
    val body: String,
    val receivedAtMillis: Long
)

data class HistoricalSmsCandidate(
    val sender: String,
    val body: String,
    val receivedAtMillis: Long,
    val localTemplateMatched: Boolean
)

data class HistoricalSmsPreview(
    val monthsBack: Int,
    val cutoffMillis: Long,
    val totalSmsRead: Int,
    val bankUpiMatched: Int,
    val alreadyImportedOrDup: Int,
    val readyLocalCount: Int,
    val needsAiCount: Int,
    val candidates: List<HistoricalSmsCandidate>
)

data class HistoricalSmsProgress(
    val phase: String,
    val processed: Int,
    val total: Int,
    val autoSaved: Int,
    val needsReview: Int,
    val mergedDuplicates: Int,
    val refundsNetted: Int,
    val templatesLearned: Int,
    val ignoredOrSkipped: Int = 0,
    val isFinished: Boolean = false,
    val errorMessage: String? = null
)

class SmsHistoricalScanner(
    private val context: Context,
    private val db: XTrackDatabase,
    private val prefs: PreferencesRepository,
    private val pipeline: SmsProcessorPipeline
) {
    companion object {
        private const val RAW_DUP_WINDOW_MILLIS = 120_000L

        /**
         * Pure on-device classifier for historical SMS inbox inspection.
         * Enforces [SmsMessageFilter.evaluate] first so OTPs, promos, failed alerts,
         * and non-bank messages never become candidates or reach Gemini.
         */
        fun classifyMessages(
            monthsBack: Int,
            cutoffMillis: Long,
            rawMessages: List<HistoricalRawMessage>,
            trackedRules: List<TrackedSenderRule>,
            templates: List<ParseTemplateEntity>,
            existingRawLogs: List<SmsRawEntity>
        ): HistoricalSmsPreview {
            val existingBySenderBody = existingRawLogs
                .filter { it.processedStatus != SmsProcessStatus.PENDING }
                .groupBy { it.sender.trim() to it.body.trim() }

            var bankUpiMatched = 0
            var alreadyImported = 0
            var readyLocal = 0
            var needsAi = 0
            val candidates = ArrayList<HistoricalSmsCandidate>(rawMessages.size.coerceAtMost(256))
            val seenInBatch = HashMap<Pair<String, String>, MutableList<Long>>()

            val sortedChronological = rawMessages.sortedBy { it.receivedAtMillis }
            for (msg in sortedChronological) {
                val cleanSender = msg.sender.trim()
                val cleanBody = msg.body.trim()
                if (cleanSender.isEmpty() || cleanBody.isEmpty()) continue

                val filter = SmsMessageFilter.evaluate(cleanSender, cleanBody, trackedRules)
                if (filter is SmsFilterDecision.Ignore) continue

                bankUpiMatched++

                val key = cleanSender to cleanBody
                val isExistingDbDup = existingBySenderBody[key]?.any {
                    abs(it.receivedAt - msg.receivedAtMillis) <= RAW_DUP_WINDOW_MILLIS
                } == true
                val batchTimestamps = seenInBatch[key]
                val isBatchDup = batchTimestamps?.any {
                    abs(it - msg.receivedAtMillis) <= RAW_DUP_WINDOW_MILLIS
                } == true

                if (isExistingDbDup || isBatchDup) {
                    alreadyImported++
                    continue
                }
                seenInBatch.getOrPut(key) { mutableListOf() }.add(msg.receivedAtMillis)

                val matchedLocal = SmsRegexEngine.parseWithTemplates(
                    sender = cleanSender,
                    body = cleanBody,
                    receivedAtMillis = msg.receivedAtMillis,
                    templates = templates
                ) != null
                if (matchedLocal) readyLocal++ else needsAi++

                candidates.add(
                    HistoricalSmsCandidate(
                        sender = cleanSender,
                        body = cleanBody,
                        receivedAtMillis = msg.receivedAtMillis,
                        localTemplateMatched = matchedLocal
                    )
                )
            }

            return HistoricalSmsPreview(
                monthsBack = monthsBack,
                cutoffMillis = cutoffMillis,
                totalSmsRead = rawMessages.size,
                bankUpiMatched = bankUpiMatched,
                alreadyImportedOrDup = alreadyImported,
                readyLocalCount = readyLocal,
                needsAiCount = needsAi,
                candidates = candidates
            )
        }
    }

    suspend fun preview(monthsBack: Int): HistoricalSmsPreview = withContext(Dispatchers.IO) {
        if (!SmsPermissionHelper.readStatus(context).readSms) {
            throw SecurityException("READ_SMS permission is required to scan old SMS.")
        }

        val safeMonths = if (monthsBack == 6) 6 else 3
        val cutoffMillis = System.currentTimeMillis() - safeMonths * 30L * 86_400_000L

        pipeline.ensureStarterTemplatesSeeded()
        val templates = db.parseTemplateDao().getAll()
        val currentPrefs = prefs.getCurrent()
        val trackedRules = SmsTrackedSenderCodec.decode(currentPrefs.smsTrackedSendersJson)
        val existingRaw = db.smsRawDao().getBetween(cutoffMillis - RAW_DUP_WINDOW_MILLIS, Long.MAX_VALUE)

        val rawInbox = ArrayList<HistoricalRawMessage>()
        val projection = arrayOf(
            Telephony.Sms.ADDRESS,
            Telephony.Sms.BODY,
            Telephony.Sms.DATE
        )
        val selection = "${Telephony.Sms.DATE} >= ?"
        val selectionArgs = arrayOf(cutoffMillis.toString())
        val sortOrder = "${Telephony.Sms.DATE} ASC"

        context.contentResolver.query(
            Telephony.Sms.Inbox.CONTENT_URI,
            projection,
            selection,
            selectionArgs,
            sortOrder
        )?.use { cursor ->
            val addressIdx = cursor.getColumnIndex(Telephony.Sms.ADDRESS)
            val bodyIdx = cursor.getColumnIndex(Telephony.Sms.BODY)
            val dateIdx = cursor.getColumnIndex(Telephony.Sms.DATE)
            while (cursor.moveToNext()) {
                coroutineContext.ensureActive()
                val sender = if (addressIdx >= 0) cursor.getString(addressIdx).orEmpty() else ""
                val body = if (bodyIdx >= 0) cursor.getString(bodyIdx).orEmpty() else ""
                val dateMillis = if (dateIdx >= 0) cursor.getLong(dateIdx) else 0L
                if (sender.isNotBlank() && body.isNotBlank() && dateMillis > 0L) {
                    rawInbox.add(HistoricalRawMessage(sender = sender, body = body, receivedAtMillis = dateMillis))
                }
            }
        }

        classifyMessages(
            monthsBack = safeMonths,
            cutoffMillis = cutoffMillis,
            rawMessages = rawInbox,
            trackedRules = trackedRules,
            templates = templates,
            existingRawLogs = existingRaw
        )
    }

    suspend fun importBatch(
        preview: HistoricalSmsPreview,
        allowGeminiFallback: Boolean,
        onProgress: (HistoricalSmsProgress) -> Unit
    ): HistoricalSmsProgress = withContext(Dispatchers.IO) {
        pipeline.ensureStarterTemplatesSeeded()
        val initialTemplateCount = db.parseTemplateDao().count()
        val total = preview.candidates.size

        var processed = 0
        var autoSaved = 0
        var needsReview = 0
        var mergedDuplicates = 0
        var refundsNetted = 0
        var ignoredOrSkipped = 0

        onProgress(
            HistoricalSmsProgress(
                phase = if (total == 0) "Nothing new to import" else "Importing ${preview.monthsBack}-month SMS history…",
                processed = 0,
                total = total,
                autoSaved = 0,
                needsReview = 0,
                mergedDuplicates = 0,
                refundsNetted = 0,
                templatesLearned = 0
            )
        )

        for (candidate in preview.candidates) {
            coroutineContext.ensureActive()
            val outcome = pipeline.processIncomingSms(
                sender = candidate.sender,
                body = candidate.body,
                receivedAtMillis = candidate.receivedAtMillis,
                requireAutoCaptureEnabled = false,
                notifySummary = false,
                allowGeminiFallback = allowGeminiFallback
            )

            processed++
            when (outcome) {
                is SmsProcessOutcome.AutoSaved -> {
                    val raw = db.smsRawDao().getById(outcome.smsId)
                    if (raw?.processedStatus == SmsProcessStatus.REFUND_NETTED) {
                        refundsNetted++
                    } else {
                        autoSaved++
                    }
                }
                is SmsProcessOutcome.NeedsReview -> {
                    needsReview++
                }
                is SmsProcessOutcome.Ignored -> {
                    if (outcome.reason.startsWith("Merged duplicate", ignoreCase = true)) {
                        mergedDuplicates++
                    } else {
                        ignoredOrSkipped++
                    }
                }
                is SmsProcessOutcome.Skipped -> {
                    ignoredOrSkipped++
                }
            }

            val learnedSoFar = (db.parseTemplateDao().count() - initialTemplateCount).coerceAtLeast(0)
            onProgress(
                HistoricalSmsProgress(
                    phase = "Processing ${candidate.sender}…",
                    processed = processed,
                    total = total,
                    autoSaved = autoSaved,
                    needsReview = needsReview,
                    mergedDuplicates = mergedDuplicates,
                    refundsNetted = refundsNetted,
                    templatesLearned = learnedSoFar,
                    ignoredOrSkipped = ignoredOrSkipped,
                    isFinished = false
                )
            )
        }

        val finalTemplatesLearned = (db.parseTemplateDao().count() - initialTemplateCount).coerceAtLeast(0)
        val summary = buildString {
            append("${preview.monthsBack}M scan · ")
            append("$needsReview queued in Inbox")
            if (mergedDuplicates > 0) append(", $mergedDuplicates duplicates merged")
            if (finalTemplatesLearned > 0) append(", $finalTemplatesLearned templates learned")
        }
        prefs.setSmsLastScan(System.currentTimeMillis(), summary)
        pipeline.refreshDailySummaryNotification()

        val done = HistoricalSmsProgress(
            phase = "Import complete",
            processed = processed,
            total = total,
            autoSaved = autoSaved,
            needsReview = needsReview,
            mergedDuplicates = mergedDuplicates,
            refundsNetted = refundsNetted,
            templatesLearned = finalTemplatesLearned,
            ignoredOrSkipped = ignoredOrSkipped,
            isFinished = true
        )
        onProgress(done)
        done
    }
}
