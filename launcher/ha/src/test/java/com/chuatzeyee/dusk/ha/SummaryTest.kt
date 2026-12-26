package com.chuatzeyee.dusk.ha

import com.chuatzeyee.dusk.kit.HomeLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SummaryTest {
    private fun shot(vararg e: Entity, important: Set<String> = emptySet(), areas: List<Area> = emptyList()) =
        Snapshot(e.toList(), areas, important)

    // ---- headline ----

    @Test fun `the headline says who is home`() {
        assertEquals("Nobody is home", headline(shot(person("a", false, "Alex Tan"), person("s", false, "Sam"))))
        assertEquals("Alex is home", headline(shot(person("a", true, "Alex Tan"), person("s", false, "Sam"))))
        assertEquals("Alex and Sam are home", headline(shot(person("a", true, "Alex Tan"), person("s", true, "Sam"))))
        assertEquals("Everyone is home", headline(shot(person("a", true), person("s", true), person("k", true))))
        assertEquals("3 people are home", headline(shot(person("a", true), person("s", true), person("k", true), person("j", false))))
    }

    @Test fun `without people the headline describes the house`() {
        assertEquals("All quiet", headline(shot(light("a", false))))
        assertEquals("1 light on", headline(shot(light("a", true))))
        assertEquals("3 lights on", headline(shot(light("a", true), light("b", true), light("c", true))))
        assertEquals("Home is awake", headline(shot(Entity("fan.ceiling", "on", "Ceiling fan"))))
        assertEquals("Home needs you", headline(shot(binary("leak", true, "moisture"))))
        assertEquals("All quiet", headline(Snapshot(emptyList())))
    }

    @Test fun `a person whose state is unknown is not counted`() {
        assertEquals("All quiet", headline(shot(Entity("person.a", STATE_UNKNOWN, "Alex"))))
    }

    // ---- sentence ----

    @Test fun `the sentence covers lights, climate, doors and the robot`() {
        val text = sentence(
            shot(
                light("a", true), light("b", true), light("c", false), light("all", true, group = true),
                climate("bedroom", "cool", target = 24.0), lock("front", "locked"), Entity("vacuum.robot", "cleaning", "Robot"),
            ),
        )
        assertEquals("2 lights are on. The aircon is cooling to 24. The door is locked. The robot is cleaning.", text)
    }

    @Test fun `the sentence leaves out what the home does not have`() {
        assertEquals("", sentence(Snapshot(emptyList())))
        assertEquals("All lights are off.", sentence(shot(light("a", false))))
        assertEquals("1 light is on.", sentence(shot(light("a", true))))
        assertEquals("1 of 2 doors are unlocked.", sentence(shot(lock("a", "unlocked"), lock("b", "locked"))))
        assertEquals("All 2 doors are locked.", sentence(shot(lock("a", "locked"), lock("b", "locked"))))
        assertEquals("The heating is set to 21.5.", sentence(shot(climate("hall", "heat", target = 21.5))))
        assertEquals("2 climate devices are on.", sentence(shot(climate("a", "cool"), climate("b", "heat"))))
        assertEquals("", sentence(shot(climate("a", "off"))))
    }

    // ---- attention ----

    @Test fun `an unlocked door needs someone only when the house is guarded`() {
        val door = lock("front", "unlocked", "Front door")
        assertTrue(attention(shot(door, person("a", true))).isEmpty())
        assertEquals(listOf(Attention("lock.front", "Front door is unlocked", true)), attention(shot(door, person("a", false))))
        assertEquals(1, attention(shot(door, person("a", true), houseMode("Night"))).size)
        assertEquals(1, attention(shot(door, person("a", true), houseMode("Away"))).size)
        assertTrue(attention(shot(door, houseMode("Home"))).isEmpty())
        assertEquals("with nothing to tell by, it is flagged", 1, attention(shot(door)).size)
        assertTrue(attention(shot(lock("front", "locked"), houseMode("Night"))).isEmpty())
    }

    @Test fun `a jammed lock always needs someone`() {
        assertEquals(listOf(Attention("lock.front", "Front is jammed", true)), attention(shot(lock("front", "jammed"), person("a", true))))
    }

    @Test fun `alarm sensors that are on need someone, sensors at rest do not`() {
        val needs = attention(
            shot(
                binary("sink", true, "moisture", "Sink"), binary("hall", true, "smoke", "Hall"), binary("pump", true, "problem", "Pump"),
                binary("dry", false, "moisture"), binary("motion", true, "motion"), person("a", true),
            ),
        )
        assertEquals(listOf("Water at Sink", "Smoke at Hall", "Check Pump"), needs.map { it.text })
        assertTrue(needs.all { it.urgent })
    }

    @Test fun `an open door matters when nobody is home or the mode is away`() {
        val door = binary("balcony", true, "door", "Balcony door")
        assertTrue(attention(shot(door, person("a", true))).isEmpty())
        assertEquals(listOf("Balcony door is open"), attention(shot(door, person("a", false))).map { it.text })
        assertEquals(listOf("Balcony door is open"), attention(shot(door, person("a", true), houseMode("Away"))).map { it.text })
        assertTrue(attention(shot(door)).isEmpty())
    }

    @Test fun `low batteries and silent important devices are listed without the dot`() {
        val needs = attention(
            shot(
                sensor("remote_battery", "12", "battery", "%", "Remote battery"), sensor("full", "80", "battery", "%"),
                sensor("odd", "unknown", "battery", "%"),
                Entity("switch.router", STATE_UNAVAILABLE, "Router"), Entity("switch.other", STATE_UNAVAILABLE, "Other"),
                person("a", true),
                important = setOf("switch.router"),
            ),
        )
        assertEquals(listOf("Router is not answering", "Remote battery is at 12 percent"), needs.map { it.text })
        assertTrue(needs.none { it.urgent })
    }

    // ---- on now, figures ----

    @Test fun `on now lists active things, costly first, and skips groups`() {
        val on = onNow(
            listOf(
                light("b", true, "B lamp"), light("a", true, "A lamp"), light("group", true, group = true), light("off", false),
                climate("ac", "cool"), climate("idle", "off"), Entity("media_player.tv", "playing", "TV"), Entity("media_player.s", "paused", "S"),
                Entity("switch.plug", "on", "Plug"), Entity("climate.gone", STATE_UNAVAILABLE, "Gone"),
            ),
        )
        assertEquals(listOf("climate.ac", "media_player.tv", "light.a", "light.b", "switch.plug"), on.map { it.id })
    }

    @Test fun `figures come only from what the server has`() {
        assertTrue(figures(Snapshot(emptyList())).isEmpty())
        val full = figures(
            shot(
                light("a", true), light("b", false), climate("x", "cool", current = 26.0), climate("y", "off", current = 27.0),
                person("p", true), person("q", false),
            ),
        )
        assertEquals(listOf(Figure("Lights", "1"), Figure("Indoors", "27°"), Figure("Home", "1")), full)
    }

    @Test fun `the indoor temperature falls back to the thermometers in rooms`() {
        val area = Area("hall", "Hall", listOf("sensor.a", "sensor.b", "sensor.c"))
        val snap = shot(
            sensor("a", "25", "temperature"), sensor("b", "27", "temperature"), sensor("c", "31", "temperature"),
            sensor("outside", "35", "temperature"), sensor("d", "junk", "temperature"),
            areas = listOf(area),
        )
        assertEquals(27.0, indoorTemperature(snap)!!, 0.001)
        assertEquals(null, indoorTemperature(shot(sensor("outside", "35", "temperature"))))
    }

    // ---- the home line ----

    @Test fun `the home line is calm when nothing needs anyone`() {
        assertEquals(HomeLine("Home, all quiet"), homeLine(shot(light("a", false), person("p", true))))
        assertEquals(HomeLine("Home, 3 lights on"), homeLine(shot(light("a", true), light("b", true), light("c", true))))
        assertEquals(HomeLine("Home, 1 light on, aircon on"), homeLine(shot(light("a", true), climate("x", "cool"))))
        assertEquals(HomeLine("Home, heating on"), homeLine(shot(climate("x", "heat"))))
        assertEquals(HomeLine("Nobody home, 2 lights on"), homeLine(shot(light("a", true), light("b", true), person("p", false))))
        assertEquals(HomeLine("Nobody home, all quiet"), homeLine(shot(person("p", false))))
    }

    @Test fun `an unlocked door leads the home line and is urgent when the house is guarded`() {
        val door = lock("front_door", "unlocked", "Front door")
        assertEquals(HomeLine("Front door unlocked", urgent = true), homeLine(shot(door, light("a", true), person("p", false))))
        assertEquals(HomeLine("Front door unlocked", urgent = true), homeLine(shot(door, houseMode("Night"), person("p", true))))
        assertEquals(HomeLine("Front door unlocked", urgent = false), homeLine(shot(door, person("p", true))))
        assertEquals(HomeLine("Front door jammed", urgent = true), homeLine(shot(lock("front_door", "jammed", "Front door"), person("p", true))))
    }

    @Test fun `other urgent things make the home line, low batteries do not`() {
        assertEquals(HomeLine("Water at Sink", urgent = true), homeLine(shot(binary("sink", true, "moisture", "Sink"))))
        assertEquals(
            HomeLine("Water at Sink, and 1 more", urgent = true),
            homeLine(shot(binary("sink", true, "moisture", "Sink"), binary("hall", true, "smoke", "Hall"))),
        )
        assertFalse(homeLine(shot(sensor("b", "5", "battery", "%"))).urgent)
        assertEquals(HomeLine("Home, all quiet"), homeLine(shot(sensor("b", "5", "battery", "%"))))
    }
}
