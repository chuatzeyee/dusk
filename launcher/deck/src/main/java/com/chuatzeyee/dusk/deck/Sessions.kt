package com.chuatzeyee.dusk.deck

import com.chuatzeyee.deck.core.Question
import com.chuatzeyee.deck.core.Status
import com.chuatzeyee.deck.core.railLetters
import com.chuatzeyee.deck.poll.SessionView

/** The most quick answers a card offers: one per digit key. */
const val MAX_QUICK = 9

/**
 * One answer to a question a session is really asking: option [index] of [question]. There is
 * nothing else to send from the list. A session that is merely sitting at its prompt offers no
 * suggestion at all, only a way to open it.
 */
data class Quick(val question: Question, val index: Int, val label: String)

/** What a session is doing, which decides its glyph and its place. */
enum class Mood { Asking, Finished, Working, Idle, Off, Answered }

/** One session as its card shows it. [ask] is the whole question; [changed] is how long ago it last moved. */
data class SessionRow(
    val name: String,
    val needsYou: Boolean,
    val mood: Mood,
    val line: String,
    val ask: String?,
    val letter: Char?,
    val quick: List<Quick>,
    val folder: String,
    val path: String,
    val changed: String?,
)

fun moodOf(view: SessionView): Mood = when (view.status) {
    Status.Waiting -> if (view.question != null) Mood.Asking else Mood.Answered
    Status.Finished -> Mood.Finished
    Status.Working -> Mood.Working
    Status.Idle -> Mood.Idle
    Status.Off -> Mood.Off
}

/**
 * Whether [view] is waiting on the user: Claude is asking something, or has finished and is waiting
 * for the next prompt. A question that was just answered stays "waiting" for a poll or two with its
 * question hidden; that no longer needs anyone.
 */
fun needsYou(view: SessionView): Boolean = when (moodOf(view)) {
    Mood.Asking, Mood.Finished -> true
    Mood.Working, Mood.Idle, Mood.Off, Mood.Answered -> false
}

/** Sessions that are asking first, then the finished ones, then the rest, each group in the order it arrived in. */
fun orderSessions(views: List<SessionView>): List<SessionView> = views.sortedBy {
    when (moodOf(it)) {
        Mood.Asking -> 0
        Mood.Finished -> 1
        Mood.Working, Mood.Idle, Mood.Off, Mood.Answered -> 2
    }
}

/** The last folder of [path], or nothing when there is no usable one. */
fun folderOf(path: String): String = path.trimEnd('/').substringAfterLast('/').trim()

private fun oneLine(text: String): String = text.trim().replace(Regex("\\s+"), " ")

/** The soft line on a card: what it is asking, or what it last did. */
fun softLine(view: SessionView): String = when (moodOf(view)) {
    Mood.Asking -> view.question?.title?.lineSequence()?.map(::oneLine)?.firstOrNull { it.isNotEmpty() } ?: "Asking"
    Mood.Answered -> "Answer sent"
    Mood.Finished -> "Finished"
    Mood.Working -> "Working"
    Mood.Idle -> "Idle"
    Mood.Off -> "Claude is not running"
}

/** "Just now", "5 min ago", "2 hours ago", "3 days ago"; nothing when the host did not say. */
fun changedAgo(seconds: Long?): String? = when {
    seconds == null -> null
    seconds < 60 -> "Just now"
    seconds < 3_600 -> "${seconds / 60} min ago"
    seconds < 7_200 -> "1 hour ago"
    seconds < 86_400 -> "${seconds / 3_600} hours ago"
    seconds < 172_800 -> "1 day ago"
    else -> "${seconds / 86_400} days ago"
}

/** The answers a card offers: the options of the question on screen, and nothing when there is no question. */
fun quickAnswers(view: SessionView): List<Quick> {
    val question = view.question ?: return emptyList()
    return question.options.take(MAX_QUICK).mapIndexed { i, option -> Quick(question, i, oneLine(option)) }
}

/**
 * The list's cards. Jump letters come from [chosen], the user's own order, so a session keeps its
 * letter while it moves about with its status.
 */
fun sessionRows(views: List<SessionView>, chosen: List<String>): List<SessionRow> {
    val letterOf = railLetters(chosen, views.map { it.name }).entries.associate { (letter, name) -> name to letter }
    return orderSessions(views).map { view ->
        SessionRow(
            name = view.name,
            needsYou = needsYou(view),
            mood = moodOf(view),
            line = softLine(view),
            ask = view.question?.title?.lineSequence()?.map(::oneLine)?.filter { it.isNotEmpty() }?.joinToString("\n"),
            letter = letterOf[view.name],
            quick = quickAnswers(view),
            folder = folderOf(view.path),
            path = view.path,
            changed = changedAgo(view.idleSeconds),
        )
    }
}

/** The figures of the strip under the headline. */
data class Summary(val sessions: Int, val needYou: Int, val working: Int)

fun summaryOf(rows: List<SessionRow>): Summary =
    Summary(rows.size, rows.count { it.needsYou }, rows.count { it.mood == Mood.Working })

/** The card that is highlighted: the one the user moved to if it is still there, else the first. */
fun highlighted(rows: List<SessionRow>, wanted: String?): SessionRow? =
    rows.firstOrNull { it.name == wanted } ?: rows.firstOrNull()

/** The key hint under the list for the highlighted [row]. */
fun hintFor(row: SessionRow?): String = when {
    row == null -> "Plus starts a session. M opens the menu."
    row.quick.size > 1 -> "Enter opens ${row.name}. 1 to ${row.quick.size} answers."
    row.quick.size == 1 -> "Enter opens ${row.name}. 1 answers."
    else -> "Enter opens ${row.name}. J and K move, plus starts a session."
}
