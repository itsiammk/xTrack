package com.example.ai

import com.example.data.local.AccountEntity
import com.example.data.local.AccountType
import com.example.data.local.BuyDueType
import com.example.data.local.CategoryEntity
import com.example.data.local.CategoryKind
import com.example.data.local.PersonEntity
import com.example.data.local.ReminderRepeat
import com.example.domain.util.DateUtils
import com.example.domain.util.MoneyUtils

/**
 * Local-first intelligence helpers:
 * 1. [looksLikeDataQuestion] identifies natural-language analytical questions ("how much did I spend...",
 *    "who owes me...", "which rewards expire...") so Home can route them straight to Ask Your Data.
 * 2. [tryFastLocalParse] handles simple, unambiguous single-intent inputs locally using [RuleParser] +
 *    [UserHabits] for instant zero-latency / offline drafts while deferring complex, multi-intent,
 *    split, bank SMS, or ambiguous sentences to Gemini.
 */
object HybridLocalParser {

    private val questionStartRegex = Regex(
        """^(?:how\s+much|how\s+many|what(?:'s|\s+is|\s+are|\s+was|\s+were)?|which|who\s+(?:owes|do\s+i\s+owe)|where\s+did|compare|summarize|summarise|show\s+me|tell\s+me|total\s+|kitna|kitne|kaun|kisko|kisne|kya\s+status)\b""",
        RegexOption.IGNORE_CASE
    )

    private val multiIntentSignals = listOf(
        " and ", " aur ", " split ", " equally", " ways", " shared ",
        "redeemed", "voucher", "coupon", "code ", "a/c", "debited", "credited",
        "upi/", "txn", "ref no", "utr", "avl bal", "available balance",
        "last wala", "pichla", "galti"
    )
    private val correctionVerbRegex = Regex("""\b(?:edit|delete)\b""", RegexOption.IGNORE_CASE)

    private val transferPairRegex = Regex(
        """\bfrom\s+([a-z0-9 ]+?)\s+to\s+([a-z0-9 ]+?)(?:\s|$|[,.;])""",
        RegexOption.IGNORE_CASE
    )

    private val numberTokenRegex = Regex("""\b\d+(?:\.\d+)?\b""")

    fun looksLikeDataQuestion(rawText: String): Boolean {
        val clean = rawText.trim()
        if (clean.length < 6) return false
        val lower = clean.lowercase()
        val hasQuestionMark = clean.endsWith("?")
        if (hasQuestionMark && (questionStartRegex.containsMatchIn(lower) ||
                "spend" in lower || "spent" in lower || "owe" in lower || "balance" in lower ||
                "budget" in lower || "reward" in lower || "expir" in lower || "due" in lower || "kharch" in lower)
        ) {
            return true
        }
        if (questionStartRegex.containsMatchIn(lower)) {
            val isActionCommand = lower.startsWith("what to buy") ||
                lower.startsWith("remind") ||
                lower.startsWith("pay ") ||
                lower.startsWith("paid ")
            if (!isActionCommand) return true
        }
        return false
    }

