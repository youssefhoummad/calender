package com.temzit.calender.shots

import androidx.compose.runtime.Composable
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.unit.Density
import com.temzit.calender.App
import com.temzit.calender.alerts.AlertPermission
import com.temzit.calender.calendar.EditScope
import com.temzit.calender.calendar.RecurrenceExpander
import com.temzit.calender.calendar.RecurrenceRule
import com.temzit.calender.components.CalScopeSheet
import com.temzit.calender.components.ScopeSheetMode
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.background
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.temzit.calender.theme.CalTheme
import com.temzit.calender.theme.DarkPalette
import com.temzit.calender.theme.LightPalette
import com.temzit.calender.alerts.AlarmBridge
import com.temzit.calender.model.CalEvent
import com.temzit.calender.model.Route
import com.temzit.calender.data.BackupBridge
import com.temzit.calender.data.SampleData
import com.temzit.calender.model.Section
import com.temzit.calender.model.ViewMode
import com.temzit.calender.state.TaqwimState
import com.temzit.calender.theme.CalType
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import java.time.LocalDate
import java.time.LocalTime

/** Phone frame the screenshots are rendered in: 360 x 800 dp at 3x = 1080 x 2400 px. */
const val WIDTH_DP = 360
const val HEIGHT_DP = 800
const val DENSITY = 3f

fun desktopType(): CalType = CalType(
    bodyFamily = FontFamily(Font(resource = "fonts/noto_sans_arabic_regular.ttf", weight = FontWeight.Normal)),
    mediumFamily = FontFamily(Font(resource = "fonts/noto_sans_arabic_medium.ttf", weight = FontWeight.Medium)),
    semiboldFamily = FontFamily(Font(resource = "fonts/noto_sans_arabic_semibold.ttf", weight = FontWeight.SemiBold)),
)

val TODAY: LocalDate = LocalDate.of(2026, 12, 17)

/**
 * A day with one event that has finished, one happening now and one still to come, around the
 * fixed clock at 9:35: 08:00-09:00 past, 09:00-10:00 live, 11:00-12:00 later.
 */
fun pastNowLaterState(dark: Boolean): TaqwimState {
    val state = TaqwimState(
        initialEvents = emptyList(),
        today = TODAY,
        deviceZone = SampleData.zone,
        initialCalendars = SampleData.calendars,
        clock = { java.time.LocalTime.of(9, 35) },
    ).apply { darkTheme = dark }
    listOf(
        Triple("مراجعة العقد", 8, 9),
        Triple("مكالمة مع الفريق", 9, 10),
        Triple("غداء مع سارة", 11, 12),
        Triple("عشاء مع العائلة", 18, 19),
    ).forEach { (title, from, to) ->
        state.save(
            state.newDraft(TODAY).copy(
                title = title,
                startHour = from, startMinute = 0, endHour = to, endMinute = 0,
                calendarId = "work",
            ),
        )
    }
    state.section = com.temzit.calender.model.Section.AGENDA
    return state
}

/** A bridge with no pickers, so the file cards render in a shot without touching a filesystem. */
private object NoopBackup : com.temzit.calender.data.BackupBridge {
    override fun export() {}
    override fun chooseImport(onPicked: (com.temzit.calender.data.Snapshot?) -> Unit) { onPicked(null) }
    override fun applyRestore(snapshot: com.temzit.calender.data.Snapshot) {}
}

/** A store that reports a denied permission, so the empty-state message can be seen and measured. */
private class DeniedStore : com.temzit.calender.data.EventStore {
    override suspend fun loadEvents(): List<CalEvent> = emptyList()
    override suspend fun loadCalendars(): List<com.temzit.calender.model.CalendarAccount> = emptyList()
    override suspend fun upsert(event: CalEvent) {}
    override suspend fun delete(id: String) {}
    override suspend fun count(): Int = 0
    override suspend fun isSeeded(): Boolean = true
    override suspend fun markSeeded() {}
    override suspend fun upsertCalendar(calendar: com.temzit.calender.model.CalendarAccount, position: Int) {}
    override suspend fun deleteCalendar(id: String) {}
    override suspend fun isCalendarsSeeded(): Boolean = true
    override suspend fun markCalendarsSeeded() {}
    override suspend fun loadExceptions(): List<com.temzit.calender.calendar.RecurrenceException> = emptyList()
    override suspend fun upsertException(exception: com.temzit.calender.calendar.RecurrenceException) {}
    override suspend fun deleteException(id: String) {}
    override fun setting(key: String): String? = if (key == "storeKind") "android" else null
    override fun putSetting(key: String, value: String) {}
    override fun status(): com.temzit.calender.data.StoreStatus = com.temzit.calender.data.StoreStatus.NoPermission
    override suspend fun diagnostics(): com.temzit.calender.data.ProviderDiagnostics = com.temzit.calender.data.ProviderDiagnostics(
        readGranted = true,
        writeGranted = false,
        calendarsRaw = 4,
        calendarsVisible = 3,
        calendarsNotDeleted = 4,
        calendarsBoth = 3,
        calendarsKept = 4,
        writable = 1,
        rows = listOf(
            com.temzit.calender.data.ProviderDiagnostics.CalendarRow(1, "محلي", "محلي", "LOCAL", 1, 700, 1, 0),
            com.temzit.calender.data.ProviderDiagnostics.CalendarRow(3, "me@gmail.com", "me@gmail.com", "com.google", 1, 500, 1, 0),
            com.temzit.calender.data.ProviderDiagnostics.CalendarRow(4, "العطل", "me@gmail.com", "com.google", 0, 200, null, null),
        ),
        instances = 37,
        instancesUnmatched = 2,
        windowFrom = "2025-12-18",
        windowTo = "2028-12-18",
        providerPackage = "com.android.providers.calendar",
        providerVersion = "15",
    )
}

