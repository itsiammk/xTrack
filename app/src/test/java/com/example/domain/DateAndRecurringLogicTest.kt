package com.example.domain

import com.example.data.local.RecurringFrequency
import com.example.data.local.ReminderRepeat
import com.example.domain.util.DateUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DateAndRecurringLogicTest {

    private fun d(y: Int, m: Int, day: Int): Long = DateUtils.ymdToEpochDay(y, m, day)

    @Test
    fun dateUtils_monthAndWeekBoundsWithLeapYear() {
        val febMid = d(2024, 2, 14) // Wednesday
        assertEquals(d(2024, 2, 1), DateUtils.startOfMonth(febMid))
        assertEquals(d(2024, 2, 29), DateUtils.endOfMonth(febMid))
        assertEquals(d(2024, 2, 12), DateUtils.startOfWeek(febMid)) // Monday
        assertEquals(d(2024, 2, 18), DateUtils.endOfWeek(febMid)) // Sunday

        assertEquals(d(2025, 2, 28), DateUtils.endOfMonth(d(2025, 2, 10)))
    }

    @Test
    fun reminderRecurrence_preservesAnchorDayAcrossShortMonths() {
        val jan31 = d(2025, 1, 31)
        val feb28 = DateUtils.nextReminderEpochDay(jan31, ReminderRepeat.MONTHLY, anchorDay = 31)
        assertEquals(d(2025, 2, 28), feb28)

        // Returns to 31st in March instead of drifting to 28th
        val mar31 = DateUtils.nextReminderEpochDay(feb28, ReminderRepeat.MONTHLY, anchorDay = 31)
        assertEquals(d(2025, 3, 31), mar31)

        // Yearly leap-day anchor returns to Feb 29 on leap years
        val nextYear = DateUtils.nextReminderEpochDay(d(2024, 2, 29), ReminderRepeat.YEARLY, anchorDay = 29)
        assertEquals(d(2025, 2, 28), nextYear)
    }

    @Test
    fun recurringRule_computesNextDueAcrossMultipleMissedPeriods() {
        var due = d(2026, 1, 15)
        val today = d(2026, 4, 20)
        val dueDates = mutableListOf<Long>()
        var steps = 0

        while (due <= today && steps < 24) {
            dueDates.add(due)
            due = CommandExecutor.computeNextRecurringDate(due, RecurringFrequency.MONTHLY)
            steps++
        }

        // Jan 15, Feb 15, Mar 15, Apr 15 caught up; next scheduled due is May 15
        assertEquals(
            listOf(d(2026, 1, 15), d(2026, 2, 15), d(2026, 3, 15), d(2026, 4, 15)),
            dueDates
        )
        assertEquals(d(2026, 5, 15), due)
    }

    @Test
    fun normalizeTimeAndFlexibleDates() {
        assertEquals("21:30", DateUtils.normalizeTimeTo24h("9:30 pm"))
        assertEquals("00:05", DateUtils.normalizeTimeTo24h("12:05 am"))
        assertEquals("18:30", DateUtils.normalizeTimeTo24h("1830"))
        assertNull(DateUtils.normalizeTimeTo24h("25:99"))

        val ref = d(2026, 4, 10)
        assertEquals(d(2026, 11, 5), DateUtils.parseFlexibleDate("5th nov", referenceToday = ref))
        assertEquals(d(2026, 4, 15), DateUtils.parseFlexibleDate("15/04/2026", referenceToday = ref))
        // Past-looking ordinal wraps to next month when day already passed
        assertEquals(d(2026, 5, 5), DateUtils.nextOccurrenceOfDayOfMonth(5, referenceToday = ref))
    }
}
