// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.airpods

import android.app.Application
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.compose.ui.graphics.toArgb
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import dev.lelonio.square.R
import dev.lelonio.square.airpods.*
import dev.lelonio.square.airpods.protocol.*
import dev.lelonio.square.ui.theme.SquareTheme
import dev.antigravity.fluidengine.ui.fluid.*
import dev.lelonio.square.ui.FluidifyTrace
import dev.lelonio.square.ui.airpods.host.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [36], qualifiers = "it-w360dp-h800dp-mdpi")
class S25AirPodsTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private fun mount(content: @Composable () -> Unit) {
        compose.setContent {
            SquareTheme(darkTheme = true, amoled = false, systemBars = false) {
                Column(Modifier.width(296.dp)) { content() }
            }
        }
    }

    @Test fun manualSetupBelongsToDiagnostics() {
        val page = mutableStateOf(AirPodsSettingsPage.Main)
        mount { AirPodsSettingsContent(uiFixture(), {}, page = page.value) }
        compose.onNodeWithTag("airpods-open-Setup").assertDoesNotExist()
        compose.runOnIdle { page.value = AirPodsSettingsPage.Diagnostics }
        compose.onNodeWithTag("airpods-open-Setup").performScrollTo().assertHasClickAction()
    }

    @Test fun setupShowsLiveConnection() {
        mount { AirPodsSettingsContent(uiFixture(), {}, page = AirPodsSettingsPage.Setup) }
        compose.onNodeWithText(context.getString(R.string.airpods_feature_connected)).assertIsDisplayed()
    }

    @Test fun conversationDependsOnMasterEvenWithDeviceWritePermission() {
        val state = uiFixture().copy(availability = listOf("property.CONVERSATION",
            "local.CA_DUCK.enable", "local.CA_PAUSE.enable").associateWith { UiAvailability(true) })
        mount { AirPodsQuickContent(state) { fail("Blocked switch dispatched") } }
        compose.onNodeWithTag("airpods-switch-CONVERSATION").assertIsNotEnabled()
            .assert(hasContentDescription(context.getString(R.string.airpods_reason_automations_off), substring = true))
        assertNull(featureDescriptions["aacp.conversation_detect_config"])
    }

    @Test fun italianLabelsFitEvenWhenTheFourSlotsAreNarrow() {
        mount { ModeControl(uiFixture(), {}, "quick") }
        compose.onNodeWithTag("quick-legend").assertDoesNotExist()
        compose.onNodeWithTag("quick-labels").assertIsDisplayed()
        val text = context.getString(R.string.airpods_feature_mode_anc)
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNode(hasText("Cancellazione", substring = true) and SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult),
            useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        assertEquals(text, layout.layoutInput.text.text.replace('\n', ' '))
        assertTrue(layout.lineCount <= 2)
        assertFalse(layout.hasVisualOverflow)
    }

    @Test fun aLongNameBreaksWithAHyphen() = noWordIsCut()
    @Test @Config(qualifiers = "de-w360dp-h800dp-mdpi") fun aLongGermanNameBreaksWithAHyphen() = noWordIsCut()
    @Test @Config(qualifiers = "en-w360dp-h800dp-mdpi") fun aLongEnglishNameBreaksWithAHyphen() = noWordIsCut()
    @Test @Config(qualifiers = "es-w360dp-h800dp-mdpi") fun aLongSpanishNameBreaksWithAHyphen() = noWordIsCut()
    @Test @Config(qualifiers = "fr-w360dp-h800dp-mdpi") fun aLongFrenchNameBreaksWithAHyphen() = noWordIsCut()
    @Test @Config(qualifiers = "pt-w360dp-h800dp-mdpi") fun aLongPortugueseNameBreaksWithAHyphen() = noWordIsCut()
    @Test @Config(qualifiers = "tr-w360dp-h800dp-mdpi") fun aLongTurkishNameBreaksWithAHyphen() = noWordIsCut()
    @Test @Config(qualifiers = "hi-w360dp-h800dp-mdpi") fun aLongHindiNameBreaksWithAHyphen() = noWordIsCut()

    /** «Trasparenz / a», «Geräusc / hunterdr / ückung»: a line ends at a space or at a hyphen. */
    private fun noWordIsCut() {
        var scale by mutableFloatStateOf(1.3f)
        mount {
            CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides
                androidx.compose.ui.unit.Density(1f, scale)) { ModeControl(uiFixture(), {}, "quick") }
        }
        for (size in listOf(1.3f, 1.5f, 2f)) {
            compose.runOnIdle { scale = size }
            for (mode in ListeningMode.entries) {
                val layouts = mutableListOf<TextLayoutResult>()
                compose.onNodeWithTag("quick-label-${mode.wire}", useUnmergedTree = true)
                    .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
                val layout = layouts.single()
                val text = layout.layoutInput.text.text
                for (line in 0 until layout.lineCount - 1) {
                    val end = layout.getLineEnd(line)
                    assertTrue("«$text» at $size is cut at $end", text[end - 1] == '\u00AD' || text[end - 1].isWhitespace() || text[end].isWhitespace())
                }
            }
        }
    }

    @Test fun aNameWithNoRoomIsSaidShorterAndNotCutInHalf() {
        mount {
            CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides
                androidx.compose.ui.unit.Density(1f, 2f)) { ModeControl(uiFixture(), {}, "quick") }
        }
        // G3-48: «Cancella / zione del / rumore», cut in the middle of a word with no hyphen.
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithTag("quick-label-${ListeningMode.ANC.wire}", useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        val text = layout.layoutInput.text.text
        for (line in 0 until layout.lineCount - 1) {
            val end = layout.getLineEnd(line)
            assertTrue("«$text» is cut at $end", text[end - 1] == '\u00AD' || text[end - 1].isWhitespace() || text[end].isWhitespace())
        }
        assertFalse(layout.hasVisualOverflow)
        // The mark keeps the whole name for TalkBack.
        compose.onNodeWithTag("quick-${ListeningMode.ANC.wire}", useUnmergedTree = true)
            .assert(hasText(context.getString(R.string.airpods_feature_mode_anc)))
    }

    @OptIn(com.github.takahirom.roborazzi.ExperimentalRoborazziApi::class)
    @Test @Config(qualifiers = "it-w412dp-h892dp-420dpi")
    fun wholePicturesFitBelowTheTitleAndAboveTheRingsOnS25() {
        val density = 420f / 160
        // At 420 dpi a 95 px status inset puts the Liquid bar's lower edge at y=385.
        val status = 95f
        val base = uiFixture()
        val state = base.copy(domain = base.domain.copy(batteries = mapOf(
            4 to Received(BatteryValue(97, 2), 1000, 7), 2 to Received(BatteryValue(98, 1), 1000, 7),
            8 to Received(BatteryValue(99, 1), 1000, 7))))
        compose.setContent {
            SquareTheme(darkTheme = true, amoled = false, systemBars = false) {
                val backdrop = rememberGlassBackdrop()
                CompositionLocalProvider(LocalGlassBackdrop provides backdrop,
                    androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density, 1f)) {
                    Box(Modifier.requiredSize((1080 / density).dp, (2340 / density).dp).testTag("s25")) {
                        AirPodsSettingsPages(state, {}, PaddingValues(top = (status / density).dp), backdrop, {})
                    }
                }
            }
        }
        val path = java.io.File("build/final-product-layout/s25-pictures.png")
        path.parentFile?.mkdirs()
        compose.onRoot().captureRoboImage(path.path,
            roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record))
        val screen = compose.onNodeWithTag("s25").fetchSemanticsNode()
        assertEquals(1080, screen.size.width)
        assertEquals(2340, screen.size.height)
        // The bar is clear until the page scrolls: what the pictures must be clear of is the page's own large title.
        val barBottom = largeTitle().bottom
        val header = compose.onNodeWithTag("airpods-summary").fetchSemanticsNode().boundsInRoot
        val rings = compose.onAllNodesWithTag("airpods-ring", useUnmergedTree = true)
            .assertCountEquals(3).fetchSemanticsNodes().map { it.boundsInRoot }
        // The three-reading layout: one line for the three rings.
        rings.forEach { assertEquals(rings.first().top, it.top, 1f) }
        val pictures = listOf("buds", "case").map {
            compose.onNodeWithTag("airpods-picture-$it", useUnmergedTree = true).fetchSemanticsNode()
        }
        for (picture in pictures) {
            val rect = androidx.compose.ui.geometry.Rect(picture.positionInRoot,
                androidx.compose.ui.geometry.Size(picture.size.width.toFloat(), picture.size.height.toFloat()))
            assertTrue("bar=$barBottom, header=$header, pictures=${pictures.map { it.positionInRoot to it.size }}, rings=$rings",
                rect.top >= barBottom && rect.top >= header.top && rect.left >= header.left && rect.right <= header.right &&
                    rect.bottom <= rings.minOf { it.top } - 12 * density)
            assertEquals(rect, picture.boundsInRoot)
            assertTrue(rect.height > 80 * density)
        }
    }

    /** The name of the page in front (the main one is still under it) as the settings have it: large, on the left margin, under the row of the bar (Alessio, 21/12). */
    private fun largeTitle(): androidx.compose.ui.geometry.Rect =
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading), useUnmergedTree = true)
            .fetchSemanticsNodes().filter { node ->
                val layouts = mutableListOf<TextLayoutResult>()
                node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
                layouts.firstOrNull()?.layoutInput?.style?.fontSize?.value == 34f
            }.also { assertTrue("no large title", it.isNotEmpty()) }.last().boundsInRoot

    /** 17/12 on the S25: the bar's scroll edge hid «Collegate» and the first lines of Diagnostics. */
    @Test @Config(qualifiers = "it-w412dp-h892dp-420dpi")
    fun everyInnerPageStartsBelowTheBarOnS25() {
        val density = 420f / 160
        val status = 95f
        val state = uiFixture().copy(diagnostics = listOf("AUDIO_MOVED_OTHER_DEVICE"))
        val pages = AirPodsSettingsPage.entries - setOf(AirPodsSettingsPage.Main, AirPodsSettingsPage.AdaptiveStrength)
        val shown = mutableStateOf(pages.first())
        compose.setContent {
            SquareTheme(darkTheme = true, amoled = false, systemBars = false) {
                val backdrop = rememberGlassBackdrop()
                CompositionLocalProvider(LocalGlassBackdrop provides backdrop,
                    LocalFluidMotionPolicy provides FluidMotionPolicy(0f),
                    androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density, 1f)) {
                    Box(Modifier.requiredSize((1080 / density).dp, (2340 / density).dp).testTag("s25")) {
                        key(shown.value) {
                            AirPodsSettingsPages(state, {}, PaddingValues(top = (status / density).dp), backdrop, {},
                                start = shown.value)
                        }
                    }
                }
            }
        }
        for (page in pages) {
            compose.runOnIdle { shown.value = page }
            compose.waitForIdle()
            val screen = compose.onNodeWithTag("s25").fetchSemanticsNode().positionInRoot
            val title = largeTitle()
            assertTrue("$page: $title is under the bar's row", title.top >= screen.y + status + density * FluidScreenDefaults.ControlRowHeight.value - 1f)
            assertEquals("$page: $title is not on the margin", screen.x + 20 * density, title.left, density)
            val barBottom = title.bottom
            val inside = compose.onAllNodes(hasAnyAncestor(hasTestTag("airpods-page-$page")), useUnmergedTree = true)
                .fetchSemanticsNodes()
            assertTrue("$page has no content", inside.isNotEmpty())
            val first = inside.minOf { it.positionInRoot.y }
            assertTrue("$page starts at $first, under the bar that ends at $barBottom", first >= barBottom - 1f)
        }
    }

    @Test fun caseBudAndNewerBatteryKeepTheChargingBolt() {
        val base = uiFixture()
        for (sample in listOf(EarSample(0, 2), EarSample(2, 0), EarSample(0, 0))) {
            val state = base.copy(domain = base.domain.copy(
                ears = Received(sample, 1000, 7),
                batteries = mapOf(4 to Received(BatteryValue(97, 1), 1001, 7),
                    2 to Received(BatteryValue(95, 5), 999, 7))))
            assertEquals(1, state.freshBattery(4)?.status)
            assertEquals(if (sample.normalized == EarState.BOTH) 2 else 5, state.freshBattery(2)?.status)
        }
    }

    @Test fun emptyMessageWaitsForManualLoad() {
        mount { AirPodsSettingsContent(uiFixture().copy(candidates = emptyList()), {}, page = AirPodsSettingsPage.Setup) }
        compose.onNodeWithText(context.getString(R.string.airpods_feature_no_candidates)).assertDoesNotExist()
    }

    @Test fun wornBudsOverrideAnOldChargingPacket() {
        val base = uiFixture()
        val state = base.copy(domain = base.domain.copy(
            ears = Received(EarSample(0, 0), 1001, 7),
            batteries = mapOf(4 to Received(BatteryValue(97, 1), 1000, 7),
                2 to Received(BatteryValue(95, 5), 1000, 7), 8 to Received(BatteryValue(65, 1), 1000, 7))))
        assertEquals(BatteryValue(97, 2), state.freshBattery(4))
        assertEquals(BatteryValue(95, 2), state.freshBattery(2))
        assertEquals(BatteryValue(65, 1), state.freshBattery(8))
        assertEquals(1, state.domain.batteries[4]?.value?.status)
    }

    /** N-2: what a row of the setup says is read, and has the words' accent and not the icons'. */
    @Test fun aSetupActionIsWrittenInTheWordsAccent() {
        var word = androidx.compose.ui.graphics.Color.Unspecified
        var shape = word
        val lavender = androidx.compose.ui.graphics.Color(0xFFB9A7E8)
        compose.setContent {
            androidx.compose.runtime.CompositionLocalProvider(dev.lelonio.square.ui.theme.LocalPageTone provides
                dev.lelonio.square.ui.theme.PictureTone(lavender, lavender)) {
                dev.lelonio.square.ui.theme.SquareTheme(seed = lavender, darkTheme = false, amoled = false, systemBars = false) {
                    word = dev.lelonio.square.ui.actionAccent(word = true)
                    shape = dev.lelonio.square.ui.actionAccent(word = false)
                    SetupButton(uiFixture().copy(availability = mapOf("setup.INFORMATION" to UiAvailability(true))),
                        SetupAction.INFORMATION, R.string.airpods_feature_connect, dispatch = {})
                }
            }
        }
        compose.waitForIdle()
        val text = compose.onNodeWithTag("airpods-setup-INFORMATION").fetchSemanticsNode()
            .config[androidx.compose.ui.semantics.SemanticsProperties.Text].first()
        assertTrue("two colours", dev.lelonio.square.ui.Oklch.distance(word, shape) > 0.02f)
        assertEquals(word, text.spanStyles.first().item.color)
    }

    @OptIn(com.github.takahirom.roborazzi.ExperimentalRoborazziApi::class)
    @Test fun nearlyFullRingsPaintTheArcInsideTheCanvas() {
        var ink = 0
        mount {
            ink = dev.lelonio.square.ui.actionAccent(word = false).toArgb()
            Row {
                AirPodsBatteryIndicator(97, 2)
                AirPodsBatteryIndicator(95, 2)
            }
        }
        compose.waitForIdle()
        val path = java.io.File("build/final-product-layout/s25-rings.png")
        path.parentFile.mkdirs()
        compose.onRoot().captureRoboImage(path.path,
            roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record))
        val image = android.graphics.BitmapFactory.decodeFile(path.path)
        val rings = compose.onAllNodesWithTag("airpods-ring", useUnmergedTree = true)
            .assertCountEquals(2).fetchSemanticsNodes()
        for (ring in rings) {
            val rect = ring.boundsInRoot
            val radius = rect.width / 2 - 2
            val painted = (0 until 360 step 5).count { degrees ->
                val angle = Math.toRadians(degrees.toDouble())
                val x = (rect.center.x + radius * kotlin.math.cos(angle)).toInt()
                val y = (rect.center.y + radius * kotlin.math.sin(angle)).toInt()
                image.getPixel(x, y) == ink
            }
            assertTrue("Painted $painted of 72 points", painted >= 64)
        }
    }

    @Test fun changingPhoneVolumeDoesNotRecomposeTheOpenPane() {
        val values = mutableStateOf(uiFixture())
        val host = AirPodsHost(context, null)
        val binding = AirPodsHostBinding(AirPodsUiBinding(values, {}, {}), host, true, null, {})
        mount {
            val modal = rememberFluidGlassModalHostState()
            val backdrop = rememberGlassBackdrop()
            CompositionLocalProvider(LocalFluidGlassModalHostState provides modal,
                LocalGlassBackdrop provides backdrop, LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
                AirPodsHostQuick(binding) {}
                FluidGlassModalHost(modal, backdrop = backdrop)
            }
        }
        compose.onNodeWithTag("airpods-all-settings").assertExists()
        val before = FluidifyTrace.count("airpods-quick")
        repeat(5) { step -> compose.runOnIdle { values.value = values.value.copy(localVolumePercent = 40 + step) } }
        compose.runOnIdle {
            assertEquals(0, FluidifyTrace.count("airpods-quick") - before)
            host.close()
        }
    }

    @Test @Config(qualifiers = "de-w360dp-h800dp-mdpi")
    fun germanNoiseLabelsRespectLargeText() = largeLabels("Geräuschunterdrückung")

    @Test @Config(qualifiers = "hi-w360dp-h800dp-mdpi")
    fun hindiNoiseLabelsRespectLargeText() = largeLabels("शोर कम करना")

    private fun largeLabels(anc: String) {
        assertEquals(anc, context.getString(R.string.airpods_feature_mode_anc))
        var scale by mutableFloatStateOf(1.5f)
        var minimum = 0f
        mount {
            CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides
                androidx.compose.ui.unit.Density(1f, scale)) {
                minimum = androidx.compose.material3.MaterialTheme.typography.labelSmall.fontSize.value * 0.8f
                ModeControl(uiFixture(), {}, "quick")
            }
        }
        for (size in listOf(1.5f, 2f)) {
            compose.runOnIdle { scale = size }
            for (mode in ListeningMode.entries) {
                val layouts = mutableListOf<TextLayoutResult>()
                compose.onNodeWithTag("quick-label-${mode.wire}", useUnmergedTree = true)
                    .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
                val layout = layouts.single()
                val font = layout.layoutInput.style.fontSize.value
                val text = layout.layoutInput.text.text
                assertTrue("$text at $size: $font < $minimum", font >= minimum)
                assertFalse("$text at $size: ${layout.lineCount} lines", layout.hasVisualOverflow)
                assertTrue(layout.lineCount <= 3)
                if (mode == ListeningMode.ANC) {
                    // Whole, or in the short name for where the whole one has no room (G3-48): never half of either.
                    val letters = { word: String -> word.filter { it.isLetter() || it.category.name.endsWith("MARK") } }
                    assertTrue("$text at $size", letters(text) in setOf(anc, context.getString(R.string.settings_airpods_anc_short)).map(letters))
                }
            }
        }
    }
}
