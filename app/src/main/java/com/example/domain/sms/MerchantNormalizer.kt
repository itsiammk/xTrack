package com.example.domain.sms

/**
 * Normalizes messy Indian bank/UPI merchant strings, Hinglish variations, and VPAs
 * into canonical keys for merchant_memory, deduplication, and P2P detection.
 */
object MerchantNormalizer {

    private val PREFIX_REGEX = Regex(
        "^(?:upi|pos|vps|imps|neft|rtgs|mmt|ecom|bil|ach|nach|ecs|p2m|p2a|p2p|trf\\s+to|trf\\s+from|transfer\\s+to|transfer\\s+from|paid\\s+to|sent\\s+to|received\\s+from)[\\s:/-]+",
        RegexOption.IGNORE_CASE
    )
    private val VPA_HANDLE_REGEX = Regex("@[a-z0-9._-]{2,24}\\b", RegexOption.IGNORE_CASE)
    private val NOISE_TOKENS = setOf(
        "pvt", "ltd", "private", "limited", "llp", "inc", "india",
        "blr", "del", "mum", "hyd", "chn", "pun", "kol", "ggn", "noida",
        "upi", "tx", "txn", "order", "ord", "inv", "pos", "ecom",
        "vpa", "ref", "id"
    )
    private val BUSINESS_KEYWORDS = setOf(
        "pvt", "ltd", "llp", "inc", "mart", "store", "shop", "traders", "enterprise", "enterprises",
        "service", "services", "food", "foods", "cafe", "coffee", "restaurant", "hotel", "dhaba",
        "kitchen", "bakery", "sweets", "pharmacy", "medical", "medicos", "hospital", "clinic",
        "labs", "diagnostics", "petrol", "fuel", "fuels", "pump", "motors", "auto", "garage",
        "travel", "travels", "airlines", "indigo", "vistara", "airindia", "railway", "irctc",
        "metro", "telecom", "digital", "solutions", "technologies", "tech", "systems", "pay",
        "wallet", "swiggy", "zomato", "uber", "ola", "rapido", "amazon", "flipkart", "blinkit",
        "zepto", "instamart", "bigbasket", "dmart", "reliance", "jio", "airtel", "vodafone",
        "nykaa", "myntra", "ajio", "meesho", "netflix", "spotify", "hotstar", "bookmyshow",
        "pvr", "inox", "apollo", "pharmeasy", "1mg", "starbucks", "dominos", "kfc", "mcdonald",
        "subway", "pizza", "chai", "tea", "kirana", "supermarket", "grofers", "dunzo", "bharatpe",
        "razorpay", "cashfree", "payu", "billdesk", "bescom", "mahadiscom", "tata", "adani",
        "torrent", "gym", "fitness", "salon", "saloon", "studio", "academy", "school", "college",
        "university", "rent", "broadband", "fibernet", "gas", "water", "fastag", "cred"
    )
    private val GENERIC_NON_PERSON_WORDS = setOf(
        "cash", "self", "bank", "unknown", "merchant", "customer", "user", "account",
        "transfer", "atm", "withdrawal", "deposit", "refund", "reversal", "salary",
        "interest", "dividend", "charges", "fee", "fees", "tax", "emi", "loan", "bill",
        "payment", "credit", "debit", "card", "upi", "wallet", "vpa"
    )

    // Strictly unambiguous national brand alias collapsing (avoid collapsing distinct local shops like "Sharma Kirana" vs "Gupta Kirana")
    private val BRAND_ALIASES: List<Pair<Regex, String>> = listOf(
        Regex("\\bswiggy\\b", RegexOption.IGNORE_CASE) to "swiggy",
        Regex("\\bzomato\\b", RegexOption.IGNORE_CASE) to "zomato",
        Regex("\\bblinkit\\b|\\bgrofers\\b", RegexOption.IGNORE_CASE) to "blinkit",
        Regex("\\bzepto\\b", RegexOption.IGNORE_CASE) to "zepto",
        Regex("\\bbig\\s*basket\\b", RegexOption.IGNORE_CASE) to "bigbasket",
        Regex("\\bamazon(?:\\s*pay)?\\b", RegexOption.IGNORE_CASE) to "amazon",
        Regex("\\bflipkart\\b", RegexOption.IGNORE_CASE) to "flipkart",
        Regex("\\buber\\b", RegexOption.IGNORE_CASE) to "uber",
        Regex("\\bola\\s*(?:cabs|money|electric)?\\b", RegexOption.IGNORE_CASE) to "ola",
        Regex("\\brapido\\b", RegexOption.IGNORE_CASE) to "rapido",
        Regex("\\bdmart\\b|\\bd\\s*mart\\b", RegexOption.IGNORE_CASE) to "dmart",
        Regex("\\bchai\\s*point\\b", RegexOption.IGNORE_CASE) to "chai point",
        Regex("\\bmilk\\s*basket\\b", RegexOption.IGNORE_CASE) to "milkbasket",
        Regex("\\bapollo\\s*(?:pharmacy|hospital)?\\b", RegexOption.IGNORE_CASE) to "apollo",
        Regex("\\bnetflix\\b", RegexOption.IGNORE_CASE) to "netflix",
        Regex("\\bairtel\\b", RegexOption.IGNORE_CASE) to "airtel",
        Regex("\\bjio\\b", RegexOption.IGNORE_CASE) to "jio"
    )

