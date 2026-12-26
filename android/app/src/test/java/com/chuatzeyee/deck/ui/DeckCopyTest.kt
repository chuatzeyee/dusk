package com.chuatzeyee.deck.ui

import com.chuatzeyee.deck.core.Status
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeckCopyTest {

    @Test fun `statusWord for every status`() {
        assertEquals("needs you", statusWord(Status.Waiting))
        assertEquals("finished", statusWord(Status.Finished))
        assertEquals("working", statusWord(Status.Working))
        assertEquals("idle", statusWord(Status.Idle))
        assertEquals("no claude", statusWord(Status.Off))
    }

    @Test fun `statusIsAttention is true only for Waiting and Finished`() {
        assertTrue(statusIsAttention(Status.Waiting))
        assertTrue(statusIsAttention(Status.Finished))
        assertFalse(statusIsAttention(Status.Working))
        assertFalse(statusIsAttention(Status.Idle))
        assertFalse(statusIsAttention(Status.Off))
    }

    @Test fun `headerLine for every status`() {
        assertEquals("Claude is waiting for you in ~/titan2", headerLine(Status.Waiting, "~/titan2"))
        assertEquals("Claude finished in ~/titan2", headerLine(Status.Finished, "~/titan2"))
        assertEquals("Claude is working in ~/titan2", headerLine(Status.Working, "~/titan2"))
        assertEquals("Idle in ~/titan2", headerLine(Status.Idle, "~/titan2"))
        assertEquals("No Claude running in ~/titan2", headerLine(Status.Off, "~/titan2"))
    }
}
