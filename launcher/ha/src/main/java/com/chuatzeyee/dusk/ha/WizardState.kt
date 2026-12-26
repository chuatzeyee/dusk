package com.chuatzeyee.dusk.ha

/** The pages of the wizard. Finding and typing are step 1, signing in is step 2, the last page is step 3. */
enum class WizardStep(val number: Int) { FIND(1), ADDRESS(1), SIGN_IN(2), CODE(2), TOKEN(2), CONNECTED(3) }

/** Everything the wizard shows. What is typed lives in the page itself and is never part of this. */
data class WizardState(
    val step: WizardStep = WizardStep.FIND,
    val finds: List<Found> = emptyList(),
    val searching: Boolean = false,
    val lookedHarder: Boolean = false,
    val onWifi: Boolean = true,
    /** What the search did, for the line that says so: usual addresses tried, addresses scanned, and what got in the way. */
    val usualTried: Int = 0,
    val scanned: Int = 0,
    val vpn: Boolean = false,
    val deaf: Boolean = false,
    val home: Found? = null,
    val busy: Boolean = false,
    /** What went wrong, with the likely fix. Shown in place of the page's own sentence. */
    val message: String? = null,
    val summary: String = "",
)

enum class WizardAction { CHOOSE, LOOK_HARDER, SEARCH_AGAIN, TYPE_ADDRESS, USE_TOKEN, USE_PASSWORD, OTHER_HOME, SEE_HOME, SUBMIT }

/** A row of a wizard page: a home that was found (big), or a quieter thing to do. */
sealed interface WizardRow {
    data class Home(val found: Found) : WizardRow
    data class Action(val action: WizardAction, val title: String, val quiet: Boolean = true) : WizardRow
}

/** The large button of a page: the one thing most people want next. Enter does the same. */
data class WizardButton(val action: WizardAction, val title: String, val enabled: Boolean = true)

/** The words of a page. [enterHint] is the last line, saying what Enter does. */
data class WizardPage(val label: String, val headline: String, val sentence: String, val enterHint: String, val note: String = "")

const val WIZARD_STEPS: Int = 3

internal fun homeTitle(found: Found): String = found.name ?: "Home Assistant"

/** The address the way a person says it: without the scheme. */
internal fun shownAddress(base: String): String = base.substringAfter("://")

/** While the first search runs and nothing has turned up, there is nothing for Enter to do: the page fills in by itself. */
fun waiting(s: WizardState): Boolean = s.step == WizardStep.FIND && s.searching && s.finds.isEmpty()

/**
 * The page's large button. On the finding page it is "Choose" when exactly one home was found (several are chosen
 * by their own rows), and otherwise the next way to search. Pages with a text box send what was typed.
 */
fun primaryOf(s: WizardState): WizardButton? {
    val button = when (s.step) {
        WizardStep.FIND -> when {
            s.finds.size == 1 -> WizardButton(WizardAction.CHOOSE, "Choose")
            s.finds.isNotEmpty() || s.searching -> null
            s.onWifi && !s.lookedHarder -> WizardButton(WizardAction.LOOK_HARDER, "Look harder")
            else -> WizardButton(WizardAction.SEARCH_AGAIN, "Search again")
        }
        WizardStep.ADDRESS, WizardStep.TOKEN -> WizardButton(WizardAction.SUBMIT, "Connect")
        WizardStep.SIGN_IN -> WizardButton(WizardAction.SUBMIT, "Sign in")
        WizardStep.CODE -> WizardButton(WizardAction.SUBMIT, "Continue")
        WizardStep.CONNECTED -> WizardButton(WizardAction.SEE_HOME, "See your home")
    }
    return if (s.busy) button?.copy(title = "One moment", enabled = false) else button
}

/** The rows under the button: the homes that were found, then the quieter ways on. Each is a thing to tap. */
fun rowsOf(s: WizardState): List<WizardRow> = when (s.step) {
    WizardStep.FIND -> buildList {
        s.finds.forEach { add(WizardRow.Home(it)) }
        if (!s.searching && s.finds.isNotEmpty()) add(WizardRow.Action(WizardAction.SEARCH_AGAIN, "Search again"))
        add(WizardRow.Action(WizardAction.TYPE_ADDRESS, "Type the address instead"))
    }
    WizardStep.SIGN_IN -> listOf(
        WizardRow.Action(WizardAction.USE_TOKEN, "Use an access token instead"),
        WizardRow.Action(WizardAction.OTHER_HOME, "Choose another home"),
    )
    WizardStep.TOKEN ->
        if (s.home?.passwords != false) listOf(WizardRow.Action(WizardAction.USE_PASSWORD, "Sign in with name and password instead"))
        else emptyList()
    WizardStep.ADDRESS, WizardStep.CODE, WizardStep.CONNECTED -> emptyList()
}

/** Whether the page has a page before it inside the wizard. On the first page Back leaves the wizard. */
fun hasPrevious(s: WizardState): Boolean = s.step != WizardStep.FIND

