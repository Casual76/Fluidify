package dev.lelonio.square.widget.media

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import coil.imageLoader
import coil.request.ImageRequest
import coil.size.Scale
import dev.lelonio.square.playback.PlaybackService
import dev.lelonio.square.playback.i06WithLeasedController
import dev.lelonio.square.playback.I06_WIDGET_TRANSPORT
import dev.lelonio.square.playback.I06_WIDGET_ACTION
import dev.lelonio.square.playback.I06_WIDGET_ACCOUNT_EPOCH
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.delay

/**
 * What is playing, on the home screen.
 *
 * The card itself is Pampa Widgets' — see [MediaWidgetUpdater], ported with its layout and its
 * renderer intact. What lives here is the half that had to change: that app is a widget for other
 * people's players and reads whatever session is playing through a notification listener; this one
 * *is* the player, so the state is pushed to it by [PlaybackService] and the buttons talk to the
 * session directly.
 *
 * The state is pushed rather than pulled, and it has to be. A widget is drawn by the launcher's
 * process out of what the system stored, possibly hours after this one died, so the only way for it
 * to be right is for whatever knows the truth to have written it down first.
 */
class NowPlayingWidget : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        NowPlayingWidgetBridge.redraw(context)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        NowPlayingWidgetBridge.redraw(context)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        MediaWidgetUpdater.onDeleted(appWidgetIds)
        NowPlayingWidgetBridge.onWidgetsDeleted(context)
        super.onDeleted(context, appWidgetIds)
    }

    companion object {
        /**
         * The names of the card's own actions: the buttons, and the "redraw" of a tap on its body.
         *
         * Handled by [NowPlayingWidgetActions], not by this provider. A widget provider has to be
         * exported (the launcher sends it `APPWIDGET_UPDATE`), and whatever it answers to, any app
         * on the phone can send: these actions were once handled here, and so anyone could have
         * paused, skipped or restarted the music with a broadcast. They travel to a receiver that
         * is not exported, in PendingIntents only this app makes.
         */
        const val ActionPlay = "dev.lelonio.square.widget.media.action.PLAY"
        const val ActionPause = "dev.lelonio.square.widget.media.action.PAUSE"
        const val ActionTogglePlayPause = "dev.lelonio.square.widget.media.action.TOGGLE_PLAY_PAUSE"
        const val ActionNext = "dev.lelonio.square.widget.media.action.NEXT"
        const val ActionPrevious = "dev.lelonio.square.widget.media.action.PREVIOUS"
        const val ActionRefresh = "dev.lelonio.square.widget.media.action.REFRESH"
    }
}

/**
 * The card's buttons, and the only way in for them.
 *
 * Not exported and with no intent filter: the PendingIntents the card carries name this class
 * explicitly, and a PendingIntent runs with the identity of the app that made it, so the launcher
 * can fire them and nothing else on the phone can reach this receiver at all. That is the whole of
 * the difference from handling them in [NowPlayingWidget], which must stay exported to be told
 * when to update, and which therefore answered a play, a pause and a skip to anybody who asked.
 */
class NowPlayingWidgetActions : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = when (intent.action) {
            NowPlayingWidget.ActionPlay -> MediaControlAction.Play
            NowPlayingWidget.ActionPause -> MediaControlAction.Pause
            NowPlayingWidget.ActionTogglePlayPause -> MediaControlAction.TogglePlayPause
            NowPlayingWidget.ActionNext -> MediaControlAction.Next
            NowPlayingWidget.ActionPrevious -> MediaControlAction.Previous
            NowPlayingWidget.ActionRefresh -> {
                NowPlayingWidgetBridge.redraw(context)
                return
            }
            else -> return
        }
        // `goAsync` because a controller takes a moment to connect, and a receiver that returns
        // before its work is done is a receiver whose process the system is free to kill mid-command.
        val pending = goAsync()
        NowPlayingWidgetBridge.command(context, action) { pending.finish() }
    }
}

/**
 * What the playback service tells the home screen, and what the home screen asks back.
 *
 * One object because the two directions share a scope and a cover: the push needs the artwork to
 * draw, and the command needs the push to follow it.
 */
