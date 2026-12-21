package com.temzit.calender.components

import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.temzit.calender.calendar.ArabicFormat
import com.temzit.calender.model.CalEvent
import com.temzit.calender.model.CalendarAccount
import com.temzit.calender.model.Reminders
import com.temzit.calender.theme.CalTheme
import com.temzit.calender.theme.Dims
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import com.temzit.calender.strings.StrKeys
import com.temzit.calender.strings.str

/**
 * The calendar's own seven-column grid. It is a grid in its own right: the same 16dp screen
 * margins as the rest of the design, seven equal columns inside them, and the four-column
 * design grid never subdivides it.
 */
@Composable
fun CalMonthGrid(
    month: YearMonth,
    selectedDate: LocalDate,
    today: LocalDate,
    weekStart: DayOfWeek,
    eventsByDay: Map<LocalDate, List<CalEvent>>,
    /** The calendars, so a day's dots carry their calendars' colours, not a stale per-row one. */
    calendars: List<com.temzit.calender.model.CalendarAccount> = emptyList(),
    onSelectDate: (LocalDate) -> Unit,
    onLongPressDate: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = CalTheme.colors
    val firstOfMonth = month.atDay(1)
    val leading = (firstOfMonth.dayOfWeek.value - weekStart.value + 7) % 7
    val gridStart = firstOfMonth.minusDays(leading.toLong())
    val cellCount = leading + month.lengthOfMonth()
    val weeks = (cellCount + 6) / 7
    val days = (0 until weeks * 7).map { gridStart.plusDays(it.toLong()) }

    val weekNumbers = com.temzit.calender.theme.LocalShowWeekNumbers.current

    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(bottom = 2.dp)) {
            // An empty cell of the same weight as the number column, so the numbers sit under
            // their own column instead of floating beside the grid.
            if (weekNumbers) Spacer(Modifier.weight(WeekNumberShare))
            (0 until 7).forEach { i ->
                val day = weekStart.plus(i.toLong())
                Text(
                    text = ArabicFormat.weekdayName(day, short = true),
                    style = CalTheme.type.caption,
                    color = colors.textSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        days.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (weekNumbers) {
                    // The week number sits on the leading edge, which is the right side in Arabic,
                    // and it is the row's own number, not the first day's: ISO counts the week the
                    // Thursday falls in.
                    Text(
                        text = ArabicFormat.n(weekNumber(week.first())),
                        // One step under the day number: read at a glance, quiet enough to sit
                        // beside the days without competing with them.
                        style = CalTheme.type.dayNumber.copy(fontSize = 12.sp),
                        color = colors.textSecondary.copy(alpha = 0.8f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(WeekNumberShare),
                    )
                }
                week.forEach { date ->
                    CalDayCell(
                        date = date,
                        inMonth = YearMonth.from(date) == month,
                        selected = date == selectedDate,
                        isToday = date == today,
                        events = eventsByDay[date].orEmpty(),
                        calendars = calendars,
                        onSelect = { onSelectDate(date) },
                        onLongPress = { onLongPressDate(date) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/** The week column's share of a row, relative to one day column. */
private const val WeekNumberShare = 0.62f

/** ISO week of the year for the given day, so a row's number follows the week, not the day. */
fun weekNumber(date: LocalDate): Int =
    date.get(java.time.temporal.WeekFields.ISO.weekOfWeekBasedYear())

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CalDayCell(
    date: LocalDate,
    inMonth: Boolean,
    selected: Boolean,
    isToday: Boolean,
    events: List<CalEvent>,
    calendars: List<com.temzit.calender.model.CalendarAccount> = emptyList(),
    onSelect: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = CalTheme.colors
    val background = when {
        selected -> colors.accent
        isToday -> colors.accentSoft
        else -> Color.Transparent
    }
    val numberColor = when {
        selected -> colors.onAccent
        isToday -> colors.accent
        inMonth -> colors.textPrimary
        else -> colors.textSecondary.copy(alpha = 0.55f)
    }
    val hijriColor = when {
        selected -> colors.onAccent.copy(alpha = 0.85f)
        inMonth -> colors.textSecondary
        else -> colors.textSecondary.copy(alpha = 0.55f)
    }
    val dotColors = events.map { Color(it.colorIn(calendars)) }.distinct().take(3)
    val hijri = if (com.temzit.calender.theme.LocalShowHijri.current) ArabicFormat.hijri(date) else null
    val firstOfRamadan = hijri != null && hijri.month == 9 && hijri.day == 1
    // What a screen reader says for the cell: the date, how many events it holds, and the two
    // states that change what the tap does. Without this the cell announced a bare number.
    val described = buildString {
        append(ArabicFormat.gregorianFull(date))
        if (events.isNotEmpty()) append(str(StrKeys.grid_06)).append(ArabicFormat.eventsCount(events.size))
        if (isToday) append(str(StrKeys.grid_05))
        if (selected) append(str(StrKeys.grid_04))
    }

    Column(
        modifier = modifier
            // A minimum, not a fixed height. The cell carries up to four rows of content: the day
            // number, the Hijri day, the gap, and the dots. At the largest text size those need
            // more than 48dp, and a fixed height was what let the Hijri line sit down over the
            // dots. The cell now grows with its text and the dots always come after it.
            .heightIn(min = 48.dp)
            .padding(horizontal = 1.dp)
            .background(background, RoundedCornerShape(12.dp))
            .combinedClickable(onClick = onSelect, onLongClick = onLongPress)
            .semantics { contentDescription = described }
            .padding(top = 3.dp, bottom = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(text = ArabicFormat.n(date.dayOfMonth), style = CalTheme.type.dayNumber, color = numberColor)
        if (hijri != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                // The first of Ramadan carries a crescent, drawn rather than typed: it belongs to
                // the day, not to an event, so it is a mark in the Hijri line's own ink and never
                // one of the event colours.
                if (firstOfRamadan) RamadanCrescent(color = hijriColor)
                Text(
                    text = ArabicFormat.n(hijri.day),
                    style = CalTheme.type.hijriDay,
                    color = hijriColor,
                )
            }
        }
        Spacer(Modifier.height(2.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            dotColors.forEach { color ->
                Box(Modifier.size(4.dp).background(if (selected) colors.onAccent else color, CircleShape))
            }
        }
    }
}

/**
 * The crescent on the first of Ramadan: a disc with a bite taken out of it, drawn as pixels so
 * no font decides whether it exists, and with no digit or glyph of any kind riding along.
 */
@Composable
private fun RamadanCrescent(color: Color) {
    Canvas(
        Modifier
            .size(9.dp)
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen),
    ) {
        val radius = size.minDimension / 2f
        drawCircle(color = color, radius = radius, center = center)
        drawCircle(
            color = Color.Black,
            radius = radius * 0.88f,
            center = Offset(center.x + radius * 0.40f, center.y),
            blendMode = BlendMode.Clear,
        )
    }
}

/** What a card is, relative to the clock, in the three states the pill names. */
enum class EventPhase { Past, Live, Soon, Plain }

/**
 * The decision behind the pill, kept out of the composable so it can be checked directly:
 * happening now, starting within the next 24 hours, already over, or none of those.
 */
fun eventPhase(event: CalEvent, now: java.time.Instant?): EventPhase {
    if (now == null || event.isAllDay) return EventPhase.Plain
    val timed = event.timing as? com.temzit.calender.model.Timing.Timed ?: return EventPhase.Plain
    // Instants, not times of day: a nine o'clock meeting three days out is not happening now,
    // which is exactly the mistake a clock time alone makes.
    if (!timed.end.isAfter(now)) return EventPhase.Past
    if (!timed.start.isAfter(now) && timed.end.isAfter(now)) return EventPhase.Live
    if (timed.start.isAfter(now) && timed.start.isBefore(now.plusSeconds(24 * 3600))) return EventPhase.Soon
    return EventPhase.Plain
}

/**
 * The event card: one accent bar, a time column, and the event itself.
 * Tap opens the details, long press opens the action menu.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CalEventCard(
    event: CalEvent,
    calendar: CalendarAccount?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    // When the screen knows the time, a card that has finished says so before it is read: the
    // whole card dims together, which keeps its own contrast ratios and works in both themes and
    // against every calendar colour, and a word beside the title says which it is while both
    // times stay where they were.
    //
    now: java.time.Instant? = null,
) {
    val colors = CalTheme.colors
    val start = event.startTime
    val end = event.endTime
    val phase = eventPhase(event, now)
    val isPast = phase == EventPhase.Past
    val isLive = phase == EventPhase.Live
    val isSoon = phase == EventPhase.Soon
    CalCard(
        modifier = modifier
            .fillMaxWidth()
            .then(if (isPast) Modifier.graphicsLayer(alpha = 0.55f) else Modifier),
        onClick = onClick,
        onLongClick = onLongClick,
    ) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            Box(
                Modifier
                    .width(3.dp)
                    .fillMaxHeight()
                    .background(
                        Color(calendar?.colorArgb ?: event.colorArgb),
                        RoundedCornerShape(topStart = 2.dp, bottomStart = 2.dp),
                    ),
            )
            Row(Modifier.padding(horizontal = Dims.m, vertical = Dims.m).height(IntrinsicSize.Min)) {
                Column(Modifier.width(54.dp)) {
                    if (event.isAllDay) {
                        Text(str(StrKeys.create_20), style = CalTheme.type.time, color = colors.accent, maxLines = 2)
                    } else {
                        Text(
                            text = ArabicFormat.time(event.startTime!!.hour, event.startTime!!.minute),
                            style = CalTheme.type.time,
                            color = colors.textPrimary,
                        )
                        // Both times stay on the row: while she is sitting in a meeting the one
                        // thing she looks at is when it ends, so a state word never takes a time's
                        // place. The word goes beside the title instead.
                        Text(
                            text = ArabicFormat.time(event.endTime!!.hour, event.endTime!!.minute),
                            style = CalTheme.type.time,
                            color = colors.textSecondary,
                        )
                    }
                }
                Spacer(Modifier.width(Dims.m))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = event.title,
                            style = CalTheme.type.titleM,
                            color = colors.textPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (isLive || isSoon || isPast) {
                            Spacer(Modifier.width(Dims.s))
                            Surface(
                                shape = RoundedCornerShape(Dims.pillRadius),
                                color = if (isLive) colors.accentSoft else colors.surfaceSunken,
                            ) {
                                Text(
                                    text = when {
                                        isLive -> str(StrKeys.grid_03)
                                        isSoon -> str(StrKeys.grid_02)
                                        else -> str(StrKeys.grid_01)
                                    },
                                    style = CalTheme.type.caption,
                                    color = if (isLive) colors.accent else colors.textSecondary,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                    if (event.location.isNotEmpty()) {
                        Spacer(Modifier.height(3.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CalIconView(CalIcon.Location, contentDescription = null, tint = colors.textSecondary, size = 13.dp, stroke = 1.6.dp)
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = event.location,
                                style = CalTheme.type.bodySmall,
                                color = colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (calendar != null) {
                            Box(Modifier.size(6.dp).background(Color(calendar.colorArgb), CircleShape))
                            Spacer(Modifier.width(4.dp))
                            Text(calendar.name, style = CalTheme.type.caption, color = colors.textSecondary)
                        }
                        if (event.reminderMinutes.isNotEmpty()) {
                            Spacer(Modifier.width(Dims.s))
                            CalIconView(CalIcon.Bell, contentDescription = null, tint = colors.textSecondary, size = 12.dp, stroke = 1.6.dp)
                            Spacer(Modifier.width(3.dp))
                            Text(
                                text = Reminders.label(event.reminderMinutes.min()),
                                style = CalTheme.type.caption,
                                color = colors.textSecondary,
                            )
                        }
                        if (event.recurrenceRule != null) {
                            Spacer(Modifier.width(Dims.s))
                            CalIconView(CalIcon.Repeat, contentDescription = null, tint = colors.textSecondary, size = 12.dp, stroke = 1.6.dp)
                        }
                    }
                }
            }
        }
    }
}

/** The week strip used by the week view: seven day cells, each with its weekday above. */
