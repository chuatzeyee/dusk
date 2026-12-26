package com.chuatzeyee.dusk.deck

import com.chuatzeyee.deck.core.Status
import com.chuatzeyee.deck.poll.PollResult
import com.chuatzeyee.deck.ui.PickerEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SetupLogicTest {
    @Test
    fun `the first time, every running session starts switched on`() {
        val result = PollResult(emptyList(), notAdded = listOf("api", "web"), alerts = emptyList(), noServer = false)
        assertEquals(listOf(PickerEntry("api", true, true), PickerEntry("web", true, true)), chooserEntries(emptyList(), result))
    }

    @Test
    fun `later, what was chosen stays chosen and new sessions arrive switched off`() {
        val result = PollResult(listOf(view("api", Status.Idle)), notAdded = listOf("new"), alerts = emptyList(), noServer = false)
        val entries = chooserEntries(listOf("api", "gone"), result)
        assertEquals(listOf(PickerEntry("api", true, true), PickerEntry("gone", true, false), PickerEntry("new", false, true)), entries)
        assertEquals(listOf("Shown", "Shown, not running", "Hidden"), entries.map(::chooserValue))
    }

    @Test
    fun `session names tmux would refuse are caught before anything is sent`() {
        assertNull(sessionNameError("api"))
        assertNotNull(sessionNameError(""))
        assertNotNull(sessionNameError("a.b"))
        assertNotNull(sessionNameError("a:b"))
        assertNotNull(sessionNameError("x".repeat(41)))
    }
}
