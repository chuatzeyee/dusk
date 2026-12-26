package com.chuatzeyee.dusk.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.sp
import com.chuatzeyee.dusk.Place
import com.chuatzeyee.dusk.validStop
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import com.chuatzeyee.dusk.kit.LocalScale
import kotlinx.coroutines.delay
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.chuatzeyee.dusk.AppEntry
import com.chuatzeyee.dusk.MAX_FAVOURITES
import com.chuatzeyee.dusk.Settings
import com.chuatzeyee.dusk.kit.LocalPalette
import com.chuatzeyee.dusk.kit.LocalType
import com.chuatzeyee.dusk.kit.Rule
import com.chuatzeyee.dusk.kit.T

/** The things settings needs the activity for: permissions, system pages, files, other screens. */
class SettingsHost(
    /** Whether a special access is already given: "lock", "unread" or "reading". */
    val granted: (String) -> Boolean,
    val wantCalendar: () -> Unit,
    val wantContacts: () -> Unit,
    val openAppInfo: () -> Unit,
    val openAccessPage: (String) -> Unit,
    val exportBackup: () -> Unit,
    val importBackup: () -> Unit,
    val isHomeApp: () -> Boolean,
    val makeHomeApp: () -> Unit,
    val open: (String) -> Unit,
    val replayWalkthrough: () -> Unit,
    val version: String,
    /** Looks a place name up for the weather. */
    val searchPlaces: suspend (String) -> List<Place> = { emptyList() },
)

/** One settings page: its rows, already grouped. */
@Composable
fun SettingsScreen(s: Settings, apps: List<AppEntry>, update: ((Settings) -> Settings) -> Unit, host: SettingsHost, start: String = "main", openChoice: String? = null) {
    var current by remember { mutableStateOf(start) }
    val page = current
    val parent = when {
        page.startsWith("assign:") -> "shortcuts"
        page == "addFavourite" -> "favourites"
        page in listOf("favourites", "reader", "place", "buses") -> "home"
        page == "hidden" -> "apps"
        page == "shortcuts" -> "keys"
        page.startsWith("help:") -> if (start.startsWith("help:")) "main" else "system"
        else -> "main"
    }
    BackHandler(page != "main") { current = parent }
    val byKey = apps.associateBy { it.key }
    val ctx = SettingsContext(s, byKey, update, host) { current = it }
    val inset = Modifier.screenInsets(s)
    // Going deeper slides in from the right, coming back from the left.
    AnimatedContent(
        page, label = "settings page",
        transitionSpec = {
            val forward = depth(targetState) >= depth(initialState)
            (fadeIn(tween(240, easing = ARRIVE)) + slideInHorizontally(tween(360, easing = ARRIVE)) { if (forward) it / 8 else -it / 8 }) togetherWith
                fadeOut(tween(110, easing = LEAVE))
        },
    ) { page ->
    when {
        page == "main" -> CategoriesPage(ctx, inset)
        page in CATEGORIES.map { it.id } -> CATEGORIES.first { it.id == page }.let { GroupsPage(it.name, it.groups(ctx), inset, openChoice) }
        page == "favourites" -> FavouritesPage(s, byKey, update, inset) { current = "addFavourite" }
        page == "addFavourite" -> AppPicker("Pin to home", s.visible(apps).filter { it.key !in s.favourites }, s) { app ->
            update { it.copy(favourites = it.favourites + app.key) }; current = "favourites"
        }
        page == "hidden" -> GroupsPage("Hidden apps", listOf(Group(if (s.hidden.none { it in byKey }) "Nothing is hidden" else "Tap an app to show it again",
            s.hidden.mapNotNull { byKey[it] }.map { app -> Item(s.nameOf(app), "Show") { update { it.copy(hidden = it.hidden - app.key) } } })), inset)
        page == "reader" -> AppPicker("Which app counts as reading", s.visible(apps), s) { app ->
            update { it.copy(readerPkg = app.pkg) }; current = "home"
        }
        page == "place" -> PlacePage(s, host, inset) { place ->
            update { it.copy(weatherPlace = place.name, weatherLat = place.lat, weatherLon = place.lon) }; current = "home"
        }
        page == "buses" -> BusStopsPage(s, update, inset)
        page == "shortcuts" -> ShortcutsPage(s, byKey, update, inset) { current = "assign:$it" }
        page.startsWith("assign:") -> AppPicker("Hold ${page.last().uppercase()} to open", s.visible(apps), s) { app ->
            update { it.copy(shortcuts = it.shortcuts + (page.last().toString() to app.key)) }; current = "shortcuts"
        }
        page.startsWith("help:") -> AccessHelpPage(page.removePrefix("help:"), host, inset)
        else -> CategoriesPage(ctx, inset)
    }
    }
}

/** How far down the settings tree a page sits, to pick the direction of its transition. */
private fun depth(page: String) = when {
    page == "main" -> 0
    page in CATEGORIES.map { it.id } -> 1
    page.startsWith("assign:") || page == "addFavourite" -> 3
    else -> 2
}

