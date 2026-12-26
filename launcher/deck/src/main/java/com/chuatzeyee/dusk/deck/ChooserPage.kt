package com.chuatzeyee.dusk.deck

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.dp
import com.chuatzeyee.deck.core.Host
import com.chuatzeyee.deck.core.letterForKeyCode
import com.chuatzeyee.deck.poll.PollResult
import com.chuatzeyee.deck.ui.chosenNames
import com.chuatzeyee.deck.ui.pickerSaveLabel
import com.chuatzeyee.deck.ui.toggleEntry
import com.chuatzeyee.dusk.kit.LocalPalette

/**
 * "Which sessions": every tmux session on the server, each switched on or off for the list. A
 * row's letter switches it, Enter saves.
 */
@Composable
internal fun ChooserPage(host: Host, result: PollResult, onSave: (List<String>) -> Unit) {
    var entries by remember(host.id, result) { mutableStateOf(chooserEntries(host.sessions, result)) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val save = { onSave(chosenNames(entries)) }
    Page(
        label = "Sessions",
        head = "Which sessions",
        aside = host.name,
        modifier = Modifier.keys(focus) { event ->
            val index = letterForKeyCode(event.keyCode)?.let { it - 'a' }
            when {
                isEnter(event.keyCode) -> { save(); true }
                index != null && index in entries.indices -> { entries = toggleEntry(entries, index); true }
                else -> index != null
            }
        },
        footer = { Say("A letter switches a session on or off. Enter saves.", Modifier.padding(start = SIDE, end = SIDE, top = 12.dp, bottom = 20.dp), size = 13) },
    ) {
        if (entries.isEmpty()) {
            Say("There are no tmux sessions on ${host.name} yet. You can start one from the menu.", Modifier.padding(horizontal = SIDE, vertical = 12.dp), size = 17)
        }
        val p = LocalPalette.current
        Column(Modifier.padding(top = 12.dp, start = SIDE, end = SIDE)) {
            Grid(entries) { index, entry ->
                Tile(
                    if (entry.checked) Glyph.Check else Glyph.Terminal, entry.name, Modifier.weight(1f), about = chooserValue(entry),
                    key = if (index < 26) ('A' + index).toString() else "",
                    tint = if (entry.checked) p.cool else p.faint, selected = entry.checked,
                ) { entries = toggleEntry(entries, index) }
            }
            Row(Modifier.padding(top = 14.dp)) { Act(pickerSaveLabel(chosenNames(entries).size), primary = true, icon = Glyph.Check, onClick = save) }
        }
    }
}
