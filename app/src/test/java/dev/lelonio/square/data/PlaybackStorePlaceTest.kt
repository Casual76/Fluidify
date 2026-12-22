// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.data

import android.content.Context
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** R-25 (21/12): a long queue is written off the main thread, and every ten seconds only its place is. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, manifest = Config.NONE, sdk = [35])
class PlaybackStorePlaceTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val raw get() = context.getSharedPreferences("square_playback", Context.MODE_PRIVATE).getString("state", null)
    private fun queue(name: String, songs: Int = 3) =
        SavedPlayback(List(songs) { CatalogTrack("spotify:track:$name$it", "$name $it", "Artist") }, index = 1, positionMs = 1_000)

    @After fun clear() = PlaybackStore(context).clear()

    @Test fun whatWasSavedIsThereAtOnceAndOnDiskAfterwards() {
        val saved = queue("a", 5_000)
        PlaybackStore(context).save(saved)
        assertEquals(saved, PlaybackStore(context).load())
        PlaybackStore(context).sync()
        assertTrue(checkNotNull(raw).contains("spotify:track:a4999"))
        assertEquals(saved, PlaybackStore(context).load())
    }

    @Test fun thePlaceIsSavedWithoutTheQueue() {
        val store = PlaybackStore(context)
        store.save(queue("a"))
        store.savePlace(20_000)
        assertEquals(20_000L, store.load()?.positionMs)
        store.sync()
        val written = raw
        store.savePlace(30_000)
        assertEquals(30_000L, PlaybackStore(context).load()?.positionMs)
        assertEquals("the queue was written again for its place", written, raw)
    }

    @Test fun thePlaceOfAnOlderQueueIsNotTheNewOnes() {
        val store = PlaybackStore(context)
        store.save(queue("a"))
        store.savePlace(90_000)
        store.save(queue("b"))
        assertEquals(1_000L, store.load()?.positionMs)
        store.sync()
        assertEquals(1_000L, store.load()?.positionMs)
        assertEquals("spotify:track:b1", store.load()?.tracks?.get(1)?.uri)
    }

    @Test fun whatIsClearedDoesNotComeBack() {
        val store = PlaybackStore(context)
        store.save(queue("a"))
        store.clear()
        store.sync()
        assertNull(store.load())
        assertNull(raw)
    }

    @Test fun aQueueSavedByAnEarlierVersionIsStillRead() {
        context.getSharedPreferences("square_playback", Context.MODE_PRIVATE).edit().putString("state",
            """{"tracks":[{"uri":"spotify:track:old","name":"Old","artist":"A"}],"index":0,"positionMs":5000}""").commit()
        assertEquals(5_000L, PlaybackStore(context).load()?.positionMs)
    }
}
