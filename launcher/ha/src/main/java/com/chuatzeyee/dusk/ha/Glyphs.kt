package com.chuatzeyee.dusk.ha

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

/** The pen every icon is drawn with: an 18 unit grid and one round 1.5 unit stroke, like the launcher's own icons. */
private class Pen(val scope: DrawScope, val color: Color) {
    val u = scope.size.width / 18f
    val stroke = Stroke(1.5f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)

    fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
        scope.drawLine(color, Offset(x1 * u, y1 * u), Offset(x2 * u, y2 * u), stroke.width, StrokeCap.Round)

    fun path(vararg p: Float, close: Boolean = false, fill: Boolean = false) {
        val path = Path().apply {
            moveTo(p[0] * u, p[1] * u)
            for (i in 2 until p.size step 2) lineTo(p[i] * u, p[i + 1] * u)
            if (close || fill) close()
        }
        if (fill) scope.drawPath(path, color) else scope.drawPath(path, color, style = stroke)
    }

    fun ring(cx: Float, cy: Float, r: Float) = scope.drawCircle(color, r * u, Offset(cx * u, cy * u), style = stroke)
    fun dot(cx: Float, cy: Float, r: Float = 0.9f) = scope.drawCircle(color, r * u, Offset(cx * u, cy * u))
    fun box(x: Float, y: Float, w: Float, h: Float, r: Float = 1.4f) =
        scope.drawRoundRect(color, Offset(x * u, y * u), Size(w * u, h * u), CornerRadius(r * u), style = stroke)
    fun arc(x: Float, y: Float, w: Float, h: Float, start: Float, sweep: Float) =
        scope.drawArc(color, start, sweep, false, Offset(x * u, y * u), Size(w * u, h * u), style = stroke)
}

/** One of the module's line icons. */
@Composable
fun Glyph(icon: Icon, color: Color, modifier: Modifier = Modifier, size: Dp = 18.dp) {
    Canvas(modifier.size(size)) { Pen(this, color).draw(icon) }
}

