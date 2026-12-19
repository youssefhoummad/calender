package com.temzit.calender.data

import com.temzit.calender.calendar.EventTimeRules
import com.temzit.calender.model.CalEvent
import com.temzit.calender.model.CalendarAccount
import com.temzit.calender.model.Timing
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Seed content so the three screens are real screens with real data.
 * The four calendar colours are the only hues outside the owner's palette; the UI chrome
 * itself never uses them.
 */
object SampleData {

    val zone: ZoneId = ZoneId.of("Africa/Casablanca")

    /** The instant every seeded row was created with. Part of the marker, never a guess. */
    val seededAt: Instant = Instant.parse("2026-12-17T09:00:00Z")

    val calendars = listOf(
        CalendarAccount("work", "العمل", 0xFFFF3B30),
        CalendarAccount("personal", "شخصي", 0xFF34C759),
        CalendarAccount("family", "عائلة", 0xFFFF9500),
        CalendarAccount("study", "دراسة", 0xFF0A84FF),
    )

    fun events(today: LocalDate, zone: ZoneId = SampleData.zone): List<CalEvent> {
        val now = seededAt

        fun timed(
            id: String, title: String, date: LocalDate, sh: Int, sm: Int, eh: Int, em: Int,
            calendar: String, location: String = "", notes: String = "",
            reminders: List<Int> = emptyList(), color: Long? = null, rule: String? = null,
        ): CalEvent {
            val cal = calendars.first { it.id == calendar }
            return CalEvent(
                id = id,
                title = title,
                timing = Timing.Timed(
                    start = EventTimeRules.at(zone, date, sh, sm),
                    end = EventTimeRules.at(zone, date, eh, em),
                ),
                timeZone = zone,
                calendarId = calendar,
                location = location,
                colorArgb = color ?: cal.colorArgb,
                recurrenceRule = rule,
                reminderMinutes = reminders,
                notes = notes,
                createdAt = now,
                updatedAt = now,
            )
        }

        fun allDay(
            id: String, title: String, date: LocalDate, days: Int = 1,
            calendar: String, location: String = "", notes: String = "", color: Long? = null,
        ): CalEvent {
            val cal = calendars.first { it.id == calendar }
            return CalEvent(
                id = id,
                title = title,
                timing = Timing.AllDay(date, date.plusDays(days.toLong())),
                timeZone = zone,
                calendarId = calendar,
                location = location,
                colorArgb = color ?: cal.colorArgb,
                notes = notes,
                createdAt = now,
                updatedAt = now,
            )
        }

        val d = { day: Int -> LocalDate.of(today.year, today.monthValue, day) }

        return listOf(
            allDay(
                "ev-1", "رحلة إلى الصويرة", today, 1, "personal",
                location = "الصويرة",
                notes = "الانطلاق من المنزل على الساعة السابعة صباحاً.",
            ),
            timed(
                "ev-2", "اجتماع فريق التصميم", today, 9, 30, 10, 30, "work",
                location = "مكتب المراكش، الطابق الثالث",
                notes = "مراجعة الشاشات الثلاث قبل التسليم، وإغلاق ملاحظات المراجعة الأولى.",
                reminders = listOf(10),
                rule = "FREQ=WEEKLY",
            ),
            timed(
                "ev-3", "غداء مع سارة", today, 13, 0, 14, 0, "personal",
                location = "مقهى النخيل، المدينة القديمة",
                reminders = listOf(30),
            ),
            timed(
                "ev-4", "مراجعة تصميم التطبيق", today, 17, 0, 18, 0, "work",
                location = "عن بعد",
                reminders = listOf(10, 60),
            ),
            timed("ev-5", "موعد طبيب الأسنان", d(20), 10, 0, 10, 45, "personal", location = "عيادة الأمل"),
            timed("ev-6", "عشاء العائلة", d(24), 20, 0, 22, 0, "family", location = "بيت الوالدة", reminders = listOf(60)),
            timed("ev-7", "حفل رأس السنة", d(31), 21, 0, 23, 30, "family", location = "دار الضيافة"),
            timed("ev-8", "ورشة الخط العربي", d(5), 16, 0, 18, 0, "study", location = "مركز الفنون", notes = "أحضر القلم والورق."),
            timed("ev-9", "اختبار القرآن", d(12), 8, 30, 10, 0, "study", location = "المسجد الكبير"),
            allDay("ev-10", "بداية الدراسة", today.plusMonths(1).withDayOfMonth(4), 1, "study"),
        )
    }
}
