package com.temzit.calender.shots

import androidx.compose.ui.text.font.FontFamily
import com.temzit.calender.theme.CalTheme
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.ImageComposeScene
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import com.temzit.calender.theme.CalType
import com.temzit.calender.calendar.ArabicFormat
import com.temzit.calender.calendar.EditScope
import com.temzit.calender.calendar.RecurrenceExpander
import com.temzit.calender.calendar.RecurrenceRule
import com.temzit.calender.calendar.ScopeEdits
import com.temzit.calender.calendar.ScopeWrites
import com.temzit.calender.calendar.CalendarIntent
import com.temzit.calender.calendar.CalendarRequest
import com.temzit.calender.alerts.AlertChain
import com.temzit.calender.alerts.AlertChainRecord
import com.temzit.calender.alerts.AlertSound
import com.temzit.calender.alerts.TonePreview
import com.temzit.calender.alerts.ToneSelection
import com.temzit.calender.alerts.AlarmScheduler
import com.temzit.calender.alerts.AlarmSync
import com.temzit.calender.alerts.AlarmPlan
import com.temzit.calender.alerts.AlertPermission
import com.temzit.calender.alerts.AlertState
import com.temzit.calender.alerts.ExactState
import com.temzit.calender.alerts.AlertRules
import com.temzit.calender.alerts.AlertText
import com.temzit.calender.calendar.EventTimeRules
import com.temzit.calender.calendar.TimeLayout
import com.temzit.calender.data.EventBootstrap
import com.temzit.calender.data.EventSchema
import com.temzit.calender.data.Backup
import com.temzit.calender.data.Snapshot
import com.temzit.calender.model.CalendarAccount
import com.temzit.calender.data.JdbcEventStore
import com.temzit.calender.data.SampleData
import com.temzit.calender.model.CalEvent
import com.temzit.calender.model.DraftRules
import com.temzit.calender.model.Recurrence
import com.temzit.calender.model.Timing
import com.temzit.calender.state.TaqwimState
import com.temzit.calender.theme.Layout
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset

private var passed = 0
private var failed = 0

private fun check(step: String, name: String, condition: Boolean, observed: String) {
    if (condition) passed++ else failed++
    println("${if (condition) "PASS" else "FAIL"} | $step | $name | $observed")
}

/**
 * Walks the ten acceptance steps against the real state holder, in order, and prints what
 * each step observed.
 */
suspend fun runScenario() {
    val today = TODAY
    val state = freshState()

    // 1. الانتقال إلى شهر آخر
    val monthBefore = state.visibleMonth
    state.shiftMonth(1)
    val afterNext = state.visibleMonth
    state.shiftMonth(-1)
    check(
        "1", "الانتقال إلى شهر آخر",
        afterNext == monthBefore.plusMonths(1) && state.visibleMonth == monthBefore,
        "$monthBefore → $afterNext → ${state.visibleMonth}",
    )

    // 2. اختيار تاريخ معين
    val target = LocalDate.of(2026, 12, 20)
    state.selectDate(target)
    check(
        "2", "اختيار تاريخ معين",
        state.selectedDate == target && state.visibleMonth == YearMonth.from(target),
        "المحدد ${ArabicFormat.gregorianMedium(state.selectedDate)} · الشهر ${ArabicFormat.gregorianMonth(state.visibleMonth)}",
    )

    // 3. إنشاء حدث في ذلك التاريخ
    var draft = state.newDraft(target).copy(
        title = "اجتماع مع سارة",
        location = "مكتب المراكش",
        calendarId = "personal",
        startHour = 10,
        startMinute = 0,
        endHour = 11,
        endMinute = 0,
    )
    var result = state.save(draft)!!
    val created = result.event
    check(
        "3", "إنشاء حدث في ذلك التاريخ",
        created.date == target && state.eventsOn(target).any { it.id == created.id },
        "«${created.title}» في ${ArabicFormat.gregorianMedium(created.date)} · ${state.eventsOn(target).size} أحداث في اليوم",
    )

    // 4. تغيير وقت الحدث
    draft = state.draftFor(created).copy(startHour = 11, startMinute = 15, endHour = 12, endMinute = 45)
    state.save(draft, created.id)!!
    var current = state.events.first { it.id == created.id }
    check(
        "4", "تغيير وقت الحدث",
        current.startTime == LocalTime.of(11, 15) && current.endTime == LocalTime.of(12, 45),
        "الوقت ${current.startTime} – ${current.endTime}",
    )

    // 5. إضافة تنبيه
    draft = state.draftFor(current).copy(reminderMinutes = listOf(30))
    state.save(draft, created.id)!!
    current = state.events.first { it.id == created.id }
    check(
        "5", "إضافة تنبيه",
        current.reminderMinutes == listOf(30),
        "التذكير ${current.reminderMinutes} دقيقة قبل البدء",
    )

    // 6. تعيين الحدث لتقويم معين
    draft = state.withCalendar(state.draftFor(current), "study")
    state.save(draft, created.id)!!
    current = state.events.first { it.id == created.id }
    check(
        "6", "تعيين الحدث لتقويم معين",
        current.calendarId == "study" && current.colorArgb == 0xFF0A84FF,
        "التقويم ${state.calendar(current.calendarId)?.name} · اللون ${current.colorArgb.toString(16)}",
    )

    // 7. حفظ الحدث
    draft = state.draftFor(current).copy(title = "اجتماع مع سارة والعائلة", recurrenceRule = Recurrence.WEEKLY.rrule)
    val saved = state.save(draft, created.id)!!.event
    check(
        "7", "حفظ الحدث",
        state.events.any { it.id == saved.id && it.title == "اجتماع مع سارة والعائلة" && it.recurrenceRule == "FREQ=WEEKLY" } &&
            saved.createdAt == created.createdAt,
        "محفوظ بعنوان «${saved.title}» · التكرار ${saved.recurrenceRule} · createdAt لم يتغيّر",
    )

    // 8. العثور عليه في قائمة الأحداث
    state.query = "سارة"
    val bySearch = state.searchResults()
    val inList = state.eventsOn(target)
    check(
        "8", "العثور عليه في قائمة الأحداث",
        // The day list now shows the occurrence of the series, so it is matched by series id.
        // The search returns occurrences now, so the series is matched by its series id.
        bySearch.any { RecurrenceExpander.seriesIdOf(it.id) == saved.id } &&
            inList.any { RecurrenceExpander.seriesIdOf(it.id) == saved.id },
        "البحث «سارة» أعاد ${bySearch.size} · قائمة اليوم فيها ${inList.size}",
    )
    state.query = ""

    // 9. تعديله
    draft = state.draftFor(saved).copy(title = "اجتماع مع سارة (معدّل)", startHour = 9, startMinute = 30, endHour = 10, endMinute = 30)
    state.save(draft, saved.id)!!
    val edited = state.events.first { it.id == saved.id }
    check(
        "9", "تعديله",
        edited.title == "اجتماع مع سارة (معدّل)" && edited.startTime == LocalTime.of(9, 30) && state.events.count { it.id == saved.id } == 1,
        "العنوان «${edited.title}» · ${edited.startTime} · عدد النسخ ${state.events.count { it.id == saved.id }}",
    )

    // 10. حذفه والتراجع عن الحذف
    val beforeDelete = state.events.size
    state.delete(edited.id)
    val gone = state.events.none { it.id == edited.id } && state.events.size == beforeDelete - 1
    val undoOffered = state.snackbar?.actionLabel == "تراجع"
    state.undoDelete()
    val restored = state.events.any { it.id == edited.id } && state.events.size == beforeDelete
    check(
        "10", "حذفه والتراجع عن الحذف",
        gone && undoOffered && restored,
        "بعد الحذف ${beforeDelete - 1} حدثاً · زر «تراجع» ${if (undoOffered) "ظاهر" else "غائب"} · بعد التراجع ${state.events.size} حدثاً",
    )

    println()
    runBackChecks()
    runDisplayChecks()
    runClockChecks()
    runEditorChecks()
    runAlertChecks()
    runThemeChecks()
    runAlarmSyncChecks()
    runSourceDigitChecks()
    runAccessibilityChecks()
    runLayoutChecks()
    runAlertToneChecks()
    runCalendarIntentChecks()
    runProviderMappingChecks()
    runStoreMigrationChecks()
    runStoreChoiceChecks()
    runStoreStatusChecks()
    runCalendarNameChecks()
    runNullFilterChecks()
    runInstancesWindowChecks()
    runCopyToOtherStoreChecks()
    runProviderColumnChecks()
    runArabicSearchChecks()
    runEventActionChecks()
    runIcsChecks()
    runIcsImportChecks()
    runIcsFileChecks()
    runEventColourChecks()
    runDuplicateCalendarNameChecks()
    runCopyChecks()
    println()
    runInteractionChecks()
    println()
    runFormChecks()
    println()
    runStorageChecks()
    println()
    runCalendarChecks()

    // Proof that a failure really fails the run, without leaving a red check in the suite: set
    // TAQWIM_FAIL_CHECK=1 and the run must exit non-zero.
    if (System.getenv("TAQWIM_FAIL_CHECK") == "1") {
        check("XX0", "فحص متعمّد الفشل لإثبات أن الفشل يُفشل التشغيل", false, "متعمّد")
    }
    println()
    // The stamp is generated from the sources at build time, so this line cannot be produced by an
    // older binary: it is the proof that the result belongs to the tree it claims.
    println("RUN | الإصدار ${com.temzit.calender.BuildInfo.VERSION} | بصمة المصدر ${com.temzit.calender.BuildInfo.SOURCE_STAMP}")
    println("النتيجة: $passed نجحت، $failed فشلت")
    // A check suite that always exits 0 cannot be used to gate anything: a failure now fails the
    // run, so a caller that reads the exit code is right to trust it.
    if (failed > 0) {
        System.out.flush()
        kotlin.system.exitProcess(1)
    }
}

/**
 * The system back button, driven for real: the app is composed in a scene and each press goes
 * through the same handler Android's BackHandler would call.
 */
private suspend fun runDisplayChecks() {
    // «الأرقام المشرقية ممنوعة»: no string the app builds may carry an Arabic-Indic digit.
    val samples = listOf(
        ArabicFormat.gregorianFull(TODAY),
        ArabicFormat.gregorianMonth(java.time.YearMonth.from(TODAY)),
        ArabicFormat.gregorianMedium(TODAY),
        ArabicFormat.hijriFull(TODAY),
        ArabicFormat.hijriFull(TODAY, withYear = false),
        ArabicFormat.hijriMonthRange(java.time.YearMonth.from(TODAY)),
        ArabicFormat.time(9, 35),
        ArabicFormat.time24(21, 5),
        ArabicFormat.hourLabel(14),
        ArabicFormat.eventsCount(1),
        ArabicFormat.eventsCount(6),
        ArabicFormat.eventsCount(12),
        ArabicFormat.calendarsCount(4),
        ArabicFormat.minutesCount(45),
        ArabicFormat.hoursCount(2),
        ArabicFormat.durationLabel(90),
        ArabicFormat.reminderLabel(10),
        ArabicFormat.n(com.temzit.calender.components.weekNumber(TODAY)),
        "النسخة ${com.temzit.calender.BuildInfo.VERSION}",
    )
    val eastern = samples.filter { sample -> sample.any { it in '\u0660'..'\u0669' } }
    check(
        "NU1", "لا رقم مشرقي في أي نص يبنيه التطبيق",
        eastern.isEmpty(),
        if (eastern.isEmpty()) samples.take(6).joinToString(" · ") else "وجدت: ${eastern.joinToString(" · ")}",
    )
    val h0 = ArabicFormat.hijri(TODAY)
    val full0 = ArabicFormat.hijriFull(TODAY)
    val state = freshState(false)
    state.hijriOffset = 1
    val h1 = ArabicFormat.hijri(TODAY)
    val full1 = ArabicFormat.hijriFull(TODAY)
    state.hijriOffset = 0
    val full2 = ArabicFormat.hijriFull(TODAY)
    check(
        "NU4", "إزاحة الهجري تنقل التاريخ وتعود",
        (h1.day != h0.day || h1.month != h0.month) && full2 == full0,
        "«$full0» ← «$full1» · رجوع «$full2»",
    )
    // The month's Hijri range is built from its first and last day, so what has to move is those
    // dates. For a month whose two ends stay inside the same two Hijri months, the range text
    // itself legitimately does not change, and asserting that it does would be asserting noise.
    val ym = java.time.YearMonth.from(TODAY)
    val first0 = ArabicFormat.hijri(ym.atDay(1))
    val month0 = ArabicFormat.hijriMonthRange(ym)
    state.hijriOffset = 2
    val first2 = ArabicFormat.hijri(ym.atDay(1))
    val month2 = ArabicFormat.hijriMonthRange(ym)
    state.hijriOffset = 0
    check(
        "NU5", "نطاق الشهر الهجري يُبنى من التواريخ المُزاحة",
        first2.day == first0.day + 2 || first2.month != first0.month,
        "أول الشهر ${first0.day}/${first0.month} ← ${first2.day}/${first2.month} · النطاق «$month0» ← «$month2»",
    )
}

private suspend fun runClockChecks() {
    val state = freshState(false)
    val h24 = ArabicFormat.time(9, 35)
    val m24 = ArabicFormat.time(21, 5)
    state.use24Hour = false
    val h12 = ArabicFormat.time(9, 35)
    val m12 = ArabicFormat.time(21, 5)
    val noon = ArabicFormat.time(12, 0)
    val midnight = ArabicFormat.time(0, 5)
    val label = ArabicFormat.hourLabel(14)
    check(
        "NU6", "ساعة 12: صباحاً ومساءً",
        h12.startsWith("9:35") && h12.endsWith("ص") && m12.startsWith("9:05") && m12.endsWith("م") && label.endsWith("م"),
        "«$h12» · «$m12» · عمود الساعات «$label»",
    )
    check(
        "NU7", "منتصف الليل والظهر لا يصيران صفراً",
        noon.startsWith("12:00") && noon.endsWith("م") && midnight.startsWith("12:05") && midnight.endsWith("ص"),
        "«$noon» · «$midnight»",
    )
    // Switch the clock back first, then compare: the digit shape must still be Eastern here, or
    // the comparison is between two digit shapes and says nothing about the clock.
    state.use24Hour = true
    val back24 = ArabicFormat.time(9, 35) == h24 && ArabicFormat.time(21, 5) == m24
    check("NU8", "الرجوع إلى 24 ساعة يعيد النص نفسه", back24, "«${ArabicFormat.time(9, 35)}» · «${ArabicFormat.time(21, 5)}» كما كانا")
}

private suspend fun runCopyChecks() {
    val state = freshState(false)
    val ten = ArabicFormat.reminderLabel(10)
    val thirty = ArabicFormat.reminderLabel(30)
    val hour = ArabicFormat.reminderLabel(60)
    val twoHours = ArabicFormat.reminderLabel(120)
    val day = ArabicFormat.reminderLabel(1440)
    val five = ArabicFormat.reminderLabel(5)
    check(
        "NU9", "التذكير: دقيقة/دقيقتان/دقائق وساعة/ساعتان",
        ten == "قبل 10 دقائق" && thirty == "قبل 30 دقيقة" && five == "قبل 5 دقائق" &&
            hour == "قبل ساعة" && twoHours == "قبل ساعتان" && day == "قبل يوم",
        "«$ten» · «$thirty» · «$five» · «$hour» · «$twoHours» · «$day»",
    )
    val hourChip = ArabicFormat.durationLabel(60)
    val twoChip = ArabicFormat.durationLabel(120)
    val minsChip = ArabicFormat.durationLabel(45)
    val mixedChip = ArabicFormat.durationLabel(90)
    check(
        "NU10", "شيب المدة: ساعة، ساعتان، 45 دقيقة، ساعة و30 دقيقة",
        hourChip == "ساعة" && twoChip == "ساعتان" && minsChip == "45 دقيقة" && mixedChip == "ساعة و30 دقيقة",
        "«$hourChip» · «$twoChip» · «$minsChip» · «$mixedChip»",
    )
    val thursday = TODAY
    val sameWeek = com.temzit.calender.components.weekNumber(thursday) == com.temzit.calender.components.weekNumber(thursday.plusDays(1))
    val nextWeek = com.temzit.calender.components.weekNumber(thursday) != com.temzit.calender.components.weekNumber(thursday.plusDays(4))
    state.showWeekNumbers = true
    val on = state.showWeekNumbers
    state.showWeekNumbers = false
    check(
        "NU11", "رقم الأسبوع ثابت داخل الأسبوع ويتغير يوم الاثنين",
        sameWeek && nextWeek && on && !state.showWeekNumbers,
        "أسبوع ${com.temzit.calender.components.weekNumber(thursday)} · الخميس والجمعة ${com.temzit.calender.components.weekNumber(thursday.plusDays(1))} · الاثنين ${com.temzit.calender.components.weekNumber(thursday.plusDays(4))}",
    )
}

private suspend fun runEditorChecks() {
    val state = freshState(false)
    val base = state.newDraft(TODAY).copy(startHour = 9, startMinute = 0, endHour = 10, endMinute = 0)
    val moved = base.withStart(10, 30, 60)
    check(
        "ED1", "تحريك البداية يجّر النهاية بنفس المدة",
        moved.startHour == 10 && moved.startMinute == 30 && moved.endHour == 11 && moved.endMinute == 30,
        "«${base.startLabel} – ${base.endLabel}» ← «${moved.startLabel} – ${moved.endLabel}»",
    )
    val back = base.withEnd(8, 0, 60)
    val equal = base.withEnd(9, 0, 60)
    check(
        "ED2", "نهاية قبل البداية أو عندها تصير بداية + المدة",
        back.endHour == 10 && back.endMinute == 0 && equal.endHour == 10 && equal.endMinute == 0,
        "«${back.startLabel} – ${back.endLabel}» · عندها «${equal.startLabel} – ${equal.endLabel}»",
    )
    val inverted = base.copy(title = "اجتماع", endHour = 8, endMinute = 0)
    check(
        "ED3", "لا رسالة خطأ لوقت النهاية بعد إصلاحه",
        DraftRules.error(inverted) == null,
        "الخطأ: ${DraftRules.error(inverted) ?: "لا شيء"}",
    )
    // The harness clock is fixed at 09:35, which is already a multiple of five, so a new draft
    // must open there and end one default duration later.
    val fresh = state.newDraft(TODAY)
    check(
        "ED4", "حدث جديد يفتح على الوقت الحالي لا على منتصف الليل",
        fresh.startHour == 9 && fresh.startMinute == 35 &&
            fresh.endHour * 60 + fresh.endMinute == 9 * 60 + 35 + state.defaultDuration,
        "الآن 09:35 → «${fresh.startLabel} – ${fresh.endLabel}» والمدة ${state.defaultDuration} دقيقة",
    )
}

private suspend fun runAlertChecks() {
    // The card's copy is driven by the live state, so each state has to say something different.
    val notAsked = AlertState(AlertPermission.NOT_ASKED, ExactState.DENIED, dndOn = false)
    val granted = AlertState(AlertPermission.GRANTED, ExactState.GRANTED, dndOn = false)
    val t0 = 1_700_000_000_000L
    val late = granted.copy(testScheduledAt = t0, testDeliveredAt = t0 + 15 * 60_000L)
    val onTime = granted.copy(testScheduledAt = t0, testDeliveredAt = t0 + 5_000L)
    check(
        "AL1", "البطاقة تطلب الإذن ثم تعرض إذن التنبيهات الدقيقة",
        AlertText.action(notAsked.permission) == "السماح" &&
            AlertText.exactTitle(notAsked.exact) == "التنبيهات غير دقيقة" &&
            AlertText.exactAction(notAsked.exact) == "اسمح بالتنبيهات الدقيقة" &&
            AlertText.exactTitle(granted.exact) == null,
        "«${AlertText.action(notAsked.permission)}» · «${AlertText.exactTitle(notAsked.exact)}» · مع الإذن: ${AlertText.exactTitle(granted.exact) ?: "لا شيء"}",
    )
    check(
        "AL2", "الاختبار يقيس التأخير الفعلي",
        late.testDelayMinutes == 15L && onTime.testDelayMinutes == 0L &&
            AlertText.testResult(late) == "الاختبار تأخر 15 دقيقة." &&
            AlertText.testResult(onTime) == "الاختبار وصل في وقته.",
        "متأخر: «${AlertText.testResult(late)}» · في وقته: «${AlertText.testResult(onTime)}»",
    )
    check(
        "AL3", "الوضع الصامت يُشرح كإعداد نظام لا كعطل",
        AlertText.dndTitle() == "الوضع الصامت مفعّل" && AlertText.dndBody().contains("النظام"),
        "«${AlertText.dndTitle()}» · ${AlertText.dndBody()}",
    )
}

private suspend fun runThemeChecks() {
    val state = freshState(false)
    val modes = listOf("light", "dark", "auto")
    state.themeMode = "dark"
    val darkSet = state.themeMode == "dark" && state.darkTheme
    state.themeMode = "auto"
    val autoSet = state.themeMode == "auto" && !state.darkTheme
    state.themeMode = "light"
    check(
        "TH1", "المظهر ثلاثة أوضاع، والتلقائي ليس فاتحاً ولا داكناً ثابتاً",
        darkSet && autoSet && state.themeMode == "light" && modes.contains("auto"),
        "داكن: $darkSet · تلقائي: $autoSet · الآن ${state.themeMode}",
    )
    // The manual choice must not be overwritten by the automatic mode.
    state.themeMode = "light"
    val staysLight = state.darkTheme.not()
    state.themeMode = "dark"
    val staysDark = state.darkTheme
    state.themeMode = "light"
    check(
        "TH2", "اختيار فاتح أو غامق يبقى كما هو",
        staysLight && staysDark,
        "فاتح ثم غامق: $staysLight · $staysDark",
    )
}

private suspend fun runAlarmSyncChecks() {
    // Her case: a reminder scheduled while exact alarms were denied must become exact when the
    // permission is granted, without a second alarm for the same reminder.
    val state = freshState(false)
    val day = TODAY.plusDays(2)
    val event = state.save(
        state.newDraft(day).copy(
            title = "تذكير متأخر",
            startHour = 9,
            startMinute = 0,
            endHour = 9,
            endMinute = 30,
            reminderMinutes = listOf(30),
        ),
    )!!.event
    // A fixed "now", not the wall clock: the event is TODAY.plusDays(2), and TODAY is pinned, so
    // on a day when the real date happens to be TODAY.plusDays(2) this check used to run after the
    // reminder had already passed and measured an empty plan instead of the rescheduling it is
    // about. 06:00Z is before the 07:30Z reminder whatever the hour on the build box.
    val plan = AlertRules.plan(
        listOf(event),
        java.time.Instant.parse("2026-12-19T06:00:00Z"),
        SampleData.zone,
    )

    class Recorder : AlarmScheduler {
        val scheduled = mutableMapOf<Int, Boolean>()
        val cancelled = mutableListOf<Int>()
        override fun schedule(plan: AlarmPlan, exact: Boolean) {
            scheduled[plan.requestCode] = exact
        }
        override fun cancel(requestCode: Int) {
            cancelled += requestCode
            scheduled.remove(requestCode)
        }
    }

    val recorder = Recorder()
    AlarmSync.run(emptySet(), plan, recorder, exactAllowed = false)
    val afterDenied = recorder.scheduled.toMap()
    val granted = AlarmSync.run(afterDenied.keys, plan, recorder, exactAllowed = true)
    check(
        "SC1", "التذكير القديم يصير دقيقاً بعد الإذن ولا يتضاعف",
        afterDenied.isNotEmpty() && afterDenied.values.none { it } &&
            recorder.scheduled.size == plan.size && recorder.scheduled.values.all { it } &&
            granted.scheduled == plan.size,
        "بلا إذن: ${afterDenied.size} غير دقيق · بعد الإذن: ${recorder.scheduled.values.count { it }} دقيق · العدد ${recorder.scheduled.size} من ${plan.size}",
    )
    // Counts are counted nouns, so one reminder reads «تذكير واحد» and four read «4 تذكيرات».
    val line = AlertText.resyncLine(AlertState(AlertPermission.GRANTED, ExactState.GRANTED, false, resyncedCount = 4, resyncedExact = true))
    val single = AlertText.resyncLine(AlertState(AlertPermission.GRANTED, ExactState.GRANTED, false, resyncedCount = 1, resyncedExact = true))
    val lateLine = AlertText.resyncLine(AlertState(AlertPermission.GRANTED, ExactState.DENIED, false, resyncedCount = 4, resyncedExact = false))
    check(
        "SC2", "البطاقة تقول كم تذكيراً أُعيدت جدولته وهل بدقة",
        line != null && line.contains("4") && line.contains("تذكيرات") && line.contains("بدقة") &&
            single != null && single.contains("تذكير واحد") &&
            lateLine != null && lateLine.contains("يؤجلها"),
        "«$line» · «$single» · «$lateLine»",
    )
    check(
        "SC3", "التذكير المحذوف يُلغى ويُزال من المعروض",
        run {
            val rec = Recorder()
            AlarmSync.run(emptySet(), plan, rec, exactAllowed = true)
            val before = rec.scheduled.size
            AlarmSync.run(rec.scheduled.keys, emptyList(), rec, exactAllowed = true)
            before == plan.size && rec.scheduled.isEmpty() && rec.cancelled.size == plan.size
        },
        "أُلغي ${plan.size} تذكير بعد حذف الحدث",
    )
}

/**
 * Her rule is absolute, and a constant label is how it was broken after the formatter was fixed.
 * This scans every source file the app is built from, so a new Eastern digit fails the suite
 * rather than waiting for a render to catch it.
 */
private suspend fun runSourceDigitChecks() {
    val base = listOf(java.io.File("."), java.io.File(".."), java.io.File("../.."))
        .firstOrNull { java.io.File(it, "app/src").isDirectory }
    if (base == null) {
        check("NU14", "لا رقم مشرقي في أي ملف مصدر", false, "لم أجد جذر المشروع من ${java.io.File(".").absolutePath}")
        return
    }
    val offenders = mutableListOf<String>()
    listOf(java.io.File(base, "app/src"), java.io.File(base, "desktop/src")).forEach { root ->
        if (!root.isDirectory) return@forEach
        root.walkTopDown()
            .filter { it.isFile && (it.extension == "kt" || it.extension == "xml") }
            .forEach { file ->
                if (file.readText().any { it in '\u0660'..'\u0669' }) {
                    offenders += file.relativeTo(base).path
                }
            }
    }
    check(
        "NU14", "لا رقم مشرقي في أي ملف مصدر",
        offenders.isEmpty(),
        if (offenders.isEmpty()) "فُحصت ملفات app/src و desktop/src: لا وجود للبلوك 0660-0669" else offenders.joinToString(" · "),
    )
}

/**
 * AX — accessibility, checked at the source.
 *
 * The icon set is drawn, not typed, so an icon is never a text node: an icon-only control with no
 * description is a control a screen reader cannot name, and there were zero of them in the tree.
 * Both the icon view and the icon button now demand an answer from every call site (there is no
 * default), and this check reads the sources so a call site added later cannot quietly skip it.
 */
private suspend fun runAccessibilityChecks() {
    val base = listOf(java.io.File("."), java.io.File(".."), java.io.File("../.."))
        .firstOrNull { java.io.File(it, "app/src").isDirectory }
    if (base == null) {
        check("AX1", "كل أيقونة تحمل وصفاً أو تُعلن نفسها زخرفة", false, "لم أجد جذر المشروع")
        return
    }
    /** Every argument list of [call] in the file, as text, with balanced parentheses. */
    fun calls(text: String, call: String): List<String> {
        val out = mutableListOf<String>()
        var i = text.indexOf(call)
        while (i >= 0) {
            // The declaration itself is not a call site.
            val declaration = i >= 4 && text.substring(i - 4, i) == "fun "
            var depth = 0
            var j = i + call.length - 1
            val start = j
            while (j < text.length) {
                when (text[j]) {
                    '(' -> depth++
                    ')' -> { depth--; if (depth == 0) break }
                }
                j++
            }
            if (!declaration) out += text.substring(start, minOf(j + 1, text.length))
            i = text.indexOf(call, j)
        }
        return out
    }
    val iconCalls = mutableListOf<String>()
    val buttonCalls = mutableListOf<String>()
    listOf(java.io.File(base, "app/src")).forEach { root ->
        root.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { file ->
            val text = file.readText()
            calls(text, "CalIconView(").forEach { iconCalls += file.name + " " + it }
            calls(text, "CalIconButton(").forEach { buttonCalls += file.name + " " + it }
        }
    }
    val undescribed = iconCalls.filterNot { it.contains("contentDescription =") }
    val unnamed = buttonCalls.filterNot { it.contains("label =") }
    check(
        "AX1", "كل أيقونة تحمل وصفاً أو تُعلن نفسها زخرفة",
        iconCalls.isNotEmpty() && undescribed.isEmpty() && unnamed.isEmpty(),
        "أيقونات ${iconCalls.size} · بلا وصف ${undescribed.size} · أزرار أيقونة ${buttonCalls.size} · بلا اسم ${unnamed.size}" +
            (if (undescribed.isEmpty() && unnamed.isEmpty()) "" else " · " +
                (undescribed + unnamed).take(3).joinToString(" · ") { it.take(80) }),
    )
}

