package com.chuatzeyee.dusk.ha

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DiscoveryTest {
    private val txt = mapOf(
        "location_name" to " Our Home ", "uuid" to "0123456789abcdef", "version" to "2026.10.0",
        "internal_url" to "http://homeassistant.local:8123", "external_url" to "", "base_url" to "https://outside.example.org",
        "requires_api_password" to "True",
    )

    // ---- the announcement's records ----

    @Test fun `the home's name comes from the announcement`() {
        assertEquals("Our Home", nameOf(Announced(txt, "192.168.50.10", 8123)))
        assertNull(nameOf(Announced(mapOf("location_name" to "  "), null, 0)))
        assertNull(nameOf(Announced(emptyMap(), null, 0)))
    }

    @Test fun `where it was heard comes first when the home address is only a name`() {
        assertEquals(
            listOf("http://192.168.50.10:8123", "http://homeassistant.local:8123", "https://outside.example.org"),
            candidates(Announced(txt, "192.168.50.10", 8123)),
        )
        assertEquals(
            listOf("http://192.168.50.10", "http://homeassistant"),
            candidates(Announced(mapOf("internal_url" to "http://homeassistant"), "192.168.50.10", 80)),
        )
        assertEquals(
            "a numeric or real domain home address keeps first place",
            listOf("https://home.example.org", "http://192.168.50.10:8123"),
            candidates(Announced(mapOf("internal_url" to "https://home.example.org"), "192.168.50.10", 8123)),
        )
        assertEquals(
            listOf("http://192.168.50.11:8123", "http://192.168.50.10:8123"),
            candidates(Announced(mapOf("internal_url" to "http://192.168.50.11:8123"), "192.168.50.10", 8123)),
        )
        assertEquals(listOf("http://192.168.50.10:8123"), candidates(Announced(emptyMap(), "192.168.50.10", 8123)))
        assertEquals(listOf("http://[fe80::1]:8123"), candidates(Announced(emptyMap(), "fe80::1%wlan0", 8123)))
    }

    @Test fun `records that are not plain addresses are dropped`() {
        val odd = mapOf("internal_url" to "http://user:pw@192.168.50.10:8123", "base_url" to "javascript://x")
        assertEquals(listOf("http://192.168.50.10:8123"), candidates(Announced(odd, "192.168.50.10", 8123)))
        assertTrue(candidates(Announced(mapOf("internal_url" to "", "base_url" to "not an address"), null, 8123)).isEmpty())
        assertTrue(candidates(Announced(emptyMap(), "192.168.50.10", 0)).isEmpty())
        assertEquals("the same address twice is offered once", 1, candidates(Announced(mapOf("internal_url" to "http://192.168.50.10:8123"), "192.168.50.10", 8123)).size)
    }

    // ---- is it a Home Assistant ----

    @Test fun `home assistant is recognised by its list of sign in providers`() {
        val home = FakeHome()
        assertEquals(Probe.Home(home.base, passwords = true), probe(home, home.base))
        assertEquals(listOf("GET /auth/providers"), home.paths())
        assertNull("asked without any token", home.asked.single().token)

        home.providers = """[{"name":"Home Assistant Local","id":null,"type":"homeassistant"}]"""
        assertEquals("the older shape", Probe.Home(home.base, passwords = true), probe(home, home.base))
        home.providers = """{"providers":[{"name":"Trusted Networks","type":"trusted_networks"}]}"""
        assertEquals(Probe.Home(home.base, passwords = false), probe(home, home.base))
    }

    @Test fun `a home that is not set up yet is found but not ready`() {
        val home = FakeHome()
        home.overrides["/auth/providers"] = HttpAnswer.Got(400, """{"message":"Onboarding not finished","code":"onboarding_required"}""")
        assertEquals(Probe.Home(home.base, passwords = true, ready = false), probe(home, home.base))
    }

    @Test fun `the manifest is the second question, and other servers are not a home`() {
        val home = FakeHome()
        home.overrides["/auth/providers"] = HttpAnswer.Got(404, "")
        home.overrides["/manifest.json"] = ok("""{"name":"Home Assistant","short_name":"Home Assistant","start_url":"/?homescreen=1"}""")
        assertEquals(Probe.Home(home.base, passwords = true), probe(home, home.base))
        home.overrides["/manifest.json"] = ok("""{"name":"Printer"}""")
        assertEquals(Probe.NotHome, probe(home, home.base))
        home.overrides["/manifest.json"] = ok("<html>")
        assertEquals(Probe.NotHome, probe(home, home.base))
        home.overrides["/auth/providers"] = ok("""{"providers":"yes"}""")
        assertEquals(Probe.NotHome, probe(home, home.base))
        home.overrides["/auth/providers"] = ok("[]")
        assertEquals(Probe.NotHome, probe(home, home.base))
        assertEquals(Probe.Silent, probe(home, "http://192.168.50.99:8123"))
    }

    // ---- the range that may be scanned ----

    @Test fun `a home network of 254 addresses is scanned without its ends and without the phone`() {
        val hosts = scanHosts(WifiNet("192.168.50.77", 24))
        assertEquals(253, hosts.size)
        assertEquals("192.168.50.1", hosts.first())
        assertEquals("192.168.50.254", hosts.last())
        assertFalse("192.168.50.77" in hosts)
        assertFalse("192.168.50.0" in hosts)
        assertFalse("192.168.50.255" in hosts)
        assertEquals(hosts.size, hosts.toSet().size)
    }

    @Test fun `a larger network is never scanned beyond the 256 addresses around the phone`() {
        for (prefix in listOf(8, 12, 16, 20, 22, 23)) {
            val hosts = scanHosts(WifiNet("10.20.30.40", prefix))
            assertEquals("prefix $prefix", 253, hosts.size)
            assertTrue(hosts.all { it.startsWith("10.20.30.") })
        }
    }

    @Test fun `a smaller network is scanned only as far as it goes`() {
        val hosts = scanHosts(WifiNet("192.168.50.77", 26))
        assertEquals((65..126).filter { it != 77 }.map { "192.168.50.$it" }, hosts)
        assertEquals(listOf("172.16.0.2"), scanHosts(WifiNet("172.16.0.1", 30)))
        assertTrue(scanHosts(WifiNet("192.168.50.77", 31)).isEmpty())
        assertTrue(scanHosts(WifiNet("192.168.50.77", 32)).isEmpty())
    }

    @Test fun `public, carrier and odd addresses are never scanned`() {
        for (address in listOf("8.8.8.8", "203.0.113.5", "100.64.1.2", "172.15.0.1", "172.32.0.1", "169.254.1.1", "192.169.1.1", "127.0.0.1", "0.0.0.0")) {
            assertTrue(address, scanHosts(WifiNet(address, 24)).isEmpty())
            assertFalse(address, isPrivate(address))
        }
        for (address in listOf("", "fe80::1", "192.168.1", "192.168.1.256", "a.b.c.d", "192.168.1.1.1")) {
            assertTrue(address, scanHosts(WifiNet(address, 24)).isEmpty())
        }
        assertTrue(scanHosts(WifiNet("192.168.50.77", 0)).isEmpty())
        assertTrue(scanHosts(WifiNet("192.168.50.77", 33)).isEmpty())
        assertTrue(scanHosts(WifiNet("192.168.50.77", -1)).isEmpty())
        assertTrue(isPrivate("10.0.0.1") && isPrivate("172.16.0.1") && isPrivate("172.31.255.1") && isPrivate("192.168.0.1"))
    }

    // ---- the list ----

    @Test fun `the same home found two ways shows once, and the find with a name wins`() {
        val byName = Found(null, "http://homeassistant.local:8123", ip = "192.168.50.10")
        val announced = Found("Our Home", "http://192.168.50.10:8123", ip = "192.168.50.10")
        assertEquals(listOf(announced), merge(listOf(byName), announced))
        assertEquals(listOf(announced), merge(listOf(announced), byName))
        assertEquals(listOf(announced), merge(listOf(announced), announced))
        val other = Found(null, "http://192.168.50.20:8123", ip = "192.168.50.20")
        assertEquals("named homes first", listOf(announced, other), merge(listOf(other), announced))
        assertEquals(2, merge(listOf(Found(null, "http://a:8123")), Found(null, "http://b:8123")).size)
    }

    // ---- searching ----

    @Test fun `the quick search confirms what is announced and tries the usual addresses`() = runTest {
        val home = FakeHome("http://192.168.50.10:8123")
        val lan = FakeLan(announced = listOf(Announced(mapOf("location_name" to "Our Home"), "192.168.50.10", 8123)))
        val finds = mutableListOf<Found>()
        val job = launch { searchQuick(lan, home, StandardTestDispatcher(testScheduler)).toList(finds) }
        runCurrent()
        assertEquals(listOf(Found("Our Home", "http://192.168.50.10:8123", ip = "192.168.50.10")), finds)
        for (usual in listOf("http://homeassistant.local", "http://homeassistant.local:8123", "http://homeassistant", "http://homeassistant:8123")) {
            assertTrue(usual, home.asked.any { it.url == "$usual/auth/providers" })
        }
        assertTrue("no https address is ever guessed", home.asked.none { it.url.startsWith("https") })
        assertEquals(1, lan.listening)
        assertTrue("still listening", job.isActive)
        advanceTimeBy(8_001)
        assertFalse("it stops after about eight seconds", job.isActive)
        assertEquals(0, lan.listening)
    }

    @Test fun `an announced address that does not answer falls back to the next one`() = runTest {
        val home = FakeHome("http://192.168.50.10:8123")
        val lan = FakeLan(announced = listOf(Announced(mapOf("internal_url" to "https://home.example.org", "location_name" to "Our Home"), "192.168.50.10", 8123)))
        val finds = mutableListOf<Found>()
        val job = launch { searchQuick(lan, home, StandardTestDispatcher(testScheduler)).toList(finds) }
        runCurrent()
        assertEquals(listOf("http://192.168.50.10:8123"), finds.map { it.base })
        job.cancel()
        runCurrent()
        assertEquals("cancelling stops the listening", 0, lan.listening)
    }

    @Test fun `a usual address that answers is found with its numeric address`() = runTest {
        val home = FakeHome("http://homeassistant.local:8123")
        val lan = FakeLan(names = mapOf("homeassistant.local" to "192.168.50.10"))
        val finds = mutableListOf<Found>()
        val job = launch { searchQuick(lan, home, StandardTestDispatcher(testScheduler)).toList(finds) }
        runCurrent()
        assertEquals(listOf(Found(null, "http://homeassistant.local:8123", ip = "192.168.50.10")), finds)
        job.cancel()
    }

    @Test fun `something announced that is not a home is not listed`() = runTest {
        val printer = FakeTransport { ok("<html>printer</html>") }
        val lan = FakeLan(announced = listOf(Announced(emptyMap(), "192.168.50.30", 8123)))
        val finds = mutableListOf<Found>()
        launch { searchQuick(lan, printer, StandardTestDispatcher(testScheduler)).toList(finds) }
        advanceTimeBy(8_001)
        assertTrue(finds.isEmpty())
    }

    @Test fun `looking harder asks only open ports on the phone's own network`() = runTest {
        val home = FakeHome("http://192.168.50.10:8123")
        val lan = FakeLan(open = setOf("192.168.50.10:8123", "192.168.50.30:8123", "192.168.50.31:80"))
        val finds = mutableListOf<Found>()
        launch { searchHarder(lan, home, StandardTestDispatcher(testScheduler)).toList(finds) }
        advanceUntilIdle()
        assertEquals(listOf(Found(null, "http://192.168.50.10:8123", ip = "192.168.50.10")), finds)
        assertEquals(253, lan.portsAsked.map { it.substringBefore(':') }.toSet().size)
        assertTrue(lan.portsAsked.all { it.startsWith("192.168.50.") })
        assertEquals("both ports for every address that is not a home, one for the home found on the first", 252 * 2 + 1, lan.portsAsked.size)
        assertEquals(setOf("192.168.50.10:8123", "192.168.50.30:8123", "192.168.50.31"), home.asked.map { it.url.removePrefix("http://").substringBefore('/') }.toSet())
        assertTrue("a scan hit never gets the weaker question", home.asked.none { it.url.endsWith("/api/") })
    }

    @Test fun `looking harder does nothing off Wi-Fi or on a public network`() = runTest {
        val home = FakeHome()
        for (net in listOf(null, WifiNet("203.0.113.5", 24), WifiNet("100.64.1.2", 16))) {
            val lan = FakeLan(net = net, open = setOf("192.168.50.10:8123"))
            val finds = mutableListOf<Found>()
            launch { searchHarder(lan, home, StandardTestDispatcher(testScheduler)).toList(finds) }
            advanceUntilIdle()
            assertTrue(finds.isEmpty())
            assertTrue(lan.portsAsked.isEmpty())
        }
        assertTrue(home.asked.isEmpty())
    }

    @Test fun `without any network there is nothing to hear and nothing to scan`() = runTest {
        val finds = mutableListOf<Found>()
        launch { searchQuick(NoLan, FakeTransport { HttpAnswer.Failed(Problem.UNREACHABLE) }, StandardTestDispatcher(testScheduler)).toList(finds) }
        advanceUntilIdle()
        assertTrue(finds.isEmpty())
        assertNull(NoLan.wifi())
        assertFalse(NoLan.portOpen("192.168.50.10", 8123, 1))
    }

    // ---- port 80, the weaker sign, redirects ----

    @Test fun `a home on port 80 is found by its usual name`() = runTest {
        val home = FakeHome("http://homeassistant.local")
        val lan = FakeLan(names = mapOf("homeassistant.local" to "192.168.50.10"))
        val finds = mutableListOf<Found>()
        val job = launch { searchQuick(lan, home, StandardTestDispatcher(testScheduler)).toList(finds) }
        runCurrent()
        assertEquals(listOf(Found(null, "http://homeassistant.local", ip = "192.168.50.10")), finds)
        job.cancel()
    }

    @Test fun `a home announced on port 80 is found at the address it was heard from`() = runTest {
        val home = FakeHome("http://192.168.50.10")
        val lan = FakeLan(announced = listOf(Announced(mapOf("location_name" to "Our Home", "internal_url" to "http://homeassistant.local"), "192.168.50.10", 80)))
        val finds = mutableListOf<Found>()
        val job = launch { searchQuick(lan, home, StandardTestDispatcher(testScheduler)).toList(finds) }
        runCurrent()
        assertEquals(listOf(Found("Our Home", "http://192.168.50.10", ip = "192.168.50.10")), finds)
        job.cancel()
    }

    @Test fun `looking harder finds a home on port 80`() = runTest {
        val home = FakeHome("http://192.168.50.10")
        val lan = FakeLan(open = setOf("192.168.50.10:80"))
        val finds = mutableListOf<Found>()
        launch { searchHarder(lan, home, StandardTestDispatcher(testScheduler)).toList(finds) }
        advanceUntilIdle()
        assertEquals(listOf(Found(null, "http://192.168.50.10", ip = "192.168.50.10")), finds)
        assertTrue("192.168.50.10:8123" in lan.portsAsked && "192.168.50.10:80" in lan.portsAsked)
    }

    @Test fun `the usual addresses cover both names on both ports, in plain http`() {
        assertEquals(listOf("http://homeassistant.local", "http://homeassistant.local:8123", "http://homeassistant", "http://homeassistant:8123"), USUAL_ADDRESSES)
        assertEquals(listOf(8123, 80), HA_PORTS)
        assertEquals("homeassistant.local", hostOf("http://homeassistant.local"))
        assertEquals("192.168.50.10", hostOf("http://192.168.50.10:8123"))
        assertEquals("[fe80::1]", hostOf("http://[fe80::1]"))
    }

    @Test fun `the 401 of the api is a sign only for typed and announced addresses`() {
        val bare = FakeTransport { if (it.url.endsWith("/api/")) HttpAnswer.Got(401, "401: Unauthorized") else HttpAnswer.Got(404, "404: Not Found") }
        val base = "http://192.168.50.10"
        assertEquals(Probe.NotHome, probe(bare, base))
        assertEquals(Probe.Home(base, passwords = true), probe(bare, base, weak = true))
        val other = FakeTransport { if (it.url.endsWith("/api/")) HttpAnswer.Got(401, "<html>Login required</html>") else HttpAnswer.Got(404, "") }
        assertEquals("another server's 401 is not a home", Probe.NotHome, probe(other, base, weak = true))
        assertTrue(bare.asked.all { it.token == null })
    }

    @Test fun `one redirect on the same host is followed, and the find is where it led`() {
        val home = FakeHome("http://192.168.50.10:8123")
        val both = FakeTransport { request ->
            if (request.url.startsWith("http://192.168.50.10/")) HttpAnswer.Got(301, "", location = request.url.replace("192.168.50.10/", "192.168.50.10:8123/"))
            else home.send(request)
        }
        assertEquals(Probe.Home("http://192.168.50.10:8123", passwords = true), probe(both, "http://192.168.50.10"))
        assertEquals(listOf("http://192.168.50.10/auth/providers", "http://192.168.50.10:8123/auth/providers"), both.asked.map { it.url })
    }

    @Test fun `a redirect to another host, or a second one, is not followed`() {
        val away = FakeTransport { HttpAnswer.Got(302, "", location = "http://elsewhere.example.org/auth/providers") }
        assertEquals(Probe.NotHome, probe(away, "http://192.168.50.10"))
        assertTrue(away.asked.none { it.url.contains("elsewhere") })

        val loop = FakeTransport { HttpAnswer.Got(302, "", location = "/auth/providers?again=1") }
        assertEquals(Probe.NotHome, probe(loop, "http://192.168.50.10"))
        assertEquals("two questions, each followed once at most", 4, loop.asked.size)
    }

    @Test fun `redirect targets are worked out carefully`() {
        val base = "http://192.168.50.10"
        assertEquals("http://192.168.50.10:8123" to "/auth/providers", redirectTarget(base, "/auth/providers", "http://192.168.50.10:8123/auth/providers"))
        assertEquals("https://192.168.50.10" to "/auth/providers", redirectTarget(base, "/auth/providers", "https://192.168.50.10/auth/providers"))
        assertEquals(base to "/other?x=1", redirectTarget(base, "/auth/providers", "/other?x=1"))
        assertNull(redirectTarget(base, "/auth/providers", "http://192.168.50.11/auth/providers"))
        assertNull(redirectTarget(base, "/auth/providers", "http://user:pw@192.168.50.10/auth/providers"))
        assertNull(redirectTarget(base, "/auth/providers", "ftp://192.168.50.10/x"))
        assertNull(redirectTarget(base, "/auth/providers", null))
        assertNull(redirectTarget(base, "/auth/providers", " "))
        assertNull(redirectTarget(base, "/auth/providers", "http://[bad"))
    }

    @Test fun `a phone that cannot listen says so and still tries the usual addresses`() = runTest {
        val home = FakeHome("http://homeassistant.local:8123")
        var deaf = false
        val finds = mutableListOf<Found>()
        launch { searchQuick(FakeLan(deaf = true), home, StandardTestDispatcher(testScheduler), onDeaf = { deaf = true }).toList(finds) }
        advanceUntilIdle()
        assertTrue(deaf)
        assertEquals(listOf("http://homeassistant.local:8123"), finds.map { it.base })
    }
}
