package dev.lelonio.square.ui


import android.app.Application
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.auth.SpotifyLoginOpener
import dev.lelonio.square.auth.SpotifyOAuth
import dev.lelonio.square.auth.TokenStore
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationTone
import dev.lelonio.square.backend.SearchLabels
import dev.lelonio.square.data.SearchResultScope
import dev.lelonio.square.data.findDownloadedTracks
import dev.lelonio.square.ui.downloads.launchDownloadChange
import dev.lelonio.square.ui.navigation.PlaylistContextCaches
import dev.lelonio.square.ui.navigation.PlaylistEntries
import dev.lelonio.square.ui.navigation.PlaylistEntrySelection
import dev.lelonio.square.ui.navigation.PlaylistReadTicket
import dev.lelonio.square.data.NetworkPresence
import dev.lelonio.square.ui.requests.AccountAccessTransitions
import dev.lelonio.square.ui.requests.PagesFreshness
import dev.lelonio.square.ui.requests.RequestOwnership
import dev.lelonio.square.ui.requests.SameSignIn
import dev.lelonio.square.ui.requests.SearchRequestCoordinator
import dev.lelonio.square.ui.requests.I07FeedRequests
import dev.lelonio.square.ui.requests.I07FeedSection
import dev.lelonio.square.ui.requests.I07FeedStatus
import dev.lelonio.square.ui.requests.I07FeedAvailability
import dev.lelonio.square.ui.requests.I07LatestRequest
import dev.lelonio.square.ui.requests.I07RequestProof
import dev.lelonio.square.R
import dev.lelonio.square.ui.player.withCluster
import dev.lelonio.square.data.Catalog
import dev.lelonio.square.data.SpotifyNetworkPolicy
import dev.lelonio.square.data.AddTracksRequestDto
import dev.lelonio.square.data.RemoveTracksRequestDto
import dev.lelonio.square.data.TrackUriDto
import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.data.HomeShelf
import dev.lelonio.square.data.SpotifyHome
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.ContextCacheStore
import dev.lelonio.square.data.DownloadStore
import dev.lelonio.square.data.GatewayPage
import dev.lelonio.square.data.TrackList
import dev.lelonio.square.backend.row
import dev.lelonio.square.data.LocalLibrary
import dev.lelonio.square.data.SearchItem
import dev.lelonio.square.data.TransferRequestDto
import dev.lelonio.square.data.SearchResults
import dev.lelonio.square.data.hasKnownPlaylistAddedAt
import dev.lelonio.square.data.onlyFor
import dev.lelonio.square.data.toCatalogTrack
import dev.lelonio.square.data.toItem
import dev.lelonio.square.data.toPlaylist
import dev.lelonio.square.data.toResults
import dev.lelonio.square.nativecore.NativeBridge
import dev.lelonio.square.download.DownloadService
import dev.lelonio.square.playback.PlaybackService
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.coroutineScope

/**
 * Login gate and library browsing.
 *
 * Playback commands are deliberately absent: the UI talks to the media session
 * controller directly, so the notification, the lock screen and the app all read
 * one source of truth instead of two copies that can drift.
 */
class MainViewModel(app: Application) : AndroidViewModel(app) {

    sealed interface UiState {
        data object LoggedOut : UiState

        /** Waiting for the access-point handshake. */
        data object Connecting : UiState
        data object Loading : UiState
        data class Ready(
            /** Empty until this account supplies a readable profile name. */
            val displayName: String,
            val playlists: List<CatalogPlaylist>,
            val avatarUrl: String? = null,
            /**
             * True when this library is the download index rather than the
             * account's own; see [offlineLibrary].
             *
             * It used to be told apart by nothing at all, which is the whole of
             * the bug it was written for: a handshake that timed out left a
             * library of whatever happened to be downloaded, a blank name and no
             * picture, looking exactly like an account that had lost most of its
             * playlists overnight.
             */
            val offline: Boolean = false,
            /**
             * The account's own library, as it was the last time it was read: Spotify cannot be asked now, or did
             * not answer. The rows are all there, and nothing of the page moves for it (B-02).
             */
            val stale: Boolean = false,
        ) : UiState

        /** Nothing to show, and why. [leaveOffline]: the listener's own switch is the reason, and the way out. */
        data class Failed(val message: String, val leaveOffline: Boolean = false) : UiState
    }

    /** What kind of thing the detail screen is showing. */
    enum class DetailKind(@StringRes val label: Int) {
        PLAYLIST(R.string.playlist),
        ALBUM(R.string.album),
        ARTIST(R.string.artist),
    }

    /**
     * The playlist, album or artist belonging to one Navigation entry.
     *
     * One state shape and one screen for all three: they differ in where the tracks
     * come from and in a strip of albums the artist has and the other two do
     * not, which is not enough to justify three near-identical screens that
     * would then drift apart.
     */
    data class PlaylistState(
        val uri: String? = null,
        val name: String = "",
        val artworkUrl: String? = null,
        val tracks: List<CatalogTrack> = emptyList(),
        val loading: Boolean = false,
        /**
         * More of the list is still being resolved.
         *
         * Separate from [loading]: the first batch replaces the screen with a
         * spinner, the rest arrive under a list the user is already reading and
         * must not.
         */
        val loadingMore: Boolean = false,
        /** The reading stopped half way: these are the first songs and not all of them, until it is read again. */
        val incomplete: Boolean = false,
        val error: String? = null,
        val kind: DetailKind = DetailKind.PLAYLIST,
        /** What the source says the list is about; empty when it says nothing. */
        val description: String = "",
        /**
         * Whether this page is in the account's library — followed, for a
         * playlist, saved for an album.
         *
         * Null while unknown, and null forever for the pages where the question
         * does not apply: the button is absent rather than wrong.
         */
        val saved: Boolean? = null,
        /**
         * Whether this playlist is one the listener made.
         *
         * Null while unknown, and null for everything that is not a Spotify
         * playlist. It decides which of the actions in the menu are real:
         * Spotify has no way to delete somebody else's list, and offering it
         * meant offering a button that could only fail. Renaming is the same.
         */
        val mine: Boolean? = null,
        /** Spotify can deny item edits even to the owner. Never infer this flag from ownership. */
        val editable: Boolean? = null,
        /** Populated for artists only. */
        val albums: List<SearchItem> = emptyList(),
        /** Their singles and EPs, kept apart from the albums above. */
        val singles: List<SearchItem> = emptyList(),
        /** Records that are somebody else's, with them on it. */
        val appearsOn: List<SearchItem> = emptyList(),
        /** The playlists Spotify built around them, "This Is" first. */
        val artistPlaylists: List<SearchItem> = emptyList(),
        /** How many accounts follow them, and what Spotify files them under. */
        val followers: Int = 0,
        val genres: List<String> = emptyList(),
        /**
         * The rest of an artist's page as Spotify's own player has it (L9): the
         * newest record, the biography, last month's listeners and artists like
         * them. Read with everything else (see ArtistOverview) and kept here for
         * the full artist page that comes with the new interface; today's page
         * does not draw them yet.
         */
        val latestRelease: dev.lelonio.square.data.ArtistRelease? = null,
        val biography: String = "",
        val monthlyListeners: Int? = null,
        val relatedArtists: List<SearchItem> = emptyList(),
        /**
         * Whether this account follows them.
         *
         * Null while unknown, which is not the same as false: a button drawn as
         * "follow" before the answer arrives is a button that lies for a second
         * and then corrects itself in front of the reader.
         */
        val following: Boolean? = null,
        /**
         * Empty because nobody has been allowed to look, rather than because
         * there is nothing there.
         *
         * Only the phone's own music can be in this state; see openLocalFiles.
         */
        val needsPermission: Boolean = false,
    )

    private val container get() = getApplication<SquareApplication>()

    /** The app's own text, which lives in resources so it can be translated. */
    private fun string(@StringRes id: Int, vararg args: Any): String =
        container.words.getString(id, *args)

    private var inFlight: Job? = null
    private var playlistJob: Job? = null
    private val playlistRequests = RequestOwnership()

    private val _state = MutableStateFlow<UiState>(
        if (container.spotifySignedIn) UiState.Connecting else UiState.LoggedOut,
    )
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val presence = dev.lelonio.square.data.networkPresence(app)
        .stateIn(viewModelScope, SharingStarted.Eagerly, NetworkPresence.WORKS)

    /**
     * Whether the phone has a network that works; for the words, never for a request. Android may fail to verify one
     * that works all the same (a hotel's, a VPN): a session with Spotify says more than its word does.
     */
    val network: StateFlow<Boolean> = combine(presence, container.accountLocalData.access) { seen, _ ->
        seen == NetworkPresence.WORKS || seen == NetworkPresence.UNVERIFIED && container.accountLocalData.captureOnline() != null
    }.stateIn(viewModelScope, SharingStarted.Eagerly, true)

    /** What of the pages has been read, and since when Spotify cannot be asked; see [PagesFreshness]. */
    private val freshness = PagesFreshness(android.os.SystemClock::elapsedRealtime)

    /** Whose the pages on screen are. One for each of the two that hear of a change, in no order ([AccountAccessTransitions]). */
    private val pagesOf = SameSignIn()
    private val answeredFor = SameSignIn()

    /** What is on the phone of the pages on screen: not written again until they change. */
    private var lastKept: dev.lelonio.square.data.KeptPages? = null

    /** The access the library is being read with, while it is. */
    private var libraryReading: dev.lelonio.square.data.AccountLocalDataCoordinator.Access? = null

    /** The same thing is never read twice at once, whatever the network does meanwhile, and whoever asks for it. */
    private suspend fun <T> inTurn(what: String, read: suspend () -> T): T {
        val owner = container.accountLocalData.capture()?.let(I07RequestProof::ownerOf) ?: return read()
        return container.readTurns.of(owner, what).run(read)
    }

    /**
     * The home feed's catalogue sections.
     *
     * Everything here comes from the Web API and therefore needs the user's own
     * application, so an empty feed is an ordinary state rather than an error:
     * the rest of the home page — playlists, what was played — works without it.
     */
    data class FeedState(
        val newReleases: List<SearchItem> = emptyList(),
        val topArtists: List<SearchItem> = emptyList(),
        /** On repeat this month. */
        val topTracks: List<CatalogTrack> = emptyList(),
        /** What the account has come back to over the years. */
        val allTimeTracks: List<CatalogTrack> = emptyList(),
        /** Records the artists the account listens to have put out lately. */
        val fromYourArtists: List<SearchItem> = emptyList(),
        /** Playlists and albums the account played last, on any device. */
        val jumpBackIn: List<SearchItem> = emptyList(),
        val loading: Boolean = false,
        val sections: Map<I07FeedSection, I07FeedStatus> = emptyMap(),
        val availability: I07FeedAvailability = I07FeedAvailability.AVAILABLE,
    )

    private val _feed = MutableStateFlow(FeedState())
    val feed: StateFlow<FeedState> = _feed.asStateFlow()
    private var feedJob: Job? = null

    private val feedRequests: I07FeedRequests by lazy {
        I07FeedRequests(viewModelScope, publish = ::publishFeed, now = android.os.SystemClock::elapsedRealtime,
            turnOf = { container.readTurns.of(it, "feed") })
    }

    /** Its rows are kept through a hole in the network, so whose they are is looked at each time they are drawn. */
    private fun publishFeed(value: dev.lelonio.square.ui.requests.I07FeedSnapshot): Unit = container.accountLocalData.locked {
        val owner = feedRequests.owner
        val own = owner == null || container.accountLocalData.capture()?.let(I07RequestProof::ownerOf) == owner
        _feed.value = if (!own) FeedState() else FeedState(
            newReleases = value.newReleases, topArtists = value.topArtists,
            topTracks = value.topTracks, allTimeTracks = value.allTimeTracks,
            fromYourArtists = value.fromYourArtists, jumpBackIn = value.jumpBackIn,
            loading = value.loading, sections = value.sections, availability = value.availability,
        )
    }

    /** Failed sections remain retryable; a successful empty section is a complete answer. */
    fun loadFeed(force: Boolean = false) {
        if (SpotifyNetworkPolicy.manual.value || dev.lelonio.square.playback.OfflineMode.active.value) {
            feedRequests.unavailable(I07FeedAvailability.OFFLINE)
            return
        }
        // Spotify's own home reads need only the engine's session (Alessio, 3/12:
        // the personal home without his own application); the Web API is
        // their fallback. Without either there is nothing to read.
        if (!container.spotifySignedIn && !container.webApi.isReady) {
            feedRequests.unavailable(I07FeedAvailability.NEEDS_SETUP)
            return
        }
        val accounts = container.accountLocalData
        val access = accounts.captureOnline() ?: run {
            feedRequests.unavailable(I07FeedAvailability.OFFLINE)
            return
        }
        val permit = runCatching { SpotifyNetworkPolicy.capture() }.getOrElse { return }
        val webGeneration = container.webApi.tokens.generation
        val proof = I07RequestProof.online(accounts, access, permit) {
            container.webApi.tokens.generation == webGeneration
        }
        // One gateway request answers both the artists and the songs of a
        // range; asked once per load and shared by the two rows.
        val ranges = mutableMapOf<String, dev.lelonio.square.data.GatewayProfile.TopContent?>()
        suspend fun top(range: String): dev.lelonio.square.data.GatewayProfile.TopContent? =
            if (ranges.containsKey(range)) ranges[range]
            else container.gateway.topContent(range, artists = FEED_ROW, tracks = TOP_TRACKS_ROW)
                ?.let(dev.lelonio.square.data.GatewayProfile::parseTopContent)
                .also { ranges[range] = it }
        feedJob = runCatching {
            feedRequests.load(proof, I07FeedRequests.Readers(
                verify = {
                    // Separate Web API credentials must also belong to this
                    // listener. Without them there is nothing to verify: the
                    // gateway answers with the engine's own session.
                    if (container.webApi.isReady) {
                        val profile = container.api.me()
                        proof.ensureCurrent()
                        if (profile.id != access.account.id) {
                            rejectWebApiIdentity()
                            throw dev.lelonio.square.auth.WebApiAccount.IdentityMismatch()
                        }
                    }
                },
                releases = { newReleases() },
                artists = {
                    gatewayFirst(top("SHORT_TERM")?.artists?.map { it.copy(subtitle = string(R.string.artist)) }) {
                        container.api.topArtists().items.mapNotNull { artist ->
                            SearchItem(artist.uri ?: return@mapNotNull null, artist.name,
                                string(R.string.artist), artist.images.firstOrNull()?.url)
                        }
                    }
                },
                topTracks = { gatewayFirst(top("SHORT_TERM")?.tracks) { topTracks("short_term") } },
                allTime = { gatewayFirst(top("LONG_TERM")?.tracks) { topTracks("long_term") } },
                fromArtists = { freshFromArtists(it, proof) }, recentContexts = { jumpBackIn() },
            ), force)
        }.getOrNull()
    }

    /**
     * The Web API's answer for a row the gateway did not give, or a failure
     * the row shows as such when there is no application to ask.
     */
    private suspend fun <T> webApiOnly(read: suspend () -> T): T {
        check(container.webApi.isReady) { "the gateway did not answer and there is no Web API to ask" }
        return read()
    }

    /**
     * A home row from the gateway when it answered, an empty one included: an
     * account too new to have favourites has an empty row, not a failed one.
     * The Web API is asked only when the gateway gave nothing, or gave an
     * empty row and there is an application that may know better.
     */
    private suspend fun <T> gatewayFirst(found: List<T>?, web: suspend () -> List<T>): List<T> =
        if (found != null && (found.isNotEmpty() || !container.webApi.isReady)) found else webApiOnly(web)

    /**
     * The home's row of new releases (C6).
     *
     * Spotify's own new-releases page through the gateway first, as Square
     * reads it for its New tab: `browse/new-releases` is gone for applications
     * in development mode since March 2026, with nothing in its place. The Web
     * API is asked only when the gateway will not answer, for the credential it
     * may still answer.
     */
    private suspend fun newReleases(): List<SearchItem> = gatewayFirst(
        container.gateway.browsePage(dev.lelonio.square.data.GatewayBrowse.NEW_RELEASES)
            ?.let(dev.lelonio.square.data.GatewayBrowse::releases)
            ?.take(FEED_ROW),
    ) {
        container.api.newReleases().albums?.items.orEmpty().mapNotNull { album ->
            SearchItem(album.uri ?: return@mapNotNull null, album.name,
                album.artists.joinToString(", ") { it.name }, album.images.firstOrNull()?.url)
        }
    }

    private suspend fun topTracks(range: String): List<CatalogTrack> =
        container.api.topTracks(timeRange = range).items.map { it.toCatalogTrack() }

    /**
     * Records from the account's own artists, newest first.
     *
     * One request per artist, so only the first few are asked: this runs on the
     * home page's first load and a dozen round trips would be felt. Anything
     * older than a year is dropped — "new from artists you listen to" that
     * opens on a 2019 album is just a discography.
     *
     * Each artist's page through the gateway first (its newest release and the
     * first page of its records, in one request); the Web API for an artist
     * the gateway will not answer for, when there is one to ask.
     */
    private suspend fun freshFromArtists(artists: List<SearchItem>, proof: I07RequestProof): List<SearchItem> {
        val cutoff = java.time.LocalDate.now().minusMonths(12).toString()
        data class Fresh(val item: SearchItem, val date: String)
        return artists.take(FRESH_ARTISTS).flatMap { artist ->
            currentCoroutineContext().ensureActive()
            proof.ensureCurrent()
            val overview = container.gateway.artistOverview(artist.uri)
                ?.let(dev.lelonio.square.data.ArtistOverview::parse)
            proof.ensureCurrent()
            if (overview != null) {
                (listOfNotNull(overview.latest) + overview.albums + overview.singles).map { release ->
                    Fresh(SearchItem(release.uri, release.title, release.artists.ifBlank { artist.title },
                        release.artworkUrl), release.releaseDate)
                }
            } else if (container.webApi.isReady) {
                container.api.artistAlbums(artist.uri.substringAfterLast(':'), limit = 6).items
                    .also { proof.ensureCurrent() }
                    .mapNotNull { album ->
                        Fresh(
                            SearchItem(
                                uri = album.uri ?: return@mapNotNull null,
                                title = album.name,
                                subtitle = album.artists.joinToString(", ") { it.name }
                                    .ifBlank { album.releaseDate?.take(4).orEmpty() },
                                artworkUrl = album.images.firstOrNull()?.url,
                            ),
                            album.releaseDate.orEmpty(),
                        )
                    }
            } else emptyList()
        }
            .filter { it.date >= cutoff }
            .sortedByDescending { it.date }
            .distinctBy { it.item.uri }
            .map { it.item }
    }

    /**
     * Where the account was listening last, on any device.
     *
     * The history gives the *context* a track was played from but not its name
     * or its cover, and resolving each one would be a request apiece. Albums
     * carry both on the track itself, and a playlist of the account's own is
     * already in the rootlist — so those two are shown and anything else (an
     * editorial playlist, a radio) is left out rather than guessed at.
     */
    private suspend fun jumpBackIn(): List<SearchItem> {
        val mine = (_state.value as? UiState.Ready)?.playlists.orEmpty().associateBy { it.uri }
        // The gateway's recent list first: it names and pictures each context
        // itself, editorial playlists and artists included, and needs no
        // application of the listener's own.
        container.gateway.recents(FEED_ROW * 2)
            ?.let(dev.lelonio.square.data.GatewayProfile::parseRecents)
            ?.takeIf { it.isNotEmpty() || !container.webApi.isReady }
            ?.let { recent ->
                return recent.map { item ->
                    when {
                        item.uri.startsWith("spotify:playlist:") -> item.copy(
                            subtitle = string(R.string.playlist),
                            artworkUrl = item.artworkUrl ?: mine[item.uri]?.artworkUrl,
                        )
                        item.uri.startsWith("spotify:artist:") -> item.copy(subtitle = string(R.string.artist))
                        else -> item
                    }
                }.take(FEED_ROW)
            }
        return webApiOnly { container.api.recentlyPlayed() }.items.mapNotNull { play ->
            val context = play.context?.uri
            when {
                context != null && mine.containsKey(context) -> mine[context]?.let {
                    SearchItem(it.uri, it.name, string(R.string.playlist), it.artworkUrl)
                }

                context != null && context.startsWith("spotify:album:") ->
                    play.track.album?.let { album ->
                        SearchItem(
                            uri = context,
                            title = album.name,
                            subtitle = play.track.artists.joinToString(", ") { it.name },
                            artworkUrl = album.images.firstOrNull()?.url,
                        )
                    }

                else -> null
            }
        }.distinctBy { it.uri }.take(FEED_ROW)
    }

    /** The Spotify Connect device picker. */
    data class DevicesState(
        val open: Boolean = false,
        val loading: Boolean = false,
        /**
         * The device being switched to, while the switch is in flight.
         *
         * A handover takes a moment and used to look like nothing at all, so
         * the row was pressed again and again.
         */
        val switchingTo: String? = null,
        val devices: List<SpotifyDevice> = emptyList(),
        val error: String? = null,
        /** How many times a device did not take the volume it was given: the slider goes back at each of them. */
        val volumeRefusals: Int = 0,
    )

    data class SpotifyDevice(
        val id: String,
        val name: String,
        val type: String,
        val isActive: Boolean,
        /**
         * librespot's raw 0..65535, as the cluster publishes it, or -1 when
         * this device does not say.
         *
         * Raw rather than a percentage because that is what the endpoint takes
         * back, and rounding a percentage into 65535 steps and out again is how
         * a slider ends up drifting a little every time it is touched.
         */
        val volume: Int = -1,
        /**
         * Whether this row is the phone the app is running on.
         *
         * The cluster says so, and it is not the same question as [isActive]:
         * this phone can be in the list without being the one playing, which is
         * the whole state Connect exists to describe.
         */
        val isThisPhone: Boolean = false,
    )

    private val _devices = MutableStateFlow(DevicesState())
    val devices: StateFlow<DevicesState> = _devices.asStateFlow()
    private var devicesJob: Job? = null
    private var transferWarningFor: String? = null

    private fun transferReached(id: String): Boolean {
        val connect = dev.lelonio.square.data.RemoteConnect
        if (connect.projection.value.activeDeviceId == id || connect.devices.value.any { it.id == id && it.active }) return true
        return connect.isThisPhone(id) && (connect.here.value != null || connect.soloistActive.value ||
            connect.devices.value.any { it.active && it.isThisPhone })
    }

    init {
        // The list, kept true by the engine rather than by asking.
        //
        // The Web API answers this too, but only when asked, so a sheet left
        // open while playback moved went on showing the old active device until
        // it was closed and opened again. The cluster arrives on its own from
        // the session's own socket, and it is the same list.
        viewModelScope.launch {
            dev.lelonio.square.data.RemoteConnect.devices.collect { cluster ->
                _devices.update { it.withCluster(cluster) }
            }
        }
        viewModelScope.launch {
            // The renderer may take longer than the acquisition budget, with no change to the device list.
            dev.lelonio.square.data.RemoteConnect.projection.collect {
                val target = transferWarningFor ?: return@collect
                if (transferReached(target)) {
                    transferWarningFor = null
                    _devices.update { state ->
                        if (state.error == string(R.string.wf_i11_transfer_unconfirmed)) state.copy(error = null) else state
                    }
                }
            }
        }
    }

    fun openDevices() {
        _devices.value = _devices.value.copy(open = true)
        refreshDevices()
    }

    fun closeDevices() {
        _devices.value = _devices.value.copy(open = false)
    }

    /**
     * Reads the account's device list.
     *
     * The engine's own, and the Web API's beside it when there is a key. That one
     * needs `user-read-playback-state`, which an application connected before
     * this feature existed was never asked for — hence the explicit message
     * rather than a bare 403.
     */
    fun refreshDevices() {
        devicesJob?.cancel()
        // The account's own picture first, which the engine can ask for with
        // no application of the listener's: the answer arrives as a cluster
        // update and redraws the list by the usual road.
        val ask: suspend () -> Boolean = {
            withContext(Dispatchers.IO) {
                runCatching { SpotifyNetworkPolicy.capture().dispatch { NativeBridge.refreshCluster() } }
                    .onFailure { android.util.Log.d(TAG, "cluster not refreshed: ${describe(it)}") }
                    .isSuccess
            }
        }
        if (!container.webApi.isReady) {
            devicesJob = viewModelScope.launch {
                dev.lelonio.square.ui.player.refreshFromEngine(_devices, dev.lelonio.square.data.RemoteConnect.devices,
                    failure = string(R.string.action_failed), ask = ask)
            }
            return
        }
        viewModelScope.launch { ask() }

        _devices.value = _devices.value.copy(loading = true, error = null)
        devicesJob = viewModelScope.launch {
            runCatching { container.api.devices().devices }
                .onSuccess { list ->
                    // What the cluster already said about each device, so a
                    // refresh does not throw away the half the Web API does not
                    // carry as precisely. Volume comes back from here as a
                    // percentage, which is 65535 rounded into a hundred steps:
                    // the cluster's own number is kept when there is one.
                    val known = _devices.value.devices.associateBy { it.id }
                    _devices.value = _devices.value.copy(
                        loading = false,
                        devices = list.mapNotNull { device ->
                            SpotifyDevice(
                                // A device with no id cannot be addressed, so it
                                // is dropped rather than shown as a dead row.
                                id = device.id ?: return@mapNotNull null,
                                name = device.name,
                                type = device.type,
                                isActive = device.isActive,
                                volume = known[device.id]?.volume?.takeIf { it >= 0 }
                                    ?: device.volumePercent
                                        ?.let { it * MAX_VOLUME / 100 }
                                    ?: -1,
                                isThisPhone = dev.lelonio.square.data.RemoteConnect
                                    .isThisPhone(device.id.orEmpty()),
                            )
                        },
                    )
                }
                .onFailure {
                    if (it is kotlinx.coroutines.CancellationException) throw it
                    android.util.Log.e(TAG, "devices failed: ${chain(it)}", it)
                    _devices.value = dev.lelonio.square.ui.player.runConnectRefreshFailure(
                        _devices.value, describe(it),
                    )
                }
        }
    }

    /** Moves playback to another device, keeping it playing. */
    /**
     * Moves playback to another device.
     *
     * Through the engine when the device came from the cluster, which is the
     * same road the official clients take and needs no registered Web API
     * application. The Web API is the fallback for a list that came from it.
     */
    /**
     * What the player needs in order to carry on here what another device was
     * playing: the same queue, the same track, the same second.
     */
    data class ResumeHere(
        val tracks: List<CatalogTrack>,
        val index: Int,
        val contextUri: String?,
        val positionMs: Long,
    )

    private val _resumeHere = MutableSharedFlow<ResumeHere>(extraBufferCapacity = 1)

    /** Emitted when the listener asks for the music to come back to this phone. */
    val resumeHere = _resumeHere.asSharedFlow()

    /**
     * Brings the account's playback back to this phone.
     *
     * Not a transfer: a device cannot address a command to itself, and taking
     * the session on its own only makes this one active and silent, which is
     * exactly what choosing Square in the list used to do. A handover has to
     * carry the music with it, so the context the other device was playing is
     * reopened here, at the track it was on, at the position it had reached.
     *
     * A device playing something with no context, a single track started from a
     * search, leaves nothing to reopen: the track alone is the queue.
     */
    private fun takeBackPlayback() = viewModelScope.launch {
        // Whatever the account is playing, wherever it thinks it is playing it.
        //
        // Reading only the "somewhere else" half meant the request quietly did
        // nothing whenever the engine had already decided this phone was
        // active: choosing Square answered with silence and no explanation.
        val remote = dev.lelonio.square.data.RemoteConnect.playback.value
            ?: dev.lelonio.square.data.RemoteConnect.here.value
        if (remote == null) {
            android.util.Log.i(TAG, "nothing to bring back: the account is playing nothing")
            return@launch
        }

        android.util.Log.i(
            TAG,
            "taking playback back: ${remote.uri} from ${remote.realContext} at ${remote.positionMs}",
        )

        // The music first, the list afterwards.
        //
        // This used to resolve the whole context before a note was played,
        // which on a long playlist is a second or two in which nothing happens
        // and the listener, quite reasonably, presses the button again. The
        // queue on screen fills itself in from the state this publishes; see
        // PlaybackService.adoptRemoteQueue.
        val started = withContext(Dispatchers.IO) {
            runCatching {
                SpotifyNetworkPolicy.capture().dispatch { NativeBridge.resumeHere(
                    remote.realContext.orEmpty(),
                    remote.uri,
                    remote.positionMs.toInt(),
                ) }
            }.onFailure { android.util.Log.w(TAG, "could not resume here: $it") }.isSuccess
        }
        if (started) return@launch

        // The engine refused it. Fall back to opening the context the long way,
        // which is slower but asks nothing of the Connect layer.
        val context = remote.realContext
        val tracks = runCatching {
            if (context != null) container.activeBackend.tracksOf(context) else emptyList()
        }
            .onFailure { android.util.Log.w(TAG, "context unreadable: ${describe(it)}") }
            .getOrDefault(emptyList())

        val index = tracks.indexOfFirst { it.uri == remote.uri }
        if (tracks.isEmpty() || index < 0) {
            val single = runCatching { container.activeBackend.tracksOf(remote.uri) }
                .getOrDefault(emptyList())
                .ifEmpty { return@launch }
            _resumeHere.emit(ResumeHere(single, 0, null, remote.positionMs))
            return@launch
        }

        _resumeHere.emit(ResumeHere(tracks, index, context, remote.positionMs))
    }

