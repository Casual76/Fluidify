// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.airpods

import android.app.Application
import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.antigravity.fluidengine.ui.fluid.*
import dev.lelonio.square.R
import dev.lelonio.square.airpods.*
import dev.lelonio.square.airpods.runtime.android.ControlChannelRecovery
import dev.lelonio.square.ui.theme.SquareTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What the review of 21/12 asked the main page to say. Real page, synthetic state. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "w800dp-h1000dp-mdpi")
class AirPodsRevisionPageTest {
    @get:Rule val compose = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val actions = mutableListOf<AirPodsUiAction>()

    private fun show(state: AirPodsUiState) {
        compose.setContent {
            SquareTheme(darkTheme = false, amoled = false, systemBars = false) {
                val backdrop = rememberGlassBackdrop()
                CompositionLocalProvider(LocalGlassBackdrop provides backdrop,
                    LocalFluidGlassModalHostState provides rememberFluidGlassModalHostState(),
                    LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
                    Box(Modifier.fillMaxSize()) { AirPodsSettingsContent(state, actions::add) }
                }
            }
        }
        compose.waitForIdle()
    }

    @Test fun thePageSaysThatTheAudioIsOnAnotherDevice() {
        val base = uiFixture()
        show(base.copy(domain = base.domain.copy(audioMovedElsewhere = Received(true, 1_000, base.domain.generation))))
        compose.onNodeWithText(context.getString(R.string.airpods_audio_moved_other_device)).assertExists()
    }
    @Test fun aRemarkOfAnEarlierSessionIsNotShown() {
        val base = uiFixture()
        show(base.copy(domain = base.domain.copy(audioMovedElsewhere = Received(true, 1_000, base.domain.generation - 1))))
        compose.onNodeWithText(context.getString(R.string.airpods_audio_moved_other_device)).assertDoesNotExist()
    }
    @Test fun aLostControlChannelOffersToTryAgain() {
        val base = uiFixture()
        show(base.copy(enabled = false, controlRecovery = ControlChannelRecovery.WAITING,
            domain = base.domain.copy(stage = AacpStage.ERROR),
            availability = mapOf("setup.RETRY_CONTROLS" to UiAvailability(true))))
        compose.onNodeWithText(context.getString(R.string.airpods_feature_retry)).performScrollTo().performClick()
        assertEquals(listOf("RETRY_CONTROLS"), actions.map { (it as AirPodsUiAction.Setup).action.name })
    }
    @Test fun withNothingToTryAgainThereIsNoButton() {
        show(uiFixture())
        compose.onNodeWithText(context.getString(R.string.airpods_feature_retry)).assertDoesNotExist()
    }

