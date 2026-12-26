package com.chuatzeyee.dusk.ha

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.chuatzeyee.dusk.kit.LocalPalette
import com.chuatzeyee.dusk.kit.LocalType
import com.chuatzeyee.dusk.kit.Palette
import com.chuatzeyee.dusk.kit.T

/** The launcher's "arrive" curve: fast in, long settle. Every fill and bar on a tile moves on it. */
internal val Arrive = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
internal const val ARRIVE_MS = 300
internal val TILE_RADIUS = 18.dp
internal val TILE_HEIGHT = 66.dp
private val BAR = 4.dp

/** Coral, the brand's colour for attention. The kit's palette has the accent and Sage; this one lives here. */
internal fun coral(p: Palette): Color = if (p.dark) Color(0xFFE8836B) else Color(0xFFC0453B)

internal fun toneColor(p: Palette, tone: Tone): Color = when (tone) {
    Tone.WARM -> p.accent
    Tone.CALM -> p.cool
    Tone.ALERT -> coral(p)
    Tone.OFF -> p.soft
}

/** What a tile is told to do. */
internal class TileActions(
    val tap: (key: String) -> Unit,
    val hold: (key: String) -> Unit,
    val level: (entityId: String, percent: Int) -> Unit,
    val press: (ServiceCall) -> Unit,
    val camera: (entityId: String) -> Unit,
)

/**
 * The surface every tile sits on: rounded, hairline edge, the panel colour easing to a tint of its tone while the
 * thing is on. The highlighted tile (the one Enter acts on) has a full ink edge.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TileSurface(
    tone: Tone, highlighted: Boolean, says: String, modifier: Modifier = Modifier,
    onTap: () -> Unit, onHold: () -> Unit, content: @Composable BoxScope.() -> Unit,
) {
    val p = LocalPalette.current
    val lit by animateFloatAsState(if (tone == Tone.OFF) 0f else 1f, tween(ARRIVE_MS, easing = Arrive), label = "fill")
    val tint = toneColor(p, tone).copy(alpha = if (tone == Tone.WARM) 0.20f else 0.16f).compositeOver(p.panel)
    Box(
        modifier.clip(RoundedCornerShape(TILE_RADIUS)).background(lerp(p.panel, tint, lit))
            .border(if (highlighted) 1.5.dp else 1.dp, if (highlighted) p.ink else p.line, RoundedCornerShape(TILE_RADIUS))
            .combinedClickable(onClickLabel = says, onLongClickLabel = "More choices", onLongClick = onHold, onClick = onTap)
            .semantics { contentDescription = says },
    ) { content() }
}

/** The icon in its round spot: tinted with the tone while on, soft while off. */
@Composable
internal fun IconDot(icon: Icon, tone: Tone, size: Dp = 34.dp, answering: Boolean = true) {
    val p = LocalPalette.current
    val on = tone != Tone.OFF
    val color = if (!answering) p.faint else if (on) toneColor(p, tone) else p.soft
    Box(Modifier.size(size).background(if (on) color.copy(alpha = 0.18f) else p.line, CircleShape), contentAlignment = Alignment.Center) {
        Glyph(icon, color, size = size * 0.53f)
    }
}

/** The bar along a tile's bottom edge: how bright, how fast, how open. It slides to its new length. */
@Composable
private fun LevelBar(fraction: Float, tone: Tone, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val shown by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(ARRIVE_MS, easing = Arrive), label = "bar")
    Box(modifier.fillMaxWidth().height(BAR).background(p.line)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(shown).background(toneColor(p, if (tone == Tone.OFF) Tone.CALM else tone)))
    }
}

/** A fan's speeds as steps: as many lit as it is running at. */
@Composable
private fun Steps(steps: Int, on: Int, tone: Tone, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Row(modifier.fillMaxWidth().height(BAR), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        repeat(steps) { index -> Box(Modifier.weight(1f).fillMaxHeight().background(if (index < on) toneColor(p, tone) else p.line)) }
    }
}

/**
 * Dragging sideways along a tile sets its level. The bar follows the finger at once; the call is sent when the
 * finger lifts. Dragging up and down still scrolls the page.
 */
@Composable
private fun Modifier.levelDrag(tile: Tile, step: Int, dragged: Float?, onDrag: (Float?) -> Unit, onLevel: (Int) -> Unit): Modifier {
    if (!tile.slides) return this
    val now by rememberUpdatedState(dragged)
    val start by rememberUpdatedState(tile.bar ?: (tile.stepsOn.toFloat() / tile.steps.coerceAtLeast(1)))
    return pointerInput(tile.entityId) {
        detectHorizontalDragGestures(
            onDragStart = { onDrag(start) },
            onDragCancel = { onDrag(null) },
            onDragEnd = { now?.let { onLevel(dragToPercent(it, step)) }; onDrag(null) },
        ) { change, amount ->
            change.consume()
            onDrag(((now ?: start) + amount / size.width).coerceIn(0f, 1f))
        }
    }
}

