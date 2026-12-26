package com.chuatzeyee.dusk.scene

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * A server aisle in one-point perspective: two rack rows, a ceiling with light panels and a polished
 * floor run to a lit door. The camera walks down the aisle, six cabinets per loop. The wall draws this
 * with polygons; here every cell casts a ray and is shaded by the surface it meets, which gives the
 * same picture at any grid size.
 */
object Corridor : Scene {
    override val name = "Corridor"

    // the aisle, in the wall's units: half width, floor and ceiling heights, far end, shelves, door
    private const val WX = 2.3f
    private const val FY = 1.3f
    private const val TY = -1.25f
    private const val ZN = 0.34f
    private const val ZF = 9f
    private const val UNITS = 6
    private const val SHELF = (FY - TY) / UNITS
    private const val DW = 0.56f
    private const val DT = -0.78f
    private const val MIRROR = (FY - TY) * 0.55f
    private const val BAYS = 6

    /** The camera for one frame, and the ray through the cell being shaded (its edges and its centre). */
    private class Cam(val cx: Float, val cy: Float, val focal: Float, val cz: Float, val th: Float) {
        var xl = 0f; var xr = 0f; var x = 0f
        var yt = 0f; var yb = 0f; var y = 0f
        var depth = 0f
        var lampHash = 0f
    }

    override fun frame(g: Grid, t: Float) {
        val r = Raster(g)
        val f = loopPhase(t)
        val th = TAU * f
        val focal = max(1f, 0.83f * min(g.cols.toFloat(), g.rows * CELL))
        val cam = Cam(g.cols * (0.66f + 0.006f * sin(th)), g.rows * (0.4f + 0.004f * sin(2 * th)), focal, f * BAYS, th)
        for (row in 0 until g.rows) {
            cam.yt = (row - cam.cy) * CELL / focal
            cam.yb = (row + 1 - cam.cy) * CELL / focal
            cam.y = (cam.yt + cam.yb) / 2
            cam.depth = ((row + 0.5f - cam.cy) / max(1f, g.rows - cam.cy)).coerceIn(0f, 1f)
            for (col in 0 until g.cols) {
                cam.xl = (col - cam.cx) / focal
                cam.xr = (col + 1 - cam.cx) / focal
                cam.x = (cam.xl + cam.xr) / 2
                shade(r, cam, col, row)
            }
        }
        r.finish(RAMP_CLASSES)
    }

    private fun fog(z: Float): Float = (2.1f / (0.8f + z * 0.62f)).coerceIn(0.2f, 1f)

    private fun shade(r: Raster, c: Cam, col: Int, row: Int) {
        val zw = WX / max(abs(c.x), 1e-4f)      // where the ray meets the plane of the racks
        val yw = c.y * zw
        when {
            zw < ZF && yw >= TY && yw <= FY -> rack(r, c, col, row, zw)
            zw < ZF && yw > FY && yw <= FY + MIRROR -> rackInFloor(r, c, col, row, zw)
            zw >= ZF && c.y * ZF >= TY && c.y * ZF <= FY -> endWall(r, c, col, row)
            c.y > 0f -> floor(r, c, col, row)
            else -> ceiling(r, c, col, row)
        }
    }

    /** How far along the aisle this cell's stretch of rack reaches: what softens anything that crosses it. */
    private fun reach(c: Cam): Float {
        val near = WX / max(abs(c.xl), abs(c.xr))
        val far = min(ZF, WX / max(min(abs(c.xl), abs(c.xr)), 1e-4f))
        return max(0.02f, far - near)
    }

    /**
     * The share of this cell a cabinet post covers. The post is a cell wide and stands where the cabinet
     * boundary falls on the screen, so as the camera walks it slides from one cell into the next.
     */
    private fun postCover(c: Cam, col: Int, z: Float): Float {
        val k = floor(z + c.cz)
        var cover = 0f
        for (n in 0..1) {
            val zb = k + n - c.cz
            if (zb < 0.05f) continue
            val sx = c.cx + (if (c.x < 0f) -1f else 1f) * c.focal * WX / zb
            cover = max(cover, 1f - abs(sx - (col + 0.5f)))
        }
        return cover
    }

