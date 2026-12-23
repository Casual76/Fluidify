package dev.lelonio.square.ui.player

import android.app.Application
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.antigravity.fluidengine.ui.fluid.*
import dev.lelonio.square.R
import dev.lelonio.square.backend.spotify.SpotifyCredits
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.LyricLine
import dev.lelonio.square.data.Lyrics
import dev.lelonio.square.playback.SoloistFront
import dev.lelonio.square.ui.MainViewModel
import dev.lelonio.square.ui.library.PlaylistScreen
import dev.lelonio.square.ui.theme.SquareTheme
import dev.lelonio.square.ui.behindPlayer
import dev.lelonio.square.ui.profileName
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import androidx.compose.ui.test.onNodeWithTag

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "it-w400dp-h700dp-mdpi")
class TabPlaybackTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private fun control(label: Int) = compose.onNodeWithContentDescription(context.getString(label))
    private fun show(content: @Composable () -> Unit) {
        compose.setContent {
            SquareTheme(darkTheme = false, amoled = false, systemBars = false) {
                CompositionLocalProvider(LocalGlassBackdrop provides rememberGlassBackdrop(),
                    LocalGlassEnabled provides false, LocalFluidMotionPolicy provides FluidMotionPolicy.Default) {
                    Box(Modifier.requiredSize(400.dp, 700.dp)) { content() }
                }
            }
        }
    }

    private val paused = PlaybackState(hasItem = true, title = "1", durationMs = 60_000, hasNext = true)

    @Test fun accountIdIsNeverAProfileName() {
        val id = "31abcdefgh012345678901234567"
        assertEquals("", profileName(null, id))
        assertEquals("", profileName(" $id ", id))
        assertEquals("Ada", profileName(" Ada ", id))
    }

    @Test fun aWordSettlesOnPauseWithoutWaitingForTheNextWord() {
        assertEquals(1f, sungWordLift(true, .5f), .001f)
        assertEquals(0f, sungWordLift(false, .5f), 0f)
        assertEquals(0f, sungWordLift(true, 1f), 0f)
    }

    @Test fun missingArtworkNeverFillsTheTileWithAnOversizedInitial() {
        show {
            Column {
                dev.lelonio.square.ui.components.Artwork(null, "Ada", Modifier.size(46.dp), 23.dp, profile = true)
                dev.lelonio.square.ui.components.Artwork(null, "Indie", Modifier.size(160.dp))
            }
        }
        compose.onNodeWithText("A", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithText("I", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test fun pausedTrackHasNoPlaybackBadge() {
        val first = CatalogTrack("one", "First", "Band")
        val second = CatalogTrack("two", "Second", "Band")
        val page = MainViewModel.PlaylistState(uri = "playlist:A", name = "A", tracks = listOf(first, second),
            artworkUrl = "android.resource://android/${android.R.drawable.ic_media_play}")
        var playback by mutableStateOf(paused.copy(mediaId = first.uri, isPlaying = true))
        show {
            CompositionLocalProvider(LocalFluidGlassModalHostState provides rememberFluidGlassModalHostState()) {
                PlaylistScreen(state = page, contentPadding = PaddingValues(0.dp),
                    nowPlayingUri = playback.mediaId, playing = playback.isPlaying,
                    onBack = {}, onPlay = { _, _, _ -> }, onEnqueue = {}, shuffleOn = false,
                    onToggleShuffle = {}, onAddToPlaylist = {})
            }
        }
        fun weight(track: CatalogTrack): FontWeight? {
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText(track.name, useUnmergedTree = true).performScrollTo()
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            return layouts.single().layoutInput.style.fontWeight
        }
        // The row says it is the one playing; the wave is for the eye, and only while the music goes.
        val meter = compose.onNodeWithTag("playing-wave", useUnmergedTree = true)
        meter.assertExists()
        assertEquals(FontWeight.Bold, weight(first))
        compose.runOnIdle { playback = paused.copy(mediaId = first.uri) }
        meter.assertDoesNotExist()
        assertEquals(FontWeight.Bold, weight(first))
        compose.runOnIdle { playback = paused.copy(mediaId = second.uri, isBuffering = true, wantsPlay = true) }
        meter.assertDoesNotExist()
        assertEquals(FontWeight.SemiBold, weight(first))
        assertEquals(FontWeight.Bold, weight(second))
        compose.runOnIdle { playback = playback.copy(isBuffering = false, isPlaying = true) }
        meter.assertExists()
        assertEquals(FontWeight.Bold, weight(second))
    }

    @Test fun underlyingListLeavesTheTreeOnlyWhileCovered() {
        val covered = mutableStateOf(false)
        show {
            Box(Modifier.behindPlayer(covered.value)) { androidx.compose.material3.Text("playlist row") }
            androidx.compose.material3.Text("player")
        }
        compose.onNodeWithText("playlist row").assertExists()
        compose.runOnIdle { covered.value = true }
        compose.onNodeWithText("playlist row").assertDoesNotExist()
        compose.onNodeWithText("player").assertExists()
        compose.runOnIdle { covered.value = false }
        compose.onNodeWithText("playlist row").assertExists()
    }

    @Test fun theCoverClockStopsOnPauseAndWhileTheHaloOwnsTheStage() {
        compose.mainClock.autoAdvance = false
        val playing = mutableStateOf(true)
        val hidden = mutableStateOf(false)
        var changes = 0
        show { CoverAura(listOf(androidx.compose.ui.graphics.Color.Red), tone = null, playing = playing.value, suppress = { hidden.value }) }
        fun frames(count: Int) = repeat(count) {
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
        }
        frames(30)
        val observer = Snapshot.registerApplyObserver { _, _ -> changes++ }
        try {
            frames(12)
            assertTrue(changes >= 10)
            compose.runOnIdle { playing.value = false }
            frames(8)
            val pausedAt = changes
            frames(24)
            assertEquals(pausedAt, changes)
            compose.runOnIdle { playing.value = true; hidden.value = true }
            frames(60)
            val hiddenAt = changes
            frames(24)
            assertEquals(hiddenAt, changes)
        } finally { observer.dispose() }
    }

    @Test fun miniPlayKeepsTheTapAboveTheNinthRow() {
        val actions = mutableListOf<String>()
        show {
            Box(Modifier.width(360.dp).height(56.dp).testTag("area")) {
                Box(Modifier.fillMaxSize().clickable { actions += "row 9" })
                FloatingMiniPlayer(paused, remember { mutableStateOf(16_000L) },
                    onClick = { actions += "open" }, onTogglePlay = { actions += "play" },
                    onNext = { actions += "next" }, onPrevious = {}, onSeek = {})
            }
        }
        control(R.string.play).performTouchInput { click() }
        // Upper edge of the Play target, inside the visible pill.
        compose.onNodeWithTag("area").performTouchInput { click(Offset(width - 32f, 2f)) }
        compose.runOnIdle { assertEquals(listOf("play", "play"), actions) }
    }

    @Test fun aPausedPrepareDoesNotKeepRedrawingTheMiniPlayer() {
        compose.mainClock.autoAdvance = false
        val wants = mutableStateOf(true)
        var changes = 0
        show {
            FloatingMiniPlayer(paused.copy(isBuffering = true, wantsPlay = wants.value),
                remember { mutableStateOf(16_000L) }, Modifier,
                onClick = {}, onTogglePlay = {}, onNext = {}, onPrevious = {}, onSeek = {})
        }
        fun frames(count: Int) = repeat(count) {
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
        }
        frames(25)
        // Observe animation writes even when a nested graphics layer handles its own draw.
        val observer = Snapshot.registerApplyObserver { _, _ -> changes++ }
        try {
            frames(12)
            assertTrue("the test must see the loading ring", changes >= 10)
            compose.runOnIdle { wants.value = false }
            frames(60)
            val settled = changes
            frames(24)
            assertEquals("the play button is idle", settled, changes)
        } finally {
            observer.dispose()
        }
    }

    @Test fun karaokeTapChangesTheLevel() {
        val amount = mutableFloatStateOf(0f)
        show { KaraokeDial(amount.floatValue, { amount.floatValue = it }) }
        control(R.string.karaoke).performClick()
        compose.runOnIdle { assertTrue(amount.floatValue > 0f) }
        control(R.string.karaoke).performClick()
        compose.runOnIdle { assertEquals(0f, amount.floatValue, 0f) }
    }

    @Test fun theExpandedDialLeavesTranslationReachable() {
        show { LyricsStage(Lyrics(listOf(LyricLine(0L, "Song")), true), false,
            remember { mutableStateOf(0L) }, false, {}, 1) }
        val dial = control(R.string.karaoke).assertHasClickAction().fetchSemanticsNode().boundsInRoot
        val translate = control(R.string.translation).assertHasClickAction().fetchSemanticsNode().boundsInRoot
        assertTrue("dial=$dial translation=$translate", !dial.overlaps(translate))
        try {
            compose.runOnIdle { SoloistFront.active.value = true }
            control(R.string.karaoke).assertDoesNotExist()
            control(R.string.translation).assertHasClickAction()
        } finally {
            compose.runOnIdle { SoloistFront.active.value = false }
        }
    }

    @Test fun previousIsNamedAtTheStartAndRepeatReportsAllThreeStates() {
        val repeat = mutableIntStateOf(Player.REPEAT_MODE_OFF)
        show { Controls(paused.copy(repeatMode = repeat.intValue), {}, {}, {}, {}, {}) }
        control(R.string.previous).assertHasClickAction()
        for ((mode, label) in listOf(Player.REPEAT_MODE_OFF to R.string.repeat_state_off,
                Player.REPEAT_MODE_ALL to R.string.repeat_state_all, Player.REPEAT_MODE_ONE to R.string.repeat_state_one)) {
            compose.runOnIdle { repeat.intValue = mode }
            assertEquals(context.getString(label),
                control(R.string.repeat).assertHasClickAction().fetchSemanticsNode().config[SemanticsProperties.StateDescription])
        }
    }

    @Config(qualifiers = "hi-rIN-w400dp-h700dp-mdpi")
    @Test fun hindiKeepsSongwriterAndLyricistAsSeparateCredits() {
        val person = SpotifyCredits.Person("A", listOf("songwriter", "lyricist"), null)
        show { CreditsView(SpotifyCredits.Credits("Song",
            listOf(SpotifyCredits.Role("performers", listOf(person))), emptyList()), false) }
        compose.onNodeWithText("गीत रचयिता, गीतकार").assertExists()
    }

    @Test fun creditsTranslateKnownRolesAndPreserveUnknownOnes() {
        val person = SpotifyCredits.Person("A", listOf("main artist", "Producer", "Duduk"), null)
        show { CreditsView(SpotifyCredits.Credits("Song",
            listOf(SpotifyCredits.Role("performers", listOf(person))), emptyList()), false) }
        compose.onNodeWithText("Artista principale, Produttore, Duduk").assertExists()
    }
}
