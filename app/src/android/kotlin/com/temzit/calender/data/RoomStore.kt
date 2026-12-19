package com.temzit.calender.data

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.temzit.calender.calendar.RecurrenceException
import com.temzit.calender.model.CalEvent
import com.temzit.calender.model.CalendarAccount
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

/**
 * The Room side of [EventSchema] and [CalendarSchema]. Every column name and every column's
 * nullability is taken from the shared schema objects, so the Android tables and the tables
 * the JVM checks exercise cannot drift apart without the build failing.
 */
@Entity(tableName = EventSchema.TABLE)
data class EventEntity(
    @PrimaryKey @ColumnInfo(name = EventSchema.COL_ID) val id: String,
    @ColumnInfo(name = EventSchema.COL_TITLE) val title: String,
    @ColumnInfo(name = EventSchema.COL_DESCRIPTION) val description: String,
    @ColumnInfo(name = EventSchema.COL_IS_ALL_DAY) val isAllDay: Boolean,
    @ColumnInfo(name = EventSchema.COL_START_DATE) val startDate: String?,
    @ColumnInfo(name = EventSchema.COL_END_DATE_EXCLUSIVE) val endDateExclusive: String?,
    @ColumnInfo(name = EventSchema.COL_START_INSTANT) val startInstant: Long?,
    @ColumnInfo(name = EventSchema.COL_END_INSTANT) val endInstant: Long?,
    @ColumnInfo(name = EventSchema.COL_TIME_ZONE) val timeZone: String,
    @ColumnInfo(name = EventSchema.COL_CALENDAR_ID) val calendarId: String,
    @ColumnInfo(name = EventSchema.COL_LOCATION) val location: String,
    @ColumnInfo(name = EventSchema.COL_COLOR) val colorArgb: Long,
    @ColumnInfo(name = EventSchema.COL_RECURRENCE) val recurrenceRule: String?,
    @ColumnInfo(name = EventSchema.COL_REMINDERS) val reminderMinutes: String,
    @ColumnInfo(name = EventSchema.COL_CREATED_AT) val createdAt: Long,
    @ColumnInfo(name = EventSchema.COL_UPDATED_AT) val updatedAt: Long,
) {
    fun toRow(): EventRow = EventRow(
        id = id,
        title = title,
        description = description,
        isAllDay = isAllDay,
        startDate = startDate,
        endDateExclusive = endDateExclusive,
        startInstant = startInstant,
        endInstant = endInstant,
        timeZone = timeZone,
        calendarId = calendarId,
        location = location,
        colorArgb = colorArgb,
        recurrenceRule = recurrenceRule,
        reminderMinutes = reminderMinutes,
        createdAt = createdAt,
        updatedAt = updatedAt,
    )

    companion object {
        fun from(row: EventRow): EventEntity = EventEntity(
            id = row.id,
            title = row.title,
            description = row.description,
            isAllDay = row.isAllDay,
            startDate = row.startDate,
            endDateExclusive = row.endDateExclusive,
            startInstant = row.startInstant,
            endInstant = row.endInstant,
            timeZone = row.timeZone,
            calendarId = row.calendarId,
            location = row.location,
            colorArgb = row.colorArgb,
            recurrenceRule = row.recurrenceRule,
            reminderMinutes = row.reminderMinutes,
            createdAt = row.createdAt,
            updatedAt = row.updatedAt,
        )
    }
}

@Entity(tableName = CalendarSchema.TABLE)
data class CalendarEntity(
    @PrimaryKey @ColumnInfo(name = CalendarSchema.COL_ID) val id: String,
    @ColumnInfo(name = CalendarSchema.COL_NAME) val name: String,
    @ColumnInfo(name = CalendarSchema.COL_COLOR) val colorArgb: Long,
    @ColumnInfo(name = CalendarSchema.COL_POSITION) val position: Int,
) {
    fun toRow(): CalendarRow = CalendarRow(id, name, colorArgb, position)

    companion object {
        fun from(row: CalendarRow): CalendarEntity = CalendarEntity(row.id, row.name, row.colorArgb, row.position)
    }
}

