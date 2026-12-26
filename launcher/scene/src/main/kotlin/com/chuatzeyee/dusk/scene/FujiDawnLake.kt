// fuji-dawn-lake, a piece from ASCII Magic (ascii-magic.com),
// ported from ascii-magic-art (MIT), Copyright (c) 2026 ASCII Magic
package com.chuatzeyee.dusk.scene

import com.chuatzeyee.dusk.scene.Magic.clamp
import com.chuatzeyee.dusk.scene.Magic.fbm
import com.chuatzeyee.dusk.scene.Magic.lerp
import com.chuatzeyee.dusk.scene.Magic.noise2
import com.chuatzeyee.dusk.scene.MagicPaint.hex
import com.chuatzeyee.dusk.scene.MagicPaint.mix
import com.chuatzeyee.dusk.scene.MagicPaint.round
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

/**
 * A snow capped volcano at dawn over a still lake. The still picture (sky, sun, mountain, hills, the
 * pine point, the mirrored lake, the near shore) is painted once; each frame adds drifting mist,
 * cranes, ripple lines, a boat poling across and swaying reeds. Shown as two square pixels per cell.
 */
object FujiDawnLake : Scene {
    override val name = "Fuji dawn lake"
    override val cols = W
    override val rows = H / 2
    override val credit = "ASCII Magic"

    private const val W = 192
    private const val H = 108
    private const val HOR = 66
    private const val SKY = 0
    private const val HILL = 1
    private const val MTN = 2
    private const val LAKE = 3
    private const val POINT = 4
    private const val FORE = 5
    private const val REEDS = 20
    private const val RIPPLES = 30
    private const val BOAT_Y = 86

    private val SNOW = hex("#fff2ea")
    private val GOLD = hex("#ffd48a")
    private val DARK = hex("#2a2440")
    private val INK = hex("#110f22")
    private val MIST = hex("#f0c0c8")
    private val MAUVE = hex("#8a6c98")
    private val DEEP = hex("#1f2348")

    private val painting by lazy { FujiStill.paint() }

    /** Where each reed stands, how tall it is and the row of its foot: fixed, so worked out once. */
    private val reedX = DoubleArray(REEDS) { 150 + it * 2.1 + sin(it * 7.1) * 1.5 }
    private val reedH = DoubleArray(REEDS) { 5 + ((it * 37) % 9) + clamp((it - 6) / 14.0) * 6 }
    private val reedFoot = DoubleArray(REEDS) { FujiStill.shore(reedX[it]) + 1 }

    @Synchronized
    override fun frame(g: Grid, t: Float) {
        val cv = painting
        val time = t.toDouble()
        cv.begin()
        mist(cv, time)
        cranes(cv, time)
        ripples(cv, time)
        boat(cv, time)
        reeds(cv, time)
        cv.show(g)
    }

    /** Mist drifting along the mountain foot. */
    private fun mist(cv: MagicCanvas, t: Double) {
        for (y in 50 until HOR) {
            val band = 0.55 * sin((y - 50) / 16.0 * PI)
            for (x in 0 until W) {
                val n = fbm(x / 26.0 - t * 0.05, y / 3.5, 3, 7)
                val a = clamp((n - 0.45) * 2.4) * band
                if (a > 0.03) cv.add(x, y, MIST, a, MTN)
            }
        }
    }

    /** Three cranes crossing, long necks out, slow wingbeats. */
    private fun cranes(cv: MagicCanvas, t: Double) {
        val ct = ((t + 8) % 34) / 34
        val cx = lerp(W + 30.0, -30.0, ct)
        val cy = 9 + sin(ct * 5) * 2
        crane(cv, t, 0, cx, cy)
        crane(cv, t, 1, cx + 11, cy + 4)
        crane(cv, t, 2, cx + 21, cy - 2)
    }

