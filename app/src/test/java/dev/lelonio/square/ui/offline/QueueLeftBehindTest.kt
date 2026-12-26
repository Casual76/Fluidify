// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.offline

import androidx.test.core.app.ApplicationProvider
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.PlaybackStore
import dev.lelonio.square.data.SavedPlayback
import dev.lelonio.square.playback.PlaybackService
import dev.lelonio.square.testing.EnginePages
import dev.lelonio.square.testing.GatewayPages
import dev.lelonio.square.testing.SignedInApp
import dev.lelonio.square.testing.StillKeys
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The queue to go back to is of whoever was listening: the playback service is at rest when they sign out here. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = SquareApplication::class,
    shadows = [SignedInApp::class, EnginePages::class, GatewayPages::class, StillKeys::class])
class QueueLeftBehindTest {
    private val app get() = ApplicationProvider.getApplicationContext<SquareApplication>()
    private lateinit var phone: PagesPhone
    private val queue = SavedPlayback(listOf(CatalogTrack("spotify:track:a", "A", "Artist")), index = 0, positionMs = 40_000)

    @Before fun prepare() { phone = PagesPhone(app); phone.signIn("alba"); phone.open() }
    @After fun clear() {
        phone.dispose()
        PlaybackStore(app).clear()
        PlaybackService.authenticatedAccount()
    }

    @Test fun itGoesWithTheAccountAndTheNextOneDoesNotFindIt() {
        PlaybackStore(app).run { save(queue); sync() }
        phone.signOut()
        assertNull(PlaybackStore(app).load())
        phone.signIn("bruno")
        assertNull(PlaybackStore(app).load())
    }

    @Test fun closingAndOpeningTheAppIsNotSigningOut() {
        PlaybackStore(app).run { save(queue); sync() }
        phone.close()
        phone.open()
        assertEquals(queue, PlaybackStore(app).load())
    }
}