@Entity(tableName = ExceptionSchema.TABLE)
data class RecurrenceExceptionEntity(
    @PrimaryKey @ColumnInfo(name = ExceptionSchema.COL_ID) val id: String,
    @ColumnInfo(name = ExceptionSchema.COL_SERIES_ID) val seriesId: String,
    @ColumnInfo(name = ExceptionSchema.COL_OCCURRENCE_DATE) val occurrenceDate: String,
    @ColumnInfo(name = ExceptionSchema.COL_KIND) val kind: String,
    @ColumnInfo(name = ExceptionSchema.COL_EVENT_ID) val eventId: String?,
) {
    fun toRow(): ExceptionRow = ExceptionRow(id, seriesId, occurrenceDate, kind, eventId)

    companion object {
        fun from(row: ExceptionRow): RecurrenceExceptionEntity =
            RecurrenceExceptionEntity(row.id, row.seriesId, row.occurrenceDate, row.kind, row.eventId)
    }
}

/** One row, key/value: it holds the seeded flags and nothing else yet. */
@Entity(tableName = EventSchema.META_TABLE)
data class MetaEntity(
    @PrimaryKey @ColumnInfo(name = EventSchema.COL_META_KEY) val metaKey: String,
    @ColumnInfo(name = EventSchema.COL_META_VALUE) val metaValue: String,
)

@Dao
interface EventDao {

    @Query("SELECT * FROM ${EventSchema.TABLE} ORDER BY ${EventSchema.COL_CREATED_AT} ASC")
    suspend fun all(): List<EventEntity>

    @Upsert
    suspend fun upsert(event: EventEntity)

    @Query("DELETE FROM ${EventSchema.TABLE} WHERE ${EventSchema.COL_ID} = :id")
    suspend fun deleteById(id: String)

    @Query("SELECT COUNT(*) FROM ${EventSchema.TABLE}")
    suspend fun count(): Int

    @Query("SELECT COUNT(*) FROM ${EventSchema.TABLE} WHERE ${EventSchema.COL_CALENDAR_ID} = :calendarId")
    suspend fun countInCalendar(calendarId: String): Int

    @Query("SELECT * FROM ${CalendarSchema.TABLE} ORDER BY ${CalendarSchema.COL_POSITION} ASC")
    suspend fun calendars(): List<CalendarEntity>

    @Upsert
    suspend fun upsertCalendar(calendar: CalendarEntity)

    @Query("DELETE FROM ${CalendarSchema.TABLE} WHERE ${CalendarSchema.COL_ID} = :id")
    suspend fun deleteCalendar(id: String)

    @Query("SELECT * FROM ${ExceptionSchema.TABLE}")
    suspend fun exceptions(): List<RecurrenceExceptionEntity>

    @Upsert
    suspend fun upsertException(exception: RecurrenceExceptionEntity)

    @Query("DELETE FROM ${ExceptionSchema.TABLE} WHERE ${ExceptionSchema.COL_ID} = :id")
    suspend fun deleteException(id: String)

    @Query("SELECT ${EventSchema.COL_META_VALUE} FROM ${EventSchema.META_TABLE} WHERE ${EventSchema.COL_META_KEY} = :key")
    suspend fun meta(key: String): String?

    @Upsert
    suspend fun putMeta(meta: MetaEntity)

    @Query("DELETE FROM ${EventSchema.META_TABLE} WHERE ${EventSchema.COL_META_KEY} = :key")
    suspend fun deleteMeta(key: String)
}

@Database(
    entities = [EventEntity::class, CalendarEntity::class, RecurrenceExceptionEntity::class, MetaEntity::class],
    version = 3,
    exportSchema = true,
)
abstract class TaqwimDatabase : RoomDatabase() {

    abstract fun eventDao(): EventDao

