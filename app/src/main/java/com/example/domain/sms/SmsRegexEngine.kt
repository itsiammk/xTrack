package com.example.domain.sms

import com.example.data.local.ParseTemplateEntity
import com.example.data.local.SmsPaymentMode
import com.example.domain.util.DateUtils
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Layer A deterministic SMS regex engine + INR/date/ref/mode/confidence extractors.
 * Runs completely offline using positional capture groups from [ParseTemplateEntity].
 */
object SmsRegexEngine {

    private val UPI_REF_FALLBACK = Regex(
        "(?:UPI\\s*(?:Ref(?:\\s*No\\.?|\\s*ID)?|Txn\\s*ID)|UTR|Ref(?:\\s*No\\.?|no)?)[:\\s#-]*([0-9]{10,16}|[A-Za-z0-9]{10,22})",
        RegexOption.IGNORE_CASE
    )
    private val LAST4_FALLBACK = Regex(
        "(?:A/c|Acct|Account|Card)\\s*(?:No\\.?|ending(?:\\s+with)?)?\\s*[Xx*]*(\\d{4})\\b",
        RegexOption.IGNORE_CASE
    )
    private val AVAIL_BAL_FALLBACK = Regex(
        "(?:Avl|Avbl|Available)\\s*Bal(?:ance)?\\s*(?:is|:)?\\s*(?:Rs\\.?|INR|₹)\\s*([\\d,]+(?:\\.\\d{1,2})?)",
        RegexOption.IGNORE_CASE
    )
    private val CREDIT_LIMIT_FALLBACK = Regex(
        "(?:Avl|Avbl|Available)\\s*(?:Lmt|Limit)\\s*(?:is|:)?\\s*(?:Rs\\.?|INR|₹)\\s*([\\d,]+(?:\\.\\d{1,2})?)",
        RegexOption.IGNORE_CASE
    )
    private val ATM_REGEX = Regex("\\b(?:atm|cash\\s*withdrawal|withdrawn\\s+at\\s+atm)\\b", RegexOption.IGNORE_CASE)
    private val CC_BILL_REGEX = Regex(
        "\\b(?:credit\\s*card\\s*(?:bill|payment|repayment|dues)|cc\\s*bill\\s*pay|cred\\s+card\\s+pay|billdesk\\s+credit\\s+card)\\b",
        RegexOption.IGNORE_CASE
    )
    private val REFUND_REGEX = Regex("\\b(?:refund|reversal|reversed)\\b", RegexOption.IGNORE_CASE)
    private val SELF_TRANSFER_REGEX = Regex("\\b(?:self\\s*transfer|own\\s*account|internal\\s*transfer)\\b", RegexOption.IGNORE_CASE)

    fun senderMatchesPattern(sender: String, pattern: String): Boolean {
        val normSender = sender.trim().uppercase()
        val normPat = pattern.trim().uppercase()
        if (normPat.isEmpty() || normPat == "*") return true
        val core = SmsMessageFilter.extractSenderCore(normSender)
        return normPat.split('|').any { token ->
            val t = token.trim()
            t.isNotEmpty() && (t in normSender || t in core || normSender == t || core == t)
        }
    }

    fun parseWithTemplates(
        sender: String,
        body: String,
        receivedAtMillis: Long,
        templates: List<ParseTemplateEntity>
    ): ParsedSmsData? {
        val enabled = templates.filter { it.isEnabled }
        val specific = enabled.filter { it.senderPattern.trim() != "*" && senderMatchesPattern(sender, it.senderPattern) }
        val generic = enabled.filter { it.senderPattern.trim() == "*" }
        val ordered = specific + generic

        for (template in ordered) {
            val parsed = tryMatchTemplate(sender, body, receivedAtMillis, template)
            if (parsed != null) return parsed
        }
        return null
    }

    /** Guarded CharSequence wrapper that aborts regex evaluation after a tight wall-clock deadline to prevent ReDoS. */
    private class DeadlineCharSequence(
        private val inner: CharSequence,
        private val deadlineNanos: Long
    ) : CharSequence {
        override val length: Int get() = inner.length
        override fun get(index: Int): Char {
            if (System.nanoTime() > deadlineNanos) {
                throw RegexTimeoutException()
            }
            return inner[index]
        }
        override fun subSequence(startIndex: Int, endIndex: Int): CharSequence =
            DeadlineCharSequence(inner.subSequence(startIndex, endIndex), deadlineNanos)
        override fun toString(): String = inner.toString()
    }

