package com.chuatzeyee.dusk.deck

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackLogicTest {
    private val steps = listOf(
        WizardStep.Start, WizardStep.OpenFile, WizardStep.Working("x"), WizardStep.Failed("a", "b", true), WizardStep.Failed("a", "b", false),
        WizardStep.Address, WizardStep.Login, WizardStep.Key, WizardStep.Done("s", 2, FileState.Kept), WizardStep.Done("s", 0, FileState.None),
    )
    private val wizards: List<Wizard?> = listOf<Wizard?>(null) + WizardPath.entries.flatMap { path -> steps.map { Wizard(step = it, path = path, error = "x") } }
    private val pages = listOf(Page.Sessions, Page.Open("api"), Page.Chooser("h1"), Page.Menu)
    private val flags = listOf(false, true)

    /** Every state the screen can be in, and many it cannot: the rule has to hold for all of them. */
    private val states: List<NavState> = flags.flatMap { trust ->
        flags.flatMap { dialog ->
            flags.flatMap { form ->
                flags.flatMap { hasServer ->
                    wizards.flatMap { wizard ->
                        // With no server the wizard always shows, from its first page if nothing else.
                        pages.flatMap { page -> flags.map { naming -> NavState(trust, dialog, form, wizard ?: Wizard().takeIf { !hasServer }, page, hasServer, naming) } }
                    }
                }
            }
        }
    }

    private fun pressesToClose(start: NavState, limit: Int): Int? {
        var state: NavState? = start
        repeat(limit) { press ->
            val now = state ?: return press
            state = afterBack(now, backMove(now))
        }
        return if (state == null) limit else null
    }

    @Test
    fun `from every state repeated Back reaches Close within ten presses`() {
        assertTrue(states.size > 1200)
        states.forEach { state ->
            val presses = pressesToClose(state, limit = 10)
            assertTrue("stuck from $state", presses != null && presses >= 1)
        }
    }

    @Test
    fun `Back always changes something, so it can never loop on one page`() {
        states.forEach { state -> assertNotEquals("Back did nothing in $state", state, afterBack(state, backMove(state))) }
    }

    @Test
    fun `the Back word shows exactly when Back goes somewhere other than out`() {
        states.forEach { state -> assertEquals(backMove(state) != BackMove.Close, showsBack(state)) }
        assertFalse(showsBack(NavState(false, false, false, null, Page.Sessions, hasServer = true)))
        assertFalse(showsBack(NavState(false, false, false, Wizard(), Page.Sessions, hasServer = false)))
        assertTrue(showsBack(NavState(false, false, false, Wizard(), Page.Sessions, hasServer = true)))
        assertTrue(showsBack(NavState(false, false, false, null, Page.Open("api"), hasServer = true)))
    }

    @Test
    fun `questions come off first, then the wizard, then forms, then the page`() {
        val all = NavState(trust = true, dialog = true, form = true, wizard = Wizard(WizardStep.Login, WizardPath.Hand), page = Page.Menu, hasServer = true)
        assertEquals(BackMove.DenyTrust, backMove(all))
        assertEquals(BackMove.DismissDialog, backMove(all.copy(trust = false)))
        assertTrue(backMove(all.copy(trust = false, dialog = false)) is BackMove.WizardTo)
        assertEquals(BackMove.DismissForm, backMove(all.copy(trust = false, dialog = false, wizard = null)))
        assertEquals(BackMove.ToList, backMove(all.copy(trust = false, dialog = false, wizard = null, form = false)))
    }

    @Test
    fun `the top of each stack is the way out`() {
        assertEquals(BackMove.Close, backMove(NavState(false, false, false, null, Page.Sessions, true)))
        assertEquals(BackMove.Close, backMove(NavState(false, false, false, Wizard(), Page.Sessions, false)))
        assertEquals(BackMove.LeaveWizard, backMove(NavState(false, false, false, Wizard(), Page.Menu, true)))
        assertEquals(BackMove.LeaveSession, backMove(NavState(false, false, false, null, Page.Open("api"), true)))
        assertEquals(BackMove.ToList, backMove(NavState(false, false, false, null, Page.Chooser("h1"), true)))
    }

    @Test
    fun `waiting on a connection never holds Back`() {
        val waiting = NavState(false, false, false, Wizard(WizardStep.Working("x")), Page.Sessions, hasServer = false)
        assertEquals(WizardStep.OpenFile, (backMove(waiting) as BackMove.WizardTo).wizard.step)
        assertEquals(3, pressesToClose(waiting, 9))
    }

    @Test
    fun `naming a new session goes back to its folders, then out of the flow`() {
        val naming = NavState(false, false, form = true, wizard = null, page = Page.Sessions, hasServer = true, namingSession = true)
        assertEquals(BackMove.ToFolders, backMove(naming))
        val folders = afterBack(naming, BackMove.ToFolders)!!
        assertEquals(BackMove.DismissForm, backMove(folders))
        assertEquals(3, pressesToClose(naming, 10))
    }
}
