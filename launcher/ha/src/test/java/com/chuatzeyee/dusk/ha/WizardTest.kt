package com.chuatzeyee.dusk.ha

import kotlinx.coroutines.ExperimentalCoroutinesApi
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

/** The wizard's pages and moves, with a made up home on a made up network. */
@OptIn(ExperimentalCoroutinesApi::class)
class WizardTest {
    private val announcement = Announced(mapOf("location_name" to "Our Home"), "192.168.50.10", 8123)

    private class Rig(val w: Wizard, val home: FakeHome, val lan: FakeLan, val vault: FakeVault, val done: MutableList<Connected>)

    private fun TestScope.rig(
        lan: FakeLan = FakeLan(announced = listOf(announcement)),
        vault: FakeVault = FakeVault(),
        startAt: Found? = null,
        home: FakeHome = FakeHome(),
    ): Rig {
        home.statesBody = statesJson(light("a", true), light("b", true), light("c", true), light("d", false))
        home.areasBody = """{"areas":[{"id":"hall","name":"Hall","entities":["light.a"]},{"id":"study","name":"Study","entities":[]}],"important":[]}"""
        val done = mutableListOf<Connected>()
        val w = Wizard(vault, backgroundScope, home, { home }, lan, StandardTestDispatcher(testScheduler), { testScheduler.currentTime }, startAt) { done += it }
        return Rig(w, home, lan, vault, done)
    }

    private fun titles(w: Wizard) = rowsOf(w.state).map { row ->
        when (row) { is WizardRow.Home -> homeTitle(row.found); is WizardRow.Action -> row.title }
    }

    private fun TestScope.signedIn(rig: Rig) {
        runCurrent()
        rig.w.enter()
        rig.w.signIn("alex", "open sesame")
        runCurrent()
    }

    // ---- step 1 ----

    @Test fun `the search starts at once and the page says so`() = runTest {
        val rig = rig(lan = FakeLan())
        val page = pageOf(rig.w.state)
        assertEquals("Home, step 1 of 3", page.label)
        assertEquals("Finding your home", page.headline)
        assertEquals("Looking on your Wi-Fi. This takes a few seconds.", page.sentence)
        assertTrue(rig.w.state.searching)
        assertEquals(listOf("Type the address instead"), titles(rig.w))
        assertEquals("Your home will show up here", page.enterHint)
        rig.w.enter()
        assertEquals("Enter does nothing while the search has found nothing yet", WizardStep.FIND, rig.w.state.step)
    }

    @Test fun `one find is shown by name and Enter chooses it`() = runTest {
        val rig = rig()
        runCurrent()
        val page = pageOf(rig.w.state)
        assertEquals("Found your home", page.headline)
        assertEquals("Our Home is on your Wi-Fi. Still looking for others.", page.sentence)
        assertEquals("Enter chooses Our Home", page.enterHint)
        assertEquals(listOf("Our Home", "Type the address instead"), titles(rig.w))
        assertEquals(WizardButton(WizardAction.CHOOSE, "Choose"), primaryOf(rig.w.state))
        advanceTimeBy(8_001)
        assertFalse(rig.w.state.searching)
        assertEquals("Our Home is on your Wi-Fi.", pageOf(rig.w.state).sentence)
        assertEquals(listOf("Our Home", "Search again", "Type the address instead"), titles(rig.w))

        rig.w.enter()
        assertEquals(WizardStep.SIGN_IN, rig.w.state.step)
        assertEquals("Home, step 2 of 3", pageOf(rig.w.state).label)
        assertEquals("Sign in to Our Home", pageOf(rig.w.state).headline)
    }

    @Test fun `choosing a home stops the search`() = runTest {
        val rig = rig()
        runCurrent()
        assertEquals(1, rig.lan.listening)
        rig.w.enter()
        runCurrent()
        assertEquals(0, rig.lan.listening)
        assertFalse(rig.w.state.searching)
    }

