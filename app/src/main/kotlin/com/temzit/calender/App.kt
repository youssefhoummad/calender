package com.temzit.calender

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.temzit.calender.alerts.AlarmBridge
import com.temzit.calender.data.BackupBridge
import com.temzit.calender.data.LocalBackup
import com.temzit.calender.alerts.LocalAlarms
import com.temzit.calender.theme.SystemBarsFrame
import com.temzit.calender.components.CalBottomBar
import com.temzit.calender.components.CalBottomBarHeight
import com.temzit.calender.components.CalReadable
import com.temzit.calender.components.CalSnackbar
import com.temzit.calender.model.Route
import com.temzit.calender.model.Section
import com.temzit.calender.screens.AgendaScreen
import com.temzit.calender.screens.CalendarsScreen
import com.temzit.calender.screens.CreateEventScreen
import com.temzit.calender.screens.EventDetailsScreen
import com.temzit.calender.screens.HomeScreen
import com.temzit.calender.screens.HomeSheets
import com.temzit.calender.screens.HijriScreen
import com.temzit.calender.screens.SearchScreen
import com.temzit.calender.screens.SettingsScreen
import com.temzit.calender.screens.SettingsSheets
import com.temzit.calender.state.TaqwimState
import com.temzit.calender.theme.CalTheme
import com.temzit.calender.theme.CalType
import com.temzit.calender.theme.DarkPalette
import com.temzit.calender.theme.Dims
import com.temzit.calender.theme.LightPalette
import kotlinx.coroutines.delay

/**
 * App root. The UI is Arabic-first, so the whole tree is laid out RTL regardless of the
 * device locale; every component reads its side from the layout direction.
 *
 * [backHandler] is the platform's system-back hook. Android passes BackHandler; the desktop
 * harness passes a registry so a check can press back for real. Either way the decision is
 * [TaqwimState.handleBack], so a back press closes the topmost surface and only leaves the
 * app from the root screen.
 */
