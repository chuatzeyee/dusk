// The toolbox of ASCII Magic's pieces (lib/kit.js): rng, noise, colour, ramps and the piece's grid,
// ported from ascii-magic-art (MIT), Copyright (c) 2026 ASCII Magic. See ASCII-MAGIC-LICENSE.txt.
package com.chuatzeyee.dusk.scene

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** mulberry32, as kit.js has it: the same seed gives the same numbers as the original piece drew. */
internal class MagicRng(seed: Int = 1) {
    private var a = seed

    /** The next number in 0..1. */
    fun next(): Double {
        a += 0x6d2b79f5
        var t = a
        t = (t xor (t ushr 15)) * (t or 1)
        t = t xor (t + (t xor (t ushr 7)) * (t or 61))
        return ((t xor (t ushr 14)).toLong() and 0xFFFFFFFFL) / 4294967296.0
    }
}

/**
 * kit.js in Kotlin. The arithmetic is kept in doubles and the hash and generator constants are the
 * originals, so a ported piece computes what its author's did.
 */
internal object Magic {
    const val TAU = Math.PI * 2
    const val KEYS = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ"

    const val RAMP_CLASSIC = " .:-=+*#%@"
    const val RAMP_FINE = " .'`^\",:;Il!i><~+_-?][}{1)(|/tfjrxnuvczXYUJCLQ0OZmwqpdbkhao*#MW&8%B@$"
    const val RAMP_DOTS = " .·•●"
    const val RAMP_BLOCKS = " ░▒▓█"
    const val RAMP_SOFT = " .,-~:;=!*#$@"
    const val RAMP_LINES = " -=≡"

    /** Maps 0..1 to a character of a ramp. */
    fun ramp(v: Double, chars: String = RAMP_CLASSIC): Char = chars[max(0, min(chars.length - 1, floor(v * chars.length).toInt()))]

    fun clamp(v: Double, a: Double = 0.0, b: Double = 1.0): Double = if (v < a) a else if (v > b) b else v
    fun lerp(a: Double, b: Double, t: Double): Double = a + (b - a) * t
    fun smooth(t: Double): Double = t * t * (3 - 2 * t)
    fun fract(v: Double): Double = v - floor(v)

    private fun hash2(x: Int, y: Int, s: Int): Double {
        var h = (x.toLong() * 374761393L + y.toLong() * 668265263L + s.toLong() * 2147483647L).toInt()
        h = (h xor (h ushr 13)) * 1274126177
        return ((h xor (h ushr 16)).toLong() and 0xFFFFFFFFL) / 4294967296.0
    }

    /** 2D value noise in 0..1. */
    fun noise2(x: Double, y: Double, seed: Int = 0): Double {
        val xi = floor(x).toInt()
        val yi = floor(y).toInt()
        val xf = smooth(x - xi)
        val yf = smooth(y - yi)
        val a = hash2(xi, yi, seed)
        val b = hash2(xi + 1, yi, seed)
        val c = hash2(xi, yi + 1, seed)
        val d = hash2(xi + 1, yi + 1, seed)
        return lerp(lerp(a, b, xf), lerp(c, d, xf), yf)
    }

    /** Fractal noise, a few octaves of [noise2], in 0..1. */
    fun fbm(x: Double, y: Double, octaves: Int = 4, seed: Int = 0): Double {
        var v = 0.0
        var amp = 0.5
        var f = 1.0
        var norm = 0.0
        for (i in 0 until octaves) {
            v += amp * noise2(x * f, y * f, seed + i * 17)
            norm += amp; amp *= 0.5; f *= 2
        }
        return v / norm
    }

    /** "#rrggbb" to 0xRRGGBB. */
    fun hex(s: String): Int = s.removePrefix("#").toInt(16)

    fun rgb(r: Int, g: Int, b: Int): Int = (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)

    /** h in degrees, s and l in percent, as kit.js's hsl(). */
    fun hsl(h: Double, s: Double, l: Double): Int {
        val hh = ((h % 360) + 360) % 360
        val ss = s / 100
        val ll = l / 100
        val a = ss * min(ll, 1 - ll)
        fun f(n: Int): Int {
            val k = (n + hh / 30) % 12
            return (255 * (ll - a * max(-1.0, min(k - 3, min(9 - k, 1.0))))).roundToInt()
        }
        return rgb(f(0), f(8), f(4))
    }

    /** A gradient of n steps between colour stops ("#rrggbb"), for shading by value. */
    fun gradient(stops: List<String>, n: Int = 10): IntArray {
        val c = stops.map { hex(it) }
        return IntArray(n) { i ->
            val t = i.toDouble() / (n - 1) * (c.size - 1)
            val j = min(c.size - 2, floor(t).toInt())
            val f = t - j
            fun ch(shift: Int) = lerp(((c[j] shr shift) and 255).toDouble(), ((c[j + 1] shr shift) and 255).toDouble(), f).roundToInt()
            rgb(ch(16), ch(8), ch(0))
        }
    }

    /** The index of a palette key ('0'..'9', 'a'..'z', 'A'..'Z'), or -1 for a space: the default ink. */
    fun keyIndex(key: Char): Int = when (key) {
        in '0'..'9' -> key - '0'
        in 'a'..'z' -> 10 + (key - 'a')
        in 'A'..'Z' -> 36 + (key - 'A')
        else -> -1
    }
}

