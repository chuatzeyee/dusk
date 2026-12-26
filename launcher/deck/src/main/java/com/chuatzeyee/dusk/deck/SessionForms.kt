package com.chuatzeyee.dusk.deck

import androidx.compose.foundation.layout.Arrangement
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
import com.chuatzeyee.deck.ui.SessionMenuState

/** "Rename": one field. */
@Composable
internal fun RenamePage(state: SessionMenuState.Rename, busy: Boolean, onRename: (String) -> Unit, onCancel: () -> Unit) {
    var name by remember(state.old) { mutableStateOf(state.old) }
    var nameError by remember { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val rename = {
        nameError = sessionNameError(name.trim())
        if (nameError == null && !busy) onRename(name.trim())
    }
    Page(label = "Sessions", head = "Rename ${state.old}") {
        Column(Modifier.padding(start = SIDE, end = SIDE, top = 12.dp)) {
            Field("New name", name, { name = it; nameError = null }, focus, rename, error = nameError, last = true)
            state.error?.let { Say(calm(it), Modifier.padding(top = 10.dp)) }
            Buttons(if (busy) "Renaming" else "Rename it", busy, rename, onCancel)
        }
    }
}

@Composable
private fun Buttons(primary: String, busy: Boolean, onPrimary: () -> Unit, onCancel: () -> Unit) {
    Row(Modifier.padding(top = 16.dp, bottom = 24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Act(primary, primary = true, enabled = !busy, onClick = onPrimary)
        Act("Cancel", onClick = onCancel)
    }
}