@Composable
fun App(
    state: TaqwimState,
    type: CalType,
    backHandler: @Composable (Boolean, () -> Unit) -> Unit = { _, _ -> },
    /**
     * What the platform does when back has nothing left to close. The app keeps one handler
     * registered for its whole life and answers every press, so this is the only path that
     * leaves the app: Android finishes the activity, the harness counts the exit.
     */
    onExitApp: () -> Unit = {},
    /** The platform's alert plumbing. Null in the harness, where there is no notification system. */
    alarms: AlarmBridge? = null,
    /** The platform's file pickers, for backup and restore. Null in the harness. */
    backup: BackupBridge? = null,
    /** Asks the system for the calendar permission. Null in the harness, and on the local store. */
    onRequestCalendarPermission: (() -> Unit)? = null,
    /**
     * The two system bands, drawn by the app in its own colours. Zero on Android, where the
     * activity owns the window and passes the real insets to its own frame; the render harness
     * passes explicit heights because it has no system bars to measure.
     */
    statusBarHeight: Dp = 0.dp,
    navigationBarHeight: Dp = 0.dp,
) {
    // «تلقائي» follows the system and keeps following it: isSystemInDarkTheme reads the live
    // configuration, so a change while the app is open repaints. Choosing فاتح or غامق overrides
    // it until she chooses تلقائي again.
    val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
    val dark = when (state.themeMode) {
        "auto" -> systemDark
        "dark" -> true
        else -> false
    }
    // Every screen reads its accent from here, so the choice reaches all of them by construction.
    val colors = com.temzit.calender.theme.Accents.palette(
        com.temzit.calender.theme.Accents.fromKey(state.accentKey),
        dark,
    )
    CalTheme(colors = colors, type = type) {
        CompositionLocalProvider(
            LocalLayoutDirection provides LayoutDirection.Rtl,
            com.temzit.calender.theme.LocalShowHijri provides state.showHijri,
            com.temzit.calender.theme.LocalShowWeekNumbers provides state.showWeekNumbers,
            LocalAlarms provides alarms,
            LocalBackup provides backup,
        ) {
            // One handler, registered for as long as the app is composed, and enabled on every
            // route. Registering and unregistering it per route left a window where the press
            // arrived with nothing registered, which is the lost press K4 was catching: the
            // handler now always exists and reports whether it consumed the press, and the
            // platform leaves the app only when it did not.
            backHandler(true) { if (!state.handleBack()) onExitApp() }

            // One place keeps the system's alarms equal to the event list: a create, an edit, a
            // delete, an undo and the first launch all land here.
            LaunchedEffect(state.events, state.exceptions, alarms) {
                // Occurrences, not series rows: a weekly event needs an alarm on every week, not
                // only on the date it was created.
                alarms?.sync(state.alertInstances(), state.alertSound, state.repeatAlerts)
            }

            SystemBarsFrame(
                colors = colors,
                statusBarHeight = statusBarHeight,
                navigationBarHeight = navigationBarHeight,
            ) {
            Box(Modifier.fillMaxSize().background(colors.background)) {
                when (val current = state.route) {
                    is Route.Home -> HomeShell(state, onRequestCalendarPermission)

                    is Route.Create -> {
                        // The form arrives as a sheet over the calendar rather than as a new
                        // screen: the spec asks for a bottom sheet, and the day she came from stays
                        // visible behind it, which is the context she is filling it in.
                        Box(Modifier.fillMaxSize()) {
                            HomeShell(state, onRequestCalendarPermission)
                            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.32f)))
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .padding(top = Dims.xxl * 2)
                                    .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                                    .background(colors.background),
                            ) {
                                CalReadable {
                                    CreateEventScreen(
                                        state = state,
                                        onClose = { state.handleBack() },
                                        onSaved = { id -> state.finishSave(id) },
                                    )
                                }
                            }
                        }
                    }

                    is Route.Hijri -> CalReadable { HijriScreen(state) }
                    is Route.Calendars -> CalReadable {
                        CalendarsScreen(
                            state = state,
                            onBack = { state.handleBack() },
                        )
                    }

                    is Route.Details -> CalReadable {
                        EventDetailsScreen(
                            state = state,
                            eventId = current.eventId,
                            onBack = { state.handleBack() },
                            onEdit = { id -> state.openEdit(id) },
                            onDelete = { id ->
                                state.delete(id)
                                state.route = Route.Home
                            },
                        )
                    }
                }

                state.snackbar?.let { snackbar ->
                    LaunchedEffect(snackbar) {
                        delay(5000)
                        state.dismissSnackbar()
                    }
                    Box(Modifier.align(Alignment.BottomCenter).padding(Dims.m)) {
                        CalSnackbar(
                            message = snackbar.message,
                            actionLabel = snackbar.actionLabel,
                            onAction = {
                                if (snackbar.undo) state.undoDelete() else state.dismissSnackbar()
                            },
                        )
                    }
                }

                // Sheets last, so their scrim covers every screen and the navigation bar too. The
                // bar is drawn by the shell, outside the screens' area, so a sheet composed inside
                // a screen dims the content and leaves the bar bright behind it.
                val barInset = if (state.route is Route.Home) CalBottomBarHeight else 0.dp
                HomeSheets(state, barInset)
                SettingsSheets(state, backup, barInset)
            }
            }
        }
    }
}

@Composable
private fun HomeShell(state: TaqwimState, onRequestCalendarPermission: (() -> Unit)? = null) {
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) {
                when (state.section) {
                    Section.CALENDAR -> HomeScreen(state)
                    // Everything that is a list, a form or prose is held to a reading measure on
                    // a wide screen; the calendar itself decides its own width.
                    Section.SEARCH -> CalReadable { SearchScreen(state) }
                    Section.AGENDA -> CalReadable { AgendaScreen(state) }
                    Section.SETTINGS -> CalReadable { SettingsScreen(state, onRequestCalendarPermission) }
                }
                // A short fade at the viewport edge: content that continues below reads as
                // continuing, not as clipped by the navigation bar.
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(14.dp)
                        .background(
                            Brush.verticalGradient(listOf(Color.Transparent, CalTheme.colors.background)),
                        ),
                )
            }
            CalBottomBar(current = state.section, onSelect = { state.selectSection(it) })
        }
    }
}
