package com.example.ai

import com.example.data.local.BuyDueType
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
        val dateEpochDay: Long = DateUtils.todayEpochDay()
    )

    private val amountRegex = Regex(
        """(\d[\d,]*(?:\.\d+)?\s*(?:k|lakh|lakhs|lac|lacs|cr|crore|hazaar|hazar|sau)?)\b""",
        RegexOption.IGNORE_CASE
    )

    fun extractPrefill(rawText: String): ManualPrefill {
        val text = rawText.trim()
        val lower = text.lowercase()
        val match = amountRegex.find(text)
        val parsedPaise = match?.value?.let { MoneyUtils.parseHinglishAmountToPaise(it) }
        val amountStr = parsedPaise?.let { MoneyUtils.formatRupeesPlain(it) } ?: ""

        val today = DateUtils.todayEpochDay()
        val dateEpoch = when {
            "kal" in lower && ("lena" in lower || "remind" in lower || "wish" in lower) -> today + 1
            "tomorrow" in lower -> today + 1
            "yesterday" in lower -> today - 1
            else -> today
        }

        // Detect likely tab
        val tab = when {
            "credit card" in lower && ("bill" in lower || "bhara" in lower || "paid" in lower) -> ManualTab.TRANSFER
            "transfer" in lower -> ManualTab.TRANSFER
            "anniversary" in lower || "birthday" in lower || "wish" in lower || "remind" in lower -> ManualTab.REMINDER
            "lena hai" in lower || "buy" in lower || "kharidna" in lower -> ManualTab.BUY
            "todo" in lower || "to-do" in lower || "karna hai" in lower -> ManualTab.TODO
            ("wapas" in lower || "returned" in lower || "diye" in lower || "udhar" in lower || "lent" in lower || "borrowed" in lower) &&
                ("ko " in lower || "ne " in lower || "se " in lower) -> ManualTab.LEND_BORROW
            "salary" in lower || "received" in lower || "mila" in lower || "income" in lower -> ManualTab.INCOME
            else -> ManualTab.EXPENSE
        }

        val lendSubKind = when {
            "wapas kiye" in lower || "ne " in lower && "wapas" in lower -> 2 // They repaid
            "ko " in lower && "wapas" in lower -> 3 // I repaid
            "se " in lower && ("liye" in lower || "borrow" in lower) -> 1 // I took
            else -> 0 // I gave
        }

        val personHint = Regex("""^([A-Za-z]+)\s+(?:ko|ne|se)\b""", RegexOption.IGNORE_CASE)
            .find(text)?.groupValues?.getOrNull(1).orEmpty()

        val dueType = when {
            "aaj" in lower || "today" in lower -> BuyDueType.TODAY
            "hafta" in lower || "week" in lower -> BuyDueType.WEEK
            "mahine" in lower || "month" in lower -> BuyDueType.MONTH
            else -> BuyDueType.NONE
        }

        return ManualPrefill(
            tab = tab,
            amountText = amountStr,
            titleOrNote = text,
            personHint = personHint,
            lendSubKind = lendSubKind,
            dueType = dueType,
            dateEpochDay = dateEpoch
        )
    }
}
