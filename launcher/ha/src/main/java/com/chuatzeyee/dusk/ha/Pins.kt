package com.chuatzeyee.dusk.ha

/** One pinned thing as a compact pill: its icon, its name, how it is filled, and a figure for climate. */
data class PinTile(val entityId: String, val icon: Icon, val name: String, val tone: Tone, val figure: String = "", val answering: Boolean = true)

/** What a tap on a pill does: the everyday action at once, or the full screen for anything that wants a question. */
sealed interface PinTap {
    data class Act(val call: ServiceCall) : PinTap
    data object Open : PinTap
}

/** A lamp that is on is warm, anything else that is on or running is calm, everything else is plain. */
fun pinTileOf(e: Entity): PinTile {
    val tile = tileOf(e)
    val tone = when {
        !tile.answering -> Tone.OFF
        e.domain == "light" && e.isOn -> Tone.WARM
        e.domain == "lock" -> Tone.OFF
        isActive(e) || (e.domain == "script" && e.isOn) || e.domain == "input_boolean" && e.isOn -> Tone.CALM
        else -> Tone.OFF
    }
    // Climate says its target temperature, and what the room is at while it is off, in place of a state word.
    val figure = if (e.domain == "climate") tile.figure?.let { "$it°" }.orEmpty() else ""
    return PinTile(e.id, tile.icon, e.name, tone, figure, tile.answering)
}

/**
 * The pills for the launcher's home: the user's pinned entities and routines in their own order, at most [max] of
 * them. A pin whose entity is no longer on the server is left out. Nothing at all without a picture of the home.
 */
fun pinTiles(snapshot: Snapshot?, prefs: HaPrefs, max: Int): List<PinTile> {
    if (snapshot == null || max <= 0) return emptyList()
    return prefs.pinned.asSequence().distinct().mapNotNull { snapshot.entity(it) }.map(::pinTileOf).take(max).toList()
}

/**
 * Lights, switches and fans toggle, scenes and scripts run, players play or pause, and an unlocked door locks:
 * all at once. Unlocking, climate, blinds and anything else with choices open the full screen instead, and so does
 * anything that only reports or is not answering.
 */
fun pinTap(e: Entity): PinTap = when (val tap = tapOf(e)) {
    is Tap.Act -> PinTap.Act(tap.call)
    is Tap.Open, Tap.ReadOnly -> PinTap.Open
}
