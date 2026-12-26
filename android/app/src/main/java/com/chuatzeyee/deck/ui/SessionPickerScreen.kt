package com.chuatzeyee.deck.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.chuatzeyee.deck.core.Host
import com.chuatzeyee.deck.poll.PollResult

private val PICKER_ROW_HEIGHT = 44.dp
private val PICKER_CHOSEN_GAP = 4.dp
private val PICKER_GROUP_GAP = 14.dp
private val PICKER_ROW_RADIUS = 12.dp

/**
 * Mockup "Choose sessions": chosen sessions listed on [DeckColors.Plane] (rounded 12dp, fix round
 * 1 critical/important #2 - the fill was missing from the first pass) with a green tick, Canela
 * name, muted path and a drag grip, then a gap, then unchosen sessions without fill. Reorders the
 * chosen group by long-press drag ([detectDragGesturesAfterLongPress] - no new dependency) or,
 * for TalkBack, each row's "Move up"/"Move down" custom accessibility actions ([moveActionLabels]);
 * both end up calling the same [moved] primitive. Already-chosen sessions come from
 * [Host.sessions] + [PollResult.notAdded] - one absent from this tick's [result] stays checked,
 * marked "(not running)" - see [pickerEntries].
 */
@Composable
fun SessionPickerScreen(
    host: Host,
    result: PollResult?,
    onSave: (hostId: String, names: List<String>) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var entries by remember(result) { mutableStateOf(result?.let { pickerEntries(host.sessions, it) } ?: emptyList()) }
    // Paths come straight from this tick's live views, not from PickerEntry (which carries none) -
    // only a chosen, currently-running session has one; an unchosen/new session's path is never
    // known (Poller.notAdded is names only) - the spec only calls for a path on chosen rows, so
    // that's expected, not a gap.
    val pathByName = remember(result) { result?.views?.associateBy({ it.name }, { it.path }) ?: emptyMap() }

    Column(modifier = modifier.padding(24.dp)) {
        DeckTitle("Sessions on ${host.name}")
        DeckLede("Pick the ones to keep on the rail. Hold and drag to reorder.")
        Spacer(Modifier.height(18.dp))

        when {
            result == null -> Text("Connecting…", color = DeckColors.Mute)
            result.noServer -> Text("No tmux sessions on ${host.name}", color = DeckColors.Mute)
            entries.isEmpty() -> Text("No tmux sessions on ${host.name}", color = DeckColors.Mute)
            else -> PickerList(
                entries = entries,
                pathByName = pathByName,
                onToggle = { name -> entries = entries.map { if (it.name == name) it.copy(checked = !it.checked) else it } },
                onReorderChosen = { from, to ->
                    val chosen = entries.filter { it.checked }
                    val unchosen = entries.filterNot { it.checked }
                    entries = chosen.moved(from, to) + unchosen
                },
                modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            )
        }

        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            DeckPrimaryButton(text = pickerSaveLabel(chosenNames(entries).size), onClick = { onSave(host.id, chosenNames(entries)) })
            DeckTextAction("Back", onClick = onBack)
        }
    }
}

