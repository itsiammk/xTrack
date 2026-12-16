package com.example.ai

import androidx.room.InvalidationTracker
import com.example.data.local.AccountType
import com.example.data.local.BuyDueType
import com.example.data.local.LedgerKind
import com.example.data.local.TransactionType
import com.example.data.local.XTrackDatabase
import com.example.domain.util.DateUtils
import com.example.rewards.RewardCycleCalculator
import com.example.rewards.RewardOfferStatus
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs

/**
 * Computes a compact, privacy-safe JSON snapshot of the user's local Room data
 * for "Ask Your Data" (AI-06) and "Monthly Brief" (AI-07).
 *
 * SECURITY INVARIANT:
 * - Never includes encrypted or plaintext reward coupon codes, PINs, or API keys.
 * - Aggregates transactions into clean summaries + recent highlights so payloads stay tiny and fast.
 */
object LocalDataSnapshotBuilder {

    private data class SnapshotCacheKey(
        val dbIdentity: Int,
        val dbVersion: Long,
        val todayEpochDay: Long,
        val rewardToday: Long
    )

    private val snapshotMutex = Mutex()
    private val dbVersionCounter = AtomicLong(1L)

    @Volatile
    private var observedDbIdentity: Int = 0

    @Volatile
    private var cachedKey: SnapshotCacheKey? = null

    @Volatile
    private var cachedSnapshotJson: String? = null

    private fun ensureObserverAttached(db: XTrackDatabase) {
        val identity = System.identityHashCode(db)
        if (observedDbIdentity == identity) return
        synchronized(this) {
            if (observedDbIdentity == identity) return
            observedDbIdentity = identity
            dbVersionCounter.incrementAndGet()
            db.invalidationTracker.addObserver(
                object : InvalidationTracker.Observer(
                    "accounts",
                    "categories",
                    "budgets",
                    "transactions",
                    "people",
                    "ledger_entries",
                    "reminders",
                    "todos",
                    "buy_items",
                    "recurring_rules",
                    "reward_accounts",
                    "reward_cards",
                    "reward_offers",
                    "reward_redemptions"
                ) {
                    override fun onInvalidated(tables: Set<String>) {
                        dbVersionCounter.incrementAndGet()
                    }
                }
            )
        }
    }

    suspend fun buildSnapshotJson(db: XTrackDatabase): String {
        ensureObserverAttached(db)
        val today = DateUtils.todayEpochDay()
        val rewardToday = RewardCycleCalculator.todayEpochDay()
        val dbIdentity = System.identityHashCode(db)
        val currentVersion = dbVersionCounter.get()
        val key = SnapshotCacheKey(dbIdentity, currentVersion, today, rewardToday)
        cachedKey?.let { ck ->
            if (ck == key) {
                cachedSnapshotJson?.let { return it }
            }
        }

        return snapshotMutex.withLock {
            val latestKey = SnapshotCacheKey(dbIdentity, dbVersionCounter.get(), today, rewardToday)
            if (cachedKey == latestKey) {
                cachedSnapshotJson?.let { return@withLock it }
            }
            val built = computeSnapshotJson(db, today, rewardToday)
            cachedKey = latestKey
            cachedSnapshotJson = built
            built
        }
    }

