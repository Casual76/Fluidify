package dev.lelonio.square.playback

import androidx.media3.common.Player
import dev.lelonio.square.backend.spotify.SpotifyVideoMode
import dev.lelonio.square.data.ConnectCommandLease
import dev.lelonio.square.data.RemoteConnect
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** One native call at a time. Only the last waiting gesture can follow it, in listener arrival order. */
internal class SpeakerCommands {
    private val sending = Mutex()
    private var latest: Turn? = null

    @Synchronized fun next() = Turn().also { turn ->
        val replaced = latest
        latest = turn
        replaced?.waiting?.cancel()
    }

    inner class Turn {
        var waiting: Job? = null
        fun current() = synchronized(this@SpeakerCommands) { latest === this }

        suspend fun send(block: () -> Boolean): Boolean {
            val job = currentCoroutineContext()[Job]
            synchronized(this@SpeakerCommands) {
                if (latest !== this) return false
                waiting = job
            }
            return sending.withLock {
                synchronized(this@SpeakerCommands) {
                    if (latest !== this) return false
                    waiting = null
                }
                block()
            }
        }
    }
}

/**
 * Transport shared by the watch and the phone's own buttons.
 *
 * The player's generic `seekToNext()`/`seekToPrevious()` are not that: "previous" past three
 * seconds restarts the song, and a session mirroring another Connect device with a one-item window
 * ignores both. The phone's buttons go to the next or previous *item*, tell the other device
 * directly when the music is playing there, and step through the video's own list in video mode
 * (SquareApp's player callbacks). This is the same three roads.
 */
object PlaybackTransport {

    /**
     * One send to the device the listener saw. JNI can block for 30 s, longer than the watch's 8 s
     * command budget. Await the worker from the caller so a timeout can answer without waiting for JNI.
     * A late receipt never changes playback: only the Connect update says whether the music moved.
     */
    internal suspend fun setRemotePlaying(
        scope: CoroutineScope,
        deviceId: String,
        playing: Boolean,
        lease: ConnectCommandLease,
        turn: SpeakerCommands.Turn? = null,
    ): Boolean {
        val send = scope.async(Dispatchers.IO) {
            fun submit() = RemoteConnect.setPlaying(deviceId, playing, lease) {
                val target = RemoteConnect.projection.value
                isActive && target.elsewhere && target.activeDeviceId == deviceId
            }
            // Hold the mutex on the IO worker, including when a timed-out JNI call is still returning.
            if (turn == null) submit() else turn.send(::submit)
        }
        return try {
            withTimeoutOrNull(7_000L) { send.await() } == true
        } catch (cancelled: CancellationException) {
            currentCoroutineContext().ensureActive()
            false
        } catch (_: Exception) {
            false
        } finally {
            send.cancel()
        }
    }

    /**
     * Skips forward or back. False when nothing happened: nothing loaded, the end of a queue that
     * does not repeat, or the other device not taking the command — each of which used to be
     * acknowledged to the watch as done.
     */
    suspend fun skip(player: Player, forward: Boolean): Boolean {
        if (SpotifyVideoMode.enabled.value) {
            SpotifyVideoMode.skip(forward)
            return true
        }
        val remote = RemoteConnect.playback.value
        if (RemoteConnect.elsewhereActive.value && remote != null) {
            return withContext(Dispatchers.IO) {
                if (forward) RemoteConnect.next(remote.deviceId) else RemoteConnect.previous(remote.deviceId)
            }
        }
        if (player.mediaItemCount == 0) return false
        if (forward) {
            if (!player.hasNextMediaItem()) return false
            player.seekToNextMediaItem()
        } else if (player.hasPreviousMediaItem()) {
            player.seekToPreviousMediaItem()
        } else {
            // The first song of the list: back to its start, which is what the button does too.
            player.seekTo(0)
        }
        return true
    }
}
