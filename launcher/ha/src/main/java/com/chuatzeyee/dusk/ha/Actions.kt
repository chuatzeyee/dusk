package com.chuatzeyee.dusk.ha

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** One `POST /api/services/<domain>/<service>`. [said] is the calm line shown while it happens. */
data class ServiceCall(
    val domain: String,
    val service: String,
    val entityId: String,
    val data: Map<String, JsonElement> = emptyMap(),
    val said: String,
) {
    fun body(): String = JsonObject(mapOf("entity_id" to JsonPrimitive(entityId)) + data).toString()
}

/** What choosing a control does. */
sealed interface Choice {
    data class Call(val call: ServiceCall) : Choice
    data class Pin(val key: String) : Choice
    data class Unpin(val key: String) : Choice
    data class HideRoom(val roomId: String) : Choice
    data class ShowRoom(val roomId: String) : Choice
    data object Forget : Choice
    data object Retry : Choice
    data object Leave : Choice
}

/** A word under an opened row. [keepOpen] leaves the row open after acting, for stepping a temperature. */
data class Control(val label: String, val choice: Choice, val keepOpen: Boolean = false)

/** What tapping an entity's row does. */
sealed interface Tap {
    /** Acts at once: lights, switches, fans, scenes, scripts. */
    data class Act(val call: ServiceCall) : Tap
    /** Opens the row to show [controls]; [start] is the one Enter would choose, never a risky one. */
    data class Open(val controls: List<Control>, val start: Int = 0) : Tap
    /** Sensors and the like: nothing to switch. */
    data object ReadOnly : Tap
}

private const val DEFAULT_STEP = 1.0
private const val MAX_OPTIONS = 6
private val TOGGLES = setOf("light", "switch", "fan", "input_boolean", "humidifier")

private fun call(e: Entity, service: String, said: String, data: Map<String, JsonElement> = emptyMap(), domain: String = e.domain) =
    ServiceCall(domain, service, e.id, data, said)

fun tapOf(e: Entity): Tap {
    if (e.state == STATE_UNAVAILABLE) return Tap.ReadOnly
    return when (e.domain) {
        in TOGGLES ->
            if (e.isOn) Tap.Act(call(e, "turn_off", "Turning off ${e.name}")) else Tap.Act(call(e, "turn_on", "Turning on ${e.name}"))
        "scene" -> Tap.Act(call(e, "turn_on", "${e.name} is set"))
        "script" -> Tap.Act(call(e, "turn_on", "${e.name} is running"))
        "button", "input_button" -> Tap.Act(call(e, "press", "Pressed ${e.name}"))
        "lock" -> lockTap(e)
        "climate" -> Tap.Open(climateControls(e))
        "cover" -> Tap.Open(
            listOf(
                Control("Open", Choice.Call(call(e, "open_cover", "Opening ${e.name}"))),
                Control("Stop", Choice.Call(call(e, "stop_cover", "Stopping ${e.name}"))),
                Control("Close", Choice.Call(call(e, "close_cover", "Closing ${e.name}"))),
            ),
            start = if (e.state == "open") 2 else 0,
        )
        "media_player" -> Tap.Act(mediaCall(e))
        "vacuum" -> Tap.Open(
            listOf(
                if (e.state == "cleaning") Control("Pause", Choice.Call(call(e, "pause", "Pausing ${e.name}")))
                else Control("Start", Choice.Call(call(e, "start", "Starting ${e.name}"))),
                Control("Send home", Choice.Call(call(e, "return_to_base", "Sending ${e.name} home"))),
            ),
        )
        "input_select" -> selectTap(e)
        else -> Tap.ReadOnly
    }
}

/** Locking is safe and happens at once. Unlocking always asks first, and Enter rests on the safe answer. */
private fun lockTap(e: Entity): Tap {
    val lock = call(e, "lock", "Locking ${e.name}")
    val unlock = Control("Yes, unlock", Choice.Call(call(e, "unlock", "Unlocking ${e.name}")))
    return when (e.state) {
        "unlocked", "open" -> Tap.Act(lock)
        "locked" -> Tap.Open(listOf(unlock, Control("Keep locked", Choice.Leave)), start = 1)
        else -> Tap.Open(listOf(unlock, Control("Lock", Choice.Call(lock))), start = 1)
    }
}

private fun climateControls(e: Entity): List<Control> {
    if (e.state == "off") return listOf(Control("Turn on", Choice.Call(call(e, "turn_on", "Turning on ${e.name}"))))
    val off = Control("Turn off", Choice.Call(call(e, "turn_off", "Turning off ${e.name}")))
    val target = e.targetTemperature ?: return listOf(off)
    val step = e.temperatureStep?.takeIf { it > 0 } ?: DEFAULT_STEP
    fun to(value: Double): Control? {
        val bounded = value.coerceIn(e.minTemperature ?: value, e.maxTemperature ?: value)
        if (bounded == target) return null
        val label = if (bounded < target) "Cooler" else "Warmer"
        val set = call(e, "set_temperature", "${e.name} to ${figure(bounded)}", mapOf("temperature" to JsonPrimitive(bounded)))
        return Control(label, Choice.Call(set), keepOpen = true)
    }
    return listOfNotNull(to(target - step), to(target + step), off)
}

private fun mediaCall(e: Entity): ServiceCall = when (e.state) {
    "playing" -> call(e, "media_pause", "Pausing ${e.name}")
    "paused" -> call(e, "media_play", "Playing ${e.name}")
    "off", "standby" -> call(e, "turn_on", "Turning on ${e.name}")
    else -> call(e, "turn_off", "Turning off ${e.name}")
}

private fun selectTap(e: Entity): Tap {
    val others = e.options.filter { it != e.state }.take(MAX_OPTIONS)
    if (others.isEmpty()) return Tap.ReadOnly
    return Tap.Open(
        others.map { option ->
            Control(option, Choice.Call(call(e, "select_option", "${e.name} is now $option", mapOf("option" to JsonPrimitive(option)))))
        },
    )
}