object NowPlayingWidgetBridge {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + dev.lelonio.square.loggedFailures(TAG))

    /**
     * Where the cards are drawn: one at a time and in the order they were told, so that none has to be drawn under
     * [renderLock]. The app's own thread takes that lock at every piece of news, and waited there for the drawing of
     * the one before (L-5).
     */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val drawing = Dispatchers.Default.limitedParallelism(1)

    /** The last thing drawn, so a redraw with no new information does not have to ask the player. */
    @Volatile
    private var last: MediaPlaybackSnapshot? = null
    internal val displayedArtwork: String? get() = last?.artworkUri

    private val renderLock = Any()
    private val artworkEpoch = WidgetArtworkEpoch()
    private var artworkJob: Job? = null
    private var clockJob: Job? = null
    private val coverLock = Mutex()
    @Volatile
    private var cachedCover: Pair<String, Bitmap?>? = null

    internal fun onWidgetsDeleted(context: Context) {
        val remaining = AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, NowPlayingWidget::class.java))
        if (remaining.isEmpty()) synchronized(renderLock) {
            artworkEpoch.next()
            artworkJob?.cancel()
            artworkJob = null
            clockJob?.cancel()
            clockJob = null
            cachedCover = null
        }
    }

    /** Called from the service's own player listener. */
    fun push(context: Context, player: Player) = render(context, read(context, player))

    /**
     * The same song where it is, not playing any more: for a player on its way out, which nobody listens to (B-5).
     * With nothing in it any more, the card stays on what it was told last, as far on as it has counted. Nor is anything
     * waited for; but why the last wait ended is what there is to say for as long as the song is left there.
     */
    internal fun still(context: Context, player: Player) {
        val told = last ?: return
        if (told.availability != MediaPlaybackAvailability.Active) return
        val now = if (player.mediaItemCount > 0) read(context, player) else told.at(android.os.SystemClock.elapsedRealtime())
        render(context, now.copy(isPlaying = false, isBuffering = false, playbackSpeed = 0f, wait = now.wait?.takeIf { it.over },
            artwork = told.artwork.takeIf { told.artworkUri == now.artworkUri }))
    }

    /**
     * Puts the card right when it is counting from a place where the song is not any more.
     *
     * And when it is the song that stands still, with the player saying that it plays, the clock stands with it until it
     * moves: told the same place again and again, the card was drawn every two seconds, with the screen off as well.
     */
    internal fun keepPlace(context: Context, player: Player) {
        val told = last ?: return
        if (told.availability != MediaPlaybackAvailability.Active || told.mediaId != player.currentMediaItem?.mediaId ||
            player.playbackState == Player.STATE_BUFFERING) return
        val here = player.currentPosition.coerceAtLeast(0L)
        if (kotlin.math.abs(told.at(android.os.SystemClock.elapsedRealtime()).positionMs - here) <= ASTRAY_MS) return
        val now = read(context, player)
        val stands = told.clockRuns && kotlin.math.abs(here - told.positionMs) < STANDS_MS
        render(context, if (stands) now.copy(playbackSpeed = 0f) else now)
    }

    private fun read(context: Context, player: Player): MediaPlaybackSnapshot {
        val metadata = player.mediaMetadata
        val hasItem = player.currentMediaItem != null
        val artworkUri = if (hasItem) metadata.artworkUri?.toString().orEmpty() else ""
        return MediaPlaybackSnapshot(
            availability = if (hasItem) {
                MediaPlaybackAvailability.Active
            } else {
                MediaPlaybackAvailability.NoSession
            },
            title = if (hasItem) metadata.title?.toString().orEmpty() else "",
            artist = if (hasItem) metadata.artist?.toString().orEmpty() else "",
            album = metadata.albumTitle?.toString().orEmpty(),
            mediaId = player.currentMediaItem?.mediaId.orEmpty(),
            sourceLabel = "",
            packageName = context.packageName,
            isPlaying = player.playWhenReady,
            canPlayPause = hasItem && player.isCommandAvailable(Player.COMMAND_PLAY_PAUSE),
            canSkipNext = hasItem && dev.lelonio.square.playback.NextSong.available(player),
            // On the first song as well, where it starts the song over, as in the app (G2-31).
            canSkipPrevious = hasItem && dev.lelonio.square.playback.PreviousSong.available(player),
            artworkUri = artworkUri,
            artworkKey = artworkUri,
            isBuffering = hasItem && player.playbackState == Player.STATE_BUFFERING,
            positionKnown = player.currentPosition >= 0L,
            positionMs = player.currentPosition.coerceAtLeast(0L),
            durationMs = player.duration.takeIf { it > 0L } ?: 0L,
            lastPositionUpdateTimeMs = android.os.SystemClock.elapsedRealtime(),
            // What the clock on the card runs at: nothing while the song is being fetched.
            playbackSpeed = if (player.isPlaying) player.playbackParameters.speed else 0f,
            // What is waited for goes with a song that is wanted, and why it is not any more with one that is not.
            wait = dev.lelonio.square.playback.NetworkWait.line.value
                ?.takeIf { hasItem && !player.isPlaying && it.over != player.playWhenReady },
        )
    }

    /**
     * A made-up track, for the dev build's glass gallery.
     *
     * The card cannot otherwise be looked at on a machine with no Spotify account, and the layout
     * that matters is the one with something playing in it. Nothing in the app calls this.
     */
    internal fun preview(
        context: Context,
        title: String,
        artist: String,
        artworkUrl: String,
        playing: Boolean,
    ) {
        render(
            context,
            MediaPlaybackSnapshot(
                availability = MediaPlaybackAvailability.Active,
                title = title,
                artist = artist,
                mediaId = artworkUrl,
                packageName = context.packageName,
                isPlaying = playing,
                canPlayPause = true,
                canSkipNext = true,
                canSkipPrevious = true,
                artworkUri = artworkUrl,
                artworkKey = artworkUrl,
                positionMs = 61_000L,
                durationMs = 182_000L,
                lastPositionUpdateTimeMs = android.os.SystemClock.elapsedRealtime(),
                playbackSpeed = if (playing) 1f else 0f,
            ),
        )
    }

    /** Redraws from what was last pushed. For a resize, a restore, or a change of theme. */
    fun redraw(context: Context) {
        if (cachedCover?.second == null) cachedCover = null // explicit refresh retries an artwork failure
        // Where the song is by now, and not where it was when somebody last spoke of it.
        render(context, last?.at(android.os.SystemClock.elapsedRealtime())
            ?: MediaPlaybackSnapshot(MediaPlaybackAvailability.NoSession))
    }

    private fun render(context: Context, pushed: MediaPlaybackSnapshot) {
        val app = context.applicationContext
        synchronized(renderLock) {
            val token = artworkEpoch.next()
            artworkJob?.cancel()
            clockJob?.cancel()
            last = pushed
            artworkJob = scope.launch(drawing) {
                val ids = AppWidgetManager.getInstance(app).getAppWidgetIds(ComponentName(app, NowPlayingWidget::class.java))
                if (ids.isEmpty()) return@launch
                val snapshot = if (pushed.availability == MediaPlaybackAvailability.Active) pushed
                    else lastSong(app) ?: pushed
                // Publish new metadata immediately; never leave the previous cover under a new track.
                if (!artworkEpoch.isCurrent(token)) return@launch
                draw(app, ids, snapshot.copy(artwork = snapshot.artwork ?: cachedCover?.takeIf { it.first == snapshot.artworkUri }?.second), widgetSettings(app))
                val withCover = snapshot.copy(artwork = snapshot.artwork ?: cover(app, snapshot.artworkUri))
                synchronized(renderLock) {
                    if (!artworkEpoch.isCurrent(token)) return@launch
                    // An empty session stays an empty session: what is shown in its place is asked
                    // again at every redraw, and is gone with the account it belongs to.
                    if (pushed.availability == MediaPlaybackAvailability.Active) last = withCover
                    if (withCover.clockRuns) clockJob = scope.launch(drawing) { followSong(app, withCover, token) }
                }
                draw(app, ids, withCover, widgetSettings(app))
            }
        }
    }

    /**
     * One drawing, that never takes the app with it: the launcher, the system and a picture too big for them can all
     * refuse a card. That card is drawn again without the cover, which is most of what it weighs; refused again, it
     * stays as it was until the next piece of news.
     */
    internal fun draw(app: Context, ids: IntArray, snapshot: MediaPlaybackSnapshot, settings: AppSettings) {
        for (id in ids) {
            val failure = refusal(app, id, snapshot, settings) ?: continue
            android.util.Log.w(TAG, "card not drawn", failure)
            if (snapshot.artwork != null) refusal(app, id, snapshot.copy(artwork = null), settings)
                ?.let { android.util.Log.w(TAG, "nor without its cover", it) }
        }
    }

    private fun refusal(app: Context, id: Int, snapshot: MediaPlaybackSnapshot, settings: AppSettings): Throwable? = try {
        MediaWidgetUpdater.update(app, intArrayOf(id), snapshot, settings)
        null
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Throwable) {
        failure
    }

    /**
     * Moves the bar along while the song goes (G2-6).
     *
     * The time next to it needs nobody: it is the system's own clock, and counts in the launcher. A bar has no
     * such thing, so it is written again every [BAR_STEP_MS], from the position last heard and the time gone
     * by, without asking the player. Only with the screen on, and only for as long as the card shows this song.
     *
     * The last step is as long as what is left, and stops the clock with the bar, screen on or off: left to itself it
     * counted past the end of the song whenever nobody said that it was over (B-5).
     */
    private suspend fun followSong(app: Context, from: MediaPlaybackSnapshot, token: Long) {
        val power = app.getSystemService(android.os.PowerManager::class.java)
        while (true) {
            delay(minOf(BAR_STEP_MS, from.leftAt(android.os.SystemClock.elapsedRealtime())))
            val over = from.leftAt(android.os.SystemClock.elapsedRealtime()) == 0L
            if (!over && power?.isInteractive == false) continue
            val ids = AppWidgetManager.getInstance(app).getAppWidgetIds(ComponentName(app, NowPlayingWidget::class.java))
            if (ids.isEmpty()) return
            val now = from.at(android.os.SystemClock.elapsedRealtime()).let { if (over) it.copy(playbackSpeed = 0f) else it }
            synchronized(renderLock) {
                if (!artworkEpoch.isCurrent(token)) return
                last = now
            }
            draw(app, ids, now, widgetSettings(app))
            if (over) return
        }
    }

    /**
     * The song the player would go back to, paused where it was left (G2-11).
     *
     * After a restart of the phone or an update of the app nobody has pushed anything, and the card said
     * «nothing playing» over a Play that was out, while the queue was on disk and Play knew how to resume it
     * (see `MediaBrowseTree.widgetTransport`). Read from that same queue, and only while it is this
     * account's: signing out clears it, and the card with it.
     */
    internal fun lastSong(context: Context): MediaPlaybackSnapshot? {
        if (!widgetSettings(context).mediaWidgetKeepLastSong || !canResume(context)) return null
        val saved = runCatching { dev.lelonio.square.data.PlaybackStore(context).load() }.getOrNull() ?: return null
        val row = saved.shuffleOrder?.getOrNull(saved.index) ?: saved.index
        val track = saved.tracks.getOrNull(row) ?: return null
        val artwork = track.artworkUrl.orEmpty()
        return MediaPlaybackSnapshot(
            availability = MediaPlaybackAvailability.Active,
            title = track.name,
            artist = track.artist,
            mediaId = track.uri,
            packageName = context.packageName,
            isPlaying = false,
            canPlayPause = true,
            // There is a song to go back to and no player yet to skip in.
            canSkipNext = false,
            canSkipPrevious = false,
            artworkUri = artwork,
            artworkKey = artwork,
            positionMs = saved.positionMs.coerceAtLeast(0L),
            durationMs = track.durationMs,
            lastPositionUpdateTimeMs = android.os.SystemClock.elapsedRealtime(),
            isFromCache = true,
        )
    }

    /** Whether Play has an account to resume for. Replaced by the tests, which have none. */
    internal var canResume: (Context) -> Boolean = dev.lelonio.square.playback.ColdMediaButtonReceiver::hasAccountAccess

    /**
     * The sleeve, decoded once however many cards are asking.
     *
     * Behind a lock and with the last one kept: several widgets update at the same instant on a
     * change of track, and Coil's disk cache hands the editor for an entry to one writer and
     * refuses the others — so without this, some of them come back empty and draw a blank frame
     * while one draws the cover. It looks like a flaky network and is a race.
     */
    private suspend fun cover(context: Context, url: String): Bitmap? {
        if (url.isEmpty()) return null
        return coverLock.withLock {
            val cached = cachedCover
            if (cached != null && cached.first == url) return@withLock cached.second
            fetchCover(context, url).also { cachedCover = url to it }
        }
    }

    private suspend fun fetchCover(context: Context, url: String): Bitmap? =
        withTimeoutOrNull(COVER_TIMEOUT_MS) {
            runCatching {
                // The app's own loader: it has the disk cache the rest of the app has been filling,
                // so a cover that has been on screen is already here.
                val request = ImageRequest.Builder(context)
                    .data(url)
                    .size(COVER_PX)
                    .scale(Scale.FILL)
                    .allowHardware(false)
                    .build()
                (context.imageLoader.execute(request).drawable
                    as? android.graphics.drawable.BitmapDrawable)?.bitmap
            }.getOrElse { error ->
                if (error is CancellationException) throw error
                null
            }
        }

    /**
     * One of the buttons.
     *
     * A controller is built here and let go again, which sounds wasteful and is the only correct
     * thing to do: a widget has no process of its own to hold one in, and a session connection is
     * also what *starts* the service when the music has been stopped long enough for it to have gone
     * away.
     */
    fun command(context: Context, action: MediaControlAction, onDone: () -> Unit) {
        val app = context.applicationContext
        // Capture before waiting, so logout/relogin cannot redirect this button to another account.
        val accountEpoch = PlaybackService.mediaAccountEpoch
        scope.launch(Dispatchers.Main.immediate) {
            try {
                i06WithLeasedController(
                    PlaybackService.connections,
                    CONNECT_TIMEOUT_MS,
                    connect = {
                        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
                        MediaController.Builder(app, token).buildAsync()
                    },
                    release = { MediaController.releaseFuture(it) },
                    isCurrent = { PlaybackService.mediaAccountEpoch == accountEpoch },
                ) { controller ->
                    check(controller.isConnected)
                    val args = Bundle().apply {
                        putLong(I06_WIDGET_ACCOUNT_EPOCH, accountEpoch)
                        putString(I06_WIDGET_ACTION, when (action) {
                            MediaControlAction.Play -> "play"
                            MediaControlAction.Pause -> "pause"
                            MediaControlAction.TogglePlayPause -> "toggle"
                            MediaControlAction.Next -> "next"
                            MediaControlAction.Previous -> "previous"
                        })
                    }
                    val result = controller.sendCustomCommand(
                        androidx.media3.session.SessionCommand(I06_WIDGET_TRANSPORT, Bundle.EMPTY), args).await()
                    check(result.resultCode == androidx.media3.session.SessionResult.RESULT_SUCCESS) {
                        "Widget command rejected: ${result.resultCode}"
                    }
                    // The service pushes its real state when the command lands. A newly connected
                    // controller must not replace the card with its transient empty timeline.
                    // A Pause that found the music stopped changes nothing there, and nobody would say it: the
                    // card that offered it is an old one, left by a process that has gone.
                    if (action == MediaControlAction.Pause) redraw(app)
                }
            } catch (_: Exception) {
                val strings = (app as dev.lelonio.square.SquareApplication).language.wrap(app)
                android.widget.Toast.makeText(strings, dev.lelonio.square.R.string.wf_i06_widget_unavailable,
                    android.widget.Toast.LENGTH_LONG).show()
            } finally {
                onDone()
            }
        }
    }

    /** How often the bar is written again while a song goes. */
    private const val TAG = "NowPlayingWidget"
    private const val BAR_STEP_MS = 20_000L
    /** How far from the song the card may count: more than the player's own corrections, less than anybody sees. */
    private const val ASTRAY_MS = 1_500L
    /** And how little a song has moved meanwhile that is not moving. */
    private const val STANDS_MS = 300L
    private const val COVER_PX = 512
    private const val COVER_TIMEOUT_MS = 5_000L
    private const val CONNECT_TIMEOUT_MS = 4_000L
}
