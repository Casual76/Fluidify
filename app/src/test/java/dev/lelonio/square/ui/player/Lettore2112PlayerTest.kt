// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.player

import android.app.Application
import android.content.Context
import android.os.Looper
import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.lelonio.square.R
import dev.lelonio.square.captureForPixels
import dev.lelonio.square.data.LyricLine
import dev.lelonio.square.data.Lyrics
import dev.lelonio.square.playback.AudioLightFrame
import dev.lelonio.square.ui.MainViewModel
import dev.lelonio.square.ui.theme.SquareTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import androidx.compose.ui.test.assertIsNotDisplayed

/** The player, from the graphic review of 21/12 (LETTORE-21-12.md); each test names its item. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "w1400dp-h1000dp-mdpi")
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class Lettore2112PlayerTest {
    @get:Rule val compose = createComposeRule()
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    /** Nothing in it and nothing playing: enough to hang a picture off. */
    private class StillPlayer : SimpleBasePlayer(Looper.getMainLooper()) {
        override fun getState(): State = State.Builder()
            .setAvailableCommands(Player.Commands.Builder().add(Player.COMMAND_SET_VIDEO_SURFACE).build())
            .build()
        override fun handleSetVideoOutput(videoOutput: Any): ListenableFuture<*> = Futures.immediateVoidFuture()
        override fun handleClearVideoOutput(videoOutput: Any?): ListenableFuture<*> = Futures.immediateVoidFuture()
    }

    @Composable private fun Host(
        width: Int, height: Int, font: Float = 1f, motion: Float = 1f, dark: Boolean = true,
        content: @Composable () -> Unit,
    ) {
        SquareTheme(darkTheme = dark, amoled = false, systemBars = false) {
            val ground = rememberGlassBackdrop()
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalGlassBackdrop provides ground,
                LocalDensity provides Density(density.density, font),
                LocalFluidMotionPolicy provides FluidMotionPolicy(motion),
                LocalAudioLightPreview provides remember { mutableStateOf<AudioLightFrame?>(null) },
            ) {
                Box(Modifier.requiredSize(width.dp, height.dp).testTag("host")) { content() }
            }
        }
    }

    private val song = PlaybackState(
        hasItem = true, mediaId = "spotify:track:one", title = "Notturno sul lago", artist = "Aurora Viola",
        durationMs = 214_000, hasNext = true, hasPrevious = true,
    )

    @Composable private fun Screen(
        state: PlaybackState = song,
        lyrics: Lyrics? = null,
        videoPlayer: Player? = null,
        airPods: dev.lelonio.square.ui.airpods.AirPodsUiBinding? = null,
        liked: Boolean = false,
        onLike: (() -> Unit)? = null,
        onAdd: () -> Unit = {},
        onCreate: (() -> Unit)? = null,
        onLeave: () -> Unit = {},
        onCollapse: () -> Unit = {},
    ) {
        PlayerScreen(
            state = state, positionMs = remember { mutableLongStateOf(82_000) },
            onCollapse = onCollapse, onTogglePlay = {}, onNext = {}, onPrevious = {}, onSeek = {},
            onToggleShuffle = {}, onCycleRepeat = {},
            queue = listOf(QueueEntry(0, "local:one", "Coda persistente", "Artista locale", null, false, true)),
            lyrics = lyrics, lyricsLoading = false, credits = null, creditsLoading = false,
            onWantCredits = {}, onWantArtist = { _, _ -> }, onPlayQueueItem = {},
            onRemoveQueueItem = {}, onMoveQueueItem = { _, _ -> }, canvas = null,
            devices = MainViewModel.DevicesState(), onOpenDevices = {}, onCloseDevices = {},
            onMorphDrag = {}, onMorphRelease = {}, playerOpen = { true },
            ground = requireNotNull(LocalGlassBackdrop.current),
            artist = null, artistLoading = false, onRefreshDevices = {}, onSelectDevice = {},
            onSetDeviceVolume = { _, _ -> }, onAddToPlaylist = onAdd, onLike = onLike, inLikedSongs = liked,
            addToPlaylist = MainViewModel.AddToPlaylistState(trackUri = "spotify:track:one", trackTitle = "Notturno sul lago"), onPickPlaylist = {},
            onCreatePlaylist = onCreate, onLeavePlaylists = onLeave,
            videoOn = videoPlayer != null, videoPlayer = videoPlayer, videoMode = videoPlayer != null,
            airPods = airPods,
        )
    }

    /** Time by hand, with every write in it seen: a state written by an effect wakes nobody until the looper runs. */
    private fun pass(ms: Long) = repeat((ms / 100).toInt()) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }

    private fun named(id: Int) = compose.onNodeWithContentDescription(context.getString(id))
    private fun SemanticsNodeInteraction.box() = fetchSemanticsNode().boundsInRoot

    /** The list of playlists in the player has «New playlist» over it, as the sheet has; and what is on its way when it goes is somebody else's to say (D5). */
    @Test fun aPlaylistIsMadeFromThePlayerToo() {
        var made = 0
        var left = 0
        compose.setContent { Host(360, 780) { Screen(onCreate = { made++ }, onLeave = { left++ }) } }
        compose.waitForIdle()
        named(R.string.add_to_playlist).performClick(); compose.waitForIdle()
        compose.onNodeWithTag("picker-new-playlist").performClick(); compose.waitForIdle()
        assertEquals(1, made)
        assertEquals(0, left)
        compose.onAllNodesWithContentDescription(context.getString(R.string.add_to_playlist)).onFirst().performClick(); compose.waitForIdle()
        assertEquals("closed", 1, left)
    }

    // ------------------------------------------------------------------ G2-10

    @Test fun theSungLineComesAndGoesInARoomOfItsOwn() {
        val position = mutableLongStateOf(0L)
        val lyrics = Lyrics(
            listOf(LyricLine(5_000L, "Una luce"), LyricLine(9_000L, ""), LyricLine(12_000L, "attraversa il lago")),
            synced = true,
        )
        compose.setContent {
            Host(360, 780) {
                Column {
                    Box(Modifier.weight(1f).fillMaxWidth().testTag("cover"))
                    SungLineCapsule(lyrics, position, isPlaying = false, wanted = true, onPicture = { false }, onOpenLyrics = {})
                }
            }
        }
        compose.waitForIdle()
        val rest = compose.onNodeWithTag("cover").box().height
        compose.mainClock.autoAdvance = false
        for (at in listOf(6_000L, 10_000L, 13_000L, 0L)) {
            compose.runOnIdle { position.longValue = at }
            compose.waitForIdle()
            repeat(40) {
                compose.mainClock.advanceTimeByFrame()
                val now = compose.onNodeWithTag("cover").box().height
                assertTrue("cover from $rest to $now at $at ms", abs(now - rest) <= 1f)
            }
        }
    }

    @Test fun lyricsArrivingMakeRoomALittleAtATime() {
        var lyrics by mutableStateOf<Lyrics?>(null)
        compose.setContent {
            Host(360, 780) {
                Column {
                    Box(Modifier.weight(1f).fillMaxWidth().testTag("cover"))
                    SungLineCapsule(lyrics, remember { mutableLongStateOf(6_000L) }, isPlaying = false, wanted = true,
                        onPicture = { false }, onOpenLyrics = {})
                }
            }
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { lyrics = Lyrics(listOf(LyricLine(5_000L, "Una luce")), synced = true) }
        compose.waitForIdle()
        var last = compose.onNodeWithTag("cover").box().height
        val before = last
        repeat(120) {
            compose.mainClock.advanceTimeByFrame()
            val now = compose.onNodeWithTag("cover").box().height
            assertTrue("$last -> $now in one frame", abs(now - last) <= 8f)
            last = now
        }
        assertTrue("room made: $before -> $last", before - last > 40f)
    }

    // ------------------------------------------------------------------ G2-13, G2-14, G2-15, G2-16

    @Test fun aPhoneOnItsSideKeepsPlayWhole() {
        assertEquals(PlayerArrangement.Short, playerArrangement(780.dp, 336.dp, 1f))
        assertEquals("large letters too", PlayerArrangement.Short, playerArrangement(780.dp, 336.dp, 2f))
        assertEquals("half a window too", PlayerArrangement.Short, playerArrangement(400.dp, 390.dp, 1f))
        assertEquals("of a smaller one", PlayerArrangement.Short, playerArrangement(384.dp, 312.dp, 1f))
        assertEquals("and taller than wide", PlayerArrangement.Short, playerArrangement(360.dp, 400.dp, 1f))
        assertEquals(PlayerArrangement.Stacked, playerArrangement(360.dp, 780.dp, 1f))
        assertEquals(PlayerArrangement.Beside, playerArrangement(840.dp, 600.dp, 1f))
        compose.setContent { Host(720, 360, motion = 0f) { Screen() } }
        compose.waitForIdle()
        val cover = compose.onNodeWithTag("player-cover").box()
        val play = named(R.string.play).box()
        val actions = compose.onNodeWithTag("tablet-player-actions").box()
        assertTrue("play $play", play.bottom <= 360f && play.height >= 75f)
        assertTrue("actions $actions", actions.bottom <= 360f && actions.height >= 47f)
        assertTrue("cover $cover beside $play", cover.right < play.left && cover.height > 150f)
        // The queue takes the cover's place, and the controls do not move.
        named(R.string.queue).performClick()
        compose.mainClock.advanceTimeBy(1_000)
        val row = compose.onNodeWithText("Coda persistente").assertIsDisplayed().box()
        assertTrue("queue $row on the cover's side", row.right < play.left)
        assertEquals(play, named(R.string.play).box())
    }

    /**
     * A-2 and A-14: with all there can be over it. The earbuds, the name of the place, the sign of Soloist, a title
     * of sixty letters, and letters of twice the size; in what the system's bars leave of the window.
     */
    @Test fun aLowWindowKeepsPlayWholeWhateverElseThereIs() {
        val binding = dev.lelonio.square.ui.airpods.AirPodsUiBinding(
            mutableStateOf(dev.lelonio.square.ui.airpods.uiFixture()), {}, {})
        val long = song.copy(
            title = "Una luce attraversa il lago mentre la notte scende piano su noi",
            artist = "Aurora Viola, Luma, Orchestra del Lago", explicit = true, source = "Playlist · Sere d'estate in riva al lago",
        )
        var window by mutableStateOf(Triple(780, 312, 1f))
        context.applicationInfo.nativeLibraryDir = context.cacheDir.absolutePath
        dev.lelonio.square.playback.SoloistFront.active.value = true
        try {
            compose.setContent {
                val (width, height, letters) = window
                androidx.compose.runtime.key(window) {
                    Host(width, height, font = letters, motion = 0f) { Screen(long, airPods = binding) }
                }
            }
            val cut = mutableListOf<String>()
            // The last four are N-6 and N-15: a phone of 360 split across, on its side and upright, and one of 320 on
            // its side with the gestures' bar.
            for ((width, height) in listOf(780 to 312, 640 to 312, 520 to 296, 420 to 366, 420 to 390,
                384 to 312, 360 to 354, 360 to 430, 640 to 296)) {
                for (letters in listOf(1f, 1.5f, 2f)) {
                    compose.runOnIdle { window = Triple(width, height, letters) }
                    compose.waitForIdle()
                    val name = "$width×$height at $letters"
                    val host = compose.onNodeWithTag("host").box()
                    // Of a glyph, half a disc from the edge of it: the disc is what has to be whole.
                    val play = named(R.string.play).box()
                    val disc = if (letters >= 1.3f || width < 560) 58f else 76f
                    val foot = play.center.y + disc / 2 - host.top
                    if (play.height <= 0f || foot > height) cut += "$name: Play ends at $foot"
                    val cover = compose.onNodeWithTag("player-cover").box()
                    // In the narrowest it is the cover that goes, and all of it: never a strip, and never Play.
                    val gone = width < 384 && cover.width == 0f
                    if (!gone && (cover.right > play.left - disc / 2 || cover.width < 60f)) cut += "$name: cover $cover, play $play"
                    for (id in listOf(R.string.previous, R.string.next, R.string.shuffle_play, R.string.repeat)) {
                        val control = named(id).box()
                        if (control.left < host.left || control.right > host.right) cut += "$name: ${context.getString(id)} $control"
                    }
                    compose.onNodeWithTag("airpods-capsule-body", useUnmergedTree = true).assertExists()
                }
            }
            assertTrue(cut.joinToString("\n"), cut.isEmpty())
        } finally {
            dev.lelonio.square.playback.SoloistFront.active.value = false
        }
    }

    /** A window a little wider than half a phone's: the five large discs were wider than their side of it. */
    @Test fun inALowWindowABitWiderThanHalfRepeatIsWholeInItsPane() {
        var width by mutableStateOf(559)
        compose.setContent { androidx.compose.runtime.key(width) { Host(width, 360, motion = 0f) { Screen() } } }
        val out = mutableListOf<String>()
        for (wide in listOf(559, 560, 580, 600, 620, 632, 640, 720)) {
            compose.runOnIdle { width = wide }
            compose.waitForIdle()
            // Where it is and how large, and not its bounds, which the pane has already cut.
            val pane = compose.onNodeWithTag("tablet-player-controls").fetchSemanticsNode()
            for (id in listOf(R.string.shuffle_play, R.string.previous, R.string.play, R.string.next, R.string.repeat)) {
                val control = named(id).fetchSemanticsNode()
                val from = control.positionInRoot.x - pane.positionInRoot.x
                if (from < 0f || from + control.size.width > pane.size.width)
                    out += "$wide: ${context.getString(id)} from $from, ${control.size.width} wide, in ${pane.size.width}"
            }
        }
        assertTrue(out.joinToString("\n"), out.isEmpty())
    }

    /** N-1: in a low window the devices' button ends the row, whatever is in the middle, and the name is in its middle. */
    @Test fun inALowWindowTheDevicesEndTheRowAndTheNameIsInTheMiddle() {
        var window by mutableStateOf(780 to 312)
        var soloist by mutableStateOf(false)
        context.applicationInfo.nativeLibraryDir = context.cacheDir.absolutePath
        try {
            compose.setContent {
                val (width, height) = window
                androidx.compose.runtime.key(window, soloist) { Host(width, height, motion = 0f) { Screen(song.copy(source = "Estate")) } }
            }
            for (sign in listOf(false, true)) for (next in listOf(780 to 312, 640 to 312, 420 to 366, 360 to 354)) {
                compose.runOnIdle {
                    dev.lelonio.square.playback.SoloistFront.active.value = sign
                    soloist = sign
                    window = next
                }
                compose.waitForIdle()
                val host = compose.onNodeWithTag("host").box()
                val devices = named(R.string.devices).box()
                assertTrue("$next, Soloist $sign: $devices", host.right - devices.right <= 40f)
                val name = compose.onNodeWithText("Estate", useUnmergedTree = true).box()
                // Between the two buttons, as long as the sign beside it leaves the middle free.
                if (!sign || next.first >= 640) assertEquals("$next, Soloist $sign: $name", host.center.x, name.center.x, 2f)
                assertTrue("$next, Soloist $sign: $name", name.left >= named(R.string.close).box().right && name.right <= devices.left)
            }
        } finally {
            dev.lelonio.square.playback.SoloistFront.active.value = false
        }
    }

    /** A list in half a phone's window has the width of it, and a way back that is not the player's own. */
    @Test fun aQueueInANarrowLowWindowHasRoomAndAWayBack() {
        var collapsed = 0
        compose.setContent { Host(420, 366, motion = 0f) { Screen(onCollapse = { collapsed++ }) } }
        named(R.string.queue).performClick()
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        val row = compose.onNodeWithText("Coda persistente").assertIsDisplayed().box()
        assertTrue("row $row", row.right > 200f)
        named(R.string.play).assertIsNotDisplayed()
        named(R.string.close).performClick()
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        named(R.string.play).assertIsDisplayed()
        assertEquals("the player stays open", 0, collapsed)
    }

    @Test fun openingTheQueueOnATabletMovesTheControlsAndDoesNotThrowThem() {
        compose.setContent { Host(1280, 800) { Screen() } }
        compose.waitForIdle()
        val centred = compose.onNodeWithTag("tablet-player-controls").box().top
        compose.mainClock.autoAdvance = false
        for (open in listOf(true, false)) {
            named(R.string.queue).performClick()
            var last = compose.onNodeWithTag("tablet-player-controls").box().top
            val start = last
            var most = 0f
            repeat(90) {
                compose.mainClock.advanceTimeByFrame()
                val now = compose.onNodeWithTag("tablet-player-controls").box().top
                most = maxOf(most, abs(now - last))
                last = now
            }
            val travel = abs(last - start)
            assertTrue("open=$open: from $start to $last", travel > 60f)
            assertTrue("open=$open: $most points of $travel in one frame", most < travel * 0.35f)
        }
        assertEquals(centred, compose.onNodeWithTag("tablet-player-controls").box().top, 1f)
    }

    @Test fun aClosingPanelFadesInItsOwnColumn() {
        compose.setContent { Host(1280, 800) { Screen() } }
        named(R.string.queue).performClick()
        compose.waitForIdle()
        val column = compose.onNodeWithText("Coda persistente").box().left
        compose.mainClock.autoAdvance = false
        named(R.string.queue).performClick()
        repeat(5) {
            compose.mainClock.advanceTimeByFrame()
            assertEquals(column, compose.onNodeWithText("Coda persistente").box().left, 1f)
        }
    }

    @Test fun theRailIsWholeOnASmallTabletWithTheQueueOpen() {
        val lyrics = Lyrics(listOf(LyricLine(0L, "Una luce attraversa il lago")), synced = true)
        compose.setContent { Host(840, 600, motion = 0f) { Screen(lyrics = lyrics) } }
        named(R.string.queue).performClick()
        compose.mainClock.advanceTimeBy(1_000)
        val rail = compose.onNodeWithTag("tablet-player-actions").box()
        val row = compose.onNodeWithText("Coda persistente").box()
        assertTrue("rail $rail", rail.height >= 47f)
        assertTrue("rail $rail over the queue $row", rail.bottom < row.top)
    }

    @Test fun aVideoSendsTheCoverAwayOnATablet() {
        val video = mutableStateOf(false)
        val player = StillPlayer()
        compose.setContent { Host(1280, 800, motion = 0f) { Screen(videoPlayer = player.takeIf { video.value }) } }
        compose.onNodeWithTag("player-cover").assertIsDisplayed()
        compose.runOnIdle { video.value = true }
        compose.mainClock.advanceTimeBy(1_500)
        compose.waitForIdle()
        compose.onNodeWithTag("player-cover").assertDoesNotExist()
        // And a panel opened beside it does not bring the cover back over the film.
        named(R.string.queue).performClick()
        compose.mainClock.advanceTimeBy(1_500)
        compose.onNodeWithTag("player-cover").assertDoesNotExist()
        compose.runOnIdle { video.value = false }
        compose.mainClock.advanceTimeBy(1_500)
        compose.onNodeWithTag("player-cover").assertIsDisplayed()
    }

    // ------------------------------------------------------------------ G2-37, G2-38

    @Test fun aTitleOnItsWayOutKeepsItsOwnArtist() {
        var state by mutableStateOf(song.copy(explicit = true))
        compose.setContent { Host(400, 800) { Screen(state) } }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.runOnIdle {
            state = song.copy(mediaId = "spotify:track:two", title = "Marea", artist = "Luma",
                artists = listOf(dev.lelonio.square.data.CatalogArtist("Luma", "spotify:artist:luma")))
        }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(64)
        compose.onNodeWithText("Marea").assertExists()
        compose.onNodeWithText("Notturno sul lago").assertExists()
        compose.onNodeWithText("Aurora Viola", useUnmergedTree = true).assertExists()
        assertEquals(1, compose.onAllNodes(hasText("Luma"), useUnmergedTree = true).fetchSemanticsNodes().size)
    }

    @Test fun theArtistsLineSaysWhereItLeadsOnAPhoneToo() {
        val artist = dev.lelonio.square.data.CatalogArtist("Aurora Viola", "spotify:artist:aurora")
        compose.setContent { Host(400, 800) { Screen(song.copy(artists = listOf(artist))) } }
        val line = compose.onNodeWithText("Aurora Viola").fetchSemanticsNode().config
        assertEquals(context.getString(R.string.go_to_artist), line[SemanticsActions.OnClick].label)
        assertEquals(listOf("Aurora Viola"), line[SemanticsActions.CustomActions].map { it.label })
    }

    @Test fun anOpenPanelKeepsItsNameWithTheEarbudsOn() {
        val binding = dev.lelonio.square.ui.airpods.AirPodsUiBinding(
            mutableStateOf(dev.lelonio.square.ui.airpods.uiFixture()), {}, {})
        compose.setContent { Host(400, 800, motion = 0f) { Screen(airPods = binding) } }
        compose.onNodeWithTag("airpods-capsule-body", useUnmergedTree = true).assertExists()
        named(R.string.queue).performClick()
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithText(context.getString(R.string.queued)).assertIsDisplayed()
        compose.onNodeWithTag("airpods-capsule-body", useUnmergedTree = true).assertDoesNotExist()
    }

    // ------------------------------------------------------------------ G2-24

    private fun heart(liked: Boolean, likes: MutableList<String>, picks: MutableList<String>, tablet: Boolean) {
        val size = if (tablet) 1280 to 800 else 400 to 800
        compose.setContent {
            Host(size.first, size.second, motion = 0f) {
                Screen(liked = liked, onLike = { likes += "like" }, onAdd = { picks += "playlists" })
            }
        }
    }

    private fun aPressLikes(tablet: Boolean) {
        val likes = mutableListOf<String>()
        val picks = mutableListOf<String>()
        heart(liked = false, likes, picks, tablet)
        val heart = named(R.string.lettore_like)
        val words = heart.fetchSemanticsNode().config
        assertEquals(context.getString(R.string.lettore_choose_playlists), words[SemanticsActions.OnLongClick].label)
        heart.performClick()
        compose.runOnIdle { assertEquals(listOf("like"), likes); assertTrue(picks.isEmpty()) }
        // Held, it opens the playlists whatever the song.
        heart.performTouchInput { longClick() }
        compose.mainClock.advanceTimeBy(1_000)
        compose.runOnIdle { assertEquals(listOf("like"), likes); assertEquals(listOf("playlists"), picks) }
    }

    private fun aPressOnALikedSongOpensThePlaylists(tablet: Boolean) {
        val likes = mutableListOf<String>()
        val picks = mutableListOf<String>()
        heart(liked = true, likes, picks, tablet)
        val heart = named(R.string.liked_songs)
        assertEquals(context.getString(R.string.lettore_choose_playlists),
            heart.fetchSemanticsNode().config[SemanticsActions.OnClick].label)
        heart.performClick()
        compose.mainClock.advanceTimeBy(1_000)
        compose.runOnIdle { assertTrue(likes.isEmpty()); assertEquals(listOf("playlists"), picks) }
    }

    @Test fun onAPhoneAPressLikesAndAHoldChooses() = aPressLikes(tablet = false)
    @Test fun onATabletAPressLikesAndAHoldChooses() = aPressLikes(tablet = true)
    @Test fun onAPhoneAPressOnALikedSongOpensThePlaylists() = aPressOnALikedSongOpensThePlaylists(tablet = false)
    @Test fun onATabletAPressOnALikedSongOpensThePlaylists() = aPressOnALikedSongOpensThePlaylists(tablet = true)

    // ------------------------------------------------------------------ G2-41, G2-42

    private fun tab(name: String) = compose.onNode(
        (hasText(name) or hasContentDescription(name)) and
            SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab) and
            hasAnyAncestor(hasTestTag("player-panel-tabs")),
    )

    @Test fun noTabIsLitOverAQueueAndTheCoverComesBackWithOnePress() {
        val panel = mutableStateOf(PlayerPanel.LYRICS)
        compose.setContent {
            Host(400, 800, motion = 0f) {
                PlayerPanelSection(panel.value, { panel.value = it }, emptyList(), null, false,
                    remember { mutableStateOf(0L) }, {}, {})
            }
        }
        val names = listOf(R.string.cover, R.string.lyrics, R.string.info_panel).map(context::getString)
        tab(names[1]).assertIsSelected()
        for (other in listOf(PlayerPanel.QUEUE, PlayerPanel.DEVICES, PlayerPanel.ADD_TO_PLAYLIST)) {
            compose.runOnIdle { panel.value = other }
            compose.mainClock.advanceTimeBy(600)
            names.forEach { tab(it).assertIsNotSelected() }
        }
        tab(names[0]).performClick()
        compose.mainClock.advanceTimeBy(600)
        compose.runOnIdle { assertEquals(PlayerPanel.NONE, panel.value) }
        tab(names[0]).assertIsSelected()
    }

    /** Whole on every phone: a tab is as wide on the screen as it was laid out, and the words stay for as long as they can. */
    @Test fun theThreeTabsFitEveryPhone() {
        val font = mutableStateOf(1f)
        val width = mutableStateOf(320)
        val panel = mutableStateOf(PlayerPanel.NONE)
        compose.setContent {
            Host(width.value, 640, font = font.value, motion = 0f) {
                PlayerPanelSection(panel.value, {}, emptyList(), null, false, remember { mutableStateOf(0L) }, {}, {})
            }
        }
        val names = listOf(R.string.cover, R.string.lyrics, R.string.info_panel).map(context::getString)
        for (open in listOf(PlayerPanel.NONE, PlayerPanel.QUEUE)) for (room in listOf(320, 360, 412)) for (scale in listOf(1f, 1.3f, 1.5f, 2f)) {
            compose.runOnIdle { font.value = scale; width.value = room; panel.value = open }
            compose.mainClock.advanceTimeBy(600)
            compose.waitForIdle()
            for (name in names) {
                val node = tab(name).fetchSemanticsNode()
                assertEquals("$name at $room points and $scale", node.size.width.toFloat(), node.boundsInRoot.width, 1f)
                assertTrue("$name at $room points and $scale: ${node.size}", node.size.width >= 40)
            }
        }
        compose.runOnIdle { font.value = 1f; width.value = 320; panel.value = PlayerPanel.NONE }
        for (name in names) compose.onNodeWithText(name).assertIsDisplayed()
    }

    // ------------------------------------------------------------------ G2-8, G2-9, G2-28

    private fun film(closed: () -> Unit = {}, dark: Boolean = true) {
        val player = StillPlayer()
        compose.setContent {
            Host(844, 390, dark = dark) {
                FullScreenVideo(player, null, song.copy(isPlaying = true, wantsPlay = true),
                    remember { mutableLongStateOf(82_000) }, {}, {}, {}, {}, {}, {}, onClose = closed)
            }
        }
    }

    @Test fun aFilmIsWholeOnALongPhone() {
        film()
        val picture = compose.onNodeWithTag("fullscreen-picture").box()
        assertTrue("$picture", picture.height <= 390f && picture.width <= 844f)
        assertEquals("its own shape", 16f / 9f, picture.width / picture.height, 0.01f)
        assertEquals("as large as it goes", 390f, picture.height, 1f)
    }

    @Test fun aFilmCanBeLeft() {
        var closed = 0
        film(closed = { closed++ })
        named(R.string.lettore_video_close).performClick()
        compose.runOnIdle { assertEquals(1, closed) }
        val picture = named(R.string.lettore_video).fetchSemanticsNode().config
        assertEquals(context.getString(R.string.lettore_video_controls), picture[SemanticsActions.OnClick].label)
    }

    @Test fun theControlsStayWhileTalkBackReadsThem() {
        val manager = context.getSystemService(AccessibilityManager::class.java)
        shadowOf(manager).setTouchExplorationEnabled(true)
        try {
            film()
            compose.mainClock.autoAdvance = false
            compose.mainClock.advanceTimeBy(20_000)
            named(R.string.lettore_video_close).assertExists()
        } finally {
            shadowOf(manager).setTouchExplorationEnabled(false)
        }
    }

    @Test fun andLeaveThePictureToEverybodyElse() {
        film()
        named(R.string.lettore_video_close).assertExists()
        compose.mainClock.autoAdvance = false
        pass(8_000)
        named(R.string.lettore_video_close).assertDoesNotExist()
        // A press on the picture brings them back.
        named(R.string.lettore_video).performClick()
        pass(500)
        named(R.string.lettore_video_close).assertExists()
    }

    // ------------------------------------------------------------------ G2-21, G2-22

    private fun queue(size: Int) = (0 until size).map {
        QueueEntry(it, "song-$it", "Brano $it", "Artista", null, queued = false, isCurrent = it == 0, durationMs = 185_000L,
            explicit = it == 1)
    }

    /** N-3: moved by TalkBack, with no finger on it, a row takes the list along. */
    @Test fun aRowMovedUpWithTalkBackStaysOnScreen() {
        val rows = mutableStateOf(queue(40))
        val list = androidx.compose.foundation.lazy.LazyListState(firstVisibleItemIndex = 10)
        val asked = mutableListOf<Pair<Int, Int>>()
        compose.setContent { Host(400, 800, motion = 0f) {
            QueueList(rows.value, {}, {}, listState = list, onMove = { from, to -> asked += from to to })
        } }
        compose.waitForIdle()
        val row = compose.onNode(hasText("Brano 10") and hasClickAction())
        repeat(3) { step ->
            val up = row.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.CustomActions]
                .single { it.label == context.getString(R.string.wf_i13_move_up) }
            compose.runOnIdle { up.action() }
            compose.waitForIdle()
            assertEquals("asked for", 10 - step to 9 - step, asked.last())
            // Before the player has answered, and after.
            row.assertIsDisplayed()
            rows.value = rows.value.toMutableList().apply { add(9 - step, removeAt(10 - step)) }.mapIndexed { index, entry -> entry.copy(index = index) }
            compose.waitForIdle()
            row.assertIsDisplayed()
        }
    }

    /** The common row: with nothing in its menu, it has no menu to hand over. */
    @Test fun aRowWithNoActionsHasNoMenuToOpen() {
        var handed = mutableListOf<Boolean>()
        compose.setContent { Host(400, 300, motion = 0f) {
            for (actions in listOf(null, { listOf(dev.antigravity.fluidengine.ui.fluid.FluidContextAction("Radio") {}) })) {
                dev.lelonio.square.ui.components.TrackRow("Notturno sul lago", "Aurora Viola", null, onClick = {}, actions = actions,
                    trailing = { open -> androidx.compose.runtime.SideEffect { handed += open != null } })
            }
        } }
        compose.waitForIdle()
        assertEquals(setOf(false, true), handed.toSet())
        assertEquals(false, handed.first())
    }

    @Test fun aRowIsLiftedByItsHandleAndTheQueueHearsOfOneMove() {
        val rows = mutableStateOf(queue(6))
        val moves = mutableListOf<Pair<Int, Int>>()
        compose.setContent {
            Host(400, 800, motion = 0f) {
                QueueList(rows.value, {}, {}, onMove = { from, to ->
                    moves += from to to
                    val next = rows.value.toMutableList().apply { add(to, removeAt(from)) }
                    rows.value = next.mapIndexed { index, entry -> entry.copy(index = index) }
                })
            }
        }
        val grips = compose.onAllNodes(hasContentDescription(context.getString(R.string.reorder)), useUnmergedTree = true)
        assertEquals("none on the song that is playing", 5, grips.fetchSemanticsNodes().size)
        val first = grips[0].box().center
        val step = grips[1].box().center.y - first.y
        compose.onRoot().performTouchInput { down(first); moveBy(Offset(0f, step * 2.2f), delayMillis = 60) }
        compose.waitForIdle()
        compose.runOnIdle { assertTrue("nothing asked with the row in the hand: $moves", moves.isEmpty()) }
        compose.onRoot().performTouchInput { up() }
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(1, moves.size)
            assertEquals(1, moves.single().first)
            assertTrue("past at least one row: $moves", moves.single().second > 1)
        }
        // Above the song that is playing there is no place to go.
        compose.onRoot().performTouchInput { down(first); moveBy(Offset(0f, -step * 3f), delayMillis = 60); up() }
        compose.waitForIdle()
        compose.runOnIdle { assertEquals("Brano 0", rows.value.first().title) }
    }

    /** A finger that goes down and moves with the frames, as on a phone: the list is drawn again between two steps. */
    private fun drag(from: Offset, by: Float, steps: Int) {
        compose.onRoot().performTouchInput { down(from) }
        repeat(steps) {
            compose.onRoot().performTouchInput { moveBy(Offset(0f, by / steps), delayMillis = 16) }
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
        }
    }

    /** B-2: up a long queue in one go, with the list scrolling under the finger. */
    @Test fun aRowGoesUpPastTheFirstOneOnScreen() {
        val moves = mutableListOf<Pair<Int, Int>>()
        val list = androidx.compose.foundation.lazy.LazyListState(firstVisibleItemIndex = 20)
        compose.setContent {
            Host(400, 800, motion = 0f) { QueueList(queue(40), {}, {}, onMove = { a, b -> moves += a to b }, listState = list) }
        }
        val grips = compose.onAllNodes(hasContentDescription(context.getString(R.string.reorder)), useUnmergedTree = true)
        val from = grips[3].box().center
        compose.mainClock.autoAdvance = false
        drag(from, -(from.y - 4f), steps = 20)
        // Held at the edge: the list comes down under it.
        pass(2_000)
        compose.runOnIdle {
            assertTrue("lost with the finger down: $moves", moves.isEmpty())
            assertTrue("the list has scrolled: ${list.firstVisibleItemIndex}", list.firstVisibleItemIndex < 15)
        }
        compose.onRoot().performTouchInput { up() }
        pass(500)
        compose.runOnIdle {
            assertEquals(1, moves.size)
            assertTrue("from the twenties to near the top: $moves", moves.single().first in 21..25 && moves.single().second < 15)
        }
    }

    /** B-2 the other way: the first row on screen, taken down, does not run away with the list. */
    @Test fun theFirstRowOnScreenStaysUnderTheFinger() {
        val moves = mutableListOf<Pair<Int, Int>>()
        val list = androidx.compose.foundation.lazy.LazyListState(firstVisibleItemIndex = 10)
        compose.setContent {
            Host(400, 800, motion = 0f) { QueueList(queue(40), {}, {}, onMove = { a, b -> moves += a to b }, listState = list) }
        }
        val grips = compose.onAllNodes(hasContentDescription(context.getString(R.string.reorder)), useUnmergedTree = true)
        val from = grips[0].box().center
        val step = grips[1].box().center.y - from.y
        compose.mainClock.autoAdvance = false
        drag(from, step * 2.2f, steps = 12)
        compose.onRoot().performTouchInput { up() }
        pass(500)
        // The list may have scrolled a little, the finger having started at its edge: what counts is that the
        // row is two or three below the top, where it was let go.
        val to = moves.singleOrNull()?.second ?: 10
        assertTrue("put down at $to, with ${list.firstVisibleItemIndex} at the top: $moves", to - list.firstVisibleItemIndex in 1..3)
    }

    @Test fun theQueuesRowSaysWhatThePlaylistsDoes() {
        compose.setContent { Host(400, 800, motion = 0f) { QueueList(queue(3), {}, {}, playing = true) } }
        // Length, the explicit mark, and the song that is playing told in words as well.
        val second = compose.onNode(hasText("Brano 1") and hasClickAction()).fetchSemanticsNode().config
        assertTrue(second[SemanticsProperties.Text].toString(), second[SemanticsProperties.Text].any { it.text == "Artista · 3:05" })
        assertTrue(second[SemanticsProperties.ContentDescription].contains(context.getString(R.string.explicit_content)))
        val playing = compose.onNode(hasText("Brano 0") and hasClickAction()).fetchSemanticsNode().config
        assertTrue(playing[SemanticsProperties.StateDescription].startsWith(context.getString(R.string.now_playing)))
        assertFalse(second[SemanticsProperties.StateDescription].startsWith(context.getString(R.string.now_playing)))
    }

    /** With no connection a song that is not on the phone looks it, says it, and does not pretend to start. */
    @Test fun aQueueWithNoConnectionSaysWhatItCannotPlay() {
        val rows = queue(3) + QueueEntry(3, "local:three", "Brano 3", "Artista", null, queued = false, isCurrent = false)
        val played = mutableListOf<Int>()
        val here = rows[1].uri
        compose.setContent {
            CompositionLocalProvider(
                LocalQueueOffline provides true,
                LocalQueueDownloads provides { uri ->
                    if (uri == here) dev.lelonio.square.data.DownloadState.Done else dev.lelonio.square.data.DownloadState.None
                },
            ) { Host(400, 800, motion = 0f) { QueueList(rows, { played += it }, {}, playing = true) } }
        }
        val offline = context.getString(R.string.lettore_not_offline)
        fun row(number: Int) = compose.onNode(hasText("Brano $number") and hasClickAction())
        fun said(number: Int) = row(number).fetchSemanticsNode().config[SemanticsProperties.StateDescription]
        assertFalse("the one playing", offline in said(0))
        assertFalse("on the phone", offline in said(1))
        assertTrue("neither", offline in said(2))
        assertFalse("the phone's own", offline in said(3))
        for (number in 1..3) row(number).performClick()
        compose.waitForIdle()
        assertEquals(listOf(1, 3), played)
        // Pressed, it says why, and not only when it is held (D-4).
        assertEquals(context.getString(R.string.track_not_on_phone), org.robolectric.shadows.ShadowToast.getTextOfLatestToast())
    }

    // ------------------------------------------------------------------ dopo l'unione: la coda ferma, l'attesa

    /** Soloist in front, with or without its channel, as the player hears of it. */
    private fun soloist(reconnecting: Boolean, test: (say: (Boolean) -> Unit) -> Unit) {
        context.applicationInfo.nativeLibraryDir = context.cacheDir.resolve("fixture-native").absolutePath
        val engine = dev.lelonio.square.playback.soloist.Soloist.get(context).engine
        val status = org.robolectric.util.ReflectionHelpers.getField<
            kotlinx.coroutines.flow.MutableStateFlow<dev.lelonio.square.playback.soloist.SoloistStatus>>(engine, "_status")
        val before = status.value
        dev.lelonio.square.playback.SoloistFront.active.value = true
        status.value = before.copy(reconnecting = reconnecting)
        try { test { status.value = before.copy(reconnecting = it) } } finally {
            status.value = before
            dev.lelonio.square.playback.SoloistFront.active.value = false
        }
    }

    /** While Soloist is reconnecting no song can be taken out or moved (R-7): seen, said, and never sent. */
    @Test fun aQueueThatCannotBeChangedLooksItAndSaysIt() = soloist(reconnecting = false) { say ->
        val removed = mutableListOf<Int>()
        val moved = mutableListOf<Pair<Int, Int>>()
        val played = mutableListOf<Int>()
        compose.setContent { Host(400, 800, motion = 0f) {
            Box(Modifier.background(Color(0xFF101010))) {
                QueueList(queue(5), { played += it }, { removed += it }, onMove = { a, b -> moved += a to b })
            }
        } }
        compose.waitForIdle()
        val why = context.getString(R.string.soloist_controls_reconnecting)
        val outs = compose.onAllNodes(hasContentDescription(context.getString(R.string.remove_from_queue)))
        val grips = compose.onAllNodes(hasContentDescription(context.getString(R.string.reorder)))
        fun ink(node: SemanticsNodeInteraction): Float {
            val box = node.box()
            val file = java.io.File("build/lettore-2112/coda-ferma.png").apply { parentFile?.mkdirs() }
            compose.onRoot().captureForPixels(file.path)
            val picture = android.graphics.BitmapFactory.decodeFile(file.path)
            val lights = (box.left.toInt() + 12 until box.right.toInt() - 12).flatMap { x ->
                (box.top.toInt() + 12 until box.bottom.toInt() - 12).map { y ->
                    androidx.core.graphics.ColorUtils.calculateLuminance(picture.getPixel(x, y)).toFloat() } }
            return lights.max() - lights.min()
        }
        fun row(number: Int) = compose.onNode(hasText("Brano $number") and hasClickAction())
        fun actions(number: Int) = row(number).fetchSemanticsNode().config
            .getOrElse(SemanticsActions.CustomActions) { emptyList() }.map { it.label }
        val live = ink(outs[1]) to ink(grips[1])
        assertEquals(2, actions(2).size)

        compose.runOnIdle { say(true) }
        compose.waitForIdle()
        for (node in listOf(outs[1], grips[1])) {
            val config = node.fetchSemanticsNode().config
            assertTrue("$config", config.contains(SemanticsProperties.Disabled))
            assertEquals(why, config[SemanticsProperties.StateDescription])
        }
        assertEquals("nothing to move with", emptyList<String>(), actions(2))
        val off = ink(outs[1]) to ink(grips[1])
        assertTrue("off is seen: $live and $off", off.first < live.first * 0.6f && off.second < live.second * 0.6f)
        compose.onRoot().performTouchInput { down(outs[1].box().center); up() }
        val from = grips[1].box().center
        compose.onRoot().performTouchInput { down(from); moveBy(Offset(0f, 160f), delayMillis = 60); up() }
        compose.waitForIdle()
        assertEquals("not taken out", emptyList<Int>(), removed)
        assertEquals("not moved", emptyList<Pair<Int, Int>>(), moved)
        row(3).performClick()
        assertEquals("choosing goes on as before", listOf(3), played)

        compose.runOnIdle { say(false) }
        compose.waitForIdle()
        assertEquals(2, actions(2).size)
        outs[1].performClick()
        assertEquals(listOf(2), removed)
    }

    /**
     * The channel goes with a row in somebody's hand: it goes back to its place, nothing is sent and nothing is played,
     * whether the finger was moving, had not moved yet, or let go after the channel had come back.
     */
    @Test fun aRowInTheHandGoesBackWhenTheQueueCanNoLongerBeChanged() = soloist(reconnecting = false) { say ->
        val moved = mutableListOf<Pair<Int, Int>>()
        val others = mutableListOf<Int>()
        compose.setContent { Host(400, 800) {
            QueueList(queue(10), { others += it }, { others += it }, onMove = { a, b -> moved += a to b })
        } }
        compose.waitForIdle()
        fun order() = (1..6).sortedBy { compose.onNodeWithText("Brano $it", useUnmergedTree = true).box().top }
        fun grip() = compose.onAllNodes(hasContentDescription(context.getString(R.string.reorder)))[2].box().center
        for ((name, moves, back) in listOf(Triple("moving", 6, false), Triple("still", 0, false), Triple("back at once", 6, true))) {
            val from = grip()
            compose.onRoot().performTouchInput { down(from) }
            compose.onRoot().performTouchInput { repeat(moves) { moveBy(Offset(0f, 22f), delayMillis = 16) } }
            compose.waitForIdle()
            compose.runOnIdle { say(true) }
            compose.waitForIdle()
            if (back) compose.runOnIdle { say(false) }
            compose.waitForIdle()
            compose.onRoot().performTouchInput { repeat(moves / 2) { moveBy(Offset(0f, 22f), delayMillis = 16) }; up() }
            compose.waitForIdle()
            assertEquals("$name: every row in its place", (1..6).toList(), order())
            assertEquals("$name: nothing sent", emptyList<Pair<Int, Int>>(), moved)
            assertEquals("$name: nothing played or taken out", emptyList<Int>(), others)
            compose.runOnIdle { say(false) }
            compose.waitForIdle()
        }
        val from = grip()
        compose.onRoot().performTouchInput { down(from); repeat(6) { moveBy(Offset(0f, 22f), delayMillis = 16) }; up() }
        compose.waitForIdle()
        assertEquals("and the next one is moved as ever", 1, moved.size)
    }

    /** What the music is waited for; or, with the wait [over], what had not come. */
    private fun waits(missing: dev.lelonio.square.playback.NetworkWait.Missing?, over: Boolean = false) {
        compose.runOnIdle {
            if (over) dev.lelonio.square.playback.NetworkWait.set(null, dev.lelonio.square.playback.NetworkWait.Ended(song.mediaId, missing!!))
            else dev.lelonio.square.playback.NetworkWait.set(missing)
        }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(600)
        compose.waitForIdle()
    }

    /** B-20: between the two times that stand still, and never over them; under them where the letters are too large. */
    @Test fun theScrubberSaysWhatTheMusicWaitsFor() {
        val font = mutableStateOf(1f)
        compose.setContent { Host(330, 200, font.value, motion = 0f) {
            Box(Modifier.fillMaxWidth().height(200.dp).background(Color(0xFF101010))) {
                PlaybackScrubber(remember { mutableLongStateOf(82_000) }, 214_000, {}, Modifier.testTag("bar"))
            }
        } }
        compose.waitForIdle()
        fun picture(name: String): android.graphics.Bitmap {
            val path = "build/lettore-2112/attesa-$name.png"
            java.io.File(path).parentFile?.mkdirs()
            compose.onNodeWithTag("host").captureForPixels(path)
            return android.graphics.BitmapFactory.decodeFile(path)
        }
        try {
            for (size in listOf(1f, 1.3f, 2f)) {
                compose.runOnIdle { font.value = size }
                compose.waitForIdle()
                val bar = compose.onNodeWithTag("bar").box()
                val rest = picture("$size-senza")
                // The columns with something of the two times in them, on the line under the bar.
                val line = (bar.bottom - 9f * size).toInt() until bar.bottom.toInt()
                val times = (0 until rest.width).filter { x -> line.any { y -> androidx.core.graphics.ColorUtils.calculateLuminance(rest.getPixel(x, y)) > 0.1 } }
                assertTrue("the two times are there: $times", times.size > 20)
                for ((over, missing, id) in listOf(
                    Triple(false, dev.lelonio.square.playback.NetworkWait.Missing.NETWORK, R.string.rete_in_attesa),
                    Triple(false, dev.lelonio.square.playback.NetworkWait.Missing.SONG, R.string.rete_brano_riprovo),
                    // And why it is not waited for any more, in the same place.
                    Triple(true, dev.lelonio.square.playback.NetworkWait.Missing.NETWORK, R.string.rete_non_tornata),
                    Triple(true, dev.lelonio.square.playback.NetworkWait.Missing.SONG, R.string.rete_brano_non_caricato))) {
                    waits(missing, over)
                    val words = compose.onNodeWithText(context.getString(id))
                    words.assertIsDisplayed()
                    assertTrue("TalkBack is told by itself", words.fetchSemanticsNode().config.contains(SemanticsProperties.LiveRegion))
                    val place = words.box()
                    val waiting = picture("$size-$missing-$over")
                    if (place.top >= bar.bottom - 0.5f) assertTrue("room for all of it: $place", place.left >= 0f && place.right <= 330f)
                    else {
                        val clear = times.filter { it < bar.center.x }.max() + 6 to times.filter { it > bar.center.x }.min() - 6
                        assertTrue("$size $missing: $place between $clear", place.left >= clear.first && place.right <= clear.second)
                    }
                    // The words and the times have a soft shadow, and the last shade of one may reach the other.
                    for (y in 0 until bar.bottom.toInt()) for (x in times) for (part in listOf(16, 8, 0)) {
                        fun android.graphics.Bitmap.level() = (getPixel(x, y) shr part and 255).toFloat()
                        assertEquals("$size $missing: over the times or the bar at $x,$y", rest.level(), waiting.level(), 6f)
                    }
                    assertEquals("the bar has not moved", bar, compose.onNodeWithTag("bar").box())
                    if (size == 1f) assertTrue("no line of its own with letters as they are: $place", place.bottom <= bar.bottom + 0.5f)
                }
                waits(null)
                compose.onNodeWithText(context.getString(R.string.rete_brano_non_caricato)).assertDoesNotExist()
            }
        } finally { dev.lelonio.square.playback.NetworkWait.set(null) }
    }

    /**
     * TalkBack is told by itself how a wait has ended when it ends, in the player and in the bar. Not by a player opened on
     * it later: it may be there for hours, and is read there like everything else.
     */
    @Test fun howAWaitEndedIsToldOnce() {
        val opened = mutableStateOf(0)
        val small = mutableStateOf(false)
        compose.setContent { Host(360, 200, motion = 0f) { androidx.compose.runtime.key(opened.value) {
            val position = remember { mutableLongStateOf(82_000) }
            if (small.value) FloatingMiniPlayer(state = song, positionMs = position, onClick = {}, onTogglePlay = {}, onNext = {},
                onPrevious = {}, onSeek = {})
            else PlaybackScrubber(position, 214_000, {})
        } } }
        fun told(id: Int) = compose.onNodeWithText(context.getString(id), useUnmergedTree = true).fetchSemanticsNode()
            .config.contains(SemanticsProperties.LiveRegion)
        try {
            for (bar in listOf(false, true)) {
                compose.runOnIdle { small.value = bar }
                waits(null)
                waits(dev.lelonio.square.playback.NetworkWait.Missing.NETWORK)
                assertTrue("bar $bar: what it waits for", told(R.string.rete_in_attesa))
                waits(dev.lelonio.square.playback.NetworkWait.Missing.NETWORK, over = true)
                assertTrue("bar $bar: when it ends", told(R.string.rete_non_tornata))
                compose.runOnIdle { opened.value++ }
                compose.waitForIdle()
                assertFalse("bar $bar: opened on it", told(R.string.rete_non_tornata))
                waits(null)
                waits(dev.lelonio.square.playback.NetworkWait.Missing.NETWORK, over = true)
                assertTrue("bar $bar: and the next time it ends", told(R.string.rete_non_tornata))
            }
        } finally { dev.lelonio.square.playback.NetworkWait.set(null) }
    }

    /** B-20: in the bar at the bottom, in the place of the artist; the name of another device comes first. */
    @Test fun theSmallPlayerSaysWhatTheMusicWaitsFor() {
        val on = mutableStateOf<String?>(null)
        compose.setContent { Host(360, 200, motion = 0f) {
            FloatingMiniPlayer(state = song, positionMs = remember { mutableLongStateOf(82_000) }, playingOn = on.value,
                onClick = {}, onTogglePlay = {}, onNext = {}, onPrevious = {}, onSeek = {})
        } }
        compose.waitForIdle()
        try {
            compose.onNodeWithText("Aurora Viola", substring = true, useUnmergedTree = true).assertIsDisplayed()
            waits(dev.lelonio.square.playback.NetworkWait.Missing.NETWORK)
            compose.onNodeWithText(context.getString(R.string.rete_in_attesa), useUnmergedTree = true).assertIsDisplayed()
            compose.onNodeWithText("Aurora Viola", useUnmergedTree = true).assertDoesNotExist()
            waits(dev.lelonio.square.playback.NetworkWait.Missing.NETWORK, over = true)
            compose.onNodeWithText(context.getString(R.string.rete_non_tornata), useUnmergedTree = true).assertIsDisplayed()
            compose.onNodeWithText("Aurora Viola", useUnmergedTree = true).assertDoesNotExist()
            waits(dev.lelonio.square.playback.NetworkWait.Missing.SONG, over = true)
            compose.onNodeWithText(context.getString(R.string.rete_brano_non_caricato), useUnmergedTree = true).assertIsDisplayed()
            compose.runOnIdle { on.value = "PC" }
            compose.waitForIdle()
            compose.onNodeWithText("PC", useUnmergedTree = true).assertIsDisplayed()
            compose.onNodeWithText(context.getString(R.string.rete_brano_non_caricato), useUnmergedTree = true).assertDoesNotExist()
        } finally { dev.lelonio.square.playback.NetworkWait.set(null) }
    }

    // ------------------------------------------------------------------ G2-33

    @Test fun theVolumeIsAskedOnceAndStaysWhereItWasLeft() {
        val raw = mutableStateOf(26_214) // 40%
        val asked = mutableListOf<Int>()
        compose.setContent { Host(360, 200, motion = 0f) { DeviceVolume(raw.value, onSetVolume = { asked += it }) } }
        val slider = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
        fun shown() = slider.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current
        val box = slider.box()
        compose.mainClock.autoAdvance = false
        compose.onRoot().performTouchInput {
            down(Offset(box.left + box.width * 0.4f, box.center.y))
            repeat(6) { moveBy(Offset(box.width * 0.05f, 0f), delayMillis = 16) }
        }
        pass(1_500) // TalkBack hears the value when the finger rests
        assertTrue("nothing over the network with the finger down: $asked", asked.isEmpty())
        val left = shown()
        assertTrue("the slider followed the finger: $left", left > 0.5f)
        compose.onRoot().performTouchInput { up() }
        pass(1_500)
        assertEquals(1, asked.size)
        assertEquals("still there, before the device has answered", left, shown(), 0.03f)
        compose.runOnIdle { raw.value = asked.single() }
        pass(1_500)
        assertEquals(left, shown(), 0.03f)
        // Asked for something the device never does: back to what it says.
        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(0.1f) }
        pass(1_500)
        assertEquals(0.1f, shown(), 0.03f)
        pass(8_000)
        assertEquals(left, shown(), 0.03f)
    }

    private fun levelOf(slider: SemanticsNodeInteraction) =
        slider.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current

    /** B-9: up, and at once back to where it was. And a device that refuses gets its own level back at once. */
    @Test fun theVolumeGoesStraightBackDownAndARefusalPutsItBack() {
        val raw = mutableStateOf(0)
        val refusals = mutableStateOf(0)
        val asked = mutableListOf<Int>()
        compose.setContent { Host(360, 200, motion = 0f) { DeviceVolume(raw.value, refusals.value) { asked += it } } }
        val slider = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
        compose.mainClock.autoAdvance = false
        fun ask(level: Float) { slider.performSemanticsAction(SemanticsActions.SetProgress) { it(level) }; pass(300) }
        ask(0.7f)
        ask(0f)
        assertEquals("both asked: $asked", 2, asked.size)
        assertEquals(0, asked.last())
        // The answer to the first, after the second was asked.
        compose.runOnIdle { raw.value = asked.first() }
        pass(300)
        assertEquals("it does not jump up again", 0f, levelOf(slider), 0.01f)
        compose.runOnIdle { raw.value = 0 }
        pass(300)
        ask(0.6f)
        assertEquals(0.6f, levelOf(slider), 0.02f)
        compose.runOnIdle { refusals.value++ }
        pass(300)
        assertEquals("refused", 0f, levelOf(slider), 0.01f)
    }

    /** B-8: the music goes to another speaker with a finger on the volume of the first. */
    @Test fun aLevelIsForTheDeviceTheFingerWasOn() {
        fun device(id: String, active: Boolean, phone: Boolean = false) =
            MainViewModel.SpotifyDevice(id, id, "Speaker", isActive = active, volume = 13_107, isThisPhone = phone)
        val state = mutableStateOf(MainViewModel.DevicesState(devices = listOf(
            device("phone", false, phone = true), device("pc", true), device("box", false))))
        val asked = mutableListOf<Pair<String, Int>>()
        compose.setContent {
            Host(400, 800, motion = 0f) { DeviceList(state.value, {}, {}, onSetVolume = { id, level -> asked += id to level }) }
        }
        compose.mainClock.autoAdvance = false
        val box = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)).box()
        compose.onRoot().performTouchInput {
            down(Offset(box.left + box.width * 0.2f, box.center.y))
            repeat(8) { moveBy(Offset(box.width * 0.08f, 0f), delayMillis = 16) }
        }
        pass(200)
        compose.runOnIdle {
            state.value = state.value.copy(devices = listOf(
                device("phone", false, phone = true), device("pc", false), device("box", true)))
        }
        pass(300)
        compose.onRoot().performTouchInput { repeat(3) { moveBy(Offset(box.width * 0.02f, 0f), delayMillis = 16) }; up() }
        pass(500)
        assertTrue("$asked", asked.none { it.first == "box" })
    }

    // ------------------------------------------------------------------ G2-46

    @Test fun theTabletsQueueGoesHomeWithTheSongAndNotWithTheClock() {
        val rows = mutableStateOf(queue(40))
        compose.setContent {
            Host(600, 850, motion = 0f) {
                PanelExtension(null, false, remember { mutableLongStateOf(0L) }, false, {}, rows.value, {}, {}, { _, _ -> })
            }
        }
        val list = compose.onNode(hasScrollToIndexAction())
        list.performScrollToIndex(12)
        compose.mainClock.advanceTimeBy(30_000)
        compose.waitForIdle()
        assertTrue("left alone", compose.onAllNodes(hasText("Brano 0")).fetchSemanticsNodes().isEmpty())
        compose.runOnIdle { rows.value = rows.value.drop(1).mapIndexed { i, row -> row.copy(index = i, isCurrent = i == 0) } }
        compose.mainClock.advanceTimeBy(2_000)
        compose.waitForIdle()
        compose.onNode(hasText("Brano 1") and hasClickAction()).assertIsDisplayed()
    }

    // ------------------------------------------------------------------ G2-23, G2-40, G2-47, G2-52

    @Test fun theBeamsOfTheAuraComeBackToWhereTheyStarted() {
        for (beam in 0..1) assertEquals("beam $beam", beamOffset(beam, 0f), beamOffset(beam, (2 * Math.PI).toFloat()), 0.001f)
    }

    @Test fun aSongPlayingElsewhereNeverGoesPastItsEnd() {
        val remote = dev.lelonio.square.data.RemotePlayback(
            deviceId = "pc", deviceName = "PC", uri = "spotify:track:one", title = "Marea", artist = "Luma", album = "",
            coverUri = "", contextUri = "", positionMs = 9_000, durationMs = 10_000, playing = true, shuffle = false,
            repeatContext = false, repeatTrack = false,
        )
        lateinit var position: androidx.compose.runtime.State<Long>
        compose.mainClock.autoAdvance = false
        compose.setContent { position = rememberRemotePositionMs(remote) }
        compose.mainClock.advanceTimeBy(500)
        assertTrue("${position.value}", position.value in 9_000L..10_000L)
        compose.mainClock.advanceTimeBy(5_000)
        assertEquals(10_000L, position.value)
    }

    @Test fun thePillSaysExplicitAsTheListsDo() {
        compose.setContent {
            Host(360, 80, motion = 0f) {
                FloatingMiniPlayer(song.copy(explicit = true), remember { mutableLongStateOf(0) }, onClick = {},
                    onTogglePlay = {}, onNext = {}, onPrevious = {}, onSeek = {})
            }
        }
        assertEquals(1, compose.onAllNodes(hasContentDescription(context.getString(R.string.explicit_content)),
            useUnmergedTree = true).fetchSemanticsNodes().size)
    }
}
