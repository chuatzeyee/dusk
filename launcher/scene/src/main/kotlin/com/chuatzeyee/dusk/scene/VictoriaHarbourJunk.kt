// victoria-harbour-junk, a piece from ASCII Magic (ascii-magic.com),
// ported from ascii-magic-art (MIT), Copyright (c) 2026 ASCII Magic
package com.chuatzeyee.dusk.scene

import com.chuatzeyee.dusk.scene.Magic.clamp
import com.chuatzeyee.dusk.scene.MagicPaint.hex
import com.chuatzeyee.dusk.scene.MagicPaint.round
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Hong Kong's harbour at night with a red-sailed junk crossing. The still picture (sky, moon, the
 * peak, the tower skyline, the waterfront lights and their reflections) is painted once; each frame
 * adds drifting cloud, two harbour ferries and the junk. Shown as two square pixels per cell.
 */
object VictoriaHarbourJunk : Scene {
    override val name = "Victoria Harbour junk"
    override val cols = W
    override val rows = H / 2
    override val credit = "ASCII Magic"

    private const val W = 192
    private const val H = 108
    private const val SKY = 0
    private const val WATER = 3

    private val SAIL = hex("#f45a3c")
    private val SAIL_SHADE = hex("#c8402e")
    private val BATTEN = hex("#7a2020")
    private val HULL = hex("#4a2418")
    private val HULL_TOP = hex("#6a3020")
    private val GREEN = hex("#2a7a5a")
    private val GREEN_DEEP = hex("#1e5a44")
    private val WHITE = hex("#c8c8c0")
    private val LAMP = hex("#e8d090")
    private val INK = hex("#0a0c1e")
    private val WAKE = hex("#6a72b4")
    private val CLOUD = hex("#6a72b4")
    private val CLOUD_LIT = hex("#8088c0")

    private val painting by lazy { VictoriaStill.paint() }

    @Synchronized
    override fun frame(g: Grid, t: Float) {
        val cv = painting
        val time = t.toDouble()
        cv.begin()
        cloud(cv, time, 0.1, 0.4, 8.0, 1.4, 0.4)
        cloud(cv, time, 0.5, 0.3, 18.0, 1.2, 0.3)
        cloud(cv, time, 0.85, 0.35, 30.0, 1.6, 0.5)
        farFerry(cv, time)
        nearFerry(cv, time)
        junk(cv, time)
        cv.show(g)
    }

    /** A thin cloud streak drifting left and wrapping: start u, length (of the width), row, thickness, speed. */
    private fun cloud(cv: MagicCanvas, t: Double, u: Double, len: Double, cy: Double, th: Double, sp: Double) {
        val half = len * W / 2
        val span = W * 1.6
        val cx = ((((u * W - t * sp) % span) + span) % span) - W * 0.3
        val x0 = max(0, floor(cx - half).toInt())
        val x1 = min(W.toDouble(), cx + half)
        var y = floor(cy - th * 3).toInt()
        while (y <= cy + th * 3) {
            var x = x0
            while (x < x1) {
                val along = 1 - abs((x - cx) / half)
                val wob = sin(x * 0.09 + cy) * th
                val a = clamp(along * 2.5) * clamp(1 - abs(y - cy - wob) / (th * 1.5 * (0.4 + along)))
                if (a > 0.05) cv.add(x, y, if (a > 0.6) CLOUD_LIT else CLOUD, a * 0.8, SKY)
                x++
            }
            y++
        }
    }

    /** The far ferry heading left. */
    private fun farFerry(cv: MagicCanvas, t: Double) {
        val fx = round(W + 20 - ((t * 2.4 + 30) % (W + 50)))
        val fy = 82
        for (k in 1 until 18) cv.add(fx + 16 + k, fy + 1 + k / 6, WAKE, 0.7 - k / 30.0, WATER)
        for (x in 0 until 16) {
            cv.add(fx + x, fy, GREEN_DEEP, 1.0, WATER)
            if (x in 1 until 15) cv.add(fx + x, fy - 1, GREEN, 1.0, WATER)
        }
        for (x in 2 until 14) {
            cv.add(fx + x, fy - 2, if (x % 2 != 0) LAMP else WHITE, 1.0, WATER)
            cv.add(fx + x, fy - 3, WHITE, 1.0, WATER)
            cv.add(fx + x, fy - 4, if (x % 2 != 0) GREEN else LAMP, 1.0, WATER)
        }
        for (x in 4 until 12) cv.add(fx + x, fy - 5, WHITE, 1.0, WATER)
    }