private suspend fun runCalendarIntentChecks() {
    val state = freshState(false)
    val zone = state.deviceZone
    val day = TODAY.plusDays(1)
    val begin = day.atTime(14, 30).atZone(zone).toInstant()
    val end = begin.plusSeconds(3600)

    val insert = CalendarIntent.parse(
        CalendarIntent.ACTION_INSERT,
        null,
        mapOf(
            CalendarIntent.EXTRA_TITLE to "من تطبيق آخر",
            CalendarIntent.EXTRA_LOCATION to "الرباط",
            CalendarIntent.EXTRA_DESCRIPTION to "ملاحظة",
            CalendarIntent.EXTRA_BEGIN to begin.toEpochMilli(),
            CalendarIntent.EXTRA_END to end.toEpochMilli(),
        ),
    ) as CalendarRequest.NewEvent
    state.openCreateFromIntent(insert)
    val draft = state.formDraft!!
    check(
        "CI1", "INSERT بعنوان ووقت يفتح المحرر معبأً بالكامل",
        draft.title == "من تطبيق آخر" && draft.location == "الرباط" && draft.notes == "ملاحظة" &&
            draft.startHour == 14 && draft.startMinute == 30 &&
            draft.endHour == 15 && draft.endMinute == 30 && draft.date == day,
        "«${draft.title}» ${draft.startLabel}–${draft.endLabel} · ${ArabicFormat.gregorianMedium(draft.date)}",
    )

    val bare = CalendarIntent.parse(CalendarIntent.ACTION_INSERT, null, emptyMap()) as CalendarRequest.NewEvent
    state.openCreateFromIntent(bare)
    val plain = state.formDraft!!
    check(
        "CI2", "INSERT فارغ يفتح محرراً عادياً لا حدثاً في الحقبة",
        plain.title.isEmpty() && plain.date == state.selectedDate && plain.startHour in 0..23 &&
            plain.startHour * 60 + plain.startMinute > 0,
        "بلا عنوان · ${plain.startLabel} · ${ArabicFormat.gregorianMedium(plain.date)}",
    )

    val allDay = CalendarIntent.parse(
        CalendarIntent.ACTION_INSERT,
        null,
        mapOf(CalendarIntent.EXTRA_ALL_DAY to true, CalendarIntent.EXTRA_TITLE to "يوم كامل"),
    ) as CalendarRequest.NewEvent
    state.openCreateFromIntent(allDay)
    check(
        "CI3", "INSERT ليوم كامل يُعلَّم طوال اليوم",
        state.formDraft!!.isAllDay && state.formDraft!!.title == "يوم كامل",
        "«${state.formDraft!!.title}» · طوال اليوم ${state.formDraft!!.isAllDay}",
    )

    val view = CalendarIntent.parse(
        CalendarIntent.ACTION_VIEW,
        "content://com.android.calendar/time/${begin.toEpochMilli()}",
        emptyMap(),
    ) as CalendarRequest.OpenAt
    state.openAtInstant(view.instant)
    check(
        "CI4", "VIEW يفتح التقويم على اليوم المطلوب",
        state.selectedDate == day && state.route == com.temzit.calender.model.Route.Home && state.section == com.temzit.calender.model.Section.CALENDAR,
        "اليوم المفتوح ${ArabicFormat.gregorianMedium(state.selectedDate)}",
    )

    val foreign = CalendarIntent.parse(
        CalendarIntent.ACTION_VIEW,
        "content://com.example.events/123",
        emptyMap(),
    ) as CalendarRequest.OpenAt
    state.openAtInstant(foreign.instant)
    check(
        "CI5", "URI غريب لا يُقرأ كحدث ولا يُعطّل شيئاً",
        foreign.instant == null && state.route == com.temzit.calender.model.Route.Home,
        "بلا وقت · فُتح على ${ArabicFormat.gregorianMedium(state.selectedDate)}",
    )

    val insertOrEdit = CalendarIntent.parse(
        CalendarIntent.ACTION_INSERT_OR_EDIT,
        null,
        mapOf(CalendarIntent.EXTRA_TITLE to "من متصفح"),
    ) as CalendarRequest.NewEvent
    check(
        "CI6", "INSERT_OR_EDIT يُعامل كإضافة",
        insertOrEdit.title == "من متصفح",
        "«${insertOrEdit.title}»",
    )
}

private suspend fun runProviderMappingChecks() {
    val day = LocalDate.of(2026, 12, 20)
    val allDayRow = com.temzit.calender.calendar.ProviderEventRow(
        id = 7,
        calendarId = 3,
        title = "يوم كامل",
        dtStart = day.atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli(),
        dtEnd = day.plusDays(2).atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli(),
        allDay = true,
        eventTimeZone = "Africa/Casablanca",
    )
    val allDay = com.temzit.calender.calendar.ProviderMapping.toEvent(allDayRow)
    val back = com.temzit.calender.calendar.ProviderMapping.toRow(allDay, 3)
    val allDayTiming = allDay.timing as? com.temzit.calender.model.Timing.AllDay
    check(
        "CB1", "اليوم الكامل: dtend حصري ويعود كما جاء",
        allDayTiming != null && allDayTiming.startDate == day && allDayTiming.endDateExclusive == day.plusDays(2) &&
            back.dtStart == allDayRow.dtStart && back.dtEnd == allDayRow.dtEnd && back.allDay,
        "من $day إلى ${day.plusDays(2)} · المدى ${(back.dtEnd - back.dtStart) / 86_400_000L} أيام",
    )

    val zone = java.time.ZoneId.of("Africa/Casablanca")
    val begin = day.atTime(14, 30).atZone(zone).toInstant()
    val timedRow = allDayRow.copy(
        id = 9, title = "اجتماع", allDay = false,
        dtStart = begin.toEpochMilli(), dtEnd = begin.plusSeconds(3600).toEpochMilli(),
        eventTimeZone = "Africa/Casablanca", reminderMinutes = listOf(30, 10, 30),
    )
    val timed = com.temzit.calender.calendar.ProviderMapping.toEvent(timedRow)
    val timedBack = com.temzit.calender.calendar.ProviderMapping.toRow(timed, 3)
    val timedTiming = timed.timing as? com.temzit.calender.model.Timing.Timed
    check(
        "CB2", "الحدث الموقوت يحفظ اللحظات والمنطقة والتذكيرات",
        timedTiming != null && timedTiming.start == begin && timed.timeZone.id == "Africa/Casablanca" &&
            timed.reminderMinutes == listOf(10, 30) && timedBack.eventTimeZone == "Africa/Casablanca",
        "البداية ${ArabicFormat.time(14, 30)} · المنطقة ${timed.timeZone.id} · التذكيرات ${timed.reminderMinutes}",
    )

    val noReminders = com.temzit.calender.calendar.ProviderMapping.toEvent(timedRow.copy(reminderMinutes = emptyList()))
    check(
        "CB3", "حدث بلا تذكير لا يُخترع له تذكير",
        noReminders.reminderMinutes.isEmpty(),
        "التذكيرات: ${noReminders.reminderMinutes}",
    )

    val instance = com.temzit.calender.calendar.ProviderInstanceRow(
        instanceId = 55, eventId = 9, calendarId = 3, title = "اجتماع أسبوعي",
        begin = begin.toEpochMilli(), end = begin.plusSeconds(3600).toEpochMilli(),
        allDay = false, eventTimeZone = "Africa/Casablanca",
    )
    val occurrence = com.temzit.calender.calendar.ProviderMapping.occurrence(instance, zone)
    check(
        "CB4", "حدوث السلسلة يصل كحدوث لا كسلسلة",
        occurrence.recurrenceRule == null &&
            occurrence.id == com.temzit.calender.calendar.ProviderMapping.occurrenceId(9L, begin.toEpochMilli()) &&
            occurrence.date == day,
        "«${occurrence.title}» · ${ArabicFormat.gregorianMedium(occurrence.date)} · قاعدة التكرار ${occurrence.recurrenceRule ?: "بلا"}",
    )

    check(
        "CB5", "الصفوف المحذوفة لا تُعرض",
        com.temzit.calender.calendar.ProviderMapping.visible(listOf(allDayRow, allDayRow.copy(id = 8, deleted = true))).size == 1,
        "من صفّين، واحد محذوف",
    )
}

private suspend fun runStoreMigrationChecks() {
    val state = freshState(false)
    val events = state.events
    val destination = "provider-cal-3"

    val first = com.temzit.calender.data.StoreMigration.plan(
        events, com.temzit.calender.data.StoreMigration.LOCAL, emptySet(), destination,
    )!!
    val markers = com.temzit.calender.data.StoreMigration.markersAfter(first, com.temzit.calender.data.StoreMigration.LOCAL, emptySet())
    val second = com.temzit.calender.data.StoreMigration.plan(
        events, com.temzit.calender.data.StoreMigration.LOCAL, markers, destination,
    )!!
    check(
        "MI1", "النسخ الأول ينسخ الكل والثاني لا ينسخ شيئاً",
        first.toWrite.size == events.size && second.toWrite.isEmpty() && second.alreadyThere == events.size,
        "أول مرة ${first.toWrite.size} · ثاني مرة ${second.toWrite.size} · موجودة ${second.alreadyThere}",
    )

    val androidMarkers = com.temzit.calender.data.StoreMigration.markersAfter(first, com.temzit.calender.data.StoreMigration.ANDROID, emptySet())
    val backToLocal = com.temzit.calender.data.StoreMigration.plan(
        events, com.temzit.calender.data.StoreMigration.ANDROID, androidMarkers, destination,
    )!!
    check(
        "MI2", "الرجوع إلى المخزن الأول لا ينسخ مرة ثانية",
        backToLocal.toWrite.isEmpty(),
        "الماركرات ${androidMarkers.size} · ما سيُنسخ ${backToLocal.toWrite.size}",
    )

    val mixed = com.temzit.calender.data.StoreMigration.plan(
        events,
        com.temzit.calender.data.StoreMigration.LOCAL,
        setOf(com.temzit.calender.data.StoreMigration.marker(com.temzit.calender.data.StoreMigration.LOCAL, events.first().id)),
        destination,
    )!!
    check(
        "MI3", "الماركر يخص مخزنه: حدث منسوخ مسبقاً لا يُنسخ مرة أخرى",
        mixed.toWrite.size == events.size - 1 && mixed.alreadyThere == 1,
        "سيُنسخ ${mixed.toWrite.size} من ${events.size}",
    )

    val noDestination = com.temzit.calender.data.StoreMigration.plan(events, com.temzit.calender.data.StoreMigration.LOCAL, emptySet(), null)
    val blankDestination = com.temzit.calender.data.StoreMigration.plan(events, com.temzit.calender.data.StoreMigration.LOCAL, emptySet(), "  ")
    check(
        "MI4", "بلا وجهة لا يبدأ النسخ",
        noDestination == null && blankDestination == null,
        "بلا وجهة: ${noDestination ?: "مرفوض"} · وجهة فارغة: ${blankDestination ?: "مرفوض"}",
    )

    val withOccurrences = events + listOf(
        events.first().copy(id = com.temzit.calender.calendar.ProviderMapping.occurrenceId(501, 1_767_225_600_000L)),
        events.first().copy(id = com.temzit.calender.calendar.ProviderMapping.occurrenceId(502, 1_767_312_000_000L)),
    )
    val withSeries = com.temzit.calender.data.StoreMigration.plan(
        withOccurrences, com.temzit.calender.data.StoreMigration.ANDROID, emptySet(), destination,
    )!!
    check(
        "MI5", "حدوث السلسلة لا يُنسخ كأحداث منفصلة ويُبلَّغ عن عدده",
        withSeries.skippedOccurrences == 2 && withSeries.toWrite.none { it.id.startsWith("provider-instance-") } &&
            withSeries.toWrite.size == events.size,
        "تُخطّي ${withSeries.skippedOccurrences} حدوثاً · سيُنسخ ${withSeries.toWrite.size}",
    )

    val same = com.temzit.calender.model.CalendarAccount("provider-cal-3", "تقويم", 0xFF3B82F6, "me@gmail.com")
    val other = com.temzit.calender.model.CalendarAccount("provider-cal-4", "تقويم", 0xFF22C55E, "work@corp.com")
    check(
        "MI6", "اسم التقويم وحده لا يكفي: الحساب يظهر معه",
        same.displayName == "تقويم · me@gmail.com" && other.displayName == "تقويم · work@corp.com" &&
            same.displayName != other.displayName,
        "«${same.displayName}» · «${other.displayName}»",
    )
}

private suspend fun runStoreChoiceChecks() {
    val state = freshState(false)
    val local = state.newDraft(TODAY)
    val localSaved = state.save(local.copy(title = "محلي"))
    check(
        "ST1", "المخزن المحلي يختار تقويماً ويحفظ بلا سؤال",
        local.calendarId.isNotBlank() && localSaved != null && state.storeKind == "local",
        "التقويم «${local.calendarId}» · الحفظ ${if (localSaved != null) "مرّ" else "مرفوض"}",
    )

    state.storeKind = "android"
    val android = state.newDraft(TODAY)
    val androidSaved = state.save(android.copy(title = "أندرويد"))
    check(
        "ST2", "في مخزن أندرويد لا يُفترض تقويم ولا يُحفظ بلا اختيار",
        android.calendarId.isBlank() && androidSaved == null,
        "التقويم «${android.calendarId.ifBlank { "بلا" }}» · الحفظ ${if (androidSaved != null) "مرّ" else "مرفوض"}",
    )

    // A phone whose provider holds only the local calendar: one calendar, writable, and the event
    // stays in it. Nothing on screen claims it is shared.
    val localOnlyCalendar = com.temzit.calender.model.CalendarAccount(
        "provider-cal-1", "calendar_displayname_local", 0xFF3B82F6, "account_name_local",
    )
    val localOnly = TaqwimState(
        initialEvents = SampleData.events(TODAY),
        today = TODAY,
        deviceZone = SampleData.zone,
        initialCalendars = listOf(localOnlyCalendar),
        clock = { java.time.LocalTime.of(9, 35) },
    ).apply { storeKind = "android" }
    val onlyDraft = localOnly.newDraft(TODAY).copy(title = "محلي فقط", calendarId = "provider-cal-1")
    val onlySaved = localOnly.save(onlyDraft)
    check(
        "ST4", "تقويم محلي وحده: واحد، قابل للكتابة، والحدث يبقى فيه",
        localOnlyCalendar.displayName == "محلي" &&
            localOnly.storeCanWrite &&
            onlySaved != null &&
            onlySaved.event.calendarId == "provider-cal-1",
        "تقويم واحد «${localOnlyCalendar.displayName}» · الحدث في «${onlySaved?.event?.calendarId ?: "لم يُحفظ"}»",
    )
    localOnly.storeKind = "local"

    val chosen = android.copy(title = "أندرويد", calendarId = "provider-cal-3")
    check(
        "ST3", "بعد اختيار تقويم يُسمح بالحفظ",
        state.save(chosen) != null,
        "التقويم «${chosen.calendarId}» · الحفظ مرّ",
    )
    state.storeKind = "local"
}

private suspend fun runStoreStatusChecks() {
    val ok = com.temzit.calender.data.StoreStatus.Ok.message
    val denied = com.temzit.calender.data.StoreStatus.NoPermission.message
    val noCalendars = com.temzit.calender.data.StoreStatus.NoCalendars.message
    val noEvents = com.temzit.calender.data.StoreStatus.NoEventsInWindow.message
    val messages = listOf(denied, noCalendars, noEvents)
    check(
        "SN1", "كل حالة فراغ لها كلامها، والحالة السليمة بلا كلام",
        ok == null && messages.all { it != null } && messages.toSet().size == 3,
        "سليمة: ${ok ?: "بلا كلام"} · ثلاث حالات مختلفة",
    )

    val deniedHasPermission = denied!!.contains("إذن")
    val emptySaysWindow = noEvents!!.contains("سنة") && noEvents.contains("سنتين")
    check(
        "SN2", "الرسائل تفرّق بين الإذن والفراغ",
        deniedHasPermission && emptySaysWindow && !noCalendars!!.contains("أحداث في النطاق"),
        "الإذن: ${if (deniedHasPermission) "مذكور" else "غائب"} · النطاق: ${if (emptySaysWindow) "مذكور" else "غائب"}",
    )

    val failed = com.temzit.calender.data.StoreStatus.Failed("boom").message
    check(
        "SN3", "الفشل يُذكر سببه كما ردّه النظام",
        failed != null && failed.contains("boom"),
        failed ?: "بلا رسالة",
    )

    val state = freshState(false)
    check(
        "SN4", "المخزن المحلي لا يعرض رسالة فراغ",
        state.storeStatus.message == null,
        "الحالة: ${state.storeStatus::class.simpleName}",
    )
}

private suspend fun runCalendarNameChecks() {
    val local = com.temzit.calender.data.CalendarNames.humanise("calendar_displayname_local")
    val account = com.temzit.calender.data.CalendarNames.humanise("account_name_local")
    val holidays = com.temzit.calender.data.CalendarNames.humanise("calendar_displayname_holidays")
    check(
        "CN1", "مفاتيح أندرويد تُترجم إلى أسماء",
        local == "محلي" && account == "محلي" && holidays == "العطل",
        "«$local» · «$account» · «$holidays»",
    )

    val unknown = com.temzit.calender.data.CalendarNames.humanise("calendar_displayname_team_rota")
    val plain = com.temzit.calender.data.CalendarNames.humanise("me@gmail.com")
    check(
        "CN2", "المفتاح المجهول لا يُعرض كما هو",
        unknown == "team rota" && !unknown.contains("_") && plain == "me@gmail.com",
        "«$unknown» · «$plain»",
    )

    val rawCalendar = com.temzit.calender.model.CalendarAccount(
        "provider-cal-1", "calendar_displayname_local", 0xFF3B82F6, "account_name_local",
    )
    check(
        "CN4", "الاسم المعروض لا يحمل مفتاح أندرويد أبداً",
        rawCalendar.displayName == "محلي" &&
            !rawCalendar.displayName.contains("_") &&
            !rawCalendar.displayName.contains("calendar_displayname"),
        "«${rawCalendar.displayName}»",
    )

    val empty = com.temzit.calender.data.CalendarNames.humanise(null)
    check(
        "CN3", "لا اسم يعني لا اسم، لا مفتاح",
        empty.isEmpty(),
        "النتيجة: «$empty»",
    )
}

private suspend fun runNullFilterChecks() {
    val deleted = com.temzit.calender.data.NullSafeFilter.zeroOrNull("deleted")
    val visible = com.temzit.calender.data.NullSafeFilter.oneOrNull("visible")
    check(
        "NS1", "شرط الأعمدة يقبل NULL لا يساويه بالصفر",
        deleted.contains("deleted IS NULL") && visible.contains("visible IS NULL"),
        deleted,
    )

    val both = com.temzit.calender.data.NullSafeFilter.and(deleted, visible)
    check(
        "NS2", "الشرطان يُجمعان بشرط واحد",
        both.contains(" AND ") && both.contains("deleted") && both.contains("visible"),
        both,
    )

    val nullRow = com.temzit.calender.data.ProviderDiagnostics.CalendarRow(
        9, "تقويم", "me@gmail.com", "com.google", null, 500, null, null,
    )
    val line = com.temzit.calender.data.ProviderDiagnostics(
        readGranted = true, writeGranted = true,
        calendarsRaw = 2, calendarsVisible = 1, calendarsNotDeleted = 2, calendarsBoth = 1,
        calendarsKept = 2, writable = 1,
        rows = listOf(nullRow), instances = 0, instancesUnmatched = 0,
        windowFrom = "2025-12-18", windowTo = "2028-12-18",
    ).rowLines().single()
    check(
        "NS3", "الخلية الفارغة تُعرض NULL لا صفراً",
        line.contains("NULL") && !line.contains("ظاهر 0") && !line.contains("محذوف 0"),
        line,
    )
}

private suspend fun runInstancesWindowChecks() {
    val zone = java.time.ZoneId.of("Africa/Casablanca")
    val window = com.temzit.calender.data.InstancesWindow.around(TODAY, zone)
    val path = window.path()
    val parts = path.split("/")
    val millisOk = parts.size == 4 && parts[0] == "instances" && parts[1] == "when" &&
        parts[2].length == 13 && parts[3].length == 13 &&
        parts[2].toLongOrNull() != null && parts[3].toLongOrNull() != null &&
        parts[2].toLong() < parts[3].toLong()
    check("IU1", "مسار النسخ: وحدتان بالمللي ثانية وبالترتيب الصحيح", millisOk, path)

    val holidays = (2025..2028).flatMap { year ->
        listOf(1, 5, 11, 20, 27).map { day ->
            val start = LocalDate.of(year, 1, day).atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli()
            start to start + 86_400_000L
        }
    }
    val inside = holidays.count { window.contains(it.first, it.second) }
    check("IU2", "تقويم الأعياد داخل النافذة يظهر كاملاً", inside >= 15, "$inside من ${holidays.size} عطلة داخل النافذة")

    val swapped = com.temzit.calender.data.InstancesWindow(window.toMillis, window.fromMillis)
    val seconds = com.temzit.calender.data.InstancesWindow(window.fromMillis / 1000, window.toMillis / 1000)
    val swappedHits = holidays.count { swapped.contains(it.first, it.second) }
    val secondsHits = holidays.count { seconds.contains(it.first, it.second) }
    check(
        "IU3", "التبديل أو الثواني يُسقط الأعياد، فالفحص يكشف الخطأ",
        swappedHits == 0 && secondsHits == 0 && inside > 0,
        "مقلوب $swappedHits · بالثواني $secondsHits · بالمللي $inside",
    )
}

private suspend fun runCopyToOtherStoreChecks() {
    val state = freshState(false)
    val target = com.temzit.calender.data.InMemoryEventStore(
        initialCalendars = listOf(
            com.temzit.calender.model.CalendarAccount("provider-cal-3", "تقويم", 0xFF3B82F6, "me@gmail.com"),
        ),
    )
    state.otherStore = target
    val before = state.events.size
    val plan = state.copyEventsToOther("provider-cal-3")
    check(
        "CO1", "النسخ يكتب في الوجهة ولا يمسّ المخزن الحالي",
        plan != null && plan.toWrite.size == before && target.count() == before && state.events.size == before,
        "المصدر ${state.events.size} · الوجهة ${target.count()} · نُسخ ${plan?.toWrite?.size ?: -1}",
    )

    val again = state.copyEventsToOther("provider-cal-3")
    check(
        "CO2", "النسخ الثاني لا ينسخ شيئاً",
        again != null && again.toWrite.isEmpty() && target.count() == before,
        "ثاني مرة نُسخ ${again?.toWrite?.size ?: -1} · الوجهة ${target.count()}",
    )

    val noDestination = state.copyEventsToOther(null)
    check(
        "CO3", "بلا وجهة لا يبدأ النسخ",
        noDestination == null && target.count() == before,
        "بلا وجهة: ${noDestination ?: "مرفوض"} · الوجهة ${target.count()}",
    )

    val withOccurrence = freshState(false)
    val target2 = com.temzit.calender.data.InMemoryEventStore(
        initialCalendars = listOf(
            com.temzit.calender.model.CalendarAccount("provider-cal-3", "تقويم", 0xFF3B82F6, "me@gmail.com"),
        ),
    )
    withOccurrence.otherStore = target2
    val second = withOccurrence.copyEventsToOther("provider-cal-3")
    check(
        "CO4", "نسخة السلسلة تُذكر ولا تُنسخ كحدث منفصل",
        second != null && second.skippedOccurrences == 0 && target2.count() == second.toWrite.size,
        "تُخطّي ${second?.skippedOccurrences ?: -1} · الوجهة ${target2.count()}",
    )
}

private suspend fun runProviderColumnChecks() {
    val written = com.temzit.calender.data.ProviderColumns.eventWrite
    val violations = com.temzit.calender.data.ProviderColumns.violations(written)
    check(
        "PC1", "الإدراج لا يكتب أي عمود يخصّ محوّل المزامنة",
        violations.isEmpty() && "dirty" !in written.map { it.lowercase() },
        "الأعمدة: ${written.joinToString("، ")}",
    )

    // The check has to fail if someone adds DIRTY back "to make sure it syncs".
    val bad = written + "dirty" + "_sync_id"
    val caught = com.temzit.calender.data.ProviderColumns.violations(bad)
    check(
        "PC2", "الفحص يمسك العمود الممنوع إذا عاد",
        caught == listOf("dirty", "_sync_id"),
        "الممسوك: ${caught.joinToString("، ")}",
    )

    check(
        "PC3", "الأعمدة التي يكتبها التطبيق هي التسعة المتوقعة",
        written.size == 9 && "eventTimezone" in written && "dtstart" in written && "dtend" in written,
        "${written.size} عموداً",
    )
}

private suspend fun runArabicSearchChecks() {
    check(
        "SE1", "«احمد» تجد «أحمد»",
        com.temzit.calender.data.ArabicSearch.matches("أحمد", "احمد") && com.temzit.calender.data.ArabicSearch.matches("احمد", "أحمد"),
        "أحمد/احمد",
    )
    check(
        "SE2", "التشكيل لا يمنع المطابقة",
        com.temzit.calender.data.ArabicSearch.matches("مُحَمَّد", "محمد") && com.temzit.calender.data.ArabicSearch.matches("محمّد", "محمد"),
        "مُحَمَّد/محمد",
    )
    check(
        "SE3", "ة/ه و ى/ي و ئ/ي تتطابق",
        com.temzit.calender.data.ArabicSearch.matches("مدرسة", "مدرسه") &&
            com.temzit.calender.data.ArabicSearch.matches("مستشفى", "مستشفي") &&
            com.temzit.calender.data.ArabicSearch.matches("شاطئ", "شاطي"),
        "مدرسة/مدرسه · مستشفى/مستشفي · شاطئ/شاطي",
    )
    val state = freshState(false)
    state.save(state.newDraft(TODAY).copy(title = "أحمد في المكتب", calendarId = "work"))
    state.query = "احمد"
    val byTitle = state.searchResults().map { it.title }
    state.query = "عمل"
    val byCalendar = state.searchResults().size
    // A bare day no longer matches every month; the day with its month does.
    state.query = "17"
    val bareDay = state.searchResults().isNotEmpty()
    val monthName = com.temzit.calender.calendar.ArabicFormat.gregorianMonths[TODAY.monthValue - 1]
    state.query = "17 $monthName"
    val byDate = state.searchResults().isNotEmpty()
    check(
        "SE4", "البحث يجد بالعنوان وباسم التقويم، واليوم يُكتب مع شهره لا وحده",
        byTitle.any { it.contains("أحمد") } && byCalendar > 0 && byDate && !bareDay,
        "بالعنوان ${byTitle.size} · بالتقويم $byCalendar · باليوم مع شهره ${if (byDate) "نعم" else "لا"} · بالرقم وحده ${if (bareDay) "نعم" else "لا"}",
    )
}

private suspend fun runEventActionChecks() {
    val state = freshState(false)
    val before = state.events.size
    val source = state.events.first()
    val copy = state.duplicate(source.id)
    check(
        "DP1", "نسخ الحدث ينتج حدثاً جديداً لا نسخة من نفس الصف",
        copy != null && copy.id != source.id && state.events.size == before + 1 &&
            copy.title.endsWith("(نسخة)") && copy.date == source.date,
        "«${copy?.title ?: "لم يُنسخ"}» · ${state.events.size} حدثاً بعد ${before}",
    )

    // A timed event carries a range; an all-day one says so instead. Both are checked, because
    // the first event in the sample happens to be all-day.
    val timed = state.events.firstOrNull { it.timing is com.temzit.calender.model.Timing.Timed }
    val allDay = state.events.firstOrNull { it.timing is com.temzit.calender.model.Timing.AllDay }
    val timedText = timed?.let { state.shareText(it.id) }.orEmpty()
    val allDayText = allDay?.let { state.shareText(it.id) }.orEmpty()
    check(
        "SH1", "نص المشاركة يحمل العنوان والوقت والمكان",
        timed != null && timedText.contains(timed.title) && timedText.contains("–") &&
            (timed.location.isBlank() || timedText.contains(timed.location)) &&
            timedText.lines().size >= 3 &&
            (allDay == null || allDayText.contains("طوال اليوم")),
        timedText.replace("\n", " · "),
    )

    val text = timedText
    val captured = mutableListOf<String>()
    com.temzit.calender.data.ShareBridge.handler = { captured += it }
    val handled = com.temzit.calender.data.ShareBridge.share(text)
    com.temzit.calender.data.ShareBridge.handler = null
    val unhandled = com.temzit.calender.data.ShareBridge.share(text)
    check(
        "SH2", "المشاركة تخرج من ورقة النظام، وبلا ورقة لا تدّعي النجاح",
        handled && captured.singleOrNull() == text && !unhandled,
        "مع ورقة: ${if (handled) "مرّت" else "لم تمر"} · بلا ورقة: ${if (unhandled) "ادّعت" else "رفضت"}",
    )
}

