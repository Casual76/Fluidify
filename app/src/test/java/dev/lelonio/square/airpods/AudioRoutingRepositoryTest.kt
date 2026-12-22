// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.airpods

import dev.lelonio.square.airpods.protocol.EarSample
import java.util.concurrent.LinkedBlockingQueue
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import org.junit.Assert.*
import org.junit.Test

/** Which smart-routing frames prove that the audio left this phone. All addresses are invented. */
class AudioRoutingRepositoryTest {
    private class Transport : AacpTransport {
        private val rx = LinkedBlockingQueue<ByteArray>()
        fun deliver(packet: ByteArray) { rx.put(packet) }
        override fun connect() {}
        override fun readSdu(): ByteArray? = rx.take().takeIf { it.isNotEmpty() }
        override fun write(packet: ByteArray) {}
        override fun close() { rx.offer(byteArrayOf()) }
    }
    private class Session(val repository: AirPodsRepository, val socket: Transport) {
        private var ears = 0
        @Volatile var ourMusic = true
        init { repository.ourMusicPlays = { ourMusic } }
        /** The person presses Play here after the pause. */
        fun play() = repository.audioTakenBack(repository.state.value.generation)
        /** Delivers [frames] and returns once the reader has consumed them all. */
        suspend fun receive(vararg frames: ByteArray): Boolean {
            frames.forEach(socket::deliver)
            // A distinct ear frame closes the batch: the reader is strictly ordered.
            val mark = EarSample(++ears % 2, 0)
            socket.deliver(byteArrayOf(4, 0, 4, 0, 6, 0, mark.firstRaw.toByte(), 0))
            withTimeout(2_000) { repository.state.first { it.ears?.value == mark } }
            return moved
        }
        val moved get() = repository.state.value.audioMovedElsewhere?.value == true
    }
    private fun session(block: suspend (Session) -> Unit) = runBlocking {
        val scope = TestScope(); val socket = Transport()
        val repository = AirPodsRepository(scope, AirPodsClock { 100 })
        suspend fun await(stage: AacpStage) = withTimeout(2_000) { repository.state.first { it.stage == stage } }
        try {
            repository.construct { socket }; await(AacpStage.CONSTRUCTED)
            repository.connect(); await(AacpStage.CONNECTED)
            repository.handshake(); await(AacpStage.HANDSHAKE_SENT)
            repository.subscribe(); await(AacpStage.SUBSCRIBED)
            block(Session(repository, socket))
        } finally { repository.close(); scope.cancel() }
    }
    private val phone = byteArrayOf(2, 0, 0, 0, 0, 0x21)
    private val other = byteArrayOf(2, 0, 0, 0, 0, 0x42)
    private val third = byteArrayOf(2, 0, 0, 0, 0, 0x63)
    private fun header(opcode: Int) = byteArrayOf(4, 0, 4, 0, opcode.toByte(), 0)
    /** 0x0E: address reversed, then 0 none, 1 call, 2 media. */
    private fun source(host: ByteArray, kind: Int = 2) = header(0x0e) + host.reversedArray() + kind.toByte()
    /** 0x2E: count at byte 8, then eight bytes for each host, address not reversed. */
    private fun hosts(vararg all: ByteArray) = all.fold(header(0x2e) + byteArrayOf(1, 0, all.size.toByte())) { frame, host ->
        frame + host + byteArrayOf(1, 1)
    }
    private fun response(host: ByteArray, text: String) = header(0x11) + host.reversedArray() + text.toByteArray()

