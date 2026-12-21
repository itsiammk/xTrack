package com.example.domain.sms

import com.example.data.local.SmsPaymentMode

object SmsDirection {
    const val DEBIT = "DEBIT"
    const val CREDIT = "CREDIT"
}

data class TrackedSenderRule(
    val pattern: String,
    val displayName: String,
    val enabled: Boolean = true
)

data class ParsedSmsData(
    val amountPaise: Long,
    val direction: String,
    val accountLast4: String? = null,
    val merchantRaw: String? = null,
    val dateEpochDay: Long,
    val timestampMillis: Long,
    val upiRef: String? = null,
    val mode: String = SmsPaymentMode.OTHER,
    val availableBalancePaise: Long? = null,
    val creditLimitPaise: Long? = null,
    val bankHint: String? = null,
    val templateId: Long? = null,
    val templateLabel: String? = null,
    val templateQualityScore: Int = 40,
    val isRefundOrReversal: Boolean = false,
    val isAtmWithdrawal: Boolean = false,
    val isSelfTransferHint: Boolean = false,
    val isCreditCardBillHint: Boolean = false,
    val parseSource: String = SmsParseSource.REGEX
)

data class SmsConfidenceBreakdown(
    val total: Int,
    val templateScore: Int,
    val merchantScore: Int,
    val accountScore: Int,
    val categoryScore: Int
)

sealed class SmsFilterDecision {
    data class Keep(
        val normalizedSender: String,
        val senderCore: String,
        val matchedRuleLabel: String?
    ) : SmsFilterDecision()

    data class Ignore(val reason: String) : SmsFilterDecision()
}

object SmsParseSource {
    const val REGEX = "REGEX"
    const val GEMINI = "GEMINI"
    const val RULE = "RULE"
    const val MANUAL = "MANUAL"
    const val NOTIFICATION = "NOTIFICATION"
}

enum class RuleSaveScope {
    JUST_THIS_ONCE,
    ALWAYS_APPLY
}

data class CcBillDueInfo(
    val totalDuePaise: Long,
    val minDuePaise: Long? = null,
    val dueEpochDay: Long? = null,
    val cardLast4: String? = null,
    val bankName: String? = null
)

data class SmsInboxMeta(
    val smsId: Long,
    val sender: String,
    val confidence: Int,
    val direction: String? = null,
    val merchantKey: String? = null,
    val merchantDisplay: String? = null,
    val accountLast4: String? = null,
    val upiRef: String? = null,
    val paymentMode: String? = null,
    val isP2pCandidate: Boolean = false,
    val isUnknownAccount: Boolean = false,
    val suggestedAccountLabel: String? = null,
    val appliedLearnedRule: Boolean = false,
    val parseSource: String = SmsParseSource.REGEX,
    val templateLabel: String? = null,
    val templateId: Long? = null,
    val refundOriginalTxId: Long? = null,
    val refundHint: String? = null,
    val balanceReconcileDiffPaise: Long? = null,
    val anomalyAlert: String? = null,
    val simSlot: Int = -1,
    val ccDueAmountPaise: Long? = null,
    val ccDueEpochDay: Long? = null,
    val isCreditCardBillDue: Boolean = false,
    val bodySignature: String? = null,
    val channel: String = "SMS"
)

/**
 * Pure-Kotlin JSON codec for flat String->String maps (ParseTemplateEntity.fieldMap)
 * so JVM unit tests run without Robolectric or org.json mocks.
 */
object SmsFieldMapCodec {
    fun encode(map: Map<String, String>): String {
        if (map.isEmpty()) return "{}"
        return buildString {
            append('{')
            map.entries.forEachIndexed { idx, (k, v) ->
                if (idx > 0) append(',')
                append('"').append(escapeJson(k)).append("\":\"")
                    .append(escapeJson(v)).append('"')
            }
            append('}')
        }
    }

    fun decode(json: String): Map<String, String> {
        val trimmed = json.trim()
        if (trimmed.isEmpty() || trimmed == "{}") return emptyMap()
        val result = linkedMapOf<String, String>()
        var i = 0
        val len = trimmed.length
        while (i < len && trimmed[i] != '{') i++
        if (i >= len) return emptyMap()
        i++
        while (i < len) {
            while (i < len && (trimmed[i].isWhitespace() || trimmed[i] == ',')) i++
            if (i >= len || trimmed[i] == '}') break
            val (key, afterKey) = readJsonString(trimmed, i) ?: break
            i = afterKey
            while (i < len && (trimmed[i].isWhitespace() || trimmed[i] == ':')) i++
            val (value, afterVal) = readJsonString(trimmed, i) ?: break
            i = afterVal
            result[key] = value
        }
        return result
    }

