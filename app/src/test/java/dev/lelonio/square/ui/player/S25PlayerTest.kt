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
        org.junit.Assert.assertEquals("New artist, Guest", playbackArtist(item, stale,
            PlaybackState(mediaId = "one", artist = "First artist")))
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
}
