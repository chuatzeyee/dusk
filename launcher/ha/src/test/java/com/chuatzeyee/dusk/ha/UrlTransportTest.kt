package com.chuatzeyee.dusk.ha

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.UnknownServiceException
import java.util.concurrent.CopyOnWriteArrayList
import javax.net.ssl.SSLHandshakeException
import kotlin.concurrent.thread

/**
 * The real platform HTTP stack against a tiny server on the loopback interface of the machine running the tests.
 * Nothing here leaves the machine.
 */
class UrlTransportTest {
    private val servers = mutableListOf<ServerSocket>()
    private val requests = CopyOnWriteArrayList<String>()

    /** Serves every connection with [respond], which gets the raw request text and writes raw bytes back. */
    private fun serve(respond: (String, Socket) -> Unit): String {
        val server = ServerSocket(0, 8, InetAddress.getLoopbackAddress())
        servers += server
        thread(isDaemon = true) {
            while (!server.isClosed) {
                val socket = try { server.accept() } catch (e: IOException) { break }   // closed by the test: stop serving
                thread(isDaemon = true) {
                    socket.use {
                        val request = readRequest(it)
                        requests += request
                        try { respond(request, it) } catch (e: IOException) { /* the client gave up first, which some tests want */ }
                    }
                }
            }
        }
        return "http://127.0.0.1:${server.localPort}"
    }

    private fun readRequest(socket: Socket): String {
        val input = socket.getInputStream()
        val head = StringBuilder()
        while (!head.endsWith("\r\n\r\n")) {
            val b = input.read()
            if (b < 0) return head.toString()
            head.append(b.toChar())
        }
        val length = Regex("(?i)content-length: (\\d+)").find(head)?.groupValues?.get(1)?.toInt() ?: 0
        val body = ByteArray(length)
        var read = 0
        while (read < length) {
            val n = input.read(body, read, length - read)
            if (n < 0) break
            read += n
        }
        return head.toString() + String(body, 0, read, Charsets.UTF_8)
    }

    private fun reply(socket: Socket, status: String, body: String, extra: String = "") {
        val bytes = body.toByteArray(Charsets.UTF_8)
        socket.getOutputStream().apply {
            write("HTTP/1.1 $status\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n$extra\r\n".toByteArray())
            write(bytes)
            flush()
        }
    }

    @After fun closeServers() = servers.forEach { it.close() }

    @Test fun `a get carries the bearer token and returns the body`() {
        val base = serve { _, s -> reply(s, "200 OK", API_RUNNING) }
        val answer = UrlTransport().send(HttpRequest("GET", "$base/api/", "made-up-token"))
        assertEquals(HttpAnswer.Got(200, API_RUNNING), answer)
        assertTrue(requests.single().startsWith("GET /api/ HTTP/1.1"))
        assertTrue(requests.single().contains("Authorization: Bearer made-up-token"))
    }

    @Test fun `a post sends its json body`() {
        val base = serve { _, s -> reply(s, "200 OK", "[]") }
        val answer = UrlTransport().send(HttpRequest("POST", "$base/api/services/light/turn_on", "t", """{"entity_id":"light.a"}"""))
        assertEquals(HttpAnswer.Got(200, "[]"), answer)
        assertTrue(requests.single().contains("Content-Type: application/json"))
        assertTrue(requests.single().endsWith("""{"entity_id":"light.a"}"""))
    }

    @Test fun `an error status comes back with its code, not as a crash`() {
        val base = serve { _, s -> reply(s, "401 Unauthorized", "401: Unauthorized") }
        assertEquals(HttpAnswer.Got(401, "401: Unauthorized"), UrlTransport().send(HttpRequest("GET", "$base/api/", "old")))
    }

    @Test fun `the whole client reads a refused token from a real answer`() {
        val base = serve { _, s -> reply(s, "401 Unauthorized", "") }
        assertEquals(Outcome.Fail(Problem.TOKEN_REFUSED), HaApi(Connection(listOf(base), "old"), UrlTransport()).ping())
    }

