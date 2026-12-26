package dev.pampa.fluidify.wear.playback

import android.util.Log
import dev.pampa.fluidify.wear.protocol.RepeatMode
import dev.pampa.fluidify.wear.standalone.EngineStatus
import dev.pampa.fluidify.wear.standalone.LocalControls
import dev.pampa.fluidify.wear.standalone.LocalOutput
import dev.pampa.fluidify.wear.standalone.Standalone
import dev.pampa.fluidify.wear.standalone.WatchDecisions
import dev.lelonio.square.nativecore.NativeBridge
import dev.pampa.fluidify.wear.protocol.AckErrors
import dev.pampa.fluidify.wear.protocol.PlaybackSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Where the music the watch is showing comes from. */
enum class PlaybackMode {
    /** The phone (or a Connect device the phone controls). */
    PHONE,

    /** The watch itself. */
    WATCH,
}

/**
 * The one set of controls the screens use, pointed at whichever player is in
 * front: the phone, or the watch's own.
 *
 * Moving between them is Spotify Connect's job, which already knows how to
 * carry a queue and a position from one device to another. Moving here starts
 * the watch's engine (so the watch is a Connect device) and asks the phone to
 * transfer to it; moving back asks the phone to take over again. Nothing about
 * the queue has to be re-sent by hand.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ActivePlayback(
    private val scope: CoroutineScope,
    private val remote: PhoneRemote,
    private val localFactory: () -> LocalControls,
    private val standalone: () -> Standalone,
    /** The same that [LocalControls] and the player's service go by. */
    private val decisions: WatchDecisions,
    /** Whether the watch keeps [uri] on its own disk. */
    private val keptOnWatch: (String) -> Boolean = { false },
) : PlaybackControls {
    private val local: LocalControls by lazy(localFactory)

    private val _mode = MutableStateFlow(PlaybackMode.PHONE)
    val mode: StateFlow<PlaybackMode> = _mode.asStateFlow()

    private val front: PlaybackControls get() = if (_mode.value == PlaybackMode.WATCH) local else remote

    override val nowPlaying: StateFlow<NowPlaying> = _mode
        .flatMapLatest { if (it == PlaybackMode.WATCH) local.nowPlaying else remote.nowPlaying }
        .stateIn(scope, SharingStarted.Eagerly, remote.nowPlaying.value)

    private val _errors = MutableSharedFlow<String>(extraBufferCapacity = 4)
    override val errors: SharedFlow<String> = _errors.asSharedFlow()

    init {
        decisions.onDecided = ::decidedOtherwise
        decisions.onHeadphonesGone = ::headphonesGone
        scope.launch {
            _mode.flatMapLatest { mode ->
                if (mode == PlaybackMode.WATCH) merge(remote.errors, local.errors) else remote.errors
            }.collect(_errors::tryEmit)
        }
        scope.launch {
            remote.nowPlaying.collect { phone ->
                if (_mode.value != PlaybackMode.WATCH) return@collect
                if (moveJob?.isActive == true || holdWatchAfterHandback) {
                    // Snapshots received during the explicit handoff belong to that move.
                    val news = phone.snapshot?.takeIf { it.seq > watchSelectionSeq } ?: return@collect
                    watchSelectionSeq = news.seq
                    if (news.source == PlaybackSource.PHONE) pausedThere.value = !phone.plays
                    else if (phone.plays) pausedThere.value = false
                    return@collect
                }
                if (PhonePlaybackPriority.shouldFollow(phone, standalone().prefs.deviceId, watchSelectionSeq, System.currentTimeMillis())) {
                    // The phone started playing: stop the local session now, including its radio lease.
                    _mode.value = PlaybackMode.PHONE
                    local.stop()
                }
            }
        }
    }

    private val _moving = MutableStateFlow(false)

    /** True while the music is being moved onto the watch: the player says so instead of nothing. */
    val moving: StateFlow<Boolean> = _moving.asStateFlow()

    private var moveJob: Job? = null

    /** The [moveJob] that brings the phone's music here, for as long as it does; see [decidedOtherwise]. */
    private var arriving: Job? = null

    /** [listenHere], while it waits for the headphones. */
    private var listening: Job? = null
    private var watchSelectionSeq = Long.MIN_VALUE

    /**
     * What the phone last said of its own player since the move here was asked for: that it is paused. Only by its word,
     * for one that has gone out of range is shown paused too, once its song would be over. A phone that has just given
     * the music away can say so as well, and then that another device plays: so it is looked at before the music is asked
     * for and when the time for it to come has passed, and not as it is said.
     */
    private val pausedThere = MutableStateFlow(false)

    // An unconfirmed handback may finish in non-interruptible JNI later. Its snapshots cannot
    // authorize stopping the watch. A new explicit output choice or confirmed handback can.
    private var holdWatchAfterHandback = false
    private var moveRevision = 0L

    /**
     * The listener has decided something else ([WatchDecisions]) while the phone's music was on its way here, or while
     * the headphones for it were: it does not come. Giving the music back to the phone is no part of this.
     */
    private fun decidedOtherwise(silence: Boolean) {
        listening?.cancel()
        if (!comesNoMore()) return
        if (!silence) {
            // Other music, for this same player: once it plays the phone's stops, and until then it is not news.
            moveJob = scope.launch { if (playingHere()) pausePhone() }
        } else if (nothingHere()) {
            // The music is still the phone's, or the phone is just sending it: it is paused wherever it is.
            backToPhone()
            if (remote.nowPlaying.value.plays) remote.pause()
        }
    }

    /**
     * The headphones the phone's music was coming to have gone, for a moment or for good: it does not come, and nobody has
     * asked the phone for silence, so there it goes on. Music that has just come is paused by the player, as at any time.
     */
    private fun headphonesGone() {
        if (!comesNoMore() || playingNow()) return
        // Nor does the same song, if it was being begun here by hand. It is no pause for the phone: nothing is coming now.
        decisions.silence()
        if (nothingHere()) backToPhone()
        _errors.tryEmit(NO_OUTPUT)
    }

    /** Gives up the phone's music that was on its way here; false when none was. */
    private fun comesNoMore(): Boolean {
        val coming = arriving?.takeIf { it.isActive } ?: return false
        arriving = null
        coming.cancel()
        _moving.value = false
        return true
    }

    private fun nothingHere(): Boolean = local.nowPlaying.value.snapshot?.track == null

    /** Paused on the phone while its music was coming: there is none to bring any more. What has come of it stays, paused. */
    private fun overOnThePhone(): Boolean {
        if (!pausedThere.value) return false
        Log.i(TAG, "paused on the phone meanwhile; not moved")
        if (nothingHere()) backToPhone()
        return true
    }

    /**
     * The phone's own player, and only if it still plays: a pause, not a toggle, and never sent while the phone shows a
     * Connect device. That device may now be this watch, and "pause" would stop the music that just arrived.
     */
    private fun pausePhone() {
        val now = remote.nowPlaying.value
        if (now.snapshot?.source == PlaybackSource.PHONE && now.plays) remote.pause()
    }

    private val NowPlaying.plays: Boolean get() = snapshot?.let { it.isPlaying || it.playWhenReady } == true

    /**
     * «Ascolta qui»: the music moves to the [headphones], which may be a moment away. What is asked for is what there
     * was at the tap: the phone's music if it was playing, the last thing the watch played if not. A pause before they
     * come, or anything else chosen here or on the phone, takes its place, and nothing moves. (Next and Previous are the
     * same music, a song further on.) Main thread.
     */
    fun listenHere(headphones: suspend () -> LocalOutput?) {
        val phonePlayed = remote.nowPlaying.value.plays
        val atTheTap = phonePlayed to local.nowPlaying.value.plays
        listening?.cancel()
        listening = scope.launch {
            val otherwise = launch {
                combine(remote.nowPlaying, local.nowPlaying) { phone, watch -> phone.plays to watch.plays }.first { it != atTheTap }
                listening?.cancel()
            }
            val output = headphones()
            otherwise.cancel()
            // From here on it is a move like any other.
            listening = null
            // The phone's music follows if there was some; if not, the last thing the watch played starts, with no
            // handoff to pull anything over it. Nothing starts when the headphones have gone since the question was
            // put: it was about them, and never about the speaker.
            if (moveToWatch(output, fromPhone = true, handoff = phonePlayed) && !phonePlayed) local.resumeLast()
        }
    }

    /**
     * Plays on the watch, through [output]. Whatever the phone was playing follows, once the
     * watch's engine is a Connect device the account can see.
     *
     * Three ways to get the music here, tried in order until the watch is actually playing:
     *
     *  1. the phone sends it, with Spotify's transfer call, after republishing its queue as
     *     something the watch can resolve — the same road the phone's own device picker takes;
     *  2. the watch pulls it, with the transfer librespot makes when a device asks for the music
     *     itself;
     *  3. the watch starts the same playlist at the same song and position by itself, and the phone
     *     is paused — a handoff by hand, for the case where Spotify will not move it at all.
     *
     * A failure of all three is said on the watch (see [errors]) rather than leaving the player
     * waiting on "pick something to play", which is what the first version did.
     *
     * False when there is nowhere to play, already said: whoever asked starts nothing after it, or it
     * would come out of the speaker with the player still showing the phone.
     */
    fun moveToWatch(output: LocalOutput?, fromPhone: Boolean = false, handoff: Boolean = true): Boolean {
        listening?.cancel()
        val parts = standalone()
        if (output == null) {
            // No headphones, and the speaker is off in the settings: nowhere to play. Said, rather
            // than started and left to the system's default, which is the speaker.
            _errors.tryEmit(NO_OUTPUT)
            return false
        }
        // The phone's music, asked for by whoever is on the phone, and a watch that is still of who was there before.
        if (handoff && parts.auth.phoneIsAnothers) {
            _errors.tryEmit(AckErrors.TRANSFER)
            return false
        }
        parts.router.choose(output)
        // Already the watch: picking headphones or the speaker in the output list only moves the
        // sound, which the service follows by itself. A request from the phone still moves its music.
        if (holdWatchAfterHandback) {
            moveRevision++
            moveJob?.cancel()
            _moving.value = false
            holdWatchAfterHandback = false
            watchSelectionSeq = remote.nowPlaying.value.snapshot?.seq ?: Long.MIN_VALUE
        }
        if (_mode.value == PlaybackMode.WATCH && !fromPhone) return true
        watchSelectionSeq = remote.nowPlaying.value.snapshot?.seq ?: Long.MIN_VALUE
        _mode.value = PlaybackMode.WATCH
        val phone = remote.nowPlaying.value
        val wasPlaying = if (handoff) phone.snapshot?.takeIf { it.track != null && (it.isPlaying || it.playWhenReady) } else null
        // The phone's music is on its way: a queue left here by a rest must not come back over it.
        if (wasPlaying != null) local.forgetQueueAtRest()
        local.connect()
        // A start that failed before (the phone away, no network) is tried again now.
        parts.engine.requestRetry()
        // The last move first: it is this one that takes its place, and not a choice against it.
        moveJob?.cancel()
        pausedThere.value = false
        val asked = decisions.chosen()
        moveJob = scope.launch {
            val wait = if (parts.engine.firstSignIn) FIRST_SIGN_IN_WAIT_MS else ENGINE_WAIT_MS
            val status = withTimeoutOrNull(wait) {
                parts.engine.status.first { it != EngineStatus.OFF && it != EngineStatus.STARTING }
            }
            if (status != EngineStatus.RUNNING) {
                Log.w(TAG, "watch engine not up: $status")
                _errors.tryEmit(engineError(status))
                backToPhone()
                return@launch
            }
            if (wasPlaying == null) return@launch
            _moving.value = true
            try {
                if (!parts.engine.awaitConnected(CONNECT_WAIT_MS)) Log.w(TAG, "watch not in Connect yet; trying anyway")
                if (overOnThePhone()) return@launch
                val watchId = parts.prefs.deviceId
                val phoneWas = remote.account()
                val transfer = remote.prepareTransfer(watchId)
                if (remote.awaitTransfer(transfer) && playingHere()) return@launch
                // The phone changed account before the watch could hear of it: what follows would play its music as
                // whoever was there before.
                if (transfer.accountRefused && !parts.auth.phoneIsStillOurs(phoneWas) || parts.auth.phoneIsAnothers) {
                    Log.i(TAG, "the phone is of another account; not moved")
                    _errors.tryEmit(AckErrors.TRANSFER)
                    backToPhone()
                    return@launch
                }
                // A transfer that landed late counts too: every step first looks.
                if (playingNow() || overOnThePhone()) return@launch
                Log.i(TAG, "the phone's transfer did not start the watch; pulling")
                try {
                    withContext(Dispatchers.IO) { NativeBridge.pullPlayback() }
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (refused: Exception) {
                    Log.i(TAG, "pull refused: ${refused.message}")
                }
                if (playingHere() || overOnThePhone()) return@launch
                Log.i(TAG, "pull did not start the watch; starting the same song here")
                // The phone gives nothing away any more: a pause there is the listener's, and the song being read falls with it.
                val pause = launch { pausedThere.first { it }; decisions.silence() }
                val started = startHere(asked, wasPlaying, resumePosition(phone)) && playingHere()
                pause.cancel()
                if (started) {
                    pausePhone()
                    return@launch
                }
                _errors.tryEmit(AckErrors.TRANSFER)
                // Nothing moved: the phone still has the music, and the player shows it again.
                backToPhone()
            } finally {
                _moving.value = false
            }
        }
        arriving = moveJob.takeIf { wasPlaying != null }
        return true
    }

    /** A move that did not happen: the phone is the player again, and the watch's lets go. */
    private fun backToPhone() {
        if (_mode.value != PlaybackMode.WATCH) return
        _mode.value = PlaybackMode.PHONE
        local.disconnect()
    }

    private fun playingNow(): Boolean =
        local.nowPlaying.value.snapshot?.let { it.track != null && (it.isPlaying || it.playWhenReady) } == true

    /** Waits a little for the watch's own player to be playing something. */
    private suspend fun playingHere(): Boolean = withTimeoutOrNull(START_WAIT_MS) {
        local.nowPlaying.first { now -> now.snapshot?.let { it.track != null && (it.isPlaying || it.playWhenReady) } == true }
        true
    } ?: false

    /**
     * Where the phone's song is now, for starting it here by hand: 0 near its end (a snapshot
     * older than the rest of the song says the position ran out, and seeking there would skip it).
     */
    private fun resumePosition(phone: NowPlaying): Long {
        val duration = phone.snapshot?.track?.durationMs ?: 0
        val position = phone.positionAt(System.currentTimeMillis())
        return if (duration > 0 && position >= duration - RESUME_END_MARGIN_MS) 0 else position
    }

    /**
     * The handoff by hand: the phone's playlist at the phone's song, from where it was. Still the move [asked] for, and
     * not a choice of its own: it would come after a pause, and win over it.
     */
    private fun startHere(asked: Int, snapshot: dev.pampa.fluidify.wear.protocol.PlaybackSnapshot, positionMs: Long): Boolean {
        val track = snapshot.track ?: return false
        val context = snapshot.context?.uri ?: track.uri
        local.start(asked, context, startTrackUri = track.uri, shuffle = snapshot.shuffle, label = snapshot.context?.label.orEmpty())
        scope.launch {
            if (playingHere() && decisions.stands(asked) && positionMs > RESUME_MIN_MS) local.seekTo(positionMs)
        }
        return true
    }

    /**
     * Hands the music back to the phone (or to [deviceId], a Connect device the phone can reach).
     *
     * The player switches once the phone has taken it, not before: a transfer that failed (the
     * phone away, music the account cannot see because it plays from the watch's downloads) used
     * to leave the watch playing in the background while the player showed and drove the phone.
     */
    fun moveToPhone(deviceId: String) {
        moveJob?.cancel()
        // A list still being read for the watch would play here with the music gone, or going, elsewhere.
        decisions.chosen()
        val revision = ++moveRevision
        val request = remote.prepareTransfer(deviceId)
        holdWatchAfterHandback = _mode.value == PlaybackMode.WATCH
        _moving.value = true
        moveJob = scope.launch {
            try {
                val confirmed = remote.awaitTransfer(request) {
                    if (moveRevision == revision) {
                        // I05/I11's positive ACK follows actual consumer acquisition. Commit the
                        // front and stop under the same captured phone-account admission.
                        _mode.value = PlaybackMode.PHONE
                        local.stopAfterTransfer()
                        holdWatchAfterHandback = false
                    }
                }
                if (!confirmed && moveRevision == revision) _errors.tryEmit(AckErrors.TRANSFER)
            } finally {
                if (moveRevision == revision) _moving.value = false
            }
        }
    }

    /**
     * The phone signed out, so the watch does too: its own playback stops, the engine goes, and
     * only then is the credential deleted — under a running engine it could be written back.
     */
    suspend fun signedOut(forgetCredentials: suspend () -> Unit = { standalone().auth.signOut() }) {
        listening?.cancel()
        val parts = standalone()
        // Set by who is going: it would stop the music of whoever comes after.
        local.sleep(cancel = true)
        if (_mode.value == PlaybackMode.WATCH || local.isConnected) {
            moveRevision++
            moveJob?.cancel()
            _moving.value = false
            holdWatchAfterHandback = false
            local.stop()
            _mode.value = PlaybackMode.PHONE
            withTimeoutOrNull(SIGN_OUT_WAIT_MS) { parts.engine.status.first { it == EngineStatus.OFF } }
        }
        withContext(Dispatchers.IO) { forgetCredentials() }
    }

    override fun transfer(deviceId: String) {
        when {
            deviceId == LocalControls.WATCH_DEVICE_ID -> moveToWatch(standalone().router.bestNow())
            _mode.value == PlaybackMode.WATCH -> moveToPhone(deviceId)
            else -> {
                decisions.chosen()
                remote.transfer(deviceId)
            }
        }
    }

    override fun togglePlay() = setPlaying(nowPlaying.value.snapshot?.let { !it.isPlaying && !it.playWhenReady } ?: true)
    override fun setPlaying(playing: Boolean) {
        if (playing) listening?.cancel() else {
            val before = _mode.value
            decisions.silence()
            // It was the phone's music, on its way here: it has been paused there.
            if (_mode.value != before) return
        }
        front.setPlaying(playing)
    }
    override fun next() = front.next()
    override fun previous() = front.previous()
    private val _visualSeek = MutableStateFlow(0L)
    val visualSeek: StateFlow<Long> = _visualSeek.asStateFlow()
    override fun seekTo(positionMs: Long) { _visualSeek.value++; front.seekTo(positionMs) }
    override fun setShuffle(enabled: Boolean) = front.setShuffle(enabled)
    override fun setRepeat(mode: RepeatMode) = front.setRepeat(mode)
    override fun setLiked(liked: Boolean) = front.setLiked(liked)
    override fun playContext(contextUri: String, startTrackUri: String?, shuffle: Boolean, label: String, startCopy: Int) {
        decisions.chosen()
        // No phone to play it on, but the watch has it: play it here, which is the point
        // of keeping it.
        // Known to be away, not merely not heard from yet: a cold start says UNKNOWN for a moment.
        val phoneAway = remote.nowPlaying.value.link in PHONE_AWAY
        if (_mode.value == PlaybackMode.PHONE && phoneAway && keptOnWatch(contextUri)) {
            // What was picked, not a handoff: the phone's last word (stale, or music still going
            // at home) must not be pulled over the playlist the listener just chose.
            if (moveToWatch(standalone().router.bestNow(), handoff = false)) local.playContext(contextUri, startTrackUri, shuffle, label, startCopy)
            return
        }
        front.playContext(contextUri, startTrackUri, shuffle, label, startCopy)
    }
    override fun playQueueIndex(index: Int, uri: String) {
        decisions.chosen()
        front.playQueueIndex(index, uri)
    }
    override suspend fun addToQueue(uri: String): Boolean {
        val onWatch = _mode.value == PlaybackMode.WATCH
        // Of the watch's own player, and not the account the phone has last said: at a sign-out the next one is known a
        // moment before this player has stopped. And taken now, for the watch may look for the song for a while.
        val owner = if (onWatch) local.owner() else null
        if (front.addToQueue(uri)) return true
        // The phone took the music back while the watch's player was waking: its queue is the queue now.
        return onWatch && _mode.value == PlaybackMode.PHONE && remote.addToQueueOf(owner, uri)
    }
    override fun startRadio() {
        decisions.chosen()
        front.startRadio()
    }
    override fun setVolume(level: Float, deviceId: String?) = front.setVolume(level, deviceId)
    override fun sleep(minutes: Int?, atTrackEnd: Boolean, cancel: Boolean) = front.sleep(minutes, atTrackEnd, cancel)
    override suspend fun addToPlaylist(playlistUri: String, trackUri: String): Boolean = front.addToPlaylist(playlistUri, trackUri)

    companion object {
        private const val TAG = "ActivePlayback"

        /** Wi-Fi coming up plus a handshake with a credential the watch already has. */
        private const val ENGINE_WAIT_MS = 30_000L

        /** A first sign-in: Wi-Fi (12 s), the phone's token (up to 20 s) and the handshake. */
        private const val FIRST_SIGN_IN_WAIT_MS = 50_000L

        /** Closer than this to the end of the phone's song, starting it here begins from the top. */
        private const val RESUME_END_MARGIN_MS = 5_000L

        private val PHONE_AWAY = setOf(
            dev.pampa.fluidify.wear.link.LinkStatus.UNREACHABLE,
            dev.pampa.fluidify.wear.link.LinkStatus.NOT_FOUND,
            dev.pampa.fluidify.wear.link.LinkStatus.NO_ANSWER,
        )

        /** Watch-side reasons a move did not happen; see ErrorMessages. */
        const val NO_OUTPUT = "no-output"
        const val ENGINE_NEEDS_PHONE = "engine-needs-phone"
        const val ENGINE_SIGNED_OUT = "engine-signed-out"
        const val ENGINE_PREMIUM = "engine-premium"
        const val ENGINE_FAILED = "engine-failed"

        /**
         * Spotify refusing the keys songs need, while the watch plays by itself (C18): once
         * for a run of refusals, as on the phone; the second when it refuses this account
         * whatever is tried. Said by the player through WearApp.onPlaybackRefused.
         */
        const val KEY_REFUSED = "key-refused"
        const val KEY_REFUSED_ACCOUNT = "key-refused-account"

        /** The songs left are not to be had with this account: the watch's own player has stopped. */
        const val NOTHING_PLAYABLE = "nothing-playable"

        /** A song of a list kept here that has not come to the watch yet, and cannot be had without. */
        const val NOT_ON_WATCH = "not-on-watch"

        /** Play on the watch with the music on another device, which keeps it. */
        const val MUSIC_ELSEWHERE = "music-elsewhere"

        fun keyRefusal(accountWide: Boolean): String = if (accountWide) KEY_REFUSED_ACCOUNT else KEY_REFUSED

        fun engineError(status: EngineStatus?): String = when (status) {
            EngineStatus.NEEDS_PHONE -> ENGINE_NEEDS_PHONE
            EngineStatus.SIGNED_OUT -> ENGINE_SIGNED_OUT
            EngineStatus.PREMIUM_REQUIRED -> ENGINE_PREMIUM
            else -> ENGINE_FAILED
        }

        /** From "engine started" to "the account can see the watch". */
        private const val CONNECT_WAIT_MS = 20_000L

        /** How long a transfer gets to make the watch's player start. */
        private const val START_WAIT_MS = 6_000L

        /** How long a sign-out waits for the engine to stop before deleting what it signed in with. */
        private const val SIGN_OUT_WAIT_MS = 5_000L

        /** Below this, starting from the top is as good as resuming. */
        private const val RESUME_MIN_MS = 3_000L
    }
}
