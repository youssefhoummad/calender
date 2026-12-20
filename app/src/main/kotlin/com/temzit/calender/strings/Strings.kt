package com.temzit.calender.strings

/**
 * Every word the app shows, resolved by key.
 *
 * The words themselves live in `app/src/android/res/values/strings.xml`, which is the single
 * source of truth: the build reads it and generates the key list, the Android lookup table
 * (`R.string.*`) and the table the desktop check harness renders with, so the app and the checks
 * cannot drift apart and no Arabic sentence is written inside a Kotlin file any more.
 *
 * Resolution goes through [install] once at startup. On Android the values come from the
 * resources, so the system can translate or restyle them; in the harness they come from the
 * generated table, which is the same XML. [str] takes positional arguments, because a counted
 * sentence is one resource with a placeholder and not a sentence assembled in code.
 */
object Strings {
    private var table: Map<String, String> = emptyMap()
    private var arrays: Map<String, List<String>> = emptyMap()

    /** Called once per process, before the first screen is drawn. */
    fun install(values: Map<String, String>, arrayValues: Map<String, List<String>> = emptyMap()) {
        table = values
        arrays = arrayValues
    }

    /** A list resource: month names, weekday names. Empty when the key is unknown. */
    fun array(key: String): List<String> = arrays[key].orEmpty()

    /** For the checks: what the app would say, without a screen. */
    fun lookup(key: String): String = table[key] ?: key

    /** Whether the table has been installed. A missing table is a bug, not an empty label. */
    fun ready(): Boolean = table.isNotEmpty()
}

/** The text for [key], with [args] filled into its placeholders. */
fun str(key: String, vararg args: Any?): String {
    val raw = Strings.lookup(key)
    return if (args.isEmpty()) raw else String.format(raw, *args)
}
