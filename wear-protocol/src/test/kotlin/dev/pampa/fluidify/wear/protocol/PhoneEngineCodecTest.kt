package dev.pampa.fluidify.wear.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/** Soloist S5: the snapshot says which of the phone's players plays, and old and new peers still talk. */
class PhoneEngineCodecTest {

    @Test
    fun theEngineTravelsAndIsLeftOutWhenNotKnown() {
        val soloist = PlaybackSnapshot(seq = 3, sentAtEpochMs = 4, source = PlaybackSource.PHONE, phoneEngine = PhoneEngine.SOLOIST)
        assertEquals(soloist, WearCodec.decode(PlaybackSnapshot.serializer(), WearCodec.encode(PlaybackSnapshot.serializer(), soloist)))
        val none = WearCodec.encode(PlaybackSnapshot.serializer(), PlaybackSnapshot(seq = 1, sentAtEpochMs = 2)).decodeToString()
        assertFalse(none.contains("phoneEngine"))
    }

    @Test
    fun anOldPhoneSaysNothingAndANewerEngineReadsAsUnknown() {
        val old = """{"seq":1,"sentAtEpochMs":2,"source":"PHONE","isPlaying":true}"""
        assertNull(WearCodec.decode(PlaybackSnapshot.serializer(), old.encodeToByteArray()).phoneEngine)
        val newer = """{"seq":1,"sentAtEpochMs":2,"source":"PHONE","phoneEngine":"SOMETHING_NEW"}"""
        val decoded = WearCodec.decode(PlaybackSnapshot.serializer(), newer.encodeToByteArray())
        assertNull(decoded.phoneEngine)
        assertEquals(PlaybackSource.PHONE, decoded.source)
    }
}