fun freshState(dark: Boolean = false): TaqwimState =
    TaqwimState(
        initialEvents = SampleData.events(TODAY),
        today = TODAY,
        deviceZone = SampleData.zone,
        initialCalendars = SampleData.calendars,
        // A fixed clock, so the current-time marker sits at a known place in every render.
        clock = { LocalTime.of(9, 35) },
    ).apply { darkTheme = dark }

/**
 * Three events stacked on today's morning, so the grid has a real overlap cluster to lay out:
 * 09:30-10:30, 10:00-11:30, 10:30-12:00 and 11:00-12:30 all touch, which is four events across
 * three columns.
 */
fun withOverlaps(state: TaqwimState): TaqwimState {
    state.save(
        state.newDraft(TODAY).copy(
            title = "مكالمة مع الفريق", startHour = 10, startMinute = 0, endHour = 11, endMinute = 30,
            calendarId = "study", colorArgb = 0xFF0A84FF,
        ),
    )
    state.save(
        state.newDraft(TODAY).copy(
            title = "ورشة المنتج", startHour = 10, startMinute = 30, endHour = 12, endMinute = 0,
            calendarId = "family", colorArgb = 0xFFFF9500,
        ),
    )
    state.save(
        state.newDraft(TODAY).copy(
            title = "اجتماع العميل", startHour = 11, startMinute = 0, endHour = 12, endMinute = 30,
            calendarId = "work", colorArgb = 0xFFFF3B30,
        ),
    )
    return state
}

/**
 * Stands in for the platform's notification bridge in the render harness: it reports a chosen
 * permission state so the settings row can be rendered in each of its states. It schedules
 * nothing, and the harness has no notification system to schedule into.
 */
class FakeAlarms(
    private val state: AlertPermission,
    private val exact: com.temzit.calender.alerts.ExactState = com.temzit.calender.alerts.ExactState.GRANTED,
    private val dndOn: Boolean = false,
    private val testScheduledAt: Long? = null,
    private val testDeliveredAt: Long? = null,
) : AlarmBridge {
    override fun permission(): AlertPermission = state
    override fun state(): com.temzit.calender.alerts.AlertState = com.temzit.calender.alerts.AlertState(
        permission = state,
        exact = exact,
        dndOn = dndOn,
        testScheduledAt = testScheduledAt,
        testDeliveredAt = testDeliveredAt,
    )
    override fun requestPermission() {}
    override fun openSystemSettings() {}
    override fun requestExactAlarm() {}
    override fun openBatterySettings() {}
    override fun runTest() {}
    override fun sync(events: List<CalEvent>, sound: com.temzit.calender.alerts.AlertSound, repeat: Boolean) {}

    /** What the checks look at: how often the picker asked the platform to move channels. */
    var soundApplied = 0
        private set

    /** Every play and stop the picker asked for, in order, for the preview checks. */
    val audio = mutableListOf<String>()

    override fun applySound(tone: com.temzit.calender.alerts.AlertSound) {
        soundApplied++
        tonesApplied += tone.key
    }

    /** Every tone the picker handed to the platform, in order, so the wiring is checked not assumed. */
    val tonesApplied = mutableListOf<String>()

    override fun applyRepeat(enabled: Boolean) {
        repeatApplied += "$enabled"
    }

    /** Every repeat switch answer the screen handed to the platform, in order. */
    val repeatApplied = mutableListOf<String>()

    override fun tonePlayer(): com.temzit.calender.alerts.TonePlayer = object : com.temzit.calender.alerts.TonePlayer {
        override fun play(tone: com.temzit.calender.alerts.AlertSound) {
            audio += "play:${tone.key}"
        }

        override fun stop() {
            audio += "stop"
        }
    }
}

/**
 * A weekly series on today's date, with the first occurrence cancelled, so the cancelled-reveal
 * render has something real to reveal.
 */
fun withCancelledSeries(state: TaqwimState): TaqwimState {
    val series = state.save(
        state.newDraft(TODAY).copy(
            title = "اجتماع أسبوعي",
            startHour = 9, startMinute = 30, endHour = 10, endMinute = 30,
            calendarId = "work",
            recurrenceRule = "FREQ=WEEKLY",
        ),
    )!!.event
    state.deleteScoped(RecurrenceExpander.instanceId(series.id, TODAY), EditScope.THIS_ONLY)
    return state
}

/** Stands in for the file pickers in the harness, where there is no document chooser. */
class FakeBackup(private val file: com.temzit.calender.data.Snapshot? = null) : BackupBridge {
    override fun export() {}
    override fun chooseImport(onPicked: (com.temzit.calender.data.Snapshot?) -> Unit) { onPicked(file) }
    override fun applyRestore(snapshot: com.temzit.calender.data.Snapshot) {}
}

fun createDraft(state: TaqwimState) = state.newDraft(TODAY).copy(
    title = "مراجعة تصميم التطبيق",
    location = "مكتب المراكش، الطابق الثالث",
    startHour = 16,
    startMinute = 0,
    endHour = 17,
    endMinute = 30,
    calendarId = "work",
    colorArgb = 0xFFFF3B30,
    reminderMinutes = listOf(10),
    notes = "نراجع الشاشات الثلاث مع الفريق قبل التسليم، ونغلق ملاحظات المراجعة الأولى.",
)

