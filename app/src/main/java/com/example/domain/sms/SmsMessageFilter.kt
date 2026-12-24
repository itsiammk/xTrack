package com.example.domain.sms

import com.example.domain.util.DateUtils

/**
 * First-pass deterministic SMS filter.
 * Runs strictly on-device before any template matching or Gemini fallback.
 * Never allows real OTP payloads, promos, failed/pending alerts, balance-only alerts,
 * or login alerts to reach Gemini — while preserving legitimate transaction alerts that
 * carry safety footers ("Not you? Do not share OTP/PIN") or completed refund text.
 */
object SmsMessageFilter {

    private val DLT_HEADER_REGEX = Regex("^[A-Z0-9]{2}-[A-Z0-9]{3,14}(?:-[STPG])?$")
    private val ALPHA_HEADER_REGEX = Regex("^[A-Z0-9-]{4,16}$")
    private val NUMERIC_SHORTCODE_REGEX = Regex("^\\d{5,7}$")

    val KNOWN_BANK_KEYWORDS: List<Pair<String, String>> = listOf(
        "UBOI" to "Union Bank",
        "UNIONB" to "Union Bank",
        "UNION BANK" to "Union Bank",
        "SBIINB" to "SBI",
        "SBICRD" to "SBI Card",
        "ATMSBI" to "SBI",
        "SBIPSG" to "SBI",
        "CBSSBI" to "SBI",
        "SBIUPI" to "SBI",
        "SBI" to "SBI",
        "HDFCBK" to "HDFC Bank",
        "HDFCCC" to "HDFC Card",
        "HDFC" to "HDFC Bank",
        "ICICIB" to "ICICI Bank",
        "ICICIC" to "ICICI Card",
        "ICICI" to "ICICI Bank",
        "AXISBK" to "Axis Bank",
        "AXIS" to "Axis Bank",
        "PAYTMB" to "Paytm",
        "PYTM" to "Paytm",
        "PAYTM" to "Paytm",
        "PHONEPE" to "PhonePe",
        "PHPE" to "PhonePe",
        "PHNP" to "PhonePe",
        "GOOGLP" to "Google Pay",
        "GOOGLEPAY" to "Google Pay",
        "GPAY" to "Google Pay",
        "KOTAKB" to "Kotak Bank",
        "KOTAK" to "Kotak Bank",
        "INDUSB" to "IndusInd",
        "INDUS" to "IndusInd",
        "YESBNK" to "Yes Bank",
        "YESB" to "Yes Bank",
        "PNBSMS" to "PNB",
        "PNB" to "PNB",
        "BOBTXN" to "Bank of Baroda",
        "BARODA" to "Bank of Baroda",
        "CANBNK" to "Canara Bank",
        "CANARA" to "Canara Bank",
        "IDFCFB" to "IDFC First",
        "IDFC" to "IDFC First",
        "RBLBNK" to "RBL Bank",
        "RBLCRD" to "RBL Card",
        "FEDBNK" to "Federal Bank",
        "FEDERAL" to "Federal Bank",
        "CENTBK" to "Central Bank",
        "BOIIND" to "Bank of India",
        "IOB" to "IOB",
        "UCOBNK" to "UCO Bank",
        "IDBIBK" to "IDBI Bank",
        "SCBANK" to "Standard Chartered",
        "CITIBK" to "Citibank",
        "HSBC" to "HSBC",
        "AMEX" to "Amex",
        "SLICE" to "Slice",
        "ONECARD" to "OneCard",
        "CRED" to "CRED",
        "JUPITER" to "Jupiter",
        "FIMONEY" to "Fi Money",
        "FI" to "Fi Money",
        "BHIM" to "BHIM UPI",
        "AMAZONPAY" to "Amazon Pay",
        "AMZNPAY" to "Amazon Pay",
        "AIRBNK" to "Airtel Payments Bank",
        "JIOPAY" to "JioPay"
    )

    // Precompiled word-boundary regexes prevent "FI" matching "OFFICE"/"FINANCE" or "CRED" matching "CREDITED"
    private val KEYWORD_BOUNDARY_REGEXES: List<Triple<String, String, Regex>> =
        KNOWN_BANK_KEYWORDS.map { (kw, name) ->
            val rx = Regex("(?<![A-Z0-9])${Regex.escape(kw)}(?![A-Z0-9])", RegexOption.IGNORE_CASE)
            Triple(kw, name, rx)
        }

