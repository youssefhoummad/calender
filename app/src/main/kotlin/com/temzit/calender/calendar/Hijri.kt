package com.temzit.calender.calendar

import java.time.LocalDate
import java.time.chrono.HijrahDate
import java.time.temporal.ChronoField
import com.temzit.calender.strings.StrKeys
import com.temzit.calender.strings.str

/**
 * Which arithmetic turns a Gregorian day into a Hijri one.
 *
 * [UmmAlQura] is the calendar Saudi Arabia publishes and the one java.time carries: month lengths
 * follow the official table, so it agrees with the printed calendars she is likely to see.
 * [Tabular] is the arithmetic calendar used for conversion when no table is available: a fixed
 * 30-year cycle, so it can differ from Umm al-Qura by a day, sometimes two, at the ends of months.
 * Neither is "the" Hijri calendar, which is why the choice is hers and why the adjustment sits on
 * top of it rather than inside it.
 */
enum class HijriMethod(val label: String) {
    UmmAlQura(str(StrKeys.hijri_method_1)),
    Tabular(str(StrKeys.hijri_method_2)),
}

/** A Hijri day as the arithmetic produces it, before month names. */
data class HijriDay(val year: Int, val month: Int, val day: Int)

object HijriCalc {

    /** The Hijri day for [date] under [method], shifted by [offsetDays] (her adjustment). */
    fun of(date: LocalDate, method: HijriMethod, offsetDays: Int): HijriDay {
        val shifted = date.plusDays(offsetDays.toLong())
        return when (method) {
            HijriMethod.UmmAlQura -> fromUmmAlQura(shifted)
            HijriMethod.Tabular -> fromTabular(shifted)
        }
    }

    private fun fromUmmAlQura(date: LocalDate): HijriDay {
        // `HijrahDate.from` throws outside roughly 1882–2174: a file with a year 0001 event, or a
        // jump far into the future, used to take the whole screen down. Outside the range the
        // tabular arithmetic answers instead, which is defined for every date.
        if (date.year !in 1882..2174) return fromTabular(date)
        val h = HijrahDate.from(date)
        return HijriDay(
            h.get(ChronoField.YEAR),
            h.get(ChronoField.MONTH_OF_YEAR),
            h.get(ChronoField.DAY_OF_MONTH),
        )
    }

    /**
     * The tabular (Kuwaiti) algorithm: the civil Islamic calendar on a 30-year cycle with 11 leap
     * years, no observation and no table. Straight integer arithmetic on the Julian day number.
     */
    private fun fromTabular(date: LocalDate): HijriDay {
        val julianDay = date.toEpochDay() + 2_440_588L
        var l = julianDay - 1_948_440L + 10_632L
        val n = (l - 1) / 10_631L
        l = l - 10_631L * n + 354L
        val j = ((10_985L - l) / 5_316L) * ((50L * l) / 17_719L) +
            (l / 5_670L) * ((43L * l) / 15_238L)
        l = l - ((30L - j) / 15L) * ((17_719L * j) / 50L) -
            (j / 16L) * ((15_238L * j) / 43L) + 29L
        val month = (24L * l) / 709L
        val day = l - (709L * month) / 24L
        val year = 30L * n + j - 30L
        return HijriDay(year.toInt(), month.toInt(), day.toInt())
    }
}
