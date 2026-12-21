package com.temzit.calender.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.temzit.calender.calendar.ArabicFormat
import com.temzit.calender.model.CalEvent
import com.temzit.calender.theme.CalTheme
import com.temzit.calender.theme.Dims
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import com.temzit.calender.strings.StrKeys
import com.temzit.calender.strings.str

/** A modal that reuses the calendar's own seven-column grid, so picking a date looks like the month. */
@Composable
fun CalDatePickerDialog(
    initialDate: LocalDate,
    today: LocalDate,
    weekStart: DayOfWeek,
    eventsByDay: Map<LocalDate, List<CalEvent>>,
    calendars: List<com.temzit.calender.model.CalendarAccount> = emptyList(),
    title: String = str(StrKeys.dialogs_18),
    onDismiss: () -> Unit,
    onConfirm: (LocalDate) -> Unit,
) {
    var month by remember { mutableStateOf(YearMonth.from(initialDate)) }
    var picked by remember { mutableStateOf(initialDate) }
    val colors = CalTheme.colors

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(22.dp), color = colors.surface) {
            Column(Modifier.padding(Dims.l)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, style = CalTheme.type.titleL, color = colors.textPrimary)
                    Spacer(Modifier.weight(1f))
                    CalIconButton(CalIcon.Close, onClick = onDismiss, label = str(StrKeys.dialogs_14), tint = colors.textSecondary, size = 32.dp, iconSize = 16.dp)
                }
                Spacer(Modifier.height(Dims.s))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(ArabicFormat.gregorianMonth(month), style = CalTheme.type.titleM, color = colors.textPrimary)
                        Text(ArabicFormat.hijriMonthRange(month), style = CalTheme.type.caption, color = colors.textSecondary)
                    }
                    CalIconButton(CalIcon.Back, onClick = { month = month.minusMonths(1) }, label = str(StrKeys.dialogs_17), tint = colors.textSecondary, size = 36.dp, iconSize = 18.dp)
                    CalIconButton(CalIcon.Forward, onClick = { month = month.plusMonths(1) }, label = str(StrKeys.dialogs_16), tint = colors.textSecondary, size = 36.dp, iconSize = 18.dp)
                }
                Spacer(Modifier.height(Dims.s))
                CalMonthGrid(
                    month = month,
                    selectedDate = picked,
                    today = today,
                    weekStart = weekStart,
                    eventsByDay = eventsByDay,
                    calendars = calendars,
                    onSelectDate = { picked = it },
                    onLongPressDate = { picked = it },
                )
                Spacer(Modifier.height(Dims.m))
                CalDualDate(picked, Modifier.fillMaxWidth())
                Spacer(Modifier.height(Dims.l))
                Row(horizontalArrangement = Arrangement.spacedBy(Dims.m)) {
                    CalButton(str(StrKeys.dialogs_10), onClick = onDismiss, style = CalButtonStyle.Secondary, modifier = Modifier.weight(1f))
                    CalButton(str(StrKeys.dialogs_15), onClick = { onConfirm(picked) }, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

/** Hour and minute picker. Two columns, five-minute steps, no free text. */
@Composable
fun CalTimePickerDialog(
    title: String,
    hour: Int,
    minute: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int, Int) -> Unit,
) {
    var h by remember { mutableStateOf(hour) }
    var m by remember { mutableStateOf(minute) }
    val colors = CalTheme.colors
    val hours = (0..23).toList()
    val minutes = (0..55 step 5).toList()

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(22.dp), color = colors.surface) {
            Column(Modifier.padding(Dims.l)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, style = CalTheme.type.titleL, color = colors.textPrimary)
                    Spacer(Modifier.weight(1f))
                    CalIconButton(CalIcon.Close, onClick = onDismiss, label = str(StrKeys.dialogs_14), tint = colors.textSecondary, size = 32.dp, iconSize = 16.dp)
                }
                Spacer(Modifier.height(Dims.m))
                Text(
                    text = ArabicFormat.time(h, m),
                    style = CalTheme.type.monthTitle.copy(fontSize = 34.sp, lineHeight = 54.sp),
                    color = colors.accent,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(Dims.m))
                Row(Modifier.fillMaxWidth().height(200.dp), horizontalArrangement = Arrangement.spacedBy(Dims.m)) {
                    Column(Modifier.weight(1f)) {
                        Text(str(StrKeys.dialogs_13), style = CalTheme.type.label, color = colors.textSecondary, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                        LazyColumn(Modifier.fillMaxWidth()) {
                            items(hours) { value ->
                                PickerRow(ArabicFormat.hourLabel(value), value == h) { h = value }
                            }
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        Text(str(StrKeys.dialogs_12), style = CalTheme.type.label, color = colors.textSecondary, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                        LazyColumn(Modifier.fillMaxWidth()) {
                            items(minutes) { value ->
                                PickerRow(ArabicFormat.time24(0, value).substringAfter(":"), value == m) { m = value }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(Dims.l))
                Row(horizontalArrangement = Arrangement.spacedBy(Dims.m)) {
                    CalButton(str(StrKeys.dialogs_10), onClick = onDismiss, style = CalButtonStyle.Secondary, modifier = Modifier.weight(1f))
                    CalButton(str(StrKeys.dialogs_11), onClick = { onConfirm(h, m) }, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun PickerRow(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = CalTheme.colors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .background(if (selected) colors.accentSoft else Color.Transparent, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = CalTheme.type.titleM.copy(fontSize = 16.sp, lineHeight = 26.sp),
            color = if (selected) colors.accent else colors.textPrimary,
        )
    }
}

/**
 * The action sheet used by both long-press menus: a scrim and a card of actions.
 * Smallest honest version of "long press opens a list of actions".
 */
@Composable
fun CalActionSheet(
    title: String,
    subtitle: String? = null,
    actions: List<Pair<String, CalIcon?>>,
    onAction: (Int) -> Unit,
    onDismiss: () -> Unit,
    /** The one row that destroys more than it says, drawn in the accent colour. */
    destructiveIndex: Int = -1,
    /**
     * Space kept clear at the bottom, so a sheet drawn over the whole window still sits above the
     * navigation bar instead of covering it: the scrim dims the bar, the card does not hide it.
     */
    bottomInset: androidx.compose.ui.unit.Dp = 0.dp,
) {
    val colors = CalTheme.colors
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.28f)).clickable(onClick = onDismiss)) {
        Column(Modifier.fillMaxWidth().align(Alignment.BottomCenter).padding(bottom = bottomInset)) {
            Surface(
                modifier = Modifier.fillMaxWidth().padding(Dims.m),
                shape = RoundedCornerShape(20.dp),
                color = colors.surface,
            ) {
                Column(Modifier.padding(vertical = Dims.s)) {
                    Column(Modifier.padding(horizontal = Dims.l, vertical = Dims.s)) {
                        Text(title, style = CalTheme.type.titleM, color = colors.textPrimary)
                        if (subtitle != null) {
                            Text(subtitle, style = CalTheme.type.caption, color = colors.textSecondary)
                        }
                    }
                    CalDivider()
                    actions.forEachIndexed { index, pair ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onAction(index) }
                                .padding(horizontal = Dims.l, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val destructive = index == destructiveIndex
                            val tint = if (destructive) colors.accent else colors.textPrimary
                            val icon = pair.second
                            if (icon != null) {
                                CalIconView(icon, contentDescription = null, tint = tint, size = 18.dp)
                                Spacer(Modifier.width(Dims.m))
                            }
                            Text(pair.first, style = CalTheme.type.titleM, color = tint)
                        }
                    }
                }
            }
            CalButton(
                text = str(StrKeys.dialogs_10),
                onClick = onDismiss,
                style = CalButtonStyle.Secondary,
                modifier = Modifier.fillMaxWidth().padding(start = Dims.m, end = Dims.m, bottom = Dims.m),
            )
        }
    }
}

/**
 * The three scopes a recurring event can be edited or deleted in.
 *
 * One sheet for both actions, because the question is the same one: how much of the series does
 * this touch. The all-events row is drawn in the accent colour - it is the only row that changes
 * events the owner is not looking at, and it must not read like the other two.
 */
@Composable
fun CalScopeSheet(
    mode: ScopeSheetMode,
    dateLabel: String,
    onScope: (com.temzit.calender.calendar.EditScope) -> Unit,
    onDismiss: () -> Unit,
) {
    val title = when (mode) {
        ScopeSheetMode.EDIT -> str(StrKeys.dialogs_09)
        ScopeSheetMode.DELETE -> str(StrKeys.dialogs_08)
    }
    val rows = when (mode) {
        ScopeSheetMode.EDIT -> listOf(
            str(StrKeys.dialogs_07) to com.temzit.calender.components.CalIcon.Edit,
            str(StrKeys.dialogs_06) to com.temzit.calender.components.CalIcon.Repeat,
            // The series row is not an arrow like the row above it, and it is not a trash can:
            // editing a series is not deleting it. A calendar page reads as "the whole thing".
            str(StrKeys.dialogs_05) to com.temzit.calender.components.CalIcon.Calendar,
        )
        ScopeSheetMode.DELETE -> listOf(
            str(StrKeys.dialogs_04) to com.temzit.calender.components.CalIcon.Close,
            str(StrKeys.dialogs_03) to com.temzit.calender.components.CalIcon.Repeat,
            str(StrKeys.dialogs_02) to com.temzit.calender.components.CalIcon.Trash,
        )
    }
    CalActionSheet(
        title = title,
        subtitle = str(StrKeys.dialogs_01, dateLabel),
        actions = rows,
        onAction = { index ->
            onScope(
                when (index) {
                    0 -> com.temzit.calender.calendar.EditScope.THIS_ONLY
                    1 -> com.temzit.calender.calendar.EditScope.THIS_AND_FUTURE
                    else -> com.temzit.calender.calendar.EditScope.ALL
                },
            )
        },
        onDismiss = onDismiss,
        destructiveIndex = 2,
    )
}

enum class ScopeSheetMode { EDIT, DELETE }
