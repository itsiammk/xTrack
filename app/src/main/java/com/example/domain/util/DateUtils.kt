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
    private val dayNamesFull = arrayOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")

    @Volatile
    private var overrideZoneId: String? = null

    fun setTimeZoneId(zoneId: String?) {
        overrideZoneId = zoneId?.takeIf { it.isNotBlank() }
    }

    fun appTimeZone(): TimeZone {
        val override = overrideZoneId
        return if (override != null) TimeZone.getTimeZone(override) else TimeZone.getDefault()
    }

    fun appTimeZoneShortLabel(): String {
        val tz = appTimeZone()
        val now = System.currentTimeMillis()
        val offsetMinutes = tz.getOffset(now) / 60_000
        val sign = if (offsetMinutes >= 0) "+" else "-"
        val absMin = kotlin.math.abs(offsetMinutes)
        val hrs = absMin / 60
        val mins = absMin % 60
        val offsetStr = "GMT%s%02d:%02d".format(Locale.US, sign, hrs, mins)
        val name = if (tz.id == "Asia/Kolkata" || tz.id == "Asia/Calcutta") "IST" else tz.id
        return "$name ($offsetStr)"
    }

    fun todayEpochDay(): Long {
        val cal = Calendar.getInstance(appTimeZone())
        return ymdToEpochDay(
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        )
    }

    fun epochDayFromMillis(millis: Long): Long {
        val cal = Calendar.getInstance(appTimeZone()).apply { timeInMillis = millis }
        return ymdToEpochDay(
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        )
    }

    fun epochDayToStartMillis(epochDay: Long): Long = toLocalTriggerMillis(epochDay, "00:00")

    fun hourOfDayMillis(millis: Long = System.currentTimeMillis()): Int {
        val cal = Calendar.getInstance(appTimeZone()).apply { timeInMillis = millis }
        return cal.get(Calendar.HOUR_OF_DAY)
    }

    private val isoDateFmt = ThreadLocal.withInitial { SimpleDateFormat("yyyy-MM-dd", Locale.US) }
    private val weekdayFmt = ThreadLocal.withInitial { SimpleDateFormat("EEEE", Locale.US) }
    private val time24Fmt = ThreadLocal.withInitial { SimpleDateFormat("HH:mm", Locale.US) }
    private val timeMillisFmt = ThreadLocal.withInitial { SimpleDateFormat("h:mm a", Locale.getDefault()) }
    private val dateTimeMillisFmt = ThreadLocal.withInitial { SimpleDateFormat("d MMM, h:mm a", Locale.getDefault()) }

    fun todayIsoDate(): String {
        val tz = appTimeZone()
        val fmt = isoDateFmt.get()!!
        if (fmt.timeZone != tz) fmt.timeZone = tz
        return fmt.format(Date())
    }

    fun currentWeekdayName(): String {
        val tz = appTimeZone()
        val fmt = weekdayFmt.get()!!
        if (fmt.timeZone != tz) fmt.timeZone = tz
        return fmt.format(Date())
    }

    fun currentTime24h(): String {
        val tz = appTimeZone()
        val fmt = time24Fmt.get()!!
        if (fmt.timeZone != tz) fmt.timeZone = tz
        return fmt.format(Date())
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

    /**
     * Advances by [delta] months while preserving the original chosen [anchorDay] (1..31),
     * so a bill set for the 31st hits Feb 28 and returns to Mar 31 instead of drifting.
     */
    fun addMonthsAnchored(epochDay: Long, delta: Int, anchorDay: Int): Long {
        val (y, m, d) = epochDayToYmd(epochDay)
        val preferredDay = if (anchorDay in 1..31) anchorDay else d
        val totalMonths = y * 12 + (m - 1) + delta
        val newY = Math.floorDiv(totalMonths, 12)
        val newM = Math.floorMod(totalMonths, 12) + 1
        val newD = preferredDay.coerceAtMost(daysInMonth(newY, newM))
        return ymdToEpochDay(newY, newM, newD)
    }

    fun addYears(epochDay: Long, delta: Int): Long {
        val (y, m, d) = epochDayToYmd(epochDay)
        val newY = y + delta
        val newD = d.coerceAtMost(daysInMonth(newY, m))
        return ymdToEpochDay(newY, m, newD)
    }

    fun addYearsAnchored(epochDay: Long, delta: Int, anchorDay: Int): Long {
        val (y, m, d) = epochDayToYmd(epochDay)
        val preferredDay = if (anchorDay in 1..31) anchorDay else d
        val newY = y + delta
        val newD = preferredDay.coerceAtMost(daysInMonth(newY, m))
        return ymdToEpochDay(newY, m, newD)
    }

    /** Computes the next occurrence epochDay for a repeating reminder while preserving anchorDay. */
    fun nextReminderEpochDay(epochDay: Long, repeat: String, anchorDay: Int = 0): Long {
        return when (repeat) {
            "DAILY" -> epochDay + 1L
            "WEEKLY" -> epochDay + 7L
            "MONTHLY" -> addMonthsAnchored(epochDay, 1, anchorDay)
            "YEARLY" -> addYearsAnchored(epochDay, 1, anchorDay)
            else -> epochDay
        }
    }

    fun formatOrdinalDay(day: Int): String {
        val suffix = when {
            day in 11..13 -> "th"
            day % 10 == 1 -> "st"
            day % 10 == 2 -> "nd"
            day % 10 == 3 -> "rd"
            else -> "th"
        }
        return "$day$suffix"
    }

    fun dayOfWeekFullName(epochDay: Long): String = dayNamesFull[dayOfWeek(epochDay) - 1]
    fun dayOfWeekShortName(epochDay: Long): String = dayNamesShort[dayOfWeek(epochDay) - 1]

    fun formatIsoDate(epochDay: Long): String {
        val (y, m, d) = epochDayToYmd(epochDay)
        return "%04d-%02d-%02d".format(Locale.US, y, m, d)
    }

    fun parseIsoDate(iso: String?): Long? {
        if (iso.isNullOrBlank()) return null
        val trimmed = iso.trim().substringBefore('T').substringBefore(' ')
        val parts = trimmed.split("-")
        if (parts.size != 3) return null
        val y = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        val d = parts[2].toIntOrNull() ?: return null
        if (m !in 1..12 || d !in 1..daysInMonth(y, m)) return null
        return ymdToEpochDay(y, m, d)
    }

    private val monthLookup = mapOf(
        "jan" to 1, "january" to 1,
        "feb" to 2, "february" to 2,
        "mar" to 3, "march" to 3,
        "apr" to 4, "april" to 4,
        "may" to 5,
        "jun" to 6, "june" to 6,
        "jul" to 7, "july" to 7,
        "aug" to 8, "august" to 8,
        "sep" to 9, "sept" to 9, "september" to 9,
        "oct" to 10, "october" to 10,
        "nov" to 11, "november" to 11,
        "dec" to 12, "december" to 12
    )

    private val dmySlashRegex = Regex("""^(\d{1,2})[/-](\d{1,2})(?:[/-](\d{2,4}))?$""")
    private val dayMonthRegex = Regex(
        """^(\d{1,2})(?:st|nd|rd|th)?\s+(?:of\s+)?([a-z]{3,9})(?:[,\s]+(\d{2,4}))?$""",
        RegexOption.IGNORE_CASE
    )
    private val monthDayRegex = Regex(
        """^([a-z]{3,9})\s+(\d{1,2})(?:st|nd|rd|th)?(?:[,\s]+(\d{2,4}))?$""",
        RegexOption.IGNORE_CASE
    )

    /**
     * Returns the next upcoming occurrence (today or later) of [dayOfMonth] (1..31),
     * clamping to the month's last day when shorter (e.g. 31st -> Feb 28).
     */
    fun nextOccurrenceOfDayOfMonth(dayOfMonth: Int, referenceToday: Long = todayEpochDay()): Long {
        val targetDay = dayOfMonth.coerceIn(1, 31)
        val (refY, refM, _) = epochDayToYmd(referenceToday)
        val thisMonthClamped = targetDay.coerceAtMost(daysInMonth(refY, refM))
        val thisMonthDate = ymdToEpochDay(refY, refM, thisMonthClamped)
        if (thisMonthDate >= referenceToday) return thisMonthDate

        val totalMonths = refY * 12 + (refM - 1) + 1
        val nextY = Math.floorDiv(totalMonths, 12)
        val nextM = Math.floorMod(totalMonths, 12) + 1
        val nextClamped = targetDay.coerceAtMost(daysInMonth(nextY, nextM))
        return ymdToEpochDay(nextY, nextM, nextClamped)
    }

    private val ordinalOnlyRegex = Regex(
        """^(?:on\s+(?:the\s+)?)?(\d{1,2})(?:st|nd|rd|th)(?:\s+(?:of\s+)?(?:every|each)\s+month)?$""",
        RegexOption.IGNORE_CASE
    )

    /**
     * Parses ISO dates (YYYY-MM-DD / YYYY-MM-DDTHH:mm), DD/MM/YYYY, natural English dates
     * such as "5th nov", "5 nov", "nov 5", "15 march 2026", and standalone day-of-month ordinals
     * such as "15th" or "on 15th".
     */
    fun parseFlexibleDate(
        raw: String?,
        referenceToday: Long = todayEpochDay(),
        preferPast: Boolean = false
    ): Long? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.trim().trimEnd('.', ',', ';')
        parseIsoDate(cleaned)?.let { return it }

        val (refY, _, _) = epochDayToYmd(referenceToday)

        fun resolveYear(rawYear: String?, month: Int, day: Int): Long? {
            if (month !in 1..12 || day !in 1..31) return null
            if (!rawYear.isNullOrBlank()) {
                var y = rawYear.toIntOrNull() ?: return null
                if (y < 100) y += 2000
                if (day > daysInMonth(y, month)) return null
                return ymdToEpochDay(y, month, day)
            }
            val clampedDay = day.coerceAtMost(daysInMonth(refY, month))
            val thisYearDay = ymdToEpochDay(refY, month, clampedDay)
            return if (preferPast) {
                if (thisYearDay <= referenceToday) thisYearDay
                else ymdToEpochDay(refY - 1, month, day.coerceAtMost(daysInMonth(refY - 1, month)))
            } else {
                if (thisYearDay >= referenceToday) thisYearDay
                else ymdToEpochDay(refY + 1, month, day.coerceAtMost(daysInMonth(refY + 1, month)))
            }
        }

        dmySlashRegex.matchEntire(cleaned)?.let { m ->
            val d = m.groupValues[1].toIntOrNull() ?: return null
            val mo = m.groupValues[2].toIntOrNull() ?: return null
            val yr = m.groupValues[3].ifBlank { null }
            return resolveYear(yr, mo, d)
        }

        dayMonthRegex.matchEntire(cleaned)?.let { m ->
            val d = m.groupValues[1].toIntOrNull() ?: return null
            val mo = monthLookup[m.groupValues[2].lowercase()] ?: return null
            val yr = m.groupValues[3].ifBlank { null }
            return resolveYear(yr, mo, d)
        }

        monthDayRegex.matchEntire(cleaned)?.let { m ->
            val mo = monthLookup[m.groupValues[1].lowercase()] ?: return null
            val d = m.groupValues[2].toIntOrNull() ?: return null
            val yr = m.groupValues[3].ifBlank { null }
            return resolveYear(yr, mo, d)
        }

        ordinalOnlyRegex.matchEntire(cleaned)?.let { m ->
            val d = m.groupValues[1].toIntOrNull() ?: return null
            if (d in 1..31) {
                return nextOccurrenceOfDayOfMonth(d, referenceToday)
            }
        }

        return null
    }

    /**
     * Normalizes flexible time inputs ("9:30 pm", "21:30", "09:00:00", "7am", "1830", "9.30 pm")
     * into strict 24-hour "HH:mm" format, or returns null if unparseable.
     */
    fun normalizeTimeTo24h(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val s = raw.trim().lowercase()

        // 4-digit compact 24h e.g. "1830" or "0900"
        Regex("""^([01]\d|2[0-3])([0-5]\d)$""").matchEntire(s)?.let { m ->
            return "${m.groupValues[1]}:${m.groupValues[2]}"
        }

        // HH:mm(:ss)? with optional am/pm
        val clockMatch = Regex("""^(\d{1,2})(?:[:.](\d{2}))?(?::\d{2})?\s*(am|pm)?$""").matchEntire(s)
            ?: return null
        var hour = clockMatch.groupValues[1].toIntOrNull() ?: return null
        val minute = clockMatch.groupValues[2].ifBlank { "00" }.toIntOrNull() ?: return null
        val meridiem = clockMatch.groupValues[3]
        if (minute !in 0..59) return null

        if (meridiem.isNotEmpty()) {
            if (hour !in 1..12) return null
            hour = when {
                meridiem == "am" && hour == 12 -> 0
                meridiem == "pm" && hour != 12 -> hour + 12
                else -> hour
            }
        } else {
            if (hour !in 0..23) return null
        }
        return "%02d:%02d".format(Locale.US, hour, minute)
    }

    fun formatTime12h(time24h: String): String {
        val norm = normalizeTimeTo24h(time24h) ?: return time24h
        val parts = norm.split(":")
        val h = parts[0].toIntOrNull() ?: return norm
        val m = parts[1].toIntOrNull() ?: 0
        val suffix = if (h >= 12) "PM" else "AM"
        val h12 = when {
            h == 0 -> 12
            h > 12 -> h - 12
            else -> h
        }
        return "%d:%02d %s".format(Locale.US, h12, m, suffix)
    }

    fun formatHeaderDate(epochDay: Long): String {
        val (_, m, d) = epochDayToYmd(epochDay)
        val dow = dayNamesShort[dayOfWeek(epochDay) - 1]
        return "$dow, $d ${monthNamesShort[m - 1]}"
    }

    fun formatRelativeDay(epochDay: Long, today: Long = todayEpochDay()): String {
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
        val tz = appTimeZone()
        val fmt = timeMillisFmt.get()!!
        if (fmt.timeZone != tz) fmt.timeZone = tz
        return fmt.format(Date(millis))
    }

    fun formatDateTimeMillis(millis: Long): String {
        val tz = appTimeZone()
        val fmt = dateTimeMillisFmt.get()!!
        if (fmt.timeZone != tz) fmt.timeZone = tz
        return fmt.format(Date(millis))
    }

    /** Computes trigger epoch millis in the active app timezone (Device Local or IST) for a given epochDay + HH:mm */
    fun toLocalTriggerMillis(epochDay: Long, timeOfDay: String): Long {
        val (y, m, d) = epochDayToYmd(epochDay)
        val norm = normalizeTimeTo24h(timeOfDay) ?: "09:00"
        val parts = norm.split(":")
        val hour = parts.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 23) ?: 9
        val min = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 59) ?: 0
        val cal = Calendar.getInstance(appTimeZone())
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