fun main(args: Array<String>) {
    // The words the app shows, from the same strings.xml the APK is built from: the harness has no
    // Android resources, so it reads the table the build generated out of them.
    com.temzit.calender.strings.Strings.install(
        com.temzit.calender.strings.StrDesktopValues.all,
        com.temzit.calender.strings.StrDesktopArrays.all,
    )
    System.setOut(java.io.PrintStream(java.io.FileOutputStream(java.io.FileDescriptor.out), true, "UTF-8"))
    System.setProperty("java.awt.headless", "true")
    System.setProperty("skiko.renderApi", "SOFTWARE")
    when (args.firstOrNull()) {
        "scenario" -> {
            // Optional second argument: write the check log to a file, UTF-8, so the report
            // quotes exactly what the run printed.
            args.getOrNull(1)?.let { path ->
                System.setOut(java.io.PrintStream(java.io.File(path), "UTF-8"))
            }
            kotlinx.coroutines.runBlocking { runScenario() }
        }
        "fieldtest" -> renderFieldTest(File("/tmp/shots"))
        // What the app costs, measured rather than argued: the month's data, a screen's
        // composition, and a database read, each timed here and now.
        "bench" -> runBench()
        "k4probe" -> runBackProbe(args.getOrNull(1)?.toIntOrNull() ?: 200)
        // The month screen with the two system bars drawn, light and dark: what she sees on the
        // phone once the bars stopped being black.
        "bars" -> renderBarShots(File(args.getOrNull(1) ?: "/tmp/shots/bars"))
        // The icon source writes straight into the packaged resources: one source, so the
        // previews and the mipmaps cannot disagree again.
        "icon" -> renderIconSet(
            File(args.getOrNull(1) ?: "/tmp/icons/res"),
            File(args.getOrNull(2) ?: "/tmp/icons/preview"),
        )
        else -> renderShots(args.getOrNull(1) ?: "/tmp/shots")
    }
}