    @Test fun `several finds are a choice made on a row, never by a stray Enter`() = runTest {
        val second = FakeHome("http://192.168.50.20:8123")
        val both = Transport { if (it.url.startsWith(second.base)) second.send(it) else FakeHome().send(it) }
        val lan = FakeLan(announced = listOf(announcement, Announced(mapOf("location_name" to "Cabin"), "192.168.50.20", 8123)))
        val done = mutableListOf<Connected>()
        val w = Wizard(FakeVault(), backgroundScope, both, { both }, lan, StandardTestDispatcher(testScheduler), { testScheduler.currentTime }) { done += it }
        runCurrent()
        assertEquals("Choose your home", pageOf(w.state).headline)
        assertEquals("Tap a home, or move to it and press Enter", pageOf(w.state).enterHint)
        assertNull("no single button when there is a choice to make", primaryOf(w.state))
        w.enter()
        assertEquals(WizardStep.FIND, w.state.step)
        w.activate(rowsOf(w.state).filterIsInstance<WizardRow.Home>().first { it.found.name == "Cabin" })
        assertEquals("Cabin", w.state.home?.name)
        assertEquals(WizardStep.SIGN_IN, w.state.step)
    }

    @Test fun `nothing found offers to look harder, which scans the Wi-Fi`() = runTest {
        val rig = rig(lan = FakeLan(open = setOf("192.168.50.10:8123")))
        advanceTimeBy(8_001)
        val page = pageOf(rig.w.state)
        assertEquals("Looked for announcements and tried 4 usual addresses on this Wi-Fi.", page.note)
        assertEquals("No home found yet", page.headline)
        assertEquals("Check that this phone is on the same Wi-Fi as your Home Assistant, then look harder.", page.sentence)
        assertEquals("Enter looks harder", page.enterHint)
        assertEquals(listOf("Type the address instead"), titles(rig.w))
        assertEquals(WizardButton(WizardAction.LOOK_HARDER, "Look harder"), primaryOf(rig.w.state))
        assertTrue("no scan until asked", rig.lan.portsAsked.isEmpty())

        rig.w.enter()
        assertTrue(rig.w.state.searching)
        advanceTimeBy(8_000)
        assertFalse(rig.w.state.searching)
        assertEquals(listOf("http://192.168.50.10:8123"), rig.w.state.finds.map { it.base })
        assertEquals("Found your home", pageOf(rig.w.state).headline)
        assertEquals("Home Assistant is on your Wi-Fi.", pageOf(rig.w.state).sentence)
        assertEquals("Enter chooses Home Assistant", pageOf(rig.w.state).enterHint)
    }

    @Test fun `looking harder and still nothing says what to check`() = runTest {
        val rig = rig(lan = FakeLan())
        advanceTimeBy(8_001)
        rig.w.enter()
        advanceTimeBy(8_000)
        assertEquals("Still nothing. Check that Home Assistant is switched on, or type its address.", pageOf(rig.w.state).sentence)
        assertEquals("Checked 253 addresses on ports 80 and 8123.", pageOf(rig.w.state).note)
        assertEquals(506, rig.lan.portsAsked.size)
        assertEquals(listOf("Type the address instead"), titles(rig.w))
        assertEquals(WizardButton(WizardAction.SEARCH_AGAIN, "Search again"), primaryOf(rig.w.state))
        assertEquals("Enter searches again", pageOf(rig.w.state).enterHint)
        rig.w.enter()
        assertTrue(rig.w.state.searching)
        assertFalse(rig.w.state.lookedHarder)
    }

    @Test fun `off Wi-Fi it says so and never offers a scan`() = runTest {
        val rig = rig(lan = FakeLan(net = null))
        advanceTimeBy(8_001)
        assertEquals("This phone is not on Wi-Fi. Join the Wi-Fi your Home Assistant is on, then search again.", pageOf(rig.w.state).sentence)
        assertEquals(listOf("Type the address instead"), titles(rig.w))
        assertEquals("Search again", primaryOf(rig.w.state)?.title)
        assertEquals("", pageOf(rig.w.state).note)
        rig.w.lookHarder()
        advanceTimeBy(8_000)
        assertTrue(rig.lan.portsAsked.isEmpty())
    }

