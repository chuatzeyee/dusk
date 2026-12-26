package com.chuatzeyee.dusk.ha

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the wizard hands over when it is done: the saved choices, a live connection and the first picture. */
class Connected(val prefs: HaPrefs, val api: HaApi, val snapshot: Snapshot)

/**
 * The setup wizard: find the home, sign in, done. It owns the search and the sign in; the pages only show
 * [state] and call these methods. Nothing is saved until Home Assistant has let the phone in, and the password is
 * passed straight to the one request that needs it.
 *
 * @param probe a transport with short waits for asking "are you a Home Assistant" (on the phone, bound to Wi-Fi)
 * @param startAt a home that is already known (signing in again), which skips the search
 */
class Wizard(
    private val vault: Vault,
    parent: CoroutineScope,
    private val transport: Transport,
    private val probe: () -> Transport,
    private val lan: Lan,
    private val io: CoroutineDispatcher,
    private val clock: () -> Long,
    startAt: Found? = null,
    private val onDone: (Connected) -> Unit,
) {
    private val scope = CoroutineScope(parent.coroutineContext + SupervisorJob(parent.coroutineContext[Job]))
    private var searchJob: Job? = null
    private var workJob: Job? = null
    private var flowId: String? = null
    @Volatile private var deaf = false
    private var connected: Connected? = null
    private var finished = false

    var state by mutableStateOf(if (startAt != null) WizardState(step = WizardStep.SIGN_IN, home = startAt) else WizardState())
        private set

    init {
        if (startAt == null) search()
    }

    /** Stops the search and anything in flight. Called when the wizard's page leaves. */
    fun close() = scope.cancel()

    // ---- step 1: finding ----

    fun search() {
        searchJob?.cancel()
        deaf = false
        val wifi = lan.wifi() != null
        state = state.copy(
            step = WizardStep.FIND, finds = emptyList(), searching = true, lookedHarder = false, onWifi = wifi, message = null,
            usualTried = USUAL_ADDRESSES.size, scanned = 0, vpn = lan.vpn(), deaf = false,
        )
        searchJob = scope.launch {
            searchQuick(lan, probe(), io, onDeaf = { deaf = true }).onCompletion { cause -> if (cause == null) state = state.copy(searching = false, deaf = deaf) }.collect(::add)
        }
    }

    fun lookHarder() {
        searchJob?.cancel()
        state = state.copy(
            searching = true, lookedHarder = true, message = null,
            scanned = lan.wifi()?.let(::scanHosts).orEmpty().size, vpn = lan.vpn(),
        )
        searchJob = scope.launch {
            searchHarder(lan, probe(), io).onCompletion { cause -> if (cause == null) state = state.copy(searching = false) }.collect(::add)
        }
    }

    private fun add(found: Found) {
        state = state.copy(finds = merge(state.finds, found))
    }

    /**
     * Enter with nothing else in focus: the page's large button, when it needs nothing typed. A found home is only
     * ever chosen by this, by its button or by its row, never by itself.
     */
    fun enter() {
        val button = primaryOf(state) ?: return
        if (button.enabled && button.action != WizardAction.SUBMIT) act(button.action)
    }

    fun activate(row: WizardRow) {
        when (row) {
            is WizardRow.Home -> choose(row.found)
            is WizardRow.Action -> act(row.action)
        }
    }

    /** Does what a button or row stands for. [WizardAction.SUBMIT] is done by the page, which holds what was typed. */
    fun act(action: WizardAction) {
        if (state.busy) return
        when (action) {
            WizardAction.CHOOSE -> state.finds.singleOrNull()?.let(::choose)
            WizardAction.LOOK_HARDER -> lookHarder()
            WizardAction.SEARCH_AGAIN, WizardAction.OTHER_HOME -> search()
            WizardAction.TYPE_ADDRESS -> show(WizardStep.ADDRESS)
            WizardAction.USE_TOKEN -> show(WizardStep.TOKEN)
            WizardAction.USE_PASSWORD -> show(WizardStep.SIGN_IN)
            WizardAction.SEE_HOME -> finish()
            WizardAction.SUBMIT -> Unit
        }
    }

    private fun show(step: WizardStep, message: String? = null) {
        if (step != WizardStep.FIND) searchJob?.cancel()
        state = state.copy(step = step, searching = if (step == WizardStep.FIND) state.searching else false, busy = false, message = message)
    }

    fun choose(found: Found) {
        when {
            !found.ready -> state = state.copy(message = WizardWords.NOT_SET_UP_YET)
            found.passwords -> { state = state.copy(home = found); show(WizardStep.SIGN_IN) }
            else -> { state = state.copy(home = found); show(WizardStep.TOKEN, LoginWords.NO_PASSWORDS) }
        }
    }

    /**
     * A typed address: checked, then asked as typed. When no port was typed and that fails, the other usual port is
     * tried (8123 after the plain address). A typed address may be confirmed by the weaker sign too.
     */
    fun submitAddress(text: String) {
        val base = when (val checked = checkAddress(text)) {
            is AddressCheck.Bad -> { state = state.copy(message = checked.sentence); return }
            is AddressCheck.Ok -> checked.base
        }
        val tries = if (hostOf(base) != base.substringAfter("://")) listOf(base) else listOf(base, "$base:${HA_PORTS.first()}")
        work {
            val answers = withContext(io) {
                val prober = probe()
                val seen = mutableListOf<Probe>()
                for (address in tries) {
                    seen += probe(prober, address, weak = true)
                    if (seen.last() is Probe.Home) break
                }
                seen
            }
            val result = answers.lastOrNull() as? Probe.Home
            when {
                result != null -> {
                    state = state.copy(busy = false)
                    choose(Found(null, result.base, passwords = result.passwords, ready = result.ready))
                }
                answers.any { it == Probe.NotHome } -> fail(Problem.NOT_HOME_ASSISTANT.sentence)
                else -> fail(WizardWords.NOTHING_THERE)
            }
        }
    }

    // ---- step 2: signing in ----

    fun signIn(name: String, password: String) {
        val home = state.home ?: return
        if (name.isBlank()) { state = state.copy(message = WizardWords.NEED_NAME); return }
        if (password.isEmpty()) { state = state.copy(message = WizardWords.NEED_PASSWORD); return }
        work { settle(home, withContext(io) { LoginFlow(transport, home.base).begin(name, password) }) }
    }

    fun submitCode(code: String) {
        val home = state.home ?: return
        val id = flowId ?: return show(WizardStep.SIGN_IN, LoginWords.TOOK_TOO_LONG)
        if (code.isBlank()) { state = state.copy(message = WizardWords.NEED_CODE); return }
        work { settle(home, withContext(io) { LoginFlow(transport, home.base).code(id, code) }) }
    }

    fun submitToken(token: String) {
        val home = state.home ?: return
        val typed = token.trim()
        if (typed.isEmpty()) { state = state.copy(message = WizardWords.NEED_TOKEN); return }
        if (typed.any { it.code !in PRINTABLE }) { state = state.copy(message = WizardWords.TOKEN_SHAPE); return }
        work { connect(home, Secret.LongLived(typed), null) }
    }

    private suspend fun settle(home: Found, result: LoginResult) {
        when (result) {
            is LoginResult.SignedIn -> connect(home, Secret.Refresh(result.refreshToken), result.access)
            is LoginResult.NeedsCode -> {
                flowId = result.flowId
                show(WizardStep.CODE, if (result.wrong) LoginWords.WRONG_CODE else null)
            }
            is LoginResult.Refused -> if (result.startOver) { flowId = null; show(WizardStep.SIGN_IN, result.sentence) } else fail(result.sentence)
            is LoginResult.Trouble -> fail(result.problem.sentence)
        }
    }

    /** The phone is let in: read the home once, and only then keep the sign in and the address. */
    private suspend fun connect(home: Found, secret: Secret, access: Access?) {
        val outcome = withContext(io) {
            val old = vault.prefs()
            val sameHome = old.address == home.base
            val api = HaApi(Connection(listOfNotNull(home.base, old.awayAddress.takeIf { sameHome && it.isNotEmpty() }), secret), transport, clock, access)
            api.states().then { entities ->
                vault.saveToken(secret.encoded()).then {
                    val name = home.name ?: (api.homeName() as? Outcome.Ok)?.value
                    val next = (if (sameHome) old else HaPrefs()).copy(address = home.base, homeName = name.orEmpty())
                    vault.savePrefs(next)
                    Outcome.Ok(Connected(next, api, snapshotOf(entities, api.areas())))
                }
            }
        }
        when (outcome) {
            is Outcome.Fail -> fail(if (outcome.problem == Problem.TOKEN_LOST) WizardWords.NOT_KEPT else outcome.problem.sentence)
            is Outcome.Ok -> {
                connected = outcome.value
                flowId = null
                state = state.copy(
                    step = WizardStep.CONNECTED, busy = false, message = null,
                    summary = connectedSummary(outcome.value.prefs.homeName, outcome.value.snapshot),
                )
            }
        }
    }

    // ---- step 3, and going back ----

    fun finish() {
        val done = connected ?: return
        if (finished) return
        finished = true
        onDone(done)
    }

    /**
     * One page back, never a trap: while it is working Back stops the work, on an inner page it shows the page
     * before (the finds are simply shown again, nothing is chosen), and on the first page, or once the wizard has
     * handed over, it answers false and the caller leaves.
     */
    fun back(): Boolean {
        if (finished) return false
        if (state.busy) {
            workJob?.cancel()
            state = state.copy(busy = false)
            return true
        }
        when (state.step) {
            WizardStep.FIND -> return false
            WizardStep.ADDRESS -> show(WizardStep.FIND)
            WizardStep.SIGN_IN -> if (state.finds.isEmpty()) search() else show(WizardStep.FIND)
            WizardStep.CODE -> { flowId = null; show(WizardStep.SIGN_IN) }
            WizardStep.TOKEN -> if (state.home?.passwords != false) show(WizardStep.SIGN_IN) else show(WizardStep.FIND)
            WizardStep.CONNECTED -> finish()
        }
        return true
    }

    private fun work(block: suspend () -> Unit) {
        if (state.busy) return
        searchJob?.cancel()
        state = state.copy(busy = true, searching = false, message = null)
        workJob = scope.launch { block() }
    }

    private fun fail(sentence: String) {
        state = state.copy(busy = false, message = sentence)
    }

    private companion object {
        val PRINTABLE = 0x21..0x7E
    }
}
