// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.soloist

import dev.antigravity.fluidengine.diagnostics.FluidReportSectionStatus
import dev.antigravity.fluidengine.diagnostics.FluidReportSections
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.lelonio.square.playback.soloist.SoloistChoice
import dev.lelonio.square.playback.soloist.SoloistDiagnostics
import dev.lelonio.square.playback.soloist.SoloistDiagnostics.Kind
import dev.lelonio.square.playback.soloist.SoloistShareableLog
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Soloist's log in «Report a problem» (engine R25, F8.94), through the engine's own pipeline:
 * asked for, cleaned by its filter of personal data and measured against its limits. The lines
 * are the ones SoloistEngine writes. What must survive the filter is what makes the log useful:
 * the times, the exit codes, the ports, the short build codes and the grouped sizes.
 */
class SoloistReportSectionTest {
    private val sha = "0123456789abcdef".repeat(4)
    private val start = 1_764_763_200_000L // 2025-12-03 12:00:00 UTC

    @After
    fun forget() = FluidReportSections.remove(KEY)

    private fun entry(second: Int, kind: Kind, message: String) =
        SoloistDiagnostics.Entry(start + second * 1_000L, kind, message)

    private val realistic = listOf(
        entry(0, Kind.DOWNLOAD, "installed build $sha (13456789 bytes)"),
        entry(1, Kind.ENGINE, "not started: build $sha refused by Fluidify"),
        entry(2, Kind.PAIRING, "pairing as Galaxy di Marta · Soloist (Fluidify)"),
        entry(3, Kind.SOCKET, "connected on 51234"),
        entry(4, Kind.LOG, "logged in as marta_99"),
        entry(5, Kind.ENGINE, "signed in; account same as the app's"),
        entry(6, Kind.AUDIO, "stream format float, 44100 Hz, 2 ch"),
        entry(7, Kind.PROCESS, "exited 137 after 1764763207 s"),
        entry(8, Kind.ENGINE, "starting again in 2000 ms"),
        entry(9, Kind.LOG, "sandbox refused system call 435"),
        entry(10, Kind.FALLBACK, "gave up: two exits soon after starting"),
    )

    private fun collect(text: String) = runBlocking {
        FluidReportSections.add(KEY, title = "Soloist log", titleItalian = "Registro di Soloist") { text }
        FluidReportSections.collect(keys = listOf(KEY), language = FluidLanguage.English).single()
    }

    @Test
    fun `the engine filter keeps what makes the log useful`() {
        val report = SoloistShareableLog.report(
            SoloistChoice(wanted = true), made = true, buildSha = sha, entries = realistic, account = "marta_99",
            names = listOf("Galaxy di Marta"),
        )
        val result = collect(report)
        assertEquals(FluidReportSectionStatus.Collected, result.status)
        val text = result.text
        // Nothing hidden as a phone number or a key: the times, the codes and the sizes are all there.
        assertFalse(text, text.contains("«["))
        assertTrue(text, text.startsWith("Soloist: on; build: 0123456789ab; events: 11\n"))
        assertTrue(text, text.contains("2025-12-03 12:00:00 download installed build 0123456789ab… (13_456_789 bytes)"))
        assertTrue(text, text.contains("refused by Fluidify"))
        assertTrue(text, text.contains("socket connected on 51234"))
        assertTrue(text, text.contains("process exited 137 after 1_764_763_207 s"))
        assertTrue(text, text.contains("audio stream format float, 44100 Hz, 2 ch"))
        assertTrue(text, text.contains("log sandbox refused system call 435"))
        assertTrue(text, text.contains("fallback gave up"))
        // What the filter cannot recognise is gone before it: the account and the phone's own name.
        assertFalse(text, text.contains("marta", ignoreCase = true))
        assertTrue(text, text.contains("logged in as [account]"))
        assertTrue(text, text.contains("pairing as [device name] · Soloist (Fluidify)"))
        assertFalse(text, text.contains(sha))
    }

    @Test
    fun `a full log is not cut by the engine`() {
        // The record keeps 400 lines of up to 600 characters (SoloistDiagnostics): ten times a section.
        val full = (1..400).map { entry(it, Kind.LOG, "line $it " + "word ".repeat(118)) }
        val report = SoloistShareableLog.report(
            SoloistChoice(wanted = true), made = true, buildSha = sha, entries = full, account = null,
        )
        val result = collect(report)
        assertEquals(FluidReportSectionStatus.Collected, result.status)
        assertTrue(result.text.length <= FluidReportSections.MaxSectionChars)
        // The newest lines are the ones kept.
        assertTrue(result.text.lines().last().contains("line 400 "))
    }

    @Test
    fun `a Soloist never made in this process gives a short note`() {
        val report = SoloistShareableLog.report(
            SoloistChoice(), made = false, buildSha = null, entries = emptyList(), account = null,
        )
        val result = collect(report)
        assertEquals(FluidReportSectionStatus.Collected, result.status)
        assertTrue(result.text.startsWith("Soloist: off; build: none; events: 0"))
    }

    private companion object {
        const val KEY = "soloist"
    }
}