    @Test fun `a typed address is checked, and port 8123 is tried when none was typed`() = runTest {
        val rig = rig(lan = FakeLan())
        rig.w.activate(WizardRow.Action(WizardAction.TYPE_ADDRESS, "Type the address instead"))
        assertEquals(WizardStep.ADDRESS, rig.w.state.step)
        assertEquals("Home, step 1 of 3", pageOf(rig.w.state).label)

        rig.w.submitAddress("ftp://192.168.50.10")
        assertTrue(rig.w.state.message.orEmpty().contains("http or https"))
        rig.w.submitAddress("192.168.50.99:8123")
        assertEquals("One moment", pageOf(rig.w.state).enterHint)
        runCurrent()
        assertEquals(WizardWords.NOTHING_THERE, pageOf(rig.w.state).sentence)

        rig.w.submitAddress("192.168.50.10")
        runCurrent()
        assertEquals(WizardStep.SIGN_IN, rig.w.state.step)
        assertEquals("http://192.168.50.10:8123", rig.w.state.home?.base)
        assertEquals("Sign in to your home", pageOf(rig.w.state).headline)
    }

    @Test fun `a typed address of something else is said to be not a home`() = runTest {
        val printer = FakeTransport { ok("<html>printer</html>") }
        val w = Wizard(FakeVault(), backgroundScope, printer, { printer }, FakeLan(), StandardTestDispatcher(testScheduler), { testScheduler.currentTime }) {}
        w.submitAddress("http://192.168.50.30:8123")
        runCurrent()
        assertEquals(Problem.NOT_HOME_ASSISTANT.sentence, w.state.message)
        assertEquals(WizardStep.FIND, w.state.step)
    }

    @Test fun `a home that is not set up, or has no passwords, is handled kindly`() = runTest {
        val rig = rig()
        rig.w.choose(Found("New", "http://192.168.50.40:8123", ready = false))
        assertEquals(WizardWords.NOT_SET_UP_YET, rig.w.state.message)
        assertEquals(WizardStep.FIND, rig.w.state.step)
        rig.w.choose(Found("Other", "http://192.168.50.41:8123", passwords = false))
        assertEquals(WizardStep.TOKEN, rig.w.state.step)
        assertEquals(LoginWords.NO_PASSWORDS, rig.w.state.message)
        assertTrue("no way back to a sign in that cannot work", titles(rig.w).isEmpty())
        assertTrue(rig.w.back())
        assertEquals(WizardStep.FIND, rig.w.state.step)
    }

    @Test fun `a home on port 80 is found by looking harder and by typing`() = runTest {
        val rig = rig(lan = FakeLan(open = setOf("192.168.50.10:80")), home = FakeHome("http://192.168.50.10"))
        advanceTimeBy(8_001)
        rig.w.enter()
        advanceTimeBy(9_001)
        assertEquals(listOf("http://192.168.50.10"), rig.w.state.finds.map { it.base })
        assertEquals("192.168.50.10", shownAddress(rig.w.state.finds[0].base))

        rig.w.activate(WizardRow.Action(WizardAction.TYPE_ADDRESS, ""))
        rig.w.submitAddress("192.168.50.10")
        runCurrent()
        assertEquals(WizardStep.SIGN_IN, rig.w.state.step)
        assertEquals("http://192.168.50.10", rig.w.state.home?.base)
        assertTrue("it answered as typed, so the other port was not asked", rig.home.asked.none { it.url.startsWith("http://192.168.50.10:8123") })
    }

    @Test fun `a typed address with its port is asked only there, and https stays https`() = runTest {
        val rig = rig(lan = FakeLan())
        rig.w.submitAddress("192.168.50.99:8123")
        runCurrent()
        assertEquals(listOf("http://192.168.50.99:8123/auth/providers"), rig.home.asked.map { it.url }.filter { "192.168.50.99" in it })
        rig.w.submitAddress("https://home.example.org")
        runCurrent()
        val asked = rig.home.asked.map { it.url }.filter { "example.org" in it }
        assertEquals(listOf("https://home.example.org/auth/providers", "https://home.example.org:8123/auth/providers"), asked)
    }

