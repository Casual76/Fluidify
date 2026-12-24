// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.data

import dev.lelonio.square.ui.library.CollectionDownloadReads

/** For the tests about something else: these songs, from a source that has said they are all. */
internal fun whole(tracks: List<CatalogTrack>) = TrackList(tracks.map { TrackRow(it.uri, it) }, whole = true)

internal suspend fun DownloadStore.refreshOwner(token: DownloadStore.OwnerRefreshToken, tracks: List<CatalogTrack>, label: DownloadStore.OwnerLabel?) =
    refreshOwner(token, whole(tracks), label)

internal fun CollectionDownloadReads.Read.complete(tracks: List<CatalogTrack>) = complete(whole(tracks))
