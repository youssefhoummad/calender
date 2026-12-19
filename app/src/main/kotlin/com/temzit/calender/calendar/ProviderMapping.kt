package com.temzit.calender.calendar

import com.temzit.calender.model.CalEvent
import com.temzit.calender.model.Timing
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * The translation between Android's calendar provider and this app's model.
 *
 * Kept as plain Kotlin with no content resolver in sight, because it is the part that goes wrong
 * silently: an all-day event whose dtend is inclusive shows a day too long, and an event written
 * without eventTimezone drifts when the phone travels. The resolver store is a thin wrapper around
 * these functions, and the harness drives them directly.
 */
data class ProviderEventRow(
    val id: Long,
    val calendarId: Long,
    val title: String,
    val description: String? = null,
    val location: String? = null,
    val dtStart: Long,
    val dtEnd: Long,
    val allDay: Boolean,
    val eventTimeZone: String,
    val rrule: String? = null,
    val reminderMinutes: List<Int> = emptyList(),
    val deleted: Boolean = false,
)

/** One occurrence as the provider's Instances table reports it. */
data class ProviderInstanceRow(
    val instanceId: Long,
    val eventId: Long,
    val calendarId: Long,
    val title: String,
    val description: String? = null,
    val location: String? = null,
    val begin: Long,
    val end: Long,
    val allDay: Boolean,
    val eventTimeZone: String,
    val reminderMinutes: List<Int> = emptyList(),
)

object ProviderMapping {

    /** Provider ids are numeric and stable; the app's ids are strings, so the two are bridged here. */
    fun eventId(providerId: Long): String = "provider-$providerId"

    /**
     * The provider row an id points at, whether it names the row (`provider-42`) or one occurrence
     * of it (`provider-42#1767225600000`).
     */
    fun providerIdOf(eventId: String): Long? {
        val body = eventId.removePrefix("provider-")
        if (body == eventId) return null
        return body.substringBefore(INSTANCE_SEPARATOR).toLongOrNull()
    }

    /** The separator between a provider row and the start of one of its occurrences. */
    const val INSTANCE_SEPARATOR = "#"

    /**
     * One occurrence's id: the provider's event row plus the instant it starts.
     *
     * It used to be built from `Instances._ID`, which the provider is free to change whenever it
     * rebuilds its instance table — a sync, an edit, a time-zone change. Every alarm code and every
     * open detail page was keyed on that number, so they all pointed at nothing after a rebuild.
     */
    fun occurrenceId(eventId: Long, beginMillis: Long): String = "provider-$eventId$INSTANCE_SEPARATOR$beginMillis"

    /**
     * The provider row behind an event the app created.
     *
     * An event made in this app has an id of its own (`ev-7`); the provider knows it by a row
     * number. Without the mapping, deleting or undoing or editing it in «تقويم أندرويد» mode
     * silently did nothing to the provider and inserted a second row. The mapping is kept in the
     * app's own settings table, so it survives a relaunch.
     */
    object Ids {
        private const val PREFIX = "providerId."

        fun key(appEventId: String): String = PREFIX + appEventId

        /**
         * The provider row for [appEventId]: the id itself when it already is a provider id,
         * otherwise what the app remembered when it wrote the row.
         */
        fun resolve(appEventId: String, remembered: (String) -> String?): Long? =
            providerIdOf(appEventId) ?: remembered(key(appEventId))?.toLongOrNull()
    }

    /**
     * A provider row as an event. All-day rows carry their dates at UTC midnight with an exclusive
     * dtend, which is exactly what [Timing.AllDay] means, so no conversion is invented here.
     */
    private fun zoneOf(id: String): ZoneId = runCatching { ZoneId.of(id) }.getOrDefault(ZoneOffset.UTC)

    fun toEvent(row: ProviderEventRow, colorArgb: Long = 0xFFFF3B30): CalEvent = CalEvent(
        id = eventId(row.id),
        title = row.title,
        timing = if (row.allDay) {
            Timing.AllDay(
                startDate = LocalDate.ofInstant(Instant.ofEpochMilli(row.dtStart), ZoneOffset.UTC),
                endDateExclusive = LocalDate.ofInstant(Instant.ofEpochMilli(row.dtEnd), ZoneOffset.UTC),
            )
        } else {
            Timing.Timed(Instant.ofEpochMilli(row.dtStart), Instant.ofEpochMilli(row.dtEnd))
        },
        timeZone = zoneOf(row.eventTimeZone),
        calendarId = "provider-cal-${row.calendarId}",
        location = row.location.orEmpty(),
        colorArgb = colorArgb,
        recurrenceRule = row.rrule,
        reminderMinutes = row.reminderMinutes.distinct().sorted(),
        notes = row.description.orEmpty(),
        createdAt = Instant.EPOCH,
        updatedAt = Instant.EPOCH,
    )

    /** The columns to write for a new or edited event. dtend is exclusive for all-day events. */
    fun toRow(event: CalEvent, calendarId: Long): ProviderEventRow {
        val (start, end, allDay) = when (val timing = event.timing) {
            is Timing.AllDay -> Triple(
                timing.startDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
                timing.endDateExclusive.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
                true,
            )
            is Timing.Timed -> Triple(timing.start.toEpochMilli(), timing.end.toEpochMilli(), false)
        }
        return ProviderEventRow(
            id = providerIdOf(event.id) ?: 0L,
            calendarId = calendarId,
            title = event.title,
            description = event.notes.ifBlank { null },
            location = event.location.ifBlank { null },
            dtStart = start,
            dtEnd = end,
            allDay = allDay,
            eventTimeZone = event.timeZone.id,
            rrule = event.recurrenceRule,
            reminderMinutes = event.reminderMinutes,
        )
    }

    /**
     * One occurrence of a series. The app shows occurrences, so a provider instance becomes an
     * event with no recurrence rule of its own: writing it back as a series would turn one
     * occurrence into a new series, which is the corruption to avoid.
     */
    fun occurrence(instance: ProviderInstanceRow, zone: ZoneId, colorArgb: Long = 0xFFFF3B30): CalEvent = CalEvent(
        id = occurrenceId(instance.eventId, instance.begin),
        title = instance.title,
        timing = if (instance.allDay) {
            Timing.AllDay(
                startDate = LocalDate.ofInstant(Instant.ofEpochMilli(instance.begin), ZoneOffset.UTC),
                endDateExclusive = LocalDate.ofInstant(Instant.ofEpochMilli(instance.end), ZoneOffset.UTC),
            )
        } else {
            Timing.Timed(Instant.ofEpochMilli(instance.begin), Instant.ofEpochMilli(instance.end))
        },
        timeZone = zoneOf(instance.eventTimeZone.ifBlank { zone.id }),
        calendarId = "provider-cal-${instance.calendarId}",
        location = instance.location.orEmpty(),
        colorArgb = colorArgb,
        recurrenceRule = null,
        reminderMinutes = instance.reminderMinutes.distinct().sorted(),
        notes = instance.description.orEmpty(),
        createdAt = Instant.EPOCH,
        updatedAt = Instant.EPOCH,
    )

    fun visible(rows: List<ProviderEventRow>): List<ProviderEventRow> = rows.filterNot { it.deleted }
}
