package com.chuatzeyee.dusk.ha

import com.chuatzeyee.dusk.kit.HomeLine
import kotlin.math.roundToInt

/** "What is my home doing", worked out from one [Snapshot]. All pure, all from what the server has. */

private const val LOW_BATTERY = 20.0
private val DOOR_CLASSES = setOf("door", "garage_door", "window")

/** Who is home. [known] is false when the server has no people set up. */
data class Presence(val known: Boolean, val home: List<String>, val people: Int) {
    val nobodyHome: Boolean get() = known && home.isEmpty()
}

fun presenceOf(entities: List<Entity>): Presence {
    val people = entities.filter { it.domain == "person" && it.answering }
    return Presence(people.isNotEmpty(), people.filter { it.state == "home" }.map { firstName(it.name) }, people.size)
}

/** Lamps that are on, counting single lamps only so a group never counts its members twice. */
fun lightsOn(entities: List<Entity>): List<Entity> = entities.filter { it.domain == "light" && it.isOn && !it.isGroup }

private fun climateRunning(entities: List<Entity>) = entities.filter { it.domain == "climate" && it.answering && it.state != "off" }
private fun locks(entities: List<Entity>) = entities.filter { it.domain == "lock" && it.answering }
private fun unlocked(entities: List<Entity>) = locks(entities).filter { it.state != "locked" && it.state != "locking" }

/** An unlocked door needs someone when the house is in Away or Night, or when nobody is home, or when we cannot tell. */
internal fun doorsNeedCare(presence: Presence, mode: HouseMode?): Boolean = when {
    mode != null && mode.guarded -> true
    presence.known -> presence.nobodyHome
    else -> mode == null
}

/** The big line: who is home, or how the house is when the server knows no people. */
fun headline(snapshot: Snapshot): String {
    val presence = presenceOf(snapshot.entities)
    if (presence.known) {
        val home = presence.home
        return when {
            home.isEmpty() -> "Nobody is home"
            home.size == 1 -> "${home[0]} is home"
            home.size == 2 -> "${home[0]} and ${home[1]} are home"
            home.size == presence.people -> "Everyone is home"
            else -> "${home.size} people are home"
        }
    }
    val lights = lightsOn(snapshot.entities).size
    return when {
        attention(snapshot).any { it.urgent } -> "Home needs you"
        lights > 0 -> "${count(lights, "light")} on"
        onNow(snapshot.entities).isNotEmpty() -> "Home is awake"
        else -> "All quiet"
    }
}

/** The sentence under the headline: lights, climate, doors, the robot. Empty when the server has none of them. */
fun sentence(snapshot: Snapshot): String {
    val all = snapshot.entities
    val parts = mutableListOf<String>()
    val lamps = all.filter { it.domain == "light" && !it.isGroup }
    val lit = lightsOn(all).size
    if (lamps.isNotEmpty()) {
        parts += when (lit) { 0 -> "All lights are off."; 1 -> "1 light is on."; else -> "$lit lights are on." }
    }
    val running = climateRunning(all)
    when {
        running.size == 1 -> parts += climateSentence(running[0])
        running.size > 1 -> parts += "${running.size} climate devices are on."
    }
    val doors = locks(all)
    val open = unlocked(all)
    when {
        doors.isEmpty() -> Unit
        doors.size == 1 -> parts += if (open.isEmpty()) "The door is locked." else "The door is unlocked."
        open.isEmpty() -> parts += "All ${doors.size} doors are locked."
        else -> parts += "${open.size} of ${doors.size} doors are unlocked."
    }
    if (all.any { it.domain == "vacuum" && it.state == "cleaning" }) parts += "The robot is cleaning."
    return parts.joinToString(" ")
}

private fun climateSentence(e: Entity): String {
    val target = e.targetTemperature?.let(::figure)
    return when (e.state) {
        "cool" -> if (target != null) "The aircon is cooling to $target." else "The aircon is on."
        "heat" -> if (target != null) "The heating is set to $target." else "The heating is on."
        "dry" -> "The aircon is drying the air."
        else -> if (target != null) "The climate is kept at $target." else "The climate control is on."
    }
}

/** Something that needs a person. [urgent] earns the accent dot. */
data class Attention(val entityId: String, val text: String, val urgent: Boolean)

/**
 * Only things that need doing, nothing at rest (the DonkeyHome rule): a door unlocked while the house is guarded,
 * an alarm sensor that is on, a door open with nobody home, an important device that stopped answering, a low battery.
 */
