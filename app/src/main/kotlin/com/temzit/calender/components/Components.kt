package com.temzit.calender.components

import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.temzit.calender.calendar.ArabicFormat
import com.temzit.calender.model.Section
import com.temzit.calender.theme.CalTheme
import com.temzit.calender.theme.Dims
import com.temzit.calender.theme.Layout
import java.time.LocalDate
import com.temzit.calender.strings.StrKeys
import com.temzit.calender.strings.str

// ---------------------------------------------------------------- primitives

@Composable
fun CalIconButton(
    icon: CalIcon,
    onClick: () -> Unit,
    /** What a screen reader says. An icon button has no text, so this is its only name. */
    label: String,
    modifier: Modifier = Modifier,
    tint: Color = CalTheme.colors.textPrimary,
    background: Color = Color.Transparent,
    size: Dp = 40.dp,
    iconSize: Dp = 20.dp,
) {
    // The drawn circle is [size]; the thing the finger has to hit is never smaller than the
    // 48dp the design document asks for (p15 2.5).
    Box(
        modifier = modifier
            .sizeIn(minWidth = Dims.touchTarget, minHeight = Dims.touchTarget)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier.size(size).background(background, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            CalIconView(icon = icon, contentDescription = label, tint = tint, size = iconSize)
        }
    }
}

/**
 * A screen held to a reading measure.
 *
 * The document's rule (§4.2) is that the content width is not one fixed value on every device:
 * on a phone this is the whole width, and on a tablet the content stops at 600dp and sits in the
 * middle instead of running a form field or a line of text across 800dp. Screens that are lists,
 * forms or prose go through here; the calendar grid and the hour grid do not, because they are
 * grids and their width is their point.
 */
@Composable
fun CalReadable(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val width = Layout.readableWidthDp(maxWidth.value).dp
        Box(Modifier.fillMaxHeight().width(width).align(Alignment.TopCenter)) {
            content()
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CalCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    color: Color = CalTheme.colors.surface,
    border: BorderStroke? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val clickModifier = when {
        onClick != null && onLongClick != null -> Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)
        onClick != null -> Modifier.clickable(onClick = onClick)
        else -> Modifier
    }
    Surface(
        modifier = modifier.then(clickModifier),
        shape = RoundedCornerShape(Dims.cardRadius),
        color = color,
        border = border,
    ) {
        Column(content = content)
    }
}

@Composable
fun CalDivider(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(CalTheme.colors.divider))
}


// ---------------------------------------------------------------- top bar

@Composable
fun CalTopBar(
    title: String,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(Dims.topBarHeight)
            .padding(start = Dims.s, end = Dims.l),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            // In RTL this button sits at the right edge, which is where a back control belongs.
            CalIconButton(icon = CalIcon.Back, onClick = onBack, label = str(StrKeys.comp_01))
            Spacer(Modifier.width(Dims.xs))
        }
        Text(
            text = title,
            style = CalTheme.type.screenTitle,
            color = CalTheme.colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.weight(1f))
        actions()
    }
}

// ---------------------------------------------------------------- buttons

enum class CalButtonStyle { Primary, Secondary, Ghost, Danger }

@Composable
fun CalButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: CalButtonStyle = CalButtonStyle.Primary,
    enabled: Boolean = true,
    icon: CalIcon? = null,
) {
    val colors = CalTheme.colors
    val background = when (style) {
        CalButtonStyle.Primary -> if (enabled) colors.accent else colors.divider
        CalButtonStyle.Secondary -> colors.surface
        CalButtonStyle.Ghost -> Color.Transparent
        CalButtonStyle.Danger -> colors.accentSoft
    }
    val contentColor = when (style) {
        // Disabled primary: onAccent is white, which on the divider fill reads at about
        // 1.2:1 and looks like a rendering fault. The secondary grey keeps the label legible
        // while the fill still says "not now".
        CalButtonStyle.Primary -> if (enabled) colors.onAccent else colors.textSecondary
        CalButtonStyle.Secondary -> colors.textPrimary
        CalButtonStyle.Ghost -> colors.accent
        CalButtonStyle.Danger -> colors.accent
    }
    val border = when (style) {
        CalButtonStyle.Secondary -> BorderStroke(1.dp, colors.divider)
        else -> null
    }
    Surface(
        modifier = modifier.height(48.dp).then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier),
        shape = RoundedCornerShape(Dims.fieldRadius),
        color = background,
        border = border,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = Dims.l),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                CalIconView(icon = icon, contentDescription = null, tint = contentColor, size = 18.dp)
                Spacer(Modifier.width(Dims.s))
            }
            Text(text, style = CalTheme.type.button, color = contentColor, maxLines = 1)
        }
    }
}

