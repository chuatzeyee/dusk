package com.chuatzeyee.deck.ui

import com.chuatzeyee.deck.core.Status

/**
 * The main screen's plain-English copy for a [Status] - kept in one file so the exact wording
 * (ruling R1: lower-case status tags, sentence-case sentences, no "A · B" meta strings) lives in
 * one place rather than scattered across [Rail] and [DeckScreen]'s header.
 */

/** The rail row's status word under a session name - always lower-case (ruling R1). */
fun statusWord(status: Status): String = when (status) {
    Status.Waiting -> "needs you"
    Status.Finished -> "finished"
    Status.Working -> "working"
    Status.Idle -> "idle"
    Status.Off -> "no claude"
}

/** True for the two statuses that need the user's attention ([Status.Waiting], [Status.Finished])
 * - [Rail] and the header render [statusWord] in orange only for these. */
fun statusIsAttention(status: Status): Boolean = status == Status.Waiting || status == Status.Finished

/** The header's one-line sentence under the session name, e.g. "Claude is waiting for you in
 * ~/titan2" - [path] is the session's working directory ([com.chuatzeyee.deck.poll.SessionView.path]). */
fun headerLine(status: Status, path: String): String = when (status) {
    Status.Waiting -> "Claude is waiting for you in $path"
    Status.Finished -> "Claude finished in $path"
    Status.Working -> "Claude is working in $path"
    Status.Idle -> "Idle in $path"
    Status.Off -> "No Claude running in $path"
}
