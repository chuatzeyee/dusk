package com.chuatzeyee.deck.ui

import com.chuatzeyee.deck.core.KeyAction
import com.chuatzeyee.deck.core.Status
import com.chuatzeyee.deck.poll.SessionView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RailVisibilityTest {

    private fun view(name: String, status: Status) =
        SessionView(hostId = "h1", name = name, status = status, question = null, path = "~")

    // --- railAfterTerminalInput ---------------------------------------------------------------

    @Test fun `terminal input hides the rail when auto-hide is on`() =
        assertFalse(railAfterTerminalInput(visible = true, autoHide = true))

    @Test fun `terminal input leaves the rail alone when auto-hide is off`() {
        assertTrue(railAfterTerminalInput(visible = true, autoHide = false))
        assertFalse(railAfterTerminalInput(visible = false, autoHide = false))
    }

    @Test fun `terminal input is idempotent while already hidden`() =
        assertFalse(railAfterTerminalInput(visible = false, autoHide = true))

    // --- railAfterShortcut ---------------------------------------------------------------------

    @Test fun `ToggleRail flips visibility`() {
        assertFalse(railAfterShortcut(visible = true, action = KeyAction.ToggleRail))
        assertTrue(railAfterShortcut(visible = false, action = KeyAction.ToggleRail))
    }

    @Test fun `Next Prev Jump and OpenMenu always show the rail`() {
        assertTrue(railAfterShortcut(visible = false, action = KeyAction.Next))
        assertTrue(railAfterShortcut(visible = false, action = KeyAction.Prev))
        assertTrue(railAfterShortcut(visible = false, action = KeyAction.OpenMenu))
        assertTrue(railAfterShortcut(visible = false, action = KeyAction.Jump("alpha")))
    }

    @Test fun `Ignore leaves visibility unchanged`() {
        assertFalse(railAfterShortcut(visible = false, action = KeyAction.Ignore))
        assertTrue(railAfterShortcut(visible = true, action = KeyAction.Ignore))
    }

    // --- newlyNeedingAttention -------------------------------------------------------------------

    @Test fun `another session newly waiting is newly needing attention`() {
        val previous = mapOf("alpha" to Status.Working, "beta" to Status.Working)
        val current = mapOf("alpha" to Status.Working, "beta" to Status.Waiting)
        assertTrue(newlyNeedingAttention(previous, current, selected = "alpha"))
    }

    @Test fun `a brand new session appearing already waiting counts as newly needing attention`() {
        val previous = mapOf("alpha" to Status.Working)
        val current = mapOf("alpha" to Status.Working, "beta" to Status.Waiting)
        assertTrue(newlyNeedingAttention(previous, current, selected = "alpha"))
    }

    @Test fun `the selected session transitioning to waiting does not count`() {
        val previous = mapOf("alpha" to Status.Working)
        val current = mapOf("alpha" to Status.Waiting)
        assertFalse(newlyNeedingAttention(previous, current, selected = "alpha"))
    }

    @Test fun `a session that was already waiting is not newly needing attention`() {
        val previous = mapOf("alpha" to Status.Working, "beta" to Status.Waiting)
        val current = mapOf("alpha" to Status.Working, "beta" to Status.Waiting)
        assertFalse(newlyNeedingAttention(previous, current, selected = "alpha"))
    }

    @Test fun `finished counts the same as waiting`() {
        val previous = mapOf("beta" to Status.Working)
        val current = mapOf("beta" to Status.Finished)
        assertTrue(newlyNeedingAttention(previous, current, selected = null))
    }

    @Test fun `no transitions at all is not newly needing attention`() {
        val previous = mapOf("alpha" to Status.Idle)
        val current = mapOf("alpha" to Status.Idle)
        assertFalse(newlyNeedingAttention(previous, current, selected = null))
    }

    // --- othersNeedingYou ------------------------------------------------------------------------

    @Test fun `othersNeedingYou counts waiting and finished sessions other than selected`() {
        val views = listOf(
            view("alpha", Status.Waiting),
            view("beta", Status.Finished),
            view("gamma", Status.Working),
        )
        assertEquals(2, othersNeedingYou(views, selected = "delta"))
    }

    @Test fun `othersNeedingYou excludes the selected session itself`() {
        val views = listOf(view("alpha", Status.Waiting), view("beta", Status.Working))
        assertEquals(0, othersNeedingYou(views, selected = "alpha"))
    }

    @Test fun `othersNeedingYou is zero with nothing needing attention`() {
        val views = listOf(view("alpha", Status.Working), view("beta", Status.Idle))
        assertEquals(0, othersNeedingYou(views, selected = null))
    }

    // --- autoShowDecision (fix round 1, important #1) ---------------------------------------------

    @Test fun `a null baseline seeds without showing`() {
        val current = mapOf("alpha" to Status.Waiting, "beta" to Status.Finished)
        val (show, newBaseline) = autoShowDecision(baseline = null, current = current, selected = null)
        assertFalse(show)
        assertEquals(current, newBaseline)
    }

    @Test fun `a real edge against a seeded baseline shows`() {
        val baseline = mapOf("alpha" to Status.Working, "beta" to Status.Working)
        val current = mapOf("alpha" to Status.Working, "beta" to Status.Waiting)
        val (show, newBaseline) = autoShowDecision(baseline, current, selected = null)
        assertTrue(show)
        assertEquals(current, newBaseline)
    }

    @Test fun `the selected session is excluded from autoShowDecision`() {
        val baseline = mapOf("alpha" to Status.Working)
        val current = mapOf("alpha" to Status.Waiting)
        val (show, _) = autoShowDecision(baseline, current, selected = "alpha")
        assertFalse(show)
    }

    @Test fun `level-only - still waiting next tick - does not re-show`() {
        val baseline = mapOf("alpha" to Status.Working, "beta" to Status.Waiting)
        val current = mapOf("alpha" to Status.Working, "beta" to Status.Waiting)
        val (show, _) = autoShowDecision(baseline, current, selected = null)
        assertFalse(show)
    }

    // --- showNeedsYouPill (fix round 1, important #4) -----------------------------------------------

    @Test fun `the pill shows once hidden with someone else waiting`() =
        assertTrue(showNeedsYouPill(railVisible = false, selectedStatus = Status.Working, othersNeedingYou = 1))

    @Test fun `the pill never shows while the rail is visible`() =
        assertFalse(showNeedsYouPill(railVisible = true, selectedStatus = Status.Working, othersNeedingYou = 1))

    @Test fun `the pill never shows when the selected session itself needs the user`() =
        assertFalse(showNeedsYouPill(railVisible = false, selectedStatus = Status.Waiting, othersNeedingYou = 1))

    @Test fun `the pill never shows with nobody else needing the user`() =
        assertFalse(showNeedsYouPill(railVisible = false, selectedStatus = Status.Working, othersNeedingYou = 0))

    @Test fun `no selected session at all is treated as not needing attention`() =
        assertTrue(showNeedsYouPill(railVisible = false, selectedStatus = null, othersNeedingYou = 2))
}
