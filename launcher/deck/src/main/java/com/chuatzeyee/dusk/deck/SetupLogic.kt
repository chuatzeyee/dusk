package com.chuatzeyee.dusk.deck

import com.chuatzeyee.deck.poll.PollResult
import com.chuatzeyee.deck.ui.PickerEntry
import com.chuatzeyee.deck.ui.pickerEntries

/**
 * The chooser's rows. The first time (nothing [configured] yet) every running session starts
 * switched on, so one Enter shows them all; after that Deckie's own rule holds: what was chosen
 * stays chosen, anything new arrives switched off.
 */
internal fun chooserEntries(configured: List<String>, result: PollResult): List<PickerEntry> {
    val entries = pickerEntries(configured, result)
    return if (configured.isEmpty()) entries.map { it.copy(checked = true) } else entries
}

/** The word on the right of a chooser row. */
internal fun chooserValue(entry: PickerEntry): String = when {
    !entry.checked -> "Hidden"
    entry.running -> "Shown"
    else -> "Shown, not running"
}

/** The sentence for a session name tmux would not take, or `null` when [name] is fine. */
internal fun sessionNameError(name: String): String? =
    if (com.chuatzeyee.deck.core.Tmux.isValidNewName(name)) null else "Use 1 to 40 characters, without dots or colons."
