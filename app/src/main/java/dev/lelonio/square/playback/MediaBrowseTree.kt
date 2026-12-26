package dev.lelonio.square.playback

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dev.lelonio.square.R
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.data.Catalog
import dev.lelonio.square.data.AccountLocalDataCoordinator.Access
import dev.lelonio.square.data.AccountRequestCache
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.RemoteConnect
import dev.lelonio.square.ui.EXTRA_CONTEXT_LABEL
import dev.lelonio.square.ui.EXTRA_CONTEXT_ORDERED
import dev.lelonio.square.ui.EXTRA_CONTEXT_URI
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Account library boundary; the production adapter uses the application's current store. */
internal interface SessionLikedTracks {
    suspend fun isLiked(uri: String): Boolean?
    suspend fun set(uri: String, liked: Boolean)
}

/**
 * The browse tree Android Auto (and any other `MediaBrowser`) reads.
 *
 * Auto never draws the app's own UI: it asks the session for a root, walks the
 * children it answers with, and plays whatever item is tapped. So everything
 * the car can reach has to exist here rather than in Compose.
 *
 * Two things make this more than a listing:
 *
 * - **The engine may not be running.** The car can bind the service with the
 *   app never having been opened, so every read waits for the native session to
 *   finish connecting instead of answering with an empty shelf.
 * - **A tapped track is not a queue.** Auto sends back exactly the one item it
 *   was given, which would play a single song and stop. The id of every track
 *   carries the node it was listed under, and [onSetMediaItems] expands it back
 *   into the whole playlist positioned at that track — which is what tapping
 *   the third song in a playlist means everywhere else.
 */