    private class RegexTimeoutException : RuntimeException()

    fun isSafeRegexPattern(pattern: String): Boolean {
        if (pattern.length > 600) return false
        // Reject obvious catastrophic nested quantifiers like (a+)+ or (.*)*
        if (Regex("\\([^)]*[+*][^)]*\\)[+*]").containsMatchIn(pattern)) return false
        return runCatching { Regex(pattern) }.isSuccess
    }

    fun tryMatchTemplate(
        sender: String,
        body: String,
        receivedAtMillis: Long,
        template: ParseTemplateEntity
    ): ParsedSmsData? {
        if (body.length > 1600 || !isSafeRegexPattern(template.regex)) return null
        val regex = runCatching { Regex(template.regex) }.getOrNull() ?: return null
        val guarded = DeadlineCharSequence(body, System.nanoTime() + 25_000_000L) // 25ms max per template
        val match = try {
            regex.find(guarded)
        } catch (_: RegexTimeoutException) {
            return null
        } ?: return null
        val fieldMap = SmsFieldMapCodec.decode(template.fieldMap)

        fun groupVal(fieldKey: String): String? {
            val rawSpec = fieldMap[fieldKey] ?: return null
            for (part in rawSpec.split(',')) {
                val groupIdx = part.trim().toIntOrNull() ?: continue
                if (groupIdx <= 0 || groupIdx >= match.groupValues.size) continue
                val v = match.groupValues[groupIdx].trim()
                if (v.isNotEmpty()) return v
            }
            return null
        }

        val amountStr = groupVal("amount") ?: return null
        val amountPaise = parseInrAmountToPaise(amountStr) ?: return null
        if (amountPaise <= 0L) return null

        val rawDir = (groupVal("direction") ?: fieldMap["fixedDirection"]).orEmpty()
        val direction = normalizeDirection(rawDir, body) ?: return null

        val accountLast4 = (groupVal("accountLast4") ?: extractFallbackLast4(body))
            ?.filter { it.isDigit() }
            ?.takeLast(4)
            ?.takeIf { it.length == 4 }

        val upiRef = (groupVal("upiRef") ?: extractFallbackUpiRef(body))
            ?.trim()
            ?.takeIf { it.length in 6..32 && !it.equals(accountLast4) }

        val merchantRaw = cleanExtractedMerchant(groupVal("merchant"))
            ?: extractFallbackMerchant(body, upiRef)

        val rawDateStr = groupVal("dateTime")
        val parsedTs = parseSmsDateTimeMillis(rawDateStr, receivedAtMillis)
        val epochDay = DateUtils.epochDayFromMillis(parsedTs)

        val availBalancePaise = (groupVal("balance") ?: extractFallbackBalance(body))
            ?.let { parseInrAmountToPaise(it) }
        val creditLimitPaise = (groupVal("creditLimit") ?: extractFallbackCreditLimit(body))
            ?.let { parseInrAmountToPaise(it) }

        val mode = normalizePaymentMode(
            explicitMode = groupVal("mode") ?: fieldMap["fixedMode"],
            body = body,
            upiRef = upiRef,
            bankHint = fieldMap["bank"]
        )

        val qualityScore = fieldMap["quality"]?.toIntOrNull()?.coerceIn(25, 45)
            ?: if (template.senderPattern.trim() == "*") 38 else 44

        val lower = body.lowercase()
        val isAtm = ATM_REGEX.containsMatchIn(lower)
        val isCcBill = CC_BILL_REGEX.containsMatchIn(lower)
        val isRefund = direction == SmsDirection.CREDIT && REFUND_REGEX.containsMatchIn(lower)
        val isSelfHint = SELF_TRANSFER_REGEX.containsMatchIn(lower)

        return ParsedSmsData(
            amountPaise = amountPaise,
            direction = direction,
            accountLast4 = accountLast4,
            merchantRaw = merchantRaw,
            dateEpochDay = epochDay,
            timestampMillis = parsedTs,
            upiRef = upiRef,
            mode = mode,
            availableBalancePaise = availBalancePaise,
            creditLimitPaise = creditLimitPaise,
            bankHint = fieldMap["bank"] ?: SmsMessageFilter.inferBankDisplayName(sender, body),
            templateId = template.id,
            templateLabel = fieldMap["label"] ?: fieldMap["bank"],
            templateQualityScore = qualityScore,
            isRefundOrReversal = isRefund,
            isAtmWithdrawal = isAtm,
            isSelfTransferHint = isSelfHint,
            isCreditCardBillHint = isCcBill,
            parseSource = if (template.createdBy == com.example.data.local.TemplateCreator.GEMINI) SmsParseSource.GEMINI else SmsParseSource.REGEX
        )
    }

