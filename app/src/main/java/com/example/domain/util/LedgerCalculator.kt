package com.example.domain.util

import com.example.data.local.AccountEntity
import com.example.data.local.AccountType
import com.example.data.local.LedgerEntryEntity
import com.example.data.local.LedgerKind
import com.example.data.local.PersonEntity
import com.example.data.local.TransactionEntity
import com.example.data.local.TransactionType

data class PeriodSpendSummary(
    val spentPaise: Long,
    val receivedPaise: Long
)

data class DailySpendPace(
    val spentTodayPaise: Long,
    val receivedTodayPaise: Long,
    val last7DaysSpend: List<Long>,
    val avgPrevious6DaysPaise: Long,
    val percentDeltaVsAvg: Long,
    val isUnderOrEqualAvg: Boolean
)

data class AccountBreakdownRow(
    val account: AccountEntity,
    val balancePaise: Long,
    val isCreditCard: Boolean,
    val cardDuePaise: Long
)

data class AccountTotalsSummary(
    val bankAndCashPaise: Long,
    val cardDuePaise: Long,
    val netPaise: Long,
    val items: List<AccountBreakdownRow>
)

/**
 * Pure Kotlin financial math helpers for account balances, spend totals, and person udhaar balances.
 */
object LedgerCalculator {

    private fun normalizedTxType(rawType: String): String = rawType.trim().uppercase()

    /**
     * Single shared source of truth for Spent & Received totals across a date range [startEpochDay, endEpochDay].
     * Includes EVERY expense / income transaction across every category and account.
     */
    fun summarizeTransactionsForRange(
        transactions: List<TransactionEntity>,
        startEpochDay: Long,
        endEpochDay: Long
    ): PeriodSpendSummary {
        var spent = 0L
        var received = 0L
        for (tx in transactions) {
            if (tx.dateEpochDay in startEpochDay..endEpochDay) {
                when (normalizedTxType(tx.type)) {
                    TransactionType.EXPENSE -> spent += tx.amountPaise
                    TransactionType.INCOME -> received += tx.amountPaise
                }
            }
        }
        return PeriodSpendSummary(spentPaise = spent, receivedPaise = received)
    }

    /** Single shared source of truth for a single day's Spent & Received totals. */
    fun summarizeTransactionsForDay(
        transactions: List<TransactionEntity>,
        epochDay: Long
    ): PeriodSpendSummary = summarizeTransactionsForRange(transactions, epochDay, epochDay)

    /**
     * Computes today's spend/received alongside the 7-day daily expense series and "% under/over avg" badge math.
     * Reuses [summarizeTransactionsForDay] so Home, Money, and pace badges always match.
     */
    fun computeDailySpendPace(
        transactions: List<TransactionEntity>,
        todayEpochDay: Long
    ): DailySpendPace {
        val todaySummary = summarizeTransactionsForDay(transactions, todayEpochDay)
        val windowStart = todayEpochDay - 6L
        val dailySums = LongArray(7)
        for (tx in transactions) {
            if (normalizedTxType(tx.type) == TransactionType.EXPENSE &&
                tx.dateEpochDay in windowStart..todayEpochDay
            ) {
                val idx = (tx.dateEpochDay - windowStart).toInt().coerceIn(0, 6)
                dailySums[idx] += tx.amountPaise
            }
        }
        val previous6 = dailySums.dropLast(1)
        val activePrevDays = previous6.count { it > 0L }
        val avgPrev = if (activePrevDays > 0) previous6.sum() / activePrevDays else 0L
        val isUnderOrEq = todaySummary.spentPaise <= avgPrev
        val pctDelta = if (avgPrev > 0L && todaySummary.spentPaise > 0L) {
            val diff = if (isUnderOrEq) avgPrev - todaySummary.spentPaise else todaySummary.spentPaise - avgPrev
            ((diff * 100L) / avgPrev).coerceAtLeast(1L)
        } else {
            0L
        }
        return DailySpendPace(
            spentTodayPaise = todaySummary.spentPaise,
            receivedTodayPaise = todaySummary.receivedPaise,
            last7DaysSpend = dailySums.toList(),
            avgPrevious6DaysPaise = avgPrev,
            percentDeltaVsAvg = pctDelta,
            isUnderOrEqualAvg = isUnderOrEq
        )
    }

