package com.chuatzeyee.dusk.scene

import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The weather over the rooftops: far towers as dim masses, a cluster of three tall towers, near roofs
 * bright with lit windows, a block with a mast and a beacon, a wet street that draws out the lamps and
 * the windows, rain through the whole height and heaped clouds across the top. This is the wall's
 * "rain" sky: the same picture as its thunderstorm without the lightning.
 */
object RainCity : Scene {
    override val name = "Rainy city"

    @Volatile private var cached: RainLayout? = null

    // The layout depends on the grid's size alone, so keeping the last one does not make a frame depend on the past.
    private fun layout(g: Grid): RainLayout {
        val c = cached
        if (c != null && c.cols == g.cols && c.rows == g.rows) return c
        return RainLayout(g.cols, g.rows).also { cached = it }
    }

    private val STORM = arrayOf(RAMP_STORM)

    override fun frame(g: Grid, t: Float) {
        val r = Raster(g)
        val l = layout(g)
        val f = loopPhase(t)
        val th = TAU * f
        roofs(r, l.far, l.base - l.farLift, l.farLift, 0.16f, 0.51f, 0f, 0.67f, 0.12f, l.mastH, th)
        roofs(r, l.cluster, l.base - l.clusterLift, l.clusterLift, 0.2f, 0.92f, 0.47f, 1f, 0.3f, l.mastH, th)
        roofs(r, l.near, l.base, 0, 0.17f, 0.9f, 0.47f, 1f, 0.4f, l.mastH, th)
        roofs(r, l.towerOnly, l.base, 0, 0.17f, 1f, 0.59f, 1f, 0.4f, l.mastH, th)
        beacons(r, l, th)
        street(r, l, th)
        lamps(r, l, th)
        rings(r, l, f)
        rain(r, l, f)
        clouds(r, l, th)
        r.finish(STORM, RAMP_RAIN)
    }

    /** A row of buildings: the mass, its walls and roof line, what stands on the roof, and its lit windows. */
    private fun roofs(
        r: Raster, blocks: Array<Block>, base: Int, lift: Int, fill: Float, roof: Float, wall: Float, window: Float,
        lit: Float, mastH: Int, th: Float,
    ) {
        for (b in blocks) {
            val y = base - b.h
            r.rect(b.x, y, b.w, b.h + lift, fill)
            if (wall > 0f) {
                r.rect(b.x, y, 1, b.h, wall)
                r.rect(b.x + b.w - 1, y, 1, b.h, wall)
            }
            if (b.mast) r.rect(b.x + max(1, b.w / 3), y - mastH, 1, mastH, roof)
            if (b.tank && b.w >= 6) {
                r.rect(b.x + b.w - 5, y - 2, 3, 1, roof)
                r.dot(b.x + b.w - 5, y - 1, roof)
                r.dot(b.x + b.w - 3, y - 1, roof)
            }
            r.rect(b.x, y, b.w, 1, roof)
            windows(r, b, y, window, lit, th)
        }
    }

    private fun windows(r: Raster, b: Block, y: Int, v: Float, lit: Float, th: Float) {
        for (wy in 2 until b.h - 1 step 2) for (wx in 2 until b.w - 2 step 2) {
            val u = hash(wx, wy, b.seed)
            // a few of the lit windows flicker
            if (u > lit) continue
            val on = if (u < 0.05f) unit(0.5f + 4f * sin((3 + (wx + wy) % 4) * th + u * 90f)) else 1f
            r.blend(b.x + wx, y + wy, v, on, Tone.Accent)
        }
    }

    /** The mast on the tall block, with a crossbar, and the two beacons, blinking out of step. */
    private fun beacons(r: Raster, l: RainLayout, th: Float) {
        val first = l.cluster[0]
        r.blend(first.x + max(1, first.w / 3), l.base - l.clusterLift - first.h - l.mastH - 1, 1f, unit(0.5f + 3f * sin(6 * th)), Tone.Accent)
        val mx = l.tower.x + l.tower.w / 2
        val roof = l.base - l.tower.h
        val h = l.mastH + 2
        r.rect(mx, roof - h, 1, h, 0.78f)
        r.rect(mx - 1, roof - h + 2, 3, 1, 0.78f)
        r.blend(mx, roof - h - 1, 1f, unit(0.5f + 3f * sin(8 * th)), Tone.Accent)
    }

    /** The street: black and wet, a kerb line, then streaks of light shifting in it. */
    private fun street(r: Raster, l: RainLayout, th: Float) {
        r.rect(0, l.base, l.cols, l.wet, 0f)
        r.rect(0, l.base, l.cols, 1, 0.59f)
        val width = max(2, l.cols / 36)
        for (i in 1 until l.wet) for (n in 0 until l.cols / 6) {
            val u = hash(i, n, 61)
            val tw = sin((3 + n % 3) * th + u * 30f + i)
            if (tw < -0.3f) continue
            // a streak comes up from nothing and sinks back, so none appears at a stroke
            val v = (255f - 5f * i) * (0.6f + 0.4f * tw) / 255f * unit((tw + 0.3f) / 0.5f)
            r.rect((hash(n, 1, 62) * l.cols).toInt() + (u * 2).roundToInt(), l.base + i, width, 1, v)
        }
    }

