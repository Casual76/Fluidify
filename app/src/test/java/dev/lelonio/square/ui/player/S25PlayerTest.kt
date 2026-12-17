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
import dev.lelonio.square.data.CatalogArtist
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.playback.toQueueItem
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

    @Test fun identicalTitlesAndArtistsUseTheCreditsMediaIdEvenWithAnEmptyQueueEntry() {
        val track = CatalogTrack("spotify:track:one", "Same title", "Artist", "artist:one",
            listOf(CatalogArtist("Artist", "artist:one")))
        val one = track.toQueueItem()
        val two = track.copy(uri = "spotify:track:two").toQueueItem()
        val empty = two.buildUpon().setMediaMetadata(MediaMetadata.EMPTY).build()
        val credits = PlaybackCredits(PlaybackState())
        val expected = credits.read(one, one.mediaMetadata)
        assertEquals(PlaybackCredit(), credits.read(empty, one.mediaMetadata))
        assertEquals(expected, credits.read(empty, two.mediaMetadata))
        val late = one.mediaMetadata.buildUpon().setArtist("Unrelated").build()
        assertEquals(expected, credits.read(empty, late))
    }

    @Test fun consecutiveTracksByTheSameArtistKeepTheLinkWhenTheNewCreditsArrive() {
        val credits = PlaybackCredits(PlaybackState())
        val first = MediaMetadata.Builder().setTitle("First").setArtist("Same artist")
            .setExtras(android.os.Bundle().apply {
                putStringArrayList(dev.lelonio.square.ui.EXTRA_ARTIST_NAMES, arrayListOf("Same artist"))
                putStringArrayList(dev.lelonio.square.ui.EXTRA_ARTIST_URIS, arrayListOf("artist:shared"))
            }).build()
        val one = MediaItem.Builder().setMediaId("one").setMediaMetadata(first).build()
        val two = MediaItem.Builder().setMediaId("two")
            .setMediaMetadata(MediaMetadata.Builder().setTitle("Second").build()).build()
        val expected = credits.read(one, first)
        assertEquals("artist:shared", expected.uri)
        repeat(2) { assertEquals(PlaybackCredit(), credits.read(two, first)) }
        val anonymous = first.buildUpon().setTitle("Second").build()
        assertEquals(expected, credits.read(two, anonymous))
        assertEquals(expected, credits.read(two, first))
        val second = first.buildUpon().setTitle("Second").setExtras(android.os.Bundle(first.extras!!).apply {
            putString(dev.lelonio.square.ui.EXTRA_ARTIST_MEDIA_ID, "two")
        }).build()
        assertEquals(expected, credits.read(two, second))
        assertEquals(expected, credits.read(two, first))
    }

    @Test fun sharedGuestDoesNotEraseTheNewLeadOrTheGuest() {
        fun song(title: String, lead: String) = MediaMetadata.Builder().setTitle(title).setArtist("$lead, X")
            .setExtras(android.os.Bundle().apply {
                putString(dev.lelonio.square.ui.EXTRA_ARTIST_URI, "artist:$lead")
                putStringArrayList(dev.lelonio.square.ui.EXTRA_ARTIST_NAMES, arrayListOf(lead, "X"))
                putStringArrayList(dev.lelonio.square.ui.EXTRA_ARTIST_URIS, arrayListOf("artist:$lead", "artist:X"))
            }).build()
        val credits = PlaybackCredits(PlaybackState())
        val first = song("First", "A")
        credits.read(MediaItem.Builder().setMediaId("one").setMediaMetadata(first).build(), first)
        val two = MediaItem.Builder().setMediaId("two")
            .setMediaMetadata(MediaMetadata.Builder().setTitle("Second").build()).build()
        val next = credits.read(two, song("Second", "B"))
        assertEquals("artist:B", next.uri)
        assertEquals(listOf(CatalogArtist("B", "artist:B"), CatalogArtist("X", "artist:X")), next.artists)
        assertEquals(next, credits.read(two, first))
    }

    @Test fun aSharedArtistWhoBecomesTheLeadKeepsTheLink() {
        fun song(title: String, vararg names: String) = MediaMetadata.Builder().setTitle(title).setArtist(names.joinToString(", "))
            .setExtras(android.os.Bundle().apply {
                putString(dev.lelonio.square.ui.EXTRA_ARTIST_URI, "artist:${names.first()}")
                putStringArrayList(dev.lelonio.square.ui.EXTRA_ARTIST_NAMES, arrayListOf(*names))
                putStringArrayList(dev.lelonio.square.ui.EXTRA_ARTIST_URIS, ArrayList(names.map { "artist:$it" }))
            }).build()
        val wrong = listOf(Pair(arrayOf("X"), false), Pair(arrayOf("X", "A"), false), Pair(arrayOf("X"), true)).mapNotNull { (names, named) ->
            val credits = PlaybackCredits(PlaybackState())
            val first = song("First", "A", "X")
            credits.read(MediaItem.Builder().setMediaId("one").setMediaMetadata(first).build(), first)
            val data = MediaMetadata.Builder().setTitle("Second").apply { if (named) setArtist(names.joinToString(", ")) }.build()
            val two = MediaItem.Builder().setMediaId("two").setMediaMetadata(data).build()
            // The old metadata can still be current for a moment, and can come back later.
            assertFalse(credits.read(two, first).containsLink("artist:A"))
            val next = credits.read(two, song("Second", *names))
            val stays = credits.read(two, first)
            "${names.toList()} named=$named: ${next.uri}, then ${stays.uri}".takeIf {
                next.uri != "artist:X" || next.artists.firstOrNull() != CatalogArtist("X", "artist:X") || stays != next }
        }
        assertEquals(emptyList<String>(), wrong)
    }

    /** A new name beside an old list is not evidence for the old links. */
    @Test fun anOldListNeverLinksANewName() {
        fun old(title: String, name: String) = MediaMetadata.Builder().setTitle(title).setArtist(name)
            .setExtras(android.os.Bundle().apply {
                putString(dev.lelonio.square.ui.EXTRA_ARTIST_URI, "artist:A")
                putStringArrayList(dev.lelonio.square.ui.EXTRA_ARTIST_NAMES, arrayListOf("A", "X"))
                putStringArrayList(dev.lelonio.square.ui.EXTRA_ARTIST_URIS, arrayListOf("artist:A", "artist:X"))
            }).build()
        for (named in listOf(false, true)) for (name in listOf("A", "X", "Z")) {
            val credits = PlaybackCredits(PlaybackState())
            val first = old("First", "A, X")
            credits.read(MediaItem.Builder().setMediaId("one").setMediaMetadata(first).build(), first)
            val data = MediaMetadata.Builder().setTitle("Second").apply { if (named) setArtist(name) }.build()
            val two = MediaItem.Builder().setMediaId("two").setMediaMetadata(data).build()
            val next = credits.read(two, old("Second", name))
            assertEquals("$name named=$named", PlaybackCredit(name), next)
        }
    }

    @Test fun currentIdentifiedMetadataCompletesANameOnlyQueueEntry() {
        val item = MediaItem.Builder().setMediaId("two")
            .setMediaMetadata(MediaMetadata.Builder().setArtist("B").build()).build()
        val complete = MediaMetadata.Builder().setArtist("B").setExtras(android.os.Bundle().apply {
            putString(dev.lelonio.square.ui.EXTRA_ARTIST_MEDIA_ID, "two")
            putString(dev.lelonio.square.ui.EXTRA_ARTIST_URI, "artist:B")
        }).build()
        val credits = PlaybackCredits(PlaybackState())
        assertEquals("artist:B", credits.read(item, complete).uri)
        assertEquals("artist:B", credits.read(item, MediaMetadata.EMPTY).uri)
    }

    @Test fun newTitleAloneCannotLinkToADifferentArtistWithTheSameName() {
        fun artist(title: String, uri: String) = MediaMetadata.Builder().setTitle(title).setArtist("Alex")
            .setExtras(android.os.Bundle().apply {
                putString(dev.lelonio.square.ui.EXTRA_ARTIST_URI, uri)
                putStringArrayList(dev.lelonio.square.ui.EXTRA_ARTIST_NAMES, arrayListOf("Alex"))
                putStringArrayList(dev.lelonio.square.ui.EXTRA_ARTIST_URIS, arrayListOf(uri))
            }).build()
        val credits = PlaybackCredits(PlaybackState())
        val first = artist("First", "artist:one")
        val one = MediaItem.Builder().setMediaId("one").setMediaMetadata(first).build()
        val two = MediaItem.Builder().setMediaId("two")
            .setMediaMetadata(MediaMetadata.Builder().setTitle("Second").build()).build()
        assertEquals("artist:one", credits.read(one, first).uri)
        val titleOnly = first.buildUpon().setTitle("Second").build()
        repeat(2) { assertEquals(PlaybackCredit("Alex"), credits.read(two, titleOnly)) }
        val second = credits.read(two, artist("Second", "artist:two"))
        assertEquals("artist:two", second.uri)
        assertEquals(listOf(CatalogArtist("Alex", "artist:two")), second.artists)
        assertEquals(second, credits.read(two, first))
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
