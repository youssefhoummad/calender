package com.temzit.calender.data

/**
 * A filter that treats a NULL column as "not set" rather than as "not zero".
 *
 * In SQLite a NULL is not equal to 0, so «deleted = 0» silently excludes every row whose column
 * was never written — which is exactly what a sync adapter's rows look like. The provider's own
 * columns are nullable, so the predicates have to be written with that in mind.
 */
object NullSafeFilter {

    /** Column is absent or zero. */
    fun zeroOrNull(column: String): String = "($column IS NULL OR $column = 0)"

    /** Column is absent or one. */
    fun oneOrNull(column: String): String = "($column IS NULL OR $column = 1)"

    fun and(vararg clauses: String): String = clauses.filter { it.isNotBlank() }.joinToString(" AND ")
}
