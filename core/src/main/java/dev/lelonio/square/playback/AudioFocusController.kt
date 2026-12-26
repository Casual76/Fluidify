package dev.lelonio.square.playback

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import androidx.core.content.ContextCompat
import java.lang.ref.WeakReference

/**
 * One Android media focus request per process. Players can overlap briefly while a new
 * output warms up or the old one fades away. Each keeps its own pause and volume controls.
 * All operations and Android callbacks run on the player's main thread.
 */
class AudioFocusController(
    context: Context,
    private val onPause: () -> Unit,
    private val onResume: () -> Unit,
    private val onDuck: (ducked: Boolean) -> Unit,
    /** Includes a requested play still loading, but excludes an already requested pause. */
    private val isPlaybackIntended: () -> Boolean = { true },
) {
    companion object {
        /** How many times Android has said no, to any player: nothing starts then, and the player has no other word for it. */
        var refusals = 0
            private set
    }

    private val shared = MediaFocus.forApp(context.applicationContext)
    private var request = shared.request
    private var holdsFocus = false

    var isPlaybackSuppressed: Boolean = false
        private set
    var foreignAttenuationActive: Boolean = false
        private set

    private val airPodsObservers = java.util.concurrent.CopyOnWriteArraySet<() -> Unit>()
    /** Observation only: includes loss/duck/noisy, even without a Player state change. */
    fun observeAirPodsFocus(changed: () -> Unit): java.io.Closeable {
        airPodsObservers.add(changed)
        return java.io.Closeable { airPodsObservers.remove(changed) }
    }
    private fun notifyAirPodsFocus() { airPodsObservers.forEach { runCatching { it() } } }

    /** Another app is heard: nobody here has the output, and there is music on it. */
    val anotherAppSounds: Boolean get() = shared.players.isEmpty() && shared.audioManager.isMusicActive

    /**
     * Only the listener's play may ask Android to take focus back during an interruption.
     * An engine echo, even from a newly created player, must wait for the call to end.
     */
    fun requestFocus(takeBack: Boolean = true): Boolean {
        val first = shared.players.isEmpty()
        if (shared.interrupted && !takeBack) return false
        val joins = !holdsFocus
        request = shared.request
        if (first || shared.interrupted) {
            if (shared.audioManager.requestAudioFocus(request) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                refusals++
                return false
            }
            if (!first) {
                // A new play supersedes the one automatic resume, even if Android later sends GAIN.
                shared.resume = null
                // In before the others hear of it: one that leaves meanwhile is not the last.
                if (joins) join()
                shared.change(AudioManager.AUDIOFOCUS_GAIN, taking = this, joins = joins)
                // Let go of meanwhile, by somebody who heard of it.
                if (!holdsFocus) return false
            }
        }
        if (joins) {
            join()
            if (shared.ducked) {
                onFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)
            } else if (foreignAttenuationActive) {
                onFocusChange(AudioManager.AUDIOFOCUS_GAIN)
            }
        }
        // Playing by its own word while the end of the call is told around: no second play after it. Not told yet
        // it is still held back, and an echo of its engine does not use up the resume.
        if (takeBack || !isPlaybackSuppressed) {
            shared.suspended.remove(this)
            if (shared.resume === this) shared.resume = null
        }
        return true
    }

    private fun join() {
        holdsFocus = true
        shared.players.add(this)
        shared.unfocused.remove(this)
        shared.hearHeadphones()
        isPlaybackSuppressed = false
    }

    /**
     * For music that sounds, or is waited for, without Android's focus: the headphones taken off pause it all the
     * same. Android 15 gives no focus to an app behind the others without a foreground service, and one that has
     * music sent from a PC before any play of its own is just that.
     */
    fun hearHeadphonesWithoutFocus() {
        if (holdsFocus) return
        shared.unfocused.add(this)
        shared.hearHeadphones()
    }

    /** A player leaving the session cannot abandon the focus of a player still using it. */
    fun abandonFocus() {
        if (shared.resume === this) shared.resume = null
        if (shared.unfocused.remove(this)) shared.hearHeadphones()
        if (!holdsFocus) return
        holdsFocus = false
        shared.players.remove(this)
        shared.suspended.remove(this)
        if (shared.players.isEmpty()) shared.giveBack()
    }

    /** The service must keep this player in the session until Android gives it the resume. */
    val awaitingResume: Boolean get() = shared.resume === this

    /** Acknowledgement of our own transient pause keeps its permission to resume. */
    fun onPlaybackPaused() {
        if (shared.resume !== this) abandonFocus()
    }

    private fun onFocusChange(change: Int) {
        foreignAttenuationActive = change != AudioManager.AUDIOFOCUS_GAIN
        notifyAirPodsFocus()
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                isPlaybackSuppressed = false
                onDuck(false)
            }
            AudioManager.AUDIOFOCUS_LOSS, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                isPlaybackSuppressed = true
                onPause()
                if (change == AudioManager.AUDIOFOCUS_LOSS) abandonFocus()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> onDuck(true)
        }
    }

    fun release() = abandonFocus()

    private class MediaFocus(val appContext: Context) {
        companion object {
            // A grant belongs to the running Application and its AudioManager. Keep the
            // shared owner alive only while a player or Android still has a reference.
            private var current: WeakReference<MediaFocus>? = null

            @Synchronized
            fun forApp(app: Context): MediaFocus =
                current?.get()?.takeIf { it.appContext === app }
                    ?: MediaFocus(app).also { current = WeakReference(it) }
        }

        val audioManager = appContext.getSystemService(AudioManager::class.java)
        val players = linkedSetOf<AudioFocusController>()
        /** They sound without Android's focus: only the headphones are heard for them. */
        val unfocused = linkedSetOf<AudioFocusController>()
        private var hearing = false
        /** Paused by the interruption and not playing again since. */
        val suspended = linkedSetOf<AudioFocusController>()
        var interrupted = false
        var ducked = false
        var resume: AudioFocusController? = null

        private var grant = 0L
        var request = makeRequest()
            private set

        private fun makeRequest(): AudioFocusRequest {
            val current = grant
            return AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                )
                // Duck each output once ourselves, without Android also lowering the volume.
                .setWillPauseWhenDucked(true)
                .setOnAudioFocusChangeListener({ event ->
                    if (current == grant) change(event)
                }, android.os.Handler(android.os.Looper.getMainLooper()))
                .build()
        }

        fun retireRequest() {
            val previous = request
            grant++
            request = makeRequest()
            audioManager.abandonAudioFocusRequest(previous)
        }

        /** Nobody is left: Android has its focus back. */
        fun giveBack() {
            interrupted = false
            ducked = false
            retireRequest()
            hearHeadphones()
        }

        /** Heard for as long as one of the players sounds, with the focus or without. */
        fun hearHeadphones() {
            val needed = players.isNotEmpty() || unfocused.isNotEmpty()
            if (needed == hearing) return
            hearing = needed
            if (needed) {
                ContextCompat.registerReceiver(
                    appContext, noisyReceiver, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                    ContextCompat.RECEIVER_NOT_EXPORTED,
                )
            } else runCatching { appContext.unregisterReceiver(noisyReceiver) }
        }

        /**
         * The interruption is over. Of the players it paused only [staying] plays again: the others leave and ask
         * at their next play. Left here, one would keep Android's focus with nothing playing.
         */
        private fun letGo(staying: AudioFocusController?) {
            val silent = suspended.filter { it !== staying }
            suspended.clear()
            silent.forEach { it.holdsFocus = false; players.remove(it) }
            if (silent.isNotEmpty() && players.isEmpty()) giveBack()
        }

        /**
         * [taking]: the player whose play ends the interruption, when it is not Android that does. [joins]: it was
         * not there for the interruption, and has nothing to hear of its end.
         */
        fun change(change: Int, taking: AudioFocusController? = null, joins: Boolean = false) {
            if (players.isEmpty()) return
            when (change) {
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                    // Pause both sides of a fade. Only the incoming player may restart.
                    // A second loss after the pause acknowledgement preserves the same choice.
                    if (!interrupted) resume = players.lastOrNull { it.isPlaybackIntended() }
                    interrupted = true
                    suspended += players
                }
                AudioManager.AUDIOFOCUS_LOSS -> {
                    resume = null
                    interrupted = true
                }
                AudioManager.AUDIOFOCUS_GAIN -> {
                    interrupted = false
                    ducked = false
                }
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> ducked = true
            }
            // Pause and observer callbacks may synchronously release a player.
            players.toList().forEach { if (it.holdsFocus && !(joins && it === taking)) it.onFocusChange(change) }
            if (change == AudioManager.AUDIOFOCUS_GAIN) {
                val player = resume
                resume = null
                letGo(player ?: taking)
                player?.onResume?.invoke()
            }
        }

        val noisyReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action != AudioManager.ACTION_AUDIO_BECOMING_NOISY) return
                resume = null
                (players + unfocused).forEach { player ->
                    if (player.holdsFocus || player in unfocused) {
                        player.notifyAirPodsFocus()
                        player.onPause()
                        player.abandonFocus()
                    }
                }
            }
        }
    }
}
