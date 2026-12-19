package com.temzit.calender.data

import com.temzit.calender.model.CalEvent

/** What a copy between stores would do, given what has already been copied. */
data class CopyPlan(
    val toWrite: List<CalEvent>,
    val alreadyThere: Int,
    /** Occurrences of a recurring series, which this copy does not carry across. */
    val skippedOccurrences: Int,
    val destinationCalendarId: String,
) {
    val isEmpty: Boolean get() = toWrite.isEmpty()
}

/**
 * Copying events from one store to the other, once.
 *
 * Her instruction is that switching stores may bring the events across and must never delete the
 * old store, so the copy has to be idempotent: every copied event leaves a marker naming the store
 * it came from and its id there, and a second run — a retry, an upgrade, or her switching back and
 * forth — copies nothing that is already marked.
 */
object StoreMigration {

    const val LOCAL = "local"
    const val ANDROID = "android"

    /** One marker per event per source store. */
    fun marker(source: String, eventId: String): String = "copied:$source:$eventId"

    /** An occurrence the provider reported from a series, rather than an event in its own right. */
    fun isSeriesOccurrence(event: CalEvent): Boolean =
        event.id.startsWith("provider-") && event.id.contains(com.temzit.calender.calendar.ProviderMapping.INSTANCE_SEPARATOR)

    /**
     * The copy, or null when there is no destination.
     *
     * There is no default destination on purpose. The Android store can hold a local calendar, a
     * Google account, a work account and shared calendars, and dropping her events into whichever
     * one happens to be writable first is not something she can undo. The caller asks.
     *
     * Occurrences of a recurring series are skipped and counted rather than copied one by one:
     * copying them would turn one weekly event into fifty-two separate ones, which is worse than
     * saying plainly that they were not copied.
     */
    fun plan(
        events: List<CalEvent>,
        source: String,
        copied: Set<String>,
        destinationCalendarId: String?,
    ): CopyPlan? {
        if (destinationCalendarId.isNullOrBlank()) return null
        val occurrences = events.count { isSeriesOccurrence(it) }
        val copyable = events.filterNot { isSeriesOccurrence(it) }
        return CopyPlan(
            toWrite = copyable.filterNot { marker(source, it.id) in copied },
            alreadyThere = copyable.count { marker(source, it.id) in copied },
            skippedOccurrences = occurrences,
            destinationCalendarId = destinationCalendarId,
        )
    }

    /** The markers to keep once [plan] has been written. */
    fun markersAfter(plan: CopyPlan, source: String, copied: Set<String>): Set<String> =
        copied + plan.toWrite.map { marker(source, it.id) }
}
