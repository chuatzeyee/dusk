package com.chuatzeyee.dusk.scene

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The harbour's water, from the horizon to the bottom edge: the towers upside down as masses broken by
 * the swell, the waterfront's line of light, the swell itself, the moon's path, drifting glints and a
 * boat that crosses once in the loop.
 */
internal object HarbourWater {
    /** The swell is the one thing drawn cool, so the water reads as water under the warm city. */
    private val SWELL = Tone.Cool

    /** How far the swell pushes row [i] of a reflection sideways, in cells. */
    private fun wobble(l: HarbourLayout, i: Int, th: Float, at: Int): Float =
        1.4f * max(0.72f, l.cols / 240f) * sin(i * 0.8f + 3 * th + at * 0.3f)

    /** A layer lying in the water: each tower fading downwards in bars, each lit window a short streak. */
    fun mirror(r: Raster, l: HarbourLayout, layer: Layer, th: Float) {
        for (b in layer.towers) {
            val x = b.x
            if (x >= r.cols || x + b.w < 0) continue
            val n = min((b.h * 0.7f).toInt(), l.water)
            for (i in 1 until n) {
                val v = layer.mirror * (0.3f + 0.7f * (1 - i / n.toFloat())) * (if (i % 3 != 0) 1f else 0.45f)
                val x0 = x + wobble(l, i, th, b.x)
                r.span(x0, x0 + b.w, l.base + i, v)
            }
            Skyline.windows(layer, b, th) { wx, wy, tone ->
                val i = ((b.h - wy) * 0.7f).toInt()
                val x0 = x + wx + wobble(l, i, th, b.x)
                r.span(x0, x0 + 1f, l.base + i, min(1f, layer.mirror * 2.6f), tone)
                r.span(x0, x0 + 1f, l.base + i + 1, min(1f, layer.mirror * 2.6f), tone)
            }
        }
    }

    fun draw(r: Raster, l: HarbourLayout, towerX: Int, f: Float, th: Float) {
        waterfront(r, l, th)
        landmark(r, l, towerX, th)
        swell(r, l, th)
        moonPath(r, l, th)
        glints(r, l, f, th)
        if (l.water >= 8) boat(r, l, f, th)
    }

    /** The waterfront's lights, twinkling dashes in the first rows of water. */
    private fun waterfront(r: Raster, l: HarbourLayout, th: Float) {
        for (i in 0 until min(4, l.water)) {
            for (n in 0 until l.cols / 5) {
                val u = hash(i, n, 21)
                val tw = sin((2 + n % 4) * th + u * 40f + i * 0.6f)
                if (tw < 0.1f) continue
                r.rect((u * l.cols).toInt(), l.base + i, 1 + (hash(n, i, 22) * 2).toInt(), 1, (70f + 130f * tw) * (1 - i / 4f) / 255f * unit((tw - 0.1f) / 0.3f))
            }
        }
    }

    /** The landmark's pod and beacon, drawn out in the water. */
    private fun landmark(r: Raster, l: HarbourLayout, tx: Int, th: Float) {
        val n = (l.water * 0.45f).toInt()
        for (i in 2 until n step 2) {
            val x0 = tx - l.shaftW / 2 + wobble(l, i, th, 0)
            r.span(x0, x0 + l.shaftW + 1, l.base + i, 0.67f * (1 - i / n.toFloat()))
        }
    }

    /** Crests right across the water: short and faint under the horizon, long and bright at the bottom edge. */
    private fun swell(r: Raster, l: HarbourLayout, th: Float) {
        val scale = l.cols / 240f
        for (i in 2 until l.water) {
            val near = i / l.water.toFloat()
            val n = max(1, ((11 - (near * 3).toInt()) * scale * 1.7f).roundToInt())
            val len = (7f + near * 29f) * scale
            for (m in 0 until n) {
                val u = hash(i, m, 31)
                val tw = sin((1 + (i + m) % 3) * th + u * 40f)
                if (tw < -0.1f) continue
                val x = fract((m + u) / n + 0.02f * sin(th + i * 0.7f) + 1f) * l.cols
                val v = ((56f + 80f * near) * (0.55f + 0.45f * tw) + 80f * near * near) / 255f * unit((tw + 0.1f) / 0.3f)
                r.span(x, x + max(1f, len * (0.5f + 0.5f * u)), l.base + i, v, SWELL)
            }
        }
    }

