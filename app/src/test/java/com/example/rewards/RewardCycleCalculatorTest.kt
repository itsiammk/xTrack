package com.example.rewards

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class RewardCycleCalculatorTest {

    private fun d(y: Int, m: Int, day: Int): Long = RewardCycleCalculator.ymdToEpochDay(y, m, day)

    @Test
    fun calendarMonthly_standardAndLeapFebruary() {
        val offer = RewardOfferEntity(
            id = 1,
            cardId = 1,
            title = "Monthly cashback",
            frequency = RewardFrequency.MONTHLY,
            cycleBasis = RewardCycleBasis.CALENDAR
        )

        val febLeap = RewardCycleCalculator.currentCycle(offer, d(2024, 2, 15))
        assertEquals(d(2024, 2, 1), febLeap.cycleStart)
        assertEquals(d(2024, 2, 29), febLeap.cycleEnd)
        assertEquals("2024-02", febLeap.cycleKey)

        val febNonLeap = RewardCycleCalculator.currentCycle(offer, d(2025, 2, 15))
        assertEquals(d(2025, 2, 1), febNonLeap.cycleStart)
        assertEquals(d(2025, 2, 28), febNonLeap.cycleEnd)
        assertEquals("2025-02", febNonLeap.cycleKey)
    }

    @Test
    fun calendarQuarterly_halfYearly_yearly() {
        val qOffer = RewardOfferEntity(
            id = 2,
            cardId = 1,
            title = "Nykaa voucher",
            frequency = RewardFrequency.QUARTERLY,
            cycleBasis = RewardCycleBasis.CALENDAR
        )
        val q2 = RewardCycleCalculator.currentCycle(qOffer, d(2026, 5, 10))
        assertEquals(d(2026, 4, 1), q2.cycleStart)
        assertEquals(d(2026, 6, 30), q2.cycleEnd)
        assertEquals("2026-Q2", q2.cycleKey)

        val prevQ1 = RewardCycleCalculator.previousCycle(qOffer, d(2026, 5, 10))
        assertEquals(d(2026, 1, 1), prevQ1.cycleStart)
        assertEquals(d(2026, 3, 31), prevQ1.cycleEnd)
        assertEquals("2026-Q1", prevQ1.cycleKey)

        val hOffer = qOffer.copy(frequency = RewardFrequency.HALF_YEARLY)
        val h2 = RewardCycleCalculator.currentCycle(hOffer, d(2026, 10, 1))
        assertEquals(d(2026, 7, 1), h2.cycleStart)
        assertEquals(d(2026, 12, 31), h2.cycleEnd)
        assertEquals("2026-H2", h2.cycleKey)

        val yOffer = qOffer.copy(frequency = RewardFrequency.YEARLY)
        val yr = RewardCycleCalculator.currentCycle(yOffer, d(2026, 8, 20))
        assertEquals(d(2026, 1, 1), yr.cycleStart)
        assertEquals(d(2026, 12, 31), yr.cycleEnd)
        assertEquals("2026", yr.cycleKey)
    }

    @Test
    fun anniversaryMonthly_monthEndClampingWithoutDrift() {
        val offer = RewardOfferEntity(
            id = 3,
            cardId = 1,
            title = "Month-end perk",
            frequency = RewardFrequency.MONTHLY,
            cycleBasis = RewardCycleBasis.ANNIVERSARY,
            anchorDate = d(2025, 1, 31)
        )

        // Cycle 0: Jan 31 .. Feb 27 (next cycle starts Feb 28)
        val c0 = RewardCycleCalculator.currentCycle(offer, d(2025, 2, 10))
        assertEquals(d(2025, 1, 31), c0.cycleStart)
        assertEquals(d(2025, 2, 27), c0.cycleEnd)
        assertEquals("2025-01-31_2025-02-27", c0.cycleKey)

        // Cycle 1: Feb 28 .. Mar 30 (returns to Mar 31 without drifting to 28th!)
        val c1 = RewardCycleCalculator.currentCycle(offer, d(2025, 2, 28))
        assertEquals(d(2025, 2, 28), c1.cycleStart)
        assertEquals(d(2025, 3, 30), c1.cycleEnd)

        // Cycle 2: Mar 31 .. Apr 29
        val c2 = RewardCycleCalculator.currentCycle(offer, d(2025, 3, 31))
        assertEquals(d(2025, 3, 31), c2.cycleStart)
        assertEquals(d(2025, 4, 29), c2.cycleEnd)
    }

    @Test
    fun anniversaryYearly_leapDayPreservesFeb29() {
        val offer = RewardOfferEntity(
            id = 4,
            cardId = 1,
            title = "OTT Annual",
            frequency = RewardFrequency.YEARLY,
            cycleBasis = RewardCycleBasis.ANNIVERSARY,
            anchorDate = d(2024, 2, 29)
        )

        // First cycle: 2024-02-29 .. 2025-02-27
        val c0 = RewardCycleCalculator.currentCycle(offer, d(2024, 12, 1))
        assertEquals(d(2024, 2, 29), c0.cycleStart)
        assertEquals(d(2025, 2, 27), c0.cycleEnd)

        // Fourth cycle starts on 2028-02-29 again!
        val c3 = RewardCycleCalculator.currentCycle(offer, d(2028, 2, 28))
        assertEquals(d(2027, 2, 28), c3.cycleStart)
        assertEquals(d(2028, 2, 28), c3.cycleEnd)

        val c4 = RewardCycleCalculator.currentCycle(offer, d(2028, 2, 29))
        assertEquals(d(2028, 2, 29), c4.cycleStart)
        assertEquals(d(2029, 2, 27), c4.cycleEnd)
    }

    @Test
    fun customIntervalMonths_twoMonthCycle() {
        val offer = RewardOfferEntity(
            id = 5,
            cardId = 1,
            title = "Bi-monthly lounge",
            frequency = RewardFrequency.CUSTOM,
            customIntervalMonths = 2,
            cycleBasis = RewardCycleBasis.ANNIVERSARY,
            anchorDate = d(2026, 1, 15)
        )

        val c0 = RewardCycleCalculator.currentCycle(offer, d(2026, 2, 20))
        assertEquals(d(2026, 1, 15), c0.cycleStart)
        assertEquals(d(2026, 3, 14), c0.cycleEnd)

        val c1 = RewardCycleCalculator.currentCycle(offer, d(2026, 3, 15))
        assertEquals(d(2026, 3, 15), c1.cycleStart)
        assertEquals(d(2026, 5, 14), c1.cycleEnd)
    }

    @Test
    fun statusDerivation_availableExpiringRedeemedMissed() {
        val offer = RewardOfferEntity(
            id = 6,
            cardId = 1,
            title = "Monthly Voucher",
            frequency = RewardFrequency.MONTHLY,
            cycleBasis = RewardCycleBasis.CALENDAR,
            anchorDate = d(2026, 1, 1)
        )

        // April 2026 ends Apr 30.
        // Apr 22 -> 8 days left -> AVAILABLE
        assertEquals(
            RewardOfferStatus.AVAILABLE,
            RewardCycleCalculator.deriveCurrentStatus(offer, d(2026, 4, 22), emptySet())
        )
        // Apr 23 -> 7 days left -> EXPIRING_SOON
        assertEquals(
            RewardOfferStatus.EXPIRING_SOON,
            RewardCycleCalculator.deriveCurrentStatus(offer, d(2026, 4, 23), emptySet())
        )
        // Apr 30 -> 0 days left -> EXPIRING_SOON
        assertEquals(
            RewardOfferStatus.EXPIRING_SOON,
            RewardCycleCalculator.deriveCurrentStatus(offer, d(2026, 4, 30), emptySet())
        )
        // Redeemed for 2026-04 -> REDEEMED
        assertEquals(
            RewardOfferStatus.REDEEMED,
            RewardCycleCalculator.deriveCurrentStatus(offer, d(2026, 4, 30), setOf("2026-04"))
        )
        // Automatically resets on May 1 -> AVAILABLE
        assertEquals(
            RewardOfferStatus.AVAILABLE,
            RewardCycleCalculator.deriveCurrentStatus(offer, d(2026, 5, 1), setOf("2026-04"))
        )
        // Previous cycle (2026-03) unredeemed on Apr 10 -> missed = true
        assertTrue(RewardCycleCalculator.isPreviousCycleMissed(offer, d(2026, 4, 10), emptySet()))
        // Previous cycle redeemed -> missed = false
        assertFalse(RewardCycleCalculator.isPreviousCycleMissed(offer, d(2026, 4, 10), setOf("2026-03")))

        // Explicit past cycle status -> MISSED
        val marchCycle = RewardCycleCalculator.previousCycle(offer, d(2026, 4, 10))
        assertEquals(
            RewardOfferStatus.MISSED,
            RewardCycleCalculator.deriveStatusForCycle(marchCycle, d(2026, 4, 10), isRedeemed = false)
        )
    }

    @Test
    fun asiaKolkataTimezoneBoundary() {
        // 2026-04-10 18:30 UTC == 2026-04-11 00:00 IST
        val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            set(2026, Calendar.APRIL, 10, 18, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }
        assertEquals(d(2026, 4, 11), RewardCycleCalculator.todayEpochDay(utcCal.timeInMillis))

        // 2026-04-10 18:29 UTC == 2026-04-10 23:59 IST
        val utcCalBefore = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            set(2026, Calendar.APRIL, 10, 18, 29, 0)
            set(Calendar.MILLISECOND, 0)
        }
        assertEquals(d(2026, 4, 10), RewardCycleCalculator.todayEpochDay(utcCalBefore.timeInMillis))
    }
}
