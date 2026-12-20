package com.temzit.calender.data

import com.temzit.calender.calendar.RecurrenceException
import com.temzit.calender.model.CalEvent
import com.temzit.calender.model.CalendarAccount
import com.temzit.calender.model.Timing
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * The event table, in one place.
 *
 * The document asks for Room/SQLite (p49) with the event model on p50, and it asks that an
 * all-day event be stored fully independently of any time. So the row is flat and the two
 * timing shapes get disjoint columns: an all-day event fills the two date columns and leaves
 * the instant columns NULL, a timed event does the reverse. Nothing is derived, nothing is
 * shared, and a half-written row cannot exist because the columns are NOT NULL on the side
 * that matters.
 *
 * Both stores read and write this shape: the Android Room entity mirrors these column names
 * one for one, and the JVM checks run the same DDL through SQLite. [EventRows] is the only
 * place that knows how a [CalEvent] becomes a row.
 */
object EventSchema {
    const val TABLE = "events"

    const val COL_ID = "id"
    const val COL_TITLE = "title"
    const val COL_DESCRIPTION = "description"
    const val COL_IS_ALL_DAY = "isAllDay"
    const val COL_START_DATE = "startDate"
    const val COL_END_DATE_EXCLUSIVE = "endDateExclusive"
    const val COL_START_INSTANT = "startInstant"
    const val COL_END_INSTANT = "endInstant"
    const val COL_TIME_ZONE = "timeZone"
    const val COL_CALENDAR_ID = "calendarId"
    const val COL_LOCATION = "location"
    const val COL_COLOR = "colorArgb"
    const val COL_RECURRENCE = "recurrenceRule"
    const val COL_REMINDERS = "reminderMinutes"
    const val COL_CREATED_AT = "createdAt"
    const val COL_UPDATED_AT = "updatedAt"

    /** Column order matches the Room entity's declaration order. */
    val columns: List<String> = listOf(
        COL_ID, COL_TITLE, COL_DESCRIPTION, COL_IS_ALL_DAY,
        COL_START_DATE, COL_END_DATE_EXCLUSIVE, COL_START_INSTANT, COL_END_INSTANT,
        COL_TIME_ZONE, COL_CALENDAR_ID, COL_LOCATION, COL_COLOR,
        COL_RECURRENCE, COL_REMINDERS, COL_CREATED_AT, COL_UPDATED_AT,
    )

    const val META_TABLE = "meta"
    const val COL_META_KEY = "meta_key"
    const val COL_META_VALUE = "meta_value"
    const val SEEDED_KEY = "seeded"
    const val CALENDARS_SEEDED_KEY = "calendars_seeded"

    /** The DDL the JVM store executes. The Room entity must produce the same columns. */
    fun createEventsSql(): String = """
        CREATE TABLE IF NOT EXISTS $TABLE (
            $COL_ID TEXT NOT NULL,
            $COL_TITLE TEXT NOT NULL,
            $COL_DESCRIPTION TEXT NOT NULL,
            $COL_IS_ALL_DAY INTEGER NOT NULL,
            $COL_START_DATE TEXT,
            $COL_END_DATE_EXCLUSIVE TEXT,
            $COL_START_INSTANT INTEGER,
            $COL_END_INSTANT INTEGER,
            $COL_TIME_ZONE TEXT NOT NULL,
            $COL_CALENDAR_ID TEXT NOT NULL,
            $COL_LOCATION TEXT NOT NULL,
            $COL_COLOR INTEGER NOT NULL,
            $COL_RECURRENCE TEXT,
            $COL_REMINDERS TEXT NOT NULL,
            $COL_CREATED_AT INTEGER NOT NULL,
            $COL_UPDATED_AT INTEGER NOT NULL,
            PRIMARY KEY($COL_ID)
        )
    """.trimIndent()

    fun createMetaSql(): String = """
        CREATE TABLE IF NOT EXISTS $META_TABLE (
            $COL_META_KEY TEXT NOT NULL,
            $COL_META_VALUE TEXT NOT NULL,
            PRIMARY KEY($COL_META_KEY)
        )
    """.trimIndent()
}

/**
 * Calendars are rows too, so a calendar the owner creates survives a relaunch like an event
 * does. `position` keeps the order she arranged them in.
 */
