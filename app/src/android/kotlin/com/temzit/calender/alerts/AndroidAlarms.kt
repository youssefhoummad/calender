package com.temzit.calender.alerts

import androidx.annotation.RawRes
import android.Manifest
import android.app.AlarmManager
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.temzit.calender.MainActivity
import com.temzit.calender.R
import com.temzit.calender.calendar.ArabicFormat
import com.temzit.calender.data.EventBootstrap
import com.temzit.calender.data.RoomEventStore
import com.temzit.calender.data.TaqwimDatabase
import com.temzit.calender.model.CalEvent
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * The Android side of the alerts: one notification channel, one alarm per reminder, and the two
 * receivers that make the alarms survive a reboot and a refused permission.
 *
 * The plan itself is computed by [AlertRules], which knows nothing about Android. This class only
 * takes the instants it produces and hands them to AlarmManager, and keeps the set of request
 * codes the app is currently holding in shared preferences, so a deleted event's alarm can be
 * cancelled and an edited event's alarm can be replaced rather than duplicated.
 */
class AndroidAlarms(private val context: Context) : AlarmBridge, AlarmScheduler {

    /** Storage work for the resync: a provider read never runs on the thread that called us. */
    private val resyncScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var previewPlayer: MediaPlayer? = null

    private val prefs = context.getSharedPreferences("taqwim-alarms", Context.MODE_PRIVATE)
    private val alarmManager: AlarmManager? = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager

    private fun heldCodes(): Set<Int> =
        prefs.getStringSet(KEY_CODES, emptySet()).orEmpty().mapNotNull { it.toIntOrNull() }.toSet()

    private fun storeCodes(codes: Set<Int>) {
        prefs.edit().putStringSet(KEY_CODES, codes.map { it.toString() }.toSet()).apply()
    }

