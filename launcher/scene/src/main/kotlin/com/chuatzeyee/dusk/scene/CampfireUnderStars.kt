// campfire-under-stars, a piece from ASCII Magic (ascii-magic.com),
// ported from ascii-magic-art (MIT), Copyright (c) 2026 ASCII Magic
package com.chuatzeyee.dusk.scene

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

/** A crackling campfire throwing sparks up toward the milky way, a tent beside it. */
object CampfireUnderStars : Scene {
    override val name = "Campfire under stars"
    override val cols = 100
    override val rows = 36
    override val credit = "ASCII Magic"

    private const val HZ = 24
    private const val FX = 58
    private const val FY = 30
    private const val TX = 24
    private const val TENT_BASE = 32
    private const val TENT_TOP = TENT_BASE - 13
    private const val STARS = 140
    private const val SPARKS = 36

    // Palette offsets, in the order the piece adds its colours.
    private const val SKY = 0
    private const val MW = 6
    private const val STAR = 12
    private const val TREE = 16
    private const val FIRE = 18
    private const val LOG = 28
    private const val GROUND = 31
    private const val TENT = 39

    // The stones are "●" in the original; Plex Mono has no such glyph, so they are "o" here.
    private const val LOGS = "▄██▀▀▄▄  ▄▄▀▀██▄"
    private const val STONES = "o▀▀o▀▀o▀▀o▀▀o▀▀o"

    private val palette: IntArray =
        Magic.gradient(listOf("#02030a", "#070b1e", "#101a36", "#1c2a4e"), 6) +
            Magic.gradient(listOf("#1a1a40", "#3a2e6a", "#6a5a9a", "#a898c8", "#e8e0f8"), 6) +
            intArrayOf(0x6a78a0, 0xc8d4ff, 0xffffff, 0xffe8c0) +
            intArrayOf(0x020306, 0x060a10) +
            Magic.gradient(listOf("#5a0a04", "#b02a08", "#ec5a10", "#ff9a2a", "#ffd25a", "#fff6c0"), 10) +
            intArrayOf(0x2a1608, 0x5a3418, 0x8a5428) +
            Magic.gradient(listOf("#06060a", "#1a120e", "#3a2414", "#6a3e1c", "#a0602a"), 8) +
            Magic.gradient(listOf("#0c0c14", "#2a1e1a", "#6a3a22", "#b0602e"), 5)

    /** Everything the piece builds once in create(), plus the parts of each frame that never depend on t. */
    private class Layout {
        val grid = MagicGrid(cols, rows, palette)
        val starX = IntArray(STARS)
        val starY = IntArray(STARS)
        val starB = DoubleArray(STARS)
        val starPh = DoubleArray(STARS)
        val trees = IntArray(cols)
        val sparkPh = DoubleArray(SPARKS)
        val sparkSp = DoubleArray(SPARKS)
        val sparkOff = DoubleArray(SPARKS)
        val sparkSway = DoubleArray(SPARKS)

        /** exp(-bandD^2) of the milky way band, and whether a dark lane cuts it, per sky cell. */
        val band = DoubleArray(cols * HZ)
        val dark = BooleanArray(cols * HZ)

        /** The fire's reach exp(-d / 14) and the ground's grain, per ground cell. */
        val reach = DoubleArray(cols * (rows - HZ))
        val grain = DoubleArray(cols * (rows - HZ))

