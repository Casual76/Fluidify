// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.DownloadState

/**
 * What the app knows of any song a page lists, for a page that knows nothing of it itself: which one is playing,
 * which are on the phone, and what can be done with one. With it a page's rows are the rows of every other list.
 *
 * Questions and not answers, so that a download under way or a song that changes wakes the rows that ask, and not
 * the page they stand in.
 */
@Stable
internal class SongsNow(
    private val nowPlayingUri: () -> String? = { null },
    private val playing: () -> Boolean = { false },
    private val offline: () -> Boolean = { false },
    private val download: (CatalogTrack) -> DownloadState = { DownloadState.None },
    /** The song's menu, for the «…» and for the long press; null where there is no app behind the page. */
    private val actions: ((CatalogTrack) -> List<FluidContextAction>)? = null,
    private val releaseDate: suspend (uri: String) -> String? = { null },
) {
    /** What can be done with [track]; null where there is no app behind the page. */
    fun menu(track: CatalogTrack): (() -> List<FluidContextAction>)? = actions?.let { menu -> { menu(track) } }

    /** The common row for [track], with what this page adds to it. */
    @Composable
    fun Row(
        track: CatalogTrack,
        onClick: (() -> Unit)?,
        modifier: Modifier = Modifier,
        rank: String? = null,
        note: String? = null,
        margin: PaddingValues = TrackRowDefaults.Margin,
    ) {
        val state = download(track)
        SongRow(
            track = track,
            onClick = onClick,
            actions = menu(track),
            modifier = modifier,
            isCurrent = track.uri == nowPlayingUri(),
            playing = playing(),
            download = state,
            unavailable = trackUnavailable(track.uri, offline(), downloaded = state == DownloadState.Done),
            rank = rank,
            note = note,
            releaseDate = releaseDate,
            margin = margin,
        )
    }
}