    // Body inference strictly excludes ambiguous short tokens and "CRED" (which appears in "CREDITED")
    private val SAFE_BODY_BANK_REGEXES: List<Pair<String, Regex>> = listOf(
        "Union Bank" to Regex("\\bunion\\s+bank\\b", RegexOption.IGNORE_CASE),
        "HDFC Bank" to Regex("\\bhdfc\\s+bank\\b", RegexOption.IGNORE_CASE),
        "HDFC Card" to Regex("\\bhdfc\\s+(?:bank\\s+)?(?:credit\\s+)?card\\b", RegexOption.IGNORE_CASE),
        "ICICI Bank" to Regex("\\bicici\\s+bank\\b", RegexOption.IGNORE_CASE),
        "Axis Bank" to Regex("\\baxis\\s+bank\\b", RegexOption.IGNORE_CASE),
        "SBI" to Regex("\\bsbi\\b|\\bstate\\s+bank\\b", RegexOption.IGNORE_CASE),
        "Kotak Bank" to Regex("\\bkotak\\s*(?:mahindra|bank)?\\b", RegexOption.IGNORE_CASE),
        "IndusInd" to Regex("\\bindusind\\b", RegexOption.IGNORE_CASE),
        "Yes Bank" to Regex("\\byes\\s+bank\\b", RegexOption.IGNORE_CASE),
        "IDFC First" to Regex("\\bidfc\\s*(?:first)?\\b", RegexOption.IGNORE_CASE),
        "Paytm" to Regex("\\bpaytm\\b", RegexOption.IGNORE_CASE),
        "PhonePe" to Regex("\\bphonepe\\b", RegexOption.IGNORE_CASE),
        "Google Pay" to Regex("\\bgoogle\\s*pay\\b|\\bgpay\\b", RegexOption.IGNORE_CASE),
        "Amazon Pay" to Regex("\\bamazon\\s*pay\\b", RegexOption.IGNORE_CASE),
        "OneCard" to Regex("\\bonecard\\b", RegexOption.IGNORE_CASE),
        "Amex" to Regex("\\bamex\\b|\\bamerican\\s+express\\b", RegexOption.IGNORE_CASE),
        "CRED" to Regex("\\bcred\\s+(?:club|pay|card|app)\\b", RegexOption.IGNORE_CASE),
        "Fi Money" to Regex("\\bfi\\s*money\\b|\\bfederal\\s+bank\\s+fi\\b", RegexOption.IGNORE_CASE)
    )

    private val TXN_SIGNAL_REGEX = Regex(
        "\\b(?:debited|credited|spent|paid|sent|received|withdrawn|upi|txn|txns|transaction|transfer|transferred|purchase|purchased|charged|autopay|auto-debit|autodebit)\\b",
        RegexOption.IGNORE_CASE
    )
    private val STRONG_TXN_ACTION_REGEX = Regex(
        "\\b(?:debited|credited|spent|paid|sent|received|withdrawn|charged|purchased|autopay|auto-debit|autodebit|transferred)\\b",
        RegexOption.IGNORE_CASE
    )
    private val CURRENCY_SIGNAL_REGEX = Regex("(?:rs\\.?|inr|₹)\\s*\\d", RegexOption.IGNORE_CASE)
    private val COMPLETED_REFUND_REGEX = Regex(
        "\\b(?:refund|reversal|reversed)\\b.*\\b(?:credited|processed|received|settled|back\\s+to)\\b",
        RegexOption.IGNORE_CASE
    )

