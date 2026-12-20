package com.temzit.calender.shots

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState

/**
 * The desktop stand-in for Android's BackHandler: it registers whatever the app registered as
 * its back handler, so a check can press system back and the real handler runs.
 *
 * Unregistering is token-based on purpose. A dispose that clears unconditionally can wipe a
 * handler that a newer composition has already registered, which is how a check ends up pressing
 * back into nothing. The handler is only cleared by the registration that owns it.
 */
object DesktopBack {
    private var handler: (() -> Unit)? = null

    /** How many times anything has registered since the last [clear]. A lost press with a count
     *  of zero means the frame was never applied; a count above zero means the app registered
     *  and something later removed it. */
    var registrations = 0
        private set

    fun register(enabled: Boolean, onBack: () -> Unit) {
        registrations++
        handler = if (enabled) onBack else null
    }

    /** Clears only if [registered] is still the current handler. */
    fun unregister(registered: () -> Unit) {
        if (handler === registered) handler = null
    }

    /** How many times the app asked to leave. The harness stands in for the platform's finish. */
    var exits = 0
        private set

    fun exit() {
        exits++
    }

    fun clear() {
        handler = null
        registrations = 0
        exits = 0
    }

    /**
     * True when the app consumed the press; false when it asked the platform to leave.
     *
     * The app keeps one handler registered and enabled for its whole life, so "nothing
     * registered" is no longer a state a press can arrive in. What a press did is read from the
     * app's own answer: it asked to leave, or it did not.
     */
    fun press(): Boolean {
        val current = handler ?: return false
        val before = exits
        current()
        return exits == before
    }
}

@Composable
fun desktopBackHandler(enabled: Boolean, onBack: () -> Unit) {
    // The latest lambda, without re-registering on every recomposition: a new lambda identity per
    // frame used to churn the effect, and churn is what made the press race.
    val latest = rememberUpdatedState(onBack)
    val mine = remember { { latest.value() } }
    // Registered on every composition pass, so a press that arrives between a state change and the
    // effect running still finds a handler. The effect is keyed on nothing on purpose: keying it on
    // `enabled` meant a flip registered the handler and then the outgoing effect's dispose cleared
    // it again — the same token, cleared by the registration that had just replaced it. That was
    // the lost press the K4 probe kept catching.
    SideEffect { DesktopBack.register(enabled, mine) }
    DisposableEffect(Unit) {
        DesktopBack.register(enabled, mine)
        onDispose { DesktopBack.unregister(mine) }
    }
}
