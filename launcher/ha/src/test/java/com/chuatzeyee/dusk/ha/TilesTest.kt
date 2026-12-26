package com.chuatzeyee.dusk.ha

import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Icons, tile states, level and temperature maths, and guessing what the server will say. */
class TilesTest {
    private fun dim(id: String, on: Boolean, percent: Int? = null) = light(id, on).copy(percent = percent, dimmable = true)

    // ---- which icon ----

    @Test fun `home assistant's own icon names are read by the word in them`() {
        assertEquals(Icon.SOFA, iconForHint("mdi:sofa"))
        assertEquals(Icon.SOFA, iconForHint("mdi:sofa-outline"))
        assertEquals(Icon.BED, iconForHint("mdi:bed-king"))
        assertEquals(Icon.SUN, iconForHint("mdi:weather-sunset-up"))
        assertEquals(Icon.MOON, iconForHint("mdi:weather-night"))
        assertEquals(Icon.LEAVE, iconForHint("mdi:exit-run"))
        assertEquals(Icon.HOUSE, iconForHint("mdi:home-import-outline"))
        assertEquals(Icon.POWER, iconForHint("mdi:power"))
        assertEquals(Icon.FAN, iconForHint("MDI:Ceiling-Fan"))
        assertEquals(Icon.LOCK_OPEN, iconForHint("mdi:lock-open-variant"))
        assertEquals(Icon.LOCK, iconForHint("mdi:lock"))
        assertEquals(Icon.TV, iconForHint("mdi:movie-open"))
        assertNull(iconForHint("mdi:zodiac-leo"))
        assertNull(iconForHint(null))
        assertNull(iconForHint("  "))
    }

    @Test fun `an entity's icon comes from what it is doing, then the owner's hint, then its kind`() {
        assertEquals(Icon.LOCK, iconOf(lock("a", "locked")))
        assertEquals(Icon.LOCK_OPEN, iconOf(lock("a", "unlocked")))
        assertEquals(Icon.LOCK_OPEN, iconOf(lock("a", "jammed")))
        assertEquals(Icon.SNOWFLAKE, iconOf(climate("a", "cool")))
        assertEquals(Icon.FLAME, iconOf(climate("a", "heat")))
        assertEquals(Icon.THERMOMETER, iconOf(climate("a", "off")))
        assertEquals(Icon.BULB, iconOf(light("a", true)))
        assertEquals(Icon.SOFA, iconOf(light("a", true).copy(icon = "mdi:sofa")))
        assertEquals(Icon.PLUG, iconOf(Entity("switch.a", "on", "A")))
        assertEquals(Icon.TV, iconOf(Entity("media_player.a", "off", "A", deviceClass = "tv")))
        assertEquals(Icon.SPEAKER, iconOf(Entity("media_player.a", "off", "A")))
        assertEquals(Icon.BLIND, iconOf(Entity("cover.a", "open", "A")))
        assertEquals(Icon.DOOR, iconOf(Entity("cover.a", "open", "A", deviceClass = "garage")))
        assertEquals(Icon.THERMOMETER, iconOf(sensor("t", "20", "temperature")))
        assertEquals(Icon.DROPLET, iconOf(sensor("h", "60", "humidity")))
        assertEquals(Icon.BATTERY, iconOf(sensor("b", "60", "battery")))
        assertEquals(Icon.DOOR, iconOf(binary("d", true, "door")))
        assertEquals(Icon.MOTION, iconOf(binary("m", true, "motion")))
        assertEquals(Icon.ALERT, iconOf(binary("s", true, "smoke")))
        assertEquals(Icon.GAUGE, iconOf(sensor("x", "1", null)))
        assertEquals(Icon.MORE, iconOf(Entity("number.x", "1", "X")))
        assertEquals(Icon.CAMERA, iconOf(Entity("camera.x", "idle", "X")))
        assertEquals(Icon.VACUUM, iconOf(Entity("vacuum.x", "docked", "X")))
    }

