// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback

import android.media.AudioTrack
import dev.lelonio.square.playback.soloist.PcmPacket
import dev.lelonio.square.playback.soloist.SoloistAudio
import dev.lelonio.square.playback.soloist.SoloistOutput
import org.robolectric.util.ReflectionHelpers

/** Inject FIFO packets into the real bridge and Robolectric AudioTrack, across the module boundary. */
internal class SoloistTestFeed(private val audio: SoloistAudio) : AutoCloseable {
    private val output = ReflectionHelpers.getField<SoloistOutput>(audio, "output")
    private val confirmed = ReflectionHelpers.getField<() -> Boolean>(audio, "accountConfirmed")
    private val methods = SoloistAudio::class.java.declaredMethods
    private val feed = methods.single { it.name.startsWith("openForTest") }.invoke(audio) as Long
    private val handle = methods.single {
        it.name.startsWith("handle") && it.parameterTypes.firstOrNull() == PcmPacket::class.java
    }
    private val pacer = methods.single { it.name == "testPacerFor" }.apply { isAccessible = true }.invoke(audio, feed)
    private val samples = ByteArray(1_920) { 1 } // 10 ms of 48 kHz stereo s16
    val playing get() = ReflectionHelpers.getField<AudioTrack?>(output, "track")?.playState == AudioTrack.PLAYSTATE_PLAYING

    init {
        ReflectionHelpers.setField(audio, "accountConfirmed", { true })
        send(PcmPacket.Format(48_000, 2, 1))
    }

    fun send(packet: PcmPacket) { handle.invoke(audio, packet, feed, pacer) }
    fun write() = send(PcmPacket.Audio(samples, samples.size))

    override fun close() {
        audio.close()
        ReflectionHelpers.setField(audio, "accountConfirmed", confirmed)
    }
}
