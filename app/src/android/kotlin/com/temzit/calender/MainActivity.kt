package com.temzit.calender

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.temzit.calender.alerts.AndroidAlarms
import com.temzit.calender.data.AndroidBackup
import com.temzit.calender.data.EventBootstrap
import com.temzit.calender.data.RoomEventStore
import com.temzit.calender.data.SampleData
import com.temzit.calender.data.TaqwimDatabase
import com.temzit.calender.state.TaqwimState
import com.temzit.calender.theme.CalType
import java.time.LocalDate
import java.time.ZoneId

class MainActivity : ComponentActivity() {

    /**
     * What another app asked for, queued instead of held in a state the handler clears.
     *
     * The handler used to read a state and set it to null as its first act, which changed the key
     * of the effect that was running it. Compose cancels an effect whose key changes, so the one
     * branch that suspends - the calendar file, which waits for the store and then reads the uri -
     * was cancelled before it parsed anything: no sheet, no message, nothing in the calendar. A
     * queue has no key to change, so a request outlives its own handling, and a second file that
     * arrives while the first is being read waits its turn instead of replacing it.
     * singleTop means a second request arrives through onNewIntent rather than a new instance.
     */
    private val requests =
        kotlinx.coroutines.channels.Channel<com.temzit.calender.calendar.CalendarRequest>(
            kotlinx.coroutines.channels.Channel.BUFFERED,
        )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Every word the app shows comes from res/values/strings.xml; this is where the app hands
        // the resolved text to the shared code.
        com.temzit.calender.strings.Strings.install(
            com.temzit.calender.strings.StrAndroidIds.all.mapValues { (_, id) -> getString(id) },
            com.temzit.calender.strings.StrAndroidIds.arrays.mapValues { (_, id) -> resources.getStringArray(id).toList() },
        )
        requests.trySend(readCalendarRequest(intent))
        enableEdgeToEdge()
        val zone: ZoneId = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        setContent {
            val store = remember {
                RoomEventStore(TaqwimDatabase.open(applicationContext).eventDao())
            }
            val state = remember {
                // Nothing is read here: the database is opened and read in the effect below, off
                // the UI thread. Building the state used to run four blocking queries before the
                // first frame, which is the defect this replaces.
                TaqwimState(
                    initialEvents = emptyList(),
                    today = today,
                    deviceZone = zone,
                    initialCalendars = emptyList(),
                    store = store,
                )
            }
            androidx.compose.runtime.LaunchedEffect(Unit) {
                // No seeding: a real first run is empty, which is what she asked for. The sweep
                // removes what an earlier build seeded, on the first launch of this build and
                // after every restore, because an old backup carries those rows back in.
                store.open()
                state.hydrate()
                com.temzit.calender.data.SampleCleanup.sweep(store, today, zone)
                state.reload()
            }
            // Notifications: the bridge schedules the reminders, the activity owns the permission
            // dialog, and the revision counter makes the settings row re-read the state after the
            // user answers it.
            // An intent that started the app, or that arrived while it was open, opens the editor
            // prefilled, moves the calendar to the requested moment, or imports the calendar file
            // another app handed over.
            androidx.compose.runtime.LaunchedEffect(Unit) {
                // One collector for the life of the composition: it is keyed on nothing that the
                // handling itself writes, so nothing here can cancel the request it is handling.
                for (request in requests) when (request) {
                    is com.temzit.calender.calendar.CalendarRequest.NewEvent -> state.openCreateFromIntent(request)
                    is com.temzit.calender.calendar.CalendarRequest.OpenAt -> state.openAtInstant(request.instant)
                    is com.temzit.calender.calendar.CalendarRequest.ImportFile -> {
                        // The store is read before the import decides anything about calendars; a
                        // calendar made before that first read is a calendar the read does not see.
                        var waited = 0
                        while (!state.hydrated && waited < 400) {
                            kotlinx.coroutines.delay(25)
                            waited++
                        }
                        val text = readCalendarFile(request.uri)
                        if (text == null) {
                            state.snackbar = TaqwimState.Snackbar(
                                com.temzit.calender.strings.str(com.temzit.calender.strings.StrKeys.other_86),
                            )
                        } else {
                            state.importFromFile(text)
                        }
                    }
                    com.temzit.calender.calendar.CalendarRequest.None -> Unit
                }
            }
            val alarms = remember { AndroidAlarms(applicationContext) }
            var permissionRevision by remember { mutableIntStateOf(0) }
            var pendingImport by remember { mutableStateOf<((com.temzit.calender.data.Snapshot?) -> Unit)?>(null) }
            val permissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission(),
            ) { _ ->
                alarms.markAsked()
                permissionRevision++
            }
            remember(alarms) {
                alarms.onRequestPermission = {
                    permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                alarms
            }

            // Android's own share sheet, wired once: the app never sends anything by itself.
            androidx.compose.runtime.LaunchedEffect(Unit) {
                com.temzit.calender.data.ShareBridge.handler = { text ->
                    val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(android.content.Intent.EXTRA_TEXT, text)
                    }
                    startActivity(android.content.Intent.createChooser(send, "مشاركة الحدث"))
                }
                com.temzit.calender.data.LocationBridge.handler = { address ->
                    runCatching {
                        startActivity(
                            android.content.Intent(
                                android.content.Intent.ACTION_VIEW,
                                android.net.Uri.parse("geo:0,0?q=" + android.net.Uri.encode(address)),
                            ),
                        )
                    }.isSuccess
                }
            }

