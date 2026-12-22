package com.temzit.calender.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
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
import com.temzit.calender.alerts.AlarmBridge
import com.temzit.calender.alerts.AlertChain
import com.temzit.calender.alerts.AlertPermission
import com.temzit.calender.alerts.AlertSound
import com.temzit.calender.alerts.AlertState
import com.temzit.calender.alerts.ExactState
import com.temzit.calender.alerts.AlertText
import com.temzit.calender.alerts.LocalAlarms
import com.temzit.calender.alerts.TonePreview
import com.temzit.calender.alerts.ToneSelection
import com.temzit.calender.data.LocalBackup
import com.temzit.calender.BuildInfo
import com.temzit.calender.calendar.ArabicFormat
import com.temzit.calender.calendar.EventTimeRules
import com.temzit.calender.components.CalActionSheet
import com.temzit.calender.components.CalButton
import com.temzit.calender.components.CalButtonStyle
import com.temzit.calender.components.CalCard
import com.temzit.calender.components.CalChip
import com.temzit.calender.components.CalChipRow
import com.temzit.calender.components.CalDivider
import com.temzit.calender.components.CalDualDate
import com.temzit.calender.components.CalEmptyState
import com.temzit.calender.components.CalEventCard
import com.temzit.calender.components.CalField
import com.temzit.calender.components.CalIcon
import com.temzit.calender.components.CalIconView
import com.temzit.calender.components.CalSegmented
import com.temzit.calender.components.CalTopBar
import com.temzit.calender.model.CalEvent
import com.temzit.calender.model.Route
import com.temzit.calender.state.TaqwimState
import com.temzit.calender.theme.CalTheme
import com.temzit.calender.theme.Dims
import java.time.DayOfWeek
import java.time.LocalDate
import com.temzit.calender.strings.StrKeys
import com.temzit.calender.strings.str

/**
 * Live search: every keystroke filters title, location and notes, and the chips narrow it to
 * one calendar. The chips come from the calendars that exist, so a calendar she creates shows
 * up here without a code change.
 */
@OptIn(ExperimentalLayoutApi::class)
/** Agenda: every upcoming event, grouped by day, with the dual date as the group header. */
@Composable
fun AgendaScreen(state: TaqwimState) {
    val colors = CalTheme.colors
    val shown = state.agendaEvents()
    // groupBy keeps the order the state returned: ahead first, then what has happened.
    val grouped = shown.groupBy { it.date }
    Column(Modifier.fillMaxSize()) {
        CalTopBar(title = str(StrKeys.other_80))
        // Her four filters, one scrolling row like the calendar chips. «كل التقاويم» is the
        // default and shows everything; the pills on the cards are unchanged.
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = Dims.screenPadding)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(Dims.s),
        ) {
            com.temzit.calender.model.AgendaFilter.entries.forEach { filter ->
                CalChip(
                    text = filter.label,
                    selected = state.agendaFilter == filter,
                    onClick = { state.agendaFilter = filter },
                )
            }
        }
        Spacer(Modifier.height(Dims.s))
        if (shown.isEmpty()) {
            CalEmptyState(
                when (state.agendaFilter) {
                    com.temzit.calender.model.AgendaFilter.Past -> str(StrKeys.other_79)
                    com.temzit.calender.model.AgendaFilter.Soon -> str(StrKeys.other_78)
                    com.temzit.calender.model.AgendaFilter.Upcoming -> str(StrKeys.other_77)
                    com.temzit.calender.model.AgendaFilter.All -> str(StrKeys.other_76)
                },
                when (state.agendaFilter) {
                    com.temzit.calender.model.AgendaFilter.All -> str(StrKeys.other_75)
                    else -> str(StrKeys.other_74)
                },
            )
        } else {
            LazyColumn(contentPadding = PaddingValues(bottom = Dims.xxl)) {
                grouped.forEach { (day, events) ->
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = Dims.screenPadding, vertical = Dims.m),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CalDualDate(day, Modifier.weight(1f))
                            Text(eventCountLabel(events.size), style = CalTheme.type.label, color = colors.textSecondary)
                        }
                    }
                    items(events, key = { it.id }) { event ->
                        CalEventCard(
                            event = event,
                            calendar = state.calendar(event.calendarId),
                            now = state.nowInstant(),
                            onClick = { state.openDetails(event.id) },
                            onLongClick = { state.openDetails(event.id) },
                            modifier = Modifier.padding(horizontal = Dims.screenPadding, vertical = Dims.xs),
                        )
                    }
                }
            }
        }
    }
}