    /** Street lamps, and each one drawn out in the wet street under it. */
    private fun lamps(r: Raster, l: RainLayout, th: Float) {
        val post = max(2, (l.rows * 0.075f).roundToInt())
        for (n in 0 until l.lamps) {
            val x = ((n + 0.5f) * l.cols / l.lamps).toInt()
            r.rect(x, l.base - post, 1, post, 0.59f)
            r.rect(x - 1, l.base - post - 1, 3, 1, 1f, Tone.Accent)
            for (i in 1 until l.wet) {
                val x0 = x - 1 + 1.3f * sin(i * 1.1f + 4 * th + x)
                r.span(x0, x0 + (if (i % 3 != 0) 2 else 3), l.base + i, 0.94f * (1 - i / (l.wet + 2f)), Tone.Accent)
            }
        }
    }

    /** Drops ringing on the street: two points that part and fade. */
    private fun rings(r: Raster, l: RainLayout, f: Float) {
        if (l.wet < 2) return
        for (i in 0 until l.cols / 9) {
            val p = fract((9 + i % 7) * f + hash(i, 1, 71))
            if (p > 0.3f) continue
            val x = (hash(i, 2, 71) * l.cols).toInt()
            val y = l.base + 1 + (hash(i, 3, 71) * (l.wet - 1)).toInt()
            val hw = 1f + p / 0.3f * 2f
            val v = 0.9f * (1 - p / 0.3f)
            r.span(x - hw, x - hw + 1f, y, v)
            r.span(x + hw, x + hw + 1f, y, v)
        }
    }

    /** Rain, slanting, from under the cloud to the bottom edge: one drop in four near, long and bright. */
    private fun rain(r: Raster, l: RainLayout, f: Float) {
        val top = l.rows * 0.12f
        for (i in 0 until l.cols * l.rows / 32) {
            val near = i % 4 == 0
            val len = if (near) 3f else 2f
            // each drop falls a whole number of times in the loop, 12 to 21
            val p = fract((12 + (hash(i, 1, 81) * 10).toInt()) * f + hash(i, 2, 81))
            val y = top + p * (l.rows - top + len)
            val x = hash(i, 3, 81) * l.cols * 1.35f - (y - top) * 0.5f
            // the drop is a streak from y - len to y: its head and tail each cover part of a cell
            for (j in floor(y - len).toInt()..floor(y).toInt()) {
                r.blend(floor(x + (y - j) * 0.5f).toInt(), j, if (near) 0.63f else 0.36f, min(y, j + 1f) - max(y - len, j.toFloat()), Tone.Cool)
            }
        }
    }

    /** The clouds, cell by cell: dense in the heart of each lump, thin at its edge, darker underneath, breathing. */
    private fun clouds(r: Raster, l: RainLayout, th: Float) {
        val rowPx = 1080f / l.rows
        val colPx = rowPx / CELL
        val ox = 2.4f * cos(th)
        val oy = 2.4f * sin(th)
        for (ci in l.clouds.indices) {
            val c = l.clouds[ci]
            val j0 = max(0, (c.top / rowPx).toInt() - 1)
            val j1 = min(l.rows - 1, (c.base / rowPx).toInt())
            val i0 = max(0, ((c.x - c.half) / colPx).toInt())
            val i1 = min(l.cols - 1, ((c.x + c.half) / colPx).toInt())
            for (j in j0..j1) for (i in i0..i1) {
                val v = density(c, ci, (i + 0.5f) * colPx, (j + 0.5f) * rowPx, th, ox, oy)
                if (v > 0.03f) r.lift(i, j, v)
            }
        }
    }

    private fun density(c: Cloud, ci: Int, x: Float, y: Float, th: Float, ox: Float, oy: Float): Float {
        if (y > c.base) return 0f
        val s = RainLayout.CLOUD_SCALE
        var d = 0f
        for (n in 0 until c.lumps.size / 3) {
            val rad = c.lumps[n * 3 + 2] * (1f + 0.05f * sin(2 * th + n * 1.7f + ci))
            val dx = x - c.x - c.lumps[n * 3]
            val dy = y - c.lumps[n * 3 + 1]
            d = max(d, 1f - (dx * dx + dy * dy * 1.5f) / (rad * rad))
        }
        if (d <= 0f) return 0f
        d += 0.3f * (vnoise(x * 0.02f / s + ox, y * 0.03f / s + oy, 3) * 2f - 1f)
        if (d <= 0f) return 0f
        val body = (d / 0.7f).coerceIn(0f, 1f)
        val under = ((y - (c.base - 60f * s)) / (60f * s)).coerceIn(0f, 1f)
        return (44f + 150f * body * body - 80f * under * body) * c.k * (d / 0.1f).coerceIn(0f, 1f) / 255f
    }
}
