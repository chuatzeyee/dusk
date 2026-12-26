// neon-city-rain, a piece from ASCII Magic (ascii-magic.com),
// ported from ascii-magic-art (MIT), Copyright (c) 2026 ASCII Magic
package com.chuatzeyee.dusk.scene

import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sin

/** A night street of neon signs in the rain, colours smeared across the wet ground. */
object NeonCityRain : Scene {
    override val name = "Neon city rain"
    override val cols = COLS
    override val rows = ROWS
    override val credit = "ASCII Magic"

    private const val COLS = 100
    private const val ROWS = 36
    private const val H = 23                             // the curb row: the city stands above it
    private const val DROPS = 170
    private const val SPLASHES = 40
    private const val NONE = -1

    // Palette groups as the piece's grp(): the offset of each in the palette and its length.
    private const val SKY = 0
    private const val SKY_N = 8
    private const val BACK = 8
    private const val FRONT = 11
    private const val WIN = 14
    private const val NEON = 17
    private const val NEON_N = 4
    private const val STREET = 37
    private const val STREET_N = 6
    private const val RAIN = 43
    private const val CURB = 45

    // The plex face has no small square, so a dark window is a half block instead of "▪".
    private const val DARK_WINDOW = '▄'

    private val SIGN_X = intArrayOf(4, 14, 33, 44, 60, 70, 88, 78)
    private val SIGN_Y = intArrayOf(7, 14, 9, 16, 6, 12, 8, 18)
    private val SIGN_TEXT = arrayOf("BAR", "NOODLES", "HOTEL", "OPEN 24H", "KARAOKE", "CAFE", "RAMEN", "PARKING")
    private val SIGN_UPRIGHT = booleanArrayOf(true, false, true, false, true, false, true, false)
    private val SIGN_COLOUR = intArrayOf(0, 1, 2, 4, 3, 0, 1, 2)

    private val art by lazy { Art() }

    /** The cache is scratch that every frame rewrites in full, so the frame depends on t alone. */
    @Synchronized
    override fun frame(g: Grid, t: Float) {
        art.draw(t.toDouble())
        art.grid.flush(g)
    }

    /** The piece's grp(v): the palette index of value v within a group of n colours at offset o. */
    private fun key(o: Int, n: Int, v: Double): Int = o + if (v <= 0) 0 else if (v >= 1) n - 1 else floor(v * n).toInt()

    /** The piece's own two-integer hash, in 0..1. */
    private fun hash01(a: Int, b: Int): Double {
        var h = (a * 374761393) xor (b * 668265263)
        h = (h xor (h ushr 13)) * 1274126177
        return ((h xor (h ushr 16)).toLong() and 0xFFFFFFFFL) / 4294967296.0
    }

    private fun palette(): IntArray =
        Magic.gradient(listOf("#07061a", "#1a0f36", "#3b1748", "#5c2050"), SKY_N) +
            Magic.gradient(listOf("#121634", "#232a52"), 3) +
            Magic.gradient(listOf("#0a0b1c", "#181a32", "#262844"), 3) +
            intArrayOf(0x5a4a28, 0xffcf6e, 0x9fe8ff) +
            intArrayOf(0x4a1a46, 0xc23aa8, 0xff6fe0, 0xffd6f6) +
            intArrayOf(0x0f3a48, 0x1fb6d0, 0x55f4ff, 0xd8fdff) +
            intArrayOf(0x4a2a10, 0xd07a20, 0xffad45, 0xffe6c0) +
            intArrayOf(0x163e1c, 0x38b84a, 0x7dff8a, 0xe0ffe2) +
            intArrayOf(0x4a1018, 0xc8283c, 0xff5a6e, 0xffd2d8) +
            Magic.gradient(listOf("#06070f", "#0e1122", "#1a1e36", "#2a3050"), STREET_N) +
            intArrayOf(0x5d6a94, 0xa9b8e0) +
            intArrayOf(0x3a3f5c, 0x6a7092)

    private fun signW(id: Int): Int = if (SIGN_UPRIGHT[id]) 3 else SIGN_TEXT[id].length + 4
    private fun signH(id: Int): Int = if (SIGN_UPRIGHT[id]) SIGN_TEXT[id].length + 2 else 3