    private suspend fun computeSnapshotJson(
        db: XTrackDatabase,
        today: Long,
        rewardToday: Long
    ): String {
        val monthStart = DateUtils.startOfMonth(today)
        val monthEnd = DateUtils.endOfMonth(today)
        val prevMonthAnchor = DateUtils.addMonths(today, -1)
        val prevMonthStart = DateUtils.startOfMonth(prevMonthAnchor)
        val prevMonthEnd = DateUtils.endOfMonth(prevMonthAnchor)
        val yearStart = DateUtils.startOfYear(today)
        val yearEnd = DateUtils.endOfYear(today)

        val accounts = db.accountDao().getAll()
        val accountsById = accounts.associateBy { it.id }
        val categories = db.categoryDao().getAll()
        val categoriesById = categories.associateBy { it.id }
        val budgetsByCat = db.budgetDao().getAll().associateBy { it.categoryId }
        val allTx = db.transactionDao().getAll()
        val allPeople = db.personDao().getAll()
        val allLedger = db.ledgerEntryDao().getAll()
        val reminders = db.reminderDao().getActive()
        val todos = db.todoDao().getAll().filter { !it.done }
        val buyItems = db.buyItemDao().getAll().filter { !it.done }
        val recurringRules = db.recurringRuleDao().getAll().filter { it.active }

        // Account balances
        val accBal = accounts.associate { it.id to it.openingBalancePaise }.toMutableMap()
        for (tx in allTx) {
            when (tx.type) {
                TransactionType.INCOME -> accBal[tx.accountId] = (accBal[tx.accountId] ?: 0L) + tx.amountPaise
                TransactionType.EXPENSE -> accBal[tx.accountId] = (accBal[tx.accountId] ?: 0L) - tx.amountPaise
                TransactionType.TRANSFER -> {
                    accBal[tx.accountId] = (accBal[tx.accountId] ?: 0L) - tx.amountPaise
                    tx.toAccountId?.let { toId -> accBal[toId] = (accBal[toId] ?: 0L) + tx.amountPaise }
                }
            }
        }
        for (le in allLedger) {
            when (le.kind) {
                LedgerKind.REPAY_RECEIVED, LedgerKind.BORROW -> accBal[le.accountId] = (accBal[le.accountId] ?: 0L) + le.amountPaise
                LedgerKind.LEND, LedgerKind.REPAY_PAID -> accBal[le.accountId] = (accBal[le.accountId] ?: 0L) - le.amountPaise
            }
        }

        // This month vs Last month vs Year
        val thisMonthTx = allTx.filter { it.dateEpochDay in monthStart..monthEnd }
        val prevMonthTx = allTx.filter { it.dateEpochDay in prevMonthStart..prevMonthEnd }
        val yearTx = allTx.filter { it.dateEpochDay in yearStart..yearEnd }

        fun summarizePeriod(txs: List<com.example.data.local.TransactionEntity>): JSONObject {
            val spent = txs.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amountPaise }
            val received = txs.filter { it.type == TransactionType.INCOME }.sumOf { it.amountPaise }
            val byCategory = txs.filter { it.type == TransactionType.EXPENSE }
                .groupBy { it.categoryId }
                .entries
                .sortedByDescending { e -> e.value.sumOf { it.amountPaise } }
            val catArr = JSONArray()
            byCategory.forEach { (catId, list) ->
                val catName = categoriesById[catId]?.name ?: "Other"
                val sum = list.sumOf { it.amountPaise }
                val limit = catId?.let { budgetsByCat[it]?.monthlyLimitPaise }
                catArr.put(JSONObject().apply {
                    put("category", catName)
                    put("spent_inr", paiseToRupees(sum))
                    put("tx_count", list.size)
                    if (limit != null && limit > 0L) {
                        put("monthly_budget_inr", paiseToRupees(limit))
                        put("budget_used_pct", ((sum * 100L) / limit).toInt())
                    }
                })
            }
            val topPayees = txs.filter { it.type == TransactionType.EXPENSE }
                .groupBy { (it.payee ?: it.note ?: "Other").trim().lowercase() }
                .entries
                .sortedByDescending { e -> e.value.sumOf { it.amountPaise } }
                .take(10)
            val payeeArr = JSONArray()
            topPayees.forEach { (_, list) ->
                val label = PromptSanitizer.sanitizeField(
                    list.firstOrNull()?.let { it.payee ?: it.note } ?: "Other"
                ) ?: "Other"
                payeeArr.put(JSONObject().apply {
                    put("name", label)
                    put("spent_inr", paiseToRupees(list.sumOf { it.amountPaise }))
                    put("count", list.size)
                })
            }
            return JSONObject().apply {
                put("spent_inr", paiseToRupees(spent))
                put("received_inr", paiseToRupees(received))
                put("net_inr", paiseToRupees(received - spent))
                put("expense_count", txs.count { it.type == TransactionType.EXPENSE })
                put("by_category", catArr)
                put("top_payees", payeeArr)
            }
        }

