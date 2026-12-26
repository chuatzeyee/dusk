package com.chuatzeyee.dusk.deck

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/** The two ways to ask for what "Watch in background" needs. */
internal class WatchAsk(
    /** Asks to post notifications, if that is not allowed yet. */
    val notifications: () -> Unit,
    /** Opens the system's "let this app run in the background" question, if it is not exempt yet. */
    val battery: () -> Unit,
)

private fun needsNotificationPermission(context: Context): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED

/**
 * Permissions are asked for from inside the screen, so the host activity has nothing to wire up.
 * Declining either one leaves watching on while the launcher is in front and the rest working.
 */
@Composable
internal fun rememberWatchAsk(): WatchAsk {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) Log.i("Deck", "Notifications declined: alerts will not show")
    }
    return remember(context, launcher) {
        WatchAsk(
            notifications = { if (needsNotificationPermission(context)) launcher.launch(Manifest.permission.POST_NOTIFICATIONS) },
            battery = {
                val power = context.getSystemService(PowerManager::class.java)
                if (power?.isIgnoringBatteryOptimizations(context.packageName) == false) {
                    // Some phones refuse this page outright. Watching then stops when the system says so.
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }.onFailure { Log.w("Deck", "Could not open the battery exemption page", it) }
                }
            },
        )
    }
}
