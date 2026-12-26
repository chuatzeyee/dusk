package com.chuatzeyee.dusk.deck

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import com.chuatzeyee.deck.core.FolderListing
import com.chuatzeyee.deck.core.RemoteFolder
import com.chuatzeyee.deck.core.Status
import com.chuatzeyee.deck.poll.LinkState
import com.chuatzeyee.deck.poll.PollResult
import com.chuatzeyee.deck.ui.KeyActionState
import com.chuatzeyee.deck.ui.PendingTrust
import com.chuatzeyee.deck.ui.SessionMenuState
import com.chuatzeyee.dusk.kit.DesignCanvas
import com.chuatzeyee.dusk.kit.LocalPalette
import com.chuatzeyee.dusk.kit.LocalScale
import com.chuatzeyee.dusk.kit.LocalType
import com.chuatzeyee.dusk.kit.loadType
import com.chuatzeyee.dusk.kit.paletteOf
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Draws every wizard page and the session pages to PNG files in deck/build/shots, at the Titan 2's
 * own numbers: 1440 px square at density 2, laid out on the launcher's 480 unit canvas.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w720dp-h720dp-xhdpi")
class ScreenshotTest {
    private val line = KeyFixtures.HOST_KEY_LINE.substringBeforeLast(' ') + " deck@titan2"
    private val file = Wizard(path = WizardPath.File)
    private val hand = Wizard(path = WizardPath.Hand, address = "dev.example.com", user = "someone")
    private val keyActions = KeyPageActions({ true }, {}, {}, {})
    private val listActions = ListActions({}, {}, {}, {}, {}, {}, {})
    private val views = listOf(
        asking("api", "Bash command\nnpm run test\nDo you want to proceed?", listOf("Yes", "Yes, and do not ask again for npm run test", "No, and tell Claude what to do differently")).copy(path = "/home/someone/api", idleSeconds = 40),
        view("launcher", Status.Finished, path = "/home/someone/titan2", idle = 190),
        view("website", Status.Working, path = "/home/someone/site", idle = 2),
        view("notes", Status.Idle, path = "/home/someone/notes", idle = 7_300),
        view("scratch", Status.Off, path = "/home/someone", idle = 200_000),
    )
    private val names = views.map { it.name }

    /** [short] is the height left while a text field has focus and the system's toolbar holds the bottom of the screen. */
    @Composable
    private fun Frame(theme: String, back: Boolean, short: Boolean, content: @Composable () -> Unit) {
        val type = loadType(LocalContext.current)
        DesignCanvas(480f) {
            CompositionLocalProvider(
                LocalPalette provides paletteOf(theme), LocalType provides type, LocalScale provides 1f,
                LocalPageNav provides PageNav(back = ({}).takeIf { back }, close = {}),
            ) {
                Box(Modifier.fillMaxSize().background(Color(0xFF3A3A3A))) {
                    Box(if (short) Modifier.fillMaxWidth().height(300.dp) else Modifier.fillMaxSize()) { content() }
                }
            }
        }
    }

    /** One picture at full height and one at 300 units, as short-<name>. */
    private fun shot(name: String, theme: String = "nightfall", back: Boolean = true, content: @Composable () -> Unit) {
        captureRoboImage("build/shots/$name.png") { Frame(theme, back, short = false, content) }
        captureRoboImage("build/shots/short-$name.png") { Frame(theme, back, short = true, content) }
    }

    private fun at(wizard: Wizard, step: WizardStep) = wizard.copy(step = step)
    private fun label(wizard: Wizard, step: WizardStep) = stepLabel(at(wizard, step))

    // ---- the wizard, setup file path ----

