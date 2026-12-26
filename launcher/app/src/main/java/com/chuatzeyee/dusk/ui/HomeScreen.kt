package com.chuatzeyee.dusk.ui

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.produceState
import com.chuatzeyee.dusk.Bus
import com.chuatzeyee.dusk.Nowcast
import com.chuatzeyee.dusk.busLine
import com.chuatzeyee.dusk.countdown
import com.chuatzeyee.dusk.hoursMinutes
import com.chuatzeyee.dusk.Forecast
import com.chuatzeyee.dusk.HousePins
import com.chuatzeyee.dusk.airWords
import com.chuatzeyee.dusk.degrees
import com.chuatzeyee.dusk.kit.Rule
import com.chuatzeyee.dusk.skyIcon
import com.chuatzeyee.dusk.skyWords
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.foundation.Image
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import com.chuatzeyee.dusk.statusIcons
import com.chuatzeyee.dusk.Playing
import com.chuatzeyee.dusk.kit.Palette
import com.chuatzeyee.dusk.kit.HomeLine
import com.chuatzeyee.dusk.Headline
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.remember
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.border
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.chuatzeyee.dusk.kit.FULL_LINE
import com.chuatzeyee.dusk.kit.LocalScale
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.chuatzeyee.dusk.AppEntry
import com.chuatzeyee.dusk.kit.LocalPalette
import com.chuatzeyee.dusk.kit.LocalType
import com.chuatzeyee.dusk.SceneCanvas
import com.chuatzeyee.dusk.Settings
import com.chuatzeyee.dusk.Status
import com.chuatzeyee.dusk.kit.T
import com.chuatzeyee.dusk.scene.SCENES
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

private val THIRD = 176.dp
private val MARGIN = 24.dp
private val SCENE_TEAL = Color(0xFF6FE6C4)
private const val TICKER_ITEMS = 14
private const val MIN_FAVOURITE = 16
private const val MAX_LINES = 5
/** The lines that open a sheet of their own when tapped. */
private val SHEETS = setOf("timer", "rain", "bus", "notes", "calendar")
private val TIMER_MINUTES = listOf(1, 3, 5, 10, 15, 25, 45, 60)
private const val SWIPE_PX = 120f
private const val TWO_FINGER_TAP_MS = 300L

/** What the home screen shows and what it can ask the activity to do. */
class HomeState(
    val settings: Settings,
    val apps: Map<String, AppEntry>,
    val status: Status,
    val unread: Int?,
    val now: Long,
    val sceneRunning: Boolean,
    /** Lines offered by the Sessions and Home Assistant screens, by home line id. */
    val extra: Map<String, HomeLine?> = emptyMap(),
    val headlines: List<Headline> = emptyList(),
    /** False when the phone asks for no animation: the ticker then shows its first headline, still. */
    val motion: Boolean = false,
    val playing: Playing? = null,
    val playingIcon: ImageBitmap? = null,
    val weather: Forecast? = null,
    val rain: Nowcast? = null,
    val buses: Map<String, List<Bus>> = emptyMap(),
    val torchOn: Boolean = false,
)

class HomeActions(
    val openApp: (String) -> Unit,
    val gesture: (String) -> Unit,
    val openClock: () -> Unit,
    val openCalendar: () -> Unit,
    val openSettings: () -> Unit,
    val openLine: (String) -> Unit,
    val openNews: () -> Unit,
    val update: ((Settings) -> Settings) -> Unit,
    /** Opens settings at a page, for example "addFavourite". */
    val openSettingsAt: (String) -> Unit,
    val run: (String) -> Unit,
    val apps: AppActions,
    /** A status icon was tapped: open the place that switches it. */
    val openStatus: (String) -> Unit = {},
    /** "toggle", "next" or "previous". */
    val media: (String) -> Unit = {},
)

fun timeText(at: Long, clock24: Boolean): String =
    SimpleDateFormat(if (clock24) "HH:mm" else "h:mm", Locale.getDefault()).format(Date(at))

/** The scene for this moment: the chosen one, or the whole set spread over the day when rotating. */
fun sceneFor(settings: Settings, now: Long) =
    if (settings.rotateScenes) SCENES[Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY) * SCENES.size / 24]
    else SCENES.firstOrNull { it.name == settings.scene } ?: SCENES.first()

