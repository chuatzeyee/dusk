package com.chuatzeyee.dusk.ha

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.IOException
import java.net.URI
import java.net.URISyntaxException

/** A Home Assistant found on the network. [name] is the home's own name when it announced one. */
data class Found(
    val name: String?,
    val base: String,
    /** The numeric address behind [base] when known, so the same home found two ways shows once. */
    val ip: String? = null,
    /** Whether it signs people in by name and password. */
    val passwords: Boolean = true,
    /** False while its first time setup has not been finished in a browser. */
    val ready: Boolean = true,
)

/** One `_home-assistant._tcp` announcement: its TXT records, and where it was resolved to. */
data class Announced(val txt: Map<String, String>, val host: String?, val port: Int)

/** The Wi-Fi the phone is on: its own IPv4 address there and the length of the network prefix. */
data class WifiNet(val address: String, val prefix: Int)

/** The phone could not start listening for announcements at all. */
class ListenFailed : IOException("service discovery did not start")

/** What the phone's network can tell us. The Android side is thin; everything that decides is in this file. */
interface Lan {
    /** Announcements as they are resolved. Collecting starts the search, cancelling stops it. Fails with [ListenFailed]. */
    fun announcements(): Flow<Announced>
    /** The Wi-Fi network, or null when the phone is not on Wi-Fi. Mobile data never counts. */
    fun wifi(): WifiNet?
    /** Whether a VPN is on. It can keep the phone from reaching its own Wi-Fi. */
    fun vpn(): Boolean
    /** Whether something accepts connections there, asked over Wi-Fi only. Blocking. */
    fun portOpen(host: String, port: Int, timeoutMs: Int): Boolean
    /** The numeric address of a host name, looked up on the Wi-Fi, or null when it has none. Blocking. */
    fun addressOf(host: String): String?
}

/** No network to ask: nothing is announced and nothing is scanned. The usual addresses are still tried. */
object NoLan : Lan {
    override fun announcements(): Flow<Announced> = emptyFlow()
    override fun wifi(): WifiNet? = null
    override fun vpn(): Boolean = false
    override fun portOpen(host: String, port: Int, timeoutMs: Int): Boolean = false
    override fun addressOf(host: String): String? = null
}

const val HA_SERVICE_TYPE: String = "_home-assistant._tcp"

/** The two ports a Home Assistant answers on: 8123 on most installs, 80 on others. Plain http only. */
val HA_PORTS: List<Int> = listOf(8123, 80)
private const val HTTP_PORT = 80

/** `http://host` for port 80, `http://host:port` otherwise. */
internal fun httpBase(host: String, port: Int): String = if (port == HTTP_PORT) "http://$host" else "http://$host:$port"

/** The names a Home Assistant usually has on a home network, on both ports. Never https: that is only used when typed. */
val USUAL_ADDRESSES: List<String> = listOf("homeassistant.local", "homeassistant").flatMap { host -> listOf(httpBase(host, 80), httpBase(host, 8123)) }

private const val MDNS_WAIT_MS = 8_000L
private const val SCAN_WAIT_MS = 9_000L
private const val SCAN_PARALLEL = 48
private const val SCAN_CONNECT_MS = 350
private const val LARGEST_SCAN_PREFIX = 24
private const val IPV4_BITS = 32
private val REDIRECTS = setOf(301, 302, 303, 307, 308)

/** The home's name in an announcement. */
fun nameOf(a: Announced): String? = a.txt["location_name"]?.trim()?.takeIf { it.isNotEmpty() }

internal fun hostOf(base: String): String {
    val authority = base.substringAfter("://").substringBefore('/')
    return if (authority.endsWith("]")) authority else authority.substringBeforeLast(':')
}

/**
 * The addresses an announcement offers, best first. The numeric address the announcement was resolved to comes
 * first whenever the owner's own home address is a name (`.local` or without dots) that this phone may fail to look
 * up; a home address that is numeric or a real domain keeps first place. The general address is last. Each is
 * checked like a typed one, so nothing odd (credentials, other schemes) gets through.
 */
