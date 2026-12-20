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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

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

    @Query("SELECT * FROM ${EventSchema.META_TABLE}")
    suspend fun allMeta(): List<MetaEntity>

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
 * Room refuses main-thread queries and a save has to reach the disk, so every call is `suspend`
 * and hops to [Dispatchers.IO]: the caller is a coroutine the app already started, and nothing
 * here ever parks a frame waiting for SQLite. Before 0.5.0 each of these wrapped its DAO call in
 * `runBlocking(Dispatchers.IO)`, which blocked the UI thread for the whole write — the defect
 * this replaces.
 *
 * Settings are read from memory. [open] loads the meta table once; after that [setting] is a map
 * lookup and [putSetting] updates the map and hands the row to a single writer coroutine, so the
 * order of writes is kept and no caller waits for one.
 */
class RoomEventStore(
    private val dao: EventDao,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) : EventStore {

    /** key → value, or a null value for a key that was removed. */
    private val settings = ConcurrentHashMap<String, String>()

    private val writes = Channel<Pair<String, String?>>(Channel.UNLIMITED)

    init {
        // One writer, in order: a put followed by a remove must land in that order.
        scope.launch {
            for ((key, value) in writes) {
                if (value == null) dao.deleteMeta(key) else dao.putMeta(MetaEntity(key, value))
            }
        }
    }

    override suspend fun open() = withContext(Dispatchers.IO) {
        settings.clear()
        dao.allMeta().forEach { settings[it.metaKey] = it.metaValue }
    }

    override suspend fun loadEvents(): List<CalEvent> = withContext(Dispatchers.IO) {
        // A row this build cannot read (a damaged date, an unknown zone) is skipped, not thrown:
        // one bad row must not stop the calendar from opening. Every other row still arrives.
        dao.all().mapNotNull { entity -> runCatching { EventRows.to(entity.toRow()) }.getOrNull() }
    }

    override suspend fun upsert(event: CalEvent) = withContext(Dispatchers.IO) {
        dao.upsert(EventEntity.from(EventRows.from(event)))
    }

    override suspend fun delete(id: String) = withContext(Dispatchers.IO) { dao.deleteById(id) }

    override suspend fun count(): Int = withContext(Dispatchers.IO) { dao.count() }

    override suspend fun isSeeded(): Boolean = withContext(Dispatchers.IO) {
        (settings[EventSchema.SEEDED_KEY] ?: dao.meta(EventSchema.SEEDED_KEY)) == "1"
    }

    override suspend fun markSeeded() = withContext(Dispatchers.IO) {
        settings[EventSchema.SEEDED_KEY] = "1"
        dao.putMeta(MetaEntity(EventSchema.SEEDED_KEY, "1"))
    }

    override suspend fun loadCalendars(): List<CalendarAccount> = withContext(Dispatchers.IO) {
        dao.calendars().map { CalendarRows.to(it.toRow()) }
    }

    override suspend fun upsertCalendar(calendar: CalendarAccount, position: Int) = withContext(Dispatchers.IO) {
        dao.upsertCalendar(CalendarEntity.from(CalendarRows.from(calendar, position)))
    }

    override suspend fun deleteCalendar(id: String) = withContext(Dispatchers.IO) { dao.deleteCalendar(id) }

    override suspend fun isCalendarsSeeded(): Boolean = withContext(Dispatchers.IO) {
        (settings[EventSchema.CALENDARS_SEEDED_KEY] ?: dao.meta(EventSchema.CALENDARS_SEEDED_KEY)) == "1"
    }

    override suspend fun markCalendarsSeeded() = withContext(Dispatchers.IO) {
        settings[EventSchema.CALENDARS_SEEDED_KEY] = "1"
        dao.putMeta(MetaEntity(EventSchema.CALENDARS_SEEDED_KEY, "1"))
    }

    override suspend fun loadExceptions(): List<RecurrenceException> = withContext(Dispatchers.IO) {
        dao.exceptions().map { ExceptionRows.to(it.toRow()) }
    }

    override suspend fun upsertException(exception: RecurrenceException) = withContext(Dispatchers.IO) {
        dao.upsertException(RecurrenceExceptionEntity.from(ExceptionRows.from(exception)))
    }

    override suspend fun deleteException(id: String) = withContext(Dispatchers.IO) { dao.deleteException(id) }

    override fun setting(key: String): String? = settings[key]

    override fun putSetting(key: String, value: String) {
        settings[key] = value
        writes.trySend(key to value)
    }

    override fun removeSetting(key: String) {
        settings.remove(key)
        writes.trySend(key to null)
    }
}
