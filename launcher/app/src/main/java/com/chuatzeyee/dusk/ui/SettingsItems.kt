package com.chuatzeyee.dusk.ui

import com.chuatzeyee.dusk.ACCENTS
import com.chuatzeyee.dusk.ACTIONS
import com.chuatzeyee.dusk.AppEntry
import com.chuatzeyee.dusk.BRIGHTNESS
import com.chuatzeyee.dusk.DETAILS
import com.chuatzeyee.dusk.FEEDS
import com.chuatzeyee.dusk.Settings
import com.chuatzeyee.dusk.THEMES
import com.chuatzeyee.dusk.TINTS
import com.chuatzeyee.dusk.scene.SCENES
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * One settings row. A row is a link (plain [onClick]), a switch ([on] is set), or a choice
 * ([options] is set: tapping opens a list to pick from, never a blind cycle).
 */
class Item(
    val name: String,
    val value: String,
    val on: Boolean? = null,
    val options: List<String>? = null,
    val selected: Int = -1,
    val onPick: ((Int) -> Unit)? = null,
    val onClick: () -> Unit,
)

fun switch(name: String, on: Boolean, flip: () -> Unit) = Item(name, if (on) "On" else "Off", on = on, onClick = flip)

fun <T> choice(name: String, options: List<Pair<T, String>>, current: T, pick: (T) -> Unit): Item {
    val index = options.indexOfFirst { it.first == current }
    return Item(name, options.getOrNull(index)?.second ?: current.toString(), options = options.map { it.second }, selected = index,
        onPick = { pick(options[it].first) }, onClick = {})
}

private fun words(values: List<String>) = values.map { it to it.replaceFirstChar { c -> c.uppercase() } }
class Group(val title: String?, val items: List<Item>)
class Category(val id: String, val name: String, val summary: String, val groups: (SettingsContext) -> List<Group>)

class SettingsContext(
    val s: Settings,
    val byKey: Map<String, AppEntry>,
    val update: ((Settings) -> Settings) -> Unit,
    val host: SettingsHost,
    val go: (String) -> Unit,
)

private fun List<String>.toggled(id: String) = if (id in this) this - id else this + id
/** The option nearest to a stored number, so a value from an old backup still shows as selected. */
private fun nearest(options: List<Float>, v: Float) = options.minBy { abs(it - v) }
private fun nearestInt(options: List<Int>, v: Int) = options.minBy { abs(it - v) }
private fun percent(f: Float) = "${(f * 100).roundToInt()} percent"

private val SIZES = listOf(420 to "Large", 480 to "Standard", 540 to "Compact", 600 to "Small")
private val FPS = listOf(15 to "Calm, 15 a second", 30 to "Smooth, 30 a second", 60 to "Fluid, 60 a second")
private val SPEEDS = listOf(25 to "Slow", 40 to "Normal", 60 to "Fast")
private val STATUS_NAMES = listOf("network" to "Connection", "sound" to "Silent or vibrate", "dnd" to "Do not disturb",
    "alarm" to "Next alarm", "vpn" to "VPN", "bluetooth" to "Bluetooth")
private val FEED_NAMES = mapOf("cna_sg" to "CNA Singapore", "cna_latest" to "CNA latest", "st_sg" to "The Straits Times",
    "verge" to "The Verge", "ars" to "Ars Technica", "techcrunch" to "TechCrunch")
val GESTURE_NAMES = mapOf("swipeUp" to "Swipe up", "swipeDown" to "Swipe down", "swipeLeft" to "Swipe left", "swipeRight" to "Swipe right",
    "doubleTap" to "Double tap", "twoFingerTap" to "Two finger tap")
val ACTION_NAMES = mapOf("apps" to "All apps", "sessions" to "Sessions", "house" to "Home Assistant", "news" to "Headlines",
    "notifications" to "Notifications", "quick" to "Quick settings", "lock" to "Lock screen", "scene" to "Scene on or off", "settings" to "Settings", "none" to "Nothing")

private val TEXT_SIZES = listOf(0.9f, 1f, 1.1f, 1.2f)
private val SHADES = listOf(0.6f, 0.75f, 0.85f, 1f)
private val CLOCK_SIZES = listOf(56, 68, 84, 104)
private val FAVOURITE_SIZES = listOf(20, 24, 28, 32)

