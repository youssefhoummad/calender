package com.temzit.calender.data

import android.content.Context
import android.net.Uri
import com.temzit.calender.calendar.ArabicFormat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.Instant

/**
 * The Android side of backup: the system document picker on both ends, and the snapshot format
 * from [Backup] in the middle.
 *
 * The owner picks where the file goes, so it is a real file she can copy to a computer, mail to
 * herself or keep on a card. Nothing here talks to a network.
 */
class AndroidBackup(
    private val context: Context,
    private val store: EventStore,
    private val onDone: (String) -> Unit,
    private val afterRestore: () -> Unit,
) : BackupBridge {

    /**
     * Reading and writing a snapshot is storage work: it runs here, off the thread that answers
     * the picker, and reports back on the same scope.
     */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Set by the activity, which owns the pickers. */
    var onExportRequest: ((suggestedName: String) -> Unit)? = null
    /** Set by the activity: opens the picker and reports the chosen document back here. */
    var onImportRequest: ((onPicked: (Snapshot?) -> Unit) -> Unit)? = null

    override fun export() {
        onExportRequest?.invoke("taqwim-backup-${Instant.now().epochSecond}.json")
    }

    override fun chooseImport(onPicked: (Snapshot?) -> Unit) {
        onImportRequest?.invoke(onPicked)
    }

    /** Called by the activity with the document the owner chose. Reads it, writes nothing. */
    fun readChosen(uri: Uri, onPicked: (Snapshot?) -> Unit) {
        val text = readCapped(uri)
        onPicked(text?.let { Backup.decode(it) })
    }

    /**
     * The whole document, but never more than a snapshot can be: the picker lets her choose any
     * file on the phone, and a video read into memory would end the app instead of saying no.
     */
    private fun readCapped(uri: Uri): String? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val buffer = java.io.ByteArrayOutputStream()
            val chunk = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(chunk)
                if (read <= 0) break
                buffer.write(chunk, 0, read)
                if (buffer.size() > Backup.MAX_TEXT_LENGTH) return@use null
            }
            buffer.toByteArray().toString(Charsets.UTF_8)
        }
    }.getOrNull()

    /** Set by the activity for the iCalendar file: it owns the pickers. */
    var onTextExportRequest: ((suggestedName: String) -> Unit)? = null
    var onTextImportRequest: ((onPicked: (String?) -> Unit) -> Unit)? = null
    private var pendingText: String? = null

    override fun exportText(suggestedName: String, text: String) {
        pendingText = text
        onTextExportRequest?.invoke(suggestedName)
    }

    override fun chooseText(onPicked: (String?) -> Unit) {
        onTextImportRequest?.invoke(onPicked)
    }

    fun writePendingText(uri: Uri): Boolean {
        val text = pendingText ?: return false
        return runCatching {
            // "wt" truncates. Without it, writing a shorter backup over a longer one leaves the
            // old tail behind and the JSON no longer parses.
            context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
            true
        }.getOrDefault(false).also { pendingText = null }
    }

    fun readText(uri: Uri, onPicked: (String?) -> Unit) {
        onPicked(readCapped(uri))
    }

    override fun applyRestore(snapshot: Snapshot) {
      scope.launch {
        // A restore that fails halfway puts back what was there, so the message she reads is true.
        when (Backup.restoreOrRollback(store, snapshot)) {
            Backup.RestoreOutcome.Applied -> {
                afterRestore()
                onDone(
                    "استُعيدت النسخة: ${ArabicFormat.eventsCount(snapshot.events.size)} و${ArabicFormat.calendarsCount(snapshot.calendars.size)}.",
                )
            }
            Backup.RestoreOutcome.RolledBack -> {
                afterRestore()
                onDone("تعذّرت الاستعادة؛ أُعيدت بياناتك كما كانت.")
            }
            Backup.RestoreOutcome.Damaged -> {
                afterRestore()
                onDone("تعذّرت الاستعادة، وقد يكون بعض البيانات تغيّر. افتح «إدارة التقاويم» للتأكد.")
            }
        }
      }
    }

    /** Writes the snapshot to the document the owner chose. */
    fun writeTo(uri: Uri) = scope.launch {
        val snapshot = Backup.snapshotOf(store, exportedAt = Instant.now().toEpochMilli())
        val text = Backup.encode(snapshot)
        runCatching {
            context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                out.write(text.toByteArray(Charsets.UTF_8))
            } ?: error("no output stream")
        }.onSuccess {
            onDone(
                "تم حفظ نسخة احتياطية: ${ArabicFormat.eventsCount(snapshot.events.size)} و${ArabicFormat.calendarsCount(snapshot.calendars.size)}.",
            )
        }.onFailure {
            onDone("تعذّر حفظ النسخة الاحتياطية.")
        }
    }

}
