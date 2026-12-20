package com.temzit.calender.shots

import com.temzit.calender.model.Route

/**
 * The back-press probe: the same cycle K4 runs, but it reports what the registry looked like at
 * the moment of the press, so a lost press can be attributed instead of counted.
 *
 * A lost press with `registrations == 0` means no frame was applied before the press; a count
 * above zero means the app did register and something removed it afterwards. Those are different
 * bugs and they need different fixes, so the probe separates them.
 */
fun runBackProbe(cycles: Int) {
    var lostWithNoRegistration = 0
    var lostAfterRegistration = 0
    var wrongRoute = 0
    var presses = 0
    val samples = StringBuilder()

    repeat(cycles) { cycle ->
        DesktopBack.clear()
        val loopState = freshState()
        val scene = androidx.compose.ui.ImageComposeScene(
            width = 360,
            height = 800,
            density = androidx.compose.ui.unit.Density(1f),
        ) {
            com.temzit.calender.App(
                state = loopState,
                type = desktopType(),
                backHandler = { enabled, onBack -> desktopBackHandler(enabled, onBack) },
                onExitApp = { DesktopBack.exit() },
            )
        }
        loopState.openEdit("ev-2")
        // Two frames: the first composes, the second applies the handler registration with the
        // enabled flag for the new route. One frame left a window where the registry still held the
        // previous screen's state, so the press was refused and counted as lost — a race in the
        // probe, not in the app.
        scene.render()
        scene.render()
        val registrationsBeforePress = DesktopBack.registrations
        presses++
        val landed = DesktopBack.press()
        if (!landed) {
            if (registrationsBeforePress == 0) lostWithNoRegistration++ else lostAfterRegistration++
            if (samples.length < 600) {
                samples.append(
                    "cycle=$cycle lost registrations=$registrationsBeforePress " +
                        "route=${loopState.route::class.simpleName} " +
                        "canHandle=${loopState.canHandleBack()} ",
                )
            }
            loopState.openEdit("ev-2")
            scene.render()
            scene.render()
        } else {
            scene.render()
            if (loopState.route !is Route.Details) {
                wrongRoute++
                if (samples.length < 600) {
                    samples.append("cycle=$cycle wrong-route=${loopState.route} ")
                }
            }
        }
        scene.close()
    }

    println(
        "K4PROBE cycles=$cycles presses=$presses " +
            "lostNoRegistration=$lostWithNoRegistration lostAfterRegistration=$lostAfterRegistration " +
            "wrongRoute=$wrongRoute $samples",
    )
}
