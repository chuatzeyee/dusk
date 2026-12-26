package com.chuatzeyee.dusk.deck

import com.chuatzeyee.deck.core.Status
import com.chuatzeyee.deck.poll.LinkState
import com.chuatzeyee.dusk.kit.HomeLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class CopyTest {
    private fun rows(vararg views: com.chuatzeyee.deck.poll.SessionView) = sessionRows(views.toList(), views.map { it.name })

    @Test
    fun `the headline states the situation in words`() {
        assertEquals("All quiet", headline(rows(view("a", Status.Working))))
        assertEquals("1 needs you", headline(rows(asking("a"), view("b", Status.Idle))))
        assertEquals("2 need you", headline(rows(asking("a"), view("b", Status.Finished))))
    }

    @Test
    fun `the home line counts who needs the user and is urgent`() {
        assertEquals(HomeLine("Deckie, 2 need you", urgent = true), homeLine(true, up(listOf(asking("a"), view("b", Status.Finished), view("c", Status.Idle)))))
        assertEquals(HomeLine("Deckie, 1 needs you", urgent = true), homeLine(true, up(listOf(asking("a")))))
    }

    @Test
    fun `the home line counts sessions when nothing needs the user`() {
        assertEquals(HomeLine("Deckie, 5 sessions"), homeLine(true, up((1..5).map { view("s$it", Status.Working) })))
        assertEquals(HomeLine("Deckie, 1 session"), homeLine(true, up(listOf(view("a", Status.Idle)))))
    }

    @Test
    fun `there is no home line when not set up or not connected`() {
        assertNull(homeLine(false, up(listOf(asking("a")))))
        assertNull(homeLine(true, LinkState.Connecting))
        assertNull(homeLine(true, LinkState.Down("timeout", 4)))
        assertNull(homeLine(true, LinkState.IdentityChanged("a", "b", "ED25519")))
        assertNull(homeLine(true, up(emptyList(), noServer = true)))
        assertNull(homeLine(true, up(emptyList())))
    }

    @Test
    fun `engine messages lose their dashes and dots and gain a full stop`() {
        assertEquals("Couldn't send the answer. Connection lost.", calm("Couldn't send the answer \u2014 connection lost."))
        assertEquals("Key for this host is missing. Generate or import a new one.", calm("Key for this host is missing \u2014 generate or import a new one"))
        assertEquals("Disconnected, retrying in 4s.", calm("disconnected \u00B7 retrying in 4s"))
        assertEquals("Duplicate session: api.", calm("duplicate session: api"))
        assertEquals("Connecting.", calm("Connecting\u2026"))
        assertEquals("Something went wrong.", calm("  "))
    }

    @Test
    fun `a hyphen inside a word is left alone`() {
        assertEquals("Check ed25519-sk keys.", calm("check ed25519-sk keys"))
    }

    @Test
    fun `no sentence this module writes uses a dash or a middle dot`() {
        val written = NoticeAction.entries.map { it.label } +
            listOf(seconds(1), seconds(8), sessionCount(1), sessionCount(3), sessionNameError("a.b").orEmpty(), stepLabel(Wizard()))
        written.forEach { text -> assertFalse(text, text.any { it in "\u2014\u2013\u00B7\u2022-" }) }
    }
}
