// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.player

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.lelonio.square.R
import dev.lelonio.square.captureForPixels
import dev.lelonio.square.playback.AudioLightFrame
import dev.lelonio.square.testing.InventedCovers
import dev.lelonio.square.testing.ReviewersCovers
import dev.lelonio.square.ui.AppBackdrop
import dev.lelonio.square.ui.MainViewModel
import dev.lelonio.square.ui.Oklch
import dev.lelonio.square.ui.theme.DarkInk
import dev.lelonio.square.ui.theme.LightInk
import dev.lelonio.square.ui.theme.LocalPageTone
import dev.lelonio.square.ui.theme.SquareTheme
import dev.lelonio.square.ui.theme.pictureToneOf
import org.junit.Assert.assertEquals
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
 * The page behind the player as Alessio chose it (C on `scelte-alessio/aura.png`): alive round the cover, and dark, or
 * light by day, only where the words are. Read off the screen, frame by frame where it is a matter of time.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "w360dp-h780dp-mdpi")
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class Lettore2112AuraTest {
    @get:Rule val compose = createComposeRule()
    private val context: Application get() = ApplicationProvider.getApplicationContext()

    @Before fun pictures() {
        compose.mainClock.autoAdvance = false
        coil.Coil.setImageLoader(
            coil.ImageLoader.Builder(context).dispatcher(kotlinx.coroutines.Dispatchers.Unconfined).build())
    }

    private enum class Side { Light, Dark, Black }

    private fun file(name: String, picture: Bitmap): String {
        val file = File(context.cacheDir, "aura-${name.hashCode()}.png")
        if (!file.exists()) file.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return file.toURI().toString()
    }

    private fun shot(name: String): Bitmap {
        val path = "build/lettore-aura/$name.png"
        compose.onRoot().captureForPixels(path)
        return BitmapFactory.decodeFile(path)
    }

    private fun Bitmap.at(x: Int, y: Int) = Color(getPixel(x, y))
    private fun level(color: Color) = (color.red + color.green + color.blue) / 3f
    private fun ink() = if (side == Side.Light) LightInk else DarkInk
    private fun full(ground: Color) = Oklch.contrast(ink().compositeOver(ground), ground)
    private fun quiet(ground: Color) = Oklch.contrast(ink().copy(alpha = 0.66f).compositeOver(ground), ground)

    /** The clock by hand; and a moment of the real one too, for the pictures read on another thread. */
    private fun pass(ms: Long, really: Long = 0) {
        repeat((ms / 50).toInt().coerceAtLeast(1)) {
            compose.mainClock.advanceTimeBy(50)
            if (really > 0) Thread.sleep(really / (ms / 50).coerceAtLeast(1))
            compose.waitForIdle()
        }
    }

    /** Until nothing changes any more: a cover is read off the main thread, and only then does the page set out for it. */
    private fun settle() {
        var last = shot("fermo")
        repeat(30) {
            pass(1_000, really = 100)
            val now = shot("fermo")
            if ((4 until 780 step 40).all { y -> listOf(6, 180, 354).all { x -> now.at(x, y) == last.at(x, y) } }) return
            last = now
        }
        error("never still")
    }

    private val covers = InventedCovers.all + ReviewersCovers.all
    private var side by mutableStateOf(Side.Dark)
    private var sleeve by mutableStateOf("gialla")
    private var round by mutableFloatStateOf(0f)
    private var over by mutableFloatStateOf(0f)
    private var playing by mutableStateOf(false)
    private var motion = 1f
    private var word = Color.Unspecified
    private var shape = Color.Unspecified

    @androidx.compose.runtime.Composable
    private fun Themed(content: @androidx.compose.runtime.Composable (art: String, tone: dev.lelonio.square.ui.theme.PictureTone) -> Unit) {
        val cover = remember(sleeve) { covers.getValue(sleeve).invoke() }
        val art = remember(cover) { file(sleeve, cover) }
        val tone = remember(cover) { pictureToneOf(cover) }
        CompositionLocalProvider(LocalPageTone provides tone, LocalFluidMotionPolicy provides FluidMotionPolicy(motion)) {
            SquareTheme(seed = remember(cover) { InventedCovers.seed(cover) }, darkTheme = side != Side.Light,
                amoled = side == Side.Black, systemBars = false) {
                word = androidx.compose.material3.MaterialTheme.colorScheme.primary
                shape = dev.lelonio.square.ui.theme.accentShape
                content(art, tone)
            }
        }
    }

    /** The page alone, with the words where a phone has them. */
    private fun page() = compose.setContent {
        Themed { art, tone ->
            Box(Modifier.fillMaxSize()) {
                AppBackdrop(art, alive = false, words = false)
                val palette by dev.lelonio.square.ui.theme.rememberArtworkPalette(art)
                val places = remember { WordPlaces().apply { top = Rect(20f, 0f, 340f, 60f); foot = Rect(20f, 545f, 340f, 600f) } }
                key(round) {
                    LivePage(palette, tone, places, remember { androidx.compose.runtime.derivedStateOf { over } }, playing, floatArrayOf(round))
                }
            }
        }
    }

    private fun player() = compose.setContent {
        val ground = rememberGlassBackdrop()
        Themed { art, _ ->
            CompositionLocalProvider(LocalGlassBackdrop provides ground,
                LocalAudioLightPreview provides remember { mutableStateOf<AudioLightFrame?>(null) }) {
                Box(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxSize().glassBackdropSource(ground)) { AppBackdrop(art, alive = false, words = false) }
                    PlayerScreen(
                        state = PlaybackState(hasItem = true, mediaId = "spotify:track:one", title = "Notturno sul lago",
                            artist = "Aurora Viola", isPlaying = playing, wantsPlay = playing, durationMs = 214_000,
                            source = SOURCE, hasNext = true, hasPrevious = true, artworkUrl = art),
                        positionMs = remember { mutableLongStateOf(82_000) }, onCollapse = {}, onTogglePlay = {},
                        onNext = {}, onPrevious = {}, onSeek = {}, onToggleShuffle = {}, onCycleRepeat = {},
                        queue = emptyList(), lyrics = null, lyricsLoading = false, credits = null, creditsLoading = false,
                        onWantCredits = {}, onWantArtist = { _, _ -> }, onPlayQueueItem = {}, onRemoveQueueItem = {},
                        onMoveQueueItem = { _, _ -> }, canvas = null, devices = MainViewModel.DevicesState(open = true,
                            devices = listOf(MainViewModel.SpotifyDevice("box", BOX, "Speaker", isActive = true))),
                        onOpenDevices = {}, onCloseDevices = {}, onMorphDrag = {}, onMorphRelease = {}, playerOpen = { true },
                        ground = ground, artist = null, artistLoading = false, onRefreshDevices = {}, onSelectDevice = {},
                        onSetDeviceVolume = { _, _ -> }, onAddToPlaylist = {}, onLike = {}, inLikedSongs = true,
                        addToPlaylist = MainViewModel.AddToPlaylistState(), onPickPlaylist = {},
                    )
                }
            }
        }
    }

    private fun named(text: String) = compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    private fun slab() = compose.onNodeWithTag("tablet-player-controls").fetchSemanticsNode().boundsInRoot
    private fun control(id: Int) = compose.onNodeWithContentDescription(context.getString(id))

    /** What fights the ink the most in this part of the picture. */
    private fun Bitmap.worst(xs: Iterable<Int>, ys: Iterable<Int>): Color {
        val all = ys.flatMap { y -> xs.map { x -> at(x.coerceIn(0, width - 1), y.coerceIn(0, height - 1)) } }
        return if (side == Side.Light) all.minBy(Oklch::luminance) else all.maxBy(Oklch::luminance)
    }

    /** Just beside a line of words, on both sides of it. */
    private fun Bitmap.beside(words: Rect, right: Boolean = true): Color = worst(
        ((words.left - 9).toInt()..(words.left - 3).toInt()) +
            if (right) ((words.right + 3).toInt()..(words.right + 9).toInt()).toList() else emptyList(),
        words.top.toInt()..words.bottom.toInt())

    /**
     * Under every word of the page the quiet ink is read, and the cover's two colours are, wherever the lamps have got
     * to; and away from the words the lamps are seen. Over the reviewer's forty covers and ours, on all three sides.
     *
     * And the dark side is never darker than the black one (N-5), at any point of the page.
     */
    @Test fun theWordsAreReadWhereverTheLampsAre() {
        page()
        pass(500, really = 200)
        val wrong = mutableListOf<String>()
        var seen = 0
        for (name in covers.keys) {
            compose.runOnIdle { sleeve = name }
            pass(1_300, really = 130)
            val nights = mutableMapOf<Side, List<Bitmap>>()
            for (now in Side.entries) {
                compose.runOnIdle { side = now }
                pass(1_000)
                nights[now] = listOf(0f, 0.27f, 0.55f, 0.83f).map { at ->
                    compose.runOnIdle { round = at }
                    compose.mainClock.advanceTimeByFrame()
                    compose.waitForIdle()
                    val picture = shot("pagina")
                    fun points(ys: IntProgression) = ys.flatMap { y -> (4 until 360 step 16).map { x -> picture.at(x, y) } }
                    val words = points(4..58 step 9) + points(548..776 step 19)
                    fun low(what: String, ratio: Float, least: Float) { if (ratio < least) wrong += "$name, $now, $at: $what a $ratio" }
                    low("parole", words.minOf(::quiet), 4.5f)
                    low("parola colorata", words.minOf { Oklch.contrast(word, it) }, 4.5f)
                    low("barra", words.minOf { Oklch.contrast(shape, it) }, 3f)
                    // Across one line of the page, where the cover and its veil change little by little: the lamps.
                    if ((180..440 step 20).any { y ->
                            val line = (4 until 360 step 16).map { x -> picture.at(x, y) }
                            line.maxOf { a -> line.maxOf { b -> Oklch.distance(a, b) } } >= 0.02f
                        }) seen++
                    picture
                }
            }
            nights.getValue(Side.Dark).zip(nights.getValue(Side.Black)) { dark, black ->
                for (y in 4 until 780 step 24) for (x in 4 until 360 step 32) {
                    if (Oklch.luminance(dark.at(x, y)) < Oklch.luminance(black.at(x, y)) - 0.004f)
                        wrong += "$name: più scuro del nero a $x,$y: ${dark.at(x, y)} e ${black.at(x, y)}"
                }
            }
        }
        assertTrue(wrong.size.toString() + "\n" + wrong.take(40).joinToString("\n"), wrong.isEmpty())
        assertTrue("the lamps are seen: $seen of ${covers.size * 12}", seen >= covers.size * 12 * 9 / 10)
    }

    /** The same in the player itself: the wires, and the glass of the title, which has the lamps right behind it. */
    @Test fun theNameTheTimesAndTheArtistAreReadInThePlayer() {
        playing = true
        player()
        pass(1_000, really = 300)
        val wrong = mutableListOf<String>()
        for (name in listOf("gialla", "bianca", "ciano", "rossa", "nera", "lavanda", "cornice crema, foto verde", "magenta e ciano")) for (now in Side.entries) {
            compose.runOnIdle { sleeve = name; side = now }
            pass(2_000, really = 250)
            repeat(3) { turn ->
                compose.mainClock.advanceTimeBy(17_000, ignoreFrameDuration = true)
                compose.waitForIdle()
                compose.mainClock.advanceTimeByFrame()
                compose.waitForIdle()
                val picture = shot("lettore")
                val bar = control(R.string.player_seek_position).fetchSemanticsNode().boundsInRoot
                // Beside the two times, and clear of the shadow the buttons under them cast.
                val times = picture.worst((2..16) + (344..358), (bar.bottom - 14).toInt()..(bar.bottom + 4).toInt())
                val round = picture.worst((2..16) + (344..358), bar.top.toInt()..(bar.bottom - 14).toInt())
                val heart = control(R.string.liked_songs).fetchSemanticsNode().boundsInRoot
                val pill = picture.worst((heart.left + 3).toInt()..(heart.left + 7).toInt(), (heart.center.y - 6).toInt()..(heart.center.y + 6).toInt())
                val glyph = (-5..5).flatMap { x -> (-5..5).map { y -> picture.at((heart.center.x + x).toInt(), (heart.center.y + y).toInt()) } }
                fun low(what: String, ratio: Float, least: Float) { if (ratio < least) wrong += "$name, $now, $turn: $what a $ratio" }
                low("nome", full(picture.beside(named(SOURCE))), 4.5f)
                low("minuti", quiet(times), 4.5f)
                low("barra", Oklch.contrast(shape, round), 3f)
                low("artista", quiet(picture.beside(named("Aurora Viola"))), 4.5f)
                low("titolo", full(picture.beside(named("Notturno sul lago"))), 4.5f)
                low("cuore", glyph.maxOf { Oklch.contrast(it, pill) }, 3f)
            }
        }
        assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
    }

    /** [change], and what these places of the screen are on each of the [frames] after it. */
    private fun film(name: String, frames: Int, places: List<Pair<Int, Int>>, change: () -> Unit): List<List<Float>> {
        val all = mutableListOf(shot("$name-prima"))
        change()
        repeat(frames) {
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            all += shot("$name-$it")
        }
        return places.map { (x, y) -> all.map { level(it.at(x, y)) } }
    }

    private fun assertOneWay(what: String, levels: List<Float>, down: Boolean, step: Float = 0.06f) {
        val towards = if (down) levels.map { -it } else levels
        assertTrue("$what goes back: $levels", towards.zipWithNext().all { (one, next) -> next >= one - 0.012f })
        assertTrue("$what jumps: $levels", levels.zipWithNext().all { (one, next) -> abs(next - one) <= step })
    }

    /** Beside the cover, half way down; and inside the title's glass, before its first letter. */
    private fun besideTheCover() = 6 to 300
    private fun inTheGlass() = named("Aurora Viola").let { (it.left - 6f).toInt() to it.center.y.toInt() }

    /** One fade, all of the page, together with what opens on it; the glass of the title does not change on its own after. */
    @Test fun aPanelMakesAllOfThePageDarkInOneFadeAndBack() {
        for (now in listOf(Side.Dark, Side.Light)) {
            side = now
            sleeve = if (now == Side.Dark) "gialla" else "nera"
            if (now == Side.Dark) player()
            settle()
            val places = listOf(besideTheCover(), inTheGlass())
            for (button in listOf(R.string.queue, R.string.devices)) {
                val opening = film("apre-$now", 45, places) { control(button).performClick() }
                assertOneWay("$now, the page", opening[0], down = now == Side.Dark)
                assertOneWay("$now, the glass", opening[1], down = now == Side.Dark, step = 0.04f)
                assertTrue("$now, all of it: ${opening[0]}", abs(opening[0].last() - opening[0].first()) > 0.15f)
                val open = shot("aperto-$now-$button")
                for (y in 4 until 780 step 24) for (x in listOf(3, 356))
                    assertTrue("$now, at $x,$y with it open: ${open.at(x, y)}", quiet(open.at(x, y)) >= 4.35f)
                val closing = film("chiude-$now", 50, places) { control(button).performClick() }
                assertOneWay("$now, the page back", closing[0], down = now != Side.Dark)
                assertOneWay("$now, the glass back", closing[1], down = now != Side.Dark, step = 0.04f)
                assertEquals("as it was", opening[0].first(), closing[0].last(), 0.02f)
            }
        }
    }

    /** Changed its mind half way: from where it had got to, and back to where it was. */
    @Test fun closedHalfWayItGoesBackFromThere() {
        player()
        settle()
        val before = level(shot("mezzo-prima").at(6, 300))
        val down = film("mezzo-giu", 9, listOf(besideTheCover())) { control(R.string.queue).performClick() }[0]
        assertTrue("half way: $down", down.last() < before - 0.03f)
        val up = film("mezzo-su", 45, listOf(besideTheCover())) { control(R.string.queue).performClick() }[0]
        // The finger comes up a few frames into it.
        val lowest = up.indexOf(up.min())
        assertTrue("it turned at once: $up", lowest <= 6)
        assertOneWay("the page", up.drop(lowest), down = false)
        assertEquals("as it was", before, up.last(), 0.02f)
    }

    /** With the animations off nothing moves: the lamps stand, and the page is one or the other. */
    @Test fun withoutAnimationsNothingMoves() {
        motion = 0f
        playing = true
        player()
        pass(2_500, really = 700)
        val one = shot("ferma-1")
        compose.mainClock.advanceTimeBy(9_000, ignoreFrameDuration = true)
        compose.waitForIdle()
        val other = shot("ferma-2")
        for (y in 90 until 430 step 20) for (x in listOf(4, 20, 340, 356)) assertEquals("$x,$y", one.at(x, y), other.at(x, y))
        val opening = film("ferma-apre", 45, listOf(besideTheCover())) { control(R.string.queue).performClick() }[0]
        assertOneWay("the page", opening, down = true)
        assertTrue("$opening", opening.last() < opening.first() - 0.15f)
    }

    /** From a white sleeve to a black one and back: the page follows the cover, and is never lighter than both. */
    @Test fun fromAWhiteCoverToABlackOneIsOneFade() {
        sleeve = "bianca"
        page()
        settle()
        val places = listOf(6 to 30, 6 to 300, 6 to 560, 6 to 700)
        for ((next, down) in listOf("nera" to true, "bianca" to false)) {
            settle()
            val levels = film("cambio-$next", 100, places) { compose.runOnIdle { sleeve = next } }
            levels.forEachIndexed { index, each -> assertOneWay("$next, ${places[index]}", each, down) }
            assertTrue("$next came: ${levels[1]}", abs(levels[1].last() - levels[1].first()) > 0.25f)
        }
    }

    /** And from a cover all of one colour to one of many, whose lamps are not as many. */
    @Test fun theLampsOfACoverOfManyColoursComeOutOfTheOneBefore() {
        page()
        settle()
        val round = listOf(90, 200, 300, 400).flatMap { y -> listOf(6, 120, 240, 354).map { it to y } }
        for (next in listOf("strisce arcobaleno", "gialla")) {
            val levels = film("colori-$next", 60, round) { compose.runOnIdle { sleeve = next } }
            levels.forEachIndexed { index, each ->
                assertTrue("$next, ${round[index]} jumps: $each", each.zipWithNext().all { (one, other) -> abs(other - one) <= 0.05f })
            }
            settle()
        }
    }

    /** N-10: below Android 12 there is no blur to be had. Nothing on the page has an edge there. */
    @Config(sdk = [30])
    @Test fun withoutBlurThereIsNoEdge() {
        page()
        pass(500, really = 200)
        val sharp = mutableListOf<String>()
        for (name in listOf("bianca", "gialla", "ciano", "rossa", "nera")) {
            compose.runOnIdle { sleeve = name }
            pass(2_000, really = 300)
            for (at in listOf(0f, 0.2f, 0.4f, 0.6f, 0.8f)) {
                compose.runOnIdle { round = at }
                compose.mainClock.advanceTimeByFrame()
                compose.waitForIdle()
                val picture = shot("senza-sfocatura")
                for (y in 6 until 774 step 6) for (x in 0 until 348 step 2) {
                    val step = abs(level(picture.at(x, y)) - level(picture.at(x + 6, y)))
                    if (step > 0.035f) sharp += "$name, $at, $x,$y: $step"
                }
            }
        }
        assertTrue("${sharp.size}\n${sharp.take(10).joinToString("\n")}", sharp.isEmpty())
    }

    /** On its side the words are at the top and on the slab at one end; the other end, round the cover, stays alive. */
    private fun theShadeIsWhereTheWordsAre(name: String) {
        player()
        pass(2_500, really = 700)
        val picture = shot(name)
        val artist = named("Aurora Viola")
        assertTrue("nome: ${picture.beside(named(SOURCE))}", full(picture.beside(named(SOURCE))) >= 4.5f)
        assertTrue("artista: ${picture.beside(artist, right = false)}", quiet(picture.beside(artist, right = false)) >= 4.35f)
        val bar = control(R.string.player_seek_position).fetchSemanticsNode().boundsInRoot
        val times = picture.worst((bar.center.x - 60).toInt()..(bar.center.x + 60).toInt(), (bar.bottom - 14).toInt()..(bar.bottom - 2).toInt())
        assertTrue("minuti: $times", quiet(times) >= 4.35f)
        // And only there: the page is as alive at the height of the bar as it is by the cover, right up to the slab.
        val beyond = (slab().right + 6f).toInt().coerceAtMost(picture.width - 2)
        val round = listOf(4, beyond).map { level(picture.at(it, bar.center.y.toInt())) }
        val inside = level(picture.beside(artist, right = false))
        assertTrue("$round round the slab, $inside in it", round.all { it > inside + 0.08f })
    }

    @Config(qualifiers = "w780dp-h340dp-land-mdpi")
    @Test fun onItsSideTheShadeIsWhereTheWordsAre() = theShadeIsWhereTheWordsAre("orizzontale")

    @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    @Test fun onATabletTheShadeIsWhereTheWordsAre() = theShadeIsWhereTheWordsAre("tablet")

    private companion object {
        const val SOURCE = "Playlist · Estate"
        const val BOX = "Cassa in cucina"
    }
}
