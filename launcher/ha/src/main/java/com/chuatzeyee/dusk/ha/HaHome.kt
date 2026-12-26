package com.chuatzeyee.dusk.ha

import android.content.Context
import com.chuatzeyee.dusk.kit.HomeLine
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

/** What the launcher's home screen asks of this module. */
object HaHome {
    /** How often the line is refreshed while someone collects it. Gentle on the server and the battery. */
    const val REFRESH_MS: Long = 60_000L

    /**
     * One line for the home screen, for example "Home, 3 lights on" or "Front door unlocked" (urgent).
     * Null when Home Assistant is not set up or cannot be reached. The flow is cold: it asks the server only while
     * collected, once every [REFRESH_MS], and stops the moment collection stops.
     */
    fun line(context: Context): Flow<HomeLine?> {
        val store = HaStore(context)
        return homeLines(
            saved = { SavedConnection(store.connection(), store.prefs().addresses.joinToString(" ") + " " + store.sealedToken()) },
            transport = AndroidLan(context).transport(),
            intervalMs = REFRESH_MS,
            dispatcher = Dispatchers.IO,
        )
    }
}

/** The stored connection and a [stamp] that changes whenever the address or the token is saved again. */
internal class SavedConnection(val connection: Outcome<Connection>, val stamp: String)

/**
 * The loop behind [HaHome.line]. After the server refuses the token it is left alone until the user saves the
 * connection again: asking over and over with a bad token can get the phone banned by Home Assistant.
 */
internal fun homeLines(
    saved: () -> SavedConnection,
    transport: Transport,
    intervalMs: Long,
    dispatcher: CoroutineDispatcher,
): Flow<HomeLine?> = flow {
    var stamp: String? = null
    var api: HaApi? = null
    var refused = false
    while (true) {
        val now = saved()
        if (now.stamp != stamp) {
            stamp = now.stamp
            refused = false
            api = (now.connection as? Outcome.Ok)?.let { HaApi(it.value, transport) }
        }
        val current = api
        if (current == null || refused) {
            emit(null)
        } else {
            when (val states = current.states()) {
                is Outcome.Ok -> emit(homeLine(Snapshot(states.value)))
                is Outcome.Fail -> {
                    refused = states.problem.needsNewToken
                    emit(null)
                }
            }
        }
        delay(intervalMs)
    }
}.distinctUntilChanged().flowOn(dispatcher)