    @Test fun wizardStart() = shot("wizard-1-start", back = false) { WizardStartPage(stepLabel(Wizard()), {}, {}) }
    @Test fun wizardStartPaper() = shot("wizard-1-start-paper", "paper", back = false) { WizardStartPage(stepLabel(Wizard()), {}, {}) }
    @Test fun fileOpen() = shot("wizard-file-2-open") { WizardOpenFilePage(label(file, WizardStep.OpenFile)) {} }
    @Test fun fileWorking() = WizardStep.Working("Connecting to My server.").let { step -> shot("wizard-file-3-connecting") { WizardWorkingPage(label(file, step), step) } }
    @Test fun fileDone() = WizardStep.Done("My server", 3, FileState.Kept).let { step -> shot("wizard-file-3-connected") { WizardDonePage(label(file, step), step, {}, {}) } }
    @Test fun fileDoneDeleted() = WizardStep.Done("My server", 3, FileState.Deleted).let { step -> shot("wizard-file-3-connected-file-deleted") { WizardDonePage(label(file, step), step, {}, {}) } }
    @Test fun fileDoneRefused() = WizardStep.Done("My server", 3, FileState.Refused).let { step -> shot("wizard-file-3-connected-file-kept") { WizardDonePage(label(file, step), step, {}, {}) } }
    @Test fun fileBad() = WizardStep.Failed("That file did not work", (parseSetupFile("hello".toByteArray()) as SetupParse.Bad).sentence, false).let { step ->
        shot("wizard-file-3-bad-file") { WizardFailedPage(label(file, step), step, {}, {}) }
    }
    @Test fun fileCannotConnect() = WizardStep.Failed("Could not connect", connectAdvice("Could not connect to 203.0.113.5. Check", true), true).let { step ->
        shot("wizard-file-3-cannot-connect") { WizardFailedPage(label(file, step), step, {}, {}) }
    }

    // ---- the wizard, by hand ----

    @Test fun handAddressEmpty() = shot("wizard-hand-2-address-empty") { WizardAddressPage(label(hand, WizardStep.Address), Wizard(path = WizardPath.Hand), {}, {}) }
    @Test fun handAddress() = shot("wizard-hand-2-address") { WizardAddressPage(label(hand, WizardStep.Address), hand, {}, {}) }
    @Test fun handAddressMore() = shot("wizard-hand-2-address-more") { WizardAddressPage(label(hand, WizardStep.Address), hand.copy(more = true, port = "2222", name = "Work"), {}, {}) }
    @Test fun handAddressWrong() = hand.copy(address = "ssh://dev example").let { w -> shot("wizard-hand-2-address-wrong") { WizardAddressPage(label(hand, WizardStep.Address), w.copy(error = addressProblem(w)), {}, {}) } }
    @Test fun handLogin() = shot("wizard-hand-3-login") { WizardLoginPage(label(hand, WizardStep.Login), hand, {}, {}) }
    @Test fun handKey() = shot("wizard-hand-4-key") { WizardKeyPage(label(hand, WizardStep.Key), KeyActionState.Generated(line), false, null, keyActions) }
    @Test fun handKeyMaking() = shot("wizard-hand-4-key-making") { WizardKeyPage(label(hand, WizardStep.Key), KeyActionState.InProgress, false, null, keyActions) }
    @Test fun handKeyRefused() = shot("wizard-hand-4-key-not-accepted") {
        WizardKeyPage(label(hand, WizardStep.Key), KeyActionState.Generated(line), false, connectAdvice(com.chuatzeyee.deck.ui.AUTH_REFUSED_MESSAGE, false), keyActions)
    }
    @Test fun handDone() = WizardStep.Done("dev.example.com", 0, FileState.None).let { step -> shot("wizard-hand-5-connected") { WizardDonePage(label(hand, step), step, {}, {}) } }
    @Test fun trustQuestion() = shot("wizard-hand-trust-question") {
        val overlay = checkNotNull(overlayConfirm(PendingTrust("dev.example.com", KeyFixtures.HOST_KEY_FINGERPRINT, "ED25519"), null, SessionMenuState.Closed, false))
        ConfirmPage(overlay.confirm, {}, {})
    }

    // ---- the session pages ----

