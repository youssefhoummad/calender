package com.temzit.calender.data

import com.temzit.calender.model.CalEvent
import com.temzit.calender.model.CalendarAccount
import com.temzit.calender.model.Timing
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * iCalendar, the format every other calendar reads.
 *
 * The backup we already have is our own JSON: it restores this app and nothing else. This is the
 * one that leaves the phone and opens in Google Calendar, Apple Calendar or Outlook, so the rules
 * that matter are the boring ones — CRLF line endings, folded long lines, escaped commas and
 * semicolons, all-day events as dates with an exclusive end, and every timed event carrying its
 * own time zone.
 */
object Ics {

    /** The most events one file may add. A file bigger than this is a file to refuse, not to chew. */
    const val MAX_EVENTS = 5_000

    /** The longest a single field (title, note, location) may be, in characters. */
    const val MAX_FIELD_LENGTH = 8_192

    private val stamp: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'")
    private val dateOnly: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd")

    fun encode(
        events: List<CalEvent>,
        calendarName: String,
        now: Instant = Instant.now(),
        /** The series' own exceptions: a cancelled occurrence becomes EXDATE, an edited one an override. */
        exceptions: List<com.temzit.calender.calendar.RecurrenceException> = emptyList(),
        /** When given, each event carries its calendar's name, so a mixed export is not one unnamed blob. */
        calendars: List<CalendarAccount> = emptyList(),
    ): String {
        val out = StringBuilder()
        out.append("BEGIN:VCALENDAR\r\n")
        out.append("VERSION:2.0\r\n")
        out.append("PRODID:-//Taqwim//تقويم//AR\r\n")
        out.append("CALSCALE:GREGORIAN\r\n")
        out.append("X-WR-CALNAME:").append(escape(calendarName)).append("\r\n")

        // Every zone a timed event uses gets a VTIMEZONE block. Outlook does not know an IANA id
        // on its own; Google and Apple do, but the block costs nothing and makes the file portable.
        events.mapNotNull { event -> (event.timing as? Timing.Timed)?.let { event.timeZone } }
            .distinct()
            .forEach { zone -> out.append(timeZoneBlock(zone, now)) }

        events.forEach { event ->
            val instanceSeriesId = com.temzit.calender.calendar.RecurrenceExpander.seriesIdOf(event.id)
            val isOverride = com.temzit.calender.calendar.RecurrenceExpander.isInstance(event.id)
            out.append("BEGIN:VEVENT\r\n")
            // An edited occurrence belongs to its series: same UID, with RECURRENCE-ID saying which
            // occurrence it replaces. Exported as its own event it appeared twice in the other app.
            out.append("UID:").append(escape(if (isOverride) instanceSeriesId else event.id)).append("@taqwim\r\n")
            out.append("DTSTAMP:").append(stamp.format(now.atZone(ZoneOffset.UTC))).append("\r\n")
            if (isOverride) {
                // The series this occurrence belongs to, so the RECURRENCE-ID carries the time the
                // occurrence really had, even when the edit moved it to another hour.
                val series = events.firstOrNull { it.id == instanceSeriesId }
                out.append("RECURRENCE-ID").append(dateProperty(event, recurrenceIdValue(event), series))
                    .append("\r\n")
            }
            when (val timing = event.timing) {
                is Timing.AllDay -> {
                    out.append("DTSTART;VALUE=DATE:").append(dateOnly.format(timing.startDate)).append("\r\n")
                    out.append("DTEND;VALUE=DATE:").append(dateOnly.format(timing.endDateExclusive)).append("\r\n")
                }
                is Timing.Timed -> {
                    val zone = event.timeZone
                    val fmt = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")
                    out.append("DTSTART;TZID=").append(zone.id).append(':')
                        .append(fmt.format(timing.start.atZone(zone))).append("\r\n")
                    out.append("DTEND;TZID=").append(zone.id).append(':')
                        .append(fmt.format(timing.end.atZone(zone))).append("\r\n")
                }
            }
            out.append("SUMMARY:").append(escape(event.title)).append("\r\n")
            if (event.location.isNotBlank()) out.append("LOCATION:").append(escape(event.location)).append("\r\n")
            if (event.notes.isNotBlank()) out.append("DESCRIPTION:").append(escape(event.notes)).append("\r\n")
            val calendarLabel = calendars.firstOrNull { it.id == event.calendarId }?.displayName
            if (!calendarLabel.isNullOrBlank()) {
                out.append("CATEGORIES:").append(escape(calendarLabel)).append("\r\n")
            }
            event.recurrenceRule?.let { rule ->
                out.append("RRULE:").append(untilForExport(rule, event)).append("\r\n")
                // The occurrences she cancelled, so they do not come back in the other app.
                exceptions.filter { it.seriesId == event.id && it.kind == com.temzit.calender.calendar.RecurrenceException.Kind.CANCELLED }
                    .forEach { cancelled ->
                        out.append("EXDATE").append(dateProperty(event, cancelled.occurrenceDate.toString().replace("-", "")))
                            .append("\r\n")
                    }
                exceptions.filter { it.seriesId == event.id && it.kind == com.temzit.calender.calendar.RecurrenceException.Kind.OVERRIDE }
                    .forEach { edited ->
                        edited.occurrenceDate.let { date ->
                            out.append("EXDATE").append(dateProperty(event, date.toString().replace("-", "")))
                                .append("\r\n")
                        }
                    }
            }
            event.reminderMinutes.forEach { minutes ->
                out.append("BEGIN:VALARM\r\n")
                out.append("ACTION:DISPLAY\r\n")
                // DESCRIPTION is required on a DISPLAY alarm; a reader that enforces the schema
                // drops the whole alarm without it.
                out.append("DESCRIPTION:").append(escape(event.title)).append("\r\n")
                out.append("TRIGGER:-PT").append(minutes).append("M\r\n")
                out.append("END:VALARM\r\n")
            }
            out.append("END:VEVENT\r\n")
        }
        out.append("END:VCALENDAR\r\n")
        return fold(out.toString())
    }

