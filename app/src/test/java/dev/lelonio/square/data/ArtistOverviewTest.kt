package dev.lelonio.square.data

import android.app.Application
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The artist page as the gateway's `queryArtistOverview` answers it (C1, C7,
 * C22, L9). The fixture is invented, in the shape of a real answer.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, manifest = Config.NONE, sdk = [35])
class ArtistOverviewTest {

    private val json = checkNotNull(javaClass.classLoader?.getResource("spotify/artist-overview.json")).readText()

    @Test fun readsThePageAsTheWebPlayerShowsIt() {
        val page = ArtistOverview.parse(json)!!
        assertEquals("spotify:artist:0TestArtist00000000000", page.uri)
        assertEquals("Artista di Prova", page.name)
        assertEquals("https://i.scdn.co/image/avatar640", page.avatarUrl)
        assertEquals("https://i.scdn.co/image/header", page.headerUrl)
        assertEquals(123456, page.followers)
        assertEquals(7654321, page.monthlyListeners)
        assertEquals(true, page.following)
        assertTrue(page.hasContent)
    }

    @Test fun topSongsKeepSpotifysOrderAndLeaveOutWhatWillNotPlay() {
        val songs = ArtistOverview.parse(json)!!.topTracks
        assertEquals(listOf("Canzone Più Ascoltata", "Seconda Canzone"), songs.map { it.name })
        val first = songs.first()
        assertTrue(first.explicit)
        assertEquals(201000L, first.durationMs)
        assertEquals("spotify:album:3AlbumOne0000000000000", first.albumUri)
        assertEquals("https://i.scdn.co/image/album640", first.artworkUrl)
        assertEquals("Artista di Prova, Altro Artista", first.artist)
        assertEquals("spotify:artist:0TestArtist00000000000", first.artistUri)
        assertEquals(2, first.artists.size)
        assertFalse(songs[1].explicit)
    }

    @Test fun shelvesAreNewestFirstAndOneCardPerRecord() {
        val page = ArtistOverview.parse(json)!!
        // The edition in the same group is left out; another record with the
        // same title, in a group of its own, stays.
        assertEquals(
            listOf("spotify:album:6AlbumTwo0000000000000", "spotify:album:3AlbumOne0000000000000",
                "spotify:album:7AlbumSameName0000000"),
            page.albums.map { it.uri },
        )
        assertEquals("2022-05-06", page.albums.first().releaseDate)
        assertEquals(3, page.albumsTotal)
        assertEquals(listOf("Ultimo Singolo", "Un EP"), page.singles.map { it.title })
        assertEquals(40, page.singlesTotal)
        assertFalse(page.singles[0].isEp)
        assertTrue(page.singles[1].isEp)
        assertEquals(2025, page.singles[1].year)
        assertTrue(page.compilations.isEmpty())
    }

    @Test fun theNewestReleaseCarriesItsDayAndItsSongs() {
        val page = ArtistOverview.parse(json)!!
        val laterSingle = page.singles.first().copy(releaseDate = "2026-12-01")
        val latest = page.latestOrFromDiscography(page.albums, listOf(laterSingle))!!
        assertEquals("spotify:album:1Latest000000000000000", latest.uri)
        assertEquals("2026-11-20", latest.releaseDate)
        assertEquals(1, latest.trackCount)
        assertEquals("https://i.scdn.co/image/latest300", latest.artworkUrl)
    }

    @Test fun aMissingFeaturedReleaseUsesTheNewestDatedRecordFromTheArtistsShelves() {
        val response = JSONObject(json)
        val discography = response.getJSONObject("data").getJSONObject("artistUnion")
            .getJSONObject("discography")
        discography.put("latest", JSONObject.NULL)
        val page = ArtistOverview.parse(response.toString())!!
        assertNull(page.latest)
        val newerSingle = page.singles.first().copy(releaseDate = "2026-12-01")
        val noDate = newerSingle.copy(releaseDate = "")
        val noTitle = newerSingle.copy(title = "", releaseDate = "2026-12-05")
        assertEquals(
            newerSingle,
            page.latestOrFromDiscography(page.albums, page.singles + listOf(newerSingle, noDate, noTitle)),
        )
        assertNull(page.latestOrFromDiscography(emptyList(), listOf(noDate, noTitle)))
    }

