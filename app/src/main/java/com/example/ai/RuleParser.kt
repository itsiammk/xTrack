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
        val anchorDay: Int? = null,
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
    private val ordinalDayOfMonthInlineRegex = Regex(
        """\b(?:on\s+(?:the\s+)?)?(\d{1,2})(?:st|nd|rd|th)(?:\s+(?:of\s+)?(?:every|each)\s+month)?\b""",
        RegexOption.IGNORE_CASE
    )
    private val tarikhInlineRegex = Regex(
        """\b(\d{1,2})\s*(?:tarikh|tareekh)(?:\s*ko)?\b""",
        RegexOption.IGNORE_CASE
    )
    private val everyMonthDayInlineRegex = Regex(
        """\b(?:every\s+month|each\s+month|har\s+mahine)\s+(?:on\s+(?:the\s+)?)?(\d{1,2})(?:st|nd|rd|th)?(?:\s*ko)?\b""",
        RegexOption.IGNORE_CASE
    )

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
        """\b(\d[\d,]*(?:\.\d+)?\s*(?:k|lakh|lakhs|lac|lacs|l|cr|crore|crores|hazaar|hazar|thousand|sau))\b""",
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

    private val reminderPrefixCleanupRegex = Regex(
        """^(?:please\s+)?(?:remind\s+me\s+(?:to\s+)?|i\s+have\s+to\s+|have\s+to\s+|i\s+need\s+to\s+|need\s+to\s+|i\s+must\s+|must\s+|mujhe\s+)""",
        RegexOption.IGNORE_CASE
    )
    private val reminderRecurrenceCleanupRegex = Regex(
        """\b(?:every\s+month|each\s+month|monthly|har\s+mahine|every\s+week|each\s+week|weekly|har\s+hafte|every\s+day|daily|har\s+roz|rozana|every\s+year|yearly|har\s+saal|on\s+the\s+\d{1,2}(?:st|nd|rd|th)|on\s+\d{1,2}(?:st|nd|rd|th)|\d{1,2}(?:st|nd|rd|th)\s+of\s+(?:every|each)\s+month|\d{1,2}\s*(?:tarikh|tareekh)(?:\s*ko)?|bharna\s+hai|karna\s+hai|dena\s+hai)\b""",
        RegexOption.IGNORE_CASE
    )

    fun extractPrefill(rawText: String): ManualPrefill {
        val text = rawText.trim()
        val lower = text.lowercase()

        val reminderRepeat = when {
            "birthday" in lower || "bday" in lower || "anniversary" in lower || "har saal" in lower || "every year" in lower || "yearly" in lower ->
                ReminderRepeat.YEARLY
            "har mahine" in lower || "every month" in lower || "each month" in lower || "monthly" in lower ->
                ReminderRepeat.MONTHLY
            "har hafte" in lower || "every week" in lower || "each week" in lower || "weekly" in lower ->
                ReminderRepeat.WEEKLY
            "har roz" in lower || "rozana" in lower || "every day" in lower || "daily" in lower ->
                ReminderRepeat.DAILY
            else -> ReminderRepeat.NONE
        }

        val isExplicitPastPayment =
            "paid " in lower || lower.endsWith("paid") || "bhara" in lower ||
                "de diya" in lower || "bheja" in lower || "transferred" in lower ||
                "settled" in lower || "spent" in lower || "debited" in lower

        val isFutureOrObligation =
            "have to " in lower || "need to " in lower || "got to " in lower || "must " in lower ||
                "remind" in lower || "yaad" in lower || "bharna hai" in lower ||
                "karna hai" in lower || "dena hai" in lower || "due " in lower ||
                reminderRepeat != ReminderRepeat.NONE

        val isCreditCardBill =
            ("credit card" in lower || "cc bill" in lower || "card bill" in lower) &&
                ("bill" in lower || "bhara" in lower || "bhar" in lower || "paid" in lower ||
                    "pay" in lower || "payment" in lower || "to credit card" in lower || "settled" in lower)

        val isEnglishLendBorrow =
            ("lent " in lower || "borrowed " in lower || "gave " in lower || "repaid " in lower || "returned " in lower || "paid back" in lower) &&
                (" to " in lower || " from " in lower || personReturnedRegex.containsMatchIn(text))

        // 1. Detect likely tab first so date resolution knows past vs future tense
        val tab = when {
            (reminderRepeat != ReminderRepeat.NONE || "anniversary" in lower || "birthday" in lower || "bday" in lower || "wish" in lower || "remind" in lower || "yaad" in lower) && !isExplicitPastPayment ->
                ManualTab.REMINDER
            isCreditCardBill && isFutureOrObligation && !isExplicitPastPayment ->
                ManualTab.REMINDER
            isCreditCardBill -> ManualTab.TRANSFER
            "transfer" in lower -> ManualTab.TRANSFER
            "lena hai" in lower || "buy" in lower || "kharidna" in lower || "order karna" in lower -> ManualTab.BUY
            "todo" in lower || "to-do" in lower || "karna hai" in lower || "bharna hai" in lower || "have to " in lower || "need to " in lower -> {
                if (ordinalDayOfMonthInlineRegex.containsMatchIn(text) || tarikhInlineRegex.containsMatchIn(text) || "bill" in lower) {
                    ManualTab.REMINDER
                } else {
                    ManualTab.TODO
                }
            }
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
        var anchorDay: Int? = null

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
                anchorDay = DateUtils.epochDayToYmd(parsed).third
                textWithoutDateAndTime = textWithoutDateAndTime.replaceRange(dateMatch.range, " ")
            }
        }

        if (dateEpoch == null) {
            val ordinalMatch = everyMonthDayInlineRegex.find(textWithoutDateAndTime)
                ?: ordinalDayOfMonthInlineRegex.find(textWithoutDateAndTime)
                ?: tarikhInlineRegex.find(textWithoutDateAndTime)
            if (ordinalMatch != null) {
                val dayNum = ordinalMatch.groupValues[1].toIntOrNull()
                if (dayNum != null && dayNum in 1..31) {
                    dateEpoch = DateUtils.nextOccurrenceOfDayOfMonth(dayNum, today)
                    anchorDay = dayNum
                    textWithoutDateAndTime = textWithoutDateAndTime.replaceRange(ordinalMatch.range, " ")
                }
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

        // 4. Extract amount cleanly from remaining text (never confused by "5th nov", "on 15th", or "7:30 pm")
        val rawAmountCandidate = currencyPrefixedAmountRegex.find(textWithoutDateAndTime)?.groupValues?.getOrNull(1)
            ?: currencySuffixedAmountRegex.find(textWithoutDateAndTime)?.groupValues?.getOrNull(1)
            ?: unitAmountRegex.find(textWithoutDateAndTime)?.groupValues?.getOrNull(1)
            ?: if (tab != ManualTab.REMINDER) plainNumberRegex.find(textWithoutDateAndTime)?.groupValues?.getOrNull(1) else null

        val parsedPaise = rawAmountCandidate?.let { MoneyUtils.parseHinglishAmountToPaise(it) }
        val amountStr = parsedPaise?.let { MoneyUtils.formatRupeesPlain(it) }.orEmpty()

        val lendSubKind = when {
            "wapas kiye" in lower || ("ne " in lower && "wapas" in lower) || personReturnedRegex.containsMatchIn(text) -> 2 // They repaid
            ("ko " in lower && "wapas" in lower) || ("repaid" in lower && " to " in lower) || ("paid back" in lower && " to " in lower) -> 3 // I repaid
            ("se " in lower && ("liye" in lower || "borrow" in lower)) || "borrowed " in lower || ("took " in lower && " from " in lower) -> 1 // I took
            else -> 0 // I gave
        }

        val ignoredPersonWords = setOf("credit", "card", "bank", "cash", "upi", "bill", "me", "my", "the", "a", "pay", "month")
        val personHint = (
            hinglishPersonRegex.find(text)?.groupValues?.getOrNull(1)
                ?: personReturnedRegex.find(text)?.groupValues?.getOrNull(1)
                ?: englishToPersonRegex.find(text)?.groupValues?.getOrNull(1)
            )?.takeIf { it.lowercase() !in ignoredPersonWords }.orEmpty()

        val dueType = when {
            dateMatch != null || anchorDay != null -> BuyDueType.DATE
            "aaj" in lower || "today" in lower -> BuyDueType.TODAY
            "hafta" in lower || "week" in lower -> BuyDueType.WEEK
            "mahine" in lower || "month" in lower -> BuyDueType.MONTH
            else -> BuyDueType.NONE
        }

        val fromAccountHint = when {
            "gpay" in lower || "phonepe" in lower || "paytm" in lower || "upi" in lower -> AccountType.UPI
            "cash" in lower -> AccountType.CASH
            isCreditCardBill && tab == ManualTab.TRANSFER -> AccountType.BANK
            "bank" in lower || "debit" in lower -> AccountType.BANK
            "credit card" in lower || "card" in lower -> AccountType.CREDIT_CARD
            else -> null
        }

        val toAccountHint = if (isCreditCardBill && tab == ManualTab.TRANSFER) AccountType.CREDIT_CARD else null
        val cleanNote = when {
            tab == ManualTab.TRANSFER && isCreditCardBill -> "Credit card bill"
            tab == ManualTab.REMINDER -> cleanReminderTitle(text)
            else -> text
        }

        return ManualPrefill(
            tab = tab,
            amountText = amountStr,
            titleOrNote = cleanNote,
            personHint = personHint,
            lendSubKind = lendSubKind,
            dueType = dueType,
            dateEpochDay = dateEpoch,
            anchorDay = anchorDay,
            reminderTime = reminderTime,
            reminderRepeat = reminderRepeat,
            fromAccountTypeHint = fromAccountHint,
            toAccountTypeHint = toAccountHint
        )
    }

    private fun cleanReminderTitle(raw: String): String {
        val stripped = raw
            .replace(reminderPrefixCleanupRegex, "")
            .replace(reminderRecurrenceCleanupRegex, " ")
            .replace(Regex("""\b(?:on|at|ko|of)\s*$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .trim(',', '.', '-', ':')
        val candidate = stripped.ifBlank { raw.trim() }
        return candidate.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
    }
}
