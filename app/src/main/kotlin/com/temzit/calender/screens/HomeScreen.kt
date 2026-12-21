package com.temzit.calender.screens

import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.temzit.calender.calendar.ArabicFormat
import com.temzit.calender.calendar.TimeLayout
import com.temzit.calender.components.CalActionSheet
import com.temzit.calender.components.CalCard
import com.temzit.calender.components.CalDualDate
import com.temzit.calender.components.CalEmptyState
import com.temzit.calender.components.CalEventCard
import com.temzit.calender.components.CalIcon
import com.temzit.calender.components.CalIconButton
import com.temzit.calender.components.CalIconView
import com.temzit.calender.components.CalMonthGrid
import com.temzit.calender.components.CalReadable
import com.temzit.calender.components.CalSegmented
import com.temzit.calender.components.CalTimeGrid
import com.temzit.calender.components.CalTopBar
import com.temzit.calender.model.CalEvent
import com.temzit.calender.model.ViewMode
import com.temzit.calender.state.TaqwimState
import com.temzit.calender.theme.CalTheme
import com.temzit.calender.theme.Dims
import com.temzit.calender.theme.Layout
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import kotlin.math.abs
import com.temzit.calender.strings.StrKeys
import com.temzit.calender.strings.str

@Composable
fun HomeScreen(state: TaqwimState) {
    val colors = CalTheme.colors
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var monthDir by remember { mutableStateOf(1) }

    // The current-time marker keeps itself current: it is read from the clock again every
    // minute, so the line moves while the screen stays open.
    var now by remember { mutableStateOf(state.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            now = state.now()
        }
    }

    // The month's occurrences are expanded and grouped once per change, not on every
    // recomposition: the screen recomposes on every state write and every minute the clock ticks,
    // and expanding a recurring series is the most expensive thing it does.
    val monthEvents = state.eventsInMonth(state.visibleMonth)
    val byDay = monthEvents.groupBy { it.date }

    // Everything about size is decided here, once, from the window the screen was given: the
    // pane count, whether the height is the scarce thing, and the hour height that follows from
    // it. The rules themselves live in Layout so the checks read the same numbers.
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val widthDp = maxWidth.value
        val short = Layout.isShort(maxHeight.value)
        val twoPanes = Layout.paneCount(widthDp) == 2
        val hourHeight = Layout.hourHeightDp(short).dp

        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                CalTopBar(
                    title = str(StrKeys.other_30),
                    actions = {
                        // A phone on its side has no vertical room for a row of its own under the
                        // title, so the switch moves up beside it and the content keeps the height.
                        if (short) {
                            CalSegmented(
                                options = listOf(str(StrKeys.home_24), str(StrKeys.home_23), str(StrKeys.home_22), str(StrKeys.home_21)),
                                selectedIndex = state.viewMode.ordinal,
                                onSelect = { state.viewMode = ViewMode.entries[it] },
                            )
                            Spacer(Modifier.width(Dims.s))
                        }
                        AddEventButton(onClick = { state.openCreate(state.selectedDate) })
                        Spacer(Modifier.width(Dims.s))
                        TodayButton(onClick = { state.goToToday() })
                    },
                )
                state.storeStatus.message?.let { message ->
                    // An empty grid and a denied permission look the same on screen, so the reason
                    // is said in words rather than left to be guessed.
                    Text(
                        text = message,
                        style = CalTheme.type.bodySmall,
                        color = colors.accent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = Dims.screenPadding, vertical = Dims.xs),
                    )
                }
                if (!short) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = Dims.screenPadding, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // The document asks for a month / week / day switch (p36); the list is the
                        // fourth way she already had of reading the same month.
                        CalSegmented(
                            options = listOf(str(StrKeys.home_24), str(StrKeys.home_23), str(StrKeys.home_22), str(StrKeys.home_21)),
                            selectedIndex = state.viewMode.ordinal,
                            onSelect = { state.viewMode = ViewMode.entries[it] },
                        )
                    }
                }

                when (state.viewMode) {
                    ViewMode.WEEK -> WeekTimeGrid(state, rtl, now, hourHeight)
                    ViewMode.DAY -> DayTimeGrid(state, rtl, now, hourHeight)
                    ViewMode.MONTH ->
                        if (twoPanes) {
                            MonthTwoPanes(
                                state = state,
                                byDay = byDay,
                                monthDir = monthDir,
                                rtl = rtl,
                                widthDp = widthDp,
                                onShiftMonth = { dir -> monthDir = dir; state.shiftMonth(dir) },
                            )
                        } else {
                            MonthSingle(
                                state = state,
                                byDay = byDay,
                                monthDir = monthDir,
                                rtl = rtl,
                                onShiftMonth = { dir -> monthDir = dir; state.shiftMonth(dir) },
                            )
                        }

                    else -> MonthList(state, monthEvents, byDay)
                }
            }

            // The two sheets are drawn by the shell, above every screen and above the bar.
        }
    }
}

