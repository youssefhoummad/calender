package com.temzit.calender.data

/**
 * The columns an ordinary app may write to an Events row, and the ones only a sync adapter may.
 *
 * The provider enforces the second set: writing DIRTY from a normal app throws
 * «Only sync adapters may write to dirty», which is how a save that looked fine failed. The list
 * lives here so a check can hold the insert to it instead of a comment asking people to remember.
 */
object ProviderColumns {

    /** Every column this app puts in an Events insert or update. */
    val eventWrite: List<String> = listOf(
        "calendar_id",
        "title",
        "description",
        "eventLocation",
        "dtstart",
        "dtend",
        "allDay",
        "eventTimezone",
        "rrule",
    )

    /** SyncColumns and the account columns: a normal app must not write any of these. */
    val syncOnly: Set<String> = setOf(
        "account_name",
        "account_type",
        "_sync_id",
        "dirty",
        "sync_data1",
        "sync_data2",
        "sync_data3",
        "sync_data4",
        "sync_data5",
        "sync_data6",
        "sync_data7",
        "sync_data8",
        "sync_data9",
        "sync_data10",
        "sync_version",
    )

    fun violations(columns: List<String>): List<String> =
        columns.filter { it.lowercase() in syncOnly }
}
