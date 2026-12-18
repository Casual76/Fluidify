// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback.soloist

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** S6: the guide, the Soloist page, the badge and the log that may leave the phone. */
class SoloistScreensTest {

    private val none = SoloistGuideFacts(hasKey = false, hasBinary = false)

    // ------------------------------------------------------------------ guide

    @Test
    fun `the guide starts at the key and goes step by step`() {
        assertEquals(SoloistGuideStep.KEY, SoloistGuide.state(none).step)
        val key = none.copy(hasKey = true)
        assertEquals(SoloistGuideStep.DOWNLOAD, SoloistGuide.state(key).step)
        val build = key.copy(hasBinary = true)
        val pair = SoloistGuide.state(build)
        assertEquals(SoloistGuideStep.PAIR, pair.step)
        assertFalse(pair.complete)
        val done = SoloistGuide.state(build.copy(signedIn = true, account = AccountMatch.SAME))
        assertTrue(done.complete)
        assertNull(done.problem)
    }

    @Test
    fun `signed in to another account is not done and says so`() {
        val other = SoloistGuide.state(
            none.copy(hasKey = true, hasBinary = true, signedIn = true, account = AccountMatch.DIFFERENT),
        )
        assertFalse(other.pairDone)
        assertFalse(other.complete)
        assertEquals(SoloistGuideProblem.OTHER_ACCOUNT, other.problem)
    }

    @Test
    fun `an unknown account does not block the pairing`() {
        val unknown = SoloistGuide.state(none.copy(hasKey = true, hasBinary = true, signedIn = true))
        assertTrue(unknown.pairDone)
    }

    @Test
    fun `a failed download is said, but not while it runs again`() {
        val failed = none.copy(hasKey = true, downloadFailed = true)
        assertEquals(SoloistGuideProblem.DOWNLOAD_FAILED, SoloistGuide.state(failed).problem)
        assertNull(SoloistGuide.state(failed.copy(downloading = true)).problem)
        assertNull(SoloistGuide.state(failed.copy(hasBinary = true)).problem)
    }

    @Test
    fun `Soloist that gives up or never runs is «does not start», an expired build is not`() {
        val ready = none.copy(hasKey = true, hasBinary = true)
        assertEquals(SoloistGuideProblem.NOT_STARTING, SoloistGuide.state(ready.copy(gaveUp = true)).problem)
        assertEquals(SoloistGuideProblem.NOT_STARTING, SoloistGuide.state(ready.copy(notRunningAfterStart = true)).problem)
        assertNull(SoloistGuide.state(ready.copy(gaveUp = true, expired = true)).problem)
    }

    @Test
    fun `a pairing that ended with nobody signed in is said, not while it waits`() {
        val ready = none.copy(hasKey = true, hasBinary = true, pairingTimedOut = true)
        assertEquals(SoloistGuideProblem.PAIRING_TIMED_OUT, SoloistGuide.state(ready).problem)
        assertNull(SoloistGuide.state(ready.copy(pairing = true)).problem)
        assertNull(SoloistGuide.state(ready.copy(signedIn = true)).problem)
    }

    @Test
    fun `the guide opens when Soloist is switched on with something left to do`() {
        val incomplete = SoloistGuide.state(none)
        val complete = SoloistGuide.state(none.copy(hasKey = true, hasBinary = true, signedIn = true))
        assertTrue(SoloistGuide.opensOnSwitch(wasWanted = false, wanted = true, state = incomplete))
        assertFalse(SoloistGuide.opensOnSwitch(wasWanted = false, wanted = true, state = complete))
        assertFalse(SoloistGuide.opensOnSwitch(wasWanted = true, wanted = true, state = incomplete))
        assertFalse(SoloistGuide.opensOnSwitch(wasWanted = true, wanted = false, state = incomplete))
    }

    // ------------------------------------------------------------------- page

    private val build = SoloistBuild(sha256 = "a".repeat(64), size = 13_000_000, downloadedAt = 0, expiresAt = 10 * DAY)
    private val playing = SoloistStatus(running = true, loggedIn = true, playback = "playing", codec = "flac", account = "alessio")
    private val float = SoloistAudioState(rate = 44_100, channels = 2, source = "float", output = "float", playing = true, lattice = "24-bit")

