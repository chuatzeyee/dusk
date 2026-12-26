package com.chuatzeyee.deck.ui

import com.chuatzeyee.deck.core.KeyAction
import com.chuatzeyee.deck.core.Status
import com.chuatzeyee.deck.poll.SessionView
import com.chuatzeyee.deck.watch.RailPrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * The hideable session rail's live visibility (rail-hide brief) for [DeckController] - split out
 * of it for the same reason as [SessionMenuController]/[WatchController]. Applies the pure rules
 * in [RailVisibility] to the Deck screen's key and poll events, and persists both the "Hide list
 * while typing" setting and the rail's own shown/hidden state via [prefs] (brief #6) so they
 * survive the app restarting.
 */
class RailController(private val scope: CoroutineScope, private val prefs: RailPrefs) {

    private val _visible = MutableStateFlow(true)
    /** Whether the rail is (or should be animating to) shown - `true` until the persisted value
     * loads, matching [prefs]' own default. */
    val visible: StateFlow<Boolean> = _visible.asStateFlow()

    /** `true` once the persisted [visible] value has been applied, or superseded by an explicit
     * visibility change (a toggle, an auto-show, terminal input) that raced ahead of it - either
     * way there is no more pending restore to apply later. The Deck screen keys its rail
     * show/hide animation off this so it skips animating the one-time initial restore but still
     * animates every later change normally (fix round 1 minor). */
    private val _restored = MutableStateFlow(false)
    val restored: StateFlow<Boolean> = _restored.asStateFlow()

    /** The "Hide list while typing" setting - the session menu's [DeckToggleRow], default ON.
     * Eagerly started (fix round 1 minor) so [onTerminalInput] always reads the current value even
     * before any Compose collector has subscribed to it. */
    val autoHideEnabled: StateFlow<Boolean> =
        prefs.autoHideEnabled.stateIn(scope, SharingStarted.Eagerly, true)

    /** Every chosen session's status as of the last poll tick reported to [onViews], or `null`
     * when there's nothing valid to diff the next tick against yet - see [autoShowDecision]. */
    private var baseline: Map<String, Status>? = null

    init {
        scope.launch {
            val persisted = prefs.visible.first()
            // Fix round 1 minor: don't clobber a user toggle made before this load completed -
            // `setVisible` already flipped `_restored` to true if that happened.
            if (!_restored.value) _visible.value = persisted
            _restored.value = true
        }
    }

    fun setAutoHideEnabled(enabled: Boolean) {
        scope.launch { prefs.setAutoHideEnabled(enabled) }
    }

    /** Brief #3: hardware keys reaching the terminal, key-row chips, and tapping a question
     * answer all route here. */
    fun onTerminalInput() = setVisible(railAfterTerminalInput(_visible.value, autoHideEnabled.value))

    /** Every recognised Sym-chord (brief #4a), including [KeyAction.ToggleRail] itself - the
     * top bar's rail icon reuses this too, so tapping it and pressing Sym+B behave identically. */
    fun onShortcut(action: KeyAction) = setVisible(railAfterShortcut(_visible.value, action))

    /** A fresh, genuinely live poll result's views (brief #4b): shows the rail on the edge where
     * some session other than [selected] just transitioned into Waiting/Finished. Call only for an
     * actually live, non-noServer [com.chuatzeyee.deck.poll.LinkState.Up] result - anything else
     * (disconnected, reconnecting, or tmux itself gone) should call [resetBaseline] instead, since
     * it carries no fresh session statuses to diff (fix round 1, important #1). */
    fun onViews(views: List<SessionView>, selected: String?) {
        val current = views.associate { it.name to it.status }
        val (show, newBaseline) = autoShowDecision(baseline, current, selected)
        if (show) setVisible(true)
        baseline = newBaseline
    }

    /** Forces the next [onViews] to seed its baseline rather than diff against a stale or empty
     * one - call when leaving the Deck screen, on a host change, and whenever the link isn't a
     * genuinely live [com.chuatzeyee.deck.poll.LinkState.Up] result (fix round 1, important #1). */
    fun resetBaseline() {
        baseline = null
    }

    private fun setVisible(value: Boolean) {
        _restored.value = true // an explicit visibility change always wins over a pending restore
        if (_visible.value == value) return
        _visible.value = value
        scope.launch { prefs.setVisible(value) }
    }
}