    private fun crane(cv: MagicCanvas, t: Double, k: Int, cx: Double, cy: Double) {
        val x = round(cx)
        val y = round(cy + sin(t * 0.9 + k) * 0.8)
        val tip = round(-5 * sin(t * 3.2 + k * 1.3))
        for (j in -2..3) cv.add(x + j, y, SNOW, 1.0)
        for (j in 3..6) cv.add(x - j, y - (if (j > 5) 1 else 0), SNOW, 1.0)
        cv.add(x - 7, y - 1, GOLD, 1.0)
        cv.add(x + 4, y + 1, DARK, 1.0)
        cv.add(x + 5, y + 1, DARK, 0.8)
        for (j in 0..4) cv.add(round(x + j * 0.5), y + round(tip * j / 4.0), if (j > 2) DARK else SNOW, 1.0)
        cv.add(x - 1, y + round(tip / 3.0), SNOW, 1.0)
    }

    /** Ripple lines moving toward the shore, longer as they come near. */
    private fun ripples(cv: MagicCanvas, t: Double) {
        for (i in 0 until RIPPLES) {
            val u = ((i * 73) % 97) / 97.0
            val p = (((i * 41) % 53) / 53.0 + t * 0.035) % 1
            val y = round(HOR + 2 + (H - HOR - 6) * p.pow(1.5))
            val len = 3 + 22 * p
            val x0 = u * (W + 30) - 15 + sin(t * 0.2 + u * 9) * 4
            val c = if (abs(x0 - FujiStill.SUN_X) < 14 + p * 10) GOLD else MAUVE
            var x = round(x0 - len / 2)
            while (x < x0 + len / 2) {
                cv.add(x, y, c, 0.6, LAKE)
                cv.add(x, y + 1, DEEP, 0.45, LAKE)
                x++
            }
        }
    }

    /** A small boat poling across, with its reflection and wake. */
    private fun boat(cv: MagicCanvas, t: Double) {
        val bx = round(lerp(-24.0, W + 24.0, ((t + 30) % 70) / 70))
        val by = BOAT_Y
        for (j in 1 until 14) {
            cv.add(bx - 12 - j * 1.6, (by + 1 + j / 3).toDouble(), MAUVE, 0.7 - j * 0.04, LAKE)
            cv.add(bx - 12 - j * 1.6, (by - j / 4).toDouble(), MAUVE, 0.5 - j * 0.03, LAKE)
        }
        for (x in -11..11) {
            cv.add(bx + x, by, INK, 1.0)
            if (abs(x) < 10) cv.add(bx + x, by + 1, INK, 1.0)
            if (abs(x) < 8) cv.add(bx + x, by + 2, INK, 1.0)
            cv.add(bx + x, by + 4, INK, 0.45, LAKE)
        }
        cv.add(bx - 12, by - 1, INK, 1.0)
        cv.add(bx + 12, by - 1, INK, 1.0)
        cv.add(bx - 13, by - 2, INK, 1.0)
        for (x in -6..-1) for (y in 1..3) cv.add(bx + x, by - y, INK, 1.0)      // cabin
        boatman(cv, t, bx, by)
    }

    private fun boatman(cv: MagicCanvas, t: Double, bx: Int, by: Int) {
        for (j in 1..7) {
            cv.add(bx + 3, by - j, INK, 1.0)
            if (j < 5) cv.add(bx + 4, by - j, INK, 1.0)
        }
        for (x in 1..6) cv.add(bx + x, by - 8, INK, 1.0)                        // hat
        cv.add(bx + 3, by - 9, INK, 1.0)
        cv.add(bx + 4, by - 9, INK, 1.0)
        val lean = sin(t * 0.8) * 2
        for (j in 0 until 16) cv.add(bx + 5 + lean * (j / 12.0) - j * 0.35, (by - 4 + j).toDouble(), INK, 0.9)   // pole
        for (j in 1..6) cv.add(bx + 2, by + 3 + j, INK, 0.35, LAKE)
    }

    /** Reeds on the right shore swaying in the breeze. */
    private fun reeds(cv: MagicCanvas, t: Double) {
        for (i in 0 until REEDS) {
            val x = reedX[i]
            val h = reedH[i]
            val sway = sin(t * 1.1 + i * 0.61) * 1.6 + sin(t * 0.37 + x * 0.1) * 1.2
            var j = 0
            while (j < h) {
                val k = j / h
                cv.add(x + sway * k * k, reedFoot[i] - j, if (k > 0.8) DARK else INK, 1.0)
                j++
            }
        }
    }
}