private fun sceneInk(s: Settings, p: Palette) = when {
    !p.dark -> p.sceneInk
    s.sceneTint == "ivory" -> p.soft
    s.sceneTint == "sage" -> p.cool
    else -> p.sceneInk
}

private fun gamma(s: Settings) = when (s.sceneBrightness) { "soft" -> 0.55f; "bright" -> 0.28f; else -> 0.38f }

private fun cellWidth(s: Settings) = when (s.sceneDetail) { "fine" -> 4.4.dp; "bold" -> 7.dp; else -> 5.5.dp }

@Composable
fun HomeScreen(state: HomeState, actions: HomeActions, openMenu: String? = null) {
    val p = LocalPalette.current
    val s = state.settings
    val twoFingers = remember { BooleanArray(1) }   // shared by the swipe and two finger tap detectors
    var menu by remember { mutableStateOf(openMenu?.takeIf { it == "home" || it == "background" }) }   // "home", "background", or null
    var appMenu by remember { mutableStateOf<String?>(null) }    // the favourite whose menu is open
    var weatherOpen by remember { mutableStateOf(openMenu == "weather") }
    var sheet by remember { mutableStateOf(openMenu?.takeIf { it in SHEETS }) }      // one of SHEETS, or null
    BoxWithConstraints(Modifier.fillMaxSize().background(p.bg).homeGestures(actions, twoFingers) { menu = "home" }) {
        val full = maxWidth
        val third = s.sceneOn && s.sceneLayout == "third"
        if (s.sceneOn) {
            val scene = sceneFor(s, state.now)
            // On Night the cool tone is the wall's own bright teal, so the aurora and the rain read as light.
            val scenePalette = remember(p, s.sceneTint) { p.copy(sceneInk = sceneInk(s, p), cool = if (p.dark) SCENE_TEAL else p.cool) }
            // Third shows the right hand slice of the same full width scene.
            Box(
                Modifier.align(Alignment.CenterEnd).fillMaxHeight()
                    .then(if (third) Modifier.width(THIRD).clipToBounds() else Modifier.fillMaxSize()),
            ) {
                SceneCanvas(
                    scene, scenePalette, state.sceneRunning, s.sceneFps, cellWidth(s), gamma(s),
                    Modifier.fillMaxHeight().wrapContentWidth(Alignment.End, unbounded = true).requiredWidth(full),
                )
            }
            if (!third) Box(
                Modifier.fillMaxSize().background(
                    Brush.horizontalGradient(
                        0f to p.bg.copy(alpha = s.shade),
                        0.46f to p.bg.copy(alpha = 0.94f * s.shade),
                        0.72f to p.bg.copy(alpha = 0.2f * s.shade),
                        1f to p.bg.copy(alpha = 0f),
                    ),
                ),
            )
        }
        Column(
            Modifier.fillMaxSize().then(if (s.hideStatusBar) Modifier else Modifier.systemBarsPadding())
                .padding(start = MARGIN, top = 20.dp, end = if (third) THIRD + 16.dp else MARGIN, bottom = 18.dp),
        ) {
            Header(state, actions)
            LiveLines(state, actions) { id -> if (id == "weather") weatherOpen = true else sheet = id }
            Favourites(state, actions, Modifier.weight(1f)) { appMenu = it }
            if (s.homePins) HousePins(3, Modifier.padding(top = 10.dp)) { actions.openLine("house") }
            Footer(state)
            // One strip along the bottom edge at a time: while something plays the player takes the ticker's place,
            // docked as in a music app, so the favourites above keep their room.
            val showPlayer = s.music && state.playing != null
            if (showPlayer) MusicDock(state.playing!!, state.playingIcon, state.motion, actions.media)
            else if (s.ticker && state.headlines.isNotEmpty()) Ticker(state.headlines, s.tickerSpeed, state.motion, actions.openNews, Modifier.padding(top = 14.dp))
        }
        Rising(menu) { which ->
            if (which == "weather") Unit
            else if (which == "background") BackgroundSheet(s, actions.update) { menu = null }
            else HomeMenu(s, state.torchOn, actions, { menu = null }, { menu = null; sheet = "timer" }) { menu = "background" }
        }
        Rising(state.apps[appMenu]) { app -> AppMenu(app, s, actions.apps) { appMenu = null } }
        Rising(state.weather.takeIf { weatherOpen }) { forecast -> WeatherSheet(forecast, s) { weatherOpen = false } }
        Rising(sheet) { which -> GlanceSheet(which, state, actions) { sheet = null } }
    }
}

