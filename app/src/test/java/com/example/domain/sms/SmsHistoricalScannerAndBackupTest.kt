package com.example.domain.sms

import com.example.data.local.SmsProcessStatus
import com.example.data.local.SmsRawEntity
import com.example.domain.util.DateUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SmsHistoricalScannerAndBackupTest {

    @Before
    fun setUp() {
        DateUtils.setTimeZoneId("Asia/Kolkata")
    }

    @Test
    fun classifyMessages_filtersOtpsPromos_skipsDuplicates_andSplitsLocalVsAi() {
        val t0 = 1779080000000L
        val templates = StarterSmsTemplates.defaults()

        val hdfcBody = "Sent Rs.245.00 From HDFC Bank A/c *4821 To SWIGGY On 18/05/26 Ref 613988123456"
        val existing = listOf(
            SmsRawEntity(
                id = 1L,
                sender = "AD-HDFCBK",
                body = hdfcBody,
                receivedAt = t0 - 10_000L,
                processedStatus = SmsProcessStatus.AUTO_SAVED
            )
        )

        val rawInbox = listOf(
            // Newer unmatched bank alert (needs AI fallback) -> should be sorted after earlier one
            HistoricalRawMessage(
                sender = "AX-KOTAKB",
                body = "Money gone INR 750.00 via Kotak UPI at Blue Tokai Coffee Ref 998877665544",
                receivedAtMillis = t0 + 60_000L
            ),
            // OTP from bank -> MUST be ignored and never enter candidates
            HistoricalRawMessage(
                sender = "AD-HDFCBK",
                body = "OTP 492011 for Rs.245.00 txn on HDFC card. Do not share with anyone.",
                receivedAtMillis = t0 + 15_000L
            ),
            // Promo alert -> ignored
            HistoricalRawMessage(
                sender = "AX-ICICIB",
                body = "Pre-approved personal loan offer up to Rs.5,00,000. Click here to avail now!",
                receivedAtMillis = t0 + 20_000L
            ),
            // Balance-only alert -> ignored
            HistoricalRawMessage(
                sender = "AD-HDFCBK",
                body = "Available balance in HDFC Bank A/c *4821 is Rs.25,400.00",
                receivedAtMillis = t0 + 25_000L
            ),
            // Exact duplicate already in DB -> counted as alreadyImportedOrDup
            HistoricalRawMessage(
                sender = "AD-HDFCBK",
                body = hdfcBody,
                receivedAtMillis = t0
            ),
            // Same SMS appearing twice in inbox batch -> second copy skipped as duplicate
            HistoricalRawMessage(
                sender = "AD-HDFCBK",
                body = "Sent Rs.520.00 From HDFC Bank A/c *4821 To ZOMATO On 18/05/26 Ref 613988999111",
                receivedAtMillis = t0 + 30_000L
            ),
            HistoricalRawMessage(
                sender = "AD-HDFCBK",
                body = "Sent Rs.520.00 From HDFC Bank A/c *4821 To ZOMATO On 18/05/26 Ref 613988999111",
                receivedAtMillis = t0 + 31_000L
            )
        )

        val preview = SmsHistoricalScanner.classifyMessages(
            monthsBack = 6,
            cutoffMillis = t0 - 180L * 86_400_000L,
            rawMessages = rawInbox,
            trackedRules = emptyList(),
            templates = templates,
            existingRawLogs = existing
        )

        assertEquals(6, preview.monthsBack)
        assertEquals(7, preview.totalSmsRead)
        assertEquals(4, preview.bankUpiMatched) // 1 DB dup + 2 ZOMATO copies + 1 Kotak
        assertEquals(2, preview.alreadyImportedOrDup) // 1 DB dup + 1 in-batch dup
        assertEquals(1, preview.readyLocalCount)
        assertEquals(1, preview.needsAiCount)
        assertEquals(2, preview.candidates.size)

        // Oldest candidate comes first (t0 + 30_000L HDFC before t0 + 60_000L Kotak)
        assertEquals("AD-HDFCBK", preview.candidates[0].sender)
        assertTrue(preview.candidates[0].localTemplateMatched)
        assertEquals("AX-KOTAKB", preview.candidates[1].sender)
        assertFalse(preview.candidates[1].localTemplateMatched)
    }

    @Test
    fun classifyMessages_respectsUserDisabledSenderRule() {
        val t0 = 1779080000000L
        val templates = StarterSmsTemplates.defaults()
        val disabledRule = TrackedSenderRule(
            pattern = "HDFCBK",
            displayName = "HDFC Bank",
            enabled = false
        )
        val rawInbox = listOf(
            HistoricalRawMessage(
                sender = "AD-HDFCBK",
                body = "Sent Rs.520.00 From HDFC Bank A/c *4821 To ZOMATO On 18/05/26 Ref 613988999111",
                receivedAtMillis = t0
            )
        )

        val preview = SmsHistoricalScanner.classifyMessages(
            monthsBack = 3,
            cutoffMillis = t0 - 90L * 86_400_000L,
            rawMessages = rawInbox,
            trackedRules = listOf(disabledRule),
            templates = templates,
            existingRawLogs = emptyList()
        )

        assertEquals(0, preview.bankUpiMatched)
        assertEquals(0, preview.candidates.size)
    }

    @Test
    fun classifyMessages_respectsCustomDateRangeUpperCutoffAndLabel() {
        val t0 = 1779080000000L
        val templates = StarterSmsTemplates.defaults()
        val startMs = t0 + 10_000L
        val endMs = t0 + 50_000L
        val rawInbox = listOf(
            // Too old (before custom start)
            HistoricalRawMessage(
                sender = "AD-HDFCBK",
                body = "Sent Rs.100.00 From HDFC Bank A/c *4821 To CHAI On 18/05/26 Ref 111000111000",
                receivedAtMillis = t0
            ),
            // Inside custom range
            HistoricalRawMessage(
                sender = "AD-HDFCBK",
                body = "Sent Rs.245.00 From HDFC Bank A/c *4821 To SWIGGY On 18/05/26 Ref 613988123456",
                receivedAtMillis = t0 + 25_000L
            ),
            // Too new (after custom end)
            HistoricalRawMessage(
                sender = "AD-HDFCBK",
                body = "Sent Rs.520.00 From HDFC Bank A/c *4821 To ZOMATO On 18/05/26 Ref 613988999111",
                receivedAtMillis = t0 + 90_000L
            )
        )

        val preview = SmsHistoricalScanner.classifyMessages(
            monthsBack = 0,
            cutoffMillis = startMs,
            upperCutoffMillis = endMs,
            startEpochDay = 20_590L,
            endEpochDay = 20_591L,
            rangeLabel = "18 May – 19 May",
            rawMessages = rawInbox,
            trackedRules = emptyList(),
            templates = templates,
            existingRawLogs = emptyList()
        )

        assertEquals(0, preview.monthsBack)
        assertEquals("18 May – 19 May", preview.rangeLabel)
        assertEquals(1, preview.totalSmsRead)
        assertEquals(1, preview.readyLocalCount)
        assertEquals(1, preview.candidates.size)
        assertEquals(t0 + 25_000L, preview.candidates.single().receivedAtMillis)
    }
}
