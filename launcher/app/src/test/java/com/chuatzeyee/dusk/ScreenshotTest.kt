package com.chuatzeyee.dusk

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.chuatzeyee.dusk.kit.DesignCanvas
import com.chuatzeyee.dusk.kit.HomeLine
import com.chuatzeyee.dusk.kit.LocalPalette
import com.chuatzeyee.dusk.kit.LocalScale
import com.chuatzeyee.dusk.kit.LocalType
import com.chuatzeyee.dusk.kit.loadType
import com.chuatzeyee.dusk.kit.paletteOf
import com.chuatzeyee.dusk.scene.SCENES
import com.chuatzeyee.dusk.ui.AppActions
import com.chuatzeyee.dusk.ui.AppsScreen
import com.chuatzeyee.dusk.ui.Hit
import com.chuatzeyee.dusk.ui.HomeActions
import com.chuatzeyee.dusk.ui.HomeScreen
import com.chuatzeyee.dusk.ui.HomeState
import com.chuatzeyee.dusk.ui.NewsScreen
import com.chuatzeyee.dusk.ui.SearchScreen
import com.chuatzeyee.dusk.ui.SettingsHost
import com.chuatzeyee.dusk.ui.SettingsScreen
import com.chuatzeyee.dusk.ui.Walkthrough
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Draws the real screens to PNG files in app/build/shots, at the Titan 2's own numbers: 1440 px
 * square at density 2 (720 dp), which is exactly the case the design canvas exists for.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w720dp-h720dp-xhdpi")
class ScreenshotTest {
    private val names = listOf("Authenticator", "Bitwarden", "Calculator", "Calendar", "Camera", "Citymapper", "Clock", "Contacts", "Deckie",
        "DuckDuckGo", "FairPrice Group", "Files", "Firefox", "Gallery", "Gmail", "Home Assistant", "Maps", "Messages", "Phone", "ReadEra", "Settings", "Signal", "Tylendar")
    private val apps = names.map { AppEntry("pkg.$it/.Main#0", it, "pkg.$it", false) }
    private fun key(name: String) = "pkg.$name/.Main#0"
    private val base = Settings(
        favourites = listOf("Deckie", "ReadEra", "Messages", "Camera", "Firefox").map(::key),
        statusItems = STATUS_ITEMS, homeLines = listOf("deckie", "weather", "house", "reading"), weather = true, weatherPlace = "Singapore", footer = listOf("battery", "unread", "next"), ticker = true, onboarded = true,
        shortcuts = mapOf("d" to key("Deckie"), "r" to key("ReadEra"), "s" to key("Signal")),
    )
    private val now = 1_798_281_720_000L   // a fixed moment so the pictures do not change run to run
    private val status = Status(battery = 84, nextTitle = "Standup", nextAt = now + 3 * 3_600_000L, readingMinutes = 25, readerLabel = "ReadEra",
        system = SystemInfo(network = "Wi-Fi", sound = "Vibrate", alarmAt = now + 9 * 3_600_000L, vpn = true, bluetooth = true, dnd = true))
    private val headlines = listOf(
        Headline("CNA", "Rail line reopens after weekend works", "https://example.com/1"),
        Headline("ST", "New park connector to link Kent Ridge and the coast", "https://example.com/2"),
        Headline("The Verge", "A small phone with a keyboard is back", "https://example.com/3"),
    )
    private val host = SettingsHost({ false }, {}, {}, {}, {}, {}, {}, { true }, {}, {}, {}, "0.2")

    @Composable
    private fun Frame(s: Settings, content: @Composable () -> Unit) {
        val type = loadType(LocalContext.current)
        DesignCanvas(s.canvasWidth.toFloat()) {
            CompositionLocalProvider(LocalPalette provides paletteOf(s.theme), LocalType provides type, LocalScale provides s.textScale) {
                Box(Modifier.fillMaxSize().background(LocalPalette.current.bg)) { content() }
            }
        }
    }

    private fun shot(name: String, s: Settings = base, content: @Composable () -> Unit) =
        captureRoboImage("build/shots/$name.png") { Frame(s, content) }

    private var playing: Playing? = null
    private var rainNow: Nowcast? = null
    private val forecast = Forecast(31.0, 95, true, 36.0, 78,
        hours = listOf("14:00" to 95, "15:00" to 80, "16:00" to 3, "17:00" to 2, "18:00" to 1, "19:00" to 0).mapIndexed { i, (t, c) -> Hour(t, 31.0 - i, c, 80 - i * 14) },
        days = listOf(95, 80, 2, 61, 1).mapIndexed { i, c -> Day("2026-12-${26 + i}", c, 32.0 - i % 2, 25.0 + i % 2, 70 - i * 12) }, pm25 = 18.0)

