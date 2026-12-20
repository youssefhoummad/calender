package com.temzit.calender.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import com.temzit.calender.components.CalChip
import com.temzit.calender.components.CalChipRow
import com.temzit.calender.components.CalEmptyState
import com.temzit.calender.components.CalEventCard
import com.temzit.calender.components.CalField
import com.temzit.calender.components.CalIcon
import com.temzit.calender.components.CalIconView
import com.temzit.calender.components.CalTopBar
import com.temzit.calender.model.SearchLayout
import com.temzit.calender.state.TaqwimState
import com.temzit.calender.theme.CalTheme
import com.temzit.calender.theme.Dims
import com.temzit.calender.strings.StrKeys
import com.temzit.calender.strings.str

/**
 * Search, in one of three layouts. [SearchLayout.Current] is what ships; the other two are the
 * proposals she has been shown, drawn from this same screen with the same content so the only
 * thing that differs between the renders is the layout.
 *
 * The keyboard: focus is requested when [TaqwimState.searchEntry] changes, which happens once per
 * entry into the tab and never on a plain recomposition. Coming back from a result therefore does
 * not pull the keyboard up over what she was reading, and the field does not fight the chips for
 * focus.
 */
@Composable
fun SearchScreen(state: TaqwimState) = SearchScreen(state, state.searchLayout)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(state: TaqwimState, layout: SearchLayout) {
    val colors = CalTheme.colors
    val results = state.searchResults()
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    LaunchedEffect(state.searchEntry) {
        if (state.searchEntry > 0) {
            focusRequester.requestFocus()
            keyboard?.show()
        }
    }

    Column(Modifier.fillMaxSize()) {
        when (layout) {
            SearchLayout.Current -> {
                CalTopBar(title = str(StrKeys.search_09))
                Column(Modifier.padding(horizontal = Dims.screenPadding)) {
                    CalField(
                        label = str(StrKeys.search_15),
                        value = state.query,
                        onValueChange = { state.query = it },
                        placeholder = str(StrKeys.search_14),
                        focusRequester = focusRequester,
                        trailing = {
                            if (state.query.isNotEmpty()) {
                                CalIconView(CalIcon.Close, contentDescription = null, tint = colors.textSecondary, size = 16.dp)
                            }
                        },
                    )
                    Spacer(Modifier.height(Dims.s))
                    SearchChips(state)
                    Spacer(Modifier.height(Dims.m))
                    if (state.query.isBlank()) {
                        CalEmptyState(str(StrKeys.search_13), str(StrKeys.search_12))
                    } else {
                        SearchCount(results.size)
                    }
                }
            }

            // Proposal A: the field is the header. No title above it and no label inside it, so
            // the word "search" is said once. What she can search with is named in the hint, and
            // the calendars sit under the field because they narrow a query rather than start one.
            SearchLayout.FieldFirst -> {
                Spacer(Modifier.height(Dims.s))
                Column(Modifier.padding(horizontal = Dims.screenPadding)) {
                    CalField(
                        label = "",
                        value = state.query,
                        onValueChange = { state.query = it },
                        placeholder = str(StrKeys.search_11),
                        focusRequester = focusRequester,
                        pill = true,
                        compact = true,
                        leading = {
                            CalIconView(CalIcon.Search, contentDescription = null, tint = colors.accent, size = 18.dp)
                        },
                        trailing = {
                            if (state.query.isNotEmpty()) {
                                CalIconView(CalIcon.Close, contentDescription = null, tint = colors.textSecondary, size = 16.dp)
                            }
                        },
                    )
                    Spacer(Modifier.height(Dims.m))
                    SearchChips(state)
                    Spacer(Modifier.height(Dims.m))
                    if (state.query.isBlank()) {
                        Text(
                            str(StrKeys.search_10),
                            style = CalTheme.type.caption,
                            color = colors.textSecondary,
                        )
                    } else {
                        SearchCount(results.size)
                    }
                }
            }

            // Proposal B: search as a scoped task. The calendars come first, because in this
            // layout she says where to look and then what to look for; the field sits in a card
            // under them, and one line states the whole scope instead of a hint that has fallen
            // behind. Examples stand in for an empty screen, so the wider scope is shown, not
            // described.
            SearchLayout.Scoped -> {
                CalTopBar(title = str(StrKeys.search_09))
                Column(Modifier.padding(horizontal = Dims.screenPadding)) {
                    SearchChips(state)
                    Spacer(Modifier.height(Dims.s))
                    CalField(
                        label = "",
                        value = state.query,
                        onValueChange = { state.query = it },
                        placeholder = str(StrKeys.search_08),
                        focusRequester = focusRequester,
                        pill = true,
                        compact = true,
                        leading = {
                            CalIconView(CalIcon.Search, contentDescription = null, tint = colors.accent, size = 18.dp)
                        },
                        trailing = {
                            if (state.query.isNotEmpty()) {
                                CalIconView(CalIcon.Close, contentDescription = null, tint = colors.textSecondary, size = 16.dp)
                            }
                        },
                    )
                    Spacer(Modifier.height(Dims.xs))
                    Text(
                        str(StrKeys.search_07),
                        style = CalTheme.type.caption,
                        color = colors.textSecondary,
                    )
                    Spacer(Modifier.height(Dims.m))
                    if (state.query.isBlank()) {
                        Text(str(StrKeys.search_06), style = CalTheme.type.label, color = colors.textSecondary)
                        Spacer(Modifier.height(Dims.xs))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(Dims.s),
                            verticalArrangement = Arrangement.spacedBy(Dims.s),
                        ) {
                            listOf(str(StrKeys.search_05), str(StrKeys.search_04), str(StrKeys.search_03)).forEach { example ->
                                CalChip(
                                    text = example,
                                    selected = false,
                                    onClick = { state.query = example },
                                )
                            }
                        }
                    } else {
                        SearchCount(results.size)
                    }
                }
            }
        }
        LazyColumn(contentPadding = PaddingValues(top = Dims.s, bottom = Dims.xxl)) {
            items(results, key = { it.id }) { event ->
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

/**
 * The calendars as scope: «كل التقاويم» first, then one chip per calendar, in a single row that
 * scrolls sideways. Wrapping put the fifth calendar on a line of its own and moved the field
 * every time the set changed size; one row keeps the screen's shape fixed.
 */
@Composable
private fun SearchChips(state: TaqwimState) {
    CalChipRow {
        CalChip(
            text = str(StrKeys.search_02),
            selected = state.searchCalendarId == null,
            onClick = { state.searchCalendarId = null },
        )
        state.calendars.forEach { calendar ->
            CalChip(
                text = calendar.name,
                selected = state.searchCalendarId == calendar.id,
                onClick = {
                    state.searchCalendarId =
                        if (state.searchCalendarId == calendar.id) null else calendar.id
                },
                dotColor = Color(calendar.colorArgb),
            )
        }
    }
}

@Composable
private fun SearchCount(count: Int) {
    Text(
        text = if (count == 0) str(StrKeys.search_01) else eventCountLabel(count),
        style = CalTheme.type.label,
        color = CalTheme.colors.textSecondary,
    )
}