/**
 * The live scene as a quiet backdrop for welcome and setup pages: the whole picture, shaded harder
 * than on home so a page full of text stays easy to read, clearest in the lower right.
 */
@Composable
fun SceneBackdrop(s: Settings, now: Long, running: Boolean) {
    val p = LocalPalette.current
    val scenePalette = remember(p, s.sceneTint) { p.copy(sceneInk = sceneInk(s, p), cool = if (p.dark) SCENE_TEAL else p.cool) }
    Box(Modifier.fillMaxSize()) {
        SceneCanvas(sceneFor(s, now), scenePalette, running, s.sceneFps, cellWidth(s), gamma(s), Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.linearGradient(
            0f to p.bg.copy(alpha = 0.94f), 0.55f to p.bg.copy(alpha = 0.86f), 1f to p.bg.copy(alpha = 0.5f),
            start = Offset.Zero, end = Offset.Infinite,
        )))
    }
}

/** Stands in for the hidden status bar: small icons at the top right, only for what is worth knowing. Tap one to change it. */
@Composable
private fun StatusIcons(state: HomeState, actions: HomeActions) {
    val p = LocalPalette.current
    val s = state.settings
    val icons = statusIcons(state.status.system, s.statusItems) { timeText(it, s.clock24) }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        icons.forEach { icon ->
            Row(
                Modifier.clickable(onClickLabel = "Change") { actions.openStatus(icon.id) }.semantics(mergeDescendants = true) { contentDescription = icon.label },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Glyph(icon.kind, p.soft, size = 16.dp)
                if (icon.text.isNotEmpty()) T(icon.text, 11, Modifier.padding(start = 3.dp), color = p.soft, weight = 500, line = 16)
            }
        }
    }
}

/**
 * The player, docked along the bottom edge: the app's icon, the title over the artist, and
 * previous, pause and next. A hairline along its top shows how far through the track it is.
 * Tap the title side to open the app that is playing. Shown only while something plays.
 */
@Composable
private fun MusicDock(playing: Playing, icon: ImageBitmap?, moving: Boolean, send: (String) -> Unit) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(16.dp)
    val now by produceState(SystemClock.elapsedRealtime(), playing, moving) {
        while (moving) { value = SystemClock.elapsedRealtime(); delay(1000) }
    }
    Column(Modifier.padding(top = 12.dp).fillMaxWidth().clip(shape).background(p.panel.copy(alpha = 0.94f)).border(1.dp, p.line, shape)) {
        val progress = playing.progress(now)
        Box(Modifier.fillMaxWidth().height(2.dp).background(p.line)) {
            if (progress != null) Box(Modifier.fillMaxWidth(progress).height(2.dp).background(p.ink))
        }
        Row(Modifier.height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).fillMaxHeight().clickable(onClickLabel = "Open the app that is playing") { send("open") }.padding(start = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(32.dp).clip(RoundedCornerShape(9.dp)).background(p.bg), contentAlignment = Alignment.Center) {
                    if (icon != null) Image(icon, null, Modifier.size(32.dp)) else Glyph("play", p.soft, size = 14.dp)
                }
                Column(Modifier.padding(start = 10.dp, end = 6.dp)) {
                    T(playing.title, 14, weight = 500, line = 18)
                    if (playing.artist.isNotEmpty()) T(playing.artist, 12, color = p.soft, line = 16)
                }
            }
            listOf("previous" to "Previous", "pause" to "Pause", "next" to "Next").forEach { (kind, label) ->
                Box(
                    Modifier.size(40.dp).clip(CircleShape).clickable(onClickLabel = label) { send(if (kind == "pause") "toggle" else kind) }
                        .semantics { contentDescription = label },
                    contentAlignment = Alignment.Center,
                ) { Glyph(kind, p.ink, size = if (kind == "pause") 20.dp else 17.dp) }
            }
            Box(Modifier.size(6.dp))
        }
    }
}

