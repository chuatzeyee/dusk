package com.chuatzeyee.dusk.ha

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import androidx.annotation.RequiresApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.UnknownHostException

/**
 * The phone's side of the search. Needs only install time permissions: INTERNET for the system's own service
 * discovery and the probes, ACCESS_NETWORK_STATE to find the Wi-Fi network, its address range and whether a VPN is
 * on. It does not read the Wi-Fi name and never asks for location. It takes no multicast lock: NsdManager hands the
 * listening to the system's own discovery service, which holds whatever it needs; a lock is only for apps that open
 * multicast sockets themselves.
 *
 * Everything local is sent over the Wi-Fi network itself, found by its transport rather than by being the default
 * route, so a VPN that is the phone's default does not swallow requests or name lookups meant for the home.
 */
class AndroidLan(context: Context) : Lan {
    private val app = context.applicationContext
    private val connectivity: ConnectivityManager? get() = app.getSystemService(ConnectivityManager::class.java)

    /** The Wi-Fi network that is not a VPN, when there is one. */
    private fun wifiNetwork(): Network? {
        val manager = connectivity ?: return null
        @Suppress("DEPRECATION")   // still the one call that lists networks without registering a callback
        return manager.allNetworks.firstOrNull { network ->
            val caps = manager.getNetworkCapabilities(network)
            caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        }
    }

    override fun wifi(): WifiNet? {
        val network = wifiNetwork() ?: return null
        val link = connectivity?.getLinkProperties(network)?.linkAddresses?.firstOrNull { it.address is Inet4Address } ?: return null
        val address = link.address.hostAddress ?: return null
        return WifiNet(address, link.prefixLength)
    }

    override fun vpn(): Boolean {
        val manager = connectivity ?: return false
        @Suppress("DEPRECATION")
        return manager.allNetworks.any { manager.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true }
    }

    /** Opens connections on the Wi-Fi network, or null when the phone is not on Wi-Fi. */
    private fun wifiOpener(): Opener? = wifiNetwork()?.let { network -> { url -> network.openConnection(url) } }

    /** The search's transport: short waits, and every request on the Wi-Fi network when there is one. */
    fun probeTransport(): Transport = UrlTransport(
        connectTimeoutMs = PROBE_CONNECT_MS, readTimeoutMs = PROBE_READ_MS, maxBytes = PROBE_MAX_BYTES,
        open = localFirst(::wifiOpener, everything = true),
    )

    /** The everyday transport: home addresses over Wi-Fi, anything else (the away address) over the default route. */
    fun transport(): Transport = UrlTransport(open = localFirst(::wifiOpener))

    override fun portOpen(host: String, port: Int, timeoutMs: Int): Boolean {
        val network = wifiNetwork() ?: return false
        return try {
            Socket().use { socket ->
                network.bindSocket(socket)
                socket.connect(InetSocketAddress(host, port), timeoutMs)
                true
            }
        } catch (e: IOException) {
            false   // closed, filtered or nobody there: the usual answer for most addresses of a home network
        }
    }

    override fun addressOf(host: String): String? = try {
        val all = wifiNetwork()?.getAllByName(host) ?: InetAddress.getAllByName(host)
        (all.firstOrNull { it is Inet4Address } ?: all.firstOrNull())?.hostAddress
    } catch (e: UnknownHostException) {
        null   // the name is not known on this network
    }

    override fun announcements(): Flow<Announced> = callbackFlow {
        val nsd = app.getSystemService(NsdManager::class.java)
        if (nsd == null) {
            close(ListenFailed())
            return@callbackFlow
        }
        val resolver: Resolver = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            WatchingResolver(nsd) { trySend(it) }
        } else {
            QueueingResolver(nsd) { trySend(it) }
        }
        val listener = object : NsdManager.DiscoveryListener {
            override fun onServiceFound(info: NsdServiceInfo) = resolver.resolve(info)
            override fun onServiceLost(info: NsdServiceInfo) = Unit
            override fun onDiscoveryStarted(type: String) = Unit
            override fun onDiscoveryStopped(type: String) = Unit
            override fun onStartDiscoveryFailed(type: String, code: Int) { close(ListenFailed()) }   // said on the page; the usual addresses are still tried
            override fun onStopDiscoveryFailed(type: String, code: Int) = Unit
        }
        val started = try {
            nsd.discoverServices(HA_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
            true
        } catch (e: IllegalArgumentException) {
            close(ListenFailed())   // the system refused the request: the search goes on without announcements, and says so
            false
        }
        awaitClose {
            resolver.stop()
            if (started) {
                try {
                    nsd.stopServiceDiscovery(listener)
                } catch (e: IllegalArgumentException) {
                    // The system had already dropped this listener (discovery failed to start): nothing to stop.
                }
            }
        }
    }

