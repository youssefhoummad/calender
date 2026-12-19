package com.temzit.calender.data

import java.time.LocalDate
import java.time.ZoneId

/**
 * The window the Instances query runs over, and the rule the provider applies inside it.
 *
 * The uri carries two epoch-millisecond path segments after /instances/when, and the provider
 * selects the occurrences that overlap them. Getting the unit wrong (seconds instead of millis) or
 * the order wrong (to before from) produces a query that runs without error and returns almost
 * nothing, so both are computed here once and checked rather than typed at the call site.
 */
data class InstancesWindow(val fromMillis: Long, val toMillis: Long) {

    fun path(): String = "instances/when/$fromMillis/$toMillis"

    /** The provider's own rule: an occurrence counts when it overlaps the window. */
    fun contains(beginMillis: Long, endMillis: Long): Boolean =
        beginMillis <= toMillis && endMillis >= fromMillis

    companion object {
        /**
         * A year back to two years ahead, padded a day at each end. All-day events are stored at
         * UTC midnight while these boundaries are midnight in the device zone, so without the pad
         * the first or last day of the window can fall outside it away from UTC.
         */
        fun around(today: LocalDate, zone: ZoneId): InstancesWindow {
            val from = today.minusYears(1).minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val to = today.plusYears(2).plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            return InstancesWindow(from, to)
        }
    }
}