private fun look(c: SettingsContext): List<Group> = with(c) {
    listOf(
        Group(null, listOf(
            choice("Theme", words(THEMES), s.theme) { v -> update { it.copy(theme = v) } },
            choice("Accent", words(ACCENTS), s.accent) { v -> update { it.copy(accent = v) } },
            choice("Interface size", SIZES, nearestInt(SIZES.map { it.first }, s.canvasWidth)) { v -> update { it.copy(canvasWidth = v) } },
            choice("Text size", TEXT_SIZES.map { it to percent(it) }, nearest(TEXT_SIZES, s.textScale)) { v -> update { it.copy(textScale = v) } },
            switch("Hide the status bar", s.hideStatusBar) { update { it.copy(hideStatusBar = !it.hideStatusBar) } },
        )),
        Group("Clock and date", listOf(
            choice("Clock", listOf(true to "24 hour", false to "12 hour"), s.clock24) { v -> update { it.copy(clock24 = v) } },
            choice("Clock face", listOf(true to "Mono", false to "Canela"), s.clockMono) { v -> update { it.copy(clockMono = v) } },
            choice("Clock size", CLOCK_SIZES.map { it to it.toString() }, nearestInt(CLOCK_SIZES, s.clockSize)) { v -> update { it.copy(clockSize = v) } },
            choice("Date", listOf(true to "Saturday, 26 Dec", false to "Sat, 26 Dec"), s.longDate) { v -> update { it.copy(longDate = v) } },
        )),
    )
}

private fun scene(c: SettingsContext): List<Group> = with(c) {
    listOf(
        Group(null, listOf(
            switch("Show a scene", s.sceneOn) { update { it.copy(sceneOn = !it.sceneOn) } },
            choice("Picture", SCENES.map { it.name to it.name }, s.scene) { v -> update { it.copy(scene = v) } },
            switch("Change through the day", s.rotateScenes) { update { it.copy(rotateScenes = !it.rotateScenes) } },
        )),
        Group("How it is drawn", listOf(
            choice("Size", listOf("full" to "Full screen", "third" to "Right third"), s.sceneLayout) { v -> update { it.copy(sceneLayout = v) } },
            choice("Shade behind the words", SHADES.map { it to percent(it) }, nearest(SHADES, s.shade)) { v -> update { it.copy(shade = v) } },
            choice("Brightness", words(BRIGHTNESS), s.sceneBrightness) { v -> update { it.copy(sceneBrightness = v) } },
            choice("Tint", words(TINTS), s.sceneTint) { v -> update { it.copy(sceneTint = v) } },
            choice("Detail", words(DETAILS), s.sceneDetail) { v -> update { it.copy(sceneDetail = v) } },
            choice("Motion", FPS, nearestInt(FPS.map { it.first }, s.sceneFps)) { v -> update { it.copy(sceneFps = v) } },
            switch("Hold still on battery saver", s.pauseOnBatterySaver) { update { it.copy(pauseOnBatterySaver = !it.pauseOnBatterySaver) } },
        )),
    )
}

private fun home(c: SettingsContext): List<Group> = with(c) {
    fun line(id: String, name: String, want: () -> Unit = {}) = switch(name, id in s.homeLines) {
        if (id !in s.homeLines) want()
        update { it.copy(homeLines = it.homeLines.toggled(id)) }
    }
    fun figure(id: String, name: String, want: () -> Unit = {}) = switch(name, id in s.footer) {
        if (id !in s.footer) want()
        update { it.copy(footer = it.footer.toggled(id)) }
    }
    fun access(kind: String): () -> Unit = { if (!host.granted(kind)) go("help:$kind") }
    val reader = byKey.values.firstOrNull { it.pkg == s.readerPkg }
    listOf(
        Group("Status icons, top right", STATUS_NAMES.map { (id, name) ->
            switch(name, id in s.statusItems) { update { it.copy(statusItems = it.statusItems.toggled(id)) } }
        }),
        Group("Weather", listOf(
            switch("Weather on home", s.weather) {
                if (!s.weather && "weather" !in s.homeLines) update { it.copy(homeLines = listOf("weather") + it.homeLines) }
                update { it.copy(weather = !it.weather) }
            },
            Item("Place", s.weatherPlace.ifEmpty { "Guessed from your time zone" }) { go("place") },
            choice("Degrees", listOf(false to "Celsius", true to "Fahrenheit"), s.fahrenheit) { v -> update { it.copy(fahrenheit = v) } },
            switch("Tell me when rain is coming", s.rainAlerts) { update { it.copy(rainAlerts = !it.rainAlerts) } },
        )),
        Group("Glances. Each shows on home only when it has something to say", listOf(
            Item("Bus stops", if (s.busStops.isEmpty()) "None" else s.busStops.joinToString(", ")) { go("buses") },
            Item("Notes", if (s.notes.isEmpty()) "Type a full stop in search" else "${s.notes.size} kept") {},
            Item("Timer", "Type 5m in search, or hold home") {},
            switch("Pinned Home Assistant tiles", s.homePins) { update { it.copy(homePins = !it.homePins) } },
        )),
        Group("Lines under the clock", listOf(
            line("deckie", "Coding sessions"),
            line("house", "Home Assistant"),
            line("reading", "Reading time today", access("reading")),
            Item("Reader app", reader?.let { s.nameOf(it) } ?: "ReadEra if installed") { go("reader") },
            line("calendar", "Next event", host.wantCalendar),
        )),
        Group("Music", listOf(
            switch("Controls while something plays", s.music) {
                if (!s.music) access("unread")()
                update { it.copy(music = !it.music) }
            },
        )),
        Group("Favourites", listOf(
            Item("Apps", "${s.favourites.count { it in byKey }} pinned") { go("favourites") },
            choice("Columns", listOf(1 to "One", 2 to "Two"), s.favouriteColumns) { v -> update { it.copy(favouriteColumns = v) } },
            choice("Size", FAVOURITE_SIZES.map { it to it.toString() }, nearestInt(FAVOURITE_SIZES, s.favouriteSize)) { v -> update { it.copy(favouriteSize = v) } },
        )),
        Group("Figures along the bottom", listOf(
            figure("battery", "Battery"),
            figure("unread", "Unread notifications", access("unread")),
            figure("next", "Next event time", host.wantCalendar),
            figure("screen", "Screen time today", access("reading")),
        )),
    )
}

