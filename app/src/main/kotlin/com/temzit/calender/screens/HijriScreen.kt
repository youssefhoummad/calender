package com.temzit.calender.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.temzit.calender.calendar.ArabicFormat
import com.temzit.calender.calendar.HijriCalc
import com.temzit.calender.calendar.HijriMethod
import com.temzit.calender.components.CalCard
import com.temzit.calender.components.CalSegmented
import com.temzit.calender.components.CalTopBar
import com.temzit.calender.model.Route
import com.temzit.calender.state.TaqwimState
import com.temzit.calender.theme.CalTheme
import com.temzit.calender.theme.Dims
import java.time.LocalDate
import java.time.YearMonth

/**
 * The Hijri settings: which arithmetic the app uses, the adjustment on top of it, and a preview of
 * what both do to real days before she commits to either.
 *
 * The preview is the point of the screen. A conversion method is an abstraction until it is a date
 * she recognises, so the card shows today, the first of the next Hijri month and the next first of
 * Ramadan, computed with whatever is selected above.
 */
@Composable
fun HijriScreen(state: TaqwimState) {
    val colors = CalTheme.colors
    Column(Modifier.fillMaxSize()) {
        CalTopBar(title = "التاريخ الهجري", onBack = { state.route = Route.Home })
        LazyColumn(contentPadding = PaddingValues(bottom = Dims.xxl)) {
            item {
                CalCard(Modifier.fillMaxWidth().padding(horizontal = Dims.screenPadding, vertical = Dims.xs)) {
                    Column(Modifier.padding(Dims.l)) {
                        Text("اليوم", style = CalTheme.type.label, color = colors.textSecondary)
                        Spacer(Modifier.height(Dims.xs))
                        Text(
                            ArabicFormat.hijriFull(state.today),
                            style = CalTheme.type.monthTitle,
                            color = colors.textPrimary,
                        )
                        Text(
                            ArabicFormat.n(state.today.dayOfMonth) + " " +
                                ArabicFormat.gregorianMonth(YearMonth.from(state.today)),
                            style = CalTheme.type.body,
                            color = colors.textSecondary,
                        )
                    }
                }
            }
            item {
                CalCard(Modifier.fillMaxWidth().padding(horizontal = Dims.screenPadding, vertical = Dims.xs)) {
                    Column(Modifier.padding(Dims.l)) {
                        Text("طريقة التحويل", style = CalTheme.type.label, color = colors.textSecondary)
                        Spacer(Modifier.height(Dims.s))
                        CalSegmented(
                            options = HijriMethod.entries.map { it.label },
                            selectedIndex = HijriMethod.entries.indexOf(state.hijriMethod),
                            onSelect = { state.hijriMethod = HijriMethod.entries[it] },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(Dims.xs))
                        Text(
                            "أم القرى تتبع جدول الأشهر المنشور، والحساب الفلكي دورة ثابتة من ثلاثين سنة. " +
                                "قد يختلفان بيوم أو يومين في آخر الشهر، ولهذا الإزاحة تحتهما.",
                            style = CalTheme.type.caption,
                            color = colors.textSecondary,
                        )
                    }
                }
            }
            item {
                val offsets = listOf(-2, -1, 0, 1, 2)
                CalCard(Modifier.fillMaxWidth().padding(horizontal = Dims.screenPadding, vertical = Dims.xs)) {
                    Column(Modifier.padding(Dims.l)) {
                        Text("الإزاحة", style = CalTheme.type.label, color = colors.textSecondary)
                        Spacer(Modifier.height(Dims.s))
                        CalSegmented(
                            options = offsets.map {
                                val label = when {
                                    it == 0 -> ArabicFormat.n(0)
                                    it > 0 -> "+" + ArabicFormat.n(it)
                                    else -> "−" + ArabicFormat.n(-it)
                                }
                                "\u202A" + label + "\u202C"
                            },
                            selectedIndex = offsets.indexOf(state.hijriOffset).coerceAtLeast(0),
                            onSelect = { state.hijriOffset = offsets[it] },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(Dims.xs))
                        Text(
                            "تقديم أو تأخير كل تاريخ هجري بيوم أو يومين، إن اختلف عمّا هو متبع عندك.",
                            style = CalTheme.type.caption,
                            color = colors.textSecondary,
                        )
                    }
                }
            }
            item {
                CalCard(Modifier.fillMaxWidth().padding(horizontal = Dims.screenPadding, vertical = Dims.xs)) {
                    Column(Modifier.padding(Dims.l)) {
                        Text("معاينة", style = CalTheme.type.label, color = colors.textSecondary)
                        Spacer(Modifier.height(Dims.s))
                        previewDays(state).forEach { day ->
                            val hijri = HijriCalc.of(day, state.hijriMethod, state.hijriOffset)
                            Text(
                                ArabicFormat.n(day.dayOfMonth) + " " +
                                    ArabicFormat.gregorianMonth(YearMonth.from(day)) + "  ←  " +
                                    ArabicFormat.n(hijri.day) + " " +
                                    ArabicFormat.hijriMonths[hijri.month - 1] + " " +
                                    ArabicFormat.n(hijri.year),
                                style = CalTheme.type.body,
                                color = colors.textPrimary,
                            )
                            Spacer(Modifier.height(Dims.xs))
                        }
                    }
                }
            }
        }
    }
}

/** Today, the first of the next Hijri month, and the next first of Ramadan, under her settings. */
private fun previewDays(state: TaqwimState): List<LocalDate> {
    fun hijriOf(day: LocalDate) = HijriCalc.of(day, state.hijriMethod, state.hijriOffset)
    val nextMonthStart = (1..40L).map { state.today.plusDays(it) }.firstOrNull { hijriOf(it).day == 1 }
        ?: state.today.plusDays(30)
    val nextRamadan = (1..400L).map { state.today.plusDays(it) }
        .firstOrNull { hijriOf(it).let { h -> h.month == 9 && h.day == 1 } }
        ?: state.today.plusDays(300)
    return listOf(state.today, nextMonthStart, nextRamadan)
}
