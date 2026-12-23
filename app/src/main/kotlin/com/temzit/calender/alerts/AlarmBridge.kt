package com.temzit.calender.alerts

import androidx.compose.runtime.staticCompositionLocalOf
import com.temzit.calender.model.CalEvent

/**
 * The alert side of the app, as the screens see it.
 *
 * Everything here is platform work: asking for the notification permission, opening the system
 * settings after a refusal, and handing the alarm plan to AlarmManager. The screens only need to
 * show the state and offer the one action that state allows, so they talk to this interface and
 * the shared code stays free of Android.
 */
interface AlarmBridge {

    /** Whether the app may post notifications right now. */
    fun permission(): AlertPermission

    /** The live state of every permission a reminder depends on, plus the last test's timing. */
    fun state(): AlertState

    /** Ask the system to allow exact alarms (Android 12+). */
    fun requestExactAlarm()

    /** Offer the battery-optimisation exemption. Never blocks anything. */
    fun openBatterySettings()

    /**
     * Schedule one real notification a minute out, through the same channel and receiver a
     * reminder uses, so the delay she measures is the delay a reminder would get.
     */
    fun runTest()

    /** Ask the system for the notification permission (Android 13+). No-op otherwise. */
    fun requestPermission()

    /** Open this app's notification settings, for the case where asking again does nothing. */
    fun openSystemSettings()

    /**
     * Make the system hold exactly the alarms this event list needs: new reminders scheduled,
     * moved reminders rescheduled, deleted events' alarms cancelled.
     */
    fun sync(events: List<CalEvent>, sound: AlertSound, repeat: Boolean)

    /**
     * The chosen tone changed: move the reminders to that tone's channel and delete the ones left
     * behind. Nothing on Android can change a channel's sound after it exists, which is why the
     * channel is the choice. A platform without channels does nothing.
     *
     * The tone arrives as an argument rather than being read back from the store: a bridge built
     * by a receiver owns no store, and a store that was never opened answers every setting with
     * null, which is how the chosen tone used to be replaced by the default.
     */
    fun applySound(tone: AlertSound) {}

    /**
     * The repeat switch changed: remember it where the alarm receiver can read it, and when it is
     * turned off, cancel every chain that is running. Turning it off is not only "no new chains":
     * a chain already going has to die, or the alert keeps coming back after she said once.
     *
     * The value arrives from the screen for the same reason the tone does.
     */
    fun applyRepeat(enabled: Boolean) {}

    /**
     * The speaker, for the picker's preview. Null where there is no audio, which is why the
     * preview is optional everywhere instead of assumed.
     */
    fun tonePlayer(): TonePlayer? = null
}

/**
 * The bridge, when the platform provides one. Null in the render harness and in the checks, which
 * is why every caller has to handle its absence instead of assuming notifications exist.
 */
val LocalAlarms = staticCompositionLocalOf<AlarmBridge?> { null }
