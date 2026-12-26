// SPDX-License-Identifier: GPL-3.0-or-later
@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.lelonio.square.ui

import android.content.Context
import android.os.Looper
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.media3.common.MediaItem
import androidx.test.core.app.ApplicationProvider
import dev.lelonio.square.R
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.auth.SpotifyOAuth
import dev.lelonio.square.auth.TokenStore
import dev.lelonio.square.data.AccountLocalDataFixture
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.Gateway
import dev.lelonio.square.data.LikedTracks
import dev.lelonio.square.data.PathfinderKeys
import dev.lelonio.square.playback.LibrespotPlayer
import dev.lelonio.square.playback.PlayQueue
import dev.lelonio.square.playback.PlaybackService
import dev.lelonio.square.testing.FakeAndroidKeyStore
import dev.lelonio.square.testing.NativeAccount
import dev.lelonio.square.testing.SavedSongs
import dev.lelonio.square.testing.SignedInApp
import dev.lelonio.square.testing.StillKeys
import dev.lelonio.square.wear.PhoneWearBridge
import dev.lelonio.square.wear.WearLink
import dev.pampa.fluidify.wear.protocol.AccountState
import dev.pampa.fluidify.wear.protocol.AuthGrant
import dev.pampa.fluidify.wear.protocol.AuthRequest
import dev.pampa.fluidify.wear.protocol.WearCodec
import dev.pampa.fluidify.wear.protocol.WearPaths
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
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
    private val stale get() = app.getString(R.string.spotify_renewal_stale)
    private val waiting get() = app.getString(R.string.spotify_renewal_waiting)
    private var action: AppNotices.Notice? = null
    private var opened = 0
    private val answer = SpotifyOAuth.Tokens("synthetic-access", "synthetic-refresh", 3_600_000L)

    @Before fun prepare() {
        runBlocking { account.connect() }
        SignedInApp.account = account
        SignedInApp.likedTracks = LikedTracks(Gateway(PathfinderKeys(app)), account.accounts, lookup = { null })
        SavedSongs.read = { null }
        NativeAccount.connected = { account.nativeReady }
        NativeAccount.metadata = { "[]" }
        // Where the made-up application keeps the playback's tokens: nobody has any yet.
        val prefs = app.getSharedPreferences("empty-playback", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val tokens = TokenStore(prefs, "empty-playback", { SpotifyOAuth.CLIENT_ID },
            { _, _ -> error("no network in this test") }, { 0L }, account.authority)
        ReflectionHelpers.setField(Shadow.extract<SignedInApp>(app), "playback\$delegate", lazyOf(tokens))
        model = ViewModelProvider(store, ViewModelProvider.AndroidViewModelFactory(app))[MainViewModel::class.java]
        scope.launch { AppNotices.stream.collect { said += it.text; if (it.retry != null) action = it } }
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
        model.toggleWatchDownload(page) { opened++ }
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
        assertEquals(app.getString(R.string.web_api_expired_action), action?.retryLabel)
        checkNotNull(action?.retry).invoke()
        assertEquals(1, opened)
    }

    @Test fun aNoticeFromAnotherLoginCannotOpenTheBrowser() {
        toggle(expected = true)
        runBlocking { account.connect() }
        checkNotNull(action?.retry).invoke()
        assertEquals(0, opened)
    }

    private fun renew(owner: String, browser: suspend () -> SpotifyOAuth.Tokens = { answer }) {
        model.signInAgain({ _, _ -> error("synthetic browser") }, identify = { token, _ ->
            assertEquals(answer.accessToken, token)
            assertFalse(app.tokenStore.isLoggedIn)
            owner
        }, authorize = { opened++; browser() })
        settle()
    }

    @Test fun whileTheBrowserIsStillWaitingKeepOffersToCancelOnlyThatAttempt() {
        val first = CompletableDeferred<SpotifyOAuth.Tokens>()
        renew("account-a") { first.await() }
        toggle(expected = true)
        assertEquals(waiting, action?.text)
        assertEquals(app.getString(R.string.wf_i10_cancel_wait), action?.retryLabel)
        val cancel = checkNotNull(action?.retry)
        cancel()
        first.complete(answer)
        settle()
        assertFalse(model.renewingSpotify.value)
        assertFalse(app.tokenStore.isLoggedIn)
        val second = CompletableDeferred<SpotifyOAuth.Tokens>()
        renew("account-a") { second.await() }
        cancel()
        assertTrue(model.renewingSpotify.value)
        assertEquals(2, opened)
        model.cancelRenewal()
    }

    @Test fun aLateAnswerCanOnlyOfferANewAttemptOnceTheSameAccountIsConfirmed() {
        var retries = 0
        scope.launch { model.retrySpotifyRenewal.collect { retries++ } }
        renew("account-a") {
            account.kept = checkNotNull(account.kept).copy(fingerprint = "replacement")
            answer
        }
        assertFalse(model.renewingSpotify.value)
        assertFalse(app.tokenStore.isLoggedIn)
        assertFalse(stale in said)
        assertTrue(runBlocking { account.accounts.verifyNativeAccount() })
        settle()
        assertEquals(stale, action?.text)
        val retry = checkNotNull(action?.retry)
        retry()
        assertEquals(1, retries)
        runBlocking { account.connect("account-b") }
        retry()
        assertEquals(1, retries)
        assertFalse(app.tokenStore.isLoggedIn)
    }

    @Test fun aFailedAnswerAfterRebindingSpeaksOnlyToTheSameAccount() {
        renew("account-a") {
            account.connect()
            throw SpotifyOAuth.BrowserDismissed()
        }
        assertEquals(stale, action?.text)
        said.clear()
        renew("account-a") {
            account.connect("account-b")
            throw SpotifyOAuth.BrowserDismissed()
        }
        assertFalse(stale in said)
        assertFalse(app.tokenStore.isLoggedIn)
        assertNull(model.otherAccount.value)
    }

    @Test fun anotherAccountIsAQuestionAndACancelledOrStaleQuestionCannotSignOut() {
        val playing = account.accounts.captureOnline()!!
        app.pinnedPlaylists.toggle(page.uri!!)
        renew("account-b")
        val first = checkNotNull(model.otherAccount.value)
        assertSame(playing, account.accounts.captureOnline())
        assertFalse(app.tokenStore.isLoggedIn)
        model.cancelRenewal()
        model.confirmSignOut(first)
        assertSame(playing, account.accounts.captureOnline())
        renew("account-b")
        val second = checkNotNull(model.otherAccount.value)
        val next = runBlocking { account.connect() }
        model.confirmSignOut(second)
        assertSame(next, account.accounts.captureOnline())
        assertTrue(app.pinnedPlaylists.isPinned(page.uri!!))
        assertFalse(app.tokenStore.isLoggedIn)
    }

    @Test fun onlyConfirmationRunsTheUsualSignOut() {
        app.pinnedPlaylists.toggle(page.uri!!)
        renew("account-b")
        assertTrue(app.pinnedPlaylists.isPinned(page.uri!!))
        model.confirmSignOut(checkNotNull(model.otherAccount.value))
        assertFalse(app.pinnedPlaylists.isPinned(page.uri!!))
        assertFalse(app.tokenStore.isLoggedIn)
        assertNull(account.accounts.capture())
    }

    @Test fun closingTheBrowserOrHavingNoNetworkDoesNotLeaveTheAccount() {
        val playing = account.accounts.captureOnline()!!
        val epoch = PlaybackService.mediaAccountEpoch
        renew(playing.account.id) { throw SpotifyOAuth.BrowserDismissed() }
        assertEquals(1, opened)
        assertFalse(model.renewingSpotify.value)
        val manager = app.getSystemService(android.net.ConnectivityManager::class.java)
        shadowOf(manager).networkCallbacks.toList().forEach { it.onLost(checkNotNull(manager.activeNetwork)) }
        settle()
        renew(playing.account.id)
        assertEquals(1, opened)
        assertSame(playing, account.accounts.captureOnline())
        assertEquals(epoch, PlaybackService.mediaAccountEpoch)
        assertFalse(app.tokenStore.isLoggedIn)
        assertNull(model.otherAccount.value)
    }

    @Test fun logoutWhileInTheBrowserDiscardsEvenAnUncooperativeReply() {
        val reply = CompletableDeferred<SpotifyOAuth.Tokens>()
        renew("account-a") { kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { reply.await() } }
        assertTrue(model.renewingSpotify.value)
        model.logOut()
        reply.complete(answer)
        settle()
        assertNull(account.accounts.capture())
        assertFalse(app.tokenStore.isLoggedIn)
        assertNull(model.otherAccount.value)
        assertFalse(stale in said)
    }

    @Test fun signingInAgainWhilePlayingKeepsTheQueueAndHomeAndAnswersTheWatch() {
        val playing = account.accounts.captureOnline()!!
        val epoch = PlaybackService.mediaAccountEpoch
        val owner = page.uri!!
        val songs = listOf("one", "two").map { CatalogTrack("spotify:track:$it", it, "Artist") }
        app.listeningHistory.connect(playing.account)
        val history = app.listeningHistory.session.value
        app.pinnedPlaylists.toggle(owner)
        app.playlistOrder.record(owner)
        app.recentContexts.record(owner, page.name, null)
        runBlocking { app.downloads.setOwner(playing, owner, songs, null) }
        val told = CopyOnWriteArrayList<AccountState>()
        val grants = CopyOnWriteArrayList<AuthGrant>()
        val link = WearLink(app, connectedNodes = { emptyList() }, putItem = {
            if (it.uri.path == WearPaths.ACCOUNT) told += WearCodec.decode(AccountState.serializer(), it.data!!)
        }, sendMessage = { _, path, bytes ->
            if (path == WearPaths.AUTH_GRANT) grants += WearCodec.decode(AuthGrant.serializer(), bytes)
        }).also { it.noteWatchSeen() }
        val bridge = PhoneWearBridge(app, link)
        ReflectionHelpers.setField(app, "wearBridge\$delegate", lazyOf(bridge))
        val queue = PlayQueue()
        ReflectionHelpers.setField(app.spotifyBackend, "queue", queue)
        var loads = 0
        var pauses = 0
        val player = LibrespotPlayer(app, Looper.getMainLooper(), queue, fadeOutThen = { it() }, fadeIn = {},
            loadQueueCommand = { _, _, _, _, _, _, _ -> loads++ }, refreshRemoteState = {},
            playCommand = {}, pauseCommand = { pauses++ }, queueIsAdopted = { true }, nativeQueueSnapshot = { "{}" },
            elsewhereCommand = { false }, elsewhereDevice = { null }, elsewherePlays = { false },
            sessionLost = { false }, networkPresent = { true }, listenerChose = {})
        player.shutdownEngineOnRelease = false
        try {
            player.setMediaItems(songs.map { MediaItem.Builder().setMediaId(it.uri).build() }, 1, 1_000L)
            player.play()
            settle()
            player.onEvent("playing", songs.last().uri, 1_000L)
            settle()
            assertTrue(player.isPlaying)
            val before = queue.items.toList()
            val reply = CompletableDeferred<SpotifyOAuth.Tokens>()
            told.clear()
            renew(playing.account.id) { reply.await() }
            assertTrue(player.isPlaying)
            assertFalse(app.tokenStore.isLoggedIn)
            reply.complete(answer)
            settle()
            assertTrue(player.isPlaying)
            assertEquals(1, loads)
            assertEquals(0, pauses)
            assertEquals(before, queue.items)
            assertEquals(1, queue.currentIndex)
            assertEquals(epoch, PlaybackService.mediaAccountEpoch)
            assertSame(playing, account.accounts.captureOnline())
            assertSame(history, app.listeningHistory.session.value)
            assertTrue(app.pinnedPlaylists.isPinned(owner))
            assertEquals(owner, app.playlistOrder.order.value.first())
            assertEquals(owner, app.recentContexts.contexts.value.first().uri)
            assertEquals(songs.map { it.uri }, app.downloads.tracksForOwner(owner).map { it.uri })
            assertEquals(playing.requestSession, told.last().localDataSession)
            runBlocking { bridge.auth.onRequest("watch", AuthRequest(7L, accountSession = playing.requestSession)) }
            assertEquals(answer.accessToken, grants.single().accessToken)
            assertEquals(playing.requestSession, grants.single().accountSession)
        } finally { player.release() }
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
