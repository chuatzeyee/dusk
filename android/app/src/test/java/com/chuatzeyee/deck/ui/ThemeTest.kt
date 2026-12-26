package com.chuatzeyee.deck.ui

import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Locks [DeckColors] to the plan's exact palette, enforces the "Review Focus" #3 contrast floors
 * via [contrastRatio], and checks [canelaPaths]'s all-or-nothing rule - Canela must fall back to
 * Google Sans cleanly when either licensed file is missing (e.g. a fresh clone or CI).
 */
class ThemeTest {

    @Test
    fun palette_matches_spec() {
        assertEquals(0xFF0B1D12.toInt(), DeckColors.Base.toArgb())
        assertEquals(0xFF11291A.toInt(), DeckColors.Plane.toArgb())
        assertEquals(0xFF183723.toInt(), DeckColors.Lift.toArgb())
        assertEquals(0xFF07150C.toInt(), DeckColors.Deep.toArgb())
        assertEquals(0xFFE4F3E1.toInt(), DeckColors.Ink.toArgb())
        assertEquals(0xFF86A98B.toInt(), DeckColors.Mute.toArgb())
        assertEquals(0xFF3F6347.toInt(), DeckColors.Faint.toArgb())
        assertEquals(0xFF5AD65A.toInt(), DeckColors.Green.toArgb())
        assertEquals(0xFFFF9A1F.toInt(), DeckColors.Orange.toArgb())
        assertEquals(0xFF06210D.toInt(), DeckColors.OnGreen.toArgb())
        assertEquals(0xFFBFE0C0.toInt(), DeckColors.TerminalText.toArgb())

        assertEquals(DeckColors.Orange.red, DeckColors.ArmedChip.red, 0.0001f)
        assertEquals(DeckColors.Orange.green, DeckColors.ArmedChip.green, 0.0001f)
        assertEquals(DeckColors.Orange.blue, DeckColors.ArmedChip.blue, 0.0001f)
        assertEquals(0.16f, DeckColors.ArmedChip.alpha, 0.01f)
    }

    @Test
    fun text_contrast() {
        assertTrue(contrastRatio(DeckColors.Mute, DeckColors.Base) >= 4.5)
        assertTrue(contrastRatio(DeckColors.Mute, DeckColors.Plane) >= 4.5)
        assertTrue(contrastRatio(DeckColors.Ink, DeckColors.Lift) >= 7.0)
        assertTrue(contrastRatio(DeckColors.OnGreen, DeckColors.Green) >= 4.5)
        assertTrue(contrastRatio(DeckColors.OnGreen, DeckColors.Orange) >= 4.5)
    }

    @Test
    fun every_scheme_role_is_a_palette_token() {
        val tokens = setOf(
            DeckColors.Base, DeckColors.Plane, DeckColors.Lift, DeckColors.Deep, DeckColors.Ink,
            DeckColors.Mute, DeckColors.Faint, DeckColors.Green, DeckColors.Orange, DeckColors.OnGreen,
            DeckColors.TerminalText,
        )
        val roles = with(deckColorScheme) {
            listOf(
                primary, onPrimary, primaryContainer, onPrimaryContainer, inversePrimary,
                secondary, onSecondary, secondaryContainer, onSecondaryContainer,
                tertiary, onTertiary, tertiaryContainer, onTertiaryContainer,
                background, onBackground,
                surface, onSurface, surfaceVariant, onSurfaceVariant, surfaceTint,
                inverseSurface, inverseOnSurface,
                error, onError, errorContainer, onErrorContainer,
                outline, outlineVariant, scrim,
                surfaceBright, surfaceDim,
                surfaceContainer, surfaceContainerHigh, surfaceContainerHighest,
                surfaceContainerLow, surfaceContainerLowest,
                primaryFixed, primaryFixedDim, onPrimaryFixed, onPrimaryFixedVariant,
                secondaryFixed, secondaryFixedDim, onSecondaryFixed, onSecondaryFixedVariant,
                tertiaryFixed, tertiaryFixedDim, onTertiaryFixed, onTertiaryFixedVariant,
            )
        }
        assertEquals(48, roles.size)
        roles.forEach { role -> assertTrue("$role not a palette token", role in tokens) }
    }

    @Test
    fun typography_keeps_material_sizes_and_applies_sans_and_ink() {
        val sans = FontFamily.Monospace
        val typography = deckTypography(sans)

        // Regression for fix round 3, I1: every role used to collapse to one bare 14sp/normal
        // TextStyle, so a DeckField's label was never visibly smaller than its value.
        assertTrue(typography.bodySmall.fontSize < typography.bodyLarge.fontSize)
        assertTrue(typography.labelSmall.fontSize < typography.bodyLarge.fontSize)
        assertEquals(FontWeight.Medium, typography.labelLarge.fontWeight)

        listOf(
            typography.displayLarge, typography.titleLarge, typography.bodyLarge,
            typography.bodySmall, typography.labelLarge,
        ).forEach { style ->
            assertEquals(sans, style.fontFamily)
            assertEquals(DeckColors.Ink, style.color)
        }
    }

    @Test
    fun canela_only_when_both_files_present() {
        val both = listOf("canela-regular.ttf", "canela-medium.ttf").map { "fonts/$it" }
        assertEquals("fonts/canela-regular.ttf" to "fonts/canela-medium.ttf", canelaPaths(both))

        assertNull(canelaPaths(listOf("fonts/canela-regular.ttf")))
        assertNull(canelaPaths(listOf("fonts/canela-medium.ttf")))
        assertNull(canelaPaths(emptyList()))
    }
}
