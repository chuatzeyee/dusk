package com.chuatzeyee.dusk.deck

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import com.chuatzeyee.deck.core.Host
import com.chuatzeyee.deck.ui.AppViewModel
import com.chuatzeyee.deck.ui.Draft
import com.chuatzeyee.deck.ui.KeyActionState
import com.chuatzeyee.deck.ui.TestConnectionState
import com.chuatzeyee.deck.ui.randomHostKeyId
import com.chuatzeyee.deck.watch.DeckRuntime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.util.UUID

private const val TAG = "Deck"

/** Up to [limit] bytes of [input]. A plain loop: InputStream.readNBytes needs a newer Android than this module's minimum. */
internal fun readAtMost(input: InputStream, limit: Int): ByteArray {
    val buffer = ByteArray(limit)
    var filled = 0
    while (filled < limit) {
        val read = input.read(buffer, filled, limit - filled)
        if (read < 0) break
        filled += read
    }
    return buffer.copyOf(filled)
}

/**
 * Runs the add a server wizard against Deckie's engine. The pages only draw [SessionsNav.wizard];
 * everything that touches a file, the key store or the network is here.
 *
 * A server is saved only once a connection to it has worked, which is the engine's own rule. A
 * setup file's key goes into the same key store, by the same call, as a key Deckie makes itself.
 */