/**
 * A piece's grid, as kit.js's Grid: one character and one palette colour per cell. A piece draws into
 * it exactly as the original does, then [flush] hands the cells to the launcher's [Grid] in full
 * colour. [palette] lists the piece's colours in KEYS order; a cell with no key takes [ink].
 */
internal class MagicGrid(val cols: Int, val rows: Int, private val palette: IntArray, private val ink: Int = 0xD8D4CC) {
    val ch = CharArray(cols * rows) { ' ' }

    /** The palette index of each cell, or -1 for the default ink. */
    val co = IntArray(cols * rows) { -1 }
    val z = FloatArray(cols * rows)

    fun clear(c: Char = ' ') { ch.fill(c); co.fill(-1); z.fill(Float.NEGATIVE_INFINITY) }

    fun inside(x: Int, y: Int): Boolean = x >= 0 && y >= 0 && x < cols && y < rows

    /** Puts a character at x, y in the palette colour of index [k] (see [Magic.keyIndex]); [KEEP] leaves the cell's colour. */
    fun set(x: Int, y: Int, c: Char, k: Int = KEEP) {
        if (!inside(x, y)) return
        val i = x + y * cols
        ch[i] = c
        if (k != KEEP) co[i] = k
    }

    fun set(x: Double, y: Double, c: Char, k: Int = KEEP) = set(floor(x).toInt(), floor(y).toInt(), c, k)

    /** As [set] with the colour given by its palette key character, as the pieces write it. */
    fun setKey(x: Int, y: Int, c: Char, key: Char) = set(x, y, c, Magic.keyIndex(key))

    /** Depth-tested put: only draws when z is nearer (larger) than what is there. */
    fun setZ(x: Int, y: Int, depth: Float, c: Char, k: Int = KEEP) {
        if (!inside(x, y) || depth <= z[x + y * cols]) return
        z[x + y * cols] = depth
        set(x, y, c, k)
    }

    fun get(x: Int, y: Int): Char = if (inside(x, y)) ch[x + y * cols] else ' '

    fun text(x: Int, y: Int, s: String, k: Int = KEEP) { for (i in s.indices) set(x + i, y, s[i], k) }

    /** Writes a block of lines; spaces are transparent unless [solid]. */
    fun block(x: Int, y: Int, lines: Array<String>, k: Int = KEEP, solid: Boolean = false) {
        for (r in lines.indices) for (i in lines[r].indices) if (solid || lines[r][i] != ' ') set(x + i, y + r, lines[r][i], k)
    }

    fun hline(x0: Int, x1: Int, y: Int, c: Char = '─', k: Int = KEEP) { for (x in min(x0, x1)..max(x0, x1)) set(x, y, c, k) }
    fun vline(x: Int, y0: Int, y1: Int, c: Char = '│', k: Int = KEEP) { for (y in min(y0, y1)..max(y0, y1)) set(x, y, c, k) }
    fun fill(x: Int, y: Int, w: Int, h: Int, c: Char = ' ', k: Int = KEEP) { for (j in 0 until h) for (i in 0 until w) set(x + i, y + j, c, k) }

    /** Bresenham line, as kit.js. */
    fun line(xa: Double, ya: Double, xb: Double, yb: Double, c: Char = '*', k: Int = KEEP) {
        var x0 = Math.round(xa).toInt(); var y0 = Math.round(ya).toInt()
        val x1 = Math.round(xb).toInt(); val y1 = Math.round(yb).toInt()
        val dx = abs(x1 - x0); val dy = -abs(y1 - y0)
        val sx = if (x0 < x1) 1 else -1; val sy = if (y0 < y1) 1 else -1
        var e = dx + dy
        for (n in 0 until 4000) {
            set(x0, y0, c, k)
            if (x0 == x1 && y0 == y1) break
            val e2 = 2 * e
            if (e2 >= dy) { e += dy; x0 += sx }
            if (e2 <= dx) { e += dx; y0 += sy }
        }
    }

    /** Ellipse outline, corrected for tall cells when aspect is 0.5. */
    fun circle(cx: Double, cy: Double, r: Double, c: Char = 'o', k: Int = KEEP, aspect: Double = 0.5) {
        val n = max(12, ceil(r * 8).toInt())
        for (i in 0 until n) {
            val a = i.toDouble() / n * Magic.TAU
            set(Math.round(cx + cos(a) * r).toInt(), Math.round(cy + sin(a) * r * aspect).toInt(), c, k)
        }
    }

    /** Hands the frame to the launcher's grid: every cell that holds a character, in its colour. */
    fun flush(g: Grid) {
        val w = min(cols, g.cols)
        val h = min(rows, g.rows)
        g.alpha.fill(0f)          // a cell left blank carries nothing over from the frame before
        for (y in 0 until h) for (x in 0 until w) {
            val i = x + y * cols
            if (ch[i] == ' ') continue
            val k = co[i]
            g.paint(x, y, ch[i], if (k in palette.indices) palette[k] else ink, 1f)
        }
    }

    companion object {
        /** In place of a colour: leave the cell's colour as it is. */
        const val KEEP = Int.MIN_VALUE
    }
}