    /**
     * Breaks down active accounts into Bank & cash (bank, cash, UPI), Card due (credit card outstandings),
     * and Net (Bank & cash minus Card due).
     */
    fun computeAccountTotalsBreakdown(
        accounts: List<AccountEntity>,
        accountBalances: Map<Long, Long>
    ): AccountTotalsSummary {
        var bankAndCash = 0L
        var cardDue = 0L
        val rows = mutableListOf<AccountBreakdownRow>()
        for (acc in accounts) {
            if (acc.archived) continue
            val bal = accountBalances[acc.id] ?: acc.openingBalancePaise
            val isCard = acc.type == AccountType.CREDIT_CARD
            val due = if (isCard) (-bal).coerceAtLeast(0L) else 0L
            if (isCard) {
                cardDue += due
            } else {
                bankAndCash += bal
            }
            rows.add(
                AccountBreakdownRow(
                    account = acc,
                    balancePaise = bal,
                    isCreditCard = isCard,
                    cardDuePaise = due
                )
            )
        }
        return AccountTotalsSummary(
            bankAndCashPaise = bankAndCash,
            cardDuePaise = cardDue,
            netPaise = bankAndCash - cardDue,
            items = rows
        )
    }

    /** Account balances in paise: opening balance + credits - debits. */
    fun computeAccountBalances(
        accounts: List<AccountEntity>,
        transactions: List<TransactionEntity>,
        ledgerEntries: List<LedgerEntryEntity>
    ): Map<Long, Long> {
        val map = accounts.associate { it.id to it.openingBalancePaise }.toMutableMap()
        for (tx in transactions) {
            when (normalizedTxType(tx.type)) {
                TransactionType.INCOME -> {
                    map[tx.accountId] = (map[tx.accountId] ?: 0L) + tx.amountPaise
                }
                TransactionType.EXPENSE -> {
                    map[tx.accountId] = (map[tx.accountId] ?: 0L) - tx.amountPaise
                }
                TransactionType.TRANSFER -> {
                    val targetId = tx.toAccountId?.takeIf { it != tx.accountId }
                    if (targetId != null) {
                        map[tx.accountId] = (map[tx.accountId] ?: 0L) - tx.amountPaise
                        map[targetId] = (map[targetId] ?: 0L) + tx.amountPaise
                    }
                }
            }
        }
        for (le in ledgerEntries) {
            when (le.kind) {
                LedgerKind.REPAY_RECEIVED, LedgerKind.BORROW -> {
                    map[le.accountId] = (map[le.accountId] ?: 0L) + le.amountPaise
                }
                LedgerKind.LEND, LedgerKind.REPAY_PAID -> {
                    map[le.accountId] = (map[le.accountId] ?: 0L) - le.amountPaise
                }
            }
        }
        return map
    }

    /** Person balances in paise: positive = they owe me, negative = I owe them. */
    fun computePersonBalances(
        people: List<PersonEntity>,
        ledgerEntries: List<LedgerEntryEntity>
    ): Map<Long, Long> {
        val map = people.associate { it.id to 0L }.toMutableMap()
        for (le in ledgerEntries) {
            val delta = when (le.kind) {
                LedgerKind.LEND -> le.amountPaise
                LedgerKind.BORROW -> -le.amountPaise
                LedgerKind.REPAY_RECEIVED -> -le.amountPaise
                LedgerKind.REPAY_PAID -> le.amountPaise
                else -> 0L
            }
            map[le.personId] = (map[le.personId] ?: 0L) + delta
        }
        return map
    }

    /** Net effective expense paise after subtracting refunds and redeemed voucher savings. */
    fun effectiveTransactionPaise(tx: TransactionEntity): Long =
        (tx.amountPaise - tx.refundedPaise.coerceAtLeast(0L) - tx.voucherSavedPaise.coerceAtLeast(0L))
            .coerceAtLeast(0L)

    fun computeEffectiveSpendPaise(
        transactions: List<TransactionEntity>,
        startEpochDay: Long,
        endEpochDay: Long
    ): Long {
        var sum = 0L
        for (tx in transactions) {
            if (normalizedTxType(tx.type) == TransactionType.EXPENSE &&
                tx.dateEpochDay in startEpochDay..endEpochDay
            ) {
                sum += effectiveTransactionPaise(tx)
            }
        }
        return sum
    }
}
