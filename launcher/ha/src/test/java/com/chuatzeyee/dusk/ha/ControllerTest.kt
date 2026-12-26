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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The screen's behaviour without a phone: a made up server behind a fake transport, a vault in memory, virtual time. */
@OptIn(ExperimentalCoroutinesApi::class)
class ControllerTest {
    private val home = "http://home.test:8123"
    private val areasJson =
        """{"areas":[{"id":"hall","name":"Hall","entities":["light.hall_light","lock.front_door","climate.hall_climate"]},
                     {"id":"study","name":"Study","entities":["light.desk"]}],"important":[]}"""

    /** A small server: it keeps states, applies the service calls it understands, and can be told to misbehave. */
    private class Server {
        val states = mutableMapOf(
            "light.hall_light" to "off", "light.desk" to "on", "lock.front_door" to "locked", "climate.hall_climate" to "cool",
            "script.routine_good_night" to "off", "person.a" to "home",
        )
        var failWith: HttpAnswer? = null
        val calls = mutableListOf<String>()
        fun body(): String = states.entries.joinToString(",", "[", "]") { (id, state) ->
            val extra = if (id.startsWith("climate.")) ""","temperature":24,"target_temp_step":1""" else ""
            """{"entity_id":"$id","state":"$state","attributes":{"friendly_name":"${nameFromId(id)}"$extra}}"""
        }
    }

