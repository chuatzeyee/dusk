package com.chuatzeyee.dusk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NewsTest {
    private val rss = """<?xml version="1.0"?><rss><channel><title>Feed name</title>
        <item><title><![CDATA[Rail line reopens after &amp; before works]]></title><link>https://example.com/a</link></item>
        <item><title>Caf&#233; prices &lt;b&gt;rise&lt;/b&gt;   again</title><link>javascript:alert(1)</link></item>
        <item><title>  </title><link>https://example.com/empty</link></item>
        </channel></rss>"""

    @Test fun rssTitlesAndLinks() {
        val items = parseFeed("CNA", rss)
        assertEquals(listOf("Rail line reopens after & before works", "Café prices rise again"), items.map { it.title })
        assertEquals("https://example.com/a", items[0].link)
        assertEquals("", items[1].link)                    // only http links are kept
        assertTrue(items.all { it.source == "CNA" })
    }
    @Test fun atomEntries() {
        val atom = """<feed><title>x</title><entry><title type="html">One thing</title><link rel="alternate" href="https://example.com/1"/></entry></feed>"""
        assertEquals(listOf(Headline("Ars", "One thing", "https://example.com/1")), parseFeed("Ars", atom))
    }
    @Test fun rubbishGivesNothing() {
        assertTrue(parseFeed("x", "").isEmpty())
        assertTrue(parseFeed("x", "<html><body>Sign in</body></html>").isEmpty())
        assertTrue(parseFeed("x", "<item><title>never closed").isEmpty())
    }
    @Test fun longTitlesAreCutAndFeedIsCapped() {
        val many = (1..40).joinToString("") { "<item><title>${"w".repeat(300)} $it</title></item>" }
        val items = parseFeed("x", many)
        assertEquals(12, items.size)
        assertTrue(items.all { it.title.length <= 140 })
    }
    @Test fun interleaveTakesTurns() {
        val a = listOf(Headline("a", "1"), Headline("a", "2"), Headline("a", "3"))
        val b = listOf(Headline("b", "1"))
        assertEquals(listOf("a1", "b1", "a2", "a3"), interleave(listOf(a, b)).map { it.source + it.title })
        assertTrue(interleave(emptyList()).isEmpty())
    }
    @Test fun hostileFeedIsBounded() {
        val hostile = "<item>".repeat(200_000) + "<title>x</title>"
        val start = System.nanoTime()
        assertTrue(parseFeed("x", hostile).isEmpty())
        assertTrue("took too long", (System.nanoTime() - start) / 1_000_000 < 2_000)
    }
}
