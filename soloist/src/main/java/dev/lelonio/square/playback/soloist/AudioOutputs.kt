// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback.soloist

import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler

/**
 * Says when the music may have another output, headphones in or out. Android
 * keeps a volume for each of them, and tells nobody that it has gone to
 * another one: whoever shows the phone's volume elsewhere has an old number.
 *
 * [changed] is called at once, and again a moment later: the music follows the
 * device with some delay, and the volume read before that is still the old
 * output's.
 */
class AudioOutputs(private val audio: AudioManager, private val handler: Handler, private val changed: () -> Unit) {
    private val later = Runnable { changed() }
    private val devices = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>?) = moved()
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>?) = moved()
    }

    private fun moved() {
        changed()
        handler.removeCallbacks(later)
        handler.postDelayed(later, ROUTE_MS)
    }

    fun start() = audio.registerAudioDeviceCallback(devices, handler)

    fun stop() {
        audio.unregisterAudioDeviceCallback(devices)
        handler.removeCallbacks(later)
    }

    private companion object { const val ROUTE_MS = 1_500L }
}
