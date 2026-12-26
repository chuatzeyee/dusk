package com.chuatzeyee.dusk.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import com.chuatzeyee.dusk.Headline
import com.chuatzeyee.dusk.kit.Backdrop
import com.chuatzeyee.dusk.kit.LocalPalette
import com.chuatzeyee.dusk.kit.LocalType
import com.chuatzeyee.dusk.kit.Rule
import com.chuatzeyee.dusk.kit.T

/** Space between a page's small bold label and the Canela headline under it. */
val LABEL_GAP = 10.dp

/** The frame every plain page shares: a bold label, an optional Canela headline, then the content. */
@Composable
fun Page(label: String, head: String? = null, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier.fillMaxSize().background(LocalPalette.current.bg).padding(start = 24.dp, top = 20.dp, end = 24.dp)) {
        T(label, 13, weight = 700, line = 16)
        if (head != null) T(head, 44, Modifier.padding(top = LABEL_GAP), family = LocalType.current.canelaThin, weight = 200, line = 48, tracking = -0.015f)
        content()
    }
}

@Composable
fun ComingSoon(label: String, head: String, onClose: () -> Unit) = Page(label, head) {
    T("This screen is being built.", 17, Modifier.padding(top = 16.dp), color = LocalPalette.current.soft, line = 24)
    T("Back", 17, Modifier.padding(top = 20.dp).clickable { onClose() }, line = 30)
}

/** Every headline the ticker is carrying, as a list. Tapping one opens it in the browser. */
@Composable
fun NewsScreen(headlines: List<Headline>, open: (String) -> Unit) = Page("News", "Headlines") {
    val p = LocalPalette.current
    if (headlines.isEmpty()) T("No headlines yet. Turn the ticker on in settings, and check the connection.", 15, Modifier.padding(top = 16.dp), color = p.soft, line = 22, maxLines = 3)
    LazyColumn(Modifier.padding(top = 12.dp)) {
        items(headlines) { item ->
            Rule()
            Column(Modifier.fillMaxWidth().clickable(enabled = item.link.isNotEmpty(), onClickLabel = "Read") { open(item.link) }.padding(vertical = 10.dp)) {
                T(item.source.uppercase(), 9, color = p.faint, weight = 700, line = 14, tracking = 0.08f)
                T(item.title, 17, Modifier.padding(top = 2.dp), line = 24, maxLines = 3)
            }
        }
        item { Box(Modifier.size(24.dp)) }
    }
}

private class Card(val head: String, val body: String)

private val CARDS = listOf(
    Card("A quiet\nhome screen", "Dusk shows the time, a few apps as words and a slow moving picture. Everything else stays out of the way."),
    Card("Just type", "Press any letter to search your apps, contacts and settings. Enter opens the top result."),
    Card("Swipe", "Up for all apps. Down for notifications. Left for coding sessions. Right for your home."),
    Card("Hold", "Hold an app to pin, rename or hide it. Hold the home screen for settings. Hold a letter you have given an app to open it."),
    Card("Make it yours", "Scenes, the news ticker, the status line and every gesture can be changed in settings."),
)

/** The first run walkthrough: five cards. Enter, space or a tap moves on; Back goes back one. */
@Composable
fun Walkthrough(isHomeApp: Boolean, makeHomeApp: () -> Unit, done: () -> Unit) {
    val p = LocalPalette.current
    var index by remember { mutableIntStateOf(0) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val last = index == CARDS.lastIndex
    fun next() { if (last) done() else index++ }
    androidx.activity.compose.BackHandler(index > 0) { index-- }
    Backdrop()
    Box(
        Modifier.fillMaxSize().focusRequester(focus).focusable().onPreviewKeyEvent { e ->
            if (e.type != KeyEventType.KeyDown) false
            else when (e.key) {
                Key.Enter, Key.NumPadEnter, Key.Spacebar, Key.DirectionRight -> { next(); true }
                Key.DirectionLeft -> { if (index > 0) index--; true }
                else -> false
            }
        }.clickable(onClickLabel = "Next") { next() }.padding(start = 24.dp, top = 20.dp, end = 24.dp, bottom = 22.dp),
    ) {
        Column {
            T("Welcome, ${index + 1} of ${CARDS.size}", 13, weight = 700, line = 16)
            T(CARDS[index].head, 56, Modifier.padding(top = 14.dp), family = LocalType.current.canelaThin, weight = 200, line = 58, tracking = -0.015f, maxLines = 2)
            T(CARDS[index].body, 19, Modifier.padding(top = 20.dp, end = 40.dp), color = p.soft, line = 28, maxLines = 5)
            if (last) {
                T(if (isHomeApp) "Dusk is your home app" else "Make Dusk the home app", 19,
                    Modifier.padding(top = 24.dp).clickable(enabled = !isHomeApp) { makeHomeApp() }, color = if (isHomeApp) p.soft else p.ink, line = 30)
            }
        }
        Row(Modifier.align(Alignment.BottomStart).fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CARDS.indices.forEach { i -> Box(Modifier.size(6.dp).background(if (i == index) p.ink else p.line, CircleShape)) }
            }
            T(if (last) "Enter to start" else "Enter to continue", 13, color = p.soft, line = 18)
            T(if (last) "" else "Skip", 13, Modifier.clickable(enabled = !last) { done() }, color = p.soft, line = 18)
        }
    }
}
