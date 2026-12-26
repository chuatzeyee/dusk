package com.chuatzeyee.deck.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * The exact Deck palette (see the plan's Global Constraints) - the single source of truth for
 * every color used in the app's UI. Dark-only, all-green with orange reserved for attention; no
 * other hex values belong in UI code.
 */
object DeckColors {
    val Base = Color(0xFF0B1D12)
    val Plane = Color(0xFF11291A)
    val Lift = Color(0xFF183723)
    val Deep = Color(0xFF07150C)
    val Ink = Color(0xFFE4F3E1)
    val Mute = Color(0xFF86A98B)
    val Faint = Color(0xFF3F6347)
    val Green = Color(0xFF5AD65A)
    val Orange = Color(0xFFFF9A1F)
    val OnGreen = Color(0xFF06210D)
    val TerminalText = Color(0xFFBFE0C0)

    /** The armed Ctrl chip's fill (see [com.chuatzeyee.deck.ui.DeckChip]): Orange text on Orange
     * at 16% alpha. */
    val ArmedChip = Orange.copy(alpha = 0.16f)
}

/**
 * WCAG 2.x relative-luminance contrast ratio between [a] and [b], from 1.0 (identical) to 21.0
 * (black on white) - see https://www.w3.org/TR/WCAG21/#dfn-contrast-ratio. [ThemeTest] uses this
 * to enforce the plan's Review Focus #3 (mute text and on-green text must stay readable) as an
 * executable check rather than eyeballing hex values.
 */
fun contrastRatio(a: Color, b: Color): Double {
    val luminanceA = relativeLuminance(a)
    val luminanceB = relativeLuminance(b)
    val lighter = max(luminanceA, luminanceB)
    val darker = min(luminanceA, luminanceB)
    return (lighter + 0.05) / (darker + 0.05)
}

private fun relativeLuminance(color: Color): Double =
    0.2126 * linearize(color.red) + 0.7152 * linearize(color.green) + 0.0722 * linearize(color.blue)

/** sRGB gamma expansion for one channel (0f..1f) - see the WCAG formula linked on [contrastRatio]. */
private fun linearize(channel: Float): Double {
    val c = channel.toDouble()
    return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
}

// Every one of ColorScheme's 48 roles is set explicitly below. Material3 components (AlertDialog,
// Switch, Divider, etc.) each read a handful of these roles for defaults; any role left unset
// falls back to Material3's own baseline grey palette, not this one, and shows up as an
// off-palette grey the moment some component happens to read it. outline/outlineVariant map to
// Plane (the panel background) rather than a visible tone: the plan is borderless, so any default
// line a component draws from them should blend in rather than appear as a grey rule.
internal val deckColorScheme = darkColorScheme(
    primary = DeckColors.Green,
    onPrimary = DeckColors.OnGreen,
    primaryContainer = DeckColors.Lift,
    onPrimaryContainer = DeckColors.Green,
    inversePrimary = DeckColors.Green,
    secondary = DeckColors.Orange,
    onSecondary = DeckColors.OnGreen,
    secondaryContainer = DeckColors.Plane,
    onSecondaryContainer = DeckColors.Orange,
    tertiary = DeckColors.Green,
    onTertiary = DeckColors.OnGreen,
    tertiaryContainer = DeckColors.Lift,
    onTertiaryContainer = DeckColors.Green,
    background = DeckColors.Base,
    onBackground = DeckColors.Ink,
    surface = DeckColors.Plane,
    onSurface = DeckColors.Ink,
    surfaceVariant = DeckColors.Lift,
    onSurfaceVariant = DeckColors.Ink,
    surfaceTint = DeckColors.Green,
    inverseSurface = DeckColors.Ink,
    inverseOnSurface = DeckColors.Base,
    error = DeckColors.Orange,
    onError = DeckColors.OnGreen,
    errorContainer = DeckColors.Plane,
    onErrorContainer = DeckColors.Orange,
    outline = DeckColors.Plane,
    outlineVariant = DeckColors.Plane,
    scrim = DeckColors.Deep,
    surfaceBright = DeckColors.Lift,
    surfaceDim = DeckColors.Deep,
    surfaceContainer = DeckColors.Plane,
    surfaceContainerHigh = DeckColors.Lift,
    surfaceContainerHighest = DeckColors.Lift,
    surfaceContainerLow = DeckColors.Plane,
    surfaceContainerLowest = DeckColors.Base,
    primaryFixed = DeckColors.Lift,
    primaryFixedDim = DeckColors.Plane,
    onPrimaryFixed = DeckColors.Green,
    onPrimaryFixedVariant = DeckColors.Green,
    secondaryFixed = DeckColors.Plane,
    secondaryFixedDim = DeckColors.Plane,
    onSecondaryFixed = DeckColors.Orange,
    onSecondaryFixedVariant = DeckColors.Orange,
    tertiaryFixed = DeckColors.Lift,
    tertiaryFixedDim = DeckColors.Plane,
    onTertiaryFixed = DeckColors.Green,
    onTertiaryFixedVariant = DeckColors.Green,
)

/**
 * Built from Material3's own default [Typography] (correct sizes/weights/line heights for every
 * role - e.g. labelLarge's medium weight for button text, bodySmall smaller than bodyLarge for
 * DeckField's label-vs-value contrast) with only [FontFamily] and color swapped to the app's own
 * (fix round 3, I1: a bare `TextStyle(fontFamily, color)` repeated for every role, as this used to
 * do, drops every other Material default along with it - every role silently became the same
 * 14sp/normal text).
 */
internal fun deckTypography(sans: FontFamily): Typography {
    val material = Typography()
    fun styled(role: TextStyle) = role.copy(fontFamily = sans, color = DeckColors.Ink)
    return Typography(
        displayLarge = styled(material.displayLarge),
        displayMedium = styled(material.displayMedium),
        displaySmall = styled(material.displaySmall),
        headlineLarge = styled(material.headlineLarge),
        headlineMedium = styled(material.headlineMedium),
        headlineSmall = styled(material.headlineSmall),
        titleLarge = styled(material.titleLarge),
        titleMedium = styled(material.titleMedium),
        titleSmall = styled(material.titleSmall),
        bodyLarge = styled(material.bodyLarge),
        bodyMedium = styled(material.bodyMedium),
        bodySmall = styled(material.bodySmall),
        labelLarge = styled(material.labelLarge),
        labelMedium = styled(material.labelMedium),
        labelSmall = styled(material.labelSmall),
    )
}

/**
 * Wraps [content] in the app's dark, exact-palette [MaterialTheme] and provides [LocalDeckFonts].
 * Default typography is Google Sans (see [loadDeckFonts]); Canela is used explicitly by the
 * specific components/roles that call for it (e.g. [DeckTitle]), not via the Material typography
 * scale.
 */
@Composable
fun DeckTheme(content: @Composable () -> Unit) {
    val assets = LocalContext.current.assets
    val fonts = remember(assets) { loadDeckFonts(assets) }
    val typography = remember(fonts) { deckTypography(fonts.sans) }
    CompositionLocalProvider(LocalDeckFonts provides fonts) {
        MaterialTheme(colorScheme = deckColorScheme, typography = typography, content = content)
    }
}