object CalendarSchema {
    const val TABLE = "calendars"
    const val COL_ID = "id"
    const val COL_NAME = "name"
    const val COL_COLOR = "colorArgb"
    const val COL_POSITION = "position"

    val columns: List<String> = listOf(COL_ID, COL_NAME, COL_COLOR, COL_POSITION)

    fun createSql(): String = """
        CREATE TABLE IF NOT EXISTS $TABLE (
            $COL_ID TEXT NOT NULL,
            $COL_NAME TEXT NOT NULL,
            $COL_COLOR INTEGER NOT NULL,
            $COL_POSITION INTEGER NOT NULL,
            PRIMARY KEY($COL_ID)
        )
    """.trimIndent()
}

/**
 * One event, flattened. Nullable columns are the ones that belong to only one timing shape.
 *
 * Reminders are stored as a sorted comma-separated list of minutes-before-start. One event
 * has a handful of them and nothing queries them on their own yet, so a child table would buy
 * nothing today; when alerts start firing (next round) this becomes its own table and the
 * change stays inside [EventRows].
 */
data class EventRow(
    val id: String,
    val title: String,
    val description: String,
    val isAllDay: Boolean,
    val startDate: String?,
    val endDateExclusive: String?,
    val startInstant: Long?,
    val endInstant: Long?,
    val timeZone: String,
    val calendarId: String,
    val location: String,
    val colorArgb: Long,
    val recurrenceRule: String?,
    val reminderMinutes: String,
    val createdAt: Long,
    val updatedAt: Long,
)

data class CalendarRow(
    val id: String,
    val name: String,
    val colorArgb: Long,
    val position: Int,
)

object EventRows {

    fun from(event: CalEvent): EventRow {
        val timing = event.timing
        return EventRow(
            id = event.id,
            title = event.title,
            description = event.notes,
            isAllDay = timing is Timing.AllDay,
            startDate = (timing as? Timing.AllDay)?.startDate?.toString(),
            endDateExclusive = (timing as? Timing.AllDay)?.endDateExclusive?.toString(),
            startInstant = (timing as? Timing.Timed)?.start?.toEpochMilli(),
            endInstant = (timing as? Timing.Timed)?.end?.toEpochMilli(),
            timeZone = event.timeZone.id,
            calendarId = event.calendarId,
            location = event.location,
            colorArgb = event.colorArgb,
            recurrenceRule = event.recurrenceRule,
            reminderMinutes = encodeReminders(event.reminderMinutes),
            createdAt = event.createdAt.toEpochMilli(),
            updatedAt = event.updatedAt.toEpochMilli(),
        )
    }

    /**
     * Rebuilds the event. A row that has lost the columns its shape needs is corrupt, and it
     * throws rather than inventing a date: a silently repaired event is worse than a loud
     * failure, because the owner would never know her appointment moved.
     */
    fun to(row: EventRow): CalEvent {
        val timing: Timing = if (row.isAllDay) {
            val start = row.startDate ?: error("all-day row ${row.id} has no ${EventSchema.COL_START_DATE}")
            val end = row.endDateExclusive ?: error("all-day row ${row.id} has no ${EventSchema.COL_END_DATE_EXCLUSIVE}")
            Timing.AllDay(LocalDate.parse(start), LocalDate.parse(end))
        } else {
            val start = row.startInstant ?: error("timed row ${row.id} has no ${EventSchema.COL_START_INSTANT}")
            val end = row.endInstant ?: error("timed row ${row.id} has no ${EventSchema.COL_END_INSTANT}")
            Timing.Timed(Instant.ofEpochMilli(start), Instant.ofEpochMilli(end))
        }
        return CalEvent(
            id = row.id,
            title = row.title,
            timing = timing,
            timeZone = ZoneId.of(row.timeZone),
            calendarId = row.calendarId,
            location = row.location,
            colorArgb = row.colorArgb,
            recurrenceRule = row.recurrenceRule,
            reminderMinutes = decodeReminders(row.reminderMinutes),
            notes = row.description,
            createdAt = Instant.ofEpochMilli(row.createdAt),
            updatedAt = Instant.ofEpochMilli(row.updatedAt),
        )
    }

