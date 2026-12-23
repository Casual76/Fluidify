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
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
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

    /** The cover that is playing, if there is to be one: with its own theme and its own page, as in the app. */
    private var sleeve by mutableStateOf<String?>(null)
    private var devices = MainViewModel.DevicesState()
    private var word = Color.Unspecified
    private var shape = Color.Unspecified

    private fun player(page: Color) = compose.setContent {
        val ground = rememberGlassBackdrop()
        val cover = remember(sleeve) { sleeve?.let { InventedCovers.all.getValue(it).invoke() } }
        val art = remember(cover) { cover?.let { file("copertina-${it.hashCode()}", it) } }
        val seed = remember(cover) { cover?.let(InventedCovers::seed) }
        CompositionLocalProvider(LocalPageTone provides remember(cover) { cover?.let(::pictureToneOf) }) {
        SquareTheme(seed = seed, darkTheme = !light, amoled = false, systemBars = false) {
            CompositionLocalProvider(
                LocalGlassBackdrop provides ground,
                LocalAudioLightPreview provides remember { mutableStateOf<AudioLightFrame?>(null) },
            ) {
                Box(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxSize().glassBackdropSource(ground).background(page)) {
                        if (art != null) AppBackdrop(art, alive = false, words = false)
                    }
                    PlayerScreen(
                        state = PlaybackState(hasItem = true, mediaId = "spotify:track:one", title = "Notturno sul lago",
                            artist = "Aurora Viola", isPlaying = playing, wantsPlay = playing, durationMs = 214_000,
                            hasNext = true, hasPrevious = true, artworkUrl = art),
                        positionMs = remember { mutableLongStateOf(82_000) }, onCollapse = {}, onTogglePlay = {},
                        onNext = {}, onPrevious = {}, onSeek = {}, onToggleShuffle = {}, onCycleRepeat = {},
                        queue = emptyList(), lyrics = null, lyricsLoading = false, credits = null,
                        creditsLoading = false, onWantCredits = {}, onWantArtist = { _, _ -> }, onPlayQueueItem = {},
                        onRemoveQueueItem = {}, onMoveQueueItem = { _, _ -> }, canvas = clip,
                        devices = devices, onOpenDevices = {}, onCloseDevices = {},
                        onMorphDrag = {}, onMorphRelease = {}, playerOpen = { true }, ground = ground,
                        artist = null, artistLoading = false, onRefreshDevices = {}, onSelectDevice = {},
                        onSetDeviceVolume = { _, _ -> }, onAddToPlaylist = {}, onLike = {}, inLikedSongs = true,
                        addToPlaylist = MainViewModel.AddToPlaylistState(), onPickPlaylist = {},
                    )
                }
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
        // In the middle, where nothing but the clip is and nothing lies on it but its veil.
        val levels = mutableListOf(level(shot("scorrimento-prima").at(180, 300)))
        repeat(8) { frame ->
            compose.onRoot().performTouchInput {
                if (frame == 0) down(androidx.compose.ui.geometry.Offset(250f, 300f))
                else moveBy(androidx.compose.ui.geometry.Offset(-14f, 0f))
            }
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            levels += level(shot("scorrimento-$frame").at(180, 300))
        }
        assertTrue("it moved: $levels", levels.last() < levels.first() - 0.02f)
        assertTrue("a jump: $levels", levels.zipWithNext().all { (one, next) -> abs(next - one) <= 0.10f })
    }

    /** The loudest change of any point of the page round the cover, from one of [frames] to the next. */
    private fun loudest(frames: List<Bitmap>): Float = frames.zipWithNext().maxOf { (one, next) ->
        listOf(100, 200, 300, 400).flatMap { y -> listOf(8, 20, 340, 352).map { x -> x to y } }
            .maxOf { (x, y) -> abs(level(one.at(x, y)) - level(next.at(x, y))) }
    }

    /** N-4: a Canvas is known two seconds before its first frame, and the aura does not go out for that. */
    @Test fun aClipOnItsWayDoesNotTakeTheAuraAway() {
        compose.mainClock.autoAdvance = false
        sleeve = "bianca"
        player(page = Color(0xFF202024))
        pass(3_000, really = 900)
        val frames = mutableListOf(shot("arrivo-prima"))
        compose.runOnIdle { clip = CanvasClip(file("canvas-bianco", InventedCovers.all.getValue("bianca").invoke()) + ".manca", false) }
        repeat(6) { frame ->
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            frames += shot("arrivo-$frame")
        }
        assertTrue("a flash of ${loudest(frames)}", loudest(frames) <= 0.03f)
    }

    /** N-9: and one sent away while it is still coming up goes from where it had got to. */
    @Test fun aClipSentAwayHalfWayDoesNotComeUpFirst() {
        compose.mainClock.autoAdvance = false
        clip = CanvasClip(file("canvas-bianco", InventedCovers.all.getValue("bianca").invoke()), false)
        player(page = Color(0xFF202024))
        fun now(name: String) = level(shot(name).at(60, 697))
        val dark = now("mezzo-inizio")
        var reached = dark
        var frame = 0
        while (reached < dark + 0.06f) {
            check(frame++ < 400) { "never came: $reached" }
            compose.mainClock.advanceTimeByFrame()
            Thread.sleep(4)
            compose.waitForIdle()
            reached = now("mezzo-arrivo")
        }
        compose.runOnIdle { clip = null }
        val levels = mutableListOf(reached)
        repeat(30) {
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            levels += now("mezzo-$it")
        }
        assertTrue("half way: $levels", reached < 0.45f)
        assertTrue("it came up: $levels", levels.all { it <= levels.first() + 0.03f })
    }

    /** N-11: the side panel of a tablet, where the clip turned into the cover from one frame to the next. */
    @Test fun aClipLeavesTheSidePanelLittleByLittle() {
        compose.mainClock.autoAdvance = false
        clip = CanvasClip(file("canvas-bianco", InventedCovers.all.getValue("bianca").invoke()), false)
        val cover = file("copertina-nera", InventedCovers.all.getValue("nera").invoke())
        compose.setContent {
            val ground = rememberGlassBackdrop()
            SquareTheme(darkTheme = true, amoled = false, systemBars = false) {
                CompositionLocalProvider(LocalGlassBackdrop provides ground,
                    LocalAudioLightPreview provides remember { mutableStateOf<AudioLightFrame?>(null) }) {
                    Box(Modifier.fillMaxSize()) {
                        Box(Modifier.fillMaxSize().glassBackdropSource(ground).background(Color(0xFF202024)))
                        NowPlayingPanel(
                            state = PlaybackState(hasItem = true, mediaId = "spotify:track:one", title = "Notturno sul lago",
                                artist = "Aurora Viola", isPlaying = true, wantsPlay = true, durationMs = 214_000, artworkUrl = cover),
                            positionMs = remember { mutableLongStateOf(82_000) }, playingOn = null, canvas = clip,
                            canvasLive = remember { mutableStateOf(true) }, reach = remember { mutableStateOf(1f) },
                            geometry = PanelGeometry.of(androidx.compose.ui.platform.LocalDensity.current,
                                androidx.compose.ui.unit.Dp(1400f), 780f, 9f / 16f),
                            onOpen = {}, onTogglePlay = {}, onNext = {}, onPrevious = {},
                        )
                    }
                }
            }
        }
        pass(3_000, really = 900)
        val before = shot("pannello-prima")
        // Above the names, which have a pane of their own.
        val clear = (100..480 step 40).flatMap { y -> (20..340 step 40).map { x -> x to y } }.filter { (x, y) -> level(before.at(x, y)) > 0.75f }
        assertTrue("the clip is there: $clear", clear.size >= 5)
        compose.runOnIdle { clip = null }
        val frames = mutableListOf(before)
        repeat(40) {
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            frames += shot("pannello-$it")
        }
        val jump = frames.zipWithNext().maxOf { (one, next) -> clear.maxOf { (x, y) -> abs(level(one.at(x, y)) - level(next.at(x, y))) } }
        assertTrue("$jump in one frame", jump <= 0.2f)
        assertTrue("it is gone", clear.all { (x, y) -> level(frames.last().at(x, y)) < 0.5f })
    }

    /** N-8: the title's capsule over a white clip: read, and no change of material on the way there or back. */
    @Test fun theCapsuleIsOneGlassAllTheWay() {
        compose.mainClock.autoAdvance = false
        player(page = Color(0xFF202024))
        pass(1_000, really = 200)
        val name = compose.onNodeWithText("Aurora Viola", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        fun film(shot: Bitmap) = shot.at((name.left - 6f).toInt(), name.center.y.toInt())
        val levels = mutableListOf(level(film(shot("capsula-prima"))))
        compose.runOnIdle { clip = CanvasClip(file("canvas-bianco", InventedCovers.all.getValue("bianca").invoke()), false) }
        repeat(90) {
            compose.mainClock.advanceTimeByFrame()
            Thread.sleep(4)
            compose.waitForIdle()
            levels += level(film(shot("capsula-$it")))
        }
        val there = film(shot("capsula-sopra"))
        assertTrue("words on $there: ${quiet(there)}", quiet(there) >= 4.5f)
        compose.runOnIdle { clip = null }
        repeat(60) {
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            levels += level(film(shot("capsula-via-$it")))
        }
        assertTrue("a jump: $levels", levels.zipWithNext().all { (one, next) -> abs(next - one) <= 0.04f })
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

    /** What lies on a flat clip of this grey at [y], with nothing but its veil: as it was before anyone looked at it. */
    private fun veiled(grey: Float, y: Int, height: Int = 780): Float {
        val at = y.toFloat() / height
        val veil = if (at < 0.5f) 0.28f - 0.10f * at * 2f else 0.18f + 0.34f * (at * 2f - 1f)
        return grey * (1f - veil)
    }

    private fun flat(grey: Float) = file("canvas-$grey", Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        .apply { eraseColor(android.graphics.Color.rgb((grey * 255).toInt(), (grey * 255).toInt(), (grey * 255).toInt())) })

    /**
     * A clip that is white all over is a little darker at its two ends, by a curve with no edge, and as it was half way
     * down; and any other is as it was made. Alessio's choice of 22/12, column 1 of `scelte-alessio/leggera-4-canvas.png`:
     * the name and the times over a white one are well under 4.5, and he was told so.
     */
    @Test fun aWhiteClipIsALittleDarkerAtItsEnds() {
        compose.mainClock.autoAdvance = false
        clip = CanvasClip(flat(1f), false)
        sleeve = "blu notte"
        player(page = Color(0xFF202024))
        pass(2_500, really = 600)
        val picture = shot("canvas-bianco-capi")
        for (y in (4 until 440 step 12) + (640 until 776 step 12)) {
            val ends = 0.09f * (0.5f + 0.5f * kotlin.math.cos(2 * Math.PI.toFloat() * y / 780f))
            org.junit.Assert.assertEquals("at $y", veiled(1f, y) * (1f - ends), level(picture.at(3, y)), 0.012f)
        }
        // The heart that is on, on its button of glass.
        val heart = compose.onNodeWithContentDescription(context.getString(R.string.liked_songs)).fetchSemanticsNode().boundsInRoot
        val disc = ((heart.center.y - 6).toInt()..(heart.center.y + 6).toInt()).map { picture.at((heart.left + 5).toInt(), it) }
        val glyph = (-5..5).flatMap { x -> (-5..5).map { y -> picture.at((heart.center.x + x).toInt(), (heart.center.y + y).toInt()) } }
        val lit = glyph.maxOf { one -> disc.minOf { Oklch.contrast(one, it) } }
        assertTrue("the lit heart at $lit", lit >= 2.95f)
        // With a list over it, it is out of focus and dimmed as it always was, and the ink is enough: nothing is added.
        compose.onNodeWithContentDescription(context.getString(R.string.queue)).performClick()
        pass(1_500, really = 200)
        // Twice: what is under a blur that has just come on is a frame behind when nothing asked for the frames between.
        shot("canvas-bianco-coda")
        val open = shot("canvas-bianco-coda")
        for (y in 6 until 774 step 24) for (x in listOf(4, 356)) {
            org.junit.Assert.assertEquals("open, at $x,$y", veiled(1f, y) * 0.45f, level(open.at(x, y)), 0.02f)
            val row = Oklch.contrast(DarkInk.copy(alpha = PlayerQuietInk).compositeOver(open.at(x, y)), open.at(x, y))
            assertTrue("open, at $x,$y: $row", row >= 4.5f)
        }
        compose.onNodeWithContentDescription(context.getString(R.string.queue)).performClick()
        // Any other: a middling grey, and a light one that is not white.
        for (grey in listOf(0.35f, 0.6f)) {
            compose.runOnIdle { clip = CanvasClip(flat(grey), false) }
            pass(3_000, really = 600)
            val other = shot("canvas-grigio")
            for (y in 4 until 776 step 12) org.junit.Assert.assertEquals("$grey, at $y", veiled((grey * 255).toInt() / 255f, y), level(other.at(3, y)), 0.012f)
        }
    }

    /** What is laid at its ends is for the words there: it goes with them when a tap takes them away, and not at once. */
    @Test fun theEndsOfAWhiteClipGoAndComeWithTheControls() {
        compose.mainClock.autoAdvance = false
        clip = CanvasClip(flat(1f), false)
        sleeve = "blu notte"
        player(page = Color(0xFF202024))
        pass(2_500, really = 600)
        val rows = listOf(100, 390, 770)
        fun ends(y: Int) = 0.09f * (0.5f + 0.5f * kotlin.math.cos(2 * Math.PI.toFloat() * y / 780f))
        for (away in listOf(true, false)) {
            compose.onRoot().performTouchInput { down(androidx.compose.ui.geometry.Offset(180f, 300f)); up() }
            val levels = (0..60).map {
                compose.mainClock.advanceTimeByFrame()
                compose.waitForIdle()
                shot("canvas-comandi").let { picture -> rows.map { y -> level(picture.at(3, y)) } }
            }
            for ((index, y) in rows.withIndex()) {
                val here = levels.map { it[index] }
                val then = if (away) 1f - (1f - veiled(1f, y)) * IMMERSIVE_VEIL else veiled(1f, y) * (1f - ends(y))
                org.junit.Assert.assertEquals("away $away, at $y", then, here.last(), 0.012f)
                // At the foot the clip's own veil, which is the thickest there, goes at the same time.
                val step = if (y > 700) 0.06f else 0.035f
                assertTrue("away $away, at $y: $here", here.zipWithNext().all { (one, next) -> kotlin.math.abs(next - one) <= step })
            }
        }
    }

    /** And one that is light only where nothing is written on it, a sky over the middle, is as it was all over too. */
    @Test fun aClipThatIsLightInTheMiddleIsAsItWas() {
        compose.mainClock.autoAdvance = false
        val sky = Bitmap.createBitmap(90, 160, Bitmap.Config.ARGB_8888)
        for (y in 0 until 160) for (x in 0 until 90) sky.setPixel(x, y,
            if (y in 50..85) android.graphics.Color.rgb(245, 245, 245) else android.graphics.Color.rgb(60, 60, 60))
        clip = CanvasClip(file("canvas-cielo", sky), false)
        player(page = Color(0xFF202024))
        pass(2_500, really = 600)
        val picture = shot("canvas-cielo")
        for (y in (4..220 step 12) + (440..776 step 12)) org.junit.Assert.assertEquals("at $y", veiled(60f / 255f, y), level(picture.at(3, y)), 0.012f)
        for (y in 270..400 step 12) org.junit.Assert.assertEquals("at $y", veiled(245f / 255f, y), level(picture.at(3, y)), 0.012f)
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
     * N-12 on the bare page, which is Home's and Search's: the smallest line there is, in the ink of the pages, as it
     * is drawn. Over the lightest covers, whose page is as light as it may get.
     */
    @Config(qualifiers = "w360dp-h780dp-xhdpi")
    @Test fun theSmallestLineIsReadOnTheBarePage() {
        compose.mainClock.autoAdvance = false
        var cover by mutableStateOf("bianca")
        var black by mutableStateOf(false)
        compose.setContent {
            val picture = remember(cover) { InventedCovers.all.getValue(cover).invoke() }
            CompositionLocalProvider(LocalPageTone provides remember(picture) { pictureToneOf(picture) }) {
                SquareTheme(seed = InventedCovers.seed(picture), darkTheme = true, amoled = black, systemBars = false) {
                    Box(Modifier.fillMaxSize()) {
                        AppBackdrop(remember(cover) { file("riga-$cover", picture) }, alive = false)
                        androidx.compose.material3.Text("Millimetri illimitati", color = dev.lelonio.square.ui.theme.InkDim,
                            style = androidx.compose.material3.MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        val faint = mutableListOf<String>()
        for (night in listOf(false, true)) for (name in listOf("bianca", "crema, volto scuro", "gialla", "lime", "pastello menta", "ciano")) {
            compose.runOnIdle { black = night; cover = name }
            pass(2_500, really = 500)
            val words = compose.onNodeWithText("Millimetri illimitati").fetchSemanticsNode().boundsInRoot
            val picture = shot("riga-$name")
            val read = (words.top.toInt()..words.bottom.toInt()).maxOf { y ->
                val ground = picture.at((words.right + 40).toInt(), y)
                (words.left.toInt()..words.right.toInt()).maxOf { x -> Oklch.contrast(picture.at(x, y), ground) }
            }
            if (read < 4.5f) faint += "$name, ${if (night) "nero" else "scuro"}: $read"
        }
        assertTrue(faint.joinToString("\n"), faint.isEmpty())
    }
}
