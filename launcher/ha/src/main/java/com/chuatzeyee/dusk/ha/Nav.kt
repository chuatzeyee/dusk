package com.chuatzeyee.dusk.ha

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.chuatzeyee.dusk.kit.LocalPalette
import com.chuatzeyee.dusk.kit.T

/** The smallest thing a finger is asked to hit, in canvas units. */
internal val TOUCH = 40.dp
internal val SIDE = 24.dp

/** Highlighted rows are see through, so a backdrop behind a page shows and the text still reads. */
internal const val PANEL_ALPHA = 0.78f

/**
 * Makes something a button for fingers and for keys alike: a tap presses it, it can always take the keyboard focus
 * (also right after a touch), Enter or the centre key presses it while it has the focus, and [onFocus] tells the
 * caller so it can draw the highlight. It acts on key down and swallows the matching key up, so the Enter that
 * pressed a button never lands on whatever takes the focus next.
 */
@Composable
internal fun Modifier.pressable(label: String, enabled: Boolean = true, onFocus: (Boolean) -> Unit = {}, onClick: () -> Unit): Modifier {
    val click by rememberUpdatedState(onClick)
    val focusChanged by rememberUpdatedState(onFocus)
    return this
        .onFocusChanged { focusChanged(it.isFocused) }
        .focusable()
        .onKeyEvent { e ->
            val press = e.key == Key.Enter || e.key == Key.NumPadEnter || e.key == Key.DirectionCenter
            if (press && enabled && e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) click()
            press
        }
        .pointerInput(enabled) { detectTapGestures(onTap = { if (enabled) click() }) }
        .semantics {
            role = Role.Button
            if (!enabled) disabled()
            onClick(label) { if (enabled) click(); enabled }
        }
}

/**
 * Down, Up and Tab walk the fields, the button and the rows of a page in order. Answers true only when the focus
 * really moved, so an arrow key that has nowhere to go is left for whoever else wants it.
 */
internal fun walkFocus(focus: FocusManager, e: KeyEvent): Boolean {
    if (e.type != KeyEventType.KeyDown) return false
    return when (e.key) {
        Key.DirectionDown -> focus.moveFocus(FocusDirection.Next)
        Key.DirectionUp -> focus.moveFocus(FocusDirection.Previous)
        Key.Tab -> focus.moveFocus(if (e.isShiftPressed) FocusDirection.Previous else FocusDirection.Next)
        else -> false
    }
}

/**
 * The top row of every page: Back when there is a page before this one, the small bold label, a word in the
 * corner when there is one (the house mode), and Close at the far right, always. Close leaves the whole screen.
 */
@Composable
internal fun TopRow(label: String, corner: String = "", onBack: (() -> Unit)?, onClose: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = SIDE - NAV_INSET, end = SIDE - NAV_INSET, top = 4.dp).height(TOUCH), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) NavWord("Back", "Back to the page before", onBack)
        T(label, 13, Modifier.weight(1f).padding(horizontal = NAV_INSET), weight = 700, line = 16)
        if (corner.isNotEmpty()) T(corner, 13, Modifier.padding(end = 6.dp), color = LocalPalette.current.soft, line = 16)
        NavWord("Close", "Close and go back to the home screen", onClose)
    }
}

private val NAV_INSET = 10.dp

@Composable
private fun NavWord(word: String, says: String, onClick: () -> Unit) {
    val p = LocalPalette.current
    var focused by remember { mutableStateOf(false) }
    Box(
        Modifier.defaultMinSize(minWidth = 44.dp, minHeight = TOUCH).clip(RoundedCornerShape(20.dp))
            .background(if (focused) p.panel.copy(alpha = PANEL_ALPHA) else Color.Transparent)
            .pressable(says, onFocus = { focused = it }, onClick = onClick)
            .padding(horizontal = NAV_INSET),
        contentAlignment = Alignment.Center,
    ) {
        T(word, 14, weight = 500, line = 18)
    }
}

/** The large button of a page: a pill at least 44 units tall, in the accent while it has the keyboard focus. */
@Composable
internal fun BigButton(title: String, enabled: Boolean = true, focus: FocusRequester = remember { FocusRequester() }, onClick: () -> Unit) {
    val p = LocalPalette.current
    var focused by remember { mutableStateOf(false) }
    val fill = when {
        !enabled -> p.panel.copy(alpha = PANEL_ALPHA)
        focused -> p.accent
        else -> p.ink
    }
    Box(
        Modifier.padding(horizontal = SIDE).fillMaxWidth().height(44.dp).clip(RoundedCornerShape(22.dp)).background(fill)
            .focusRequester(focus).pressable(title, enabled, onFocus = { focused = it }, onClick = onClick)
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        T(title, 17, color = if (enabled) p.bg else p.soft, weight = 600, line = 22)
    }
}