    @Test fun `routines and rooms get their icon from the server's hint or an everyday word, never an id`() {
        assertEquals(Icon.SUN, iconOf(routine("x1", "Good Morning")))
        assertEquals(Icon.MOON, iconOf(routine("x2", "Good Night")))
        assertEquals(Icon.LEAVE, iconOf(routine("x3", "Leaving Home")))
        assertEquals(Icon.HOUSE, iconOf(routine("x4", "I'm Home")))
        assertEquals(Icon.POWER, iconOf(routine("x5", "Everything Off")))
        assertEquals(Icon.TV, iconOf(routine("x6", "Movie Time")))
        assertEquals(Icon.ROUTINE, iconOf(routine("good_morning", "Something else")))
        assertEquals("the hint wins over the name", Icon.FLAME, iconOf(routine("x", "Good Night").copy(icon = "mdi:fire")))
        assertEquals(Icon.SPARKLE, iconOf(Entity("scene.x", "x", "Dinner")))

        assertEquals(Icon.SOFA, roomIcon("Living Room"))
        assertEquals(Icon.BED, roomIcon("Main bedroom"))
        assertEquals(Icon.KITCHEN, roomIcon("Kitchen"))
        assertEquals(Icon.BATH, roomIcon("Bathroom"))
        assertEquals(Icon.DESK, roomIcon("Study"))
        assertEquals(Icon.DOOR, roomIcon("Entrance"))
        assertEquals(Icon.LEAF, roomIcon("Balcony"))
        assertEquals(Icon.ROOM, roomIcon("Zone 7"))
        assertEquals("every icon has a drawing", Icon.entries.size, Icon.entries.toSet().size)
    }

    // ---- what a tile shows ----

    @Test fun `a lamp is warm and filled when on, with a bar for its brightness`() {
        val on = tileOf(dim("a", true, 60))
        assertEquals(TileKind.LIGHT, on.kind)
        assertEquals(Tone.WARM, on.tone)
        assertEquals(0.6f, on.bar!!, 0.001f)
        assertTrue(on.slides)
        assertEquals("On, 60 percent", on.label)
        assertEquals(Span.HALF, on.span)
        assertEquals("Lights", on.group)

        val off = tileOf(dim("a", false))
        assertEquals(Tone.OFF, off.tone)
        assertEquals("an off lamp that can dim has an empty bar to drag", 0f, off.bar!!, 0.001f)
        assertEquals("on without a level is full", 1f, tileOf(dim("a", true)).bar!!, 0.001f)

        val plain = tileOf(light("a", true))
        assertNull("a lamp that cannot dim has no bar", plain.bar)
        assertFalse(plain.slides)
    }

    @Test fun `a fan shows its speed as steps`() {
        val three = tileOf(Entity("fan.a", "on", "A", percent = 33, percentStep = 33.33))
        assertEquals(TileKind.FAN, three.kind)
        assertEquals(Tone.CALM, three.tone)
        assertEquals(3, three.steps)
        assertEquals(1, three.stepsOn)
        assertEquals(2, tileOf(Entity("fan.a", "on", "A", percent = 67, percentStep = 33.33)).stepsOn)
        assertEquals(3, tileOf(Entity("fan.a", "on", "A", percent = 100, percentStep = 33.33)).stepsOn)
        assertEquals(0, tileOf(Entity("fan.a", "off", "A", percent = 0, percentStep = 33.33)).stepsOn)
        assertEquals(4, tileOf(Entity("fan.a", "on", "A", percent = 50, percentStep = 25.0)).steps)
        assertEquals(6, fanSteps(Entity("fan.a", "on", "A", percentStep = 1.0)))
        assertEquals(3, fanSteps(Entity("fan.a", "on", "A")))
        assertEquals(0, tileOf(Entity("fan.a", "on", "A")).steps)
        assertEquals(1, stepsLit(1, 3))
        assertEquals(0, stepsLit(0, 3))
        assertEquals(0, stepsLit(null, 3))
    }

    @Test fun `a blind is a card with how open it is`() {
        val half = tileOf(Entity("cover.a", "open", "A", percent = 40))
        assertEquals(Span.FULL, half.span)
        assertEquals(0.4f, half.bar!!, 0.001f)
        assertTrue(half.slides)
        assertEquals(Tone.CALM, half.tone)
        assertEquals(0f, tileOf(Entity("cover.a", "closed", "A")).bar!!, 0.001f)
        assertEquals(1f, tileOf(Entity("cover.a", "open", "A")).bar!!, 0.001f)
        assertEquals(Tone.OFF, tileOf(Entity("cover.a", "closed", "A")).tone)
        assertFalse(tileOf(Entity("cover.a", "open", "A")).slides)
    }

    @Test fun `a lock is quiet when locked and wants attention when not`() {
        assertEquals(Tone.OFF, tileOf(lock("a", "locked")).tone)
        assertEquals(Icon.LOCK, tileOf(lock("a", "locked")).icon)
        assertEquals(Tone.ALERT, tileOf(lock("a", "unlocked")).tone)
        assertEquals(Icon.LOCK_OPEN, tileOf(lock("a", "unlocked")).icon)
        assertEquals("Doors and blinds", tileOf(lock("a", "locked")).group)
    }