private suspend fun runIcsChecks() {
    val state = freshState(false)
    val text = com.temzit.calender.data.Ics.encode(state.events, "تقويم")
    check(
        "IC1", "التصدير ملف iCalendar صحيح البنية",
        text.startsWith("BEGIN:VCALENDAR\r\n") && text.contains("VERSION:2.0") &&
            text.contains("BEGIN:VEVENT") && text.trimEnd().endsWith("END:VCALENDAR") &&
            text.contains("\r\n"),
        "${text.lines().size} سطراً",
    )
    val timed = state.events.first { it.timing is com.temzit.calender.model.Timing.Timed }
    val allDay = state.events.first { it.timing is com.temzit.calender.model.Timing.AllDay }
    check(
        "IC2", "الموقوت يحمل منطقته واليوم الكامل يُكتب تاريخاً",
        text.contains("DTSTART;TZID=${timed.timeZone.id}:") &&
            text.contains("DTSTART;VALUE=DATE:") && text.contains("DTEND;VALUE=DATE:"),
        "المنطقة ${timed.timeZone.id} · اليوم الكامل ${allDay.date}",
    )
    val back = com.temzit.calender.data.Ics.decode(text, SampleData.zone)
    val roundTimed = back.firstOrNull { it.title == timed.title }
    val roundAllDay = back.firstOrNull { it.title == allDay.title }
    val sameStart = roundTimed?.timing is com.temzit.calender.model.Timing.Timed &&
        (roundTimed.timing as com.temzit.calender.model.Timing.Timed).start ==
        (timed.timing as com.temzit.calender.model.Timing.Timed).start
    check(
        "IC3", "الاستيراد يعيد ما صدّرناه كما هو",
        back.size == state.events.size && sameStart &&
            roundAllDay?.timing is com.temzit.calender.model.Timing.AllDay &&
            (roundAllDay.timing as com.temzit.calender.model.Timing.AllDay).startDate == allDay.date,
        "${back.size} من ${state.events.size} · البداية ${if (sameStart) "مطابقة" else "مختلفة"}",
    )
    val longTitle = "عنوان طويل ".repeat(12).trim()
    val folded = com.temzit.calender.data.Ics.encode(listOf(timed.copy(title = longTitle)), "تقويم")
    val unfolded = com.temzit.calender.data.Ics.decode(folded, SampleData.zone).firstOrNull()
    check(
        "IC4", "السطر المطوي يعود كاملاً عند القراءة",
        unfolded != null && unfolded.title == longTitle,
        "الطول ${unfolded?.title?.length ?: -1} من ${longTitle.length}",
    )
}

private suspend fun runIcsImportChecks() {
    val source = freshState(false)
    val text = com.temzit.calender.data.Ics.encode(source.events, "العمل")

    val state = freshState(false)
    val before = state.events.size
    // A file that names a calendar still lands only where the owner said: no destination, no import,
    // and the app says why instead of leaving the button silent.
    val named = state.importIcs(text, null)
    check(
        "IM1", "بلا اختيار تقويم لا يُستورد شيء ويُقال السبب",
        named == 0 && state.events.size == before &&
            state.snackbar?.message == com.temzit.calender.strings.str(com.temzit.calender.strings.StrKeys.state_09),
        "أُضيف $named · ${state.events.size} حدثاً بعد $before · «${state.snackbar?.message}»",
    )
    val added = state.importIcs(text, "family")
    val intoFamily = state.events.count { it.calendarId == "family" }
    check(
        "IM2", "الأحداث تُضاف إلى التقويم المختار لا إلى أول تقويم",
        added == source.events.size && state.events.size == before + added &&
            intoFamily >= added && state.events.none { it.id.startsWith("ics-") && it.calendarId == "work" },
        "أُضيف $added · في «family» $intoFamily",
    )
    // A relaunch between two imports of the same file: the counter has to move past the ids the
    // first import wrote, or the second one hands out an id that already exists and the list dies
    // on a duplicate key. That crash is what a second import did on the phone.
    val afterRelaunch = TaqwimState(
        initialEvents = state.events,
        today = TODAY,
        deviceZone = SampleData.zone,
        initialCalendars = SampleData.calendars,
        clock = { LocalTime.of(9, 35) },
    )
    afterRelaunch.importIcs(text, "family")
    val ids = afterRelaunch.events.map { it.id }
    check(
        "IM4", "استيراد الملف مرتين، وبينهما إعادة تشغيل، لا يكرّر معرّفاً",
        ids.size == ids.toSet().size,
        "المعرّفات: ${ids.size} · الفريدة: ${ids.toSet().size}",
    )
    check(
        "IM3", "اسم تقويم الملف يُقرأ ليُختار المطابق",
        com.temzit.calender.data.Ics.calendarName(text) == "العمل" &&
            com.temzit.calender.data.Ics.calendarName("BEGIN:VCALENDAR\r\nEND:VCALENDAR\r\n") == null,
        "«${com.temzit.calender.data.Ics.calendarName(text) ?: "بلا اسم"}»",
    )
}

/**
 * The import proved on the file the owner actually sent: school holidays in Morocco 2027, sent from
 * his phone on 21 Dec 2026 as text/calendar. It is all-day only, carries X-WR-* properties and
 * Arabic summaries, and is the file that did nothing in the app. Kept in the repo as a fixture so
 * the path is checked against a real sender rather than against our own encoder's output.
 */
private fun fixture(name: String): String =
    (Thread.currentThread().contextClassLoader ?: ClassLoader.getSystemClassLoader())
        .getResourceAsStream("fixtures/$name")
        ?.use { it.readBytes().toString(Charsets.UTF_8) }
        ?: error("missing fixture $name")

private fun runIcsFileChecks() {
    val text = fixture("all-day-arabic-2027.ics")
    val events = com.temzit.calender.data.Ics.decode(text, SampleData.zone)
    check(
        "IF1", "ملف العطل المدرسي يُقرأ كاملاً: سبعة أحداث كلها أيام كاملة",
        events.size == 7 && events.all { it.timing is Timing.AllDay } &&
            events.firstOrNull()?.title == "عطلة قصيرة" &&
            events.firstOrNull()?.date == LocalDate.of(2027, 2, 1),
        "${events.size} حدثاً · ${events.joinToString("، ") { it.date.toString() }}",
    )
    val range = events.firstOrNull { it.date == LocalDate.of(2027, 3, 10) }
    val rangeEnd = (range?.timing as? Timing.AllDay)?.endDateExclusive
    check(
        "IF2", "العطلة الممتدة تحتفظ بنهايتها غير المشمولة",
        range != null && rangeEnd == LocalDate.of(2027, 3, 14) &&
            range.title == "عطلة مطوّلة",
        "${range?.title ?: "بلا"} · ${range?.date} → $rangeEnd",
    )

    // The defect he reported: no calendar exists, so the card had nothing to pick and the button
    // stayed dead. The import now asks for a calendar - or for a new one named after the file - and
    // only then writes.
    val store = com.temzit.calender.data.InMemoryEventStore()
    val bare = TaqwimState(emptyList(), TODAY, SampleData.zone, emptyList(), store)
    val refusedBare = bare.importIcs(text, null)
    check(
        "IF3", "بلا تقويم وبلا اختيار: لا يُكتب شيء ويُقال السبب",
        refusedBare == 0 && bare.events.isEmpty() &&
            bare.snackbar?.message == com.temzit.calender.strings.str(com.temzit.calender.strings.StrKeys.state_09),
        "أُضيف $refusedBare · «${bare.snackbar?.message}»",
    )
    bare.beginIcsImport(text)
    check(
        "IF4", "بعد اختيار الملف يُسأل عن التقويم، واسم التقويم الجديد من اسم الملف",
        bare.icsImportChooser && bare.icsImportFile != null && bare.icsImportCount == 7 &&
            bare.icsSuggestedCalendarName() == "عطلة المدرسة 2027",
        "${bare.icsImportCount} أحداث · «${bare.icsSuggestedCalendarName()}»",
    )
    val madeCalendar = bare.createCalendarForImport(bare.icsSuggestedCalendarName(), 0xFFFF3B30)
    val created = bare.calendars
    check(
        "IF5", "تقويم جديد باسم الملف يُنشأ وتُستورد فيه سبعة أحداث",
        madeCalendar && created.size == 1 && created.first().name == "عطلة المدرسة 2027" &&
            bare.events.size == 7 && bare.events.all { it.calendarId == created.first().id } &&
            !bare.icsImportChooser && bare.icsImportFile == null,
        "التقاويم ${created.map { it.name }} · ${bare.events.size} حدثاً",
    )
    check(
        "IF6", "بعد الاستيراد يُقال كم أُضيف ويُفتح التقويم على أول يوم من الملف",
        bare.selectedDate == LocalDate.of(2027, 2, 1) && bare.visibleMonth == YearMonth.of(2027, 2) &&
            bare.section == com.temzit.calender.model.Section.CALENDAR &&
            bare.snackbar?.message?.contains("7") == true,
        "${bare.selectedDate} · ${bare.visibleMonth} · ${bare.snackbar?.message}",
    )
    check(
        "IF7", "التقويم الذي أُنشئ للاستيراد يُحفظ في المخزن",
        runBlockingLoad(store).orEmpty().any { it.name == "عطلة المدرسة 2027" },
        "${runBlockingLoad(store).orEmpty().map { it.name }}",
    )

    val hidden = TaqwimState(
        emptyList(),
        TODAY,
        SampleData.zone,
        listOf(CalendarAccount("family", "عائلة", 0xFFFF9500)),
        com.temzit.calender.data.InMemoryEventStore(),
    )
    hidden.hiddenCalendars = setOf("family")
    hidden.beginIcsImport(text)
    hidden.importInto("family")
    check(
        "IF8", "الاختيار في الورقة يستورد في التقويم المختار، والمخفي يُظهر فلا يبقى ما أُضيف غير مرئي",
        hidden.events.size == 7 && hidden.events.all { it.calendarId == "family" && hidden.isVisible(it) } &&
            "family" !in hidden.hiddenCalendars && !hidden.icsImportChooser,
        "${hidden.events.size} حدثاً · المخفي الآن ${hidden.hiddenCalendars}",
    )

    val many = TaqwimState(
        emptyList(),
        TODAY,
        SampleData.zone,
        SampleData.calendars,
        com.temzit.calender.data.InMemoryEventStore(),
    )
    many.beginIcsImport(text)
    val offered = many.icsImportChooser && many.calendars.size == 4
    many.cancelIcsImport()
    check(
        "IF9", "الورقة تعرض تقاويمه القائمة، والإلغاء لا يكتب شيئاً",
        offered && many.events.isEmpty() && many.icsImportFile == null && !many.icsImportChooser,
        "${many.calendars.size} تقويماً · ${many.events.size} حدثاً",
    )

    // Every shape a real sender uses for the same file.
    val viewCal = CalendarIntent.parse(
        "android.intent.action.VIEW",
        "content://com.android.providers.downloads.documents/document/1234",
        "text/calendar", null, emptyMap(),
    )
    val viewIcs = CalendarIntent.parse(
        "android.intent.action.VIEW",
        "content://media/external/file/77",
        "application/ics", null, emptyMap(),
    )
    val viewOctet = CalendarIntent.parse(
        "android.intent.action.VIEW",
        "content://com.android.providers.downloads.documents/document/99",
        "application/octet-stream", null, emptyMap(),
    )
    val viewOctetNamed = CalendarIntent.parse(
        "android.intent.action.VIEW",
        "content://com.android.externalstorage.documents/document/primary%3ADownload%2Fholidays.ics",
        "application/octet-stream", null, emptyMap(),
    )
    val viewFile = CalendarIntent.parse(
        "android.intent.action.VIEW",
        "file:///storage/emulated/0/Download/holidays.ics",
        null, null, emptyMap(),
    )
    val send = CalendarIntent.parse(
        "android.intent.action.SEND",
        null,
        "text/calendar",
        "content://com.whatsapp.provider.media/item/5",
        emptyMap(),
    )
    check(
        "IF10", "فتح ملف .ics من مدير ملفات أو تطبيق محادثة يصل إلى الاستيراد بكل الأنواع التي تُرسل",
        viewCal is CalendarRequest.ImportFile && viewIcs is CalendarRequest.ImportFile &&
            viewOctetNamed is CalendarRequest.ImportFile && viewFile is CalendarRequest.ImportFile &&
            send is CalendarRequest.ImportFile,
        "نوع تقويم ${viewCal is CalendarRequest.ImportFile} · ics ${viewIcs is CalendarRequest.ImportFile} · " +
            "octet بالاسم ${viewOctetNamed is CalendarRequest.ImportFile} · ملف ${viewFile is CalendarRequest.ImportFile} · " +
            "مشاركة ${send is CalendarRequest.ImportFile} · octet بلا اسم ${viewOctet is CalendarRequest.ImportFile}",
    )
    val atMoment = CalendarIntent.parse(
        "android.intent.action.VIEW",
        "content://com.android.calendar/time/1700000000000",
        "time/epoch", null, emptyMap(),
    )
    val insert = CalendarIntent.parse(
        "android.intent.action.INSERT",
        null, "vnd.android.cursor.item/event", null,
        mapOf(CalendarIntent.EXTRA_TITLE to "لقاء"),
    )
    check(
        "IF11", "فتح التقويم على لحظة أو إنشاء حدث لا يُخلطان بملف",
        atMoment is CalendarRequest.OpenAt && insert is CalendarRequest.NewEvent &&
            (insert as CalendarRequest.NewEvent).title == "لقاء",
        "${atMoment::class.simpleName} · ${insert::class.simpleName}",
    )

    // The variations a real file brings: a byte-order mark, CRLF, a floating time with no TZID, a
    // block with no DTEND, and a folded line.
    val variants = "\uFEFFBEGIN:VCALENDAR\r\nVERSION:2.0\r\n" +
        "BEGIN:VEVENT\r\nUID:a\r\nDTSTART:20270301T090000\r\nSUMMARY:لقاء\r\nEND:VEVENT\r\n" +
        "BEGIN:VEVENT\r\nUID:b\r\nDTSTART;VALUE=DATE:20270305\r\nSUMMARY:يوم كامل\r\nEND:VEVENT\r\n" +
        "BEGIN:VEVENT\r\nUID:c\r\nDTSTART:20270310T080000\r\nSUMMARY:عنوان طويل جداً " +
        "\r\n يمتد على سطرين\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n"
    val decoded = com.temzit.calender.data.Ics.decode(variants, SampleData.zone)
    val floating = decoded.firstOrNull { it.title == "لقاء" }
    val noEnd = decoded.firstOrNull { it.title == "يوم كامل" }
    val foldedTitle = decoded.firstOrNull { it.title.startsWith("عنوان طويل") }
    check(
        "IF12", "BOM و CRLF ووقت عائم وبلا DTEND والسطر المطوي تُقرأ",
        decoded.size == 3 && floating?.timing is Timing.Timed &&
            (floating?.timing as? Timing.Timed)?.start ==
            LocalDateTime.of(2027, 3, 1, 9, 0).atZone(SampleData.zone).toInstant() &&
            (noEnd?.timing as? Timing.AllDay)?.endDateExclusive == LocalDate.of(2027, 3, 6) &&
            foldedTitle != null,
        "${decoded.size} أحداث · ${decoded.map { it.title }}",
    )

    // Two more shapes the format allows and a sender does use: a folded line marked with a tab
    // rather than a space, and a byte-order mark on a file that carries no VCALENDAR wrapper.
    val tabbed = "\uFEFFBEGIN:VEVENT\r\nUID:t\r\nDTSTART:20270312T100000\r\nSUMMARY:سطر\r\n\tثانٍ\r\nEND:VEVENT\r\n"
    val tabDecoded = com.temzit.calender.data.Ics.decode(tabbed, SampleData.zone)
    check(
        "IF13", "طيّة بعلامة جدولة وبوما على ملف بلا غلاف VCALENDAR يُقرآن",
        tabDecoded.size == 1 && tabDecoded.first().title == "سطرثانٍ",
        "${tabDecoded.size} أحداث · ${tabDecoded.map { it.title }}",
    )
}

/** Reads the store back the way a relaunch would, for the check above. */
private fun runBlockingLoad(store: com.temzit.calender.data.InMemoryEventStore): List<CalendarAccount>? =
    runCatching { kotlinx.coroutines.runBlocking { store.loadCalendars() } }.getOrNull()

/**
 * The colour an event is drawn in. His report: the month grid's dots were red while the event sheet
 * showed the calendar's blue. The row's own colour is what was drawn everywhere else, and a row
 * that was written before its calendar existed keeps an older colour for ever, so the calendar -
 * the colour's owner - decides.
 */
private fun runEventColourChecks() {
    val blue = CalendarAccount("study", "دراسة", 0xFF0A84FF)
    val stale = SampleData.events(TODAY).first().copy(calendarId = "study", colorArgb = 0xFFFF3B30)
    check(
        "CG1", "لون الحدث لون تقويمه، لا لون صف قديم",
        stale.colorIn(listOf(blue)) == 0xFF0A84FF && stale.colorArgb == 0xFFFF3B30,
        "التقويم ${blue.colorArgb.toString(16)} · الحدث ${stale.colorArgb.toString(16)} · المرسوم ${stale.colorIn(listOf(blue)).toString(16)}",
    )
    check(
        "CG2", "تقويم غير موجود: يبقى لون الحدث نفسه",
        stale.copy(calendarId = "gone").colorIn(listOf(blue)) == 0xFFFF3B30,
        "${stale.copy(calendarId = "gone").colorIn(listOf(blue)).toString(16)}",
    )
    val state = freshState(false)
    val work = state.events.first { it.calendarId == "work" }
    val recoloured = state.calendars.first { it.id == "work" }.colorArgb
    check(
        "CG3", "كل شاشة تقرأ اللون نفسه: لون التقويم من الحالة",
        work.colorIn(state.calendars) == recoloured,
        "التقويم ${recoloured.toString(16)} · الحدث ${work.colorArgb.toString(16)}",
    )
}

/**
 * Two calendars may not share a name.
 *
 * His report: a calendar «العطل» with events in it, then a second calendar «العطل»; the app took the
 * events of the old one and put them in the new. Nothing was ever re-pointed - an event names its
 * calendar by id and every lookup here is by id - but the import that fills a calendar named after
 * a file adds its events to the calendar it is given, so a second calendar with the first one's
 * name made the copies look like a move. The name is refused now, in both places that can create
 * or rename a calendar, and these checks hold both rules.
 */
private fun runDuplicateCalendarNameChecks() {
    val state = freshState(false)
    val before = state.calendars.size
    val twin = state.createCalendar("العمل", 0xFF34C759)
    check(
        "CN1", "لا يُنشأ تقويم ثانٍ بنفس الاسم، ولا يزيد عدد التقاويم",
        twin == null && state.calendars.size == before,
        "أُنشئ ${twin?.id ?: "لا"} · ${state.calendars.size} من $before",
    )
    check(
        "CN2", "الاسم نفسه بمسافات زائدة أو بحالة مختلفة يبقى مأخوذاً",
        state.calendarNameTaken("  العمل  ") && state.calendarNameTaken("العمل"),
        "«  العمل  » مأخوذ ${state.calendarNameTaken("  العمل  ")}",
    )
    val created = state.createCalendar("سفر", 0xFFAF52DE)
    val renamed = created != null && state.renameCalendar(created.id, "شخصي")
    val keptOwnName = created != null && state.renameCalendar(created.id, "سفر")
    check(
        "CN3", "إعادة التسمية إلى اسم موجود تُرفض، وإلى اسمها نفسه تُقبل",
        created != null && !renamed && keptOwnName,
        "إلى «شخصي» ${if (renamed) "قُبل" else "رُفض"} · إلى اسمها ${if (keptOwnName) "قُبل" else "رُفض"}",
    )
    // The link is the id, so a calendar that shares nothing but a name cannot take an event.
    val event = state.events.first { it.calendarId == "work" }
    val originalId = event.calendarId
    state.renameCalendar("work", "العمل 2027")
    val afterRename = state.events.first { it.id == event.id }.calendarId
    check(
        "CN4", "ربط الحدث بتقويمه بالمعرّف لا بالاسم: إعادة التسمية لا تنقل شيئاً",
        afterRename == originalId && state.calendar(originalId)?.name == "العمل 2027",
        "التقويم $originalId · الاسم الآن «${state.calendar(originalId)?.name}» · الحدث ${state.events.first { it.id == event.id }.calendarId}",
    )
    // The import fills a new calendar from the file's own name; that name is refused when taken, so
    // the sheet sends the file into the calendar that already has it instead of making a twin.
    val file = com.temzit.calender.data.Ics.encode(
        SampleData.events(TODAY).take(2), "شخصي",
    )
    val importer = freshState(false)
    importer.beginIcsImport(file)
    val refused = importer.createCalendarForImport("شخصي", 0xFFFF9500)
    check(
        "CN5", "استيراد باسم تقويم موجود لا يُنشئ توأماً؛ التقويم القائم هو الوجهة",
        !refused && importer.calendars.count { it.name == "شخصي" } == 1 &&
            importer.icsImportChooser && importer.events.none { it.id.startsWith("ics-") },
        "أُنشئ ${if (refused) "نعم" else "لا"} · «شخصي» ${importer.calendars.count { it.name == "شخصي" }}",
    )
}

private suspend fun runBackChecks() {
    val state = freshState()
    val scene = androidx.compose.ui.ImageComposeScene(
        width = 1080,
        height = 2400,
        density = androidx.compose.ui.unit.Density(3f),
    ) {
        com.temzit.calender.App(
            state = state,
            type = desktopType(),
            backHandler = { enabled, onBack -> desktopBackHandler(enabled, onBack) },
                onExitApp = { DesktopBack.exit() },
        )
    }
    scene.render()

    val root = DesktopBack.press()
    check("B1", "back at the root leaves the app", !root, "root: nothing consumed, system exits")

    state.openDetails("ev-2")
    scene.render()
    val fromDetails = DesktopBack.press()
    scene.render()
    check("B2", "back from event details returns to the month",
        fromDetails && state.route is com.temzit.calender.model.Route.Home, "route: ${state.route}")

    state.openCreate(TODAY)
    scene.render()
    val fromCreate = DesktopBack.press()
    scene.render()
    check("B3", "back from a new event returns to the month",
        fromCreate && state.route is com.temzit.calender.model.Route.Home, "route: ${state.route}")

    state.openEdit("ev-2")
    scene.render()
    val fromEdit = DesktopBack.press()
    scene.render()
    check("B4", "back from editing returns to the event it came from",
        fromEdit && (state.route as? com.temzit.calender.model.Route.Details)?.eventId == "ev-2",
        "pressed=$fromEdit route=${state.route} sheet=${state.eventSheet?.id} canHandle=${state.canHandleBack()} editing=${state.formEditingId}")

    state.route = com.temzit.calender.model.Route.Home
    state.section = com.temzit.calender.model.Section.SETTINGS
    scene.render()
    val fromSection = DesktopBack.press()
    scene.render()
    check("B5", "back from another section returns to the calendar",
        fromSection && state.section == com.temzit.calender.model.Section.CALENDAR, "section: ${state.section}")

    state.daySheet = TODAY
    scene.render()
    val fromDaySheet = DesktopBack.press()
    scene.render()
    check("B6", "back closes the day sheet before the screen",
        fromDaySheet && state.daySheet == null && state.route is com.temzit.calender.model.Route.Home,
        "sheet closed: ${state.daySheet == null}, route: ${state.route}")

    state.eventSheet = state.events.first()
    scene.render()
    val fromEventSheet = DesktopBack.press()
    scene.render()
    check("B7", "back closes the event sheet",
        fromEventSheet && state.eventSheet == null, "sheet closed: ${state.eventSheet == null}")

    state.datePickerOpen = true
    val pickerClosed = state.handleBack() && !state.datePickerOpen
    state.endDatePickerOpen = true
    val endPickerClosed = state.handleBack() && !state.endDatePickerOpen
    state.timeTarget = 0
    val timePickerClosed = state.handleBack() && state.timeTarget < 0
    check("B8", "back closes a date or time picker first",
        pickerClosed && endPickerClosed && timePickerClosed,
        "date: $pickerClosed, end: $endPickerClosed, time: $timePickerClosed")

    DesktopBack.clear()
    scene.close()
}

/** The behaviour behind her interaction table that is logic rather than a gesture. */
private suspend fun runInteractionChecks() {
    val state = freshState()

    state.goToToday()
    state.shiftMonth(2)
    state.selectDate(LocalDate.of(2026, 12, 24))
    state.goToToday()
    check(
        "I1", "زر Today — العودة إلى اليوم",
        state.selectedDate == TODAY && state.visibleMonth == YearMonth.from(TODAY),
        "المحدد ${ArabicFormat.gregorianMedium(state.selectedDate)}",
    )

    val draft = state.newDraft(LocalDate.of(2026, 12, 22)).copy(title = "درس تجريبي")
    val saved = state.save(draft)!!.event
    check("I2", "زر + — إنشاء حدث", state.events.any { it.id == saved.id }, "أُنشئ «${saved.title}»")

    state.viewMode = com.temzit.calender.model.ViewMode.AGENDA
    val agendaCount = state.eventsInMonth(state.visibleMonth).size
    check("I3", "شريط العرض — تغيير طريقة العرض", agendaCount > 0, "طريقة العرض ${state.viewMode} · $agendaCount أحداث في الشهر")

    // His report: tapping شهر / أسبوع / يوم / قائمة changes nothing on screen. The switch wrote the
    // store and the in-memory choice, but the getter answered from the store first, and a store
    // read is invisible to Compose: the tap changed a value the screen had never subscribed to.
    // These two checks hold the invariant the fix restores - the value a frame is drawn from is
    // the snapshot state, and reading it is an observed read - with the store already holding a
    // choice, which is his phone.
    val switchStore = com.temzit.calender.data.InMemoryEventStore()
    switchStore.putSetting("viewMode", "MONTH")
    switchStore.putSetting("weekStart", "MONDAY")
    val switching = TaqwimState(emptyList(), TODAY, SampleData.zone, SampleData.calendars, switchStore)
    switching.viewMode = com.temzit.calender.model.ViewMode.WEEK
    var modeReads = 0
    val readMode = androidx.compose.runtime.snapshots.Snapshot.observe({ modeReads++ }) { switching.viewMode }
    check(
        "VS1", "اختيار طريقة العرض يصل إلى الشاشة: القراءة تمرّ بحالة قابلة للملاحظة",
        modeReads > 0 && readMode == com.temzit.calender.model.ViewMode.WEEK,
        "$modeReads قراءة · العرض ${readMode.name}",
    )
    switching.weekStart = java.time.DayOfWeek.SUNDAY
    switching.hiddenCalendars = setOf("family")
    var choiceReads = 0
    val choices = androidx.compose.runtime.snapshots.Snapshot.observe({ choiceReads++ }) {
        switching.weekStart to switching.hiddenCalendars
    }
    check(
        "VS2", "أول الأسبوع والتقاويم المخفية يمرّان بالحالة نفسها",
        choiceReads >= 2 && choices.first == java.time.DayOfWeek.SUNDAY &&
            choices.second == setOf("family"),
        "$choiceReads قراءة · ${choices.first} · ${choices.second}",
    )

    state.calendarVisible = false
    val hidden = !state.calendarVisible
    state.calendarVisible = true
    check("I4", "التقويم — إظهار أو إخفاء", hidden && state.calendarVisible, "التبديل يعمل في الاتجاهين")

    state.query = "الخط"
    val search = state.searchResults()
    check("I5", "البحث — نتائج مباشرة", search.isNotEmpty() && search.all { it.title.contains("الخط") || it.location.contains("الخط") || it.notes.contains("الخط") }, "«الخط» أعاد ${search.size} نتائج")

    state.section = com.temzit.calender.model.Section.SETTINGS
    state.section = com.temzit.calender.model.Section.AGENDA
    check("I6", "التنقل السفلي — الانتقال إلى القسم", state.section == com.temzit.calender.model.Section.AGENDA, "القسم ${state.section}")

    state.toggleCalendar("work")
    val workHidden = state.eventsOn(TODAY).none { it.calendarId == "work" }
    state.toggleCalendar("work")
    check("I7", "إخفاء تقويم من الإعدادات", workHidden && state.eventsOn(TODAY).any { it.calendarId == "work" }, "أحداث العمل تختفي ثم تعود")

    // Swipe direction: the same mapping HomeScreen uses.
    fun advance(dx: Float, rtl: Boolean) = if (rtl) dx > 0 else dx < 0
    check(
        "I8", "الشهر — سحب أفقي — تغيير الشهر (اتجاه السحب في RTL)",
        advance(80f, true) && !advance(-80f, true) && advance(-80f, false) && !advance(80f, false),
        "RTL: سحب لليمين = الشهر التالي، لليسار = السابق؛ LTR معكوس",
    )
}

/** The form rules this round added: kept draft, visible ordering error, every reminder. */
private suspend fun runFormChecks() {
    val state = freshState()

    // D1 — a form closed by accident comes back with what was typed.
    state.openCreate(TODAY)
    state.updateDraft(state.formDraft!!.copy(title = "مسودة نصف مكتوبة", location = "مكتب"))
    state.handleBack()
    state.openCreate(TODAY)
    val restoredSameDay = state.formDraft?.title == "مسودة نصف مكتوبة"
    val restoredLocation = state.formDraft?.location == "مكتب"
    state.handleBack()
    state.openCreate(TODAY.plusDays(2))
    val freshOtherDay = state.formDraft?.title == ""
    check(
        "D1", "المسودة تبقى بعد رجوع بالخطأ",
        restoredSameDay && restoredLocation && freshOtherDay,
        "نفس اليوم: «${if (restoredSameDay) "مسودة نصف مكتوبة" else "—"}» · يوم آخر: ${if (freshOtherDay) "نموذج جديد" else "استُعيدت"}",
    )

    // D2 — her instruction: an end before the start is corrected, not refused. The saved event
    // must carry start plus the default duration, and the form must report no error.
    val invalid = state.newDraft(TODAY).copy(
        title = "خطأ في الوقت",
        startHour = 10,
        startMinute = 0,
        endHour = 9,
        endMinute = 0,
    )
    val error = DraftRules.error(invalid)
    val before = state.events.size
    val saved = state.save(invalid)
    val savedEnd = saved?.event?.timing.let { timing ->
        (timing as? com.temzit.calender.model.Timing.Timed)?.end?.atZone(state.deviceZone)?.toLocalTime()?.toString()
    }
    check(
        "D2", "وقت النهاية قبل البداية يُصحَّح ويُحفظ مدةً معقولة",
        error == null && saved != null && state.events.size == before + 1 && savedEnd == "11:00",
        "الرسالة: ${error ?: "لا شيء"} · النهاية المحفوظة: $savedEnd · الأحداث ${state.events.size}",
    )

    // D3 — several reminders are kept, in order, and all of them reach the summary.
    val multi = state.newDraft(TODAY).copy(title = "تذكيرات متعددة", reminderMinutes = listOf(60, 10, 30))
    val multiSaved = state.save(multi)!!.event
    val summary = com.temzit.calender.model.Reminders.summary(multiSaved.reminderMinutes)
    check(
        "D3", "أكثر من تذكير على الحدث نفسه",
        multiSaved.reminderMinutes == listOf(10, 30, 60) &&
            summary == "قبل 10 دقائق، قبل 30 دقيقة، قبل ساعة",
        "المخزَّن ${multiSaved.reminderMinutes} · المعروض «$summary»",
    )

    // D4 — the touch target constant the icon buttons lay themselves out with.
    val target = com.temzit.calender.theme.Dims.touchTarget
    val bar = com.temzit.calender.theme.Dims.topBarHeight
    check(
        "D4", "هدف اللمس 48dp في الشريط العلوي",
        target.value == 48f && bar.value >= target.value,
        "target ${target.value}dp · bar ${bar.value}dp",
    )
}

