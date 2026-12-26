package com.chuatzeyee.dusk.deck

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.chuatzeyee.dusk.kit.Backdrop
import com.chuatzeyee.dusk.kit.LocalPalette
import com.chuatzeyee.dusk.kit.LocalType
import com.chuatzeyee.dusk.kit.Rule
import com.chuatzeyee.dusk.kit.T

/** The launcher's side margin, in design units. */
internal val SIDE: Dp = 24.dp
/** The air between a page's small bold label and the headline under it. */
internal val LABEL_GAP: Dp = 10.dp

/** The least a thing to tap may measure, in design units, on either side. */
internal val TOUCH: Dp = 40.dp
private const val DISABLED_ALPHA = 0.45f

/** How solid a card is over the wizard's backdrop: enough that its text stays readable on a moving scene. */
internal const val CARD_ALPHA = 0.9f

/** The two ways off a page that every page shows: [back] when there is a previous step or level, [close] always. */
internal class PageNav(val back: (() -> Unit)?, val close: () -> Unit)

/** Provided once by the screen, so no page can forget its way out. */
internal val LocalPageNav = staticCompositionLocalOf { PageNav(back = null, close = {}) }

/**
 * One Spacious page. The top row stays put: Back (when there is somewhere to go back to), the bold
 * label, and Close at the far right. Everything under it scrolls as one whenever it does not fit,
 * which on this phone is most of the time a text field has focus and the system's toolbar takes
 * the bottom of the screen. [footer] sits on the bottom margin when the page fits and simply
 * follows the content when it does not, so it never covers anything.
 */
@Composable
internal fun Page(
    label: String,
    head: String?,
    modifier: Modifier = Modifier,
    aside: String? = null,
    headSize: Int = 44,
    headLines: Int = 1,
    /** Wizard pages sit on the kit's [Backdrop] (the host's dimmed scene, when it provides one); every other page is plain. */
    backdrop: Boolean = false,
    footer: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val p = LocalPalette.current
    Box(modifier.fillMaxSize()) {
        // First in the box, and nothing opaque over the whole page after it.
        if (backdrop) Backdrop() else Box(Modifier.fillMaxSize().background(p.bg))
        Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
            NavRow(label, aside)
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                Column(
                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        if (head != null) Headline(head, headSize, headLines)
                        content()
                    }
                    if (footer != null) Column(Modifier.fillMaxWidth(), content = footer)
                }
            }
        }
    }
}

@Composable
private fun Headline(head: String, size: Int, lines: Int) = T(
    head, size, Modifier.padding(horizontal = SIDE),
    family = LocalType.current.canelaThin, weight = 200, line = (size * 1.1f).toInt(), tracking = -0.015f, maxLines = lines,
)

/** Back, the label, and Close: each of the two a target at least [TOUCH] square. The label's own line keeps about [LABEL_GAP] of air over the headline. */
@Composable
private fun NavRow(label: String, aside: String?) {
    val p = LocalPalette.current
    val nav = LocalPageNav.current
    Row(Modifier.fillMaxWidth().padding(start = SIDE, end = SIDE, top = 6.dp).height(TOUCH), verticalAlignment = Alignment.CenterVertically) {
        nav.back?.let { NavWord("Back", Alignment.CenterStart, Modifier.padding(end = 6.dp), it) }
        T(label, 13, weight = 700, line = 16)
        Box(Modifier.weight(1f))
        if (aside != null) T(aside, 13, Modifier.padding(end = 6.dp), color = p.soft, line = 16)
        NavWord("Close", Alignment.CenterEnd, Modifier, nav.close)
    }
}

/** A word in the top row that is really a button. */
@Composable
internal fun NavWord(text: String, align: Alignment, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.sizeIn(minWidth = TOUCH, minHeight = TOUCH).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = align,
    ) { T(text, 13, color = LocalPalette.current.soft, weight = 600, line = 16) }
}

/** A sentence of body text in the soft colour. */
@Composable
internal fun Say(text: String, modifier: Modifier = Modifier, size: Int = 15, lines: Int = 4) =
    T(text, size, modifier, color = LocalPalette.current.soft, line = (size * 1.45f).toInt(), maxLines = lines)

/** An action as a pill, with an icon when it has one. One [primary] per page: the thing Enter does. */
@Composable
internal fun Act(
    text: String, modifier: Modifier = Modifier, primary: Boolean = false, enabled: Boolean = true, icon: Glyph? = null, onClick: () -> Unit,
) {
    val p = LocalPalette.current
    val ink = if (primary) p.bg else p.ink
    Row(
        modifier
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .clip(CircleShape)
            .background(if (primary) p.ink else Color.Transparent)
            .border(1.dp, if (primary) p.ink else p.line, CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, ink, size = 16.dp)
        T(text, 15, color = ink, weight = 600, line = 20)
    }
}

/** A settings style row: a faint key, the name on the left, its value on the right. */
@Composable
internal fun MenuRow(key: String, name: String, value: String, onClick: () -> Unit) {
    val p = LocalPalette.current
    Rule()
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        T(key, 12, Modifier.width(20.dp), color = p.faint, weight = 600, line = 40)
        T(name, 15, Modifier.weight(1f), line = 40)
        T(value, 15, Modifier.padding(start = 12.dp), color = p.soft, line = 40)
    }
}

/** A small label over a figure, as on the home screen's bottom margin. */
@Composable
internal fun Figure(label: String, value: String, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Column(modifier) {
        T(label, 11, color = p.faint, line = 14)
        T(value, 22, color = p.soft, family = LocalType.current.mono, weight = 200, line = 26)
    }
}

/**
 * Makes a page the place hardware keys land: it takes focus through [requester] and sees every key
 * press before its children do. [onKey] returns whether it used the key.
 */
internal fun Modifier.keys(requester: FocusRequester, onKey: (android.view.KeyEvent) -> Boolean): Modifier =
    focusRequester(requester).focusable().onPreviewKeyEvent { event ->
        event.type == KeyEventType.KeyDown && onKey(event.nativeKeyEvent)
    }

internal fun isEnter(keyCode: Int): Boolean =
    keyCode == android.view.KeyEvent.KEYCODE_ENTER || keyCode == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER
