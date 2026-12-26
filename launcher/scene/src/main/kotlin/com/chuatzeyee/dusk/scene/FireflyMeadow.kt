// fireflies, a piece from ASCII Magic (ascii-magic.com),
// ported from ascii-magic-art (MIT), Copyright (c) 2026 ASCII Magic
package com.chuatzeyee.dusk.scene

import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** A dusk meadow below a treeline, dozens of fireflies drifting and blinking. */
object FireflyMeadow : Scene {
    override val name = "Firefly meadow"
    override val cols = 96
    override val rows = 34
    override val credit = "ASCII Magic"

    private const val MEADOW = 17
    private const val STARS = 30
    private const val FLIES = 48

    // Palette offsets, in the order the piece adds its colours.
    private const val SKY = 0
    private const val TREE = 14
    private const val MEAD = 17
    private const val GLOW = 27
    private const val STAR = 32

    private const val SHADES = " ░▒▓█"
    private const val GRASS = "\"',|/\\"

    // Plex Mono has neither "▲" nor "●": a pointed treetop is a quarter block, a lit firefly an "o".
    private const val TREE_TIP = '▗'
    private const val FLY_BRIGHT = 'o'

    private val palette: IntArray =
        Magic.gradient(listOf("#0c0c2e", "#24184a", "#4c2a62", "#8a3e66", "#d06a52", "#f0a85a"), 14) +
            Magic.gradient(listOf("#030606", "#071210", "#0d1c16"), 3) +
            Magic.gradient(listOf("#050c08", "#0a1a10", "#123018", "#1e4622", "#2e5e2a"), 10) +
            Magic.gradient(listOf("#3a5a1a", "#7a9a20", "#c8e040", "#f4ff9a", "#ffffe0"), 5) +
            intArrayOf(0xe6e0ff)

    private class Layout {
        val grid = MagicGrid(cols, rows, palette)
        val treeTop = IntArray(cols)
        val starX = IntArray(STARS)
        val starY = IntArray(STARS)
        val starPh = DoubleArray(STARS)

        // One firefly per index: home, phase, speed, reach across and up, blink rate and blink phase.
        val x = DoubleArray(FLIES)
        val y = DoubleArray(FLIES)
        val ph = DoubleArray(FLIES)
        val sp = DoubleArray(FLIES)
        val ax = DoubleArray(FLIES)
        val ay = DoubleArray(FLIES)
        val bl = DoubleArray(FLIES)
        val bp = DoubleArray(FLIES)

        init {
            val r = MagicRng(77)
            for (c in 0 until cols) {
                treeTop[c] = 9 + floor(Magic.fbm(c * 0.09, 3.0, 4, 8) * 7 - max(0.0, sin(c * 0.21) * 2)).toInt()
            }
            for (i in 0 until STARS) {
                starX[i] = floor(r.next() * cols).toInt()
                starY[i] = floor(r.next() * 7).toInt()
                starPh[i] = r.next() * Magic.TAU
            }
            for (i in 0 until FLIES) {
                x[i] = r.next() * cols
                y[i] = MEADOW - 6 + r.next() * (rows - MEADOW + 5)
                ph[i] = r.next() * Magic.TAU
                sp[i] = 0.6 + r.next() * 0.9
                ax[i] = 3 + r.next() * 6
                ay[i] = 1 + r.next() * 2
                bl[i] = 1.2 + r.next() * 1.6
                bp[i] = r.next() * Magic.TAU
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
        sky(m, time)
        for (i in 0 until STARS) if (sin(time * 1.1 + l.starPh[i]) > 0) m.set(l.starX[i], l.starY[i], '·', STAR)
        trees(m, l)
        meadow(m, time)
        for (i in 0 until FLIES) fly(m, l, i, time)
        m.flush(g)
    }

    private fun sky(m: MagicGrid, t: Double) {
        for (y in 0 until MEADOW + 2) for (x in 0 until cols) {
            val c = Magic.fbm(x * 0.03 + t * 0.02, y * 0.2, 3, 1)
            val v = Magic.clamp((y.toDouble() / (MEADOW + 2)) * 0.9 + (c - 0.5) * 0.35)
            m.set(x, y, SHADES[1 + min(3, floor(c * 3.5 + 0.5).toInt())], SKY + min(13, floor(v * 14).toInt()))
        }
    }

    private fun trees(m: MagicGrid, l: Layout) {
        for (x in 0 until cols) for (y in l.treeTop[x] until MEADOW + 2) {
            val n = Magic.noise2(x * 0.4, y * 0.6, 2)
            val c = if (y == l.treeTop[x]) (if (n > 0.5) TREE_TIP else '▄') else if (n > 0.7) '▓' else '█'
            m.set(x, y, c, TREE + min(2, floor(n * 3).toInt()))
        }
    }

    private fun meadow(m: MagicGrid, t: Double) {
        for (y in MEADOW until rows) {
            val d = (y - MEADOW).toDouble() / (rows - MEADOW)
            for (x in 0 until cols) {
                val n = Magic.fbm(x * 0.08 - t * 0.05, y * 0.3, 3, 4)
                val v = Magic.clamp(0.15 + d * 0.5 + (n - 0.5) * 0.8)
                val c = if (n > 0.58) grass(x, y, t) else if (v > 0.5) '▓' else '▒'
                m.set(x, y, c, MEAD + min(9, floor(v * 10).toInt()))
            }
        }
    }

    private fun grass(x: Int, y: Int, t: Double): Char {
        val sway = Magic.noise2(x * 0.15 + t * 0.4, y * 0.3, 6)
        return GRASS[floor(sway * 6).toInt() % 6]
    }

    /** One firefly: where it is and how lit are closed forms of t, so nothing is carried between frames. */
    private fun fly(m: MagicGrid, l: Layout, i: Int, t: Double) {
        val sp = l.sp[i]
        val ph = l.ph[i]
        val x = l.x[i] + sin(t * sp * 0.5 + ph) * l.ax[i] + sin(t * sp * 1.3 + ph * 2) * 1.5
        val y = l.y[i] + cos(t * sp * 0.7 + ph) * l.ay[i]
        val on = Magic.clamp((sin(t * l.bl[i] + l.bp[i]) - 0.1) / 0.6)
        val xi = Math.round(x).toInt()
        val yi = Math.round(y).toInt()
        if (on > 0.15) {
            halo(m, xi, yi, on)
            m.set(xi, yi, if (on > 0.6) FLY_BRIGHT else '•', GLOW + if (on > 0.6) 4 else 3)
        } else {
            m.set(xi, yi, '·', GLOW)
        }
    }

    /** Tints the cells around a lit firefly, leaving their characters as they are. */
    private fun halo(m: MagicGrid, xi: Int, yi: Int, on: Double) {
        val radius = 0.8 + on * 1.3
        for (dy in -2..2) for (dx in -5..5) {
            if (dx == 0 && dy == 0 || !m.inside(xi + dx, yi + dy)) continue
            val d = hypot(dx / 2.0, dy.toDouble()) / radius
            if (d >= 1) continue
            val lvl = floor((1 - d) * on * 2.4).toInt()
            if (lvl > 0) m.co[xi + dx + (yi + dy) * cols] = GLOW + min(2, lvl - 1)
        }
    }
}