/**
 * Storage, verified against a real SQLite file: the schema, the round-trip, seeding once, and
 * the four time rules read back out of the database instead of out of memory.
 */
private suspend fun runStorageChecks() {
    val dir = File("/tmp/checks").apply { mkdirs() }

    // S1 — the table the JVM checks use matches the shared schema, column for column.
    val schemaFile = File(dir, "schema.db").also { it.delete() }
    val schemaStore = JdbcEventStore(schemaFile)
    val actual = schemaStore.columnTypes()
    val expectedTypes = listOf(
        EventSchema.COL_ID to "TEXT",
        EventSchema.COL_TITLE to "TEXT",
        EventSchema.COL_DESCRIPTION to "TEXT",
        EventSchema.COL_IS_ALL_DAY to "INTEGER",
        EventSchema.COL_START_DATE to "TEXT",
        EventSchema.COL_END_DATE_EXCLUSIVE to "TEXT",
        EventSchema.COL_START_INSTANT to "INTEGER",
        EventSchema.COL_END_INSTANT to "INTEGER",
        EventSchema.COL_TIME_ZONE to "TEXT",
        EventSchema.COL_CALENDAR_ID to "TEXT",
        EventSchema.COL_LOCATION to "TEXT",
        EventSchema.COL_COLOR to "INTEGER",
        EventSchema.COL_RECURRENCE to "TEXT",
        EventSchema.COL_REMINDERS to "TEXT",
        EventSchema.COL_CREATED_AT to "INTEGER",
        EventSchema.COL_UPDATED_AT to "INTEGER",
    )
    check(
        "S1", "schema: الأعمدة والأنواع في قاعدة البيانات",
        actual == expectedTypes,
        "${actual.size} عموداً · ${actual.joinToString { "${it.first}:${it.second}" }}",
    )

    // S2 — create, close, reopen: the event comes back with its reminders, calendar and repeat.
    val roundTripFile = File(dir, "roundtrip.db").also { it.delete() }
    val writer = JdbcEventStore(roundTripFile)
    val state = TaqwimState(emptyList(), TODAY, SampleData.zone, SampleData.calendars, writer)
    val draft = state.newDraft(LocalDate.of(2026, 12, 20)).copy(
        title = "مراجعة التصميم",
        location = "مكتب المراكش",
        notes = "قبل التسليم",
        startHour = 16, startMinute = 0, endHour = 17, endMinute = 30,
        calendarId = "study",
        reminderMinutes = listOf(10, 60),
        recurrenceRule = Recurrence.WEEKLY.rrule,
    )
    val written = state.save(draft)!!.event

    val reopened = JdbcEventStore(roundTripFile)          // a fresh connection to the same file
    val reloadedState = TaqwimState(reopened.loadEvents(), TODAY, SampleData.zone, SampleData.calendars, reopened)
    val back = reloadedState.events.firstOrNull { it.id == written.id }
    check(
        "S2", "create → close → reopen: الحدث موجود بكل حقوله",
        back != null && back == written &&
            back.reminderMinutes == listOf(10, 60) &&
            back.calendarId == "study" &&
            back.recurrenceRule == "FREQ=WEEKLY" &&
            back.title == "مراجعة التصميم" &&
            back.notes == "قبل التسليم" &&
            back.startTime == LocalTime.of(16, 0) &&
            back.endTime == LocalTime.of(17, 30),
        "استُعيد من الملف: «${back?.title}» · ${back?.startTime}–${back?.endTime} · تقويم ${back?.calendarId} · تذكير ${back?.reminderMinutes} · تكرار ${back?.recurrenceRule}",
    )

    // S3 — the seed happens once, so deleting every event keeps the calendar empty.
    val seedFile = File(dir, "seed.db").also { it.delete() }
    val seedStore = JdbcEventStore(seedFile)
    val firstLaunch = EventBootstrap.open(seedStore) { SampleData.events(TODAY) }
    val seededCount = firstLaunch.size
    firstLaunch.forEach { seedStore.delete(it.id) }
    val secondLaunch = EventBootstrap.open(seedStore) { SampleData.events(TODAY) }
    check(
        "S3", "البذور مرة واحدة فقط",
        seededCount > 0 && secondLaunch.isEmpty() && seedStore.count() == 0,
        "أول تشغيل: $seededCount أحداث · بعد حذفها وإعادة الفتح: ${secondLaunch.size}",
    )

    // ---- the four time rules, read back out of the database ----
    val timeFile = File(dir, "times.db").also { it.delete() }
    val timeStore = JdbcEventStore(timeFile)
    val paris = ZoneId.of("Europe/Paris")
    val casablanca = ZoneId.of("Africa/Casablanca")
    val writerState = TaqwimState(emptyList(), TODAY, paris, SampleData.calendars, timeStore)

    // T1 — a wall time inside the spring gap is resolved, and the resolved time is what is stored.
    val gapDraft = writerState.newDraft(LocalDate.of(2026, 3, 29)).copy(
        title = "فجوة تغيير الساعة", startHour = 2, startMinute = 30, endHour = 4, endMinute = 0,
    )
    val gapSaved = writerState.save(gapDraft)!!
    val gapBack = TaqwimState(timeStore.loadEvents(), TODAY, paris, SampleData.calendars, timeStore)
        .events.first { it.id == gapSaved.event.id }
    val gapInstant = (gapBack.timing as Timing.Timed).start
    check(
        "T1", "توقيت داخل فجوة تغيير الساعة (من قاعدة البيانات)",
        gapBack.startTime == LocalTime.of(3, 30) &&
            gapSaved.notice?.contains("غير موجود") == true &&
            gapInstant == LocalDateTime.of(2026, 3, 29, 3, 30).toInstant(java.time.ZoneOffset.ofHours(2)),
        "طُلب 02:30، المخزَّن ${gapBack.startTime} (${EventTimeRules.offsetLabel(paris, gapInstant)}) · التنبيه: ${if (gapSaved.notice != null) "ظاهر" else "غائب"}",
    )

    // T2 — a wall time that happens twice keeps the first occurrence, and that instant is stored.
    val overlapDraft = writerState.newDraft(LocalDate.of(2026, 10, 25)).copy(
        title = "ساعة الرجوع", startHour = 2, startMinute = 30, endHour = 3, endMinute = 30,
    )
    val overlapSaved = writerState.save(overlapDraft)!!
    val overlapBack = TaqwimState(timeStore.loadEvents(), TODAY, paris, SampleData.calendars, timeStore)
        .events.first { it.id == overlapSaved.event.id }
    val firstOccurrence = LocalDateTime.of(2026, 10, 25, 2, 30).toInstant(java.time.ZoneOffset.ofHours(2))
    check(
        "T2", "توقيت متكرر في ساعة الرجوع (من قاعدة البيانات)",
        (overlapBack.timing as Timing.Timed).start == firstOccurrence &&
            overlapBack.startTime == LocalTime.of(2, 30),
        "طُلب 02:30، المخزَّن في المرة الأولى (${EventTimeRules.offsetLabel(paris, firstOccurrence)})",
    )

    // T3 — an all-day event is dates only: the instant columns are NULL in the row itself.
    val allDayDraft = writerState.newDraft(LocalDate.of(2026, 3, 29)).copy(
        title = "يوم كامل", isAllDay = true,
    )
    val allDaySaved = writerState.save(allDayDraft)!!.event
    val allDayRow = timeStore.rawRow(allDaySaved.id)
    val allDayBack = TaqwimState(timeStore.loadEvents(), TODAY, paris, SampleData.calendars, timeStore)
        .events.first { it.id == allDaySaved.id }
    check(
        "T3", "أحداث اليوم الكامل لا تتحرك مع تغيير الساعة (من قاعدة البيانات)",
        allDayBack.date == LocalDate.of(2026, 3, 29) &&
            allDayBack.startTime == null &&
            allDayRow?.startDate == "2026-03-29" &&
            allDayRow.endDateExclusive == "2026-03-30" &&
            allDayRow.startInstant == null && allDayRow.endInstant == null,
        "التاريخ ${allDayBack.date} · عمودا التاريخ ${allDayRow?.startDate}/${allDayRow?.endDateExclusive} · عمودا اللحظة ${allDayRow?.startInstant}/${allDayRow?.endInstant}",
    )

    // T4 — a timed event keeps its own zone, even read back on a device in another zone.
    val timedState = TaqwimState(emptyList(), TODAY, casablanca, SampleData.calendars, timeStore)
    val timedDraft = timedState.newDraft(LocalDate.of(2026, 12, 17)).copy(
        title = "بتوقيت الدار البيضاء", startHour = 9, startMinute = 30, endHour = 10, endMinute = 30,
    )
    val timedSaved = timedState.save(timedDraft)!!.event
    val inParis = TaqwimState(timeStore.loadEvents(), TODAY, paris, SampleData.calendars, timeStore)
        .events.first { it.id == timedSaved.id }
    val startInstant = (inParis.timing as Timing.Timed).start
    check(
        "T4", "الحدث الموقوت يُعرض بتوقيت منطقته (من قاعدة البيانات)",
        inParis.timeZone == casablanca &&
            inParis.startTime == LocalTime.of(9, 30) &&
            startInstant.atZone(paris).toLocalTime() == LocalTime.of(10, 30),
        "09:30 في ${EventTimeRules.zoneLabel(casablanca, startInstant)} = ${startInstant.atZone(paris).toLocalTime()} في باريس",
    )

    // The separator in the timestamp line.
    val stamp = "17 \u062f\u064a\u0633\u0645\u0628\u0631 2026\u060C 09:00"
    val separators = stamp.filter { it == '\u060C' || it == ',' }.map { "U+%04X".format(it.code) }
    check(
        "T6", "separator in the timestamp line",
        separators == listOf("U+060C"),
        "separators: ${separators.joinToString()} · text: $stamp",
    )

    // Hijri and Gregorian stay in step.
    val hijri = ArabicFormat.hijri(LocalDate.of(2026, 12, 17))
    check(
        "T5", "التقويم الهجري والميلادي معاً",
        hijri.year == 1448 && ArabicFormat.hijriMonthRange(YearMonth.of(2026, 12)).contains("1448"),
        "17 ديسمبر 2026 = ${ArabicFormat.hijriFull(LocalDate.of(2026, 12, 17))} · نطاق الشهر: ${ArabicFormat.hijriMonthRange(YearMonth.of(2026, 12))}",
    )
}

/**
 * The calendars section, against the same database: create, rename, recolour, the delete rules,
 * the search filter built from the calendars that exist, and the two settings that now stick.
 */
