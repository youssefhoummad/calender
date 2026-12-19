package com.temzit.calender.calendar

import com.temzit.calender.model.CalEvent
import com.temzit.calender.model.Timing
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/**
 * A recurrence rule, parsed from the RRULE body the model already stores ("FREQ=WEEKLY").
 *
 * Only the parts the document names are supported: daily, weekly, monthly, yearly, an interval,
 * and an end either by date (UNTIL) or by count. Anything else in the string is kept verbatim in
 * [extra] rather than dropped, so an imported rule that uses BYDAY is not silently rewritten.
 */
data class RecurrenceRule(
    val freq: Freq,
    val interval: Int = 1,
    val until: LocalDate? = null,
    val count: Int? = null,
    /**
     * The weekdays a rule names (`BYDAY=MO,WE`), and the position form (`BYDAY=-1FR`, the last
     * Friday). These used to be kept in [extra] and never applied, so a rule that says "every
     * Monday and Wednesday" drew one day a week.
     */
    val byDay: List<java.time.DayOfWeek> = emptyList(),
    /** `BYDAY=1FR`: which weekday-of-the-month, 1 for the first, -1 for the last. */
    val byDayPosition: Int = 0,
    /** `BYMONTHDAY=31`: the days of the month a rule names. */
    val byMonthDay: List<Int> = emptyList(),
    /** `BYSETPOS=1,-1`: pick from the period's candidates. */
    val bySetPos: List<Int> = emptyList(),
    /** `WKST`: which day starts a week, for an interval above one. */
    val weekStart: java.time.DayOfWeek = java.time.DayOfWeek.MONDAY,
    val extra: String = "",
) {
    enum class Freq { DAILY, WEEKLY, MONTHLY, YEARLY }

    fun format(): String = buildString {
        append("FREQ=").append(freq.name)
        if (interval > 1) append(";INTERVAL=").append(interval)
        until?.let { append(";UNTIL=").append(it.toString().replace("-", "")) }
        count?.let { append(";COUNT=").append(it) }
        if (byMonthDay.isNotEmpty()) append(";BYMONTHDAY=").append(byMonthDay.joinToString(","))
        if (byDay.isNotEmpty()) {
            append(";BYDAY=")
            append(byDay.joinToString(",") { day ->
                val code = dayCodes.entries.first { it.value == day }.key
                if (byDayPosition != 0) "$byDayPosition$code" else code
            })
        }
        if (bySetPos.isNotEmpty()) append(";BYSETPOS=").append(bySetPos.joinToString(","))
        if (weekStart != java.time.DayOfWeek.MONDAY) {
            append(";WKST=").append(dayCodes.entries.first { it.value == weekStart }.key)
        }
        if (extra.isNotBlank()) append(";").append(extra)
    }

    companion object {
        /** The two-letter day names the format uses. */
        val dayCodes = linkedMapOf(
            "MO" to java.time.DayOfWeek.MONDAY,
            "TU" to java.time.DayOfWeek.TUESDAY,
            "WE" to java.time.DayOfWeek.WEDNESDAY,
            "TH" to java.time.DayOfWeek.THURSDAY,
            "FR" to java.time.DayOfWeek.FRIDAY,
            "SA" to java.time.DayOfWeek.SATURDAY,
            "SU" to java.time.DayOfWeek.SUNDAY,
        )

        fun parse(raw: String?): RecurrenceRule? {
            if (raw.isNullOrBlank()) return null
            val parts = raw.split(";").mapNotNull { part ->
                val i = part.indexOf('=')
                if (i <= 0) null else part.substring(0, i).uppercase() to part.substring(i + 1)
            }.toMap()
            val freq = parts["FREQ"]?.let { name -> Freq.entries.firstOrNull { it.name == name.uppercase() } } ?: return null
            val known = setOf("FREQ", "INTERVAL", "UNTIL", "COUNT", "BYDAY", "BYMONTHDAY", "BYSETPOS", "WKST")
            val extra = raw.split(";").filter { part ->
                val i = part.indexOf('=')
                i <= 0 || part.substring(0, i).uppercase() !in known
            }.joinToString(";")
            val byDayRaw = parts["BYDAY"].orEmpty().split(",").filter { it.isNotBlank() }
            var position = 0
            val days = byDayRaw.mapNotNull { token ->
                val name = token.takeLast(2).uppercase()
                val day = dayCodes[name] ?: return@mapNotNull null
                token.dropLast(2).toIntOrNull()?.let { if (position == 0) position = it }
                day
            }
            return RecurrenceRule(
                freq = freq,
                interval = parts["INTERVAL"]?.toIntOrNull()?.coerceAtLeast(1) ?: 1,
                until = parts["UNTIL"]?.let { parseUntil(it) },
                count = parts["COUNT"]?.toIntOrNull(),
                byDay = days,
                byDayPosition = position,
                byMonthDay = parts["BYMONTHDAY"].orEmpty().split(",").mapNotNull { it.trim().toIntOrNull() },
                bySetPos = parts["BYSETPOS"].orEmpty().split(",").mapNotNull { it.trim().toIntOrNull() },
                weekStart = dayCodes[parts["WKST"].orEmpty().uppercase()] ?: java.time.DayOfWeek.MONDAY,
                extra = extra,
            )
        }

        /**
         * The end of a series, as files actually write it: `20260401`, `20260401T090000` or
         * `20260401T090000Z`. Only the first ten characters used to be read, which no real value
         * matches, so the end of an imported series was dropped and the series ran for ever.
         */
        private fun parseUntil(raw: String): LocalDate? = runCatching {
            val date = raw.substringBefore('T').take(8)
            LocalDate.of(date.substring(0, 4).toInt(), date.substring(4, 6).toInt(), date.substring(6, 8).toInt())
        }.getOrNull()
    }
}

