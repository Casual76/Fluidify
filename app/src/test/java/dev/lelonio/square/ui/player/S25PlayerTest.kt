// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.player

import android.app.Application
import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36])
@androidx.annotation.OptIn(UnstableApi::class)
class S25PlayerTest {
    @get:Rule val compose = createComposeRule()

    @Test fun queueCreditsWinOverPreviousMergedArtist() {
        val extras = android.os.Bundle().apply {
            putStringArrayList(dev.lelonio.square.ui.EXTRA_ARTIST_NAMES, arrayListOf("New artist", "Guest"))
        }
        val item = MediaItem.Builder().setMediaId("two")
            .setMediaMetadata(MediaMetadata.Builder().setExtras(extras).build()).build()
        val stale = MediaMetadata.Builder().setArtist("First artist").build()
        val credits = PlaybackCredits(PlaybackState(mediaId = "one", artist = "First artist"))
        assertEquals("New artist, Guest", credits.read(item, stale).name)
    }

    @Test fun firstPlayKeepsArtistFromQueueDuringPartialMetadataAndNeverBorrowsAnotherTracksArtist() {
        val player = compose.runOnIdle { ExoPlayer.Builder(RuntimeEnvironment.getApplication()).build() }
        val partial = object : ForwardingPlayer(player) {
            override fun getMediaMetadata() = MediaMetadata.Builder().setTitle("Brown Eyes").build()
        }
        try {
            compose.runOnIdle {
                player.setMediaItem(MediaItem.Builder().setUri("file:///one").setMediaId("one")
                    .setMediaMetadata(MediaMetadata.Builder().setArtist("First artist").build()).build())
            }
            compose.setContent { Text(rememberPlaybackState(partial).value.artist.ifBlank { "missing" }) }
            compose.onNodeWithText("First artist").assertExists()
            compose.runOnIdle { player.setMediaItem(MediaItem.Builder().setUri("file:///two").setMediaId("two").build()) }
            compose.onNodeWithText("missing").assertExists()
        } finally {
            compose.runOnIdle { player.release() }
        }
    }

    @Test fun twoStaleUpdatesDoNotRestoreOldCreditsOrLinks() {
        fun credit(name: String) = MediaMetadata.Builder().setArtist(name)
            .setExtras(android.os.Bundle().apply {
                putString(dev.lelonio.square.ui.EXTRA_ARTIST_URI, "artist:$name")
                putStringArrayList(dev.lelonio.square.ui.EXTRA_ARTIST_NAMES, arrayListOf(name))
                putStringArrayList(dev.lelonio.square.ui.EXTRA_ARTIST_URIS, arrayListOf("artist:$name"))
            }).build()
        val player = compose.runOnIdle { ExoPlayer.Builder(RuntimeEnvironment.getApplication()).build() }
        var merged = credit("Old")
        val partial = object : ForwardingPlayer(player) {
            override fun getMediaMetadata() = merged
        }
        lateinit var state: androidx.compose.runtime.State<PlaybackState>
        fun next(id: String, data: MediaMetadata = MediaMetadata.EMPTY) {
            compose.runOnIdle { player.setMediaItem(MediaItem.Builder().setUri("file:///$id")
                .setMediaId(id).setMediaMetadata(data).build()) }
            compose.waitForIdle()
        }
        try {
            next("first", merged)
            compose.setContent { state = rememberPlaybackState(partial) }
            compose.runOnIdle { assertEquals("Old", state.value.artist) }
            next("second")
            repeat(2) { update ->
                compose.runOnIdle { player.shuffleModeEnabled = update == 0 }
                compose.runOnIdle {
                    assertEquals("", state.value.artist)
                    assertNull(state.value.artistUri)
                    assertTrue(state.value.artists.isEmpty())
                }
            }
            merged = merged.buildUpon().setArtist("Current").build()
            compose.runOnIdle { player.shuffleModeEnabled = true }
            compose.runOnIdle {
                assertEquals("Current", state.value.artist)
                assertNull(state.value.artistUri)
                assertTrue(state.value.artists.isEmpty())
            }
            merged = credit("Current")
            compose.runOnIdle { player.shuffleModeEnabled = false }
            compose.runOnIdle {
                assertEquals("Current", state.value.artist)
                assertEquals("artist:Current", state.value.artistUri)
                assertEquals("Current", state.value.artists.single().name)
            }
            next("third", credit("Queue"))
            compose.runOnIdle {
                assertEquals("Queue", state.value.artist)
                assertEquals("artist:Queue", state.value.artistUri)
                assertEquals("Queue", state.value.artists.single().name)
            }
        } finally { compose.runOnIdle { player.release() } }
    }
}
