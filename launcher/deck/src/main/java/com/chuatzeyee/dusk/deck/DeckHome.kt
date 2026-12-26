package com.chuatzeyee.dusk.deck

import android.content.Context
import android.content.Intent
import com.chuatzeyee.deck.watch.DeckEngine
import com.chuatzeyee.deck.watch.EXTRA_HOST_ID
import com.chuatzeyee.deck.watch.EXTRA_SESSION
import com.chuatzeyee.dusk.kit.HomeLine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow

/** What Deckie offers the home screen. */
object DeckHome {

    /** The session an alert notification asked to open, until [SessionsScreen] takes it. */
    internal val pendingSession = MutableStateFlow<String?>(null)

    /**
     * Deckie's line for the home screen: "Deckie, 2 need you" (urgent), "Deckie, 5 sessions", or
     * `null` when no server is set up or the link is not up.
     *
     * It only reads the engine's shared link state; it never asks for a connection. Collecting it
     * does start Deckie's engine in this process if nothing has yet, and the engine then follows
     * Deckie's own rule: it holds a connection while the Sessions screen is showing or "Watch in
     * background" is on, and none otherwise. So with watching off this stays `null` until the
     * user opens the Sessions screen, and goes back to `null` when they leave it.
     */
    fun line(context: Context): Flow<HomeLine?> = flow {
        val runtime = DeckEngine.runtime(context.applicationContext)
        emitAll(combine(runtime.repo.hosts, runtime.link) { hosts, link -> homeLine(hosts.isNotEmpty(), link) })
    }.distinctUntilChanged()

    /**
     * Optional, for the host activity's `onCreate` and `onNewIntent`: true when [intent] is a tap
     * on one of Deckie's alert notifications, in which case the host should show [SessionsScreen],
     * which then opens the session the alert was about.
     */
    fun opens(intent: Intent?): Boolean {
        val session = intent?.getStringExtra(EXTRA_SESSION) ?: return false
        if (intent.getStringExtra(EXTRA_HOST_ID) == null) return false
        pendingSession.value = session
        return true
    }
}
