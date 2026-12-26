package com.chuatzeyee.dusk.scene

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Marina Bay at night, from across the water: the CBD's towers on the left, the Esplanade's two spiked
 * domes and the lotus of the ArtScience Museum in front of them, Marina Bay Sands (three towers under
 * the SkyPark) and the Singapore Flyer on the right. The Flyer turns, lasers sweep from the SkyPark, a
 * plane crosses, and the bay mirrors all of it. The landmarks are drawn in chosen characters, so their
 * outlines read at phone size.
 */
object Singapore : Scene {
    override val name = "Singapore skyline"

    private val PLAIN = arrayOf(RAMP_PLAIN)
    private val ESPLANADE = arrayOf("  .^^^^.    .^^^.  ", " /^^^^^^\\  /^^^^^\\ ", "/^^^^^^^^\\/^^^^^^^\\")
    private val LOTUS = arrayOf("\\  \\ | /  /", " \\\\ \\|/ //", "  \\\\\\|///", "   '-+-'")
    private const val CAPSULES = 16
    private const val SPOKES = 8

    override fun frame(g: Grid, t: Float) {
        val r = Raster(g)
        val f = loopPhase(t)
        val th = TAU * f
        val hz = (g.rows * 0.66f).roundToInt().coerceIn(1, g.rows)     // the waterline
        val mbsX = (g.cols * 0.47f).toInt()
        val mbsW = max(3, (g.cols * 0.06f).roundToInt())
        val mbsPitch = mbsW + max(2, (g.cols * 0.035f).roundToInt())
        val mbsTop = hz - max(4, (hz * 0.5f).roundToInt())
        stars(r, hz, th)
        plane(r, hz, f, th)
        lasers(r, mbsX + mbsPitch + mbsW / 2f, mbsTop - 2f, hz, th)
        backdrop(r, hz, th)
        cbd(r, hz, th)
        flyer(r, hz, f)
        mbs(r, mbsX, mbsW, mbsPitch, mbsTop, hz, th)
        sprite(r, ESPLANADE, (g.cols * 0.05f).toInt(), hz, 0.55f)
        sprite(r, LOTUS, (g.cols * 0.33f).toInt(), hz, 0.7f)
        promenade(r, hz, th)
        water(r, hz, th)
        r.finish(PLAIN)
    }

    private fun stars(r: Raster, hz: Int, th: Float) {
        for (n in 0 until r.cols * hz / 70) {
            val v = 0.3f + 0.25f * sin((1 + n % 3) * th + n)
            r.glyph((hash(n, 1, 3) * r.cols).toInt(), (hash(n, 2, 3) * hz * 0.6f).toInt(), if (n % 3 == 0) '+' else '.', v)
        }
    }

    /** A plane crossing once in the loop, high, right to left, its strobe pulsing. */
    private fun plane(r: Raster, hz: Int, f: Float, th: Float) {
        val across = fract(f + 0.15f)
        val x = r.cols + 3f - across * (r.cols + 6f)
        val y = hz * (0.1f + 0.12f * across)
        r.splat(x + 1.2f, y, 0.5f)
        r.splat(x, y, 1f, Tone.Accent, 0.35f + 0.65f * unit(0.5f + 3f * sin(20 * th)))
    }

    /** Two beams from the SkyPark, sweeping slowly and fading with height. */
    private fun lasers(r: Raster, x: Float, y: Float, hz: Int, th: Float) {
        for (k in 0..1) {
            val a = (if (k == 0) -0.75f else 0.55f) + 0.4f * sin(2 * th + k * 2.1f)
            val len = hz * 0.62f
            for (s in 0 until 4) {
                val p0 = s / 4f
                val p1 = (s + 1) / 4f
                r.line(x + sin(a) * len * CELL * p0, y - cos(a) * len * p0, x + sin(a) * len * CELL * p1, y - cos(a) * len * p1, 0.55f * (1f - 0.8f * p0), Tone.Cool)
            }
        }
    }

