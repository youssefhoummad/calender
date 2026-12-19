package com.temzit.calender.data

/**
 * Matching Arabic the way it is actually typed.
 *
 * «أحمد» and «احمد» are the same name to a person and different strings to a computer, and a
 * search that misses one of them is a search she stops trusting. Diacritics and tatweel are
 * stripped, the hamza forms are folded to a bare alef, and the two letters that are written either
 * way (ة/ه and ى/ي) are folded to one form on both sides of the comparison.
 */
object ArabicSearch {

    private val diacritics = Regex("[\\u064B-\\u065F\\u0670\\u06D6-\\u06ED\\u0640]")

    fun normalise(text: String): String {
        val stripped = text.replace(diacritics, "")
        return buildString(stripped.length) {
            stripped.forEach { ch ->
                append(
                    when (ch) {
                        'أ', 'إ', 'آ', 'ٱ', 'ٲ', 'ٳ' -> 'ا'
                        'ة' -> 'ه'
                        'ى' -> 'ي'
                        'ئ' -> 'ي'
                        'ؤ' -> 'و'
                        else -> ch
                    },
                )
            }
        }.lowercase()
    }

    fun matches(haystack: String, needle: String): Boolean {
        if (needle.isBlank()) return false
        return normalise(haystack).contains(normalise(needle))
    }

    /** True when the query names a day, in either of the shapes a person types. */
    fun matchesDate(date: java.time.LocalDate, needle: String, monthNames: List<String>): Boolean {
        val q = normalise(needle).trim()
        if (q.isEmpty()) return false
        if (date.toString() == q) return true
        val day = date.dayOfMonth.toString()
        val month = monthNames[date.monthValue - 1]
        return when {
            // A bare number used to match the same day in every month: typing «5» listed every
            // event on any 5th. A day is only a date match when the month is named with it, or
            // when the whole date is written.
            q == day -> false
            normalise(month).let { m -> q == m || q == "$day $m" || q == "$m $day" } -> true
            else -> false
        }
    }
}