    @Test fun `the whole client reads states from a real answer`() {
        val base = serve { _, s -> reply(s, "200 OK", statesJson(light("a", true), lock("front", "locked"))) }
        val states = HaApi(Connection(listOf(base), "t"), UrlTransport()).states()
        assertEquals(listOf("light.a", "lock.front"), (states as Outcome.Ok).value.map { it.id })
    }

    @Test fun `a redirect is not followed, so the token is never sent on`() {
        val elsewhere = serve { _, s -> reply(s, "200 OK", API_RUNNING) }
        val seenElsewhere = requests.size
        val base = serve { _, s -> reply(s, "302 Found", "", "Location: $elsewhere/api/\r\n") }
        val answer = UrlTransport().send(HttpRequest("GET", "$base/api/", "made-up-token"))
        assertEquals(302, (answer as HttpAnswer.Got).code)
        assertEquals("only the first server was asked", seenElsewhere + 1, requests.size)
    }

    @Test fun `a server that never answers times out`() {
        val base = serve { _, _ -> Thread.sleep(1_500) }
        val answer = UrlTransport(connectTimeoutMs = 500, readTimeoutMs = 200).send(HttpRequest("GET", "$base/api/", "t"))
        assertEquals(HttpAnswer.Failed(Problem.TIMED_OUT), answer)
    }

    @Test fun `nothing listening is unreachable`() {
        val free = ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { it.localPort }
        assertEquals(HttpAnswer.Failed(Problem.UNREACHABLE), UrlTransport().send(HttpRequest("GET", "http://127.0.0.1:$free/api/", "t")))
    }

    @Test fun `a connection cut in the middle is a failure, not half an answer and not a crash`() {
        val base = serve { _, s -> s.getOutputStream().apply { write("HTTP/1.1 200 OK\r\nContent-Length: 500\r\n\r\n[{".toByteArray()); flush() } }
        val answer = UrlTransport().send(HttpRequest("GET", "$base/api/states", "t"))
        assertTrue(answer.toString(), answer is HttpAnswer.Failed)
    }

    @Test fun `an answer larger than the cap is refused`() {
        val base = serve { _, s -> reply(s, "200 OK", "x".repeat(5_000)) }
        assertEquals(HttpAnswer.Failed(Problem.BAD_ANSWER), UrlTransport(maxBytes = 1_000).send(HttpRequest("GET", "$base/api/states", "t")))
    }

    @Test fun `a token with a line break never reaches the wire`() {
        val base = serve { _, s -> reply(s, "200 OK", "[]") }
        val answer = UrlTransport().send(HttpRequest("GET", "$base/api/", "bad\r\nX-Injected: 1"))
        assertTrue(answer.toString(), answer is HttpAnswer.Failed)
        assertTrue(requests.none { it.contains("X-Injected") })
    }

    @Test fun `an address the platform cannot use is unreachable`() {
        assertEquals(HttpAnswer.Failed(Problem.UNREACHABLE), UrlTransport().send(HttpRequest("GET", "nonsense", "t")))
        assertEquals(HttpAnswer.Failed(Problem.UNREACHABLE), UrlTransport().send(HttpRequest("GET", "ftp://127.0.0.1/api/", "t")))
    }

    @Test fun `io failures map to their sentences`() {
        assertEquals(Problem.TIMED_OUT, problemOf(SocketTimeoutException("timeout")))
        assertEquals(Problem.CERTIFICATE, problemOf(SSLHandshakeException("bad certificate")))
        assertEquals(Problem.CLEARTEXT_BLOCKED, problemOf(UnknownServiceException("CLEARTEXT communication not permitted")))
        assertEquals(Problem.CLEARTEXT_BLOCKED, problemOf(IOException("Cleartext HTTP traffic to host not permitted")))
        assertEquals(Problem.UNREACHABLE, problemOf(java.net.ConnectException("refused")))
        assertEquals(Problem.UNREACHABLE, problemOf(java.net.UnknownHostException("nope")))
    }
}
