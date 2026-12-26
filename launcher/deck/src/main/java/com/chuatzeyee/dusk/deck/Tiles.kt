package com.chuatzeyee.dusk.deck

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.chuatzeyee.dusk.kit.LocalPalette
import com.chuatzeyee.dusk.kit.LocalType
import com.chuatzeyee.dusk.kit.T

internal val TILE = RoundedCornerShape(16.dp)
internal val GAP: Dp = 8.dp

/** A key's letter or digit as a small quiet badge in a tile's corner. */
@Composable
internal fun KeyBadge(key: String) {
    if (key.isEmpty()) return
    val p = LocalPalette.current
    Box(Modifier.size(20.dp).border(1.dp, p.line, CircleShape), contentAlignment = Alignment.Center) {
        T(key, 10, color = p.faint, weight = 700, line = 12)
    }
}

/** An icon in a soft round seat, tinted with its own colour. */
@Composable
internal fun Seat(glyph: Glyph, tint: Color, size: Dp = 32.dp) {
    Box(Modifier.size(size).background(tint.copy(alpha = 0.14f), CircleShape), contentAlignment = Alignment.Center) {
        Icon(glyph, tint, size = size * 0.56f)
    }
}

/**
 * One tile of a grid: an icon in its seat, a title, a quiet second line, and the key that picks it.
 * [selected] draws the stronger border the launcher uses for "this one".
 */
@Composable
internal fun Tile(
    glyph: Glyph,
    title: String,
    modifier: Modifier = Modifier,
    about: String? = null,
    key: String = "",
    tint: Color = LocalPalette.current.soft,
    selected: Boolean = false,
    onClick: () -> Unit,
) {
    val p = LocalPalette.current
    Row(
        modifier
            .heightIn(min = 56.dp)
            .clip(TILE)
            .background(p.panel.copy(alpha = CARD_ALPHA))
            .border(1.dp, if (selected) p.ink.copy(alpha = 0.55f) else p.line, TILE)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Seat(glyph, tint)
        Column(Modifier.weight(1f)) {
            T(title, 15, weight = 500, line = 20, maxLines = 2)
            if (about != null) T(about, 12, color = p.soft, line = 16, maxLines = 2)
        }
        KeyBadge(key)
    }
}

/** Lays [items] out two to a row, each the same width, the last row padded with an empty cell. */
@Composable
internal fun <T> Grid(items: List<T>, modifier: Modifier = Modifier, columns: Int = 2, cell: @Composable RowScope.(index: Int, item: T) -> Unit) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(GAP)) {
        items.chunked(columns).forEachIndexed { rowIndex, row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(GAP), verticalAlignment = Alignment.Top) {
                row.forEachIndexed { i, item -> cell(rowIndex * columns + i, item) }
                repeat(columns - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
}

/** A small pill with an icon: a breadcrumb, a shortcut, a toggle. */
@Composable
internal fun Chip(text: String, modifier: Modifier = Modifier, glyph: Glyph? = null, on: Boolean = false, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(
        modifier
            .heightIn(min = TOUCH)
            .clip(CircleShape)
            .background(if (on) p.ink.copy(alpha = 0.12f) else p.panel.copy(alpha = CARD_ALPHA))
            .border(1.dp, if (on) p.ink.copy(alpha = 0.55f) else p.line, CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (glyph != null) Icon(glyph, if (on) p.ink else p.soft, size = 15.dp)
        if (text.isNotEmpty()) T(text, 13, color = if (on) p.ink else p.soft, weight = 500, line = 16)
    }
}

/** One figure of the summary strip: its icon, the number in mono, and what it counts. */
@Composable
internal fun RowScope.StatTile(glyph: Glyph, value: Int, label: String, tint: Color) {
    val p = LocalPalette.current
    Row(
        Modifier.weight(1f).clip(TILE).border(1.dp, p.line, TILE).padding(horizontal = 12.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(glyph, tint, size = 20.dp)
        Column {
            T(value.toString(), 22, color = p.ink, family = LocalType.current.mono, weight = 200, line = 24)
            T(label, 11, color = p.faint, line = 14)
        }
    }
}
