package com.temzit.calender.data

import com.temzit.calender.calendar.RecurrenceException
import com.temzit.calender.model.CalEvent
import com.temzit.calender.model.CalendarAccount
import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import java.sql.ResultSet

/**
 * The same schema on a plain SQLite file, for the checks that run on the JVM.
 *
 * This is not a stand-in for Room: it executes the identical DDL from [EventSchema] against a
 * real SQLite database, through the same [EventRows] mapping, so a round-trip check here
 * proves the table, the columns and the mapper. The Android build uses Room over the same
 * columns, and the generated Room DDL is compared against this table's `PRAGMA table_info` in
 * the build log.
 */
class JdbcEventStore(private val file: File) : EventStore {

    // The harness drives these from a single thread and asserts immediately after each call, so
    // the work runs inline here rather than being handed to a pool. The app never uses this
    // store: Android's Room and provider stores are the ones that hop off the caller's thread.

    init {
        file.parentFile?.mkdirs()
        connect().use { c ->
            c.createStatement().use { s ->
                s.executeUpdate(EventSchema.createEventsSql())
                s.executeUpdate(EventSchema.createMetaSql())
                s.executeUpdate(CalendarSchema.createSql())
                s.executeUpdate(ExceptionSchema.createSql())
            }
        }
    }

    private fun connect(): Connection = DriverManager.getConnection("jdbc:sqlite:${file.absolutePath}")

    override suspend fun loadExceptions(): List<RecurrenceException> = connect().use { c ->
        c.prepareStatement("SELECT * FROM ${ExceptionSchema.TABLE}").use { ps ->
            ps.executeQuery().use { rs ->
                buildList {
                    while (rs.next()) {
                        add(
                            ExceptionRows.to(
                                ExceptionRow(
                                    id = rs.getString(ExceptionSchema.COL_ID),
                                    seriesId = rs.getString(ExceptionSchema.COL_SERIES_ID),
                                    occurrenceDate = rs.getString(ExceptionSchema.COL_OCCURRENCE_DATE),
                                    kind = rs.getString(ExceptionSchema.COL_KIND),
                                    eventId = rs.getString(ExceptionSchema.COL_EVENT_ID),
                                ),
                            ),
                        )
                    }
                }
            }
        }
    }

    override suspend fun upsertException(exception: RecurrenceException) {
        val row = ExceptionRows.from(exception)
        connect().use { c ->
            c.prepareStatement(
                "INSERT OR REPLACE INTO ${ExceptionSchema.TABLE} (" +
                    ExceptionSchema.columns.joinToString(", ") + ") VALUES (" +
                    ExceptionSchema.columns.joinToString(", ") { "?" } + ")",
            ).use { ps ->
                val values = listOf<Any?>(row.id, row.seriesId, row.occurrenceDate, row.kind, row.eventId)
                values.forEachIndexed { i, v -> ps.setObject(i + 1, v) }
                ps.executeUpdate()
            }
        }
    }

    override suspend fun deleteException(id: String) {
        connect().use { c ->
            c.prepareStatement("DELETE FROM ${ExceptionSchema.TABLE} WHERE ${ExceptionSchema.COL_ID} = ?").use { ps ->
                ps.setString(1, id)
                ps.executeUpdate()
            }
        }
    }

    override suspend fun loadEvents(): List<CalEvent> = connect().use { c ->
        c.prepareStatement(
            "SELECT * FROM ${EventSchema.TABLE} ORDER BY ${EventSchema.COL_CREATED_AT} ASC, ${EventSchema.COL_ID} ASC",
        ).use { ps ->
            ps.executeQuery().use { rs ->
                buildList { while (rs.next()) add(EventRows.to(readRow(rs))) }
            }
        }
    }

