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

/** The dashboard's layout, and tiles that change at once and quietly go back when the server says no. */
@OptIn(ExperimentalCoroutinesApi::class)
class DashTest {
    private val entities = listOf(
        light("sofa", true, "Living room sofa lamp"), light("ceiling", false, "Living room ceiling"),
        Entity("fan.living", "on", "Living room fan", percent = 33, percentStep = 33.33),
        climate("living", "cool", target = 24.0, current = 26.4, name = "Living room aircon"),
        Entity("cover.blind", "open", "Living room blind", percent = 100),
        Entity("media_player.speaker", "playing", "Living room speaker", mediaTitle = "A song"),
        sensor("living_temperature", "27.1", "temperature", "°C", "Living room temperature"),
        sensor("living_humidity", "64", "humidity", "%", "Living room humidity"),
        binary("window", false, "window", "Living room window"),
        lock("front_door", "locked", "Front door"), Entity("camera.door", "idle", "Door camera"),
        light("desk", false, "Desk lamp"),
        routine("good_morning", "Good Morning"), routine("good_night", "Good Night"), houseMode("Home"),
        person("a", true, "Alex Tan"), person("s", false, "Sam"),
        sensor("remote_battery", "12", "battery", "%", "Remote battery"),
    )
    private val areas = listOf(
        Area("living_room", "Living room", listOf("light.sofa", "light.ceiling", "fan.living", "climate.living", "cover.blind", "media_player.speaker", "sensor.living_temperature", "sensor.living_humidity", "binary_sensor.window")),
        Area("entrance", "Entrance", listOf("lock.front_door", "camera.door")),
        Area("study", "Study", listOf("light.desk")),
    )
    private val snap = Snapshot(entities, areas)

    private fun shape(bands: List<Band>) = bands.map { band ->
        when (band) {
            is Band.Label -> band.text
            is Band.Cells -> band.cells.joinToString(" | ") { cell ->
                when (cell) {
                    is Cell.Device -> cell.tile.name
                    is Cell.RoomTile -> cell.card.name
                    is Cell.Pill -> cell.title
                    is Cell.Need -> cell.text
                }
            }
        }
    }

    @Test fun `a room card shows what is on as a few icons, and how warm it is`() {
        val living = roomCardOf(arrange(snap).rooms[0])
        assertEquals("Living room", living.name)
        assertEquals(Icon.SOFA, living.icon)
        assertEquals(listOf(Icon.BULB, Icon.FAN, Icon.SNOWFLAKE, Icon.SPEAKER), living.on)
        assertEquals("27°", living.temperature)
        assertTrue(living.active)
        val study = roomCardOf(arrange(snap).rooms[2])
        assertEquals(Icon.DESK, study.icon)
        assertTrue(study.on.isEmpty())
        assertNull(study.temperature)
        assertFalse(study.active)
        assertEquals("no thermometer, so the climate device's own reading", 26.4, roomTemperature(listOf(climate("x", "cool", current = 26.4)))!!, 0.001)
    }

    @Test fun `people are badges with an initial`() {
        assertEquals(listOf(Badge("Alex", "A", home = true), Badge("Sam", "S", home = false)), badgesOf(entities))
        assertTrue(badgesOf(listOf(light("a", true))).isEmpty())
    }

    @Test fun `the first view is bands of pills, a strip, room cards and tiles`() {
        val bands = bandsOf(overviewRows(snap, HaPrefs(pinned = listOf("light.desk")), ""), snap, grouped = false)
        assertEquals(
            listOf(
                "Pinned", "Desk lamp",
                "Routines", "Good Morning | Good Night | Home mode",
                "Needs you", "Remote battery is at 12 percent",
                "Rooms", "Living room | Entrance", "Study",
                "On now", "Living room aircon", "A song", "Living room sofa lamp | 1 more on",
                "More", "Home settings",
            ),
            shape(bands).map { if (it == "Living room speaker") "A song" else it },
        )
        val columns = bands.filterIsInstance<Band.Cells>().associate { it.cells[0].key to it.columns }
        assertEquals(3, columns["routine:script.routine_good_morning"])
        assertEquals(1, columns["need:sensor.remote_battery"])
        assertEquals(2, columns["room:living_room"])
        assertEquals("a card takes the whole width", 1, columns["on:climate.living"])
        assertEquals(bands.size, bands.map { it.key }.toSet().size)
    }