// ---------------------------------------------------------------- chips + segmented

@Composable
fun CalChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    dotColor: Color? = null,
    modifier: Modifier = Modifier,
) {
    val colors = CalTheme.colors
    Surface(
        modifier = modifier.height(32.dp).clickable(onClick = onClick),
        shape = RoundedCornerShape(Dims.pillRadius),
        color = if (selected) colors.accentSoft else colors.surface,
        border = BorderStroke(1.dp, if (selected) colors.accent else colors.divider),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = Dims.m),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (dotColor != null) {
                Box(Modifier.size(7.dp).background(dotColor, CircleShape))
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text = text,
                style = CalTheme.type.label,
                color = if (selected) colors.accent else colors.textSecondary,
                maxLines = 1,
            )
        }
    }
}

/**
 * The accent presets as dot-only swatches: six circles in one row, all visible at once.
 *
 * Chips with names put two of the six past the edge of a 360dp phone and left them behind a
 * scroll. A colour is a circle before it is a word, so the row is six 40dp targets spread across
 * the width — at 320dp that is 240dp of dots in 256dp of room, and the row never scrolls. The
 * selected one carries a ring of its own accent around a filled dot, which is how selection reads
 * on the chips; the chosen colour's name is written under the row by the caller.
 */
@Composable
fun AccentSwatches(
    selected: String,
    dark: Boolean,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = CalTheme.colors
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        com.temzit.calender.theme.Accents.all.forEach { preset ->
            val accent = preset.shades(dark).accent
            val isSelected = preset.key == selected
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .then(
                        if (isSelected) Modifier.border(2.dp, accent, CircleShape) else Modifier,
                    )
                    .clickable { onSelect(preset.key) },
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(if (isSelected) 28.dp else 32.dp).clip(CircleShape).background(accent))
            }
        }
    }
}

/**
 * A row of chips: one line, scrolled sideways, never wrapped.
 *
 * Chips wrap when they are laid out in a flow, and then the row's height depends on how many
 * chips there are and how wide the screen is: the fifth tone dropped to a line of its own under
 * the other four, and the row grew a second line on a 393dp phone. The search screen's calendar
 * chips and the import screen's destination chips already solved this with one scrolling row, so
 * every chip row goes through here now. [Layout.chipRowWidthDp] holds the arithmetic the checks
 * read.
 */
@Composable
fun CalChipRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(Dims.s),
        content = content,
    )
}

@Composable
fun CalSegmented(options: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val colors = CalTheme.colors
    // The track wraps its own labels and sits at the leading edge (the right, in Arabic): a
    // full-width grey bar behind three short words reads as an empty control. Callers still pass
    // fillMaxWidth, so the track is placed inside that width rather than stretched by it.
    Box(modifier, contentAlignment = Alignment.CenterStart) {
    Surface(
        modifier = Modifier.height(34.dp),
        shape = RoundedCornerShape(10.dp),
        color = colors.surfaceSunken,
    ) {
        Row(Modifier.padding(3.dp), verticalAlignment = Alignment.CenterVertically) {
            options.forEachIndexed { index, label ->
                val selected = index == selectedIndex
                Box(
                    modifier = Modifier
                        .height(28.dp)
                        .background(if (selected) colors.surface else Color.Transparent, RoundedCornerShape(8.dp))
                        .clickable { onSelect(index) }
                        .padding(horizontal = Dims.m),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        style = CalTheme.type.label,
                        color = if (selected) colors.textPrimary else colors.textSecondary,
                        maxLines = 1,
                    )
                }
            }
        }
    }
    }
}

