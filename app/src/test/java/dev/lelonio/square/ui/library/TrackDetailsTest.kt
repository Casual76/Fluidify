package dev.lelonio.square.ui.library

import android.app.Application
import dev.lelonio.square.data.AlbumDto
import dev.lelonio.square.data.ArtistDto
import dev.lelonio.square.data.CatalogArtist
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.TrackDto
import dev.lelonio.square.data.toCatalogTrack
import dev.lelonio.square.playback.CoreHost
import dev.lelonio.square.playback.PlayQueue
import dev.lelonio.square.playback.toQueueItem
import dev.lelonio.square.ui.components.trackMenuDestinations
import dev.lelonio.square.ui.components.trackMenuSubtitle
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * L1 (go to album / artist), L7 (explicit mark) and L8 (release date): what the
 * song's menu offers, what the queue carries to the player, and how a date is
 * written. Synthetic tracks only; nothing here reaches Spotify.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = TrackDetailsTest.Host::class)
class TrackDetailsTest {
    class Host : Application(), CoreHost { override val qualityIsAutomatic = false }

    private val song = CatalogTrack(
        uri = "spotify:track:t1",
        name = "Canzone",
        artist = "Uno, Due",
        artistUri = "spotify:artist:a1",
        artists = listOf(
            CatalogArtist("Uno", "spotify:artist:a1"),
            CatalogArtist("Due", "spotify:artist:a2"),
            CatalogArtist("Senza pagina", null),
        ),
        album = "Disco",
        albumUri = "spotify:album:d1",
        releaseDate = "2019-03-08",
        explicit = true,
    )

    @Test fun menuOffersTheAlbumAndEachArtistWithAPage() {
        val destinations = trackMenuDestinations(song)
        assertEquals("spotify:album:d1", destinations.album?.uri)
        assertEquals("Disco", destinations.album?.name)
        assertEquals(listOf("spotify:artist:a1", "spotify:artist:a2"), destinations.artists.map { it.uri })
    }

    @Test fun aSpotifySongWithoutTheAlbumAsksTheCatalogue() {
        val destinations = trackMenuDestinations(song.copy(albumUri = null, artists = emptyList()))
        assertNull(destinations.album)
        assertTrue(destinations.lookUpAlbum)
        assertTrue(destinations.offersAlbum)
        // Only the first artist's address: the first name of the joined line.
        assertEquals(listOf(CatalogArtist("Uno", "spotify:artist:a1")), destinations.artists)
    }

    @Test fun aLocalFileOffersNothing() {
        val local = CatalogTrack(uri = "local:42", name = "File", artist = "Qualcuno")
        val destinations = trackMenuDestinations(local)
        assertFalse(destinations.offersAlbum)
        assertTrue(destinations.artists.isEmpty())
    }

    @Test fun datesAreWrittenOnlyAsPreciselyAsKnown() {
        assertEquals("2019", releaseDateLabel("2019", Locale.ITALIAN))
        assertEquals("marzo 2019", releaseDateLabel("2019-03", Locale.ITALIAN))
        assertEquals("8 marzo 2019", releaseDateLabel("2019-03-08", Locale.ITALIAN))
        assertEquals("March 8, 2019", releaseDateLabel("2019-03-08", Locale.US))
        assertEquals("", releaseDateLabel(" "))
        assertEquals("sometime", releaseDateLabel("sometime"))
        assertEquals("Uno, Due · 2019", trackMenuSubtitle("Uno, Due", releaseDateLabel("2019")))
        assertEquals("Uno, Due", trackMenuSubtitle("Uno, Due", ""))
        assertEquals("2019-03-08", albumReleaseDate(listOf(song.copy(releaseDate = ""), song)))
    }

    @Test fun webApiTracksCarryTheAlbumAndItsDate() {
        val track = TrackDto(
            uri = "spotify:track:w",
            name = "Web",
            explicit = true,
            artists = listOf(ArtistDto(uri = "spotify:artist:w", name = "Artista")),
            album = AlbumDto(uri = "spotify:album:w", name = "Album", releaseDate = "2001-09"),
        ).toCatalogTrack()
        assertEquals("spotify:album:w", track.albumUri)
        assertEquals("2001-09", track.releaseDate)
        assertTrue(track.explicit)
    }

    @Test fun theQueueCarriesTheAlbumAndTheRatingToThePlayer() {
        val queue = PlayQueue()
        queue.addFromMediaItems(0, listOf(song.toQueueItem(), song.copy(uri = "spotify:track:t2", explicit = false, albumUri = null).toQueueItem()))
        assertEquals("spotify:album:d1", queue.items[0].albumUri)
        assertTrue(queue.items[0].explicit)
        assertNull(queue.items[1].albumUri)
        assertFalse(queue.items[1].explicit)
    }

    @Test fun anAlbumNamesTheArtistsOnEverySong() {
        val owner = CatalogArtist("Uno", "spotify:artist:a1")
        val guest = CatalogArtist("Ospite", "spotify:artist:g")
        val songs = listOf(
            song.copy(artists = listOf(owner, guest)),
            song.copy(uri = "spotify:track:t2", artists = listOf(owner)),
        )
        assertEquals(listOf(owner), albumArtists(songs))
        // Nobody on every song: the first song's first artist stands for the record.
        assertEquals(listOf(guest), albumArtists(listOf(song.copy(artists = listOf(guest)), song.copy(artists = listOf(owner)))))
        assertEquals(emptyList<CatalogArtist>(), albumArtists(emptyList()))
    }
}
