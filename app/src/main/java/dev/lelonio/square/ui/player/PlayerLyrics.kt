package dev.lelonio.square.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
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

/** @param unheard there are none because nobody could be asked: with a network they are looked for again. */
internal data class PlayerLyrics(val lyrics: Lyrics?, val loading: Boolean, val unheard: Boolean = false)

/** [PlayerLyrics.unheard] of the song playing. Told by the app, for the words said where the lyrics would be. */
internal val LocalLyricsUnheard = compositionLocalOf { false }

@Composable
internal fun rememberPlayerLyrics(
    track: LyricsTrack?,
    awaitAudio: suspend (String) -> Unit,
    /** False with no network, or kept offline: «none» is then not said of the song. */
    online: Boolean = true,
    load: suspend (LyricsTrack) -> Lyrics?,
): PlayerLyrics {
    // Reset at composition time so every consumer loses the old words in the first
    // frame of the new track. A second visit to the same track starts fresh too.
    var result by remember(track) { mutableStateOf(PlayerLyrics(null, loading = track != null)) }
    LaunchedEffect(track, online) {
        if (track == null) return@LaunchedEffect
        if (!result.loading) {
            if (!online || !result.unheard) return@LaunchedEffect
            result = PlayerLyrics(null, loading = true)
        }
        awaitAudio(track.uri)
        val lyrics = try {
            load(track)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        coroutineContext.ensureActive()
        result = PlayerLyrics(lyrics, loading = false, unheard = lyrics == null && !online)
    }
    return result
}
