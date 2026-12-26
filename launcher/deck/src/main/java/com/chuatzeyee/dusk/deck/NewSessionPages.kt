package com.chuatzeyee.dusk.deck

import android.view.KeyEvent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.dp
import com.chuatzeyee.deck.core.RemoteFolders
import com.chuatzeyee.dusk.kit.LocalPalette
import com.chuatzeyee.dusk.kit.T

/** What the folder browser can ask for. */
internal class BrowserActions(
    val open: (String?) -> Unit,
    val change: ((Browser) -> Browser) -> Unit,
    val use: () -> Unit,
)

/** One tile of the folder grid: the way up, or a folder. */
private sealed interface FolderCell {
    data class Up(val path: String) : FolderCell
    data class Folder(val name: String, val git: Boolean) : FolderCell
}

/**
 * Step one of a new session: where it should run. The path is a row of chips to tap, the folders
 * are tiles, and typing narrows them. Enter opens the first match, or with nothing typed uses the
 * folder being shown; Delete clears a letter, or with nothing typed goes up.
 */
@Composable
internal fun FolderPage(browser: Browser, shortcuts: List<String>, actions: BrowserActions) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val path = browser.path
    val shown = browser.shown()
    val enter = { name: String -> path?.let { actions.open(RemoteFolders.child(it, name)) } }
    Page(
        label = "Sessions, new session 1 of 2",
        head = "Where should it run",
        headSize = 36,
        modifier = Modifier.keys(focus) { event -> onBrowserKey(event, browser, shown.firstOrNull()?.name, enter, actions) },
        footer = { Say(browserHint(browser), Modifier.padding(start = SIDE, end = SIDE, top = 12.dp, bottom = 18.dp), size = 13, lines = 2) },
    ) {
        Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Crumbs(browser, actions.open)
            Shortcuts(browser, shortcuts, actions)
            Column(Modifier.padding(horizontal = SIDE).alpha(if (browser.loading) 0.5f else 1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                browser.error?.let { Say(it, lines = 3) }
                if (browser.truncated) Say("This folder has more than ${RemoteFolders.LIMIT} folders. These are the first ones.", size = 13)
                FolderGrid(browser, shown, enter, actions.open)
                val first = shown.firstOrNull()?.name
                when {
                    path == null -> Unit
                    // While typing, Enter opens the first match, so that is the button.
                    browser.filter.isNotEmpty() -> first?.let { Row { Act("Open $it", primary = true, icon = Glyph.FolderOpen) { enter(it) } } }
                    else -> Row { Act(useLabel(browser), primary = true, icon = Glyph.Check, onClick = actions.use) }
                }
            }
        }
    }
}

private fun onBrowserKey(event: KeyEvent, browser: Browser, first: String?, enter: (String) -> Unit?, actions: BrowserActions): Boolean {
    val typed = event.unicodeChar.toChar()
    return when {
        isEnter(event.keyCode) -> {
            if (browser.filter.isEmpty()) actions.use() else first?.let(enter)
            true
        }
        event.keyCode == KeyEvent.KEYCODE_DEL -> {
            if (browser.filter.isNotEmpty()) actions.change { it.erased() } else browser.above()?.let(actions.open)
            true
        }
        event.unicodeChar != 0 && !typed.isISOControl() && !(typed == ' ' && browser.filter.isEmpty()) -> {
            actions.change { it.typed(typed) }
            true
        }
        else -> false
    }
}

/** The path as chips: tap any to go there. The last one is where the browser is. */
@Composable
private fun Crumbs(browser: Browser, open: (String?) -> Unit) {
    val p = LocalPalette.current
    val chips = crumbs(browser.path, browser.home)
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = SIDE),
        horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        if (chips.isEmpty()) Chip("Opening", glyph = Glyph.Home) {}
        chips.forEachIndexed { i, crumb ->
            if (i > 0) Icon(Glyph.ChevronRight, p.faint, size = 12.dp)
            Chip(if (crumb.home) "" else crumb.label, glyph = if (crumb.home) Glyph.Home else null, on = i == chips.lastIndex) { open(crumb.path) }
        }
    }
}