/**
 * The month card on its own: the header, the grid, and the swipe that collapses it.
 *
 * [allowCollapse] is false in the two-pane layout, where the card is the whole pane: there is no
 * list underneath for it to make room for, so the control and the gesture are not offered.
 */
@Composable
private fun MonthCardPane(
    state: TaqwimState,
    byDay: Map<LocalDate, List<CalEvent>>,
    monthDir: Int,
    rtl: Boolean,
    allowCollapse: Boolean,
    onShiftMonth: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val swipe = remember { mutableStateOf(0f) }
    val collapseGesture = if (allowCollapse) {
        Modifier.pointerInput(Unit) {
            detectVerticalDragGestures(
                onDragEnd = {
                    if (abs(swipe.value) > 40f) {
                        state.toggleCalendarVisible()
                    }
                    swipe.value = 0f
                },
                onDragCancel = { swipe.value = 0f },
            ) { _, amount -> swipe.value += amount }
        }
    } else {
        Modifier
    }
    CalCard(modifier.fillMaxWidth().then(collapseGesture)) {
        Column(Modifier.padding(Dims.m)) {
            MonthHeader(
                month = state.visibleMonth,
                calendarVisible = state.calendarVisible,
                showToggle = allowCollapse,
                onToggleCalendar = { state.toggleCalendarVisible() },
                onPrev = { onShiftMonth(-1) },
                onNext = { onShiftMonth(1) },
            )
            // In a pane the grid is always drawn, whatever the phone's collapsed state was when
            // the screen got wider: a collapsed pane would be an empty pane.
            if (state.calendarVisible || !allowCollapse) {
                Spacer(Modifier.height(Dims.s))
                MonthGridPager(
                    state = state,
                    monthDir = monthDir,
                    rtl = rtl,
                    byDay = byDay,
                    onSelect = { state.selectDate(it) },
                    onLongPress = { state.daySheet = it },
                )
            }
        }
    }
}

/** The selected day's events, as the list that sits under the grid on a phone. */
@Composable
private fun SelectedDayList(state: TaqwimState, modifier: Modifier = Modifier) {
    val events = state.eventsOn(state.selectedDate)
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = Dims.xxl),
    ) {
        item { DayHeader(state.selectedDate, events.size) }
        if (events.isEmpty()) {
            item { CalEmptyState(str(StrKeys.home_20), str(StrKeys.home_19)) }
        } else {
            items(events, key = { it.id }) { event ->
                EventItem(state, event, Modifier.padding(horizontal = Dims.screenPadding, vertical = Dims.xs))
            }
        }
    }
}

/** The phone's month screen: one column, the grid above the day's events. */
@Composable
private fun MonthSingle(
    state: TaqwimState,
    byDay: Map<LocalDate, List<CalEvent>>,
    monthDir: Int,
    rtl: Boolean,
    onShiftMonth: (Int) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = Dims.xxl),
    ) {
        item {
            MonthCardPane(
                state = state,
                byDay = byDay,
                monthDir = monthDir,
                rtl = rtl,
                allowCollapse = true,
                onShiftMonth = onShiftMonth,
                modifier = Modifier.padding(horizontal = Dims.screenPadding),
            )
        }
        item { DayHeader(state.selectedDate, state.eventsOn(state.selectedDate).size) }
        val events = state.eventsOn(state.selectedDate)
        if (events.isEmpty()) {
            item { CalEmptyState(str(StrKeys.home_20), str(StrKeys.home_19)) }
        } else {
            items(events, key = { it.id }) { event ->
                EventItem(state, event, Modifier.padding(horizontal = Dims.screenPadding, vertical = Dims.xs))
            }
        }
    }
}

/**
 * The month screen on anything 600dp wide or wider: the grid in the leading pane and the day's
 * events beside it, each scrolling on its own.
 *
 * The leading pane is the grid in both directions, which puts it on the right in Arabic; the
 * divider belongs to the pane that follows it, so the two panes read as one screen split, not as
 * two screens side by side. The day list is held to a reading measure, so a tablet does not
 * stretch a card across 800dp.
 */
