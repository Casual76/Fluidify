// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui

import android.graphics.Bitmap
import android.os.Looper
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ApplicationProvider
import dev.lelonio.square.R
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.data.AccountLocalDataFixture
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.Gateway
import dev.lelonio.square.data.LikedTracks
import dev.lelonio.square.data.PathfinderKeys
import dev.lelonio.square.data.PlaybackStore
import dev.lelonio.square.data.SavedPlayback
import dev.lelonio.square.testing.InventedCovers
import dev.lelonio.square.testing.NativeAccount
import dev.lelonio.square.testing.SavedSongs
import dev.lelonio.square.testing.SignedInApp
import dev.lelonio.square.testing.StillKeys
import dev.lelonio.square.ui.theme.coverPages
import dev.lelonio.square.ui.theme.pictureToneOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * The one line every colour of the app hangs from: the root measures the playing cover and hands it down.
 *
 * The rules have proofs of their own and give themselves the measure; with that line gone they all stood, and every
 * page went back to words chosen for a cover all of one colour. So here nobody gives anything: the app, from its
 * root, a white sleeve with a red mark in the player, and a word of the Search page.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = SquareApplication::class, qualifiers = "it-w440dp-h900dp-night-mdpi",
    shadows = [SignedInApp::class, NativeAccount::class, SavedSongs::class, StillKeys::class])
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class RootPageToneTest {
    @get:Rule val compose = createComposeRule()

    @Test fun aWordOfThePageIsForTheCoverThatIsPlaying() {
        val app = ApplicationProvider.getApplicationContext<SquareApplication>()
        val account = AccountLocalDataFixture()
        val access = runBlocking { account.connect() }
        SignedInApp.account = account
        SignedInApp.likedTracks = LikedTracks(Gateway(PathfinderKeys(app)), account.accounts, lookup = { null })
        NativeAccount.connected = { account.nativeReady }
        NativeAccount.metadata = { "[]" }
        SavedSongs.read = { null }
        app.preferences.setOnboarded(true)
        val cover = InventedCovers.all.getValue("bianca, logo rosso").invoke()
        val file = File(app.cacheDir, "bianca-logo-rosso.png")
        file.outputStream().use { cover.compress(Bitmap.CompressFormat.PNG, 100, it) }
        PlaybackStore(app).save(SavedPlayback(
            listOf(CatalogTrack("local:track:1", "Song", "Band", durationMs = 60_000, artworkUrl = file.toURI().toString())),
            index = 0, positionMs = 16_000))
        runBlocking { app.searchHistory.record(access, CatalogTrack("spotify:track:before", "Cercata ieri", "Band")) }
        compose.mainClock.autoAdvance = false
        compose.setContent {
            SquareApp(player = null, openPlayer = 0, openSpotifyLogin = { _, _ -> null }, onPlay = { _, _, _, _, _, _ -> },
                onEnqueue = {}, onEnqueueAll = {}, onEnqueueWrapped = { _, _ -> })
        }
        pass()
        compose.onNodeWithContentDescription(app.getString(R.string.search)).performClick()
        pass()
        val word = colourOf(app.getString(R.string.clear))
        val pages = coverPages(pictureToneOf(cover), dark = true, amoled = false)
        assertTrue("$word is a red", Oklch.of(word).c > 0.03f)
        for (page in pages) assertTrue("$word on $page", Oklch.contrast(word, page) >= 4.5f)
    }

    /** The clock by hand, and some of the real one for what is read on another thread. */
    private fun pass() = repeat(40) {
        compose.mainClock.advanceTimeBy(50)
        Thread.sleep(25)
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun colourOf(text: String): Color {
        val layouts = mutableListOf<TextLayoutResult>()
        checkNotNull(compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().config
            .getOrNull(SemanticsActions.GetTextLayoutResult)?.action).invoke(layouts)
        return layouts.single().layoutInput.style.color
    }
}
