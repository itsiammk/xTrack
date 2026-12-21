package com.example.domain.sms

import com.example.ai.CommandType
import com.example.data.local.AccountEntity
import com.example.data.local.AccountType
import com.example.data.local.TransactionEntity
import com.example.data.local.TransactionSource
import com.example.data.local.TransactionType
import com.example.domain.util.DateUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SmsAuditFixesTest {

    private val today = DateUtils.ymdToEpochDay(2026, 6, 15)
    private val baseTs = 1781481600000L

    @Before
    fun setUp() {
        DateUtils.setTimeZoneId("Asia/Kolkata")
    }

    @Test
    fun filter_preservesTransactionWithOtpWarningFooterAndDropsActualOtp() {
        val txnWithFooter = SmsMessageFilter.evaluate(
            sender = "VM-HDFCBK",
            body = "Rs. 649.00 debited from A/c XX4821 on 15-06-26 to SWIGGY UPI Ref 613899887766. Do not share OTP or PIN with anyone.",
            trackedRules = emptyList()
        )
        assertTrue("Transaction with security footer must be kept: $txnWithFooter", txnWithFooter is SmsFilterDecision.Keep)

        val actualOtp = SmsMessageFilter.evaluate(
            sender = "VM-HDFCBK",
            body = "Your OTP for transaction of Rs. 649.00 at SWIGGY is 482910. Valid for 10 mins. Do not share.",
            trackedRules = emptyList()
        )
        assertTrue("Actual OTP must be ignored: $actualOtp", actualOtp is SmsFilterDecision.Ignore)
    }

    @Test
    fun filter_preservesCompletedRefundAndDropsPendingReversal() {
        val refund = SmsMessageFilter.evaluate(
            sender = "AD-ICICIB",
            body = "Refund of Rs. 1,299.00 for your failed txn has been credited to A/c XX9912. Avl Bal Rs 22,500.00",
            trackedRules = emptyList()
        )
        assertTrue("Completed refund must be kept: $refund", refund is SmsFilterDecision.Keep)

        val pendingDecline = SmsMessageFilter.evaluate(
            sender = "AD-ICICIB",
            body = "Transaction of Rs. 1,299.00 at Amazon declined due to insufficient funds.",
            trackedRules = emptyList()
        )
        assertTrue("Declined txn must be ignored: $pendingDecline", pendingDecline is SmsFilterDecision.Ignore)
    }

    @Test
    fun filter_avoidsSubwordFalsePositivesForFiAndCred() {
        val fakeFi = SmsMessageFilter.evaluate(
            sender = "VM-OFFICE",
            body = "Your file has been sent to the manager. Please confirm receipt.",
            trackedRules = emptyList()
        )
        assertTrue("Non-bank sender 'OFFICE' must not match 'FI': $fakeFi", fakeFi is SmsFilterDecision.Ignore)

        val fakeCred = SmsMessageFilter.evaluate(
            sender = "VM-CREDITINFO",
            body = "Exclusive offer! Paid upgrades with 50% cashback on your score report.",
            trackedRules = emptyList()
        )
        assertTrue("Promo sender 'CREDITINFO' must not match 'CRED' blindly: $fakeCred", fakeCred is SmsFilterDecision.Ignore)
    }

    @Test
    fun piiScrubber_redactsSensitiveFieldsAndRestoresAccurately() {
        val raw = "Rs. 450.00 debited from A/c XX4821 to rahul@okaxis Ref 613811223344 Call 9876543210. Avl Bal Rs. 15,240.50"
        val payload = SmsPiiScrubber.redact(raw)

        assertFalse(payload.redactedText.contains("4821"))
        assertFalse(payload.redactedText.contains("613811223344"))
        assertFalse(payload.redactedText.contains("9876543210"))
        assertFalse(payload.redactedText.contains("15,240.50"))
        assertFalse(payload.redactedText.contains("rahul@okaxis"))
        assertTrue(payload.redactedText.contains("450.00"))

        val restoredAcc = payload.restore(payload.redactedText)!!
        assertTrue(restoredAcc.contains("4821"))
        assertTrue(restoredAcc.contains("613811223344"))
        assertTrue(restoredAcc.contains("9876543210"))
        assertTrue(restoredAcc.contains("15,240.50"))
    }

    @Test
    fun regexEngine_parsesPaiseWithExactBigDecimalPrecision() {
        assertEquals(1999L, SmsRegexEngine.parseInrAmountToPaise("19.99"))
        assertEquals(12345678L, SmsRegexEngine.parseInrAmountToPaise("1,23,456.78"))
        assertEquals(45000L, SmsRegexEngine.parseInrAmountToPaise("450"))
        assertEquals(10L, SmsRegexEngine.parseInrAmountToPaise("0.10"))
    }

    @Test
    fun editRuleCodec_bodyShapeAccountRuleMatchesSameBodyWithoutLast4() {
        val body1 = "Spent INR 540 at Blue Tokai Coffee using your Platinum Reward Card. Ref 112233445566"
        val body2 = "Spent INR 1,280 at Blue Tokai Coffee using your Platinum Reward Card. Ref 998877665544"
        val otherBody = "Debited INR 540 from Savings toward Electricity Bill. Ref 554433221100"

        val sig = SmsEditRuleCodec.buildMessageSignature("VM-HDFCBK", body1)
        val bodyAccRule = SmsEditRule(
            id = "accbody:$sig",
            kind = SmsEditRuleKind.ACCOUNT,
            signature = sig,
            targetCommandType = CommandType.EXPENSE,
            preferredAccountId = 42L,
            preferredAccountName = "HDFC Platinum"
        )

        val matched = SmsEditRuleCodec.findLearnedAccountRule(
            rules = listOf(bodyAccRule),
            sender = "AD-HDFCBK",
            body = body2,
            last4 = null,
            merchantRaw = "Blue Tokai Coffee"
        )
        assertNotNull("Same body shape must match body-signature account rule", matched)
        assertEquals(42L, matched?.preferredAccountId)

        val unmatched = SmsEditRuleCodec.findLearnedAccountRule(
            rules = listOf(bodyAccRule),
            sender = "AD-HDFCBK",
            body = otherBody,
            last4 = null,
            merchantRaw = "Electricity Bill"
        )
        assertNull("Different body shape must not match body-signature account rule", unmatched)
    }

    @Test
    fun smartRules_contextualSelfTransferAndDirectionSafeDedup() {
        val hdfc = AccountEntity(id = 1L, name = "HDFC Bank", type = AccountType.BANK, last4 = "4821")
        val icici = AccountEntity(id = 2L, name = "ICICI Card", type = AccountType.CREDIT_CARD, last4 = "9912")

        // Bare 4-digit year or OTP/order number must NOT trigger false self-transfer when not in account context
        assertFalse(
            SmsSmartRulesEngine.mentionsAccountLast4InContext(
                body = "Order #9912 placed at Pizza Hut",
                last4 = "9912"
            )
        )
        assertTrue(
            SmsSmartRulesEngine.mentionsAccountLast4InContext(
                body = "Payment received towards Card ending 9912",
                last4 = "9912"
            )
        )

        // Direction-safe dedup: a credit/refund for same amount within 5 minutes must NOT merge with debit
        val debit = TransactionEntity(
            id = 77L,
            type = TransactionType.EXPENSE,
            amountPaise = 49900L,
            accountId = hdfc.id,
            payee = "Swiggy",
            dateEpochDay = today,
            createdAt = baseTs,
            source = TransactionSource.SMS
        )
        val sameAmountCredit = ParsedSmsData(
            amountPaise = 49900L,
            direction = SmsDirection.CREDIT,
            merchantRaw = "Swiggy",
            dateEpochDay = today,
            timestampMillis = baseTs + 60_000L
        )
        assertNull(
            "Credit must not be deduplicated against a debit with same amount",
            SmsSmartRulesEngine.findDuplicateTransaction(listOf(debit), sameAmountCredit, hdfc.id)
        )
    }
}
