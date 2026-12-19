package com.temzit.calender.calendar

import java.time.Instant

/**
 * What another app asked for when it started this one.
 *
 * A calendar app has to answer two things: "add this event" and "show me this moment". Both arrive
 * as intents with optional extras, and every extra is optional: an all-day insert carries no
 * times, and a bare insert carries nothing at all. Parsing lives here, as plain Kotlin, so the
 * behaviour can be checked without a device.
 */
sealed interface CalendarRequest {
    data class NewEvent(
        val title: String? = null,
        val description: String? = null,
        val location: String? = null,
        val begin: Instant? = null,
        val end: Instant? = null,
        val allDay: Boolean = false,
    ) : CalendarRequest

    /** "Open the calendar at this moment", or at today when the uri carries no time. */
    data class OpenAt(val instant: Instant?) : CalendarRequest

    data object None : CalendarRequest
}

object CalendarIntent {
    const val ACTION_INSERT = "android.intent.action.INSERT"
    const val ACTION_EDIT = "android.intent.action.EDIT"
    const val ACTION_INSERT_OR_EDIT = "android.intent.action.INSERT_OR_EDIT"
    const val ACTION_VIEW = "android.intent.action.VIEW"

    /** CalendarContract.Events.* and the EXTRA_EVENT_* constants, by their literal names. */
    const val EXTRA_BEGIN = "beginTime"
    const val EXTRA_END = "endTime"
    const val EXTRA_ALL_DAY = "allDay"
    const val EXTRA_TITLE = "title"
    const val EXTRA_DESCRIPTION = "description"
    const val EXTRA_LOCATION = "eventLocation"

    /** The longest text another app may put into a field before the editor opens. */
    const val MAX_FIELD_LENGTH = 2_048

    private fun text(raw: Any?): String? = (raw as? String)?.take(MAX_FIELD_LENGTH)

    fun parse(action: String?, data: String?, extras: Map<String, Any?>): CalendarRequest = when (action) {
        ACTION_INSERT, ACTION_EDIT, ACTION_INSERT_OR_EDIT -> CalendarRequest.NewEvent(
            title = text(extras[EXTRA_TITLE]),
            description = text(extras[EXTRA_DESCRIPTION]),
            location = text(extras[EXTRA_LOCATION]),
            // A number the system cannot turn into an instant (a caller is free to send anything)
            // is dropped, so a bad intent opens the editor without a time instead of crashing it.
            begin = (extras[EXTRA_BEGIN] as? Number)?.toLong()?.let { instantOrNull(it) },
            end = (extras[EXTRA_END] as? Number)?.toLong()?.let { instantOrNull(it) },
            allDay = extras[EXTRA_ALL_DAY] as? Boolean ?: false,
        )
        ACTION_VIEW -> CalendarRequest.OpenAt(epochFrom(data))
        else -> CalendarRequest.None
    }

    /**
     * content://com.android.calendar/time/<millis>. The uri points at the system provider, which
     * this app does not read: only the instant in the path is used, and a uri of any other shape
     * yields null so the caller opens at today instead of guessing.
     */
    private fun instantOrNull(millis: Long): Instant? =
        runCatching { Instant.ofEpochMilli(millis) }.getOrNull()

    fun epochFrom(data: String?): Instant? {
        val marker = "/time/"
        val index = data?.indexOf(marker) ?: return null
        if (index < 0) return null
        val tail = data.substring(index + marker.length).trim('/').substringBefore('/')
        return tail.toLongOrNull()?.let { instantOrNull(it) }
    }
}
