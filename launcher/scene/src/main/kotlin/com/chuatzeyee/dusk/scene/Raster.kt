package com.chuatzeyee.dusk.scene

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

internal const val TAU = 6.2831855f

/** A cell is about 1.7 times as tall as it is wide: a round thing is this many times wider in columns than in rows. */
internal const val CELL = 1.7f

/** The wall's frame counter runs 0..1 over a 24 s loop, and every motion is a whole number of turns of it. */
private const val LOOP_SECONDS = 24f

internal const val RAMP_PLAIN = " .:;!+ic*oxO%#@"
internal const val RAMP_STORM = " .:;!+ic*oxO%#@@"
internal const val RAMP_RAIN = " ..:////////////|"
internal val RAMP_CLASSES = arrayOf(" .:;LTCEAKBM", " .:;rcvoaegm", " .:;73254698", " .:;~+=*%$#@")

/** Where t (seconds) stands in the loop, 0..1. */
internal fun loopPhase(t: Float): Float {
    if (!t.isFinite()) return 0f
    val f = (t % LOOP_SECONDS) / LOOP_SECONDS
    return if (f < 0f) f + 1f else f
}

internal fun fract(v: Float): Float = v - floor(v)

internal fun unit(v: Float): Float = if (v < 0f) 0f else if (v > 1f) 1f else v

/** 1 inside a..b and 0 outside, easing over [soft] at each end: an edge that crosses a cell fades across it. */
internal fun band(u: Float, a: Float, b: Float, soft: Float): Float = unit((u - a) / soft + 0.5f) * unit((b - u) / soft + 0.5f)

/** [vnoise] that repeats after [period] along y, so a time fed in as period * loop phase closes the loop. */
internal fun vnoiseLoop(x: Float, y: Float, period: Int, seed: Int): Float {
    val i = floor(x).toInt()
    val j = floor(y).toInt()
    var a = x - i
    var b = y - j
    a = a * a * (3 - 2 * a)
    b = b * b * (3 - 2 * b)
    val j0 = Math.floorMod(j, period)
    val j1 = (j0 + 1) % period
    val top = hash(i, j0, seed) * (1 - a) + hash(i + 1, j0, seed) * a
    val bottom = hash(i, j1, seed) * (1 - a) + hash(i + 1, j1, seed) * a
    return top * (1 - b) + bottom * b
}

/** Smooth value noise in 0..1 over the integer lattice of [hash]. */
internal fun vnoise(x: Float, y: Float, seed: Int): Float {
    val i = floor(x).toInt()
    val j = floor(y).toInt()
    var a = x - i
    var b = y - j
    a = a * a * (3 - 2 * a)
    b = b * b * (3 - 2 * b)
    val top = hash(i, j, seed) * (1 - a) + hash(i + 1, j, seed) * a
    val bottom = hash(i, j + 1, seed) * (1 - a) + hash(i + 1, j + 1, seed) * a
    return top * (1 - b) + bottom * b
}

/**
 * The wall's glyph engine at cell resolution. A scene paints brightness (0..1) and a tone, back to
 * front, later paint hiding earlier; [finish] then turns each cell's brightness into a glyph from a
 * ramp and an alpha. The brightness is kept in the grid's own alpha array, so a frame allocates nothing.
 * The calls that take fractions of a cell lay a moving thing across the cells it straddles, each by
 * its share, so it glides from one cell into the next and does not step.
 */
internal class Raster(private val g: Grid) {
    val cols = g.cols
    val rows = g.rows
    private var lo = 0f
    private var hi = 0f

    init {
        g.alpha.fill(0f)
        g.tone.fill(0)
        g.ch.fill(' ')
    }

    private fun inside(x: Int, y: Int) = x >= 0 && y >= 0 && x < cols && y < rows

    fun get(x: Int, y: Int): Float = if (inside(x, y)) g.alpha[y * cols + x] else 0f

