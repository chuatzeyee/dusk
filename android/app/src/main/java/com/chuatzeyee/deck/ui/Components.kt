package com.chuatzeyee.deck.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The borderless, tonal building blocks every screen (Tasks 2-4) restyles onto - see the plan's
 * "Shape and spacing": radii from 8-16dp, no outline, stroke or divider anywhere, color always
 * from [DeckColors]. [LocalDeckFonts] (provided
 * by [DeckTheme]) supplies Canela for the roles that call for it ([DeckTitle]); everything else
 * inherits Google Sans from [MaterialTheme.typography].
 */
private val PRIMARY_BUTTON_RADIUS = 9.dp
private val TILE_RADIUS = 12.dp
private val CHIP_RADIUS = 10.dp
private val TICK_SIZE = 20.dp
private val TICK_RING_STROKE = 1.5.dp

/** Filled primary action - green fill / on-green text, or orange fill when [destructive] (e.g.
 * Kill, Delete). 9dp corner radius (not a pill), per the plan. */
@Composable
fun DeckPrimaryButton(text: String, onClick: () -> Unit, enabled: Boolean = true, destructive: Boolean = false) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(PRIMARY_BUTTON_RADIUS),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (destructive) DeckColors.Orange else DeckColors.Green,
            contentColor = DeckColors.OnGreen,
        ),
    ) {
        Text(text)
    }
}

/** A plain-text, fill-less action (e.g. "Cancel", "Back"): mute text, no container, no border. */
@Composable
fun DeckTextAction(text: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, colors = ButtonDefaults.textButtonColors(contentColor = DeckColors.Mute)) {
        Text(text)
    }
}

/**
 * A borderless filled field: [containerColor] normally ([DeckColors.Plane] by default; a
 * [DeckDialog]-hosted form passes [DeckColors.Base] instead, so the field doesn't blend into the
 * dialog's own Plane surface - fix round 3, I2), [DeckColors.Lift] while focused regardless, green
 * cursor, [label] inside, always above the value (fix round 3, M10) rather than floating over the
 * placeholder/value spot when empty and unfocused. Built on [BasicTextField] +
 * [TextFieldDefaults.DecorationBox] (fix round 4, #2), not the `TextField(value: String, ...)`
 * convenience composable: that one bakes in Material's own ~56dp min height and label/value
 * padding on top of whatever container we draw around it, so the label and value never actually
 * lined up at the field's visual edges; [BasicTextField] has no such minimum, so the outer
 * [Column]'s own padding is the field's only padding, and the whole container - not just the
 * value's text bounds - is clickable to focus and (via `semantics(mergeDescendants = true)`) one
 * accessible node whose announced name includes [label]. [placeholder] renders in
 * [DeckColors.Faint] (fix round 3, M2). [error] renders in orange below the field only when
 * non-null - callers decide when that is (e.g. Task 3's `visibleError`), so an untouched empty
 * form never shows red.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeckField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    error: String?,
    modifier: Modifier = Modifier,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    singleLine: Boolean = true,
    placeholder: String? = null,
    /** Shown in mute below the field when there's no [error] to show instead. */
    supportingText: String? = null,
    containerColor: Color = DeckColors.Plane,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val focusRequester = remember { FocusRequester() }
    Column(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(CHIP_RADIUS))
                .background(if (focused) DeckColors.Lift else containerColor)
                // Tapping anywhere in the container focuses the value, not just the value's own
                // text bounds - the label and padding above it are part of the same field visually
                // (fix round 4, #2).
                .clickable(onClickLabel = label) { focusRequester.requestFocus() }
                // Merges the label Text below into the field's accessible name instead of leaving
                // it a separate, unlabelled node (fix round 4, #2).
                .semantics(mergeDescendants = true) {}
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(label, color = DeckColors.Mute, style = MaterialTheme.typography.bodySmall)
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = singleLine,
                keyboardOptions = keyboardOptions,
                visualTransformation = visualTransformation,
                interactionSource = interactionSource,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = DeckColors.Ink),
                cursorBrush = SolidColor(DeckColors.Green),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .semantics { if (error != null) error(error) },
                decorationBox = { innerTextField ->
                    TextFieldDefaults.DecorationBox(
                        value = value,
                        innerTextField = innerTextField,
                        enabled = true,
                        singleLine = singleLine,
                        visualTransformation = visualTransformation,
                        interactionSource = interactionSource,
                        isError = error != null,
                        placeholder = placeholder?.let {
                            { Text(it, color = DeckColors.Faint, style = MaterialTheme.typography.bodyLarge) }
                        },
                        // Zero padding + an empty container (fix round 4, #2): DecorationBox's own
                        // defaults re-add the Material min-height/padding we moved onto the outer
                        // Column, which is the only container this field actually draws.
                        contentPadding = PaddingValues(0.dp),
                        container = {},
                    )
                },
            )
        }
        if (error != null) {
            Text(error, color = DeckColors.Orange, style = MaterialTheme.typography.bodySmall)
        } else if (supportingText != null) {
            Text(supportingText, color = DeckColors.Mute, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** One of a pair of tonal choice tiles (e.g. "New key" / "Import a key"): [selected] = Lift fill,
 * unselected = Plane, never a border. */
@Composable
fun DeckChoiceTile(title: String, subtitle: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(TILE_RADIUS))
            .background(if (selected) DeckColors.Lift else DeckColors.Plane)
            .clickable(onClick = onClick)
            .padding(12.dp),
    ) {
        Text(title, color = DeckColors.Ink)
        Text(subtitle, color = DeckColors.Mute, style = MaterialTheme.typography.bodySmall)
    }
}