    @Test fun sessions() = shot("sessions-list", back = false) { SessionListPage("My server", situation(host(names, name = "My server"), up(views), false), null, null, 1, listActions) }
    @Test fun sessionsPaper() = shot("sessions-list-paper", "paper", back = false) { SessionListPage("My server", situation(host(names, name = "My server"), up(views), false), null, null, 1, listActions) }
    @Test fun sessionsSecond() = shot("sessions-list-second-row", back = false) { SessionListPage("My server", situation(host(names, name = "My server"), up(views), false), "launcher", null, 1, listActions) }
    @Test fun sessionsEachStatus() = shot("sessions-each-status", back = false) {
        val each = listOf(view("asking", Status.Waiting, question("asking", "Allow reading notes.txt?"), idle = 5), view("finished", Status.Finished, idle = 70), view("working", Status.Working, idle = 1),
            view("answered", Status.Waiting, idle = 3), view("idle", Status.Idle, idle = 4_000), view("off", Status.Off, idle = 90_000))
        SessionListPage("My server", situation(host(each.map { it.name }, name = "My server"), up(each), false), "working", null, 2, listActions)
    }
    @Test fun sessionsQuiet() = shot("sessions-all-quiet", back = false) { SessionListPage("My server", situation(host(names, name = "My server"), up(views.drop(2)), false), null, null, 1, listActions) }
    @Test fun sessionsDown() = shot("sessions-not-connected", back = false) { SessionListPage("My server", situation(host(names, name = "My server"), LinkState.Down("x", 8), false), null, null, 1, listActions) }
    @Test fun sessionsEmpty() = shot("sessions-nothing-running", back = false) { SessionListPage("My server", situation(host(names, name = "My server"), up(emptyList(), noServer = true), false), null, null, 1, listActions) }
    @Test fun menu() = shot("sessions-menu") {
        MenuPage("My server", menuItems(host(names, name = "My server"), emptyList(), "api", true, true, MenuActions({}, {}, {}, {}, {}, {}, {})))
    }
    @Test fun chooser() = shot("sessions-chooser") {
        ChooserPage(host(names.take(2), name = "My server"), PollResult(views.take(2), listOf("website", "notes"), emptyList(), false)) {}
    }
    // ---- a new session ----

    private val folders = listOf("titan2" to true, "site" to true, "notes" to false, "Downloads" to false, "old projects" to false, "api" to true, ".config" to false)
        .mapIndexed { i, (name, git) -> RemoteFolder(name, 1_000L - i, git) }
    private val atHome = Browser().opened(FolderListing("/home/someone", folders, false), asHome = true)
    private val deep = atHome.opened(FolderListing("/home/someone/titan2/launcher", listOf("app", "deck", "kit", "scene", "gradle").map { RemoteFolder(it, 5, false) }, false), asHome = false)
    private val browserActions = BrowserActions({}, {}, {})
    private val shortcuts = listOf("/home/someone/api", "/home/someone/titan2", "/home/someone/site")
    private val naming = NewFlow(step = NewStep.Name, browser = deep, name = "launcher")
    private val nameActions = NameActions({}, {}, {}, {})

    @Test fun foldersOpening() = shot("new-1-folders-opening") { FolderPage(Browser(loading = true), shortcuts, browserActions) }
    @Test fun foldersHome() = shot("new-1-folders-home") { FolderPage(atHome, shortcuts, browserActions) }
    @Test fun foldersDeep() = shot("new-1-folders-deep") { FolderPage(deep, shortcuts, browserActions) }
    @Test fun foldersFilter() = shot("new-1-folders-filter") { FolderPage(atHome.typed('t').typed('i'), shortcuts, browserActions) }
    @Test fun foldersHidden() = shot("new-1-folders-hidden-a-to-z") { FolderPage(atHome.copy(hidden = true, az = true), shortcuts, browserActions) }
    @Test fun foldersError() = shot("new-1-folders-not-allowed") { FolderPage(atHome.failed(folderFailure("Permission denied")), shortcuts, browserActions) }
    @Test fun foldersEmpty() = shot("new-1-folders-empty") { FolderPage(deep.copy(folders = emptyList()), shortcuts, browserActions) }
    @Test fun nameAndStart() = shot("new-2-name") { NamePage(naming, false, null, nameActions) }
    @Test fun nameShell() = shot("new-2-name-shell") { NamePage(naming.copy(claude = false), false, null, nameActions) }
    @Test fun nameStarting() = shot("new-2-starting") { NamePage(naming, true, null, nameActions) }
    @Test fun nameTaken() = shot("new-2-name-taken") { NamePage(naming.copy(nameError = newNameProblem("launcher", listOf("launcher"))), false, null, nameActions) }
    @Test fun nameError() = shot("new-2-server-said-no") { NamePage(naming, false, calm("duplicate session: launcher"), nameActions) }
    @Test fun endSession() = shot("sessions-end-question") {
        ConfirmPage(checkNotNull(overlayConfirm(null, null, SessionMenuState.KillConfirm("api"), false)).confirm, {}, {})
    }
}