    override suspend fun upsert(event: CalEvent) {
        val row = EventRows.from(event)
        connect().use { c ->
            c.prepareStatement(
                "INSERT OR REPLACE INTO ${EventSchema.TABLE} (" +
                    EventSchema.columns.joinToString(", ") + ") VALUES (" +
                    EventSchema.columns.joinToString(", ") { "?" } + ")",
            ).use { ps ->
                val values = listOf<Any?>(
                    row.id, row.title, row.description, if (row.isAllDay) 1 else 0,
                    row.startDate, row.endDateExclusive, row.startInstant, row.endInstant,
                    row.timeZone, row.calendarId, row.location, row.colorArgb,
                    row.recurrenceRule, row.reminderMinutes, row.createdAt, row.updatedAt,
                )
                values.forEachIndexed { i, v -> ps.setObject(i + 1, v) }
                ps.executeUpdate()
            }
        }
    }

    override suspend fun delete(id: String) {
        connect().use { c ->
            c.prepareStatement("DELETE FROM ${EventSchema.TABLE} WHERE ${EventSchema.COL_ID} = ?").use { ps ->
                ps.setString(1, id)
                ps.executeUpdate()
            }
        }
    }

    override suspend fun count(): Int = connect().use { c ->
        c.prepareStatement("SELECT COUNT(*) FROM ${EventSchema.TABLE}").use { ps ->
            ps.executeQuery().use { rs -> rs.next(); rs.getInt(1) }
        }
    }

    override suspend fun isSeeded(): Boolean = connect().use { c ->
        c.prepareStatement(
            "SELECT ${EventSchema.COL_META_VALUE} FROM ${EventSchema.META_TABLE} WHERE ${EventSchema.COL_META_KEY} = ?",
        ).use { ps ->
            ps.setString(1, EventSchema.SEEDED_KEY)
            ps.executeQuery().use { rs -> rs.next() && rs.getString(1) == "1" }
        }
    }

    override suspend fun markSeeded() {
        connect().use { c ->
            c.prepareStatement(
                "INSERT OR REPLACE INTO ${EventSchema.META_TABLE} (${EventSchema.COL_META_KEY}, ${EventSchema.COL_META_VALUE}) VALUES (?, ?)",
            ).use { ps ->
                ps.setString(1, EventSchema.SEEDED_KEY)
                ps.setString(2, "1")
                ps.executeUpdate()
            }
        }
    }

    // ---- calendars ----

    override suspend fun loadCalendars(): List<CalendarAccount> = connect().use { c ->
        c.prepareStatement("SELECT * FROM ${CalendarSchema.TABLE} ORDER BY ${CalendarSchema.COL_POSITION} ASC").use { ps ->
            ps.executeQuery().use { rs ->
                buildList {
                    while (rs.next()) {
                        add(
                            CalendarRows.to(
                                CalendarRow(
                                    id = rs.getString(CalendarSchema.COL_ID),
                                    name = rs.getString(CalendarSchema.COL_NAME),
                                    colorArgb = rs.getLong(CalendarSchema.COL_COLOR),
                                    position = rs.getInt(CalendarSchema.COL_POSITION),
                                ),
                            ),
                        )
                    }
                }
            }
        }
    }

    override suspend fun upsertCalendar(calendar: CalendarAccount, position: Int) {
        val row = CalendarRows.from(calendar, position)
        connect().use { c ->
            c.prepareStatement(
                "INSERT OR REPLACE INTO ${CalendarSchema.TABLE} (" +
                    CalendarSchema.columns.joinToString(", ") + ") VALUES (?, ?, ?, ?)",
            ).use { ps ->
                ps.setString(1, row.id)
                ps.setString(2, row.name)
                ps.setLong(3, row.colorArgb)
                ps.setInt(4, row.position)
                ps.executeUpdate()
            }
        }
    }

    override suspend fun deleteCalendar(id: String) {
        connect().use { c ->
            c.prepareStatement("DELETE FROM ${CalendarSchema.TABLE} WHERE ${CalendarSchema.COL_ID} = ?").use { ps ->
                ps.setString(1, id)
                ps.executeUpdate()
            }
        }
    }

    override suspend fun isCalendarsSeeded(): Boolean = connect().use { c ->
        c.prepareStatement(
            "SELECT ${EventSchema.COL_META_VALUE} FROM ${EventSchema.META_TABLE} WHERE ${EventSchema.COL_META_KEY} = ?",
        ).use { ps ->
            ps.setString(1, EventSchema.CALENDARS_SEEDED_KEY)
            ps.executeQuery().use { rs -> rs.next() && rs.getString(1) == "1" }
        }
    }

