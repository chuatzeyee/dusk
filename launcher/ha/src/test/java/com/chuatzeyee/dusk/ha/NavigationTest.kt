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

/**
 * Nobody gets stuck. From every page and state, pressing Back again and again leaves the screen within a few
 * presses, each press changes something, and Close leaves at once.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class NavigationTest {
    private val announcement = Announced(mapOf("location_name" to "Our Home"), "192.168.50.10", 8123)
    private val maxPresses = 6

    private class Rig(val c: HaController, val home: FakeHome, val lan: FakeLan)

    private fun TestScope.rig(lan: FakeLan = FakeLan(announced = listOf(announcement)), vault: FakeVault = FakeVault()): Rig {
        val home = FakeHome()
        home.statesBody = statesJson(light("hall_light", false, "Hall light"), lock("front_door", "locked", "Front door"), person("p", true, "Alex"))
        home.areasBody = """{"areas":[{"id":"hall","name":"Hall","entities":["light.hall_light","lock.front_door"]}],"important":[]}"""
        val c = HaController(vault, backgroundScope, home, StandardTestDispatcher(testScheduler), clock = { testScheduler.currentTime }, lan = lan)
        return Rig(c, home, lan)
    }

    private val saved get() = FakeVault(HaPrefs(address = "http://192.168.50.10:8123", homeName = "Our Home"), Outcome.Ok("made-up-long-lived"))

    /** What can be seen of where the user is, to tell that a press of Back changed something. */
    private fun place(c: HaController) = listOf(c.pages, c.query, c.opened, c.wizard?.state?.step, c.wizard?.state?.busy)

    /** Presses Back until the screen would close. Fails when that takes too long or a press does nothing. */
    private fun backOut(c: HaController): Int {
        var presses = 0
        while (true) {
            val before = place(c)
            presses++
            assertTrue("Back pressed $presses times and still not out", presses <= maxPresses)
            if (!c.back()) return presses
            assertTrue("a press of Back must change something: $before", before != place(c))
        }
    }

    private suspend fun TestScope.firstRun(lan: FakeLan = FakeLan(announced = listOf(announcement))): Rig {
        val rig = rig(lan)
        rig.c.start()
        runCurrent()
        return rig
    }

    private suspend fun TestScope.live(): Rig {
        val rig = rig(vault = saved)
        rig.c.start()
        val session = rig.c.session
        assertNotNull(session)
        backgroundScope.launch { rig.c.watch(session!!) }
        runCurrent()
        return rig
    }

    private fun wizard(rig: Rig): Wizard = requireNotNull(rig.c.wizard) { "the wizard should be showing" }

    // ---- every wizard state ----

    /** Each wizard state by name, and how to get a fresh screen into it. */
    private fun TestScope.wizardStates(): Map<String, suspend () -> Rig> = mapOf(
        "searching, nothing yet" to { firstRun(FakeLan()) },
        "one home found" to { firstRun() },
        "nothing found" to { firstRun(FakeLan()).also { advanceTimeBy(8_001) } },
        "looking harder" to { firstRun(FakeLan()).also { advanceTimeBy(8_001); wizard(it).act(WizardAction.LOOK_HARDER) } },
        "looked harder, nothing" to { firstRun(FakeLan()).also { advanceTimeBy(8_001); wizard(it).act(WizardAction.LOOK_HARDER); advanceTimeBy(9_001) } },
        "not on Wi-Fi" to { firstRun(FakeLan(net = null)).also { advanceTimeBy(8_001) } },
        "typing an address" to { firstRun().also { wizard(it).act(WizardAction.TYPE_ADDRESS) } },
        "checking a typed address" to { firstRun().also { wizard(it).act(WizardAction.TYPE_ADDRESS); wizard(it).submitAddress("192.168.50.99") } },
        "a typed address that failed" to { firstRun().also { wizard(it).act(WizardAction.TYPE_ADDRESS); wizard(it).submitAddress("192.168.50.99"); runCurrent() } },
        "sign in" to { firstRun().also { wizard(it).enter() } },
        "signing in" to { firstRun().also { wizard(it).enter(); wizard(it).signIn("alex", "open sesame") } },
        "wrong password" to { firstRun().also { wizard(it).enter(); wizard(it).signIn("alex", "wrong"); runCurrent() } },
        "server gone quiet" to { firstRun().also { wizard(it).enter(); it.home.down = HttpAnswer.Failed(Problem.TIMED_OUT); wizard(it).signIn("alex", "open sesame"); runCurrent() } },
        "two step code" to { firstRun().also { it.home.mfaCode = "123456"; wizard(it).enter(); wizard(it).signIn("alex", "open sesame"); runCurrent() } },
        "checking a code" to { firstRun().also { it.home.mfaCode = "123456"; wizard(it).enter(); wizard(it).signIn("alex", "open sesame"); runCurrent(); wizard(it).submitCode("000000") } },
        "access token" to { firstRun().also { wizard(it).enter(); wizard(it).act(WizardAction.USE_TOKEN) } },
        "access token, no passwords here" to { firstRun().also { wizard(it).choose(Found("Other", "http://192.168.50.41:8123", passwords = false)) } },
        "checking a token" to { firstRun().also { wizard(it).enter(); wizard(it).act(WizardAction.USE_TOKEN); wizard(it).submitToken("wrong") } },
        "connected" to { firstRun().also { wizard(it).enter(); wizard(it).signIn("alex", "open sesame"); runCurrent() } },
        "sign in again, from settings" to { live().also { r -> r.c.activate(r.c.lines.first { it.title == "Home settings" }); r.c.activate(r.c.lines.first { it.title == "Sign in again" }) } },
    )

    @Test fun `from every wizard state repeated Back leaves the screen in a few presses`() = runTest {
        for ((name, enter) in wizardStates()) {
            val rig = enter()
            val presses = backOut(rig.c)
            assertTrue("$name: $presses presses", presses in 1..maxPresses)
            runCurrent()
            assertEquals("$name: the search is stopped once the screen is left", 0, rig.lan.listening)
        }
    }

    @Test fun `Close works from every wizard state, whatever it is doing`() = runTest {
        for ((name, enter) in wizardStates()) {
            val rig = enter()
            // Close is the screen's own way out: it does not ask the wizard anything. Whatever was running is stopped.
            rig.c.wizard?.close()
            runCurrent()
            assertEquals(name, 0, rig.lan.listening)
            advanceTimeBy(60_000)
        }
    }

    @Test fun `Back from sign in shows the finds again and chooses nothing by itself`() = runTest {
        val rig = firstRun()
        val w = wizard(rig)
        w.enter()
        assertEquals(WizardStep.SIGN_IN, w.state.step)
        assertTrue(rig.c.back())
        assertEquals(WizardStep.FIND, w.state.step)
        assertEquals(listOf("Our Home"), w.state.finds.map { it.name })
        runCurrent()
        advanceTimeBy(30_000)
        assertEquals("it stays on the finds until the user chooses", WizardStep.FIND, w.state.step)
        assertNull(w.state.message)
        assertTrue(rig.home.asked.none { it.url.contains("/auth/login_flow") })
        assertFalse("and one more Back leaves", rig.c.back())
    }

    @Test fun `Back while signing in stops it, then goes back a page`() = runTest {
        val rig = firstRun()
        val w = wizard(rig)
        w.enter()
        w.signIn("alex", "open sesame")
        assertTrue(w.state.busy)
        assertTrue(rig.c.back())
        assertFalse(w.state.busy)
        assertEquals(WizardStep.SIGN_IN, w.state.step)
        runCurrent()
        assertEquals("the stopped sign in does not come back to finish", WizardStep.SIGN_IN, w.state.step)
        assertTrue(rig.c.back())
        assertEquals(WizardStep.FIND, w.state.step)
    }

    @Test fun `after the last page Back does not loop`() = runTest {
        val rig = firstRun()
        val w = wizard(rig)
        w.enter()
        w.signIn("alex", "open sesame")
        runCurrent()
        assertTrue("Back on the last page shows the home", rig.c.back())
        assertEquals(Page.Overview, rig.c.page)
        assertFalse(rig.c.back())
        assertFalse("the finished wizard answers no for ever", w.back())
        assertFalse(w.back())
    }

    @Test fun `the top row offers Back exactly when there is a page before`() = runTest {
        val rig = firstRun()
        assertFalse("the first page has only Close", rig.c.canGoBack)
        wizard(rig).enter()
        assertTrue(rig.c.canGoBack)
        wizard(rig).signIn("alex", "open sesame")
        runCurrent()
        wizard(rig).enter()
        assertEquals(Page.Overview, rig.c.page)
        assertFalse(rig.c.canGoBack)
        rig.c.activate(rig.c.lines.first { it.title == "Hall" })
        assertTrue(rig.c.canGoBack)
    }

    // ---- every other page ----

    @Test fun `from every other page and state repeated Back leaves in a few presses`() = runTest {
        val states: Map<String, suspend (Rig) -> Unit> = mapOf(
            "overview" to { },
            "overview, typed" to { r -> "ha".forEach(r.c::type) },
            "a room" to { r -> r.c.activate(r.c.lines.first { it.title == "Hall" }) },
            "a room, typed" to { r -> r.c.activate(r.c.lines.first { it.title == "Hall" }); "li".forEach(r.c::type) },
            "a room, lock question open" to { r -> r.c.activate(r.c.lines.first { it.title == "Hall" }); r.c.activate(r.c.lines.first { it.title == "Front door" }) },
            "a room, pin choice open" to { r -> r.c.activate(r.c.lines.first { it.title == "Hall" }); r.c.more(r.c.lines.first()) },
            "settings" to { r -> r.c.activate(r.c.lines.first { it.title == "Home settings" }) },
            "settings, forget question open" to { r -> r.c.activate(r.c.lines.first { it.title == "Home settings" }); r.c.activate(r.c.lines.first { it.title == "Forget this home" }) },
            "away address" to { r -> r.c.activate(r.c.lines.first { it.title == "Home settings" }); r.c.activate(r.c.lines.first { it.title == "Address when away from home" }) },
            "away address, refused" to { r ->
                r.c.activate(r.c.lines.first { it.title == "Home settings" }); r.c.activate(r.c.lines.first { it.title == "Address when away from home" }); r.c.saveAway("ftp://x")
            },
            "not connected" to { r -> r.home.down = HttpAnswer.Failed(Problem.UNREACHABLE) },
        )
        for ((name, enter) in states) {
            val rig = if (name == "not connected") rig(vault = saved).also { enter(it); it.c.start(); val s = it.c.session; backgroundScope.launch { it.c.watch(s!!) }; runCurrent() }
            else live().also { enter(it) }
            val presses = backOut(rig.c)
            assertTrue("$name: $presses presses", presses in 1..maxPresses)
        }
    }

    @Test fun `keys that did nothing are not taken`() = runTest {
        val rig = live()
        assertFalse("nothing typed, nothing to erase", rig.c.erase())
        assertTrue(rig.c.move(1))
        "x".forEach(rig.c::type)
        assertTrue(rig.c.erase())
        val empty = rig(vault = saved)
        empty.home.down = HttpAnswer.Failed(Problem.UNREACHABLE)
        empty.c.start()
        assertFalse("no rows yet, nothing to move over", empty.c.move(1))
    }

    // ---- the buttons and the show or hide word ----

    @Test fun `every page has one large button for its main action`() {
        val home = Found("Our Home", "http://192.168.50.10")
        fun title(state: WizardState) = primaryOf(state)?.title
        assertNull("nothing to press while the search has found nothing", title(WizardState(searching = true)))
        assertEquals("Choose", title(WizardState(finds = listOf(home))))
        assertEquals("Choose", title(WizardState(finds = listOf(home), searching = true)))
        assertNull(title(WizardState(finds = listOf(home, home.copy(base = "http://192.168.50.20")))))
        assertEquals("Look harder", title(WizardState()))
        assertEquals("Search again", title(WizardState(lookedHarder = true)))
        assertEquals("Search again", title(WizardState(onWifi = false)))
        assertEquals("Connect", title(WizardState(WizardStep.ADDRESS)))
        assertEquals("Sign in", title(WizardState(WizardStep.SIGN_IN, home = home)))
        assertEquals("Continue", title(WizardState(WizardStep.CODE, home = home)))
        assertEquals("Connect", title(WizardState(WizardStep.TOKEN, home = home)))
        assertEquals("See your home", title(WizardState(WizardStep.CONNECTED)))
        for (step in WizardStep.entries.filter { it != WizardStep.FIND }) {
            assertNotNull("$step has a button", primaryOf(WizardState(step, home = home)))
            assertEquals("while working it says so and cannot be pressed twice", WizardButton(primaryOf(WizardState(step))!!.action, "One moment", enabled = false), primaryOf(WizardState(step, busy = true)))
        }
    }

    @Test fun `every other action is a row to tap`() {
        val home = Found("Our Home", "http://192.168.50.10")
        fun rows(state: WizardState) = rowsOf(state).map { row -> when (row) { is WizardRow.Home -> homeTitle(row.found); is WizardRow.Action -> row.title } }
        assertEquals(listOf("Type the address instead"), rows(WizardState(searching = true)))
        assertEquals(listOf("Our Home", "Search again", "Type the address instead"), rows(WizardState(finds = listOf(home))))
        assertEquals(listOf("Use an access token instead", "Choose another home"), rows(WizardState(WizardStep.SIGN_IN, home = home)))
        assertEquals(listOf("Sign in with name and password instead"), rows(WizardState(WizardStep.TOKEN, home = home)))
        assertFalse(hasPrevious(WizardState()))
        assertTrue(WizardStep.entries.filter { it != WizardStep.FIND }.all { hasPrevious(WizardState(it)) })
    }

    @Test fun `a secret box starts hidden, shows on request, and a new page starts hidden again`() {
        val fresh = Mask()
        assertFalse(fresh.shown)
        assertEquals("Show", fresh.word)
        val shown = fresh.toggled()
        assertTrue(shown.shown)
        assertEquals("Hide", shown.word)
        assertEquals(fresh, shown.toggled())
        assertEquals("leaving the page drops the choice: the next box is made new", Mask(shown = false), Mask())
    }
}