fun renderShots(outDir: String) {
    val dir = File(outDir).apply { mkdirs() }
    val type = desktopType()
    val written = mutableListOf<String>()

    fun shot(
        name: String,
        dark: Boolean,
        widthDp: Int = WIDTH_DP,
        heightDp: Int = HEIGHT_DP,
        // Android's font size setting, as a density font scale: 1.0 is the default, 1.3 the
        // largest step. A layout that only works at 1.0 is a layout that breaks in her hand.
        fontScale: Float = 1f,
        alarms: AlarmBridge? = null,
        backup: BackupBridge? = null,
        build: () -> Pair<TaqwimState, Route>,
    ) {
        val (state, route) = build()
        state.route = route
        val scene = ImageComposeScene(
            width = (widthDp * DENSITY).toInt(),
            height = (heightDp * DENSITY).toInt(),
            density = Density(DENSITY, fontScale),
        ) {
            App(
                state = state,
                type = type,
                backHandler = { enabled, onBack -> desktopBackHandler(enabled, onBack) },
                onExitApp = { DesktopBack.exit() },
                alarms = alarms,
                backup = backup,
            )
        }
        val image = scene.render()
        val bytes = image.encodeToData(EncodedImageFormat.PNG)!!.bytes
        val file = File(dir, "$name.png")
        file.writeBytes(bytes)
        scene.close()
        written += "${file.name} ${bytes.size} bytes"
    }

    fun shotRaw(name: String, dark: Boolean, content: @Composable () -> Unit) {
        val colors = if (dark) DarkPalette else LightPalette
        val scene = ImageComposeScene(
            width = (WIDTH_DP * DENSITY).toInt(),
            height = (HEIGHT_DP * DENSITY).toInt(),
            density = Density(DENSITY),
        ) {
            CalTheme(colors = colors, type = type) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Box(Modifier.fillMaxSize().background(colors.background)) { content() }
                }
            }
        }
        val image = scene.render()
        val bytes = image.encodeToData(EncodedImageFormat.PNG)!!.bytes
        File(dir, "$name.png").writeBytes(bytes)
        scene.close()
        written += "$name.png ${bytes.size} bytes"
    }

    for (dark in listOf(false, true)) {
        val suffix = if (dark) "dark" else "light"
        shot("01-home-$suffix", dark) { freshState(dark) to Route.Home }
        shot("02-create-$suffix", dark) {
            val s = freshState(dark)
            s.openCreate(TODAY)
            s.updateDraft(createDraft(s))
            s to Route.Create(null)
        }
        shot("03-details-$suffix", dark) { freshState(dark) to Route.Details("ev-2") }
    }

    // The import card before a destination is chosen, and with one chosen.
    shot("59-ics-import-choose", false, heightDp = 2200, backup = NoopBackup) {
        val s = freshState(false)
        s.section = Section.SETTINGS
        s.icsImportFile = "BEGIN:VCALENDAR"
        s to Route.Home
    }
    shot("60-ics-import-chosen", false, heightDp = 2200, backup = NoopBackup) {
        val s = freshState(false)
        s.section = Section.SETTINGS
        s.icsImportFile = "BEGIN:VCALENDAR"
        s.icsImportCount = 7
        s.icsImportChooser = true
        s to Route.Home
    }

    // The colour question: an event whose row still carries an older colour than its calendar. The
    // dot in the grid, the card's bar and the details strip must all read the calendar.
    shot("71-grid-calendar-colour", false) {
        val calendars = SampleData.calendars
        val blue = calendars.first { it.colorArgb == 0xFF0A84FF }
        val moved = com.temzit.calender.calendar.RecurrenceExpander.moveTo(
            SampleData.events(TODAY).first().copy(
                id = "ev-stale-colour",
                title = "اجتماع الفريق",
                calendarId = blue.id,
                colorArgb = 0xFFFF3B30,
                reminderMinutes = emptyList(),
            ),
            // Not today: today's cell is filled with the accent, and a dot on it says nothing.
            TODAY.plusDays(2),
        ) ?: SampleData.events(TODAY).first()
        val stale = moved
        TaqwimState(
            initialEvents = SampleData.events(TODAY) + stale,
            today = TODAY,
            deviceZone = SampleData.zone,
            initialCalendars = calendars,
            clock = { LocalTime.of(9, 35) },
        ) to Route.Home
    }

    // Long-press actions on an event: open, edit, duplicate, share, delete.
    shot("58-actions-light", false) {
        val s = freshState(false)
        s.eventSheet = s.events.firstOrNull { it.title.contains("اجتماع") } ?: s.events.first()
        s to Route.Home
    }

    // The create form as a sheet over the calendar, basic fields only.
    shot("55-create-sheet-light", false) {
        val s = freshState(false)
        s.openCreate(TODAY)
        s.updateDraft(createDraft(s))
        s to Route.Create(null)
    }

    // The same form with the additional options revealed.
    // The events list: her four filters, default and with «المنتهية» chosen.
    shot("77-agenda-all", false) { pastNowLaterState(false).apply { agendaFilter = com.temzit.calender.model.AgendaFilter.All } to Route.Home }
    shot("78-agenda-past", false) { pastNowLaterState(false).apply { agendaFilter = com.temzit.calender.model.AgendaFilter.Past } to Route.Home }

    // The same week on the reference phone, so the narrow render has something to be compared
    // with: one day's chip must read the same way at both widths.
    shot("76-week-normal", false) { freshState(false).apply { viewMode = com.temzit.calender.model.ViewMode.WEEK } to Route.Home }

    // The settings page as nine cards: the whole page in one tall frame, and the phone frame to
    // show that it still scrolls and nothing is cut at the bottom.
    shot("90-settings-cards", false, heightDp = 2600) {
        freshState(false).apply { selectSection(com.temzit.calender.model.Section.SETTINGS) } to Route.Home
    }
    shot("91-settings-phone", false) {
        freshState(false).apply { selectSection(com.temzit.calender.model.Section.SETTINGS) } to Route.Home
    }

    // The view switch, one frame per mode, from the same data and from a state whose store
    // already holds a choice - which is his phone, and which is the state the old getter
    // answered from. With the store consulted first all four of these rendered the month, which
    // is exactly what he saw when he tapped the switch.
    listOf(
        "86-view-month" to com.temzit.calender.model.ViewMode.MONTH,
        "87-view-week" to com.temzit.calender.model.ViewMode.WEEK,
        "88-view-day" to com.temzit.calender.model.ViewMode.DAY,
        "89-view-list" to com.temzit.calender.model.ViewMode.AGENDA,
    ).forEach { (name, mode) ->
        shot(name, false) {
            val store = com.temzit.calender.data.InMemoryEventStore()
            store.putSetting("viewMode", "MONTH")
            TaqwimState(
                initialEvents = SampleData.events(TODAY),
                today = TODAY,
                deviceZone = SampleData.zone,
                initialCalendars = SampleData.calendars,
                store = store,
                clock = { LocalTime.of(9, 35) },
            ).apply { viewMode = mode } to Route.Home
        }
    }

    // Wide screens. These two used to be the "before" pair, showing the phone layout stretched
    // and a phone on its side with its day list below the fold; they now render the designed
    // layout, and the numbers beside them add dark, the tablet on its side, the week and the
    // settings screen at tablet width.
    shot("74-tablet-portrait", false, widthDp = 800, heightDp = 1280) { freshState(false) to Route.Home }
    shot("75-phone-landscape", false, widthDp = 720, heightDp = 360) { freshState(false) to Route.Home }
    shot("79-tablet-two-pane-light", false, widthDp = 800, heightDp = 1280) { freshState(false) to Route.Home }
    shot("80-tablet-two-pane-dark", true, widthDp = 800, heightDp = 1280) { freshState(true) to Route.Home }
    shot("81-tablet-landscape-light", false, widthDp = 1280, heightDp = 800) { freshState(false) to Route.Home }
    shot("82-landscape-two-pane-light", false, widthDp = 720, heightDp = 360) { freshState(false) to Route.Home }
    shot("83-landscape-two-pane-dark", true, widthDp = 720, heightDp = 360) { freshState(true) to Route.Home }
    shot("84-tablet-week-light", false, widthDp = 800, heightDp = 1280) {
        freshState(false).apply { viewMode = com.temzit.calender.model.ViewMode.WEEK } to Route.Home
    }
    shot("85-tablet-settings-light", false, widthDp = 800, heightDp = 1280) {
        freshState(false).apply { selectSection(com.temzit.calender.model.Section.SETTINGS) } to Route.Home
    }

    // A narrow phone (320dp): the week must drop to three columns and keep the selected day.
    shot("73-week-narrow", false, widthDp = 320) {
        freshState(false).apply { viewMode = com.temzit.calender.model.ViewMode.WEEK } to Route.Home
    }

    // The Hijri settings screen, light and dark, and the month collapsed by the swipe.
    shot("70-hijri-light", false) { freshState(false) to Route.Hijri }
    shot("71-hijri-dark", true) { freshState(true) to Route.Hijri }
    shot("72-month-collapsed", false) {
        freshState(false).apply { toggleCalendarVisible() } to Route.Home
    }

    // Past, now and later in one list, in both themes: the treatment has to be legible at a
    // glance and survive the palette switch.
    shot("67-past-now-later-light", false) { pastNowLaterState(false) to Route.Home }
    shot("68-past-now-later-dark", true) { pastNowLaterState(true) to Route.Home }

    // The two search proposals, the same screen and the same content, light: the field as the
    // header, and the scoped card with the calendars first.
    shot("65-search-fieldfirst-light", false) {
        freshState(false).apply {
            searchLayout = com.temzit.calender.model.SearchLayout.FieldFirst
            selectSection(com.temzit.calender.model.Section.SEARCH)
        } to Route.Home
    }
    shot("66-search-scoped-light", false) {
        freshState(false).apply {
            searchLayout = com.temzit.calender.model.SearchLayout.Scoped
            selectSection(com.temzit.calender.model.Section.SEARCH)
        } to Route.Home
    }
    // The month grid with events on the same day, at the default text size and at the largest
    // Android font size: the case where the Hijri line used to sit down over the event dots.
    shot("61-month-default", false) { freshState(false) to Route.Home }
    shot("62-month-largest", false, fontScale = 1.3f) { freshState(false) to Route.Home }
    // February 2027 holds 1 Ramadan 1448, so the crescent can be seen in both palettes.
    shot("63-ramadan-first-light", false) {
        freshState(false).apply { visibleMonth = java.time.YearMonth.of(2027, 2) } to Route.Home
    }
    shot("64-ramadan-first-dark", true) {
        freshState(true).apply { visibleMonth = java.time.YearMonth.of(2027, 2) } to Route.Home
    }
    shot("56-create-advanced-light", false, heightDp = 1400) {
        val s = freshState(false)
        s.openCreate(TODAY)
        s.updateDraft(createDraft(s))
        s.formAdvanced = true
        s to Route.Create(null)
    }

    // A search that has to survive the spelling: the event says «أحمد», she types «احمد».
    shot("57-search-arabic-light", false) {
        val s = freshState(false)
        s.save(s.newDraft(TODAY).copy(title = "أحمد في المكتب", calendarId = "work"))
        s.query = "احمد"
        s.section = Section.SEARCH
        s to Route.Home
    }

    // The copy card: a destination must be chosen before anything is written.
    shot("54-copy-light", false) {
        val copyTarget = com.temzit.calender.data.InMemoryEventStore(
            initialCalendars = listOf(
                com.temzit.calender.model.CalendarAccount("provider-cal-3", "me@gmail.com", 0xFF3B82F6, "me@gmail.com"),
                com.temzit.calender.model.CalendarAccount("provider-cal-5", "عمل", 0xFF22C55E, "work@corp.com"),
            ),
        )
        TaqwimState(
            store = DeniedStore(),
            initialEvents = emptyList(),
            today = TODAY,
            deviceZone = SampleData.zone,
            initialCalendars = emptyList(),
            clock = { LocalTime.of(9, 35) },
        ).apply {
            otherStore = copyTarget
            section = Section.SETTINGS
        } to Route.Home
    }

    // The diagnostic panel, with a plausible provider answer: two Google rows, one hidden.
    shot("53-store-diagnostics-light", false) {
        TaqwimState(
            store = DeniedStore(),
            initialEvents = emptyList(),
            today = TODAY,
            deviceZone = SampleData.zone,
            initialCalendars = emptyList(),
            clock = { LocalTime.of(9, 35) },
        ).apply { section = Section.SETTINGS } to Route.Home
    }

    // The empty state she is looking at right now: a denied permission must say so.
    shot("52-store-no-permission-light", false) {
        TaqwimState(
            store = DeniedStore(),
            initialEvents = emptyList(),
            today = TODAY,
            deviceZone = SampleData.zone,
            initialCalendars = emptyList(),
            clock = { LocalTime.of(9, 35) },
        ) to Route.Home
    }

    // Extra states, light theme only: the surfaces her interaction table names.
    shot("04-search-light", false) {
        val s = freshState(false)
        s.section = Section.SEARCH
        s.query = "مكتب"
        s to Route.Home
    }
    shot("05-agenda-light", false) {
        val s = freshState(false)
        s.section = Section.AGENDA
        s to Route.Home
    }
    shot("06-settings-light", false) {
        val s = freshState(false)
        s.section = Section.SETTINGS
        s to Route.Home
    }
    shot("30-home-eastern-light", false) {
        val s = freshState(false)
        s to Route.Home
    }
    shot("31-settings-numbers-light", false) {
        val s = freshState(false)
        s.hijriOffset = 1
        s.section = Section.SETTINGS
        s to Route.Home
    }
    shot("32-details-12h-light", false) {
        val s = freshState(false)
        s.use24Hour = false
        s to Route.Details("ev-2")
    }
    shot("33-home-12h-light", false) {
        val s = freshState(false)
        s.use24Hour = false
        s to Route.Home
    }
    shot("34-settings-clock-light", false) {
        val s = freshState(false)
        s.use24Hour = false
        s.defaultReminder = 30
        s.section = Section.SETTINGS
        s to Route.Home
    }
    shot("35-home-weeknumbers-light", false) {
        val s = freshState(false)
        s.showWeekNumbers = true
        s to Route.Home
    }
    // The alerts card in each permission state, drawn straight from the card composable so the
    // state shown is the state passed in, not whatever the settings list happens to be scrolled to.
    shotRaw("37-alerts-not-asked-light", false) {
        Column(Modifier.fillMaxSize().background(CalTheme.colors.background).padding(vertical = 12.dp)) {
            com.temzit.calender.screens.AlertStatusCard(
                alarms = FakeAlarms(AlertPermission.NOT_ASKED, com.temzit.calender.alerts.ExactState.DENIED),
            )
        }
    }
    shotRaw("38-alerts-denied-dnd-light", false) {
        Column(Modifier.fillMaxSize().background(CalTheme.colors.background).padding(vertical = 12.dp)) {
            com.temzit.calender.screens.AlertStatusCard(
                alarms = FakeAlarms(
                    AlertPermission.DENIED,
                    com.temzit.calender.alerts.ExactState.DENIED,
                    dndOn = true,
                ),
            )
        }
    }
    shotRaw("39-alerts-test-late-light", false) {
        val t0 = 1_700_000_000_000L
        Column(Modifier.fillMaxSize().background(CalTheme.colors.background).padding(vertical = 12.dp)) {
            com.temzit.calender.screens.AlertStatusCard(
                alarms = FakeAlarms(
                    AlertPermission.GRANTED,
                    com.temzit.calender.alerts.ExactState.GRANTED,
                    testScheduledAt = t0,
                    testDeliveredAt = t0 + 15 * 60_000L,
                ),
            )
        }
    }
    shot("07-week-light", false) {
        val s = withOverlaps(freshState(false))
        s.viewMode = ViewMode.WEEK
        s to Route.Home
    }
    shot("08-calendar-hidden-light", false) {
        val s = freshState(false)
        s.calendarVisible = false
        s to Route.Home
    }
    shot("09-create-allday-dark", true) {
        val s = freshState(true)
        s.openCreate(TODAY)
        s.updateDraft(createDraft(s).copy(isAllDay = true, title = "رحلة إلى الصويرة"))
        s to Route.Create(null)
    }
    shot("10-settings-dark", true) {
        val s = freshState(true)
        s.section = Section.SETTINGS
        s to Route.Home
    }

    // This round's changes: several reminders on one event, and the form refusing an end time
    // that is plainly before the start instead of quietly rewriting it.
    shot("11-details-reminders-light", false) { freshState(false) to Route.Details("ev-4") }
    shot("12-create-time-error-light", false) {
        val s = freshState(false)
        s.openCreate(TODAY)
        s.updateDraft(
            s.formDraft!!.copy(
                title = "اجتماع فريق التصميم",
                location = "مكتب المراكش، الطابق الثالث",
                startHour = 10, startMinute = 0, endHour = 9, endMinute = 0,
            ),
        )
        s to Route.Create(null)
    }

    // This round's new surfaces: the calendars section, the search filter, and the month with
    // the Hijri line switched off.
    shot("13-calendars-light", false) {
        val s = freshState(false)
        s to Route.Calendars
    }
    shot("14-search-filter-light", false) {
        val s = freshState(false)
        s.section = Section.SEARCH
        s.query = "مكتب"
        s.searchCalendarId = "work"
        s to Route.Home
    }
    shot("15-home-nohijri-light", false) {
        val s = freshState(false)
        s.showHijri = false
        s to Route.Home
    }
    shot("16-settings-light", false) {
        val s = freshState(false)
        s.section = Section.SETTINGS
        s to Route.Home
    }

    // This round: the Day view and the hour-grid Week view, on one shared time grid.
    for (dark in listOf(false, true)) {
        val suffix = if (dark) "dark" else "light"
        shot("17-day-$suffix", dark) {
            val s = withOverlaps(freshState(dark))
            s.viewMode = ViewMode.DAY
            s to Route.Home
        }
        shot("18-week-grid-$suffix", dark) {
            val s = withOverlaps(freshState(dark))
            s.viewMode = ViewMode.WEEK
            s to Route.Home
        }
    }
    // The document's small-phone rule: three days instead of seven, at 320dp wide.
    shot("19-week-small-light", false, widthDp = 320) {
        val s = withOverlaps(freshState(false))
        s.viewMode = ViewMode.WEEK
        s to Route.Home
    }

    // The alert states, rendered with a stand-in bridge: before the permission is asked, and
    // after the owner has refused it.
    shot("20-settings-alerts-light", false, alarms = FakeAlarms(AlertPermission.NOT_ASKED)) {
        val s = freshState(false)
        s.section = Section.SETTINGS
        s to Route.Home
    }
    shot("21-settings-alerts-denied-light", false, alarms = FakeAlarms(AlertPermission.DENIED)) {
        val s = freshState(false)
        s.section = Section.SETTINGS
        s to Route.Home
    }

    // The tone picker and the repeat card, light and dark on the phone and light on the tablet.
    // A taller frame so the whole settings list is in one image; the delivered crops are taken
    // from it at 1:1, because a 6600px frame shrinks Arabic strokes into the background.
    shot("86-settings-sound-light", false, heightDp = 2400) {
        val s = freshState(false)
        s.alertSound = com.temzit.calender.alerts.AlertSound.Chime
        s.section = Section.SETTINGS
        s to Route.Home
    }
    shot("87-settings-sound-dark", true, heightDp = 2400) {
        val s = freshState(true)
        s.alertSound = com.temzit.calender.alerts.AlertSound.Wood
        s.section = Section.SETTINGS
        s to Route.Home
    }
    shot("88-tablet-settings-sound-light", false, widthDp = 800, heightDp = 2000) {
        val s = freshState(false)
        s.alertSound = com.temzit.calender.alerts.AlertSound.Pulse
        s.section = Section.SETTINGS
        s to Route.Home
    }

    // The tone row at the two narrowest widths the document names, so the one-line rule is
    // looked at and not only computed. 320dp is a small phone, 393dp the design's own frame.
    shot("89-tone-row-320", false, widthDp = 320, heightDp = 2400) {
        val s = freshState(false)
        s.alertSound = com.temzit.calender.alerts.AlertSound.Chime
        s.section = Section.SETTINGS
        s to Route.Home
    }
    shot("90-tone-row-393", false, widthDp = 393, heightDp = 2400) {
        val s = freshState(false)
        s.alertSound = com.temzit.calender.alerts.AlertSound.Chime
        s.section = Section.SETTINGS
        s to Route.Home
    }

    // The repeat switch in its off state: one alert at the event time, and the card says so.
    shot("91-settings-repeat-off-light", false, heightDp = 2700) {
        val s = freshState(false)
        s.repeatAlerts = false
        s.section = Section.SETTINGS
        s to Route.Home
    }
    shot("92-settings-repeat-off-dark", true, heightDp = 2700) {
        val s = freshState(true)
        s.repeatAlerts = false
        s.section = Section.SETTINGS
        s to Route.Home
    }

    // The accent presets: the card in both themes, and the home screen with a non-default one.
    shot("93-accent-card-light", false, heightDp = 2800) {
        val s = freshState(false)
        s.accentKey = "green"
        s.section = Section.SETTINGS
        s to Route.Home
    }
    shot("94-accent-card-dark", true, heightDp = 2800) {
        val s = freshState(true)
        s.accentKey = "blue"
        s.section = Section.SETTINGS
        s to Route.Home
    }
    shot("95-home-blue-light", false) {
        val s = withOverlaps(freshState(false))
        s.accentKey = "blue"
        s to Route.Home
    }
    shot("96-home-blue-dark", true) {
        val s = withOverlaps(freshState(true))
        s.accentKey = "blue"
        s to Route.Home
    }
    shot("97-home-teal-dark", true) {
        val s = withOverlaps(freshState(true))
        s.accentKey = "teal"
        s to Route.Home
    }

    // The privacy card and its confirmation, which is the destructive action's whole guard.
    shot("98-privacy-card-light", false, heightDp = 3200) {
        val s = freshState(false)
        s.section = Section.SETTINGS
        s to Route.Home
    }
    shot("99-privacy-card-dark", true, heightDp = 3200) {
        val s = freshState(true)
        s.section = Section.SETTINGS
        s to Route.Home
    }
    // The confirmation at phone height, where the navigation bar is in frame: the scrim has to
    // reach it, and that is what these two show.
    shot("100-privacy-confirm-light", false) {
        val s = freshState(false)
        s.section = Section.SETTINGS
        s.privacyConfirm = true
        s to Route.Home
    }
    shot("101-privacy-confirm-dark", true) {
        val s = freshState(true)
        s.section = Section.SETTINGS
        s.privacyConfirm = true
        s to Route.Home
    }

    // The restore confirmation, same shell-drawn sheet, same scrim over the bar.
    shot("102-restore-confirm-light", false) {
        val s = freshState(false)
        s.section = Section.SETTINGS
        s.pendingRestore = com.temzit.calender.data.Snapshot(
            events = SampleData.events(TODAY).take(3),
            calendars = SampleData.calendars,
            exceptions = emptyList(),
            settings = emptyMap(),
            exportedAt = 0L,
        )
        s to Route.Home
    }

    // Her path, as a regression render: page the month grid forward, then switch to the week.
    // The title must describe the week on screen, not the month the pager was left on.
    shot("22-week-after-month-page-light", false) {
        val s = withOverlaps(freshState(false))
        s.shiftMonth(1)
        s.viewMode = ViewMode.WEEK
        s to Route.Home
    }

    // Recurrence: the cancelled occurrence revealed on the week grid, and the scope sheet itself.
    shot("23-week-cancelled-light", false) {
        val s = withCancelledSeries(freshState(false))
        s.viewMode = ViewMode.WEEK
        s.showCancelled = true
        s to Route.Home
    }
    shot("24-week-cancelled-hidden-light", false) {
        val s = withCancelledSeries(freshState(false))
        s.viewMode = ViewMode.WEEK
        s to Route.Home
    }
    // The scope sheet itself, rendered over a real screen: the same sheet is used for edit and
    // for delete, and the all-events row is the destructive one.
    shot("27-day-cancelled-light", false) {
        val s = withCancelledSeries(freshState(false))
        s.viewMode = ViewMode.DAY
        s.showCancelled = true
        s to Route.Home
    }
    shot("28-settings-backup-light", false, backup = FakeBackup()) {
        val s = freshState(false)
        s.section = Section.SETTINGS
        s to Route.Home
    }
    shotRaw("29-restore-confirm-light", false) {
        val state = freshState(false)
        state.section = Section.SETTINGS
        Box(Modifier.fillMaxSize()) {
            App(state = state, type = desktopType(), backHandler = { _, _ -> }, backup = FakeBackup())
            com.temzit.calender.screens.RestoreConfirmSheet(
                snapshot = com.temzit.calender.data.Snapshot(
                    events = SampleData.events(TODAY).take(6),
                    calendars = SampleData.calendars,
                    exceptions = emptyList(),
                    settings = mapOf("showHijri" to "1"),
                    exportedAt = 1_700_000_000_000,
                ),
                currentEvents = 7,
                currentCalendars = 4,
                onConfirm = {},
                onDismiss = {},
            )
        }
    }
    shotRaw("25-scope-sheet-delete-light", false) {
        val state = withCancelledSeries(freshState(false))
        state.viewMode = ViewMode.WEEK
        Box(Modifier.fillMaxSize()) {
            App(state = state, type = desktopType(), backHandler = { _, _ -> })
            CalScopeSheet(
                mode = ScopeSheetMode.DELETE,
                dateLabel = "17 ديسمبر 2026",
                onScope = {},
                onDismiss = {},
            )
        }
    }
    shotRaw("26-scope-sheet-edit-light", false) {
        val state = withCancelledSeries(freshState(false))
        Box(Modifier.fillMaxSize()) {
            App(state = state, type = desktopType(), backHandler = { _, _ -> })
            CalScopeSheet(
                mode = ScopeSheetMode.EDIT,
                dateLabel = "17 ديسمبر 2026",
                onScope = {},
                onDismiss = {},
            )
        }
    }

    written.forEach(::println)
    println("total ${written.size} screenshots in ${dir.absolutePath}")
}

