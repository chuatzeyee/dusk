package com.chuatzeyee.dusk.ha

import kotlin.math.abs
import kotlin.math.roundToInt

/** Plain words for states. Brand writing rules apply: sentence case, no dashes, no middle dots. */

private val OPENING_CLASSES = setOf("door", "window", "garage_door", "opening")
private val PRESENCE_CLASSES = setOf("motion", "occupancy", "presence", "moving", "sound", "vibration")
internal val ALARM_CLASSES = setOf("problem", "moisture", "smoke", "gas", "carbon_monoxide", "safety", "tamper")

private val CLIMATE_WORDS = mapOf(
    "cool" to "Cooling", "heat" to "Heating", "heat_cool" to "Keeping", "auto" to "Keeping", "dry" to "Drying", "fan_only" to "Fan only",
)
private val VACUUM_WORDS = mapOf(
    "cleaning" to "Cleaning", "docked" to "On its dock", "returning" to "Going home", "paused" to "Paused",
    "idle" to "Resting", "error" to "Needs help",
)
private val LOCK_WORDS = mapOf(
    "locked" to "Locked", "unlocked" to "Unlocked", "open" to "Open", "opening" to "Opening", "jammed" to "Jammed",
    "locking" to "Locking", "unlocking" to "Unlocking",
)
private val MEDIA_WORDS = mapOf(
    "playing" to "Playing", "paused" to "Paused", "idle" to "Idle", "off" to "Off", "on" to "On",
    "standby" to "Standby", "buffering" to "Loading",
)

/** A number the way a person writes it: 24 rather than 24.0, one decimal at most. */
fun figure(value: Double): String {
    val rounded = (value * 10).roundToInt() / 10.0
    return if (abs(rounded - rounded.roundToInt()) < 0.05) rounded.roundToInt().toString() else rounded.toString()
}

/** `some_state` reads as "Some state". */
internal fun plain(state: String): String = state.replace('_', ' ').trim().replaceFirstChar { it.uppercase() }

private fun withPercent(word: String, percent: Int?) = if (percent == null) word else "$word, $percent percent"

/** The soft text on the right of a row. */
fun stateText(e: Entity): String {
    if (e.state == STATE_UNAVAILABLE) return "Not answering"
    if (e.state == STATE_UNKNOWN && e.domain !in setOf("scene", "script", "button", "input_button")) return "Not known"
    return when (e.domain) {
        "light", "fan" -> if (e.isOn) withPercent("On", e.percent) else "Off"
        "switch", "input_boolean", "humidifier", "siren", "automation" -> if (e.isOn) "On" else "Off"
        "climate" -> climateText(e)
        "cover", "valve" -> if (e.state == "open") withPercent("Open", e.percent?.takeIf { it in 1..99 }) else plain(e.state)
        "lock" -> LOCK_WORDS[e.state] ?: plain(e.state)
        "media_player" -> if (e.state == "playing" && e.mediaTitle != null) e.mediaTitle else MEDIA_WORDS[e.state] ?: plain(e.state)
        "vacuum" -> VACUUM_WORDS[e.state] ?: plain(e.state)
        "scene" -> "Set"
        "script" -> if (e.isOn) "Running" else "Run"
        "button", "input_button" -> "Press"
        "person", "device_tracker" -> when (e.state) { "home" -> "Home"; "not_home" -> "Away"; else -> plain(e.state) }
        "binary_sensor" -> binaryText(e)
        "sensor" -> sensorText(e)
        "camera" -> plain(e.state)
        else -> plain(e.state)
    }
}

private fun climateText(e: Entity): String {
    if (e.state == "off") return e.currentTemperature?.let { "Off, ${figure(it)} now" } ?: "Off"
    val word = CLIMATE_WORDS[e.state] ?: plain(e.state)
    val target = e.targetTemperature ?: return word
    return if (e.state == "fan_only") word else "$word to ${figure(target)}"
}

private fun binaryText(e: Entity): String {
    val on = e.isOn
    return when (e.deviceClass) {
        in OPENING_CLASSES -> if (on) "Open" else "Closed"
        in PRESENCE_CLASSES -> if (on) "Detected" else "Clear"
        "moisture" -> if (on) "Wet" else "Dry"
        "smoke", "gas", "carbon_monoxide", "problem", "safety", "tamper" -> if (on) "Needs a look" else "Fine"
        "battery" -> if (on) "Low" else "Fine"
        "connectivity" -> if (on) "Connected" else "Offline"
        "lock" -> if (on) "Unlocked" else "Locked"
        "plug", "power" -> if (on) "On" else "Off"
        else -> if (on) "On" else "Off"
    }
}

private fun sensorText(e: Entity): String {
    val number = e.state.toDoubleOrNull() ?: return plain(e.state)
    val value = figure(number)
    return when (val unit = e.unit) {
        null, "" -> value
        "%" -> "$value percent"
        "°C", "°F", "°" -> "$value$unit"
        else -> "$value $unit"
    }
}

/** "1 light", "3 lights". */
internal fun count(n: Int, one: String, many: String = one + "s"): String = "$n ${if (n == 1) one else many}"

/** The first word of a name, for headlines that greet people. */
internal fun firstName(name: String): String = name.trim().substringBefore(' ').ifEmpty { name }
