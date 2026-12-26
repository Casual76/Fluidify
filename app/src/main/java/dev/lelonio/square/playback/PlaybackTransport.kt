package dev.lelonio.square.playback

import androidx.media3.common.Player
import dev.lelonio.square.backend.spotify.SpotifyVideoMode
import dev.lelonio.square.data.ConnectCommandLease
import dev.lelonio.square.data.RemoteConnect
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Only adjacent, waiting Play/Pause gestures may replace one another. */
internal class SpeakerCommands {
    private val queue = ArrayDeque<Turn>()
    private var latest: Turn? = null

    @Synchronized fun changingOutput() = queue.any { it.changesOutput }

    @Synchronized fun next(replaceable: Boolean, changesOutput: Boolean = false): Turn {
        val replaced = if (replaceable && queue.size > 1 && queue.last().replaceable) queue.removeLast() else null
        val turn = Turn(replaceable, changesOutput)
        queue.addLast(turn)
        latest = turn
        if (queue.size == 1) turn.ready.complete(true)
        replaced?.ready?.complete(false)
        return turn
    }

    inner class Turn(val replaceable: Boolean, val changesOutput: Boolean) {
        val ready = CompletableDeferred<Boolean>()
        fun current() = synchronized(this@SpeakerCommands) { latest === this }

        suspend fun <T> run(block: suspend () -> T): T {
            try {
                if (!ready.await()) throw CancellationException("Speaker command superseded")
                currentCoroutineContext().ensureActive()
                return block()
            } finally {
                val next = synchronized(this@SpeakerCommands) {
                    if (queue.remove(this)) queue.firstOrNull() else null
                }
                next?.ready?.complete(true)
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
     * One send to the device the listener saw. The 7 s wait also bounds an older or stalled native worker.
     * A late receipt never changes playback: only the Connect update says whether the music moved.
     */
    internal suspend fun setRemotePlaying(
        scope: CoroutineScope,
        deviceId: String,
        playing: Boolean,
        lease: ConnectCommandLease,
    ): Boolean {
        // It does not go through the session's own player, which says so of every other pause; a Play is no change of mind.
        if (!playing) SpokenRequest.decided()
        val send = scope.async(Dispatchers.IO) {
            RemoteConnect.setPlaying(deviceId, playing, lease) {
                val target = RemoteConnect.projection.value
                isActive && target.elsewhere && target.activeDeviceId == deviceId
            }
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