/**
 * Three numbers the app's cost is made of, timed in one process on one machine:
 *
 * 1. the month's occurrences, expanded and grouped — what a recomposition used to redo;
 * 2. a frame of the home screen, composed and rasterised at phone size;
 * 3. a full read of a 2000-event database through the same store the app uses.
 *
 * Run it on the tree as it stands, then again with the change reverted, in the same run: two
 * builds, same bench, same machine, nothing estimated.
 */
fun runBench() {
    val type = desktopType()
    fun time(label: String, block: () -> Unit): Double {
        block() // warm up, so the first class load is not counted
        val started = System.nanoTime()
        block()
        val ms = (System.nanoTime() - started) / 1_000_000.0
        println("BENCH | $label | ${"%.1f".format(ms)} ms")
        return ms
    }

    val state = freshState(false)
    time("month expansion + grouping, 200x") {
        repeat(200) { state.eventsInMonth(state.visibleMonth).groupBy { it.date } }
    }

    val scene = ImageComposeScene(width = 1080, height = 2400, density = Density(3f)) {
        com.temzit.calender.App(
            state = state,
            type = type,
            backHandler = { enabled, onBack -> desktopBackHandler(enabled, onBack) },
                onExitApp = { DesktopBack.exit() },
        )
    }
    time("home screen, 40 frames") {
        repeat(40) { scene.render() }
    }
    scene.close()

    val dbFile = File("/tmp/bench-taqwim.db").apply { delete() }
    val store = com.temzit.calender.data.JdbcEventStore(dbFile)
    val many = (1..2000).map { i ->
        SampleData.events(TODAY).first().copy(id = "bench-$i", title = "حدث $i")
    }
    kotlinx.coroutines.runBlocking {
        many.forEach { store.upsert(it) }
    }
    time("database: 200 reads of 2000 events") {
        kotlinx.coroutines.runBlocking { repeat(200) { store.loadEvents() } }
    }
    dbFile.delete()
    println("BENCH | events in the database | ${many.size}")
}

