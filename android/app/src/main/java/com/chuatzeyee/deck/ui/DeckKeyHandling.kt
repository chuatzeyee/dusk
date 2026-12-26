package com.chuatzeyee.deck.ui

import android.view.KeyEvent.KEYCODE_BACK
import android.view.KeyEvent.KEYCODE_SYM
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.type
import com.chuatzeyee.deck.core.KeyAction
import com.chuatzeyee.deck.core.ctrlByte
import com.chuatzeyee.deck.core.cycleSession
import com.chuatzeyee.deck.core.keyAction
import com.chuatzeyee.deck.core.letterForKeyCode

/** [DeckScreen]'s whole `onPreviewKeyEvent` entry point: filters out the bare Sym press itself and
 * key-up events, reads this key's [android.view.KeyEvent.isSystem]/[android.view.KeyEvent.isModifierKey]
 * flags (fix round 1, important #2 - needed by [isTypingKey], read here since it's the only
 * Compose-aware caller), then defers to [handleDeckKeyEvent] - split out purely to keep that
 * composable's own body under the size limit (fix round 1, important #6). */
fun onDeckRootKeyEvent(
    event: KeyEvent,
    letters: Map<Char, String>,
    order: List<String>,
    selected: String?,
    ctrlArmed: Boolean,
    terminalAttached: Boolean,
    onSelect: (String) -> Unit,
    onMenu: () -> Unit,
    onRailShortcut: (KeyAction) -> Unit,
    onTerminalInput: () -> Unit,
    onCtrlByte: (Byte) -> Unit,
): Boolean {
    val native = event.nativeKeyEvent
    if (native.keyCode == KEYCODE_SYM) return true
    if (event.type != KeyEventType.KeyDown) return false
    return handleDeckKeyEvent(
        keyCode = native.keyCode,
        meta = native.metaState,
        letters = letters,
        order = order,
        selected = selected,
        ctrlArmed = ctrlArmed,
        isSystemKey = native.isSystem,
        isModifierKey = android.view.KeyEvent.isModifierKey(native.keyCode),
        terminalAttached = terminalAttached,
        onSelect = onSelect,
        onMenu = onMenu,
        onRailShortcut = onRailShortcut,
        onTerminalInput = onTerminalInput,
        onCtrlByte = onCtrlByte,
    )
}

/**
 * Decides what one hardware key press does on the Deck screen root: Sym-chords (R20) first -
 * jump to a session, cycle, open the menu, toggle the rail, or (an unassigned Sym+letter) just
 * consume it and do nothing (fix round 1 minor: never let it fall through and type into the
 * terminal) - then, only if it wasn't a Sym-chord at all, a Ctrl-armed sticky control byte or a
 * plain key headed for the terminal. Every recognised Sym-chord is reported to [onRailShortcut]
 * (rail-hide brief #4a: Sym shortcuts auto-show the rail, or toggle it, but never count as
 * typing); only a key [isTypingKey] agrees actually reaches the terminal is reported to
 * [onTerminalInput] (brief #3 / fix round 1, important #2: typing auto-hides the rail, but Back,
 * volume/system keys, a lone modifier, and anything while the terminal isn't attached don't count
 * as typing). Pure aside from the callbacks it's handed, so it's unit-testable without Compose;
 * the only Compose-aware caller is [onDeckRootKeyEvent]. Returns whether the event was consumed.
 */
fun handleDeckKeyEvent(
    keyCode: Int,
    meta: Int,
    letters: Map<Char, String>,
    order: List<String>,
    selected: String?,
    ctrlArmed: Boolean,
    isSystemKey: Boolean,
    isModifierKey: Boolean,
    terminalAttached: Boolean,
    onSelect: (String) -> Unit,
    onMenu: () -> Unit,
    onRailShortcut: (KeyAction) -> Unit,
    onTerminalInput: () -> Unit,
    onCtrlByte: (Byte) -> Unit,
): Boolean {
    val action = keyAction(keyCode, meta, letters)
    if (action == null) {
        if (isTypingKey(keyCode, isSystemKey, isModifierKey, terminalAttached)) onTerminalInput()
        if (ctrlArmed) {
            val byte = letterForKeyCode(keyCode)?.let(::ctrlByte)
            if (byte != null) {
                onCtrlByte(byte)
                return true
            }
        }
        return false
    }
    onRailShortcut(action)
    when (action) {
        is KeyAction.Jump -> onSelect(action.session)
        KeyAction.Next -> cycleSession(selected, order, forward = true)?.let(onSelect)
        KeyAction.Prev -> cycleSession(selected, order, forward = false)?.let(onSelect)
        KeyAction.OpenMenu -> onMenu()
        KeyAction.ToggleRail, KeyAction.Ignore -> Unit
    }
    return true
}

/**
 * Whether [keyCode] actually reaches the terminal pty as typed input - and so should auto-hide the
 * rail (brief #3). [KEYCODE_BACK] (handled by the activity/back stack, never the pty), a system key
 * ([isSystemKey] - volume, camera, power, …) and a lone modifier ([isModifierKey] - a bare Shift,
 * Alt, Ctrl press on its own) never count, and nothing does while the terminal isn't
 * [com.chuatzeyee.deck.ssh.TerminalState.Attached] (fix round 1, important #2). Pure:
 * [isSystemKey]/[isModifierKey] come from the real [android.view.KeyEvent] - read by
 * [onDeckRootKeyEvent] - so this stays testable with plain booleans, no Android stub needed.
 */
fun isTypingKey(keyCode: Int, isSystemKey: Boolean, isModifierKey: Boolean, terminalAttached: Boolean): Boolean =
    terminalAttached && keyCode != KEYCODE_BACK && !isSystemKey && !isModifierKey