    private val deviceVolumeRevisions = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /** Publishes accepted levels only; a rejected write keeps the confirmed cluster level. */
    fun setDeviceVolume(deviceId: String, raw: Int) {
        val clamped = raw.coerceIn(0, MAX_VOLUME)
        val accounts = container.accountLocalData
        val access = accounts.capture() ?: return
        val network = runCatching { SpotifyNetworkPolicy.capture() }.getOrNull()
        val revision = (deviceVolumeRevisions[deviceId] ?: 0L) + 1
        deviceVolumeRevisions[deviceId] = revision
        fun current() = accounts.isCurrent(access) && deviceVolumeRevisions[deviceId] == revision
        viewModelScope.launch {
            val applied = try {
                withContext(Dispatchers.IO) {
                    if (!current()) false
                    else if (dev.lelonio.square.data.RemoteConnect.isThisPhone(deviceId)) {
                        accounts.use(access) {
                            if (!current()) return@use false
                            dev.lelonio.square.playback.ConnectPhoneVolume.moveThisPhone(getApplication(), clamped)
                            true
                        }
                    } else dev.lelonio.square.data.RemoteConnect.setVolume(deviceId, clamped,
                        checkNotNull(network) { "Volume network request unavailable" },
                        admission = { enter -> accounts.use(access) {
                            check(current()) { "Volume request superseded" }
                            accounts.requireOnline(access)
                            enter()
                        } },
                    )
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                currentCoroutineContext().ensureActive()
                false
            } catch (_: Exception) { false }
            if (!current()) return@launch
            accounts.use(access) {
                _devices.value = if (applied) _devices.value.copy(
                    devices = _devices.value.devices.map { device ->
                        if (device.id == deviceId) device.copy(volume = clamped) else device
                    }, error = null,
                ) else _devices.value.copy(error = string(R.string.wf_i11_volume_failed),
                    volumeRefusals = _devices.value.volumeRefusals + 1)
            }
        }
    }

    fun setRemotePlaying(deviceId: String, playing: Boolean) {
        dev.lelonio.square.playback.SpokenRequest.decided()
        val accounts = container.accountLocalData
        val access = accounts.capture() ?: return
        fun unconfirmed() = AppNotices.say(getApplication(), string(R.string.wf_i11_command_unconfirmed),
            dev.antigravity.fluidengine.ui.fluid.FluidNotificationTone.Error)
        val permit = runCatching { SpotifyNetworkPolicy.capture() }.getOrNull()
        if (permit == null || !accounts.isOnlineCurrent(access)) return unconfirmed()
        val lease = dev.lelonio.square.data.accountConnectLease(accounts, access, permit)
        viewModelScope.launch {
            val accepted = dev.lelonio.square.playback.PlaybackTransport.setRemotePlaying(viewModelScope, deviceId, playing, lease)
            if (!accepted && accounts.capture()?.binding == access.binding) unconfirmed()
        }
    }

    fun transferPlayback(deviceId: String, positionMs: Long = 0L) {
        val accounts = container.accountLocalData
        val access = accounts.captureOnline() ?: return
        val permit = runCatching { SpotifyNetworkPolicy.capture() }.getOrNull() ?: return
        viewModelScope.launch {
            if (_devices.value.switchingTo != null) return@launch
            val caller = currentCoroutineContext()
            val lease = dev.lelonio.square.data.accountConnectLease(accounts, access, permit,
                current = { caller[kotlinx.coroutines.Job]?.isActive != false })
            if (!lease.isCurrent()) return@launch
            transferWarningFor = null
            _devices.value = _devices.value.copy(switchingTo = deviceId, error = null)
            try {
                val confirmed = dev.lelonio.square.playback.PlaybackService.withUserOutputSelection {
                    switchTo(deviceId, positionMs, access, lease)
                }
                if (!confirmed && lease.isCurrent() && !transferReached(deviceId)) {
                    transferWarningFor = deviceId
                    _devices.update { it.copy(error = string(R.string.wf_i11_transfer_unconfirmed)) }
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                currentCoroutineContext().ensureActive()
            } catch (failure: Exception) {
                if (lease.isCurrent()) _devices.value = _devices.value.copy(error = describe(failure))
            } finally {
                _devices.value = _devices.value.copy(switchingTo = null)
            }
        }
    }

    private suspend fun switchTo(deviceId: String, positionMs: Long,
        access: dev.lelonio.square.data.AccountLocalDataCoordinator.Access,
        lease: dev.lelonio.square.data.ConnectCommandLease,
    ): Boolean {
        lease.check()
        if (dev.lelonio.square.data.RemoteConnect.isThisPhone(deviceId)) {
            return dev.lelonio.square.data.RemoteConnect.requestHere(lease::isCurrent)
        }
        // With Soloist in front the parked librespot has nothing to publish: its old song
        // would be loaded, and played, on the device chosen (review of S4–S5, point 6).
        if (!dev.lelonio.square.data.RemoteConnect.elsewhereActive.value &&
            !dev.lelonio.square.playback.SoloistFront.active.value
        ) {
            val before = NativeBridge.stateAcks
            val republished = withContext(Dispatchers.IO) {
                lease.dispatch { NativeBridge.publishContext(positionMs.toInt()) }
            }
            if (republished) dev.lelonio.square.data.RemoteConnect.awaitStatePublished(before)
            lease.check()
        }
        if (!container.webApi.isReady) {
            return withContext(Dispatchers.IO) {
                dev.lelonio.square.data.RemoteConnect.transferTo(deviceId, lease)
            }
        }
        val api = dev.lelonio.square.data.accountWriteApi(container.accountLocalData, access,
            container.webApi.tokens, "user-modify-playback-state", lease.permit)
        lease.check()
        api.transferPlayback(TransferRequestDto(listOf(deviceId)))
        delay(TRANSFER_SETTLE_MS)
        lease.check()
        api.play(deviceId)
        lease.check()
        refreshDevices()
        return true
    }

    /**
     * The "add to playlist" sheet.
     *
     * Replaces the heart the player used to have. Liked Songs is one playlist
     * out of the account's several and the button spent its whole width saying
     * so; asking which playlist is the same gesture and answers the question the
     * heart could not.
     */
    data class AddToPlaylistState(
        val open: Boolean = false,
        /** The track the sheet will add, captured when it opens. */
        val trackUri: String? = null,
        val trackTitle: String = "",
        val playlists: List<CatalogPlaylist> = emptyList(),
        /** URI of the playlist currently being written to. */
        val busy: String? = null,
        /** Name of the playlist the track just went into. */
        val done: String? = null,
        /** And of the one it just came out of, which only Liked Songs can be. */
        val removed: String? = null,
        /**
         * Whether the track is already in Liked Songs.
         *
         * The one row in this list whose answer is known, and the one that can
         * be undone: picking it again takes the track back out.
         */
        val liked: Boolean = false,
        val error: String? = null,
        internal val revision: Long = 0,
        internal val accountSession: String? = null,
        /**
         * L5 (Square 08efc670): a whole album or playlist being added, as its
         * songs in order, instead of one track. Null for a single track.
         */
        val batch: List<String>? = null,
    )

    private val _addToPlaylist = MutableStateFlow(AddToPlaylistState())
    val addToPlaylist: StateFlow<AddToPlaylistState> = _addToPlaylist.asStateFlow()

    /**
     * @param asSheet whether to show the modal. False from the player, which
     *   shows the same picker in its own panel and would otherwise get both.
     */
    fun openAddToPlaylist(trackUri: String?, trackTitle: String, asSheet: Boolean = true) {
      container.accountLocalData.locked {
        val account = container.accountLocalData.capture()
        container.collectionBatch.watched = null
        _addToPlaylist.update { previous -> AddToPlaylistState(
            revision = previous.revision + 1,
            accountSession = account?.requestSession,
            open = asSheet,
            trackUri = trackUri,
            trackTitle = trackTitle,
            // Only what an account can actually be written to. The library
            // list also carries File locali, which is the phone's own music and
            // has no playlist behind it anywhere: offered here it is a row that
            // can only ever fail, and it looks exactly like the ones that work.
            //
            // Nor the playlists it only follows: the access point says which
            // ones this account may add to, and offering the others is a row
            // that fails with "not yours" after the tap.
            playlists = (_state.value as? UiState.Ready)?.playlists.orEmpty()
                .let { rows -> dev.lelonio.square.ui.library.editableCollectionDestinations(
                    rows, account?.account?.id) }
                .map { it.copy(name = it.name.ifBlank { string(R.string.unnamed) }) },
            liked = trackUri != null && trackUri in likedTracks.value,
            // No Web API condition: every write here goes through the access
            // point (see addToPlaylist), so a missing developer app is no
            // reason to refuse the sheet.
            error = if (trackUri?.startsWith("spotify:track:") != true) string(R.string.track_cannot_be_added)
                else withoutNetwork()?.let { string(it) },
        ) }
      }
    }

    /**
     * L5 (Square 08efc670 by Lelonio): the same sheet, for every song of an
     * album or a playlist at once. The page the songs come from is left out of
     * the destinations: adding a list to itself only doubles it.
     */
    fun openAddAllToPlaylist(tracks: List<CatalogTrack>, title: String, sourceUri: String?) {
      container.accountLocalData.locked {
        val account = container.accountLocalData.capture()
        val uris = dev.lelonio.square.ui.library.batchTrackUris(tracks)
        // One of other songs already on its way is shown in the sheet too, but how it ends is not.
        container.collectionBatch.watched = uris
        _addToPlaylist.update { previous -> AddToPlaylistState(
            revision = previous.revision + 1,
            accountSession = account?.requestSession,
            open = true,
            trackUri = null,
            trackTitle = title,
            playlists = (_state.value as? UiState.Ready)?.playlists.orEmpty()
                .let { rows -> dev.lelonio.square.ui.library.editableCollectionDestinations(
                    rows, account?.account?.id) }
                .filterNot { it.uri == sourceUri }
                .map { it.copy(name = it.name.ifBlank { string(R.string.unnamed) }) },
            batch = uris,
            error = if (uris.isEmpty()) string(R.string.track_cannot_be_added) else withoutNetwork()?.let { string(it) },
        ) }
      }
    }

    /**
     * L5: the whole album or playlist on its way, which outlives this sheet and
     * this model; see CollectionBatchController in SquareApplication.
     */
    val collectionBatch: StateFlow<dev.lelonio.square.ui.library.BatchAdd?> get() = container.collectionBatch.state

    /** [openAddAllToPlaylist]'s songs into [playlist]; refused while another batch runs. */
    private fun addAllToPlaylist(current: AddToPlaylistState, playlist: CatalogPlaylist, uris: List<String>) {
        if (uris.isEmpty() || current.playlists.none { it.uri == playlist.uri }) return
        val session = container.accountLocalData.captureOnline()?.requestSession
        if (current.accountSession == null || current.accountSession != session) {
            _addToPlaylist.compareAndSet(current, current.copy(error = string(R.string.add_failed, playlist.name)))
            return
        }
        container.collectionBatch.start(playlist, uris, session)
    }

    /** The sheet's Stop: the chunk on its way is finished and counted, nothing after it. */
    fun stopCollectionBatch() = container.collectionBatch.stop()

    /** The sheet's Continue: from the songs already in, not from the start. */
    fun resumeCollectionBatch() { collectionBatch.value?.takeIf(::ofThisSignIn)?.let(container.collectionBatch::resume) }

    /** The sheet's way on for a batch nobody can tell about: all of it, again. */
    fun restartCollectionBatch() { if (collectionBatch.value?.let(::ofThisSignIn) == true) container.collectionBatch.restart() }

    private fun ofThisSignIn(batch: dev.lelonio.square.ui.library.BatchAdd) =
        batch.accountSession == container.accountLocalData.capture()?.requestSession

    /** Where a batch with no sheet of its own stopped. «Try again» is for that one, and not for whatever was copied since. */
    private fun sayStopped(batch: dev.lelonio.square.ui.library.BatchAdd): Unit = AppNotices.say(getApplication(),
        batch.error ?: string(R.string.batch_stopped, batch.added, batch.total, batch.destination.name),
        dev.antigravity.fluidengine.ui.fluid.FluidNotificationTone.Error, group = "not-added",
        retry = if (!batch.resumable) null else { {
            // With another on its way it has to wait, and is still there to be asked for.
            if (container.collectionBatch.running) sayStopped(batch)
            else if (ofThisSignIn(batch)) container.collectionBatch.resume(batch)
        } })

    /**
     * Follows the batch for what this model shows: the "in a playlist" marks
     * for the songs confirmed in, and the destination read afresh once it is over.
     */
    private val collectionBatchFollower = viewModelScope.launch {
        var settled: Pair<String, Int>? = null
        container.collectionBatch.state.collect { batch ->
            if (batch == null) return@collect
            if (!batch.destination.uri.endsWith(":collection") && batch.added > 0) {
                _inPlaylists.value = _inPlaylists.value + batch.uris.take(batch.added)
            }
            // With its sheet closed its end is said by the app, and so is stopping half way (D5).
            if (!batch.running && !batch.finished && !container.collectionBatch.seen(batch)) sayStopped(batch)
            val key = batch.destination.uri to batch.added
            if (!batch.running && settled != key) {
                settled = key
                invalidateContext(batch.destination.uri)
                if (_playlist.value.uri == batch.destination.uri) openPlaylist(batch.destination)
            }
        }
    }

    fun closeAddToPlaylist() {
        _addToPlaylist.update { it.copy(open = false, busy = null, revision = it.revision + 1) }
        // L5: a batch carries on without the sheet and says when it is done; one
        // that is over has been seen, and is forgotten.
        container.collectionBatch.watched = null
        container.collectionBatch.dismiss()
    }

    /** The player's own list of playlists has gone with its panel: what is still on its way is said by the app (D5). */
    fun leavePlaylistPanel() = _addToPlaylist.update { if (it.open) it else it.copy(busy = null, revision = it.revision + 1) }

    /**
     * Appends the captured track to [playlist].
     *
     * Not optimistic, unlike the heart it replaces: this writes to something the
     * user keeps, the result is a row appearing in a list rather than a filled
     * icon, and there is nothing to undo it with if the call turns out to have
     * failed. So the sheet waits, then says which playlist it went into.
     */
    fun addToPlaylist(playlist: CatalogPlaylist) {
        val current = _addToPlaylist.value
        current.batch?.let { return addAllToPlaylist(current, playlist, it) }
        if (current.trackUri?.startsWith("spotify:track:") != true) return
        if (current.busy != null || current.playlists.none { it.uri == playlist.uri }) return
        val generation = current.revision + 1
        val sameSession = current.accountSession != null &&
            current.accountSession == container.accountLocalData.captureOnline()?.requestSession
        val lease = if (sameSession) dev.lelonio.square.ui.library.CollectionWriteLease.capture(container.accountLocalData) else null
        if (lease == null) {
            _addToPlaylist.compareAndSet(current, current.copy(error = string(R.string.add_failed, playlist.name)))
            return
        }
        val unsaving = playlist.uri.endsWith(":collection") && current.trackUri in likedTracks.value
        if (!_addToPlaylist.compareAndSet(current,
                current.copy(revision = generation, busy = playlist.uri, done = null, removed = null, error = null))) return
        writeToPlaylist(playlist, current, lease, generation, unsaving)
    }

    /**
     * What the sheet was [asked] for, into a [playlist] made from it, once the sheet is closed or is about something
     * else: that one is left as it is found, and a notice says it if the song did not go in (D5).
     */
    internal fun addBehindTheSheet(asked: AddToPlaylistState, playlist: CatalogPlaylist) {
        // The one that is open can offer it too.
        _addToPlaylist.update { if (it.open) it.copy(playlists = listOf(playlist) + it.playlists.filter { row -> row.uri != playlist.uri }) else it }
        val session = container.accountLocalData.captureOnline()?.requestSession
        val lease = if (asked.accountSession == null || asked.accountSession != session) null
            else dev.lelonio.square.ui.library.CollectionWriteLease.capture(container.accountLocalData)
        val songs = asked.batch
        when {
            songs != null -> if (lease == null || !container.collectionBatch.start(playlist, songs, session)) sayNotAdded(asked, playlist)
            lease == null -> sayNotAdded(asked, playlist)
            else -> writeToPlaylist(playlist, asked, lease, generation = NO_SHEET, unsaving = false)
        }
    }

    /** Said in the app, since there is no sheet to say it any more; and asked for again from there. */
    private fun sayNotAdded(asked: AddToPlaylistState, playlist: CatalogPlaylist, why: String? = null) = AppNotices.say(
        getApplication(),
        // And why, when it is that Spotify cannot be reached.
        why ?: listOfNotNull(
            if (asked.trackTitle.isBlank()) string(R.string.add_failed, playlist.name)
            else string(R.string.pagine_not_added, asked.trackTitle, playlist.name),
            withoutNetwork()?.let { string(it) },
        ).joinToString(" "),
        dev.antigravity.fluidengine.ui.fluid.FluidNotificationTone.Error, group = "not-added",
        retry = if (why == null) { { addBehindTheSheet(asked, playlist) } } else null,
    )

    /** The song [asked] for, in or out of [playlist]. How it went is said by the sheet of [generation], or by a notice if that is gone. */
    private fun writeToPlaylist(
        playlist: CatalogPlaylist, asked: AddToPlaylistState,
        lease: dev.lelonio.square.ui.library.CollectionWriteLease, generation: Long, unsaving: Boolean,
    ) {
        val trackUri = asked.trackUri?.takeIf { it.startsWith("spotify:track:") } ?: return
        val toLibrary = playlist.uri.endsWith(":collection")
        fun gone() = _addToPlaylist.value.revision != generation
        viewModelScope.launch {
            var answered = false
            try {
                withContext(Dispatchers.IO) {
                    lease.receipt {
                        if (toLibrary) NativeBridge.setLiked(trackUri, !unsaving)
                        else NativeBridge.addToPlaylist(playlist.uri, trackUri)
                    }
                }
                currentCoroutineContext().ensureActive()
                lease.confirm {
                    answered = true
                    // I11's shared confirmation method also clears an earlier negative lookup.
                    if (toLibrary) container.likedTracks.recordConfirmed(trackUri, !unsaving)
                    else _inPlaylists.value = _inPlaylists.value + trackUri
                    _addToPlaylist.update { shown -> if (shown.revision == generation) shown.copy(
                            busy = null,
                            done = if (unsaving) null else playlist.name,
                            removed = if (unsaving) playlist.name else null,
                            liked = if (toLibrary) !unsaving else shown.liked,
                        ) else shown }
                    if (toLibrary) likedListChanged(trackUri, !unsaving)
                    else {
                        invalidateContext(playlist.uri)
                        if (_playlist.value.uri == playlist.uri) openPlaylist(playlist)
                    }
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) { answered = true; throw cancelled }
            catch (failure: Exception) {
                currentCoroutineContext().ensureActive()
                // A song sent to a playlist and not answered for may be in it. It is not «not added», and «Try again»
                // would put it there twice: a heart is the same heart however often it is sent, a song is not.
                val unknown = !toLibrary && !dev.lelonio.square.nativecore.WriteFailure.of(failure).nothingDone
                // With the connection gone it is still known that nothing was sent, and that is said below.
                if (!lease.accountCurrent() && (toLibrary || unknown || !lease.sameAccount())) return@launch
                answered = true
                val said = spotifySays(failure)
                android.util.Log.e(TAG, "add to playlist failed: ${chain(failure)} / $said", failure)
                val why = when {
                    unsaving -> string(R.string.remove_failed, playlist.name)
                    unknown && asked.trackTitle.isNotBlank() -> string(R.string.pagine_add_unconfirmed, asked.trackTitle, playlist.name)
                    unknown -> string(R.string.wf_root_collection_unconfirmed)
                    (failure as? retrofit2.HttpException)?.code() == 403 -> whyForbidden(said)
                    else -> null
                }
                _addToPlaylist.update { shown -> if (shown.revision == generation) shown.copy(
                    busy = null,
                    error = why ?: string(R.string.add_failed, playlist.name),
                ) else shown }
                if (gone()) sayNotAdded(asked, playlist, why)
            } finally {
                if (!answered && gone() && lease.sameAccount()) sayNotAdded(asked, playlist, string(R.string.wf_root_collection_unconfirmed))
                _addToPlaylist.update { shown -> dev.lelonio.square.ui.library.finishCollectionPickerAttempt(
                    shown, generation, playlist.uri, string(R.string.wf_root_collection_unconfirmed)) }
            }
        }
    }

    private val pendingLikes = dev.lelonio.square.ui.player.PendingLikes(container.likedTracks.state)

    /** What the player's heart shows (G2-24): what is in Liked Songs, and what has just been put there. */
    val likedOrLiking: StateFlow<Set<String>> = pendingLikes.shown
        .stateIn(viewModelScope, SharingStarted.Eagerly, container.likedTracks.known.value)

    /** Writes nobody has answered for, being asked about again; see [confirmLikeLater]. */
    private val unconfirmedLikes = mutableSetOf<String>()

    /** The same ones on the phone, for the next time the app is opened. */
    private val keptLikes = dev.lelonio.square.data.UnconfirmedLikes(app)

    /**
     * Puts [trackUri] in Liked Songs from the player's heart.
     *
     * Shown at once, unlike a playlist picked from the list ([addToPlaylist]): a heart is a gesture and not a
     * choice, and one that fills half a second late reads as one that was not pressed. And from there on it says
     * what is true and nothing else (B-7):
     *
     * - the account took it: filled, even if the connection went the moment after;
     * - it did not: empty, and the app says of which song, since another may be playing by then (B-13);
     * - nobody can tell, because the connection went while it was being asked: the account is asked, and if it
     *   cannot be, the heart is empty, the app says that it will look again, and looks: now, or the next time it
     *   is opened.
     *
     * Nothing is said when it is the account that has changed: the song belonged to the other one.
     */
    fun like(trackUri: String, title: String = "") {
        if (!trackUri.startsWith("spotify:track:")) return
        val lease = dev.lelonio.square.ui.library.CollectionWriteLease.capture(container.accountLocalData)
        if (lease == null) {
            sayOfLike(R.string.lettore_like_failed, title)
            return
        }
        viewModelScope.launch {
            var outcome: Boolean? = true
            // To its end once begun, page or no page: a write that is on its way is not undone by leaving.
            pendingLikes.put(trackUri) {
                withContext(kotlinx.coroutines.NonCancellable) {
                    keptLikes.add(lease.owner, trackUri, title)
                    outcome = writeLike(lease, trackUri)
                    if (outcome == false) keptLikes.remove(lease.owner, trackUri)
                }
            }
            if (outcome == true || !lease.sameAccount()) return@launch
            if (outcome == false) sayOfLike(R.string.lettore_like_failed, title)
            else {
                sayOfLike(R.string.lettore_like_unconfirmed, title)
                confirmLikeLater(lease, trackUri, title)
            }
        }
    }

    /** True when it is in Liked Songs, false when it is not, null when there is nobody to ask. */
    private suspend fun writeLike(lease: dev.lelonio.square.ui.library.CollectionWriteLease, trackUri: String): Boolean? {
        var sent = false
        var taken = false
        try {
            withContext(Dispatchers.IO) {
                lease.dispatch {
                    sent = true
                    NativeBridge.setLiked(trackUri, true)
                    taken = true
                }
            }
        } catch (failure: Exception) {
            // Also a session that ended behind an answer already given, which is how a write that was taken used to
            // empty the heart without a word.
            android.util.Log.w(TAG, "like, taken=$taken: ${chain(failure)}", failure)
        }
        if (!lease.sameAccount()) return null
        if (!sent) return false
        if (taken) container.likedTracks.recordConfirmed(trackUri, true)
        else container.likedTracks.reread(trackUri).let { if (it != true) return it }
        // The playlists may already be open on this very song, from a long press meanwhile.
        _addToPlaylist.update { shown ->
            if (shown.trackUri == trackUri && shown.busy == null) shown.copy(liked = true) else shown
        }
        likedListChanged(trackUri, liked = true)
        return true
    }

    /**
     * Asks about [trackUri] every time there is a connection to ask over, until there is an answer. After
     * [LIKE_RECHECKS] of them it stops for now: the song stays among [keptLikes], and is asked about again when the
     * account next comes on line ([lookAgainAtLikes]).
     */
    private fun confirmLikeLater(lease: dev.lelonio.square.ui.library.CollectionWriteLease, trackUri: String, title: String) {
        if (!unconfirmedLikes.add(trackUri)) return
        viewModelScope.launch {
            try {
                var wait = LIKE_RECHECK_MS
                repeat(LIKE_RECHECKS) {
                    container.accountLocalData.access.first { !lease.sameAccount() || container.accountLocalData.captureOnline() != null }
                    // Answered some other way meanwhile: pressed again and taken, or taken off from the list.
                    if (!lease.sameAccount() || trackUri !in keptLikes.of(lease.owner)) return@launch
                    if (trackUri in container.likedTracks.known.value) return@launch keptLikes.remove(lease.owner, trackUri)
                    when (container.likedTracks.reread(trackUri)) {
                        true -> return@launch likedListChanged(trackUri, liked = true)
                        false -> {
                            keptLikes.remove(lease.owner, trackUri)
                            return@launch sayOfLike(R.string.lettore_like_failed, title)
                        }
                        null -> Unit
                    }
                    delay(wait)
                    wait = (wait * 2).coerceAtMost(LIKE_RECHECK_MOST_MS)
                }
            } finally { unconfirmedLikes.remove(trackUri) }
        }
    }

    /** The hearts the app was closed on, or gave up on, before anybody had answered for them (N-6). */
    private fun lookAgainAtLikes() {
        val lease = dev.lelonio.square.ui.library.CollectionWriteLease.capture(container.accountLocalData) ?: return
        for ((uri, title) in keptLikes.of(lease.owner)) {
            // Not one that is on its way at this moment: that one will say by itself.
            if (uri in container.likedTracks.known.value || uri !in likedOrLiking.value) confirmLikeLater(lease, uri, title)
        }
    }

    private fun sayOfLike(message: Int, title: String) = AppNotices.say(
        getApplication(), string(message, title).trimStart(' ', '\u00a0', ':'),
        dev.antigravity.fluidengine.ui.fluid.FluidNotificationTone.Error, group = "like",
    )

    /**
     * The copy of Liked Songs on this phone, with [trackUri] put in it or taken out.
     *
     * Not thrown away, as it was at every heart (B-14): it is the longest list there is, and the next time it was
     * opened it began again from nothing. The newest is the first of it, as Spotify has it. When the song cannot be
     * read to be written there the copy is left as it is: it has no stamp of its own, so opening it reads the list
     * again behind it in any case.
     */
    private fun likedListChanged(trackUri: String, liked: Boolean) {
        val access = container.accountLocalData.capture() ?: return
        keptLikes.remove(access.namespace, trackUri)
        val collection = (_state.value as? UiState.Ready)?.playlists?.firstOrNull { it.uri.endsWith(":collection") } ?: return
        viewModelScope.launch {
            val track = if (liked) resolveTrack(trackUri) else null
            // Taken off again while its name was being looked for (N-4).
            if (liked != (trackUri in likedTracks.value)) return@launch
            fun changed(tracks: List<CatalogTrack>) = when {
                !liked -> tracks.filterNot { it.uri == trackUri }
                track == null || tracks.any { it.uri == trackUri } -> tracks
                // Dated like the others where they are: without a date it is the last of "recently added" (N-9).
                hasKnownPlaylistAddedAt(tracks) -> listOf(track.copy(addedAt = java.time.Instant.now().toString())) + tracks
                else -> listOf(track) + tracks
            }
            // A connection that has gone since is no other account: the copy is on this phone.
            val now = container.accountLocalData.capture()?.takeIf { it.binding == access.binding } ?: return@launch
            playlistEntries.invalidate(collection.uri)
            val key = playlistContextCaches.memoryKey(collection.uri, now)
            contextCache[key]?.let { contextCache[key] = it.copy(tracks = changed(it.tracks)) }
            val page = _playlist.value
            if (page.uri == collection.uri) {
                // One that is still being read would be written over by the end of that reading, and that is also a
                // list already whole on the screen, being read again behind it without a sign (N-1). And one kept on
                // the phone is read again for the sake of its files: it is the reading that sends for them (N-5).
                val reading = page.loading || page.loadingMore || playlistJob?.isActive == true
                _playlist.update { it.copy(tracks = changed(it.tracks)) }
                if (reading || (liked && track == null) || collection.uri in container.downloads.owners.value) openPlaylist(collection)
            }
            runCatching { playlistContextCaches.disk(now).edit(collection.uri, container.accountLocalData, now, ::changed) }
        }
    }

    private val playlistEntries = PlaylistEntries()
    private val _playlist get() = playlistEntries.activeState
    val playlist: StateFlow<PlaylistState> get() = _playlist.asStateFlow()
    internal val playlistEntryRevision get() = playlistEntries.revision
    internal fun playlistAuthority() = container.accountLocalData.capture()?.binding?.lineage
    private val playlistSelection: PlaylistEntrySelection by lazy {
        PlaylistEntrySelection(playlistEntries, ::playlistAuthority,
            stopRead = {
                playlistRequests.invalidate()
                playlistJob?.cancel()
                playlistJob = null
            },
            changed = { playlistEdits.detailOpened() },
            reconcile = { playlistEdits.mergeDetailRead(it, 0L) },
            open = ::openPlaylist,
        )
    }
    internal fun preparePlaylistNavigation(playlist: CatalogPlaylist) = playlistSelection.prepare(playlist)
    internal fun playlistEntry(id: String, uri: String?) =
        playlistEntries.entry(id, CatalogPlaylist(uri.orEmpty(), "")).state.asStateFlow()
    internal fun playlistPageMemory(id: String) = playlistEntries.memory(id)
    internal fun isCurrentPlaylistEntry(id: String) = playlistEntries.activeId == id
    internal fun enqueueReadyCollection(id: String, enqueue: (List<CatalogTrack>) -> Unit): Boolean {
        if (!isCurrentPlaylistEntry(id)) return false
        val tracks = _playlist.value.collectionQueueTracks() ?: return false
        enqueue(tracks)
        return true
    }
    internal fun releasePlaylistEntry(id: String) = playlistEntries.release(id)
    internal fun selectPlaylistEntry(id: String?, uri: String? = null, authority: String? = null) =
        playlistSelection.select(id, uri, authority)
    private fun revokePlaylistEntries() = playlistSelection.revoke()

    // The controller consumes receipts directly into the same state the library and detail render.
    private val playlistEdits: dev.lelonio.square.ui.playlist.PlaylistEdits by lazy {
        val accounts = container.accountLocalData
        dev.lelonio.square.ui.playlist.PlaylistEdits(
            scope = viewModelScope, accounts = accounts, library = _state, detail = _playlist,
            currentDetail = { _playlist },
            service = { error("Network-scoped playlist factory required") },
            networkService = { access, network ->
                val backend = container.activeBackend
                object : dev.lelonio.square.ui.playlist.PlaylistEditService {
                    private fun permission(): dev.lelonio.square.data.SpotifyNetworkPolicy.Permit =
                        network.also { it.check() }
                    private suspend fun writer(): dev.lelonio.square.data.SpotifyApi {
                        val permit = permission()
                        accounts.requireOnline(access)
                        check(container.activeBackend === backend) { "Playlist source changed" }
                        return dev.lelonio.square.data.accountWriteApi(accounts, access, container.webApi.tokens,
                            dev.lelonio.square.data.PLAYLIST_EDIT_SCOPES, permit)
                    }
                    /**
                     * The engine's playlist service, so no own application is needed; see SpotifyPlaylistCreation. With
                     * the session of whoever asked and of nobody else ([onlyFor]); what stops [step] before it begins
                     * says that nothing was sent.
                     */
                    private suspend fun <T> engine(step: () -> T): T = withContext(Dispatchers.IO) {
                        var begun = false
                        try {
                            check(container.activeBackend === backend) { "Playlist source changed" }
                            permission().dispatchWithAdmission(accounts.onlyFor(access), requireNativeScope = true) {
                                begun = true
                                step()
                            }
                        } catch (failure: Exception) {
                            if (begun || failure is kotlinx.coroutines.CancellationException) throw failure
                            throw IllegalStateException("unsent: ${failure.message}", failure)
                        }
                    }
                    override suspend fun create(name: String): CatalogPlaylist {
                        permission()
                        accounts.requireOnline(access)
                        return dev.lelonio.square.data.SpotifyPlaylistCreation(
                            engineReady = { NativeBridge.isConnected },
                            engineCreate = { title -> engine { NativeBridge.createPlaylist(title) } },
                            engineKeep = { uri -> engine { NativeBridge.keepNewPlaylist(uri, public = false) } },
                            engineName = { uri, title -> engine { NativeBridge.setPlaylistName(uri, title) } },
                            webCreate = { title ->
                                val user = container.api.me()
                                permission()
                                accounts.requireOnline(access)
                                check(user.id == access.account.id) { "Spotify profile belongs to another account" }
                                // me/playlists (C4), and private said out loud (C9).
                                val created = writer().createPlaylist(
                                    dev.lelonio.square.data.PlaylistDetailsDto(title, isPublic = false))
                                dev.lelonio.square.backend.createdSpotifyPlaylist(created, user.id)
                            },
                            accountId = access.account.id,
                        ).create(name)
                    }
                    override suspend fun rename(uri: String, name: String) {
                        accounts.requireOnline(access)
                        // The playlist service first; the Web API sets the same name after it.
                        val renamed = runCatching { engine { NativeBridge.setPlaylistName(uri, name) } }
                            .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
                            .onFailure { android.util.Log.w(TAG, "playlist service refused the name: ${describe(it)}") }
                            .isSuccess
                        if (renamed) return
                        writer().renamePlaylist(uri.substringAfterLast(':'), dev.lelonio.square.data.PlaylistNameDto(name))
                    }
                    override suspend fun delete(uri: String) {
                        accounts.requireOnline(access)
                        // Out of the rootlist first, as Spotify's own clients
                        // delete one; `playlists/{id}/followers` is gone for
                        // registered applications since March 2026 (C3).
                        dev.lelonio.square.data.SpotifyLibraryWrites(
                            gatewayKeep = { _, _ -> false },
                            gatewayFollowUser = { _, _ -> false },
                            rootlist = { playlist, keep ->
                                // The same guard as the Web API's writer below.
                                check(container.activeBackend === backend) { "Playlist source changed" }
                                keepInRootlist(access, permission(), playlist, keep)
                            },
                            writer = { scopes ->
                                val permit = permission()
                                accounts.requireOnline(access)
                                check(container.activeBackend === backend) { "Playlist source changed" }
                                dev.lelonio.square.data.accountWriteApi(accounts, access, container.webApi.tokens,
                                    scopes, permit)
                            },
                            rootlistHas = { playlist -> rootlistUris()?.let { playlist in it } },
                        ).set(uri, keep = false)
                    }
                    override suspend fun remove(uri: String, trackUri: String, copy: dev.lelonio.square.ui.playlist.SongCopy): List<String> =
                        engine { NativeBridge.removeFromPlaylist(uri, trackUri, copy.number, copy.of, copy.added, copy.others) }
                }
            },
            invalidate = { uri, access ->
                playlistEntries.invalidate(uri)
                contextCache.remove(playlistContextCaches.memoryKey(uri, access))
                viewModelScope.launch {
                    try { playlistContextCaches.disk(access).remove(uri, accounts, access) }
                    catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                    catch (failure: Exception) { android.util.Log.w(TAG, "playlist cache invalidation failed", failure) }
                }
            },
            stopDetailRead = { uri ->
                if (_playlist.value.uri == uri) {
                    playlistRequests.invalidate()
                    playlistJob?.cancel()
                    _playlist.value = _playlist.value.copy(loading = false, loadingMore = false)
                }
            },
            reloadDetail = { uri ->
                val page = _playlist.value
                // With no account to ask for, for the moment, what is there stays and is read again as soon as there is one.
                if (page.uri == uri) {
                    if (accounts.capture() != null) openPlaylist(CatalogPlaylist(uri, page.name, page.artworkUrl))
                    else playlistSelection.awaitAvailability()
                }
            },
            // A slow network is no reason to refuse a rename.
            onlineAllowed = { !SpotifyNetworkPolicy.manual.value },
            inDoubt = { access, _ -> changeInDoubt(access, null) },
            sameSignIn = ::sameSignIn,
            logFailure = { android.util.Log.e(TAG, "playlist edit unconfirmed: ${chain(it)}", it) },
        )
    }


    /** Search box contents and results. */
    data class SearchState(
        val query: String = "",
        val loading: Boolean = false,
        val results: SearchResults = SearchResults(),
        val error: String? = null,
        /**
         * Set when a search had nowhere to go, so the screen can offer the way
         * out instead of an empty page.
         *
         * Rare now: Spotify's own gateway answers anyone who is signed in, and
         * only a retired query hash sends a search back to the registered
         * application that used to be the only way in.
         */
        val needsSetup: Boolean = false,
        val resultScope: SearchResultScope = SearchResultScope.ONLINE,
        val retryAvailable: Boolean = false,
        /** L10: the next page of the same search is on its way. */
        val loadingMore: Boolean = false,
        /** L10: what the chips may still page through; see SearchRequestCoordinator.Snapshot. */
        internal val paging: SearchRequestCoordinator.Snapshot? = null,
    ) {
        /** L10: whether the rows under [kind]'s chip may ask for another page. */
        fun canLoadMore(kind: dev.lelonio.square.data.SearchResultKind): Boolean = paging?.canLoadMore(kind) == true

        /** L10: [kind] has more to come, whether or not a page is on its way. */
        fun mayPage(kind: dev.lelonio.square.data.SearchResultKind): Boolean = paging?.mayPage(kind) == true
    }

    private val _search = MutableStateFlow(SearchState())
    val search: StateFlow<SearchState> = _search.asStateFlow()
    private var searchJob: Job? = null

    private var searchAccess: dev.lelonio.square.data.AccountLocalDataCoordinator.Access? = null
    private val searchRequests = SearchRequestCoordinator(
        scope = viewModelScope,
        local = { query -> SearchResults(tracks = findDownloadedTracks(
            query, container.downloads.files.value.keys, container.downloads::trackOf,
        )) },
        publish = publish@{ value ->
            val access = searchAccess ?: return@publish
            if (!container.accountLocalData.isCurrent(access)) return@publish
            container.downloads.read(access) { _search.value = SearchState(
                query = value.query, loading = value.loading, results = value.results,
                error = value.error?.let(::describe), needsSetup = value.needsSetup,
                resultScope = value.resultScope, retryAvailable = value.retryAvailable,
                loadingMore = value.loadingMore, paging = value,
            ) }
        },
        debounceMs = SEARCH_DEBOUNCE_MS,
        onlineAllowed = { !SpotifyNetworkPolicy.manual.value &&
            !dev.lelonio.square.playback.OfflineMode.active.value &&
            searchAccess?.let(container.accountLocalData::isOnlineCurrent) == true },
    )

    fun onSearchQuery(query: String) = submitSearch(query, retry = false)

    fun retrySearch() {
        if (_search.value.loading || _search.value.query.isBlank()) return
        submitSearch(_search.value.query, retry = true)
    }

    /**
     * L10 (Square a08d90bb): the next page of the search on screen, asked for by
     * the list as it nears its end. Same account, same network rules and same
     * backend as the first page; see SearchRequestCoordinator.loadMore.
     */
    fun loadMoreSearch(kind: dev.lelonio.square.data.SearchResultKind) {
        val accounts = container.accountLocalData
        val access = searchAccess ?: return
        if (!accounts.isCurrent(access) || !accounts.isOnlineCurrent(access)) return
        val query = _search.value.query
        val backend = container.activeBackend
        val permit = runCatching { SpotifyNetworkPolicy.capture() }.getOrNull() ?: return
        searchRequests.loadMore(kind, { write -> accounts.use(access, write) }) { offset ->
            accounts.requireOnline(access)
            permit.check()
            backend.searchMore(query, SearchLabels(
                artist = string(R.string.artist), album = string(R.string.album), playlist = string(R.string.playlist),
            ), offset).also { accounts.requireOnline(access); permit.check() }
        }
    }

    fun retrySearchIfNeeded() {
        if (!SpotifyNetworkPolicy.manual.value && !dev.lelonio.square.playback.OfflineMode.active.value &&
            _search.value.retryAvailable) retrySearch()
    }

    private fun submitSearch(query: String, retry: Boolean) {
        val accounts = container.accountLocalData
        val access = accounts.capture() ?: run {
            searchRequests.invalidate()
            _search.value = SearchState(query = query)
            return
        }
        searchAccess = access
        val backend = container.activeBackend
        val offline = SpotifyNetworkPolicy.manual.value || dev.lelonio.square.playback.OfflineMode.active.value ||
            !accounts.isOnlineCurrent(access)
        val permit = if (offline) null else runCatching { SpotifyNetworkPolicy.capture() }.getOrNull()
        val reader: suspend () -> dev.lelonio.square.backend.SearchOutcome = {
            accounts.requireOnline(access)
            val network = checkNotNull(permit)
            network.check()
            backend.searchOutcome(query, SearchLabels(
                artist = string(R.string.artist), album = string(R.string.album), playlist = string(R.string.playlist),
            )).also { accounts.requireOnline(access); network.check() }
        }
        val publication: (() -> Unit) -> Unit = { write -> accounts.use(access, write) }
        searchJob = if (retry) searchRequests.retryWithAdmission(offline || permit == null, publication, reader)
            else searchRequests.submitWithAdmission(query, offline || permit == null, publication, reader)
    }

    /** The user's own Spotify application, used for search. */
    data class WebApiState(
        val clientId: String = "",
        val connected: Boolean = false,
        val connecting: Boolean = false,
        val error: String? = null,
        /** What the user must register as a redirect URI in their dashboard. */
        val redirectUri: String = SpotifyOAuth.REDIRECT_URI,
        /**
         * Set when Spotify has refused the stored session, so the app can say
         * so and offer the way back in.
         *
         * The client id is already known and does not expire, so signing in
         * again is one tap: nothing has to be pasted or registered a second
         * time.
         */
        val expired: Boolean = false,
        /**
         * Set when the connected application was granted less than the app now
         * asks for.
         *
         * A permission that was added after someone signed in is never asked
         * for again on its own: the token goes on working for everything else,
         * and the one feature that needed it fails alone, with a 403 that says
         * nothing. That is exactly how "add to playlist" came to be broken for
         * a year. Noticing it here turns an unexplainable failure into one tap.
         */
        val incomplete: Boolean = false,
    )

    /** Whether the stored grant covers everything the app now asks for. */
    private fun grantIsComplete(): Boolean {
        val granted = container.webApi.tokens.granted
        // Not recorded: an application connected before the grant was written
        // down. Treated as incomplete, because it predates this being noticed
        // and so predates at least the permissions added since.
        if (granted.isEmpty()) return false
        return granted.containsAll(SpotifyOAuth.WEB_API_SCOPES)
    }

    fun webApiIdentityMessage(): String? = when (container.webApi.identityProblem) {
        dev.lelonio.square.auth.WebApiAccount.IdentityProblem.VERIFY_AGAIN -> string(R.string.wf_i10_identity_verify)
        dev.lelonio.square.auth.WebApiAccount.IdentityProblem.DIFFERENT_ACCOUNT -> string(R.string.wf_i10_identity_mismatch)
        dev.lelonio.square.auth.WebApiAccount.IdentityProblem.NATIVE_ACCOUNT_REQUIRED -> string(R.string.wf_i10_identity_native)
        null -> null
    }

    /** Signed in to Spotify, whether or not the library has arrived. Read again with every [state]. */
    val signedIn: Boolean get() = container.spotifySignedIn

    fun webApiReadyForArtist(): Boolean = container.webApi.isReady

    /**
     * Whether opening this artist has to ask for the Web API first.
     *
     * No longer, for anyone signed in to Spotify (C1): the page reads Spotify's
     * own artist page through the engine's session (Gateway.artistOverview),
     * and the Web API is only its fallback.
     */
    fun artistNeedsWebApi(uri: String): Boolean = dev.lelonio.square.ui.library.i09ArtistNeedsWebApi(
        uri, artistReaderReady(),
        if (container.accountLocalData.capture() != null) container.downloads.owners.value.keys else emptySet(),
    )

    /** An artist page can be read online: through the engine's session, or the Web API. */
    private fun artistReaderReady(): Boolean = container.spotifySignedIn || container.webApi.isReady

    private val _webApi = MutableStateFlow(
        WebApiState(
            clientId = container.webApi.clientId.value.orEmpty(),
            connected = container.webApi.isReady,
            incomplete = container.webApi.isReady && !grantIsComplete(),
            error = webApiIdentityMessage(),
            expired = container.webApi.keyLost,
        ),
    )
    val webApi: StateFlow<WebApiState> = _webApi.asStateFlow()

    init {
        // Only worth saying while there is a client id to sign in with again:
        // an account that was never connected has its own setup card, and a
        // notice about a session that expired would be about nothing.
        viewModelScope.launch {
            container.webApi.tokens.sessionLost.collect {
                if (container.webApi.clientId.value == null) return@collect
                _webApi.value = _webApi.value.copy(connected = false, expired = true)
            }
        }
    }

    /** The notice is dismissed by hand; search and the feed keep working without it. */
    fun dismissWebApiExpiry() {
        _webApi.value = _webApi.value.copy(expired = false)
    }

    private var webApiJob: Job? = null
    private var webApiAttempt = 0L

    private fun cancelWebApiAuthorization() {
        webApiAttempt++
        webApiJob?.cancel()
        webApiJob = null
    }

    fun cancelWebApiSetup() {
        cancelWebApiAuthorization()
        if (!container.webApi.isReady) {
            container.webApi.disconnect()
            webApiKeyChanged()
        }
        // The key of before, if it is still good, goes on being the one in use (F-13).
        _webApi.value = _webApi.value.copy(connecting = false, connected = container.webApi.isReady,
            error = string(R.string.wf_i10_login_cancelled))
    }

    /**
     * Another key, or none: the account is the same, and so are its albums and artists. They stay where they
     * are and are asked for again, since the gateway answers without a key (CA-3); emptying them made them
     * vanish from the library the moment the key was disconnected.
     */
    private fun webApiKeyChanged() {
        feedRequests.invalidate()
        loadSavedAlbums()
        loadFollowedArtists()
    }

    /** Another account: nothing of this one may be left in sight. */
    private fun invalidateWebPersonalData() {
        savedAlbumsJob?.cancel()
        followedArtistsJob?.cancel()
        keptAlbums.clear()
        keptArtists.clear()
        feedRequests.invalidate()
    }

    private fun rejectWebApiIdentity() {
        // What that key read may be somebody else's, so here it does go before being asked for again.
        invalidateWebPersonalData()
        container.webApi.disconnect()
        webApiKeyChanged()
        _webApi.value = _webApi.value.copy(connected = false, connecting = false,
            error = string(R.string.wf_i10_identity_mismatch))
    }

    fun onWebApiClientIdChange(value: String) {
        if (value == _webApi.value.clientId) return
        cancelWebApiAuthorization()
        // Once, not at every letter: from the second on there is no key left to give up.
        if (container.webApi.tokens.isLoggedIn || _webApi.value.connecting) {
            container.webApi.disconnect()
            webApiKeyChanged()
        }
        _webApi.value = _webApi.value.copy(clientId = value, connected = false, connecting = false, error = null)
    }

    /**
     * Registers the client id and runs a second OAuth flow against it.
     *
     * A separate authorization from the playback login by necessity: an access
     * token is only valid for the application it was issued to, so the Web API
     * needs its own even though it is the same Spotify account behind both.
     */
    fun connectWebApi(openBrowser: dev.lelonio.square.auth.SpotifyLoginOpener): Job {
        cancelWebApiAuthorization()
        val attempt = webApiAttempt
        return viewModelScope.launch {
            val clientId = _webApi.value.clientId.trim()
            if (clientId.isEmpty()) {
                _webApi.value = _webApi.value.copy(error = string(R.string.enter_client_id))
                return@launch
            }

            if (SpotifyNetworkPolicy.manual.value || dev.lelonio.square.playback.OfflineMode.active.value) {
                _webApi.value = _webApi.value.copy(error = string(R.string.wf_i10_web_offline))
                return@launch
            }
            if (container.accountLocalData.captureOnline() == null) {
                _webApi.value = _webApi.value.copy(error = string(R.string.wf_i10_identity_native))
                return@launch
            }
            container.webApi.setClientId(clientId)
            if (!container.webApi.isReady) feedRequests.invalidate()
            val wasExpired = _webApi.value.expired
            _webApi.value = _webApi.value.copy(connecting = true, connected = container.webApi.isReady,
                error = null, expired = false)
            try {
                // Only the session that opened the browser may accept its eventual answer.
                val permit = SpotifyNetworkPolicy.capture()
                val accepted = container.webApi.authorizeIfCurrent(
                    identify = { token -> SpotifyOAuth.candidateAccountId(token, permit) },
                ) {
                    SpotifyOAuth.authorize(
                        getApplication(),
                        openBrowser,
                        clientId = clientId,
                        scopes = SpotifyOAuth.WEB_API_SCOPES,
                        networkPermit = permit,
                    )
                }
                if (!accepted || attempt != webApiAttempt) return@launch
                _webApi.value = _webApi.value.copy(
                    connecting = false,
                    connected = true,
                    // The old key can have been refused while the browser was open, and said so (CB-5).
                    expired = false,
                    incomplete = !grantIsComplete(),
                )
                _search.value = _search.value.copy(needsSetup = false)
                // New Web API authority also invalidates a formerly complete feed.
                webApiKeyChanged()
                loadFeed(force = true)
                loadProfile()
                // Re-run whatever the user had already typed.
                _search.value.query.takeIf { q -> q.isNotBlank() }?.let(::onSearchQuery)
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Exception) {
                if (attempt == webApiAttempt) {
                    android.util.Log.e(TAG, "web api login failed: ${chain(error)}", error)
                    _webApi.value = _webApi.value.copy(connected = container.webApi.isReady, expired = wasExpired, error = when (error) {
                        is SpotifyOAuth.AuthorizationDenied -> string(R.string.wf_i10_login_denied)
                        is SpotifyOAuth.BrowserDismissed -> string(R.string.wf_i10_login_cancelled)
                        is java.net.SocketTimeoutException -> string(R.string.wf_i10_login_timeout)
                        is java.net.BindException -> string(R.string.spotify_login_port_busy)
                        is android.content.ActivityNotFoundException -> string(R.string.spotify_login_no_browser)
                        is dev.lelonio.square.auth.WebApiAccount.IdentityMismatch -> string(R.string.wf_i10_identity_mismatch)
                        is dev.lelonio.square.auth.WebApiAccount.NativeAccountRequired -> string(R.string.wf_i10_identity_native)
                        else -> string(R.string.wf_i10_web_failed)
                    })
                }
            } finally {
                if (attempt == webApiAttempt) _webApi.value = _webApi.value.copy(connecting = false,
                    connected = container.webApi.isReady)
            }
        }.also { webApiJob = it }
    }

    fun disconnectWebApi() {
        cancelWebApiAuthorization()
        container.webApi.disconnect()
        webApiKeyChanged()
        _webApi.value = _webApi.value.copy(connecting = false, connected = false, incomplete = false,
            expired = false, error = null)
        // Not needsSetup: search comes from Spotify's own gateway now, and
        // giving up the registered application only gives up the fallback.
    }


    /** Locally recorded listening history; see [dev.lelonio.square.data.RecentStore]. */
    /**
     * Recently played, filtered to the source in use.
     *
     * One list on disk, two catalogues drawing from it: a Spotify URI in the
     * YouTube page is a tile that cannot be played, and the other way round.
     * Filtered rather than kept apart so that switching back finds the history
     * still there.
     */
    private val _friends =
        MutableStateFlow<List<dev.lelonio.square.data.FriendListen>>(emptyList())

    /**
     * What the people this account follows are playing.
     *
     * Kept rather than fetched per screen: it is one request, it changes on its
     * own schedule and not on the app's, and the header shows a corner of it
     * whether or not anybody has opened the list.
     */
    val friends: StateFlow<List<dev.lelonio.square.data.FriendListen>> = _friends.asStateFlow()

    /**
     * Reads the list again.
     *
     * Silent on failure by design. This is a private endpoint with no promises
     * attached, an account may follow nobody, and everybody it follows may be
     * listening privately: all three are the same empty list, and none of them
     * is worth an error on the home page.
     */
    fun loadFriends() = viewModelScope.launch {
        if (!awaitEngine()) return@launch
        runCatching { dev.lelonio.square.data.FriendActivity.friends() }
            .onSuccess { _friends.value = it }
            .onFailure { android.util.Log.w(TAG, "friend activity unavailable: ${describe(it)}") }
    }

    /**
     * How adding a friend is going, for the panel that asks for one.
     *
     * Idle until somebody types; a message afterwards, kept until the panel is
     * closed. Following somebody is a write to the account, and a write with no
     * answer is a button people press twice.
     */
    /** FAILED is a link nobody can read; ERROR, a good one that did not get through (F-16). */
    enum class AddFriend { IDLE, WORKING, DONE, FAILED, ERROR }

    private val _addFriend = MutableStateFlow(AddFriend.IDLE)
    val addFriendState: StateFlow<AddFriend> = _addFriend.asStateFlow()

    /** The last asked for: the panel closed, or another name sent, and the answer to the one before is not for it. */
    private var addFriendAsked = 0

    fun clearAddFriend() {
        addFriendAsked++
        _addFriend.value = AddFriend.IDLE
    }

    /**
     * Follows a Spotify listener, which is what "adding a friend" is here.
     *
     * By link or username, and only by those: Spotify's search covers tracks,
     * albums, artists and playlists, and has never covered people. So there is
     * nobody to look up — what can be done is take the profile the listener was
     * given, in any of the shapes it arrives in, and follow it.
     *
     * Appearing in the activity list afterwards is a separate matter and not
     * this app's to promise: that list is only ever people who both are
     * followed and have chosen to share what they play.
     */
    fun addFriend(input: String) = viewModelScope.launch {
        val asked = ++addFriendAsked
        val id = friendIdOf(input)
        if (id == null) {
            _addFriend.value = AddFriend.FAILED
            return@launch
        }
        val access = container.accountLocalData.captureOnline()
        if (access == null) {
            _addFriend.value = AddFriend.ERROR
            return@launch
        }
        _addFriend.value = AddFriend.WORKING
        // C2: the gateway's followUsers first, as the web player adds a friend,
        // which needs no application of the listener's own; me/library and the
        // old me/following after it (see SpotifyLibraryWrites).
        val failure = runCatching { libraryWrites(access).set("spotify:user:$id", keep = true) }.exceptionOrNull()
        // A cancellation may be the connection's, which makes another access of the same account: it is still waiting
        // for an answer, and the button stayed busy until the panel was closed. Only the model's own end is silent.
        currentCoroutineContext().ensureActive()
        if (failure != null) android.util.Log.w(TAG, "could not follow: ${describe(failure)}")
        container.accountLocalData.locked {
            val same = container.accountLocalData.capture()?.let(I07RequestProof::ownerOf) == I07RequestProof.ownerOf(access)
            if (same && failure == null) loadFriends()
            if (asked == addFriendAsked) {
                _addFriend.value = when {
                    !same -> AddFriend.IDLE
                    failure == null -> AddFriend.DONE
                    else -> addFriendFailure(failure)
                }
            }
        }
    }

    /**
     * The account id inside whatever was pasted.
     *
     * A profile link, a `spotify:user:` uri, or the username on its own — the
     * three shapes somebody's profile arrives in, from a browser, from the
     * share sheet, and from being read out.
     */
    private fun friendIdOf(input: String): String? {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return null
        val raw = when {
            trimmed.startsWith("spotify:user:") -> trimmed.removePrefix("spotify:user:")
            "open.spotify.com/user/" in trimmed ->
                trimmed.substringAfter("open.spotify.com/user/")
            // Some links carry the locale: /intl-it/user/<id>
            "spotify.com" in trimmed && "/user/" in trimmed -> trimmed.substringAfter("/user/")
            else -> trimmed
        }
        val id = raw.substringBefore('?').substringBefore('/').trim()
        // A username is url-safe text; anything else came from a link this did
        // not understand, and following it would fail with a worse message.
        return id.takeIf { it.isNotEmpty() && it.all { c -> c.isLetterOrDigit() || c in "._-" } }
    }

    private val _videoFileId = MutableStateFlow<String?>(null)

    /**
     * The music video for what is playing, when there is one.
     *
     * Looked up in the catalogue rather than waited for: the account attaches a
     * video's id to a track only for the devices it believes can show one, and
     * it does not believe that of this app however it declares itself. Asking
     * works for anybody. See `catalog.rs`.
     */
    val videoFileId: StateFlow<String?> = _videoFileId.asStateFlow()

    private val _videoMode = MutableStateFlow(false)

    /** Whether the listener has asked to watch rather than listen. */
    val videoMode: StateFlow<Boolean> = _videoMode.asStateFlow()

    private var videoLookup: kotlinx.coroutines.Job? = null

    /** Asked once per track, and forgotten the moment the track changes. */
    fun lookUpVideo(trackUri: String?) {
        videoLookup?.cancel()
        _videoFileId.value = null
        _videoMode.value = false
        if (trackUri == null || !trackUri.startsWith("spotify:track:")) return
        videoLookup = viewModelScope.launch(Dispatchers.IO) {
            val answer = runCatching {
                SpotifyNetworkPolicy.capture().dispatch { NativeBridge.trackVideo(trackUri) }
            }.getOrNull() ?: return@launch
            val fileId = runCatching {
                org.json.JSONObject(answer).optString("fileId").takeIf { it.isNotEmpty() }
            }.getOrNull()
            _videoFileId.value = fileId
        }
    }

    fun toggleVideo() {
        _videoMode.value = !_videoMode.value && _videoFileId.value != null
    }

    val recent: StateFlow<List<CatalogTrack>> =
        container.recentStore.tracks.map { tracks ->
            tracks.filter { container.activeBackend.owns(it.uri) }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /**
     * Songs found by searching and played, and artists, albums and playlists
     * opened from the results, newest first.
     */
    val searchHistory: StateFlow<List<dev.lelonio.square.data.SearchHistoryEntry>> =
        container.searchHistory.entries

    private val _credits =
        MutableStateFlow<dev.lelonio.square.backend.spotify.SpotifyCredits.Credits?>(null)

    /**
     * Who made the track on screen, once somebody asks.
     *
     * Fetched when the panel is opened rather than with the track: it is a page
     * most listeners never look at, and a request per song for it would be a
     * request per song nobody wanted.
     */
    val credits: StateFlow<dev.lelonio.square.backend.spotify.SpotifyCredits.Credits?> =
        _credits.asStateFlow()

    private val _creditsLoading = MutableStateFlow(false)
    val creditsLoading: StateFlow<Boolean> = _creditsLoading.asStateFlow()

    private var creditsFor: String? = null
    private var creditsJob: Job? = null

    /** Asked for the open track; a repeat for the same one is free. */
    fun loadCredits(trackUri: String?) {
        if (trackUri == null || !trackUri.startsWith("spotify:track:")) {
            creditsJob?.cancel()
            creditsFor = null
            _credits.value = null
            _creditsLoading.value = false
            return
        }
        if (creditsFor == trackUri && (_credits.value != null || _creditsLoading.value)) return

        creditsJob?.cancel()
        creditsFor = trackUri
        _credits.value = null
        _creditsLoading.value = true
        creditsJob = viewModelScope.launch {
            val found = dev.lelonio.square.backend.spotify.SpotifyCredits.of(trackUri)
            if (creditsFor == trackUri) {
                _credits.value = found
                _creditsLoading.value = false
            }
        }
    }

    private val _artistInfo = MutableStateFlow<dev.lelonio.square.data.ArtistInfo?>(null)

    /**
     * The artist behind the track on screen, once somebody asks.
     *
     * Assembled from two sources because neither has everything: the access
     * point serves the portrait and the biography, the Web API serves the
     * follower count and the genres. Whichever half answers first is published
     * at once, and the other fills itself in — a page that waits for both to
     * arrive before showing either is a page that shows nothing when one of
     * them is down.
     */
    val artistInfo: StateFlow<dev.lelonio.square.data.ArtistInfo?> = _artistInfo.asStateFlow()

    private val _artistLoading = MutableStateFlow(false)
    val artistLoading: StateFlow<Boolean> = _artistLoading.asStateFlow()

    private var artistFor: String? = null
    private var artistJob: Job? = null

    /** Asked for the open track's first artist; a repeat for the same one is free. */
    fun loadArtist(artistUri: String?, fallbackName: String = "") {
        if (artistUri == null || !artistUri.startsWith("spotify:artist:")) {
            artistJob?.cancel()
            artistFor = null
            _artistInfo.value = null
            _artistLoading.value = false
            return
        }
        if (artistFor == artistUri && (_artistInfo.value != null || _artistLoading.value)) return

        artistJob?.cancel()
        artistFor = artistUri
        // The page that is up stays up while the next one is fetched, so the
        // change is one crossfade instead of a blank and then an arrival. It is
        // never the *wrong* page for long: every write below is guarded on the
        // uri still being the one asked for, and the failure path publishes the
        // new artist's name rather than leaving the old artist's on screen.
        _artistLoading.value = true
        artistJob = viewModelScope.launch {
            val id = artistUri.substringAfterLast(':')

            val fromEngine = async { dev.lelonio.square.data.Catalog.artist(artistUri) }
            val fromWebApi = async {
                if (!container.webApi.isReady) null
                else runCatching { container.api.artist(id) }
                    .onFailure { android.util.Log.i(TAG, "artist $id: ${describe(it)}") }
                    .getOrNull()
            }
            // The artist's page as Spotify's own player reads it: the only
            // source of last month's listeners, and of the follower count since
            // the Web API stopped sending it (March 2026). Never waited on.
            val fromGateway = async {
                runCatching {
                    container.gateway.artistOverview(artistUri)
                        ?.let(dev.lelonio.square.data.ArtistOverview::parse)
                }.getOrNull()
            }

            val engine = fromEngine.await().getOrNull()
            if (artistFor != artistUri) return@launch
            if (engine != null) {
                _artistInfo.value = engine.copy(
                    name = engine.name.ifBlank { fallbackName },
                )
                _artistLoading.value = false
            }

            val web = fromWebApi.await()
            if (artistFor != artistUri) return@launch
            // Only what belongs to *this* artist is built on. A page still
            // showing the previous one is a starting point for the crossfade
            // and nothing else: taking its portrait or its biography would be
            // the lyrics bug with a picture attached.
            val base = _artistInfo.value?.takeIf { it.uri == artistUri }
                ?: dev.lelonio.square.data.ArtistInfo(uri = artistUri, name = fallbackName)
            _artistInfo.value = base.copy(
                name = base.name.ifBlank { web?.name.orEmpty().ifBlank { fallbackName } },
                imageUrl = base.imageUrl ?: web?.images?.firstOrNull()?.url,
                followers = web?.followers?.total ?: base.followers,
                genres = web?.genres?.takeIf { it.isNotEmpty() } ?: base.genres,
            )
            _artistLoading.value = false

            val overview = fromGateway.await()
            if (artistFor != artistUri || overview == null) return@launch
            _artistInfo.value = _artistInfo.value
                ?.takeIf { it.uri == artistUri }
                ?.let { info ->
                    info.copy(
                        name = info.name.ifBlank { overview.name },
                        imageUrl = info.imageUrl ?: overview.avatarUrl,
                        biography = info.biography.ifBlank { overview.biography },
                        monthlyListeners = overview.monthlyListeners ?: info.monthlyListeners,
                        followers = info.followers.takeIf { it > 0 } ?: overview.followers ?: 0,
                    )
                }
        }
    }

    /** Called when a search result is played, rather than when a track starts. */
    fun recordSearchPlay(track: CatalogTrack): Job? {
        val access = container.accountLocalData.capture() ?: return null
        return viewModelScope.launch { container.searchHistory.record(access, track) }
    }

    /** Called when an artist, album or playlist is opened from the results or the recent searches. */
    fun recordSearchOpen(item: SearchItem): Job? {
        val access = container.accountLocalData.capture() ?: return null
        return viewModelScope.launch { container.searchHistory.record(access, item) }
    }

    /**
     * Recent searches paired atomically with the authority session lineage (`Binding.lineage`)
     * that owns them, or null when signed out. Preserved across LOCAL -> ONLINE verification of
     * the same session and changed on every revocation or logout, even if the same account signs
     * back in before Compose recomposes.
     */
    val searchHistoryState: StateFlow<dev.lelonio.square.data.SearchHistorySnapshot> =
        container.searchHistory.state

    /**
     * Forgets [uri] for [session], the authority lineage the removal was started on. If that is no
     * longer the active session (switch, logout, or logout + re-login to the same account) nothing
     * is written and null comes back.
     */
    fun forgetSearchPlay(uri: String, session: String?): Job? {
        val access = container.accountLocalData.capture() ?: return null
        if (session == null || access.binding.lineage != session) return null
        // HistoryRemoval observes completion and restores the row if the write fails.
        return viewModelScope.async { container.searchHistory.remove(access, uri) }
    }

    /** The same for all of [uris] at once: «Clear», once its Undo has passed (F-15). */
    fun forgetSearchPlays(uris: Set<String>, session: String?): Job? {
        val access = container.accountLocalData.capture() ?: return null
        if (session == null || access.binding.lineage != session) return null
        return viewModelScope.async { container.searchHistory.remove(access, uris) }
    }

    init {
        if (container.spotifySignedIn) {
            PlaybackService.connect(app)
        }

        // localDataTransitions supplies the initial library (and downloads),
        // even for a restored offline account. Its first emission cancels any
        // speculative refresh. Only later connectivity changes need a reload.
        // Going offline, or coming back, changes what the library is made of:
        // the downloaded shelf on the way in, the account's own list on the way
        // out. Collected rather than left to the screens, because the state
        // this rebuilds is the one they all read.
        viewModelScope.launch {
            dev.lelonio.square.playback.OfflineMode.reason.drop(1).collect { reason ->
                if (!container.spotifySignedIn) return@collect forgetIfNobodyIsIn()
                if (reason != null) {
                    feedRequests.unavailable(I07FeedAvailability.OFFLINE)
                    homeShelfRequests.invalidate()
                    cancelRadio()
                    settleOpenPage()
                }
                connectionChanged()
            }
        }

        viewModelScope.launch {
            dev.lelonio.square.playback.OfflineMode.active.drop(1).collect {
                onSearchQuery(_search.value.query)
            }
        }
        viewModelScope.launch {
            combine(container.downloads.files, container.downloads.owners) { _, _ -> Unit }
                .collect {
                    searchRequests.refreshLocal()
                    val ready = _state.value as? UiState.Ready
                    if (ready != null) _state.value = ready.copy(playlists = withLocalFiles(ready.playlists))
                }
        }

        // Turning "keep Liked Songs offline" on should download them now, not
        // at the next launch. The first value is dropped because the launch
        // itself already synced; see resumeDownloads.
        viewModelScope.launch {
            container.downloadSettings.likedChoice
                .drop(1)
                .collect {
                    val access = container.accountLocalData.capture() ?: return@collect
                    try {
                        syncLikedSongs(access)
                        if (container.downloads.isCurrent(access) && container.downloads.pending().isNotEmpty()) {
                            DownloadService.start(getApplication())
                        }
                    } catch (_: kotlinx.coroutines.CancellationException) {
                        // A revoked access cancels that change, not the next account's observer.
                        currentCoroutineContext().ensureActive()
                    } catch (_: Exception) {
                        // Remove all can have committed the preference but run out of space for the index.
                        android.util.Log.w(TAG, "Liked Songs sync deferred")
                    }
                }
        }
    }

    private val _loginWaiting = MutableStateFlow(false)
    val loginWaiting = _loginWaiting.asStateFlow()
    private var loginJob: Job? = null

    fun cancelLogIn() {
        if (!_loginWaiting.value) return
        accountGeneration++
        loginJob?.cancel()
        loginJob = null
        _loginWaiting.value = false
        _state.value = UiState.Failed(string(R.string.wf_i10_login_cancelled))
    }
    private var accountCleanup: Job? = null
    private var accountGeneration = 0L

    // A browser opened for the watch owns neither the player nor the library's login job.
    private val _renewingSpotify = MutableStateFlow(false)
    internal val renewingSpotify = _renewingSpotify.asStateFlow()
    internal val needsSpotifyRenewal = combine(container.tokenStore.availability, container.accountLocalData.access) {
        available, account -> !available && account != null
    }.distinctUntilChanged()
    private var renewalJob: Job? = null
    private var renewalNotice: Job? = null
    private val _retrySpotifyRenewal = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    internal val retrySpotifyRenewal = _retrySpotifyRenewal.asSharedFlow()
    internal class OtherAccount(val binding: dev.lelonio.square.auth.LocalSpotifyAuthority.Binding, val generation: Long)
    private val _otherAccount = MutableStateFlow<OtherAccount?>(null)
    internal val otherAccount = _otherAccount.asStateFlow()

    internal fun cancelRenewal() {
        renewalNotice?.cancel()
        renewalNotice = null
        renewalJob?.cancel()
        renewalJob = null
        _renewingSpotify.value = false
        _otherAccount.value = null
    }

    /**
     * A credential rewrite can leave a gap before the service confirms the account again.
     * Its name is enough to address a notice, never to accept the old grant. A retry opens
     * a new browser from the current activity and is tied to the newly confirmed binding.
     */
    private fun offerRenewalRetry(canonical: String) {
        renewalNotice?.cancel()
        renewalNotice = viewModelScope.launch {
            val accounts = container.accountLocalData
            val binding = accounts.access.first { it != null }?.binding ?: return@launch
            if (binding.canonical != canonical) return@launch
            val tokens = container.tokenStore
            val generation = tokens.generation
            val notice = currentCoroutineContext()[Job]
            fun current() = accounts.capture()?.binding == binding && tokens.generation == generation && !tokens.isLoggedIn
            AppNotices.awaitReturn()
            if (!current()) return@launch
            AppNotices.say(container, string(R.string.spotify_renewal_stale), FluidNotificationTone.Warning) {
                if (renewalNotice === notice && current()) _retrySpotifyRenewal.tryEmit(Unit)
            }
        }
    }

    /** The rejected grant is gone. Changing accounts still starts with the usual explicit sign-out. */
    internal fun confirmSignOut(asked: OtherAccount) {
        if (!_otherAccount.compareAndSet(asked, null)) return
        if (container.accountLocalData.capture()?.binding == asked.binding &&
            container.tokenStore.generation == asked.generation) logOut()
    }

    internal fun signInAgain(
        openBrowser: SpotifyLoginOpener,
        identify: suspend (String, SpotifyNetworkPolicy.Permit) -> String = { token, permit ->
            SpotifyOAuth.candidateAccountId(token, permit)
        },
        authorize: suspend (SpotifyNetworkPolicy.Permit) -> SpotifyOAuth.Tokens = { permit ->
            // The browser may already have approved a different account. Always show consent here.
            SpotifyOAuth.authorize(getApplication(), openBrowser, networkPermit = permit, showDialog = true)
        },
    ) {
        val tokens = container.tokenStore
        val binding = container.accountLocalData.capture()?.binding ?: return
        if (tokens.isLoggedIn || _renewingSpotify.value || _otherAccount.value != null || _loginWaiting.value) return
        if (webApiJob?.isActive == true) return say(R.string.spotify_login_port_busy, FluidNotificationTone.Info)
        if (presence.value == NetworkPresence.NONE || SpotifyNetworkPolicy.manual.value) {
            return say(R.string.senza_rete_accesso, FluidNotificationTone.Info)
        }
        renewalNotice?.cancel()
        renewalNotice = null
        val generation = tokens.generation
        _renewingSpotify.value = true
        renewalJob = viewModelScope.launch {
            try {
                when (tokens.renewForPlayback(binding, generation, SpotifyNetworkPolicy.capture(), identify, authorize = authorize)) {
                    TokenStore.Renewal.SAVED -> {
                        container.wearBridge.refreshWatchAccount()
                        AppNotices.sayOnReturn(container, string(R.string.onboarding_login_done), FluidNotificationTone.Success)
                    }
                    TokenStore.Renewal.DIFFERENT_ACCOUNT -> _otherAccount.value = OtherAccount(binding, generation)
                    TokenStore.Renewal.STALE -> offerRenewalRetry(binding.canonical)
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                currentCoroutineContext().ensureActive()
                if (container.accountLocalData.capture()?.binding != binding) {
                    offerRenewalRetry(binding.canonical)
                    return@launch
                }
                val message = when (error) {
                    is SpotifyOAuth.AuthorizationDenied -> R.string.wf_i10_login_denied
                    is SpotifyOAuth.BrowserDismissed -> R.string.wf_i10_login_cancelled
                    is java.net.SocketTimeoutException -> R.string.wf_i10_login_timeout
                    is java.net.BindException -> R.string.spotify_login_port_busy
                    is android.content.ActivityNotFoundException -> R.string.spotify_login_no_browser
                    is SpotifyNetworkPolicy.Offline -> R.string.senza_rete_accesso
                    else -> if (network.value) R.string.wf_i10_login_failed else R.string.senza_rete_accesso
                }
                AppNotices.sayOnReturn(container, string(message), FluidNotificationTone.Warning)
            } finally {
                if (currentCoroutineContext()[Job]?.isCancelled != true) _renewingSpotify.value = false
            }
        }
    }

    fun logIn(openBrowser: dev.lelonio.square.auth.SpotifyLoginOpener): Job {
        cancelRenewal()
        cancelWebApiAuthorization()
        invalidateWebPersonalData()
        container.webApi.disconnect()
        _webApi.value = _webApi.value.copy(connecting = false, connected = false, error = null)
        _loginWaiting.value = true
        invalidateDiscoveryRequests()
        val previousContextAccess = container.accountLocalData.capture()
        container.accountLocalData.revoke()
        forgetKeptPages()
        val replacingAccount = PlaybackService.disconnectAccount()
        searchRequests.invalidate()
        playlistRequests.invalidate()
        inFlight?.cancel()
        loginJob?.cancel()
        val attempt = ++accountGeneration
        return viewModelScope.launch {
            try {
                accountCleanup?.join()
                replacingAccount.await()
                PlaybackService.awaitAccountTeardown()
                if (attempt != accountGeneration) return@launch
                container.accountLocalData.revoke()
                container.downloadQueue.stop()
                container.listeningHistory.disconnect()
                contextCache.clear()
                container.contextCache.clear()
                previousContextAccess?.let { playlistContextCaches.disk(it).clear() }
                container.preferences.clearLastProfile()
                keptLikes.clear()
                container.recentStore.clear()
                dev.lelonio.square.data.PlaybackStore(getApplication()).clear()
                container.recentContexts.clear()
                container.pinnedPlaylists.clear()
                container.playlistOrder.clear()
                _state.value = UiState.Loading
                val expected = container.tokenStore.generation
                val answer = SpotifyOAuth.authorize(getApplication(), openBrowser)
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                if (attempt != accountGeneration ||
                    !container.tokenStore.saveIfCurrent(expected, answer)) return@launch
                _loginWaiting.value = false
                PlaybackService.authenticatedAccount()
                PlaybackService.connect(getApplication())
                refresh()
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Exception) {
                if (attempt == accountGeneration) {
                    android.util.Log.e(TAG, "login failed: ${chain(error)}", error)
                    _state.value = UiState.Failed(string(when (error) {
                        is SpotifyOAuth.AuthorizationDenied -> R.string.wf_i10_login_denied
                        is SpotifyOAuth.BrowserDismissed -> R.string.wf_i10_login_cancelled
                        is java.net.SocketTimeoutException -> R.string.wf_i10_login_timeout
                        is java.net.BindException -> R.string.spotify_login_port_busy
                        is android.content.ActivityNotFoundException -> R.string.spotify_login_no_browser
                        else -> if (network.value) R.string.wf_i10_login_failed else R.string.senza_rete_accesso
                    }))
                }
            } finally {
                if (attempt == accountGeneration) _loginWaiting.value = false
            }
        }.also { loginJob = it }
    }

    fun logOut() {
        cancelRenewal()
        _loginWaiting.value = false
        invalidateWebPersonalData()
        invalidateDiscoveryRequests()
        val previousContextAccess = container.accountLocalData.capture()
        container.accountLocalData.revoke()
        forgetKeptPages()
        container.downloadQueue.stop()
        accountGeneration++
        searchRequests.invalidate()
        playlistRequests.invalidate()
        loginJob?.cancel()
        cancelWebApiAuthorization()
        listOf(inFlight, feedJob, searchJob, devicesJob, playlistJob,
            creditsJob, artistJob, videoLookup, likedBatch).forEach { it?.cancel() }
        val teardown = PlaybackService.disconnectAccount()
        container.listeningHistory.disconnect()
        container.tokenStore.clear()
        container.webApi.disconnect()
        _webApi.value = WebApiState(clientId = container.webApi.clientId.value.orEmpty())
        // The engine's own credential too, or the next launch would log itself
        // back in with it and signing out would mean nothing.
        dev.lelonio.square.auth.EngineCredentials.clear(getApplication())
        container.recentStore.clear()
        // The service does it as well when it is taken down; with the app at rest there is no service, and the
        // next account was given back this one's queue.
        dev.lelonio.square.data.PlaybackStore(getApplication()).clear()
        container.playlistOrder.clear()
        container.preferences.clearLastProfile()
        keptLikes.clear()
        // Somebody else's library must not be sitting in the cache when the
        // next account signs in.
        contextCache.clear()
        // Nor their year: the Wrapped is kept in memory for the account that asked.
        dev.lelonio.square.data.wrapped.SpotifyWrapped.forget()
        val previousCleanup = accountCleanup
        accountCleanup = viewModelScope.launch {
            withContext(kotlinx.coroutines.NonCancellable) {
                previousCleanup?.join()
                teardown.await()
                container.contextCache.clear()
                previousContextAccess?.let { playlistContextCaches.disk(it).clear() }
            }
        }
        // The watch signs out with the phone (its own credential, its playback), and what the
        // watch's Home kept of this account goes too.
        container.recentContexts.clear()
        container.pinnedPlaylists.clear()
        container.wearBridge.signedOut()
        revokePlaylistEntries()
        _feed.value = FeedState()
        _search.value = SearchState()
        transferWarningFor = null
        _devices.value = DevicesState()
        _homeShelves.value = emptyList()
        _inPlaylists.value = emptySet()
        keptAlbums.clear()
        keptArtists.clear()
        likedCopyTrustedUntil = 0L
        likedPending.clear()
        creditsFor = null
        artistFor = null
        _artistInfo.value = null
        _videoFileId.value = null
        _state.value = UiState.LoggedOut
    }

    /** Starts over on the newly chosen source; see the note in `init`. */
    private fun reload() {
        invalidateDiscoveryRequests()
        freshness.forget()
        searchRequests.invalidate()
        playlistRequests.invalidate()
        playlistJob?.cancel()
        inFlight?.cancel()
        feedJob?.cancel()
        searchJob?.cancel()
        contextCache.clear()
        revokePlaylistEntries()
        _feed.value = FeedState()
        _search.value = SearchState()
        _state.value = UiState.Loading
        if (container.spotifySignedIn) {
            PlaybackService.connect(getApplication())
        }
        refresh()
        // The home page's own sections, which nothing else asks for again: the
        // screen is already composed, so its one-shot load will not run a
        // second time.
        loadFeed()
    }

    /** Asked for by hand, or because the library has changed: what was read before does not count. */
    fun refresh(): Job {
        inFlight?.takeIf { it.isActive }?.let { return it }
        return launchRefresh().also { inFlight = it }
    }

    /** «Try again» on a page. With no session there is nothing to read from: the engine is asked for one first. */
    fun retryPages() {
        if (container.spotifySignedIn && !SpotifyNetworkPolicy.manual.value && container.accountLocalData.captureOnline() == null) {
            viewModelScope.launch(Dispatchers.IO) {
                runCatching { SpotifyNetworkPolicy.capture().dispatch { NativeBridge.reconnect(force = true) } }
                    .onFailure { android.util.Log.w(TAG, "session not asked for: ${describe(it)}") }
            }
        }
        loadFeed(force = true)
        refresh()
    }

    /** Spotify can be asked now: a session, and neither the listener nor the connection against it. */
    private val canAsk: Boolean get() = canWrite && !dev.lelonio.square.playback.OfflineMode.active.value

    /**
     * What to say of anything that has to reach Spotify, when it cannot: adding, renaming, following, downloading. Null
     * when it can. One answer, wherever it is asked for, and the true one: no network is not the only reason.
     */
    @StringRes internal fun withoutNetwork(): Int? = when {
        canWrite -> null
        SpotifyNetworkPolicy.manual.value -> R.string.offline_banner_manual
        network.value -> R.string.cannot_connect
        else -> R.string.senza_rete_azione
    }

    /** Whether [withoutNetwork] has nothing to say, for a button that is on the screen while that changes. */
    internal val reachesSpotify: StateFlow<Boolean> =
        combine(SpotifyNetworkPolicy.manual, presence, container.accountLocalData.access) { _, _, _ -> withoutNetwork() == null }
            .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    /**
     * A change, or a download, needs a session and nothing else: a slow network is still one. With no network at all
     * there is none, whatever the engine believes.
     */
    private val canWrite: Boolean get() = !SpotifyNetworkPolicy.manual.value &&
        presence.value != NetworkPresence.NONE && container.accountLocalData.captureOnline() != null

    /**
     * The session went, or came back. The pages stay on screen either way (B-02): without it they are what was read
     * last, and with it they are read again, once, and only if the hole was long enough for that to be worth it.
     */
    private fun connectionChanged() {
        val reading = libraryReading
        askingAgain?.cancel()
        owed = null
        // Another try of a new connection: how often the one of before had failed is no matter.
        timesFailed = 0
        if (canAsk) {
            if (inFlight?.isActive == true && reading != null && container.accountLocalData.isOnlineCurrent(reading)) return
            feedRequests.available()
            if (freshness.back()) {
                playlistEntries.invalidateAll()
                playlistSelection.awaitAvailability()
            }
        } else freshness.away()
        inFlight?.cancel()
        inFlight = launchRefresh(returning = true)
    }

    /**
     * @param returning only what has not been read yet, or is too old by now, is asked for.
     * @param quiet nobody asked for it: what the page says stays until there is an answer.
     */
    private fun launchRefresh(returning: Boolean = false, quiet: Boolean = false): Job {
        val access = container.accountLocalData.capture()
        val attempt = accountGeneration
        val editVersion = playlistEdits.readVersion()
        return viewModelScope.launch {
            if (attempt != accountGeneration) return@launch
            if (access == null) {
                _state.value = when {
                    !container.spotifySignedIn -> UiState.LoggedOut
                    // SESSION_CONNECTED will publish an independent online capability
                    dev.lelonio.square.playback.OfflineMode.reason.value == null -> UiState.Connecting
                    else -> nothingYet()
                }
                return@launch
            }
            if (!canAsk || !container.accountLocalData.isOnlineCurrent(access)) {
                freshness.away()
                if (showLastPages(access)) return@launch
                val offline = offlineLibrary(access)
                currentCoroutineContext().ensureActive()
                if (offline == null) {
                    // A restored local account often precedes the new online
                    // capability by one handshake. That capability supersedes
                    // this job. A real failure must still expose Retry.
                    waitForProfileConnection(
                        signedIn = container.spotifySignedIn,
                        manual = SpotifyNetworkPolicy.manual.value,
                        offline = engineIsOffline(),
                    ) { _state.value = UiState.Connecting }
                }
                currentCoroutineContext().ensureActive()
                container.downloads.read(access) {
                    if (offline == null) _state.value = nothingYet()
                    else playlistEdits.publishLibraryRead(offline, editVersion)
                }
                return@launch // no engine wait, username lookup, provider call or consent
            }
            if (returning && freshness.has(PagesFreshness.Part.LIBRARY) && (_state.value as? UiState.Ready)?.offline == false) {
                container.downloads.read(access) { markStale(false) }
                recoverPlaylistIfAvailable()
                readWhatIsMissing()
                return@launch
            }
            libraryReading = access
            freshness.reading(PagesFreshness.Part.LIBRARY)
            try {
                // Recovery of the open page does not depend on an unrelated library read succeeding.
                recoverPlaylistIfAvailable()
                // What is on screen, or was the last time, stays there while the new one is read.
                // Old until the answer is here: a reading that hangs says so by itself, after a while (PagesLine.SILENT).
                if (!showLastPages(access) && _state.value !is UiState.Ready && !quiet) _state.value = UiState.Loading
                val read = playlists()
                // A cover asked for on its own (the rootlist only has those chosen by hand) stays until the new one is
                // here: every start took them all off the screen, and off the phone.
                val covers = (_state.value as? UiState.Ready)?.takeIf { !it.offline }?.playlists.orEmpty().associate { it.uri to it.artworkUrl }
                val ready = cachedProfile(access, read.map { it.copy(artworkUrl = it.artworkUrl ?: covers[it.uri]) }, offline = false)
                currentCoroutineContext().ensureActive()
                container.accountLocalData.requireOnline(access)
                container.downloads.read(access) {
                    playlistEdits.publishLibraryRead(ready, editVersion)
                }
                freshness.arrived(PagesFreshness.Part.LIBRARY)
                libraryReading = null
                timesFailed = 0
                loadProfile()
                verifyKeptKey()
                coversToAsk = read.filter { it.artworkUrl == null }.map { it.uri }.toSet()
                loadMissingCovers()
                loadHomeShelves()
                loadFeed()
                recoverPlaylistIfAvailable()
                retrySearchIfNeeded()
                loadFriends()
                loadFollowedArtists()
                loadSavedAlbums()
            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (failure: Exception) {
                currentCoroutineContext().ensureActive()
                askAgain(access)
                if (showLastPages(access)) return@launch
                val offline = offlineLibrary(access)
                currentCoroutineContext().ensureActive()
                container.downloads.read(access) {
                    if (offline == null) _state.value = UiState.Failed(describe(failure))
                    else playlistEdits.publishLibraryRead(offline, editVersion)
                }
            } finally {
                if (libraryReading === access) libraryReading = null
            }
        }
    }

    private var askingAgain: Job? = null
    private var timesFailed = 0

    /**
     * The session is alive and a reading failed: no change of the network will come to ask for it again. A little
     * later each time, for as long as it goes on. Main thread.
     */
    private fun askAgain(access: dev.lelonio.square.data.AccountLocalDataCoordinator.Access) {
        owed = access
        if (seen) askAgainIn(minOf(ASK_AGAIN_MS shl minOf(timesFailed++, 4), ASK_AGAIN_MOST_MS), access)
    }

    /** What has failed and is still to be asked for again. */
    private var owed: dev.lelonio.square.data.AccountLocalDataCoordinator.Access? = null
    private var seen = true

    /** The app came in front, or went behind. Nobody is looking then: what failed waits, and is asked for on the way back. */
    fun appSeen(now: Boolean) {
        if (seen == now) return
        seen = now
        askingAgain?.cancel()
        timesFailed = 0
        if (now) owed?.let { askAgainIn(0, it) }
    }

    private fun askAgainIn(wait: Long, access: dev.lelonio.square.data.AccountLocalDataCoordinator.Access) {
        askingAgain?.cancel()
        askingAgain = viewModelScope.launch {
            delay(wait)
            owed = null
            if (!canAsk || !container.accountLocalData.isOnlineCurrent(access)) return@launch
            recoverPlaylistIfAvailable()
            val state = _state.value
            if ((state as? UiState.Ready)?.let { !it.stale && !it.offline } == true || inFlight?.isActive == true) return@launch
            inFlight = launchRefresh(quiet = true)
        }
    }

    /** The parts a short hole cut in half, and only those. */
    private fun readWhatIsMissing() {
        loadMissingCovers()
        val sections = _feed.value.sections
        if (sections.isEmpty() || sections.values.any { it == dev.lelonio.square.ui.requests.I07FeedStatus.NOT_REQUESTED }) loadFeed()
        if (!freshness.has(PagesFreshness.Part.SHELVES)) loadHomeShelves()
        if (!freshness.has(PagesFreshness.Part.ARTISTS)) loadFollowedArtists()
        if (!freshness.has(PagesFreshness.Part.ALBUMS)) loadSavedAlbums()
        retrySearchIfNeeded()
    }

    /** No library, none kept from before and nothing downloaded: said once, with what can be done about it. */
    private fun nothingYet(): UiState.Failed = when {
        SpotifyNetworkPolicy.manual.value -> UiState.Failed(string(R.string.offline_banner_manual), leaveOffline = true)
        !network.value -> UiState.Failed(string(R.string.senza_rete_prima_volta))
        else -> UiState.Failed(string(R.string.cannot_connect))
    }

    private fun markStale(stale: Boolean) {
        val ready = _state.value as? UiState.Ready ?: return
        if (!ready.offline && ready.stale != stale) _state.value = ready.copy(stale = stale)
    }

    /**
     * The account's own pages, as they were the last time they were read: the ones on screen, or the ones kept on the
     * phone. False when there are none, and then the downloads are all there is.
     */
    private suspend fun showLastPages(access: dev.lelonio.square.data.AccountLocalDataCoordinator.Access): Boolean {
        fun shown() = (_state.value as? UiState.Ready)?.offline == false
        if (!shown()) {
            val kept = container.keptPages.read(access.namespace) ?: return false
            container.downloads.ready()
            currentCoroutineContext().ensureActive()
            container.downloads.read(access) { if (!shown()) restorePages(access, kept) }
        }
        container.downloads.read(access) { markStale(true) }
        return true
    }

    private fun restorePages(access: dev.lelonio.square.data.AccountLocalDataCoordinator.Access, kept: dev.lelonio.square.data.KeptPages) {
        val id = access.account.id
        fun rows(rows: List<dev.lelonio.square.data.KeptPages.Row>) = rows.map { it.toPlaylist(id) }
        fun items(rows: List<dev.lelonio.square.data.KeptPages.Row>) = rows.map { it.toItem(id) }
        kept.albums?.let { keptAlbums.restore(rows(it)) }
        kept.artists?.let { keptArtists.restore(items(it)) }
        if (_homeShelves.value.isEmpty()) _homeShelves.value = kept.shelves.map { HomeShelf(it.title, rows(it.items)) }
        feedRequests.restore(I07RequestProof.ownerOf(access), dev.lelonio.square.ui.requests.I07FeedSnapshot(
            newReleases = items(kept.feed.releases), topArtists = items(kept.feed.artists), topTracks = kept.feed.tracks,
            allTimeTracks = kept.feed.allTime, fromYourArtists = items(kept.feed.fromArtists), jumpBackIn = items(kept.feed.back)))
        lastKept = kept
        coversToAsk = coversToAsk + kept.playlists.filter { it.art == null }.map { it.toPlaylist(id).uri }
        _state.value = cachedProfile(access, withLocalFiles(rows(kept.playlists).map {
            // The app's own name for it, in the language the app speaks now.
            if (it.uri.endsWith(":collection")) it.copy(name = string(R.string.liked_songs)) else it
        }), offline = false).copy(stale = true)
    }

    /** What is on screen now, to be kept; null when it is not the account's own library, or not this account's. */
    private fun pagesToKeep(): Pair<dev.lelonio.square.data.AccountLocalDataCoordinator.Access, dev.lelonio.square.data.KeptPages>? =
        container.accountLocalData.locked {
            val access = container.accountLocalData.capture() ?: return@locked null
            if (!pagesOf.holds(access)) return@locked null
            val ready = (_state.value as? UiState.Ready)?.takeIf { !it.offline } ?: return@locked null
            val id = access.account.id
            fun rows(rows: List<CatalogPlaylist>) = rows.filter { it.uri.startsWith("spotify:") }
                .map { dev.lelonio.square.data.KeptPages.row(it, id) }
            fun items(rows: List<SearchItem>) = rows.map { dev.lelonio.square.data.KeptPages.row(it, id) }
            val feed = _feed.value
            access to dev.lelonio.square.data.KeptPages(
                version = dev.lelonio.square.data.KeptPages.VERSION,
                account = access.namespace,
                playlists = rows(ready.playlists),
                albums = keptAlbums.items.value?.let(::rows),
                artists = keptArtists.items.value?.let(::items),
                shelves = _homeShelves.value.map { dev.lelonio.square.data.KeptPages.Shelf(it.title, rows(it.items)) },
                feed = dev.lelonio.square.data.KeptPages.Feed(
                    releases = items(feed.newReleases), artists = items(feed.topArtists), tracks = feed.topTracks,
                    allTime = feed.allTimeTracks, fromArtists = items(feed.fromYourArtists), back = items(feed.jumpBackIn)),
            )
        }

    /**
     * A moment after the last change, so a page that fills in a row at a time is not written a row at a time; and
     * all the same every few seconds while it goes on: the covers can take ten, and the app may be closed before.
     */
    private fun keepPages() = viewModelScope.launch {
        var since: Long? = null
        combine(_state, keptAlbums.items, keptArtists.items, _feed, _homeShelves) { _, _, _, _, _ -> Unit }.collectLatest {
            val now = android.os.SystemClock.elapsedRealtime()
            val first = since ?: now.also { since = it }
            delay((first + KEEP_PAGES_WITHIN_MS - now).coerceIn(0, KEEP_PAGES_AFTER_MS))
            withContext(kotlinx.coroutines.NonCancellable) {
                since = null
                val (access, pages) = pagesToKeep() ?: return@withContext
                if (pages != lastKept && container.keptPages.write(container.accountLocalData, access, pages)) lastKept = pages
            }
        }
    }

    /** Out without «Log out», as when Spotify itself puts the account out. */
    private fun forgetIfNobodyIsIn() { if (!container.spotifySignedIn) forgetKeptPages() }

    /** Signed out: the next one in, or nobody, finds nothing of this account's pages. */
    private fun forgetKeptPages() {
        lastKept = null
        freshness.forget()
        container.keptPages.forget()
        container.getSharedPreferences("account_profiles_v1", android.content.Context.MODE_PRIVATE).edit().clear().apply()
        // The covers too: which ones there are says whose library it was. The downloads keep their own.
        container.appScope.launch(Dispatchers.IO) {
            runCatching {
                playlistContextCaches.forget()
                val covers = coil.Coil.imageLoader(container)
                covers.memoryCache?.clear()
                covers.diskCache?.clear()
            }.onFailure { android.util.Log.w(TAG, "covers not cleared: ${describe(it)}") }
        }
    }

    /**
     * The library as the download index knows it, for when Spotify cannot be
     * asked.
     *
     * Built from the labels stored beside every download — name, cover, kind —
     * rather than from [ContextCacheStore], which expires after a week and
     * holds only the last forty things opened. A download is meant to outlive
     * both, and a phone in a tunnel should find its playlists exactly where it
     * left them.
     *
     * Null when there is nothing downloaded, which is the one case where an
     * error really is the honest answer.
     */
    private suspend fun offlineLibrary(access: dev.lelonio.square.data.AccountLocalDataCoordinator.Access): UiState.Ready? {
        container.downloads.ready()
        return container.downloads.read(access) {
        val owners = container.downloads.owners.value
        val labelled = owners.keys.filter { it != DownloadStore.SINGLES }.mapNotNull { uri ->
            container.downloads.labelOf(uri)?.let {
                CatalogPlaylist(uri = uri, name = it.name, artworkUrl = it.artworkUrl)
            }
        }
        val singles = owners[DownloadStore.SINGLES].orEmpty()
        val shelf = singles.takeIf { it.isNotEmpty() }?.let {
            CatalogPlaylist(
                uri = DownloadStore.SINGLES,
                name = string(R.string.downloaded_tracks),
                artworkUrl = dev.lelonio.square.ui.components.DOWNLOADS_COVER,
            )
        }
        val everything = withLocalFiles(listOfNotNull(shelf) + labelled)
        if (everything.isEmpty()) return@read null

        android.util.Log.i(TAG, "offline library: ${everything.size} downloaded")
        cachedProfile(access, everything, offline = true)
        }
    }

    private fun cachedProfile(
        access: dev.lelonio.square.data.AccountLocalDataCoordinator.Access,
        playlists: List<CatalogPlaylist>,
        offline: Boolean,
    ): UiState.Ready {
        val profile = container.getSharedPreferences("account_profiles_v1", android.content.Context.MODE_PRIVATE)
        // The unscoped legacy display profile is retained, but is not evidence of this account.
        return UiState.Ready(
            displayName = profileName(profile.getString("name:${access.namespace}", null), access.account.id),
            playlists = playlists,
            avatarUrl = profile.getString("avatar:${access.namespace}", null),
            offline = offline,
        )
    }

    /**
     * The account's library, as the active backend assembles it.
     *
     * This used to build the Spotify list itself, which is why it went on
     * showing the old one: the backend is where the access point, the Web API
     * fallback and Liked Songs are put together, and a second copy here simply
     * missed everything added there.
     */
    private suspend fun playlists(): List<CatalogPlaylist> =
        withLocalFiles(inTurn(LIBRARY) { container.activeBackend.playlists() }.map { it.copy(name = it.name.ifBlank { string(R.string.unnamed) }) })

    /**
     * The phone's own music, at the head of whichever library is on screen.
     *
     * Not a third service to switch to: a file on this phone is there whether
     * the listener is on Spotify or on YouTube Music, exactly as it is in
     * Spotify's own client, so it belongs in both libraries rather than behind
     * a setting that swaps one for the other.
     *
     * Shown whether or not the permission has been given, once it is switched
     * on at all: hiding it until then would leave the listener nowhere to say
     * yes, because the shelf is where the asking happens.
     *
     * Off by default — see PreferencesStore.showLocalFiles.
     */
    private fun withLocalFiles(playlists: List<CatalogPlaylist>): List<CatalogPlaylist> {
        val archived = container.downloads.owners.value.keys
            .filter { it.startsWith("downloads:legacy:") }
            .mapNotNull { uri -> container.downloads.labelOf(uri)?.let {
                CatalogPlaylist(uri = uri, name = it.name, artworkUrl = it.artworkUrl)
            } }
        val localShelf = if (container.preferences.showLocalFiles.value) {
            CatalogPlaylist(
                uri = LocalLibrary.CONTEXT_URI,
                name = string(R.string.local_files),
                artworkUrl = LocalLibrary.COVER,
            )
        } else null
        return dev.lelonio.square.ui.library.projectLibraryCollections(playlists, archived, localShelf)
    }

    /** Whether the phone's own music has a shelf; off until asked for. */
    val showLocalFiles: StateFlow<Boolean> get() = container.preferences.showLocalFiles

    /**
     * Turns that shelf on or off, and puts the library right at once.
     *
     * Rebuilt from what is already on screen rather than refetched: the shelf is
     * made here, not by the service, so nothing has to be asked for it again.
     */
    fun setShowLocalFiles(value: Boolean) {
        container.preferences.setShowLocalFiles(value)
        val ready = _state.value as? UiState.Ready ?: return
        _state.value = ready.copy(playlists = withLocalFiles(ready.playlists))
    }

    /** Covers already looked up, so a second visit to the home page is free. */
    private val coverCache = mutableMapOf<String, String>()

    /**
     * Fills in the covers the rootlist did not carry.
     *
     * Spotify's own playlists — the editorial ones, the daily mixes — keep their
     * art on the playlist rather than in the account's index of it, so those
     * tiles came out blank while the user's own were fine. One lookup each,
     * after the page is already on screen, and a failure just leaves the
     * generated tile in place.
     */
    private fun loadMissingCovers() {
        coversJob?.cancel()
        coversJob = viewModelScope.launch {
            for (uri in coversToAsk) {
                // The network is gone: those left are asked for when it is back (readWhatIsMissing).
                if (coverCache[uri] == null && container.accountLocalData.captureOnline() == null) return@launch
                val cover = coverCache[uri] ?: Catalog.playlistCover(uri)
                if (cover.isNullOrEmpty()) {
                    // Nothing came because there is none, and not because nobody could be asked: not asked for again.
                    if (container.accountLocalData.captureOnline() != null) coversToAsk = coversToAsk - uri
                    continue
                }
                coverCache[uri] = cover
                coversToAsk = coversToAsk - uri

                // Re-read each time: the list can have been replaced by a refresh
                // while these were being fetched, one at a time.
                val current = _state.value as? UiState.Ready ?: return@launch
                _state.value = current.copy(playlists = current.playlists.map { if (it.uri == uri) it.copy(artworkUrl = cover) else it })
            }
        }
    }

    private var coversJob: Job? = null

    /** The playlists whose cover the last reading did not bring: what they show meanwhile is the one of before. */
    private var coversToAsk: Set<String> = emptySet()

    private var keptKeyJob: Job? = null
    /** Asked and refused since the app started. */
    private var keptKeyRefused = false

    /**
     * The personal key of 2.0: whose it is, asked of Spotify as soon as there is a network, and it goes on working by
     * itself. When it is another account's, or Spotify will not say, it is not used and that is said once, with the
     * way to connect it again. A network that fails says nothing of the key: it is asked with the next reading.
     */
    private fun verifyKeptKey() {
        if (keptKeyRefused || keptKeyJob?.isActive == true ||
            container.webApi.identityProblem != dev.lelonio.square.auth.WebApiAccount.IdentityProblem.VERIFY_AGAIN) return
        keptKeyJob = viewModelScope.launch {
            val ours = try {
                container.webApi.verifyKept(SpotifyNetworkPolicy.capture()) ?: return@launch
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: SpotifyOAuth.IdentityRefused) {
                keptKeyRefused = true
                if (container.webApi.firstRefusal()) _webApi.value = _webApi.value.copy(expired = true)
                return@launch
            } catch (failure: Exception) {
                android.util.Log.w(TAG, "personal key not verified: ${failure.javaClass.simpleName}")
                return@launch
            }
            _webApi.value = _webApi.value.copy(connected = container.webApi.isReady, expired = !ours,
                incomplete = ours && !grantIsComplete(), error = webApiIdentityMessage())
            if (!ours) return@launch
            _search.value = _search.value.copy(needsSetup = false)
            webApiKeyChanged()
            loadFeed(force = true)
            loadProfile()
        }
    }

    private fun loadProfile(): Job? {
        val access = container.accountLocalData.captureOnline() ?: return null
        val proof = dev.lelonio.square.auth.I10WebReadProof.capture(container.accountLocalData, container.webApi.tokens) ?: return null
        return viewModelScope.launch {
        if (!container.webApi.isReady) return@launch
        runCatching { proof.ensureCurrent(); container.api.me() }
            .onSuccess { profile ->
                container.accountLocalData.requireOnline(access)
                proof.ensureCurrent()
                if (profile.id != access.account.id) {
                    rejectWebApiIdentity()
                    return@onSuccess
                }
                proof.publish { container.downloads.read(access) {
                // The largest image and not the smallest.
                //
                // Spotify returns `images` biggest first, so `last` was the
                // 64-pixel one — drawn into a 46dp circle, which on a tablet is
                // half as many pixels again as it has. Every other reader of
                // this field in the app takes `first`.
                val avatar = profile.images.firstOrNull()?.url
                val name = profileName(profile.displayName, access.account.id).takeIf(String::isNotEmpty)
                // Kept for the launches that come up without a session: the
                // account is the same account, and blanking the header every
                // time the handshake is slow is what made the name and the
                // picture look like they went missing at random.
                container.preferences.setLastProfile(
                    name ?: (_state.value as? UiState.Ready)?.displayName.orEmpty(),
                    avatar,
                )
                val ready = _state.value as? UiState.Ready ?: return@read
                _state.value = ready.copy(
                    displayName = name ?: ready.displayName,
                    avatarUrl = avatar,
                )
                check(container.getSharedPreferences("account_profiles_v1", android.content.Context.MODE_PRIVATE).edit()
                    .putString("name:${access.namespace}", name ?: ready.displayName)
                    .putString("avatar:${access.namespace}", avatar).commit())
                }
            } }
            .onFailure {
                if (it is kotlinx.coroutines.CancellationException) throw it
                android.util.Log.w(TAG, "profile unavailable: ${describe(it)}")
            }
    }
    }

    /** Playlists in the order this device last opened them; see [PlaylistOrderStore]. */
    val playlistOrder: StateFlow<List<String>> get() = container.playlistOrder.order

    /** Pinned playlists, in the order they were pinned. */
    val pinnedPlaylists: StateFlow<List<String>> get() = container.pinnedPlaylists.pinned

    fun togglePinned(uri: String) = container.pinnedPlaylists.toggle(uri)

    /**
     * How a playlist, an album or an artist stands with this account, for the menu a long press raises on
     * it anywhere (F-7): a tile in Home or a result of Cerca carries its address and little else.
     */
    internal fun collectionStanding(uri: String): dev.lelonio.square.ui.components.CollectionStanding {
        val why = withoutNetwork()
        val ready = _state.value as? UiState.Ready
        return dev.lelonio.square.ui.components.collectionStandingOf(
            uri = uri,
            accountId = container.accountLocalData.capture()?.account?.id.orEmpty(),
            playlists = ready?.playlists,
            whole = ready?.offline != true,
            album = keptAlbums.holds(uri),
            artist = keptArtists.holds(uri),
            pinned = container.pinnedPlaylists.isPinned(uri),
            writable = why == null && canEditPlaylists,
            waiting = why.takeIf { canEditPlaylists },
        )
    }

    /**
     * Keeps a playlist, an album or an artist, or lets it go, from wherever it is shown; see [LibraryKeeping].
     *
     * In the model's scope: the menu that asked is gone by the time the answer comes.
     */
    internal fun libraryChange(item: CatalogPlaylist): suspend (keep: Boolean) -> Boolean? {
        val change = libraryKeeping.outcomeOf(item.copy(name = item.name.ifBlank { string(R.string.unnamed) }))
        return { keep -> viewModelScope.async { change(keep) }.await() }
    }

    /** Albums and artists whose change was never answered: their pages say what the list says, when it has been read. */
    private val doubted = mutableSetOf<String>()

    /** Whoever [access] was for is still signed in: the connection that goes takes the access with it, and not the person. */
    private fun sameSignIn(access: dev.lelonio.square.data.AccountLocalDataCoordinator.Access): Boolean {
        val now = container.accountLocalData.capture() ?: return container.spotifySignedIn
        return I07RequestProof.ownerOf(now) == I07RequestProof.ownerOf(access)
    }

    /**
     * A change was sent, and no answer came. Whether it got there only Spotify knows: the library is read again, even
     * after a short hole, and the change is never sent twice. True when it is not known how it went, and that has been
     * said: nobody says «it did not work» then. Main thread.
     */
    private fun changeInDoubt(access: dev.lelonio.square.data.AccountLocalDataCoordinator.Access, uri: String?): Boolean {
        // Another sign-in reads everything anyway, and what the one of before was doing is not its business.
        if (!sameSignIn(access)) return true
        uri?.let(doubted::add)
        listOf(PagesFreshness.Part.LIBRARY, PagesFreshness.Part.ALBUMS, PagesFreshness.Part.ARTISTS).forEach(freshness::reading)
        playlistSelection.awaitAvailability()
        val cut = !container.accountLocalData.isOnlineCurrent(access) || withoutNetwork() != null
        if (cut) say(R.string.senza_rete_modifica, dev.antigravity.fluidengine.ui.fluid.FluidNotificationTone.Info)
        if (canAsk) {
            // Not the reading that may be under way: it can have begun before the change got there.
            inFlight?.cancel()
            inFlight = launchRefresh(quiet = true)
        }
        return cut
    }

    /** The albums, or the artists, have just been read: the pages that did not know follow them. */
    private fun settleDoubts(kind: dev.lelonio.square.ui.components.CollectionKind, holds: (String) -> Boolean?) {
        for (uri in doubted.filter { dev.lelonio.square.ui.components.CollectionKind.of(it) == kind }) {
            val kept = holds(uri) ?: continue
            doubted -= uri
            playlistEntries.showing(uri).forEach { page -> page.update {
                if (kind == dev.lelonio.square.ui.components.CollectionKind.ARTIST) it.copy(following = kept) else it.copy(saved = kept)
            } }
        }
    }

    /**
     * What a page's own button does when its change did not go through: back to what it said, if the page is still of
     * the same sign-in, and why. The network going makes another access of it, and is not a reason to say nothing.
     */
    private suspend fun putBack(access: dev.lelonio.square.data.AccountLocalDataCoordinator.Access, failure: Throwable, change: () -> Unit) {
        currentCoroutineContext().ensureActive()
        container.accountLocalData.locked {
            val now = container.accountLocalData.capture() ?: return@locked
            if (I07RequestProof.ownerOf(now) != I07RequestProof.ownerOf(access)) return@locked
            change()
            when {
                failure is dev.lelonio.square.ui.playlist.LibraryKeeping.NotKnown -> Unit // already said
                withoutNetwork() != null -> sayNeedsNetwork()
                else -> sayFailed()
            }
        }
    }

    /** By lazy: the first load can be under way before the lists it writes to are initialized. */
    private val libraryKeeping by lazy {
        dev.lelonio.square.ui.playlist.LibraryKeeping(
            scope = viewModelScope, accounts = container.accountLocalData,
            playlists = playlistEdits, albums = keptAlbums, artists = keptArtists,
            pages = playlistEntries::showing,
            write = { access, uri, keep -> libraryWrites(access).set(uri, keep) },
            rowOf = { uri -> playlists().firstOrNull { it.uri == uri } },
            inDoubt = ::changeInDoubt,
            logFailure = { android.util.Log.e(TAG, "library change failed: ${chain(it)}", it) },
        )
    }

    /**
     * A station built from one track, as the official client's radio button does.
     *
     * `spotify:station:track:…` is a context like any other to the access
     * point: Spotify assembles the list and this only has to ask for it. Empty
     * when it will not, and the caller then leaves the queue alone rather than
     * playing something the listener did not choose.
     */
    private val _radioRequest = MutableStateFlow(I07LatestRequest.State())
    internal val radioRequest = _radioRequest.asStateFlow()
    private var radioJob: Job? = null
    private val radioRequests by lazy {
        I07LatestRequest<List<CatalogTrack>>(viewModelScope, { _radioRequest.value = it })
    }

    fun cancelRadio() { radioRequests.invalidate(); radioJob = null }

    internal fun startRadio(trackUri: String, selectionCurrent: () -> Boolean, play: (List<CatalogTrack>) -> Unit) {
        val accounts = container.accountLocalData
        val access = accounts.captureOnline()
        if (access == null || SpotifyNetworkPolicy.manual.value || dev.lelonio.square.playback.OfflineMode.active.value) {
            radioRequests.unavailable(trackUri)
            return
        }
        val permit = runCatching { SpotifyNetworkPolicy.capture() }.getOrElse {
            radioRequests.unavailable(trackUri); return
        }
        val proof = I07RequestProof.online(accounts, access, permit, selectionCurrent)
        radioJob = radioRequests.start(trackUri, proof, read = {
            val station = "spotify:station:track:${trackUri.substringAfterLast(':')}"
            val uris = Catalog.contextTrackUris(station)
            proof.ensureCurrent()
            Catalog.tracks(uris, permit)
        }, useful = { it.isNotEmpty() }, accept = play)
    }

    /** Compatibility for existing readers; UI uses startRadio's owned request. */
    suspend fun radioFor(trackUri: String): List<CatalogTrack> {
        val access = container.accountLocalData.captureOnline() ?: return emptyList()
        if (dev.lelonio.square.playback.OfflineMode.active.value) return emptyList()
        val permit = SpotifyNetworkPolicy.capture()
        val proof = I07RequestProof.online(container.accountLocalData, access, permit)
        proof.ensureCurrent()
        val uris = Catalog.contextTrackUris("spotify:station:track:${trackUri.substringAfterLast(':')}")
        proof.ensureCurrent()
        return Catalog.tracks(uris, permit).also { proof.ensureCurrent() }
    }

    /**
     * How each detail page sorts its tracks, by the page's address; remembered
     * between visits (L11, Square d188e86a). A page without an address keeps
     * its order for the visit only.
     */
    val trackOrders: StateFlow<Map<String, dev.lelonio.square.data.PreferencesStore.TrackOrder>>
        get() = container.preferences.trackOrders

    /** What a page never sorted starts with; see PreferencesStore.unsortedOrder. */
    fun unsortedTrackOrder(): dev.lelonio.square.data.PreferencesStore.TrackOrder =
        container.preferences.unsortedOrder()

    fun setTrackSort(uri: String?, value: String) {
        uri?.let { container.preferences.setTrackSort(it, value) }
    }

    fun setTrackSortDescending(uri: String?, value: Boolean) {
        uri?.let { container.preferences.setTrackSortDescending(it, value) }
    }

    /** False until the welcome tutorial has been finished once. */
    val onboarded: StateFlow<Boolean> get() = container.preferences.onboarded

    fun setOnboarded(value: Boolean) = container.preferences.setOnboarded(value)

    /**
     * Loads a playlist's tracks.
     *
     * Reloading the playlist already shown is skipped: it is a few dozen
     * access-point round trips, and returning to a playlist from the player is
     * the common case.
     */
    /**
     * Opens a page the app was handed from outside, by URI alone.
     *
     * A link carries no name and no picture, and a page whose title is blank
     * until its tracks land looks broken rather than busy. The name is asked for
     * first when there is an application to ask with, and the page is opened
     * either way: a list of tracks under no title is still the playlist somebody
     * sent.
     */
    fun openLink(uri: String) = viewModelScope.launch {
        // No name and no picture: the page asks for both itself, and shows the
        // list without waiting for either.
        openContext(uri, "")
    }

    /**
     * Publishes a detail page without taking back what arrived while it was
     * being built.
     *
     * The page is assembled from a snapshot taken when it opened, and the title
     * and the picture of a page opened by URI alone are not in that snapshot:
     * they are asked for separately and land whenever the network answers. Every
     * later write is built from the same snapshot, so a name that arrived in
     * between was on screen until the next one, which is a title appearing for
     * half a second and vanishing. Neither field is ever cleared here: an empty
     * name and a missing picture mean "not known yet", never "gone".
     */
    private fun publishPlaylist(state: PlaylistState) {
        _playlist.value = mergePlaylist(_playlist.value, state)
    }

    private fun mergePlaylist(current: PlaylistState, state: PlaylistState): PlaylistState =
        if (current.uri != state.uri) {
            state
        } else {
            state.copy(
                name = state.name.ifEmpty { current.name },
                artworkUrl = state.artworkUrl ?: current.artworkUrl,
                description = state.description.ifEmpty { current.description },
                saved = state.saved ?: current.saved,
                following = state.following ?: current.following,
                mine = state.mine ?: current.mine,
            )
        }

    /**
     * The two things one lookup answers: what the list says, and whose it is.
     *
     * One request rather than two. They are asked at the same moment and the
     * playlist endpoint returns both, so splitting them would double the
     * traffic for a page that is already waiting on its tracks.
     */
    private suspend fun detailsOf(uri: String, accountId: String): Pair<String?, Boolean?>? {
        if (!container.webApi.isReady || !uri.startsWith("spotify:playlist:")) return null
        val dto = runCatching { container.api.playlist(uri.substringAfterLast(':')) }
            .onFailure { android.util.Log.w(TAG, "no details for $uri: ${describe(it)}") }
            .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }.getOrNull() ?: return null
        val owner = dto.owner?.id
        // Null rather than false when either side is missing: "not yours" hides
        // the actions, and hiding them because a request came back thin is
        // worse than the button that was there before.
        val mine = playlistOwnedBy(owner, accountId)
        val text = dto.description
            ?.replace(Regex("<[^>]*>"), "")
            ?.replace("&amp;", "&")
            ?.replace("&quot;", "\"")
            ?.replace("&#x27;", "'")
            ?.replace("&#39;", "'")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        return text to mine
    }


    /**
     * Whether a playlist is followed or an album saved.
     *
     * Two endpoints for one idea, because Spotify keeps the two words apart:
     * you follow somebody else's list and you save a record. Null when there is
     * no application to ask with, which leaves the button off the page rather
     * than showing a state nobody checked.
     */
    private suspend fun savedState(uri: String): Boolean? {
        if (!uri.startsWith("spotify:album:") && !uri.startsWith("spotify:playlist:")) return null
        // The library is being read right now, and it is the same list: its answer does for both.
        if (uri.startsWith("spotify:playlist:") && libraryReading != null) {
            inFlight?.join()
            val ready = _state.value as? UiState.Ready
            if (ready != null && !ready.offline && !ready.stale && freshness.has(PagesFreshness.Part.LIBRARY)) {
                return ready.playlists.any { it.uri == uri }
            }
        }
        // C3: the gateway first, then me/library/contains, then the old
        // per-kind question; and last the library already on this phone, so
        // the plus is there even when nobody else will say.
        return keptInSpotify(uri) ?: when {
            uri.startsWith("spotify:album:") ->
                keptAlbums.holds(uri)
            else -> (_state.value as? UiState.Ready)?.playlists?.takeIf { it.isNotEmpty() }?.any { it.uri == uri }
        }
    }

    /**
     * Keeps the open page, or lets it go.
     *
     * The button moves first and is put back if Spotify refuses, for the same
     * reason the follow button does: this is a round trip, and a control that
     * waits for one before acknowledging a tap feels broken even when it works.
     */
    fun toggleSaved() = viewModelScope.launch {
        val target = _playlist
        withoutNetwork()?.let { return@launch say(it, dev.antigravity.fluidengine.ui.fluid.FluidNotificationTone.Info) }
        val access = container.accountLocalData.captureOnline() ?: return@launch sayFailed()
        val page = target.value
        val uri = page.uri ?: return@launch
        val was = page.saved ?: return@launch

        container.accountLocalData.use(access) { target.value = page.copy(saved = !was) }
        // C3: an album through the gateway's library, a playlist through the
        // rootlist, as Spotify's own clients keep them; me/library after.
        // The library is what this button is about, so its row moves with it.
        runCatching { libraryKeeping.set(access, CatalogPlaylist(uri, page.name, page.artworkUrl), keep = !was) }
            .onFailure {
                putBack(access, it) { if (target.value.uri == uri) target.value = target.value.copy(saved = was) }
                android.util.Log.e(TAG, "keeping failed: ${chain(it)}", it)
            }
    }

    /** An action of the account's that did not get through: it used to undo itself without a word (F-11). */
    private fun sayFailed() =
        say(R.string.action_failed, dev.antigravity.fluidengine.ui.fluid.FluidNotificationTone.Warning)

    private fun sayNeedsNetwork() =
        say(withoutNetwork() ?: R.string.senza_rete_azione, dev.antigravity.fluidengine.ui.fluid.FluidNotificationTone.Info)

    private fun say(text: Int, tone: dev.antigravity.fluidengine.ui.fluid.FluidNotificationTone) =
        AppNotices.say(getApplication(), string(text), tone)

    /** A link's own title, from whichever side of Spotify will say. */
    private suspend fun nameOf(uri: String): String? {
        val kind = kindOf(uri)
        val id = uri.substringAfterLast(':')

        if (container.webApi.isReady) {
            runCatching {
                when (kind) {
                    DetailKind.ARTIST -> container.api.artist(id).name
                    DetailKind.ALBUM -> container.api.album(id).name
                    DetailKind.PLAYLIST -> container.api.playlist(id).name
                }
            }
                .onFailure { android.util.Log.w(TAG, "no name for $uri: ${describe(it)}") }
                .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }.getOrNull()
                ?.let { return it }
        }

        // The Web API answers 404 for everything Spotify generates itself — the
        // daily mixes, the editorial lists, the one somebody is most likely to
        // send — and those are exactly the playlists the access point can name.
        if (kind == DetailKind.PLAYLIST && awaitEngine()) {
            return Catalog.playlistName(uri)
        }
        return null
    }

    /**
     * One track, resolved from its URI, for a link that names a song rather
     * than a page. With nobody to ask, a song that is on this phone is told
     * from here: it plays, and its link said that it could not be opened.
     */
    suspend fun resolveTrack(uri: String): CatalogTrack? {
        if (!awaitEngine()) return downloadedTrack(uri)
        return runCatching { Catalog.tracks(listOf(uri)).firstOrNull() }
            .onFailure { android.util.Log.e(TAG, "link track failed: ${chain(it)}", it) }
            .getOrNull() ?: downloadedTrack(uri)
    }

    /** What the downloads say of a song, when its audio is here and not only asked for. */
    private suspend fun downloadedTrack(uri: String): CatalogTrack? {
        container.downloads.ready()
        return container.downloads.trackOf(uri)?.takeIf { container.downloads.isDownloaded(uri) }
    }

    fun openContext(uri: String, name: String, artworkUrl: String? = null) =
        openPlaylist(CatalogPlaylist(uri = uri, name = name, artworkUrl = artworkUrl))

    /**
     * Track lists already resolved, keyed by context URI.
     *
     * Reopening a playlist used to re-resolve it from scratch, which on a
     * thousand-track playlist is a minute of watching rows appear. The list is
     * held for the session and shown immediately; a refresh runs behind it and
     * replaces it only when it has the whole thing, so reopening never takes a
     * finished list away and rebuilds it in front of the user.
     */
    private val _homeShelves = MutableStateFlow<List<HomeShelf>>(emptyList())

    /**
     * Spotify's own personalised home: the mixes, "made for you", the shelves
     * that change through the day.
     *
     * Empty is a perfectly good answer. It comes from a private gateway whose
     * queries are addressed by a hash of themselves, and those hashes are
     * retired whenever Spotify rebuilds its web client, so this page has to be
     * one the app can do without. Everything below it is read the old way and
     * does not depend on this at all.
     */
    val homeShelves: StateFlow<List<HomeShelf>> = _homeShelves.asStateFlow()

    private var homeShelvesJob: Job? = null
    private val homeShelfRequests by lazy { I07LatestRequest<List<HomeShelf>>(viewModelScope, turnOf = { container.readTurns.of(it, "home") }) }

    private fun loadHomeShelves() {
        val accounts = container.accountLocalData
        val access = accounts.captureOnline() ?: return
        if (SpotifyNetworkPolicy.manual.value || dev.lelonio.square.playback.OfflineMode.active.value) return
        val permit = runCatching { SpotifyNetworkPolicy.capture() }.getOrElse { return }
        val proof = I07RequestProof.online(accounts, access, permit)
        freshness.reading(PagesFreshness.Part.SHELVES)
        homeShelvesJob = homeShelfRequests.start("home", proof, read = {
            val keys = container.pathfinderKeys
            proof.ensureCurrent()
            keys.refresh()
            proof.ensureCurrent()
            withContext(Dispatchers.IO) {
                proof.ensureCurrent()
                SpotifyHome.parse(permit.dispatch {
                    NativeBridge.homeFeed(java.util.TimeZone.getDefault().id,
                        java.util.Locale.getDefault().language, keys.home, keys.appVersion)
                })
            }
        }, accept = { shelves ->
            // Successful empty responses replace old shelves too.
            _homeShelves.value = shelves
            freshness.arrived(PagesFreshness.Part.SHELVES)
        })
    }

    private fun invalidateDiscoveryRequests() {
        feedRequests.invalidate()
        homeShelfRequests.invalidate()
        cancelRadio()
        homeShelvesJob = null
        _homeShelves.value = emptyList()
    }

    private val _inPlaylists = MutableStateFlow<Set<String>>(emptySet())

    /**
     * Tracks known to be in one of the account's playlists.
     *
     * Known, not proven. Spotify has no endpoint for "which of my playlists
     * hold this track", and asking would mean reading every playlist on the
     * account to answer a question about one song. This is filled from the
     * playlists the app has already read, which is what it has been looking at,
     * plus whatever is added from inside the app. So a tick means yes; the
     * absence of one means "not that I have seen".
     */
    val inPlaylists: StateFlow<Set<String>> = _inPlaylists.asStateFlow()

    /** A cached collection can supply hearts, but only a fresh, complete list can take them away. */
    private fun rememberMembership(contextUri: String, tracks: List<CatalogTrack>,
        access: dev.lelonio.square.data.AccountLocalDataCoordinator.Access) {
        if (tracks.isEmpty()) return
        // Liked Songs is not one of the playlists, and the player says so with
        // a heart rather than a tick.
        if (contextUri.endsWith(":collection")) {
            container.likedTracks.rememberCopy(access, tracks)
            return
        }
        if (!contextUri.startsWith("spotify:playlist:")) return
        _inPlaylists.value = _inPlaylists.value + tracks.map { it.uri }
    }

    /**
     * Tracks known to be in Liked Songs.
     *
     * Read from the list itself wherever possible rather than asked about one
     * track at a time. Spotify will answer "is this saved?" for a single URI,
     * and asking that once a song for as long as the music plays is both a
     * request the app does not need — it has usually read the whole list
     * already — and a pattern nothing but a machine produces. So the copy of
     * Liked Songs on disk answers first, and the network only hears about the
     * tracks it cannot.
     */
    val likedTracks: StateFlow<Set<String>> = container.likedTracks.state

    /** Waiting to be asked about, so a run of skips is one question. */
    private val likedPending = linkedSetOf<String>()
    private var likedBatch: kotlinx.coroutines.Job? = null

    /** Whether what is on disk has been looked at yet, for both marks. */
    private var membershipSeeded = false

    /**
     * Whether that copy is recent enough to answer for itself.
     *
     * When it is, a track missing from the set is simply not saved and there
     * is nothing to ask. When it is not — an old copy, or none — a miss is a
     * question, because the listener may have saved it somewhere else since.
     */
    private var likedCopyTrustedUntil = 0L

    fun checkLiked(uri: String?) {
        if (uri == null || !uri.startsWith("spotify:track:")) return
        viewModelScope.launch {
            seedMembership()
            if (System.currentTimeMillis() < likedCopyTrustedUntil || container.likedTracks.cached(uri) != null) return@launch

            likedPending += uri
            // A skip is not an answer worth having: while the listener is
            // still moving, the questions pile up and go out together.
            likedBatch?.cancel()
            likedBatch = viewModelScope.launch {
                kotlinx.coroutines.delay(LIKED_BATCH_WAIT_MS)
                val batch = likedPending.toList()
                likedPending.clear()
                container.likedTracks.ask(batch, fallback = ::webApiSaved)
            }
        }
    }

    /**
     * Fills both marks from what is already on disk, at no cost in requests.
     *
     * Both used to start every run empty. The heart then asked Spotify about
     * each track as it played, and the tick — which nobody can be asked about —
     * simply went missing: a song from one of the listener's own playlists
     * showed a plus until that playlist happened to be opened again, even
     * though the queue it was playing from had just been restored from this
     * same disk.
     */
    private suspend fun seedMembership() {
        if (membershipSeeded) return
        val access = container.accountLocalData.capture() ?: return
        val diskCache = playlistContextCaches.disk(access)
        membershipSeeded = true

        val collection = runCatching { withContext(Dispatchers.IO) { NativeBridge.collectionUri() } }
            .getOrNull()
            .orEmpty()
        val liked = collection.takeIf { it.isNotEmpty() }
            ?.let { contextCache[playlistContextCaches.memoryKey(it, access)] ?: playlistContextCaches.read(it, access) }
        if (liked != null) container.accountLocalData.use(access) {
            container.likedTracks.rememberCopy(access, liked.tracks)
            likedCopyTrustedUntil = liked.savedAt + LIKED_TRUSTED_MS
        }

        val inPlaylists = runCatching { diskCache.tracksInPlaylists() }
            .onFailure { android.util.Log.i(TAG, "no playlists remembered: ${describe(it)}") }
            .getOrDefault(emptySet())
        if (inPlaylists.isNotEmpty()) container.accountLocalData.use(access) {
            _inPlaylists.value = _inPlaylists.value + inPlaylists
        }
    }

    /** Fallback for the shared membership lookup through the listener's own application. */
    private suspend fun webApiSaved(uris: List<String>): List<Boolean>? {
        if (!container.webApi.isReady) return null
        return runCatching {
            // me/library/contains since March 2026; me/tracks/contains is gone
            // for applications in development mode.
            runCatching { container.api.libraryContains(uris.joinToString(",")) }
                .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
                .getOrNull()
                ?.takeIf { it.size == uris.size }
                ?: container.api.tracksAreSaved(uris.joinToString(",") { it.substringAfterLast(':') })
        }
            .onFailure { android.util.Log.i(TAG, "cannot tell what is saved: ${describe(it)}") }
            .getOrNull()
    }

    private val playlistContextCaches by lazy { PlaylistContextCaches(getApplication()) }
    private val contextCache =
        object : LinkedHashMap<String, ContextCacheStore.Entry>(0, 0.75f, true) {
            override fun removeEldestEntry(eldest: Map.Entry<String, ContextCacheStore.Entry>) =
                size > CONTEXT_CACHE_SIZE
        }

    /** The page that is open, when Spotify cannot be asked any more: what it was reading will not come now. */
    private fun settleOpenPage() {
        val page = _playlist.value
        val uri = page.uri?.takeIf { it.startsWith("spotify:") } ?: return
        val access = container.accountLocalData.capture() ?: return
        if (!canAsk) openWithoutNetwork(CatalogPlaylist(uri, page.name, page.artworkUrl), access)
    }

    /**
     * A playlist, an album or an artist with nobody to ask. In this order: the songs already on the page, which stay
     * where they are; the download, whole and in the order it had; the copy of the last time it was open, however old.
     * With none of them the page says why it is empty. Whatever it shows, it is read again when Spotify can be asked.
     */
    private fun openWithoutNetwork(playlist: CatalogPlaylist, access: dev.lelonio.square.data.AccountLocalDataCoordinator.Access) {
        playlistRequests.invalidate()
        playlistJob?.cancel()
        val open = _playlist.value
        if (open.uri == playlist.uri && open.tracks.isNotEmpty()) {
            publishPlaylist(cutShort(open))
            if (playlistEntries.unfinished) playlistSelection.awaitAvailability()
            return
        }
        playlistSelection.awaitAvailability()
        // Not a fallback after a failed request but instead of one: with no session
        // the request cannot even be attempted, and the whole list is already here.
        if (container.downloads.owners.value[playlist.uri] != null) return openDownloadedContext(playlist)
        val row = knownRow(playlist.uri)
        val base = PlaylistState(
            uri = playlist.uri,
            name = row?.name ?: playlist.name,
            artworkUrl = playlist.artworkUrl ?: row?.artworkUrl,
            kind = kindOf(playlist.uri),
            mine = playlistOwnedBy(row?.owner, access.account.id),
            editable = row?.editable ?: playlist.editable,
            saved = if (row != null) true else null,
        )
        val key = playlistContextCaches.memoryKey(playlist.uri, access)
        contextCache[key]?.let { return publishPlaylist(base.copy(tracks = it.tracks)) }
        publishPlaylist(base.copy(loading = true))
        val target = _playlist
        val ticket = playlistRequests.begin()
        playlistJob = viewModelScope.launch {
            ticket.bind(currentCoroutineContext()[Job])
            val copy = playlistContextCaches.read(playlist.uri, access, howeverOld = true)
            ticket.ensureCurrent()
            container.accountLocalData.use(access) {
                if (copy != null) {
                    contextCache[key] = copy
                    rememberMembership(playlist.uri, copy.tracks, access)
                }
                val half = halfRead[key]
                target.value = mergePlaylist(target.value, if (copy != null) base.copy(tracks = copy.tracks)
                else if (half != null) base.copy(tracks = half, incomplete = true) else base.copy(
                    error = string(if (SpotifyNetworkPolicy.manual.value) R.string.offline_banner_manual
                        else R.string.wf_i07_playlist_waiting)))
            }
        }
    }

    /** [page] with nothing more coming. Songs still on their way when it stopped are missing, and it says so. */
    private fun cutShort(page: PlaylistState) = page.copy(loading = false, loadingMore = false, error = null,
        incomplete = page.incomplete || page.loadingMore && page.kind != DetailKind.ARTIST)

    /** What the Library knows of [uri]: a page opened from a link or from the player brings little of its own. */
    private fun knownRow(uri: String): CatalogPlaylist? =
        (_state.value as? UiState.Ready)?.playlists?.firstOrNull { it.uri == uri }
            ?: keptAlbums.items.value?.firstOrNull { it.uri == uri }
            ?: keptArtists.items.value?.firstOrNull { it.uri == uri }?.let { CatalogPlaylist(it.uri, it.title, it.artworkUrl) }

    private fun deferPlaylist(playlist: CatalogPlaylist, message: String) {
        playlistRequests.invalidate()
        playlistJob?.cancel()
        playlistJob = null
        publishPlaylist(PlaylistState(uri = playlist.uri, name = playlist.name,
            artworkUrl = playlist.artworkUrl, kind = kindOf(playlist.uri), loading = false,
            loadingMore = false, error = message))
        playlistSelection.awaitAvailability()
    }

    private fun recoverPlaylistIfAvailable() {
        if (canAsk) playlistSelection.recoverActive()
    }

    fun openPlaylist(playlist: CatalogPlaylist) = openPlaylistSource(playlist, forceOnline = false)

    /** An explicit source retry can leave the orphan's local index and join the ordinary fenced read. */
    fun retryPlaylistDownloadSource(page: PlaylistState) {
        val uri = page.uri ?: return
        val access = container.accountLocalData.capture() ?: return
        if (_playlist.value !== page || SpotifyNetworkPolicy.manual.value ||
            !container.accountLocalData.isOnlineCurrent(access) || uri !in container.downloads.incompleteOwners.value) return
        openPlaylistSource(CatalogPlaylist(uri, page.name, page.artworkUrl), forceOnline = true)
    }

    private fun openPlaylistSource(playlist: CatalogPlaylist, forceOnline: Boolean) {
        playlistEdits.detailOpened()
        // Reopening one counts as opening it, and that is exactly the playlist
        // the home page should keep at the front.
        container.playlistOrder.record(playlist.uri)

        // The phone's own music answers for itself: no service to ask, no
        // snapshot to compare, and nothing worth keeping on disk about files
        // that are already on disk.
        if (LocalLibrary.isLocalContext(playlist.uri)) {
            openLocalFiles(playlist)
            return
        }
        val access = container.accountLocalData.capture() ?: run {
            deferPlaylist(playlist, string(R.string.wf_i07_playlist_waiting))
            return
        }

        // Downloads that are no longer saved/followed still belong to this phone.
        val knownCollectionUris = ((_state.value as? UiState.Ready)?.playlists.orEmpty().map { it.uri } +
            savedAlbums.value.orEmpty().map { it.uri } + followedArtists.value.orEmpty().map { it.uri }).toSet()
        if (!forceOnline && dev.lelonio.square.ui.library.i09ShouldOpenStoredCollection(
                playlist.uri, container.downloads.owners.value.keys, knownCollectionUris,
                artistWebApiReady = artistReaderReady())) {
            openDownloadedContext(playlist)
            playlistEntries.completed(playlistEntries.pending())
            return
        }

        // The songs downloaded on their own. Answered from the index, which is
        // the point of it: this shelf has to open with no connection, and there
        // is no context on Spotify's side that corresponds to it.
        if (playlist.uri.startsWith("downloads:") && playlist.uri != DownloadStore.SINGLES) {
            openDownloadedContext(playlist)
            playlistEntries.completed(playlistEntries.pending())
            return
        }
        if (playlist.uri == DownloadStore.SINGLES) {
            openDownloadedSongs(playlist)
            playlistEntries.completed(playlistEntries.pending())
            return
        }

        if (!canAsk || !container.accountLocalData.isOnlineCurrent(access)) {
            openWithoutNetwork(playlist, access)
            return // A local receipt never authorises an online context lookup.
        }

        val kind = kindOf(playlist.uri)
        playlistRequests.invalidate()
        playlistJob?.cancel()
        val readingEntry = playlistEntries.pending()
        val ticket = PlaylistReadTicket(playlistRequests.begin(), container.accountLocalData,
            access, playlistEdits.readVersion(), _playlist,
            onReady = { playlistEntries.completed(readingEntry) })
        // Register before publishing even a cached page. The keep action can then join this
        // source during cache/snapshot checks as well as during progressive track resolution.
        val downloadSource = if (kind != DetailKind.ARTIST && playlist.uri.startsWith("spotify:")) {
            try { collectionDownloadReads.begin(playlist.uri, access) }
            catch (_: SpotifyNetworkPolicy.Offline) { null }
        } else null
        // Reassigned when the picture arrives late; every state published below
        // is built from this, so filling it in one place is what stops a later
        // write from taking the picture back off the screen.
        val libraryRow = (_state.value as? UiState.Ready)?.playlists?.firstOrNull { it.uri == playlist.uri }
        var base = PlaylistState(
            uri = playlist.uri,
            name = libraryRow?.name ?: playlist.name,
            artworkUrl = playlist.artworkUrl,
            kind = kind,
            mine = playlistOwnedBy(libraryRow?.owner, access.account.id),
            editable = libraryRow?.editable ?: playlist.editable,
        )

        val cacheKey = playlistContextCaches.memoryKey(playlist.uri, access)
        val remembered = contextCache[cacheKey]
        // The page is already there, and is only being brought up to date: nothing of it leaves the screen for that.
        val shown = _playlist.value.takeIf { it.uri == playlist.uri && it.tracks.isNotEmpty() }
        // Downloaded and whole: its songs are here, and there is nothing to wait for before showing them.
        val onPhone = if (shown != null || remembered != null || kind == DetailKind.ARTIST ||
            playlist.uri in container.downloads.incompleteOwners.value) emptyList()
        else container.downloads.read(access) { container.downloads.tracksForOwner(playlist.uri) }
        // Left half way the time before: those that had come are there while the whole is read.
        val half = if (shown != null || remembered != null || onPhone.isNotEmpty()) null else halfRead[cacheKey]
        publishPlaylist(shown?.let(::cutShort)?.copy(
            name = base.name.ifEmpty { shown.name }, mine = base.mine, editable = base.editable) ?: base.copy(
            tracks = remembered?.tracks ?: half ?: onPhone,
            incomplete = half != null,
            loading = remembered == null && half == null && onPhone.isEmpty(),
            loadingMore = kind == DetailKind.ARTIST,
        ))

        playlistJob = viewModelScope.launch {
            ticket.bind(currentCoroutineContext()[Job])
            currentCoroutineContext()[Job]?.invokeOnCompletion { failure ->
                downloadSource?.let { source ->
                    source.fail(failure ?: IllegalStateException("Collection read ended without a complete source"))
                    collectionDownloadReads.release(source)
                }
            }
            // Opened by URI alone, from a tap on the player's text: there was no
            // row to take the picture from. Asked for alongside the track list
            // rather than before it, since the list is what the page is for.
            // Opened by URI alone from outside the app: a link carries no title
            // either. Written through `base` like the picture below, and for the
            // same reason: every state published here is built from it, so a
            // name patched onto the state instead would be taken back off the
            // screen by the next write, which is a title that appears for half a
            // second and vanishes.
            if (base.name.isEmpty()) launch {
                val name = nameOf(playlist.uri) ?: return@launch
                ensurePlaylistRequest(ticket)
                base = base.copy(name = name)
                ticket.publishName(name, playlistEdits::mergeDetailRead)
            }

            // What the list says about itself, when its source says anything.
            // Asked for beside the picture and written the same way, through
            // `base`, so a later publish cannot take it back off the screen.
            if (base.description.isEmpty() && kind == DetailKind.PLAYLIST) launch {
                val details = detailsOf(playlist.uri, access.account.id) ?: return@launch
                ensurePlaylistRequest(ticket)
                val text = details.first
                val mine = details.second
                base = base.copy(description = text.orEmpty(), mine = mine)
                ticket.update { it.copy(description = text.orEmpty().ifEmpty { it.description }, mine = mine) }
            }

            // Whether it is already kept, for the button that keeps it.
            if (kind != DetailKind.ARTIST) launch {
                val kept = savedState(playlist.uri) ?: return@launch
                ensurePlaylistRequest(ticket)
                ticket.update { it.copy(saved = kept) }
                base = base.copy(saved = kept)
            }

            if (base.artworkUrl == null) launch {
                val art = artworkFor(playlist.uri, kind) ?: return@launch
                ensurePlaylistRequest(ticket)
                base = base.copy(artworkUrl = art)
                ticket.update { it.copy(artworkUrl = art) }
            }

            // The disk copy, if this run has not opened the playlist yet. Read
            // before anything is asked of the network: the whole point is that a
            // list already known appears at once rather than filling in.
            val entry = remembered ?: playlistContextCaches.read(playlist.uri, access)?.also {
                ensurePlaylistRequest(ticket)
                contextCache[cacheKey] = it
                rememberMembership(playlist.uri, it.tracks, access)
                if (shown == null && onPhone.isEmpty()) publishRequestedPlaylist(ticket, base.copy(tracks = it.tracks, loading = false,
                    loadingMore = kind == DetailKind.ARTIST))
            }
            val cached = entry?.tracks ?: shown?.tracks ?: half ?: onPhone

            runCatching {
                inTurn(playlist.uri) {
                ensurePlaylistRequest(ticket)
                if (!playlist.uri.startsWith("spotify:")) {
                    // Another backend's context. Resolved in one call rather
                    // than page by page: the Spotify paths below are built
                    // around the Web API's paging and the access point's
                    // per-track lookups, neither of which exists here.
                    val tracks = container.activeBackend.tracksOf(playlist.uri)
                    publishRequestedPlaylist(ticket, base.copy(tracks = tracks, loading = false))
                } else if (kind == DetailKind.ARTIST) {
                    val page = loadArtist(playlist.uri, ticket)
                    publishRequestedPlaylist(ticket,
                        base.copy(
                            tracks = page.tracks,
                            albums = page.albums,
                            singles = page.singles,
                            appearsOn = page.appearsOn,
                            artistPlaylists = page.playlists,
                            followers = page.followers,
                            genres = page.genres,
                            following = _playlist.value.following,
                            latestRelease = page.latest,
                            biography = page.biography,
                            monthlyListeners = page.monthlyListeners,
                            relatedArtists = page.relatedArtists,
                        ),
                    )
                } else if (cached.isNotEmpty() && isUnchanged(playlist.uri, entry?.snapshotId)) {
                    // Nothing to do: one small request said the copy on screen
                    // is the current one.
                    ensurePlaylistRequest(ticket)
                    // A copy, and maybe one a version before made from half an answer: it can say what is there, not what is not.
                    downloadSource?.complete(TrackList.some(cached))
                    publishRequestedPlaylist(ticket, base.copy(tracks = cached, loadingMore = false))
                } else {
                    loadContextInto(base, playlist.uri, showProgress = cached.isEmpty(), ticket = ticket, source = downloadSource)
                }
                }
            }
                .onFailure {
                    if (it is kotlinx.coroutines.CancellationException) throw it
                    currentCoroutineContext().ensureActive()
                    ensurePlaylistRequest(ticket)
                    android.util.Log.e(TAG, "detail load failed: ${chain(it)}", it)
                    // Only when there is nothing to show. A refresh that fails
                    // over a list already on screen should leave the list.
                    // And one that stopped half way leaves the songs that had come.
                    val now = _playlist.value.takeIf { page -> page.uri == playlist.uri && page.tracks.isNotEmpty() }
                    publishRequestedPlaylist(ticket, when {
                        shown != null || half != null && entry == null -> cutShort(_playlist.value)
                        cached.isNotEmpty() -> base.copy(tracks = cached)
                        now != null && kind != DetailKind.ARTIST -> cutShort(now)
                        else -> base.copy(error = describe(it))
                    })
                    if (_playlist.value.let { page -> page.uri == playlist.uri && page.incomplete }) {
                        playlistSelection.awaitAvailability()
                        askAgain(access)
                    }
                }
        }
    }

    /**
     * The music on this phone, read straight from the media index.
     *
     * Empty is two different answers, and the screen has to tell them apart:
     * a phone with no music on it, and a phone this app has not been allowed
     * to look at. The second is what [PlaylistState.needsPermission] says, and
     * it is the only case in the app where an empty list is something to act
     * on rather than to report.
     */
    /**
     * The shelf of songs kept on their own.
     *
     * Built entirely from the download index — no request, no cache, no
     * snapshot — because the one thing this page must do is open when nothing
     * else can. The order is the order they were added, newest last, which is
     * the order the index keeps them in.
     */
    private fun openDownloadedSongs(playlist: CatalogPlaylist) {
        val access = container.accountLocalData.capture() ?: return
        playlistRequests.invalidate()
        playlistJob?.cancel()
        container.downloads.read(access) {
        publishPlaylist(
            PlaylistState(
                uri = playlist.uri,
                name = playlist.name,
                artworkUrl = playlist.artworkUrl,
                kind = DetailKind.PLAYLIST,
                tracks = container.downloads.tracksForOwner(DownloadStore.SINGLES),
                // Local account collection: remote playlist editing does not apply.
                mine = false,
            ),
        )
        }
    }

    /** A downloaded playlist or album, drawn entirely from the index. */
    private fun openDownloadedContext(playlist: CatalogPlaylist) {
        val access = container.accountLocalData.capture() ?: return
        playlistRequests.invalidate()
        playlistJob?.cancel()
        container.downloads.read(access) {
        if (playlist.uri !in owners.value) return@read
        val label = container.downloads.labelOf(playlist.uri)
        publishPlaylist(
            PlaylistState(
                uri = playlist.uri,
                name = label?.name ?: playlist.name,
                artworkUrl = label?.artworkUrl ?: playlist.artworkUrl,
                kind = when (label?.kind) {
                    DownloadStore.KIND_ALBUM -> DetailKind.ALBUM
                    DownloadStore.KIND_ARTIST -> DetailKind.ARTIST
                    else -> DetailKind.PLAYLIST
                },
                tracks = container.downloads.tracksForOwner(playlist.uri),
                // Nothing here can be edited without a connection, and a button
                // that can only fail is worse than no button.
                mine = false,
            ),
        )
        }
    }

    private fun openLocalFiles(playlist: CatalogPlaylist) {
        playlistRequests.invalidate()
        playlistJob?.cancel()
        val readingEntry = playlistEntries.pending()
        val ticket = PlaylistReadTicket(playlistRequests.begin(), container.accountLocalData,
            null, playlistEdits.readVersion(), _playlist,
            onReady = { playlistEntries.completed(readingEntry) })
        val base = PlaylistState(
            uri = playlist.uri,
            name = playlist.name,
            // The shelf's own tile, drawn rather than fetched; see Artwork.
            artworkUrl = playlist.artworkUrl ?: LocalLibrary.COVER,
            kind = DetailKind.PLAYLIST,
            // Nothing here belongs to an account, so none of what a playlist
            // page offers applies: no following, no editing, no removing.
            mine = false,
        )
        publishPlaylist(base.copy(loading = true))

        playlistJob = viewModelScope.launch {
            ticket.bind(currentCoroutineContext()[Job])
            val granted = LocalLibrary.granted(getApplication())
            val tracks = if (granted) LocalLibrary.tracks(getApplication()) else emptyList()
            publishRequestedPlaylist(ticket,
                base.copy(
                    tracks = tracks,
                    loading = false,
                    needsPermission = !granted,
                ),
            )
        }
    }

    // ------------------------------------------------------------- downloads

    /**
     * What is downloaded, for the screens to read straight from.
     *
     * Not mirrored into [PlaylistState]. The same track shows up in a playlist,
     * in search, in the queue and in the player, and copying the answer into
     * each of those would be four copies to keep in step with a queue that
     * moves several times a second.
     */
    val downloads: DownloadStore get() = container.downloads

    /** Download quality, Wi-Fi only, and the listener's own offline switch. */
    val downloadSettings get() = container.downloadSettings

    /**
     * Downloads a whole page, or gives its download back.
     *
     * The page is the owner — see [DownloadStore] — so this never asks whether
     * the individual tracks are already here. A playlist sharing every one of
     * its songs with another downloaded playlist still becomes a download of
     * its own, instantly and at no cost in bytes, which is exactly what the
     * listener asked for.
     */
    /** What the watch keeps for offline listening, as it last said. Null without a watch. */
    val watchDownloads: kotlinx.coroutines.flow.StateFlow<dev.pampa.fluidify.wear.protocol.WatchDownloads?>
        get() = container.wearBridge.watchDownloads.status

    init {
        // What the watch keeps, for the playlist pages' watch button.
        viewModelScope.launch { runCatching { container.wearBridge.watchDownloads.refresh() } }
    }

    /** Whether a watch that can play on its own is in reach, for "Continua sull'orologio". */
    val canHandoffToWatch: kotlinx.coroutines.flow.StateFlow<Boolean>
        get() = container.wearBridge.canHandoff

    /** Moves the music to the watch; see PhoneWearBridge.handoffToWatch. */
    fun continueOnWatch() {
        viewModelScope.launch { container.wearBridge.handoffToWatch() }
    }

    /** Keeps [page] on the watch, or stops keeping it. The watch does the fetching. */
    fun toggleWatchDownload(page: PlaylistState, onSignInAgain: () -> Unit) {
        val uri = page.uri ?: return
        if (_playlist.value !== page) return
        val remote = container.wearBridge.watchDownloads
        val access = remote.capture() ?: return
        val keep = !remote.keeps(uri)
        // Files already on the watch are gone at once, as the phone's are: the same question first (G3-04).
        if (!keep && holdsFiles(remote.status.value, uri)) {
            _downloadRemoval.value = DownloadRemoval(access, uri, page.name, fromWatch = true)
            return
        }
        // Without its own token this phone cannot let the watch in, nor prepare the songs for it; one that is in already
        // may still fetch them by itself, so it is asked all the same.
        if (keep) offerWatchSignIn(onSignInAgain)
        viewModelScope.launchDownloadChange(container, access) { requestOnWatch(uri, page.name, keep, page.artworkUrl, access) }
    }

    /** A refresh can be refused only after the watch has received the plan and asked for its token. */
    internal val playbackSessionLost get() = container.tokenStore.sessionLost

    internal fun offerWatchSignIn(onSignInAgain: () -> Unit) {
        val binding = container.accountLocalData.capture()?.binding ?: return
        val tokens = container.tokenStore
        val generation = tokens.generation
        if (tokens.isLoggedIn) return
        if (_renewingSpotify.value) {
            val waiting = renewalJob
            AppNotices.say(container, string(R.string.spotify_renewal_waiting),
                retryLabel = string(R.string.wf_i10_cancel_wait)) {
                if (_renewingSpotify.value && renewalJob === waiting) cancelRenewal()
            }
            return
        }
        AppNotices.say(container, string(R.string.watch_songs_sign_in_again),
            retryLabel = string(R.string.web_api_expired_action)) {
            if (container.accountLocalData.capture()?.binding == binding &&
                tokens.generation == generation && !tokens.isLoggedIn) onSignInAgain()
        }
    }

    private suspend fun requestOnWatch(
        uri: String,
        name: String,
        keep: Boolean,
        artworkUrl: String?,
        access: dev.lelonio.square.data.AccountLocalDataCoordinator.Access,
    ) = container.wearBridge.watchDownloads.request(
        dev.pampa.fluidify.wear.protocol.DownloadRequest(owner = uri, title = name, keep = keep, artUrl = artworkUrl),
        access,
    )

    private val collectionDownloadReads = dev.lelonio.square.ui.library.CollectionDownloadReads()

    /** Retry only this owner's missing files; keep membership, read fences and completed files. */
    fun retryPlaylistDownloads(page: PlaylistState) {
        val uri = page.uri ?: return
        val access = container.accountLocalData.capture() ?: return
        if (_playlist.value !== page || !container.accountLocalData.isOnlineCurrent(access)) return
        val permit = try { SpotifyNetworkPolicy.capture() } catch (_: SpotifyNetworkPolicy.Offline) { return }
        viewModelScope.launchDownloadChange(container, access) {
            permit.check()
            val retried = container.downloads.retryOwnerFailed(access, uri)
            permit.check() // MANUAL on/off while waiting must not revive this retry.
            if (retried && container.accountLocalData.isOnlineCurrent(access)) DownloadService.start(getApplication())
        }
    }

    fun toggleDownload(page: PlaylistState) {
        val uri = page.uri ?: return
        if (_playlist.value !== page) return
        if (page.tracks.isEmpty() && uri !in container.downloads.owners.value) {
            say(R.string.download_list_incomplete, dev.antigravity.fluidengine.ui.fluid.FluidNotificationTone.Info)
            return
        }
        val access = container.accountLocalData.capture() ?: return
        // Capture the producer synchronously with the page/selection; never attach a later read.
        val source = collectionDownloadReads.current(uri, access)
        val sourceComplete = !page.loading && !page.loadingMore && !page.incomplete && page.error == null
        viewModelScope.launchDownloadChange(container, access) {
            if (!downloadsReady()) return@launchDownloadChange
            container.downloads.read(access) { Unit }
            if (container.downloads.owners.value.containsKey(uri)) {
                container.downloads.read(access) {
                    if (_playlist.value === page) {
                        _downloadRemoval.value = DownloadRemoval(access, uri, page.name)
                    }
                }
            } else if (!canWrite) {
                sayNeedsNetwork()
            } else if (page.kind == DetailKind.ARTIST) {
                askAboutArtist(page, access)
            } else {
                if (page.error != null || (!sourceComplete && source == null)) {
                    say(R.string.download_list_incomplete, dev.antigravity.fluidengine.ui.fluid.FluidNotificationTone.Info)
                    return@launchDownloadChange
                }
                val result = collectionDownloadReads.keep(
                    store = container.downloads,
                    access = access,
                    uri = uri,
                    tracks = page.tracks,
                    label = DownloadStore.OwnerLabel(
                        name = page.name,
                        artworkUrl = page.artworkUrl,
                        kind = when (page.kind) {
                            DetailKind.ALBUM -> DownloadStore.KIND_ALBUM
                            DetailKind.ARTIST -> DownloadStore.KIND_ARTIST
                            DetailKind.PLAYLIST -> DownloadStore.KIND_PLAYLIST
                        },
                    ),
                    sourceComplete = sourceComplete,
                    source = source,
                    queued = { DownloadService.start(getApplication()) },
                )
                if (result == DownloadStore.OwnerRefreshResult.MEMBERSHIP) {
                    sweepOrphans(access)
                    if (container.downloads.pending().isNotEmpty()) DownloadService.start(getApplication())
                }
            }
        }
    }

    /** A single confirmation bound to the original local-data authority. Not persisted. */
    class DownloadRemoval internal constructor(
        internal val access: dev.lelonio.square.data.AccountLocalDataCoordinator.Access,
        val ownerUri: String,
        val name: String,
        /** What the watch keeps, rather than this phone. */
        val fromWatch: Boolean = false,
    )

    private val _downloadRemoval = MutableStateFlow<DownloadRemoval?>(null)
    val downloadRemoval: StateFlow<DownloadRemoval?> = _downloadRemoval.asStateFlow()

    fun dismissDownloadRemoval(asked: DownloadRemoval) {
        _downloadRemoval.compareAndSet(asked, null)
    }

    fun confirmDownloadRemoval(asked: DownloadRemoval) {
        // Reference identity prevents an old button from consuming a later prompt.
        if (!_downloadRemoval.compareAndSet(asked, null)) return
        if (!container.downloads.isCurrent(asked.access)) return
        if (asked.fromWatch) {
            viewModelScope.launchDownloadChange(container, asked.access) {
                requestOnWatch(asked.ownerUri, asked.name, keep = false, artworkUrl = null, asked.access)
            }
            return
        }
        removeDownload(asked.ownerUri, asked.access)
    }

    /**
     * What a whole artist would cost, before anything is fetched.
     *
     * Held here rather than passed around: the dialog belongs to the app rather
     * than to the artist page, which is inside a screen that scrolls away.
     */
    data class ArtistDownload(
        internal val access: dev.lelonio.square.data.AccountLocalDataCoordinator.Access,
        val uri: String,
        val name: String,
        val artworkUrl: String?,
        val tracks: List<CatalogTrack>,
        /** Bytes, near enough to say out loud. */
        val estimate: Long,
    )

    private val _artistDownload = MutableStateFlow<ArtistDownload?>(null)
    val artistDownload: StateFlow<ArtistDownload?> = _artistDownload.asStateFlow()

    fun dismissArtistDownload() {
        _artistDownload.value = null
    }

    /** Accepts the estimate and starts the whole discography downloading. */
    fun confirmArtistDownload() {
        val asked = _artistDownload.value ?: return
        _artistDownload.value = null
        if (!canWrite) return sayNeedsNetwork()
        viewModelScope.launchDownloadChange(container, asked.access) {
            if (!downloadsReady()) return@launchDownloadChange
            container.downloads.keepAlso(
                access = asked.access,
                ownerUri = asked.uri,
                tracks = asked.tracks,
                label = DownloadStore.OwnerLabel(
                    name = asked.name,
                    artworkUrl = asked.artworkUrl,
                    kind = DownloadStore.KIND_ARTIST,
                ),
            )
            DownloadService.start(getApplication())
        }
    }

    /**
     * Works out what an artist actually is, and asks before fetching it.
     *
     * An artist page shows ten top tracks and a shelf of records; downloading
     * "the artist" means the records, which is the one button in this app that
     * can cost several gigabytes from a single tap. So the albums are resolved
     * first — a handful of requests — and the listener is shown a real number
     * rather than a guess.
     *
     * The estimate is the track count times a typical Ogg 320 file. It is not
     * exact and does not need to be: it exists to tell four hundred megabytes
     * apart from four, which any honest average does.
     */
    private suspend fun askAboutArtist(page: PlaylistState, access: dev.lelonio.square.data.AccountLocalDataCoordinator.Access) {
        container.accountLocalData.requireOnline(access)
        val uri = page.uri ?: return
        val records = (page.albums + page.singles).map { it.uri }.distinct()

        val tracks = LinkedHashMap<String, CatalogTrack>()
        // Their best-known songs count too: some of them are on records this
        // page does not list, and those would otherwise be the only songs a
        // listener could see and not keep.
        page.tracks.forEach { tracks[it.uri] = it }

        var unread = 0
        for (record in records) {
            container.downloads.read(access) { Unit }
            val fetched = runCatching { container.activeBackend.tracksOf(record) }
                .onFailure { android.util.Log.i(TAG, "an album of the artist could not be read: ${it::class.java.simpleName}") }
                .getOrNull()
            if (fetched == null) {
                unread++
                continue
            }
            container.downloads.read(access) { Unit }
            fetched.forEach { tracks[it.uri] = it }
        }

        // With albums missing the question would name a number that is not the artist's, and keep less than it
        // says: nothing is asked, and it is said why (F-11).
        if (tracks.isEmpty() || unread > 0) return sayFailed()
        container.downloads.read(access) { _artistDownload.value = ArtistDownload(
            access = access,
            uri = uri,
            name = page.name,
            artworkUrl = page.artworkUrl,
            tracks = tracks.values.toList(),
            estimate = tracks.size * TYPICAL_TRACK_BYTES,
        ) }
    }

    /** Gives back the download of a page, from anywhere it can be asked for. */
    fun removeDownload(ownerUri: String) {
        val access = container.accountLocalData.capture() ?: return
        removeDownload(ownerUri, access)
    }

    private fun removeDownload(
        ownerUri: String,
        access: dev.lelonio.square.data.AccountLocalDataCoordinator.Access,
    ) {
        viewModelScope.launchDownloadChange(container, access) {
            container.downloadQueue.stopAndJoin()
            if (!container.downloads.isCurrent(access)) return@launchDownloadChange
            container.downloads.removeOwner(access, ownerUri)
            sweepOrphans(access)
            if (container.downloads.isCurrent(access) && container.downloads.pending().isNotEmpty()) {
                DownloadService.start(getApplication())
            }
        }
    }

    /** False, and said, when the index of the downloads cannot be read: there is nothing to add to, or to take from. */
    private suspend fun downloadsReady(): Boolean = container.downloads.ready().also { if (!it) sayDownloadsUnreadable() }

    private fun sayDownloadsUnreadable() =
        say(R.string.senza_rete_download_illeggibili, dev.antigravity.fluidengine.ui.fluid.FluidNotificationTone.Warning)

    /** 2.0 had lost their list, and here they are: once. */
    private suspend fun sayDownloadsFound() {
        val songs = container.downloads.takeFound()
        // At the start the screen that says it is not up yet.
        if (songs > 0) AppNotices.sayOnReturn(getApplication(), container.words.resources.getQuantityString(R.plurals.old_downloads_found, songs, songs),
            dev.antigravity.fluidengine.ui.fluid.FluidNotificationTone.Info)
    }

    /** One song, from the row menu or the player. */
    fun toggleTrackDownload(track: CatalogTrack) {
        val access = container.accountLocalData.capture() ?: return
        viewModelScope.launchDownloadChange(container, access) {
            if (!downloadsReady()) return@launchDownloadChange
            container.downloads.read(access) { Unit }
            val singles = container.downloads.owners.value[DownloadStore.SINGLES].orEmpty()
            if (singles.contains(track.uri)) {
                container.downloadQueue.stopAndJoin()
                container.downloads.removeSingle(access, track.uri)
                sweepOrphans(access)
                if (container.downloads.isCurrent(access) && container.downloads.pending().isNotEmpty()) {
                    DownloadService.start(getApplication())
                }
            } else if (!canWrite && !container.downloads.isDownloaded(track.uri)) {
                sayNeedsNetwork()
            } else {
                container.downloads.addSingle(access, track)
                DownloadService.start(getApplication())
            }
        }
    }

    /**
     * Deletes the audio nothing claims any more.
     *
     * The only place the two halves meet: the store works out what is orphaned
     * and forgets it, and the engine is what actually unlinks the file and its
     * sidecar. Split so that forgetting an owner can never leave bytes on the
     * phone that nothing in the app can see, which is exactly what happens if
     * the index is pruned without anybody holding the list.
     */
    private suspend fun sweepOrphans(access: dev.lelonio.square.data.AccountLocalDataCoordinator.Access) {
        container.downloadQueue.stopAndJoin()
        container.downloads.pruneOrphans(access, NativeBridge::removeDownload)
        if (container.downloads.isCurrent(access) &&
            (container.downloads.pending().isNotEmpty() || withContext(Dispatchers.IO) { missingExtras() })) {
            DownloadService.start(getApplication())
        }
    }

    /** Picks the queue back up: after a start, and after the listener retries. */
    fun resumeDownloads(retryFailed: Boolean = false) {
        val access = container.accountLocalData.capture() ?: return
        viewModelScope.launch {
            try {
            if (!container.downloads.ready()) return@launch
            container.downloads.reconcile(access)
            // Anything a previous run forgot the owner of but never got round
            // to deleting — an app killed between the two.
            sweepOrphans(access)
            if (retryFailed) container.downloads.retryFailed(access)
            // Something to fetch, or something already fetched that arrived
            // without its cover — a track downloaded by a build of this app
            // that had no extras yet. Both are the queue's work; see
            // DownloadQueue.backfillExtras.
            val owed = container.downloads.pending().isNotEmpty() ||
                withContext(Dispatchers.IO) { missingExtras() }
            if (owed) DownloadService.start(getApplication())
            // Every downloaded playlist read again from the start is no answer to a hole of a few seconds.
            if (freshness.has(PagesFreshness.Part.DOWNLOADS)) return@launch
            syncDownloads(access)
            if (container.accountLocalData.isOnlineCurrent(access)) freshness.arrived(PagesFreshness.Part.DOWNLOADS)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                android.util.Log.w(TAG, "Account downloads unavailable; files retained")
            }
        }
    }

    /** Whether any downloaded track is missing the cover kept beside it. */
    private fun missingExtras(): Boolean =
        container.downloads.filesForExtras().any { uri ->
            val cover = container.downloads.trackOf(uri)?.artworkUrl
            cover != null &&
                dev.lelonio.square.download.DownloadExtras.fileOf(cover, "art") == null
        }

    /**
     * Brings every downloaded playlist back into step with its source.
     *
     * Without this a download is a photograph. A playlist the listener keeps
     * offline goes on being the version it was the day they downloaded it:
     * songs they have added since are not there, songs they have removed still
     * are, and the phone is quietly full of music that is no longer in the
     * list it belongs to.
     *
     * Albums are skipped — a record does not gain tracks — and so is anything
     * that cannot be re-read right now. Failing quietly is the right answer:
     * the copy already on the phone is still perfectly playable, and it will be
     * checked again next time.
     */
    private suspend fun syncDownloads(access: dev.lelonio.square.data.AccountLocalDataCoordinator.Access) {
        if (!container.accountLocalData.isOnlineCurrent(access)) return
        if (container.downloadSettings.offlineMode.value) return

        syncLikedSongs(access)

        val owners = container.downloads.owners.value.keys
            .filter { it.startsWith("spotify:playlist:") }
        if (owners.isEmpty()) return

        var changed = false
        for (uri in owners) {
            // The page open on it reads it anyway, and brings the download with it (followDownload).
            if (uri == _playlist.value.uri) continue
            val refresh = container.downloads.beginOwnerRefresh(access, uri) ?: continue
            val fresh = runCatching { inTurn(uri) { container.activeBackend.songsIn(uri) } }
                .onFailure { android.util.Log.i(TAG, "a downloaded playlist could not be synced: ${it::class.java.simpleName}") }
                .getOrNull()
                ?: continue
            if (container.downloads.refreshOwner(refresh, fresh, container.downloads.labelOf(uri)) ==
                DownloadStore.OwnerRefreshResult.MEMBERSHIP) changed = true
        }

        if (changed) {
            sweepOrphans(access)
            if (container.downloads.pending().isNotEmpty()) {
                DownloadService.start(getApplication())
            }
        }
    }

    /**
     * Keeps the whole of Liked Songs offline, when the listener asked for that.
     *
     * Its own owner rather than a playlist like the rest, because it is not one:
     * there is no snapshot to compare and no list to open, and the answer
     * changes every time a heart is tapped.
     */
    private suspend fun syncLikedSongs(access: dev.lelonio.square.data.AccountLocalDataCoordinator.Access) {
        if (!container.downloads.ready()) return
        container.downloads.read(access) { Unit }
        val wanted = container.downloadSettings.likedChoice.value ?: return
        if (!wanted) {
            val existed = container.downloads.owners.value.containsKey(DownloadStore.LIKED)
            // Also invalidate an in-flight first refresh while no owner exists yet.
            container.downloads.removeOwner(access, DownloadStore.LIKED) { container.downloadSettings.likedChoice.value == false }
            if (existed) sweepOrphans(access)
            return
        }
        if (!container.accountLocalData.isOnlineCurrent(access)) return
        if (container.downloadSettings.offlineMode.value) return
        val refresh = container.downloads.beginOwnerRefresh(access, DownloadStore.LIKED, allowCreate = true,
            consent = { container.downloadSettings.downloadLikedSongs.value }) ?: return
        val collection = runCatching { NativeBridge.collectionUri() }
            .getOrNull()
            ?.takeIf { it.isNotEmpty() }
            ?: return
        container.downloads.read(access) { Unit }
        val songs = runCatching { inTurn(collection) {
            val read = container.likedTracks.beginRead(access)
            container.activeBackend.songsIn(collection).also { container.likedTracks.remember(read, it) }
        } }
            .onFailure { android.util.Log.i(TAG, "liked songs could not be synced: ${describe(it)}") }
            .getOrNull()
            ?: return
        if (!container.downloadSettings.downloadLikedSongs.value) return
        val result = container.downloads.refreshOwner(
            refresh,
            songs,
            DownloadStore.OwnerLabel(name = string(R.string.liked_songs)),
        )
        if (result == DownloadStore.OwnerRefreshResult.MEMBERSHIP) sweepOrphans(access)
    }

    /** Called once the listener has answered the system's permission dialog. */
    fun onLocalPermissionAnswered() {
        val open = _playlist.value
        if (!LocalLibrary.isLocalContext(open.uri)) return
        openLocalFiles(
            CatalogPlaylist(
                uri = open.uri.orEmpty(),
                name = open.name,
                artworkUrl = LocalLibrary.COVER,
            ),
        )
    }

    /**
     * The picture at the top of a page opened by URI alone.
     *
     * The account's own playlists are already in hand, so those cost nothing.
     * Anything else is one request, and a page without a picture is a perfectly
     * good page, so every failure here is silent.
     */
    private suspend fun artworkFor(uri: String, kind: DetailKind): String? {
        (_state.value as? UiState.Ready)?.playlists
            ?.firstOrNull { it.uri == uri }
            ?.artworkUrl
            ?.let { return it }

        val id = uri.substringAfterLast(':')
        if (container.webApi.isReady) {
            val fetched = runCatching {
                when (kind) {
                    DetailKind.ARTIST -> container.api.artist(id).images
                    DetailKind.ALBUM -> container.api.album(id).images
                    DetailKind.PLAYLIST -> container.api.playlist(id).images
                }.firstOrNull()?.url
            }
                .onFailure { android.util.Log.w(TAG, "no cover for $uri: ${describe(it)}") }
                .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }.getOrNull()
            if (fetched != null) return fetched
        }

        // The access point carries the art for the lists Spotify generates,
        // which is where the Web API answers 404.
        if (kind == DetailKind.PLAYLIST) return Catalog.playlistCover(uri)

        // An album's cover is on every one of its tracks, which is the way in
        // when the user has not registered an application of their own.
        if (kind != DetailKind.ALBUM) return null
        val access = container.accountLocalData.capture() ?: return null
        return contextCache[playlistContextCaches.memoryKey(uri, access)]?.tracks?.firstNotNullOfOrNull { it.artworkUrl }
    }

    /**
     * Whether the stored copy of a playlist is still the current one.
     *
     * Spotify changes a playlist's `snapshot_id` whenever its contents do, so
     * this is one request against a dozen. False for anything without a stored
     * stamp — an album, a list read through the access point — which simply
     * means it is refreshed as before, silently, behind what is already shown.
     */
    private suspend fun isUnchanged(uri: String, snapshotId: String?): Boolean {
        if (snapshotId == null) return false
        if (!container.webApi.isReady || !uri.startsWith("spotify:playlist:")) return false
        return runCatching {
            container.api.playlistSnapshot(uri.substringAfterLast(':')).snapshotId == snapshotId
        }
            .onFailure { android.util.Log.w(TAG, "snapshot check failed: ${describe(it)}") }
            .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }.getOrDefault(false)
    }

    val playlistEditFeedback get() = playlistEdits.feedback
    internal val playlistRemovals get() = playlistEdits.removals
    fun dismissPlaylistEditFeedback(id: Long) = playlistEdits.dismiss(id)
    fun playlistEditDestinationChanged() = playlistEdits.destinationChanged()

    /** One selected occurrence, confirmed by the service before removing its row. */
    fun removeFromPlaylist(track: CatalogTrack, index: Int = -1) { playlistEdits.remove(track, index) }

    /** Capture while building the row menu; a later page/account cannot inherit its selection. */
    fun playlistRemovalAction(page: PlaylistState, track: CatalogTrack, index: Int): () -> Unit {
        val remove = playlistEdits.removalAction(page, track, index)
        return { remove(); Unit }
    }

    /** Whether the active source lets the account make and change playlists. */
    val canEditPlaylists: Boolean get() = container.activeBackend.canEditPlaylists

    /** [then] has the playlist this very request made; see [dev.lelonio.square.ui.playlist.PlaylistEdits.create]. */
    fun createPlaylist(name: String, then: (CatalogPlaylist) -> Unit = {}) = playlistEdits.create(name, then)
    fun renamePlaylist(uri: String, name: String) = playlistEdits.rename(uri, name)
    fun deletePlaylist(uri: String) = playlistEdits.delete(uri)

    /** Drops a context from both caches so the next open re-reads it. */
    private fun invalidateContext(uri: String) {
        playlistEntries.invalidate(uri)
        val access = container.accountLocalData.capture() ?: return
        contextCache.remove(playlistContextCaches.memoryKey(uri, access))
        viewModelScope.launch { playlistContextCaches.disk(access).remove(uri, container.accountLocalData, access) }
    }

    /**
     * Resolves a whole playlist or album.
     *
     * Two sources, and which one is used matters more than anything else on this
     * screen. The Web API returns a hundred *complete* tracks per request, so a
     * twelve-hundred-track playlist is a dozen requests. The access point
     * answers with URIs and then charges one round trip per track to turn each
     * into a name — the same playlist is twelve hundred lookups, minutes of
     * waiting, and enough of them get dropped that the total came out different
     * on every open. So the Web API is the path whenever the user has connected
     * their application, and the access point is the fallback for when they have
     * not.
     *
     * @param showProgress publish each page as it arrives. Off when there is a
     *   cached list on screen: a finished list must not be replaced by a
     *   growing one.
     */
    private fun ensurePlaylistRequest(ticket: PlaylistReadTicket) = ticket.ensureCurrent()

    /** The songs of a playlist still arriving, by [PlaylistContextCaches.memoryKey]: left half way, the page has them when it is opened again. */
    private val halfRead = object : LinkedHashMap<String, List<CatalogTrack>>(0, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, List<CatalogTrack>>) = size > HALF_READ
    }

    private fun publishRequestedPlaylist(ticket: PlaylistReadTicket, value: PlaylistState) {
        val key = ticket.access?.takeIf { value.kind != DetailKind.ARTIST }?.let { playlistContextCaches.memoryKey(value.uri.orEmpty(), it) }
        if (key != null && value.tracks.isNotEmpty() && value.error == null && !value.incomplete) {
            if (value.loadingMore) halfRead[key] = value.tracks else halfRead.remove(key)
        }
        ticket.update { current -> mergePlaylist(current, playlistEdits.mergeDetailRead(value, ticket.version)) }
    }

    private suspend fun loadContextInto(
        base: PlaylistState, uri: String, showProgress: Boolean, ticket: PlaylistReadTicket,
        source: dev.lelonio.square.ui.library.CollectionDownloadReads.Read?,
    ) {
        val access = ticket.access
        try {
            ensurePlaylistRequest(ticket)
            val downloadRefresh = access?.let { container.downloads.beginOwnerRefresh(it, uri) }
            val likedRead = access?.takeIf { uri.endsWith(":collection") }?.let { container.likedTracks.beginRead(it) }
            val paged = runCatching { pagedTracks(base, uri, showProgress, ticket) }
                .onFailure {
                    if (it is kotlinx.coroutines.CancellationException) throw it
                    ensurePlaylistRequest(ticket)
                    android.util.Log.w(TAG, "paged read failed: ${describe(it)}")
                }
                .getOrNull()

            var list = paged ?: accessPointTracks(base, uri, showProgress, ticket)
            ensurePlaylistRequest(ticket)
            if (likedRead != null && container.likedTracks.remember(likedRead, list)) {
                // Recheck only a possible removal. Keep the existing page in place while the pages are counted again.
                val check = container.likedTracks.beginRead(likedRead.owner)
                val again = try {
                    pagedTracks(base, uri, showProgress = false, ticket = ticket)
                } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                catch (_: Exception) { null }
                ensurePlaylistRequest(ticket)
                if (again != null && again.whole && again.rows.isNotEmpty()) {
                    container.likedTracks.remember(check, again)
                    list = again
                }
            }
            // A late page must not put a removed song back on screen or disk. Downloads still get the source as read.
            val hearts = likedRead?.let { likedTracks.value }
            // One that is on this phone, and that Spotify could not name this time, is in the list and plays.
            val onThisPhone = list.rows.filter { it.track == null }
                .associate { row -> row.uri to container.downloads.takeIf { it.isDownloaded(row.uri) }?.trackOf(row.uri) }
            val readTracks = TrackList(list.rows.filter { hearts == null || it.uri in hearts }, whole = list.whole)
                .shown { onThisPhone[it] }

            // Keep the names we already have for hearts protected against a stale or incomplete list.
            val tracks = if (hearts == null) readTracks else {
                val listed = list.rows.mapTo(mutableSetOf()) { it.uri }
                list.rows.mapNotNullTo(listed) { it.also }
                val previous = _playlist.value.takeIf { it.uri == uri }?.tracks.orEmpty()
                buildList {
                    val fresh = readTracks.iterator()
                    previous.forEachIndexed { index, track ->
                        if (track.uri in hearts && track.uri !in listed) {
                            while (size < index && fresh.hasNext()) add(fresh.next())
                            add(track)
                        }
                    }
                    while (fresh.hasNext()) add(fresh.next())
                }
            }

            ensurePlaylistRequest(ticket)
            source?.complete(list)
            playlistEdits.leftOut(uri, list.leftOut { onThisPhone[it] }, shown = tracks, all = list.whole)
            publishRequestedPlaylist(ticket, base.copy(tracks = tracks, loadingMore = false))
            if (likedRead != null && list.rows.isEmpty()) return // Keep the last copy through an empty answer.

            // Stamped with the version it was read from, so the next open can ask
            // one question instead of reading it all again. Without a stamp the
            // entry still saves — it just gets refreshed silently every time.
            // With something missing it is not stamped: it would be taken for the list until that changes.
            val snapshotId = if (list.whole && list.rows.none { it.track == null }) snapshotOf(uri) else null
            currentCoroutineContext().ensureActive()
            ensurePlaylistRequest(ticket)
            val cacheAccess = access ?: return
            container.accountLocalData.use(cacheAccess) {
                contextCache[playlistContextCaches.memoryKey(uri, cacheAccess)] = ContextCacheStore.Entry(tracks, snapshotId)
                if (likedRead == null) rememberMembership(uri, tracks, cacheAccess)
            }
            playlistContextCaches.disk(cacheAccess).write(uri, tracks, snapshotId)
            ensurePlaylistRequest(ticket)
            followDownload(uri, list, downloadRefresh)
        } catch (failure: Throwable) {
            source?.fail(failure)
            throw failure
        }
    }

    /**
     * Keeps a downloaded playlist in step with the list that was just read.
     *
     * The other half of [syncDownloads], and the half that matters day to day:
     * opening a playlist is when the app finds out it has changed, so that is
     * when a song added to it should start downloading — rather than at some
     * next launch, which is where the listener would notice the absence first.
     *
     * Does nothing for a playlist nobody asked to keep, which is almost all of
     * them.
     */
    private suspend fun followDownload(uri: String, list: TrackList, refresh: DownloadStore.OwnerRefreshToken?) {
        if (refresh == null) return
        val access = refresh.access
        if (container.downloads.refreshOwner(refresh, list, container.downloads.labelOf(uri)) !=
            DownloadStore.OwnerRefreshResult.MEMBERSHIP) return
        sweepOrphans(access)
        if (container.downloads.pending().isNotEmpty()) {
            DownloadService.start(getApplication())
        }
    }

    /** The playlist's current version stamp, or null if it has none to give. */
    private suspend fun snapshotOf(uri: String): String? {
        if (!container.webApi.isReady || !uri.startsWith("spotify:playlist:")) return null
        return runCatching {
            container.api.playlistSnapshot(uri.substringAfterLast(':')).snapshotId
        }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }.getOrNull()
    }

