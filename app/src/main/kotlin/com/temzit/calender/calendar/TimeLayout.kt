package com.temzit.calender.calendar

import com.temzit.calender.model.CalEvent
import com.temzit.calender.model.Timing
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.max
import kotlin.math.min

/**
 * One timed event placed on one day of the hour grid.
 *
 * [lane] and [lanes] are what make overlapping events readable: a day is split into [lanes]
 * equal columns, and this event sits in column [lane]. Both are per overlap cluster, so two
 * events that touch get two columns and three events that touch get three, never a fixed split.
 */
data class TimeSlot(
    val event: CalEvent,
    val lane: Int,
    val lanes: Int,
    val startMinute: Int,
    val endMinute: Int,
) {
    val durationMinutes: Int get() = endMinute - startMinute
}

/**
 * The arithmetic behind the Day view and the hour-grid Week view. Kept out of the composable so
 * every rule below can be checked without a screen: which minutes an event occupies on a given
 * day, how many columns its overlap cluster needs, when the current-time marker is drawn, and
 * how many days a narrow phone shows.
 */
object TimeLayout {

    const val DAY_MINUTES = 24 * 60

    fun minutesOf(time: LocalTime): Int = time.hour * 60 + time.minute

    /** The minute of the day an event starts at on [day], or null when it is not on that day. */
    fun startMinuteOf(event: CalEvent, day: LocalDate): Int? {
        val timing = event.timing as? Timing.Timed ?: return null
        val startDate = EventTimeRules.dateOf(event.timeZone, timing.start)
        val endDate = EventTimeRules.dateOf(event.timeZone, timing.end)
        if (day < startDate || day > endDate) return null
        // A timed event that began before this day starts at midnight on it.
        return if (day == startDate) minutesOf(EventTimeRules.localTime(event.timeZone, timing.start)) else 0
    }

    /** The minute of the day an event ends at on [day], or null when it is not on that day. */
    fun endMinuteOf(event: CalEvent, day: LocalDate): Int? {
        val timing = event.timing as? Timing.Timed ?: return null
        val startDate = EventTimeRules.dateOf(event.timeZone, timing.start)
        val endDate = EventTimeRules.dateOf(event.timeZone, timing.end)
        if (day < startDate || day > endDate) return null
        // An event that runs past this day fills it to the end.
        return if (day < endDate) DAY_MINUTES else minutesOf(EventTimeRules.localTime(event.timeZone, timing.end))
    }

    /** True when the event has any timed part on [day]. All-day events belong in the band. */
    fun isTimedOn(event: CalEvent, day: LocalDate): Boolean = startMinuteOf(event, day) != null

    /**
     * Places every timed event of [day] on the grid.
     *
     * The algorithm is the one calendar apps use: sort by start, keep the cluster of events that
     * touch each other open until one starts after every event in it has ended, give each event
     * the first column that is free at its start, and at the end of the cluster give every member
     * the cluster's column count. Equal start and end times are allowed by the form, so a
     * zero-length event still occupies a column.
     */
    fun layout(events: List<CalEvent>, day: LocalDate): List<TimeSlot> {
        data class Placed(val event: CalEvent, val start: Int, val end: Int, val lane: Int)

        val placed = events.mapNotNull { event ->
            val start = startMinuteOf(event, day) ?: return@mapNotNull null
            val end = endMinuteOf(event, day) ?: return@mapNotNull null
            Placed(event, start, max(end, start), 0)
        }
            // Longest first among equal starts, so the tall block sits in the first column.
            .sortedWith(compareBy({ it.start }, { -(it.end - it.start) }, { it.event.id }))

        val out = mutableListOf<TimeSlot>()
        var cluster = mutableListOf<Placed>()
        var clusterEnd = -1
        var clusterLanes = 0

        fun closeCluster() {
            cluster.forEach { p ->
                out += TimeSlot(p.event, p.lane, max(clusterLanes, 1), p.start, p.end)
            }
            cluster = mutableListOf()
            clusterLanes = 0
        }

        for (p in placed) {
            if (cluster.isNotEmpty() && p.start >= clusterEnd) closeCluster()
            val lane = generateSequence(0) { it + 1 }
                .first { candidate -> cluster.none { it.lane == candidate && it.end > p.start } }
            cluster += p.copy(lane = lane)
            clusterLanes = max(clusterLanes, lane + 1)
            clusterEnd = max(clusterEnd, p.end)
        }
        if (cluster.isNotEmpty()) closeCluster()

        return out.sortedWith(compareBy({ it.startMinute }, { it.lane }, { it.event.id }))
    }

    /**
     * Where the current-time marker belongs on a grid showing [shownDay], or null when that day
     * is not today. The marker is never drawn for a day the user is only looking at.
     */
    fun nowMarkerMinute(shownDay: LocalDate, today: LocalDate, now: LocalTime): Int? =
        if (shownDay == today) minutesOf(now) else null