    private fun earSwitchOn(host: dev.lelonio.square.airpods.runtime.storage.HostSettings): AirPodsUiState = uiFixture().let { base ->
        base.copy(pair = base.pair.copy(host = host),
            availability = dev.lelonio.square.airpods.protocol.AirPodsProperties.controls.associate { "property.${it.property}" to UiAvailability(true) } +
                LocalToggle.entries.flatMap { listOf("local.$it.enable", "local.$it.disable") }.associateWith { UiAvailability(true) },
            domain = base.domain.copy(properties = base.domain.properties + (CommandProperty.EAR_DETECTION_CONFIG to
                Received(dev.lelonio.square.airpods.protocol.PropertyValue.Number(1), 1_000, base.domain.generation))))
    }
    private fun spoken(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode()
        .config[androidx.compose.ui.semantics.SemanticsProperties.ContentDescription].joinToString()

    /** The earbuds report their factory setting as on. The row follows what really happens. */
    @Test fun earDetectionIsOnOnlyWhenThePauseReallyWorksAndOneTouchDoesItAll() {
        val works = dev.lelonio.square.airpods.runtime.storage.HostSettings(earPause = true, earResume = true,
            automationsEnabled = true, fluidifyBackgroundEnabled = true)
        val shown = androidx.compose.runtime.mutableStateOf(earSwitchOn(works))
        compose.setContent {
            SquareTheme(darkTheme = false, amoled = false, systemBars = false) {
                CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
                    MainSwitchRow(shown.value, requireNotNull(dev.lelonio.square.airpods.protocol.AirPodsProperties
                        .spec(CommandProperty.EAR_DETECTION_CONFIG)), actions::add)
                }
            }
        }
        val row = compose.onNodeWithTag("airpods-switch-EAR_DETECTION_CONFIG")
        row.assertIsOn()
        for (missing in listOf(works.copy(automationsEnabled = false), works.copy(fluidifyBackgroundEnabled = false),
            works.copy(earPause = false), dev.lelonio.square.airpods.runtime.storage.HostSettings())) {
            compose.runOnIdle { shown.value = earSwitchOn(missing) }
            row.assertIsOff().assertIsEnabled()
            assertTrue("it says what it does, not what is missing",
                spoken("airpods-switch-EAR_DETECTION_CONFIG").contains(context.getString(R.string.airpods_desc_ear_detection)))
        }
        row.performClick()
        assertEquals(listOf(AirPodsUiAction.Write(uiFixture().domain.generation, CommandProperty.EAR_DETECTION_CONFIG,
            dev.lelonio.square.airpods.protocol.PropertyValue.Number(1))), actions)
        compose.runOnIdle { shown.value = earSwitchOn(works.copy(earResume = false)) }
        row.assertIsOn()
        assertTrue(spoken("airpods-switch-EAR_DETECTION_CONFIG").contains(context.getString(R.string.airpods_ear_detection_pause_only)))
    }
    @Test fun earDetectionThatWorksKeepsItsDescription() {
        show(earSwitchOn(dev.lelonio.square.airpods.runtime.storage.HostSettings(earPause = true, earResume = true,
            automationsEnabled = true, fluidifyBackgroundEnabled = true)))
        assertTrue(spoken("airpods-switch-EAR_DETECTION_CONFIG").contains(context.getString(R.string.airpods_desc_ear_detection)))
    }