    /**
     * A playlist or the saved tracks, paged.
     *
     * Spotify's gateway first and the Web API behind it, for both. The gateway
     * is the endpoint the web player itself reads and it answers for anyone
     * logged in, two hundred whole tracks a request; the Web API is metered
     * against an application the listener has to register for themselves, and
     * gives a hundred. So the Web API is what is left when a query hash has
     * been retired, rather than the way in.
     *
     * Null when this is neither of those — an album, a list from the access
     * point — which is the caller's cue to resolve it the other way.
     */
    private suspend fun pagedTracks(
        base: PlaylistState,
        uri: String,
        showProgress: Boolean,
        ticket: PlaylistReadTicket,
    ): TrackList? {
        if (uri.endsWith(":collection")) {
            gatewayTracks(base, showProgress, ticket) { offset ->
                container.gateway.savedTracks(offset)
            }?.let { return it }
            // Nothing else knows this list: the access point refuses the
            // collection as a context, so without the gateway and without a
            // registered application there is no answer to give.
            check(container.webApi.isReady) { string(R.string.liked_songs_failed) }
            return webApiSavedTracks(base, showProgress, ticket)
        }

        if (!uri.startsWith("spotify:playlist:")) return null
        gatewayTracks(base, showProgress, ticket, addresses = { Catalog.contextTrackUris(uri) }) { offset ->
            container.gateway.playlistTracks(uri, offset)
        }?.let { return it }
        if (!container.webApi.isReady) return null
        return webApiPlaylistTracks(base, uri, showProgress, ticket)
    }

