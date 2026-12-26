package com.chuatzeyee.dusk.ha

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.chuatzeyee.dusk.kit.DesignCanvas
import com.chuatzeyee.dusk.kit.LocalPalette
import com.chuatzeyee.dusk.kit.LocalScale
import com.chuatzeyee.dusk.kit.LocalType
import com.chuatzeyee.dusk.kit.loadType
import com.chuatzeyee.dusk.kit.paletteOf
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Draws the real views to PNG files in ha/build/shots at the Titan 2's numbers (1440 px square, 720 dp), inside the
 * launcher's 480 unit design canvas. The home is made up; no server is asked.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w720dp-h720dp-xhdpi")
class ScreenshotTest {
    private val scope = CoroutineScope(Dispatchers.Unconfined + Job())

    private companion object {
        const val SHORT = 300
        const val TINY = 220
    }

    @After fun stop() = scope.cancel()

    private fun state(id: String, state: String, name: String, attributes: String = "") =
        """{"entity_id":"$id","state":"$state","attributes":{"friendly_name":"$name"${if (attributes.isEmpty()) "" else ",$attributes"}}}"""

    private val donkey = listOf(
        state("script.routine_good_morning", "off", "Good Morning"), state("script.routine_leaving_home", "off", "Leaving Home"),
        state("script.routine_arriving_home", "off", "I'm Home"), state("script.routine_good_night", "off", "Good Night"),
        state("script.routine_everything_off", "off", "Everything Off"),
        state("input_select.house_mode", "Home", "House mode", """"options":["Home","Away","Night"]"""),
    )
    private val devices = listOf(
        state("person.alex", "home", "Alex Tan"), state("person.sam", "not_home", "Sam Lee"),
        state("light.living_ceiling", "on", "Living room ceiling", """"brightness":204"""),
        state("light.living_lamp", "on", "Living room floor lamp", """"brightness":90"""),
        state("light.kitchen_counter", "on", "Kitchen counter"), state("light.bedroom_ceiling", "off", "Bedroom ceiling"),
        state("light.study_desk", "off", "Study desk lamp"),
        state("fan.living_fan", "on", "Living room fan", """"percentage":33,"percentage_step":33.33"""),
        state("climate.bedroom", "cool", "Bedroom aircon", """"temperature":24,"current_temperature":26.5,"target_temp_step":1,"min_temp":16,"max_temp":30"""),
        state("cover.living_blind", "open", "Living room blind", """"current_position":100"""),
        state("media_player.living_tv", "off", "Living room TV", """"device_class":"tv""""),
        state("media_player.living_speaker", "playing", "Living room speaker", """"media_title":"Evening Set","media_artist":"The Quiet Trio""""),
        state("light.living_strip", "off", "Living room shelf strip", """"supported_color_modes":["brightness"]"""),
        state("switch.living_plug", "on", "Living room plug"),
        state("sensor.living_temperature", "27.1", "Living room temperature", """"device_class":"temperature","unit_of_measurement":"°C""""),
        state("sensor.living_humidity", "64", "Living room humidity", """"device_class":"humidity","unit_of_measurement":"%""""),
        state("lock.front_door", "locked", "Front door"), state("binary_sensor.front_door_contact", "off", "Front door contact", """"device_class":"door""""),
        state("camera.entrance", "idle", "Entrance camera"),
        state("sensor.remote_battery", "12", "Blind remote battery", """"device_class":"battery","unit_of_measurement":"%""""),
    )
    private val areas =
        """{"areas":[
          {"id":"living_room","name":"Living room","entities":["light.living_ceiling","light.living_lamp","light.living_strip","switch.living_plug","fan.living_fan","cover.living_blind","media_player.living_tv","media_player.living_speaker","sensor.living_temperature","sensor.living_humidity"]},
          {"id":"kitchen","name":"Kitchen","entities":["light.kitchen_counter"]},
          {"id":"bedroom","name":"Bedroom","entities":["light.bedroom_ceiling","climate.bedroom"]},
          {"id":"study","name":"Study","entities":["light.study_desk"]},
          {"id":"entrance","name":"Entrance","entities":["lock.front_door","binary_sensor.front_door_contact","camera.entrance"]}],
          "important":[]}"""

    private fun controller(
        states: List<String> = donkey + devices,
        prefs: HaPrefs = HaPrefs(address = "http://home.test:8123"),
        server: Transport? = null,
        lan: Lan = NoLan,
        answer: ((HttpRequest) -> HttpAnswer?)? = null,
    ): HaController {
        val transport = server ?: FakeTransport { request ->
            answer?.invoke(request) ?: when {
                request.url.endsWith("/api/states") -> ok(states.joinToString(",", "[", "]"))
                request.url.endsWith("/api/template") -> ok(areas)
                else -> ok("[]")
            }
        }
        val vault = if (prefs.address.isEmpty()) FakeVault() else FakeVault(prefs, Outcome.Ok("made-up-token"))
        val c = HaController(vault, scope, transport, Dispatchers.Unconfined, lan = lan)
        runBlocking { c.start() }
        c.session?.let { session -> scope.launch { c.watch(session) } }
        return c
    }

    private fun shot(name: String, theme: String = "nightfall", c: HaController, height: Int? = null) =
        captureRoboImage("build/shots/$name.png") { Frame(theme, height) { ScreenBody(c) {} } }

    /** The design canvas, and inside it a page of the given height in canvas units (the grey below is not the page). */
    @Composable
    private fun Frame(theme: String, height: Int? = null, content: @Composable () -> Unit) {
        val type = loadType(LocalContext.current)
        DesignCanvas(480f) {
            CompositionLocalProvider(LocalPalette provides paletteOf(theme), LocalType provides type, LocalScale provides 1f) {
                Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF5A5A5A))) {
                    val page = if (height == null) Modifier.fillMaxSize() else Modifier.fillMaxWidth().height(height.dp)
                    Box(page.background(LocalPalette.current.bg)) { content() }
                }
            }
        }
    }

    private fun HaController.tap(title: String) = activate(lines.first { it.title == title })

    @Test fun overview() = shot("overview", c = controller())

    @Test fun overviewPaper() = shot("overview-paper", "paper", controller())

    @Test fun overviewNeedsYou() = shot(
        "overview-needs-you",
        c = controller(
            states = donkey.dropLast(1) + state("input_select.house_mode", "Away", "House mode", """"options":["Home","Away","Night"]""") +
                devices.drop(2).map { it.replace(""""lock.front_door","state":"locked"""", """"lock.front_door","state":"unlocked"""") } +
                state("person.alex", "not_home", "Alex Tan") + state("person.sam", "not_home", "Sam Lee"),
            prefs = HaPrefs(address = "http://home.test:8123", pinned = listOf("script.routine_everything_off")),
        ),
    )

    @Test fun search() = shot("search", c = controller().apply { "li".forEach(::type) })

    /** The whole of the longer pages in one picture, on a screen made tall enough to hold them. */
    @Test @Config(sdk = [35], qualifiers = "w720dp-h1650dp-xhdpi")
    fun wholePages() {
        shot("whole-overview", c = controller())
        shot("whole-room", c = controller().apply { tap("Living room") })
        shot("whole-entrance-lock-question", c = controller().apply { tap("Entrance"); tap("Front door") })
        shot("whole-room-paper", "paper", controller().apply { tap("Living room") })
    }

    /** The pins row as the launcher's home shows it: three, two and one pills, on a plain background. */
    @Test fun pins() {
        val all = listOf("light.living_ceiling", "climate.bedroom", "script.routine_good_night")
        for (theme in listOf("nightfall", "paper")) for (count in 3 downTo 1) {
            val c = controller(prefs = HaPrefs(address = "http://home.test:8123", pinned = all.take(count)))
            captureRoboImage("build/shots/pins-$count${if (theme == "paper") "-paper" else ""}.png") {
                Frame(theme, 88) { Box(Modifier.padding(horizontal = 24.dp, vertical = 24.dp)) { PinsRow(c, 3) {} } }
            }
        }
    }

    @Test fun mediaAndCamera() {
        shot("camera-large", c = controller().apply { openCamera("camera.entrance") })
        shot("entrance", c = controller().apply { tap("Entrance") })
    }

    @Test fun room() = shot("room", c = controller().apply { tap("Living room") })

    @Test fun roomClimateOpen() = shot("room-climate-open", c = controller().apply { tap("Bedroom"); tap("Aircon") })

    @Test fun lockAsksFirst() = shot("lock-asks-first", c = controller().apply { tap("Entrance"); tap("Front door") })

    @Test fun settings() = shot(
        "settings",
        c = controller(prefs = HaPrefs("http://home.test:8123", "", listOf("light.study_desk"), listOf("study"))).apply { tap("Home settings") },
    )

    // ---- the wizard, page by page ----

    private val announcement = Announced(mapOf("location_name" to "Our Home"), "192.168.50.10", 8123)

    private fun home() = FakeHome().apply {
        statesBody = (donkey + devices).joinToString(",", "[", "]")
        areasBody = areas
    }

    /** A first run: nothing saved, a made up home on a made up network. */
    private fun firstRun(home: FakeHome = home(), lan: FakeLan = FakeLan(announced = listOf(announcement), endless = false)) =
        controller(prefs = HaPrefs(), server = home, lan = lan)

    /** Each wizard page twice: at the full 480 units, and at 300 as when a keyboard strip takes the bottom. */
    private fun wizardShot(name: String, c: HaController, drive: Wizard.() -> Unit = {}) {
        c.wizard?.drive()
        shot(name, c = c)
        shot("short-$name", c = c, height = SHORT)
    }

    @Test fun wizardFinding() = wizardShot("wizard-1-finding", firstRun(lan = FakeLan()))

    @Test fun wizardFoundOne() = wizardShot("wizard-1-found-one", firstRun())

    @Test fun wizardChoose() {
        val cabin = FakeHome("http://192.168.50.20:8123")
        val near = home()
        val both = Transport { if (it.url.startsWith(cabin.base)) cabin.send(it) else near.send(it) }
        val lan = FakeLan(announced = listOf(announcement, Announced(mapOf("location_name" to "Cabin"), "192.168.50.20", 8123)), endless = false)
        wizardShot("wizard-1-choose", controller(prefs = HaPrefs(), server = both, lan = lan))
    }

    @Test fun wizardNoneFound() = wizardShot("wizard-1-none-found", firstRun(lan = FakeLan(endless = false)))

    @Test fun wizardLookedHarder() = wizardShot("wizard-1-looked-harder", firstRun(lan = FakeLan(endless = false))) { lookHarder() }

    @Test fun wizardNoneFoundVpn() = wizardShot("wizard-1-none-found-vpn", firstRun(lan = FakeLan(endless = false, vpnOn = true)))

    @Test fun wizardNotOnWifi() = wizardShot("wizard-1-not-on-wifi", firstRun(lan = FakeLan(net = null, endless = false)))

    @Test fun wizardTypeAddress() = wizardShot("wizard-1-type-address", firstRun(lan = FakeLan(endless = false))) {
        activate(WizardRow.Action(WizardAction.TYPE_ADDRESS, ""))
    }

    @Test fun wizardSignIn() = wizardShot("wizard-2-sign-in", firstRun()) { enter() }

    @Test fun wizardWrongPassword() = wizardShot("wizard-2-wrong-password", firstRun()) { enter(); signIn("alex", "wrong") }

    @Test fun wizardCode() = wizardShot("wizard-2-code", firstRun(home().apply { mfaCode = "123456" })) { enter(); signIn("alex", "open sesame") }

    @Test fun wizardToken() = wizardShot("wizard-2-token", firstRun()) { enter(); activate(WizardRow.Action(WizardAction.USE_TOKEN, "")) }

    @Test fun wizardConnected() = wizardShot("wizard-3-connected", firstRun()) { enter(); signIn("alex", "open sesame") }

    @Test fun awayAddress() = controller().apply { tap("Home settings"); tap("Address when away from home") }.let { c ->
        shot("settings-away-address", c = c)
        shot("short-settings-away-address", c = c, height = SHORT)
    }

    @Test fun shortOtherPages() {
        shot("short-overview", c = controller(), height = SHORT)
        shot("short-room", c = controller().apply { tap("Living room") }, height = SHORT)
        shot("short-settings", c = controller().apply { tap("Home settings") }, height = SHORT)
        shot("short-not-connected", c = controller { HttpAnswer.Failed(Problem.UNREACHABLE) }, height = SHORT)
        shot("tiny-wizard-2-sign-in", c = firstRun().apply { wizard?.enter() }, height = TINY)
        shot("tiny-overview", c = controller(), height = TINY)
    }

    /** The sign in page with a name typed and the password shown, drawn from the same parts the wizard uses. */
    @Test fun passwordShown() = listOf(null, SHORT).forEach { height ->
        captureRoboImage("build/shots/${if (height == null) "" else "short-"}wizard-2-password-shown.png") {
            Frame("nightfall", height) {
                StepPage("Home, step 2 of 3", "Sign in to Our Home", "Use your Home Assistant name and password.", warn = false, enterHint = "Enter moves on, then signs in", onBack = {}, onClose = {}) {
                    val boxes = remember { List(2) { FocusRequester() } }
                    BigField("Name", "alex", {}, "", boxes[0], KeyboardType.Text) {}
                    BigField("Password", "open sesame", {}, "", boxes[1], KeyboardType.Password, secret = true, startShown = true) {}
                    BigButton("Sign in") {}
                    QuietRow("Use an access token instead") {}
                }
            }
        }
    }

    @Test fun notConnected() = shot("not-connected", c = controller { HttpAnswer.Failed(Problem.UNREACHABLE) })

    @Test fun plainHomeAssistant() = shot(
        "plain-home-assistant",
        c = controller(states = devices.drop(2) + state("scene.dinner", "x", "Dinner") + state("scene.movie", "x", "Movie")) { request ->
            when {
                request.url.endsWith("/api/template") -> HttpAnswer.Got(401, "")
                request.url.endsWith("/api/states") -> null
                else -> ok("[]")
            }
        },
    )
}
