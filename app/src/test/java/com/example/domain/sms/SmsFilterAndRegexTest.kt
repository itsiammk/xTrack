package com.example.domain.sms

import com.example.data.local.SmsPaymentMode
import com.example.domain.util.DateUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SmsFilterAndRegexTest {

    private val refNowMillis = 1778760000000L // fixed timestamp in 2026
    private val starter = StarterSmsTemplates.defaults()

    @Before
    fun setUp() {
        DateUtils.setTimeZoneId("Asia/Kolkata")
    }

    @Test
    fun filter_acceptsAllMajorIndianBanksAndUpiSenders() {
        val validSamples = listOf(
            "VM-UBOI" to "A/c No XX4821 debited by Rs.450.00 on 15-05-2026 by UPI Ref 613512345678. Avl Bal Rs.12,340.50",
            "JX-SBIINB" to "Dear UPI user A/C X9102 debited by 299.00 on date 15May26 trf to SWIGGY Refno 613598765432",
            "AD-HDFCBK" to "Sent Rs.1250.00 From HDFC Bank A/C *3344 To ZOMATO On 15/05/26 Ref 613511223344",
            "AX-ICICIB" to "ICICI Bank Acct XX7711 debited for Rs 890.50 on 15-May-26; BLINKIT credited. UPI:613544556677",
            "VK-AXISBK" to "Rs.600.00 debited from Axis Bank A/c no. XX2209 on 15-05-2026 by UPI/P2M/613500112233/Uber India",
            "TM-PAYTMB" to "Paid Rs.180 to Chai Point from Paytm Bank A/c XX5510 UPI Ref No: 613599887766",
            "AD-PHPE" to "Paid Rs 320.00 to Metro Rail using PhonePe. UPI Ref ID 613577665544",
            "AD-GOOGLP" to "Paid Rs.95.00 to Ramesh Tea Stall via Google Pay UPI Ref: 613512340987"
        )
        validSamples.forEach { (sender, body) ->
            val res = SmsMessageFilter.evaluate(sender, body)
            assertTrue("Expected Keep for $sender, got $res", res is SmsFilterDecision.Keep)
        }
    }

    @Test
    fun filter_rejectsOtpPromoFailedBalanceOnlyAndLogin() {
        val rejectedSamples = listOf(
            "AD-HDFCBK" to "123456 is your OTP for txn of Rs 500 on HDFC Bank Card. Do not share with anyone.",
            "VK-SBIINB" to "Congratulations! Pre-approved personal loan offer of Rs 5,00,000. Apply now at bit.ly/xyz",
            "AX-ICICIB" to "Your UPI transaction of Rs 400.00 has failed due to insufficient balance.",
            "VM-UBOI" to "Your HDFC Bank A/c XX4821 available balance is Rs 14,520.00 as on 15-May-26.",
            "AD-AXISBK" to "You have logged in to Axis Mobile banking app from a new device. Not you? Call support.",
            "AD-HDFCBK" to "Rs 2500.00 txn declined on HDFC Card XX9912 at Amazon.",
            "AD-ICICIB" to "Your refund of Rs 350.00 is reversal pending and will be reversed in 3 days.",
            "9876543210" to "Paid Rs 500 to you via UPI"
        )
        rejectedSamples.forEach { (sender, body) ->
            val res = SmsMessageFilter.evaluate(sender, body)
            assertTrue("Expected Ignore for $sender -> $body, got $res", res is SmsFilterDecision.Ignore)
        }
    }

    @Test
    fun filter_allowsCompletedRefundsAndHonorsDisabledSender() {
        val refundRes = SmsMessageFilter.evaluate(
            sender = "AD-HDFCBK",
            body = "Refund of Rs 499.00 processed and credited to HDFC Bank A/c XX3344 on 15/05/26."
        )
        assertTrue(refundRes is SmsFilterDecision.Keep)

        val muted = listOf(TrackedSenderRule(pattern = "HDFCBK", displayName = "HDFC", enabled = false))
        val mutedRes = SmsMessageFilter.evaluate(
            sender = "AD-HDFCBK",
            body = "Sent Rs.500 From HDFC Bank A/C *3344 To ZOMATO On 15/05/26 Ref 613511223344",
            trackedRules = muted
        )
        assertTrue(mutedRes is SmsFilterDecision.Ignore)
    }

    @Test
    fun regexEngine_parsesStarterTemplatesAcrossAllEightIssuers() {
        // 1. Union Bank
        val uboi = SmsRegexEngine.parseWithTemplates(
            sender = "VM-UBOI",
            body = "A/c No XX4821 debited by Rs.450.00 on 15-05-2026 by UPI Ref 613512345678. Avl Bal Rs.12,340.50",
            receivedAtMillis = refNowMillis,
            templates = starter
        )
        assertNotNull(uboi)
        assertEquals(45000L, uboi!!.amountPaise)
        assertEquals(SmsDirection.DEBIT, uboi.direction)
        assertEquals("4821", uboi.accountLast4)
        assertEquals("613512345678", uboi.upiRef)
        assertEquals(1234050L, uboi.availableBalancePaise)
        assertEquals(SmsPaymentMode.UPI, uboi.mode)

        // 2. SBI UPI
        val sbi = SmsRegexEngine.parseWithTemplates(
            sender = "JX-SBIINB",
            body = "Dear UPI user A/C X9102 debited by 299.50 on date 15May26 trf to SWIGGY Refno 613598765432",
            receivedAtMillis = refNowMillis,
            templates = starter
        )
        assertNotNull(sbi)
        assertEquals(29950L, sbi!!.amountPaise)
        assertEquals(SmsDirection.DEBIT, sbi.direction)
        assertEquals("9102", sbi.accountLast4)
        assertEquals("SWIGGY", sbi.merchantRaw)
        assertEquals("613598765432", sbi.upiRef)
        assertEquals(SmsPaymentMode.UPI, sbi.mode)

        // 3. HDFC UPI
        val hdfc = SmsRegexEngine.parseWithTemplates(
            sender = "AD-HDFCBK",
            body = "Sent Rs.1,250.00 From HDFC Bank A/C *3344 To ZOMATO On 15/05/26 Ref 613511223344",
            receivedAtMillis = refNowMillis,
            templates = starter
        )
        assertNotNull(hdfc)
        assertEquals(125000L, hdfc!!.amountPaise)
        assertEquals(SmsDirection.DEBIT, hdfc.direction)
        assertEquals("3344", hdfc.accountLast4)
        assertEquals("ZOMATO", hdfc.merchantRaw)
        assertEquals("613511223344", hdfc.upiRef)

        // 4. ICICI Bank
        val icici = SmsRegexEngine.parseWithTemplates(
            sender = "AX-ICICIB",
            body = "ICICI Bank Acct XX7711 debited for Rs 890.00 on 15-May-26; BLINKIT credited. UPI:613544556677",
            receivedAtMillis = refNowMillis,
            templates = starter
        )
        assertNotNull(icici)
        assertEquals(89000L, icici!!.amountPaise)
        assertEquals("7711", icici.accountLast4)
        assertEquals("BLINKIT", icici.merchantRaw)
        assertEquals("613544556677", icici.upiRef)

        // 5. Axis Bank
        val axis = SmsRegexEngine.parseWithTemplates(
            sender = "VK-AXISBK",
            body = "Rs.600.00 debited from Axis Bank A/c no. XX2209 on 15-05-2026 by UPI/P2M/613500112233/Uber India",
            receivedAtMillis = refNowMillis,
            templates = starter
        )
        assertNotNull(axis)
        assertEquals(60000L, axis!!.amountPaise)
        assertEquals("2209", axis.accountLast4)
        assertEquals("613500112233", axis.upiRef)
        assertEquals("Uber India", axis.merchantRaw)

        // 6. Paytm
        val paytm = SmsRegexEngine.parseWithTemplates(
            sender = "TM-PAYTMB",
            body = "Paid Rs.180 to Chai Point from Paytm Bank A/c XX5510 UPI Ref No: 613599887766",
            receivedAtMillis = refNowMillis,
            templates = starter
        )
        assertNotNull(paytm)
        assertEquals(18000L, paytm!!.amountPaise)
        assertEquals("Chai Point", paytm.merchantRaw)
        assertEquals("5510", paytm.accountLast4)
        assertEquals("613599887766", paytm.upiRef)

        // 7. PhonePe
        val phonepe = SmsRegexEngine.parseWithTemplates(
            sender = "AD-PHPE",
            body = "Received Rs 500.00 from Priya Sharma via PhonePe. UPI Ref ID 613577665544",
            receivedAtMillis = refNowMillis,
            templates = starter
        )
        assertNotNull(phonepe)
        assertEquals(50000L, phonepe!!.amountPaise)
        assertEquals(SmsDirection.CREDIT, phonepe.direction)
        assertEquals("Priya Sharma", phonepe.merchantRaw)
        assertEquals("613577665544", phonepe.upiRef)

        // 8. Google Pay
        val gpay = SmsRegexEngine.parseWithTemplates(
            sender = "AD-GOOGLP",
            body = "Paid Rs.95.00 to Ramesh Tea Stall via Google Pay UPI Ref: 613512340987",
            receivedAtMillis = refNowMillis,
            templates = starter
        )
        assertNotNull(gpay)
        assertEquals(9500L, gpay!!.amountPaise)
        assertEquals(SmsDirection.DEBIT, gpay.direction)
        assertEquals("Ramesh Tea Stall", gpay.merchantRaw)
        assertEquals("613512340987", gpay.upiRef)
    }

    @Test
    fun confidenceScoring_reflectsKnownSignals() {
        val high = SmsRegexEngine.computeConfidence(
            templateQualityScore = 45,
            merchantKnown = true,
            hasMerchantText = true,
            accountMapped = true,
            hasAccountLast4 = true,
            categoryKnown = true,
            isCategoryGuess = false
        )
        assertEquals(100, high.total)

        val low = SmsRegexEngine.computeConfidence(
            templateQualityScore = 38,
            merchantKnown = false,
            hasMerchantText = true,
            accountMapped = false,
            hasAccountLast4 = true,
            categoryKnown = true,
            isCategoryGuess = true
        )
        assertEquals(63, low.total)
    }
}
