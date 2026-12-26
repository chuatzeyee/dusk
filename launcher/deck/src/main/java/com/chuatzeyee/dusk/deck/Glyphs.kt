package com.chuatzeyee.dusk.deck

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The icons this module draws. Each is a few strokes on an 18 unit grid, like the launcher's own. */
internal enum class Glyph {
    Folder, FolderOpen, File, Terminal, Plus, Check, Pause, Bell, Dot, ChevronRight, ChevronDown, Home, Up, Clock,
    Server, Trash, Refresh, Branch, More, Spark, Sort, Eye, Key, Pencil,
}

private class Pen(val scope: DrawScope, val u: Float, val color: Color) {
    val stroke = Stroke(1.5f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)

    fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
        scope.drawLine(color, Offset(x1 * u, y1 * u), Offset(x2 * u, y2 * u), stroke.width, StrokeCap.Round)

    fun poly(vararg points: Float, close: Boolean = false) {
        val path = Path().apply {
            moveTo(points[0] * u, points[1] * u)
            for (i in 2 until points.size step 2) lineTo(points[i] * u, points[i + 1] * u)
            if (close) close()
        }
        scope.drawPath(path, color, style = stroke)
    }

    fun ring(cx: Float, cy: Float, r: Float) = scope.drawCircle(color, r * u, Offset(cx * u, cy * u), style = stroke)
    fun spot(cx: Float, cy: Float, r: Float) = scope.drawCircle(color, r * u, Offset(cx * u, cy * u))
    fun box(x: Float, y: Float, w: Float, h: Float, r: Float) =
        scope.drawRoundRect(color, Offset(x * u, y * u), Size(w * u, h * u), CornerRadius(r * u), style = stroke)

    fun arc(cx: Float, cy: Float, r: Float, start: Float, sweep: Float) =
        scope.drawArc(color, start, sweep, false, Offset((cx - r) * u, (cy - r) * u), Size(2 * r * u, 2 * r * u), style = stroke)
}

/** One line icon in [color], [size] units square. */
@Composable
internal fun Icon(glyph: Glyph, color: Color, modifier: Modifier = Modifier, size: Dp = 18.dp) {
    Canvas(modifier.size(size)) { Pen(this, this.size.width / 18f, color).draw(glyph) }
}

