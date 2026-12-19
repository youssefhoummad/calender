package com.temzit.calender

/**
 * What this app actually asked the system for, and what the system said.
 *
 * A denied grant on its own cannot tell "we never asked" apart from "it was refused", and both
 * look identical on screen. This records the request itself, so the diagnostic panel can print the
 * names that went to the system and the answer that came back.
 */
object PermissionLog {
    var requested: List<String> = emptyList()
    var results: Map<String, Boolean> = emptyMap()
    var attempts: Int = 0
    var askedAfterResume: Boolean = false

    fun shortName(permission: String): String = permission.substringAfterLast('.')

    fun requestedLine(): String =
        if (requested.isEmpty()) "لم يُطلب أي إذن بعد"
        else requested.joinToString("، ") { shortName(it) }

    fun resultsLine(): String =
        if (results.isEmpty()) "بلا نتيجة مسجّلة"
        else results.entries.joinToString("، ") { "${shortName(it.key)}=${if (it.value) "ممنوح" else "مرفوض"}" }
}