    /** The shared gateway reader, with each page published as it lands. */
    private suspend fun gatewayTracks(
        base: PlaylistState,
        showProgress: Boolean,
        ticket: PlaylistReadTicket,
        addresses: (suspend () -> List<String>)? = null,
        page: suspend (offset: Int) -> GatewayPage?,
    ): TrackList? = container.gateway.readAll(
        addresses = addresses,
        onPage = pageShower(base, showProgress, ticket),
        page = page,
    )

    /**
     * A playlist through the listener's own application; see [pagedTracks].
     *
     * Episodes and delisted tracks come back as a null track, and `is_playable` is false for anything the relinking
     * could not find a licensed copy of here. Keeping those would put items in the queue that the engine can only skip:
     * they are rows with no song, which only a download looks at.
     */
    private suspend fun webApiPlaylistTracks(base: PlaylistState, uri: String, showProgress: Boolean, ticket: PlaylistReadTicket): TrackList =
        dev.lelonio.square.backend.readTrackPages(
            checkCurrent = { ensurePlaylistRequest(ticket) },
            onPage = pageShower(base, showProgress, ticket),
            page = { offset -> container.api.playlistTracks(uri.substringAfterLast(':'), limit = WEB_API_PAGE, offset = offset) },
            row = { it.track?.row(it.addedAt) },
        )

