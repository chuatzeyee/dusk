package com.chuatzeyee.dusk.ha

/** One Home Assistant entity, reduced to what the screen reads. Everything here comes from the server. */
data class Entity(
    val id: String,
    val state: String,
    val name: String,
    val deviceClass: String? = null,
    val unit: String? = null,
    /** True for a group of other entities (it lists members), so counts do not count the same lamp twice. */
    val isGroup: Boolean = false,
    val targetTemperature: Double? = null,
    val currentTemperature: Double? = null,
    val temperatureStep: Double? = null,
    val minTemperature: Double? = null,
    val maxTemperature: Double? = null,
    /** Brightness, fan speed or cover position, 0 to 100, when the server gives one. */
    val percent: Int? = null,
    val options: List<String> = emptyList(),
    val mediaTitle: String? = null,
    val mediaArtist: String? = null,
    /** Home Assistant's own hint for the picture of this thing, such as `mdi:sofa`. */
    val icon: String? = null,
    /** A picture the server offers for it (album art), as a path on the server. Never an address elsewhere. */
    val picture: String? = null,
    /** A lamp whose brightness can be set. */
    val dimmable: Boolean = false,
    /** How far apart a fan's speeds are, in percent, when it has fixed speeds. */
    val percentStep: Double? = null,
) {
    val domain: String get() = id.substringBefore('.')
    val objectId: String get() = id.substringAfter('.')
    val answering: Boolean get() = state != STATE_UNAVAILABLE && state != STATE_UNKNOWN
    val isOn: Boolean get() = state == "on"
}

const val STATE_UNAVAILABLE = "unavailable"
const val STATE_UNKNOWN = "unknown"

/** A room as the server defines it. */
data class Area(val id: String, val name: String, val entityIds: List<String>)

/** The rooms answer: areas with their entities, and the entities carrying the "important" label. */
data class AreasPayload(val areas: List<Area>, val important: Set<String> = emptySet())

/** One consistent picture of the home. [areasNote] says why rooms are missing, when they are. */
data class Snapshot(
    val entities: List<Entity>,
    val areas: List<Area> = emptyList(),
    val important: Set<String> = emptySet(),
    val areasNote: String? = null,
) {
    private val byId: Map<String, Entity> by lazy { entities.associateBy { it.id } }
    fun entity(id: String): Entity? = byId[id]
}
