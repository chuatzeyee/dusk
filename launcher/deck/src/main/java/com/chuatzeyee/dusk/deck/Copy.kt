package com.chuatzeyee.dusk.deck

import com.chuatzeyee.deck.poll.LinkState
import com.chuatzeyee.deck.poll.SessionView
import com.chuatzeyee.dusk.kit.HomeLine

/** The calm headline over the list: the situation in words. */
fun headline(rows: List<SessionRow>): String = when (val need = rows.count { it.needsYou }) {
    0 -> "All quiet"
    1 -> "1 needs you"
    else -> "$need need you"
}

/** "1 session", "5 sessions". */
fun sessionCount(count: Int): String = if (count == 1) "1 session" else "$count sessions"

/**
 * The line Deckie offers the home screen: how many sessions need the user, else how many there
 * are. Nothing when no server is set up, the link is not up, or it has no sessions to speak of.
 */
fun homeLine(hasHost: Boolean, link: LinkState): HomeLine? {
    val views: List<SessionView> = (link as? LinkState.Up)?.result?.views.orEmpty()
    if (!hasHost || views.isEmpty()) return null
    return when (val need = views.count(::needsYou)) {
        0 -> HomeLine("Deckie, ${sessionCount(views.size)}")
        1 -> HomeLine("Deckie, 1 needs you", urgent = true)
        else -> HomeLine("Deckie, $need need you", urgent = true)
    }
}

private val DASHES = Regex("\\s+[\u2014\u2013-]\\s+")
private val DOTS = Regex("\\s*[\u00B7\u2022]\\s*")
private val SENTENCE_START = Regex("(^|[.!?]\\s+)([a-z])")

/**
 * A message from Deckie's engine or from tmux, rewritten to the launcher's writing rules: no
 * dashes or middle dots as separators, sentences that start with a capital and end with a stop.
 */
fun calm(message: String): String {
    val joined = message.trim().replace(DASHES, ". ").replace(DOTS, ", ").replace('\u2026', '.')
    val capitalised = SENTENCE_START.replace(joined) { it.groupValues[1] + it.groupValues[2].uppercase() }
    return when {
        capitalised.isEmpty() -> "Something went wrong."
        capitalised.last() in ".!?" -> capitalised
        else -> "$capitalised."
    }
}

fun seconds(count: Int): String = if (count == 1) "1 second" else "$count seconds"