@Composable
private fun MonthTwoPanes(
    state: TaqwimState,
    byDay: Map<LocalDate, List<CalEvent>>,
    monthDir: Int,
    rtl: Boolean,
    widthDp: Float,
    onShiftMonth: (Int) -> Unit,
) {
    val colors = CalTheme.colors
    val gridWidth = Layout.monthGridWidthDp(widthDp).dp
    Row(Modifier.fillMaxSize()) {
        Layout.panesInLayoutOrder().forEachIndexed { index, pane ->
            if (index > 0) {
                Box(Modifier.fillMaxHeight().width(1.dp).background(colors.divider))
            }
            when (pane) {
                Layout.Pane.Month -> Column(
                    modifier = Modifier
                        .width(gridWidth)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = Dims.screenPadding, vertical = Dims.s),
                ) {
                    MonthCardPane(
                        state = state,
                        byDay = byDay,
                        monthDir = monthDir,
                        rtl = rtl,
                        allowCollapse = false,
                        onShiftMonth = onShiftMonth,
                    )
                }

                Layout.Pane.Day -> CalReadable(Modifier.weight(1f)) {
                    SelectedDayList(state)
                }
            }
        }
    }
}

/** The list view: the whole month's events by day, in one reading measure. */
@Composable
private fun MonthList(state: TaqwimState, monthEvents: List<CalEvent>, byDay: Map<LocalDate, List<CalEvent>>) {
    CalReadable {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = Dims.xxl),
        ) {
            if (monthEvents.isEmpty()) {
                item { CalEmptyState(str(StrKeys.home_18)) }
            } else {
                byDay.toSortedMap().forEach { (day, events) ->
                    item { DayHeader(day, events.size) }
                    items(events, key = { it.id }) { event ->
                        EventItem(state, event, Modifier.padding(horizontal = Dims.screenPadding, vertical = Dims.xs))
                    }
                }
            }
        }
    }
}

/**
 * The week, as an hour grid (document 3.2): seven columns, a fixed header of day names and
 * dates, an all-day band, one vertical scroll, and a horizontal swipe to the next or previous
 * week. On a phone narrower than the reference width the same grid shows three days instead of
 * squeezing seven unreadable columns.
 */
@Composable
private fun WeekTimeGrid(state: TaqwimState, rtl: Boolean, now: LocalTime, hourHeight: Dp) {
    val colors = CalTheme.colors
    // The column count is decided from the phone's own width, before any padding, so a 360dp
    // phone really does get seven columns.
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val count = TimeLayout.visibleDayCount(maxWidth.value)
        val days = TimeLayout.window(state.weekDays(), state.selectedDate, count)
        Column(Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = Dims.screenPadding, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // The title comes from the days on screen, never from the month pager's state:
                // paging the month grid and then switching to the week used to leave a stale
                // month on top of a correct grid.
                Text(
                    ArabicFormat.monthRange(days),
                    style = CalTheme.type.titleL,
                    color = colors.textPrimary,
                )
                Spacer(Modifier.weight(1f))
                if (state.hasCancellations(days.first(), days.last()) || state.showCancelled) {
                    CancelledToggle(shown = state.showCancelled, onToggle = { state.showCancelled = !state.showCancelled })
                    Spacer(Modifier.width(Dims.s))
                }
                // RTL: the previous week is to the right, so the back arrow sits first.
                CalIconButton(CalIcon.Back, onClick = { state.shiftWeek(-1) }, label = str(StrKeys.home_17), tint = colors.textSecondary, size = 36.dp, iconSize = 18.dp)
                CalIconButton(CalIcon.Forward, onClick = { state.shiftWeek(1) }, label = str(StrKeys.home_16), tint = colors.textSecondary, size = 36.dp, iconSize = 18.dp)
            }
            CalTimeGrid(
                days = days,
                hourHeight = hourHeight,
                eventsFor = { day -> state.eventsOn(day) },
                today = state.today,
                now = now,
                calendarOf = { id -> state.calendar(id) },
                onSelectDate = { state.selectDate(it) },
                onEventClick = { state.openDetails(it.id) },
                onEventLongClick = { state.eventSheet = it },
                onSlotClick = { day, hour -> state.openCreateAt(day, hour) },
                cancelledFor = { day -> state.cancelledOn(day) },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = Dims.s)
                    .pointerInput(rtl) {
                        var total = 0f
                        val threshold = 48.dp.toPx()
                        detectHorizontalDragGestures(
                            onDragStart = { total = 0f },
                            onHorizontalDrag = { _, drag -> total += drag },
                            onDragEnd = {
                                if (abs(total) > threshold) {
                                    val forward = if (rtl) total > 0 else total < 0
                                    state.shiftWeek(if (forward) 1 else -1)
                                }
                            },
                        )
                    },
            )
        }
    }
}

