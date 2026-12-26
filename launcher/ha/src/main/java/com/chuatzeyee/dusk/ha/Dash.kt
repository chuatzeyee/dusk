package com.chuatzeyee.dusk.ha

/** A room as a card: its picture, what is on in it as a small cluster of icons, and how warm it is. */
data class RoomCard(val roomId: String, val name: String, val icon: Icon, val on: List<Icon>, val temperature: String?, val active: Boolean)

private const val CLUSTER_MAX = 4

/** What a room's thermometer says, or its climate device when it has no thermometer. */
internal fun roomTemperature(entities: List<Entity>): Double? =
    entities.firstOrNull { it.domain == "sensor" && it.deviceClass == "temperature" }?.state?.toDoubleOrNull()
        ?: entities.firstOrNull { it.domain == "climate" && it.answering }?.currentTemperature

fun roomCardOf(room: Room): RoomCard {
    val active = room.entities.filter(::isActive)
    return RoomCard(
        room.id, room.name, roomIcon(room.name),
        on = active.map(::iconOf).distinct().take(CLUSTER_MAX),
        temperature = roomTemperature(room.entities)?.let { "${glance(it)}°" },
        active = active.isNotEmpty(),
    )
}

/** Someone who lives here, as a round badge: their initial, filled when they are home. */
data class Badge(val name: String, val initial: String, val home: Boolean)

fun badgesOf(entities: List<Entity>): List<Badge> = entities.filter { it.domain == "person" && it.answering }.map { person ->
    val first = firstName(person.name)
    Badge(first, first.take(1).uppercase(), person.state == "home")
}

/** One thing on the dashboard. [key] is the key of the row it stands for, so keys and taps find it. */
sealed interface Cell {
    val key: String
    val span: Span

    /** An entity as a tile or a card. */
    data class Device(override val key: String, val tile: Tile) : Cell {
        override val span: Span get() = tile.span
    }

    data class RoomTile(override val key: String, val card: RoomCard) : Cell {
        override val span: Span get() = Span.HALF
    }

    /** A routine, a scene, the house mode or a way to another page: an icon and a word or two. */
    data class Pill(override val key: String, val title: String, val icon: Icon, val value: String = "", val lit: Boolean = false, override val span: Span = Span.THIRD) : Cell

    /** Something that needs a person: the strip that only shows when there is one. */
    data class Need(override val key: String, val text: String, val icon: Icon, val urgent: Boolean) : Cell {
        override val span: Span get() = Span.FULL
    }
}

/** A horizontal band of the dashboard: a small label, or up to [columns] cells side by side. */
sealed interface Band {
    val key: String

    data class Label(override val key: String, val text: String) : Band
    data class Cells(override val key: String, val cells: List<Cell>, val columns: Int) : Band
}

private fun columnsOf(span: Span): Int = when (span) { Span.THIRD -> 3; Span.HALF -> 2; Span.FULL -> 1 }

/** The cell a row is drawn as. Null for a row whose entity or room is no longer there. */
fun cellOf(line: Line, snapshot: Snapshot, rooms: Map<String, Room>): Cell? = when (val target = line.target) {
    is Target.OpenRoom -> rooms[target.roomId]?.let { Cell.RoomTile(line.key, roomCardOf(it)) }
    is Target.Device -> snapshot.entity(target.entityId)?.let { e ->
        when {
            line.key.startsWith("need:") -> Cell.Need(line.key, line.title, if (line.urgent) Icon.ALERT else iconOf(e), line.urgent)
            line.key == "mode" -> Cell.Pill(line.key, "${line.value} mode", Icon.HOUSE)
            line.key.startsWith("routine:") || line.key.startsWith("scene:") -> Cell.Pill(line.key, line.title, iconOf(e), lit = line.lit)
            else -> Cell.Device(line.key, tileOf(e, line.title))
        }
    }
    is Target.Go -> Cell.Pill(line.key, line.title, if (target.page == Page.Manage) Icon.GEAR else Icon.MORE, line.value, span = Span.HALF)
    is Target.Confirm, is Target.Pick -> Cell.Pill(line.key, line.title, Icon.MORE, line.value, span = Span.HALF)
}

/**
 * Lays rows out as a dashboard: labels where the rows have them, and cells packed side by side, three figures or
 * pills to a band, two tiles or room cards, one card. A list of plain tiles (a room) gets a label whenever the kind
 * of thing changes: Lights, Air, Doors and blinds, Media, Readings.
 */
fun bandsOf(rows: List<Row>, snapshot: Snapshot, grouped: Boolean): List<Band> {
    val rooms = arrange(snapshot).rooms.associateBy { it.id }
    val bands = mutableListOf<Band>()
    val waiting = mutableListOf<Cell>()
    var group: String? = null
    fun flush() {
        if (waiting.isEmpty()) return
        val columns = columnsOf(waiting[0].span)
        waiting.chunked(columns).forEach { bands += Band.Cells("cells:${it[0].key}", it.toList(), columns) }
        waiting.clear()
    }
    for (row in rows) {
        when (row) {
            is Head -> { flush(); bands += Band.Label(row.key, row.label) }
            is Line -> {
                val cell = cellOf(row, snapshot, rooms) ?: continue
                val next = (cell as? Cell.Device)?.tile?.group
                if (grouped && next != null && next != group) {
                    flush()
                    bands += Band.Label("group:$next:${cell.key}", next)
                    group = next
                }
                if (waiting.isNotEmpty() && waiting[0].span != cell.span) flush()
                waiting += cell
            }
        }
    }
    flush()
    return bands
}

/** The few readings a room shows under its headline: temperature, humidity and one more, when it has them. */
fun roomFigures(entities: List<Entity>): List<Tile> {
    val wanted = listOf("temperature", "humidity", "pm25", "carbon_dioxide", "illuminance", "power")
    return wanted.mapNotNull { kind -> entities.firstOrNull { it.domain == "sensor" && it.deviceClass == kind && it.state.toDoubleOrNull() != null } }
        .take(3).map { tileOf(it) }
}