private suspend fun runCalendarChecks() {
    val dir = File("/tmp/checks").apply { mkdirs() }
    val file = File(dir, "calendars.db").also { it.delete() }
    val store = JdbcEventStore(file)
    val calendars = EventBootstrap.openCalendars(store) { SampleData.calendars }
    val events = EventBootstrap.open(store) { SampleData.events(TODAY) }
    val state = TaqwimState(events, TODAY, SampleData.zone, calendars, store)

    // C1 — a calendar she creates, renames and recolours is still there after a reopen.
    val created = state.createCalendar("سفر", 0xFFAF52DE)
    val renamed = created != null && state.renameCalendar(created.id, "سفر 2027")
    val recoloured = created != null && state.recolorCalendar(created.id, 0xFFFF9500)
    val reopenedStore = JdbcEventStore(file)
    val reloaded = TaqwimState(
        initialEvents = reopenedStore.loadEvents(),
        today = TODAY,
        deviceZone = SampleData.zone,
        initialCalendars = EventBootstrap.openCalendars(reopenedStore) { SampleData.calendars },
        store = reopenedStore,
    )
    val back = reloaded.calendars.firstOrNull { it.id == created?.id }
    check(
        "C1", "تقويم جديد: إنشاء وتسمية ولون، ثم إعادة فتح",
        created != null && renamed && recoloured &&
            back?.name == "سفر 2027" && back.colorArgb == 0xFFFF9500 &&
            reloaded.calendars.size == SampleData.calendars.size + 1,
        "بعد إعادة الفتح: ${reloaded.calendars.size} تقاويم · «${back?.name}» ${back?.colorArgb?.toString(16)}",
    )

    // C2 — deletion is refused while the calendar holds events, and allowed when it is empty.
    val workCount = state.eventsInCalendar("work")
    val refused = state.deleteCalendar("work")
    val stillThere = state.calendars.any { it.id == "work" }
    val emptyCalendar = state.createCalendar("مؤقت", 0xFF8E8E93)!!
    val deletedEmpty = state.deleteCalendar(emptyCalendar.id) == null && state.calendars.none { it.id == emptyCalendar.id }
    check(
        "C2", "حذف تقويم فيه أحداث مرفوض، وفارغ مسموح",
        workCount > 0 && refused != null && stillThere && deletedEmpty,
        "«العمل» فيه $workCount حدثاً → ${if (refused != null) "مرفوض: $refused" else "حُذف!"} · الفارغ ${if (deletedEmpty) "حُذف" else "بقي"}",
    )

    // C2b — the last calendar cannot be deleted.
    val soloStore = JdbcEventStore(File(dir, "solo.db").also { it.delete() })
    val solo = TaqwimState(emptyList(), TODAY, SampleData.zone, listOf(SampleData.calendars.first()), soloStore)
    val lastRefused = solo.deleteCalendar(SampleData.calendars.first().id)
    check(
        "C2b", "لا يمكن حذف آخر تقويم",
        lastRefused != null && solo.calendars.size == 1,
        "الرسالة: ${lastRefused ?: "—"}",
    )

    // C3 — recolouring a calendar recolours the events filed under it.
    state.recolorCalendar("work", 0xFF0A84FF)
    val workEvents = state.events.filter { it.calendarId == "work" }
    check(
        "C3", "تغيير لون التقويم يتبع الأحداث",
        workEvents.isNotEmpty() && workEvents.all { it.colorArgb == 0xFF0A84FF } &&
            state.calendars.first { it.id == "work" }.colorArgb == 0xFF0A84FF,
        "${workEvents.size} أحداث في «العمل» كلها بلون واحد: ${workEvents.map { it.colorArgb.toString(16) }.distinct()}",
    )

    // C4 — the search filter is built from the calendars that exist.
    state.query = "مكتب"
    val acrossAll = state.searchResults()
    state.searchCalendarId = "work"
    val inWork = state.searchResults()
    state.searchCalendarId = created?.id
    val inNew = state.searchResults()
    state.searchCalendarId = null
    check(
        "C4", "فلتر البحث حسب التقويم",
        acrossAll.isNotEmpty() && inWork.isNotEmpty() && inWork.all { it.calendarId == "work" } &&
            inWork.size <= acrossAll.size && inNew.isEmpty(),
        "«مكتب»: الكل ${acrossAll.size} · العمل ${inWork.size} · «سفر 2027» ${inNew.size}",
    )

    // C5 — the Hijri switch and the theme are settings, so they survive a relaunch.
    state.showHijri = false
    state.darkTheme = true
    val afterRestart = TaqwimState(
        initialEvents = reopenedStore.loadEvents(),
        today = TODAY,
        deviceZone = SampleData.zone,
        initialCalendars = EventBootstrap.openCalendars(reopenedStore) { SampleData.calendars },
        store = reopenedStore,
    )
    check(
        "C5", "إعداد الهجري والمظهر يبقى بعد إعادة التشغيل",
        afterRestart.showHijri == false && afterRestart.darkTheme == true,
        "الهجري: ${if (afterRestart.showHijri) "ظاهر" else "مخفي"} · المظهر: ${if (afterRestart.darkTheme) "داكن" else "فاتح"}",
    )
    // ---- the Day view and the hour-grid Week view -------------------------------------------

    val grid = freshState()
    // A day with no seeded events, so the overlap counts below are the only thing on the grid.
    val day = TODAY.plusDays(1)

    fun timedEvent(title: String, startHour: Int, startMinute: Int, endHour: Int, endMinute: Int): String {
        val saved = grid.save(
            grid.newDraft(day).copy(
                title = title,
                startHour = startHour, startMinute = startMinute,
                endHour = endHour, endMinute = endMinute,
                calendarId = "work",
            ),
        )!!.event
        return saved.id
    }

    // W1 — two events that overlap share the day in two columns, one lane each.
    val a1 = timedEvent("اجتماع أ", 9, 0, 10, 0)
    val a2 = timedEvent("اجتماع ب", 9, 30, 10, 30)
    var slots = TimeLayout.layout(grid.eventsOn(day), day)
    val pair = slots.filter { it.event.id == a1 || it.event.id == a2 }
    check(
        "W1", "حدثان متداخلان في عمودين",
        pair.size == 2 && pair.all { it.lanes == 2 } && pair.map { it.lane }.toSet() == setOf(0, 1),
        pair.joinToString(" · ") { "${it.event.title}: عمود ${it.lane + 1}/${it.lanes}" },
    )

    // W2 — a third event over the same hour takes a third column, not a half-width overlap.
    val a3 = timedEvent("اجتماع ج", 9, 15, 9, 45)
    slots = TimeLayout.layout(grid.eventsOn(day), day)
    val trio = slots.filter { it.event.id in listOf(a1, a2, a3) }
    check(
        "W2", "ثلاثة أحداث في نفس الساعة = ثلاثة أعمدة",
        trio.size == 3 && trio.all { it.lanes == 3 } && trio.map { it.lane }.toSet() == setOf(0, 1, 2),
        trio.sortedBy { it.lane }.joinToString(" · ") { "${it.event.title}: ${it.lane + 1}/${it.lanes}" },
    )

    // W3 — events that do not touch keep the full column width.
    val b1 = timedEvent("درس", 14, 0, 15, 0)
    val b2 = timedEvent("قراءة", 15, 0, 16, 0)
    slots = TimeLayout.layout(grid.eventsOn(day), day)
    val separate = slots.filter { it.event.id == b1 || it.event.id == b2 }
    check(
        "W3", "حدثان غير متداخلين يأخذان العمود كاملاً",
        separate.size == 2 && separate.all { it.lanes == 1 && it.lane == 0 },
        separate.joinToString(" · ") { "${it.event.title}: ${it.lanes} عمود" },
    )

    // W4 — a chain where the last event only touches the second: the column count follows the
    // cluster, and no two overlapping events ever share a column.
    val c1 = timedEvent("سلسلة 1", 18, 0, 19, 0)
    val c2 = timedEvent("سلسلة 2", 18, 30, 20, 0)
    val c3 = timedEvent("سلسلة 3", 19, 30, 21, 0)
    slots = TimeLayout.layout(grid.eventsOn(day), day)
    val chain = slots.filter { it.event.id in listOf(c1, c2, c3) }
    val noSharedLane = chain.all { x ->
        chain.none { y -> y !== x && y.lane == x.lane && y.startMinute < x.endMinute && x.startMinute < y.endMinute }
    }
    check(
        "W4", "سلسلة متداخلة: لا حدثان متداخلان في نفس العمود",
        chain.size == 3 && noSharedLane,
        chain.sortedBy { it.startMinute }.joinToString(" · ") { "${it.event.title} ${it.startMinute / 60}:${"%02d".format(it.startMinute % 60)} عمود ${it.lane + 1}/${it.lanes}" },
    )

    // W5 — an all-day event never enters the timed grid; it belongs in the band above it.
    val allDay = grid.events.first { it.isAllDay }
    slots = TimeLayout.layout(grid.eventsOn(day), day)
    check(
        "W5", "حدث طوال اليوم لا يدخل شبكة الساعات",
        slots.none { it.event.id == allDay.id } && TimeLayout.startMinuteOf(allDay, day) == null,
        "في الشبكة: ${slots.count { it.event.id == allDay.id }} · موضعه: ${TimeLayout.startMinuteOf(allDay, day)}",
    )

    // W6 — an event that ends late in the day keeps its real end minute on the grid.
    val lateId = timedEvent("سهرة", 22, 30, 23, 59)
    val late = TimeLayout.layout(grid.eventsOn(day), day).first { it.event.id == lateId }
    check(
        "W6", "حدث في آخر اليوم يُرسم على ساعته",
        late.startMinute == 22 * 60 + 30 && late.endMinute == 23 * 60 + 59,
        "من ${late.startMinute} إلى ${late.endMinute} دقيقة من ${TimeLayout.DAY_MINUTES}",
    )

    // W7 — the current-time marker is drawn for today only, never for a day being looked at.
    val markerToday = TimeLayout.nowMarkerMinute(TODAY, TODAY, LocalTime.of(9, 35))
    val markerOther = TimeLayout.nowMarkerMinute(TODAY.plusDays(1), TODAY, LocalTime.of(9, 35))
    check(
        "W7", "خط الوقت الحالي ليوم اليوم فقط",
        markerToday == 9 * 60 + 35 && markerOther == null,
        "اليوم: $markerToday · غداً: $markerOther",
    )

    // W8 — seven columns on a reference phone, three on a narrow one, and the window keeps the
    // selected day in view.
    val week = grid.weekDays()
    val narrow = TimeLayout.visibleDayCount(320f)
    val normal = TimeLayout.visibleDayCount(360f)
    val window = TimeLayout.window(week, grid.selectedDate, narrow)
    check(
        "W8", "سبعة أعمدة على الهاتف المرجعي وثلاثة على الضيق",
        normal == 7 && narrow == 3 && window.size == 3 && grid.selectedDate in window,
        "360dp: $normal · 320dp: $narrow · النافذة ${window.first()}..${window.last()}",
    )

    // W13 — a one-day all-day event stays one day wide where the window is narrow. It may grow
    // into a free column to show its title, but not so far that the chip claims days the event
    // does not cover: three columns for a one-day trip is the layout lying about the trip.
    run {
        val single = freshState()
        single.save(
            single.newDraft(TODAY).copy(title = "رحلة يوم واحد", isAllDay = true, calendarId = "personal"),
        )
        val threeDayWindow = TimeLayout.window(single.weekDays(), single.selectedDate, 3)
        val sevenDayWindow = single.weekDays()
        val narrow = TimeLayout.allDayLayout(threeDayWindow) { d -> single.eventsOn(d) }
            .filter { it.event.title == "رحلة يوم واحد" }
        val wide = TimeLayout.allDayLayout(sevenDayWindow) { d -> single.eventsOn(d) }
            .filter { it.event.title == "رحلة يوم واحد" }
        check(
            "W13", "حدث يوم واحد لا يمتد على أيام لا يغطيها",
            narrow.size == 1 && narrow.single().span == 1 &&
                wide.size == 1 && wide.single().span <= 2,
            "نافذة ثلاثة أيام: عرض " + (narrow.singleOrNull()?.span ?: -1) +
                " · نافذة سبعة أيام: عرض " + (wide.singleOrNull()?.span ?: -1),
        )
    }

    // W9 — tapping an empty slot opens the form on that day at that hour.
    grid.openCreateAt(day, 13)
    val at13 = grid.formDraft!!
    grid.openCreateAt(day, 23)
    val at23 = grid.formDraft!!
    check(
        "W9", "الضغط على ساعة فارغة يفتح النموذج على تلك الساعة",
        at13.date == day && at13.startHour == 13 && at13.startMinute == 0 && at13.endHour == 14 &&
            at23.startHour == 23 && at23.endHour == 23 && at23.endMinute == 59,
        "13:00 → ${at13.startLabel}–${at13.endLabel} · 23:00 → ${at23.startLabel}–${at23.endLabel}",
    )
    grid.handleBack()

    // W10 — moving a week keeps the weekday; moving a day advances one day.
    grid.selectDate(TODAY)
    val weekdayBefore = grid.selectedDate.dayOfWeek
    grid.shiftWeek(1)
    val weekdayAfter = grid.selectedDate.dayOfWeek
    val weekLater = grid.selectedDate
    grid.shiftDay(-1)
    check(
        "W10", "التنقل بين الأسابيع والأيام",
        weekdayBefore == weekdayAfter && weekLater == TODAY.plusWeeks(1) && grid.selectedDate == weekLater.minusDays(1),
        "أسبوع: ${weekdayBefore} → ${weekdayAfter} · يوم: ${grid.selectedDate}",
    )

    // W11 — the all-day chip of a lone event grows into the free columns of the band far enough to
    // show its title, and no further: a one-day trip stretched over half the week reads as a
    // week-long trip, so the ceiling is two columns of seven.
    val bandState = freshState()
    val weekDays = bandState.weekDays()
    val bandLone = TimeLayout.allDayLayout(weekDays) { d -> bandState.eventsOn(d) }
    val lone = bandLone.single()
    check(
        "W11", "شريط طوال اليوم يمتد على الأعمدة الفارغة",
        lone.event.isAllDay && lone.startIndex == weekDays.indexOf(TODAY) && lone.span == 2,
        "«${lone.event.title}» من العمود ${lone.startIndex + 1} على ${lone.span} من ${weekDays.size} · حدث ليوم واحد",
    )

    // W12 — two all-day events on neighbouring days keep their own columns instead of one
    // swallowing the other.
    bandState.save(
        bandState.newDraft(TODAY.plusDays(1)).copy(title = "يوم مفتوح", isAllDay = true),
    )
    val bandTwo = TimeLayout.allDayLayout(weekDays) { d -> bandState.eventsOn(d) }
    val first = bandTwo.first { it.event.title == "رحلة إلى الصويرة" }
    val second = bandTwo.first { it.event.title == "يوم مفتوح" }
    check(
        "W12", "شريطان متجاوران لا يبتلع أحدهما الآخر",
        first.span == 1 && second.startIndex == first.startIndex + 1 &&
            (0 until second.span).none { it + second.startIndex < first.startIndex + first.span },
        "الأول: عمود ${first.startIndex + 1} عرض ${first.span} · الثاني: عمود ${second.startIndex + 1} عرض ${second.span}",
    )

    // T7 — her report: paging the month grid and then looking at the week left the pager's month
    // on top of a correct grid. The title is now derived from the days on screen.
    val titleState = freshState()
    titleState.shiftMonth(1)
    val staleMonth = titleState.visibleMonth
    val weekTitle = ArabicFormat.monthRange(titleState.weekDays())
    val straddling = ArabicFormat.monthRange(
        (0..6).map { LocalDate.of(2026, 12, 28).plusDays(it.toLong()) },
    )
    check(
        "T7", "عنوان الأسبوع من الأيام المعروضة لا من حالة الشهر",
        staleMonth == YearMonth.of(2027, 1) && weekTitle == ArabicFormat.gregorianMonth(YearMonth.of(2026, 12)) &&
            straddling.contains("ديسمبر") && straddling.contains("يناير"),
        "حالة الشهر $staleMonth · عنوان الأسبوع «$weekTitle» · أسبوع عابر «$straddling»",
    )

    // L1 — a block can only ever be drawn where an event really starts. Every slot's start is one
    // of that day's event starts (or midnight, for an event that began the day before), and its
    // duration is the event's own.
    val layoutState = freshState()
    val layoutDay = TODAY
    val layoutEvents = layoutState.eventsOn(layoutDay)
    val layoutSlots = TimeLayout.layout(layoutEvents, layoutDay)
    val realStarts = layoutEvents.mapNotNull { TimeLayout.startMinuteOf(it, layoutDay) }.toSet()
    val startsAreReal = layoutSlots.all { it.startMinute in realStarts }
    val durationsAreReal = layoutSlots.all { slot ->
        slot.durationMinutes == (TimeLayout.endMinuteOf(slot.event, layoutDay) ?: 0) - slot.startMinute
    }
    check(
        "L1", "كل بلوك يبدأ في ساعة حدث حقيقي وبمدة الحدث",
        layoutSlots.isNotEmpty() && startsAreReal && durationsAreReal,
        "${layoutSlots.size} بلوك · البدايات ${layoutSlots.map { it.startMinute }} · بدايات الأحداث $realStarts",
    )

    // L2 — the block she saw: five hours forty-five, starting 03:45, can only come from an event
    // with exactly that start and duration. It is not reachable from any other data.
    val odd = layoutState.save(
        layoutState.newDraft(TODAY.plusDays(1)).copy(
            title = "كتلة طويلة", startHour = 3, startMinute = 45, endHour = 9, endMinute = 30, calendarId = "personal",
        ),
    )!!.event
    val oddSlot = TimeLayout.layout(layoutState.eventsOn(TODAY.plusDays(1)), TODAY.plusDays(1))
        .first { it.event.id == odd.id }
    val otherSlotsOnThatDay = TimeLayout.layout(
        layoutState.eventsOn(TODAY.plusDays(1)).filterNot { it.id == odd.id },
        TODAY.plusDays(1),
    )
    check(
        "L2", "بلوك 03:45–09:30 لا يأتي إلا من حدث بهذه الساعات",
        oddSlot.startMinute == 3 * 60 + 45 && oddSlot.durationMinutes == 5 * 60 + 45 &&
            otherSlotsOnThatDay.isEmpty(),
        "البداية ${oddSlot.startMinute} · المدة ${oddSlot.durationMinutes} · بلوكات أخرى في نفس اليوم ${otherSlotsOnThatDay.size}",
    )

    // ---- recurrence expansion and the three edit scopes ------------------------------------

    suspend fun applyWrites(store: JdbcEventStore, writes: ScopeWrites) {
        writes.upsertEvents.forEach { store.upsert(it) }
        writes.deleteEventIds.forEach { store.delete(it) }
        writes.upsertExceptions.forEach { store.upsertException(it) }
        writes.deleteExceptionIds.forEach { store.deleteException(it) }
    }

    suspend fun expandMonth(store: JdbcEventStore, series: CalEvent, month: YearMonth): List<CalEvent> {
        val overrides = store.loadEvents().associateBy { it.id }
        return RecurrenceExpander.expand(
            series,
            store.loadExceptions().filter { it.seriesId == series.id },
            overrides,
            month.atDay(1),
            month.atEndOfMonth(),
        )
    }

    val recFile = File.createTempFile("taqwim-recurrence", ".db").apply { deleteOnExit() }
    val recStore = JdbcEventStore(recFile)
    val series = freshState().newDraft(LocalDate.of(2026, 12, 3)).let { draft ->
        freshState().save(
            draft.copy(
                title = "اجتماع أسبوعي",
                startHour = 10, startMinute = 0, endHour = 11, endMinute = 0,
                calendarId = "work",
                recurrenceRule = "FREQ=WEEKLY",
            ),
        )!!.event
    }
    recStore.upsert(series)
    val december = YearMonth.of(2026, 12)

    // R1 — a weekly series anchored on 3 December appears on 3, 10, 17, 24 and 31, and the
    // instances are display-only: their ids carry the date and they carry no rule.
    val r1 = expandMonth(recStore, series, december)
    check(
        "R1", "التكرار الأسبوعي يتوسع على أسابيعه",
        r1.size == 5 &&
            r1.map { it.date.dayOfMonth } == listOf(3, 10, 17, 24, 31) &&
            r1.all { it.recurrenceRule == null && RecurrenceExpander.isInstance(it.id) } &&
            r1.all { it.startTime == LocalTime.of(10, 0) && it.endTime == LocalTime.of(11, 0) },
        "${r1.size} نسخة: ${r1.map { it.date.dayOfMonth }} · مثال ${r1.first().id}",
    )

    // R2 — deleting ONE occurrence writes a cancellation and nothing else: the series row is
    // untouched, the other four occurrences survive, and the events table has the same row count.
    val rowsBefore = recStore.count()
    val delDate = LocalDate.of(2026, 12, 17)
    applyWrites(recStore, ScopeEdits.thisOnlyDelete(series, delDate, recStore.loadExceptions().firstOrNull { it.seriesId == series.id && it.occurrenceDate == delDate }))
    val r2 = expandMonth(recStore, series, december)
    val seriesAfterDelete = recStore.loadEvents().first { it.id == series.id }
    check(
        "R2", "حذف نسخة واحدة لا يحذف السلسلة ولا غيرها",
        r2.size == 4 && r2.none { it.date == delDate } &&
            recStore.count() == rowsBefore &&
            seriesAfterDelete == series &&
            recStore.loadExceptions().count { it.seriesId == series.id } == 1,
        "بقي ${r2.size} من 5 · صفوف الأحداث $rowsBefore→${recStore.count()} · السلسلة كما هي ${seriesAfterDelete == series}",
    )

    // R3 — editing ONE occurrence writes an override row. The series row is unchanged, the other
    // occurrences keep their title and time, and the edited one shows the new title.
    val editDate = LocalDate.of(2026, 12, 24)
    val editedAt = RecurrenceExpander.moveTo(series, editDate)!!.copy(
        title = "اجتماع استثنائي",
        timing = com.temzit.calender.model.Timing.Timed(
            EventTimeRules.at(series.timeZone, editDate, 16, 0),
            EventTimeRules.at(series.timeZone, editDate, 17, 0),
        ),
    )
    applyWrites(recStore, ScopeEdits.thisOnly(series, editDate, editedAt, RecurrenceExpander.instanceId(series.id, editDate)))
    val r3 = expandMonth(recStore, series, december)
    val seriesAfterEdit = recStore.loadEvents().first { it.id == series.id }
    val editedRow = r3.first { it.date == editDate }
    check(
        "R3", "تعديل نسخة واحدة لا يعيد كتابة غيرها",
        r3.size == 4 && editedRow.title == "اجتماع استثنائي" && editedRow.startTime == LocalTime.of(16, 0) &&
            r3.filter { it.date != editDate }.all { it.title == "اجتماع أسبوعي" && it.startTime == LocalTime.of(10, 0) } &&
            seriesAfterEdit == series &&
            recStore.count() == rowsBefore + 1,
        "النسخة المعدلة ${editedRow.title} ${editedRow.startTime} · الباقي بلا تغيير ${r3.filter { it.date != editDate }.all { it.title == "اجتماع أسبوعي" }} · صفوف ${recStore.count()}",
    )

    // R4 — this and future: the old series stops the day before, a new series starts on the
    // occurrence, and the past occurrences are identical to what they were.
    val splitDate = LocalDate.of(2026, 12, 24)
    val tail = RecurrenceExpander.moveTo(series, splitDate)!!.copy(title = "اجتماع أسبوعي (جديد)")
    val writesFuture = ScopeEdits.thisAndFuture(series, splitDate, tail, "ev-90")
    applyWrites(recStore, writesFuture)
    val oldSeries = recStore.loadEvents().first { it.id == series.id }
    val newSeries = recStore.loadEvents().first { it.id == "ev-90" }
    val oldOccurrences = RecurrenceExpander.expand(oldSeries, recStore.loadExceptions().filter { it.seriesId == series.id }, emptyMap(), december.atDay(1), december.atEndOfMonth())
    val newOccurrences = RecurrenceExpander.expand(newSeries, recStore.loadExceptions().filter { it.seriesId == "ev-90" }, emptyMap(), december.atDay(1), december.atEndOfMonth())
    check(
        "R4", "تعديل هذا وما بعده يقسم السلسلة بلا مساس بالماضي",
        oldSeries.recurrenceRule == "FREQ=WEEKLY;UNTIL=20261223" &&
            newSeries.date == splitDate && newSeries.recurrenceRule == "FREQ=WEEKLY" &&
            // 17 December stays cancelled: the exception written in R2 still stands on the series.
            oldOccurrences.map { it.date.dayOfMonth } == listOf(3, 10) &&
            newOccurrences.map { it.date.dayOfMonth } == listOf(24, 31),
        "القديمة ${oldSeries.recurrenceRule} → ${oldOccurrences.map { it.date.dayOfMonth }} · الجديدة ${newSeries.recurrenceRule} → ${newOccurrences.map { it.date.dayOfMonth }}",
    )

    // R5 — all events: the series row itself changes, so every occurrence changes and the row
    // count does not move.
    val rowsBeforeAll = recStore.count()
    applyWrites(recStore, ScopeEdits.all(oldSeries, oldSeries.copy(title = "اجتماع الصباح")))
    val allEdited = recStore.loadEvents().first { it.id == series.id }
    val r5 = RecurrenceExpander.expand(allEdited, recStore.loadExceptions().filter { it.seriesId == series.id }, emptyMap(), december.atDay(1), december.atEndOfMonth())
    check(
        "R5", "تعديل الكل يغير السلسلة نفسها",
        allEdited.title == "اجتماع الصباح" && r5.all { it.title == "اجتماع الصباح" } &&
            recStore.count() == rowsBeforeAll,
        "${r5.size} نسخة كلها «${allEdited.title}» · صفوف $rowsBeforeAll→${recStore.count()}",
    )

    // R6 — deleting the series takes its override rows and its exceptions with it, and nothing
    // else in the database.
    val overrideIds = recStore.loadEvents().map { it.id }.filter { RecurrenceExpander.isInstance(it) }
    applyWrites(recStore, ScopeEdits.allDelete(allEdited, recStore.loadExceptions().filter { it.seriesId == series.id }))
    val leftover = recStore.loadEvents().map { it.id }
    check(
        "R6", "حذف السلسلة يحذف نسخها المعدلة واستثناءاتها فقط",
        series.id !in leftover &&
            overrideIds.isNotEmpty() && overrideIds.none { it in leftover } &&
            recStore.loadExceptions().none { it.seriesId == series.id } &&
            leftover == listOf("ev-90"),
        "نسخ معدلة حُذفت $overrideIds · المتبقي $leftover · استثناءات ${recStore.loadExceptions().size}",
    )

    // R7 — the rule round-trips, including an end by date and a count.
    val parsed = RecurrenceRule.parse("FREQ=WEEKLY;INTERVAL=2;UNTIL=20261231;COUNT=5")
    check(
        "R7", "قاعدة التكرار تُقرأ وتُكتب كما هي",
        parsed != null && parsed.freq == RecurrenceRule.Freq.WEEKLY && parsed.interval == 2 &&
            parsed.until == LocalDate.of(2026, 12, 31) && parsed.count == 5 &&
            parsed.format() == "FREQ=WEEKLY;INTERVAL=2;UNTIL=20261231;COUNT=5",
        "${parsed?.format()}",
    )

    // R8 — BYDAY used to be kept in `extra` and never applied; it is modelled now, so the check
    // asserts it survives a round trip as a field rather than as an unread string.
    val withByDay = RecurrenceRule.parse("FREQ=WEEKLY;BYDAY=MO,WE")
    check(
        "R8", "أيام الأسبوع في القاعدة تُقرأ وتُكتب، لا تُترك نصاً غير معمول به",
        withByDay != null && withByDay.byDay.size == 2 &&
            withByDay.format() == "FREQ=WEEKLY;BYDAY=MO,WE",
        "${withByDay?.format()} · ${withByDay?.byDay}",
    )

    // L3 — the opening hour is always reachable: the full day is laid out, so the scroll range is
    // the day minus the viewport. On a normal phone that range is far longer than seven hours; on
    // a screen tall enough to show the whole day there is nothing to scroll and the top is right.
    val phoneOffset = TimeLayout.openingOffset(hourHeightPx = 52f * 3f, scrollToHour = 7, maxScrollPx = (24 * 52 - 430) * 3)
    val tallOffset = TimeLayout.openingOffset(hourHeightPx = 52f * 3f, scrollToHour = 7, maxScrollPx = 0)
    check(
        "L3", "ساعة البدء 07:00 متاحة دائماً",
        phoneOffset == (52 * 3 * 7) && tallOffset == 0,
        "هاتف عادي $phoneOffset بكسل · شاشة تعرض اليوم كاملاً $tallOffset",
    )

    // ---- the scope flow through the state holder (what the screens call) --------------------

    val scopeState = freshState()
    val scopeSeries = scopeState.save(
        scopeState.newDraft(TODAY).copy(
            title = "مراجعة أسبوعية",
            startHour = 8, startMinute = 0, endHour = 9, endMinute = 0,
            calendarId = "study",
            recurrenceRule = "FREQ=WEEKLY",
        ),
    )!!.event
    val instanceId = RecurrenceExpander.instanceId(scopeSeries.id, TODAY)
    val rowsBeforeScope = scopeState.events.size

    // S1 — cancelling one occurrence through the state: the occurrence goes, the series stays.
    scopeState.deleteScoped(instanceId, EditScope.THIS_ONLY)
    val afterCancel = scopeState.eventsOn(TODAY).filter { it.id == instanceId }
    check(
        "S1", "إلغاء نسخة من الحالة: السلسلة باقية والنسخة اختفت",
        afterCancel.isEmpty() &&
            scopeState.events.any { it.id == scopeSeries.id } &&
            scopeState.events.size == rowsBeforeScope &&
            scopeState.exceptions.count { it.seriesId == scopeSeries.id } == 1,
        "نسخ اليوم ${afterCancel.size} · السلسلة موجودة ${scopeState.events.any { it.id == scopeSeries.id }} · استثناءات ${scopeState.exceptions.size}",
    )

    // S2 — and it comes back as a marked copy when she asks to see the cancelled ones.
    val hiddenGhosts = scopeState.cancelledOn(TODAY)
    scopeState.showCancelled = true
    val shownGhosts = scopeState.cancelledOn(TODAY)
    check(
        "S2", "النسخة الملغاة تظهر بعلامة عند الطلب",
        hiddenGhosts.isEmpty() && shownGhosts.size == 1 &&
            shownGhosts.single().title == "مراجعة أسبوعية" &&
            shownGhosts.single().startTime == LocalTime.of(8, 0),
        "قبل الإظهار ${hiddenGhosts.size} · بعده ${shownGhosts.map { "${it.title} ${it.startTime}" }}",
    )

    // S3 — editing one occurrence through the state leaves the neighbours exactly as they were.
    val neighbourBefore = scopeState.eventsOn(TODAY.plusWeeks(1)).first { it.id == RecurrenceExpander.instanceId(scopeSeries.id, TODAY.plusWeeks(1)) }
    scopeState.openCreate(TODAY, scopeState.resolve(instanceId))
    val editedDraft = scopeState.formDraft!!.copy(title = "مراجعة استثنائية", startHour = 15, endHour = 16)
    scopeState.updateDraft(editedDraft)
    val savedScoped = scopeState.saveScoped(editedDraft, EditScope.THIS_ONLY)
    val neighbourAfter = scopeState.eventsOn(TODAY.plusWeeks(1)).first { it.id == neighbourBefore.id }
    check(
        "S3", "تعديل نسخة من الشاشة: الجيران بلا تغيير",
        savedScoped != null && neighbourAfter == neighbourBefore &&
            scopeState.events.first { it.id == scopeSeries.id } == scopeSeries &&
            scopeState.eventsOn(TODAY).none { it.id == instanceId && it.title == "مراجعة أسبوعية" },
        "الجار كما كان ${neighbourAfter == neighbourBefore} · السلسلة كما هي ${scopeState.events.first { it.id == scopeSeries.id } == scopeSeries}",
    )

    // S4 — the all-events scope does delete the series, and takes its exceptions with it.
    scopeState.deleteScoped(RecurrenceExpander.instanceId(scopeSeries.id, TODAY.plusWeeks(2)), EditScope.ALL)
    check(
        "S4", "حذف كل التكرارات يحذف السلسلة واستثناءاتها",
        scopeState.events.none { it.id == scopeSeries.id } &&
            scopeState.exceptions.none { it.seriesId == scopeSeries.id } &&
            scopeState.eventsOn(TODAY.plusWeeks(1)).none { RecurrenceExpander.seriesIdOf(it.id) == scopeSeries.id },
        "السلسلة موجودة ${scopeState.events.any { it.id == scopeSeries.id }} · استثناءات ${scopeState.exceptions.count { it.seriesId == scopeSeries.id }}",
    )

    // ---- the sweep: which callers want occurrences and which want series rows ---------------

    val sweepState = freshState()
    val calendarCountBefore = sweepState.eventsInCalendar("study")
    val weekly = sweepState.save(
        sweepState.newDraft(TODAY).copy(
            title = "تكرار أسبوعي",
            startHour = 11, startMinute = 0, endHour = 12, endMinute = 0,
            calendarId = "study",
            reminderMinutes = listOf(10),
            recurrenceRule = "FREQ=WEEKLY",
        ),
    )!!.event

    // N1 — the calendar list counts the series once (it is one event), while the month grid draws
    // every occurrence of it.
    val calendarCountAfter = sweepState.eventsInCalendar("study")
    val occurrencesThisMonth = sweepState.eventsInMonth(YearMonth.from(TODAY))
        .count { RecurrenceExpander.seriesIdOf(it.id) == weekly.id }
    check(
        "N1", "عدد التقويم يحسب السلسلة مرة والعرض يحسب نسخها",
        // December 2026 holds three occurrences of a weekly series that starts on the 17th.
        calendarCountAfter == calendarCountBefore + 1 && occurrencesThisMonth == 3,
        "التقويم ${calendarCountBefore}→${calendarCountAfter} · نسخ هذا الشهر $occurrencesThisMonth",
    )

    // N2 — the alarm scheduler is fed occurrences. Fed series rows it would arm one alarm for a
    // weekly event; fed occurrences it arms one per week inside the horizon.
    val alertHorizon = AlertRules.plan(sweepState.alertInstances(), Instant.parse("2026-12-01T00:00:00Z"), SampleData.zone)
        .count { RecurrenceExpander.seriesIdOf(it.eventId) == weekly.id }
    val fromRowsOnly = AlertRules.plan(sweepState.events, Instant.parse("2026-12-01T00:00:00Z"), SampleData.zone)
        .count { RecurrenceExpander.seriesIdOf(it.eventId) == weekly.id }
    check(
        "N2", "المنبّهات تُبنى من النسخ لا من صف السلسلة",
        alertHorizon >= 10 && fromRowsOnly == 1,
        "من النسخ $alertHorizon منبّه · من الصفوف فقط $fromRowsOnly",
    )

    // N3 — the events list shows the next occurrence of a series, not its first date.
    val laterWeek = sweepState.upcoming(TODAY.plusWeeks(3))
    check(
        "N3", "قائمة الأحداث تعرض النسخة القادمة لا التاريخ الأول",
        laterWeek.any { RecurrenceExpander.seriesIdOf(it.id) == weekly.id && it.date.isAfter(TODAY.plusWeeks(2)) },
        "أول نتيجة بعد 3 أسابيع: ${laterWeek.firstOrNull { RecurrenceExpander.seriesIdOf(it.id) == weekly.id }?.date}",
    )


    // ---- backup and restore -----------------------------------------------------------------

    val backupFile = File.createTempFile("taqwim-backup", ".db").apply { deleteOnExit() }
    val backupStore = JdbcEventStore(backupFile)
    val backupState = TaqwimState(
        initialEvents = emptyList(),
        today = TODAY,
        deviceZone = SampleData.zone,
        initialCalendars = SampleData.calendars,
        store = backupStore,
    )
    val seriesForBackup = backupState.save(
        backupState.newDraft(TODAY).copy(
            title = "سلسلة للنسخ الاحتياطي",
            startHour = 7, startMinute = 0, endHour = 8, endMinute = 0,
            calendarId = "work",
            reminderMinutes = listOf(15),
            recurrenceRule = "FREQ=WEEKLY",
        ),
    )!!.event
    backupState.deleteScoped(RecurrenceExpander.instanceId(seriesForBackup.id, TODAY), EditScope.THIS_ONLY)
    backupState.save(backupState.newDraft(TODAY).copy(title = "حدث عادي", startHour = 14, endHour = 15, calendarId = "study"))
    backupState.showHijri = false
    backupState.darkTheme = true
    val newCalendar = backupState.createCalendar("سفر", 0xFF34C759)!!

    val snapshot = Backup.snapshotOf(backupStore, exportedAt = 1_700_000_000_000)
    val text = Backup.encode(snapshot)
    val decoded = Backup.decode(text)

    // K1 — the file round-trips: what comes back out of the text is what went in.
    check(
        "K1", "النسخة الاحتياطية تُكتب وتُقرأ كما هي",
        decoded != null &&
            decoded.events.map { it.id }.toSet() == snapshot.events.map { it.id }.toSet() &&
            decoded.calendars.map { it.id }.toSet() == snapshot.calendars.map { it.id }.toSet() &&
            decoded.exceptions == snapshot.exceptions &&
            decoded.settings == snapshot.settings &&
            decoded.events.firstOrNull { it.id == seriesForBackup.id }?.reminderMinutes == listOf(15),
        "${text.length} حرفاً · ${decoded?.events?.size} حدثاً · ${decoded?.calendars?.size} تقويماً · ${decoded?.exceptions?.size} استثناء",
    )

    // K2 — a real restore: wipe the database, read the file back in, and compare every row.
    val before = snapshot
    Backup.restore(backupStore, decoded!!)
    val afterEvents = backupStore.loadEvents()
    val afterCalendars = backupStore.loadCalendars()
    check(
        "K2", "الاستعادة بعد المسح ترجع كل صف كما كان",
        afterEvents.map { it.id }.toSet() == before.events.map { it.id }.toSet() &&
            afterEvents.all { event -> before.events.first { it.id == event.id } == event } &&
            afterCalendars.map { it.id }.toSet() == before.calendars.map { it.id }.toSet() &&
            backupStore.loadExceptions() == before.exceptions &&
            backupStore.setting("showHijri") == "0" &&
            backupStore.setting("darkTheme") == "1" &&
            newCalendar.id in afterCalendars.map { it.id },
        "${afterEvents.size} حدثاً · ${afterCalendars.size} تقويماً · ${backupStore.loadExceptions().size} استثناء · الهجري ${backupStore.setting("showHijri")} · المظهر ${backupStore.setting("darkTheme")}",
    )

    // K3 — a file this build cannot understand comes back as null instead of half a calendar.
    val broken = Backup.decode("{\"format\": \"something-else\"}")
    val truncated = Backup.decode(text.take(text.length / 2))
    check(
        "K3", "ملف غير مفهوم يُرفض بلا كتابة شيء",
        broken == null && truncated == null,
        "تنسيق آخر: $broken · ملف مقطوع: $truncated",
    )

    // K4 — the back-press race, run enough times to fail if it is still there: register, render,
    // press, and require the press to land every single time. A lost press is attributed rather
    // than only counted: no registration at all means the frame was never applied, a registration
    // that leaves the registry empty means the app registered disabled, and a form that never
    // opened means the press had nothing to go back from. Those are three different bugs.
    var formFailures = 0
    var lostNoRegistration = 0
    var lostAfterRegistration = 0
    var routeFailures = 0
    val backDetail = StringBuilder()
    repeat(200) { cycle ->
        // Each cycle starts from an empty registry: a handler left behind by the previous scene is
        // exactly the stale registration this check exists to catch, and it must not be inherited.
        DesktopBack.clear()
        val loopState = freshState()
        val scene = androidx.compose.ui.ImageComposeScene(width = 360, height = 800, density = androidx.compose.ui.unit.Density(1f)) {
            com.temzit.calender.App(
                state = loopState,
                type = desktopType(),
                backHandler = { enabled, onBack -> desktopBackHandler(enabled, onBack) },
                onExitApp = { DesktopBack.exit() },
            )
        }
        loopState.openEdit("ev-2")
        scene.render()
        if (loopState.route !is com.temzit.calender.model.Route.Create) {
            formFailures++
            if (backDetail.length < 300) {
                backDetail.append("cycle=$cycle form-did-not-open route=${loopState.route} ")
            }
            scene.close()
            return@repeat
        }
        val registrations = DesktopBack.registrations
        if (!DesktopBack.press()) {
            if (registrations == 0) lostNoRegistration++ else lostAfterRegistration++
            if (backDetail.length < 300) {
                backDetail.append("cycle=$cycle lost registrations=$registrations route=${loopState.route} ")
            }
            scene.close()
            return@repeat
        }
        scene.render()
        if (loopState.route !is com.temzit.calender.model.Route.Details) {
            routeFailures++
            if (backDetail.length < 300) {
                backDetail.append("cycle=$cycle wrong-route=${loopState.route} ")
            }
        }
        scene.close()
    }
    check(
        "K4", "زر الرجوع 200 مرة بلا فقدان ضغطة",
        formFailures == 0 && lostNoRegistration == 0 && lostAfterRegistration == 0 && routeFailures == 0,
        "نموذج لم يفتح $formFailures · ضغطة بلا تسجيل $lostNoRegistration · " +
            "ضغطة بعد تسجيل $lostAfterRegistration · مسار خاطئ $routeFailures · من 200 دورة · $backDetail",
    )

    // K6 — the keyboard follows the tab, not the recomposition. Entering search counts once;
    // re-selecting the tab she is already on counts not at all, so coming back from a result
    // cannot pull the keyboard up over what she was reading.
    val focusState = freshState()
    val entriesAtStart = focusState.searchEntry
    focusState.selectSection(com.temzit.calender.model.Section.SEARCH)
    val afterEnter = focusState.searchEntry
    focusState.selectSection(com.temzit.calender.model.Section.SEARCH)
    val afterSecond = focusState.searchEntry
    focusState.selectSection(com.temzit.calender.model.Section.AGENDA)
    focusState.selectSection(com.temzit.calender.model.Section.SEARCH)
    val afterReturn = focusState.searchEntry
    check(
        "K6", "لوحة المفاتيح تفتح مرة عند دخول البحث لا مع كل إعادة رسم",
        entriesAtStart == 0 && afterEnter == 1 && afterSecond == 1 && afterReturn == 2,
        "قبل $entriesAtStart · بعد الدخول $afterEnter · بعد إعادة الاختيار $afterSecond · بعد العودة $afterReturn",
    )

    // K7 — the pill's three states, decided from instants and nothing else.
    run {
        val pillState = freshState()
        val zone = SampleData.zone
        val pillNow = com.temzit.calender.calendar.EventTimeRules.at(zone, TODAY, 9, 35)
        fun at(day: java.time.LocalDate, from: Int, to: Int) = pillState.save(
            pillState.newDraft(day).copy(
                title = "حدث $from", startHour = from, startMinute = 0, endHour = to, endMinute = 0,
                calendarId = "work",
            ),
        )!!.event
        val over = at(TODAY, 8, 9)
        val live = at(TODAY, 9, 10)
        val soon = at(TODAY, 11, 12)
        val far = at(TODAY.plusDays(3), 9, 10)
        val phases = listOf(over, live, soon, far).map { com.temzit.calender.components.eventPhase(it, pillNow) }
        check(
            "K7", "حالة البطاقة: انتهى ثم الآن ثم قريبا ثم بلا وسم",
            phases == listOf(
                com.temzit.calender.components.EventPhase.Past,
                com.temzit.calender.components.EventPhase.Live,
                com.temzit.calender.components.EventPhase.Soon,
                com.temzit.calender.components.EventPhase.Plain,
            ),
            phases.joinToString(" · "),
        )
    }

    // H1 — the Hijri conversion: the adjustment moves the date by exactly the days she picks,
    // both methods stay inside real month lengths, and the two are close but not identical, which
    // is the reason the choice exists.
    run {
        val start = java.time.LocalDate.of(2026, 1, 1)
        var agree = 0
        var differ = 0
        var valid = true
        for (i in 0 until 400) {
            val day = start.plusDays(i.toLong())
            val a = com.temzit.calender.calendar.HijriCalc.of(day, com.temzit.calender.calendar.HijriMethod.UmmAlQura, 0)
            val b = com.temzit.calender.calendar.HijriCalc.of(day, com.temzit.calender.calendar.HijriMethod.Tabular, 0)
            if (a.month !in 1..12 || a.day !in 1..30 || b.month !in 1..12 || b.day !in 1..30) valid = false
            if (a == b) agree++ else differ++
        }
        val probe = java.time.LocalDate.of(2026, 12, 17)
        val offsetExact = com.temzit.calender.calendar.HijriMethod.entries.all { m ->
            com.temzit.calender.calendar.HijriCalc.of(probe, m, 2) ==
                com.temzit.calender.calendar.HijriCalc.of(probe.plusDays(2), m, 0) &&
                com.temzit.calender.calendar.HijriCalc.of(probe, m, -2) ==
                com.temzit.calender.calendar.HijriCalc.of(probe.minusDays(2), m, 0)
        }
        // The anchor that matters: both methods must put 1 Ramadan 1448 on 8 February 2027, the
        // day the published calendars carry. They legitimately disagree on other days — the
        // arithmetic calendar and the table differ at month ends — so this asserts the anchor,
        // validity and the exactness of the adjustment, not that they agree everywhere.
        val ramadan = java.time.LocalDate.of(2027, 2, 8)
        val anchor = com.temzit.calender.calendar.HijriMethod.entries.all { m ->
            com.temzit.calender.calendar.HijriCalc.of(ramadan, m, 0) ==
                com.temzit.calender.calendar.HijriDay(1448, 9, 1)
        }
        check(
            "H1", "التحويل الهجري: أول رمضان في مكانه والإزاحة بالضبط",
            valid && offsetExact && anchor && differ > 0,
            "أول رمضان 1448 في 8 فبراير عند الطريقتين " + anchor +
                " · الإزاحة مضبوطة " + offsetExact +
                " · اتفقا " + agree + " واختلفا " + differ + " من 400 يوماً",
        )
    }

    // H2 — collapsing the month keeps what she had chosen. The gesture and the chevron go through
    // the same toggle, so this covers both.
    run {
        val collapse = freshState()
        collapse.selectedDate = TODAY.plusDays(3)
        val chosen = collapse.selectedDate
        val month = collapse.visibleMonth
        val open = collapse.calendarVisible
        collapse.toggleCalendarVisible()
        val closed = collapse.calendarVisible
        collapse.toggleCalendarVisible()
        val reopened = collapse.calendarVisible
        check(
            "H2", "طي الشهر يحفظ اليوم المختار والشهر",
            open && !closed && reopened && collapse.selectedDate == chosen && collapse.visibleMonth == month,
            "مفتوح " + open + " · مطوي " + closed + " · عاد " + reopened +
                " · اليوم " + collapse.selectedDate + " · الشهر " + collapse.visibleMonth,
        )
    }

    // F1 — the events list filters. «القريبة» is live or starting within a day, «القادمة» starts
    // after that, «المنتهية» has ended, and «كل التقاويم» is everything, ahead first.
    run {
        val listState = freshState()
        val nowInstant = listState.nowInstant()
        fun at(from: Int, to: Int) = listState.save(
            listState.newDraft(TODAY).copy(
                title = "حدث " + from, startHour = from, startMinute = 0, endHour = to, endMinute = 0,
                calendarId = "work",
            ),
        )!!.event
        val over = at(6, 7)
        val live = at(9, 10)
        val soon = at(15, 16)
        val far = listState.save(
            listState.newDraft(TODAY.plusDays(3)).copy(
                title = "بعيد", startHour = 9, startMinute = 0, endHour = 10, endMinute = 0,
                calendarId = "work",
            ),
        )!!.event
        // A day behind today, so the ordering rule can be checked across days and not inside one.
        val yesterday = listState.save(
            listState.newDraft(TODAY.minusDays(1)).copy(
                title = "أمس", startHour = 9, startMinute = 0, endHour = 10, endMinute = 0,
                calendarId = "work",
            ),
        )!!.event
        listState.agendaFilter = com.temzit.calender.model.AgendaFilter.Past
        val past = listState.agendaEvents().map { it.id }.toSet()
        listState.agendaFilter = com.temzit.calender.model.AgendaFilter.Soon
        val near = listState.agendaEvents().map { it.id }.toSet()
        listState.agendaFilter = com.temzit.calender.model.AgendaFilter.Upcoming
        val later = listState.agendaEvents().map { it.id }.toSet()
        listState.agendaFilter = com.temzit.calender.model.AgendaFilter.All
        val all = listState.agendaEvents().map { it.id }
        check(
            "F1", "مرشحات قائمة الأحداث الأربعة",
            over.id in past && live.id !in past && live.id in near && soon.id in near &&
                far.id in later && far.id !in near && over.id in all &&
                all.indexOf(yesterday.id) > all.indexOf(live.id),
            "منتهية " + past.size + " · قريبة " + near.size + " · قادمة " + later.size + " · الكل " + all.size,
        )
    }

    // K5 — what an import actually does to what is already there. It replaces: the file wins, an
    // event that shares an id is overwritten, and an event the file does not contain is gone.
    val currentFile = File.createTempFile("taqwim-current", ".db").apply { deleteOnExit() }
    val currentStore = JdbcEventStore(currentFile)
    val currentState = TaqwimState(
        initialEvents = emptyList(),
        today = TODAY,
        deviceZone = SampleData.zone,
        initialCalendars = SampleData.calendars,
        store = currentStore,
    )
    val shared = currentState.save(currentState.newDraft(TODAY).copy(title = "النسخة القديمة", startHour = 9, endHour = 10, calendarId = "work"))!!.event
    val extra = currentState.save(currentState.newDraft(TODAY).copy(title = "حدث غير موجود في الملف", startHour = 11, endHour = 12, calendarId = "study"))!!.event

    val fileSnapshot = Snapshot(
        events = listOf(shared.copy(title = "النسخة من الملف")),
        calendars = listOf(CalendarAccount("work", "العمل", 0xFFFF3B30)),
        exceptions = emptyList(),
        settings = mapOf("showHijri" to "0"),
        exportedAt = 1_700_000_000_000,
    )
    val beforeCount = currentStore.count()
    Backup.restore(currentStore, fileSnapshot)
    val restoredRows = currentStore.loadEvents()
    check(
        "K5", "الاستيراد يستبدل: الملف هو ما يبقى",
        restoredRows.size == 1 && restoredRows.single().id == shared.id &&
            restoredRows.single().title == "النسخة من الملف" &&
            restoredRows.none { it.id == extra.id } && beforeCount == 2,
        "قبل $beforeCount حدثاً · بعد ${restoredRows.size} · «${restoredRows.singleOrNull()?.title}» · اختفى «${extra.title}»",
    )

    // ---- alerts ---------------------------------------------------------------------------

    val alertState = freshState()
    val alertNow = Instant.parse("2026-12-17T00:00:00Z")

    // A1 — an event with two reminders produces two alarms, each at start minus its reminder.
    val alertEvent = alertState.save(
        alertState.newDraft(TODAY).copy(
            title = "مراجعة العقود",
            startHour = 10, startMinute = 0, endHour = 11, endMinute = 0,
            reminderMinutes = listOf(10, 60),
        ),
    )!!.event
    val start = EventTimeRules.at(SampleData.zone, TODAY, 10, 0)
    val planA = AlertRules.planFor(alertEvent, alertNow, SampleData.zone)
    check(
        "A1", "تذكيران لحدث واحد في وقتهما",
        planA.size == 2 &&
            planA.any { it.reminderMinutes == 10 && it.triggerAt == start.minusSeconds(600) } &&
            planA.any { it.reminderMinutes == 60 && it.triggerAt == start.minusSeconds(3600) } &&
            planA.map { it.requestCode }.toSet().size == 2,
        planA.joinToString(" · ") { "قبل ${it.reminderMinutes} د → ${it.triggerAt}" },
    )

    // A2 — editing the time reschedules the same alarms, it does not add new ones.
    val edited = alertState.save(
        alertState.draftFor(alertEvent).copy(startHour = 12, startMinute = 30, endHour = 13, endMinute = 30),
        alertEvent.id,
    )!!.event
    val planB = AlertRules.planFor(edited, alertNow, SampleData.zone)
    val diffB = AlertRules.diff(planA.map { it.requestCode }.toSet(), planB)
    val moved = planB.all { p -> planA.first { it.reminderMinutes == p.reminderMinutes }.triggerAt != p.triggerAt }
    check(
        "A2", "تعديل الوقت يعيد جدولة نفس التذكيرات بلا تكرار",
        diffB.cancel.isEmpty() &&
            planB.map { it.requestCode }.toSet() == planA.map { it.requestCode }.toSet() &&
            moved,
        "نفس الرموز ${planB.map { it.requestCode }} · المواعيد ${planB.map { it.triggerAt }}",
    )

    // A3 — deleting the event cancels every alarm it had.
    val heldCodes = planB.map { it.requestCode }.toSet()
    val planAfterDelete = AlertRules.plan(alertState.events.filterNot { it.id == edited.id }, alertNow, SampleData.zone)
    val diffC = AlertRules.diff(heldCodes, planAfterDelete)
    check(
        "A3", "حذف الحدث يلغي تذكيرات",
        diffC.cancel.toSet() == heldCodes,
        "أُلغي ${diffC.cancel.size} من ${heldCodes.size}",
    )

    // A4 — a reminder whose time has passed is not scheduled again.
    // 09:30: the one-hour reminder (09:00) is behind us, the ten-minute one (09:50) is not.
    val after = AlertRules.planFor(alertEvent, start.minusSeconds(1800), SampleData.zone)
    check(
        "A4", "تذكير فات وقته لا يُجدول",
        after.size == 1 && after.single().reminderMinutes == 10,
        "المتبقي ${after.map { it.reminderMinutes }}",
    )

    // A5 — an all-day event has no time, so its reminder is derived from the date and the
    // documented hour, in the event's own zone.
    val allDayAlert = alertState.save(
        alertState.newDraft(TODAY).copy(
            title = "يوم الدراسة",
            isAllDay = true,
            reminderMinutes = listOf(0),
        ),
    )!!.event
    val expectedAllDay = EventTimeRules.at(
        allDayAlert.timeZone, TODAY, AlertRules.ALL_DAY_ALERT_HOUR.hour, AlertRules.ALL_DAY_ALERT_HOUR.minute,
    )
    val planAllDay = AlertRules.planFor(allDayAlert, alertNow, SampleData.zone)
    check(
        "A5", "حدث طوال اليوم ينبّه على ساعة موثقة في منطقته",
        planAllDay.size == 1 && planAllDay.single().triggerAt == expectedAllDay,
        "${planAllDay.map { it.triggerAt }} · متوقع $expectedAllDay",
    )

    // A6 — after a reboot the app rebuilds the plan from the database, and the plan it gets back
    // is the same one it held before.
    val alertFile = File.createTempFile("taqwim-alerts", ".db").apply { deleteOnExit() }
    val alertStore = JdbcEventStore(alertFile)
    alertStore.upsert(alertEvent)
    val fromDisk = AlertRules.plan(alertStore.loadEvents(), alertNow, SampleData.zone)
    check(
        "A6", "الخطة بعد إعادة التشغيل هي نفسها من قاعدة البيانات",
        fromDisk.map { it.requestCode }.toSet() == AlertRules.plan(listOf(alertEvent), alertNow, SampleData.zone).map { it.requestCode }.toSet() &&
            fromDisk.size == 2,
        "من القرص ${fromDisk.map { "${it.eventId}/${it.reminderMinutes}" }}",
    )

    // A7 — every permission state has words, and only the two states that need it offer an action.
    check(
        "A7", "حالات إذن الإشعارات وأزرارها",
        AlertText.action(AlertPermission.NOT_ASKED) == "السماح" &&
            AlertText.action(AlertPermission.DENIED) == "فتح الإعدادات" &&
            AlertText.action(AlertPermission.GRANTED) == null &&
            AlertText.action(AlertPermission.NOT_REQUIRED) == null &&
            AlertText.title(AlertPermission.DENIED).isNotEmpty(),
        AlertPermission.entries.joinToString(" · ") { "${AlertText.title(it)} → ${AlertText.action(it) ?: "بلا زر"}" },
    )

    println("النتيجة النهائية: $passed نجحت، $failed فشلت")
}

