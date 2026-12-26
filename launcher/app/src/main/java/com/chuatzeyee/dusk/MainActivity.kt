package com.chuatzeyee.dusk

import com.chuatzeyee.dusk.kit.*

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.app.SearchManager
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.app.role.RoleManager
import android.media.AudioManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.imePadding
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.abs
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import com.chuatzeyee.dusk.ui.ARRIVE
import com.chuatzeyee.dusk.ui.LEAVE
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color as ComposeColor
import com.chuatzeyee.dusk.ui.NewsScreen
import com.chuatzeyee.dusk.ui.SceneBackdrop
import com.chuatzeyee.dusk.ui.Walkthrough
import com.chuatzeyee.dusk.ui.screenInsets
import android.os.Bundle
import android.os.PowerManager
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.Settings as SystemSettings
import android.util.Log
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.chuatzeyee.dusk.ui.AppActions
import com.chuatzeyee.dusk.ui.AppsScreen
import com.chuatzeyee.dusk.ui.Hit
import com.chuatzeyee.dusk.ui.HomeActions
import com.chuatzeyee.dusk.ui.HomeScreen
import com.chuatzeyee.dusk.ui.HomeState
import com.chuatzeyee.dusk.ui.SearchScreen
import com.chuatzeyee.dusk.ui.SettingsHost
import com.chuatzeyee.dusk.ui.SettingsScreen
import com.chuatzeyee.dusk.ui.nameOf
import com.chuatzeyee.dusk.ui.visible
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class Screen { Home, Search, Apps, Settings, Sessions, House, News, Walkthrough }

private const val TAG = "Dusk"
private const val MAX_BACKUP_BYTES = 1_000_000

/**
 * On a side screen, a swipe back the way it came returns to the home screen, like turning a page
 * back. It only sees swipes the screen itself did not use.
 */
private fun Modifier.swipeHome(push: Int, home: () -> Unit): Modifier = pointerInput(push) {
    var x = 0f
    var y = 0f
    detectDragGestures(onDragStart = { x = 0f; y = 0f }, onDragEnd = { if (abs(x) > 2 * abs(y) && x * push > 140f) home() }) { _, drag -> x += drag.x; y += drag.y }
}

private fun accentOf(name: String, p: Palette) = when (name) {
    "sage" -> if (p.dark) ComposeColor(0xFF93BFA4) else ComposeColor(0xFF2F6B57)
    "coral" -> if (p.dark) ComposeColor(0xFFE8836B) else ComposeColor(0xFFC0453B)
    "ivory" -> p.ink
    else -> p.accent
}

/** Settings pages search can open. */
private val SETTINGS_PAGES = listOf(
    "Wi-Fi" to SystemSettings.ACTION_WIFI_SETTINGS, "Bluetooth" to SystemSettings.ACTION_BLUETOOTH_SETTINGS,
    "Display" to SystemSettings.ACTION_DISPLAY_SETTINGS, "Sound" to SystemSettings.ACTION_SOUND_SETTINGS,
    "Battery saver" to SystemSettings.ACTION_BATTERY_SAVER_SETTINGS, "Apps" to SystemSettings.ACTION_APPLICATION_SETTINGS,
    "Storage" to SystemSettings.ACTION_INTERNAL_STORAGE_SETTINGS, "Developer options" to SystemSettings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS,
    "Date and time" to SystemSettings.ACTION_DATE_SETTINGS, "Language" to SystemSettings.ACTION_LOCALE_SETTINGS,
    "Accessibility" to SystemSettings.ACTION_ACCESSIBILITY_SETTINGS, "Security" to SystemSettings.ACTION_SECURITY_SETTINGS,
    "Location" to SystemSettings.ACTION_LOCATION_SOURCE_SETTINGS, "Airplane mode" to SystemSettings.ACTION_AIRPLANE_MODE_SETTINGS,
    "Mobile network" to SystemSettings.ACTION_DATA_ROAMING_SETTINGS, "Notifications" to SystemSettings.ACTION_ALL_APPS_NOTIFICATION_SETTINGS,
    "System settings" to SystemSettings.ACTION_SETTINGS,
)

