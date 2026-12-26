package com.chuatzeyee.deck.ui

import net.schmizz.sshj.userauth.UserAuthException
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.IOException

class ConnectFailureTest {
    @Test
    fun `a refused key says the key is not on the server yet`() {
        assertEquals(AUTH_REFUSED_MESSAGE, connectFailureMessage(UserAuthException("Exhausted available authentication methods"), "example.test"))
    }

    @Test
    fun `anything else points at the address and the network, never at the raw error`() {
        assertEquals(
            "Could not connect to example.test. Check the address, port, and network.",
            connectFailureMessage(IOException("java.net.SocketTimeoutException: secret detail"), "example.test"),
        )
    }
}
