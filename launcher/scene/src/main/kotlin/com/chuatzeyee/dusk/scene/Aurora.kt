package com.chuatzeyee.dusk.scene

import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A frozen lake under the northern lights, in full colour, after the motion wall's scene. Every cell
 * is filled: a deep navy sky with a fine lattice of dots, curtains of teal and green light whose rays
 * stand over bright sweeping hems and glow into the sky round them, small plus-shaped stars, a dark
 * line of spruce on the far shore, and dark blue water that mirrors the lights in broken streaks
 * between pale ice floes drifting towards the camera. The light is added up per cell as the wall does
 * (linear light, then a tone curve), so crossing curtains brighten and nothing clips to flat colour.
 */
object Aurora : Scene {
    override val name = "Aurora lake"

    /** A curtain: hem height and rays' height in sky heights, two waves along it (size, turns, loop rate), brightness, how cyan. */
    private class Curtain(
        val y: Float, val tall: Float, val bright: Float, val a1: Float, val k1: Float, val m1: Int,
        val a2: Float, val k2: Float, val m2: Int, val cool: Float, val seed: Int,
    )

    private val CURTAINS = arrayOf(
        Curtain(0.3f, 0.3f, 0.6f, 0.1f, 0.7f, -1, 0.05f, 1.9f, 1, 0.75f, 11),
        Curtain(0.58f, 0.52f, 1f, 0.17f, 1f, 1, 0.06f, 2.3f, -2, 0.35f, 23),
        Curtain(0.84f, 0.34f, 0.75f, 0.08f, 1.3f, 1, 0.04f, 2.9f, 2, 0.55f, 37),
    )

    /** Scratch for one grid size: the light per cell (r, g, b), its blur, the hems, and the shore's outline. */
    private class Work(val cols: Int, val rows: Int) {
        val hz = (rows * 0.44f).roundToInt().coerceIn(1, rows)      // the far shore's waterline
        val light = FloatArray(cols * rows * 3)
        val soft = FloatArray(cols * rows * 3)
        val pass = FloatArray(cols * rows * 3)
        val hem = FloatArray(cols * rows)
        val treeTop = IntArray(cols) { hz }                           // the highest row a spruce covers in each column
        val hillTop = IntArray(cols) { x -> hz - 1 - (vnoise(x * 0.06f, 3f, 85) * 2.4f * rows / 50f).toInt() }

        init {
            val slots = cols / 2
            for (n in 0 until slots) {
                if (vnoise(n * 0.37f, 0f, 81) <= 0.42f) continue      // spruce stand in clumps, with open shore between
                val x = ((n + hash(n, 1, 82)) * cols / slots).toInt()
                val h = max(2, (hz * (0.1f + 0.14f * hash(n, 2, 82))).roundToInt())
                for (k in 0 until h) for (dx in -((k + 1) * 0.42f).toInt()..((k + 1) * 0.42f).toInt()) {
                    if (x + dx in 0 until cols) treeTop[x + dx] = min(treeTop[x + dx], hz - h + k)
                }
            }
        }
    }

    @Volatile private var cached: Work? = null

    private fun work(g: Grid): Work {
        val w = cached
        if (w != null && w.cols == g.cols && w.rows == g.rows) return w
        return Work(g.cols, g.rows).also { cached = it }
    }

    // The scratch buffers are rewritten in full every frame, so a frame still depends on t and the grid alone.
    @Synchronized
    override fun frame(g: Grid, t: Float) {
        val w = work(g)
        val f = loopPhase(t)
        val th = TAU * f
        g.alpha.fill(0f)
        g.tone.fill(0)
        w.light.fill(0f)
        w.hem.fill(0f)
        for (c in CURTAINS) curtain(w, c, f, th)
        glow(w)
        sky(g, w)
        stars(g, w, th)
        shootingStar(g, w, f)
        shore(g, w)
        lake(g, w, f, th)
    }

