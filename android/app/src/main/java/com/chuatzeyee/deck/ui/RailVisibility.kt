package com.chuatzeyee.deck.ui

import com.chuatzeyee.deck.core.KeyAction
import com.chuatzeyee.deck.core.Status
import com.chuatzeyee.deck.poll.SessionView

/**
 * Pure show/hide rules for the hideable session rail (rail-hide brief) - kept independent of
 * Compose state and [RailController]'s DataStore/StateFlow plumbing so each rule is unit-testable
 * on its own, and exercised by [RailController] against the live key/poll events.
 */

/** Any input reaching the terminal (hardware keys, key-row chips, a tapped question answer) hides
 * the rail while [autoHide] is on; otherwise [visible] is untouched - this never shows the rail
 * back, only [railAfterShortcut] and [newlyNeedingAttention] do that. */
fun railAfterTerminalInput(visible: Boolean, autoHide: Boolean): Boolean = if (autoHide) false else visible

/** A recognised Sym shortcut: [KeyAction.ToggleRail] flips [visible]; jumping to a session,
 * cycling, or opening the menu always shows the rail; an unassigned Sym+letter
 * ([KeyAction.Ignore]) leaves it unchanged. Sym shortcuts never count as typing, so none of these
 * branches ever hide the rail. */
fun railAfterShortcut(visible: Boolean, action: KeyAction): Boolean = when (action) {
    KeyAction.ToggleRail -> !visible
    is KeyAction.Jump, KeyAction.Next, KeyAction.Prev, KeyAction.OpenMenu -> true
    KeyAction.Ignore -> visible
}

/** True iff some session other than [selected] went from a non-attention status (or wasn't
 * present at all in [previous]) to [Status.Waiting]/[Status.Finished] in [current] - an edge, not
 * a level: a session that was already waiting last tick doesn't re-trigger this on every
 * subsequent tick. */
fun newlyNeedingAttention(previous: Map<String, Status>, current: Map<String, Status>, selected: String?): Boolean =
    current.any { (name, status) ->
        name != selected && statusIsAttention(status) && !statusIsAttention(previous[name] ?: Status.Idle)
    }

/** How many chosen sessions other than [selected] currently need the user (brief's header
 * "<n> need you" pill). */
fun othersNeedingYou(views: List<SessionView>, selected: String?): Int =
    views.count { it.name != selected && statusIsAttention(it.status) }

/**
 * Whether a fresh poll observation ([current]) should pop the rail open, and the baseline the
 * *next* call should diff against. [baseline] is `null` exactly when there is nothing valid to
 * compare [current] against yet - app launch, right after [RailController.resetBaseline] (leaving
 * the Deck screen, a host change, a reconnect, or a noServer tick) - in which case this call only
 * *seeds* the baseline from [current] and never shows: without this, a `null`/empty baseline would
 * make every already-waiting session look like a fresh edge and pop a persisted-hidden rail open
 * the moment the app (re)connects (fix round 1, important #1).
 */
fun autoShowDecision(
    baseline: Map<String, Status>?,
    current: Map<String, Status>,
    selected: String?,
): Pair<Boolean, Map<String, Status>> {
    val show = baseline != null && newlyNeedingAttention(baseline, current, selected)
    return show to current
}

/** The header's "<n> need you" pill (fix round 1, important #4): only once the rail is hidden (it's
 * otherwise redundant with the rail itself), the selected session doesn't already need the user
 * (its own status is right there in the header), and there's actually someone to point at. */
fun showNeedsYouPill(railVisible: Boolean, selectedStatus: Status?, othersNeedingYou: Int): Boolean =
    !railVisible && !statusIsAttention(selectedStatus ?: Status.Idle) && othersNeedingYou > 0
