package com.temzit.calender.alerts

import com.temzit.calender.calendar.ArabicFormat
import com.temzit.calender.calendar.EventTimeRules
import com.temzit.calender.model.CalEvent
import com.temzit.calender.model.Timing
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import com.temzit.calender.data.EventStore
import com.temzit.calender.state.TaqwimState
import java.time.LocalTime

/**
 * One alarm the system has to hold for one event.
 *
 * The request code is derived from the event id and the reminder, not from a counter: that is what
 * makes "reschedule on edit" and "cancel on delete" work without a list of what was scheduled
 * before. The same pair always produces the same code, so re-scheduling replaces the old alarm.
 */
data class AlarmPlan(
    val eventId: String,
    val reminderMinutes: Int,
    val triggerAt: Instant,
    val title: String,
    val requestCode: Int,
)

/** What has to change in the system's alarm list to match a new plan. */
data class PlanDiff(
    val cancel: List<Int>,
    val schedule: List<AlarmPlan>,
) {
    val isEmpty: Boolean get() = cancel.isEmpty() && schedule.isEmpty()
}

/**
 * Which alarms an event list needs, and how that set changes when the list changes.
 *
 * This is the whole of the alert logic that can be reasoned about without Android: everything
 * below is plain Kotlin, so the checks drive it against the database and the Android side is only
 * the plumbing that hands these instants to AlarmManager.
 */
object AlertRules {

    /**
     * All-day events have no time of day, so their reminders fire at this hour in the event's own
     * zone. The document asks for an "all-day event settings" group; until that setting exists,
     * one documented default is better than an invented per-event time.
     */
    val ALL_DAY_ALERT_HOUR: LocalTime = LocalTime.of(9, 0)

    /** Stable, non-negative, and different for every (event, reminder) pair. */
    fun requestCode(eventId: String, reminderMinutes: Int): Int =
        ("$eventId|$reminderMinutes").hashCode() and 0x7fffffff

    /** The instant an event's reminder should fire, or null when the event has no time at all. */
    fun triggerAt(event: CalEvent, reminderMinutes: Int, zone: ZoneId): Instant? =
        when (val timing = event.timing) {
            is Timing.Timed -> timing.start.minusSeconds(reminderMinutes * 60L)
            is Timing.AllDay -> {
                // An all-day event carries dates only, and its "hour" is the reader's hour: the
                // phone's calendars store every all-day row in UTC, so resolving 09:00 in the row's
                // own zone rang nine hours off for a phone in Casablanca and worse further away.
                // The documented hour is therefore resolved in the device's zone.
                EventTimeRules.at(
                    zone,
                    timing.startDate,
                    ALL_DAY_ALERT_HOUR.hour,
                    ALL_DAY_ALERT_HOUR.minute,
                ).minusSeconds(reminderMinutes * 60L)
            }
        }

    /** Every alarm one event needs, skipping any that is already in the past. */
    fun planFor(event: CalEvent, now: Instant, zone: ZoneId): List<AlarmPlan> =
        event.reminderMinutes.distinct().sorted().mapNotNull { minutes ->
            val at = triggerAt(event, minutes, zone) ?: return@mapNotNull null
            if (!at.isAfter(now)) null
            else AlarmPlan(
                eventId = event.id,
                reminderMinutes = minutes,
                triggerAt = at,
                title = event.title,
                requestCode = requestCode(event.id, minutes),
            )
        }

    /** Every alarm the app should be holding for this event list. */
    fun plan(events: List<CalEvent>, now: Instant, zone: ZoneId): List<AlarmPlan> =
        plan(events, now, ALARM_LIMIT, zone).first

    /**
     * The same plan, with what did not fit.
     *
     * Android refuses an app more than a few hundred pending alarms and says nothing when it does,
     * so the app keeps its own ceiling: the soonest [limit] reminders are scheduled and the rest are
     * counted, so the settings panel can say how many are waiting rather than letting them vanish.
     */
    fun plan(events: List<CalEvent>, now: Instant, limit: Int, zone: ZoneId): Pair<List<AlarmPlan>, Int> {
        val all = events.flatMap { planFor(it, now, zone) }.sortedWith(compareBy({ it.triggerAt }, { it.requestCode }))
        if (all.size <= limit) return all to 0
        return all.take(limit) to (all.size - limit)
    }