    override fun permission(): AlertPermission {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            // Below Android 13 there is no runtime permission; only the channel's own switch.
            return AlertPermission.NOT_REQUIRED
        }
        val granted = context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) return AlertPermission.GRANTED
        // Asked before? Shared preferences records the ask, because the platform cannot tell us
        // whether the dialog was ever shown. A refusal must not be asked about twice.
        return if (prefs.getBoolean(KEY_ASKED, false)) AlertPermission.DENIED else AlertPermission.NOT_ASKED
    }

    override fun state(): AlertState {
        val notifications = context.getSystemService(NotificationManager::class.java)
        val dnd = runCatching {
            notifications?.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_NONE
        }.getOrDefault(false)
        val exact = when {
            Build.VERSION.SDK_INT < Build.VERSION_CODES.S -> ExactState.NOT_REQUIRED
            alarmManager?.canScheduleExactAlarms() == true -> ExactState.GRANTED
            else -> ExactState.DENIED
        }
        return AlertState(
            permission = permission(),
            exact = exact,
            dndOn = dnd,
            testScheduledAt = prefs.getLong(KEY_TEST_SCHEDULED, 0L).takeIf { it > 0L },
            testDeliveredAt = prefs.getLong(KEY_TEST_DELIVERED, 0L).takeIf { it > 0L },
            resyncedCount = prefs.getInt(KEY_RESYNC_COUNT, -1).takeIf { it >= 0 },
            resyncedExact = if (prefs.contains(KEY_RESYNC_COUNT)) prefs.getBoolean(KEY_RESYNC_EXACT, false) else null,
        )
    }

    override fun requestExactAlarm() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val intent = Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
            .setData(android.net.Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    override fun openBatterySettings() {
        val direct = Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
            .setData(android.net.Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(direct) }.onFailure {
            runCatching {
                context.startActivity(
                    Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
        }
    }

    /**
     * A real notification one minute out. It replaces any earlier test rather than adding a
     * second one, and it leaves nothing scheduled once it has fired: the alarm is one-shot and
     * its own request code is cancelled before the new one is set.
     */
    override fun runTest() {
        ensureChannel()
        val manager = alarmManager ?: return
        val at = System.currentTimeMillis() + 60_000L
        manager.cancel(pendingIntent(TEST_CODE, Intent(context, AlarmReceiver::class.java), 0))
        prefs.edit().putLong(KEY_TEST_SCHEDULED, at).remove(KEY_TEST_DELIVERED).apply()
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            putExtra(EXTRA_TITLE, "اختبار التنبيه")
            putExtra(EXTRA_EVENT_START, at)
            putExtra(EXTRA_REQUEST, TEST_CODE)
            putExtra(EXTRA_TEST, true)
        }
        val pending = pendingIntent(TEST_CODE, intent, PendingIntent.FLAG_UPDATE_CURRENT)
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || manager.canScheduleExactAlarms()
        runCatching {
            if (exact) {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
            } else {
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
            }
        }
    }

    /** The receiver reports back, so the card can show the measured gap instead of a guess. */
    fun recordTestDelivery(deliveredAt: Long) {
        prefs.edit().putLong(KEY_TEST_DELIVERED, deliveredAt).apply()
    }

    /** Set by the activity, which owns the permission dialog. */
    var onRequestPermission: (() -> Unit)? = null

    override fun requestPermission() {
        onRequestPermission?.invoke()
    }

    override fun openSystemSettings() {
        val intent = Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    /** Called by the activity once the permission dialog has been answered. */
    fun markAsked() {
        prefs.edit().putBoolean(KEY_ASKED, true).apply()
    }

    /**
     * The tone's own channel, and nothing else.
     *
     * Android fixes a channel's sound when the channel is created and will not change it after,
     * so the choice of tone cannot live inside one channel: each tone has its own id, choosing a
     * tone creates that channel, and every other one is deleted. Deleting is what keeps her
     * notification settings from filling with dead channels.
     */
    fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val tone = currentSound()
        val channel = NotificationChannel(
            tone.channelId,
            tone.channelName,
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "تنبيه قبل موعد الحدث"
            // Silent means no sound, not no alert: the vibration stays, because that is the part
            // that still reaches her with the phone in her pocket.
            enableVibration(true)
            if (tone.silent) {
                setSound(null, null)
            } else {
                setSound(
                    toneUri(tone),
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
            }
        }
        manager.createNotificationChannel(channel)
        AlertSound.staleChannels(tone).forEach { stale ->
            runCatching { manager.deleteNotificationChannel(stale) }
        }
    }

    /** The chosen tone, as last written down. The receiver reads this, not the database. */
    private fun currentSound(): AlertSound = AlertSound.fromKey(prefs.getString(KEY_SOUND, null))

    /**
     * The tone changed. The channel is the choice on Android, so the mirror the receiver reads is
     * written here and the channels are reconciled: the new one created, the old deleted.
     *
     * The tone is the one the screen picked, not a value read back from the store: this object is
     * built by receivers that own no store, and a store that was never opened answers every
     * setting with null, which is what used to put every reminder back on the default tone.
     */
    override fun applySound(tone: AlertSound) {
        prefs.edit().putString(KEY_SOUND, tone.key).apply()
        ensureChannel()
    }

    /**
     * The repeat switch, mirrored for the receiver. Read when an alert fires, so a reminder
     * scheduled yesterday follows today's choice at its next alert.
     */
    override fun applyRepeat(enabled: Boolean) {
        prefs.edit().putString(KEY_REPEAT, if (enabled) "1" else "0").apply()
        if (!enabled) stopAllChains()
    }

    private fun repeatEnabled(): Boolean = AlertChain.repeatEnabled(prefs.getString(KEY_REPEAT, null))

    /**
     * Turning the switch off cancels every pending repeat and forgets the chains. The alert she
     * can already see stays until she dismisses it; what stops is the next one, which is the whole
     * point of the switch.
     */
    private fun stopAllChains() {
        AlertChain.chainsToStop(chainRecords(), false).forEach { record ->
            cancel(AlertChain.code(record.baseCode, record.index))
        }
        storeChains(emptyList())
    }

    @RawRes
    private fun toneResource(tone: AlertSound): Int = when (tone) {
        AlertSound.Bell -> R.raw.sound_bell
        AlertSound.Chime -> R.raw.sound_chime
        AlertSound.Pulse -> R.raw.sound_pulse
        AlertSound.Wood -> R.raw.sound_wood
        // Silent has no sound of its own; the resource is only here so the channel can be built.
        AlertSound.Silent -> R.raw.sound_bell
    }

    private fun toneUri(tone: AlertSound): Uri =
        Uri.parse("android.resource://${context.packageName}/${toneResource(tone)}")

    /**
     * The picker's preview: the app's own audio, on the media stream.
     *
     * A preview is not a notification, so it never posts one and never touches a channel. The
     * media stream is what a normal preview uses: the phone's silent switch does not silence it
     * and Do Not Disturb applies its own media policy, both of which we leave alone rather than
     * forcing the volume up. One player at a time: starting a tone releases the one before it.
     */
    override fun tonePlayer(): TonePlayer = object : TonePlayer {
        override fun play(tone: AlertSound) {
            if (tone.silent) return
            stopPreview()
            runCatching {
                val player = MediaPlayer()
                player.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                )
                context.resources.openRawResourceFd(toneResource(tone))?.use { fd ->
                    player.setDataSource(fd.fileDescriptor, fd.startOffset, fd.length)
                }
                player.setOnCompletionListener { done ->
                    done.release()
                    if (previewPlayer === done) previewPlayer = null
                }
                player.prepare()
                player.start()
                previewPlayer = player
            }.onFailure { stopPreview() }
        }

        override fun stop() = stopPreview()
    }

    private fun stopPreview() {
        previewPlayer?.let { player ->
            runCatching { if (player.isPlaying) player.stop() }
            runCatching { player.release() }
        }
        previewPlayer = null
    }

    override fun sync(events: List<CalEvent>, sound: AlertSound, repeat: Boolean) {
        // The two settings the receiver needs travel with the sync: written here from the values
        // the app is showing, so a receiver reads them without opening a store of its own.
        prefs.edit()
            .putString(KEY_SOUND, sound.key)
            .putString(KEY_REPEAT, if (repeat) "1" else "0")
            .apply()
        ensureChannel()
        // A deleted event's chain stops with it: the event is the thing she can delete, and an
        // alert that outlives it would be a reminder for something that no longer exists.
        storeChains(AlertChain.live(chainRecords(), events.map { it.id }.toSet()))
        val (plan, dropped) = AlertRules.plan(
            events, Instant.now(), AlertRules.ALARM_LIMIT, java.time.ZoneId.systemDefault(),
        )
        val exact = exactAllowed()
        val result = AlarmSync.run(heldCodes(), plan, this, exact)
        storeCodes(plan.map { it.requestCode }.toSet())
        prefs.edit()
            .putInt(KEY_RESYNC_COUNT, result.scheduled)
            .putBoolean(KEY_RESYNC_EXACT, result.exact)
            // How many reminders are waiting for room. Zero is the normal case; a number here is
            // shown in the settings panel instead of the reminders disappearing quietly.
            .putInt(KEY_RESYNC_DROPPED, dropped)
            .apply()
    }

    /** How many reminders did not fit under the app's own ceiling, as of the last rebuild. */
    fun droppedCount(): Int = prefs.getInt(KEY_RESYNC_DROPPED, 0)

    private fun exactAllowed(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager?.canScheduleExactAlarms() == true

    /** Where [AlarmSync] sends each alarm. The request code is the identity, so this replaces. */
    override fun schedule(plan: AlarmPlan, exact: Boolean) {
        val manager = alarmManager ?: return
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            putExtra(EXTRA_TITLE, plan.title)
            putExtra(EXTRA_EVENT_START, plan.triggerAt.toEpochMilli() + plan.reminderMinutes * 60_000L)
            putExtra(EXTRA_REQUEST, plan.requestCode)
            putExtra(EXTRA_EVENT_ID, plan.eventId)
        }
        val pending = pendingIntent(plan.requestCode, intent, PendingIntent.FLAG_UPDATE_CURRENT)
        runCatching {
            if (exact) {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, plan.triggerAt.toEpochMilli(), pending)
            } else {
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, plan.triggerAt.toEpochMilli(), pending)
            }
        }
    }

    override fun cancel(requestCode: Int) {
        alarmManager?.cancel(pendingIntent(requestCode, Intent(context, AlarmReceiver::class.java), 0))
    }

    /**
     * Rebuilds every future alarm from the database: the work the boot receiver does, and what
     * runs when the exact-alarm permission changes or the app returns to the foreground.
     *
     * Rebuilds the plan from the store the app is showing. The read is storage work, so it runs on
     * this object's own scope: a broadcast receiver answers at once instead of holding the main
     * thread through a provider query.
     */
    fun resyncFromDatabase() {
        resyncScope.launch { resyncNow() }
    }

    private suspend fun resyncNow() {
        runCatching {
            val store = RoomEventStore(TaqwimDatabase.open(context).eventDao())
            store.open()
            // Seeded the same way the app seeds it, so a rebuild before the first launch does not
            // leave the calendar empty.
            EventBootstrap.open(store) { emptyList() }
            // Which store the app is showing decides which events the alarms come from: reading the
            // local database while the screen shows the phone's calendars cancelled the phone's
            // reminders. And the plan is built from occurrences, so a weekly event keeps its
            // reminders on every week rather than only on the date the series was created.
            val kind = store.setting(AlarmResync.KEY_STORE_KIND) ?: "local"
            val provider = if (kind == "android") {
                com.temzit.calender.data.ProviderEventStore(context, store, java.time.ZoneId.systemDefault())
            } else {
                null
            }
            provider?.open()
            val events = AlarmResync.instances(
                kind = kind,
                local = store,
                provider = provider,
                zone = java.time.ZoneId.systemDefault(),
                today = java.time.LocalDate.now(),
            )
            // This store is open, so its settings are the ones the app last wrote: the rebuild
            // after a reboot has no screen to ask.
            sync(
                events,
                AlertSound.fromKey(store.setting(AlertSound.SETTING_KEY)),
                AlertChain.repeatEnabled(store.setting(AlertChain.SETTING_KEY_REPEAT)),
            )
            // The alarms are rebuilt from the database; an open chain is rebuilt from the record
            // of where it had got to, one per reminder, so a reboot cannot double it.
            resumeChains()
        }
    }

    private fun pendingIntent(code: Int, intent: Intent, flags: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            code,
            intent,
            flags or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun post(title: String, eventStart: Long, test: Boolean, baseCode: Int, chainIndex: Int) {
        if (permission() == AlertPermission.DENIED) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE,
        )
        // Computed at the moment the notification is built, so a late alarm tells the truth
        // instead of claiming ten minutes when three are left.
        val remainingMinutes = (eventStart - System.currentTimeMillis()) / 60_000L
        val body = when {
            remainingMinutes >= 1L -> "بعد ${ArabicFormat.minutesCount(remainingMinutes.toInt())}"
            remainingMinutes >= -1L -> "الآن"
            else -> "بدأ قبل ${ArabicFormat.minutesCount((-remainingMinutes).toInt())}"
        }
        // Dismissal is the stop. The same broadcast sits behind the «إيقاف» action and behind the
        // notification being swiped away or cleared, so there is no way to get rid of the alert
        // and still have it come back.
        val stop = PendingIntent.getBroadcast(
            context,
            STOP_REQUEST_BASE,
            // The request code alone cannot tell two reminders apart: it is one int for every
            // stop button. The data URI is what makes each one its own PendingIntent, so stopping
            // one notification cannot overwrite another's extras.
            Intent(context, ChainStopReceiver::class.java).apply {
                putExtra(EXTRA_REQUEST, baseCode)
                data = android.net.Uri.parse("taqwim://stop/$baseCode")
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = Notification.Builder(context, currentSound().channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setDeleteIntent(stop)
            // A reminder can name a doctor, a person or a place. On the lock screen the system
            // shows the private version only once the phone is unlocked.
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setPublicVersion(
                Notification.Builder(context, currentSound().channelId)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle("تقويم")
                    .setContentText("لديك تذكير")
                    .build(),
            )
        if (!test) {
            builder.addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(context, R.drawable.ic_notification),
                    AlertChain.dismissAction(),
                    stop,
                ).build(),
            )
        }
        // One notification per reminder, so a repeat replaces the alert instead of stacking a
        // second copy of the same event in the shade.
        val id = if (test) TEST_NOTIFICATION_ID else baseCode
        runCatching { manager.notify(id, builder.build()) }
    }

    // ---- repeat until dismissed -------------------------------------------------------------

    private fun chainRecords(): List<AlertChainRecord> =
        prefs.getStringSet(KEY_CHAINS, emptySet()).orEmpty().mapNotNull(::decodeChain)

    private fun storeChains(records: List<AlertChainRecord>) {
        prefs.edit().putStringSet(KEY_CHAINS, records.map(::encodeChain).toSet()).apply()
    }

    private fun encodeChain(record: AlertChainRecord): String = listOf(
        record.eventId.replace(SEP, " "),
        record.baseCode.toString(),
        record.index.toString(),
        record.nextAt.toEpochMilli().toString(),
        record.eventStart.toEpochMilli().toString(),
        record.firstAt.toEpochMilli().toString(),
        record.title.replace(SEP, " "),
    ).joinToString(SEP)

    private fun decodeChain(raw: String): AlertChainRecord? {
        val parts = raw.split(SEP)
        if (parts.size != 7) return null
        return runCatching {
            AlertChainRecord(
                eventId = parts[0],
                baseCode = parts[1].toInt(),
                index = parts[2].toInt(),
                nextAt = Instant.ofEpochMilli(parts[3].toLong()),
                eventStart = Instant.ofEpochMilli(parts[4].toLong()),
                firstAt = Instant.ofEpochMilli(parts[5].toLong()),
                title = parts[6],
            )
        }.getOrNull()
    }

    /**
     * Called once a reminder, or one of its repeats, has alerted: put the next repeat five minutes
     * out, or close the chain when the hour is up. The alarm is one-shot and exact, so it wakes the
     * phone, and the chain survives the app being killed because nothing lives in the process.
     */
    fun afterAlert(eventId: String, baseCode: Int, index: Int, eventStart: Instant, title: String) {
        val now = Instant.now()
        val records = chainRecords()
        // The switch is read now, not when the reminder was scheduled: turning it off kills a
        // chain that is already running at its next alert, even if its pending alarm survived.
        if (!AlertChain.continues(index, repeatEnabled())) {
            storeChains(records.filterNot { it.baseCode == baseCode })
            return
        }
        val firstAt = if (index == 0) {
            now
        } else {
            records.firstOrNull { it.baseCode == baseCode }?.firstAt ?: now
        }
        if (!AlertChain.hasMore(index)) {
            storeChains(records.filterNot { it.baseCode == baseCode })
            return
        }
        val record = AlertChainRecord(
            eventId = eventId,
            baseCode = baseCode,
            index = AlertChain.nextIndex(index),
            nextAt = AlertChain.nextAfter(now),
            eventStart = eventStart,
            title = title,
            firstAt = firstAt,
        )
        storeChains(records.filterNot { it.baseCode == baseCode } + record)
        setChainAlarm(record, exactAllowed())
    }

    private fun setChainAlarm(record: AlertChainRecord, exact: Boolean) {
        val manager = alarmManager ?: return
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            putExtra(EXTRA_TITLE, record.title)
            putExtra(EXTRA_EVENT_START, record.eventStart.toEpochMilli())
            putExtra(EXTRA_EVENT_ID, record.eventId)
            putExtra(EXTRA_REQUEST, record.baseCode)
            putExtra(EXTRA_CHAIN_INDEX, record.index)
        }
        val pending = pendingIntent(
            AlertChain.code(record.baseCode, record.index),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val at = record.nextAt.toEpochMilli()
        runCatching {
            if (exact) {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
            } else {
                // Denied exact alarms: the same chain, minutes late, which is what the card says.
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
            }
        }
    }

    /** «إيقاف», or the notification dismissed: cancel the pending repeat and forget the chain. */
    fun stopChain(baseCode: Int) {
        val records = chainRecords()
        val record = records.firstOrNull { it.baseCode == baseCode }
        if (record != null) cancel(AlertChain.code(baseCode, record.index))
        storeChains(records.filterNot { it.baseCode == baseCode })
        context.getSystemService(NotificationManager::class.java)?.cancel(baseCode)
    }

    /** After a reboot or an update: put every open chain back, one per reminder. */
    fun resumeChains() {
        val now = Instant.now()
        val resumed = AlertChain.resumeAll(chainRecords(), now)
        resumed.forEach { (record, at) -> setChainAlarm(record.copy(nextAt = at), exactAllowed()) }
        storeChains(resumed.map { it.first.copy(nextAt = it.second) })
    }

    companion object {
        const val KEY_CODES = "codes"
        const val KEY_ASKED = "asked"
        const val EXTRA_TITLE = "title"
        const val EXTRA_TIME = "time"
        const val EXTRA_REQUEST = "request"
        const val EXTRA_EVENT_START = "eventStart"
        const val EXTRA_TEST = "test"
        const val EXTRA_EVENT_ID = "eventId"
        const val EXTRA_CHAIN_INDEX = "chainIndex"
        const val KEY_CHAINS = "chains"
        const val KEY_SOUND = "sound"
        const val KEY_REPEAT = "repeat"
        const val STOP_REQUEST_BASE = 0x20000
        const val SEP = "\u001F"
        const val KEY_TEST_SCHEDULED = "testScheduled"
        const val KEY_RESYNC_COUNT = "resyncCount"
        const val KEY_RESYNC_EXACT = "resyncExact"
        const val KEY_RESYNC_DROPPED = "resyncDropped"
        const val KEY_TEST_DELIVERED = "testDelivered"

        /** One request code and one notification id for the test, so it can never pile up. */
        const val TEST_CODE = 0x7A57
        const val TEST_NOTIFICATION_ID = 0x7A58
    }

    /** Fires at the reminder time and posts the notification. */
    class AlarmReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val title = intent.getStringExtra(EXTRA_TITLE) ?: return
            val eventStart = intent.getLongExtra(EXTRA_EVENT_START, System.currentTimeMillis())
            val test = intent.getBooleanExtra(EXTRA_TEST, false)
            val eventId = intent.getStringExtra(EXTRA_EVENT_ID).orEmpty()
            val baseCode = intent.getIntExtra(EXTRA_REQUEST, 0)
            val chainIndex = intent.getIntExtra(EXTRA_CHAIN_INDEX, 0)
            val alarms = AndroidAlarms(context)
            if (test) alarms.recordTestDelivery(System.currentTimeMillis())
            alarms.post(title, eventStart, test, baseCode, chainIndex)
            // A reminder starts its chain; a repeat carries it on; the test does neither.
            if (!test && baseCode != 0) {
                alarms.afterAlert(eventId, baseCode, chainIndex, Instant.ofEpochMilli(eventStart), title)
            }
        }
    }

    /** Fired by the notification's «إيقاف» action and by dismissing it. */
    class ChainStopReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val baseCode = intent.getIntExtra(EXTRA_REQUEST, 0)
            if (baseCode != 0) AndroidAlarms(context).stopChain(baseCode)
        }
    }

    /**
     * Fired by the system when the exact-alarm permission changes. Without this, granting it would
     * leave every alarm that was scheduled inexactly sitting in AlarmManager as inexact, and only
     * the next reminder would be exact.
     */
    class ExactAlarmPermissionReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED) return
            AndroidAlarms(context).resyncFromDatabase()
        }
    }

    /**
     * Alarms do not survive a reboot, so the app rebuilds them from the database. The database is
     * the only source: nothing about the alarms themselves is stored across a reboot.
     */
    class BootReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != Intent.ACTION_BOOT_COMPLETED &&
                intent.action != Intent.ACTION_MY_PACKAGE_REPLACED
            ) {
                return
            }
            AndroidAlarms(context).resyncFromDatabase()
        }
    }
}