    /** A low far skyline right across, so the landmarks stand in front of a city and not of nothing. */
    private fun backdrop(r: Raster, hz: Int, th: Float) {
        var x = -1
        var n = 0
        while (x < r.cols) {
            val w = 3 + (hash(n, 1, 21) * 5).toInt()
            val h = max(1, (hz * (0.06f + 0.14f * hash(n, 2, 21))).roundToInt())
            r.rect(x, hz - h, w, h, 0.09f)
            r.rect(x, hz - h, w, 1, 0.2f)
            windows(r, x, hz - h, w, h, 500 + n, 0.12f, 0.5f, th)
            x += w + (hash(n, 3, 21) * 2).toInt()
            n++
        }
    }

    /** Lit windows on a two-cell pitch: a few of them go dark and come back, slowly. */
    private fun windows(r: Raster, x: Int, y: Int, w: Int, h: Int, seed: Int, lit: Float, v: Float, th: Float) {
        for (wy in 1 until h - 1 step 2) for (wx in 1 until w - 1 step 2) {
            val u = hash(wx, wy, seed)
            if (u > lit) continue
            val on = if (u < lit * 0.25f) unit(0.5f + 3f * sin((1 + (wx + wy) % 3) * th + u * 300f)) else 1f
            r.blend(x + wx, y + wy, v, on, Tone.Accent)
        }
    }

    /** The CBD: a cluster of towers of different heights on the left, the tallest with crowns and a beacon. */
    private fun cbd(r: Raster, hz: Int, th: Float) {
        val end = (r.cols * 0.31f).toInt()
        var x = -1
        var n = 0
        while (x < end) {
            val w = 4 + (hash(n, 1, 31) * 4).toInt()
            val mid = (x + w / 2f) / max(1, end)
            val h = max(3, (hz * (0.3f + 0.55f * hash(n, 2, 31)) * (1f - 0.45f * abs(mid - 0.5f) * 2f)).roundToInt())
            val y = hz - h
            r.rect(x, y, w, h, 0.17f)
            r.rect(x, y, 1, h, 0.4f)
            r.rect(x + w - 1, y, 1, h, 0f)
            r.rect(x, y, w - 1, 1, 0.6f)
            when ((hash(n, 3, 31) * 4).toInt()) {
                0 -> { r.rect(x + w / 2, y - 3, 1, 3, 0.5f); r.blend(x + w / 2, y - 4, 1f, unit(0.5f + 3f * sin(6 * th + n)), Tone.Accent) }
                1 -> { r.rect(x + 1, y - 1, max(1, w - 3), 1, 0.5f) }
                2 -> { r.glyph(x, y, '/', 0.6f); r.glyph(x + w - 2, y, '\\', 0.6f) }
            }
            windows(r, x, y, w - 1, h, 100 + n, 0.34f, 0.9f, th)
            x += w - (hash(n, 4, 31) * 2).toInt()
            n++
        }
    }

    /** The Singapore Flyer: rim, hub and legs in line characters, spokes and capsule lights turning a quarter turn in the loop. */
    private fun flyer(r: Raster, hz: Int, f: Float) {
        val ry = max(2f, hz * 0.2f)
        val rx = ry * CELL
        val cx = min(r.cols * 0.875f, r.cols - rx - 0.5f)
        val cy = hz - 2f - ry
        val turn = TAU * f / 4
        for (k in 0 until SPOKES) {
            val a = turn + k * TAU / SPOKES
            r.line(cx, cy, cx + rx * cos(a), cy + ry * sin(a), 0.2f)
        }
        for (row in floor(cy).toInt() until hz) {
            val d = (row - cy) * 0.55f * CELL
            r.glyph((cx - d).toInt(), row, '/', 0.5f)
            r.glyph((cx + d).toInt(), row, '\\', 0.5f)
        }
        val steps = (rx * 9f).toInt()
        for (s in 0 until steps) {
            val a = s * TAU / steps
            val diag = cos(a) * sin(a)
            val c = if (abs(cos(a)) > 0.9f) '|' else if (abs(sin(a)) > 0.93f) (if (sin(a) < 0f) '_' else '-') else if (diag > 0f) '/' else '\\'
            r.glyph((cx + rx * cos(a)).toInt(), (cy + ry * sin(a)).toInt(), c, 0.55f)
        }
        for (k in 0 until CAPSULES) {
            val a = turn + k * TAU / CAPSULES
            r.splat(cx + 0.5f + rx * 1.07f * cos(a), cy + 0.5f + ry * 1.07f * sin(a), 1f, Tone.Accent, 0.85f)
        }
        r.glyph(cx.toInt(), cy.toInt(), 'O', 1f, Tone.Accent)
    }