    /** One curtain, column by column, as light added to the sky: green to cyan along it, violet in the rays' crowns. */
    private fun curtain(w: Work, c: Curtain, f: Float, th: Float) {
        val hz = w.hz
        val env = 0.4f + 0.6f * (0.5f + 0.5f * sin(c.m1 * th + c.seed)).pow(2)
        for (i in 0 until w.cols) {
            val s = i / w.cols.toFloat()
            val hem = hz * (c.y + c.a1 * sin(TAU * c.k1 * s + c.seed + c.m1 * th) + c.a2 * sin(TAU * c.k2 * s + c.seed * 1.7f + c.m2 * th))
            // rays: beams a few columns wide that brighten and fade where they stand, over slow swells
            val fine = vnoiseLoop(i * 0.9f + c.seed, 8 * f, 8, c.seed)
            val mid = vnoiseLoop(i * 0.3f + c.seed + 90f, 5 * f + 2f, 5, c.seed + 1)
            val coarse = vnoiseLoop(s * 7f + c.seed, 3 * f + 1f, 3, c.seed + 2)
            val tall = max(1f, hz * c.tall * min(1.8f, 0.34f + 0.55f * coarse + 0.75f * mid * mid + 0.22f * fine) * (0.75f + 0.25f * env))
            val side = 0.55f + 0.45f * unit(s * 1.6f)                                  // the weight of the picture is on the right
            val body = 1.25f * side * c.bright * env * sqrt(env) * (0.3f + 1.2f * coarse * sqrt(coarse)) * (0.22f + 1.25f * fine * fine + 1.4f * mid * mid * mid)
            val mix = unit(c.cool + 0.7f * (vnoiseLoop(s * 5f + c.seed + 40f, 3 * f, 3, c.seed + 3) - 0.5f))
            val violet = unit((vnoiseLoop(s * 6f + c.seed + 120f, 3 * f + 1.5f, 3, c.seed + 4) - 0.4f) / 0.35f)
            val cr = EM_R + (CY_R - EM_R) * mix
            val cg = EM_G + (CY_G - EM_G) * mix
            val cb = EM_B + (CY_B - EM_B) * mix
            var j = min(hz - 1, floor(hem).toInt())
            while (j >= 0 && j > hem - tall - 1) {
                // the cell the hem crosses is lit by the share of it above the hem, so the hem rises and falls without a step
                val up = unit((hem - j - 0.5f) / tall)
                val p = body * unit(hem - j) * (1f - up).pow(1.3f)
                val crown = violet * unit((up - 0.45f) / 0.5f) * 0.8f
                val o = (j * w.cols + i) * 3
                w.light[o] += p * (cr * (1 - crown) + 0.55f * crown)
                w.light[o + 1] += p * (cg * (1 - crown) + 0.3f * crown)
                w.light[o + 2] += p * (cb * (1 - crown) + 1f * crown)
                j--
            }
            hemLine(w, i, hem, side * c.bright * (0.15f + 0.85f * env) * (0.5f + 0.7f * coarse))
        }
    }

    /** The hem: one fine bright line, nearly white, shared between the two rows it lies across. */
    private fun hemLine(w: Work, i: Int, hem: Float, v: Float) {
        val j0 = floor(hem - 0.5f).toInt()
        val a = hem - 0.5f - j0
        for (n in 0..1) {
            val j = j0 + n
            if (j < 0 || j >= w.hz) continue
            val share = v * (if (n == 0) 1 - a else a)
            val o = (j * w.cols + i) * 3
            w.light[o] += share * 0.3f
            w.light[o + 1] += share * 0.62f
            w.light[o + 2] += share * 0.55f
            w.hem[j * w.cols + i] += share
        }
    }

    /** The glow the curtains throw into the sky round them: the sky's light blurred, a few cells each way. */
    private fun glow(w: Work) {
        val rx = max(1, w.cols / 30)
        val ry = max(1, w.rows / 50)
        for (y in 0 until w.hz) for (x in 0 until w.cols) for (ch in 0..2) {
            var sum = 0f
            for (dx in -rx..rx) sum += w.light[(y * w.cols + (x + dx).coerceIn(0, w.cols - 1)) * 3 + ch]
            w.pass[(y * w.cols + x) * 3 + ch] = sum / (2 * rx + 1)
        }
        for (y in 0 until w.hz) for (x in 0 until w.cols) for (ch in 0..2) {
            var sum = 0f
            for (dy in -ry..ry) sum += w.pass[((y + dy).coerceIn(0, w.hz - 1) * w.cols + x) * 3 + ch]
            w.soft[(y * w.cols + x) * 3 + ch] = sum / (2 * ry + 1)
        }
    }

    /** The tone curve: light in, 0..1 out, easing off so the brightest rays do not clip. */
    private fun tone(v: Float): Float = 1f - exp(-v * 1.25f)

    private fun rgb(r: Float, g: Float, b: Float): Int =
        ((unit(r) * 255f).toInt() shl 16) or ((unit(g) * 255f).toInt() shl 8) or (unit(b) * 255f).toInt()

    /** Light laid over a ground colour: what the ground does not already give, the light adds. */
    private fun screen(ground: Float, light: Float): Float = ground + light * (1f - ground)