    /**
     * A date property in the form the event's own DTSTART uses: a date, or a zone-local time.
     *
     * A timed event's date property carries the occurrence's own clock time, not midnight: an
     * EXDATE or RECURRENCE-ID written at 00:00 does not match a 09:00 occurrence, so the other
     * calendar kept the occurrence she had cancelled, and put an edited one at the wrong hour.
     * [series] is the row the occurrence came from, which is what carries the original time when
     * the edited occurrence has been moved.
     */
    private fun dateProperty(event: CalEvent, value: String, series: CalEvent? = null): String = when (event.timing) {
        is Timing.AllDay -> ";VALUE=DATE:" + value.take(8)
        is Timing.Timed -> {
            val source = series?.takeIf { it.timing is Timing.Timed } ?: event
            val zone = source.timeZone
            val clock = DateTimeFormatter.ofPattern("HHmmss")
                .format((source.timing as Timing.Timed).start.atZone(zone))
            ";TZID=" + zone.id + ":" + value.take(8) + "T" + clock
        }
    }

    private fun recurrenceIdValue(event: CalEvent): String =
        event.id.substringAfter(com.temzit.calender.calendar.RecurrenceExpander.INSTANCE_SEPARATOR, "")
            .replace("-", "")

    /**
     * A timed event's UNTIL has to be a UTC date-time: a bare date is read as midnight UTC by
     * Google, which drops the last occurrence the app promised.
     */
    private fun untilForExport(rule: String, event: CalEvent): String {
        val parsed = com.temzit.calender.calendar.RecurrenceRule.parse(rule) ?: return rule
        val until = parsed.until ?: return rule
        val value = when (event.timing) {
            is Timing.AllDay -> dateOnly.format(until)
            is Timing.Timed -> stamp.format(until.plusDays(1).atStartOfDay(ZoneOffset.UTC).minusSeconds(1))
        }
        return parsed.copy(until = null).format() + ";UNTIL=" + value
    }

