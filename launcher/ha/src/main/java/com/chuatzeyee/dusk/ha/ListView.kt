package com.chuatzeyee.dusk.ha

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.chuatzeyee.dusk.kit.LocalPalette
import com.chuatzeyee.dusk.kit.LocalType
import com.chuatzeyee.dusk.kit.Rule
import com.chuatzeyee.dusk.kit.T

// Sizes are the mockup's, on the 480 wide design canvas.
internal val MARGIN = 24.dp
internal val ROW_INSET = 8.dp
private val ROW_HEIGHT = 31.dp

/**
 * Every list view of the screen. The top row (label, Back, Close) stays put. Under it the headline, the sentence and
 * the rows are one list that scrolls, so nothing is out of reach on a short screen. The figures sit along the
 * bottom margin when the page is tall enough, and at the end of the list when it is not: they never cover rows.
 */
@Composable
internal fun ListView(c: HaController, onBack: () -> Unit, onClose: () -> Unit) {
    val header = c.header
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val roomy = maxHeight >= ROOMY
        Column(Modifier.fillMaxSize().padding(bottom = if (roomy) 22.dp else 0.dp)) {
            TopRow(header.label, header.corner, onBack = onBack.takeIf { c.canGoBack }, onClose = onClose)
            Rows(c, Modifier.weight(1f), footerInside = !roomy)
            if (roomy) Footer(c, MARGIN)
        }
    }
}

/** From this height up the figures get their own strip at the bottom. */
internal val ROOMY = 380.dp

/** The headline (or what was typed) and the sentence under it: the first thing in the list. */
@Composable
internal fun Intro(c: HaController, largest: Int = 60) {
    val p = LocalPalette.current
    Column(Modifier.padding(start = ROW_INSET, end = ROW_INSET, bottom = 10.dp)) {
        if (c.query.isNotEmpty()) Typed(c.query) else Headline(c.header.headline, largest)
        val sentence = c.notice ?: c.header.sentence
        if (sentence.isNotEmpty()) {
            T(sentence, 15, Modifier.padding(top = 6.dp), color = if (c.notice != null) p.ink else p.soft, line = 21, maxLines = 3)
        }
    }
}

@Composable
private fun Headline(text: String, largest: Int) {
    val size = headlineSize(text).coerceAtMost(largest)
    T(
        text, size, Modifier.padding(top = LABEL_GAP), family = LocalType.current.canelaThin,
        line = (size * 1.06f).toInt(), tracking = -0.02f, maxLines = 2,
    )
}

/** What the user typed, in the headline's place, with the accent cursor of the launcher's own search. */
@Composable
private fun Typed(query: String) {
    Row(Modifier.padding(top = LABEL_GAP).semantics { contentDescription = "Filter $query" }, verticalAlignment = Alignment.CenterVertically) {
        T(query, 48, Modifier.weight(1f, fill = false), family = LocalType.current.canelaThin, line = 51, tracking = -0.02f)
        Box(Modifier.padding(start = 3.dp).width(2.dp).height(40.dp).background(LocalPalette.current.accent))
    }
}

@Composable
private fun Rows(c: HaController, modifier: Modifier, footerInside: Boolean) {
    val rows = c.rows
    val highlighted = c.lines.getOrNull(c.highlight)?.key
    val state = rememberLazyListState()
    LaunchedEffect(c.query, c.page) { state.scrollToItem(0) }
    LaunchedEffect(highlighted) {
        val index = rows.indexOfFirst { it.key == highlighted }
        val visible = state.layoutInfo.visibleItemsInfo
        val fully = visible.any { it.index == index + 1 && it.offset >= 0 && it.offset + it.size <= state.layoutInfo.viewportEndOffset }
        // The intro is the first item of the list, so a row sits one place further down than in [rows].
        if (index >= 0 && !fully) state.animateScrollToItem(index)
    }
    LazyColumn(modifier, state, contentPadding = PaddingValues(horizontal = MARGIN - ROW_INSET)) {
        item(key = "\u0000intro") { Intro(c) }
        items(rows, key = { it.key }) { row ->
            when (row) {
                is Head -> T(row.label, 11, Modifier.padding(start = ROW_INSET, top = 12.dp, bottom = 4.dp), color = LocalPalette.current.soft, line = 14)
                is Line -> {
                    val open = c.opened?.takeIf { it.key == row.key }
                    LineRow(
                        line = row,
                        highlighted = row.key == highlighted,
                        controls = if (open != null) c.openControls else emptyList(),
                        chosen = open?.index ?: -1,
                        onTap = { c.activate(row) },
                        onHold = { c.more(row) },
                        onControl = c::chooseControl,
                    )
                }
            }
        }
        if (footerInside) item(key = "\u0000figures") { Box(Modifier.padding(bottom = 16.dp)) { Footer(c, ROW_INSET) } }
    }
}

