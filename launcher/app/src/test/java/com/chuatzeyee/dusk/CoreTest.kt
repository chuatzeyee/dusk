package com.chuatzeyee.dusk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreTest {
    // Settings
    @Test fun settingsRoundTrip() {
        val s = Settings(theme = "paper", favourites = listOf("a", "b"), shortcuts = mapOf("d" to "a"))
        assertEquals(s, parseSettings(s.toJson()).getOrThrow())
    }
    @Test fun rubbishBackupFails() {
        assertTrue(parseSettings("nope").isFailure)
        assertTrue(parseSettings("").isFailure)
        assertTrue(parseSettings("""{"theme": 5, "favourites": "x"}""").isFailure)
    }
    @Test fun unknownFieldIgnoredAndValuesClamped() {
        val s = parseSettings("""{"fromTheFuture": 1, "theme": "neon", "shade": 9, "clockSize": 999,
            "shortcuts": {"D": "a", "dd": "a", "e": "a"}, "gestures": {"swipeUp": "explode"}}""").getOrThrow()
        assertEquals("nightfall", s.theme)
        assertEquals(1f, s.shade)
        assertEquals(110, s.clockSize)
        assertEquals(mapOf("e" to "a"), s.shortcuts)
        assertEquals(Settings().gestures, s.gestures)      // a bad action falls back to the default, not to nothing
    }
    @Test fun favouritesCappedAndDistinct() {
        val s = Settings(favourites = (1..12).map { "app$it" } + "app1").sanitized()
        assertEquals(MAX_FAVOURITES, s.favourites.size)
    }
    @Test fun prunedDropsMissingApps() {
        val s = Settings(favourites = listOf("a", "gone"), shortcuts = mapOf("d" to "gone", "r" to "a"),
            hidden = setOf("gone"), renames = mapOf("gone" to "x", "a" to "y")).pruned(setOf("a"))
        assertEquals(listOf("a"), s.favourites)
        assertEquals(mapOf("r" to "a"), s.shortcuts)
        assertTrue(s.hidden.isEmpty())
        assertEquals(mapOf("a" to "y"), s.renames)
    }

    // Search
    private val names = listOf("1" to "Android Dev", "2" to "Device care", "3" to "Deckie", "4" to "ReadEra", "5" to "Camera")
    @Test fun prefixBeatsWordPrefix() = assertEquals(listOf("3", "2", "1"), rank("de", names).take(3))
    @Test fun subsequenceMatches() = assertEquals(listOf("4"), rank("rra", names))
    @Test fun noMatchIsEmpty() = assertTrue(rank("zzz", names).isEmpty() && rank("  ", names).isEmpty())
    @Test fun sameLabelTwiceReturnsBoth() =
        assertEquals(listOf("p", "w"), rank("mail", listOf("w" to "Mail", "p" to "Mail")).sorted())
    @Test fun caseAndSpacesIgnored() = assertEquals("5", rank(" CAM ", names).first())

    // Keys
    private val router get() = KeyRouter(mapOf('d' to "deckie"))
    @Test fun unassignedLetterTypesOnceWhenHeld() {
        val r = router
        val actions = (0..5).map { r.down('x', it, it >= 1) } + r.up('x')
        assertEquals(listOf(KeyAction.Type('x')), actions.filter { it != KeyAction.None })
    }
    @Test fun assignedLetterHeldLaunchesOnce() {
        val r = router
        val actions = (0..5).map { r.down('d', it, it >= 1) } + r.up('d')
        assertEquals(listOf(KeyAction.Launch("deckie")), actions.filter { it != KeyAction.None })
    }
    @Test fun assignedLetterTappedTypes() {
        val r = router
        assertEquals(KeyAction.None, r.down('d', 0, false))
        assertEquals(KeyAction.Type('d'), r.up('d'))
    }
    @Test fun upperCaseUsesSameShortcut() {
        val r = router
        r.down('D', 0, false)
        assertEquals(KeyAction.Launch("deckie"), r.down('D', 1, true))
    }
    @Test fun strayKeyUpDoesNothing() = assertEquals(KeyAction.None, router.up('d'))
    @Test fun overlappingShortcutKeysBothResolve() {
        val r = KeyRouter(mapOf('d' to "deckie", 'e' to "email"))
        r.down('d', 0, false); r.down('e', 0, false)
        assertEquals(KeyAction.Type('e'), r.up('e'))
        assertEquals(KeyAction.Launch("deckie"), r.down('d', 1, true))
        assertEquals(KeyAction.None, r.up('d'))
    }
    @Test fun olderSavedFileGetsNewGestureDefaults() {
        val s = parseSettings("""{"gestures": {"swipeUp": "apps", "doubleTap": "none"}}""").getOrThrow()
        assertEquals("sessions", s.gestures["swipeLeft"])
        assertEquals("house", s.gestures["swipeRight"])
        assertEquals("none", s.gestures["doubleTap"])    // a deliberate "nothing" is kept
    }
    @Test fun indexJumpsToLetterOrTheNextOneWithApps() {
        val starts = mapOf("A" to 0, "C" to 2, "#" to 9)
        assertEquals(0, com.chuatzeyee.dusk.ui.jumpTarget("A", starts))
        assertEquals(2, com.chuatzeyee.dusk.ui.jumpTarget("B", starts))      // no B: the next section
        assertEquals(9, com.chuatzeyee.dusk.ui.jumpTarget("Z", starts))      // nothing after Z but "#"
        assertEquals(9, com.chuatzeyee.dusk.ui.jumpTarget("#", starts))
        assertEquals(null, com.chuatzeyee.dusk.ui.jumpTarget("A", emptyMap()))
    }
}