/**
 * One thing that happened to one occurrence of a series, stored so the series itself stays the
 * series. A cancelled occurrence is skipped; an overridden one is replaced by a real event row
 * whose id is [eventId].
 */
data class RecurrenceException(
    val id: String,
    val seriesId: String,
    val occurrenceDate: LocalDate,
    val kind: Kind,
    val eventId: String? = null,
) {
    enum class Kind { CANCELLED, OVERRIDE }
}

/** The three scopes the document asks for when a recurring event is edited or deleted. */
enum class EditScope { THIS_ONLY, THIS_AND_FUTURE, ALL }

/** What a scoped edit or delete has to write to the store. */
data class ScopeWrites(
    val upsertEvents: List<CalEvent> = emptyList(),
    val deleteEventIds: List<String> = emptyList(),
    val upsertExceptions: List<RecurrenceException> = emptyList(),
    val deleteExceptionIds: List<String> = emptyList(),
) {
    val isEmpty: Boolean
        get() = upsertEvents.isEmpty() && deleteEventIds.isEmpty() &&
            upsertExceptions.isEmpty() && deleteExceptionIds.isEmpty()
}

object RecurrenceExpander {

    const val INSTANCE_SEPARATOR = "#"

    fun seriesIdOf(eventId: String): String = eventId.substringBefore(INSTANCE_SEPARATOR)

    fun instanceId(seriesId: String, date: LocalDate): String = "$seriesId$INSTANCE_SEPARATOR$date"

    fun isInstance(eventId: String): Boolean = eventId.contains(INSTANCE_SEPARATOR)

    fun occurrenceDateOf(eventId: String): LocalDate? =
        runCatching { LocalDate.parse(eventId.substringAfter(INSTANCE_SEPARATOR)) }.getOrNull()

    /**
     * The dates a rule produces between [from] and [to], anchored on the series' own start date.
     *
     * Anchoring on the start is what keeps a weekly series on the same weekday after any number of
     * periods, including across a month boundary: the nth occurrence is computed from the anchor,
     * never by adding seven days to the previous occurrence.
     */
    fun dates(rule: RecurrenceRule, anchor: LocalDate, from: LocalDate, to: LocalDate): List<LocalDate> {
        if (to.isBefore(from)) return emptyList()
        val out = mutableListOf<LocalDate>()
        var emitted = 0
        var period = 0L
        // Bounded: a rule with no end and a range far in the future still has to stop somewhere.
        while (period < 20_000) {
            val candidates = periodDates(rule, anchor, period) ?: break
            period++
            if (candidates.isEmpty()) continue
            if (candidates.first().isAfter(to)) break
            for (date in candidates) {
                if (rule.until != null && date.isAfter(rule.until)) return out.sorted()
                emitted++
                if (rule.count != null && emitted > rule.count) return out.sorted()
                if (!date.isBefore(from) && !date.isAfter(to)) out += date
            }
        }
        return out.sorted()
    }