@UnstableApi
class MediaBrowseTree private constructor(
    private val context: Context,
    private val scope: CoroutineScope,
    /**
     * Puts the right player behind the session for a queue about to be set.
     *
     * The service's own, passed in rather than reached for: this class is the
     * one place every queue goes through, whoever set it — the app, the car,
     * an assistant — and the music on the phone plays through a different
     * player than either streaming service. See PlaybackService.ensurePlayerFor.
     */
    private val ensurePlayerFor: suspend (String?) -> Unit,
    /** Asked for every time: the language changes while the service goes on (N-7). */
    private val words: () -> Context,
    private val likes: () -> SessionLikedTracks?,
    private val localAccounts: dev.lelonio.square.data.AccountLocalDataCoordinator? = null,
    private val ingressTracks: (suspend (Access, String) -> List<CatalogTrack>)? = null,
    private val ingressDownloaded: ((String) -> Boolean)? = null,
) : MediaLibrarySession.Callback {

    constructor(
        context: Context,
        scope: CoroutineScope,
        ensurePlayerFor: suspend (String?) -> Unit = {},
    ) : this(context, scope, ensurePlayerFor,
        { (context.applicationContext as SquareApplication).let { it.language.wrap(it) } },
        {
            val application = context.applicationContext as SquareApplication
            val access = application.accountLocalData.captureOnline()
            access?.let { original -> object : SessionLikedTracks {
                override suspend fun isLiked(uri: String): Boolean? {
                    application.accountLocalData.requireOnline(original)
                    val answer = application.likedTracks.isLiked(uri)
                    application.accountLocalData.requireOnline(original)
                    return answer
                }
                override suspend fun set(uri: String, liked: Boolean) {
                    application.accountLocalData.requireOnline(original)
                    application.likedTracks.set(uri, liked)
                    application.accountLocalData.requireOnline(original)
                }
            } }
        },
    )

    /** Same callbacks and dispatch, with a recording account-library sink for host tests. */
    internal constructor(context: Context, scope: CoroutineScope, likes: SessionLikedTracks) :
        this(context, scope, {}, { context }, { likes })

    internal constructor(context: Context, scope: CoroutineScope, likes: SessionLikedTracks,
        accounts: dev.lelonio.square.data.AccountLocalDataCoordinator,
        ensurePlayerFor: suspend (String?) -> Unit = {},
        downloaded: ((String) -> Boolean)? = null,
        tracksForNode: (suspend (Access, String) -> List<CatalogTrack>)? = null) :
        this(context, scope, ensurePlayerFor, { context }, { likes }, accounts, tracksForNode, downloaded)

    private val strings get() = words()
    private val app by lazy { context.applicationContext as SquareApplication }
    private val accounts get() = localAccounts ?: app.accountLocalData
    private fun <T> accountFuture(
        validateAtCompletion: Boolean = true,
        block: suspend (Access) -> T,
    ): ListenableFuture<T> {
        val access = accounts.capture() ?: return nobodyIsIn()
        val result = com.google.common.util.concurrent.SettableFuture.create<T>()
        val job = scope.launch {
            try {
                val value = block(current(access))
                if (validateAtCompletion) accounts.use(current(access)) { result.set(value) }
                else result.set(value)
            } catch (failure: Exception) { result.setException(failure) }
        }
        job.invokeOnCompletion { failure -> if (failure != null && !result.isDone) result.setException(failure) }
        result.addListener({ if (result.isCancelled) job.cancel() },
            com.google.common.util.concurrent.MoreExecutors.directExecutor())
        return result
    }
    private fun <T> nobodyIsIn(): ListenableFuture<T> = Futures.immediateFailedFuture(
        kotlinx.coroutines.CancellationException("No configured Spotify local authority"))

    /**
     * [access] as it is now. Spotify confirming whose it is puts another in its place in the middle of a request, for
     * the same account and with the same session; anything else that changes ends the request here.
     */
    private fun current(access: Access): Access = accounts.captureRequest(access.requestSession)
        ?: throw kotlinx.coroutines.CancellationException("Spotify local account changed")

    private fun scoped(access: Access, id: String) = "sq/account/${access.requestSession}/$id"
    private fun unscoped(access: Access, id: String): String {
        accounts.use(current(access)) { Unit }
        val prefix = "sq/account/${access.requestSession}/"
        if (!id.startsWith(prefix)) throw kotlinx.coroutines.CancellationException("Stale browse request")
        return id.removePrefix(prefix)
    }

    /** Track lists already resolved, keyed by the node they were listed under. */
    private val trackCache by lazy { AccountRequestCache<List<CatalogTrack>>(accounts) }

    /** Playlist names, so a queue built from the car is labelled like one built in the app. */
    private val nodeLabels by lazy { AccountRequestCache<String>(accounts) }

    /** One catalogue read at a time: the car fires children requests in parallel. */
    private val lock = Mutex()

    /** Invalidates a slow expansion/addition when a later queue selection has arrived. */
    private var playbackSelectionRevision by QueueSelection::revision
    private val playbackRouting = Mutex()

    /** The queue as it was left, for the phone to resume without the app open. */
    private val playbackStore = dev.lelonio.square.data.PlaybackStore(context)

    /**
     * The buttons the car and the shade draw beside play and skip.
     *
     * Android Auto shows the transport it knows about and nothing else: shuffle
     * and repeat are the player's own modes, and a session that does not offer
     * them as commands simply has no way to say so. The phone's notification has
     * room for two as well, and has the same two.
     *
     * The icons say what pressing will show, not what pressing does: this is
     * how every other player behaves, and the alternative is a control whose
     * picture disagrees with the thing it is describing.
     */
    fun layoutFor(player: androidx.media3.common.Player): ImmutableList<CommandButton> =
        ImmutableList.of(
            CommandButton.Builder(
                if (player.shuffleModeEnabled) {
                    CommandButton.ICON_SHUFFLE_ON
                } else {
                    CommandButton.ICON_SHUFFLE_OFF
                },
            )
                .setSessionCommand(SessionCommand(CMD_SHUFFLE, Bundle.EMPTY))
                .setDisplayName(strings.getString(R.string.shuffle))
                .build(),
            // Repeat, for the shade as for the car: the player's own pair, as Alessio chose on 21/12. It
            // used to be Radio in the shade, which answered nothing with a file of the phone or without a
            // network (G2-26), and which the first press of Shuffle turned into Repeat anyway (G2-25).
            // CMD_RADIO is still a command of the session; it is only no longer a button here.
            CommandButton.Builder(
                when (player.repeatMode) {
                    androidx.media3.common.Player.REPEAT_MODE_ONE ->
                        CommandButton.ICON_REPEAT_ONE
                    androidx.media3.common.Player.REPEAT_MODE_ALL ->
                        CommandButton.ICON_REPEAT_ALL
                    else -> CommandButton.ICON_REPEAT_OFF
                },
            )
                .setSessionCommand(SessionCommand(CMD_REPEAT, Bundle.EMPTY))
                // With what it is set to: three states, and the name is all TalkBack has of the icon.
                .setDisplayName(strings.getString(R.string.repeat) + ": " + strings.getString(
                    when (player.repeatMode) {
                        androidx.media3.common.Player.REPEAT_MODE_ONE -> R.string.repeat_state_one
                        androidx.media3.common.Player.REPEAT_MODE_ALL -> R.string.repeat_state_all
                        else -> R.string.repeat_state_off
                    },
                ))
                .build(),
        )

    override fun onConnect(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
    ): MediaSession.ConnectionResult {
        val connection = MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
        if (!canControl(session, controller)) {
            return connection
                .setAvailableSessionCommands(MediaSession.ConnectionResult.DEFAULT_UNTRUSTED_SESSION_COMMANDS)
                .build()
        }
        val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS
            .buildUpon()
            .add(SessionCommand(CMD_SHUFFLE, Bundle.EMPTY))
            .add(SessionCommand(CMD_REPEAT, Bundle.EMPTY))
            .add(SessionCommand(CMD_RADIO, Bundle.EMPTY))
            .apply {
                if (controller.uid == android.os.Process.myUid()) {
                    add(SessionCommand(CMD_LIKE, Bundle.EMPTY))
                    add(SessionCommand(CMD_IS_LIKED, Bundle.EMPTY))
                    add(SessionCommand(I06_WIDGET_TRANSPORT, Bundle.EMPTY))
                    add(SessionCommand(I06_ENQUEUE_CONFIRMED, Bundle.EMPTY))
                    add(SessionCommand(QUEUE_PUT_BACK, Bundle.EMPTY))
                    add(SessionCommand(CMD_SMART_SHUFFLE, Bundle.EMPTY))
                }
            }
            .build()

        return connection
            .setAvailableSessionCommands(commands)
            // Not the speed: nothing in the app could put it back (F-4).
            .setAvailablePlayerCommands(MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS.buildUpon()
                .remove(androidx.media3.common.Player.COMMAND_SET_SPEED_AND_PITCH).build())
            .setMediaButtonPreferences(layoutFor(session.player))
            .build()
    }

    private fun canControl(session: MediaSession, controller: MediaSession.ControllerInfo): Boolean {
        val ownUid = android.os.Process.myUid()
        if (controller.isTrusted || controller.uid == ownUid) return true
        if (controller.uid < 0) return false
        val pm = context.packageManager
        // The package name comes from the controller. Check that Android assigned it
        // the calling UID, including for Android Auto's legacy browser connection.
        return runCatching {
            val caller = pm.getApplicationInfo(controller.packageName, 0)
            if (caller.uid != controller.uid) return@runCatching false
            val match = android.content.pm.PackageManager.SIGNATURE_MATCH
            if (pm.checkSignatures(context.packageName, caller.packageName) == match) return@runCatching true
            if (!session.isAutoCompanionController(controller) && !session.isAutomotiveController(controller)) {
                return@runCatching false
            }
            val systemApp = android.content.pm.ApplicationInfo.FLAG_SYSTEM or
                android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP
            if (caller.flags and systemApp != 0) return@runCatching true
            val playServices = pm.getApplicationInfo("com.google.android.gms", 0)
            playServices.flags and systemApp != 0 &&
                pm.checkSignatures(playServices.packageName, caller.packageName) == match
        }.getOrDefault(false)
    }

    override fun onCustomCommand(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        customCommand: SessionCommand,
        args: Bundle,
    ): ListenableFuture<SessionResult> {
        // Other apps access the account library through the source-proof provider, which
        // checks account, scope, consent and lease. Media-control trust is not that authority.
        if (!canControl(session, controller) || ((customCommand.customAction == CMD_LIKE || customCommand.customAction == CMD_IS_LIKED ||
                customCommand.customAction == I06_WIDGET_TRANSPORT || customCommand.customAction == I06_ENQUEUE_CONFIRMED ||
                customCommand.customAction == QUEUE_PUT_BACK || customCommand.customAction == CMD_SMART_SHUFFLE) &&
            controller.uid != android.os.Process.myUid())) {
            return Futures.immediateFuture(
                SessionResult(androidx.media3.session.SessionError.ERROR_PERMISSION_DENIED),
            )
        }
        val player = session.player
        when (customCommand.customAction) {
            CMD_SHUFFLE -> player.shuffleModeEnabled = !player.shuffleModeEnabled
            // The app's own shuffle button (S7): with Soloist, off -> shuffle -> Smart Shuffle -> off
            // on a playlist; every other controller sets shuffle to the letter.
            CMD_SMART_SHUFFLE -> {
                var backend: androidx.media3.common.Player = player
                while (backend is androidx.media3.common.ForwardingPlayer) backend = backend.wrappedPlayer
                val soloist = backend as? dev.lelonio.square.playback.soloist.SoloistPlayer
                if (soloist != null) soloist.cycleShuffle() else player.shuffleModeEnabled = !player.shuffleModeEnabled
            }
            CMD_REPEAT -> player.repeatMode = when (player.repeatMode) {
                androidx.media3.common.Player.REPEAT_MODE_OFF ->
                    androidx.media3.common.Player.REPEAT_MODE_ALL
                androidx.media3.common.Player.REPEAT_MODE_ALL ->
                    androidx.media3.common.Player.REPEAT_MODE_ONE
                else -> androidx.media3.common.Player.REPEAT_MODE_OFF
            }
            CMD_RADIO -> {
                startRadio(session)
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            CMD_LIKE, CMD_IS_LIKED -> return likeCommand(player, customCommand.customAction, args)
            I06_WIDGET_TRANSPORT -> return widgetTransport(session, controller, args)
            QUEUE_PUT_BACK -> return putBack(session, args)
            I06_ENQUEUE_CONFIRMED -> return enqueueConfirmed(session, args).also { I06QueueReceipt.answer(args, it) }

            else -> return Futures.immediateFuture(
                SessionResult(androidx.media3.session.SessionError.ERROR_NOT_SUPPORTED),
            )
        }
        // Redrawn at once. The button carries the state, so a press that left
        // the old icon up read as a press that had not landed.
        redrawButtons(session)
        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
    }

    /** Shuffle and Repeat, the same pair wherever they are drawn (Alessio, 21/12). */
    fun redrawButtons(session: MediaSession) {
        session.setMediaButtonPreferences(layoutFor(session.player))
    }

    /** Acknowledged widget transport: the lease stays held until the service applies the command. */
    private fun widgetTransport(session: MediaSession, controller: MediaSession.ControllerInfo,
        args: Bundle): ListenableFuture<SessionResult> = scope.future {
        val epoch = args.getLong(I06_WIDGET_ACCOUNT_EPOCH, Long.MIN_VALUE)
        fun current() = epoch == PlaybackService.mediaAccountEpoch
        if (!current()) return@future SessionResult(androidx.media3.session.SessionError.ERROR_PERMISSION_DENIED)
        val action = args.getString(I06_WIDGET_ACTION)
        if (action == "play" || action == "toggle" && !session.player.playWhenReady) SpokenRequest.pressed(by = controller)
        else SpokenRequest.decided()
        when (action) {
            "play", "pause", "toggle" -> {
                if (!session.player.isCommandAvailable(androidx.media3.common.Player.COMMAND_PLAY_PAUSE))
                    return@future SessionResult(androidx.media3.session.SessionError.ERROR_NOT_SUPPORTED)
                if (action == "pause" || action == "toggle" && session.player.playWhenReady) session.player.pause()
                else if (!session.player.playWhenReady) {
                    if (session.player.mediaItemCount == 0) {
                        val revision = playbackSelectionRevision + 1
                        val resumed = onPlaybackResumption(session, controller, true).await()
                        if (revision != playbackSelectionRevision)
                            throw kotlinx.coroutines.CancellationException("Widget resumption superseded")
                        if (!current()) return@future SessionResult(androidx.media3.session.SessionError.ERROR_PERMISSION_DENIED)
                        session.player.setMediaItems(resumed.mediaItems, resumed.startIndex, resumed.startPositionMs)
                    }
                    if (session.player.mediaItemCount == 0)
                        return@future SessionResult(androidx.media3.session.SessionError.ERROR_NOT_SUPPORTED)
                    if (session.player.playbackState == androidx.media3.common.Player.STATE_IDLE) session.player.prepare()
                    session.player.play()
                }
            }
            "next" -> {
                if (!NextSong.go(session.player))
                    return@future SessionResult(androidx.media3.session.SessionError.ERROR_NOT_SUPPORTED)
            }
            "previous" -> {
                // With nothing before it, the song starts over, as the app's own button does (G2-31).
                if (!PreviousSong.go(session.player))
                    return@future SessionResult(androidx.media3.session.SessionError.ERROR_NOT_SUPPORTED)
            }
            else -> return@future SessionResult(androidx.media3.session.SessionError.ERROR_BAD_VALUE)
        }
        SessionResult(SessionResult.RESULT_SUCCESS)
    }

    /**
     * The app's library commands: save or unsave a track in Liked Songs, or ask
     * whether it is there. Only Spotify tracks have a heart; anything else
     * answers "not supported" so the caller can say so instead of guessing.
     */
    private fun likeCommand(
        player: androidx.media3.common.Player,
        action: String,
        args: Bundle,
    ): ListenableFuture<SessionResult> {
        val uri = args.getString("uri") ?: player.currentMediaItem?.mediaId
        if (uri == null || !uri.startsWith("spotify:track:")) {
            return Futures.immediateFuture(SessionResult(androidx.media3.session.SessionError.ERROR_NOT_SUPPORTED))
        }
        val sink = likes() ?: return Futures.immediateFuture(
            SessionResult(androidx.media3.session.SessionError.ERROR_PERMISSION_DENIED))
        // Through the process-wide set and the access point, as the app's own heart does. The
        // Web API this used to call refuses the write (see native/src/collection.rs), so the
        // car's heart failed every time it was pressed.
        return scope.future {
            runCatching {
                when (action) {
                    CMD_IS_LIKED -> {
                        val liked = sink.isLiked(uri) ?: false
                        SessionResult(SessionResult.RESULT_SUCCESS, Bundle().apply { putBoolean("liked", liked) })
                    }
                    else -> {
                        val liked = !args.getBoolean("remove", false)
                        sink.set(uri, liked)
                        SessionResult(SessionResult.RESULT_SUCCESS, Bundle().apply { putBoolean("liked", liked) })
                    }
                }
            }.getOrElse {
                android.util.Log.w(TAG, "like failed for $uri: $it")
                SessionResult(androidx.media3.session.SessionError.ERROR_IO)
            }
        }
    }

    /**
     * A station from what is playing, without a screen to ask anything of.
     *
     * The same list the player's own radio button builds: Spotify assembles it
     * and this asks for it. If it will not, the queue is left alone rather than
     * replaced with something nobody chose.
     */
    private fun startRadio(session: MediaSession) {
        val access = accounts.captureOnline() ?: return
        scope.launch {
            // A list chosen while the station was being read wins over it.
            try { startRadioNow(session::getPlayer, access) }
            catch (superseded: kotlinx.coroutines.CancellationException) { android.util.Log.i(TAG, "radio superseded") }
        }
    }

    /**
     * The same station, waited for: true once it is loaded and playing, false
     * when there is none. For the watch, which reaches the player without going
     * through a session. [live] is the player in front, asked for again once
     * the right one is there.
     */
    suspend fun startRadioNow(live: () -> androidx.media3.common.Player?): Boolean {
        val access = accounts.captureOnline() ?: return false
        return startRadioNow(live, access)
    }
    private suspend fun startRadioNow(live: () -> androidx.media3.common.Player?, access: Access): Boolean {
        accounts.requireOnline(access)
        SpokenRequest.decided()
        val revision = playbackSelectionRevision
        val uri = live()?.currentMediaItem?.mediaId ?: return false
        if (!uri.startsWith("spotify:track:")) return false
        val station = "spotify:station:track:${uri.substringAfterLast(':')}"
        val tracks = runCatching { Catalog.tracks(Catalog.contextTrackUris(station)) }
            .onFailure { android.util.Log.w(TAG, "no station for $uri: $it") }
            .getOrDefault(emptyList())
        if (tracks.isEmpty()) return false
        return withContext(kotlinx.coroutines.Dispatchers.Main.immediate) {
            accounts.requireOnline(access)
            if (revision != playbackSelectionRevision)
                throw kotlinx.coroutines.CancellationException("Queue selection superseded")
            playList(live, queueItems(access, tracks, strings.getString(R.string.radio)), 0)
        }
    }

    /**
     * A list has been asked for now, and is still to be read: what is chosen
     * from here on is newer. Without it a playlist chosen on the watch, read
     * slowly, took the place of the one chosen on the phone meanwhile (A-11,
     * 22/12). Any choice in progress ends here, as with one of the phone's.
     */
    fun selectionAsked(): Long { SpokenRequest.decided(); return ++playbackSelectionRevision }

    /**
     * A list chosen outside Media3's own way in (the watch, the radio): the
     * right player first, then the list, one selection at a time with those of
     * [resolvePlayback]. True only when the player has taken it.
     *
     * [asked] is the number taken with [selectionAsked] when the request came,
     * by whoever has to read the list first.
     */
    suspend fun playList(live: () -> androidx.media3.common.Player?, items: List<MediaItem>, start: Int,
        shuffle: Boolean? = null, asked: Long? = null): Boolean {
        val revision = asked ?: selectionAsked()
        return playbackRouting.withLock {
            if (revision != playbackSelectionRevision) throw kotlinx.coroutines.CancellationException("Queue selection superseded")
            QueueSelection.queue++
            playSelection(ensurePlayerFor, live, items, start, shuffle = shuffle)
        }
    }

    /** A song queued from the watch, with the rules of the app's own «add to queue». Throws when it is not added. */
    suspend fun enqueue(live: () -> androidx.media3.common.Player?, item: MediaItem) {
        val access = checkNotNull(accounts.capture()) { "No configured Spotify local authority" }
        var added = 0
        addToQueue(access, { checkNotNull(live()) }, listOf(item), playbackSelectionRevision) { added = it }
        check(added > 0) { "Player did not confirm the requested addition" }
    }

    override fun onGetLibraryRoot(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<MediaItem>> {
        val access = accounts.capture() ?: return Futures.immediateFailedFuture(
            kotlinx.coroutines.CancellationException("No configured Spotify local authority"))
        // The phone asking what was playing last, to offer it again.
        //
        // Android keeps a card in the quick settings for the last few things
        // that played, across a reboot, and fills it from this root: one
        // playable item, the song that was on. Tapping it starts the service
        // cold and plays the whole queue that song was in; see tracksOf.
        if (params?.isRecent == true) {
            return Futures.immediateFuture(
                LibraryResult.ofItem(
                    browsable(access, ID_RESUME_ROOT, strings.getString(R.string.app_name), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
                    params,
                ),
            )
        }
        return Futures.immediateFuture(
            LibraryResult.ofItem(
                browsable(access, ID_ROOT, strings.getString(R.string.app_name), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
                params,
            ),
        )
    }

    /**
     * What to play when the phone resumes this app on its own.
     *
     * A headset button, a car, the resumption card in the quick settings: all
     * of them start the service with nothing loaded and ask this. The queue as
     * it was left, at the track and the second it was left at, is the answer
     * everywhere else in the app and is the answer here.
     */
    private fun resumePlayback(): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
        val revision = ++playbackSelectionRevision
        return accountFuture { access ->
            val saved = resumable()
            if (saved == null) {
                val recent = tracksOf(access, ID_RECENT)
                if (recent.isEmpty()) throw UnsupportedOperationException("nothing to resume")
                return@accountFuture resolvePlayback(access, queueItems(access, recent, ID_RECENT), 0, 0L, revision)
            }
            resolvePlayback(access, savedItems(saved), saved.index, saved.positionMs, revision,
                markCycleAnchor = false)
        }
    }

    /**
     * Media3 1.9 (C24) says when a resumption request only asks what there is to
     * resume, for the system's media controls to show it (the case behind Square
     * #28 on Android 17). Then the saved queue is answered as it is, with no player
     * swapped and no selection superseded; a request to play (a media button, the
     * play on that card) goes the usual way, above.
     */
    override fun onPlaybackResumption(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        isForPlayback: Boolean,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
        if (isForPlayback) {
            // With nothing in the queue a Play comes here first. Refused, it goes on to the player, that keeps it for the title.
            if (SpokenRequest.waiting) return Futures.immediateFailedFuture(UnsupportedOperationException("a title is being looked for"))
            android.util.Log.i("SquarePlayer", "session requested playback resumption")
            return resumePlayback()
        }
        return accountFuture {
            val saved = resumable() ?: throw UnsupportedOperationException("nothing to resume")
            val items = savedItems(saved)
            MediaSession.MediaItemsWithStartPosition(items, saved.index.coerceIn(0, items.lastIndex), saved.positionMs)
        }
    }

    /** The saved queue, when there is one this player can take. */
    private fun resumable(): dev.lelonio.square.data.SavedPlayback? =
        runCatching { playbackStore.load() }.getOrNull()?.takeIf { it.tracks.isNotEmpty() }

    /** The rows of the saved queue in the order they were playing, shuffle applied. */
    private fun savedOrder(saved: dev.lelonio.square.data.SavedPlayback): List<Int> = saved.shuffleOrder
        ?.takeIf { it.size == saved.tracks.size && it.toSet() == saved.tracks.indices.toSet() }
        ?: saved.tracks.indices.toList()

    private fun savedInPlayingOrder(saved: dev.lelonio.square.data.SavedPlayback) =
        savedOrder(saved).map(saved.tracks::get)

    private fun savedItems(saved: dev.lelonio.square.data.SavedPlayback) = savedOrder(saved).mapIndexed { index, row ->
        savedItem(saved.tracks[row], saved, index == saved.cycleAnchorIndex, row in saved.manualIndices)
    }

    /** A saved track as a queue item, carrying the context it was saved with. */
    private fun savedItem(track: CatalogTrack, saved: dev.lelonio.square.data.SavedPlayback,
        cycleAnchor: Boolean, manual: Boolean): MediaItem =
        MediaItem.Builder()
            .setMediaId(track.uri)
            .setUri(track.uri)
            .setMediaMetadata(
                metadata(track)
                    .setExtras(
                        Bundle().apply {
                            putBoolean(dev.lelonio.square.ui.EXTRA_QUEUE_CYCLE_ANCHOR, cycleAnchor)
                            if (manual) putBoolean(dev.lelonio.square.ui.EXTRA_PLAY_NEXT, true)
                            saved.contextUri?.let { putString(EXTRA_CONTEXT_URI, it) }
                            putBoolean(EXTRA_CONTEXT_ORDERED, saved.contextOrdered)
                            putString(EXTRA_CONTEXT_LABEL, saved.contextLabel)
                        },
                    )
                    .build(),
            )
            .build()

    override fun onGetItem(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        mediaId: String,
    ): ListenableFuture<LibraryResult<MediaItem>> = accountFuture { access ->
        val mediaId = unscoped(access, mediaId)
        val item = when {
            mediaId == ID_ROOT ->
                browsable(access, ID_ROOT, strings.getString(R.string.app_name), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
            mediaId == ID_PLAYLISTS ->
                browsable(access, ID_PLAYLISTS, strings.getString(R.string.playlists), MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS)
            mediaId == ID_RECENT ->
                browsable(access, ID_RECENT, strings.getString(R.string.play_again), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
            mediaId == ID_RESUME_ROOT ->
                browsable(access, ID_RESUME_ROOT, strings.getString(R.string.app_name), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
            mediaId.startsWith(TRACK_PREFIX) -> {
                val selected = splitTrackId(mediaId) ?: return@accountFuture notFound()
                val tracks = tracksOf(access, selected.first)
                val index = rowOf(selected, tracks) ?: return@accountFuture notFound()
                playables(access, selected.first, tracks)[index]
            }
            else -> browsable(access, mediaId, nodeLabels.get(access, mediaId).orEmpty(), MediaMetadata.MEDIA_TYPE_PLAYLIST)
        }
        LibraryResult.ofItem(item, null)
    }

    override fun onGetChildren(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        parentId: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = accountFuture { access ->
        val children = shelf(session, access, unscoped(access, parentId))

        // Media3 hands the page through untouched; a browser that asks for one
        // and gets the whole list shows the first page repeated forever.
        val from = (page * pageSize).coerceAtMost(children.size)
        val to = (from + pageSize).coerceAtMost(children.size)
        LibraryResult.ofItemList(ImmutableList.copyOf(children.subList(from, to)), params)
    }

    /**
     * A shelf, within the time a car gives for one: ten seconds, and they are for the whole answer, the wait for
     * Spotify and the reading together. Past them it says that the app does not work. What is not there by
     * [ANSWER_MS] is an empty shelf for now; it goes on being read, and the car is told to ask again.
     */
    private suspend fun shelf(session: MediaLibrarySession, access: Access, parentId: String): List<MediaItem> {
        val name = scoped(access, parentId)
        fun rows(answer: Result<List<MediaItem>>) = answer.getOrElse {
            android.util.Log.w(TAG, "children of $parentId failed: $it")
            if (it is NotOnline) tellOnceOnline(session, access, parentId)
            emptyList()
        }
        val answer = shelves.read(name, ANSWER_MS, late = { came ->
            val late = rows(came)
            if (late.isNotEmpty()) session.notifyChildrenChanged(name, late.size, null)
        }) {
            if (parentId == ID_ROOT || parentId == ID_DOWNLOADS || parentId.startsWith(DOWNLOAD_PREFIX)) followDownloads(session, access)
            childrenOf(current(access), parentId)
        }
        return answer?.let { rows(it) }.orEmpty()
    }

    /** What came too late for its answer is handed over when the car asks again, or it would be late every time. */
    private val shelves = SharedReadings<List<MediaItem>>(scope, { answer, late ->
        if (late && !answer.getOrNull().isNullOrEmpty()) LATE_KEPT_MS else 0L
    })

    /** A search is asked for twice, once to know how many results there are: that second time is the same question. */
    private val searches = SharedReadings<List<CatalogTrack>>(scope, { _, _ -> SEARCH_KEPT_MS })

    private suspend fun childrenOf(access: Access, parentId: String): List<MediaItem> = when {
        parentId == ID_ROOT -> buildList {
            // First, and only when there is something in it. In a car this is
            // the shelf that always works: no engine to wait for, no signal to
            // lose in a tunnel, and the one place the music is certain to be.
            app.downloads.ready()
            val here = onThePhone(access)
            if (app.downloads.owners.value.values.any { songs -> songs.any(here) }) {
                add(
                    browsable(access,
                        ID_DOWNLOADS,
                        strings.getString(R.string.downloads),
                        MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
                    ),
                )
            }
            add(browsable(access, ID_PLAYLISTS, strings.getString(R.string.playlists), MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS))
            add(browsable(access, ID_RECENT, strings.getString(R.string.play_again), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED))
        }

        // Answered entirely from the download index: no engine, no network, no
        // waiting. Everything under here plays from the phone.
        parentId == ID_DOWNLOADS -> {
            app.downloads.ready()
            val here = onThePhone(access)
            val whose = current(access)
            app.downloads.owners.value.mapNotNull { (uri, songs) ->
                if (songs.none(here)) return@mapNotNull null
                val label = app.downloads.labelOf(uri) ?: return@mapNotNull null
                nodeLabels.put(whose, uri, label.name)
                browsable(access,
                    DOWNLOAD_PREFIX + uri,
                    label.name,
                    MediaMetadata.MEDIA_TYPE_PLAYLIST,
                    label.artworkUrl?.let(Uri::parse),
                )
            }
        }

        // Only the songs that are here: one still waiting for the Wi-Fi was a row that did nothing in a tunnel. The
        // rows keep the place they have in the whole collection, so that one tapped while others come is still itself.
        parentId.startsWith(DOWNLOAD_PREFIX) -> {
            val tracks = tracksOf(access, parentId)
            val here = onThePhone(access)
            playables(access, parentId, tracks).filterIndexed { at, _ -> here(tracks[at].uri) }
        }

        parentId == ID_PLAYLISTS -> {
            engineReady(access)
            lock.withLock {
                Catalog.playlists().map { playlist ->
                    nodeLabels.put(current(access), playlist.uri, playlist.name)
                    browsable(access,
                        playlist.uri,
                        playlist.name,
                        MediaMetadata.MEDIA_TYPE_PLAYLIST,
                        playlist.artworkUrl?.let(Uri::parse),
                    )
                }
            }
        }

        // Local, so it answers even with no engine and no network — which is the
        // state the car is in for the first few seconds after it connects.
        parentId == ID_RECENT ->
            playables(access, ID_RECENT, app.recentStore.tracks.value)

        // The song that was on, for the phone's resumption card; see
        // onGetLibraryRoot. One item: the card shows one, and tapping it
        // brings the whole queue back through tracksOf.
        parentId == ID_RESUME_ROOT -> {
            val saved = resumable()
            val tracks = saved?.let(::savedInPlayingOrder).orEmpty()
            listOfNotNull(playables(access, ID_RESUME, tracks).getOrNull(saved?.index ?: 0))
        }

        parentId.startsWith("spotify:") ->
            playables(access, parentId, tracksOf(access, parentId))

        else -> emptyList()
    }

    /**
     * Which songs have their audio on this phone, and are not only asked for. Taken once for a whole request: whose they
     * are is read from a file, and asked song by song a collection of two thousand kept the music's thread at it.
     */
    private fun onThePhone(access: Access): (String) -> Boolean {
        ingressDownloaded?.let { return it }
        val there = app.downloads.read(current(access)) { files.value }
        return there::containsKey
    }

    /** The collections with songs on this phone, each with those songs: what the shelves of the downloads show. */
    private fun downloadedNow(): Map<String, List<String>> {
        val here = app.downloads.files.value
        return app.downloads.owners.value.mapValues { (_, songs) -> songs.filter(here::containsKey) }.filterValues { it.isNotEmpty() }
    }

    private var followingDownloads = false

    /**
     * From the first shelf with downloads in it, the car hears of every song that comes or goes: it keeps the shelf it
     * was given, and asks for it again only when it is told to. Nothing is told of what has not changed, or a list
     * would jump under the finger for a song of another.
     */
    private suspend fun followDownloads(session: MediaLibrarySession, access: Access) {
        if (ingressDownloaded != null || followingDownloads) return
        dropVanished(access)
        if (!app.downloads.ready() || followingDownloads) return
        followingDownloads = true
        var told = downloadedNow()
        scope.launch {
            combine(app.downloads.files, app.downloads.owners) { _, _ -> }.conflate().collect {
                val before = told
                val now = downloadedNow()
                val whose = accounts.capture()
                if (now == before || whose == null) return@collect
                told = now
                fun changed(id: String) {
                    shelves.forget(scoped(whose, id))
                    session.notifyChildrenChanged(scoped(whose, id), Int.MAX_VALUE, null)
                }
                (before.keys + now.keys).filter { before[it] != now[it] }.forEach { changed(DOWNLOAD_PREFIX + it) }
                if (before.keys != now.keys) changed(ID_DOWNLOADS)
                if (before.isEmpty() != now.isEmpty()) changed(ID_ROOT)
                delay(DOWNLOADS_PACE_MS)
            }
        }
    }

    /** The phone's storage is the listener's to clear: a song written as downloaded whose audio is gone is struck out. */
    private suspend fun dropVanished(access: Access) {
        if (ingressDownloaded != null) return
        runCatching { app.downloads.reconcile(current(access)) }.onFailure {
            currentCoroutineContext().ensureActive()
            android.util.Log.w(TAG, "downloads not looked through: $it")
        }
    }

    /**
     * The tracks of a node, resolved once.
     *
     * Each track is its own access-point round trip, so the list is capped: a
     * car screen shows a handful of rows at a time and nobody scrolls two
     * thousand of them while driving.
     */
    private suspend fun tracksOf(access: Access, parentId: String): List<CatalogTrack> {
        ingressTracks?.let { return it(access, parentId) }
        if (parentId == ID_RECENT) return app.recentStore.tracks.value
        if (parentId == ID_RESUME) return resumable()?.let(::savedInPlayingOrder).orEmpty()
        // Straight from the index, and deliberately before the engine check
        // below: this is the shelf that has to answer in a tunnel.
        if (parentId.startsWith(DOWNLOAD_PREFIX)) {
            return app.downloads.read(current(access)) { tracksForOwner(parentId.removePrefix(DOWNLOAD_PREFIX)) }
        }
        trackCache.get(current(access), parentId)?.let { return it }
        engineReady(access)

        return lock.withLock {
            trackCache.get(current(access), parentId) ?: runCatching {
                Catalog.tracks(Catalog.contextTrackUris(parentId).take(TRACK_LIMIT))
            }.getOrElse {
                android.util.Log.w(TAG, "tracks of $parentId failed: $it")
                emptyList()
            }.also { if (it.isNotEmpty()) trackCache.put(current(access), parentId, it) }
        }
    }

    // --- Voice search -------------------------------------------------------

    override fun onSearch(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<Void>> = accountFuture { access ->
        val answer = runCatching { search(access, query) }
        // Said when it failed as well: a car waits for this to come and ask for the results, and it is there that it
        // hears that they could not be looked for. Left unsaid, its search never ended.
        accounts.use(current(access)) {
            session.notifySearchResultChanged(browser, query, answer.getOrDefault(emptyList()).size, params)
        }
        answer.getOrThrow()
        LibraryResult.ofVoid()
    }

    override fun onGetSearchResult(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = accountFuture { access ->
        val node = searchNode(query)
        val items = playables(access, node, search(access, query))
        val from = (page * pageSize).coerceAtMost(items.size)
        val to = (from + pageSize).coerceAtMost(items.size)
        LibraryResult.ofItemList(ImmutableList.copyOf(items.subList(from, to)), params)
    }

    /**
     * Search as the app's own search box runs it (C5): Spotify's own search
     * through the gateway first, which needs no application of the listener's
     * own, and the Web API only after it, at the ten results a page Spotify
     * allows a registered application since March 2026 (thirty answered 400).
     * Square `53e50d63`.
     *
     * Throws [NotSearched] when Spotify could not be asked, or did not answer: nothing found is another thing.
     */
    private suspend fun search(access: Access, query: String, limitMs: Long = ANSWER_MS): List<CatalogTrack> {
        val node = searchNode(query)
        trackCache.get(current(access), node)?.let { return it }
        val answer = searches.read(scoped(access, node), limitMs) { searchNow(access, query, node) }
        return (answer ?: throw NotSearched(null)).getOrThrow()
    }

    private suspend fun searchNow(access: Access, query: String, node: String): List<CatalogTrack> {
        engineReady(access)
        ingressTracks?.let { return it(access, node) }
        val labels = dev.lelonio.square.backend.SearchLabels(
            artist = strings.getString(R.string.artist),
            album = strings.getString(R.string.album),
            playlist = strings.getString(R.string.playlist),
        )
        val outcome = app.spotifyBackend.searchOutcome(query, labels)
        if (outcome !is dev.lelonio.square.backend.SearchOutcome.Success) {
            throw NotSearched((outcome as? dev.lelonio.square.backend.SearchOutcome.Failure)?.cause)
        }
        val tracks = outcome.results.tracks.take(SEARCH_LIMIT)
        if (tracks.isNotEmpty()) {
            trackCache.put(current(access), node, tracks)
            nodeLabels.put(current(access), node, strings.getString(R.string.search))
        }
        return tracks
    }

    private fun searchNode(query: String) = "$SEARCH_PREFIX$query"

    // --- Playback -----------------------------------------------------------

    /**
     * Everything goes through. It is here that a command is heard as it arrives, and with a name on it: later its turn
     * may have to come, and on Android 12 a Play reaches the player when nobody can say whose it was.
     */
    @Suppress("OVERRIDE_DEPRECATION")
    override fun onPlayerCommandRequest(session: MediaSession, controller: MediaSession.ControllerInfo, playerCommand: Int): Int {
        when (playerCommand) {
            androidx.media3.common.Player.COMMAND_PLAY_PAUSE -> SpokenRequest.pressed(by = controller)
            // Stop, and all the ways to another place or song.
            in androidx.media3.common.Player.COMMAND_STOP..androidx.media3.common.Player.COMMAND_SEEK_FORWARD ->
                SpokenRequest.decided(by = controller)
        }
        return SessionResult.RESULT_SUCCESS
    }

    /**
     * Expands the single item a browser plays back into its whole list.
     *
     * Required, not optional, for a second reason too: a session never hands a
     * controller's items to the player directly, and the default implementation
     * rejects every item that carries no playback URI. Ours carry a Spotify URI
     * as their media id and nothing else, so without this the `setMediaItems`
     * call is dropped silently and only the following `play()` reaches the
     * engine — "Player::play called from invalid state: Stopped".
     */
    override fun onSetMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: MutableList<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
        android.util.Log.i("SquarePlayer",
            "session selection by ${controller.packageName}: ${mediaItems.size} items at $startIndex")
        val requested = mediaItems.toList()
        // «Play X», as an assistant or a car hands it over: Media3 puts the words in the one item it sends, which has
        // no id. Taken for a song it was refused, and nobody was told: the music simply did not come.
        requested.singleOrNull()?.takeIf { it.mediaId.isEmpty() }?.requestMetadata?.searchQuery
            ?.let { return playSpoken(mediaSession, controller, it.trim(), startPositionMs) }
        val revision = selectionAsked()
        return accountFuture { access ->
            requirePlaybackRequest(access, requested, revision)
            require(requested.isEmpty() || startIndex == androidx.media3.common.C.INDEX_UNSET ||
                startIndex in requested.indices) { "Selected occurrence no longer exists" }
            // Resolve scoped handles and expand the node before selecting a backend. In particular,
            // sq/account/.../local:track:42 is not a Spotify URI.
            val resolved = requested.map { stripBrowseId(access, it) }
            val single = requested.singleOrNull()
            val parts = single?.mediaId?.let { id ->
                splitTrackId(if (id.startsWith("sq/account/")) unscoped(access, id) else id)
            }
            if (parts != null) {
                val parentId = parts.first
                val downloaded = parentId.startsWith(DOWNLOAD_PREFIX)
                // Only the file of the song that was tapped is looked at. If that one is gone, the others may be too.
                if (downloaded && ingressDownloaded == null && app.downloads.hasVanished(current(access), parts.second)) dropVanished(access)
                val tracks = tracksOf(access, parentId)
                requirePlaybackRequest(access, requested, revision)
                val here: (String) -> Boolean = if (downloaded) onThePhone(access) else ({ true })
                val index = rowOf(parts, tracks)
                require(index != null || parts.index == null) { "Selected shelf changed" }
                if (index != null) {
                    // Looked at before the queue is touched. Gone from the phone it can still come from Spotify; with no
                    // Spotify either, the music that is there stays.
                    if (!here(tracks[index].uri) && !accounts.isOnlineCurrent(current(access))) {
                        tell(mediaSession, controller, strings.getString(R.string.senza_rete_azione))
                        throw UnsupportedOperationException("the song is not on the phone any more")
                    }
                    // The queue of a downloaded collection is what its shelf shows: the music does not stop at a song
                    // that is not here yet.
                    val rows = tracks.indices.filter { it == index || here(tracks[it].uri) }
                    return@accountFuture resolvePlayback(access, queueItems(access, rows.map(tracks::get), parentId),
                        rows.indexOf(index), startPositionMs, revision)
                }
            }
            resolvePlayback(access, resolved, startIndex, startPositionMs, revision)
        }
    }

    /**
     * With no words at all («play some music») it is the queue that is there, or the one that was left. With words it is
     * the first song they find, with the others behind it: the session is answered at once all the same, with the queue
     * that is there, and they come when they are found. Made to wait, Media3 keeps back whatever the same car asks for
     * next, its Play and its pause alike.
     */
    private fun playSpoken(session: MediaSession, controller: MediaSession.ControllerInfo, words: String,
        positionMs: Long): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
        SpokenRequest.decided() // A title said before this one is not wanted any more.
        if (words.isEmpty() && session.player.mediaItemCount == 0) return resumePlayback()
        if (words.isNotEmpty()) {
            val access = accounts.capture() ?: return nobodyIsIn()
            playbackSelectionRevision++
            lookFor(session, controller, access, words, positionMs)
        }
        return Futures.immediateFuture(MediaSession.MediaItemsWithStartPosition(QueueAsItIs, 0, positionMs))
    }

    private fun lookFor(session: MediaSession, controller: MediaSession.ControllerInfo, access: Access, words: String, positionMs: Long) {
        val request = SpokenRequest(from = controller)
        scope.launch {
            try {
                val answer = runCatching { search(access, words, SPOKEN_MS) }
                // Before anything is said of it as well: whoever has decided otherwise is not waiting for this any more.
                request.requireStanding()
                accounts.use(current(access)) { Unit }
                val found = answer.getOrElse {
                    if (it !is kotlinx.coroutines.CancellationException) tell(session, controller, strings.getString(R.string.cannot_connect))
                    throw it
                }
                if (found.isEmpty()) {
                    tell(session, controller, strings.getString(R.string.no_results_for, words))
                    throw UnsupportedOperationException("nothing found")
                }
                // Put in the player, the songs take the music away from wherever it is, and only a Play asks for that. An
                // app that has just started does not know yet where that is.
                val here = RemoteConnect.projection.value.let { it.permit != null && !it.elsewhere }
                if (!here && !request.awaitPlay(READY_MS)) return@launch
                val queue = resolvePlayback(access, queueItems(access, found, searchNode(words)), 0, positionMs,
                    ++playbackSelectionRevision)
                request.requireStanding()
                val refusals = AudioFocusController.refusals
                val played = request.wanted
                accounts.use(current(access)) {
                    request.end() // From here on Play is the player's.
                    session.player.run {
                        setMediaItems(queue.mediaItems, queue.startIndex, queue.startPositionMs)
                        prepare()
                        if (played) play()
                    }
                }
                // Behind the other apps, or during a call, Android may refuse the audio: nothing starts, and nobody would
                // know why. The Play may be a moment behind the title.
                if (!played) delay(PLAY_BEHIND_MS)
                if (AudioFocusController.refusals != refusals) tell(session, controller, strings.getString(R.string.rete_audio_non_dato))
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                android.util.Log.w(TAG, "the words were not played: $failure")
                // The Play that comes with them goes with them, and it may be a moment behind.
                request.awaitPlay(PLAY_BEHIND_MS)
            } finally {
                request.end()
            }
        }
    }

    /** Why nothing changed, in words that a car can show. */
    private fun tell(session: MediaSession, controller: MediaSession.ControllerInfo, why: String) =
        session.sendError(controller, androidx.media3.session.SessionError(
            androidx.media3.session.SessionError.ERROR_BAD_VALUE, why))

    /** Used by set/resume: projection preserves the selected occurrence and its starting second. */
    private suspend fun resolvePlayback(access: Access, items: List<MediaItem>, startIndex: Int,
        positionMs: Long, revision: Long, markCycleAnchor: Boolean = true): MediaSession.MediaItemsWithStartPosition = playbackRouting.withLock {
        requirePlaybackRequest(access, items, revision)
        QueueSelection.queue++
        if (items.isEmpty()) return@withLock MediaSession.MediaItemsWithStartPosition(mutableListOf(), startIndex, positionMs)
        val selected = i06PlaybackSelection(items, startIndex, markCycleAnchor)
        ensurePlayerFor(selected.uri)
        requirePlaybackRequest(access, items, revision)
        MediaSession.MediaItemsWithStartPosition(selected.items.toMutableList(), selected.index, positionMs)
    }

    private fun requirePlaybackRequest(access: Access, items: List<MediaItem>, revision: Long) {
        accounts.use(current(access)) {
            if (revision != playbackSelectionRevision) throw kotlinx.coroutines.CancellationException("Queue selection superseded")
            items.forEach { item ->
                val request = item.mediaMetadata.extras?.getString(I06_REQUEST_SESSION)
                if (request != null && request != access.requestSession)
                    throw kotlinx.coroutines.CancellationException("Playback request account changed")
                if (item.mediaId.startsWith("sq/account/")) unscoped(access, item.mediaId)
                else if (item.mediaId.startsWith("sq/")) throw kotlinx.coroutines.CancellationException("Unscoped browse ID")
            }
        }
    }

    override fun onAddMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: MutableList<MediaItem>,
    ): ListenableFuture<MutableList<MediaItem>> {
        val revision = playbackSelectionRevision
        val requested = mediaItems.toList()
        return accountFuture { access ->
            addToQueue(access, mediaSession::getPlayer, requested, revision)
        }
    }

    private fun enqueueConfirmed(session: MediaSession, args: Bundle): ListenableFuture<SessionResult> {
        val requested = i06QueueItems(args)
        if (requested.isEmpty()) return Futures.immediateFuture(SessionResult(androidx.media3.session.SessionError.ERROR_BAD_VALUE))
        val revision = playbackSelectionRevision
        // The reply carries only the outcome of an already authorized mutation.
        return accountFuture(validateAtCompletion = false) { access ->
            var added = 0
            addToQueue(access, session::getPlayer, requested, revision) { added = it }
            // None is a failure like any other. Some of them is said as it is, and asked again from there.
            check(added > 0) { "Player did not confirm the requested addition" }
            SessionResult(SessionResult.RESULT_SUCCESS, Bundle().apply { putInt(I06_QUEUE_ADDED, added) })
        }
    }

    /** «Undo» of a song taken out of the queue: on the player itself, where adding and moving are one thing (CB-2). */
    private fun putBack(session: MediaSession, args: Bundle): ListenableFuture<SessionResult> {
        val row = QueueRow.from(args)
            ?: return Futures.immediateFuture(SessionResult(androidx.media3.session.SessionError.ERROR_BAD_VALUE))
        return accountFuture(validateAtCompletion = false) { access ->
            val original = row.copy(item = stripBrowseId(access, row.item))
            // Never hold playbackRouting while waiting for the speaker to report an earlier removal.
            if (!original.awaitRemoval(session::getPlayer)) return@accountFuture QueuePutBack.NOT_NOW.toResult()
            val answer: suspend () -> QueuePutBack = playbackRouting.withLock {
                accounts.use(access) { Unit }
                if (row.epoch != PlaybackService.mediaAccountEpoch || VideoPlaybackQueue.owner.value != null) {
                    return@withLock suspend { QueuePutBack.GONE }
                }
                putBackInto(session.player, original) { librespot ->
                    librespot.enqueueOnRemote(original.item.mediaId) { enter ->
                        accounts.use(access) {
                            accounts.requireOnline(access)
                            check(original.missingOnSpeaker() && original.selection == QueueSelection.queue)
                            enter()
                        }
                    }?.let { sent -> suspend { i06AddInOrder(1) { sent.await() } == 1 } }
                }
            }
            answer().toResult()
        }
    }

    private suspend fun addToQueue(
        access: Access,
        live: () -> androidx.media3.common.Player,
        requested: List<MediaItem>,
        revision: Long,
        /** Told how many of them are in the queue; null when nobody waits to know. */
        counted: ((Int) -> Unit)? = null,
    ): MutableList<MediaItem> {
        var confirmation: (suspend () -> Int)? = null
        val remaining = playbackRouting.withLock {
            requirePlaybackRequest(access, requested, revision)
            val items = requested.map { stripBrowseId(access, it) }
            if (items.isEmpty()) return@withLock mutableListOf()
            try {
                // While video is in front, additions belong to the Spotify queue shown behind it.
                val videoOwner = VideoPlaybackQueue.owner.value
                if (videoOwner != null && videoOwner.accountEpoch != PlaybackService.mediaAccountEpoch) {
                    throw kotlinx.coroutines.CancellationException("Video queue account changed")
                }
                val initialPlayer = videoOwner?.player ?: live()
                i06RequireEnqueueSource(initialPlayer.currentMediaItem?.mediaId, items)
                val start = videoOwner == null && initialPlayer.mediaItemCount == 0
                if (start) ensurePlayerFor(items.first().mediaId)
                requirePlaybackRequest(access, requested, revision)

                val target = videoOwner?.player ?: live()
                if (!start) i06RequireEnqueueSource(target.currentMediaItem?.mediaId, items)
                if (counted == null && videoOwner == null && !start) return@withLock items.toMutableList()

                val newQueue = if (start) i06PlaybackSelection(items, 0).items else null
                fun insert() = accounts.use(access) {
                    requirePlaybackRequest(access, requested, revision)
                    if (newQueue != null) {
                        SpokenRequest.decided()
                        // A previously parked backend's old queue is not the empty visible queue.
                        target.clearMediaItems()
                        target.addMediaItems(newQueue)
                        target.prepare()
                        target.play()
                    } else {
                        target.addMediaItems(items)
                        videoOwner?.changed?.invoke()
                    }
                }
                if (counted != null) {
                    val uris = items.map { it.mediaId }
                    var backend = target
                    while (backend is androidx.media3.common.ForwardingPlayer) backend = backend.wrappedPlayer
                    val librespot = backend as? dev.lelonio.square.playback.LibrespotPlayer
                    val soloist = backend as? dev.lelonio.square.playback.soloist.SoloistPlayer
                    fun onRemote(uri: String) = librespot?.enqueueOnRemote(uri) { enter ->
                        accounts.use(access) {
                            requirePlaybackRequest(access, requested, revision)
                            accounts.requireOnline(access)
                            enter()
                        }
                    }
                    val remote = if (start) null else onRemote(uris.first())
                    confirmation = if (remote != null) {
                        // The other device takes one song at a time, and keeps the order they come in.
                        suspend { i06AddInOrder(uris.size) { at -> (if (at == 0) remote else onRemote(uris[at]))?.await() == true } }
                    } else if (!start && soloist != null) {
                        val count = accounts.use(access) {
                            requirePlaybackRequest(access, requested, revision)
                            soloist.enqueue(items)
                        }
                        // A little more than the songs have to leave in.
                        suspend { withTimeoutOrNull(dev.lelonio.square.playback.soloist.SoloistPlayer.ADD_ANSWER_MS + 1_000) { count.await() } ?: 0 }
                    } else {
                        val all = i06ObserveQueueAddition(target, uris, startsNewQueue = start, insert = ::insert)
                        suspend { if (all()) uris.size else 0 }
                    }
                } else {
                    insert()
                }
                // Insertion already happened on the destination. Media3 must not add the items again.
                mutableListOf()
            } catch (failure: I06QueueSourceMismatch) {
                android.widget.Toast.makeText(strings, i06SourceMismatchText(live().currentMediaItem?.mediaId),
                    android.widget.Toast.LENGTH_LONG).show()
                throw failure
            }
        }
        confirmation?.let { counted?.invoke(it()) }
        return remaining
    }

    /** Both identity and playback location must be real, especially for the ExoPlayer local path. */
    private fun stripBrowseId(access: Access, item: MediaItem): MediaItem {
        val id = if (item.mediaId.startsWith("sq/account/")) unscoped(access, item.mediaId) else {
            if (item.mediaId.startsWith("sq/")) throw kotlinx.coroutines.CancellationException("Unscoped browse ID")
            item.mediaId
        }
        val uri = splitTrackId(id)?.second ?: id
        i06Source(uri) // Reject a folder or unsupported identity before touching any player.
        return item.buildUpon().setMediaId(uri).setUri(uri).build()
    }

    private fun queueItems(access: Access, tracks: List<CatalogTrack>, parentId: String): List<MediaItem> {
        val label = nodeLabels.get(current(access), parentId).orEmpty()
        val address = parentId.takeIf { it.startsWith("spotify:") }
        return tracks.map { track -> track.toQueueItem(contextUri = address, asContext = address != null, contextLabel = label) }
    }

    // --- Items --------------------------------------------------------------

    private fun browsable(
        access: Access,
        id: String,
        title: String,
        mediaType: Int,
        artworkUri: Uri? = null,
    ): MediaItem = MediaItem.Builder()
        .setMediaId(scoped(access, id))
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setMediaType(mediaType)
                .setArtworkUri(artworkUri)
                .build(),
        )
        .build()

    private fun playables(access: Access, parentId: String, tracks: List<CatalogTrack>): List<MediaItem> {
        val digest = BrowseOccurrence.digest(tracks.map { it.uri })
        return tracks.mapIndexed { index, track -> MediaItem.Builder()
            .setMediaId(scoped(access, "$TRACK_PREFIX@$index:$digest/$parentId/${track.uri}"))
            .setMediaMetadata(metadata(track).build()).build() }
    }

    private fun metadata(track: CatalogTrack): MediaMetadata.Builder =
        MediaMetadata.Builder()
            .setTitle(track.name)
            .setArtist(track.artist)
            .setAlbumTitle(track.album)
            .setDurationMs(track.durationMs)
            .setArtworkUri(track.artworkUrl?.let(Uri::parse))
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)

    /** Legacy IDs remain readable when their URI identifies exactly one row. */
    private fun splitTrackId(mediaId: String): BrowseOccurrence? =
        BrowseOccurrence.parse(mediaId, TRACK_PREFIX)

    /**
     * The row a handle is for. Among the downloads it is the song that counts: another one asked for, still waiting for
     * the Wi-Fi, changes the collection and not the shelf, and the car went on showing rows that did nothing.
     */
    private fun rowOf(row: BrowseOccurrence, tracks: List<CatalogTrack>): Int? = tracks.map { it.uri }.let {
        if (row.first.startsWith(DOWNLOAD_PREFIX)) row.follow(it) else row.resolve(it)
    }

    private fun notFound(): LibraryResult<MediaItem> =
        LibraryResult.ofError(androidx.media3.session.SessionError.ERROR_BAD_VALUE)

    /**
     * Waits for the native session, rather than answering with an empty shelf.
     *
     * The car binds the service cold — the app may not have been opened since
     * the phone booted — and the access-point handshake takes a moment. An empty
     * list at that point is indistinguishable from an empty account, and Auto
     * caches what it is told. The account is this phone's word alone until Spotify
     * has confirmed it, so that is what is waited for: see [awaitOnline].
     */
    private suspend fun engineReady(access: Access) {
        accounts.awaitOnline { current(access) } ?: throw NotOnline()
    }

    /** Nothing can be asked of Spotify yet, which is not the same as there being nothing. */
    private class NotOnline : IllegalStateException("Spotify is not connected")

    /** Spotify was asked for a song and there is no telling whether it has it. */
    private class NotSearched(cause: Throwable?) : IllegalStateException("The search was not answered", cause)

    /** The shelves answered empty for want of Spotify; see [tellOnceOnline]. */
    private val untold = mutableSetOf<String>()

    /** Auto keeps the shelf it was given and does not ask again by itself: it is told when there is something in it. */
    private fun tellOnceOnline(session: MediaLibrarySession, access: Access, parentId: String) {
        val shelf = scoped(access, parentId)
        if (!untold.add(shelf)) return
        scope.launch {
            try {
                if (accounts.onceOnline(access)) session.notifyChildrenChanged(shelf, Int.MAX_VALUE, null)
            } finally {
                untold -= shelf
            }
        }
    }

    private companion object {
        const val TAG = "MediaBrowseTree"

        /** The two modes the car cannot reach through the standard transport. */
        const val CMD_SHUFFLE = "dev.lelonio.square.SHUFFLE"

        /** The app's shuffle button with Soloist: the cycle through Smart Shuffle (S7 review, point 4). */
        const val CMD_SMART_SHUFFLE = dev.lelonio.square.playback.soloist.SoloistContexts.SMART_SHUFFLE_COMMAND
        const val CMD_REPEAT = "dev.lelonio.square.REPEAT"
        const val CMD_RADIO = "dev.lelonio.square.RADIO"

        /**
         * In-process library controls. External assistants use the account-scoped provider. Args:
         * `uri` (defaults to what is playing), `remove` to take it out again.
         * The reply's extras carry `liked` for [CMD_IS_LIKED].
         */
        const val CMD_LIKE = "dev.lelonio.square.LIKE"
        const val CMD_IS_LIKED = "dev.lelonio.square.IS_LIKED"

        const val ID_ROOT = "sq/root"
        const val ID_PLAYLISTS = "sq/playlists"
        const val ID_RECENT = "sq/recent"
        /** The root the phone asks for when it wants the last thing played. */
        const val ID_RESUME_ROOT = "sq/resume-root"
        /** The saved queue as a node, so its one card expands to the whole of it. */
        const val ID_RESUME = "sq/resume"
        const val ID_DOWNLOADS = "sq/downloads"
        const val DOWNLOAD_PREFIX = "sq/d/"
        const val TRACK_PREFIX = "sq/t/"
        const val SEARCH_PREFIX = "sq/q/"

        const val TRACK_LIMIT = 100
        /** What the gateway's page holds, and the most the Web API now gives a registered application. */
        const val SEARCH_LIMIT = 10

        /** Android Auto gives ten seconds to an answer: two are left for it to get there. */
        const val ANSWER_MS = 8_000L
        /** Nobody counts the seconds of a song asked for by name: the connection has the time it takes, and so has the search. */
        const val SPOKEN_MS = 20_000L

        /** Nothing on the screen says what has been got ready: a Play of much later is for the music that is there. */
        const val READY_MS = 30_000L

        /** How far behind the words the Play sent with them may be. */
        const val PLAY_BEHIND_MS = 1_000L
        const val LATE_KEPT_MS = 30_000L
        const val SEARCH_KEPT_MS = 2_000L
        /** A list that is downloading changes every few seconds: it is not redrawn more often than this. */
        const val DOWNLOADS_PACE_MS = 3_000L
    }
}
