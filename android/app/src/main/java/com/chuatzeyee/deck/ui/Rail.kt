package com.chuatzeyee.deck.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chuatzeyee.deck.core.Status
import com.chuatzeyee.deck.poll.SessionView

private const val STALE_ALPHA = 0.45f
private val DOT_SIZE = 7.dp
private val DOT_RING_SIZE = 15.dp
private val ROW_RADIUS = 12.dp
private val RAIL_PADDING = PaddingValues(start = 10.dp, end = 10.dp, top = 18.dp, bottom = 10.dp)

/** The dot/status-word color for [status] - [DeckColors.Orange] for the two attention statuses
 * ([statusIsAttention]), [DeckColors.Green] working, [DeckColors.Faint] idle/off. */
fun dotColor(status: Status): Color = when (status) {
    Status.Waiting, Status.Finished -> DeckColors.Orange
    Status.Working -> DeckColors.Green
    Status.Idle -> DeckColors.Faint
    Status.Off -> DeckColors.Faint
}

/** A small filled dot, with a soft 4dp ring at 14% alpha around it when [status] is one of the
 * attention statuses (drawn as a second, larger, translucent circle underneath - never
 * `Modifier.border`, so the ring itself can be translucent rather than an opaque ring line). */
@Composable
private fun StatusDot(status: Status, modifier: Modifier = Modifier) {
    val color = dotColor(status)
    Box(modifier = modifier.size(DOT_RING_SIZE), contentAlignment = Alignment.Center) {
        if (statusIsAttention(status)) {
            Box(Modifier.size(DOT_RING_SIZE).clip(CircleShape).background(color.copy(alpha = 0.14f)))
        }
        Box(Modifier.size(DOT_SIZE).clip(CircleShape).background(color))
    }
}

/**
 * The left rail (≈1/3 of the screen width, capped by the caller at 190dp - set by the caller's
 * modifier, not here): the host name on top (Canela, mute), then one row per live session (status
 * dot + Canela name + status word + jump letter), selected row highlighted [DeckColors.Lift]
 * rounded, no edge line. When [message] is non-null (disconnected, identity-changed, or no tmux
 * sessions on the host) it replaces the list entirely - a dropped link must never keep showing a
 * stale session list. When [stale] (the last poll result is older than ~2 poll intervals) the rows
 * are dimmed under an "updating…" line rather than presented as current.
 */
@Composable
fun Rail(
    hostName: String,
    sessions: List<SessionView>,
    selected: String?,
    letters: Map<String, Char>,
    message: String?,
    stale: Boolean,
    onSelect: (String) -> Unit,
    onLongPress: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize().background(DeckColors.Plane).padding(RAIL_PADDING)) {
        Text(
            text = hostName,
            color = DeckColors.Mute,
            fontFamily = LocalDeckFonts.current.serif,
            fontSize = 15.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
        )
        if (message != null) {
            Text(message, color = DeckColors.Mute, modifier = Modifier.padding(horizontal = 10.dp))
        } else {
            if (stale) {
                Text(
                    "updating…",
                    color = DeckColors.Mute,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
            LazyColumn(modifier = if (stale) Modifier.weight(1f).alpha(STALE_ALPHA) else Modifier.weight(1f)) {
                items(sessions, key = { it.name }) { session ->
                    RailRow(
                        session = session,
                        letter = letters[session.name],
                        isSelected = session.name == selected,
                        onClick = { onSelect(session.name) },
                        onLongClick = { onLongPress(session.name) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RailRow(session: SessionView, letter: Char?, isSelected: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(ROW_RADIUS))
            .background(if (isSelected) DeckColors.Lift else Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
    ) {
        StatusDot(session.status)
        Column(modifier = Modifier.weight(1f).padding(start = 10.dp)) {
            Text(
                text = session.name,
                color = DeckColors.Ink,
                fontFamily = LocalDeckFonts.current.serif,
                fontSize = 17.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = statusWord(session.status),
                color = if (statusIsAttention(session.status)) DeckColors.Orange else DeckColors.Mute,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (letter != null) {
            Text(
                text = letter.toString(),
                color = DeckColors.Faint,
                fontSize = 11.sp,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
    }
}
