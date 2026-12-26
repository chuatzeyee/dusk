package com.chuatzeyee.dusk.ha

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AddressTest {
    private fun base(raw: String) = (checkAddress(raw) as AddressCheck.Ok).base
    private fun bad(raw: String) = (checkAddress(raw) as AddressCheck.Bad).sentence

    @Test fun `http and https addresses are kept`() {
        assertEquals("http://homeassistant.local:8123", base("http://homeassistant.local:8123"))
        assertEquals("https://home.example.org", base("https://home.example.org"))
    }

    @Test fun `spaces around, a trailing slash and capitals are tidied`() {
        assertEquals("https://home.example.org:8443", base("  HTTPS://Home.Example.org:8443/  "))
    }

    @Test fun `a bare host is read as http`() {
        assertEquals("http://homeassistant.local:8123", base("homeassistant.local:8123"))
        assertEquals("http://192.0.2.10:8123", base("192.0.2.10:8123"))
    }

    @Test fun `an ipv6 address keeps its brackets`() {
        assertEquals("http://[2001:db8::1]:8123", base("http://[2001:db8::1]:8123"))
    }

    @Test fun `other schemes are refused`() {
        assertTrue(bad("ftp://home.example.org").contains("http or https"))
        assertTrue(bad("file:///etc/hosts").isNotEmpty())
        assertTrue(bad("javascript://x").contains("http or https"))
    }

    @Test fun `credentials in the address are refused`() {
        assertTrue(bad("http://user:secret@home.example.org").contains("user name and password"))
        assertTrue(bad("user:secret@home.example.org").contains("user name and password"))
        assertTrue(bad("https://user@home.example.org").contains("user name and password"))
    }

    @Test fun `paths, queries and fragments are refused`() {
        assertTrue(bad("http://home.example.org/lovelace").contains("first part"))
        assertTrue(bad("http://home.example.org/?x=1").contains("first part"))
        assertTrue(bad("http://home.example.org#top").contains("first part"))
    }

    @Test fun `empty, spaced and nonsense input is refused with a sentence`() {
        assertTrue(bad("").contains("Enter the address"))
        assertTrue(bad("   ").contains("Enter the address"))
        assertTrue(bad("home assistant").contains("spaces"))
        assertTrue(bad("http://").isNotEmpty())
        assertTrue(bad("http://bad_host").isNotEmpty())
        assertTrue(bad("http://home.example.org:99999").isNotEmpty())
        assertTrue(bad("http://home.example.org:0").isNotEmpty())
        assertTrue(bad("http://[::1").isNotEmpty())
    }

    @Test fun `the away address may be left empty`() {
        assertNull(checkOptionalAddress("  "))
        assertEquals(AddressCheck.Ok("https://away.example.org"), checkOptionalAddress("https://away.example.org"))
        assertTrue(checkOptionalAddress("ftp://x") is AddressCheck.Bad)
    }
}