    @Test fun `a room is tiles in labelled groups, cards on their own, figures three to a band`() {
        val room = arrange(snap).rooms[0]
        val bands = bandsOf(entityRows(room.entities, room.name, ""), snap, grouped = true)
        assertEquals(
            listOf(
                "Lights", "Ceiling | Sofa lamp",
                "Air", "Fan", "Aircon",
                "Doors and blinds", "Blind",
                "Media", "Speaker",
                "Readings", "Window | Humidity | Temperature",
            ),
            shape(bands),
        )
    }

    @Test fun `the filter narrows the tiles, without group labels`() {
        val bands = bandsOf(overviewRows(snap, HaPrefs(), "liv"), snap, grouped = false)
        assertTrue(bands.none { it is Band.Label })
        assertEquals("Living room", shape(bands)[0].substringBefore(" |"))
        assertTrue(shape(bands).any { "Living room sofa lamp" in it })
        assertTrue(bandsOf(overviewRows(snap, HaPrefs(), "zzz"), snap, grouped = false).isEmpty())
    }

    @Test fun `each row becomes the right kind of cell`() {
        val rooms = arrange(snap).rooms.associateBy { it.id }
        fun cell(line: Line) = cellOf(line, snap, rooms)
        assertTrue(cell(Line("room:study", "Study", "Quiet", Target.OpenRoom("study"))) is Cell.RoomTile)
        assertNull(cell(Line("room:gone", "Gone", "", Target.OpenRoom("gone"))))
        assertNull(cell(Line("e:light.gone", "Gone", "", Target.Device("light.gone"))))
        val need = cell(Line("need:lock.front_door", "Front door is unlocked", "", Target.Device("lock.front_door"), urgent = true)) as Cell.Need
        assertEquals(Icon.ALERT to true, need.icon to need.urgent)
        val battery = cell(Line("need:sensor.remote_battery", "Low", "", Target.Device("sensor.remote_battery"))) as Cell.Need
        assertEquals(Icon.BATTERY, battery.icon)
        val routine = cell(Line("routine:script.routine_good_night", "Good Night", "", Target.Device("script.routine_good_night"))) as Cell.Pill
        assertEquals(Icon.MOON to Span.THIRD, routine.icon to routine.span)
        val settings = cell(Line("go:manage", "Home settings", "", Target.Go(Page.Manage))) as Cell.Pill
        assertEquals(Icon.GEAR to Span.HALF, settings.icon to settings.span)
        val pinnedRoutine = cell(Line("pin:script.routine_good_night", "Good Night", "Run", Target.Device("script.routine_good_night")))
        assertTrue("a pinned routine is a tile like any pinned thing", pinnedRoutine is Cell.Device)
    }

    @Test fun `a room shows up to three readings under its headline`() {
        val figures = roomFigures(arrange(snap).rooms[0].entities)
        assertEquals(listOf("27" to "°", "64" to "%"), figures.map { it.figure to it.unit })
        assertTrue(roomFigures(arrange(snap).rooms[2].entities).isEmpty())
    }

    // ---- tiles change at once, and go back when refused ----

    private class Rig(val c: HaController, val home: FakeHome)

