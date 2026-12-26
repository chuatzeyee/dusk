package com.chuatzeyee.dusk.deck

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.chuatzeyee.deck.core.ExtraKey
import com.chuatzeyee.deck.core.KeyAction
import com.chuatzeyee.deck.core.extraKeyBytes
import com.chuatzeyee.deck.ssh.TerminalState
import com.chuatzeyee.deck.ui.TerminalPane
import com.chuatzeyee.deck.ui.onDeckRootKeyEvent
import com.chuatzeyee.dusk.kit.LocalPalette
import com.chuatzeyee.dusk.kit.LocalType
import com.chuatzeyee.dusk.kit.Rule
import com.chuatzeyee.dusk.kit.T

/** What the open session page needs from Deckie's engine. */
internal class TerminalActions(
    val back: () -> Unit,
    val close: () -> Unit,
    val select: (String) -> Unit,
    val sendRaw: (ByteArray) -> Unit,
    val retry: () -> Unit,
    val scrollStart: () -> Unit,
    val scroll: (up: Boolean, lines: Int) -> Unit,
)

/** How many sessions other than [open] need the user, in words, or `null` when none do. */
internal fun othersLine(rows: List<SessionRow>, open: String): String? = when (val n = rows.count { it.needsYou && it.name != open }) {
    0 -> null
    1 -> "1 more needs you"
    else -> "$n more need you"
}

/**
 * One session, open: a slim header that always shows the way back, then Deckie's own terminal as
 * large as the screen allows. Keys go to the terminal; Deckie's Sym chords still work here (Sym
 * and a session's letter jumps to it, Sym J and Sym K step through them) and Sym B, Sym M or Back
 * return to the list.
 */
@Composable
internal fun OpenSessionPage(name: String, rows: List<SessionRow>, terminal: TerminalState, actions: TerminalActions) {
    val p = LocalPalette.current
    var ctrlArmed by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val attached = terminal is TerminalState.Attached
    val order = rows.map { it.name }
    val letters = rows.mapNotNull { row -> row.letter?.let { it to row.name } }.toMap()
    // Deckie's terminal takes focus itself once attached; until then the page holds it so keys still land here.
    LaunchedEffect(attached) { if (!attached) focus.requestFocus() }

    Column(
        Modifier.fillMaxSize().background(p.bg).systemBarsPadding().imePadding().focusRequester(focus).focusable().onPreviewKeyEvent { event ->
            // Enter is taken only when it does something: trying a dropped terminal again.
            if (terminal is TerminalState.Failed && event.type == KeyEventType.KeyDown && isEnter(event.nativeKeyEvent.keyCode)) {
                actions.retry()
                return@onPreviewKeyEvent true
            }
            onDeckRootKeyEvent(
                event = event, letters = letters, order = order, selected = name, ctrlArmed = ctrlArmed,
                terminalAttached = attached, onSelect = actions.select, onMenu = actions.back,
                onRailShortcut = { if (it == KeyAction.ToggleRail) actions.back() },
                onTerminalInput = {},
                onCtrlByte = { byte -> actions.sendRaw(byteArrayOf(byte)); ctrlArmed = false },
            )
        },
    ) {
        Header(name, othersLine(rows, name), actions.back, actions.close)
        Rule()
        when (terminal) {
            is TerminalState.Attached -> NativeDensity {
                TerminalPane(
                    state = terminal,
                    ctrlArmed = ctrlArmed,
                    onExtraKey = { key: ExtraKey -> actions.sendRaw(extraKeyBytes(key)) },
                    onCtrlToggle = { ctrlArmed = !ctrlArmed },
                    onRetry = actions.retry,
                    onScrollStart = actions.scrollStart,
                    onScroll = actions.scroll,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            TerminalState.Idle, TerminalState.Connecting -> Waiting("Opening $name.", "Back to the list", actions.back)
            is TerminalState.Failed -> Waiting("The terminal for $name dropped. Enter tries again.", "Try again", actions.retry)
        }
    }
}

/** Slim, and never without its two ways out: Back to the list on the left, Close on the right, each a full size target. */
@Composable
private fun Header(name: String, others: String?, onBack: () -> Unit, onClose: () -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().padding(horizontal = SIDE).height(TOUCH), verticalAlignment = Alignment.CenterVertically) {
        NavWord("Back", Alignment.CenterStart, Modifier.padding(end = 6.dp), onBack)
        T(name, 20, Modifier.weight(1f), family = LocalType.current.canela, line = 28, tracking = -0.016f)
        if (others != null) {
            Row(
                Modifier.height(TOUCH).clickable(role = Role.Button, onClickLabel = "Back to the list", onClick = onBack),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(6.dp).background(p.accent, CircleShape))
                T(others, 13, color = p.soft, line = 28)
            }
        }
        NavWord("Close", Alignment.CenterEnd, Modifier.padding(start = 10.dp), onClose)
    }
}

@Composable
private fun Waiting(sentence: String, action: String, onAction: () -> Unit) {
    Column(Modifier.padding(horizontal = SIDE)) {
        Say(sentence, Modifier.padding(top = 16.dp), size = 17)
        Row(Modifier.padding(top = 18.dp)) { Act(action, primary = true, onClick = onAction) }
    }
}

/**
 * Deckie's terminal pane was drawn for the phone's own density, not the launcher's 480 unit
 * canvas. Giving it the real density back keeps its cell size, and so the number of columns Claude
 * gets, the same as in Deckie.
 */
@Composable
private fun NativeDensity(content: @Composable () -> Unit) {
    val resources = LocalContext.current.resources
    val density = remember(resources) { Density(resources.displayMetrics.density, resources.configuration.fontScale) }
    CompositionLocalProvider(LocalDensity provides density, content = content)
}
