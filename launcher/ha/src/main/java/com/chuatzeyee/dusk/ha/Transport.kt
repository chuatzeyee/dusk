package com.chuatzeyee.dusk.ha

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownServiceException
import javax.net.ssl.SSLException

/**
 * One request. Not a data class on purpose: the token and the body (which can hold a password) must never end up in
 * a printed string. A null [token] sends no Authorization header; [form] sends the body as a web form, not JSON.
 */
class HttpRequest(val method: String, val url: String, val token: String?, val body: String? = null, val form: Boolean = false) {
    override fun toString(): String = "HttpRequest($method $url)"
}

sealed interface HttpAnswer {
    /** [location] is where a redirect points, only set for a 3xx answer. Redirects are never followed here. */
    data class Got(val code: Int, val body: String, val location: String? = null) : HttpAnswer
    data class Failed(val problem: Problem) : HttpAnswer
}

/** The seam between the Home Assistant calls and the network, so the calls can be tested without one. Blocking. */
fun interface Transport {
    fun send(request: HttpRequest): HttpAnswer

    /** The same request for a picture: the answer as bytes. Null when there is none to be had. */
    fun bytes(request: HttpRequest): ByteArray? = null
}

/**
 * The platform HTTP stack. Redirects are not followed: a Home Assistant never redirects its API, and following one
 * could hand the token to another host. Answers larger than [maxBytes] are refused instead of filling memory.
 */
class UrlTransport(
    private val connectTimeoutMs: Int = 4_000,
    private val readTimeoutMs: Int = 10_000,
    private val maxBytes: Int = 24 * 1024 * 1024,
    /** How a connection is opened. The search on Wi-Fi passes the Wi-Fi network's own opener here. */
    private val open: Opener = DefaultOpener,
) : Transport {

    private sealed interface Raw {
        class Got(val code: Int, val bytes: ByteArray, val location: String?) : Raw
        class Failed(val problem: Problem) : Raw
    }

    override fun send(request: HttpRequest): HttpAnswer = when (val raw = exchange(request, maxBytes)) {
        is Raw.Failed -> HttpAnswer.Failed(raw.problem)
        is Raw.Got -> HttpAnswer.Got(raw.code, String(raw.bytes, Charsets.UTF_8), raw.location)
    }

    /** A picture is only taken from a plain 200 answer, and never one larger than [PICTURE_MAX_BYTES]. */
    override fun bytes(request: HttpRequest): ByteArray? =
        (exchange(request, minOf(maxBytes, PICTURE_MAX_BYTES)) as? Raw.Got)?.takeIf { it.code == HttpURLConnection.HTTP_OK }?.bytes

    private fun exchange(request: HttpRequest, cap: Int): Raw {
        val connection = try {
            open(URL(request.url)) as? HttpURLConnection ?: return Raw.Failed(Problem.UNREACHABLE)
        } catch (e: IOException) {
            return Raw.Failed(problemOf(e))
        }
        return try {
            connection.requestMethod = request.method
            connection.connectTimeout = connectTimeoutMs
            connection.readTimeout = readTimeoutMs
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            if (request.token != null) connection.setRequestProperty("Authorization", "Bearer ${request.token}")
            connection.setRequestProperty("Accept", "application/json")
            if (request.body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", if (request.form) "application/x-www-form-urlencoded" else "application/json")
                connection.outputStream.use { it.write(request.body.toByteArray(Charsets.UTF_8)) }
            }
            val code = connection.responseCode
            val stream = if (code >= HttpURLConnection.HTTP_BAD_REQUEST) connection.errorStream else connection.inputStream
            val body = if (stream == null) ByteArray(0) else stream.use { readCapped(it, cap) }
            val promised = connection.contentLengthLong
            when {
                body == null -> Raw.Failed(Problem.BAD_ANSWER)
                // The server promised more than arrived: the connection was cut, and half an answer is no answer.
                promised >= 0 && body.size.toLong() < promised -> Raw.Failed(Problem.BAD_ANSWER)
                else -> Raw.Got(code, body, if (code in 300..399) connection.getHeaderField("Location") else null)
            }
        } catch (e: IOException) {
            Raw.Failed(problemOf(e))
        } catch (e: SecurityException) {
            Raw.Failed(Problem.UNREACHABLE)   // the host app lacks the INTERNET permission: nothing can be reached
        } catch (e: IllegalArgumentException) {
            Raw.Failed(Problem.UNREACHABLE)   // an address the platform cannot use (bad port, bad host)
        } finally {
            connection.disconnect()
        }
    }

    /** The whole body, or null when it is larger than the cap. */
    private fun readCapped(input: InputStream, cap: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            if (out.size() + n > cap) return null
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }
}

/** No picture larger than this is taken into memory. */
const val PICTURE_MAX_BYTES: Int = 4 * 1024 * 1024

/** Which sentence an I/O failure earns. The exception's own text is never shown or stored: it can hold the address. */
internal fun problemOf(e: IOException): Problem = when {
    e is SocketTimeoutException -> Problem.TIMED_OUT
    e is SSLException -> Problem.CERTIFICATE
    e is UnknownServiceException || e.message?.contains("cleartext", ignoreCase = true) == true -> Problem.CLEARTEXT_BLOCKED
    else -> Problem.UNREACHABLE
}
