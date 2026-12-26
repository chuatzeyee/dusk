package com.chuatzeyee.dusk.ha

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pinned tiles on the launcher's home: which show, how each looks, what a tap does, and when the server is asked. */
@OptIn(ExperimentalCoroutinesApi::class)
class PinsTest {
    private val lamp = light("desk", true, "Desk lamp")
    private val aircon = climate("bedroom", "cool", target = 24.0, current = 26.0, name = "Bedroom aircon")
    private val night = routine("good_night", "Good Night")
    private val door = lock("front_door", "locked", "Front door")
    private val snap = Snapshot(listOf(lamp, aircon, night, door, light("other", false, "Other lamp")))

    // ---- which pins ----

    @Test fun `pins show in the user's own order, entities and routines alike`() {
        val prefs = HaPrefs(pinned = listOf("script.routine_good_night", "light.desk", "climate.bedroom"))
        assertEquals(listOf("Good Night", "Desk lamp", "Bedroom aircon"), pinTiles(snap, prefs, 3).map { it.name })
    }

    @Test fun `no more than the cap, and a pin that is gone leaves no hole`() {
        val prefs = HaPrefs(pinned = listOf("light.gone", "light.desk", "light.desk", "climate.bedroom", "lock.front_door", "script.routine_good_night"))
        assertEquals(listOf("Desk lamp", "Bedroom aircon"), pinTiles(snap, prefs, 2).map { it.name })
        assertEquals(listOf("Desk lamp", "Bedroom aircon", "Front door"), pinTiles(snap, prefs, 3).map { it.name })
        assertEquals(4, pinTiles(snap, prefs, 99).size)
        assertEquals(listOf("Desk lamp"), pinTiles(snap, prefs, 1).map { it.name })
    }

    @Test fun `nothing when nothing is pinned, the cap is zero, or there is no picture of the home`() {
        assertTrue(pinTiles(snap, HaPrefs(), 3).isEmpty())
        assertTrue(pinTiles(snap, HaPrefs(pinned = listOf("light.desk")), 0).isEmpty())
        assertTrue(pinTiles(snap, HaPrefs(pinned = listOf("light.desk")), -1).isEmpty())
        assertTrue(pinTiles(null, HaPrefs(pinned = listOf("light.desk")), 3).isEmpty())
        assertTrue(pinTiles(snap, HaPrefs(pinned = listOf("light.gone")), 3).isEmpty())
    }

    // ---- how each looks ----

    @Test fun `a lit lamp is warm, other things that are on are calm, the rest are plain`() {
        assertEquals(PinTile("light.desk", Icon.BULB, "Desk lamp", Tone.WARM), pinTileOf(lamp))
        assertEquals(Tone.OFF, pinTileOf(light("a", false)).tone)
        assertEquals(Tone.CALM, pinTileOf(Entity("switch.plug", "on", "Plug")).tone)
        assertEquals(Tone.OFF, pinTileOf(Entity("switch.plug", "off", "Plug")).tone)
        assertEquals(Tone.CALM, pinTileOf(Entity("fan.a", "on", "Fan")).tone)
        assertEquals(Tone.CALM, pinTileOf(Entity("media_player.a", "playing", "Speaker")).tone)
        assertEquals(Tone.OFF, pinTileOf(Entity("media_player.a", "paused", "Speaker")).tone)
        assertEquals(Tone.CALM, pinTileOf(Entity("input_boolean.a", "on", "Guest mode")).tone)
        assertEquals(Tone.CALM, pinTileOf(routine("x", "X", running = true)).tone)
        assertEquals(PinTile("script.routine_good_night", Icon.MOON, "Good Night", Tone.OFF), pinTileOf(night))
        assertEquals(Icon.SPARKLE, pinTileOf(Entity("scene.dinner", "x", "Dinner")).icon)
    }

    @Test fun `climate shows its temperature in place of a state word`() {
        assertEquals(PinTile("climate.bedroom", Icon.SNOWFLAKE, "Bedroom aircon", Tone.CALM, figure = "24°"), pinTileOf(aircon))
        val off = pinTileOf(aircon.copy(state = "off"))
        assertEquals("off shows what the room is at", "26°", off.figure)
        assertEquals(Tone.OFF, off.tone)
        assertEquals("", pinTileOf(climate("x", "off")).figure)
        assertEquals("", pinTileOf(lamp).figure)
    }

    @Test fun `a lock shows its padlock, and something not answering is plain and dimmed`() {
        assertEquals(Icon.LOCK, pinTileOf(door).icon)
        assertEquals(Icon.LOCK_OPEN, pinTileOf(lock("front_door", "unlocked")).icon)
        val gone = pinTileOf(Entity("light.a", STATE_UNAVAILABLE, "A"))
        assertFalse(gone.answering)
        assertEquals(Tone.OFF, gone.tone)
    }

    // ---- what a tap does ----

    @Test fun `everyday things act at once`() {
        fun service(e: Entity) = (pinTap(e) as PinTap.Act).call.let { "${it.domain}.${it.service}" }
        assertEquals("light.turn_off", service(lamp))
        assertEquals("light.turn_on", service(light("a", false)))
        assertEquals("switch.turn_on", service(Entity("switch.a", "off", "A")))
        assertEquals("fan.turn_off", service(Entity("fan.a", "on", "A")))
        assertEquals("script.turn_on", service(night))
        assertEquals("scene.turn_on", service(Entity("scene.a", "x", "A")))
        assertEquals("media_player.media_pause", service(Entity("media_player.a", "playing", "A")))
        assertEquals("media_player.media_play", service(Entity("media_player.a", "paused", "A")))
        assertEquals("locking is safe, so it is done at once", "lock.lock", service(lock("a", "unlocked")))
    }

