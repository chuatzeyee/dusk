package com.chuatzeyee.dusk

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

val THEMES = listOf("nightfall", "paper")
val LAYOUTS = listOf("full", "third")
val GESTURES = listOf("swipeUp", "swipeDown", "swipeLeft", "swipeRight", "doubleTap", "twoFingerTap")
val ACTIONS = listOf("apps", "sessions", "house", "news", "notifications", "quick", "lock", "scene", "settings", "none")
val ACCENTS = listOf("cloudberry", "sage", "coral", "ivory")
val TINTS = listOf("amber", "ivory", "sage")
val DETAILS = listOf("fine", "standard", "bold")
val BRIGHTNESS = listOf("soft", "normal", "bright")
val STATUS_ITEMS = listOf("network", "sound", "dnd", "alarm", "vpn", "bluetooth")
/** Feed id to (label shown in the ticker, address). */
val FEEDS = mapOf(
    "cna_sg" to ("CNA" to "https://www.channelnewsasia.com/api/v1/rss-outbound-feed?_format=xml&category=10416"),
    "cna_latest" to ("CNA" to "https://www.channelnewsasia.com/api/v1/rss-outbound-feed?_format=xml"),
    "st_sg" to ("ST" to "https://www.straitstimes.com/news/singapore/rss.xml"),
    "verge" to ("The Verge" to "https://www.theverge.com/rss/index.xml"),
    "ars" to ("Ars Technica" to "https://feeds.arstechnica.com/arstechnica/index"),
    "techcrunch" to ("TechCrunch" to "https://techcrunch.com/feed/"),
)
const val MAX_FAVOURITES = 8

/**
 * Everything the user can change. This object is also the backup file, so every field needs a
 * default (old backups stay readable) and app references are [AppEntry.key] strings.
 */
@Serializable
data class Settings(
    val theme: String = "nightfall",
    val scene: String = "Rainy city",
    val sceneOn: Boolean = true,
    val sceneLayout: String = "full",
    val shade: Float = 0.85f,
    val rotateScenes: Boolean = false,
    val pauseOnBatterySaver: Boolean = true,
    val clock24: Boolean = true,
    val clockMono: Boolean = true,
    val clockSize: Int = 68,
    /**
     * Any of "weather", "deckie", "house", "reading", "calendar", in display order. The first two show nothing
     * until those screens are set up; the last two each need a permission, so they start off.
     */
    val homeLines: List<String> = listOf("weather", "deckie", "house"),
    /** Package counted as reading time. Empty means ReadEra if installed. */
    val readerPkg: String = "",
    val favourites: List<String> = emptyList(),
    val favouriteColumns: Int = 1,
    /** Any of "battery", "unread", "next", "screen". */
    val footer: List<String> = listOf("battery"),
    /** Lower case letter to app key. */
    val shortcuts: Map<String, String> = emptyMap(),
    val gestures: Map<String, String> = mapOf(
        "swipeUp" to "apps", "swipeDown" to "notifications", "swipeLeft" to "sessions", "swipeRight" to "house",
        "doubleTap" to "lock", "twoFingerTap" to "scene",
    ),
    val hidden: Set<String> = emptySet(),
    val renames: Map<String, String> = emptyMap(),
    val textScale: Float = 1f,
    val showIcons: Boolean = false,
    val searchContacts: Boolean = false,
    /** How many design units span the screen: smaller is a larger interface. */
    val canvasWidth: Int = 480,
    val hideStatusBar: Boolean = true,
    /** Which of [STATUS_ITEMS] the line at the top of home shows, standing in for the status bar. */
    val statusItems: List<String> = listOf("network", "sound", "dnd", "alarm", "vpn"),
    val accent: String = "cloudberry",
    val longDate: Boolean = true,
    val favouriteSize: Int = 24,
    val appColumns: Int = 2,
    val sceneFps: Int = 30,
    val sceneTint: String = "amber",
    val sceneDetail: String = "standard",
    val sceneBrightness: String = "normal",
    /** The news ticker fetches headlines from the internet, so it starts off. */
    val ticker: Boolean = false,
    val tickerSources: List<String> = listOf("cna_sg"),
    val tickerSpeed: Int = 40,
    /** Play, pause and skip on home while something is playing. Needs notification access. */
    val music: Boolean = true,
    /** Weather uses the internet and a place, so it starts off. The place is a name the user chose, never the phone's location. */
    val weather: Boolean = false,
    val weatherPlace: String = "",
    val weatherLat: Double = 0.0,
    val weatherLon: Double = 0.0,
    val fahrenheit: Boolean = false,
    /** A line on home when rain is forecast within two hours. Singapore only, and only with weather on. */
    val rainAlerts: Boolean = true,
    /** Bus stop codes to show arrivals for, at most three. */
    val busStops: List<String> = emptyList(),
    val notes: List<String> = emptyList(),
    /** When the running timer ends, in clock time; 0 when none. */
    val timerEndsAt: Long = 0,
    /** Pinned Home Assistant tiles on the home screen. */
    val homePins: Boolean = true,
    val onboarded: Boolean = false,
)

