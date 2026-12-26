package com.chuatzeyee.dusk.ui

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

/**
 * The launcher's own small line icons, drawn on an 18 unit grid with one round stroke so they sit
 * with the thin type. Kinds: wifi, mobile, ethernet, offline, airplane, vibrate, silent, dnd,
 * alarm, vpn, bluetooth, previous, play, pause, next, and for menus: image, plus, list, layout,
 * news, sliders, grid, gear, pencil, pin, keycap, eyeoff, info, trash, and for weather: sun, moon,
 * cloud, partly, rain, storm, fog, snow, drop.
 */
@Composable
fun Glyph(kind: String, color: Color, modifier: Modifier = Modifier, size: Dp = 18.dp) {
    Canvas(modifier.size(size)) {
        val u = this.size.width / 18f
        val pen = Stroke(1.5f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun line(x1: Float, y1: Float, x2: Float, y2: Float, c: Color = color) =
            drawLine(c, Offset(x1 * u, y1 * u), Offset(x2 * u, y2 * u), pen.width, StrokeCap.Round)
        fun stroke(vararg points: Float, close: Boolean = false, fill: Boolean = false) {
            val path = Path().apply {
                moveTo(points[0] * u, points[1] * u)
                for (i in 2 until points.size step 2) lineTo(points[i] * u, points[i + 1] * u)
                if (close || fill) close()
            }
            if (fill) drawPath(path, color) else drawPath(path, color, style = pen)
        }
        fun ring(cx: Float, cy: Float, r: Float) = drawCircle(color, r * u, Offset(cx * u, cy * u), style = pen)
        when (kind) {
            "wifi" -> wifi(u, pen, color)
            "offline" -> { wifi(u, pen, color.copy(alpha = color.alpha * 0.45f)); line(3.5f, 3f, 14.5f, 15.5f) }
            "mobile" -> listOf(4f, 7f, 10f, 13f).forEachIndexed { i, h ->
                drawRoundRect(color, Offset((2.5f + i * 3.6f) * u, (16f - h) * u), Size(2.2f * u, h * u), CornerRadius(1f * u))
            }
            "ethernet" -> { stroke(3f, 4f, 15f, 4f, 15f, 11f, 3f, 11f, close = true); line(9f, 11f, 9f, 15.5f); line(5.5f, 15.5f, 12.5f, 15.5f) }
            "airplane" -> { line(9f, 2.5f, 9f, 15.5f); stroke(2.5f, 10.5f, 9f, 7f, 15.5f, 10.5f); stroke(6.3f, 15.8f, 9f, 13.8f, 11.7f, 15.8f) }
            "vibrate" -> {
                drawRoundRect(color, Offset(6f * u, 3f * u), Size(6f * u, 12f * u), CornerRadius(1.4f * u), style = pen)
                line(3.2f, 6.5f, 3.2f, 11.5f); line(14.8f, 6.5f, 14.8f, 11.5f)
            }
            "silent" -> { stroke(2.5f, 7f, 5.5f, 7f, 9.5f, 3.8f, 9.5f, 14.2f, 5.5f, 11f, 2.5f, 11f, close = true); line(12.2f, 7f, 16f, 11f); line(16f, 7f, 12.2f, 11f) }
            "dnd" -> { ring(9f, 9f, 6.6f); line(5.8f, 9f, 12.2f, 9f) }
            "alarm" -> { ring(9f, 10f, 5.6f); line(9f, 10f, 9f, 6.8f); line(9f, 10f, 11.2f, 11.4f); line(3.4f, 4.8f, 5.6f, 3f); line(12.4f, 3f, 14.6f, 4.8f) }
            "vpn" -> { ring(5.6f, 9f, 2.9f); line(8.5f, 9f, 15.8f, 9f); line(12.6f, 9f, 12.6f, 12f); line(15.4f, 9f, 15.4f, 11.4f) }
            "bluetooth" -> stroke(5f, 5.6f, 13f, 12.4f, 9f, 16f, 9f, 2f, 13f, 5.6f, 5f, 12.4f)
            "play" -> stroke(6f, 3.6f, 6f, 14.4f, 15f, 9f, fill = true)
            "pause" -> {
                drawRoundRect(color, Offset(5f * u, 4f * u), Size(2.8f * u, 10f * u), CornerRadius(0.8f * u))
                drawRoundRect(color, Offset(10.2f * u, 4f * u), Size(2.8f * u, 10f * u), CornerRadius(0.8f * u))
            }
            "sun" -> {
                ring(9f, 9f, 3.2f)
                for (k in 0 until 8) {
                    val a = k * Math.PI / 4
                    line(9f + 5.2f * kotlin.math.cos(a).toFloat(), 9f + 5.2f * kotlin.math.sin(a).toFloat(), 9f + 7f * kotlin.math.cos(a).toFloat(), 9f + 7f * kotlin.math.sin(a).toFloat())
                }
            }
            "moon" -> drawPath(Path().apply {
                moveTo(13.6f * u, 11.4f * u)
                cubicTo(9.4f * u, 12.6f * u, 5.6f * u, 9.2f * u, 7f * u, 4.2f * u)
                cubicTo(2.2f * u, 6.2f * u, 2.6f * u, 13.6f * u, 8.2f * u, 14.6f * u)
                cubicTo(10.6f * u, 15f * u, 12.8f * u, 13.6f * u, 13.6f * u, 11.4f * u)
                close()
            }, color, style = pen)
            "cloud" -> cloud(u, pen, color, 0f)
            "partly" -> {
                drawArc(color, 150f, 200f, false, Offset(3.2f * u, 2.6f * u), Size(6f * u, 6f * u), style = pen)
                line(6.2f, 0.9f, 6.2f, 1.6f); line(1.6f, 5.6f, 2.2f, 5.6f); line(2.9f, 2.4f, 3.4f, 2.9f)
                cloud(u, pen, color, 1.2f)
            }
            "rain" -> { cloud(u, pen, color, -2.2f); line(6.4f, 13.6f, 5.6f, 16f); line(9.6f, 13.6f, 8.8f, 16f); line(12.8f, 13.6f, 12f, 16f) }
            "storm" -> { cloud(u, pen, color, -2.4f); stroke(9.8f, 12.2f, 8f, 14.8f, 10f, 14.8f, 8.6f, 17.2f) }
            "snow" -> { cloud(u, pen, color, -2.2f); for (x in listOf(6f, 9.2f, 12.4f)) drawCircle(color, 0.9f * u, Offset(x * u, 15f * u)) }
            "fog" -> { line(3f, 6f, 15f, 6f); line(4.5f, 9.5f, 13.5f, 9.5f); line(3f, 13f, 15f, 13f) }
            "drop" -> drawPath(Path().apply {
                moveTo(9f * u, 3f * u)
                cubicTo(12.6f * u, 7.4f * u, 13.4f * u, 9.6f * u, 13.4f * u, 11f * u)
                cubicTo(13.4f * u, 16.6f * u, 4.6f * u, 16.6f * u, 4.6f * u, 11f * u)
                cubicTo(4.6f * u, 9.6f * u, 5.4f * u, 7.4f * u, 9f * u, 3f * u)
                close()
            }, color, style = pen)
            "torch" -> { stroke(6f, 2.6f, 12f, 2.6f, 12f, 5.6f, 10.6f, 8f, 10.6f, 15.4f, 7.4f, 15.4f, 7.4f, 8f, 6f, 5.6f, close = true); line(9f, 10.2f, 9f, 11.8f) }
            "timer" -> { ring(9f, 10.2f, 5.6f); line(9f, 10.2f, 9f, 7f); line(7.4f, 2.6f, 10.6f, 2.6f); line(9f, 2.6f, 9f, 4.6f) }
            "bus" -> {
                drawRoundRect(color, Offset(3.5f * u, 2.8f * u), Size(11f * u, 11f * u), CornerRadius(2f * u), style = pen)
                line(3.5f, 9f, 14.5f, 9f); line(5.6f, 13.8f, 5.6f, 15.6f); line(12.4f, 13.8f, 12.4f, 15.6f)
                drawCircle(color, 0.8f * u, Offset(6.2f * u, 11.4f * u)); drawCircle(color, 0.8f * u, Offset(11.8f * u, 11.4f * u))
            }
            "note" -> { stroke(4f, 2.8f, 11.4f, 2.8f, 14f, 5.4f, 14f, 15.2f, 4f, 15.2f, close = true); line(6.4f, 8f, 11.6f, 8f); line(6.4f, 11f, 10f, 11f) }
            "calendar" -> { drawRoundRect(color, Offset(3f * u, 4f * u), Size(12f * u, 11f * u), CornerRadius(1.8f * u), style = pen); line(3f, 7.6f, 15f, 7.6f); line(6.4f, 2.6f, 6.4f, 5.2f); line(11.6f, 2.6f, 11.6f, 5.2f) }
            "image" -> {
                drawRoundRect(color, Offset(2.5f * u, 4f * u), Size(13f * u, 10f * u), CornerRadius(1.6f * u), style = pen)
                stroke(4.2f, 12.4f, 7.4f, 8.6f, 9.8f, 11f, 11.8f, 9.4f, 14f, 12.4f)
                drawCircle(color, 1.1f * u, Offset(12.2f * u, 6.9f * u))
            }
            "plus" -> { line(9f, 4f, 9f, 14f); line(4f, 9f, 14f, 9f) }
            "list" -> for (y in listOf(5f, 9f, 13f)) { drawCircle(color, 0.9f * u, Offset(3.6f * u, y * u)); line(6.6f, y, 15f, y) }
            "layout" -> { drawRoundRect(color, Offset(2.5f * u, 3.5f * u), Size(13f * u, 11f * u), CornerRadius(1.6f * u), style = pen); line(11f, 3.5f, 11f, 14.5f) }
            "news" -> {
                drawRoundRect(color, Offset(2.5f * u, 4f * u), Size(13f * u, 10f * u), CornerRadius(1.6f * u), style = pen)
                line(5.2f, 7f, 12.8f, 7f); line(5.2f, 9.5f, 12.8f, 9.5f); line(5.2f, 12f, 9.4f, 12f)
            }
            "sliders" -> listOf(5f to 6.5f, 9f to 11.5f, 13f to 8f).forEach { (y, knob) ->
                line(3f, y, 15f, y); drawCircle(color, 1.7f * u, Offset(knob * u, y * u))
            }
            "grid" -> for (gx in listOf(3.2f, 10.2f)) for (gy in listOf(3.2f, 10.2f)) {
                drawRoundRect(color, Offset(gx * u, gy * u), Size(4.6f * u, 4.6f * u), CornerRadius(1.1f * u), style = pen)
            }
            "gear" -> {
                ring(9f, 9f, 2.3f); ring(9f, 9f, 5f)
                for (k in 0 until 8) {
                    val a = k * Math.PI / 4
                    line(9f + 5.2f * kotlin.math.cos(a).toFloat(), 9f + 5.2f * kotlin.math.sin(a).toFloat(), 9f + 7f * kotlin.math.cos(a).toFloat(), 9f + 7f * kotlin.math.sin(a).toFloat())
                }
            }
            "pencil" -> { stroke(3.5f, 14.5f, 4.4f, 11.4f, 11.6f, 4.2f, 13.8f, 6.4f, 6.6f, 13.6f, close = true); line(10.2f, 5.6f, 12.4f, 7.8f) }
            "pin" -> { ring(9f, 6.4f, 3f); line(9f, 9.4f, 9f, 15.6f) }
            "keycap" -> { drawRoundRect(color, Offset(3.5f * u, 3.5f * u), Size(11f * u, 11f * u), CornerRadius(2.2f * u), style = pen); line(6.6f, 11.2f, 11.4f, 11.2f) }
            "eyeoff" -> { drawOval(color, Offset(2.5f * u, 5.2f * u), Size(13f * u, 7.6f * u), style = pen); drawCircle(color, 1.7f * u, Offset(9f * u, 9f * u)); line(3.6f, 14.4f, 14.4f, 3.6f) }
            "info" -> { ring(9f, 9f, 6.5f); line(9f, 8.6f, 9f, 12.6f); drawCircle(color, 0.95f * u, Offset(9f * u, 5.8f * u)) }
            "trash" -> { line(3.6f, 5.2f, 14.4f, 5.2f); stroke(5f, 5.2f, 5.8f, 15f, 12.2f, 15f, 13f, 5.2f); stroke(7f, 5.2f, 7f, 3.2f, 11f, 3.2f, 11f, 5.2f) }
            "next" -> { stroke(4.5f, 4.5f, 4.5f, 13.5f, 11.5f, 9f, fill = true); line(13.6f, 4.8f, 13.6f, 13.2f) }
            "previous" -> { stroke(13.5f, 4.5f, 13.5f, 13.5f, 6.5f, 9f, fill = true); line(4.4f, 4.8f, 4.4f, 13.2f) }
        }
    }
}

/** A cloud outline, moved up or down by [dy] units so rain or a sun can share the box with it. */
private fun DrawScope.cloud(u: Float, pen: Stroke, color: Color, dy: Float) {
    drawPath(Path().apply {
        moveTo(5.2f * u, (14f + dy) * u)
        cubicTo(2.2f * u, (14f + dy) * u, 2.4f * u, (9.8f + dy) * u, 5.4f * u, (9.9f + dy) * u)
        cubicTo(5.4f * u, (6.2f + dy) * u, 10.6f * u, (5.6f + dy) * u, 11.4f * u, (8.8f + dy) * u)
        cubicTo(15f * u, (8.4f + dy) * u, 15.8f * u, (14f + dy) * u, 12.8f * u, (14f + dy) * u)
        close()
    }, color, style = pen)
}

private fun DrawScope.wifi(u: Float, pen: Stroke, color: Color) {
    for (r in listOf(4.2f, 8.2f, 12.2f)) {
        drawArc(color, 225f, 90f, false, Offset((9f - r) * u, (15f - r) * u), Size(2 * r * u, 2 * r * u), style = pen)
    }
    drawCircle(color, 1.2f * u, Offset(9f * u, 14.6f * u))
}
