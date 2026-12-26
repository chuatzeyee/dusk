package com.chuatzeyee.dusk.deck

import androidx.compose.runtime.Composable
import com.chuatzeyee.deck.core.Host
import com.chuatzeyee.deck.core.pickAutoStartHost
import com.chuatzeyee.deck.ui.AppViewModel
import com.chuatzeyee.deck.ui.SessionMenuState
import com.chuatzeyee.deck.ui.TestConnectionState
import com.chuatzeyee.deck.watch.DeckRuntime

/** Picks the one page to show: a pending question first, then a form, then wherever the user is. */
@Composable
internal fun SessionsPages(
    vm: AppViewModel, runtime: DeckRuntime, nav: SessionsNav, snap: Snapshot, ask: WatchAsk, setup: WizardController, pickFile: () -> Unit,
    creator: NewSessionController, tick: Int, leaveSession: () -> Unit, close: () -> Unit,
) {
    val startNew = { creator.begin(snap.sessionFolders) }
    val flow = nav.newFlow
    val chooseSessions = { target: Host ->
        nav.page = Page.Sessions
        vm.clearTestState()
        vm.manageSessions(target)
    }
    val overlay = overlayConfirm(snap.trust, snap.dialog, snap.menu, snap.menuBusy)
    val menu = snap.menu
    val page = nav.page
    val host = snap.host
    val shown = snap.shown
    val connected = snap.test as? TestConnectionState.Connected
    val wizard = nav.wizardFor(snap.hosts)
    when {
        overlay != null -> ConfirmPage(
            overlay.confirm,
            onYes = {
                overlay.yes(vm)
                overlay.forgets?.let { gone -> afterForgetting(vm, nav, snap.hosts, gone) }
            },
            onNo = { overlay.no(vm) },
        )
        wizard != null -> WizardPages(wizard, snap, setup, pickFile)
        menu is SessionMenuState.NewSession && flow == null -> Unit // the flow opens in the same moment, see SessionsEffects
        menu is SessionMenuState.NewSession && flow != null -> when (flow.step) {
            NewStep.Folder -> FolderPage(flow.browser, flow.shortcuts, BrowserActions(creator::open, creator::browse) { creator.useFolder(snap.sessionNames) })
            NewStep.Name -> NamePage(
                flow, snap.menuBusy, menu.error?.let(::calm),
                NameActions(creator::name, creator::claude, creator::toFolders) { creator.start(snap.sessionNames) },
            )
        }
        menu is SessionMenuState.Rename -> RenamePage(menu, snap.menuBusy, vm::confirmRename, vm::dismissMenu)
        host == null || shown == null -> Unit
        page is Page.Chooser && connected != null -> ChooserPage(connected.host, connected.result) { names ->
            vm.chooseSessions(connected.host.id, names)
            vm.clearTestState()
            nav.page = Page.Sessions
        }
        page is Page.Menu -> MenuPage(host.name, menuItems(
            host, snap.hosts.filter { it.id != host.id }, highlighted(snap.rows, nav.wanted)?.name, snap.connected, snap.watchOn,
            menuActions(vm, nav, ask, startNew, chooseSessions),
        ))
        page is Page.Open -> OpenSessionPage(page.session, snap.rows, snap.terminal, terminalActions(vm, nav, leaveSession, close))
        else -> SessionListPage(
            host.name, shown, nav.wanted, nav.note ?: "Sending.".takeIf { snap.answering }, tick,
            listActions(vm, runtime, nav, host, startNew, chooseSessions),
        )
    }
}

/** With a server gone, Deckie moves to another one it can start by itself, if there is one. */
private fun afterForgetting(vm: AppViewModel, nav: SessionsNav, hosts: List<Host>, gone: Host) {
    nav.page = Page.Sessions
    pickAutoStartHost(hosts.filter { it.id != gone.id }, null)?.let { next -> vm.chooseSessions(next.id, next.sessions) }
}

private fun menuActions(vm: AppViewModel, nav: SessionsNav, ask: WatchAsk, startNew: () -> Unit, chooseSessions: (Host) -> Unit) = MenuActions(
    chooseSessions = chooseSessions,
    newSession = startNew,
    rename = { nav.page = Page.Sessions; vm.requestRename(it) },
    end = { nav.page = Page.Sessions; vm.requestKill(it) },
    setWatch = { on ->
        // Asked for only here, when the user turns watching on: never before the feature is wanted.
        if (on) { ask.notifications(); ask.battery() }
        vm.setWatchEnabled(on)
    },
    addServer = { vm.clearTestState(); nav.wizard = Wizard() },
    forget = vm.hostAdmin::requestDelete,
)

private fun terminalActions(vm: AppViewModel, nav: SessionsNav, leaveSession: () -> Unit, close: () -> Unit) = TerminalActions(
    back = leaveSession,
    close = close,
    select = { vm.select(it); nav.page = Page.Open(it) },
    sendRaw = vm::sendRawToTerminal,
    retry = vm::retryTerminal,
    scrollStart = vm::scrollStart,
    scroll = vm::scroll,
)

private fun listActions(
    vm: AppViewModel, runtime: DeckRuntime, nav: SessionsNav, host: Host, startNew: () -> Unit, chooseSessions: (Host) -> Unit,
) = ListActions(
    open = { vm.select(it); nav.page = Page.Open(it) },
    highlight = { nav.wanted = it },
    // Only ever an option of a question that is on screen, sent through Deckie's own checked answer path.
    quick = { answer -> vm.answer(answer.question, answer.index) },
    notice = { action ->
        when (action) {
            NoticeAction.ChooseSessions, NoticeAction.Trust -> chooseSessions(host)
            NoticeAction.NewSession -> startNew()
            NoticeAction.TryNow -> runtime.kick()
            NoticeAction.ReviewKey -> vm.hostAdmin.requestRetrust(host)
            NoticeAction.Servers -> nav.page = Page.Menu
        }
    },
    menu = { nav.page = Page.Menu },
    newSession = startNew,
    end = vm::requestKill,
)

/** The wizard's current page, drawn from its state; every action goes to [setup]. */
@Composable
private fun WizardPages(wizard: Wizard, snap: Snapshot, setup: WizardController, pickFile: () -> Unit) {
    val label = stepLabel(wizard)
    when (val step = wizard.step) {
        WizardStep.Start -> WizardStartPage(label, { setup.choose(WizardPath.File) }, { setup.choose(WizardPath.Hand) })
        WizardStep.OpenFile -> WizardOpenFilePage(label, pickFile)
        is WizardStep.Working -> WizardWorkingPage(label, step)
        is WizardStep.Failed -> WizardFailedPage(label, step, setup::retry, pickFile)
        WizardStep.Address -> WizardAddressPage(label, wizard, { changed -> setup.update { changed } }, setup::addressNext)
        WizardStep.Login -> WizardLoginPage(label, wizard, { changed -> setup.update { changed } }) { setup.loginNext(snap.draft) }
        WizardStep.Key -> WizardKeyPage(
            label, snap.draft.keyAction, snap.test is TestConnectionState.Connecting, wizard.error,
            KeyPageActions(setup::copy, setup::share, setup::connectByHand) { setup.ensureKey(snap.draft) },
        )
        is WizardStep.Done -> WizardDonePage(label, step, setup::deleteFile, setup::close)
    }
}
