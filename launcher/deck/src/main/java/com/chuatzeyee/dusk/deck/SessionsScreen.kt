package com.chuatzeyee.dusk.deck

import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.chuatzeyee.deck.core.Host
import com.chuatzeyee.deck.core.pickAutoStartHost
import com.chuatzeyee.deck.poll.LinkState
import com.chuatzeyee.deck.ssh.TerminalState
import com.chuatzeyee.deck.ui.AppViewModel
import com.chuatzeyee.deck.ui.Draft
import com.chuatzeyee.deck.ui.HostDialog
import com.chuatzeyee.deck.ui.PendingTrust
import com.chuatzeyee.deck.ui.SessionMenuState
import com.chuatzeyee.deck.ui.TestConnectionState
import com.chuatzeyee.deck.watch.DeckEngine
import com.chuatzeyee.deck.watch.DeckRuntime
import kotlinx.coroutines.delay

private const val NOTE_MS = 4_000L
private const val TICK_MS = 450L

/**
 * Deckie inside the launcher, full screen: first time setup, the session list, and an open
 * session. It keeps its own place and handles Back itself; [onClose] is called when Back is
 * pressed on the list (or on setup, before any server exists).
 *
 * Everything behind it is Deckie's own engine: its view model, its shared connection, its key
 * store. The connection is held while this screen is showing (and the activity is resumed) or
 * "Watch in background" is on, exactly as Deckie itself does.
 */
@Composable
fun SessionsScreen(onClose: () -> Unit) {
    val appContext = LocalContext.current.applicationContext
    val runtime = remember(appContext) { DeckEngine.runtime(appContext) }
    val vm: AppViewModel = viewModel()
    VisibleWhileShown(runtime, onLeave = vm::leaveDeckScreen)
    // null until the stored servers have really loaded, so setup is never flashed at someone who has one.
    val hosts by produceState<List<Host>?>(null, runtime) { runtime.repo.hosts.collect { value = it } }
    val loaded = hosts
    if (loaded == null) {
        BackHandler(onBack = onClose)
        CompositionLocalProvider(LocalPageNav provides PageNav(back = null, close = onClose)) { Page(label = "Sessions", head = null) {} }
    } else {
        SessionsContent(vm, runtime, loaded, onClose)
    }
}

/** Tells Deckie's engine when this screen is really in front: that is its cue to connect and poll quickly. */
@Composable
private fun VisibleWhileShown(runtime: DeckRuntime, onLeave: () -> Unit) {
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, runtime) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> runtime.setVisible(true)
                Lifecycle.Event.ON_PAUSE -> runtime.setVisible(false)
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            runtime.setVisible(false)
            onLeave()
        }
    }
}

/** The server the screen is about: the one Deckie made active, else the one it would start by itself. */
internal fun currentHost(hosts: List<Host>, active: Host?): Host? =
    hosts.firstOrNull { it.id == active?.id } ?: pickAutoStartHost(hosts, null) ?: hosts.firstOrNull()

/** Everything the screen reads from Deckie's engine at one moment, gathered once so the pages share one picture. */
internal data class Snapshot(
    val hosts: List<Host>,
    val host: Host?,
    val shown: Situation?,
    /** The link state for [host], see [linkFor]. */
    val link: LinkState,
    val test: TestConnectionState,
    val trust: PendingTrust?,
    val dialog: HostDialog?,
    val menu: SessionMenuState,
    val menuBusy: Boolean,
    val terminal: TerminalState,
    val answering: Boolean,
    val watchOn: Boolean,
    val draft: Draft,
) {
    val rows: List<SessionRow> get() = (shown as? Situation.Listing)?.rows.orEmpty()

    /** Every tmux session on the server, on the list or not: a new one must not take any of their names. */
    val sessionNames: List<String> get() = (link as? LinkState.Up)?.result?.let { it.views.map { v -> v.name } + it.notAdded }.orEmpty()
    val sessionFolders: List<String> get() = (link as? LinkState.Up)?.result?.views?.map { it.path }.orEmpty()
    val connected: Boolean get() = link is LinkState.Up
}

@Composable
private fun snapshot(vm: AppViewModel, runtime: DeckRuntime, hosts: List<Host>): Snapshot {
    // Collected only so the view model's own copy of the servers stays current: its chooseSessions reads it.
    vm.hosts.collectAsState()
    val activeHost by vm.activeHost.collectAsState()
    val test by vm.testState.collectAsState()
    val link by vm.link.collectAsState()
    val host = currentHost(hosts, activeHost)
    val live = host != null && runtime.activeHostId == host.id
    return Snapshot(
        hosts = hosts,
        host = host,
        shown = host?.let { situation(it, linkFor(it, link, live), test is TestConnectionState.Connecting) },
        link = host?.let { linkFor(it, link, live) } ?: LinkState.Connecting,
        test = test,
        trust = vm.pendingTrust.collectAsState().value,
        dialog = vm.hostAdmin.dialog.collectAsState().value,
        menu = vm.menuState.collectAsState().value,
        menuBusy = vm.actionInFlight.collectAsState().value,
        terminal = vm.terminalState.collectAsState().value,
        answering = vm.answerInFlight.collectAsState().value,
        watchOn = vm.watchEnabled.collectAsState().value,
        draft = vm.draft.collectAsState().value,
    )
}

