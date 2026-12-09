package com.example.ai

import com.example.data.local.AccountType
import com.example.data.local.BuyDueType
import com.example.data.local.ReminderRepeat
import com.example.domain.util.DateUtils
import com.example.domain.util.MoneyUtils

/**
 * Offline regex/keyword helper used ONLY to prefill manual Add forms when AI fails or is offline.
 * Never auto-saves and never replaces AI parsing.
 */
object RuleParser {

    enum class ManualTab { EXPENSE, INCOME, TRANSFER, LEND_BORROW, BUY, TODO, REMINDER }

    data class ManualPrefill(
        val tab: ManualTab = ManualTab.EXPENSE,
        val amountText: String = "",
        val titleOrNote: String = "",
        val personHint: String = "",
        val lendSubKind: Int = 0, // 0=LEND, 1=BORROW, 2=REPAY_RECEIVED, 3=REPAY_PAID
        val dueType: String = BuyDueType.NONE,
        val dateEpochDay: Long = DateUtils.todayEpochDay(),
        val reminderTime: String? = null,
        val reminderRepeat: String = ReminderRepeat.NONE,
        val fromAccountTypeHint: String? = null,
        val toAccountTypeHint: String? = null
    )

    private val monthsPattern =
        "jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|jun(?:e)?|jul(?:y)?|aug(?:ust)?|sep(?:t|tember)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?"

    private val dayMonthInlineRegex = Regex(
        """\b(\d{1,2}(?:st|nd|rd|th)?\s+(?:of\s+)?(?:$monthsPattern)(?:[,\s]+\d{2,4})?)\b""",
        RegexOption.IGNORE_CASE
    )
    private val monthDayInlineRegex = Regex(
        """\b((?:$monthsPattern)\s+\d{1,2}(?:st|nd|rd|th)?(?:[,\s]+\d{2,4})?)\b""",
        RegexOption.IGNORE_CASE
    )
    private val slashDateInlineRegex = Regex("""\b(\d{1,2}[/-]\d{1,2}(?:[/-]\d{2,4})?)\b""")

    private val clockTimeInlineRegex = Regex(
        """\b(\d{1,2}:\d{2}\s*(?:am|pm)?|\d{1,2}\s*(?:am|pm))\b""",
        RegexOption.IGNORE_CASE
    )
    private val bajeTimeRegex = Regex("""\b(\d{1,2})\s*baje\b""", RegexOption.IGNORE_CASE)

    // Matches "₹15,000", "rs 15000", "15000 rs", "150000rs", "20k", "1.5 lakh", or standalone numbers
    private val currencyPrefixedAmountRegex = Regex(
        """(?:₹|rs\.?|inr)\s*(\d[\d,]*(?:\.\d+)?(?:\s*(?:k|lakh|lakhs|lac|lacs|l|cr|crore|crores|hazaar|hazar|thousand|sau))?)""",
        RegexOption.IGNORE_CASE
    )
    private val currencySuffixedAmountRegex = Regex(
        """(\d[\d,]*(?:\.\d+)?(?:\s*(?:k|lakh|lakhs|lac|lacs|l|cr|crore|crores|hazaar|hazar|thousand|sau))?)\s*(?:rs\.?|rupees?|rupaye|inr|₹)(?=\s|$|[,;!?.)])""",
        RegexOption.IGNORE_CASE
    )
    private val unitAmountRegex = Regex(
        """\b(\d[\d,]*(?:\.\d+)?\s*(?:k|lakh|lakhs|lac|lacs|cr|crore|crores|hazaar|hazar|thousand|sau))\b""",
        RegexOption.IGNORE_CASE
    )
    private val plainNumberRegex = Regex("""\b(\d[\d,]*(?:\.\d+)?)\b""")

    private val englishToPersonRegex = Regex(
        """\b(?:to|from)\s+([A-Za-z][A-Za-z]+)\b""",
        RegexOption.IGNORE_CASE
    )
    private val hinglishPersonRegex = Regex(
        """\b([A-Za-z][A-Za-z]+)\s+(?:ko|ne|se)\b""",
        RegexOption.IGNORE_CASE
    )
    private val personReturnedRegex = Regex(
        """^([A-Za-z][A-Za-z]+)\s+(?:returned|repaid|paid back|gave back)\b""",
        RegexOption.IGNORE_CASE
    )

