package com.chuatzeyee.dusk.ha

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlin.math.roundToInt

/** How a tile is coloured: nothing, warm (a lamp that is lit), calm (on, open, playing), or wanting attention. */
enum class Tone { OFF, WARM, CALM, ALERT }

/** How much of the width a tile takes: a third (a figure), a half (most things), or all of it (a card). */
enum class Span { THIRD, HALF, FULL }

enum class TileKind { LIGHT, SWITCH, FAN, COVER, LOCK, CLIMATE, MEDIA, SENSOR, CAMERA, ACTION, OTHER }

/**
 * One entity as a tile: its picture, its name, its state in words and as a shape.
 *
 * @param bar how full the bar along the bottom is, 0 to 1 (brightness, fan speed, how open a blind is), or null for none
 * @param steps how many speed steps a fan has, and [stepsOn] how many of them are lit
 * @param slides whether dragging along the tile sets [bar]
 * @param figure the large number of a sensor or a climate card, with its [unit]
 */
data class Tile(
    val entityId: String,
    val kind: TileKind,
    val icon: Icon,
    val name: String,
    val label: String,
    val tone: Tone,
    val span: Span,
    val group: String,
    val bar: Float? = null,
    val steps: Int = 0,
    val stepsOn: Int = 0,
    val slides: Boolean = false,
    val figure: String? = null,
    val unit: String = "",
    val picture: String? = null,
    val answering: Boolean = true,
)

private const val DEFAULT_FAN_STEPS = 3
private const val MAX_FAN_STEPS = 6

private fun fraction(percent: Int?): Float? = percent?.let { it.coerceIn(0, 100) / 100f }

/** How many speeds a fan has: from its step when the server says, else three. */
internal fun fanSteps(e: Entity): Int = e.percentStep?.let { (100.0 / it).roundToInt().coerceIn(1, MAX_FAN_STEPS) } ?: DEFAULT_FAN_STEPS

/** How many of [steps] are lit at [percent]: the nearest step, and any speed above zero lights at least one. */
internal fun stepsLit(percent: Int?, steps: Int): Int {
    val p = percent?.coerceIn(0, 100) ?: return 0
    return if (p == 0) 0 else (p * steps / 100.0).roundToInt().coerceIn(1, steps)
}

