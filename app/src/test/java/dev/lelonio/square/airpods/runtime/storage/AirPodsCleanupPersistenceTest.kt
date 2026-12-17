// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.airpods.runtime.storage

import org.junit.Assert.*
import org.junit.Test

/** Corrective I2 regressions PREPARED, NOT EXECUTED. */
class AirPodsCleanupPersistenceTest {
    private class Disk : RuntimePersistence {
        var bytes: ByteArray? = null
        var fail = false
        override fun read() = bytes
        override fun commit(bytes: ByteArray): Boolean { if (fail) return false; this.bytes = bytes; return true }
    }
    private val pair = PairAddress("AA:BB:CC:DD:EE:01")
    private fun target() = PendingCompanionCleanup("origin", pair, 4, "own", "a".repeat(64))
    @Test fun forgetAndCleanupAuthoritySurviveNewStoreWithoutImportingConsentOrSetup() {
        val disk = Disk(); val store = AirPodsRuntimeStore(disk)
        store.select(pair).getOrThrow(); store.recordSetup(pair, PairVerification("model", "build", 1)).getOrThrow()
        store.forgetWithCleanup(pair, target()).getOrThrow()
        val recreated = AirPodsRuntimeStore(disk); val data = recreated.snapshot().getOrThrow()
        assertNull(data.selectedPair); assertTrue(data.pairs.isEmpty()); assertFalse(data.start.enabled)
        assertTrue(data.start.suppressUntilExplicitResume); assertEquals(listOf(target()), data.pendingCleanup)
        assertFalse(data.toString().contains(pair.value))
        assertTrue(pair in data.excludedFromDiscovery)
        recreated.completeCleanup(target()).getOrThrow()
        assertTrue(AirPodsRuntimeStore(disk).snapshot().getOrThrow().pendingCleanup.isEmpty())
    }
    @Test fun failedPrepareCommitNeverDropsOriginalDestination() {
        val disk = Disk(); val store = AirPodsRuntimeStore(disk); store.select(pair).getOrThrow()
        val before = disk.bytes!!.clone(); disk.fail = true
        assertTrue(store.forgetWithCleanup(pair, target()).isFailure)
        assertArrayEquals(before, disk.bytes); assertEquals(pair, store.snapshot().getOrThrow().selectedPair)
    }
    @Test fun legacyVersionsMigrateWithoutInventingCleanupIdentityOrConsent() {
        for (version in 1..5) {
            val data = AirPodsRuntimeCodec.decode(legacy(version))
            assertEquals(6, data.schemaVersion); assertTrue(data.excludedFromDiscovery.isEmpty()); assertTrue(data.pendingCleanup.isEmpty())
            assertFalse(data.start.enabled); assertNull(data.selectedPair); assertTrue(data.pairs.isEmpty())
            assertEquals(data, AirPodsRuntimeCodec.decode(AirPodsRuntimeCodec.encode(data)))
        }
    }
    @Test fun aDisableCoveredByAnInterruptionIsStillADisable() {
        val covers = listOf(null, SuppressReason.REVOKED, SuppressReason.USER_REQUESTED_EXIT,
            SuppressReason.UNCLEAN_PROCESS, SuppressReason.START_FAILED)
        for (version in 1..5) for (cover in covers) {
            val data = AirPodsRuntimeCodec.decode(legacy(version, cover, pair))
            assertEquals("v$version $cover", SuppressReason.DISABLED, data.start.userStop)
            assertEquals(cover, data.start.interruption)
            // Still on, or never verified: nobody had switched it off.
            assertNull(AirPodsRuntimeCodec.decode(legacy(version, cover, pair, enabled = true)).start.userStop)
            assertNull(AirPodsRuntimeCodec.decode(legacy(version, cover, pair, verified = false)).start.userStop)
        }
        assertEquals("an explicit reason is kept", SuppressReason.USER_STOP,
            AirPodsRuntimeCodec.decode(legacy(5, SuppressReason.USER_STOP, pair)).start.userStop)
    }

    @Test fun oldStopsAndRecoverableInterruptionsAreIndependentAfterUpgrade() {
        for (version in 1..5) for (reason in SuppressReason.entries) {
            val data = AirPodsRuntimeCodec.decode(legacy(version, reason))
            val deliberate = reason in setOf(SuppressReason.USER_STOP, SuppressReason.UNPAIRED, SuppressReason.DISABLED)
            assertEquals(deliberate, data.start.suppressUntilExplicitResume)
            assertEquals(reason.takeIf { deliberate }, data.start.userStop)
            assertEquals(reason.takeUnless { deliberate }, data.start.interruption)
            val both = data.copy(start = data.start.copy(interruption = SuppressReason.REVOKED))
            assertEquals(both, AirPodsRuntimeCodec.decode(AirPodsRuntimeCodec.encode(both)))
        }
    }