@Composable
private fun CategoriesPage(ctx: SettingsContext, inset: Modifier) = Page("Settings", "Make it yours", inset) {
    val p = LocalPalette.current
    LazyColumn(Modifier.padding(top = 10.dp)) {
        items(CATEGORIES) { category ->
            Rule()
            Row(Modifier.fillMaxWidth().clickable { ctx.go(category.id) }.padding(vertical = 9.dp), Arrangement.SpaceBetween) {
                T(category.name, 24, family = LocalType.current.canela, line = 30, tracking = -0.016f)
                T(category.summary, 13, Modifier.padding(start = 16.dp, top = 9.dp), color = p.soft, line = 18)
            }
        }
        item { Box(Modifier.size(24.dp)) }
    }
}

@Composable
internal fun GroupsPage(title: String, groups: List<Group>, inset: Modifier, openChoice: String? = null) {
    val p = LocalPalette.current
    // Held by name: the rows are rebuilt with fresh values after every change.
    var choosing by remember { mutableStateOf(openChoice) }
    Box {
        Page("Settings", title, inset) {
            LazyColumn(Modifier.padding(top = 4.dp)) {
                groups.forEach { group ->
                    if (group.title != null) item { T(group.title, 12, Modifier.padding(top = 18.dp, bottom = 6.dp), color = p.faint, weight = 600, line = 16, tracking = 0.04f, maxLines = 2) }
                    else item { Box(Modifier.size(10.dp)) }
                    items(group.items) { ItemRow(it) { choosing = it.name } }
                }
                item { Box(Modifier.size(28.dp)) }
            }
        }
        // The list a choice opens: every option at once, the current one marked.
        Rising(groups.flatMap { it.items }.firstOrNull { it.name == choosing && it.options != null }) { item ->
            OptionSheet(item.name, item.options.orEmpty().mapIndexed { i, text -> Option(text, mark = i == item.selected) }, { choosing = null }) { i ->
                item.onPick?.invoke(i); choosing = null
            }
        }
    }
}

/** A row says what kind it is at a glance: a switch, a value with a caret that opens a list, or a plain link. */
@Composable
internal fun ItemRow(item: Item, choose: () -> Unit = {}) {
    val p = LocalPalette.current
    Rule()
    Row(
        Modifier.fillMaxWidth().clickable(onClickLabel = when { item.on != null -> "Switch"; item.options != null -> "Choose"; else -> "Open" }) {
            if (item.options != null) choose() else item.onClick()
        }.padding(vertical = 3.dp),
        Arrangement.SpaceBetween, Alignment.CenterVertically,
    ) {
        T(item.name, 16, Modifier.weight(1f), line = 30)
        when {
            item.on != null -> Switch(item.on)
            item.options != null -> {
                T(item.value, 16, Modifier.padding(start = 12.dp), color = p.soft, line = 30)
                Canvas(Modifier.padding(start = 8.dp).size(width = 9.dp, height = 5.dp)) {
                    val stroke = 1.4.dp.toPx()
                    drawLine(p.soft, Offset(0f, 0f), Offset(size.width / 2, size.height), stroke, StrokeCap.Round)
                    drawLine(p.soft, Offset(size.width / 2, size.height), Offset(size.width, 0f), stroke, StrokeCap.Round)
                }
            }
            else -> T(item.value, 16, Modifier.padding(start = 12.dp), color = p.soft, line = 30)
        }
    }
}

/** A plain switch: a filled pill with the dot on the right when on, an outlined one with the dot on the left when off. */
@Composable
private fun Switch(on: Boolean) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(50)
    Box(
        Modifier.size(width = 38.dp, height = 22.dp).background(if (on) p.ink else Color.Transparent, shape).border(1.dp, if (on) p.ink else p.faint, shape).padding(3.dp)
            .semantics { contentDescription = if (on) "On" else "Off" },
        contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
    ) { Box(Modifier.size(14.dp).background(if (on) p.bg else p.faint, CircleShape)) }
}

@Composable
private fun FavouritesPage(s: Settings, byKey: Map<String, AppEntry>, update: ((Settings) -> Settings) -> Unit, inset: Modifier, add: () -> Unit) =
    Page("Settings", "Favourites", inset) {
        val p = LocalPalette.current
        val shown = s.favourites.filter { it in byKey }
        T("Up to $MAX_FAVOURITES. Tap a name to move it up.", 13, Modifier.padding(top = 6.dp), color = p.soft, line = 18)
        LazyColumn(Modifier.padding(top = 12.dp)) {
            items(shown, key = { it }) { key ->
                Rule()
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), Arrangement.SpaceBetween) {
                    T(s.nameOf(byKey.getValue(key)), 16, Modifier.weight(1f).clickable(onClickLabel = "Move up") {
                        update { st ->
                            val i = st.favourites.indexOf(key)
                            if (i <= 0) st else st.copy(favourites = st.favourites.toMutableList().apply { add(i - 1, removeAt(i)) })
                        }
                    }, line = 30)
                    T("Remove", 16, Modifier.clickable { update { it.copy(favourites = it.favourites - key) } }, color = p.soft, line = 30)
                }
            }
            if (shown.size < MAX_FAVOURITES) item { ItemRow(Item("Add an app", "Choose", onClick = add)) }
        }
    }

