package com.chuatzeyee.dusk.deck

import com.chuatzeyee.deck.core.Status
import com.chuatzeyee.deck.poll.LinkState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SituationTest {
    private fun notice(s: Situation) = s as Situation.Notice

    @Test
    fun `a live list is shown as rows`() {
        val shown = situation(host(), up(listOf(view("web", Status.Idle), asking("api"))), busy = false)
        assertEquals(listOf("api", "web"), (shown as Situation.Listing).rows.map { it.name })
    }

    @Test
    fun `a one off connection in flight outranks the link`() {
        assertEquals("Connecting", notice(situation(host(), up(listOf(asking("api"))), busy = true)).head)
    }

    @Test
    fun `connecting says so`() {
        val shown = notice(situation(host(), LinkState.Connecting, busy = false))
        assertEquals("Connecting", shown.head)
        assertEquals("Reaching devbox.", shown.sentence)
    }

    @Test
    fun `a dropped link says when it tries again and offers to try now`() {
        val shown = notice(situation(host(), LinkState.Down("java.net.SocketTimeoutException", 8), busy = false))
        assertEquals("Not connected", shown.head)
        assertEquals("Cannot reach devbox. Trying again in 8 seconds.", shown.sentence)
        assertEquals(NoticeAction.TryNow, shown.action)
        assertFalse("the raw reason is never shown", shown.sentence.contains("Exception"))
    }

    @Test
    fun `a changed server key offers a review and nothing else`() {
        val shown = notice(situation(host(), LinkState.IdentityChanged("SHA256:old", "SHA256:new", "ED25519"), busy = false))
        assertEquals("Key changed", shown.head)
        assertEquals(NoticeAction.ReviewKey, shown.action)
    }

    @Test
    fun `a server with no tmux sessions offers to start one`() {
        assertEquals(NoticeAction.NewSession, notice(situation(host(), up(emptyList(), noServer = true), busy = false)).action)
        assertEquals(NoticeAction.NewSession, notice(situation(host(emptyList()), up(emptyList()), busy = false)).action)
    }

    @Test
    fun `sessions exist but none is on the list`() {
        val shown = notice(situation(host(emptyList()), up(emptyList(), notAdded = listOf("api")), busy = false))
        assertEquals("Nothing chosen", shown.head)
        assertEquals(NoticeAction.ChooseSessions, shown.action)
    }

    @Test
    fun `chosen sessions that are not running`() {
        val shown = notice(situation(host(), up(emptyList(), notAdded = listOf("other")), busy = false))
        assertEquals("None of your sessions are running on devbox.", shown.sentence)
        assertEquals(NoticeAction.ChooseSessions, shown.action)
    }

    @Test
    fun `a server whose link never started explains why`() {
        assertEquals(NoticeAction.ChooseSessions, notice(situation(host(emptyList()), LinkState.Connecting, busy = false)).action)
        assertEquals(NoticeAction.Trust, notice(situation(host(pinned = null), LinkState.Connecting, busy = false)).action)
    }

    @Test
    fun `every notice is a plain sentence that ends with a stop`() {
        val notices = listOf(
            situation(host(), LinkState.Connecting, true), situation(host(), LinkState.Connecting, false),
            situation(host(), LinkState.Down("x", 1), false), situation(host(), LinkState.IdentityChanged("a", "b", "c"), false),
            situation(host(), up(emptyList(), noServer = true), false), situation(host(emptyList()), LinkState.Connecting, false),
            situation(host(pinned = null), LinkState.Connecting, false), situation(host(), up(emptyList(), listOf("x")), false),
        ).map(::notice)
        notices.forEach {
            assertTrue(it.sentence, it.sentence.endsWith("."))
            assertFalse(it.sentence, (it.head + it.sentence).any { c -> c in "\u2014\u2013\u00B7-" })
        }
        assertEquals("Cannot reach devbox. Trying again in 1 second.", notices[2].sentence)
    }

    @Test
    fun `the link only speaks for the server it belongs to`() {
        val mine = up(listOf(view("api", Status.Idle)))
        assertEquals(mine, linkFor(host(), mine, live = true))
        assertEquals(LinkState.Connecting, linkFor(host(), mine, live = false))
        assertEquals("the previous server's sessions are never shown under this one", LinkState.Connecting, linkFor(host(id = "h2"), mine, live = true))
        val down = LinkState.Down("x", 2)
        assertEquals(down, linkFor(host(), down, live = true))
    }
}