    fun toneAt(x: Int, y: Int): Tone = if (inside(x, y)) TONES[g.tone[y * cols + x].toInt()] else Tone.Ink

    fun rect(x: Int, y: Int, w: Int, h: Int, v: Float, tone: Tone = Tone.Ink) {
        val x1 = min(x + w, cols)
        val y1 = min(y + h, rows)
        val tb = tone.ordinal.toByte()
        for (yy in max(y, 0) until y1) {
            val o = yy * cols
            for (xx in max(x, 0) until x1) { g.alpha[o + xx] = v; g.tone[o + xx] = tb; g.ch[o + xx] = ' ' }
        }
    }

    fun dot(x: Int, y: Int, v: Float, tone: Tone = Tone.Ink) = rect(x, y, 1, 1, v, tone)

    /** A cell that keeps the character it is given, at brightness v, instead of one from the ramp. */
    fun glyph(x: Int, y: Int, c: Char, v: Float, tone: Tone = Tone.Ink) {
        if (!inside(x, y)) return
        val k = y * cols + x
        g.alpha[k] = v; g.tone[k] = tone.ordinal.toByte(); g.ch[k] = c
    }

    /** Paints only where it is brighter than what is there. */
    fun lift(x: Int, y: Int, v: Float, tone: Tone = Tone.Ink) {
        if (!inside(x, y) || g.alpha[y * cols + x] >= v) return
        dot(x, y, v, tone)
    }

    /** Light added to what is there. */
    fun add(x: Int, y: Int, v: Float, tone: Tone = Tone.Ink) {
        if (!inside(x, y) || v <= 0f) return
        val k = y * cols + x
        if (v >= g.alpha[k]) { g.tone[k] = tone.ordinal.toByte(); g.ch[k] = ' ' }
        g.alpha[k] += v
    }

    /** Paint that covers the share c of a cell: the cell takes the tone of whichever shows more. */
    fun blend(x: Int, y: Int, v: Float, c: Float, tone: Tone = Tone.Ink) {
        if (c <= 0f || !inside(x, y)) return
        val k = y * cols + x
        val a = g.alpha[k]
        val cover = min(c, 1f)
        if (v * cover >= a * (1 - cover)) { g.tone[k] = tone.ordinal.toByte(); g.ch[k] = ' ' }
        g.alpha[k] = a + (v - a) * cover
    }

    /** A run of cells on row y from x0 to x1, whose ends may fall inside a cell. */
    fun span(x0: Float, x1: Float, y: Int, v: Float, tone: Tone = Tone.Ink, c: Float = 1f) {
        if (x1 <= x0 || y < 0 || y >= rows) return
        val last = min(cols - 1, floor(x1).toInt())
        for (i in max(0, floor(x0).toInt())..last) blend(i, y, v, (min(x1, i + 1f) - max(x0, i.toFloat())) * c, tone)
    }

    fun rectF(x0: Float, y0: Float, x1: Float, y1: Float, v: Float, tone: Tone = Tone.Ink) {
        for (j in max(0, floor(y0).toInt())..min(rows - 1, floor(y1).toInt())) {
            span(x0, x1, j, v, tone, min(y1, j + 1f) - max(y0, j.toFloat()))
        }
    }

    /** A dot one cell in size centred on (x, y), shared among the four cells it lies over. */
    fun splat(x: Float, y: Float, v: Float, tone: Tone = Tone.Ink, c: Float = 1f) {
        val i = floor(x - 0.5f).toInt()
        val j = floor(y - 0.5f).toInt()
        val ax = x - 0.5f - i
        val ay = y - 0.5f - j
        blend(i, j, v, (1 - ax) * (1 - ay) * c, tone)
        blend(i + 1, j, v, ax * (1 - ay) * c, tone)
        blend(i, j + 1, v, (1 - ax) * ay * c, tone)
        blend(i + 1, j + 1, v, ax * ay * c, tone)
    }

