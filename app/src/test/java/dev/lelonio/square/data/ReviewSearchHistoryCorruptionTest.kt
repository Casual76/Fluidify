package dev.lelonio.square.data

import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class ReviewSearchHistoryCorruptionTest {
    @Test fun anInvalidLegacyRowDoesNotEraseItsValidNeighboursOnFirstWrite() = runTest {
        val context = accountDataTestContext()
        val fixture = AccountLocalDataFixture()
        val account = fixture.connect()
        val prefs = context.getSharedPreferences("square_search_history", 0)
        prefs.edit().putString(
            "tracks:v2:${account.namespace}",
            """[{"uri":"spotify:track:old","name":"Old","artist":"Artist"},{"uri":6}]""",
        ).commit()
        val store = SearchHistoryStore(context, fixture.accounts, StandardTestDispatcher(testScheduler))
        val album = SearchItem("spotify:album:new", "Album", "", null)
        store.record(account, album)
        assertEquals(listOf(album.uri, "spotify:track:old"), store.entries.value.map { it.uri })
        assertFalse(prefs.contains("tracks:v2:${account.namespace}"))
        val reopened = SearchHistoryStore(context, fixture.accounts, StandardTestDispatcher(testScheduler))
        assertEquals(store.entries.value, reopened.entries.value)
    }

    @Test fun invalidNewJsonDoesNotOvershadowAReadableLegacyList() = runTest {
        val context = accountDataTestContext()
        val fixture = AccountLocalDataFixture()
        val account = fixture.connect()
        val prefs = context.getSharedPreferences("square_search_history", 0)
        prefs.edit()
            .putString("entries:v3:${account.namespace}", "[")
            .putString(
                "tracks:v2:${account.namespace}",
                """[{"uri":"spotify:track:old","name":"Old","artist":"Artist"}]""",
            ).commit()
        val store = SearchHistoryStore(context, fixture.accounts, StandardTestDispatcher(testScheduler))
        val album = SearchItem("spotify:album:new", "Album", "", null)
        store.record(account, album)
        assertEquals(listOf(album.uri, "spotify:track:old"), store.entries.value.map { it.uri })
        assertFalse(prefs.contains("tracks:v2:${account.namespace}"))
        val reopened = SearchHistoryStore(context, fixture.accounts, StandardTestDispatcher(testScheduler))
        assertEquals(store.entries.value, reopened.entries.value)
    }

    @Test fun anEmptyNewListIsDifferentFromUnreadableHistory() = runTest {
        val context = accountDataTestContext()
        val fixture = AccountLocalDataFixture()
        val account = fixture.connect()
        val prefs = context.getSharedPreferences("square_search_history", 0)
        prefs.edit()
            .putString("entries:v3:${account.namespace}", "[]")
            .putString("tracks:v2:${account.namespace}", """[{"uri":"spotify:track:old","name":"Old","artist":"Artist"}]""")
            .commit()
        val store = SearchHistoryStore(context, fixture.accounts, StandardTestDispatcher(testScheduler))
        assertEquals(emptyList<SearchHistoryEntry>(), store.entries.value)

        prefs.edit().putString("entries:v3:${account.namespace}", """[{}, {"track":{"uri":"spotify:track:good","name":"Good","artist":"Artist"}}]""").commit()
        val reopened = SearchHistoryStore(context, fixture.accounts, StandardTestDispatcher(testScheduler))
        assertEquals(listOf("spotify:track:good"), reopened.entries.value.map { it.uri })
    }
}
