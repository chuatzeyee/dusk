package com.chuatzeyee.dusk.ha

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlin.math.roundToInt

internal val HaJson = Json { ignoreUnknownKeys = true }

private const val BRIGHTNESS_MAX = 255.0

/** Parses text as JSON, or null when it is not JSON at all. */
internal fun parseJson(body: String): JsonElement? = try {
    HaJson.parseToJsonElement(body)
} catch (e: SerializationException) {
    null   // not JSON: every caller turns this into Problem.BAD_ANSWER or NOT_HOME_ASSISTANT
}

private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
private fun JsonObject.number(key: String): Double? = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.doubleOrNull
private fun JsonObject.texts(key: String): List<String> =
    (this[key] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }

/** The answer of `GET /api/`: Home Assistant says `{"message": "API running."}`. */
fun looksLikeHomeAssistant(body: String): Boolean = (parseJson(body) as? JsonObject)?.text("message") != null

/**
 * The answer of `GET /api/states`. An answer that is not a list is a [Problem.BAD_ANSWER]; single entries that are
 * malformed are left out so one odd entity never hides the rest of the home.
 */
fun parseStates(body: String): Outcome<List<Entity>> {
    val root = parseJson(body) as? JsonArray ?: return Outcome.Fail(Problem.BAD_ANSWER)
    return Outcome.Ok(root.mapNotNull { (it as? JsonObject)?.let(::parseEntity) })
}

private fun parseEntity(o: JsonObject): Entity? {
    val id = o.text("entity_id")?.takeIf { '.' in it && !it.startsWith('.') && !it.endsWith('.') } ?: return null
    val state = o.text("state") ?: return null
    val a = o["attributes"] as? JsonObject ?: JsonObject(emptyMap())
    val percent = a.number("brightness")?.let { (it / BRIGHTNESS_MAX * 100).roundToInt() }
        ?: a.number("percentage")?.roundToInt()
        ?: a.number("current_position")?.roundToInt()
    return Entity(
        id = id,
        state = state,
        name = a.text("friendly_name")?.trim()?.takeIf { it.isNotEmpty() } ?: nameFromId(id),
        deviceClass = a.text("device_class"),
        unit = a.text("unit_of_measurement"),
        isGroup = a["entity_id"] is JsonArray,
        targetTemperature = a.number("temperature"),
        currentTemperature = a.number("current_temperature"),
        temperatureStep = a.number("target_temp_step"),
        minTemperature = a.number("min_temp"),
        maxTemperature = a.number("max_temp"),
        percent = percent?.coerceIn(0, 100),
        options = a.texts("options"),
        mediaTitle = a.text("media_title")?.trim()?.takeIf { it.isNotEmpty() },
        mediaArtist = a.text("media_artist")?.trim()?.takeIf { it.isNotEmpty() },
        icon = a.text("icon")?.trim()?.takeIf { it.isNotEmpty() },
        // Only a path on the server itself: a full address would send the request, and the token, somewhere else.
        picture = a.text("entity_picture")?.takeIf { it.startsWith("/") && !it.startsWith("//") },
        dimmable = a["brightness"] != null || a.texts("supported_color_modes").any { it != "onoff" },
        percentStep = a.number("percentage_step")?.takeIf { it > 0 },
    )
}

/** `light.desk_lamp` reads as "Desk lamp" when the server gives no name. */
internal fun nameFromId(id: String): String =
    id.substringAfter('.').replace('_', ' ').trim().replaceFirstChar { it.uppercase() }.ifEmpty { id }

/**
 * The rendered [AREAS_TEMPLATE]: `{"areas": [{"id", "name", "entities": [...]}], "important": [...]}`.
 * Areas without an id are left out; a missing name falls back to the id.
 */
fun parseAreas(body: String): Outcome<AreasPayload> {
    val root = parseJson(body.trim()) as? JsonObject ?: return Outcome.Fail(Problem.BAD_ANSWER)
    val list = root["areas"] as? JsonArray ?: return Outcome.Fail(Problem.BAD_ANSWER)
    val areas = list.mapNotNull { item ->
        val o = item as? JsonObject ?: return@mapNotNull null
        val id = o.text("id")?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        Area(id, o.text("name")?.trim()?.takeIf { it.isNotEmpty() } ?: nameFromId(".$id"), o.texts("entities"))
    }
    return Outcome.Ok(AreasPayload(areas, root.texts("important").toSet()))
}

/**
 * Asks the server for its rooms through `POST /api/template`, so no room or entity id lives in this app.
 * Hidden entities are left out. The label "important" is the DonkeyHome way to mark devices worth a warning.
 */
const val AREAS_TEMPLATE: String =
    "{% set ns = namespace(a=[]) %}{% for id in areas() %}" +
        "{% set ns.a = ns.a + [{'id': id, 'name': area_name(id), " +
        "'entities': area_entities(id) | reject('is_hidden_entity') | list}] %}{% endfor %}" +
        "{{ {'areas': ns.a, 'important': label_entities('important') | list} | to_json }}"

/** The same question in words every Home Assistant with areas understands, for servers too old for labels. */
const val AREAS_TEMPLATE_BASIC: String =
    "{% set ns = namespace(a=[]) %}{% for id in areas() %}" +
        "{% set ns.a = ns.a + [{'id': id, 'name': area_name(id), 'entities': area_entities(id) | list}] %}{% endfor %}" +
        "{{ {'areas': ns.a} | to_json }}"