    private fun page(
        status: SoloistStatus = playing,
        front: Boolean = true,
        audio: SoloistAudioState = float,
        normalize: Boolean = true,
        decision: EngineDecision? = EngineDecision(SoloistEngineChoice.SOLOIST),
        build: SoloistBuild? = this.build,
    ) = SoloistPage.state(status, decision, front, build, now = 3 * DAY, audio = audio, normalize = normalize, signedInOnce = true)

    @Test
    fun `the page says Soloist plays, lossless, and why it is not bit-perfect`() {
        val state = page()
        assertEquals(SoloistPlayingEngine.SOLOIST, state.engine)
        assertNull(state.reason)
        assertTrue(state.lossless)
        assertFalse(state.bitPerfect)
        assertEquals(BitPerfectBlock.NORMALIZATION, state.bitPerfectBlock)
        assertEquals(BitPerfectBlock.MIXED_BY_ANDROID, page(normalize = false).bitPerfectBlock)
        val pure = page(normalize = false, audio = float.copy(bitPerfect = true))
        assertTrue(pure.bitPerfect)
        assertNull(pure.bitPerfectBlock)
    }

    @Test fun pairedSoloistIsNotReportedAsSignedOutWhenTheBuiltInPlayerIsInFront() {
        val state = page(status = playing.copy(accountMatch = AccountMatch.SAME, playback = "paused"),
            front = false)
        assertEquals(SoloistPlayingEngine.BUILT_IN, state.engine)
        assertNull(state.reason)
        assertFalse(state.lossless)
        assertFalse(state.canRetry)
    }

    @Test fun currentDownloadExplainsTheBuiltInPlayerWithoutHidingOtherAccountErrors() {
        fun state(front: Boolean, decision: EngineDecision) = SoloistPage.state(
            status = playing, decision = decision, front = front, build = build, now = 0,
            audio = float, normalize = false, signedInOnce = true,
            localReason = FallbackReason.DOWNLOADED_TRACK,
        )
        val ready = EngineDecision(SoloistEngineChoice.SOLOIST)
        assertEquals(FallbackReason.DOWNLOADED_TRACK, state(false, ready).reason)
        assertNull(state(true, ready).reason)
        val mismatch = EngineDecision(SoloistEngineChoice.LIBRESPOT, FallbackReason.OTHER_ACCOUNT)
        assertEquals(FallbackReason.OTHER_ACCOUNT, state(false, mismatch).reason)
    }

    @Test fun onlyASavedConfirmationCanExplainMissingLiveFactsWhileIdle() {
        fun pageState(status: SoloistStatus = SoloistStatus(), confirmed: Boolean = true,
                      paired: Boolean = true, failure: FallbackReason = FallbackReason.NOT_SIGNED_IN) =
            SoloistPage.state(status, EngineDecision(SoloistEngineChoice.LIBRESPOT, failure),
                front = false, build = build, now = 0, audio = SoloistAudioState(), normalize = false,
                signedInOnce = paired, savedPairingConfirmed = confirmed)
        assertNull(pageState().reason)
        assertTrue(pageState().pairedWhileIdle)
        assertFalse(pageState(confirmed = false).pairedWhileIdle)
        assertFalse(pageState(SoloistStatus(accountMatch = AccountMatch.DIFFERENT)).pairedWhileIdle)
        assertEquals(FallbackReason.NOT_SIGNED_IN, pageState(confirmed = false).reason)
        assertEquals(FallbackReason.NOT_SIGNED_IN, pageState(paired = false).reason)
        assertEquals(FallbackReason.NOT_SIGNED_IN, pageState(SoloistStatus(running = true)).reason)
        assertEquals(FallbackReason.NO_CONTROL, pageState(failure = FallbackReason.NO_CONTROL).reason)
        assertEquals(FallbackReason.OTHER_ACCOUNT, pageState(failure = FallbackReason.OTHER_ACCOUNT).reason)
        assertEquals(FallbackReason.OFFLINE, pageState(failure = FallbackReason.OFFLINE).reason)
    }