    @Test fun `anything with a question or a control opens the full screen`() {
        assertEquals("unlocking always asks, and it asks on the full screen", PinTap.Open, pinTap(door))
        assertEquals(PinTap.Open, pinTap(lock("a", "jammed")))
        assertEquals(PinTap.Open, pinTap(aircon))
        assertEquals(PinTap.Open, pinTap(Entity("cover.a", "open", "A")))
        assertEquals(PinTap.Open, pinTap(Entity("vacuum.a", "docked", "A")))
        assertEquals(PinTap.Open, pinTap(houseMode("Home")))
        assertEquals(PinTap.Open, pinTap(sensor("t", "20", "temperature")))
        assertEquals(PinTap.Open, pinTap(Entity("light.a", STATE_UNAVAILABLE, "A")))
    }

    // ---- when the server is asked ----

    private class Rig(val c: HaController, val home: FakeHome, val vault: FakeVault)

    private fun TestScope.rig(vault: FakeVault? = null): Rig {
        val home = FakeHome()
        home.statesBody = statesJson(light("desk", false, "Desk lamp"), routine("good_night", "Good Night"))
        val saved = vault ?: FakeVault(HaPrefs(address = home.base, pinned = listOf("light.desk", "script.routine_good_night")), Outcome.Ok(Secret.Refresh(home.refreshToken).encoded()))
        val c = HaController(
            saved, backgroundScope, home, StandardTestDispatcher(testScheduler), clock = { testScheduler.currentTime },
            refreshMs = PINS_REFRESH_MS, rooms = false, wizardOnStart = false,
        )
        return Rig(c, home, saved)
    }

    /** What the composable does while the launcher's home is in front. */
    private fun TestScope.resume(rig: Rig) = backgroundScope.launch { rig.c.keepFresh() }.also { runCurrent() }

    @Test fun `not set up means nothing is drawn, nothing is asked, and no wizard starts`() = runTest {
        val rig = rig(FakeVault())
        resume(rig)
        assertNull(rig.c.shown)
        assertTrue(pinTiles(rig.c.shown, rig.c.prefs, 3).isEmpty())
        assertNull(rig.c.wizard)
        assertTrue(rig.home.asked.isEmpty())
        advanceTimeBy(120_000)
        assertTrue(rig.home.asked.isEmpty())
    }

    @Test fun `it asks every fifteen seconds while resumed, never for rooms, and stops when paused`() = runTest {
        val rig = rig()
        val job = resume(rig)
        assertEquals(listOf("Desk lamp", "Good Night"), pinTiles(rig.c.shown, rig.c.prefs, 3).map { it.name })
        assertEquals(1, rig.home.count("/api/states"))
        advanceTimeBy(15_000 * 3 + 1)
        assertEquals(4, rig.home.count("/api/states"))
        assertEquals("the pins do not need rooms", 0, rig.home.count("/api/template"))
        assertEquals("one sign in renewal serves every request", 1, rig.home.count("/auth/token"))

        job.cancel()
        advanceTimeBy(120_000)
        assertEquals("paused or gone: nothing more is asked", 4, rig.home.count("/api/states"))
    }

    @Test fun `a tap changes the pill at once and it goes back when the server refuses`() = runTest {
        val rig = rig()
        resume(rig)
        val lampNow = { rig.c.shown!!.entity("light.desk")!! }
        rig.home.overrides["/api/services/light/turn_on"] = HttpAnswer.Got(500, "")
        rig.c.press((pinTap(lampNow()) as PinTap.Act).call)
        assertEquals(Tone.WARM, pinTileOf(lampNow()).tone)
        runCurrent()
        assertEquals("refused, so it is quietly off again", Tone.OFF, pinTileOf(lampNow()).tone)
    }

    @Test fun `a home that stops answering is noticed, and comes back by itself`() = runTest {
        val rig = rig()
        resume(rig)
        rig.home.down = HttpAnswer.Failed(Problem.UNREACHABLE)
        advanceTimeBy(15_001)
        assertEquals("the row hides while this is set", Problem.UNREACHABLE, rig.c.problem)
        rig.home.down = null
        advanceTimeBy(15_001)
        assertNull(rig.c.problem)
    }

    @Test fun `after a refused sign in it does not ask again until the connection is saved anew`() = runTest {
        val rig = rig()
        resume(rig)
        rig.home.refreshValid = false
        rig.home.expireAccess()
        advanceTimeBy(15_001)
        assertEquals(Problem.SIGN_IN_AGAIN, rig.c.problem)
        assertNull(rig.c.shown)
        val asked = rig.home.asked.size
        advanceTimeBy(120_000)
        resume(rig)
        resume(rig)
        assertEquals("coming back to the home screen does not ask either", asked, rig.home.asked.size)

        // The user signs in again in the full screen: the saved connection changes.
        rig.home.refreshValid = true
        rig.vault.saved = rig.vault.saved.copy(awayAddress = "https://away.test")
        resume(rig)
        assertNull(rig.c.problem)
        assertEquals(listOf("Desk lamp", "Good Night"), pinTiles(rig.c.shown, rig.c.prefs, 3).map { it.name })
    }

    @Test fun `pins changed in the full screen show the next time the home is in front`() = runTest {
        val rig = rig()
        val first = resume(rig)
        first.cancel()
        rig.vault.saved = rig.vault.saved.copy(pinned = listOf("script.routine_good_night"))
        resume(rig)
        assertEquals(listOf("Good Night"), pinTiles(rig.c.shown, rig.c.prefs, 3).map { it.name })
    }
}
