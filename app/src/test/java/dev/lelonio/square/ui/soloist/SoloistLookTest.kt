// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.soloist

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.lelonio.square.R
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.playback.soloist.Soloist
import dev.lelonio.square.playback.soloist.SoloistGuideState
import dev.lelonio.square.playback.soloist.SoloistGuideStep
import dev.lelonio.square.ui.SquareAppPlayerTest
import dev.lelonio.square.ui.settings.SoloistPageContent
import dev.lelonio.square.ui.theme.SquareTheme
import java.net.InetAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import dev.lelonio.square.playback.soloist.SoloistPairPhase
import dev.lelonio.square.ui.PictureOf

/** Soloist's page and guide, as they look (seventh lot, 23/12). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = SquareApplication::class, qualifiers = "w400dp-h2000dp-mdpi",
    shadows = [SquareAppPlayerTest.NoStartup::class])
class SoloistLookTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<SquareApplication>()
    private var closed = 0

    /** Robolectric installs no native libraries: an empty folder of ours, as in Soloist's own tests. */
    @Before fun soloistOfItsOwn() {
        app.applicationInfo.nativeLibraryDir = app.cacheDir.resolve("fixture-native").absolutePath
        org.robolectric.util.ReflectionHelpers.setStaticField(Soloist::class.java, "instance", null)
    }

    private fun show(network: () -> Boolean = { true }, content: @Composable () -> Unit) {
        compose.setContent {
            val ground = rememberGlassBackdrop()
            val modal = rememberFluidGlassModalHostState()
            SquareTheme(darkTheme = true, amoled = false, systemBars = false) {
                CompositionLocalProvider(LocalSoloistNetworkPresent provides network, LocalGlassBackdrop provides ground, LocalFluidGlassModalHostState provides modal,
                    LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
                    Box(Modifier.fillMaxSize()) { content(); FluidGlassModalHost(modal, ground) }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun word(id: Int) = app.getString(id)

    /** G3-25: before anything had been read the page said «Lossless: No» and «Not downloaded». */
    @Test fun untilItIsReadThePageSaysNothingOfSoloist() {
        show { Column(Modifier.verticalScroll(rememberScrollState())) { SoloistPageContent(page = null, guide = null) } }
        compose.onNodeWithText(word(R.string.soloist_no)).assertDoesNotExist()
        compose.onNodeWithText(word(R.string.soloist_build_none)).assertDoesNotExist()
        compose.onAllNodesWithText("…").assertCountEquals(6)
    }

    private fun laterIsInSight(step: SoloistGuideState) {
        show { SoloistGuideSheet(visible = true, onClose = { closed++ }, state = step) }
        val later = compose.onNodeWithText(word(R.string.soloist_guide_later)).assertIsDisplayed()
        // Under the guide's own button, and not in what scrolls over it: there it faded into the foot.
        val button = compose.onNodeWithText("Continue").fetchSemanticsNode().boundsInRoot
        val place = later.fetchSemanticsNode()
        assertTrue("$button, ${place.boundsInRoot}", place.boundsInRoot.top >= button.bottom - 1f)
        assertEquals("cut", place.size.height.toFloat(), place.boundsInRoot.height, 1f)
        later.performClick()
        compose.runOnIdle { assertEquals(1, closed) }
    }

    private val atTheKey = SoloistGuideState(SoloistGuideStep.KEY, keyDone = false, downloadDone = false, pairDone = false, problem = null)

    /** G3b-19: «Later» was under the foot of the sheet, and the sheet has no other way out. */
    @Config(qualifiers = "w1280dp-h800dp-land-mdpi") @Test fun laterIsInSightOnATabletOnItsSide() = laterIsInSight(atTheKey)
    @Config(qualifiers = "w360dp-h740dp-mdpi", fontScale = 2f) @Test fun laterIsInSightWithLargeText() = laterIsInSight(atTheKey)
    @Config(qualifiers = "w800dp-h360dp-land-mdpi") @Test fun onAPhoneOnItsSideTheStepHasItsRoom() {
        show { SoloistGuideSheet(visible = true, onClose = { closed++ }, state = atTheKey) }
        compose.onNodeWithText(word(R.string.soloist_guide_key_title)).assertIsDisplayed()
        compose.onNodeWithText(word(R.string.soloist_guide_key_create)).assertIsDisplayed()
        compose.onNodeWithText(word(R.string.soloist_guide_later)).assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(1, closed) }
    }

    /** M-4: a finger that went down a little closed the guide, and the key being written went with it. */
    @Config(qualifiers = "w400dp-h900dp-mdpi") @Test fun aKeyBeingWrittenHoldsTheSheet() {
        show { SoloistGuideSheet(visible = true, onClose = { closed++ }, state = atTheKey) }
        fun down() {
            compose.onAllNodes(isRoot()).onFirst().performTouchInput {
                down(Offset(200f, 250f)); repeat(10) { moveBy(Offset(0f, 25f)) }; up() }
            compose.waitForIdle()
        }
        val field = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetText))
        field.performTextInput("abcdef123456")
        down()
        compose.runOnIdle { assertEquals("closed with a key in the field", 0, closed) }
        field.performTextClearance()
        down()
        compose.runOnIdle { assertEquals("held with nothing to lose", 1, closed) }
    }

    /** B-3: scrolled, the big button went under «Later», in the same colour: «Later» has a ground of its own. */
    @Config(qualifiers = "w800dp-h360dp-land-mdpi") @Test fun whatScrollsGoesUnderLater() {
        show { SoloistGuideSheet(visible = true, onClose = {}, state = atTheKey) }
        val later = compose.onNodeWithText(word(R.string.soloist_guide_later)).fetchSemanticsNode().boundsInRoot
        fun ground() = PictureOf.root(compose).getPixel((later.left + 8f).toInt(), later.center.y.toInt())
        val rest = ground()
        val page = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).fetchSemanticsNodes().first()
        val site = { compose.onNodeWithTag(SOLOIST_KEY_SITE_TAG).fetchSemanticsNode().positionInRoot.y }
        val by = site() - later.top
        compose.runOnIdle { page.config[SemanticsActions.ScrollBy].action!!.invoke(0f, by) }
        compose.waitForIdle()
        assertEquals("the button is not there", later.top, site(), 2f)
        assertEquals("what is under it is seen", rest, ground())
    }

    /** G3-13: said on the step, and also when the Wi-Fi goes away with the pairing under way. */
    @Config(qualifiers = "w400dp-h900dp-mdpi") @Test fun withoutWiFiTheLastStepAsksForIt() {
        val at = SoloistGuideState(SoloistGuideStep.PAIR, keyDone = true, downloadDone = true, pairDone = false, problem = null)
        var state by mutableStateOf(at)
        show(network = { false }) { SoloistGuideSheet(visible = true, onClose = {}, state = state) }
        repeat(2) { compose.onNodeWithText("Continue").performClick(); compose.waitForIdle() }
        fun asks() {
            compose.waitUntil(5_000) { compose.onAllNodesWithText(word(R.string.settings_soloist_open_wifi)).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText(word(R.string.settings_soloist_no_wifi)).assertExists()
            compose.onNodeWithTag(SOLOIST_PAIR_ACTION_TAG).assertDoesNotExist()
        }
        asks()
        compose.runOnIdle { state = at.copy(pairPhase = SoloistPairPhase.WAITING_FOR_PC) }
        compose.waitForIdle(); asks()
        compose.onNodeWithText(word(R.string.soloist_guide_pairing)).assertDoesNotExist()
    }

    /** G3-24: about 13 MB, with a ring that said nothing of how far it was. */
    @Test fun theDownloadSaysHowFarItIs() {
        var share by mutableStateOf<Float?>(null)
        show { SoloistDownloadAction(done = false, downloading = true, failed = false, onClick = {}, share = share) }
        val word = word(R.string.salto_soloist_downloading)
        compose.onNodeWithText(word, useUnmergedTree = true).assertExists()
        compose.runOnIdle { share = 0.42f }
        compose.waitForIdle()
        compose.onNodeWithText("$word 40%", useUnmergedTree = true).assertExists()
        val action = soloistDownloadAction(done = false, downloading = true, failed = false) { 0.42f }
        assertEquals(0.42f, (action as dev.antigravity.fluidengine.ui.fluid.action.FluidActionState.Working).progress!!(), 0f)
    }

    @Test fun aGuideThatIsDoneHasNothingToLeaveForLater() {
        show { SoloistGuideSheet(visible = true, onClose = {},
            state = SoloistGuideState(SoloistGuideStep.PAIR, keyDone = true, downloadDone = true, pairDone = true, problem = null)) }
        compose.onNodeWithText(word(R.string.soloist_guide_later)).assertDoesNotExist()
    }

    /** G3-13: Wi-Fi, a cable and the phone's own hotspot can be found by the computer; mobile data and a VPN cannot. */
    @Test fun onlyANetworkSharedWithOtherDevicesWillDo() {
        val home = listOf(InetAddress.getByName("192.168.1.20"))
        for (name in listOf("wlan0", "swlan0", "ap0", "softap0", "eth0", "rndis0"))
            assertTrue(name, SoloistLocalNetwork.shares(name, up = true, addresses = home))
        for (name in listOf("rmnet_data0", "ccmni1", "tun0", "lo", "dummy0", "p2p-p2p0-0"))
            assertFalse(name, SoloistLocalNetwork.shares(name, up = true, addresses = home))
        assertFalse("off", SoloistLocalNetwork.shares("wlan0", up = false, addresses = home))
        assertFalse("no address yet", SoloistLocalNetwork.shares("wlan0", up = true, addresses = emptyList()))
    }
}
