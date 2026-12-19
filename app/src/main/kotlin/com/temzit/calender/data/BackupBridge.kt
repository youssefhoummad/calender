package com.temzit.calender.data

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Backup as the screens see it.
 *
 * Import is deliberately two steps. [chooseImport] only opens the picker and reads the file; it
 * writes nothing. The screen then shows the owner exactly what a restore would replace, and only
 * [applyRestore] changes the database. A restore that replaces everything must never be one tap
 * away from a picker.
 */
interface BackupBridge {
    /** Opens the system save dialog and writes the snapshot there. */
    fun export()

    /** Opens the system open dialog, reads the file, and hands back what it holds. Writes nothing. */
    fun chooseImport(onPicked: (Snapshot?) -> Unit)

    /** Replaces the database with [snapshot]. Called only after the owner confirmed. */
    fun applyRestore(snapshot: Snapshot)

    /** Writes a text file the owner picks the place for. Used for the iCalendar export. */
    fun exportText(suggestedName: String, text: String) {}

    /** Opens a file and hands back its text. Writes nothing. Used for the iCalendar import. */
    fun chooseText(onPicked: (String?) -> Unit) { onPicked(null) }
}

/** Null in the harness and in the checks, where there is no document picker. */
val LocalBackup = staticCompositionLocalOf<BackupBridge?> { null }
