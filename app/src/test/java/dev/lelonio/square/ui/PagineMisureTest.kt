// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import dev.lelonio.square.ui.home.ReleaseQuietInk
import dev.lelonio.square.ui.home.releaseVeil
import dev.lelonio.square.ui.library.compactCount
import dev.lelonio.square.ui.library.heroFade
import dev.lelonio.square.ui.library.heroFadeRise
import dev.lelonio.square.ui.library.pageColorFor
import dev.lelonio.square.ui.theme.DarkInk
import dev.lelonio.square.ui.theme.LightInk
import dev.lelonio.square.ui.theme.PictureTone
import dev.lelonio.square.ui.theme.coverAccents
import dev.lelonio.square.ui.theme.schemeBackground
import java.util.Locale
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The numbers under the pages: how dark, how far up, how much, and where to (reviews G1 and G1G2-bis of 21/12). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class PagineMisureTest {
    private fun of(color: Color) = PictureTone(color, color)

    /** G1-14: over a white cover the artist was at 2.4:1; over any other the picture is as light as it was. */
    @Test fun aReleaseIsReadOverAnyCoverAndDarkenedOnlyOverALightOne() {
        for (cover in listOf(Color.Black, Color(0xFF7A1F2B), Color(0xFF1B5E20), Color(0xFF303F9F))) assertEquals(0.42f, releaseVeil(of(cover)), 0f)
        assertEquals("before the cover has been read", 0.42f, releaseVeil(null), 0f)
        for (cover in listOf(Color.White, Color(0xFFF5E663), Color(0xFFB2DFDB), Color(0xFFFF9800))) {
            val ground = Color.Black.copy(alpha = releaseVeil(of(cover))).compositeOver(cover)
            val contrast = Oklch.contrast(DarkInk.copy(alpha = ReleaseQuietInk).compositeOver(ground), ground)
            assertTrue("$cover: $contrast", contrast >= 4.5f)
        }
        assertTrue("and no darker than it has to be", releaseVeil(of(Color.White)) < 0.62f)
    }

    /** B-01: the fade goes up for the covers and the headers that ask for it, and stays put for the rest. */
    @Test fun theCoverFadesHigherOnlyUnderWordsThatCannotBeReadOnIt() {
        val paper = Color(0xFFE9E4F0)
        val night = Color(0xFF14121A)
        val oneLine = 0.72f to 0.80f
        assertEquals("a header of one line", 0f, heroFadeRise(0.84f to 0.90f, LightInk, paper, of(Color.Black)), 0f)
        assertEquals("black letters on a white sleeve", 0f, heroFadeRise(0.40f to 0.60f, LightInk, paper, of(Color.White)), 0f)
        assertEquals("white ones on a black", 0f, heroFadeRise(0.40f to 0.60f, DarkInk, night, of(Color.Black)), 0f)
        assertEquals("nothing measured yet", 0f, heroFadeRise(oneLine, LightInk, paper, null), 0f)
        assertEquals(0f, heroFadeRise(null, LightInk, paper, of(Color.Black)), 0f)
        for ((ink, page, sleeve) in listOf(Triple(LightInk, paper, Color.Black), Triple(DarkInk, night, Color.White))) {
            for (words in listOf(0.55f to 0.75f, 0.35f to 0.60f)) {
                val rise = heroFadeRise(words, ink, page, of(sleeve))
                assertTrue("$words over $sleeve", rise > 0f)
                val ground = over(sleeve, page, rise, words.first)
                assertTrue("title", Oklch.contrast(ink, ground) >= 4.5f)
                val quiet = over(sleeve, page, rise, words.second)
                assertTrue("quiet line", Oklch.contrast(ink.copy(alpha = 0.72f).compositeOver(quiet), quiet) >= 4.5f)
            }
        }
    }

    /** What is behind a letter [at] of the way down the cover. */
    private fun over(sleeve: Color, page: Color, rise: Float, at: Float): Color {
        val stops = heroFade(Color.Transparent, page, rise)
        val next = stops.indexOfFirst { it.first >= at }
        val (from, a) = stops[next - 1]
        val (to, b) = stops[next]
        val weight = androidx.compose.ui.util.lerp(a.alpha, b.alpha, (at - from) / (to - from))
        return page.copy(alpha = weight).compositeOver(sleeve)
    }

    /** G1-38: the sign of a song that is on the phone, 14 dp, on the page of the record it belongs to. */
    @Test fun theDownloadedSignIsSeenOnThePageOfItsOwnRecord() {
        for (cover in listOf(Color(0xFF2E7D32), Color(0xFFFF9800), Color(0xFF9E9E9E), Color(0xFFFFEB3B), Color.White, Color.Black)) {
            for ((dark, amoled) in listOf(false to false, true to false, true to true)) {
                val page = pageColorFor(cover, schemeBackground(dark, amoled))
                val pane = if (dark) Color(0xFF1E1C22).copy(alpha = 0.5f) else Color.White.copy(alpha = 0.6f)
                val sign = coverAccents(cover, of(cover), dark, amoled, listOf(pane), 0.4f, page).shape
                val contrast = Oklch.contrast(sign, page)
                assertTrue("$cover dark=$dark amoled=$amoled: $contrast", contrast >= 3f)
            }
        }
    }

    /** G1-40. */
    @Test fun aLongNumberIsWrittenAsTheLanguageWritesIt() {
        fun said(count: Int, language: String) = compactCount(count, Locale.forLanguageTag(language)).replace('\u00A0', ' ').replace('\u202F', ' ')
        assertEquals("69 Mln", said(69_000_000, "it"))
        assertEquals("1,2 Mln", said(1_240_000, "it"))
        assertEquals("69M", said(69_000_000, "en"))
        assertEquals("912", said(912, "it"))
        for (language in listOf("de", "es", "fr", "hi", "pt", "tr")) assertTrue(language, said(69_000_000, language).length <= 12)
    }

    /** G1-23: the page's drift jumped to the end of its way at every Play and back to its middle at every Pause. */
    @Test fun thePageDriftsWithoutAJump() {
        for (period in listOf(61_000L, 37_000L, 53_000L)) {
            assertEquals("from the middle, where a page that has never drifted is", 0f, driftPhase(0, period), 0f)
            val way = (0..period * 4 step 125).map { driftPhase(it, period) }
            assertTrue(way.all { it in -1f..1f })
            assertTrue("a step", way.zipWithNext { a, b -> abs(a - b) }.max() <= 2f * 125 / period + 0.0001f)
            assertEquals("one end", 1f, way.max(), 0.01f)
            assertEquals("the other", -1f, way.min(), 0.01f)
        }
    }
}