    /** The app's own ceiling, below the system's, so the system never silently drops one. */
    const val ALARM_LIMIT = 450

    /**
     * What to cancel and what to schedule so the system holds exactly [next], given the codes it
     * already holds in [held]. An edit moves an alarm to a new time: the code stays the same, so it
     * is rescheduled, not duplicated. A delete removes its codes, so they are cancelled.
     */
    fun diff(held: Set<Int>, next: List<AlarmPlan>): PlanDiff {
        val nextCodes = next.map { it.requestCode }.toSet()
        return PlanDiff(
            cancel = held.filterNot { it in nextCodes },
            schedule = next,
        )
    }

    /** True when the app already holds exactly this plan. */
    fun matches(held: Set<Int>, next: List<AlarmPlan>): Boolean =
        held == next.map { it.requestCode }.toSet()
}

/**
 * How the app knows whether it is allowed to notify. The permission is asked for once; after a
 * refusal the app must stop asking and show the system settings route instead, which is the state
 * most calendar apps get wrong.
 */
enum class AlertPermission {
    /** Notifications allowed. Alarms are scheduled normally. */
    GRANTED,

    /** Android 13+: the runtime permission has never been asked for. */
    NOT_ASKED,

    /** The user refused. The app does not ask again; it explains and offers system settings. */
    DENIED,

    /** Below Android 13 there is no runtime permission, only the channel's own switch. */
    NOT_REQUIRED,
}

/**
 * What the settings row says, in Arabic, for each state. Kept next to the enum so the words and
 * the states cannot drift apart.
 */
/** Whether the system will fire an alarm at the exact minute it was asked for. */
enum class ExactState { GRANTED, DENIED, NOT_REQUIRED }

/**
 * What the alerts card needs in order to tell the truth, read live from the system rather than
 * from anything the app stored about itself.
 */
data class AlertState(
    val permission: AlertPermission,
    val exact: ExactState,
    val dndOn: Boolean,
    val testScheduledAt: Long? = null,
    val testDeliveredAt: Long? = null,
    /** How many future reminders the last rebuild put in the system, and whether it was exact. */
    val resyncedCount: Int? = null,
    val resyncedExact: Boolean? = null,
) {
    /** Whole minutes the last test arrived late, null until it has been delivered. */
    val testDelayMinutes: Long?
        get() {
            val scheduled = testScheduledAt ?: return null
            val delivered = testDeliveredAt ?: return null
            return (delivered - scheduled) / 60_000L
        }
}

object AlertText {
    fun title(permission: AlertPermission): String = when (permission) {
        AlertPermission.GRANTED -> "التنبيهات مفعّلة"
        AlertPermission.NOT_REQUIRED -> "التنبيهات مفعّلة"
        AlertPermission.NOT_ASKED -> "التنبيهات تحتاج إذناً"
        AlertPermission.DENIED -> "التنبيهات مرفوضة"
    }

    fun body(permission: AlertPermission): String = when (permission) {
        AlertPermission.GRANTED -> "كل حدث له تذكير سينبّهك في وقته، حتى بعد إعادة تشغيل الهاتف."
        AlertPermission.NOT_REQUIRED -> "كل حدث له تذكير سينبّهك في وقته، حتى بعد إعادة تشغيل الهاتف."
        AlertPermission.NOT_ASKED -> "اسمح بالإشعارات حتى يصلك تذكير الأحداث."
        AlertPermission.DENIED ->
            "الإشعارات مرفوضة من إعدادات النظام، والتذكيرات لن تصلك. افتح إعدادات التطبيق وفعّل الإشعارات."
    }

    fun action(permission: AlertPermission): String? = when (permission) {
        AlertPermission.GRANTED, AlertPermission.NOT_REQUIRED -> null
        AlertPermission.NOT_ASKED -> "السماح"
        AlertPermission.DENIED -> "فتح الإعدادات"
    }