private fun news(c: SettingsContext): List<Group> = with(c) {
    listOf(
        Group(null, listOf(
            switch("News ticker", s.ticker) { update { it.copy(ticker = !it.ticker) } },
            choice("Speed", SPEEDS, nearestInt(SPEEDS.map { it.first }, s.tickerSpeed)) { v -> update { it.copy(tickerSpeed = v) } },
            Item("Read the headlines", "Open") { host.open("news") },
        )),
        Group("Sources", FEEDS.keys.map { id ->
            switch(FEED_NAMES[id] ?: id, id in s.tickerSources) { update { it.copy(tickerSources = it.tickerSources.toggled(id)) } }
        }),
    )
}

private fun apps(c: SettingsContext): List<Group> = with(c) {
    listOf(
        Group("All apps", listOf(
            choice("Columns", listOf(1 to "One", 2 to "Two"), s.appColumns) { v -> update { it.copy(appColumns = v) } },
            switch("App icons", s.showIcons) { update { it.copy(showIcons = !it.showIcons) } },
            Item("Hidden apps", s.hidden.count { it in byKey }.toString()) { go("hidden") },
        )),
        Group("Search", listOf(
            switch("Contacts in search", s.searchContacts) {
                if (!s.searchContacts) host.wantContacts()
                update { it.copy(searchContacts = !it.searchContacts) }
            },
        )),
    )
}

private fun keys(c: SettingsContext): List<Group> = with(c) {
    listOf(
        Group("Keyboard", listOf(Item("Key shortcuts", "${s.shortcuts.count { it.value in byKey }} set") { go("shortcuts") })),
        Group("Gestures on the home screen", GESTURE_NAMES.map { (id, name) ->
            choice(name, ACTIONS.map { it to (ACTION_NAMES[it] ?: it) }, s.gestures[id] ?: "none") { v ->
                if (v == "lock" && !host.granted("lock")) go("help:lock")
                update { it.copy(gestures = it.gestures + (id to v)) }
            }
        }),
        Group("Holding the home screen always opens settings", emptyList()),
    )
}

private fun screens(c: SettingsContext): List<Group> = with(c) {
    listOf(
        Group(null, listOf(
            Item("Coding sessions", "Open") { host.open("sessions") },
            Item("Home Assistant", "Open") { host.open("house") },
        )),
        Group("Each is set up inside its own screen", emptyList()),
    )
}

private fun system(c: SettingsContext): List<Group> = with(c) {
    listOf(
        Group(null, listOf(
            Item("Home app", if (host.isHomeApp()) "Dusk" else "Make Dusk the home app") { host.makeHomeApp() },
            Item("Show the walkthrough again", "Open") { host.replayWalkthrough() },
        )),
        Group("Special access", listOf(
            Item("Lock by gesture", if (host.granted("lock")) "On" else "Off") { go("help:lock") },
            Item("Unread count and music", if (host.granted("unread")) "On" else "Off") { go("help:unread") },
            Item("Reading time", if (host.granted("reading")) "On" else "Off") { go("help:reading") },
        )),
        Group("Backup", listOf(
            Item("Export settings", "To a file", onClick = host.exportBackup),
            Item("Import settings", "From a file", onClick = host.importBackup),
        )),
        Group("Dusk ${host.version}. Some scenes are from ASCII Magic, used under the MIT licence.", emptyList()),
    )
}

val CATEGORIES = listOf(
    Category("look", "Look", "Theme, sizes, clock", ::look),
    Category("scene", "Scene", "The moving picture", ::scene),
    Category("home", "Home screen", "Status, lines, favourites", ::home),
    Category("news", "News", "The ticker and its sources", ::news),
    Category("apps", "Apps and search", "The list, icons, hidden apps", ::apps),
    Category("keys", "Keys and gestures", "Shortcuts and swipes", ::keys),
    Category("screens", "Sessions and home", "Deckie and Home Assistant", ::screens),
    Category("system", "System", "Home app, access, backup", ::system),
)