    /**
     * Returns a local [ProposedCommand] ONLY when the input is short, single-intent, unambiguous,
     * and clearly resolved against the user's real accounts/categories/habits/people.
     * Returns null for anything complex so Gemini handles it with full reasoning.
     */
    fun tryFastLocalParse(
        rawText: String,
        accounts: List<AccountEntity>,
        categories: List<CategoryEntity>,
        habits: UserHabits,
        people: List<PersonEntity> = emptyList()
    ): ProposedCommand? {
        val clean = rawText.trim()
        if (clean.length !in 4..72) return null
        if (clean.contains('\n') || clean.count { it == ',' } >= 2) return null
        val lower = clean.lowercase()
        if (looksLikeDataQuestion(clean)) return null
        if (multiIntentSignals.any { it in lower } || correctionVerbRegex.containsMatchIn(lower)) return null

        val prefill = RuleParser.extractPrefill(clean)

        // 1. Simple Buy item: e.g. "buy milk today", "order coffee", "atta lena hai"
        if (prefill.tab == RuleParser.ManualTab.BUY && prefill.amountText.isBlank()) {
            val title = clean
                .replace(Regex("""^(?:buy|order|get)\s+""", RegexOption.IGNORE_CASE), "")
                .replace(Regex("""\b(?:lena\s+hai|kharidna\s+hai|order\s+karna\s+hai|today|aaj|this\s+week|this\s+month)\b""", RegexOption.IGNORE_CASE), "")
                .trim()
                .replaceFirstChar { it.uppercase() }
            if (title.length in 2..40 && title.split(" ").size <= 5) {
                return ProposedCommand(
                    type = CommandType.BUY_ITEM,
                    understood = "Add \"$title\" to Buy list (local instant draft)",
                    confidence = 0.88,
                    title = title,
                    dueType = prefill.dueType.takeIf { it != BuyDueType.NONE },
                    dateEpochDay = if (prefill.dueType == BuyDueType.DATE) prefill.dateEpochDay else null,
                    isLocalFastDraft = true
                )
            }
            return null
        }

        // 2. Simple dated or repeating Reminder (no monetary amount embedded): e.g.
        //    "remind me to pay credit card bill on 15th monthly", "Mom birthday 14 Nov"
        if (prefill.tab == RuleParser.ManualTab.REMINDER && prefill.amountText.isBlank()) {
            val hasExplicitSchedule = prefill.reminderRepeat != ReminderRepeat.NONE ||
                prefill.anchorDay != null ||
                prefill.reminderTime != null ||
                prefill.dateEpochDay != DateUtils.todayEpochDay()
            val cleanTitle = prefill.titleOrNote.trim()
            val wordCount = cleanTitle.split(Regex("""\s+""")).count { it.isNotBlank() }
            if (hasExplicitSchedule && cleanTitle.length in 3..55 && wordCount in 1..7) {
                return ProposedCommand(
                    type = CommandType.REMINDER,
                    understood = "Set reminder \"$cleanTitle\" for ${DateUtils.formatShortDate(prefill.dateEpochDay)} (instant local draft)",
                    confidence = 0.88,
                    title = cleanTitle,
                    dateEpochDay = prefill.dateEpochDay,
                    timeOfDay = prefill.reminderTime,
                    repeat = prefill.reminderRepeat,
                    dayOfPeriod = prefill.anchorDay,
                    isLocalFastDraft = true
                )
            }
            return null
        }

        // 3. Simple Transfer / Past Credit Card Bill Payment:
        //    e.g. "paid 15000 credit card bill", "transfer 5000 from bank to upi"
        if (prefill.tab == RuleParser.ManualTab.TRANSFER) {
            val paise = MoneyUtils.parseHinglishAmountToPaise(prefill.amountText) ?: return null
            if (numberTokenRegex.findAll(clean).count() != 1) return null
            val active = accounts.filter { !it.archived }

            var fromAccount: AccountEntity? = null
            var toAccount: AccountEntity? = null

            val pairMatch = transferPairRegex.find(lower)
            if (pairMatch != null) {
                fromAccount = matchAccountByLabel(pairMatch.groupValues[1], active)
                toAccount = matchAccountByLabel(pairMatch.groupValues[2], active)
            }
            if (fromAccount == null && prefill.fromAccountTypeHint != null) {
                fromAccount = active.firstOrNull { it.type == prefill.fromAccountTypeHint }
            }
            if (toAccount == null && prefill.toAccountTypeHint != null) {
                toAccount = active.firstOrNull { it.type == prefill.toAccountTypeHint && it.id != fromAccount?.id }
            }

            if (fromAccount == null || toAccount == null || fromAccount.id == toAccount.id) return null

            val amtDisplay = MoneyUtils.formatInr(paise)
            val note = if ("credit card" in lower || "cc bill" in lower || "card bill" in lower) {
                "Credit card bill"
            } else {
                "Transfer"
            }
            return ProposedCommand(
                type = CommandType.TRANSFER,
                understood = "Transfer $amtDisplay from ${fromAccount.name} to ${toAccount.name} (instant local draft)",
                confidence = 0.90,
                amountPaise = paise,
                accountId = fromAccount.id,
                accountName = fromAccount.name,
                toAccountId = toAccount.id,
                toAccountName = toAccount.name,
                note = note,
                dateEpochDay = prefill.dateEpochDay,
                isLocalFastDraft = true
            )
        }

        // 4. Simple Lend / Borrow / Repayment with an EXISTING person + explicit account:
        //    e.g. "lent 500 to Rahul via UPI", "Rahul returned 500 gpay"
        if (prefill.tab == RuleParser.ManualTab.LEND_BORROW) {
            val paise = MoneyUtils.parseHinglishAmountToPaise(prefill.amountText) ?: return null
            if (numberTokenRegex.findAll(clean).count() != 1) return null
            val personHint = prefill.personHint.trim()
            if (personHint.length < 2) return null

            val matchedPerson = matchExistingPerson(personHint, people) ?: return null
            val resolvedAccount = resolveExplicitAccount(lower, prefill.fromAccountTypeHint, accounts)
                ?: return null

            val cmdType = when (prefill.lendSubKind) {
                1 -> CommandType.BORROW
                2 -> CommandType.REPAYMENT_RECEIVED
                3 -> CommandType.REPAYMENT_PAID
                else -> CommandType.LEND
            }
            val amtDisplay = MoneyUtils.formatInr(paise)
            val verb = when (cmdType) {
                CommandType.BORROW -> "Borrowed $amtDisplay from"
                CommandType.REPAYMENT_RECEIVED -> "Received $amtDisplay repayment from"
                CommandType.REPAYMENT_PAID -> "Repaid $amtDisplay to"
                else -> "Lent $amtDisplay to"
            }
            return ProposedCommand(
                type = cmdType,
                understood = "$verb ${matchedPerson.name} via ${resolvedAccount.name} (instant local draft)",
                confidence = 0.87,
                amountPaise = paise,
                accountId = resolvedAccount.id,
                accountName = resolvedAccount.name,
                personId = matchedPerson.id,
                personName = matchedPerson.name,
                personIsNew = false,
                dateEpochDay = prefill.dateEpochDay,
                isLocalFastDraft = true
            )
        }

        // 5. Simple Expense: must have explicit positive amount AND explicit account hint (or learned merchant/word habit)
        if (prefill.tab == RuleParser.ManualTab.EXPENSE) {
            val paise = MoneyUtils.parseHinglishAmountToPaise(prefill.amountText) ?: return null
            if (numberTokenRegex.findAll(clean).count() != 1) return null

            val words = lower.split(Regex("[^a-z0-9]+")).filter { it.length >= 3 }
            val matchedMerchant = words.firstOrNull { habits.merchantToCategory.containsKey(it) }
            val matchedWord = words.firstOrNull { habits.wordToCategory.containsKey(it) }

            val habitCategoryName = matchedMerchant?.let { habits.merchantToCategory[it] }
                ?: matchedWord?.let { habits.wordToCategory[it] }
                ?: inferObviousExpenseCategory(lower)

            val category = habitCategoryName?.let { name ->
                categories.firstOrNull {
                    it.kind == CategoryKind.EXPENSE &&
                        (it.name.equals(name, ignoreCase = true) || it.name.contains(name, ignoreCase = true))
                }
            }

            val explicitAccount = resolveExplicitAccount(lower, prefill.fromAccountTypeHint, accounts)
            val habitAccountName = matchedMerchant?.let { habits.merchantToAccount[it] }
            val resolvedAccount = explicitAccount
                ?: habitAccountName?.let { hAcc ->
                    accounts.firstOrNull { !it.archived && it.name.equals(hAcc, ignoreCase = true) }
                }

            if (resolvedAccount == null || category == null) return null

            val noteClean = clean
                .replace(Regex("""(?:₹|rs\.?|inr)\s*\d[\d,]*(?:\.\d+)?\s*(?:k|lakh|hazaar)?""", RegexOption.IGNORE_CASE), "")
                .replace(Regex("""\b\d[\d,]*(?:\.\d+)?\s*(?:rs\.?|rupees?|rupaye|inr|₹|k|lakh|hazaar)?\b""", RegexOption.IGNORE_CASE), "")
                .replace(Regex("""\b(?:upi|gpay|phonepe|paytm|cash|card|bank|credit\s+card|debit|spent|paid|via|from|on|for|today|aaj|kal|yesterday)\b""", RegexOption.IGNORE_CASE), "")
                .replace(Regex("""\s+"""), " ")
                .trim()
                .replaceFirstChar { it.uppercase() }
                .ifBlank { category.name }

            val amtDisplay = MoneyUtils.formatInr(paise)
            return ProposedCommand(
                type = CommandType.EXPENSE,
                understood = "Expense of $amtDisplay for $noteClean via ${resolvedAccount.name} (instant local draft)",
                confidence = 0.89,
                amountPaise = paise,
                accountId = resolvedAccount.id,
                accountName = resolvedAccount.name,
                categoryId = category.id,
                categoryName = category.name,
                payee = matchedMerchant?.replaceFirstChar { it.uppercase() },
                note = noteClean,
                dateEpochDay = prefill.dateEpochDay,
                isLocalFastDraft = true
            )
        }

        // 6. Simple Income: e.g., "salary 50000 bank"
        if (prefill.tab == RuleParser.ManualTab.INCOME) {
            val paise = MoneyUtils.parseHinglishAmountToPaise(prefill.amountText) ?: return null
            if (numberTokenRegex.findAll(clean).count() != 1) return null
            val resolvedAccount = prefill.fromAccountTypeHint?.let { hint ->
                accounts.firstOrNull { !it.archived && it.type == hint }
            } ?: accounts.firstOrNull { !it.archived && it.type == AccountType.BANK && "salary" in lower }
                ?: return null
            val category = categories.firstOrNull {
                it.kind == CategoryKind.INCOME &&
                    (("salary" in lower && it.name.contains("Salary", true)) ||
                        ("freelance" in lower && it.name.contains("Freelance", true)) ||
                        (("refund" in lower || "cashback" in lower) && it.name.contains("Gift", true)))
            } ?: return null

            return ProposedCommand(
                type = CommandType.INCOME,
                understood = "Income of ${MoneyUtils.formatInr(paise)} into ${resolvedAccount.name} (instant local draft)",
                confidence = 0.89,
                amountPaise = paise,
                accountId = resolvedAccount.id,
                accountName = resolvedAccount.name,
                categoryId = category.id,
                categoryName = category.name,
                note = category.name,
                dateEpochDay = prefill.dateEpochDay,
                isLocalFastDraft = true
            )
        }

        return null
    }

