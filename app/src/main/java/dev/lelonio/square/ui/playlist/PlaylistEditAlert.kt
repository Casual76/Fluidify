package dev.lelonio.square.ui.playlist

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import dev.antigravity.fluidengine.ui.fluid.FluidAlert
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.lelonio.square.R

private data class PlaylistEditAlertData(
    val id: Long,
    val title: String,
    val message: String,
    val closeLabel: String,
)

/** Same modal feedback as the existing playlist confirmation. Dismissal never replays a write. */
@Composable
internal fun PlaylistEditAlert(feedback: PlaylistEditFeedback?, onDismiss: (Long) -> Unit) {
    val item = feedback?.let { current ->
        val title = when (current.operation) {
            PlaylistEditFeedback.Operation.CREATE -> R.string.playlist_edit_create_unconfirmed
            PlaylistEditFeedback.Operation.RENAME -> R.string.playlist_edit_rename_unconfirmed
            PlaylistEditFeedback.Operation.DELETE -> R.string.playlist_edit_delete_unconfirmed
            PlaylistEditFeedback.Operation.REMOVE -> R.string.playlist_edit_remove_unconfirmed
        }
        val message = when (current.reason) {
            PlaylistEditFeedback.Reason.UNCONFIRMED -> R.string.playlist_edit_check_before_retry
            PlaylistEditFeedback.Reason.UNAVAILABLE -> R.string.playlist_edit_unavailable
            PlaylistEditFeedback.Reason.SELECTION_CHANGED -> R.string.playlist_edit_selection_changed
            PlaylistEditFeedback.Reason.HIDDEN_ENTRIES -> R.string.playlist_edit_hidden_entries
            PlaylistEditFeedback.Reason.UNCHECKED -> R.string.playlist_edit_unchecked
        }
        PlaylistEditAlertData(
            id = current.id,
            title = stringResource(title, current.name.ifBlank { stringResource(R.string.playlist) }),
            message = stringResource(message),
            closeLabel = stringResource(R.string.close),
        )
    }
    FluidAlert(
        item = item,
        onDismissRequest = { feedback?.id?.let(onDismiss) },
        title = { it.title },
        message = { it.message },
        actions = { data -> listOf(FluidAlertAction(data.closeLabel, { onDismiss(data.id) })) },
    )
}