        // Monthly trend across current year
        val monthlyTrend = JSONArray()
        yearTx.filter { it.type == TransactionType.EXPENSE }
            .groupBy { DateUtils.formatMonthKey(it.dateEpochDay) }
            .entries
            .sortedBy { it.key }
            .forEach { (monthKey, list) ->
                monthlyTrend.put(JSONObject().apply {
                    put("month", monthKey)
                    put("spent_inr", paiseToRupees(list.sumOf { it.amountPaise }))
                    put("count", list.size)
                })
            }

        // People balances (positive = they owe me, negative = I owe them)
        val personBal = allPeople.associate { it.id to 0L }.toMutableMap()
        for (le in allLedger) {
            val delta = when (le.kind) {
                LedgerKind.LEND, LedgerKind.REPAY_PAID -> le.amountPaise
                LedgerKind.BORROW, LedgerKind.REPAY_RECEIVED -> -le.amountPaise
                else -> 0L
            }
            personBal[le.personId] = (personBal[le.personId] ?: 0L) + delta
        }
        val peopleArr = JSONArray()
        allPeople
            .sortedByDescending { abs(personBal[it.id] ?: 0L) }
            .take(30)
            .forEach { p ->
                val bal = personBal[p.id] ?: 0L
                if (bal != 0L) {
                    peopleArr.put(JSONObject().apply {
                        put("name", p.name)
                        put("balance_inr", paiseToRupees(bal))
                        put("direction", if (bal > 0L) "owes_me" else "i_owe")
                    })
                }
            }

        // Accounts array
        val accArr = JSONArray()
        accounts.filter { !it.archived }.forEach { acc ->
            val bal = accBal[acc.id] ?: acc.openingBalancePaise
            accArr.put(JSONObject().apply {
                put("name", acc.name)
                put("type", acc.type)
                if (acc.type == AccountType.CREDIT_CARD) {
                    put("outstanding_inr", paiseToRupees((-bal).coerceAtLeast(0L)))
                } else {
                    put("balance_inr", paiseToRupees(bal))
                }
            })
        }

        // Recent 25 transactions (for specific merchant/date Q&A)
        val recentTxArr = JSONArray()
        allTx.take(25).forEach { tx ->
            recentTxArr.put(JSONObject().apply {
                put("date", DateUtils.formatIsoDate(tx.dateEpochDay))
                put("type", tx.type.lowercase())
                put("amount_inr", paiseToRupees(tx.amountPaise))
                categoriesById[tx.categoryId]?.name?.let { put("category", PromptSanitizer.sanitizeField(it) ?: it) }
                accountsById[tx.accountId]?.name?.let { put("account", PromptSanitizer.sanitizeField(it) ?: it) }
                PromptSanitizer.sanitizeField(tx.payee)?.let { put("payee", it) }
                PromptSanitizer.sanitizeField(tx.note)?.let { put("note", it) }
            })
        }

        // Plan: due soon reminders, todos, buy items, recurring bills
        val planObj = JSONObject().apply {
            put("overdue_or_today_reminders", JSONArray().apply {
                reminders.filter { it.epochDay <= today + 7L }.take(15).forEach { r ->
                    put(JSONObject().apply {
                        put("title", PromptSanitizer.sanitizeField(r.title) ?: r.title)
                        put("date", DateUtils.formatIsoDate(r.epochDay))
                        put("repeat", r.repeat)
                    })
                }
            })
            put("open_todos_count", todos.size)
            put("open_todos_sample", JSONArray(todos.take(10).mapNotNull { PromptSanitizer.sanitizeField(it.title) }))
            put("buy_list_count", buyItems.size)
            put("buy_today", JSONArray(buyItems.filter { it.dueType == BuyDueType.TODAY || (it.dueEpochDay != null && it.dueEpochDay <= today) }.mapNotNull { PromptSanitizer.sanitizeField(it.name) }))
            put("upcoming_recurring_bills", JSONArray().apply {
                recurringRules.take(15).forEach { r ->
                    put(JSONObject().apply {
                        put("title", PromptSanitizer.sanitizeField(r.title) ?: r.title)
                        put("amount_inr", paiseToRupees(r.amountPaise))
                        put("frequency", r.frequency)
                        put("next_due", DateUtils.formatIsoDate(r.nextDueEpochDay))
                    })
                }
            })
        }