    @Composable
    private fun Home(s: Settings, menu: String? = null) = HomeScreen(
        HomeState(s, apps.associateBy { it.key }, status, 3, now, false,
            mapOf("deckie" to HomeLine("Deckie, 2 need you", true), "house" to HomeLine("Home, 3 lights on")), headlines, playing = playing, weather = forecast, rain = rainNow, buses = mapOf("18141" to listOf(Bus("14", 3), Bus("151", 7)))),
        HomeActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, AppActions({}, {}, {}, {}, { null })), menu,
    )

    @Test fun home() = shot("home") { Home(base) }
    @Test fun homeEveryScene() = SCENES.forEach { scene -> shot("home-" + scene.name.lowercase().replace(Regex("[^a-z]+"), "-"), base.copy(scene = scene.name)) { Home(base.copy(scene = scene.name)) } }
    @Test fun homeThird() = shot("home-third") { Home(base.copy(sceneLayout = "third", ticker = false)) }
    @Test fun homePaper() = base.copy(theme = "paper", sceneOn = false, favouriteColumns = 2).let { s -> shot("home-paper", s) { Home(s) } }
    @Test fun homeFirstRun() = Settings(onboarded = true).let { s -> shot("home-first-run", s) { HomeScreen(HomeState(s, emptyMap(), Status(battery = 66, system = SystemInfo(network = "Wi-Fi")), null, now, false), HomeActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, AppActions({}, {}, {}, {}, { null }))) } }
    @Test fun apps() = shot("apps") { AppsScreen(apps, base, AppActions({}, {}, {}, {}, { null })) }
    @Test fun appsLoupe() = shot("apps-loupe") { AppsScreen(apps, base, AppActions({}, {}, {}, {}, { null }), loupeAt = 6.5f) }
    @Test fun search() = shot("search") {
        SearchScreen("de", listOf(Hit("Deckie", "App") {}, Hit("Device care", "App") {}, Hit("Dev Patel", "Contact") {}, Hit("Developer options", "Setting") {}), Modifier, {}, {}, {})
    }
    @Test fun settings() = shot("settings") { SettingsScreen(base, apps, {}, host) }
    @Test fun settingsPages() = listOf("look", "scene", "home", "news", "keys", "system", "shortcuts", "help:lock").forEach { page ->
        shot("settings-" + page.replace(":", "-")) { SettingsScreen(base, apps, {}, host, page) }
    }
    @Test fun chooser() = shot("settings-chooser") { SettingsScreen(base, apps, {}, host, "keys", "Swipe left") }
    @Test fun homeMusic() { playing = Playing("Weightless", "Marconi Union", true, "pkg.music", positionMs = 150_000, durationMs = 480_000, atMs = android.os.SystemClock.elapsedRealtime()); shot("home-music") { Home(base) }; playing = null }
    @Test fun appMenu() = shot("app-menu") { Box { AppsScreen(apps, base, AppActions({}, {}, {}, {}, { null })); com.chuatzeyee.dusk.ui.AppMenu(apps[8], base, AppActions({}, {}, {}, {}, { null })) {} } }
    @Test fun homeGlances() {
        rainNow = Nowcast("Queenstown", "Thundery Showers", "16:30")
        val s = base.copy(homeLines = listOf("weather", "deckie"), busStops = listOf("18141"), notes = listOf("Buy filters", "Call the vet"),
            timerEndsAt = System.currentTimeMillis() + 299_000, footer = listOf("battery", "screen"), ticker = false)
        shot("home-glances", s) { HomeScreen(HomeState(s, apps.associateBy { it.key }, status.copy(screenMinutes = 130), 3, now, false,
            mapOf("deckie" to HomeLine("Deckie, 2 need you", true)), weather = forecast, rain = rainNow, buses = mapOf("18141" to listOf(Bus("14", 3), Bus("151", 7)))),
            HomeActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, AppActions({}, {}, {}, {}, { null }))) }
        rainNow = null
    }
    @Test fun timerSheet() = shot("home-timer") { Home(base, "timer") }
    @Test fun weatherSheet() = shot("home-weather") { Home(base, "weather") }
    @Test fun homeMenu() = shot("home-menu") { Home(base, "home") }
    @Test fun backgroundSheet() = shot("home-background") { Home(base.copy(scene = "Aurora lake"), "background") }
    @Test fun walkthroughOverScene() = shot("walkthrough-scene") {
        CompositionLocalProvider(com.chuatzeyee.dusk.kit.LocalBackdrop provides { com.chuatzeyee.dusk.ui.SceneBackdrop(base.copy(scene = "Aurora lake"), now, false) }) { Walkthrough(false, {}, {}) }
    }
    @Composable
    private fun OverScene(content: @Composable () -> Unit) =
        CompositionLocalProvider(com.chuatzeyee.dusk.kit.LocalBackdrop provides { com.chuatzeyee.dusk.ui.SceneBackdrop(base.copy(scene = "Singapore skyline"), now, false) }, content = content)
    @Test fun sessionsOverScene() = shot("sessions-scene") { OverScene { SessionsHost {} } }
    @Test fun houseOverScene() = shot("house-scene") { OverScene { HouseHost {} } }
    @Test fun walkthrough() = shot("walkthrough") { Walkthrough(false, {}, {}) }
    @Test fun sessions() = shot("sessions") { SessionsHost {} }
    @Test fun house() = shot("house") { HouseHost {} }
    @Test fun news() = shot("news") { NewsScreen(headlines) {} }
}
