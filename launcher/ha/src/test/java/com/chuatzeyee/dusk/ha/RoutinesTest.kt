package com.chuatzeyee.dusk.ha

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutinesTest {
    @Test fun `routines are found by the routine prefix and put in the order of a day`() {
        val found = detectDonkeyHome(
            listOf(
                routine("everything_off", "Everything Off"), routine("good_night", "Good Night"), routine("movie_time", "Movie Time"),
                routine("arriving_home", "I'm Home"), routine("leaving_home", "Leaving Home"), routine("good_morning", "Good Morning"),
                Entity("script.notify_everyone", "off", "Notify everyone"), Entity("scene.routine_fake", "x", "Not a script"),
                Entity("script.routine_", "off", "Empty"),
            ),
        )
        assertEquals(
            listOf("Good Morning", "Leaving Home", "I'm Home", "Movie Time", "Good Night", "Everything Off"),
            found.routines.map { it.name },
        )
        assertTrue(found.present)
        assertNull(found.mode)
    }

    @Test fun `the other name for coming home sorts the same way`() {
        val found = detectDonkeyHome(listOf(routine("good_night", "Good Night"), routine("welcome_home", "I'm Home"), routine("good_morning", "Good Morning")))
        assertEquals(listOf("Good Morning", "I'm Home", "Good Night"), found.routines.map { it.name })
    }

    @Test fun `a running routine says so`() {
        assertTrue(detectDonkeyHome(listOf(routine("good_night", "Good Night", running = true))).routines.single().running)
    }

    @Test fun `the house mode and the automatic switch are read when present`() {
        val found = detectDonkeyHome(listOf(houseMode("Night"), Entity(AUTO_PRESENCE_ID, "on", "Automatic leave and arrive")))
        assertEquals(HouseMode(HOUSE_MODE_ID, "Night", listOf("Home", "Away", "Night")), found.mode)
        assertTrue(found.mode!!.guarded)
        assertEquals(true, found.autoPresence)
        assertTrue(found.present)
        assertFalse(HouseMode(HOUSE_MODE_ID, "Home", emptyList()).guarded)
    }

    @Test fun `a plain home assistant has no donkeyhome`() {
        val found = detectDonkeyHome(listOf(light("a", true), Entity("script.bedtime", "off", "Bedtime"), Entity("input_select.other", "x", "Other")))
        assertFalse(found.present)
        assertTrue(found.routines.isEmpty())
        assertNull(found.autoPresence)
    }

    @Test fun `a house mode that is not answering is ignored`() {
        assertNull(detectDonkeyHome(listOf(Entity(HOUSE_MODE_ID, STATE_UNAVAILABLE, "House mode"))).mode)
    }
}
