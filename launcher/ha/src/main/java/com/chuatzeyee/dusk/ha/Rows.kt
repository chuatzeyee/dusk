package com.chuatzeyee.dusk.ha

/** The views of the screen. */
sealed interface Page {
    data object Overview : Page
    data class RoomPage(val roomId: String) : Page
    data object OnNow : Page
    data object Elsewhere : Page
    data object Manage : Page
    /** One camera, large. */
    data class Camera(val entityId: String) : Page
    data object Setup : Page
    /** The one box for the address used away from home. */
    data object Away : Page
}

/** What acting on a row does. */
sealed interface Target {
    data class Device(val entityId: String) : Target
    data class OpenRoom(val roomId: String) : Target
    data class Go(val page: Page) : Target
    /** Opens the row with these controls, for choices that want a second look. */
    data class Confirm(val controls: List<Control>, val start: Int) : Target
    data class Pick(val choice: Choice) : Target
}

/** What a list shows: a small label, or a line with a name on the left and soft text on the right. */
sealed interface Row {
    val key: String
}

data class Head(override val key: String, val label: String) : Row

data class Line(
    override val key: String,
    val title: String,
    val value: String,
    val target: Target,
    /** Earns the accent dot: it needs someone. */
    val urgent: Boolean = false,
    /** On or active: the value is drawn in full ink. */
    val lit: Boolean = false,
) : Row

private const val ON_NOW_SHOWN = 3
private const val SCENES_SHOWN = 6
private const val RESULTS_SHOWN = 40

/** "Living room ceiling light" reads as "Ceiling light" inside the living room. */
internal fun shortName(name: String, roomName: String): String {
    if (roomName.isEmpty() || !name.startsWith(roomName, ignoreCase = true)) return name
    val rest = name.substring(roomName.length).trim()
    return if (rest.isEmpty()) name else rest.replaceFirstChar { it.uppercase() }
}

private fun deviceLine(section: String, e: Entity, title: String = e.name) =
    Line("$section:${e.id}", title, stateText(e), Target.Device(e.id), lit = isActive(e))

private fun routineLine(section: String, r: Routine) =
    Line("$section:${r.entityId}", r.name, if (r.running) "Running" else "", Target.Device(r.entityId), lit = r.running)

/**
 * The first view: pinned things, routines, what needs someone, rooms, what is on. With a [query] it becomes one
 * flat list of every room, routine and entity that matches, best match first.
 */
fun overviewRows(snapshot: Snapshot, prefs: HaPrefs, query: String): List<Row> {
    val house = arrange(snapshot)
    val donkey = detectDonkeyHome(snapshot.entities)
    val rooms = house.rooms.filter { it.id !in prefs.hiddenRooms }
    if (query.isNotBlank()) return searchRows(snapshot, rooms, donkey, query)

    val rows = mutableListOf<Row>()
    val pinned = prefs.pinned.mapNotNull { snapshot.entity(it) }
    if (pinned.isNotEmpty()) {
        rows += Head("h:pinned", "Pinned")
        pinned.forEach { rows += deviceLine("pin", it) }
    }
    if (donkey.present) {
        rows += Head("h:routines", "Routines")
        donkey.routines.forEach { rows += routineLine("routine", it) }
        donkey.mode?.let { rows += Line("mode", "House mode", it.current, Target.Device(it.entityId)) }
    } else {
        val scenes = snapshot.entities.filter { it.domain == "scene" && it.answering }.sortedBy { it.name.lowercase() }
        if (scenes.isNotEmpty()) {
            rows += Head("h:scenes", "Scenes")
            scenes.take(SCENES_SHOWN).forEach { rows += Line("scene:${it.id}", it.name, "", Target.Device(it.id)) }
        }
    }
    val needs = attention(snapshot)
    if (needs.isNotEmpty()) {
        rows += Head("h:needs", "Needs you")
        needs.forEach { rows += Line("need:${it.entityId}", it.text, "", Target.Device(it.entityId), urgent = it.urgent) }
    }
    val loose = house.elsewhere.count(::isEveryday)
    if (rooms.isNotEmpty() || loose > 0) rows += Head("h:rooms", if (rooms.isEmpty()) "Everything" else "Rooms")
    rooms.forEach { room ->
        val summary = roomSummary(room)
        rows += Line("room:${room.id}", room.name, summary, Target.OpenRoom(room.id), lit = room.entities.any(::isActive))
    }
    if (loose > 0) {
        val title = if (snapshot.areas.isEmpty()) "All devices" else "Not in a room"
        rows += Line("go:elsewhere", title, count(loose, "thing"), Target.Go(Page.Elsewhere))
    }
    val on = onNow(snapshot.entities)
    if (on.isNotEmpty()) {
        rows += Head("h:on", "On now")
        on.take(ON_NOW_SHOWN).forEach { rows += deviceLine("on", it) }
        if (on.size > ON_NOW_SHOWN) rows += Line("go:on", "${on.size - ON_NOW_SHOWN} more on", "See all", Target.Go(Page.OnNow))
    }
    rows += Head("h:more", "More")
    rows += Line("go:manage", "Home settings", "", Target.Go(Page.Manage))
    return rows
}