private fun Pen.draw(glyph: Glyph) {
    when (glyph) {
        Glyph.Folder -> poly(2.5f, 4.8f, 7f, 4.8f, 8.6f, 6.6f, 15.5f, 6.6f, 15.5f, 14.2f, 2.5f, 14.2f, close = true)
        Glyph.FolderOpen -> { poly(2.5f, 14.2f, 2.5f, 4.8f, 7f, 4.8f, 8.6f, 6.6f, 14f, 6.6f, 14f, 8.8f); poly(2.5f, 14.2f, 4.6f, 8.8f, 16.4f, 8.8f, 14.3f, 14.2f, close = true) }
        Glyph.File -> { poly(5f, 2.5f, 10.8f, 2.5f, 13.6f, 5.3f, 13.6f, 15.5f, 5f, 15.5f, close = true); poly(10.8f, 2.5f, 10.8f, 5.3f, 13.6f, 5.3f) }
        Glyph.Terminal -> { box(2.5f, 3.5f, 13f, 11f, 1.8f); poly(5.6f, 7f, 8f, 9f, 5.6f, 11f); line(9.6f, 11.2f, 12.4f, 11.2f) }
        Glyph.Plus -> { line(9f, 4f, 9f, 14f); line(4f, 9f, 14f, 9f) }
        Glyph.Check -> poly(4f, 9.6f, 7.6f, 13f, 14f, 5.4f)
        Glyph.Pause -> { line(6.6f, 5f, 6.6f, 13f); line(11.4f, 5f, 11.4f, 13f) }
        Glyph.Bell -> { poly(3.8f, 12.6f, 5.4f, 10.6f, 5.4f, 7.8f, 6.5f, 5.5f, 9f, 4.4f, 11.5f, 5.5f, 12.6f, 7.8f, 12.6f, 10.6f, 14.2f, 12.6f, close = true); line(7.8f, 15f, 10.2f, 15f) }
        Glyph.Dot -> spot(9f, 9f, 3f)
        Glyph.ChevronRight -> poly(7f, 4.5f, 11.5f, 9f, 7f, 13.5f)
        Glyph.ChevronDown -> poly(4.5f, 7f, 9f, 11.5f, 13.5f, 7f)
        Glyph.Home -> { poly(2.8f, 9.2f, 9f, 3.4f, 15.2f, 9.2f); poly(4.8f, 8.2f, 4.8f, 14.6f, 13.2f, 14.6f, 13.2f, 8.2f) }
        Glyph.Up -> { line(9f, 14.5f, 9f, 4f); poly(5f, 8f, 9f, 4f, 13f, 8f) }
        Glyph.Clock -> { ring(9f, 9f, 6.2f); poly(9f, 5.6f, 9f, 9f, 11.4f, 10.4f) }
        Glyph.Server -> { box(3f, 3.4f, 12f, 4.8f, 1.4f); box(3f, 9.8f, 12f, 4.8f, 1.4f); spot(5.6f, 5.8f, 0.8f); spot(5.6f, 12.2f, 0.8f) }
        Glyph.Trash -> { line(3.6f, 5.2f, 14.4f, 5.2f); poly(7f, 5.2f, 7f, 3.2f, 11f, 3.2f, 11f, 5.2f); poly(5f, 5.2f, 5.8f, 15f, 12.2f, 15f, 13f, 5.2f) }
        Glyph.Refresh -> { arc(9f, 9f, 5.6f, -50f, 290f); poly(11.2f, 3.2f, 13.6f, 5f, 11f, 6.6f) }
        Glyph.Branch -> { ring(5.5f, 4.6f, 1.6f); ring(5.5f, 13.4f, 1.6f); ring(12.5f, 6.6f, 1.6f); line(5.5f, 6.2f, 5.5f, 11.8f); poly(12.5f, 8.2f, 12.5f, 9.6f, 5.5f, 11.4f) }
        Glyph.More -> { spot(4.4f, 9f, 1.3f); spot(9f, 9f, 1.3f); spot(13.6f, 9f, 1.3f) }
        Glyph.Spark -> { line(9f, 3f, 9f, 15f); line(3f, 9f, 15f, 9f); line(4.8f, 4.8f, 13.2f, 13.2f); line(13.2f, 4.8f, 4.8f, 13.2f) }
        Glyph.Sort -> { line(3.5f, 5f, 14.5f, 5f); line(3.5f, 9f, 11.5f, 9f); line(3.5f, 13f, 8.5f, 13f) }
        Glyph.Eye -> { poly(2.4f, 9f, 5.6f, 5.6f, 9f, 4.6f, 12.4f, 5.6f, 15.6f, 9f, 12.4f, 12.4f, 9f, 13.4f, 5.6f, 12.4f, close = true); ring(9f, 9f, 1.9f) }
        Glyph.Key -> { ring(5.8f, 9f, 2.9f); line(8.7f, 9f, 15.6f, 9f); line(12.8f, 9f, 12.8f, 11.8f); line(15.4f, 9f, 15.4f, 11.2f) }
        Glyph.Pencil -> { poly(3.4f, 14.6f, 4.2f, 11.2f, 11.6f, 3.8f, 14.2f, 6.4f, 6.8f, 13.8f, close = true); line(10f, 5.4f, 12.6f, 8f) }
    }
}

/**
 * The mark of a session at work: three dots, one of them lit. [phase] comes from a clock the page
 * owns, so nothing here animates by itself and a still picture of it is just a still picture.
 */
@Composable
internal fun ActivityMark(phase: Int, color: Color, modifier: Modifier = Modifier, size: Dp = 18.dp) {
    Canvas(modifier.size(size)) {
        val u = this.size.width / 18f
        listOf(4.2f, 9f, 13.8f).forEachIndexed { i, x ->
            val lit = i == phase.mod(3)
            drawCircle(color.copy(alpha = if (lit) 1f else 0.35f), (if (lit) 1.9f else 1.5f) * u, Offset(x * u, 9f * u))
        }
    }
}
