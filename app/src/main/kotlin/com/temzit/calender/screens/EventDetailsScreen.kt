package com.temzit.calender.screens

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.temzit.calender.calendar.ArabicFormat
import com.temzit.calender.calendar.EventTimeRules
import com.temzit.calender.components.CalScopeSheet
import com.temzit.calender.components.ScopeSheetMode
import com.temzit.calender.components.CalButton
import com.temzit.calender.components.CalButtonStyle
import com.temzit.calender.components.CalCard
import com.temzit.calender.components.CalDivider
import com.temzit.calender.components.CalDualDate
import com.temzit.calender.components.CalIcon
import com.temzit.calender.components.CalIconButton
import com.temzit.calender.components.CalMenu
import com.temzit.calender.components.CalRowItem
import com.temzit.calender.components.CalTopBar
import com.temzit.calender.model.CalEvent
import com.temzit.calender.model.Recurrence
import com.temzit.calender.model.Reminders
import com.temzit.calender.state.TaqwimState
import com.temzit.calender.theme.CalTheme
import com.temzit.calender.theme.Dims
import java.time.LocalDateTime
import com.temzit.calender.strings.StrKeys
import com.temzit.calender.strings.str

@Composable
fun EventDetailsScreen(
    state: TaqwimState,
    eventId: String,
    onBack: () -> Unit,
    onEdit: (String) -> Unit,
    onDelete: (String) -> Unit,
) {
    val event = state.resolve(eventId)
    if (event == null) {
        Box(Modifier.fillMaxSize())
        return
    }
    val colors = CalTheme.colors
    var menuOpen by remember { mutableStateOf(false) }
    var scopeMode by remember { mutableStateOf<ScopeSheetMode?>(null) }

    Column(Modifier.fillMaxSize()) {
        CalTopBar(
            title = str(StrKeys.details_07),
            onBack = onBack,
            actions = {
                Box {
                    CalIconButton(CalIcon.More, onClick = { menuOpen = true }, label = str(StrKeys.details_06))
                    CalMenu(
                        expanded = menuOpen,
                        onDismiss = { menuOpen = false },
                        items = listOf(
                            str(StrKeys.home_04) to { onEdit(event.id) },
                            str(StrKeys.home_01) to {
                                menuOpen = false
                                if (state.isRecurring(event.id)) scopeMode = ScopeSheetMode.DELETE else onDelete(event.id)
                            },
                        ),
                    )
                }
            },
        )
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Dims.screenPadding),
        ) {
            CalCard(Modifier.fillMaxWidth()) {
                Column {
                    Box(
                        Modifier.fillMaxWidth().height(4.dp)
                            .background(Color(state.calendar(event.calendarId)?.colorArgb ?: event.colorArgb)),
                    )
                    Column(Modifier.padding(Dims.l).fillMaxWidth()) {
                        CalDualDate(event.date, withYear = true)
                        Spacer(Modifier.height(Dims.s))
                        Text(event.title, style = CalTheme.type.titleL.copy(fontSize = 21.sp, lineHeight = 34.sp), color = colors.textPrimary)
                        Spacer(Modifier.height(Dims.m))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (event.isAllDay) {
                                Text(str(StrKeys.create_20), style = CalTheme.type.titleM, color = colors.accent)
                            } else {
                                // One run, forced LTR: the range reads 09:30 – 10:30 as a clock does,
                                // and bidi cannot swap the two ends around it.
                                Text(
                                    text = ArabicFormat.time(event.startTime!!.hour, event.startTime!!.minute) +
                                        " – " + ArabicFormat.time(event.endTime!!.hour, event.endTime!!.minute),
                                    style = CalTheme.type.titleM.copy(fontSize = 17.sp, textDirection = if (ArabicFormat.timeRunsLtr()) androidx.compose.ui.text.style.TextDirection.Ltr else androidx.compose.ui.text.style.TextDirection.ContentOrRtl),
                                    color = colors.textPrimary,
                                )
                                Spacer(Modifier.width(Dims.s))
                                Text(
                                    text = EventTimeRules.durationLabel(
                                        (event.timing as com.temzit.calender.model.Timing.Timed).start,
                                        (event.timing as com.temzit.calender.model.Timing.Timed).end,
                                    ),
                                    style = CalTheme.type.caption,
                                    color = colors.textSecondary,
                                    modifier = Modifier
                                        .background(colors.surfaceSunken, RoundedCornerShape(Dims.pillRadius))
                                        .padding(horizontal = Dims.s, vertical = 3.dp),
                                )
                            }
                        }
                        if (!event.isAllDay) {
                            Spacer(Modifier.height(6.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CalIconViewSmall(CalIcon.Clock, colors.textSecondary)
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = EventTimeRules.zoneLabel(event.timeZone, (event.timing as com.temzit.calender.model.Timing.Timed).start),
                                    style = CalTheme.type.caption,
                                    color = colors.textSecondary,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(Dims.m))
            CalCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = Dims.l)) {
                    if (event.location.isNotEmpty()) {
                        // A tap opens the address in a maps app; when none can take it, the address
                        // is copied and said so, rather than a tap that does nothing.
                        val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (!com.temzit.calender.data.LocationBridge.open(event.location)) {
                                        clipboard.setText(androidx.compose.ui.text.AnnotatedString(event.location))
                                        state.snackbar = TaqwimState.Snackbar(str(StrKeys.details_05, event.location))
                                    }
                                },
                        ) {
                            CalRowItem(label = str(StrKeys.create_24), value = event.location, icon = CalIcon.Location)
                        }
                        CalDivider()
                    }
                    Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        CalIconViewSmall(CalIcon.Month, colors.textSecondary)
                        Spacer(Modifier.width(Dims.m))
                        Text(str(StrKeys.create_14), style = CalTheme.type.bodySmall, color = colors.textSecondary)
                        Spacer(Modifier.weight(1f))
                        val calendar = state.calendar(event.calendarId)
                        if (calendar != null) {
                            Box(Modifier.size(8.dp).background(Color(calendar.colorArgb), CircleShape))
                            Spacer(Modifier.width(6.dp))
                            Text(calendar.name, style = CalTheme.type.titleM, color = colors.textPrimary)
                        }
                    }
                    CalDivider()
                    // Every reminder the event carries, not just the first one: the form can
                    // set several and the details screen has to show what was set.
                    CalRowItem(
                        label = str(StrKeys.create_11),
                        value = Reminders.summary(event.reminderMinutes),
                        icon = CalIcon.Bell,
                        onClick = { onEdit(event.id) },
                    )
                    CalDivider()
                    CalRowItem(
                        label = str(StrKeys.create_09),
                        value = Recurrence.from(event.recurrenceRule).label,
                        icon = CalIcon.Repeat,
                    )
                }
            }

            if (event.notes.isNotEmpty()) {
                Spacer(Modifier.height(Dims.m))
                CalCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(Dims.l)) {
                        Text(str(StrKeys.create_08), style = CalTheme.type.label, color = colors.textSecondary)
                        Spacer(Modifier.height(6.dp))
                        Text(event.notes, style = CalTheme.type.body, color = colors.textPrimary)
                    }
                }
            }

            Spacer(Modifier.height(Dims.m))
            Column(Modifier.padding(horizontal = Dims.xs)) {
                StampLine(str(StrKeys.details_04), stamp(event, event.createdAt))
                StampLine(str(StrKeys.details_03), stamp(event, event.updatedAt))
            }

            Spacer(Modifier.height(Dims.l))
            Row(horizontalArrangement = Arrangement.spacedBy(Dims.m)) {
                CalButton(str(StrKeys.details_02), onClick = { onEdit(event.id) }, style = CalButtonStyle.Secondary, icon = CalIcon.Edit, modifier = Modifier.weight(1f))
                CalButton(
                    str(StrKeys.details_01),
                    onClick = {
                        if (state.isRecurring(event.id)) scopeMode = ScopeSheetMode.DELETE else onDelete(event.id)
                    },
                    style = CalButtonStyle.Danger,
                    icon = CalIcon.Trash,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(Dims.xxl))
        }
    }

    scopeMode?.let { mode ->
        CalScopeSheet(
            mode = mode,
            dateLabel = ArabicFormat.gregorianMedium(event.date),
            onScope = { scope ->
                scopeMode = null
                state.deleteScoped(event.id, scope)
                onBack()
            },
            onDismiss = { scopeMode = null },
        )
    }
}

/**
 * Label in Arabic, value as its own LTR run. Keeping the timestamp out of the Arabic
 * paragraph is what stops bidi from pushing the comma and the time to odd places.
 */
@Composable
private fun StampLine(label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = CalTheme.type.caption, color = CalTheme.colors.textSecondary)
        Spacer(Modifier.width(4.dp))
        Text(
            text = value,
            style = CalTheme.type.caption,
            color = CalTheme.colors.textSecondary,
        )
    }
}

@Composable
private fun CalIconViewSmall(icon: CalIcon, tint: Color) {
    com.temzit.calender.components.CalIconView(icon = icon, contentDescription = null, tint = tint, size = 16.dp, stroke = 1.6.dp)
}

private fun stamp(event: CalEvent, instant: java.time.Instant): String {
    val local: LocalDateTime = LocalDateTime.ofInstant(instant, event.timeZone)
    // U+060C ARABIC COMMA, written as an escape so no editor can turn it into a Latin comma.
    val comma = '\u060C'
    return "${local.dayOfMonth} ${ArabicFormat.gregorianMonthName(local.monthValue)} ${local.year}$comma ${ArabicFormat.time(local.hour, local.minute)}"
}
