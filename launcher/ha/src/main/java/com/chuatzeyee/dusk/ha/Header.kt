package com.chuatzeyee.dusk.ha

/**
 * The top of a view: the small bold label, a word in the corner, the Canela headline and the soft sentence under it.
 * While the user types, the screen shows what they typed in place of [headline].
 */
data class Header(val label: String, val corner: String, val headline: String, val sentence: String)

fun headerOf(
    page: Page,
    snapshot: Snapshot?,
    problem: Problem?,
    room: Room?,
    pageEntities: List<Entity>,
    query: String,
    found: Int,
): Header {
    if (page == Page.Manage) return Header("Home settings", "", "Make it yours", "Pins, hidden rooms and the connection.")
    if (page == Page.Setup || page == Page.Away) return Header("Home", "", "", "")   // these pages draw their own words
    if (snapshot == null) {
        return if (problem != null) Header("Home", "", "Not connected", problem.sentence)
        else Header("Home", "", "One moment", "Asking Home Assistant.")
    }
    val searching = query.isNotBlank()
    val results = when {
        !searching -> null
        found == 0 -> "Nothing found. Back clears what you typed."
        else -> "${count(found, "match", "matches")}. Enter acts on the top one."
    }
    // A problem with an older picture still on screen: say so, and keep showing what was last known.
    val stale = problem?.let { "${it.sentence} Showing what was last known." }
    return when (page) {
        Page.Overview -> Header(
            label = "Home",
            corner = detectDonkeyHome(snapshot.entities).mode?.let { "${it.current} mode" }.orEmpty(),
            headline = headline(snapshot),
            sentence = stale ?: results ?: snapshot.areasNote ?: sentence(snapshot),
        )
        is Page.RoomPage -> {
            if (room == null) return Header("Room", "", "Gone", "This room is no longer in Home Assistant.")
            Header(room.name, "", roomHeadline(room), stale ?: results ?: listHint(room.entities))
        }
        Page.OnNow -> Header("On now", "", "${count(pageEntities.size, "thing")} on", stale ?: results ?: "Tap one to switch it off.")
        Page.Elsewhere -> Header(
            label = if (snapshot.areas.isEmpty()) "All devices" else "Not in a room",
            corner = "",
            headline = if (snapshot.areas.isEmpty()) "Everything" else "Everything else",
            sentence = stale ?: results ?: snapshot.areasNote ?: listHint(pageEntities),
        )
        is Page.Camera -> Header(snapshot.entity(page.entityId)?.name ?: "Camera", "", "", "")
        Page.Manage, Page.Setup, Page.Away -> Header("Home", "", "", "")   // answered above
    }
}

private fun listHint(entities: List<Entity>): String {
    val more = heldBack(entities)
    return when {
        entities.none(::isListed) -> "Nothing here yet."
        more > 0 -> "Type to find ${count(more, "more thing")}."
        else -> ""
    }
}

/** The headline size for its length, so short ones are grand and long ones still fit two lines of the canvas. */
fun headlineSize(text: String): Int = when {
    text.length <= 12 -> 60
    text.length <= 18 -> 48
    else -> 40
}
