package dev.pampa.fluidify.wear.protocol

import kotlinx.serialization.Serializable
import org.junit.Assert.*
import org.junit.Test

class I15AirPodsBatteryCodecTest {
    @Serializable private data class OldReader(val seq: Long, val sentAtEpochMs: Long, val isPlaying: Boolean = false)
    @Serializable private data class OldLevel(val percent: Int, val observedAtEpochMs: Long)

    @Test fun literalOldPhonePayloadHasNoBatteryAndStillPlays() {
        val old = """{"seq":17,"sentAtEpochMs":100000,"source":"PHONE","isPlaying":true}"""
        val decoded = WearCodec.decode(PlaybackSnapshot.serializer(), old.encodeToByteArray())
        assertTrue(decoded.isPlaying)
        assertNull(decoded.airPodsBattery)
    }

    @Test fun oldWatchReaderIgnoresNewOptionalTelemetry() {
        val snapshot = PlaybackSnapshot(18, 100_000, source = PlaybackSource.PHONE, isPlaying = true,
            airPodsBattery = AirPodsBatterySnapshot("session", "connection", right = AirPodsBatteryLevel(42, 99_000)))
        val encoded = WearCodec.encode(PlaybackSnapshot.serializer(), snapshot)
        assertEquals(OldReader(18, 100_000, true), WearCodec.decode(OldReader.serializer(), encoded))
        assertEquals(snapshot, WearCodec.decode(PlaybackSnapshot.serializer(), encoded))
    }

    @Test fun oneComponentNeverFillsTheOthersAndTrueZeroSurvives() {
        val literal = """{"seq":1,"sentAtEpochMs":100000,"airPodsBattery":{"accountSession":"a","sourceSession":"s","right":{"percent":0,"observedAtEpochMs":99000}}}"""
        val battery = WearCodec.decode(PlaybackSnapshot.serializer(), literal.encodeToByteArray()).airPodsBattery!!
        assertEquals(0, battery.right!!.percent)
        assertNull(battery.left)
        assertNull(battery.case)
    }

    @Test fun chargingIsOptionalBothWays() {
        val charging = AirPodsBatteryLevel(80, 99_000, charging = true)
        val sent = WearCodec.encode(AirPodsBatteryLevel.serializer(), charging)
        assertEquals(charging, WearCodec.decode(AirPodsBatteryLevel.serializer(), sent))
        // A watch of before the field reads the level as it always did.
        assertEquals(OldLevel(80, 99_000), WearCodec.decode(OldLevel.serializer(), sent))
        // A phone of before the field does not say: not known to be charging.
        val old = """{"percent":80,"observedAtEpochMs":99000}"""
        assertFalse(WearCodec.decode(AirPodsBatteryLevel.serializer(), old.encodeToByteArray()).charging)
        // The same for an old reading: said by a new phone, passed over by an old watch, unsaid by an old phone.
        val stale = AirPodsBatteryLevel(80, 99_000, stale = true)
        assertEquals(stale, WearCodec.decode(AirPodsBatteryLevel.serializer(), WearCodec.encode(AirPodsBatteryLevel.serializer(), stale)))
        assertEquals(OldLevel(80, 99_000), WearCodec.decode(OldLevel.serializer(), WearCodec.encode(AirPodsBatteryLevel.serializer(), stale)))
        assertFalse(WearCodec.decode(AirPodsBatteryLevel.serializer(), old.encodeToByteArray()).stale)
        // And off the charger nothing is added to what travels.
        assertEquals(old, WearCodec.encode(AirPodsBatteryLevel.serializer(), charging.copy(charging = false)).decodeToString())
    }

    @Test fun absentFeatureDoesNotChangeOldMinimalWirePayload() {
        assertEquals("""{"seq":1,"sentAtEpochMs":2}""",
            WearCodec.encode(PlaybackSnapshot.serializer(), PlaybackSnapshot(1, 2)).decodeToString())
    }
}