/** A half width tile: icon, name on up to two lines, state in soft words, and a bar or steps when it has a level. */
@Composable
internal fun DeviceTile(key: String, tile: Tile, step: Int, highlighted: Boolean, actions: TileActions, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    var dragged by remember { mutableStateOf<Float?>(null) }
    val tone = if (dragged != null && tile.tone == Tone.OFF && (dragged ?: 0f) > 0f) (if (tile.kind == TileKind.LIGHT) Tone.WARM else Tone.CALM) else tile.tone
    TileSurface(
        tone, highlighted, "${tile.name}, ${tile.label}",
        modifier.heightIn(min = TILE_HEIGHT).levelDrag(tile, step, dragged, { dragged = it }) { actions.level(tile.entityId, it) },
        onTap = { actions.tap(key) }, onHold = { actions.hold(key) },
    ) {
        Row(Modifier.align(Alignment.CenterStart).fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            IconDot(tile.icon, tone, answering = tile.answering)
            Column(Modifier.padding(start = 9.dp).weight(1f)) {
                T(tile.name, 14, weight = 500, line = 17, maxLines = 2, color = if (tile.answering) p.ink else p.soft)
                T(dragged?.let { "${dragToPercent(it, step)} percent" } ?: tile.label, 12, color = p.soft, line = 16)
            }
        }
        val bar = dragged ?: tile.bar
        when {
            tile.steps > 0 -> Steps(tile.steps, dragged?.let { stepsLit(dragToPercent(it, step), tile.steps) } ?: tile.stepsOn, if (tone == Tone.OFF) Tone.CALM else tone, Modifier.align(Alignment.BottomStart))
            bar != null -> LevelBar(bar, tone, Modifier.align(Alignment.BottomStart))
        }
    }
}

/** A reading as a compact figure: the value large in the mono face, its unit small, its name beneath. */
@Composable
internal fun FigureTile(key: String, tile: Tile, highlighted: Boolean, actions: TileActions, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val numeric = tile.figure?.firstOrNull()?.let { it.isDigit() || it == '-' } == true
    TileSurface(tile.tone.takeIf { it == Tone.ALERT } ?: Tone.OFF, highlighted, "${tile.name}, ${tile.label}", modifier.heightIn(min = TILE_HEIGHT), { actions.tap(key) }, { actions.hold(key) }) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                if (numeric) {
                    T(tile.figure.orEmpty() + tile.unit.takeIf { it == "°" }.orEmpty(), 22, family = LocalType.current.mono, weight = 200, line = 24, tracking = -0.04f, features = "ss04")
                    if (tile.unit.isNotEmpty() && tile.unit != "°") T(tile.unit, 11, Modifier.padding(start = 2.dp, bottom = 3.dp), color = p.soft, line = 14)
                } else {
                    T(tile.figure ?: tile.label, 15, weight = 500, line = 24, color = if (tile.tone == Tone.OFF) p.ink else toneColor(p, tile.tone))
                }
                Spacer(Modifier.weight(1f))
                Glyph(tile.icon, if (tile.tone == Tone.OFF) p.faint else toneColor(p, tile.tone), Modifier.padding(bottom = 4.dp), size = 14.dp)
            }
            T(tile.name, 11, Modifier.padding(top = 3.dp), color = p.soft, line = 13, maxLines = 2)
        }
    }
}

