package com.chuatzeyee.dusk

sealed interface KeyAction {
    data class Type(val char: Char) : KeyAction
    data class Launch(val key: String) : KeyAction
    data object None : KeyAction
}

/**
 * Decides what a letter key on the home screen does. A letter with a shortcut has to wait to see
 * whether it is held (launch) or released (type); a letter without one types at once, and its
 * auto-repeats are dropped so holding it does not fill the search box.
 */
class KeyRouter(private val shortcuts: Map<Char, String>) {
    private val pending = mutableSetOf<Char>()   // a set: two shortcut keys can be down at once on a small keyboard

    fun down(char: Char, repeat: Int, longPress: Boolean): KeyAction {
        val target = shortcuts[char.lowercaseChar()]
            ?: return if (repeat == 0) KeyAction.Type(char) else KeyAction.None
        if (repeat == 0) { pending += char; return KeyAction.None }
        if (longPress && pending.remove(char)) return KeyAction.Launch(target)
        return KeyAction.None
    }

    fun up(char: Char): KeyAction =
        if (pending.remove(char)) KeyAction.Type(char) else KeyAction.None
}