    fun extractPrefill(rawText: String): ManualPrefill {
        val text = rawText.trim()
        val lower = text.lowercase()

        val isCreditCardBill =
            ("credit card" in lower || "cc bill" in lower || "card bill" in lower) &&
                ("bill" in lower || "bhara" in lower || "bhar" in lower || "paid" in lower ||
                    "pay" in lower || "payment" in lower || "to credit card" in lower || "settled" in lower)

        val isEnglishLendBorrow =
            ("lent " in lower || "borrowed " in lower || "gave " in lower || "repaid " in lower || "returned " in lower || "paid back" in lower) &&
                (" to " in lower || " from " in lower || personReturnedRegex.containsMatchIn(text))

        // 1. Detect likely tab first so date resolution knows past vs future tense
        val tab = when {
            isCreditCardBill -> ManualTab.TRANSFER
            "transfer" in lower -> ManualTab.TRANSFER
            "anniversary" in lower || "birthday" in lower || "bday" in lower || "wish" in lower || "remind" in lower || "yaad" in lower -> ManualTab.REMINDER
            "lena hai" in lower || "buy" in lower || "kharidna" in lower || "order karna" in lower -> ManualTab.BUY
            "todo" in lower || "to-do" in lower || "karna hai" in lower -> ManualTab.TODO
            isEnglishLendBorrow -> ManualTab.LEND_BORROW
            ("wapas" in lower || "returned" in lower || "diye" in lower || "udhar" in lower || "lent" in lower || "borrowed" in lower) &&
                ("ko " in lower || "ne " in lower || "se " in lower) -> ManualTab.LEND_BORROW
            "salary" in lower || "received" in lower || "mila" in lower || "mile" in lower || "income" in lower -> ManualTab.INCOME
            else -> ManualTab.EXPENSE
        }

        val preferPast = tab in setOf(ManualTab.EXPENSE, ManualTab.INCOME, ManualTab.TRANSFER, ManualTab.LEND_BORROW)
        val today = DateUtils.todayEpochDay()

        // 2. Extract date & strip date span from text before scanning for amounts
        var textWithoutDateAndTime = text
        var dateEpoch: Long? = null

        val dateMatch = dayMonthInlineRegex.find(text)
            ?: monthDayInlineRegex.find(text)
            ?: slashDateInlineRegex.find(text)

        if (dateMatch != null) {
            val parsed = DateUtils.parseFlexibleDate(
                raw = dateMatch.groupValues[1],
                referenceToday = today,
                preferPast = preferPast
            )
            if (parsed != null) {
                dateEpoch = parsed
                textWithoutDateAndTime = textWithoutDateAndTime.replaceRange(dateMatch.range, " ")
            }
        }

        if (dateEpoch == null) {
            dateEpoch = when {
                "parso" in lower -> if (preferPast) today - 2 else today + 2
                "kal" in lower -> if (preferPast) today - 1 else today + 1
                "tomorrow" in lower -> today + 1
                "yesterday" in lower -> today - 1
                else -> today
            }
        }

        // 3. Extract time & strip time span from text before scanning for amounts
        var reminderTime: String? = null
        val clockMatch = clockTimeInlineRegex.find(textWithoutDateAndTime)
        if (clockMatch != null) {
            val norm = DateUtils.normalizeTimeTo24h(clockMatch.groupValues[1])
            if (norm != null) {
                reminderTime = norm
                textWithoutDateAndTime = textWithoutDateAndTime.replaceRange(clockMatch.range, " ")
            }
        } else {
            val bajeMatch = bajeTimeRegex.find(textWithoutDateAndTime)
            if (bajeMatch != null) {
                var hr = bajeMatch.groupValues[1].toIntOrNull()
                if (hr != null && hr in 1..23) {
                    if (hr in 1..11 && ("shaam" in lower || "evening" in lower || "raat" in lower || "night" in lower || "dopahar" in lower || "afternoon" in lower)) {
                        hr += 12
                    }
                    reminderTime = "%02d:00".format(java.util.Locale.US, hr)
                    textWithoutDateAndTime = textWithoutDateAndTime.replaceRange(bajeMatch.range, " ")
                }
            } else {
                reminderTime = when {
                    "subah" in lower || "morning" in lower -> "09:00"
                    "dopahar" in lower || "afternoon" in lower -> "13:00"
                    "shaam" in lower || "evening" in lower -> "18:00"
                    "raat" in lower || "night" in lower -> "21:00"
                    else -> null
                }
            }
        }

        // 4. Extract amount cleanly from remaining text (never confused by "5th nov" or "7:30 pm")
        val rawAmountCandidate = currencyPrefixedAmountRegex.find(textWithoutDateAndTime)?.groupValues?.getOrNull(1)
            ?: currencySuffixedAmountRegex.find(textWithoutDateAndTime)?.groupValues?.getOrNull(1)
            ?: unitAmountRegex.find(textWithoutDateAndTime)?.groupValues?.getOrNull(1)
            ?: plainNumberRegex.find(textWithoutDateAndTime)?.groupValues?.getOrNull(1)

        val parsedPaise = rawAmountCandidate?.let { MoneyUtils.parseHinglishAmountToPaise(it) }
        val amountStr = parsedPaise?.let { MoneyUtils.formatRupeesPlain(it) }.orEmpty()

        val lendSubKind = when {
            "wapas kiye" in lower || ("ne " in lower && "wapas" in lower) || personReturnedRegex.containsMatchIn(text) -> 2 // They repaid
            ("ko " in lower && "wapas" in lower) || ("repaid" in lower && " to " in lower) || ("paid back" in lower && " to " in lower) -> 3 // I repaid
            ("se " in lower && ("liye" in lower || "borrow" in lower)) || "borrowed " in lower || ("took " in lower && " from " in lower) -> 1 // I took
            else -> 0 // I gave
        }

        val ignoredPersonWords = setOf("credit", "card", "bank", "cash", "upi", "bill", "me", "my", "the", "a")
        val personHint = (
            hinglishPersonRegex.find(text)?.groupValues?.getOrNull(1)
                ?: personReturnedRegex.find(text)?.groupValues?.getOrNull(1)
                ?: englishToPersonRegex.find(text)?.groupValues?.getOrNull(1)
            )?.takeIf { it.lowercase() !in ignoredPersonWords }.orEmpty()

        val dueType = when {
            dateMatch != null -> BuyDueType.DATE
            "aaj" in lower || "today" in lower -> BuyDueType.TODAY
            "hafta" in lower || "week" in lower -> BuyDueType.WEEK
            "mahine" in lower || "month" in lower -> BuyDueType.MONTH
            else -> BuyDueType.NONE
        }

        val reminderRepeat = when {
            "birthday" in lower || "bday" in lower || "anniversary" in lower || "har saal" in lower || "yearly" in lower ->
                ReminderRepeat.YEARLY
            "har mahine" in lower || "monthly" in lower ->
                ReminderRepeat.MONTHLY
            else -> ReminderRepeat.NONE
        }

        val fromAccountHint = when {
            "gpay" in lower || "phonepe" in lower || "paytm" in lower || "upi" in lower -> AccountType.UPI
            "cash" in lower -> AccountType.CASH
            isCreditCardBill -> AccountType.BANK
            "bank" in lower || "debit" in lower -> AccountType.BANK
            "credit card" in lower || "card" in lower -> AccountType.CREDIT_CARD
            else -> null
        }

        val toAccountHint = if (isCreditCardBill) AccountType.CREDIT_CARD else null
        val cleanNote = if (isCreditCardBill) "Credit card bill" else text

        return ManualPrefill(
            tab = tab,
            amountText = amountStr,
            titleOrNote = cleanNote,
            personHint = personHint,
            lendSubKind = lendSubKind,
            dueType = dueType,
            dateEpochDay = dateEpoch,
            reminderTime = reminderTime,
            reminderRepeat = reminderRepeat,
            fromAccountTypeHint = fromAccountHint,
            toAccountTypeHint = toAccountHint
        )
    }
}