/** The card behind a glance line: timer lengths, the notes list, bus arrivals, the agenda, the rain forecast. */
@Composable
private fun GlanceSheet(which: String, state: HomeState, actions: HomeActions, close: () -> Unit) {
    val s = state.settings
    when (which) {
        "timer" -> if (s.timerEndsAt > 0) OptionSheet("Timer", listOf(Option("Stop showing it"), Option("Open the clock's timers")), close) { i ->
            actions.run(if (i == 0) "timer:stop" else "timers"); close()
        } else OptionSheet("Start a timer", TIMER_MINUTES.map { Option(if (it == 60) "1 hour" else "$it min") }, close) { i -> actions.run("timer:${TIMER_MINUTES[i]}"); close() }
        "notes" -> if (s.notes.isEmpty()) close() else OptionSheet("Notes. Tap one when it is done", s.notes.map { Option(it, "Done") }, close) { i ->
            actions.update { it.copy(notes = it.notes.filterIndexed { k, _ -> k != i }) }
            if (s.notes.size <= 1) close()
        }
        "bus" -> OptionSheet("Buses", s.busStops.flatMap { stop ->
            listOf(Option("Stop $stop", "")) + state.buses[stop].orEmpty().take(6).map { Option("Bus ${it.no}", if (it.minutes == 0) "Now" else "${it.minutes} min") }
        }.ifEmpty { listOf(Option("No arrivals to show")) }, close) { close() }
        "calendar" -> OptionSheet("Coming up", state.status.agenda.map { e ->
            val day = if (android.text.format.DateUtils.isToday(e.begin)) "" else "Tomorrow, "
            Option(e.title, day + if (e.allDay) "All day" else timeText(e.begin, s.clock24))
        } + Option("Open the calendar"), close) { i -> if (i == state.status.agenda.size) actions.openCalendar(); close() }
        "rain" -> state.rain?.let { r -> OptionSheet(r.area, listOf(Option(r.text, if (r.until.isEmpty()) "" else "Until ${r.until}"), Option("Open the forecast")), close) { close() } } ?: close()
        else -> close()
    }
}

/** The forecast, opened from the weather line: now, the next hours, and the days ahead. */
@Composable
private fun WeatherSheet(f: Forecast, s: Settings, close: () -> Unit) {
    val p = LocalPalette.current
    val type = LocalType.current
    BackHandler { close() }
    Box(Modifier.fillMaxSize().background(p.bg.copy(alpha = 0.8f)).clickable(onClickLabel = "Close") { close() }, contentAlignment = Alignment.BottomCenter) {
        val shape = RoundedCornerShape(22.dp)
        Column(
            Modifier.padding(16.dp).fillMaxWidth().background(p.panel, shape).border(1.dp, p.line, shape).clickable(enabled = false) {}
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            T(s.weatherPlace.ifEmpty { "Weather" }, 13, weight = 700, line = 16)
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Glyph(skyIcon(f.code, f.isDay), p.ink, size = 40.dp)
                T(degrees(f.temp, s.fahrenheit), 54, Modifier.padding(start = 12.dp), family = type.canelaThin, weight = 200, line = 56)
                Column(Modifier.padding(start = 14.dp)) {
                    T(skyWords(f.code), 18, line = 24)
                    T("Feels ${degrees(f.feels, s.fahrenheit)}, humidity ${f.humidity} percent", 13, color = p.soft, line = 18)
                    if (f.pm25 != null) T(airWords(f.pm25), 13, color = p.soft, line = 18)
                }
            }
            if (f.hours.isNotEmpty()) {
                Rule(Modifier.padding(top = 12.dp, bottom = 10.dp))
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                    f.hours.take(6).forEach { h ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            T(h.time, 11, color = p.soft, line = 14)
                            Glyph(skyIcon(h.code), p.ink, Modifier.padding(vertical = 5.dp), size = 20.dp)
                            T(degrees(h.temp, s.fahrenheit), 14, family = type.mono, weight = 200, line = 16, features = "ss04")
                            T(if (h.rain >= 20) "${h.rain}" else "", 10, color = p.cool, weight = 600, line = 13)
                        }
                    }
                }
            }
            if (f.days.size > 1) {
                Rule(Modifier.padding(top = 8.dp, bottom = 6.dp))
                f.days.drop(1).take(4).forEach { d ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 1.dp), verticalAlignment = Alignment.CenterVertically) {
                        T(dayName(d.date), 14, Modifier.weight(1f), line = 24)
                        if (d.rain >= 20) T("${d.rain} percent rain", 12, Modifier.padding(end = 12.dp), color = p.soft, line = 24)
                        Glyph(skyIcon(d.code), p.ink, Modifier.padding(end = 12.dp), size = 18.dp)
                        T("${degrees(d.min, s.fahrenheit)} to ${degrees(d.max, s.fahrenheit)}", 14, color = p.soft, family = type.mono, weight = 200, line = 24, features = "ss04")
                    }
                }
            }
        }
    }
}