    private fun resolveExplicitAccount(
        lower: String,
        hintType: String?,
        accounts: List<AccountEntity>
    ): AccountEntity? {
        return hintType?.let { type ->
            accounts.firstOrNull { !it.archived && it.type == type }
        } ?: accounts.firstOrNull { acc ->
            !acc.archived && acc.name.length >= 3 && acc.name.lowercase() in lower
        }
    }

    private fun matchAccountByLabel(rawLabel: String, accounts: List<AccountEntity>): AccountEntity? {
        val label = rawLabel.trim().lowercase()
        if (label.isBlank()) return null
        accounts.firstOrNull { it.name.equals(label, ignoreCase = true) || label in it.name.lowercase() }?.let { return it }
        return when {
            "upi" in label || "gpay" in label || "phonepe" in label || "paytm" in label ->
                accounts.firstOrNull { it.type == AccountType.UPI }
            "cash" in label -> accounts.firstOrNull { it.type == AccountType.CASH }
            "credit" in label || "card" in label -> accounts.firstOrNull { it.type == AccountType.CREDIT_CARD }
            "bank" in label || "hdfc" in label || "sbi" in label || "icici" in label || "axis" in label ->
                accounts.firstOrNull { it.type == AccountType.BANK }
            else -> null
        }
    }

