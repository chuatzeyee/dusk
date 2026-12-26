package com.chuatzeyee.dusk.deck

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chuatzeyee.dusk.kit.LocalPalette
import com.chuatzeyee.dusk.kit.LocalScale
import com.chuatzeyee.dusk.kit.LocalType
import com.chuatzeyee.dusk.kit.Rule
import com.chuatzeyee.dusk.kit.T

private val LABEL_WIDTH = 96.dp
private const val TEXT_SIZE = 15
private const val TEXT_LINE = 21

/**
 * One form row under a hairline: the label on the left, what the user types on the right, and a
 * sentence underneath when [error] is set. Enter (the key, or the soft keyboard's action) calls
 * [onEnter] on a one line field, so a form can be filled without touching the screen.
 */
@Composable
internal fun Field(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    focus: FocusRequester,
    onEnter: () -> Unit,
    hint: String = "",
    error: String? = null,
    secret: Boolean = false,
    lines: Int = 1,
    mono: Boolean = false,
    last: Boolean = false,
) {
    val p = LocalPalette.current
    val type = LocalType.current
    val single = lines == 1
    Column(Modifier.fillMaxWidth()) {
        Rule()
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.Top) {
            T(label, TEXT_SIZE, Modifier.width(LABEL_WIDTH), color = p.soft, line = TEXT_LINE)
            Box(Modifier.weight(1f)) {
                if (value.isEmpty() && hint.isNotEmpty()) T(hint, TEXT_SIZE, color = p.faint, line = TEXT_LINE)
                BasicTextField(
                    value = value,
                    onValueChange = onChange,
                    modifier = Modifier.fillMaxWidth().focusRequester(focus).onPreviewKeyEvent { event ->
                        if (!single || !isEnter(event.nativeKeyEvent.keyCode)) return@onPreviewKeyEvent false
                        if (event.type == KeyEventType.KeyDown) onEnter()
                        true
                    },
                    singleLine = single,
                    maxLines = lines,
                    cursorBrush = SolidColor(p.accent),
                    visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        keyboardType = if (secret) KeyboardType.Password else KeyboardType.Ascii,
                        imeAction = if (!single) ImeAction.Default else if (last) ImeAction.Done else ImeAction.Next,
                    ),
                    keyboardActions = KeyboardActions(onNext = { onEnter() }, onDone = { onEnter() }),
                    textStyle = TextStyle(
                        color = p.ink,
                        fontFamily = if (mono) type.mono else type.sans,
                        fontSize = (TEXT_SIZE * LocalScale.current).sp,
                        lineHeight = (TEXT_LINE * LocalScale.current).sp,
                    ),
                )
            }
        }
        if (error != null) Say(error, Modifier.padding(start = LABEL_WIDTH, bottom = 8.dp), size = 13, lines = 3)
    }
}
