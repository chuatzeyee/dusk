package com.chuatzeyee.dusk.deck

import com.chuatzeyee.deck.core.validateHost
import com.chuatzeyee.deck.poll.PollResult
import com.chuatzeyee.deck.ui.AUTH_REFUSED_MESSAGE
import com.chuatzeyee.deck.ui.effectivePort

/** The two ways to add a server, and how many pages each takes. */
internal enum class WizardPath(val steps: Int) { File(3), Hand(5) }

/** What became of the setup file after a successful import. */
internal enum class FileState { None, Kept, Deleted, Refused }

/** One page of the wizard. */
internal sealed interface WizardStep {
    data object Start : WizardStep
    data object OpenFile : WizardStep

    /** Reading the file or connecting: nothing to do but wait. */
    data class Working(val sentence: String) : WizardStep

    /** The setup file path stopped. [canRetry] when the file was fine and only the connection failed. */
    data class Failed(val head: String, val sentence: String, val canRetry: Boolean) : WizardStep
    data object Address : WizardStep
    data object Login : WizardStep
    data object Key : WizardStep
    data class Done(val server: String, val sessions: Int, val file: FileState) : WizardStep
}

/** The wizard's whole state. Replaced, never changed in place. */
internal data class Wizard(
    val step: WizardStep = WizardStep.Start,
    val path: WizardPath = WizardPath.File,
    val address: String = "",
    val user: String = "",
    val port: String = "",
    val name: String = "",
    val more: Boolean = false,
    /** The sentence under the current page's input, or over its button. */
    val error: String? = null,
)

/** "Sessions, step 2 of 3". The first page counts against the short path, the one it recommends. */
internal fun stepLabel(wizard: Wizard): String {
    val total = if (wizard.step == WizardStep.Start) WizardPath.File.steps else wizard.path.steps
    val number = when (wizard.step) {
        WizardStep.Start -> 1
        WizardStep.OpenFile, WizardStep.Address -> 2
        WizardStep.Login -> 3
        WizardStep.Key -> 4
        is WizardStep.Working, is WizardStep.Failed, is WizardStep.Done -> total
    }
    return "Sessions, step $number of $total"
}

/** Where Back leads from a wizard page. There is always somewhere. */
internal sealed interface WizardBack {
    /** Leave the wizard. */
    data object Exit : WizardBack
    data class To(val wizard: Wizard) : WizardBack
}

/**
 * Back goes to the previous page; from the first page, and from the last, it leaves. Waiting is no
 * exception: Back from "One moment" returns to choosing a file while the attempt runs out by
 * itself, so nobody is ever held on a page.
 */
internal fun wizardBack(wizard: Wizard): WizardBack {
    fun to(step: WizardStep) = WizardBack.To(wizard.copy(step = step, error = null))
    return when (wizard.step) {
        WizardStep.Start, is WizardStep.Done -> WizardBack.Exit
        WizardStep.OpenFile, WizardStep.Address -> to(WizardStep.Start)
        is WizardStep.Working, is WizardStep.Failed -> to(WizardStep.OpenFile)
        WizardStep.Login -> to(WizardStep.Address)
        WizardStep.Key -> to(WizardStep.Login)
    }
}

/** What the server is called on this phone: the name the user gave, else its address. */
internal fun serverName(wizard: Wizard): String = wizard.name.trim().ifEmpty { wizard.address.trim() }.take(40)

/** The sentence for an address page that cannot go on, by Deckie's own validation, or `null`. */
internal fun addressProblem(wizard: Wizard): String? {
    val errors = validateHost(serverName(wizard).ifEmpty { "x" }, wizard.address.trim(), effectivePort(wizard.port.trim()), "a")
    return when {
        "address" in errors -> "That does not look like a server address. It is a name like dev.example.com or numbers like 203.0.113.5."
        "port" in errors -> "The port is a number from 1 to 65535. Leave it empty if you are not sure."
        else -> null
    }
}

/** The sentence for a login name a server would not take, or `null`. */
internal fun loginProblem(user: String): String? =
    if ("user" in validateHost("x", "example.com", "22", user.trim())) {
        "That does not look like a login name. It is one lowercase word, the one you log in to the server with."
    } else {
        null
    }

/** The one line to paste on the server so that it accepts this phone's [publicKeyLine]. */
internal fun serverCommand(publicKeyLine: String): String = "echo '$publicKeyLine' >> ~/.ssh/authorized_keys"

/** Every session a first connection found: the wizard puts them all on the list. */
internal fun allSessions(result: PollResult): List<String> = (result.views.map { it.name } + result.notAdded).distinct()

internal fun doneSentence(server: String, sessions: Int): String = when (sessions) {
    0 -> "Nothing is running on $server yet. You can start a session from the list."
    1 -> "Found 1 session on $server."
    else -> "Found $sessions sessions on $server."
}

/**
 * What happened and the most likely fix, in everyday words, for a failed connection the engine
 * described as [message]. [fromFile] changes the fix: with a setup file there is no key to add by
 * hand, only a new file to make.
 */
internal fun connectAdvice(message: String, fromFile: Boolean): String = when {
    message == AUTH_REFUSED_MESSAGE && fromFile ->
        "The server did not accept this phone. The setup file may be old. Make a new one on the server and open that."
    message == AUTH_REFUSED_MESSAGE ->
        "The server did not accept this phone. Its line has not been added there yet, or the login name is different."
    message.startsWith("Could not connect to") -> "Cannot reach the server. Check the address, and that this phone is online."
    message.startsWith("Server identity changed") ->
        "This is not the server that was expected, so nothing was sent. Check the address, or make a new setup file."
    message.startsWith("Connection not trusted") -> "You chose not to trust that server, so nothing was saved."
    message.startsWith("Could not list sessions") ->
        "Connected, but the server did not answer about its sessions. Check that tmux is installed there."
    message.startsWith("Key for this host is missing") -> "This phone no longer has its key for the server. Set it up again."
    else -> calm(message)
}
