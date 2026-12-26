package com.chuatzeyee.dusk.ha

import java.net.URL
import java.net.URLConnection

/** How a connection is opened: over the phone's default route, or over one chosen network. */
typealias Opener = (URL) -> URLConnection

/** The phone's default route. With a VPN on, this is the VPN. */
val DefaultOpener: Opener = { it.openConnection() }

/**
 * Whether a host lives on the home network: a private or link local address, a `.local` name, or a bare name
 * without dots (such as `homeassistant`). Requests to these must not be handed to a VPN, which cannot reach them.
 */
fun isHomeHost(host: String): Boolean {
    val h = host.trim().removePrefix("[").removeSuffix("]").lowercase()
    if (h.isEmpty()) return false
    if (':' in h) return h.startsWith("fe80:") || h.startsWith("fc") || h.startsWith("fd")
    val numeric = h.split('.').let { parts -> parts.size == 4 && parts.all { it.toIntOrNull() != null } }
    if (numeric) return isPrivate(h) || h.startsWith("169.254.")
    return h.endsWith(".local") || '.' !in h
}

/**
 * Sends requests for the home network over Wi-Fi itself, even while a VPN is the phone's default route, and
 * everything else over the default route. [wifi] is asked each time and gives null when the phone is not on Wi-Fi,
 * in which case the default route is used. With [everything] set, every request goes over Wi-Fi when there is one
 * (the search uses that: it only ever asks addresses on the Wi-Fi).
 */
fun localFirst(wifi: () -> Opener?, fallback: Opener = DefaultOpener, everything: Boolean = false): Opener = { url ->
    val overWifi = if (everything || isHomeHost(url.host.orEmpty())) wifi() else null
    (overWifi ?: fallback)(url)
}