/** "2026-12-27" as "Sunday". A date that will not parse is shown as it came. */
private fun dayName(date: String): String = runCatching {
    SimpleDateFormat("EEEE", Locale.getDefault()).format(SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(date)!!)
}.getOrDefault(date)

/** Mono numerals, with the colon of a time pulled in: it sits in a full cell, which reads as a gap. */
@Composable
private fun MonoFigure(text: String, size: Int, modifier: Modifier = Modifier, mono: Boolean = true) {
    val type = LocalType.current
    val colon = text.indexOf(':')
    BasicText(
        buildAnnotatedString {
            append(text)
            if (mono && colon > 0) addStyle(SpanStyle(letterSpacing = (-0.24f).em), colon - 1, colon + 1)
        },
        modifier, maxLines = 1,
        style = TextStyle(
            color = LocalPalette.current.ink, fontSize = (size * LocalScale.current).sp, lineHeight = (size * LocalScale.current).sp,
            fontFamily = if (mono) type.mono else type.canelaThin, fontWeight = FontWeight(200),
            letterSpacing = (if (mono) -0.04f else -0.015f).em, fontFeatureSettings = "ss04", lineHeightStyle = FULL_LINE,
        ),
    )
}

@Composable
private fun Header(state: HomeState, actions: HomeActions) {
    val type = LocalType.current
    val s = state.settings
    // Beside a scene window there is less room: with a full row of icons the date goes to its short form.
    val crowded = s.sceneOn && s.sceneLayout == "third" && statusIcons(state.status.system, s.statusItems) { "" }.size > 3
    val date = SimpleDateFormat(if (s.longDate && !crowded) "EEEE, d MMM" else "EEE, d MMM", Locale.getDefault()).format(Date(state.now))
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.Top) {
        T(date, 13, Modifier.weight(1f).clickable(onClickLabel = "Open calendar") { actions.openCalendar() }, weight = 700, line = 16)
        StatusIcons(state, actions)
    }
    MonoFigure(
        timeText(state.now, s.clock24), s.clockSize,
        Modifier.padding(top = 2.dp).offset(x = (-4).dp).clickable(onClickLabel = "Open clock") { actions.openClock() }, s.clockMono,
    )
}

private class Line(val id: String, val text: String, val urgent: Boolean, val icon: String? = null)

