package dev.lelonio.square.playback

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import androidx.core.content.ContextCompat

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
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(AudioManager::class.java)
    private val request = MediaFocus.request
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

    /**
     * Only the listener's play may ask Android to take focus back during an interruption.
     * An engine echo, even from a newly created player, must wait for the call to end.
     */
    fun requestFocus(takeBack: Boolean = true): Boolean {
        val first = MediaFocus.players.isEmpty()
        if (MediaFocus.interrupted && !takeBack) return false
        if (first || MediaFocus.interrupted) {
            if (audioManager.requestAudioFocus(request) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return false
            if (first) {
                ContextCompat.registerReceiver(
                    appContext, MediaFocus.noisyReceiver, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                    ContextCompat.RECEIVER_NOT_EXPORTED,
                )
            } else {
                // A new play supersedes the one automatic resume, even if Android later sends GAIN.
                MediaFocus.resume = null
                MediaFocus.change(AudioManager.AUDIOFOCUS_GAIN)
            }
        }
        if (!holdsFocus) {
            holdsFocus = true
            MediaFocus.players.add(this)
            isPlaybackSuppressed = false
            if (MediaFocus.ducked) {
                onFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)
            } else if (foreignAttenuationActive) {
                onFocusChange(AudioManager.AUDIOFOCUS_GAIN)
            }
        }
        return true
    }

    /** A player leaving the session cannot abandon the focus of a player still using it. */
    fun abandonFocus() {
        if (MediaFocus.resume === this) MediaFocus.resume = null
        if (!holdsFocus) return
        holdsFocus = false
        MediaFocus.players.remove(this)
        if (MediaFocus.players.isEmpty()) {
            MediaFocus.interrupted = false
            MediaFocus.ducked = false
            audioManager.abandonAudioFocusRequest(request)
            runCatching { appContext.unregisterReceiver(MediaFocus.noisyReceiver) }
        }
    }

    /** Acknowledgement of our own transient pause keeps its permission to resume. */
    fun onPlaybackPaused() {
        if (MediaFocus.resume !== this) abandonFocus()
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

    private object MediaFocus {
        val players = linkedSetOf<AudioFocusController>()
        var interrupted = false
        var ducked = false
        var resume: AudioFocusController? = null

        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build(),
            )
            // Duck each output once ourselves, without Android also lowering the volume.
            .setWillPauseWhenDucked(true)
            .setOnAudioFocusChangeListener(::change, android.os.Handler(android.os.Looper.getMainLooper()))
            .build()

        fun change(change: Int) {
            if (players.isEmpty()) return
            when (change) {
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                    // Pause both sides of a fade. Only the incoming player may restart.
                    // A second loss after the pause acknowledgement preserves the same choice.
                    if (!interrupted) resume = players.lastOrNull { it.isPlaybackIntended() }
                    interrupted = true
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
            players.toList().forEach { if (it.holdsFocus) it.onFocusChange(change) }
            if (change == AudioManager.AUDIOFOCUS_GAIN) {
                val player = resume
                resume = null
                player?.onResume?.invoke()
            }
        }

        val noisyReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action != AudioManager.ACTION_AUDIO_BECOMING_NOISY) return
                resume = null
                players.toList().forEach { player ->
                    if (player.holdsFocus) {
                        player.notifyAirPodsFocus()
                        player.onPause()
                        player.abandonFocus()
                    }
                }
            }
        }
    }
}