    /** A line about a cell thick between two points. */
    fun line(x0: Float, y0: Float, x1: Float, y1: Float, v: Float, tone: Tone = Tone.Ink, c: Float = 1f) {
        val n = min(400, (max(abs(x1 - x0), abs(y1 - y0)) * 1.5f).toInt() + 1)
        for (s in 0..n) splat(x0 + (x1 - x0) * s / n, y0 + (y1 - y0) * s / n, v, tone, c * 0.7f)
    }

    private fun edge(ax: Float, ay: Float, bx: Float, by: Float, y: Float) {
        if ((ay > y && by > y) || (ay < y && by < y)) return
        val x = if (ay == by) ax else ax + (bx - ax) * (y - ay) / (by - ay)
        if (ay == by) { lo = min(lo, min(ax, bx)); hi = max(hi, max(ax, bx)) }
        lo = min(lo, x); hi = max(hi, x)
    }

    /** A convex four-sided shape, corners in order, with soft edges. */
    fun quad(ax: Float, ay: Float, bx: Float, by: Float, cx: Float, cy: Float, dx: Float, dy: Float, v: Float, tone: Tone = Tone.Ink) {
        val top = min(min(ay, by), min(cy, dy))
        val bottom = max(max(ay, by), max(cy, dy))
        if (!(bottom > top) || bottom < 0f || top > rows) return
        for (j in max(0, floor(top).toInt())..min(rows - 1, floor(bottom).toInt())) {
            val y = min(bottom, max(top, j + 0.5f))
            lo = Float.MAX_VALUE; hi = -Float.MAX_VALUE
            edge(ax, ay, bx, by, y); edge(bx, by, cx, cy, y); edge(cx, cy, dx, dy, y); edge(dx, dy, ax, ay, y)
            if (hi > lo) span(max(lo, -1f), min(hi, cols + 1f), j, v, tone, min(bottom, j + 1f) - max(top, j.toFloat()))
        }
    }

    /**
     * Brightness to glyphs. With several [ramps] a slow noise field picks one per cell (the wall's
     * character classes); cells in Tone.Cool take [coolRamp] when one is given (the rain's slashes).
     * A cell given its own character by [glyph] keeps it.
     */
    fun finish(ramps: Array<String>, coolRamp: String? = null) {
        val cool = Tone.Cool.ordinal.toByte()
        for (y in 0 until rows) for (x in 0 until cols) {
            val k = y * cols + x
            val b = min(g.alpha[k], 1f).let { if (it > 0f) it.pow(GAMMA) else 0f }
            if (b < FLOOR) { g.ch[k] = ' '; g.alpha[k] = 0f; g.tone[k] = 0; continue }
            // dim cells ease in from nothing, so a thing that fades does not pop
            g.alpha[k] = if (b >= KNEE) 0.3f + 0.7f * b else (b - FLOOR) / (KNEE - FLOOR) * (0.3f + 0.7f * KNEE)
            if (g.ch[k] != ' ') continue
            val ramp = if (coolRamp != null && g.tone[k] == cool) coolRamp else ramps[glyphClass(x, y, ramps.size)]
            val top = ramp.length - 1
            // a fixed dither per cell, so a still surface is textured and does not flicker
            val level = min(top, ((b + (hash(x, y, 90210) - 0.5f) * 0.09f) * (top + 1)).toInt())
            if (level < 1) { g.alpha[k] = 0f; g.tone[k] = 0 } else g.ch[k] = ramp[level]
        }
    }

    private fun glyphClass(x: Int, y: Int, n: Int): Int {
        if (n < 2) return 0
        val a = if (vnoise(x * 0.085f + 21f, y * 0.13f + 9f, 1) > 0.5f) 1 else 0
        val b = if (vnoise(x * 0.085f + 63f, y * 0.13f + 40f, 2) > 0.5f) 2 else 0
        return (a + b) % n
    }

    private companion object {
        const val GAMMA = 0.72f
        const val FLOOR = 0.035f
        const val KNEE = 0.2f
        val TONES = Tone.values()
    }
}
