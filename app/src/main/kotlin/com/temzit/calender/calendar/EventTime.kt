package com.temzit.calender.calendar

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import com.temzit.calender.strings.StrKeys
import com.temzit.calender.strings.str

/**
 * All time arithmetic for events, including the daylight-saving edge cases.
 *
 * Storage contract (the owner's rule: all-day storage is independent of time storage):
 *  - an all-day event stores two LocalDate values and nothing else: no time, no offset,
 *    no zone. It cannot be moved by a DST shift or by travelling.
 *  - a timed event stores an Instant (UTC) plus the ZoneId the wall time was typed in.
 *    The wall time is resolved to that Instant once, at save time, and never re-resolved,
 *    so a later rule change or a device-zone change cannot silently move the event.
 */
object EventTimeRules {

    enum class Shift {
        /** The wall time exists exactly once in that zone. */
        NONE,

        /** The wall time falls in a spring-forward gap and does not exist. */
        GAP,

        /** The wall time falls in a fall-back overlap and exists twice. */
        OVERLAP,
    }

    data class Resolved(
        val instant: Instant,
        val shift: Shift,
        val requestedLocal: LocalDateTime,
        val actualLocal: LocalDateTime,
        val zone: ZoneId,
    )

    /**
     * Resolves a wall time in a zone.
     *
     * Gap: the requested local time does not exist. We take the transition instant, which
     * moves the event forward by the size of the gap (02:30 becomes 03:30), never backwards.
     * Overlap: the wall time exists twice. We take the earlier offset (the first occurrence),
     * which keeps the event where the user saw it and keeps its duration intact.
     */
    fun resolve(zone: ZoneId, local: LocalDateTime): Resolved {
        val rules = zone.rules
        val offsets = rules.getValidOffsets(local)
        return when {
            offsets.isEmpty() -> {
                // The wall time does not exist. Shift it forward by the size of the gap, so
                // 02:30 in a one-hour spring-forward becomes 03:30, not 03:00.
                val transition = rules.getTransition(local)
                val gap = transition.offsetAfter.totalSeconds - transition.offsetBefore.totalSeconds
                val shifted = local.plusSeconds(gap.toLong())
                Resolved(shifted.toInstant(transition.offsetAfter), Shift.GAP, local, shifted, zone)
            }
            offsets.size > 1 -> {
                val instant = local.toInstant(offsets[0])
                Resolved(instant, Shift.OVERLAP, local, LocalDateTime.ofInstant(instant, zone), zone)
            }
            else -> {
                val instant = local.toInstant(offsets[0])
                Resolved(instant, Shift.NONE, local, local, zone)
            }
        }
    }

    fun at(zone: ZoneId, date: LocalDate, hour: Int, minute: Int): Instant =
        resolve(zone, LocalDateTime.of(date, LocalTime.of(hour, minute))).instant

    /** The calendar date an event belongs to, always in the event's own zone. */
    fun dateOf(zone: ZoneId, instant: Instant): LocalDate = instant.atZone(zone).toLocalDate()

    fun localTime(zone: ZoneId, instant: Instant): LocalTime = instant.atZone(zone).toLocalTime()

    fun zoned(zone: ZoneId, instant: Instant): ZonedDateTime = instant.atZone(zone)

    /** "GMT+1" for the event's own zone at that instant. */
    fun offsetLabel(zone: ZoneId, instant: Instant): String {
        val total = zone.rules.getOffset(instant).totalSeconds
        val sign = if (total < 0) "−" else "+"
        val hours = Math.abs(total) / 3600
        val minutes = (Math.abs(total) % 3600) / 60
        return if (minutes == 0) "GMT$sign$hours" else "GMT$sign$hours:$minutes"
    }

    /** A readable zone label: str(StrKeys.evtime_06). */
    fun zoneLabel(zone: ZoneId, instant: Instant): String {
        val city = when (zone.id) {
            "Africa/Casablanca" -> str(StrKeys.evtime_05)
            "Europe/Paris" -> str(StrKeys.evtime_04)
            "Europe/London" -> str(StrKeys.evtime_03)
            "Asia/Riyadh" -> str(StrKeys.evtime_02)
            "Asia/Dubai" -> str(StrKeys.evtime_01)
            "UTC" -> "UTC"
            else -> zone.id
        }
        return "$city (${offsetLabel(zone, instant)})"
    }

    fun minutesBetween(start: Instant, end: Instant): Long = end.epochSecond / 60 - start.epochSecond / 60

    fun durationLabel(start: Instant, end: Instant): String =
        ArabicFormat.durationLabel(minutesBetween(start, end).toInt())
}
