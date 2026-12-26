package com.chuatzeyee.dusk.ha

/**
 * DonkeyHome, found by its conventions rather than by anyone's entity ids:
 *  - routines are scripts whose id starts with `routine_` (Good Morning, Leaving Home, I'm Home, Good Night, Everything Off,
 *    and any the household added in the same style);
 *  - the house mode is the select `input_select.house_mode` (Home, Away, Night);
 *  - `input_boolean.auto_presence` switches automatic leave and arrive;
 *  - `zone.home` counts the people at home (that one is plain Home Assistant).
 * A server without any of these simply has no routines here, and the screen shows its scenes instead.
 */
data class Routine(val entityId: String, val name: String, val running: Boolean)

data class HouseMode(val entityId: String, val current: String, val options: List<String>) {
    /** Away and Night are the modes in which an unlocked door needs someone. */
    val guarded: Boolean get() = current.equals("Away", ignoreCase = true) || current.equals("Night", ignoreCase = true)
}

data class DonkeyHome(val routines: List<Routine>, val mode: HouseMode?, val autoPresence: Boolean?) {
    val present: Boolean get() = routines.isNotEmpty() || mode != null
}

const val ROUTINE_PREFIX = "routine_"
const val HOUSE_MODE_ID = "input_select.house_mode"
const val AUTO_PRESENCE_ID = "input_boolean.auto_presence"

fun isRoutine(e: Entity): Boolean = e.domain == "script" && e.objectId.startsWith(ROUTINE_PREFIX) && e.objectId.length > ROUTINE_PREFIX.length

/** The order of a day: morning, leaving, coming home, the household's own, night, everything off. */
private fun dayOrder(objectId: String): Int {
    val key = objectId.removePrefix(ROUTINE_PREFIX)
    return when {
        "morning" in key -> 0
        "leav" in key -> 1
        "arriv" in key || "welcome" in key || key.endsWith("home") -> 2
        "night" in key || "bed" in key -> 4
        key.endsWith("off") -> 5
        else -> 3
    }
}

fun detectDonkeyHome(entities: List<Entity>): DonkeyHome {
    val routines = entities.filter(::isRoutine)
        .sortedWith(compareBy<Entity> { dayOrder(it.objectId) }.thenBy { it.name.lowercase() })
        .map { Routine(it.id, it.name, it.isOn) }
    val mode = entities.firstOrNull { it.id == HOUSE_MODE_ID && it.answering }
        ?.let { HouseMode(it.id, it.state, it.options) }
    val auto = entities.firstOrNull { it.id == AUTO_PRESENCE_ID && it.answering }?.isOn
    return DonkeyHome(routines, mode, auto)
}
