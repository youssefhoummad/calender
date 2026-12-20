package com.temzit.calender.data

import com.temzit.calender.model.CalEvent
import com.temzit.calender.model.CalendarAccount
import java.time.LocalDate
import java.time.ZoneId
import com.temzit.calender.strings.StrKeys
import com.temzit.calender.strings.str

/**
 * Removes the sample rows an earlier build seeded, and nothing else.
 *
 * The owner asked for the sample data to go, including what is already on her phone. That is a
 * delete of rows she did not create, so it is done by the seeder's own markers and by nothing
 * looser: a row is a seeded row when its id is one the seeder used, its title is the seeder's title
 * for that id, and its creation instant is the seeder's own. A row that does not match all three is
 * left where it is and reported, because the cost of leaving a sample row behind is a stale title
 * and the cost of deleting one of her rows is her data.
 *
 * Provider rows (`provider-…`) are the phone's, never the seeder's, and are never in this path.
 */
object SampleCleanup {

    /** What a sweep did, in the numbers she asked to hear. */
    data class Report(
        val removedEvents: Int,
        val removedCalendars: Int,
        val leftBehind: List<String>,
    ) {
        val nothingRemoved: Boolean get() = removedEvents == 0 && removedCalendars == 0
    }

    /** id → title, as the seeder wrote them. */
    fun markers(today: LocalDate, zone: ZoneId = SampleData.zone): Map<String, String> =
        SampleData.events(today, zone).associate { it.id to it.title }

    fun isSeededEvent(event: CalEvent, today: LocalDate, zone: ZoneId = SampleData.zone): Boolean {
        if (event.id.startsWith("provider-")) return false
        val expected = markers(today, zone)[event.id] ?: return false
        return event.title == expected && event.createdAt == SampleData.seededAt
    }

    fun isSeededCalendar(calendar: CalendarAccount): Boolean {
        val seeded = SampleData.calendars.firstOrNull { it.id == calendar.id } ?: return false
        return calendar.name == seeded.name && calendar.colorArgb == seeded.colorArgb
    }

    /**
     * Sweeps the store. Calendars are only removed once nothing that stays points at them, so a
     * calendar a kept event lives in is left alone.
     */
    suspend fun sweep(store: EventStore, today: LocalDate, zone: ZoneId = SampleData.zone): Report {
        val events = store.loadEvents()
        val seeded = events.filter { isSeededEvent(it, today, zone) }
        seeded.forEach { store.delete(it.id) }
        val remaining = events.filterNot { it in seeded }
        val left = mutableListOf<String>()

        var removedCalendars = 0
        store.loadCalendars().forEach { calendar ->
            if (!isSeededCalendar(calendar)) return@forEach
            if (remaining.any { it.calendarId == calendar.id }) {
                left += str(StrKeys.sweep_03, calendar.name)
                return@forEach
            }
            store.deleteCalendar(calendar.id)
            removedCalendars++
        }
        remaining.filter { event ->
            event.id.startsWith("provider-") && isSeededCalendarTitle(event)
        }.forEach { left += str(StrKeys.sweep_02, it.title) }
        // A row that carries a seeded id but not the seeder's own creation instant is reported,
        // not deleted: it may be hers, written into an id the seeder happened to use.
        events.filterNot { it in seeded }.filter { it.id in markers(today, zone) }.forEach {
            left += str(StrKeys.sweep_01, it.title)
        }
        return Report(seeded.size, removedCalendars, left)
    }

    private fun isSeededCalendarTitle(event: CalEvent): Boolean =
        SampleData.calendars.any { it.id == event.calendarId }
}