/** Settings: theme, week start, which calendars are shown, and the storage facts. */
@Composable
@OptIn(ExperimentalLayoutApi::class)
fun SettingsScreen(state: TaqwimState, onRequestCalendarPermission: (() -> Unit)? = null) {
    val colors = CalTheme.colors
    // Read once, at composition, so the tone chips can call into the platform from a click.
    val alarmsBridge = LocalAlarms.current
    // One preview player per screen: leaving the settings stops it with the composition.
    val tonePreview = remember(alarmsBridge) { TonePreview(alarmsBridge?.tonePlayer()) }
    val weekStarts = listOf(DayOfWeek.MONDAY, DayOfWeek.SUNDAY, DayOfWeek.SATURDAY)
    // A confirmation is modal, so its state lives in the state holder and the sheet is drawn by the
    // shell above every screen, bar included. Inside a LazyColumn item a full-size sheet is measured
    // against the item's slot and lands in the list as a block; inside a screen it cannot cover the
    // bar, which the shell draws outside the screen's area.
    val backupBridge = LocalBackup.current
    Column(Modifier.fillMaxSize()) {
        CalTopBar(title = str(StrKeys.other_73))
        LazyColumn(contentPadding = PaddingValues(bottom = Dims.xxl)) {
            item {
                Column(Modifier.fillMaxWidth().padding(horizontal = Dims.screenPadding, vertical = Dims.xs)) {
                    Text(
                        str(StrKeys.other_60),
                        style = CalTheme.type.titleM,
                        color = colors.textPrimary,
                        modifier = Modifier.padding(start = Dims.s, bottom = Dims.xs),
                    )
                    CalCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(Dims.l)) {
            Column(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth()) {
                    // «المظهر» is the card; «سمة التطبيق» is what the switch under it changes.
                    Text(str(StrKeys.other_100), style = CalTheme.type.label, color = colors.textSecondary)
                    Spacer(Modifier.height(Dims.s))
                    val modes = listOf("light", "dark", "auto")
                    CalSegmented(
                        options = listOf(str(StrKeys.other_59), str(StrKeys.other_58), str(StrKeys.other_57)),
                        selectedIndex = modes.indexOf(state.themeMode).coerceAtLeast(0),
                        onSelect = { state.themeMode = modes[it] },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
                        CalDivider(Modifier.padding(vertical = Dims.s))
            Column(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth()) {
                    Text(str(StrKeys.other_56), style = CalTheme.type.label, color = colors.textSecondary)
                    Spacer(Modifier.height(Dims.s))
                    // Dot-only swatches: six colours visible at once, no scrolling. The dot
                    // is the preset's own accent for the mode on screen, so a colour that
                    // reads badly in dark shows as it is.
                    com.temzit.calender.components.AccentSwatches(
                        selected = state.accentKey,
                        dark = colors.isDark,
                        onSelect = { state.accentKey = it },
                    )
                    Spacer(Modifier.height(Dims.s))
                    Text(
                        com.temzit.calender.theme.Accents.fromKey(state.accentKey).label,
                        style = CalTheme.type.bodySmall,
                        color = colors.textPrimary,
                    )
                    Spacer(Modifier.height(Dims.xs))
                    Text(
                        str(StrKeys.other_55),
                        style = CalTheme.type.caption,
                        color = colors.textSecondary,
                    )
                }
            }
                        }
                    }
                }
            }
            item {
                Column(Modifier.fillMaxWidth().padding(horizontal = Dims.screenPadding, vertical = Dims.xs)) {
                    Text(
                        str(StrKeys.other_89),
                        style = CalTheme.type.titleM,
                        color = colors.textPrimary,
                        modifier = Modifier.padding(start = Dims.s, bottom = Dims.xs),
                    )
                    CalCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(Dims.l)) {
            Column(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth()) {
                    Text(str(StrKeys.other_54), style = CalTheme.type.label, color = colors.textSecondary)
                    Spacer(Modifier.height(Dims.s))
                    CalSegmented(
                        options = weekStarts.map { ArabicFormat.weekdayName(it) },
                        selectedIndex = weekStarts.indexOf(state.weekStart).coerceAtLeast(0),
                        onSelect = { state.weekStart = weekStarts[it] },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
                        CalDivider(Modifier.padding(vertical = Dims.s))
            Column(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            str(StrKeys.other_42),
                            style = CalTheme.type.label,
                            color = colors.textPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        CalSegmented(
                            options = listOf(str(StrKeys.other_41), str(StrKeys.other_40)),
                            selectedIndex = if (state.showWeekNumbers) 0 else 1,
                            onSelect = { state.showWeekNumbers = it == 0 },
                        )
                    }
                    Spacer(Modifier.height(Dims.xs))
                    Text(
                        str(StrKeys.other_39),
                        style = CalTheme.type.caption,
                        color = colors.textSecondary,
                    )
                }
            }
                        CalDivider(Modifier.padding(vertical = Dims.s))
            Column(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            str(StrKeys.other_47),
                            style = CalTheme.type.label,
                            color = colors.textPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        CalSegmented(
                            options = listOf(str(StrKeys.other_46), str(StrKeys.other_45)),
                            selectedIndex = if (state.use24Hour) 0 else 1,
                            onSelect = { state.use24Hour = it == 0 },
                        )
                    }
                }
            }
                        CalDivider(Modifier.padding(vertical = Dims.s))
            val durations = listOf(30, 45, 60, 90)
            Column(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth()) {
                    Text(str(StrKeys.other_44), style = CalTheme.type.label, color = colors.textSecondary)
                    Spacer(Modifier.height(Dims.s))
                    CalSegmented(
                        options = durations.map { ArabicFormat.minutesCount(it) },
                        selectedIndex = durations.indexOf(state.defaultDuration).coerceAtLeast(0),
                        onSelect = { state.defaultDuration = durations[it] },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
                        CalDivider(Modifier.padding(vertical = Dims.s))
            Column(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth()) {
                    // The zone the events are read and written in. It is the phone's, reported here
                    // with the other time settings rather than buried in the about card.
                    SettingRow(str(StrKeys.other_11), EventTimeRules.zoneLabel(state.deviceZone, java.time.Instant.now()))
                }
            }
                        }
                    }
                }
            }
            item {
                Column(Modifier.fillMaxWidth().padding(horizontal = Dims.screenPadding, vertical = Dims.xs)) {
                    Text(
                        str(StrKeys.other_53),
                        style = CalTheme.type.titleM,
                        color = colors.textPrimary,
                        modifier = Modifier.padding(start = Dims.s, bottom = Dims.xs),
                    )
                    CalCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(Dims.l)) {
            Column(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            str(StrKeys.other_53),
                            style = CalTheme.type.label,
                            color = colors.textPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        CalSegmented(
                            options = listOf(str(StrKeys.other_52), str(StrKeys.other_51)),
                            selectedIndex = if (state.showHijri) 0 else 1,
                            onSelect = { state.showHijri = it == 0 },
                        )
                    }
                    Spacer(Modifier.height(Dims.s))
                    // The method and the adjustment live on their own screen, with a preview:
                    // a conversion choice is abstract until it is a date she recognises.
                    CalButton(
                        text = str(StrKeys.other_50),
                        onClick = { state.route = com.temzit.calender.model.Route.Hijri },
                        style = CalButtonStyle.Secondary,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
                        CalDivider(Modifier.padding(vertical = Dims.s))
            val offsets = listOf(-2, -1, 0, 1, 2)
            Column(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth()) {
                    Text(str(StrKeys.other_49), style = CalTheme.type.label, color = colors.textSecondary)
                    Spacer(Modifier.height(Dims.s))
                    CalSegmented(
                        options = offsets.map {
                            val label = when {
                                it == 0 -> ArabicFormat.n(0)
                                it > 0 -> "+" + ArabicFormat.n(it)
                                else -> "−" + ArabicFormat.n(-it)
                            }
                            // A sign in front of an Arabic-Indic number is a neutral character
                            // and would land on the wrong side in an RTL run: isolate the label.
                            "\u202A" + label + "\u202C"
                        },
                        selectedIndex = offsets.indexOf(state.hijriOffset).coerceAtLeast(0),
                        onSelect = { state.hijriOffset = offsets[it] },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(Dims.xs))
                    Text(
                        str(StrKeys.other_48),
                        style = CalTheme.type.caption,
                        color = colors.textSecondary,
                    )
                }
            }
                        }
                    }
                }
            }
            item {
                Column(Modifier.fillMaxWidth().padding(horizontal = Dims.screenPadding, vertical = Dims.xs)) {
                    Text(
                        str(StrKeys.other_90),
                        style = CalTheme.type.titleM,
                        color = colors.textPrimary,
                        modifier = Modifier.padding(start = Dims.s, bottom = Dims.xs),
                    )
                    CalCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(Dims.l)) {
            val reminders = listOf(-1, 10, 30, 60, 1440)
            val labels = reminders.map { ArabicFormat.reminderLabel(it) }
            Column(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth()) {
                    Text(str(StrKeys.other_43), style = CalTheme.type.label, color = colors.textSecondary)
                    Spacer(Modifier.height(Dims.s))
                    CalSegmented(
                        options = labels,
                        selectedIndex = reminders.indexOf(state.defaultReminder).let { if (it < 0) 0 else it },
                        onSelect = { state.defaultReminder = reminders[it] },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
                        CalDivider(Modifier.padding(vertical = Dims.s))
            Column(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth()) {
                    Text(str(StrKeys.other_20), style = CalTheme.type.label, color = colors.textSecondary)
                    Spacer(Modifier.height(Dims.s))
                    CalChipRow {
                        AlertSound.entries.forEach { tone ->
                            CalChip(
                                text = tone.label,
                                selected = state.alertSound == tone,
                                onClick = {
                                    // Selects it, moves the reminders to its channel, and
                                    // plays it once so she hears the choice before leaving.
                                    ToneSelection.tap(state, tone, alarmsBridge, tonePreview)
                                },
                            )
                        }
                    }
                    Spacer(Modifier.height(Dims.s))
                    Text(
                        str(StrKeys.other_19),
                        style = CalTheme.type.caption,
                        color = colors.textSecondary,
                    )
                }
            }
                        CalDivider(Modifier.padding(vertical = Dims.s))
            Column(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            str(StrKeys.other_18),
                            style = CalTheme.type.label,
                            color = colors.textPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        // The same on/off control every other setting on this screen uses, rather
                        // than a platform switch that would be the only one of its kind here.
                        CalSegmented(
                            options = listOf(str(StrKeys.other_17), str(StrKeys.other_16)),
                            selectedIndex = if (state.repeatAlerts) 0 else 1,
                            onSelect = { index ->
                                state.repeatAlerts = index == 0
                                // Off also cancels a chain that is already running.
                                alarmsBridge?.applyRepeat()
                            },
                        )
                    }
                    Spacer(Modifier.height(Dims.s))
                    Text(
                        if (state.repeatAlerts) AlertChain.onSummary() else AlertChain.offSummary(),
                        style = CalTheme.type.bodySmall,
                        color = colors.textPrimary,
                    )
                    Spacer(Modifier.height(Dims.xs))
                    Text(
                        if (state.repeatAlerts) AlertChain.body() else AlertChain.offBody(),
                        style = CalTheme.type.caption,
                        color = colors.textSecondary,
                    )
                }
            }
                        }
                    }
                }
            }
            item {
                Column(Modifier.fillMaxWidth().padding(horizontal = Dims.screenPadding, vertical = Dims.xs)) {
                    Text(
                        str(StrKeys.other_13),
                        style = CalTheme.type.titleM,
                        color = colors.textPrimary,
                        modifier = Modifier.padding(start = Dims.s, bottom = Dims.xs),
                    )
                    CalCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(Dims.l)) {
            Column(Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { state.route = Route.Calendars }
                        .padding(horizontal = Dims.l, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CalIconView(CalIcon.Calendar, contentDescription = null, tint = colors.textSecondary, size = 18.dp)
                    Spacer(Modifier.width(Dims.m))
                    Text(str(StrKeys.other_14), style = CalTheme.type.titleM, color = colors.textPrimary)
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = ArabicFormat.calendarsCount(state.calendars.size),
                        style = CalTheme.type.caption,
                        color = colors.textSecondary,
                    )
                    Spacer(Modifier.width(Dims.s))
                    CalIconView(CalIcon.Forward, contentDescription = null, tint = colors.textSecondary, size = 16.dp)
                }
            }
                        CalDivider(Modifier.padding(vertical = Dims.s))
            Column(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth()) {
                    Text(str(StrKeys.other_13), style = CalTheme.type.label, color = colors.textSecondary, modifier = Modifier.padding(vertical = Dims.s))
                    state.calendars.forEach { calendar ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { state.toggleCalendar(calendar.id) }
                                .padding(vertical = Dims.m),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(10.dp).background(Color(calendar.colorArgb), CircleShape))
                            Spacer(Modifier.width(Dims.m))
                            Text(calendar.name, style = CalTheme.type.titleM, color = colors.textPrimary)
                            Spacer(Modifier.weight(1f))
                            if (calendar.id !in state.hiddenCalendars) {
                                CalIconView(CalIcon.Check, contentDescription = str(StrKeys.other_12), tint = colors.accent, size = 18.dp)
                            }
                        }
                        if (calendar != state.calendars.last()) CalDivider(Modifier.padding(vertical = Dims.s))
                    }
                }
            }
                        }
                    }
                }
            }
            item {
                Column(Modifier.fillMaxWidth().padding(horizontal = Dims.screenPadding, vertical = Dims.xs)) {
                    Text(
                        str(StrKeys.other_91),
                        style = CalTheme.type.titleM,
                        color = colors.textPrimary,
                        modifier = Modifier.padding(start = Dims.s, bottom = Dims.xs),
                    )
                    CalCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(Dims.l)) {
            Column(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth()) {
                    Text(str(StrKeys.other_72), style = CalTheme.type.label, color = colors.textSecondary)
                    Spacer(Modifier.height(Dims.s))
                    CalSegmented(
                        options = listOf(str(StrKeys.other_71), str(StrKeys.other_70)),
                        selectedIndex = if (state.storeKind == "android") 1 else 0,
                        onSelect = { state.storeKind = if (it == 1) "android" else "local" },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (state.storeKind == "android" &&
                        (state.storeDiagnostics?.readGranted == false || state.storeDiagnostics?.writeGranted == false)
                    ) {
                        Spacer(Modifier.height(Dims.xs))
                        CalButton(
                            text = str(StrKeys.other_69),
                            onClick = { onRequestCalendarPermission?.invoke() },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (state.storeKind == "android" && state.storeDiagnostics?.writeGranted == false) {
                        Spacer(Modifier.height(Dims.xs))
                        Text(
                            str(StrKeys.other_68),
                            style = CalTheme.type.caption,
                            color = colors.accent,
                        )
                    }
                    Spacer(Modifier.height(Dims.xs))
                    Text(
                        if (state.storeKind == "android") {
                            str(StrKeys.other_67)
                        } else {
                            str(StrKeys.other_66)
                        },
                        style = CalTheme.type.caption,
                        color = colors.textSecondary,
                    )
                }
            }
                        CalDivider(Modifier.padding(vertical = Dims.s))
            // Backup is a file the owner picks the place for, so it can leave the phone.
            // Import replaces everything, so the card says so before the picker opens and the
            // restore is confirmed with counts afterwards.
            val backup = LocalBackup.current
            Column(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth()) {
                    Text(str(StrKeys.other_94), style = CalTheme.type.label, color = colors.textSecondary)
                    Spacer(Modifier.height(Dims.s))
                    Text(
                        str(StrKeys.other_25),
                        style = CalTheme.type.bodySmall,
                        color = colors.textSecondary,
                    )
                    Spacer(Modifier.height(Dims.xs))
                    Text(
                        str(StrKeys.other_24),
                        style = CalTheme.type.caption,
                        color = colors.accent,
                    )
                    Spacer(Modifier.height(Dims.m))
                    Row(horizontalArrangement = Arrangement.spacedBy(Dims.s)) {
                        // Export is the safe action, so it is the primary one.
                        CalButton(
                            text = str(StrKeys.other_23),
                            onClick = { backup?.export() },
                            enabled = backup != null,
                            modifier = Modifier.weight(1f),
                        )
                        CalButton(
                            text = str(StrKeys.other_22),
                            onClick = { backup?.chooseImport { picked -> state.pendingRestore = picked } },
                            style = CalButtonStyle.Secondary,
                            enabled = backup != null,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (backup == null) {
                        Spacer(Modifier.height(Dims.xs))
                        Text(
                            str(StrKeys.other_21),
                            style = CalTheme.type.caption,
                            color = colors.textSecondary,
                        )
                    }
                }
            }

            val bridge = LocalBackup.current
            if (bridge != null) {
                        CalDivider(Modifier.padding(vertical = Dims.s))
                Column(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth()) {
                        Text(str(StrKeys.other_95), style = CalTheme.type.label, color = colors.textSecondary)
                        Spacer(Modifier.height(Dims.xs))
                        Text(
                            str(StrKeys.other_32),
                            style = CalTheme.type.caption,
                            color = colors.textSecondary,
                        )
                        Spacer(Modifier.height(Dims.s))
                        CalButton(
                            text = str(StrKeys.other_31),
                            onClick = {
                                // Which calendar goes into the file, or all of them: one file, one
                                // calendar name inside it, so the choice is asked before anything
                                // is written.
                                state.beginIcsExport()
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(Dims.s))

                        CalButton(
                            text = str(StrKeys.other_29),
                            onClick = {
                                bridge.chooseText { text ->
                                    // A file she picked: read it, then ask which calendar it
                                    // goes into before anything is written.
                                    if (text != null) state.beginIcsImport(text)
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
            androidx.compose.runtime.LaunchedEffect(state.storeKind, state.otherStore) {
                state.refreshOtherCalendars()
            }
            val targetCalendars = state.otherCalendars
            if (targetCalendars.isNotEmpty()) {
                        CalDivider(Modifier.padding(vertical = Dims.s))
                Column(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth()) {
                        Text(str(StrKeys.other_65), style = CalTheme.type.label, color = colors.textSecondary)
                        Spacer(Modifier.height(Dims.xs))
                        Text(
                            str(StrKeys.other_64),
                            style = CalTheme.type.caption,
                            color = colors.textSecondary,
                        )
                        Spacer(Modifier.height(Dims.s))
                        var destination by remember(state.storeKind) { mutableStateOf<String?>(null) }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(Dims.s),
                            verticalArrangement = Arrangement.spacedBy(Dims.s),
                        ) {
                            targetCalendars.forEach { calendar ->
                                CalChip(
                                    text = calendar.displayName,
                                    selected = destination == calendar.id,
                                    onClick = { destination = calendar.id },
                                    dotColor = Color(calendar.colorArgb),
                                )
                            }
                        }
                        Spacer(Modifier.height(Dims.s))
                        CalButton(
                            text = str(StrKeys.other_63),
                            onClick = { state.copyEventsToOther(destination) },
                            enabled = destination != null,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        state.copyNotice?.let { notice ->
                            Spacer(Modifier.height(Dims.xs))
                            Text(notice, style = CalTheme.type.caption, color = colors.textSecondary)
                        }
                    }
                }
            }
                val diagnostics = remember(state.storeKind) { state.storeDiagnostics }
                if (diagnostics != null) {
                        CalDivider(Modifier.padding(vertical = Dims.s))
                    Column(Modifier.fillMaxWidth()) {
                        Column(Modifier.fillMaxWidth()) {
                            Text(str(StrKeys.other_62), style = CalTheme.type.label, color = colors.textSecondary)
                            Spacer(Modifier.height(Dims.xs))
                            Text(diagnostics.countsLine(), style = CalTheme.type.caption, color = colors.textSecondary)
                            diagnostics.filterLines().forEach { line ->
                                Text(line, style = CalTheme.type.caption, color = colors.textSecondary)
                            }
                            Text(diagnostics.permissionLine(), style = CalTheme.type.caption, color = colors.textSecondary)
                            Text(diagnostics.providerLine(), style = CalTheme.type.caption, color = colors.textSecondary)
                            Text(diagnostics.instancesLine(), style = CalTheme.type.caption, color = colors.textSecondary)
                            state.lastWriteReport?.let { report ->
                                Text(str(StrKeys.other_61, report), style = CalTheme.type.caption, color = colors.textSecondary)
                            }
                            Spacer(Modifier.height(Dims.xs))
                            diagnostics.rowLines().forEach { line ->
                                Text(line, style = CalTheme.type.caption, color = colors.textSecondary)
                            }
                        }
                    }
                }
                        }
                    }
                }
            }
            item {
                Column(Modifier.fillMaxWidth().padding(horizontal = Dims.screenPadding, vertical = Dims.xs)) {
                    Text(
                        str(StrKeys.other_92),
                        style = CalTheme.type.titleM,
                        color = colors.textPrimary,
                        modifier = Modifier.padding(start = Dims.s, bottom = Dims.xs),
                    )
                    CalCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(Dims.l)) {
            AlertStatusCard(alarms = LocalAlarms.current)
                        }
                    }
                }
            }
            item {
                Column(Modifier.fillMaxWidth().padding(horizontal = Dims.screenPadding, vertical = Dims.xs)) {
                    Text(
                        str(StrKeys.other_15),
                        style = CalTheme.type.titleM,
                        color = colors.textPrimary,
                        modifier = Modifier.padding(start = Dims.s, bottom = Dims.xs),
                    )
                    CalCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(Dims.l)) {
            Column(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth()) {
                    Text(str(StrKeys.other_15), style = CalTheme.type.label, color = colors.textSecondary)
                    Spacer(Modifier.height(Dims.s))
                    com.temzit.calender.data.Privacy.statements.forEach { line ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                            Text(
                                "•",
                                style = CalTheme.type.bodySmall,
                                color = colors.textSecondary,
                                modifier = Modifier.padding(end = Dims.s),
                            )
                            Text(line, style = CalTheme.type.bodySmall, color = colors.textPrimary)
                        }
                    }
                    Spacer(Modifier.height(Dims.m))
                    // Destructive, so it is drawn as one: the accent, a trash, and words that
                    // say exactly what it removes before it removes anything.
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(Dims.cardRadius))
                            .clickable { state.privacyConfirm = true }
                            .padding(horizontal = Dims.m, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CalIconView(CalIcon.Trash, contentDescription = null, tint = colors.accent, size = 18.dp)
                        Spacer(Modifier.width(Dims.m))
                        Text(
                            com.temzit.calender.data.Privacy.DELETE_ACTION,
                            style = CalTheme.type.titleM,
                            color = colors.accent,
                        )
                    }
                }
            }
                        }
                    }
                }
            }
            item {
                Column(Modifier.fillMaxWidth().padding(horizontal = Dims.screenPadding, vertical = Dims.xs)) {
                    Text(
                        str(StrKeys.other_93),
                        style = CalTheme.type.titleM,
                        color = colors.textPrimary,
                        modifier = Modifier.padding(start = Dims.s, bottom = Dims.xs),
                    )
                    CalCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(Dims.l)) {
            Column(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth()) {
                    Text(str(StrKeys.other_38), style = CalTheme.type.label, color = colors.textSecondary)
                    Spacer(Modifier.height(Dims.s))
                    SettingRow(str(StrKeys.other_30), BuildInfo.VERSION)
                    SettingRow(str(StrKeys.other_37), str(StrKeys.other_36))
                    SettingRow(str(StrKeys.other_35), str(StrKeys.other_34))
                }
            }
                        CalDivider(Modifier.padding(vertical = Dims.s))
            Column(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth()) {
                    SettingRow(str(StrKeys.other_10), str(StrKeys.other_09))
                    CalDivider(Modifier.padding(vertical = Dims.s))
                    SettingRow(str(StrKeys.other_08), str(StrKeys.other_07))
                    CalDivider(Modifier.padding(vertical = Dims.s))
                    SettingRow(str(StrKeys.other_06), com.temzit.calender.BuildInfo.VERSION)
                }
            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * The two settings confirmations, drawn by the shell over everything.
 *
 * They live here, not inside [SettingsScreen], because the navigation bar is drawn by the shell
 * outside the screen's area: a sheet composed inside the screen dims the list and leaves the bar
 * bright behind it. Drawn at the root, the scrim covers the whole window.
 */
@Composable
fun SettingsSheets(
    state: TaqwimState,
    backup: com.temzit.calender.data.BackupBridge?,
    bottomInset: androidx.compose.ui.unit.Dp = 0.dp,
) {
    if (state.privacyConfirm) {
        CalActionSheet(
            title = com.temzit.calender.data.Privacy.CONFIRM_TITLE,
            subtitle = com.temzit.calender.data.Privacy.CONFIRM_BODY,
            actions = listOf(com.temzit.calender.data.Privacy.DELETE_ACTION to CalIcon.Trash),
            onAction = {
                state.privacyConfirm = false
                state.deleteAllLocalData()
            },
            onDismiss = { state.privacyConfirm = false },
            destructiveIndex = 0,
            bottomInset = bottomInset,
        )
    }
    if (state.icsExportChooser) {
        // Which calendar goes into the file, or all of them. One file carries one calendar name,
        // so the file name and the name inside it follow the choice, and the events are only the
        // chosen calendar's.
        CalActionSheet(
            title = str(StrKeys.other_99),
            subtitle = str(StrKeys.other_97),
            actions = state.calendars.map { calendar ->
                Pair<String, CalIcon?>(str(StrKeys.other_98, calendar.displayName), null)
            } + Pair<String, CalIcon?>(str(StrKeys.other_96), null),
            onAction = { index ->
                val calendar = state.calendars.getOrNull(index)
                state.cancelIcsExport()
                val events = state.eventsForExport(calendar?.id)
                val calendarName = state.exportCalendarName(calendar?.id)
                val safeName = calendarName.replace(Regex("[^\\p{L}\\p{N}]+"), "-").trim('-')
                backup?.exportText(
                    "taqwim-${state.today}-$safeName.ics",
                    com.temzit.calender.data.Ics.encode(
                        events,
                        calendarName,
                        exceptions = state.exceptions,
                        calendars = state.calendars,
                    ),
                )
            },
            onDismiss = { state.cancelIcsExport() },
            bottomInset = bottomInset,
        )
    }
    state.pendingRestore?.let { snapshot ->
        RestoreConfirmSheet(
            snapshot = snapshot,
            currentEvents = state.events.size,
            currentCalendars = state.calendars.size,
            onConfirm = {
                state.pendingRestore = null
                backup?.applyRestore(snapshot)
            },
            onDismiss = { state.pendingRestore = null },
            bottomInset = bottomInset,
        )
    }
}

@Composable
private fun SettingRow(label: String, value: String) {
    val colors = CalTheme.colors
    Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = CalTheme.type.bodySmall, color = colors.textSecondary)
        Spacer(Modifier.weight(1f))
        Text(value, style = CalTheme.type.bodySmall, color = colors.textPrimary)
    }
}