fun candidates(a: Announced): List<String> {
    val resolved = a.host?.takeIf { it.isNotEmpty() && a.port in 1..65535 }?.let { host ->
        httpBase(if (':' in host && !host.startsWith("[")) "[${host.substringBefore('%')}]" else host, a.port)
    }
    val internal = (a.txt["internal_url"]?.let(::checkAddress) as? AddressCheck.Ok)?.base
    val nameOnly = internal != null && hostOf(internal).let { it.endsWith(".local") || ('.' !in it && ':' !in it) }
    val ordered = if (nameOnly) listOf(resolved, internal, a.txt["base_url"]) else listOf(internal, resolved, a.txt["base_url"])
    return ordered.filterNotNull().mapNotNull { (checkAddress(it) as? AddressCheck.Ok)?.base }.distinct()
}

/** What answered at an address. */
sealed interface Probe {
    /** A Home Assistant. [base] is where it really is, which differs from what was asked after a redirect. */
    data class Home(val base: String, val passwords: Boolean, val ready: Boolean = true) : Probe
    data object NotHome : Probe
    data object Silent : Probe
}

private class Asked(val base: String, val answer: HttpAnswer.Got)

/**
 * One question without any token. A redirect is followed once, and only to the same host (some installs send plain
 * http, or one port, on to another); nothing secret is ever sent, so nothing can be forwarded.
 */
private fun ask(transport: Transport, base: String, path: String): Asked? {
    val answer = transport.send(HttpRequest("GET", base + path, null)) as? HttpAnswer.Got ?: return null
    if (answer.code !in REDIRECTS) return Asked(base, answer)
    val target = redirectTarget(base, path, answer.location) ?: return Asked(base, answer)
    val again = transport.send(HttpRequest("GET", target.first + target.second, null)) as? HttpAnswer.Got ?: return null
    return Asked(target.first, again)
}

/** Where a redirect leads, as a checked base and a path, or null when it leaves the host or is not a web address. */
internal fun redirectTarget(base: String, path: String, location: String?): Pair<String, String>? {
    if (location.isNullOrBlank()) return null
    val from = try { URI(base + path) } catch (e: URISyntaxException) { return null }   // our own address: cannot happen, and is then not followed
    val to = try { from.resolve(location.trim()) } catch (e: IllegalArgumentException) { return null }   // a Location that is not an address
    if (to.host == null || !to.host.equals(from.host, ignoreCase = true) || to.rawUserInfo != null) return null
    val port = if (to.port > 0) ":${to.port}" else ""
    val next = (checkAddress("${to.scheme}://${to.host}$port") as? AddressCheck.Ok)?.base ?: return null
    return next to (to.rawPath.orEmpty().ifEmpty { "/" } + (to.rawQuery?.let { "?$it" } ?: ""))
}

/**
 * Asks an address whether it is a Home Assistant, without signing in.
 *  1. `GET /auth/providers`, which only Home Assistant answers, with the ways to sign in: newer versions as
 *     `{"providers": [...]}`, older ones as a bare list. It also tells whether names and passwords work there.
 *  2. `GET /manifest.json`, whose name says Home Assistant.
 *  3. Only with [weak] (an address the user typed, or one that was announced as a Home Assistant, never a scan hit):
 *     `GET /api/` answering 401 with Home Assistant's own words.
 */
fun probe(transport: Transport, base: String, weak: Boolean = false): Probe {
    val first = ask(transport, base, "/auth/providers") ?: return Probe.Silent
    val at = first.base
    val json = parseJson(first.answer.body)
    val providers = (json as? JsonObject)?.get("providers") as? JsonArray ?: json as? JsonArray
    if (first.answer.code == 200 && providers != null && providers.isNotEmpty() && providers.all { it is JsonObject }) {
        val types = providers.mapNotNull { ((it as JsonObject)["type"] as? JsonPrimitive)?.content }
        if (types.isNotEmpty()) return Probe.Home(at, passwords = "homeassistant" in types)
    }
    if (((json as? JsonObject)?.get("code") as? JsonPrimitive)?.content == "onboarding_required") return Probe.Home(at, passwords = true, ready = false)
    val manifest = ask(transport, at, "/manifest.json")?.answer
    val name = ((manifest?.let { parseJson(it.body) } as? JsonObject)?.get("name") as? JsonPrimitive)?.content.orEmpty()
    if (manifest?.code == 200 && "Home Assistant" in name) return Probe.Home(at, passwords = true)
    if (weak) {
        val api = ask(transport, at, "/api/")?.answer
        if (api?.code == 401 && "401: Unauthorized" in api.body) return Probe.Home(at, passwords = true)
    }
    return Probe.NotHome
}

