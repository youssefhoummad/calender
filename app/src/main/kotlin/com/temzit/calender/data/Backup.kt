package com.temzit.calender.data

import com.temzit.calender.calendar.RecurrenceException
import com.temzit.calender.model.CalEvent
import com.temzit.calender.model.CalendarAccount

/**
 * A whole-calendar snapshot, as one text file the owner keeps.
 *
 * The document asks for local backup and restore with no cloud and no account (p22, p26), so this
 * is deliberately a plain JSON document she can copy off the phone, read, and put back. It carries
 * a format version so a file written by an older build can still be read.
 */
data class Snapshot(
    val events: List<CalEvent>,
    val calendars: List<CalendarAccount>,
    val exceptions: List<RecurrenceException>,
    val settings: Map<String, String>,
    val exportedAt: Long,
    val version: Int = CURRENT_VERSION,
) {
    companion object {
        const val CURRENT_VERSION = 1
    }
}

/**
 * Snapshot to text and back.
 *
 * The JSON is written by hand and read by a small parser rather than by a serialisation library:
 * the shape is fixed and tiny, and a dependency that silently renames a field between versions is
 * exactly what would break an owner's only backup. A file this reader cannot understand comes back
 * as null, so a restore fails loudly instead of writing half a calendar.
 */
object Backup {

    /**
     * The largest snapshot this build will read. A backup of this calendar is a few kilobytes; a
     * file picked by mistake can be a gigabyte, and reading it whole would end the app. Anything
     * larger is refused with the same "this file is not a snapshot" answer as a malformed one.
     */
    const val MAX_TEXT_LENGTH = 4 * 1024 * 1024

    fun encode(snapshot: Snapshot): String = buildString {
        append("{\n")
        append("  \"format\": \"taqwim-backup\",\n")
        append("  \"version\": ").append(snapshot.version).append(",\n")
        append("  \"exportedAt\": ").append(snapshot.exportedAt).append(",\n")

        append("  \"calendars\": [\n")
        snapshot.calendars.forEachIndexed { i, calendar ->
            append("    {")
            append("\"id\": ").append(quote(calendar.id)).append(", ")
            append("\"name\": ").append(quote(calendar.name)).append(", ")
            append("\"colorArgb\": ").append(calendar.colorArgb)
            append("}").append(if (i < snapshot.calendars.lastIndex) "," else "").append("\n")
        }
        append("  ],\n")

        append("  \"events\": [\n")
        snapshot.events.forEachIndexed { i, event ->
            val row = EventRows.from(event)
            append("    {")
            append("\"id\": ").append(quote(row.id)).append(", ")
            append("\"title\": ").append(quote(row.title)).append(", ")
            append("\"description\": ").append(quote(row.description)).append(", ")
            append("\"isAllDay\": ").append(row.isAllDay).append(", ")
            append("\"startDate\": ").append(quote(row.startDate)).append(", ")
            append("\"endDateExclusive\": ").append(quote(row.endDateExclusive)).append(", ")
            append("\"startInstant\": ").append(row.startInstant ?: "null").append(", ")
            append("\"endInstant\": ").append(row.endInstant ?: "null").append(", ")
            append("\"timeZone\": ").append(quote(row.timeZone)).append(", ")
            append("\"calendarId\": ").append(quote(row.calendarId)).append(", ")
            append("\"location\": ").append(quote(row.location)).append(", ")
            append("\"colorArgb\": ").append(row.colorArgb).append(", ")
            append("\"recurrenceRule\": ").append(quote(row.recurrenceRule)).append(", ")
            append("\"reminderMinutes\": ").append(quote(row.reminderMinutes)).append(", ")
            append("\"createdAt\": ").append(row.createdAt).append(", ")
            append("\"updatedAt\": ").append(row.updatedAt)
            append("}").append(if (i < snapshot.events.lastIndex) "," else "").append("\n")
        }
        append("  ],\n")

        append("  \"exceptions\": [\n")
        snapshot.exceptions.forEachIndexed { i, exception ->
            append("    {")
            append("\"id\": ").append(quote(exception.id)).append(", ")
            append("\"seriesId\": ").append(quote(exception.seriesId)).append(", ")
            append("\"occurrenceDate\": ").append(quote(exception.occurrenceDate.toString())).append(", ")
            append("\"kind\": ").append(quote(exception.kind.name)).append(", ")
            append("\"eventId\": ").append(quote(exception.eventId))
            append("}").append(if (i < snapshot.exceptions.lastIndex) "," else "").append("\n")
        }
        append("  ],\n")

        append("  \"settings\": {\n")
        val entries = snapshot.settings.entries.toList()
        entries.forEachIndexed { i, (key, value) ->
            append("    ").append(quote(key)).append(": ").append(quote(value))
            append(if (i < entries.lastIndex) "," else "").append("\n")
        }
        append("  }\n")
        append("}\n")
    }