/** The first line that has something to say is set large; the rest sit under it, softer. Only an urgent line earns the dot. */
@Composable
private fun LiveLines(state: HomeState, actions: HomeActions, openSheet: (String) -> Unit) {
    val p = LocalPalette.current
    val st = state.status
    val s = state.settings
    // A running timer counts down by the second; nothing else on home needs a faster clock than the minute.
    val tick by produceState(System.currentTimeMillis(), s.timerEndsAt, state.motion) {
        while (s.timerEndsAt > 0 && state.motion) { value = System.currentTimeMillis(); delay(1000) }
    }
    val chosen = s.homeLines.mapNotNull { id ->
        when (id) {
            "weather" -> state.weather?.takeIf { s.weather }?.let {
                Line(id, "${degrees(it.temp, s.fahrenheit)}, ${skyWords(it.code).lowercase()}", false, skyIcon(it.code, it.isDay))
            }
            "reading" -> st.readingMinutes?.let { Line(id, "${st.readerLabel ?: "Reading"}, $it min today", false) }
            "calendar" -> st.nextAt?.let { Line(id, "${st.nextTitle}, ${timeText(it, s.clock24)}", false, "calendar") }
            else -> state.extra[id]?.let { Line(id, it.text, it.urgent) }
        }
    }
    // The glance lines appear only while they have something to say: a timer first, then rain on the way.
    val timer = s.timerEndsAt.takeIf { it > 0 }?.let { Line("timer", if (it > tick) "Timer, ${countdown(it, tick)}" else "Timer done", it <= tick, "timer") }
    val rain = state.rain?.takeIf { s.weather && s.rainAlerts && it.wet }?.let {
        Line("rain", if (it.until.isEmpty()) it.text else "${it.text.lowercase().replaceFirstChar { c -> c.uppercase() }} before ${it.until}", true, "rain")
    }
    val bus = s.busStops.firstNotNullOfOrNull { busLine(state.buses[it].orEmpty()) }?.let { Line("bus", it, false, "bus") }
    val note = s.notes.firstOrNull()?.let { Line("notes", if (s.notes.size > 1) "$it, and ${s.notes.size - 1} more" else it, false, "note") }
    val lines = (listOfNotNull(timer, rain) + chosen.sortedByDescending { it.urgent } + listOfNotNull(bus, note)).take(MAX_LINES)
    if (lines.isEmpty()) return
    Spacer(Modifier.height(14.dp))
    lines.forEachIndexed { i, line ->
        val open = Modifier.clickable(onClickLabel = "Open") {
            if (line.id in SHEETS || line.id == "weather" || (line.id == "calendar" && st.agenda.isNotEmpty())) openSheet(line.id) else actions.openLine(line.id)
        }
        if (i == 0) Row(open, verticalAlignment = Alignment.CenterVertically) {
            // An urgent line with an icon wears the accent on its icon; one without gets the dot.
            if (line.urgent && line.icon == null) Box(Modifier.padding(end = 8.dp).size(8.dp).background(p.accent, CircleShape))
            if (line.icon != null) Glyph(line.icon, if (line.urgent) p.accent else p.ink, Modifier.padding(end = 8.dp), size = 20.dp)
            T(line.text, 20, line = 26, tracking = -0.01f)
        } else Row(open.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            if (line.urgent && line.icon == null) Box(Modifier.padding(end = 7.dp).size(6.dp).background(p.accent, CircleShape))
            if (line.icon != null) Glyph(line.icon, if (line.urgent) p.accent else p.soft, Modifier.padding(end = 6.dp), size = 16.dp)
            T(line.text, 15, color = if (line.urgent) p.ink else p.soft, line = 21)
        }
    }
}

/** Favourites take whatever height is left, and never spill: they go to two columns, then drop the last ones. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Favourites(state: HomeState, actions: HomeActions, modifier: Modifier, openMenu: (String) -> Unit) {
    val p = LocalPalette.current
    val type = LocalType.current
    val s = state.settings
    // An uninstalled favourite simply is not in the app map, so it drops out here.
    val favourites = s.favourites.mapNotNull { state.apps[it] }
    BoxWithConstraints(modifier.fillMaxWidth().padding(top = 22.dp)) {
        if (favourites.isEmpty()) {
            T("Swipe up for all apps.\nHold an app to pin it here.", 15, color = p.soft, line = 22, maxLines = 3)
            return@BoxWithConstraints
        }
        // Fit, in order: one column, two columns, smaller words, and only then drop the last ones.
        val scale = LocalScale.current
        val columns = if (s.favouriteColumns == 2 || favourites.size * (s.favouriteSize + 10) * scale > maxHeight.value) 2 else 1
        val rows = (favourites.size + columns - 1) / columns
        val size = minOf(s.favouriteSize, (maxHeight.value / scale / rows).toInt() - 10).coerceAtLeast(MIN_FAVOURITE)
        val perColumn = minOf(rows, (maxHeight.value / ((size + 10) * scale)).toInt().coerceAtLeast(1))
        Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            favourites.take(perColumn * columns).chunked(perColumn).forEach { column ->
                Column {
                    column.forEach { app ->
                        T(
                            s.renames[app.key] ?: app.label, size,
                            Modifier.combinedClickable(onLongClickLabel = "More", onLongClick = { openMenu(app.key) }, onClickLabel = "Open") { actions.openApp(app.key) },
                            family = type.canela, line = size + 10, tracking = -0.016f,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Footer(state: HomeState) {
    val st = state.status
    val figures = state.settings.footer.mapNotNull { id ->
        when (id) {
            "battery" -> st.battery?.let { (if (st.system.charging) "Charging" else "Battery") to it.toString() }
            "unread" -> state.unread?.let { "Unread" to it.toString() }
            "next" -> st.nextAt?.let { "Next" to timeText(it, state.settings.clock24) }
            "screen" -> st.screenMinutes?.let { "Screen" to hoursMinutes(it) }
            else -> null
        }
    }
    Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
        figures.forEach { (label, value) ->
            Column(Modifier.semantics(mergeDescendants = true) { contentDescription = "$label $value" }) {
                T(label, 11, color = LocalPalette.current.soft, line = 14)
                MonoFigure(value, 24, Modifier.padding(top = 3.dp))
            }
        }
    }
}

/** The news ticker: one pill along the bottom, headlines drifting through it, as on the TV wall. */
@Composable
private fun Ticker(headlines: List<Headline>, speed: Int, moving: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(50)
    Box(
        modifier.fillMaxWidth().height(30.dp).clip(shape).background(p.panel.copy(alpha = 0.9f)).border(1.dp, p.line, shape)
            .clickable(onClickLabel = "Open headlines") { onClick() }.padding(horizontal = 14.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            if (moving) Modifier.basicMarquee(iterations = Int.MAX_VALUE, repeatDelayMillis = 0, initialDelayMillis = 600, velocity = speed.dp) else Modifier,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            headlines.take(TICKER_ITEMS).forEach {
                T(it.source.uppercase(), 9, Modifier.padding(end = 8.dp), color = p.faint, weight = 700, line = 14, tracking = 0.08f)
                T(it.title, 13, Modifier.padding(end = 32.dp), line = 18)
            }
        }
    }
}

