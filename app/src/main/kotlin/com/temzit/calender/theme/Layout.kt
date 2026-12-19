package com.temzit.calender.theme

import kotlin.math.max
import kotlin.math.min

/**
 * How much room a screen has, in one place.
 *
 * Every width decision used to be local: the week's column count read the window width itself
 * and nothing else looked at it at all, so a tablet got the phone layout stretched to 800dp and
 * a phone on its side got a month card taller than the screen. The document asks for a design
 * of its own on the tablet and says the content width must not be one fixed value on every
 * device (§4.2), so the rule now lives here, in plain Kotlin with no Compose types, and the
 * checks read exactly the numbers the screens use.
 */
object Layout {

    /** Below this the screen is a phone: one column, one pane. */
    const val CompactMaxDp = 600f

    /** At or above this the screen has room for a wider reading measure. */
    const val ExpandedMinDp = 840f

    /** A phone on its side: the height, not the width, is what runs out. */
    const val ShortMaxDp = 480f

    /** The month grid's column never grows past this, so its cells stay day-sized. */
    const val MonthGridMaxDp = 420f

    /** The widest a line of text or a form field should run, from the readable-measure rule. */
    const val ReadableMaxDp = 600f

    /** A day cell narrower than this stops reading as a day; wider than the max it is a slab. */
    const val MinCellDp = 44f
    const val MaxCellDp = 72f

    /** The month card's own padding, and the screen's, inside the grid's width. */
    const val ScreenPaddingDp = 16f
    const val CardPaddingDp = 12f

    /** Chrome that is always on screen, so the height budget can be worked out before layout. */
    const val TopBarDp = 56f
    const val BottomBarDp = 62f

    /** The week and day grids' hour rows: shorter on a phone lying on its side. */
    const val HourHeightDp = 52f
    const val ShortHourHeightDp = 40f

    enum class Width { Compact, Medium, Expanded }

    /** The two panes of the month screen, in layout order: the leading one first. */
    enum class Pane { Month, Day }

    fun width(widthDp: Float): Width = when {
        widthDp < CompactMaxDp -> Width.Compact
        widthDp < ExpandedMinDp -> Width.Medium
        else -> Width.Expanded
    }

    fun isShort(heightDp: Float): Boolean = heightDp < ShortMaxDp

    /**
     * One pane below 600dp, two at and above it. The landscape phone clears the same bar as the
     * tablet, which is the point: turning the phone changes how much room there is, not what the
     * screen means, and the day's events stay beside the grid instead of below it.
     */
    fun paneCount(widthDp: Float): Int = if (widthDp >= CompactMaxDp) 2 else 1

    /**
     * The panes in layout order, leading edge first. Compose places the first child at the
     * leading edge, which is the right in Arabic and the left in English, so this list needs no
     * direction of its own; [visualLeftPane] says which one ends up on the left.
     */
    fun panesInLayoutOrder(): List<Pane> = listOf(Pane.Month, Pane.Day)

    fun visualLeftPane(rtl: Boolean): Pane = if (rtl) Pane.Day else Pane.Month

    /** The grid's width: the whole width on a phone, a capped column on anything wider. */
    fun monthGridWidthDp(maxWidthDp: Float): Float =
        if (maxWidthDp < CompactMaxDp) maxWidthDp else min(maxWidthDp, MonthGridMaxDp)

    /** One day cell inside that grid, after the screen's padding and the card's. */
    fun monthCellWidthDp(gridWidthDp: Float): Float =
        (gridWidthDp - 2 * ScreenPaddingDp - 2 * CardPaddingDp) / 7f

    /** A reading measure for text, forms and lists: the width on a phone, 600dp on anything wider. */
    fun readableWidthDp(maxWidthDp: Float): Float = min(maxWidthDp, ReadableMaxDp)


    /** A chip's own padding, the gap between chips, and its height: `CalChip`'s numbers. */
    const val ChipPaddingDp = 24f
    const val ChipGapDp = 8f
    const val ChipHeightDp = 32f

    /**
     * One Arabic character of a chip label at 12sp. An estimate, used only to print a row's
     * approximate width; nothing decides layout from it. The one-line rule comes from the row
     * itself (a `Row` with `horizontalScroll` cannot wrap), not from this number.
     */
    const val ChipCharDp = 10.5f

    fun chipWidthDp(label: String): Float = ChipPaddingDp + ChipCharDp * label.length

    fun chipRowWidthDp(labels: List<String>): Float =
        labels.sumOf { chipWidthDp(it).toDouble() }.toFloat() + ChipGapDp * max(0, labels.size - 1)

    /** The room a chip row has inside the screen's padding and the card's. */
    fun chipRowRoomDp(widthDp: Float, cardPaddingDp: Float = 16f): Float =
        widthDp - 2 * ScreenPaddingDp - 2 * cardPaddingDp

    /**
     * What the scrolling row takes, whatever the width and however many chips: one line. The
     * wrapping row it replaced needed as many lines as the width forced; that is the defect
     * shots 89 and 90 exist to look at, at 320 and 393dp.
     */
    fun chipRowLines(labels: List<String>): Int = if (labels.isEmpty()) 0 else 1

    /** The row's height: one chip, whatever the width and however many chips are in it. */
    fun chipRowHeightDp(labels: List<String>): Float = if (labels.isEmpty()) 0f else ChipHeightDp

    fun hourHeightDp(short: Boolean): Float = if (short) ShortHourHeightDp else HourHeightDp

    /**
     * What is left for content once the top bar and the bottom bar are drawn. On a 360dp-tall
     * phone on its side that is 242dp, which is the number that decided the two-pane landscape:
     * the month card alone is taller than this, so the day list cannot live under it.
     */
    fun contentHeightDp(windowHeightDp: Float): Float = windowHeightDp - TopBarDp - BottomBarDp
}