    companion object {
        const val NAME = "taqwim.db"

        /**
         * 1 → 2 adds the calendars table. An owner who installed 0.1.1 keeps her events; the
         * four calendars are seeded on the next launch because the calendars flag is not set.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(CalendarSchema.createSql())
            }
        }

        /**
         * 2 → 3 adds the recurrence exceptions table. The series rows are untouched, so an owner
         * who already had a weekly event keeps it exactly as it was.
         */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(ExceptionSchema.createSql())
            }
        }

        /**
         * The one database instance of the process.
         *
         * This used to build a new database on every call, and it is called from every sync, every
         * receiver and every resume: each one opened its own connection and its own executors, and
         * nothing closed them.
         */
        @Volatile
        private var instance: TaqwimDatabase? = null

        fun open(context: Context): TaqwimDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(context.applicationContext, TaqwimDatabase::class.java, NAME)
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                    .also { instance = it }
            }
    }
}

/**
 * Room, behind the shared [EventStore] seam.
 *
 * Room refuses main-thread queries, and a save has to be on disk before the screen says it is
 * saved, so each call hops to IO and the caller waits for the commit. These are single-row
 * writes against tables of a few dozen rows.
 */
class RoomEventStore(private val dao: EventDao) : EventStore {

    override fun loadEvents(): List<CalEvent> = runBlocking(Dispatchers.IO) {
        // A row this build cannot read (a damaged date, an unknown zone) is skipped, not thrown:
        // one bad row must not stop the calendar from opening. Every other row still arrives.
        dao.all().mapNotNull { entity -> runCatching { EventRows.to(entity.toRow()) }.getOrNull() }
    }

    override fun upsert(event: CalEvent) {
        val entity = EventEntity.from(EventRows.from(event))
        runBlocking(Dispatchers.IO) { dao.upsert(entity) }
    }

    override fun delete(id: String) {
        runBlocking(Dispatchers.IO) { dao.deleteById(id) }
    }

    override fun count(): Int = runBlocking(Dispatchers.IO) { dao.count() }

    override fun isSeeded(): Boolean = runBlocking(Dispatchers.IO) {
        dao.meta(EventSchema.SEEDED_KEY) == "1"
    }

    override fun markSeeded() {
        runBlocking(Dispatchers.IO) { dao.putMeta(MetaEntity(EventSchema.SEEDED_KEY, "1")) }
    }

    override fun loadCalendars(): List<CalendarAccount> = runBlocking(Dispatchers.IO) {
        dao.calendars().map { CalendarRows.to(it.toRow()) }
    }

    override fun upsertCalendar(calendar: CalendarAccount, position: Int) {
        val entity = CalendarEntity.from(CalendarRows.from(calendar, position))
        runBlocking(Dispatchers.IO) { dao.upsertCalendar(entity) }
    }

    override fun deleteCalendar(id: String) {
        runBlocking(Dispatchers.IO) { dao.deleteCalendar(id) }
    }

    override fun isCalendarsSeeded(): Boolean = runBlocking(Dispatchers.IO) {
        dao.meta(EventSchema.CALENDARS_SEEDED_KEY) == "1"
    }

    override fun markCalendarsSeeded() {
        runBlocking(Dispatchers.IO) { dao.putMeta(MetaEntity(EventSchema.CALENDARS_SEEDED_KEY, "1")) }
    }

    override fun loadExceptions(): List<RecurrenceException> = runBlocking(Dispatchers.IO) {
        dao.exceptions().map { ExceptionRows.to(it.toRow()) }
    }

    override fun upsertException(exception: RecurrenceException) {
        val entity = RecurrenceExceptionEntity.from(ExceptionRows.from(exception))
        runBlocking(Dispatchers.IO) { dao.upsertException(entity) }
    }

    override fun deleteException(id: String) {
        runBlocking(Dispatchers.IO) { dao.deleteException(id) }
    }

    override fun setting(key: String): String? = runBlocking(Dispatchers.IO) { dao.meta(key) }

    override fun putSetting(key: String, value: String) {
        runBlocking(Dispatchers.IO) { dao.putMeta(MetaEntity(key, value)) }
    }

    override fun removeSetting(key: String) {
        runBlocking(Dispatchers.IO) { dao.deleteMeta(key) }
    }
}
