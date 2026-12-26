package com.chuatzeyee.dusk.deck

import android.view.KeyEvent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.dp
import com.chuatzeyee.dusk.kit.LocalType
import com.chuatzeyee.dusk.kit.T

/** Everything a yes or no page says. [detail] is set apart in mono: a key fingerprint. */
internal data class Confirm(
    val head: String,
    val body: String,
    val yes: String,
    val no: String,
    val detail: String? = null,
    val error: String? = null,
    val busy: Boolean = false,
    /** The trust question is part of the wizard and shares its backdrop; the other questions stay plain. */
    val backdrop: Boolean = false,
)

/**
 * A full page question with two answers. Y says yes and N says no; Enter does neither, so a
 * decision about trust or about ending something is never made by a stray key.
 */
@Composable
internal fun ConfirmPage(confirm: Confirm, onYes: () -> Unit, onNo: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Page(
        label = "Sessions",
        head = confirm.head,
        backdrop = confirm.backdrop,
        modifier = Modifier.keys(focus) { event ->
            when (event.keyCode) {
                KeyEvent.KEYCODE_Y -> { if (!confirm.busy) onYes(); true }
                KeyEvent.KEYCODE_N -> { onNo(); true }
                else -> false
            }
        },
    ) {
        Column(Modifier.padding(horizontal = SIDE)) {
            Say(confirm.body, Modifier.padding(top = 12.dp), size = 17, lines = 8)
            if (confirm.detail != null) {
                T(confirm.detail, 13, Modifier.padding(top = 12.dp), family = LocalType.current.mono, weight = 200, line = 19, maxLines = 4)
            }
            if (confirm.error != null) Say(confirm.error, Modifier.padding(top = 12.dp))
            Row(Modifier.padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Act(confirm.yes, primary = true, enabled = !confirm.busy, onClick = onYes)
                Act(confirm.no, onClick = onNo)
            }
            Say("Y for yes, N for no.", Modifier.padding(top = 14.dp, bottom = 22.dp), size = 13)
        }
    }
}
