package dev.lelonio.square

import android.app.Application
import dev.antigravity.fluidengine.diagnostics.FluidDiagnostics
import dev.antigravity.fluidengine.diagnostics.FluidDiagnosticsConfig
import dev.antigravity.fluidengine.diagnostics.FluidDiagnosticsConsent
import dev.antigravity.fluidengine.config.followRemoteConfig
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareFiles
import dev.antigravity.fluidengine.foundation.lab.FluidLab
import dev.antigravity.fluidengine.storage.EngineSettingsStore
import dev.lelonio.square.auth.TokenStore
import dev.lelonio.square.auth.WebApiAccount
import dev.lelonio.square.data.ContextCacheStore
import dev.lelonio.square.data.LanguageStore
import dev.lelonio.square.data.PlaylistOrderStore
import dev.lelonio.square.data.PreferencesStore
import dev.lelonio.square.data.RecentStore
import dev.lelonio.square.data.ApiFactory
import dev.lelonio.square.data.SpotifyApi
import dev.lelonio.square.ui.theme.FluidifyDefaultAccentSettings
import dev.lelonio.square.ui.theme.accentSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import dev.lelonio.square.nativecore.NativeBridge

/**
 * Manual dependency container.
 *
 * Small enough not to need a DI framework, and keeping it explicit makes the
 * one thing that matters obvious: a single [TokenStore] instance, so token
 * refreshes really are serialised across the whole process.
 */
class SquareApplication : Application(), dev.lelonio.square.playback.CoreHost, coil.ImageLoaderFactory {
    override fun newImageLoader(): coil.ImageLoader = coil.ImageLoader.Builder(this)
        .okHttpClient { dev.lelonio.square.data.SpotifyMediaClient.create() }
        // A cover's address names the picture, so the copy on the phone never goes out of date. Asking whether it had
        // is what lost the covers with no network. Coil keeps it within its limit (2% of the disk, 250 MB at most).
        .respectCacheHeaders(false)
        .build()

    /** Observation is inert: no Bluetooth/service creation or automatic consent. */
    val airPodsVisibility = dev.lelonio.square.airpods.runtime.AirPodsAppVisibility()

    /** Optional process host. Installation never grants consent or starts a Bluetooth session. */
    var airPodsRuntime: dev.lelonio.square.airpods.runtime.android.AirPodsAndroidController? = null
        private set

    internal val experimentLab by lazy {
        // Settings -> App -> Experimental features (engine F8.92): Soloist first.
        FluidLab.create(this, FluidifyExperiments.all())
    }

    /**
     * The engine's half of the app's manifest (`engine.flags`): what can switch an experiment
     * off for everyone (`experiment.<key>.off`) or hide it, without a new build. The same file
     * the updater reads; cached, and read again at most every six hours.
     */
    internal val remoteConfig by lazy {
        dev.antigravity.fluidengine.config.EngineRemoteConfig(
            http = dev.antigravity.fluidengine.net.EngineHttp(userAgent = "Fluidify/${BuildConfig.VERSION_NAME}"),
            cache = dev.antigravity.fluidengine.storage.EngineConfigCache(this),
            source = dev.antigravity.fluidengine.config.EngineConfigSource(
                manifestUrl = dev.lelonio.square.update.FluidifyUpdates.MANIFEST_URL,
                applicationId = packageName,
            ),
        )
    }

    internal val diagnostics by lazy {
        FluidDiagnostics.install(this, FluidDiagnosticsConfig(getString(R.string.app_name), endpoint = null))
            .also {
                it.includeExperiments(experimentLab)
                if (it.consent.value == FluidDiagnosticsConsent.NotAsked) it.setConsent(false)
            }
    }