// ---------------------------------------------------------------- field

@Composable
fun CalField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    singleLine: Boolean = true,
    minLines: Int = 1,
    leading: (@Composable () -> Unit)? = null,
    // The search field is a pill: rounded at both ends, and a little shorter than the form
    // fields, because it carries one line and no label.
    pill: Boolean = false,
    compact: Boolean = false,
    // The search field asks for focus from the screen, once per entry into the tab.
    focusRequester: androidx.compose.ui.focus.FocusRequester? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = CalTheme.colors
    Column(modifier) {
        Text(label, style = CalTheme.type.label, color = colors.textSecondary)
        Spacer(Modifier.height(6.dp))
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = if (pill) RoundedCornerShape(percent = 50) else RoundedCornerShape(Dims.fieldRadius),
            color = colors.surfaceSunken,
            border = BorderStroke(1.dp, colors.divider),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(
                    horizontal = Dims.m,
                    vertical = when {
                        !singleLine -> 12.dp
                        compact -> 9.dp
                        else -> 14.dp
                    },
                ),
                verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top,
            ) {
                if (leading != null) {
                    leading()
                    Spacer(Modifier.width(Dims.s))
                }
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) {
                        Text(text = placeholder, style = CalTheme.type.body, color = colors.textSecondary)
                    }
                    BasicTextField(
                        value = value,
                        onValueChange = onValueChange,
                        // An explicit height, and no decoration box: a field sized only by its
                        // font metrics clips Arabic glyphs, whose ascenders run past the line box.
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(if (singleLine) 30.dp else (28 * minLines).dp)
                            .then(
                                if (focusRequester != null) {
                                    Modifier.focusRequester(focusRequester)
                                } else {
                                    Modifier
                                },
                            ),
                        textStyle = CalTheme.type.body.copy(color = colors.textPrimary),
                        singleLine = singleLine,
                        minLines = minLines,
                        cursorBrush = SolidColor(colors.accent),
                    )
                }
                if (trailing != null) {
                    Spacer(Modifier.width(Dims.s))
                    trailing()
                }
            }
        }
    }
}

// ---------------------------------------------------------------- list row

@Composable
fun CalRowItem(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    icon: CalIcon? = null,
    valueColor: Color = CalTheme.colors.textPrimary,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = CalTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            CalIconView(icon = icon, contentDescription = null, tint = colors.textSecondary, size = 18.dp)
            Spacer(Modifier.width(Dims.m))
        }
        Text(label, style = CalTheme.type.bodySmall, color = colors.textSecondary)
        Spacer(Modifier.weight(1f))
        if (trailing != null) trailing() else {
            Text(
                text = value,
                style = CalTheme.type.titleM,
                color = valueColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Start,
            )
        }
        if (onClick != null) {
            Spacer(Modifier.width(Dims.s))
            CalIconView(icon = CalIcon.Forward, contentDescription = null, tint = colors.textSecondary, size = 16.dp)
        }
    }
}

// ---------------------------------------------------------------- dual date

/**
 * The one dual-calendar widget. Gregorian first, Hijri directly under it, same styles and
 * same order in every place a date appears.
 */
@Composable
fun CalDualDate(
    date: LocalDate,
    modifier: Modifier = Modifier,
    primaryStyle: TextStyle = CalTheme.type.titleM,
    primaryColor: Color = CalTheme.colors.textPrimary,
    secondaryStyle: TextStyle = CalTheme.type.caption,
    secondaryColor: Color = CalTheme.colors.textSecondary,
    align: TextAlign = TextAlign.Start,
    withYear: Boolean = true,
) {
    val showHijri = com.temzit.calender.theme.LocalShowHijri.current
    Column(modifier) {
        Text(
            text = ArabicFormat.gregorianFull(date),
            style = primaryStyle,
            color = primaryColor,
            textAlign = align,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (showHijri) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = ArabicFormat.hijriFull(date, withYear),
                style = secondaryStyle,
                color = secondaryColor,
                textAlign = align,
                maxLines = 1,
            )
        }
    }
}

