package dev.lelonio.square.ui.player

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Fill
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.fill.Heart
import com.adamglin.phosphoricons.regular.Check
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSheet
import dev.antigravity.fluidengine.ui.fluid.FluidProgressBar
import dev.antigravity.fluidengine.ui.fluid.FluidSheetDetent
import dev.antigravity.fluidengine.ui.fluid.FluidSpinner
import dev.antigravity.fluidengine.ui.theme.FluidInlineMessage
import dev.antigravity.fluidengine.ui.theme.FluidTone
import dev.lelonio.square.R
import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.ui.MainViewModel
import dev.lelonio.square.ui.components.PlaylistCover
import dev.lelonio.square.ui.library.I09CollectionSearch
import dev.lelonio.square.ui.library.i09FilterCollectionsByName
import dev.lelonio.square.ui.theme.AccentShapes
import dev.lelonio.square.ui.components.CollectionRow
import dev.lelonio.square.ui.components.PageMargin
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.Alignment
import com.adamglin.phosphoricons.regular.Plus
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.lelonio.square.ui.components.lowWindow
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.disabled
import dev.lelonio.square.ui.components.UnavailableInk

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
    onRestartBatch: () -> Unit = {},
    /** Asks for the name of a playlist that does not exist yet, and puts the song in it (M2). */
    onCreate: (() -> Unit)? = null,
) {
    // Half of a phone on its side — or with large text — is the title and the search, and not one playlist.
    val low = lowWindow || LocalDensity.current.fontScale >= 1.6f
    FluidGlassSheet(
        visible = state.open,
        onDismissRequest = onDismiss,
        detents = if (low) setOf(FluidSheetDetent.Large) else setOf(FluidSheetDetent.Medium, FluidSheetDetent.Large),
        selectedDetent = if (low) FluidSheetDetent.Large else FluidSheetDetent.Medium,
        dragIndicator = true,
        paneTitle = stringResource(R.string.add_to_playlist),
    ) {
        PlaylistPicker(
            state = state, onSelect = onSelect,
            batch = batch, onStopBatch = onStopBatch, onResumeBatch = onResumeBatch, onRestartBatch = onRestartBatch,
            onCreate = onCreate,
            // The sheet's column is as tall as the sheet at its detent: the list takes what is left of it, and
            // pulled up to Large it fills the sheet (ricontrollo dei componenti, minore) instead of stopping at
            // 360 dp with half the sheet empty under it.
            fillHeight = true,
            modifier = Modifier.weight(1f),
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
    onRestartBatch: () -> Unit = {},
    /**
     * In a container of a given height (the sheet): the list takes all the height left, instead of the 360 dp it
     * keeps in the player's panel, where the panel itself scrolls and has no height to give.
     */
    fillHeight: Boolean = false,
    /** False in the player, whose own bar has this name over the panel already (G2-39). */
    titled: Boolean = true,
    /** The row over the others that makes a new playlist; null leaves it out. */
    onCreate: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    // L5: only the sheet for a whole album or playlist shows the batch: any while it runs, and then its own.
    val shownBatch = batch?.takeIf { state.batch != null && (it.running || it.uris == state.batch) }
    val batchRunning = shownBatch?.running == true
    var query by remember(state.open, state.trackUri) { mutableStateOf("") }
    val shown = remember(state.playlists, query) { i09FilterCollectionsByName(state.playlists, query) }
    // Which row was pressed. The state says only the name of the playlist the song went into, and two of the same name
    // both had the tick (G1-42).
    var picked by remember(state.open, state.trackUri) { mutableStateOf<String?>(null) }
    val pick: (CatalogPlaylist) -> Unit = { picked = it.uri; onSelect(it) }
    BoxWithConstraints(modifier) {
        val bounded = constraints.hasBoundedHeight
        val availableHeight = maxHeight
        // When the sheet is short (small window, 200% text, or keyboard up), scroll the whole
        // picker so I09CollectionSearch (FluidExpandableSearch) always gets unbounded height
        // instead of failing below its 48 dp header minimum.
        val scrollWhole = bounded && (availableHeight < 260.dp || availableHeight / LocalDensity.current.fontScale < 240.dp)
        Column(
            Modifier
                .fillMaxWidth()
                .then(
                    when {
                        scrollWhole -> Modifier.verticalScroll(rememberScrollState())
                        fillHeight && bounded -> Modifier.fillMaxHeight()
                        else -> Modifier
                    },
                )
                .padding(vertical = 18.dp),
        ) {
            if (titled) Text(
                stringResource(R.string.add_to_playlist),
                // 17, as every sheet and panel of the app is named, and in its weight.
                style = MaterialTheme.typography.titleMedium,
                color = GlassInk,
                modifier = Modifier.padding(horizontal = PageMargin),
            )
            Text(
                // Says what is being added: the sheet can outlive the track
                // that opened it, since playback carries on underneath.
                state.trackTitle,
                style = MaterialTheme.typography.bodyMedium,
                color = GlassInkDim,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = PageMargin, end = PageMargin, top = 2.dp, bottom = 12.dp),
            )

            Box(if (bounded && !scrollWhole) Modifier.verticalScroll(rememberScrollState()) else Modifier) {
                I09CollectionSearch(
                    query = query, onQueryChange = { query = it },
                    matches = shown.size,
                    matchesLabel = pluralStringResource(
                        R.plurals.playlist_count, shown.size, shown.size,
                    ),
                    // There is nothing but playlists in here (B-14).
                    searchLabel = stringResource(R.string.pagine_search_playlists),
                    noResults = stringResource(R.string.pagine_no_playlist_found),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = PageMargin, vertical = 8.dp)
                        .testTag("wf_i09_picker_search"),
                )
            }

            // A search with no match says so inside the glass that opened under the bar; here
            // only an account without playlists is said, and only while nothing is typed, so the
            // two never stand one above the other (Salto review).
            val none = state.playlists.isEmpty() && query.isBlank()
            LazyColumn(
                (when {
                    scrollWhole -> Modifier.heightIn(max = availableHeight.coerceAtLeast(180.dp))
                    fillHeight && bounded -> Modifier.weight(1f)
                    else -> Modifier.heightIn(max = 360.dp)
                }).testTag("playlist-picker-list"),
            ) {
                if (onCreate != null && query.isBlank()) item(key = "new-playlist") {
                    // Not while an album is being copied: one at a time (L5), and the new playlist came out empty, with
                    // nobody to say so (A5).
                    NewPlaylistRow(enabled = !batchRunning, onClick = onCreate)
                }
                if (none) item(key = "none") {
                    // One quiet line, as it was; see DevicePicker.
                    Text(
                        stringResource(R.string.no_playlists_in_account),
                        style = MaterialTheme.typography.bodyMedium,
                        color = GlassInkDim,
                        modifier = Modifier.padding(horizontal = PageMargin, vertical = 12.dp),
                    )
                }
                // Only the rows there is room for: every one of them was drawn as the sheet opened (G1-42).
                items(shown, key = { it.uri }) { playlist ->
                    PlaylistRow(
                        playlist = playlist,
                        busy = state.busy == playlist.uri ||
                            (batchRunning && shownBatch?.destination?.uri == playlist.uri),
                        added = state.done == playlist.name && (picked == null || picked == playlist.uri),
                        // Liked Songs is the one row that knows where
                        // the track already is, and the one a second
                        // press takes it out of.
                        liked = state.batch == null && state.liked && playlist.uri.endsWith(":collection"),
                        // A whole album or playlist (L5) as well as one track.
                        // Not while a batch runs: one at a time (L5).
                        enabled = (state.trackUri != null || !state.batch.isNullOrEmpty()) &&
                            state.busy == null && !batchRunning,
                        onClick = { pick(playlist) },
                    )
                }
            }

            // How it went, at the foot: over the list it pushed every row down by its own height, and a second tap fell
            // on the playlist above the one it was meant for (G1-08).
            Column(Modifier.animateContentSize(FluidMotion.intSize())) {
                if (state.error != null) {
                    FluidInlineMessage(
                        message = state.error,
                        tone = FluidTone.Danger,
                        modifier = Modifier.padding(horizontal = PageMargin, vertical = 6.dp),
                    )
                }

                if (shownBatch != null) {
                    BatchProgress(shownBatch, onStopBatch, onResumeBatch, onRestartBatch)
                }

                if (state.done != null || state.removed != null) {
                    // Liked Songs, the one list a second press takes the song out of: at once, and offered back (F-15).
                    val undo = state.removed?.let { state.playlists.firstOrNull { row -> row.uri.endsWith(":collection") } }
                        ?.takeIf { state.trackUri != null }
                    FluidInlineMessage(
                        message = if (state.removed != null) {
                            stringResource(R.string.removed_from, state.removed)
                        } else {
                            stringResource(R.string.added_to, state.done.orEmpty())
                        },
                        tone = FluidTone.Success,
                        action = undo?.let { stringResource(R.string.undo) },
                        onClick = undo?.let { liked -> { pick(liked) } },
                        modifier = Modifier.padding(horizontal = PageMargin, vertical = 6.dp),
                    )
                }
            }
        }
    }
}

