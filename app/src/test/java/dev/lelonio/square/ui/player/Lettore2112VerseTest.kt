// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.player

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.lelonio.square.R
import dev.lelonio.square.backend.spotify.SpotifyCredits
import dev.lelonio.square.data.LyricLine
import dev.lelonio.square.data.Lyrics
import dev.lelonio.square.playback.AudioLightFrame
import dev.lelonio.square.ui.MainViewModel
import dev.lelonio.square.ui.theme.SquareTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs

/** The verse on the player and the ring round Play: the second reading of the review of 21/12 (B-07, B-12, B-13). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "it-rIT-w412dp-h915dp-mdpi")
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class Lettore2112VerseTest {
    @get:Rule val compose = createComposeRule()
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Composable private fun Host(font: Float = 1f, motion: Float = 1f, dark: Boolean = true, content: @Composable () -> Unit) {
        SquareTheme(darkTheme = dark, amoled = false, systemBars = false) {
            val ground = rememberGlassBackdrop()
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalGlassBackdrop provides ground,
                LocalDensity provides Density(density.density, font),
                LocalFluidMotionPolicy provides FluidMotionPolicy(motion),
                LocalAudioLightPreview provides remember { mutableStateOf<AudioLightFrame?>(null) },
            ) {
                Box(Modifier.requiredSize(412.dp, 915.dp).background(if (dark) Color.Black else Color.White).testTag("host")) { content() }
            }
        }
    }

    /** Nothing in it and nothing playing: enough to hang a picture off. */
    private class StillPlayer : SimpleBasePlayer(Looper.getMainLooper()) {
        override fun getState(): State = State.Builder()
            .setAvailableCommands(Player.Commands.Builder().add(Player.COMMAND_SET_VIDEO_SURFACE).build())
            .build()
        override fun handleSetVideoOutput(videoOutput: Any): ListenableFuture<*> = Futures.immediateVoidFuture()
        override fun handleClearVideoOutput(videoOutput: Any?): ListenableFuture<*> = Futures.immediateVoidFuture()
    }

    private val song = PlaybackState(
        hasItem = true, mediaId = "spotify:track:one", title = "Notturno sul lago", artist = "Aurora Viola",
        durationMs = 214_000, hasNext = true, hasPrevious = true,
    )

    @Composable private fun Screen(state: PlaybackState = song, lyrics: Lyrics? = null, credits: SpotifyCredits.Credits? = null) = PlayerScreen(
        state = state, positionMs = remember { mutableLongStateOf(82_000) },
        onCollapse = {}, onTogglePlay = {}, onNext = {}, onPrevious = {}, onSeek = {},
        onToggleShuffle = {}, onCycleRepeat = {},
        queue = listOf(QueueEntry(0, "local:one", "Coda persistente", "Artista locale", null, false, true)),
        lyrics = lyrics, lyricsLoading = false, credits = credits, creditsLoading = false,
        onWantCredits = {}, onWantArtist = { _, _ -> }, onPlayQueueItem = {},
        onRemoveQueueItem = {}, onMoveQueueItem = { _, _ -> }, canvas = null,
        devices = MainViewModel.DevicesState(), onOpenDevices = {}, onCloseDevices = {},
        onMorphDrag = {}, onMorphRelease = {}, playerOpen = { true },
        ground = requireNotNull(LocalGlassBackdrop.current),
        artist = null, artistLoading = false, onRefreshDevices = {}, onSelectDevice = {},
        onSetDeviceVolume = { _, _ -> }, onAddToPlaylist = {},
        addToPlaylist = MainViewModel.AddToPlaylistState(), onPickPlaylist = {},
    )

    private fun pass(ms: Long) = repeat((ms / 50).toInt()) { compose.mainClock.advanceTimeBy(50); compose.waitForIdle() }
    private fun named(id: Int) = compose.onNodeWithContentDescription(context.getString(id))

    /** The screen as it is at this frame, through the renderer the project's reference images are made with. */
    @OptIn(ExperimentalRoborazziApi::class)
    private fun picture(): Bitmap {
        val file = File(context.cacheDir, "verse.png")
        captureScreenRoboImage(file.path, RoborazziOptions(taskType = RoborazziTaskType.Record))
        return BitmapFactory.decodeFile(file.path)
    }

    private fun luminance(pixel: Int) =
        (android.graphics.Color.red(pixel) * 3 + android.graphics.Color.green(pixel) * 6 + android.graphics.Color.blue(pixel)) / 10

    // ------------------------------------------------------------------ B-07

    @Test fun anOpenPanelHasThePhoneWithoutTheVerse() {
        val lyrics = Lyrics(listOf(LyricLine(0L, "Una luce attraversa il lago")), synced = true)
        compose.setContent { Host(motion = 0f) { Screen(lyrics = lyrics) } }
        compose.mainClock.autoAdvance = false
        pass(1_000)
        compose.onNodeWithText("Una luce attraversa il lago").assertIsDisplayed()
        for (panel in listOf(R.string.queue, R.string.add_to_playlist)) {
            named(panel).performClick()
            pass(1_000)
            compose.onNodeWithText("Una luce attraversa il lago").assertDoesNotExist()
            named(panel).performClick()
            pass(1_000)
            compose.onNodeWithText("Una luce attraversa il lago").assertIsDisplayed()
        }
    }

    private val long = "E se la notte ci porta lontano dal porto, dalle luci, dalle case addormentate, teniamo gli occhi sul lago"

    /** The capsule on a ground of one colour, whose pixels say where the glass is and where it is not. */
    @Composable private fun Verse(position: androidx.compose.runtime.State<Long>, ground: Color, lyrics: Lyrics) {
        Column(Modifier.fillMaxSize().background(ground).padding(horizontal = 20.dp, vertical = 200.dp)) {
            SungLineCapsule(lyrics, position, isPlaying = false, wanted = true, onPicture = { false }, onOpenLyrics = {},
                modifier = Modifier.testTag("verse"))
        }
    }

    @Test fun theVerseBeginsOnTheGlassWithLargeLetters() {
        val lyrics = Lyrics(listOf(LyricLine(0L, long)), synced = true)
        compose.setContent {
            Host(font = 2f, motion = 0f, dark = false) { Verse(remember { mutableLongStateOf(1_000L) }, Color.Magenta, lyrics) }
        }
        compose.mainClock.autoAdvance = false
        pass(1_000)
        val pane = compose.onNodeWithTag("verse").fetchSemanticsNode().boundsInRoot
        assertTrue("three rows of it: $pane", pane.height > 120f)
        val shot = picture()
        // Where the first letter's box begins. Light glass turns magenta whiter; the shadow outside only darkens it.
        val corner = shot.getPixel((pane.left + 22f).toInt(), (pane.top + 12f).toInt())
        assertTrue("glass under the first letter: ${Integer.toHexString(corner)}", android.graphics.Color.green(corner) > 60)
    }

    // ------------------------------------------------------------------ A-12, A-13, A-20

    private val timed = Lyrics(listOf(LyricLine(0L, "Una luce attraversa il lago")), synced = true)

    /** From a song with timed words to another: the place is kept while the second one's are on their way. */
    @Test fun thePlaceOfTheVerseIsKeptBetweenTwoSongs() {
        val lyrics = mutableStateOf<Lyrics?>(timed)
        val loading = mutableStateOf(false)
        compose.setContent {
            Host {
                Column(Modifier.fillMaxSize()) {
                    SungLineCapsule(lyrics.value, remember { mutableLongStateOf(1_000L) }, isPlaying = false, wanted = true,
                        loading = loading.value, onPicture = { false }, onOpenLyrics = {})
                    Box(Modifier.testTag("title"))
                }
            }
        }
        compose.mainClock.autoAdvance = false
        pass(1_500)
        fun title() = compose.onNodeWithTag("title").fetchSemanticsNode().positionInRoot.y
        val open = title()
        assertTrue("a place: $open", open > 40f)
        fun steady(ms: Long, what: String) = repeat((ms / 50).toInt()) {
            compose.mainClock.advanceTimeBy(50); compose.waitForIdle()
            assertEquals(what, open, title(), 1.5f)
        }
        compose.runOnIdle { lyrics.value = null; loading.value = true }
        steady(2_500, "while the words of the next are looked for")
        compose.runOnIdle { lyrics.value = timed.copy(lines = listOf(LyricLine(0L, "Marea"))); loading.value = false }
        steady(1_000, "when they come")
        // And a song without any gives it back, once.
        compose.runOnIdle { lyrics.value = null; loading.value = true }
        steady(500, "again")
        compose.runOnIdle { loading.value = false }
        pass(1_500)
        assertEquals(0f, title(), 1f)
    }

    /** A solo after a verse of three rows: the place is one row, and not a hole of three. */
    @Test fun aSoloLeavesOneRowAndNotThree() {
        val lyrics = Lyrics(listOf(LyricLine(1_000L, "Una luce"), LyricLine(5_000L, long), LyricLine(9_000L, "")), synced = true)
        val position = mutableLongStateOf(2_000L)
        compose.setContent {
            Host {
                Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
                    SungLineCapsule(lyrics, position, isPlaying = false, wanted = true, onPicture = { false }, onOpenLyrics = {})
                    Box(Modifier.testTag("title"))
                }
            }
        }
        compose.mainClock.autoAdvance = false
        pass(1_500)
        // Where what stands under it begins, which is what a hole is made of.
        fun height() = compose.onNodeWithTag("title").fetchSemanticsNode().positionInRoot.y
        val row = height()
        compose.runOnIdle { position.longValue = 6_000L }
        pass(1_500)
        assertTrue("three rows: ${height()} against $row", height() > row * 1.7f)
        compose.runOnIdle { position.longValue = 10_000L }
        pass(500)
        assertTrue("not at once: the next verse may be there already", height() > row * 1.7f)
        pass(3_500)
        assertEquals("the place of one row", row, height(), 2f)
    }

    /** On a tablet, between two verses: no button without a name. */
    @Test @Config(qualifiers = "it-rIT-w1280dp-h800dp-mdpi") fun betweenTwoVersesThereIsNothingToPress() {
        val lyrics = Lyrics(listOf(LyricLine(0L, "Una luce"), LyricLine(81_000L, ""), LyricLine(200_000L, "Marea")), synced = true)
        compose.setContent {
            Host(motion = 0f) { Box(Modifier.requiredSize(1280.dp, 800.dp)) { Screen(lyrics = lyrics) } }
        }
        compose.mainClock.autoAdvance = false
        pass(3_000)
        val nameless = compose.onAllNodes(androidx.compose.ui.test.hasClickAction()).fetchSemanticsNodes().filter { node ->
            val said = node.config
            androidx.compose.ui.semantics.SemanticsProperties.ContentDescription !in said &&
                said.getOrElse(androidx.compose.ui.semantics.SemanticsProperties.Text) { emptyList() }.none { it.isNotBlank() } &&
                androidx.compose.ui.semantics.SemanticsProperties.StateDescription !in said
        }
        assertEquals("$nameless", 0, nameless.size)
    }

    // ------------------------------------------------------------------ B-13

    @Test fun aLongerVerseWaitsForTheGlass() {
        val lyrics = Lyrics(listOf(LyricLine(1_000L, "Una luce"), LyricLine(5_000L, long), LyricLine(9_000L, "Marea")), synced = true)
        val position = mutableLongStateOf(2_000L)
        compose.setContent { Host { Verse(position, Color.Black, lyrics) } }
        compose.mainClock.autoAdvance = false
        pass(1_500)
        fun pane(): Rect = compose.onNodeWithTag("verse").fetchSemanticsNode().boundsInRoot
        val short = pane().height

        /**
         * Letters on the last three points of the glass or under it, where there is only its rim. The rim is one
         * colour along the whole of the straight side, whatever that colour is; letters stand out of their row.
         */
        fun atTheRim(): Int {
            val shot = picture()
            val glass = pane().bottom.toInt()
            return (glass - 3 until minOf(glass + 90, shot.height)).maxOf { y ->
                val row = (62 until 350).map { x -> luminance(shot.getPixel(x, y)) }.sorted()
                row.last() - row[row.size / 2]
            }
        }
        val rest = atTheRim()
        for (at in listOf(6_000L, 10_000L)) {
            compose.runOnIdle { position.longValue = at }
            compose.waitForIdle()
            repeat(45) { frame ->
                compose.mainClock.advanceTimeByFrame()
                compose.waitForIdle()
                val lit = atTheRim()
                assertTrue("at $at, frame $frame: letters ($lit, $rest at rest) cut by the glass", lit <= rest + 20)
            }
        }
        compose.runOnIdle { position.longValue = 6_000L }
        pass(1_500)
        assertTrue("the glass did grow: $short -> ${pane().height}", pane().height > short + 30f)
        val box = pane()
        val shot = picture()
        var ink = 0
        for (y in box.top.toInt() until box.bottom.toInt()) for (x in 40 until 370) ink = maxOf(ink, luminance(shot.getPixel(x, y)))
        assertTrue("and the words are there at the end: $ink", ink > 180)
    }

    // ------------------------------------------------------------------ B-12

    @Test fun theWaitIsARingRoundPlayAndNotUnderIt() {
        val state = mutableStateOf(song.copy(isPlaying = false, wantsPlay = true))
        compose.setContent { Host(motion = 0f) { Screen(state.value) } }
        compose.mainClock.autoAdvance = false
        pass(1_000)
        val disc = named(R.string.pause).fetchSemanticsNode().boundsInRoot
        val before = picture()
        compose.runOnIdle { state.value = state.value.copy(isBuffering = true) }
        pass(1_000)
        val after = picture()
        fun changed(inside: Boolean): Int {
            var count = 0
            for (y in disc.top.toInt() until disc.bottom.toInt()) for (x in disc.left.toInt() until disc.right.toInt()) {
                val away = kotlin.math.hypot(x + .5f - disc.center.x, y + .5f - disc.center.y)
                if ((away < 28f) == inside && abs(luminance(before.getPixel(x, y)) - luminance(after.getPixel(x, y))) > 12) count++
            }
            return count
        }
        assertEquals("nothing new behind the pause sign", 0, changed(inside = true))
        assertTrue("a ring round it: ${changed(inside = false)}", changed(inside = false) > 80)
        // With animations removed it is a drawing, and it stays one.
        pass(400)
        assertTrue("still", after.sameAs(picture()))
    }

    @Test fun andItTurnsForEverybodyElse() {
        compose.mainClock.autoAdvance = false
        compose.setContent { Host { Box(Modifier.requiredSize(80.dp)) { dev.lelonio.square.ui.components.BufferingRing(Modifier.requiredSize(66.dp), Color.White) } } }
        compose.mainClock.advanceTimeBy(100)
        val first = picture()
        compose.mainClock.advanceTimeBy(300)
        assertTrue(!first.sameAs(picture()))
    }

    // ------------------------------------------------------------------ G2-8

    /** Over a film the discs are dark with the phone in light too: they used to bend the app's page, which is not there. */
    @Test fun theFilmsButtonsAreDarkWithALightPhone() {
        compose.setContent {
            Host(motion = 0f, dark = false) {
                val page = requireNotNull(LocalGlassBackdrop.current)
                Box(Modifier.fillMaxSize().glassBackdropSource(page).background(Color(0xFFF6D5DE)))
                SquareTheme(darkTheme = true, amoled = false, systemBars = false) {
                    FullScreenVideo(player = remember { StillPlayer() }, attachKey = null, state = song.copy(isPlaying = true, wantsPlay = true),
                        positionMs = remember { mutableLongStateOf(82_000) }, onTogglePlay = {}, onNext = {}, onPrevious = {},
                        onSeek = {}, onToggleShuffle = {}, onCycleRepeat = {}, onClose = {})
                }
            }
        }
        compose.mainClock.autoAdvance = false
        pass(600)
        val disc = named(R.string.pause).fetchSemanticsNode().boundsInRoot
        // Beside the sign, half way to the rim.
        val glass = luminance(picture().getPixel((disc.center.x + 27f).toInt(), disc.center.y.toInt()))
        assertTrue("the disc of Pause is $glass", glass < 90)
    }

    // ------------------------------------------------------------------ Info: Artist and Credits

    /** The review saw «Artista» lit over the credits, on a phone in Italian. In the same conditions: the lens goes where it was sent. */
    @Test @Config(qualifiers = "it-rIT-w412dp-h915dp-notnight-xhdpi")
    fun theLensOfTheInfoTabsEndsOverTheCreditsByDay() = theLensGoesToTheCredits(dark = false)

    @Test @Config(qualifiers = "it-rIT-w412dp-h915dp-night-xhdpi")
    fun theLensOfTheInfoTabsEndsOverTheCreditsByNight() = theLensGoesToTheCredits(dark = true)

    private fun theLensGoesToTheCredits(dark: Boolean) {
        val credits = SpotifyCredits.Credits("Notturno sul lago", listOf(
            SpotifyCredits.Role("Interpreti", listOf(SpotifyCredits.Person("Aurora Viola", listOf("main artist"), "spotify:artist:one")))),
            listOf("Etichetta"))
        compose.setContent { Host(dark = dark) { Screen(song.copy(isPlaying = true, wantsPlay = true), credits = credits) } }
        compose.mainClock.autoAdvance = false
        pass(500)
        fun tab(id: Int) = compose.onNode((hasText(context.getString(id)) or hasContentDescription(context.getString(id))) and
            SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
        tab(R.string.info_panel).performClick()
        pass(2_000)
        val artist = tab(R.string.artist).fetchSemanticsNode().boundsInRoot
        compose.onAllNodesWithText(context.getString(R.string.credits)).onFirst().performClick()
        pass(2_300)
        tab(R.string.credits).assertIsSelected()
        val target = tab(R.string.credits).fetchSemanticsNode().boundsInRoot
        val shot = picture()
        // The lens is the lightest thing on the track, on both sides: measured at the foot of the tab, under the letters.
        fun foot(tab: Rect) = luminance(shot.getPixel((tab.left + tab.width * .5f).toInt(), (tab.bottom - tab.height * .1f).toInt()))
        File("build/lettore-2112").mkdirs()
        File("build/lettore-2112/crediti-${if (dark) "scuro" else "chiaro"}.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue("lens over the credits: ${foot(target)} against ${foot(artist)}", foot(target) > foot(artist) + 4)
    }
}
