package com.chuatzeyee.deck.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chuatzeyee.deck.core.Host

/** One saved host (split out of HostSetupScreen.kt to keep that file under the size limit - fix
 * round 3, M6): Canela name + `user@address` in mute, tapping the row itself opens its Sessions
 * picker (fix round 3, M5 - previously only reachable via the "⋮" menu), and a row menu
 * ("Sessions", "Re-trust" while its server presents a different host key than the pinned one (B5),
 * "Delete") still offers all three - "Sessions" stays there too, as a second path to the same
 * action, since the row tap and the menu are two independent affordances rather than one replacing
 * the other. The last connection error renders underneath, if any. */
@Composable
fun SavedHostRow(
    host: Host,
    error: String?,
    identityChanged: Boolean,
    busy: Boolean,
    onManageSessions: () -> Unit,
    onDelete: () -> Unit,
    onRetrust: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = !busy, onClickLabel = "Open sessions", onClick = onManageSessions, role = Role.Button),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = host.name,
                    color = DeckColors.Ink,
                    fontFamily = LocalDeckFonts.current.serif,
                    fontSize = 17.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${host.user}@${host.address}",
                    color = DeckColors.Mute,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clickable(enabled = !busy, role = Role.Button) { menuOpen = true }
                    // clearAndSetSemantics (fix round 2, minor): without it, the inner "⋮" Text's own
                    // implicit text semantics merge in too, so TalkBack announces both that and this.
                    .clearAndSetSemantics { contentDescription = "Host actions for ${host.name}" },
                contentAlignment = Alignment.Center,
            ) {
                Text(text = "⋮", color = DeckColors.Mute)
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(text = { Text("Sessions") }, onClick = { menuOpen = false; onManageSessions() })
                    if (identityChanged) {
                        DropdownMenuItem(text = { Text("Re-trust") }, onClick = { menuOpen = false; onRetrust() })
                    }
                    DropdownMenuItem(
                        text = { Text("Delete", color = DeckColors.Orange) },
                        onClick = { menuOpen = false; onDelete() },
                    )
                }
            }
        }
        error?.let { Text(it, color = DeckColors.Orange, fontSize = 12.sp) }
    }
}
