package com.chuatzeyee.dusk.ha

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.chuatzeyee.dusk.kit.LocalPalette
import com.chuatzeyee.dusk.kit.T

/** How often the pins ask the server while the launcher's home is in front. */
const val PINS_REFRESH_MS: Long = 15_000L

private val PIN_HEIGHT = 40.dp

/** Pills sit over the launcher's live scene: a panel fill that lets a little of it through, and a hairline edge. */
private const val PIN_ALPHA = 0.9f

/**
 * A row of up to [max] compact tiles for the launcher's home screen: the entities and routines the user pinned in
 * the Home Assistant screen, in their order. It draws nothing at all when Home Assistant is not set up, is not
 * answering, or nothing is pinned.
 *
 * A tap does the tile's everyday action (toggle, run, play or pause), changing at once and going back if the server
 * refuses. Anything that needs a question or a control (unlocking, climate, blinds), and any long press, calls
 * [onOpen] so the launcher can show the full screen.
 *
 * It asks the server every [PINS_REFRESH_MS] only while it is composed and the host is resumed, with the same
 * client, sign in and token renewal as the screen, and never again after a refused token until the connection is
 * saved anew.
 */
@Composable
fun HomeAssistantPins(max: Int, modifier: Modifier = Modifier, onOpen: () -> Unit) {
    val appContext = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val controller = remember {
        HaController(HaStore(appContext), scope, transport = AndroidLan(appContext).transport(), refreshMs = PINS_REFRESH_MS, rooms = false, wizardOnStart = false)
    }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(controller, owner) { owner.repeatOnLifecycle(Lifecycle.State.RESUMED) { controller.keepFresh() } }
    PinsRow(controller, max, modifier, onOpen)
}

/** The row for a given [controller]. Emits nothing when there is nothing to show, so it takes no height. */
@Composable
internal fun PinsRow(c: HaController, max: Int, modifier: Modifier = Modifier, onOpen: () -> Unit) {
    val shot = c.shown
    // A home that stopped answering shows no pills: a stale "on" on the home screen would be a small lie.
    val tiles = if (c.problem != null) emptyList() else pinTiles(shot, c.prefs, max)
    if (tiles.isEmpty()) return
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        tiles.forEach { tile ->
            PinPill(tile, Modifier.weight(1f), onHold = onOpen) {
                when (val tap = shot?.entity(tile.entityId)?.let(::pinTap)) {
                    is PinTap.Act -> c.press(tap.call)
                    PinTap.Open, null -> onOpen()
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PinPill(tile: PinTile, modifier: Modifier, onHold: () -> Unit, onTap: () -> Unit) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(PIN_HEIGHT / 2)
    Row(
        modifier.height(PIN_HEIGHT).clip(shape).background(p.panel.copy(alpha = PIN_ALPHA)).border(1.dp, p.line, shape)
            .combinedClickable(onClickLabel = tile.name, onLongClickLabel = "Open Home Assistant", onLongClick = onHold, onClick = onTap)
            .semantics { contentDescription = listOf(tile.name, tile.figure).filter { it.isNotEmpty() }.joinToString(", ") }
            .padding(start = 6.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconDot(tile.icon, tile.tone, size = 28.dp, answering = tile.answering)
        T(tile.name, 13, Modifier.padding(start = 7.dp).weight(1f), weight = 500, line = 17, color = if (tile.answering) p.ink else p.soft)
        if (tile.figure.isNotEmpty()) T(tile.figure, 13, Modifier.padding(start = 6.dp), color = p.soft, line = 17)
    }
}
