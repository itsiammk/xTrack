package com.example.domain.util

import com.example.data.local.AccountEntity
import com.example.data.local.AccountType

data class CreditCardCycleInfo(
    val outstandingPaise: Long,
    val creditLimitPaise: Long?,
    val utilizationRatio: Float?,
    val statementDay: Int?,
    val dueDay: Int?,
    val nextStatementEpochDay: Long?,
    val nextDueEpochDay: Long?,
    val daysUntilDue: Int?
)

object CreditCardCycleUtils {

    /**
     * Computes billing cycle dates and credit utilization for a CREDIT_CARD account.
     * For credit cards, spending reduces balance below zero, so outstanding = (-balance).coerceAtLeast(0L).
     */
    fun compute(
        account: AccountEntity,
        balancePaise: Long,
        todayEpochDay: Long = DateUtils.todayEpochDay()
    ): CreditCardCycleInfo? {
        if (account.type != AccountType.CREDIT_CARD) return null
        val outstanding = (-balancePaise).coerceAtLeast(0L)
        val limit = account.creditLimitPaise?.takeIf { it > 0L }
        val ratio = limit?.let { (outstanding.toFloat() / it.toFloat()).coerceAtLeast(0f) }

        val stmtDay = account.statementDay?.takeIf { it in 1..31 }
        val dueDay = account.dueDay?.takeIf { it in 1..31 }

        val nextStmt = stmtDay?.let { DateUtils.nextOccurrenceOfDayOfMonth(it, todayEpochDay) }
        val nextDue = dueDay?.let { DateUtils.nextOccurrenceOfDayOfMonth(it, todayEpochDay) }
        val daysUntilDue = nextDue?.let { (it - todayEpochDay).toInt() }

        return CreditCardCycleInfo(
            outstandingPaise = outstanding,
            creditLimitPaise = limit,
            utilizationRatio = ratio,
            statementDay = stmtDay,
            dueDay = dueDay,
            nextStatementEpochDay = nextStmt,
            nextDueEpochDay = nextDue,
            daysUntilDue = daysUntilDue
        )
    }

    /** Formats a short due countdown label such as "Due today", "Due tomorrow", or "Due in 4d". */
    fun dueCountdownLabel(daysUntilDue: Int): String = when {
        daysUntilDue <= 0 -> "Due today"
        daysUntilDue == 1 -> "Due tomorrow"
        else -> "Due in ${daysUntilDue}d"
    }
}
