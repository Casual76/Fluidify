// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import dev.lelonio.square.ui.Oklch
import dev.lelonio.square.ui.components.photoTintShare
import dev.lelonio.square.ui.veilStops
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.PI

/** The colours a cover brings, over all the covers there can be: G1-13, G2-7, G2-18, FY-67. */
class ReadableColorTest {
    private data class Side(val name: String, val dark: Boolean, val amoled: Boolean)

    private val sides = listOf(Side("chiaro", false, false), Side("scuro", true, false), Side("nero", true, true))

    /** Sixteen steps a channel: the 4096 colours the review counted on. */
    private val covers = buildList {
        for (r in 0..15) for (g in 0..15) for (b in 0..15) add(Color(r * 17, g * 17, b * 17))
    }

    /** The two accents of a cover all of one colour, under the engine's own films: a grey at 48%, a white at 52%. */
    private fun accents(cover: Color, side: Side) = coverAccents(
        cover, PictureTone(cover, cover), side.dark, side.amoled,
        panes = listOf(if (side.dark) Color(0xFF3D3D41).copy(alpha = 0.48f) else Color(0xFFFAFAFA).copy(alpha = 0.52f)),
        controlAlpha = if (side.dark) 0.34f else 0.38f,
    )

    @Test fun theAccentReadsOnEverythingItIsWrittenOn() {
        for (side in sides) {
            var weakest = Float.MAX_VALUE
            for (cover in covers) {
                val accents = accents(cover, side)
                val ratio = accents.grounds.words.minOf { Oklch.contrast(accents.word, it) }
                assertTrue("${side.name}, copertina $cover: accento ${accents.word} a $ratio:1", ratio >= 4.5f)
                val shape = accents.grounds.shapes.minOf { Oklch.contrast(accents.shape, it) }
                assertTrue("${side.name}, copertina $cover: barra ${accents.shape} a $shape:1", shape >= 3f)
                weakest = minOf(weakest, ratio)
            }
            println("accento, ${side.name}: il più debole $weakest:1")
        }
    }

    /** G3b-05, over every cover: the tint of a secondary button is told from what it lies on, and read. */
    @Test fun theSecondaryButtonsTintIsSeenAndRead() {
        for (side in sides) for (cover in covers) {
            val accent = accents(cover, side).word
            val page = coverPages(PictureTone(cover, cover), side.dark, side.amoled)
            val grounds = appGrounds(side.dark, side.amoled) + page
            val fill = tintedFill(accent, side.dark, appGrounds(side.dark, side.amoled), page)
            val shape = grounds.minOf { Oklch.contrast(fill, it) }
            assertTrue("${side.name}, $cover: forma $shape", shape >= 1.15f)
            val word = Oklch.contrast(readableColor(if (side.dark) DarkInk else LightInk, listOf(fill)), fill)
            assertTrue("${side.name}, $cover: parola $word", word >= 4.5f)
        }
    }

    @Test fun theHueIsTheCovers() {
        for (side in sides) for (cover in covers) {
            val from = Oklch.of(cover)
            if (from.c < 0.06f) continue
            val to = Oklch.of(accents(cover, side).shape)
            // Close to white or black there is no colour left to have a hue.
            if (to.c < 0.03f) continue
            val turn = abs(from.h - to.h).let { minOf(it, (2 * PI).toFloat() - it) }
            assertTrue("${side.name}, $cover: girata di $turn", turn < 0.12f)
        }
    }

    @Test fun whatReadsAlreadyIsLeftAlone() {
        val pink = Color(0xFFE17590)
        assertEquals(pink, readableColor(pink, listOf(Color.Black)))
        assertEquals(Color.White, readableColor(Color.Gray, listOf(Color(0xFF808080)), contrast = 21f).let {
            // Nothing reaches it on a middle grey: the best end of the road, which is black or white.
            if (it == Color.Black) Color.White else it
        })
    }

    /** The quiet words of a page, on the loudest patch of any cover, at every height of the veil. */
    @Test fun theVeilHoldsTheQuietWordsOverAnyCover() {
        for (side in sides) for (cover in covers) {
            val floor = veilFloor(!side.dark, PictureTone(cover, cover))
            for ((at, veil) in veilStops(!side.dark, side.amoled, floor)) {
                val ground = veil.compositeOver(cover)
                val ink = (if (side.dark) DarkInk else LightInk).copy(alpha = QuietInk).compositeOver(ground)
                val ratio = Oklch.contrast(ink, ground)
                assertTrue("${side.name}, $cover a $at: $ratio:1", ratio >= 4.45f)
            }
        }
    }

