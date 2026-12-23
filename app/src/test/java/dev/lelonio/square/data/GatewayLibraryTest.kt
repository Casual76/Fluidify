package dev.lelonio.square.data

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The library and browse answers of the gateway (C2, C3, C6). Invented data, real shapes. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, manifest = Config.NONE, sdk = [35])
class GatewayLibraryTest {

    private val library = """
        {"data":{"me":{"libraryV3":{"__typename":"LibraryPage","totalCount":24,"items":[
          {"item":{"__typename":"ArtistResponseWrapper","data":{"__typename":"Artist",
            "uri":"spotify:artist:0First","profile":{"name":"Primo"},
            "visuals":{"avatarImage":{"sources":[
              {"url":"https://i.scdn.co/image/small","width":160,"height":160},
              {"url":"https://i.scdn.co/image/large","width":640,"height":640}]}}}}},
          {"item":{"__typename":"AlbumResponseWrapper","data":{"__typename":"Album",
            "uri":"spotify:album:1Album","name":"Un Album",
            "coverArt":{"sources":[{"url":"https://i.scdn.co/image/cover","width":300}]}}}},
          {"item":{"__typename":"PlaylistResponseWrapper","data":{"__typename":"Playlist",
            "uri":"spotify:playlist:2List"}}},
          {"item":{"__typename":"ArtistResponseWrapper","data":{"__typename":"Artist",
            "uri":"spotify:artist:3Second","profile":{"name":"Secondo"}}}}
        ]}}}}
    """.trimIndent()

    @Test fun readsTheArtistsOfALibraryPage() {
        val page = GatewayLibrary.parseArtists(library)!!
        assertEquals(24, page.total)
        assertEquals(4, page.rows)
        assertEquals(listOf("Primo", "Secondo"), page.items.map { it.title })
        assertEquals("https://i.scdn.co/image/large", page.items[0].artworkUrl)
        assertNull(page.items[1].artworkUrl)
    }

    @Test fun readsTheAlbumsOfALibraryPage() {
        val page = GatewayLibrary.parseAlbums(library)!!
        assertEquals(listOf(CatalogPlaylist("spotify:album:1Album", "Un Album", "https://i.scdn.co/image/cover")), page.items)
    }

    @Test fun anythingButALibraryPageIsNoAnswer() {
        assertNull(GatewayLibrary.parseArtists("""{"data":{"me":{"libraryV3":{"__typename":"GenericError"}}}}"""))
        assertNull(GatewayLibrary.parseAlbums("""{"errors":[{"message":"nope"}]}"""))
    }

    @Test fun theLibraryLookupIsYesNoOrNothing() {
        val answer = """{"data":{"lookup":[
            {"__typename":"LibraryLookupResult","data":{"saved":true}},
            {"__typename":"LibraryLookupResult","data":{"saved":false}}]}}"""
        assertEquals(listOf(true, false), GatewayAnswers.libraryLookup(answer, 2))
        assertNull(GatewayAnswers.libraryLookup(answer, 3))
        // An entry without a plain yes or no is not a no.
        assertNull(GatewayAnswers.libraryLookup("""{"data":{"lookup":[{"data":{}}]}}""", 1))
        assertNull(GatewayAnswers.libraryLookup("""{"data":{"lookup":[{"data":{"saved":null}}]}}""", 1))
        assertNull(GatewayAnswers.libraryLookup("""{"data":{"lookup":[{"__typename":"GenericError"}]}}""", 1))
        assertNull(GatewayAnswers.libraryLookup("""{"errors":[{"message":"PersistedQueryNotFound"}]}""", 1))
    }

    @Test fun aChangeTookOnlyWithDataAndNoErrors() {
        assertTrue(GatewayAnswers.accepted("""{"data":{"addToLibrary":{"__typename":"AddToLibraryResponse"}}}"""))
        assertFalse(GatewayAnswers.accepted("""{"errors":[{"message":"PersistedQueryNotFound"}]}"""))
        assertFalse(GatewayAnswers.accepted("""{"data":null,"errors":[{"message":"denied"}]}"""))
        assertFalse(GatewayAnswers.accepted("""{"data":null}"""))
        assertFalse(GatewayAnswers.accepted(""))
    }

    @Test fun theNewReleasesPageGivesItsRecordsWithTheirArtists() {
        val page = """
            {"data":{"browse":{"__typename":"BrowseSectionContainer","sections":{"items":[
              {"data":{"title":{"transformedLabel":"Nuove uscite per te"}},"sectionItems":{"items":[
                {"uri":"spotify:album:new1","content":{"data":{"__typename":"Album","name":"Nuovo Uno",
                  "artists":{"items":[{"profile":{"name":"Primo"}},{"profile":{"name":"Secondo"}}]},
                  "coverArt":{"sources":[{"url":"https://i.scdn.co/image/n1s","width":64},{"url":"https://i.scdn.co/image/n1","width":640}]}}}},
                {"uri":"spotify:page:category","content":{"data":{"__typename":"BrowseSectionContainer"}}},
                {"uri":"spotify:playlist:list","content":{"data":{"__typename":"Playlist","name":"Lista"}}}
              ]}},
              {"data":{"title":{"transformedLabel":"Altro"}},"sectionItems":{"items":[
                {"uri":"spotify:album:new1","content":{"data":{"__typename":"Album","name":"Nuovo Uno"}}},
                {"uri":"spotify:album:new2","content":{"data":{"__typename":"Album","name":"Nuovo Due"}}}
              ]}}
            ]}}}}
        """.trimIndent()
        val releases = GatewayBrowse.releases(page)!!
        assertEquals(listOf("Nuovo Uno", "Nuovo Due"), releases.map { it.title })
        assertEquals("Primo, Secondo", releases[0].subtitle)
        assertEquals("https://i.scdn.co/image/n1", releases[0].artworkUrl)
        assertNull(GatewayBrowse.releases("""{"errors":[{"message":"PersistedQueryNotFound"}]}"""))
    }

    /** Fifty at a time, as many as are asked for and no more: the watch asks for two hundred, and waits twelve seconds. */
    @Test fun theLibraryIsReadAPageAtATimeUpToWhatWasAskedFor() = kotlinx.coroutines.runBlocking {
        fun shelf(total: Int, lost: Int? = null, asked: MutableList<Int>): suspend (Int) -> GatewayLibrary.Page<Int>? = { from ->
            asked += from
            if (from == lost) null else (from until minOf(from + 50, total)).toList().let { GatewayLibrary.Page(it, it.size, total) }
        }
        val asked = mutableListOf<Int>()
        assertEquals((0 until 200).toList(), gatherLibrary(50, most = 200, read = shelf(1_000, asked = asked)))
        assertEquals(listOf(0, 50, 100, 150), asked)
        asked.clear()
        assertEquals((0 until 120).toList(), gatherLibrary(50, most = 200, read = shelf(120, asked = asked)))
        assertEquals(listOf(0, 50, 100), asked)
        // One lost is not a shorter library, and it is told apart from a Spotify that does not answer at all.
        var cuts = 0
        assertNull(gatherLibrary(50, 200, { cuts++ }, shelf(1_000, lost = 100, asked = asked)))
        assertEquals(1, cuts)
        assertNull(gatherLibrary(50, 200, { cuts++ }, shelf(1_000, lost = 0, asked = asked)))
        assertEquals(1, cuts)
    }
}
