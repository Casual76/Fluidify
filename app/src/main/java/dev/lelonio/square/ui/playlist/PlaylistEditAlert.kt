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
            // «Not confirmed» only when it may have gone: the rest is known, and said.
            PlaylistEditFeedback.Operation.REMOVE -> if (current.reason == PlaylistEditFeedback.Reason.UNCONFIRMED)
                R.string.playlist_edit_remove_unconfirmed else R.string.playlist_edit_remove_failed
        }
        val unnamed = stringResource(R.string.playlist)
        val place = current.place.ifBlank { unnamed }
        val message = when (current.reason) {
            // A song is looked for in its playlist, and not in the Library.
            PlaylistEditFeedback.Reason.UNCONFIRMED -> if (current.operation == PlaylistEditFeedback.Operation.REMOVE)
                R.string.playlist_edit_remove_check else R.string.playlist_edit_check_before_retry
            PlaylistEditFeedback.Reason.UNAVAILABLE -> R.string.playlist_edit_unavailable
            PlaylistEditFeedback.Reason.SELECTION_CHANGED -> R.string.playlist_edit_selection_changed
            PlaylistEditFeedback.Reason.NOT_FOUND -> R.string.playlist_edit_song_not_found
            PlaylistEditFeedback.Reason.UNCHECKED -> R.string.playlist_edit_unchecked
            PlaylistEditFeedback.Reason.REFUSED -> R.string.playlist_edit_refused
        }
        PlaylistEditAlertData(
            id = current.id,
            // The strings that name one thing leave the second out.
            title = stringResource(title, current.name.ifBlank { unnamed }, place),
            message = stringResource(message, place),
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