    fun parseInrAmountToPaise(raw: String): Long? {
        val cleaned = raw
            .replace(",", "")
            .replace("₹", "")
            .replace("Rs.", "", ignoreCase = true)
            .replace("Rs", "", ignoreCase = true)
            .replace("INR", "", ignoreCase = true)
            .trim()
        val bd = cleaned.toBigDecimalOrNull() ?: return null
        if (bd <= BigDecimal.ZERO) return null
        return runCatching {
            bd.multiply(BigDecimal(100))
                .setScale(0, RoundingMode.HALF_UP)
                .longValueExact()
                .takeIf { it > 0L }
        }.getOrNull()
    }

    fun normalizeDirection(rawDir: String, fullBody: String): String? {
        val lower = rawDir.trim().lowercase()
        return when {
            lower in setOf("debit", "debited", "spent", "paid", "sent", "withdrawn", "dr", "purchase") -> SmsDirection.DEBIT
            lower in setOf("credit", "credited", "received", "refunded", "cr") -> SmsDirection.CREDIT
            else -> {
                val bodyLower = fullBody.lowercase()
                when {
                    Regex("\\b(?:debited|spent|paid|sent|withdrawn)\\b").containsMatchIn(bodyLower) -> SmsDirection.DEBIT
                    Regex("\\b(?:credited|received|refunded)\\b").containsMatchIn(bodyLower) -> SmsDirection.CREDIT
                    else -> null
                }
            }
        }
    }

    fun normalizePaymentMode(
        explicitMode: String?,
        body: String,
        upiRef: String?,
        bankHint: String?
    ): String {
        val exp = explicitMode?.trim()?.uppercase()
        if (exp in setOf(SmsPaymentMode.UPI, SmsPaymentMode.CARD, SmsPaymentMode.NEFT, SmsPaymentMode.IMPS, SmsPaymentMode.ATM)) {
            return exp!!
        }
        val lower = body.lowercase()
        return when {
            ATM_REGEX.containsMatchIn(lower) -> SmsPaymentMode.ATM
            "upi" in lower || "vpa" in lower || !upiRef.isNullOrBlank() ||
                bankHint in setOf("Paytm", "PhonePe", "Google Pay") -> SmsPaymentMode.UPI
            "credit card" in lower || "debit card" in lower || "card ending" in lower ||
                " card xx" in lower || " card *" in lower -> SmsPaymentMode.CARD
            "neft" in lower -> SmsPaymentMode.NEFT
            "imps" in lower -> SmsPaymentMode.IMPS
            "rtgs" in lower -> SmsPaymentMode.NEFT
            else -> SmsPaymentMode.OTHER
        }
    }

    fun computeConfidence(
        templateQualityScore: Int,
        merchantKnown: Boolean,
        hasMerchantText: Boolean,
        accountMapped: Boolean,
        hasAccountLast4: Boolean,
        categoryKnown: Boolean,
        isCategoryGuess: Boolean
    ): SmsConfidenceBreakdown {
        val tScore = templateQualityScore.coerceIn(0, 45)
        val mScore = when {
            merchantKnown -> 20
            hasMerchantText -> 10
            else -> 0
        }
        val aScore = when {
            accountMapped -> 20
            hasAccountLast4 -> 8
            else -> 0
        }
        val cScore = when {
            categoryKnown && !isCategoryGuess -> 15
            categoryKnown && isCategoryGuess -> 7
            else -> 0
        }
        val total = (tScore + mScore + aScore + cScore).coerceIn(0, 100)
        return SmsConfidenceBreakdown(
            total = total,
            templateScore = tScore,
            merchantScore = mScore,
            accountScore = aScore,
            categoryScore = cScore
        )
    }

