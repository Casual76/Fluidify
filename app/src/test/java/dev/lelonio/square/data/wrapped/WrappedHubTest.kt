package dev.lelonio.square.data.wrapped

import android.app.Application
import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.data.HomeShelf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The shelves under the Wrapped chip (Square `e5aff719`). Invented data, real shapes. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, manifest = Config.NONE, sdk = [35])
class WrappedHubTest {

    private val page = """
        {"data":{"browse":{"sections":{"items":[
          {"data":{"title":{"transformedLabel":"Il 2026 in musica"}},
           "sectionItems":{"items":[
             {"uri":"spotify:playlist:0000000000000000000010","content":{"data":{"__typename":"Playlist",
               "name":"Le più ascoltate del 2026",
               "images":{"items":[{"sources":[
                 {"url":"https://i.scdn.co/image/small","width":300},
                 {"url":"https://i.scdn.co/image/large","width":640}]}]}}}},
             {"uri":"spotify:album:0000000000000000000011","content":{"data":{"__typename":"Album",
               "name":"Album dell'anno","coverArt":{"sources":[{"url":"https://i.scdn.co/image/album"}]}}}},
             {"uri":"spotify:page:0000000000000000000012","content":{"data":{"__typename":"BrowseSectionContainer"}}},
             {"uri":"spotify:playlist:0000000000000000000001","content":{"data":{"__typename":"Playlist",
               "name":"I tuoi brani preferiti del 2026"}}}
           ]}},
          {"data":{"title":{"transformedLabel":"Solo link"}},
           "sectionItems":{"items":[
             {"uri":"spotify:page:0000000000000000000013","content":{"data":{"__typename":"BrowseSectionContainer"}}}
           ]}},
          {"data":{},"sectionItems":{"items":[]}}
        ]}}}}
    """.trimIndent()

    @Test fun readsTheYearsPageAsShelvesOfThingsThatOpen() {
        val shelves = WrappedHub.parse(page)
        assertEquals(1, shelves.size)
        assertEquals("Il 2026 in musica", shelves[0].title)
        assertEquals(
            listOf("Le più ascoltate del 2026", "Album dell'anno", "I tuoi brani preferiti del 2026"),
            shelves[0].items.map { it.name },
        )
        assertEquals("https://i.scdn.co/image/large", shelves[0].items[0].artworkUrl)
    }

    @Test fun anAnswerThatIsNotABrowsePageIsNoShelves() {
        assertTrue(WrappedHub.parse("{}").isEmpty())
        assertTrue(WrappedHub.parse("not json").isEmpty())
        assertTrue(WrappedHub.parse("""{"data":{"browse":null}}""").isEmpty())
    }

    @Test fun theAccountsPlaylistsTakeTheNamesTheAppAlreadyKnows() {
        val own = WrappedHub.ownPlaylists(
            uris = listOf("spotify:playlist:0000000000000000000001", "spotify:playlist:0000000000000000000002"),
            known = listOf(CatalogPlaylist("spotify:playlist:0000000000000000000002", "Wrapped Mix", "https://i.scdn.co/image/mix")),
            fallbackName = "I tuoi brani preferiti del 2026",
            otherName = { n -> "Wrapped 2026 · playlist $n" },
        )
        assertEquals(listOf("I tuoi brani preferiti del 2026", "Wrapped Mix"), own.map { it.name })
        assertEquals("https://i.scdn.co/image/mix", own[1].artworkUrl)

        val unknown = WrappedHub.ownPlaylists(
            uris = listOf("spotify:playlist:0000000000000000000001", "spotify:playlist:0000000000000000000003"),
            known = emptyList(),
            fallbackName = "I tuoi brani preferiti del 2026",
            otherName = { n -> "Wrapped 2026 · playlist $n" },
        )
        assertEquals(listOf("I tuoi brani preferiti del 2026", "Wrapped 2026 · playlist 2"), unknown.map { it.name })
    }

    @Test fun theAccountsOwnShelfComesFirstAndIsNotRepeatedBelow() {
        val own = listOf(CatalogPlaylist("spotify:playlist:0000000000000000000001", "I tuoi brani preferiti del 2026"))
        val shelves = WrappedHub.shelves(own, "Solo per te", WrappedHub.parse(page))
        assertEquals(listOf("Solo per te", "Il 2026 in musica"), shelves.map { it.title })
        assertEquals(2, shelves[1].items.size)
        assertTrue(shelves[1].items.none { it.uri == "spotify:playlist:0000000000000000000001" })

        // No playlists of its own: the page alone.
        assertEquals(listOf("Il 2026 in musica"), WrappedHub.shelves(emptyList(), "Solo per te", WrappedHub.parse(page)).map { it.title })
        // A row left empty by the ones above it goes.
        val only = listOf(HomeShelf("Solo questa", own))
        assertTrue(WrappedHub.shelves(own, "Solo per te", only).none { it.title == "Solo questa" })
    }
}