    private fun readJsonString(s: String, start: Int): Pair<String, Int>? {
        if (start >= s.length || s[start] != '"') return null
        val sb = StringBuilder()
        var i = start + 1
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                val next = s[i + 1]
                when (next) {
                    '"' -> sb.append('"')
                    '\\' -> sb.append('\\')
                    'n' -> sb.append('\n')
                    'r' -> sb.append('\r')
                    't' -> sb.append('\t')
                    else -> sb.append(next)
                }
                i += 2
            } else if (c == '"') {
                return sb.toString() to (i + 1)
            } else {
                sb.append(c)
                i++
            }
        }
        return null
    }

    internal fun escapeJson(s: String): String = buildString(s.length) {
        for (c in s) {
            when (c) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> append(c)
            }
        }
    }
}

/**
 * Pure-Kotlin serializer for tracked sender rules stored in DataStore.
 */
object SmsTrackedSenderCodec {
    fun encode(rules: List<TrackedSenderRule>): String {
        if (rules.isEmpty()) return "[]"
        return buildString {
            append('[')
            rules.forEachIndexed { idx, r ->
                if (idx > 0) append(',')
                append("{\"pattern\":\"")
                    .append(SmsFieldMapCodec.escapeJson(r.pattern))
                    .append("\",\"displayName\":\"")
                    .append(SmsFieldMapCodec.escapeJson(r.displayName))
                    .append("\",\"enabled\":\"")
                    .append(r.enabled.toString())
                    .append("\"}")
            }
            append(']')
        }
    }

    fun decode(json: String): List<TrackedSenderRule> {
        val trimmed = json.trim()
        if (trimmed.isEmpty() || trimmed == "[]") return emptyList()
        val list = mutableListOf<TrackedSenderRule>()
        var idx = 0
        while (idx < trimmed.length) {
            val open = trimmed.indexOf('{', idx)
            if (open < 0) break
            val close = findObjectEnd(trimmed, open)
            if (close < 0) break
            val obj = trimmed.substring(open, close + 1)
            val map = SmsFieldMapCodec.decode(obj)
            val pat = map["pattern"].orEmpty().trim()
            if (pat.isNotEmpty()) {
                list.add(
                    TrackedSenderRule(
                        pattern = pat,
                        displayName = map["displayName"].orEmpty().ifBlank { pat },
                        enabled = map["enabled"]?.lowercase() != "false"
                    )
                )
            }
            idx = close + 1
        }
        return list
    }

    private fun findObjectEnd(s: String, start: Int): Int {
        var inQuotes = false
        var escaped = false
        for (i in start until s.length) {
            val c = s[i]
            if (escaped) {
                escaped = false
                continue
            }
            if (c == '\\') {
                escaped = true
                continue
            }
            if (c == '"') {
                inQuotes = !inQuotes
                continue
            }
            if (!inQuotes && c == '}') return i
        }
        return -1
    }
}

object SmsInboxMetaCodec {
    fun toMap(meta: SmsInboxMeta): Map<String, String> = buildMap {
        put("smsId", meta.smsId.toString())
        put("sender", meta.sender)
        put("confidence", meta.confidence.toString())
        meta.direction?.let { put("direction", it) }
        meta.merchantKey?.let { put("merchantKey", it) }
        meta.merchantDisplay?.let { put("merchantDisplay", it) }
        meta.accountLast4?.let { put("accountLast4", it) }
        meta.upiRef?.let { put("upiRef", it) }
        meta.paymentMode?.let { put("paymentMode", it) }
        if (meta.isP2pCandidate) put("isP2pCandidate", "true")
        if (meta.isUnknownAccount) put("isUnknownAccount", "true")
        meta.suggestedAccountLabel?.let { put("suggestedAccountLabel", it) }
        if (meta.appliedLearnedRule) put("appliedLearnedRule", "true")
        if (meta.parseSource.isNotBlank()) put("parseSource", meta.parseSource)
        meta.templateLabel?.let { put("templateLabel", it) }
        meta.templateId?.let { put("templateId", it.toString()) }
        meta.refundOriginalTxId?.let { put("refundOriginalTxId", it.toString()) }
        meta.refundHint?.let { put("refundHint", it) }
        meta.balanceReconcileDiffPaise?.let { put("balanceReconcileDiffPaise", it.toString()) }
        meta.anomalyAlert?.let { put("anomalyAlert", it) }
        if (meta.simSlot >= 0) put("simSlot", meta.simSlot.toString())
        meta.ccDueAmountPaise?.let { put("ccDueAmountPaise", it.toString()) }
        meta.ccDueEpochDay?.let { put("ccDueEpochDay", it.toString()) }
        if (meta.isCreditCardBillDue) put("isCreditCardBillDue", "true")
        meta.bodySignature?.let { put("bodySignature", it) }
        if (meta.channel != "SMS") put("channel", meta.channel)
    }

