// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback

import android.content.Context
import android.database.ContentObserver
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import dev.lelonio.square.nativecore.NativeBridge
import dev.lelonio.square.playback.soloist.SoloistVolume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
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
 */
internal class ConnectPhoneVolume(
    private val context: Context,
    private val scope: CoroutineScope,
    /** Tells the account; false when it could not be told. */
    private val tell: (Int) -> Boolean = { raw -> runCatching { NativeBridge.setConnectVolume(raw) }.isSuccess },
    private val rules: SoloistVolume = SoloistVolume(System::currentTimeMillis),
) {
    private val manager = context.getSystemService(AudioManager::class.java)
    private var observer: ContentObserver? = null

    /** There is an engine: it is told where the phone is, and told again whenever that moves. */
    fun engineIsUp() {
        val audio = manager ?: return
        if (observer == null) observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) = perform(rules.onAndroid(index(audio), max(audio)))
        }.also { context.contentResolver.registerContentObserver(Settings.System.CONTENT_URI, true, it) }
        rules.reset()
        perform(rules.sync(index(audio), max(audio)))
    }

    /** Another device asked for [raw], 0..65535. */
    fun onConnect(raw: Int) {
        val audio = manager ?: return
        perform(rules.onSoloist(SoloistVolume.percentOfPulse(raw), index(audio), max(audio)))
    }

    /** A song starts: no loud surprise for a few seconds. */
    fun onPlaying() = rules.onStream()

    fun close() {
        observer?.let { context.contentResolver.unregisterContentObserver(it) }
        observer = null
    }

    private fun perform(action: SoloistVolume.Action) {
        when (action) {
            is SoloistVolume.Action.SetAndroid ->
                runCatching { manager?.setStreamVolume(AudioManager.STREAM_MUSIC, action.index, 0) }
            // Off the main thread: the engine may be busy, and its lock is held meanwhile.
            is SoloistVolume.Action.SetSoloist -> scope.launch(Dispatchers.IO) {
                rules.sent(tell(action.percent * RAW_MAX / 100))
            }
            SoloistVolume.Action.None -> Unit
        }
    }

    private fun index(audio: AudioManager) = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
    private fun max(audio: AudioManager) = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)

    private companion object { const val RAW_MAX = 65_535 }
}
