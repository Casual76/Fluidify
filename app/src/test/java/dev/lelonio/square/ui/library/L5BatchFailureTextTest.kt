package dev.lelonio.square.ui.library

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.lelonio.square.R
import dev.lelonio.square.data.CatalogPlaylist
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** L5: the write goes through the account's session, so a batch that stops never blames the key. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], application = Application::class)
class L5BatchFailureTextTest {
    @Test fun aStoppedBatchSaysHowFarItGotAndThatThePlaylistMayNotBeYours() {
        val resources = ApplicationProvider.getApplicationContext<Application>().resources
        val batch = BatchAdd(
            destination = CatalogPlaylist("spotify:playlist:P", "Roadtrip"),
            uris = List(250) { "spotify:track:$it" }, added = 100, running = false,
        )
        val said = batchFailureText(resources, batch)
        assertEquals(
            resources.getString(R.string.batch_partial, 100, 250, "Roadtrip") + "\n" +
                resources.getString(R.string.add_failed, "Roadtrip"),
            said,
        )
        assertFalse(said.contains("key", ignoreCase = true))
    }

    /** Of songs nobody knows about it says so, and what to do: that depends on whether the app can still look for them. */
    @Test fun songsNobodyAnsweredForAreNotSaidToBeOut() {
        val resources = ApplicationProvider.getApplicationContext<Application>().resources
        val batch = BatchAdd(
            destination = CatalogPlaylist("spotify:playlist:P", "Roadtrip"),
            uris = List(250) { "spotify:track:$it" }, added = 100, running = false, error = "", inDoubt = true, mark = "7-00",
        )
        // And the hundred are those confirmed, not those that are there: it is not known how many are.
        val soFar = resources.getString(R.string.batch_confirmed, 100, 250, "Roadtrip") + "\n"
        assertEquals(soFar + resources.getString(R.string.batch_unconfirmed), batchFailureText(resources, batch))
        assertEquals(soFar + resources.getString(R.string.batch_unknown, "Roadtrip"), batchFailureText(resources, batch.copy(mark = null)))
    }
}
