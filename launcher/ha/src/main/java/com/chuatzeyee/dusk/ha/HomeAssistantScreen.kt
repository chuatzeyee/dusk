package com.chuatzeyee.dusk.ha

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.chuatzeyee.dusk.kit.Backdrop
import com.chuatzeyee.dusk.kit.LocalPalette

/**
 * The Home Assistant screen, full size. It keeps its own pages (overview, a room, lists, settings, setup) and its own
 * Back: Back closes an open row, then clears what was typed, then goes up a page, and at the top calls [onClose].
 *
 * It talks to the server only while the hosting activity is resumed, and stops when the screen leaves or is hidden.
 * Draw it inside the launcher's design canvas with the palette and type provided, like every other Dusk screen.
 */
@Composable
fun HomeAssistantScreen(onClose: () -> Unit) {
    val appContext = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val controller = remember {
        val lan = AndroidLan(appContext)
        HaController(HaStore(appContext), scope, transport = lan.transport(), lan = lan, probe = lan::probeTransport)
    }
    LaunchedEffect(controller) { controller.start() }

    val owner = LocalLifecycleOwner.current
    val session = controller.session
    LaunchedEffect(session, owner) {
        if (session != null) owner.repeatOnLifecycle(Lifecycle.State.RESUMED) { controller.watch(session) }
    }

    // Hardware Back always does one thing: one level up, or out of the screen. It is never swallowed.
    BackHandler { if (!controller.back()) onClose() }
    ScreenBody(controller, onClose)
}

/**
 * The screen for a given [controller]: the background, the keys, and the page it is on. Every page draws Back and
 * Close in its top row, so there is always a way out that does not depend on a key.
 */
@Composable
internal fun ScreenBody(controller: HaController, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    val page = controller.page
    val wizard = controller.wizard
    // List pages listen for keys at the root. Pages with boxes and buttons hold the focus themselves.
    val listPage = controller.ready && page != Page.Away && page != Page.Setup
    LaunchedEffect(listPage, page) { if (listPage) focus.requestFocus() }
    val back = { if (!controller.back()) onClose() }

    Box(
        Modifier.fillMaxSize().focusRequester(focus).focusable()
            .onPreviewKeyEvent { e ->
                when {
                    // Escape is Back, on every page, before anything else can take it.
                    e.key == Key.Escape -> { if (e.type == KeyEventType.KeyDown) back(); true }
                    listPage -> handleKey(controller, e)
                    else -> false
                }
            }
            // On a wizard page an Enter that no box, button or row wanted presses the page's large button.
            .onKeyEvent { e ->
                val enter = e.key == Key.Enter || e.key == Key.NumPadEnter
                if (enter && wizard != null && page == Page.Setup && e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) wizard.enter()
                enter && wizard != null && page == Page.Setup
            },
    ) {
        // The wizard's pages sit on the host's backdrop (a dimmed live scene when the host has one). Every other
        // page keeps the plain background.
        val onWizard = controller.ready && page == Page.Setup
        if (onWizard) Backdrop() else Box(Modifier.fillMaxSize().background(LocalPalette.current.bg))
        Box(Modifier.fillMaxSize().systemBarsPadding()) {
            when {
                !controller.ready -> Unit
                page == Page.Away -> AwayView(controller, back, onClose)
                page == Page.Setup -> wizard?.let { WizardView(it, focus, back, controller.canGoBack, onClose) }
                page is Page.Camera -> CameraView(controller, page, back, onClose)
                controller.tiled -> DashView(controller, back, onClose)
                else -> ListView(controller, back, onClose)
            }
        }
    }
}

/**
 * Keyboard first: letters and digits filter, Enter acts on the highlighted row, Shift Enter (or Alt Enter) opens its
 * pin and hide choices, the arrows move, and while a row is open a digit picks one of its controls.
 * On the setup page the text boxes get every key.
 */
private fun handleKey(c: HaController, e: KeyEvent): Boolean {
    if (e.type != KeyEventType.KeyDown) return false
    val repeated = e.nativeKeyEvent.repeatCount > 0
    when (e.key) {
        // A key is only taken when it did something. Back and Home are never looked at here.
        Key.DirectionDown -> if (!c.move(1)) return false
        Key.DirectionUp -> if (!c.move(-1)) return false
        Key.Tab -> if (!c.move(if (e.isShiftPressed) -1 else 1)) return false
        Key.DirectionLeft -> if (c.opened != null) c.moveControl(-1) else return false
        Key.DirectionRight -> if (c.opened != null) c.moveControl(1) else return false
        // Holding Enter must not switch a lamp on and off over and over.
        Key.Enter, Key.NumPadEnter -> if (!repeated) { if (e.isShiftPressed || e.isAltPressed) c.more() else c.enter() }
        Key.Backspace -> if (!c.erase()) return false
        else -> {
            if (e.isCtrlPressed || e.isMetaPressed) return false
            val ch = e.utf16CodePoint.toChar()
            when {
                ch.isDigit() && !repeated && c.digit(ch - '0') -> Unit
                ch.isLetterOrDigit() || ch == ' ' -> c.type(ch)
                else -> return false
            }
        }
    }
    return true
}