/** The tile for an entity. [name] is what to call it here (a room drops its own name from the front). */
fun tileOf(e: Entity, name: String = e.name): Tile {
    val base = Tile(e.id, TileKind.OTHER, iconOf(e), name, stateText(e), Tone.OFF, Span.HALF, "More", answering = e.state != STATE_UNAVAILABLE)
    if (!base.answering) return base.copy(kind = kindOf(e), span = if (e.domain == "sensor" || e.domain == "binary_sensor") Span.THIRD else Span.HALF, group = groupOf(e))
    return when (e.domain) {
        "light" -> base.copy(
            kind = TileKind.LIGHT, tone = if (e.isOn) Tone.WARM else Tone.OFF, group = "Lights",
            bar = if (e.dimmable) (if (e.isOn) fraction(e.percent) ?: 1f else 0f) else null, slides = e.dimmable,
        )
        "fan" -> fanSteps(e).let { steps ->
            base.copy(
                kind = TileKind.FAN, tone = if (e.isOn) Tone.CALM else Tone.OFF, group = "Air",
                steps = if (e.percent != null || e.percentStep != null) steps else 0,
                stepsOn = if (e.isOn) stepsLit(e.percent, steps) else 0, slides = e.percent != null || e.percentStep != null,
            )
        }
        "switch", "input_boolean", "humidifier" ->
            base.copy(kind = TileKind.SWITCH, tone = if (e.isOn) Tone.CALM else Tone.OFF, group = if (e.domain == "humidifier") "Air" else "Plugs and switches")
        "cover" -> base.copy(
            kind = TileKind.COVER, span = Span.FULL, group = "Doors and blinds", tone = if (e.state == "closed") Tone.OFF else Tone.CALM,
            bar = fraction(e.percent) ?: if (e.state == "closed") 0f else 1f, slides = e.percent != null,
        )
        "lock" -> base.copy(kind = TileKind.LOCK, group = "Doors and blinds", tone = if (e.state == "locked" || e.state == "locking") Tone.OFF else Tone.ALERT)
        "climate" -> base.copy(
            kind = TileKind.CLIMATE, span = Span.FULL, group = "Air", tone = if (e.state == "off") Tone.OFF else Tone.CALM,
            figure = (e.targetTemperature?.takeIf { e.state != "off" } ?: e.currentTemperature)?.let(::figure), unit = "°",
        )
        "media_player" -> {
            val live = e.state == "playing" || e.state == "paused"
            base.copy(
                kind = TileKind.MEDIA, span = if (live) Span.FULL else Span.HALF, group = "Media", tone = if (e.state == "playing") Tone.CALM else Tone.OFF,
                label = if (live) listOfNotNull(e.mediaTitle, e.mediaArtist).joinToString(", ").ifEmpty { stateText(e) } else stateText(e),
                picture = e.picture.takeIf { live },
            )
        }
        "camera" -> base.copy(kind = TileKind.CAMERA, span = Span.FULL, group = "Cameras", picture = "/api/camera_proxy/${e.id}")
        "sensor" -> {
            val number = e.state.toDoubleOrNull()
            base.copy(
                kind = TileKind.SENSOR, span = Span.THIRD, group = "Readings",
                figure = number?.let(::glance) ?: plain(e.state), unit = if (number == null) "" else shortUnit(e.unit),
                tone = if (e.deviceClass == "battery" && number != null && number < LOW_BATTERY_TILE) Tone.ALERT else Tone.OFF,
            )
        }
        "binary_sensor" -> base.copy(
            kind = TileKind.SENSOR, span = Span.THIRD, group = "Readings", figure = stateText(e),
            tone = when {
                e.isOn && e.deviceClass in ALARM_CLASSES -> Tone.ALERT
                e.isOn -> Tone.CALM
                else -> Tone.OFF
            },
        )
        "scene", "script", "button", "input_button" -> base.copy(kind = TileKind.ACTION, tone = if (e.domain == "script" && e.isOn) Tone.CALM else Tone.OFF, group = "More")
        "vacuum" -> base.copy(tone = if (e.state == "cleaning") Tone.CALM else if (e.state == "error") Tone.ALERT else Tone.OFF)
        else -> base
    }
}

private const val LOW_BATTERY_TILE = 20.0

private fun kindOf(e: Entity): TileKind = when (e.domain) {
    "light" -> TileKind.LIGHT; "fan" -> TileKind.FAN; "lock" -> TileKind.LOCK; "cover" -> TileKind.COVER; "climate" -> TileKind.CLIMATE
    "media_player" -> TileKind.MEDIA; "camera" -> TileKind.CAMERA; "sensor", "binary_sensor" -> TileKind.SENSOR
    "switch", "input_boolean", "humidifier" -> TileKind.SWITCH
    else -> TileKind.OTHER
}

private fun groupOf(e: Entity): String = when (e.domain) {
    "light" -> "Lights"; "fan", "climate", "humidifier" -> "Air"; "lock", "cover" -> "Doors and blinds"; "media_player" -> "Media"
    "camera" -> "Cameras"; "sensor", "binary_sensor" -> "Readings"; "switch", "input_boolean" -> "Plugs and switches"
    else -> "More"
}

/** A number for a glance: whole from ten up, one decimal below, so a large figure stays short. */
internal fun glance(value: Double): String = if (kotlin.math.abs(value) >= 10) value.roundToInt().toString() else figure(value)

/** A unit small enough to sit beside a large figure: "%", "°", "W". */
internal fun shortUnit(unit: String?): String = when (unit) {
    null -> ""
    "°C", "°F" -> "°"
    else -> unit
}

// ---- setting a level, and guessing what the server will say ----

/** A dragged position along a tile (0 at the left, 1 at the right) as a percent, snapped to [step]. */
fun dragToPercent(fraction: Float, step: Int = 1): Int {
    val raw = (fraction.coerceIn(0f, 1f) * 100).roundToInt()
    val size = step.coerceIn(1, 100)
    return ((raw + size / 2) / size * size).coerceIn(0, 100)
}