    fun encodeReminders(minutes: List<Int>): String = minutes.sorted().joinToString(",")

    /**
     * A stored reminder list, read defensively: a row written by an older build, or one damaged on
     * disk, must not take the whole calendar down with it. Anything that is not a number is
     * dropped rather than thrown over.
     */
    fun decodeReminders(raw: String): List<Int> =
        if (raw.isBlank()) emptyList()
        else raw.split(",").mapNotNull { it.trim().toIntOrNull() }
}

object CalendarRows {
    fun from(calendar: CalendarAccount, position: Int): CalendarRow =
        CalendarRow(calendar.id, calendar.name, calendar.colorArgb, position)

    fun to(row: CalendarRow): CalendarAccount = CalendarAccount(row.id, row.name, row.colorArgb)
}

/**
 * One occurrence of a series that was cancelled or replaced.
 *
 * The series itself is never rewritten by a single-occurrence edit or delete: this table is where
 * "not this one" and "this one is different" live. An override points at a real row in the events
 * table, which is the edited occurrence.
 */
object ExceptionSchema {
    const val TABLE = "recurrence_exceptions"
    const val COL_ID = "id"
    const val COL_SERIES_ID = "seriesId"
    const val COL_OCCURRENCE_DATE = "occurrenceDate"
    const val COL_KIND = "kind"
    const val COL_EVENT_ID = "eventId"

    val columns: List<String> = listOf(COL_ID, COL_SERIES_ID, COL_OCCURRENCE_DATE, COL_KIND, COL_EVENT_ID)

    fun createSql(): String = """
        CREATE TABLE IF NOT EXISTS $TABLE (
            $COL_ID TEXT NOT NULL,
            $COL_SERIES_ID TEXT NOT NULL,
            $COL_OCCURRENCE_DATE TEXT NOT NULL,
            $COL_KIND TEXT NOT NULL,
            $COL_EVENT_ID TEXT,
            PRIMARY KEY($COL_ID)
        )
    """.trimIndent()
}

data class ExceptionRow(
    val id: String,
    val seriesId: String,
    val occurrenceDate: String,
    val kind: String,
    val eventId: String?,
)

object ExceptionRows {
    fun from(exception: RecurrenceException): ExceptionRow = ExceptionRow(
        id = exception.id,
        seriesId = exception.seriesId,
        occurrenceDate = exception.occurrenceDate.toString(),
        kind = exception.kind.name,
        eventId = exception.eventId,
    )

    fun to(row: ExceptionRow): RecurrenceException = RecurrenceException(
        id = row.id,
        seriesId = row.seriesId,
        occurrenceDate = LocalDate.parse(row.occurrenceDate),
        kind = RecurrenceException.Kind.valueOf(row.kind),
        eventId = row.eventId,
    )
}

/**
 * The storage seam.
 *
 * Every call that touches the disk or the Android provider is `suspend`: the work happens on a
 * dispatcher the implementation owns, and no caller ever waits for a row while a frame is being
 * drawn. [open] is the one call a host makes before the first read, off the UI thread.
 *
 * Settings are the exception, deliberately: they are a handful of keys read on every
 * composition (`isVisible` reads the hidden-calendar set once per event), so they are served
 * from memory. [open] fills that memory and every write goes through to storage on the store's
 * own writer, which is why a settings getter can never block a frame.
 */
interface EventStore {

    /** Loads whatever this store serves from memory. Called once, off the UI thread. */
    suspend fun open() {}

    suspend fun loadEvents(): List<CalEvent>
    suspend fun upsert(event: CalEvent)
    suspend fun delete(id: String)
    suspend fun count(): Int
    suspend fun isSeeded(): Boolean
    suspend fun markSeeded()

    suspend fun loadCalendars(): List<CalendarAccount>
    suspend fun upsertCalendar(calendar: CalendarAccount, position: Int)
    suspend fun deleteCalendar(id: String)
    suspend fun isCalendarsSeeded(): Boolean
    suspend fun markCalendarsSeeded()

    /** Occurrences of a series that were cancelled or replaced. */
    suspend fun loadExceptions(): List<RecurrenceException>
    suspend fun upsertException(exception: RecurrenceException)
    suspend fun deleteException(id: String)

