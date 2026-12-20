package com.temzit.calender.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.temzit.calender.theme.CalTheme

/**
 * The icon set. Stroke-drawn, one weight, 24x24 design grid.
 *
 * Only arrows are directional and only they mirror in RTL. Clock, search, settings,
 * calendar, bell, repeat, plus and the rest keep their orientation in both directions.
 */
enum class CalIcon(val directional: Boolean) {
    Back(true),
    Forward(true),
    ChevronDown(false),
    ChevronUp(false),
    Plus(false),
    Search(false),
    Clock(false),
    Calendar(false),
    Bell(false),
    Repeat(false),
    Edit(false),
    Trash(false),
    More(false),
    Check(false),
    Settings(false),
    Close(false),
    Today(false),
    Month(false),
    Week(false),
    Agenda(false),
    Location(false),
    Filter(false),
}

@Composable
fun CalIconView(
    icon: CalIcon,
    /**
     * What a screen reader says for this icon, or null when the icon is decoration.
     *
     * There is no default on purpose: an icon that carries meaning is the whole control when it
     * sits alone in a button, and a silent one there is a control nobody using a screen reader
     * can name. Every call site has to answer, so a new control cannot quietly arrive unlabelled.
     */
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = CalTheme.colors.textPrimary,
    size: Dp = 20.dp,
    stroke: Dp = 1.7.dp,
) {
    val direction = LocalLayoutDirection.current
    val described = if (contentDescription == null) modifier
    else modifier.semantics { this.contentDescription = contentDescription }
    Canvas(described.size(size)) {
        val u = this.size.minDimension / 24f
        val mirror = icon.directional && direction == LayoutDirection.Rtl
        withTransform({ if (mirror) scale(-1f, 1f, center) }) {
            drawGlyph(icon, tint, Stroke(width = stroke.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round), u)
        }
    }
}

