package com.chuatzeyee.dusk.deck

import com.chuatzeyee.deck.core.FolderListing
import com.chuatzeyee.deck.core.RemoteFolder
import com.chuatzeyee.deck.core.Tmux
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NewSessionTest {
    private val home = FolderListing(
        "/home/someone",
        listOf(RemoteFolder("notes", 100, false), RemoteFolder("titan2", 300, true), RemoteFolder(".config", 400, false), RemoteFolder("Archive", 200, false)),
        truncated = false,
    )
    private val atHome = Browser().opened(home, asHome = true)

    @Test
    fun `the first answer fixes where home is and later ones leave it`() {
        assertEquals("/home/someone", atHome.home)
        val deeper = atHome.opened(FolderListing("/home/someone/titan2", emptyList(), false), asHome = false)
        assertEquals("/home/someone/titan2", deeper.path)
        assertEquals("/home/someone", deeper.home)
    }

    @Test
    fun `folders show most recently changed first, hidden ones left out`() {
        assertEquals(listOf("titan2", "Archive", "notes"), atHome.shown().map { it.name })
    }

    @Test
    fun `A to Z ignores case, and hidden folders can be switched on`() {
        assertEquals(listOf("Archive", "notes", "titan2"), atHome.copy(az = true).shown().map { it.name })
        assertEquals(listOf(".config", "Archive", "notes", "titan2"), atHome.copy(az = true, hidden = true).shown().map { it.name })
    }

    @Test
    fun `typing narrows the tiles, and a dot finds hidden ones`() {
        val typed = atHome.typed('t').typed('I')
        assertEquals("tI", typed.filter)
        assertEquals(listOf("titan2"), typed.shown().map { it.name })
        assertEquals(listOf(".config"), atHome.typed('.').shown().map { it.name })
        assertEquals("t", typed.erased().filter)
        assertEquals(atHome, atHome.typed('\n'))
    }

    @Test
    fun `opening a folder clears the filter and any complaint`() {
        val next = atHome.typed('t').failed("x").opened(FolderListing("/home/someone/titan2", emptyList(), true), asHome = false)
        assertEquals("", next.filter)
        assertNull(next.error)
        assertTrue(next.truncated)
        assertFalse(next.loading)
    }

    @Test
    fun `a failed look stays where it was and says why`() {
        val failed = atHome.copy(loading = true).failed(folderFailure("find: './secret': Permission denied"))
        assertEquals(atHome.path, failed.path)
        assertEquals(atHome.folders, failed.folders)
        assertEquals("You are not allowed to look in that folder.", failed.error)
        assertFalse(failed.loading)
    }

    @Test
    fun `each kind of refusal gets a calm sentence`() {
        assertEquals("That folder is no longer there.", folderFailure("sh: 1: cd: /x: No such file or directory"))
        assertEquals("That folder is no longer there.", folderFailure("cd: /x: Not a directory"))
        assertEquals("The server is missing a tool the folder view needs.", folderFailure("sh: 1: find: not found"))
        assertTrue(folderFailure("sh: 1: cd: can't cd to /x").startsWith("That folder could not be opened."))
        assertTrue(folderFailure("").startsWith("That folder could not be opened."))
    }

    @Test
    fun `up is the folder above, and there is none above the root`() {
        assertEquals("/home", atHome.above())
        assertNull(Browser(path = "/").above())
        assertNull(Browser().above())
    }

    @Test
    fun `breadcrumbs start at home when under it`() {
        val chips = crumbs("/home/someone/titan2/launcher", "/home/someone")
        assertEquals(listOf("Home", "titan2", "launcher"), chips.map { it.label })
        assertEquals(listOf("/home/someone", "/home/someone/titan2", "/home/someone/titan2/launcher"), chips.map { it.path })
        assertTrue(chips.first().home)
        assertEquals(listOf(Crumb("Home", "/home/someone", home = true)), crumbs("/home/someone", "/home/someone"))
    }

    @Test
    fun `breadcrumbs start at the root elsewhere, and a look alike of home is not home`() {
        assertEquals(listOf("/", "srv", "my site"), crumbs("/srv/my site", "/home/someone").map { it.label })
        assertEquals(listOf("/", "/srv", "/srv/my site"), crumbs("/srv/my site", "/home/someone").map { it.path })
        assertEquals(listOf("/", "home", "someone-else"), crumbs("/home/someone-else", "/home/someone").map { it.label })
        assertEquals(listOf(Crumb("/", "/")), crumbs("/", null))
        assertTrue(crumbs(null, null).isEmpty())
    }

    @Test
    fun `the button names the folder it would use`() {
        assertEquals("Use Home", useLabel(atHome))
        assertEquals("Use titan2", useLabel(atHome.copy(path = "/home/someone/titan2")))
        assertEquals("Use this folder", useLabel(Browser(path = "/")))
    }

    @Test
    fun `the hint follows what Enter would do`() {
        assertEquals("One moment.", browserHint(Browser()))
        assertEquals("Type to filter. Enter uses this folder. Delete goes up.", browserHint(atHome))
        assertEquals("Enter opens titan2. Delete clears a letter.", browserHint(atHome.typed('t')))
        assertEquals("Nothing matches. Delete clears a letter.", browserHint(atHome.typed('q')))
    }

    @Test
    fun `a name is suggested from the folder and made safe for tmux`() {
        assertEquals("titan2", suggestName("/home/someone/titan2", emptyList()))
        assertEquals("my-site-com", suggestName("/srv/my.site.com/", emptyList()))
        assertEquals("config", suggestName("/home/someone/.config", emptyList()))
        assertEquals("a-b", suggestName("/srv/a:b", emptyList()))
        assertEquals("price", suggestName("/srv/\$price", emptyList()))
        assertEquals("session", suggestName("/", emptyList()))
        assertEquals("caf\u00e9 notes", suggestName("/srv/caf\u00e9 notes", emptyList()))
        assertEquals(40, suggestName("/srv/" + "x".repeat(80), emptyList()).length)
    }

    @Test
    fun `a taken name gets a number until it is free`() {
        assertEquals("titan2-2", suggestName("/a/titan2", listOf("titan2")))
        assertEquals("titan2-4", suggestName("/a/titan2", listOf("titan2", "titan2-2", "titan2-3")))
        val long = "x".repeat(40)
        val next = suggestName("/a/$long", listOf(long))
        assertEquals(40, next.length)
        assertTrue(next.endsWith("-2"))
    }

    @Test
    fun `every suggestion is a name tmux accepts`() {
        listOf("/", "/a/.b.", "/a/::", "/a/\$\$", "/a/ spaced ", "/a/" + "y".repeat(100), "/a/%1", "/a/-rf").forEach { folder ->
            val name = suggestName(folder, listOf("session"))
            assertTrue("$folder gave '$name'", Tmux.isValidNewName(name))
            assertFalse(name.startsWith("-"))
        }
    }

    @Test
    fun `a name that cannot be used is said plainly`() {
        assertNull(newNameProblem("api", listOf("web")))
        assertEquals("There is already a session called api.", newNameProblem("api", listOf("api")))
        assertNotNull(newNameProblem("a.b", emptyList()))
        assertNotNull(newNameProblem("", emptyList()))
    }
}
