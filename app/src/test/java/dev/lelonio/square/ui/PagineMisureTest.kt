// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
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
import androidx.compose.ui.unit.IntSize
import dev.lelonio.square.ui.components.CoverWords
import dev.lelonio.square.ui.components.SoftCover

/** The numbers under the pages: how dark, how far up, how much, and where to (reviews G1 and G1G2-bis of 21/12). */
@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = android.app.Application::class)
class PagineMisureTest {
    private fun of(color: Color) = PictureTone(color, color)

    /**
     * G1-14, as Alessio chose it on 23/12: the ink follows the cover, and the cover stays what it is. Every colour there
     * is, in steps of a sixteenth.
     */
    @Test fun aReleaseIsReadOnEveryColourOfACover() {
        var filmed = 0
        for (red in 0..15) for (green in 0..15) for (blue in 0..15) {
            val cover = Color(red / 15f, green / 15f, blue / 15f)
            val words = CoverWords.over(of(cover))
            val contrast = Oklch.contrast(words.ink, words.film.compositeOver(cover))
            assertTrue("$cover: $contrast", contrast >= 4.5f)
            assertTrue("$cover under ${words.film}", words.film.alpha <= 0.15f)
            if (words.film.alpha > 0f) filmed++
        }
        assertTrue("$filmed of 4096 have a film", filmed < 4096 / 5)
        for (light in listOf(Color.White, Color(0xFFF5D547), Color(0xFFB2DFDB))) assertEquals(CoverWords(LightInk, Color.White.copy(alpha = 0f)), CoverWords.over(of(light)))
        for (dark in listOf(Color.Black, Color(0xFF1D3FA8), Color(0xFF7A1F2B))) assertEquals(CoverWords(DarkInk, Color.Black.copy(alpha = 0f)), CoverWords.over(of(dark)))
    }

    /** From black to white the ink turns over once, and never back. */
    @Test fun theInkOfAReleaseTurnsOverOnce() {
        val inks = (0..255).map { CoverWords.over(of(Color(it, it, it))).ink }
        assertEquals(DarkInk, inks.first())
        assertEquals(LightInk, inks.last())
        assertEquals(1, inks.zipWithNext().count { (a, b) -> a != b })
    }

    /** What is under the words, and not the cover: on a wide card that is another part of the same one. */
    @Test fun theInkIsChosenOnThePartOfTheCoverUnderTheWords() {
        fun cover(row: (Float) -> Color) = SoftCover(androidx.compose.ui.graphics.ImageBitmap(128, 128),
            List(128) { y -> of(row(y / 128f)) }, Color.Gray)
        val phone = IntSize(372, 330)
        val sunset = cover { if (it < 0.6f) Color.White else Color.Black }
        assertEquals(DarkInk, sunset.wordsAt(phone, 248f, 310f).ink)
        assertEquals("further up", LightInk, sunset.wordsAt(phone, 40f, 100f).ink)
        val band = cover { if (it in 0.58f..0.70f) Color.White else Color.Black }
        assertEquals(DarkInk, band.wordsAt(phone, 248f, 310f).ink)
        assertEquals("on a tablet", LightInk, band.wordsAt(IntSize(800, 330), 248f, 310f).ink)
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
        val stops = heroFade(page, rise)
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

    /** Black and white side by side under one name: no ink is read on both, and no film under a fifth would do (P5). */
    @Test fun aCoverOfTwoSidesGoesTowardsItsOwnMiddle() {
        for ((a, b) in listOf(Color.Black to Color.White, Color(0xFF0A1240) to Color(0xFFFFE600), Color.Black to Color(0xFF00E5FF))) {
            val mean = Color((a.red + b.red) / 2, (a.green + b.green) / 2, (a.blue + b.blue) / 2)
            val words = CoverWords.over(PictureTone(a, b), mean)
            for (side in listOf(a, b)) assertTrue("$a and $b", Oklch.contrast(words.ink, words.ground(side)) >= 4.5f)
            assertTrue("${words.film}", words.film.alpha <= 0.15f)
            assertEquals("its own colour", mean.copy(alpha = 1f), words.calm.copy(alpha = 1f))
        }
        val plain = CoverWords.over(PictureTone(Color(0xFF101A50), Color(0xFF1D3FA8)), Color(0xFF16307C))
        assertEquals("nothing where the ink is read as it is", CoverWords(DarkInk, Color.Black.copy(alpha = 0f)), plain)
    }

    /** D2: the words of a card start 20 dp in, which is less than a tenth of it: that much of the cover was not looked at. */
    @Test fun aCoverIsMeasuredAsFarAsItsWordsGo() {
        val side = 128
        val cover = android.graphics.Bitmap.createBitmap(side, side, android.graphics.Bitmap.Config.ARGB_8888)
        for (y in 0 until side) for (x in 0 until side) cover.setPixel(x, y, if (x < side / 11) android.graphics.Color.WHITE else android.graphics.Color.BLACK)
        val words = dev.lelonio.square.ui.components.softCoverOf(cover).wordsAt(androidx.compose.ui.unit.IntSize(372, 372), 250f, 340f)
        for (patch in listOf(Color.White, Color.Black)) assertTrue("${words.ink} on $patch", Oklch.contrast(words.ink, words.ground(patch)) >= 4.5f)
    }

    /** G1-40; and on Android 8 as on the others, where every number had two figures and then noughts (A11). */
    @Config(sdk = [26, 27, 36])
    @Test fun aLongNumberIsWrittenAsTheLanguageWritesIt() {
        fun said(count: Int, language: String) = compactCount(count, Locale.forLanguageTag(language)).replace('\u00A0', ' ').replace('\u202F', ' ')
        assertEquals("69 Mln", said(69_000_000, "it"))
        assertEquals("1,2 Mln", said(1_240_000, "it"))
        assertEquals("69M", said(69_000_000, "en"))
        assertEquals("912", said(912, "it"))
        assertEquals("999", said(999, "it"))
        assertEquals("932.110", said(932_110, "it"))
        assertEquals("184.302", said(184_302, "it"))
        assertEquals("932K", said(932_110, "en"))
        assertEquals("1.2M", said(1_240_000, "en"))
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
