package com.chuatzeyee.deck.ui

import com.chuatzeyee.deck.core.Status
import com.chuatzeyee.deck.poll.PollResult
import com.chuatzeyee.deck.poll.SessionView
import org.junit.Assert.assertEquals
import org.junit.Test

class SessionPickerLogicTest {

    private fun view(name: String) = SessionView(hostId = "h", name = name, status = Status.Idle, question = null, path = "~")

    @Test
    fun `pickerEntries checks chosen sessions and leaves others unchecked`() {
        val result = PollResult(
            views = listOf(view("work"), view("logs")),
            notAdded = listOf("scratch"),
            alerts = emptyList(),
            noServer = false,
        )
        assertEquals(
            listOf(
                PickerEntry("work", checked = true, running = true),
                PickerEntry("logs", checked = true, running = true),
                PickerEntry("scratch", checked = false, running = true),
            ),
            pickerEntries(listOf("work", "logs"), result),
        )
    }

    @Test
    fun `a chosen session absent from this tick stays checked and marked not running`() {
        val result = PollResult(
            views = listOf(view("work")),
            notAdded = emptyList(),
            alerts = emptyList(),
            noServer = false,
        )
        assertEquals(
            listOf(
                PickerEntry("work", checked = true, running = true),
                PickerEntry("logs", checked = true, running = false),
            ),
            pickerEntries(listOf("work", "logs"), result),
        )
    }

    @Test
    fun `toggleEntry flips only the targeted row`() {
        val entries = listOf(PickerEntry("a", true, true), PickerEntry("b", false, true))
        val toggled = toggleEntry(entries, 1)
        assertEquals(listOf(PickerEntry("a", true, true), PickerEntry("b", true, true)), toggled)
    }

    @Test
    fun `moved relocates an element and shifts the rest`() {
        val abc = listOf("a", "b", "c")
        assertEquals(listOf("b", "c", "a"), abc.moved(0, 2))
        assertEquals(listOf("c", "a", "b"), abc.moved(2, 0))
    }

    @Test
    fun `moved is a no-op when from equals to or either index is out of range`() {
        val abc = listOf("a", "b", "c")
        assertEquals(abc, abc.moved(1, 1))
        assertEquals(abc, abc.moved(5, 0))
    }

    @Test
    fun `pickerSaveLabel pluralizes and special-cases zero`() {
        assertEquals("Show no sessions", pickerSaveLabel(0))
        assertEquals("Show 1 session", pickerSaveLabel(1))
        assertEquals("Show 3 sessions", pickerSaveLabel(3))
    }

    @Test
    fun `chosenNames returns only checked rows in order`() {
        val entries = listOf(PickerEntry("a", true, true), PickerEntry("b", false, true), PickerEntry("c", true, true))
        assertEquals(listOf("a", "c"), chosenNames(entries))
    }

    @Test
    fun `moveActionLabels exposes Move up and Move down for the api row between two others`() {
        val chosen = listOf("web", "api", "db")
        assertEquals(listOf("Move up", "Move down"), moveActionLabels(chosen.indexOf("api"), chosen.lastIndex))
    }

    @Test
    fun `dragStep moves one slot once the drag passes half a row`() {
        assertEquals(1 to -20f, dragStep(offsetPx = 30f, stepPx = 50f, from = 0, lastIndex = 3))
    }

    @Test
    fun `dragStep moves several slots on a fast flick`() {
        assertEquals(3 to 0f, dragStep(offsetPx = 150f, stepPx = 50f, from = 0, lastIndex = 3))
    }

    @Test
    fun `dragStep clamps at the bottom and keeps the overshoot off the leftover offset`() {
        assertEquals(3 to 20f, dragStep(offsetPx = 170f, stepPx = 50f, from = 0, lastIndex = 3))
    }

    @Test
    fun `dragStep clamps at the top and keeps the undershoot off the leftover offset`() {
        assertEquals(0 to -20f, dragStep(offsetPx = -170f, stepPx = 50f, from = 3, lastIndex = 3))
    }
}
