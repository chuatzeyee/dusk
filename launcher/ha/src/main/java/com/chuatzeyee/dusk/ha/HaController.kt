package com.chuatzeyee.dusk.ha

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** One live connection. A new object restarts the watching loop. */
class Session(val api: HaApi)

/** The row that is open, by key so it survives the list changing under it. [more] is the pin and hide choices. */
data class Opened(val key: String, val more: Boolean, val index: Int)

/**
 * The state of the screen and everything that changes it. Compose reads the state; keys and taps call the methods.
 * Network and disk work runs on [io]; state is only touched on the caller's (main) dispatcher.
 */
class HaController(
    private val store: Vault,
    private val scope: CoroutineScope,
    private val transport: Transport = UrlTransport(),
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = { System.nanoTime() / NANOS_PER_MS },
    private val lan: Lan = NoLan,
    private val probe: () -> Transport = { transport },
    /** How often the picture is refreshed while watched. */
    private val refreshMs: Long = REFRESH_MS,
    /** False for a caller that only shows a few entities (the pins on the launcher's home): rooms are not asked for. */
    private val rooms: Boolean = true,
    /** False for a caller that must never start the setup wizard by itself. */
    private val wizardOnStart: Boolean = true,
) {
    var ready by mutableStateOf(false); private set
    var prefs by mutableStateOf(HaPrefs()); private set
    var session by mutableStateOf<Session?>(null); private set
    /** The last picture the server gave. The screen draws [shown], which adds what was just asked for. */
    var snapshot by mutableStateOf<Snapshot?>(null); private set

    /** Entities as they will most likely be once the server has done what was just asked, so tiles change at once. */
    private var pending by mutableStateOf(mapOf<String, Entity>())
    private val landed = mutableSetOf<String>()

    /** What the screen shows: the server's picture, with each just-asked change already in place. */
    val shown: Snapshot? by derivedStateOf {
        val guesses = pending
        snapshot?.let { s -> if (guesses.isEmpty()) s else s.copy(entities = s.entities.map { guesses[it.id] ?: it }) }
    }

    var problem by mutableStateOf<Problem?>(null); private set
    var pages by mutableStateOf(listOf<Page>(Page.Overview)); private set
    var query by mutableStateOf(""); private set
    var opened by mutableStateOf<Opened?>(null); private set
    var notice by mutableStateOf<String?>(null); private set
    /** The setup wizard, while its page is showing. */
    var wizard by mutableStateOf<Wizard?>(null); private set
    var awayMessage by mutableStateOf<String?>(null); private set

    private var highlightKey by mutableStateOf<String?>(null)
    private var highlightIndex by mutableStateOf(NONE)
    private var noticeJob: Job? = null
    private val nudge = Channel<Unit>(Channel.CONFLATED)

    val page: Page get() = pages.last()

    /** The room on screen, when the page is a room that still exists. */
    val room: Room? by derivedStateOf {
        val current = page as? Page.RoomPage
        val shot = shown
        if (current == null || shot == null) null else arrange(shot).rooms.firstOrNull { it.id == current.roomId }
    }

    /** The entities of the page when it is a list of entities, else empty. */
    val pageEntities: List<Entity> by derivedStateOf {
        val shot = shown
        when {
            shot == null -> emptyList()
            page is Page.RoomPage -> room?.entities.orEmpty()
            page == Page.OnNow -> onNow(shot.entities)
            page == Page.Elsewhere -> arrange(shot).elsewhere
            else -> emptyList()
        }
    }

    /** The rows of the page. Keys are made unique here, because the list on screen insists on it. */
    val rows: List<Row> by derivedStateOf { pageRows().distinctBy { it.key } }

    private fun pageRows(): List<Row> {
        val shot = shown
        return when (val current = page) {
            Page.Setup, Page.Away, is Page.Camera -> emptyList()
            Page.Manage -> manageRows(shot, prefs)
            else -> when {
                shot == null -> if (problem != null) troubleRows() else emptyList()
                current == Page.Overview -> overviewRows(shot, prefs, query)
                else -> entityRows(pageEntities, room?.name.orEmpty(), query)
            }
        }
    }

    val header: Header by derivedStateOf {
        headerOf(page, shown, problem, room, pageEntities, query, lines.size)
    }

    val lines: List<Line> by derivedStateOf { rows.filterIsInstance<Line>() }

    /** Whether the page is drawn as tiles (the home and its rooms) and not as a plain list (settings, trouble). */
    val tiled: Boolean get() = shown != null && page != Page.Manage

    /** The page as bands of tiles. A room, or any list of entities, gets its labels from the kinds of things in it. */
    val bands: List<Band> by derivedStateOf {
        val shot = shown
        if (shot == null) emptyList() else bandsOf(rows, shot, grouped = page != Page.Overview && query.isBlank())
    }

    /** The index in [lines] of the highlighted row, or -1. Follows the row by key, and by place once it is gone. */
    val highlight: Int by derivedStateOf {
        val all = lines
        val byKey = highlightKey?.let { key -> all.indexOfFirst { it.key == key } } ?: NONE
        when {
            all.isEmpty() || highlightIndex == NONE -> NONE
            byKey >= 0 -> byKey
            else -> highlightIndex.coerceIn(0, all.lastIndex)
        }
    }

    /** The controls of the open row, worked out from the newest state so a stepped temperature keeps stepping. */
    val openControls: List<Control> by derivedStateOf {
        val open = opened
        val line = open?.let { o -> lines.firstOrNull { it.key == o.key } }
        when {
            open == null || line == null -> emptyList()
            open.more -> moreOf(line, prefs)
            else -> controlsOf(line, shown)?.first.orEmpty()
        }
    }

    // ---- starting, watching ----

    /** Reads what is saved. Called once when the screen appears. */
    suspend fun start() {
        val (saved, connection) = withContext(io) { store.prefs() to store.connection() }
        prefs = saved
        when (connection) {
            is Outcome.Ok -> session = Session(HaApi(connection.value, transport, clock))
            is Outcome.Fail -> {
                session = null
                if (wizardOnStart) {
                    pages = listOf(Page.Setup)
                    openWizard(known = connection.problem == Problem.TOKEN_LOST)
                }
            }
        }
        ready = true
    }

    /**
     * Keeps the picture fresh for as long as the caller keeps this running (the screen runs it only while visible).
     * A refused token ends the loop: asking again and again with a bad token can get the phone banned by the server.
     */
    suspend fun watch(current: Session) {
        if (problem?.needsNewToken == true) return
        var areas: Outcome<AreasPayload>? = null
        var areasAt = 0L
        while (true) {
            when (val states = withContext(io) { current.api.states() }) {
                is Outcome.Fail -> {
                    problem = states.problem
                    if (states.problem.needsNewToken) { snapshot = null; return }
                }
                is Outcome.Ok -> {
                    val known = areas?.takeIf { clock() - areasAt < AREAS_REFRESH_MS }
                    val payload = when {
                        !rooms -> Outcome.Ok(AreasPayload(emptyList()))
                        else -> known ?: withContext(io) { current.api.areas() }.also { areas = it; areasAt = clock() }
                    }
                    snapshot = snapshotOf(states.value, payload)
                    // The server has had its say on everything that was asked before this picture was fetched.
                    pending = pending - landed
                    landed.clear()
                    problem = null
                }
            }
            withTimeoutOrNull(if (problem == null) refreshMs else maxOf(refreshMs, RETRY_MS)) { nudge.receive() }
        }
    }

    private var stamp: String? = null

    /**
     * For a caller that stays on screen behind other things (the pins on the launcher's home): reads what is saved
     * again, starts over only when the connection was saved anew since last time, and then watches. After a refused
     * token this returns at once, every time, until the connection is saved again.
     */
    suspend fun keepFresh() {
        val saved = withContext(io) { store.stamp() }
        if (saved != stamp) {
            stamp = saved
            problem = null
            snapshot = null
            start()
        } else {
            prefs = withContext(io) { store.prefs() }
        }
        session?.let { watch(it) }
    }

    private fun retry() {
        problem = null
        scope.launch {
            when (val connection = withContext(io) { store.connection() }) {
                is Outcome.Ok -> session = Session(HaApi(connection.value, transport, clock))
                is Outcome.Fail -> problem = connection.problem
            }
        }
    }

    // ---- moving around ----

    private fun resetList() {
        query = ""
        opened = null
        highlightKey = null
        highlightIndex = NONE
    }

    private fun go(next: Page) {
        pages = pages + next
        resetList()
        awayMessage = null
        if (next == Page.Setup) openWizard(known = true)
    }

    /** Whether the page has a page before it, which is when the top row shows Back. */
    val canGoBack: Boolean get() = pages.size > 1 || (page == Page.Setup && wizard?.state?.let(::hasPrevious) == true)

    /**
     * One level up, and never a trap. Each press does exactly one thing: closes an open row, clears what was typed,
     * goes to the page before, or answers false, which tells the screen to close.
     */
    fun back(): Boolean = when {
        page == Page.Setup && wizard?.back() == true -> true
        page == Page.Setup -> leaveWizard()
        opened != null -> { opened = null; true }
        query.isNotEmpty() -> { resetList(); true }
        pages.size > 1 -> { pages = pages.dropLast(1); resetList(); true }
        else -> false
    }

    fun type(c: Char) {
        if (page == Page.Setup || page == Page.Away || page is Page.Camera || (c == ' ' && query.isEmpty())) return
        query += c
        opened = null
        highlightKey = null
        highlightIndex = 0
    }

    /** Removes the last typed letter. False when nothing was typed, so the key is left alone. */
    fun erase(): Boolean {
        if (query.isEmpty()) return false
        query = query.dropLast(1)
        opened = null
        highlightKey = null
        highlightIndex = if (query.isEmpty()) NONE else 0
        return true
    }

    /** Moves the highlight. False when the page has no rows to move over. */
    fun move(by: Int): Boolean {
        val all = lines
        if (all.isEmpty()) return false
        val next = if (highlight == NONE) (if (by > 0) 0 else all.lastIndex) else (highlight + by).coerceIn(0, all.lastIndex)
        highlightIndex = next
        highlightKey = all[next].key
        opened = null
        return true
    }

    /** Moves along the controls of the open row. */
    fun moveControl(by: Int) {
        val open = opened ?: return
        val last = openControls.lastIndex
        if (last >= 0) opened = open.copy(index = (open.index + by).coerceIn(0, last))
    }

    // ---- acting ----

    /** Enter: act on the highlighted row, or on the chosen control when a row is open. */
    fun enter() {
        val open = opened
        if (open != null) chooseControl(open.index) else lines.getOrNull(highlight)?.let(::activate)
    }

    /** Shift Enter or a long press: the pin and hide choices of a row. */
    fun more(line: Line? = lines.getOrNull(highlight)) {
        if (line == null || moreOf(line, prefs).isEmpty()) return
        point(line)
        opened = Opened(line.key, more = true, index = 0)
    }

    /** A digit while a row is open picks that control. Returns false when the digit meant nothing here. */
    fun digit(n: Int): Boolean {
        if (opened == null || n !in 1..openControls.size) return false
        chooseControl(n - 1)
        return true
    }

    fun activate(line: Line) {
        point(line)
        val controls = controlsOf(line, shown)
        if (controls != null) {
            opened = if (opened?.key == line.key && opened?.more == false) null else Opened(line.key, more = false, index = controls.second)
            return
        }
        opened = null
        when (val target = line.target) {
            is Target.OpenRoom -> go(Page.RoomPage(target.roomId))
            is Target.Go -> go(target.page)
            is Target.Pick -> choose(target.choice)
            is Target.Confirm -> Unit   // always has controls, handled above
            is Target.Device -> when (val tap = shown?.entity(target.entityId)?.let(::tapOf)) {
                is Tap.Act -> send(tap.call)
                is Tap.Open -> Unit   // handled above
                Tap.ReadOnly, null -> say("${line.title} only reports. There is nothing to switch.")
            }
        }
    }

    fun chooseControl(index: Int) {
        val control = openControls.getOrNull(index) ?: return
        opened = if (control.keepOpen) opened?.copy(index = index) else null
        choose(control.choice)
    }

    private fun point(line: Line) {
        highlightKey = line.key
        highlightIndex = lines.indexOfFirst { it.key == line.key }.coerceAtLeast(0)
    }

    private fun choose(choice: Choice) {
        when (choice) {
            is Choice.Call -> send(choice.call)
            is Choice.Pin -> { savePrefs(prefs.withPin(choice.key)); say("Pinned to the top") }
            is Choice.Unpin -> { savePrefs(prefs.withoutPin(choice.key)); say("Unpinned") }
            is Choice.HideRoom -> { savePrefs(prefs.hiding(choice.roomId)); say("Hidden. Bring it back in Home settings.") }
            is Choice.ShowRoom -> savePrefs(prefs.showing(choice.roomId))
            Choice.Forget -> forget()
            Choice.Retry -> retry()
            Choice.Leave -> Unit
        }
    }

    /** A button on a card (cooler, warmer, play, next, open, stop, close): send it, without opening anything. */
    fun press(call: ServiceCall) = send(call)

    /** A level dragged on a tile: a lamp's brightness, a fan's speed, how open a blind is. */
    fun level(entityId: String, percent: Int) {
        shown?.entity(entityId)?.let { levelCall(it, percent) }?.let(::send)
    }

    /** Opens one camera large. */
    fun openCamera(entityId: String) = go(Page.Camera(entityId))

    /** A picture from the server (a camera still, album art), or null when there is none. */
    suspend fun picture(path: String): ByteArray? {
        val current = session ?: return null
        return withContext(io) { current.api.picture(path) }
    }

    /**
     * Sends a call. The tile changes at once to what the server will most likely say; if the server refuses, it
     * quietly goes back and one sentence says why.
     */
    private fun send(call: ServiceCall) {
        val current = session ?: return say(Problem.NOT_SET_UP.sentence)
        say(call.said)
        val before = shown?.entity(call.entityId)
        val guess = before?.let { predicted(it, call) }
        if (guess != null && guess != before) pending = pending + (call.entityId to guess)
        scope.launch {
            when (val result = withContext(io) { current.api.call(call) }) {
                is Outcome.Ok -> {
                    delay(SETTLE_MS)
                    landed += call.entityId
                    nudge.trySend(Unit)
                }
                is Outcome.Fail -> {
                    pending = pending - call.entityId
                    say(result.problem.sentence)
                    if (result.problem.needsNewToken) { problem = result.problem; snapshot = null }
                }
            }
        }
    }

    private fun say(text: String) {
        notice = text
        noticeJob?.cancel()
        noticeJob = scope.launch { delay(NOTICE_MS); notice = null }
    }

    private fun savePrefs(next: HaPrefs) {
        prefs = next
        scope.launch { withContext(io) { store.savePrefs(next) } }
    }

    private fun forget() {
        scope.launch {
            withContext(io) { store.forget() }
            session = null
            snapshot = null
            problem = null
            prefs = HaPrefs()
            pages = listOf(Page.Setup)
            resetList()
            openWizard(known = false)
        }
    }

    // ---- the wizard, and the away address ----

    /** Starts the wizard. With a home already [known] it opens on signing in; Back from there searches again. */
    private fun openWizard(known: Boolean) {
        wizard?.close()
        val home = prefs.address.takeIf { known && it.isNotEmpty() }?.let { Found(prefs.homeName.ifEmpty { null }, it) }
        wizard = Wizard(store, scope, transport, probe, lan, io, clock, home, ::connected)
    }

    /** Back on the wizard's first page: up a page when there is one. False when the screen should close. */
    private fun leaveWizard(): Boolean {
        wizard?.close()
        wizard = null
        if (pages.size <= 1) return false
        pages = pages.dropLast(1)
        resetList()
        return true
    }

    private fun connected(done: Connected) {
        wizard?.close()
        wizard = null
        prefs = done.prefs
        snapshot = done.snapshot
        problem = null
        session = Session(done.api)
        pages = listOf(Page.Overview)
        resetList()
        if (done.api.usingAway) say("Connected through the away address.")
    }

    /** Saves the address for when away from home. Empty removes it. It is tried whenever the home address is silent. */
    fun saveAway(text: String) {
        val checked = checkOptionalAddress(text)
        if (checked is AddressCheck.Bad) { awayMessage = checked.sentence; return }
        val next = prefs.copy(awayAddress = (checked as? AddressCheck.Ok)?.base.orEmpty())
        prefs = next
        scope.launch {
            val connection = withContext(io) { store.savePrefs(next); store.connection() }
            if (connection is Outcome.Ok) session = Session(HaApi(connection.value, transport, clock))
            back()
            say(if (next.awayAddress.isEmpty()) "The away address is removed." else "Saved. It is used when the home address does not answer.")
        }
    }

    private companion object {
        const val NONE = -1
        const val NANOS_PER_MS = 1_000_000L
        const val REFRESH_MS = 5_000L
        const val RETRY_MS = 15_000L
        const val AREAS_REFRESH_MS = 60_000L
        const val SETTLE_MS = 400L
        const val NOTICE_MS = 5_000L
    }
}
