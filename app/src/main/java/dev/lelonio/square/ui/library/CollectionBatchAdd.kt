package dev.lelonio.square.ui.library

import dev.lelonio.square.data.CatalogTrack
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/*
 * L5: a whole album or playlist into another playlist (from Square 08efc670 by
 * Lelonio, adapted: Fluidify writes through the access point one song at a
 * time, as its single "add to playlist" already does, so no Web API app is
 * needed).
 */

/**
 * The songs a whole album or playlist adds: Spotify songs only (a local file or
 * an episode has nowhere to go in a Spotify playlist), each once, in order.
 */
internal fun batchTrackUris(tracks: List<CatalogTrack>): List<String> =
    tracks.asSequence().map { it.uri }.filter { it.startsWith("spotify:track:") }.distinct().toList()

/**
 * Adds every song in order, stopping at the first refusal so the reason is
 * the one shown. What already went in stays: Spotify has no batch to undo.
 * A cancelled sheet stops between two songs, never half-way through one.
 */
internal suspend fun addEachInOrder(uris: List<String>, add: suspend (String) -> Unit) {
    for (uri in uris) {
        currentCoroutineContext().ensureActive()
        add(uri)
    }
}
