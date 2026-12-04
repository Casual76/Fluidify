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
    private val a = "spotify:playlist:a"
    private val b = "spotify:playlist:b"

    @Before fun clean() {
        context.getSharedPreferences("square_preferences", Context.MODE_PRIVATE).edit().clear().commit()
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

    @Test fun theOldSharedOrderIsNotAppliedToEveryPage() {
        context.getSharedPreferences("square_preferences", Context.MODE_PRIVATE).edit()
            .putString("track_sort", "TITLE").putBoolean("track_sort_descending", true).commit()
        val store = PreferencesStore(context)
        assertTrue(store.trackOrders.value.isEmpty())
        assertFalse(store.trackOrders.value.containsKey("track_sort"))
    }
}
