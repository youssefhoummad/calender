package com.temzit.calender.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import com.temzit.calender.components.CalButton
import com.temzit.calender.components.CalScopeSheet
import com.temzit.calender.components.ScopeSheetMode
import com.temzit.calender.components.CalCard
import com.temzit.calender.components.CalChip
import com.temzit.calender.components.CalDatePickerDialog
import com.temzit.calender.components.CalDivider
import com.temzit.calender.components.CalDualDate
import com.temzit.calender.components.CalField
import com.temzit.calender.components.CalIcon
import com.temzit.calender.components.CalIconView
import com.temzit.calender.components.CalSegmented
import com.temzit.calender.components.CalTimePickerDialog
import com.temzit.calender.components.CalTopBar
import com.temzit.calender.model.DraftRules
import com.temzit.calender.model.EventDraft
import com.temzit.calender.model.Recurrence
import com.temzit.calender.model.Reminders
import com.temzit.calender.state.TaqwimState
import com.temzit.calender.theme.CalTheme
import com.temzit.calender.theme.Dims

/**
 * Create / edit. Same screen for both, because the fields are the same and one form is one
 * set of components.
 *
 * The draft is not held here: it lives in [TaqwimState], so a back press that was a mistake
 * leaves the typed fields intact and the next open brings them back.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreateEventScreen(
    state: TaqwimState,
    onClose: () -> Unit,
    onSaved: (String) -> Unit,
) {
    val colors = CalTheme.colors
    val draft: EventDraft = state.formDraft ?: return
    val editingId = state.formEditingId
    var scopeOpen by remember { mutableStateOf(false) }
    // The spec's basic form is the title, the all-day switch and the date and time block. Repeat,
    // reminder and notes wait behind one row so creating an event stays fast. The calendar stays
    // visible because it is where the event goes, not an option.
    val showAdvanced = state.formAdvanced

    fun update(next: EventDraft) = state.updateDraft(next)

    val titleError = if (draft.title.isBlank()) "العنوان مطلوب" else null
    val timingError = DraftRules.timingError(draft)
    // In the Android store the calendar is not assumed: she picks it, and the chips carry the
    // account so two calendars with the same name are not interchangeable.
    // Validated against the list, not against blankness: a stale or empty id is not a choice.
    val needsCalendar = state.storeKind == "android" && state.calendars.none { it.id == draft.calendarId }
    // A recurring event is refused rather than written back as a single event, and an occurrence
    // from the provider is refused for the same reason: either would corrupt the series.
    // Only a series (or one occurrence of one) is refused here. A plain event from the phone's
    // calendar is editable: it is one row with one id, and the store knows how to update it.
    val editingSeries = editingId != null &&
        (state.isRecurring(editingId) || com.temzit.calender.calendar.RecurrenceExpander.isInstance(editingId))
    val canSave = titleError == null && timingError == null && !needsCalendar && !editingSeries

    fun save() {
        if (!canSave) return
        // Saving an edit to one occurrence of a series has to ask which scope before it writes.
        if (editingId != null && state.isRecurring(editingId)) {
            scopeOpen = true
            return
        }
        // A refused write is a message, never a crash: the screen stays open with her event intact.
        val attempt = runCatching { state.save(draft, editingId) }
        val failure = attempt.exceptionOrNull()
        if (failure != null) {
            state.snackbar = TaqwimState.Snackbar(
                "تعذّر حفظ الحدث: ${failure.message ?: failure::class.java.simpleName}",
            )
            return
        }
        val result = attempt.getOrNull()
        if (result == null) {
            state.snackbar = TaqwimState.Snackbar("لم يُحفظ الحدث. تحقّق من التقويم المختار.")
            return
        }
        // Which calendar it went to, and whether a sync was asked for: she should never have to
        // guess whether her event left the phone.
        val report = state.lastWriteReport
        val message = listOfNotNull(report, result.notice).joinToString(" · ").ifBlank { null }
        message?.let { state.snackbar = TaqwimState.Snackbar(it) }
        onSaved(result.event.id)
    }

    val dstNotice: String? = if (draft.isAllDay) null else {
        val resolved = EventTimeRules.resolve(
            state.deviceZone,
            draft.date.atTime(draft.startHour, draft.startMinute),
        )
        when (resolved.shift) {
            EventTimeRules.Shift.GAP -> {
                val actual = EventTimeRules.localTime(state.deviceZone, resolved.instant)
                "التوقيت ${draft.startLabel} غير موجود في هذا اليوم بسبب تغيير الساعة؛ سيُسجَّل ${ArabicFormat.time(actual.hour, actual.minute)}."
            }
            EventTimeRules.Shift.OVERLAP ->
                "التوقيت ${draft.startLabel} يتكرر مرتين في هذا اليوم؛ سيُسجَّل في المرة الأولى."
            else -> null
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            CalTopBar(
                title = if (editingId == null) "حدث جديد" else "تعديل الحدث",
                onBack = onClose,
            )
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Dims.screenPadding),
            ) {
                CalField(
                    label = "العنوان",
                    value = draft.title,
                    onValueChange = { update(draft.copy(title = it)) },
                    placeholder = "مثال: اجتماع فريق التصميم",
                )
                if (titleError != null) {
                    Spacer(Modifier.height(Dims.xs))
                    FieldError(titleError)
                }
                Spacer(Modifier.height(Dims.l))
                CalField(
                    label = "الموقع",
                    value = draft.location,
                    onValueChange = { update(draft.copy(location = it)) },
                    placeholder = "مثال: مكتب المراكش",
                )
                Spacer(Modifier.height(Dims.l))

                Text("النوع", style = CalTheme.type.label, color = colors.textSecondary)
                Spacer(Modifier.height(6.dp))
                CalSegmented(
                    options = listOf("بوقت", "طوال اليوم"),
                    selectedIndex = if (draft.isAllDay) 1 else 0,
                    onSelect = { update(draft.copy(isAllDay = it == 1)) },
                )
                Spacer(Modifier.height(Dims.l))

                CalCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(horizontal = Dims.l)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable { state.datePickerOpen = true }.padding(vertical = Dims.m),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("التاريخ", style = CalTheme.type.label, color = colors.textSecondary)
                                Spacer(Modifier.height(2.dp))
                                CalDualDate(draft.date, primaryStyle = CalTheme.type.titleM)
                            }
                            CalIconView(CalIcon.Forward, contentDescription = null, tint = colors.textSecondary, size = 16.dp)
                        }
                        if (draft.isAllDay) {
                            CalDivider()
                            Row(
                                modifier = Modifier.fillMaxWidth().clickable { state.endDatePickerOpen = true }.padding(vertical = Dims.m),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text("إلى تاريخ", style = CalTheme.type.label, color = colors.textSecondary)
                                    Spacer(Modifier.height(2.dp))
                                    CalDualDate(draft.allDayEndDate ?: draft.date, primaryStyle = CalTheme.type.titleM)
                                }
                                CalIconView(CalIcon.Forward, contentDescription = null, tint = colors.textSecondary, size = 16.dp)
                            }
                        } else {
                            CalDivider()
                            Row(Modifier.fillMaxWidth().padding(vertical = Dims.m), verticalAlignment = Alignment.CenterVertically) {
                                TimeCell("يبدأ", draft.startLabel, Modifier.weight(1f)) { state.timeTarget = 0 }
                                Box(Modifier.width(1.dp).height(36.dp).background(colors.divider))
                                Spacer(Modifier.width(Dims.m))
                                TimeCell("ينتهي", draft.endLabel, Modifier.weight(1f)) { state.timeTarget = 1 }
                            }
                            CalDivider()
                            Row(Modifier.fillMaxWidth().padding(vertical = Dims.m), verticalAlignment = Alignment.CenterVertically) {
                                Text("التوقيت", style = CalTheme.type.label, color = colors.textSecondary)
                                Spacer(Modifier.weight(1f))
                                Text(
                                    text = EventTimeRules.zoneLabel(
                                        state.deviceZone,
                                        EventTimeRules.at(state.deviceZone, draft.date, draft.startHour, draft.startMinute),
                                    ),
                                    style = CalTheme.type.bodySmall,
                                    color = colors.textPrimary,
                                )
                            }
                        }
                        if (timingError != null) {
                            CalDivider()
                            Box(Modifier.padding(vertical = Dims.m)) { FieldError(timingError) }
                        }
                    }
                }

                if (dstNotice != null) {
                    Spacer(Modifier.height(Dims.m))
                    CalCard(Modifier.fillMaxWidth(), color = colors.accentSoft) {
                        Row(Modifier.padding(Dims.m), verticalAlignment = Alignment.CenterVertically) {
                            CalIconView(CalIcon.Clock, contentDescription = null, tint = colors.accent, size = 18.dp)
                            Spacer(Modifier.width(Dims.s))
                            Text(dstNotice, style = CalTheme.type.bodySmall, color = colors.textPrimary)
                        }
                    }
                }

                Spacer(Modifier.height(Dims.l))
                Text("التقويم", style = CalTheme.type.label, color = colors.textSecondary)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Dims.s), verticalArrangement = Arrangement.spacedBy(Dims.s)) {
                    state.calendars.forEach { calendar ->
                        CalChip(
                            text = calendar.displayName,
                            selected = calendar.id.isNotBlank() && draft.calendarId == calendar.id,
                            onClick = { update(state.withCalendar(draft, calendar.id)) },
                            dotColor = Color(calendar.colorArgb),
                        )
                    }
                }

                if (needsCalendar) {
                    Spacer(Modifier.height(Dims.xs))
                    Text("اختر تقويماً لهذا الحدث.", style = CalTheme.type.caption, color = colors.accent)
                }
                if (editingSeries) {
                    Spacer(Modifier.height(Dims.xs))
                    Text(
                        "تعديل حدث متكرر غير مدعوم بعد. يمكنك إنشاء حدث منفصل بدلاً منه.",
                        style = CalTheme.type.caption,
                        color = colors.accent,
                    )
                }

                Spacer(Modifier.height(Dims.l))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("التذكير", style = CalTheme.type.label, color = colors.textSecondary)
                    Spacer(Modifier.weight(1f))
                    if (draft.reminderMinutes.isNotEmpty()) {
                        Text(
                            text = Reminders.summary(draft.reminderMinutes),
                            style = CalTheme.type.caption,
                            color = colors.textSecondary,
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Dims.s), verticalArrangement = Arrangement.spacedBy(Dims.s)) {
                    Reminders.presets.forEach { (minutes, label) ->
                        CalChip(
                            text = label,
                            selected = minutes in draft.reminderMinutes,
                            onClick = {
                                val current = draft.reminderMinutes
                                update(
                                    draft.copy(
                                        reminderMinutes = if (minutes in current) current - minutes else current + minutes,
                                    ),
                                )
                            },
                        )
                    }
                }

                Spacer(Modifier.height(Dims.l))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { state.formAdvanced = !showAdvanced }
                        .padding(vertical = Dims.s),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("خيارات إضافية", style = CalTheme.type.label, color = colors.accent)
                    Spacer(Modifier.width(Dims.xs))
                    CalIconView(
                        if (showAdvanced) CalIcon.ChevronUp else CalIcon.ChevronDown,
                        contentDescription = null,
                        tint = colors.accent,
                        size = 16.dp,
                    )
                }
                if (showAdvanced) {
                Spacer(Modifier.height(Dims.l))
                Text("التكرار", style = CalTheme.type.label, color = colors.textSecondary)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Dims.s), verticalArrangement = Arrangement.spacedBy(Dims.s)) {
                    Recurrence.entries.forEach { recurrence ->
                        CalChip(
                            text = recurrence.label,
                            selected = draft.recurrenceRule == recurrence.rrule,
                            onClick = { update(draft.copy(recurrenceRule = recurrence.rrule)) },
                        )
                    }
                }

                Spacer(Modifier.height(Dims.l))
                CalField(
                    label = "ملاحظات",
                    value = draft.notes,
                    onValueChange = { update(draft.copy(notes = it)) },
                    placeholder = "أي تفاصيل تريد تذكرها",
                    singleLine = false,
                    minLines = 3,
                )

                }
                Spacer(Modifier.height(Dims.xl))
            }
            // The commit action is the same CalButton as everywhere else, pinned so it never
            // scrolls out of reach.
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(14.dp)
                    .background(
                        androidx.compose.ui.graphics.Brush.verticalGradient(
                            listOf(Color.Transparent, colors.background),
                        ),
                    ),
            )
            CalDivider()
            if (!state.storeCanWrite) {
                // The Android store has no writable calendar: say so here rather than accept a
                // save it cannot keep.
                Text(
                    "لا يوجد تقويم قابل للكتابة على هذا الهاتف. اختر تقويماً آخر أو استخدم المخزن المحلي.",
                    style = CalTheme.type.bodySmall,
                    color = CalTheme.colors.accent,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = Dims.screenPadding, vertical = Dims.s),
                )
            }
            Box(Modifier.fillMaxWidth().padding(horizontal = Dims.screenPadding, vertical = Dims.s)) {
                CalButton(
                    text = if (editingId == null) "حفظ الحدث" else "حفظ التعديلات",
                    onClick = { save() },
                    enabled = canSave && state.storeCanWrite,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        if (state.datePickerOpen) {
            CalDatePickerDialog(
                initialDate = draft.date,
                today = state.today,
                weekStart = state.weekStart,
                eventsByDay = state.eventsInMonth(java.time.YearMonth.from(draft.date)).groupBy { it.date },
                onDismiss = { state.datePickerOpen = false },
                onConfirm = {
                    update(draft.copy(date = it))
                    state.datePickerOpen = false
                },
            )
        }
        if (state.endDatePickerOpen) {
            CalDatePickerDialog(
                initialDate = draft.allDayEndDate ?: draft.date,
                today = state.today,
                weekStart = state.weekStart,
                eventsByDay = emptyMap(),
                title = "تاريخ الانتهاء",
                onDismiss = { state.endDatePickerOpen = false },
                onConfirm = {
                    update(draft.copy(allDayEndDate = it))
                    state.endDatePickerOpen = false
                },
            )
        }
        if (state.timeTarget >= 0) {
            val start = state.timeTarget == 0
            // Keyed on the target, so opening the other field starts from that field's own time.
            androidx.compose.runtime.key(state.timeTarget) {
            CalTimePickerDialog(
                title = if (start) "وقت البداية" else "وقت النهاية",
                hour = if (start) draft.startHour else draft.endHour,
                minute = if (start) draft.startMinute else draft.endMinute,
                onDismiss = { state.timeTarget = -1 },
                onConfirm = { h, m ->
                    update(
                        if (start) draft.withStart(h, m, state.defaultDuration)
                        else draft.withEnd(h, m, state.defaultDuration),
                    )
                    state.timeTarget = -1
                },
            )
            }
        }
    }

    if (scopeOpen) {
        CalScopeSheet(
            mode = ScopeSheetMode.EDIT,
            dateLabel = ArabicFormat.gregorianMedium(draft.date),
            onScope = { scope ->
                scopeOpen = false
                val result = state.saveScoped(draft, scope) ?: return@CalScopeSheet
                result.notice?.let { state.snackbar = TaqwimState.Snackbar(it) }
                onSaved(result.event.id)
            },
            onDismiss = { scopeOpen = false },
        )
    }
}

/** An inline rule the owner can see and fix, in the accent colour, next to the field. */
@Composable
private fun FieldError(text: String) {
    Text(
        text = text,
        style = CalTheme.type.caption,
        color = CalTheme.colors.accent,
    )
}

@Composable
private fun TimeCell(label: String, value: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = CalTheme.colors
    Column(modifier.clickable(onClick = onClick)) {
        Text(label, style = CalTheme.type.label, color = colors.textSecondary)
        Spacer(Modifier.height(2.dp))
        Text(value, style = CalTheme.type.monthTitle.copy(fontSize = 20.sp), color = colors.textPrimary)
    }
}