    @Test fun `a typed address may be confirmed by the weaker sign`() = runTest {
        val bare = FakeTransport { if (it.url == "http://192.168.50.10/api/") HttpAnswer.Got(401, "401: Unauthorized") else HttpAnswer.Got(404, "") }
        val w = Wizard(FakeVault(), backgroundScope, bare, { bare }, FakeLan(), StandardTestDispatcher(testScheduler), { testScheduler.currentTime }) {}
        w.submitAddress("192.168.50.10")
        runCurrent()
        assertEquals(WizardStep.SIGN_IN, w.state.step)
        assertEquals("http://192.168.50.10", w.state.home?.base)
    }

    @Test fun `the page says what was tried, and when a VPN or a deaf phone may be why`() = runTest {
        val vpn = rig(lan = FakeLan(vpnOn = true))
        advanceTimeBy(8_001)
        assertEquals(
            "Looked for announcements and tried 4 usual addresses on this Wi-Fi. A VPN is on. If nothing is found, pause it and search again.",
            pageOf(vpn.w.state).note,
        )
        val deaf = rig(lan = FakeLan(deaf = true))
        advanceTimeBy(8_001)
        assertEquals("This phone could not listen for announcements. Tried 4 usual addresses on this Wi-Fi.", pageOf(deaf.w.state).note)
        val odd = rig(lan = FakeLan(net = WifiNet("203.0.113.5", 24)))
        advanceTimeBy(8_001)
        odd.w.lookHarder()
        advanceTimeBy(9_001)
        assertEquals("This Wi-Fi could not be checked address by address.", pageOf(odd.w.state).note)
    }

    @Test fun `the note is only for a finished search that found nothing`() = runTest {
        val rig = rig()
        assertEquals("", pageOf(rig.w.state).note)
        advanceTimeBy(8_001)
        assertEquals("a home was found", "", pageOf(rig.w.state).note)
        rig.w.enter()
        assertEquals("", pageOf(rig.w.state).note)
    }

    // ---- step 2 ----

    @Test fun `signing in connects, and only then is anything kept`() = runTest {
        val rig = rig()
        runCurrent()
        rig.w.enter()
        assertEquals(HaPrefs(), rig.vault.saved)
        rig.w.signIn("alex", "open sesame")
        assertTrue(rig.w.state.busy)
        assertTrue(rig.vault.secret is Outcome.Fail)
        runCurrent()

        assertEquals(WizardStep.CONNECTED, rig.w.state.step)
        val page = pageOf(rig.w.state)
        assertEquals("Home, step 3 of 3", page.label)
        assertEquals("You are connected", page.headline)
        assertEquals("Our Home. 2 rooms, 3 lights on.", page.sentence)
        assertEquals("Enter shows your home", page.enterHint)
        assertEquals(WizardButton(WizardAction.SEE_HOME, "See your home"), primaryOf(rig.w.state))
        assertEquals(Outcome.Ok("refresh:made-up-refresh"), rig.vault.secret)
        assertEquals(HaPrefs(address = "http://192.168.50.10:8123", homeName = "Our Home"), rig.vault.saved)
        assertTrue(rig.done.isEmpty())

        rig.w.enter()
        assertEquals(1, rig.done.size)
        assertEquals(4, rig.done[0].snapshot.entities.size)
        assertEquals(listOf("Hall", "Study"), rig.done[0].snapshot.areas.map { it.name })
    }

    @Test fun `a wrong password stays on the page with the fix, and nothing is kept`() = runTest {
        val rig = rig()
        runCurrent()
        rig.w.enter()
        rig.w.signIn("alex", "wrong")
        runCurrent()
        assertEquals(WizardStep.SIGN_IN, rig.w.state.step)
        assertEquals(LoginWords.WRONG_PASSWORD, pageOf(rig.w.state).sentence)
        assertFalse(rig.w.state.busy)
        assertEquals(HaPrefs(), rig.vault.saved)
        assertTrue(rig.vault.secret is Outcome.Fail)

        rig.w.signIn(" ", "x")
        assertEquals(WizardWords.NEED_NAME, rig.w.state.message)
        rig.w.signIn("alex", "")
        assertEquals(WizardWords.NEED_PASSWORD, rig.w.state.message)
    }

