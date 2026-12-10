package dev.lelonio.square.ui.player

import androidx.compose.foundation.background
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import dev.antigravity.fluidengine.ui.fluid.FluidSpinner
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import dev.lelonio.square.ui.library.I09CollectionSearch
import dev.lelonio.square.ui.library.i09FilterCollectionsByName
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Fill
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.fill.Heart
import com.adamglin.phosphoricons.regular.Check
import dev.lelonio.square.R
import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.ui.MainViewModel
import dev.lelonio.square.ui.components.Artwork
import dev.lelonio.square.ui.components.PlaylistCover

/**
 * Which playlist the playing track should go into.
 *
 * The plus in the player opens this. It stands where a heart used to, and the
 * heart is what it fixes: Liked Songs is one playlist out of the account's
 * several, and a button that could only ever add to that one spent its whole
 * width answering a question nobody asked.
 *
 * The rows do not close the sheet. Adding one track to two playlists is a
 * perfectly ordinary thing to want, and a sheet that dismissed itself on the
 * first tap would make it two round trips through the player.
 */
@Composable
fun AddToPlaylistSheet(
    state: MainViewModel.AddToPlaylistState,
    onSelect: (CatalogPlaylist) -> Unit,
    onDismiss: () -> Unit,
    /** L5: the whole album or playlist on its way, if any. */
    batch: dev.lelonio.square.ui.library.BatchAdd? = null,
    onStopBatch: () -> Unit = {},
    onResumeBatch: () -> Unit = {},
) {
    // The engine's sheet (3.0): anchored to the bottom edge, the modal host's
    // scrim behind it, the one glass of every floating pane, and back closes it.
    // It was the app's own panel over a 28 dp blur of the page, made of the
    // app's own glass, with no BackHandler.
    dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal(
        visible = state.open,
        onDismissRequest = onDismiss,
        presentation = dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPresentation.Sheet,
        paneTitle = stringResource(R.string.add_to_playlist),
    ) {
        PlaylistPicker(
            state = state, onSelect = onSelect,
            batch = batch, onStopBatch = onStopBatch, onResumeBatch = onResumeBatch,
        )
    }
}

/**
 * The picker itself, without a sheet around it.
 *
 * The player puts this in the panel that shows the lyrics and the queue instead
 * of opening a modal over the transport; everywhere else still gets the sheet.
 */
@Composable
fun PlaylistPicker(
    state: MainViewModel.AddToPlaylistState,
    onSelect: (CatalogPlaylist) -> Unit,
    batch: dev.lelonio.square.ui.library.BatchAdd? = null,
    onStopBatch: () -> Unit = {},
    onResumeBatch: () -> Unit = {},
) {
            // L5: only the sheet for a whole album or playlist shows the batch.
            val shownBatch = batch.takeIf { state.batch != null }
            val batchRunning = shownBatch?.running == true
            var query by remember(state.open, state.trackUri) { mutableStateOf("") }
            val shown = remember(state.playlists, query) { i09FilterCollectionsByName(state.playlists, query) }
            Column(Modifier.padding(vertical = 18.dp)) {
                Text(
                    stringResource(R.string.add_to_playlist),
                    style = MaterialTheme.typography.titleLarge,
                    color = GlassInk,
                    modifier = Modifier.padding(start = 22.dp, end = 22.dp),
                )
                Text(
                    // Says what is being added: the sheet can outlive the track
                    // that opened it, since playback carries on underneath.
                    state.trackTitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = GlassInkDim,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 2.dp, bottom = 12.dp),
                )

                I09CollectionSearch(
                    query = query, onQueryChange = { query = it },
                    matches = shown.size,
                    matchesLabel = androidx.compose.ui.res.pluralStringResource(
                        R.plurals.playlist_count, shown.size, shown.size,
                    ),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 8.dp)
                        .testTag("wf_i09_picker_search"),
                )

                if (state.error != null) {
                    Text(
                        state.error,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 22.dp, vertical = 8.dp),
                    )
                }

                if (shownBatch != null) {
                    BatchProgress(shownBatch, onStopBatch, onResumeBatch)
                }

                if (state.done != null || state.removed != null) {
                    Text(
                        if (state.removed != null) {
                            stringResource(R.string.removed_from, state.removed.orEmpty())
                        } else {
                            stringResource(R.string.added_to, state.done.orEmpty())
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 22.dp, vertical = 8.dp),
                    )
                }

                // A search with no match says so inside the glass that opened under the bar; here
                // only an account without playlists is said, and only while nothing is typed, so the
                // two never stand one above the other (Salto review).
                if (shown.isEmpty()) {
                    if (state.playlists.isEmpty() && query.isBlank()) Text(
                        stringResource(R.string.no_playlists_in_account),
                        style = MaterialTheme.typography.bodyMedium,
                        color = GlassInkDim,
                        modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp),
                    )
                } else {
                    Column(
                        Modifier
                            .heightIn(max = 360.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        shown.forEach { playlist ->
                            PlaylistRow(
                                playlist = playlist,
                                busy = state.busy == playlist.uri ||
                                    (batchRunning && shownBatch?.destination?.uri == playlist.uri),
                                added = state.done == playlist.name,
                                // Liked Songs is the one row that knows where
                                // the track already is, and the one a second
                                // press takes it out of.
                                liked = state.batch == null && state.liked && playlist.uri.endsWith(":collection"),
                                // A whole album or playlist (L5) as well as one track.
                                // Not while a batch runs: one at a time (L5).
                                enabled = (state.trackUri != null || !state.batch.isNullOrEmpty()) &&
                                    state.busy == null && !batchRunning,
                                onClick = { onSelect(playlist) },
                            )
                        }
                    }
                }
            }
}