    @Test fun `climate is a card with one large figure`() {
        val cooling = tileOf(climate("a", "cool", target = 24.0, current = 26.5))
        assertEquals(Span.FULL, cooling.span)
        assertEquals("24", cooling.figure)
        assertEquals("°", cooling.unit)
        assertEquals("Cooling to 24", cooling.label)
        assertEquals(Tone.CALM, cooling.tone)
        val off = tileOf(climate("a", "off", target = 24.0, current = 26.5))
        assertEquals("off shows what the room is at", "26.5", off.figure)
        assertEquals(Tone.OFF, off.tone)
        assertNull(tileOf(climate("a", "off")).figure)
    }

    @Test fun `a player is a card while something is on it, a small tile when not`() {
        val playing = tileOf(Entity("media_player.a", "playing", "Speaker", mediaTitle = "A song", mediaArtist = "Someone", picture = "/api/media_player_proxy/media_player.a"))
        assertEquals(Span.FULL, playing.span)
        assertEquals("A song, Someone", playing.label)
        assertEquals("/api/media_player_proxy/media_player.a", playing.picture)
        assertEquals(Tone.CALM, playing.tone)
        assertEquals(Span.FULL, tileOf(Entity("media_player.a", "paused", "Speaker", mediaTitle = "A song")).span)
        val off = tileOf(Entity("media_player.a", "off", "Speaker", picture = "/x"))
        assertEquals(Span.HALF, off.span)
        assertEquals("Off", off.label)
        assertNull(off.picture)
    }

    @Test fun `readings are compact figures`() {
        val warm = tileOf(sensor("t", "27.14", "temperature", "°C"))
        assertEquals(Span.THIRD, warm.span)
        assertEquals("27", warm.figure)
        assertEquals("°", warm.unit)
        assertEquals("4.5", tileOf(sensor("x", "4.52", null, "kW")).figure)
        assertEquals("kW", tileOf(sensor("x", "4.52", null, "kW")).unit)
        assertEquals("%", tileOf(sensor("h", "64", "humidity", "%")).unit)
        assertEquals("Charging", tileOf(sensor("s", "charging", null)).figure)
        assertEquals(Tone.ALERT, tileOf(sensor("b", "12", "battery", "%")).tone)
        assertEquals(Tone.OFF, tileOf(sensor("b", "80", "battery", "%")).tone)
        assertEquals("Open", tileOf(binary("d", true, "door")).figure)
        assertEquals(Tone.CALM, tileOf(binary("d", true, "door")).tone)
        assertEquals(Tone.ALERT, tileOf(binary("s", true, "smoke")).tone)
        assertEquals(Tone.OFF, tileOf(binary("s", false, "smoke")).tone)
        assertEquals("27", glance(27.14))
        assertEquals("9.5", glance(9.46))
    }

    @Test fun `a camera is a card with its still, and something not answering is dimmed`() {
        val camera = tileOf(Entity("camera.door", "idle", "Door"))
        assertEquals(Span.FULL, camera.span)
        assertEquals("/api/camera_proxy/camera.door", camera.picture)
        val gone = tileOf(Entity("light.a", STATE_UNAVAILABLE, "A", dimmable = true))
        assertFalse(gone.answering)
        assertEquals("Not answering", gone.label)
        assertEquals(Tone.OFF, gone.tone)
        assertNull(gone.bar)
        assertFalse(gone.slides)
        assertEquals("Ceiling", tileOf(light("a", true, "Living room ceiling"), "Ceiling").name)
    }

    // ---- levels and temperature ----

    @Test fun `a drag becomes a percent, snapped to the step`() {
        assertEquals(0, dragToPercent(-0.2f))
        assertEquals(100, dragToPercent(1.4f))
        assertEquals(37, dragToPercent(0.37f))
        assertEquals(35, dragToPercent(0.37f, 5))
        assertEquals(40, dragToPercent(0.38f, 5))
        assertEquals(33, dragToPercent(0.4f, 33))
        assertEquals(66, dragToPercent(0.6f, 33))
        assertEquals(0, dragToPercent(0.1f, 33))
        assertEquals(50, dragToPercent(0.5f, 0))
        assertEquals(5, levelStep(dim("a", true)))
        assertEquals(33, levelStep(Entity("fan.a", "on", "A", percentStep = 33.33)))
        assertEquals(25, levelStep(Entity("fan.a", "on", "A", percentStep = 25.0)))
    }

    @Test fun `a level is sent as brightness, speed or position, and zero switches off`() {
        val lamp = levelCall(dim("a", true), 40)!!
        assertEquals("light" to "turn_on", lamp.domain to lamp.service)
        assertEquals("""{"entity_id":"light.a","brightness_pct":40}""", lamp.body())
        assertEquals("turn_off", levelCall(dim("a", true), 0)!!.service)
        assertEquals("""{"entity_id":"fan.a","percentage":66}""", levelCall(Entity("fan.a", "on", "A"), 66)!!.body())
        assertEquals("turn_off", levelCall(Entity("fan.a", "on", "A"), 0)!!.service)
        assertEquals("""{"entity_id":"cover.a","position":0}""", levelCall(Entity("cover.a", "open", "A"), -5)!!.body())
        assertEquals("""{"entity_id":"cover.a","position":100}""", levelCall(Entity("cover.a", "open", "A"), 140)!!.body())
        assertNull(levelCall(Entity("switch.a", "on", "A"), 50))
    }