    /**
     * A VTIMEZONE block for one zone, built from the zone's own rules rather than guessed: one
     * STANDARD block when the zone does not move that year, STANDARD and DAYLIGHT when it does.
     */
    private fun timeZoneBlock(zone: ZoneId, now: Instant): String {
        val out = StringBuilder()
        out.append("BEGIN:VTIMEZONE\r\n")
        out.append("TZID:").append(zone.id).append("\r\n")
        val rules = zone.rules
        val transitions = mutableListOf<java.time.zone.ZoneOffsetTransition>()
        var next = rules.nextTransition(now.minusSeconds(400L * 24 * 3600))
        while (next != null && transitions.size < 4) {
            transitions += next
            next = rules.nextTransition(next.instant)
        }
        if (transitions.isEmpty()) {
            val offset = rules.getOffset(now)
            out.append("BEGIN:STANDARD\r\n")
            out.append("DTSTART:19700101T000000\r\n")
            out.append("TZOFFSETFROM:").append(offsetText(offset)).append("\r\n")
            out.append("TZOFFSETTO:").append(offsetText(offset)).append("\r\n")
            out.append("TZNAME:").append(zone.id).append("\r\n")
            out.append("END:STANDARD\r\n")
        } else {
            transitions.forEach { transition ->
                val daylight = transition.offsetAfter.totalSeconds > transition.offsetBefore.totalSeconds
                val kind = if (daylight) "DAYLIGHT" else "STANDARD"
                out.append("BEGIN:").append(kind).append("\r\n")
                out.append("DTSTART:").append(stamp.format(transition.instant.atZone(ZoneOffset.UTC))).append("\r\n")
                out.append("TZOFFSETFROM:").append(offsetText(transition.offsetBefore)).append("\r\n")
                out.append("TZOFFSETTO:").append(offsetText(transition.offsetAfter)).append("\r\n")
                out.append("TZNAME:").append(zone.id).append("\r\n")
                out.append("END:").append(kind).append("\r\n")
            }
        }
        out.append("END:VTIMEZONE\r\n")
        return out.toString()
    }

    private fun offsetText(offset: ZoneOffset): String {
        val total = offset.totalSeconds
        val sign = if (total < 0) "-" else "+"
        val abs = kotlin.math.abs(total)
        return "%s%02d%02d".format(sign, abs / 3600, (abs % 3600) / 60)
    }

    /** Long lines are folded at 75 octets, as the format requires; a reader joins them back. */
    private fun fold(text: String): String = text.lines().joinToString("\r\n") { line ->
        if (line.toByteArray(Charsets.UTF_8).size <= 75) line
        else buildString {
            // Counted in octets, as the format says, and cut on character boundaries: Arabic is two
            // bytes a letter and an emoji is four, so counting characters overran the limit and
            // cutting by index could split a surrogate pair.
            var used = 0
            var first = true
            var index = 0
            while (index < line.length) {
                val codePoint = line.codePointAt(index)
                val chars = Character.charCount(codePoint)
                val bytes = String(Character.toChars(codePoint)).toByteArray(Charsets.UTF_8).size
                val limit = if (first) 75 else 74
                if (used + bytes > limit) {
                    append("\r\n ")
                    used = 0
                    first = false
                    continue
                }
                appendCodePoint(codePoint)
                used += bytes
                index += chars
            }
        }
    }.trimEnd('\r', '\n') + "\r\n"

    private fun escape(text: String): String = text
        .replace("\r\n", "\n")
        .replace("\r", "\n")
        .replace("\\", "\\\\")
        .replace(";", "\\;")
        .replace(",", "\\,")
        .replace("\n", "\\n")

    // The doubled backslash goes first: unescaping \n before \\ turned a note that contains a
    // literal backslash followed by an n into a line break.
    private fun cap(text: String): String =
        if (text.length <= MAX_FIELD_LENGTH) text else text.take(MAX_FIELD_LENGTH)

    private fun unescape(text: String): String = text
        .replace("\\\\", "\\")
        .replace("\\n", "\n")
        .replace("\\,", ",")
        .replace("\\;", ";")

    /** The calendar name the file carries, if it carries one. */
    fun calendarName(text: String): String? = text.replace("\r\n", "\n").lines()
        .firstOrNull { it.startsWith("X-WR-CALNAME:", ignoreCase = true) }
        ?.substringAfter(':')
        ?.let { unescape(it).trim() }
        ?.takeIf { it.isNotBlank() }

