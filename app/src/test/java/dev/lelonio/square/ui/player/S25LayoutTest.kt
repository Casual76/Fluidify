// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.player

import android.app.Application
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyColumn
import dev.lelonio.square.playback.AudioEffects
import dev.lelonio.square.playback.SoloistFront
import dev.lelonio.square.playback.soloist.Soloist
import dev.lelonio.square.playback.soloist.SoloistStatus
import dev.lelonio.square.playback.AudioLightFrame
import kotlinx.coroutines.flow.MutableStateFlow
import org.robolectric.util.ReflectionHelpers
import dev.antigravity.fluidengine.ui.fluid.activity.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.*
import dev.lelonio.square.R
import dev.lelonio.square.ui.MainViewModel
import dev.lelonio.square.ui.airpods.AirPodsUiBinding
import dev.lelonio.square.ui.airpods.uiFixture
import dev.lelonio.square.ui.canRemovePlaylistTrack
import dev.lelonio.square.ui.playlistOwnedBy
import dev.lelonio.square.ui.theme.SquareTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [36], qualifiers = "hi-w1100dp-h800dp-mdpi")
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class S25LayoutTest {
    @get:Rule val compose = createComposeRule()

    @Test fun fullPlayerSeparatesSourceAirPodsAndBothRealBadges() = player()
    @Test fun coverMovesSmoothlyInBothDirectionsWithPlayerVisible() = player(testCapsule = true)
    @Test fun badgesNeverOverlapInEitherDirection() = player(testSwap = true)

    private fun player(testCapsule: Boolean = false, testSwap: Boolean = false) {
        val width = mutableStateOf(320)
        val headphones = mutableStateOf(true)
        val name = mutableStateOf("Playlist · Daily Mix 3")
        val budsState = mutableStateOf(uiFixture())
        val binding = AirPodsUiBinding(budsState, {}, {})
        val context = RuntimeEnvironment.getApplication()
        // Robolectric leaves this Android path unset. No native process is started.
        context.applicationInfo.nativeLibraryDir = context.cacheDir.absolutePath
        val status = ReflectionHelpers.getField<MutableStateFlow<SoloistStatus>>(Soloist.get(context).engine, "_status")
        val original = status.value
        val front = SoloistFront.active.value
        val karaoke = AudioEffects.karaoke.value
        try {
            status.value = SoloistStatus(running = true, codec = "flac")
            val motion = mutableStateOf(0f)
            compose.setContent {
                val ground = rememberGlassBackdrop()
                SquareTheme(darkTheme = true, amoled = false, systemBars = false) {
                    CompositionLocalProvider(LocalGlassBackdrop provides ground,
                        LocalAudioLightPreview provides remember { mutableStateOf<AudioLightFrame?>(null) },
                        LocalFluidMotionPolicy provides FluidMotionPolicy(motion.value)) {
                        Box(Modifier.requiredSize(width.value.dp, 760.dp)) {
                            PlayerScreen(
                                state = PlaybackState(hasItem = true, title = "Notturno sul lago", artist = "Aurora Viola",
                                    contextUri = "spotify:playlist:mix", source = name.value, durationMs = 214000, hasNext = true, hasPrevious = true),
                                positionMs = remember { mutableLongStateOf(82000) },
                                onCollapse = {}, onTogglePlay = {}, onNext = {}, onPrevious = {}, onSeek = {},
                                onToggleShuffle = {}, onCycleRepeat = {},
                                queue = listOf(QueueEntry(0, "local:fixture", "Coda persistente", "Artista locale", null, false, true)),
                                lyrics = null,
                                lyricsLoading = false, credits = null, creditsLoading = false,
                                onWantCredits = {}, onWantArtist = { _, _ -> }, onPlayQueueItem = {},
                                onRemoveQueueItem = {}, onMoveQueueItem = { _, _ -> }, canvas = null,
                                devices = MainViewModel.DevicesState(), onOpenDevices = {}, onCloseDevices = {},
                                onMorphDrag = {}, onMorphRelease = {}, playerOpen = { true }, ground = ground,
                                artist = null, artistLoading = false, onRefreshDevices = {}, onSelectDevice = {},
                                onSetDeviceVolume = { _, _ -> }, onAddToPlaylist = {}, onRadio = null,
                                addToPlaylist = MainViewModel.AddToPlaylistState(), onPickPlaylist = {},
                                airPods = binding.takeIf { headphones.value },
                            )
                        }
                    }
                }
            }
            val flac = compose.onNodeWithText("FLAC", useUnmergedTree = true)
            val mic = compose.onNodeWithText(context.getString(R.string.karaoke_on, 50), useUnmergedTree = true)
            if (testCapsule || testSwap) {
                compose.runOnIdle {
                    motion.value = 1f
                    SoloistFront.active.value = false
                    AudioEffects.setKaraoke(if (testSwap) 0.5f else 0f)
                }
                compose.waitForIdle()
                compose.mainClock.autoAdvance = false
                if (testCapsule) {
                    fun cover() = compose.onNodeWithTag("player-cover", useUnmergedTree = true)
                        .fetchSemanticsNode().boundsInRoot.top
                    fun capsuleVisible() = compose.onAllNodesWithTag("airpods-capsule-body", useUnmergedTree = true)
                        .fetchSemanticsNodes().isNotEmpty()
                    for (show in listOf(false, true)) {
                        val before = cover()
                        compose.runOnIdle { budsState.value = uiFixture().copy(enabled = show) }
                        val frames = List(8) {
                            compose.mainClock.advanceTimeBy(16)
                            val row = compose.onNodeWithTag("player-source-row", useUnmergedTree = true)
                                .fetchSemanticsNode().boundsInRoot.height
                            Triple(row, cover(), capsuleVisible())
                        }
                        compose.mainClock.advanceTimeBy(1000)
                        val after = cover()
                        assertTrue("source/cover $before -> $frames -> $after", frames.any { (row, top, pill) ->
                            pill && row > 0f && row < 48f && top > minOf(before, after) && top < maxOf(before, after)
                        })
                        assertEquals(show, capsuleVisible())
                    }
                } else {
                    mic.assertIsDisplayed()
                    for (toFlac in listOf(true, false)) {
                        compose.runOnIdle { SoloistFront.active.value = toFlac }
                        repeat(32) { frame ->
                            compose.mainClock.advanceTimeByFrame()
                            fun shown(text: String) = compose.onAllNodesWithText(text, useUnmergedTree = true)
                                .fetchSemanticsNodes().isNotEmpty()
                            assertFalse("two badges at frame $frame, toFlac=$toFlac",
                                shown("FLAC") && shown(context.getString(R.string.karaoke_on, 50)))
                        }
                        (if (toFlac) flac else mic).assertIsDisplayed()
                    }
                }
                return
            }
            for (dp in listOf(320, 1000)) for (buds in listOf(true, false)) for (mode in 0..2)
                for (source in listOf("Playlist · Daily Mix 3", "ऐप", "Album · " + "Long name ".repeat(20))) {
                    compose.runOnIdle {
                        width.value = dp
                        headphones.value = buds
                        name.value = source
                        SoloistFront.active.value = mode == 1
                        AudioEffects.setKaraoke(if (mode == 0) 0f else 0.5f)
                    }
                    val row = compose.onNodeWithText(source).assertIsDisplayed().assertHasClickAction()
                        .assertHeightIsAtLeast(48.dp)
                    val title = row.fetchSemanticsNode().boundsInRoot
                    if (buds) {
                        val capsule = compose.onNodeWithTag("airpods-capsule-body", useUnmergedTree = true)
                            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
                        assertTrue("capsule=$capsule title=$title", capsule.bottom <= title.top)
                    } else compose.onNodeWithTag("airpods-capsule-body", useUnmergedTree = true).assertDoesNotExist()
                    if (mode != 1) flac.assertDoesNotExist()
                    if (mode != 2) mic.assertDoesNotExist()
                    val bottom = if (mode == 0) title.bottom else {
                        val chip = (if (mode == 1) flac else mic).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
                        assertTrue("title=$title badge=$chip", title.bottom <= chip.top)
                        chip.bottom
                    }
                    val cover = compose.onNodeWithTag("player-cover", useUnmergedTree = true)
                        .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
                    assertTrue("bottom=$bottom cover=$cover", bottom <= cover.top)
                }

            // In normal motion a badge occupies part of its height on the way in
            // and on the way out. Neither transition moves the cover in one frame.
            compose.runOnIdle {
                motion.value = 1f
                AudioEffects.setKaraoke(0f)
            }
            compose.waitForIdle()
            compose.mainClock.autoAdvance = false
            fun badgeHeight() = compose.onNodeWithTag("player-badge", useUnmergedTree = true)
                .fetchSemanticsNode().boundsInRoot.height
            compose.runOnIdle { SoloistFront.active.value = true }
            compose.mainClock.advanceTimeBy(64)
            val entering = badgeHeight()
            compose.mainClock.advanceTimeBy(1_000)
            val full = badgeHeight()
            assertTrue("entering=$entering full=$full", entering > 0f && entering < full)
            compose.runOnIdle { SoloistFront.active.value = false }
            compose.mainClock.advanceTimeBy(64)
            val exiting = badgeHeight()
            assertTrue("exiting=$exiting full=$full", exiting > 0f && exiting < full)
            compose.mainClock.advanceTimeBy(1_000)
            flac.assertDoesNotExist()
        } finally {
            compose.mainClock.autoAdvance = true
            SoloistFront.active.value = front
            AudioEffects.setKaraoke(karaoke)
            status.value = original
        }
    }

    @Test fun hindiAppTitleFitsTheDockedBarAtPhoneWidth() {
        val text = RuntimeEnvironment.getApplication().getString(R.string.page_app)
        var title by mutableStateOf("ऐप")
        compose.setContent {
            SquareTheme(darkTheme = true, amoled = false, systemBars = false) {
                val host = rememberFluidActivityHostState()
                LaunchedEffect(host) {
                    host.publish(FluidActivity.sync(id = "soloist-pairing", title = "Soloist"))
                }
                FluidActivityHost(host) {
                    val list = rememberLazyListState(initialFirstVisibleItemIndex = 2)
                    val collapse = rememberFluidTitleCollapse(title, list)
                    val backdrop = rememberGlassBackdrop()
                    Box(Modifier.size(360.dp, 600.dp).fluidTitleCollapseOrigin(collapse)) {
                        LazyColumn(Modifier.fillMaxSize(), state = list) {
                            item { FluidCollapsingTitle(title, collapse) }
                            items(30) { Spacer(Modifier.height(64.dp)) }
                        }
                        FluidCollapsingTopBar(title, collapse, backdrop = backdrop, onBack = {})
                    }
                }
            }
        }
        for (sample in listOf("ऐप", text)) {
            compose.runOnIdle { title = sample }
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText(sample, useUnmergedTree = true).assertIsDisplayed()
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            assertFalse(layouts.single().isLineEllipsized(0))
            compose.onNodeWithText("•••", useUnmergedTree = true).assertDoesNotExist()
        }
    }

    @Test fun changingAccountsRechecksOwnershipEvenBeforeProfileReturns() {
        assertEquals(true, playlistOwnedBy("A", "A"))
        assertEquals(false, playlistOwnedBy("A", "B"))
        assertNull(playlistOwnedBy(null, "B"))
        assertNull(playlistOwnedBy("", "B"))
    }

    @Test fun playlistMenuRequiresConfirmedOwnershipAndEditSupport() {
        val song = dev.lelonio.square.data.CatalogTrack(uri = "spotify:track:one", name = "song", artist = "artist")
        val mix = MainViewModel.PlaylistState(uri = "spotify:playlist:mix", tracks = listOf(song), mine = false)
        assertFalse(mix.canRemovePlaylistTrack(true, song.uri, 0))
        assertFalse(mix.copy(mine = null).canRemovePlaylistTrack(true, song.uri, 0))
        val mine = mix.copy(mine = true, editable = true)
        assertTrue(mine.canRemovePlaylistTrack(true, song.uri, 0))
        assertTrue(mine.canRemovePlaylistTrack(true, song.uri, -1))
        assertFalse(mine.copy(loadingMore = true).canRemovePlaylistTrack(true, song.uri, 0))
        assertFalse(mine.copy(tracks = listOf(song, song)).canRemovePlaylistTrack(true, song.uri, -1))
        assertTrue(mine.copy(tracks = listOf(song, song)).canRemovePlaylistTrack(true, song.uri, 1))
        assertFalse(mine.canRemovePlaylistTrack(false, song.uri, 0))
        assertFalse(mine.copy(kind = MainViewModel.DetailKind.ALBUM).canRemovePlaylistTrack(true, song.uri, 0))
        assertFalse(mine.copy(uri = "spotify:user:me:collection").canRemovePlaylistTrack(true, song.uri, 0))
    }

    @Test fun ownerNeedsExplicitItemEditPermissionEvenWithAnIndex() {
        val song = dev.lelonio.square.data.CatalogTrack(uri = "spotify:track:one", name = "song", artist = "artist")
        val page = MainViewModel.PlaylistState(uri = "spotify:playlist:private", tracks = listOf(song), mine = true)
        for (index in listOf(-1, 0)) {
            assertFalse(page.canRemovePlaylistTrack(true, song.uri, index))
            assertFalse(page.copy(editable = false).canRemovePlaylistTrack(true, song.uri, index))
            assertTrue(page.copy(editable = true).canRemovePlaylistTrack(true, song.uri, index))
        }
    }
}
