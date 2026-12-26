package com.chuatzeyee.dusk.ha

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chuatzeyee.dusk.kit.LocalPalette
import com.chuatzeyee.dusk.kit.LocalScale
import com.chuatzeyee.dusk.kit.LocalType
import com.chuatzeyee.dusk.kit.T
import kotlinx.coroutines.launch

/** The gap every page keeps between its top row (the small bold label) and the headline under it. */
internal val LABEL_GAP = 10.dp
private val INSET = 8.dp

/** Pages with something to do keep the headline small, so the button is in sight even above a keyboard strip. */
private const val STEP_HEADLINE = 34

/**
 * The frame of a one step page. The top row with Back and Close stays put; everything under it is one column that
 * scrolls whenever the page is shorter than its content, so nothing is out of reach at any height. The line saying
 * what Enter does is the last thing in that column, never pinned over it. Down, Up and Tab walk the page.
 */
@Composable
internal fun StepPage(
    label: String, headline: String, sentence: String, warn: Boolean, enterHint: String, note: String = "",
    onBack: (() -> Unit)?, onClose: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val p = LocalPalette.current
    val focus = LocalFocusManager.current
    Column(Modifier.fillMaxSize().onPreviewKeyEvent { walkFocus(focus, it) }) {
        TopRow(label, onBack = onBack, onClose = onClose)
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            T(
                headline, STEP_HEADLINE, Modifier.padding(start = SIDE, end = SIDE, top = LABEL_GAP), family = LocalType.current.canelaThin,
                line = (STEP_HEADLINE * 1.08f).toInt(), tracking = -0.02f, maxLines = 2,
            )
            if (sentence.isNotEmpty()) {
                T(sentence, 15, Modifier.padding(start = SIDE, end = SIDE, top = 4.dp), color = if (warn) p.ink else p.soft, line = 21, maxLines = 4)
            }
            if (note.isNotEmpty()) T(note, 13, Modifier.padding(start = SIDE, end = SIDE, top = 6.dp), color = p.faint, line = 18, maxLines = 4)
            Spacer(Modifier.height(12.dp))
            content()
            if (enterHint.isNotEmpty()) T(enterHint, 13, Modifier.padding(start = SIDE, end = SIDE, top = 10.dp), color = p.soft, line = 18)
        }
    }
}

/**
 * The wizard: one step per page. Every action is something to tap: a large button for the main one, rows for the
 * others, Back and Close in the top row. Pages with a text box keep what is typed here, in memory, until it is sent.
 *
 * @param rest takes the focus when the page has nothing that Enter should press by itself (while searching)
 */
@Composable
internal fun WizardView(w: Wizard, rest: FocusRequester, onBack: () -> Unit, canGoBack: Boolean, onClose: () -> Unit) {
    val s = w.state
    val page = pageOf(s)
    val button = primaryOf(s)
    val rows = rowsOf(s)
    StepPage(
        page.label, page.headline, page.sentence, warn = s.message != null, enterHint = page.enterHint, note = page.note,
        onBack = onBack.takeIf { canGoBack }, onClose = onClose,
    ) {
        key(s.step) {
            when (s.step) {
                WizardStep.FIND -> FindBody(w, s, button, rows, rest)
                WizardStep.ADDRESS -> OneField(w, button, "Address", "homeassistant.local", KeyboardType.Uri, secret = false) { w.submitAddress(it) }
                WizardStep.SIGN_IN -> SignInBody(w, s, button)
                WizardStep.CODE -> OneField(w, button, "Code", "6 digits", KeyboardType.Number, secret = false) { w.submitCode(it) }
                WizardStep.TOKEN -> OneField(w, button, "Access token", "Paste it here", KeyboardType.Password, secret = true) { w.submitToken(it) }
                WizardStep.CONNECTED -> {
                    val first = remember { FocusRequester() }
                    LaunchedEffect(Unit) { first.requestFocus() }
                    if (button != null) BigButton(button.title, button.enabled, first) { w.act(button.action) }
                }
            }
        }
        if (s.step != WizardStep.FIND) rows.forEach { row -> if (row is WizardRow.Action) QuietRow(row.title) { w.activate(row) } }
    }
}

