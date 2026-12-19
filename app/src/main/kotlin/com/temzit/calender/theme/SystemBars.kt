package com.temzit.calender.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * The two system bars, painted by the app rather than left to the window.
 *
 * She saw both bars black. They are black because nothing drew them: Android 15 (targetSdk 35)
 * forces edge-to-edge and ignores the window's `statusBarColor` / `navigationBarColor`, so the
 * colour behind the bars is whatever the app paints there, and the app painted nothing.
 *
 * The rule is hers: the status bar takes the calendar's own background, and the navigation bar
 * takes the bottom bar's colour, so the bar and the control above it read as one surface. The
 * icons follow the colour they sit on, not the theme name: dark ink on a light bar, light ink on a
 * dark one, and the checks measure the contrast instead of trusting the choice.
 */
object SystemBars {

    /** The top band: the calendar's own background, light or dark. */
    fun statusBarColor(colors: CalColors): Color = colors.background

    /** The bottom band: the same surface the bottom bar draws, so the two do not meet as a seam. */
    fun navigationBarColor(colors: CalColors): Color = colors.surface

    /** The ink of the system icons on a bar of [barColor]: dark ink on a light bar. */
    fun useDarkIcons(barColor: Color): Boolean = relativeLuminance(barColor) > 0.4f

    /** The ink itself, from the palette role rather than a colour written twice. */
    fun iconColor(colors: CalColors): Color = colors.textPrimary

    /**
     * WCAG relative luminance, 0 black to 1 white. The threshold above sits between the two
     * backgrounds the app actually ships (0.94 light, 0.004 dark), so it cannot land on the wrong
     * side of either.
     */
    fun relativeLuminance(color: Color): Float {
        fun channel(v: Float): Float =
            if (v <= 0.03928f) v / 12.92f else ((v + 0.055f) / 1.055f).pow(2.4f)
        return 0.2126f * channel(color.red) + 0.7152f * channel(color.green) + 0.0722f * channel(color.blue)
    }

    /** WCAG contrast ratio between two opaque colours, 1:1 to 21:1. */
    fun contrastRatio(a: Color, b: Color): Float {
        val la = relativeLuminance(a)
        val lb = relativeLuminance(b)
        val lighter = max(la, lb)
        val darker = min(la, lb)
        return (lighter + 0.05f) / (darker + 0.05f)
    }

    /** The lowest contrast the system icons are allowed to have against their bar. */
    const val ICON_CONTRAST_BAR = 4.5f
}

/**
 * The window, banded: a status band on top, the app's own content, and a navigation band at the
 * bottom. The heights are the platform's own insets on a phone, and explicit values in the render
 * harness, which has no system bars to measure.
 */
@Composable
fun SystemBarsFrame(
    colors: CalColors,
    statusBarHeight: Dp,
    navigationBarHeight: Dp,
    content: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxSize().background(SystemBars.statusBarColor(colors))) {
        Spacer(
            Modifier
                .fillMaxWidth()
                .height(statusBarHeight)
                .background(SystemBars.statusBarColor(colors)),
        )
        Box(Modifier.weight(1f).fillMaxWidth()) { content() }
        Spacer(
            Modifier
                .fillMaxWidth()
                .height(navigationBarHeight)
                .background(SystemBars.navigationBarColor(colors)),
        )
    }
}

/** The band heights the render harness draws when it has no real insets to measure. */
val HarnessStatusBarHeight: Dp = 24.dp
val HarnessNavigationBarHeight: Dp = 48.dp
