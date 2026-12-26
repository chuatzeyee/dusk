// supertree-grove-night, a piece from ASCII Magic (ascii-magic.com),
// ported from ascii-magic-art (MIT), Copyright (c) 2026 ASCII Magic
package com.chuatzeyee.dusk.scene

import com.chuatzeyee.dusk.scene.Magic.clamp
import com.chuatzeyee.dusk.scene.Magic.lerp
import com.chuatzeyee.dusk.scene.MagicPaint.hash
import com.chuatzeyee.dusk.scene.MagicPaint.hex
import com.chuatzeyee.dusk.scene.MagicPaint.mix
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * A grove of tall lit steel supertrees with a skywalk, a city skyline behind and people strolling
 * below. The still picture is painted once; each frame adds the walkers, the figures on the skywalk,
 * a plane and a cloud drifting over the moon. Shown as two square pixels per cell.
 */
object SupertreeGrove : Scene {
    override val name = "Supertree Grove"
    override val cols = W
    override val rows = H / 2
    override val credit = "ASCII Magic"

    private const val W = 192
    private const val H = 108
    private const val GY = 92                 // where the trunks meet the garden
    private const val MX = 26
    private const val MY = 13
    private const val SKY = 1
    private const val CITY = 2
    private const val TREE = 3
    private const val GROUND = 4

    private class Tree(val cx: Int, val top: Int, val r: Int, l0: String, l1: String, l2: String) {
        val bright = hex(l0)
        val mid = hex(l1)
        val deep = hex(l2)
    }

    private val TREES = arrayOf(
        Tree(14, 46, 10, "#70e0e8", "#40b0c8", "#2c84a0"),
        Tree(40, 30, 14, "#c090f0", "#9a68d8", "#7448b0"),
        Tree(76, 12, 21, "#f070b8", "#d04a98", "#a03078"),
        Tree(122, 22, 17, "#70e0e8", "#40b0c8", "#2c84a0"),
        Tree(154, 38, 12, "#c090f0", "#9a68d8", "#7448b0"),
        Tree(178, 26, 15, "#f8a860", "#d07838", "#a03078"),
    )

    private val HAZE = hex("#8a88b0")
    private val VIOLET = hex("#7c70bc")
    private val WALL = hex("#2a3466")
    private val WALL_EDGE = hex("#1e2650")
    private val WINDOW = hex("#e8c070")
    private val WINDOW_DIM = hex("#c89a50")
    private val DECK = hex("#3c4878")
    private val DECK_UNDER = hex("#1c2448")
    private val RAIL = hex("#6a6c98")
    private val INK = hex("#0c0e1c")
    private val INK_SOFT = hex("#22283e")

    private val painting by lazy { paintStill() }

    @Synchronized
    override fun frame(g: Grid, t: Float) {
        val cv = painting
        val time = t.toDouble()
        cv.begin()
        walkers(cv, time)
        skywalkers(cv, time)
        plane(cv, time)
        cloud(cv, time)
        cv.show(g)
    }

    private fun paintStill(): MagicCanvas {
        val cv = MagicCanvas(W, H, floorCoords = true)
        sky(cv)
        skyline(cv)
        for (tree in TREES) { trunk(cv, tree); canopy(cv, tree) }
        skywalk(cv)
        garden(cv)
        cv.freeze()
        return cv
    }

    /** Night sky: deep blue, a violet glow near the horizon, the moon, thin clouds lit from below. */
    private fun sky(cv: MagicCanvas) {
        val ramp = MagicRamp(0.0 to "#44549a", 0.45 to "#5262aa", 0.7 to "#6468b4", 0.88 to "#7c70bc", 1.0 to "#9a80c4")
        val moon = hex("#fbf6e4")
        val rim = hex("#e8e0c8")
        for (y in 0 until H) for (x in 0 until W) {
            val d = hypot((x - MX).toDouble(), (y - MY).toDouble())
            var c = mix(ramp.at(y / 76.0), HAZE, clamp(1 - d / 20).pow(2) * 0.5)
            if (d < 4.3) c = if (d < 3.2) moon else rim
            cv.put(x, y, c, SKY)
        }
        streak(cv, 34, 0, 70)
        streak(cv, 42, 90, 192)
        streak(cv, 28, 120, 180)
    }