/**
 * The confirmation before a restore writes anything.
 *
 * It says what is lost in numbers, because "are you sure" is not a warning: «يُحذف 12 حدثاً
 * و4 تقاويم» is. The safe action is the sheet's own cancel button, and the one row that replaces
 * everything is drawn in the accent colour like every other destructive row in the app.
 */
/**
 * The alerts card. Everything on it is read from the system at the moment it is drawn: the
 * notification permission, whether exact alarms are allowed, whether Do Not Disturb is on, and
 * how late the last test arrived. A card that reported what the app stored would be worse than
 * none, because it would say «مفعّلة» while reminders were being deferred by fifteen minutes.
 */
@Composable
fun AlertStatusCard(alarms: AlarmBridge?, alertState: AlertState? = alarms?.state()) {
    val colors = CalTheme.colors
    val state = alertState ?: AlertState(AlertPermission.NOT_REQUIRED, ExactState.NOT_REQUIRED, dndOn = false)
    CalCard(Modifier.fillMaxWidth().padding(horizontal = Dims.screenPadding, vertical = Dims.xs)) {
        Column(Modifier.padding(Dims.l)) {
            Text(str(StrKeys.other_05), style = CalTheme.type.label, color = colors.textSecondary)
            Spacer(Modifier.height(Dims.s))
            Text(
                AlertText.title(state.permission),
                style = CalTheme.type.titleM,
                color = if (state.permission == AlertPermission.DENIED) colors.accent else colors.textPrimary,
            )
            Spacer(Modifier.height(2.dp))
            Text(AlertText.body(state.permission), style = CalTheme.type.bodySmall, color = colors.textSecondary)
            val permissionAction = AlertText.action(state.permission)
            if (permissionAction != null) {
                Spacer(Modifier.height(Dims.m))
                CalButton(
                    text = permissionAction,
                    onClick = {
                        if (state.permission == AlertPermission.NOT_ASKED) alarms?.requestPermission()
                        else alarms?.openSystemSettings()
                    },
                    style = CalButtonStyle.Secondary,
                )
            }
            val exactTitle = AlertText.exactTitle(state.exact)
            if (exactTitle != null) {
                Spacer(Modifier.height(Dims.m))
                Text(exactTitle, style = CalTheme.type.titleM, color = colors.accent)
                Spacer(Modifier.height(2.dp))
                Text(AlertText.exactBody(), style = CalTheme.type.bodySmall, color = colors.textSecondary)
                Spacer(Modifier.height(Dims.s))
                CalButton(
                    text = AlertText.exactAction(state.exact) ?: "",
                    onClick = { alarms?.requestExactAlarm() },
                    style = CalButtonStyle.Secondary,
                )
            }
            if (state.dndOn) {
                Spacer(Modifier.height(Dims.m))
                Text(AlertText.dndTitle(), style = CalTheme.type.titleM, color = colors.textPrimary)
                Spacer(Modifier.height(2.dp))
                Text(AlertText.dndBody(), style = CalTheme.type.bodySmall, color = colors.textSecondary)
            }
            Spacer(Modifier.height(Dims.m))
            Text(AlertText.testTitle(), style = CalTheme.type.titleM, color = colors.textPrimary)
            Spacer(Modifier.height(2.dp))
            Text(AlertText.testBody(), style = CalTheme.type.bodySmall, color = colors.textSecondary)
            Spacer(Modifier.height(Dims.s))
            CalButton(
                text = AlertText.testAction(),
                onClick = { alarms?.runTest() },
                style = CalButtonStyle.Secondary,
                enabled = alarms != null,
            )
            AlertText.testResult(state)?.let { result ->
                Spacer(Modifier.height(Dims.s))
                Text(result, style = CalTheme.type.bodySmall, color = colors.accent)
            }
            AlertText.resyncLine(state)?.let { line ->
                Spacer(Modifier.height(Dims.xs))
                Text(line, style = CalTheme.type.bodySmall, color = colors.textSecondary)
            }
            Spacer(Modifier.height(Dims.s))
            CalButton(
                text = str(StrKeys.other_04),
                onClick = { alarms?.openBatterySettings() },
                style = CalButtonStyle.Ghost,
                enabled = alarms != null,
            )
        }
    }
}

@Composable
fun RestoreConfirmSheet(
    snapshot: com.temzit.calender.data.Snapshot,
    currentEvents: Int,
    currentCalendars: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    bottomInset: androidx.compose.ui.unit.Dp = 0.dp,
) {
    CalActionSheet(
        title = str(StrKeys.other_03),
        subtitle = str(StrKeys.other_02, ArabicFormat.eventsCount(snapshot.events.size), ArabicFormat.calendarsCount(snapshot.calendars.size)),
        actions = listOf(
            str(StrKeys.other_01, ArabicFormat.eventsCount(currentEvents), ArabicFormat.calendarsCount(currentCalendars)) to CalIcon.Trash,
        ),
        onAction = { onConfirm() },
        onDismiss = onDismiss,
        destructiveIndex = 0,
        bottomInset = bottomInset,
    )
}