    /**
     * How many day columns to draw. The document asks for 7 columns, and for 3 at a time with
     * horizontal navigation on small phones instead of shrinking the columns unreadably. The
     * phone reference width is 360dp; anything narrower shows 3.
     */
    fun visibleDayCount(screenWidthDp: Float, requested: Int = 7, narrowBelowDp: Float = 360f): Int =
        if (screenWidthDp < narrowBelowDp) min(requested, 3) else requested

    /** The window of [count] consecutive days inside [days] that keeps [selected] in view. */
    fun window(days: List<LocalDate>, selected: LocalDate, count: Int): List<LocalDate> {
        if (days.size <= count) return days
        val index = days.indexOf(selected).let { if (it < 0) 0 else it }
        val start = min(max(index - count / 2, 0), days.size - count)
        return days.subList(start, start + count)
    }

    /** Where one all-day chip sits in the band: its row, its first column, how many it spans. */
    data class AllDayPlacement(val event: CalEvent, val row: Int, val startIndex: Int, val span: Int)

    /** True when [event] is an all-day event that covers [day]. */
    fun isAllDayOn(event: CalEvent, day: LocalDate): Boolean {
        val timing = event.timing as? Timing.AllDay ?: return false
        return !day.isBefore(timing.startDate) && day.isBefore(timing.endDateExclusive)
    }

    /**
     * Lays out the all-day band of the grid.
     *
     * A chip starts at its event's first visible day and spans every day the event covers. On top
     * of that it may grow into the columns after it that hold no all-day event of their own, but
     * only as far as a share of the window that still reads as "this day", never as far as it can:
     * a one-day trip stretched across three columns reads as a three-day trip, which is a lie told
     * by the layout. [growShare] is the ceiling on that growth as a fraction of the visible days.
     * Chips never overlap: an event that cannot start in a free column moves down a row.
     */
    fun allDayLayout(
        days: List<LocalDate>,
        growShare: Float = 0.30f,
        eventsFor: (LocalDate) -> List<CalEvent>,
    ): List<AllDayPlacement> {
        if (days.isEmpty()) return emptyList()
        data class Item(val event: CalEvent, val startIndex: Int, val daySpan: Int)

        val seen = mutableSetOf<String>()
        val items = mutableListOf<Item>()
        days.forEachIndexed { index, day ->
            eventsFor(day).filter { isAllDayOn(it, day) && it.id !in seen }.forEach { event ->
                seen += event.id
                val timing = event.timing as? Timing.AllDay ?: return@forEach
                val firstVisible = maxOf(0, days.indexOfFirst { !it.isBefore(timing.startDate) })
                val startIndex = if (timing.startDate.isBefore(days.first())) 0 else firstVisible.coerceAtLeast(index)
                val endIndex = days.indexOfLast { it.isBefore(timing.endDateExclusive) }
                val span = (if (endIndex < 0) startIndex else endIndex) - startIndex + 1
                items += Item(event, startIndex, span.coerceAtLeast(1))
            }
        }

        val occupied = mutableMapOf<Int, MutableSet<Int>>()
        val startsAt = items.groupBy { it.startIndex }
        val placements = mutableListOf<AllDayPlacement>()

        for (item in items.sortedBy { it.startIndex }) {
            var row = 0
            while (true) {
                val columns = occupied.getOrPut(row) { mutableSetOf() }
                if ((0 until item.daySpan.coerceAtMost(days.size - item.startIndex)).none { item.startIndex + it in columns }) break
                row++
            }
            val columns = occupied.getValue(row)
            var span = item.daySpan.coerceAtMost(days.size - item.startIndex).coerceAtLeast(1)
            // Grow into free columns that no other all-day event starts in, but never past the
            // share of the window that still reads as one day's own width.
            val widest = maxOf(span, (days.size * growShare).toInt())
            while (item.startIndex + span < days.size &&
                span < widest &&
                (item.startIndex + span) !in columns &&
                startsAt[item.startIndex + span].isNullOrEmpty()
            ) {
                span++
            }
            (0 until span).forEach { columns += item.startIndex + it }
            placements += AllDayPlacement(item.event, row, item.startIndex, span)
        }
        return placements
    }

    /**
     * Where the grid should sit when it opens.
     *
     * The day is always laid out in full, so the scrollable range is the day minus the viewport.
     * If that range is shorter than the wanted hour the grid fits on screen and the offset is the
     * top, which is correct rather than a silent miss: there is nothing above to scroll to.
     */
    fun openingOffset(hourHeightPx: Float, scrollToHour: Int, maxScrollPx: Int): Int {
        val wanted = (hourHeightPx * scrollToHour).toInt()
        return wanted.coerceIn(0, maxOf(0, maxScrollPx))
    }

    /** Fraction of the day an event covers, for a block's height. */
    fun heightFraction(startMinute: Int, endMinute: Int): Float =
        (endMinute - startMinute).toFloat() / DAY_MINUTES
}