fun pageOf(s: WizardState): WizardPage {
    val label = "Home, step ${s.step.number} of $WIZARD_STEPS"
    val name = s.home?.name
    val (headline, sentence, hint) = when (s.step) {
        WizardStep.FIND -> findWords(s)
        WizardStep.ADDRESS -> Triple("Type the address", "The address you use for Home Assistant in a browser.", "Enter connects")
        WizardStep.SIGN_IN -> Triple(
            if (name != null) "Sign in to $name" else "Sign in to your home",
            "Use your Home Assistant name and password.",
            "Enter moves on, then signs in",
        )
        WizardStep.CODE -> Triple("Enter your code", "Type the 6 digit code from your authenticator app.", "Enter continues")
        WizardStep.TOKEN -> Triple("Paste your token", "Paste a long lived access token from your Home Assistant profile.", "Enter connects")
        WizardStep.CONNECTED -> Triple("You are connected", s.summary, "Enter shows your home")
    }
    return WizardPage(label, headline, s.message ?: sentence, if (s.busy) "One moment" else hint, triedNote(s))
}

private fun findWords(s: WizardState): Triple<String, String, String> {
    val hint = when (primaryOf(s)?.action) {
        WizardAction.CHOOSE -> "Enter chooses ${homeTitle(s.finds[0])}"
        WizardAction.LOOK_HARDER -> "Enter looks harder"
        WizardAction.SEARCH_AGAIN -> "Enter searches again"
        else -> if (s.finds.size > 1) "Tap a home, or move to it and press Enter" else "Your home will show up here"
    }
    val still = if (s.searching) " Still looking for others." else ""
    return when {
        s.finds.size == 1 -> Triple("Found your home", "${homeTitle(s.finds[0])} is on your Wi-Fi.$still", hint)
        s.finds.size > 1 -> Triple("Choose your home", "More than one was found. Pick yours.$still", hint)
        s.searching -> Triple("Finding your home", "Looking on your Wi-Fi. This takes a few seconds.", hint)
        !s.onWifi -> Triple("No home found yet", "This phone is not on Wi-Fi. Join the Wi-Fi your Home Assistant is on, then search again.", hint)
        !s.lookedHarder -> Triple("No home found yet", "Check that this phone is on the same Wi-Fi as your Home Assistant, then look harder.", hint)
        else -> Triple("No home found yet", "Still nothing. Check that Home Assistant is switched on, or type its address.", hint)
    }
}

/** Whether a secret box (password, token) shows what is typed. It starts hidden, and a new page starts hidden again. */
data class Mask(val shown: Boolean = false) {
    fun toggled(): Mask = Mask(!shown)
    /** The word on the control that changes it. */
    val word: String get() = if (shown) "Hide" else "Show"
}

/** The one line of the last page: "Our Home. 8 rooms, 3 lights on." */
fun connectedSummary(name: String?, snapshot: Snapshot): String {
    val parts = mutableListOf<String>()
    if (snapshot.areas.isNotEmpty()) parts += count(snapshot.areas.size, "room")
    val lamps = snapshot.entities.count { it.domain == "light" && !it.isGroup }
    val lit = lightsOn(snapshot.entities).size
    when {
        lamps == 0 -> parts += count(snapshot.entities.count(::isListed), "device")
        lit == 0 -> parts += "all lights off"
        else -> parts += "${count(lit, "light")} on"
    }
    val facts = parts.joinToString(", ").replaceFirstChar { it.uppercase() } + "."
    return if (name.isNullOrEmpty()) facts else "$name. $facts"
}

/** Messages of the wizard that are not about signing in. */
object WizardWords {
    const val NOT_SET_UP_YET = "This Home Assistant has not been set up yet. Open it in a browser to finish, then come back."
    const val NOTHING_THERE = "Nothing answered at that address. Check the spelling, and that this phone is on the same network."
    const val NEED_NAME = "Enter your name."
    const val NEED_PASSWORD = "Enter your password."
    const val NEED_CODE = "Enter the code."
    const val NEED_TOKEN = "Paste the token first."
    const val TOKEN_SHAPE = "A token has no spaces or line breaks. Copy it again."
    const val NOT_KEPT = "The sign in could not be kept safely on this phone. Try again."
}

/**
 * The truth about a search that found nothing, so the reason can be guessed: what was listened for, how many
 * addresses were tried, and whether a VPN may be in the way. Empty on every other page, and off Wi-Fi.
 */
fun triedNote(s: WizardState): String {
    if (s.step != WizardStep.FIND || s.searching || s.finds.isNotEmpty() || !s.onWifi) return ""
    val parts = mutableListOf<String>()
    parts += when {
        s.lookedHarder && s.scanned > 0 -> "Checked ${count(s.scanned, "address", "addresses")} on ports 80 and 8123."
        s.lookedHarder -> "This Wi-Fi could not be checked address by address."
        s.deaf -> "This phone could not listen for announcements. Tried ${count(s.usualTried, "usual address", "usual addresses")} on this Wi-Fi."
        else -> "Looked for announcements and tried ${count(s.usualTried, "usual address", "usual addresses")} on this Wi-Fi."
    }
    if (s.vpn) parts += "A VPN is on. If nothing is found, pause it and search again."
    return parts.joinToString(" ")
}
