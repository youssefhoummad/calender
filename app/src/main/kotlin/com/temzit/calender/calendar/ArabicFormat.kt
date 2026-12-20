package com.temzit.calender.calendar

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.chrono.HijrahDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoField
import java.util.Locale

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.temzit.calender.strings.StrKeys
import com.temzit.calender.strings.Strings
import com.temzit.calender.strings.str

/**
 * Every Arabic date string the calendar needs, in one place, so the three screens and every
 * later screen render dates identically.
 *
 * Gregorian month names are the standard Arabic set. The Moroccan set (ماي، يوليوز، غشت،
 * شتنبر، نونبر، دجنبر) is a drop-in replacement for the list below if the owner prefers it.
 */
/**
 * How numbers are written, and which Hijri day the app believes it is. Both are settings, and both
 * are read through this one object by every date and number string in the app, so switching one
 * cannot leave a screen on the old shape: the strings are rebuilt from these values.
 */
object Display {
    /** Shifts every Hijri date: +1 shows the Hijri day one later than the computed one. */
    var hijriOffsetDays by mutableStateOf(0)
        private set

    /** 24 hour clock when true, 12 with ص/م when false. */
    var clock24 by mutableStateOf(true)
        private set

    /** Which arithmetic the Hijri date comes from. Her choice, in the Hijri settings. */
    var hijriMethod by mutableStateOf(HijriMethod.UmmAlQura)
        private set

    fun apply(hijriOffset: Int, use24Hour: Boolean, method: HijriMethod = hijriMethod) {
        hijriOffsetDays = hijriOffset
        clock24 = use24Hour
        hijriMethod = method
    }

    /**
     * Numbers are Latin everywhere. Her instruction: «الأرقام المشرقية ممنوعة».
     *
     * This is the boundary, not a pass-through: whatever reaches it leaves with Latin digits, so a
     * label that arrived from a system API, a locale-aware formatter or an old stored string cannot
     * put an Arabic-Indic digit on screen. Constants never pass through here, which is why NU14
     * also scans the sources for the block itself.
     */
    fun digits(text: String): String {
        var out: StringBuilder? = null
        text.forEachIndexed { index, c ->
            if (c in '\u0660'..'\u0669') {
                if (out == null) out = StringBuilder(text)
                out!!.setCharAt(index, '0' + (c - '\u0660'))
            }
        }
        return out?.toString() ?: text
    }
}

object ArabicFormat {

    // The names themselves live in res/values/strings.xml as string-arrays, read through the same
    // table every other word in the app comes from: they are getters, not stored lists, so the
    // words are whatever the installed resources say.
    val gregorianMonths: List<String> get() = Strings.array(StrKeys.months_gregorian)

    val hijriMonths: List<String> get() = Strings.array(StrKeys.months_hijri)

    /** Index 0 = Monday ... 6 = Sunday, matching DayOfWeek.value - 1. */
    val weekdayFull: List<String> get() = Strings.array(StrKeys.weekdays_full)
    val weekdayShort: List<String> get() = Strings.array(StrKeys.weekdays_short)

    /** Every number this object prints goes through here. Latin digits, always. */
    fun n(value: Int): String = Display.digits(value.toString())

    fun weekdayName(day: DayOfWeek, short: Boolean = false): String =
        (if (short) weekdayShort else weekdayFull)[day.value - 1]

    fun gregorianMonthName(month: Int): String = gregorianMonths[month - 1]

    fun gregorianMonth(ym: YearMonth): String = "${gregorianMonths[ym.monthValue - 1]} ${n(ym.year)}"

    /**
     * The title of a range of days, for the week grid: one month when the whole week is inside
     * it, both months when it straddles the end of one. Derived from the days on screen, so the
     * title can never describe a month the grid is not showing.
     */
    fun monthRange(days: List<LocalDate>): String {
        if (days.isEmpty()) return ""
        val first = YearMonth.from(days.first())
        val last = YearMonth.from(days.last())
        return if (first == last) {
            gregorianMonth(first)
        } else {
            "${gregorianMonths[first.monthValue - 1]} ${n(first.year)} – ${gregorianMonths[last.monthValue - 1]} ${n(last.year)}"
        }
    }

    fun gregorianFull(date: LocalDate): String = str(
        StrKeys.date_full,
        weekdayName(date.dayOfWeek),
        n(date.dayOfMonth),
        gregorianMonths[date.monthValue - 1],
        n(date.year),
    )

    fun gregorianMedium(date: LocalDate): String =
        "${n(date.dayOfMonth)} ${gregorianMonths[date.monthValue - 1]} ${n(date.year)}"

    fun hijri(date: LocalDate): HijriDate {
        val day = HijriCalc.of(date, Display.hijriMethod, Display.hijriOffsetDays)
        return HijriDate(day.year, day.month, day.day)
    }

    /** "8 رجب 1448" or "8 رجب". */
    fun hijriFull(date: LocalDate, withYear: Boolean = true): String {
        val h = hijri(date)
        return if (withYear) "${n(h.day)} ${h.monthName} ${n(h.year)}" else "${n(h.day)} ${h.monthName}"
    }

