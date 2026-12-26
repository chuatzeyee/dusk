package com.chuatzeyee.dusk.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.exp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chuatzeyee.dusk.AppEntry
import com.chuatzeyee.dusk.kit.LocalPalette
import com.chuatzeyee.dusk.kit.LocalScale
import com.chuatzeyee.dusk.kit.LocalType
import com.chuatzeyee.dusk.MAX_FAVOURITES
import com.chuatzeyee.dusk.Settings
import com.chuatzeyee.dusk.kit.T

fun Settings.nameOf(app: AppEntry) = renames[app.key] ?: app.label

/** Apps the lists show: not hidden, by the name the user sees. */
fun Settings.visible(apps: List<AppEntry>) = apps.filter { it.key !in hidden }.sortedBy { nameOf(it).lowercase() }

class AppActions(
    val open: (String) -> Unit,
    val info: (String) -> Unit,
    val uninstall: (String) -> Unit,
    val update: ((Settings) -> Settings) -> Unit,
    val icon: (String) -> ImageBitmap?,
)

/** First letter for the section an app files under; anything that is not a letter goes under "#". */
fun sectionOf(name: String): String = name.firstOrNull()?.uppercaseChar()?.takeIf { it.isLetter() }?.toString() ?: "#"

/** Apps grouped by first letter, sections in order with "#" last. */
fun sections(names: List<Pair<AppEntry, String>>): List<Pair<String, List<AppEntry>>> =
    names.groupBy({ sectionOf(it.second) }, { it.first }).toList().sortedBy { (letter, _) -> if (letter == "#") "\uFFFF" else letter }

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppsScreen(all: List<AppEntry>, settings: Settings, actions: AppActions, loupeAt: Float? = null) {
    val p = LocalPalette.current
    val type = LocalType.current
    val apps = settings.visible(all)
    val grouped = remember(apps, settings.renames) { sections(apps.map { it to settings.nameOf(it) }) }
    var menuFor by remember { mutableStateOf<String?>(null) }

    Box(Modifier.fillMaxSize().background(p.bg).screenInsets(settings)) {
        Column(Modifier.padding(start = 24.dp, top = 20.dp, end = 24.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                T("All apps", 13, weight = 700, line = 16)
                T(apps.size.toString(), 13, color = p.soft, line = 16)
            }
            T("Type to search. Hold an app for more.", 13, Modifier.padding(top = 4.dp), color = p.soft, line = 18)
            // Where each section starts in the list, so the index can jump straight to it.
            val starts = remember(grouped, settings.appColumns) {
                var at = 0
                grouped.associate { (letter, group) -> (letter to at).also { at += (group.size + settings.appColumns - 1) / settings.appColumns } }
            }
            val list = rememberLazyListState()
            val scope = rememberCoroutineScope()
            Row(Modifier.padding(top = 6.dp)) {
            LazyColumn(Modifier.weight(1f), state = list) {
                grouped.forEach { (letter, group) ->
                    val rows = group.chunked(settings.appColumns)
                    items(rows.size, key = { i -> rows[i].first().key }) { i ->
                        // The section letter stands in a gutter beside its first row, so one-app sections cost one row, not two.
                        Row(Modifier.padding(top = if (i == 0) 10.dp else 0.dp), verticalAlignment = Alignment.CenterVertically) {
                            T(if (i == 0) letter else "", 22, Modifier.width(34.dp), color = p.faint, family = type.canelaThin, weight = 200, line = 36)
                            rows[i].forEach { app ->
                                Row(
                                    Modifier.weight(1f).combinedClickable(
                                        onLongClickLabel = "More", onLongClick = { menuFor = app.key }, onClickLabel = "Open",
                                    ) { actions.open(app.key) },
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (settings.showIcons) {
                                        // Loaded off the main thread: fetching and drawing an icon is too slow for a scrolling list.
                                        val icon by produceState<ImageBitmap?>(null, app.key) { value = withContext(Dispatchers.IO) { actions.icon(app.key) } }
                                        icon?.let { Image(it, null, Modifier.padding(end = 10.dp).size(22.dp)) }
                                    }
                                    T(settings.nameOf(app) + if (app.work) ", work" else "", 17, Modifier.padding(end = 12.dp), line = 36)
                                }
                            }
                            repeat(settings.appColumns - rows[i].size) { Box(Modifier.weight(1f)) }
                        }
                    }
                }
                item { Box(Modifier.size(24.dp)) }
            }
            AlphabetIndex(starts.keys, loupeAt) { letter -> jumpTarget(letter, starts)?.let { scope.launch { list.scrollToItem(it) } } }
            }
        }
        Rising(all.firstOrNull { it.key == menuFor }) { app -> AppMenu(app, settings, actions) { menuFor = null } }
    }
}

