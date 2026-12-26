package com.chuatzeyee.dusk.ha

/** A room with its entities in display order. */
data class Room(val id: String, val name: String, val entities: List<Entity>)

/** The home by room. [elsewhere] holds what belongs to no room. Rooms keep the server's order. */
data class House(val rooms: List<Room>, val elsewhere: List<Entity>)

/** Order within a room: what you switch first, what you read last. */
private val KIND_ORDER = listOf(
    "light", "switch", "fan", "climate", "humidifier", "cover", "lock", "media_player", "camera", "vacuum",
    "scene", "script", "input_boolean", "input_select", "binary_sensor", "sensor",
)

/** Domains that are never rows: places, people's phones, the weather, the machinery of the server itself. */
private val NEVER_LISTED = setOf(
    "zone", "person", "device_tracker", "sun", "weather", "automation", "update", "tts", "stt", "conversation",
    "persistent_notification", "event", "todo", "calendar", "image", "notify", "assist_satellite", "wake_word", "ai_task",
)
private val CONTROL_DOMAINS = setOf(
    "light", "switch", "fan", "climate", "humidifier", "cover", "lock", "media_player", "vacuum", "camera", "scene",
    "input_boolean",
)
private val SENSOR_CLASSES = setOf("temperature", "humidity", "pm25", "carbon_dioxide", "aqi", "power", "illuminance")
private val BINARY_CLASSES = setOf(
    "door", "window", "garage_door", "opening", "motion", "occupancy", "presence", "moisture", "smoke", "gas",
    "carbon_monoxide", "problem", "safety", "lock",
)

private fun kindRank(e: Entity): Int = KIND_ORDER.indexOf(e.domain).let { if (it < 0) KIND_ORDER.size else it }

internal val rowOrder: Comparator<Entity> = compareBy<Entity> { kindRank(it) }.thenBy { it.name.lowercase() }

/** Whether an entity can be a row at all. */
fun isListed(e: Entity): Boolean = e.domain !in NEVER_LISTED

/**
 * Whether an entity shows without being searched for: the things a person switches, and the readings a person
 * looks at. Everything else (signal strengths, settings of a device, counters) appears only when typed for.
 */
fun isEveryday(e: Entity): Boolean = when (e.domain) {
    in CONTROL_DOMAINS -> true
    "script" -> !isRoutine(e)
    "sensor" -> e.deviceClass in SENSOR_CLASSES
    "binary_sensor" -> e.deviceClass in BINARY_CLASSES
    else -> false
}

fun arrange(snapshot: Snapshot): House {
    val listed = snapshot.entities.filter(::isListed)
    val byId = listed.associateBy { it.id }
    val rooms = snapshot.areas.map { area ->
        Room(area.id, area.name, area.entityIds.distinct().mapNotNull { byId[it] }.sortedWith(rowOrder))
    }
    val placed = snapshot.areas.flatMap { it.entityIds }.toSet()
    return House(rooms, listed.filter { it.id !in placed }.sortedWith(rowOrder))
}

/** The soft text beside a room: what is on in it, or "Quiet". Empty rooms say so. */
fun roomSummary(room: Room): String {
    if (room.entities.none(::isEveryday)) return "Nothing here yet"
    val parts = mutableListOf<String>()
    val lights = lightsOn(room.entities).size
    if (lights > 0) parts += "${count(lights, "light")} on"
    val fans = room.entities.count { it.domain == "fan" && it.isOn }
    if (fans > 0) parts += if (fans == 1) "fan on" else "$fans fans on"
    if (room.entities.any { it.domain == "climate" && it.answering && it.state != "off" }) parts += "climate on"
    if (room.entities.any { it.domain == "media_player" && it.state == "playing" }) parts += "playing"
    if (parts.isEmpty()) return "Quiet"
    return parts.joinToString(", ").replaceFirstChar { it.uppercase() }
}

/** The headline of a room page: what is on in it. */
fun roomHeadline(room: Room): String {
    val lights = lightsOn(room.entities).size
    val others = onNow(room.entities).count { it.domain != "light" }
    return when {
        lights > 0 && others > 0 -> "${count(lights, "light")} and ${count(others, "thing")} on"
        lights > 0 -> "${count(lights, "light")} on"
        others > 0 -> "${count(others, "thing")} on"
        else -> "Quiet"
    }
}

/** How well [text] answers a typed [query]: 0 starts with it, 1 a word starts with it, 2 contains it, null no match. */
fun matchRank(query: String, text: String): Int? {
    val q = query.trim().lowercase()
    if (q.isEmpty()) return 0
    val t = text.lowercase()
    val words = q.split(' ').filter { it.isNotEmpty() }
    if (!words.all { it in t }) return null
    return when {
        t.startsWith(q) -> 0
        t.split(' ', ',', '.').any { it.startsWith(words[0]) } -> 1
        else -> 2
    }
}

/** Keeps the items that match, best first, otherwise in their given order. */
fun <T> search(query: String, items: List<T>, text: (T) -> String): List<T> =
    items.mapNotNull { item -> matchRank(query, text(item))?.let { it to item } }.sortedBy { it.first }.map { it.second }
