package com.temzit.calender.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.temzit.calender.components.CalButton
import com.temzit.calender.components.CalButtonStyle
import com.temzit.calender.components.CalCard
import com.temzit.calender.components.CalDivider
import com.temzit.calender.components.CalField
import com.temzit.calender.components.CalIcon
import com.temzit.calender.components.CalIconView
import com.temzit.calender.components.CalTopBar
import com.temzit.calender.model.CalendarAccount
import com.temzit.calender.state.TaqwimState
import com.temzit.calender.theme.CalTheme
import com.temzit.calender.theme.Dims
import com.temzit.calender.strings.StrKeys
import com.temzit.calender.strings.str

/**
 * The colours a calendar can take. These are the document's calendar hues (p39: red, blue,
 * green, purple, orange) plus grey; the brand red stays the brand's, and a calendar is free to
 * use it because she decided calendars keep their own palette.
 */
val CalendarPalette: List<Pair<Long, String>> = listOf(
    0xFFFF3B30 to str(StrKeys.calendars_19),
    0xFF0A84FF to str(StrKeys.calendars_18),
    0xFF34C759 to str(StrKeys.calendars_17),
    0xFFAF52DE to str(StrKeys.calendars_16),
    0xFFFF9500 to str(StrKeys.calendars_15),
    0xFF8E8E93 to str(StrKeys.calendars_14),
)

/**
 * The calendars section the document asks for (p40 3.7): every calendar with its colour, its
 * name and how many events it holds, and the three things she can do to one — create, rename
 * and recolour — plus delete, which is refused while it still holds events.
 *
 * It lives inside settings, not in the bottom bar: she decided the bar keeps البحث.
 */
