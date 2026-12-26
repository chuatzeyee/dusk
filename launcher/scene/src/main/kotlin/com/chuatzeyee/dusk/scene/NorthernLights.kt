// northern-lights, a piece from ASCII Magic (ascii-magic.com),
// ported from ascii-magic-art (MIT), Copyright (c) 2026 ASCII Magic
package com.chuatzeyee.dusk.scene

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

/** Aurora curtains rippling over a snowy pine forest and a frozen lake. */
object NorthernLights : Scene {
    override val name = "Northern lights"
    override val cols = COLS
    override val rows = ROWS
    override val credit = "ASCII Magic"

    private const val COLS = 96
    private const val ROWS = 36
    private const val SHORE = 24
    private const val LAKE = 27
    private const val STARS = 70
    private const val SH = "░▒▓█"

    // Palette groups as the piece's grp(): the offset of each in the palette and its length.
    private const val SKY = 0
    private const val SKY_N = 8
    private const val AUR = 8
    private const val AUR_N = 8
    private const val AURTOP = 16
    private const val AURTOP_N = 5
    private const val STAR = 21
    private const val SNOW = 23
    private const val SNOW_N = 6
    private const val PINE = 29
    private const val ICE = 32
    private const val ICE_N = 5
    private const val ICEAUR = 37
    private const val ICEAUR_N = 3

    private val art by lazy { Art() }

    /** The cache is scratch that every frame rewrites in full, so the frame depends on t alone. */
    @Synchronized
    override fun frame(g: Grid, t: Float) {
        art.draw(t.toDouble())
        art.grid.flush(g)
    }

    /** The piece's grp(v): the palette index of value v within a group of n colours at offset o. */
    private fun key(o: Int, n: Int, v: Double): Int = o + if (v <= 0) 0 else if (v >= 1) n - 1 else floor(v * n).toInt()

    private fun sh(v: Double): Char = SH[if (v <= 0) 0 else if (v >= 1) 3 else floor(v * 4).toInt()]

    private fun palette(): IntArray =
        Magic.gradient(listOf("#030614", "#0a1630", "#14385a", "#2a6a72"), SKY_N) +
            Magic.gradient(listOf("#0c3b3a", "#139a6a", "#3cf08e", "#b4ffd2"), AUR_N) +
            Magic.gradient(listOf("#1c2350", "#5a3a8c", "#c06ad0"), AURTOP_N) +
            intArrayOf(0x8fa6c8, 0xf2f6ff) +
            Magic.gradient(listOf("#3a4a6a", "#7d93b8", "#c8d8f0", "#f4f8ff"), SNOW_N) +
            intArrayOf(0x02070c, 0x08141e, 0x3a5a6a) +
            Magic.gradient(listOf("#08142a", "#14284a", "#2a4870"), ICE_N) +
            intArrayOf(0x0f4a44, 0x1f8a66, 0x4cc89a)

    private class Art {
        val grid = MagicGrid(COLS, ROWS, palette())
        private val starX = IntArray(STARS)
        private val starY = IntArray(STARS)
        private val starPhase = DoubleArray(STARS)
        private val treeMask = ByteArray(COLS * ROWS)      // 1 body, 2 snowy edge
        private val skyFade = DoubleArray(SHORE + 1) { (it.toDouble() / SHORE).pow(2.2) * 1.05 }

        // Float, as the piece's Float32Array: the brightest curtain at each cell and how high in it.
        private val aur = FloatArray(COLS * ROWS)
        private val aurH = FloatArray(COLS * ROWS)

        init {
            val r = MagicRng(5)
            for (i in 0 until STARS) {
                starX[i] = floor(r.next() * COLS).toInt()
                starY[i] = floor(r.next() * 20).toInt()
                starPhase[i] = r.next() * Magic.TAU
            }
            // pines along the far shore, tallest in the middle distance
            var x = -2
            while (x < COLS + 2) {
                plantPine(x, 6 + floor(r.next() * 9).toInt() + (if (abs(x - 48) < 14) -2 else 0))
                x += 5 + floor(r.next() * 5).toInt()
            }
        }

        private fun plantPine(px: Int, h: Int) {
            for (j in 0 until h) {
                val y = SHORE - j
                val half = floor((h - j) * 0.38).toInt()
                for (i in -half..half) {
                    val x = px + i
                    if (x < 0 || x >= COLS || y < 0) continue
                    val tier = (h - j) % 3 == 1
                    val snowy = (tier && abs(i) == half && half > 0) || j == h - 1
                    if (treeMask[x + y * COLS].toInt() != 1) treeMask[x + y * COLS] = if (snowy) 2 else 1
                }
            }
        }

        fun draw(t: Double) {
            grid.clear()
            curtains(t)
            sky()
            stars(t)
            shore()
            hills()
            forest()
            lake(t)
            drift()
        }