    // True OTP payload detectors (vs benign security footers like "Not you? Do not share OTP/PIN")
    private val TRUE_OTP_PAYLOAD_REGEX = Regex(
        "(?:\\b(?:otp|mpin|cvv|passcode|verification\\s+code|security\\s+code|one[-\\s]time\\s+password|secret\\s+code)\\s*(?:is|:|-|for\\s+your|to\\s+complete|to\\s+authorize|to\\s+login|to\\s+verify)\\b|\\b\\d{4,8}\\s+is\\s+(?:your|the)\\s+(?:otp|one[-\\s]time\\s+password|verification\\s+code|code|pin)\\b|\\buse\\s+(?:otp|code)\\s+\\d{4,8}\\b|\\b(?:login|transaction|txn)\\s+otp\\b)",
        RegexOption.IGNORE_CASE
    )
    private val OTP_FOOTER_STRIP_REGEX = Regex(
        "(?:not\\s+you\\?|if\\s+not\\s+(?:done|initiated|you)|please\\s+call|to\\s+block|report\\s+fraud|never\\s+share|do\\s+not\\s+share).*$",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val GENERIC_OTP_WORD_REGEX = Regex(
        "\\b(?:otp|mpin|cvv|passcode|one[-\\s]time\\s+password|verification\\s+code|security\\s+code|secret\\s+code)\\b",
        RegexOption.IGNORE_CASE
    )

    private val PROMO_PHRASES = listOf(
        "pre-approved",
        "preapproved",
        "loan offer",
        "personal loan",
        "credit card offer",
        "upgrade your card",
        "apply now",
        "avail now",
        "click here",
        "zero cost emi",
        "convert into emi",
        "convert to emi",
        "emi available",
        "limited period",
        "festive offer",
        "cashback offer",
        "win upto",
        "win up to",
        "congratulations",
        "claim your",
        "reward points expiring",
        "due soon",
        "will be due on",
        "minimum amount due",
        "total amount due",
        "statement is generated",
        "e-statement",
        "bill generated"
    )
    private val PROMO_SHORT_URL_REGEX = Regex("\\b(?:bit\\.ly|tinyurl\\.com)/", RegexOption.IGNORE_CASE)

    private val FAILED_PHRASES = listOf(
        "failed",
        "declined",
        "unsuccessful",
        "could not be processed",
        "could not be completed",
        "not completed",
        "not processed",
        "insufficient balance",
        "insufficient funds",
        "bounced",
        "dishonoured",
        "rejected",
        "timed out",
        "reversal pending",
        "pending reversal",
        "will be reversed",
        "will be credited back",
        "transaction cancelled",
        "txn cancelled"
    )

    private val LOGIN_SECURITY_PHRASES = listOf(
        "logged in",
        "new login",
        "login alert",
        "successful login",
        "password changed",
        "pin changed",
        "mpin set",
        "upi pin set",
        "device registered",
        "sim changed",
        "kyc update",
        "re-kyc",
        "pan update",
        "nominee"
    )

    private val BALANCE_ONLY_PHRASES = listOf(
        "available balance is",
        "avail bal is",
        "avbl bal is",
        "current balance is",
        "clear balance is",
        "closing balance is",
        "mini statement",
        "balance enquiry",
        "bal enquiry"
    )

    private val CC_DUE_CUE_REGEX = Regex(
        "\\b(?:total\\s+(?:amount\\s+)?due|statement\\s+(?:is\\s+)?generated|e-statement|bill\\s+generated|min(?:imum)?\\s+(?:amount\\s+)?due)\\b",
        RegexOption.IGNORE_CASE
    )
    private val CC_DUE_TOTAL_REGEX = Regex(
        "(?:total\\s+(?:amount\\s+)?due|tot\\s+due|amt\\s+due)[:\\s-]*(?:rs\\.?|inr|₹)\\s*([\\d,]+(?:\\.\\d{1,2})?)",
        RegexOption.IGNORE_CASE
    )
    private val CC_DUE_MIN_REGEX = Regex(
        "(?:min(?:imum)?\\s+(?:amount\\s+)?due|mad)[:\\s-]*(?:rs\\.?|inr|₹)\\s*([\\d,]+(?:\\.\\d{1,2})?)",
        RegexOption.IGNORE_CASE
    )
    private val CC_DUE_DATE_REGEX = Regex(
        "(?:due\\s+(?:date|on|by)|pay\\s+by)[:\\s-]*([0-9]{1,2}[/-][0-9A-Za-z]{2,3}[/-][0-9]{2,4}|[0-9]{1,2}\\s+[A-Za-z]{3}(?:\\s+[0-9]{2,4})?)",
        RegexOption.IGNORE_CASE
    )
    private val CC_LAST4_REGEX = Regex(
        "(?:card)\\s*(?:no\\.?|ending(?:\\s+with)?)?\\s*[Xx*]*(\\d{4})\\b",
        RegexOption.IGNORE_CASE
    )

    fun extractSenderCore(sender: String): String {
        val upper = sender.trim().uppercase()
        val parts = upper.split('-').filter { it.isNotBlank() }
        return when {
            parts.size >= 2 && parts[0].length == 2 -> parts[1]
            parts.isNotEmpty() -> parts.first()
            else -> upper
        }
    }

    fun inferBankDisplayName(sender: String, body: String = ""): String? {
        val senderUpper = sender.trim().uppercase()
        val senderCore = extractSenderCore(senderUpper)
        for ((kw, name, rx) in KEYWORD_BOUNDARY_REGEXES) {
            if (senderCore == kw || senderUpper == kw || rx.containsMatchIn(senderUpper)) {
                return name
            }
        }
        // Fallback prefix match for 4+ char bank headers like HDFCBK, ICICIB, AXISBK
        for ((kw, name) in KNOWN_BANK_KEYWORDS) {
            if (kw.length >= 4 && kw != "CRED" && kw in senderCore) return name
        }
        if (body.isNotBlank()) {
            for ((name, rx) in SAFE_BODY_BANK_REGEXES) {
                if (rx.containsMatchIn(body)) return name
            }
        }
        return null
    }

    fun isBankOrUpiSender(
        sender: String,
        body: String,
        trackedRules: List<TrackedSenderRule>
    ): Pair<Boolean, String?> {
        val normalized = sender.trim().uppercase()
        if (normalized.isEmpty()) return false to null

        // Never treat ordinary 10-digit/12-digit personal phone numbers as bank/UPI SMS senders
        val digitsOnly = normalized.filter { it.isDigit() }
        if (digitsOnly.length >= 10 && normalized.count { it.isLetter() } == 0) {
            return false to null
        }

        val core = extractSenderCore(normalized)

        // Explicit user rules first (strict match — no short-pattern false positives)
        val matchedRule = trackedRules.firstOrNull { rule ->
            val p = rule.pattern.trim().uppercase()
            if (p.isEmpty()) return@firstOrNull false
            normalized == p || core == p || (p.length >= 4 && (p in normalized || core.startsWith(p)))
        }
        if (matchedRule != null) {
            return if (matchedRule.enabled) (true to matchedRule.displayName) else (false to null)
        }

        inferBankDisplayName(normalized, "")?.let { known ->
            return true to known
        }

        val lowerBody = body.lowercase()
        val hasStrongBankingWords = ("a/c" in lowerBody || "acct" in lowerBody || "account" in lowerBody ||
            "upi" in lowerBody || "card" in lowerBody || "bank" in lowerBody || "inr" in lowerBody || "rs." in lowerBody)

        // DLT header format XX-BANKNAME(-S/-T)
        val isDltFormat = DLT_HEADER_REGEX.matches(normalized) ||
            (ALPHA_HEADER_REGEX.matches(normalized) && normalized.any { it.isLetter() })
        if (isDltFormat && hasStrongBankingWords) {
            val inferred = inferBankDisplayName(normalized, body)
            return true to (inferred ?: core)
        }

        // Numeric bank shortcodes (e.g. 561615, 57575) when message clearly looks like a bank alert
        if (NUMERIC_SHORTCODE_REGEX.matches(normalized) && hasStrongBankingWords &&
            STRONG_TXN_ACTION_REGEX.containsMatchIn(lowerBody) &&
            CURRENCY_SIGNAL_REGEX.containsMatchIn(lowerBody)
        ) {
            val inferred = inferBankDisplayName(normalized, body) ?: "Bank ($normalized)"
            return true to inferred
        }

        return false to null
    }

    /** Detects credit card statement / bill-due SMS so xTrack can draft a Plan Reminder. */
    fun detectCreditCardBillDue(sender: String, body: String, receivedAtMillis: Long): CcBillDueInfo? {
        val lower = body.lowercase()
        if (!("card" in lower || "credit" in lower || "statement" in lower)) return null
        if (!CC_DUE_CUE_REGEX.containsMatchIn(body)) return null
        val totalStr = CC_DUE_TOTAL_REGEX.find(body)?.groupValues?.getOrNull(1) ?: return null
        val totalPaise = SmsRegexEngine.parseInrAmountToPaise(totalStr) ?: return null
        if (totalPaise <= 0L) return null
        val minPaise = CC_DUE_MIN_REGEX.find(body)?.groupValues?.getOrNull(1)?.let {
            SmsRegexEngine.parseInrAmountToPaise(it)
        }
        val dueDateStr = CC_DUE_DATE_REGEX.find(body)?.groupValues?.getOrNull(1)
        val dueDay = dueDateStr?.let {
            DateUtils.epochDayFromMillis(SmsRegexEngine.parseSmsDateTimeMillis(it, receivedAtMillis))
        }
        val last4 = CC_LAST4_REGEX.find(body)?.groupValues?.getOrNull(1)
        return CcBillDueInfo(
            totalDuePaise = totalPaise,
            minDuePaise = minPaise,
            dueEpochDay = dueDay,
            cardLast4 = last4,
            bankName = inferBankDisplayName(sender, body)
        )
    }

    fun evaluate(
        sender: String,
        body: String,
        trackedRules: List<TrackedSenderRule> = emptyList(),
        receivedAtMillis: Long = System.currentTimeMillis()
    ): SmsFilterDecision {
        val trimmedSender = sender.trim().uppercase()
        val trimmedBody = body.trim()
        if (trimmedSender.isEmpty() || trimmedBody.isEmpty()) {
            return SmsFilterDecision.Ignore("Empty sender or message")
        }

        val lower = trimmedBody.lowercase()
        val hasCurrency = CURRENCY_SIGNAL_REGEX.containsMatchIn(lower) ||
            Regex("\\b(?:debited|credited|spent|paid|withdrawn)\\s+(?:by\\s+|for\\s+)?\\d", RegexOption.IGNORE_CASE).containsMatchIn(lower)
        val hasStrongTxn = STRONG_TXN_ACTION_REGEX.containsMatchIn(lower)
        val isCompletedRefund = COMPLETED_REFUND_REGEX.containsMatchIn(lower)

        // 1. Strict OTP check — ALWAYS block true OTP payloads,
        //    but DO NOT drop real debit/credit alerts that merely carry a footer like "Not you? Do not share OTP/PIN"
        val bodyWithoutFooter = OTP_FOOTER_STRIP_REGEX.replace(trimmedBody, " ").trim()
        val bodyWithoutFooterLower = bodyWithoutFooter.lowercase()
        if (TRUE_OTP_PAYLOAD_REGEX.containsMatchIn(trimmedBody)) {
            return SmsFilterDecision.Ignore("OTP or verification alert")
        }
        if (GENERIC_OTP_WORD_REGEX.containsMatchIn(bodyWithoutFooter) && !(hasStrongTxn && hasCurrency)) {
            return SmsFilterDecision.Ignore("OTP or verification alert")
        }
        if (("do not share" in lower || "never share" in lower) && !(hasStrongTxn && hasCurrency)) {
            return SmsFilterDecision.Ignore("OTP or verification alert")
        }

        // 2. Sender check (bank/UPI ID pattern, numeric bank shortcode, or tracked sender rule)
        val (senderAllowed, matchedLabel) = isBankOrUpiSender(trimmedSender, trimmedBody, trackedRules)
        if (!senderAllowed) {
            return SmsFilterDecision.Ignore("Non-bank or disabled sender")
        }

        // 3. Login / security / KYC alerts (unless actual debit/credit occurred)
        if (LOGIN_SECURITY_PHRASES.any { it in lower } && !hasCurrency) {
            return SmsFilterDecision.Ignore("Login or security alert")
        }

        // 4. Failed / declined / pending reversal alerts — strip security footers first ("to report declined/fraud call...")
        //    and allow completed refunds ("failed txn reversed and credited")
        if (!isCompletedRefund && FAILED_PHRASES.any { it in bodyWithoutFooterLower }) {
            return SmsFilterDecision.Ignore("Failed, declined, or pending alert")
        }

        // 5. Credit card statement / bill-due alerts are allowed through so pipeline can draft a Plan reminder
        if (detectCreditCardBillDue(trimmedSender, trimmedBody, receivedAtMillis) != null && !hasStrongTxn) {
            return SmsFilterDecision.Keep(
                normalizedSender = trimmedSender,
                senderCore = extractSenderCore(trimmedSender),
                matchedRuleLabel = matchedLabel
            )
        }

        // 6. Promo / loan / marketing alerts (strip footers and allow real txns carrying promo upsell footers like "Win cashback on...")
        if (!(hasStrongTxn && hasCurrency) && PROMO_PHRASES.any { it in bodyWithoutFooterLower }) {
            return SmsFilterDecision.Ignore("Promotional or bill reminder SMS")
        }
        if (PROMO_SHORT_URL_REGEX.containsMatchIn(bodyWithoutFooterLower) && !(hasStrongTxn && hasCurrency)) {
            return SmsFilterDecision.Ignore("Promotional link SMS")
        }

        // 7. Balance-only alerts
        if (BALANCE_ONLY_PHRASES.any { it in lower } && !hasStrongTxn) {
            return SmsFilterDecision.Ignore("Balance-only alert")
        }
        if ("balance" in lower && !hasStrongTxn && "upi" !in lower) {
            return SmsFilterDecision.Ignore("Balance-only alert")
        }

        // 8. Must carry transaction keywords AND an amount
        val hasTxnWord = TXN_SIGNAL_REGEX.containsMatchIn(lower) || isCompletedRefund
        if (!hasTxnWord) {
            return SmsFilterDecision.Ignore("No debit/credit/UPI transaction keyword")
        }
        if (!hasCurrency) {
            return SmsFilterDecision.Ignore("No transaction amount detected")
        }

        return SmsFilterDecision.Keep(
            normalizedSender = trimmedSender,
            senderCore = extractSenderCore(trimmedSender),
            matchedRuleLabel = matchedLabel
        )
    }
}
