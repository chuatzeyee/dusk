package com.chuatzeyee.dusk.deck

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.dp
import com.chuatzeyee.deck.core.Host
import com.chuatzeyee.dusk.kit.LocalPalette

/** One thing the menu can do. */
internal class MenuItem(val name: String, val value: String, val glyph: Glyph, val run: () -> Unit)

/** What the menu can ask for. */
internal class MenuActions(
    val chooseSessions: (Host) -> Unit,
    val newSession: () -> Unit,
    val rename: (String) -> Unit,
    val end: (String) -> Unit,
    val setWatch: (Boolean) -> Unit,
    val addServer: () -> Unit,
    val forget: (Host) -> Unit,
)

/**
 * The menu's rows, in order. [session] is the row highlighted on the list, the one "Rename" and
 * "End" act on; [connected] is whether there is a live link to run session changes over.
 */
internal fun menuItems(host: Host, others: List<Host>, session: String?, connected: Boolean, watchOn: Boolean, actions: MenuActions): List<MenuItem> =
    buildList {
        add(MenuItem("Shown sessions", "${host.sessions.size} chosen", Glyph.Check) { actions.chooseSessions(host) })
        if (connected) add(MenuItem("New session", "Pick a folder", Glyph.Plus, actions.newSession))
        if (connected && session != null) {
            add(MenuItem("Rename $session", "Give it a new name", Glyph.Pencil) { actions.rename(session) })
            add(MenuItem("End $session", "Close it on the server", Glyph.Trash) { actions.end(session) })
        }
        add(MenuItem("Background watch", if (watchOn) "On" else "Off", Glyph.Bell) { actions.setWatch(!watchOn) })
        others.forEach { other -> add(MenuItem("Switch to ${other.name}", "Connect", Glyph.Server) { actions.chooseSessions(other) }) }
        add(MenuItem("Add a server", "Set up", Glyph.Plus, actions.addServer))
        add(MenuItem("Forget server", host.name, Glyph.Trash) { actions.forget(host) })
    }

/** The menu: everything that is not answering or opening a session, as a grid of tiles. A tile's digit runs it. */
@Composable
internal fun MenuPage(hostName: String, items: List<MenuItem>) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val p = LocalPalette.current
    Page(
        label = "Sessions",
        head = "Menu",
        aside = hostName,
        modifier = Modifier.keys(focus) { event ->
            val item = digitOf(event.unicodeChar)?.let { items.getOrNull(it - 1) }
            item?.run?.invoke()
            item != null
        },
        footer = { Say("A digit runs its tile.", Modifier.padding(start = SIDE, end = SIDE, top = 12.dp, bottom = 20.dp), size = 13) },
    ) {
        Grid(items, Modifier.padding(top = 12.dp, start = SIDE, end = SIDE)) { index, item ->
            Tile(
                item.glyph, item.name, Modifier.weight(1f), about = item.value,
                key = if (index < MAX_QUICK) (index + 1).toString() else "",
                tint = if (item.glyph == Glyph.Bell && item.value == "On") p.cool else p.soft,
                onClick = item.run,
            )
        }
    }
}
