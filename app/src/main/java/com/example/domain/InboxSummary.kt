package com.example.domain

import com.example.ai.CommandJsonCodec
import com.example.ai.CommandType
import com.example.data.local.InboxItemEntity
import com.example.data.local.InboxStatus
import com.example.domain.sms.SmsInboxMetaCodec

/**
 * Single authoritative Inbox count breakdown shared across Home header badge,
 * Needs Attention, composer status strip, Inbox screen, and Focus queue.
 *
 * Waiting items (UNPARSED/PARSING) are intentionally tracked separately and
 * NEVER reported as ready to confirm.
 */
data class InboxSummary(
    val readyToReviewCount: Int = 0,
    val waitingCount: Int = 0,
    val failedCount: Int = 0,
    val needsManualCount: Int = 0,
    val totalActionableCount: Int = 0
) {
    val hasAnyActionable: Boolean get() = totalActionableCount > 0

    val summaryHeadline: String
        get() = when {
            totalActionableCount == 0 -> "Inbox is clear"
            totalActionableCount == 1 -> "1 item needs attention"
            else -> "$totalActionableCount items need attention"
        }

    val summaryDetail: String
        get() = buildList {
            if (readyToReviewCount > 0) add("$readyToReviewCount ready to review")
            if (waitingCount > 0) add("$waitingCount waiting")
            if (failedCount > 0) add("$failedCount failed")
            if (needsManualCount > 0) add("$needsManualCount need account/details")
        }.joinToString(" · ")

    companion object {
        fun compute(items: List<InboxItemEntity>): InboxSummary {
            var readyStandard = 0
            var waiting = 0
            var failed = 0
            var needsManual = 0

            for (item in items) {
                when (item.status) {
                    InboxStatus.UNPARSED, InboxStatus.PARSING -> waiting++
                    InboxStatus.FAILED -> failed++
                    InboxStatus.READY_TO_REVIEW -> {
                        val isSms = item.smsId != null
                        val meta = if (isSms) SmsInboxMetaCodec.extractFromCommandJson(item.parsedJson) else null
                        val cmd = item.parsedJson?.let { CommandJsonCodec.decodeStrict(it)?.firstOrNull() }
                        val requiresManual = meta?.isUnknownAccount == true ||
                            meta?.isP2pCandidate == true ||
                            meta?.isCreditCardBillDue == true ||
                            (cmd != null && cmd.type == CommandType.EXPENSE && cmd.amountPaise == null)
                        if (requiresManual) {
                            needsManual++
                        } else {
                            readyStandard++
                        }
                    }
                    InboxStatus.CONFIRMED, InboxStatus.DISCARDED -> Unit
                }
            }

            return InboxSummary(
                readyToReviewCount = readyStandard,
                waitingCount = waiting,
                failedCount = failed,
                needsManualCount = needsManual,
                totalActionableCount = readyStandard + waiting + failed + needsManual
            )
        }
    }
}