/** Step 1: the homes that were found, the button for the main thing to do, then the quieter rows. */
@Composable
private fun FindBody(w: Wizard, s: WizardState, button: WizardButton?, rows: List<WizardRow>, rest: FocusRequester) {
    val first = remember { FocusRequester() }
    val homes = rows.filterIsInstance<WizardRow.Home>()
    // Enter rests on the button when there is one, on the first home when there are several, and on nothing while
    // the search has found nothing yet. Coming back to this page never chooses anything by itself.
    LaunchedEffect(button?.action, homes.size) { if (button != null || homes.size > 1) first.requestFocus() else rest.requestFocus() }
    homes.forEachIndexed { index, row -> HomeRow(row.found, first.takeIf { button == null && index == 0 }) { w.activate(row) } }
    if (button != null) {
        Spacer(Modifier.height(6.dp))
        BigButton(button.title, button.enabled, first) { w.act(button.action) }
        Spacer(Modifier.height(4.dp))
    }
    rows.filterIsInstance<WizardRow.Action>().forEach { row -> QuietRow(row.title) { w.activate(row) } }
}

/** A page with one box and its button. Enter in the box presses the button. A secret box is emptied as it is sent. */
@Composable
private fun OneField(w: Wizard, button: WizardButton?, label: String, placeholder: String, keyboard: KeyboardType, secret: Boolean, send: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    val box = remember { FocusRequester() }
    LaunchedEffect(Unit) { box.requestFocus() }
    LaunchedEffect(w.state.message) { if (w.state.message != null) box.requestFocus() }
    val submit = { send(text); if (secret) text = "" }
    BigField(label, text, { text = it }, placeholder, box, keyboard, secret = secret, onEnter = submit)
    if (button != null) BigButton(button.title, button.enabled, onClick = submit)
}

/** Name, then password, then the Sign in button. Enter moves from the name to the password, and from there signs in. */
@Composable
private fun SignInBody(w: Wizard, s: WizardState, button: WizardButton?) {
    var name by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val nameBox = remember { FocusRequester() }
    val passwordBox = remember { FocusRequester() }
    LaunchedEffect(Unit) { nameBox.requestFocus() }
    // After a refusal the cursor goes back to where the fix is.
    LaunchedEffect(s.message) { if (s.message != null) (if (name.isBlank()) nameBox else passwordBox).requestFocus() }
    val submit = { w.signIn(name, password); password = "" }
    BigField("Name", name, { name = it }, "Your Home Assistant name", nameBox, KeyboardType.Text) { passwordBox.requestFocus() }
    BigField("Password", password, { password = it }, "Your password", passwordBox, KeyboardType.Password, secret = true, onEnter = submit)
    if (button != null) BigButton(button.title, button.enabled, onClick = submit)
}

/** A home that was found: its name large, its address soft beneath. A whole row to tap. */
@Composable
private fun HomeRow(found: Found, focus: FocusRequester?, onTap: () -> Unit) {
    val p = LocalPalette.current
    var focused by remember { mutableStateOf(false) }
    Column(
        Modifier.padding(horizontal = SIDE - INSET).fillMaxWidth().clip(RoundedCornerShape(10.dp))
            .background(if (focused) p.panel.copy(alpha = PANEL_ALPHA) else Color.Transparent)
            .then(if (focus != null) Modifier.focusRequester(focus) else Modifier)
            .pressable("Choose ${homeTitle(found)}", onFocus = { focused = it }, onClick = onTap)
            .padding(horizontal = INSET, vertical = 6.dp),
    ) {
        T(homeTitle(found), 21, line = 27)
        T(shownAddress(found.base), 14, color = p.soft, line = 19)
    }
}

/** A quieter thing to do: soft text, but still a full row at least 40 units tall. */
@Composable
internal fun QuietRow(title: String, onTap: () -> Unit) {
    val p = LocalPalette.current
    var focused by remember { mutableStateOf(false) }
    Box(
        Modifier.padding(horizontal = SIDE - INSET).fillMaxWidth().defaultMinSize(minHeight = TOUCH).clip(RoundedCornerShape(10.dp))
            .background(if (focused) p.panel.copy(alpha = PANEL_ALPHA) else Color.Transparent)
            .pressable(title, onFocus = { focused = it }, onClick = onTap)
            .padding(horizontal = INSET),
        contentAlignment = Alignment.CenterStart,
    ) {
        T(title, 15, color = if (focused) p.ink else p.soft, line = 21)
    }
}