    /** Liked Songs through the listener's own application; see [pagedTracks]. */
    private suspend fun webApiSavedTracks(base: PlaylistState, showProgress: Boolean, ticket: PlaylistReadTicket): TrackList =
        dev.lelonio.square.backend.readTrackPages(
            checkCurrent = { ensurePlaylistRequest(ticket) },
            onPage = pageShower(base, showProgress, ticket),
            page = { offset -> container.api.savedTracks(limit = WEB_API_LIBRARY_PAGE, offset = offset) },
            row = { it.track.row(it.addedAt) },
        )

    private fun pageShower(base: PlaylistState, showProgress: Boolean, ticket: PlaylistReadTicket): ((List<CatalogTrack>, Boolean) -> Unit)? =
        if (!showProgress) null
        else { tracks, more -> publishRequestedPlaylist(ticket, base.copy(tracks = tracks, loadingMore = more)) }

    private suspend fun accessPointTracks(
        base: PlaylistState,
        uri: String,
        showProgress: Boolean,
        ticket: PlaylistReadTicket,
    ): TrackList {
        val uris = Catalog.contextTrackUris(uri)
        val batches = uris.chunked(METADATA_BATCH)
        val loaded = mutableListOf<CatalogTrack>()
        batches.forEachIndexed { index, batch ->
            loaded += Catalog.tracks(batch)
            if (showProgress) {
                publishRequestedPlaylist(ticket, base.copy(
                    tracks = loaded.toList(),
                    // Counted in batches, not in tracks: a delisted track
                    // resolves to nothing, so the list is legitimately shorter
                    // than the URIs asked for and comparing the two totals left
                    // "more coming" on forever.
                    loadingMore = index < batches.lastIndex,
                ))
            }
        }
        return TrackList.ofContext(uris, loaded)
    }

