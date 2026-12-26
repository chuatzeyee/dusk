package com.chuatzeyee.deck.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chuatzeyee.deck.core.Question

private val PANEL_RADIUS = 16.dp
private val ROW_RADIUS = 10.dp
private val NUMBER_WIDTH = 18.dp
/** Fix round 1: a disabled option row (an answer already in flight) now dims instead of looking
 * identical but inert. */
private const val DISABLED_ALPHA = 0.5f

/** The panel never grows past this fraction of the screen height (brief: "≈45%") - beyond that it
 * scrolls internally ([verticalScroll] below) so a long question/options list never pushes the key
 * row off screen (Review Focus #5). */
private const val PANEL_MAX_HEIGHT_FRACTION = 0.45f

/**
 * The live question panel, sitting under the terminal when the selected session has one: a
 * [DeckColors.Plane] panel, the question in Canela, one row per option (`n  label`, the number in
 * orange, no badge box), the first option's row on [DeckColors.Lift]. Purely presentational -
 * [onAnswer] (index into [Question.options]) drives [com.chuatzeyee.deck.core.Sender.answer]; any
 * [com.chuatzeyee.deck.core.AnswerResult.Refused] is the caller's job to surface. [enabled] is
 * false while an answer is already in flight, so a double tap can't send a second one.
 */
@Composable
fun QuestionBar(question: Question, enabled: Boolean, onAnswer: (Int) -> Unit, modifier: Modifier = Modifier) {
    val maxHeight = (LocalConfiguration.current.screenHeightDp * PANEL_MAX_HEIGHT_FRACTION).dp
    Column(
        modifier = modifier
            .padding(horizontal = 12.dp)
            .clip(RoundedCornerShape(PANEL_RADIUS))
            .background(DeckColors.Plane)
            .heightIn(max = maxHeight)
            .verticalScroll(rememberScrollState())
            .padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 10.dp),
    ) {
        Text(
            text = question.title,
            color = DeckColors.Ink,
            fontFamily = LocalDeckFonts.current.serif,
            fontSize = 18.sp,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        question.options.forEachIndexed { index, option ->
            QuestionOptionRow(index = index, option = option, enabled = enabled, onClick = { onAnswer(index) })
        }
    }
}

@Composable
private fun QuestionOptionRow(index: Int, option: String, enabled: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .clip(RoundedCornerShape(ROW_RADIUS))
            .background(if (index == 0) DeckColors.Lift else Color.Transparent)
            .clickable(enabled = enabled, onClick = onClick, role = Role.Button)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Text(
            text = "${index + 1}",
            color = DeckColors.Orange,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.width(NUMBER_WIDTH),
        )
        Text(text = option, color = DeckColors.Ink)
    }
}
