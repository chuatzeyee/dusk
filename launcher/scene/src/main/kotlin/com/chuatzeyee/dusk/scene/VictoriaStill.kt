// victoria-harbour-junk, a piece from ASCII Magic (ascii-magic.com),
// ported from ascii-magic-art (MIT), Copyright (c) 2026 ASCII Magic
package com.chuatzeyee.dusk.scene

import com.chuatzeyee.dusk.scene.Magic.clamp
import com.chuatzeyee.dusk.scene.Magic.fbm
import com.chuatzeyee.dusk.scene.Magic.noise2
import com.chuatzeyee.dusk.scene.MagicPaint.hash
import com.chuatzeyee.dusk.scene.MagicPaint.hex
import com.chuatzeyee.dusk.scene.MagicPaint.mix
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.pow

/** The still part of [VictoriaHarbourJunk], painted once, far to near. */
internal object VictoriaStill {
    private const val W = 192
    private const val H = 108
    private const val HZ = 75
    private const val MOON_X = 164
    private const val MOON_Y = 15
    private const val MOON_R = 5
    private const val SKY = 0
    private const val PEAK = 1
    private const val CITY = 2
    private const val WATER = 3

    private val WINDOWS = arrayOf(hex("#d0b078"), hex("#a88a60"), hex("#8098c8"), hex("#5a70a0"))
    private val GLASS_LINE = hex("#9aa6d0")
    private val GLASS_PANE = hex("#6a80b0")
    private val STEEL = hex("#20264a")

    fun paint(): MagicCanvas {
        val cv = MagicCanvas(W, H)
        sky(cv)
        peak(cv)
        skyline(cv)
        glassTower(cv)
        val quay = hex("#d0b078")
        val quayDark = hex("#181c38")
        for (x in 0 until W) cv.put(x, HZ - 1, if (x % 3 == 0) quay else quayDark, CITY)
        water(cv)
        reflections(cv)
        moonPath(cv)
        cv.freeze()
        return cv
    }

    /** Night sky with the city's glow low down, and the moon in its halo. */
    private fun sky(cv: MagicCanvas) {
        val ramp = MagicRamp(
            0.0 to "#3a4a9a", 0.25 to "#4a5aa8", 0.45 to "#5a6ab4", 0.6 to "#7076bc",
            0.72 to "#8a80c0", 0.85 to "#a88cc4", 1.0 to "#c098c0",
        )
        val halo = hex("#8a94d0")
        val moon = hex("#fff6e0")
        val rim = hex("#ece0c4")
        for (y in 0 until HZ) for (x in 0 until W) {
            val d = hypot((x - MOON_X).toDouble(), (y - MOON_Y).toDouble())
            var c = mix(ramp.at(y.toDouble() / HZ), halo, clamp(1 - (d - MOON_R) / 20) * 0.6)
            if (d < MOON_R) c = if (d < MOON_R - 1.2) moon else rim
            cv.put(x, y, c, SKY)
        }
    }

    private fun ridge(x: Int): Double =
        50 - 22 * exp(-((x - 66) / 34.0).pow(2)) - 10 * exp(-((x - 140) / 26.0).pow(2)) - 3 * fbm(x / 8.0, 2.0, 3, 6)

    /** A dark ridge behind the city, with a few lights up its slopes. */
    private fun peak(cv: MagicCanvas) {
        val crest = hex("#424a88")
        val slope = hex("#2e3670")
        val slopeLit = hex("#363e7a")
        for (x in 0 until W) for (y in floor(ridge(x)).toInt() until HZ) {
            cv.put(x, y, if (y < ridge(x) + 1) crest else if (fbm(x / 3.0, y / 3.0, 2, 8) > 0.6) slopeLit else slope, PEAK)
        }
        val warm = hex("#b89a6a")
        val cool = hex("#6a80b0")
        for (i in 0 until 70) {
            val x = floor(hash(i, 1) * W).toInt()
            val y = floor(ridge(x) + 3 + hash(i, 2) * 14).toInt()
            if (y < HZ) cv.put(x, y, if (hash(i, 3) < 0.6) warm else cool, PEAK)
        }
    }

    /** The tower skyline along the waterfront, back row first, then the tall tower on the right. */
    private fun skyline(cv: MagicCanvas) {
        var x = -2
        var i = 0
        while (x < W) {
            val w = 4 + floor(hash(i, 11) * 6).toInt()
            val h = 14 + floor(hash(i, 12) * 22 + 10 * exp(-((x - 96) / 50.0).pow(2))).toInt()
            tower(cv, x, w, h, i + 100, true)
            x += w
            i++
        }
        x = -1
        i = 0
        while (x < W) {
            val w = 5 + floor(hash(i, 21) * 8).toInt()
            tower(cv, x, w, 8 + floor(hash(i, 22) * 18).toInt(), i, false)
            x += w + 1
            i++
        }
        tower(cv, 150, 9, 58, 777, false)
        for (y in HZ - 62 until HZ - 58) for (tx in 152 until 157) cv.put(tx, y, STEEL, CITY)
    }

