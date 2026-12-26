package com.chuatzeyee.deck.ui

import android.content.ClipData
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chuatzeyee.deck.core.Host
import com.chuatzeyee.deck.core.validateHost
import kotlinx.coroutines.launch

/**
 * Mockup "Add a host": a title/lede, already-configured hosts as rows above the form (each can jump
 * to its session picker, re-trust after an identity change, or be deleted - see Task 10 brief Step
 * 2), then the new-host form itself. [testState]/[draft] report [onSaveHost]/[onGenerateKey]/
 * [onImportKey]'s progress; a connection already in flight disables every row menu (fix round 1,
 * important #3).
 */
@Composable
fun HostSetupScreen(
    hosts: List<Host>,
    hostErrors: Map<String, String>,
    identityChanged: Set<String>,
    draft: Draft,
    testState: TestConnectionState,
    watchEnabled: Boolean,
    onToggleWatch: (Boolean) -> Unit,
    onGenerateKey: () -> Unit,
    onImportKey: (pem: String, passphrase: CharArray?) -> Unit,
    onSaveHost: (name: String, address: String, port: String, user: String) -> Unit,
    onManageSessions: (Host) -> Unit,
    onDeleteHost: (Host) -> Unit,
    onRetrustHost: (Host) -> Unit,
    modifier: Modifier = Modifier,
) {
    val busy = testState is TestConnectionState.Connecting
    Column(modifier = modifier.verticalScroll(rememberScrollState()).padding(24.dp)) {
        DeckTitle("Add a host")
        DeckLede("Deckie talks to your server over SSH. Nothing gets installed there.")
        if (hosts.isNotEmpty()) {
            Spacer(Modifier.height(18.dp))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                hosts.forEach { host ->
                    SavedHostRow(
                        host = host,
                        error = hostErrors[host.id],
                        identityChanged = host.id in identityChanged,
                        busy = busy,
                        onManageSessions = { onManageSessions(host) },
                        onDelete = { onDeleteHost(host) },
                        onRetrust = { onRetrustHost(host) },
                    )
                }
            }
        }
        Spacer(Modifier.height(22.dp))
        NewHostForm(draft, testState, watchEnabled, onToggleWatch, onGenerateKey, onImportKey, onSaveHost)
    }
}

/** The new-host form's local field/touch/key-choice state, held in one object (rather than several
 * loose `remember`s) so every composable below can read and mutate it without a long parameter
 * list. Scoped to [draft]'s id, so a fresh draft (after a successful save resets it) starts blank
 * instead of carrying over the previous host's typed fields (fix round 2, minor). */
private class HostFormFields {
    var name by mutableStateOf("")
    var address by mutableStateOf("")
    var port by mutableStateOf("")
    var user by mutableStateOf("")
    var keyMode by mutableStateOf<KeyMode>(KeyMode.Generate)
    var pem by mutableStateOf("")
    var passphrase by mutableStateOf("")
    /** Only for a submitted Import with a blank [pem] (fix round 1, minor) - not part of
     * [validateHost]'s own errors, since an unset key isn't a host-field problem. */
    var pemError by mutableStateOf<String?>(null)
    var touched by mutableStateOf(emptySet<String>())
    var submitted by mutableStateOf(false)

    fun touch(field: String) {
        touched = touched + field
    }

    /** "Cancel": reverts the typed-in fields, not an already generated/imported key - that stays
     * attached to [Draft.keyId] regardless, ready to reuse if the user starts typing again.
     * [keyMode] is reset to match that attached key's own kind, not unconditionally to
     * [KeyMode.Generate] (fix round 1, minor), so the tile shown "selected" afterwards isn't wrong. */
    fun reset(keyAction: KeyActionState) {
        name = ""; address = ""; port = ""; user = ""
        keyMode = if (keyAction is KeyActionState.Imported) KeyMode.Import else KeyMode.Generate
        pem = ""; passphrase = ""; pemError = null
        touched = emptySet(); submitted = false
    }
}

@Composable
private fun rememberHostFormFields(draftId: String): HostFormFields = remember(draftId) { HostFormFields() }

/**
 * The "Add a host" form itself: Name/Address+Port/User fields, the key-choice tiles, the watch
 * toggle, and the footer action. [primaryAction] decides what the one footer button does next; the
 * only state this owns is the typed fields ([HostFormFields]) - "is a key action in flight" comes
 * straight from [Draft.keyAction] (fix round 2, important), not a locally mirrored flag, so it can
 * never go stale relative to [DraftController]'s own guard.
 */