    private suspend fun TestScope.live(): Rig {
        val home = FakeHome()
        home.statesBody = """[{"entity_id":"light.a","state":"off","attributes":{"friendly_name":"Lamp","supported_color_modes":["brightness"]}},
            {"entity_id":"climate.b","state":"cool","attributes":{"friendly_name":"Aircon","temperature":24,"min_temp":16,"max_temp":30}},
            {"entity_id":"camera.c","state":"idle","attributes":{"friendly_name":"Door camera"}}]"""
        home.areasBody = """{"areas":[{"id":"hall","name":"Hall","entities":["light.a","climate.b","camera.c"]}],"important":[]}"""
        val vault = FakeVault(HaPrefs(address = home.base), Outcome.Ok(home.longLived))
        val c = HaController(vault, backgroundScope, home, StandardTestDispatcher(testScheduler), clock = { testScheduler.currentTime })
        c.start()
        val session = c.session
        assertNotNull(session)
        backgroundScope.launch { c.watch(session!!) }
        runCurrent()
        return Rig(c, home)
    }

    private fun lamp(rig: Rig) = rig.c.shown!!.entity("light.a")!!

    @Test fun `a tapped tile changes at once, before the server has answered`() = runTest {
        val rig = live()
        rig.c.activate(rig.c.lines.first { it.title == "Hall" })
        rig.c.activate(rig.c.lines.first { it.title == "Lamp" })
        assertEquals("on", lamp(rig).state)
        assertEquals("the server's own picture is untouched", "off", rig.c.snapshot!!.entity("light.a")!!.state)
        assertEquals(Tone.WARM, tileOf(lamp(rig)).tone)
        assertEquals(0, rig.home.count("/api/services/light/turn_on"))
        runCurrent()
        assertEquals(1, rig.home.count("/api/services/light/turn_on"))
    }

    @Test fun `when the server refuses, the tile quietly goes back and one sentence says why`() = runTest {
        val rig = live()
        rig.home.overrides["/api/services/light/turn_on"] = HttpAnswer.Got(500, "")
        rig.c.level("light.a", 40)
        assertEquals("on" to 40, lamp(rig).state to lamp(rig).percent)
        runCurrent()
        assertEquals("off", lamp(rig).state)
        assertEquals(Problem.SERVER_TROUBLE.sentence, rig.c.notice)
    }

    @Test fun `the guess holds until the server's next picture, then the server has the last word`() = runTest {
        val rig = live()
        rig.c.level("light.a", 40)
        runCurrent()
        assertEquals("the server still says off in the old picture, the tile holds", "on", lamp(rig).state)
        advanceTimeBy(401)
        assertEquals("the fake server did not really switch it, and its word is final", "off", lamp(rig).state)
        assertNull(rig.c.problem)
    }

    @Test fun `a picture that arrives while the call is still on its way does not undo the tile`() = runTest {
        val rig = live()
        rig.home.statesBody = rig.home.statesBody   // the server keeps saying off
        rig.c.level("light.a", 40)
        // The regular refresh comes round before the call has been sent at all.
        advanceTimeBy(0)
        assertEquals("on", lamp(rig).state)
    }

    @Test fun `card buttons send their call and step the figure at once`() = runTest {
        val rig = live()
        val aircon = rig.c.shown!!.entity("climate.b")!!
        rig.c.press(temperatureCall(aircon, warmer = false)!!)
        assertEquals(23.0, rig.c.shown!!.entity("climate.b")!!.targetTemperature)
        assertEquals("23", tileOf(rig.c.shown!!.entity("climate.b")!!).figure)
        runCurrent()
        assertEquals("""{"entity_id":"climate.b","temperature":23.0}""", rig.home.asked.last { it.url.endsWith("/set_temperature") }.body)
    }

    @Test fun `a level on something without one does nothing`() = runTest {
        val rig = live()
        val asked = rig.home.asked.size
        rig.c.level("camera.c", 50)
        rig.c.level("light.gone", 50)
        runCurrent()
        assertEquals(asked, rig.home.asked.size)
    }

