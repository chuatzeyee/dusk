package com.chuatzeyee.deck.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable

/** The host list's delete / re-trust confirmations (B5) - nothing happens until "Delete" or
 * "Re-trust" is pressed; dismissing or "Cancel" leaves the host untouched. */
@Composable
fun HostDialogs(dialog: HostDialog?, onConfirmDelete: () -> Unit, onConfirmRetrust: () -> Unit, onDismiss: () -> Unit) {
    when (dialog) {
        null -> Unit
        is HostDialog.ConfirmDelete -> DeckDialog(
            title = "Delete host",
            body = { Text(deleteHostMessage(dialog.host.name)) },
            confirm = "Delete",
            onConfirm = onConfirmDelete,
            dismiss = "Cancel",
            onDismiss = onDismiss,
            destructive = true,
        )
        is HostDialog.ConfirmRetrust -> DeckDialog(
            title = "Re-trust host",
            body = { Text(retrustMessage(dialog.host.name, dialog.change)) },
            confirm = "Re-trust",
            onConfirm = onConfirmRetrust,
            dismiss = "Cancel",
            onDismiss = onDismiss,
        )
    }
}
