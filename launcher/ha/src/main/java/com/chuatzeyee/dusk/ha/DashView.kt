package com.chuatzeyee.dusk.ha

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.chuatzeyee.dusk.kit.LocalPalette
import com.chuatzeyee.dusk.kit.LocalType
import com.chuatzeyee.dusk.kit.T

private val GAP = 8.dp
private val CAMERA_TILE = 150.dp
private const val DASH_HEADLINE = 44
private const val CAMERA_TILE_MS = 10_000L
private const val CAMERA_PAGE_MS = 3_000L

/**
 * The home and its rooms as a dashboard: the headline, then bands of rounded tiles and cards in place of rows.
 * It is drawn from the same rows the keys walk, so typing still filters, Enter still acts on the highlighted tile,
 * and a held tile still offers to pin or hide. The top row stays put; everything under it scrolls.
 */
@Composable
internal fun DashView(c: HaController, onBack: () -> Unit, onClose: () -> Unit) {
    val header = c.header
    val actions = remember(c) {
        TileActions(
            tap = { key -> c.lines.firstOrNull { it.key == key }?.let(c::activate) },
            hold = { key -> c.lines.firstOrNull { it.key == key }?.let { c.more(it) } },
            level = c::level, press = c::press, camera = c::openCamera,
        )
    }
    Column(Modifier.fillMaxSize()) {
        TopRow(header.label, header.corner, onBack = onBack.takeIf { c.canGoBack }, onClose = onClose)
        Bands(c, actions, Modifier.weight(1f))
    }
}

@Composable
private fun Bands(c: HaController, actions: TileActions, modifier: Modifier) {
    val bands = c.bands
    val shot = c.shown
    val highlighted = c.lines.getOrNull(c.highlight)?.key
    val opened = c.opened?.key
    val state = rememberLazyListState()
    LaunchedEffect(c.query, c.page) { state.scrollToItem(0) }
    LaunchedEffect(highlighted) {
        // The intro is the first item, so a band sits one place further down than in [bands].
        val index = bands.indexOfFirst { band -> band is Band.Cells && band.cells.any { it.key == highlighted } }
        val fully = state.layoutInfo.visibleItemsInfo.any { it.index == index + 1 && it.offset >= 0 && it.offset + it.size <= state.layoutInfo.viewportEndOffset }
        if (index >= 0 && !fully) state.animateScrollToItem(index)
    }
    LazyColumn(modifier, state, contentPadding = PaddingValues(horizontal = MARGIN - ROW_INSET), verticalArrangement = Arrangement.spacedBy(GAP)) {
        item(key = "\u0000intro") {
            Column {
                Intro(c, largest = DASH_HEADLINE)
                if (shot != null) Extras(c, shot)
            }
        }
        items(bands, key = { it.key }) { band ->
            when (band) {
                is Band.Label -> T(band.text, 11, Modifier.padding(start = ROW_INSET, top = 6.dp), color = LocalPalette.current.soft, line = 14)
                is Band.Cells -> Column(Modifier.padding(horizontal = ROW_INSET), verticalArrangement = Arrangement.spacedBy(GAP)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(GAP)) {
                        band.cells.forEach { cell -> CellView(cell, c, shot, cell.key == highlighted, actions, Modifier.weight(1f)) }
                        repeat(band.columns - band.cells.size) { Spacer(Modifier.weight(1f)) }
                    }
                    if (band.cells.any { it.key == opened }) Choices(c.openControls, c.opened?.index ?: -1, c::chooseControl)
                }
            }
        }
        // What the keys and a long press do, as the last line of the page, never pinned over it.
        item(key = "\u0000hint") {
            val hint = when {
                c.opened != null -> "Pick with a number, Back leaves it"
                c.query.isNotEmpty() -> "Enter acts on the outlined tile, Back clears"
                else -> "Type to find anything. Hold a tile to pin or hide it."
            }
            T(hint, 13, Modifier.padding(start = ROW_INSET, end = ROW_INSET, top = 8.dp, bottom = 18.dp), color = LocalPalette.current.soft, line = 18, maxLines = 2)
        }
    }
}

