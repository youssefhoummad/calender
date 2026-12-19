package com.temzit.calender.data

/**
 * What the calendar provider actually returned, so a missing Google calendar can be diagnosed from
 * her screen instead of guessed at.
 *
 * Every count is measured, not inferred: how many rows the query returned, how many survived each
 * filter, and what each row says about its account, its visibility and its sync flag.
 */
data class ProviderDiagnostics(
    val readGranted: Boolean,
    val writeGranted: Boolean,
    /** No selection at all: the one number that cannot be our filtering. */
    val calendarsRaw: Int,
    val calendarsVisible: Int,
    val calendarsNotDeleted: Int,
    val calendarsBoth: Int,
    val calendarsKept: Int,
    val writable: Int,
    val rows: List<CalendarRow>,
    val instances: Int,
    val instancesUnmatched: Int,
    val windowFrom: String,
    val windowTo: String,
    /** Which app actually owns the calendar provider on this device, and which version. */
    val providerPackage: String = "",
    val providerVersion: String = "",
    /** The permission names this app actually sent to the system, and the answer to each. */
    /** Instances per calendar id, so one broken calendar is visible rather than averaged away. */
    val instancesByCalendar: Map<Long, Int> = emptyMap(),
    /** Rows in the Events table per calendar: empty calendars versus a broken expansion. */
    val eventsByCalendar: Map<Long, Int> = emptyMap(),
    val requestedNames: String = "",
    val permissionResults: String = "",
    val permissionAttempts: Int = 0,
) {
    data class CalendarRow(
        val id: Long,
        val name: String,
        val account: String,
        val accountType: String,
        val visible: Int?,
        val accessLevel: Int,
        val syncEvents: Int?,
        val deleted: Int?,
    ) {
        private fun show(value: Int?): String = value?.toString() ?: "NULL"
        val visibleText: String get() = show(visible)
        val syncText: String get() = show(syncEvents)
        val deletedText: String get() = show(deleted)
    }

    /** One compact line per calendar: everything needed to tell a missing row from a filtered one. */
    fun rowLines(): List<String> = rows.map { row ->
        "#${row.id} · ${row.name.ifBlank { "بلا اسم" }} · أحداث ${eventsByCalendar[row.id] ?: 0} · " +
            "نسخ ${instancesByCalendar[row.id] ?: 0} · ${row.account.ifBlank { "بلا حساب" }} " +
            "(${row.accountType.ifBlank { "?" }}) · ظاهر ${row.visibleText} · وصول ${row.accessLevel} · " +
            "مزامنة ${row.syncText} · محذوف ${row.deletedText}"
    }

    fun countsLine(): String =
        "قراءة ${if (readGranted) "ممنوحة" else "مرفوضة"} · كتابة ${if (writeGranted) "ممنوحة" else "مرفوضة"}"

    /** The counts side by side, so a filter's effect is visible rather than argued about. */
    fun filterLines(): List<String> = listOf(
        "بلا شرط $calendarsRaw · ظاهر $calendarsVisible · غير محذوف $calendarsNotDeleted · الاثنان $calendarsBoth · بمعرّف صالح $calendarsKept · قابل للكتابة $writable",
    )

    /** Whether we asked at all, which a bare "denied" can never tell her. */
    fun permissionLine(): String =
        "طُلب: ${requestedNames.ifBlank { "لا شيء بعد" }} · النتيجة: ${permissionResults.ifBlank { "بلا" }} · المحاولات $permissionAttempts"

    fun providerLine(): String =
        "مزوّد التقويم: ${providerPackage.ifBlank { "غير معروف" }} ${providerVersion.ifBlank { "" }}"

    fun instancesLine(): String =
        "نسخ النافذة $instances · بلا تقويم معروف $instancesUnmatched · من $windowFrom إلى $windowTo"
}