    /** The exact-alarm permission, which is what decides whether a reminder is minutes late. */
    fun exactTitle(exact: ExactState): String? =
        if (exact == ExactState.DENIED) "التنبيهات غير دقيقة" else null

    fun exactBody(): String =
        "النظام يؤجل التذكيرات حتى 15 دقيقة لأن التطبيق لا يملك إذن التنبيهات الدقيقة."

    fun exactAction(exact: ExactState): String? =
        if (exact == ExactState.DENIED) "اسمح بالتنبيهات الدقيقة" else null

    fun dndTitle(): String = "الوضع الصامت مفعّل"

    fun dndBody(): String =
        "الإشعارات ستصل، لكن بلا صوت. هذا إعداد النظام، لا التطبيق."

    fun testTitle(): String = "جرب التنبيه"

    fun testBody(): String =
        "سيصلك إشعار بعد دقيقة واحدة، بنفس المسار الذي يسلكه تذكير حقيقي. إذا تأخر، فالنظام هو الذي يؤجله."

    fun testAction(): String = "أرسل اختباراً"

    /**
     * After a rebuild: the count is the evidence that the reminders already in the system were
     * rewritten, not just the next one. A green card that only covered a new test would be worse
     * than no card, because her real reminder would still be deferred.
     */
    fun resyncLine(state: AlertState): String? {
        val count = state.resyncedCount ?: return null
        if (count == 0) return "لا تذكيرات قادمة الآن."
        val exact = state.resyncedExact == true
        return if (exact) {
            "أُعيدت جدولة ${ArabicFormat.remindersCount(count)} بدقة."
        } else {
            "أُعيدت جدولة ${ArabicFormat.remindersCount(count)}، لكن النظام ما زال يؤجلها."
        }
    }

    fun testResult(state: AlertState): String? {
        val delay = state.testDelayMinutes ?: return null
        return when {
            delay <= 0 -> "الاختبار وصل في وقته."
            delay < 60 -> "الاختبار تأخر ${ArabicFormat.minutesCount(delay.toInt())}."
            else -> "الاختبار تأخر ${ArabicFormat.hoursCount((delay / 60).toInt())}."
        }
    }
}

/** Where alarms actually go. The Android side hands them to AlarmManager; the checks record them. */
interface AlarmScheduler {
    fun schedule(plan: AlarmPlan, exact: Boolean)
    fun cancel(requestCode: Int)
}

/** What one sync did, so the card can say how many future reminders were rebuilt. */
data class SyncResult(val scheduled: Int, val cancelled: Int, val exact: Boolean)

/**
 * Puts the system's alarms in step with the event list.
 *
 * This is what runs on boot, on app update, on the exact-alarm permission changing, and on the app
 * coming back to the foreground. It is idempotent by construction: the request code is derived from
 * the event and the reminder, so scheduling the same reminder twice replaces its PendingIntent
 * instead of adding a second one, and the recorded count is the number of reminders rebuilt.
 *
 * The permission change is the case that matters: alarms scheduled while exact alarms were denied
 * stay inexact until something rewrites them, so granting the permission has to rebuild the plan
 * rather than only make the next reminder exact.
 */
/**
 * What the alarms are rebuilt from after a reboot or a return to the app.
 *
 * Two things went wrong here before: the rebuild always read the app's own database, even when the
 * screen was showing the phone's calendars — which cancelled the phone's reminders and replaced
 * them with the local ones — and it planned from series rows, so a weekly event got a reminder on
 * its first date only. Both are decided here, in one place, where a check can reach them.
 */
object AlarmResync {

    /** The kind of store the app is showing, as its settings table keeps it. */
    const val KEY_STORE_KIND = "storeKind"

    /**
     * The occurrences the alarms should be planned from, read from the store the app is showing.
     * [provider] is null on a build with no provider store, and the local store is used then.
     */
    suspend fun instances(
        kind: String,
        local: EventStore,
        provider: EventStore?,
        zone: ZoneId,
        today: LocalDate,
        days: Long = 120,
    ): List<CalEvent> {
        val store = if (kind == "android") provider ?: local else local
        val state = TaqwimState(
            initialEvents = store.loadEvents(),
            today = today,
            deviceZone = zone,
            initialCalendars = store.loadCalendars(),
            store = store,
        )
        return state.alertInstances(days)
    }
}