/**
 * The month screen framed by the two system bars, in both themes.
 *
 * The harness has no system bars, so the frame is given the heights the platform uses on the
 * reference phone (24dp status, 48dp navigation) and the app paints the bands with the same
 * functions the activity uses. The contrast of the icons on each band is measured here, so the
 * render and the number come from one place.
 */
fun renderBarShots(dir: File) {
    dir.mkdirs()
    val type = desktopType()
    val statusDp = com.temzit.calender.theme.HarnessStatusBarHeight
    val navDp = com.temzit.calender.theme.HarnessNavigationBarHeight
    for (dark in listOf(false, true)) {
        val state = freshState(dark)
        state.section = Section.CALENDAR
        val shotColors = com.temzit.calender.theme.Accents.palette(
            com.temzit.calender.theme.Accents.fromKey(state.accentKey),
            dark,
        )
        val scene = ImageComposeScene(
            width = (WIDTH_DP * DENSITY).toInt(),
            height = ((HEIGHT_DP + statusDp.value + navDp.value) * DENSITY).toInt(),
            density = Density(DENSITY),
        ) {
            com.temzit.calender.theme.SystemBarsFrame(
                colors = shotColors,
                statusBarHeight = statusDp,
                navigationBarHeight = navDp,
            ) {
                App(state = state, type = type, backHandler = { _, _ -> })
            }
        }
        val rendered = scene.render()
        // The system draws the icons, so the harness draws stand-ins in the same ink the phone
        // uses: without them the two bands would read as extra padding, because both take a colour
        // the app already shows (that is the fix, and it makes the bands invisible on their own).
        val surface = org.jetbrains.skia.Surface.makeRasterN32Premul(rendered.width, rendered.height)
        val canvas = surface.canvas
        canvas.drawImage(rendered, 0f, 0f)
        val barColors = com.temzit.calender.theme.Accents.palette(
            com.temzit.calender.theme.Accents.fromKey(state.accentKey),
            dark,
        )
        val barInk = com.temzit.calender.theme.SystemBars.iconColor(barColors)
        val inkPaint = org.jetbrains.skia.Paint().apply {
            color = (barInk.value shr 32).toInt()
            isAntiAlias = true
        }
        val statusPx = statusDp.value * DENSITY
        val navPx = navDp.value * DENSITY
        val w = rendered.width.toFloat()
        // Status band: a clock on the left, signal, wifi and battery on the right.
        canvas.drawRRect(
            org.jetbrains.skia.RRect.makeXYWH(28f, statusPx / 2 - 7f, 62f, 14f, 7f), inkPaint,
        )
        val right = w - 28f
        canvas.drawRRect(org.jetbrains.skia.RRect.makeXYWH(right - 46f, statusPx / 2 - 9f, 40f, 18f, 4f), inkPaint)
        canvas.drawRRect(org.jetbrains.skia.RRect.makeXYWH(right - 78f, statusPx / 2 - 2f, 22f, 12f, 3f), inkPaint)
        listOf(8f, 14f, 20f, 26f).forEachIndexed { i, h ->
            canvas.drawRRect(
                org.jetbrains.skia.RRect.makeXYWH(right - 130f + i * 10f, statusPx / 2 + 8f - h, 6f, h, 2f),
                inkPaint,
            )
        }
        // Navigation band: the gesture pill the phone shows at the bottom.
        canvas.drawRRect(
            org.jetbrains.skia.RRect.makeXYWH(
                w / 2 - 150f,
                rendered.height - navPx / 2 - 8f,
                300f,
                16f,
                8f,
            ),
            inkPaint,
        )
        val image = surface.makeImageSnapshot()
        val bytes = image.encodeToData(EncodedImageFormat.PNG)!!.bytes
        val name = if (dark) "month-dark-bars.png" else "month-light-bars.png"
        val out = File(dir, name)
        out.writeBytes(bytes)
        val colors = com.temzit.calender.theme.Accents.palette(
            com.temzit.calender.theme.Accents.fromKey(state.accentKey),
            dark,
        )
        val status = com.temzit.calender.theme.SystemBars.statusBarColor(colors)
        val nav = com.temzit.calender.theme.SystemBars.navigationBarColor(colors)
        val ink = com.temzit.calender.theme.SystemBars.iconColor(colors)
        println(
            "wrote ${out.absolutePath} · ${WIDTH_DP}x${HEIGHT_DP + statusDp.value + navDp.value} dp · " +
                "status ${status.value.toString(16)} icons dark=${com.temzit.calender.theme.SystemBars.useDarkIcons(status)} " +
                "contrast ${"%.2f".format(com.temzit.calender.theme.SystemBars.contrastRatio(ink, status))} · " +
                "nav ${nav.value.toString(16)} icons dark=${com.temzit.calender.theme.SystemBars.useDarkIcons(nav)} " +
                "contrast ${"%.2f".format(com.temzit.calender.theme.SystemBars.contrastRatio(ink, nav))}",
        )
    }
}
