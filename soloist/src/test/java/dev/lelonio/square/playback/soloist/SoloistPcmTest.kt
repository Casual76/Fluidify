// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback.soloist

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SoloistPcmTest {

    private fun packet(type: Char, payload: ByteArray = ByteArray(0)): ByteArray =
        ByteBuffer.allocate(12 + payload.size).order(ByteOrder.LITTLE_ENDIAN)
            .put("SQPC".toByteArray()).put(type.code.toByte()).put(0).put(0).put(0).putInt(payload.size).put(payload).array()

    private fun ints(vararg v: Int) = ByteBuffer.allocate(4 * v.size).order(ByteOrder.LITTLE_ENDIAN).apply { v.forEach { putInt(it) } }.array()

    private fun floats(vararg v: Float) = ByteBuffer.allocate(4 * v.size).order(ByteOrder.LITTLE_ENDIAN).apply { v.forEach { putFloat(it) } }.array()

    @Test
    fun `packets are read as libsqpulse writes them, and found again after garbage`() {
        val stream = ByteArrayOutputStream().apply {
            write(packet('H', ints(44100, 2, 2)))
            write("junk!".toByteArray())
            write(packet('A', floats(0.5f, -0.25f)))
            write(packet('P')); write(packet('R')); write(packet('F'))
            write(packet('L', ints(1500)))
            write(packet('V', ints(32768)))
            write(packet('N'))
        }.toByteArray()
        val reader = PcmPacketReader(ByteArrayInputStream(stream))
        assertEquals(PcmPacket.Format(44100, 2, 2), reader.next())
        val audio = reader.next() as PcmPacket.Audio
        assertEquals(8, audio.length)
        assertEquals(0.5f, ByteBuffer.wrap(audio.data).order(ByteOrder.LITTLE_ENDIAN).getFloat(0))
        assertEquals(PcmPacket.Pause, reader.next())
        assertEquals(PcmPacket.Resume, reader.next())
        assertEquals(PcmPacket.Flush, reader.next())
        assertEquals(PcmPacket.Ahead(1500), reader.next())
        assertEquals(PcmPacket.Volume(32768), reader.next())
        assertEquals(PcmPacket.Unknown('N'), reader.next())
        assertFalse(runCatching { reader.next() }.exceptionOrNull() !is EOFException)
    }

    @Test
    fun `a 24-bit sample in float comes out as the very integer it was`() {
        val values = intArrayOf(0, 1, -1, 8388607, -8388608, 1234567, -7654321)
        val input = floats(*values.map { (it / 8388608.0).toFloat() }.toFloatArray())
        val s24 = ByteArray(values.size * 3)
        PcmConvert.convert(input, input.size, PcmEncoding.FLOAT, PcmEncoding.S24_PACKED, s24)
        values.forEachIndexed { i, v ->
            val x = (s24[i * 3].toInt() and 0xff) or ((s24[i * 3 + 1].toInt() and 0xff) shl 8) or (s24[i * 3 + 2].toInt() shl 16)
            assertEquals(v, x)
        }
        val s32 = ByteArray(values.size * 4)
        PcmConvert.convert(input, input.size, PcmEncoding.FLOAT, PcmEncoding.S32, s32)
        val b = ByteBuffer.wrap(s32).order(ByteOrder.LITTLE_ENDIAN)
        values.forEachIndexed { i, v -> assertEquals(v.toLong() * 256, b.getInt(i * 4).toLong()) }
        // Square's 2^n - 1 and truncation gave 8388606 for the largest; here it stays itself.
        assertEquals(8388607, values[3])
    }

    @Test
    fun `down to 16 bits, a 16-bit sample passes as it is and a 24-bit one is dithered`() {
        val exact = floats(0.5f, (-12345 / 32768.0).toFloat(), (32767 / 32768.0).toFloat(), -1f)
        val out = ByteArray(8)
        PcmConvert.convert(exact, exact.size, PcmEncoding.FLOAT, PcmEncoding.S16, out)
        val s = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(listOf(16384, -12345, 32767, -32768), (0 until 4).map { s.getShort(it * 2).toInt() })
        // Between two 16-bit steps: dithered to one of the neighbours, both seen.
        val between = floats(*FloatArray(400) { (1000.5 / 32768.0).toFloat() })
        val dithered = ByteArray(800)
        PcmConvert.convert(between, between.size, PcmEncoding.FLOAT, PcmEncoding.S16, dithered)
        val seen = (0 until 400).map { ByteBuffer.wrap(dithered).order(ByteOrder.LITTLE_ENDIAN).getShort(it * 2).toInt() }.toSet()
        assertTrue(seen.all { it in 999..1002 })
        assertTrue(seen.size >= 2)
        // Clipped, never wrapped.
        val loud = floats(1.5f, -1.5f)
        val clipped = ByteArray(4)
        PcmConvert.convert(loud, 8, PcmEncoding.FLOAT, PcmEncoding.S16, clipped)
        assertEquals(32767, ByteBuffer.wrap(clipped).order(ByteOrder.LITTLE_ENDIAN).getShort(0).toInt())
    }

    @Test
    fun `the lattice tells lossless music from lossy`() {
        val lattice = PcmLattice()
        val cd = floats(*FloatArray(50_000) { ((it % 200 - 100) / 32768.0).toFloat() })
        lattice.count(cd, cd.size, PcmEncoding.FLOAT)
        assertEquals("16-bit", lattice.verdict())
        lattice.reset()
        val hires = floats(*FloatArray(50_000) { ((it % 2000 - 1000 + 0.5) * 2 / 8388608.0).toFloat() })
        lattice.count(hires, hires.size, PcmEncoding.FLOAT)
        assertEquals("24-bit", lattice.verdict())
        lattice.reset()
        val lossy = floats(*FloatArray(50_000) { (Math.sin(it * 0.0123) * 0.3).toFloat() })
        lattice.count(lossy, lossy.size, PcmEncoding.FLOAT)
        assertNull(lattice.verdict())
    }

    @Test
    fun `the position runs on the music heard, stops in a pause and survives a flush`() {
        var t = 1_000L
        val clock = MusicClock({ t })
        // 1 s written at t=1000; the output has played 200 ms of it.
        clock.onReceived(44_100, 44_100)
        clock.onPlayed(200.0)
        // Soloist: at t=1000 the song was at 30 s, moving.
        val at = clock.place(SoloistPosition(30_000, 1_000, 1.0))
        assertEquals(29_200L, clock.positionNow(at))
        assertEquals(800.0, clock.latencyMs(), 0.001)
        t = 1_500
        clock.onPlayed(700.0)
        assertEquals(29_700L, clock.positionNow(at))
        // Paused: nothing more is heard, the place stays.
        t = 9_000
        assertEquals(29_700L, clock.positionNow(at))
        assertEquals(42_000L, clock.positionNow(clock.place(SoloistPosition(42_000, 9_000, 0.0))))
        // Flushed for a seek: what was waiting is dropped, the output counts from 0 again.
        clock.onFlush()
        clock.onReceived(4_410, 44_100)
        clock.onPlayed(50.0)
        assertEquals(60_000L - 50L, clock.positionNow(clock.place(SoloistPosition(60_000, 9_000, 1.0))))
    }

    /** Music taken from the FIFO 10 ms at a time and heard 300 ms later. */
    private class Listening {
        var t = 100_000L
        private var taken = 0.0
        val clock = MusicClock({ t })

        fun seconds(n: Int) = repeat(n * 100) {
            t += 10
            clock.onReceived(441, 44_100)
            taken += 10
            clock.onPlayed((taken - 300).coerceAtLeast(0.0))
        }
    }

    @Test
    fun `the first word on a song is enough for all of it`() {
        val l = Listening()
        val at = l.clock.place(SoloistPosition(0, l.t, 1.0))
        l.seconds(180)
        assertEquals(179_700L, l.clock.positionNow(at))
        // A pause and the music again: only what is heard counts.
        val still = l.clock.held(at, moving = false)
        l.t += 60_000
        assertEquals(179_700L, l.clock.positionNow(still))
        val again = l.clock.held(still, moving = true)
        l.seconds(20)
        assertEquals(199_700L, l.clock.positionNow(again))
    }

    @Test
    fun `a word about a moment long gone still gives the place heard now`() {
        val l = Listening()
        l.seconds(120)
        // "At 0 two minutes ago", as Soloist may answer at any time of the song.
        assertEquals(119_700L, l.clock.positionNow(l.clock.place(SoloistPosition(0, 100_000, 1.0))))
        assertEquals(119_700L, l.clock.positionNow(l.clock.place(SoloistPosition(120_000, l.t, 1.0))))
        // No moment at all: now.
        assertEquals(119_700L, l.clock.positionNow(l.clock.place(SoloistPosition(120_000, 0, 1.0))))
    }

    @Test
    fun `another track of Android's, or music thrown away, does not move the place back`() {
        val l = Listening()
        val at = l.clock.place(SoloistPosition(0, l.t, 1.0))
        l.seconds(30)
        // The headset goes: the packet being written opens another track, which counts from 0.
        l.clock.onReceived(44_100, 44_100)
        l.clock.onTrackMade()
        l.t += 1_000
        l.clock.onPlayed(400.0)
        assertEquals(30_400L, l.clock.positionNow(at))
        l.clock.onPlayed(1_000.0)
        assertEquals(31_000L, l.clock.positionNow(at))
        // Without the focus the music is read and dropped: Soloist goes on all the same.
        l.clock.onFlush()
        repeat(10) { l.clock.onDropped(44_100, 44_100) }
        assertEquals(41_000L, l.clock.positionNow(at))
    }

    @Test
    fun `volumes follow each other without echo, and a start never jumps the phone's volume`() {
        var t = 0L
        val volume = SoloistVolume({ t })
        // Before Android's volume is told to Soloist (10 of 15), its word is answered, not obeyed.
        assertEquals(SoloistVolume.Action.SetSoloist(67), volume.onSoloist(100, androidIndex = 10, maxIndex = 15))
        // The send did not go through (no WebSocket yet): still not obeyed, asked again.
        volume.sent(false)
        assertEquals(SoloistVolume.Action.SetSoloist(67), volume.onSoloist(100, androidIndex = 10, maxIndex = 15))
        volume.sent(true)
        // Its echo is not news.
        assertEquals(SoloistVolume.Action.None, volume.onSoloist(67, androidIndex = 10, maxIndex = 15))
        assertEquals(SoloistVolume.Action.None, volume.sync(10, 15))
        // A PC turns the phone down: Android's volume moves, the samples do not.
        t = 5_000
        assertEquals(SoloistVolume.Action.SetAndroid(3), volume.onSoloist(20, androidIndex = 10, maxIndex = 15))
        // Android's own echo of that change is not sent back.
        assertEquals(SoloistVolume.Action.None, volume.onAndroid(3, maxIndex = 15))
        // The phone's keys: Soloist is told.
        t = 9_000
        assertEquals(SoloistVolume.Action.SetSoloist(27), volume.onAndroid(4, maxIndex = 15))
        // Turned down from the PC and put back with the keys: news to the PC, the same number as before or not.
        t = 12_000
        assertEquals(SoloistVolume.Action.SetAndroid(3), volume.onSoloist(20, androidIndex = 4, maxIndex = 15))
        assertEquals(SoloistVolume.Action.None, volume.cut(20, androidIndex = 3, maxIndex = 15))
        t = 15_000
        assertEquals(SoloistVolume.Action.SetSoloist(27), volume.onAndroid(4, maxIndex = 15))
        assertEquals(50, SoloistVolume.percentOfPulse(32768))
        assertEquals(15, SoloistVolume.indexFor(100, 15))
    }

    /** The keys pressed fast: Soloist repeats each step, and an old one is nobody turning the phone up again. */
    @Test
    fun `the echo of the step before does not turn the phone back up`() {
        var t = 0L
        val volume = SoloistVolume({ t })
        volume.sync(10, 15)
        volume.sent(true)
        t = 10_000
        assertEquals(SoloistVolume.Action.SetSoloist(60), volume.onAndroid(9, maxIndex = 15))
        t += 200
        assertEquals(SoloistVolume.Action.SetSoloist(53), volume.onAndroid(8, maxIndex = 15))
        t += 100
        assertEquals(SoloistVolume.Action.None, volume.onSoloist(60, androidIndex = 8, maxIndex = 15))
        assertEquals(SoloistVolume.Action.None, volume.onSoloist(53, androidIndex = 8, maxIndex = 15))
        // A while later 60 is somebody's wish.
        t += 5_000
        assertEquals(SoloistVolume.Action.SetAndroid(9), volume.onSoloist(60, androidIndex = 8, maxIndex = 15))
    }

    /** C-8: a word sent for the loudspeaker that arrives once the headphones are in. */
    @Test
    fun `with another output the other side is told first and raises it two steps at most`() {
        var t = 0L
        val volume = SoloistVolume({ t })
        volume.sync(13, 15)
        volume.sent(true)
        t = 60_000
        volume.onOutput()
        assertEquals(SoloistVolume.Action.SetSoloist(27), volume.onSoloist(87, androidIndex = 4, maxIndex = 15))
        volume.sent(true)
        assertEquals(SoloistVolume.Action.SetAndroid(6), volume.onSoloist(87, androidIndex = 4, maxIndex = 15))
        assertEquals(SoloistVolume.Action.SetSoloist(40), volume.cut(87, androidIndex = 6, maxIndex = 15))
    }

    /** Found by the sequences at random (22/12): the keys, and headphones at once after them. */
    @Test
    fun `what was told for the output before comes back and moves nothing on the new one`() {
        var t = 60_000L
        val volume = SoloistVolume({ t })
        volume.sync(13, 15)
        volume.sent(true)
        t += 20
        volume.onOutput()
        assertEquals(SoloistVolume.Action.SetSoloist(27), volume.sync(4, 15))
        volume.sent(true)
        t += 20
        assertEquals("the echo of 13", SoloistVolume.Action.None, volume.onSoloist(87, androidIndex = 4, maxIndex = 15))
        assertEquals("the echo of 4", SoloistVolume.Action.None, volume.onSoloist(27, androidIndex = 4, maxIndex = 15))
        t += 6_000
        assertEquals("somebody, later", SoloistVolume.Action.SetAndroid(13), volume.onSoloist(87, androidIndex = 4, maxIndex = 15))
    }

    @Test
    fun `at the start of a stream a word of 100 percent raises the phone two steps at most`() {
        var t = 0L
        val volume = SoloistVolume({ t })
        volume.sync(4, 15)
        volume.sent(true)
        t = 10_000
        volume.onStream()
        t = 11_000
        assertEquals(SoloistVolume.Action.SetAndroid(6), volume.onSoloist(100, androidIndex = 4, maxIndex = 15))
        // And the PC is told so (B-2): left at 100%, it was obeyed a moment later.
        assertEquals(SoloistVolume.Action.SetSoloist(40), volume.cut(100, androidIndex = 6, maxIndex = 15))
        assertEquals(SoloistVolume.Action.None, volume.onSoloist(40, androidIndex = 6, maxIndex = 15))
        // Lowering is never held back.
        assertEquals(SoloistVolume.Action.SetAndroid(1), volume.onSoloist(6, androidIndex = 6, maxIndex = 15))
        // Past the first seconds, the listener's word from a PC is followed.
        t = 20_000
        assertEquals(SoloistVolume.Action.SetAndroid(15), volume.onSoloist(100, androidIndex = 1, maxIndex = 15))
        // A new run: told again before anything is obeyed.
        volume.reset()
        assertEquals(SoloistVolume.Action.SetSoloist(100), volume.onSoloist(30, androidIndex = 15, maxIndex = 15))
    }

    @Test
    fun `the level is read, not changed`() {
        val data = floats(0.1f, -0.8f, 0.3f, 0f)
        val before = data.copyOf()
        assertEquals(0.8f, PcmLevel.peak(data, data.size, PcmEncoding.FLOAT, stride = 1), 0.0001f)
        assertTrue(before.contentEquals(data))
    }

    /**
     * REVISIONE SOLOIST 8, R9 (fallisce su 363f959e). Barra, testi (thread principale) e lettore della
     * FIFO leggono la testina ognuno per conto suo e la passano all'orologio dopo: la lettura
     * piu' vecchia puo' arrivare per ultima, e non e' una traccia nuova.
     */
    @Test
    fun `revisione8 una lettura della testina arrivata tardi non e' un'altra traccia`() {
        val l = Listening()
        val at = l.clock.place(SoloistPosition(0, l.t, 1.0))
        l.seconds(30)
        assertEquals(29_700L, l.clock.positionNow(at))
        l.clock.onPlayed(29_690.0) // letta dal thread principale un attimo prima
        l.seconds(1)
        assertEquals(30_700L, l.clock.positionNow(at))
        assertEquals("musica ancora da sentire", 300.0, l.clock.latencyMs(), 1.0)
    }
}