/** A row pairing [text] with a green [Switch] (e.g. "Watch sessions in the background") - the
 * whole row is one [Role.Switch] toggle target (not two overlapping ones): the [Switch] itself is
 * visual-only (`onCheckedChange = null`), and `Modifier.toggleable` on the [Row] handles the tap
 * and announces the role to accessibility services. [trackColor] is the unchecked track's fill -
 * [DeckColors.Plane] by default; a [DeckDialog]-hosted toggle (e.g. "Start Claude" in New session)
 * passes [DeckColors.Base] instead, so the off track doesn't blend into the dialog's own Plane
 * surface (fix round 3, I2). */
@Composable
fun DeckToggleRow(text: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit, trackColor: Color = DeckColors.Plane) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, onValueChange = onCheckedChange, role = Role.Switch)
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, color = DeckColors.Ink, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = DeckColors.OnGreen,
                checkedTrackColor = DeckColors.Green,
                checkedBorderColor = Color.Transparent,
                uncheckedThumbColor = DeckColors.Mute,
                uncheckedTrackColor = trackColor,
                uncheckedBorderColor = Color.Transparent,
            ),
        )
    }
}

/** Green filled circle with a checkmark when [checked]; an empty faint ring (drawn, never
 * `Modifier.border`) otherwise - used for chosen/unchosen rows in the session picker (Task 4). No
 * contentDescription of its own (fix round 3, M8): it sits inside the row's merged toggleable node,
 * which already announces "checked"/"not checked" via its [Role.Checkbox] semantics, so a second
 * "selected" label here was redundant. */
@Composable
fun DeckTick(checked: Boolean) {
    if (checked) {
        Box(
            modifier = Modifier
                .size(TICK_SIZE)
                .clip(CircleShape)
                .background(DeckColors.Green),
            contentAlignment = Alignment.Center,
        ) {
            Text("✓", color = DeckColors.OnGreen, fontSize = 12.sp)
        }
    } else {
        Canvas(modifier = Modifier.size(TICK_SIZE)) {
            drawCircle(color = DeckColors.Faint, style = Stroke(width = TICK_RING_STROKE.toPx()))
        }
    }
}

private val CHIP_DEFAULT_PADDING = PaddingValues(horizontal = 12.dp, vertical = 8.dp)

/** A small tonal chip (e.g. the extra-keys row's `esc ctrl tab …`): plane fill normally,
 * [DeckColors.ArmedChip] (orange @ 16% alpha) with orange text when [armed] (the sticky Ctrl
 * chip). [contentPadding] defaults to the original 12dp/8dp but a cramped row (the 8-chip key
 * row on a ~480dp-wide screen) can tighten it; the label never wraps or clips to two lines
 * regardless (fix round 1: labels were wrapping at the old fixed padding). */
@Composable
fun DeckChip(
    text: String,
    onClick: () -> Unit,
    armed: Boolean = false,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = CHIP_DEFAULT_PADDING,
    fontSize: TextUnit = TextUnit.Unspecified,
) {
    Box(
        modifier = modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(CHIP_RADIUS))
            .background(if (armed) DeckColors.ArmedChip else DeckColors.Plane)
            .clickable(onClick = onClick, role = Role.Button)
            .padding(contentPadding),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = if (armed) DeckColors.Orange else DeckColors.Mute,
            fontSize = fontSize,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/** A screen title in Canela (~28sp) - e.g. "Add a host", "Sessions on <host>". Single line,
 * ellipsized, since a host name can make the title long (Review Focus #2). */
@Composable
fun DeckTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = DeckColors.Ink,
        fontFamily = LocalDeckFonts.current.serif,
        fontSize = 28.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

/** A short mute sub-heading under a [DeckTitle] (e.g. "Pick the ones to keep on the rail…") -
 * callers keep it to roughly 40 characters, as the plan's "Shape and spacing" calls for. */
@Composable
fun DeckLede(text: String) {
    Text(text = text, color = DeckColors.Mute)
}

/**
 * A plane-surfaced, borderless dialog with a Canela [title]: green primary / orange when
 * [destructive] (Kill, Delete confirmations), mute text [dismiss] action. [body] is the dialog's
 * content, e.g. a column of [DeckField]s.
 */
@Composable
fun DeckDialog(
    title: String,
    body: @Composable () -> Unit,
    confirm: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    /** `null` drops the second button entirely (e.g. a purely informational dialog where tapping
     * outside/back is already wired to [onDismiss]). */
    dismiss: String? = null,
    destructive: Boolean = false,
    confirmEnabled: Boolean = true,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DeckColors.Plane,
        shape = RoundedCornerShape(16.dp),
        title = {
            Text(
                text = title,
                color = DeckColors.Ink,
                fontFamily = LocalDeckFonts.current.serif,
                fontSize = 20.sp,
            )
        },
        text = body,
        confirmButton = {
            DeckPrimaryButton(text = confirm, onClick = onConfirm, enabled = confirmEnabled, destructive = destructive)
        },
        dismissButton = dismiss?.let { { DeckTextAction(text = it, onClick = onDismiss) } },
    )
}