    /** Marina Bay Sands: three towers, each widening towards its foot, and the SkyPark lying across them like a boat. */
    private fun mbs(r: Raster, x0: Int, w: Int, pitch: Int, top: Int, hz: Int, th: Float) {
        for (k in 0 until 3) {
            val x = x0 + k * pitch
            for (y in top until hz) {
                val lean = if (y - top > (hz - top) * 0.55f) 1 else 0
                r.rect(x - lean, y, w + lean, 1, 0.2f)
                r.glyph(x - lean, y, if (lean == 1 && y - top - 1 <= (hz - top) * 0.55f) '/' else '|', 0.75f)
                r.glyph(x + w - 1, y, '|', 0.75f)
            }
            windows(r, x, top, w, hz - top, 700 + k, 0.5f, 0.95f, th)
        }
        val left = x0 - 2
        val right = x0 + 2 * pitch + w + max(2, w)        // the deck overhangs at one end
        for (x in left..right) {
            r.glyph(x, top - 2, '=', 1f, if ((x - left) % 4 == 2) Tone.Accent else Tone.Ink)
            r.glyph(x, top - 1, if (x == left) '\\' else if (x == right) '/' else '_', 0.8f)
        }
        r.dot(left, top - 2, 0f)
        r.dot(right, top - 2, 0f)
    }

    /** A landmark kept as a small picture in characters, standing on the waterline with its left edge at x. */
    private fun sprite(r: Raster, art: Array<String>, x: Int, hz: Int, v: Float) {
        for (j in art.indices) {
            // inside its outline the landmark is dark: what stands behind does not show through
            val first = art[j].indexOfFirst { it != ' ' }
            val last = art[j].indexOfLast { it != ' ' }
            if (first >= 0) r.rect(x + first, hz - art.size + j, last - first + 1, 1, 0f)
        }
        for (j in art.indices) for (i in art[j].indices) {
            val c = art[j][i]
            if (c != ' ') r.glyph(x + i, hz - art.size + j, c, v, if (c == '+' || c == '.') Tone.Accent else Tone.Ink)
        }
    }

    /** Lamps along the waterfront. */
    private fun promenade(r: Raster, hz: Int, th: Float) {
        for (x in 1 until r.cols step 3) r.blend(x, hz - 1, 0.85f, 0.75f + 0.25f * sin(2 * th + x * 1.7f), Tone.Accent)
    }

    /** The bay: everything above lying in it, swaying, fading with depth, crossed by slow cool ripples. */
    private fun water(r: Raster, hz: Int, th: Float) {
        val deep = r.rows - hz
        for (d in 0 until deep) {
            val src = hz - 1 - (d * 1.4f).toInt()
            val fade = 0.6f * (1f - d / (deep * 1.15f)) * (if (d % 5 == 4) 0.5f else 1f)
            val sway = min(1.5f, d * 0.4f)
            for (i in 0 until r.cols) {
                val sx = i + sway * sin(d * 0.9f + 3 * th + i * 0.05f)
                val i0 = floor(sx).toInt()
                val a = sx - i0
                val v = r.get(i0, src) * (1 - a) + r.get(i0 + 1, src) * a
                r.dot(i, hz + d, min(1f, v) * fade * (0.75f + 0.25f * sin(d * 1.3f - 2 * th + hash(i, d, 41) * 6f)), r.toneAt(i0 + (if (a > 0.5f) 1 else 0), src))
            }
        }
        for (d in 1 until deep) for (m in 0 until max(1, r.cols / 30)) {
            val u = hash(d, m, 43)
            val tw = sin((1 + (d + m) % 3) * th + u * 40f)
            if (tw < 0f) continue
            val x = fract(u + m * 0.37f + 0.02f * sin(th + d)) * r.cols
            r.span(x, x + 2f + 6f * u * d / deep, hz + d, 0.3f * tw, Tone.Cool, unit(tw / 0.3f))
        }
    }
}
