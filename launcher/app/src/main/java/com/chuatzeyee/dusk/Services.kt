package com.chuatzeyee.dusk

import android.accessibilityservice.AccessibilityService
import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.accessibility.AccessibilityEvent
import kotlinx.coroutines.flow.MutableStateFlow

/** What a music or podcast app is playing right now. */
/** [positionMs] was true at [atMs] (on the uptime clock) and moves at [speed]; [durationMs] is 0 when the app does not say. */
data class Playing(
    val title: String, val artist: String, val playing: Boolean, val pkg: String = "",
    val positionMs: Long = 0, val durationMs: Long = 0, val atMs: Long = 0, val speed: Float = 1f,
) {
    /** How far through the track it is at [nowMs], 0 to 1, or null when the length is unknown. */
    fun progress(nowMs: Long): Float? =
        if (durationMs <= 0) null else ((positionMs + (nowMs - atMs) * speed) / durationMs).coerceIn(0f, 1f)
}

/**
 * Follows whichever app is playing, for the music controls on home. It rides on notification
 * access (the only way Android lets an app see other apps' playback), so it is fed by
 * [NotificationCounter] and is null whenever that access is off.
 */
object Media {
    val now = MutableStateFlow<Playing?>(null)
    private var controller: MediaController? = null
    private val callback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = publish()
        override fun onMetadataChanged(metadata: MediaMetadata?) = publish()
        override fun onSessionDestroyed() = follow(null)
    }

    /** Picks the session that is playing, else one that is paused, and listens to it. */
    fun attach(sessions: List<MediaController>?) {
        fun state(c: MediaController) = c.playbackState?.state
        follow(sessions?.firstOrNull { state(it) == PlaybackState.STATE_PLAYING } ?: sessions?.firstOrNull { state(it) == PlaybackState.STATE_PAUSED })
    }

    private fun follow(next: MediaController?) {
        if (next?.sessionToken != controller?.sessionToken || next == null) {
            runCatching { controller?.unregisterCallback(callback) }
            controller = next
            runCatching { next?.registerCallback(callback, Handler(Looper.getMainLooper())) }
        }
        publish()
    }

    private fun publish() {
        val c = controller
        val state = c?.playbackState?.state
        val live = state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_PAUSED || state == PlaybackState.STATE_BUFFERING
        val data = c?.metadata
        val title = data?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: data?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
        // Shown only while something is actually playing: a paused session keeps being followed, silently.
        val playing = live && state != PlaybackState.STATE_PAUSED
        now.value = if (c == null || !playing || title.isNullOrBlank()) null
        else Playing(
            title, data?.getString(MediaMetadata.METADATA_KEY_ARTIST).orEmpty(), true, c.packageName.orEmpty(),
            positionMs = c.playbackState?.position ?: 0, durationMs = data?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0,
            atMs = c.playbackState?.lastPositionUpdateTime ?: 0, speed = c.playbackState?.playbackSpeed ?: 1f,
        )
    }

    /** Opens the app that is playing: its own "now playing" page when it offers one, else the app itself. False if neither worked. */
    fun open(context: Context): Boolean {
        val c = controller ?: return false
        if (runCatching { c.sessionActivity?.send() }.getOrNull() != null) return true
        val launch = context.packageManager.getLaunchIntentForPackage(c.packageName ?: return false) ?: return false
        return runCatching { context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    }

    /** "toggle", "next" or "previous". A session that has gone away simply does nothing. */
    fun send(action: String) {
        val controls = controller?.transportControls ?: return
        runCatching {
            when (action) {
                "next" -> controls.skipToNext()
                "previous" -> controls.skipToPrevious()
                else -> if (controller?.playbackState?.state == PlaybackState.STATE_PLAYING) controls.pause() else controls.play()
            }
        }.onFailure { Log.w("Dusk", "media control failed", it) }
    }
}

/** Counts notifications the user could swipe away, and feeds [Media]. Null while notification access is off. */
class NotificationCounter : NotificationListenerService() {
    private val sessionsChanged = MediaSessionManager.OnActiveSessionsChangedListener { Media.attach(it) }

    override fun onListenerConnected() {
        recount()
        runCatching {
            val manager = getSystemService(MediaSessionManager::class.java)
            val me = ComponentName(this, NotificationCounter::class.java)
            manager.addOnActiveSessionsChangedListener(sessionsChanged, me)
            Media.attach(manager.getActiveSessions(me))
        }.onFailure { Log.w("Dusk", "could not watch playback", it) }
    }

    override fun onListenerDisconnected() {
        count.value = null
        runCatching { getSystemService(MediaSessionManager::class.java).removeOnActiveSessionsChangedListener(sessionsChanged) }
        Media.attach(null)
    }
    override fun onNotificationPosted(sbn: StatusBarNotification?) = recount()
    override fun onNotificationRemoved(sbn: StatusBarNotification?) = recount()

    private fun recount() {
        // activeNotifications throws if the system unbinds us mid-call; keep the last value then.
        runCatching {
            count.value = activeNotifications.count {
                it.isClearable && it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0
            }
        }
    }

    companion object { val count = MutableStateFlow<Int?>(null) }
}

/** Exists only so a home screen gesture can lock the screen or open the shade. Reads nothing. */
class LockService : AccessibilityService() {
    override fun onServiceConnected() { instance = this }
    override fun onDestroy() { instance = null; super.onDestroy() }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    companion object {
        var instance: LockService? = null
            private set
    }
}
