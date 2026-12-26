package com.chuatzeyee.deck.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.chuatzeyee.deck.core.ExtraKey
import com.chuatzeyee.deck.core.Host
import com.chuatzeyee.deck.core.KeyAction
import com.chuatzeyee.deck.core.Question
import com.chuatzeyee.deck.core.extraKeyBytes
import com.chuatzeyee.deck.core.railLetters
import com.chuatzeyee.deck.poll.LinkState
import com.chuatzeyee.deck.poll.SessionView
import com.chuatzeyee.deck.ssh.TerminalState
import kotlinx.coroutines.delay

/**
 * Mockup "Main": a top bar (session name + [headerLine], back, menu), the [Rail] (≈1/3 width)
 * beside the live [TerminalPane], and the [QuestionBar] under the terminal when the selected
 * session has one. Hardware Sym-chords (R20) are intercepted here, at the screen root, via
 * [Modifier.onPreviewKeyEvent] - before they ever reach the terminal. Key decoding itself lives in
 * [handleDeckKeyEvent] and the rail/terminal row in [DeckBody] (fix round 1, important #6: keep
 * this composable's own body small).
 */
@Composable
fun DeckScreen(
    host: Host,
    link: LinkState,
    selected: String?,
    terminalState: TerminalState,
    answerRefusal: String?,
    answerInFlight: Boolean,
    staleAfterMs: Long,
    menuState: SessionMenuState,
    menuActions: SessionMenuActions,
    actionInFlight: Boolean,
    railVisible: Boolean,
    railRestored: Boolean,
    railAutoHideEnabled: Boolean,
    onSetRailAutoHideEnabled: (Boolean) -> Unit,
    onRailShortcut: (KeyAction) -> Unit,
    onTerminalInput: () -> Unit,
    onSelect: (String) -> Unit,
    onBack: () -> Unit,
    onSendRaw: (ByteArray) -> Unit,
    onRetryTerminal: () -> Unit,
    onScrollStart: () -> Unit,
    onScroll: (up: Boolean, lines: Int) -> Unit,
    onAnswer: (Question, Int) -> Unit,
    onClearAnswerRefusal: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val (views, order, letters, letterOf, railMessage, selectedView) =
        rememberDeckDerived(link, host.name, host.sessions, selected)
    val stale = rememberStale(link, staleAfterMs)
    var ctrlArmed by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    val terminalAttached = terminalState is TerminalState.Attached
    DeckScreenEffects(selected, views, answerRefusal, terminalAttached, focusRequester, onSelect, onClearAnswerRefusal)

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .focusRequester(focusRequester)
                .focusable()
                .onPreviewKeyEvent { event ->
                    onDeckRootKeyEvent(
                        event, letters, order, selected, ctrlArmed, terminalAttached, onSelect,
                        menuActions.onOpen, onRailShortcut, onTerminalInput,
                    ) { byte ->
                        onSendRaw(byteArrayOf(byte))
                        ctrlArmed = false
                    }
                },
        ) {
            TopBar(
                hostName = host.name,
                selectedView = selectedView,
                railVisible = railVisible,
                othersNeedingYou = othersNeedingYou(views, selected),
                onBack = onBack,
                onMenu = menuActions.onOpen,
                onToggleRail = { onRailShortcut(KeyAction.ToggleRail) },
            )
            DeckBody(
                modifier = Modifier.weight(1f),
                hostName = host.name,
                views = views,
                selected = selected,
                letterOf = letterOf,
                railMessage = railMessage,
                stale = stale,
                railVisible = railVisible,
                railRestored = railRestored,
                selectedView = selectedView,
                terminalState = terminalState,
                ctrlArmed = ctrlArmed,
                onSelect = onSelect,
                onLongPress = menuActions.onOpenFor,
                onSendRaw = onSendRaw,
                onCtrlToggle = { onTerminalInput(); ctrlArmed = !ctrlArmed },
                onRetryTerminal = onRetryTerminal,
                onScrollStart = onScrollStart,
                onScroll = onScroll,
                answerInFlight = answerInFlight,
                onAnswer = onAnswer,
                onTerminalInput = onTerminalInput,
            )
        }

        answerRefusal?.let { reason -> AnswerRefusalBanner(reason, Modifier.align(Alignment.BottomCenter)) }
        SessionMenu(
            state = menuState,
            sessions = order,
            actionInFlight = actionInFlight,
            autoHideRailEnabled = railAutoHideEnabled,
            onSetAutoHideRailEnabled = onSetRailAutoHideEnabled,
            onNewSession = menuActions.onNewSessionRequest,
            onRenameRequest = menuActions.onRenameRequest,
            onKillRequest = menuActions.onKillRequest,
            onDismiss = menuActions.onDismiss,
            onCreate = menuActions.onCreate,
            onRename = menuActions.onRename,
            onKill = menuActions.onKill,
        )
    }
}

/** The derived, [remember]-cached values [DeckScreen] needs from [link]/[selected] - pulled out of
 * that composable's own body to keep it under the size limit (fix round 1, important #6). */
private data class DeckDerived(
    val views: List<SessionView>,
    val order: List<String>,
    val letters: Map<Char, String>,
    val letterOf: Map<String, Char>,
    val railMessage: String?,
    val selectedView: SessionView?,
)

@Composable
private fun rememberDeckDerived(link: LinkState, hostName: String, chosen: List<String>, selected: String?): DeckDerived {
    val views = (link as? LinkState.Up)?.result?.views ?: emptyList()
    val order = remember(views) { views.map { it.name } }
    // B6: letters come from the user's chosen order, not the status-sorted rail, so a session keeps
    // its letter when it changes status; only sessions actually on the rail are jump targets.
    val letters = remember(chosen, order) { railLetters(chosen, order) }
    val letterOf = remember(letters) { letters.entries.associate { (letter, name) -> name to letter } }
    val railMessage = remember(link, hostName) { railMessage(link, hostName) }
    val selectedView = views.firstOrNull { it.name == selected }
    return DeckDerived(views, order, letters, letterOf, railMessage, selectedView)
}

