// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.lelonio.square.R
import dev.lelonio.square.playback.soloist.SoloistGuideProblem
import dev.lelonio.square.playback.soloist.SoloistPairPhase
import dev.lelonio.square.ui.player.PlayerPanel
import dev.lelonio.square.ui.player.PlayerPanelSection
import dev.lelonio.square.ui.settings.WatchInstallField
import dev.lelonio.square.ui.soloist.SoloistDownloadAction
import dev.lelonio.square.ui.soloist.SoloistKeyField
import dev.lelonio.square.ui.soloist.SoloistPairAction
import dev.lelonio.square.ui.soloist.soloistPairAction
import dev.lelonio.square.ui.soloist.soloistPairPendingLabel
import dev.antigravity.fluidengine.ui.fluid.action.FluidActionState
import dev.lelonio.square.ui.theme.SquareTheme
import java.util.Locale
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Salto Estetico review: on a 360 dp phone with the text at 200%, in all eight languages, nothing
 * the new components show is cut. Real text measurement (native graphics), the app's own theme and
 * the widths the screens really give:
 *
 * - the fields' errors (the watch's three fields, 284 dp: 360 − 2×20 of the settings page − 2×18 of
 *   the rows; the Soloist key, 328 dp: 360 − 2×16 of the guide's page) are whole, in the engine's
 *   pill, which wraps since engine R38 (FY-64);
 * - the droplets (download and pairing, every state) stay inside the guide's 328 dp with their words
 *   whole, wrapping when they must since engine R38 (FY-61);
 * - the player's three tabs keep whole words, or give them up for their glyphs when the three do not fit
 *   (G2-42): the words are then the glyphs' names, and never a word cut by the edge.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "w360dp-h800dp-mdpi")
class SaltoNarrowPhoneTest {
    @get:Rule val compose = createComposeRule()
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private val languages = listOf("en", "it", "de", "es", "fr", "hi", "pt", "tr")
    private val watchFieldWidth = 284.dp
    private val guideWidth = 328.dp

    private fun localized(language: String): Context {
        val configuration = Configuration(context.resources.configuration)
        configuration.setLocale(Locale.forLanguageTag(language))
        return context.createConfigurationContext(configuration)
    }