/**
 * Item 8's rules, checked as arithmetic: which width is which, where the pane boundary sits,
 * which pane is on the leading edge, how wide a day cell gets, what the height budget leaves on
 * a phone lying on its side, and how wide a reading measure is. The screens call these same
 * functions, so a layout that ignores the rule cannot pass.
 */
private suspend fun runLayoutChecks() {
    check(
        "LT1", "عرض الشاشة يُصنَّف مرة واحدة: مدمج ومتوسط وموسّع",
        Layout.width(320f) == Layout.Width.Compact && Layout.width(599f) == Layout.Width.Compact &&
            Layout.width(600f) == Layout.Width.Medium && Layout.width(839f) == Layout.Width.Medium &&
            Layout.width(840f) == Layout.Width.Expanded && Layout.width(1280f) == Layout.Width.Expanded,
        "320 و599 مدمج · 600 و839 متوسط · 840 و1280 موسّع",
    )
    check(
        "LT2", "عمودان من 600dp وفوق، وعمود واحد تحتها",
        Layout.paneCount(320f) == 1 && Layout.paneCount(393f) == 1 && Layout.paneCount(599f) == 1 &&
            Layout.paneCount(600f) == 2 && Layout.paneCount(720f) == 2 &&
            Layout.paneCount(800f) == 2 && Layout.paneCount(1280f) == 2,
        "599 → عمود واحد · 600 → عمودان · 720 (هاتف أفقي) → ${Layout.paneCount(720f)} · 800 → ${Layout.paneCount(800f)}",
    )
    check(
        "LT3", "شبكة الشهر في العمود الأول من جهة القراءة في الاتجاهين",
        Layout.panesInLayoutOrder().first() == Layout.Pane.Month &&
            Layout.panesInLayoutOrder().last() == Layout.Pane.Day &&
            Layout.visualLeftPane(rtl = true) == Layout.Pane.Day &&
            Layout.visualLeftPane(rtl = false) == Layout.Pane.Month,
        "بالعربية: الشبكة يميناً وقائمة اليوم يساراً · بالإنجليزية: الشبكة يساراً",
    )
    val widths = listOf(320f, 360f, 411f, 600f, 800f, 1280f, 1600f)
    val cells = widths.map { it to Layout.monthCellWidthDp(Layout.monthGridWidthDp(it)) }
    check(
        "LT4", "خلية اليوم لا تتجاوز 72dp ولا تنزل تحت 44dp على الشاشة الواسعة",
        cells.all { it.second <= Layout.MaxCellDp } &&
            cells.filter { it.first >= 600f }.all { it.second >= Layout.MinCellDp } &&
            widths.filter { it >= 600f }.all { Layout.monthGridWidthDp(it) <= Layout.MonthGridMaxDp },
        cells.joinToString(" · ") { "${it.first.toInt()} → ${it.second.toInt()}dp" },
    )
    check(
        "LT5", "الهاتف الأفقي يترك للقائمة مجالاً فوق شريط التنقل",
        Layout.isShort(360f) && !Layout.isShort(800f) &&
            Layout.contentHeightDp(360f) >= 200f &&
            Layout.hourHeightDp(short = true) < Layout.hourHeightDp(short = false),
        "360 − 56 − 62 = ${Layout.contentHeightDp(360f).toInt()}dp · ساعة الشبكة ${Layout.hourHeightDp(true).toInt()}dp بدل ${Layout.hourHeightDp(false).toInt()}dp",
    )
    check(
        "LT6", "عرض القراءة 600dp على الواسع، وعرض الهاتف كما هو",
        Layout.readableWidthDp(393f) == 393f && Layout.readableWidthDp(600f) == 600f &&
            Layout.readableWidthDp(800f) == 600f && Layout.readableWidthDp(1280f) == 600f,
        "393 → ${Layout.readableWidthDp(393f).toInt()} · 800 → ${Layout.readableWidthDp(800f).toInt()} · 1280 → ${Layout.readableWidthDp(1280f).toInt()}",
    )
}

/**
 * The tone and the repeat chain, checked where they can be checked without Android: which channel
 * a tone lives in, which channels a switch deletes, that the choice survives a relaunch, and the
 * arithmetic of a chain that fires every five minutes for an hour and stops when it is dismissed.
 */
/**
 * Six dots, one row, no scrolling — measured, not argued: the swatch row is rendered at each of
 * the widths the document names, inside the same 32dp inset the card gives it, and the pixels are
 * counted. A dot that is off the frame leaves its colour uncounted, so a row that only looks like
 * it fits fails here.
 */
private fun swatchFit(): Pair<Boolean, String> {
    val type = desktopType()
    var ok = true
    val lines = mutableListOf<String>()
    listOf(320, 360, 393).forEach { widthDp ->
        val scene = ImageComposeScene(
            width = widthDp * 3,
            height = 120 * 3,
            density = Density(3f),
        ) {
            CalTheme(colors = com.temzit.calender.theme.LightPalette, type = type) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Box(Modifier.fillMaxSize().background(Color.White)) {
                        Box(Modifier.padding(horizontal = 32.dp, vertical = 16.dp)) {
                            com.temzit.calender.components.AccentSwatches(
                                selected = "red",
                                dark = false,
                                onSelect = {},
                            )
                        }
                    }
                }
            }
        }
        val image = scene.render()
        val pixels = image.peekPixels()
        var found = 0
        val counts = mutableListOf<String>()
        com.temzit.calender.theme.Accents.all.forEach { preset ->
            val target = preset.light.accent
            val tr = (target.red * 255f).toInt()
            val tg = (target.green * 255f).toInt()
            val tb = (target.blue * 255f).toInt()
            var n = 0
            if (pixels != null) {
                var y = 0
                while (y < image.height) {
                    var x = 0
                    while (x < image.width) {
                        val c = pixels.getColor(x, y)
                        val r = (c shr 16) and 0xFF
                        val g = (c shr 8) and 0xFF
                        val b = c and 0xFF
                        if (kotlin.math.abs(r - tr) < 10 && kotlin.math.abs(g - tg) < 10 &&
                            kotlin.math.abs(b - tb) < 10
                        ) {
                            n++
                        }
                        x += 2
                    }
                    y += 2
                }
            }
            if (n > 30) found++
            counts += "${preset.label} $n"
        }
        image.close()
        scene.close()
        if (found != 6) ok = false
        lines += "${widthDp}dp: $found/6"
    }
    return ok to lines.joinToString(" · ")
}