/** A playlist that does not exist yet: with none in the account the sheet was the end of the road (M2). */
@Composable
private fun NewPlaylistRow(enabled: Boolean, onClick: () -> Unit) = CollectionRow(
    title = stringResource(R.string.new_playlist),
    line = "",
    onClick = onClick.takeIf { enabled },
    modifier = Modifier.testTag("picker-new-playlist")
        .then(if (enabled) Modifier else Modifier.alpha(UnavailableInk).semantics { disabled() }),
) { size, corner ->
    Box(
        Modifier.size(size).background(MaterialTheme.colorScheme.primaryContainer, ContinuousCornerShape(corner)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(PhosphorIcons.Regular.Plus, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.size(20.dp))
    }
}

/**
 * Where a whole album or playlist is (L5): how many of how many, a bar, and
 * Stop while it runs; how it ended, and Continue from where it stopped, or
 * from the start again when nobody can tell where that is.
 */
@Composable
private fun BatchProgress(
    batch: dev.lelonio.square.ui.library.BatchAdd,
    onStop: () -> Unit,
    onResume: () -> Unit,
    onRestart: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = PageMargin, vertical = 8.dp)
            .testTag("batch-progress"),
    ) {
        val line = when {
            batch.running -> stringResource(R.string.batch_progress, batch.added, batch.total, batch.destination.name)
            batch.finished -> pluralStringResource(
                R.plurals.batch_done, batch.added, batch.added, batch.destination.name,
            )
            batch.stopped -> stringResource(R.string.batch_stopped, batch.added, batch.total, batch.destination.name)
            else -> batch.error.orEmpty()
        }
        Text(
            line,
            style = MaterialTheme.typography.bodyMedium,
            color = if (batch.error != null) MaterialTheme.colorScheme.error else GlassInk,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        if (batch.running || batch.resumable) {
            AccentShapes {
                FluidProgressBar(
                    progress = { if (batch.total == 0) 0f else batch.added.toFloat() / batch.total },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                )
            }
        }
        if (batch.running) {
            FluidButton(
                text = stringResource(R.string.batch_stop),
                onClick = onStop,
                style = FluidButtonStyle.Plain,
            )
        } else if (batch.resumable) {
            FluidButton(
                text = stringResource(R.string.batch_continue),
                onClick = onResume,
                style = FluidButtonStyle.Plain,
            )
        } else if (batch.lost) {
            // What it does is said before it is asked for: those already in go in again.
            Text(
                stringResource(R.string.batch_restart_all, batch.destination.name),
                style = MaterialTheme.typography.bodyMedium,
                color = GlassInkDim,
                modifier = Modifier.padding(top = 8.dp),
            )
            FluidButton(
                text = stringResource(R.string.batch_restart),
                onClick = onRestart,
                style = FluidButtonStyle.Plain,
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
    CollectionRow(
        title = playlist.name,
        line = "",
        onClick = if (enabled) onClick else null,
        trailing = when {
            busy -> ({ FluidSpinner(size = 18.dp, color = GlassInkDim) })
            liked -> ({
                Icon(
                    PhosphorIcons.Fill.Heart,
                    contentDescription = stringResource(R.string.remove_from_liked),
                    tint = dev.lelonio.square.ui.theme.accentShape,
                    modifier = Modifier.size(20.dp),
                )
            })
            added -> ({
                Icon(
                    PhosphorIcons.Regular.Check,
                    contentDescription = null,
                    tint = dev.lelonio.square.ui.theme.accentShape,
                    modifier = Modifier.size(20.dp),
                )
            })
            else -> null
        },
    ) { size, corner ->
        PlaylistCover(playlist = playlist, modifier = Modifier.size(size), corner = corner, decodeSize = size)
    }
}
