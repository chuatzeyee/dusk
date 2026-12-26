package com.chuatzeyee.dusk.deck

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chuatzeyee.dusk.kit.LocalPalette
import com.chuatzeyee.dusk.kit.LocalScale
import com.chuatzeyee.dusk.kit.LocalType
import com.chuatzeyee.dusk.kit.Rule
import com.chuatzeyee.dusk.kit.T

private val CARD = RoundedCornerShape(16.dp)
private const val BIG = 24

/**
 * One wizard page: the step label, a headline that is a plain question or instruction, the page's
 * own [content], and on the bottom margin what Enter does.
 */
@Composable
internal fun WizardFrame(label: String, head: String, hint: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Page(
        label = label, head = head, modifier = modifier, headSize = 36, headLines = 2, backdrop = true,
        footer = { Say(hint, Modifier.padding(start = SIDE, end = SIDE, top = 12.dp, bottom = 20.dp), size = 13, lines = 2) },
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = SIDE), content = content)
    }
}

/** A large choice: its key, what it is, and one soft line about it. The recommended one is [filled]. */
@Composable
internal fun Choice(key: String, title: String, about: String, filled: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(CARD)
            .background((if (filled) p.panel else p.bg).copy(alpha = CARD_ALPHA))
            .border(1.dp, p.line, CARD)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        T(key, 15, Modifier.width(26.dp).padding(top = 5.dp), color = p.soft, family = LocalType.current.mono, weight = 200, line = 20)
        Column(Modifier.weight(1f)) {
            T(title, 22, family = LocalType.current.canela, line = 28, tracking = -0.016f)
            Say(about, Modifier.padding(top = 2.dp), size = 13, lines = 2)
        }
    }
}

/** The one thing a page asks for, typed large over a hairline. Enter goes on. */
@Composable
internal fun BigField(value: String, onChange: (String) -> Unit, focus: FocusRequester, hint: String, error: String?, onEnter: () -> Unit) {
    val p = LocalPalette.current
    val scale = LocalScale.current
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
            if (value.isEmpty()) T(hint, BIG, color = p.faint, line = 32)
            BasicTextField(
                value = value,
                onValueChange = onChange,
                modifier = Modifier.fillMaxWidth().focusRequester(focus).onPreviewKeyEvent { event ->
                    if (!isEnter(event.nativeKeyEvent.keyCode)) return@onPreviewKeyEvent false
                    if (event.type == KeyEventType.KeyDown) onEnter()
                    true
                },
                singleLine = true,
                cursorBrush = SolidColor(p.accent),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false,
                    keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next,
                ),
                keyboardActions = KeyboardActions(onNext = { onEnter() }),
                textStyle = TextStyle(color = p.ink, fontFamily = LocalType.current.sans, fontSize = (BIG * scale).sp, lineHeight = (32 * scale).sp),
            )
        }
        Rule()
        if (error != null) Say(error, Modifier.padding(top = 10.dp), lines = 3)
    }
}

/** A line of text set apart in a quiet box: this phone's key, or the command for the server. */
@Composable
internal fun Boxed(text: String, lines: Int) {
    val p = LocalPalette.current
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(p.panel.copy(alpha = CARD_ALPHA)).padding(horizontal = 12.dp, vertical = 10.dp)) {
        T(text, 12, color = p.soft, family = LocalType.current.mono, weight = 200, line = 17, maxLines = lines)
    }
}