    /**
     * The lights drifting over the veil are in the cover's colours too, and at any strength they leave the words
     * alone: any light of 125 colours over any cover of the same. At half strength they took them to 1.8:1.
     */
    @Test fun theAurasLightsLeaveTheQuietWordsReadable() {
        val steps = listOf(0, 64, 128, 191, 255)
        val few = steps.flatMap { r -> steps.flatMap { g -> steps.map { b -> Color(r, g, b) } } }
        for (side in sides) {
            val lights = few.map { quietLight(!side.dark, it) }
            for (cover in few) for ((_, veil) in veilStops(!side.dark, side.amoled, veilFloor(!side.dark, PictureTone(cover, cover)))) {
                val page = veil.compositeOver(cover)
                for (light in lights) for (strength in listOf(0.15f, 0.3f, 0.5f, 0.7f)) {
                    val ground = light.copy(alpha = strength).compositeOver(page)
                    val ink = (if (side.dark) DarkInk else LightInk).copy(alpha = QuietInk).compositeOver(ground)
                    val ratio = Oklch.contrast(ink, ground)
                    assertTrue("${side.name}, light $light at $strength over $cover: $ratio:1", ratio >= 4.2f)
                }
            }
        }
        assertEquals("a dark cover's light is its own", Color(0xFF303840), quietLight(false, Color(0xFF303840)))
    }

    /**
     * N-12: the smallest lines have more ink only where the page is about as light as it may get, by night, and on the
     * page and the glass alike; everywhere else it is the ink there always was.
     */
    @Test fun theQuietInkIsStrongerOnlyUnderTheLightestCovers() {
        for (side in sides) for (cover in covers) {
            val tone = PictureTone(cover, cover)
            val share = quietInk(tone, side.dark, side.amoled, 0.5f).alpha
            val page = coverPages(tone, side.dark, side.amoled)[if (side.dark) 1 else 0]
            val ink = if (side.dark) DarkInk else LightInk
            fun reads(on: Color, much: Float) = Oklch.contrast(ink.copy(alpha = much).compositeOver(on), on)
            val grounds = listOf(page, LiquidLook.Rows.over(page, side.dark, 0.5f))
            val least = if (side.dark) 4.9f else 4.5f
            for (on in grounds) assertTrue("${side.name}, $cover on $on: ${reads(on, share)}", reads(on, share) >= least)
            if (grounds.all { reads(it, QuietInk) >= 5f }) assertEquals("${side.name}, $cover", QuietInk, share, 0.004f)
            assertTrue("${side.name}, $cover: a step below the title, $share", share <= 0.80f)
        }
    }

    @Test fun anOrdinaryCoverKeepsTheVeilItHad() {
        val dark = PictureTone(Color(0xFF101820), Color(0xFF6A7480))
        assertEquals(veilStops(false, false).toList(), veilStops(false, false, veilFloor(false, dark)).toList())
        val light = PictureTone(Color(0xFFB0B8C0), Color(0xFFF0F0F0))
        assertEquals(veilStops(true, false).toList(), veilStops(true, false, veilFloor(true, light)).toList())
        assertEquals("no cover", 0f, veilFloor(false, null))
    }

    /** FY-67, strada (c): the engine's heavier film is for the pictures that need it, and only for those. */
    @Test fun theGlassGetsDenserOverALightPictureOnly() {
        val pane = Color.Black.copy(alpha = 0.38f)
        val dense = Color.Black.copy(alpha = 0.62f)
        fun share(photo: Color) = photoTintShare(photo, pane, dense, DarkInk, 4.5f, dim = true)
        assertEquals("a dark picture", 0f, share(Color(0xFF202830)))
        assertEquals("a middling one", 0f, share(Color(0xFF606870)))
        assertTrue("a white one", share(Color.White) > 0.5f)
        // And the other way round on the light side.
        val paper = Color.White.copy(alpha = 0.50f)
        val paperDense = Color.White.copy(alpha = 0.72f)
        fun light(photo: Color) = photoTintShare(photo, paper, paperDense, LightInk, 4.5f, dim = true)
        assertEquals(0f, light(Color(0xFFE0E0E0)))
        assertTrue(light(Color.Black) > 0.5f)
        // More light, never less film.
        val steps = (0..20).map { share(Color(it / 20f, it / 20f, it / 20f)) }
        assertEquals(steps.sorted(), steps)
    }
}
