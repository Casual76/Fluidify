package dev.lelonio.square.ui.playlist

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.lelonio.square.data.PreferencesStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** L11 (Square d188e86a): every playlist keeps its own order, and nothing else's. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], application = Application::class)
class L11TrackOrderPerPageTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val disk get() = context.getSharedPreferences("square_preferences", Context.MODE_PRIVATE)
    private val a = "spotify:playlist:a"
    private val b = "spotify:playlist:b"

    @Before fun clean() {
        disk.edit().clear().commit()
    }

    @Test fun sortingOnePlaylistLeavesTheOthersInTheirOwnOrder() {
        val store = PreferencesStore(context)
        store.setTrackSort(a, "TITLE")
        store.setTrackSortDescending(a, true)
        assertEquals(PreferencesStore.TrackOrder("TITLE", true), store.trackOrders.value[a])
        assertNull(store.trackOrders.value[b])

        store.setTrackSort(b, "ADDED")
        assertEquals("TITLE", store.trackOrders.value[a]?.sort)
        assertEquals(PreferencesStore.TrackOrder("ADDED", false), store.trackOrders.value[b])
        // A page never sorted starts in Spotify's order.
        assertEquals(PreferencesStore.TrackOrder(), store.unsortedOrder())
    }

    @Test fun theOrdersSurviveTheStoreBeingMadeAgain() {
        val first = PreferencesStore(context)
        first.setTrackSort(a, "DURATION")
        // Only the direction, on a page never sorted: it is kept, in the page's own order.
        first.setTrackSortDescending(b, true)

        val again = PreferencesStore(context).trackOrders.value
        assertEquals(PreferencesStore.TrackOrder("DURATION", false), again[a])
        assertEquals("ORIGINAL", again[b]?.sort)
        assertTrue(again[b]?.descending == true)
    }

    @Test fun spotifysOrderForwardsLeavesNothingBehind() {
        val store = PreferencesStore(context)
        store.setTrackSort(a, "TITLE")
        store.setTrackSort(a, "ORIGINAL")
        assertNull(store.trackOrders.value[a])
        assertFalse(disk.contains("track_order:$a"))
        assertFalse(disk.contains("track_direction:$a"))
        assertTrue(PreferencesStore(context).trackOrders.value.isEmpty())
    }

    @Test fun onlyTheLast200PagesAreRemembered() {
        val store = PreferencesStore(context)
        (1..205).forEach { store.setTrackSort("spotify:playlist:$it", "TITLE") }
        assertEquals(200, store.trackOrders.value.size)
        assertNull(store.trackOrders.value["spotify:playlist:5"])
        assertEquals("TITLE", store.trackOrders.value["spotify:playlist:6"]?.sort)
        assertFalse(disk.contains("track_order:spotify:playlist:1"))
        // Sorting an old one again brings it to the front rather than dropping it.
        store.setTrackSort("spotify:playlist:6", "ADDED")
        store.setTrackSort("spotify:playlist:300", "TITLE")
        assertEquals("ADDED", store.trackOrders.value["spotify:playlist:6"]?.sort)
        assertNull(store.trackOrders.value["spotify:playlist:7"])
        assertEquals(200, PreferencesStore(context).trackOrders.value.size)
    }

    @Test fun theOldSharedOrderIsMovedAsideOnceAndAppliedToNoPage() {
        disk.edit().putString("track_sort", "TITLE").putBoolean("track_sort_descending", true).commit()
        val store = PreferencesStore(context)
        assertTrue(store.trackOrders.value.isEmpty())
        assertFalse(disk.contains("track_sort"))
        assertFalse(disk.contains("track_sort_descending"))
        assertEquals("TITLE,true", disk.getString("track_order_legacy", null))
    }
}
