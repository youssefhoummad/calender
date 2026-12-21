package com.temzit.calender.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.temzit.calender.calendar.ArabicFormat
import com.temzit.calender.calendar.TimeLayout
import com.temzit.calender.model.CalEvent
import com.temzit.calender.model.CalendarAccount
import com.temzit.calender.model.Timing
import com.temzit.calender.theme.CalTheme
import com.temzit.calender.theme.Dims
import java.time.LocalDate
import java.time.LocalTime
import com.temzit.calender.strings.StrKeys
import com.temzit.calender.strings.str

/**
 * The hour grid shared by the Day view and the Week view.
 *
 * One component, one set of rules: the day view is this grid with a single column, the week view
 * is the same grid with seven (three on a narrow phone). Fixed header of day names and dates,
 * all-day band, then a vertically scrolling 00:00-23:00 grid.
 *
 * Overlap, the current-time marker and the narrow-phone column count are decided by
 * [TimeLayout], not here, so each rule can be checked without rendering.
 */
@Composable
fun CalTimeGrid(
    days: List<LocalDate>,
    eventsFor: (LocalDate) -> List<CalEvent>,
    today: LocalDate,
    now: LocalTime?,
    calendarOf: (String) -> CalendarAccount?,
    onSelectDate: (LocalDate) -> Unit,
    onEventClick: (CalEvent) -> Unit,
    onEventLongClick: (CalEvent) -> Unit,
    onSlotClick: (LocalDate, Int) -> Unit,
    modifier: Modifier = Modifier,
    /** Occurrences that were cancelled, shown only when the owner asks to see them. */
    cancelledFor: (LocalDate) -> List<CalEvent> = { emptyList() },
    hourHeight: Dp = 52.dp,
    scrollToHour: Int = 7,
    /** The Day view already shows the full date above the grid, so it turns this header off. */
    showDayHeader: Boolean = true,
) {
    val colors = CalTheme.colors
    val density = LocalDensity.current
    // Seven hours down, so the grid opens on the working day rather than at midnight.
    val hourPx = hourHeight.value * density.density
    val targetOffset = TimeLayout.openingOffset(hourPx, scrollToHour, Int.MAX_VALUE)
    val scrollState = remember { ScrollState(targetOffset) }
    // A ScrollState built before the grid has been measured can be clamped to what the viewport
    // allows at that moment, which loses the opening position. Applying it once after the first
    // layout makes the opening hour independent of measurement order.
    var scrollApplied by remember { mutableStateOf(false) }
    LaunchedEffect(scrollState) {
        if (!scrollApplied) {
            scrollState.scrollTo(TimeLayout.openingOffset(hourPx, scrollToHour, scrollState.maxValue))
            scrollApplied = true
        }
    }

    // The all-day band: chips laid out across the whole row, not squeezed into their own column.
    val band = remember(days) { TimeLayout.allDayLayout(days) { day -> eventsFor(day) } }
    val bandRows = (band.maxOfOrNull { it.row } ?: -1) + 1

    Column(modifier) {
        // Fixed header: day names and dates. Tapping a day selects it.
        if (showDayHeader) Row(Modifier.fillMaxWidth().padding(bottom = Dims.xs)) {
            Spacer(Modifier.width(GUTTER))
            days.forEach { day ->
                DayHeaderCell(
                    day = day,
                    isToday = day == today,
                    onClick = { onSelectDate(day) },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        if (bandRows > 0) {
            Row(Modifier.fillMaxWidth().padding(bottom = Dims.xs)) {
                Box(
                    Modifier.width(GUTTER).height(ALL_DAY_ROW * bandRows),
                    contentAlignment = Alignment.TopEnd,
                ) {
                    Text(
                        str(StrKeys.create_20),
                        style = CalTheme.type.caption.copy(fontSize = 9.sp, lineHeight = 14.sp, textAlign = TextAlign.End),
                        color = colors.textSecondary,
                        maxLines = 2,
                        modifier = Modifier.padding(end = 2.dp, top = 2.dp),
                    )
                }
                BoxWithConstraints(Modifier.weight(1f).height(ALL_DAY_ROW * bandRows)) {
                    val columnWidth = maxWidth / days.size.toFloat()
                    band.forEach { placement ->
                        AllDayChip(
                            event = placement.event,
                            calendar = calendarOf(placement.event.calendarId),
                            onClick = { onEventClick(placement.event) },
                            modifier = Modifier
                                .offset(x = columnWidth * placement.startIndex, y = ALL_DAY_ROW * placement.row)
                                .width(columnWidth * placement.span - 2.dp),
                        )
                    }
                }
            }
        }

        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.divider))

        Row(Modifier.fillMaxWidth().weight(1f)) {
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .verticalScroll(scrollState),
            ) {
                Row(Modifier.height(hourHeight * 24)) {
                    // The hour ruler. It scrolls with the grid, so a label always sits on its line.
                    Column(Modifier.width(GUTTER).fillMaxHeight()) {
                        for (hour in 0..23) {
                            val isNowHour = days.any { it == today } && now?.hour == hour
                            Box(Modifier.height(hourHeight).fillMaxWidth(), contentAlignment = Alignment.TopEnd) {
                                Text(
                                    ArabicFormat.hourLabel(hour),
                                    style = CalTheme.type.caption.copy(fontSize = 10.sp, lineHeight = 16.sp),
                                    color = if (isNowHour) colors.accent else colors.textSecondary,
                                    modifier = Modifier.padding(end = Dims.xs, top = 1.dp),
                                )
                            }
                        }
                    }
                    Row(Modifier.weight(1f).fillMaxHeight()) {
                        days.forEach { day ->
                            DayColumn(
                                modifier = Modifier.weight(1f),
                                day = day,
                                cancelled = cancelledFor(day),
                                events = eventsFor(day),
                                today = today,
                                now = now,
                                calendarOf = calendarOf,
                                hourHeight = hourHeight,
                                onEventClick = onEventClick,
                                onEventLongClick = onEventLongClick,
                                onSlotClick = onSlotClick,
                            )
                        }
                    }
                }
            }
        }
    }
}

