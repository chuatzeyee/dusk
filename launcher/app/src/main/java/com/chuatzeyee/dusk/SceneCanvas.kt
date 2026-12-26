package com.chuatzeyee.dusk

import com.chuatzeyee.dusk.kit.*

import android.graphics.Paint
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.unit.Dp
import com.chuatzeyee.dusk.scene.Grid
import com.chuatzeyee.dusk.scene.Scene
import kotlin.math.ceil
import kotlin.math.roundToInt

private const val ALPHA_STEPS = 12        // brightness is drawn in 12 steps so neighbouring cells share a draw call
private const val STILL_T = 5f

private class Holder { var grid: Grid? = null; var peak = 0f }

private fun sceneClock() = (SystemClock.uptimeMillis() % 86_400_000L) / 1000f

/**
 * Draws [scene] live. Only the draw phase reads the clock, so a frame costs no recomposition.
 * When [running] is false one still frame is shown and nothing ticks.
 */
@Composable
fun SceneCanvas(scene: Scene, palette: Palette, running: Boolean, fps: Int, cell: Dp, gamma: Float, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val paint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = context.resources.getFont(com.chuatzeyee.dusk.kit.R.font.plex_mono_medium) }   // a sturdy weight: thin strokes vanish at this size
    }
    var t by remember { mutableFloatStateOf(STILL_T) }
    LaunchedEffect(running, scene, fps) {
        if (!running) { t = STILL_T; return@LaunchedEffect }
        // Wake on the display's own frames and redraw on those that fall due, so motion stays evenly paced.
        val interval = 1_000_000_000L / fps.coerceIn(1, 120) - 2_000_000L
        var last = 0L
        while (true) withFrameNanos { now -> if (now - last >= interval) { last = now; t = sceneClock() } }
    }
    val holder = remember(scene) { Holder() }   // plain holder: the grid is rebuilt in the draw phase, not state
    // Scenes are authored dark, for a wall in a dim room; on a phone behind a shade they need lifting.
    // The lift is a gamma curve, tabulated once so a frame does no pow() calls.
    val steps = remember(gamma) { IntArray(257) { (Math.pow(it / 256.0, gamma.toDouble()) * ALPHA_STEPS).roundToInt() } }
    val tones = remember(palette) { intArrayOf(palette.sceneInk.toArgb(), palette.accent.toArgb(), palette.cool.toArgb()) }

    val fill = remember { Paint() }
    Canvas(modifier) {
        // A scene made for one grid size is scaled to cover the screen and cropped at the sides;
        // any other scene gets as many cells as fit at the chosen cell width.
        val fixed = scene.cols > 0 && scene.rows > 0
        val cellH: Float
        val cellW: Float
        if (fixed) {
            val byHeight = size.height / scene.rows
            cellW = maxOf(byHeight * 0.6f / 1.05f, size.width / scene.cols)
            cellH = cellW / 0.6f * 1.05f
        } else {
            cellW = cell.toPx()
            cellH = cellW / 0.6f * 1.05f
        }
        paint.textSize = cellW / 0.6f                     // Plex Mono advances 0.6 em
        val cols = if (fixed) scene.cols else ceil(size.width / cellW).toInt().coerceIn(1, 400)
        val rows = if (fixed) scene.rows else ceil(size.height / cellH).toInt().coerceIn(1, 400)
        val left = if (fixed) (size.width - cols * cellW) / 2f else 0f      // centre the crop
        val top = if (fixed) (size.height - rows * cellH) / 2f else 0f
        val g = holder.grid?.takeIf { it.cols == cols && it.rows == rows } ?: Grid(cols, rows).also { holder.grid = it }
        g.clear()
        scene.frame(g, t)
        // Theme coloured scenes differ a great deal in how bright they draw themselves; stretch each to use the
        // full range. The peak is held and let fall slowly so a passing light does not make the picture breathe.
        var topAlpha = 0f
        for (i in g.alpha.indices) if (g.ch[i] != ' ' && g.rgb[i] == 0 && g.alpha[i] > topAlpha) topAlpha = g.alpha[i]
        val peak = maxOf(topAlpha, holder.peak * 0.995f, 0.05f)
        holder.peak = peak
        val norm = 256f / peak
        val firstCol = if (left < 0) (-left / cellW).toInt() else 0
        val lastCol = minOf(cols, ((size.width - left) / cellW).toInt() + 1)
        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            for (y in 0 until rows) {
                val row = y * cols
                val y0 = top + y * cellH
                if (y0 > size.height || y0 + cellH < 0) continue
                // 1. cell backgrounds, and shade blocks, as rectangles: crisp, gapless, and no font needed
                var x = firstCol
                while (x < lastCol) {
                    val i = row + x
                    val block = blockAlpha(g.ch[i])
                    val back = g.bg[i]
                    if (back == 0 && block == 0f) { x++; continue }
                    var end = x + 1
                    while (end < lastCol && g.bg[row + end] == back && g.ch[row + end] == g.ch[i] && g.rgb[row + end] == g.rgb[i] &&
                        (block == 0f || g.alpha[row + end] == g.alpha[i])) end++
                    if (back != 0) { fill.color = back; native.drawRect(left + x * cellW, y0, left + end * cellW, y0 + cellH + 0.5f, fill) }
                    if (block > 0f) {
                        fill.color = if (g.rgb[i] != 0) g.rgb[i] else tones[g.tone[i].toInt().coerceIn(0, tones.lastIndex)]
                        fill.alpha = (255 * block * g.alpha[i]).toInt().coerceIn(0, 255)
                        val x0 = left + x * cellW
                        val x1 = left + end * cellW
                        when (g.ch[i]) {
                            '\u2580' -> native.drawRect(x0, y0, x1, y0 + cellH / 2, fill)                    // upper half
                            '\u2584' -> native.drawRect(x0, y0 + cellH / 2, x1, y0 + cellH + 0.5f, fill)     // lower half
                            '\u258C' -> for (k in x until end) native.drawRect(left + k * cellW, y0, left + (k + 0.5f) * cellW, y0 + cellH + 0.5f, fill)
                            '\u2590' -> for (k in x until end) native.drawRect(left + (k + 0.5f) * cellW, y0, left + (k + 1) * cellW, y0 + cellH + 0.5f, fill)
                            else -> native.drawRect(x0, y0, x1, y0 + cellH + 0.5f, fill)
                        }
                    }
                    x = end
                }
                // 2. characters, in runs that share a colour and brightness
                val baseline = y0 + 0.8f * cellH
                x = firstCol
                while (x < lastCol) {
                    val c = g.ch[row + x]
                    if (c == ' ' || blockAlpha(c) > 0f) { x++; continue }
                    val own = g.rgb[row + x]
                    val tone = g.tone[row + x].toInt()
                    val step = if (own != 0) (g.alpha[row + x] * ALPHA_STEPS).roundToInt() else steps[(g.alpha[row + x] * norm).toInt().coerceIn(0, 256)]
                    var end = x + 1                        // extend the run over cells drawn the same way
                    while (end < lastCol && blockAlpha(g.ch[row + end]) == 0f && (g.ch[row + end] == ' ' || (g.rgb[row + end] == own && g.tone[row + end].toInt() == tone &&
                            (if (own != 0) (g.alpha[row + end] * ALPHA_STEPS).roundToInt() else steps[(g.alpha[row + end] * norm).toInt().coerceIn(0, 256)]) == step))) end++
                    if (step > 0) {
                        paint.color = if (own != 0) own else tones[tone.coerceIn(0, tones.lastIndex)]
                        paint.alpha = 255 * step / ALPHA_STEPS
                        native.drawText(g.ch, row + x, end - x, left + x * cellW, baseline, paint)
                    }
                    x = end
                }
            }
        }
    }
}

/** How solid a shade block is: these are drawn as rectangles, not as text. 0 for any other character. */
private fun blockAlpha(c: Char): Float = when (c) {
    '\u2588', '\u2580', '\u2584', '\u258C', '\u2590' -> 1f     // full block and the four half blocks
    '\u2593' -> 0.75f
    '\u2592' -> 0.5f
    '\u2591' -> 0.25f
    else -> 0f
}
