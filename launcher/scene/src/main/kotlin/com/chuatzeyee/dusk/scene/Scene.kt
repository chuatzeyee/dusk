package com.chuatzeyee.dusk.scene

/** Which theme colour a cell takes: Ink is the main type colour, Accent is Cloudberry, Cool is Sage. */
enum class Tone { Ink, Accent, Cool }

/** A character grid a scene draws into. Row 0 is the top. Writes outside the grid are ignored. */
class Grid(val cols: Int, val rows: Int) {
    val ch = CharArray(cols * rows) { ' ' }
    val tone = ByteArray(cols * rows)
    val alpha = FloatArray(cols * rows)

    /** A cell's own colour as 0xAARRGGBB, or 0 to take the theme colour of its [tone]. */
    val rgb = IntArray(cols * rows)

    /** A colour filling the whole cell behind its character as 0xAARRGGBB, or 0 for none. */
    val bg = IntArray(cols * rows)

    fun clear() { ch.fill(' '); rgb.fill(0); bg.fill(0) }

    /** Draws [c] in its own colour (0xRRGGBB or 0xAARRGGBB) at brightness [a], for full colour scenes. */
    fun paint(x: Int, y: Int, c: Char, colour: Int, a: Float = 1f) {
        if (x < 0 || y < 0 || x >= cols || y >= rows) return
        val i = y * cols + x
        ch[i] = c; rgb[i] = colour or OPAQUE; alpha[i] = a.coerceIn(0f, 1f)
    }

    /** Fills the cell behind its character with a colour (0xRRGGBB or 0xAARRGGBB). */
    fun fill(x: Int, y: Int, colour: Int) {
        if (x < 0 || y < 0 || x >= cols || y >= rows) return
        bg[y * cols + x] = if (colour ushr 24 == 0) colour or OPAQUE else colour
    }

    fun put(x: Int, y: Int, c: Char, t: Tone = Tone.Ink, a: Float = 1f) {
        if (x < 0 || y < 0 || x >= cols || y >= rows) return
        val i = y * cols + x
        ch[i] = c; tone[i] = t.ordinal.toByte(); alpha[i] = a.coerceIn(0f, 1f)
    }
}

/**
 * A live ASCII scene. [frame] must be a pure function of the grid size and [t] (seconds): no
 * wall clock, no global random, so the same t always draws the same frame.
 */
interface Scene {
    val name: String
    fun frame(g: Grid, t: Float)

    /**
     * The grid this scene is composed for, or 0 for "any size" (the scene lays itself out for
     * whatever grid it is given). A fixed size scene is scaled to cover the screen and cropped.
     */
    val cols: Int get() = 0
    val rows: Int get() = 0

    /** Who made it, when it is not ours, for the picker: for example "ASCII Magic". */
    val credit: String get() = ""
}

private const val OPAQUE = 0xFF shl 24

/** Deterministic hash noise in 0..1 for scenes (stars, windows, rain) in place of Random. */
fun hash(x: Int, y: Int, seed: Int = 0): Float {
    var h = x * 374761393 + y * 668265263 + seed * 144665
    h = (h xor (h ushr 13)) * 1274126177
    return ((h xor (h ushr 16)) and 0xFFFF) / 65535f
}
