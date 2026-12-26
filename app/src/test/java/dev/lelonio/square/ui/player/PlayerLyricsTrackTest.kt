package dev.lelonio.square.ui.player

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.lelonio.square.R
import dev.lelonio.square.data.LyricLine
import dev.lelonio.square.data.Lyrics
import dev.lelonio.square.ui.theme.SquareTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "w800dp-h1200dp-port-mdpi")
@androidx.annotation.OptIn(UnstableApi::class)
class PlayerLyricsTrackTest {
    @get:Rule val compose = createComposeRule()

    @Test fun changingItemClearsTheWordsAndLooksUpTheNewItemsOwnMetadata() {
        val app = RuntimeEnvironment.getApplication()
        val first = LyricsTrack("spotify:track:first", "First", "First artist", 321_000)
        val next = LyricsTrack("spotify:track:next", "Next", "Next artist", 1_556_957)
        val response = CompletableDeferred<Lyrics?>()
        val requests = mutableListOf<LyricsTrack>()
        lateinit var player: ExoPlayer
        lateinit var delayedMetadata: ForwardingPlayer
        compose.runOnIdle {
            player = ExoPlayer.Builder(app).build()
            val firstItem = first.item()
            player.setMediaItem(firstItem)
            // Media3's merged metadata can lag the current item across a transition.
            delayedMetadata = object : ForwardingPlayer(player) {
                override fun getMediaMetadata() = firstItem.mediaMetadata
            }
        }
        try {
            compose.setContent {
                SquareTheme(darkTheme = false, amoled = false, systemBars = false) {
                    val playback by rememberPlaybackState(delayedMetadata)
                    val result = rememberPlayerLyrics(playback.lyricsTrack, awaitAudio = {}) { track ->
                        requests += track
                        if (track == first) words("First verse") else response.await()
                    }
                    LyricsStage(
                        result.lyrics, result.loading, remember { mutableLongStateOf(0L) },
                        isPlaying = false, onSeek = {}, expandSignal = 0,
                    )
                }
            }
            compose.onNodeWithText("First verse").assertExists()
            compose.runOnIdle { player.setMediaItem(next.item()) }
            compose.onNodeWithText("First verse").assertDoesNotExist()
            compose.runOnIdle {
                assertEquals(listOf(first, next), requests)
                response.complete(null)
            }
            compose.onNodeWithText(app.getString(R.string.no_lyrics)).assertExists()
        } finally {
            compose.runOnIdle { player.release() }
        }
    }

    /** A tunnel: nobody could be asked, and «no lyrics» was said of the song, and stayed until the next one. */
    @Test fun aSongLookedForWithNoNetworkIsLookedForAgainWhenItIsBack() {
        val app = RuntimeEnvironment.getApplication()
        val online = mutableStateOf(false)
        val track = mutableStateOf(LyricsTrack("spotify:track:tunnel", "Tunnel", "Artist", 200_000))
        val answers = mutableMapOf<Boolean, Lyrics?>(false to null, true to words("Out of the tunnel"))
        val asked = mutableListOf<Boolean>()
        compose.setContent {
            SquareTheme(darkTheme = false, amoled = false, systemBars = false) {
                val result = rememberPlayerLyrics(track.value, awaitAudio = {}, online = online.value) {
                    asked += online.value
                    answers[online.value]
                }
                CompositionLocalProvider(LocalLyricsUnheard provides result.unheard) {
                    LyricsStage(result.lyrics, result.loading, remember { mutableLongStateOf(0L) },
                        isPlaying = false, onSeek = {}, expandSignal = 0)
                }
            }
        }
        compose.onNodeWithText(app.getString(R.string.senza_rete_testi)).assertExists()
        compose.onNodeWithText(app.getString(R.string.no_lyrics)).assertDoesNotExist()
        compose.runOnIdle { online.value = true }
        compose.onNodeWithText("Out of the tunnel").assertExists()
        compose.runOnIdle { assertEquals(listOf(false, true), asked) }

        // What was found stays, and what is not there with a network is not looked for at every tunnel.
        compose.runOnIdle { online.value = false }
        compose.runOnIdle { online.value = true }
        compose.onNodeWithText("Out of the tunnel").assertExists()
        answers[true] = null
        compose.runOnIdle { track.value = track.value.copy(uri = "spotify:track:none") }
        compose.onNodeWithText(app.getString(R.string.no_lyrics)).assertExists()
        compose.runOnIdle { online.value = false }
        compose.onNodeWithText(app.getString(R.string.no_lyrics)).assertExists()
        compose.runOnIdle { online.value = true }
        compose.runOnIdle { assertEquals(listOf(false, true, true), asked) }
    }