    private fun matchExistingPerson(hint: String, people: List<PersonEntity>): PersonEntity? {
        val needle = hint.trim().lowercase()
        if (needle.isBlank()) return null
        val matches = people.filter { p ->
            p.name.equals(needle, ignoreCase = true) ||
                p.aliases.split(',', ';').any { alias -> alias.trim().equals(needle, ignoreCase = true) }
        }
        return if (matches.size == 1) matches.first() else null
    }

    private fun inferObviousExpenseCategory(lower: String): String? = when {
        "chai" in lower || "coffee" in lower || "lunch" in lower || "dinner" in lower ||
            "breakfast" in lower || "swiggy" in lower || "zomato" in lower || "biryani" in lower || "snack" in lower -> "Food"
        "milk" in lower || "doodh" in lower || "sabzi" in lower || "vegetable" in lower ||
            "blinkit" in lower || "zepto" in lower || "bigbasket" in lower || "grocery" in lower || "groceries" in lower -> "Groceries"
        "petrol" in lower || "diesel" in lower || "uber" in lower || "ola" in lower ||
            "rapido" in lower || "auto" in lower || "metro" in lower || "cab" in lower -> "Transport"
        "medicine" in lower || "pharmacy" in lower || "doctor" in lower || "clinic" in lower -> "Health"
        "electricity" in lower || "wifi" in lower || "recharge" in lower || "broadband" in lower || "gas bill" in lower -> "Bills"
        "rent" in lower -> "Home"
        "movie" in lower || "netflix" in lower || "spotify" in lower -> "Entertainment"
        else -> null
    }
}
