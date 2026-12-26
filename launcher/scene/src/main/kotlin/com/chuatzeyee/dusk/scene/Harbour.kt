package com.chuatzeyee.dusk.scene

import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * A night harbour city: stars, a moon with a thin cloud crossing it, three skylines darkening towards
 * the camera, a landmark tower with a lit pod and a beacon, a train along the waterfront, and the water
 * below with the city lying in it (see [HarbourWater]).
 */
object Harbour : Scene {
    override val name = "Harbour"

    @Volatile private var cached: HarbourLayout? = null

    // The layout depends on the grid's size alone, so keeping the last one does not make a frame depend on the past.
    private fun layout(g: Grid): HarbourLayout {
        val c = cached
        if (c != null && c.cols == g.cols && c.rows == g.rows) return c
        return HarbourLayout(g.cols, g.rows).also { cached = it }
    }

    override fun frame(g: Grid, t: Float) {
        val r = Raster(g)
        val l = layout(g)
        val f = loopPhase(t)
        val th = TAU * f
        val towerX = l.towerX
        stars(r, l, th)
        moon(r, l, f)
        aircraft(r, l, f, th)
        Skyline.draw(r, l, l.far, th)
        landmark(r, l, towerX, th)
        Skyline.draw(r, l, l.mid, th)
        Skyline.draw(r, l, l.near, th)
        train(r, l, f)
        r.rect(0, l.base, l.cols, l.water, 0f)
        HarbourWater.mirror(r, l, l.far, th)
        HarbourWater.mirror(r, l, l.mid, th)
        HarbourWater.mirror(r, l, l.near, th)
        HarbourWater.draw(r, l, towerX, f, th)
        r.finish(PLAIN)
    }

    private val PLAIN = arrayOf(RAMP_PLAIN)

    private fun stars(r: Raster, l: HarbourLayout, th: Float) {
        for (i in 0 until l.cols * l.base / 45) {
            val x = (hash(i, 1, 5) * l.cols).toInt()
            val y = (hash(i, 2, 5) * l.base * 0.85f).toInt()
            val k = 2 + (hash(i, 3, 5) * 4).toInt()
            r.dot(x, y, (110f + 100f * sin(k * th + hash(i, 4, 5) * TAU)) / 255f)
        }
    }

    /** A disc on the moon: its centre and radius in moon radii. */
    private fun disc(r: Raster, l: HarbourLayout, dx: Float, dy: Float, rad: Float, v: Float) {
        val cx = l.moonX + dx * l.moonR * CELL
        val cy = l.moonY + dy * l.moonR
        val rr = rad * l.moonR
        for (y in floor(cy - rr).toInt()..ceil(cy + rr).toInt()) {
            for (x in floor(cx - rr * CELL).toInt()..ceil(cx + rr * CELL).toInt()) {
                val ex = (x + 0.5f - cx) / CELL
                val ey = y + 0.5f - cy
                if (ex * ex + ey * ey <= rr * rr) r.dot(x, y, v, Tone.Accent)
            }
        }
    }

    private fun moon(r: Raster, l: HarbourLayout, f: Float) {
        disc(r, l, 0f, 0f, 1.4f, 0f)            // a clear dark sky round its limb
        disc(r, l, 0f, 0f, 1f, 1f)
        disc(r, l, 0.33f, -0.3f, 0.26f, 0.78f)  // two pale seas
        disc(r, l, -0.39f, 0.33f, 0.2f, 0.78f)
        // one thin cloud slides across its lower half, twice in the loop
        val unit = l.moonR * CELL
        val cloudX = l.moonX + (fract(f * 2) * 13.6f - 6.8f) * unit
        r.span(cloudX - 1.67f * unit, cloudX + 1.63f * unit, (l.moonY + 0.45f * l.moonR).roundToInt(), 0f)
    }

    /** An aircraft crossing once in the loop, climbing a little, its strobe flashing. */
    private fun aircraft(r: Raster, l: HarbourLayout, f: Float, th: Float) {
        val across = fract(f + 0.3f)
        val x = -4f + across * (l.cols + 8)
        val y = l.base * (0.52f - 0.14f * across)
        r.rectF(x - 3f, y, x, y + 1f, 1f)
        r.splat(x + 0.5f, y + 0.5f, 1f, Tone.Accent, unit(0.5f + 3f * sin(24 * th)))
    }

    /** The landmark: a shaft with a mast, a lit pod with a ring of windows chasing round it, and a beacon. */
    private fun landmark(r: Raster, l: HarbourLayout, tx: Int, th: Float) {
        val top = l.base - l.towerH
        val hw = l.podHalf
        r.rect(tx - l.shaftW / 2, top, l.shaftW, l.towerH, 0.47f)
        r.rect(tx, top - l.mastH, 1, l.mastH, 0.47f)
        r.rect(tx - hw, top + 1, 2 * hw + 1, 1, 1f)
        for (i in 0 until l.podH) {
            val w = hw - (i * hw * 0.4f / l.podH).roundToInt()
            r.rect(tx - w, top + 2 + i, 2 * w + 1, 1, 0.67f)
        }
        val ringRow = top + 2 + l.podH / 3
        val ringSpan = max(0, 2 * hw - 2)
        for (k in 0 until 6) {
            val v = (110f + 145f * max(0f, cos(4 * th - k * TAU / 6)).pow(6)) / 255f
            r.dot(tx - hw + 1 + (k * ringSpan / 5f).roundToInt(), ringRow, v, Tone.Accent)
        }
        val firstLight = top + l.podH + 4
        val step = max(2, (l.base - firstLight) / 5)
        for (k in 0 until 4) if (firstLight + k * step < l.base - 2) r.dot(tx, firstLight + k * step, 0.9f, Tone.Accent)
        r.blend(tx, top - l.mastH - 1, 1f, unit(0.6f + 3f * sin(12 * th)), Tone.Accent)
    }

    /** A train along the waterfront: six dark cars with lit windows, two passes in the loop. */
    private fun train(r: Raster, l: HarbourLayout, f: Float) {
        val car = max(4, l.cols / 12)
        val cars = 6
        val length = cars * (car + 1)
        val head = -2f + fract(2 * f) * (l.cols + length + l.cols / 3)
        for (c in 0 until cars) {
            val x1 = head - c * (car + 1)
            val x0 = x1 - car
            r.rectF(x0, l.base - 2f, x1, l.base.toFloat(), 0f)
            var x = x0 + 1
            while (x < x1 - 1) { r.span(x, x + 1f, l.base - 2, 1f, Tone.Accent); x += 2 }
        }
        r.span(head, head + 2f, l.base - 1, 1f, Tone.Accent)
    }
}