@Composable
private fun NewHostForm(
    draft: Draft,
    testState: TestConnectionState,
    watchEnabled: Boolean,
    onToggleWatch: (Boolean) -> Unit,
    onGenerateKey: () -> Unit,
    onImportKey: (pem: String, passphrase: CharArray?) -> Unit,
    onSaveHost: (name: String, address: String, port: String, user: String) -> Unit,
) {
    val fields = rememberHostFormFields(draft.id)
    val errors = remember(fields.name, fields.address, fields.port, fields.user) {
        validateHost(fields.name, fields.address, effectivePort(fields.port), fields.user)
    }
    val keyAction = draft.keyAction
    val keyBusy = keyAction is KeyActionState.InProgress
    val keyReady = keyAction is KeyActionState.Generated || keyAction is KeyActionState.Imported
    val connecting = testState is TestConnectionState.Connecting

    HostKeyActionEffect(keyAction, fields) {
        if (errors.isEmpty()) onSaveHost(fields.name, fields.address, fields.port, fields.user)
    }

    HostFields(fields, errors)
    Spacer(Modifier.height(14.dp))
    KeyChoiceSection(fields, keyAction, keyReady, keyBusy)
    Spacer(Modifier.height(14.dp))
    DeckToggleRow("Watch sessions in the background", watchEnabled, onToggleWatch)
    Spacer(Modifier.height(16.dp))
    HostFormFooter(
        label = primaryLabel(connecting, keyBusy, fields.keyMode, keyReady),
        enabled = !connecting && !keyBusy,
        onPrimary = { onPrimaryTap(fields, errors.isEmpty(), keyReady, onGenerateKey, onImportKey, onSaveHost) },
        onCancel = { fields.reset(keyAction) },
        testFailure = (testState as? TestConnectionState.Failed)?.message,
    )
}

/** Reacts once [keyAction] resolves to [KeyActionState.Imported]: clears the now-unneeded PEM and
 * auto-connects - the user already authorized that key on the server, so there's no gap to race
 * (unlike a freshly [KeyActionState.Generated] key, which never auto-chains: see [primaryAction]'s
 * doc). Nothing else needs reacting to - [keyBusy]/[keyReady] above are derived straight from
 * [keyAction] on every recomposition, not a separate flag this effect has to remember to clear. */
@Composable
private fun HostKeyActionEffect(keyAction: KeyActionState, fields: HostFormFields, onConnect: () -> Unit) {
    LaunchedEffect(keyAction) {
        if (keyAction is KeyActionState.Imported) {
            fields.pem = ""
            onConnect()
        }
    }
}

/** The primary tap's effect, kept a plain function (not inline in the composable) so the branching
 * mirrors [primaryAction] directly. [fields.pemError] is computed independently of [fieldsValid]
 * (fix round 2, minor) so a blank PEM and invalid host fields both show at once, rather than the
 * PEM error waiting for a separate, later tap once the host fields are fixed. */
private fun onPrimaryTap(
    fields: HostFormFields,
    fieldsValid: Boolean,
    keyReady: Boolean,
    onGenerateKey: () -> Unit,
    onImportKey: (pem: String, passphrase: CharArray?) -> Unit,
    onSaveHost: (name: String, address: String, port: String, user: String) -> Unit,
) {
    fields.submitted = true
    fields.pemError = "Paste a private key first"
        .takeIf { !keyReady && fields.keyMode is KeyMode.Import && fields.pem.isBlank() }
    when (primaryAction(fields.keyMode, keyReady, fieldsValid)) {
        PrimaryAction.Blocked -> Unit
        PrimaryAction.Connect -> onSaveHost(fields.name, fields.address, fields.port, fields.user)
        PrimaryAction.Generate -> onGenerateKey()
        PrimaryAction.Import -> if (fields.pemError == null) {
            onImportKey(fields.pem, fields.passphrase.ifBlank { null }?.toCharArray())
            // The passphrase is cleared on every submit regardless of outcome; the PEM itself
            // survives a failure (see HostKeyActionEffect) so the user can fix and retry it.
            fields.passphrase = ""
        }
    }
}

private fun primaryLabel(connecting: Boolean, keyBusy: Boolean, keyMode: KeyMode, keyReady: Boolean): String = when {
    connecting -> "Connecting…"
    keyBusy && keyMode is KeyMode.Import -> "Importing…"
    keyBusy -> "Making key…"
    keyReady -> "Connect"
    keyMode is KeyMode.Import -> "Import key and connect"
    else -> "Make key"
}