    override suspend fun markCalendarsSeeded() {
        connect().use { c ->
            c.prepareStatement(
                "INSERT OR REPLACE INTO ${EventSchema.META_TABLE} (${EventSchema.COL_META_KEY}, ${EventSchema.COL_META_VALUE}) VALUES (?, ?)",
            ).use { ps ->
                ps.setString(1, EventSchema.CALENDARS_SEEDED_KEY)
                ps.setString(2, "1")
                ps.executeUpdate()
            }
        }
    }

    override fun setting(key: String): String? = connect().use { c ->
        c.prepareStatement(
            "SELECT ${EventSchema.COL_META_VALUE} FROM ${EventSchema.META_TABLE} WHERE ${EventSchema.COL_META_KEY} = ?",
        ).use { ps ->
            ps.setString(1, key)
            ps.executeQuery().use { rs -> if (rs.next()) rs.getString(1) else null }
        }
    }

    override fun putSetting(key: String, value: String) {
        connect().use { c ->
            c.prepareStatement(
                "INSERT OR REPLACE INTO ${EventSchema.META_TABLE} (${EventSchema.COL_META_KEY}, ${EventSchema.COL_META_VALUE}) VALUES (?, ?)",
            ).use { ps ->
                ps.setString(1, key)
                ps.setString(2, value)
                ps.executeUpdate()
            }
        }
    }

    /** For the schema check: name to declared type, as SQLite reports it. */
    fun calendarColumnTypes(): List<Pair<String, String>> = connect().use { c ->
        c.createStatement().use { s ->
            s.executeQuery("PRAGMA table_info(${CalendarSchema.TABLE})").use { rs ->
                buildList { while (rs.next()) add(rs.getString("name") to rs.getString("type")) }
            }
        }
    }

    /** One row exactly as stored, for checks that care about the columns rather than the event. */
    fun rawRow(id: String): EventRow? = connect().use { c ->
        c.prepareStatement("SELECT * FROM ${EventSchema.TABLE} WHERE ${EventSchema.COL_ID} = ?").use { ps ->
            ps.setString(1, id)
            ps.executeQuery().use { rs -> if (rs.next()) readRow(rs) else null }
        }
    }

    /** For the schema check: name to declared type, as SQLite reports it. */
    fun columnTypes(): List<Pair<String, String>> = connect().use { c ->
        c.createStatement().use { s ->
            s.executeQuery("PRAGMA table_info(${EventSchema.TABLE})").use { rs ->
                buildList {
                    while (rs.next()) add(rs.getString("name") to rs.getString("type"))
                }
            }
        }
    }

    private fun readRow(rs: ResultSet): EventRow = EventRow(
        id = rs.getString(EventSchema.COL_ID),
        title = rs.getString(EventSchema.COL_TITLE),
        description = rs.getString(EventSchema.COL_DESCRIPTION),
        isAllDay = rs.getInt(EventSchema.COL_IS_ALL_DAY) != 0,
        startDate = rs.getString(EventSchema.COL_START_DATE),
        endDateExclusive = rs.getString(EventSchema.COL_END_DATE_EXCLUSIVE),
        startInstant = rs.getLong(EventSchema.COL_START_INSTANT).takeUnless { rs.wasNull() },
        endInstant = rs.getLong(EventSchema.COL_END_INSTANT).takeUnless { rs.wasNull() },
        timeZone = rs.getString(EventSchema.COL_TIME_ZONE),
        calendarId = rs.getString(EventSchema.COL_CALENDAR_ID),
        location = rs.getString(EventSchema.COL_LOCATION),
        colorArgb = rs.getLong(EventSchema.COL_COLOR),
        recurrenceRule = rs.getString(EventSchema.COL_RECURRENCE),
        reminderMinutes = rs.getString(EventSchema.COL_REMINDERS),
        createdAt = rs.getLong(EventSchema.COL_CREATED_AT),
        updatedAt = rs.getLong(EventSchema.COL_UPDATED_AT),
    )
}