    private companion object {
        const val PROBE_CONNECT_MS = 1_500
        const val PROBE_READ_MS = 2_500
        const val PROBE_MAX_BYTES = 256 * 1024
    }
}

private fun textOf(info: NsdServiceInfo): Map<String, String> =
    info.attributes.orEmpty().mapNotNull { (key, value) -> value?.let { key to String(it, Charsets.UTF_8) } }.toMap()

private interface Resolver {
    fun resolve(info: NsdServiceInfo)
    fun stop()
}

/** Android 14 and newer: each service is watched with its own callback, and all are let go at the end. */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
private class WatchingResolver(private val nsd: NsdManager, private val emit: (Announced) -> Unit) : Resolver {
    private val callbacks = mutableListOf<NsdManager.ServiceInfoCallback>()

    @Synchronized
    override fun resolve(info: NsdServiceInfo) {
        val callback = object : NsdManager.ServiceInfoCallback {
            override fun onServiceUpdated(updated: NsdServiceInfo) {
                val addresses = updated.hostAddresses
                val host = (addresses.firstOrNull { it is Inet4Address } ?: addresses.firstOrNull())?.hostAddress
                emit(Announced(textOf(updated), host, updated.port))
            }
            override fun onServiceLost() = Unit
            override fun onServiceInfoCallbackRegistrationFailed(code: Int) = Unit   // this one service is skipped
            override fun onServiceInfoCallbackUnregistered() = Unit
        }
        try {
            nsd.registerServiceInfoCallback(info, Runnable::run, callback)
            callbacks += callback
        } catch (e: IllegalArgumentException) {
            // The system would not watch this service: it is skipped, the others and the usual addresses remain.
        }
    }

    @Synchronized
    override fun stop() {
        callbacks.forEach { callback ->
            try {
                nsd.unregisterServiceInfoCallback(callback)
            } catch (e: IllegalArgumentException) {
                // Already let go by the system.
            }
        }
        callbacks.clear()
    }
}

/** Android 10 to 13: the system resolves one service at a time, so the others wait their turn. */
private class QueueingResolver(private val nsd: NsdManager, private val emit: (Announced) -> Unit) : Resolver {
    private val waiting = ArrayDeque<NsdServiceInfo>()
    private val retried = mutableSetOf<String>()
    private var busy = false
    private var stopped = false

    @Synchronized
    override fun resolve(info: NsdServiceInfo) {
        if (stopped) return
        waiting += info
        next()
    }

    @Synchronized
    override fun stop() {
        stopped = true
        waiting.clear()
    }

    @Synchronized
    private fun again(info: NsdServiceInfo) {
        if (!stopped && retried.add(info.serviceName.orEmpty())) waiting += info
    }

    @Synchronized
    private fun done() {
        busy = false
        next()
    }

    @Synchronized
    private fun next() {
        if (busy || stopped) return
        val info = waiting.removeFirstOrNull() ?: return
        busy = true
        val listener = object : NsdManager.ResolveListener {
            override fun onResolveFailed(failed: NsdServiceInfo, code: Int) {
                // "Already active" means another resolve was still running somewhere on the phone: one more try, at the back.
                if (code == NsdManager.FAILURE_ALREADY_ACTIVE) again(info)
                done()
            }
            override fun onServiceResolved(resolved: NsdServiceInfo) {
                @Suppress("DEPRECATION")   // the only way to read the address before Android 14
                val host = resolved.host?.hostAddress
                emit(Announced(textOf(resolved), host, resolved.port))
                done()
            }
        }
        try {
            @Suppress("DEPRECATION")   // replaced by the watching call on Android 14, which WatchingResolver uses
            nsd.resolveService(info, listener)
        } catch (e: IllegalArgumentException) {
            done()   // the system refused this one: move on
        }
    }
}
