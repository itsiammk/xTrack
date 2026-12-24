package com.example.domain

import com.example.data.local.AccountEntity
import com.example.data.local.AccountType
import com.example.data.local.BuyDueType
import com.example.data.local.BuyItemEntity
import com.example.data.local.LedgerEntryEntity
import com.example.data.local.LedgerKind
import com.example.data.local.PersonEntity
import com.example.data.local.RecurringFrequency
import com.example.data.local.RecurringRuleEntity
import com.example.data.local.ReminderEntity
import com.example.data.local.TodoEntity
import com.example.data.local.TransactionEntity
import com.example.data.local.TransactionType
import com.example.domain.export.BackupCrypto
import com.example.domain.sms.SmsFilterDecision
import com.example.domain.sms.SmsMessageFilter
import com.example.domain.util.DateUtils
import com.example.domain.util.LedgerCalculator
import com.example.domain.util.MoneyUtils
import com.example.rewards.QrCodeGenerator
import com.example.rewards.RewardCardEntity
import com.example.rewards.RewardCardType
import com.example.rewards.RewardCycleBasis
import com.example.rewards.RewardCycleCalculator
import com.example.rewards.RewardFrequency
import com.example.rewards.RewardOfferEntity
import com.example.rewards.RewardRedemptionEntity
import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class SmartInsightsAndQaFixesTest {

    @Before
    fun setUp() {
        DateUtils.setTimeZoneId("Asia/Kolkata")
    }

    private fun d(y: Int, m: Int, day: Int): Long = DateUtils.ymdToEpochDay(y, m, day)

    @Test
    fun moneyUtils_rejectsMalformedGroupsAndSubstringFalsePositives_andHandlesMinLong() {
        assertNull(MoneyUtils.parseHinglishAmountToPaise("1,23"))
        assertNull(MoneyUtils.parseHinglishAmountToPaise("1,,2"))
        assertNull(MoneyUtils.parseHinglishAmountToPaise("cars"))
        assertNull(MoneyUtils.parseHinglishAmountToPaise("winners"))
        assertEquals(20_000_000L, MoneyUtils.parseHinglishAmountToPaise("2L"))
        assertEquals(15_000_000L, MoneyUtils.parseHinglishAmountToPaise("1.5 lakh"))
        assertEquals(500_000L, MoneyUtils.parseHinglishAmountToPaise("Rs 5,000"))

        val minFormatted = MoneyUtils.formatInr(Long.MIN_VALUE)
        assertTrue(minFormatted.startsWith("-₹"))
    }

    @Test
    fun ledgerCalculator_ignoresSameAccountTransfers_andComputesEffectiveSpend() {
        val acc1 = AccountEntity(id = 1L, name = "HDFC", type = AccountType.BANK, openingBalancePaise = 100_000L)
        val sameTransfer = TransactionEntity(
            id = 1L,
            type = TransactionType.TRANSFER,
            amountPaise = 25_000L,
            accountId = 1L,
            toAccountId = 1L,
            dateEpochDay = d(2026, 6, 1)
        )
        val balances = LedgerCalculator.computeAccountBalances(listOf(acc1), listOf(sameTransfer), emptyList())
        assertEquals(100_000L, balances[1L])

        val discountedExpense = TransactionEntity(
            id = 2L,
            type = TransactionType.EXPENSE,
            amountPaise = 200_000L,
            accountId = 1L,
            dateEpochDay = d(2026, 6, 1),
            refundedPaise = 20_000L,
            voucherSavedPaise = 50_000L
        )
        assertEquals(130_000L, LedgerCalculator.effectiveTransactionPaise(discountedExpense))
        assertEquals(130_000L, LedgerCalculator.computeEffectiveSpendPaise(listOf(discountedExpense), d(2026, 6, 1), d(2026, 6, 1)))
    }

    @Test
    fun rewardCycleCalculator_respectsCreatedAtEpochDayForMissedCycles() {
        val offerCreatedInMay = RewardOfferEntity(
            id = 10L,
            cardId = 1L,
            title = "Free Lounge",
            frequency = RewardFrequency.MONTHLY,
            cycleBasis = RewardCycleBasis.CALENDAR,
            valueInr = 500L,
            createdAtEpochDay = d(2026, 5, 10)
        )
        val missed = RewardCycleCalculator.missedCyclesInYear(
            offer = offerCreatedInMay,
            todayEpochDay = d(2026, 6, 15),
            redeemedCycleKeys = emptySet()
        )
        // Only May 2026 (ended after May 10) should count as missed; Jan-Apr before creation must not.
        assertEquals(listOf("2026-05"), missed.map { it.cycleKey })
    }

    @Test
    fun smsMessageFilter_keepsRealDebitWithOtpFooter_andBlocksTrueOtpAndFailed() {
        val realWithFooter = SmsMessageFilter.evaluate(
            sender = "AD-HDFCBK",
            body = "Rs.499.00 debited from HDFC Bank A/c *4821 on 18-05-26 to SWIGGY. Not you? Do not share OTP or PIN."
        )
        assertTrue(realWithFooter is SmsFilterDecision.Keep)

        val realRefund = SmsMessageFilter.evaluate(
            sender = "AD-HDFCBK",
            body = "Refund of Rs.499.00 credited to HDFC Bank A/c *4821 against reversed order."
        )
        assertTrue(realRefund is SmsFilterDecision.Keep)

        val trueOtp = SmsMessageFilter.evaluate(
            sender = "AD-HDFCBK",
            body = "839201 is your OTP for Rs.499.00 transaction on HDFC card. Never share."
        )
        assertTrue(trueOtp is SmsFilterDecision.Ignore)

        val failedTxn = SmsMessageFilter.evaluate(
            sender = "AX-ICICIB",
            body = "Transaction of Rs.1,200.00 on ICICI Bank A/c *9911 failed due to timeout."
        )
        assertTrue(failedTxn is SmsFilterDecision.Ignore)
    }

    @Test
    fun qrCodeGenerator_generatesDeterministicSquareMatrix_withFinderPatterns() {
        assertNull(QrCodeGenerator.encode(""))
        val payload = "XTRW1:e30="
        val m1 = QrCodeGenerator.encode(payload)
        val m2 = QrCodeGenerator.encode(payload)
        assertNotNull(m1)
        assertNotNull(m2)
        assertTrue(m1!!.size >= 21)
        assertEquals(m1.size * m1.size, m1.modules.size)
        assertTrue(m1.modules.contentEquals(m2!!.modules))
        // Top-left finder pattern center (3, 3) and outer ring (0, 0) must be dark
        assertTrue(m1[0, 0])
        assertTrue(m1[3, 3])
    }

    @Test
    fun backupCrypto_encryptsAndDecrypts_andRejectsWrongPassphrase() {
        val codes = mapOf("101" to "SWIGGY-FREE-500", "102" to "BMS-TICKET-999")
        val encrypted = BackupCrypto.encryptMap(codes, "StrongPass#2026")
        val decrypted = BackupCrypto.decryptMap(encrypted, "StrongPass#2026")
        assertEquals(codes, decrypted)

        var threwWrong = false
        try {
            BackupCrypto.decryptMap(encrypted, "WrongPass")
        } catch (_: IllegalArgumentException) {
            threwWrong = true
        }
        assertTrue(threwWrong)

        var threwEmpty = false
        try {
            BackupCrypto.decryptMap(encrypted, "")
        } catch (_: IllegalArgumentException) {
            threwEmpty = true
        }
        assertTrue(threwEmpty)
    }

    @Test
    fun smartInsightsEngine_safeToSpend_beforeYouPay_cooldown_radar_ghost_and_nudges() {
        val today = d(2026, 6, 3) // Payday week (3rd of month)
        val nowMillis = 1_780_460_000_000L

        val hdfc = AccountEntity(id = 1L, name = "HDFC Bank", type = AccountType.BANK, openingBalancePaise = 5_000_000L) // ₹50,000
        val cc = AccountEntity(id = 2L, name = "Axis Card", type = AccountType.CREDIT_CARD, openingBalancePaise = -500_000L) // ₹5,000 due
        val rentRule = RecurringRuleEntity(
            id = 1L,
            title = "Rent",
            amountPaise = 1_500_000L, // ₹15,000 due in 3 days
            accountId = 1L,
            categoryId = 1L,
            frequency = RecurringFrequency.MONTHLY,
            dayOfPeriod = 6,
            nextDueEpochDay = today + 3L
        )
        val txs = listOf(
            // Netflix price hike ₹199 -> ₹249 across 30 days
            TransactionEntity(id = 1L, type = TransactionType.EXPENSE, amountPaise = 19_900L, accountId = 1L, payee = "Netflix", dateEpochDay = today - 28L),
            TransactionEntity(id = 2L, type = TransactionType.EXPENSE, amountPaise = 24_900L, accountId = 1L, payee = "Netflix", dateEpochDay = today - 1L),
            // Salary ₹60,000
            TransactionEntity(id = 3L, type = TransactionType.INCOME, amountPaise = 6_000_000L, accountId = 1L, payee = "ACME Payroll", dateEpochDay = today - 1L)
        )
        val balances = LedgerCalculator.computeAccountBalances(listOf(hdfc, cc), txs, emptyList())
        val safe = SmartInsightsEngine.computeSafeToSpend(
            accounts = listOf(hdfc, cc),
            accountBalances = balances,
            transactions = txs,
            recurringRules = listOf(rentRule),
            todayEpochDay = today
        )
        assertEquals(balances[1L]!! - (-balances[2L]!!) - 1_500_000L, safe.safeToSpendPaise)

        // Voucher match & Before-You-Pay
        val card = RewardCardEntity(id = 10L, accountId = 1L, name = "HDFC Millennia", type = RewardCardType.CREDIT)
        val offer = RewardOfferEntity(
            id = 20L,
            cardId = 10L,
            title = "Myntra 500 Voucher",
            frequency = RewardFrequency.MONTHLY,
            cycleBasis = RewardCycleBasis.CALENDAR,
            valueInr = 500L
        )
        val currentCycleKey = RewardCycleCalculator.currentCycle(offer, today).cycleKey
        val redemption = RewardRedemptionEntity(
            id = 30L,
            offerId = 20L,
            cycleKey = currentCycleKey,
            redeemedOn = today - 2L,
            valueInr = 500L,
            codeEncrypted = "vault_v1:00000000-0000-0000-0000-000000000001",
            isCodeUsed = false,
            codeExpiry = today + 1L
        )
        val buyShoes = BuyItemEntity(
            id = 40L,
            name = "Nike running shoes",
            dueType = BuyDueType.TODAY,
            estimatedPricePaise = 600_000L, // ₹6,000
            impulseWaitUntilMillis = nowMillis + 72L * 3_600_000L
        )
        val voucherMatches = SmartInsightsEngine.matchBuyItemsToVouchers(
            buyItems = listOf(buyShoes),
            cards = listOf(card),
            offers = listOf(offer),
            redemptions = listOf(redemption),
            todayEpochDay = today
        )
        assertTrue(voucherMatches.containsKey(40L))
        assertEquals("Myntra 500 Voucher", voucherMatches[40L]?.offerTitle)

        val hints = SmartInsightsEngine.buildBeforeYouPayHints(
            buyItems = listOf(buyShoes),
            voucherMatches = voucherMatches,
            cards = listOf(card),
            offers = listOf(offer),
            safeToSpendPaise = safe.safeToSpendPaise
        )
        assertTrue(hints[40L]?.headline?.contains("HDFC Millennia") == true)

        val cooldown = SmartInsightsEngine.evaluateCooldown(buyShoes, monthlyIncomeHintPaise = 8_800_000L, nowMillis = nowMillis)
        assertTrue(cooldown.isCoolingOff)
        assertNotNull(cooldown.workEffortLabel)

        val radar = SmartInsightsEngine.detectSubscriptionRadar(txs, today)
        assertEquals(1, radar.size)
        assertTrue(radar.first().isPriceHike)
        assertEquals(25, radar.first().deltaPercent)

        // Ghost money + Auto-offset + Buy match for expense
        val rahul = PersonEntity(id = 50L, name = "Rahul Sharma", aliases = "Rahul")
        val lend = LedgerEntryEntity(id = 1L, personId = 50L, kind = LedgerKind.LEND, amountPaise = 120_000L, accountId = 1L, dateEpochDay = today - 20L)
        val ghosts = SmartInsightsEngine.computeGhostMoney(listOf(rahul), listOf(lend), today)
        assertEquals(1, ghosts.size)
        assertTrue(ghosts.first().isPaydayPriority)

        val offsets = SmartInsightsEngine.findAutoOffsetCandidates("UPI from Rahul", 120_000L, listOf(rahul), listOf(lend))
        assertEquals(1, offsets.size)
        assertEquals(0L, offsets.first().resultingBalancePaise)

        val buyMatch = SmartInsightsEngine.findMatchingBuyItemForExpense("Nike shoes order", listOf(buyShoes))
        assertEquals(40L, buyMatch?.buyItem?.id)

        // Expiry Rescue & Card Milestones
        val rescues = SmartInsightsEngine.computeExpiryRescueItems(
            offers = listOf(offer),
            cards = listOf(card),
            redemptions = listOf(redemption),
            voucherMatches = voucherMatches,
            buyItems = listOf(buyShoes),
            todayEpochDay = today
        )
        assertEquals(ExpiryUrgencyTier.URGENT_24H, rescues.firstOrNull()?.tier)

        val milestones = SmartInsightsEngine.computeCardMilestoneHints(
            cards = listOf(card),
            offers = listOf(offer),
            redemptions = emptyList(),
            buyItems = listOf(buyShoes),
            todayEpochDay = today
        )
        assertEquals(1, milestones.size)

        // Salary Reset + Weekly Reset + Nudges cap & dismissal
        val salaryReset = SmartInsightsEngine.findSalaryResetCandidate(txs, listOf(hdfc, cc), balances, 2, today - 30L, today)
        assertNotNull(salaryReset)

        val weeklyReset = SmartInsightsEngine.buildWeeklyResetSummary(
            pendingInboxCount = 2,
            people = listOf(rahul),
            ledgerEntries = listOf(lend),
            offers = listOf(offer),
            redemptions = emptyList(),
            todos = listOf(TodoEntity(id = 1L, title = "Tax", dueEpochDay = today - 1L)),
            reminders = emptyList<ReminderEntity>(),
            transactions = txs,
            todayEpochDay = today
        )
        assertEquals(2, weeklyReset.pendingInboxCount)
        assertEquals(120_000L, weeklyReset.unsettledOwedToMePaise)
        assertEquals(1, weeklyReset.overdueTasksCount)

        val nudges = SmartInsightsEngine.computeSmartNudges(
            pendingInboxCount = 2,
            expiryRescues = rescues,
            ghostMoney = ghosts,
            subscriptionRadar = radar,
            salaryReset = salaryReset,
            buyItems = listOf(buyShoes),
            lastWeeklyResetEpochDay = today - 10L,
            dismissedNudgesJson = "",
            todayEpochDay = today,
            nowMillis = nowMillis
        )
        assertEquals(2, nudges.size)

        val topId = nudges.first().id
        val dismissedJson = SmartInsightsEngine.recordDismissedNudgeJson("", topId, today)
        val afterDismiss = SmartInsightsEngine.computeSmartNudges(
            pendingInboxCount = 2,
            expiryRescues = rescues,
            ghostMoney = ghosts,
            subscriptionRadar = radar,
            salaryReset = salaryReset,
            buyItems = listOf(buyShoes),
            lastWeeklyResetEpochDay = today - 10L,
            dismissedNudgesJson = dismissedJson,
            todayEpochDay = today,
            nowMillis = nowMillis
        )
        assertFalse(afterDismiss.any { it.id == topId })
    }

    @Test
    fun smartInsightsEngine_extractsShareUrlHints() {
        val hint = SmartInsightsEngine.extractProductHintFromShareText(
            "Check this out https://www.amazon.in/Keychron-K2-Wireless-Mechanical-Keyboard/dp/B07QBPDWXS"
        )
        assertTrue(hint.startsWith("buy "))
        assertTrue(hint.contains("Amazon"))
        assertTrue(hint.contains("Keychron"))
    }
}
