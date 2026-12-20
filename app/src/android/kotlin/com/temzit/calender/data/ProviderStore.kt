package com.temzit.calender.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.provider.CalendarContract
import com.temzit.calender.calendar.ProviderInstanceRow
import com.temzit.calender.calendar.ProviderMapping
import com.temzit.calender.model.CalEvent
import com.temzit.calender.model.CalendarAccount
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId

/**
 * The Android calendar provider as a store.
 *
 * Reads go through Instances, so a recurring event arrives as the occurrences it actually has
 * rather than as one row on its dtstart. Writes go to Events with the provider's own semantics:
 * all-day rows carry UTC midnight and an exclusive dtend, and every row carries eventTimezone.
 *
 * Only visible calendars are read, which is the same set the system's own apps show, and settings
 * stay in the local store because they belong to the app rather than to the provider.
 */
class ProviderEventStore(
    private val context: Context,
    private val settings: EventStore,
    private val zone: ZoneId = ZoneId.systemDefault(),
) : EventStore {

    private val resolver get() = context.contentResolver

    private var lastStatus: StoreStatus = StoreStatus.Ok

    private var lastWrite: String? = null

    /**
     * Whether the editor may offer a save. Measured when the store opens and whenever the
     * calendars are read, never by querying the provider from a getter: `canWrite()` is read
     * during composition, and a provider query there is the UI thread blocking on a cursor.
     */
    @Volatile
    private var writableKnown: Boolean = true

    override suspend fun open() {
        settings.open()
        withContext(Dispatchers.IO) { writableKnown = writableCalendars().isNotEmpty() }
    }

    override fun lastWriteReport(): String? = lastWrite

    override fun status(): StoreStatus = lastStatus

    override suspend fun loadEvents(): List<CalEvent> = withContext(Dispatchers.IO) {
        // A denied permission and an empty provider both produce an empty cursor, so they are
        // separated here, before any query runs.
        val granted = context.checkSelfPermission(android.Manifest.permission.READ_CALENDAR) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!granted) {
            lastStatus = StoreStatus.NoPermission
            return@withContext emptyList()
        }
        if (loadCalendars().isEmpty()) {
            lastStatus = StoreStatus.NoCalendars
            return@withContext emptyList()
        }
        val window = com.temzit.calender.data.InstancesWindow.around(LocalDate.now(zone), zone)
        val from = window.fromMillis
        val to = window.toMillis
        // The instance rows come first, so the reminders can be read for exactly the events in
        // the window instead of for every event on the phone.
        val rows = mutableListOf<ProviderInstanceRow>()
        val colors = loadCalendars().associate { it.id to it.colorArgb }
        val events = mutableListOf<CalEvent>()
        val projection = arrayOf(
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances._ID,
            CalendarContract.Instances.CALENDAR_ID,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.DESCRIPTION,
            CalendarContract.Instances.EVENT_LOCATION,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.EVENT_TIMEZONE,
        )
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon()
            .appendPath(window.fromMillis.toString())
            .appendPath(window.toMillis.toString())
            .build()
        val failure = runCatching {
            resolver.query(uri, projection, null, null, "${CalendarContract.Instances.BEGIN} ASC")?.use { cursor ->
                while (cursor.moveToNext()) {
                    val eventId = cursor.getLong(0)
                    val calendarId = cursor.getLong(2)
                    rows += ProviderInstanceRow(
                        instanceId = cursor.getLong(1),
                        eventId = eventId,
                        calendarId = calendarId,
                        title = cursor.getString(3).orEmpty(),
                        description = cursor.getString(4),
                        location = cursor.getString(5),
                        begin = cursor.getLong(6),
                        end = cursor.getLong(7),
                        allDay = cursor.getInt(8) == 1,
                        eventTimeZone = cursor.getString(9).orEmpty(),
                        reminderMinutes = emptyList(),
                    )
                }
            }
        }.exceptionOrNull()
        val reminders = remindersByEvent(rows.map { it.eventId }.toSet())
        rows.forEach { row ->
            events += ProviderMapping.occurrence(
                row.copy(reminderMinutes = reminders[row.eventId].orEmpty()),
                zone,
                colors["provider-cal-${row.calendarId}"] ?: 0xFFFF3B30,
            )
        }
        lastStatus = when {
            failure != null -> StoreStatus.Failed(failure.message ?: failure::class.java.simpleName)
            events.isEmpty() -> StoreStatus.NoEventsInWindow
            else -> StoreStatus.Ok
        }
        events
    }

    /**
     * The reminders of the events actually in the window, in one query rather than one per event.
     * It used to read the whole Reminders table — every event on the phone, in every calendar,
     * whether the window contained it or not.
     */
    private fun remindersByEvent(eventIds: Collection<Long>): Map<Long, List<Int>> {
        if (eventIds.isEmpty()) return emptyMap()
        val out = mutableMapOf<Long, MutableList<Int>>()
        val projection = arrayOf(CalendarContract.Reminders.EVENT_ID, CalendarContract.Reminders.MINUTES)
        val selection = eventIds.chunked(400).joinToString(" OR ") { chunk ->
            "${CalendarContract.Reminders.EVENT_ID} IN (${chunk.joinToString(",")})"
        }
        runCatching {
            resolver.query(CalendarContract.Reminders.CONTENT_URI, projection, selection, null, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    out.getOrPut(cursor.getLong(0)) { mutableListOf() } += cursor.getInt(1)
                }
            }
        }
        return out
    }

    override suspend fun loadCalendars(): List<CalendarAccount> = withContext(Dispatchers.IO) {
        val out = mutableListOf<CalendarAccount>()
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.CALENDAR_COLOR,
            CalendarContract.Calendars.ACCOUNT_NAME,
        )
        // Every calendar she has, not only the ones the provider marks visible: a Google calendar
        // that is not flagged visible would otherwise vanish from the list and take its events with
        // it. Deleted rows are the only ones excluded.
        // NULL-safe: a sync adapter's row commonly leaves deleted NULL, and «deleted = 0» would
        // drop it before we ever saw it.
        val selection = com.temzit.calender.data.NullSafeFilter.zeroOrNull(CalendarContract.Calendars.DELETED)
        runCatching {
            resolver.query(CalendarContract.Calendars.CONTENT_URI, projection, selection, null, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(0)
                    if (id <= 0L) continue
                    out += CalendarAccount(
                        id = "provider-cal-$id",
                        name = com.temzit.calender.data.CalendarNames.humanise(cursor.getString(1)),
                        colorArgb = 0xFF000000L or (cursor.getInt(2).toLong() and 0xFFFFFFL),
                        account = com.temzit.calender.data.CalendarNames.humanise(cursor.getString(3)),
                    )
                }
            }
        }
        out
    }

    /** The calendars this app may write to, primary first: what the editor offers. */
    fun writableCalendars(): List<CalendarAccount> {
        val out = mutableListOf<Pair<Int, CalendarAccount>>()
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.CALENDAR_COLOR,
            CalendarContract.Calendars.IS_PRIMARY,
            CalendarContract.Calendars.ACCOUNT_NAME,
        )
        val selection = com.temzit.calender.data.NullSafeFilter.and(
            com.temzit.calender.data.NullSafeFilter.zeroOrNull(CalendarContract.Calendars.DELETED),
            "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ${CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR}",
        )
        runCatching {
            resolver.query(CalendarContract.Calendars.CONTENT_URI, projection, selection, null, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(0)
                    if (id <= 0L) continue
                    val rank = if (cursor.getInt(3) == 1) 0 else 1
                    out += rank to CalendarAccount(
                        id = "provider-cal-$id",
                        name = com.temzit.calender.data.CalendarNames.humanise(cursor.getString(1)),
                        colorArgb = 0xFF000000L or (cursor.getInt(2).toLong() and 0xFFFFFFL),
                        account = com.temzit.calender.data.CalendarNames.humanise(cursor.getString(4)),
                    )
                }
            }
        }
        val calendars = out.sortedBy { it.first }.map { it.second }
        writableKnown = calendars.isNotEmpty()
        return calendars
    }

    private fun providerCalendarId(calendarId: String): Long? =
        calendarId.removePrefix("provider-cal-").toLongOrNull()

    override suspend fun upsert(event: CalEvent) = withContext(Dispatchers.IO) {
        // No fallback: an event whose calendar is unknown is not written anywhere. Picking the
        // first writable calendar would put her event in an account she did not choose. The reason
        // is recorded rather than swallowed, because a silent return here is an event that exists
        // only in the app's memory and looks saved.
        val calendarId = providerCalendarId(event.calendarId)
        if (calendarId == null) {
            lastWrite = "لم يُكتب الحدث: التقويم المختار «${event.calendarId}» ليس تقويم أندرويد معروفاً."
            return@withContext
        }
        val row = ProviderMapping.toRow(event, calendarId)
        // Built from the audited column list in ProviderColumns: the provider sets DIRTY itself on
        // insert, and writing it from here throws «Only sync adapters may write to dirty».
        val values = ContentValues()
        ProviderColumns.eventWrite.forEach { column ->
            when (column) {
                "calendar_id" -> values.put(CalendarContract.Events.CALENDAR_ID, calendarId)
                "title" -> values.put(CalendarContract.Events.TITLE, row.title)
                "description" -> values.put(CalendarContract.Events.DESCRIPTION, row.description)
                "eventLocation" -> values.put(CalendarContract.Events.EVENT_LOCATION, row.location)
                "dtstart" -> values.put(CalendarContract.Events.DTSTART, row.dtStart)
                "dtend" -> values.put(CalendarContract.Events.DTEND, row.dtEnd)
                "allDay" -> values.put(CalendarContract.Events.ALL_DAY, if (row.allDay) 1 else 0)
                "eventTimezone" -> values.put(CalendarContract.Events.EVENT_TIMEZONE, row.eventTimeZone)
                "rrule" -> values.put(CalendarContract.Events.RRULE, row.rrule)
            }
        }
        val existing = ProviderMapping.Ids.resolve(event.id) { settings.setting(it) }
        // The grant can be taken away while the app is open, and the provider answers that with a
        // SecurityException. It lands here as a failed write with a reason, not as a crash.
        val writeFailure = runCatching {
            if (existing != null) {
                resolver.update(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, existing), values, null, null)
                existing
            } else {
                val uri = resolver.insert(CalendarContract.Events.CONTENT_URI, values)
                uri?.let { ContentUris.parseId(it) }
            }
        }
        val failure = writeFailure.exceptionOrNull()
        if (failure != null) {
            lastWrite = "لم يُكتب الحدث: ${failure.message ?: failure::class.java.simpleName}"
            return@withContext
        }
        val eventId = writeFailure.getOrNull()
        if (eventId == null) {
            lastWrite = "لم يُكتب الحدث: المزوّد رفض الإدراج."
            return@withContext
        }
        // Remember which provider row this event is, so a later edit, delete or undo finds it
        // instead of writing a second row for the same event.
        settings.putSetting(ProviderMapping.Ids.key(event.id), eventId.toString())
        writeReminders(eventId, row.reminderMinutes)
        lastWrite = requestSync(calendarId, eventId)
    }

    /**
     * Asks the account that owns the calendar to sync CalendarContract, so the row she just wrote
     * leaves the phone. A local calendar has no account to sync and needs none, and a device
     * without a calendar sync adapter must not turn a saved event into an error.
     */
    private fun requestSync(calendarId: Long, eventId: Long): String {
        val account = runCatching {
            resolver.query(
                ContentUris.withAppendedId(CalendarContract.Calendars.CONTENT_URI, calendarId),
                arrayOf(CalendarContract.Calendars.ACCOUNT_NAME, CalendarContract.Calendars.ACCOUNT_TYPE),
                null, null, null,
            )?.use { c -> if (c.moveToFirst()) c.getString(0) to c.getString(1) else null }
        }.getOrNull()
        val where = "كُتب في تقويم #$calendarId (${account?.second ?: "?"})"
        if (account == null) return "$where · المزامنة: لم يُعرف الحساب"
        if (account.second == CalendarContract.ACCOUNT_TYPE_LOCAL) {
            return "$where · المزامنة: لا يلزم، تقويم محلي"
        }
        val extras = android.os.Bundle().apply {
            putBoolean(android.content.ContentResolver.SYNC_EXTRAS_MANUAL, true)
            putBoolean(android.content.ContentResolver.SYNC_EXTRAS_EXPEDITED, true)
        }
        val failure = runCatching {
            android.content.ContentResolver.requestSync(
                android.accounts.Account(account.first, account.second),
                CalendarContract.AUTHORITY,
                extras,
            )
        }.exceptionOrNull()
        return if (failure == null) {
            "$where · طُلب من ${account.first} أن يزامن (الحدث #$eventId)"
        } else {
            "$where · المزامنة لم تُطلب: ${failure.message ?: failure::class.java.simpleName}"
        }
    }

    private fun writeReminders(eventId: Long, minutes: List<Int>) = runCatching {
        resolver.delete(
            CalendarContract.Reminders.CONTENT_URI,
            "${CalendarContract.Reminders.EVENT_ID} = ?",
            arrayOf(eventId.toString()),
        )
        minutes.forEach { m ->
            val values = ContentValues().apply {
                put(CalendarContract.Reminders.EVENT_ID, eventId)
                put(CalendarContract.Reminders.MINUTES, m)
                put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT)
            }
            runCatching { resolver.insert(CalendarContract.Reminders.CONTENT_URI, values) }
        }
    }

    override suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        // An event created in this app has our own id, not the provider's: without the mapping the
        // delete reached nothing and the event came back on the next read.
        val providerId = ProviderMapping.Ids.resolve(id) { settings.setting(it) } ?: return@withContext
        runCatching {
            resolver.delete(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, providerId), null, null)
        }
        settings.putSetting(ProviderMapping.Ids.key(id), "")
    }

    // A count is a count: this used to read every instance row and the reminders of each one, on
    // the thread that asked, only to take the size of the list.
    override suspend fun count(): Int = withContext(Dispatchers.IO) { runCatching {
        resolver.query(CalendarContract.Events.CONTENT_URI, arrayOf(CalendarContract.Events._ID), null, null, null)
            ?.use { it.count } ?: 0
    }.getOrDefault(0) }

    override fun canWrite(): Boolean = writableKnown

    /**
     * The numbers behind a missing calendar. Each count is measured at a different stage of the
     * same query, so a row that the provider has but we drop is visible as a drop between two
     * numbers rather than a matter of opinion.
     */
    override suspend fun diagnostics(): ProviderDiagnostics? = withContext(Dispatchers.IO) {
        val readGranted = context.checkSelfPermission(android.Manifest.permission.READ_CALENDAR) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        val writeGranted = context.checkSelfPermission(android.Manifest.permission.WRITE_CALENDAR) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.ACCOUNT_TYPE,
            CalendarContract.Calendars.VISIBLE,
            CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL,
            CalendarContract.Calendars.SYNC_EVENTS,
            CalendarContract.Calendars.DELETED,
        )
        // The unfiltered count first: if this is 1, no filter of ours removed anything.
        fun count(selection: String?): Int = runCatching {
            resolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                arrayOf(CalendarContract.Calendars._ID),
                selection, null, null,
            )?.use { it.count } ?: 0
        }.getOrDefault(0)
        val raw = count(null)
        val visibleCount = count(com.temzit.calender.data.NullSafeFilter.oneOrNull(CalendarContract.Calendars.VISIBLE))
        val notDeletedCount = count(com.temzit.calender.data.NullSafeFilter.zeroOrNull(CalendarContract.Calendars.DELETED))
        val both = count(
            com.temzit.calender.data.NullSafeFilter.and(
                com.temzit.calender.data.NullSafeFilter.oneOrNull(CalendarContract.Calendars.VISIBLE),
                com.temzit.calender.data.NullSafeFilter.zeroOrNull(CalendarContract.Calendars.DELETED),
            ),
        )
        var kept = 0
        val rows = mutableListOf<ProviderDiagnostics.CalendarRow>()
        runCatching {
            resolver.query(CalendarContract.Calendars.CONTENT_URI, projection, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    if (id > 0L) kept++
                    if (rows.size < 12) {
                        rows += ProviderDiagnostics.CalendarRow(
                            id = id,
                            name = c.getString(1).orEmpty(),
                            account = c.getString(2).orEmpty(),
                            accountType = c.getString(3).orEmpty(),
                            visible = if (c.isNull(4)) null else c.getInt(4),
                            accessLevel = c.getInt(5),
                            syncEvents = if (c.isNull(6)) null else c.getInt(6),
                            deleted = if (c.isNull(7)) null else c.getInt(7),
                        )
                    }
                }
            }
        }
        val window = com.temzit.calender.data.InstancesWindow.around(LocalDate.now(zone), zone)
        var instances = 0
        var unmatched = 0
        val known = loadCalendars().mapNotNull { providerCalendarId(it.id) }.toSet()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon()
            .appendPath(window.fromMillis.toString())
            .appendPath(window.toMillis.toString())
            .build()
        val perCalendar = mutableMapOf<Long, Int>()
        // The Events table is the calendar's own row set, before the provider expands anything.
        // If it has rows and Instances has none, the expansion or the window is at fault; if it is
        // empty too, the calendar holds no events and no query can show them.
        val eventsPerCalendar = mutableMapOf<Long, Int>()
        runCatching {
            resolver.query(
                CalendarContract.Events.CONTENT_URI,
                arrayOf(CalendarContract.Events._ID, CalendarContract.Events.CALENDAR_ID),
                null, null, null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val calId = c.getLong(1)
                    eventsPerCalendar[calId] = (eventsPerCalendar[calId] ?: 0) + 1
                }
            }
        }
        runCatching {
            resolver.query(
                uri,
                arrayOf(CalendarContract.Instances._ID, CalendarContract.Instances.CALENDAR_ID),
                null, null, null,
            )?.use { c ->
                while (c.moveToNext()) {
                    instances++
                    val calId = c.getLong(1)
                    perCalendar[calId] = (perCalendar[calId] ?: 0) + 1
                    if (calId !in known) unmatched++
                }
            }
        }
        ProviderDiagnostics(
            readGranted = readGranted,
            writeGranted = writeGranted,
            calendarsRaw = raw,
            calendarsVisible = visibleCount,
            calendarsNotDeleted = notDeletedCount,
            calendarsBoth = both,
            calendarsKept = kept,
            writable = writableCalendars().size,
            rows = rows,
            instances = instances,
            instancesUnmatched = unmatched,
            windowFrom = LocalDate.now(zone).minusYears(1).toString(),
            windowTo = LocalDate.now(zone).plusYears(2).toString(),
            instancesByCalendar = perCalendar.toMap(),
            eventsByCalendar = eventsPerCalendar.toMap(),
            providerPackage = runCatching {
                context.packageManager.resolveContentProvider(CalendarContract.AUTHORITY, 0)?.packageName
            }.getOrNull().orEmpty(),
            providerVersion = runCatching {
                val pkg = context.packageManager.resolveContentProvider(CalendarContract.AUTHORITY, 0)?.packageName
                pkg?.let { context.packageManager.getPackageInfo(it, 0).versionName }.orEmpty()
            }.getOrNull().orEmpty(),
            requestedNames = com.temzit.calender.PermissionLog.requestedLine(),
            permissionResults = com.temzit.calender.PermissionLog.resultsLine(),
            permissionAttempts = com.temzit.calender.PermissionLog.attempts,
        )
    }

    // The provider owns seeding, recurrence exceptions and visibility; the app's local flags have
    // no meaning here, so they are inert rather than fake.
    override suspend fun isSeeded(): Boolean = true
    override suspend fun markSeeded() {}
    override suspend fun upsertCalendar(calendar: CalendarAccount, position: Int) {}
    override suspend fun deleteCalendar(id: String) {}

    /** These events are the phone's, not ours: a local-data deletion must not touch them. */
    override fun ownsItsEvents(): Boolean = false
    override suspend fun isCalendarsSeeded(): Boolean = true
    override suspend fun markCalendarsSeeded() {}
    override suspend fun loadExceptions(): List<com.temzit.calender.calendar.RecurrenceException> = emptyList()
    override suspend fun upsertException(exception: com.temzit.calender.calendar.RecurrenceException) {}
    override suspend fun deleteException(id: String) {}

    override fun setting(key: String): String? = settings.setting(key)
    override fun putSetting(key: String, value: String) = settings.putSetting(key, value)
}
