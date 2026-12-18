package com.example.domain.sms

import com.example.data.local.SmsPaymentMode
import com.example.data.local.TemplateCreator
import com.example.domain.util.DateUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class MerchantAndTemplateLearningTest {

    private val refNowMillis = 1778760000000L

    @Before
    fun setUp() {
        DateUtils.setTimeZoneId("Asia/Kolkata")
    }

    @Test
    fun merchantNormalizer_normalizesHinglishCodesAndVpaHandles() {
        assertEquals("swiggy", MerchantNormalizer.normalizeKey("UPI/P2M/SWIGGY*INSTAMART 449123"))
        assertEquals("zomato", MerchantNormalizer.normalizeKey("ZOMATO MEDIA PVT LTD"))
        assertEquals("rahul sharma", MerchantNormalizer.normalizeKey("VPA rahul.sharma@okaxis"))
        assertEquals("chai point", MerchantNormalizer.normalizeKey("POS/Chai-Wala #042 BLR"))
        assertEquals("Rahul Sharma", MerchantNormalizer.toDisplayName("rahul.sharma@okaxis"))
    }

    @Test
    fun merchantNormalizer_distinguishesPersonP2pFromMerchants() {
        assertTrue(MerchantNormalizer.isLikelyPersonName("Rahul Sharma", SmsPaymentMode.UPI, "UPI/P2A/6123/Rahul Sharma"))
        assertTrue(MerchantNormalizer.isLikelyPersonName("priya.verma@okicici", SmsPaymentMode.UPI, "Sent to priya.verma@okicici"))
        assertFalse(MerchantNormalizer.isLikelyPersonName("SWIGGY", SmsPaymentMode.UPI, "UPI/P2M/6123/SWIGGY"))
        assertFalse(MerchantNormalizer.isLikelyPersonName("Apollo Pharmacy Pvt Ltd", SmsPaymentMode.CARD, "Spent at Apollo Pharmacy Pvt Ltd"))
        assertFalse(MerchantNormalizer.isLikelyPersonName("Airtel Payments", SmsPaymentMode.UPI, "Paid to Airtel Payments"))
    }

    @Test
    fun regexTemplateSynthesizer_learnsReusableLocalTemplateFromUnseenFormat() {
        val sampleSender = "AX-KOTAKB"
        val unseenBody = "INR 745.00 debited from Kotak Bank A/c XX8812 on 16-05-2026 via UPI to Blue Tokai Coffee Ref 613699112233. Avl Bal INR 18200.00"
        val parsed = ParsedSmsData(
            amountPaise = 74500L,
            direction = SmsDirection.DEBIT,
            accountLast4 = "8812",
            merchantRaw = "Blue Tokai Coffee",
            dateEpochDay = DateUtils.ymdToEpochDay(2026, 5, 16),
            timestampMillis = refNowMillis,
            upiRef = "613699112233",
            mode = SmsPaymentMode.UPI,
            bankHint = "Kotak Bank"
        )

        val learned = RegexTemplateSynthesizer.synthesize(
            sender = sampleSender,
            body = unseenBody,
            receivedAtMillis = refNowMillis,
            parsed = parsed,
            rawDateTimeSnippet = "16-05-2026"
        )
        assertNotNull(learned)
        assertEquals(TemplateCreator.GEMINI, learned!!.createdBy)
        assertEquals("KOTAKB", learned.senderPattern)

        // Verify the learned template generalizes to a SECOND Kotak message with different amount/merchant/ref/date!
        val nextBody = "INR 1,320.50 debited from Kotak Bank A/c XX8812 on 18-05-2026 via UPI to Blinkit Store Ref 613800112244. Avl Bal INR 16879.50"
        val localMatch = SmsRegexEngine.parseWithTemplates(
            sender = "VM-KOTAKB",
            body = nextBody,
            receivedAtMillis = refNowMillis,
            templates = listOf(learned)
        )
        assertNotNull(localMatch)
        assertEquals(132050L, localMatch!!.amountPaise)
        assertEquals(SmsDirection.DEBIT, localMatch.direction)
        assertEquals("8812", localMatch.accountLast4)
        assertEquals("Blinkit Store", localMatch.merchantRaw)
        assertEquals("613800112244", localMatch.upiRef)
    }
}
