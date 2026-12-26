package com.chuatzeyee.deck.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.chuatzeyee.deck.poll.SessionView

/** [DeckScreen]'s top bar - split into its own file for the same reason as [Rail]/[TerminalPane]/
 * [QuestionBar] (fix round 1, important #6: keep each composable's own file small).
 *
 * Session name large in Canela (via [DeckTitle]); one line under it in mute ([headerLine]), e.g.
 * "Claude is waiting for you in ~/titan2" - omitted while nothing is selected (disconnected, no
 * sessions yet). Back/menu/rail-toggle are quiet (mute, no fill) icons, per the plan's "no
 * borders", each a 48dp touch target with its own contentDescription (fix round 3, M4) rather than
 * a glyph sized to its text. The rail-toggle icon (rail-hide brief #1) sits right after Back, and
 * - while the rail is hidden - the "<n> need you" pill (#2) appears inline in the title row (fix
 * round 2: never under it - a new line there would change the header's height). */
@Composable
fun TopBar(
    hostName: String,
    selectedView: SessionView?,
    railVisible: Boolean,
    othersNeedingYou: Int,
    onBack: () -> Unit,
    onMenu: () -> Unit,
    onToggleRail: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HeaderGlyph("‹", "Back to hosts", onBack)
        HeaderGlyph(
            // Google Sans has no "⟨"/"⟩" glyphs (fix round 1, important: use glyphs the font has).
            glyph = if (railVisible) "‹" else "›",
            description = if (railVisible) "Hide session list" else "Show session list",
            onClick = onToggleRail,
        )
        Column(modifier = Modifier.weight(1f).padding(horizontal = 8.dp)) {
            // Fix round 1, important #3 / fix round 2: the pill sits inline in this title row
            // instead of a new line below, and the row always reserves a 48dp-min height
            // (regardless of whether the pill is actually present) - so showing/hiding it is a
            // repaint within already-reserved space, never a layout change, and so never resizes
            // the terminal underneath it. Relying on the pill's own min-height alone isn't enough:
            // it only matches the row's height by coincidence when the pill is shown, and leaves
            // the row shorter when it's gone.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                DeckTitle(selectedView?.name ?: hostName, modifier = Modifier.weight(1f, fill = false))
                if (showNeedsYouPill(railVisible, selectedView?.status, othersNeedingYou)) {
                    NeedsYouPill(othersNeedingYou, onToggleRail)
                }
            }
            if (selectedView != null) {
                Text(
                    text = headerLine(selectedView.status, selectedView.path),
                    color = DeckColors.Mute,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        HeaderGlyph("≡", "Session menu", onMenu)
    }
}

/** Brief #2: while the rail is hidden, a small orange dot + "<n> need you" - shown only when some
 * chosen session *other than the selected one* is Waiting/Finished (see [showNeedsYouPill]);
 * tapping it shows the rail. A ≥48dp tap target (fix round 1, minor) via [defaultMinSize] rather
 * than Material3's version-uncertain `minimumInteractiveComponentSize()`. */
@Composable
private fun NeedsYouPill(count: Int, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clickable(onClick = onClick, role = Role.Button),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(DeckColors.Orange),
        )
        Text(
            text = "$count need you",
            color = DeckColors.Orange,
            modifier = Modifier.padding(start = 4.dp),
        )
    }
}

/** One 48dp-square header icon ([glyph]): the touch target the mockup's inline glyph sizing never
 * gave Back/Menu, plus a [description] TalkBack can announce instead of reading the raw glyph
 * character (fix round 3, M4). */
@Composable
private fun HeaderGlyph(glyph: String, description: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clickable(onClick = onClick, role = Role.Button)
            .clearAndSetSemantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(glyph, color = DeckColors.Mute)
    }
}