    /** The sky: the navy gradient with the lights and their glow laid over it, and over that the glyphs. */
    private fun sky(g: Grid, w: Work) {
        for (y in 0 until w.hz) {
            val down = (y / w.hz.toFloat()).pow(1.7f)
            val br = 0.026f + 0.05f * down
            val bgc = 0.07f + 0.115f * down
            val bb = 0.225f + 0.2f * down
            for (x in 0 until w.cols) {
                val o = (y * w.cols + x) * 3
                val r = tone(w.light[o] + 0.9f * w.soft[o])
                val gr = tone(w.light[o + 1] + 0.9f * w.soft[o + 1])
                val b = tone(w.light[o + 2] + 0.9f * w.soft[o + 2])
                g.fill(x, y, rgb(screen(br, r * 0.85f), screen(bgc, gr * 0.85f), screen(bb, b * 0.85f)))
                skyGlyph(g, w, x, y, tone(max(w.light[o], max(w.light[o + 1], w.light[o + 2]))), r, gr, b)
            }
        }
    }

    /** A sky cell's glyph: upright marks where a ray stands, a dash on a hem, else the lattice's faint dot. */
    private fun skyGlyph(g: Grid, w: Work, x: Int, y: Int, sharp: Float, r: Float, gr: Float, b: Float) {
        val p = hash(x, y, 7)
        val lit = sharp + (p - 0.5f) * 0.1f
        if (w.hem[y * w.cols + x] > 0.3f) {
            g.paint(x, y, '-', rgb(0.75f + 0.25f * r, 1f, 0.95f), unit(0.45f + w.hem[y * w.cols + x]))
        } else if (lit > 0.16f) {
            val c = if (lit > 0.7f) '|' else if (lit > 0.45f) '!' else if (lit > 0.28f) ':' else '.'
            g.paint(x, y, c, rgb(0.35f + 0.65f * r, 0.45f + 0.55f * gr, 0.45f + 0.55f * b), unit(0.3f + 0.8f * lit))
        } else if (p >= 0.2f) {
            val v = 0.55f + 0.6f * p
            g.paint(x, y, if (p > 0.9f) ':' else '.', rgb(0.12f * v + 0.3f * r, 0.2f * v + 0.3f * gr, 0.41f * v + 0.2f * b), 1f)
        }
    }

    /** Many small stars, most of them plus-shaped, drowned where the aurora is bright. A few are warm. */
    private fun stars(g: Grid, w: Work, th: Float) {
        for (n in 0 until w.cols * w.hz / 16) {
            val x = (hash(n, 1, 61) * w.cols).toInt()
            val y = (hash(n, 2, 61) * w.hz).toInt()
            val o = (y * w.cols + x) * 3
            val sky = tone(w.light[o + 1] + w.soft[o + 1])
            val bright = hash(n, 3, 61)
            val v = (0.35f + 0.65f * bright) * (0.62f + 0.38f * sin((1 + n % 4) * th + bright * 40f)) * (1f - unit(sky * 2.2f))
            if (v < 0.12f) continue
            val colour = if (bright > 0.94f) 0xFFE2A8 else if (n % 3 == 0) 0xB9CDFF else 0xE6EEFF
            g.paint(x, y, if (bright > 0.9f) '*' else if (bright > 0.3f) '+' else '.', colour, unit(v * 1.2f))
        }
    }

    /** One shooting star in the loop: a white head and a tail that thins out behind it, about a second long. */
    private fun shootingStar(g: Grid, w: Work, f: Float) {
        val su = (f - 0.37f) / 0.045f
        if (su <= 0f || su >= 1f) return
        val fade = sqrt(sin(Math.PI.toFloat() * su))
        for (k in 0 until 8) {
            val p = su - k * 0.03f
            val x = (w.cols * (0.95f - 0.4f * p)).toInt()
            val y = (w.hz * (0.08f + 0.4f * p)).toInt()
            if (y < w.hz) g.paint(x, y, if (k == 0) '*' else if (k < 4) '=' else '-', 0xF2F8FF, fade * (1f - k / 9f))
        }
    }

    /** The far shore in front of the sky: a low hill, and the spruce standing on it, dark, with a few glyphs. */
    private fun shore(g: Grid, w: Work) {
        for (x in 0 until w.cols) {
            for (y in max(0, w.hillTop[x]) until w.hz) {
                g.fill(x, y, 0x121C3A)
                if (hash(x, y, 86) > 0.5f) g.paint(x, y, '.', 0x2A3C68, 0.8f)
            }
            for (y in max(0, w.treeTop[x]) until w.hz) {
                g.fill(x, y, 0x070B18)
                val top = y == w.treeTop[x]
                g.paint(x, y, if (top) '^' else if (hash(x, y, 87) > 0.3f) 'A' else '#', if (top) 0x4A5E8C else 0x2C3A5C, 0.9f)
            }
        }
    }

