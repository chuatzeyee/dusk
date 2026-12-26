package com.chuatzeyee.dusk.deck

import android.view.KeyEvent
import androidx.compose.foundation.layout.Arrangement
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
import com.chuatzeyee.deck.ui.KeyActionState

/** What the key page can ask for. [copy] answers whether the text reached the clipboard. */
internal class KeyPageActions(
    val copy: (String) -> Boolean,
    val share: (String) -> Unit,
    val connect: () -> Unit,
    val makeKey: () -> Unit,
)

/**
 * The one manual step of the by hand path, made as light as it can be: this phone's line in a tidy
 * box, two ways to get it off the phone, the exact command to paste on the server, and one button
 * for when that is done. The key itself was made on the way here without being asked for.
 */
@Composable
internal fun WizardKeyPage(label: String, keyAction: KeyActionState, connecting: Boolean, error: String?, actions: KeyPageActions) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val line = (keyAction as? KeyActionState.Generated)?.publicKeyLine
    var copied by remember(line) { mutableStateOf<String?>(null) }
    val copy = { what: String, text: String -> if (actions.copy(text)) copied = what }
    val keys = Modifier.keys(focus) { event ->
        when {
            line == null -> isEnter(event.keyCode).also { if (it && keyAction is KeyActionState.Failed) actions.makeKey() }
            isEnter(event.keyCode) -> { if (!connecting) actions.connect(); true }
            event.keyCode == KeyEvent.KEYCODE_C -> { copy("line", line); true }
            event.keyCode == KeyEvent.KEYCODE_S -> { actions.share(line); true }
            event.keyCode == KeyEvent.KEYCODE_P -> { copy("command", serverCommand(line)); true }
            else -> false
        }
    }
    val hint = if (line == null) "One moment." else "C copies, S shares, P copies the command. Enter connects."
    WizardFrame(label, "Introduce this phone", hint, keys) {
        when {
            line != null -> Introduce(line, copied, connecting, error, copy, actions)
            keyAction is KeyActionState.Failed -> {
                Say("This phone could not make its key. Try once more.", Modifier.padding(top = 12.dp), size = 17)
                Row(Modifier.padding(top = 20.dp)) { Act("Try again", primary = true, onClick = actions.makeKey) }
            }
            else -> Say("Making a key for this phone.", Modifier.padding(top = 12.dp), size = 17)
        }
    }
}

@Composable
private fun Introduce(
    line: String, copied: String?, connecting: Boolean, error: String?, copy: (String, String) -> Unit, actions: KeyPageActions,
) {
    // A failed try takes the explanation's place, so the button under it never leaves the page.
    Say(
        error ?: "Your server has to be told to accept this phone. Send yourself this line, then add it on the server.",
        Modifier.padding(top = 8.dp, bottom = 12.dp), lines = 3,
    )
    Boxed(line, lines = 2)
    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Act(if (copied == "line") "Copied" else "Copy it") { copy("line", line) }
        Act("Share it") { actions.share(line) }
    }
    Say("On the server, paste this one command. It adds the line for you.", Modifier.padding(top = 16.dp, bottom = 8.dp), lines = 2)
    Boxed(serverCommand(line), lines = 1)
    Row(Modifier.padding(top = 10.dp)) {
        Act(if (copied == "command") "Copied" else "Copy the command") { copy("command", serverCommand(line)) }
    }
    Row(Modifier.padding(top = 16.dp, bottom = 8.dp)) {
        Act(if (connecting) "Connecting" else "I have done that, connect", primary = true, enabled = !connecting, onClick = actions.connect)
    }
}
