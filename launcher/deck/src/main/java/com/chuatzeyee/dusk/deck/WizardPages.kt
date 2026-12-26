package com.chuatzeyee.dusk.deck

import android.view.KeyEvent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.chuatzeyee.dusk.kit.LocalPalette
import com.chuatzeyee.dusk.kit.T

/** A page with no text field takes the keys itself. */
@Composable
private fun keyRoot(onKey: (KeyEvent) -> Boolean): Modifier {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    return Modifier.keys(focus, onKey)
}

@Composable
internal fun WizardStartPage(label: String, onFile: () -> Unit, onHand: () -> Unit) {
    val keys = keyRoot { event ->
        when {
            isEnter(event.keyCode) || digitOf(event.unicodeChar) == 1 -> { onFile(); true }
            digitOf(event.unicodeChar) == 2 -> { onHand(); true }
            else -> false
        }
    }
    WizardFrame(label, "Connect to your coding server", "Enter picks the first. 1 or 2 picks either.", keys) {
        Spacer(Modifier.height(16.dp))
        Choice("1", "I have a setup file", "The quickest way. Your server makes the file, you open it here.", filled = true, onClick = onFile)
        Spacer(Modifier.height(10.dp))
        Choice("2", "Set it up by hand", "Type the server's address and tell it about this phone yourself.", filled = false, onClick = onHand)
    }
}

@Composable
internal fun WizardOpenFilePage(label: String, onChoose: () -> Unit) {
    val keys = keyRoot { event -> isEnter(event.keyCode).also { if (it) onChoose() } }
    WizardFrame(label, "Open the setup file", "Enter opens your files.", keys) {
        Say("It is usually in Downloads and is called dusk-setup.json.", Modifier.padding(top = 12.dp), size = 17)
        Row(Modifier.padding(top = 20.dp)) { Act("Choose the file", primary = true, onClick = onChoose) }
    }
}

@Composable
internal fun WizardWorkingPage(label: String, step: WizardStep.Working) {
    val keys = keyRoot { false }
    WizardFrame(label, "One moment", "This takes a few seconds. Back stops waiting.", keys) {
        Say(step.sentence, Modifier.padding(top = 12.dp), size = 17)
    }
}

@Composable
internal fun WizardFailedPage(label: String, step: WizardStep.Failed, onRetry: () -> Unit, onAnother: () -> Unit) {
    val first = if (step.canRetry) onRetry else onAnother
    val keys = keyRoot { event -> isEnter(event.keyCode).also { if (it) first() } }
    val hint = if (step.canRetry) "Enter tries again." else "Enter lets you choose again."
    WizardFrame(label, step.head, hint, keys) {
        Say(step.sentence, Modifier.padding(top = 12.dp), size = 17, lines = 6)
        Row(Modifier.padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (step.canRetry) Act("Try again", primary = true, onClick = onRetry)
            Act("Choose another file", primary = !step.canRetry, onClick = onAnother)
        }
    }
}

@Composable
internal fun WizardAddressPage(label: String, wizard: Wizard, onChange: (Wizard) -> Unit, onNext: () -> Unit) {
    val focus = remember { List(3) { FocusRequester() } }
    LaunchedEffect(Unit) { focus[0].requestFocus() }
    WizardFrame(label, "Where is your server", "Enter continues.") {
        Say("Type its address, the one you use to reach it from a computer.", Modifier.padding(top = 10.dp, bottom = 18.dp))
        BigField(wizard.address, { onChange(wizard.copy(address = it, error = null)) }, focus[0], "dev.example.com", wizard.error) {
            if (wizard.more) focus[1].requestFocus() else onNext()
        }
        Spacer(Modifier.height(18.dp))
        if (wizard.more) {
            Field("Port", wizard.port, { onChange(wizard.copy(port = it, error = null)) }, focus[1], { focus[2].requestFocus() }, hint = "22")
            Field("Call it", wizard.name, { onChange(wizard.copy(name = it)) }, focus[2], onNext, hint = "The address", last = true)
        } else {
            More { onChange(wizard.copy(more = true)) }
        }
        Row(Modifier.padding(top = 18.dp, bottom = 8.dp)) { Act("Continue", primary = true, onClick = onNext) }
    }
}

/** The way to the two things almost nobody needs to change, with what they are set to. No hairline: the field above has one. */
@Composable
private fun More(onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Show the port and the name", onClick = onClick), Arrangement.SpaceBetween) {
        T("More", 15, weight = 600, line = 40)
        T("Port 22, named after its address", 15, color = LocalPalette.current.soft, line = 40)
    }
}

@Composable
internal fun WizardLoginPage(label: String, wizard: Wizard, onChange: (Wizard) -> Unit, onNext: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    WizardFrame(label, "What name do you log in with", "Enter continues.") {
        Say("The name you use on ${wizard.address.trim().ifEmpty { "the server" }}, in lowercase.", Modifier.padding(top = 10.dp, bottom = 18.dp))
        BigField(wizard.user, { onChange(wizard.copy(user = it, error = null)) }, focus, "yourname", wizard.error, onNext)
        Row(Modifier.padding(top = 18.dp, bottom = 8.dp)) { Act("Continue", primary = true, onClick = onNext) }
    }
}

@Composable
internal fun WizardDonePage(label: String, step: WizardStep.Done, onDelete: () -> Unit, onFinish: () -> Unit) {
    val keys = keyRoot { event ->
        when {
            isEnter(event.keyCode) -> { onFinish(); true }
            event.keyCode == KeyEvent.KEYCODE_D && step.file == FileState.Kept -> { onDelete(); true }
            else -> false
        }
    }
    val hint = if (step.file == FileState.Kept) "Enter shows your sessions. D deletes the setup file." else "Enter shows your sessions."
    WizardFrame(label, "Connected", hint, keys) {
        Say(doneSentence(step.server, step.sessions), Modifier.padding(top = 12.dp, bottom = 18.dp), size = 17)
        when (step.file) {
            FileState.None -> Unit
            FileState.Kept -> Column {
                MenuRow("D", "Delete the setup file from this phone", "Delete", onDelete)
                Say("It holds the key to your server, so it is safer gone.", Modifier.padding(top = 2.dp), size = 13)
            }
            FileState.Deleted -> Say("The setup file is deleted.")
            FileState.Refused -> Say("This phone would not let Dusk delete the file. Delete dusk-setup.json yourself in your files app.")
        }
        Row(Modifier.padding(top = 20.dp, bottom = 8.dp)) { Act("See your sessions", primary = true, onClick = onFinish) }
    }
}
