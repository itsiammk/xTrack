package com.example.domain

import com.example.data.local.AccountEntity
import com.example.data.local.AccountType
import com.example.data.local.LedgerEntryEntity
import com.example.data.local.LedgerKind
import com.example.data.local.PersonEntity
import com.example.data.local.TransactionEntity
import com.example.data.local.TransactionType
import com.example.domain.util.CreditCardCycleUtils
import com.example.domain.util.DateUtils
import com.example.domain.util.LedgerCalculator
import com.example.domain.util.MoneyUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class LedgerCalculatorAndCycleTest {

    private fun d(y: Int, m: Int, day: Int): Long = DateUtils.ymdToEpochDay(y, m, day)

    @Test
    fun accountBalances_handlesIncomeExpenseTransferAndUdhaar() {
        val bank = AccountEntity(id = 1, name = "HDFC", type = AccountType.BANK, openingBalancePaise = 1_000_000L) // ₹10,000
        val upi = AccountEntity(id = 2, name = "UPI", type = AccountType.UPI, openingBalancePaise = 200_000L) // ₹2,000
        val card = AccountEntity(id = 3, name = "ICICI CC", type = AccountType.CREDIT_CARD, openingBalancePaise = 0L, creditLimitPaise = 5_000_000L)

        val today = d(2026, 4, 15)
        val txs = listOf(
            TransactionEntity(type = TransactionType.INCOME, amountPaise = 5_000_00L, accountId = 1, dateEpochDay = today),
            TransactionEntity(type = TransactionType.EXPENSE, amountPaise = 1_500_00L, accountId = 3, dateEpochDay = today),
            TransactionEntity(type = TransactionType.TRANSFER, amountPaise = 300_00L, accountId = 1, toAccountId = 2, dateEpochDay = today),
            TransactionEntity(type = TransactionType.TRANSFER, amountPaise = 1_000_00L, accountId = 1, toAccountId = 3, dateEpochDay = today)
        )
        val ledger = listOf(
            LedgerEntryEntity(personId = 10, kind = LedgerKind.LEND, amountPaise = 250_00L, accountId = 2, dateEpochDay = today),
            LedgerEntryEntity(personId = 10, kind = LedgerKind.REPAY_RECEIVED, amountPaise = 100_00L, accountId = 2, dateEpochDay = today),
            LedgerEntryEntity(personId = 11, kind = LedgerKind.BORROW, amountPaise = 400_00L, accountId = 1, dateEpochDay = today),
            LedgerEntryEntity(personId = 11, kind = LedgerKind.REPAY_PAID, amountPaise = 150_00L, accountId = 1, dateEpochDay = today)
        )

        val balances = LedgerCalculator.computeAccountBalances(listOf(bank, upi, card), txs, ledger)
        // Bank: 10000 + 5000 - 300 - 1000 + 400 - 150 = 13950
        assertEquals(1_395_000L, balances[1])
        // UPI: 2000 + 300 - 250 + 100 = 2150
        assertEquals(215_000L, balances[2])
        // CC: 0 - 1500 + 1000 = -500
        assertEquals(-50_000L, balances[3])
    }

    @Test
    fun personBalances_tracksNetOwedAndSettled() {
        val p1 = PersonEntity(id = 10, name = "Rahul")
        val p2 = PersonEntity(id = 11, name = "Amit")
        val day = d(2026, 4, 15)

        val entries = listOf(
            LedgerEntryEntity(personId = 10, kind = LedgerKind.LEND, amountPaise = 50_000L, accountId = 1, dateEpochDay = day),
            LedgerEntryEntity(personId = 10, kind = LedgerKind.REPAY_RECEIVED, amountPaise = 20_000L, accountId = 1, dateEpochDay = day),
            LedgerEntryEntity(personId = 11, kind = LedgerKind.BORROW, amountPaise = 80_000L, accountId = 1, dateEpochDay = day),
            LedgerEntryEntity(personId = 11, kind = LedgerKind.REPAY_PAID, amountPaise = 80_000L, accountId = 1, dateEpochDay = day)
        )

        val balances = LedgerCalculator.computePersonBalances(listOf(p1, p2), entries)
        assertEquals(30_000L, balances[10]) // Rahul owes ₹300
        assertEquals(0L, balances[11]) // Settled
    }

    @Test
    fun creditCardCycle_computesUtilizationAndDueRollover() {
        val card = AccountEntity(
            id = 5,
            name = "HDFC Regalia",
            type = AccountType.CREDIT_CARD,
            creditLimitPaise = 10_000_000L, // ₹1,00,000
            statementDay = 20,
            dueDay = 10
        )

        // Outstanding ₹35,000 -> balance = -3,500,000 paise
        val infoOnDueDay = CreditCardCycleUtils.compute(card, balancePaise = -3_500_000L, todayEpochDay = d(2026, 4, 10))
        assertNotNull(infoOnDueDay)
        assertEquals(3_500_000L, infoOnDueDay!!.outstandingPaise)
        assertEquals(0.35f, infoOnDueDay.utilizationRatio!!, 0.001f)
        assertEquals(d(2026, 4, 10), infoOnDueDay.nextDueEpochDay)
        assertEquals(0, infoOnDueDay.daysUntilDue)
        assertEquals("Due today", CreditCardCycleUtils.dueCountdownLabel(0))

        // After due day passes (Apr 12) -> next due rolls to May 10
        val infoAfterDue = CreditCardCycleUtils.compute(card, balancePaise = -3_500_000L, todayEpochDay = d(2026, 4, 12))
        assertEquals(d(2026, 5, 10), infoAfterDue!!.nextDueEpochDay)
        assertEquals(28, infoAfterDue.daysUntilDue)

        // Bank account returns null
        val bank = AccountEntity(id = 1, name = "SBI", type = AccountType.BANK)
        assertNull(CreditCardCycleUtils.compute(bank, balancePaise = 50_000L, todayEpochDay = d(2026, 4, 12)))
    }

    @Test
    fun moneyUtils_indianGroupingAndHinglishAmounts() {
        assertEquals("₹1,00,000", MoneyUtils.formatInr(10_000_000L))
        assertEquals("-₹250.50", MoneyUtils.formatExpense(25_050L))
        assertEquals("+₹5,000", MoneyUtils.formatIncome(500_000L))

        assertEquals(200_000L, MoneyUtils.parseHinglishAmountToPaise("2k"))
        assertEquals(15_000_000L, MoneyUtils.parseHinglishAmountToPaise("1.5 lakh"))
        assertEquals(500_000L, MoneyUtils.parseHinglishAmountToPaise("paanch hazaar"))
        assertEquals(250_000L, MoneyUtils.parseHinglishAmountToPaise("dhai hazar"))
        assertNull(MoneyUtils.parseHinglishAmountToPaise("0"))
    }
}
