package com.chuatzeyee.deck.core

/** One sub-folder of a folder on the host. [modified] is its change time in epoch seconds; [git] is true when it holds a `.git`. */
data class RemoteFolder(val name: String, val modified: Long, val git: Boolean)

/**
 * One look inside a folder on the host: [path] is the folder's own absolute, physical path (as the
 * host resolved it, so it is safe to hand to tmux's `-c`), [folders] its sub-folders in the order
 * the host listed them, [truncated] true when the host had more than [RemoteFolders.LIMIT].
 * [skipped] counts names left out because they hold a line break or another control character.
 */
data class FolderListing(val path: String, val folders: List<RemoteFolder>, val truncated: Boolean, val skipped: Int = 0)

/**
 * Lists the sub-folders of a folder on the host with one remote command, for a folder browser.
 *
 * The folder is never spliced into the script. The script is a fixed string run by `sh -c`, and
 * the folder reaches it as the positional argument `$1`, single-quoted by [Tmux.quote] - so spaces,
 * quotes, `$`, backticks, semicolons and a leading dash in a folder name are all just characters
 * of one argument (`cd --` also stops a leading dash being read as an option). Running it under
 * `sh -c` keeps it independent of the user's login shell. A path holding a line break or a NUL is
 * refused before anything is sent: no such folder is ever shown to pick, and none is worth the risk.
 *
 * Needs GNU `find` and `head` on the host (for `-printf`, `-xtype` and `-z`), as on any Linux.
 */
object RemoteFolders {
    /** The most sub-folders one listing returns. */
    const val LIMIT: Int = 400

    private const val NUL = '\u0000'

    /**
     * Prints, NUL-terminated: the folder's physical path, then one record per sub-folder as
     * `<1 if it holds .git, else 0> <change time> <name>`. An empty `$1` means the home folder.
     * `-xtype d` also takes links that lead to folders. `head -z` caps the output at the path plus
     * [LIMIT] + 1 records, the extra one being how [parse] knows there were more.
     */
    private val SCRIPT = "cd -- \"\${1:-\$HOME}\" && { printf \"%s\\0\" \"\$(pwd -P)\"; " +
        "find . -mindepth 1 -maxdepth 1 -xtype d " +
        "\\( -exec test -e \"{}/.git\" \\; -printf \"1\" -o -printf \"0\" \\) -printf \" %T@ %f\\0\"; } " +
        "| head -z -n ${LIMIT + 2}"

    /** True when [path] can be sent to the host: no line break, no NUL. */
    fun isSendable(path: String): Boolean = path.none { it == '\n' || it == '\r' || it == NUL }

    /**
     * The command that lists [path]'s sub-folders; `null` or blank lists the home folder.
     * @throws IllegalArgumentException if [path] is not [isSendable].
     */
    fun listCommand(path: String?): String {
        val folder = path.orEmpty()
        require(isSendable(folder)) { "folder path holds a line break or a NUL" }
        return "sh -c ${Tmux.quote(SCRIPT)} sh ${Tmux.quote(folder)}"
    }

    private val RECORD = Regex("^([01]) (\\d+)(?:\\.\\d+)? (.+)$", RegexOption.DOT_MATCHES_ALL)

    /**
     * Parses [listCommand]'s stdout, or `null` when it does not start with an absolute path (the
     * command failed before printing anything useful). Records that do not parse are dropped;
     * names with control characters are dropped and counted in [FolderListing.skipped].
     */
    fun parse(stdout: String): FolderListing? {
        val records = stdout.split(NUL).filter { it.isNotEmpty() }
        val path = records.firstOrNull()?.takeIf { it.startsWith("/") && isSendable(it) } ?: return null
        val entries = records.drop(1)
        val parsed = entries.take(LIMIT).mapNotNull { RECORD.matchEntire(it) }
        val clean = parsed.filter { match -> match.groupValues[3].none { it.isISOControl() } }
        val folders = clean.map { RemoteFolder(it.groupValues[3], it.groupValues[2].toLongOrNull() ?: 0L, it.groupValues[1] == "1") }
        return FolderListing(path, folders, truncated = entries.size > LIMIT, skipped = parsed.size - clean.size)
    }

    /** [parent]'s sub-folder [name] as a path. */
    fun child(parent: String, name: String): String = if (parent.endsWith("/")) parent + name else "$parent/$name"

    /** The folder above [path], or `null` at the root. */
    fun parent(path: String): String? {
        val trimmed = path.trimEnd('/')
        if (trimmed.isEmpty()) return null
        return trimmed.substringBeforeLast('/').ifEmpty { "/" }
    }
}
