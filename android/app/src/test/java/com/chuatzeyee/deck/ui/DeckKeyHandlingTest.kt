package com.chuatzeyee.deck.ui

import android.view.KeyEvent.KEYCODE_A
import android.view.KeyEvent.KEYCODE_BACK
import android.view.KeyEvent.KEYCODE_J
import android.view.KeyEvent.KEYCODE_SHIFT_LEFT
import android.view.KeyEvent.KEYCODE_VOLUME_UP
import android.view.KeyEvent.META_SYM_ON
import com.chuatzeyee.deck.core.KeyAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeckKeyHandlingTest {

    // --- isTypingKey (fix round 1, important #2) ----------------------------------------------

    @Test fun `an ordinary letter with the terminal attached is typing`() =
        assertTrue(isTypingKey(KEYCODE_A, isSystemKey = false, isModifierKey = false, terminalAttached = true))

    @Test fun `nothing counts as typing while the terminal isn't attached`() =
        assertFalse(isTypingKey(KEYCODE_A, isSystemKey = false, isModifierKey = false, terminalAttached = false))

    @Test fun `Back never counts as typing`() =
        assertFalse(isTypingKey(KEYCODE_BACK, isSystemKey = false, isModifierKey = false, terminalAttached = true))

    @Test fun `a system key - volume - never counts as typing`() =
        assertFalse(isTypingKey(KEYCODE_VOLUME_UP, isSystemKey = true, isModifierKey = false, terminalAttached = true))

    @Test fun `a lone modifier - Shift - never counts as typing`() =
        assertFalse(isTypingKey(KEYCODE_SHIFT_LEFT, isSystemKey = false, isModifierKey = true, terminalAttached = true))

    // --- handleDeckKeyEvent routing ----------------------------------------------------------

    private class Recorder {
        var terminalInputCalls = 0
        var ctrlByteSent: Byte? = null
        var railShortcut: KeyAction? = null
    }

    private fun dispatch(
        keyCode: Int,
        meta: Int = 0,
        ctrlArmed: Boolean = false,
        isSystemKey: Boolean = false,
        isModifierKey: Boolean = false,
        terminalAttached: Boolean = true,
        letters: Map<Char, String> = emptyMap(),
    ): Recorder {
        val recorder = Recorder()
        handleDeckKeyEvent(
            keyCode = keyCode,
            meta = meta,
            letters = letters,
            order = emptyList(),
            selected = null,
            ctrlArmed = ctrlArmed,
            isSystemKey = isSystemKey,
            isModifierKey = isModifierKey,
            terminalAttached = terminalAttached,
            onSelect = {},
            onMenu = {},
            onRailShortcut = { recorder.railShortcut = it },
            onTerminalInput = { recorder.terminalInputCalls++ },
            onCtrlByte = { recorder.ctrlByteSent = it },
        )
        return recorder
    }

    @Test fun `a Sym chord never hides - onTerminalInput is never called`() {
        val recorder = dispatch(KEYCODE_J, meta = META_SYM_ON, terminalAttached = true)
        assertEquals(0, recorder.terminalInputCalls)
        assertEquals(KeyAction.Next, recorder.railShortcut)
    }

    @Test fun `a Sym chord never hides even with the terminal detached`() {
        val recorder = dispatch(KEYCODE_J, meta = META_SYM_ON, terminalAttached = false)
        assertEquals(0, recorder.terminalInputCalls)
    }

    @Test fun `a Ctrl-armed letter hides and sends its control byte`() {
        val recorder = dispatch(KEYCODE_A, ctrlArmed = true, terminalAttached = true)
        assertEquals(1, recorder.terminalInputCalls)
        assertEquals(1.toByte(), recorder.ctrlByteSent) // Ctrl-A
    }

    @Test fun `Back doesn't hide`() {
        val recorder = dispatch(KEYCODE_BACK, terminalAttached = true)
        assertEquals(0, recorder.terminalInputCalls)
    }

    @Test fun `a volume key doesn't hide`() {
        val recorder = dispatch(KEYCODE_VOLUME_UP, isSystemKey = true, terminalAttached = true)
        assertEquals(0, recorder.terminalInputCalls)
    }

    @Test fun `a bare Shift doesn't hide`() {
        val recorder = dispatch(KEYCODE_SHIFT_LEFT, isModifierKey = true, terminalAttached = true)
        assertEquals(0, recorder.terminalInputCalls)
    }

    @Test fun `an ordinary letter with the terminal attached hides`() {
        val recorder = dispatch(KEYCODE_A, terminalAttached = true)
        assertEquals(1, recorder.terminalInputCalls)
    }
}