object AlarmSync {
    fun run(
        held: Set<Int>,
        plan: List<AlarmPlan>,
        scheduler: AlarmScheduler,
        exactAllowed: Boolean,
    ): SyncResult {
        val diff = AlertRules.diff(held, plan)
        diff.cancel.forEach(scheduler::cancel)
        diff.schedule.forEach { scheduler.schedule(it, exactAllowed) }
        return SyncResult(diff.schedule.size, diff.cancel.size, exactAllowed)
    }
}

/**
 * The tone a reminder arrives with.
 *
 * Android freezes a notification channel's sound when the channel is created, so the choice
 * cannot live inside one channel: each tone is its own channel, and choosing a tone moves the
 * reminders to that channel and deletes the ones left behind. The id is derived from the key, so
 * the same choice always lands on the same channel and a switch never leaves two live.
 */
enum class AlertSound(val key: String, val label: String, val silent: Boolean) {
    Bell("bell", "جرس", false),
    Chime("chime", "نغمة", false),
    Pulse("pulse", "نبض", false),
    Wood("wood", "خشبي", false),
    Silent("silent", "صامت", true);

    val channelId: String get() = "taqwim.reminders.$key"

    val channelName: String get() = "تذكيرات تقويم — $label"

    companion object {
        /** The channel earlier builds posted to. Deleted once the first tone channel exists. */
        const val LEGACY_CHANNEL_ID = "taqwim-events"

        /** The stored key, as the settings table keeps it. */
        const val SETTING_KEY = "alertSound"

        /** Anything unknown, including nothing stored yet, is the bell. */
        fun fromKey(key: String?): AlertSound = entries.firstOrNull { it.key == key } ?: Bell

        /** Every channel that must go when [current] is the choice: the others, and the legacy one. */
        fun staleChannels(current: AlertSound): List<String> =
            entries.filter { it != current }.map { it.channelId } + LEGACY_CHANNEL_ID
    }
}

/**
 * One live repeat chain: a reminder that has fired and keeps re-alerting until she dismisses it.
 *
 * [index] is the repeat that is due next, 1 for the first repeat after the reminder itself, so a
 * chain of [AlertChain.MAX_REPEATS] repeats is 13 alerts over one hour. Nothing here touches
 * Android: the arithmetic is checked directly, and the receiver only carries it out.
 */
data class AlertChainRecord(
    val eventId: String,
    val baseCode: Int,
    val index: Int,
    val nextAt: Instant,
    val eventStart: Instant,
    val title: String,
    val firstAt: Instant,
)

object AlertChain {

    /** Five minutes, her number. */
    const val INTERVAL_MINUTES = 5

    /** One hour of repeats, then it stops and the card says so. */
    const val MAX_REPEATS = 12

    fun windowSeconds(): Long = INTERVAL_MINUTES.toLong() * 60L * MAX_REPEATS

    /** The reminder itself plus its repeats. */
    fun alertsCount(): Int = MAX_REPEATS + 1

    /** The request code of repeat [index]; the reminder's own code stays untouched. */
    fun code(baseCode: Int, index: Int): Int = ("chain|$baseCode|$index").hashCode() and 0x7fffffff

    fun nextAfter(firedAt: Instant): Instant = firedAt.plusSeconds(INTERVAL_MINUTES * 60L)

    fun hasMore(index: Int): Boolean = index < MAX_REPEATS

    fun nextIndex(index: Int): Int = index + 1

    /** Over at the hour, not a moment after it: the last repeat fires exactly then. */
    fun expired(firstAt: Instant, now: Instant): Boolean =
        !now.isBefore(firstAt.plusSeconds(windowSeconds()))