    fun fromMap(map: Map<String, String>): SmsInboxMeta? {
        val smsId = map["smsId"]?.toLongOrNull() ?: return null
        return SmsInboxMeta(
            smsId = smsId,
            sender = map["sender"].orEmpty(),
            confidence = map["confidence"]?.toIntOrNull() ?: 0,
            direction = map["direction"],
            merchantKey = map["merchantKey"],
            merchantDisplay = map["merchantDisplay"],
            accountLast4 = map["accountLast4"],
            upiRef = map["upiRef"],
            paymentMode = map["paymentMode"],
            isP2pCandidate = map["isP2pCandidate"] == "true",
            isUnknownAccount = map["isUnknownAccount"] == "true",
            suggestedAccountLabel = map["suggestedAccountLabel"],
            appliedLearnedRule = map["appliedLearnedRule"] == "true",
            parseSource = map["parseSource"].orEmpty().ifBlank { SmsParseSource.REGEX },
            templateLabel = map["templateLabel"],
            templateId = map["templateId"]?.toLongOrNull(),
            refundOriginalTxId = map["refundOriginalTxId"]?.toLongOrNull(),
            refundHint = map["refundHint"],
            balanceReconcileDiffPaise = map["balanceReconcileDiffPaise"]?.toLongOrNull(),
            anomalyAlert = map["anomalyAlert"],
            simSlot = map["simSlot"]?.toIntOrNull() ?: -1,
            ccDueAmountPaise = map["ccDueAmountPaise"]?.toLongOrNull(),
            ccDueEpochDay = map["ccDueEpochDay"]?.toLongOrNull(),
            isCreditCardBillDue = map["isCreditCardBillDue"] == "true",
            bodySignature = map["bodySignature"],
            channel = map["channel"].orEmpty().ifBlank { "SMS" }
        )
    }

    fun computeContentHash(sender: String, body: String, bucketMillis: Long): String {
        val normalized = "${sender.trim().uppercase()}|${body.trim().replace(Regex("\\s+"), " ")}|${bucketMillis / 120_000L}"
        var hash = 1125899906842597L // FNV-like 64-bit fast pure-Kotlin hash (no Android API dep)
        for (c in normalized) {
            hash = (hash * 31L) xor c.code.toLong()
        }
        return hash.toULong().toString(16)
    }

    fun encode(meta: SmsInboxMeta): String = SmsFieldMapCodec.encode(toMap(meta))

    fun decode(json: String?): SmsInboxMeta? {
        if (json.isNullOrBlank()) return null
        return fromMap(SmsFieldMapCodec.decode(json))
    }

    /**
     * Wraps a CommandJsonCodec JSON string (`{"commands":[...]}`) by injecting `"sms_meta":{...}`
     * on the root JSON object so `CommandJsonCodec.decodeStrict` continues working untouched.
     */
    fun attachToCommandJson(commandsJson: String, meta: SmsInboxMeta): String {
        val trimmed = commandsJson.trim()
        val metaJson = encode(meta)
        return if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
            val inner = trimmed.substring(1, trimmed.length - 1).trim()
            if (inner.isEmpty()) "{\"sms_meta\":$metaJson}"
            else "{\"sms_meta\":$metaJson,$inner}"
        } else {
            commandsJson
        }
    }

    fun extractFromCommandJson(parsedJson: String?): SmsInboxMeta? {
        if (parsedJson.isNullOrBlank()) return null
        val keyIdx = parsedJson.indexOf("\"sms_meta\"")
        if (keyIdx < 0) return null
        val braceStart = parsedJson.indexOf('{', keyIdx)
        if (braceStart < 0) return null
        var inQuotes = false
        var escaped = false
        for (i in braceStart until parsedJson.length) {
            val c = parsedJson[i]
            if (escaped) {
                escaped = false
                continue
            }
            if (c == '\\') {
                escaped = true
                continue
            }
            if (c == '"') {
                inQuotes = !inQuotes
                continue
            }
            if (!inQuotes && c == '}') {
                return decode(parsedJson.substring(braceStart, i + 1))
            }
        }
        return null
    }
}