private fun searchRows(snapshot: Snapshot, rooms: List<Room>, donkey: DonkeyHome, query: String): List<Row> {
    val hidden = snapshot.areas.map { it.id }.toSet() - rooms.map { it.id }.toSet()
    val inHidden = snapshot.areas.filter { it.id in hidden }.flatMap { it.entityIds }.toSet()
    val candidates: List<Line> =
        rooms.map { Line("room:${it.id}", it.name, roomSummary(it), Target.OpenRoom(it.id), lit = it.entities.any(::isActive)) } +
            donkey.routines.map { routineLine("routine", it) } +
            snapshot.entities.filter { isListed(it) && !isRoutine(it) && it.id !in inHidden }.sortedWith(rowOrder).map { deviceLine("find", it) }
    return search(query, candidates) { it.title }.take(RESULTS_SHOWN)
}

/** A list of entities: a room, everything that is on, or what belongs to no room. */
fun entityRows(entities: List<Entity>, roomName: String, query: String): List<Row> {
    val listed = entities.filter(::isListed)
    if (query.isNotBlank()) {
        return search(query, listed.map { deviceLine("e", it, shortName(it.name, roomName)) }) { it.title }.take(RESULTS_SHOWN)
    }
    return listed.filter(::isEveryday).map { deviceLine("e", it, shortName(it.name, roomName)) }
}

/** How many entities a list holds back until they are typed for. */
fun heldBack(entities: List<Entity>): Int = entities.count { isListed(it) && !isEveryday(it) }

/** The settings of this screen: the connection, hidden rooms to bring back, pins to remove, and forgetting the home. */
fun manageRows(snapshot: Snapshot?, prefs: HaPrefs): List<Row> {
    val rows = mutableListOf<Row>()
    rows += Head("h:connection", "Connection")
    rows += Line("go:setup", "Sign in again", prefs.homeName.ifEmpty { "Or change home" }, Target.Go(Page.Setup))
    rows += Line("go:away", "Address when away from home", if (prefs.awayAddress.isEmpty()) "Not set" else "Set", Target.Go(Page.Away))
    if (prefs.hiddenRooms.isNotEmpty()) {
        rows += Head("h:hidden", "Hidden rooms")
        prefs.hiddenRooms.forEach { id ->
            val name = snapshot?.areas?.firstOrNull { it.id == id }?.name ?: nameFromId(".$id")
            rows += Line("show:$id", name, "Show", Target.Pick(Choice.ShowRoom(id)))
        }
    }
    if (prefs.pinned.isNotEmpty()) {
        rows += Head("h:pins", "Pinned")
        prefs.pinned.forEach { id ->
            rows += Line("unpin:$id", snapshot?.entity(id)?.name ?: nameFromId(id), "Unpin", Target.Pick(Choice.Unpin(id)))
        }
    }
    rows += Head("h:forget", "This phone")
    rows += Line(
        "forget", "Forget this home", "",
        Target.Confirm(listOf(Control("Yes, forget", Choice.Forget), Control("Keep it", Choice.Leave)), start = 1),
    )
    return rows
}

/** The rows shown when nothing could be loaded. */
fun troubleRows(): List<Row> = listOf(
    Line("retry", "Try again", "", Target.Pick(Choice.Retry)),
    Line("go:setup", "Sign in again", "", Target.Go(Page.Setup)),
)

/** The controls a row opens with on Enter or a tap, or null when it acts at once (or only reports). */
fun controlsOf(line: Line, snapshot: Snapshot?): Pair<List<Control>, Int>? = when (val target = line.target) {
    is Target.Confirm -> target.controls to target.start
    is Target.Device -> (snapshot?.entity(target.entityId)?.let(::tapOf) as? Tap.Open)?.let { it.controls to it.start }
    is Target.OpenRoom, is Target.Go, is Target.Pick -> null
}

/** The extra choices of a row (hold it, or Shift Enter): pin or unpin a device or routine, hide a room. */
fun moreOf(line: Line, prefs: HaPrefs): List<Control> = when (val target = line.target) {
    is Target.Device ->
        if (target.entityId in prefs.pinned) listOf(Control("Unpin", Choice.Unpin(target.entityId)))
        else listOf(Control("Pin to the top", Choice.Pin(target.entityId)))
    is Target.OpenRoom -> listOf(Control("Hide this room", Choice.HideRoom(target.roomId)))
    is Target.Go, is Target.Confirm, is Target.Pick -> emptyList()
}
