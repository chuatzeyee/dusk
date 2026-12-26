// matrix-rain, a piece from ASCII Magic (ascii-magic.com),
// ported from ascii-magic-art (MIT), Copyright (c) 2026 ASCII Magic
package com.chuatzeyee.dusk.scene

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** Columns of green glyphs falling like digital rain, each led by a bright white head. */
object DigitalRain : Scene {
    override val name = "Digital rain"
    override val cols = COLS
    override val rows = ROWS
    override val credit = "ASCII Magic"

    private const val COLS = 84
    private const val ROWS = 30
    private const val DROPS = COLS * 2
    private const val GREENS = 14
    private const val HEAD = GREENS                      // the white after the greens: key "e"
    private const val GLYPHS = "01ZXCVBNMASDFGHJKLQWERTYUIOP<>=+*:;|/\\[]{}#$%&7395"

    private val art by lazy { Art() }

    /** The cache is scratch that every frame rewrites in full, so the frame depends on t alone. */
    @Synchronized
    override fun frame(g: Grid, t: Float) {
        art.draw(t.toDouble())
        art.grid.flush(g)
    }

    private fun palette(): IntArray =
        Magic.gradient(listOf("#021a08", "#04390f", "#0a6b1d", "#13a82c", "#2fe05a", "#9dffb0"), GREENS) + intArrayOf(0xf2fff4)

    /** The piece's own glyph hash. Long arithmetic wraps to the same 32 bits as the original's `| 0`. */
    private fun glyph(x: Int, y: Int, s: Long): Char {
        var h = (x * 374761393L + y * 668265263L + s * 1442695041L).toInt()
        h = (h xor (h ushr 13)) * 1274126177
        return GLYPHS[(((h xor (h ushr 16)).toLong() and 0xFFFFFFFFL) % GLYPHS.length).toInt()]
    }

    private class Art {
        val grid = MagicGrid(COLS, ROWS, palette())
        private val speed = DoubleArray(DROPS)
        private val len = IntArray(DROPS)
        private val off = DoubleArray(DROPS)
        private val gap = IntArray(DROPS)

        init {
            val r = MagicRng(42)
            for (d in 0 until DROPS) {
                speed[d] = 6 + r.next() * 14
                len[d] = 10 + floor(r.next() * 20).toInt()
                off[d] = r.next() * 200
                gap[d] = floor(r.next() * 24).toInt()
            }
        }

        fun draw(t: Double) {
            grid.clear()
            background(t)
            for (d in 0 until DROPS) drop(d, t)
        }

        /** Dim code everywhere, changing slowly. */
        private fun background(t: Double) {
            val slow = floor(t * 2).toLong()
            for (y in 0 until ROWS) for (x in 0 until COLS) {
                grid.set(x, y, glyph(x, y, slow + (x * 7) % 5), if ((x * 3 + y) % 4 == 0) 2 else 1)
            }
        }

        /** Two drops share each column; a drop's place is the piece's own closed form of t. */
        private fun drop(d: Int, t: Double) {
            val x = d / 2
            val n = len[d]
            val span = ROWS + n + gap[d]
            val hy = floor((t * speed[d] + off[d]) % span).toInt()
            val headTick = floor(t * 14).toLong()
            val tailTick = floor(t * 3).toLong()
            for (i in 0 until n) {
                val y = hy - i
                if (y < 0 || y >= ROWS) continue
                if (i == 0) grid.set(x, y, glyph(x, y, headTick), HEAD)
                else grid.set(x, y, glyph(x, y, tailTick + i), max(2, min(13, floor((1 - i.toDouble() / n) * 13).toInt())))
            }
        }
    }
}
