package com.chuatzeyee.dusk.scene

import java.io.File

/**
 * Writes a scene's frame as plain text and as an HTML page that shows it roughly as the app draws it:
 * theme tones in the Dusk colours, full colour cells in their own, the shade blocks as solid fills.
 */
object Preview {
    private const val PAGE = 0x121614
    private val TONES = intArrayOf(0xEDE7DA, 0xE9A847, 0x8FB8A0)      // Ink, Accent (Cloudberry), Cool (Sage)

    fun slug(scene: Scene): String = scene.name.lowercase().replace(Regex("[^a-z0-9]+"), "-")

    /** The grid a scene is drawn on: its own, or the phone's 87 x 50 when it lays itself out for any. */
    fun gridFor(scene: Scene): Grid = if (scene.cols > 0) Grid(scene.cols, scene.rows) else Grid(87, 50)

    fun draw(scene: Scene, t: Float, g: Grid = gridFor(scene)): Grid {
        g.clear()
        scene.frame(g, t)
        return g
    }

    private fun mix(under: Int, over: Int, a: Float): Int {
        fun ch(s: Int) = (((under shr s) and 255) + (((over shr s) and 255) - ((under shr s) and 255)) * a).toInt().coerceIn(0, 255)
        return (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    private fun hex(c: Int) = "#%06x".format(c and 0xFFFFFF)

    fun write(scene: Scene, t: Float = 5f, dir: File = File("build")) {
        dir.mkdirs()
        val g = draw(scene, t)
        val text = (0 until g.rows).joinToString("\n") { y -> String(g.ch, y * g.cols, g.cols).trimEnd() }
        File(dir, "preview-${slug(scene)}.txt").writeText(text + "\n")
        val sb = StringBuilder("<!doctype html><meta charset=\"utf-8\"><body style=\"margin:8px;background:${hex(PAGE)}\">")
        sb.append("<pre style=\"margin:0;font:12px/1.02 'IBM Plex Mono','DejaVu Sans Mono',monospace\">")
        for (y in 0 until g.rows) {
            var open = ""
            for (x in 0 until g.cols) {
                val k = y * g.cols + x
                val bgA = (g.bg[k] ushr 24) / 255f
                val back = if (g.bg[k] != 0) mix(PAGE, g.bg[k], bgA) else PAGE
                var c = g.ch[k]
                var fore = back
                var cellBack = back
                if (c != ' ') {
                    val colour = if (g.rgb[k] != 0) g.rgb[k] else TONES[g.tone[k].toInt()]
                    // a theme-tone cell is drawn a little stronger than its alpha, as the app stretches it
                    val a = if (g.rgb[k] != 0) g.alpha[k] else (0.25f + 0.75f * g.alpha[k])
                    val shade = "█▓▒░".indexOf(c)
                    if (shade >= 0) { cellBack = mix(back, colour, a * (1f - 0.25f * shade)); c = ' ' } else fore = mix(back, colour, a)
                }
                val style = "color:${hex(fore)};background:${hex(cellBack)}"
                if (style != open) { if (open.isNotEmpty()) sb.append("</span>"); sb.append("<span style=\"$style\">"); open = style }
                sb.append(when (c) { '<' -> "&lt;"; '>' -> "&gt;"; '&' -> "&amp;"; else -> c.toString() })
            }
            if (open.isNotEmpty()) sb.append("</span>")
            sb.append('\n')
        }
        File(dir, "preview-${slug(scene)}.html").writeText(sb.append("</pre></body>").toString())
    }
}