    @Test fun `temperature steps by the device's own step and stays inside its limits`() {
        val device = climate("a", "cool", target = 24.0)
        assertEquals(23.0, steppedTemperature(device, warmer = false))
        assertEquals(25.0, steppedTemperature(device, warmer = true))
        assertEquals(24.5, steppedTemperature(device.copy(temperatureStep = 0.5), warmer = true))
        assertNull("already at the lowest", steppedTemperature(device.copy(targetTemperature = 16.0), warmer = false))
        assertNull("already at the highest", steppedTemperature(device.copy(targetTemperature = 30.0), warmer = true))
        assertEquals(30.0, steppedTemperature(device.copy(targetTemperature = 29.5), warmer = true))
        assertNull(steppedTemperature(climate("a", "fan_only"), warmer = true))
        assertEquals(25.0, steppedTemperature(device.copy(temperatureStep = 0.0), warmer = true))
        assertEquals("""{"entity_id":"climate.a","temperature":23.0}""", temperatureCall(device, warmer = false)!!.body())
        assertEquals("A to 23", temperatureCall(device, warmer = false)!!.said)
    }

    // ---- guessing ----

    @Test fun `the guess of what the server will say`() {
        fun call(domain: String, service: String, vararg data: Pair<String, Any>) = ServiceCall(
            domain, service, "x.y",
            data.associate { (k, v) -> k to if (v is Number) JsonPrimitive(v) else JsonPrimitive(v.toString()) }, "",
        )
        assertEquals("on", predicted(light("a", false), call("light", "turn_on")).state)
        assertEquals(40, predicted(dim("a", false), call("light", "turn_on", "brightness_pct" to 40)).percent)
        assertEquals("off", predicted(light("a", true), call("light", "turn_off")).state)
        val fan = predicted(Entity("fan.a", "off", "A"), call("fan", "set_percentage", "percentage" to 66))
        assertEquals("on" to 66, fan.state to fan.percent)
        assertEquals("off", predicted(Entity("fan.a", "on", "A"), call("fan", "set_percentage", "percentage" to 0)).state)
        val blind = predicted(Entity("cover.a", "closed", "A", percent = 0), call("cover", "set_cover_position", "position" to 30))
        assertEquals("open" to 30, blind.state to blind.percent)
        assertEquals("closed" to 0, predicted(Entity("cover.a", "open", "A", percent = 70), call("cover", "close_cover")).let { it.state to it.percent })
        assertEquals("open" to 100, predicted(Entity("cover.a", "closed", "A", percent = 0), call("cover", "open_cover")).let { it.state to it.percent })
        assertEquals("locked", predicted(lock("a", "unlocked"), call("lock", "lock")).state)
        assertEquals("unlocked", predicted(lock("a", "locked"), call("lock", "unlock")).state)
        assertEquals(23.0, predicted(climate("a", "cool", target = 24.0), call("climate", "set_temperature", "temperature" to 23.0)).targetTemperature)
        assertEquals("off", predicted(climate("a", "cool"), call("climate", "turn_off")).state)
        assertEquals("paused", predicted(Entity("media_player.a", "playing", "A"), call("media_player", "media_pause")).state)
        assertEquals("playing", predicted(Entity("media_player.a", "paused", "A"), call("media_player", "media_play")).state)
        assertEquals("Night", predicted(houseMode("Home"), call("input_select", "select_option", "option" to "Night")).state)
    }

    @Test fun `nothing is guessed for what cannot be known`() {
        val scene = Entity("scene.x", "x", "X")
        assertSame(scene, predicted(scene, ServiceCall("scene", "turn_on", "scene.x", said = "")))
        val script = routine("x", "X")
        assertSame(script, predicted(script, ServiceCall("script", "turn_on", script.id, said = "")))
        val blind = Entity("cover.a", "open", "A")
        assertSame(blind, predicted(blind, ServiceCall("cover", "stop_cover", "cover.a", said = "")))
        val cool = climate("a", "off")
        assertSame("turning climate on: the mode it will pick is the server's to say", cool, predicted(cool, ServiceCall("climate", "turn_on", cool.id, said = "")))
        assertSame(blind, predicted(blind, ServiceCall("cover", "set_cover_position", "cover.a", said = "")))
    }
}
