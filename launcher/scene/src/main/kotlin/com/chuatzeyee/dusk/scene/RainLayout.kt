package com.chuatzeyee.dusk.scene

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** One building of the rainy city, in cells. */
internal class Block(val x: Int, val w: Int, val h: Int, val mast: Boolean, val tank: Boolean, val seed: Int)

/**
 * A cloud: a heap of round lumps on a flat base, in the wall's pixels (the grid is 1080 of them tall).
 * [lumps] holds x offset, y and radius for each lump; [k] is how bright the whole cloud is.
 */
internal class Cloud(val x: Float, val base: Float, val k: Float, val lumps: FloatArray, val half: Float, val top: Float)

/** Everything about the rainy city that depends only on the grid's size. */
internal class RainLayout(val cols: Int, val rows: Int) {
    /** The kerb: the street is wet from here to the bottom edge. */
    val base = (rows * 0.84f).roundToInt().coerceIn(1, rows)
    val wet = rows - base
    val mastH = max(1, (rows * 0.055f).roundToInt())
    val farLift = (rows * 0.09f).roundToInt()
    val clusterLift = (rows * 0.045f).roundToInt()
    private val sx = max(cols / 144f, 0.25f)

    /** The tall block with the mast, standing clear of the near roofs. */
    val tower = Block((cols * 0.47f).toInt(), max(3, (cols * 0.1f).roundToInt()), max(3, (rows * 0.29f).roundToInt()), false, false, 777)
    val towerOnly = arrayOf(tower)
    val far = row(3, 20f, 12f, 18f, 0.22f, 0.37f).toTypedArray()
    val near = row(41, 21.5f, 16f, 22f, 0.09f, 0.23f).filter { it.x + it.w < tower.x - 1 || it.x > tower.x + tower.w + 1 }.toTypedArray()

    /** Three tall towers, the subject, in the right half. */
    val cluster = arrayOf(
        tall(0.64f, 0.095f, 0.42f, 113, mast = true, tank = false),
        tall(0.76f, 0.115f, 0.48f, 239, mast = false, tank = true),
        tall(0.895f, 0.09f, 0.385f, 371, mast = false, tank = false),
    )
    val lamps = max(1, cols / 22)

    /** Two near clouds, big and bright, between three far ones, small and dim, with sky showing between them. */
    val clouds = arrayOf(cloud(0, 0f, true), cloud(1, 0.24f, false), cloud(2, 0.52f, true), cloud(3, 0.78f, false), cloud(4, 1.02f, true))

    private fun tall(x: Float, w: Float, h: Float, seed: Int, mast: Boolean, tank: Boolean) =
        Block((cols * x).toInt(), max(3, (cols * w).roundToInt()), max(3, (rows * h).roundToInt()), mast, tank, seed)

    /** A row of buildings: every [step] columns of the wall, w0..w1 wide, h0..h1 of the grid's height tall. */
    private fun row(seed: Int, step: Float, w0: Float, w1: Float, h0: Float, h1: Float): List<Block> =
        List((cols / (step * sx)).toInt() + 2) { i ->
            Block(
                ((i * step - 7f + hash(i, 1, seed) * 5f) * sx).roundToInt(),
                max(3, ((w0 + (w1 - w0) * hash(i, 2, seed)) * sx).roundToInt()),
                max(2, (rows * (h0 + (h1 - h0) * hash(i, 3, seed))).roundToInt()),
                hash(i, 4, seed) < 0.3f, hash(i, 5, seed) > 0.7f, seed * 100 + i,
            )
        }

    private fun cloud(i: Int, at: Float, far: Boolean): Cloud {
        val width = 1080f * cols / (rows * CELL)
        val base = (if (far) 160f else 225f) + (hash(i, 1, 51) * 2).toInt() * 12f
        val n = if (far) 3 else 5
        val span = (if (far) 84f else 178f) * CLOUD_SCALE
        val lumps = FloatArray(n * 3)
        var widest = 0f
        var top = base
        for (m in 0 until n) {
            val u = m / (n - 1f)
            val mid = 1 - abs(u * 2 - 1)
            val y = base - (26f + mid * (if (far) 30f else 64f) + hash(i, m, 52) * 20f) * CLOUD_SCALE
            val rad = ((if (far) 44f else 54f) + mid * (if (far) 22f else 44f) + hash(i, m, 53) * 12f) * CLOUD_SCALE
            lumps[m * 3] = (u * 2 - 1) * span
            lumps[m * 3 + 1] = y
            lumps[m * 3 + 2] = rad
            widest = max(widest, rad)
            top = min(top, y - rad)
        }
        return Cloud(at * width, base, if (far) 0.4f else 0.86f + 0.14f * hash(i, 2, 51), lumps, span + widest * 1.2f, top)
    }

    companion object {
        /** The wall's clouds are drawn for a frame nearly twice as wide as it is tall; on a square they are set smaller. */
        const val CLOUD_SCALE = 0.85f
    }
}