    private fun streak(cv: MagicCanvas, cy: Int, x0: Int, x1: Int) {
        for (x in x0 until x1) {
            val a = sin((x - x0).toDouble() / (x1 - x0) * PI) * 0.4 * (0.6 + Magic.noise2(x / 6.0, cy.toDouble(), 2) * 0.6)
            cv.add(x, cy, HAZE, a)
            cv.add(x, cy + 1, VIOLET, a * 0.6)
        }
    }

    /** Towers with steady lit windows, and three towers joined by a long sky deck. */
    private fun skyline(cv: MagicCanvas) {
        var x = 0
        var k = 0
        while (x < W) {
            val w = 7 + floor(hash(k, 1) * 9).toInt()
            tower(cv, x, x + w, 48 + floor(hash(k, 2) * 22).toInt(), 0.35)
            x += w + 1 + floor(hash(k, 3) * 4).toInt()
            k++
        }
        tower(cv, 132, 140, 34, 0.5)
        tower(cv, 146, 154, 32, 0.5)
        tower(cv, 160, 168, 30, 0.5)
        for (dx in 128 until 176) {
            val drop = if (dx < 140) 1 else 0
            cv.put(dx, 28 + drop, DECK, CITY)
            cv.put(dx, 29 + drop, DECK_UNDER, CITY)
        }
        for (y in 26..27) for (dx in 166..175) cv.put(dx, y, DECK, CITY)
        tower(cv, 98, 108, 40, 0.4)
        tower(cv, 20, 28, 44, 0.4)
    }

    private fun tower(cv: MagicCanvas, x0: Int, x1: Int, top: Int, lit: Double) {
        for (y in top until GY + 4) for (x in x0..x1) {
            var c = if (x > x1 - 2) WALL_EDGE else WALL
            val pane = y > top + 1 && (y - top) % 3 == 1 && (x - x0) % 2 == 1 && x < x1 - 1
            if (pane && hash(x * 7 + x0, y) < lit) c = if (hash(x, y * 3) < 0.7) WINDOW_DIM else WINDOW
            cv.put(x, y, c, CITY)
        }
    }

    /** A tapering trunk wrapped in vines. */
    private fun trunk(cv: MagicCanvas, tree: Tree) {
        val cx = tree.cx
        val cb = tree.top + tree.r * 1.1
        for (y in floor(cb).toInt() until GY + 2) {
            val hw = lerp(1.2, 3.2, (y - cb) / (GY - cb))
            var x = MagicPaint.round(cx - hw)
            while (x <= cx + hw) {
                var c = tree.deep
                if (((x - cx) * 2 + y) % 5 == 0 || ((cx - x) * 2 + y) % 5 == 0) c = tree.mid
                if (x > cx + hw - 1) c = mix(c, tree.mid, 0.5)
                cv.put(x, y, c, TREE)
                x++
            }
        }
    }

    /** A funnel canopy of lit lattice: spokes and rings round the canopy's base. */
    private fun canopy(cv: MagicCanvas, tree: Tree) {
        val cx = tree.cx
        val top = tree.top
        val cb = top + tree.r * 1.1
        val fill = mix(tree.deep, tree.mid, 0.6)
        var y = top
        while (y < cb) {
            val v = (y - top) / (cb - top)
            val hw = lerp(tree.r.toDouble(), 1.5, v.pow(0.75))
            var x = MagicPaint.round(cx - hw)
            while (x <= cx + hw) {
                val a = atan2(y - cb, (x - cx).toDouble())
                val rr = hypot((x - cx).toDouble(), y - cb)
                val spoke = abs((a * 7 / PI) % 1) < 0.18
                val ring = abs((rr / 3.2) % 1) < 0.25
                var c = fill
                if (spoke || ring) c = if (v < 0.25) tree.bright else tree.mid
                if (y <= top + 1) c = tree.bright
                cv.put(x, y, c, TREE)
                x++
            }
            y++
        }
    }

    /** The height of the skywalk slung between the big tree and its neighbour. */
    private fun walkY(x: Int): Double = 54 + 3 * sin((x - 76) / (122.0 - 76) * PI)

    private fun skywalk(cv: MagicCanvas) {
        val under = hex("#2a3460")
        for (x in 76..122) {
            val y = MagicPaint.round(walkY(x))
            cv.put(x, y, HAZE, TREE)
            cv.put(x, y + 1, under, TREE)
            if (x % 3 == 0) cv.put(x, y - 1, RAIL, TREE)
            cv.put(x, y - 2, RAIL, TREE)
        }
    }

