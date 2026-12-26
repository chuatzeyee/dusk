package com.chuatzeyee.dusk.scene

import kotlin.math.exp
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/** One tower of a harbour skyline, in cells: x may lie off the grid. */
internal class Tower(val x: Int, val w: Int, val h: Int, val top: Top, val id: Int)

internal enum class Top { Flat, Step, Spire }

/** A skyline layer and how it is lit: the mass, its roof and wall edge, its windows and how many are lit. */
internal class Layer(val towers: Array<Tower>, val seed: Int, val fill: Float, val edge: Float, val window: Float, val lit: Float, val mirror: Float)

/** Everything about the harbour that depends only on the grid's size. */
internal class HarbourLayout(val cols: Int, val rows: Int) {
    /** The horizon: the first row of water. */
    val base = (rows * 0.6f).roundToInt().coerceIn(1, rows)
    val water = rows - base
    val moonX = cols * 0.83f
    val moonY = base * 0.25f
    val moonR = max(1.2f, base * 0.15f)
    val towerX = (cols * 0.6f).roundToInt()
    val towerH = max(3, (base * 0.7f).roundToInt())
    val mastH = max(1, (base * 0.17f).roundToInt())
    val podH = max(1, (base * 0.12f).roundToInt())
    val podHalf = max(1, (cols * 0.045f).roundToInt())
    val shaftW = max(1, (cols / 30).let { if (it % 2 == 0) it + 1 else it })
    val stepH = max(1, (rows * 0.035f).roundToInt())
    val spireH = max(1, (rows * 0.07f).roundToInt())
    val far = Layer(skyline(11, 8, 17, 0.27f, 0.71f, 3), 11, 0.13f, 0.38f, 0.59f, 0.07f, 0.24f)
    val mid = Layer(skyline(47, 11, 22, 0.2f, 0.54f, 5), 47, 0.22f, 0.63f, 0.88f, 0.14f, 0.41f)
    val near = Layer(skyline(83, 9, 19, 0.15f, 0.37f, 8), 83, 0.33f, 0.78f, 1f, 0.2f, 0.51f)

    /** The skyline swells where the landmark and the moon stand, and twice more, lower, to either side. */
    private fun rise(m: Float): Float {
        fun bump(at: Float, wide: Float) = exp(-((m - at) / wide) * ((m - at) / wide))
        return 0.5f + 0.5f * max(bump(0.7f, 0.2f), max(0.6f * bump(0.2f, 0.15f), 0.8f * bump(0.97f, 0.1f)))
    }

    private fun skyline(seed: Int, minW: Int, maxW: Int, minH: Float, maxH: Float, gap: Int): Array<Tower> {
        val sx = max(cols / 150f, 0.2f)
        val out = ArrayList<Tower>()
        var x = -(maxW * sx).toInt() - 1
        var n = 0
        while (x < cols + 2 && n < 400) {
            val r3 = hash(n, 3, seed)
            val w = max(2, ((minW + (maxW - minW) * hash(n, 1, seed)) * sx).roundToInt())
            val h = max(2, (base * (minH + (maxH - minH) * hash(n, 2, seed)) * rise((x + w / 2f) / cols)).roundToInt())
            out += Tower(x, w, h, if (r3 < 0.2f) Top.Spire else if (r3 < 0.5f) Top.Step else Top.Flat, n)
            x += w + (gap * sx * (r3 * 4).toInt()).roundToInt()
            n++
        }
        return out.toTypedArray()
    }
}

internal object Skyline {
    /** The tone of the window at slot (wx, wy) of a tower, or null where it is dark just now. */
    fun window(l: Layer, b: Tower, wx: Int, wy: Int, th: Float): Tone? {
        val seed = l.seed + b.id * 31
        val u = hash(wx, wy, seed)
        if (u < l.lit) return if (hash(wx, wy, seed + 7) < 0.22f) Tone.Ink else Tone.Accent
        // a few windows go on and off, one to three times in the loop
        val blinks = u < l.lit + 0.09f && sin((1 + (u * 977).toInt() % 3) * th + u * 400f) >= 0f
        return if (blinks) Tone.Accent else null
    }

    /** Calls [each] for every lit window of a tower, with its slot. */
    inline fun windows(l: Layer, b: Tower, th: Float, each: (wx: Int, wy: Int, tone: Tone) -> Unit) {
        var wy = 2
        while (wy < b.h) {
            var wx = 2
            while (wx <= b.w - 2) {
                window(l, b, wx, wy, th)?.let { each(wx, wy, it) }
                wx += 2
            }
            wy += 2
        }
    }

    /** A layer of towers: each a dim mass with a brighter roof and wall, a dark gap to its right, lit windows. */
    fun draw(r: Raster, lay: HarbourLayout, l: Layer, th: Float) {
        for (b in l.towers) {
            val x = b.x
            val y = lay.base - b.h
            if (x >= r.cols || x + b.w < 0) continue
            if (b.top == Top.Step) box(r, x + b.w / 4, y - lay.stepH, max(1, b.w / 2), lay.stepH, l)
            if (b.top == Top.Spire) r.rect(x + b.w / 2, y - lay.spireH, 1, lay.spireH, l.edge)
            box(r, x, y, b.w, b.h, l)
            windows(l, b, th) { wx, wy, tone -> r.dot(x + wx, y + wy, l.window, tone) }
        }
    }

    private fun box(r: Raster, x: Int, y: Int, w: Int, h: Int, l: Layer) {
        r.rect(x, y, w, h, l.fill)
        r.rect(x, y, w, 1, l.edge)
        r.rect(x, y, 1, h, l.edge * 0.7f)
        r.rect(x + w, y, 1, h, 0f)
    }
}
