package dev.lelonio.square.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import dev.lelonio.square.data.Lyrics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive

/** The URI and metadata of a single playable item. */
data class LyricsTrack(val uri: String, val title: String, val artist: String, val durationMs: Long)

@androidx.annotation.OptIn(UnstableApi::class)
internal fun MediaItem.lyricsTrack() = LyricsTrack(
    uri = mediaId,
    title = mediaMetadata.title?.toString().orEmpty(),
    artist = mediaMetadata.artist?.toString().orEmpty(),
    durationMs = mediaMetadata.durationMs ?: 0L,
)

internal data class PlayerLyrics(val lyrics: Lyrics?, val loading: Boolean)

@Composable
internal fun rememberPlayerLyrics(
    track: LyricsTrack?,
    awaitAudio: suspend (String) -> Unit,
    load: suspend (LyricsTrack) -> Lyrics?,
): PlayerLyrics {
    // Reset at composition time so every consumer loses the old words in the first
    // frame of the new track. A second visit to the same track starts fresh too.
    var result by remember(track) { mutableStateOf(PlayerLyrics(null, loading = track != null)) }
    LaunchedEffect(track) {
        if (track == null) return@LaunchedEffect
        awaitAudio(track.uri)
        val lyrics = try {
            load(track)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        coroutineContext.ensureActive()
        result = PlayerLyrics(lyrics, loading = false)
    }
    return result
}
