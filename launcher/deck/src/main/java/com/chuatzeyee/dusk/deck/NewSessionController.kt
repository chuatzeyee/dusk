package com.chuatzeyee.dusk.deck

import android.util.Log
import com.chuatzeyee.deck.core.RemoteFolders
import com.chuatzeyee.deck.ui.AppViewModel
import com.chuatzeyee.deck.watch.DeckRuntime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Runs the new session flow against Deckie's engine: folder listings go over the connection that is
 * already open (one command per look, see [RemoteFolders]), and the session itself is created by
 * Deckie's own session menu, the same code its "New session" dialog used.
 */
internal class NewSessionController(
    private val vm: AppViewModel,
    private val runtime: DeckRuntime,
    private val scope: CoroutineScope,
    private val nav: SessionsNav,
) {
    /** Counts looks, so an answer that arrives after a newer look was started is dropped. */
    private var looks = 0

    private fun change(transform: (NewFlow) -> NewFlow) {
        nav.newFlow = nav.newFlow?.let(transform)
    }

    fun browse(transform: (Browser) -> Browser) = change { it.copy(browser = transform(it.browser)) }

    /** Opens the flow at the home folder. [sessionFolders] become the shortcut chips. */
    fun begin(sessionFolders: List<String>) {
        nav.newFlow = NewFlow(shortcuts = sessionFolders.filter { it.isNotBlank() }.distinct())
        nav.page = Page.Sessions
        vm.requestNewSession()
        open(null)
    }

    /** Looks inside [path] (`null` for home). On any failure the browser stays where it was and says why. */
    fun open(path: String?) {
        val asHome = path == null
        if (path != null && !RemoteFolders.isSendable(path)) {
            browse { it.failed("That folder has a name this phone cannot send.") }
            return
        }
        val exec = runtime.pollingExec()
        if (exec == null) {
            browse { it.failed("Not connected to the server right now. Try again in a moment.") }
            return
        }
        val look = ++looks
        browse { it.copy(loading = true, error = null) }
        scope.launch {
            val outcome: (Browser) -> Browser = try {
                val result = exec.run(RemoteFolders.listCommand(path), null)
                val listing = RemoteFolders.parse(result.stdout)
                when {
                    listing == null -> { b -> b.failed(folderFailure(result.stderr)) }
                    // The folder could be entered but not read: say so, and stay where it was.
                    listing.folders.isEmpty() && "permission denied" in result.stderr.lowercase() -> { b -> b.failed(folderFailure(result.stderr)) }
                    else -> { b -> b.opened(listing, asHome) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("Deck", "Could not list a folder (${e.javaClass.simpleName})")
                val failed: (Browser) -> Browser = { b -> b.failed("The connection dropped. Try again in a moment.") }
                failed
            }
            if (look == looks) browse(outcome)
        }
    }

    /** On to naming, with a name suggested from the folder unless one was already typed for it. */
    fun useFolder(existing: Collection<String>) = change { flow ->
        val path = flow.browser.path ?: return@change flow
        flow.copy(step = NewStep.Name, name = suggestName(path, existing), nameError = null)
    }

    fun toFolders() = change { it.copy(step = NewStep.Folder, nameError = null) }

    fun name(text: String) = change { it.copy(name = text, nameError = null) }

    fun claude(on: Boolean) = change { it.copy(claude = on) }

    fun start(existing: Collection<String>) {
        val flow = nav.newFlow ?: return
        val name = flow.name.trim()
        val problem = newNameProblem(name, existing)
        change { it.copy(nameError = problem, started = name.takeIf { problem == null }) }
        if (problem == null) vm.confirmNewSession(name, flow.browser.path.orEmpty(), flow.claude)
    }

    /** The engine closed its new session state: it was created (land on it) or the flow was left. */
    fun finished() {
        nav.newFlow?.started?.let { nav.wanted = it }
        nav.newFlow = null
    }
}