    @Test fun `a camera opens large and Back returns`() = runTest {
        val rig = live()
        rig.c.activate(rig.c.lines.first { it.title == "Hall" })
        rig.c.openCamera("camera.c")
        assertEquals(Page.Camera("camera.c"), rig.c.page)
        assertEquals("Door camera", rig.c.header.label)
        assertTrue(rig.c.canGoBack)
        rig.c.type('x')
        assertEquals("typing does not filter a picture", "", rig.c.query)
        assertTrue(rig.c.back())
        assertEquals(Page.RoomPage("hall"), rig.c.page)
    }

    @Test fun `the dashboard is drawn for the home and its rooms, a plain list for settings`() = runTest {
        val rig = live()
        assertTrue(rig.c.tiled)
        assertTrue(rig.c.bands.isNotEmpty())
        rig.c.activate(rig.c.lines.first { it.title == "Home settings" })
        assertFalse(rig.c.tiled)
    }

    // ---- pictures ----

    @Test fun `pictures are asked from the server itself, with the token, and nowhere else`() {
        val asked = mutableListOf<HttpRequest>()
        val transport = object : Transport {
            override fun send(request: HttpRequest): HttpAnswer = ok("[]")
            override fun bytes(request: HttpRequest): ByteArray? { asked += request; return byteArrayOf(1, 2, 3) }
        }
        val api = HaApi(Connection(listOf("http://192.168.50.10"), "made-up-token"), transport)
        assertEquals(3, api.picture("/api/camera_proxy/camera.door")!!.size)
        assertEquals("http://192.168.50.10/api/camera_proxy/camera.door", asked.single().url)
        assertEquals("made-up-token", asked.single().token)
        assertNull("a full address is never followed", api.picture("https://elsewhere.example.org/art.jpg"))
        assertNull(api.picture("//elsewhere.example.org/art.jpg"))
        assertNull(api.picture("art.jpg"))
        assertEquals(1, asked.size)
        assertNull("a transport without pictures gives none", HaApi(Connection(listOf("http://192.168.50.10"), "t"), FakeTransport { ok("") }).picture("/x"))
    }

    @Test fun `the new attributes are read, and art on another server is ignored`() {
        val body = """[
          {"entity_id":"media_player.a","state":"playing","attributes":{"media_title":"A song","media_artist":" Someone ","entity_picture":"/api/media_player_proxy/media_player.a?token=x","icon":"mdi:speaker"}},
          {"entity_id":"media_player.b","state":"playing","attributes":{"entity_picture":"https://elsewhere.example.org/art.jpg"}},
          {"entity_id":"media_player.c","state":"playing","attributes":{"entity_picture":"//elsewhere.example.org/art.jpg"}},
          {"entity_id":"light.d","state":"off","attributes":{"supported_color_modes":["onoff"]}},
          {"entity_id":"light.e","state":"off","attributes":{"supported_color_modes":["color_temp","xy"]}},
          {"entity_id":"light.f","state":"on","attributes":{"brightness":128}},
          {"entity_id":"fan.g","state":"on","attributes":{"percentage":50,"percentage_step":25}}
        ]"""
        val all = (parseStates(body) as Outcome.Ok).value
        assertEquals("Someone", all[0].mediaArtist)
        assertEquals("/api/media_player_proxy/media_player.a?token=x", all[0].picture)
        assertEquals("mdi:speaker", all[0].icon)
        assertNull(all[1].picture)
        assertNull(all[2].picture)
        assertFalse(all[3].dimmable)
        assertTrue(all[4].dimmable)
        assertTrue(all[5].dimmable)
        assertEquals(25.0, all[6].percentStep)
    }

    @Test fun `only the last few pictures are kept, in memory`() {
        val cache = PictureCache<String>(max = 2)
        cache["a"] = "A"
        cache["b"] = "B"
        assertEquals("A", cache["a"])
        cache["c"] = "C"
        assertEquals(2, cache.size())
        assertNull("the one not looked at for longest goes", cache["b"])
        assertEquals("A", cache["a"])
        assertEquals("C", cache["c"])
    }
}