    /** Everything an artist page shows, gathered in one go. */
    private data class ArtistPage(
        val tracks: List<CatalogTrack>,
        val albums: List<SearchItem>,
        val singles: List<SearchItem>,
        val appearsOn: List<SearchItem>,
        val playlists: List<SearchItem>,
        val followers: Int,
        val genres: List<String>,
        val latest: dev.lelonio.square.data.ArtistRelease? = null,
        val biography: String = "",
        val monthlyListeners: Int? = null,
        val relatedArtists: List<SearchItem> = emptyList(),
    )

    /**
     * Top tracks, records and the rest of an artist's page.
     *
     * Spotify's own page first (C1): the gateway's `queryArtistOverview`, which
     * the web player reads and which answers anyone signed in through the
     * engine's session, so it needs no application of the listener's own and
     * works with librespot alone. Since March 2026 the Web API no longer gives
     * those applications an artist's top tracks, nor followers, nor which shelf
     * a record belongs on, so it is only the fallback for when the gateway will
     * not answer (a retired query hash). Square `f915b407`, `53e50d63`.
     */
    private suspend fun loadArtist(uri: String, ticket: PlaylistReadTicket): ArtistPage {
        val id = uri.substringAfterLast(':')
        // The gateway goes through the engine. Opened as the app starts, the
        // page would ask before the engine is up and fall to the fallback.
        if (container.spotifySignedIn) withTimeoutOrNull(ENGINE_WAIT_MS) { awaitEngine() }
        val overview = container.gateway.artistOverview(uri)
            ?.let(dev.lelonio.square.data.ArtistOverview::parse)
            ?.takeIf { it.hasContent }
        android.util.Log.i(TAG, "artist $id from the gateway: " + (overview?.let {
            "${it.topTracks.size} songs, ${it.albums.size}/${it.albumsTotal} albums, " +
                "${it.singles.size}/${it.singlesTotal} singles, featured release=${it.latest != null}"
        } ?: "none"))
        if (overview != null) return artistPageFrom(uri, overview, ticket)

        if (!container.webApi.isReady) error(string(R.string.wf_i10_artist_failed))
        return webApiArtistPage(uri, ticket)
    }

