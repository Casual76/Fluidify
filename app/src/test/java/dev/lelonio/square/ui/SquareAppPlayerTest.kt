package dev.lelonio.square.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import dev.lelonio.square.R
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.auth.LocalSpotifyAuthority
import dev.lelonio.square.auth.TokenStore
import dev.lelonio.square.auth.WebApiAccount
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.PlaybackStore
import dev.lelonio.square.data.SavedPlayback
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.shadows.ShadowApplication

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = SquareApplication::class, qualifiers = "it-w440dp-h900dp-mdpi",
    shadows = [SquareAppPlayerTest.NoStartup::class])
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class SquareAppPlayerTest {
    @Implements(SquareApplication::class)
    class NoStartup : ShadowApplication() {
        @RealObject lateinit var app: SquareApplication
        @Implementation fun onCreate() = Unit

        // Empty accounts keep the real view model signed out on a JVM without AndroidKeyStore.
        private fun emptyStore(name: String) = TokenStore(app.getSharedPreferences(name, Context.MODE_PRIVATE),
            name, { "test" }, { _, _ -> error("No sign-in in this test") }, { 0L })
        private val playback by lazy { emptyStore("empty-playback") }
        private val web by lazy {
            WebApiAccount(app.getSharedPreferences("web", Context.MODE_PRIVATE),
                LocalSpotifyAuthority.forContext(app)) { _, _ -> emptyStore("empty-web") }
        }
        @Implementation fun getTokenStore() = playback
        @Implementation fun getWebApi() = web
    }

    @get:Rule val compose = createComposeRule()

    @Test fun openingThePlayerHidesBothHomeAndTheTabBarUntilItCloses() {
        val app = ApplicationProvider.getApplicationContext<SquareApplication>()
        app.preferences.setOnboarded(true)
        val track = CatalogTrack("local:track:1", "Song", "Band", durationMs = 60_000)
        PlaybackStore(app).save(SavedPlayback(listOf(track), index = 0, positionMs = 16_000))
        var request by mutableIntStateOf(0)
        var opened = 0
        compose.setContent {
            SquareApp(player = null, openPlayer = request, onPlayerOpened = { opened++ },
                openSpotifyLogin = { _, _ -> null }, onPlay = { _, _, _, _, _, _ -> },
                onEnqueue = {}, onEnqueueAll = {}, onEnqueueWrapped = { _, _ -> })
        }
        val home = compose.onNodeWithText(app.getString(R.string.unofficial_client))
        val search = compose.onNodeWithContentDescription(app.getString(R.string.search))
        home.assertExists()
        search.assertExists()

        // Follow the notification path while the controller is still connecting.
        compose.runOnIdle { request++ }
        compose.mainClock.advanceTimeBy(1_000)
        home.assertDoesNotExist()
        search.assertDoesNotExist()
        assertEquals("the request is not known to be done", 1, opened)
        compose.onNodeWithContentDescription(app.getString(R.string.close)).performClick()
        compose.mainClock.advanceTimeBy(1_000)
        home.assertExists()
        search.assertExists()
    }

    /** Until then an activity made again has to ask again; see `MainActivity.answerWaiting`. */
    @Test fun aRequestFromOutsideIsDoneOnlyOnceItHasBeen() {
        val app = ApplicationProvider.getApplicationContext<SquareApplication>()
        app.preferences.setOnboarded(true)
        var link by mutableStateOf<LinkRequest?>(null)
        var players = 0
        val links = mutableListOf<LinkRequest>()
        compose.setContent {
            SquareApp(player = null, openPlayer = 1, link = link,
                onPlayerOpened = { players++ }, onLinkOpened = { links += it },
                openSpotifyLogin = { _, _ -> null }, onPlay = { _, _, _, _, _, _ -> },
                onEnqueue = {}, onEnqueueAll = {}, onEnqueueWrapped = { _, _ -> })
        }
        compose.mainClock.advanceTimeBy(1_000)
        compose.runOnIdle {
            assertEquals("there is no song to open the player onto", 0, players)
            assertEquals(emptyList<LinkRequest>(), links)
            link = LinkRequest("spotify:album:6dVIqQ8qmQ5GBnJ9shOYGE", 1)
        }
        compose.mainClock.advanceTimeBy(1_000)
        compose.runOnIdle { assertEquals(listOf(LinkRequest("spotify:album:6dVIqQ8qmQ5GBnJ9shOYGE", 1)), links) }
    }
}
