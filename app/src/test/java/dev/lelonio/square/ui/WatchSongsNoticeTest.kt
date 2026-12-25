// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui

import android.content.Context
import android.os.Looper
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import dev.lelonio.square.R
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.auth.SpotifyOAuth
import dev.lelonio.square.auth.TokenStore
import dev.lelonio.square.data.AccountLocalDataFixture
import dev.lelonio.square.data.Gateway
import dev.lelonio.square.data.LikedTracks
import dev.lelonio.square.data.PathfinderKeys
import dev.lelonio.square.testing.FakeAndroidKeyStore
import dev.lelonio.square.testing.NativeAccount
import dev.lelonio.square.testing.SavedSongs
import dev.lelonio.square.testing.SignedInApp
import dev.lelonio.square.testing.StillKeys
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.util.ReflectionHelpers

/** The engine is in and the token is gone: the music goes on, and the watch gets nothing from here. «Keep on watch» says what to do. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = SquareApplication::class, qualifiers = "it-rIT",
    shadows = [SignedInApp::class, NativeAccount::class, SavedSongs::class, StillKeys::class])
class WatchSongsNoticeTest {
    private val app: SquareApplication get() = ApplicationProvider.getApplicationContext()
    private val account = AccountLocalDataFixture()
    private val store = ViewModelStore()
    private lateinit var model: MainViewModel
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val said = CopyOnWriteArrayList<String>()
    private val page = MainViewModel.PlaylistState(uri = "spotify:playlist:corsa", name = "Corsa")
    private val notice get() = app.getString(R.string.watch_songs_sign_in_again)

    @Before fun prepare() {
        runBlocking { account.connect() }
        SignedInApp.account = account
        SignedInApp.likedTracks = LikedTracks(Gateway(PathfinderKeys(app)), account.accounts, lookup = { null })
        SavedSongs.read = { null }
        NativeAccount.connected = { account.nativeReady }
        NativeAccount.metadata = { "[]" }
        // Where the made-up application keeps the playback's tokens: nobody has any yet.
        app.getSharedPreferences("empty-playback", Context.MODE_PRIVATE).edit().clear().commit()
        model = ViewModelProvider(store, ViewModelProvider.AndroidViewModelFactory(app))[MainViewModel::class.java]
        scope.launch { AppNotices.stream.collect { said += it.text } }
        settle()
        @Suppress("UNCHECKED_CAST")
        (MainViewModel::class.java.getDeclaredMethod("get_playlist").apply { isAccessible = true }.invoke(model)
            as MutableStateFlow<MainViewModel.PlaylistState>).value = page
        said.clear()
    }

    @After fun clear() {
        store.clear()
        scope.cancel()
        FakeAndroidKeyStore.remove()
        settle()
    }

    private fun settle() = repeat(6) { Thread.sleep(15); shadowOf(Looper.getMainLooper()).idle() }
    private val kept get() = app.wearBridge.watchDownloads.keeps(page.uri!!)
    private fun toggle(expected: Boolean) {
        model.toggleWatchDownload(page)
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(8)
        while (kept != expected) {
            check(System.nanoTime() < end) { "asked of the watch: $expected, and it was not; said $said" }
            Thread.sleep(10)
            shadowOf(Looper.getMainLooper()).idle()
        }
        settle()
    }

    @Test fun withoutATokenItSaysWhatToDoAndAsksTheWatchAllTheSame() {
        toggle(expected = true)
        assertEquals(listOf(notice), said.toList())
    }

    @Test fun takingItAwayHasNothingToSay() {
        toggle(expected = true)
        said.clear()
        toggle(expected = false)
        assertEquals(emptyList<String>(), said.toList())
    }

    @Test fun withATokenThereIsNothingToSay() {
        app.getSharedPreferences("empty-playback", Context.MODE_PRIVATE).edit().putString("refresh_token", "synthetic").commit()
        toggle(expected = true)
        assertEquals(emptyList<String>(), said.toList())
    }

    /** The session is there, and cannot be read for a moment: signing out would throw it away. */
    @Test fun whileTheKeystoreDoesNotAnswerNobodyIsToldToLeave() {
        FakeAndroidKeyStore.install()
        TokenStore(app).save(SpotifyOAuth.Tokens("synthetic", "synthetic", System.currentTimeMillis() + 3_600_000))
        FakeAndroidKeyStore.ill = true
        val waiting = TokenStore(app)
        assertTrue(waiting.isLoggedIn)
        ReflectionHelpers.setField(Shadow.extract<SignedInApp>(app), "playback\$delegate", lazyOf(waiting))
        toggle(expected = true)
        assertEquals(emptyList<String>(), said.toList())
    }
}