@Composable
fun CalendarsScreen(state: TaqwimState, onBack: () -> Unit) {
    val providerMode = state.storeKind == "android"
    val colors = CalTheme.colors
    var editing by remember { mutableStateOf<CalendarAccount?>(null) }
    var creating by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        CalTopBar(
            title = str(StrKeys.calendars_13),
            onBack = onBack,
            actions = {
                Box(
                    modifier = Modifier.size(Dims.touchTarget).clickable { creating = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier.size(32.dp).background(colors.accent, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        CalIconView(CalIcon.Plus, contentDescription = str(StrKeys.calendars_08), tint = colors.onAccent, size = 18.dp, stroke = 2.dp)
                    }
                }
            },
        )

        LazyColumn(contentPadding = PaddingValues(bottom = Dims.xxl)) {
            item {
                CalCard(Modifier.fillMaxWidth().padding(horizontal = Dims.screenPadding, vertical = Dims.xs)) {
                    Column {
                        state.calendars.forEachIndexed { index, calendar ->
                            CalendarRow(
                                calendar = calendar,
                                eventCount = state.eventsInCalendar(calendar.id),
                                // Renaming or recolouring a phone calendar is not ours to do.
                                onClick = { if (!providerMode) editing = calendar },
                            )
                            if (index != state.calendars.lastIndex) CalDivider()
                        }
                    }
                }
            }
            item {
                Box(Modifier.padding(horizontal = Dims.screenPadding, vertical = Dims.m)) {
                    // In «تقويم أندرويد» mode the calendars are the phone's: the app can read and
                    // write their events, but it cannot create or rename a calendar. The button
                    // used to look like it worked and the change was gone on the next read.
                    CalButton(
                        text = str(StrKeys.calendars_08),
                        onClick = { creating = true },
                        style = CalButtonStyle.Secondary,
                        icon = CalIcon.Plus,
                        enabled = !providerMode,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            if (providerMode) {
                item {
                    Text(
                        text = str(StrKeys.calendars_12),
                        style = CalTheme.type.caption,
                        color = colors.textSecondary,
                        modifier = Modifier.padding(horizontal = Dims.screenPadding),
                    )
                }
            }
            item {
                Text(
                    text = str(StrKeys.calendars_11),
                    style = CalTheme.type.caption,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(horizontal = Dims.screenPadding),
                )
            }
        }
    }

    val target = editing
    if (creating || target != null) {
        CalendarEditorDialog(
            initial = target,
            onDismiss = {
                creating = false
                editing = null
            },
            validateName = { candidate ->
                if (state.calendarNameTaken(candidate, exceptId = target?.id)) str(StrKeys.calendars_20) else null
            },
            onSave = { name, colorArgb ->
                val ok = if (target == null) {
                    state.createCalendar(name, colorArgb) != null
                } else {
                    val renamed = state.renameCalendar(target.id, name)
                    val recoloured = state.recolorCalendar(target.id, colorArgb)
                    renamed && recoloured
                }
                if (ok) {
                    creating = false
                    editing = null
                }
                ok
            },
            onDelete = target?.let { calendar ->
                {
                    val problem = state.deleteCalendar(calendar.id)
                    if (problem == null) {
                        editing = null
                        state.snackbar = TaqwimState.Snackbar(str(StrKeys.calendars_10, calendar.name))
                    } else {
                        state.snackbar = TaqwimState.Snackbar(problem)
                    }
                    problem == null
                }
            },
        )
    }
}

@Composable
private fun CalendarRow(calendar: CalendarAccount, eventCount: Int, onClick: () -> Unit) {
    val colors = CalTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = Dims.l, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(12.dp).background(Color(calendar.colorArgb), CircleShape))
        Spacer(Modifier.width(Dims.m))
        Text(
            text = calendar.name,
            style = CalTheme.type.titleM,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.weight(1f))
        Text(
            text = if (eventCount == 0) str(StrKeys.calendars_09) else "$eventCount ${if (eventCount == 1) "حدث" else "أحداث"}",
            style = CalTheme.type.caption,
            color = colors.textSecondary,
        )
        Spacer(Modifier.width(Dims.s))
        CalIconView(CalIcon.Forward, contentDescription = null, tint = colors.textSecondary, size = 16.dp)
    }
}

/**
 * Create or edit one calendar: name, colour, save, and delete when it already exists.
 * The delete answer is a message rather than a silent no-op, so the screen can say why.
 */
@Composable
fun CalendarEditorDialog(
    initial: CalendarAccount?,
    onDismiss: () -> Unit,
    onSave: (String, Long) -> Boolean,
    onDelete: (() -> Boolean)?,
    /** The name a new calendar starts with: the import fills it from the file's own name. */
    suggestedName: String = "",
    /**
     * Why a name cannot be saved, or null when it can. The caller knows what a name means in its
     * own screen - a calendar may not share a name with another - and the dialog only says it.
     */
    validateName: (String) -> String? = { null },
) {
    val colors = CalTheme.colors
    var name by remember { mutableStateOf(initial?.name ?: suggestedName) }
    var colorArgb by remember { mutableStateOf(initial?.colorArgb ?: CalendarPalette.first().first) }
    var error by remember { mutableStateOf<String?>(null) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(22.dp), color = colors.surface) {
            Column(Modifier.padding(Dims.l)) {
                Text(
                    text = if (initial == null) str(StrKeys.calendars_08) else str(StrKeys.calendars_07),
                    style = CalTheme.type.titleL,
                    color = colors.textPrimary,
                )
                Spacer(Modifier.height(Dims.m))
                CalField(
                    label = str(StrKeys.calendars_06),
                    value = name,
                    onValueChange = {
                        name = it
                        error = null
                    },
                    placeholder = str(StrKeys.calendars_05),
                )
                if (error != null) {
                    Spacer(Modifier.height(Dims.xs))
                    Text(error!!, style = CalTheme.type.caption, color = colors.accent)
                }
                Spacer(Modifier.height(Dims.l))
                Text(str(StrKeys.calendars_04), style = CalTheme.type.label, color = colors.textSecondary)
                Spacer(Modifier.height(Dims.s))
                Row(horizontalArrangement = Arrangement.spacedBy(Dims.m)) {
                    CalendarPalette.forEach { (argb, _) ->
                        val selected = argb == colorArgb
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .border(
                                    width = if (selected) 2.dp else 1.dp,
                                    color = if (selected) colors.textPrimary else colors.divider,
                                    shape = CircleShape,
                                )
                                .clickable { colorArgb = argb }
                                .padding(if (selected) 5.dp else 4.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .background(Color(argb), CircleShape),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(Dims.l))
                Row(horizontalArrangement = Arrangement.spacedBy(Dims.m)) {
                    CalButton(
                        text = str(StrKeys.calendars_03),
                        onClick = {
                            val refusal = validateName(name)
                            if (refusal != null) {
                                error = refusal
                            } else {
                                val ok = onSave(name, colorArgb)
                                if (!ok) error = str(StrKeys.calendars_02)
                            }
                        },
                        enabled = name.isNotBlank(),
                        modifier = Modifier.weight(1f),
                    )
                    CalButton(
                        text = str(StrKeys.dialogs_10),
                        onClick = onDismiss,
                        style = CalButtonStyle.Secondary,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (onDelete != null) {
                    Spacer(Modifier.height(Dims.s))
                    CalButton(
                        text = str(StrKeys.calendars_01),
                        onClick = { onDelete() },
                        style = CalButtonStyle.Danger,
                        icon = CalIcon.Trash,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}