    /** null when the text is not a snapshot this build understands. */
    fun decode(text: String): Snapshot? = runCatching {
        if (text.length > MAX_TEXT_LENGTH) return null
        val root = Json.parse(text) as? Map<*, *> ?: return null
        if (root["format"] != "taqwim-backup") return null
        val version = (root["version"] as? Double)?.toInt() ?: return null
        if (version > Snapshot.CURRENT_VERSION) return null

        val calendars = (root["calendars"] as? List<*>).orEmpty().mapNotNull { raw ->
            val map = raw as? Map<*, *> ?: return@mapNotNull null
            CalendarAccount(
                id = map["id"] as? String ?: return@mapNotNull null,
                name = map["name"] as? String ?: "",
                colorArgb = (map["colorArgb"] as? Double)?.toLong() ?: 0L,
            )
        }

        val events = (root["events"] as? List<*>).orEmpty().mapNotNull { raw ->
            val map = raw as? Map<*, *> ?: return@mapNotNull null
            val row = EventRow(
                id = map["id"] as? String ?: return@mapNotNull null,
                title = map["title"] as? String ?: "",
                description = map["description"] as? String ?: "",
                isAllDay = map["isAllDay"] as? Boolean ?: false,
                startDate = map["startDate"] as? String,
                endDateExclusive = map["endDateExclusive"] as? String,
                startInstant = (map["startInstant"] as? Double)?.toLong(),
                endInstant = (map["endInstant"] as? Double)?.toLong(),
                timeZone = map["timeZone"] as? String ?: "UTC",
                calendarId = map["calendarId"] as? String ?: "",
                location = map["location"] as? String ?: "",
                colorArgb = (map["colorArgb"] as? Double)?.toLong() ?: 0L,
                recurrenceRule = map["recurrenceRule"] as? String,
                reminderMinutes = map["reminderMinutes"] as? String ?: "",
                createdAt = (map["createdAt"] as? Double)?.toLong() ?: 0L,
                updatedAt = (map["updatedAt"] as? Double)?.toLong() ?: 0L,
            )
            runCatching { EventRows.to(row) }.getOrNull()
        }

        val exceptions = (root["exceptions"] as? List<*>).orEmpty().mapNotNull { raw ->
            val map = raw as? Map<*, *> ?: return@mapNotNull null
            runCatching {
                ExceptionRows.to(
                    ExceptionRow(
                        id = map["id"] as? String ?: return@mapNotNull null,
                        seriesId = map["seriesId"] as? String ?: return@mapNotNull null,
                        occurrenceDate = map["occurrenceDate"] as? String ?: return@mapNotNull null,
                        kind = map["kind"] as? String ?: return@mapNotNull null,
                        eventId = map["eventId"] as? String,
                    ),
                )
            }.getOrNull()
        }

        val settings = (root["settings"] as? Map<*, *>).orEmpty()
            .mapNotNull { (key, value) -> (key as? String)?.let { it to (value as? String ?: "") } }
            .toMap()

        Snapshot(
            events = events,
            calendars = calendars,
            exceptions = exceptions,
            settings = settings,
            exportedAt = (root["exportedAt"] as? Double)?.toLong() ?: 0L,
            version = version,
        )
    }.getOrNull()