    @Test fun unresolvedAndKnownAbsentMarkersRemainDistinctAcrossCodec() {
        val unresolved = target().copy(associationId = null, identity = null, handleCaptured = false)
        for (marker in listOf(unresolved, unresolved.copy(knownAbsent = true))) {
            val data = AirPodsRuntimeData(pendingCleanup = listOf(marker))
            assertEquals(data, AirPodsRuntimeCodec.decode(AirPodsRuntimeCodec.encode(data)))
        }
    }
    @Test fun completingOriginalMarkerPreservesNewPairAndOtherCleanup() {
        val disk = Disk(); val store = AirPodsRuntimeStore(disk); store.select(pair).getOrThrow()
        store.forgetWithCleanup(pair, target()).getOrThrow()
        store.select(pair).getOrThrow(); store.recordSetup(pair, PairVerification("new", "new-build", 2)).getOrThrow()
        val before = store.snapshot().getOrThrow()
        store.completeCleanup(target()).getOrThrow()
        assertEquals(before.copy(pendingCleanup = emptyList()), store.snapshot().getOrThrow())
    }
    @Test fun newSetupCancelsOlderRemovalDurablyEvenAfterSelectingAnotherPair() {
        val disk = Disk(); val store = AirPodsRuntimeStore(disk)
        store.select(pair).getOrThrow(); store.forgetWithCleanup(pair, target()).getOrThrow()
        store.select(pair).getOrThrow()
        store.select(PairAddress("AA:BB:CC:DD:EE:02")).getOrThrow()
        val restored = AirPodsRuntimeStore(disk).snapshot().getOrThrow()
        assertTrue(restored.pendingCleanup.isEmpty())
        assertFalse(pair in restored.excludedFromDiscovery)
        assertEquals(listOf(target()), restored.cancelledCleanup)
    }
    @Test fun failedNewSetupCommitRetainsRemovalAndDoesNotRecordCancellation() {
        val disk = Disk(); val store = AirPodsRuntimeStore(disk)
        store.select(pair).getOrThrow(); store.forgetWithCleanup(pair, target()).getOrThrow()
        disk.fail = true; assertTrue(store.select(pair).isFailure)
        val restored = AirPodsRuntimeStore(disk).snapshot().getOrThrow()
        assertNull(restored.selectedPair); assertEquals(listOf(target()), restored.pendingCleanup)
        assertTrue(restored.cancelledCleanup.isEmpty())
    }

    @Test fun frozenV3CleanupMigratesPublicHandleWithoutTrustingFingerprint() {
        // Independent v3 wire fixture: empty operational data + one own ID cleanup.
        val bytes = java.io.ByteArrayOutputStream()
        java.io.DataOutputStream(bytes).use { out ->
            out.writeInt(0x41505231); out.writeInt(3)
            out.writeBoolean(false); out.writeBoolean(false); out.writeInt(-1); out.writeLong(0)
            out.writeBoolean(false); out.writeInt(0); out.writeInt(0); out.writeBoolean(false); out.writeBoolean(false)
            out.writeBoolean(false); out.writeInt(0); out.writeBoolean(false); out.writeInt(1)
            out.writeUTF("old"); out.writeUTF(pair.value); out.writeInt(4); out.writeUTF("own")
            out.writeBoolean(true); out.writeUTF("a".repeat(64)); out.writeBoolean(false)
        }
        val data = AirPodsRuntimeCodec.decode(bytes.toByteArray())
        assertTrue(data.pendingCleanup.single().handleCaptured)
        assertTrue(data.cancelledCleanup.isEmpty())
        assertEquals(data, AirPodsRuntimeCodec.decode(AirPodsRuntimeCodec.encode(data)))
    }

}

/** Bytes as the builds before schema 6 wrote them, with one reason for every suppression. */
internal fun legacy(version: Int, reason: SuppressReason? = null, pair: PairAddress? = null,
    enabled: Boolean = false, verified: Boolean = true): ByteArray {
    val bytes = java.io.ByteArrayOutputStream()
    java.io.DataOutputStream(bytes).use { out ->
        out.writeInt(0x41505231); out.writeInt(version)
        out.writeBoolean(enabled); out.writeBoolean(reason != null)
        out.writeInt(reason?.ordinal ?: -1); out.writeLong(if (reason == null && pair == null) 0L else 7L)
        out.writeBoolean(false); out.writeInt(0); out.writeInt(0); out.writeBoolean(false); out.writeBoolean(false)
        out.writeBoolean(pair != null); pair?.let { out.writeUTF(it.value) }
        out.writeInt(if (pair == null) 0 else 1)
        pair?.let {
            out.writeUTF(it.value); out.writeBoolean(verified)
            if (verified) { out.writeUTF("A3063"); out.writeUTF("build"); out.writeLong(1L) }
            out.writeInt(-1); out.writeBoolean(true)
            repeat(8) { out.writeBoolean(true) }; out.writeInt(50); repeat(2) { out.writeBoolean(false) }
            if (version >= 2) repeat(4) { out.writeInt(0) }
        }
        out.writeBoolean(pair != null)
        if (version >= 3) out.writeInt(0)
        if (version >= 4) out.writeInt(0)
        if (version >= 5) out.writeInt(0)
    }
    return bytes.toByteArray()
}
