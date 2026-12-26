package com.chuatzeyee.dusk.deck

import com.chuatzeyee.deck.core.Status
import com.chuatzeyee.deck.ui.HostDialog
import com.chuatzeyee.deck.ui.IdentityChange
import com.chuatzeyee.deck.ui.PendingTrust
import com.chuatzeyee.deck.ui.SessionMenuState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NavTest {
    private val noActions = MenuActions({}, {}, {}, {}, {}, {}, {})

    @Test
    fun `the current server is the active one, else the one Deckie would start`() {
        val unready = host(sessions = emptyList(), id = "h0", name = "new")
        val ready = host(id = "h1")
        assertEquals("h1", currentHost(listOf(unready, ready), active = null)?.id)
        assertEquals("h0", currentHost(listOf(unready, ready), active = unready)?.id)
        assertEquals("h0", currentHost(listOf(unready), active = null)?.id)
        assertEquals("h1", currentHost(listOf(ready), active = host(id = "deleted"))?.id)
        assertNull(currentHost(emptyList(), active = ready))
    }

    @Test
    fun `the current server is the stored copy, not the view model's older one`() {
        val stored = host(sessions = listOf("api", "web", "new"))
        assertEquals(stored, currentHost(listOf(stored), active = host(sessions = listOf("api"))))
    }

    @Test
    fun `trusting a server comes before every other question and shows the fingerprint`() {
        val overlay = overlayConfirm(
            PendingTrust("example.test", "SHA256:abc", "ED25519"),
            HostDialog.ConfirmDelete(host()), SessionMenuState.KillConfirm("api"), menuBusy = false,
        )
        assertEquals("Is this your server", overlay?.confirm?.head)
        assertEquals("SHA256:abc", overlay?.confirm?.detail)
    }

    @Test
    fun `forgetting a server returns to the list`() {
        val overlay = overlayConfirm(null, HostDialog.ConfirmDelete(host()), SessionMenuState.Closed, false)
        assertEquals("Forget devbox", overlay?.confirm?.head)
        assertEquals("h1", overlay?.forgets?.id)
    }

    @Test
    fun `trusting a changed key shows the new key`() {
        val dialog = HostDialog.ConfirmRetrust(host(), IdentityChange("SHA256:old", "SHA256:new", "ED25519"))
        assertEquals("SHA256:new", overlayConfirm(null, dialog, SessionMenuState.Closed, false)?.confirm?.detail)
    }

    @Test
    fun `ending a session waits while it runs and rewords tmux's error`() {
        val busy = overlayConfirm(null, null, SessionMenuState.KillConfirm("api", error = "can't find session \u2014 api"), menuBusy = true)
        assertTrue(busy?.confirm?.busy == true)
        assertEquals("Can't find session. Api.", busy?.confirm?.error)
    }

    @Test
    fun `nothing pending means no question`() {
        assertNull(overlayConfirm(null, null, SessionMenuState.Closed, false))
        assertNull(overlayConfirm(null, null, SessionMenuState.NewSession(""), false))
        assertTrue(SessionMenuState.NewSession("").isForm())
        assertTrue(SessionMenuState.KillConfirm("api").isForm())
        assertFalse(SessionMenuState.Closed.isForm())
    }

    @Test
    fun `the header counts the other sessions that need the user`() {
        val rows = sessionRows(listOf(asking("api"), asking("web"), view("job", Status.Finished)), listOf("api", "web", "job"))
        assertEquals("2 more need you", othersLine(rows, "api"))
        assertEquals("1 more needs you", othersLine(rows.take(2), "api"))
        assertNull(othersLine(rows.take(1), "api"))
    }

    @Test
    fun `the menu offers session changes only over a live link and for the highlighted row`() {
        val offline = menuItems(host(), emptyList(), session = "api", connected = false, watchOn = true, actions = noActions).map { it.name }
        assertEquals(listOf("Shown sessions", "Background watch", "Add a server", "Forget server"), offline)
        val online = menuItems(host(), listOf(host(id = "h2", name = "other")), "api", connected = true, watchOn = false, actions = noActions)
        assertEquals(
            listOf("Shown sessions", "New session", "Rename api", "End api", "Background watch", "Switch to other", "Add a server", "Forget server"),
            online.map { it.name },
        )
        assertEquals("2 chosen", online[0].value)
        assertEquals("Off", online[4].value)
        assertFalse(menuItems(host(), emptyList(), null, true, true, noActions).any { it.name.startsWith("Rename") })
    }
}
