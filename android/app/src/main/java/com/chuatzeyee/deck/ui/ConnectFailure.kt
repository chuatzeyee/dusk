package com.chuatzeyee.deck.ui

import net.schmizz.sshj.userauth.UserAuthException

/** Shown when the server was reached but would not accept this phone's key. */
const val AUTH_REFUSED_MESSAGE = "The server refused this phone's key. Add the public key to the server, then try again."

/**
 * The user-facing sentence for a connection attempt to [address] that failed with [error]. A
 * refused key is told apart from an unreachable server, because the fix is different: the first
 * means the public key is not on the server yet, the second means address, port or network. The
 * raw exception text is never shown.
 */
fun connectFailureMessage(error: Exception, address: String): String =
    if (error is UserAuthException) AUTH_REFUSED_MESSAGE
    else "Could not connect to $address. Check the address, port, and network."
