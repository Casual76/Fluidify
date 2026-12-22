// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.player

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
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
import androidx.compose.ui.unit.dp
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
    /** How large the letters are, and the window when it is not all of the screen. */
    private var font by mutableStateOf(1f)
    private var window by mutableStateOf<androidx.compose.ui.unit.DpSize?>(null)
    private val opened = mutableListOf<String>()

    @Before fun byHand() { compose.mainClock.autoAdvance = false }

    private fun player() {
        compose.setContent {
            SquareTheme(darkTheme = true, amoled = false, systemBars = false) {
                val ground = rememberGlassBackdrop()
                val density = androidx.compose.ui.platform.LocalDensity.current
                CompositionLocalProvider(
                    androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density, font),
                    LocalGlassBackdrop provides ground, LocalFluidMotionPolicy provides FluidMotionPolicy(motion),
                    LocalAudioLightPreview provides remember { mutableStateOf<AudioLightFrame?>(null) },
                ) {
                    Box((window?.let { Modifier.requiredSize(it) } ?: Modifier.fillMaxSize()).background(Color(0xFF101010))) { if (there) PlayerScreen(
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

    /**
     * Two lines at twice the size, and on a tablet: the first stays, and only the second goes by, with all that was left out
     * of it. Nothing under it is empty meanwhile, and the capsule and the artists are where they were.
     */
    private fun onlyTheSecondLine(name: String) {
        player()
        pass(400)
        val words = line(title)
        val half = words.height / 2f
        val (first, second) = words.copy(bottom = words.top + half - 3f) to words.copy(top = words.top + half + 3f)
        val names = line(artists.joinToString(", "))
        val before = shot("$name-fermo")
        val (stillFirst, stillSecond) = before.letters(first) to before.letters(second)
        assertTrue("$name: two lines", stillFirst.size > 60 && stillSecond.size > 60)
        pass(1_800)
        var moved = 0
        for (quarter in 1..200) {
            pass(250)
            val now = shot("$name-scorre")
            assertFalse("$name: the first line, at $quarter", now.letters(first) isNot stillFirst)
            // Between the end of it and its beginning there is a gap, which is less than half the room.
            assertTrue("$name: nothing in the second line, at $quarter", now.letters(second).size > stillSecond.size / 6)
            assertEquals("$name: the title, at $quarter", words, line(title))
            assertEquals("$name: the artists, at $quarter", names, line(artists.joinToString(", ")))
            if (now.letters(second) isNot stillSecond) moved++ else if (moved > 0) break
        }
        assertTrue("$name: it goes by: $moved", moved in 12..180)
        assertEquals("$name: and never again", emptyList<Int>(), moves(words, 6_000))
    }

    @Test fun onTwoLinesOnlyTheSecondGoesBy() {
        font = 2f
        onlyTheSecondLine("lettere-grandi")
    }

    @Config(qualifiers = "w1280dp-h800dp-mdpi")
    @Test fun onTwoLinesOfATabletOnlyTheSecondGoesBy() {
        title = List(3) { LONG }.joinToString(", ")
        onlyTheSecondLine("tablet")
    }

    /** What two lines hold is read where it is, and does not move at all. */
    private fun twoLinesHoldIt() {
        player()
        pass(400)
        val laid = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        compose.onNodeWithText(title, useUnmergedTree = true).fetchSemanticsNode()
            .config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action!!.invoke(laid)
        assertEquals("lines", 2, laid.single().lineCount)
        assertFalse("and all of it is there", laid.single().hasVisualOverflow)
        assertEquals(emptyList<Int>(), moves(line(title), 8_000))
    }

    @Test fun aTitleThatTwoLinesHoldStandsStill() {
        font = 2f
        title = "Notturno sul lago di sera"
        twoLinesHoldIt()
    }

    @Config(qualifiers = "w1280dp-h800dp-mdpi")
    @Test fun aTitleThatTwoLinesOfATabletHoldStandsStill() {
        title = "$LONG, tutta la notte"
        twoLinesHoldIt()
    }

    /**
     * How far the letters of [place] have gone from where they were, and how much of what is there now is them: any two lines
     * of writing have half of it in common.
     */
    private fun gone(from: Set<Pair<Int, Int>>, to: Set<Pair<Int, Int>>, place: Rect, way: IntRange): Pair<Int, Float> = way.map { by ->
        val there = to.filter { (x, _) -> x - by >= place.left.toInt() && x - by < place.right.toInt() }
        val found = there.count { (x, y) -> x - by to y in from }
        by to found / maxOf(from.size, there.size, 1).toFloat()
    }.maxBy { it.second }

    /**
     * From its own beginning, whatever the language of the app: an Arabic title in an Italian one was turned to its end in one
     * go, and went by from there backwards (T-1).
     */
    @Config(qualifiers = "w360dp-h780dp-xhdpi")
    @Test fun aTitleGoesByTheWayItIsRead() {
        player()
        for ((name, words, way) in listOf(Triple("italiano", LONG, -1),
            Triple("ebraico", "\u05dc\u05d9\u05dc\u05d4 \u05e2\u05dc \u05d4\u05d0\u05d2\u05dd \u05d1\u05e2\u05e8\u05d1 \u05e9\u05dc \u05d7\u05d5\u05d3\u05e9 \u05e0\u05d5\u05d1\u05de\u05d1\u05e8 \u05d4\u05e8\u05d7\u05d5\u05e7", 1),
            Triple("arabo", "\u0644\u064a\u0644\u0629 \u0639\u0644\u0649 \u0627\u0644\u0628\u062d\u064a\u0631\u0629 \u0641\u064a \u0645\u0633\u0627\u0621 \u0645\u0646 \u0634\u0647\u0631 \u0646\u0648\u0641\u0645\u0628\u0631 \u0627\u0644\u0628\u0639\u064a\u062f", 1))) {
            compose.runOnIdle { title = words; song = "spotify:track:$name" }
            pass(1_500)
            val at = line(words)
            // Its beginning, clear of the dots and of the soft ends.
            val begins = if (way < 0) at.copy(left = at.left + 60f, right = at.center.x + 30f) else at.copy(left = at.center.x - 30f, right = at.right - 90f)
            val still = shot("$name-fermo").letters(begins)
            pass(1_100)
            val soon = gone(still, shot("$name-parte").letters(at), begins, if (way < 0) -60..0 else 0..60)
            assertTrue("$name: it sets out from what was read there: $soon", soon.second > 0.75f)
            pass(400)
            val later = gone(still, shot("$name-va").letters(at), begins, if (way < 0) -100..0 else 0..100)
            assertTrue("$name: and goes on that way: $soon, $later", later.second > 0.75f && (later.first - soon.first) * way > 10)
        }
    }

    /** Turned on its side when it has gone by, and back: it stays. Turned half way: once more from the start, and no more. */
    @Config(qualifiers = "w800dp-h800dp-mdpi")
    @Test fun aPhoneTurnedRoundDoesNotMakeItGoByAgain() {
        val upright = androidx.compose.ui.unit.DpSize(360.dp, 780.dp)
        val onItsSide = androidx.compose.ui.unit.DpSize(780.dp, 340.dp)
        title = "$LONG che non finisce mai e poi mai"
        window = upright
        player()
        val passed = moves(line(title), 26_000)
        assertTrue("it goes by, and is over: $passed", passed.size > 12 && passed.last() < 100)
        for ((name, to) in listOf("girato" to onItsSide, "di nuovo in piedi" to upright)) {
            compose.runOnIdle { window = to }
            pass(1_000)
            assertEquals(name, emptyList<Int>(), moves(line(title), 6_000))
        }
        compose.runOnIdle { song = "spotify:track:half" }
        pass(6_000)
        compose.runOnIdle { window = onItsSide }
        pass(1_000)
        val again = moves(line(title), 26_000)
        assertTrue("turned half way: $again", again.size > 12 && again.last() < 100)
        compose.runOnIdle { window = upright }
        pass(1_000)
        assertEquals("and no more", emptyList<Int>(), moves(line(title), 6_000))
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