    private fun transport(server: Server, areas: String) = FakeTransport { request ->
        server.failWith ?: when {
            request.url.endsWith("/api/") -> ok(API_RUNNING)
            request.url.endsWith("/api/states") -> ok(server.body())
            request.url.endsWith("/api/template") -> ok(areas)
            "/api/services/" in request.url -> {
                val service = request.url.substringAfter("/api/services/")
                val id = Regex(""""entity_id":"([^"]+)"""").find(request.body.orEmpty())?.groupValues?.get(1).orEmpty()
                server.calls += "$service $id"
                when (service) {
                    "light/turn_on" -> server.states[id] = "on"
                    "light/turn_off" -> server.states[id] = "off"
                    "lock/unlock" -> server.states[id] = "unlocked"
                    "lock/lock" -> server.states[id] = "locked"
                }
                ok("[]")
            }
            else -> HttpAnswer.Got(404, "")
        }
    }

    private class Rig(val c: HaController, val server: Server, val transport: FakeTransport, val vault: FakeVault)

    private fun TestScope.rig(setUp: Boolean = true, areas: String = areasJson): Rig {
        val server = Server()
        val transport = transport(server, areas)
        val vault = if (setUp) FakeVault(HaPrefs(address = home), Outcome.Ok("made-up-token")) else FakeVault()
        val dispatcher = StandardTestDispatcher(testScheduler)
        val controller = HaController(vault, backgroundScope, transport, dispatcher, clock = { testScheduler.currentTime })
        return Rig(controller, server, transport, vault)
    }

    /** Starts the controller and its watching loop, the way the screen does while it is visible. */
    private suspend fun TestScope.open(rig: Rig) {
        rig.c.start()
        watchNow(rig)
    }

    private fun TestScope.watchNow(rig: Rig) {
        val session = rig.c.session ?: return
        backgroundScope.launch { rig.c.watch(session) }
        runCurrent()
    }

    private fun line(rig: Rig, title: String) = rig.c.lines.first { it.title == title }

    // ---- starting ----

    @Test fun `with nothing saved the screen opens on setup and Back closes it`() = runTest {
        val rig = rig(setUp = false)
        open(rig)
        assertEquals(Page.Setup, rig.c.page)
        assertNotNull(rig.c.wizard)
        assertTrue("nothing is asked with a token", rig.transport.asked.all { it.token == null })
        assertFalse(rig.c.back())
    }

    @Test fun `with a saved connection it loads the home and its rooms`() = runTest {
        val rig = rig()
        open(rig)
        assertEquals(Page.Overview, rig.c.page)
        assertEquals("A is home", rig.c.header.headline)
        assertEquals(listOf("Hall", "Study"), rig.c.lines.filter { it.target is Target.OpenRoom }.map { it.title })
        assertNull(rig.c.problem)
    }

    @Test fun `it refreshes every few seconds while watched and asks for rooms far less often`() = runTest {
        val rig = rig()
        open(rig)
        advanceTimeBy(5_000 * 4 + 1)
        assertEquals(5, rig.transport.asked.count { it.url.endsWith("/api/states") })
        assertEquals(1, rig.transport.asked.count { it.url.endsWith("/api/template") })
        advanceTimeBy(60_000)
        assertEquals(2, rig.transport.asked.count { it.url.endsWith("/api/template") })
    }

    // ---- the wizard and the away address ----

    private class Live(val c: HaController, val home: FakeHome, val lan: FakeLan, val vault: FakeVault)

    private fun TestScope.live(vault: FakeVault = FakeVault()): Live {
        val home = FakeHome()
        home.statesBody = statesJson(light("a", true), person("p", true, "Alex"))
        home.areasBody = """{"areas":[{"id":"hall","name":"Hall","entities":["light.a"]}],"important":[]}"""
        val lan = FakeLan(announced = listOf(Announced(mapOf("location_name" to "Our Home"), "192.168.50.10", 8123)))
        val c = HaController(vault, backgroundScope, home, StandardTestDispatcher(testScheduler), clock = { testScheduler.currentTime }, lan = lan)
        return Live(c, home, lan, vault)
    }

    @Test fun `the first run finds the home, signs in and lands on the overview`() = runTest {
        val live = live()
        live.c.start()
        runCurrent()
        val wizard = live.c.wizard
        assertNotNull(wizard)
        assertEquals(listOf("Our Home"), wizard!!.state.finds.map { it.name })
        wizard.enter()
        wizard.signIn("alex", "open sesame")
        runCurrent()
        assertEquals(WizardStep.CONNECTED, wizard.state.step)
        assertEquals(Page.Setup, live.c.page)
        wizard.enter()
        assertEquals(Page.Overview, live.c.page)
        assertNull(live.c.wizard)
        assertEquals("Alex is home", live.c.header.headline)
        assertEquals("http://192.168.50.10:8123", live.c.prefs.address)
        assertEquals("the search is over", 0, live.lan.listening)

        val session = live.c.session
        backgroundScope.launch { live.c.watch(session!!) }
        runCurrent()
        assertNull(live.c.problem)
        assertEquals("the token from signing in is used, not fetched again", 1, live.home.count("/auth/token"))
    }

    @Test fun `Back on the wizard's first page closes the screen and stops the search`() = runTest {
        val live = live()
        live.c.start()
        runCurrent()
        assertEquals(1, live.lan.listening)
        assertFalse(live.c.back())
        runCurrent()
        assertEquals(0, live.lan.listening)
    }

    @Test fun `when the home signs the phone out, one row leads back to signing in`() = runTest {
        val saved = FakeVault(HaPrefs(address = "http://192.168.50.10:8123", homeName = "Our Home"), Outcome.Ok(Secret.Refresh("made-up-refresh").encoded()))
        val live = live(saved)
        live.c.start()
        val first = live.c.session
        backgroundScope.launch { live.c.watch(first!!) }
        runCurrent()
        assertEquals("Alex is home", live.c.header.headline)

        live.home.refreshValid = false
        live.home.expireAccess()
        advanceTimeBy(5_001)
        assertEquals(Problem.SIGN_IN_AGAIN, live.c.problem)
        assertEquals(listOf("Try again", "Sign in again"), live.c.lines.map { it.title })
        val asked = live.home.asked.size
        advanceTimeBy(60_000)
        assertEquals("it does not keep asking", asked, live.home.asked.size)

        live.c.activate(live.c.lines.first { it.title == "Sign in again" })
        val wizard = live.c.wizard!!
        assertEquals(WizardStep.SIGN_IN, wizard.state.step)
        assertEquals("Sign in to Our Home", pageOf(wizard.state).headline)
        live.home.refreshValid = true
        wizard.signIn("alex", "open sesame")
        runCurrent()
        wizard.enter()
        assertEquals(Page.Overview, live.c.page)
        assertNull(live.c.problem)
    }

    @Test fun `the away address is checked, saved, and can be removed`() = runTest {
        val rig = rig()
        open(rig)
        rig.c.activate(line(rig, "Home settings"))
        assertEquals("Not set", line(rig, "Address when away from home").value)
        rig.c.activate(line(rig, "Address when away from home"))
        assertEquals(Page.Away, rig.c.page)
        rig.c.saveAway("ftp://away.test")
        assertTrue(rig.c.awayMessage.orEmpty().contains("http or https"))
        assertEquals("", rig.vault.saved.awayAddress)

        rig.c.saveAway(" https://away.test/ ")
        runCurrent()
        assertEquals("https://away.test", rig.vault.saved.awayAddress)
        assertEquals(Page.Manage, rig.c.page)
        assertEquals("Set", line(rig, "Address when away from home").value)
        assertTrue(rig.c.notice.orEmpty().startsWith("Saved."))

        rig.c.activate(line(rig, "Address when away from home"))
        rig.c.saveAway("")
        runCurrent()
        assertEquals("", rig.vault.saved.awayAddress)
    }

    // ---- failures while running ----

    @Test fun `a failure before anything loaded shows a calm sentence and a retry`() = runTest {
        val rig = rig()
        rig.server.failWith = HttpAnswer.Failed(Problem.TIMED_OUT)
        open(rig)
        assertEquals("Not connected", rig.c.header.headline)
        assertEquals(Problem.TIMED_OUT.sentence, rig.c.header.sentence)
        assertEquals(listOf("Try again", "Sign in again"), rig.c.lines.map { it.title })
        rig.server.failWith = null
        advanceTimeBy(15_001)
        assertEquals("it also retries by itself", "A is home", rig.c.header.headline)
    }

    @Test fun `a failure after loading keeps the last picture and says so`() = runTest {
        val rig = rig()
        open(rig)
        rig.server.failWith = HttpAnswer.Got(200, "[{\"entity_id\":")
        advanceTimeBy(5_001)
        assertEquals(Problem.BAD_ANSWER, rig.c.problem)
        assertNotNull(rig.c.snapshot)
        assertTrue(rig.c.header.sentence.endsWith("Showing what was last known."))
        rig.server.failWith = null
        advanceTimeBy(15_001)
        assertNull(rig.c.problem)
    }

    @Test fun `a token that stops working ends the asking until the user tries again`() = runTest {
        val rig = rig()
        open(rig)
        rig.server.failWith = HttpAnswer.Got(401, "")
        advanceTimeBy(5_001)
        assertEquals(Problem.TOKEN_REFUSED, rig.c.problem)
        assertEquals(Problem.TOKEN_REFUSED.sentence, rig.c.header.sentence)
        val asked = rig.transport.asked.size
        advanceTimeBy(120_000)
        assertEquals(asked, rig.transport.asked.size)

        rig.server.failWith = null
        rig.c.activate(line(rig, "Try again"))
        runCurrent()
        watchNow(rig)
        assertNull(rig.c.problem)
        assertEquals("A is home", rig.c.header.headline)
    }

    // ---- keys ----

    @Test fun `typing filters, Enter acts on the top row, Back clears`() = runTest {
        val rig = rig()
        open(rig)
        assertEquals(-1, rig.c.highlight)
        rig.c.enter()
        assertTrue("Enter does nothing before a row is highlighted", rig.server.calls.isEmpty())

        "light".forEach(rig.c::type)
        assertEquals(listOf("Hall light"), rig.c.lines.map { it.title })
        assertEquals(0, rig.c.highlight)
        rig.c.enter()
        assertEquals("Turning on Hall light", rig.c.notice)
        runCurrent()
        assertEquals(listOf("light/turn_on light.hall_light"), rig.server.calls)
        advanceTimeBy(401)
        assertEquals("the picture is refreshed right after acting", "On", rig.c.lines.single().value)

        rig.c.erase()
        assertEquals("ligh", rig.c.query)
        assertTrue(rig.c.back())
        assertEquals("", rig.c.query)
        assertEquals(Page.Overview, rig.c.page)
    }

    @Test fun `a leading space is not a filter`() = runTest {
        val rig = rig()
        open(rig)
        rig.c.type(' ')
        assertEquals("", rig.c.query)
    }

    @Test fun `arrows move the highlight and it follows its row when the list changes`() = runTest {
        val rig = rig()
        open(rig)
        rig.c.move(1)
        assertEquals(0, rig.c.highlight)
        rig.c.move(-1)
        assertEquals(0, rig.c.highlight)
        repeat(50) { rig.c.move(1) }
        assertEquals(rig.c.lines.lastIndex, rig.c.highlight)
        assertEquals("Home settings", rig.c.lines[rig.c.highlight].title)
        rig.server.states["light.hall_light"] = "on"
        advanceTimeBy(5_001)
        assertEquals("a new row above does not move the highlight off its row", "Home settings", rig.c.lines[rig.c.highlight].title)
    }

    @Test fun `opening a room and Back`() = runTest {
        val rig = rig()
        open(rig)
        rig.c.activate(line(rig, "Hall"))
        assertEquals(Page.RoomPage("hall"), rig.c.page)
        assertEquals("Hall", rig.c.header.label)
        assertEquals(listOf("Light", "Climate", "Front door"), rig.c.lines.map { it.title })
        assertTrue(rig.c.back())
        assertEquals(Page.Overview, rig.c.page)
        assertFalse(rig.c.back())
    }

    // ---- locks, climate ----

    @Test fun `unlocking needs a deliberate second choice`() = runTest {
        val rig = rig()
        open(rig)
        rig.c.activate(line(rig, "Hall"))
        val door = line(rig, "Front door")
        rig.c.activate(door)
        assertEquals(listOf("Yes, unlock", "Keep locked"), rig.c.openControls.map { it.label })
        rig.c.enter()
        runCurrent()
        assertTrue("Enter on the open row keeps it locked", rig.server.calls.isEmpty())
        assertNull(rig.c.opened)

        rig.c.activate(door)
        assertTrue("Back leaves the question", rig.c.back())
        assertNull(rig.c.opened)
        assertEquals(Page.RoomPage("hall"), rig.c.page)

        rig.c.activate(door)
        assertTrue(rig.c.digit(1))
        runCurrent()
        assertEquals(listOf("lock/unlock lock.front_door"), rig.server.calls)
        advanceTimeBy(401)

        rig.c.activate(line(rig, "Front door"))
        runCurrent()
        assertEquals("locking again is one tap", "lock/lock lock.front_door", rig.server.calls.last())
    }

    @Test fun `climate opens with steps and stays open while stepping`() = runTest {
        val rig = rig()
        open(rig)
        rig.c.activate(line(rig, "Hall"))
        rig.c.activate(line(rig, "Climate"))
        assertEquals(listOf("Cooler", "Warmer", "Turn off"), rig.c.openControls.map { it.label })
        rig.c.moveControl(1)
        rig.c.enter()
        runCurrent()
        assertEquals(listOf("climate/set_temperature climate.hall_climate"), rig.server.calls)
        assertNotNull("the row stays open for the next step", rig.c.opened)
        assertFalse(rig.c.digit(9))
        assertTrue(rig.c.digit(3))
        runCurrent()
        assertEquals("climate/turn_off climate.hall_climate", rig.server.calls.last())
        assertNull(rig.c.opened)
    }

    @Test fun `a sensor only reports`() = runTest {
        val rig = rig()
        rig.server.states["sensor.hall_temperature"] = "26"
        open(rig)
        "hall temp".forEach(rig.c::type)
        rig.c.enter()
        assertTrue(rig.c.notice.orEmpty().contains("only reports"))
        assertTrue(rig.server.calls.isEmpty())
    }

    @Test fun `a failed action is explained and the notice fades`() = runTest {
        val rig = rig()
        open(rig)
        "desk".forEach(rig.c::type)
        rig.server.failWith = HttpAnswer.Got(500, "")
        rig.c.enter()
        runCurrent()
        assertEquals(Problem.SERVER_TROUBLE.sentence, rig.c.notice)
        advanceTimeBy(5_001)
        assertNull(rig.c.notice)
    }

    // ---- pins, hidden rooms, forgetting ----

    @Test fun `pinning puts a row on top and is stored`() = runTest {
        val rig = rig()
        open(rig)
        "good".forEach(rig.c::type)
        rig.c.more()
        assertEquals(listOf("Pin to the top"), rig.c.openControls.map { it.label })
        rig.c.enter()
        runCurrent()
        assertEquals(listOf("script.routine_good_night"), rig.vault.saved.pinned)
        rig.c.back()
        assertEquals("Routine good night", rig.c.lines.first().title)
        assertEquals("Pinned", (rig.c.rows.first() as Head).label)

        rig.c.more(rig.c.lines.first())
        assertEquals(listOf("Unpin"), rig.c.openControls.map { it.label })
        rig.c.chooseControl(0)
        runCurrent()
        assertTrue(rig.vault.saved.pinned.isEmpty())
    }

    @Test fun `hiding a room removes it, and the settings page brings it back`() = runTest {
        val rig = rig()
        open(rig)
        rig.c.more(line(rig, "Study"))
        rig.c.enter()
        runCurrent()
        assertEquals(listOf("study"), rig.vault.saved.hiddenRooms)
        assertTrue(rig.c.lines.none { it.title == "Study" })

        rig.c.activate(line(rig, "Home settings"))
        assertEquals(Page.Manage, rig.c.page)
        rig.c.activate(line(rig, "Study"))
        runCurrent()
        assertTrue(rig.vault.saved.hiddenRooms.isEmpty())
    }

    @Test fun `forgetting asks first, then clears everything and returns to setup`() = runTest {
        val rig = rig()
        open(rig)
        rig.c.activate(line(rig, "Home settings"))
        rig.c.activate(line(rig, "Forget this home"))
        rig.c.enter()
        runCurrent()
        assertFalse("Enter rests on keeping it", rig.vault.forgotten)
        rig.c.activate(line(rig, "Forget this home"))
        rig.c.digit(1)
        runCurrent()
        assertTrue(rig.vault.forgotten)
        assertEquals(Page.Setup, rig.c.page)
        assertNull(rig.c.session)
        assertNull(rig.c.snapshot)
    }

    @Test fun `a token that is not an administrator's still gets a working home, listed together`() = runTest {
        val rig = rig()
        val server = rig.server
        val transport = FakeTransport { request ->
            if (request.url.endsWith("/api/template")) HttpAnswer.Got(401, "") else ok(server.body())
        }
        val controller = HaController(rig.vault, backgroundScope, transport, StandardTestDispatcher(testScheduler), clock = { testScheduler.currentTime })
        controller.start()
        val session = controller.session
        assertNotNull(session)
        backgroundScope.launch { controller.watch(session!!) }
        runCurrent()
        assertNull(controller.problem)
        assertTrue(controller.header.sentence.contains("administrator"))
        assertTrue(controller.lines.any { it.title == "All devices" })
    }
}