    private suspend fun artistPageFrom(
        uri: String,
        overview: dev.lelonio.square.data.ArtistOverview,
        ticket: PlaylistReadTicket,
    ): ArtistPage = coroutineScope {
        val id = uri.substringAfterLast(':')
        // The genres are the Web API's alone, and it still sends them; asked
        // alongside, never waited on for long.
        val genres = async {
            if (!container.webApi.isReady) emptyList()
            else withTimeoutOrNull(WEB_EXTRA_MS) {
                runCatching { container.api.artist(id).genres }
                    .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
                    .getOrNull()
            }.orEmpty()
        }
        // The gateway names a song's record by address and little else; the
        // engine fills in the rest, in the same order.
        val tracks = async {
            val top = overview.topTracks.take(TOP_TRACKS)
            if (top.isEmpty()) return@async top
            val resolved = withTimeoutOrNull(ENRICH_MS) {
                runCatching { Catalog.tracks(top.map { it.uri }) }
                    .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
                    .getOrNull()
            }?.associateBy { it.uri }
            if (resolved == null) top else top.map { song ->
                resolved[song.uri]?.let { full ->
                    full.copy(artworkUrl = full.artworkUrl ?: song.artworkUrl,
                        durationMs = full.durationMs.takeIf { it > 0 } ?: song.durationMs)
                } ?: song
            }
        }
        // One page of each shelf comes with the overview, with the count of
        // the whole; the rest is read as the web player reads its discography
        // pages (Square `658ba2b4`).
        val albums = async { allReleases(uri, "albums", overview.albums, overview.albumsTotal) }
        val singles = async { allReleases(uri, "singles", overview.singles, overview.singlesTotal) }
        val playlists = async {
            overview.playlists.take(ARTIST_PLAYLISTS).ifEmpty {
                if (container.webApi.isReady) artistPlaylists(overview.name) else emptyList()
            }
        }
        // Whether the account follows them comes with the page; asked of the
        // library only when it does not.
        val following = overview.following ?: followsSpotify("artist", id)

        currentCoroutineContext().ensureActive()
        ensurePlaylistRequest(ticket)
        ticket.update { current -> current.copy(
            name = current.name.ifEmpty { overview.name },
            artworkUrl = current.artworkUrl ?: overview.avatarUrl,
            following = following ?: current.following,
        ) }

        val artistAlbums = albums.await()
        val artistSingles = singles.await()
        ArtistPage(
            tracks = tracks.await(),
            albums = (artistAlbums + overview.compilations).toShelf(),
            singles = artistSingles.toShelf(),
            appearsOn = overview.appearsOn.toShelf(byArtist = true),
            playlists = playlists.await(),
            followers = overview.followers ?: 0,
            genres = genres.await(),
            latest = overview.latestOrFromDiscography(artistAlbums, artistSingles),
            biography = overview.biography,
            monthlyListeners = overview.monthlyListeners,
            relatedArtists = overview.relatedArtists,
        )
    }

    /**
     * Every release on one shelf ("albums" or "singles"), where the overview
     * gave only its first page. Stops at a ceiling and a time limit: a page
     * worth drawing is better than a complete one that never arrives.
     */
    private suspend fun allReleases(
        uri: String,
        shelf: String,
        first: List<dev.lelonio.square.data.ArtistRelease>,
        total: Int,
    ): List<dev.lelonio.square.data.ArtistRelease> {
        if (total <= first.size) return first
        val gathered = mutableListOf<dev.lelonio.square.data.ArtistRelease>()
        withTimeoutOrNull(DISCOGRAPHY_MS) {
            var offset = 0
            while (offset < minOf(total, DISCOGRAPHY_MAX)) {
                val raw = container.gateway.artistDiscography(
                    uri, shelf.replaceFirstChar { it.uppercase() }, offset, DISCOGRAPHY_PAGE,
                ) ?: break
                val page = dev.lelonio.square.data.ArtistOverview.parseDiscography(raw, shelf)?.first ?: break
                if (page.isEmpty()) break
                gathered += page
                offset += DISCOGRAPHY_PAGE
            }
        }
        if (gathered.size <= first.size) return first
        val listed = gathered.mapTo(mutableSetOf()) { it.uri }
        return (gathered + first.filter { it.uri !in listed })
            .distinctBy { it.uri }
            .sortedByDescending { it.releaseDate }
    }

    /** A shelf of records as rows; [byArtist] for records that are somebody else's. */
    private fun List<dev.lelonio.square.data.ArtistRelease>.toShelf(byArtist: Boolean = false): List<SearchItem> =
        distinctBy { it.uri }
            .sortedByDescending { it.releaseDate }
            .map { release ->
                val year = release.year.takeIf { it > 0 }?.toString().orEmpty()
                SearchItem(
                    uri = release.uri,
                    title = release.title,
                    subtitle = when {
                        byArtist -> release.artists.ifEmpty { year }
                        release.isEp -> if (year.isEmpty()) "EP" else "EP • $year"
                        else -> year
                    },
                    artworkUrl = release.artworkUrl,
                )
            }

    /**
     * The same page from the Web API, for when the gateway will not answer.
     *
     * Thinner since March 2026: the top tracks are refused to an application
     * in development mode, the follower count is gone, and records no longer
     * say which shelf they are on, so each shelf is asked for on its own. The
     * top tracks then come from the access point, as the engine lists the
     * artist.
     */
    private suspend fun webApiArtistPage(uri: String, ticket: PlaylistReadTicket): ArtistPage = coroutineScope {
        val id = uri.substringAfterLast(':')
        suspend fun <T> quietly(block: suspend () -> T): T? = runCatching { block() }
            .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
            .onFailure { android.util.Log.i(TAG, "artist $id from the Web API: ${describe(it)}") }
            .getOrNull()

        val artist = async { quietly { container.api.artist(id) } }
        val top = async { quietly { container.api.artistTopTracks(id).tracks.map { it.toCatalogTrack() } } }
        suspend fun shelf(groups: String) = quietly { artistAlbumsPaged(id, groups) }.orEmpty()
        val albums = async { shelf("album,compilation") }
        val singles = async { shelf("single") }
        val appearsOn = async { shelf("appears_on") }
        val following = async { followsSpotify("artist", id) }

        val tracks = top.await()?.takeIf { it.isNotEmpty() }
            ?: quietly { Catalog.tracks(Catalog.contextTrackUris(uri).take(TOP_TRACKS)) }.orEmpty()
        val found = artist.await()

        currentCoroutineContext().ensureActive()
        ensurePlaylistRequest(ticket)
        val follows = following.await()
        ticket.update { current -> current.copy(
            name = current.name.ifEmpty { found?.name.orEmpty() },
            artworkUrl = current.artworkUrl ?: found?.images?.firstOrNull()?.url,
            following = follows ?: current.following,
        ) }

        fun rows(records: List<dev.lelonio.square.data.AlbumDto>, byArtist: Boolean = false) = records.mapNotNull { album ->
            dev.lelonio.square.data.ArtistRelease(
                uri = album.uri ?: return@mapNotNull null,
                title = album.name,
                artworkUrl = album.images.firstOrNull()?.url,
                type = "",
                releaseDate = album.releaseDate.orEmpty(),
                trackCount = album.totalTracks,
                artists = album.artists.joinToString(", ") { it.name },
            )
        }
            // The Web API lists one record once per market and edition, with
            // no group to tell them by: the same title, day and length is the
            // same record. Two records that share only a title both stay.
            .distinctBy { "${it.title.lowercase()}|${it.releaseDate}|${it.trackCount}|${it.artists.lowercase()}" }
            .toShelf(byArtist)

        ArtistPage(
            playlists = artistPlaylists(found?.name.orEmpty()),
            tracks = tracks,
            albums = rows(albums.await()),
            singles = rows(singles.await()).map { row ->
                // Without the shelf word, more than one song is what the
                // overview calls an EP too.
                val record = singles.await().firstOrNull { it.uri == row.uri }
                if (record != null && record.totalTracks > 1 && !row.subtitle.startsWith("EP")) {
                    row.copy(subtitle = if (row.subtitle.isEmpty()) "EP" else "EP • ${row.subtitle}")
                } else row
            },
            appearsOn = rows(appearsOn.await(), byArtist = true),
            followers = found?.followers?.total ?: 0,
            genres = found?.genres.orEmpty(),
        )
    }

    /**
     * One shelf of an artist's records from the Web API: fifty a page, or ten
     * when the application is held to the smaller pages Spotify now gives
     * applications in development mode.
     */
    private suspend fun artistAlbumsPaged(id: String, groups: String): List<dev.lelonio.square.data.AlbumDto> =
        try {
            container.api.artistAlbums(id, groups = groups, limit = 50).items
        } catch (refused: retrofit2.HttpException) {
            if (refused.code() != 400) throw refused
            container.api.artistAlbums(id, groups = groups, limit = 10).items
        }