    /**
     * One period's dates, or null when the period cannot exist (a 31st in February, which the
     * standard skips rather than pinning to the 28th as the app used to).
     */
    private fun periodDates(rule: RecurrenceRule, anchor: LocalDate, period: Long): List<LocalDate>? =
        when (rule.freq) {
            RecurrenceRule.Freq.DAILY -> listOf(anchor.plusDays(period * rule.interval))
            RecurrenceRule.Freq.WEEKLY -> {
                val weekStartDate = anchor.with(java.time.temporal.TemporalAdjusters.previousOrSame(rule.weekStart))
                    .plusWeeks(period * rule.interval)
                val days = if (rule.byDay.isEmpty()) listOf(anchor.dayOfWeek) else rule.byDay
                days.map { day ->
                    weekStartDate.with(java.time.temporal.TemporalAdjusters.nextOrSame(day))
                }.filter { !it.isBefore(weekStartDate) }.sorted()
            }
            RecurrenceRule.Freq.MONTHLY -> {
                val month = YearMonth.from(anchor).plusMonths(period * rule.interval)
                val candidates = when {
                    rule.byMonthDay.isNotEmpty() -> rule.byMonthDay.mapNotNull { day ->
                        runCatching { month.atDay(day) }.getOrNull()
                    }
                    rule.byDay.isNotEmpty() -> rule.byDay.flatMap { day ->
                        if (rule.byDayPosition == 0) {
                            (1..month.lengthOfMonth()).mapNotNull { d -> month.atDay(d) }
                                .filter { it.dayOfWeek == day }
                        } else {
                            val all = (1..month.lengthOfMonth()).map { month.atDay(it) }
                                .filter { it.dayOfWeek == day }
                            val picked = if (rule.byDayPosition > 0) {
                                all.getOrNull(rule.byDayPosition - 1)
                            } else {
                                all.getOrNull(all.size + rule.byDayPosition)
                            }
                            listOfNotNull(picked)
                        }
                    }
                    else -> listOfNotNull(runCatching { month.atDay(anchor.dayOfMonth) }.getOrNull())
                }.sorted()
                if (candidates.isEmpty()) emptyList() else applySetPos(rule, candidates)
            }
            RecurrenceRule.Freq.YEARLY -> listOfNotNull(runCatching { anchor.plusYears(period * rule.interval) }.getOrNull())
        }

    private fun applySetPos(rule: RecurrenceRule, candidates: List<LocalDate>): List<LocalDate> {
        if (rule.bySetPos.isEmpty()) return candidates
        return rule.bySetPos.mapNotNull { position ->
            if (position > 0) candidates.getOrNull(position - 1) else candidates.getOrNull(candidates.size + position)
        }.distinct().sorted()
    }

    private fun occurrenceAt(rule: RecurrenceRule, anchor: LocalDate, index: Long): LocalDate? = when (rule.freq) {
        RecurrenceRule.Freq.DAILY -> anchor.plusDays(index * rule.interval)
        RecurrenceRule.Freq.WEEKLY -> anchor.plusWeeks(index * rule.interval)
        RecurrenceRule.Freq.MONTHLY -> anchor.plusMonths(index * rule.interval)
        RecurrenceRule.Freq.YEARLY -> anchor.plusYears(index * rule.interval)
    }

    /**
     * The series as it should appear between two dates: one event per occurrence, with the
     * cancelled occurrences left out and the overridden ones replaced by their own row.
     *
     * Instances carry a derived id (`ev-2#2026-12-24`) and no rule of their own, so they are
     * display-only: tapping one opens the series, and deleting one writes a cancellation.
     */
    fun expand(
        series: CalEvent,
        exceptions: List<RecurrenceException>,
        overrides: Map<String, CalEvent>,
        from: LocalDate,
        to: LocalDate,
    ): List<CalEvent> {
        val rule = RecurrenceRule.parse(series.recurrenceRule) ?: return emptyList()
        val anchor = series.date
        val cancelled = exceptions.filter { it.kind == RecurrenceException.Kind.CANCELLED }.map { it.occurrenceDate }.toSet()
        val replaced = exceptions.filter { it.kind == RecurrenceException.Kind.OVERRIDE }
            .associateBy { it.occurrenceDate }

        return dates(rule, anchor, from, to).mapNotNull { date ->
            when {
                date in cancelled -> null
                else -> {
                    val override = replaced[date]?.let { overrides[it.eventId] }
                    override ?: moveTo(series, date)?.copy(
                        id = instanceId(series.id, date),
                        recurrenceRule = null,
                    )
                }
            }
        }
    }

