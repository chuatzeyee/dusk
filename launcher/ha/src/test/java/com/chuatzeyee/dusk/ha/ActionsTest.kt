package com.chuatzeyee.dusk.ha

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ActionsTest {
    private fun act(e: Entity) = (tapOf(e) as Tap.Act).call
    private fun open(e: Entity) = tapOf(e) as Tap.Open
    private fun calls(tap: Tap.Open) = tap.controls.map { (it.choice as? Choice.Call)?.call?.service }

    @Test fun `lights, switches and fans toggle`() {
        assertEquals("turn_off", act(light("a", true)).service)
        assertEquals("turn_on", act(light("a", false)).service)
        assertEquals("switch", act(Entity("switch.plug", "off", "Plug")).domain)
        assertEquals("turn_off", act(Entity("fan.f", "on", "Fan")).service)
        assertEquals("""{"entity_id":"light.a"}""", act(light("a", true)).body())
    }

    @Test fun `scenes and scripts run, and say so`() {
        val scene = act(Entity("scene.movie", "2026-01-01T00:00:00+00:00", "Movie"))
        assertEquals("scene" to "turn_on", scene.domain to scene.service)
        val script = act(routine("good_night", "Good Night"))
        assertEquals("script" to "turn_on", script.domain to script.service)
        assertEquals("Good Night is running", script.said)
    }

    @Test fun `locking happens at once`() {
        assertEquals("lock", act(lock("front", "unlocked")).service)
    }

    @Test fun `unlocking asks first and Enter rests on keeping it locked`() {
        val tap = open(lock("front", "locked"))
        assertEquals(listOf("Yes, unlock", "Keep locked"), tap.controls.map { it.label })
        assertEquals(1, tap.start)
        assertEquals(Choice.Leave, tap.controls[tap.start].choice)
        assertEquals("unlock", calls(tap)[0])
    }

    @Test fun `a jammed lock offers both and rests on lock`() {
        val tap = open(lock("front", "jammed"))
        assertEquals(listOf("unlock", "lock"), calls(tap))
        assertEquals(1, tap.start)
    }

    @Test fun `climate steps the temperature within its limits and keeps the row open`() {
        val tap = open(climate("a", "cool", target = 24.0))
        assertEquals(listOf("Cooler", "Warmer", "Turn off"), tap.controls.map { it.label })
        val cooler = (tap.controls[0].choice as Choice.Call).call
        assertEquals("""{"entity_id":"climate.a","temperature":23.0}""", cooler.body())
        assertTrue(tap.controls[0].keepOpen)
        assertEquals("A to 23", cooler.said)

        assertEquals(listOf("Warmer", "Turn off"), open(climate("a", "cool", target = 16.0)).controls.map { it.label })
        assertEquals(listOf("Cooler", "Turn off"), open(climate("a", "heat", target = 30.0)).controls.map { it.label })
        assertEquals(listOf("Turn on"), open(climate("a", "off", target = 24.0)).controls.map { it.label })
        assertEquals(listOf("Turn off"), open(climate("a", "fan_only")).controls.map { it.label })
    }

    @Test fun `covers open, stop and close`() {
        val tap = open(Entity("cover.blind", "open", "Blind"))
        assertEquals(listOf("open_cover", "stop_cover", "close_cover"), calls(tap))
        assertEquals("an open blind rests on close", 2, tap.start)
        assertEquals(0, open(Entity("cover.blind", "closed", "Blind")).start)
    }

    @Test fun `media plays or pauses`() {
        assertEquals("media_pause", act(Entity("media_player.tv", "playing", "TV")).service)
        assertEquals("media_play", act(Entity("media_player.tv", "paused", "TV")).service)
        assertEquals("turn_on", act(Entity("media_player.tv", "off", "TV")).service)
        assertEquals("turn_off", act(Entity("media_player.tv", "idle", "TV")).service)
    }

    @Test fun `the house mode offers the other modes`() {
        val tap = open(houseMode("Home"))
        assertEquals(listOf("Away", "Night"), tap.controls.map { it.label })
        assertEquals("""{"entity_id":"input_select.house_mode","option":"Away"}""", (tap.controls[0].choice as Choice.Call).call.body())
    }

    @Test fun `sensors, cameras and anything not answering only report`() {
        assertEquals(Tap.ReadOnly, tapOf(sensor("t", "20", "temperature")))
        assertEquals(Tap.ReadOnly, tapOf(binary("d", true, "door")))
        assertEquals(Tap.ReadOnly, tapOf(Entity("camera.door", "idle", "Door")))
        assertEquals(Tap.ReadOnly, tapOf(Entity("light.a", STATE_UNAVAILABLE, "A")))
        assertEquals(Tap.ReadOnly, tapOf(Entity("lock.a", STATE_UNAVAILABLE, "A")))
        assertEquals(Tap.ReadOnly, tapOf(Entity("automation.x", "on", "X")))
    }
}
