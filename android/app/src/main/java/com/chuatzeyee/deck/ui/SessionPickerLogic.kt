package com.chuatzeyee.deck.ui

import com.chuatzeyee.deck.poll.PollResult
import kotlin.math.roundToInt

/** One row in the session picker. [running] is false for a chosen session that didn't come back
 * in this tick's live list (fix round 1, important #5) - still checked, shown as "(not running)". */
data class PickerEntry(val name: String, val checked: Boolean, val running: Boolean)

/**
 * Builds the picker's rows: every session in [configuredSessions] (the host's already-chosen
 * sessions, in order) stays checked even if it's temporarily absent from [result] - Save must
 * never silently drop a chosen session just because it wasn't alive on this one poll tick. Any
 * live session [result] reports that isn't already configured is added, unchecked.
 */
fun pickerEntries(configuredSessions: List<String>, result: PollResult): List<PickerEntry> {
    val liveNames = result.views.map { it.name }.toSet()
    val chosen = configuredSessions.distinct()
    val chosenRows = chosen.map { name -> PickerEntry(name, checked = true, running = name in liveNames) }
    val newRows = result.notAdded.filter { it !in chosen }.map { PickerEntry(it, checked = false, running = true) }
    return chosenRows + newRows
}

fun toggleEntry(entries: List<PickerEntry>, index: Int): List<PickerEntry> =
    entries.mapIndexed { i, entry -> if (i == index) entry.copy(checked = !entry.checked) else entry }

fun chosenNames(entries: List<PickerEntry>): List<String> = entries.filter { it.checked }.map { it.name }

/**
 * Moves the element at [from] to sit at [to], shifting everything between them along - the
 * primitive behind both drag reorder and the "Move up"/"Move down" accessibility actions in
 * [SessionPickerScreen]. Always returns a new list (never mutates [this]); either index out of
 * range, or [from] == [to], returns an unchanged copy.
 */
fun <T> List<T>.moved(from: Int, to: Int): List<T> {
    if (from !in indices || to !in indices || from == to) return toList()
    return toMutableList().apply { add(to, removeAt(from)) }
}

/** The footer save button's label: "Show no sessions" / "Show 1 session" / "Show N sessions". */
fun pickerSaveLabel(count: Int): String = when (count) {
    0 -> "Show no sessions"
    1 -> "Show 1 session"
    else -> "Show $count sessions"
}

/**
 * One chosen-row drag gesture's per-event math (fix round 4, #1 - pulled out of
 * `chosenRowDragModifier` so it's covered by a plain unit test instead of only exercised live):
 * given the raw pixel [offsetPx] dragged so far from [from]'s rest position and the row pitch
 * [stepPx], returns the row index that offset now lands on - clamped to `0..[lastIndex]` - paired
 * with the leftover offset once that index's own travel is subtracted back out, so a drag that
 * clamps at an end doesn't leave the row behind its finger when it later reverses.
 */
fun dragStep(offsetPx: Float, stepPx: Float, from: Int, lastIndex: Int): Pair<Int, Float> {
    val shift = (offsetPx / stepPx).roundToInt()
    val to = (from + shift).coerceIn(0, lastIndex)
    return to to offsetPx - (to - from) * stepPx
}

/** Which custom accessibility actions a chosen row at [index] (of [lastIndex], 0-based) should
 * expose - "Move up" unless already first, "Move down" unless already last. Pure, so
 * [SessionPickerScreen]'s TalkBack reorder actions are covered by a plain unit test rather than a
 * Compose UI test harness (this project wires up neither androidTest nor compose-ui-test-junit4). */
fun moveActionLabels(index: Int, lastIndex: Int): List<String> = buildList {
    if (index > 0) add("Move up")
    if (index < lastIndex) add("Move down")
}