    /** The app's theme at 200% text, with no motion so every width is the one it settles on. */
    @Composable private fun Host(content: @Composable () -> Unit) {
        SquareTheme(darkTheme = false, amoled = false, systemBars = false) {
            val backdrop = rememberGlassBackdrop()
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalGlassBackdrop provides backdrop,
                LocalFluidMotionPolicy provides FluidMotionPolicy(0f),
                LocalDensity provides Density(density.density, fontScale = 2f),
            ) {
                Column(Modifier.verticalScroll(rememberScrollState())) { content() }
            }
        }
    }

    /** Everything inside reads its words in [language]. */
    @Composable private fun InLanguage(language: String, content: @Composable () -> Unit) {
        val local = remember(language) { localized(language) }
        CompositionLocalProvider(
            LocalContext provides local,
            LocalResources provides local.resources,
            LocalConfiguration provides local.resources.configuration,
        ) { content() }
    }

    private fun layouts(node: SemanticsNode): List<TextLayoutResult> {
        val out = mutableListOf<TextLayoutResult>()
        node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(out)
        return out
    }

    /** Every node that shows [text] has it whole: no line cut, no ellipsis. At least one shows it. */
    private fun assertWhole(text: String, where: String) {
        val nodes = compose.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes()
            .filter { layouts(it).isNotEmpty() }
        assertTrue("$where: «$text» is not on screen", nodes.isNotEmpty())
        for (node in nodes) for (layout in layouts(node)) {
            assertFalse("$where: «$text» is cut: ${describe(layout)}", cut(layout))
        }
    }

    /**
     * Whether some of the text is not seen: a line ends in «…», the lines ran past the limit, a
     * character is left out, or a line or the last line's bottom reaches past the box.
     *
     * Not [TextLayoutResult.hasVisualOverflow]: for Devanagari the paragraph is laid out wider than
     * the box the text ends up in (its intrinsic width is measured apart from the shaping), so the
     * flag is raised for a single line that is whole and inside the box.
     */
    private fun cut(layout: TextLayoutResult): Boolean {
        val last = layout.lineCount - 1
        return layout.multiParagraph.didExceedMaxLines ||
            (0..last).any { layout.isLineEllipsized(it) } ||
            layout.getLineEnd(last) < layout.layoutInput.text.length ||
            (0..last).any { layout.getLineRight(it) > layout.size.width + 0.5f } ||
            layout.getLineBottom(last) > layout.size.height + 0.5f
    }

    private fun describe(layout: TextLayoutResult) =
        "lines=${layout.lineCount} size=${layout.size} paragraph=${layout.multiParagraph.width}x${layout.multiParagraph.height} " +
            "overflowW=${layout.didOverflowWidth} overflowH=${layout.didOverflowHeight} " +
            "exceeded=${layout.multiParagraph.didExceedMaxLines} " +
            "ellipsized=${(0 until layout.lineCount).map { layout.isLineEllipsized(it) }} " +
            "rights=${(0 until layout.lineCount).map { layout.getLineRight(it) }} " +
            "ends=${(0 until layout.lineCount).map { layout.getLineEnd(it) }}/${layout.layoutInput.text.length}"

    @Test fun `the fields' errors are whole, in the pill`() {
        val watch = listOf(R.string.salto_watch_code_invalid, R.string.watch_install_not_found)
        val key = listOf(
            R.string.soloist_guide_key_refused, R.string.soloist_guide_key_account_refused, R.string.soloist_guide_key_failed,
        )
        compose.setContent {
            Host {
                for (language in languages) InLanguage(language) {
                    for (message in watch) Box(Modifier.width(watchFieldWidth)) {
                        WatchInstallField(value = "", onValueChange = {}, label = R.string.watch_install_code, error = message)
                    }
                    for (message in key) Box(Modifier.width(guideWidth)) {
                        SoloistKeyField(value = "", onValueChange = {}, error = message)
                    }
                }
            }
        }
        compose.waitForIdle()
        for (language in languages) {
            val words = localized(language)
            for (message in watch + key) {
                val text = words.getString(message)
                assertWhole(text, language)
                // Shown by the engine's pill (a polite live region carrying the error), not by a red line.
                val pill = SemanticsMatcher.expectValue(SemanticsProperties.Error, text) and
                    SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)
                assertTrue(
                    "$language: «$text» is not in the pill",
                    compose.onAllNodes(hasText(text) and hasAnyAncestor(pill), useUnmergedTree = true)
                        .fetchSemanticsNodes().isNotEmpty(),
                )
            }
        }
    }

    @Test fun `the droplets stay inside the guide in every state, with their words whole`() {
        // download: done, downloading, failed; pairing: done, pairing, problem
        val downloads = listOf(Triple(false, false, false), Triple(false, true, false), Triple(true, false, false), Triple(false, false, true))
        val pairings = listOf<Triple<Boolean, Boolean, SoloistGuideProblem?>>(
            Triple(false, false, null), Triple(false, true, null), Triple(true, false, null),
            Triple(false, false, SoloistGuideProblem.PAIRING_TIMED_OUT),
            // Connected (14/12): «Starting Soloist» while Fluidify reaches it, «Retry» once it could not.
            Triple(false, false, null), Triple(false, false, SoloistGuideProblem.NO_CONTROL),
        )
        val phases = listOf(
            SoloistPairPhase.NOT_CONNECTED, SoloistPairPhase.WAITING_FOR_PC, SoloistPairPhase.READY,
            SoloistPairPhase.NOT_CONNECTED, SoloistPairPhase.CONNECTED_NO_CHANNEL, SoloistPairPhase.CONNECTED_UNREACHABLE,
        )
        val tags = mutableListOf<String>()
        compose.setContent {
            Host {
                for (language in languages) InLanguage(language) {
                    downloads.forEachIndexed { i, (done, downloading, failed) ->
                        Guide {
                            SoloistDownloadAction(done, downloading, failed, onClick = {},
                                modifier = Modifier.align(Alignment.CenterHorizontally).testTag("download-$language-$i"))
                        }
                    }
                    pairings.forEachIndexed { i, (done, pairing, problem) ->
                        Guide {
                            SoloistPairAction(done, pairing, problem, phases[i], onClick = {},
                                modifier = Modifier.align(Alignment.CenterHorizontally).testTag("pair-$language-$i"))
                        }
                    }
                }
            }
        }
        for (language in languages) {
            downloads.indices.forEach { tags += "download-$language-$it" }
            pairings.indices.forEach { tags += "pair-$language-$it" }
        }
        compose.mainClock.advanceTimeBy(3_000)
        compose.waitForIdle()
        val limit = with(compose.density) { guideWidth.toPx() }
        fun check(tag: String, label: String) {
            val width = compose.onNodeWithTag(tag).fetchSemanticsNode().size.width
            assertTrue("$tag is $width px, the guide $limit px", width <= limit + 1f)
            // Since engine R38 (FY-61) a label too long for one line wraps and the capsule grows: the
            // words the droplet shows are whole, never cut with «…».
            val nodes = compose.onAllNodes(hasText(label) and hasAnyAncestor(hasTestTag(tag)), useUnmergedTree = true)
                .fetchSemanticsNodes().filter { layouts(it).isNotEmpty() }
            assertTrue("$tag: «$label» is not shown", nodes.isNotEmpty())
            for (node in nodes) for (layout in layouts(node)) {
                assertFalse("$tag: «$label» is cut: ${describe(layout)}", cut(layout))
            }
        }
        for (language in languages) {
            val words = localized(language)
            downloads.forEachIndexed { i, (done, downloading, failed) ->
                check("download-$language-$i", words.getString(when {
                    done -> R.string.salto_soloist_downloaded
                    downloading -> R.string.salto_soloist_downloading
                    failed -> R.string.soloist_retry
                    else -> R.string.soloist_guide_download_button
                }))
            }
            pairings.forEachIndexed { i, (done, pairing, problem) ->
                check("pair-$language-$i", words.getString(when (soloistPairAction(done, pairing, problem, phases[i])) {
                    is FluidActionState.Succeeded -> R.string.salto_soloist_connected
                    is FluidActionState.Working -> soloistPairPendingLabel(phases[i])
                    is FluidActionState.Failed -> R.string.soloist_retry
                    else -> R.string.soloist_guide_pair_start
                }))
            }
        }
    }

    @Composable private fun Guide(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
        Box(Modifier.width(guideWidth)) { Column(Modifier.fillMaxWidth(), content = content) }
    }

    @Test fun `the player's tabs keep whole words`() {
        compose.setContent {
            Host {
                for (language in languages) InLanguage(language) {
                    Box(Modifier.width(360.dp)) {
                        PlayerPanelSection(
                            panel = PlayerPanel.NONE,
                            onSelect = {},
                            queue = emptyList(),
                            lyrics = null,
                            lyricsLoading = false,
                            positionMs = remember { mutableStateOf(0L) },
                            onPlayQueueItem = {},
                            onSeek = {},
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        for (language in languages) {
            val words = localized(language)
            for (label in listOf(R.string.cover, R.string.lyrics, R.string.info_panel)) {
                val text = words.getString(label)
                val named = compose.onAllNodes(hasContentDescription(text) and hasAnyAncestor(hasTestTag("player-panel-tabs")))
                    .fetchSemanticsNodes()
                if (named.isNotEmpty()) {
                    // The glyph alone, as wide on the screen as it was laid out.
                    assertTrue("$language: the glyph of «$text» is cut", named.any { it.boundsInRoot.width >= it.size.width - 1f })
                    continue
                }
                val nodes = compose.onAllNodes(hasText(text) and hasAnyAncestor(hasTestTag("player-panel-tabs")), useUnmergedTree = true)
                    .fetchSemanticsNodes().filter { layouts(it).isNotEmpty() }
                assertTrue("$language: «$text» is not in the tabs", nodes.isNotEmpty())
                // The tabs draw each word more than once: at rest, through the lens and under the
                // accent. The copies under the lens are clipped to it by design; the word read at
                // rest is the one that must be whole.
                val whole = nodes.filter { node -> layouts(node).none { cut(it) } }
                assertTrue(
                    "$language: «$text» is cut in every copy: " +
                        nodes.flatMap { layouts(it) }.joinToString { describe(it) },
                    whole.isNotEmpty(),
                )
            }
        }
    }

}