    @Test fun theListOfConnectedDevicesNeverMeansTheAudioLeft() = session { s ->
        assertFalse(s.receive(hosts(phone)))
        assertFalse(s.receive(hosts(phone, other)))
        assertFalse(s.receive(hosts(other, phone, third)))
    }
    @Test fun aSourceNamedBeforeKnowingWhichHostIsThisPhoneProvesNothing() = session { s ->
        assertFalse(s.receive(source(other)))
        assertFalse(s.receive(hosts(phone, other), source(other), source(phone)))
    }
    @Test fun aSourceThatNamesThisPhoneIsNotALoss() = session { s ->
        assertFalse(s.receive(hosts(phone), source(phone)))
        assertFalse(s.receive(hosts(phone, other), source(phone, kind = 1), source(phone)))
    }
    @Test fun aResponseWithoutTheLossTextIsNotALoss() = session { s ->
        assertFalse(s.receive(response(other, "ShowNearbyUI btName iPad")))
    }
    @Test fun aSourceOnAnotherHostIsALossOnceThisPhoneIsKnown() = session { s ->
        assertFalse(s.receive(hosts(phone), hosts(phone, other)))
        s.ourMusic = false
        assertFalse("neither a list alone nor a source while our music is silent say who we are",
            s.receive(source(other), source(phone), source(other)))
        s.ourMusic = true
        assertFalse(s.receive(source(phone)))
        assertFalse("no playback anywhere", s.receive(source(other, kind = 0)))
        assertTrue(s.receive(source(other)))
        assertFalse("the source came back", s.receive(source(phone)))
    }
    /** B-4: the first list left before our link was counted, and later ones name both. */
    @Test fun aFirstListWithOnlyTheOtherDeviceNeverMakesOurOwnMusicALoss() {
        for (otherPlaysFirst in listOf(false, true)) session { s ->
            assertFalse(s.receive(hosts(other), hosts(other, phone)))
            if (otherPlaysFirst) { s.ourMusic = false; s.receive(source(other)); s.ourMusic = true }
            repeat(3) { assertFalse("otherPlaysFirst=$otherPlaysFirst", s.receive(source(phone))) }
        }
    }
    /** C-2: the audio goes back and forth, and the other device takes it while our music still plays. */
    @Test fun anotherDeviceNamedBeforeAnyConfirmationEndsEveryCertainty() {
        for (first in listOf(hosts(other), hosts(phone))) session { s ->
            assertFalse(s.receive(first, hosts(other, phone)))
            if (first.contentEquals(hosts(phone))) assertFalse(s.receive(source(other)))
            repeat(3) {
                assertFalse(s.receive(source(phone)))
                assertFalse(s.receive(source(other)))
                assertFalse("round $it", s.receive(source(phone)))
                s.play()
            }
        }
    }
    /** The other device named while our music still played: the lesson is wrong, one Play corrects it. */
    @Test fun theSameSourceAfterAPlayEndsEveryCertainty() = session { s ->
        assertFalse(s.receive(hosts(other), hosts(other, phone), source(other)))
        assertTrue("wrong, once", s.receive(source(phone)))
        s.play()
        repeat(3) { assertFalse(s.receive(source(phone))) }
        assertFalse("for the whole session", s.receive(hosts(phone), source(phone), hosts(phone, other), source(other)))
        assertTrue("the explicit message still counts", s.receive(response(other, "audioRoutingSetOwnershipToFalse")))
    }
    @Test fun anotherDeviceThatReallyTakesTheAudioTwiceIsBelievedTwice() = session { s ->
        assertFalse(s.receive(hosts(phone), hosts(phone, other), source(phone)))
        repeat(2) {
            assertTrue(s.receive(source(other)))
            s.play()
            assertFalse("our own music, named again", s.receive(source(phone)))
        }
    }
    @Test fun aListWithoutTheDeviceBelievedToBeThisPhoneEndsEveryCertainty() {
        // The first list left before our own link was counted: it named only the other device.
        for (later in listOf(hosts(phone), hosts(phone, third))) session { s ->
            assertFalse(s.receive(hosts(other), later, source(phone)))
            assertFalse("nothing is learnt again in this session", s.receive(hosts(phone), hosts(phone, other), source(other)))
        }
    }
    @Test fun theSameDeviceReadInTheOtherByteOrderIsStillTheSame() {
        val reversed = phone.reversedArray()
        session { s ->
            assertFalse("a source that names us backwards", s.receive(hosts(phone), source(reversed)))
            assertFalse("a list that names us backwards is no contradiction", s.receive(hosts(reversed, other), source(phone)))
            assertTrue("in either order the other one is the other one", s.receive(source(other.reversedArray())))
            assertFalse(s.receive(source(reversed)))
        }
        session { s ->
            assertFalse(s.receive(hosts(phone), hosts(other), source(phone), source(reversed), source(other)))
        }
    }
    @Test fun aLossAndItsReturnInOnePacketEndWithTheAudioHere() = session { s ->
        // A fixed frame between them is how the decoder splits a coalesced packet.
        val ear = byteArrayOf(4, 0, 4, 0, 6, 0, 1, 1)
        assertFalse(s.receive(hosts(phone), hosts(phone, other), source(phone)))
        assertTrue(s.receive(source(phone) + ear + source(other)))
        assertFalse(s.receive(source(other) + ear + source(phone)))
    }
    @Test fun aSourceThatNoListNamesProvesNothing() = session { s ->
        assertFalse(s.receive(hosts(phone), source(phone), source(other)))
        assertFalse(s.receive(hosts(phone, other), source(third)))
    }
    @Test fun aResponseThatTakesOwnershipIsALossWithoutKnowingAnyAddress() = session { s ->
        assertTrue(s.receive(response(other, "audioRoutingSetOwnershipToFalse")))
    }
}