    /** The moon's path: one narrow column of light under the moon, widening a little, shimmering. */
    private fun moonPath(r: Raster, l: HarbourLayout, th: Float) {
        val scale = max(l.cols / 240f, 0.4f)
        for (i in 0 until l.water) {
            if (i % 4 == 3) continue
            val q = i * 56f / l.water                 // the row as the wall counts its 56 rows of water
            val half = min(8f, 2f + q * 0.14f) * scale
            val hw = max(0.6f, half * (0.6f + 0.3f * sin(3 * th - q * 0.9f)))
            val x = l.moonX + 0.75f * sin(th + q * 0.45f)
            r.span(x - hw, x + hw, l.base + i, (165f + 60f * sin(2 * th + q * 2.3f)) / 255f, Tone.Accent)
        }
    }

    private fun glints(r: Raster, l: HarbourLayout, f: Float, th: Float) {
        for (i in 0 until l.cols * l.water / 75) {
            val k = 1 + i % 3
            val tw = sin(k * th + hash(i, 1, 41) * TAU)
            if (tw < 0.2f) continue
            val row = (hash(i, 2, 41) * l.water).toInt()
            val near = row / l.water.toFloat()
            // each drifts a whole number of widths in the loop, so none jumps where the loop closes
            val x = fract(hash(i, 3, 41) + f * ((k + 1) / 2)) * l.cols
            val v = (80f * (0.3f + 0.7f * hash(i, 4, 41)) * tw + 50f + 60f * near) / 255f * unit((tw - 0.2f) / 0.3f)
            r.span(x, x + 1f + near * 1.5f, l.base + row, v)
        }
    }

    /** A boat crossing the foreground, right to left: hull, lit cabin, masthead light, its lights in the water, its wake. */
    private fun boat(r: Raster, l: HarbourLayout, f: Float, th: Float) {
        val hull = max(6, l.cols / 8).toFloat()
        val y = l.base + (l.water * 0.78f).toInt()
        val bx = l.cols + 2f - fract(f + 0.62f) * (l.cols + hull * 5)
        r.rectF(bx - 1, y - 4f, bx + hull + 1, y + 3f, 0f)
        r.span(bx, bx + hull, y, 0.92f)
        r.span(bx + 1, bx + hull - 1, y + 1, 0.6f)
        val cabin = max(3f, hull / 2)
        val cx = bx + hull / 3
        r.span(cx, cx + cabin, y - 2, 1f)
        r.span(cx, cx + cabin, y - 1, 0.75f)
        var x = cx + 1
        while (x < cx + cabin - 1) { r.span(x, x + 1f, y - 1, 1f, Tone.Accent); x += 2 }
        val mast = cx + cabin / 2
        r.rectF(mast, y - 4f, mast + 1, y - 2f, 1f)
        r.span(mast, mast + 1, y - 5, 1f, Tone.Accent)
        for (i in 0 until 3) {
            val x0 = mast - 1 + 1.2f * sin(i * 1.3f + 5 * th)
            r.span(x0, x0 + 2f, y + 2 + i, 0.78f * (1 - i / 3f), Tone.Accent)
        }
        val step = max(3f, hull / 3)
        for (i in 0 until 6) {
            val v = (215f - 20f * i) / 255f
            val w0 = bx + hull + 1 + i * step
            val w1 = bx + hull + 2 + i * (step + 1)
            r.span(w0, w0 + step - 1, y + i % 2, v)
            r.span(w1, w1 + step - 1 + i / 2, y + 2 + (i + 1) % 2, v * 0.9f)
        }
    }
}
