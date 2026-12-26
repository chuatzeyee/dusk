package com.chuatzeyee.dusk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GlanceTest {
    private val nowcast = javaClass.getResource("/nowcast.json")!!.readText()   // a real answer, saved once

    @Test fun nearestAreaOfRealAnswer() {
        val n = parseNowcast(nowcast, 1.375, 103.839)!!
        assertEquals("Ang Mo Kio", n.area)
        assertTrue(n.until.matches(Regex("\\d\\d:\\d\\d")))
        assertTrue(n.text.isNotEmpty())
    }
    @Test fun wetWords() {
        assertTrue(Nowcast("x", "Thundery Showers", "").wet && Nowcast("x", "Light Rain", "").wet)
        assertFalse(Nowcast("x", "Cloudy", "").wet || Nowcast("x", "Fair (Night)", "").wet)
    }
    @Test fun nowcastRubbish() {
        assertEquals(null, parseNowcast("", 1.3, 103.8))
        assertEquals(null, parseNowcast("""{"data":{"area_metadata":[],"items":[]}}""", 1.3, 103.8))
    }
    @Test fun singaporeOnly() { assertTrue(inSingapore(1.29, 103.85)); assertFalse(inSingapore(51.5, -0.1)) }

    @Test fun buses() {
        val b = parseBuses("""{"services":[{"no":"151","next":{"duration_ms":420000}},{"no":"14","next":{"duration_ms":-5000}},{"no":"7","next":null},{"next":{"duration_ms":1}}]}""")
        assertEquals(listOf(Bus("14", 0), Bus("151", 7)), b)
        assertEquals("Bus 14 now, 151 in 7 min", busLine(b))
        assertEquals(null, busLine(emptyList()))
        assertTrue(parseBuses("nope").isEmpty())
    }
    @Test fun stopCodes() { assertTrue(validStop("18141")); assertFalse(validStop("1814") || validStop("18141&x=1") || validStop("abcde")) }

    @Test fun timers() {
        assertEquals(5, timerMinutes("5m"))
        assertEquals(25, timerMinutes(" 25 min "))
        assertEquals(120, timerMinutes("2 hours"))
        assertEquals(null, timerMinutes("0m"))
        assertEquals(null, timerMinutes("999 hours"))
        assertEquals(null, timerMinutes("5 minions"))
        assertEquals(null, timerMinutes("m"))
    }
    @Test fun alarms() {
        assertEquals(7 to 30, alarmTime("alarm 7:30"))
        assertEquals(7 to 30, alarmTime("Alarm 0730"))
        assertEquals(7 to 0, alarmTime("alarm 7"))
        assertEquals(null, alarmTime("alarm 25:00"))
        assertEquals(null, alarmTime("alarm 7:75"))
        assertEquals(null, alarmTime("alarming"))
    }
    @Test fun notes() {
        assertEquals("buy filters", noteFrom(". buy filters "))
        assertEquals(null, noteFrom("."))
        assertEquals(null, noteFrom("buy filters"))
        assertEquals(200, noteFrom("." + "x".repeat(500))!!.length)
    }
    @Test fun countdowns() {
        assertEquals("4:59", countdown(299_000, 0))
        assertEquals("1:02:03", countdown(3_723_000, 0))
        assertEquals("0:00", countdown(0, 5_000))
        assertEquals("0:01", countdown(1, 0))            // rounds up, so it never shows 0:00 while running
        assertEquals("2:10", hoursMinutes(130))
    }
}
