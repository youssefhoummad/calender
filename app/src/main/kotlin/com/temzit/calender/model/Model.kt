package com.temzit.calender.model

import com.temzit.calender.calendar.ArabicFormat

import com.temzit.calender.calendar.EventTimeRules
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import com.temzit.calender.strings.StrKeys
import com.temzit.calender.strings.str

/** A calendar the events are filed under. Colour is the calendar's own colour. */
data class CalendarAccount(
    val id: String,
    val name: String,
    val colorArgb: Long,
    /** The account the calendar belongs to. A name alone is ambiguous when two accounts share it. */
    val account: String = "",
) {
    /**
     * What every screen shows: the calendar and whose it is, with the provider's resource keys
     * translated here rather than trusted upstream. A store that forgets to map cannot put
     * «calendar_displayname_local» in front of her.
     */
    val displayName: String
        get() {
            val shown = com.temzit.calender.data.CalendarNames.humanise(name)
            val owner = com.temzit.calender.data.CalendarNames.humanise(account)
            return when {
                owner.isBlank() || owner == shown -> shown
                else -> "$shown · $owner"
            }
        }
}

/**
 * Event timing. The two cases are deliberately separate types: an all-day event cannot
 * accidentally carry a time, and a timed event cannot exist without a zone.
 */
sealed interface Timing {
    /** Dates only: no time, no offset, no zone. endDateExclusive for a one-day event is start + 1 day. */
    data class AllDay(val startDate: LocalDate, val endDateExclusive: LocalDate) : Timing

    /** Instants in UTC plus the zone stored on the event. */
    data class Timed(val start: Instant, val end: Instant) : Timing
}

/**
 * The event, with the owner's field list.
 *
 * Her fields: IsAllDay, TimeZone, CalendarID, Location, Color, RecurrenceRule, ReminderList,
 * CreatedAt, UpdatedAt.
 * Needed by the three screens and flagged in the report, not silently invented:
 * id, title, the timing itself, notes.
 */
data class CalEvent(
    val id: String,
    val title: String,
    val timing: Timing,
    val timeZone: ZoneId,
    val calendarId: String,
    val location: String = "",
    val colorArgb: Long,
    val recurrenceRule: String? = null,
    val reminderMinutes: List<Int> = emptyList(),
    val notes: String = "",
    val createdAt: Instant,
    val updatedAt: Instant,
) {
    val isAllDay: Boolean get() = timing is Timing.AllDay

    /**
     * The colour this event is drawn in: its calendar's colour, and its own only when the calendar
     * it names is gone.
     *
     * The calendar is the colour's owner - the editor takes the colour from the calendar it writes
     * into, and recolouring a calendar recolours its events - so a row that still carries an older
     * colour is a row from before that rule held, not a second opinion. Reading the calendar first
     * is what makes the day dot, the card's bar, the time block and the details strip agree with
     * the sheet, which always showed the calendar's colour.
     */
    fun colorIn(calendars: List<CalendarAccount>): Long =
        calendars.firstOrNull { it.id == calendarId }?.colorArgb ?: colorArgb

    /** The date this event is filed under: the date in the event's own zone. */
    val date: LocalDate
        get() = when (timing) {
            is Timing.AllDay -> timing.startDate
            is Timing.Timed -> EventTimeRules.dateOf(timeZone, timing.start)
        }

    val endDate: LocalDate
        get() = when (timing) {
            is Timing.AllDay -> timing.endDateExclusive.minusDays(1)
            is Timing.Timed -> EventTimeRules.dateOf(timeZone, timing.end)
        }

    val startTime: LocalTime?
        get() = (timing as? Timing.Timed)?.let { EventTimeRules.localTime(timeZone, it.start) }

    val endTime: LocalTime?
        get() = (timing as? Timing.Timed)?.let { EventTimeRules.localTime(timeZone, it.end) }

    /** All-day events sort first, then by start instant. */
    val sortKey: Long
        get() = when (timing) {
            is Timing.AllDay -> Long.MIN_VALUE
            is Timing.Timed -> timing.start.epochSecond
        }

    fun spansDays(): Boolean = date != endDate
}

