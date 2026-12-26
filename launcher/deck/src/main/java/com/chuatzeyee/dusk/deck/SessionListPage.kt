package com.chuatzeyee.dusk.deck

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.dp
import com.chuatzeyee.deck.core.letterForKeyCode
import com.chuatzeyee.dusk.kit.LocalPalette

/** What the list page can ask for. */
internal class ListActions(
    val open: (String) -> Unit,
    val highlight: (String) -> Unit,
    val quick: (Quick) -> Unit,
    val notice: (NoticeAction) -> Unit,
    val menu: () -> Unit,
    val newSession: () -> Unit,
    val end: (String) -> Unit,
)

/** The grid's cells: a session, or the tile that starts a new one. */
private sealed interface Cell {
    data class Session(val row: SessionRow) : Cell
    data object New : Cell
}

/**
 * The Sessions page, as cards. A headline that states the situation, a strip of figures, then the
 * sessions: the ones asking something first and large, each with its question and its answers as
 * buttons; the rest as a grid of small cards; and a tile that starts a new one. Letters move,
 * digits answer the highlighted card, Enter opens it, plus starts a session. [tick] drives the
 * working mark and comes from the screen's own clock.
 */
@Composable
internal fun SessionListPage(hostName: String, situation: Situation, wanted: String?, note: String?, tick: Int, actions: ListActions) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val rows = (situation as? Situation.Listing)?.rows.orEmpty()
    val current = highlighted(rows, wanted)
    val letters = remember(rows) { rows.mapNotNull { row -> row.letter?.let { it to row.name } }.toMap() }
    val head = when (situation) {
        is Situation.Listing -> headline(rows)
        is Situation.Notice -> situation.head
    }
    Page(
        label = "Sessions",
        head = head,
        aside = hostName,
        modifier = Modifier.keys(focus) { event ->
            when (situation) {
                is Situation.Notice -> onNoticeKey(event.keyCode, situation, actions)
                is Situation.Listing -> onListKey(listAction(event.keyCode, event.unicodeChar, letters), rows, current, actions)
            }
        },
        footer = {
            val hint = when (situation) {
                is Situation.Listing -> hintFor(current)
                is Situation.Notice -> "Enter does that. M opens the menu."
            }
            Footer(note ?: hint, actions.menu)
        },
    ) {
        when (situation) {
            is Situation.Notice -> NoticeBody(situation, actions)
            is Situation.Listing -> Cards(rows, current, tick, actions)
        }
    }
}

private fun onNoticeKey(keyCode: Int, notice: Situation.Notice, actions: ListActions): Boolean = when {
    isEnter(keyCode) -> { actions.notice(notice.action); true }
    keyCode == android.view.KeyEvent.KEYCODE_M -> { actions.menu(); true }
    // Other letters are swallowed, as on the list, so they never reach the home screen's search.
    else -> letterForKeyCode(keyCode) != null
}

private fun onListKey(action: ListAction?, rows: List<SessionRow>, current: SessionRow?, actions: ListActions): Boolean {
    val index = rows.indexOf(current)
    when (action) {
        null -> return false
        is ListAction.Jump -> actions.highlight(action.session)
        ListAction.Next -> rows.getOrNull((index + 1).coerceAtMost(rows.lastIndex))?.let { actions.highlight(it.name) }
        ListAction.Prev -> rows.getOrNull((index - 1).coerceAtLeast(0))?.let { actions.highlight(it.name) }
        ListAction.Open -> current?.let { actions.open(it.name) }
        is ListAction.Answer -> current?.quick?.getOrNull(action.number - 1)?.let(actions.quick)
        ListAction.Menu -> actions.menu()
        ListAction.New -> actions.newSession()
        ListAction.Ignore -> Unit
    }
    return true
}

/** A notice: a large quiet icon for what is going on, one sentence, one button. */
@Composable
private fun NoticeBody(notice: Situation.Notice, actions: ListActions) {
    val p = LocalPalette.current
    Column(Modifier.padding(horizontal = SIDE)) {
        Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Seat(notice.action.scene, p.soft, 52.dp)
            Say(notice.sentence, Modifier.weight(1f), size = 17)
        }
        Row(Modifier.padding(top = 18.dp)) {
            Act(notice.action.label, primary = true, icon = notice.action.icon) { actions.notice(notice.action) }
        }
    }
}

@Composable
private fun Cards(rows: List<SessionRow>, current: SessionRow?, tick: Int, actions: ListActions) {
    val p = LocalPalette.current
    val summary = summaryOf(rows)
    val asking = rows.filter { it.mood == Mood.Asking }
    val cells = rows.filter { it.mood != Mood.Asking }.map { Cell.Session(it) } + Cell.New
    Column(Modifier.padding(start = SIDE, end = SIDE, top = 12.dp), verticalArrangement = Arrangement.spacedBy(GAP)) {
        Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(GAP)) {
            StatTile(Glyph.Terminal, summary.sessions, "Sessions", p.soft)
            StatTile(Glyph.Bell, summary.needYou, "Need you", if (summary.needYou > 0) p.accent else p.faint)
            StatTile(Glyph.Refresh, summary.working, "Working", if (summary.working > 0) p.cool else p.faint)
        }
        asking.forEach { row -> key(row.name) { AskingCard(row, row.name == current?.name, tick, actions) } }
        Grid(cells) { _, cell ->
            when (cell) {
                is Cell.Session -> key(cell.row.name) { SessionCard(cell.row, cell.row.name == current?.name, tick, actions, Modifier.weight(1f)) }
                Cell.New -> NewSessionTile(Modifier.weight(1f), actions.newSession)
            }
        }
    }
}

/** The bottom margin: the key hint (or a passing note) and the way to the menu. */
@Composable
private fun Footer(line: String, onMenu: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = SIDE, end = SIDE, top = 12.dp, bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Say(line, Modifier.weight(1f), size = 13, lines = 2)
        Chip("Menu", glyph = Glyph.More, onClick = onMenu)
    }
}