private fun DrawScope.drawGlyph(icon: CalIcon, tint: Color, st: Stroke, u: Float) {
    fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
        drawLine(tint, Offset(x1 * u, y1 * u), Offset(x2 * u, y2 * u), st.width, StrokeCap.Round)

    fun poly(vararg points: Pair<Float, Float>) {
        val p = Path()
        points.forEachIndexed { i, (x, y) ->
            if (i == 0) p.moveTo(x * u, y * u) else p.lineTo(x * u, y * u)
        }
        drawPath(p, tint, style = st)
    }

    when (icon) {
        CalIcon.Back -> poly(15f to 5f, 8.5f to 12f, 15f to 19f)
        CalIcon.Forward -> poly(9f to 5f, 15.5f to 12f, 9f to 19f)
        CalIcon.ChevronDown -> poly(6.5f to 9.5f, 12f to 15.2f, 17.5f to 9.5f)
        CalIcon.ChevronUp -> poly(6.5f to 14.5f, 12f to 8.8f, 17.5f to 14.5f)
        CalIcon.Plus -> {
            line(12f, 5.5f, 12f, 18.5f)
            line(5.5f, 12f, 18.5f, 12f)
        }
        CalIcon.Search -> {
            drawCircle(tint, radius = 6.3f * u, center = Offset(10.8f * u, 10.8f * u), style = st)
            line(15.5f, 15.5f, 19.6f, 19.6f)
        }
        CalIcon.Clock -> {
            drawCircle(tint, radius = 8.2f * u, center = Offset(12f * u, 12f * u), style = st)
            poly(12f to 7.2f, 12f to 12.3f, 16.1f to 14.3f)
        }
        CalIcon.Calendar -> {
            drawRoundRect(
                tint,
                topLeft = Offset(4f * u, 5.6f * u),
                size = Size(16f * u, 14.6f * u),
                cornerRadius = CornerRadius(3f * u, 3f * u),
                style = st,
            )
            line(4f, 10.3f, 20f, 10.3f)
            line(8.4f, 3.4f, 8.4f, 7.6f)
            line(15.6f, 3.4f, 15.6f, 7.6f)
        }
        CalIcon.Bell -> {
            val p = Path().apply {
                moveTo(12f * u, 4.4f * u)
                cubicTo(9.1f * u, 4.4f * u, 7.5f * u, 6.7f * u, 7.5f * u, 9.8f * u)
                lineTo(7.5f * u, 13.3f * u)
                lineTo(5.9f * u, 16.4f * u)
                lineTo(18.1f * u, 16.4f * u)
                lineTo(16.5f * u, 13.3f * u)
                lineTo(16.5f * u, 9.8f * u)
                cubicTo(16.5f * u, 6.7f * u, 14.9f * u, 4.4f * u, 12f * u, 4.4f * u)
                close()
            }
            drawPath(p, tint, style = st)
            line(10f, 19.2f, 14f, 19.2f)
        }
        CalIcon.Repeat -> {
            line(7f, 9f, 17.2f, 9f)
            poly(14.7f to 6.5f, 17.4f to 9f, 14.7f to 11.5f)
            line(17f, 15f, 6.8f, 15f)
            poly(9.3f to 12.5f, 6.6f to 15f, 9.3f to 17.5f)
        }
        CalIcon.Edit -> {
            poly(4.9f to 19.1f, 5.9f to 15.2f, 15.3f to 5.8f, 18.2f to 8.7f, 8.8f to 18.1f, 4.9f to 19.1f)
            line(13.1f, 8f, 16f, 10.9f)
        }
        CalIcon.Trash -> {
            line(4.6f, 7.2f, 19.4f, 7.2f)
            line(9.4f, 4.4f, 14.6f, 4.4f)
            poly(6.7f to 7.2f, 7.5f to 19.2f, 16.5f to 19.2f, 17.3f to 7.2f)
            line(10.5f, 10.6f, 10.9f, 16.2f)
            line(13.5f, 10.6f, 13.1f, 16.2f)
        }
        CalIcon.More -> {
            listOf(5.6f, 12f, 18.4f).forEach { y ->
                drawCircle(tint, radius = 1.5f * u, center = Offset(12f * u, y * u))
            }
        }
        CalIcon.Check -> poly(5f to 12.6f, 9.8f to 17.4f, 19f to 7.6f)
        CalIcon.Settings -> {
            // A plain cog: eight chunky teeth with straight flanks, a hub clearly wider than the
            // teeth, and a round hole punched out with the even-odd fill rule. The teeth are
            // wide on purpose - narrow ones read as a flower at 22dp, which is what she saw.
            val cx = 12f
            val cy = 12f
            val rRoot = 7.0f
            val rTip = 9.2f
            val holeRadius = 3.4f
            val tipHalf = 10f
            val rootHalf = 14f
            val path = Path().apply {
                fillType = PathFillType.EvenOdd
                for (tooth in 0 until 8) {
                    val base = tooth * 45f
                    val steps = listOf(
                        base - rootHalf to rRoot,
                        base - tipHalf to rTip,
                        base + tipHalf to rTip,
                        base + rootHalf to rRoot,
                    )
                    steps.forEachIndexed { i, (deg, r) ->
                        val a = Math.toRadians(deg.toDouble())
                        val x = (cx + (Math.cos(a) * r).toFloat()) * u
                        val y = (cy + (Math.sin(a) * r).toFloat()) * u
                        if (tooth == 0 && i == 0) moveTo(x, y) else lineTo(x, y)
                    }
                }
                close()
                // Even-odd: the inner circle becomes empty space, so the hub has a hole.
                addOval(
                    androidx.compose.ui.geometry.Rect(
                        offset = Offset((cx - holeRadius) * u, (cy - holeRadius) * u),
                        size = Size(holeRadius * 2 * u, holeRadius * 2 * u),
                    ),
                )
            }
            drawPath(path, tint)
        }
        CalIcon.Close -> {
            line(6.6f, 6.6f, 17.4f, 17.4f)
            line(17.4f, 6.6f, 6.6f, 17.4f)
        }
        CalIcon.Today -> {
            drawRoundRect(
                tint,
                topLeft = Offset(4f * u, 5.6f * u),
                size = Size(16f * u, 14.6f * u),
                cornerRadius = CornerRadius(3f * u, 3f * u),
                style = st,
            )
            line(4f, 10.3f, 20f, 10.3f)
            drawCircle(tint, radius = 2f * u, center = Offset(12f * u, 15.3f * u))
        }
        CalIcon.Month -> {
            val r = CornerRadius(1.1f * u, 1.1f * u)
            for (row in 0 until 3) for (col in 0 until 3) {
                drawRoundRect(
                    tint,
                    topLeft = Offset((5.2f + col * 5f) * u, (5.2f + row * 5f) * u),
                    size = Size(3.4f * u, 3.4f * u),
                    cornerRadius = r,
                )
            }
        }
        CalIcon.Week -> {
            drawRoundRect(
                tint,
                topLeft = Offset(3.6f * u, 6f * u),
                size = Size(16.8f * u, 12f * u),
                cornerRadius = CornerRadius(2.4f * u, 2.4f * u),
                style = st,
            )
            line(9.2f, 6f, 9.2f, 18f)
            line(14.8f, 6f, 14.8f, 18f)
        }
        CalIcon.Agenda -> {
            listOf(7f, 12f, 17f).forEach { y ->
                drawCircle(tint, radius = 1.3f * u, center = Offset(5.4f * u, y * u))
                line(9.2f, y, 19f, y)
            }
        }
        CalIcon.Location -> {
            drawCircle(tint, radius = 3.2f * u, center = Offset(12f * u, 9.4f * u), style = st)
            poly(8.9f to 12.2f, 12f to 20.2f, 15.1f to 12.2f)
        }
        CalIcon.Filter -> {
            line(4.5f, 7f, 19.5f, 7f)
            line(7.5f, 12f, 16.5f, 12f)
            line(10.5f, 17f, 13.5f, 17f)
        }
    }
}