/**
 * Where a whole album or playlist is (L5): how many of how many, a bar, and
 * Stop while it runs; how it ended, and Continue from where it stopped.
 */
@Composable
private fun BatchProgress(
    batch: dev.lelonio.square.ui.library.BatchAdd,
    onStop: () -> Unit,
    onResume: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 22.dp, vertical = 8.dp)
            .testTag("batch-progress"),
    ) {
        val line = when {
            batch.running -> stringResource(R.string.batch_progress, batch.added, batch.total, batch.destination.name)
            batch.finished -> androidx.compose.ui.res.pluralStringResource(
                R.plurals.batch_done, batch.added, batch.added, batch.destination.name,
            )
            batch.stopped -> stringResource(R.string.batch_stopped, batch.added, batch.total, batch.destination.name)
            else -> batch.error.orEmpty()
        }
        Text(
            line,
            style = MaterialTheme.typography.bodyMedium,
            color = if (batch.error != null) MaterialTheme.colorScheme.error else GlassInk,
            modifier = Modifier.semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite },
        )
        if (batch.running || batch.resumable) {
            dev.antigravity.fluidengine.ui.fluid.FluidProgressBar(
                progress = { if (batch.total == 0) 0f else batch.added.toFloat() / batch.total },
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            )
        }
        if (batch.running) {
            dev.antigravity.fluidengine.ui.fluid.FluidButton(
                text = stringResource(R.string.batch_stop),
                onClick = onStop,
                style = dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle.Plain,
            )
        } else if (batch.resumable) {
            dev.antigravity.fluidengine.ui.fluid.FluidButton(
                text = stringResource(R.string.batch_continue),
                onClick = onResume,
                style = dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle.Plain,
            )
        }
    }
}

@Composable
private fun PlaylistRow(
    playlist: CatalogPlaylist,
    busy: Boolean,
    added: Boolean,
    /** In Liked Songs already, so this row removes rather than adds. */
    liked: Boolean = false,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlaylistCover(
            playlist = playlist,
            modifier = Modifier.size(44.dp),
            corner = 10.dp,
            decodeSize = 44.dp,
        )
        Text(
            playlist.name,
            style = MaterialTheme.typography.titleMedium,
            color = GlassInk,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .padding(start = 16.dp)
                .weight(1f),
        )
        when {
            busy -> FluidSpinner(size = 18.dp, color = GlassInkDim)

            liked -> Icon(
                PhosphorIcons.Fill.Heart,
                contentDescription = stringResource(R.string.remove_from_liked),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )

            added -> Icon(
                PhosphorIcons.Regular.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
