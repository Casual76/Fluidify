// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.offline

import android.os.Looper
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.auth.EngineCredentials
import dev.lelonio.square.data.AccountLocalDataFixture
import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.data.DownloadSettingsStore
import dev.lelonio.square.data.DownloadStore
import dev.lelonio.square.data.Gateway
import dev.lelonio.square.data.HistoryAccess
import dev.lelonio.square.data.HistoryAccount
import dev.lelonio.square.data.LikedTracks
import dev.lelonio.square.data.PathfinderKeys
import dev.lelonio.square.data.SpotifyNetworkPolicy
import dev.lelonio.square.data.writeDownloadIndexAtomically
import dev.lelonio.square.download.DownloadQueue
import dev.lelonio.square.playback.OfflineMode
import dev.lelonio.square.testing.EnginePages
import dev.lelonio.square.testing.MadeUpSpotify
import dev.lelonio.square.testing.SignedInApp
import dev.lelonio.square.ui.MainViewModel
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.robolectric.Shadows.shadowOf

/**
 * A phone with Fluidify on it, the real view model and the real account authority, whose network, process and account
 * a test moves about in the order the service does ([dev.lelonio.square.playback.PlaybackService.onSessionOutcome]).
 */
internal class PagesPhone(
    val app: SquareApplication,
    /** One for the whole life of [app]: its download store and its settings keep the first they are given. */
    val account: AccountLocalDataFixture = AccountLocalDataFixture(),
) {
    private var store = ViewModelStore()
    private var watch = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private var generation = 1_000L
    private var opened = 0
    lateinit var model: MainViewModel
        private set
    val running get() = ::model.isInitialized && watching
    private var watching = false
    var signedIn: String? = null
        private set
    /** Every state the Library and Home were drawn from since the app was opened. */
    val seen = java.util.Collections.synchronizedList(mutableListOf<MainViewModel.UiState>())
    /** What a test found missing in one of them. */
    val lost = java.util.concurrent.CopyOnWriteArrayList<String>()
    /** Called at each of them, on the thread that published it. */
    var onState: (MainViewModel.UiState) -> Unit = {}

    private val engine: AutoCloseable

    init {
        MadeUpSpotify.reset()
        SquareApplication::class.java.getDeclaredField("readTurns").run {
            isAccessible = true
            if (get(app) !is MadeUpSpotify.Turns) set(app, MadeUpSpotify.Turns())
        }
        SpotifyNetworkPolicy.setManual(false)
        engine = SpotifyNetworkPolicy.bindNative(enter = { MadeUpSpotify.take() }) {}
        OfflineMode.setManual(false); OfflineMode.setNoSession(false); OfflineMode.setSlow(false)
        EnginePages.connected = { account.nativeReady && MadeUpSpotify.reachable }
        account.logout(); account.kept = null
        SignedInApp.account = account
        SignedInApp.likedTracks = LikedTracks(Gateway(PathfinderKeys(app)), account.accounts, lookup = { null })
    }

    /** The account's access changes hands on another thread, as it does for the credential watcher and the downloads. */
    var elsewhere = false
    private fun access(change: suspend () -> Unit) {
        if (!elsewhere) return runBlocking { change() }
        var failure: Throwable? = null
        Thread { runCatching { runBlocking { change() } }.onFailure { failure = it } }.also { it.start() }.join()
        failure?.let { throw it }
    }

    private val credential get() = EngineCredentials.dir(app).resolve("reusable/credentials.json")

    /** The account signs in, on whatever is open; the engine has its session. */
    fun signIn(id: String) {
        credential.parentFile!!.mkdirs()
        credential.writeText("""{"username":"$id","auth_type":1,"auth_data":"c3ludGhldGlj"}""")
        MadeUpSpotify.session = id
        signedIn = id
        OfflineMode.setNoSession(false)
        access { account.connect(id) }
        turn()
    }

    /** Out by the Settings' own button. */
    fun signOut() {
        model.logOut()
        account.logout(); account.kept = null
        MadeUpSpotify.session = null
        signedIn = null
        turn()
    }

    fun open() {
        store = ViewModelStore()
        seen.clear()
        watch = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        model = ViewModelProvider(store, ViewModelProvider.AndroidViewModelFactory(app))[MainViewModel::class.java]
        watching = true
        watch.launch { model.state.collect { seen += it; onState(it) } }
        turn()
    }

    /** The process is gone: the screen, and what the engine knew. The account's own files stay. */
    fun close() {
        if (!running) return
        watching = false
        watch.cancel()
        store.clear()
        turn()
        account.nativeReady = false
        account.accounts.capture()
        account.history = null; account.epoch = null
        OfflineMode.setNoSession(false)
    }

    /** The app is started again: what the stores had in mind goes with the process, and only the disk is left. */
    fun newProcess(write: (java.io.File, String) -> Unit = ::writeDownloadIndexAtomically) {
        app.downloadQueue.stop()
        val accounts = account.accounts
        val settings = DownloadSettingsStore(app, accounts)
        val store = DownloadStore(app, Dispatchers.IO, write, accounts, settings = settings)
        for ((name, value) in listOf("downloadSettings" to settings, "downloads" to store, "downloadQueue" to DownloadQueue(app, store, settings))) {
            SquareApplication::class.java.getDeclaredField("$name\$delegate").run { isAccessible = true; set(app, lazyOf(value)) }
        }
    }

    /** The engine gets a session for the account that is in, as after a start or a hole. */
    fun connect() {
        val id = checkNotNull(signedIn)
        MadeUpSpotify.reachable = true
        OfflineMode.setNoSession(false)
        if (account.history == null) {
            account.history = HistoryAccess(HistoryAccount(id), ++generation)
            account.epoch = generation
        }
        account.nativeReady = true
        access { check(account.accounts.verifyNativeAccount()) }
        turn()
    }

    /** The network goes. [told]: the engine has already said that there is no session. */
    fun drop(told: Boolean = true) {
        MadeUpSpotify.reachable = false
        account.nativeReady = false
        access { account.accounts.capture() }
        turn()
        if (told) noSession()
    }

    /** What Android says of the network, whatever Spotify does. */
    fun android(works: Boolean) {
        val manager = app.getSystemService(android.net.ConnectivityManager::class.java)
        val said = org.robolectric.shadows.ShadowNetworkCapabilities.newInstance()
        if (works) shadowOf(said).addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        val on = checkNotNull(manager.activeNetwork)
        shadowOf(manager).setNetworkCapabilities(on, said)
        shadowOf(manager).networkCallbacks.toList().forEach { it.onCapabilitiesChanged(on, said) }
        turn()
    }

    /** The last network is gone, and Android says so at once; the engine may not know for a minute. */
    fun nothingAtAll() {
        val manager = app.getSystemService(android.net.ConnectivityManager::class.java)
        shadowOf(manager).networkCallbacks.toList().forEach { it.onLost(checkNotNull(manager.activeNetwork)) }
        turn()
    }

    fun noSession() { OfflineMode.setNoSession(true); turn() }

    fun tap(playlist: CatalogPlaylist): String {
        val id = "entry-${++opened}"
        model.preparePlaylistNavigation(playlist)
        model.playlistEntry(id, playlist.uri)
        check(model.selectPlaylistEntry(id, playlist.uri, model.playlistAuthority())) { "the page was refused" }
        turn()
        return id
    }

    fun leavePage(id: String) { model.selectPlaylistEntry(null); model.releasePlaylistEntry(id); turn() }

    /** What is on the screen, whatever the pages say of it. */
    val ready get() = model.state.value as? MainViewModel.UiState.Ready
    fun names() = ready?.playlists.orEmpty().map { it.name }

    fun turn() = shadowOf(Looper.getMainLooper()).idle()
    fun settle(times: Int = 6) = repeat(times) { Thread.sleep(8); shadowOf(Looper.getMainLooper()).idleFor(20, TimeUnit.MILLISECONDS) }
    /** Time goes by on the phone's clock. */
    fun pass(ms: Long) {
        // The phone's clock jumps, and the answers take their real time: a slice at a time, and each waits for the
        // answers asked for in it. Otherwise every question looks stuck for minutes, and is given up as such.
        var left = ms
        while (left > 0) {
            answered()
            shadowOf(Looper.getMainLooper()).idleFor(minOf(left, 5_000L), TimeUnit.MILLISECONDS)
            left -= 5_000L
        }
        answered()
        settle()
    }

    private fun answered() {
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        turn()
        // Still for a moment, not only for an instant: a question can be on its way to a thread that has not begun.
        var still = 0
        while (still < 3 && System.nanoTime() < end) {
            Thread.sleep(2)
            turn()
            if (MadeUpSpotify.busy) still = 0 else still++
        }
    }

    fun until(what: String, condition: () -> Boolean) {
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(20)
        while (!condition()) {
            check(System.nanoTime() < end) { "$what: ${if (running) describe() else "closed"}" }
            Thread.sleep(4)
            shadowOf(Looper.getMainLooper()).idleFor(10, TimeUnit.MILLISECONDS)
        }
    }

    fun describe() = "state=${model.state.value} albums=${model.savedAlbums.value?.size} artists=${model.followedArtists.value?.size} " +
        "shelves=${model.homeShelves.value.size} page=${model.playlist.value.let { "${it.uri} songs=${it.tracks.size} loading=${it.loading}/${it.loadingMore} error=${it.error}" }} " +
        "reads=${MadeUpSpotify.allReads()}"

    fun dispose() {
        close()
        engine.close()
        SpotifyNetworkPolicy.setManual(false)
        OfflineMode.setManual(false); OfflineMode.setNoSession(false); OfflineMode.setSlow(false)
        settle(3)
    }
}
