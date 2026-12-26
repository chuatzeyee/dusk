package com.chuatzeyee.dusk

import android.Manifest
import android.app.AlarmManager
import android.app.AppOpsManager
import android.app.NotificationManager
import android.bluetooth.BluetoothManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.provider.Settings as SystemSettings
import android.app.usage.UsageStatsManager
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Process
import android.provider.CalendarContract
import android.util.Log
import java.util.Calendar

/** What the home screen shows beside the clock. A null field means "not available": its line is left out. */
data class Status(
    val battery: Int? = null,
    val nextTitle: String? = null,
    val nextAt: Long? = null,
    val readingMinutes: Int? = null,
    val readerLabel: String? = null,
    val system: SystemInfo = SystemInfo(),
    val agenda: List<Event> = emptyList(),
    val screenMinutes: Int? = null,
)

/** One calendar entry for the agenda card. */
data class Event(val title: String, val begin: Long, val allDay: Boolean)

/** What the hidden status bar would have told the user, for the status line at the top of home. */
data class SystemInfo(
    val network: String? = null,
    val sound: String? = null,
    val dnd: Boolean = false,
    val alarmAt: Long? = null,
    val vpn: Boolean = false,
    val bluetooth: Boolean = false,
    val charging: Boolean = false,
)

/** One icon of the status row at the top right of home. [kind] names the icon; [label] is read out and shown beside the alarm. */
data class StatusIcon(val id: String, val kind: String, val label: String, val text: String = "")

/** The status icons, in the user's order. Quiet states (sound on, no alarm, VPN off) show nothing. */
fun statusIcons(info: SystemInfo, items: List<String>, time: (Long) -> String): List<StatusIcon> = items.mapNotNull { id ->
    when (id) {
        "network" -> when (info.network) {
            "Wi-Fi" -> StatusIcon(id, "wifi", "Wi-Fi")
            "Mobile" -> StatusIcon(id, "mobile", "Mobile data")
            "Ethernet" -> StatusIcon(id, "ethernet", "Ethernet")
            "Airplane mode" -> StatusIcon(id, "airplane", "Airplane mode")
            null -> null
            else -> StatusIcon(id, "offline", "Offline")
        }
        "sound" -> when (info.sound) {
            "Silent" -> StatusIcon(id, "silent", "Silent")
            "Vibrate" -> StatusIcon(id, "vibrate", "Vibrate")
            else -> null
        }
        "dnd" -> StatusIcon(id, "dnd", "Do not disturb").takeIf { info.dnd }
        "alarm" -> info.alarmAt?.let { StatusIcon(id, "alarm", "Alarm ${time(it)}", time(it)) }
        "vpn" -> StatusIcon(id, "vpn", "VPN").takeIf { info.vpn }
        "bluetooth" -> StatusIcon(id, "bluetooth", "Bluetooth").takeIf { info.bluetooth }
        else -> null
    }
}

val READERA = listOf("org.readera", "org.readera.premium")

class StatusReader(private val context: Context) {

    fun read(settings: Settings, apps: List<AppEntry>, now: Long = System.currentTimeMillis()): Status {
        val wantsCalendar = "calendar" in settings.homeLines || "next" in settings.footer
        val agenda = if (wantsCalendar) agenda(now) else emptyList()
        val event = agenda.firstOrNull { !it.allDay && it.begin >= now }?.let { it.title to it.begin }
        val reader = if ("reading" in settings.homeLines) readerApp(settings, apps) else null
        return Status(
            battery = battery(),
            nextTitle = event?.first,
            nextAt = event?.second,
            readingMinutes = reader?.let { minutesToday(it.pkg, now) },
            readerLabel = reader?.let { settings.renames[it.key] ?: it.label },
            system = system(now),
            agenda = agenda,
            screenMinutes = if ("screen" in settings.footer) minutesToday(null, now) else null,
        )
    }

