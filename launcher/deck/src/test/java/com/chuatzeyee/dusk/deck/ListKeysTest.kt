package com.chuatzeyee.dusk.deck

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ListKeysTest {
    private val letters = mapOf('a' to "api", 'w' to "web")

    @Test
    fun `a session's letter jumps to it`() {
        assertEquals(ListAction.Jump("api"), listAction(KeyEvent.KEYCODE_A, 'a'.code, letters))
        assertEquals(ListAction.Jump("web"), listAction(KeyEvent.KEYCODE_W, 'W'.code, letters))
    }

    @Test
    fun `J and K and the arrows move, M opens the menu, Enter opens`() {
        assertEquals(ListAction.Next, listAction(KeyEvent.KEYCODE_J, 'j'.code, letters))
        assertEquals(ListAction.Prev, listAction(KeyEvent.KEYCODE_K, 'k'.code, letters))
        assertEquals(ListAction.Next, listAction(KeyEvent.KEYCODE_DPAD_DOWN, 0, letters))
        assertEquals(ListAction.Prev, listAction(KeyEvent.KEYCODE_DPAD_UP, 0, letters))
        assertEquals(ListAction.Menu, listAction(KeyEvent.KEYCODE_M, 'm'.code, letters))
        assertEquals(ListAction.Open, listAction(KeyEvent.KEYCODE_ENTER, '\n'.code, letters))
        assertEquals(ListAction.Open, listAction(KeyEvent.KEYCODE_NUMPAD_ENTER, 0, letters))
    }

    @Test
    fun `a digit answers, from the number row or from the Alt layer of a letter key`() {
        assertEquals(ListAction.Answer(2), listAction(KeyEvent.KEYCODE_2, '2'.code, letters))
        assertEquals(ListAction.Answer(1), listAction(KeyEvent.KEYCODE_W, '1'.code, letters))
        assertEquals(ListAction.Answer(9), listAction(KeyEvent.KEYCODE_A, '9'.code, letters))
    }

    @Test
    fun `plus starts a new session`() {
        assertEquals(ListAction.New, listAction(KeyEvent.KEYCODE_PLUS, '+'.code, letters))
        assertEquals(ListAction.New, listAction(KeyEvent.KEYCODE_O, '+'.code, letters))
    }

    @Test
    fun `zero and other keys are not the list's`() {
        assertNull(listAction(KeyEvent.KEYCODE_0, '0'.code, letters))
        assertNull(listAction(KeyEvent.KEYCODE_SPACE, ' '.code, letters))
        assertNull(listAction(KeyEvent.KEYCODE_BACK, 0, letters))
        assertNull(listAction(KeyEvent.KEYCODE_VOLUME_UP, 0, letters))
    }

    @Test
    fun `a letter with no session is swallowed, never passed on`() {
        assertEquals(ListAction.Ignore, listAction(KeyEvent.KEYCODE_Z, 'z'.code, letters))
    }

    @Test
    fun `menu digits`() {
        assertEquals(3, digitOf('3'.code))
        assertNull(digitOf('0'.code))
        assertNull(digitOf('a'.code))
        assertNull(digitOf(0))
    }
}
