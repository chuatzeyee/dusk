package com.chuatzeyee.dusk.deck

import com.chuatzeyee.deck.core.Status
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionsTest {

    @Test
    fun `a question or a finished turn needs the user, nothing else does`() {
        assertTrue(needsYou(asking("api")))
        assertTrue(needsYou(view("api", Status.Finished)))
        assertFalse(needsYou(view("api", Status.Working)))
        assertFalse(needsYou(view("api", Status.Idle)))
        assertFalse(needsYou(view("api", Status.Off)))
    }

    @Test
    fun `a question that was just answered no longer needs the user`() {
        assertFalse(needsYou(view("api", Status.Waiting, question = null)))
        assertEquals("Answer sent", softLine(view("api", Status.Waiting, question = null)))
    }

    @Test
    fun `sessions that need the user come first and each group keeps its order`() {
        val views = listOf(view("a", Status.Working), asking("b"), view("c", Status.Idle), view("d", Status.Finished))
        assertEquals(listOf("b", "d", "a", "c"), orderSessions(views).map { it.name })
    }

    @Test
    fun `the soft line is the first line of the question`() {
        assertEquals("Bash command", softLine(asking("api", title = "\n  Bash   command \nnpm test\nDo you want to proceed?")))
    }

    @Test
    fun `the soft line says what the session last did`() {
        assertEquals("Finished", softLine(view("api", Status.Finished)))
        assertEquals("Working", softLine(view("api", Status.Working)))
        assertEquals("Idle", softLine(view("api", Status.Idle)))
        assertEquals("Claude is not running", softLine(view("api", Status.Off)))
    }

    @Test
    fun `answers are the question's own options, nine at most`() {
        val quick = quickAnswers(asking("api", options = (1..12).map { "Option $it" }))
        assertEquals(MAX_QUICK, quick.size)
        assertEquals(Quick(question("api", options = (1..12).map { "Option $it" }), 2, "Option 3"), quick[2])
    }

    @Test
    fun `a session that is not asking offers nothing to send, whatever it is doing`() {
        Status.entries.forEach { status -> assertTrue(status.name, quickAnswers(view("api", status, question = null)).isEmpty()) }
        val rows = sessionRows(Status.entries.map { view(it.name, it) }, Status.entries.map { it.name })
        assertTrue(rows.all { it.quick.isEmpty() })
        rows.forEach { row -> assertFalse(row.name, hintFor(row).contains("continue", ignoreCase = true)) }
    }

    @Test
    fun `a card carries its mood, its folder and how long ago it changed`() {
        val row = sessionRows(listOf(view("api", Status.Working, path = "/home/someone/titan2/", idle = 125)), listOf("api")).single()
        assertEquals(Mood.Working, row.mood)
        assertEquals("titan2", row.folder)
        assertEquals("2 min ago", row.changed)
        assertEquals(Mood.Asking, moodOf(asking("x")))
        assertEquals(Mood.Answered, moodOf(view("x", Status.Waiting)))
    }

    @Test
    fun `time since the last change, in words`() {
        assertNull(changedAgo(null))
        assertEquals("Just now", changedAgo(0))
        assertEquals("Just now", changedAgo(59))
        assertEquals("1 min ago", changedAgo(60))
        assertEquals("59 min ago", changedAgo(3_599))
        assertEquals("1 hour ago", changedAgo(3_600))
        assertEquals("5 hours ago", changedAgo(5 * 3_600 + 5))
        assertEquals("1 day ago", changedAgo(86_400))
        assertEquals("3 days ago", changedAgo(3 * 86_400 + 1))
    }

    @Test
    fun `the strip counts sessions, who needs the user, and who is working`() {
        val rows = sessionRows(listOf(asking("a"), view("b", Status.Finished), view("c", Status.Working), view("d", Status.Working), view("e", Status.Idle)), listOf("a", "b", "c", "d", "e"))
        assertEquals(Summary(sessions = 5, needYou = 2, working = 2), summaryOf(rows))
    }

    @Test
    fun `asking comes before finished, which comes before the rest`() {
        val views = listOf(view("idle", Status.Idle), view("done", Status.Finished), asking("ask"), view("busy", Status.Working))
        assertEquals(listOf("ask", "done", "idle", "busy"), orderSessions(views).map { it.name })
    }

    @Test
    fun `rows keep the letter of the user's own order while they move with status`() {
        val rows = sessionRows(listOf(view("web", Status.Working), asking("api")), chosen = listOf("web", "api"))
        assertEquals(listOf("api", "web"), rows.map { it.name })
        assertEquals(listOf('a', 'w'), rows.map { it.letter })
        assertEquals("Do you want to proceed?", rows[0].ask)
        assertNull(rows[1].ask)
    }

    @Test
    fun `letters never use the keys that move and open the menu`() {
        val rows = sessionRows(listOf(view("jobs", Status.Idle), view("mail", Status.Idle), view("kit", Status.Idle)), listOf("jobs", "mail", "kit"))
        assertTrue(rows.mapNotNull { it.letter }.none { it in "jkmb" })
    }

    @Test
    fun `the highlight follows the user and falls back to the first row`() {
        val rows = sessionRows(listOf(asking("api"), view("web", Status.Idle)), listOf("api", "web"))
        assertEquals("web", highlighted(rows, "web")?.name)
        assertEquals("api", highlighted(rows, "gone")?.name)
        assertEquals("api", highlighted(rows, null)?.name)
        assertNull(highlighted(emptyList(), "api"))
    }

    @Test
    fun `the hint names what Enter and the digits do`() {
        val rows = sessionRows(
            listOf(asking("api", options = listOf("Yes", "Yes, always", "No")), asking("one", options = listOf("OK")), view("web", Status.Finished)),
            listOf("api", "one", "web"),
        )
        assertEquals("Enter opens api. 1 to 3 answers.", hintFor(rows[0]))
        assertEquals("Enter opens one. 1 answers.", hintFor(rows[1]))
        assertEquals("Enter opens web. J and K move, plus starts a session.", hintFor(rows[2]))
        assertEquals("Plus starts a session. M opens the menu.", hintFor(null))
    }
}