    /** The character of a sign's cell: its rounded frame, a letter, or a space for the dark panel. */
    private fun signChar(id: Int, i: Int, j: Int): Char {
        val edgeX = i == 0 || i == signW(id) - 1
        val edgeY = j == 0 || j == signH(id) - 1
        val s = SIGN_TEXT[id]
        return when {
            edgeX && edgeY -> "╭╮╰╯"[(if (i != 0) 1 else 0) + (if (j != 0) 2 else 0)]
            edgeY -> '─'
            edgeX -> '│'
            SIGN_UPRIGHT[id] -> s[j - 1]
            else -> if (i - 2 in s.indices) s[i - 2] else ' '
        }
    }

    private class Art {
        val grid = MagicGrid(COLS, ROWS, palette())

        // The static city: kind 0 sky, 1 back block, 2 front block, 3 window; sub is a window's own number.
        private val kind = ByteArray(COLS * H)
        private val sub = IntArray(COLS * H)
        private val signMask = BooleanArray(COLS * ROWS)
        private val dropX = DoubleArray(DROPS)
        private val dropY = DoubleArray(DROPS)
        private val dropSpeed = DoubleArray(DROPS)
        private val dropBright = IntArray(DROPS)
        private val splashX = IntArray(SPLASHES)
        private val splashY = IntArray(SPLASHES)
        private val splashPhase = DoubleArray(SPLASHES)

        // What each city cell throws onto the wet street this frame: a palette index (or NONE) and a shade.
        private val litK = IntArray(COLS * H)
        private val litC = CharArray(COLS * H)

        init {
            val r = MagicRng(23)
            backBlocks(r)
            frontBlocks(r)
            for (d in 0 until DROPS) {
                dropX[d] = r.next() * COLS
                dropY[d] = r.next() * ROWS
                dropSpeed[d] = 22 + r.next() * 14
                dropBright[d] = if (r.next() < 0.3) 1 else 0
            }
            for (s in 0 until SPLASHES) {
                splashX[s] = floor(r.next() * COLS).toInt()
                splashY[s] = H + 1 + floor(r.next() * (ROWS - H - 1)).toInt()
                splashPhase[s] = r.next()
            }
            for (id in SIGN_X.indices) for (j in 0 until signH(id)) for (i in 0 until signW(id)) {
                val x = SIGN_X[id] + i
                val y = SIGN_Y[id] + j
                if (x in 0 until COLS && y in 0 until ROWS) signMask[x + y * COLS] = true
            }
        }

        private fun backBlocks(r: MagicRng) {
            var x = 0
            while (x < COLS) {
                val w = 5 + floor(r.next() * 9).toInt()
                val top = 2 + floor(r.next() * 8).toInt()
                for (i in x until min(COLS, x + w)) for (y in top until H) {
                    kind[i + y * COLS] = 1
                    if ((i - x) % 3 == 1 && y % 2 == 0 && y > top) window(i, y, 100 + floor(r.next() * 1000).toInt())
                }
                x += w
            }
        }

        private fun frontBlocks(r: MagicRng) {
            var x = 0
            while (x < COLS) {
                val w = 8 + floor(r.next() * 12).toInt()
                val top = 6 + floor(r.next() * 9).toInt()
                if (r.next() < 0.25) { x += 3; continue }
                for (i in x until min(COLS, x + w)) for (y in top until H) {
                    kind[i + y * COLS] = 2
                    val inner = i - x > 0 && i - x < w - 1
                    if ((i - x) % 3 != 0 && y % 3 != 0 && y > top && inner) window(i, y, floor(r.next() * 1000).toInt())
                }
                x += w
            }
        }

        private fun window(x: Int, y: Int, number: Int) {
            kind[x + y * COLS] = 3
            sub[x + y * COLS] = number
        }

        fun draw(t: Double) {
            grid.clear()
            city(t)
            val tick = floor(t * 6).toInt()
            for (id in SIGN_X.indices) sign(id, t, tick)
            for (x in 0 until COLS) grid.set(x, H, if (x % 6 == 0) '┴' else '─', CURB + 1)
            street(t)
            rain(t)
            splashes(t)
        }

        private fun city(t: Double) {
            for (y in 0 until H) for (x in 0 until COLS) {
                val i = x + y * COLS
                litK[i] = NONE
                when (kind[i].toInt()) {
                    0 -> {
                        val v = Magic.clamp(y.toDouble() / H + (Magic.fbm(x * 0.04 + t * 0.05, y * 0.2, 3, 2) - 0.5) * 0.5)
                        grid.set(x, y, if (v > 0.55) '▒' else '░', key(SKY, SKY_N, v))
                    }
                    1 -> grid.set(x, y, '▓', BACK + (if ((x * 7 + y) % 5 == 0) 2 else 0))
                    2 -> grid.set(x, y, '█', FRONT)
                    else -> windowCell(x, y, i, t)
                }
            }
        }

