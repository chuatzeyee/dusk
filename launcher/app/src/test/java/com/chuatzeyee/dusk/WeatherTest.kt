package com.chuatzeyee.dusk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherTest {
    // A real answer from the service, saved once, so the parser is checked against what it actually sends.
    private val sample = javaClass.getResource("/forecast.json")!!.readText()

    @Test fun realAnswerParses() {
        val f = parseForecast(sample, """{"current":{"pm2_5":14.2}}""").getOrThrow()
        assertTrue(f.temp in -60.0..60.0)
        assertEquals(7, f.hours.size)
        assertEquals(6, f.days.size)
        assertTrue(f.hours.all { it.time.matches(Regex("\\d\\d:\\d\\d")) && it.rain in 0..100 })
        assertTrue(f.days.all { it.max >= it.min })
        assertEquals(14.2, f.pm25!!, 0.001)
    }
    @Test fun missingAirIsFine() = assertEquals(null, parseForecast(sample, "not json").getOrThrow().pm25)
    @Test fun rubbishFails() {
        assertTrue(parseForecast("").isFailure)
        assertTrue(parseForecast("<html>").isFailure)
        assertTrue(parseForecast("""{"current":{"weather_code":3}}""").isFailure)     // no temperature
    }
    @Test fun shortListsAreKept() {
        val f = parseForecast("""{"current":{"temperature_2m":30.4,"weather_code":95,"is_day":1},"hourly":{"time":["2026-01-01T10:00"],"temperature_2m":[30]}}""").getOrThrow()
        assertEquals(30.4, f.temp, 0.001)
        assertTrue(f.hours.isEmpty() && f.days.isEmpty())                                // an hour without its code is dropped
    }
    @Test fun wordsAndIcons() {
        assertEquals("Thundery showers", skyWords(95))
        assertEquals("storm", skyIcon(96))
        assertEquals("moon", skyIcon(0, isDay = false))
        assertEquals("rain", skyIcon(81))
        assertEquals("Weather", skyWords(1234))
        assertEquals("Air quality normal", airWords(20.0))
    }
    @Test fun degreesRound() {
        assertEquals("31\u00B0", degrees(30.6, false))
        assertEquals("87\u00B0", degrees(30.6, true))
    }
    @Test fun places() {
        val found = parsePlaces("""{"results":[{"name":"Singapore","latitude":1.29,"longitude":103.85,"country":"Singapore"},{"name":"Springfield","admin1":"Illinois","country":"United States","latitude":39.8,"longitude":-89.6},{"name":"Broken"}]}""")
        assertEquals(listOf("Singapore", "Springfield"), found.map { it.name })
        assertEquals("Illinois, United States", found[1].detail)
        assertTrue(parsePlaces("nope").isEmpty() && parsePlaces("{}").isEmpty())
    }
    @Test fun placeFromTimeZone() {
        assertEquals("Singapore", placeGuess("Asia/Singapore"))
        assertEquals("New York", placeGuess("America/New_York"))
        assertEquals("UTC", placeGuess("UTC"))
    }
}
