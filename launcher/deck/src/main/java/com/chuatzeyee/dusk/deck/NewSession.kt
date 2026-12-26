package com.chuatzeyee.dusk.deck

import com.chuatzeyee.deck.core.FolderListing
import com.chuatzeyee.deck.core.RemoteFolder
import com.chuatzeyee.deck.core.RemoteFolders
import com.chuatzeyee.deck.core.Tmux

private const val MAX_NAME = 40

/**
 * The folder browser's whole state. [path] is the folder being shown (`null` before the first
 * answer), [home] the home folder once known. A failed look leaves everything as it was and sets
 * [error]: the browser stays where it was.
 */
internal data class Browser(
    val path: String? = null,
    val home: String? = null,
    val folders: List<RemoteFolder> = emptyList(),
    val truncated: Boolean = false,
    val filter: String = "",
    val az: Boolean = false,
    val hidden: Boolean = false,
    val loading: Boolean = false,
    val error: String? = null,
)

/** The host answered: show its folder, with a clean filter. The first answer to "home" fixes where home is. */
internal fun Browser.opened(listing: FolderListing, asHome: Boolean): Browser = copy(
    path = listing.path,
    home = if (asHome) listing.path else home,
    folders = listing.folders,
    truncated = listing.truncated,
    filter = "",
    loading = false,
    error = null,
)

internal fun Browser.failed(sentence: String): Browser = copy(loading = false, error = sentence)

/**
 * The folder tiles to show: hidden ones only when asked for (or when the filter itself starts with
 * a dot), narrowed by what was typed, most recently changed first unless A to Z was chosen.
 */
internal fun Browser.shown(): List<RemoteFolder> {
    val dots = hidden || filter.startsWith(".")
    val matching = folders.filter { (dots || !it.name.startsWith(".")) && it.name.contains(filter, ignoreCase = true) }
    return if (az) matching.sortedBy { it.name.lowercase() } else matching.sortedWith(compareByDescending<RemoteFolder> { it.modified }.thenBy { it.name.lowercase() })
}

internal fun Browser.typed(char: Char): Browser = if (char.isISOControl()) this else copy(filter = filter + char, error = null)

internal fun Browser.erased(): Browser = copy(filter = filter.dropLast(1))

/** The folder above the one shown, or `null` at the root or before anything is shown. */
internal fun Browser.above(): String? = path?.let(RemoteFolders::parent)

/** One breadcrumb chip: its word, where it leads, and whether it is the home chip (drawn as an icon). */
internal data class Crumb(val label: String, val path: String, val home: Boolean = false)

/** The path as chips: home and what is under it, or the root and every folder down from it. */
internal fun crumbs(path: String?, home: String?): List<Crumb> {
    if (path == null) return emptyList()
    val underHome = home != null && home != "/" && (path == home || path.startsWith("$home/"))
    val start = if (underHome) Crumb("Home", checkNotNull(home), home = true) else Crumb("/", "/")
    val rest = path.removePrefix(start.path).split('/').filter { it.isNotEmpty() }
    return rest.fold(listOf(start)) { chips, name -> chips + Crumb(name, RemoteFolders.child(chips.last().path, name)) }
}

/** A calm sentence for a folder the host would not list, from its exit status and what it wrote. */
internal fun folderFailure(stderr: String): String {
    val said = stderr.lowercase()
    return when {
        "permission denied" in said -> "You are not allowed to look in that folder."
        "no such file" in said || "not a directory" in said -> "That folder is no longer there."
        "not found" in said -> "The server is missing a tool the folder view needs."
        else -> "That folder could not be opened. It may be gone, or closed to you."
    }
}

/** The button that picks the folder being shown: "Use Home", "Use titan2". */
internal fun useLabel(browser: Browser): String = when (val path = browser.path) {
    null -> "Use this folder"
    browser.home -> "Use Home"
    else -> "Use ${folderOf(path).ifEmpty { "this folder" }}"
}

/** What Enter does in the browser, in words. */
internal fun browserHint(browser: Browser): String {
    val first = browser.shown().firstOrNull()
    return when {
        browser.path == null -> "One moment."
        browser.filter.isNotEmpty() && first != null -> "Enter opens ${first.name}. Delete clears a letter."
        browser.filter.isNotEmpty() -> "Nothing matches. Delete clears a letter."
        else -> "Type to filter. Enter uses this folder. Delete goes up."
    }
}

/**
 * A session name for [folder] that tmux will take and that no session in [existing] has: the
 * folder's own name with dots, colons and control characters turned into dashes, then a number
 * added until it is free.
 */
internal fun suggestName(folder: String, existing: Collection<String>): String {
    val raw = folderOf(folder).map { if (it == '.' || it == ':' || it.isISOControl()) '-' else it }.joinToString("")
    val base = raw.trim().trimStart('$', '@', '%', '-').trim().take(MAX_NAME).ifEmpty { "session" }
    if (base !in existing) return base
    return generateSequence(2) { it + 1 }
        .map { n -> "-$n".let { suffix -> base.take(MAX_NAME - suffix.length) + suffix } }
        .first { it !in existing }
}

/** The sentence for a name that cannot be used, or `null`. */
internal fun newNameProblem(name: String, existing: Collection<String>): String? = when {
    !Tmux.isValidNewName(name) -> "Use 1 to 40 characters, without dots or colons."
    name in existing -> "There is already a session called $name."
    else -> null
}

internal enum class NewStep { Folder, Name }

/** The new session flow: which of its two pages is showing and what has been chosen so far. */
internal data class NewFlow(
    val step: NewStep = NewStep.Folder,
    val browser: Browser = Browser(),
    val name: String = "",
    val claude: Boolean = true,
    val nameError: String? = null,
    /** Folders of the sessions already running, offered as shortcuts. */
    val shortcuts: List<String> = emptyList(),
    /** Set once Start was pressed with a good name: the session to land on when it exists. */
    val started: String? = null,
)
