package com.chuatzeyee.dusk

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import android.util.Log
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** [key] is `package/activity#userSerial`: unique even when the work profile has the same app. */
data class AppEntry(val key: String, val label: String, val pkg: String, val work: Boolean)

class AppRepository(private val context: Context, private val scope: CoroutineScope) {
    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private val users = context.getSystemService(UserManager::class.java)
    private val _apps = MutableStateFlow<List<AppEntry>>(emptyList())
    val apps: StateFlow<List<AppEntry>> = _apps
    /** True once the first listing has finished, so an empty list can be told from "not loaded yet". */
    val loaded = MutableStateFlow(false)

    private val callback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String?, user: UserHandle?) = reload()
        override fun onPackageAdded(packageName: String?, user: UserHandle?) = reload()
        override fun onPackageChanged(packageName: String?, user: UserHandle?) = reload()
        override fun onPackagesAvailable(names: Array<out String>?, user: UserHandle?, replacing: Boolean) = reload()
        override fun onPackagesUnavailable(names: Array<out String>?, user: UserHandle?, replacing: Boolean) = reload()
    }

    fun start() {
        launcherApps.registerCallback(callback, Handler(Looper.getMainLooper()))
        reload()
    }

    fun stop() = launcherApps.unregisterCallback(callback)

    fun reload() {
        scope.launch(Dispatchers.Default) {
            val me = Process.myUserHandle()
            _apps.value = launcherApps.profiles.flatMap { user ->
                // A profile that is locked or switched off throws here; its apps are simply not listed.
                runCatching { launcherApps.getActivityList(null, user) }
                    .onFailure { Log.w(TAG, "could not list apps for $user", it) }
                    .getOrDefault(emptyList())
                    .map {
                        val serial = users.getSerialNumberForUser(user)
                        AppEntry("${it.componentName.flattenToString()}#$serial", it.label.toString(), it.componentName.packageName, user != me)
                    }
            }.filter { it.pkg != context.packageName }.sortedBy { it.label.lowercase() }
            loaded.value = true
        }
    }

    private fun resolve(key: String): Pair<ComponentName, UserHandle>? {
        val component = ComponentName.unflattenFromString(key.substringBeforeLast('#')) ?: return null
        val serial = key.substringAfterLast('#').toLongOrNull() ?: return null
        val user = users.getUserForSerialNumber(serial) ?: return null
        return component to user
    }

    /** False when the app is gone or refuses to start; the caller tells the user. */
    fun launch(key: String): Boolean {
        val (component, user) = resolve(key) ?: return false
        return runCatching { launcherApps.startMainActivity(component, user, null, null) }
            .onFailure { Log.w(TAG, "could not launch $key", it) }.isSuccess
    }

    fun info(key: String): Boolean {
        val (component, user) = resolve(key) ?: return false
        return runCatching { launcherApps.startAppDetailsActivity(component, user, null, null) }.isSuccess
    }

    fun uninstall(key: String): Boolean {
        val (component, user) = resolve(key) ?: return false
        val intent = Intent(Intent.ACTION_DELETE, Uri.fromParts("package", component.packageName, null))
            .putExtra(Intent.EXTRA_USER, user).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(intent) }.isSuccess
    }

    fun icon(key: String): Drawable? {
        val (component, user) = resolve(key) ?: return null
        return runCatching {
            launcherApps.getActivityList(component.packageName, user)
                .firstOrNull { it.componentName == component }?.getBadgedIcon(0)
        }.getOrNull()
    }

    private companion object { const val TAG = "Dusk" }
}

/** Renders an app icon to a small bitmap for the optional icons in the app list. */
fun Drawable.toImage(sizePx: Int): androidx.compose.ui.graphics.ImageBitmap {
    val bitmap = android.graphics.Bitmap.createBitmap(sizePx, sizePx, android.graphics.Bitmap.Config.ARGB_8888)
    setBounds(0, 0, sizePx, sizePx)
    draw(android.graphics.Canvas(bitmap))
    return bitmap.asImageBitmap()
}
