package com.example.domain.sms

/**
 * Reversible on-device PII scrubber applied BEFORE sending any unmatched bank/UPI SMS
 * to Gemini AI fallback. Redacts balances, card/account last-4 digits, UTR/UPI references,
 * phone numbers, and personal VPAs into stable placeholders, then re-hydrates locally.
 */
data class RedactedSmsPayload(
    val redactedText: String,
    val replacements: Map<String, String>
) {
    fun restore(value: String?): String? {
        if (value.isNullOrBlank()) return value
        var out: String = value
        for ((token, original) in replacements) {
            out = out.replace(token, original, ignoreCase = false)
        }
        return out
    }
}

object SmsPiiScrubber {

    private val AVL_BAL_REGEX = Regex(
        "((?:avl|avbl|available)\\s*(?:bal(?:ance)?|lmt|limit)\\s*(?:is|:)?\\s*(?:rs\\.?|inr|₹)\\s*)([\\d,]+(?:\\.\\d{1,2})?)",
        RegexOption.IGNORE_CASE
    )
    private val UPI_REF_REGEX = Regex(
        "((?:UPI\\s*(?:Ref(?:\\s*No\\.?|\\s*ID)?|Txn\\s*ID)|UTR|Ref(?:\\s*No\\.?|no)?)[:\\s#-]*)([0-9]{8,16}|[A-Za-z0-9]{10,22})",
        RegexOption.IGNORE_CASE
    )
    private val MASKED_ACC_REGEX = Regex(
        "((?:A/c|Acct|Account|Card)\\s*(?:No\\.?|ending(?:\\s+with)?)?\\s*[Xx*]*)(\\d{4})\\b",
        RegexOption.IGNORE_CASE
    )
    private val PHONE_REGEX = Regex("(?<!\\d)(?:\\+91[-\\s]?)?([6-9]\\d{9})(?!\\d)")
    private val VPA_REGEX = Regex("([a-zA-Z0-9._-]{2,32})(@[a-zA-Z0-9._-]{2,20})\\b")

    fun redact(rawBody: String): RedactedSmsPayload {
        val replacements = linkedMapOf<String, String>()
        var text = rawBody
        var refIdx = 1
        var accIdx = 1
        var phoneIdx = 1
        var vpaIdx = 1

        // 1. Redact available balance / credit limit value (preserve prefix cue for parser context)
        text = AVL_BAL_REGEX.replace(text) { m ->
            val prefix = m.groupValues[1]
            val value = m.groupValues[2]
            val token = "<BAL_AMT>"
            replacements.putIfAbsent(token, value)
            "$prefix$token"
        }

        // 2. Redact account / card last 4 digits
        text = MASKED_ACC_REGEX.replace(text) { m ->
            val prefix = m.groupValues[1]
            val digits = m.groupValues[2]
            val existing = replacements.entries.firstOrNull { it.key.startsWith("<ACC_") && it.value == digits }?.key
            val token = existing ?: "<ACC_${accIdx++}>".also { replacements[it] = digits }
            "$prefix$token"
        }

        // 3. Redact UPI ref / UTR
        text = UPI_REF_REGEX.replace(text) { m ->
            val prefix = m.groupValues[1]
            val ref = m.groupValues[2]
            val existing = replacements.entries.firstOrNull { it.key.startsWith("<REF_") && it.value == ref }?.key
            val token = existing ?: "<REF_${refIdx++}>".also { replacements[it] = ref }
            "$prefix$token"
        }

        // 4. Redact 10-digit Indian phone numbers
        text = PHONE_REGEX.replace(text) { m ->
            val phone = m.groupValues[1]
            val token = "<PHONE_${phoneIdx++}>"
            replacements[token] = phone
            token
        }

        // 5. Redact personal VPA local-parts while preserving bank handle style
        text = VPA_REGEX.replace(text) { m ->
            val full = m.value
            val token = "<VPA_${vpaIdx++}>"
            replacements[token] = full
            "$token${m.groupValues[2]}"
        }

        return RedactedSmsPayload(
            redactedText = text,
            replacements = replacements
        )
    }

    /** Produces a redacted preview string suitable for UI display before enabling cloud AI fallback. */
    fun redactForPreview(rawBody: String): String = redact(rawBody).redactedText
}