private class Help(val title: String, val why: String, val settingName: String)

private val HELP = mapOf(
    "lock" to Help("Lock by gesture", "Locking the screen from a gesture needs an accessibility service. Dusk's one reads nothing on screen.", "Accessibility, then Dusk gestures"),
    "unread" to Help("Notification access", "The unread count and the music controls both need notification access. Dusk counts notifications and follows what is playing, nothing more.", "Notification access, then Dusk"),
    "reading" to Help("Reading time", "Showing today's reading time needs usage access. Dusk only reads the time for your reader app.", "Usage access, then Dusk"),
)

/**
 * Android blocks these three for apps installed from a file until the user lifts the block in
 * App info. Walk them through it rather than dropping them on a greyed out switch.
 */
@Composable
private fun AccessHelpPage(kind: String, host: SettingsHost, inset: Modifier) {
    val help = HELP[kind] ?: return
    val p = LocalPalette.current
    Page("Settings", help.title, inset) {
        LazyColumn(Modifier.padding(top = 10.dp)) {
            item {
                Column {
                    T(help.why, 16, color = p.soft, line = 23, maxLines = 4)
                    if (host.granted(kind)) T("This is already on.", 16, Modifier.padding(top = 12.dp), line = 23)
                    else {
                        T("If Android says the setting is restricted", 12, Modifier.padding(top = 18.dp, bottom = 6.dp), color = p.faint, weight = 600, line = 16, tracking = 0.04f)
                        T("1. Open app info below.\n2. Tap the three dots at the top right and choose Allow restricted settings.\n3. Come back and open the setting.", 16, line = 24, maxLines = 6)
                        Box(Modifier.size(14.dp))
                        ItemRow(Item("Open app info", "Step 1", onClick = host.openAppInfo))
                    }
                    ItemRow(Item("Open the setting", help.settingName) { host.openAccessPage(kind) })
                    Rule()
                }
            }
        }
    }
}

/** Type a town or city, pick it from what is found. The weather is fetched for that place; the phone's location is never read. */
@Composable
private fun PlacePage(s: Settings, host: SettingsHost, inset: Modifier, pick: (Place) -> Unit) = Page("Settings", "Weather place", inset) {
    val p = LocalPalette.current
    var field by remember { mutableStateOf(TextFieldValue(s.weatherPlace, TextRange(0, s.weatherPlace.length))) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    // Search a moment after typing stops, so each letter does not cost a request.
    val found by produceState(emptyList<Place>(), field.text) {
        value = emptyList()
        if (field.text.trim().length >= 2) { delay(450); value = host.searchPlaces(field.text) }
    }
    T("Type a town or city.", 13, Modifier.padding(top = 6.dp), color = p.soft, line = 18)
    BasicTextField(
        field, { field = it }, Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 8.dp).focusRequester(focus),
        singleLine = true, cursorBrush = SolidColor(p.accent),
        textStyle = TextStyle(color = p.ink, fontFamily = LocalType.current.sans, fontSize = (22 * LocalScale.current).sp),
    )
    LazyColumn {
        items(found) { place -> ItemRow(Item(place.name, place.detail) { pick(place) }) }
        if (found.isEmpty() && field.text.trim().length >= 2) item { T("Nothing found yet", 14, Modifier.padding(top = 10.dp), color = p.soft, line = 20) }
    }
}

/** Bus stops to watch: type the five digit code printed on the stop's pole, then Enter. Up to three. */
@Composable
private fun BusStopsPage(s: Settings, update: ((Settings) -> Settings) -> Unit, inset: Modifier) = Page("Settings", "Bus stops", inset) {
    val p = LocalPalette.current
    var field by remember { mutableStateOf(TextFieldValue("")) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val full = s.busStops.size >= 3
    fun add() {
        val code = field.text.trim()
        if (validStop(code) && !full) { update { it.copy(busStops = (it.busStops + code).distinct()) }; field = TextFieldValue("") }
    }
    T(if (full) "Three stops is the most. Remove one to add another." else "Type the five digit code on the bus stop pole, then Enter.", 13,
        Modifier.padding(top = 6.dp), color = p.soft, line = 18, maxLines = 2)
    BasicTextField(
        field, { v -> field = v.copy(text = v.text.filter(Char::isDigit).take(5)) },
        Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 8.dp).focusRequester(focus).onPreviewKeyEvent { e ->
            if (e.type == KeyEventType.KeyDown && (e.key == Key.Enter || e.key == Key.NumPadEnter)) { add(); true } else false
        },
        singleLine = true, cursorBrush = SolidColor(p.accent),
        textStyle = TextStyle(color = p.ink, fontFamily = LocalType.current.mono, fontSize = (26 * LocalScale.current).sp),
    )
    if (validStop(field.text.trim()) && !full) ItemRow(Item("Add stop ${field.text.trim()}", "Add") { add() })
    LazyColumn {
        items(s.busStops) { stop -> ItemRow(Item("Stop $stop", "Remove") { update { it.copy(busStops = it.busStops - stop) } }) }
    }
}
