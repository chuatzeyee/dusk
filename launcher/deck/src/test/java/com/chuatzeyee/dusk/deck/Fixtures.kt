package com.chuatzeyee.dusk.deck

import com.chuatzeyee.deck.core.Host
import com.chuatzeyee.deck.core.Question
import com.chuatzeyee.deck.core.Status
import com.chuatzeyee.deck.poll.LinkState
import com.chuatzeyee.deck.poll.PollResult
import com.chuatzeyee.deck.poll.SessionView

internal fun question(session: String, title: String = "Do you want to proceed?", options: List<String> = listOf("Yes", "No")) =
    Question(session, title, options, selected = 0, progress = "")

internal fun view(name: String, status: Status, question: Question? = null, path: String = "/home/someone/work/$name", idle: Long? = null) =
    SessionView("h1", name, status, question, path, idle)

internal fun asking(name: String, title: String = "Do you want to proceed?", options: List<String> = listOf("Yes", "No")) =
    view(name, Status.Waiting, question(name, title, options))

internal fun host(sessions: List<String> = listOf("api", "web"), pinned: String? = "SHA256:test", id: String = "h1", name: String = "devbox") =
    Host(id = id, name = name, address = "example.test", port = 22, user = "someone", keyId = "host-test", pinnedHostKey = pinned, sessions = sessions)

internal fun up(views: List<SessionView>, notAdded: List<String> = emptyList(), noServer: Boolean = false): LinkState =
    LinkState.Up(PollResult(views, notAdded, emptyList(), noServer), atMs = 0)