class MainActivity : ComponentActivity() {
    private lateinit var store: SettingsStore
    private lateinit var repo: AppRepository
    private lateinit var reader: StatusReader

    private var screen by mutableStateOf(Screen.Home)
    private var searchFirst by mutableStateOf("")
    private var searchSession by mutableStateOf(0)
    private var resumed by mutableStateOf(false)
    private var settingsStart by mutableStateOf("main")
    private var homeApp by mutableStateOf(false)
    /** Which way the side screens push: +1 came in from the right (a swipe left), -1 from the left. */
    private var push = 1
    private lateinit var news: News
    private lateinit var weather: Weather
    private val glance = Glance()
    private var torchOn by mutableStateOf(false)
    private val torchWatch = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) { torchOn = enabled }
    }
    private val status = MutableStateFlow(Status())

    /** The latest settings, for key handling and actions that run outside composition. */
    private var current = Settings()
    private var router = KeyRouter(emptyMap())

    private val askPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { refreshStatus() }
    private val exportTo = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> if (uri != null) export(uri) }
    private val askHomeRole = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        homeApp = isHomeApp()
        // Some phones show no dialog for this role: fall back to the system's own Default home app page.
        if (!homeApp) start(Intent(SystemSettings.ACTION_HOME_SETTINGS))
    }
    private val importFrom = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) import(uri) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = SettingsStore(applicationContext)
        repo = AppRepository(applicationContext, lifecycleScope)
        reader = StatusReader(applicationContext)
        news = News(applicationContext)
        weather = Weather(applicationContext)
        repo.start()
        runCatching { getSystemService(CameraManager::class.java).registerTorchCallback(torchWatch, null) }
        lifecycleScope.launch {
            store.flow.collect {
                if (it.shortcuts != current.shortcuts) router = KeyRouter(it.shortcuts.mapKeys { e -> e.key[0] })
                current = it
            }
        }
        if (opensSessions(intent)) screen = Screen.Sessions
        setContent { Content() }
    }

    override fun onDestroy() {
        repo.stop()
        runCatching { getSystemService(CameraManager::class.java).unregisterTorchCallback(torchWatch) }
        super.onDestroy()
    }
    override fun onResume() { super.onResume(); resumed = true; homeApp = isHomeApp(); applyBars(); refreshStatus() }
    override fun onWindowFocusChanged(hasFocus: Boolean) { super.onWindowFocusChanged(hasFocus); if (hasFocus) applyBars() }
    override fun onPause() { resumed = false; super.onPause() }

    /** The home button while already home: back to the home screen from wherever we were. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        screen = if (opensSessions(intent)) Screen.Sessions else Screen.Home
    }

    // ---- keys: reached only when no text field has taken the key, that is on Home and All apps ----

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val c = event.unicodeChar.toChar()
        if (!c.isLetterOrDigit() || event.isCtrlPressed) return super.onKeyDown(keyCode, event)
        when (screen) {
            Screen.Home -> act(router.down(c, event.repeatCount, event.isLongPress || event.repeatCount >= 1))
            Screen.Apps -> if (event.repeatCount == 0) openSearch(c)   // typing in All apps is the same search
            else -> return super.onKeyDown(keyCode, event)
        }
        return true
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        val c = event.unicodeChar.toChar()
        if (!c.isLetterOrDigit()) return super.onKeyUp(keyCode, event)
        // Always tell the router, so a key released after the screen changed does not stay "held".
        val action = router.up(c)
        if (screen != Screen.Home) return super.onKeyUp(keyCode, event)
        act(action)
        return true
    }

    private fun act(action: KeyAction) = when (action) {
        is KeyAction.Type -> openSearch(action.char)
        is KeyAction.Launch -> open(action.key)
        KeyAction.None -> Unit
    }

    private fun openSearch(c: Char) { searchFirst = c.toString(); searchSession++; screen = Screen.Search }

    // ---- actions ----

    private fun update(change: (Settings) -> Settings) { lifecycleScope.launch { store.update(change) } }
    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

    private fun open(key: String) {
        if (repo.launch(key)) screen = Screen.Home else toast("That app could not be opened")
    }

    private fun start(intent: Intent, failure: String = "Nothing on this phone can open that"): Boolean =
        runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { Log.w(TAG, "could not start $intent", it); toast(failure) }.isSuccess

    private fun gesture(name: String) {
        // A sideways swipe carries the next screen in from the side the finger came from.
        if (name == "swipeLeft") push = 1 else if (name == "swipeRight") push = -1
        go(current.gestures[name] ?: "none", swiped = name == "swipeLeft" || name == "swipeRight")
    }

    /** Opens a screen or runs an action by its settings name. */
    private fun go(action: String, swiped: Boolean = false) {
        action.removePrefix("timer:").toIntOrNull()?.takeIf { action.startsWith("timer:") }?.let { startTimer(it); return }
        // Opened some other way, the side screens keep their usual sides: sessions on the right, home on the left.
        if (!swiped) push = if (action == "house") -1 else 1
        when (action) {
            "apps" -> screen = Screen.Apps
            "sessions" -> screen = Screen.Sessions
            "house" -> screen = Screen.House
            "news" -> screen = Screen.News
            "settings" -> { settingsStart = "main"; screen = Screen.Settings }
            "scene" -> update { it.copy(sceneOn = !it.sceneOn) }
            "torch" -> toggleTorch()
            "timers" -> start(Intent(AlarmClock.ACTION_SHOW_TIMERS))
            "timer:stop" -> update { it.copy(timerEndsAt = 0) }
            "notifications" -> openShade(quick = false)
            "quick" -> openShade(quick = true)
            "lock" -> if (LockService.instance?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN) != true) {
                settingsStart = "help:lock"; screen = Screen.Settings
            }
        }
    }

    /**
     * Starts a timer. The phone's own clock app does the ringing (it is built for that and survives
     * anything); the launcher only remembers when it ends, to count it down on home.
     */
    private fun startTimer(minutes: Int) {
        val handed = start(
            Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, minutes * 60)
                .putExtra(AlarmClock.EXTRA_SKIP_UI, true).putExtra(AlarmClock.EXTRA_MESSAGE, "Timer"),
            "This phone has no clock app that takes timers",
        )
        if (handed) update { it.copy(timerEndsAt = System.currentTimeMillis() + minutes * 60_000L) }
    }

    private fun setAlarm(hour: Int, minute: Int) {
        start(Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, hour).putExtra(AlarmClock.EXTRA_MINUTES, minute))
    }

    /** The torch is the back camera's flash; switching it needs no permission. */
    private fun toggleTorch() {
        runCatching {
            val cameras = getSystemService(CameraManager::class.java)
            val id = cameras.cameraIdList.firstOrNull { cameras.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
                ?: error("no flash")
            cameras.setTorchMode(id, !torchOn)
        }.onFailure { Log.w(TAG, "torch failed", it); toast("The torch could not be switched") }
    }

    /** Tapping a line under the clock opens what it is about. */
    private fun openLine(id: String) {
        when (id) {
            "deckie" -> screen = Screen.Sessions
            "house" -> screen = Screen.House
            "calendar" -> openCalendar()
            "reading" -> repo.apps.value.firstOrNull { if (current.readerPkg.isNotEmpty()) it.pkg == current.readerPkg else it.pkg in READERA }?.let { open(it.key) }
        }
    }

    /** A status icon was tapped: open the system's own switch for it. Android does not let a launcher flip most of these itself. */
    private fun openStatus(id: String) {
        when (id) {
            "network" -> start(Intent(SystemSettings.Panel.ACTION_INTERNET_CONNECTIVITY))
            "sound" -> {
                // Back to ringing is allowed from vibrate; from silent Android may refuse, so fall back to its sound page.
                val audio = getSystemService(AudioManager::class.java)
                if (runCatching { audio.ringerMode = AudioManager.RINGER_MODE_NORMAL }.isFailure) start(Intent(SystemSettings.ACTION_SOUND_SETTINGS))
                refreshStatus()
            }
            "dnd" -> start(Intent("android.settings.ZEN_MODE_SETTINGS"))
            "alarm" -> start(Intent(AlarmClock.ACTION_SHOW_ALARMS))
            "vpn" -> start(Intent(SystemSettings.ACTION_VPN_SETTINGS))
            "bluetooth" -> start(Intent(SystemSettings.ACTION_BLUETOOTH_SETTINGS))
        }
    }

    private fun openCalendar() {
        val uri = CalendarContract.CONTENT_URI.buildUpon().appendPath("time")
        start(Intent(Intent.ACTION_VIEW, ContentUris.appendId(uri, System.currentTimeMillis()).build()))
    }

    // ---- system ----

    private fun isHomeApp(): Boolean =
        runCatching { getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_HOME) }.getOrDefault(false)

    private fun makeHomeApp() {
        val roles = getSystemService(RoleManager::class.java)
        if (roles.isRoleAvailable(RoleManager.ROLE_HOME) && !roles.isRoleHeld(RoleManager.ROLE_HOME)) {
            runCatching { askHomeRole.launch(roles.createRequestRoleIntent(RoleManager.ROLE_HOME)) }
                .onFailure { start(Intent(SystemSettings.ACTION_HOME_SETTINGS)) }
        } else start(Intent(SystemSettings.ACTION_HOME_SETTINGS))
    }

    /** Hides or shows the status bar as the setting says. The system brings it back at times, so this runs on every focus. */
    @Suppress("DEPRECATION")
    private fun applyBars() {
        val hide = current.hideStatusBar
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.insetsController?.let {
                it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                if (hide) it.hide(WindowInsets.Type.statusBars()) else it.show(WindowInsets.Type.statusBars())
            }
        } else {
            window.decorView.systemUiVisibility = if (hide) View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY else 0
        }
    }

    private fun granted(kind: String): Boolean = when (kind) {
        "lock" -> LockService.instance != null
        "unread" -> NotificationCounter.count.value != null
        "reading" -> reader.hasUsageAccess()
        else -> false
    }

    private fun openAccessPage(kind: String) {
        start(Intent(when (kind) {
            "lock" -> SystemSettings.ACTION_ACCESSIBILITY_SETTINGS
            "unread" -> SystemSettings.ACTION_NOTIFICATION_LISTENER_SETTINGS
            else -> SystemSettings.ACTION_USAGE_ACCESS_SETTINGS
        }))
    }

    /**
     * Pulls down the phone's own shade: notifications, or the quick settings (Wi-Fi, data, torch).
     * The status bar is brought back first, because some phones will not open the shade while it
     * is hidden; it hides again when the shade closes and this window regains focus.
     */
    private fun openShade(quick: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) window.insetsController?.show(WindowInsets.Type.statusBars())
        val action = if (quick) AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS else AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
        if (LockService.instance?.performGlobalAction(action) == true) return
        // No public API opens the shade without the accessibility service; this hidden call
        // is what launchers have always used. If a phone blocks it, the status bar is now showing, so
        // the user can pull down from the top edge as usual.
        runCatching {
            val service = getSystemService("statusbar")
            Class.forName("android.app.StatusBarManager").getMethod(if (quick) "expandSettingsPanel" else "expandNotificationsPanel").invoke(service)
        }.onFailure {
            Log.w(TAG, "could not open the shade", it)
            toast("Pull down from the top edge of the screen")
        }
    }

    private fun want(permission: String) {
        if (checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) askPermission.launch(permission)
    }

    private fun webSearch(query: String) {
        val search = Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, query).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { startActivity(search) }.isFailure) {
            start(Intent(Intent.ACTION_VIEW, Uri.parse("https://duckduckgo.com/?q=" + Uri.encode(query))))
        }
        screen = Screen.Home
    }

    private fun refreshStatus() {
        lifecycleScope.launch { status.value = withContext(Dispatchers.IO) { reader.read(current, repo.apps.value) } }
    }

    // ---- backup ----

    private fun export(uri: Uri) {
        lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { contentResolver.openOutputStream(uri)!!.use { it.write(current.toJson().toByteArray()) } }
                    .onFailure { Log.w(TAG, "export failed", it) }.isSuccess
            }
            toast(if (ok) "Backup saved" else "The backup could not be saved")
        }
    }

    private fun import(uri: Uri) {
        lifecycleScope.launch {
            val parsed = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = contentResolver.openInputStream(uri)!!.use { it.readNBytes(MAX_BACKUP_BYTES + 1) }
                    require(bytes.size <= MAX_BACKUP_BYTES) { "backup too large" }
                    parseSettings(String(bytes)).getOrThrow()
                }.onFailure { Log.w(TAG, "import failed", it) }.getOrNull()
            }
            if (parsed == null) { toast("That file is not a Dusk backup. Nothing was changed."); return@launch }
            repo.loaded.first { it }      // prune against the real app list, never an empty not-yet-loaded one
            val installed = repo.apps.value.map { it.key }.toSet()
            store.update { parsed.pruned(installed) }
            toast("Backup restored")
        }
    }

    // ---- search ----

    private fun contacts(query: String): List<Hit> {
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return emptyList()
        return runCatching {
            contentResolver.query(
                ContactsContract.Contacts.CONTENT_URI, arrayOf(ContactsContract.Contacts._ID, ContactsContract.Contacts.LOOKUP_KEY, ContactsContract.Contacts.DISPLAY_NAME_PRIMARY),
                "${ContactsContract.Contacts.DISPLAY_NAME_PRIMARY} LIKE ?", arrayOf("%$query%"), "${ContactsContract.Contacts.DISPLAY_NAME_PRIMARY} LIMIT 4",
            )?.use { cur ->
                buildList {
                    while (cur.moveToNext()) {
                        val uri = ContactsContract.Contacts.getLookupUri(cur.getLong(0), cur.getString(1)) ?: continue
                        add(Hit(cur.getString(2) ?: continue, "Contact") { start(Intent(Intent.ACTION_VIEW, uri)); screen = Screen.Home })
                    }
                }
            }.orEmpty()
        }.onFailure { Log.w(TAG, "contact search failed", it) }.getOrDefault(emptyList())
    }

    private fun hits(query: String, s: Settings, apps: List<AppEntry>, people: List<Hit>): List<Hit> {
        val visible = s.visible(apps)
        val byKey = visible.associateBy { it.key }
        val appHits = rank(query, visible.map { it.key to s.nameOf(it) }).map { key ->
            val app = byKey.getValue(key)
            Hit(s.nameOf(app) + if (app.work) ", work" else "", "App") { open(key) }
        }
        val pages = SETTINGS_PAGES.filter { matchScore(query, it.first) != null }.sortedBy { matchScore(query, it.first) }
            .map { (name, action) -> Hit(name, "Setting") { start(Intent(action)); screen = Screen.Home } }
        val quick = listOfNotNull(
            timerMinutes(query)?.let { m -> Hit("Start a $m minute timer", "Timer") { startTimer(m); screen = Screen.Home } },
            alarmTime(query)?.let { (h, m) -> Hit("Set an alarm for %d:%02d".format(h, m), "Alarm") { setAlarm(h, m); screen = Screen.Home } },
            noteFrom(query)?.let { note -> Hit("Keep the note: $note", "Note") { update { it.copy(notes = (listOf(note) + it.notes).take(MAX_NOTES)) }; screen = Screen.Home } },
        )
        return quick + appHits + people + pages
    }

    // ---- UI ----

    @Composable
    private fun Content() {
        val settings by store.flow.collectAsState(initial = null)
        val s = settings ?: return          // the window background is Night until settings load
        val apps by repo.apps.collectAsState()
        val st by status.collectAsState()
        val unread by NotificationCounter.count.collectAsState()
        val headlines by news.headlines.collectAsState()
        val playing by Media.now.collectAsState()
        val forecast by weather.now.collectAsState()
        val palette = remember(s.theme, s.accent) { paletteOf(s.theme).let { it.copy(accent = accentOf(s.accent, it)) } }
        val type = remember { loadType(this) }
        var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
        // Collected only while the launcher is showing, so neither module works in the background on our account.
        val sessions by produceState<HomeLine?>(null, resumed) { if (resumed) sessionsLine(applicationContext).collect { value = it } }
        val house by produceState<HomeLine?>(null, resumed) { if (resumed) houseLine(applicationContext).collect { value = it } }

        LaunchedEffect(palette.dark) {
            val style = if (palette.dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
            enableEdgeToEdge(style, style)
        }
        LaunchedEffect(s.hideStatusBar) { current = s; applyBars() }
        LaunchedEffect(s.onboarded) { if (!s.onboarded) screen = Screen.Walkthrough }
        // Tick on the minute while showing; settings or the app list changing also refreshes the live lines.
        LaunchedEffect(resumed, s.homeLines, s.footer, s.statusItems, s.readerPkg, apps.size) {
            while (resumed) {
                now = System.currentTimeMillis()
                refreshStatus()
                delay(60_000 - now % 60_000 + 50)
            }
        }
        LaunchedEffect(resumed, s.weather, s.weatherPlace, s.weatherLat, s.weatherLon) {
            if (!s.weather) return@LaunchedEffect
            if (s.weatherPlace.isEmpty()) {
                // No place chosen yet: start from the city in the phone's time zone, which needs no permission.
                weather.search(placeGuess(java.util.TimeZone.getDefault().id)).firstOrNull()?.let { place ->
                    update { it.copy(weatherPlace = place.name, weatherLat = place.lat, weatherLon = place.lon) }
                }
                return@LaunchedEffect
            }
            weather.load()
            while (resumed) { weather.refresh(s.weatherLat, s.weatherLon); delay(15 * 60_000L) }
        }
        val rain by glance.rain.collectAsState()
        val buses by glance.buses.collectAsState()
        LaunchedEffect(resumed, s.weather, s.rainAlerts, s.weatherLat, s.weatherLon) {
            while (resumed && s.weather && s.rainAlerts && s.weatherPlace.isNotEmpty()) { glance.refreshRain(s.weatherLat, s.weatherLon); delay(10 * 60_000L) }
        }
        LaunchedEffect(resumed, s.busStops) {
            while (resumed && s.busStops.isNotEmpty()) { glance.refreshBuses(s.busStops); delay(45_000L) }
        }
        // A finished timer says so for a minute, then clears itself.
        LaunchedEffect(s.timerEndsAt) {
            if (s.timerEndsAt > 0) { delay((s.timerEndsAt - System.currentTimeMillis()).coerceAtLeast(0) + 60_000L); update { if (it.timerEndsAt == s.timerEndsAt) it.copy(timerEndsAt = 0) else it } }
        }
        LaunchedEffect(resumed, s.ticker, s.tickerSources) {
            if (!s.ticker) return@LaunchedEffect
            news.load()
            while (resumed) { news.refresh(s.tickerSources); delay(10 * 60_000L) }
        }

        val playingIcon = remember(playing?.pkg) { playing?.pkg?.takeIf { it.isNotEmpty() }?.let { pkg -> runCatching { packageManager.getApplicationIcon(pkg).toImage(96) }.getOrNull() } }
        DesignCanvas(s.canvasWidth.toFloat()) {
            // Setup and welcome pages get the user's scene behind them, when they have one switched on.
            val backdrop: (@Composable () -> Unit)? = if (s.sceneOn) ({ SceneBackdrop(s, now, resumed && animationsOn()) }) else null
            CompositionLocalProvider(LocalPalette provides palette, LocalType provides type, LocalScale provides s.textScale, LocalBackdrop provides backdrop) {
                BackHandler { screen = Screen.Home }      // on Home this swallows Back: a home screen has nowhere to go back to
                val home = { screen = Screen.Home }
                val inset = Modifier.screenInsets(s)
                AnimatedContent(
                    screen, Modifier.imePadding(), label = "screen",
                    transitionSpec = {
                        val side = { it: Screen -> it == Screen.Sessions || it == Screen.House || it == Screen.News }
                        when {
                            // The side screens push the home screen away and are pushed away by it, easing in and out.
                            side(targetState) && initialState == Screen.Home ->
                                slideInHorizontally(tween(380, easing = FastOutSlowInEasing)) { push * it } togetherWith
                                    slideOutHorizontally(tween(380, easing = FastOutSlowInEasing)) { -push * it }
                            side(initialState) && targetState == Screen.Home ->
                                slideInHorizontally(tween(380, easing = FastOutSlowInEasing)) { -push * it } togetherWith
                                    slideOutHorizontally(tween(380, easing = FastOutSlowInEasing)) { push * it }
                            // Everything else rises into place over home and sinks away when leaving.
                            targetState == Screen.Home -> fadeIn(tween(260, easing = ARRIVE)) togetherWith
                                (fadeOut(tween(150, easing = LEAVE)) + slideOutVertically(tween(190, easing = LEAVE)) { it / 10 })
                            else -> (fadeIn(tween(240, easing = ARRIVE)) + slideInVertically(tween(400, easing = ARRIVE)) { it / 10 }) togetherWith
                                fadeOut(tween(120, easing = LEAVE))
                        }
                    },
                ) { showing ->
                    when (showing) {
                        Screen.Home -> HomeScreen(
                            HomeState(s, apps.associateBy { it.key }, st, unread, now, sceneRunning(s), mapOf("deckie" to sessions, "house" to house), headlines, motion = resumed && animationsOn(), playing = playing, playingIcon = playingIcon, weather = forecast, rain = rain, buses = buses, torchOn = torchOn),
                            remember {
                                HomeActions(
                                    openApp = ::open, gesture = ::gesture,
                                    openClock = { start(Intent(AlarmClock.ACTION_SHOW_ALARMS)) },
                                    openCalendar = ::openCalendar,
                                    openSettings = { go("settings") }, openLine = ::openLine, openNews = { go("news") },
                                    update = ::update, openSettingsAt = { settingsStart = it; screen = Screen.Settings }, run = ::go,
                                    apps = appActions(), openStatus = ::openStatus, media = { if (it == "open") { if (!Media.open(this@MainActivity)) toast("That app could not be opened") } else Media.send(it) },
                                )
                            },
                        )
                        Screen.Search -> key(searchSession) {
                            var query by remember { mutableStateOf(searchFirst) }
                            val people by produceState(emptyList<Hit>(), query, s.searchContacts) {
                                value = if (s.searchContacts && query.length >= 2) withContext(Dispatchers.IO) { contacts(query) } else emptyList()
                            }
                            SearchScreen(searchFirst, hits(query, s, apps, people), inset, { query = it }, ::webSearch, home)
                        }
                        Screen.Apps -> AppsScreen(apps, s, remember { appActions() })
                        Screen.Settings -> SettingsScreen(s, apps, ::update, remember { settingsHost() }, settingsStart)
                        Screen.Sessions -> Box(inset.swipeHome(push, home)) { SessionsHost(home) }
                        Screen.House -> Box(inset.swipeHome(push, home)) { HouseHost(home) }
                        Screen.News -> Box(Modifier.swipeHome(push, home)) { NewsScreen(headlines) { link -> start(Intent(Intent.ACTION_VIEW, Uri.parse(link))) } }
                        Screen.Walkthrough -> Walkthrough(homeApp, ::makeHomeApp) { update { it.copy(onboarded = true) }; screen = Screen.Home }
                    }
                }
            }
        }
    }

    private fun appActions() = AppActions(::open, { repo.info(it) }, { repo.uninstall(it) }, ::update) { key -> repo.icon(key)?.toImage(72) }

    private fun settingsHost() = SettingsHost(
        granted = ::granted,
        wantCalendar = { want(Manifest.permission.READ_CALENDAR) },
        wantContacts = { want(Manifest.permission.READ_CONTACTS) },
        openAppInfo = { start(Intent(SystemSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))) },
        openAccessPage = ::openAccessPage,
        exportBackup = { runCatching { exportTo.launch("dusk-backup.json") }.onFailure { toast("No file picker on this phone") } },
        importBackup = { runCatching { importFrom.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }.onFailure { toast("No file picker on this phone") } },
        isHomeApp = { homeApp },
        makeHomeApp = ::makeHomeApp,
        open = ::go,
        replayWalkthrough = { screen = Screen.Walkthrough },
        searchPlaces = { weather.search(it) },
        version = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull().orEmpty(),
    )

    /** The scene moves only on the visible home screen, and holds still when the phone asks for less motion or power. */
    private fun sceneRunning(s: Settings): Boolean {
        if (!resumed || screen != Screen.Home) return false
        if (s.pauseOnBatterySaver && getSystemService(PowerManager::class.java).isPowerSaveMode) return false
        return animationsOn()
    }

    private fun animationsOn() = SystemSettings.Global.getFloat(contentResolver, SystemSettings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f
}