    /** The near ferry heading right, lower in the frame. */
    private fun nearFerry(cv: MagicCanvas, t: Double) {
        val gx = round(((t * 3.1 + 140) % (W + 60)) - 40)
        val gy = 104
        for (k in 1 until 26) cv.add(gx - k, gy + k / 7, WAKE, 0.7 - k / 40.0, WATER)
        for (x in 0 until 24) {
            cv.add(gx + x, gy, GREEN_DEEP, 1.0, WATER)
            cv.add(gx + x, gy + 1, INK, 1.0, WATER)
            if (x in 1 until 23) cv.add(gx + x, gy - 1, GREEN, 1.0, WATER)
        }
        for (x in 3 until 21) {
            cv.add(gx + x, gy - 2, if (x % 3 != 0) LAMP else WHITE, 1.0, WATER)
            cv.add(gx + x, gy - 3, WHITE, 1.0, WATER)
            cv.add(gx + x, gy - 4, if (x % 3 != 0) LAMP else GREEN, 1.0, WATER)
            cv.add(gx + x, gy - 5, WHITE, 1.0, WATER)
        }
        for (x in 6 until 18) cv.add(gx + x, gy - 6, GREEN, 1.0, WATER)
    }

    /** The junk crossing right to left, sails leaning with the wind. */
    private fun junk(cv: MagicCanvas, t: Double) {
        val jx = round(W + 40 - ((t * 1.8 + 120) % (W + 90)))
        val jy = 96
        val sway = sin(t * 0.6) * 1.2
        for (k in 1 until 30) {
            val sp = k / 6
            cv.add(jx + 18 + k, jy + 1 + sp, WAKE, 0.6 - k / 50.0, WATER)
            cv.add(jx + 18 + k, jy + 1 - min(sp, 1), WAKE, 0.4 - k / 70.0, WATER)
        }
        for (x in -18..20) {
            val rise = if (x > 12) round((x - 12) * 0.5) else if (x < -12) round((-12 - x) * 0.3) else 0
            for (y in 0 until 4 + rise) cv.add(jx + x, jy - y + 1, if (y == 3 + rise) HULL_TOP else HULL, 1.0, WATER)
        }
        for (j in 0 until 30) cv.add(jx, jy - 3 - j, HULL, 1.0, WATER)          // the masts
        for (j in 0 until 20) cv.add(jx - 13, jy - 3 - j, HULL, 1.0, WATER)
        for (j in 0 until 14) cv.add(jx + 13, jy - 3 - j, HULL, 1.0, WATER)
        sail(cv, jx - 13, jy - 4, 18, 9, sway)
        sail(cv, jx, jy - 4, 27, 12, sway)
        sail(cv, jx + 13, jy - 4, 13, 7, sway)
        for (y in 2 until 8) cv.add(jx + 1, jy + y, SAIL_SHADE, 0.35 - y * 0.04, WATER)
    }

    /** One battened sail: a fan with a curved leech, battens every few rows. */
    private fun sail(cv: MagicCanvas, mx: Int, foot: Int, h: Int, w: Int, sway: Double) {
        for (j in 0 until h) {
            val k = j.toDouble() / h
            val head = if (k > 0.85) (1 - k) / 0.15 * 0.6 + 0.4 else 1.0
            val wide = w * (0.55 + 0.45 * sin(PI * (0.2 + 0.8 * k))) * head
            val back = round(wide * 0.25 + sway * k)
            val front = round(wide * 0.75 - sway * k)
            for (x in -back..front) cv.add(mx + x, foot - j, if (j % 4 == 0) BATTEN else if (x < 0) SAIL_SHADE else SAIL, 1.0, WATER)
        }
    }
}
