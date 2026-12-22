// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.player

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.lelonio.square.R
import dev.lelonio.square.captureForPixels
import dev.lelonio.square.data.CanvasClip
import dev.lelonio.square.playback.AudioLightFrame
import dev.lelonio.square.testing.InventedCovers
import dev.lelonio.square.ui.AppBackdrop
import dev.lelonio.square.ui.MainViewModel
import dev.lelonio.square.ui.Oklch
import dev.lelonio.square.ui.theme.DarkInk
import dev.lelonio.square.ui.theme.LightInk
import dev.lelonio.square.ui.theme.LocalPageTone
import dev.lelonio.square.ui.theme.SquareTheme
import dev.lelonio.square.ui.theme.pictureToneOf
import dev.lelonio.square.ui.theme.rememberArtworkTone
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs

/**
 * What is drawn on and under a picture, read off the screen: the clip's veil, the page's, the aura, the glass.
 *
 * The rules those colours come from have proofs of their own. These are for the wires: each falls if the rule is
 * right and nobody asks it any more.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "w360dp-h780dp-mdpi")
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class Lettore2112CanvasTest {
    @get:Rule val compose = createComposeRule()
    private val context: Application get() = ApplicationProvider.getApplicationContext()

    @Before fun pictures() {
        coil.Coil.setImageLoader(
            coil.ImageLoader.Builder(context).dispatcher(kotlinx.coroutines.Dispatchers.Unconfined).build())
    }

    private fun file(name: String, picture: Bitmap): String {
        val file = File(context.cacheDir, "$name.png")
        file.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return file.toURI().toString()
    }

    private fun shot(name: String): Bitmap {
        val path = "build/lettore-canvas/$name.png"
        compose.onRoot().captureForPixels(path)
        return BitmapFactory.decodeFile(path)
    }

    private fun Bitmap.at(x: Int, y: Int) = Color(getPixel(x, y))
    private fun level(color: Color) = (color.red + color.green + color.blue) / 3f

    /** The clock by hand; and a moment of the real one too, for the pictures read on another thread. */
    private fun pass(ms: Long, really: Long = 0) {
        repeat((ms / 50).toInt().coerceAtLeast(1)) {
            compose.mainClock.advanceTimeBy(50)
            if (really > 0) Thread.sleep(really / (ms / 50).coerceAtLeast(1))
            compose.waitForIdle()
        }
    }

    private var clip by mutableStateOf<CanvasClip?>(null)
    private var playing by mutableStateOf(true)

    private fun player(page: Color) = compose.setContent {
        val ground = rememberGlassBackdrop()
        SquareTheme(darkTheme = true, amoled = false, systemBars = false) {
            CompositionLocalProvider(
                LocalGlassBackdrop provides ground,
                LocalAudioLightPreview provides remember { mutableStateOf<AudioLightFrame?>(null) },
            ) {
                Box(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxSize().glassBackdropSource(ground).background(page))
                    PlayerScreen(
                        state = PlaybackState(hasItem = true, mediaId = "spotify:track:one", title = "Notturno sul lago",
                            artist = "Aurora Viola", isPlaying = playing, wantsPlay = playing, durationMs = 214_000,
                            hasNext = true, hasPrevious = true),
                        positionMs = remember { mutableLongStateOf(82_000) }, onCollapse = {}, onTogglePlay = {},
                        onNext = {}, onPrevious = {}, onSeek = {}, onToggleShuffle = {}, onCycleRepeat = {},
                        queue = emptyList(), lyrics = null, lyricsLoading = false, credits = null,
                        creditsLoading = false, onWantCredits = {}, onWantArtist = { _, _ -> }, onPlayQueueItem = {},
                        onRemoveQueueItem = {}, onMoveQueueItem = { _, _ -> }, canvas = clip,
                        devices = MainViewModel.DevicesState(), onOpenDevices = {}, onCloseDevices = {},
                        onMorphDrag = {}, onMorphRelease = {}, playerOpen = { true }, ground = ground,
                        artist = null, artistLoading = false, onRefreshDevices = {}, onSelectDevice = {},
                        onSetDeviceVolume = { _, _ -> }, onAddToPlaylist = {},
                        addToPlaylist = MainViewModel.AddToPlaylistState(), onPickPlaylist = {},
                    )
                }
            }
        }
    }

    /** A-4: at the end of a clip the foot of the screen never gets lighter than it was, nor jumps. */
    private fun aClipTakesItsVeilWithIt(name: String) {
        compose.mainClock.autoAdvance = false
        clip = CanvasClip(file("canvas-bianco", InventedCovers.all.getValue("bianca").invoke()), false)
        player(page = Color(0xFF202024))
        pass(2_500, really = 600)
        val before = shot("$name-prima").at(6, 760)
        compose.runOnIdle { clip = null }
        var last = level(before)
        val levels = mutableListOf(last)
        repeat(40) { frame ->
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            val now = level(shot("$name-$frame").at(6, 760))
            levels += now
            last = now
        }
        assertTrue("lighter than the clip was: $levels", levels.all { it <= levels.first() + 0.02f })
        assertTrue("a jump: $levels", levels.zipWithNext().all { (one, next) -> abs(next - one) <= 0.10f })
        assertTrue("the clip is gone: $levels", last < 0.25f)
    }

    @Test fun aPlayingClipTakesItsVeilWithIt() = aClipTakesItsVeilWithIt("in-corso")

    @Test fun aPausedClipTakesItsVeilWithIt() {
        playing = false
        aClipTakesItsVeilWithIt("in-pausa")
    }

    /** A finger that takes the clip along never takes it away: it fades by its drawing, not by a layer born then. */
    @Test fun aSwipeNeverLosesTheClip() {
        compose.mainClock.autoAdvance = false
        clip = CanvasClip(file("canvas-bianco", InventedCovers.all.getValue("bianca").invoke()), false)
        player(page = Color(0xFF202024))
        pass(2_500, really = 600)
        // Between the discs and the tabs, where nothing but the clip is.
        val levels = mutableListOf(level(shot("scorrimento-prima").at(60, 697)))
        repeat(8) { frame ->
            compose.onRoot().performTouchInput {
                if (frame == 0) down(androidx.compose.ui.geometry.Offset(250f, 300f))
                else moveBy(androidx.compose.ui.geometry.Offset(-14f, 0f))
            }
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            levels += level(shot("scorrimento-$frame").at(60, 697))
        }
        assertTrue("it moved: $levels", levels.last() < levels.first() - 0.02f)
        assertTrue("a jump: $levels", levels.zipWithNext().all { (one, next) -> abs(next - one) <= 0.10f })
    }

    /** FY-67: a white glyph is read on the discs over a white clip. The new glass sees to it by itself. */
    @Test fun aWhiteClipMakesTheGlassOnItDenser() {
        compose.mainClock.autoAdvance = false
        clip = CanvasClip(file("canvas-bianco", InventedCovers.all.getValue("bianca").invoke()), false)
        player(page = Color(0xFF202024))
        pass(3_000, really = 900)
        val glyph = compose.onNodeWithContentDescription(context.getString(R.string.pause)).fetchSemanticsNode().boundsInRoot
        val picture = shot("canvas-bianco")
        // Beside the glyph, inside the disc of 76.
        val film = picture.at((glyph.center.x - 28f).toInt(), glyph.center.y.toInt())
        val ratio = Oklch.contrast(DarkInk, film)
        assertTrue("a white glyph on $film: $ratio", ratio >= 3f)
    }

    private fun tabs(picture: Bitmap): Pair<Color, Color> {
        val slots = compose.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.expectValue(
            androidx.compose.ui.semantics.SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Tab))
            .fetchSemanticsNodes().map { it.boundsInRoot }
        // Inside each of them, before its glyph: the face of the first, which is the chosen one, and the bare track.
        fun beside(slot: androidx.compose.ui.geometry.Rect) = picture.at((slot.left + 9f).toInt(), slot.center.y.toInt())
        return beside(slots[0]) to beside(slots[2])
    }

    private fun resting(track: Color) = Oklch.contrast(DarkInk.copy(alpha = 0.86f).compositeOver(track), track)

    /** A-9: and the other two tabs are read over it. This is the wire: it falls if nobody measures the clip. */
    @Test fun theTabsAreReadOverAWhiteClip() {
        compose.mainClock.autoAdvance = false
        clip = CanvasClip(file("canvas-bianco", InventedCovers.all.getValue("bianca").invoke()), false)
        player(page = Color(0xFF202024))
        pass(3_000, really = 900)
        val (face, track) = tabs(shot("schede-canvas-bianco"))
        assertTrue("words on $track: ${resting(track)}", resting(track) >= 4.3f)
        assertTrue("$face on $track", Oklch.contrast(face, track) >= 1.15f)
    }

    /** A-3: the chosen tab has a shape over every cover, by night as by day. */
    @Test fun theChosenTabStandsOutOverEveryCover() {
        compose.mainClock.autoAdvance = false
        var cover by mutableStateOf("bianca")
        compose.setContent {
            val url = remember(cover) { file("schede", InventedCovers.all.getValue(cover).invoke()) + "?$cover" }
            val ground = rememberGlassBackdrop()
            CompositionLocalProvider(LocalPageTone provides pictureToneOf(InventedCovers.all.getValue(cover).invoke())) {
                SquareTheme(darkTheme = true, amoled = false, systemBars = false) {
                    CompositionLocalProvider(LocalGlassBackdrop provides ground,
                        dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasBackdrop provides ground) {
                        Box(Modifier.fillMaxSize()) {
                            Box(Modifier.fillMaxSize().glassBackdropSource(ground)) { AppBackdrop(url, alive = false) }
                            androidx.compose.foundation.layout.Column {
                                androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                                PlayerPanelSection(PlayerPanel.NONE, {}, emptyList(), null, false,
                                    remember { mutableLongStateOf(0L) }, {}, {})
                            }
                        }
                    }
                }
            }
        }
        val flat = mutableListOf<String>()
        for (name in listOf("bianca", "gialla", "lime", "pastello rosa", "crema, volto scuro", "grigia", "nera", "blu notte")) {
            compose.runOnIdle { cover = name }
            pass(3_000, really = 700)
            val (face, track) = tabs(shot("schede-$name"))
            val ratio = Oklch.contrast(face, track)
            println("schede, $name: $face su $track, $ratio; parole ${resting(track)}")
            if (ratio < 1.15f) flat += "$name: $face on $track, $ratio"
        }
        assertTrue(flat.joinToString("\n"), flat.isEmpty())
    }

    private var light by mutableStateOf(false)
    private fun quiet(ground: Color) =
        Oklch.contrast((if (light) LightInk else DarkInk).copy(alpha = 0.66f).compositeOver(ground), ground)

    /** G2-18, the wire: the page itself, behind a white sleeve by night and a black one by day. */
    @Test fun thePageOfALoudCoverIsUnderTheThickerVeil() {
        compose.mainClock.autoAdvance = false
        var url by mutableStateOf(file("bianca", InventedCovers.all.getValue("bianca").invoke()))
        compose.setContent {
            SquareTheme(darkTheme = !light, amoled = false, systemBars = false) { AppBackdrop(url, alive = false) }
        }
        for ((name, side) in listOf("bianca" to false, "nera" to true)) {
            compose.runOnIdle {
                light = side
                url = file(name, InventedCovers.all.getValue(name).invoke())
            }
            pass(3_000, really = 900)
            val picture = shot("pagina-$name")
            for (y in listOf(8, 390, 770)) {
                val ground = picture.at(180, y)
                assertTrue("$name, at $y: $ground, ${quiet(ground)}", quiet(ground) >= 4.4f)
            }
        }
    }

    /**
     * G2-18 and A-5, the wire: over the page of any of these covers the aura moves, and is never in the way.
     * A sleeve all of one colour had a light of the very colour of its page.
     */
    @Test fun theAuraIsSeenOnEveryPageAndNeverInTheWayOfTheWords() {
        compose.mainClock.autoAdvance = false
        var cover by mutableStateOf(InventedCovers.all.getValue("bianca").invoke())
        compose.setContent {
            val url = remember(cover) { file("aura-${cover.hashCode()}", cover) }
            val tone by rememberArtworkTone(url)
            CompositionLocalProvider(LocalPageTone provides tone) {
                SquareTheme(seed = InventedCovers.seed(cover), darkTheme = !light, amoled = false, systemBars = false) {
                    Box(Modifier.fillMaxSize()) {
                        AppBackdrop(url, alive = false)
                        CoverAura(listOf(InventedCovers.seed(cover)), tone = pictureToneOf(cover), playing = true)
                    }
                }
            }
        }
        val faint = mutableListOf<String>()
        for (side in listOf(false, true)) for (name in listOf("bianca", "gialla", "pastello rosa", "nera", "blu notte", "rossa", "verde bosco", "grigia")) {
            compose.runOnIdle {
                light = side
                cover = InventedCovers.all.getValue(name).invoke()
            }
            pass(3_000, really = 700)
            val picture = shot("aura-${if (side) "chiaro" else "scuro"}-$name")
            val grounds = (20 until 780 step 20).flatMap { y -> (10 until 360 step 25).map { x -> picture.at(x, y) } }
            val words = grounds.minOf(::quiet)
            if (words < 4.2f) faint += "$name, ${if (side) "chiaro" else "scuro"}: parole a $words"
            // Across one line of the page, where the veil is the same: what is not flat there is the aura.
            val seen = (60 until 560 step 20).maxOf { y ->
                val line = (10 until 360 step 25).map { x -> picture.at(x, y) }
                line.maxOf { a -> line.maxOf { b -> Oklch.distance(a, b) } }
            }
            if (seen < 0.02f) faint += "$name, ${if (side) "chiaro" else "scuro"}: aura a $seen"
        }
        assertTrue(faint.joinToString("\n"), faint.isEmpty())
    }
}