    @Test
    fun `the page says the built-in player plays, and why`() {
        val offline = page(front = false, decision = EngineDecision(SoloistEngineChoice.LIBRESPOT, FallbackReason.OFFLINE))
        assertEquals(SoloistPlayingEngine.BUILT_IN, offline.engine)
        assertEquals(FallbackReason.OFFLINE, offline.reason)
        assertEquals(BitPerfectBlock.NOT_PLAYING, offline.bitPerfectBlock)
        assertFalse(offline.lossless)
        val notLossless = page(status = playing.copy(codec = "vorbis"), audio = float.copy(lattice = null))
        assertEquals(BitPerfectBlock.NOT_LOSSLESS, notLossless.bitPerfectBlock)
    }

    @Test
    fun `the build is shown by 12 characters, and its days`() {
        val state = page()
        assertEquals("a".repeat(12), state.buildSha)
        assertEquals(7, state.daysLeft)
        assertFalse(state.daysEstimated)
        val estimated = page(build = build.copy(expiresAt = null, lastModified = null, downloadedAt = 0))
        assertTrue(estimated.daysEstimated)
        assertEquals(87, estimated.daysLeft)
        assertNull(page(build = null).buildSha)
    }

    @Test
    fun `retry and forget are offered when they mean something`() {
        assertFalse(page().canRetry)
        assertTrue(page(status = playing.copy(gaveUp = true)).canRetry)
        assertTrue(page(status = playing.copy(accountMatch = AccountMatch.DIFFERENT)).canRetry)
        assertTrue(page().canForget)
    }

    // ------------------------------------------------------------------ badge

    @Test
    fun `the badge says FLAC with bits and rate, and bit-perfect`() {
        val badge = SoloistBadges.of(playing, float.copy(bitPerfect = true), front = true, normalize = false)!!
        assertTrue(badge.lossless)
        assertEquals(24, badge.bits)
        assertTrue(badge.bitPerfect)
        assertEquals("FLAC 24/44.1", SoloistBadges.format(badge, Locale.ENGLISH))
        assertEquals("FLAC 24/44,1", SoloistBadges.format(badge, Locale.ITALIAN))
        assertEquals("FLAC 16/48", SoloistBadges.format(badge.copy(bits = 16, rateHz = 48_000), Locale.ENGLISH))
        assertEquals("FLAC", SoloistBadges.format(badge.copy(bits = null), Locale.ENGLISH))
    }

    @Test
    fun `no lossless no FLAC, and nothing in front no badge`() {
        val ogg = SoloistBadges.of(playing.copy(codec = "vorbis"), float.copy(lattice = null), front = true, normalize = false)!!
        assertFalse(ogg.lossless)
        assertFalse(ogg.bitPerfect)
        assertNull(SoloistBadges.format(ogg, Locale.ENGLISH))
        assertNull(SoloistBadges.of(playing, float, front = false, normalize = false))
        assertNull(SoloistBadges.of(playing.copy(running = false), float, front = true, normalize = false))
    }

    @Test
    fun `bit-perfect needs the normalisation off and the lattice proof`() {
        val dac = float.copy(bitPerfect = true)
        assertFalse(SoloistBadges.of(playing, dac, front = true, normalize = true)!!.bitPerfect)
        assertTrue(SoloistBadges.of(playing, dac, front = true, normalize = false)!!.bitPerfect)
        // FLAC said by the log, but the samples not proven: not bit-perfect yet.
        assertFalse(SoloistBadges.of(playing, dac.copy(lattice = null), front = true, normalize = false)!!.bitPerfect)
    }

    @Test
    fun `samples proven on the lattice count as lossless without the codec line`() {
        val badge = SoloistBadges.of(playing.copy(codec = null), float.copy(lattice = "16-bit"), front = true, normalize = false)!!
        assertTrue(badge.lossless)
        assertEquals(16, badge.bits)
    }

    // -------------------------------------------------------------------- log