/** A round button with one icon, 44 units across. */
@Composable
internal fun RoundButton(icon: Icon, says: String, filled: Boolean = false, onClick: () -> Unit) {
    val p = LocalPalette.current
    var focused by remember { mutableStateOf(false) }
    Box(
        Modifier.size(44.dp).clip(CircleShape).background(if (filled) p.ink else if (focused) p.line else Color.Transparent)
            .border(1.dp, if (filled) Color.Transparent else p.line, CircleShape)
            .pressable(says, onFocus = { focused = it }, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Glyph(icon, if (filled) p.bg else p.ink, size = 18.dp) }
}

/** Climate as a card: what it is doing on the left, the temperature large in the middle, minus and plus beside it. */
@Composable
internal fun ClimateCard(key: String, tile: Tile, cooler: ServiceCall?, warmer: ServiceCall?, highlighted: Boolean, actions: TileActions) {
    val p = LocalPalette.current
    TileSurface(tile.tone, highlighted, "${tile.name}, ${tile.label}", Modifier.fillMaxWidth().heightIn(min = 88.dp), { actions.tap(key) }, { actions.hold(key) }) {
        Row(Modifier.align(Alignment.CenterStart).fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            IconDot(tile.icon, tile.tone, answering = tile.answering)
            Column(Modifier.padding(start = 10.dp).weight(1f)) {
                T(tile.name, 15, weight = 500, line = 19, maxLines = 2)
                T(tile.label, 12, color = p.soft, line = 16)
            }
            if (cooler != null) RoundButton(Icon.MINUS, "Cooler") { actions.press(cooler) }
            if (tile.figure != null) {
                Row(Modifier.padding(horizontal = 10.dp), verticalAlignment = Alignment.Top) {
                    T(tile.figure, 44, family = LocalType.current.canelaThin, line = 46, tracking = -0.02f)
                    T(tile.unit, 20, Modifier.padding(top = 4.dp), family = LocalType.current.canelaThin, color = p.soft, line = 22)
                }
            }
            if (warmer != null) RoundButton(Icon.PLUS, "Warmer") { actions.press(warmer) }
        }
    }
}

/** A blind or a door: how open it is as a bar that can be dragged, and open, stop and close as buttons. */
@Composable
internal fun CoverCard(key: String, tile: Tile, entity: Entity, highlighted: Boolean, actions: TileActions) {
    val p = LocalPalette.current
    var dragged by remember { mutableStateOf<Float?>(null) }
    fun call(service: String, said: String) = ServiceCall("cover", service, entity.id, said = "$said ${entity.name}")
    TileSurface(
        tile.tone, highlighted, "${tile.name}, ${tile.label}",
        Modifier.fillMaxWidth().heightIn(min = 72.dp).levelDrag(tile, 5, dragged, { dragged = it }) { actions.level(tile.entityId, it) },
        { actions.tap(key) }, { actions.hold(key) },
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 10.dp, top = 10.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            IconDot(tile.icon, tile.tone, answering = tile.answering)
            Column(Modifier.padding(start = 10.dp).weight(1f)) {
                T(tile.name, 15, weight = 500, line = 19, maxLines = 2)
                T(dragged?.let { "${dragToPercent(it, 5)} percent open" } ?: tile.label, 12, color = p.soft, line = 16)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                RoundButton(Icon.UP, "Open") { actions.press(call("open_cover", "Opening")) }
                RoundButton(Icon.STOP, "Stop") { actions.press(call("stop_cover", "Stopping")) }
                RoundButton(Icon.DOWN, "Close") { actions.press(call("close_cover", "Closing")) }
            }
        }
        LevelBar(dragged ?: tile.bar ?: 0f, tile.tone, Modifier.align(Alignment.BottomStart))
    }
}

/** What is playing: the art when the server offers it, the title and artist, and previous, play or pause, next. */
@Composable
internal fun MediaCard(key: String, tile: Tile, entity: Entity, c: HaController, highlighted: Boolean, actions: TileActions) {
    val p = LocalPalette.current
    val art by rememberPicture(c, tile.picture)
    fun call(service: String, said: String) = ServiceCall("media_player", service, entity.id, said = "$said ${entity.name}")
    TileSurface(tile.tone, highlighted, "${tile.name}, ${tile.label}", Modifier.fillMaxWidth().heightIn(min = 84.dp), { actions.tap(key) }, { actions.hold(key) }) {
        Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)).background(p.line), contentAlignment = Alignment.Center) {
                val picture = art
                if (picture != null) Image(picture, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else Glyph(tile.icon, if (tile.tone == Tone.OFF) p.soft else toneColor(p, tile.tone), size = 26.dp)
            }
            Column(Modifier.padding(start = 10.dp).weight(1f)) {
                T(tile.label, 14, weight = 500, line = 17, maxLines = 2)
                T(tile.name, 12, color = p.soft, line = 16)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                RoundButton(Icon.PREVIOUS, "Previous") { actions.press(call("media_previous_track", "Back a track on")) }
                if (entity.state == "playing") RoundButton(Icon.PAUSE, "Pause", filled = true) { actions.press(call("media_pause", "Pausing")) }
                else RoundButton(Icon.PLAY, "Play", filled = true) { actions.press(call("media_play", "Playing")) }
                RoundButton(Icon.NEXT, "Next") { actions.press(call("media_next_track", "Next track on")) }
            }
        }
    }
}

