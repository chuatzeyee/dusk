package com.chuatzeyee.dusk.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.chuatzeyee.dusk.kit.LocalPalette
import com.chuatzeyee.dusk.kit.LocalScale
import com.chuatzeyee.dusk.kit.LocalType
import com.chuatzeyee.dusk.kit.Rule
import com.chuatzeyee.dusk.kit.T

/** One search result. [kind] is "App", "Contact" or "Setting". */
class Hit(val title: String, val kind: String, val open: () -> Unit)

private const val MAX_APPS = 4
private const val MAX_OTHERS = 4

@Composable
fun SearchScreen(first: String, hits: List<Hit>, inset: Modifier, onQuery: (String) -> Unit, onWeb: (String) -> Unit, onClose: () -> Unit) {
    val p = LocalPalette.current
    val type = LocalType.current
    // The cursor must start after the character that opened search, or the next key lands before it.
    var field by remember { mutableStateOf(TextFieldValue(first, TextRange(first.length))) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val apps = hits.filter { it.kind == "App" }.take(MAX_APPS)
    val others = hits.filter { it.kind != "App" }.take(MAX_OTHERS)
    // A timer, alarm or note typed on purpose wins over an app that merely happens to match.
    val top = others.firstOrNull { it.kind in listOf("Timer", "Alarm", "Note") } ?: apps.firstOrNull() ?: others.firstOrNull()

    Box(Modifier.fillMaxSize().background(p.bg).then(inset)) {
        Column(Modifier.padding(start = 24.dp, top = 20.dp, end = 24.dp)) {
            T("Search", 13, weight = 700, line = 16)
            BasicTextField(
                field,
                onValueChange = {
                    field = it
                    if (it.text.isEmpty()) onClose() else onQuery(it.text)
                },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp).focusRequester(focus).onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (e.key) {
                        Key.Enter, Key.NumPadEnter -> { if (e.isAltPressed) onWeb(field.text) else top?.open?.invoke(); true }
                        Key.Escape -> { onClose(); true }
                        else -> false
                    }
                },
                singleLine = true,
                cursorBrush = SolidColor(p.accent),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Go),
                textStyle = TextStyle(
                    color = p.ink, fontFamily = type.canelaThin, fontWeight = FontWeight(200),
                    fontSize = (56 * LocalScale.current).sp, letterSpacing = (-0.015f).em,
                ),
            )
            apps.forEachIndexed { i, hit ->
                T(hit.title, 24, Modifier.padding(top = if (i == 0) 10.dp else 0.dp).clickable { hit.open() },
                    color = if (i == 0) p.ink else p.soft, family = type.canela, line = 34, tracking = -0.016f)
            }
            if (apps.isNotEmpty() && others.isNotEmpty()) Rule(Modifier.padding(top = 12.dp, bottom = 8.dp))
            others.forEach { hit ->
                Row(Modifier.fillMaxWidth().clickable { hit.open() }, Arrangement.SpaceBetween) {
                    T(hit.title, 16, Modifier.weight(1f), line = 32)
                    T(hit.kind, 16, color = p.soft, line = 32)
                }
            }
        }
        Column(Modifier.align(Alignment.BottomStart).padding(start = 24.dp, bottom = 22.dp)) {
            T(when { top == null -> "Nothing found"; top.kind in listOf("Timer", "Alarm", "Note") -> "Enter: ${top.title}"; else -> "Enter opens ${top.title}" }, 13, color = p.soft, line = 18)
            T("Try 5m for a timer, alarm 7:30, or a full stop to keep a note", 13, color = p.faint, line = 18)
            T("Alt Enter searches the web", 13, color = p.soft, line = 18)
        }
    }
}