    @Test
    fun `the log leaves without the account, whole SHAs or long bare numbers`() {
        val sha = "0123456789abcdef".repeat(4)
        val line = SoloistShareableLog.line(
            "logged in as Alessio_99; installed build $sha (13456789 bytes); account alessio_99 again; pid 12345",
            account = "alessio_99",
        )
        assertFalse(line.contains("alessio_99", ignoreCase = true))
        assertTrue(line.contains("logged in as [account]"))
        assertFalse(line.contains(sha))
        assertTrue(line.contains("0123456789ab…"))
        assertTrue(line.contains("13_456_789 bytes"))
        assertTrue(line.contains("pid 12345"))
    }

    @Test
    fun `a device id is cut, times and short numbers stay`() {
        val line = SoloistShareableLog.line("device_id=" + "f".repeat(40) + " port 51234 after 12 s", account = null)
        assertTrue(line.contains("device_id=ffffffffffff…"))
        assertTrue(line.contains("port 51234 after 12 s"))
    }

    @Test
    fun `the page and its copy follow the phone time zone including summer time`() {
        val previous = java.util.TimeZone.getDefault()
        try {
            java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Europe/Rome"))
            val entries = listOf("2026-07-15", "2026-12-15").map {
                val at = java.time.Instant.parse("${it}T13:54:00Z").toEpochMilli()
                SoloistDiagnostics.Entry(at, SoloistDiagnostics.Kind.ENGINE, "started")
            }
            val lines = SoloistShareableLog.dump(entries, account = null).lines()
            assertTrue(lines[0].startsWith("2026-07-15 15:54:00 +02:00"))
            assertTrue(lines[1].startsWith("2026-12-15 14:54:00 +01:00"))
        } finally { java.util.TimeZone.setDefault(previous) }
    }

    @Test
    fun `the dump keeps the newest lines within the limit`() {
        val entries = (1..50).map { SoloistDiagnostics.Entry(it * 1_000L, SoloistDiagnostics.Kind.ENGINE, "line $it") }
        val dump = SoloistShareableLog.dump(entries, account = null, limitChars = 200, zone = java.util.TimeZone.getTimeZone("UTC"))
        assertTrue(dump.length <= 200)
        assertTrue(dump.endsWith("engine line 50"))
        assertFalse(dump.contains("line 1\n"))
        assertTrue(dump.startsWith("1970-01-01 00:00:"))
    }

    @Test
    fun `the phone own name is left out like the account`() {
        val line = SoloistShareableLog.line(
            "pairing as Galaxy di Marta · Soloist (Fluidify)",
            account = null,
            names = listOf("Galaxy di Marta"),
        )
        assertEquals("pairing as [device name] · Soloist (Fluidify)", line)
    }

    @Test
    fun `the report says the switch and the build before the log`() {
        val sha = "0123456789abcdef".repeat(4)
        val entries = listOf(SoloistDiagnostics.Entry(1_000L, SoloistDiagnostics.Kind.PROCESS, "exited 137 after 12 s"))
        val report = SoloistShareableLog.report(SoloistChoice(wanted = true), made = true, buildSha = sha, entries = entries, account = null)
        val lines = report.lines()
        assertEquals("Soloist: on; build: 0123456789ab; events: 1", lines[0])
        assertEquals("1970-01-01 00:00:01 process exited 137 after 12 s", lines[1])
        assertFalse(report.contains(sha))
    }

    @Test
    fun `the report of a Soloist never made in this process is not blank`() {
        val off = SoloistShareableLog.report(SoloistChoice(), made = false, buildSha = null, entries = emptyList(), account = null)
        assertTrue(off.startsWith("Soloist: off; build: none; events: 0\n"))
        assertTrue(off.contains("has not run since Fluidify started"))
        val braked = SoloistShareableLog.report(
            SoloistChoice(wanted = true, remoteOff = true), made = true, buildSha = null, entries = emptyList(), account = null,
        )
        assertEquals("Soloist: on, suspended from afar; build: none; events: 0\nNo events yet.", braked)
    }

    @Test
    fun `a full log stays under the engine limit of a section`() {
        // The record holds 400 lines of at most 600 characters: far more than the 24 000 a section may have.
        val entries = (1..400).map {
            SoloistDiagnostics.Entry(it * 1_000L, SoloistDiagnostics.Kind.LOG, "line $it " + "x ".repeat(295))
        }
        val report = SoloistShareableLog.report(SoloistChoice(wanted = true), made = true, buildSha = null, entries = entries, account = null)
        assertTrue(report.length <= SoloistShareableLog.REPORT_LIMIT + 100)
        assertTrue(report.length < 24_000)
        assertTrue(report.lines().last().contains("line 400 "))
    }