/** What holding the home screen offers: the things people change most, then the way into everything else. */
@Composable
private fun HomeMenu(s: Settings, torchOn: Boolean, actions: HomeActions, close: () -> Unit, openTimer: () -> Unit, openBackground: () -> Unit) {
    val tiles = listOf<Pair<Tile, () -> Unit>>(
        Tile("image", "Background", if (s.sceneOn) s.scene else "None") to openBackground,
        Tile("plus", "Add apps", "${s.favourites.size} pinned") to { close(); actions.openSettingsAt("addFavourite") },
        Tile("list", "Arrange") to { close(); actions.openSettingsAt("favourites") },
        Tile("layout", "Size", if (s.sceneLayout == "third") "Third" else "Full") to
            { actions.update { it.copy(sceneLayout = if (it.sceneLayout == "third") "full" else "third") } },
        Tile("news", "News", if (s.ticker) "On" else "Off", on = s.ticker) to { actions.update { it.copy(ticker = !it.ticker) } },
        Tile("torch", "Torch", if (torchOn) "On" else "Off", on = torchOn) to { actions.run("torch") },
        Tile("timer", "Timer", if (s.timerEndsAt > 0) "Running" else "") to openTimer,
        Tile("sliders", "Quick settings") to { close(); actions.run("quick") },
        Tile("grid", "All apps") to { close(); actions.run("apps") },
        Tile("gear", "Settings") to { close(); actions.openSettings() },
    )
    TileSheet("Home screen", tiles.map { it.first }, close) { tiles[it].second() }
}

/**
 * Every scene as a small picture of itself, three to a row, with "Through the day" and "None" at
 * the end. Tapping one changes the home screen behind the sheet at once, so it can be judged in
 * place; the sheet stays open until Back or a tap outside.
 */