    /** Hijri range the Gregorian month overlaps, e.g. "جمادى الآخرة – رجب 1448". */
    fun hijriMonthRange(ym: YearMonth): String {
        val first = hijri(ym.atDay(1))
        val last = hijri(ym.atEndOfMonth())
        return if (first.month == last.month && first.year == last.year) {
            "${first.monthName} ${n(first.year)}"
        } else if (first.year == last.year) {
            "${first.monthName} – ${last.monthName} ${n(last.year)}"
        } else {
            "${first.monthName} ${n(first.year)} – ${last.monthName} ${n(last.year)}"
        }
    }

    /** Always 24 hour, for the parts a picker splits on. Never carries a meridiem. */
    fun time24(hour: Int, minute: Int): String =
        Display.digits(String.format(Locale.US, "%02d:%02d", hour, minute))

    fun hour12(hour: Int): Int {
        val h = hour % 12
        return if (h == 0) 12 else h
    }

    /** «ص» before noon, «م» after it. */
    fun meridiem(hour: Int): String = if (hour % 24 < 12) str(StrKeys.meridiem_am) else str(StrKeys.meridiem_pm)

    /** A clock time, in whichever of the two clocks the owner chose. */
    fun time(hour: Int, minute: Int): String =
        if (Display.clock24) {
            time24(hour, minute)
        } else {
            Display.digits(String.format(Locale.US, "%d:%02d", hour12(hour), minute)) + "\u00A0" + meridiem(hour)
        }

    /**
     * A run of pure digits and colons reverses against an Arabic paragraph, so it is laid out
     * LTR. A 12 hour time carries «ص» or «م», which is a letter and needs the paragraph's own
     * direction, or the meridiem lands on the wrong side of the digits.
     */
    fun timeRunsLtr(): Boolean = Display.clock24

    /** The label on a column of hours: «14» or «2 م». */
    fun hourLabel(hour: Int): String =
        if (Display.clock24) {
            Display.digits(String.format(Locale.US, "%02d", hour))
        } else {
            Display.digits(hour12(hour).toString()) + "\u00A0" + meridiem(hour)
        }

    /**
     * A counted noun in Arabic: one, two, three to ten, and eleven and above each take a
     * different form. Getting this wrong is the most visible kind of wrong in an Arabic app.
     */
    fun counted(count: Int, one: String, two: String, few: String, many: String): String = when {
        count == 1 -> one
        count == 2 -> two
        count in 3..10 -> "${n(count)} $few"
        else -> "${n(count)} $many"
    }

    fun eventsCount(n: Int): String =
        if (n == 0) str(StrKeys.no_events)
        else counted(n, str(StrKeys.ev_one), str(StrKeys.ev_two), str(StrKeys.ev_few), str(StrKeys.ev_many))

    fun calendarsCount(n: Int): String =
        if (n == 0) str(StrKeys.no_calendars)
        else counted(n, str(StrKeys.cal_one), str(StrKeys.cal_two), str(StrKeys.cal_few), str(StrKeys.cal_many))

    fun remindersCount(n: Int): String =
        counted(n, str(StrKeys.rem_one), str(StrKeys.rem_two), str(StrKeys.rem_few), str(StrKeys.rem_many))

    fun minutesCount(n: Int): String =
        counted(n, str(StrKeys.min_one), str(StrKeys.min_two), str(StrKeys.min_few), str(StrKeys.min_many))

    fun hoursCount(n: Int): String =
        counted(n, str(StrKeys.hour_one), str(StrKeys.hour_two), str(StrKeys.hour_few), str(StrKeys.hour_many))

    fun daysCount(n: Int): String =
        counted(n, str(StrKeys.day_one), str(StrKeys.day_two), str(StrKeys.day_few), str(StrKeys.day_many))

    /** How long an event lasts, for the chip on the details card: «45 دقيقة»، «ساعتان». */
    fun durationLabel(minutes: Int): String {
        val h = minutes / 60
        val m = minutes % 60
        return when {
            minutes <= 0 -> minutesCount(0)
            h == 0 -> minutesCount(m)
            m == 0 -> hoursCount(h)
            else -> str(StrKeys.duration_pair, hoursCount(h), minutesCount(m))
        }
    }

    /** A reminder lead time: «قبل 10 دقائق»، «قبل ساعة»، «قبل يوم». */
    fun reminderLabel(minutes: Int): String = when {
        minutes < 0 -> str(StrKeys.no_reminder)
        minutes == 0 -> str(StrKeys.at_start)
        minutes % 1440 == 0 -> str(StrKeys.before_lead, daysCount(minutes / 1440))
        minutes % 60 == 0 -> str(StrKeys.before_lead, hoursCount(minutes / 60))
        else -> str(StrKeys.before_lead, minutesCount(minutes))
    }

    fun isoDate(date: LocalDate): String = date.format(DateTimeFormatter.ISO_LOCAL_DATE)
}

data class HijriDate(val year: Int, val month: Int, val day: Int) {
    val monthName: String get() = ArabicFormat.hijriMonths[month - 1]
}
