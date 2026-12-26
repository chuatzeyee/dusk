package com.chuatzeyee.deck

import android.app.Activity
import android.app.Application
import android.os.Bundle
import com.chuatzeyee.deck.watch.DeckEngine
import com.chuatzeyee.deck.watch.DeckRuntime
import com.chuatzeyee.deck.watch.WatchService

/**
 * Deck's [Application]: owns the app-scoped [DeckRuntime] (ruling R24) and reports whether
 * `MainActivity` is resumed to it, so [DeckRuntime] can pick the right poll interval and know when
 * no activity needs the live connection any more. The runtime itself, and starting/stopping
 * [WatchService] to match the "Watch in background" toggle, live in [DeckEngine] - a single place
 * doing that, so the service comes back on its own after a process restart with the toggle
 * already on, not only right after the user flips it.
 *
 * No boot receiver in v1 (fix round 1): [WatchService] only ever (re)starts from an app process
 * start - a cold launch, or the OS reviving this `Application` to satisfy `WatchService`'s own
 * `START_STICKY` - never from `BOOT_COMPLETED`. If the toggle is on but the phone reboots without
 * Deck being opened, watching only resumes the next time the user opens the app.
 */
class DeckApp : Application() {

    lateinit var runtime: DeckRuntime
        private set

    override fun onCreate() {
        super.onCreate()
        DeckEngine.alertActivity = MainActivity::class.java
        runtime = DeckEngine.runtime(this)
        registerActivityLifecycleCallbacks(VisibilityTracker(runtime))
    }
}

/** Counts resumed/paused `MainActivity` instances (there's only ever one) and forwards whether
 * any is currently resumed to [runtime] - the "no `lifecycle-process` dependency" fallback the
 * ruling calls for. */
private class VisibilityTracker(private val runtime: DeckRuntime) : Application.ActivityLifecycleCallbacks {
    private var resumedCount = 0

    override fun onActivityResumed(activity: Activity) {
        resumedCount++
        runtime.setVisible(resumedCount > 0)
    }

    override fun onActivityPaused(activity: Activity) {
        resumedCount = (resumedCount - 1).coerceAtLeast(0)
        runtime.setVisible(resumedCount > 0)
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}
