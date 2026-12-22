// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback

import android.content.Context
import android.database.ContentObserver
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import dev.lelonio.square.nativecore.NativeBridge
import dev.lelonio.square.playback.soloist.SoloistVolume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/**
 * The phone's media volume and the one the account shows for this phone, kept
 * as one while librespot plays (R-11, 21/12).
 *
 * Turned down from a PC, librespot lowered its own samples: the phone's slider
 * stayed where it was, and at the next connection the music was back at full
 * volume. With Soloist it was the phone's volume that moved. Now it is for both,
 * by the same rules ([SoloistVolume]): nothing is obeyed before the account has
 * been told what the phone is at, and in the first seconds of a song another
 * device raises the phone by two steps at most.
 *
 * The phone is never turned up by itself (B-2, 22/12). Only another device's
 * word moves it (spirc.rs tells one from the device saying its own volume), and
 * the account is told again whenever what it shows may have become old: Android
 * keeps a volume for every output, and says nothing when the output changes.
 *
 * Where Android's volume cannot move at all, none of this: the engine keeps its
 * own, which another device can still turn down (B-13).
 */
internal class ConnectPhoneVolume(
    private val context: Context,
    private val scope: CoroutineScope,
    /** Tells the account; false when it could not be told. */
    private val tell: (Int) -> Boolean = { raw -> runCatching { NativeBridge.setConnectVolume(raw) }.isSuccess },
    private val rules: SoloistVolume = SoloistVolume(System::currentTimeMillis),
    private val fixed: (AudioManager) -> Boolean = { it.isVolumeFixed },
) {
    private val manager = context.getSystemService(AudioManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var observer: ContentObserver? = null

    /** What the account is to hear next. One thread says it, in order, and only the last word counts (B-12). */
    private val words = Channel<Int>(Channel.CONFLATED)
    private var teller: Job? = null

    private val outputs = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>?) = outputChanged()
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>?) = outputChanged()
    }
    private val sayAgainLater = Runnable { sayAgain() }

    /** There is an engine: it is told where the phone is, and told again whenever that moves. */
    fun engineIsUp() {
        val audio = manager ?: return
        if (fixed(audio)) return
        if (observer == null) {
            observer = object : ContentObserver(handler) {
                override fun onChange(selfChange: Boolean) = perform(rules.onAndroid(index(audio), max(audio)))
            }.also { context.contentResolver.registerContentObserver(Settings.System.CONTENT_URI, true, it) }
            // Off the main thread: the engine may be busy, and its lock is held meanwhile.
            teller = scope.launch(Dispatchers.IO) {
                for (percent in words) rules.sent(tell(percent * RAW_MAX / 100))
            }
            audio.registerAudioDeviceCallback(outputs, handler)
        }
        sayAgain()
    }

    /** Another device asked for [raw], 0..65535. */
    fun onConnect(raw: Int) {
        val audio = manager ?: return
        if (observer == null) return
        val percent = SoloistVolume.percentOfPulse(raw)
        val action = rules.onSoloist(percent, index(audio), max(audio))
        perform(action)
        if (action is SoloistVolume.Action.SetAndroid) perform(rules.cut(percent, index(audio), max(audio)))
    }

    /** A song starts: no loud surprise for a few seconds. */
    fun onPlaying() = rules.onStream()

    fun close() {
        observer?.let {
            context.contentResolver.unregisterContentObserver(it)
            manager?.unregisterAudioDeviceCallback(outputs)
        }
        observer = null
        handler.removeCallbacks(sayAgainLater)
        teller?.cancel()
        teller = null
    }

    /** Headphones in or out: another volume. The music follows the device a moment later, so it is read then too. */
    private fun outputChanged() {
        sayAgain()
        handler.removeCallbacks(sayAgainLater)
        handler.postDelayed(sayAgainLater, ROUTE_MS)
    }

    private fun sayAgain() {
        val audio = manager ?: return
        rules.reset()
        perform(rules.sync(index(audio), max(audio)))
    }

    private fun perform(action: SoloistVolume.Action) {
        when (action) {
            is SoloistVolume.Action.SetAndroid ->
                runCatching { manager?.setStreamVolume(AudioManager.STREAM_MUSIC, action.index, 0) }
            is SoloistVolume.Action.SetSoloist -> words.trySend(action.percent)
            SoloistVolume.Action.None -> Unit
        }
    }

    companion object {
        private const val RAW_MAX = 65_535
        private const val ROUTE_MS = 1_500L

        private fun index(audio: AudioManager) = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        private fun max(audio: AudioManager) = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)

        /**
         * This phone's volume, moved from the app's own list of devices: the same slider the keys
         * move, whichever player sounds (B-6). It used to lower the engine's samples, and nothing
         * put them back: the music stayed low with the phone at full volume.
         */
        fun moveThisPhone(context: Context, raw: Int, engineVolume: (Int) -> Unit = { NativeBridge.volume = it }) {
            val audio = context.getSystemService(AudioManager::class.java)
            if (audio == null || audio.isVolumeFixed) return engineVolume(raw)
            audio.setStreamVolume(AudioManager.STREAM_MUSIC,
                SoloistVolume.indexFor(SoloistVolume.percentOfPulse(raw), max(audio)), 0)
        }
    }
}