private fun found(name: String?, ip: String?, home: Probe.Home) = Found(name, home.base, ip, home.passwords, home.ready)

/**
 * The quick search: listens for announcements for about eight seconds and, at the same time, tries the usual names
 * on ports 80 and 8123. Every find has been confirmed by [probe]. The flow ends when there is nothing left to wait
 * for. [onDeaf] is called when the phone could not listen for announcements at all.
 */
fun searchQuick(
    lan: Lan,
    transport: Transport,
    io: CoroutineDispatcher,
    waitMs: Long = MDNS_WAIT_MS,
    onDeaf: () -> Unit = {},
): Flow<Found> = channelFlow {
    launch {
        withTimeoutOrNull(waitMs) {
            lan.announcements().catch { e -> if (e is ListenFailed) onDeaf() else throw e }.collect { a ->
                launch {
                    for (base in candidates(a)) {
                        val home = probe(transport, base, weak = true) as? Probe.Home ?: continue
                        send(found(nameOf(a), a.host, home))
                        break
                    }
                }
            }
        }
    }
    USUAL_ADDRESSES.forEach { base ->
        launch {
            val home = probe(transport, base) as? Probe.Home ?: return@launch
            send(found(null, lan.addressOf(hostOf(base)), home))
        }
    }
}.flowOn(io)

/**
 * "Look harder": tries ports 8123 and 80 on every address of the phone's own Wi-Fi network (never more than 254 of
 * them, never a public range, never over mobile data), a few at a time with short waits, and confirms each one that
 * answers with [probe] (the strict questions only). Gives up after a few seconds.
 */
fun searchHarder(lan: Lan, transport: Transport, io: CoroutineDispatcher, waitMs: Long = SCAN_WAIT_MS): Flow<Found> = channelFlow {
    val hosts = lan.wifi()?.let(::scanHosts).orEmpty()
    val gate = Semaphore(SCAN_PARALLEL)
    withTimeoutOrNull(waitMs) {
        hosts.forEach { host ->
            launch {
                for (port in HA_PORTS) {
                    val home = gate.withPermit {
                        if (lan.portOpen(host, port, SCAN_CONNECT_MS)) probe(transport, httpBase(host, port)) as? Probe.Home else null
                    } ?: continue
                    send(found(null, host, home))
                    break
                }
            }
        }
    }
}.flowOn(io)

private fun octets(address: String): List<Int>? {
    val parts = address.split('.').map { it.toIntOrNull() }
    return if (parts.size == 4 && parts.all { it != null && it in 0..255 }) parts.filterNotNull() else null
}

/** Private home ranges only: 10.x, 172.16 to 172.31, 192.168.x. */
internal fun isPrivate(address: String): Boolean {
    val o = octets(address) ?: return false
    return o[0] == 10 || (o[0] == 172 && o[1] in 16..31) || (o[0] == 192 && o[1] == 168)
}

/**
 * The addresses worth trying around the phone's own: its network when that is a /24 or smaller, and otherwise just
 * the 256 addresses around the phone. The network's first and last address and the phone itself are left out.
 * Anything that is not a private IPv4 network gives nothing.
 */
fun scanHosts(wifi: WifiNet): List<String> {
    val o = octets(wifi.address) ?: return emptyList()
    if (!isPrivate(wifi.address) || wifi.prefix !in 1..IPV4_BITS) return emptyList()
    val prefix = wifi.prefix.coerceAtLeast(LARGEST_SCAN_PREFIX)
    val size = 1 shl (IPV4_BITS - prefix)
    if (size < 4) return emptyList()
    val start = o[3] / size * size
    return (start + 1 until start + size - 1).filter { it != o[3] }.map { "${o[0]}.${o[1]}.${o[2]}.$it" }
}

/**
 * Adds a find to the list. The same home found twice (same address, or the same numeric address) shows once, and
 * the find that knows the home's name wins. Named homes come first.
 */
fun merge(finds: List<Found>, next: Found): List<Found> {
    val same = finds.firstOrNull { it.base == next.base || (it.ip != null && it.ip == next.ip) }
    val merged = when {
        same == null -> finds + next
        same.name == null && next.name != null -> finds.map { if (it === same) next else it }
        else -> finds
    }
    return merged.sortedBy { it.name == null }
}
