package dev.pampa.fluidify.wear.screenshots

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import dev.pampa.fluidify.wear.link.ArtStore
import dev.pampa.fluidify.wear.link.LinkStatus
import dev.pampa.fluidify.wear.protocol.DeviceInfo
import dev.pampa.fluidify.wear.protocol.DeviceKind
import dev.pampa.fluidify.wear.protocol.PlaybackSnapshot
import dev.pampa.fluidify.wear.ui.more.MoreScreen
import dev.pampa.fluidify.wear.ui.player.rememberPlayerChrome
import dev.pampa.fluidify.wear.ui.player.PlayerScreen
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The watch screens, rendered on the JVM at the Galaxy Watch 7's two sizes.
 *
 * `./gradlew :wear:recordRoborazziDebug` writes them to wear/screenshots. They
 * are for looking at, not for asserting pixels: the glass is real HWUI here, but
 * a device is where it is judged.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = Watch44)
class PlayerScreenshots {

    @get:Rule
    val compose = createComposeRule()

    private lateinit var art: ArtStore

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        installSynchronousImageLoader(context)
        art = ArtStore(context)
        storeSampleCover(art)
    }

    private fun capture(name: String, ambient: Boolean = false, fontScale: Float = 1f, content: @androidx.compose.runtime.Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                WatchFrame(ambient = ambient) { content() }
            }
        }
        compose.mainClock.advanceTimeBy(1_200)
        compose.onRoot().captureRoboImage("screenshots/$name.png")
    }

    private fun player(snapshot: PlaybackSnapshot?, link: LinkStatus = LinkStatus.CONNECTED) =
        @androidx.compose.runtime.Composable {
            PlayerScreen(FakeControls(snapshot, link), art, onQueue = {}, onOutput = {}, onEssentials = {})
        }

    @Test
    fun playing() = capture("player_playing", content = player(sampleSnapshot()))

    @Test
    fun pausedAndLiked() = capture("player_paused_liked", content = player(sampleSnapshot(playing = false, liked = true)))

    @Test
    fun longTitleOnAComputer() = capture(
        "player_long_title_connect",
        content = player(
            sampleSnapshot(
                title = "Un titolo molto lungo che non ci sta nella capsula",
                artist = "Orchestra Sinfonica di Qualcosa, Solista Ospite",
                device = DeviceInfo("pc", "PC di casa", DeviceKind.COMPUTER, volume = 0.3f, canSetVolume = true),
            ),
        ),
    )

    @Test
    fun noCoverYet() = capture("player_no_cover", content = player(sampleSnapshot(artKey = null)))

    @Test
    fun nothingPlayingPhoneAway() = capture("player_nothing_unreachable", content = player(null, LinkStatus.UNREACHABLE))

    @Test
    fun ambient() = capture("player_ambient", ambient = true, content = player(sampleSnapshot()))

    @Test @Config(qualifiers = WatchSmall)
    fun ambientSmallestWatch() = capture("player_ambient_192dp", ambient = true, content = player(sampleSnapshot()))

    @Test @Config(qualifiers = Watch40)
    fun ambientMediumWatch() = capture("player_ambient_216dp", ambient = true, content = player(sampleSnapshot()))

    @Test fun ambientLowBitHasNoImage() {
        capture("player_ambient_low_bit") {
            CompositionLocalProvider(dev.antigravity.fluidengine.wear.ambient.LocalFluidWearAmbient provides
                dev.antigravity.fluidengine.wear.ambient.FluidAmbientState.preview(true, lowBitAmbient = true)) {
                PlayerScreen(FakeControls(sampleSnapshot()), art, onQueue = {}, onOutput = {}, onEssentials = {})
            }
        }
        val bitmap = android.graphics.BitmapFactory.decodeFile("screenshots/player_ambient_low_bit.png")
        org.junit.Assert.assertEquals(android.graphics.Color.BLACK, bitmap.getPixel(bitmap.width / 2, bitmap.height / 2))
    }

    @Test fun enteringAmbientDimsThePlayerInPlaceAndKeepsTheAppUnderneath() {
        val snapshot = sampleSnapshot()
        val controls = FakeControls(snapshot)
        val ambient = dev.antigravity.fluidengine.wear.ambient.FluidAmbientState.preview(false)
        // Mutate the same observed state, as AmbientLifecycleObserver does on the device.
        val setAmbient = ambient.javaClass.methods.single { it.name.startsWith("setAmbient") }
        var disposed = 0
        compose.mainClock.autoAdvance = false
        compose.setContent {
            WatchFrame {
                CompositionLocalProvider(dev.antigravity.fluidengine.wear.ambient.LocalFluidWearAmbient provides ambient) {
                    dev.pampa.fluidify.wear.ui.player.WatchAmbientSurface(selfDrawn = true, ambientPlayer = {}) {
                        androidx.compose.runtime.DisposableEffect(Unit) { onDispose { disposed++ } }
                        PlayerScreen(controls, art, onQueue = {}, onOutput = {}, onEssentials = {})
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(1_200)
        // Twice in the unmerged tree: the glass title and its plain copy for always-on.
        compose.onAllNodesWithText(snapshot.track!!.title, useUnmergedTree = true).onFirst().assertExists()
        compose.runOnIdle { setAmbient.invoke(ambient, true) }
        // On the player, always-on is the player itself with the lights going down: nothing is
        // swapped in, the screen is never taken out of composition, and the fade runs to its end.
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeByFrame() // Commit the snapshot and then its recomposition.
        compose.waitForIdle()
        org.junit.Assert.assertEquals("The player stays composed in always-on", 0, disposed)
        compose.mainClock.advanceTimeBy(600)
        compose.waitForIdle()
        org.junit.Assert.assertEquals(0, disposed)
        compose.onRoot().captureRoboImage("screenshots/player_aod_same_anchor.png")
        val bitmap = android.graphics.BitmapFactory.decodeFile("screenshots/player_aod_same_anchor.png")
        val center = bitmap.getPixel(bitmap.width / 2, bitmap.height / 2)
        val brightness = maxOf(android.graphics.Color.red(center), android.graphics.Color.green(center), android.graphics.Color.blue(center))
        org.junit.Assert.assertTrue("Cached cover remains visible and dim in AOD", brightness in 1..80)
        compose.runOnIdle { setAmbient.invoke(ambient, false) }
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(300)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("screenshots/player_aod_return.png")
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        compose.onNodeWithContentDescription(context.getString(dev.pampa.fluidify.wear.R.string.next), useUnmergedTree = true).assertExists()
    }

    @Test
    fun immersive() = capture("immersive") {
        // The controls pulled away: the same cover, the ring, nothing else.
        val chrome = rememberPlayerChrome()
        androidx.compose.runtime.LaunchedEffect(Unit) { chrome.hide() }
        PlayerScreen(FakeControls(sampleSnapshot()), art, onQueue = {}, onOutput = {}, onEssentials = {}, chrome = chrome)
    }

    @Test
    fun more() = capture("more") { MoreScreen(FakeControls(sampleSnapshot()), onOutput = {}) }

    @Test
    @Config(qualifiers = Watch40)
    fun playingSmallWatch() = capture("player_playing_40mm", content = player(sampleSnapshot()))

    @Test
    @Config(qualifiers = WatchSmall)
    fun playingSmallestWatch() = capture("player_playing_192dp", content = player(sampleSnapshot()))

    /** What is wrong is said on the smallest watch too: it was measured, and left out (G3-01). */
    @Test
    @Config(qualifiers = WatchSmall)
    fun noticeIsShownOnTheSmallestWatch() {
        capture("player_192dp_status") {
            PlayerScreen(FakeControls(sampleSnapshot()), art, onQueue = {}, onOutput = {}, onEssentials = {},
                status = "Connessione in corso")
        }
        assertNoticeOnScreen()
    }

    /** Not through the capsule's own node, which also carries the words of a line left out. */
    private fun assertNoticeOnScreen() {
        val lines = compose.onAllNodesWithText("Connessione in corso", useUnmergedTree = true).fetchSemanticsNodes()
        org.junit.Assert.assertTrue(lines.any { it.layoutInfo.isPlaced && it.boundsInRoot.height > 0 })
    }

    @Test @Config(qualifiers = WatchSmall)
    fun largeFontSmallest() = largeFont("player_192dp_font130_status")

    @Test @Config(qualifiers = Watch40)
    fun largeFontMedium() = largeFont("player_216dp_font130_status")

    @Test fun largeFontRegular() = largeFont("player_240dp_font130_status")

    private fun largeFont(name: String) {
        capture(name, fontScale = 1.3f) {
            PlayerScreen(FakeControls(sampleSnapshot()), art, onQueue = {}, onOutput = {}, onEssentials = {},
                status = "Connessione in corso")
        }
        assertNoticeOnScreen()
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        fun bounds(id: Int) = compose.onNodeWithContentDescription(context.getString(id)).fetchSemanticsNode().boundsInRoot
        val previous = bounds(dev.pampa.fluidify.wear.R.string.previous)
        val next = bounds(dev.pampa.fluidify.wear.R.string.next)
        val pause = bounds(dev.pampa.fluidify.wear.R.string.pause)
        org.junit.Assert.assertTrue(previous.right <= pause.left)
        org.junit.Assert.assertTrue(pause.right <= next.left)
        org.junit.Assert.assertTrue(pause.bottom <= bounds(dev.pampa.fluidify.wear.R.string.queue).top)
    }

    @Test
    fun turningTheVolume() {
        val controls = FakeControls(sampleSnapshot())
        // A dispatcher that never runs: the overlay stays up for the capture instead of hiding itself.
        val volume = dev.pampa.fluidify.wear.playback.VolumeControl(
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.test.StandardTestDispatcher()),
            controls,
        )
        volume.sync(0.4f)
        volume.turn(2)
        capture("player_volume") {
            PlayerScreen(controls, art, onQueue = {}, onOutput = {}, onEssentials = {}, volume = volume)
        }
    }
}
