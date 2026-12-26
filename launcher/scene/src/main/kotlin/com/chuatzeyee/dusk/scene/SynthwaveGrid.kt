// synthwave-grid, a piece from ASCII Magic (ascii-magic.com),
// ported from ascii-magic-art (MIT), Copyright (c) 2026 ASCII Magic
package com.chuatzeyee.dusk.scene

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** A neon grid rushing toward a striped sunset sun on the horizon. */
object SynthwaveGrid : Scene {
    override val name = "Synthwave grid"
    override val cols = 96
    override val rows = 34
    override val credit = "ASCII Magic"

    private const val HOR = 17                 // floor(rows * 0.5)
    private const val CX = 48.0                // cols / 2
    private const val SUN_Y = HOR - 1
    private const val SUN_R = 15
    private const val STARS = 40

    // Palette offsets: sky 0-13, sun 14-21, ground 22-25, lines 26-31, hills 32-33, stars 34.
    private const val SUN = 14
    private const val GROUND = 22
    private const val LINE = 26
    private const val HILL = 32
    private const val STAR = 34

    private val palette: IntArray =
        Magic.gradient(listOf("#0b0221", "#2b0752", "#6a0f7a", "#c2217a", "#ff6a4d"), 14) +
            Magic.gradient(listOf("#ff2f7e", "#ff7b3d", "#ffd23f", "#fff3a0"), 8) +
            Magic.gradient(listOf("#160430", "#2a0a4c", "#41106a"), 4) +
            Magic.gradient(listOf("#6a1fb0", "#b43cff", "#ff3fd0", "#ff8ae8"), 6) +
            Magic.gradient(listOf("#12052a", "#2a0d55"), 2) +
            intArrayOf(0xffe9ff)

    private class Layout {
        val grid = MagicGrid(cols, rows, palette)
        val starX = IntArray(STARS)
        val starY = IntArray(STARS)
        val starPh = DoubleArray(STARS)

        /** The hill's height in cells at each column, already rounded as the piece rounds it. */
        val hill = IntArray(cols)

        init {
            val r = MagicRng(9)
            for (i in 0 until STARS) {
                starX[i] = floor(r.next() * cols).toInt()
                starY[i] = floor(r.next() * (HOR - 8)).toInt()
                starPh[i] = r.next() * 6.28
            }
            for (x in 0 until cols) {
                val d = abs(x - CX) / CX
                hill[x] = Math.round(max(0.0, 1.5 + 3.2 * d * (0.6 + 0.4 * sin(x * 0.31) * sin(x * 0.07 + 1)))).toInt()
            }
        }
    }

    private val layout by lazy { Layout() }

    /** Pure in t: the one MagicGrid is scratch, wholly rewritten each frame, hence the lock. */
    @Synchronized
    override fun frame(g: Grid, t: Float) {
        val l = layout
        val m = l.grid
        val time = t.toDouble()
        m.clear()
        sky(m)
        stars(m, l, time)
        sun(m, time)
        hills(m, l)
        ground(m, time)
        rays(m)
        m.flush(g)
    }

    private fun sky(m: MagicGrid) {
        for (y in 0 until HOR) {
            val v = y.toDouble() / HOR
            val c = if (v > 0.7) '▒' else '░'
            val k = min(13, floor(v * 14).toInt())
            for (x in 0 until cols) m.set(x, y, c, k)
        }
    }

    private fun stars(m: MagicGrid, l: Layout, t: Double) {
        for (i in 0 until STARS) {
            val s = sin(t * 1.8 + l.starPh[i])
            if (s > -0.2) m.set(l.starX[i], l.starY[i], if (s > 0.7) '+' else '·', STAR)
        }
    }

    /** The sun with the classic horizontal slices, which step down three times a second. */
    private fun sun(m: MagicGrid, t: Double) {
        val shift = floor(t * 3).toInt()
        for (y in SUN_Y - SUN_R..SUN_Y) {
            val h = (SUN_Y - y) / (SUN_R * 0.5)
            val gapH = (1 - h) * 0.9
            if (h < 0.75 && (y + shift) % 3 == 0 && gapH > 0.2) continue
            val k = SUN + min(7, floor(h * 8).toInt())
            for (x in 0 until cols) {
                val dx = (x - CX) / SUN_R
                val dy = (y - SUN_Y) / (SUN_R * 0.5)
                val d = dx * dx + dy * dy
                if (d <= 1) m.set(x, y, if (d > 0.85) '▓' else '█', k)
            }
        }
    }

    private fun hills(m: MagicGrid, l: Layout) {
        for (x in 0 until cols) {
            val hh = l.hill[x]
            for (k in 0 until hh) m.set(x, HOR - 1 - k, if (k == hh - 1) '▄' else '█', if (k == hh - 1) HILL + 1 else HILL)
        }
    }

    /** The ground, and the rows that hold one of the grid's horizontal lines as it rushes in. */
    private fun ground(m: MagicGrid, t: Double) {
        val camZ = t * 1.6
        for (y in HOR until rows) {
            val depth = Magic.clamp((y - HOR).toDouble() / (rows - HOR))
            if (y - HOR < 2) {
                for (x in 0 until cols) m.set(x, y, if (y == HOR) '▀' else '─', if (y == HOR) LINE + 5 else LINE + 3)
                continue
            }
            val z0 = 8 / (y - HOR + 0.5)
            val z1 = 8 / (y - HOR + 1.5)
            val lineZ = floor(2 * (z0 + camZ)) != floor(2 * (z1 + camZ))
            val c = if (lineZ) '─' else if (depth < 0.3) '▒' else '░'
            val k = if (lineZ) LINE + lineStep(0.3 + depth * 0.9) else GROUND + min(3, floor((1 - depth) * 3.5).toInt())
            for (x in 0 until cols) m.set(x, y, c, k)
        }
    }

    private fun lineStep(v: Double): Int = min(5, floor(Magic.clamp(v) * 6).toInt())

    private fun kAt(y: Double): Double = (8 / (y - HOR + 0.5)) * 20 / cols

    /** Lines toward the vanishing point, drawn row by row, dropped where they crowd. */
    private fun rays(m: MagicGrid) {
        for (ray in -24..24) for (y in HOR + 2 until rows) {
            val sp = 1 / kAt(y + 0.5)
            if (sp < 3 && ray != 0) continue
            val xa = CX + ray / kAt(y.toDouble())
            val xb = CX + ray / kAt(y + 1.0)
            if (Math.round(max(xa, xb)) < 0 || Math.round(min(xa, xb)) >= cols) continue
            val slope = xb - xa
            val c = if (abs(slope) < 0.7) '│' else if (slope < 0) '╱' else '╲'
            val depth = Magic.clamp((y - HOR).toDouble() / (rows - HOR))
            val x = Math.round((xa + xb) / 2).toInt()
            m.set(x, y, if (m.get(x, y) == '─') '┼' else c, LINE + lineStep(0.35 + depth * 0.8))
        }
    }
}
