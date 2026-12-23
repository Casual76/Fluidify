package dev.lelonio.square.data

import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Recent searches keep artists, albums and playlists opened from the results
 * too (Alessio, 4/12, as Square): one list, keyed by address, newest first,
 * with the same limit, removal and account rules as the songs. Synthetic data.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class SearchHistoryEntriesTest {
    private val song = CatalogTrack("spotify:track:song", "Song", "Artist")
    private val artist = SearchItem("spotify:artist:a", "Some Artist", "Artist", "https://example.invalid/a.jpg")
    private val album = SearchItem("spotify:album:b", "Some Album", "Album", null)
    private val playlist = SearchItem("spotify:playlist:c", "Some Playlist", "Playlist", null)

    @Test fun songsAndOpenedPagesShareOneListNewestFirstWithoutDoubles() = runTest {
        val context = accountDataTestContext()
        val fixture = AccountLocalDataFixture()
        val a = fixture.connect()
        val store = SearchHistoryStore(context, fixture.accounts, StandardTestDispatcher(testScheduler))
        store.record(a, song)
        store.record(a, artist)
        store.record(a, album)
        store.record(a, playlist)
        store.record(a, artist.copy(title = "Renamed Artist"))
        assertEquals(
            listOf("spotify:artist:a", "spotify:playlist:c", "spotify:album:b", "spotify:track:song"),
            store.entries.value.map { it.uri },
        )
        assertEquals("Renamed Artist", store.entries.value.first().title)
        // The songs alone, for whoever only plays.
        assertEquals(listOf(song), store.tracks.value)

        val reopened = SearchHistoryStore(context, fixture.accounts, StandardTestDispatcher(testScheduler))
        assertEquals(store.entries.value, reopened.entries.value)
        assertEquals(artist, reopened.entries.value.first().context!!.toSearchItem().copy(title = "Some Artist"))
    }

    @Test fun removalAndClearWorkOnPagesAsOnSongs() = runTest {
        val context = accountDataTestContext()
        val fixture = AccountLocalDataFixture()
        val a = fixture.connect()
        val store = SearchHistoryStore(context, fixture.accounts, StandardTestDispatcher(testScheduler))
        store.record(a, song)
        store.record(a, album)
        store.remove(a, album.uri)
        assertEquals(listOf("spotify:track:song"), store.entries.value.map { it.uri })
        store.record(a, playlist)
        store.remove(a, setOf(song.uri, playlist.uri))
        assertTrue(store.entries.value.isEmpty())
        assertTrue(store.tracks.value.isEmpty())
    }

    @Test fun theLimitCountsEverythingTogether() = runTest {
        val context = accountDataTestContext()
        val fixture = AccountLocalDataFixture()
        val a = fixture.connect()
        val store = SearchHistoryStore(context, fixture.accounts, StandardTestDispatcher(testScheduler))
        store.record(a, song)
        repeat(25) { store.record(a, SearchItem("spotify:album:n$it", "Album $it", "", null)) }
        assertEquals(20, store.entries.value.size)
        assertEquals("spotify:album:n24", store.entries.value.first().uri)
        assertTrue(store.tracks.value.isEmpty())
    }

    @Test fun anotherAccountSeesNoneOfIt() = runTest {
        val context = accountDataTestContext()
        val fixture = AccountLocalDataFixture()
        val a = fixture.connect()
        val store = SearchHistoryStore(context, fixture.accounts, StandardTestDispatcher(testScheduler))
        store.record(a, artist)
        fixture.connect("account-b")
        assertTrue(store.entries.value.isEmpty())
        fixture.connect()
        assertEquals(listOf(artist.uri), store.entries.value.map { it.uri })
    }

    @Test fun theSongsOnlyListOfBeforeIsReadOnceAndReplaced() = runTest {
        val context = accountDataTestContext()
        val fixture = AccountLocalDataFixture()
        val a = fixture.connect()
        context.getSharedPreferences("square_search_history", 0).edit().putString(
            "tracks:v2:${a.namespace}",
            """[{"uri":"spotify:track:old","name":"Old","artist":"Artist"}]""",
        ).commit()
        val store = SearchHistoryStore(context, fixture.accounts, StandardTestDispatcher(testScheduler))
        assertEquals(listOf("spotify:track:old"), store.entries.value.map { it.uri })
        store.record(a, album)
        assertEquals(listOf(album.uri, "spotify:track:old"), store.entries.value.map { it.uri })
        val prefs = context.getSharedPreferences("square_search_history", 0)
        assertTrue(prefs.getString("tracks:v2:${a.namespace}", null) == null)
        store.remove(a, store.entries.value.mapTo(HashSet()) { it.uri })
        // Cleared stays cleared: the old list does not come back.
        val reopened = SearchHistoryStore(context, fixture.accounts, StandardTestDispatcher(testScheduler))
        assertTrue(reopened.entries.value.isEmpty())
    }

    @Test fun statePairsEntriesWithAuthorityLineageAcrossSwitchLogoutAndSameAccountRelogin() = runTest {
        val context = accountDataTestContext()
        val fixture = AccountLocalDataFixture()
        val store = SearchHistoryStore(context, fixture.accounts, StandardTestDispatcher(testScheduler))
        assertEquals(SearchHistorySnapshot(emptyList(), null), store.state.value)

        val a1 = fixture.connect()
        assertEquals(a1.binding.lineage, store.state.value.session)
        assertNotNull(store.state.value.session)
        store.record(a1, artist)
        assertEquals(listOf(artist.uri), store.state.value.entries.map { it.uri })
        assertEquals(a1.binding.lineage, store.state.value.session)

        val b = fixture.connect("account-b")
        assertTrue(store.state.value.entries.isEmpty())
        assertEquals(b.binding.lineage, store.state.value.session)
        assertNotEquals(a1.binding.lineage, b.binding.lineage)

        fixture.logout()
        assertEquals(SearchHistorySnapshot(emptyList(), null), store.state.value)
        assertNull(store.state.value.session)

        val a2 = fixture.connect()
        assertEquals(listOf(artist.uri), store.state.value.entries.map { it.uri })
        assertEquals(a2.binding.lineage, store.state.value.session)
        assertNotEquals(a1.binding.lineage, a2.binding.lineage)
    }
}