fun attention(snapshot: Snapshot): List<Attention> {
    val all = snapshot.entities
    val presence = presenceOf(all)
    val mode = detectDonkeyHome(all).mode
    val out = mutableListOf<Attention>()
    locks(all).filter { it.state == "jammed" }.forEach { out += Attention(it.id, "${it.name} is jammed", true) }
    if (doorsNeedCare(presence, mode)) {
        unlocked(all).filter { it.state != "jammed" }.forEach { out += Attention(it.id, "${it.name} is unlocked", true) }
    }
    all.filter { it.domain == "binary_sensor" && it.isOn && it.deviceClass in ALARM_CLASSES }.forEach {
        out += Attention(it.id, alarmText(it), true)
    }
    if (presence.nobodyHome || mode?.current.equals("Away", ignoreCase = true)) {
        all.filter { it.domain == "binary_sensor" && it.isOn && it.deviceClass in DOOR_CLASSES }.forEach {
            out += Attention(it.id, "${it.name} is open", true)
        }
    }
    all.filter { it.id in snapshot.important && it.state == STATE_UNAVAILABLE }.forEach {
        out += Attention(it.id, "${it.name} is not answering", false)
    }
    all.filter { it.domain == "sensor" && it.deviceClass == "battery" }.forEach { e ->
        val level = e.state.toDoubleOrNull()
        if (level != null && level < LOW_BATTERY) out += Attention(e.id, "${e.name} is at ${figure(level)} percent", false)
    }
    return out
}

private fun alarmText(e: Entity): String = when (e.deviceClass) {
    "moisture" -> "Water at ${e.name}"
    "smoke" -> "Smoke at ${e.name}"
    "gas" -> "Gas at ${e.name}"
    "carbon_monoxide" -> "Carbon monoxide at ${e.name}"
    else -> "Check ${e.name}"
}

private val ON_ORDER = listOf("climate", "media_player", "light", "fan", "switch", "humidifier", "vacuum", "cover")

/** Whether an entity is doing something right now, the kind of thing a person switches off before leaving. */
fun isActive(e: Entity): Boolean = when (e.domain) {
    "light" -> e.isOn && !e.isGroup
    "fan", "switch", "humidifier" -> e.isOn
    "climate" -> e.answering && e.state != "off"
    "media_player" -> e.state == "playing"
    "vacuum" -> e.state == "cleaning"
    else -> false
}

/** Everything active, the costly things first. */
fun onNow(entities: List<Entity>): List<Entity> =
    entities.filter(::isActive).sortedWith(compareBy<Entity> { ON_ORDER.indexOf(it.domain) }.thenBy { it.name.lowercase() })

/** A mono figure for the bottom margin. */
data class Figure(val label: String, val value: String)

/** Lights on, the temperature indoors, people home: each only when the server has it. */
fun figures(snapshot: Snapshot): List<Figure> {
    val all = snapshot.entities
    val out = mutableListOf<Figure>()
    if (all.any { it.domain == "light" && !it.isGroup }) out += Figure("Lights", lightsOn(all).size.toString())
    indoorTemperature(snapshot)?.let { out += Figure("Indoors", "${it.roundToInt()}°") }
    val presence = presenceOf(all)
    if (presence.known) out += Figure("Home", presence.home.size.toString())
    val notAnswering = all.count { it.state == STATE_UNAVAILABLE && it.id in snapshot.important }
    if (notAnswering > 0) out += Figure("Silent", notAnswering.toString())
    return out
}

/** What the climate devices measure, or else the middle reading of the thermometers that sit in a room. */
internal fun indoorTemperature(snapshot: Snapshot): Double? {
    val fromClimate = snapshot.entities.filter { it.domain == "climate" && it.answering }.mapNotNull { it.currentTemperature }
    if (fromClimate.isNotEmpty()) return fromClimate.average()
    val inRooms = snapshot.areas.flatMap { it.entityIds }.toSet()
    val readings = snapshot.entities
        .filter { it.domain == "sensor" && it.deviceClass == "temperature" && it.id in inRooms }
        .mapNotNull { it.state.toDoubleOrNull() }
        .sorted()
    return if (readings.isEmpty()) null else readings[readings.size / 2]
}

/**
 * The one line for the launcher's home screen. A door that is not locked always comes first; other urgent things next;
 * otherwise a calm summary such as "Home, 3 lights on".
 */
fun homeLine(snapshot: Snapshot): HomeLine {
    val all = snapshot.entities
    val presence = presenceOf(all)
    val needs = attention(snapshot).filter { it.urgent }
    val door = unlocked(all).firstOrNull()
    if (door != null) {
        val word = if (door.state == "jammed") "jammed" else "unlocked"
        return HomeLine("${door.name} $word", urgent = needs.any { it.entityId == door.id })
    }
    needs.firstOrNull()?.let { first ->
        val more = needs.size - 1
        return HomeLine(if (more > 0) "${first.text}, and $more more" else first.text, urgent = true)
    }
    val parts = mutableListOf<String>()
    val lights = lightsOn(all).size
    if (lights > 0) parts += "${count(lights, "light")} on"
    val running = climateRunning(all)
    if (running.isNotEmpty()) parts += if (running.all { it.state == "heat" }) "heating on" else "aircon on"
    val lead = if (presence.nobodyHome) "Nobody home" else "Home"
    return HomeLine(if (parts.isEmpty()) "$lead, all quiet" else "$lead, ${parts.joinToString(", ")}")
}