@Composable
private fun BackgroundSheet(s: Settings, update: ((Settings) -> Settings) -> Unit, close: () -> Unit) {
    val p = LocalPalette.current
    val scenePalette = remember(p, s.sceneTint) { p.copy(sceneInk = sceneInk(s, p), cool = if (p.dark) SCENE_TEAL else p.cool) }
    BackHandler { close() }
    Box(Modifier.fillMaxSize().background(p.bg.copy(alpha = 0.8f)).clickable(onClickLabel = "Close") { close() }, contentAlignment = Alignment.BottomCenter) {
        val shape = RoundedCornerShape(22.dp)
        Column(
            Modifier.padding(16.dp).fillMaxWidth().background(p.panel, shape).border(1.dp, p.line, shape).clickable(enabled = false) {}
                .padding(start = 14.dp, end = 14.dp, top = 16.dp, bottom = 6.dp),
        ) {
            T("Background", 13, Modifier.padding(start = 4.dp), weight = 700, line = 16)
            val tiles = SCENES.map { it.name } + listOf(THROUGH_DAY, NO_SCENE)
            LazyVerticalGrid(
                GridCells.Fixed(3), Modifier.padding(top = 10.dp).heightIn(max = 388.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(tiles.size, key = { tiles[it] }) { i ->
                    val name = tiles[i]
                    val scene = SCENES.getOrNull(i)
                    val chosen = when (name) {
                        NO_SCENE -> !s.sceneOn
                        THROUGH_DAY -> s.sceneOn && s.rotateScenes
                        else -> s.sceneOn && !s.rotateScenes && s.scene == name
                    }
                    val thumb = RoundedCornerShape(12.dp)
                    Column(
                        Modifier.clickable(onClickLabel = "Use $name") {
                            update {
                                when (name) {
                                    NO_SCENE -> it.copy(sceneOn = false)
                                    THROUGH_DAY -> it.copy(sceneOn = true, rotateScenes = true)
                                    else -> it.copy(sceneOn = true, rotateScenes = false, scene = name)
                                }
                            }
                        }.semantics { contentDescription = if (chosen) "$name, showing" else name },
                    ) {
                        BoxWithConstraints(
                            Modifier.fillMaxWidth().aspectRatio(1.25f).clip(thumb).background(p.bg)
                                .border(if (chosen) 2.dp else 1.dp, if (chosen) p.ink else p.line, thumb),
                            contentAlignment = Alignment.Center,
                        ) {
                            when {
                                // A still of the scene itself, drawn small: about sixty characters across.
                                scene != null -> SceneCanvas(scene, scenePalette, false, 1, maxWidth / 60, gamma(s), Modifier.fillMaxSize())
                                name == THROUGH_DAY -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Glyph("sun", p.ink, size = 22.dp); Glyph("moon", p.ink, size = 22.dp) }
                                else -> Glyph("eyeoff", p.soft, size = 24.dp)
                            }
                            if (chosen) Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(10.dp).background(p.ink, CircleShape))
                        }
                        T(name, 12, Modifier.padding(top = 5.dp, start = 2.dp), weight = if (chosen) 700 else 500, line = 15)
                        T(scene?.credit.orEmpty(), 10, Modifier.padding(start = 2.dp), color = p.faint, line = 13)
                    }
                }
            }
        }
    }
}

private const val THROUGH_DAY = "Through the day"
private const val NO_SCENE = "None"

/** Swipes, double tap, long press (the home menu, so there is always a way in to settings) and two finger tap. */
private fun Modifier.homeGestures(actions: HomeActions, twoFingers: BooleanArray, openMenu: () -> Unit): Modifier = this
    .pointerInput(actions) {
        detectTapGestures(onDoubleTap = { actions.gesture("doubleTap") }, onLongPress = { openMenu() })
    }
    .pointerInput(actions) {
        var x = 0f
        var y = 0f
        detectDragGestures(
            onDragStart = { x = 0f; y = 0f },
            onDragEnd = {
                if (twoFingers[0]) return@detectDragGestures      // a two finger touch is never also a swipe
                // One swipe, one direction: whichever axis the finger travelled further along.
                when {
                    abs(y) >= abs(x) && abs(y) > SWIPE_PX -> actions.gesture(if (y < 0) "swipeUp" else "swipeDown")
                    abs(x) > abs(y) && abs(x) > SWIPE_PX -> actions.gesture(if (x < 0) "swipeLeft" else "swipeRight")
                }
            },
        ) { _, drag -> x += drag.x; y += drag.y }
    }
    .pointerInput(actions) {
        awaitEachGesture {
            val first = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var most = 1
            twoFingers[0] = false
            var last = first.uptimeMillis
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                most = maxOf(most, event.changes.count { it.pressed })
                if (most >= 2) twoFingers[0] = true
                last = event.changes.maxOf { it.uptimeMillis }
                if (event.changes.none { it.pressed }) break
            }
            if (most == 2 && last - first.uptimeMillis < TWO_FINGER_TAP_MS) actions.gesture("twoFingerTap")
        }
    }