private val GUTTER = 44.dp
private val ALL_DAY_ROW = 22.dp

@Composable
private fun DayHeaderCell(
    day: LocalDate,
    isToday: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = CalTheme.colors
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(Dims.s))
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            ArabicFormat.weekdayName(day.dayOfWeek, short = true),
            style = CalTheme.type.caption,
            color = if (isToday) colors.accent else colors.textSecondary,
            maxLines = 1,
        )
        Box(
            modifier = Modifier
                .height(26.dp)
                .width(26.dp)
                .clip(CircleShape)
                .background(if (isToday) colors.accent else Color.Transparent),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "${day.dayOfMonth}",
                style = CalTheme.type.dayNumber,
                color = if (isToday) colors.onAccent else colors.textPrimary,
            )
        }
    }
}

@Composable
private fun AllDayChip(
    event: CalEvent,
    calendar: CalendarAccount?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = CalTheme.colors
    val tint = Color((calendar?.colorArgb ?: event.colorArgb).toInt())
    Row(
        modifier = modifier
            .height(ALL_DAY_ROW - 2.dp)
            .padding(bottom = 2.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(tint.copy(alpha = if (colors.isDark) 0.26f else 0.18f))
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(3.dp).fillMaxHeight().background(tint))
        Text(
            event.title,
            style = CalTheme.type.caption.copy(fontSize = 10.sp, lineHeight = 16.sp),
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}

@Composable
private fun DayColumn(
    modifier: Modifier = Modifier,
    day: LocalDate,
    cancelled: List<CalEvent> = emptyList(),
    events: List<CalEvent>,
    today: LocalDate,
    now: LocalTime?,
    calendarOf: (String) -> CalendarAccount?,
    hourHeight: Dp,
    onEventClick: (CalEvent) -> Unit,
    onEventLongClick: (CalEvent) -> Unit,
    onSlotClick: (LocalDate, Int) -> Unit,
) {
    val colors = CalTheme.colors
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    // Cancelled occurrences take part in the overlap layout, so a ghost gets its own column
    // instead of sitting under a live event that happens at the same time.
    val ghosts = remember(cancelled) { cancelled.map { it.id }.toSet() }
    val slots = remember(events, cancelled, day) { TimeLayout.layout(events + cancelled, day) }
    val nowMinute = now?.let { TimeLayout.nowMarkerMinute(day, today, it) }
    val hourPx = with(LocalDensity.current) { hourHeight.toPx() }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxHeight()
            .drawBehind {
                // Hour lines, and a lighter line at each half hour.
                for (hour in 1..23) {
                    val y = hour * hourPx
                    drawLine(colors.divider, Offset(0f, y), Offset(size.width, y), 1f)
                }
                for (hour in 0..23) {
                    val y = hour * hourPx + hourPx / 2f
                    drawLine(colors.divider.copy(alpha = 0.45f), Offset(0f, y), Offset(size.width, y), 1f)
                }
                // The line between two days.
                drawLine(colors.divider, Offset(0f, 0f), Offset(0f, size.height), 1f)
            }
            // Tapping an empty part of a day opens the form at that hour (document 3.2).
            .pointerInput(day, hourPx) {
                detectTapGestures { offset ->
                    val hour = (offset.y / hourPx).toInt().coerceIn(0, 23)
                    onSlotClick(day, hour)
                }
            },
    ) {
        val columnWidth = maxWidth
        slots.forEach { slot ->
            val laneWidth = columnWidth / slot.lanes
            val rawHeight = hourHeight * (slot.durationMinutes / 60f) - 2.dp
            // A zero-length event is allowed by the form, so a block never collapses to nothing.
            val blockHeight = if (rawHeight < MIN_BLOCK) MIN_BLOCK else rawHeight
            if (slot.event.id in ghosts) {
                GhostBlock(
                    event = slot.event,
                    height = blockHeight,
                    width = laneWidth - 2.dp,
                    modifier = Modifier.offset(
                        x = laneWidth * slot.lane + 1.dp,
                        y = hourHeight * (slot.startMinute / 60f) + 1.dp,
                    ),
                )
            } else TimeBlock(
                event = slot.event,
                calendar = calendarOf(slot.event.calendarId),
                height = blockHeight,
                width = laneWidth - 2.dp,
                onClick = { onEventClick(slot.event) },
                onLongClick = { onEventLongClick(slot.event) },
                modifier = Modifier.offset(
                    x = laneWidth * slot.lane + 1.dp,
                    y = hourHeight * (slot.startMinute / 60f) + 1.dp,
                ),
            )
        }

        if (nowMinute != null) {
            Box(
                Modifier.fillMaxSize().drawWithContent {
                    drawContent()
                    val y = nowMinute / 60f * hourPx
                    drawLine(colors.accent, Offset(0f, y), Offset(size.width, y), 1.5.dp.toPx())
                    // The dot sits on the ruler side of today's column, as in the reference images.
                    val x = if (rtl) size.width - 2.dp.toPx() else 2.dp.toPx()
                    drawCircle(colors.accent, radius = 3.dp.toPx(), center = Offset(x, y))
                },
            )
        }
    }
}

private val MIN_BLOCK = 20.dp

/**
 * One event on the grid. Its height is the event's duration, its width is one lane of its
 * overlap cluster, and its content degrades with the height instead of being cut mid-glyph:
 * title and time when there is room, title alone when there is less, the colour bar alone when
 * there is almost nothing.
 */
/** A cancelled occurrence: an outline where it would have been, marked as cancelled. */
@Composable
private fun GhostBlock(event: CalEvent, height: Dp, width: Dp, modifier: Modifier = Modifier) {
    val colors = CalTheme.colors
    Row(
        modifier = modifier
            .width(width)
            .height(height)
            .clip(RoundedCornerShape(6.dp))
            .background(colors.surfaceSunken.copy(alpha = 0.55f))
            .border(1.dp, colors.textSecondary.copy(alpha = 0.6f), RoundedCornerShape(6.dp)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            // Below ~40dp there is no room for a word, so the outline alone marks it cancelled.
            if (width < 40.dp) "" else if (width < 96.dp) str(StrKeys.timegrid_02) else str(StrKeys.timegrid_01, event.title),
            style = CalTheme.type.caption.copy(fontSize = 10.sp, lineHeight = 16.sp),
            color = colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun TimeBlock(
    event: CalEvent,
    calendar: CalendarAccount?,
    height: Dp,
    width: Dp,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = CalTheme.colors
    val tint = Color((calendar?.colorArgb ?: event.colorArgb).toInt())
    // Text only where it can be read. In a seven-column week an overlap lane can be 14dp wide,
    // and a clipped glyph is worse than a clean colour bar.
    val showTitle = height >= 20.dp && width >= 64.dp
    val showTime = height >= 40.dp && width >= 96.dp
    Row(
        modifier = modifier
            .width(width)
            .height(height)
            .clip(RoundedCornerShape(6.dp))
            .background(tint.copy(alpha = if (colors.isDark) 0.24f else 0.16f))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Box(Modifier.width(3.dp).fillMaxHeight().background(tint))
        if (showTitle) {
            Column(Modifier.padding(horizontal = 5.dp, vertical = 2.dp)) {
                Text(
                    event.title,
                    style = CalTheme.type.label.copy(fontSize = 12.sp, lineHeight = 19.sp),
                    color = colors.textPrimary,
                    maxLines = if (showTime) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (showTime) {
                    Text(
                        // One forced-LTR run, so 10:00 – 11:30 never renders as 11:30 – 10:00.
                        "${event.startTime?.let { ArabicFormat.time(it.hour, it.minute) } ?: ""} – " +
                            (event.endTime?.let { ArabicFormat.time(it.hour, it.minute) } ?: ""),
                        style = CalTheme.type.caption.copy(
                            fontSize = 10.sp,
                            lineHeight = 16.sp,
                            textDirection = if (ArabicFormat.timeRunsLtr()) TextDirection.Ltr else TextDirection.ContentOrRtl,
                        ),
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