/** The still part of [FujiDawnLake], painted once, far to near. */
private object FujiStill {
    private const val W = 192
    private const val H = 108
    private const val HOR = 66
    const val SUN_X = 150
    private const val SUN_Y = 50
    private const val SUN_R = 7
    private const val CX = 88
    private const val PEAK = 16
    private const val SKY = 0
    private const val HILL = 1
    private const val MTN = 2
    private const val LAKE = 3
    private const val POINT = 4
    private const val FORE = 5

    private val PINES = arrayOf(4 to 22, 10 to 26, 16 to 19, 23 to 24, 29 to 15, 35 to 18, 41 to 12, 47 to 9, 53 to 7)

    fun paint(): MagicCanvas {
        val cv = MagicCanvas(W, H)
        sky(cv)
        farHills(cv)
        mountain(cv)
        nearHills(cv)
        lake(cv)
        point(cv)
        pointReflection(cv)
        nearShore(cv)
        sun(cv)
        cv.freeze()
        return cv
    }

    private fun sky(cv: MagicCanvas) {
        val ramp = MagicRamp(
            0.0 to "#4f5a9a", 0.3 to "#6a64a6", 0.52 to "#8a74b0", 0.68 to "#b884b4",
            0.82 to "#e59bb0", 0.93 to "#ffbf96", 1.0 to "#ffdca0",
        )
        val glow = hex("#ffdca0")
        for (y in 0 until HOR) for (x in 0 until W) {
            val d = hypot((x - SUN_X).toDouble(), (y - SUN_Y) * 1.4)
            cv.put(x, y, mix(ramp.at(y.toDouble() / HOR), glow, clamp(1 - d / 48) * 0.6), SKY)
        }
    }

    /** Far hills either side of the mountain, hazy lavender. */
    private fun farHills(cv: MagicCanvas) {
        val top = hex("#7a6aa0")
        val foot = hex("#5c5490")
        for (x in 0 until W) {
            val crest = 57 + 3 * sin(x / 13.0 + 1) + 2.5 * fbm(x / 18.0, 2.0, 3, 4)
            for (y in crest.toInt() until HOR) cv.put(x, y, mix(top, foot, clamp((y - crest) / 8)), HILL)
        }
    }

    private fun mountainTop(x: Int): Double {
        val d = abs(x - CX)
        if (d < 6) return PEAK + (if (d < 2) 1.0 else 0.0)
        val s = clamp((d - 6) / 82.0)
        return PEAK + (HOR - PEAK) * (1 - (1 - s).pow(1.75)) + (if (x < CX) 0.6 else 0.0)
    }

    /** Concave slopes, a notched crater rim, snow fingers. */
    private fun mountain(cv: MagicCanvas) {
        for (x in 0 until W) {
            val lit = clamp((x - CX + 8) / 50.0)
            val snowLine = 31 + 6 * fbm(x / 2.2, 9.0, 3, 21) + 4 * sin(x * 0.9) * sin(x * 0.23) + abs(x - CX) * 0.05
            for (y in mountainTop(x).toInt() until HOR) {
                cv.put(x, y, if (y < snowLine) snow(x, y, lit) else rock(x, y, lit, snowLine), MTN)
            }
        }
    }

    private val SNOW_SHADE = hex("#c7c3e6")
    private val SNOW_LIT = hex("#fff2ea")
    private val SNOW_TINT = hex("#e6dcf0")
    private val ROCK = hex("#565a98")
    private val ROCK_LIT = hex("#8a76ae")
    private val FOOT_HAZE = hex("#857ab4")

    private fun snow(x: Int, y: Int, lit: Double): DoubleArray {
        val n = noise2(x / 1.5, y / 3.0, 5)
        val ridge = if (sin((x - CX) * 0.55 + y * 0.05) > 0.55 && x < CX + 30) 0.25 else 0.0
        return mix(mix(SNOW_SHADE, SNOW_LIT, clamp(lit * 1.3 - ridge + (n - 0.5) * 0.3)), SNOW_TINT, 0.15)
    }

