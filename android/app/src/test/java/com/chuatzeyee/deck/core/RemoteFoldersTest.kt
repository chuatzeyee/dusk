package com.chuatzeyee.deck.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class RemoteFoldersTest {
    private val nasty = listOf(
        "plain", "with space", "it's", "say \"hi\"", "cost \$HOME", "tick `id`", "a; rm -rf x", "-rf", "--help",
        "caf\u00e9 \u65e5\u672c", "star *", "back\\slash", "amp & pipe |", "(paren)", "tab\there",
    )

    /** Runs [command] through the real `sh`, as the host would. */
    private fun sh(command: String): Triple<Int, String, String> {
        val process = ProcessBuilder("sh", "-c", command).start()
        val out = process.inputStream.readBytes().toString(Charsets.UTF_8)
        val err = process.errorStream.readBytes().toString(Charsets.UTF_8)
        return Triple(process.waitFor(), out, err)
    }

    private fun hasGnuFind(): Boolean =
        runCatching { sh("find /dev/null -maxdepth 0 -xtype c -printf x | head -z -n 1").second == "x" }.getOrDefault(false)

    @Test
    fun `the folder is one quoted argument and never part of the script`() {
        val command = RemoteFolders.listCommand("/srv/it's \$HOME; `id`")
        assertTrue(command.startsWith("sh -c '"))
        assertTrue(command.endsWith(" sh '/srv/it'\\''s \$HOME; `id`'"))
        assertFalse("the script itself never changes with the folder", command.substringBefore(" sh '/srv").contains("/srv"))
    }

    @Test
    fun `no folder means home`() {
        assertTrue(RemoteFolders.listCommand(null).endsWith(" sh ''"))
        assertEquals(RemoteFolders.listCommand(null), RemoteFolders.listCommand(""))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `a path with a line break is refused before anything is built`() {
        RemoteFolders.listCommand("/tmp/a\nrm -rf b")
    }

    @Test
    fun `a path with a NUL or a carriage return cannot be sent either`() {
        assertFalse(RemoteFolders.isSendable("/tmp/a\u0000b"))
        assertFalse(RemoteFolders.isSendable("/tmp/a\rb"))
        assertTrue(RemoteFolders.isSendable("/tmp/a b; \$x"))
    }

    @Test
    fun `records are parsed with their git mark and change time`() {
        val listing = RemoteFolders.parse("/home/someone\u00001 1700000000.5000000000 titan2\u00000 1600000000.0 my notes\u0000")
        assertEquals("/home/someone", listing?.path)
        assertEquals(listOf(RemoteFolder("titan2", 1700000000, true), RemoteFolder("my notes", 1600000000, false)), listing?.folders)
        assertFalse(listing!!.truncated)
    }

    @Test
    fun `odd names survive and names with control characters are left out and counted`() {
        val names = listOf("-rf", "a  b", "0 1 2", ".hidden", "caf\u00e9")
        val records = names.joinToString("") { "0 1 $it\u0000" } + "0 1 line\nbreak\u0000" + "garbage\u0000"
        val listing = RemoteFolders.parse("/srv\u0000$records")!!
        assertEquals(names, listing.folders.map { it.name })
        assertEquals(1, listing.skipped)
    }

    @Test
    fun `more than the limit is cut and said so`() {
        val records = (1..RemoteFolders.LIMIT + 1).joinToString("") { "0 $it d$it\u0000" }
        val listing = RemoteFolders.parse("/srv\u0000$records")!!
        assertEquals(RemoteFolders.LIMIT, listing.folders.size)
        assertTrue(listing.truncated)
        assertFalse(RemoteFolders.parse("/srv\u0000" + "0 1 a\u0000".repeat(RemoteFolders.LIMIT))!!.truncated)
    }

    @Test
    fun `output that is not a listing is nothing`() {
        assertNull(RemoteFolders.parse(""))
        assertNull(RemoteFolders.parse("sh: 1: cd: can't cd to /nope\n"))
    }

    @Test
    fun `child and parent paths`() {
        assertEquals("/home/a b", RemoteFolders.child("/home", "a b"))
        assertEquals("/etc", RemoteFolders.child("/", "etc"))
        assertEquals("/home", RemoteFolders.parent("/home/someone"))
        assertEquals("/", RemoteFolders.parent("/home"))
        assertNull(RemoteFolders.parent("/"))
    }

    @Test
    fun `the real shell lists folders with every awkward name, and only folders`() {
        assumeTrue(hasGnuFind())
        val root = Files.createTempDirectory("deck folders 'q' \$x").toFile()
        try {
            nasty.forEach { File(root, it).mkdir() }
            File(root, "a file").writeText("x")
            File(File(root, "plain"), ".git").mkdir()
            val (exit, out, _) = sh(RemoteFolders.listCommand(root.path))
            val listing = RemoteFolders.parse(out)!!
            assertEquals(0, exit)
            assertEquals(root.canonicalPath, listing.path)
            assertEquals(nasty.filter { '\t' !in it }.sorted(), listing.folders.map { it.name }.sorted())
            assertEquals("tab is a control character", 1, listing.skipped)
            assertEquals(listOf("plain"), listing.folders.filter { it.git }.map { it.name })
            assertTrue(listing.folders.all { it.modified > 1_600_000_000 })
            // And each of those can be walked into: the child path is again one safe argument.
            listing.folders.forEach { folder ->
                val inside = RemoteFolders.parse(sh(RemoteFolders.listCommand(RemoteFolders.child(listing.path, folder.name))).second)
                assertEquals(File(root, folder.name).canonicalPath, inside?.path)
            }
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `the real shell reports a missing folder without printing a listing`() {
        assumeTrue(hasGnuFind())
        val (exit, out, err) = sh(RemoteFolders.listCommand("/definitely/not/here \$(touch /tmp/deck-should-not-exist)"))
        assertTrue(exit != 0)
        assertNull(RemoteFolders.parse(out))
        assertTrue(err.isNotBlank())
        assertFalse(File("/tmp/deck-should-not-exist").exists())
    }

    @Test
    fun `the real shell sees a new session's name and folder as single words`() {
        nasty.filter { Tmux.isValidNewName(it) }.forEach { name ->
            val folder = "/srv/$name"
            // tmux is swapped for printf, so the words it would receive are printed one per line.
            val command = Tmux.newSession(name, folder, startClaude = false).replaceFirst("tmux -u new-session", "printf '%s\\n'")
            val (_, out, _) = sh(command)
            assertEquals(listOf("-d", "-s", name, "-c", folder), out.trimEnd('\n').split("\n"))
        }
    }

    @Test
    fun `starting Claude is the same command plus tmux's own send-keys`() {
        assertEquals(
            "tmux -u new-session -d -s 'my api' -c '/srv/it'\\''s' \\; send-keys -t '=my api:' claude Enter",
            Tmux.newSession("my api", "/srv/it's", startClaude = true),
        )
    }
}