/**
 * One large text box: a small label, the text, and a line under it that turns to the accent while the box has the
 * focus. When it takes the focus it is scrolled into view. A secret box has a Show or Hide word at its right end;
 * it starts hidden, and a new page starts hidden again.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun BigField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    focus: FocusRequester,
    keyboard: KeyboardType,
    secret: Boolean = false,
    /** Only for drawing a picture of the shown state. On the phone a secret box always starts hidden. */
    startShown: Boolean = false,
    onEnter: () -> Unit,
) {
    val p = LocalPalette.current
    val scope = rememberCoroutineScope()
    val view = remember { BringIntoViewRequester() }
    var focused by remember { mutableStateOf(false) }
    var mask by remember { mutableStateOf(Mask(startShown)) }
    Column(Modifier.padding(start = SIDE, end = SIDE, bottom = 10.dp).bringIntoViewRequester(view)) {
        T(label, 11, color = p.soft, line = 14)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).padding(top = 2.dp, bottom = 4.dp)) {
                if (value.isEmpty()) T(placeholder, 20, color = p.faint, line = 26)
                BasicTextField(
                    value, { onChange(it.filter { ch -> ch != '\n' && ch != '\r' }) },
                    Modifier.fillMaxWidth().focusRequester(focus)
                        .onFocusChanged { state ->
                            focused = state.isFocused
                            if (state.isFocused) scope.launch { view.bringIntoView() }
                        }
                        // Only Enter is taken here. Back, Escape, the arrows and Tab pass through to the page.
                        .onPreviewKeyEvent { e ->
                            val enter = e.key == Key.Enter || e.key == Key.NumPadEnter
                            if (enter && e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) onEnter()
                            enter
                        },
                    singleLine = true,
                    cursorBrush = SolidColor(p.accent),
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = keyboard),
                    visualTransformation = if (secret && !mask.shown) PasswordVisualTransformation() else VisualTransformation.None,
                    textStyle = TextStyle(color = p.ink, fontFamily = LocalType.current.sans, fontSize = (20 * LocalScale.current).sp, lineHeight = (26 * LocalScale.current).sp),
                )
            }
            if (secret) ShowHide(mask) { mask = mask.toggled() }
        }
        Box(Modifier.fillMaxWidth().height(if (focused) 2.dp else 1.dp).background(if (focused) p.accent else p.line))
    }
}

/** The word at the right end of a secret box that shows or hides what was typed. */
@Composable
private fun ShowHide(mask: Mask, onToggle: () -> Unit) {
    val p = LocalPalette.current
    var focused by remember { mutableStateOf(false) }
    Box(
        Modifier.defaultMinSize(minWidth = 48.dp, minHeight = TOUCH).clip(RoundedCornerShape(16.dp))
            .background(if (focused) p.panel.copy(alpha = PANEL_ALPHA) else Color.Transparent)
            .pressable(if (mask.shown) "Hide what is typed" else "Show what is typed", onFocus = { focused = it }, onClick = onToggle)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        T(mask.word, 14, weight = 500, line = 18)
    }
}

/** The address for when away from home: optional, one box, reached from Home settings. */
@Composable
internal fun AwayView(c: HaController, onBack: () -> Unit, onClose: () -> Unit) {
    var address by remember { mutableStateOf(c.prefs.awayAddress) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val message = c.awayMessage
    StepPage(
        label = "Home settings",
        headline = "Address when away",
        sentence = message ?: "Used when the home address does not answer. Leave it empty to remove it.",
        warn = message != null,
        enterHint = "Enter saves",
        onBack = onBack, onClose = onClose,
    ) {
        BigField("Address when away from home", address, { address = it }, "https://", focus, KeyboardType.Uri) { c.saveAway(address) }
        BigButton("Save") { c.saveAway(address) }
    }
}