@Composable
private fun PickerList(
    entries: List<PickerEntry>,
    pathByName: Map<String, String>,
    onToggle: (name: String) -> Unit,
    onReorderChosen: (from: Int, to: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val chosen = entries.filter { it.checked }
    val unchosen = entries.filterNot { it.checked }
    Column(modifier = modifier) {
        // key(entry.name): without it, Compose reuses each slot positionally, so after a reorder
        // a slot's entry changes under it - pointerInput(entry.name) then sees its key change
        // mid-gesture and cancels the drag, and the row's remembered drag state stays behind with
        // the slot instead of following the session (fix round 1 critical). Keying on the stable
        // name instead moves the whole row - and its state - to its new slot.
        Column(verticalArrangement = Arrangement.spacedBy(PICKER_CHOSEN_GAP)) {
            chosen.forEachIndexed { index, entry ->
                key(entry.name) {
                    ChosenRow(
                        entry = entry,
                        path = pathByName[entry.name],
                        index = index,
                        lastIndex = chosen.lastIndex,
                        onToggle = { onToggle(entry.name) },
                        onReorderChosen = onReorderChosen,
                    )
                }
            }
        }
        if (chosen.isNotEmpty() && unchosen.isNotEmpty()) {
            Spacer(Modifier.height(PICKER_GROUP_GAP))
        }
        Column(verticalArrangement = Arrangement.spacedBy(PICKER_CHOSEN_GAP)) {
            unchosen.forEach { entry ->
                key(entry.name) {
                    PickerRow(entry = entry, path = null, onToggle = { onToggle(entry.name) })
                }
            }
        }
    }
}

/** A chosen row: Plane-filled, draggable by long-press on the whole row (mirrors the mockup's
 * grip affordance), and exposes "Move up"/"Move down" both as a row menu (I3) and as custom
 * accessibility actions ([moveActionLabels]) so TalkBack users can reorder without touch drag
 * (Review Focus #4). The menu/custom actions read [index]/[lastIndex] directly - a composable's
 * own parameters are already current every recomposition. The drag gesture can't: its
 * `pointerInput` coroutine outlives any single recomposition (see [chosenRowDragModifier]), so it
 * reads [index]/[lastIndex] through [rememberUpdatedState] instead, which is passed down for the
 * same reason - the goal isn't "fresher Int", it's a stable object the gesture can poll. */
@Composable
private fun ChosenRow(
    entry: PickerEntry,
    path: String?,
    index: Int,
    lastIndex: Int,
    onToggle: () -> Unit,
    onReorderChosen: (from: Int, to: Int) -> Unit,
) {
    val indexState = rememberUpdatedState(index)
    val lastIndexState = rememberUpdatedState(lastIndex)
    var dragIndex by remember { mutableStateOf<Int?>(null) }
    var dragOffset by remember { mutableStateOf(0f) }
    val density = LocalDensity.current
    var rowHeightPx by remember { mutableStateOf(with(density) { PICKER_ROW_HEIGHT.toPx() }) }
    val dragging = dragIndex != null
    val dragModifier = chosenRowDragModifier(
        name = entry.name,
        indexOf = { indexState.value },
        lastIndexOf = { lastIndexState.value },
        rowHeightPxOf = { rowHeightPx },
        onReorderChosen = onReorderChosen,
    ) { newIndex, offset ->
        dragIndex = newIndex
        dragOffset = offset
    }
    val moveActions = moveActionLabels(index, lastIndex).map { label ->
        CustomAccessibilityAction(label) {
            onReorderChosen(index, if (label == "Move up") index - 1 else index + 1)
            true
        }
    }

    PickerRow(
        entry = entry,
        path = path,
        // dragIndex != null while a long-press drag is in progress, including the hold-then-release
        // case where it never actually moved: that up event still reaches this toggle untouched
        // (fix round 3, M1 - detectDragGesturesAfterLongPress doesn't consume a motionless release),
        // but PickerRow's own toggle callback runs before ChosenRow's onDragEnd clears dragIndex
        // (pointer input dispatches a release bottom-up), so checking it here still sees the drag.
        onToggle = { if (dragIndex == null) onToggle() },
        grip = true,
        moveActions = moveActions,
        trailing = { ReorderMenu(entry.name, index, lastIndex, onReorderChosen) },
        modifier = dragModifier
            // Measures the row's real rendered height (fix round 4, #3) instead of assuming the
            // PICKER_ROW_HEIGHT constant - letting PickerRow's row grow past it (below) to fit the
            // full 48dp ReorderMenu box means the constant alone would under-measure the pitch.
            .onSizeChanged { rowHeightPx = it.height.toFloat() }
            .zIndex(if (dragging) 1f else 0f)
            .graphicsLayer { translationY = if (dragging) dragOffset else 0f }
            .background(DeckColors.Plane, RoundedCornerShape(PICKER_ROW_RADIUS)),
    )
}

/** The long-press-drag gesture behind [ChosenRow]'s touch reorder. [indexOf]/[lastIndexOf]/
 * [rowHeightPxOf] are getter lambdas over [rememberUpdatedState]/[remember]ed state, not plain
 * values: `Modifier.pointerInput(name)` only relaunches this suspend block (picking up fresh
 * closure values) when [name] changes, and the caller's `key(entry.name)` deliberately keeps that
 * same key stable across a reorder so the row's identity - and this drag - survive it. A plain
 * captured `Int`/`Float` parameter would therefore freeze at whatever it was when the gesture
 * first launched (fix round 4, #1 critical: a row couldn't move more than one slot per drag
 * session, and a drag started after any other reorder moved the wrong row); reading through a
 * getter backed by stable-identity state instead re-reads the live value on every call. [from]
 * additionally tracks the dragged row's own progressing position across one continuous gesture -
 * re-seeded from the live index at [onDragStart], then advanced to `to` after each move - rather
 * than re-deriving it from [indexOf] on every event, since by the second step within one drag the
 * row has already moved out from under that original index. The per-event index math itself is
 * [dragStep], a pure function covered by [SessionPickerLogicTest] instead of only exercised live.
 * [onDragState] reports the in-flight dragged-to index and pixel offset back to the caller (which
 * [remember]s them) so the row can translate itself and [ChosenRow.onToggle]'s guard can see
 * whether a drag is live. */
private fun chosenRowDragModifier(
    name: String,
    indexOf: () -> Int,
    lastIndexOf: () -> Int,
    rowHeightPxOf: () -> Float,
    onReorderChosen: (from: Int, to: Int) -> Unit,
    onDragState: (index: Int?, offset: Float) -> Unit,
): Modifier = Modifier.pointerInput(name) {
    // The 4dp gap between chosen rows (fix round 3, M9); added to the live-measured row height
    // (not a constant - fix round 4, #3) for the actual pixel distance from one row to the next.
    val gapPx = PICKER_CHOSEN_GAP.toPx()
    var dragOffset = 0f
    var from = indexOf()
    detectDragGesturesAfterLongPress(
        onDragStart = {
            from = indexOf()
            dragOffset = 0f
            onDragState(from, 0f)
        },
        onDragEnd = { onDragState(null, 0f).also { dragOffset = 0f } },
        onDragCancel = { onDragState(null, 0f).also { dragOffset = 0f } },
        onDrag = { change, delta ->
            change.consume()
            dragOffset += delta.y
            val stepPx = rowHeightPxOf() + gapPx
            val (to, newOffset) = dragStep(dragOffset, stepPx, from, lastIndexOf())
            dragOffset = newOffset
            if (to != from) {
                onReorderChosen(from, to)
                from = to
            }
            onDragState(to, dragOffset)
        },
    )
}

/** A chosen row's "⋮" reorder menu (fix round 3, I3): a touch/hardware-keyboard-reachable
 * alternative to the long-press drag, offering the same "Move up"/"Move down" as the TalkBack
 * custom actions and calling the same [onReorderChosen]/[moved] primitive. */
@Composable
private fun ReorderMenu(name: String, index: Int, lastIndex: Int, onReorderChosen: (from: Int, to: Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .size(48.dp)
            .clickable(role = Role.Button) { open = true }
            .clearAndSetSemantics { contentDescription = "Reorder $name" },
        contentAlignment = Alignment.Center,
    ) {
        Text("⋮", color = DeckColors.Mute)
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            moveActionLabels(index, lastIndex).forEach { label ->
                DropdownMenuItem(
                    text = { Text(label) },
                    onClick = {
                        open = false
                        onReorderChosen(index, if (label == "Move up") index - 1 else index + 1)
                    },
                )
            }
        }
    }
}