/** What the create/edit screen collects. Converted to a CalEvent by TaqwimState.save. */
data class EventDraft(
    val title: String = "",
    val location: String = "",
    val notes: String = "",
    val isAllDay: Boolean = false,
    val date: LocalDate,
    val allDayEndDate: LocalDate? = null,
    val startHour: Int = 9,
    val startMinute: Int = 0,
    val endHour: Int = 10,
    val endMinute: Int = 0,
    val calendarId: String,
    val colorArgb: Long? = null,
    val reminderMinutes: List<Int> = emptyList(),
    val recurrenceRule: String? = null,
) {
    val startLabel: String get() = com.temzit.calender.calendar.ArabicFormat.time(startHour, startMinute)
    val endLabel: String get() = com.temzit.calender.calendar.ArabicFormat.time(endHour, endMinute)

    /** The event's own length in minutes, when the two times make one. */
    val durationMinutes: Int
        get() = (endHour * 60 + endMinute) - (startHour * 60 + startMinute)

    /**
     * Her instruction: the end follows the start instead of being reported as an error. Moving the
     * start carries the end with it, keeping the event's length; an end on or before the start
     * becomes start plus that length.
     */
    fun withStart(hour: Int, minute: Int, fallbackDuration: Int): EventDraft {
        val length = durationMinutes.takeIf { it > 0 } ?: fallbackDuration.coerceAtLeast(5)
        val startMinutes = hour * 60 + minute
        val endMinutes = (startMinutes + length).coerceAtMost(23 * 60 + 59)
        return copy(startHour = hour, startMinute = minute, endHour = endMinutes / 60, endMinute = endMinutes % 60)
    }

    fun withEnd(hour: Int, minute: Int, fallbackDuration: Int): EventDraft {
        val startMinutes = startHour * 60 + startMinute
        val asked = hour * 60 + minute
        if (asked > startMinutes) return copy(endHour = hour, endMinute = minute)
        val length = durationMinutes.takeIf { it > 0 } ?: fallbackDuration.coerceAtLeast(5)
        val endMinutes = (startMinutes + length).coerceAtMost(23 * 60 + 59)
        return copy(endHour = endMinutes / 60, endMinute = endMinutes % 60)
    }
}

enum class ViewMode { MONTH, WEEK, DAY, AGENDA }

enum class Section { CALENDAR, SEARCH, AGENDA, SETTINGS }

/** Recurrence presets, stored as the RRULE body the model asks for. */
enum class Recurrence(val rrule: String?, val label: String) {
    NONE(null, str(StrKeys.model_10)),
    DAILY("FREQ=DAILY", str(StrKeys.model_09)),
    WEEKLY("FREQ=WEEKLY", str(StrKeys.model_08)),
    MONTHLY("FREQ=MONTHLY", str(StrKeys.model_07)),
    YEARLY("FREQ=YEARLY", str(StrKeys.model_06));

    companion object {
        fun from(rrule: String?): Recurrence = entries.firstOrNull { it.rrule == rrule } ?: NONE
    }
}

/** Reminder presets in minutes before the start. */
object Reminders {
    val presets = listOf(0, 5, 10, 30, 60, 1440).map { it to label(it) }

    fun label(minutes: Int): String = ArabicFormat.reminderLabel(minutes)

    /** Every reminder on the event, in order, for the details row. */
    fun summary(minutes: List<Int>): String =
        if (minutes.isEmpty()) str(StrKeys.model_05) else minutes.sorted().joinToString(str(StrKeys.grid_06)) { label(it) }
}

/**
 * The rules the form enforces before anything is written.
 *
 * The time rule is about the two wall times the owner typed. A start or end that falls inside
 * a daylight-saving gap is a different thing: it cannot be rejected, because the clock really
 * skipped it, so [com.temzit.calender.calendar.EventTimeRules] resolves it and the form says what
 * happened. This object only rejects an order the owner can see and fix.
 */
object DraftRules {

    fun minutes(hour: Int, minute: Int): Int = hour * 60 + minute

    /** null when the draft can be saved. */
    fun error(draft: EventDraft): String? = when {
        draft.title.isBlank() -> str(StrKeys.create_31)
        draft.isAllDay -> {
            val end = draft.allDayEndDate ?: draft.date
            if (end < draft.date) str(StrKeys.model_04) else null
        }
        // No ordering rule: the draft moves its own end to follow the start.
        else -> null
    }

    /** Only the ordering rules, for the inline message next to the date and time fields. */
    fun timingError(draft: EventDraft): String? = error(draft)?.takeIf { it != str(StrKeys.create_31) }
}

/**
 * Which search layout the screen draws. Current is the shipped one; the other two are the
 * proposals she is choosing between, kept here so a render can show them without a second copy
 * of the screen. Whichever she picks becomes Current and the others go.
 */
enum class SearchLayout { Current, FieldFirst, Scoped }

/**
 * What the events list is showing, in her words: everything, what is happening now or starting
 * within a day, what starts later than that, and what has already ended.
 */
enum class AgendaFilter(val label: String) {
    All(str(StrKeys.search_02)),
    Soon(str(StrKeys.model_03)),
    Upcoming(str(StrKeys.model_02)),
    Past(str(StrKeys.model_01)),
}