    @Test fun aFeaturedReleaseOnItsOwnStillCountsAsGatewayContent() {
        val response = JSONObject(json)
        val artist = response.getJSONObject("data").getJSONObject("artistUnion")
        val latest = artist.getJSONObject("discography").getJSONObject("latest")
        artist.put("discography", JSONObject().put("latest", latest))
        artist.remove("relatedContent")
        assertTrue(ArtistOverview.parse(response.toString())!!.hasContent)
    }

    @Test fun playlistsPutThisIsFirstAndSkipWhatDidNotResolve() {
        val playlists = ArtistOverview.parse(json)!!.playlists
        assertEquals(listOf("This Is Artista di Prova", "Radio di Artista di Prova"), playlists.map { it.title })
        assertEquals("Con Altro Artista", playlists[1].subtitle)
    }

    @Test fun relatedArtistsAndRecordsOfOthers() {
        val page = ArtistOverview.parse(json)!!
        assertEquals(listOf("Altro Artista"), page.relatedArtists.map { it.title })
        assertEquals("https://i.scdn.co/image/other320", page.relatedArtists.single().artworkUrl)
        assertEquals("Disco di un Altro", page.appearsOn.single().title)
        assertEquals("Altro Artista", page.appearsOn.single().artists)
    }

    @Test fun theBiographyIsProse() {
        assertEquals(
            "Ha suonato con Altro Artista & amici.\n\nSecondo paragrafo.",
            ArtistOverview.parse(json)!!.biography,
        )
    }

    @Test fun anythingButAnArtistIsNoAnswer() {
        assertNull(ArtistOverview.parse("""{"data":{"artistUnion":{"__typename":"NotFound"}}}"""))
        assertNull(ArtistOverview.parse("""{"errors":[{"message":"PersistedQueryNotFound"}]}"""))
        assertNull(ArtistOverview.parse("not json"))
    }

    @Test fun anArtistWithoutFiguresHasNoneRatherThanZero() {
        val page = ArtistOverview.parse(
            """{"data":{"artistUnion":{"__typename":"Artist","uri":"spotify:artist:x","profile":{"name":"X"},
                "stats":{"followers":0}}}}""",
        )!!
        assertNull(page.followers)
        assertNull(page.monthlyListeners)
        assertNull(page.following)
        assertFalse(page.hasContent)
    }

    @Test fun aFollowThatIsNotSaidIsUnknown() {
        val page = ArtistOverview.parse(
            """{"data":{"artistUnion":{"__typename":"Artist","uri":"spotify:artist:x","saved":null}}}""",
        )!!
        assertNull(page.following)
        assertEquals(false, ArtistOverview.parse(
            """{"data":{"artistUnion":{"__typename":"Artist","uri":"spotify:artist:x","saved":false}}}""",
        )!!.following)
    }

    @Test fun aDiscographyPageAndItsCount() {
        val (singles, total) = ArtistOverview.parseDiscography(
            """{"data":{"artistUnion":{"__typename":"Artist","discography":{"singles":{"totalCount":41,"items":[
                {"releases":{"items":[{"uri":"spotify:album:a","name":"Vecchio","type":"SINGLE","date":{"year":2010},"tracks":{"totalCount":1}}]}},
                {"releases":{"items":[{"uri":"spotify:album:b","name":"Nuovo","type":"EP","date":{"year":2020,"month":3},"tracks":{"totalCount":5}}]}}
            ]}}}}}""",
            "singles",
        )!!
        assertEquals(41, total)
        assertEquals(listOf("Nuovo", "Vecchio"), singles.map { it.title })
        assertEquals("2020-03", singles.first().releaseDate)
        assertNull(ArtistOverview.parseDiscography("""{"errors":[]}""", "singles"))
    }
}