    @Test fun `a two step code gets its own page`() = runTest {
        val rig = rig()
        rig.home.mfaCode = "123456"
        signedIn(rig)
        assertEquals(WizardStep.CODE, rig.w.state.step)
        assertEquals("Home, step 2 of 3", pageOf(rig.w.state).label)
        assertEquals("Enter your code", pageOf(rig.w.state).headline)
        assertNull(rig.w.state.message)

        rig.w.submitCode("")
        assertEquals(WizardWords.NEED_CODE, rig.w.state.message)
        rig.w.submitCode("000000")
        runCurrent()
        assertEquals(WizardStep.CODE, rig.w.state.step)
        assertEquals(LoginWords.WRONG_CODE, rig.w.state.message)
        rig.w.submitCode("123456")
        runCurrent()
        assertEquals(WizardStep.CONNECTED, rig.w.state.step)
    }

    @Test fun `too many wrong codes go back to the name and password`() = runTest {
        val rig = rig()
        rig.home.mfaCode = "123456"
        signedIn(rig)
        repeat(3) { rig.w.submitCode("00000$it"); runCurrent() }
        assertEquals(WizardStep.SIGN_IN, rig.w.state.step)
        assertEquals(LoginWords.TOO_MANY_CODES, rig.w.state.message)
        assertTrue(rig.vault.secret is Outcome.Fail)
    }

    @Test fun `a server that goes quiet while signing in is explained`() = runTest {
        val rig = rig()
        runCurrent()
        rig.w.enter()
        rig.home.down = HttpAnswer.Failed(Problem.UNREACHABLE)
        rig.w.signIn("alex", "open sesame")
        runCurrent()
        assertEquals(Problem.UNREACHABLE.sentence, rig.w.state.message)
        assertEquals(WizardStep.SIGN_IN, rig.w.state.step)
    }

    @Test fun `signed in but unable to read the home keeps nothing`() = runTest {
        val rig = rig()
        rig.home.overrides["/api/states"] = ok("not json")
        signedIn(rig)
        assertEquals(WizardStep.SIGN_IN, rig.w.state.step)
        assertEquals(Problem.BAD_ANSWER.sentence, rig.w.state.message)
        assertTrue(rig.vault.secret is Outcome.Fail)
        assertEquals(HaPrefs(), rig.vault.saved)
    }

    @Test fun `the access token way stays available behind a quiet row`() = runTest {
        val rig = rig()
        runCurrent()
        rig.w.enter()
        val quiet = rowsOf(rig.w.state).filterIsInstance<WizardRow.Action>()
        assertEquals(listOf("Use an access token instead", "Choose another home"), quiet.map { it.title })
        assertTrue(quiet.all { it.quiet })
        rig.w.activate(quiet[0])
        assertEquals(WizardStep.TOKEN, rig.w.state.step)
        assertEquals("Paste your token", pageOf(rig.w.state).headline)
        assertEquals(listOf("Sign in with name and password instead"), titles(rig.w))

        rig.w.submitToken(" ")
        assertEquals(WizardWords.NEED_TOKEN, rig.w.state.message)
        rig.w.submitToken("two words")
        assertEquals(WizardWords.TOKEN_SHAPE, rig.w.state.message)
        rig.w.submitToken("wrong")
        runCurrent()
        assertEquals(Problem.TOKEN_REFUSED.sentence, rig.w.state.message)
        rig.w.submitToken(" made-up-long-lived ")
        runCurrent()
        assertEquals(WizardStep.CONNECTED, rig.w.state.step)
        assertEquals("stored bare, as before", Outcome.Ok("made-up-long-lived"), rig.vault.secret)
    }

    // ---- back, starting over, keeping choices ----

