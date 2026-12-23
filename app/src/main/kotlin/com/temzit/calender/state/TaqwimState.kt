package com.temzit.calender.state

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.temzit.calender.alerts.AlertChain
import com.temzit.calender.alerts.AlertSound
import com.temzit.calender.calendar.EditScope
import com.temzit.calender.calendar.EventTimeRules
import com.temzit.calender.calendar.RecurrenceException
import com.temzit.calender.calendar.RecurrenceExpander
import com.temzit.calender.calendar.ScopeEdits
import com.temzit.calender.calendar.ScopeWrites
import com.temzit.calender.data.EventStore
import com.temzit.calender.model.CalEvent
import com.temzit.calender.model.CalendarAccount
import com.temzit.calender.model.DraftRules
import com.temzit.calender.model.EventDraft
import com.temzit.calender.model.Route
import com.temzit.calender.model.Section
import com.temzit.calender.model.Timing
import com.temzit.calender.model.ViewMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import com.temzit.calender.strings.StrKeys
import com.temzit.calender.strings.str

/**
 * One state holder for the whole app: events, the month being looked at, the selected day,
 * filters, the theme and the undo buffer. Screens read it and call it; nothing else mutates
 * the event list.
 *
 * When a [store] is wired in, every write goes through it before the call returns: the screen
 * says "saved" only after the row is committed, and a relaunch reads the same rows back.
 */