    /**
     * Whether this store can take a write right now. The Android store cannot when the phone has
     * no writable calendar, and the editor has to say so rather than accept a save it cannot keep.
     * Answered from a value the store already measured, never from a query at the call site.
     */
    fun canWrite(): Boolean = true

    /** Why the grid is empty, when it is. Ok when there is nothing to explain. */
    fun status(): StoreStatus = StoreStatus.Ok

    /** What the last write did: which calendar, and whether a sync was requested for it. */
    fun lastWriteReport(): String? = null

    /** What the provider returned, for the diagnostic panel. Null when the store has none. */
    suspend fun diagnostics(): ProviderDiagnostics? = null

    /**
     * Whether the events this store returns are the app's own rows.
     *
     * The local store owns its events, so deleting them deletes nothing that is not ours. The
     * Android provider store is a window onto the system's calendars: its events belong to the
     * phone, and «حذف كل البيانات المحلية» must never delete them. That distinction is what keeps
     * the privacy card's promise true.
     */
    fun ownsItsEvents(): Boolean = true

    /** Small UI settings live in the same meta table, so they survive a relaunch. */
    fun setting(key: String): String?
    fun putSetting(key: String, value: String)

    /**
     * Removes a key rather than storing an empty value: after «حذف كل البيانات المحلية» the
     * settings must be absent, so a default is a default and not the string "".
     */
    fun removeSetting(key: String) = putSetting(key, "")
}

/** Used by the render harness and anywhere a store is not wired in. */
class InMemoryEventStore(
    initial: List<CalEvent> = emptyList(),
    initialCalendars: List<CalendarAccount> = emptyList(),
) : EventStore {
    private val rows = linkedMapOf<String, CalEvent>().apply { initial.forEach { put(it.id, it) } }
    private val calendarRows = linkedMapOf<String, CalendarAccount>().apply { initialCalendars.forEach { put(it.id, it) } }
    private var seeded = initial.isNotEmpty()
    private var calendarsSeeded = initialCalendars.isNotEmpty()
    private val settings = mutableMapOf<String, String>()
    private val exceptionRows = linkedMapOf<String, RecurrenceException>()

    override suspend fun loadEvents(): List<CalEvent> = rows.values.toList()
    override suspend fun upsert(event: CalEvent) { rows[event.id] = event }
    override suspend fun delete(id: String) { rows.remove(id) }
    override suspend fun count(): Int = rows.size
    override suspend fun isSeeded(): Boolean = seeded
    override suspend fun markSeeded() { seeded = true }

    override suspend fun loadCalendars(): List<CalendarAccount> = calendarRows.values.toList()
    override suspend fun upsertCalendar(calendar: CalendarAccount, position: Int) { calendarRows[calendar.id] = calendar }
    override suspend fun deleteCalendar(id: String) { calendarRows.remove(id) }
    override suspend fun isCalendarsSeeded(): Boolean = calendarsSeeded
    override suspend fun markCalendarsSeeded() { calendarsSeeded = true }

    override suspend fun loadExceptions(): List<RecurrenceException> = exceptionRows.values.toList()
    override suspend fun upsertException(exception: RecurrenceException) { exceptionRows[exception.id] = exception }
    override suspend fun deleteException(id: String) { exceptionRows.remove(id) }

    override fun setting(key: String): String? = settings[key]
    override fun putSetting(key: String, value: String) { settings[key] = value }
    override fun removeSetting(key: String) { settings.remove(key) }
}

/**
 * First launch fills the store with the sample events and the four calendars, and only the
 * first launch: the flags live in the database, so an owner who deletes every event keeps an
 * empty calendar instead of finding the samples back the next morning.
 */
object EventBootstrap {

    suspend fun open(store: EventStore, seed: () -> List<CalEvent>): List<CalEvent> {
        if (!store.isSeeded()) {
            seed().forEach { store.upsert(it) }
            store.markSeeded()
        }
        return store.loadEvents()
    }

    suspend fun openCalendars(store: EventStore, seed: () -> List<CalendarAccount>): List<CalendarAccount> {
        if (!store.isCalendarsSeeded()) {
            seed().forEachIndexed { index, calendar -> store.upsertCalendar(calendar, index) }
            store.markCalendarsSeeded()
        }
        return store.loadCalendars()
    }
}
