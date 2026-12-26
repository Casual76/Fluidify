// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.data

import android.content.Context
import dev.lelonio.square.widget.media.NowPlayingWidgetBridge
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.serialization.json.Json

/** Direct file references outlive the download that originally supplied the cover.
 * Read the stored copies strictly: ordinary UI readers can silently discard broken entries. */
internal object DownloadCoverReferences {
    private val json = Json { ignoreUnknownKeys = true }
    private val sending = ConcurrentHashMap<Any, List<String>>()

    /** A watch transfer can still be reading the last song after the player moved on. */
    fun sendingToWatch(vararg urls: String?): () -> Unit {
        val token = Any()
        sending[token] = urls.filterNotNull()
        return { sending.remove(token) }
    }

    fun local(context: Context, history: ListeningRepository?): Set<String> = buildSet {
        fun keep(url: String?) { if (url?.startsWith("file:") == true) add(url) }
        fun read(file: File) = checkNotNull(file.downloadBytes()).decodeToString(throwOnInvalidSequence = true)
        history?.let { addAll(it.localCovers()) }
        for (file in File(context.noBackupFilesDir, KeptPagesStore.DIR_NAME).downloadChildren()) {
            if (file.extension != "json") continue
            check(file.length() in 1..KeptPagesStore.MAX_BYTES)
            val pages = json.decodeFromString(KeptPages.serializer(), read(file))
            check(pages.version == KeptPages.VERSION && pages.account == file.nameWithoutExtension)
            with(pages) {
                listOf(playlists, albums.orEmpty(), artists.orEmpty(), feed.releases, feed.artists,
                    feed.fromArtists, feed.back).forEach { rows -> rows.forEach { keep(it.art) } }
                shelves.forEach { shelf -> shelf.items.forEach { keep(it.art) } }
                (feed.tracks + feed.allTime).forEach { keep(it.artworkUrl) }
            }
        }
        val scoped = File(context.cacheDir, "playlist-authorities").downloadChildren()
        for (parent in scoped + context.cacheDir) {
            for (file in File(parent, "contexts").downloadChildren()) {
                if (file.extension == "json") json.decodeFromString(ContextCacheStore.Entry.serializer(), read(file))
                    .tracks.forEach { keep(it.artworkUrl) }
            }
        }
        val recent = context.getSharedPreferences("square_recent_contexts", Context.MODE_PRIVATE)
        recent.getString("contexts", null)?.let { raw ->
            json.decodeFromString<List<RecentContext>>(raw).forEach { keep(it.artworkUrl) }
        }
        val searches = context.getSharedPreferences("square_search_history", Context.MODE_PRIVATE)
        for ((key, raw) in searches.all) when {
            key.startsWith("entries:v3:") -> json.decodeFromString<List<SearchHistoryEntry>>(raw as String)
                .forEach { keep(it.track?.artworkUrl); keep(it.context?.artworkUrl) }
            key == "tracks" || key.startsWith("tracks:v2:") -> json.decodeFromString<List<CatalogTrack>>(raw as String)
                .forEach { keep(it.artworkUrl) }
        }
        // The widget and media notification share the live player's metadata. Pins store URIs only.
        keep(NowPlayingWidgetBridge.displayedArtwork)
        sending.values.forEach { urls -> urls.forEach(::keep) }
    }
}
