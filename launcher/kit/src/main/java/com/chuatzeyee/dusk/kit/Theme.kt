package com.chuatzeyee.dusk.kit

import android.content.Context
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/** The Nightfall and Paper colours. [sceneInk] is what the ASCII scene's main characters are drawn in. */
data class Palette(
    val dark: Boolean, val bg: Color, val panel: Color, val ink: Color, val soft: Color, val faint: Color,
    val accent: Color, val cool: Color, val line: Color, val sceneInk: Color,
)

val Nightfall = Palette(
    dark = true, bg = Color(0xFF121614), panel = Color(0xFF1A201C), ink = Color(0xFFF1EBDF), soft = Color(0xFFAAA497),
    faint = Color(0xFF8A857A), accent = Color(0xFFE9A847), cool = Color(0xFF93BFA4),
    line = Color(0x1FF1EBDF), sceneInk = Color(0xFFDDB56E),
)
val Paper = Palette(
    dark = false, bg = Color(0xFFF4F1EA), panel = Color(0xFFEBE6DC), ink = Color(0xFF1C1A17), soft = Color(0xFF5C564D),
    faint = Color(0xFF5C564D), accent = Color(0xFFA9620B), cool = Color(0xFF2F6B57),
    line = Color(0x1F1C1A17), sceneInk = Color(0xFF5C564D),
)

fun paletteOf(theme: String) = if (theme == "paper") Paper else Nightfall

class Type(val sans: FontFamily, val mono: FontFamily, val canela: FontFamily, val canelaThin: FontFamily)

private fun sans(weight: Int) = Font(
    R.font.google_sans, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

/** Canela is the user's licensed font and is not in the repo: when its files are absent the serif stands in. */
fun loadType(context: Context): Type {
    val assets = context.assets
    val have = runCatching { assets.list("fonts")?.toSet() }.getOrNull().orEmpty()
    fun canela(file: String) =
        if (file in have) FontFamily(Font("fonts/$file", assets)) else FontFamily.Serif
    return Type(
        sans = FontFamily(sans(400), sans(500), sans(600), sans(700)),
        mono = FontFamily(Font(R.font.plex_mono_extralight, FontWeight.ExtraLight)),
        canela = canela("canela-regular.ttf"),
        canelaThin = canela("canela-thin.ttf"),
    )
}

/**
 * Compose trims the extra line height off the top of the first line and the bottom of the last by
 * default, so a one line text ignores its line height entirely. Every row here is sized by line
 * height, so keep all of it, centred.
 */
val FULL_LINE = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

val LocalPalette = staticCompositionLocalOf { Nightfall }
val LocalType = staticCompositionLocalOf<Type> { error("no type") }
val LocalScale = staticCompositionLocalOf { 1f }

/** The one text composable: sizes are the mockup's px, scaled by the user's text size setting. */
@Composable
fun T(
    text: String,
    size: Int,
    modifier: Modifier = Modifier,
    color: Color = LocalPalette.current.ink,
    family: FontFamily = LocalType.current.sans,
    weight: Int = 400,
    line: Int = (size * 1.4f).toInt(),
    tracking: Float = 0f,
    features: String? = null,
    maxLines: Int = 1,
) {
    val scale = LocalScale.current
    BasicText(
        text, modifier, maxLines = maxLines, overflow = TextOverflow.Ellipsis,
        style = TextStyle(
            color = color, fontSize = (size * scale).sp, lineHeight = (line * scale).sp, fontFamily = family,
            fontWeight = FontWeight(weight), letterSpacing = tracking.em, fontFeatureSettings = features,
            lineHeightStyle = FULL_LINE,
        ),
    )
}

/** A hairline. */
@Composable
fun Rule(modifier: Modifier = Modifier) =
    androidx.compose.foundation.layout.Box(
        modifier.then(Modifier.fillMaxWidth().height(1.dp).background(LocalPalette.current.line)),
    )

/**
 * Lays [content] out on a design canvas [designWidth] units wide, whatever the phone's own
 * density or font size setting. The Titan 2 reports about 720 dp across; the screens are drawn
 * for 480, so without this everything comes out at two thirds size.
 */
@Composable
fun DesignCanvas(designWidth: Float, content: @Composable () -> Unit) {
    val widthPx = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.width
    val density = if (widthPx > 0) widthPx / designWidth else androidx.compose.ui.platform.LocalDensity.current.density
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density, fontScale = 1f),
        content = content,
    )
}

/** One line a screen module offers the home screen, for example "Deckie, 2 need you". [urgent] earns the accent dot. */
data class HomeLine(val text: String, val urgent: Boolean = false)

/**
 * What the host draws behind welcome and setup pages: a dimmed live scene, so those pages are not
 * a flat wall of colour. Null (the default, and in tests) leaves the plain background.
 */
val LocalBackdrop = staticCompositionLocalOf<(@Composable () -> Unit)?> { null }

/** The background of a welcome or setup page: the theme colour, then the host's backdrop over it if there is one. */
@Composable
fun Backdrop() {
    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().background(LocalPalette.current.bg))
    LocalBackdrop.current?.invoke()
}