/** The day, as the same hour grid with one column (document 3.3). */
@Composable
private fun DayTimeGrid(state: TaqwimState, rtl: Boolean, now: LocalTime, hourHeight: Dp) {
    val colors = CalTheme.colors
    Column(Modifier.fillMaxSize()) {
        // Two lines, because the date, the count, the reveal switch and the arrows do not fit on
        // one line at phone width without truncating the date.
        Column(Modifier.fillMaxWidth().padding(horizontal = Dims.screenPadding, vertical = Dims.xs)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CalDualDate(state.selectedDate, Modifier.weight(1f))
                CalIconButton(CalIcon.Back, onClick = { state.shiftDay(-1) }, label = str(StrKeys.home_15), tint = colors.textSecondary, size = 36.dp, iconSize = 18.dp)
                CalIconButton(CalIcon.Forward, onClick = { state.shiftDay(1) }, label = str(StrKeys.home_14), tint = colors.textSecondary, size = 36.dp, iconSize = 18.dp)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    eventCountLabel(state.eventsOn(state.selectedDate).size),
                    style = CalTheme.type.label,
                    color = colors.textSecondary,
                    modifier = Modifier.weight(1f),
                )
                if (state.hasCancellations(state.selectedDate, state.selectedDate) || state.showCancelled) {
                    CancelledToggle(shown = state.showCancelled, onToggle = { state.showCancelled = !state.showCancelled })
                }
            }
        }
        CalTimeGrid(
            days = listOf(state.selectedDate),
            hourHeight = hourHeight,
            eventsFor = { day -> state.eventsOn(day) },
            today = state.today,
            now = now,
            calendarOf = { id -> state.calendar(id) },
            onSelectDate = { state.selectDate(it) },
            onEventClick = { state.openDetails(it.id) },
            onEventLongClick = { state.eventSheet = it },
            onSlotClick = { day, hour -> state.openCreateAt(day, hour) },
            cancelledFor = { day -> state.cancelledOn(day) },
            showDayHeader = false,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = Dims.s)
                .pointerInput(rtl) {
                    var total = 0f
                    val threshold = 48.dp.toPx()
                    detectHorizontalDragGestures(
                        onDragStart = { total = 0f },
                        onHorizontalDrag = { _, drag -> total += drag },
                        onDragEnd = {
                            if (abs(total) > threshold) {
                                val forward = if (rtl) total > 0 else total < 0
                                state.shiftDay(if (forward) 1 else -1)
                            }
                        },
                    )
                },
        )
    }
}

/**
 * The reveal switch for cancelled occurrences. It only appears when the range being looked at
 * actually holds one, so it never becomes permanent clutter.
 */
@Composable
private fun CancelledToggle(shown: Boolean, onToggle: () -> Unit) {
    val colors = CalTheme.colors
    Box(
        modifier = Modifier
            .height(Dims.touchTarget)
            .clickable(onClick = onToggle),
        contentAlignment = Alignment.Center,
    ) {
        Surface(shape = RoundedCornerShape(Dims.pillRadius), color = if (shown) colors.accentSoft else colors.surface) {
            Box(Modifier.padding(horizontal = Dims.s, vertical = 3.dp)) {
                Text(
                    if (shown) str(StrKeys.home_13) else str(StrKeys.home_12),
                    style = CalTheme.type.label,
                    color = if (shown) colors.accent else colors.textSecondary,
                )
            }
        }
    }
}

@Composable
private fun TodayButton(onClick: () -> Unit) {
    val colors = CalTheme.colors
    // The pill is 32dp tall; the touch area around it is the 48dp the document asks for.
    Box(Modifier.height(Dims.touchTarget).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Surface(
            modifier = Modifier.height(32.dp),
            shape = RoundedCornerShape(Dims.pillRadius),
            color = colors.accentSoft,
        ) {
            Box(Modifier.padding(horizontal = Dims.m), contentAlignment = Alignment.Center) {
                Text(str(StrKeys.home_11), style = CalTheme.type.label, color = colors.accent)
            }
        }
    }
}

