package com.temzit.calender.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Colour tokens.
 *
 * background, surface, textPrimary, accent, textSecondary and divider are the owner's six
 * palette entries. surfaceSunken, accentSoft, accentPressed and onAccent are derived.
 */
data class CalColors(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceSunken: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val divider: Color,
    val accent: Color,
    val onAccent: Color,
    val accentSoft: Color,
    val accentPressed: Color,
)

/** The owner's palette, exactly as she sent it. */
val LightPalette = CalColors(
    isDark = false,
    background = Color(0xFFF7F7F9),
    surface = Color(0xFFFFFFFF),
    surfaceSunken = Color(0xFFEDEDF1),
    textPrimary = Color(0xFF1C1C1E),
    textSecondary = Color(0xFF8E8E93),
    divider = Color(0xFFE5E5EA),
    accent = Color(0xFFFF3B30),
    onAccent = Color(0xFFFFFFFF),
    accentSoft = Color(0x14FF3B30),
    accentPressed = Color(0xFFE03127),
)

/**
 * Dark scheme derived from the same six entries: the palette's roles are swapped and
 * stepped, never invented. See README for the mapping table.
 */
val DarkPalette = CalColors(
    isDark = true,
    background = Color(0xFF0B0B0D),
    surface = Color(0xFF1C1C1E),
    surfaceSunken = Color(0xFF141416),
    textPrimary = Color(0xFFF7F7F9),
    textSecondary = Color(0xFF8E8E93),
    divider = Color(0xFF2C2C2E),
    accent = Color(0xFFFF453A),
    onAccent = Color(0xFFFFFFFF),
    accentSoft = Color(0x24FF453A),
    accentPressed = Color(0xFFD93A30),
)

/**
 * Type scale. One Arabic family throughout: Noto Sans Arabic in three weights.
 *
 * There used to be a second display face (Noto Kufi) for the app title, the screen titles and
 * the month name. She asked for the «تقويم» title to use the same font as the rest of the app,
 * and the document says one primary font per language (p15), so the Kufi face is gone rather
 * than kept for two strings.
 */
class CalType(
    val bodyFamily: FontFamily,
    val mediumFamily: FontFamily,
    val semiboldFamily: FontFamily,
)
{

    // Every lineHeight is at least 1.6x its fontSize: Noto Sans Arabic's ascent plus
    // descender is about 1.6em, and a tighter line box clips Arabic glyphs.
    val appTitle = TextStyle(fontFamily = semiboldFamily, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, lineHeight = 29.sp)
    val screenTitle = TextStyle(fontFamily = semiboldFamily, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, lineHeight = 30.sp)
    val monthTitle = TextStyle(fontFamily = semiboldFamily, fontSize = 23.sp, fontWeight = FontWeight.SemiBold, lineHeight = 37.sp)
    val titleL = TextStyle(fontFamily = semiboldFamily, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, lineHeight = 27.sp)
    val titleM = TextStyle(fontFamily = mediumFamily, fontSize = 15.sp, fontWeight = FontWeight.Medium, lineHeight = 24.sp)
    val body = TextStyle(fontFamily = bodyFamily, fontSize = 14.sp, fontWeight = FontWeight.Normal, lineHeight = 23.sp)
    val bodySmall = TextStyle(fontFamily = bodyFamily, fontSize = 13.sp, fontWeight = FontWeight.Normal, lineHeight = 22.sp)
    val label = TextStyle(fontFamily = mediumFamily, fontSize = 12.sp, fontWeight = FontWeight.Medium, lineHeight = 20.sp, letterSpacing = 0.2.sp)
    val caption = TextStyle(fontFamily = bodyFamily, fontSize = 11.sp, fontWeight = FontWeight.Normal, lineHeight = 18.sp)
    val dayNumber = TextStyle(fontFamily = mediumFamily, fontSize = 14.sp, fontWeight = FontWeight.Medium, lineHeight = 22.sp)
    val hijriDay = TextStyle(fontFamily = bodyFamily, fontSize = 10.sp, fontWeight = FontWeight.Normal, lineHeight = 16.sp)
    val button = TextStyle(fontFamily = semiboldFamily, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, lineHeight = 24.sp)
    val time = TextStyle(
        fontFamily = mediumFamily,
        fontSize = 12.5.sp,
        fontWeight = FontWeight.Medium,
        lineHeight = 20.sp,
        fontFeatureSettings = "tnum",
    )
}

val LocalCalColors = staticCompositionLocalOf { LightPalette }

/**
 * Whether the Hijri line is drawn. Her request: one switch in settings, and every surface that
 * shows the Hijri date follows it — month cells, day headers, the details screen, the form, the
 * agenda headers and the month title's Hijri range.
 */
val LocalShowHijri = androidx.compose.runtime.compositionLocalOf { true }

/** Week numbers in the month grid. Off by default: Apple hides them too. */
val LocalShowWeekNumbers = androidx.compose.runtime.compositionLocalOf { false }
val LocalCalType = staticCompositionLocalOf<CalType> { error("CalType is not provided") }

object CalTheme {
    val colors: CalColors
        @Composable get() = LocalCalColors.current
    val type: CalType
        @Composable get() = LocalCalType.current
}

@Composable
fun CalTheme(
    colors: CalColors = LightPalette,
    type: CalType,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalCalColors provides colors, LocalCalType provides type, content = content)
}

/** Spacing and radii. One scale, used by every component. */
object Dims {
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val l = 16.dp
    val xl = 20.dp
    val xxl = 24.dp
    val screenPadding = 16.dp
    val cardRadius = 18.dp
    val fieldRadius = 14.dp
    val pillRadius = 999.dp
    val cellSize = 40.dp
    val topBarHeight = 56.dp

    /** Minimum touch area for an icon or pill action, from the document (p15 2.5). */
    val touchTarget = 48.dp
}
