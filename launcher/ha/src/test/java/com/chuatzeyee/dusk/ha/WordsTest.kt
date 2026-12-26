package com.chuatzeyee.dusk.ha

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WordsTest {
    @Test fun `states read as plain words`() {
        assertEquals("On, 50 percent", stateText(light("a", true).copy(percent = 50)))
        assertEquals("Off", stateText(light("a", false)))
        assertEquals("Not answering", stateText(Entity("light.a", STATE_UNAVAILABLE, "A")))
        assertEquals("Not known", stateText(Entity("sensor.a", STATE_UNKNOWN, "A")))
        assertEquals("Cooling to 24", stateText(climate("a", "cool", target = 24.0)))
        assertEquals("Off, 27.5 now", stateText(climate("a", "off", current = 27.5)))
        assertEquals("Fan only", stateText(climate("a", "fan_only", target = 24.0)))
        assertEquals("Unlocked", stateText(lock("a", "unlocked")))
        assertEquals("Open, 40 percent", stateText(Entity("cover.b", "open", "B", percent = 40)))
        assertEquals("Open", stateText(Entity("cover.b", "open", "B", percent = 100)))
        assertEquals("Closed", stateText(Entity("cover.b", "closed", "B")))
        assertEquals("A song", stateText(Entity("media_player.s", "playing", "S", mediaTitle = "A song")))
        assertEquals("Paused", stateText(Entity("media_player.s", "paused", "S")))
        assertEquals("On its dock", stateText(Entity("vacuum.r", "docked", "R")))
        assertEquals("Run", stateText(Entity("script.x", "off", "X")))
        assertEquals("Set", stateText(Entity("scene.x", STATE_UNKNOWN, "X")))
        assertEquals("Away", stateText(person("p", false)))
        assertEquals("Open", stateText(binary("d", true, "door")))
        assertEquals("Clear", stateText(binary("m", false, "motion")))
        assertEquals("Wet", stateText(binary("w", true, "moisture")))
        assertEquals("On", stateText(binary("x", true, null)))
        assertEquals("Heat pump", stateText(Entity("water_heater.w", "heat_pump", "W")))
    }

    @Test fun `sensor figures carry their unit in words`() {
        assertEquals("26.4°C", stateText(sensor("t", "26.44", "temperature", "°C")))
        assertEquals("62 percent", stateText(sensor("h", "62.0", "humidity", "%")))
        assertEquals("120 W", stateText(sensor("p", "120", "power", "W")))
        assertEquals("7", stateText(sensor("n", "7", null)))
        assertEquals("Charging", stateText(sensor("s", "charging", null)))
    }

    @Test fun `figures drop a needless decimal`() {
        assertEquals("24", figure(24.0))
        assertEquals("24.5", figure(24.5))
        assertEquals("24.3", figure(24.26))
        assertEquals("25", figure(24.96))
    }

    /** The brand writing rules: no dashes and no middle dots in anything the screen can say. */
    @Test fun `no sentence the screen can say has a dash or a middle dot`() {
        val banned = Regex("[\\u2010-\\u2015\\u00B7\\u2022\\u2212]| - |\\w-\\w")
        val house = listOf(
            light("a", true), lock("front", "unlocked", "Front door"), climate("c", "cool", target = 24.0, current = 26.0),
            person("p", false), binary("leak", true, "moisture"), sensor("b", "5", "battery", "%"), routine("good_night", "Good Night"),
            houseMode("Night"), Entity("cover.blind", "open", "Blind", percent = 40), Entity("vacuum.r", "cleaning", "Robot"),
            Entity("media_player.tv", "playing", "TV"), Entity("scene.movie", "x", "Movie"),
        )
        val snap = Snapshot(house, listOf(Area("hall", "Hall", house.map { it.id })), setOf("light.a"))
        val prefs = HaPrefs(pinned = listOf("light.a"), hiddenRooms = listOf("gone"))
        val said = mutableListOf<String>()
        said += Problem.entries.map { it.sentence }
        said += listOf(headline(snap), sentence(snap), homeLine(snap).text, areasNoteFor(Problem.NOT_ALLOWED), areasNoteFor(Problem.BAD_ANSWER))
        said += attention(snap).map { it.text }
        said += house.map(::stateText)
        said += figures(snap).map { it.label }
        said += house.flatMap { e ->
            when (val tap = tapOf(e)) {
                is Tap.Act -> listOf(tap.call.said)
                is Tap.Open -> tap.controls.flatMap { c -> listOfNotNull(c.label, (c.choice as? Choice.Call)?.call?.said) }
                Tap.ReadOnly -> emptyList()
            }
        }
        val rows = overviewRows(snap, prefs, "") + manageRows(snap, prefs) + troubleRows() + entityRows(house, "Hall", "")
        said += rows.flatMap { row -> when (row) { is Head -> listOf(row.label); is Line -> listOf(row.title, row.value) } }
        said += rows.filterIsInstance<Line>().flatMap { moreOf(it, prefs) }.map { it.label }
        said += listOf(
            LoginWords.WRONG_PASSWORD, LoginWords.WRONG_CODE, LoginWords.TOO_MANY_CODES, LoginWords.BLOCKED, LoginWords.HOME_ONLY,
            LoginWords.TOOK_TOO_LONG, LoginWords.NO_PASSWORDS, LoginWords.NOT_ACCEPTED, LoginWords.UNEXPECTED,
            WizardWords.NOT_SET_UP_YET, WizardWords.NOTHING_THERE, WizardWords.NEED_NAME, WizardWords.NEED_PASSWORD, WizardWords.NEED_CODE,
            WizardWords.NEED_TOKEN, WizardWords.TOKEN_SHAPE, WizardWords.NOT_KEPT, connectedSummary("Our Home", snap), connectedSummary(null, Snapshot(emptyList())),
        )
        val named = Found("Our Home", "http://192.168.50.10:8123")
        val wizardStates = WizardStep.entries.flatMap { step ->
            listOf(emptyList(), listOf(named), listOf(named, Found(null, "http://192.168.50.20:8123"))).flatMap { finds ->
                listOf(true, false).flatMap { flag ->
                    listOf(
                        WizardState(step, finds, searching = flag, lookedHarder = !flag, onWifi = flag, home = named.takeIf { flag }, busy = !flag, summary = "8 rooms, 3 lights on."),
                        WizardState(step, finds, searching = false, lookedHarder = flag, onWifi = true, home = named.copy(passwords = flag)),
                        WizardState(step, finds, lookedHarder = flag, usualTried = 4, scanned = if (flag) 253 else 0, vpn = true, deaf = !flag),
                        WizardState(step, finds, lookedHarder = true, usualTried = 4, scanned = 1, vpn = flag),
                    )
                }
            }
        }
        wizardStates.forEach { state ->
            val page = pageOf(state)
            said += listOf(page.label, page.headline, page.sentence, page.enterHint, page.note)
            said += rowsOf(state).filterIsInstance<WizardRow.Action>().map { it.title }
        }
        for (page in listOf(Page.Overview, Page.Manage, Page.Setup, Page.Away, Page.OnNow, Page.Elsewhere, Page.RoomPage("hall"))) {
            for (shot in listOf(snap, null)) for (problem in listOf(null, Problem.UNREACHABLE)) for (query in listOf("", "zz")) {
                val h = headerOf(page, shot, problem, arrange(snap).rooms[0], house, query, 0)
                said += listOf(h.label, h.corner, h.headline, h.sentence)
            }
        }
        for (address in listOf("", "a b", "ftp://x", "http://u:p@x", "http://x/y", "http://x:99999", "http://[")) {
            said += (checkAddress(address) as AddressCheck.Bad).sentence.replace("http://homeassistant.local:8123", "")
        }
        assertTrue(said.size > 80)
        // "Wi-Fi" is that word's own spelling; it is the one hyphen allowed.
        said.forEach { text -> assertFalse("has a dash or dot: $text", banned.containsMatchIn(text.replace("Wi-Fi", "WiFi"))) }
    }
}