        init {
            val r = MagicRng(17)
            for (i in 0 until STARS) {
                starX[i] = floor(r.next() * cols).toInt()
                starY[i] = floor(r.next() * HZ).toInt()
                starB[i] = r.next()
                starPh[i] = r.next() * 6.28
            }
            for (x in 0 until cols) {
                val pine = abs(((x * 0.37) % 1) - 0.5) * 2
                trees[x] = HZ - 1 - Math.round((1 - pine) * (3 + Magic.fbm(x * 0.1, 0.0, 2, 5) * 6)).toInt()
            }
            for (i in 0 until SPARKS) {
                sparkPh[i] = r.next() * 6.28
                sparkSp[i] = 1 + r.next() * 2
                sparkOff[i] = r.next() * 3
                sparkSway[i] = r.next()
            }
            for (y in 0 until HZ) for (x in 0 until cols) {
                val bandD = (y - (x * 0.32 - 4)) / 6
                band[x + y * cols] = exp(-bandD * bandD)
                dark[x + y * cols] = Magic.fbm(x * 0.15, y * 0.4, 3, 9) > 0.62 && abs(bandD) < 0.6
            }
            for (y in HZ until rows) for (x in 0 until cols) {
                val i = x + (y - HZ) * cols
                reach[i] = exp(-hypot((x - FX) / 2.2, (y - FY) * 1.1) / 14)
                grain[i] = Magic.fbm(x * 0.2, y * 0.6, 2, 4)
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
        val flick = 0.85 + 0.15 * sin(time * 13) * sin(time * 7.3)
        m.clear()
        sky(m, l, time)
        stars(m, l, time)
        treeline(m, l)
        ground(m, l, flick)
        tent(m, flick)
        m.text(FX - 6, FY + 1, LOGS, LOG + 1)
        m.text(FX - 7, FY + 2, STONES, GROUND + 3)
        flames(m, time, flick)
        sparks(m, l, time)
        m.flush(g)
    }

    private fun step(v: Double, lo: Int, hi: Int): Int = floor(v).toInt().coerceIn(lo, hi)

    private fun sky(m: MagicGrid, l: Layout, t: Double) {
        for (y in 0 until HZ) for (x in 0 until cols) {
            val n = Magic.fbm(x * 0.08 + t * 0.01, y * 0.2, 4, 3)
            val dust = l.band[x + y * cols] * (0.4 + n)
            if (dust > 0.4 && !l.dark[x + y * cols]) {
                m.set(x, y, if (dust > 1) '▓' else if (dust > 0.7) '▒' else '░', MW + step((dust - 0.3) * 5, 0, 5))
            } else if (n > 0.6) {
                m.set(x, y, '░', SKY + step(y.toDouble() / HZ * 4 + n, 0, 5))
            } else {
                m.set(x, y, '░', SKY)
            }
        }
    }

    private fun stars(m: MagicGrid, l: Layout, t: Double) {
        for (i in 0 until STARS) {
            val b = l.starB[i]
            val tw = 0.5 + 0.5 * sin(t * 2.2 + l.starPh[i])
            val v = b * 0.6 + tw * 0.4
            if (v <= 0.35) continue
            val level = if (v > 0.85) 2 else if (v > 0.6) 1 else 0
            m.set(l.starX[i], l.starY[i], if (level == 2) '*' else if (level == 1) '•' else '·', STAR + level + if (b > 0.97) 1 else 0)
        }
    }

    private fun treeline(m: MagicGrid, l: Layout) {
        for (x in 0 until cols) for (y in l.trees[x] until HZ + 1) m.set(x, y, '█', TREE + if (y > HZ - 2) 1 else 0)
    }

    private fun ground(m: MagicGrid, l: Layout, flick: Double) {
        for (y in HZ until rows) for (x in 0 until cols) {
            val i = x + (y - HZ) * cols
            val v = Magic.clamp(l.reach[i] * flick * 1.15 + (l.grain[i] - 0.5) * 0.25 + (y - HZ) * 0.01)
            m.set(x, y, if (v > 0.6) '▓' else if (v > 0.3) '▒' else '░', GROUND + step(v * 8, 0, 7))
        }
    }

    /** The tent on the left, its fire-facing side glowing. */
    private fun tent(m: MagicGrid, flick: Double) {
        for (y in TENT_TOP..TENT_BASE) {
            val up = y - TENT_TOP
            val hw = up * 1.5
            for (x in Math.round(TX - hw).toInt()..Math.round(TX + hw).toInt()) {
                val side = (x - TX) / max(1.0, hw)
                val v = Magic.clamp(0.25 + side * 0.4 * flick + up * 0.02)
                val door = abs(x - TX) < up * 0.45 && y > TENT_BASE - 7
                val c = if (door) '▒' else if (side > 0.9) '\\' else if (side < -0.9) '/' else '█'
                m.set(x, y, c, if (door) TENT else TENT + step(v * 5, 0, 4))
            }
        }
        m.set(TX, TENT_TOP - 1, '│', TENT + 1)
        m.line(TX + 18.0, TENT_BASE + 1.0, TX + 1.0, TENT_TOP.toDouble(), '·', TENT + 2)
    }

    /** A noisy teardrop that leaps and licks. */
    private fun flames(m: MagicGrid, t: Double, flick: Double) {
        for (y in FY - 14..FY + 1) for (x in FX - 9..FX + 9) {
            val h = (FY + 1 - y) / 15.0
            val width = (1 - h) * 8 * (0.7 + 0.3 * h) + 0.5
            val n = Magic.noise2(x * 0.5, y * 0.45 + t * 6, 3) * 0.6 + Magic.noise2(x * 1.1, y * 0.9 + t * 9, 8) * 0.4
            val e = 1 - abs(x - FX - sin(t * 3 + y * 0.4) * h * 1.5) / width
            val v = e * 1.2 - h * 0.6 + (n - 0.5) * 0.9
            if (v <= 0.05) continue
            m.set(x, y, if (v > 0.7) '█' else if (v > 0.4) '▓' else if (v > 0.2) '▒' else '░', FIRE + step(v * 10 * flick, 0, 9))
        }
    }

    /** Sparks rising and fading into the stars: each one's place is already a closed form of t. */
    private fun sparks(m: MagicGrid, l: Layout, t: Double) {
        for (i in 0 until SPARKS) {
            val ph = l.sparkPh[i]
            val life = (t * 0.35 * l.sparkSp[i] + l.sparkOff[i]) % 1
            val x = FX + sin(ph + t * 1.5) * (1 + life * 6) + (l.sparkSway[i] - 0.5) * life * 14
            val y = FY - 6 - life * 24
            if (sin(t * 20 + ph * 7) <= -0.3) continue
            m.set(x, y, if (life < 0.3) '*' else if (life < 0.7) '•' else '·', FIRE + (9 - floor(life * 8).toInt()).coerceIn(3, 9))
        }
    }
}
