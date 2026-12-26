package com.chuatzeyee.dusk.deck

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.chuatzeyee.dusk.kit.LocalPalette
import com.chuatzeyee.dusk.kit.LocalType
import com.chuatzeyee.dusk.kit.T

private val CARD = RoundedCornerShape(18.dp)
private val ANSWER = RoundedCornerShape(12.dp)

/** How much of the highlighted card is scrolled into view: its name and the start of what it asks. */
private val REACH = 120.dp

/** The status glyph of a session: Cloudberry when it needs the user, Sage when it is at work, quiet otherwise. */
@Composable
internal fun MoodGlyph(mood: Mood, tick: Int, big: Boolean) {
    val p = LocalPalette.current
    val seat = if (big) 34.dp else 28.dp
    when (mood) {
        Mood.Asking -> Seat(Glyph.Bell, p.accent, seat)
        Mood.Finished -> Seat(Glyph.Check, p.accent, seat)
        Mood.Working -> Box(Modifier.size(seat).background(p.cool.copy(alpha = 0.14f), CircleShape), contentAlignment = Alignment.Center) {
            ActivityMark(tick, p.cool, size = seat * 0.78f)
        }
        Mood.Answered -> Seat(Glyph.Check, p.cool, seat)
        Mood.Idle -> Seat(Glyph.Pause, p.soft, seat)
        Mood.Off -> Seat(Glyph.Terminal, p.faint, seat)
    }
}

/** Card chrome shared by both sizes: the panel, the border that marks the highlighted one, and bringing it into view. */
@Composable
private fun CardBox(active: Boolean, modifier: Modifier, onClick: () -> Unit, onClickLabel: String, content: @Composable () -> Unit) {
    val p = LocalPalette.current
    // Only its top part is asked for: asking for a whole card taller than what is left of the screen throws the page to its end.
    val view = remember { BringIntoViewRequester() }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val reach = with(LocalDensity.current) { REACH.toPx() }
    LaunchedEffect(active) {
        if (active && size.height > 0) view.bringIntoView(Rect(0f, 0f, size.width.toFloat(), minOf(size.height.toFloat(), reach)))
    }
    Box(
        modifier
            .bringIntoViewRequester(view)
            .onSizeChanged { size = it }
            .clip(CARD)
            .background(p.panel)
            .border(if (active) 1.5.dp else 1.dp, if (active) p.ink.copy(alpha = 0.6f) else p.line, CARD)
            .clickable(role = Role.Button, onClickLabel = onClickLabel, onClick = onClick),
    ) { content() }
}

/** Where it runs and when it last moved, each behind its small icon. */
@Composable
private fun Meta(row: SessionRow, stacked: Boolean) {
    val p = LocalPalette.current
    val folder = @Composable {
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Glyph.Folder, p.faint, size = 13.dp)
            T(row.folder.ifEmpty { "Home" }, 13, color = p.soft, line = 18)
        }
    }
    val clock = @Composable {
        row.changed?.let {
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Glyph.Clock, p.faint, size = 13.dp)
                T(it, 13, color = p.soft, line = 18)
            }
        }
    }
    if (stacked) Column { folder(); clock() } else Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) { folder(); clock() }
}

/** The two things a highlighted card can do besides answering. */
@Composable
private fun CardActions(row: SessionRow, actions: ListActions, compact: Boolean) {
    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(GAP)) {
        Act("Open", icon = Glyph.Terminal) { actions.open(row.name) }
        Act(if (compact) "End" else "End it", icon = Glyph.Trash) { actions.end(row.name) }
    }
}

/**
 * A session that is asking something: the large card. The question in full, and each numbered
 * answer as a real button. Its digits work on whichever asking card is highlighted.
 */
@Composable
internal fun AskingCard(row: SessionRow, active: Boolean, tick: Int, actions: ListActions) {
    val p = LocalPalette.current
    CardBox(active, Modifier.fillMaxWidth(), { if (active) actions.open(row.name) else actions.highlight(row.name) }, "Show ${row.name}") {
        Column(Modifier.padding(16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                MoodGlyph(row.mood, tick, big = true)
                Column(Modifier.weight(1f)) {
                    T(row.name, 26, family = LocalType.current.canela, line = 30, tracking = -0.016f)
                    Meta(row, stacked = false)
                }
                KeyBadge(row.letter?.uppercase().orEmpty())
            }
            row.ask?.let { Say(it, Modifier.padding(top = 12.dp), lines = 6) }
            Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                row.quick.forEachIndexed { i, quick ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = TOUCH).clip(ANSWER).border(1.dp, p.line, ANSWER)
                            .clickable(role = Role.Button) { actions.quick(quick) }.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        T((i + 1).toString(), 15, Modifier.width(22.dp), color = p.accent.takeIf { active } ?: p.soft, family = LocalType.current.mono, weight = 200, line = 20)
                        T(quick.label, 15, Modifier.weight(1f), weight = 500, line = 20, maxLines = 2)
                    }
                }
            }
            CardActions(row, actions, compact = false)
        }
    }
}

/** Every other session: a small card for the grid. It grows its two actions when highlighted. */
@Composable
internal fun SessionCard(row: SessionRow, active: Boolean, tick: Int, actions: ListActions, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    CardBox(active, modifier, { if (active) actions.open(row.name) else actions.highlight(row.name) }, if (active) "Open ${row.name}" else "Show ${row.name}") {
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                MoodGlyph(row.mood, tick, big = false)
                KeyBadge(row.letter?.uppercase().orEmpty())
            }
            T(row.name, 20, Modifier.padding(top = 8.dp), family = LocalType.current.canela, line = 24, tracking = -0.016f)
            T(row.line, 13, color = if (row.mood == Mood.Working) p.cool else p.soft, line = 18)
            Box(Modifier.padding(top = 4.dp)) { Meta(row, stacked = true) }
            if (active) CardActions(row, actions, compact = true)
        }
    }
}

/** The tile at the end of the grid that starts a new session. */
@Composable
internal fun NewSessionTile(modifier: Modifier, onClick: () -> Unit) {
    val p = LocalPalette.current
    Column(
        modifier.heightIn(min = 112.dp).clip(CARD).border(1.dp, p.line, CARD).clickable(role = Role.Button, onClick = onClick).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Seat(Glyph.Plus, p.ink, 28.dp)
            KeyBadge("+")
        }
        T("New session", 20, family = LocalType.current.canela, line = 24, tracking = -0.016f)
        T("Pick a folder and start", 13, color = p.soft, line = 18)
    }
}

