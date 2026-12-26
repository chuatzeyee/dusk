package com.chuatzeyee.deck.ui

import com.chuatzeyee.deck.core.Host
import java.util.UUID

/**
 * Pure decision logic for the host-setup form, kept out of [AppViewModel]/[HostSetupScreen] so it
 * has ordinary JVM unit tests - Compose UI itself can't be tested in this environment (see the
 * Task 10 brief).
 */

/** The port field shows "22" only as a hint (not a stored default); a blank field means "use 22". */
fun effectivePort(port: String): String = port.ifBlank { "22" }

/**
 * [error] only once the field has been [touched] (the user has typed in it) or the form was
 * [submitted] (the primary button was tapped) - an untouched, empty form never shows red on first
 * load (plan's "Behaviour changes" #1). `null` in means `null` out regardless of touch/submit.
 */
fun visibleError(error: String?, touched: Boolean, submitted: Boolean): String? =
    error?.takeIf { touched || submitted }

/**
 * Builds the [Host] to persist from the setup form's fields. Callers must have already checked
 * `validateHost(name, address, effectivePort(port), user)` returns no errors for the same fields.
 */
fun hostFromForm(
    id: String,
    keyId: String,
    name: String,
    address: String,
    port: String,
    user: String,
    pinnedHostKey: String?,
    sessions: List<String>,
): Host = Host(
    id = id,
    name = name.trim(),
    address = address.trim(),
    port = effectivePort(port).toInt(),
    user = user.trim(),
    keyId = keyId,
    pinnedHostKey = pinnedHostKey,
    sessions = sessions,
)

/** A fresh per-host key id: "host-" plus a dash-free UUID, matching [com.chuatzeyee.deck.ssh.KeyVault]'s `[A-Za-z0-9_-]{1,64}` rule. */
fun randomHostKeyId(): String = "host-" + UUID.randomUUID().toString().replace("-", "")

/** Text for the first-connection trust dialog; see the Task 10 brief for the exact wording. */
fun firstUseMessage(address: String, keyType: String, fingerprint: String): String =
    "First connection to $address. Server fingerprint ($keyType): $fingerprint. Trust it?"

/** Text for a changed/mismatched host key; shown instead of connecting, never auto-repinned. */
fun hostKeyMismatchMessage(expected: String, got: String): String =
    "Server identity changed! Expected $expected, got $got. Not connecting."

/** One `generateKey`/`importKey` attempt's outcome, for the "new key" step of host setup.
 * [InProgress] is set synchronously by [DraftController] the instant a call starts (fix round 2,
 * important) - before it, a retry right after a [Failed] raced the UI's own "is this still the
 * same stale state" check, since the coroutine hadn't yet had a chance to publish anything newer. */
sealed interface KeyActionState {
    data object Idle : KeyActionState
    data object InProgress : KeyActionState
    data class Generated(val publicKeyLine: String) : KeyActionState
    data object Imported : KeyActionState
    data class Failed(val message: String) : KeyActionState
}

/** How the new host's SSH key is being provisioned, in the order the two choice tiles present it. */
sealed interface KeyMode {
    data object Generate : KeyMode
    data object Import : KeyMode
}

/** What the setup form's one footer button does on the next tap. */
sealed interface PrimaryAction {
    data object Blocked : PrimaryAction
    data object Generate : PrimaryAction
    data object Import : PrimaryAction
    data object Connect : PrimaryAction
}

/**
 * The footer button's next action. Invalid host [fieldsValid] blocks everything (so the first tap
 * on an empty form just reveals field errors, never calls anything). Otherwise, an already-[ready]
 * key means "Connect"; otherwise [keyMode] decides whether the tap generates a new key or hands off
 * a pasted one. [Generate] deliberately does *not* chain into a connect: the server doesn't have
 * the freshly generated public key yet (the user still has to copy it over), so the very next tap
 * must be a real "Connect" once they have, not an automatic one that races the key's own first
 * appearance (fix round 1, critical: this is what made the first connection always fail and ask to
 * trust twice). [Import] has no such gap - the user already authorized that key elsewhere - so it
 * keeps auto-chaining into a connect once it resolves.
 */
fun primaryAction(keyMode: KeyMode, ready: Boolean, fieldsValid: Boolean): PrimaryAction = when {
    !fieldsValid -> PrimaryAction.Blocked
    ready -> PrimaryAction.Connect
    keyMode is KeyMode.Import -> PrimaryAction.Import
    else -> PrimaryAction.Generate
}

/**
 * Whether [DraftController.generateKey]/[DraftController.importKey] should actually start given
 * the draft's current [keyAction] - false while one is already [KeyActionState.InProgress] (fix
 * round 2, important: an in-flight-guard at the source, so a second call for the same `keyId` can
 * never overlap the first, e.g. a retry racing a still-resolving earlier attempt).
 */
fun canStartKeyAction(keyAction: KeyActionState): Boolean = keyAction !is KeyActionState.InProgress

/**
 * The host-setup form's own id/keyId/key-provisioning state, owned by [AppViewModel] rather than a
 * Composable's `remember` - so it survives screen changes, and so a backgrounded
 * `generateKey`/`importKey` can never resolve into a *different*, later draft's [keyAction] (fix
 * round 1, critical: this is what made `keyVault.provider(host.keyId)` reachably crash with a
 * stale/mismatched keyId for a second host). [AppViewModel.resetDraft] starts a brand new one.
 */
data class Draft(
    val id: String = UUID.randomUUID().toString(),
    val keyId: String = randomHostKeyId(),
    val keyAction: KeyActionState = KeyActionState.Idle,
)