private fun Pen.draw(icon: Icon) {
    when (icon) {
        Icon.BULB -> { arc(4.5f, 2f, 9f, 9f, 150f, 240f); path(6.2f, 9.6f, 7f, 12f, 11f, 12f, 11.8f, 9.6f); line(7.3f, 14.2f, 10.7f, 14.2f); line(8.2f, 16f, 9.8f, 16f) }
        Icon.FAN -> { ring(9f, 9f, 1.3f); arc(8.2f, 2f, 5f, 6f, 180f, 200f); arc(10.2f, 8.2f, 6f, 5f, 270f, 200f); arc(4.8f, 10f, 5f, 6f, 0f, 200f); arc(1.8f, 4.8f, 6f, 5f, 90f, 200f) }
        Icon.THERMOMETER -> { path(7.4f, 10.4f, 7.4f, 3.6f, 10.6f, 3.6f, 10.6f, 10.4f); arc(6f, 9.4f, 6f, 6f, -50f, 280f); dot(9f, 12.4f, 1.2f); line(9f, 6f, 9f, 11.6f) }
        Icon.SNOWFLAKE -> {
            line(9f, 2.5f, 9f, 15.5f); line(3.4f, 5.75f, 14.6f, 12.25f); line(3.4f, 12.25f, 14.6f, 5.75f)
            path(7.4f, 3.6f, 9f, 5f, 10.6f, 3.6f); path(7.4f, 14.4f, 9f, 13f, 10.6f, 14.4f)
        }
        Icon.FLAME -> path(9f, 2.5f, 12.6f, 7.4f, 13.4f, 10.6f, 12f, 14f, 9f, 15.5f, 6f, 14f, 4.6f, 10.6f, 6.4f, 7.6f, 7.6f, 9.4f, close = true)
        Icon.BLIND -> { line(3f, 3.4f, 15f, 3.4f); box(4.2f, 3.4f, 9.6f, 9.6f, 0.6f); line(4.2f, 6.6f, 13.8f, 6.6f); line(4.2f, 9.8f, 13.8f, 9.8f); line(9f, 13f, 9f, 15.2f); dot(9f, 15.6f, 0.8f) }
        Icon.LOCK -> { box(4.2f, 8f, 9.6f, 7.4f, 1.6f); arc(6f, 2.6f, 6f, 7f, 180f, 180f); line(6f, 6.1f, 6f, 8f); line(12f, 6.1f, 12f, 8f); dot(9f, 11.7f, 1f) }
        Icon.LOCK_OPEN -> { box(4.2f, 8f, 9.6f, 7.4f, 1.6f); arc(8.4f, 1.8f, 6f, 7f, 180f, 180f); line(8.4f, 5.3f, 8.4f, 8f); dot(9f, 11.7f, 1f) }
        Icon.PLAY -> path(6f, 3.6f, 6f, 14.4f, 15f, 9f, fill = true)
        Icon.PAUSE -> {
            scope.drawRoundRect(color, Offset(5f * u, 4f * u), Size(2.8f * u, 10f * u), CornerRadius(0.8f * u))
            scope.drawRoundRect(color, Offset(10.2f * u, 4f * u), Size(2.8f * u, 10f * u), CornerRadius(0.8f * u))
        }
        Icon.NEXT -> { path(4f, 4.4f, 4f, 13.6f, 11.4f, 9f, fill = true); line(13.6f, 4.6f, 13.6f, 13.4f) }
        Icon.PREVIOUS -> { path(14f, 4.4f, 14f, 13.6f, 6.6f, 9f, fill = true); line(4.4f, 4.6f, 4.4f, 13.4f) }
        Icon.STOP -> scope.drawRoundRect(color, Offset(5f * u, 5f * u), Size(8f * u, 8f * u), CornerRadius(1.2f * u))
        Icon.SPEAKER -> { box(4.6f, 2.4f, 8.8f, 13.2f, 1.8f); ring(9f, 10.6f, 2.5f); dot(9f, 5.2f, 0.9f) }
        Icon.CAMERA -> { box(2.4f, 5.4f, 9.6f, 7.6f, 1.6f); path(12f, 8f, 15.6f, 6f, 15.6f, 12.4f, 12f, 10.4f); dot(5.2f, 8f, 0.8f) }
        Icon.PLUG -> { line(6.6f, 2.6f, 6.6f, 6f); line(11.4f, 2.6f, 11.4f, 6f); path(4.6f, 6f, 13.4f, 6f, 13.4f, 8.6f, 11f, 11.6f, 7f, 11.6f, 4.6f, 8.6f, close = true); line(9f, 11.6f, 9f, 15.4f) }
        Icon.DOOR -> { box(4.6f, 2.6f, 8.8f, 12.8f, 0.8f); dot(11f, 9.2f, 0.9f); line(3f, 15.4f, 15f, 15.4f) }
        Icon.MOTION -> { dot(10f, 3.6f, 1.4f); path(6.2f, 8.4f, 9.4f, 6.6f, 11f, 10.4f, 13.6f, 11.4f); path(9.8f, 10.2f, 8.6f, 12.8f, 5.4f, 14.6f); line(10.6f, 12.2f, 11.6f, 15.4f) }
        Icon.DROPLET -> path(9f, 2.6f, 12.8f, 8.4f, 13.4f, 11f, 12.2f, 14f, 9f, 15.4f, 5.8f, 14f, 4.6f, 11f, 5.2f, 8.4f, close = true)
        Icon.BATTERY -> { box(2.6f, 5.6f, 11.4f, 6.8f, 1.4f); line(16f, 7.8f, 16f, 10.2f); line(5.2f, 9f, 8.4f, 9f) }
        Icon.PERSON -> { ring(9f, 5.8f, 2.8f); arc(3.6f, 10.6f, 10.8f, 9.6f, 180f, 180f) }
        Icon.HOUSE -> { path(2.8f, 8.6f, 9f, 3f, 15.2f, 8.6f); path(4.6f, 7.6f, 4.6f, 15f, 13.4f, 15f, 13.4f, 7.6f); path(7.6f, 15f, 7.6f, 11f, 10.4f, 11f, 10.4f, 15f) }
        Icon.SOFA -> { path(4.4f, 8.6f, 4.4f, 5.6f, 13.6f, 5.6f, 13.6f, 8.6f); box(2.4f, 8.6f, 13.2f, 4.6f, 1.4f); line(4.4f, 13.2f, 4.4f, 15f); line(13.6f, 13.2f, 13.6f, 15f) }
        Icon.BED -> { line(2.6f, 4f, 2.6f, 14.6f); path(2.6f, 11.4f, 15.4f, 11.4f, 15.4f, 14.6f); path(2.6f, 8.6f, 12.6f, 8.6f, 15.4f, 11.4f); ring(5.8f, 6.6f, 1.2f) }
        Icon.ROOM -> { box(3f, 3f, 12f, 12f, 1.6f); line(3f, 9f, 8f, 9f); line(11f, 9f, 15f, 9f); line(9f, 3f, 9f, 6f) }
        Icon.KITCHEN -> { line(5.6f, 2.6f, 5.6f, 15.4f); path(3.6f, 2.6f, 3.6f, 6.6f, 7.6f, 6.6f, 7.6f, 2.6f); arc(10.2f, 2.6f, 4f, 7f, 90f, 270f); line(12.2f, 9.4f, 12.2f, 15.4f) }
        Icon.DESK -> { line(2.4f, 6.4f, 15.6f, 6.4f); line(3.6f, 6.4f, 3.6f, 14.8f); line(14.4f, 6.4f, 14.4f, 14.8f); box(8.8f, 6.4f, 5.6f, 4.2f, 0.4f); line(10.8f, 8.5f, 12.4f, 8.5f) }
        Icon.BATH -> { path(2.6f, 9f, 15.4f, 9f, 14.4f, 12.6f, 12.6f, 14f, 5.4f, 14f, 3.6f, 12.6f, close = true); path(5f, 9f, 5f, 4.4f, 6.4f, 3f, 8f, 4.2f); line(5.6f, 14f, 4.8f, 15.6f); line(12.4f, 14f, 13.2f, 15.6f) }
        Icon.SPARKLE -> { path(8f, 3f, 9.4f, 7.2f, 13.6f, 8.6f, 9.4f, 10f, 8f, 14.2f, 6.6f, 10f, 2.4f, 8.6f, 6.6f, 7.2f, close = true); line(14f, 2.6f, 14f, 5f); line(12.8f, 3.8f, 15.2f, 3.8f); dot(14.2f, 13.6f, 0.8f) }
        Icon.ROUTINE -> { ring(9f, 9f, 6.6f); path(7.4f, 6.2f, 7.4f, 11.8f, 12f, 9f, fill = true) }
        Icon.VACUUM -> { ring(9f, 9f, 6.6f); ring(9f, 9f, 2.2f); line(9f, 2.4f, 9f, 4.4f) }
        Icon.TV -> { box(2.4f, 3.6f, 13.2f, 8.8f, 1.4f); line(6.4f, 15f, 11.6f, 15f); line(9f, 12.4f, 9f, 15f) }
        Icon.SUN -> {
            ring(9f, 9f, 3f)
            line(9f, 2.2f, 9f, 3.8f); line(9f, 14.2f, 9f, 15.8f); line(2.2f, 9f, 3.8f, 9f); line(14.2f, 9f, 15.8f, 9f)
            line(4.2f, 4.2f, 5.3f, 5.3f); line(12.7f, 12.7f, 13.8f, 13.8f); line(4.2f, 13.8f, 5.3f, 12.7f); line(12.7f, 5.3f, 13.8f, 4.2f)
        }
        Icon.MOON -> { arc(3.2f, 3.2f, 11.6f, 11.6f, 20f, 250f); arc(7.4f, 1.2f, 9f, 9f, 70f, 130f) }
        Icon.POWER -> { line(9f, 2.6f, 9f, 8.4f); arc(3.2f, 4f, 11.6f, 11.6f, -55f, 290f) }
        Icon.LEAVE -> { path(8f, 3f, 3.4f, 3f, 3.4f, 15f, 8f, 15f); line(7.4f, 9f, 15f, 9f); path(12.2f, 6.2f, 15f, 9f, 12.2f, 11.8f) }
        Icon.LEAF -> { path(3.6f, 14.4f, 4.2f, 8f, 8f, 4.4f, 14.6f, 3.4f, 13.6f, 10f, 10f, 13.8f, close = true); line(3.6f, 14.4f, 10.4f, 7.6f) }
        Icon.ALERT -> { path(9f, 2.8f, 15.6f, 14.6f, 2.4f, 14.6f, close = true); line(9f, 7.4f, 9f, 10.6f); dot(9f, 12.6f, 0.8f) }
        Icon.GEAR -> {
            ring(9f, 9f, 2.4f); ring(9f, 9f, 5.4f)
            line(9f, 1.8f, 9f, 3.6f); line(9f, 14.4f, 9f, 16.2f); line(1.8f, 9f, 3.6f, 9f); line(14.4f, 9f, 16.2f, 9f)
        }
        Icon.MINUS -> line(4.4f, 9f, 13.6f, 9f)
        Icon.PLUS -> { line(4.4f, 9f, 13.6f, 9f); line(9f, 4.4f, 9f, 13.6f) }
        Icon.UP -> path(4.6f, 11.2f, 9f, 6.8f, 13.4f, 11.2f)
        Icon.DOWN -> path(4.6f, 6.8f, 9f, 11.2f, 13.4f, 6.8f)
        Icon.MORE -> { dot(4.4f, 9f, 1.1f); dot(9f, 9f, 1.1f); dot(13.6f, 9f, 1.1f) }
        Icon.GAUGE -> { arc(2.6f, 4f, 12.8f, 12.8f, 180f, 180f); line(9f, 10.4f, 12f, 6.6f); dot(9f, 10.4f, 1f); line(2.6f, 10.4f, 4f, 10.4f); line(14f, 10.4f, 15.4f, 10.4f) }
    }
}
