package com.chuatzeyee.deck.poll

import com.chuatzeyee.deck.core.StatusTracker
import com.chuatzeyee.deck.ssh.Exec
import com.chuatzeyee.deck.ssh.ExecResult
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class PollerIdleTest {
    @Test
    fun `each view says how long ago its session last changed, by the host's clock`() = runTest {
        val sep = "\u001f"
        val list = "1000\napi${sep}940${sep}80${sep}24${sep}/srv/api${sep}claude\nweb${sep}1005${sep}80${sep}24${sep}/srv/web${sep}bash\n"
        val exec = Exec { command, _ -> if (command.startsWith("date")) ExecResult(0, list, "") else ExecResult(0, "", "") }
        val views = Poller("h", exec, SyncTracker(StatusTracker())).tick(listOf("api", "web")).views.associateBy { it.name }
        assertEquals(60L, views.getValue("api").idleSeconds)
        assertEquals("a session ahead of the clock is not negative", 0L, views.getValue("web").idleSeconds)
    }
}
