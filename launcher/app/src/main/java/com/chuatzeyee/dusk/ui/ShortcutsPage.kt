package com.chuatzeyee.dusk.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.chuatzeyee.dusk.AppEntry
import com.chuatzeyee.dusk.Settings
import com.chuatzeyee.dusk.kit.LocalPalette
import com.chuatzeyee.dusk.kit.T

private val KEY_ROWS = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")

/** The keyboard as dots: filled keys have an app. Tap a filled key to clear it, an empty one to assign. */
@Composable
internal fun ShortcutsPage(s: Settings, byKey: Map<String, AppEntry>, update: ((Settings) -> Settings) -> Unit, inset: Modifier, assign: (Char) -> Unit) =
    Page("Key shortcuts", "Hold a key", inset) {
        val p = LocalPalette.current
        val set = s.shortcuts.filterValues { it in byKey }
        T("On the home screen, hold a filled key to open its app.", 13, Modifier.padding(top = 4.dp), color = p.soft, line = 18)
        Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            KEY_ROWS.forEachIndexed { row, letters ->
                Row(Modifier.padding(start = (row * 19).dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    letters.forEach { c ->
                        val on = c.toString() in set
                        Box(
                            Modifier.size(36.dp).background(if (on) p.ink else Color.Transparent, CircleShape).border(1.dp, if (on) p.ink else p.line, CircleShape)
                                .clickable(onClickLabel = if (on) "Clear ${c.uppercase()}" else "Assign ${c.uppercase()}") {
                                    if (on) update { it.copy(shortcuts = it.shortcuts - c.toString()) } else assign(c)
                                },
                            contentAlignment = Alignment.Center,
                        ) { T(c.uppercase(), 13, color = if (on) p.bg else p.faint, weight = 600, line = 16) }
                    }
                }
            }
        }
        LazyColumn(Modifier.padding(top = 16.dp)) {
            items(set.toSortedMap().entries.toList()) { (letter, key) ->
                Row {
                    T(letter.uppercase(), 13, Modifier.padding(end = 14.dp), color = p.faint, weight = 600, line = 30)
                    T(s.nameOf(byKey.getValue(key)), 16, line = 30)
                }
            }
        }
    }
