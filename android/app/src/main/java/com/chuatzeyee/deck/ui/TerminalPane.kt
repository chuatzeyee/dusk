package com.chuatzeyee.deck.ui

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chuatzeyee.deck.core.ExtraKey
import com.chuatzeyee.deck.ssh.TerminalState
import org.connectbot.terminal.Terminal

/** Swipe-to-scroll treats a drag of this many dp as one tmux history row - a fixed estimate (not
 * the emulator's real cell height) is simple and good enough for a touch gesture. */
private val SCROLL_ROW_HEIGHT = 18.dp
private val TERMINAL_RADIUS = 14.dp
private val TERMINAL_SIDE_MARGIN = 12.dp
private val TERMINAL_CONTENT_PADDING_H = 14.dp
private val TERMINAL_CONTENT_PADDING_V = 12.dp
/** Fix round 1: 8 equal chips in the terminal pane's share of a ~480dp-wide screen (rail capped
 * at 1/3) leaves no room for the old 6dp gap / 12dp chip padding - labels wrapped or clipped.
 * See [KeyRowChip] for the arithmetic. */
private val KEY_ROW_GAP = 4.dp
private val KEY_ROW_SIDE_MARGIN = 8.dp
private val KEY_CHIP_PADDING = PaddingValues(horizontal = 2.dp, vertical = 8.dp)
private val KEY_CHIP_FONT_SIZE = 12.sp

/**
 * The right-hand pane (mockup "Main"): the live termlib [Terminal] inset on [DeckColors.Deep] with
 * 14dp corners and 12dp side margins, or a Connecting/Failed placeholder, plus the extra-keys row
 * underneath.
 */
@Composable
fun TerminalPane(
    state: TerminalState,
    ctrlArmed: Boolean,
    onExtraKey: (ExtraKey) -> Unit,
    onCtrlToggle: () -> Unit,
    onRetry: () -> Unit,
    onScrollStart: () -> Unit,
    onScroll: (up: Boolean, lines: Int) -> Unit,
    modifier: Modifier = Modifier,
    /** Shown between the terminal and the extra-keys row - the question panel, when the selected
     * session has a live question. */
    belowTerminal: @Composable () -> Unit = {},
) {
    Column(modifier = modifier.fillMaxSize()) {
        TerminalBody(
            state = state,
            onRetry = onRetry,
            onScrollStart = onScrollStart,
            onScroll = onScroll,
            modifier = Modifier.fillMaxWidth().weight(1f),
        )
        belowTerminal()
        ExtraKeysRow(ctrlArmed = ctrlArmed, onExtraKey = onExtraKey, onCtrlToggle = onCtrlToggle)
    }
}

/** The terminal itself, or its Connecting/Failed placeholder, inset on [DeckColors.Deep]. Owns a
 * [FocusRequester] of its own (distinct from the screen root's, which keeps Sym interception) and
 * claims focus whenever a new [TerminalState.Attached] arrives - termlib never focuses itself on
 * attach, so hardware keys would otherwise go nowhere until the user taps the pane (fix round 1,
 * important #4). */
@Composable
private fun TerminalBody(
    state: TerminalState,
    onRetry: () -> Unit,
    onScrollStart: () -> Unit,
    onScroll: (up: Boolean, lines: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(state) {
        if (state is TerminalState.Attached) runCatching { focusRequester.requestFocus() }
    }
    Box(
        modifier = modifier
            .padding(horizontal = TERMINAL_SIDE_MARGIN)
            .clip(RoundedCornerShape(TERMINAL_RADIUS))
            .background(DeckColors.Deep)
            .pointerInput(onScrollStart, onScroll) {
                detectTerminalScroll(rowPx = SCROLL_ROW_HEIGHT.toPx(), onScrollStart = onScrollStart, onScroll = onScroll)
            }
            .padding(horizontal = TERMINAL_CONTENT_PADDING_H, vertical = TERMINAL_CONTENT_PADDING_V),
    ) {
        when (state) {
            TerminalState.Idle, TerminalState.Connecting ->
                Text("Connecting…", color = DeckColors.Mute, modifier = Modifier.align(Alignment.Center))
            is TerminalState.Failed ->
                Text(
                    state.message,
                    color = DeckColors.Mute,
                    modifier = Modifier.align(Alignment.Center).clickable(onClick = onRetry),
                )
            is TerminalState.Attached -> Terminal(
                terminalEmulator = state.emulator,
                modifier = Modifier.fillMaxSize(),
                keyboardEnabled = true,
                showSoftKeyboard = !hasHardwareKeyboard(),
                focusRequester = focusRequester,
                backgroundColor = DeckColors.Deep,
                foregroundColor = DeckColors.TerminalText,
            )
        }
    }
}

@Composable
private fun hasHardwareKeyboard(): Boolean {
    val configuration = LocalConfiguration.current
    return configuration.keyboard == Configuration.KEYBOARD_QWERTY ||
        configuration.keyboard == Configuration.KEYBOARD_12KEY
}

/** The extra-keys row: `esc ctrl tab ↑ ↓ ← → ⏎`, equal-weight [DeckChip]s - tight [KEY_CHIP_PADDING]
 * and [KEY_CHIP_FONT_SIZE] so all 8 fit the terminal pane's share of a ~480dp-wide screen (fix
 * round 1). Ctrl is sticky - [ctrlArmed] highlights it via [DeckChip]'s `armed` (orange @ 16%
 * alpha) instead of sending a byte of its own; see [com.chuatzeyee.deck.core.ctrlByte]. */
@Composable
private fun ExtraKeysRow(ctrlArmed: Boolean, onExtraKey: (ExtraKey) -> Unit, onCtrlToggle: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = KEY_ROW_SIDE_MARGIN, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(KEY_ROW_GAP),
    ) {
        KeyChip("esc", onClick = { onExtraKey(ExtraKey.Esc) })
        KeyChip("ctrl", onClick = onCtrlToggle, armed = ctrlArmed)
        KeyChip("tab", onClick = { onExtraKey(ExtraKey.Tab) })
        KeyChip("↑", onClick = { onExtraKey(ExtraKey.Up) })
        KeyChip("↓", onClick = { onExtraKey(ExtraKey.Down) })
        KeyChip("←", onClick = { onExtraKey(ExtraKey.Left) })
        KeyChip("→", onClick = { onExtraKey(ExtraKey.Right) })
        KeyChip("⏎", onClick = { onExtraKey(ExtraKey.Enter) })
    }
}

@Composable
private fun RowScope.KeyChip(text: String, onClick: () -> Unit, armed: Boolean = false) {
    DeckChip(
        text,
        onClick = onClick,
        armed = armed,
        modifier = Modifier.weight(1f),
        contentPadding = KEY_CHIP_PADDING,
        fontSize = KEY_CHIP_FONT_SIZE,
    )
}