    /**
     * Writes a snapshot into a store, replacing what is there. Used by restore, and by the checks
     * that prove a backup can be read back.
     */
    suspend fun restore(store: EventStore, snapshot: Snapshot) {
        store.loadEvents().forEach { store.delete(it.id) }
        store.loadExceptions().forEach { store.deleteException(it.id) }
        snapshot.events.forEach { store.upsert(it) }
        snapshot.exceptions.forEach { store.upsertException(it) }
        snapshot.calendars.forEachIndexed { index, calendar -> store.upsertCalendar(calendar, index) }
        // A restore is a replacement: a calendar that is not in the file does not survive it, or
        // the file's calendar list and the app's would disagree for ever.
        val incoming = snapshot.calendars.map { it.id }.toSet()
        store.loadCalendars().filterNot { it.id in incoming }.forEach { store.deleteCalendar(it.id) }
        // Only settings that still exist are applied: an older file may carry keys from
        // settings that were removed, and importing it must not bring them back.
        snapshot.settings.filterKeys { it in SNAPSHOT_SETTINGS }.forEach { (key, value) ->
            store.putSetting(key, value)
        }
    }

    /** What happened when a snapshot was written over the current data. */
    enum class RestoreOutcome {
        /** The snapshot is in the store. */
        Applied,

        /** The write failed, and what was there before is back. */
        RolledBack,

        /** The write failed and the rollback failed too: the store is not what it was. */
        Damaged,
    }

    /**
     * [restore] with a way back: the current data is held in memory first, and put back when the
     * write throws. That is what lets the screen say «لم يتغيّر شيء» and mean it.
     */
    suspend fun restoreOrRollback(store: EventStore, snapshot: Snapshot): RestoreOutcome {
        val before = runCatching { snapshotOf(store, exportedAt = 0L) }.getOrNull()
        val write = runCatching { restore(store, snapshot) }
        if (write.isSuccess) return RestoreOutcome.Applied
        if (before == null) return RestoreOutcome.Damaged
        val putBack = runCatching { restore(store, before) }.isSuccess
        return if (putBack) RestoreOutcome.RolledBack else RestoreOutcome.Damaged
    }

    /** Everything the app holds, ready to be written out. */
    suspend fun snapshotOf(store: EventStore, exportedAt: Long): Snapshot = Snapshot(
        events = store.loadEvents(),
        calendars = store.loadCalendars(),
        exceptions = store.loadExceptions(),
        settings = SNAPSHOT_SETTINGS.mapNotNull { key -> store.setting(key)?.let { key to it } }.toMap(),
        exportedAt = exportedAt,
    )

    /**
     * The settings a backup carries: every choice the owner made, and none of the seeding flags or
     * machine state. Three keys used to be listed here, so a restore brought back the theme and
     * nothing else — not the accent, the tone, the repeat switch, the Hijri settings or the clock.
     */
    val SNAPSHOT_SETTINGS = listOf(
        "showHijri",              // TaqwimState.KEY_HIJRI
        "darkTheme",              // TaqwimState.KEY_DARK
        "themeMode",              // TaqwimState.KEY_THEME_MODE
        "accentColor",            // Accents.SETTING_KEY
        "defaultDuration",        // TaqwimState.KEY_DURATION
        "defaultReminder",        // TaqwimState.KEY_REMINDER
        "defaultCalendar",        // TaqwimState.KEY_DEFAULT_CALENDAR
        "clock24",                // TaqwimState.KEY_CLOCK24
        "hijriOffset",            // TaqwimState.KEY_HIJRI_OFFSET
        "hijriMethod",            // TaqwimState.KEY_HIJRI_METHOD
        "weekNumbers",            // TaqwimState.KEY_WEEK_NUMBERS
        "alertSound",             // AlertSound.SETTING_KEY
        "alertRepeat",            // AlertChain.SETTING_KEY_REPEAT
        "storeKind",              // TaqwimState.KEY_STORE_KIND
        "weekStart",              // TaqwimState.KEY_WEEK_START
        "viewMode",               // TaqwimState.KEY_VIEW_MODE
        "hiddenCalendars",        // TaqwimState.KEY_HIDDEN_CALENDARS
    )