    fun normalizeKey(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        var s = raw.trim()

        // Strip repeated routing prefixes like "UPI/P2M/" or "POS/"
        repeat(3) {
            val next = s.replace(PREFIX_REGEX, "").trim()
            if (next == s) return@repeat
            s = next
        }

        // Remove VPA handles (@okaxis, @ybl, etc.)
        s = s.replace(VPA_HANDLE_REGEX, " ")

        // Replace separators with spaces
        s = s.replace(Regex("[*/_.,:;\\-#()]+"), " ")

        // Remove pure numbers and alphanumeric order/terminal codes containing 3+ digits
        val tokens = s.lowercase()
            .split(Regex("\\s+"))
            .filter { tok ->
                tok.isNotBlank() &&
                    tok !in NOISE_TOKENS &&
                    !tok.all { it.isDigit() } &&
                    tok.count { it.isDigit() } < 3
            }

        val joined = tokens.joinToString(" ").trim()
        if (joined.isEmpty()) return ""

        for ((brandRegex, canonical) in BRAND_ALIASES) {
            if (brandRegex.containsMatchIn(joined)) {
                return canonical
            }
        }
        return joined
    }

    fun toDisplayName(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        var s = raw.trim()
        repeat(2) {
            s = s.replace(PREFIX_REGEX, "").trim()
        }
        val hadVpa = VPA_HANDLE_REGEX.containsMatchIn(s)
        s = s.replace(VPA_HANDLE_REGEX, "")
        if (hadVpa) {
            s = s.replace('.', ' ').replace('-', ' ')
        }
        s = s.replace(Regex("[*_/]+"), " ")
        s = s.replace(Regex("\\b\\d{4,}\\b"), " ")
        s = s.replace(Regex("\\s+"), " ").trim(' ', '.', '-', ':', ';')
        if (s.length < 2) return null

        // Preserve nice casing if mixed case already, else Title Case uppercase strings
        val isAllUpper = s.any { it.isLetter() } && s.filter { it.isLetter() }.all { it.isUpperCase() }
        val isAllLower = s.any { it.isLetter() } && s.filter { it.isLetter() }.all { it.isLowerCase() }
        return if (isAllUpper || isAllLower) {
            s.split(' ')
                .filter { it.isNotBlank() }
                .joinToString(" ") { word ->
                    word.lowercase().replaceFirstChar { ch -> ch.uppercaseChar() }
                }
        } else {
            s
        }
    }

    /**
     * Heuristic to identify person-to-person UPI transfers vs commercial merchants.
     * Used only when merchant isn't in merchant_memory yet so the app asks once: "Expense or Ledger?"
     */
    fun isLikelyPersonName(rawMerchant: String?, mode: String, body: String): Boolean {
        if (rawMerchant.isNullOrBlank()) return false
        val bodyLower = body.lowercase()
        if ("/p2m/" in bodyLower) return false

        val hasVpa = VPA_HANDLE_REGEX.containsMatchIn(rawMerchant)
        val hasPersonalVpa = Regex("@(?:okaxis|okhdfcbank|okicici|oksbi|ybl|ibl|axl|paytm|apl)\\b", RegexOption.IGNORE_CASE)
            .containsMatchIn(rawMerchant)
        val clean = rawMerchant.replace(VPA_HANDLE_REGEX, " ")
            .replace(Regex("[._-]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        val words = clean.split(' ').filter { it.isNotBlank() }
        if (words.isEmpty() || words.size > 4) return false

        val lowerWords = words.map { it.lowercase() }
        if (lowerWords.any { it in BUSINESS_KEYWORDS || it in GENERIC_NON_PERSON_WORDS }) {
            return false
        }
        // Reject business-like codes / digits unless phone-number-style handle
        if (words.any { w -> w.any { !it.isLetter() } }) {
            val digits = rawMerchant.filter { it.isDigit() }
            if (digits.length in 10..12 && hasVpa) return true
            return false
        }

        // Strong positive cues: UPI P2A, or >= 2 proper name words ("Rahul Sharma"), or personal VPA with dot ("rahul.sharma@okaxis")
        val allAlphabeticWords = words.all { w -> w.length in 2..18 && w.all { it.isLetter() } }
        if (!allAlphabeticWords) return false

        if ("/p2a/" in bodyLower) return true
        if (words.size in 2..3) return true
        if (hasPersonalVpa && '.' in rawMerchant.substringBefore('@')) return true
        if (mode == "UPI" && hasVpa && words.size == 1 && words[0].length >= 4) {
            return !BRAND_ALIASES.any { (rx, _) -> rx.containsMatchIn(words[0]) }
        }
        return false
    }

    fun tokenSimilarity(a: String?, b: String?): Double {
        val ka = normalizeKey(a)
        val kb = normalizeKey(b)
        if (ka.isEmpty() || kb.isEmpty()) return 0.0
        if (ka == kb) return 1.0
        // Only treat substring as strong match if shorter string is >= 6 chars and >= 65% of longer string
        val shorter = if (ka.length <= kb.length) ka else kb
        val longer = if (ka.length <= kb.length) kb else ka
        if (shorter.length >= 6 && shorter in longer && shorter.length.toDouble() / longer.length.toDouble() >= 0.65) {
            return 0.9
        }
        val ta = ka.split(' ').filter { it.length >= 2 }.toSet()
        val tb = kb.split(' ').filter { it.length >= 2 }.toSet()
        if (ta.isEmpty() || tb.isEmpty()) return 0.0
        val inter = ta.intersect(tb).size.toDouble()
        val union = ta.union(tb).size.toDouble()
        return if (union == 0.0) 0.0 else inter / union
    }
}
