package com.example.domain.sms

/**
 * First-pass deterministic SMS filter.
 * Runs strictly on-device before any template matching or Gemini fallback.
 * Never allows OTPs, promos, failed/pending alerts, balance-only alerts, or logins to reach Gemini.
 */
object SmsMessageFilter {

    // DLT transactional sender headers in India: e.g. VM-UBOI, AD-HDFCBK, AX-ICICIB, JX-SBIINB-S, TM-PAYTMB
    private val DLT_HEADER_REGEX = Regex("^[A-Z0-9]{2}-[A-Z0-9]{3,14}(?:-[STPG])?$")
    private val ALPHA_HEADER_REGEX = Regex("^[A-Z0-9-]{4,16}$")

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
        "FI" to "Fi Money",
        "BHIM" to "BHIM UPI",
        "AMAZONPAY" to "Amazon Pay",
        "AMZNPAY" to "Amazon Pay",
        "AIRBNK" to "Airtel Payments Bank",
        "JIOPAY" to "JioPay"
    )

    // Required transaction intent words (or completed refund signals)
    private val TXN_SIGNAL_REGEX = Regex(
        "\\b(?:debited|credited|spent|paid|sent|received|withdrawn|upi|txn|txns|transaction|transfer|transferred|purchase|purchased|charged|autopay|auto-debit|autodebit)\\b",
        RegexOption.IGNORE_CASE
    )

    private val CURRENCY_SIGNAL_REGEX = Regex(
        "(?:rs\\.?|inr|₹)\\s*\\d",
        RegexOption.IGNORE_CASE
    )

    // Strict OTP rejection — never let OTPs leave the device or be processed
    private val OTP_PHRASES = listOf(
        "one time password",
        "one-time password",
        "verification code",
        "security code",
        "do not share",
        "never share",
        "valid for ",
        "expires in",
        "secret code",
        "login otp",
        "transaction otp"
    )
    private val OTP_WORD_REGEX = Regex("\\b(?:otp|mpin|cvv|passcode)\\b", RegexOption.IGNORE_CASE)

    // Strict promo/marketing rejection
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
        "bill generated",
        "bit.ly/",
        "tinyurl.com/"
    )

    // Failed / declined / pending-reversal rejection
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

    // Login / security / KYC alert rejection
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

    // Balance-only alert cues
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
    private val STRONG_TXN_ACTION_REGEX = Regex(
        "\\b(?:debited|credited|spent|paid|sent|received|withdrawn|charged|purchased|autopay|auto-debit|transferred)\\b",
        RegexOption.IGNORE_CASE
    )

    private val COMPLETED_REFUND_REGEX = Regex(
        "\\b(?:refund|reversal|reversed)\\b.*\\b(?:credited|processed|received|settled)\\b",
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
        for ((kw, name) in KNOWN_BANK_KEYWORDS) {
            if (kw in senderUpper) return name
        }
        val bodyUpper = body.uppercase()
        for ((kw, name) in KNOWN_BANK_KEYWORDS) {
            if (kw.length >= 4 && kw in bodyUpper) return name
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

        // Check explicit user rules first (disabled rule blocks this sender)
        val matchedRule = trackedRules.firstOrNull { rule ->
            val p = rule.pattern.trim().uppercase()
            p.isNotEmpty() && (normalized == p || core == p || p in normalized || normalized in p)
        }
        if (matchedRule != null) {
            return if (matchedRule.enabled) (true to matchedRule.displayName) else (false to null)
        }

        // Known bank or UPI name in sender
        inferBankDisplayName(normalized, "")?.let { known ->
            return true to known
        }

        // DLT header format XX-BANKNAME(-S/-T) where core has letters + body mentions bank/UPI/card
        val isDltFormat = DLT_HEADER_REGEX.matches(normalized) ||
            (ALPHA_HEADER_REGEX.matches(normalized) && normalized.any { it.isLetter() })
        if (isDltFormat) {
            val inferred = inferBankDisplayName(normalized, body)
            if (inferred != null) return true to inferred
            val lowerBody = body.lowercase()
            if ("a/c" in lowerBody || "acct" in lowerBody || "account" in lowerBody ||
                "upi" in lowerBody || "card" in lowerBody || "bank" in lowerBody
            ) {
                return true to core
            }
        }

        return false to null
    }

    fun evaluate(
        sender: String,
        body: String,
        trackedRules: List<TrackedSenderRule> = emptyList()
    ): SmsFilterDecision {
        val trimmedSender = sender.trim().uppercase()
        val trimmedBody = body.trim()
        if (trimmedSender.isEmpty() || trimmedBody.isEmpty()) {
            return SmsFilterDecision.Ignore("Empty sender or message")
        }

        val lower = trimmedBody.lowercase()

        // 1. Strict OTP check (highest priority)
        if (OTP_WORD_REGEX.containsMatchIn(lower) || OTP_PHRASES.any { it in lower }) {
            return SmsFilterDecision.Ignore("OTP or verification alert")
        }

        // 2. Sender check (bank/UPI ID pattern or tracked sender rule)
        val (senderAllowed, matchedLabel) = isBankOrUpiSender(trimmedSender, trimmedBody, trackedRules)
        if (!senderAllowed) {
            return SmsFilterDecision.Ignore("Non-bank or disabled sender")
        }

        // 3. Login / security / KYC alerts
        if (LOGIN_SECURITY_PHRASES.any { it in lower } && !CURRENCY_SIGNAL_REGEX.containsMatchIn(lower)) {
            return SmsFilterDecision.Ignore("Login or security alert")
        }

        // 4. Failed / declined / pending reversal alerts
        if (FAILED_PHRASES.any { it in lower }) {
            return SmsFilterDecision.Ignore("Failed, declined, or pending alert")
        }

        // 5. Promo / loan / bill-due reminder alerts
        if (PROMO_PHRASES.any { it in lower }) {
            return SmsFilterDecision.Ignore("Promotional or bill reminder SMS")
        }

        // 6. Balance-only alerts (allow only if an actual transaction verb is also present)
        if (BALANCE_ONLY_PHRASES.any { it in lower } && !STRONG_TXN_ACTION_REGEX.containsMatchIn(lower)) {
            return SmsFilterDecision.Ignore("Balance-only alert")
        }
        if ("balance" in lower && !STRONG_TXN_ACTION_REGEX.containsMatchIn(lower) && "upi" !in lower) {
            return SmsFilterDecision.Ignore("Balance-only alert")
        }

        // 7. Must carry transaction keywords AND an amount
        val hasTxnWord = TXN_SIGNAL_REGEX.containsMatchIn(lower) || COMPLETED_REFUND_REGEX.containsMatchIn(lower)
        if (!hasTxnWord) {
            return SmsFilterDecision.Ignore("No debit/credit/UPI transaction keyword")
        }
        if (!CURRENCY_SIGNAL_REGEX.containsMatchIn(lower) &&
            !Regex("\\b(?:debited|credited|spent|paid|withdrawn)\\s+(?:by\\s+|for\\s+)?\\d", RegexOption.IGNORE_CASE).containsMatchIn(lower)
        ) {
            return SmsFilterDecision.Ignore("No transaction amount detected")
        }

        return SmsFilterDecision.Keep(
            normalizedSender = trimmedSender,
            senderCore = extractSenderCore(trimmedSender),
            matchedRuleLabel = matchedLabel
        )
    }
}