    private val WALL = hex("#141834")
    private val WALL_MID = hex("#1e2444")
    private val WALL_BACK_EDGE = hex("#2a3056")
    private val NEON_PINK = hex("#d05a98")
    private val NEON_TEAL = hex("#40b0c0")

    private fun tower(cv: MagicCanvas, x0: Int, w: Int, h: Int, seed: Int, back: Boolean) {
        val top = HZ - h
        val edge = if (back) WALL_BACK_EDGE else WALL_MID
        val face = if (back) WALL_MID else WALL
        for (y in top until HZ) for (x in x0 until x0 + w) cv.put(x, y, if (x == x0) edge else face, CITY)
        val cool = if (hash(seed, 4) < 0.4) 2 else 0
        val gx = if (hash(seed, 5) < 0.5) 2 else 3
        val lit = if (back) 0.35 else 0.55
        for (y in top + 2 until HZ - 1 step 2) for (x in x0 + 1 until x0 + w - 1 step gx) {
            if (hash(x * 13 + seed, y) < lit) cv.put(x, y, WINDOWS[cool + (if (hash(x, y * 3) < 0.6) 0 else 1)], CITY)
        }
        if (hash(seed, 6) < 0.25 && w > 4) {
            val sign = if (hash(seed, 7) < 0.5) NEON_PINK else NEON_TEAL
            for (y in top + 3 until top + 3 + min(14, h - 6)) cv.put(x0 + w - 2, y, sign, CITY)
        }
    }

    private val ROOF_STEP = doubleArrayOf(10.0, 0.0, 5.0, 16.0)
    private val ROOF_SLANT = doubleArrayOf(1.2, -0.8, 1.0, -1.0)

    /** The faceted glass tower in the middle: a stepped slanted roofline over a diagonal lattice. */
    private fun glassTower(cv: MagicCanvas) {
        val bx = 88
        val bw = 14
        val bt = HZ - 54
        val left = bx - bw / 2
        val dark = hex("#10142c")
        for (y in bt until HZ) {
            for (x in left until bx + bw / 2) {
                val q = floor((x - left) / (bw / 4.0)).toInt()
                val roof = bt + ROOF_STEP[q] + ((x - left) % (bw / 4.0)) * ROOF_SLANT[q]
                if (y < roof) continue
                val u = ((x - left) + (y - bt) * 0.6) % 8
                val v = ((x - left) - (y - bt) * 0.6 + 80) % 8
                cv.put(x, y, if (u < 0.9 || v < 0.9) GLASS_LINE else if ((x + y) % 3 == 0) GLASS_PANE else dark, CITY)
            }
            if ((y - bt).toDouble() / (HZ - bt) < 0.02) cv.put(bx - 2, y - 6, GLASS_LINE, CITY)
        }
        for (j in 1 until 8) {
            cv.put(bx - 1, bt - j, STEEL, CITY)
            cv.put(bx + 1, bt - j + 2, STEEL, CITY)
        }
    }

    private fun water(cv: MagicCanvas) {
        val ramp = MagicRamp(0.0 to "#5e64a4", 0.15 to "#46528e", 0.45 to "#34407a", 0.8 to "#283468", 1.0 to "#1e2858")
        for (y in HZ until H) for (x in 0 until W) cv.put(x, y, ramp.at((y - HZ).toDouble() / (H - HZ)), WATER)
    }

    /** Each column's brightest city light, stretched into the water as a long broken streak. */
    private fun reflections(cv: MagicCanvas) {
        for (x in 0 until W) {
            var best: DoubleArray? = null
            var brightest = 0.0
            for (y in HZ - 30 until HZ) {
                val c = cv.get(x, y)
                val l = c[0] + c[1] + c[2]
                if (cv.layerAt(x, y) == CITY && l > brightest) { brightest = l; best = c }
            }
            val light = best ?: continue
            if (brightest < 300) continue
            for (y in HZ until H) {
                val v = (y - HZ).toDouble() / (H - HZ)
                if (noise2(x * 0.9, y * 0.7, 3) > 0.42 + v * 0.3) cv.add(x, y, light, 0.6 * (1 - v))
            }
        }
    }

    private fun moonPath(cv: MagicCanvas) {
        val glint = hex("#ece0c4")
        for (y in HZ until H) {
            val v = (y - HZ).toDouble() / (H - HZ)
            val w = 1 + v * 4
            var x = floor(MOON_X - w).toInt()
            while (x <= MOON_X + w) {
                if (noise2(x / 2.0, y * 1.1, 9) > 0.5) cv.add(x, y, glint, 0.4 - v * 0.25)
                x++
            }
        }
    }
}