    /** The same event on another date: same wall time for a timed event, same length for a day. */
    fun moveTo(event: CalEvent, date: LocalDate): CalEvent? {
        val days = ChronoUnit.DAYS.between(event.date, date)
        return when (val timing = event.timing) {
            is Timing.AllDay -> {
                val length = ChronoUnit.DAYS.between(timing.startDate, timing.endDateExclusive)
                event.copy(timing = Timing.AllDay(timing.startDate.plusDays(days), timing.startDate.plusDays(days + length)))
            }
            is Timing.Timed -> {
                val startLocal = EventTimeRules.localTime(event.timeZone, timing.start)
                val endLocal = EventTimeRules.localTime(event.timeZone, timing.end)
                val start = EventTimeRules.at(event.timeZone, date, startLocal.hour, startLocal.minute)
                val endDate = if (event.endDate == event.date) date else date.plusDays(ChronoUnit.DAYS.between(event.date, event.endDate))
                val end = EventTimeRules.at(event.timeZone, endDate, endLocal.hour, endLocal.minute)
                event.copy(timing = Timing.Timed(start, end))
            }
        }
    }

    /** The same series, stopped the day before [date], for a "this and future" edit. */
    fun truncatedBefore(series: CalEvent, date: LocalDate): CalEvent? {
        val rule = RecurrenceRule.parse(series.recurrenceRule) ?: return null
        val until = date.minusDays(1)
        if (until.isBefore(series.date)) return null
        return series.copy(recurrenceRule = rule.copy(until = until, count = null).format())
    }
}

/**
 * The three scopes, as the writes they produce.
 *
 * The rule that matters: only [EditScope.ALL] touches the series row. Editing or deleting one
 * occurrence writes an exception and leaves every other occurrence exactly as it was, and a
 * "this and future" edit stops the old series the day before and starts a new one, so the
 * occurrences already past are never rewritten.
 */
object ScopeEdits {

    fun thisOnly(series: CalEvent, occurrence: LocalDate, edited: CalEvent, instanceId: String): ScopeWrites {
        val override = edited.copy(
            id = instanceId,
            recurrenceRule = null,
            updatedAt = edited.updatedAt,
        )
        return ScopeWrites(
            upsertEvents = listOf(override),
            upsertExceptions = listOf(
                RecurrenceException(
                    id = exceptionId(series.id, occurrence),
                    seriesId = series.id,
                    occurrenceDate = occurrence,
                    kind = RecurrenceException.Kind.OVERRIDE,
                    eventId = instanceId,
                ),
            ),
        )
    }

    fun thisOnlyDelete(series: CalEvent, occurrence: LocalDate, existing: RecurrenceException?): ScopeWrites =
        ScopeWrites(
            deleteEventIds = listOfNotNull(existing?.eventId),
            upsertExceptions = listOf(
                RecurrenceException(
                    id = exceptionId(series.id, occurrence),
                    seriesId = series.id,
                    occurrenceDate = occurrence,
                    kind = RecurrenceException.Kind.CANCELLED,
                ),
            ),
        )

    /**
     * This and future: the old series ends the day before the occurrence, and a new series starts
     * on it with the edit applied. The past is untouched because the old row keeps its own dates.
     */
    fun thisAndFuture(
        series: CalEvent,
        occurrence: LocalDate,
        edited: CalEvent,
        newSeriesId: String,
    ): ScopeWrites {
        val truncated = RecurrenceExpander.truncatedBefore(series, occurrence)
        val tail = edited.copy(
            id = newSeriesId,
            recurrenceRule = RecurrenceRule.parse(series.recurrenceRule)?.format(),
            createdAt = edited.createdAt,
        )
        return ScopeWrites(
            upsertEvents = listOfNotNull(truncated, tail),
            // Exceptions that belonged to the old series and fall on or after the split now belong
            // to the new one, or they would be lost.
            deleteExceptionIds = emptyList(),
        )
    }

    fun thisAndFutureDelete(series: CalEvent, occurrence: LocalDate): ScopeWrites =
        ScopeWrites(upsertEvents = listOfNotNull(RecurrenceExpander.truncatedBefore(series, occurrence)))

    fun all(series: CalEvent, edited: CalEvent): ScopeWrites =
        ScopeWrites(upsertEvents = listOf(edited.copy(id = series.id)))

    /** All events of the series go, including their exceptions and any override rows. */
    fun allDelete(series: CalEvent, exceptions: List<RecurrenceException>): ScopeWrites =
        ScopeWrites(
            deleteEventIds = listOf(series.id) + exceptions.mapNotNull { it.eventId },
            deleteExceptionIds = exceptions.map { it.id },
        )

    fun exceptionId(seriesId: String, date: LocalDate): String = "ex-$seriesId-$date"

    /** The month an occurrence falls in, for the grid. */
    fun monthOf(date: LocalDate): YearMonth = YearMonth.from(date)
}
