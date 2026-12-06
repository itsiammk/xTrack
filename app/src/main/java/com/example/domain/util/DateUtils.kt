package com.example.domain.util

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Timezone-aware, API 24+ epoch-day and calendar utilities.
 */
object DateUtils {
    private val monthNamesShort = arrayOf(
        "Jan", "Feb", "Mar", "Apr", "May", "Jun",
        "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
    )
    private val monthNamesFull = arrayOf(
        "January", "February", "March", "April", "May", "June",
        "July", "August", "September", "October", "November", "December"
    )
    private val dayNamesShort = arrayOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

    fun todayEpochDay(): Long {
        val cal = Calendar.getInstance(TimeZone.getDefault())
        return ymdToEpochDay(
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        )
    }

    /** Howard Hinnant's civil-to-days algorithm (days since 1970-01-01). */
    fun ymdToEpochDay(year: Int, month: Int, day: Int): Long {
        val y = (year - if (month <= 2) 1 else 0).toLong()
        val era = (if (y >= 0) y else y - 399) / 400
        val yoe = y - era * 400
        val m = month.toLong()
        val doy = (153 * (m + (if (m > 2) -3 else 9)) + 2) / 5 + day - 1
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era * 146097 + doe - 719468
    }

    /** Returns Triple(year, month 1..12, day 1..31). */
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

    /** 1 = Monday .. 7 = Sunday */
    fun dayOfWeek(epochDay: Long): Int {
        val mod = ((epochDay + 3) % 7 + 7) % 7
        return mod.toInt() + 1
    }

    fun daysInMonth(year: Int, month: Int): Int {
        return when (month) {
            1, 3, 5, 7, 8, 10, 12 -> 31
            4, 6, 9, 11 -> 30
            2 -> if ((year % 4 == 0 && year % 100 != 0) || year % 400 == 0) 29 else 28
            else -> 30
        }
    }

    fun startOfWeek(epochDay: Long): Long = epochDay - (dayOfWeek(epochDay) - 1)
    fun endOfWeek(epochDay: Long): Long = startOfWeek(epochDay) + 6

    fun startOfMonth(epochDay: Long): Long {
        val (y, m, _) = epochDayToYmd(epochDay)
        return ymdToEpochDay(y, m, 1)
    }

    fun endOfMonth(epochDay: Long): Long {
        val (y, m, _) = epochDayToYmd(epochDay)
        return ymdToEpochDay(y, m, daysInMonth(y, m))
    }

    fun startOfYear(epochDay: Long): Long {
        val (y, _, _) = epochDayToYmd(epochDay)
        return ymdToEpochDay(y, 1, 1)
    }

    fun endOfYear(epochDay: Long): Long {
        val (y, _, _) = epochDayToYmd(epochDay)
        return ymdToEpochDay(y, 12, 31)
    }

    fun addMonths(epochDay: Long, delta: Int): Long {
        val (y, m, d) = epochDayToYmd(epochDay)
        val totalMonths = y * 12 + (m - 1) + delta
        val newY = Math.floorDiv(totalMonths, 12)
        val newM = Math.floorMod(totalMonths, 12) + 1
        val newD = d.coerceAtMost(daysInMonth(newY, newM))
        return ymdToEpochDay(newY, newM, newD)
    }

    fun addYears(epochDay: Long, delta: Int): Long {
        val (y, m, d) = epochDayToYmd(epochDay)
        val newY = y + delta
        val newD = d.coerceAtMost(daysInMonth(newY, m))
        return ymdToEpochDay(newY, m, newD)
    }

    fun formatIsoDate(epochDay: Long): String {
        val (y, m, d) = epochDayToYmd(epochDay)
        return "%04d-%02d-%02d".format(Locale.US, y, m, d)
    }

    fun parseIsoDate(iso: String?): Long? {
        if (iso.isNullOrBlank()) return null
        val parts = iso.trim().split("-")
        if (parts.size != 3) return null
        val y = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        val d = parts[2].toIntOrNull() ?: return null
        if (m !in 1..12 || d !in 1..daysInMonth(y, m)) return null
        return ymdToEpochDay(y, m, d)
    }

    fun formatHeaderDate(epochDay: Long): String {
        val (_, m, d) = epochDayToYmd(epochDay)
        val dow = dayNamesShort[dayOfWeek(epochDay) - 1]
        return "$dow, $d ${monthNamesShort[m - 1]}"
    }

    fun formatRelativeDay(epochDay: Long): String {
        val today = todayEpochDay()
        return when (epochDay) {
            today -> "Today"
            today - 1 -> "Yesterday"
            today + 1 -> "Tomorrow"
            else -> {
                val (y, m, d) = epochDayToYmd(epochDay)
                val (ty, _, _) = epochDayToYmd(today)
                if (y == ty) "$d ${monthNamesShort[m - 1]}" else "$d ${monthNamesShort[m - 1]} $y"
            }
        }
    }

    fun formatMonthYear(epochDay: Long): String {
        val (y, m, _) = epochDayToYmd(epochDay)
        return "${monthNamesFull[m - 1]} $y"
    }

    fun formatMonthKey(epochDay: Long): String {
        val (y, m, _) = epochDayToYmd(epochDay)
        return "%04d-%02d".format(Locale.US, y, m)
    }

    fun formatShortDate(epochDay: Long): String {
        val (y, m, d) = epochDayToYmd(epochDay)
        return "$d ${monthNamesShort[m - 1]} $y"
    }

    fun formatTimeMillis(millis: Long): String {
        val fmt = SimpleDateFormat("h:mm a", Locale.getDefault())
        return fmt.format(Date(millis))
    }

    fun formatDateTimeMillis(millis: Long): String {
        val fmt = SimpleDateFormat("d MMM, h:mm a", Locale.getDefault())
        return fmt.format(Date(millis))
    }

    /** Computes trigger epoch millis in device local timezone for a given epochDay + HH:mm */
    fun toLocalTriggerMillis(epochDay: Long, timeOfDay: String): Long {
        val (y, m, d) = epochDayToYmd(epochDay)
        val parts = timeOfDay.split(":")
        val hour = parts.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 23) ?: 9
        val min = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 59) ?: 0
        val cal = Calendar.getInstance(TimeZone.getDefault())
        cal.set(Calendar.YEAR, y)
        cal.set(Calendar.MONTH, m - 1)
        cal.set(Calendar.DAY_OF_MONTH, d)
        cal.set(Calendar.HOUR_OF_DAY, hour)
        cal.set(Calendar.MINUTE, min)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    /** Excel serial date (days since 1899-12-30). */
    fun toExcelSerialDate(epochDay: Long): Int = (epochDay + 25569L).toInt()
}
