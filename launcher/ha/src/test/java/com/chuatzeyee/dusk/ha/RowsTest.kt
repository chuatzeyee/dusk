package com.chuatzeyee.dusk.ha

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RowsTest {
    private val entities = listOf(
        light("sofa", true, "Living room sofa lamp"), light("ceiling", false, "Living room ceiling"),
        light("desk", false, "Desk lamp"), lock("front_door", "unlocked", "Front door"),
        climate("bedroom", "cool", target = 24.0, name = "Bedroom aircon"),
        routine("good_night", "Good Night"), routine("good_morning", "Good Morning"), houseMode("Night"),
        person("a", true, "Alex"), Entity("scene.movie", "x", "Movie"),
        sensor("desk_signal", "-60", "signal_strength", "dBm", "Desk lamp signal"),
        Entity("switch.loose", "off", "Loose plug"),
    )
    private val areas = listOf(
        Area("living_room", "Living room", listOf("light.sofa", "light.ceiling")),
        Area("study", "Study", listOf("light.desk", "sensor.desk_signal")),
        Area("bedroom", "Bedroom", listOf("climate.bedroom")),
        Area("entrance", "Entrance", listOf("lock.front_door")),
    )
    private val snap = Snapshot(entities, areas)

    private fun heads(rows: List<Row>) = rows.filterIsInstance<Head>().map { it.label }
    private fun titles(rows: List<Row>) = rows.filterIsInstance<Line>().map { it.title }

    @Test fun `the first view goes pinned, routines, needs you, rooms, on now`() {
        val rows = overviewRows(snap, HaPrefs(pinned = listOf("light.desk")), "")
        assertEquals(listOf("Pinned", "Routines", "Needs you", "Rooms", "On now", "More"), heads(rows))
        assertEquals(
            listOf(
                "Desk lamp", "Good Morning", "Good Night", "House mode", "Front door is unlocked",
                "Living room", "Study", "Bedroom", "Entrance", "Not in a room",
                "Bedroom aircon", "Living room sofa lamp", "Home settings",
            ),
            titles(rows),
        )
        assertEquals(rows.size, rows.map { it.key }.toSet().size)
    }

    @Test fun `rows carry state, the dot and what they open`() {
        val lines = overviewRows(snap, HaPrefs(), "").filterIsInstance<Line>().associateBy { it.title }
        assertTrue(lines.getValue("Front door is unlocked").urgent)
        assertEquals("Cooling to 24", lines.getValue("Bedroom aircon").value)
        assertTrue(lines.getValue("Bedroom aircon").lit)
        assertEquals("Night", lines.getValue("House mode").value)
        assertEquals(Target.OpenRoom("living_room"), lines.getValue("Living room").target)
        assertEquals("1 light on", lines.getValue("Living room").value)
        assertEquals("Quiet", lines.getValue("Study").value)
        assertFalse(lines.getValue("Study").lit)
        assertEquals(Target.Device("script.routine_good_night"), lines.getValue("Good Night").target)
        assertEquals(Target.Go(Page.Manage), lines.getValue("Home settings").target)
    }

    @Test fun `hidden rooms leave the list and pins that no longer exist are skipped`() {
        val rows = overviewRows(snap, HaPrefs(pinned = listOf("light.gone"), hiddenRooms = listOf("study", "bedroom")), "")
        assertFalse("Pinned" in heads(rows))
        assertEquals(listOf("Living room", "Entrance"), titles(rows).filter { it in areas.map { a -> a.name } })
    }

    @Test fun `a home without donkeyhome shows its scenes where routines would be`() {
        val plain = Snapshot(listOf(light("a", false), Entity("scene.movie", "x", "Movie"), Entity("scene.dinner", "x", "Dinner")), emptyList())
        val rows = overviewRows(plain, HaPrefs(), "")
        assertEquals(listOf("Scenes", "Everything", "More"), heads(rows))
        assertEquals(listOf("Dinner", "Movie", "All devices", "Home settings"), titles(rows))
    }

    @Test fun `an empty server still gives a way to the settings`() {
        assertEquals(listOf("Home settings"), titles(overviewRows(Snapshot(emptyList()), HaPrefs(), "")))
    }

    @Test fun `many things on are cut short with a way to see them all`() {
        val many = Snapshot((1..8).map { light("l$it", true, "Lamp $it") })
        val rows = overviewRows(many, HaPrefs(), "")
        assertEquals(listOf("All devices", "Lamp 1", "Lamp 2", "Lamp 3", "5 more on"), titles(rows).take(5))
        assertEquals(Target.Go(Page.OnNow), rows.filterIsInstance<Line>().first { it.title == "5 more on" }.target)
    }

    @Test fun `typing turns the first view into matches across rooms, routines and entities`() {
        assertEquals(listOf("Good Morning", "Good Night"), titles(overviewRows(snap, HaPrefs(), "good")))
        assertEquals(listOf("Living room", "Living room ceiling", "Living room sofa lamp"), titles(overviewRows(snap, HaPrefs(), "liv")))
        assertEquals("things held back show when typed for", listOf("Desk lamp signal"), titles(overviewRows(snap, HaPrefs(), "signal")))
        assertTrue(overviewRows(snap, HaPrefs(), "zzz").isEmpty())
        assertTrue(overviewRows(snap, HaPrefs(), "liv").none { it is Head })
    }

    @Test fun `typing does not bring back a hidden room or what is in it`() {
        val hidden = HaPrefs(hiddenRooms = listOf("study"))
        assertTrue(overviewRows(snap, hidden, "desk").isEmpty())
        assertTrue(overviewRows(snap, hidden, "study").isEmpty())
    }

    @Test fun `a room lists everyday things with short names, and everything when typed for`() {
        val room = arrange(snap).rooms[0]
        assertEquals(listOf("Ceiling", "Sofa lamp"), titles(entityRows(room.entities, room.name, "")))
        val study = arrange(snap).rooms[1]
        assertEquals(listOf("Desk lamp"), titles(entityRows(study.entities, study.name, "")))
        assertEquals(listOf("Desk lamp signal"), titles(entityRows(study.entities, study.name, "sig")))
    }

    @Test fun `the settings page lists the connection, hidden rooms, pins and forgetting`() {
        val rows = manageRows(snap, HaPrefs("http://home.test", "https://away.test", listOf("light.desk", "light.gone"), listOf("study", "old_room")))
        assertEquals(listOf("Connection", "Hidden rooms", "Pinned", "This phone"), heads(rows))
        assertEquals(listOf("Sign in again", "Address when away from home", "Study", "Old room", "Desk lamp", "Gone", "Forget this home"), titles(rows))
        val forget = rows.filterIsInstance<Line>().last().target as Target.Confirm
        assertEquals("Enter rests on keeping the home", Choice.Leave, forget.controls[forget.start].choice)
        assertEquals(listOf("Connection", "This phone"), heads(manageRows(null, HaPrefs())))
    }

    @Test fun `a row offers pin or unpin, a room offers hiding`() {
        val lamp = Line("e:light.desk", "Desk lamp", "Off", Target.Device("light.desk"))
        assertEquals(listOf(Control("Pin to the top", Choice.Pin("light.desk"))), moreOf(lamp, HaPrefs()))
        assertEquals(listOf(Control("Unpin", Choice.Unpin("light.desk"))), moreOf(lamp, HaPrefs(pinned = listOf("light.desk"))))
        val room = Line("room:study", "Study", "Quiet", Target.OpenRoom("study"))
        assertEquals(listOf(Control("Hide this room", Choice.HideRoom("study"))), moreOf(room, HaPrefs()))
        assertTrue(moreOf(Line("go:manage", "Home settings", "", Target.Go(Page.Manage)), HaPrefs()).isEmpty())
    }

    @Test fun `the header answers what the home is doing`() {
        val overview = headerOf(Page.Overview, snap, null, null, emptyList(), "", 0)
        assertEquals(Header("Home", "Night mode", "Alex is home", "1 light is on. The aircon is cooling to 24. The door is unlocked."), overview)
        val room = arrange(snap).rooms[1]
        assertEquals(Header("Study", "", "Quiet", "Type to find 1 more thing."), headerOf(Page.RoomPage("study"), snap, null, room, room.entities, "", 0))
        assertEquals("Not connected", headerOf(Page.Overview, null, Problem.UNREACHABLE, null, emptyList(), "", 0).headline)
        assertEquals("One moment", headerOf(Page.Overview, null, null, null, emptyList(), "", 0).headline)
        assertTrue(headerOf(Page.Overview, snap, Problem.TIMED_OUT, null, emptyList(), "", 0).sentence.endsWith("Showing what was last known."))
        assertEquals("2 matches. Enter acts on the top one.", headerOf(Page.Overview, snap, null, null, emptyList(), "good", 2).sentence)
        assertTrue(headerOf(Page.Overview, snap, null, null, emptyList(), "zzz", 0).sentence.startsWith("Nothing found"))
        assertEquals("Gone", headerOf(Page.RoomPage("x"), snap, null, null, emptyList(), "", 0).headline)
        assertTrue(headerOf(Page.Overview, Snapshot(entities, areasNote = "Rooms note."), null, null, emptyList(), "", 0).sentence == "Rooms note.")
    }

    @Test fun `headlines shrink as they grow`() {
        assertEquals(60, headlineSize("All quiet"))
        assertEquals(48, headlineSize("Nobody is home"))
        assertEquals(40, headlineSize("Alex and Sam are home"))
    }
}
