package com.chuatzeyee.deck.watch

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.os.PowerManager
import android.util.Log
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * The one process-wide [DeckRuntime], reachable from any [Context] rather than only through
 * `DeckApp` - so the engine also works inside a host app that has its own `Application` class (the
 * Dusk launcher embeds these sources as a library). The first [runtime] call creates the runtime
 * and wires the two process-level jobs that used to live in `DeckApp`: starting/stopping
 * [WatchService] to match the "Watch in background" toggle, and kicking the live link whenever a
 * network becomes available. Reporting visibility ([DeckRuntime.setVisible]) stays the host's job:
 * `DeckApp` does it from activity-lifecycle callbacks, an embedding host from wherever its own
 * sessions screen is shown.
 */
object DeckEngine {
    private var instance: DeckRuntime? = null

    /**
     * The activity an alert notification's tap opens (it receives [EXTRA_HOST_ID]/[EXTRA_SESSION]).
     * `DeckApp` sets its own `MainActivity`; left `null`, the host package's launch activity is used.
     */
    @Volatile
    var alertActivity: Class<out Activity>? = null

    fun runtime(context: Context): DeckRuntime = synchronized(this) {
        instance ?: DeckRuntime(context).also { created ->
            instance = created
            start(context.applicationContext, created)
        }
    }

    /** The explicit intent an alert's tap should fire, or `null` if this package has no activity
     * to open (then the alert is posted without a tap action rather than not at all). */
    fun alertIntent(context: Context): Intent? {
        alertActivity?.let { return Intent(context, it) }
        val component = context.packageManager.getLaunchIntentForPackage(context.packageName)?.component ?: return null
        return Intent().setComponent(component)
    }

    private fun start(appContext: Context, runtime: DeckRuntime) {
        registerNetworkKick(appContext, runtime)
        runtime.scope.launch {
            combine(runtime.watchPrefs.enabled, runtime.repo.hosts, runtime.visible) { enabled, hosts, visible ->
                (enabled && hosts.isNotEmpty()) to visible
            }.distinctUntilChanged().collect { (shouldRun, visible) -> toggleWatchService(appContext, shouldRun, visible) }
        }
    }

    /**
     * Starts/stops [WatchService] to match the toggle. Android 12+ (API 31) forbids starting a
     * foreground service from the background unless the app is visible or already holds the
     * battery-optimization exemption: calling `startForegroundService` otherwise throws
     * `ForegroundServiceStartNotAllowedException` (a subtype of [IllegalStateException]) straight
     * out of the collector coroutine, which has no handler and would crash the process - possibly
     * in a loop, since the toggle staying on means this runs again on the next process start
     * (critical fix, fix round 1). So: skip the start outright when neither holds - the combine in
     * [start] re-fires this with `visible = true` the moment the host next reports itself visible,
     * which starts it then - and keep the `try`/`catch` anyway as a second line of defense (e.g.
     * the exemption check here racing the user revoking it a moment later).
     */
    private fun toggleWatchService(context: Context, shouldRun: Boolean, visible: Boolean) {
        val intent = Intent(context, WatchService::class.java)
        if (!shouldRun) {
            context.stopService(intent)
            return
        }
        if (!visible && !hasBatteryExemption(context)) return
        try {
            context.startForegroundService(intent)
        } catch (e: IllegalStateException) {
            Log.w("Deck", "Could not start WatchService", e)
        }
    }

    /** Wi-Fi -> mobile, or the network coming back after the phone slept: the live link retries
     * at once instead of waiting out its backoff (B3). Also fires once for the current network
     * right after registering, which is a harmless extra kick. */
    private fun registerNetworkKick(context: Context, runtime: DeckRuntime) {
        val connectivity = context.getSystemService(ConnectivityManager::class.java) ?: return
        try {
            connectivity.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) = runtime.kick()
            })
        } catch (e: RuntimeException) {
            Log.w("Deck", "Could not watch network changes", e)
        }
    }

    private fun hasBatteryExemption(context: Context): Boolean {
        val powerManager = context.getSystemService(PowerManager::class.java)
        return powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true
    }
}