        // Rewards summary (STRICTLY ZERO CODES — metadata only!)
        val (rYear, _, _) = RewardCycleCalculator.epochDayToYmd(rewardToday)
        val rYearStart = RewardCycleCalculator.ymdToEpochDay(rYear, 1, 1)
        val rYearEnd = RewardCycleCalculator.ymdToEpochDay(rYear, 12, 31)
        val rAccounts = db.rewardDao().getAccounts().associateBy { it.id }
        val rCards = db.rewardDao().getCards().associateBy { it.id }
        val rOffers = db.rewardDao().getActiveOffers()
        val rRedemptions = db.rewardDao().getAllRedemptions()
        val redByOffer = rRedemptions.groupBy { it.offerId }

        val expiringRewardsArr = JSONArray()
        var availableRewardsCount = 0
        var redeemedRewardsCount = 0
        var expiringValueInr = 0L
        var redeemedYearInr = 0L
        var unusedCodesCount = 0

        rOffers.forEach { offer ->
            val card = rCards[offer.cardId] ?: return@forEach
            val acc = rAccounts[card.accountId]
            val reds = redByOffer[offer.id].orEmpty()
            val keys = reds.map { it.cycleKey }.toSet()
            val cycle = RewardCycleCalculator.currentCycle(offer, rewardToday)
            val status = RewardCycleCalculator.deriveCurrentStatus(offer, rewardToday, keys)
            val daysLeft = RewardCycleCalculator.daysLeft(cycle, rewardToday).coerceAtLeast(0)
            when (status) {
                RewardOfferStatus.REDEEMED -> redeemedRewardsCount++
                RewardOfferStatus.EXPIRING_SOON -> {
                    availableRewardsCount++
                    expiringValueInr += (offer.valueInr ?: 0L)
                    expiringRewardsArr.put(JSONObject().apply {
                        put("title", PromptSanitizer.sanitizeField(offer.title) ?: offer.title)
                        put("card", PromptSanitizer.sanitizeField(card.name) ?: card.name)
                        acc?.name?.let { put("account", PromptSanitizer.sanitizeField(it) ?: it) }
                        put("days_left", daysLeft)
                        offer.valueInr?.let { put("value_inr", it) }
                    })
                }
                RewardOfferStatus.AVAILABLE -> availableRewardsCount++
                RewardOfferStatus.MISSED -> Unit
            }
        }
        rRedemptions.forEach { r ->
            if (!r.codeEncrypted.isNullOrBlank() && !r.isCodeUsed) unusedCodesCount++
            val v = r.valueInr ?: rOffers.firstOrNull { it.id == r.offerId }?.valueInr ?: 0L
            if (v > 0L && r.redeemedOn in rYearStart..rYearEnd) redeemedYearInr += v
        }

        val rewardsObj = JSONObject().apply {
            put("total_active_offers", rOffers.size)
            put("available_count", availableRewardsCount)
            put("redeemed_this_cycle_count", redeemedRewardsCount)
            put("expiring_soon_count", expiringRewardsArr.length())
            put("expiring_soon_value_inr", expiringValueInr)
            put("redeemed_this_year_inr", redeemedYearInr)
            put("unused_voucher_codes_count", unusedCodesCount)
            put("expiring_soon_offers", expiringRewardsArr)
        }

        return JSONObject().apply {
            put("today", DateUtils.formatIsoDate(today))
            put("current_month_label", DateUtils.formatMonthYear(today))
            put("previous_month_label", DateUtils.formatMonthYear(prevMonthAnchor))
            put("accounts", accArr)
            put("this_month", summarizePeriod(thisMonthTx))
            put("last_month", summarizePeriod(prevMonthTx))
            put("this_year_monthly_spend", monthlyTrend)
            put("people_unsettled", peopleArr)
            put("total_owed_to_me_inr", paiseToRupees(personBal.values.filter { it > 0L }.sum()))
            put("total_i_owe_inr", paiseToRupees(personBal.values.filter { it < 0L }.sumOf { -it }))
            put("plan", planObj)
            put("rewards", rewardsObj)
            put("recent_25_transactions", recentTxArr)
        }.toString()
    }

    private fun paiseToRupees(paise: Long): Double = Math.round(paise.toDouble()) / 100.0
}
