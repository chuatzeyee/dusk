package com.chuatzeyee.deck.ssh

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Coalesces a burst of resize events into one [apply] call, fired only once [delayMs] has passed
 * without a newer one - the size at that point, never an intermediate one. Guards against the
 * rail show/hide animation (expand/shrinkHorizontally) resizing the terminal every frame, which
 * would otherwise forward every intermediate width to the remote pty as its own `resize()` call
 * (fix round 1, important #3); also protects rotations and IME show/hide, which resize in the same
 * bursty way.
 */
internal class ResizeDebouncer(
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher,
    private val delayMs: Long = 120L,
    private val apply: suspend (cols: Int, rows: Int) -> Unit,
) {
    // onResize fires on the main looper (termlib's callback thread); cancel() runs from closePty(),
    // off a coroutine that isn't guaranteed to be the main thread - @Volatile so each sees the
    // other's write to this field (fix round 2 minor).
    @Volatile private var job: Job? = null

    /** Call on every resize event; only the last one in a burst actually reaches [apply]. */
    fun onResize(cols: Int, rows: Int) {
        job?.cancel()
        job = scope.launch(dispatcher) {
            delay(delayMs)
            apply(cols, rows)
        }
    }

    /** Drops a pending, not-yet-applied resize - call on teardown so it can't fire after. */
    fun cancel() {
        job?.cancel()
    }
}