@Composable
private fun HostFields(fields: HostFormFields, errors: Map<String, String>) {
    DeckField(
        label = "Name",
        value = fields.name,
        onValueChange = { fields.name = it; fields.touch("name") },
        error = visibleError(errors["name"], "name" in fields.touched, fields.submitted),
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(10.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        DeckField(
            label = "Address",
            value = fields.address,
            onValueChange = { fields.address = it; fields.touch("address") },
            error = visibleError(errors["address"], "address" in fields.touched, fields.submitted),
            modifier = Modifier.weight(1f),
        )
        DeckField(
            label = "Port",
            value = fields.port,
            onValueChange = { fields.port = it; fields.touch("port") },
            error = visibleError(errors["port"], "port" in fields.touched, fields.submitted),
            modifier = Modifier.width(90.dp),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            // Restored (fix round 3, M2): the default port a host without one connects to.
            placeholder = "22",
        )
    }
    Spacer(Modifier.height(10.dp))
    DeckField(
        label = "User",
        value = fields.user,
        onValueChange = { fields.user = it; fields.touch("user") },
        error = visibleError(errors["user"], "user" in fields.touched, fields.submitted),
        modifier = Modifier.fillMaxWidth(),
    )
}

/** The two key-choice tiles, plus whatever they reveal: the PEM/passphrase fields while importing,
 * the generated public key once made, or a key-action failure. Tiles are inert once [keyReady] -
 * switching key source after the key already exists would orphan it without actually discarding it -
 * and while [keyBusy] (fix round 2, important), so switching tiles can't abandon an in-flight
 * generate/import for the keyId the other tile would then try to reuse. */
@Composable
private fun KeyChoiceSection(fields: HostFormFields, keyAction: KeyActionState, keyReady: Boolean, keyBusy: Boolean) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        DeckChoiceTile(
            title = "New key",
            subtitle = "Made on this phone",
            selected = fields.keyMode is KeyMode.Generate,
            onClick = { if (!keyReady && !keyBusy) fields.keyMode = KeyMode.Generate },
            modifier = Modifier.weight(1f),
        )
        DeckChoiceTile(
            title = "Import a key",
            subtitle = "Paste an Ed25519 key",
            selected = fields.keyMode is KeyMode.Import,
            onClick = { if (!keyReady && !keyBusy) fields.keyMode = KeyMode.Import },
            modifier = Modifier.weight(1f),
        )
    }
    when {
        fields.keyMode is KeyMode.Import && !keyReady -> {
            Spacer(Modifier.height(10.dp))
            ImportKeyFields(fields)
        }
        keyAction is KeyActionState.Generated -> {
            Spacer(Modifier.height(10.dp))
            PublicKeyInset(keyAction.publicKeyLine)
        }
        keyAction is KeyActionState.Imported -> {
            Spacer(Modifier.height(10.dp))
            Text("Key imported.", color = DeckColors.Mute)
        }
    }
    (keyAction as? KeyActionState.Failed)?.let {
        Spacer(Modifier.height(6.dp))
        Text(it.message, color = DeckColors.Orange)
    }
}

@Composable
private fun ImportKeyFields(fields: HostFormFields) {
    DeckField(
        label = "Private key (PEM)",
        value = fields.pem,
        onValueChange = { fields.pem = it; fields.pemError = null },
        error = fields.pemError,
        modifier = Modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
        singleLine = false,
    )
    Spacer(Modifier.height(10.dp))
    DeckField(
        label = "Passphrase (optional)",
        value = fields.passphrase,
        onValueChange = { fields.passphrase = it },
        error = null,
        modifier = Modifier.fillMaxWidth(),
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
    )
}

/** The generated public key, in a [DeckColors.Deep] inset (echoing the terminal's own background)
 * with a "Copy" action - Google Sans throughout, per the plan: monospace is reserved for the
 * terminal itself. */
@Composable
private fun PublicKeyInset(publicKeyLine: String) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(DeckColors.Deep)
            .padding(12.dp),
    ) {
        Text("Add this to ~/.ssh/authorized_keys on the server", color = DeckColors.Mute, fontSize = 12.sp)
        Text(publicKeyLine, color = DeckColors.Ink, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
        Spacer(Modifier.height(4.dp))
        DeckTextAction("Copy", onClick = {
            scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("public key", publicKeyLine))) }
        })
    }
}

@Composable
private fun HostFormFooter(label: String, enabled: Boolean, onPrimary: () -> Unit, onCancel: () -> Unit, testFailure: String?) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        DeckPrimaryButton(text = label, onClick = onPrimary, enabled = enabled)
        DeckTextAction("Cancel", onClick = onCancel)
    }
    testFailure?.let {
        Spacer(Modifier.height(6.dp))
        Text(it, color = DeckColors.Orange)
    }
}