val INDEX_LETTERS = ('A'..'Z').map { it.toString() } + "#"

/** The list position for an index letter: its own section, or the next one that has apps, or the last. */
fun jumpTarget(letter: String, starts: Map<String, Int>): Int? {
    if (starts.isEmpty()) return null
    val from = INDEX_LETTERS.indexOf(letter).coerceAtLeast(0)
    return INDEX_LETTERS.drop(from).firstNotNullOfOrNull { starts[it] } ?: starts.values.max()
}

/**
 * The A to Z strip down the right edge. It stays put while the list scrolls. Touch or drag along it
 * and the letters under the finger swell like a loupe, a large copy of the letter shows beside it,
 * and the list jumps to that letter.
 */
@Composable
private fun AlphabetIndex(present: Set<String>, startAt: Float?, jump: (String) -> Unit) {
    val p = LocalPalette.current
    val type = LocalType.current
    var finger by remember { mutableStateOf(startAt) }            // position along the strip, in letters
    val grow by animateFloatAsState(if (finger != null) 1f else 0f, tween(180, easing = ARRIVE), label = "loupe")
    var last by remember { mutableStateOf(0f) }
    finger?.let { last = it }
    Box(Modifier.padding(start = 6.dp).width(26.dp).fillMaxHeight().padding(bottom = 16.dp)) {
        Column(
            Modifier.fillMaxSize().pointerInput(Unit) {
                fun at(y: Float): Float = (y / size.height * INDEX_LETTERS.size).coerceIn(0f, INDEX_LETTERS.size - 0.001f)
                awaitEachGesture {
                    val down = awaitFirstDown()
                    var index = -1
                    fun track(y: Float) {
                        finger = at(y)
                        val now = finger!!.toInt()
                        if (now != index) { index = now; jump(INDEX_LETTERS[now]) }
                    }
                    track(down.position.y)
                    down.consume()
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        track(change.position.y)
                        change.consume()
                    }
                    finger = null
                }
            }.semantics { contentDescription = "Jump to a letter" },
        ) {
            INDEX_LETTERS.forEachIndexed { i, letter ->
                // The loupe: letters near the finger grow and lean out to the left, falling off over about two letters.
                val distance = abs(i + 0.5f - last)
                val bulge = grow * exp(-(distance * distance) / 1.1f)
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    T(
                        letter, 10,
                        Modifier.graphicsLayer {
                            scaleX = 1f + 1.3f * bulge; scaleY = 1f + 1.3f * bulge
                            translationX = -18.dp.toPx() * bulge
                        },
                        color = if (letter in present) p.ink else p.faint, weight = if (bulge > 0.6f) 700 else 600, line = 12,
                    )
                }
            }
        }
        // The big copy of the letter under the finger, beside the strip and level with it.
        if (grow > 0.01f) {
            val letter = INDEX_LETTERS[last.toInt().coerceIn(0, INDEX_LETTERS.lastIndex)]
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val y = maxHeight * (last / INDEX_LETTERS.size) - 30.dp
                Box(
                    Modifier.offset(x = (-78).dp, y = y.coerceIn(0.dp, maxHeight - 60.dp)).requiredSize(60.dp)
                        .graphicsLayer { alpha = grow; scaleX = 0.8f + 0.2f * grow; scaleY = 0.8f + 0.2f * grow }
                        .background(p.panel, CircleShape).border(1.dp, p.line, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { T(letter, 32, family = type.canelaThin, weight = 200, line = 36) }
            }
        }
    }
}

/** Pads for the status bar only when the user keeps it showing. */
fun Modifier.screenInsets(settings: Settings): Modifier = if (settings.hideStatusBar) this else systemBarsPadding()