    private fun quote(value: String?): String {
        if (value == null) return "null"
        val out = StringBuilder("\"")
        value.forEach { c ->
            when (c) {
                '"' -> out.append("\\\"")
                '\\' -> out.append("\\\\")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\t' -> out.append("\\t")
                else -> if (c < ' ') out.append("\\u%04x".format(c.code)) else out.append(c)
            }
        }
        return out.append("\"").toString()
    }
}

/**
 * The smallest JSON reader that can read what [Backup] writes: objects, arrays, strings, numbers,
 * true, false and null. Anything malformed throws, and [Backup.decode] turns that into null.
 */
private object Json {

    /** Deep enough for the snapshot this app writes, shallow enough that nesting cannot blow the stack. */
    const val MAX_DEPTH = 24

    fun parse(text: String): Any? {
        val reader = Reader(text)
        reader.skipSpace()
        val value = reader.value()
        reader.skipSpace()
        if (!reader.done()) error("trailing content at ${reader.position}")
        return value
    }

    private class Reader(val text: String) {
        var position = 0
        var depth = 0

        fun done(): Boolean = position >= text.length

        fun skipSpace() {
            while (!done() && text[position].isWhitespace()) position++
        }

        fun value(): Any? {
            skipSpace()
            if (done()) error("unexpected end")
            return when (val c = text[position]) {
                '{' -> obj()
                '[' -> array()
                '"' -> string()
                't' -> literal("true", true)
                'f' -> literal("false", false)
                'n' -> literal("null", null)
                else -> if (c == '-' || c.isDigit()) number() else error("unexpected '$c' at $position")
            }
        }

        private fun literal(word: String, value: Any?): Any? {
            if (!text.startsWith(word, position)) error("expected $word at $position")
            position += word.length
            return value
        }

        private fun obj(): Map<String, Any?> {
            enter()
            try {
            val out = linkedMapOf<String, Any?>()
            position++ // {
            skipSpace()
            if (!done() && text[position] == '}') { position++; return out }
            while (true) {
                skipSpace()
                val key = string()
                skipSpace()
                if (done() || text[position] != ':') error("expected ':' at $position")
                position++
                out[key] = value()
                skipSpace()
                if (done()) error("unexpected end in object")
                when (text[position]) {
                    ',' -> position++
                    '}' -> { position++; return out }
                    else -> error("expected ',' or '}' at $position")
                }
            }
            } finally { depth-- }
        }

        private fun array(): List<Any?> {
            enter()
            try {
            val out = mutableListOf<Any?>()
            position++ // [
            skipSpace()
            if (!done() && text[position] == ']') { position++; return out }
            while (true) {
                out += value()
                skipSpace()
                if (done()) error("unexpected end in array")
                when (text[position]) {
                    ',' -> position++
                    ']' -> { position++; return out }
                    else -> error("expected ',' or ']' at $position")
                }
            }
            } finally { depth-- }
        }

        private fun enter() {
            if (depth >= MAX_DEPTH) error("nested too deeply at $position")
            depth++
        }

        private fun string(): String {
            if (text[position] != '"') error("expected string at $position")
            position++
            val out = StringBuilder()
            while (true) {
                if (done()) error("unterminated string")
                when (val c = text[position]) {
                    '"' -> { position++; return out.toString() }
                    '\\' -> {
                        position++
                        if (done()) error("unterminated escape")
                        when (val e = text[position]) {
                            '"' -> out.append('"')
                            '\\' -> out.append('\\')
                            '/' -> out.append('/')
                            'n' -> out.append('\n')
                            'r' -> out.append('\r')
                            't' -> out.append('\t')
                            'b' -> out.append('\b')
                            'f' -> out.append('\u000C')
                            'u' -> {
                                // A file that ends inside an escape is a file this reader rejects,
                                // not one it crashes on.
                                if (position + 5 > text.length) error("short \\u escape at $position")
                                val hex = text.substring(position + 1, position + 5)
                                out.append(hex.toInt(16).toChar())
                                position += 4
                            }
                            else -> error("bad escape \\$e")
                        }
                        position++
                    }
                    else -> { out.append(c); position++ }
                }
            }
        }

        private fun number(): Double {
            val start = position
            if (text[position] == '-') position++
            while (!done() && (text[position].isDigit() || text[position] in ".eE+-")) position++
            return text.substring(start, position).toDouble()
        }
    }
}