    /**
     * Where a chain should carry on after a reboot. Never in the past, so a reboot cannot make a
     * phone burst through every missed repeat at once, and never dropped while its hour is open.
     */
    fun resumeAt(record: AlertChainRecord, now: Instant): Instant? = when {
        expired(record.firstAt, now) -> null
        record.nextAt.isAfter(now) -> record.nextAt
        else -> now.plusSeconds(5L)
    }

    /**
     * The chains to restore after a reboot: one per reminder, the furthest one, because the same
     * reminder must never come back as two chains.
     */
    fun resumeAll(records: List<AlertChainRecord>, now: Instant): List<Pair<AlertChainRecord, Instant>> =
        records.groupBy { it.baseCode }
            .mapNotNull { (_, same) -> same.maxByOrNull { it.index } }
            .mapNotNull { record -> resumeAt(record, now)?.let { record to it } }
            .sortedBy { it.second }

    /** A chain whose event is gone must not keep alerting: the event is the thing she can delete. */
    fun live(records: List<AlertChainRecord>, liveEventIds: Set<String>): List<AlertChainRecord> =
        records.filter { it.eventId in liveEventIds }

    fun summary(): String = "التنبيه يتكرر كل 5 دقائق حتى تُلغيه، ويتوقف بعد ساعة."

    fun body(): String =
        "يعمل حتى بعد إعادة تشغيل الهاتف. يتوقف عند إزالة الإشعار أو الضغط على «إيقاف»."

    fun stoppedText(): String = "توقف تكرار التنبيه بعد ساعة."

    fun dismissAction(): String = "إيقاف"

    /** The switch, as the settings table keeps it. On unless it was turned off. */
    const val SETTING_KEY_REPEAT = "alertRepeat"

    fun repeatEnabled(stored: String?): Boolean = stored != "0"

    /**
     * Whether the alert at [index] schedules the one after it. The switch is read when the alert
     * fires, not when the reminder was scheduled, so turning it off reaches a chain that is
     * already running.
     */
    fun continues(index: Int, repeat: Boolean): Boolean = repeat && hasMore(index)

    /**
     * The chains the platform has to cancel when the switch is turned off: all of them. Turning
     * it on cancels nothing.
     */
    fun chainsToStop(records: List<AlertChainRecord>, repeat: Boolean): List<AlertChainRecord> =
        if (repeat) emptyList() else records

    /** The card's wording with the switch on, and with it off. */
    fun onSummary(): String = summary()

    fun offSummary(): String = "تنبيه واحد في وقت الحدث، بلا تكرار."

    fun offBody(): String = "التنبيه الواحد يصل في وقته، ويُلغى بإزالته. تشغيل التكرار يوقف التذكيرات المجدولة عند تنبيهها التالي."
}

/**
 * The device's speaker, as the tone picker sees it: play one tone, stop whatever is playing.
 *
 * Behind an interface so the picker's behaviour can be checked without audio, and so the shared
 * code never names MediaPlayer.
 */
interface TonePlayer {
    fun play(tone: AlertSound)
    fun stop()
}

/**
 * What tapping a tone does, once: one tap, one play.
 *
 * The same tone tapped again replays it from the start; a different tone stops the previous one
 * first, so two tones never sound together; «صامت» stops whatever is playing and plays nothing,
 * which is why the chip still selects — silence is a choice, not a dead control. The preview is
 * the app's own audio, never a notification, so it cannot leave a reminder behind in the shade.
 */
class TonePreview(private val player: TonePlayer?) {

    /** The tone sounding right now, or null when nothing is playing. */
    var playing: AlertSound? = null
        private set

    fun tap(tone: AlertSound) {
        player?.stop()
        playing = null
        if (tone.silent) return
        player?.play(tone)
        playing = tone
    }

    fun stop() {
        player?.stop()
        playing = null
    }
}

/**
 * A tone chip's whole job in one place: select the tone, move the reminders to its channel, and
 * let her hear it. The screen calls this and the checks call the same function with a recording
 * bridge, so the wiring is exercised rather than described.
 */
object ToneSelection {
    fun tap(state: TaqwimState, tone: AlertSound, bridge: AlarmBridge?, preview: TonePreview?) {
        state.alertSound = tone
        bridge?.applySound()
        preview?.tap(tone)
    }
}
