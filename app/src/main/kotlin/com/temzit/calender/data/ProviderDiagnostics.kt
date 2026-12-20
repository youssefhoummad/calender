package com.temzit.calender.data

import com.temzit.calender.strings.StrKeys
import com.temzit.calender.strings.str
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
        str(StrKeys.diagx_01, row.id, row.name.ifBlank { str(StrKeys.diagx_01) }, eventsByCalendar[row.id] ?: 0) +
            str(StrKeys.diag_08, instancesByCalendar[row.id] ?: 0, row.account.ifBlank { str(StrKeys.diag_10) }) +
            str(StrKeys.diag_07, row.accountType.ifBlank { "?" }, row.visibleText, row.accessLevel) +
            str(StrKeys.diag_06, row.syncText, row.deletedText)
    }

    fun countsLine(): String =
        str(StrKeys.diag_05, if (readGranted) str(StrKeys.diag_11) else str(StrKeys.diag_12), if (writeGranted) str(StrKeys.diag_11) else str(StrKeys.diag_12))

    /** The counts side by side, so a filter's effect is visible rather than argued about. */
    fun filterLines(): List<String> = listOf(
        str(StrKeys.diag_04, calendarsRaw, calendarsVisible, calendarsNotDeleted, calendarsBoth, calendarsKept, writable),
    )

    /** Whether we asked at all, which a bare "denied" can never tell her. */
    fun permissionLine(): String =
        str(StrKeys.diag_03, requestedNames.ifBlank { str(StrKeys.diag_13) }, permissionResults.ifBlank { str(StrKeys.diag_14) }, permissionAttempts)

    fun providerLine(): String =
        str(StrKeys.diag_02, providerPackage.ifBlank { str(StrKeys.diag_15) }, providerVersion.ifBlank { "" })

    fun instancesLine(): String =
        str(StrKeys.diag_01, instances, instancesUnmatched, windowFrom, windowTo)
}
