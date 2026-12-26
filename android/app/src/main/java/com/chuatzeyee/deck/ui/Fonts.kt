package com.chuatzeyee.deck.ui

import android.content.res.AssetManager
import android.util.Log
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import com.chuatzeyee.deck.R

private const val TAG = "DeckFonts"
private const val FONTS_ASSET_DIR = "fonts"
private const val CANELA_REGULAR = "canela-regular.ttf"
private const val CANELA_MEDIUM = "canela-medium.ttf"

/**
 * The app's two font roles (see the plan's "Typography"): Canela for screen titles, session
 * names, the question text and the rail host name; Google Sans for everything else. [serif] is
 * Canela when the user's licensed files are present in assets, otherwise it's the same
 * [FontFamily] as [sans] - so every "Canela role" quietly renders in Google Sans on a fresh clone
 * or CI, never breaking the build or crashing (see the plan's Review Focus #1).
 */
class DeckFonts(val serif: FontFamily, val sans: FontFamily)

/** No default value: every [DeckTheme] content block renders under a real [DeckFonts]. Reading
 * this outside of [DeckTheme] is a programming error. */
val LocalDeckFonts = staticCompositionLocalOf<DeckFonts> {
    error("LocalDeckFonts has no value - wrap content in DeckTheme")
}

/**
 * `"fonts/canela-regular.ttf" to "fonts/canela-medium.ttf"` only when both file names are present
 * in [assetList] (as returned by [AssetManager.list] for the `assets/fonts` directory, with or
 * without the `fonts/` prefix) - one file alone can't build the two-weight family Canela needs, so
 * it's all-or-nothing.
 */
fun canelaPaths(assetList: List<String>): Pair<String, String>? {
    val names = assetList.map { it.substringAfterLast('/') }.toSet()
    if (CANELA_REGULAR !in names || CANELA_MEDIUM !in names) return null
    return "$FONTS_ASSET_DIR/$CANELA_REGULAR" to "$FONTS_ASSET_DIR/$CANELA_MEDIUM"
}

/**
 * Google Sans (OFL, a variable font with GRAD/opsz/wght axes - see `res/font/google_sans.ttf` and
 * its `res/raw/google_sans_ofl.txt`) at the weights the UI uses, each pinned via
 * [FontVariation.Settings] rather than relying on automatic variable-font weight matching.
 */
private fun googleSans(): FontFamily = FontFamily(
    Font(R.font.google_sans, FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(400))),
    Font(R.font.google_sans, FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
    Font(R.font.google_sans, FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600))),
    Font(R.font.google_sans, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700))),
)

/**
 * Builds [DeckFonts] for [assets]: Google Sans always; Canela (regular + medium) only when
 * [canelaPaths] finds both licensed files, loaded from [assets] via the asset-path [Font] overload.
 * The asset-path [Font] is lazy - it doesn't read the file here, so a corrupt (as opposed to
 * missing) Canela file isn't caught by this function's `runCatching`; it surfaces later, during
 * async text layout, and Android's font-fallback then substitutes the platform default typeface,
 * not Google Sans. Only a missing/unlisted file falls back to Google Sans here.
 */
fun loadDeckFonts(assets: AssetManager): DeckFonts {
    val sans = googleSans()
    val listing = runCatching { assets.list(FONTS_ASSET_DIR)?.toList() }
        .onFailure { Log.w(TAG, "Failed to list assets/$FONTS_ASSET_DIR; Canela will be unavailable", it) }
        .getOrNull() ?: emptyList()
    val serif = canelaPaths(listing)?.let { (regularPath, mediumPath) ->
        runCatching {
            FontFamily(
                Font(regularPath, assets, FontWeight.Normal),
                Font(mediumPath, assets, FontWeight.Medium),
            )
        }.onFailure { Log.w(TAG, "Failed to load Canela from assets/$FONTS_ASSET_DIR; falling back to Google Sans", it) }
            .getOrNull()
    } ?: sans
    return DeckFonts(serif = serif, sans = sans)
}