    private fun rock(x: Int, y: Int, lit: Double, snowLine: Double): DoubleArray {
        val k = clamp((y - snowLine) / 26)
        val n = fbm(x / 4.0, y / 4.0, 3, 13)
        val c = mix(ROCK, ROCK_LIT, clamp(lit * 0.9 + (n - 0.5) * 0.4))
        return mix(c, FOOT_HAZE, clamp(k * 0.5) * (1 - lit * 0.5))
    }

    /** Nearer low hills over the mountain foot. */
    private fun nearHills(cv: MagicCanvas) {
        val top = hex("#4a4678")
        val foot = hex("#3e4280")
        for (x in 0 until W) {
            val crest = 62 + 2 * sin(x / 9.0 + 3) + 2 * fbm(x / 10.0, 5.0, 3, 8)
            for (y in crest.toInt() until HOR) cv.put(x, y, mix(top, foot, clamp((y - crest) / 4)), HILL)
        }
    }

    /** The scene mirrored, darker with depth, plus a broken sun path. */
    private fun lake(cv: MagicCanvas) {
        val depth = hex("#2b2f5c")
        val path = hex("#ffd48a")
        for (y in HOR until H) for (x in 0 until W) {
            val sy = maxOf(0, round(HOR - 1 - (y - HOR) * 1.5))
            val k = (y - HOR).toDouble() / (H - HOR)
            var c = mix(cv.get(x, sy), depth, 0.12 + 0.3 * k)
            val sd = abs(x - SUN_X) / (3 + k * 10)
            if (sd < 1 && noise2(x / 6.0, y * 0.8, 3) > 0.45) c = mix(c, path, (1 - sd) * 0.75)
            cv.put(x, y, c, LAKE)
        }
    }

    private fun pointTop(x: Int): Double = 64 - 3 * clamp(1 - x / 60.0) + 0.5 * noise2(x / 3.0, 1.0)

    /** The pine point on the left shore. */
    private fun point(cv: MagicCanvas) {
        val land = hex("#1c1a33")
        val pine = hex("#1e2a3a")
        val pineLit = hex("#2c3a48")
        for (x in 0 until 62) {
            var y = pointTop(x).toInt()
            while (y < 69 - x / 30.0) { cv.put(x, y, land, POINT); y++ }
        }
        for ((px, h) in PINES) {
            val base = pointTop(px)
            for (j in 0 until h) {
                val w = maxOf(0, round((h - j) * 0.28 + (if (j % 3 == 0) 1 else 0)))
                for (x in px - w..px + w) cv.put(x, round(base - j), if (x > px + w - 1 && w > 1) pineLit else pine, POINT)
            }
        }
    }

    private fun pointReflection(cv: MagicCanvas) {
        val ink = hex("#110f22")
        for (x in 0 until 62) for (y in HOR until H) {
            val sy = round(HOR - 1 - (y - HOR) * 1.5) + 2
            if (sy >= 0 && cv.layerAt(x, sy) == POINT) cv.put(x, y, mix(cv.get(x, y), ink, 0.75), LAKE)
        }
    }

    /** The crest of the near shore at the bottom. */
    fun shore(x: Double): Double = 101 + 2 * sin(x / 17) + 1.5 * fbm(x / 6, 7.0, 3, 2) - clamp((x - 150) / 40) * 6

    private fun nearShore(cv: MagicCanvas) {
        val ink = hex("#110f22")
        val dark = hex("#2a2440")
        for (x in 0 until W) for (y in shore(x.toDouble()).toInt() until H) {
            cv.put(x, y, if (fbm(x / 3.0, y / 3.0, 2, 31) > 0.55) dark else ink, FORE)
        }
    }

    /** The sun behind the hills: the piece draws it every frame, but it never moves, so it is painted here. */
    private fun sun(cv: MagicCanvas) {
        val core = hex("#fff8e0")
        val rim = hex("#ffeab0")
        for (y in SUN_Y - SUN_R - 1..SUN_Y + SUN_R) for (x in SUN_X - SUN_R - 1..SUN_X + SUN_R + 1) {
            val d = hypot((x - SUN_X).toDouble(), (y - SUN_Y).toDouble())
            if (d < SUN_R) cv.add(x, y, if (d < SUN_R - 1.5) core else rim, 1.0, SKY)
        }
    }
}