/** One row: tick + Canela name + (if known) path are one merged toggle target - a single TalkBack
 * focus stop carrying [moveActions] - not three (fix round 1 important: actions now live on the
 * toggleable node itself, not the outer row, since that's the node TalkBack actually focuses); the
 * grip is decorative and cleared from the accessibility tree ([clearAndSetSemantics]), redundant
 * with the actions. Tap anywhere in the merged node to flip `checked`. [path] renders muted at the
 * right when known (only for a chosen, currently-running session - see [SessionPickerScreen]'s
 * `pathByName`); a not-running entry shows "(not running)" in that same slot instead (fix round 3,
 * M7 - previously appended to the name itself, where a long name's ellipsis could hide it). [grip]
 * draws the faint drag handle and [trailing] renders [ReorderMenu], chosen rows only. */
@Composable
private fun PickerRow(
    entry: PickerEntry,
    path: String?,
    onToggle: () -> Unit,
    grip: Boolean = false,
    moveActions: List<CustomAccessibilityAction> = emptyList(),
    trailing: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            // heightIn, not height (fix round 4, #3): a fixed 44dp squeezed the chosen row's full
            // 48dp ReorderMenu box down to fit. min, not the old fixed height, lets the row grow to
            // whichever trailing content is tallest instead.
            .heightIn(min = PICKER_ROW_HEIGHT)
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier
                .weight(1f, fill = false)
                .toggleable(value = entry.checked, onValueChange = { onToggle() }, role = Role.Checkbox)
                .semantics(mergeDescendants = true) { if (moveActions.isNotEmpty()) customActions = moveActions },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            DeckTick(checked = entry.checked)
            Text(
                text = entry.name,
                color = if (entry.checked) DeckColors.Ink else DeckColors.Mute,
                fontFamily = LocalDeckFonts.current.serif,
                fontSize = 17.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
        PathOrStatus(path, entry.running)
        if (grip) {
            Text("⋮⋮", color = DeckColors.Faint, fontSize = 14.sp, modifier = Modifier.clearAndSetSemantics {})
        }
        trailing?.invoke()
    }
}

/** The row's trailing muted label: "(not running)" when [running] is false, else [path] (known
 * only for a chosen, currently-running session) if any, else nothing. */
@Composable
private fun PathOrStatus(path: String?, running: Boolean) {
    val text = if (!running) "(not running)" else path ?: return
    Text(
        text = text,
        color = DeckColors.Mute,
        fontSize = 11.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.widthIn(max = 96.dp).let {
            // Cleared, not merged, for a real path only: an empty semantics node contributes
            // nothing to the toggle node's merge, so it simply isn't read out - it's already
            // visible on screen (fix round 1 important). "(not running)" stays un-cleared (fix
            // round 3, M7): unlike the path, it's meaningful state the merged node must announce.
            if (running) it.clearAndSetSemantics {} else it
        },
    )
}
