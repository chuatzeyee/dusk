package com.chuatzeyee.dusk.deck

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.chuatzeyee.deck.ui.AppViewModel
import com.chuatzeyee.deck.ui.HostDialog
import com.chuatzeyee.deck.ui.PendingTrust
import com.chuatzeyee.deck.ui.SessionMenuState

/** Where the Sessions screen is. The add a server wizard sits over these, see [SessionsNav.wizard]. */
internal sealed interface Page {
    data object Sessions : Page
    data class Open(val session: String) : Page
    data class Chooser(val hostId: String) : Page
    data object Menu : Page
}

/** The screen's own place: the page, the row the user moved to, and a passing note for the footer. */
internal class SessionsNav {
    var page: Page by mutableStateOf(Page.Sessions)
    var wanted: String? by mutableStateOf(null)
    var note: String? by mutableStateOf(null)

    /** The new session flow while it is open. */
    var newFlow: NewFlow? by mutableStateOf(null)

    /** The add a server wizard while it is open. With no server at all it shows from its first page anyway. */
    var wizard: Wizard? by mutableStateOf(null)

    fun wizardFor(hosts: List<com.chuatzeyee.deck.core.Host>): Wizard? = wizard ?: Wizard().takeIf { hosts.isEmpty() }
}

internal fun SessionMenuState.isForm(): Boolean = when (this) {
    is SessionMenuState.NewSession, is SessionMenuState.Rename, is SessionMenuState.KillConfirm -> true
    SessionMenuState.Closed, is SessionMenuState.Open -> false
}

/** A yes or no question that sits over whatever page is showing, and what each answer does. */
internal class Overlay(
    val confirm: Confirm,
    val yes: (AppViewModel) -> Unit,
    val no: (AppViewModel) -> Unit,
    /** The server that saying yes forgets, if this is that question. */
    val forgets: com.chuatzeyee.deck.core.Host? = null,
)

/**
 * Deckie's pending questions as full pages, most pressing first: trusting a server's key, then
 * forgetting or trusting a server again, then ending a session.
 */
internal fun overlayConfirm(trust: PendingTrust?, dialog: HostDialog?, menu: SessionMenuState, menuBusy: Boolean): Overlay? = when {
    trust != null -> Overlay(
        Confirm(
            head = "Is this your server",
            body = "This phone has not met ${trust.address} before. On a network you trust, say yes. To be sure, compare the code below with the one your server shows.",
            detail = trust.fingerprint,
            yes = "Yes, trust it",
            backdrop = true,
            no = "No",
        ),
        yes = { it.resolveTrust(true) },
        no = { it.resolveTrust(false) },
    )
    dialog is HostDialog.ConfirmDelete -> Overlay(
        Confirm(
            head = "Forget ${dialog.host.name}",
            body = "Its key is removed from this phone. The sessions on the server keep running.",
            yes = "Forget it",
            no = "Keep it",
        ),
        yes = { it.hostAdmin.confirmDelete() },
        no = { it.hostAdmin.dismiss() },
        forgets = dialog.host,
    )
    dialog is HostDialog.ConfirmRetrust -> Overlay(
        Confirm(
            head = "Key changed",
            body = "${dialog.host.name} now shows the ${dialog.change.keyType} key below, not the one this phone trusted. " +
                "Go on only if you know why, for example the server was reinstalled. Deckie will ask you to confirm the new key once more.",
            detail = dialog.change.got,
            yes = "Trust it again",
            no = "Leave it",
        ),
        yes = { it.hostAdmin.confirmRetrust() },
        no = { it.hostAdmin.dismiss() },
    )
    menu is SessionMenuState.KillConfirm -> Overlay(
        Confirm(
            head = "End ${menu.name}",
            body = "This closes the tmux session and whatever is running in it.",
            yes = if (menuBusy) "Ending" else "End it",
            no = "Keep it",
            error = menu.error?.let(::calm),
            busy = menuBusy,
        ),
        yes = { it.confirmKill() },
        no = { it.dismissMenu() },
    )
    else -> null
}