    fun parseSmsDateTimeMillis(rawDateTime: String?, fallbackMillis: Long): Long {
        if (rawDateTime.isNullOrBlank()) return fallbackMillis
        val normalized = rawDateTime
            .trim()
            .replace(Regex("(\\d{4}-\\d{2}-\\d{2}):(\\d{2}:\\d{2}:\\d{2})"), "$1 $2")
            .replace(",", " ")
            .replace(Regex("\\s+"), " ")

        val tz = DateUtils.appTimeZone()
        val formats = listOf(
            "dd-MM-yyyy HH:mm:ss",
            "dd/MM/yyyy HH:mm:ss",
            "dd-MM-yy HH:mm:ss",
            "dd/MM/yy HH:mm:ss",
            "yyyy-MM-dd HH:mm:ss",
            "dd-MMM-yyyy HH:mm:ss",
            "dd-MMM-yy HH:mm:ss",
            "dd-MM-yyyy HH:mm",
            "dd/MM/yyyy HH:mm",
            "dd-MM-yy HH:mm",
            "dd/MM/yy HH:mm",
            "dd-MMM-yyyy",
            "dd-MMM-yy",
            "ddMMMyy",
            "dd-MM-yyyy",
            "dd/MM/yyyy",
            "dd-MM-yy",
            "dd/MM/yy",
            "yyyy-MM-dd"
        )
        for (pattern in formats) {
            val sdf = SimpleDateFormat(pattern, Locale.US).apply {
                isLenient = false
                timeZone = tz
            }
            val parsed = runCatching { sdf.parse(normalized) }.getOrNull() ?: continue
            // If format had no time component, keep time-of-day from fallbackMillis when same day or noon
            val hasTime = ':' in pattern
            if (hasTime) return parsed.time
            val parsedCal = Calendar.getInstance(tz).apply { time = parsed }
            val fallbackCal = Calendar.getInstance(tz).apply { timeInMillis = fallbackMillis }
            parsedCal.set(Calendar.HOUR_OF_DAY, fallbackCal.get(Calendar.HOUR_OF_DAY))
            parsedCal.set(Calendar.MINUTE, fallbackCal.get(Calendar.MINUTE))
            parsedCal.set(Calendar.SECOND, fallbackCal.get(Calendar.SECOND))
            return parsedCal.timeInMillis
        }
        return fallbackMillis
    }

    private fun extractFallbackLast4(body: String): String? =
        LAST4_FALLBACK.find(body)?.groupValues?.getOrNull(1)

    private fun extractFallbackUpiRef(body: String): String? =
        UPI_REF_FALLBACK.find(body)?.groupValues?.getOrNull(1)

    private fun extractFallbackBalance(body: String): String? =
        AVAIL_BAL_FALLBACK.find(body)?.groupValues?.getOrNull(1)

    private fun extractFallbackCreditLimit(body: String): String? =
        CREDIT_LIMIT_FALLBACK.find(body)?.groupValues?.getOrNull(1)

    private fun extractFallbackMerchant(body: String, upiRef: String?): String? {
        val m = Regex(
            "(?:at|to|from|trf\\s+to|transfer\\s+to|towards|VPA)\\s+([A-Za-z0-9 .@&*_-]{2,40})(?:\\s+(?:on|Ref|UPI|Avl|Avbl|not\\s+you|If\\s+not)|[.;]|$)",
            RegexOption.IGNORE_CASE
        ).find(body)
        val candidate = cleanExtractedMerchant(m?.groupValues?.getOrNull(1))
        if (candidate != null && candidate != upiRef) return candidate
        return null
    }

    internal fun cleanExtractedMerchant(raw: String?): String? {
        val trimmed = raw
            ?.replace(Regex("\\s+"), " ")
            ?.trim(' ', '.', '-', ':', ';', ',')
            ?.takeIf { it.isNotBlank() } ?: return null
        // Strip trailing boilerplate if captured
        val cutMarkers = listOf(" ref ", " upi ", " avl bal", " avbl bal", " not you", " call ", " if not")
        var cleaned = trimmed
        val lower = cleaned.lowercase()
        for (marker in cutMarkers) {
            val idx = lower.indexOf(marker)
            if (idx > 1) {
                cleaned = cleaned.substring(0, idx).trim(' ', '.', '-', ':', ';', ',')
                break
            }
        }
        if (cleaned.length < 2) return null
        if (cleaned.all { it.isDigit() }) return null
        return cleaned
    }
}