            // Which store the screens talk to. The local store is always built, because it holds
            // the settings and the backup; the Android store is built on demand, and only after the
            // permission it needs has been granted.
            var calendarPermission by remember { mutableIntStateOf(0) }
            // One automatic request per launch. Without this guard a denial re-triggers the effect
            // that just failed, which is a dialog she can never get rid of.
            var calendarAsked by remember { mutableStateOf(false) }
            // Read and write together: asking for read alone let her open the editor and then
            // crash the app on the write, which is exactly the failure this pair prevents.
            val calendarPermissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestMultiplePermissions(),
            ) { granted ->
                // Record what the system answered, per permission, so the panel can show it.
                PermissionLog.results = granted
                calendarPermission++
            }
            val calendarPermissions = arrayOf(
                Manifest.permission.READ_CALENDAR,
                Manifest.permission.WRITE_CALENDAR,
            )
            fun askCalendarPermission() {
                PermissionLog.requested = calendarPermissions.toList()
                PermissionLog.attempts++
                calendarPermissionLauncher.launch(calendarPermissions)
            }
            // A permission request made before the activity is resumed is dropped without a dialog,
            // which looks exactly like a refusal. The observer further down sets this on ON_RESUME,
            // and nothing is asked before it is true.
            var resumed by remember { mutableStateOf(false) }
            androidx.compose.runtime.LaunchedEffect(state.storeKind, calendarPermission, resumed) {
                if (state.storeKind != "android") {
                    state.swapStore(store)
                    return@LaunchedEffect
                }
                val granted = checkSelfPermission(Manifest.permission.READ_CALENDAR) ==
                    android.content.pm.PackageManager.PERMISSION_GRANTED &&
                    checkSelfPermission(Manifest.permission.WRITE_CALENDAR) ==
                    android.content.pm.PackageManager.PERMISSION_GRANTED
                if (!granted) {
                    if (!calendarAsked && resumed) {
                        calendarAsked = true
                        PermissionLog.askedAfterResume = true
                        askCalendarPermission()
                    }
                    // Still swap to the provider: it reports what it can read, and the panel says
                    // which grant is missing, so a denied write is visible rather than silent.
                    state.swapStore(com.temzit.calender.data.ProviderEventStore(applicationContext, store, zone))
                    return@LaunchedEffect
                }
                state.swapStore(com.temzit.calender.data.ProviderEventStore(applicationContext, store, zone))
                // The alarms were planned from the other store's events, so they are rebuilt from
                // this one: an alarm must not outlive the event it belongs to. Occurrences, not
                // series rows: a weekly event needs its reminder every week, and this is the one
                // sync that runs when the phone's calendars are picked and nothing is edited after.
                alarms.sync(state.alertInstances(), state.alertSound, state.repeatAlerts)
            }
            // The permission broadcast is not guaranteed on every OEM build, so the same rebuild
            // also runs whenever the app comes back to the front. It is idempotent: the request
            // code is the reminder's identity, so a rebuild replaces rather than duplicates.
            val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
            androidx.compose.runtime.DisposableEffect(lifecycleOwner, alarms) {
                val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                    if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                        resumed = true
                        // The phone may have crossed midnight or a time zone while the app was in
                        // the background: today and the zone are re-read before anything is drawn.
                        state.refreshClock()
                        permissionRevision++
                        Thread { alarms.resyncFromDatabase() }.start()
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }
            // Backup: the owner picks the file location through the system picker, so the file can
            // leave the phone. Restoring reloads the state in place instead of relaunching.
            val backup = remember {
                AndroidBackup(
                    context = applicationContext,
                    store = store,
                    onDone = { message -> state.snackbar = TaqwimState.Snackbar(message) },
                    afterRestore = {
                        // A backup written by an older build brings the sample rows back with it,
                        // so the sweep runs again here and not only on first launch. Both run on
                        // the state's own scope, never on the thread that answered the picker.
                        state.sweepAfterRestore()
                    },
                )
            }
            val exportLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.CreateDocument("application/json"),
            ) { uri -> if (uri != null) backup.writeTo(uri) }
            val importLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocument(),
            ) { uri ->
                val callback = pendingImport
                pendingImport = null
                if (uri != null && callback != null) backup.readChosen(uri, callback)
            }
            // The iCalendar pickers are declared out here, where a launcher may be registered, and
            // only their launch calls are handed to the bridge.
            var icsCallback by remember { mutableStateOf<((String?) -> Unit)?>(null) }
            val icsExportLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.CreateDocument("text/calendar"),
            ) { uri -> if (uri != null) backup.writePendingText(uri) }
            val icsImportLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocument(),
            ) { uri ->
                val callback = icsCallback
                if (uri != null && callback != null) backup.readText(uri, callback)
            }
            remember(backup) {
                backup.onTextExportRequest = { name -> icsExportLauncher.launch(name) }
                backup.onTextImportRequest = { onPicked ->
                    icsCallback = onPicked
                    icsImportLauncher.launch(arrayOf("text/calendar", "text/plain", "application/octet-stream"))
                }
                backup.onExportRequest = { suggested -> exportLauncher.launch(suggested) }
                backup.onImportRequest = { onPicked ->
                    pendingImport = onPicked
                    importLauncher.launch(arrayOf("application/json", "*/*"))
                }
                backup
            }
            val type = remember {
                CalType(
                    bodyFamily = FontFamily(Font(R.font.noto_sans_arabic_regular, FontWeight.Normal)),
                    mediumFamily = FontFamily(Font(R.font.noto_sans_arabic_medium, FontWeight.Medium)),
                    semiboldFamily = FontFamily(Font(R.font.noto_sans_arabic_semibold, FontWeight.SemiBold)),
                )
            }
            // The bars are the app's own: Android 15 forces edge-to-edge and ignores the window's
            // bar colours, so the activity paints the two bands and insets the content by the real
            // insets. The icons flip with the colour they sit on, not with the theme's name.
            val density = androidx.compose.ui.platform.LocalDensity.current
            val statusBarHeight = with(density) {
                androidx.compose.foundation.layout.WindowInsets.statusBars.getTop(this).toDp()
            }
            val navigationBarHeight = with(density) {
                androidx.compose.foundation.layout.WindowInsets.navigationBars.getBottom(this).toDp()
            }
            val barDark = when (state.themeMode) {
                "auto" -> androidx.compose.foundation.isSystemInDarkTheme()
                "dark" -> true
                else -> false
            }
            val barColors = com.temzit.calender.theme.Accents.palette(
                com.temzit.calender.theme.Accents.fromKey(state.accentKey),
                barDark,
            )
            val statusColor = com.temzit.calender.theme.SystemBars.statusBarColor(barColors)
            val navigationColor = com.temzit.calender.theme.SystemBars.navigationBarColor(barColors)
            androidx.compose.runtime.SideEffect {
                val controller = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
                controller.isAppearanceLightStatusBars =
                    com.temzit.calender.theme.SystemBars.useDarkIcons(statusColor)
                controller.isAppearanceLightNavigationBars =
                    com.temzit.calender.theme.SystemBars.useDarkIcons(navigationColor)
            }
            com.temzit.calender.theme.SystemBarsFrame(
                colors = barColors,
                statusBarHeight = statusBarHeight,
                navigationBarHeight = navigationBarHeight,
            ) {
                // No key(): the counter used to wrap the whole app, so every resume destroyed and
                // rebuilt it — scroll positions and every remember{} went with it. The permission
                // state is read through the state holder, which recomposes only what shows it.
                run {
                    App(
                        state = state,
                        type = type,
                        // System back: close the topmost surface, then the screen, then the
                        // section, and only leave the app from the root.
                        backHandler = { _, onBack -> BackHandler(enabled = true, onBack = onBack) },
                        // Back had nothing of ours left to close: the activity goes away, which is
                        // what the system's own back does at the root.
                        onExitApp = { finish() },
                        alarms = alarms,
                        backup = backup,
                        onRequestCalendarPermission = { askCalendarPermission() },
                    )
                }
            }
        }
    }

    /**
     * The two static bridges hold lambdas that capture this activity; left in place they would
     * keep it alive after it is gone. Cleared here, and set again by the next instance.
     */
    override fun onDestroy() {
        com.temzit.calender.data.ShareBridge.handler = null
        com.temzit.calender.data.LocationBridge.handler = null
        super.onDestroy()
    }

    /**
     * A second calendar intent while the app is already open. Without this the activity would be
     * reused and the intent silently dropped.
     */
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        requests.trySend(readCalendarRequest(intent))
    }

    /**
     * Reads only the calendar contract's own keys, and only as values: nothing here resolves the
     * incoming uri against the system provider, which the app does not have permission to read.
     */
    private fun readCalendarRequest(intent: android.content.Intent?): com.temzit.calender.calendar.CalendarRequest {
        if (intent == null) return com.temzit.calender.calendar.CalendarRequest.None
        val keys = listOf(
            com.temzit.calender.calendar.CalendarIntent.EXTRA_BEGIN,
            com.temzit.calender.calendar.CalendarIntent.EXTRA_END,
            com.temzit.calender.calendar.CalendarIntent.EXTRA_ALL_DAY,
            com.temzit.calender.calendar.CalendarIntent.EXTRA_TITLE,
            com.temzit.calender.calendar.CalendarIntent.EXTRA_DESCRIPTION,
            com.temzit.calender.calendar.CalendarIntent.EXTRA_LOCATION,
        )
        // Another app's extras are not guaranteed to be readable: a bad parcelable throws here,
        // and that must land as "nothing to open", not as a crash on launch.
        val extras = runCatching {
            keys.associateWith { key ->
                @Suppress("DEPRECATION")
                intent.extras?.get(key)
            }
        }.getOrDefault(emptyMap())
        // A share carries its file in EXTRA_STREAM rather than in the uri, and a wrong type there
        // must not end the launch either.
        val stream = runCatching {
            @Suppress("DEPRECATION")
            (intent.extras?.get(android.content.Intent.EXTRA_STREAM) as? android.net.Uri)?.toString()
        }.getOrNull()
        return runCatching {
            com.temzit.calender.calendar.CalendarIntent.parse(
                intent.action,
                intent.dataString,
                intent.type,
                stream,
                extras,
            )
        }.getOrDefault(com.temzit.calender.calendar.CalendarRequest.None)
    }

    /**
     * The calendar file an intent points at, read off the UI thread and capped the way a backup is:
     * a uri another app chose may point at anything, and a video read into memory would end the app
     * instead of saying no.
     */
    private suspend fun readCalendarFile(uri: String): String? =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                contentResolver.openInputStream(android.net.Uri.parse(uri))?.use { input ->
                    val buffer = java.io.ByteArrayOutputStream()
                    val chunk = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(chunk)
                        if (read <= 0) break
                        buffer.write(chunk, 0, read)
                        if (buffer.size() > com.temzit.calender.data.Backup.MAX_TEXT_LENGTH) return@use null
                    }
                    buffer.toByteArray().toString(Charsets.UTF_8)
                }
            }.getOrNull()
        }
}