    /**
     * The playlists Spotify built around one artist, by searching for them.
     *
     * The fallback for the overview's own row (ArtistOverview.playlists), which
     * comes with the page and needs nothing else: "This Is" and the rest are
     * ordinary public playlists, and what makes them Spotify's own rather than
     * a stranger's copy is the owner. Named after the artist too, because
     * searching a name returns everything anybody ever titled after them.
     *
     * Ten at most: the most Spotify's search gives an application in
     * development mode since March 2026 (C5).
     */
    private suspend fun artistPlaylists(name: String): List<SearchItem> {
        if (name.isEmpty()) return emptyList()
        val needle = name.lowercase()
        return runCatching {
            container.api.search(
                query = "\"This Is $name\"",
                type = "playlist",
                limit = dev.lelonio.square.data.WEB_SEARCH_LIMIT,
            ).playlists?.items.orEmpty()
                .filterNotNull()
                .filter { it.owner?.id == "spotify" && it.name.lowercase().contains(needle) }
                .map { playlist ->
                    SearchItem(
                        uri = playlist.uri,
                        title = playlist.name,
                        subtitle = playlist.description.orEmpty(),
                        artworkUrl = playlist.images.firstOrNull()?.url,
                    )
                }
                // "This Is" first when it is there: it is the one everybody
                // means by "the artist's playlist".
                .sortedBy { if (it.title.lowercase().startsWith("this is")) 0 else 1 }
                .take(ARTIST_PLAYLISTS)
        }
            .onFailure { android.util.Log.w(TAG, "no playlists for $name: ${describe(it)}") }
            .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }.getOrDefault(emptyList())
    }

    /**
     * Follows or unfollows the artist whose page is open.
     *
     * The button moves first and is put back if Spotify refuses: this is one
     * request over a network, and a control that waits for a round trip before
     * acknowledging a tap feels broken even when it works.
     */
    fun toggleFollowArtist() = viewModelScope.launch {
        val target = _playlist
        withoutNetwork()?.let { return@launch say(it, dev.antigravity.fluidengine.ui.fluid.FluidNotificationTone.Info) }
        val access = container.accountLocalData.captureOnline() ?: return@launch sayFailed()
        val page = target.value
        val uri = page.uri ?: return@launch
        if (page.kind != DetailKind.ARTIST) return@launch
        val was = page.following ?: false
        val id = uri.substringAfterLast(':')

        container.accountLocalData.use(access) { target.value = page.copy(following = !was) }
        // Through Spotify's own library first (C2), so it reaches the account
        // with or without an application of the listener's own; see
        // SpotifyLibraryWrites for the roads after it.
        runCatching { libraryKeeping.set(access, CatalogPlaylist("spotify:artist:$id", page.name, page.artworkUrl), keep = !was) }
            .onFailure {
                android.util.Log.e(TAG, "follow failed: ${chain(it)}", it)
                putBack(access, it) {
                    if (target.value.uri == uri) target.value = target.value.copy(following = was)
                    // Only a refused token is a session to sign back into. A 429
                    // or a 403 used to say "session expired" too, and signing in
                    // again changed nothing (Square `e7effb36`).
                    if ((it as? retrofit2.HttpException)?.code() == 401) {
                        _webApi.value = _webApi.value.copy(expired = true)
                    }
                }
            }
    }

    /**
     * The roads for changing the account's library, in their order (C2, C3);
     * see SpotifyLibraryWrites.
     */
    private fun libraryWrites(
        access: dev.lelonio.square.data.AccountLocalDataCoordinator.Access,
    ): dev.lelonio.square.data.SpotifyLibraryWrites {
        val network = SpotifyNetworkPolicy.capture()
        val theirs = container.accountLocalData.onlyFor(access)
        return dev.lelonio.square.data.SpotifyLibraryWrites(
            gatewayKeep = { uri, keep -> container.gateway.setInLibrary(listOf(uri), keep, theirs) },
            gatewayFollowUser = { name, follow -> container.gateway.followUsers(listOf(name), follow, theirs) },
            rootlist = { uri, keep -> keepInRootlist(access, network, uri, keep) },
            writer = { scopes ->
                dev.lelonio.square.data.accountWriteApi(container.accountLocalData, access,
                    container.webApi.tokens, scopes, network)
            },
            rootlistHas = { uri -> rootlistUris()?.let { uri in it } },
        )
    }

    /**
     * The playlists in the account's rootlist, read whole from the engine; null
     * when it cannot be read. This, not the gateway, is where a kept playlist
     * is (see SpotifyLibraryReads).
     */
    private suspend fun rootlistUris(): List<String>? =
        runCatching { inTurn(LIBRARY) { Catalog.playlists() }.map { it.uri } }
            .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
            .onFailure { android.util.Log.w(TAG, "rootlist not read: ${describe(it)}") }
            .getOrNull()

    /** A playlist into the rootlist or out of it, over the engine; false when it was refused. */
    private suspend fun keepInRootlist(
        access: dev.lelonio.square.data.AccountLocalDataCoordinator.Access,
        network: SpotifyNetworkPolicy.Permit,
        uri: String,
        keep: Boolean,
    ): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            network.dispatchWithAdmission(container.accountLocalData.onlyFor(access), requireNativeScope = true) {
                NativeBridge.setInRootlist(uri, keep)
            }
        }
            .onFailure { android.util.Log.w(TAG, "rootlist refused: ${describe(it)}") }
            .isSuccess
    }

    /**
     * Whether the account follows this artist or person, or keeps this album or
     * playlist; null when nobody will say, which leaves the button off rather
     * than wrong. A playlist is asked of the rootlist and never of the gateway;
     * see SpotifyLibraryReads for the order.
     */
    private suspend fun keptInSpotify(uri: String): Boolean? = dev.lelonio.square.data.SpotifyLibraryReads(
        rootlist = ::rootlistUris,
        gatewayLookup = { uris -> container.gateway.inLibrary(uris) },
        webApiReady = { container.webApi.isReady },
        webContains = { container.api.libraryContains(it) },
        legacy = { kind, id ->
            when (kind) {
                "artist", "user" -> container.api.isFollowing(type = kind, ids = id).firstOrNull()
                "album" -> container.api.albumsAreSaved(id).firstOrNull()
                "playlist" -> container.api.playlistIsFollowed(id, container.api.me().id).firstOrNull()
                else -> null
            }
        },
    ).kept(uri)

    /** [keptInSpotify] for a follow, with the library already on this phone as the last word. */
    private suspend fun followsSpotify(kind: String, id: String): Boolean? {
        val uri = "spotify:$kind:$id"
        return keptInSpotify(uri)
            ?: if (kind == "artist") keptArtists.holds(uri) else null
    }

    private val keptAlbums = dev.lelonio.square.ui.playlist.KeptItems<CatalogPlaylist>({ it.uri })

    /**
     * The albums the account has saved, for the library's own shelf of them.
     *
     * Kept apart from [UiState.Ready.playlists] rather than mixed into it: the
     * rootlist is playlists and nothing else, and a screen that filters by kind
     * needs to be able to say which is which without reading URIs.
     *
     * Null until they have been read.
     */
    val savedAlbums: StateFlow<List<CatalogPlaylist>?> get() = keptAlbums.items
    val savedAlbumsMissing: StateFlow<Boolean> get() = keptAlbums.missing

    private var savedAlbumsJob: Job? = null

    fun loadSavedAlbums(): Job? {
        savedAlbumsJob?.cancel()
        freshness.reading(PagesFreshness.Part.ALBUMS)
        val version = keptAlbums.readVersion()
        // The library as the web player reads it first (C3): it answers anyone
        // signed in, with or without an application of the listener's own.
        val gatewayJob = libraryFromGateway(
            read = { inTurn("albums") { container.gateway.savedAlbums() } },
            publish = { keptAlbums.publish(it, version); albumsRead() },
            fallback = ::loadSavedAlbumsFromWebApi,
            unanswered = keptAlbums::unanswered,
        )
        if (gatewayJob != null) return gatewayJob.also { savedAlbumsJob = it }
        return loadSavedAlbumsFromWebApi()
    }

    /**
     * Reads a list of the library through the gateway, publishes it for the
     * account it was read for, and goes to [fallback] when the gateway will
     * not answer. Null when there is no online account to read for.
     *
     * [fallback] stores the job it starts as the loader's current one
     * (`savedAlbumsJob`, `followedArtistsJob`), so a change of account or of
     * Web API cancels it; and this job waits on it and cancels it when it is
     * cancelled itself, so cancelling the load stops both roads.
     */
    private fun <T> libraryFromGateway(
        read: suspend () -> List<T>?,
        publish: (List<T>) -> Unit,
        fallback: () -> Job?,
        unanswered: () -> Unit,
    ): Job? {
        val access = container.accountLocalData.captureOnline() ?: return null
        val network = runCatching { SpotifyNetworkPolicy.capture() }.getOrNull() ?: return null
        return viewModelScope.launch {
            if (container.spotifySignedIn) withTimeoutOrNull(ENGINE_WAIT_MS) { awaitEngine() }
            val found = runCatching { read() }
                .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
                .getOrNull()
            if (found == null) {
                if (!container.accountLocalData.isOnlineCurrent(access)) return@launch
                val web = fallback() ?: run {
                    runCatching { container.accountLocalData.use(access) { unanswered() } }
                    return@launch
                }
                try {
                    web.join()
                } finally {
                    if (!web.isCompleted) web.cancel()
                }
                return@launch
            }
            runCatching {
                container.accountLocalData.use(access) {
                    network.admit { container.accountLocalData.requireOnline(access); publish(found) }
                }
            }
        }
    }

    private fun albumsRead() {
        freshness.arrived(PagesFreshness.Part.ALBUMS)
        settleDoubts(dev.lelonio.square.ui.components.CollectionKind.ALBUM, keptAlbums::holds)
    }

    private fun artistsRead() {
        freshness.arrived(PagesFreshness.Part.ARTISTS)
        settleDoubts(dev.lelonio.square.ui.components.CollectionKind.ARTIST, keptArtists::holds)
    }

    private fun loadSavedAlbumsFromWebApi(): Job? {
        if (!container.webApi.isReady) return null
        val proof = dev.lelonio.square.auth.I10WebReadProof.capture(container.accountLocalData, container.webApi.tokens)
            ?: return null
        return viewModelScope.launch {
        if (!container.webApi.isReady) return@launch
        val version = keptAlbums.readVersion()
        runCatching {
            val gathered = mutableListOf<CatalogPlaylist>()
            var offset = 0
            // Offset-paged, unlike the artists: walked to the end for the same
            // reason, which is that a first page is not a library.
            while (true) {
                proof.ensureCurrent()
                val page = container.api.savedAlbums(limit = ALBUM_PAGE, offset = offset)
                currentCoroutineContext().ensureActive()
                proof.ensureCurrent()
                gathered += page.items.mapNotNull { saved ->
                    CatalogPlaylist(
                        uri = saved.album.uri ?: return@mapNotNull null,
                        name = saved.album.name,
                        artworkUrl = saved.album.images.firstOrNull()?.url,
                    )
                }
                if (page.items.size < ALBUM_PAGE) break
                offset += ALBUM_PAGE
            }
            gathered
        }
            .onSuccess { value -> proof.publish {
                keptAlbums.publish(value, version); albumsRead() } }
            .onFailure {
                if (it is kotlinx.coroutines.CancellationException) throw it
                android.util.Log.w(TAG, "saved albums unavailable: ${describe(it)}")
            }
        }.also { savedAlbumsJob = it }
    }

    private val keptArtists = dev.lelonio.square.ui.playlist.KeptItems<SearchItem>(
        { it.uri }, ordered = { rows -> rows.sortedBy { it.title.lowercase() } })

    /** The artists this account follows, for the library; null until they have been read. */
    val followedArtists: StateFlow<List<SearchItem>?> get() = keptArtists.items
    val followedArtistsMissing: StateFlow<Boolean> get() = keptArtists.missing

    private var followedArtistsJob: Job? = null

    fun loadFollowedArtists(): Job? {
        followedArtistsJob?.cancel()
        freshness.reading(PagesFreshness.Part.ARTISTS)
        val version = keptArtists.readVersion()
        // The library as the web player reads it first (C2, Square `314ec10a`).
        val gatewayJob = libraryFromGateway(
            read = { inTurn("artists") { container.gateway.followedArtists() }?.sortedBy { it.title.lowercase() } },
            publish = { keptArtists.publish(it, version); artistsRead() },
            fallback = ::loadFollowedArtistsFromWebApi,
            unanswered = keptArtists::unanswered,
        )
        if (gatewayJob != null) return gatewayJob.also { followedArtistsJob = it }
        return loadFollowedArtistsFromWebApi()
    }

    private fun loadFollowedArtistsFromWebApi(): Job? {
        if (!container.webApi.isReady) return null
        val proof = dev.lelonio.square.auth.I10WebReadProof.capture(container.accountLocalData, container.webApi.tokens)
            ?: return null
        return viewModelScope.launch {
        if (!container.webApi.isReady) return@launch
        val version = keptArtists.readVersion()
        runCatching {
            val gathered = mutableListOf<SearchItem>()
            var after: String? = null
            // Cursor-paged, and an account can follow hundreds: walk it to the
            // end rather than showing the first page and calling it the list.
            while (true) {
                proof.ensureCurrent()
                val page = container.api.followedArtists(after = after).artists
                currentCoroutineContext().ensureActive()
                proof.ensureCurrent()
                gathered += page.items.mapNotNull { artist ->
                    SearchItem(
                        uri = artist.uri ?: return@mapNotNull null,
                        title = artist.name,
                        subtitle = "",
                        artworkUrl = artist.images.firstOrNull()?.url,
                    )
                }
                after = page.cursors?.after?.takeIf { page.items.isNotEmpty() } ?: break
            }
            gathered.sortedBy { it.title.lowercase() }
        }
            .onSuccess { value -> proof.publish {
                keptArtists.publish(value, version); artistsRead() } }
            .onFailure {
                if (it is kotlinx.coroutines.CancellationException) throw it
                proof.ensureCurrent()
                android.util.Log.w(TAG, "followed artists unavailable: ${describe(it)}")
                // 403 here has one cause: an application connected before the
                // follow permissions were asked for. The token is valid and
                // will never be allowed to read this, so the way out is the
                // same one an expired session takes — sign in again, once.
                if (describe(it).contains("403")) {
                    proof.publish { _webApi.value = _webApi.value.copy(expired = true) }
                }
            }
        }.also { followedArtistsJob = it }
    }

    private fun kindOf(uri: String): DetailKind = when {
        uri.startsWith("spotify:artist:") -> DetailKind.ARTIST
        uri.startsWith("spotify:album:") -> DetailKind.ALBUM
        else -> DetailKind.PLAYLIST
    }

    /**
     * Waits for the native session to finish authenticating.
     *
     * Every catalogue call fails outright without it, so polling here is what
     * stops a cold start from showing a spurious error. Polling rather than a
     * callback because readiness lives behind a JNI boolean.
     */
    private suspend fun awaitEngine(): Boolean {
        if (container.downloadSettings.offlineMode.value) return false
        // An engine that came up with no session is not one that is still
        // coming up. Waiting the full timeout and then rebuilding would be two
        // handshakes against the same missing network, and the listener would
        // watch a spinner for both of them before being shown a library that
        // was ready the whole time.
        if (engineIsOffline()) return false
        if (pollEngine()) return true
        if (engineIsOffline()) return false
        if (!container.spotifySignedIn) return false
        // Not unreachable: displaced.
        //
        // Another client taking the account's session leaves this one holding a
        // session that is valid to look at and dead to use, and the app used to
        // report that as "could not reach Spotify" — a network problem, with a
        // retry button that did the same nothing again. The session cannot be
        // revived, so the engine builds another one; that is the same repair a
        // transport command triggers, brought forward to where the failure is
        // actually noticed. Nothing is playing here or the wait would not have
        // failed, so there is no sound to interrupt.
        android.util.Log.i(TAG, "engine did not answer, asking for a new session")
        withContext(Dispatchers.IO) {
            runCatching { SpotifyNetworkPolicy.capture().dispatch { NativeBridge.reconnect(force = true) } }
                .onFailure { android.util.Log.w(TAG, "session not asked for: ${describe(it)}") }
        }
        return pollEngine()
    }

    private suspend fun pollEngine(): Boolean = withTimeoutOrNull(ENGINE_TIMEOUT_MS) {
        while (!NativeBridge.isConnected) {
            if (container.downloadSettings.offlineMode.value) return@withTimeoutOrNull false
            // The service clears the session when Spotify rejects it. Without
            // this check the UI would sit on "connecting" for the full timeout
            // and then report a connection problem, when the real answer is
            // that the user has to log in again.
            if (!container.spotifySignedIn) return@withTimeoutOrNull false
            // The engine answered while this was waiting, and the answer was
            // "there is no session". Nothing to go on waiting for.
            if (engineIsOffline()) return@withTimeoutOrNull false
            delay(POLL_INTERVAL_MS)
        }
        !container.downloadSettings.offlineMode.value
    } ?: false

    /**
     * Whether the engine has given up on a session for now.
     *
     * Not merely "no session yet": the first handshake runs in the background
     * and takes a moment, and that moment is what the poll above is for. This
     * is the engine having tried and failed, after which the library is served
     * from what is on the phone until a network comes back.
     */
    private fun engineIsOffline(): Boolean =
        runCatching { NativeBridge.isOffline && !NativeBridge.isConnecting }.getOrDefault(false)

    /** Full `Class: message` chain, for the log. */
    /**
     * What to say when the account's own library refuses a write.
     *
     * Only Liked Songs reaches this now: adding to a playlist goes through the
     * access point, where none of this can happen. `PUT /v1/me/tracks` still
     * goes through whichever application the listener registered, and a
     * registration in Development Mode — which every individual's is — can be
     * refused it outright, with a 403 whose whole message is "Forbidden".
     *
     * Two things can produce that, and they call for opposite things from the
     * reader. The default is "reconnect", because it is the one they can act on.
     */
    private fun whyForbidden(said: String?): String {
        val granted = container.webApi.tokens.granted
        android.util.Log.w(TAG, "library write forbidden: said=$said granted=$granted")
        return string(R.string.add_failed_permission)
    }


    /**
     * What the server said, as opposed to what Retrofit made of it.
     *
     * An `HttpException` carries the status and nothing else; the sentence
     * explaining it is in the body, which is read once and then gone. Worth the
     * few lines: "Insufficient client scope" and "You cannot add tracks to a
     * playlist you don't own" arrive as the same exception.
     */
    private fun spotifySays(error: Throwable): String? = runCatching {
        val response = (error as? retrofit2.HttpException)?.response()
        val body = response?.errorBody()?.string()
        android.util.Log.w(
            TAG,
            "raw 403: body=<$body> headers=${response?.headers()}" +
                " request=${response?.raw()?.request?.headers}",
        )
        org.json.JSONObject(body.orEmpty()).optJSONObject("error")?.optString("message")
            ?.takeIf(String::isNotBlank)
            ?: body?.takeIf(String::isNotBlank)
    }.getOrNull()

    private fun chain(error: Throwable): String =
        generateSequence(error, Throwable::cause)
            .joinToString(" <- ") { "${it::class.java.name}: ${it.message}" }

    /**
     * A message worth putting on screen. `Throwable.message` alone is often null
     * or an empty wrapper, which is how "unknown error" screens happen.
     */
    private fun describe(error: Throwable): String {
        val parts = generateSequence(error, Throwable::cause)
            .mapNotNull { it.message?.takeIf(String::isNotBlank) }
            .toList()
        return parts.firstOrNull() ?: error::class.java.simpleName
    }

    private val _legacyDownloadChoice = MutableStateFlow<DownloadStore.LegacyAssignment?>(null)
    val legacyDownloadChoice = _legacyDownloadChoice.asStateFlow()
    private val _legacyDownloadError = MutableStateFlow<String?>(null)
    val legacyDownloadError = _legacyDownloadError.asStateFlow()

    // Observer callbacks can run on the credential watcher thread. Only thread-safe
    // cancellation and StateFlow projection changes belong here; UI request tickets
    // are invalidated by the main-thread collector below.
    private val localDataTransitions = AccountAccessTransitions(container.accountLocalData)
    private val localDataObservation = localDataTransitions.observe { observed, answered ->
        // The network going makes a new access of the same account, and so does its coming back: what is on
        // screen is still that account's, and stays (B-02). Only what was being read is over.
        val same = pagesOf.still(observed)
        if (!same) _otherAccount.value = null
        _addToPlaylist.update { shown -> dev.lelonio.square.ui.library.revokeCollectionPicker(
            shown, observed?.requestSession, string(R.string.wf_root_collection_unconfirmed)) }
        // L5: a batch belongs to the account it was started for.
        container.collectionBatch.revoke(observed?.requestSession)
        if (!answered) {
            savedAlbumsJob?.cancel()
            followedArtistsJob?.cancel()
        }
        if (!answered && !same) {
            keptAlbums.clear()
            keptArtists.clear()
        }
        _webApi.value = _webApi.value.copy(connected = container.webApi.isReady,
            connecting = false, error = webApiIdentityMessage())
        // A change made on the main thread reaches the collector below before it reaches
        // this: the StateFlow resumes it inline, so the Home load for this very access is
        // already running. Cancelling it here left the page on "Connecting" after an online
        // verification, with nothing to ask again. What the collector started stays; what
        // the previous access owned is revoked either way.
        if (!answered) {
            listOf(feedJob, homeShelvesJob, radioJob).forEach { it?.cancel() }
            _radioRequest.value = I07LatestRequest.State()
            inFlight?.cancel()
            if (!same) _legacyDownloadChoice.value = null
            _legacyDownloadError.value = null
        }
        if (!answered && !same) {
            _feed.value = FeedState()
            _homeShelves.value = emptyList()
            _state.value = UiState.Connecting
        }
        if (!answered || !same) listOf(searchJob, playlistJob).forEach { it?.cancel() }
        if (!same) {
            _search.value = SearchState()
            revokePlaylistEntries()
        }
        _artistDownload.value = null
        _downloadRemoval.value = null
    }

    private val controllerLikes = container.likedTracks.observeControllers { owner, uri, liked ->
        viewModelScope.launch {
            if (container.accountLocalData.capture()?.binding == owner.binding && container.likedTracks.cached(uri) == liked) {
                likedListChanged(uri, liked)
            }
        }
    }

    private val manualNetworkObservation = SpotifyNetworkPolicy.observe { offline ->
        if (offline) listOf(inFlight, searchJob, playlistJob, feedJob, homeShelvesJob, radioJob, videoLookup, devicesJob)
            .forEach { it?.cancel() }
    }

    init {
        viewModelScope.launch {
            likedTracks.collect { saved ->
                _addToPlaylist.update { sheet ->
                    val uri = sheet.trackUri
                    if (uri == null) sheet else sheet.copy(liked = uri in saved)
                }
            }
        }
        viewModelScope.launch {
            container.accountLocalData.access.collect { access -> if (access != null) lookAgainAtLikes() }
        }
        viewModelScope.launch {
            SpotifyNetworkPolicy.manual.collect { offline ->
                if (offline) {
                    feedRequests.unavailable(I07FeedAvailability.OFFLINE)
                    homeShelfRequests.invalidate()
                    cancelRadio()
                    playlistRequests.invalidate()
                    searchRequests.invalidate()
                    settleOpenPage()
                    onSearchQuery(_search.value.query)
                }
            }
        }
        viewModelScope.launch {
            localDataTransitions.collect { access ->
                if (answeredFor.still(access)) {
                    sameAccountAgain(access)
                    return@collect
                }
                freshness.forget()
                // What was written before is another sign-in's, or has just been thrown away.
                lastKept = null
                coversJob?.cancel()
                coversToAsk = emptySet()
                timesFailed = 0
                askingAgain?.cancel()
                owed = null
                halfRead.clear()
                doubted.clear()
                invalidateWebPersonalData()
                _webApi.value = _webApi.value.copy(connected = container.webApi.isReady,
                    connecting = false, error = webApiIdentityMessage())
                invalidateDiscoveryRequests()
                searchRequests.invalidate()
                playlistRequests.invalidate()
                searchAccess = null
                contextCache.clear()
                membershipSeeded = false
                likedCopyTrustedUntil = 0L
                likedBatch?.cancel()
                likedPending.clear()
                _search.value = SearchState()
                _artistDownload.value = null
                _downloadRemoval.value = null
                _legacyDownloadChoice.value = null
                _legacyDownloadError.value = null
                inFlight?.cancel()
                inFlight = null
                if (access != null) {
                    // Whatever another account left on this phone, however it went.
                    container.keptPages.forget(except = access.namespace)
                    connectionChanged()
                    resumeDownloads()
                    askLegacyDownloads()
                } else {
                    forgetIfNobodyIsIn()
                    connectionChanged()
                    // What 2.0 left is looked at now, with nobody in, and not when somebody comes.
                    viewModelScope.launch { container.downloads.ready() }
                }
            }
        }
        keepPages()
        viewModelScope.launch { container.downloads.unreadable.collect { if (it) sayDownloadsUnreadable() } }
        viewModelScope.launch { container.downloads.found.collect { if (it > 0) sayDownloadsFound() } }
        viewModelScope.launch {
            // A watch request can repair the index before a screen or even an account is present.
            val downloads = container.downloads
            downloads.recovery.collectLatest { notice ->
                if (notice == null) return@collectLatest
                val message = when (notice.kind) {
                    DownloadStore.Recovery.REBUILT -> R.string.download_index_rebuilt
                    DownloadStore.Recovery.HIDDEN_SONGS -> R.string.download_index_hidden_songs
                }
                AppNotices.sayOnReturn(getApplication(), string(message)) { downloads.recovery.value == notice }
                downloads.acknowledgeRecovery(notice)
            }
        }
        viewModelScope.launch {
            // The engine takes up to a minute to find out that the network is gone, and Android knows at once. Going
            // from one network to another is not being without.
            presence.map { it != NetworkPresence.NONE }.distinctUntilChanged().drop(1).collectLatest { there ->
                if (!there) {
                    delay(NO_NETWORK_AFTER_MS)
                    settleOpenPage()
                }
                connectionChanged()
            }
        }
        viewModelScope.launch {
            // Nothing on screen but a sentence about the network: it follows the network.
            network.drop(1).collect { if (_state.value is UiState.Failed && !canAsk) connectionChanged() }
        }
    }

    /**
     * The network went, or came back, for the account that was already in. Nothing on screen is touched: what was
     * being read is over, and [connectionChanged] sees to the rest.
     */
    private fun sameAccountAgain(access: dev.lelonio.square.data.AccountLocalDataCoordinator.Access?) {
        listOf(savedAlbumsJob, followedArtistsJob, feedJob, homeShelvesJob, playlistJob, searchJob).forEach { it?.cancel() }
        _webApi.value = _webApi.value.copy(connected = container.webApi.isReady, connecting = false, error = webApiIdentityMessage())
        cancelRadio()
        playlistRequests.invalidate()
        _artistDownload.value = null
        _downloadRemoval.value = null
        // Results on screen stay there; a search that was still looking is asked again of whoever can answer now.
        if (_search.value.loading) onSearchQuery(_search.value.query) else if (searchAccess != null) searchAccess = access
        if (canAsk) recoverUnfinishedPage() else {
            feedRequests.unavailable(I07FeedAvailability.OFFLINE)
            settleOpenPage()
        }
        connectionChanged()
        resumeDownloads()
        askLegacyDownloads()
    }

    /** The page whose songs were still coming when the session changed under them. */
    private fun recoverUnfinishedPage() { if (playlistEntries.unfinished) playlistSelection.awaitAvailability() }

    override fun onCleared() {
        controllerLikes.close()
        localDataObservation.close()
        manualNetworkObservation.close()
        super.onCleared()
    }

    /** @param again it is them asking, from the Settings: «Later» said before does not count. */
    fun askLegacyDownloads(again: Boolean = false) {
        val access = container.accountLocalData.capture() ?: return
        // Already on screen, and the answer is still good: the network going and coming back is not another question.
        if (_legacyDownloadChoice.value?.let(container.downloads::stillAsked) == true) return
        viewModelScope.launch {
            try {
                val choice = container.downloads.beginLegacyAssignment(access, again)
                container.downloads.read(access) { _legacyDownloadChoice.value = choice }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                android.util.Log.w(TAG, "Legacy assignment unavailable; files retained", failure)
            }
        }
    }

    /** «Later», with its button or with a tap beside: it is asked once, and the Settings have it from then on. */
    fun postponeLegacyDownloads(choice: DownloadStore.LegacyAssignment) {
        _legacyDownloadChoice.value = null
        _legacyDownloadError.value = null
        viewModelScope.launch {
            try { container.downloads.postponeLegacyAssignment(choice) }
            catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (failure: Exception) { android.util.Log.w(TAG, "«Later» not kept", failure) }
        }
    }

    /** The account by the name its owner knows; null when no name was ever read, and never its code. */
    fun legacyRecipientName(choice: DownloadStore.LegacyAssignment): String? {
        val kept = container.getSharedPreferences("account_profiles_v1", android.content.Context.MODE_PRIVATE)
            .getString("name:${choice.access.namespace}", null)
        return listOf((_state.value as? UiState.Ready)?.displayName, kept)
            .firstNotNullOfOrNull { profileName(it, choice.recipient).ifBlank { null } }
    }
    fun confirmLegacyDownloads(choice: DownloadStore.LegacyAssignment) {
        viewModelScope.launch {
            try {
                container.downloads.confirmLegacyAssignment(choice)
                _legacyDownloadChoice.value = null
                _legacyDownloadError.value = null
                // With no network the page was drawn without them.
                connectionChanged()
                resumeDownloads()
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                // A revoked confirmation is discarded; the new account must receive a new choice.
                throw cancelled
            } catch (failure: Exception) {
                if (container.downloads.stillAsked(choice)) {
                    _legacyDownloadError.value = string(R.string.legacy_downloads_failed)
                }
            }
        }
    }

    private companion object {
        /** How soon a like nobody answered for is asked about again, how late at the most, and how many times. */
        const val LIKE_RECHECK_MS = 2_000L
        const val LIKE_RECHECK_MOST_MS = 60_000L
        const val LIKE_RECHECKS = 30

        /** The «add» sheet of a song that is added with no sheet: none has this number. */
        const val NO_SHEET = -1L

        const val TAG = "SquareUi"

        /**
         * What one downloaded song weighs, near enough to warn with.
         *
         * Measured across a mixed playlist at Ogg Vorbis 320: files ran from
         * five to nine megabytes and averaged a little over seven. The number
         * exists to tell four gigabytes from four hundred megabytes, which any
         * honest average does; a precise one would mean fetching the size of
         * every file before asking the question.
         */
        const val TYPICAL_TRACK_BYTES = 7_300_000L

        /** Artists asked for new records on the home page; one request each. */
        const val FRESH_ARTISTS = 6

        /** A page of saved albums; the API's own maximum. */
        const val ALBUM_PAGE = 50

        /** How long a home row gets before it stops being worth scrolling. */
        const val FEED_ROW = 12

        /** The songs of the home's "on repeat" and "all time" rows, as the Web API gave them. */
        const val TOP_TRACKS_ROW = 20

        const val ENGINE_TIMEOUT_MS = 30_000L
        const val POLL_INTERVAL_MS = 250L

        /** The account's rootlist, for [inTurn]: the Library reads it, and so does whoever asks if a playlist is in it. */
        const val LIBRARY = "library"

        /** Nothing has changed on screen for this long: then what is there is written down. */
        const val KEEP_PAGES_AFTER_MS = 1_000L
        const val KEEP_PAGES_WITHIN_MS = 3_000L

        /** Longer than it takes to leave the Wi-Fi for the mobile network. */
        const val NO_NETWORK_AFTER_MS = 1_000L

        /** Playlists whose first songs are kept in mind, for coming back to them. */
        const val HALF_READ = 5

        /** Between a reading that failed, with the session alive, and the next: doubled each time, up to the most. */
        const val ASK_AGAIN_MS = 30_000L
        const val ASK_AGAIN_MOST_MS = 300_000L

        /** librespot's volume scale, which is the one the cluster speaks. */
        const val MAX_VOLUME = 65_535

        /** Each track is its own access-point round trip. */
        /** Tracks resolved per access-point round trip; see loadContextInto. */
        const val METADATA_BATCH = 100

        /** The Web API's own maximum page size for playlist tracks. */
        const val WEB_API_PAGE = 100

        /**
         * And what the account's own lists take, which is half that: `me/tracks`
         * answers 400 to anything larger rather than an empty page.
         */
        const val WEB_API_LIBRARY_PAGE = 50

        /**
         * How long the copy of Liked Songs on disk answers for the whole list.
         *
         * Long enough that a listening session costs nothing, short enough
         * that a track saved on another device is not denied all day.
         */
        const val LIKED_TRUSTED_MS = dev.lelonio.square.data.LikedTracks.TRUSTED_MS

        /** How long a question about a track waits for the next one. */
        const val LIKED_BATCH_WAIT_MS = 400L

        /** How many track lists to keep resolved; see contextCache. */
        const val CONTEXT_CACHE_SIZE = 8

        const val SEARCH_DEBOUNCE_MS = 350L

        /** Spotify acknowledges a transfer before it has taken effect. */
        const val TRANSFER_SETTLE_MS = 700L

        /** How long an artist page waits for the engine before its first road. */
        const val ENGINE_WAIT_MS = 8_000L

        /** The ten songs the artist page has always shown, as Spotify's own page does. */
        const val TOP_TRACKS = 10

        /** And at most this many of the playlists built around them. */
        const val ARTIST_PLAYLISTS = 10

        /** What the engine gets to fill in the top songs, and the Web API the genres. */
        const val ENRICH_MS = 3_000L
        const val WEB_EXTRA_MS = 3_000L

        /** A shelf of records past its first page: page size, ceiling, time limit. */
        const val DISCOGRAPHY_PAGE = 50
        const val DISCOGRAPHY_MAX = 300
        const val DISCOGRAPHY_MS = 6_000L
    }
}

/** Old profile caches used the account ID itself as a missing name. */
internal fun profileName(name: String?, accountId: String): String =
    name.orEmpty().trim().takeUnless { it.equals(accountId, ignoreCase = true) }.orEmpty()

internal suspend fun waitForProfileConnection(
    signedIn: Boolean,
    manual: Boolean,
    offline: Boolean,
    onConnecting: () -> Unit,
) {
    if (!signedIn || manual || offline) return
    onConnecting()
    delay(1_500)
}

/** Both the cached row and the network response belong to this playlist request's account. */
internal fun playlistOwnedBy(owner: String?, accountId: String): Boolean? =
    if (owner.isNullOrBlank() || accountId.isBlank()) null else owner == accountId

/** The profile is not there (404, 400): the link. Anything else is the way to Spotify (F-16). */
internal fun addFriendFailure(failure: Throwable): MainViewModel.AddFriend =
    if ((failure as? retrofit2.HttpException)?.code() in listOf(400, 404)) MainViewModel.AddFriend.FAILED
    else MainViewModel.AddFriend.ERROR

/** Whether the watch already has songs of [uri]: letting it go deletes them, so it is asked first (G3-04). */
internal fun holdsFiles(watch: dev.pampa.fluidify.wear.protocol.WatchDownloads?, uri: String): Boolean =
    (watch?.owners?.firstOrNull { it.uri == uri }?.done ?: 0) > 0