/** Home, the folders sessions already run in, and the two view switches. */
@Composable
private fun Shortcuts(browser: Browser, shortcuts: List<String>, actions: BrowserActions) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = SIDE),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Chip(if (browser.az) "A to Z" else "Recent first", glyph = Glyph.Sort) { actions.change { it.copy(az = !it.az) } }
        Chip(if (browser.hidden) "Hidden shown" else "Hidden off", glyph = Glyph.Eye, on = browser.hidden) { actions.change { it.copy(hidden = !it.hidden) } }
        shortcuts.filter { it != browser.path }.take(6).forEach { folder ->
            Chip(folderOf(folder).ifEmpty { "/" }, glyph = Glyph.Terminal) { actions.open(folder) }
        }
    }
}

@Composable
private fun FolderGrid(browser: Browser, shown: List<com.chuatzeyee.deck.core.RemoteFolder>, enter: (String) -> Unit?, open: (String?) -> Unit) {
    val p = LocalPalette.current
    val up = browser.above()?.takeIf { browser.filter.isEmpty() }?.let { listOf(FolderCell.Up(it)) }.orEmpty()
    val cells = up + shown.map { FolderCell.Folder(it.name, it.git) }
    if (browser.filter.isNotEmpty()) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            T("Showing", 13, color = p.soft, line = 18)
            T(browser.filter, 15, weight = 600, line = 18)
        }
    }
    if (shown.isEmpty() && browser.path != null && !browser.loading) {
        Say(if (browser.filter.isEmpty()) "There are no folders in here." else "No folder here has that in its name.")
    }
    Grid(cells) { index, cell ->
        when (cell) {
            is FolderCell.Up -> Tile(Glyph.Up, "Up", Modifier.weight(1f), about = folderOf(cell.path).ifEmpty { "/" }) { open(cell.path) }
            is FolderCell.Folder -> Tile(
                if (cell.git) Glyph.Branch else Glyph.Folder, cell.name, Modifier.weight(1f),
                about = if (cell.git) "Git project" else null, tint = if (cell.git) p.cool else p.soft,
                selected = browser.filter.isNotEmpty() && index == 0,
            ) { enter(cell.name) }
        }
    }
}

/** What the second page can ask for. */
internal class NameActions(
    val name: (String) -> Unit,
    val claude: (Boolean) -> Unit,
    val folder: () -> Unit,
    val start: () -> Unit,
)

/**
 * Step two: its name, and what starts in it. The name is suggested from the folder and already
 * safe for tmux; the two tiles choose between Claude and a plain shell. Enter starts it.
 */
@Composable
internal fun NamePage(flow: NewFlow, busy: Boolean, error: String?, actions: NameActions) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val p = LocalPalette.current
    Page(
        label = "Sessions, new session 2 of 2",
        head = "Name it and start",
        headSize = 36,
        footer = { Say("Enter starts it.", Modifier.padding(start = SIDE, end = SIDE, top = 12.dp, bottom = 18.dp), size = 13) },
    ) {
        Column(Modifier.padding(start = SIDE, end = SIDE, top = 10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row { Chip(flow.browser.path.orEmpty(), glyph = Glyph.FolderOpen, onClick = actions.folder) }
            BigField(flow.name, actions.name, focus, "Its name", flow.nameError ?: error, actions.start)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(GAP)) {
                Tile(Glyph.Spark, "Claude", Modifier.weight(1f), about = "Starts Claude in it", tint = if (flow.claude) p.cool else p.soft, selected = flow.claude) { actions.claude(true) }
                Tile(Glyph.Terminal, "Just a shell", Modifier.weight(1f), about = "An empty prompt", tint = if (!flow.claude) p.cool else p.soft, selected = !flow.claude) { actions.claude(false) }
            }
            Row { Act(if (busy) "Starting" else "Start", primary = true, enabled = !busy, icon = Glyph.Plus, onClick = actions.start) }
        }
    }
}