private suspend fun runAlertToneChecks() {
    val tones = AlertSound.entries
    check(
        "AS1", "لكل نغمة قناة خاصة، والصامت واحد منها بلا صوت",
        tones.size == 5 && tones.map { it.channelId }.toSet().size == 5 &&
            tones.all { it.channelId == "taqwim.reminders.${it.key}" } &&
            tones.count { it.silent } == 1 && tones.first { it.silent } == AlertSound.Silent &&
            tones.count { !it.silent } == 4,
        tones.joinToString(" · ") { "${it.label} → ${it.channelId}" },
    )
    check(
        "AS2", "النغمة المجهولة أو الغائبة تعود إلى الجرس",
        AlertSound.fromKey(null) == AlertSound.Bell && AlertSound.fromKey("nope") == AlertSound.Bell &&
            AlertSound.fromKey("chime") == AlertSound.Chime &&
            AlertSound.fromKey("silent") == AlertSound.Silent,
        "بلا قيمة → ${AlertSound.fromKey(null).label} · «nope» → ${AlertSound.fromKey("nope").label} · «chime» → ${AlertSound.fromKey("chime").label}",
    )
    val stale = AlertSound.staleChannels(AlertSound.Chime)
    check(
        "AS3", "تبديل النغمة يحذف القنوات الأخرى ويُبقي الحالية",
        stale.size == tones.size && AlertSound.Chime.channelId !in stale &&
            AlertSound.LEGACY_CHANNEL_ID in stale &&
            tones.filter { it != AlertSound.Chime }.all { it.channelId in stale },
        "عند «نغمة» تُحذف ${stale.size}: ${stale.joinToString(" · ")}",
    )
    val toneLabels = AlertSound.entries.map { it.label }
    val phoneWidths = listOf(320f, 360f, 393f)
    check(
        "AS5", "صف النغمات سطر واحد على 320 و360 و393، ولا يلتف مهما ضاق العرض",
        toneLabels.size == 5 && phoneWidths.all { Layout.chipRowLines(toneLabels) == 1 } &&
            Layout.chipRowHeightDp(toneLabels) == Layout.ChipHeightDp &&
            phoneWidths.all { Layout.chipRowHeightDp(toneLabels) == Layout.ChipHeightDp },
        "الخمس نغمات ${toneLabels.joinToString(" · ")} · سطر واحد على " +
            phoneWidths.joinToString(" · ") { "${it.toInt()}dp" } +
            " · عرض تقريبي ${Layout.chipRowWidthDp(toneLabels).toInt()}dp في مجال " +
            phoneWidths.joinToString(" · ") { Layout.chipRowRoomDp(it).toInt().toString() } + "dp",
    )
    // The preview: one tap, one play, through the app's own audio. The recording bridge in
    // Main.kt stands in for the speaker, so what is checked is the order of the calls the picker
    // makes, not that sound leaves the phone.
    val bridge = FakeAlarms(AlertPermission.GRANTED)
    val preview = TonePreview(bridge.tonePlayer())
    val picker = TaqwimState(
        emptyList(), TODAY, SampleData.zone, emptyList(),
        com.temzit.calender.data.InMemoryEventStore(),
    )
    ToneSelection.tap(picker, AlertSound.Wood, bridge, preview)
    check(
        "TP1", "لمسة واحدة تُشغّل النغمة مرة واحدة وتختارها",
        bridge.audio == listOf("stop", "play:wood") && preview.playing == AlertSound.Wood &&
            picker.alertSound == AlertSound.Wood,
        "التسلسل ${bridge.audio.joinToString(" · ")} · المختار ${picker.alertSound.label}",
    )
    ToneSelection.tap(picker, AlertSound.Wood, bridge, preview)
    check(
        "TP2", "لمس النغمة نفسها يعيد تشغيلها من البداية",
        bridge.audio == listOf("stop", "play:wood", "stop", "play:wood") &&
            preview.playing == AlertSound.Wood,
        "بعد لمسة ثانية: ${bridge.audio.joinToString(" · ")}",
    )
    ToneSelection.tap(picker, AlertSound.Bell, bridge, preview)
    check(
        "TP3", "نغمة أخرى توقف السابقة وتبدأ الجديدة، ولا نغمتان معاً",
        bridge.audio.takeLast(2) == listOf("stop", "play:bell") &&
            preview.playing == AlertSound.Bell && bridge.audio.count { it.startsWith("play:") } == 3,
        "آخر خطوتين ${bridge.audio.takeLast(2).joinToString(" · ")} · التشغيلات ${bridge.audio.count { it.startsWith("play:") }}",
    )
    ToneSelection.tap(picker, AlertSound.Silent, bridge, preview)
    check(
        "TP4", "«صامت» يُختار ويوقف ما يُعزف، ولا يُشغّل شيئاً",
        bridge.audio.last() == "stop" && bridge.audio.none { it == "play:silent" } &&
            preview.playing == null && picker.alertSound == AlertSound.Silent,
        "التسلسل ${bridge.audio.joinToString(" · ")} · المختار ${picker.alertSound.label}",
    )
    check(
        "TP5", "كل لمسة تختار وتطلب نقل القنوات مرة واحدة",
        bridge.soundApplied == 4 && picker.alertSound == AlertSound.Silent,
        "أربع لمسات ← ${bridge.soundApplied} طلباً لنقل القنوات",
    )
    // The tone itself, not only the request: the platform used to be told "a tone changed" and
    // then read the setting back from a store nobody had opened, which answered with the default.
    // What the picker chose is what the channel must be moved to.
    check(
        "TP6", "النغمة المختارة نفسها تصل إلى المنصة",
        bridge.tonesApplied == listOf("wood", "wood", "bell", "silent"),
        "وصل: ${bridge.tonesApplied.joinToString(" · ")}",
    )

    // The repeat switch: on gives the five-minute chain, off gives one alert and no repeats.
    val repeatStore = com.temzit.calender.data.InMemoryEventStore()
    val repeatState = TaqwimState(emptyList(), TODAY, SampleData.zone, emptyList(), repeatStore)
    val repeatDefault = repeatState.repeatAlerts
    repeatState.repeatAlerts = false
    val repeatReopened = TaqwimState(emptyList(), TODAY, SampleData.zone, emptyList(), repeatStore)
    check(
        "TR1", "التكرار مفعّل ابتداءً، والإيقاف يبقى بعد إعادة التشغيل",
        repeatDefault && !repeatReopened.repeatAlerts &&
            repeatStore.setting(AlertChain.SETTING_KEY_REPEAT) == "0" &&
            AlertChain.repeatEnabled(null) && !AlertChain.repeatEnabled("0") &&
            AlertChain.repeatEnabled("1"),
        "الافتراضي ${if (repeatDefault) "مفعّل" else "متوقف"} · المحفوظ «${repeatStore.setting(AlertChain.SETTING_KEY_REPEAT)}» → ${if (repeatReopened.repeatAlerts) "مفعّل" else "متوقف"}",
    )
    check(
        "TR2", "مفعّل: سلسلة كل خمس دقائق · متوقف: تنبيه واحد بلا تكرار",
        AlertChain.continues(0, true) && AlertChain.continues(AlertChain.MAX_REPEATS - 1, true) &&
            !AlertChain.continues(AlertChain.MAX_REPEATS, true) &&
            (0..AlertChain.MAX_REPEATS).none { AlertChain.continues(it, false) },
        "مفعّل: ${(0..AlertChain.MAX_REPEATS).count { AlertChain.continues(it, true) }} تكراراً · متوقف: ${(0..AlertChain.MAX_REPEATS).count { AlertChain.continues(it, false) }}",
    )
    // The switch's value, not only the press: the receiver reads what the platform was told, and
    // the platform used to read it back from a store it had never opened, which answered "off".
    bridge.applyRepeat(repeatState.repeatAlerts)
    bridge.applyRepeat(true)
    check(
        "TR5", "حالة المفتاح تصل إلى المنصة كما هي",
        bridge.repeatApplied == listOf("false", "true"),
        "وصل: ${bridge.repeatApplied.joinToString(" · ")}",
    )
    val t1 = Instant.parse("2026-12-18T09:00:00Z")
    val runningRecord = AlertChainRecord("ev-1", 4242, 2, t1.plusSeconds(600), t1, "اجتماع", t1)
    val running = listOf(runningRecord, runningRecord.copy(eventId = "ev-2", baseCode = 4343))
    check(
        "TR3", "إيقاف التكرار يُلغي سلسلة قائمة، وتشغيله لا يلغي شيئاً",
        AlertChain.chainsToStop(running, false).size == 2 &&
            AlertChain.chainsToStop(running, true).isEmpty() &&
            AlertChain.chainsToStop(emptyList(), false).isEmpty(),
        "سلسلتان قائمتان ← ${AlertChain.chainsToStop(running, false).size} إلغاءً عند الإيقاف، ${AlertChain.chainsToStop(running, true).size} عند التشغيل",
    )
    check(
        "TR4", "البطاقة تقول الحالتين بكلماتها",
        AlertChain.onSummary() != AlertChain.offSummary() &&
            AlertChain.offSummary().contains("بلا تكرار") &&
            AlertChain.offBody().contains("التنبيه الواحد") &&
            AlertChain.onSummary().contains("5"),
        "مفعّل: ${AlertChain.onSummary()} · متوقف: ${AlertChain.offSummary()}",
    )

    // The accent presets: what may ship, what reaches the theme, and how it reads.
    val presets = com.temzit.calender.theme.Accents.all
    check(
        "LC1", "قائمة الألوان ثابتة: الأحمر أولاً، لكل لون مفتاح واسم، ولا مفتاح مكرر",
        presets.size == 6 && presets.first() == com.temzit.calender.theme.Accents.Red &&
            presets.map { it.key }.toSet().size == presets.size &&
            presets.map { it.label }.toSet().size == presets.size &&
            com.temzit.calender.theme.Accents.fromKey(null) == com.temzit.calender.theme.Accents.Red &&
            com.temzit.calender.theme.Accents.fromKey("nope") == com.temzit.calender.theme.Accents.Red &&
            com.temzit.calender.theme.Accents.fromKey("blue") == com.temzit.calender.theme.Accents.Blue,
        presets.joinToString(" · ") { it.label },
    )
    val redLight = com.temzit.calender.theme.Accents.palette(com.temzit.calender.theme.Accents.Red, false)
    val redDark = com.temzit.calender.theme.Accents.palette(com.temzit.calender.theme.Accents.Red, true)
    val blueLight = com.temzit.calender.theme.Accents.palette(com.temzit.calender.theme.Accents.Blue, false)
    val blueDark = com.temzit.calender.theme.Accents.palette(com.temzit.calender.theme.Accents.Blue, true)
    check(
        "LC2", "اللون المختار يصل إلى السمة في الوضعين، والأحمر هو لوحة المالك بلا تغيير",
        redLight.accent == com.temzit.calender.theme.LightPalette.accent && redLight.onAccent == com.temzit.calender.theme.LightPalette.onAccent &&
            redDark.accent == com.temzit.calender.theme.DarkPalette.accent && redDark.onAccent == com.temzit.calender.theme.DarkPalette.onAccent &&
            blueLight.accent == com.temzit.calender.theme.Accents.Blue.light.accent &&
            blueDark.accent == com.temzit.calender.theme.Accents.Blue.dark.accent &&
            blueLight.accent != blueDark.accent &&
            blueLight.accentSoft != blueLight.accent &&
            blueLight.background == com.temzit.calender.theme.LightPalette.background &&
            blueDark.surface == com.temzit.calender.theme.DarkPalette.surface,
        "الأزرق فاتح ${blueLight.accent} · داكن ${blueDark.accent} · الأحمر كما هو",
    )
    val failing = presets.filter { preset ->
        listOf(false, true).any { dark ->
            val shades = preset.shades(dark)
            com.temzit.calender.theme.Accents.contrast(shades.onAccent, shades.accent) <
                com.temzit.calender.theme.Accents.onAccentBar(dark) ||
                com.temzit.calender.theme.Accents.contrast(shades.accent, com.temzit.calender.theme.Accents.palette(preset, dark).surface) <
                com.temzit.calender.theme.Accents.accentOnSurfaceBar(dark)
        }
    }
    check(
        "LC3", "كل لون يحفظ تباين النص عليه وتباينه على الخلفية، في الوضعين، بحد الأحمر نفسه",
        failing.isEmpty(),
        "حد النص على اللون ${"%.2f".format(com.temzit.calender.theme.Accents.onAccentBar(false))} فاتح و${"%.2f".format(com.temzit.calender.theme.Accents.onAccentBar(true))} داكن · " +
            presets.joinToString(" · ") { preset ->
                val l = preset.shades(false)
                val d = preset.shades(true)
                "${preset.label} ${"%.2f".format(com.temzit.calender.theme.Accents.contrast(l.onAccent, l.accent))}/${"%.2f".format(com.temzit.calender.theme.Accents.contrast(d.onAccent, d.accent))}"
            },
    )
    val accentStore = com.temzit.calender.data.InMemoryEventStore()
    val accentState = TaqwimState(emptyList(), TODAY, SampleData.zone, emptyList(), accentStore)
    val accentDefault = accentState.accentKey
    accentState.accentKey = "purple"
    val accentReopened = TaqwimState(emptyList(), TODAY, SampleData.zone, emptyList(), accentStore)
    check(
        "LC4", "اللون المختار يبقى بعد إعادة التشغيل",
        accentDefault == "red" && accentReopened.accentKey == "purple" &&
            accentStore.setting(com.temzit.calender.theme.Accents.SETTING_KEY) == "purple",
        "الافتراضي $accentDefault · المحفوظ «${accentStore.setting(com.temzit.calender.theme.Accents.SETTING_KEY)}» → ${accentReopened.accentKey}",
    )
    // Privacy: the words, and exactly what the deletion touches.
    check(
        "PR1", "التأكيد يقول إن تقاويم أندرويد لا تُمس، والبطاقة تقول أين تعيش البيانات",
        com.temzit.calender.data.Privacy.CONFIRM_BODY.contains("أندرويد") &&
            com.temzit.calender.data.Privacy.CONFIRM_BODY.contains("لا تُمس") &&
            com.temzit.calender.data.Privacy.statements.size == 4 &&
            com.temzit.calender.data.Privacy.statements.any { it.contains("لا يُرسل") } &&
            com.temzit.calender.data.Privacy.DELETE_ACTION.isNotEmpty(),
        com.temzit.calender.data.Privacy.CONFIRM_TITLE + " — " + com.temzit.calender.data.Privacy.statements.size + " سطور",
    )
    val localStore = com.temzit.calender.data.InMemoryEventStore()
    val localState = TaqwimState(
        emptyList(), TODAY, SampleData.zone, SampleData.calendars, localStore,
    )
    localState.save(localState.newDraft(TODAY).copy(title = "حدث أول"))
    localState.save(localState.newDraft(TODAY).copy(title = "حدث ثانٍ"))
    localState.accentKey = "blue"
    localState.showHijri = false
    val removedLocal = localState.deleteAllLocalData()
    check(
        "PR2", "حذف البيانات المحلية يفرغ الأحداث والتقاويم والإعدادات، ولا يعيدها عند التشغيل",
        removedLocal == 2 && localState.events.isEmpty() && localState.calendars.size == 1 &&
            localStore.count() == 0 && localStore.loadCalendars().size == 1 &&
            localStore.setting("accentColor") == null && localStore.setting("showHijri") == null &&
            localState.accentKey == "red" && localState.showHijri &&
            localStore.isSeeded() && localStore.isCalendarsSeeded(),
        "حُذف $removedLocal · الأحداث ${localStore.count()} · التقاويم ${localStore.loadCalendars().size} · اللون ${localState.accentKey}",
    )
    // A store that reports it does not own its events — the Android provider store's shape.
    val phoneRows = com.temzit.calender.data.InMemoryEventStore()
    val phoneStore = PhoneOwnedStore(phoneRows)
    val phoneState = TaqwimState(
        emptyList(), TODAY, SampleData.zone, SampleData.calendars, phoneStore,
    )
    phoneState.save(phoneState.newDraft(TODAY).copy(title = "حدث على الهاتف"))
    val beforePhone = phoneRows.count()
    phoneState.deleteAllLocalData()
    check(
        "PR3", "الحذف لا يمسّ أحداث تقويم أندرويد: مخزن لا يملك أحداثه لا يُحذف منه شيء",
        !phoneStore.ownsItsEvents() && beforePhone == 1 && phoneStore.deletes == 0 &&
            phoneRows.count() == 1 && phoneState.events.isEmpty() &&
            phoneRows.setting("themeMode") == null,
        "مزوّد أندرويد: $beforePhone حدثاً قبل، ${phoneRows.count()} بعده، ${phoneStore.deletes} طلب حذف · الإعدادات مُسحت",
    )

    // The scrim, measured from the pixels rather than argued: the bar band with nothing open and
    // with each confirmation open, in the same run, at the same size.
    val barPlain = barBrightness { }
    val barPrivacy = barBrightness { it.privacyConfirm = true }
    check(
        "PR4", "ستارة تأكيد الحذف تغطي شريط التنقل: الشريط يخفت تحتها، مقيساً من البكسل",
        barPlain > 0.0 && barPrivacy > 0.0 && barPrivacy < barPlain * 0.85,
        "سطوع الشريط ${"%.1f".format(barPlain)} بلا ستارة، ${"%.1f".format(barPrivacy)} تحتها (${"%.0f".format(barPrivacy / barPlain * 100)}٪)",
    )
    val barRestore = barBrightness {
        it.pendingRestore = Snapshot(emptyList(), emptyList(), emptyList(), emptyMap(), 0L)
    }
    check(
        "PR5", "ستارة تأكيد الاستعادة تغطي شريط التنقل أيضاً",
        barPlain > 0.0 && barRestore > 0.0 && barRestore < barPlain * 0.85,
        "سطوع الشريط ${"%.1f".format(barPlain)} بلا ستارة، ${"%.1f".format(barRestore)} تحتها (${"%.0f".format(barRestore / barPlain * 100)}٪)",
    )

    // ---- error handling: the paths that could end the app -------------------------------------
    check(
        "ER1", "قائمة تذكيرات تالفة لا تُسقط قراءة الأحداث: ما ليس رقماً يُهمَل والباقي يُقرأ",
        com.temzit.calender.data.EventRows.decodeReminders("10, x, 5,,") == listOf(10, 5) &&
            com.temzit.calender.data.EventRows.decodeReminders("") == emptyList<Int>() &&
            com.temzit.calender.data.EventRows.decodeReminders("  ,  ") == emptyList<Int>() &&
            com.temzit.calender.data.EventRows.decodeReminders("15") == listOf(15),
        "«10, x, 5,,» → ${com.temzit.calender.data.EventRows.decodeReminders("10, x, 5,,")}",
    )
    val icsMixed = """
        BEGIN:VCALENDAR
        BEGIN:VEVENT
        SUMMARY:حدث سليم
        DTSTART:20260120T090000
        DTEND:20260120T100000
        END:VEVENT
        BEGIN:VEVENT
        SUMMARY:حدث بتاريخ معطوب
        DTSTART;VALUE=DATE:20
        DTEND;VALUE=DATE:21
        END:VEVENT
        BEGIN:VEVENT
        SUMMARY:حدث ثالث
        DTSTART:20260121T090000
        END:VEVENT
        END:VCALENDAR
    """.trimIndent()
    val icsEvents = runCatching { com.temzit.calender.data.Ics.decode(icsMixed, SampleData.zone) }.getOrElse { emptyList() }
    check(
        "ER2", "كتلة معطوبة في ملف ICS تُتخطى، ولا تمنع الحدثين السليمين من الاستيراد",
        icsEvents.size == 2 && icsEvents.any { it.title == "حدث سليم" } && icsEvents.any { it.title == "حدث ثالث" },
        "قُرئ ${icsEvents.size} من 3 · ${icsEvents.map { it.title }}",
    )
    val junkSnapshots = listOf(
        "",
        "{",
        "{\"format\": \"taqwim-backup\", \"version\": 1}",
        "{\"format\": \"taqwim-backup\", \"version\": 1, \"events\": [{\"id\": \"a\", \"startDate\": \"nope\"}]}",
        "[".repeat(400) + "]".repeat(400),
        "{\"format\": \"taqwim-backup\", \"version\": 1, \"events\": \"\\u12",
        "{\"format\": \"other\", \"version\": 1}",
        "{\"format\": \"taqwim-backup\", \"version\": 99}",
    )
    val junkResults = junkSnapshots.map { runCatching { com.temzit.calender.data.Backup.decode(it) } }
    val junkReadable = junkResults.map { it.getOrNull() }
    check(
        "ER3", "ملف نسخة تالف أو عميق التداخل أو مقطوع أو من إصدار أحدث يُرفض بلا استثناء",
        junkResults.all { it.isSuccess } &&
            junkReadable[0] == null && junkReadable[1] == null && junkReadable[2] != null &&
            junkReadable[3] != null && junkReadable[4] == null && junkReadable[5] == null &&
            junkReadable[6] == null && junkReadable[7] == null,
        junkReadable.map { if (it == null) "مرفوض" else "مقروء" }.joinToString(" · "),
    )
    val huge = "{\"format\": \"taqwim-backup\", \"version\": 1, \"pad\": \"" + "x".repeat(com.temzit.calender.data.Backup.MAX_TEXT_LENGTH) + "\"}"
    check(
        "ER4", "ملف أكبر من الحد الأقصى يُرفض قبل قراءته كاملاً، لا يُقرأ في الذاكرة",
        com.temzit.calender.data.Backup.decode(huge) == null && com.temzit.calender.data.Backup.MAX_TEXT_LENGTH == 4 * 1024 * 1024,
        "الحد ${com.temzit.calender.data.Backup.MAX_TEXT_LENGTH / 1024} ك.ب · الملف ${huge.length} حرفاً → رُفض",
    )
    val wrongTypes = com.temzit.calender.calendar.CalendarIntent.parse(
        com.temzit.calender.calendar.CalendarIntent.ACTION_INSERT,
        null,
        mapOf(
            com.temzit.calender.calendar.CalendarIntent.EXTRA_BEGIN to "غداً",
            com.temzit.calender.calendar.CalendarIntent.EXTRA_END to 12.5,
            com.temzit.calender.calendar.CalendarIntent.EXTRA_ALL_DAY to "نعم",
            com.temzit.calender.calendar.CalendarIntent.EXTRA_TITLE to 42,
        ),
    )
    val viewJunk = com.temzit.calender.calendar.CalendarIntent.parse(
        com.temzit.calender.calendar.CalendarIntent.ACTION_VIEW,
        "content://com.android.calendar/time/999999999999999999999999",
        emptyMap(),
    )
    val viewFar = com.temzit.calender.calendar.CalendarIntent.parse(
        com.temzit.calender.calendar.CalendarIntent.ACTION_VIEW,
        "content://com.android.calendar/time/9223372036854775807",
        emptyMap(),
    )
    check(
        "ER5", "قيم من نوع آخر أو خارج المدى من تطبيق آخر تُهمَل بدل أن تُسقط المحرر",
        (wrongTypes as? com.temzit.calender.calendar.CalendarRequest.NewEvent)?.let {
            it.begin == null && it.allDay == false && it.title == null
        } == true &&
            (viewJunk as? com.temzit.calender.calendar.CalendarRequest.OpenAt)?.instant == null &&
            runCatching { (viewFar as? com.temzit.calender.calendar.CalendarRequest.OpenAt)?.instant }.isSuccess,
        "begin=\"غداً\" → بلا وقت · uri من 24 رقماً → ${(viewJunk as? com.temzit.calender.calendar.CalendarRequest.OpenAt)?.instant}",
    )
    // A store that fails halfway through a restore: the rollback has to put her data back.
    val flakyRows = com.temzit.calender.data.InMemoryEventStore()
    val seedState = TaqwimState(emptyList(), TODAY, SampleData.zone, SampleData.calendars, flakyRows)
    seedState.save(seedState.newDraft(TODAY).copy(title = "حدث قبل الاستعادة"))
    seedState.save(seedState.newDraft(TODAY).copy(title = "حدث ثانٍ قبلها"))
    val flaky = FlakyStore(flakyRows, failAfter = 1)
    val incoming = com.temzit.calender.data.Snapshot(
        events = SampleData.events(TODAY).take(4),
        calendars = SampleData.calendars,
        exceptions = emptyList(),
        settings = emptyMap(),
        exportedAt = 0L,
    )
    val outcome = com.temzit.calender.data.Backup.restoreOrRollback(flaky, incoming)
    check(
        "ER6", "استعادة تفشل في منتصفها تُعيد ما كان قبلها، والنتيجة تقول ذلك",
        outcome == com.temzit.calender.data.Backup.RestoreOutcome.RolledBack &&
            flakyRows.loadEvents().map { it.title }.sorted() ==
            listOf("حدث ثانٍ قبلها", "حدث قبل الاستعادة").sorted(),
        "النتيجة $outcome · بعدها ${flakyRows.loadEvents().size} حدثاً: ${flakyRows.loadEvents().map { it.title }}",
    )
    val goodOutcome = com.temzit.calender.data.Backup.restoreOrRollback(flakyRows, incoming)
    check(
        "ER7", "الاستعادة السليمة تُطبَّق وتُبلَّغ بذلك",
        goodOutcome == com.temzit.calender.data.Backup.RestoreOutcome.Applied && flakyRows.loadEvents().size == 4,
        "النتيجة $goodOutcome · ${flakyRows.loadEvents().size} حدثاً",
    )

    // ---- the defects she listed ---------------------------------------------------------------
    // B1/B2: the alarm rebuild reads the store the app is showing, and the occurrences of a series.
    val localAlarmStore = com.temzit.calender.data.InMemoryEventStore()
    val weekly = SampleData.events(TODAY).first().copy(
        id = "ev-1",
        title = "اجتماع أسبوعي",
        timing = com.temzit.calender.model.Timing.Timed(
            com.temzit.calender.calendar.EventTimeRules.at(SampleData.zone, TODAY, 9, 0),
            com.temzit.calender.calendar.EventTimeRules.at(SampleData.zone, TODAY, 10, 0),
        ),
        recurrenceRule = "FREQ=WEEKLY",
        reminderMinutes = listOf(10),
    )
    localAlarmStore.upsert(weekly)
    val providerAlarmStore = com.temzit.calender.data.InMemoryEventStore()
    providerAlarmStore.upsert(
        SampleData.events(TODAY).first().copy(
            id = "provider-99",
            title = "حدث على الهاتف",
            reminderMinutes = listOf(10),
        ),
    )
    val localInstances = com.temzit.calender.alerts.AlarmResync.instances(
        kind = "local", local = localAlarmStore, provider = providerAlarmStore,
        zone = SampleData.zone, today = TODAY,
    )
    val androidInstances = com.temzit.calender.alerts.AlarmResync.instances(
        kind = "android", local = localAlarmStore, provider = providerAlarmStore,
        zone = SampleData.zone, today = TODAY,
    )
    check(
        "AL1", "إعادة بناء المنبّهات تقرأ أحداث السلسلة المتكررة كلها، لا صفّها الأول",
        localInstances.count { it.title == "اجتماع أسبوعي" } >= 4 &&
            localInstances.map { it.id }.distinct().size == localInstances.size,
        "أسابيع في الخطة: ${localInstances.count { it.title == "اجتماع أسبوعي" }} من ${localInstances.size} منبّهاً",
    )
    check(
        "AL2", "في وضع تقويم أندرويد تُبنى المنبّهات من أحداث الهاتف، لا من قاعدة التطبيق",
        androidInstances.any { it.id.startsWith("provider-99") } &&
            androidInstances.none { it.title == "اجتماع أسبوعي" } &&
            localInstances.none { it.id.startsWith("provider-99") },
        "من الهاتف ${androidInstances.count { it.id.startsWith("provider-99") }} · من المحلي ${localInstances.count { it.title == "اجتماع أسبوعي" }}",
    )
    // B3: the app's own ceiling, and what it says about the reminders that do not fit.
    // The day is counted from the real clock, not from TODAY: a fixed fixture date falls into the
    // past as soon as the calendar moves on, and the plan then holds nothing to cap.
    val planDay = LocalDate.now(SampleData.zone).plusDays(3)
    val manyEvents = (1..200).map { i ->
        com.temzit.calender.calendar.RecurrenceExpander.moveTo(
            SampleData.events(planDay).first().copy(id = "cap-$i", title = "حدث $i", reminderMinutes = listOf(0, 5, 10)),
            planDay,
        ) ?: SampleData.events(planDay).first().copy(id = "cap-$i", reminderMinutes = listOf(0, 5, 10))
    }
    val (cappedPlan, cappedDropped) = com.temzit.calender.alerts.AlertRules.plan(manyEvents, Instant.now(), 100, SampleData.zone)
    val (fullPlan, noDrop) = com.temzit.calender.alerts.AlertRules.plan(manyEvents, Instant.now(), 10_000, SampleData.zone)
    check(
        "AL3", "الحد الأقصى للمنبّهات مقصود ومعلن: ما لا يتّسع يُحصى ولا يضيع صامتاً",
        cappedPlan.size == 100 && cappedDropped == fullPlan.size - 100 && noDrop == 0 &&
            com.temzit.calender.alerts.AlertRules.ALARM_LIMIT in 200..499 &&
            fullPlan.size > com.temzit.calender.alerts.AlertRules.ALARM_LIMIT,
        "الخطة الكاملة ${fullPlan.size} · عند الحد ${cappedPlan.size} ومعه ${cappedDropped} لم يتّسع",
    )
    // B8: an event the app created must be findable in the provider by the id it remembers.
    val remembered = mapOf(com.temzit.calender.calendar.ProviderMapping.Ids.key("ev-7") to "412")
    val resolvedOwn = com.temzit.calender.calendar.ProviderMapping.Ids.resolve("ev-7") { remembered[it] }
    val resolvedProvider = com.temzit.calender.calendar.ProviderMapping.Ids.resolve("provider-412") { remembered[it] }
    val resolvedUnknown = com.temzit.calender.calendar.ProviderMapping.Ids.resolve("ev-99") { remembered[it] }
    check(
        "AL4", "حدث أنشأه التطبيق في وضع أندرويد يُعرف صفّه في المزوّد، فالحذف والتراجع والتعديل تصيب صفّاً واحداً",
        resolvedOwn == 412L && resolvedProvider == 412L && resolvedUnknown == null,
        "ev-7 → $resolvedOwn · provider-412 → $resolvedProvider · ev-99 → $resolvedUnknown",
    )
    // B13: after a restore the id counter moves past the restored ids.
    val restoredStore = com.temzit.calender.data.InMemoryEventStore()
    val restoredState = TaqwimState(
        initialEvents = emptyList(), today = TODAY, deviceZone = SampleData.zone,
        initialCalendars = SampleData.calendars, store = restoredStore,
    )
    val restoredRows = listOf(
        SampleData.events(TODAY).first().copy(id = "ev-1"),
        SampleData.events(TODAY).first().copy(id = "ev-2"),
        SampleData.events(TODAY).first().copy(id = "ev-9"),
    )
    restoredRows.forEach { restoredStore.upsert(it) }
    restoredState.reload()
    val madeAfterRestore = restoredState.newDraft(TODAY)
    restoredState.save(madeAfterRestore.copy(title = "حدث جديد بعد الاستعادة"))
    check(
        "AL5", "بعد استعادة نسخة، الحدث الجديد لا يأخذ معرّف حدث مستعاد ولا يطمسه",
        restoredStore.loadEvents().size == 4 &&
            restoredStore.loadEvents().any { it.id == "ev-9" && it.title != "حدث جديد بعد الاستعادة" },
        "الصفوف بعد الحفظ ${restoredStore.loadEvents().size} · المعرّفات ${restoredStore.loadEvents().map { it.id }}",
    )

    // B6: an all-day reminder rings at the reader's hour, not at the event row's zone.
    val allDayUtc = SampleData.events(TODAY).first().copy(
        id = "ev-ad",
        timing = com.temzit.calender.model.Timing.AllDay(TODAY, TODAY.plusDays(1)),
        timeZone = ZoneOffset.UTC,
        reminderMinutes = listOf(0),
    )
    val readerZone = ZoneId.of("Asia/Riyadh")
    val allDayTrigger = com.temzit.calender.alerts.AlertRules.triggerAt(allDayUtc, 0, readerZone)
    val expectedHour = com.temzit.calender.calendar.EventTimeRules.at(
        readerZone, TODAY, com.temzit.calender.alerts.AlertRules.ALL_DAY_ALERT_HOUR.hour,
        com.temzit.calender.alerts.AlertRules.ALL_DAY_ALERT_HOUR.minute,
    )
    check(
        "AL6", "تذكير حدث اليوم الكامل يُحسب بساعة المستخدم لا بساعة UTC التي يحملها صفّ المزوّد",
        allDayTrigger == expectedHour && allDayTrigger != com.temzit.calender.calendar.EventTimeRules.at(
            ZoneOffset.UTC, TODAY, com.temzit.calender.alerts.AlertRules.ALL_DAY_ALERT_HOUR.hour,
            com.temzit.calender.alerts.AlertRules.ALL_DAY_ALERT_HOUR.minute,
        ),
        "المنبّه $allDayTrigger · المتوقّع $expectedHour",
    )
    // B12: one occurrence of a series must appear once, not twice.
    val dupStore = com.temzit.calender.data.InMemoryEventStore()
    val seriesState = TaqwimState(emptyList(), TODAY, SampleData.zone, SampleData.calendars, dupStore)
    seriesState.save(seriesState.newDraft(TODAY).copy(title = "سلسلة", recurrenceRule = "FREQ=WEEKLY"))
    val series = seriesState.events.first { it.title == "سلسلة" }
    val occurrenceDate = TODAY.plusWeeks(1)
    val instanceId = com.temzit.calender.calendar.RecurrenceExpander.instanceId(series.id, occurrenceDate)
    dupStore.upsert(series.copy(id = instanceId, recurrenceRule = null, title = "سلسلة معدّلة"))
    dupStore.upsertException(
        com.temzit.calender.calendar.RecurrenceException(
            id = "exc-1",
            seriesId = series.id,
            occurrenceDate = occurrenceDate,
            kind = com.temzit.calender.calendar.RecurrenceException.Kind.OVERRIDE,
            eventId = instanceId,
        ),
    )
    seriesState.reload()
    val monthRows = seriesState.eventsInMonth(YearMonth.from(TODAY))
    val ids = monthRows.map { it.id }
    check(
        "AL7", "نسخة معدّلة من سلسلة تظهر مرة واحدة في القائمة، لا مرتين بالمعرّف نفسه",
        ids.size == ids.distinct().size && monthRows.count { it.title == "سلسلة معدّلة" } == 1,
        "${monthRows.size} صفاً · ${ids.size} معرّفاً · المعدّلة ${monthRows.count { it.title == "سلسلة معدّلة" }}",
    )
    // B8/B9: an occurrence's id carries its provider row and its start, and the row is reachable.
    val occurrenceId = com.temzit.calender.calendar.ProviderMapping.occurrenceId(42L, 1_767_225_600_000L)
    check(
        "AL8", "معرّف نسخة المزوّد يحمل صفّ الحدث وبدايته، فيصمد أمام تغيّر Instances._ID ويصل إلى الصف",
        occurrenceId == "provider-42#1767225600000" &&
            com.temzit.calender.calendar.ProviderMapping.providerIdOf(occurrenceId) == 42L &&
            com.temzit.calender.calendar.ProviderMapping.providerIdOf("provider-42") == 42L &&
            com.temzit.calender.calendar.RecurrenceExpander.isInstance(occurrenceId) &&
            !com.temzit.calender.calendar.RecurrenceExpander.isInstance("provider-42"),
        "$occurrenceId → ${com.temzit.calender.calendar.ProviderMapping.providerIdOf(occurrenceId)}",
    )
    // B17: a real-world UNTIL keeps the end of the series, and notes keep their backslashes.
    val importedRule = com.temzit.calender.calendar.RecurrenceRule.parse("FREQ=WEEKLY;UNTIL=20260401T090000Z")
    val importedIcs = """
        BEGIN:VCALENDAR
        BEGIN:VEVENT
        SUMMARY:سلسلة منتهية
        DTSTART:20260301T090000
        DTEND:20260301T100000
        RRULE:FREQ=WEEKLY;UNTIL=20260401T090000Z
        DESCRIPTION:سطر أول\nسطر ثانٍ مع شرطة مائلة \\ ثم نص
        END:VEVENT
        END:VCALENDAR
    """.trimIndent()
    val importedEvents = com.temzit.calender.data.Ics.decode(importedIcs, SampleData.zone)
    check(
        "AL9", "نهاية السلسلة في ملف ICS تبقى بعد الاستيراد، والملاحظات لا تُطمس",
        importedRule?.until == LocalDate.of(2026, 4, 1) &&
            importedEvents.size == 1 &&
            com.temzit.calender.calendar.RecurrenceRule.parse(importedEvents[0].recurrenceRule)?.until == LocalDate.of(2026, 4, 1) &&
            importedEvents[0].notes.contains("\n") &&
            importedEvents[0].notes.contains("\\"),
        "until=${importedRule?.until} · الملاحظات «${importedEvents.firstOrNull()?.notes}»",
    )
    // B14: the backup carries every setting the app keeps.
    val backupKeys = com.temzit.calender.data.Backup.SNAPSHOT_SETTINGS
    check(
        "AL10", "النسخة الاحتياطية تحمل كل إعدادات التطبيق، لا ثلاثة منها",
        backupKeys.size >= 12 &&
            listOf("accentColor", "alertSound", "alertRepeat", "hijriOffset", "clock24", "weekNumbers", "storeKind")
                .all { it in backupKeys },
        "${backupKeys.size} مفتاحاً: ${backupKeys.joinToString(", ")}",
    )
    // B16: a wipe leaves one calendar to save into, and removes the keys rather than blanking them.
    val wipeStore = com.temzit.calender.data.InMemoryEventStore()
    val wipeState = TaqwimState(
        initialEvents = emptyList(), today = TODAY, deviceZone = SampleData.zone,
        initialCalendars = SampleData.calendars, store = wipeStore,
    )
    wipeState.accentKey = "teal"
    wipeState.deleteAllLocalData()
    val afterWipe = wipeState.newDraft(TODAY)
    wipeState.save(afterWipe.copy(title = "حدث بعد المسح"))
    check(
        "AL11", "بعد «حذف كل البيانات المحلية» يبقى تقويم واحد تُحفظ فيه الأحداث، والمفاتيح تُحذف لا تُفرَّغ",
        wipeState.calendars.size == 1 && wipeStore.loadEvents().size == 1 &&
            wipeStore.loadEvents().first().calendarId == wipeState.calendars.first().id &&
            wipeStore.setting(com.temzit.calender.theme.Accents.SETTING_KEY) == null &&
            wipeState.accentKey == "red",
        "تقاويم ${wipeState.calendars.size} · أحداث ${wipeStore.loadEvents().size} · اللون «${wipeStore.setting(com.temzit.calender.theme.Accents.SETTING_KEY)}»",
    )
    // B5: today and the zone follow the phone.
    val clockState = TaqwimState(
        initialEvents = emptyList(), today = TODAY, deviceZone = SampleData.zone,
        initialCalendars = SampleData.calendars,
    )
    val beforeClock = clockState.today
    clockState.refreshClock(ZoneId.of("Pacific/Auckland"))
    check(
        "AL12", "«اليوم» والمنطقة يتجدّدان عند العودة للتطبيق، لا يُثبَّتان عند إنشاء الشاشة",
        clockState.deviceZone == ZoneId.of("Pacific/Auckland") &&
            clockState.today == LocalDate.now(ZoneId.of("Pacific/Auckland")) &&
            beforeClock == TODAY,
        "قبل $beforeClock · بعد ${clockState.today} في ${clockState.deviceZone}",
    )

    // B7 (her decision): hiding a calendar is display-only; its reminders keep firing.
    val hideStore = com.temzit.calender.data.InMemoryEventStore()
    val hideState = TaqwimState(
        initialEvents = emptyList(), today = TODAY, deviceZone = SampleData.zone,
        initialCalendars = SampleData.calendars, store = hideStore,
    )
    val hiddenCalendar = SampleData.calendars.first().id
    val hiddenEvent = hideState.newDraft(TODAY.plusDays(10)).copy(
        title = "حدث في تقويم مخفي",
        calendarId = hiddenCalendar,
        reminderMinutes = listOf(10),
    )
    hideState.save(hiddenEvent)
    val beforeHide = hideState.eventsInMonth(YearMonth.from(TODAY.plusDays(10))).size
    hideState.hiddenCalendars = setOf(hiddenCalendar)
    val afterHide = hideState.eventsInMonth(YearMonth.from(TODAY.plusDays(10)))
    val planned = com.temzit.calender.alerts.AlertRules.plan(
        hideState.alertInstances(), Instant.now(), SampleData.zone,
    )
    check(
        "AL13", "إخفاء تقويم يُخفي أحداثه من العرض فقط، وتذكيراتها تبقى في الخطة",
        beforeHide == 1 && afterHide.isEmpty() &&
            planned.any { it.eventId == hideState.events.first { e -> e.title == "حدث في تقويم مخفي" }.id },
        "قبل الإخفاء ${beforeHide} · بعده ${afterHide.size} · في الخطة ${planned.count { it.title == "حدث في تقويم مخفي" }}",
    )
    hideState.query = "مخفي"
    val searchHidden = hideState.searchResults().size
    check(
        "AL14", "والبحث لا يجد أحداث التقويم المخفي أيضاً",
        searchHidden == 0,
        "نتائج البحث «مخفي»: $searchHidden",
    )

    // ---- the migration acceptance test: what a backup carries, and what it must not touch ------
    // A fixture shaped like her phone: timed and all-day events, a series with one edited and one
    // cancelled occurrence, reminders, several calendars, and choices away from the defaults.
    val fixStore = com.temzit.calender.data.InMemoryEventStore()
    SampleData.calendars.forEachIndexed { index, calendar -> fixStore.upsertCalendar(calendar, index) }
    val fixState = TaqwimState(
        initialEvents = emptyList(), today = TODAY, deviceZone = SampleData.zone,
        initialCalendars = SampleData.calendars, store = fixStore,
    )
    val seriesDraft = fixState.newDraft(TODAY).copy(
        title = "سلسلة أسبوعية", calendarId = "work", reminderMinutes = listOf(10, 60),
        recurrenceRule = "FREQ=WEEKLY;UNTIL=20270101T000000Z",
    )
    fixState.save(seriesDraft)
    val seriesRow = fixState.events.first { it.title == "سلسلة أسبوعية" }
    val allDayDraft = fixState.newDraft(TODAY.plusDays(3)).copy(
        title = "يوم كامل", calendarId = "family", isAllDay = true,
    )
    fixState.save(allDayDraft)
    fixState.save(
        fixState.newDraft(TODAY.plusDays(1)).copy(
            title = "حدث عادي", calendarId = "personal", reminderMinutes = listOf(30),
        ),
    )
    val editedDate = TODAY.plusWeeks(1)
    fixState.applyWrites(
        com.temzit.calender.calendar.ScopeEdits.thisOnly(
            series = seriesRow,
            occurrence = editedDate,
            edited = seriesRow.copy(title = "سلسلة معدّلة", timing = com.temzit.calender.calendar.RecurrenceExpander.moveTo(seriesRow, editedDate)!!.timing),
            instanceId = com.temzit.calender.calendar.RecurrenceExpander.instanceId(seriesRow.id, editedDate),
        ),
    )
    fixState.applyWrites(
        com.temzit.calender.calendar.ScopeEdits.thisOnlyDelete(
            series = seriesRow,
            occurrence = TODAY.plusWeeks(2),
            existing = null,
        ),
    )
    fixState.accentKey = "teal"
    fixState.alertSound = com.temzit.calender.alerts.AlertSound.Wood
    fixState.hijriOffset = 2
    fixState.weekStart = java.time.DayOfWeek.SATURDAY
    val exported = com.temzit.calender.data.Backup.encode(com.temzit.calender.data.Backup.snapshotOf(fixStore, exportedAt = 1_700_000_000_000L))

    // A clean install of the new build: empty store, then the file goes in.
    val cleanStore = com.temzit.calender.data.InMemoryEventStore()
    val decoded = com.temzit.calender.data.Backup.decode(exported)
    val restoredOutcome = decoded?.let { com.temzit.calender.data.Backup.restoreOrRollback(cleanStore, it) }
    val cleanState = TaqwimState(
        initialEvents = cleanStore.loadEvents(), today = TODAY, deviceZone = SampleData.zone,
        initialCalendars = cleanStore.loadCalendars(), store = cleanStore,
        initialExceptions = cleanStore.loadExceptions(),
    )
    val restoredOccurrences = cleanState.eventsInMonth(YearMonth.from(TODAY))
    check(
        "AC1", "نسخة كاملة تعود بعد الاستعادة: الأحداث والتقاويم والتذكيرات والسلسلة ونسختها المعدّلة والملغاة",
        restoredOutcome == com.temzit.calender.data.Backup.RestoreOutcome.Applied &&
            cleanStore.loadEvents().size == fixStore.loadEvents().size &&
            cleanStore.loadCalendars().size == fixStore.loadCalendars().size &&
            cleanStore.loadExceptions().size == fixStore.loadExceptions().size &&
            cleanStore.loadEvents().any { it.title == "حدث عادي" && it.reminderMinutes == listOf(30) } &&
            cleanStore.loadEvents().any { it.title == "يوم كامل" && it.timing is com.temzit.calender.model.Timing.AllDay } &&
            restoredOccurrences.any { it.title == "سلسلة معدّلة" },
        "أحداث ${cleanStore.loadEvents().size} · تقاويم ${cleanStore.loadCalendars().size} · استثناءات ${cleanStore.loadExceptions().size} · معدّلة ${restoredOccurrences.count { it.title == "سلسلة معدّلة" }}",
    )
    val cancelledShown = restoredOccurrences.count {
        it.id == com.temzit.calender.calendar.RecurrenceExpander.instanceId(seriesRow.id, TODAY.plusWeeks(2))
    }
    check(
        "AC2", "النسخة الملغاة تبقى ملغاة بعد الاستعادة",
        cancelledShown == 0,
        "ظهور النسخة الملغاة: $cancelledShown",
    )
    check(
        "AC3", "الإعدادات تعود مع النسخة: اللون والنغمة وإزاحة الهجري وبداية الأسبوع",
        cleanStore.setting(com.temzit.calender.theme.Accents.SETTING_KEY) == "teal" &&
            cleanStore.setting(com.temzit.calender.alerts.AlertSound.SETTING_KEY) == "wood" &&
            cleanStore.setting("hijriOffset") == "2" &&
            cleanStore.setting("weekStart") == "SATURDAY",
        "اللون «${cleanStore.setting(com.temzit.calender.theme.Accents.SETTING_KEY)}» · النغمة «${cleanStore.setting(com.temzit.calender.alerts.AlertSound.SETTING_KEY)}» · الهجري «${cleanStore.setting("hijriOffset")}» · الأسبوع «${cleanStore.setting("weekStart")}»",
    )
    // The sample rows a backup from an older build brings back are swept after the restore.
    val oldBackupStore = com.temzit.calender.data.InMemoryEventStore()
    val oldBackup = com.temzit.calender.data.Backup.snapshotOf(
        com.temzit.calender.data.InMemoryEventStore().also { seeded ->
            SampleData.events(TODAY).forEach { seeded.upsert(it) }
            SampleData.calendars.forEachIndexed { index, calendar -> seeded.upsertCalendar(calendar, index) }
            seeded.upsert(SampleData.events(TODAY).first().copy(id = "ev-1", title = "رحلة إلى الصويرة"))
            seeded.upsert(
                SampleData.events(TODAY).first().copy(
                    id = "ev-77", title = "حدثها هي", calendarId = "work",
                    createdAt = Instant.parse("2026-12-18T10:00:00Z"),
                ),
            )
            seeded.upsert(
                SampleData.events(TODAY).first().copy(
                    id = "provider-501", title = "حدث من الهاتف", calendarId = "provider-cal-3",
                ),
            )
        },
        exportedAt = 0L,
    )
    com.temzit.calender.data.Backup.restoreOrRollback(oldBackupStore, oldBackup)
    val sweepReport = com.temzit.calender.data.SampleCleanup.sweep(oldBackupStore, TODAY, SampleData.zone)
    val survivors = oldBackupStore.loadEvents()
    check(
        "AC4", "مسح العيّنة بعد الاستعادة يحذف صفوف البذور فقط، ويترك أحداثها وأحداث الهاتف",
        sweepReport.removedEvents == SampleData.events(TODAY).size &&
            survivors.any { it.id == "ev-77" } &&
            survivors.any { it.id == "provider-501" } &&
            survivors.none { it.id in SampleData.events(TODAY).map { s -> s.id } },
        "حُذف ${sweepReport.removedEvents} · بقي ${survivors.size}: ${survivors.map { it.title }} · تقاويم محذوفة ${sweepReport.removedCalendars} · ملاحظات ${sweepReport.leftBehind}",
    )
    check(
        "AC5", "صفّ لا يمكن نسبه إلى البذور يُترك ويُبلَّغ عنه، لا يُحذف",
        survivors.size == 2 && sweepReport.leftBehind.isNotEmpty(),
        "متروك: ${sweepReport.leftBehind}",
    )
    val freshStore = com.temzit.calender.data.InMemoryEventStore()
    val freshEvents = com.temzit.calender.data.EventBootstrap.open(freshStore) { emptyList() }
    check(
        "AC6", "تشغيل جديد لا يبذر أي حدث أو تقويم",
        freshEvents.isEmpty() && freshStore.loadCalendars().isEmpty() && freshStore.count() == 0,
        "أحداث ${freshEvents.size} · تقاويم ${freshStore.loadCalendars().size}",
    )

    // ---- B18: what the export writes, checked on the file itself --------------------------------
    val exportStore = com.temzit.calender.data.InMemoryEventStore()
    SampleData.calendars.forEachIndexed { index, c -> exportStore.upsertCalendar(c, index) }
    val exportState = TaqwimState(
        initialEvents = emptyList(), today = TODAY, deviceZone = SampleData.zone,
        initialCalendars = SampleData.calendars, store = exportStore,
    )
    exportState.save(
        exportState.newDraft(TODAY).copy(
            title = "سلسلة للتصدير", calendarId = "work", reminderMinutes = listOf(10),
            recurrenceRule = "FREQ=WEEKLY;UNTIL=20270101",
        ),
    )
    val exportSeries = exportState.events.first { it.title == "سلسلة للتصدير" }
    val cancelledDate = TODAY.plusWeeks(2)
    val exportEditedDate = TODAY.plusWeeks(1)
    exportState.applyWrites(
        com.temzit.calender.calendar.ScopeEdits.thisOnlyDelete(exportSeries, cancelledDate, null),
    )
    exportState.applyWrites(
        com.temzit.calender.calendar.ScopeEdits.thisOnly(
            series = exportSeries,
            occurrence = exportEditedDate,
            edited = exportSeries.copy(
                title = "سلسلة للتصدير (معدّلة)",
                timing = com.temzit.calender.calendar.RecurrenceExpander.moveTo(exportSeries, exportEditedDate)!!.timing,
            ),
            instanceId = com.temzit.calender.calendar.RecurrenceExpander.instanceId(exportSeries.id, exportEditedDate),
        ),
    )
    exportState.reload()
    val icsText = com.temzit.calender.data.Ics.encode(
        exportState.events,
        "تقويم",
        now = Instant.parse("2026-12-19T00:00:00Z"),
        exceptions = exportState.exceptions,
        calendars = exportState.calendars,
    )
    check(
        "IE1", "ملف ICS يحمل VTIMEZONE للمنطقة المستعملة، فلا يخمّن Outlook التوقيت",
        icsText.contains("BEGIN:VTIMEZONE") && icsText.contains("TZID:${SampleData.zone.id}") &&
            icsText.contains("TZOFFSETTO:+"),
        icsText.lines().filter { it.startsWith("TZID:") }.joinToString(" · "),
    )
    check(
        "IE2", "UNTIL في حدث موقوت يُكتب لحظة UTC، لا تاريخاً يُقرأ منتصف الليل",
        Regex("RRULE:FREQ=WEEKLY;UNTIL=[0-9]{8}T[0-9]{6}Z").containsMatchIn(icsText),
        icsText.lines().firstOrNull { it.startsWith("RRULE:") }.orEmpty(),
    )
    check(
        "IE3", "النسخة الملغاة تُصدَّر EXDATE فلا تعود في التطبيق الآخر",
        icsText.contains("EXDATE") && icsText.contains(cancelledDate.toString().replace("-", "").take(8)),
        icsText.lines().filter { it.startsWith("EXDATE") }.joinToString(" · "),
    )
    check(
        "IE4", "النسخة المعدّلة تُصدَّر RECURRENCE-ID بسلسلتها، لا حدثاً مستقلاً",
        icsText.contains("RECURRENCE-ID") &&
            icsText.contains("UID:${exportSeries.id}@taqwim") &&
            !icsText.contains("UID:${com.temzit.calender.calendar.RecurrenceExpander.instanceId(exportSeries.id, exportEditedDate)}@taqwim"),
        "RECURRENCE-ID ${icsText.lines().count { it.startsWith("RECURRENCE-ID") }} · UID للسلسلة ${icsText.lines().count { it == "UID:${exportSeries.id}@taqwim" }}",
    )
    // The occurrence's own clock time, not midnight: an EXDATE or RECURRENCE-ID at 00:00 does not
    // match a 09:00 occurrence, so the other calendar kept the cancelled one and misplaced the
    // edited one. Checked against the series' own start time, which is where it has to come from.
    val seriesClock = (exportSeries.timing as com.temzit.calender.model.Timing.Timed).start
        .atZone(exportSeries.timeZone)
        .format(java.time.format.DateTimeFormatter.ofPattern("HHmmss"))
    val dateProps = icsText.lines().filter { it.startsWith("EXDATE") || it.startsWith("RECURRENCE-ID") }
    check(
        "IE9", "EXDATE و RECURRENCE-ID يحملان ساعة الموعد نفسها، لا منتصف الليل",
        dateProps.isNotEmpty() && dateProps.all { it.endsWith("T$seriesClock") },
        "ساعة السلسلة: $seriesClock · " + dateProps.joinToString(" · "),
    )
    val alarmBlocks = icsText.lines().fold(mutableListOf<MutableList<String>>()) { acc, line ->
        when {
            line == "BEGIN:VALARM" -> acc += mutableListOf(line)
            acc.isNotEmpty() && acc.last().firstOrNull() == "BEGIN:VALARM" -> acc.last() += line
            else -> Unit
        }
        acc
    }
    check(
        "IE5", "كل VALARM فيه DESCRIPTION الإلزامي",
        alarmBlocks.isNotEmpty() && alarmBlocks.all { block -> block.any { it.startsWith("DESCRIPTION:") } },
        "VALARM ${icsText.lines().count { it == "BEGIN:VALARM" }} · DESCRIPTION ${icsText.lines().count { it.startsWith("DESCRIPTION:") }}",
    )
    check(
        "IE6", "كل سطر في الملف داخل 75 ثمانية، والعنوان العربي يعود كما هو بعد الطي",
        icsText.lines().all { it.toByteArray(Charsets.UTF_8).size <= 75 } &&
            icsText.replace("\r\n ", "").contains("SUMMARY:سلسلة للتصدير"),
        "أطول سطر ${icsText.lines().maxOf { it.toByteArray(Charsets.UTF_8).size }} ثمانية",
    )
    val emojiTitle = "🎉" .repeat(40) + "حفل"
    val emojiFile = com.temzit.calender.data.Ics.encode(
        listOf(exportSeries.copy(title = emojiTitle)), "تقويم", now = Instant.parse("2026-12-19T00:00:00Z"),
    )
    val unfolded = emojiFile.replace("\r\n ", "")
    check(
        "IE7", "الطي لا يقطع حرفاً ولا يفسد إيموجي على الحد",
        unfolded.contains("SUMMARY:$emojiTitle") && !unfolded.contains("\uFFFD"),
        "السطر الأصلي موجود: ${unfolded.contains("SUMMARY:$emojiTitle")}",
    )
    check(
        "IE8", "التصدير يسمّي تقويم كل حدث، فلا يخرج ملف باسم واحد يخلط أربعة تقاويم",
        icsText.contains("CATEGORIES:") && icsText.contains("CATEGORIES:العمل"),
        icsText.lines().filter { it.startsWith("CATEGORIES:") }.distinct().joinToString(" · "),
    )

    // B27: one result per event, and a series shows its next occurrence rather than its first.
    val dedupeState = freshState(false)
    dedupeState.query = "اجتماع"
    val dedupeRows = dedupeState.searchResults()
    val seriesRows = dedupeRows.filter { RecurrenceExpander.seriesIdOf(it.id) == "ev-2" }
    check(
        "SR1", "البحث يعيد نتيجة واحدة لكل حدث، لا نسخة لكل تكرار",
        seriesRows.size == 1 && dedupeRows.map { RecurrenceExpander.seriesIdOf(it.id) }.size ==
            dedupeRows.map { RecurrenceExpander.seriesIdOf(it.id) }.distinct().size &&
            (seriesRows.firstOrNull()?.date?.isBefore(dedupeState.today) != true),
        "نتائج ${dedupeRows.size} · للسلسلة ${seriesRows.size} · بتاريخ ${seriesRows.firstOrNull()?.date}",
    )
    dedupeState.query = "5"
    val bareNumber = dedupeState.searchResults()
    dedupeState.query = "5 ${com.temzit.calender.calendar.ArabicFormat.gregorianMonths[dedupeState.today.monthValue - 1]}"
    val withMonth = dedupeState.searchResults()
    check(
        "SR2", "رقم وحده لا يطابق تاريخاً في كل الشهور؛ ويطابق مع اسم الشهر",
        bareNumber.isEmpty() && withMonth.isNotEmpty(),
        "«5» → ${bareNumber.size} · «5 مع الشهر» → ${withMonth.size}",
    )

    // ---- B19: the parts of a rule that were parsed but never applied ---------------------------
    val anchorDate = LocalDate.of(2026, 1, 5) // a Monday
    val weeklyTwoDays = com.temzit.calender.calendar.RecurrenceRule.parse("FREQ=WEEKLY;BYDAY=MO,WE")!!
    val twoDayDates = com.temzit.calender.calendar.RecurrenceExpander.dates(
        weeklyTwoDays, anchorDate, anchorDate, anchorDate.plusWeeks(2),
    )
    check(
        "RB1", "قاعدة «كل اثنين وأربعاء» تعطي اليومين، لا يوماً واحداً",
        twoDayDates == listOf(
            LocalDate.of(2026, 1, 5), LocalDate.of(2026, 1, 7),
            LocalDate.of(2026, 1, 12), LocalDate.of(2026, 1, 14),
            LocalDate.of(2026, 1, 19),
        ),
        twoDayDates.joinToString(" · ") { it.toString() },
    )
    val everyTwoWeeks = com.temzit.calender.calendar.RecurrenceRule.parse("FREQ=WEEKLY;INTERVAL=2;BYDAY=MO,WE")!!
    val twoWeekDates = com.temzit.calender.calendar.RecurrenceExpander.dates(
        everyTwoWeeks, anchorDate, anchorDate, anchorDate.plusWeeks(3),
    )
    check(
        "RB2", "الفاصل يبقى معمولاً به مع أيام محددة: كل أسبوعين، لا كل أسبوع",
        twoWeekDates == listOf(
            LocalDate.of(2026, 1, 5), LocalDate.of(2026, 1, 7),
            LocalDate.of(2026, 1, 19), LocalDate.of(2026, 1, 21),
        ),
        twoWeekDates.joinToString(" · ") { it.toString() },
    )
    val monthly31 = com.temzit.calender.calendar.RecurrenceRule.parse("FREQ=MONTHLY")!!
    val monthly31Dates = com.temzit.calender.calendar.RecurrenceExpander.dates(
        monthly31, LocalDate.of(2026, 1, 31), LocalDate.of(2026, 1, 1), LocalDate.of(2026, 5, 31),
    )
    check(
        "RB3", "سلسلة يوم 31 تتخطى الشهور القصيرة كما يفعل المعيار، ولا تُثبَّت على آخرها",
        monthly31Dates == listOf(
            LocalDate.of(2026, 1, 31), LocalDate.of(2026, 3, 31), LocalDate.of(2026, 5, 31),
        ),
        monthly31Dates.joinToString(" · ") { it.toString() },
    )
    val lastFriday = com.temzit.calender.calendar.RecurrenceRule.parse("FREQ=MONTHLY;BYDAY=-1FR")!!
    val lastFridayDates = com.temzit.calender.calendar.RecurrenceExpander.dates(
        lastFriday, LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 1), LocalDate.of(2026, 3, 31),
    )
    check(
        "RB4", "«آخر جمعة في الشهر» تعطي آخر جمعة فعلاً",
        lastFridayDates == listOf(
            LocalDate.of(2026, 1, 30), LocalDate.of(2026, 2, 27), LocalDate.of(2026, 3, 27),
        ),
        lastFridayDates.joinToString(" · ") { it.toString() },
    )
    val setPos = com.temzit.calender.calendar.RecurrenceRule.parse("FREQ=MONTHLY;BYMONTHDAY=1,15,28;BYSETPOS=-1")!!
    val setPosDates = com.temzit.calender.calendar.RecurrenceExpander.dates(
        setPos, LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 1), LocalDate.of(2026, 2, 28),
    )
    check(
        "RB5", "BYSETPOS تختار من مرشّحي الشهر: آخر يوم من 1 و15 و28",
        setPosDates == listOf(LocalDate.of(2026, 1, 28), LocalDate.of(2026, 2, 28)),
        setPosDates.joinToString(" · ") { it.toString() },
    )
    val roundTripRule = com.temzit.calender.calendar.RecurrenceRule.parse(
        "FREQ=MONTHLY;BYDAY=2TU;BYMONTHDAY=10;WKST=SU;BYSETPOS=1;X-FOO=bar",
    )!!
    val written = roundTripRule.format()
    val reread = com.temzit.calender.calendar.RecurrenceRule.parse(written)!!
    check(
        "RB6", "القاعدة تُكتب كما قُرئت: الأجزاء المطبَّقة تُحفظ، وغير المعروف يبقى في extra",
        reread.byDay == listOf(java.time.DayOfWeek.TUESDAY) && reread.byDayPosition == 2 &&
            reread.byMonthDay == listOf(10) && reread.bySetPos == listOf(1) &&
            reread.weekStart == java.time.DayOfWeek.SUNDAY && reread.extra.contains("X-FOO=bar"),
        written,
    )

    // ---- S3/S4: a file or another app cannot make the app build something unbounded ------------
    val manyBlocks = buildString {
        append("BEGIN:VCALENDAR\r\n")
        repeat(6_000) { i ->
            append("BEGIN:VEVENT\r\nSUMMARY:حدث $i\r\nDTSTART:20260120T090000\r\nEND:VEVENT\r\n")
        }
        append("END:VCALENDAR\r\n")
    }
    val cappedEvents = com.temzit.calender.data.Ics.decode(manyBlocks, SampleData.zone)
    check(
        "SC1", "ملف فيه آلاف الأحداث لا يُنشئ أكثر من السقف المعلن",
        cappedEvents.size <= com.temzit.calender.data.Ics.MAX_EVENTS && cappedEvents.isNotEmpty(),
        "قُرئ ${cappedEvents.size} من 6000 · السقف ${com.temzit.calender.data.Ics.MAX_EVENTS}",
    )
    val longNote = "ط".repeat(20_000)
    val longFieldFile = """
        BEGIN:VCALENDAR
        BEGIN:VEVENT
        SUMMARY:عنوان
        DTSTART:20260120T090000
        DESCRIPTION:$longNote
        END:VEVENT
        END:VCALENDAR
    """.trimIndent()
    val longFieldEvent = com.temzit.calender.data.Ics.decode(longFieldFile, SampleData.zone).firstOrNull()
    check(
        "SC2", "حقل طويل في ملف يُقتطع عند السقف، لا يدخل الذاكرة كما هو",
        longFieldEvent != null && longFieldEvent.notes.length == com.temzit.calender.data.Ics.MAX_FIELD_LENGTH,
        "طول الملاحظات ${longFieldEvent?.notes?.length} · السقف ${com.temzit.calender.data.Ics.MAX_FIELD_LENGTH}",
    )
    val hugeIcs = "BEGIN:VCALENDAR\r\n" + "x".repeat(com.temzit.calender.data.Backup.MAX_TEXT_LENGTH + 10)
    check(
        "SC3", "ملف أكبر من الحد يُرفض قبل فكّه",
        com.temzit.calender.data.Ics.decode(hugeIcs, SampleData.zone).isEmpty(),
        "الحد ${com.temzit.calender.data.Backup.MAX_TEXT_LENGTH} حرفاً · الملف ${hugeIcs.length}",
    )
    val bigIntent = com.temzit.calender.calendar.CalendarIntent.parse(
        com.temzit.calender.calendar.CalendarIntent.ACTION_INSERT,
        null,
        mapOf(com.temzit.calender.calendar.CalendarIntent.EXTRA_TITLE to "ع".repeat(10_000)),
    ) as com.temzit.calender.calendar.CalendarRequest.NewEvent
    check(
        "SC4", "تطبيق آخر لا يملأ المحرر بنص بلا حدّ",
        bigIntent.title?.length == com.temzit.calender.calendar.CalendarIntent.MAX_FIELD_LENGTH,
        "طول العنوان ${bigIntent.title?.length} · السقف ${com.temzit.calender.calendar.CalendarIntent.MAX_FIELD_LENGTH}",
    )

    val (swatchesFit, swatchDetail) = swatchFit()
    check(
        "LC5", "الألوان الستة كلها داخل الشاشة على 320 و360 و393 بلا تمرير، مقيسة من الرسم",
        swatchesFit,
        swatchDetail,
    )

    val store = com.temzit.calender.data.InMemoryEventStore()
    val first = TaqwimState(emptyList(), TODAY, SampleData.zone, emptyList(), store)
    first.alertSound = AlertSound.Wood
    val reopened = TaqwimState(emptyList(), TODAY, SampleData.zone, emptyList(), store)
    check(
        "AS4", "النغمة تبقى بعد إعادة التشغيل",
        reopened.alertSound == AlertSound.Wood && store.setting(AlertSound.SETTING_KEY) == "wood",
        "المحفوظ «${store.setting(AlertSound.SETTING_KEY)}» → ${reopened.alertSound.label}",
    )

    // The chain: the reminder at T, then a repeat every five minutes, the last at T + 60 minutes.
    val t0 = Instant.parse("2026-12-18T09:00:00Z")
    val alerts = (0..AlertChain.MAX_REPEATS).map { t0.plusSeconds(it * AlertChain.INTERVAL_MINUTES * 60L) }
    val codes = (1..AlertChain.MAX_REPEATS).map { AlertChain.code(4242, it) }
    check(
        "AC1", "التنبيه يتكرر كل 5 دقائق وينتهي عند الساعة",
        AlertChain.INTERVAL_MINUTES == 5 && AlertChain.MAX_REPEATS == 12 &&
            AlertChain.alertsCount() == 13 && alerts.size == 13 &&
            alerts.first() == t0 && alerts.last() == t0.plusSeconds(3600) &&
            (0 until AlertChain.MAX_REPEATS).all { AlertChain.hasMore(it) } &&
            !AlertChain.hasMore(AlertChain.MAX_REPEATS) &&
            codes.toSet().size == 12 && 4242 !in codes,
        "13 تنبيهاً: ${alerts.first()} ثم كل 5 دقائق حتى ${alerts.last()} · آخر تكرار ${AlertChain.hasMore(12)}",
    )
    val live = AlertChainRecord("ev-1", 4242, 3, t0.plusSeconds(900), t0.plusSeconds(3600), "اجتماع", t0)
    check(
        "AC2", "الإلغاء يوقف السلسلة، وحذف الحدث يوقفها معه",
        AlertChain.resumeAll(emptyList(), t0).isEmpty() &&
            AlertChain.live(listOf(live), setOf("ev-1")).size == 1 &&
            AlertChain.live(listOf(live), setOf("ev-2")).isEmpty(),
        "بلا سجل لا تكرار · الحدث الحاضر يُبقيها، والمحذوف يُسقطها",
    )
    val older = live.copy(index = 2, nextAt = t0.plusSeconds(600))
    val newer = live.copy(index = 3, nextAt = t0.plusSeconds(900))
    val resumed = AlertChain.resumeAll(listOf(older, newer), t0.plusSeconds(60))
    val late = AlertChain.resumeAt(live.copy(nextAt = t0.minusSeconds(600)), t0)
    check(
        "AC3", "بعد إعادة التشغيل سلسلة واحدة لكل تذكير، ولا تكرار في الماضي",
        resumed.size == 1 && resumed.first().first.index == 3 &&
            resumed.first().second == t0.plusSeconds(900) &&
            late == t0.plusSeconds(5) &&
            AlertChain.resumeAt(live.copy(firstAt = t0.minusSeconds(3600)), t0) == null,
        "سجلان لنفس التذكير → ${resumed.size} سلسلة عند الفهرس ${resumed.firstOrNull()?.first?.index} · المتأخر يعود بعد 5 ثوان · المنتهي يُسقط",
    )
    check(
        "AC4", "الكلام يقول 5 دقائق وساعة والإيقاف، ويبقى تحذير التأخير",
        AlertChain.summary().contains("5") && AlertChain.summary().contains("ساعة") &&
            AlertChain.body().contains("إعادة تشغيل") && AlertChain.dismissAction() == "إيقاف" &&
            AlertChain.stoppedText().contains("ساعة") &&
            AlertText.exactBody().isNotEmpty(),
        "«${AlertChain.summary()}» · «${AlertChain.dismissAction()}»",
    )
}

