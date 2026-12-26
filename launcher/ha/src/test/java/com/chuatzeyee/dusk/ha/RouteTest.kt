package com.chuatzeyee.dusk.ha

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URL
import kotlin.concurrent.thread

/** Which way a request goes: over Wi-Fi itself for the home, even when a VPN is the phone's default route. */
class RouteTest {
    private val servers = mutableListOf<ServerSocket>()

    @After fun close() = servers.forEach { it.close() }

    /** A loopback server standing in for whatever the chosen route reaches. It answers every request with [body]. */
    private fun server(body: String, status: String = "200 OK", extra: String = ""): Int {
        val socket = ServerSocket(0, 8, InetAddress.getLoopbackAddress())
        servers += socket
        thread(isDaemon = true) {
            while (!socket.isClosed) {
                val client = try { socket.accept() } catch (e: java.io.IOException) { break }   // closed by the test
                client.use {
                    val input = it.getInputStream()
                    val head = StringBuilder()
                    while (!head.endsWith("\r\n\r\n")) { val b = input.read(); if (b < 0) break; head.append(b.toChar()) }
                    it.getOutputStream().write("HTTP/1.1 $status\r\nContent-Length: ${body.length}\r\nConnection: close\r\n$extra\r\n$body".toByteArray())
                }
            }
        }
        return socket.localPort
    }

    /** A route that records what it was asked for and really connects to a loopback server instead. */
    private class FakeRoute(private val port: Int) {
        val asked = mutableListOf<String>()
        val opener: Opener = { url -> asked += url.toString(); URL("http://127.0.0.1:$port${url.file}").openConnection() }
    }

    @Test fun `home hosts are private addresses, local names and bare names`() {
        for (host in listOf("192.168.50.10", "10.0.0.5", "172.20.1.1", "169.254.3.4", "homeassistant.local", "HomeAssistant.LOCAL", "homeassistant", "[fe80::1]", "fd12:3456::1")) {
            assertTrue(host, isHomeHost(host))
        }
        for (host in listOf("home.example.org", "8.8.8.8", "203.0.113.5", "100.64.1.2", "example.local.org", "[2001:db8::1]", "", " ")) {
            assertFalse(host, isHomeHost(host))
        }
    }

    @Test fun `with a VPN as the default, requests for the home still go over Wi-Fi`() {
        val wifi = FakeRoute(server("wifi"))
        val vpn = FakeRoute(server("vpn"))
        val transport = UrlTransport(open = localFirst({ wifi.opener }, fallback = vpn.opener))
        assertEquals(HttpAnswer.Got(200, "wifi"), transport.send(HttpRequest("GET", "http://192.168.50.10/api/states", "t")))
        assertEquals(HttpAnswer.Got(200, "wifi"), transport.send(HttpRequest("GET", "http://homeassistant.local:8123/api/states", "t")))
        assertEquals(listOf("http://192.168.50.10/api/states", "http://homeassistant.local:8123/api/states"), wifi.asked)
        assertTrue(vpn.asked.isEmpty())
    }

    @Test fun `the away address goes over the default route`() {
        val wifi = FakeRoute(server("wifi"))
        val vpn = FakeRoute(server("default"))
        val transport = UrlTransport(open = localFirst({ wifi.opener }, fallback = vpn.opener))
        assertEquals(HttpAnswer.Got(200, "default"), transport.send(HttpRequest("GET", "http://home.example.org/api/states", "t")))
        assertTrue(wifi.asked.isEmpty())
    }

    @Test fun `the search sends everything over Wi-Fi when there is one`() {
        val wifi = FakeRoute(server("wifi"))
        val vpn = FakeRoute(server("default"))
        val transport = UrlTransport(open = localFirst({ wifi.opener }, fallback = vpn.opener, everything = true))
        assertEquals(HttpAnswer.Got(200, "wifi"), transport.send(HttpRequest("GET", "http://home.example.org/auth/providers", null)))
        assertTrue(vpn.asked.isEmpty())
    }

    @Test fun `without Wi-Fi the default route is used`() {
        val fallback = FakeRoute(server("default"))
        var asked = 0
        val transport = UrlTransport(open = localFirst({ asked++; null }, fallback = fallback.opener))
        assertEquals(HttpAnswer.Got(200, "default"), transport.send(HttpRequest("GET", "http://192.168.50.10/api/states", "t")))
        assertEquals("Wi-Fi is looked for each time, it comes and goes", 1, asked)
        transport.send(HttpRequest("GET", "http://192.168.50.10/api/states", "t"))
        assertEquals(2, asked)
    }

    @Test fun `a redirect is reported with where it points, and is not followed`() {
        val port = server("", "301 Moved Permanently", "Location: http://192.168.50.10:8123/auth/providers\r\n")
        val answer = UrlTransport().send(HttpRequest("GET", "http://127.0.0.1:$port/auth/providers", null))
        assertEquals(HttpAnswer.Got(301, "", "http://192.168.50.10:8123/auth/providers"), answer)
    }

    @Test fun `a request without a token sends no authorisation`() {
        val route = FakeRoute(server("ok"))
        UrlTransport(open = route.opener).send(HttpRequest("GET", "http://192.168.50.10/auth/providers", null))
        assertEquals(1, route.asked.size)
    }
}