@Composable
private fun MonthHeader(
    month: YearMonth,
    calendarVisible: Boolean,
    onToggleCalendar: () -> Unit,
    showToggle: Boolean = true,
    onPrev: () -> Unit,
    onNext: () -> Unit,
) {
    val colors = CalTheme.colors
    // The month title is the one thing in this row that must never wrap: at Android's largest
    // font size it grew until it broke into two lines and left the arrows floating beside the
    // year. It may grow to 1.15x and no further; the Hijri range below it may still wrap.
    val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
    val titleStyle = if (fontScale > 1.15f) {
        CalTheme.type.monthTitle.copy(fontSize = CalTheme.type.monthTitle.fontSize / fontScale * 1.15f)
    } else {
        CalTheme.type.monthTitle
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                ArabicFormat.gregorianMonth(month),
                style = titleStyle,
                color = colors.textPrimary,
                maxLines = 1,
                softWrap = false,
            )
            if (com.temzit.calender.theme.LocalShowHijri.current) {
                Text(ArabicFormat.hijriMonthRange(month), style = CalTheme.type.label, color = colors.textSecondary)
            }
        }
        // RTL: the previous-month arrow points right, the next-month arrow points left.
        CalIconButton(CalIcon.Back, onClick = onPrev, label = str(StrKeys.dialogs_17), tint = colors.textSecondary, size = 36.dp, iconSize = 18.dp)
        CalIconButton(CalIcon.Forward, onClick = onNext, label = str(StrKeys.dialogs_16), tint = colors.textSecondary, size = 36.dp, iconSize = 18.dp)
        // The show/hide control sits with the grid it controls, and is absent where the grid is
        // the whole pane.
        if (showToggle) {
            CalIconButton(
                icon = if (calendarVisible) CalIcon.ChevronUp else CalIcon.ChevronDown,
                onClick = onToggleCalendar,
                label = if (calendarVisible) str(StrKeys.home_10) else str(StrKeys.home_09),
                tint = colors.textSecondary,
                size = 36.dp,
                iconSize = 18.dp,
            )
        }
    }
}

/** The create action, in the top bar: it can never cover a card the way a floating button did. */
@Composable
private fun AddEventButton(onClick: () -> Unit) {
    val colors = CalTheme.colors
    Box(
        modifier = Modifier.size(Dims.touchTarget).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier.size(32.dp).background(colors.accent, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            CalIconView(CalIcon.Plus, contentDescription = str(StrKeys.home_08), tint = colors.onAccent, size = 18.dp, stroke = 2.dp)
        }
    }
}

/**
 * Horizontal swipe changes the month.
 *
 * Swipe and RTL mirroring are handled together: in RTL the next month lives to the left, so a
 * rightward drag (positive dx) advances, the incoming month slides in from the left edge and
 * the old one leaves to the right. In LTR both signs invert. The grid always moves in the
 * direction of the finger.
 */
@Composable
private fun MonthGridPager(
    state: TaqwimState,
    monthDir: Int,
    rtl: Boolean,
    byDay: Map<LocalDate, List<CalEvent>>,
    onSelect: (LocalDate) -> Unit,
    onLongPress: (LocalDate) -> Unit,
) {
    Box(
        Modifier
            .fillMaxWidth()
            .pointerInput(rtl) {
                var total = 0f
                val threshold = 48.dp.toPx()
                detectHorizontalDragGestures(
                    onDragStart = { total = 0f },
                    onHorizontalDrag = { _, dragAmount -> total += dragAmount },
                    onDragEnd = {
                        if (abs(total) > threshold) {
                            val advance = if (rtl) total > 0 else total < 0
                            state.shiftMonth(if (advance) 1 else -1)
                        }
                    },
                )
            },
    ) {
        AnimatedContent(
            targetState = state.visibleMonth,
            transitionSpec = {
                val advance = monthDir > 0
                val incoming = if (rtl) (if (advance) -1 else 1) else (if (advance) 1 else -1)
                (slideInHorizontally(tween(220)) { full -> incoming * full } + fadeIn(tween(140))) togetherWith
                    (slideOutHorizontally(tween(220)) { full -> -incoming * full } + fadeOut(tween(140)))
            },
            label = "month",
        ) { month ->
            CalMonthGrid(
                month = month,
                selectedDate = state.selectedDate,
                today = state.today,
                weekStart = state.weekStart,
                // The outgoing month is read while the slide finishes, so it is expanded once per
                // month change rather than once per frame of the animation.
                eventsByDay = if (month == state.visibleMonth) byDay else state.eventsInMonth(month).groupBy { it.date },
                calendars = state.calendars,
                onSelectDate = onSelect,
                onLongPressDate = onLongPress,
            )
        }
    }
}