    private fun silentFor(ms: Long): AirPodsUiState = uiFixture().let { base ->
        fun at(percent: Int, status: Int) = Received(BatteryValue(percent, status), 1_000, base.domain.generation)
        base.copy(nowMs = 1_000 + ms, domain = base.domain.copy(
            batteries = mapOf(BatteryLeft to at(80, 1), BatteryRight to at(60, 1), BatteryCase to at(35, 1))))
    }
    @Test fun anOldChargeStaysMarkedAsNotUpdatedOnThePage() {
        val old = context.getString(R.string.airpods_header_not_live)
        show(silentFor(300_000))
        for (percent in listOf(80, 60, 35))
            compose.onNodeWithText(context.getString(R.string.airpods_feature_percent, percent), useUnmergedTree = true).assertExists()
        compose.onAllNodesWithText(old, useUnmergedTree = true).assertCountEquals(3)
        val voice = compose.onAllNodes(hasContentDescription(old, substring = true)).fetchSemanticsNodes().single()
            .config[androidx.compose.ui.semantics.SemanticsProperties.ContentDescription].joinToString()
        assertEquals("left, right and case", 3, voice.split(old).size - 1)
    }
    @Test fun aRecentChargeIsNotMarked() {
        show(silentFor(299_999))
        compose.onAllNodesWithText(context.getString(R.string.airpods_header_not_live), useUnmergedTree = true).assertCountEquals(0)
    }
    @Test fun theCapsuleKeepsAnOldChargeAndSaysItIsOld() {
        val state = silentFor(300_000)
        compose.setContent {
            SquareTheme(darkTheme = false, amoled = false, systemBars = false) {
                val backdrop = rememberGlassBackdrop()
                CompositionLocalProvider(LocalGlassBackdrop provides backdrop, LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
                    AirPodsCapsule(AirPodsUiBinding(state, {}, {}), backdrop = backdrop)
                }
            }
        }
        compose.waitForIdle()
        fun text(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode()
            .config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString { it.text }
        assertEquals(context.getString(R.string.airpods_feature_percent, 60), text("airpods-capsule-earbuds-text"))
        assertEquals(context.getString(R.string.airpods_feature_percent, 35), text("airpods-capsule-case-text"))
        assertTrue(spoken("airpods-capsule-body").contains(context.getString(R.string.airpods_header_not_live)))
    }
    @Test fun theGesturesPageSaysHowLongPlayPauseCanResume() {
        val state = androidx.compose.runtime.mutableStateOf(uiFixture().copy(gestureAssignments = mapOf(GestureSide.NOD to GestureAction.NEXT)))
        compose.setContent {
            SquareTheme(darkTheme = false, amoled = false, systemBars = false) {
                val backdrop = rememberGlassBackdrop()
                CompositionLocalProvider(LocalGlassBackdrop provides backdrop,
                    LocalFluidGlassModalHostState provides rememberFluidGlassModalHostState(),
                    LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
                    AirPodsSettingsContent(state.value, {}, page = AirPodsSettingsPage.HeadGestures)
                }
            }
        }
        compose.onNodeWithTag("airpods-head-play-pause-note").assertDoesNotExist()
        compose.runOnIdle { state.value = state.value.copy(gestureAssignments = mapOf(GestureSide.SHAKE to GestureAction.PLAY_PAUSE)) }
        compose.onNodeWithTag("airpods-head-play-pause-note").performScrollTo().assertIsDisplayed()
    }
    /** The case reports itself as gone, with no percentage: capsule and pane keep the same last one. */
    @Test fun theCapsuleAndThePaneSayTheSameAboutTheCase() {
        val state = silentFor(1).let { it.copy(domain = it.domain.copy(
            batteries = it.domain.batteries + (BatteryCase to Received(BatteryValue(null, 4), 1_000, it.domain.generation)),
            cachedValues = dev.lelonio.square.airpods.runtime.storage.AirPodsPairValues(casePercent = dev.lelonio.square.airpods.runtime.storage.SavedCasePercent(35, 1_700_000_000_000)))) }
        val capsule = AirPodsUiBinding(state, {}, {}).capsule
        assertEquals(CaseBatteryReading(35, live = false), state.caseBatteryReading())
        assertEquals(35 to false, capsule.casePercent to capsule.caseLive)
        val gone = state.copy(enabled = false)
        assertNull("no earbuds, no reading", AirPodsUiBinding(gone, {}, {}).capsule.casePercent)
    }
    @Test fun afterADisconnectionNoOldChargeOfTheEarbudsIsShown() {
        val state = silentFor(300_000).let { it.copy(domain = it.domain.copy(stage = AacpStage.CLOSED, generation = it.domain.generation + 1)) }
        assertNull(state.capsuleBatteryReading())
    }

    /** G3b-20: only the size of the text may change the pictures, never the charge. */
    @Test @Config(qualifiers = "w360dp-h800dp-mdpi")
    fun thePicturesKeepTheirSizeAndDistanceWhateverTheCharge() {
        val right = androidx.compose.runtime.mutableStateOf(50)
        val fontScale = androidx.compose.runtime.mutableStateOf(1f)
        compose.setContent {
            SquareTheme(darkTheme = false, amoled = false, systemBars = false) {
                CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides
                    androidx.compose.ui.unit.Density(1f, fontScale.value)) {
                    val base = uiFixture()
                    fun at(percent: Int) = Received(BatteryValue(percent, 2), 1_000, base.domain.generation)
                    AirPodsBatteryView(base.copy(domain = base.domain.copy(batteries =
                        mapOf(BatteryLeft to at(50), BatteryRight to at(right.value), BatteryCase to at(90)))))
                }
            }
        }
        fun picture(name: String) = compose.onNodeWithTag("airpods-picture-$name", useUnmergedTree = true)
            .fetchSemanticsNode().let { it.positionInRoot to it.size }
        for (scale in listOf(1f, 1.5f, 2f)) {
            fun measured(charge: Int): Pair<androidx.compose.ui.unit.IntSize, androidx.compose.ui.unit.IntSize> {
                compose.runOnIdle { fontScale.value = scale; right.value = charge }
                compose.waitForIdle()
                val (budsAt, buds) = picture("buds"); val (caseAt, case) = picture("case")
                assertTrue("text $scale, charge $charge: ${caseAt.x - budsAt.x - buds.width} between the pictures",
                    caseAt.x - (budsAt.x + buds.width) >= 16f)
                return buds to case
            }
            assertEquals("text $scale", measured(50), measured(60))
        }
    }
}
