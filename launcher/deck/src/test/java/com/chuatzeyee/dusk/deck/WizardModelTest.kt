package com.chuatzeyee.dusk.deck

import com.chuatzeyee.deck.core.Status
import com.chuatzeyee.deck.poll.PollResult
import com.chuatzeyee.deck.ui.AUTH_REFUSED_MESSAGE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WizardModelTest {
    private val hand = Wizard(path = WizardPath.Hand)

    @Test
    fun `each page says where it is in its path`() {
        assertEquals("Sessions, step 1 of 3", stepLabel(Wizard()))
        assertEquals("Sessions, step 1 of 3", stepLabel(hand))
        assertEquals("Sessions, step 2 of 3", stepLabel(Wizard(WizardStep.OpenFile)))
        assertEquals("Sessions, step 3 of 3", stepLabel(Wizard(WizardStep.Working("x"))))
        assertEquals("Sessions, step 3 of 3", stepLabel(Wizard(WizardStep.Failed("a", "b", true))))
        assertEquals("Sessions, step 3 of 3", stepLabel(Wizard(WizardStep.Done("s", 2, FileState.Kept))))
        assertEquals("Sessions, step 2 of 5", stepLabel(hand.copy(step = WizardStep.Address)))
        assertEquals("Sessions, step 3 of 5", stepLabel(hand.copy(step = WizardStep.Login)))
        assertEquals("Sessions, step 4 of 5", stepLabel(hand.copy(step = WizardStep.Key)))
        assertEquals("Sessions, step 5 of 5", stepLabel(hand.copy(step = WizardStep.Done("s", 0, FileState.None))))
    }

    @Test
    fun `Back goes to the previous page and clears its complaint`() {
        fun back(step: WizardStep) = (wizardBack(hand.copy(step = step, error = "x")) as WizardBack.To).wizard
        assertEquals(WizardStep.Start, back(WizardStep.OpenFile).step)
        assertEquals(WizardStep.OpenFile, back(WizardStep.Failed("a", "b", false)).step)
        assertEquals(WizardStep.Start, back(WizardStep.Address).step)
        assertEquals(WizardStep.Address, back(WizardStep.Login).step)
        assertEquals(WizardStep.Login, back(WizardStep.Key).step)
        assertNull(back(WizardStep.Key).error)
    }

    @Test
    fun `Back leaves from the first and last page and never waits`() {
        assertEquals(WizardBack.Exit, wizardBack(Wizard()))
        assertEquals(WizardBack.Exit, wizardBack(Wizard(WizardStep.Done("s", 1, FileState.Kept))))
        assertEquals(WizardStep.OpenFile, (wizardBack(Wizard(WizardStep.Working("x"))) as WizardBack.To).wizard.step)
    }

    @Test
    fun `what was typed survives going back`() {
        val typed = hand.copy(step = WizardStep.Login, address = "dev.example.com", user = "someone")
        assertEquals("dev.example.com", (wizardBack(typed) as WizardBack.To).wizard.address)
    }

    @Test
    fun `an address is checked by the engine's rules, a blank port means 22`() {
        assertNull(addressProblem(hand.copy(address = " dev.example.com ")))
        assertNull(addressProblem(hand.copy(address = "203.0.113.5", port = "2222")))
        assertTrue(addressProblem(hand.copy(address = "")).orEmpty().startsWith("That does not look like a server address"))
        assertTrue(addressProblem(hand.copy(address = "ssh://dev.example.com")).orEmpty().startsWith("That does not look like"))
        assertTrue(addressProblem(hand.copy(address = "dev.example.com", port = "99999")).orEmpty().contains("port"))
    }

    @Test
    fun `a login name is one lowercase word`() {
        assertNull(loginProblem(" someone "))
        assertNotNull(loginProblem(""))
        assertNotNull(loginProblem("Some One"))
        assertNotNull(loginProblem("someone@dev.example.com"))
    }

    @Test
    fun `the server is named after its address unless the user names it`() {
        assertEquals("dev.example.com", serverName(hand.copy(address = " dev.example.com ")))
        assertEquals("Work", serverName(hand.copy(address = "dev.example.com", name = " Work ")))
        assertEquals(40, serverName(hand.copy(address = "a".repeat(60) + ".example.com")).length)
    }

    @Test
    fun `the server command appends exactly the phone's line`() {
        assertEquals("echo 'ssh-ed25519 AAAA deck@titan2' >> ~/.ssh/authorized_keys", serverCommand("ssh-ed25519 AAAA deck@titan2"))
    }

    @Test
    fun `a first connection puts every session it found on the list, once`() {
        val result = PollResult(listOf(view("api", Status.Idle)), notAdded = listOf("web", "api"), alerts = emptyList(), noServer = false)
        assertEquals(listOf("api", "web"), allSessions(result))
        assertEquals("Found 2 sessions on devbox.", doneSentence("devbox", 2))
        assertEquals("Found 1 session on devbox.", doneSentence("devbox", 1))
        assertTrue(doneSentence("devbox", 0).startsWith("Nothing is running on devbox yet."))
    }

    @Test
    fun `every failure says what happened and the likely fix`() {
        assertEquals(
            "Cannot reach the server. Check the address, and that this phone is online.",
            connectAdvice("Could not connect to example.test. Check the address, port, and network.", fromFile = false),
        )
        assertTrue(connectAdvice(AUTH_REFUSED_MESSAGE, fromFile = false).contains("has not been added there yet"))
        assertTrue(connectAdvice(AUTH_REFUSED_MESSAGE, fromFile = true).contains("Make a new one on the server"))
        assertTrue(connectAdvice("Server identity changed! Expected a, got b. Not connecting.", true).startsWith("This is not the server that was expected"))
        assertTrue(connectAdvice("Connection not trusted.", false).startsWith("You chose not to trust"))
        assertTrue(connectAdvice("Could not list sessions on devbox.", false).contains("tmux"))
        assertEquals("Something odd. Really.", connectAdvice("something odd \u2014 really", false))
    }

    @Test
    fun `the easy path never uses the words it promises to avoid`() {
        val easy = listOf(
            connectAdvice(AUTH_REFUSED_MESSAGE, true), connectAdvice("Could not connect to x. Check", true),
            connectAdvice("Server identity changed! x", true), doneSentence("s", 0), doneSentence("s", 3),
        )
        easy.forEach { text ->
            assertFalse(text, Regex("SSH|authorized_keys|ed25519", RegexOption.IGNORE_CASE).containsMatchIn(text))
            assertFalse(text, text.any { it in "\u2014\u2013\u00B7" })
        }
    }

    @Test
    fun `a file is read only up to the limit, however the stream hands it over`() {
        val drip = object : java.io.InputStream() {
            private var sent = 0
            override fun read(): Int = if (sent++ < 10) 'a'.code else -1
            override fun read(b: ByteArray, off: Int, len: Int): Int = if (sent >= 10) -1 else { b[off] = 'a'.code.toByte(); sent++; 1 }
        }
        assertEquals(10, readAtMost(drip, 64).size)
        assertEquals(4, readAtMost(ByteArray(100).inputStream(), 4).size)
    }
}
