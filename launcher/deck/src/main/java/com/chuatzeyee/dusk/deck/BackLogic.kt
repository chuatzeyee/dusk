package com.chuatzeyee.dusk.deck

/**
 * Where the Sessions screen is, reduced to what decides where Back leads. [wizard] is the add a
 * server wizard as it shows: open, or standing in because there is no server yet.
 */
internal data class NavState(
    val trust: Boolean,
    val dialog: Boolean,
    val form: Boolean,
    val wizard: Wizard?,
    val page: Page,
    val hasServer: Boolean,
    /** True on the second page of the new session flow, where Back returns to the folders. */
    val namingSession: Boolean = false,
)

/** The one thing a press of Back (or Escape, or the Back word in the top row) does. Never nothing. */
internal sealed interface BackMove {
    /** At the top: leave the Sessions screen. */
    data object Close : BackMove
    data object DenyTrust : BackMove
    data object DismissDialog : BackMove
    data object DismissForm : BackMove

    /** From naming a new session back to choosing its folder. */
    data object ToFolders : BackMove

    /** Out of the wizard, to the list. */
    data object LeaveWizard : BackMove
    data class WizardTo(val wizard: Wizard) : BackMove
    data object LeaveSession : BackMove
    data object ToList : BackMove
}

/**
 * Decides Back, in the order the pages stack: a question over everything, then the wizard, then a
 * form, then the page itself. Every state has a move, and every move ends nearer the top.
 */
internal fun backMove(state: NavState): BackMove {
    val wizard = state.wizard
    return when {
        state.trust -> BackMove.DenyTrust
        state.dialog -> BackMove.DismissDialog
        wizard != null -> when (val back = wizardBack(wizard)) {
            WizardBack.Exit -> if (state.hasServer) BackMove.LeaveWizard else BackMove.Close
            is WizardBack.To -> BackMove.WizardTo(back.wizard)
        }
        state.form && state.namingSession -> BackMove.ToFolders
        state.form -> BackMove.DismissForm
        else -> when (state.page) {
            is Page.Open -> BackMove.LeaveSession
            is Page.Chooser, Page.Menu -> BackMove.ToList
            Page.Sessions -> BackMove.Close
        }
    }
}

/** Whether the top row shows Back: only when Back goes somewhere other than out. Close is always there. */
internal fun showsBack(state: NavState): Boolean = backMove(state) != BackMove.Close

/** The state after [move], or `null` once the screen has closed. What the screen does for real, without the engine. */
internal fun afterBack(state: NavState, move: BackMove): NavState? = when (move) {
    BackMove.Close -> null
    BackMove.DenyTrust -> state.copy(trust = false)
    BackMove.DismissDialog -> state.copy(dialog = false)
    BackMove.DismissForm -> state.copy(form = false, namingSession = false)
    BackMove.ToFolders -> state.copy(namingSession = false)
    BackMove.LeaveWizard -> state.copy(wizard = null, page = Page.Sessions)
    is BackMove.WizardTo -> state.copy(wizard = move.wizard)
    BackMove.LeaveSession, BackMove.ToList -> state.copy(page = Page.Sessions)
}