    @Test
    @Config(qualifiers = "w1200dp-h800dp-land-mdpi")
    fun fourQuickChangesKeepOnlyTheCurrentWordsInBothPlayers() {
        val first = LyricsTrack("first", "First", "A", 100_000)
        val second = LyricsTrack("second", "Second", "B", 200_000)
        val third = LyricsTrack("third", "Third", "C", 300_000)
        val fourth = LyricsTrack("fourth", "Fourth", "D", 400_000)
        val visits = listOf(first, second, third, fourth, second)
        val track = mutableStateOf(first)
        val requests = mutableListOf<LyricsTrack>()
        val replies = visits.map { CompletableDeferred<Lyrics?>() }
        replies.first().complete(words("First verse"))
        val sidePanel = "side-panel"
        val fullPlayer = "full-player"
        compose.setContent {
            SquareTheme(darkTheme = false, amoled = false, systemBars = false) {
                val result = rememberPlayerLyrics(track.value, awaitAudio = {}) {
                    val reply = replies[requests.size]
                    requests += it
                    withContext(NonCancellable) { reply.await() }
                }
                val position = remember { mutableLongStateOf(0L) }
                Row(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(1f).fillMaxHeight().testTag(sidePanel)) {
                        PanelExtension(
                            result.lyrics, result.loading, position, false, {}, emptyList(), {}, {}, { _, _ -> },
                        )
                    }
                    Box(Modifier.weight(1f).fillMaxHeight().testTag(fullPlayer)) {
                        LyricsStage(
                            result.lyrics, result.loading, position,
                            isPlaying = false, onSeek = {}, expandSignal = 0, controlsAbove = true,
                        )
                    }
                }
            }
        }
        fun verse(text: String, surface: String) = compose.onNode(
            hasText(text) and hasAnyAncestor(hasTestTag(surface)),
        )
        try {
            verse("First verse", sidePanel).assertExists()
            verse("First verse", fullPlayer).assertExists()
            for (next in visits.drop(1)) {
                compose.runOnIdle { track.value = next }
                compose.onNodeWithText("First verse").assertDoesNotExist()
            }
            compose.runOnIdle { assertEquals(visits, requests) }

            compose.runOnIdle { replies[3].complete(words("Stale fourth verse")) }
            compose.onNodeWithText("Stale fourth verse").assertDoesNotExist()
            compose.runOnIdle { replies[4].complete(words("Current second verse")) }
            verse("Current second verse", sidePanel).assertExists()
            verse("Current second verse", fullPlayer).assertExists()

            compose.runOnIdle {
                replies[1].complete(words("Stale first visit to second"))
                replies[2].complete(words("Stale third verse"))
            }
            verse("Current second verse", sidePanel).assertExists()
            verse("Current second verse", fullPlayer).assertExists()
            compose.onNodeWithText("Stale first visit to second").assertDoesNotExist()
            compose.onNodeWithText("Stale third verse").assertDoesNotExist()
        } finally {
            replies.forEach { it.complete(null) }
        }
    }

    private fun LyricsTrack.item(): MediaItem = MediaItem.Builder()
        .setUri("file:///player-lyrics-test.mp3")
        .setMediaId(uri)
        .setMediaMetadata(
            MediaMetadata.Builder().setTitle(title).setArtist(artist).setDurationMs(durationMs).build(),
        )
        .build()

    private fun words(text: String) = Lyrics(listOf(LyricLine(null, text)), synced = false)
}
