package com.example.rewards

import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

enum class RewardOfferStatus {
    AVAILABLE,
    REDEEMED,
    EXPIRING_SOON,
    MISSED
}

data class RewardCycle(
    val cycleStart: Long, // inclusive epochDay
    val cycleEnd: Long,   // inclusive epochDay
    val cycleKey: String
)

/**
 * Pure-Kotlin recurring reward cycle calculator pinned to Asia/Kolkata.
 * Supports CALENDAR and ANNIVERSARY cycle bases, month-end clamping, and leap-year handling.
 * Status is always derived from redemptions and reference date, never persisted.
 */
object RewardCycleCalculator {

    const val EXPIRING_SOON_THRESHOLD_DAYS = 7
    val KOLKATA_TIME_ZONE: TimeZone = TimeZone.getTimeZone("Asia/Kolkata")

    /** Returns today's civil epochDay in [timeZone] (defaults to Asia/Kolkata). */
    fun todayEpochDay(
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = KOLKATA_TIME_ZONE
    ): Long {
        val cal = Calendar.getInstance(timeZone).apply {
            timeInMillis = nowMillis
        }
        return ymdToEpochDay(
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        )
    }

    /** Computes exact trigger epoch millis at [hour]:[minute] in [timeZone] (defaults to Asia/Kolkata) for [epochDay]. */
    fun triggerMillisInKolkata(
        epochDay: Long,
        hour: Int = 9,
        minute: Int = 0,
        timeZone: TimeZone = KOLKATA_TIME_ZONE
    ): Long {
        val (y, m, d) = epochDayToYmd(epochDay)
        val cal = Calendar.getInstance(timeZone).apply {
            set(Calendar.YEAR, y)
            set(Calendar.MONTH, m - 1)
            set(Calendar.DAY_OF_MONTH, d)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    /** Interval in months for a frequency definition. */
    fun intervalMonths(frequency: String, customIntervalMonths: Int?): Int = when (frequency) {
        RewardFrequency.MONTHLY -> 1
        RewardFrequency.QUARTERLY -> 3
        RewardFrequency.HALF_YEARLY -> 6
        RewardFrequency.YEARLY -> 12
        RewardFrequency.CUSTOM -> (customIntervalMonths ?: 1).coerceAtLeast(1)
        else -> 1
    }

    /** Returns the active [RewardCycle] containing [referenceEpochDay]. */
    fun currentCycle(offer: RewardOfferEntity, referenceEpochDay: Long): RewardCycle {
        return cycleForDate(
            frequency = offer.frequency,
            customIntervalMonths = offer.customIntervalMonths,
            cycleBasis = offer.cycleBasis,
            anchorDate = offer.anchorDate,
            referenceEpochDay = referenceEpochDay
        )
    }

    /** Returns the cycle immediately preceding the cycle containing [referenceEpochDay]. */
    fun previousCycle(offer: RewardOfferEntity, referenceEpochDay: Long): RewardCycle {
        val current = currentCycle(offer, referenceEpochDay)
        return cycleForDate(
            frequency = offer.frequency,
            customIntervalMonths = offer.customIntervalMonths,
            cycleBasis = offer.cycleBasis,
            anchorDate = offer.anchorDate,
            referenceEpochDay = current.cycleStart - 1L
        )
    }

    /** Returns the next cycle starting immediately after the current cycle ends. */
    fun nextCycle(offer: RewardOfferEntity, referenceEpochDay: Long): RewardCycle {
        val current = currentCycle(offer, referenceEpochDay)
        return cycleForDate(
            frequency = offer.frequency,
            customIntervalMonths = offer.customIntervalMonths,
            cycleBasis = offer.cycleBasis,
            anchorDate = offer.anchorDate,
            referenceEpochDay = current.cycleEnd + 1L
        )
    }

    /**
     * Computes [RewardCycle] for the given schedule parameters on [referenceEpochDay].
     */
    fun cycleForDate(
        frequency: String,
        customIntervalMonths: Int?,
        cycleBasis: String,
        anchorDate: Long?,
        referenceEpochDay: Long
    ): RewardCycle {
        if (cycleBasis == RewardCycleBasis.CALENDAR && frequency != RewardFrequency.CUSTOM) {
            val (y, m, _) = epochDayToYmd(referenceEpochDay)
            return when (frequency) {
                RewardFrequency.MONTHLY -> {
                    val start = ymdToEpochDay(y, m, 1)
                    val end = ymdToEpochDay(y, m, daysInMonth(y, m))
                    RewardCycle(start, end, "%04d-%02d".format(Locale.US, y, m))
                }
                RewardFrequency.QUARTERLY -> {
                    val qIndex = (m - 1) / 3 // 0..3
                    val startMonth = qIndex * 3 + 1
                    val endMonth = startMonth + 2
                    val start = ymdToEpochDay(y, startMonth, 1)
                    val end = ymdToEpochDay(y, endMonth, daysInMonth(y, endMonth))
                    RewardCycle(start, end, "%04d-Q%d".format(Locale.US, y, qIndex + 1))
                }
                RewardFrequency.HALF_YEARLY -> {
                    val hIndex = if (m <= 6) 0 else 1
                    val startMonth = if (hIndex == 0) 1 else 7
                    val endMonth = if (hIndex == 0) 6 else 12
                    val start = ymdToEpochDay(y, startMonth, 1)
                    val end = ymdToEpochDay(y, endMonth, daysInMonth(y, endMonth))
                    RewardCycle(start, end, "%04d-H%d".format(Locale.US, y, hIndex + 1))
                }
                RewardFrequency.YEARLY -> {
                    val start = ymdToEpochDay(y, 1, 1)
                    val end = ymdToEpochDay(y, 12, 31)
                    RewardCycle(start, end, "%04d".format(Locale.US, y))
                }
                else -> anniversaryCycle(1, anchorDate, referenceEpochDay)
            }
        }

        val months = intervalMonths(frequency, customIntervalMonths)
        return anniversaryCycle(months, anchorDate, referenceEpochDay)
    }

    /**
     * Anniversary (or custom-interval) cycle stepping by [intervalMonths] from [anchorDate]
     * (defaulting to Jan 1 of the reference year if null), preserving the original anchor day
     * with month-end and leap-year clamping (e.g. Jan 31 -> Feb 28/29 -> Mar 31).
     */
    private fun anniversaryCycle(
        intervalMonths: Int,
        anchorDate: Long?,
        referenceEpochDay: Long
    ): RewardCycle {
        val step = intervalMonths.coerceAtLeast(1)
        val (refY, refM, _) = epochDayToYmd(referenceEpochDay)
        val effectiveAnchor = anchorDate ?: ymdToEpochDay(refY, 1, 1)
        val (ay, am, ad) = epochDayToYmd(effectiveAnchor)

        fun startForStep(k: Int): Long = addMonthsPreservingDay(ay, am, ad, k * step)

        val diffMonths = (refY - ay) * 12 + (refM - am)
        var k = Math.floorDiv(diffMonths, step)

        // Refine step index around boundary days within a month
        while (startForStep(k + 1) <= referenceEpochDay) {
            k++
        }
        while (startForStep(k) > referenceEpochDay) {
            k--
        }

        val start = startForStep(k)
        val end = startForStep(k + 1) - 1L
        val key = "${formatIsoDate(start)}_${formatIsoDate(end)}"
        return RewardCycle(start, end, key)
    }

    /**
     * Derives the status of a specific [cycle] relative to [todayEpochDay].
     * - REDEEMED if redeemed
     * - MISSED if cycle already ended unredeemed
     * - EXPIRING_SOON if 7 days or fewer remain
     * - AVAILABLE otherwise
     */
    fun deriveStatusForCycle(
        cycle: RewardCycle,
        todayEpochDay: Long,
        isRedeemed: Boolean
    ): RewardOfferStatus {
        if (isRedeemed) return RewardOfferStatus.REDEEMED
        val daysLeft = cycle.cycleEnd - todayEpochDay
        return when {
            daysLeft < 0L -> RewardOfferStatus.MISSED
            daysLeft <= EXPIRING_SOON_THRESHOLD_DAYS.toLong() -> RewardOfferStatus.EXPIRING_SOON
            else -> RewardOfferStatus.AVAILABLE
        }
    }

    /** Derives the current-cycle status for [offer] on [todayEpochDay]. */
    fun deriveCurrentStatus(
        offer: RewardOfferEntity,
        todayEpochDay: Long,
        redeemedCycleKeys: Set<String>
    ): RewardOfferStatus {
        val current = currentCycle(offer, todayEpochDay)
        return deriveStatusForCycle(current, todayEpochDay, current.cycleKey in redeemedCycleKeys)
    }

    /** Days remaining in [cycle] on [todayEpochDay] (0 means ends today). */
    fun daysLeft(cycle: RewardCycle, todayEpochDay: Long): Int =
        (cycle.cycleEnd - todayEpochDay).toInt()

    /**
     * Returns true if the offer's immediately previous cycle ended unredeemed.
     * Respects [RewardOfferEntity.anchorDate]: cycles that ended before [anchorDate] are not counted as missed.
     */
    fun isPreviousCycleMissed(
        offer: RewardOfferEntity,
        todayEpochDay: Long,
        redeemedCycleKeys: Set<String>
    ): Boolean {
        if (!offer.isActive) return false
        val prev = previousCycle(offer, todayEpochDay)
        if (prev.cycleEnd >= todayEpochDay) return false
        val eligibleFrom = offer.anchorDate ?: offer.createdAtEpochDay
        if (eligibleFrom != null && prev.cycleEnd < eligibleFrom) return false
        return prev.cycleKey !in redeemedCycleKeys
    }

    /**
     * Lists all ended cycles of [offer] within the calendar year of [todayEpochDay]
     * that were eligible (respecting [anchorDate] / [createdAtEpochDay]) and not redeemed.
     */
    fun missedCyclesInYear(
        offer: RewardOfferEntity,
        todayEpochDay: Long,
        redeemedCycleKeys: Set<String>
    ): List<RewardCycle> {
        if (!offer.isActive) return emptyList()
        val (year, _, _) = epochDayToYmd(todayEpochDay)
        val yearStart = ymdToEpochDay(year, 1, 1)
        val yearEnd = ymdToEpochDay(year, 12, 31)
        val eligibleFrom = offer.anchorDate ?: offer.createdAtEpochDay
        val missed = mutableListOf<RewardCycle>()

        var cursor = previousCycle(offer, todayEpochDay)
        val maxIterations = (yearEnd - yearStart + 2L).toInt().coerceAtLeast(400)
        var guard = 0
        while (cursor.cycleEnd >= yearStart && guard < maxIterations) {
            if (cursor.cycleEnd < todayEpochDay &&
                (eligibleFrom == null || cursor.cycleEnd >= eligibleFrom) &&
                cursor.cycleKey !in redeemedCycleKeys
            ) {
                missed.add(cursor)
            }
            val nextPrev = cycleForDate(
                frequency = offer.frequency,
                customIntervalMonths = offer.customIntervalMonths,
                cycleBasis = offer.cycleBasis,
                anchorDate = offer.anchorDate,
                referenceEpochDay = cursor.cycleStart - 1L
            )
            if (nextPrev.cycleStart >= cursor.cycleStart) break
            cursor = nextPrev
            guard++
        }
        return missed
    }

    // --- Pure civil date utilities (Howard Hinnant algorithm, API-independent) ---

    fun isLeapYear(year: Int): Boolean =
        (year % 4 == 0 && year % 100 != 0) || (year % 400 == 0)

    fun daysInMonth(year: Int, month: Int): Int = when (month) {
        1, 3, 5, 7, 8, 10, 12 -> 31
        4, 6, 9, 11 -> 30
        2 -> if (isLeapYear(year)) 29 else 28
        else -> 30
    }

    fun ymdToEpochDay(year: Int, month: Int, day: Int): Long {
        val y = (year - if (month <= 2) 1 else 0).toLong()
        val era = (if (y >= 0) y else y - 399) / 400
        val yoe = y - era * 400
        val m = month.toLong()
        val doy = (153 * (m + (if (m > 2) -3 else 9)) + 2) / 5 + day - 1
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era * 146097 + doe - 719468
    }

    fun epochDayToYmd(epochDay: Long): Triple<Int, Int, Int> {
        val z = epochDay + 719468
        val era = (if (z >= 0) z else z - 146096) / 146097
        val doe = z - era * 146097
        val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
        val y = yoe + era * 400
        val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
        val mp = (5 * doy + 2) / 153
        val d = doy - (153 * mp + 2) / 5 + 1
        val m = mp + (if (mp < 10) 3 else -9)
        val year = (y + (if (m <= 2) 1 else 0)).toInt()
        return Triple(year, m.toInt(), d.toInt())
    }

    fun addMonthsPreservingDay(year: Int, month: Int, anchorDay: Int, deltaMonths: Int): Long {
        val totalMonths = year * 12 + (month - 1) + deltaMonths
        val newY = Math.floorDiv(totalMonths, 12)
        val newM = Math.floorMod(totalMonths, 12) + 1
        val newD = anchorDay.coerceIn(1, daysInMonth(newY, newM))
        return ymdToEpochDay(newY, newM, newD)
    }

    fun formatIsoDate(epochDay: Long): String {
        val (y, m, d) = epochDayToYmd(epochDay)
        return "%04d-%02d-%02d".format(Locale.US, y, m, d)
    }
}