/** Under the headline: who is home as badges on the first view, a room's few readings on its own page. */
@Composable
private fun Extras(c: HaController, shot: Snapshot) {
    if (c.query.isNotEmpty()) return
    val p = LocalPalette.current
    when (c.page) {
        Page.Overview -> badgesOf(shot.entities).takeIf { it.isNotEmpty() }?.let { badges ->
            Box(Modifier.padding(start = ROW_INSET, end = ROW_INSET, bottom = 8.dp)) { Badges(badges) }
        }
        is Page.RoomPage -> roomFigures(c.pageEntities).takeIf { it.isNotEmpty() }?.let { figures ->
            Row(Modifier.padding(start = ROW_INSET, end = ROW_INSET, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                figures.forEach { tile ->
                    Row(verticalAlignment = Alignment.Bottom) {
                        Glyph(tile.icon, p.soft, Modifier.padding(end = 5.dp, bottom = 4.dp), size = 14.dp)
                        T(tile.figure.orEmpty() + tile.unit.takeIf { it == "°" }.orEmpty(), 22, family = LocalType.current.mono, weight = 200, line = 24, tracking = -0.04f, features = "ss04")
                        if (tile.unit != "°") T(tile.unit, 11, Modifier.padding(start = 2.dp, bottom = 3.dp), color = p.soft, line = 14)
                    }
                }
            }
        }
        else -> Unit
    }
}

/** Draws one cell as the tile or card its kind calls for. */
@Composable
private fun CellView(cell: Cell, c: HaController, shot: Snapshot?, highlighted: Boolean, actions: TileActions, modifier: Modifier) {
    when (cell) {
        is Cell.RoomTile -> RoomTileView(cell.key, cell.card, highlighted, actions, modifier)
        is Cell.Pill -> PillView(cell, highlighted, actions, modifier)
        is Cell.Need -> Box(modifier) { NeedStrip(cell, highlighted, actions) }
        is Cell.Device -> {
            val tile = cell.tile
            val entity = shot?.entity(tile.entityId)
            when {
                entity == null || !tile.answering -> if (tile.span == Span.THIRD) FigureTile(cell.key, tile, highlighted, actions, modifier) else DeviceTile(cell.key, tile, 5, highlighted, actions, modifier)
                tile.kind == TileKind.CLIMATE -> Box(modifier) {
                    ClimateCard(cell.key, tile, temperatureCall(entity, warmer = false).takeIf { entity.state != "off" }, temperatureCall(entity, warmer = true).takeIf { entity.state != "off" }, highlighted, actions)
                }
                tile.kind == TileKind.COVER -> Box(modifier) { CoverCard(cell.key, tile, entity, highlighted, actions) }
                tile.kind == TileKind.MEDIA && tile.span == Span.FULL -> Box(modifier) { MediaCard(cell.key, tile, entity, c, highlighted, actions) }
                tile.kind == TileKind.CAMERA -> Box(modifier) {
                    CameraCard(tile, c, highlighted, CAMERA_TILE, CAMERA_TILE_MS, onTap = { actions.camera(tile.entityId) }, onHold = { actions.hold(cell.key) })
                }
                tile.kind == TileKind.SENSOR -> FigureTile(cell.key, tile, highlighted, actions, modifier)
                else -> DeviceTile(cell.key, tile, levelStep(entity), highlighted, actions, modifier)
            }
        }
    }
}

/**
 * The choices of an open tile (the lock's question, pin or hide, a climate's or a robot's actions) as a row of
 * buttons under it. Each has its number, so a key picks it; the one Enter would pick is filled.
 */
@Composable
internal fun Choices(controls: List<Control>, chosen: Int, onControl: (Int) -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(GAP)) {
        controls.forEachIndexed { index, control ->
            var focused by remember { mutableStateOf(false) }
            val picked = index == chosen
            Row(
                Modifier.weight(1f).heightIn(min = 44.dp).clip(RoundedCornerShape(22.dp))
                    .background(if (picked) p.ink else if (focused) p.line else p.panel)
                    .pressable(control.label, onFocus = { focused = it }) { onControl(index) }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                T((index + 1).toString(), 12, Modifier.padding(end = 7.dp), color = if (picked) p.bg.copy(alpha = 0.6f) else p.faint, family = LocalType.current.mono, weight = 200, line = 16)
                T(control.label, 14, weight = if (picked) 600 else 500, color = if (picked) p.bg else p.ink, line = 17, maxLines = 2)
            }
        }
    }
}

/** One camera, large: its still across the page, refreshed every few seconds while it is in front. */
@Composable
internal fun CameraView(c: HaController, page: Page.Camera, onBack: () -> Unit, onClose: () -> Unit) {
    val entity = c.shown?.entity(page.entityId)
    Column(Modifier.fillMaxSize()) {
        TopRow(entity?.name ?: "Camera", onBack = onBack, onClose = onClose)
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val tall = (maxWidth * 0.62f).coerceAtMost(maxHeight - 24.dp).coerceAtLeast(120.dp)
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = MARGIN - ROW_INSET, vertical = 8.dp)) {
                if (entity != null) {
                    CameraCard(tileOf(entity), c, highlighted = false, tall = tall, refreshMs = CAMERA_PAGE_MS, onTap = onBack, onHold = {})
                    T("Tap the picture to go back.", 13, Modifier.padding(start = ROW_INSET, top = 10.dp), color = LocalPalette.current.soft, line = 18)
                } else {
                    T("This camera is no longer in Home Assistant.", 15, Modifier.padding(ROW_INSET), color = LocalPalette.current.soft, line = 21, maxLines = 2)
                }
            }
        }
    }
}
