package com.chuatzeyee.dusk.ha

import java.net.URI
import java.net.URISyntaxException

/** What the user typed as an address, checked. [Ok.base] has a scheme, a host, maybe a port, and no trailing slash. */
sealed interface AddressCheck {
    data class Ok(val base: String) : AddressCheck
    data class Bad(val sentence: String) : AddressCheck
}

private const val MAX_PORT = 65535

/**
 * Accepts http and https addresses only. A bare host such as `homeassistant.local:8123` is read as http, the way
 * Home Assistant serves on a home network. Credentials, paths, queries and fragments are refused.
 */
fun checkAddress(raw: String): AddressCheck {
    val typed = raw.trim()
    if (typed.isEmpty()) return AddressCheck.Bad("Enter the address of your Home Assistant.")
    if (typed.any { it.isWhitespace() }) return AddressCheck.Bad("An address cannot contain spaces.")
    val withScheme = if ("://" in typed) typed else "http://$typed"
    val uri = try {
        URI(withScheme)
    } catch (e: URISyntaxException) {
        return AddressCheck.Bad("That does not look like an address. Try something like http://homeassistant.local:8123")
    }
    val scheme = uri.scheme?.lowercase()
    if (scheme != "http" && scheme != "https") return AddressCheck.Bad("The address must start with http or https.")
    if (uri.rawUserInfo != null || "@" in (uri.rawAuthority ?: "")) {
        return AddressCheck.Bad("Leave the user name and password out of the address. The token goes in its own box.")
    }
    val host = uri.host
    if (host.isNullOrEmpty()) return AddressCheck.Bad("That does not look like an address. Try something like http://homeassistant.local:8123")
    if (uri.port == 0 || uri.port > MAX_PORT) return AddressCheck.Bad("The port number is not valid.")
    val path = uri.rawPath.orEmpty()
    if ((path.isNotEmpty() && path != "/") || uri.rawQuery != null || uri.rawFragment != null) {
        return AddressCheck.Bad("Use only the first part of the address, up to the port.")
    }
    val port = if (uri.port > 0) ":${uri.port}" else ""
    val shownHost = if (':' in host && !host.startsWith("[")) "[$host]" else host
    return AddressCheck.Ok("$scheme://${shownHost.lowercase()}$port")
}

/** The away address is optional: empty is fine and gives null. */
fun checkOptionalAddress(raw: String): AddressCheck? = if (raw.isBlank()) null else checkAddress(raw)
