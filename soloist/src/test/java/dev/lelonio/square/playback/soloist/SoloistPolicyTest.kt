// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback.soloist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SoloistPolicyTest {

    @Test fun downloadsDefaultToUnmeteredValidatedWifiAndRespectLocalOnly() {
        val wifi = DownloadNetwork(validated = true, wifi = true, metered = false, roaming = false)
        assertEquals(SoloistDownloads.WIFI, SoloistDownloads.from(null))
        assertEquals(SoloistDownloads.WIFI, SoloistDownloads.from("other"))
        for (choice in SoloistDownloads.entries) {
            assertEquals(choice, SoloistDownloads.from(choice.key))
            assertFalse(choice.allows(DownloadNetwork()))
            assertFalse(choice.allows(wifi.copy(validated = false)))
        }
        assertTrue(SoloistDownloads.WIFI.allows(wifi))
        assertFalse(SoloistDownloads.NEVER.allows(wifi))
        for (other in listOf(wifi.copy(wifi = false), wifi.copy(metered = true), wifi.copy(roaming = true))) {
            assertFalse(SoloistDownloads.WIFI.allows(other))
            assertTrue(SoloistDownloads.ONLINE.allows(other))
        }
        val ok = SoloistFallback.decide(ready)
        assertEquals(ok, SoloistFallback.forTrack(ok, TrackKind.DOWNLOADED, true))
        assertEquals(FallbackReason.LOCAL_FILE, SoloistFallback.forTrack(ok, TrackKind.LOCAL_FILE, true).reason)
        val offline = SoloistFallback.decide(ready.copy(online = false))
        assertEquals(offline, SoloistFallback.forTrack(offline, TrackKind.DOWNLOADED, true))
    }

    private val ready = SoloistFacts(wanted = true, supported = true, hasKey = true, hasBinary = true, signedIn = true, account = AccountMatch.SAME)

    @Test
    fun `Soloist plays only with everything in place, librespot says why otherwise`() {
        assertTrue(SoloistFallback.decide(ready).soloist)
        assertFalse(SoloistFallback.decide(ready.copy(account = AccountMatch.UNKNOWN)).soloist)
        val cases = mapOf(
            ready.copy(wanted = false) to FallbackReason.NOT_WANTED,
            ready.copy(supported = false) to FallbackReason.UNSUPPORTED,
            ready.copy(suspended = true) to FallbackReason.SUSPENDED,
            ready.copy(hasKey = false) to FallbackReason.NO_KEY,
            ready.copy(hasBinary = false) to FallbackReason.NO_BINARY,
            ready.copy(expired = true) to FallbackReason.EXPIRED,
            ready.copy(gaveUp = true) to FallbackReason.GAVE_UP,
            ready.copy(signedIn = false) to FallbackReason.NOT_SIGNED_IN,
            ready.copy(account = AccountMatch.DIFFERENT) to FallbackReason.OTHER_ACCOUNT,
            ready.copy(unreachable = true, account = AccountMatch.UNKNOWN) to FallbackReason.NO_CONTROL,
            ready.copy(online = false) to FallbackReason.OFFLINE,
        )
        cases.forEach { (facts, reason) ->
            val decision = SoloistFallback.decide(facts)
            assertEquals(SoloistEngineChoice.LIBRESPOT, decision.engine)
            assertEquals(reason, decision.reason)
        }
    }

    @Test
    fun `downloads and local files go to librespot, the rest stays on Soloist`() {
        val soloist = SoloistFallback.decide(ready)
        assertEquals(FallbackReason.DOWNLOADED_TRACK, SoloistFallback.forTrack(soloist, TrackKind.DOWNLOADED).reason)
        assertEquals(FallbackReason.LOCAL_FILE, SoloistFallback.forTrack(soloist, TrackKind.LOCAL_FILE).reason)
        assertTrue(SoloistFallback.forTrack(soloist, TrackKind.STREAM).soloist)
        val offline = SoloistFallback.decide(ready.copy(online = false))
        assertEquals(FallbackReason.OFFLINE, SoloistFallback.forTrack(offline, TrackKind.STREAM).reason)
    }

    @Test
    fun `Soloist runs before its sign-in only while pairing`() {
        assertFalse(SoloistFallback.shouldRun(ready.copy(signedIn = false), pairing = false))
        assertTrue(SoloistFallback.shouldRun(ready.copy(signedIn = false), pairing = true))
        assertTrue(SoloistFallback.shouldRun(ready.copy(online = false), pairing = false))
        assertFalse(SoloistFallback.shouldRun(ready.copy(networkAllowed = false), pairing = true))
        assertFalse(SoloistFallback.shouldRun(ready.copy(gaveUp = true), pairing = true))
    }

    @Test
    fun `two exits soon after starting give up, one restarts, an expired build gives up at once`() {
        val policy = SoloistCrashPolicy()
        assertEquals(ExitAction.Restart(2_000), policy.onExit(1, ranForMs = 5_000, expiredSaid = false))
        assertEquals(ExitAction.GiveUp(expired = false), policy.onExit(1, ranForMs = 5_000, expiredSaid = false))
        policy.reset()
        assertEquals(ExitAction.Restart(2_000), policy.onExit(1, ranForMs = 5_000, expiredSaid = false))
        assertEquals(ExitAction.Restart(2_000), policy.onExit(1, ranForMs = 600_000, expiredSaid = false))
        assertEquals(ExitAction.GiveUp(expired = true), policy.onExit(10, ranForMs = 600_000, expiredSaid = false))
        assertEquals(ExitAction.GiveUp(expired = true), SoloistCrashPolicy().onExit(0, ranForMs = 1, expiredSaid = true))
    }

    @Test
    fun `a sign-in without network is tried again after 10 s, then at most once a minute`() {
        var now = 100_000L
        val retry = SignInRetry { now }
        assertEquals(10_000L, retry.onNetworkError())
        assertNull(retry.onNetworkError())
        now += 10_000
        retry.onRestarted()
        now += 5_000
        assertEquals(55_000L, retry.onNetworkError())
    }

    @Test
    fun `the account check follows the log name or the app's device list`() {
        assertEquals(AccountMatch.SAME, SoloistAccountCheck.match("Alice", "alice"))
        assertEquals(AccountMatch.DIFFERENT, SoloistAccountCheck.match("bob", "alice"))
        assertEquals(AccountMatch.UNKNOWN, SoloistAccountCheck.match(null, "alice"))
        assertEquals(AccountMatch.SAME, SoloistAccountCheck.match(null, "alice", seenInAppDevices = true))
        assertEquals(AccountMatch.UNKNOWN, SoloistAccountCheck.match(null, null, seenInAppDevices = false))
        assertEquals(AccountMatch.DIFFERENT, SoloistAccountCheck.match("bob", "alice", seenInAppDevices = true))
    }

    @Test
    fun `Soloist has a Connect name of its own`() {
        for (model in listOf("SM-S931B", "SM-S931U1", "SM-S931N")) {
            assertEquals("Galaxy S25 · Soloist (Fluidify)", SoloistConnectName.of(model, testBuild = false))
        }
        assertEquals("Galaxy S25 · Soloist (Fluidify prova)", SoloistConnectName.of(" SM-S931B\n", testBuild = true))
        assertEquals("SM-S999B · Soloist (Fluidify)", SoloistConnectName.of("SM-S999B", testBuild = false))
        assertEquals("Android · Soloist (Fluidify)", SoloistConnectName.of(null, testBuild = false))
        val long = SoloistConnectName.of("x".repeat(200), testBuild = true)
        assertEquals(SoloistConnectName.MAX_LENGTH, long.length)
        assertTrue(long.endsWith(" · Soloist (Fluidify prova)"))
    }

    @Test
    fun `renewal steps follow the days left`() {
        val day = SoloistBuildStore.DAY_MS
        fun step(left: Long?, newer: Boolean, asked: Boolean = false, accepted: Boolean = false, checked: Long = 0, has: Boolean = true) =
            SoloistRenewal.step(now = 100 * day, hasBinary = has, expiresAt = left?.let { 100 * day + it * day }, checkedAt = checked,
                newerAvailable = newer, asked = asked, accepted = accepted)
        assertEquals(RenewalStep.RENEW_NOW, step(10, newer = false, has = false))
        assertEquals(RenewalStep.RENEW_NOW, step(0, newer = false))
        assertEquals(RenewalStep.CHECK, step(30, newer = false))
        assertEquals(RenewalStep.NOTHING, step(30, newer = false, checked = 100 * day))
        assertEquals(RenewalStep.NOTHING, step(30, newer = true, checked = 100 * day))
        assertEquals(RenewalStep.ASK, step(7, newer = true, checked = 100 * day))
        assertEquals(RenewalStep.NOTHING, step(7, newer = true, asked = true, checked = 100 * day))
        assertEquals(RenewalStep.RENEW, step(7, newer = true, asked = true, accepted = true, checked = 100 * day))
        assertEquals(RenewalStep.RENEW, step(2, newer = true, asked = true, checked = 100 * day))
        assertEquals(RenewalStep.CHECK, step(2, newer = false))
        assertEquals(3, SoloistRenewal.daysLeft(0, 2 * day + 1))
        assertNull(SoloistRenewal.daysLeft(0, null))
    }

    @Test
    fun `the cache is a tenth of the free space, between 300 MB and 2 GB`() {
        val mb = 1024L * 1024
        assertEquals(300L, SoloistCache.sizeMb(100 * mb))
        assertEquals(1000L, SoloistCache.sizeMb(10_000 * mb))
        assertEquals(2048L, SoloistCache.sizeMb(1_000_000 * mb))
    }

    @Test
    fun `Soloist signed in to another account does not run, even while pairing`() {
        assertFalse(SoloistFallback.shouldRun(ready.copy(account = AccountMatch.DIFFERENT), pairing = false))
        assertFalse(SoloistFallback.shouldRun(ready.copy(account = AccountMatch.DIFFERENT, signedIn = false), pairing = true))
        assertTrue(SoloistFallback.shouldRun(ready.copy(account = AccountMatch.UNKNOWN), pairing = false))
    }

    @Test
    fun `a check dated in the future is made again, a broken or blocked build is renewed now`() {
        val day = SoloistBuildStore.DAY_MS
        assertEquals(RenewalStep.CHECK, SoloistRenewal.step(now = 10 * day, hasBinary = true, expiresAt = 80 * day,
            checkedAt = 11 * day, newerAvailable = false, asked = false, accepted = false))
        assertEquals(RenewalStep.RENEW_NOW, SoloistRenewal.step(now = 10 * day, hasBinary = true, expiresAt = 80 * day,
            checkedAt = 10 * day, newerAvailable = false, asked = false, accepted = false, broken = true))
        assertEquals(RenewalStep.RENEW_NOW, SoloistRenewal.step(now = 10 * day, hasBinary = true, expiresAt = 80 * day,
            checkedAt = 10 * day, newerAvailable = false, asked = false, accepted = false, blocked = true))
    }

    @Test
    fun `the quality goes down a step when the network stalls, and back up after a quiet while or another network`() {
        var now = 0L
        val watch = SoloistQualityWatch { now }
        watch.onNetwork(QualityNetwork(metered = false))
        assertEquals(SoloistQuality.LOSSLESS, watch.effective(SoloistQuality.LOSSLESS))
        watch.onBuffering()
        assertEquals(SoloistQuality.LOSSLESS, watch.effective(SoloistQuality.LOSSLESS))
        now += 60_000
        watch.onBuffering()
        assertEquals(SoloistQuality.VERY_HIGH, watch.effective(SoloistQuality.LOSSLESS))
        // Two stalls far apart are not a network that cannot keep up.
        now += 10 * 60_000
        watch.onBuffering()
        now += 10 * 60_000
        watch.onBuffering()
        assertEquals(SoloistQuality.VERY_HIGH, watch.effective(SoloistQuality.LOSSLESS))
        now += SoloistQualityWatch.RECOVER_MS
        assertEquals(SoloistQuality.LOSSLESS, watch.effective(SoloistQuality.LOSSLESS))
        watch.onBuffering(); watch.onBuffering()
        assertEquals(SoloistQuality.VERY_HIGH, watch.effective(SoloistQuality.LOSSLESS))
        watch.onNetwork(QualityNetwork(metered = true))
        assertEquals(SoloistQuality.LOSSLESS, watch.effective(SoloistQuality.LOSSLESS))
        // Never below normal.
        repeat(10) { watch.onBuffering() }
        assertEquals(SoloistQuality.NORMAL, watch.effective(SoloistQuality.HIGH))
        assertTrue(SoloistQualityWatch.restartNow(SoloistQuality.LOSSLESS, SoloistQuality.VERY_HIGH, playing = false))
        assertFalse(SoloistQualityWatch.restartNow(SoloistQuality.LOSSLESS, SoloistQuality.VERY_HIGH, playing = true))
        assertFalse(SoloistQualityWatch.restartNow(null, SoloistQuality.VERY_HIGH, playing = false))
    }

    @Test
    fun `connected but not reached, Soloist waits for Retry and does not start by itself`() {
        val unreachable = ready.copy(unreachable = true, account = AccountMatch.UNKNOWN)
        assertFalse(SoloistFallback.shouldRun(unreachable, pairing = false))
        assertFalse(SoloistFallback.shouldRun(unreachable, pairing = true))
        assertTrue(SoloistFallback.shouldRun(unreachable.copy(unreachable = false), pairing = false))
        // Another account still wins: that is S8's check, and it forgets.
        assertEquals(FallbackReason.OTHER_ACCOUNT, SoloistFallback.decide(unreachable.copy(account = AccountMatch.DIFFERENT)).reason)
        // Not a reason that passes in seconds: the player does not wait on it.
        assertFalse(SoloistPlaysGrace.transient(SoloistFallback.decide(unreachable), loggedIn = false))
    }
}
