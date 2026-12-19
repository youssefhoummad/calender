package com.temzit.calender.data

/**
 * The provider hands back resource keys, not names.
 *
 * The local calendar's display name is the string «calendar_displayname_local» and its account is
 * «account_name_local». Printing those straight through puts Android's internals on screen, so the
 * known ones are named and anything else is at least made readable instead of shown raw.
 */
object CalendarNames {

    private val known = mapOf(
        "calendar_displayname_local" to "محلي",
        "account_name_local" to "محلي",
        "calendar_displayname_holidays" to "العطل",
        "account_name_holidays" to "العطل",
        "calendar_displayname_birthdays" to "أعياد الميلاد",
        "calendar_displayname_phone" to "الهاتف",
        "calendar_displayname_personal" to "شخصي",
        "calendar_displayname_work" to "عمل",
        "calendar_displayname_home" to "المنزل",
    )

    private val prefixes = listOf("calendar_displayname_", "account_name_", "calendar_name_")

    fun humanise(raw: String?): String {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return ""
        known[text]?.let { return it }
        val prefix = prefixes.firstOrNull { text.startsWith(it) } ?: return text
        val rest = text.removePrefix(prefix).replace('_', ' ').trim()
        return rest.ifEmpty { text }
    }
}
