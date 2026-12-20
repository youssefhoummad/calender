package com.temzit.calender.theme

import androidx.compose.ui.graphics.Color
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import com.temzit.calender.strings.StrKeys
import com.temzit.calender.strings.str

/**
 * The accent presets.
 *
 * The document's settings table (§3.9) asks for «اللون: الأحمر الافتراضي، خيارات تخصيص». She chose
 * presets only, so each preset carries its own accent for the light and the dark palette, and the
 * soft and pressed variants are derived from it instead of being one hex reused everywhere.
 *
 * Two rules decide what may ship, and the checks read exactly these functions:
 *
 * 1. Text on the accent (the selected day's number, the «+» button, the «الآن» pill) keeps at
 *    least the contrast the default red already gives it. White is preferred, because that is the
 *    approved look; a preset whose white fails the bar falls back to ink, and a preset that fails
 *    both ways is not in this list.
 * 2. The accent drawn as text on a surface (the selected chip's label) keeps at least the
 *    contrast the default red gives it.
 */
data class AccentShades(
    val accent: Color,
    val soft: Color,
    val pressed: Color,
    val onAccent: Color,
)

data class Accent(
    val key: String,
    val label: String,
    val light: AccentShades,
    val dark: AccentShades,
) {
    fun shades(dark: Boolean): AccentShades = if (dark) this.dark else this.light
}

object Accents {

    /** The stored key, as the settings table keeps it. */
    const val SETTING_KEY = "accentColor"

    /** The ink a preset falls back to when white on its accent cannot be read. */
    val Ink: Color = Color(0xFF111113)

    val Paper: Color = Color(0xFFFFFFFF)

    /** WCAG relative luminance. */
    fun luminance(color: Color): Double {
        fun channel(value: Float): Double {
            val s = value.toDouble()
            return if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(color.red) + 0.7152 * channel(color.green) + 0.0722 * channel(color.blue)
    }

    /** WCAG contrast ratio, 1.0 to 21.0. */
    fun contrast(a: Color, b: Color): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    /**
     * The bar a preset has to clear: the contrast the default red already gives the same pair of
     * colours in the same mode. Not a made-up number — it is measured from the shipped palette.
     */
    fun onAccentBar(dark: Boolean): Double =
        contrast(Paper, if (dark) DarkPalette.accent else LightPalette.accent)

    fun accentOnSurfaceBar(dark: Boolean): Double {
        val palette = if (dark) DarkPalette else LightPalette
        return contrast(palette.accent, palette.surface)
    }

    private fun shades(accent: Color, dark: Boolean): AccentShades {
        val bar = onAccentBar(dark)
        val onAccent = when {
            contrast(Paper, accent) >= bar -> Paper
            contrast(Ink, accent) >= bar -> Ink
            // Kept for completeness: no preset in the list reaches this branch, and the check
            // fails if one ever does.
            else -> Paper
        }
        return AccentShades(
            accent = accent,
            // Same alphas the shipped palette uses: 8% on light, 14% on dark.
            soft = accent.copy(alpha = if (dark) 0.14f else 0.08f),
            pressed = Color(
                red = accent.red * if (dark) 0.84f else 0.88f,
                green = accent.green * if (dark) 0.84f else 0.88f,
                blue = accent.blue * if (dark) 0.84f else 0.88f,
                alpha = 1f,
            ),
            onAccent = onAccent,
        )
    }

    private fun preset(key: String, label: String, light: Color, dark: Color): Accent =
        Accent(key, label, shades(light, false), shades(dark, true))

    /** The default first: it is the colour she already approved, unchanged. */
    val Red = Accent(
        key = "red",
        label = str(StrKeys.accent_06),
        light = AccentShades(
            accent = LightPalette.accent,
            soft = LightPalette.accentSoft,
            pressed = LightPalette.accentPressed,
            onAccent = LightPalette.onAccent,
        ),
        dark = AccentShades(
            accent = DarkPalette.accent,
            soft = DarkPalette.accentSoft,
            pressed = DarkPalette.accentPressed,
            onAccent = DarkPalette.onAccent,
        ),
    )

    // The dark blues and purples are lighter than the usual platform values: on the dark surface a
    // dim accent reads worse than the default red, which the bar in LC3 does not allow.
    val Blue = preset("blue", str(StrKeys.accent_05), Color(0xFF007AFF), Color(0xFF3399FF))
    val Green = preset("green", str(StrKeys.accent_04), Color(0xFF248A3D), Color(0xFF30D158))
    val Orange = preset("orange", str(StrKeys.accent_03), Color(0xFFC2410C), Color(0xFFFF9F0A))
    val Purple = preset("purple", str(StrKeys.accent_02), Color(0xFF8944AB), Color(0xFFC77DFF))
    val Teal = preset("teal", str(StrKeys.accent_01), Color(0xFF0E7490), Color(0xFF40C8E0))

    /** The order she sees: the default, then the rest. */
    val all: List<Accent> = listOf(Red, Blue, Green, Orange, Purple, Teal)

    fun fromKey(key: String?): Accent = all.firstOrNull { it.key == key } ?: Red

    /** The palette a screen reads: the owner's palette with this preset's accent in place. */
    fun palette(accent: Accent, dark: Boolean): CalColors {
        val base = if (dark) DarkPalette else LightPalette
        val shades = accent.shades(dark)
        return base.copy(
            accent = shades.accent,
            accentSoft = shades.soft,
            accentPressed = shades.pressed,
            onAccent = shades.onAccent,
        )
    }
}