    /** Dark foliage, a lit path, lamps. */
    private fun garden(cv: MagicCanvas) {
        val path = hex("#8a7468")
        val pathLit = hex("#b49478")
        val leaf = hex("#2a4a48")
        val leafLit = hex("#3e6a5a")
        for (y in GY - 2 until H) for (x in 0 until W) {
            val top = GY - 2 + MagicPaint.round((Magic.noise2(x / 5.0, 1.0, 4) - 0.5) * 6)
            if (y < top) continue
            val c = if (y in 94 until 107) {
                mix(path, pathLit, clamp(0.5 + (Magic.noise2(x / 3.0, y.toDouble(), 5) - 0.5)))
            } else {
                mix(leaf, leafLit, clamp(Magic.fbm(x / 4.0, y / 4.0, 3, 8) * 1.3 - 0.35))
            }
            cv.put(x, y, c, GROUND)
        }
        var lx = 10
        while (lx < W) {
            for (y in 90 until 98) cv.put(lx, y, INK, GROUND)
            cv.put(lx, 89, WINDOW, GROUND)
            cv.put(lx - 1, 89, WINDOW_DIM, GROUND)
            cv.put(lx + 1, 89, WINDOW_DIM, GROUND)
            lx += 34
        }
    }

    /** Where something that wraps over [span] is at time t. */
    private fun wrap(v: Double, span: Double): Double = ((v % span) + span) % span

    /** People strolling the path. */
    private fun walkers(cv: MagicCanvas, t: Double) {
        for (i in 0 until 9) {
            val sp = (2 + hash(i, 4) * 2.2) * (if (i % 2 == 1) -1 else 1)
            val ph = hash(i, 9) * 300
            val y = 103 + i % 3
            val h = 10 + i % 3
            val x = MagicPaint.round(wrap(t * sp + ph, W + 20.0) - 10)
            val step = floor(t * 4 + ph).toInt() and 1
            for (k in 0 until h - 3) {
                cv.put(x, y - 3 - k, INK)
                cv.put(x + 1, y - 3 - k, if (k < h - 6) INK else INK_SOFT)
            }
            cv.put(x, y - h, INK)
            cv.put(x + 1, y - h, INK)
            cv.put(x - step, y - 1, INK)
            cv.put(x - step, y - 2, INK)
            cv.put(x + 1 + step, y - 1, INK)
            cv.put(x + 2 - step, y - 2, INK)
        }
    }

    /** Tiny figures crossing the skywalk. */
    private fun skywalkers(cv: MagicCanvas, t: Double) {
        for (i in 0 until 5) {
            val sp = (1 + hash(i, 6)) * (if (i % 2 == 1) -1 else 1)
            val x = 78 + MagicPaint.round(wrap(t * sp + hash(i, 7) * 100, 44.0))
            val y = MagicPaint.round(walkY(x))
            cv.put(x, y - 1, INK)
            cv.put(x, y - 2, INK)
            cv.put(x, y - 3, INK)
        }
    }

    /** A plane crossing high up, its light steady. */
    private fun plane(cv: MagicCanvas, t: Double) {
        val px = ((t * 5) % (W + 40)) - 20
        val py = 8 + px * 0.04
        cv.put(px, py, WINDOW)
        cv.put(px - 1, py, RAIL)
        cv.put(px - 2, py, RAIL)
    }

    /** A slow cloud drifting over the moon. */
    private fun cloud(cv: MagicCanvas, t: Double) {
        val cx = ((t * 1.6 + 40) % (W + 80)) - 40
        val x0 = max(0, floor(cx - 22).toInt())
        val x1 = min(W.toDouble(), cx + 22)
        for (y in 8 until 22) {
            var x = x0
            while (x < x1) {
                if (cv.layer[y * W + x].toInt() == SKY) {
                    val a = clamp(1 - abs(x - cx) / 22) * clamp(1 - abs(y - 15 - sin(x / 5.0)) / 4) * Magic.fbm(x / 6.0, y / 3.0, 2, 3)
                    cv.add(x, y, HAZE, a * 0.9)
                }
                x++
            }
        }
    }
}
