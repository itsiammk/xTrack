package com.example.domain.util

import com.example.data.local.AccountEntity
import com.example.data.local.AccountType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class CreditCardCycleUtilsTest {

    @Test
    fun nonCreditCardReturnsNull() {
        val bank = AccountEntity(id = 1L, name = "HDFC Bank", type = AccountType.BANK)
        assertNull(CreditCardCycleUtils.compute(bank, balancePaise = -50_000L, todayEpochDay = DateUtils.ymdToEpochDay(2026, 4, 10)))
    }

    @Test
    fun computesUtilizationAndDueCountdown() {
        val today = DateUtils.ymdToEpochDay(2026, 4, 10)
        val card = AccountEntity(
            id = 2L,
            name = "HDFC Millennia",
            type = AccountType.CREDIT_CARD,
            creditLimitPaise = 10_000_000L, // ₹1,00,000
            statementDay = 25,
            dueDay = 14
        )
        val info = CreditCardCycleUtils.compute(card, balancePaise = -3_500_000L, todayEpochDay = today)
        assertNotNull(info)
        assertEquals(3_500_000L, info!!.outstandingPaise)
        assertEquals(10_000_000L, info.creditLimitPaise)
        assertEquals(0.35f, info.utilizationRatio!!, 0.001f)
        assertEquals(DateUtils.ymdToEpochDay(2026, 4, 14), info.nextDueEpochDay)
        assertEquals(4, info.daysUntilDue)
        assertEquals("Due in 4d", CreditCardCycleUtils.dueCountdownLabel(info.daysUntilDue!!))
    }

    @Test
    fun clampsDueDayForShortMonthsAndRollsToNextMonth() {
        val today = DateUtils.ymdToEpochDay(2026, 2, 15)
        val card = AccountEntity(
            id = 3L,
            name = "Axis Card",
            type = AccountType.CREDIT_CARD,
            statementDay = 10,
            dueDay = 31
        )
        val info = CreditCardCycleUtils.compute(card, balancePaise = 0L, todayEpochDay = today)
        assertNotNull(info)
        assertEquals(0L, info!!.outstandingPaise)
        // Feb 2026 has 28 days, so dueDay 31 clamps to Feb 28
        assertEquals(DateUtils.ymdToEpochDay(2026, 2, 28), info.nextDueEpochDay)
        assertEquals(13, info.daysUntilDue)
        // Statement day 10 already passed in Feb, so next statement is Mar 10
        assertEquals(DateUtils.ymdToEpochDay(2026, 3, 10), info.nextStatementEpochDay)
    }

    @Test
    fun dueCountdownLabelsCoverTodayAndTomorrow() {
        assertEquals("Due today", CreditCardCycleUtils.dueCountdownLabel(0))
        assertEquals("Due tomorrow", CreditCardCycleUtils.dueCountdownLabel(1))
        assertEquals("Due in 5d", CreditCardCycleUtils.dueCountdownLabel(5))
    }
}
