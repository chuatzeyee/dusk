package com.chuatzeyee.dusk.scene

import kotlin.math.abs
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SceneTest {
    /** Scenes that lay themselves out for any grid; the rest are composed for one grid and only ever given it. */
    private val anySize = SCENES.filter { it.cols == 0 }

    private fun draw(scene: Scene, t: Float, g: Grid = Preview.gridFor(scene)): Grid = Preview.draw(scene, t, g)

    private fun assertSameFrame(label: String, a: Grid, b: Grid) {
        assertArrayEquals("$label: glyphs", a.ch, b.ch)
        assertArrayEquals("$label: tones", a.tone, b.tone)
        assertArrayEquals("$label: alphas", a.alpha, b.alpha, 0f)
        assertArrayEquals("$label: colours", a.rgb, b.rgb)
        assertArrayEquals("$label: fills", a.bg, b.bg)
    }

    private fun same(a: Grid, b: Grid) = a.ch.contentEquals(b.ch) && a.rgb.contentEquals(b.rgb) && a.bg.contentEquals(b.bg)

    /** Cells that show something: a character, or a fill. */
    private fun inked(g: Grid, fromCol: Int, untilCol: Int): Int {
        var n = 0
        for (y in 0 until g.rows) for (x in fromCol until untilCol) if (g.ch[y * g.cols + x] != ' ' || g.bg[y * g.cols + x] != 0) n++
        return n
    }

    @Test
    fun `the list holds the scenes in order under their names`() {
        val ours = listOf("Aurora lake", "Rainy city", "Harbour", "Corridor", "Singapore skyline")
        assertEquals(ours, SCENES.take(ours.size).map { it.name })
        val ported = SCENES.drop(ours.size)
        assertEquals(10, ported.size)
        for (scene in ported) {
            assertEquals("${scene.name}: credit", "ASCII Magic", scene.credit)
            assertTrue("${scene.name}: a fixed grid", scene.cols > 0 && scene.rows > 0)
        }
        assertEquals("names are unique", SCENES.size, SCENES.map { it.name }.toSet().size)
    }

    @Test
    fun `the same t gives the identical frame`() {
        for (scene in SCENES) for (t in listOf(0f, 5f, 17.3f)) assertSameFrame("${scene.name} at $t", draw(scene, t), draw(scene, t))
    }

    @Test
    fun `a frame does not depend on the frames drawn before it`() {
        for (scene in SCENES) {
            val fresh = draw(scene, 7.5f)
            val reused = Preview.gridFor(scene)
            for (t in listOf(0f, 3f, 11.9f, 86400f)) draw(scene, t, reused)
            if (scene.cols == 0) draw(scene, 2f, Grid(40, 30))          // another size in between must not disturb what it keeps
            assertSameFrame(scene.name, fresh, draw(scene, 7.5f, reused))
        }
    }

    @Test
    fun `the picture moves`() {
        for (scene in SCENES) {
            assertFalse("${scene.name} stands still from 3 s to 4 s", same(draw(scene, 3f), draw(scene, 4f)))
            assertFalse("${scene.name} stands still from one frame to the next", same(draw(scene, 3f), draw(scene, 3f + 1f / 14f)))
        }
    }

    @Test
    fun `any grid at any time draws without failing`() {
        val sizes = listOf(10 to 10, 87 to 50, 88 to 53, 53 to 88, 120 to 120, 10 to 120, 120 to 10, 11 to 37)
        val times = listOf(0f, 0.07f, 12.3f, 3600f, 86400f, -5f, Float.NaN)
        for (scene in SCENES) for (t in times) {
            val grids = if (scene.cols == 0) sizes.map { Grid(it.first, it.second) } else listOf(Preview.gridFor(scene))
            for (g in grids) {
                draw(scene, t, g)
                assertTrue("${scene.name} ${g.cols} x ${g.rows} at $t: alpha out of range", g.alpha.all { it in 0f..1f })
            }
        }
    }

    @Test
    fun `at least a twentieth of the grid is drawn`() {
        for (scene in SCENES) {
            val g = draw(scene, 5f)
            val n = inked(g, 0, g.cols)
            assertTrue("${scene.name}: $n of ${g.cols * g.rows} cells", n >= g.cols * g.rows / 20)
        }
    }

    @Test
    fun `the right half carries more than the left third`() {
        for (scene in anySize) {
            val g = draw(scene, 5f)
            val right = inked(g, g.cols / 2, g.cols)
            val left = inked(g, 0, g.cols / 3)
            assertTrue("${scene.name}: right half $right, left third $left", right > left)
        }
    }

    @Test
    fun `tone scenes use their tones, colour cells carry a colour, and blank cells carry nothing`() {
        for (scene in SCENES) {
            val g = draw(scene, 5f)
            val fullColour = g.rgb.any { it != 0 }
            val tones = g.ch.indices.filter { g.ch[it] != ' ' && g.rgb[it] == 0 }.map { g.tone[it].toInt() }.toSet()
            if (!fullColour) {
                assertTrue("${scene.name}: no ink", Tone.Ink.ordinal in tones)
                assertTrue("${scene.name}: no accent", Tone.Accent.ordinal in tones)
            } else {
                assertTrue("${scene.name}: mixes theme tones into a colour scene", tones.isEmpty())
            }
            for (k in g.ch.indices) {
                if (g.ch[k] == ' ') assertEquals("${scene.name}: blank cell $k has alpha", 0f, g.alpha[k], 0f)
                if (g.rgb[k] != 0) assertEquals("${scene.name}: cell $k colour without alpha", 0xFF, g.rgb[k] ushr 24)
                if (g.bg[k] != 0) assertTrue("${scene.name}: cell $k fill without alpha", g.bg[k] ushr 24 != 0)
                assertTrue("${scene.name}: cell $k holds braille, which the app's font lacks", g.ch[k] !in '\u2800'..'\u28FF')
            }
        }
    }

    /**
     * 300 frames of each scene's grid within a budget. At 30 frames a second a frame has 33 ms; the scenes
     * measure between 0.1 and about 2 ms on the build machine, so 6 ms a frame leaves room for a slow
     * runner and still catches a scene that has grown a heavy loop.
     */
    @Test
    fun `300 frames fit the budget`() {
        for (scene in SCENES) {
            val g = Preview.gridFor(scene)
            for (n in 0 until 90) draw(scene, n / 30f, g)          // let the JIT settle
            val start = System.nanoTime()
            for (n in 0 until 300) draw(scene, n / 30f, g)
            val perFrame = (System.nanoTime() - start) / 300 / 1e6
            println("frame cost ${scene.name}: ${"%.3f".format(perFrame)} ms")
            assertTrue("${scene.name}: $perFrame ms a frame", perFrame < FRAME_BUDGET_MS)
        }
    }

    /** One frame to the next at 30 a second changes little: motion glides, it does not jump or flicker as noise. */
    @Test
    fun `consecutive frames of our own scenes differ gently`() {
        for (scene in anySize) {
            var worst = 0
            for (n in 0 until 90) {
                val a = draw(scene, 2f + n / 30f)
                val b = draw(scene, 2f + (n + 1) / 30f)
                var jumps = 0
                for (k in a.alpha.indices) if (abs(a.alpha[k] - b.alpha[k]) > 0.5f) jumps++
                worst = maxOf(worst, jumps)
            }
            println("largest count of cells jumping by over half in one frame, ${scene.name}: $worst")
            assertTrue("${scene.name}: $worst cells jump in one frame", worst < 87 * 50 / 25)
        }
    }

    /** Lists the characters outside ASCII each scene draws over a few seconds, so the app's drawing can be checked. */
    @Test
    fun `report characters outside ASCII`() {
        for (scene in SCENES) {
            val seen = sortedSetOf<Char>()
            for (n in 0 until 40) draw(scene, n * 0.61f).ch.filterTo(seen) { it.code > 126 }
            println("non-ASCII ${scene.name}: ${seen.joinToString("")}")
        }
    }

    /** Not a check: writes each scene's frame at t = 5 as text and as HTML to build/preview-<name>, to be looked at. */
    @Test
    fun `write previews`() {
        for (scene in SCENES) Preview.write(scene, 5f)
    }

    private companion object {
        const val FRAME_BUDGET_MS = 6.0
    }
}