@Composable
private fun SessionsContent(vm: AppViewModel, runtime: DeckRuntime, hosts: List<Host>, onClose: () -> Unit) {
    val snap = snapshot(vm, runtime, hosts)
    val nav = remember { SessionsNav() }
    val ask = rememberWatchAsk()
    val scope = rememberCoroutineScope()
    val appContext = LocalContext.current.applicationContext
    val setup = remember(vm, runtime, scope) { WizardController(vm, runtime, scope, appContext, nav) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument(), setup::picked)
    val pickFile = {
        // Any kind of file: a setup file saved from a chat or a mail app rarely keeps a JSON type.
        runCatching { picker.launch(arrayOf("*/*")) }.onFailure {
            Log.w("Deck", "No file picker on this phone", it)
            setup.update { w -> w.copy(step = WizardStep.Failed("No way to open files", "This phone has no app for choosing a file. Set the server up by hand.", canRetry = false)) }
        }
        Unit
    }
    val creator = remember(vm, runtime, scope) { NewSessionController(vm, runtime, scope, nav) }
    val leaveSession = {
        vm.leaveDeckScreen()
        nav.page = Page.Sessions
    }
    SessionsEffects(vm, nav, snap, ask, setup, creator, leaveSession)
    // The clock behind the working mark: it only runs while some session is at work.
    val working = snap.rows.any { it.mood == Mood.Working }
    val tick by produceState(0, working) {
        while (working) {
            delay(TICK_MS)
            value++
        }
    }

    val state = NavState(
        trust = snap.trust != null, dialog = snap.dialog != null, form = snap.menu.isForm(),
        wizard = nav.wizardFor(hosts), page = nav.page, hasServer = hosts.isNotEmpty(),
        namingSession = nav.newFlow?.step == NewStep.Name,
    )
    val goBack = {
        when (val move = backMove(state)) {
            BackMove.Close -> onClose()
            BackMove.DenyTrust -> vm.resolveTrust(false)
            BackMove.DismissDialog -> vm.hostAdmin.dismiss()
            BackMove.DismissForm -> vm.dismissMenu()
            BackMove.ToFolders -> creator.toFolders()
            BackMove.LeaveWizard -> setup.close()
            is BackMove.WizardTo -> {
                if (state.wizard?.step is WizardStep.Failed) setup.discardPending()
                nav.wizard = move.wizard
            }
            BackMove.LeaveSession -> leaveSession()
            BackMove.ToList -> { vm.clearTestState(); nav.page = Page.Sessions }
        }
    }
    val close = {
        // Nothing is left waiting on an answer nobody will give.
        if (snap.trust != null) vm.resolveTrust(false)
        if (snap.dialog != null) vm.hostAdmin.dismiss()
        if (snap.menu.isForm()) vm.dismissMenu()
        setup.discardPending()
        onClose()
    }
    val inTerminal = state.wizard == null && !state.trust && !state.dialog && !state.form && state.page is Page.Open
    BackHandler(onBack = goBack)
    CompositionLocalProvider(LocalPageNav provides PageNav(back = goBack.takeIf { showsBack(state) }, close = close)) {
        // Escape is Back everywhere except in the open terminal, where it belongs to Claude.
        Box(
            Modifier.fillMaxSize().onPreviewKeyEvent { event ->
                val escape = event.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_ESCAPE
                if (!escape || inTerminal) return@onPreviewKeyEvent false
                if (event.type == KeyEventType.KeyDown) goBack()
                true
            },
        ) { SessionsPages(vm, runtime, nav, snap, ask, setup, pickFile, creator, tick, leaveSession, close) }
    }
}

/** The screen's reactions to the engine: where a finished connection leads, passing notes, an alert's tap, the one time permission ask. */
@Composable
private fun SessionsEffects(
    vm: AppViewModel, nav: SessionsNav, snap: Snapshot, ask: WatchAsk, setup: WizardController, creator: NewSessionController, leaveSession: () -> Unit,
) {
    // The new session flow lives exactly as long as the engine's own "new session" state.
    LaunchedEffect(snap.menu) {
        val creating = snap.menu is SessionMenuState.NewSession
        if (creating && nav.newFlow == null) creator.begin(snap.sessionFolders)
        if (!creating && nav.newFlow != null) creator.finished()
    }
    val refusal by vm.answerRefusal.collectAsState()
    val watchAsk by vm.watchAskState.collectAsState()
    val pendingSession by DeckHome.pendingSession.collectAsState()
    val listing = snap.shown is Situation.Listing
    val page = nav.page

    LaunchedEffect(snap.test) {
        val state = snap.test
        when {
            // A connection the wizard started is the wizard's to finish.
            nav.wizardFor(snap.hosts) != null -> setup.onTest(state)
            state is TestConnectionState.Connected -> nav.page = Page.Chooser(state.host.id)
            state is TestConnectionState.Failed -> {
                nav.note = calm(state.message)
                vm.clearTestState()
            }
        }
    }
    LaunchedEffect(refusal) {
        refusal?.let {
            nav.note = calm(it)
            vm.clearAnswerRefusal()
        }
    }
    LaunchedEffect(nav.note) {
        if (nav.note != null) {
            delay(NOTE_MS)
            nav.note = null
        }
    }
    // A tap on an alert: straight into that session, once there is a list to find it in.
    LaunchedEffect(pendingSession, listing) {
        val session = pendingSession
        if (session != null && listing) {
            vm.select(session)
            nav.page = Page.Open(session)
            DeckHome.pendingSession.value = null
        }
    }
    // Watching defaults to on, so nobody ever flips the switch that would ask: ask once, the first time there is a list.
    LaunchedEffect(watchAsk, listing) {
        val state = watchAsk
        if (state != null && state.enabled && !state.asked && listing) {
            ask.notifications()
            vm.markPermissionsAsked()
        }
    }
    // A session that was open and has ended has no terminal to show: back to the list. A link that
    // merely dropped does not close it, since the terminal has its own connection and may be fine.
    LaunchedEffect(page, snap.shown) {
        if (page is Page.Open && listing && snap.rows.none { it.name == page.session }) leaveSession()
    }
}
