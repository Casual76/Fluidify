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
 * Audio focus and the "becoming noisy" broadcast.
 *
 * ExoPlayer does this for you; [SimpleBasePlayer][androidx.media3.common.SimpleBasePlayer]
 * does not, so a custom engine has to handle it or it will talk over phone calls
 * and keep playing out loud after the headphones are unplugged.
 *
 * Everything here runs on the main thread, which is where the player lives.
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

    /** True when we paused ourselves and should resume once focus returns. */
    private var pausedByFocusLoss = false
    private var holdsFocus = false
    /** Separate from ducking and from permission to resume after the loss. */
    var isPlaybackSuppressed: Boolean = false
        private set
    private val airPodsObservers = java.util.concurrent.CopyOnWriteArraySet<() -> Unit>()
    /** Observation only: includes loss/duck/noisy, even without a Player state change. */
    fun observeAirPodsFocus(changed: () -> Unit): java.io.Closeable {
        airPodsObservers.add(changed)
        return java.io.Closeable { airPodsObservers.remove(changed) }
    }
    private fun notifyAirPodsFocus() { airPodsObservers.forEach { runCatching { it() } } }

    private var noisyReceiverRegistered = false

    private val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build(),
        )
        // Request callbacks instead of platform automatic ducking. CAN_DUCK is
        // handled once by onDuck; this prevents an invisible second attenuation.
        .setWillPauseWhenDucked(true)
        .setOnAudioFocusChangeListener(::onFocusChange, android.os.Handler(android.os.Looper.getMainLooper()))
        .build()

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != AudioManager.ACTION_AUDIO_BECOMING_NOISY) return
            notifyAirPodsFocus()
            // A deliberate disconnect: do not resume when focus comes back.
            pausedByFocusLoss = false
            onPause()
        }
    }

    /**
     * Ask for focus before starting playback.
     *
     * @return false when the system refuses, in which case playback must not
     *   start — something else owns the output.
     */
    fun requestFocus(
        /**
         * False for an engine's own word that it is playing (a late echo of an earlier play): it
         * must not take the focus back from a call or another sound. A play asked for by the
         * listener leaves it true.
         */
        takeBack: Boolean = true,
    ): Boolean {
        if (holdsFocus && (!isPlaybackSuppressed || !takeBack)) return true

        // Held, but taken for a while (a call, a navigation prompt, the Wrapped stories' music):
        // a play asked for now asks Android again instead of believing the focus is still ours.
        // Believed, the play went through while playback stayed suppressed, and the engine was
        // paused again at once: a play from the notification, a headset or the watch did nothing
        // until the other sound gave the focus back. During a call Android says no, as before.
        val granted = audioManager.requestAudioFocus(request) ==
            AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        if (granted) {
            holdsFocus = true
            isPlaybackSuppressed = false
            // This play takes the place of the resume the loss would have given: a pause made
            // after it is the listener's own, and the focus coming back must not undo it.
            pausedByFocusLoss = false
            if (foreignAttenuationActive) onDuck(false)
            foreignAttenuationActive = false
            registerNoisyReceiver()
        }
        return granted
    }

    /** Release focus when playback stops or the user pauses. */
    fun abandonFocus() {
        // Revoke first, even if focus was already released or a late callback
        // arrives while abandonAudioFocusRequest is being processed.
        pausedByFocusLoss = false
        if (!holdsFocus) return
        holdsFocus = false
        audioManager.abandonAudioFocusRequest(request)
        unregisterNoisyReceiver()
    }

    /** Native pause acknowledgement, including pauses initiated by Connect. */
    fun onPlaybackPaused() {
        // Our own transient pause acknowledges the interruption, not a new
        // user decision. It must keep its one-shot permission to resume.
        if (!pausedByFocusLoss) abandonFocus()
    }

    var foreignAttenuationActive: Boolean = false
        private set

    private fun onFocusChange(change: Int) {
        foreignAttenuationActive = change != AudioManager.AUDIOFOCUS_GAIN
        notifyAirPodsFocus()
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                isPlaybackSuppressed = false
                onDuck(false)
                if (pausedByFocusLoss) {
                    pausedByFocusLoss = false
                    onResume()
                }
            }

            // Someone took the output for good — a different player started.
            // Give up focus entirely rather than waiting for a return.
            AudioManager.AUDIOFOCUS_LOSS -> {
                isPlaybackSuppressed = true
                pausedByFocusLoss = false
                onPause()
                abandonFocus()
            }

            // A call, or another app that will hand focus back.
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                isPlaybackSuppressed = true
                // A loss while already paused must never mint a resume. Keep
                // an existing ticket across repeated transient-loss callbacks.
                pausedByFocusLoss = pausedByFocusLoss || isPlaybackIntended()
                onPause()
            }

            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> onDuck(true)
        }
    }

    private fun registerNoisyReceiver() {
        if (noisyReceiverRegistered) return
        ContextCompat.registerReceiver(
            appContext,
            noisyReceiver,
            IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        noisyReceiverRegistered = true
    }

    private fun unregisterNoisyReceiver() {
        if (!noisyReceiverRegistered) return
        runCatching { appContext.unregisterReceiver(noisyReceiver) }
        noisyReceiverRegistered = false
    }

    /** Call from the service's onDestroy. */
    fun release() = abandonFocus()
}