class TaqwimState(
    initialEvents: List<CalEvent>,
    /** Today, and the phone's zone: both refreshed by [refreshClock] on every return to the front. */
    var today: LocalDate,
    var deviceZone: ZoneId,
    initialCalendars: List<CalendarAccount>,
    private var store: EventStore? = null,
    initialExceptions: List<RecurrenceException> = emptyList(),
    /** The wall clock, injected so a render can be taken at a fixed time of day. */
    private val clock: () -> LocalTime = { LocalTime.now() },
    /**
     * Where storage work runs. Every write the app makes is handed to this scope, so a save, a
     * delete or a calendar change never runs a query on the thread that draws the frame. Android
     * passes the composition's scope (main dispatcher); the checks pass an unconfined one, which
     * is how a single-threaded check can still assert immediately after a call.
     */
    private val storage: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
) {
    private var weekStartState by mutableStateOf(DayOfWeek.MONDAY)
    private var viewModeState by mutableStateOf(ViewMode.MONTH)
    private var hiddenCalendarsState by mutableStateOf(emptySet<String>())

    /** The calendars she has. Read everywhere; changed only through the functions below. */
    var calendars by mutableStateOf(initialCalendars)
        private set

    var events by mutableStateOf(initialEvents)
        private set

    /** Occurrences of a series that were cancelled or replaced. Never a rewrite of the series. */
    var exceptions by mutableStateOf(initialExceptions)
        private set

    /** The privacy card's confirmation sheet: opened by the delete row, closed by its answer. */
    var privacyConfirm by mutableStateOf(false)

    /** A backup file she picked, waiting for the confirmation that replaces what she has. */
    var pendingRestore by mutableStateOf<com.temzit.calender.data.Snapshot?>(null)

    /** Whether cancelled occurrences are revealed on the grid. Her switch, not a default. */
    var showCancelled by mutableStateOf(false)

    /**
     * How many times the search tab has been entered. The search field asks for focus when this
     * changes and not when the screen recomposes, so returning from a result does not pull the
     * keyboard back up.
     */
    var searchEntry by mutableStateOf(0)
        private set

    /** Which search layout to draw. She chose the field-first one; the scoped variant stays
     *  behind this flag so it can be rendered, and the old layout stays reachable the same way. */
    var searchLayout by mutableStateOf(com.temzit.calender.model.SearchLayout.FieldFirst)

    /** The one way to change tabs, so entering search is counted in exactly one place. */
    fun selectSection(next: Section) {
        if (next == Section.SEARCH && section != Section.SEARCH) searchEntry++
        section = next
    }

    var visibleMonth by mutableStateOf(YearMonth.from(today))
    var selectedDate by mutableStateOf(today)
    /**
     * The first day of the week, and the calendars she hid from the grid: both are her choices and
     * both are kept, so a relaunch does not put Monday and every calendar back.
     *
     * The getter answers from the snapshot state and not from the store, and that is the whole
     * point: a store read is invisible to Compose, so a getter that consulted the store first
     * never subscribed the screen to the value the setter writes, and a tap changed a number
     * nobody was watching. The store is the copy the next launch reads (applyStoredSettings puts
     * it back into these states when the store opens), never the value a frame is drawn from.
     */
    var weekStart: DayOfWeek
        get() = weekStartState
        set(value) {
            store?.putSetting(KEY_WEEK_START, value.name)
            weekStartState = value
        }
    var viewMode: ViewMode
        get() = viewModeState
        set(value) {
            store?.putSetting(KEY_VIEW_MODE, value.name)
            viewModeState = value
        }
    var calendarVisible by mutableStateOf(true)
    var hiddenCalendars: Set<String>
        get() = hiddenCalendarsState
        set(value) {
            store?.putSetting(KEY_HIDDEN_CALENDARS, value.joinToString("|"))
            hiddenCalendarsState = value
        }
    var query by mutableStateOf("")
    var searchOpen by mutableStateOf(false)

    /** null = every calendar. Otherwise the search only looks inside the chosen one. */
    var searchCalendarId by mutableStateOf<String?>(null)

    private var showHijriState by mutableStateOf(store?.setting(KEY_HIJRI) != "0")

    /** The Hijri line is optional (her request); one switch covers every surface. */
    var showHijri: Boolean
        get() = showHijriState
        set(value) {
            showHijriState = value
            store?.putSetting(KEY_HIJRI, if (value) "1" else "0")
        }
    // «فاتح»، «داكن»، «تلقائي». The stored dark flag from earlier builds is still honoured, so an
    // old backup restores into the mode it meant.
    // The accent preset. Red unless she chose another, and an unknown key falls back to it.
    private var accentKeyState by mutableStateOf(
        com.temzit.calender.theme.Accents.fromKey(store?.setting(com.temzit.calender.theme.Accents.SETTING_KEY)).key,
    )
    private var themeModeState by mutableStateOf(
        store?.setting(KEY_THEME_MODE)
            ?: if (store?.setting(KEY_DARK) == "1") "dark" else "light",
    )

    /** «light»، «dark»، «auto». */
    var themeMode: String
        get() = themeModeState
        set(value) {
            themeModeState = value
            store?.putSetting(KEY_THEME_MODE, value)
            // Kept in step for older backups, which only know the two fixed modes.
            store?.putSetting(KEY_DARK, if (value == "dark") "1" else "0")
        }

    /** The accent preset, by key. */
    var accentKey: String
        get() = accentKeyState
        set(value) {
            accentKeyState = value
            store?.putSetting(com.temzit.calender.theme.Accents.SETTING_KEY, value)
        }

    /** The manual choice, for the two fixed modes. «auto» is resolved by the system's own state. */
    var darkTheme: Boolean
        get() = themeModeState == "dark"
        set(value) {
            themeMode = if (value) "dark" else "light"
        }
    // ---- defaults for a new event, and how numbers are written --------------------------------

    private var defaultDurationState by mutableStateOf(store?.setting(KEY_DURATION)?.toIntOrNull() ?: 60)
    private var defaultReminderState by mutableStateOf(store?.setting(KEY_REMINDER)?.toIntOrNull() ?: -1)
    private var defaultCalendarState by mutableStateOf(store?.setting(KEY_DEFAULT_CALENDAR))
    private var hijriOffsetState by mutableStateOf(store?.setting(KEY_HIJRI_OFFSET)?.toIntOrNull() ?: 0)
    private var hijriMethodState by mutableStateOf(
        when (store?.setting(KEY_HIJRI_METHOD)) {
            com.temzit.calender.calendar.HijriMethod.Tabular.name -> com.temzit.calender.calendar.HijriMethod.Tabular
            else -> com.temzit.calender.calendar.HijriMethod.UmmAlQura
        },
    )
    private var weekNumbersState by mutableStateOf(store?.setting(KEY_WEEK_NUMBERS) == "1")

    // The tone a reminder arrives with. Its own channel is derived from it, because a channel's
    // sound is fixed once Android has created it.
    private var alertSoundState by mutableStateOf(AlertSound.fromKey(store?.setting(AlertSound.SETTING_KEY)))
    // Repeat until dismissed, on unless she turned it off.
    private var repeatAlertsState by mutableStateOf(
        AlertChain.repeatEnabled(store?.setting(AlertChain.SETTING_KEY_REPEAT)),
    )
    // «local» or «android». Local until she chooses: the Android store needs a permission, and a
    // permission prompt on first launch is not a choice.
    private var storeKindState by mutableStateOf(store?.setting(KEY_STORE_KIND) ?: "local")
    private var clock24State by mutableStateOf(store?.setting(KEY_CLOCK24) != "0")

    /** Length of a new event in minutes. */
    var defaultDuration: Int
        get() = defaultDurationState
        set(value) {
            defaultDurationState = value.coerceIn(15, 24 * 60)
            store?.putSetting(KEY_DURATION, defaultDurationState.toString())
        }

    /** Reminder on a new event, or -1 for none. */
    var defaultReminder: Int
        get() = defaultReminderState
        set(value) {
            defaultReminderState = value
            store?.putSetting(KEY_REMINDER, value.toString())
        }

    /** The calendar a new event goes into, when the owner has chosen one. */
    var defaultCalendarId: String?
        get() = defaultCalendarState?.takeIf { id -> calendars.any { it.id == id } }
        set(value) {
            defaultCalendarState = value
            store?.putSetting(KEY_DEFAULT_CALENDAR, value ?: "")
        }

    /**
     * Swaps the store under the running app and reloads from it. Used when she changes «مخزن
     * الأحداث»: the screens above the store do not know which one they are talking to.
     */
    fun swapStore(newStore: EventStore?) {
        store = newStore
        storage.launch {
            newStore?.open()
            reloadNow()
        }
    }

    /**
     * The provider's own numbers, when the active store has them.
     *
     * Measured on the state's scope and read from here: the panel used to call the store from
     * composition, which ran a pile of provider queries on the thread drawing the frame.
     */
    var storeDiagnostics: com.temzit.calender.data.ProviderDiagnostics? by mutableStateOf(null)
        private set

    /** Re-measures the provider panel. Called when the panel is shown, not while it is drawn. */
    fun refreshDiagnostics() {
        val current = store
        if (current == null) {
            storeDiagnostics = null
            return
        }
        storage.launch { storeDiagnostics = current.diagnostics() }
    }

    /** Why the grid is empty, when it is: no permission, no calendar, no events, or a failure. */
    val storeStatus: com.temzit.calender.data.StoreStatus get() = store?.status() ?: com.temzit.calender.data.StoreStatus.Ok

    /** Which calendar the last save wrote to, and whether it asked the system to sync it. */
    val lastWriteReport: String? get() = store?.lastWriteReport()

    /** False when the active store has nowhere to write, so the editor can say so and stop. */
    val storeCanWrite: Boolean get() = store?.canWrite() ?: true

    /**
     * The store she is not using, so a copy can write into it. Set by the platform, which owns
     * both; null in the harness until a check provides one.
     */
    var otherStore: EventStore? = null

    /**
     * The other store's calendars, for the copy panel. Read on the scope and kept here: the panel
     * used to query the store from composition.
     */
    var otherCalendars by mutableStateOf<List<CalendarAccount>>(emptyList())
        private set

    /** Re-reads the other store's calendars. Called when the copy panel is shown. */
    fun refreshOtherCalendars() {
        val source = otherStore
        if (source == null) {
            otherCalendars = emptyList()
            return
        }
        storage.launch {
            source.open()
            otherCalendars = source.loadCalendars()
        }
    }

    /** What the last copy did, in her words, or null when no copy has run. */
    var copyNotice: String? by mutableStateOf(null)

    /** The iCalendar file waiting for a destination, and the calendar she picked for it. */
    var icsImportFile: String? by mutableStateOf(null)

    /** How many events the picked file holds, so the sheet can say it before the import runs. */
    var icsImportCount by mutableStateOf(0)

    /** The file is read and the app is asking which calendar it goes into. */
    var icsImportChooser by mutableStateOf(false)

    /** The owner chose «تقويم جديد»: a name is asked for before the import runs. */
    var icsNewCalendarOpen by mutableStateOf(false)

    /** The ICS export is asking which calendar goes into the file, or all of them. */
    var icsExportChooser by mutableStateOf(false)

    /** «تصدير ICS»: the choice comes before the file, so one file never mixes calendars unseen. */
    fun beginIcsExport() {
        icsExportChooser = true
    }

    fun cancelIcsExport() {
        icsExportChooser = false
    }

    /** The events one exported file carries: a calendar's own, or every event when it is null. */
    fun eventsForExport(calendarId: String?): List<CalEvent> =
        if (calendarId == null) events else events.filter { it.calendarId == calendarId }

    /** The name written inside the file: the calendar's, or «كل التقاويم» for a mixed one. */
    fun exportCalendarName(calendarId: String?): String =
        calendars.firstOrNull { it.id == calendarId }?.displayName ?: str(StrKeys.other_96)

    /** Whether the additional options are open in the form. New events start collapsed. */
    var formAdvanced: Boolean by mutableStateOf(false)

    /** The markers already written, so a second copy copies nothing again. */
    private var copiedMarkersState by mutableStateOf<Set<String>?>(null)

    private fun copiedMarkers(): Set<String> =
        copiedMarkersState
            ?: store?.setting(KEY_COPIED_MARKERS)?.split('|')?.filter { it.isNotBlank() }?.toSet().orEmpty()
                .also { copiedMarkersState = it }

    /**
     * Copies her events into the other store, once.
     *
     * The source store is only read: nothing is deleted, nothing is rewritten, and an event that
     * cannot be represented is skipped and counted rather than flattened. The destination is
     * required, because the Android store can hold a work or shared calendar and a default would be
     * a decision she did not make.
     */
    fun copyEventsToOther(destinationCalendarId: String?): com.temzit.calender.data.CopyPlan? {
        val target = otherStore ?: return null
        val source = storeKindState
        val plan = com.temzit.calender.data.StoreMigration.plan(events, source, copiedMarkers(), destinationCalendarId)
            ?: return null
        storage.launch { plan.toWrite.forEach { target.upsert(it) } }
        val markers = com.temzit.calender.data.StoreMigration.markersAfter(plan, source, copiedMarkers())
        copiedMarkersState = markers
        store?.putSetting(KEY_COPIED_MARKERS, markers.joinToString("|"))
        copyNotice = str(StrKeys.state_21, plan.toWrite.size, plan.alreadyThere) +
            str(StrKeys.state_20, plan.skippedOccurrences)
        return plan
    }

    /** Which store the app reads and writes: «local» or «android». */
    var storeKind: String
        get() = storeKindState
        set(value) {
            storeKindState = value
            store?.putSetting(KEY_STORE_KIND, value)
        }

    /** Week numbers in the month grid. */
    var showWeekNumbers: Boolean
        get() = weekNumbersState
        set(value) {
            weekNumbersState = value
            store?.putSetting(KEY_WEEK_NUMBERS, if (value) "1" else "0")
        }

    /** Days added to every Hijri date: -2..2. */
    var hijriOffset: Int
        get() = hijriOffsetState
        set(value) {
            hijriOffsetState = value.coerceIn(-2, 2)
            store?.putSetting(KEY_HIJRI_OFFSET, hijriOffsetState.toString())
            com.temzit.calender.calendar.Display.apply(hijriOffsetState, clock24State, hijriMethodState)
        }

    /** Which arithmetic the Hijri date comes from: Umm al-Qura's table, or the 30-year cycle. */
    var hijriMethod: com.temzit.calender.calendar.HijriMethod
        get() = hijriMethodState
        set(value) {
            hijriMethodState = value
            store?.putSetting(KEY_HIJRI_METHOD, value.name)
            com.temzit.calender.calendar.Display.apply(hijriOffsetState, clock24State, value)
        }

    /** Which tone a reminder arrives with. */
    var alertSound: AlertSound
        get() = alertSoundState
        set(value) {
            alertSoundState = value
            store?.putSetting(AlertSound.SETTING_KEY, value.key)
        }

    /** Whether an alert repeats every five minutes until it is dismissed. */
    var repeatAlerts: Boolean
        get() = repeatAlertsState
        set(value) {
            repeatAlertsState = value
            store?.putSetting(AlertChain.SETTING_KEY_REPEAT, if (value) "1" else "0")
        }

    /** 24 hour clock or 12 with ص/م. */
    var use24Hour: Boolean
        get() = clock24State
        set(value) {
            clock24State = value
            store?.putSetting(KEY_CLOCK24, if (value) "1" else "0")
            com.temzit.calender.calendar.Display.apply(hijriOffsetState, clock24State, hijriMethodState)
        }

    var section by mutableStateOf(Section.CALENDAR)
    var snackbar by mutableStateOf<Snackbar?>(null)

    // Navigation and transient surfaces live here too, so that one function decides what a
    // system back press does, and that function can be driven in a check.
    var route by mutableStateOf<Route>(Route.Home)

    /**
     * Whether the store has been opened and read once. The import card and the import that arrives
     * from another app both read it before they decide anything about calendars.
     */
    var hydrated by mutableStateOf(false)
        private set
    var createReturn by mutableStateOf<Route>(Route.Home)
    var daySheet by mutableStateOf<LocalDate?>(null)
    var eventSheet by mutableStateOf<CalEvent?>(null)
    var datePickerOpen by mutableStateOf(false)
    var endDatePickerOpen by mutableStateOf(false)
    var timeTarget by mutableStateOf(-1)

    /** The form's live draft. Survives leaving the screen; cleared only by a save. */
    var formDraft by mutableStateOf<EventDraft?>(null)
        private set
    var formEditingId by mutableStateOf<String?>(null)
        private set

    /** What was typed when the form was left without saving, kept for the next open. */
    private var pendingDraft: EventDraft? = null

    /**
     * The number an event id carries: «ev-12» and «ics-12-3» both say 12.
     *
     * An imported row is «ics-<counter>-<position in the file>». Reading only the «ev-» shape
     * left the counter at 1 after a relaunch, so the next import handed out «ics-1-0» again -
     * an id that already existed, and the list crashed on the duplicate key.
     */
    private fun eventIdNumber(id: String): Int? = when {
        id.startsWith("ev-") -> id.removePrefix("ev-").toIntOrNull()
        id.startsWith("ics-") -> id.removePrefix("ics-").substringBefore('-').toIntOrNull()
        else -> null
    }

    // Ids must stay unique across relaunches: a counter seeded from the row count would hand
    // out an id that already belongs to a surviving event as soon as one has been deleted.
    private var nextId: Int = (initialEvents.mapNotNull { eventIdNumber(it.id) }.maxOrNull() ?: 0) + 1
    private var nextCalendarId: Int =
        (initialCalendars.mapNotNull { it.id.removePrefix("cal-").toIntOrNull() }.maxOrNull() ?: 0) + 1
    private var deleted: Deleted? = null

    private companion object {
        const val KEY_HIJRI = "showHijri"
        const val KEY_DARK = "darkTheme"
        const val KEY_THEME_MODE = "themeMode"
        const val KEY_DURATION = "defaultDuration"
        const val KEY_REMINDER = "defaultReminder"
        const val KEY_DEFAULT_CALENDAR = "defaultCalendar"
        const val KEY_CLOCK24 = "clock24"
        const val KEY_HIJRI_OFFSET = "hijriOffset"
        const val KEY_HIJRI_METHOD = "hijriMethod"
        const val KEY_WEEK_NUMBERS = "weekNumbers"
        const val KEY_STORE_KIND = "storeKind"
        const val KEY_COPIED_MARKERS = "copiedMarkers"
        const val KEY_WEEK_START = "weekStart"
        const val KEY_VIEW_MODE = "viewMode"
        const val KEY_HIDDEN_CALENDARS = "hiddenCalendars"

        /** The calendar a fresh install starts with, and the one a wipe leaves behind. */
        const val DEFAULT_CALENDAR_ID = "work"

        /** The longest a calendar name made from a file's own name may be. */
        const val MAX_CALENDAR_NAME_LENGTH = 120

        /** The colour an import-created calendar gets: the app's own accent, as a first calendar has. */
        const val IMPORT_CALENDAR_COLOR = 0xFFFF3B30
    }

    data class Snackbar(val message: String, val actionLabel: String? = null, val undo: Boolean = false)
    private data class Deleted(val event: CalEvent, val index: Int)
    data class SaveResult(val event: CalEvent, val notice: String? = null)

    // ---- reading -------------------------------------------------------------

    fun isVisible(event: CalEvent): Boolean = event.calendarId !in hiddenCalendars

    /** The current time of day, used by the grid's current-time marker. */
    fun now(): LocalTime = clock()

    /** The same moment as an instant on the day the app is showing, for anything that has to
     *  tell a finished event from a live one from one three days out. */
    fun nowInstant(): java.time.Instant =
        com.temzit.calender.calendar.EventTimeRules.at(deviceZone, today, clock().hour, clock().minute)

    // ---- navigation + back ---------------------------------------------------

    fun openDetails(id: String) {
        route = Route.Details(id)
    }

    fun openCreate(date: LocalDate = selectedDate, editing: CalEvent? = null) {
        createReturn = if (editing != null) Route.Details(editing.id) else Route.Home
        formEditingId = editing?.id
        // An edit opens with the options visible, because she is there to change one of them.
        formAdvanced = editing != null
        formDraft = if (editing != null) draftFor(editing) else draftForDate(date)
        route = Route.Create(editing?.id)
    }

    /**
     * A tap on an empty slot in the hour grid. The document asks for the form to open prefilled
     * with that date and time, so the hour comes from where the finger landed.
     */
    /**
     * Another app's "add event": open the editor prefilled with whatever arrived. Every field is
     * optional, and an insert with no times at all opens a normal editor on the chosen day rather
     * than an event at the epoch.
     */
    fun openCreateFromIntent(request: com.temzit.calender.calendar.CalendarRequest.NewEvent) {
        val zone = deviceZone
        val begin = request.begin
        val date = begin?.atZone(zone)?.toLocalDate() ?: selectedDate
        createReturn = Route.Home
        formEditingId = null
        var draft = newDraft(date)
        if (request.allDay) {
            draft = draft.copy(isAllDay = true)
        } else if (begin != null) {
            val start = begin.atZone(zone)
            val end = request.end?.atZone(zone)
            draft = if (end != null) {
                draft.withStart(start.hour, start.minute, defaultDuration)
                    .withEnd(end.hour, end.minute, defaultDuration)
            } else {
                draft.withStart(start.hour, start.minute, defaultDuration)
            }
        }
        draft = draft.copy(
            title = request.title.orEmpty(),
            location = request.location.orEmpty(),
            notes = request.description.orEmpty(),
        )
        selectedDate = date
        visibleMonth = YearMonth.from(date)
        formDraft = draft
        route = Route.Create(null)
    }

    /** "Open the calendar at this moment", or at today when nothing was carried. */
    fun openAtInstant(instant: java.time.Instant?) {
        val date = instant?.atZone(deviceZone)?.toLocalDate() ?: today
        selectedDate = date
        visibleMonth = YearMonth.from(date)
        section = Section.CALENDAR
        route = Route.Home
    }

    fun openCreateAt(date: LocalDate, hour: Int) {
        createReturn = Route.Home
        formEditingId = null
        val base = newDraft(date)
        formDraft = base.copy(
            startHour = hour,
            startMinute = 0,
            endHour = if (hour >= 23) 23 else hour + 1,
            endMinute = if (hour >= 23) 59 else 0,
        )
        route = Route.Create(null)
    }

    fun openEdit(id: String) {
        val event = events.firstOrNull { it.id == id } ?: return
        openCreate(event.date, event)
    }

    /** The form writes every keystroke back here, so a back press cannot lose it. */
    fun updateDraft(draft: EventDraft) {
        formDraft = draft
    }

    /**
     * Where a save lands. Her instruction: a new event returns to the page it was opened from,
     * never to a details page for the event just created, and the calendar she lands on already
     * shows that day. An edit returns to the details page it came from.
     */
    fun finishSave(id: String) {
        val edited = formEditingId != null
        val created = events.firstOrNull { it.id == id }
        val target = createReturn
        closeForm()
        if (edited) {
            route = Route.Details(id)
            return
        }
        if (created != null) {
            selectedDate = created.date
            visibleMonth = YearMonth.from(created.date)
        }
        route = target
    }

    fun closeForm() {
        // Keeping the draft is the point: the document asks that a form closed by mistake
        // comes back with what was typed. An untouched form is not worth restoring.
        pendingDraft = formDraft?.takeIf { it.title.isNotBlank() }
        formDraft = null
        formEditingId = null
    }

    /** True when a back press has something of ours to close. */
    fun canHandleBack(): Boolean =
        timeTarget >= 0 || datePickerOpen || endDatePickerOpen || daySheet != null || eventSheet != null ||
            route !is Route.Home || section != Section.CALENDAR

    /**
     * One back press, topmost thing first: a picker, then a sheet, then the screen, then the
     * section, and only at the root does it return false so the system can leave the app.
     */
    fun handleBack(): Boolean {
        when {
            timeTarget >= 0 -> { timeTarget = -1; return true }
            datePickerOpen -> { datePickerOpen = false; return true }
            endDatePickerOpen -> { endDatePickerOpen = false; return true }
            daySheet != null || eventSheet != null -> { daySheet = null; eventSheet = null; return true }
            route is Route.Create -> { closeForm(); route = createReturn; return true }
            route is Route.Details -> { route = Route.Home; return true }
            route is Route.Calendars -> { route = Route.Home; return true }
            route is Route.Hijri -> { route = Route.Home; return true }
            section != Section.CALENDAR -> { section = Section.CALENDAR; return true }
            else -> return false
        }
    }

    /**
     * Everything that happens on a day, with recurring events expanded into their occurrences.
     * An occurrence carries a derived id (`ev-2#2026-12-24`), so it can be opened, edited and
     * cancelled without ever touching the series row.
     */
    fun eventsOn(date: LocalDate): List<CalEvent> = expandBetween(date, date)

    fun eventsInMonth(month: YearMonth): List<CalEvent> =
        expandBetween(month.atDay(1), month.atEndOfMonth())

    /** Every occurrence in a range, for callers that need more than one day (alerts, the list). */
    fun occurrencesBetween(from: LocalDate, to: LocalDate): List<CalEvent> = expandBetween(from, to)

    /**
     * The occurrences the alarm scheduler needs: today plus [days] ahead. A series that repeats
     * past that horizon is re-planned on the next launch, which is what the boot receiver does.
     */
    fun alertInstances(days: Long = 120): List<CalEvent> =
        // Hiding a calendar is a display choice, not a mute: her decision. The reminders of a
        // hidden calendar keep firing, so the plan does not go through the visibility filter.
        expandBetween(today, today.plusDays(days), respectVisibility = false)

    private fun expandBetween(
        from: LocalDate,
        to: LocalDate,
        respectVisibility: Boolean = true,
    ): List<CalEvent> {
        val overrides = events.associateBy { it.id }
        val out = mutableListOf<CalEvent>()
        // The ids the series produce, collected first: a row that is one occurrence of a series is
        // already in that list, and adding it again put the same id in the list twice, which is
        // what makes a lazy list drop rows. A row of that shape that the series does *not* produce
        // — an edited occurrence, or a cancellation — is kept, because nothing else would show it.
        val produced = mutableSetOf<String>()
        for (event in events) {
            if (respectVisibility && !isVisible(event)) continue
            val rule = event.recurrenceRule ?: continue
            val expanded = RecurrenceExpander.expand(
                series = event,
                exceptions = exceptions.filter { it.seriesId == event.id },
                overrides = overrides,
                from = from,
                to = to,
            )
            expanded.forEach { produced += it.id }
            out += expanded
        }
        for (event in events) {
            if (respectVisibility && !isVisible(event)) continue
            if (event.recurrenceRule != null) continue
            if (RecurrenceExpander.isInstance(event.id) && event.id in produced) continue
            if (!event.date.isAfter(to) && !event.endDate.isBefore(from)) out += event
        }
        return out.sortedBy { it.sortKey }
    }

    /** An event by id, including an occurrence of a series. */
    fun resolve(id: String): CalEvent? {
        events.firstOrNull { it.id == id }?.let { return it }
        val series = events.firstOrNull { it.id == RecurrenceExpander.seriesIdOf(id) } ?: return null
        val date = RecurrenceExpander.occurrenceDateOf(id) ?: return null
        return RecurrenceExpander.expand(series, exceptions.filter { it.seriesId == series.id }, events.associateBy { it.id }, date, date)
            .firstOrNull()
    }

    fun isRecurring(id: String): Boolean {
        val seriesId = RecurrenceExpander.seriesIdOf(id)
        return events.firstOrNull { it.id == seriesId }?.recurrenceRule != null
    }

    fun occurrenceDateOf(id: String): LocalDate? =
        RecurrenceExpander.occurrenceDateOf(id) ?: events.firstOrNull { it.id == id }?.date

    /**
     * The cancelled occurrences to draw on a day, when she has asked to see them. They come back
     * as ordinary events with the series' own title and time, so the grid can show where the
     * occurrence would have been instead of it silently vanishing.
     */
    fun cancelledOn(date: LocalDate): List<CalEvent> {
        if (!showCancelled) return emptyList()
        return exceptions
            .filter { it.kind == RecurrenceException.Kind.CANCELLED && it.occurrenceDate == date }
            .mapNotNull { exception ->
                val series = events.firstOrNull { it.id == exception.seriesId } ?: return@mapNotNull null
                RecurrenceExpander.moveTo(series, exception.occurrenceDate)?.copy(
                    id = RecurrenceExpander.instanceId(series.id, exception.occurrenceDate),
                )
            }
            .sortedBy { it.sortKey }
    }

    /** True when a range holds a cancelled occurrence worth offering the reveal for. */
    fun hasCancellations(from: LocalDate, to: LocalDate): Boolean =
        exceptions.any {
            it.kind == RecurrenceException.Kind.CANCELLED &&
                !it.occurrenceDate.isBefore(from) && !it.occurrenceDate.isAfter(to)
        }

    fun exceptionFor(seriesId: String, date: LocalDate): RecurrenceException? =
        exceptions.firstOrNull { it.seriesId == seriesId && it.occurrenceDate == date }

    /** Re-reads everything from the store, for a restore that replaced the whole database. */
    init {
        // One formatting path: the two display settings are pushed into it before anything draws.
        com.temzit.calender.calendar.Display.apply(hijriOffsetState, clock24State)
    }

    /**
     * Re-reads the phone's date and zone.
     *
     * Both used to be captured once, when the state was built: an activity that stayed alive past
     * midnight kept yesterday as «today», and a phone that travelled kept the old zone, so the
     * day's highlight, the «اليوم» button and every «الآن / قريباً / انتهى» label drifted.
     */
    fun refreshClock(zone: ZoneId = ZoneId.systemDefault()) {
        deviceZone = zone
        today = LocalDate.now(zone)
    }

    fun reload() {
        storage.launch { reloadNow() }
    }

    /**
     * Opens the store and reads everything the app shows, off the UI thread. The host calls this
     * once before the first frame that matters; a first run and a restore both go through it.
     */
    suspend fun hydrate() {
        store?.open()
        reloadNow()
        // An import that arrives from another app waits for this: a calendar made before the store
        // has answered is a calendar the first read does not know about.
        hydrated = true
    }

    private suspend fun reloadNow() {
        val source = store ?: return
        val loaded = source.loadEvents()
        events = loaded
        // A restore brings ids from another build or another phone. The counter moves past them,
        // or the next event she creates would be written over an event the file just brought back.
        nextId = (loaded.mapNotNull { eventIdNumber(it.id) }.maxOrNull() ?: 0) + 1
        exceptions = source.loadExceptions()
        calendars = source.loadCalendars()
        if (searchCalendarId != null && calendars.none { it.id == searchCalendarId }) searchCalendarId = null
        applyStoredSettings()
    }

    /**
     * After a restore: the rows the file brought in may include what an older build seeded, so the
     * sweep runs again and the state re-reads the store. Storage work, so it runs on the scope.
     */
    fun sweepAfterRestore() {
        val current = store ?: return
        storage.launch {
            val swept = com.temzit.calender.data.SampleCleanup.sweep(current, today, deviceZone)
            if (!swept.nothingRemoved) reloadNow() else reloadNow()
        }
    }

    /**
     * Reads the persisted choices into the state. The store serves settings from memory, so this
     * is one map read per key and not a query: it runs after the store is opened, which is the
     * moment the answers can differ from the defaults the constructor saw.
     */
    private fun applyStoredSettings() {
        val source = store ?: return
        weekStartState = source.setting(KEY_WEEK_START)
            ?.let { key -> DayOfWeek.entries.firstOrNull { it.name == key } } ?: DayOfWeek.MONDAY
        viewModeState = source.setting(KEY_VIEW_MODE)
            ?.let { key -> ViewMode.entries.firstOrNull { it.name == key } } ?: ViewMode.MONTH
        hiddenCalendarsState = source.setting(KEY_HIDDEN_CALENDARS)
            ?.split("|")?.filter { it.isNotBlank() }?.toSet().orEmpty()
        hijriOffsetState = source.setting(KEY_HIJRI_OFFSET)?.toIntOrNull() ?: 0
        com.temzit.calender.calendar.Display.apply(hijriOffsetState, clock24State)
    }

    /**
     * Applies a scoped edit or delete.
     *
     * The in-memory lists change first, so the frame that follows the tap is already right, and
     * the rows go to the store on the state's scope. When the store answers, its rows replace the
     * lists: an event that did not land cannot sit in the grid looking saved.
     */
    fun applyWrites(writes: ScopeWrites) {
        val rows = events.associateBy { it.id }.toMutableMap()
        writes.upsertEvents.forEach { rows[it.id] = it }
        writes.deleteEventIds.forEach { rows.remove(it) }
        events = rows.values.toList()
        val ex = exceptions.associateBy { it.id }.toMutableMap()
        writes.upsertExceptions.forEach { ex[it.id] = it }
        writes.deleteExceptionIds.forEach { ex.remove(it) }
        exceptions = ex.values.toList()
        val current = store ?: return
        storage.launch {
            writes.upsertEvents.forEach { current.upsert(it) }
            writes.deleteEventIds.forEach { current.delete(it) }
            writes.upsertExceptions.forEach { current.upsertException(it) }
            writes.deleteExceptionIds.forEach { current.deleteException(it) }
            events = current.loadEvents()
            exceptions = current.loadExceptions()
        }
    }

    /**
     * Saves the open form for a recurring event in the chosen scope.
     *
     * The occurrence is built through the same save path as any event, so all the daylight-saving
     * resolution is identical, and then it is re-filed: an override row for "this one", or a new
     * series for "this and future". The series row is only touched by [EditScope.ALL].
     */
    fun saveScoped(draft: EventDraft, scope: EditScope): SaveResult? {
        val editingId = formEditingId ?: return save(draft, null)
        val series = events.firstOrNull { it.id == RecurrenceExpander.seriesIdOf(editingId) }
        val occurrence = occurrenceDateOf(editingId)
        if (series == null || series.recurrenceRule == null || occurrence == null || scope == EditScope.ALL) {
            return save(draft, series?.id ?: editingId)
        }
        val built = save(draft, null)?.event ?: return null
        // save() wrote a plain row; this occurrence is not a plain row, so it is re-filed.
        events = events.filterNot { it.id == built.id }
        val opened = store
        if (opened != null) storage.launch { opened.delete(built.id) }

        return when (scope) {
            EditScope.THIS_ONLY -> {
                val instanceId = RecurrenceExpander.instanceId(series.id, occurrence)
                val override = built.copy(id = instanceId, recurrenceRule = null)
                applyWrites(ScopeEdits.thisOnly(series, occurrence, override, instanceId))
                SaveResult(override, str(StrKeys.state_19))
            }
            else -> {
                val newSeriesId = "ev-${nextId++}"
                val tail = built.copy(id = newSeriesId, recurrenceRule = series.recurrenceRule)
                applyWrites(ScopeEdits.thisAndFuture(series, occurrence, tail, newSeriesId))
                SaveResult(tail, str(StrKeys.state_18))
            }
        }
    }

    /** Deletes an event, or one occurrence / the rest of a series, in the chosen scope. */
    fun deleteScoped(eventId: String, scope: EditScope): Boolean {
        val series = events.firstOrNull { it.id == RecurrenceExpander.seriesIdOf(eventId) }
        val occurrence = RecurrenceExpander.occurrenceDateOf(eventId)
        if (series == null || series.recurrenceRule == null || occurrence == null) return delete(eventId)
        val label = com.temzit.calender.calendar.ArabicFormat.gregorianMedium(occurrence)
        return when (scope) {
            EditScope.ALL -> {
                applyWrites(ScopeEdits.allDelete(series, exceptions.filter { it.seriesId == series.id }))
                snackbar = Snackbar(str(StrKeys.state_17, series.title))
                true
            }
            EditScope.THIS_ONLY -> {
                applyWrites(ScopeEdits.thisOnlyDelete(series, occurrence, exceptionFor(series.id, occurrence)))
                snackbar = Snackbar(str(StrKeys.state_16, label), actionLabel = null)
                true
            }
            EditScope.THIS_AND_FUTURE -> {
                applyWrites(ScopeEdits.thisAndFutureDelete(series, occurrence))
                snackbar = Snackbar(str(StrKeys.state_15, label))
                true
            }
        }
    }

    fun eventsOnDayOfMonth(month: YearMonth): Map<LocalDate, List<CalEvent>> =
        eventsInMonth(month).groupBy { it.date }

    /** Live search: title, location and notes, inside the chosen calendar or across all. */
    fun searchResults(): List<CalEvent> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val months = com.temzit.calender.calendar.ArabicFormat.gregorianMonths
        // Occurrences, not raw rows: a weekly series used to appear at its first date and an
        // edited occurrence as a second, unrelated result. The grid shows occurrences, so the
        // search does too.
        val matches = occurrencesBetween(today.minusYears(1), today.plusYears(1)).filter { e ->
            isVisible(e) &&
            (searchCalendarId == null || e.calendarId == searchCalendarId) && (
                // Title, notes, location, the calendar's own name, and a date she types.
                com.temzit.calender.data.ArabicSearch.matches(e.title, q) ||
                    com.temzit.calender.data.ArabicSearch.matches(e.location, q) ||
                    com.temzit.calender.data.ArabicSearch.matches(e.notes, q) ||
                    com.temzit.calender.data.ArabicSearch.matches(calendar(e.calendarId)?.displayName.orEmpty(), q) ||
                    com.temzit.calender.data.ArabicSearch.matchesDate(e.date, q, months)
                )
        }
        // One result per event, not one per occurrence: a weekly series that matches its title
        // would otherwise fill the list with a hundred copies of itself. The one shown is the next
        // occurrence, or the last one that has already happened.
        val byEvent = matches.groupBy { com.temzit.calender.calendar.RecurrenceExpander.seriesIdOf(it.id) }
        return byEvent.values.mapNotNull { rows ->
            rows.filterNot { it.date.isBefore(today) }.minByOrNull { it.sortKey }
                ?: rows.maxByOrNull { it.sortKey }
        }.sortedBy { it.sortKey }
    }

    fun eventsInCalendar(calendarId: String): Int = events.count { it.calendarId == calendarId }

    /**
     * The list view: every occurrence from [from] onward, a year ahead. A weekly series shows its
     * next date, not its first one, which is what an owner expects when she opens الأحداث.
     */
    fun upcoming(from: LocalDate = today): List<CalEvent> =
        expandBetween(from, from.plusDays(365))

    /** What the events list shows. Her four filters, decided from the same instants the pills use. */
    var agendaFilter by mutableStateOf(com.temzit.calender.model.AgendaFilter.All)

    /**
     * The list for the current filter. «كل التقاويم» is everything the app knows about, past and
     * future: what is ahead first, then what has already happened, newest first, so the list never
     * opens on last month.
     */
    fun agendaEvents(): List<CalEvent> {
        val now = nowInstant()
        val everything = expandBetween(today.minusDays(365), today.plusDays(365))
        val selected = when (agendaFilter) {
            com.temzit.calender.model.AgendaFilter.All -> everything
            com.temzit.calender.model.AgendaFilter.Soon -> everything.filter {
                com.temzit.calender.components.eventPhase(it, now) == com.temzit.calender.components.EventPhase.Live ||
                    com.temzit.calender.components.eventPhase(it, now) == com.temzit.calender.components.EventPhase.Soon
            }
            com.temzit.calender.model.AgendaFilter.Upcoming -> everything.filter {
                val timed = it.timing as? com.temzit.calender.model.Timing.Timed ?: return@filter false
                timed.start.isAfter(now.plusSeconds(24 * 3600))
            }
            com.temzit.calender.model.AgendaFilter.Past -> everything.filter {
                com.temzit.calender.components.eventPhase(it, now) == com.temzit.calender.components.EventPhase.Past
            }
        }
        val ahead = selected.filter { !it.date.isBefore(today) }.sortedBy { it.date }
        val behind = selected.filter { it.date.isBefore(today) }.sortedByDescending { it.date }
        return ahead + behind
    }

    fun calendar(id: String): CalendarAccount? = calendars.firstOrNull { it.id == id }

    // ---- navigation ----------------------------------------------------------

    fun selectDate(date: LocalDate) {
        selectedDate = date
        visibleMonth = YearMonth.from(date)
    }

    fun goToToday() {
        selectedDate = today
        visibleMonth = YearMonth.from(today)
    }

    /** dir = +1 next month, -1 previous month. */
    fun shiftMonth(dir: Int) {
        visibleMonth = visibleMonth.plusMonths(dir.toLong())
    }

    /** Move the shown week forward or back, keeping the same weekday. */
    fun shiftWeek(dir: Int) {
        selectDate(selectedDate.plusWeeks(dir.toLong()))
    }

    /** Move the shown day forward or back. */
    fun shiftDay(dir: Int) {
        selectDate(selectedDate.plusDays(dir.toLong()))
    }

    fun weekDays(): List<LocalDate> {
        val offset = (selectedDate.dayOfWeek.value - weekStart.value + 7) % 7
        val start = selectedDate.minusDays(offset.toLong())
        return (0..6).map { start.plusDays(it.toLong()) }
    }

    fun toggleCalendarVisible() {
        calendarVisible = !calendarVisible
    }

    fun toggleCalendar(id: String) {
        hiddenCalendars = if (id in hiddenCalendars) hiddenCalendars - id else hiddenCalendars + id
    }

    // ---- calendars -----------------------------------------------------------

    /**
     * Whether a calendar already carries this name.
     *
     * Two calendars with one name are two different things wearing one label: the list cannot be
     * read, and the import that fills a new calendar from a file's own name looks like it moved
     * the events of the calendar that already had that name. So a name is taken once. Compared
     * trimmed, with runs of spaces collapsed and case folded, because «العمل» and «العمل  » are
     * the same word to the person typing them.
     */
    fun calendarNameTaken(name: String, exceptId: String? = null): Boolean {
        val wanted = normaliseCalendarName(name)
        if (wanted.isEmpty()) return false
        return calendars.any { it.id != exceptId && normaliseCalendarName(it.name) == wanted }
    }

    private fun normaliseCalendarName(name: String): String =
        name.trim().replace(Regex("\\s+"), " ").lowercase()

    /**
     * A new calendar. Colour comes from the picker; the position keeps her order.
     * Returns null when the name is blank or already in use.
     */
    fun createCalendar(name: String, colorArgb: Long): CalendarAccount? {
        val clean = name.trim()
        if (clean.isEmpty() || calendarNameTaken(clean)) return null
        val calendar = CalendarAccount("cal-${nextCalendarId++}", clean, colorArgb)
        calendars = calendars + calendar
        val target = store
        if (target != null) storage.launch { target.upsertCalendar(calendar, calendars.size - 1) }
        return calendar
    }

    fun renameCalendar(id: String, name: String): Boolean {
        val clean = name.trim()
        val index = calendars.indexOfFirst { it.id == id }
        if (clean.isEmpty() || index < 0 || calendarNameTaken(clean, exceptId = id)) return false
        val updated = calendars[index].copy(name = clean)
        calendars = calendars.toMutableList().also { it[index] = updated }
        val target = store
        if (target != null) storage.launch { target.upsertCalendar(updated, index) }
        return true
    }

    /**
     * A calendar's colour is the colour of its events, so recolouring the calendar recolours
     * them too. Leaving old events in the old colour would look like a bug, not a choice.
     */
    fun recolorCalendar(id: String, colorArgb: Long): Boolean {
        val index = calendars.indexOfFirst { it.id == id }
        if (index < 0) return false
        val updated = calendars[index].copy(colorArgb = colorArgb)
        calendars = calendars.toMutableList().also { it[index] = updated }
        events = events.map { event ->
            if (event.calendarId == id && event.colorArgb != colorArgb) event.copy(colorArgb = colorArgb) else event
        }
        val target = store
        if (target != null) {
            storage.launch {
                target.upsertCalendar(updated, index)
                events.filter { it.calendarId == id }.forEach { target.upsert(it) }
            }
        }
        return true
    }

    /**
     * Deleting a calendar is refused while it still holds events, and refused for the last
     * calendar, because every event has to belong somewhere. The message is what the screen
     * shows; null means it was deleted.
     */
    fun deleteCalendar(id: String): String? {
        val calendar = calendars.firstOrNull { it.id == id } ?: return str(StrKeys.state_14)
        if (calendars.size == 1) return str(StrKeys.state_13)
        val count = eventsInCalendar(id)
        if (count > 0) {
            return str(StrKeys.state_12, calendar.name, com.temzit.calender.calendar.ArabicFormat.eventsCount(count))
        }
        calendars = calendars.filterNot { it.id == id }
        val target = store
        if (target != null) storage.launch { target.deleteCalendar(id) }
        if (searchCalendarId == id) searchCalendarId = null
        hiddenCalendars = hiddenCalendars - id
        return null
    }

    // ---- writing -------------------------------------------------------------

    fun draftFor(event: CalEvent): EventDraft {
        val t = event.timing
        return EventDraft(
            title = event.title,
            location = event.location,
            notes = event.notes,
            isAllDay = event.isAllDay,
            date = event.date,
            allDayEndDate = if (t is Timing.AllDay) t.endDateExclusive.minusDays(1) else null,
            startHour = event.startTime?.hour ?: 9,
            startMinute = event.startTime?.minute ?: 0,
            endHour = event.endTime?.hour ?: 10,
            endMinute = event.endTime?.minute ?: 0,
            calendarId = event.calendarId,
            colorArgb = event.colorArgb,
            reminderMinutes = event.reminderMinutes,
            recurrenceRule = event.recurrenceRule,
        )
    }

    /** A fresh form, or the one that was left unsaved for this same day. */
    private fun draftForDate(date: LocalDate): EventDraft {
        val kept = pendingDraft
        return if (kept != null && kept.date == date) kept else newDraft(date)
    }

    /** Moving an event to another calendar takes that calendar's colour. */
    fun withCalendar(draft: EventDraft, calendarId: String): EventDraft =
        draft.copy(calendarId = calendarId, colorArgb = calendar(calendarId)?.colorArgb ?: draft.colorArgb)

    /**
     * A fresh form. The length, the reminder and the calendar come from the owner's settings, so
     * a new event is the shape she usually makes rather than the shape the code happens to have.
     */
    fun newDraft(date: LocalDate = selectedDate): EventDraft {
        // The Android store can hold a local calendar, a Google account, a work account and shared
        // calendars, so no calendar is assumed there: the editor asks and the save waits.
        val target = if (storeKindState == "android") {
            defaultCalendarId.orEmpty()
        } else {
            defaultCalendarId ?: calendars.firstOrNull()?.id ?: "work"
        }
        // Now, rounded up to the next five minutes: the picker should open on the current time.
        val nowMinutes = clock().let { it.hour * 60 + it.minute }
        val startMinutes = ((nowMinutes + 4) / 5 * 5).coerceAtMost(23 * 60 + 55)
        val endMinutes = (startMinutes + defaultDuration).coerceAtMost(23 * 60 + 59)
        return EventDraft(
            date = date,
            startHour = startMinutes / 60,
            startMinute = startMinutes % 60,
            endHour = endMinutes / 60,
            endMinute = endMinutes % 60,
            calendarId = target,
            colorArgb = calendar(target)?.colorArgb,
            reminderMinutes = if (defaultReminder >= 0) listOf(defaultReminder) else emptyList(),
        )
    }

    /**
     * Saves a draft. When editingId is null a new event is created; otherwise that event is
     * replaced and keeps its createdAt.
     *
     * Returns null when [DraftRules] rejects the draft: a plainly earlier end time is the
     * owner's mistake and the form says so, instead of being quietly rewritten. A wall time
     * inside a daylight-saving gap is not that mistake; it is resolved here and the notice
     * reports what happened.
     */
    fun save(draft: EventDraft, editingId: String? = null): SaveResult? {
        // The invariant holds at the boundary too, not only in the picker: an event is never
        // stored with its end at or before its start.
        // The Android store never picks a calendar for her: a draft without one is refused here as
        // well as in the editor, so no path can write an event into an account she did not choose.
        if (storeKindState == "android" && draft.calendarId.isBlank()) return null
        if (!draft.isAllDay && draft.durationMinutes <= 0) {
            return save(draft.withEnd(draft.endHour, draft.endMinute, defaultDuration), editingId)
        }
        if (DraftRules.error(draft) != null) return null

        val zone = deviceZone
        val existing = events.firstOrNull { it.id == editingId }
        // The row stores milliseconds, so the object keeps milliseconds too: an event that
        // came back from the database has to be the same event, timestamp included.
        val now = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MILLIS)
        val color = draft.colorArgb ?: calendar(draft.calendarId)?.colorArgb ?: 0xFFFF3B30

        val timing: Timing
        var notice: String? = null
        if (draft.isAllDay) {
            val end = draft.allDayEndDate ?: draft.date
            timing = Timing.AllDay(draft.date, end.plusDays(1))
        } else {
            val start = EventTimeRules.resolve(zone, draft.date.atTime(draft.startHour, draft.startMinute))
            val end = EventTimeRules.resolve(zone, draft.date.atTime(draft.endHour, draft.endMinute))
            // The two wall times are ordered (the form checked). If resolution still inverts
            // them, the clock moved under one of them: keep the event real by giving it an hour.
            val fixedEnd = if (end.instant < start.instant) {
                EventTimeRules.resolve(zone, draft.date.atTime(draft.startHour, draft.startMinute).plusMinutes(60))
            } else end
            timing = Timing.Timed(start.instant, fixedEnd.instant)
            notice = when {
                start.shift == EventTimeRules.Shift.GAP ->
                    str(StrKeys.state_11, draft.startLabel, EventTimeRules.localTime(zone, start.instant).let { com.temzit.calender.calendar.ArabicFormat.time(it.hour, it.minute) })
                start.shift == EventTimeRules.Shift.OVERLAP ->
                    str(StrKeys.state_10, draft.startLabel)
                else -> null
            }
        }

        val event = CalEvent(
            id = existing?.id ?: "ev-${nextId++}",
            title = draft.title.trim(),
            timing = timing,
            timeZone = zone,
            calendarId = draft.calendarId,
            location = draft.location.trim(),
            colorArgb = color,
            recurrenceRule = draft.recurrenceRule,
            reminderMinutes = draft.reminderMinutes.sorted(),
            notes = draft.notes.trim(),
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
        )

        // The grid is right the moment the form closes; the row follows on the state's scope and
        // the store's own answer replaces the list, so a failed write still cannot look saved.
        events = if (existing == null) events + event else events.map { if (it.id == existing.id) event else it }
        val target = store
        if (target != null) {
            storage.launch {
                target.upsert(event)
                events = target.loadEvents()
            }
        }
        selectedDate = event.date
        visibleMonth = YearMonth.from(event.date)
        formDraft = null
        formEditingId = null
        pendingDraft = null
        return SaveResult(event, notice)
    }

    /**
     * A copy of an event on the same day, one hour later, so it does not sit exactly on top of the
     * original and look like nothing happened.
     */
    /**
     * Adds the events a file holds. An import never replaces what is already here: every imported
     * event is a new row, and a file this build cannot read adds nothing and says so.
     *
     * The calendar is always one the owner picked: [beginIcsImport] asks for it first, and a
     * destination that is not a calendar this app knows is refused rather than guessed at.
     */
    fun importIcs(text: String, destinationCalendarId: String?): Int {
        val destination = destinationCalendarId?.takeIf { id -> calendars.any { it.id == id } }
        if (destination == null) {
            snackbar = Snackbar(str(StrKeys.state_09))
            return 0
        }
        val parsed = com.temzit.calender.data.Ics.decode(text, deviceZone)
        if (parsed.isEmpty()) {
            snackbar = Snackbar(str(StrKeys.state_08))
            return 0
        }
        val color = calendar(destination)?.colorArgb ?: IMPORT_CALENDAR_COLOR
        val target = store
        val copies = parsed.mapIndexed { index, event ->
            event.copy(id = "ics-${nextId++}-$index", calendarId = destination, colorArgb = color)
        }
        // A calendar she had hidden would take the new events with it, and an import she cannot
        // see is the same failure as an import that did nothing.
        if (destination in hiddenCalendars) hiddenCalendars = hiddenCalendars - destination
        events = events + copies
        if (target != null) {
            storage.launch {
                copies.forEach { target.upsert(it) }
                events = target.loadEvents()
            }
        }
        // The first imported day, so the calendar opens on what the file brought instead of
        // staying where it was.
        val first = copies.minByOrNull { it.date } ?: copies.first()
        selectedDate = first.date
        visibleMonth = YearMonth.from(first.date)
        selectSection(Section.CALENDAR)
        snackbar = Snackbar(str(StrKeys.state_07, com.temzit.calender.calendar.ArabicFormat.eventsCount(parsed.size)))
        return parsed.size
    }

    /**
     * A file she picked inside the app, or that another app handed over: read it, say what it holds,
     * and ask which calendar it goes into - the existing ones, or a new one she names. An import
     * that decides that for her is the mistake this replaces.
     */
    fun beginIcsImport(text: String) {
        if (com.temzit.calender.data.Ics.decode(text, deviceZone).isEmpty()) {
            snackbar = Snackbar(str(StrKeys.state_08))
            return
        }
        icsImportFile = text
        icsImportCount = com.temzit.calender.data.Ics.decode(text, deviceZone).size
        icsNewCalendarOpen = false
        icsImportChooser = true
    }

    /** The calendar she picked in the import sheet: the file's events land in it. */
    fun importInto(calendarId: String) {
        val file = icsImportFile ?: return
        icsImportChooser = false
        icsImportFile = null
        importIcs(file, calendarId)
    }

    /** «تقويم جديد» in the import sheet: a named calendar, and the file's events go into it. */
    fun createCalendarForImport(name: String, colorArgb: Long): Boolean {
        val file = icsImportFile ?: return false
        val calendar = createCalendar(name, colorArgb) ?: return false
        icsNewCalendarOpen = false
        icsImportChooser = false
        icsImportFile = null
        importIcs(file, calendar.id)
        return true
    }

    /** The import was dismissed: nothing is read and nothing is written. */
    fun cancelIcsImport() {
        icsImportChooser = false
        icsNewCalendarOpen = false
        icsImportFile = null
    }

    /** «تقويم جديد» in the import sheet: the name dialog takes over from the sheet. */
    fun askForNewImportCalendar() {
        icsImportChooser = false
        icsNewCalendarOpen = true
    }

    /**
     * The name a new calendar starts with when the import asks for one: the file's own name when
     * it carries one, so the calendar reads as the thing the file is about.
     */
    fun icsSuggestedCalendarName(): String =
        icsImportFile?.let { com.temzit.calender.data.Ics.calendarName(it) }
            ?.take(MAX_CALENDAR_NAME_LENGTH)
            .orEmpty()

    /**
     * A calendar file another app handed over: the same import, entered from outside the app, and
     * the same question about which calendar it goes into.
     */
    fun importFromFile(text: String) = beginIcsImport(text)

    fun duplicate(eventId: String): CalEvent? {
        val source = events.firstOrNull { it.id == eventId } ?: return null
        val now = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MILLIS)
        val timing = when (val t = source.timing) {
            is Timing.AllDay -> t
            is Timing.Timed -> Timing.Timed(t.start.plusSeconds(3600), t.end.plusSeconds(3600))
        }
        val copy = source.copy(
            id = "ev-${nextId++}",
            timing = timing,
            title = str(StrKeys.state_06, source.title),
            createdAt = now,
            updatedAt = now,
        )
        events = events + copy
        val target = store
        if (target != null) {
            storage.launch {
                target.upsert(copy)
                events = target.loadEvents()
            }
        }
        snackbar = Snackbar(str(StrKeys.state_05, source.title))
        return copy
    }

    /** The event as text, for Android's share sheet. Nothing leaves the phone by itself. */
    fun shareText(eventId: String): String? {
        val event = events.firstOrNull { it.id == eventId } ?: return null
        val lines = mutableListOf(event.title)
        lines += com.temzit.calender.calendar.ArabicFormat.gregorianFull(event.date)
        lines += when (val t = event.timing) {
            is Timing.AllDay -> str(StrKeys.create_20)
            is Timing.Timed -> {
                val zone = event.timeZone
                val start = t.start.atZone(zone)
                val end = t.end.atZone(zone)
                com.temzit.calender.calendar.ArabicFormat.time(start.hour, start.minute) +
                    " – " + com.temzit.calender.calendar.ArabicFormat.time(end.hour, end.minute)
            }
        }
        if (event.location.isNotBlank()) lines += event.location
        if (event.notes.isNotBlank()) lines += event.notes
        return lines.joinToString("\n")
    }

    /**
     * Delete everything this app keeps on the phone: its events, its calendars, the cancelled
     * occurrences of its series and its settings.
     *
     * It only ever talks to the app's own store. The Android calendar provider is not called, so
     * the calendars she owns in the system cannot be deleted by this — which is what the
     * confirmation says, and what the check asserts.
     */
    fun deleteAllLocalData(): Int {
        val removed = events.size
        val s = store
        val goneEvents = events
        val goneExceptions = exceptions
        val goneCalendars = calendars
        if (s != null) {
            storage.launch {
                // Only a store that owns its rows may have them deleted. The Android provider store
                // is a window onto the phone's calendars, and her events there are not ours.
                if (s.ownsItsEvents()) {
                    goneEvents.forEach { s.delete(it.id) }
                    goneExceptions.forEach { s.deleteException(it.id) }
                    goneCalendars.forEach { s.deleteCalendar(it.id) }
                }
                com.temzit.calender.data.Privacy.settingKeys.forEach { s.removeSetting(it) }
                // Nothing comes back on the next launch: the seeders are told the tables are set up,
                // otherwise the sample events would reappear the moment the app restarts.
                s.markSeeded()
                s.markCalendarsSeeded()
            }
        }
        events = emptyList()
        exceptions = emptyList()
        // One calendar, always: the app cannot save an event without one, and an empty list after
        // a wipe left the next event pointing at a calendar that no longer existed.
        val fresh = com.temzit.calender.model.CalendarAccount(
            id = DEFAULT_CALENDAR_ID,
            name = str(StrKeys.state_04),
            colorArgb = 0xFFFF3B30,
        )
        calendars = listOf(fresh)
        if (s != null) {
            storage.launch {
                s.upsertCalendar(fresh, 0)
                s.markCalendarsSeeded()
            }
        }
        // Back to the shipped defaults, so what she sees afterwards is the app's starting point
        // and not a half-cleared set of choices.
        themeModeState = "light"
        accentKeyState = com.temzit.calender.theme.Accents.Red.key
        alertSoundState = AlertSound.Bell
        repeatAlertsState = true
        showHijriState = true
        weekNumbersState = false
        clock24State = true
        defaultDurationState = 60
        defaultReminderState = -1
        defaultCalendarState = null
        hijriOffsetState = 0
        // The three that live in the same table but were never reset: the week started on Monday,
        // the view went back to the month, and no calendar was hidden, exactly as on a first run.
        weekStartState = DayOfWeek.MONDAY
        viewModeState = ViewMode.MONTH
        hiddenCalendarsState = emptySet()
        return removed
    }

    fun delete(eventId: String): Boolean {
        val index = events.indexOfFirst { it.id == eventId }
        if (index < 0) return false
        deleted = Deleted(events[index], index)
        events = events.filterIndexed { i, _ -> i != index }
        val target = store
        if (target != null) storage.launch { target.delete(eventId) }
        snackbar = Snackbar(str(StrKeys.state_03, deleted!!.event.title), actionLabel = str(StrKeys.state_02), undo = true)
        return true
    }

    fun undoDelete(): Boolean {
        val snapshot = deleted ?: return false
        val target = store
        if (target != null) storage.launch { target.upsert(snapshot.event) }
        val list = events.toMutableList()
        list.add(snapshot.index.coerceIn(0, list.size), snapshot.event)
        events = list
        deleted = null
        snackbar = Snackbar(str(StrKeys.state_01))
        return true
    }

    fun dismissSnackbar() {
        snackbar = null
    }
}
