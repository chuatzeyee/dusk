package com.chuatzeyee.dusk.ha

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoomsTest {
    private val entities = listOf(
        sensor("living_temperature", "26", "temperature", "°C", "Living room temperature"),
        light("sofa", true, "Living room sofa lamp"),
        Entity("fan.ceiling", "on", "Living room fan"),
        climate("living", "off", name = "Living room aircon"),
        light("ceiling", false, "Living room ceiling"),
        light("desk", false, "Desk lamp"),
        sensor("desk_signal", "-60", "signal_strength", "dBm", "Desk lamp signal"),
        Entity("script.loose", "off", "Loose script"),
        person("p", true),
        Entity("zone.home", "1", "Home"),
        Entity("update.core", "off", "Core update"),
    )
    private val areas = listOf(
        Area("living_room", "Living room", listOf("light.sofa", "fan.ceiling", "climate.living", "light.ceiling", "sensor.living_temperature", "light.gone", "light.sofa")),
        Area("study", "Study", listOf("light.desk", "sensor.desk_signal")),
        Area("empty", "Store room", emptyList()),
    )
    private val house = arrange(Snapshot(entities, areas))

    @Test fun `rooms keep the server's order and hold only entities that exist`() {
        assertEquals(listOf("Living room", "Study", "Store room"), house.rooms.map { it.name })
        assertEquals(5, house.rooms[0].entities.size)
    }

    @Test fun `within a room, switches come before readings and names sort inside a kind`() {
        assertEquals(
            listOf("light.ceiling", "light.sofa", "fan.ceiling", "climate.living", "sensor.living_temperature"),
            house.rooms[0].entities.map { it.id },
        )
    }

    @Test fun `what is in no room goes elsewhere, and people, zones and updates are never rows`() {
        assertEquals(listOf("script.loose"), house.elsewhere.map { it.id })
    }

    @Test fun `everyday things show, the rest waits to be typed for`() {
        assertTrue(isEveryday(light("a", false)))
        assertTrue(isEveryday(sensor("t", "20", "temperature")))
        assertTrue(isEveryday(binary("d", false, "door")))
        assertTrue(isEveryday(Entity("script.bedtime", "off", "Bedtime")))
        assertFalse(isEveryday(sensor("s", "-60", "signal_strength")))
        assertFalse(isEveryday(sensor("plain", "3", null)))
        assertFalse(isEveryday(binary("b", false, null)))
        assertFalse(isEveryday(Entity("number.volume", "3", "Volume")))
        assertFalse("routines have their own section", isEveryday(routine("good_night", "Good Night")))
        assertEquals(1, heldBack(house.rooms[1].entities))
    }

    @Test fun `the room summary says what is on`() {
        assertEquals("1 light on, fan on", roomSummary(house.rooms[0]))
        assertEquals("Quiet", roomSummary(house.rooms[1]))
        assertEquals("Nothing here yet", roomSummary(house.rooms[2]))
        val busy = Room("r", "R", listOf(light("a", true), light("b", true), climate("c", "cool"), Entity("media_player.tv", "playing", "TV")))
        assertEquals("2 lights on, climate on, playing", roomSummary(busy))
    }

    @Test fun `the room headline counts lights and other things`() {
        assertEquals("1 light and 1 thing on", roomHeadline(house.rooms[0]))
        assertEquals("Quiet", roomHeadline(house.rooms[1]))
        assertEquals("2 lights on", roomHeadline(Room("r", "R", listOf(light("a", true), light("b", true)))))
        assertEquals("2 things on", roomHeadline(Room("r", "R", listOf(climate("c", "cool"), Entity("fan.f", "on", "F")))))
    }

    @Test fun `a room name at the front of an entity name is dropped inside that room`() {
        assertEquals("Sofa lamp", shortName("Living room sofa lamp", "Living room"))
        assertEquals("Living room", shortName("Living room", "Living room"))
        assertEquals("Desk lamp", shortName("Desk lamp", "Living room"))
        assertEquals("Desk lamp", shortName("Desk lamp", ""))
    }

    @Test fun `matching ranks a prefix first, then a word start, then anywhere`() {
        assertEquals(0, matchRank("liv", "Living room"))
        assertEquals(1, matchRank("room", "Living room"))
        assertEquals(2, matchRank("ving", "Living room"))
        assertNull(matchRank("kitchen", "Living room"))
        assertEquals(0, matchRank("", "Anything"))
        assertEquals(1, matchRank("sofa liv", "Living room sofa lamp"))
        assertNull(matchRank("sofa x", "Living room sofa lamp"))
        assertEquals(0, matchRank("LIV", "living room"))
    }

    @Test fun `search keeps the given order within a rank`() {
        val names = listOf("Bedroom lamp", "Lamp one", "Floor lamp", "Fan", "Lamp two")
        assertEquals(listOf("Lamp one", "Lamp two", "Bedroom lamp", "Floor lamp"), search("lamp", names) { it })
        assertEquals(names, search(" ", names) { it })
        assertTrue(search("zzz", names) { it }.isEmpty())
    }
}
