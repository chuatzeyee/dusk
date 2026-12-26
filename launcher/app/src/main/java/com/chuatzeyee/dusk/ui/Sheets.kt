package com.chuatzeyee.dusk.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.unit.dp
import com.chuatzeyee.dusk.kit.LocalPalette
import com.chuatzeyee.dusk.kit.T

// The brand's motion: arrive fast and settle long, leave faster.
val ARRIVE = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
val LEAVE = CubicBezierEasing(0.7f, 0f, 0.84f, 0f)

/**
 * Shows [content] for [value] while it is not null, rising into place and sinking away. The last
 * value is kept while leaving, so the thing that was showing is what fades out.
 */
@Composable
fun <T : Any> Rising(value: T?, content: @Composable (T) -> Unit) {
    val last = remember { arrayOfNulls<Any>(1) }
    if (value != null) last[0] = value
    AnimatedVisibility(
        value != null,
        enter = fadeIn(tween(220, easing = ARRIVE)) + slideInVertically(tween(380, easing = ARRIVE)) { it / 9 },
        exit = fadeOut(tween(130, easing = LEAVE)) + slideOutVertically(tween(170, easing = LEAVE)) { it / 9 },
    ) {
        @Suppress("UNCHECKED_CAST")
        (last[0] as T?)?.let { content(it) }
    }
}

/** One row of a sheet. [mark] true or false draws a filled or empty dot (a choice); null draws none (an action). */
class Option(val text: String, val value: String = "", val mark: Boolean? = null)

/**
 * A card that rises from the bottom over whatever is behind it, listing [options]. Tap one or
 * press its number; Back or a tap outside closes it. Used for settings choices and the home menu.
 */
@Composable
fun OptionSheet(title: String, options: List<Option>, close: () -> Unit, pick: (Int) -> Unit) {
    val p = LocalPalette.current
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    BackHandler { close() }
    Box(
        Modifier.fillMaxSize().background(p.bg.copy(alpha = 0.8f)).clickable(onClickLabel = "Close") { close() }
            .focusRequester(focus).focusable().onPreviewKeyEvent { e ->
                val digit = e.utf16CodePoint.toChar().digitToIntOrNull()
                if (e.type == KeyEventType.KeyDown && digit != null && digit in 1..options.size) { pick(digit - 1); true } else false
            },
        contentAlignment = Alignment.BottomCenter,
    ) {
        val shape = RoundedCornerShape(18.dp)
        Column(
            Modifier.padding(16.dp).fillMaxWidth().background(p.panel, shape).border(1.dp, p.line, shape)
                .clickable(enabled = false) {}.padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            T(title, 13, weight = 700, line = 16)
            LazyColumn(Modifier.padding(top = 8.dp).heightIn(max = 372.dp)) {
                items(options.size) { i ->
                    val option = options[i]
                    Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Choose") { pick(i) }.padding(vertical = 1.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (option.mark != null) {
                            Box(Modifier.padding(end = 14.dp).size(12.dp).background(if (option.mark) p.ink else Color.Transparent, CircleShape)
                                .border(1.dp, if (option.mark) p.ink else p.faint, CircleShape))
                        }
                        T(option.text, 18, Modifier.weight(1f), color = if (option.mark == false) p.soft else p.ink, line = 30)
                        if (option.value.isNotEmpty()) T(option.value, 15, Modifier.padding(horizontal = 12.dp), color = p.soft, line = 30)
                        if (i < 9) T((i + 1).toString(), 12, color = p.faint, weight = 600, line = 30)
                    }
                }
            }
        }
    }
}

/** One tile of a tile sheet: an icon, a short name, and for a switch whether it is on. [value] is a soft second line. */
class Tile(val icon: String, val label: String, val value: String = "", val on: Boolean? = null)

/**
 * The long press menus: a card of icon tiles rising from the bottom, four to a row. A tile that
 * is a switch is filled when on. Tap one or press its number; Back or a tap outside closes it.
 */
@Composable
fun TileSheet(title: String, tiles: List<Tile>, close: () -> Unit, subtitle: String = "", pick: (Int) -> Unit) {
    val p = LocalPalette.current
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    BackHandler { close() }
    Box(
        Modifier.fillMaxSize().background(p.bg.copy(alpha = 0.8f)).clickable(onClickLabel = "Close") { close() }
            .focusRequester(focus).focusable().onPreviewKeyEvent { e ->
                val digit = e.utf16CodePoint.toChar().digitToIntOrNull()
                if (e.type == KeyEventType.KeyDown && digit != null && digit in 1..tiles.size) { pick(digit - 1); true } else false
            },
        contentAlignment = Alignment.BottomCenter,
    ) {
        val shape = RoundedCornerShape(22.dp)
        Column(
            Modifier.padding(16.dp).fillMaxWidth().background(p.panel, shape).border(1.dp, p.line, shape)
                .clickable(enabled = false) {}.padding(horizontal = 14.dp, vertical = 16.dp),
        ) {
            T(title, if (subtitle.isEmpty()) 13 else 26, Modifier.padding(start = 6.dp), weight = if (subtitle.isEmpty()) 700 else 400,
                family = if (subtitle.isEmpty()) com.chuatzeyee.dusk.kit.LocalType.current.sans else com.chuatzeyee.dusk.kit.LocalType.current.canela,
                line = if (subtitle.isEmpty()) 16 else 32)
            if (subtitle.isNotEmpty()) T(subtitle, 13, Modifier.padding(start = 6.dp), color = p.soft, line = 18)
            Column(Modifier.padding(top = 12.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) {
                tiles.chunked(4).forEachIndexed { r, row ->
                    Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                        row.forEachIndexed { c, tile ->
                            val i = r * 4 + c
                            val filled = tile.on == true
                            Column(
                                Modifier.weight(1f).clickable(onClickLabel = tile.label) { pick(i) }.padding(vertical = 2.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Box(
                                    Modifier.size(54.dp).background(if (filled) p.ink else p.bg.copy(alpha = 0.6f), CircleShape)
                                        .border(1.dp, if (filled) p.ink else p.line, CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) { Glyph(tile.icon, if (filled) p.bg else p.ink, size = 24.dp) }
                                T(tile.label, 12, Modifier.padding(top = 6.dp), weight = 500, line = 15)
                                T(tile.value, 11, color = p.soft, line = 14)
                            }
                        }
                        repeat(4 - row.size) { Box(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}