// ---------------------------------------------------------------- menus

@Composable
fun CalMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    items: List<Pair<String, () -> Unit>>,
) {
    val colors = CalTheme.colors
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        shape = RoundedCornerShape(Dims.fieldRadius),
    ) {
        items.forEach { (label, action) ->
            DropdownMenuItem(
                text = { Text(label, style = CalTheme.type.titleM, color = colors.textPrimary) },
                onClick = {
                    onDismiss()
                    action()
                },
            )
        }
    }
}

// ---------------------------------------------------------------- snackbar

@Composable
fun CalSnackbar(
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val colors = CalTheme.colors
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(Dims.fieldRadius),
        color = colors.textPrimary,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = Dims.l, vertical = Dims.m),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = message,
                style = CalTheme.type.bodySmall,
                color = colors.background,
                modifier = Modifier.weight(1f),
                maxLines = 2,
            )
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.width(Dims.m))
                Text(
                    text = actionLabel,
                    style = CalTheme.type.label.copy(fontWeight = FontWeight.SemiBold, fontSize = 13.sp),
                    color = colors.accent,
                    modifier = Modifier.clickable(onClick = onAction),
                )
            }
        }
    }
}

// ---------------------------------------------------------------- bottom bar

/** The bar's content height, and its total with the divider above it. */
val CalBottomBarContentHeight = 62.dp
val CalBottomBarHeight = 63.dp

@Composable
fun CalBottomBar(current: Section, onSelect: (Section) -> Unit) {
    val colors = CalTheme.colors
    Column(Modifier.fillMaxWidth().background(colors.surface)) {
        CalDivider()
        Row(
            modifier = Modifier.fillMaxWidth().height(CalBottomBarContentHeight),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BottomItem(str(StrKeys.create_14), CalIcon.Calendar, current == Section.CALENDAR, Modifier.weight(1f)) { onSelect(Section.CALENDAR) }
            BottomItem(str(StrKeys.search_09), CalIcon.Search, current == Section.SEARCH, Modifier.weight(1f)) { onSelect(Section.SEARCH) }
            BottomItem(str(StrKeys.other_80), CalIcon.Agenda, current == Section.AGENDA, Modifier.weight(1f)) { onSelect(Section.AGENDA) }
            BottomItem(str(StrKeys.other_73), CalIcon.Settings, current == Section.SETTINGS, Modifier.weight(1f)) { onSelect(Section.SETTINGS) }
        }
    }
}

@Composable
private fun BottomItem(
    label: String,
    icon: CalIcon,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = CalTheme.colors
    Column(
        modifier = modifier.clickable(onClick = onClick).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CalIconView(icon = icon, contentDescription = null, tint = if (selected) colors.accent else colors.textSecondary, size = 22.dp)
        Spacer(Modifier.height(3.dp))
        Text(
            text = label,
            style = CalTheme.type.caption.copy(fontSize = 10.sp),
            color = if (selected) colors.accent else colors.textSecondary,
            maxLines = 1,
        )
    }
}

// ---------------------------------------------------------------- empty state

@Composable
fun CalEmptyState(title: String, hint: String? = null, modifier: Modifier = Modifier) {
    val colors = CalTheme.colors
    Column(
        modifier = modifier.fillMaxWidth().padding(vertical = Dims.xxl),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = CalTheme.type.body, color = colors.textSecondary, textAlign = TextAlign.Center)
        if (hint != null) {
            Spacer(Modifier.height(Dims.xs))
            Text(hint, style = CalTheme.type.caption, color = colors.textSecondary, textAlign = TextAlign.Center)
        }
    }
}