    @Test fun `Back goes one page at a time and leaves from the first`() = runTest {
        val rig = rig()
        rig.home.mfaCode = "123456"
        signedIn(rig)
        assertEquals(WizardStep.CODE, rig.w.state.step)
        assertTrue(rig.w.back())
        assertEquals(WizardStep.SIGN_IN, rig.w.state.step)
        rig.w.activate(WizardRow.Action(WizardAction.USE_TOKEN, ""))
        assertTrue(rig.w.back())
        assertEquals(WizardStep.SIGN_IN, rig.w.state.step)
        assertTrue(rig.w.back())
        assertEquals(WizardStep.FIND, rig.w.state.step)
        assertEquals("the finds are still there", listOf("Our Home"), rig.w.state.finds.map { it.name })
        rig.w.activate(WizardRow.Action(WizardAction.TYPE_ADDRESS, ""))
        assertTrue(rig.w.back())
        assertEquals(WizardStep.FIND, rig.w.state.step)
        assertFalse(rig.w.back())
    }

    @Test fun `Back while it is working stops the work`() = runTest {
        val rig = rig()
        runCurrent()
        rig.w.enter()
        rig.w.signIn("alex", "open sesame")
        assertTrue(rig.w.back())
        runCurrent()
        assertFalse(rig.w.state.busy)
        assertEquals(WizardStep.SIGN_IN, rig.w.state.step)
        assertTrue(rig.vault.secret is Outcome.Fail)
    }

    @Test fun `Back on the last page shows the home, it is already connected`() = runTest {
        val rig = rig()
        signedIn(rig)
        assertTrue(rig.w.back())
        assertEquals(1, rig.done.size)
    }

    @Test fun `signing in again starts at the sign in page and skips the search`() = runTest {
        val known = Found("Our Home", "http://192.168.50.10:8123")
        val rig = rig(startAt = known, vault = FakeVault(HaPrefs("http://192.168.50.10:8123", "https://away.test", listOf("light.a"), listOf("study"))))
        runCurrent()
        assertEquals(WizardStep.SIGN_IN, rig.w.state.step)
        assertEquals(0, rig.lan.listening)
        assertTrue(rig.home.asked.isEmpty())
        rig.w.signIn("alex", "open sesame")
        runCurrent()
        assertEquals("the same home keeps its pins, hidden rooms and away address",
            HaPrefs("http://192.168.50.10:8123", "https://away.test", listOf("light.a"), listOf("study"), "Our Home"), rig.vault.saved)
    }

    @Test fun `Back from signing in again searches for another home`() = runTest {
        val rig = rig(startAt = Found("Our Home", "http://192.168.50.10:8123"))
        assertTrue(rig.w.back())
        assertEquals(WizardStep.FIND, rig.w.state.step)
        assertTrue(rig.w.state.searching)
    }

    @Test fun `another home starts with a clean slate`() = runTest {
        val rig = rig(vault = FakeVault(HaPrefs("http://old.test:8123", "https://away.test", listOf("light.a"), listOf("study"), "Old")))
        signedIn(rig)
        assertEquals(HaPrefs(address = "http://192.168.50.10:8123", homeName = "Our Home"), rig.vault.saved)
    }

    @Test fun `a home found without a name gets it from its settings after signing in`() = runTest {
        val rig = rig(lan = FakeLan(open = setOf("192.168.50.10:8123")))
        advanceTimeBy(8_001)
        rig.w.enter()
        advanceTimeBy(8_000)
        signedIn(rig)
        assertEquals("Our Home", rig.vault.saved.homeName)
        assertEquals("Our Home. 2 rooms, 3 lights on.", rig.w.state.summary)
    }

    @Test fun `closing the wizard stops everything`() = runTest {
        val rig = rig()
        runCurrent()
        rig.w.close()
        runCurrent()
        assertEquals(0, rig.lan.listening)
    }

    @Test fun `the last line counts what was found`() {
        val lights = listOf(light("a", true), light("b", false))
        assertEquals("Our Home. 1 room, 1 light on.", connectedSummary("Our Home", Snapshot(lights, listOf(Area("hall", "Hall", emptyList())))))
        assertEquals("All lights off.", connectedSummary(null, Snapshot(listOf(light("a", false)))))
        assertEquals("2 devices.", connectedSummary("", Snapshot(listOf(Entity("switch.a", "on", "A"), Entity("fan.b", "on", "B"), person("p", true)))))
    }
}