    @Test
    fun `digits are grouped by threes from the right`() {
        assertEquals("1_234_567", SoloistShareableLog.group("1234567"))
        assertEquals("12_345_678", SoloistShareableLog.group("12345678"))
    }

    private companion object {
        const val DAY = 24L * 60 * 60 * 1000
    }

    // ------------------------------------------------- the pairing as it is (14/12)

    @Test
    fun `the pairing step says where it stands and asks to connect only when not connected`() {
        val ready = none.copy(hasKey = true, hasBinary = true)
        assertEquals(SoloistPairPhase.NOT_CONNECTED, SoloistGuide.state(ready).pairPhase)
        assertEquals(SoloistPairPhase.WAITING_FOR_PC, SoloistGuide.state(ready.copy(pairing = true)).pairPhase)
        val noChannel = SoloistGuide.state(ready.copy(pairing = true, paired = true))
        assertEquals(SoloistPairPhase.CONNECTED_NO_CHANNEL, noChannel.pairPhase)
        assertTrue(noChannel.pairPhase.connected)
        assertFalse(noChannel.pairDone)
        assertNull(noChannel.problem)
        val unreachable = SoloistGuide.state(ready.copy(paired = true, unreachable = true, pairingTimedOut = true))
        assertEquals(SoloistPairPhase.CONNECTED_UNREACHABLE, unreachable.pairPhase)
        assertEquals(SoloistGuideProblem.NO_CONTROL, unreachable.problem)
        val done = SoloistGuide.state(ready.copy(paired = true, signedIn = true, account = AccountMatch.SAME))
        assertEquals(SoloistPairPhase.READY, done.pairPhase)
        assertTrue(done.complete)
        // Another account: not connected for Fluidify, «forget and connect again».
        val other = SoloistGuide.state(ready.copy(paired = true, signedIn = true, account = AccountMatch.DIFFERENT))
        assertEquals(SoloistPairPhase.NOT_CONNECTED, other.pairPhase)
        assertEquals(SoloistGuideProblem.OTHER_ACCOUNT, other.problem)
        assertFalse(SoloistPairPhase.NOT_CONNECTED.connected || SoloistPairPhase.WAITING_FOR_PC.connected)
    }

    @Test
    fun `a pairing the PC answered is never said timed out, however it ended`() {
        // The review of 14/12: «Account connected» and «nobody chose the phone in time» together.
        val ready = none.copy(hasKey = true, hasBinary = true)
        val stopped = SoloistGuide.state(ready.copy(paired = true, pairingTimedOut = true))
        assertNull(stopped.problem)
        assertEquals(SoloistPairPhase.CONNECTED_NO_CHANNEL, stopped.pairPhase)
        val confirmed = SoloistGuide.state(ready.copy(paired = true, signedIn = true, account = AccountMatch.SAME, pairingTimedOut = true))
        assertNull(confirmed.problem)
        // Nobody answered: still said.
        assertEquals(SoloistGuideProblem.PAIRING_TIMED_OUT, SoloistGuide.state(ready.copy(pairingTimedOut = true)).problem)
    }

    @Test
    fun `the page offers Retry when Soloist was connected but not reached`() {
        val stopped = SoloistStatus()
        val state = SoloistPage.state(
            stopped, EngineDecision(SoloistEngineChoice.LIBRESPOT, FallbackReason.NO_CONTROL), front = false, build = null,
            now = 0, audio = SoloistAudioState(), normalize = false, signedInOnce = true,
        )
        assertEquals(FallbackReason.NO_CONTROL, state.reason)
        assertTrue(state.canRetry)
        assertTrue(state.canForget)
        assertFalse(
            SoloistPage.state(stopped, EngineDecision(SoloistEngineChoice.LIBRESPOT, FallbackReason.NOT_SIGNED_IN), false, null, 0,
                SoloistAudioState(), false, true).canRetry,
        )
    }
}