/** The step a dragged level snaps to: a fan's own speeds, five percent for a lamp or a blind. */
fun levelStep(e: Entity): Int = when (e.domain) {
    "fan" -> (100.0 / fanSteps(e)).roundToInt().coerceAtLeast(1)
    else -> 5
}

/**
 * The call that sets a lamp's brightness, a fan's speed or a blind's position to [percent]. Zero switches a lamp or
 * a fan off. Null for anything that has no level.
 */
fun levelCall(e: Entity, percent: Int): ServiceCall? {
    val p = percent.coerceIn(0, 100)
    return when (e.domain) {
        "light" ->
            if (p == 0) ServiceCall("light", "turn_off", e.id, said = "Turning off ${e.name}")
            else ServiceCall("light", "turn_on", e.id, mapOf("brightness_pct" to JsonPrimitive(p)), "${e.name} to $p percent")
        "fan" ->
            if (p == 0) ServiceCall("fan", "turn_off", e.id, said = "Turning off ${e.name}")
            else ServiceCall("fan", "set_percentage", e.id, mapOf("percentage" to JsonPrimitive(p)), "${e.name} to $p percent")
        "cover" -> ServiceCall("cover", "set_cover_position", e.id, mapOf("position" to JsonPrimitive(p)), "${e.name} to $p percent open")
        else -> null
    }
}

/** The temperature one step cooler or warmer, kept inside the device's own limits. Null when it has no target. */
fun steppedTemperature(e: Entity, warmer: Boolean): Double? {
    val target = e.targetTemperature ?: return null
    val step = e.temperatureStep?.takeIf { it > 0 } ?: 1.0
    val next = (if (warmer) target + step else target - step).coerceIn(e.minTemperature ?: Double.NEGATIVE_INFINITY, e.maxTemperature ?: Double.POSITIVE_INFINITY)
    return next.takeIf { it != target }
}

fun temperatureCall(e: Entity, warmer: Boolean): ServiceCall? = steppedTemperature(e, warmer)?.let { next ->
    ServiceCall("climate", "set_temperature", e.id, mapOf("temperature" to JsonPrimitive(next)), "${e.name} to ${figure(next)}")
}

/**
 * What an entity will most likely look like once the server has done [call], so the tile can change at once.
 * The same entity comes back when there is nothing to guess (a scene, a script, an unknown service).
 */
fun predicted(e: Entity, call: ServiceCall): Entity {
    fun number(key: String): Double? = (call.data[key] as? JsonPrimitive)?.doubleOrNull
    return when (call.service) {
        "turn_on" -> when (e.domain) {
            "light", "switch", "fan", "input_boolean", "humidifier" -> e.copy(state = "on", percent = number("brightness_pct")?.roundToInt() ?: e.percent)
            "media_player" -> e.copy(state = "on")
            else -> e
        }
        "turn_off" -> if (e.domain in setOf("light", "switch", "fan", "input_boolean", "humidifier", "climate", "media_player")) e.copy(state = "off") else e
        "set_percentage" -> number("percentage")?.roundToInt()?.let { e.copy(state = if (it > 0) "on" else "off", percent = it) } ?: e
        "set_cover_position" -> number("position")?.roundToInt()?.let { e.copy(state = if (it > 0) "open" else "closed", percent = it) } ?: e
        "open_cover" -> e.copy(state = "open", percent = e.percent?.let { 100 })
        "close_cover" -> e.copy(state = "closed", percent = e.percent?.let { 0 })
        "lock" -> e.copy(state = "locked")
        "unlock" -> e.copy(state = "unlocked")
        "set_temperature" -> number("temperature")?.let { e.copy(targetTemperature = it) } ?: e
        "media_pause" -> e.copy(state = "paused")
        "media_play" -> e.copy(state = "playing")
        "select_option" -> (call.data["option"] as? JsonPrimitive)?.content?.let { e.copy(state = it) } ?: e
        else -> e
    }
}
