package app.taqwim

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
import app.taqwim.alerts.AlarmBridge
import app.taqwim.data.BackupBridge
import app.taqwim.data.LocalBackup
import app.taqwim.alerts.LocalAlarms
import app.taqwim.theme.SystemBarsFrame
import app.taqwim.components.CalBottomBar
import app.taqwim.components.CalBottomBarHeight
import app.taqwim.components.CalReadable
import app.taqwim.components.CalSnackbar
import app.taqwim.model.Route
import app.taqwim.model.Section
import app.taqwim.screens.AgendaScreen
import app.taqwim.screens.CalendarsScreen
import app.taqwim.screens.CreateEventScreen
import app.taqwim.screens.EventDetailsScreen
import app.taqwim.screens.HomeScreen
import app.taqwim.screens.HomeSheets
import app.taqwim.screens.HijriScreen
import app.taqwim.screens.SearchScreen
import app.taqwim.screens.SettingsScreen
import app.taqwim.screens.SettingsSheets
import app.taqwim.state.TaqwimState
import app.taqwim.theme.CalTheme
import app.taqwim.theme.CalType
import app.taqwim.theme.DarkPalette
import app.taqwim.theme.Dims
import app.taqwim.theme.LightPalette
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
    val colors = app.taqwim.theme.Accents.palette(
        app.taqwim.theme.Accents.fromKey(state.accentKey),
        dark,
    )
    CalTheme(colors = colors, type = type) {
        CompositionLocalProvider(
            LocalLayoutDirection provides LayoutDirection.Rtl,
            app.taqwim.theme.LocalShowHijri provides state.showHijri,
            app.taqwim.theme.LocalShowWeekNumbers provides state.showWeekNumbers,
            LocalAlarms provides alarms,
            LocalBackup provides backup,
        ) {
            backHandler(state.canHandleBack()) { state.handleBack() }

            // One place keeps the system's alarms equal to the event list: a create, an edit, a
            // delete, an undo and the first launch all land here.
            LaunchedEffect(state.events, state.exceptions, alarms) {
                // Occurrences, not series rows: a weekly event needs an alarm on every week, not
                // only on the date it was created.
                alarms?.sync(state.alertInstances())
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
