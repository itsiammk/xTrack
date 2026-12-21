package com.example.domain.sms

import com.example.data.local.AccountEntity
import com.example.data.local.AccountType
import com.example.data.local.SmsPaymentMode
import com.example.data.local.TransactionEntity
import com.example.data.local.TransactionSource
import com.example.data.local.TransactionType
import com.example.domain.util.DateUtils
import com.example.domain.util.LedgerCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SmsSmartRulesTest {

    private val bankAcc = AccountEntity(id = 1L, name = "HDFC Bank", type = AccountType.BANK, last4 = "4821")
    private val upiAcc = AccountEntity(id = 2L, name = "GPay UPI", type = AccountType.UPI, last4 = null)
    private val cashAcc = AccountEntity(id = 3L, name = "Cash Wallet", type = AccountType.CASH, last4 = null)
    private val cardAcc = AccountEntity(id = 4L, name = "ICICI Credit Card", type = AccountType.CREDIT_CARD, last4 = "9912")
    private val accounts = listOf(bankAcc, upiAcc, cashAcc, cardAcc)
    private val today = DateUtils.ymdToEpochDay(2026, 5, 18)
    private val baseTs = 1779080000000L

    @Before
    fun setUp() {
        DateUtils.setTimeZoneId("Asia/Kolkata")
    }

    @Test
    fun deduplication_matchesByUpiRefFirstThenAmountAccountWindowMerchant() {
        val existing = listOf(
            TransactionEntity(
                id = 10L,
                type = TransactionType.EXPENSE,
                amountPaise = 45000L,
                accountId = bankAcc.id,
                payee = "Swiggy",
                dateEpochDay = today,
                createdAt = baseTs,
                source = TransactionSource.SMS,
                upiRef = "613811223344"
            )
        )

        // Exact UPI ref match even 1 hour later
        val byRef = SmsSmartRulesEngine.findDuplicateTransaction(
            existingTransactions = existing,
            parsed = ParsedSmsData(
                amountPaise = 45000L,
                direction = SmsDirection.DEBIT,
                merchantRaw = "SWIGGY*INSTAMART",
                dateEpochDay = today,
                timestampMillis = baseTs + 3_600_000L,
                upiRef = "613811223344"
            ),
            resolvedAccountId = bankAcc.id
        )
        assertNotNull(byRef)
        assertEquals(10L, byRef!!.id)

        // No UPI ref, within ±5 mins with same account & normalized merchant -> duplicate
        val byWindow = SmsSmartRulesEngine.findDuplicateTransaction(
            existingTransactions = existing,
            parsed = ParsedSmsData(
                amountPaise = 45000L,
                direction = SmsDirection.DEBIT,
                merchantRaw = "Swiggy",
                dateEpochDay = today,
                timestampMillis = baseTs + 120_000L,
                upiRef = null
            ),
            resolvedAccountId = bankAcc.id
        )
        assertNotNull(byWindow)

        // 15 minutes later without UPI ref -> distinct transaction (not duplicate)
        val distinct = SmsSmartRulesEngine.findDuplicateTransaction(
            existingTransactions = existing,
            parsed = ParsedSmsData(
                amountPaise = 45000L,
                direction = SmsDirection.DEBIT,
                merchantRaw = "Swiggy",
                dateEpochDay = today,
                timestampMillis = baseTs + 900_000L,
                upiRef = null
            ),
            resolvedAccountId = bankAcc.id
        )
        assertNull(distinct)
    }

    @Test
    fun specialTransfers_atmAndCreditCardBillAndSelfTransferExcludedFromExpenses() {
        val atm = SmsSmartRulesEngine.resolveSpecialTransfer(
            accounts = accounts,
            parsed = ParsedSmsData(
                amountPaise = 500000L,
                direction = SmsDirection.DEBIT,
                accountLast4 = "4821",
                dateEpochDay = today,
                timestampMillis = baseTs,
                mode = SmsPaymentMode.ATM,
                isAtmWithdrawal = true
            ),
            primaryAccount = bankAcc,
            body = "Rs 5000 withdrawn at ATM using HDFC Card"
        )
        assertNotNull(atm)
        assertEquals(bankAcc.id, atm!!.fromAccount?.id)
        assertEquals(cashAcc.id, atm.toAccount?.id)

        val ccBill = SmsSmartRulesEngine.resolveSpecialTransfer(
            accounts = accounts,
            parsed = ParsedSmsData(
                amountPaise = 1200000L,
                direction = SmsDirection.DEBIT,
                accountLast4 = "4821",
                merchantRaw = "Credit Card Bill Payment",
                dateEpochDay = today,
                timestampMillis = baseTs,
                isCreditCardBillHint = true
            ),
            primaryAccount = bankAcc,
            body = "Paid Rs 12000 towards ICICI Credit Card bill"
        )
        assertNotNull(ccBill)
        assertEquals(bankAcc.id, ccBill!!.fromAccount?.id)
        assertEquals(cardAcc.id, ccBill.toAccount?.id)

        // Internal transfer naming another own last4 (9912)
        val internal = SmsSmartRulesEngine.resolveSpecialTransfer(
            accounts = accounts,
            parsed = ParsedSmsData(
                amountPaise = 200000L,
                direction = SmsDirection.DEBIT,
                accountLast4 = "4821",
                merchantRaw = "Card 9912",
                dateEpochDay = today,
                timestampMillis = baseTs
            ),
            primaryAccount = bankAcc,
            body = "Rs 2000 debited from A/c XX4821 for payment to Card XX9912"
        )
        assertNotNull(internal)
        assertEquals(bankAcc.id, internal!!.fromAccount?.id)
        assertEquals(cardAcc.id, internal.toAccount?.id)

        // Confirm TRANSFER transactions do not inflate daily spend summary
        val summary = LedgerCalculator.summarizeTransactionsForDay(
            listOf(
                TransactionEntity(
                    type = TransactionType.TRANSFER,
                    amountPaise = 500000L,
                    accountId = bankAcc.id,
                    toAccountId = cashAcc.id,
                    dateEpochDay = today
                )
            ),
            today
        )
        assertEquals(0L, summary.spentPaise)
        assertEquals(0L, summary.receivedPaise)
    }

    @Test
    fun refundMatching_netsFullAndPartialRefundsOffOriginalExpense() {
        val original = TransactionEntity(
            id = 55L,
            type = TransactionType.EXPENSE,
            amountPaise = 100000L,
            accountId = bankAcc.id,
            payee = "Amazon",
            dateEpochDay = today - 2L,
            createdAt = baseTs - 172_800_000L,
            source = TransactionSource.SMS
        )

        val partialRefund = SmsSmartRulesEngine.matchRefundToOriginalDebit(
            recentExpenses = listOf(original),
            refundSms = ParsedSmsData(
                amountPaise = 35000L,
                direction = SmsDirection.CREDIT,
                accountLast4 = "4821",
                merchantRaw = "Amazon India",
                dateEpochDay = today,
                timestampMillis = baseTs,
                isRefundOrReversal = true
            ),
            resolvedAccountId = bankAcc.id
        )
        assertNotNull(partialRefund)
        assertFalse(partialRefund!!.isFullRefund)
        assertEquals(65000L, partialRefund.updatedOriginalTx?.amountPaise)

        val fullRefund = SmsSmartRulesEngine.matchRefundToOriginalDebit(
            recentExpenses = listOf(original),
            refundSms = ParsedSmsData(
                amountPaise = 100000L,
                direction = SmsDirection.CREDIT,
                accountLast4 = "4821",
                merchantRaw = "Amazon",
                dateEpochDay = today,
                timestampMillis = baseTs,
                isRefundOrReversal = true
            ),
            resolvedAccountId = bankAcc.id
        )
        assertNotNull(fullRefund)
        assertTrue(fullRefund!!.isFullRefund)
        assertNull(fullRefund.updatedOriginalTx)
    }

    @Test
    fun accountMapping_detectsKnownAndUnknownLast4() {
        val known = SmsSmartRulesEngine.mapAccount(
            accounts = accounts,
            parsed = ParsedSmsData(
                amountPaise = 10000L,
                direction = SmsDirection.DEBIT,
                accountLast4 = "9912",
                dateEpochDay = today,
                timestampMillis = baseTs,
                mode = SmsPaymentMode.CARD
            )
        )
        assertTrue(known.explicitlyMappedByLast4OrBank)
        assertFalse(known.isUnknownLast4)
        assertEquals(cardAcc.id, known.account?.id)

        val unknown = SmsSmartRulesEngine.mapAccount(
            accounts = accounts,
            parsed = ParsedSmsData(
                amountPaise = 10000L,
                direction = SmsDirection.DEBIT,
                accountLast4 = "7654",
                bankHint = "Axis Bank",
                dateEpochDay = today,
                timestampMillis = baseTs,
                mode = SmsPaymentMode.BANK
            )
        )
        assertTrue(unknown.isUnknownLast4)
        assertFalse(unknown.explicitlyMappedByLast4OrBank)
        assertEquals("Axis Bank ••7654", unknown.suggestedAccountLabel)
    }
}