internal class WizardController(
    private val vm: AppViewModel,
    private val runtime: DeckRuntime,
    private val scope: CoroutineScope,
    private val context: Context,
    private val nav: SessionsNav,
) {
    /** The server from a setup file that is being connected to, not saved yet. */
    private var pending: Host? = null
    private var fileUri: Uri? = null

    private val wizard: Wizard get() = nav.wizard ?: Wizard()

    fun update(change: (Wizard) -> Wizard) {
        nav.wizard = change(wizard)
    }

    private fun go(step: WizardStep) = update { it.copy(step = step, error = null) }

    fun choose(path: WizardPath) =
        update { it.copy(path = path, step = if (path == WizardPath.File) WizardStep.OpenFile else WizardStep.Address, error = null) }

    fun addressNext() = update { w ->
        val problem = addressProblem(w)
        if (problem == null) w.copy(step = WizardStep.Login, error = null) else w.copy(error = problem, more = w.more || "port" in problem)
    }

    /** On to the key page, where this phone's key is made without being asked for. */
    fun loginNext(draft: Draft) {
        val problem = loginProblem(wizard.user)
        update { if (problem == null) it.copy(step = WizardStep.Key, error = null) else it.copy(error = problem) }
        if (problem == null) ensureKey(draft)
    }

    fun ensureKey(draft: Draft) {
        if (draft.keyAction is KeyActionState.Idle || draft.keyAction is KeyActionState.Failed) vm.generateKey()
    }

    fun connectByHand() {
        val w = wizard
        update { it.copy(error = null) }
        vm.clearTestState()
        vm.saveHost(serverName(w), w.address.trim(), w.port.trim(), w.user.trim())
    }

    /** The picker came back. `null` means the user backed out of it: stay on the page. */
    fun picked(uri: Uri?) {
        if (uri == null) return
        discardPending() // a file chosen after a failed one replaces it
        go(WizardStep.Working("Reading the setup file."))
        scope.launch {
            val bytes = readFile(uri)
            if (bytes == null) {
                failFile("That file could not be opened. Choose it again, or copy it to this phone first.")
                return@launch
            }
            when (val parsed = parseSetupFile(bytes)) {
                is SetupParse.Bad -> failFile(parsed.sentence)
                is SetupParse.Ok -> import(parsed.file, uri)
            }
        }
    }

    private suspend fun readFile(uri: Uri): ByteArray? = try {
        withContext(Dispatchers.IO) {
            // One byte more than the limit, so an oversized file is noticed without being read whole.
            context.contentResolver.openInputStream(uri)?.use { readAtMost(it, MAX_SETUP_BYTES + 1) }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Could not read the chosen setup file (${e.javaClass.simpleName})")
        null
    }

    private suspend fun import(file: SetupFile, uri: Uri) {
        val keyId = randomHostKeyId()
        val stored = try {
            withContext(Dispatchers.IO) { runtime.keyVault.import(keyId, file.privateKey, null) }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The class only: an exception message from a key parser is not something to put in a log.
            Log.w(TAG, "Could not store the setup file's key (${e.javaClass.simpleName})")
            false
        }
        if (!stored) {
            failFile("The key in the setup file could not be stored on this phone. Try once more.")
            return
        }
        val host = Host(
            id = UUID.randomUUID().toString(), name = file.name, address = file.address, port = file.port,
            user = file.user, keyId = keyId, pinnedHostKey = file.pinnedHostKey, sessions = emptyList(),
        )
        pending = host
        fileUri = uri
        connect(host)
    }

    private fun connect(host: Host) {
        go(WizardStep.Working("Connecting to ${host.name}."))
        vm.clearTestState()
        vm.manageSessions(host)
    }

    private fun failFile(sentence: String) = go(WizardStep.Failed("That file did not work", sentence, canRetry = false))

    fun retry() {
        pending?.let(::connect)
    }

    /**
     * Drops a setup file server that never connected: its key is removed again, unless the engine
     * did save the server (it connected, and only listing sessions failed), which then keeps it.
     */
    fun discardPending() {
        val host = pending ?: return
        pending = null
        fileUri = null
        scope.launch {
            try {
                if (runtime.repo.hosts.first().none { it.keyId == host.keyId }) {
                    withContext(Dispatchers.IO) { runtime.keyVault.delete(host.keyId) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Could not remove an unused key (${e.javaClass.simpleName})")
            }
        }
    }

    /** The engine finished a connection the wizard started. */
    fun onTest(test: TestConnectionState) {
        val fromFile = wizard.path == WizardPath.File
        when (test) {
            is TestConnectionState.Connected -> {
                val names = allSessions(test.result)
                vm.chooseSessions(test.host.id, names)
                vm.clearTestState()
                pending = null
                go(WizardStep.Done(test.host.name, names.size, if (fromFile && fileUri != null) FileState.Kept else FileState.None))
            }
            is TestConnectionState.Failed -> {
                vm.clearTestState()
                val advice = connectAdvice(test.message, fromFile)
                when (wizard.step) {
                    is WizardStep.Working -> go(WizardStep.Failed("Could not connect", advice, canRetry = pending != null))
                    WizardStep.Key -> update { it.copy(error = advice) }
                    // The user went Back while it was trying: say nothing on a page that did not ask, and drop what was being tried.
                    else -> discardPending()
                }
            }
            TestConnectionState.Idle, TestConnectionState.Connecting -> Unit
        }
    }

    /** Deletes the setup file through the document the user picked. A provider may refuse; that is said plainly. */
    fun deleteFile() {
        val uri = fileUri ?: return
        scope.launch {
            val deleted = try {
                withContext(Dispatchers.IO) { DocumentsContract.deleteDocument(context.contentResolver, uri) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "The document provider refused to delete the setup file (${e.javaClass.simpleName})")
                false
            }
            if (deleted) fileUri = null
            update { w ->
                val done = w.step as? WizardStep.Done ?: return@update w
                w.copy(step = done.copy(file = if (deleted) FileState.Deleted else FileState.Refused))
            }
        }
    }

    fun copy(text: String): Boolean {
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        if (clipboard == null) {
            Log.w(TAG, "No clipboard service on this phone")
            return false
        }
        clipboard.setPrimaryClip(ClipData.newPlainText("Dusk", text))
        return true
    }

    /** Hands this phone's public line to any app that sends text, so the user can send it to themselves. */
    fun share(text: String) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        runCatching { context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure {
                Log.w(TAG, "Nothing on this phone can share text", it)
                update { w -> w.copy(error = "Nothing on this phone can share text. Copy it instead.") }
            }
    }

    /** Leaves the wizard, by its last page or by Back. */
    fun close() {
        discardPending()
        nav.wizard = null
        nav.page = Page.Sessions
    }
}