        /** Three curtains with vertical rays, folding slowly. */
        private fun curtains(t: Double) {
            aur.fill(0f)
            for (c in 0 until 3) for (x in 0 until COLS) {
                val base = 9 + c * 4 + 5 * (Magic.fbm(x * 0.022 + t * 0.05 + c * 9, c * 3 + t * 0.03, 3, c) - 0.5) * 2 +
                    sin(x * 0.07 + t * 0.4 + c * 2) * 2
                val rays = Magic.fbm(x * 0.3 + t * 0.6 * (if (c % 2 != 0) -1 else 1), t * 0.25 + c * 7, 2, 11 + c).pow(1.6) * 2.2
                val str = (0.6 + 0.4 * sin(x * 0.04 - t * 0.3 + c)) * (if (c == 1) 1.0 else 0.75)
                for (y in 0 until SHORE) {
                    val up = base - y
                    val f = if (up >= 0) exp(-up / (5 + c * 1.5)) else exp(up * 1.3)
                    val v = f * rays * str
                    val i = x + y * COLS
                    if (v > aur[i]) { aur[i] = v.toFloat(); aurH[i] = Magic.clamp(up / 10).toFloat() }
                }
            }
        }

        private fun sky() {
            for (y in 0..SHORE) for (x in 0 until COLS) {
                val i = x + y * COLS
                val a = aur[i].toDouble()
                if (a > 0.18) {
                    val k = if (aurH[i] > 0.55) key(AURTOP, AURTOP_N, Magic.clamp(a * 0.9 + 0.1)) else key(AUR, AUR_N, Magic.clamp(a * 0.85))
                    grid.set(x, y, sh(a), k)
                } else {
                    val v = Magic.clamp(skyFade[y] + a * 2)
                    grid.set(x, y, if (v > 0.55) '▒' else '░', if (a > 0.08) AUR else key(SKY, SKY_N, v))
                }
            }
        }

        private fun stars(t: Double) {
            for (s in 0 until STARS) {
                if (aur[starX[s] + starY[s] * COLS] > 0.25) continue
                val tw = sin(t * 2 + starPhase[s])
                grid.set(starX[s], starY[s], if (tw > 0.6) '+' else if (tw > -0.2) '·' else '.', STAR + (if (tw > 0.6) 1 else 0))
            }
        }

        private fun shore() {
            for (y in SHORE until LAKE) for (x in 0 until COLS) {
                val v = Magic.clamp(0.55 + (Magic.noise2(x * 0.2, y.toDouble(), 2) - 0.5) * 0.5 - (y - SHORE) * 0.08)
                grid.set(x, y, sh(0.5 + v * 0.5), key(SNOW, SNOW_N, v))
            }
        }

        /** Snowy hills behind the forest, catching the aurora light. */
        private fun hills() {
            for (x in 0 until COLS) {
                val top = SHORE - 3 - 4 * Magic.fbm(x * 0.04, 2.0, 3, 12)
                val a = aur[x + max(0, floor(top).toInt() - 4) * COLS]
                for (y in ceil(top).toInt() until SHORE) {
                    val v = 0.35 + (y - top) * 0.05 + a * 0.4 + (Magic.noise2(x * 0.3, y.toDouble(), 6) - 0.5) * 0.3
                    grid.set(x, y, '█', key(SNOW, SNOW_N, Magic.clamp(v)))
                }
            }
        }

        private fun forest() {
            for (y in 0..SHORE) for (x in 0 until COLS) {
                val m = treeMask[x + y * COLS].toInt()
                if (m == 2) grid.set(x, y, '▓', PINE + 2)
                else if (m == 1) grid.set(x, y, '█', PINE + (if ((x + y) % 4 == 0) 1 else 0))
            }
        }

        /** The frozen lake: a dim mirror of the sky with ice cracks. */
        private fun lake(t: Double) {
            for (y in LAKE until ROWS) {
                val d = (y - LAKE).toDouble() / (ROWS - LAKE)
                val sy = 2 * LAKE - y - 4
                for (x in 0 until COLS) {
                    val a = if (sy >= 0) aur[x + sy * COLS].toDouble() else 0.0
                    if (abs(Magic.noise2(x * 0.12, y * 0.5, 31) - 0.5) < 0.03) {
                        grid.set(x, y, '─', key(SNOW, SNOW_N, 0.6))
                    } else if (a > 0.25 && Magic.noise2(x * 0.5, y * 2 + t * 0.5, 8) > 0.3) {
                        grid.set(x, y, if (a > 0.6) '▓' else '▒', key(ICEAUR, ICEAUR_N, Magic.clamp(a * 0.8)))
                    } else {
                        val v = Magic.clamp(0.3 + d * 0.5 + (Magic.noise2(x * 0.08, y * 0.6, 17) - 0.5) * 0.6)
                        grid.set(x, y, if (v > 0.6) '▒' else '▓', key(ICE, ICE_N, v))
                    }
                }
            }
        }

        /** Snow drift in the foreground corners. */
        private fun drift() {
            for (x in 0 until COLS) {
                val top = ROWS - 2 - max(0.0, 5 - x * 0.25) - max(0.0, (x - COLS + 20) * 0.25) + Magic.noise2(x * 0.2, 1.0, 3)
                for (y in floor(top).toInt() until ROWS) grid.set(x, y, '█', key(SNOW, SNOW_N, Magic.clamp(0.95 - (y - top) * 0.12)))
            }
        }
    }
}
