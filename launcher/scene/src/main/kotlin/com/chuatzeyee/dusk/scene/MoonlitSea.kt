// moonlit-sea, a piece from ASCII Magic (ascii-magic.com),
// ported from ascii-magic-art (MIT), Copyright (c) 2026 ASCII Magic
package com.chuatzeyee.dusk.scene

import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/** A full moon over a slow sea, its reflection breaking on the swell. */
object MoonlitSea : Scene {
    override val name = "Moonlit sea"
    override val cols = COLS
    override val rows = ROWS
    override val credit = "ASCII Magic"

    private const val COLS = 96
    private const val ROWS = 36
    private const val HORIZON = 20                       // floor(rows * 0.56)
    private const val MX = COLS * 0.66
    private const val MY = ROWS * 0.25
    private const val MR = 6.5
    private const val STARS = 55
    private const val SHADE = " ░▒▓█"

    // Palette: sky 0..9, sea 10..19, moon 20..23, star 24 (the piece's key "o").
    private const val SEA = 10
    private const val MOON = 20
    private const val STAR = 24

    private val art by lazy { Art() }

    /** The cache is scratch that every frame rewrites in full, so the frame depends on t alone. */
    @Synchronized
    override fun frame(g: Grid, t: Float) {
        art.draw(t.toDouble())
        art.grid.flush(g)
        art.fillBehindStars(g)
    }

    private fun palette(): IntArray =
        Magic.gradient(listOf("#0e1838", "#24396e", "#4a6aa8", "#8aa6d6"), 10) +
            Magic.gradient(listOf("#071226", "#123063", "#2c5a9a", "#6b93cc"), 10) +
            Magic.gradient(listOf("#f7e7a8", "#fff8e0"), 4) +
            intArrayOf(0xdfe8ff)

    private fun shade(v: Double): Char = SHADE[1 + min(3, floor(v * 4).toInt())]

    private class Art {
        private val colours = palette()
        val grid = MagicGrid(COLS, ROWS, colours)

        // The sky each star covers this frame as 0xAARRGGBB, or 0 when the star is out.
        private val starUnder = IntArray(STARS)
        private val starX = IntArray(STARS)
        private val starY = IntArray(STARS)
        private val starPhase = DoubleArray(STARS)

        init {
            val r = MagicRng(7)
            for (i in 0 until STARS) {
                starX[i] = floor(r.next() * COLS).toInt()
                starY[i] = floor(r.next() * (HORIZON - 6)).toInt()
                starPhase[i] = r.next() * 6.28
            }
        }

        fun draw(t: Double) {
            grid.clear()
            sky(t)
            stars(t)
            moon()
            sea(t)
        }

        /** A gradient lit around the moon, with slow cloud bands. */
        private fun sky(t: Double) {
            for (y in 0 until HORIZON) for (x in 0 until COLS) {
                val glow = exp(-hypot((x - MX) / 2, y - MY) / 9)
                val cloud = Magic.fbm(x * 0.035 + t * 0.04, y * 0.16, 4)
                val v = Magic.clamp(0.25 + (y.toDouble() / HORIZON) * 0.35 + glow * 0.5 + (cloud - 0.5) * 0.6)
                grid.set(x, y, shade(v), min(9, floor(v * 10).toInt()))
            }
        }

        private fun stars(t: Double) {
            for (s in 0 until STARS) {
                val tw = sin(t * 1.6 + starPhase[s])
                starUnder[s] = if (tw > 0) skyAt(starX[s], starY[s]) else 0
                if (tw > 0) grid.set(starX[s], starY[s], if (tw > 0.75) '*' else '·', STAR)
            }
        }

        /** The sky cell at x, y as a fill: its colour at the strength of its shade block. */
        private fun skyAt(x: Int, y: Int): Int {
            val strength = SHADE.indexOf(grid.get(x, y))
            val k = grid.co[x + y * COLS]
            return if (strength < 1 || k !in colours.indices) 0 else ((strength * 255 / 4) shl 24) or colours[k]
        }

        /**
         * Not in the original: a star's character replaces the sky's shade block, which here would
         * leave a dark hole in the lit sky, so the sky it covers is filled in behind it.
         */
        fun fillBehindStars(g: Grid) {
            for (s in 0 until STARS) {
                val c = grid.get(starX[s], starY[s])
                if (starUnder[s] != 0 && (c == '*' || c == '·')) g.fill(starX[s], starY[s], starUnder[s])
            }
        }

        /** The moon, with a soft limb. A crater on the very rim takes key 19, as the original's sum does. */
        private fun moon() {
            for (y in 0 until HORIZON) for (x in 0 until COLS) {
                val d = hypot((x - MX) / MR, (y - MY) / (MR * 0.5))
                if (d >= 1) continue
                val crater = Magic.fbm(x * 0.4, y * 0.8, 2) > 0.62
                grid.set(x, y, if (crater) '▓' else '█', MOON + min(3, floor((1 - d) * 4 + (if (crater) -1 else 0)).toInt()))
            }
        }

        /** Moving swell, darker with depth, a broken moon path down the middle. */
        private fun sea(t: Double) {
            for (y in HORIZON until ROWS) {
                val depth = (y - HORIZON).toDouble() / (ROWS - HORIZON)
                for (x in 0 until COLS) {
                    val w = Magic.fbm(x * 0.07 - t * 0.3, y * 0.6 + t * 0.1, 3)
                    val across = (x - MX) / (4 + depth * 12)
                    val beam = exp(-(across * across))
                    val glint = beam * (0.55 + 0.45 * sin(t * 2.6 + x * 0.6 + y * 1.3)) * (if (w > 0.45) 1.0 else 0.4)
                    if (glint > 0.5) {
                        grid.set(x, y, if (glint > 0.78) '█' else '▓', MOON + (if (glint > 0.78) 3 else 1))
                    } else {
                        val v = Magic.clamp(0.55 - depth * 0.35 + (w - 0.5) * 0.9)
                        grid.set(x, y, shade(v), SEA + min(9, floor(v * 10).toInt()))
                    }
                }
            }
        }
    }
}