        /** A window is lit or dark by a hash of its number and a slow clock, so it is a function of t. */
        private fun windowCell(x: Int, y: Int, i: Int, t: Double) {
            val s = sub[i]
            val on = hash01(s, floor(t * 0.4 + s * 0.01).toInt()) > 0.45
            val k = WIN + if (!on) 0 else if (s % 4 == 0) 2 else 1
            grid.set(x, y, if (on) '█' else DARK_WINDOW, k)
            if (on) { litK[i] = k; litC[i] = '░' }
        }

        /** A neon sign with its glow and the odd flicker. */
        private fun sign(id: Int, t: Double, tick: Int) {
            val lit = hash01(id + 7, tick) >= 0.06
            val pulse = 0.5 + 0.5 * sin(t * 2 + id)
            val col = NEON + SIGN_COLOUR[id] * NEON_N
            val w = signW(id)
            val h = signH(id)
            if (lit) glow(id, w, h, col)
            for (j in 0 until h) for (i in 0 until w) {
                val x = SIGN_X[id] + i
                val y = SIGN_Y[id] + j
                if (x >= COLS || y >= H) continue
                val c = signChar(id, i, j)
                if (c == ' ') { grid.set(x, y, '█', col); continue }
                val edge = i == 0 || i == w - 1 || j == 0 || j == h - 1
                grid.set(x, y, c, if (lit) key(col, NEON_N, if (edge) 0.5 + pulse * 0.25 else 0.99) else col)
                litK[x + y * COLS] = if (lit) key(col, NEON_N, 0.6) else col
                litC[x + y * COLS] = '▒'
            }
        }

        private fun glow(id: Int, w: Int, h: Int, col: Int) {
            for (j in -2 until h + 2) for (i in -3 until w + 3) {
                val x = SIGN_X[id] + i
                val y = SIGN_Y[id] + j
                if (x < 0 || x >= COLS || y < 0 || y >= H) continue
                if (i < 0 || j < 0 || i >= w || j >= h) {
                    grid.set(x, y, '▒', col)
                    litK[x + y * COLS] = col
                    litC[x + y * COLS] = '░'
                }
            }
        }

        /** The wet street mirrors the lights above. */
        private fun street(t: Double) {
            for (y in H + 1 until ROWS) {
                val d = (y - H).toDouble() / (ROWS - H)
                val sy = 2 * H - y + floor(d * 2).toInt()
                for (x in 0 until COLS) {
                    val sx = x + Math.round(sin(y * 1.9 + t * 4 + x * 0.15) * (0.5 + d * 1.5)).toInt()
                    val n = Magic.noise2(x * 0.15, y * 0.9 + t * 2, 4)
                    val src = if (sy in 0 until H && sx in 0 until COLS) sx + sy * COLS else NONE
                    val k = if (src == NONE) NONE else litK[src]
                    if (k != NONE && n > 0.25) {
                        grid.set(x, y, if (n <= 0.6) '░' else if (litC[src] == '▒') '▓' else '▒', k)
                    } else {
                        val v = Magic.clamp(0.2 + d * 0.5 + (n - 0.5) * 0.6)
                        grid.set(x, y, if (v > 0.5) '▓' else '▒', key(STREET, STREET_N, v))
                    }
                }
            }
        }

        private fun onSign(x: Double, y: Double): Boolean {
            val xi = floor(x).toInt()
            val yi = floor(y).toInt()
            return xi in 0 until COLS && yi in 0 until ROWS && signMask[xi + yi * COLS]
        }

        /** Each drop's place is the piece's own closed form of t: its start, its speed and a wrap. */
        private fun rain(t: Double) {
            for (d in 0 until DROPS) {
                val y = ((dropY[d] + t * dropSpeed[d]) % (ROWS + 4)) - 2
                val x = ((dropX[d] + y * 0.35) % COLS + COLS) % COLS
                if (onSign(x, y)) continue
                grid.set(x, y, '/', RAIN + dropBright[d])
                if (dropBright[d] == 1 && !onSign(x - 0.35, y - 1)) grid.set(x - 0.35, y - 1, '/', RAIN)
            }
        }

        private fun splashes(t: Double) {
            for (s in 0 until SPLASHES) {
                val f = (t * 1.3 + splashPhase[s]) % 1
                if (f < 0.25) grid.set(splashX[s], splashY[s], if (f < 0.12) '°' else '·', RAIN + 1)
            }
        }
    }
}