    /** Each reading is guarded on its own: one refusing service must not blank the whole line. */
    private fun system(now: Long): SystemInfo {
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        val caps = runCatching { connectivity.getNetworkCapabilities(connectivity.activeNetwork) }.getOrNull()
        val airplane = SystemSettings.Global.getInt(context.contentResolver, SystemSettings.Global.AIRPLANE_MODE_ON, 0) != 0
        val network = when {
            caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true -> "Wi-Fi"
            caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true -> "Mobile"
            caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true -> "Ethernet"
            airplane -> "Airplane mode"
            else -> "Offline"
        }
        val sound = when (context.getSystemService(AudioManager::class.java).ringerMode) {
            AudioManager.RINGER_MODE_SILENT -> "Silent"
            AudioManager.RINGER_MODE_VIBRATE -> "Vibrate"
            else -> null
        }
        val filter = context.getSystemService(NotificationManager::class.java).currentInterruptionFilter
        val alarm = context.getSystemService(AlarmManager::class.java).nextAlarmClock?.triggerTime
        return SystemInfo(
            network = network,
            sound = sound,
            dnd = filter != NotificationManager.INTERRUPTION_FILTER_ALL && filter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN,
            alarmAt = alarm?.takeIf { it - now in 0..24 * 3_600_000L },
            vpn = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true,
            bluetooth = runCatching { context.getSystemService(BluetoothManager::class.java).adapter?.isEnabled == true }.getOrDefault(false),
            charging = context.getSystemService(BatteryManager::class.java)?.isCharging == true,
        )
    }

    private fun readerApp(settings: Settings, apps: List<AppEntry>): AppEntry? =
        if (settings.readerPkg.isNotEmpty()) apps.firstOrNull { it.pkg == settings.readerPkg }
        else apps.firstOrNull { it.pkg in READERA }

    private fun battery(): Int? =
        context.getSystemService(BatteryManager::class.java)
            ?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 }

    fun hasUsageAccess(): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java)
        return ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName) ==
            AppOpsManager.MODE_ALLOWED
    }

    fun hasCalendarAccess(): Boolean =
        context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    /** Minutes in the foreground today for [pkg], or for every app but this one when [pkg] is null. */
    private fun minutesToday(pkg: String?, now: Long): Int? {
        if (!hasUsageAccess()) return null
        val midnight = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        return runCatching {
            val stats = context.getSystemService(UsageStatsManager::class.java)
                .queryUsageStats(UsageStatsManager.INTERVAL_DAILY, midnight, now)
            // The system's daily buckets do not start exactly at local midnight, so keep only today's.
            (stats.filter { (if (pkg != null) it.packageName == pkg else it.packageName != context.packageName) && it.lastTimeUsed >= midnight }
                .sumOf { it.totalTimeInForeground } / 60_000).toInt()
        }.onFailure { Log.w("Dusk", "usage stats failed", it) }.getOrNull()
    }

    /** What is on the calendar from now to the end of tomorrow, soonest first, at most eight. */
    private fun agenda(now: Long): List<Event> {
        if (!hasCalendarAccess()) return emptyList()
        val end = Calendar.getInstance().apply {
            timeInMillis = now
            add(Calendar.DAY_OF_YEAR, 2); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also { ContentUris.appendId(it, now); ContentUris.appendId(it, end) }.build()
        return runCatching {
            context.contentResolver.query(
                uri, arrayOf(CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.ALL_DAY),
                null, null, "${CalendarContract.Instances.BEGIN} ASC",
            )?.use { c ->
                buildList {
                    while (c.moveToNext() && size < 8) add(Event(c.getString(0)?.takeIf { it.isNotBlank() } ?: "Event", c.getLong(1), c.getInt(2) != 0))
                }
            }.orEmpty()
        }.onFailure { Log.w("Dusk", "calendar query failed", it) }.getOrDefault(emptyList())
    }
}