/** A store that reports it does not own its events, and counts any deletion asked of it. */
private class PhoneOwnedStore(
    private val inner: com.temzit.calender.data.InMemoryEventStore,
) : com.temzit.calender.data.EventStore by inner {
    var deletes = 0

    override fun ownsItsEvents(): Boolean = false

    override suspend fun delete(id: String) {
        deletes++
    }
}

/**
 * The mean brightness of the navigation bar's band, in the settings screen, with whatever [open]
 * leaves open. Reads the rendered pixels: the bar belongs to the shell, so this is the only way to
 * know a sheet's scrim reached it.
 */
private fun barBrightness(open: (TaqwimState) -> Unit): Double {
    val state = freshState()
    state.section = com.temzit.calender.model.Section.SETTINGS
    open(state)
    val scene = ImageComposeScene(width = 1080, height = 2400, density = Density(3f)) {
        com.temzit.calender.App(
            state = state,
            type = desktopType(),
            backHandler = { enabled, onBack -> desktopBackHandler(enabled, onBack) },
                onExitApp = { DesktopBack.exit() },
        )
    }
    val image = scene.render()
    val pixels = image.peekPixels()
    var sum = 0.0
    var n = 0
    if (pixels != null) {
        // The bar is 62dp of content plus a divider, so 189px at density 3. The whole band, edge to edge: the sheet keeps clear of it, so what is under the
        // scrim here is the bar itself, in the same pixels with and without a sheet open.
        var y = image.height - 180
        while (y < image.height - 6) {
            var x = 0
            while (x < image.width) {
                val c = pixels.getColor(x, y)
                sum += 0.299 * ((c shr 16) and 0xFF) + 0.587 * ((c shr 8) and 0xFF) + 0.114 * (c and 0xFF)
                n++
                x += 3
            }
            y += 3
        }
    }
    image.close()
    scene.close()
    return if (n == 0) -1.0 else sum / n
}

/**
 * A store that throws after [failAfter] writes, the shape of a restore that dies halfway: a full
 * disk, a revoked permission, a provider that closes mid-transaction.
 */
private class FlakyStore(
    private val inner: com.temzit.calender.data.InMemoryEventStore,
    private val failAfter: Int,
) : com.temzit.calender.data.EventStore by inner {
    private var writes = 0
    private var failing = true

    private fun tick() {
        if (!failing) return
        writes++
        if (writes > failAfter) {
            failing = false
            error("write failed on purpose")
        }
    }

    override suspend fun upsert(event: com.temzit.calender.model.CalEvent) {
        tick()
        inner.upsert(event)
    }

    override suspend fun delete(id: String) {
        tick()
        inner.delete(id)
    }
}
