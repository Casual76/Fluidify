// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.player

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.core.graphics.ColorUtils
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.lelonio.square.R
import dev.lelonio.square.captureForPixels
import dev.lelonio.square.data.CatalogArtist
import dev.lelonio.square.playback.AudioLightFrame
import dev.lelonio.square.ui.MainViewModel
import dev.lelonio.square.ui.theme.SquareTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * A title with more words than room goes by once, and its artists after it (Alessio, 22/12; LETTORE-21-12.md). In the
 * whole player, with no cover: nothing else on that page moves, and what is seen moving is the line.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "w360dp-h780dp-mdpi")
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class Lettore2112TitleTest {
    @get:Rule val compose = createComposeRule()
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private var title by mutableStateOf(LONG)
    private var artists by mutableStateOf(listOf("Aurora Viola"))
    private var song by mutableStateOf("spotify:track:one")
    private var playing by mutableStateOf(true)
    private var there by mutableStateOf(true)
    private var open by mutableStateOf(true)
    private var uncovered by mutableStateOf(true)
    private var motion by mutableStateOf(1f)
    private val opened = mutableListOf<String>()

    @Before fun byHand() { compose.mainClock.autoAdvance = false }

    private fun player() {
        compose.setContent {
            SquareTheme(darkTheme = true, amoled = false, systemBars = false) {
                val ground = rememberGlassBackdrop()
                CompositionLocalProvider(
                    LocalGlassBackdrop provides ground, LocalFluidMotionPolicy provides FluidMotionPolicy(motion),
                    LocalAudioLightPreview provides remember { mutableStateOf<AudioLightFrame?>(null) },
                ) {
                    Box(Modifier.fillMaxSize().background(Color(0xFF101010))) { if (there) PlayerScreen(
                        state = PlaybackState(hasItem = true, mediaId = song, title = title, artist = artists.joinToString(", "),
                            artists = artists.map { CatalogArtist(it, "spotify:artist:$it") }, isPlaying = playing, wantsPlay = playing,
                            durationMs = 214_000, hasNext = true, hasPrevious = true),
                        positionMs = remember { mutableLongStateOf(82_000) }, onCollapse = {}, onTogglePlay = {},
                        onNext = {}, onPrevious = {}, onSeek = {}, onToggleShuffle = {}, onCycleRepeat = {},
                        queue = emptyList(), lyrics = null, lyricsLoading = false, credits = null, creditsLoading = false,
                        onWantCredits = {}, onWantArtist = { _, _ -> }, onPlayQueueItem = {}, onRemoveQueueItem = {},
                        onMoveQueueItem = { _, _ -> }, canvas = null, devices = MainViewModel.DevicesState(),
                        onOpenDevices = {}, onCloseDevices = {}, onMorphDrag = {}, onMorphRelease = {}, playerOpen = { open },
                        ground = ground, artist = null, artistLoading = false, onRefreshDevices = {}, onSelectDevice = {},
                        onSetDeviceVolume = { _, _ -> }, onAddToPlaylist = {}, onLike = {}, inLikedSongs = true, onRadio = {},
                        addToPlaylist = MainViewModel.AddToPlaylistState(), onPickPlaylist = {}, backEnabled = uncovered,
                        onOpenUri = { uri, _ -> opened += uri },
                    ) }
                }
            }
        }
        pass(50)
    }

    /** By whole frames of the test's clock, which are sixteen: three at a time. */
    private fun pass(ms: Long) = repeat((ms / 48).toInt().coerceAtLeast(1)) {
        compose.mainClock.advanceTimeBy(48)
        compose.waitForIdle()
    }

    private fun line(text: String): Rect = compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    private fun shot(name: String = "titolo"): Bitmap {
        val path = "build/lettore-titolo/$name.png"
        compose.onRoot().captureForPixels(path)
        return BitmapFactory.decodeFile(path)
    }

    /** Where there are letters in this part of the picture. */
    private fun Bitmap.letters(at: Rect): Set<Pair<Int, Int>> = buildSet {
        for (y in at.top.toInt() until at.bottom.toInt()) for (x in at.left.toInt() until at.right.toInt().coerceAtMost(width))
            if (ColorUtils.calculateLuminance(getPixel(x, y)) > 0.25) add(x to y)
    }

    private fun letters(of: Rect) = shot().letters(of)

    /** Not the same letters. The page behind them moves by a shade, and may carry a dot or two over the line. */
    private infix fun Set<Pair<Int, Int>>.isNot(other: Set<Pair<Int, Int>>) = (this - other).size + (other - this).size > 12

    /** Every quarter of a second for [ms]: at which of them [of] was not as it is now. */
    private fun moves(of: Rect, ms: Long): List<Int> {
        val now = letters(of)
        return (1..(ms / 250).toInt()).filter { pass(250); letters(of) isNot now }
    }

    private fun goesByOnce(name: String, within: Int = 22) {
        player()
        val words = line(title)
        val still = letters(words)
        assertTrue("there is something to read", still.size > 100)
        assertEquals("$name: the first two seconds", emptyList<Int>(), moves(words, 1_750))
        val moved = moves(words, within * 1_000L + 4_000)
        assertTrue("$name: it goes by", moved.size > 12)
        assertEquals("$name: without a stop", moved.indices.map { moved.first() + it }, moved)
        assertTrue("$name: and it is over: $moved", moved.last() * 250 < within * 1_000)
        assertFalse("$name: back where it was", letters(words) isNot still)
        assertEquals("$name: and never again", emptyList<Int>(), moves(words, 12_000))
    }

    @Test fun aTitleThatDoesNotFitGoesByOnce() = goesByOnce("in piedi")

    @Config(qualifiers = "w780dp-h340dp-mdpi")
    @Test fun aTitleThatDoesNotFitGoesByOnceOnItsSide() = goesByOnce("girato")

    @Config(qualifiers = "w1280dp-h800dp-mdpi")
    @Test fun aTitleThatDoesNotFitGoesByOnceOnATablet() {
        title = LONG.repeat(3)
        goesByOnce("tablet", within = 60)
    }

    /** One that fits is left alone; and one letter of a font larger than this one is no title that goes by. */
    @Test fun aTitleThatFitsStandsStill() {
        title = "Marea"
        player()
        assertEquals(emptyList<Int>(), moves(line(title), 8_000))
    }

    @Test fun itStandsStillWhereNobodyIsListeningOrLooking() {
        playing = false
        player()
        val words = line(title)
        val still = letters(words)
        assertEquals("in pausa", emptyList<Int>(), moves(words, 6_000))
        for ((name, change) in listOf<Pair<String, (Boolean) -> Unit>>("in pausa a metà" to { playing = it },
            "sotto un'altra finestra" to { uncovered = it }, "mentre si chiude" to { open = it },
            "senza animazioni" to { motion = if (it) 1f else 0f })) {
            compose.runOnIdle { playing = true; song = "spotify:track:$name" }
            pass(4_000)
            assertTrue("$name: on its way", letters(words) isNot still)
            compose.runOnIdle { change(false) }
            pass(600)
            assertFalse("$name: still, with its dots", letters(words) isNot still)
            assertEquals("$name: and it stays", emptyList<Int>(), moves(words, 5_000))
            compose.runOnIdle { change(true) }
            pass(4_000)
            assertTrue("$name: it had not gone by, and does now", letters(words) isNot still)
        }
    }

    @Test fun itGoesByAgainForAnotherSongOrAnotherTimeInThePlayer() {
        player()
        val words = line(title)
        val still = letters(words)
        pass(25_000)
        assertFalse("over", letters(words) isNot still)
        // A panel puts nothing in the title's place, and is no other song.
        compose.onNodeWithContentDescription(context.getString(R.string.queue)).performClick()
        pass(1_500)
        val under = line(title)
        val beside = letters(under)
        pass(6_000)
        assertFalse("with the queue open", letters(under) isNot beside)
        compose.onNodeWithContentDescription(context.getString(R.string.queue)).performClick()
        pass(1_500)
        compose.runOnIdle { song = "spotify:track:two"; title = LONG.replace("Notturno", "Ritorno") }
        pass(1_000)
        val next = letters(line(title))
        pass(4_000)
        assertTrue("another song", letters(line(title)) isNot next)
        pass(25_000)
        compose.runOnIdle { there = false }
        pass(200)
        compose.runOnIdle { there = true }
        pass(500)
        val again = letters(line(title))
        pass(4_000)
        assertTrue("the player opened again", letters(line(title)) isNot again)
    }

    /** The artists after it, and never the two together. */
    @Test fun theArtistsWaitForTheTitle() {
        artists = listOf("Aurora Viola", "Orchestra del Lago", "Ferro Battuto")
        player()
        val words = line(title)
        val names = line(artists.joinToString(", "))
        val (stillWords, stillNames) = shot().let { it.letters(words) to it.letters(names) }
        val seen = (1..160).map { pass(250); shot().let { (it.letters(words) isNot stillWords) to (it.letters(names) isNot stillNames) } }
        assertTrue("the title", seen.count { it.first } > 12)
        assertTrue("the artists", seen.count { it.second } > 12)
        assertFalse("together", seen.any { it.first && it.second })
        assertTrue("the title first", seen.indexOfFirst { it.first } in 0 until seen.indexOfFirst { it.second })
        assertFalse("both back", shot().let { it.letters(words) isNot stillWords || it.letters(names) isNot stillNames })
    }

    /** On its way a name is where it is seen, and a finger on it opens that artist and no other. */
    @Test fun aNameOnItsWayIsPressedWhereItIs() {
        title = "Marea"
        artists = listOf("Aurora Viola", "Orchestra del Lago", "Ferro Battuto")
        player()
        val names = line(artists.joinToString(", "))
        // Two seconds, and four more at thirty-two points a second: the first name is all out, the second is there.
        pass(2_000 + 250 + 4_000)
        compose.onRoot().performTouchInput { down(Offset(names.left + 12f, names.center.y)); up() }
        pass(400)
        assertEquals(listOf("spotify:artist:Orchestra del Lago"), opened)
    }

    /** Soft where it comes in and where it goes out, and nothing of it past its own end, where the buttons are. */
    @Test fun itsEndsAreSoftAndTheButtonsAreClear() {
        player()
        val words = line(title)
        val buttons = Rect(words.right, words.top - 12f, 340f, words.bottom + 24f)
        // Once the player has come to rest: the glass of the buttons does in its first moments.
        pass(1_500)
        val before = shot("ferma").let { picture -> pixels(picture, buttons) }
        fun brightest(picture: Bitmap, from: Float, to: Float) = (from.toInt() until to.toInt()).maxOf { x ->
            (words.top.toInt() until words.bottom.toInt()).maxOf { y -> ColorUtils.calculateLuminance(picture.getPixel(x, y)) } }
        val heart = mutableListOf<Double>()
        val ends = mutableListOf<Double>()
        pass(1_500)
        repeat(24) {
            pass(150)
            val picture = shot("scorre")
            // The page behind their glass moves by a shade or two; a letter would be a hundred.
            assertTrue("over the buttons", pixels(picture, buttons).zip(before).all { (one, other) -> apart(one, other) <= 8 })
            ends += maxOf(brightest(picture, words.left, words.left + 2f), brightest(picture, words.right - 2f, words.right))
            heart += brightest(picture, words.left + 30f, words.right - 30f)
        }
        assertTrue("letters in the middle: $heart", heart.min() > 0.7)
        assertTrue("and hardly any at the ends: $ends", ends.max() < 0.12)
    }

    private fun apart(one: Int, other: Int) = listOf(16, 8, 0).maxOf { kotlin.math.abs((one shr it and 255) - (other shr it and 255)) }
    private fun pixels(picture: Bitmap, of: Rect) = (of.top.toInt() until of.bottom.toInt()).flatMap { y ->
        (of.left.toInt() until of.right.toInt()).map { x -> picture.getPixel(x, y) } }

    /** TalkBack has it once, all of it; and nothing is composed while it goes. */
    @Test fun itIsSaidOnceAndMovesInTheDrawing() {
        player()
        val words = line(title)
        pass(3_000)
        val said = compose.onAllNodes(hasText(LONG), useUnmergedTree = true).fetchSemanticsNodes()
        assertEquals(1, said.size)
        assertEquals(LONG, said.single().config.getOrNull(SemanticsProperties.Text)!!.single().text)
        val here = letters(words)
        // What is left over from the wait and the picture.
        repeat(6) { compose.mainClock.advanceTimeByFrame(); compose.waitForIdle() }
        val recomposers = Recomposer.runningRecomposers.value
        val before = recomposers.sumOf { it.changeCount }
        repeat(60) { compose.mainClock.advanceTimeByFrame(); compose.waitForIdle() }
        assertTrue("it moved", letters(words) isNot here)
        assertEquals("compositions in sixty frames", before, recomposers.sumOf { it.changeCount })
    }

    private companion object {
        const val LONG = "Notturno sul lago in una sera di novembre"
    }
}
