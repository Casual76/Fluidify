// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback.soloist

import java.io.File
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SoloistAudioTest {

    private class FakeAudioSink(
        override var rate: Int = 0,
        override var channels: Int = 0,
        override var source: PcmEncoding = PcmEncoding.FLOAT,
    ) : SoloistAudioSink {
        override var watcher: SoloistOutput.TrackWatcher? = null
        override var onTrackMade: () -> Unit = {}
        override val audioSessionId: Int = 0
        override var output: PcmEncoding = source
        override val bitPerfect: Boolean = false
        val configured = mutableListOf<Triple<Int, Int, Int>>()
        var writtenBytes = 0
        var released = 0
        var played = 1.0
        var duringWrite: () -> Unit = {}

        override fun duck(on: Boolean) = Unit

        override fun configure(rate: Int, channels: Int, encoding: Int): Boolean {
            this.rate = rate
            this.channels = channels
            this.source = when (encoding) {
                1 -> PcmEncoding.S16
                3 -> PcmEncoding.S32
                else -> PcmEncoding.FLOAT
            }
            this.output = this.source
            configured += Triple(rate, channels, encoding)
            return true
        }

        override fun write(data: ByteArray, length: Int, allowed: () -> Boolean): Long {
            if (!allowed()) return 0L
            writtenBytes += length
            duringWrite()
            val frameBytes = (source.bytesPerSample * channels.coerceAtLeast(1)).coerceAtLeast(1)
            return (length / frameBytes).toLong()
        }

        override fun pause() = Unit
        override fun play() = Unit
        override fun flush() = Unit
        override fun playedMs(): Double = played
        override fun release() {
            released++
        }
    }

    private fun tempFifo(): File {
        val dir = Files.createTempDirectory("soloist-audio").toFile().apply { deleteOnExit() }
        return File(dir, "soloist-pcm")
    }

    @Test
    fun `a track made again by a write counts from zero and the place goes on`() {
        var t = 1_000L
        val sink = FakeAudioSink()
        val audio = SoloistAudio(fifo = tempFifo(), output = sink, now = { t })
        audio.accountConfirmed = { true }
        audio.allowPlayback()
        val feed = audio.openForTest()
        audio.handle(PcmPacket.Format(48_000, 2, 1), feed)
        val second = PcmPacket.Audio(ByteArray(192_000), 192_000)
        val at = audio.place(SoloistPosition(0, t, 1.0))
        sink.played = 0.0
        repeat(10) {
            t += 1_000
            sink.played += 1_000.0
            audio.handle(second, feed)
        }
        assertEquals(10_000L, audio.positionNow(at))
        sink.duringWrite = { // the headset goes
            sink.played = 0.0
            sink.onTrackMade()
        }
        audio.handle(second, feed)
        sink.duringWrite = {}
        assertEquals(10_000L, audio.positionNow(at))
        sink.played = 600.0
        assertEquals(10_600L, audio.positionNow(at))
        audio.close()
    }

    @Test
    fun `unconfirmed audio packets are paced at nominal duration including sub-millisecond accumulation`() {
        val sink = FakeAudioSink()
        val sleeps = mutableListOf<Long>()
        var clockMs = 1_000L
        val audio = SoloistAudio(
            fifo = tempFifo(),
            output = sink,
            now = { clockMs },
            paceSleep = { ms ->
                sleeps += ms
                clockMs += ms
            },
        )
        audio.accountConfirmed = { false }
        val feed = audio.openForTest()

        // 100 ms of float stereo at 44.1 kHz = 4,410 frames * 8 bytes.
        audio.handle(PcmPacket.Format(rate = 44_100, channels = 2, encoding = 2), feed)
        val floatPacket = ByteArray(4_410 * 8)
        audio.handle(PcmPacket.Audio(floatPacket, floatPacket.size), feed)
        assertEquals(100L, sleeps.sum())
        assertTrue(sleeps.all { it in 1L..10L })
        assertEquals(0, sink.writtenBytes)
        assertTrue(sink.configured.isEmpty())

        // 30 tiny packets of 16 frames @ 48 kHz s16 mono (0.333... ms each = 10 ms total).
        sleeps.clear()
        audio.handle(PcmPacket.Format(rate = 48_000, channels = 1, encoding = 1), feed)
        val tinyPacket = ByteArray(16 * 2)
        repeat(30) {
            audio.handle(PcmPacket.Audio(tinyPacket, tinyPacket.size), feed)
        }
        assertEquals(10L, sleeps.sum())
        assertEquals(0, sink.writtenBytes)

        // 50 ms of s32 stereo at 96 kHz = 4,800 frames * 8 bytes.
        sleeps.clear()
        audio.handle(PcmPacket.Format(rate = 96_000, channels = 2, encoding = 3), feed)
        val s32Packet = ByteArray(4_800 * 8)
        audio.handle(PcmPacket.Audio(s32Packet, s32Packet.size), feed)
        assertEquals(50L, sleeps.sum())

        // Fallback to output's configured format when no Format packet has arrived on this feed.
        sleeps.clear()
        val preconfiguredSink = FakeAudioSink(rate = 48_000, channels = 2, source = PcmEncoding.FLOAT)
        val fallbackAudio = SoloistAudio(
            fifo = tempFifo(),
            output = preconfiguredSink,
            now = { clockMs },
            paceSleep = { ms ->
                sleeps += ms
                clockMs += ms
            },
        )
        fallbackAudio.accountConfirmed = { false }
        val fallbackFeed = fallbackAudio.openForTest()
        val fallbackPacket = ByteArray(1_200 * 8) // 25 ms @ 48 kHz float stereo
        fallbackAudio.handle(PcmPacket.Audio(fallbackPacket, fallbackPacket.size), fallbackFeed)
        assertEquals(25L, sleeps.sum())
        assertEquals(0, preconfiguredSink.writtenBytes)

        // Anomalous rates or channel counts are ignored rather than wedging the reader,
        // and a huge packet is capped at 2_000 ms.
        sleeps.clear()
        audio.handle(PcmPacket.Format(rate = 1, channels = 2, encoding = 2), feed)
        audio.handle(PcmPacket.Audio(ByteArray(8 * 10), 80), feed)
        audio.handle(PcmPacket.Format(rate = 1_000_000, channels = 2, encoding = 2), feed)
        audio.handle(PcmPacket.Audio(ByteArray(8 * 10), 80), feed)
        audio.handle(PcmPacket.Format(rate = 44_100, channels = 16, encoding = 2), feed)
        audio.handle(PcmPacket.Audio(ByteArray(16 * 4 * 10), 16 * 4 * 10), feed)
        assertTrue(sleeps.isEmpty())

        audio.handle(PcmPacket.Format(rate = 44_100, channels = 2, encoding = 2), feed)
        val hugePacket = ByteArray(44_100 * 5 * 8) // 5 seconds -> capped at 2,000 ms
        audio.handle(PcmPacket.Audio(hugePacket, hugePacket.size), feed)
        assertEquals(2_000L, sleeps.sum())

        // Per-generation pacer state does not leak fractional remainders across feeds.
        sleeps.clear()
        val pacer1 = SoloistAudio.UnconfirmedPacerState()
        val pacer2 = SoloistAudio.UnconfirmedPacerState()
        audio.handle(PcmPacket.Format(rate = 48_000, channels = 1, encoding = 1), feed, pacer1)
        val subMs = ByteArray(16 * 2) // 0.333... ms
        audio.handle(PcmPacket.Audio(subMs, subMs.size), feed, pacer1)
        audio.handle(PcmPacket.Audio(subMs, subMs.size), feed, pacer1)
        assertTrue(sleeps.isEmpty())
        assertTrue(pacer1.remainderMs > 0.5)
        // A separate generation pacer starts at 0 ms remainder and does not immediately emit 1 ms.
        audio.handle(PcmPacket.Audio(subMs, subMs.size), feed, pacer2)
        assertTrue(sleeps.isEmpty())
    }

    @Test
    fun `unconfirmed pacing stops immediately when account becomes confirmed`() {
        val sink = FakeAudioSink()
        val sleeps = mutableListOf<Long>()
        var confirmed = false
        val audio = SoloistAudio(
            fifo = tempFifo(),
            output = sink,
            now = { 1_000L },
            paceSleep = { ms ->
                sleeps += ms
                if (sleeps.size == 2) confirmed = true
            },
        )
        audio.allowPlayback()
        audio.accountConfirmed = { confirmed }
        val feed = audio.openForTest()

        // 500 ms packet: confirmation arrives after 2 slices (20 ms), stopping the wait early.
        audio.handle(PcmPacket.Format(rate = 44_100, channels = 2, encoding = 2), feed)
        val dropped = ByteArray(22_050 * 8)
        audio.handle(PcmPacket.Audio(dropped, dropped.size), feed)
        assertEquals(20L, sleeps.sum())
        assertEquals(0, sink.writtenBytes)
        assertTrue(sink.configured.isEmpty())

        // The next packet configures output and writes immediately without pacing sleeps.
        sleeps.clear()
        val played = ByteArray(441 * 8)
        audio.handle(PcmPacket.Audio(played, played.size), feed)
        assertTrue(sleeps.isEmpty())
        assertEquals(listOf(Triple(44_100, 2, 2)), sink.configured)
        assertEquals(played.size, sink.writtenBytes)
    }

    @Test
    fun `unconfirmed pacing stops immediately on close or generation change`() {
        // Deterministic check for generation bump and close().
        val sink = FakeAudioSink()
        val sleeps = mutableListOf<Long>()
        var onSecondSlice: (() -> Unit)? = null
        val audio = SoloistAudio(
            fifo = tempFifo(),
            output = sink,
            now = { 1_000L },
            paceSleep = { ms ->
                sleeps += ms
                if (sleeps.size == 2) onSecondSlice?.invoke()
            },
        )
        audio.accountConfirmed = { false }

        val feed1 = audio.openForTest()
        audio.handle(PcmPacket.Format(rate = 44_100, channels = 2, encoding = 2), feed1)
        val halfSecond = ByteArray(22_050 * 8)
        onSecondSlice = { audio.openForTest() }
        audio.handle(PcmPacket.Audio(halfSecond, halfSecond.size), feed1)
        assertEquals(20L, sleeps.sum())

        sleeps.clear()
        val feed2 = audio.openForTest()
        audio.handle(PcmPacket.Format(rate = 44_100, channels = 2, encoding = 2), feed2)
        onSecondSlice = { audio.close() }
        audio.handle(PcmPacket.Audio(halfSecond, halfSecond.size), feed2)
        assertEquals(20L, sleeps.sum())

        // Real Condition wait woken immediately by close() and by wakePacer() on confirmation.
        val realAudio = SoloistAudio(fifo = tempFifo(), output = FakeAudioSink(), now = System::currentTimeMillis)
        var confirmed = false
        realAudio.allowPlayback()
        realAudio.accountConfirmed = { confirmed }
        val realFeed = realAudio.openForTest()
        realAudio.handle(PcmPacket.Format(rate = 44_100, channels = 2, encoding = 2), realFeed)
        val fiveSeconds = ByteArray(44_100 * 5 * 8)

        val started = CountDownLatch(1)
        val done = CountDownLatch(1)
        val t1 = thread(isDaemon = true) {
            started.countDown()
            realAudio.handle(PcmPacket.Audio(fiveSeconds, fiveSeconds.size), realFeed)
            done.countDown()
        }
        assertTrue(started.await(5, TimeUnit.SECONDS))
        Thread.sleep(25)
        val beforeClose = System.nanoTime()
        realAudio.close()
        assertTrue("close() must interrupt pacing immediately", done.await(1, TimeUnit.SECONDS))
        val closeLatencyMs = (System.nanoTime() - beforeClose) / 1_000_000L
        assertTrue("close() wakeup took ${closeLatencyMs}ms", closeLatencyMs < 500L)
        t1.join(1_000)

        val realFeed2 = realAudio.openForTest()
        realAudio.handle(PcmPacket.Format(rate = 44_100, channels = 2, encoding = 2), realFeed2)
        val started2 = CountDownLatch(1)
        val done2 = CountDownLatch(1)
        val t2 = thread(isDaemon = true) {
            started2.countDown()
            realAudio.handle(PcmPacket.Audio(fiveSeconds, fiveSeconds.size), realFeed2)
            done2.countDown()
        }
        assertTrue(started2.await(5, TimeUnit.SECONDS))
        Thread.sleep(25)
        val beforeConfirm = System.nanoTime()
        confirmed = true
        realAudio.wakePacer()
        assertTrue("confirmation must interrupt pacing immediately", done2.await(1, TimeUnit.SECONDS))
        val confirmLatencyMs = (System.nanoTime() - beforeConfirm) / 1_000_000L
        assertTrue("confirm wakeup took ${confirmLatencyMs}ms", confirmLatencyMs < 500L)
        t2.join(1_000)
    }
}