/** The long press menu: rename, hide, pin, key, info, uninstall. */
@Composable
internal fun AppMenu(app: AppEntry, settings: Settings, actions: AppActions, close: () -> Unit) {
    val p = LocalPalette.current
    var mode by remember { mutableStateOf("menu") }
    val pinned = app.key in settings.favourites
    val letter = settings.shortcuts.entries.firstOrNull { it.value == app.key }?.key
    // Back closes the rename or key step first, then the menu, before the activity's own handler goes home.
    BackHandler { if (mode != "menu") mode = "menu" else close() }
    if (mode == "menu") {
        // The actions as icon tiles; renaming and choosing a key open their own page below.
        val tiles = listOf<Pair<Tile, () -> Unit>>(
            Tile("pencil", "Rename") to { mode = "rename" },
            when {
                pinned -> Tile("pin", "Unpin", "On home", on = true) to { actions.update { it.copy(favourites = it.favourites - app.key) }; close() }
                settings.favourites.size >= MAX_FAVOURITES -> Tile("pin", "Home full", "$MAX_FAVOURITES pinned") to { close() }
                else -> Tile("pin", "Pin", "To home") to { actions.update { it.copy(favourites = it.favourites + app.key) }; close() }
            },
            Tile("keycap", "Key", letter?.uppercase() ?: "None", on = letter != null) to { mode = "key" },
            Tile("eyeoff", "Hide") to { actions.update { it.copy(hidden = it.hidden + app.key, favourites = it.favourites - app.key) }; close() },
            Tile("info", "App info") to { actions.info(app.key); close() },
            Tile("trash", "Uninstall") to { actions.uninstall(app.key); close() },
        )
        TileSheet(settings.nameOf(app), tiles.map { it.first }, close, subtitle = if (app.work) "Work app" else "App") { tiles[it].second() }
        return
    }
    Box(Modifier.fillMaxSize().background(p.bg.copy(alpha = 0.96f)).clickable(onClickLabel = "Close") { close() }) {
        Column(Modifier.padding(start = 24.dp, top = 20.dp, end = 24.dp)) {
            T(settings.nameOf(app), 40, Modifier.padding(top = 6.dp), family = LocalType.current.canelaThin, weight = 200, line = 44, tracking = -0.015f)
            when (mode) {
                "rename" -> RenameField(settings.nameOf(app)) { name ->
                    actions.update { s ->
                        if (name.isBlank() || name == app.label) s.copy(renames = s.renames - app.key)
                        else s.copy(renames = s.renames + (app.key to name.trim().take(40)))
                    }
                    close()
                }
                else -> {
                    KeyCapture { c ->
                        actions.update { s -> s.copy(shortcuts = s.shortcuts.filterValues { it != app.key } + (c.toString() to app.key)) }
                        close()
                    }
                    if (letter != null) T("Clear the key, now ${letter.uppercase()}", 18,
                        Modifier.padding(top = 14.dp).clickable { actions.update { it.copy(shortcuts = it.shortcuts - letter) }; close() }, line = 30)
                }
            }
        }
    }
}

@Composable
private fun RenameField(current: String, done: (String) -> Unit) {
    val p = LocalPalette.current
    var field by remember { mutableStateOf(TextFieldValue(current, TextRange(0, current.length))) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    T("New name, then Enter. Empty puts the old name back.", 13, Modifier.padding(top = 12.dp), color = p.soft, line = 18, maxLines = 2)
    BasicTextField(
        field, { field = it },
        Modifier.fillMaxWidth().padding(top = 8.dp).focusRequester(focus).onPreviewKeyEvent { e ->
            if (e.type == KeyEventType.KeyDown && (e.key == Key.Enter || e.key == Key.NumPadEnter)) { done(field.text); true } else false
        },
        singleLine = true, cursorBrush = SolidColor(p.accent),
        textStyle = TextStyle(color = p.ink, fontFamily = LocalType.current.sans, fontSize = (20 * LocalScale.current).sp),
    )
}

/** Waits for one letter key. */
@Composable
fun KeyCapture(onLetter: (Char) -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    T(
        "Press a letter on the keyboard", 18,
        Modifier.padding(top = 16.dp).focusRequester(focus).focusable().onPreviewKeyEvent { e ->
            val c = e.utf16CodePoint.toChar().lowercaseChar()
            if (e.type == KeyEventType.KeyDown && c in 'a'..'z') { onLetter(c); true } else false
        },
        color = LocalPalette.current.accent, line = 30,
    )
}

/** A plain list to choose one app from. */
@Composable
fun AppPicker(title: String, apps: List<AppEntry>, settings: Settings, onPick: (AppEntry) -> Unit) {
    Column(Modifier.fillMaxSize().background(LocalPalette.current.bg).screenInsets(settings).padding(start = 24.dp, top = 20.dp, end = 24.dp)) {
        T(title, 13, weight = 700, line = 16)
        LazyColumn(Modifier.padding(top = 12.dp)) {
            items(apps, key = { it.key }) { app ->
                T(settings.nameOf(app) + if (app.work) ", work" else "", 17, Modifier.fillMaxWidth().clickable { onPick(app) }, line = 36)
            }
        }
    }
}