@Composable
private fun DayHeader(date: LocalDate, count: Int) {
    val colors = CalTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = Dims.screenPadding, vertical = Dims.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CalDualDate(date, Modifier.weight(1f))
        Spacer(Modifier.width(Dims.s))
        Text(text = eventCountLabel(count), style = CalTheme.type.label, color = colors.textSecondary)
    }
}

fun eventCountLabel(count: Int): String = ArabicFormat.eventsCount(count)

@Composable
private fun EventItem(state: TaqwimState, event: CalEvent, modifier: Modifier) {
    CalEventCard(
        event = event,
        calendar = state.calendar(event.calendarId),
        onClick = { state.openDetails(event.id) },
        onLongClick = { state.eventSheet = event },
        modifier = modifier,
    )
}

/**
 * The day sheet and the event sheet.
 *
 * Drawn by the shell rather than by [HomeScreen] because the navigation bar belongs to the shell,
 * outside the screen's area: a sheet composed inside the screen dims the grid and leaves the bar
 * bright behind it. The state stays in [TaqwimState]; only the drawing moved up.
 */
@Composable
fun HomeSheets(state: TaqwimState, bottomInset: androidx.compose.ui.unit.Dp = 0.dp) {
state.daySheet?.let { day ->
    CalActionSheet(
        title = ArabicFormat.gregorianFull(day),
        subtitle = ArabicFormat.hijriFull(day),
        actions = listOf(
            str(StrKeys.home_07) to CalIcon.Plus,
            str(StrKeys.home_06) to CalIcon.Today,
        ),
        onAction = { index ->
            state.daySheet = null
            state.selectDate(day)
            if (index == 0) state.openCreate(day)
        },
        onDismiss = { state.daySheet = null },
        bottomInset = bottomInset,
    )
}

state.eventSheet?.let { event ->
    CalActionSheet(
        title = event.title,
        subtitle = ArabicFormat.gregorianFull(event.date),
        actions = listOf(
            str(StrKeys.home_05) to CalIcon.Agenda,
            str(StrKeys.home_04) to CalIcon.Edit,
            str(StrKeys.home_03) to CalIcon.Plus,
            str(StrKeys.home_02) to CalIcon.Forward,
            str(StrKeys.home_01) to CalIcon.Trash,
        ),
        onAction = { index ->
            state.eventSheet = null
            when (index) {
                0 -> state.openDetails(event.id)
                1 -> state.openEdit(event.id)
                2 -> state.duplicate(event.id)
                3 -> {
                    // The platform's own share sheet, or the text on screen where there
                    // is none. Nothing leaves the phone by itself.
                    val text = state.shareText(event.id).orEmpty()
                    if (!com.temzit.calender.data.ShareBridge.share(text)) {
                        state.snackbar = TaqwimState.Snackbar(text)
                    }
                }
                else -> state.delete(event.id)
            }
        },
        onDismiss = { state.eventSheet = null },
        bottomInset = bottomInset,
    )
}

// A calendar file that was just picked or handed over: which calendar does it go into? The list
// she has, or a new one she names - the name starts as the file's own name when it carries one.
if (state.icsImportChooser) {
    CalActionSheet(
        title = str(StrKeys.other_84),
        subtitle = str(StrKeys.other_87, ArabicFormat.eventsCount(state.icsImportCount)),
        actions = state.calendars.map { calendar ->
            Pair<String, CalIcon?>(str(StrKeys.other_85, calendar.displayName), null)
        } + Pair<String, CalIcon?>(str(StrKeys.other_88), CalIcon.Plus),
        onAction = { index ->
            val calendar = state.calendars.getOrNull(index)
            if (calendar != null) state.importInto(calendar.id) else state.askForNewImportCalendar()
        },
        onDismiss = { state.cancelIcsImport() },
        bottomInset = bottomInset,
    )
}

if (state.icsNewCalendarOpen) {
    CalendarEditorDialog(
        initial = null,
        onDismiss = { state.cancelIcsImport() },
        onSave = { name, colorArgb -> state.createCalendarForImport(name, colorArgb) },
        onDelete = null,
        suggestedName = state.icsSuggestedCalendarName(),
        validateName = { candidate ->
            if (state.calendarNameTaken(candidate)) str(StrKeys.calendars_20) else null
        },
    )
}
}
