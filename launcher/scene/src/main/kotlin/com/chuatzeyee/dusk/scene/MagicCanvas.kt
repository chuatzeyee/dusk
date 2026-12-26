// scene.js, the canvas of the painted picture pieces from ASCII Magic (ascii-magic.com),
// ported from ascii-magic-art (MIT), Copyright (c) 2026 ASCII Magic
package com.chuatzeyee.dusk.scene

import kotlin.math.floor
import kotlin.math.min

/** Colours of a painting are [r, g, b] in 0..255, as doubles, exactly as the pieces carry them. */
internal object MagicPaint {
    fun hex(s: String): DoubleArray {
        val v = Magic.hex(s)
        return doubleArrayOf(((v shr 16) and 255).toDouble(), ((v shr 8) and 255).toDouble(), (v and 255).toDouble())
    }

    fun mix(a: DoubleArray, b: DoubleArray, t: Double): DoubleArray =
        doubleArrayOf(Magic.lerp(a[0], b[0], t), Magic.lerp(a[1], b[1], t), Magic.lerp(a[2], b[2], t))

    /** Math.round as JavaScript has it: halves go up. */
    fun round(v: Double): Int = floor(v + 0.5).toInt()

    /** The picture pieces' own integer hash, in 0..1 (not kit.js's hash2). */
    fun hash(a: Int, b: Int): Double {
        var h = (a * 374761393 + b * 668265263) * 1274126177
        h = h xor (h ushr 15)
        return (((h * MIX) xor (h ushr 13)).toLong() and 0xFFFFFFFFL) / 4294967296.0
    }

    private const val MIX = 2246822519L.toInt()
}

/** A colour from gradient stops (position to "#rrggbb") at t, as the pieces' ramp(). */
internal class MagicRamp(vararg stops: Pair<Double, String>) {
    private val at = DoubleArray(stops.size) { stops[it].first }
    private val colour = Array(stops.size) { MagicPaint.hex(stops[it].second) }

    fun at(v: Double): DoubleArray {
        val t = Magic.clamp(v)
        for (i in 1 until at.size) {
            if (t > at[i]) continue
            val span = at[i] - at[i - 1]
            return MagicPaint.mix(colour[i - 1], colour[i], (t - at[i - 1]) / (if (span == 0.0) 1.0 else span))
        }
        return colour[colour.size - 1]
    }
}

/**
 * The painting: float RGB per pixel plus a layer id per pixel (what the pixel is, or how near), so
 * that moving things stay where they belong. The still picture is painted once and [freeze]d; each
 * frame [begin]s from that copy, adds what moves, and [show]s the result on the launcher's grid.
 * Fractional coordinates round as the piece's own canvas did: to nearest, or down when [floorCoords].
 */
internal class MagicCanvas(val w: Int, val h: Int, private val floorCoords: Boolean = false) {
    val rgb = FloatArray(w * h * 3)
    val layer = ByteArray(w * h)
    private var still = FloatArray(0)

    private fun cell(v: Double): Int = floor(if (floorCoords) v else v + 0.5).toInt()

    /** Sets a pixel, and its layer unless [l] is [KEEP]. */
    fun put(x: Int, y: Int, c: DoubleArray, l: Int = KEEP) {
        if (x < 0 || y < 0 || x >= w || y >= h) return
        val i = y * w + x
        rgb[i * 3] = c[0].toFloat(); rgb[i * 3 + 1] = c[1].toFloat(); rgb[i * 3 + 2] = c[2].toFloat()
        if (l != KEEP) layer[i] = l.toByte()
    }

    fun put(x: Double, y: Double, c: DoubleArray, l: Int = KEEP) = put(cell(x), cell(y), c, l)

    fun get(x: Int, y: Int): DoubleArray {
        val i = (y * w + x) * 3
        return doubleArrayOf(rgb[i].toDouble(), rgb[i + 1].toDouble(), rgb[i + 2].toDouble())
    }

    /** The layer at x, y, or -1 outside the canvas. */
    fun layerAt(x: Int, y: Int): Int = if (x < 0 || y < 0 || x >= w || y >= h) -1 else layer[y * w + x].toInt()

    /** Blends colour [c] over the pixel by [a], only where the layer is at or behind [upTo]. */
    fun add(x: Int, y: Int, c: DoubleArray, a: Double, upTo: Int = 255) {
        if (x < 0 || y < 0 || x >= w || y >= h || a <= 0) return
        val i = y * w + x
        if (layer[i] > upTo) return
        val k = i * 3
        if (a >= 1) {
            rgb[k] = c[0].toFloat(); rgb[k + 1] = c[1].toFloat(); rgb[k + 2] = c[2].toFloat()
            return
        }
        rgb[k] = (rgb[k] + (c[0] - rgb[k]) * a).toFloat()
        rgb[k + 1] = (rgb[k + 1] + (c[1] - rgb[k + 1]) * a).toFloat()
        rgb[k + 2] = (rgb[k + 2] + (c[2] - rgb[k + 2]) * a).toFloat()
    }

    fun add(x: Double, y: Double, c: DoubleArray, a: Double, upTo: Int = 255) = add(cell(x), cell(y), c, a, upTo)

    /** Keeps the picture as painted so far as the still layer every frame starts from. */
    fun freeze() { still = rgb.copyOf() }

    fun begin() { System.arraycopy(still, 0, rgb, 0, rgb.size) }

    /** Two pixel rows per grid row: the upper pixel as a half block over a cell filled with the lower. */
    fun show(g: Grid) {
        val cols = min(w, g.cols)
        val rows = min(h / 2, g.rows)
        for (y in 0 until rows) for (x in 0 until cols) {
            g.fill(x, y, packed((2 * y + 1) * w + x))
            g.paint(x, y, '▀', packed(2 * y * w + x), 1f)
        }
    }

    private fun packed(i: Int): Int = (channel(rgb[i * 3]) shl 16) or (channel(rgb[i * 3 + 1]) shl 8) or channel(rgb[i * 3 + 2])

    private fun channel(v: Float): Int = if (v <= 0f) 0 else if (v >= 255f) 255 else (v + 0.5f).toInt()

    companion object {
        /** In place of a layer: leave the pixel's layer as it is. */
        const val KEEP = -1
    }
}