    /** The lake: dark blue water that mirrors the sky in shimmering streaks and the spruce as a dark smear, and the ice on it. */
    private fun lake(g: Grid, w: Work, f: Float, th: Float) {
        val deep = w.rows - w.hz
        val mid = w.cols * 0.7f
        for (d in 0 until deep) {
            val y = w.hz + d
            val depth = (d + 0.5f) / deep
            val sj = w.hz - 1 - (d * 1.17f).roundToInt()
            val z = 1f / (depth + 0.12f)
            val drift = z * 5f + ICE_PERIOD * f
            for (x in 0 until w.cols) {
                val cs = hash(x, 0, 71)
                val turn = (2 + (cs * 3).toInt()) * (if (cs > 0.5f) th else -th)
                val km = (1.25f - 0.35f * depth) * (0.82f + 0.18f * sin(y * 0.71f + cs * TAU + turn)) * (0.62f + 0.75f * cs) * 0.62f
                var r = 0f; var gr = 0f; var b = 0f
                if (sj >= 0) {
                    val o = (sj * w.cols + x) * 3
                    r = tone(w.light[o] + 0.9f * w.soft[o]) * km
                    gr = tone(w.light[o + 1] + 0.9f * w.soft[o + 1]) * km
                    b = tone(w.light[o + 2] + 0.9f * w.soft[o + 2]) * km
                }
                val mirror = max(r, max(gr, b))
                // the spruce lying in the water: the mirror is shut out and the water darker, fading with depth
                val shade = if (d < (w.hz - w.treeTop[x]) * 3 / 4 + 1 && w.treeTop[x] < w.hz) 0.75f * (1f - d / ((w.hz - w.treeTop[x]) * 0.75f + 1f)) else 0f
                val k = 1f - shade
                var cr = screen(0.03f - 0.014f * depth, r * k) * (1f - 0.5f * shade)
                var cg = screen(0.1f - 0.045f * depth, gr * k) * (1f - 0.5f * shade)
                var cb = screen(0.25f - 0.09f * depth, b * k) * (1f - 0.4f * shade)
                val u = (x + 0.5f - mid) * z * 0.08f
                val n = 0.7f * vnoiseLoop(u, drift, ICE_PERIOD, 91) + 0.3f * vnoiseLoop(u * 2.1f + 7f, drift * 2f, ICE_PERIOD * 2, 92)
                val cover = unit((n - 0.55f) / 0.07f) * (0.5f + 0.5f * unit(depth / 0.06f)) * 0.93f
                if (cover > 0f) {
                    val lum = (0.5f + 0.4f * sqrt(depth)) * (0.72f + 0.5f * n)
                    cr += (0.4f * lum + 0.25f * r - cr) * cover
                    cg += (0.5f * lum + 0.25f * gr - cg) * cover
                    cb += (0.7f * lum + 0.25f * b - cb) * cover
                }
                g.fill(x, y, rgb(cr, cg, cb))
                lakeGlyph(g, x, y, cover, mirror * k, shade, r, gr, b)
            }
        }
    }

    private fun lakeGlyph(g: Grid, x: Int, y: Int, cover: Float, mirror: Float, shade: Float, r: Float, gr: Float, b: Float) {
        val p = hash(x, y, 93)
        if (cover > 0.8f) {
            if (p > 0.8f) g.paint(x, y, if (p > 0.93f) '~' else '-', 0xDCE8FF, 0.55f)
        } else if (shade > 0.3f) {
            if (p > 0.45f) g.paint(x, y, 'v', 0x2A3A60, 0.9f)
        } else if (mirror > 0.14f) {
            g.paint(x, y, if (mirror > 0.5f) '|' else if (mirror > 0.3f) '!' else ':', rgb(0.4f + 0.6f * r, 0.5f + 0.5f * gr, 0.5f + 0.5f * b), unit(0.3f + mirror))
        } else if (p > 0.35f && cover <= 0f) {
            g.paint(x, y, '.', 0x24407A, 0.9f)
        }
    }

    // emerald and cyan, as linear light
    private const val EM_R = 0.1f
    private const val EM_G = 0.95f
    private const val EM_B = 0.5f
    private const val CY_R = 0.12f
    private const val CY_G = 0.8f
    private const val CY_B = 0.95f

    /** The ice pattern repeats after this many of its cells, and passes once in the loop. */
    private const val ICE_PERIOD = 6
}