/** A camera: its latest still, refreshed gently while it is on screen. Tap to see it large. */
@Composable
internal fun CameraCard(tile: Tile, c: HaController, highlighted: Boolean, tall: Dp, refreshMs: Long, onTap: () -> Unit, onHold: () -> Unit) {
    val p = LocalPalette.current
    val still by rememberPicture(c, tile.picture, refreshMs)
    TileSurface(Tone.OFF, highlighted, "${tile.name}, camera", Modifier.fillMaxWidth().height(tall), onTap, onHold) {
        val picture = still
        if (picture != null) Image(picture, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Glyph(Icon.CAMERA, p.faint, size = 34.dp) }
        Row(
            Modifier.align(Alignment.BottomStart).padding(8.dp).clip(RoundedCornerShape(12.dp)).background(p.bg.copy(alpha = 0.72f)).padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Glyph(Icon.CAMERA, p.soft, size = 13.dp)
            T(tile.name, 12, Modifier.padding(start = 6.dp), weight = 500, line = 16)
            if (picture == null) T(if (tile.answering) "Waiting for a picture" else "Not answering", 12, Modifier.padding(start = 8.dp), color = p.soft, line = 16)
        }
    }
}

/** A room as a card: its picture, its name, what is on in it as small icons, and how warm it is. */
@Composable
internal fun RoomTileView(key: String, card: RoomCard, highlighted: Boolean, actions: TileActions, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val tone = if (card.active) Tone.CALM else Tone.OFF
    TileSurface(Tone.OFF, highlighted, card.name, modifier.heightIn(min = TILE_HEIGHT), { actions.tap(key) }, { actions.hold(key) }) {
        Row(Modifier.align(Alignment.CenterStart).fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            IconDot(card.icon, tone, size = 38.dp)
            Column(Modifier.padding(start = 10.dp).weight(1f)) {
                T(card.name, 15, weight = 500, line = 18, maxLines = 2)
                Row(Modifier.padding(top = 4.dp).height(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (card.on.isEmpty()) T("Quiet", 12, color = p.faint, line = 16)
                    card.on.forEach { Glyph(it, if (it == Icon.BULB) p.accent else p.cool, size = 14.dp) }
                    Spacer(Modifier.weight(1f))
                    if (card.temperature != null) T(card.temperature, 13, family = LocalType.current.mono, weight = 200, color = p.soft, line = 16)
                }
            }
        }
    }
}

/** A routine, a scene or a way to another page: an icon and a word or two. */
@Composable
internal fun PillView(cell: Cell.Pill, highlighted: Boolean, actions: TileActions, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val tone = if (cell.lit) Tone.CALM else Tone.OFF
    TileSurface(tone, highlighted, cell.title, modifier.heightIn(min = if (cell.span == Span.THIRD) 58.dp else 48.dp), { actions.tap(cell.key) }, { actions.hold(cell.key) }) {
        if (cell.span == Span.THIRD) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 9.dp)) {
                Glyph(cell.icon, if (cell.lit) p.cool else p.ink, size = 18.dp)
                T(cell.title, 12, Modifier.padding(top = 5.dp), weight = 500, line = 15, maxLines = 2)
                if (cell.value.isNotEmpty()) T(cell.value, 11, color = p.soft, line = 14)
            }
        } else {
            Row(Modifier.align(Alignment.CenterStart).fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Glyph(cell.icon, p.soft, size = 18.dp)
                T(cell.title, 14, Modifier.padding(start = 9.dp).weight(1f), weight = 500, line = 17, maxLines = 2)
                if (cell.value.isNotEmpty()) T(cell.value, 12, Modifier.padding(start = 6.dp), color = p.soft, line = 16)
            }
        }
    }
}

/** Something that needs a person, as a strip: coral when it is urgent. */
@Composable
internal fun NeedStrip(cell: Cell.Need, highlighted: Boolean, actions: TileActions) {
    val p = LocalPalette.current
    val tone = if (cell.urgent) Tone.ALERT else Tone.OFF
    TileSurface(tone, highlighted, cell.text, Modifier.fillMaxWidth().heightIn(min = 46.dp), { actions.tap(cell.key) }, { actions.hold(cell.key) }) {
        Row(Modifier.align(Alignment.CenterStart).fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Glyph(cell.icon, if (cell.urgent) coral(p) else p.soft, size = 18.dp)
            T(cell.text, 14, Modifier.padding(start = 10.dp).weight(1f), weight = 500, line = 18, maxLines = 2)
        }
    }
}

/** Who lives here, as round badges: an initial in a ring, Sage and filled while they are home. */
@Composable
internal fun Badges(badges: List<Badge>) {
    val p = LocalPalette.current
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        badges.forEach { badge ->
            Row(Modifier.semantics(mergeDescendants = true) { contentDescription = "${badge.name} is ${if (badge.home) "home" else "away"}" }, verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(26.dp).background(if (badge.home) p.cool.copy(alpha = 0.2f) else Color.Transparent, CircleShape)
                        .border(1.dp, if (badge.home) p.cool else p.line, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { T(badge.initial, 12, weight = 600, color = if (badge.home) p.cool else p.faint, line = 14) }
                T(badge.name, 12, Modifier.padding(start = 6.dp).widthIn(max = 84.dp), color = if (badge.home) p.ink else p.faint, line = 16)
            }
        }
    }
}
