package com.chuatzeyee.dusk.deck

import com.chuatzeyee.deck.core.Host
import com.chuatzeyee.deck.poll.LinkState

/** The one thing a notice offers to do about itself. */
enum class NoticeAction(val label: String, internal val icon: Glyph, internal val scene: Glyph) {
    ChooseSessions("Choose sessions", Glyph.Check, Glyph.Terminal),
    NewSession("Start a session", Glyph.Plus, Glyph.Terminal),
    TryNow("Try now", Glyph.Refresh, Glyph.Server),
    ReviewKey("Review the new key", Glyph.Key, Glyph.Key),
    Trust("Connect and check its key", Glyph.Key, Glyph.Server),
    Servers("Change server", Glyph.Server, Glyph.Clock),
}

/** What the Sessions page has to show for the current server. */
sealed interface Situation {
    /** The list itself. */
    data class Listing(val rows: List<SessionRow>) : Situation

    /** No list to show: a headline, one plain sentence, one action. */
    data class Notice(val head: String, val sentence: String, val action: NoticeAction) : Situation
}

/**
 * Decides what the Sessions page shows for [host]. [busy] is a one off connection in flight (the
 * session chooser being fetched), which outranks whatever the live link says.
 */
fun situation(host: Host, link: LinkState, busy: Boolean): Situation {
    val name = host.name
    if (busy) return Situation.Notice("Connecting", "Asking $name for its sessions.", NoticeAction.Servers)
    if (link is LinkState.Up) return whenUp(host, link)
    return when {
        host.pinnedHostKey == null ->
            Situation.Notice("Not trusted yet", "$name has no trusted key on this phone.", NoticeAction.Trust)
        host.sessions.isEmpty() -> nothingChosen(name)
        link is LinkState.Down ->
            Situation.Notice("Not connected", "Cannot reach $name. Trying again in ${seconds(link.retryInSec)}.", NoticeAction.TryNow)
        link is LinkState.IdentityChanged ->
            Situation.Notice("Key changed", "$name is showing a different key than before. Nothing was sent.", NoticeAction.ReviewKey)
        else -> Situation.Notice("Connecting", "Reaching $name.", NoticeAction.Servers)
    }
}

private fun nothingChosen(name: String) =
    Situation.Notice("Nothing chosen", "No sessions on $name are on your list yet.", NoticeAction.ChooseSessions)

private fun whenUp(host: Host, link: LinkState.Up): Situation {
    val result = link.result
    return when {
        result.noServer || (result.views.isEmpty() && result.notAdded.isEmpty()) ->
            Situation.Notice("Nothing running", "There are no tmux sessions on ${host.name}.", NoticeAction.NewSession)
        result.views.isEmpty() && host.sessions.isEmpty() -> nothingChosen(host.name)
        result.views.isEmpty() ->
            Situation.Notice("Nothing running", "None of your sessions are running on ${host.name}.", NoticeAction.ChooseSessions)
        else -> Situation.Listing(sessionRows(result.views, host.sessions))
    }
}

/**
 * The link state that really is about [host]. The view model's link belongs to whichever server
 * Deckie connected last: for any other server ([live] false), or for a moment after switching when
 * it still carries the previous server's sessions, it says nothing yet.
 */
fun linkFor(host: Host, link: LinkState, live: Boolean): LinkState {
    val foreign = link is LinkState.Up && link.result.views.any { it.hostId != host.id }
    return if (live && !foreign) link else LinkState.Connecting
}