@Composable
private fun LineRow(
    line: Line,
    highlighted: Boolean,
    controls: List<Control>,
    chosen: Int,
    onTap: () -> Unit,
    onHold: () -> Unit,
    onControl: (Int) -> Unit,
) {
    val p = LocalPalette.current
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
            .background(if (highlighted) p.panel else Color.Transparent)
            .combinedClickable(onLongClickLabel = "More choices", onLongClick = onHold, onClick = onTap)
            .padding(horizontal = ROW_INSET),
    ) {
        Rule()
        Row(Modifier.fillMaxWidth().height(ROW_HEIGHT), verticalAlignment = Alignment.CenterVertically) {
            if (line.urgent) Box(Modifier.padding(end = 8.dp).size(7.dp).background(p.accent, CircleShape))
            T(line.title, 16, Modifier.weight(1f), line = 22)
            if (line.value.isNotEmpty()) {
                T(line.value, 15, Modifier.padding(start = 12.dp).widthIn(max = 210.dp), color = if (line.lit) p.ink else p.soft, line = 22)
            }
        }
        if (controls.isNotEmpty()) Controls(controls, chosen, onControl)
    }
}

/** The words under an open row. Each has its number, so a key picks it; the one Enter would pick is in full ink. */
@Composable
private fun Controls(controls: List<Control>, chosen: Int, onControl: (Int) -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), Arrangement.spacedBy(22.dp)) {
        controls.forEachIndexed { index, control ->
            Row(
                Modifier.defaultMinSize(minHeight = TOUCH).clickable(onClickLabel = control.label) { onControl(index) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                T((index + 1).toString(), 12, Modifier.padding(end = 6.dp), color = p.faint, family = LocalType.current.mono, weight = 200, line = 16)
                T(control.label, 15, color = if (index == chosen) p.ink else p.soft, weight = if (index == chosen) 600 else 400, line = 22)
            }
        }
    }
}

/** Mono figures on the bottom margin, and one soft hint on the right about what the keys do here. */
@Composable
internal fun Footer(c: HaController, side: androidx.compose.ui.unit.Dp) {
    val p = LocalPalette.current
    val figures = c.snapshot?.let(::figures).orEmpty()
    val hint = when {
        c.opened != null -> "Pick with a number,\nBack to leave it"
        c.query.isNotEmpty() -> "Enter acts,\nBack clears"
        c.snapshot == null -> ""
        else -> "Type to find anything,\nhold a row to pin or hide"
    }
    Row(Modifier.fillMaxWidth().padding(start = side, end = side, top = 12.dp), verticalAlignment = Alignment.Bottom) {
        Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            figures.forEach { figure ->
                Column(Modifier.semantics(mergeDescendants = true) { contentDescription = "${figure.label} ${figure.value}" }) {
                    T(figure.label, 11, color = p.soft, line = 14)
                    T(
                        figure.value, 24, Modifier.padding(top = 3.dp), family = LocalType.current.mono, weight = 200, line = 24,
                        tracking = -0.04f, features = "ss04",
                    )
                }
            }
        }
        Spacer(Modifier.weight(1f))
        if (hint.isNotEmpty()) FooterHint(hint)
    }
}

@Composable
private fun FooterHint(hint: String) {
    Column(horizontalAlignment = Alignment.End) {
        hint.split('\n').forEach { T(it, 13, color = LocalPalette.current.soft, line = 18) }
    }
}