    /**
     * Reads the events out of a file another calendar wrote. A block this build cannot read is
     * skipped rather than guessed at, so an import never invents an event.
     */
    fun decode(text: String, zone: ZoneId): List<CalEvent> {
        if (text.length > Backup.MAX_TEXT_LENGTH) return emptyList()
        val lines = text.removePrefix("\uFEFF").replace("\r\n", "\n").replace("\r", "\n")
            .lines()
            .fold(mutableListOf<String>()) { acc, line ->
                // A folded line continues the one before it. The format allows a space or a tab as
                // the marker; a sender that used the tab lost the whole continuation, and with it
                // whatever that line carried.
                if ((line.startsWith(" ") || line.startsWith("\t")) && acc.isNotEmpty()) {
                    acc[acc.lastIndex] = acc.last() + line.drop(1)
                } else acc += line
                acc
            }
        val events = mutableListOf<CalEvent>()
        var current: MutableMap<String, String>? = null
        var index = 0
        lines.forEach { line ->
            when {
                line.equals("BEGIN:VEVENT", ignoreCase = true) -> current = mutableMapOf()
                line.equals("END:VEVENT", ignoreCase = true) -> {
                    // A file may hold as many blocks as it likes; the app stops at its own ceiling
                    // rather than building a list it cannot draw.
                    if (events.size >= MAX_EVENTS) return events
                    // A block this build cannot read is skipped, and a block that throws mid-parse
                    // is skipped the same way: one broken event in a file must not cost the others.
                    current?.let { fields ->
                        runCatching { parse(fields, zone, index++) }.getOrNull()?.let { events += it }
                    }
                    current = null
                }
                current != null && line.contains(':') -> {
                    val key = line.substringBefore(':')
                    val value = line.substringAfter(':')
                    current!![key] = value
                }
            }
        }
        return events
    }

    private fun parse(fields: Map<String, String>, zone: ZoneId, index: Int): CalEvent? {
        val summary = fields.entries.firstOrNull { it.key.equals("SUMMARY", true) }?.value ?: return null
        val startRaw = fields.entries.firstOrNull { it.key.startsWith("DTSTART", true) } ?: return null
        val endRaw = fields.entries.firstOrNull { it.key.startsWith("DTEND", true) }
        val eventZone = startRaw.key.substringAfter("TZID=", "").takeIf { it.isNotBlank() }
            ?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: zone
        val timing: Timing = when {
            startRaw.key.contains("VALUE=DATE", true) -> {
                val start = LocalDate.parse(startRaw.value.take(8), dateOnly)
                val end = endRaw?.let { LocalDate.parse(it.value.take(8), dateOnly) } ?: start.plusDays(1)
                Timing.AllDay(start, if (end.isAfter(start)) end else start.plusDays(1))
            }
            else -> {
                val start = parseInstant(startRaw.value, eventZone) ?: return null
                val end = endRaw?.let { parseInstant(it.value, eventZone) } ?: start.plusSeconds(3600)
                Timing.Timed(start, if (end.isAfter(start)) end else start.plusSeconds(3600))
            }
        }
        return CalEvent(
            id = "ics-${fields.entries.firstOrNull { it.key.equals("UID", true) }?.value?.hashCode() ?: index}",
            title = cap(unescape(summary)),
            timing = timing,
            timeZone = eventZone,
            calendarId = "work",
            location = cap(unescape(fields.entries.firstOrNull { it.key.equals("LOCATION", true) }?.value.orEmpty())),
            colorArgb = 0xFFFF3B30,
            recurrenceRule = fields.entries.firstOrNull { it.key.equals("RRULE", true) }?.value,
            reminderMinutes = fields.entries
                .filter { it.key.equals("TRIGGER", true) && it.value.startsWith("-PT") }
                .mapNotNull { it.value.removePrefix("-PT").removeSuffix("M").toIntOrNull() }
                .sorted(),
            notes = cap(unescape(fields.entries.firstOrNull { it.key.equals("DESCRIPTION", true) }?.value.orEmpty())),
            createdAt = Instant.EPOCH,
            updatedAt = Instant.EPOCH,
        )
    }

    private fun parseInstant(value: String, zone: ZoneId): Instant? = runCatching {
        val fmt = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")
        if (value.endsWith("Z")) {
            java.time.LocalDateTime.parse(value.dropLast(1), fmt).toInstant(ZoneOffset.UTC)
        } else {
            java.time.LocalDateTime.parse(value, fmt).atZone(zone).toInstant()
        }
    }.getOrNull()
}