private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }

fun Settings.toJson(): String = json.encodeToString(Settings.serializer(), this)

/** Parses a backup. Unknown fields are ignored, out of range values are pulled back into range, anything else fails. */
fun parseSettings(text: String): Result<Settings> =
    runCatching { json.decodeFromString(Settings.serializer(), text).sanitized() }

fun Settings.sanitized(): Settings = copy(
    theme = theme.takeIf { it in THEMES } ?: "nightfall",
    sceneLayout = sceneLayout.takeIf { it in LAYOUTS } ?: "full",
    shade = if (shade.isNaN()) 0.85f else shade.coerceIn(0f, 1f),
    clockSize = clockSize.coerceIn(40, 110),
    favourites = favourites.distinct().take(MAX_FAVOURITES),
    favouriteColumns = favouriteColumns.coerceIn(1, 2),
    shortcuts = shortcuts.filterKeys { it.length == 1 && it[0] in 'a'..'z' },
    // A file saved before a gesture existed has no entry for it: give it the default rather than nothing.
    gestures = Settings().gestures + gestures.filter { it.key in GESTURES && it.value in ACTIONS },
    textScale = if (textScale.isNaN()) 1f else textScale.coerceIn(0.8f, 1.4f),
    canvasWidth = canvasWidth.coerceIn(360, 720),
    statusItems = statusItems.filter { it in STATUS_ITEMS }.distinct(),
    accent = accent.takeIf { it in ACCENTS } ?: "cloudberry",
    favouriteSize = favouriteSize.coerceIn(18, 34),
    appColumns = appColumns.coerceIn(1, 2),
    sceneFps = sceneFps.coerceIn(10, 60),
    sceneTint = sceneTint.takeIf { it in TINTS } ?: "amber",
    sceneDetail = sceneDetail.takeIf { it in DETAILS } ?: "standard",
    sceneBrightness = sceneBrightness.takeIf { it in BRIGHTNESS } ?: "normal",
    tickerSources = tickerSources.filter { it in FEEDS }.distinct(),
    tickerSpeed = tickerSpeed.coerceIn(15, 90),
    weatherPlace = weatherPlace.take(80),
    busStops = busStops.filter(::validStop).distinct().take(3),
    notes = notes.map { it.take(200) }.filter { it.isNotBlank() }.take(MAX_NOTES),
    timerEndsAt = timerEndsAt.coerceAtLeast(0),
    weatherLat = if (weatherLat.isNaN()) 0.0 else weatherLat.coerceIn(-90.0, 90.0),
    weatherLon = if (weatherLon.isNaN()) 0.0 else weatherLon.coerceIn(-180.0, 180.0),
)

/** Drops every reference to an app that is not in [installed], so a backup from another phone imports cleanly. */
fun Settings.pruned(installed: Set<String>): Settings = copy(
    favourites = favourites.filter { it in installed },
    shortcuts = shortcuts.filterValues { it in installed },
    hidden = hidden.filter { it in installed }.toSet(),
    renames = renames.filterKeys { it in installed },
)

private val Context.dataStore by preferencesDataStore("dusk")
private val KEY = stringPreferencesKey("settings")

class SettingsStore(private val context: Context) {
    /** A corrupt stored value falls back to defaults rather than taking the home screen down. */
    val flow: Flow<Settings> = context.dataStore.data.map { prefs ->
        prefs[KEY]?.let { parseSettings(it).getOrNull() } ?: Settings()
    }

    suspend fun update(change: (Settings) -> Settings) {
        context.dataStore.edit { prefs ->
            val now = prefs[KEY]?.let { parseSettings(it).getOrNull() } ?: Settings()
            prefs[KEY] = change(now).sanitized().toJson()
        }
    }
}