    /**
     * How strongly a status light shows at this spot of a cabinet face (0: none); its hash is left in
     * [Cam.lampHash]. A light comes on and goes off over a moment, not at once.
     */
    private fun lamp(c: Cam, bay: Int, side: Int, unit: Int, u: Float, fy: Float, soft: Float): Float {
        val w0 = band(u, 0.2f, 0.4f, soft)
        val w1 = band(u, 0.62f, 0.82f, soft)
        val w = max(w0, w1) * band(fy, 0.25f, 0.75f, 0.2f)
        if (w <= 0f) return 0f
        val h = hash(bay * 2 + (if (w1 > w0) 1 else 0), unit, 17 + side)
        if (h < 0.42f) return 0f
        c.lampHash = h
        return if (h > 0.6f) w * unit(0.5f + 3f * (sin((2 + (h * 40).toInt() % 5) * c.th + h * 50f) + 0.1f)) else w
    }

    private fun lampTone(h: Float): Tone = if (h > 0.86f) Tone.Cool else Tone.Accent

    private fun rack(r: Raster, c: Cam, col: Int, row: Int, z: Float) {
        val fg = fog(z)
        if (c.yt * z < TY || c.yb * z > FY) { r.dot(col, row, 0.92f * fg); return }
        val side = if (c.x < 0f) -1 else 1
        val zc = z + c.cz
        val bay = Math.floorMod(floor(zc).toInt(), BAYS)
        val u = zc - floor(zc)
        val unit = ((c.y * z - TY) / SHELF).toInt().coerceIn(0, UNITS - 1)
        val fy = (c.y * z - TY) / SHELF - unit
        val soft = reach(c)
        var v = (6f + 44f * fg * fg) / 255f
        var tone = Tone.Ink
        val rowSpan = (c.yb - c.yt) * z
        if (rowSpan < SHELF * 0.5f && floor((c.yt * z - TY) / SHELF) != floor((c.yb * z - TY) / SHELF)) v = 0f
        // near the camera a few bays stand empty: a dark gap in a frame, so the racks read as cabinets
        if (z > 0.9f && z < 3.2f && unit < UNITS - 1 && hash(bay, unit, 31 + side) < 0.28f) {
            val gap = band(u, 0.16f, 0.84f, soft) * band(fy, 0.14f, 0.86f, 0.1f)
            val inner = band(u, 0.24f, 0.76f, soft) * band(fy, 0.3f, 0.7f, 0.1f)
            v += (0.59f * fg * (1f - inner) - v) * gap
        }
        val lit = lamp(c, bay, side, unit, u, fy, soft)
        if (lit > 0f) {
            v += (0.94f * min(1f, fg * 1.2f) - v) * lit
            if (lit > 0.4f) tone = lampTone(c.lampHash)
        }
        val post = postCover(c, col, z)
        if (post > 0f) { v += (0.92f * fg - v) * post; if (post > 0.5f) tone = Tone.Ink }
        r.dot(col, row, v, tone)
    }

    /** The racks standing upside down in the polished floor: the face faint, the posts, the lower lights. */
    private fun rackInFloor(r: Raster, c: Cam, col: Int, row: Int, z: Float) {
        val fg = fog(z)
        val zc = z + c.cz
        val ym = 2 * FY - c.y * z
        val unit = ((ym - TY) / SHELF).toInt()
        var v = (10f + 50f * fg * fg) / 255f
        var tone = Tone.Ink
        if (unit in UNITS - 3 until UNITS) {
            val lit = lamp(c, Math.floorMod(floor(zc).toInt(), BAYS), if (c.x < 0f) -1 else 1, unit, zc - floor(zc), (ym - TY) / SHELF - unit, reach(c))
            if (lit > 0f) { v += (0.63f * min(1f, fg * 1.2f) - v) * lit; if (lit > 0.4f) tone = lampTone(c.lampHash) }
        }
        val post = postCover(c, col, z)
        if (post > 0f) { v += (0.51f * fg - v) * post; if (post > 0.5f) tone = Tone.Ink }
        r.dot(col, row, v, tone)
    }

