package com.chuatzeyee.dusk.deck

import android.view.KeyEvent
import com.chuatzeyee.deck.core.letterForKeyCode

/** What one key press means on the session list. */
sealed interface ListAction {
    data class Jump(val session: String) : ListAction
    data object Next : ListAction
    data object Prev : ListAction
    data object Open : ListAction

    /** Quick answer number [number], counted from 1, on the highlighted row. */
    data class Answer(val number: Int) : ListAction
    data object Menu : ListAction

    /** Plus: start a new session. */
    data object New : ListAction

    /** A letter with no session behind it: swallowed, so it never reaches the home screen's search. */
    data object Ignore : ListAction
}

/**
 * Decodes a key on the session list, or `null` for a key the list has no use for. Letters move,
 * digits answer, Enter opens: a digit never moves and a letter never answers, so a slip of the
 * thumb cannot approve something. [unicode] is the character the key produced with its modifiers,
 * which is how the Titan 2's Alt layer digits arrive; [letters] are the rows' jump letters.
 */
fun listAction(keyCode: Int, unicode: Int, letters: Map<Char, String>): ListAction? {
    val typed = unicode.toChar()
    if (typed in '1'..'9') return ListAction.Answer(typed - '0')
    if (typed == '+') return ListAction.New
    return when (keyCode) {
        KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_DPAD_CENTER -> ListAction.Open
        KeyEvent.KEYCODE_DPAD_DOWN -> ListAction.Next
        KeyEvent.KEYCODE_DPAD_UP -> ListAction.Prev
        else -> when (val letter = letterForKeyCode(keyCode)) {
            null -> null
            'j' -> ListAction.Next
            'k' -> ListAction.Prev
            'm' -> ListAction.Menu
            else -> letters[letter]?.let { ListAction.Jump(it) } ?: ListAction.Ignore
        }
    }
}

/** The digit a key produced, 1 to 9, or `null`: how menus and choosers pick a numbered row. */
fun digitOf(unicode: Int): Int? = unicode.toChar().takeIf { it in '1'..'9' }?.let { it - '0' }