    override fun onCreate() {
        super.onCreate()
        dev.lelonio.square.playback.soloist.Soloist.configurePolicySource(
            dev.lelonio.square.update.FluidifyUpdates.MANIFEST_URL,
        )
        crashesWentTo = Thread.getDefaultUncaughtExceptionHandler()
        started = true
        diagnostics
        // Restore the manual network prohibition before starting any Spotify work.
        downloadSettings.offlineMode.value
        // The Lab follows the manifest's flags (the cached copy at once, then a refresh when it
        // is old), and Soloist follows the Lab: before anything can ask whether it is on.
        run {
            appScope.launch(Dispatchers.IO) {
                try {
                    FluidShareFiles.clean(this@SquareApplication)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Cleaning the share cache is best-effort.
                }
                dev.lelonio.square.playback.soloist.Soloist.cleanStraysOnStartup(this@SquareApplication)
                // The APK this version was installed from, about 20 MB: 2.0 left one behind at every update.
                runCatching {
                    val installed = packageManager.getPackageInfo(packageName, 0).lastUpdateTime
                    java.io.File(cacheDir, "engine_updates").listFiles()?.filter { it.lastModified() < installed }?.forEach { it.delete() }
                }
            }
            // VETRO: the app's old glass numbers to the engine's shared slider, once (GlassMigration),
            // written against what Pampa Store answers (revisione, grave 2; ricontrollo, medio).
            appScope.launch(Dispatchers.IO) {
                runCatching {
                    dev.lelonio.square.data.GlassMigration.run(
                        ledger = glass,
                        store = engineSettingsStore,
                        askStore = {
                            dev.lelonio.square.data.GlassMigration.askStore(
                                dev.antigravity.fluidengine.account.PampaAccount.client(this@SquareApplication),
                                PampaStoreReadMillis,
                            )
                        },
                    )
                }.onFailure { if (it is CancellationException) throw it }
            }
            experimentLab.followRemoteConfig(remoteConfig, appScope)
            if (FluidifyExperiments.wantsManifest(experimentLab) && !dev.lelonio.square.data.SpotifyNetworkPolicy.manual.value) {
                appScope.launch { runCatching { remoteConfig.refreshIfStale() } }
            }
            FluidifyExperiments.linkSoloist(this, experimentLab, appScope)
            // Soloist's log in «Report a problem» (engine R25, F8.94): only where Soloist exists,
            // a build that carries it on a phone that can run it. Read only when a report is sent.
            if (dev.lelonio.square.playback.soloist.SoloistRuntime.packaged) appScope.launch {
                if (dev.lelonio.square.playback.soloist.SoloistRuntime.isSupported(this@SquareApplication)) {
                    // Its name in the app's languages (engine F8.98).
                    FluidDiagnostics.addSection(
                        FluidifyExperiments.SOLOIST_KEY,
                        titleRes = R.string.feedback_section_soloist,
                    ) { dev.lelonio.square.ui.soloist.SoloistSetup.reportSection(this@SquareApplication) }
                }
            }
        }
        var previousAccount: String? = null
        var firstAccount = true
        accountLocalData.observe { access ->
            val account = access?.account?.id
            val soloistHome = dev.lelonio.square.playback.soloist.SoloistRuntime.home(this)
            val lostAccount = previousAccount != null && previousAccount != account ||
                firstAccount && account == null && java.io.File(soloistHome, "engine.json").isFile
            val initial = firstAccount
            firstAccount = false
            previousAccount = account
            if (lostAccount) dev.lelonio.square.data.SpotifyJam.reset()
            if (dev.lelonio.square.playback.soloist.SoloistRuntime.packaged) {
                val online = access?.origin == dev.lelonio.square.data.AccountLocalDataCoordinator.Origin.ONLINE
                dev.lelonio.square.playback.soloist.Soloist.publishAccount(this, account.takeIf { online }, lostAccount, initial, account)
            }
        }
        airPodsVisibility.attach(this)
        airPodsRuntime = dev.lelonio.square.airpods.runtime.AirPodsApplicationStartup.install(
            this,
            airPodsVisibility.active,
        ) {
            dev.lelonio.square.airpods.runtime.media.AndroidAirPodsMediaRuntime(
                this,
                local = dev.lelonio.square.playback.PlaybackAirPodsMediaBridge,
            )
        }.onFailure {
            // Optional controls must not prevent the music app from starting. No private data.
            android.util.Log.w("FluidifyAirPods", "Optional host unavailable: ${it.javaClass.simpleName}")
        }.getOrNull()
        // Before anything can read or write them. The service used to do this on
        // creation, which is late: the player screen and the media session both
        // exist by then and either can announce a default that would be saved
        // over what the listener had set.
        dev.lelonio.square.playback.AudioEffects.load(this)

        // Where the extras live, and which tracks are worth keeping them for.
        // Attached here rather than in the service: Catalog reaches for it on
        // any thread and long before anything has started playing.
        dev.lelonio.square.download.DownloadExtras.attach(downloads.root) {
            downloads.isDownloaded(it)
        }

        appScope.launch {
            listeningHistory.session.collect { accountLocalData.historyChanged() }
        }

        // The home screen follows the theme setting, and it has to be told.
        //
        // A widget's colours are resolved when it composes, which it does when its state changes —
        // and the theme is not part of its state, so a page that was black would have stayed light
        // on the home screen until the next track. Here rather than in the preferences, which have
        // no business knowing what a widget is, and rather than in the settings screen, which is not
        // the only thing that can change this. The language the same: nobody is told of it, and the card went on in
        // the old one until the next song (B-12). When the words have changed, not when the choice has (N-8).
        appScope.launch {
            val drawn = if (language.changedWhileClosed) 0 else 1
            combine(preferences.themeMode, fallbackAccent, language.spoken, ::Triple).drop(drawn).collect {
                dev.lelonio.square.widget.media.NowPlayingWidgetBridge
                    .redraw(this@SquareApplication)
            }
        }

        // Metered, roaming, saving battery, hot (E-309): for the engine's own pieces, which then say that an update can
        // wait. Downloads of songs and the music do not ask here. Read off this thread, once for the process.
        dev.antigravity.fluidengine.net.EngineConditions.install(this)

        // Not a feature: a line in the log saying whether this install has been
        // compiled ahead of time yet. See reportProfileStatus.
        reportProfileStatus(
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob()),
        )
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        language.configurationChanged(newConfig)
    }

    /**
     * Never on a phone: only an emulated process ends this way, as each test does. What
     * [onCreate] started ends with it, instead of meeting the next test's empty system.
     */
    override fun onTerminate() {
        kotlinx.coroutines.runBlocking {
            kotlinx.coroutines.withTimeoutOrNull(TerminateWaitMillis) { appScope.coroutineContext.job.cancelAndJoin() }
        }
        // The diagnostics close the process at an error nobody took. Left there, one in a thread of a test already
        // over closed the whole run, in the middle of another test (code 10).
        if (started) Thread.setDefaultUncaughtExceptionHandler(crashesWentTo)
        dev.antigravity.fluidengine.net.EngineConditions.uninstall()
        dev.antigravity.fluidengine.foundation.FluidDeviceConditions.reset()
        super.onTerminate()
    }

    private var started = false
    private var crashesWentTo: Thread.UncaughtExceptionHandler? = null

    val tokenStore: TokenStore by lazy { TokenStore(this) }

    /**
     * Whether Spotify can be used, which is not the same as holding a token.
     *
     * The engine keeps the credential the access point gave it and logs in with
     * that, so an OAuth session that has lapsed is no longer a reason to show
     * the login screen: everything the app plays goes through the access point,
     * and the access point is still answering. Only the Web API, which is the
     * user's own registered application, needs the token itself.
     */
    val spotifySignedIn: Boolean
        get() = tokenStore.isLoggedIn ||
            dev.lelonio.square.auth.EngineCredentials.exist(this)
    val recentStore: RecentStore by lazy { RecentStore(this, listeningHistory) }
    val listeningHistory by lazy { dev.lelonio.square.data.ListeningRepository(this) }
    val accountLocalData by lazy {
        dev.lelonio.square.data.AccountLocalDataCoordinator(
            listeningHistory,
            dev.lelonio.square.auth.LocalSpotifyAuthority.forContext(this),
            { if (dev.lelonio.square.playback.PlaybackService.accountAllowsDownloads)
                dev.lelonio.square.playback.PlaybackService.mediaAccountEpoch else null },
            { runCatching { NativeBridge.isConnected }.getOrDefault(false) },
        )
    }

    /** Songs found by searching and then played; see [SearchHistoryStore]. */
    val searchHistory: dev.lelonio.square.data.SearchHistoryStore by lazy {
        dev.lelonio.square.data.SearchHistoryStore(this, accountLocalData)
    }

    /** Which playlists were opened most recently, for ordering the home page. */
    val playlistOrder: PlaylistOrderStore by lazy { PlaylistOrderStore(this) }

    /** Playlists the listener keeps at the top of the library; this device's own. */
    val pinnedPlaylists: dev.lelonio.square.data.PinnedPlaylistStore by lazy {
        dev.lelonio.square.data.PinnedPlaylistStore(this)
    }

    /** What was played from lately, here or from the watch; see RecentContextsStore. */
    val recentContexts: dev.lelonio.square.data.RecentContextsStore by lazy {
        dev.lelonio.square.data.RecentContextsStore(this)
    }

    /** The last Home and Library of the account that is in, for a start without a network. */
    internal val keptPages by lazy { dev.lelonio.square.data.KeptPagesStore(this) }

    internal val readTurns = dev.lelonio.square.ui.requests.ReadTurns()

    /** How the library was left looking: grid or list, and the sort. */
    val libraryView: dev.lelonio.square.data.LibraryViewStore by lazy {
        dev.lelonio.square.data.LibraryViewStore(this)
    }
    val preferences: PreferencesStore by lazy { PreferencesStore(this) }
    /**
     * The engine's settings store, one for the process: the look the Pampa apps share through Pampa
     * Store (accent, glass), with this app's own choices and exceptions under it.
     */
    val engineSettingsStore: EngineSettingsStore by lazy { EngineSettingsStore(this) }

    /**
     * The process's own scope, for work that must outlive the screen that asked for it (the glass slider's
     * writes, revisione: a move made just before leaving Settings is still saved).
     */
    internal val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** The import of the recent listens asked for in the settings, which leaving them does not stop. */
    internal val historyImport by lazy {
        dev.lelonio.square.data.HistoryImportRun(appScope) { access ->
            dev.lelonio.square.data.SpotifyHistoryImport.authenticated(listeningHistory, webApi, access).refresh(access)
        }
    }

    /** VETRO · The writes of the shared glass slider, for the whole process (see SharedGlassWriter). */
    internal val sharedGlass by lazy {
        dev.lelonio.square.ui.settings.SharedGlassWriter(engineSettingsStore, glassPreference, appScope, glass::choseByHand)
    }

    /** What the engine's store says now: the shared look over this app's own, read once and shared. */
    private val engineSettings by lazy {
        engineSettingsStore.settings
            .stateIn(
                CoroutineScope(SupervisorJob() + Dispatchers.Default),
                SharingStarted.Lazily,
                engineSettingsStore.lastKnown() ?: dev.antigravity.fluidengine.foundation.EngineSettings(),
            )
    }

    val fallbackAccent by lazy {
        engineSettings.map { it.accentSettings() }
            .distinctUntilChanged()
            .stateIn(
                CoroutineScope(SupervisorJob() + Dispatchers.Default),
                SharingStarted.Lazily,
                engineSettings.value.accentSettings(),
            )
    }

    /**
     * VETRO · The glass slider the Pampa apps share (Pampa Store), or this app's own exception to it.
     *
     * Null when nobody has chosen: the theme then leaves the engine's default alone. The theme reads it
     * and hands it to `FluidTheme`, so every glass in the app follows it — the bar, the player, the menus.
     * Until 4.0 the theme kept only the accent out of these settings and dropped the glass, which is why
     * moving the slider in Pampa Store changed every Pampa app except this one.
     */
    val glassPreference by lazy {
        engineSettings.map { it.glassPreference }
            .distinctUntilChanged()
            .stateIn(
                CoroutineScope(SupervisorJob() + Dispatchers.Default),
                SharingStarted.Lazily,
                engineSettings.value.glassPreference,
            )
    }
    val audioLightPreferences by lazy { dev.lelonio.square.playback.AudioLightPreferences(this) }

    /**
     * Whether the music light may run at all (screen on, no power saving, animations on). One for
     * the whole app: each player surface used to build its own, which is a broadcast receiver and a
     * settings observer apiece — three at once with the morph's copy of the pill.
     */
    val audioLightPolicy by lazy { dev.lelonio.square.playback.AudioLightPolicy(this) }
    val audioLightPublisher by lazy { dev.lelonio.square.wear.AudioLightPublisher(this) }

    /** For the shared player in :core; see [dev.lelonio.square.playback.CoreHost]. */
    override val qualityIsAutomatic: Boolean
        get() = quality.quality.value == dev.lelonio.square.data.Quality.Auto

    /**
     * Spotify refusing the songs (C18): said the way the app says its other
     * playback errors, so a song that never starts is not taken for the app
     * being broken. The player has already made it once per run of refusals.
     */
    override fun onPlaybackRefused(accountWide: Boolean) {
        val message = words.getString(
            if (accountWide) R.string.playback_refused_account else R.string.playback_refused,
        )
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_LONG).show()
        }
    }

    override fun onNothingPlayable() {
        val message = words.getString(R.string.rete_brani_non_disponibili)
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_LONG).show()
        }
    }

    /** Which file the engine asks Spotify for. */
    val quality: dev.lelonio.square.data.QualityStore by lazy {
        dev.lelonio.square.data.QualityStore(this)
    }

    /** The identifiers Spotify's gateway wants; kept fresh from the repository. */
    val pathfinderKeys: dev.lelonio.square.data.PathfinderKeys by lazy {
        dev.lelonio.square.data.PathfinderKeys(this)
    }

    /** Track lists from Spotify's own gateway; see [dev.lelonio.square.data.Gateway]. */
    val gateway: dev.lelonio.square.data.Gateway by lazy {
        dev.lelonio.square.data.Gateway(pathfinderKeys)
    }

    /**
     * Liked Songs membership for the whole process: the screen, the car and the
     * watch read and write the same set. See [dev.lelonio.square.data.LikedTracks].
     */
    /**
     * L5: the one whole album or playlist on its way into another playlist.
     * Here rather than in a screen's model, so closing the sheet, or the
     * activity, does not stop it and a second one cannot start beside it.
     */
    val collectionBatch: dev.lelonio.square.ui.library.CollectionBatchController by lazy {
        dev.lelonio.square.ui.library.CollectionBatchController(
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
            write = { destination, chunk, session ->
                val lease = dev.lelonio.square.ui.library.CollectionWriteLease.capture(accountLocalData)
                    ?.takeIf { session != null && accountLocalData.captureOnline()?.requestSession == session }
                    ?: throw IllegalStateException(words.getString(R.string.offline_banner_no_network))
                kotlinx.coroutines.withContext(Dispatchers.IO) {
                    var added = 0
                    lease.dispatch { added = NativeBridge.addTracksToPlaylist(destination, chunk) }
                    added
                }
            },
            partial = { failure ->
                generateSequence(failure) { it.cause }
                    .firstNotNullOfOrNull { (it as? NativeBridge.PartialAdd)?.added }
            },
            confirm = { destination, uris ->
                if (destination.uri.endsWith(":collection")) uris.forEach { likedTracks.recordConfirmed(it, true) }
            },
            describe = { _, batch -> dev.lelonio.square.ui.library.batchFailureText(words.resources, batch) },
            onFinished = { batch ->
                if (!collectionBatch.watched) {
                    android.widget.Toast.makeText(
                        this,
                        words.resources.getQuantityString(R.plurals.batch_done, batch.added, batch.added, batch.destination.name),
                        android.widget.Toast.LENGTH_LONG,
                    ).show()
                    collectionBatch.dismiss()
                }
            },
        )
    }

    val likedTracks: dev.lelonio.square.data.LikedTracks by lazy {
        dev.lelonio.square.data.LikedTracks(gateway, accountLocalData)
    }

    /** The phone half of the watch remote; idle unless a watch runs the companion. */
    val wearBridge: dev.lelonio.square.wear.PhoneWearBridge by lazy {
        dev.lelonio.square.wear.PhoneWearBridge(this)
    }

    /** What the glass is made of, and how much of it the phone has to pay for. */
    internal val glass: dev.lelonio.square.data.GlassStore by lazy {
        dev.lelonio.square.data.GlassStore(this)
    }

    /** How long one track dissolves into the next. */
    val crossfade: dev.lelonio.square.data.CrossfadeStore by lazy {
        dev.lelonio.square.data.CrossfadeStore(this)
    }

    /** What language the app is read in, and what the engine asks Spotify for. */
    val language: LanguageStore by lazy { LanguageStore(this) }

    /**
     * Where the app's own words are read outside a screen: a service's notification, a message of the model.
     *
     * Below Android 13 only the activity is wrapped in the chosen language, so those stayed in the phone's
     * (CA-14). Asked every time: the choice can change while they are up.
     */
    val words: android.content.Context get() = language.wrap(this)

    /** Track lists already resolved, so reopening a playlist is not a reload. */
    val contextCache: ContextCacheStore by lazy { ContextCacheStore(this) }

    /**
     * What is downloaded and who asked for it.
     *
     * One instance, like the token store and for the same reason: the index is
     * a file, and two of these would write over each other. The audio it points
     * at belongs to the engine, which finds it without going through here.
     */
    val downloads: dev.lelonio.square.data.DownloadStore by lazy {
        // Made here, and not when it is asked: that is under the lock of the accounts, which it takes too.
        val settings = downloadSettings
        dev.lelonio.square.data.DownloadStore(this, accountLocalData) { settings.adoptOldConsent(it) }
    }

    /** Download quality, Wi-Fi only, the offline switch. */
    val downloadSettings: dev.lelonio.square.data.DownloadSettingsStore by lazy {
        dev.lelonio.square.data.DownloadSettingsStore(this, accountLocalData) { offline ->
            // A callback after the synchronous update also observes a rapid ON -> OFF which
            // StateFlow collectors can conflate. Resuming still requires normal account admission.
            if (!offline) kotlinx.coroutines.CoroutineScope(
                kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default,
            ).launch {
                if (!downloadSettings.offlineMode.value && spotifySignedIn) {
                    dev.lelonio.square.playback.PlaybackService.connect(this@SquareApplication)
                    dev.lelonio.square.download.DownloadService.start(this@SquareApplication)
                }
            }
        }
    }

    /** Works through what [downloads] says is still owed. */
    val downloadQueue: dev.lelonio.square.download.DownloadQueue by lazy {
        dev.lelonio.square.download.DownloadQueue(this, downloads, downloadSettings)
    }

    /**
     * The user's own Spotify application. Web API calls go through it so they
     * are metered against a quota nobody else shares — see [WebApiAccount].
     */
    val webApi: WebApiAccount by lazy { WebApiAccount(this) }

    val api: SpotifyApi by lazy {
        ApiFactory.create(
            webApi.tokens,
            // Only the calls that ask for it; see ApiFactory.SESSION_AUTH. Off
            // the main thread by construction — this runs inside an OkHttp
            // interceptor — and null whenever the engine is not up.
            sessionToken = { scopes -> NativeBridge.webToken(scopes) },
            debug = BuildConfig.DEBUG,
        )
    }

    /** Checks the project's own releases; there is no store to do it. */
    val updater: dev.antigravity.fluidengine.foundation.AppUpdater by lazy {
        dev.lelonio.square.update.FluidifyUpdates.create(this)
    }

    /**
     * The Spotify source, behind the common backend interface.
     *
     * A single instance because it owns the AudioTrack the native sink writes
     * into, and a second one would be a second sink for the same engine.
     */
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    val spotifyBackend: dev.lelonio.square.backend.SpotifyBackend by lazy {
        dev.lelonio.square.backend.SpotifyBackend(this)
    }

    /**
     * The one source there is. The name survives from the two-backend era so
     * the call sites read the same; what they get is always Spotify.
     */
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    val activeBackend: dev.lelonio.square.backend.MusicBackend
        get() = spotifyBackend
}

/** How long the glass migration waits for Pampa Store to answer before writing under it (GlassMigration). */
private const val PampaStoreReadMillis = 10_000L
private const val TerminateWaitMillis = 2_000L