    private fun endWall(r: Raster, c: Cam, col: Int, row: Int) {
        val door = abs(c.x * ZF) <= DW && c.y * ZF >= DT
        if (door) {
            val seam = c.xl * c.xr <= 0f && c.yt * ZF > DT
            if (!seam) r.dot(col, row, 1f, Tone.Accent)
        } else if (abs(c.xl * ZF) > WX || abs(c.xr * ZF) > WX || c.yt * ZF < TY) {
            r.dot(col, row, 0.13f)
        }
    }

    /** The door's light along the floor, in four stretches: brightness v, half width a..b of the door's over z0..z1. */
    private class Band(val v: Float, val a: Float, val b: Float, val z0: Float, val z1: Float)

    private val BANDS = arrayOf(
        Band(0.84f, 0.8f, 1f, 6.2f, ZF), Band(0.59f, 0.5f, 0.8f, 3.4f, 6.2f),
        Band(0.43f, 0.3f, 0.5f, 1.5f, 3.4f), Band(0.33f, 0.22f, 0.3f, ZN, 1.5f),
    )

    private fun floor(r: Raster, c: Cam, col: Int, row: Int) {
        val z = FY / max(c.y, 1e-4f)
        val x = c.x * z
        val fg = fog(z)
        // dark at the horizon, lifting towards the camera
        var v = (if (c.depth < 0.3f) 36f * c.depth / 0.3f else 36f + 68f * (c.depth - 0.3f) / 0.7f) / 255f
        var tone = Tone.Ink
        val lane = WX / 4
        val la = floor(c.xl * z / lane)
        val lb = floor(c.xr * z / lane)
        if (la != lb && max(la, lb) != 0f) v = 0.51f
        val bandAt = BANDS[if (z >= 6.2f) 0 else if (z >= 3.4f) 1 else if (z >= 1.5f) 2 else 3]
        val half = DW * (bandAt.a + (bandAt.b - bandAt.a) * ((z - bandAt.z0) / (bandAt.z1 - bandAt.z0)).coerceIn(0f, 1f))
        val inLight = unit((half - abs(x)) / max(1e-3f, (c.xr - c.xl) * z) + 0.5f)
        if (inLight > 0f) { v += (bandAt.v - v) * inLight; if (inLight > 0.5f) tone = Tone.Accent }
        // the ceiling panels lying in the floor, and the joint at every cabinet: both slide towards the camera
        val zFar = min(ZF, FY / max(c.yt, 1e-4f))
        val zNear = FY / max(c.yb, 1e-4f)
        val deep = max(0.02f, zFar - zNear)
        val panel = if (abs(x) < 0.3f) band(fract(z + c.cz), 0.18f, 0.6f, deep) else 0f
        if (panel > 0f) { v += (0.51f * fg - v) * panel; if (panel > 0.5f) tone = Tone.Ink }
        val joint = jointCover(c, row, z) * unit(1.5f - deep)
        if (joint > 0f) { v += (0.39f * fg - v) * joint; if (joint > 0.5f) tone = Tone.Ink }
        r.dot(col, row, v, tone)
    }

    /** The share of this cell a floor joint covers: a line a cell deep where the cabinet boundary falls. */
    private fun jointCover(c: Cam, row: Int, z: Float): Float {
        val k = floor(z + c.cz)
        var cover = 0f
        for (n in 0..1) {
            val zb = k + n - c.cz
            if (zb < ZN) continue
            cover = max(cover, 1f - abs(c.cy + c.focal * FY / zb / CELL - (row + 0.5f)))
        }
        return cover
    }

    private fun ceiling(r: Raster, c: Cam, col: Int, row: Int) {
        val z = TY / min(c.y, -1e-4f)
        val fg = fog(z)
        val deep = max(0.02f, abs(TY / min(c.yt, -1e-4f) - TY / min(c.yb, -1e-4f)))
        val panel = if (abs(c.x * z) < 0.5f) band(fract(z + c.cz), 0.18f, 0.6f, min(deep, 0.4f)) else 0f
        // two cable trays running to the vanishing point
        val tray = WX / 2
        val a = floor(c.xl * z / tray)
        val b = floor(c.xr * z / tray)
        val v = if (a != b && max(a, b) != 0f) 0.21f else 0f
        r.dot(col, row, v + (0.59f * fg - v) * panel)
    }
}