/** True once [link]'s [LinkState.Up] result is older than [staleAfterMs] - re-checked every
 * second, but only changes (and so only recomposes) when staleness actually flips. */
@Composable
private fun rememberStale(link: LinkState, staleAfterMs: Long): Boolean {
    val stale by produceState(initialValue = false, link, staleAfterMs) {
        while (true) {
            value = isStale(link, System.currentTimeMillis(), staleAfterMs)
            delay(1_000)
        }
    }
    return stale
}

/** [DeckScreen]'s three `LaunchedEffect`s, bundled into one call for the same reason as
 * [rememberDeckDerived]: claim focus whenever the terminal isn't attached (so Sym shortcuts keep
 * working after it drops), default-select the first session when none is picked
 * yet, and auto-clear a transient [answerRefusal] after a few seconds. */
@Composable
private fun DeckScreenEffects(
    selected: String?,
    views: List<SessionView>,
    answerRefusal: String?,
    terminalAttached: Boolean,
    focusRequester: FocusRequester,
    onSelect: (String) -> Unit,
    onClearAnswerRefusal: () -> Unit,
) {
    LaunchedEffect(terminalAttached) { if (!terminalAttached) focusRequester.requestFocus() }
    LaunchedEffect(selected, views.isNotEmpty()) {
        if (selected == null) views.firstOrNull()?.let { onSelect(it.name) }
    }
    LaunchedEffect(answerRefusal) {
        if (answerRefusal != null) {
            delay(3_000)
            onClearAnswerRefusal()
        }
    }
}

@Composable
private fun AnswerRefusalBanner(reason: String, modifier: Modifier = Modifier) {
    Text(
        text = reason,
        color = DeckColors.Ink,
        modifier = modifier
            .padding(16.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(DeckColors.Lift)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    )
}

/** The rail's width: ≈1/3 of the screen, capped at [RAIL_MAX_WIDTH] on a larger/wider device.
 * Computed from [BoxWithConstraints]'s `maxWidth` (fix round 1: `fillMaxWidth(fraction).widthIn(max
 * = …)` doesn't reliably cap an already-exact width once the fraction exceeds it - an explicit
 * `width(min(maxWidth/3, 190dp))` does). */
private const val RAIL_WIDTH_FRACTION = 1f / 3f
private val RAIL_MAX_WIDTH = 190.dp

/** The [Rail] (≈1/3 width, max 190dp) beside the live [TerminalPane] - split out of [DeckScreen]
 * so that composable's own body stays under the size limit (fix round 1, important #6). */
@Composable
private fun DeckBody(
    hostName: String,
    views: List<SessionView>,
    selected: String?,
    letterOf: Map<String, Char>,
    railMessage: String?,
    stale: Boolean,
    railVisible: Boolean,
    railRestored: Boolean,
    selectedView: SessionView?,
    terminalState: TerminalState,
    ctrlArmed: Boolean,
    onSelect: (String) -> Unit,
    onLongPress: (String) -> Unit,
    onSendRaw: (ByteArray) -> Unit,
    onCtrlToggle: () -> Unit,
    onRetryTerminal: () -> Unit,
    onScrollStart: () -> Unit,
    onScroll: (up: Boolean, lines: Int) -> Unit,
    answerInFlight: Boolean,
    onAnswer: (Question, Int) -> Unit,
    onTerminalInput: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val railWidth = (maxWidth * RAIL_WIDTH_FRACTION).coerceAtMost(RAIL_MAX_WIDTH)
        Row(Modifier.fillMaxWidth()) {
            // Fix round 1 minor: keyed on railRestored (flips false -> true exactly once, at the
            // persisted value's restore) so that one state change snaps in instead of animating -
            // every later, genuine show/hide still plays the enter/exit transition below.
            val railTransition = remember(railRestored) { MutableTransitionState(railVisible) }
            LaunchedEffect(railVisible) { railTransition.targetState = railVisible }
            AnimatedVisibility(
                visibleState = railTransition,
                enter = expandHorizontally(tween(RAIL_ANIM_MS)) + fadeIn(tween(RAIL_ANIM_MS)),
                exit = shrinkHorizontally(tween(RAIL_ANIM_MS)) + fadeOut(tween(RAIL_ANIM_MS)),
            ) {
                Rail(
                    hostName = hostName,
                    sessions = views,
                    selected = selected,
                    letters = letterOf,
                    message = railMessage,
                    stale = stale,
                    onSelect = onSelect,
                    onLongPress = onLongPress,
                    modifier = Modifier.fillMaxHeight().width(railWidth),
                )
            }
            TerminalPane(
                state = terminalState,
                ctrlArmed = ctrlArmed,
                onExtraKey = { key -> onTerminalInput(); onSendRaw(extraKeyBytes(key)) },
                onCtrlToggle = onCtrlToggle,
                onRetry = onRetryTerminal,
                onScrollStart = onScrollStart,
                onScroll = onScroll,
                modifier = Modifier.weight(1f),
                belowTerminal = {
                    selectedView?.question?.let { question ->
                        QuestionBar(
                            question = question,
                            enabled = !answerInFlight,
                            onAnswer = { index -> onAnswer(question, index) },
                        )
                    }
                },
            )
        }
    }
}

/** Rail show/hide slide duration (brief #7): short enough to feel instant, capped at 200ms. Compose
 * skips the animation itself when the system's animator duration scale is 0 (reduced motion). */
private const val RAIL_ANIM_MS = 180
