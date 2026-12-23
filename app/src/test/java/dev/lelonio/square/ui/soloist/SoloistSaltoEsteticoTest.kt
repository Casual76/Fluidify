// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.soloist

import android.app.Application
import android.app.assist.AssistStructure
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.view.ViewStructure
import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.platform.LocalView
import androidx.core.view.descendants
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.antigravity.fluidengine.ui.fluid.FluidConfirmationTestTags
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.action.FluidActionState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.lelonio.square.R
import dev.lelonio.square.playback.soloist.SoloistGuideProblem
import dev.lelonio.square.playback.soloist.SoloistPairPhase
import dev.lelonio.square.ui.theme.SquareTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.MutableState
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidSweepController
import dev.antigravity.fluidengine.ui.fluid.LocalFluidSweepController
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNull

/**
 * Salto Estetico in the Soloist guide: the droplet buttons that carry a step from «start» to its
 * tick or its «Retry», the key's error in the engine's pill, and «Soloist is ready», full screen,
 * once per configuration.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], application = Application::class, qualifiers = "w400dp-h800dp-mdpi")
class SoloistSaltoEsteticoTest {
    @get:Rule val compose = createComposeRule()
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Before fun fresh() = SoloistReady.resetForTest(context)

    @After fun clean() {
        SoloistReady.resetForTest(context)
        screenReader(false)
    }

    @Composable private fun Host(reducedMotion: Boolean = true, content: @Composable () -> Unit) {
        SquareTheme(darkTheme = false, amoled = false, systemBars = false) {
            val backdrop = rememberGlassBackdrop()
            CompositionLocalProvider(
                LocalGlassBackdrop provides backdrop,
                LocalFluidMotionPolicy provides FluidMotionPolicy(if (reducedMotion) 0f else 1f),
            ) {
                Box(Modifier.fillMaxSize()) { content() }
            }
        }
    }

    private fun screenReader(on: Boolean) {
        val manager = context.getSystemService(AccessibilityManager::class.java)
        shadowOf(manager).setTouchExplorationEnabled(on)
    }

    private fun string(id: Int) = context.getString(id)

    private fun localized(language: String): Context {
        val configuration = android.content.res.Configuration(context.resources.configuration)
        configuration.setLocale(java.util.Locale.forLanguageTag(language))
        return context.createConfigurationContext(configuration)
    }

    // ---- The droplets' states, from the facts the guide already has ------------------------------

    @Test fun `the download follows the guide's facts`() {
        assertEquals(FluidActionState.Idle, soloistDownloadAction(done = false, downloading = false, failed = false))
        assertTrue(soloistDownloadAction(done = false, downloading = true, failed = false) is FluidActionState.Working)
        // A new attempt after a failure is at work, not failed.
        assertTrue(soloistDownloadAction(done = false, downloading = true, failed = true) is FluidActionState.Working)
        assertEquals(FluidActionState.Failed, soloistDownloadAction(done = false, downloading = false, failed = true))
        assertEquals(FluidActionState.Succeeded, soloistDownloadAction(done = true, downloading = false, failed = true))
    }

    @Test fun `the pairing follows the guide's facts`() {
        assertEquals(FluidActionState.Idle, soloistPairAction(done = false, pairing = false, problem = null))
        assertTrue(soloistPairAction(done = false, pairing = true, problem = null) is FluidActionState.Working)
        // «Does not start» wins over a pairing still said to be under way, as the old branches did.
        assertEquals(
            FluidActionState.Failed,
            soloistPairAction(done = false, pairing = true, problem = SoloistGuideProblem.NOT_STARTING),
        )
        assertEquals(
            FluidActionState.Failed,
            soloistPairAction(done = false, pairing = false, problem = SoloistGuideProblem.PAIRING_TIMED_OUT),
        )
        // A new attempt after a timeout is at work again.
        assertTrue(
            soloistPairAction(done = false, pairing = true, problem = SoloistGuideProblem.PAIRING_TIMED_OUT)
                is FluidActionState.Working,
        )
        assertEquals(
            FluidActionState.Succeeded,
            soloistPairAction(done = true, pairing = false, problem = SoloistGuideProblem.NOT_STARTING),
        )
        // Connected by the PC (14/12): at work while Fluidify reaches Soloist, «Retry» once it could not.
        assertTrue(
            soloistPairAction(done = false, pairing = false, problem = null, phase = SoloistPairPhase.CONNECTED_NO_CHANNEL)
                is FluidActionState.Working,
        )
        assertEquals(
            FluidActionState.Failed,
            soloistPairAction(done = false, pairing = false, problem = SoloistGuideProblem.NO_CONTROL,
                phase = SoloistPairPhase.CONNECTED_UNREACHABLE),
        )
    }

    @Test fun `the droplet seen at work stays for the tick, also when the guide opened while Soloist was starting`() {
        assertTrue(soloistPairSawWorking(pairing = true, phase = SoloistPairPhase.WAITING_FOR_PC))
        // Reopened after «Retry» (connected, Fluidify starting Soloist): no pairing, but at work all the same.
        assertTrue(soloistPairSawWorking(pairing = false, phase = SoloistPairPhase.CONNECTED_NO_CHANNEL))
        assertFalse(soloistPairSawWorking(pairing = false, phase = SoloistPairPhase.NOT_CONNECTED))
        assertFalse(soloistPairSawWorking(pairing = false, phase = SoloistPairPhase.READY))
    }

    @Test fun `«Forget and connect again» is offered when connected and Soloist cannot be reached or does not start`() {
        assertTrue(soloistPairOffersForget(done = false, SoloistGuideProblem.NO_CONTROL, SoloistPairPhase.CONNECTED_UNREACHABLE))
        // The review of 14/12: connected, and Soloist does not start, had only «Retry».
        assertTrue(soloistPairOffersForget(done = false, SoloistGuideProblem.NOT_STARTING, SoloistPairPhase.CONNECTED_NO_CHANNEL))
        // Not connected: «Retry» pairs again, nothing to forget.
        assertFalse(soloistPairOffersForget(done = false, SoloistGuideProblem.NOT_STARTING, SoloistPairPhase.NOT_CONNECTED))
        assertFalse(soloistPairOffersForget(done = false, SoloistGuideProblem.NOT_STARTING, SoloistPairPhase.WAITING_FOR_PC))
        assertFalse(soloistPairOffersForget(done = false, null, SoloistPairPhase.CONNECTED_NO_CHANNEL))
        assertFalse(soloistPairOffersForget(done = true, SoloistGuideProblem.NO_CONTROL, SoloistPairPhase.READY))
        // Another account has its own, filled button.
        assertFalse(soloistPairOffersForget(done = false, SoloistGuideProblem.OTHER_ACCOUNT, SoloistPairPhase.NOT_CONNECTED))
    }

    @Test fun `the pairing step says what is true, and never «connect» once connected`() {
        // The droplet's working words: the PC awaited, or (connected) Soloist starting.
        assertEquals(R.string.salto_soloist_waiting_pc, soloistPairPendingLabel(SoloistPairPhase.WAITING_FOR_PC))
        assertEquals(R.string.salto_soloist_waiting_pc, soloistPairPendingLabel(SoloistPairPhase.NOT_CONNECTED))
        for (connected in listOf(SoloistPairPhase.CONNECTED_NO_CHANNEL, SoloistPairPhase.CONNECTED_UNREACHABLE, SoloistPairPhase.READY)) {
            assertEquals(R.string.salto_soloist_starting, soloistPairPendingLabel(connected))
            // «Connect» is the droplet's word at rest only, and a connected step is never at rest.
            assertTrue(connected.name, soloistPairAction(false, false, null, connected) != FluidActionState.Idle)
        }
        assertEquals(FluidActionState.Succeeded, soloistPairAction(false, false, null, SoloistPairPhase.READY))
        assertEquals(FluidActionState.Failed, soloistPairAction(false, false, null, SoloistPairPhase.CONNECTED_UNREACHABLE))
        assertEquals(FluidActionState.Idle, soloistPairAction(false, false, null, SoloistPairPhase.NOT_CONNECTED))
        // The line under it.
        assertEquals(R.string.soloist_guide_pairing, soloistPairStatusText(SoloistPairPhase.WAITING_FOR_PC, null))
        assertEquals(R.string.soloist_guide_pair_channel, soloistPairStatusText(SoloistPairPhase.CONNECTED_NO_CHANNEL, null))
        assertNull(soloistPairStatusText(SoloistPairPhase.CONNECTED_UNREACHABLE, SoloistGuideProblem.NO_CONTROL))
        assertEquals(R.string.soloist_guide_paired, soloistPairStatusText(SoloistPairPhase.READY, null))
        assertNull(soloistPairStatusText(SoloistPairPhase.NOT_CONNECTED, null))
        // The words, in all eight languages: the three states, none of them asking to connect.
        for (language in listOf("en", "it", "de", "es", "fr", "hi", "pt", "tr")) {
            val words = localized(language)
            // The droplet's word at rest (the guide's own since engine R38, FY-61), as words of their own.
            val connect = Regex("^" + Regex.escape(words.getString(R.string.soloist_guide_pair_start)) + "(?![\\p{L}\\p{M}])")
            for (id in listOf(
                R.string.soloist_guide_pairing, R.string.soloist_guide_pair_channel, R.string.soloist_problem_no_control,
                R.string.soloist_guide_paired, R.string.soloist_guide_pair_title_connected, R.string.soloist_guide_pair_blocked_connected,
                R.string.salto_soloist_waiting_pc, R.string.salto_soloist_starting,
            )) {
                val text = words.getString(id)
                assertTrue("$language/$id is empty", text.isNotBlank())
                assertFalse("$language/$id asks to connect: $text", connect.containsMatchIn(text))
            }
        }
        val italian = localized("it")
        assertEquals("Collegato, ma Fluidify non riesce a parlare con Soloist.", italian.getString(R.string.soloist_problem_no_control))
        assertTrue(italian.getString(R.string.soloist_guide_pairing).startsWith("Apri Spotify su un altro dispositivo"))
    }

    @Test fun `the key's step has its own button to Spotify's site, filled until a key is typed`() {
        val prominent = mutableStateOf(true)
        var taps = 0
        compose.setContent { Host { SoloistKeySiteButton(prominent = prominent.value, onClick = { taps++ }) } }
        compose.onNodeWithTag(SOLOIST_KEY_SITE_TAG).assertIsEnabled().assertHasClickAction().performClick()
        compose.runOnIdle { assertEquals(1, taps) }
        compose.onNodeWithText(string(R.string.soloist_guide_key_open_site)).assertExists()
        // Where it goes, said before the tap.
        compose.onNodeWithText("developer.spotify.com/dashboard/soloist").assertExists()
        compose.runOnIdle { prominent.value = false }
        compose.onNodeWithTag(SOLOIST_KEY_SITE_TAG).assertIsEnabled()
        assertEquals("https://developer.spotify.com/dashboard/soloist", dev.lelonio.square.playback.soloist.SoloistGuide.KEY_URL)
    }

    @Test fun `the download droplet says each state and takes a tap only when it can`() {
        val done = mutableStateOf(false)
        val downloading = mutableStateOf(false)
        val failed = mutableStateOf(false)
        var taps = 0
        compose.setContent {
            Host {
                SoloistDownloadAction(done.value, downloading.value, failed.value, onClick = { taps++ })
            }
        }
        fun node() = compose.onNodeWithTag(SOLOIST_DOWNLOAD_ACTION_TAG)
        fun said() = node().fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single()

        assertEquals(string(R.string.soloist_guide_download_button), said())
        node().assertIsEnabled().assertHasClickAction().performClick()
        compose.runOnIdle { assertEquals(1, taps); downloading.value = true }

        assertEquals(string(R.string.salto_soloist_downloading), said())
        node().assertIsNotEnabled()

        compose.runOnIdle { downloading.value = false; failed.value = true }
        assertEquals(string(R.string.soloist_retry), said())
        node().assertIsEnabled().performSemanticsAction(SemanticsActions.OnClick)
        compose.runOnIdle { assertEquals(2, taps); failed.value = false; done.value = true }

        // The tick is a state, not a button that downloads again.
        assertEquals(string(R.string.salto_soloist_downloaded), said())
        node().assertIsNotEnabled()
        compose.runOnIdle { assertEquals(2, taps) }
    }

    @Test fun `the pairing droplet says waiting for the PC, retry and connected`() {
        val pairing = mutableStateOf(false)
        val problem = mutableStateOf<SoloistGuideProblem?>(null)
        val done = mutableStateOf(false)
        var taps = 0
        compose.setContent {
            Host { SoloistPairAction(done.value, pairing.value, problem.value, onClick = { taps++ }) }
        }
        fun node() = compose.onNodeWithTag(SOLOIST_PAIR_ACTION_TAG)
        fun said() = node().fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single()

        assertEquals(string(R.string.soloist_guide_pair_start), said())
        node().performClick()
        compose.runOnIdle { assertEquals(1, taps); pairing.value = true }
        assertEquals(string(R.string.salto_soloist_waiting_pc), said())
        node().assertIsNotEnabled()

        compose.runOnIdle { pairing.value = false; problem.value = SoloistGuideProblem.PAIRING_TIMED_OUT }
        assertEquals(string(R.string.soloist_retry), said())
        node().assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(2, taps); problem.value = null; done.value = true }
        assertEquals(string(R.string.salto_soloist_connected), said())
        node().assertIsNotEnabled()
    }

    @Test fun `activation explains the key and support limits in every language`() {
        // Read the same resources as the Lab, download step and playback settings.
        val words = mapOf(
            "en" to listOf("account", "Soloist key", "does not plan for", "never", "off"),
            "it" to listOf("account", "chiave Soloist", "non prevede", "mai", "spenta"),
            "de" to listOf("Konto", "Soloist-Schlüssel", "sieht", "nie", "ausgeschaltet"),
            "es" to listOf("cuenta", "clave de Soloist", "no contempla", "nunca", "desactivado"),
            "fr" to listOf("compte", "clé Soloist", "ne prévoit pas", "jamais", "désactivé"),
            "hi" to listOf("खाता", "Soloist कुंजी", "योजना नहीं", "कभी", "बंद"),
            "pt" to listOf("conta", "chave do Soloist", "não prevê", "nunca", "desativada"),
            "tr" to listOf("hesabı", "Soloist anahtarı", "öngörmüyor", "asla", "kapalı"),
        )
        for ((language, required) in words) {
            val resources = localized(language)
            val warning = resources.getString(R.string.soloist_lab_warning)
            if (language == "tr") assertTrue(warning, "oluşturduğun bir Soloist anahtarı" in warning)
            val download = resources.getString(R.string.soloist_guide_download_message)
            val crossfade = resources.getString(R.string.soloist_crossfade_note)
            assertTrue("$language $warning", required.take(3).all { it in warning })
            assertTrue("$language $download", listOf("Fluidify", "Spotify", "Soloist", required[3]).all { it in download })
            assertTrue("$language $crossfade", required[4] in crossfade)
        }
    }

    // ---- The key's error pill --------------------------------------------------------------------

    /** The engine's error pill saying [text]: the one node that is both a polite live region and an error. */
    private fun pill(text: String) =
        SemanticsMatcher.expectValue(SemanticsProperties.Error, text) and
            SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)

    /** Android's own builder, including the virtual children published by Compose. */
    private fun autofillNodes(view: View, flags: Int): List<AssistStructure.ViewNode> {
        val assist = AssistStructure::class.java.getDeclaredConstructor().newInstance()
        val type = AssistStructure.ViewNode::class.java
        val node = type.getDeclaredConstructor().newInstance()
        val builder = Class.forName("android.app.assist.AssistStructure\$ViewNodeBuilder")
            .getDeclaredConstructor(AssistStructure::class.java, type, Boolean::class.javaPrimitiveType)
            .apply { isAccessible = true }.newInstance(assist, node, false) as ViewStructure
        view.dispatchProvideAutofillStructure(builder, flags)
        return buildList {
            fun visit(child: AssistStructure.ViewNode) {
                add(child)
                repeat(child.childCount) { visit(child.getChildAt(it)) }
            }
            visit(node)
        }
    }

    @Test fun `the key has its own excluded view and still accepts paste`() {
        val value = mutableStateOf("")
        lateinit var root: ViewGroup
        compose.setContent {
            Host {
                root = LocalView.current.rootView as ViewGroup
                SoloistKeyEntry(value.value, { value.value = it }, null)
            }
        }
        compose.runOnIdle {
            assertTrue(root.descendants.filterIsInstance<AbstractComposeView>().any {
                it.importantForAutofill == View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS && !it.isSaveEnabled
            })
            context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("", "fixture"))
        }
        val field = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.PasteText), useUnmergedTree = true)
        field.performClick()
        field.performSemanticsAction(SemanticsActions.PasteText)
        compose.runOnIdle {
            assertEquals("fixture", value.value)
            val host = root.descendants.filterIsInstance<AbstractComposeView>().single {
                it.importantForAutofill == View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS && !it.isSaveEnabled
            }
            val inner = host.getChildAt(0)
            val includeAll = View.AUTOFILL_FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
            // Positive control. Bypassing the wrapper exposes the Compose view to the service.
            val ids = autofillNodes(inner, includeAll).mapNotNull { it.autofillId }
            assertTrue(inner.autofillId in ids)
            for (flags in listOf(0, includeAll)) {
                val tree = autofillNodes(root, flags)
                assertTrue(tree.any { it.autofillId == root.autofillId })
                assertFalse(tree.any { it.autofillId in ids || it.autofillId == host.autofillId })
                assertFalse(tree.any { it.autofillType == View.AUTOFILL_TYPE_TEXT ||
                    it.text?.contains("fixture") == true || it.autofillValue?.let { v ->
                        v.isText && v.textValue?.contains("fixture") == true
                    } == true })
                assertNull(autofillNodes(host, flags).single().autofillId)
            }
        }
    }

    @Test fun `the key's exact error is said whole under the field, in the pill`() {
        val error = mutableStateOf<Int?>(null)
        compose.setContent { Host { SoloistKeyField(value = "", onValueChange = {}, error = error.value) } }
        val refused = string(R.string.soloist_guide_key_refused)
        compose.onNodeWithText(refused).assertDoesNotExist()

        compose.runOnIdle { error.value = R.string.soloist_guide_key_refused }
        compose.waitForIdle()
        // The sentence is in the engine's pill, which since R38 (FY-64) wraps instead of cutting at
        // two lines. Whole at 200% on a phone, in eight languages: SaltoNarrowPhoneTest.
        compose.onNodeWithText(refused, useUnmergedTree = true).assertExists()
        compose.onNode(pill(refused), useUnmergedTree = true).assertExists()

        // Another reason replaces it; none takes it away.
        compose.runOnIdle { error.value = R.string.soloist_guide_key_account_refused }
        compose.waitForIdle()
        compose.onNodeWithText(refused, useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithText(string(R.string.soloist_guide_key_account_refused), useUnmergedTree = true).assertExists()
        compose.runOnIdle { error.value = null }
        compose.waitForIdle()
        compose.onNodeWithText(string(R.string.soloist_guide_key_account_refused), useUnmergedTree = true)
            .assertDoesNotExist()
    }

    // ---- «Soloist is ready», once per configuration ---------------------------------------------

    @Test fun `the gate celebrates a finished setup once, and only after a press`() {
        // Found complete on opening: marked, not shown.
        assertEquals(SoloistReadyGate.Decision(show = false, celebrated = true),
            SoloistReadyGate.next(complete = true, celebrated = false, acted = false))
        // Completed by a press: shown and marked.
        assertEquals(SoloistReadyGate.Decision(show = true, celebrated = true),
            SoloistReadyGate.next(complete = true, celebrated = false, acted = true))
        // Already celebrated: never again for this configuration.
        assertEquals(SoloistReadyGate.Decision(show = false, celebrated = true),
            SoloistReadyGate.next(complete = true, celebrated = true, acted = true))
        // Not complete any more: the next completion is a new configuration.
        assertEquals(SoloistReadyGate.Decision(show = false, celebrated = false),
            SoloistReadyGate.next(complete = false, celebrated = true, acted = true))
    }

    private fun read(complete: Boolean, acted: Boolean) =
        runBlocking { SoloistReady.onGuideRead(context, complete = complete, acted = acted) }

    @Test fun `the confirmation is remembered across processes and opens again for a new configuration`() {
        read(complete = false, acted = true)
        assertFalse(SoloistReady.visible.value)
        read(complete = true, acted = true)
        assertTrue(SoloistReady.visible.value)
        SoloistReady.dismiss()

        // Read again (the guide polls every second): no second show.
        read(complete = true, acted = true)
        assertFalse(SoloistReady.visible.value)

        // A setup found complete on a phone that celebrated nothing yet is marked silently.
        SoloistReady.resetForTest(context)
        read(complete = true, acted = false)
        assertFalse(SoloistReady.visible.value)
        read(complete = true, acted = true)
        assertFalse(SoloistReady.visible.value)

        // Pairing forgotten, then done again with a press: a new configuration, a new confirmation.
        read(complete = false, acted = false)
        read(complete = true, acted = true)
        assertTrue(SoloistReady.visible.value)
    }

    @Test fun `the confirmation shows the tick and the words, and a tap closes it`() {
        compose.setContent { Host(reducedMotion = false) { SoloistReadyConfirmation() } }
        compose.onNodeWithTag(FluidConfirmationTestTags.Overlay).assertDoesNotExist()

        compose.mainClock.autoAdvance = false
        read(complete = true, acted = true)
        compose.mainClock.advanceTimeBy(800)
        compose.onNodeWithTag(FluidConfirmationTestTags.Medallion, useUnmergedTree = true).assertExists()
        compose.onNodeWithText(string(R.string.salto_soloist_ready_title), useUnmergedTree = true).assertExists()
        // TalkBack hears the title and the sentence once, as one polite announcement.
        val spoken = compose.onNode(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion) and
                SemanticsMatcher.expectValue(
                    SemanticsProperties.ContentDescription,
                    listOf(string(R.string.salto_soloist_ready_title) + ". " + string(R.string.salto_soloist_ready_subtitle)),
                ),
        )
        spoken.assertExists()
        // Without TalkBack there is no button to find: a tap anywhere is the way out.
        compose.onNodeWithTag(FluidConfirmationTestTags.ActionButton, useUnmergedTree = true).assertDoesNotExist()

        compose.onNodeWithTag(FluidConfirmationTestTags.Overlay).performClick()
        compose.mainClock.advanceTimeBy(1_000)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertFalse(SoloistReady.visible.value)
        compose.onNodeWithTag(FluidConfirmationTestTags.Overlay).assertDoesNotExist()
    }

    @Test fun `without TalkBack it leaves by itself`() {
        compose.setContent { Host(reducedMotion = false) { SoloistReadyConfirmation() } }
        compose.mainClock.autoAdvance = false
        read(complete = true, acted = true)
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithTag(FluidConfirmationTestTags.Overlay).assertExists()
        // Enter, the hold (at least READY_HOLD_MS) and the exit, with room to spare.
        compose.mainClock.advanceTimeBy(READY_HOLD_MS + 4_000)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertFalse(SoloistReady.visible.value)
        compose.onNodeWithTag(FluidConfirmationTestTags.Overlay).assertDoesNotExist()
    }

    @Test fun `with TalkBack it waits on a Done button that closes it`() {
        screenReader(true)
        compose.setContent { Host(reducedMotion = false) { SoloistReadyConfirmation() } }
        compose.mainClock.autoAdvance = false
        read(complete = true, acted = true)
        compose.mainClock.advanceTimeBy(READY_HOLD_MS + 8_000)
        // Still there long after the hold: nobody is rushed while the reader speaks.
        assertTrue(SoloistReady.visible.value)
        val done = compose.onNodeWithTag(FluidConfirmationTestTags.ActionButton, useUnmergedTree = true)
        done.assertExists()
        // Since engine R38 (FY-62) the whole-screen layer is no nameless button: it has the engine's
        // «Close» as its name, its click label and a Dismiss action. «Done» stays the button TalkBack
        // finds after the words.
        val dismiss = string(dev.antigravity.fluidengine.ui.R.string.fluid_confirmation_dismiss)
        val layer = compose.onNode(
            SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(dismiss)) and
                SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss),
        )
        layer.assertExists()
        assertEquals(dismiss, layer.fetchSemanticsNode().config[SemanticsActions.OnClick].label)
        compose.onNodeWithText(string(R.string.salto_soloist_ready_close), useUnmergedTree = true).assertExists()
        compose.onNodeWithText(string(R.string.salto_soloist_ready_close)).performClick()
        compose.mainClock.advanceTimeBy(1_000)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertFalse(SoloistReady.visible.value)
    }

    @Test fun `with Remove animations it still shows and closes`() {
        compose.setContent { Host(reducedMotion = true) { SoloistReadyConfirmation() } }
        compose.mainClock.autoAdvance = false
        read(complete = true, acted = true)
        // A short fade, with the tick already drawn.
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithText(string(R.string.salto_soloist_ready_title), useUnmergedTree = true).assertExists()
        compose.onNodeWithTag(FluidConfirmationTestTags.Overlay).performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertFalse(SoloistReady.visible.value)
        compose.onNodeWithTag(FluidConfirmationTestTags.Overlay).assertDoesNotExist()
    }

    // ---- The press that a confirmation answers ----------------------------------------------------

    /** The guide's tracker with one of its real buttons, the pairing droplet, wired as the step wires it. */
    private var presses = 0

    private fun mountTracker(visible: MutableState<Boolean>, complete: MutableState<Boolean?>) {
        presses = 0
        compose.setContent {
            Host {
                val markActed = rememberSoloistReadyTracker(visible.value, complete.value)
                SoloistPairAction(done = false, pairing = false, problem = null, onClick = { presses++; markActed() })
            }
        }
    }

    /** The press TalkBack makes as well as a finger: the droplet's own click action. */
    private fun press() {
        compose.onNodeWithTag(SOLOIST_PAIR_ACTION_TAG).performSemanticsAction(SemanticsActions.OnClick)
        compose.runOnIdle { assertEquals(1, presses) }
    }

    /**
     * Waits for [condition], letting the main looper run between checks: the readings go to the disk
     * off the main thread, and on Robolectric's paused looper `waitUntil` alone never recomposes.
     */
    private fun eventually(what: String, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 5_000
        while (true) {
            compose.waitForIdle()
            if (condition()) return
            assertTrue("Timed out waiting: $what", System.currentTimeMillis() < end)
            Thread.sleep(5)
        }
    }

    private fun settle() {
        eventually("the reading written") { SoloistReady.celebratedForTest(context) }
        compose.waitForIdle()
    }

    @Test fun `a press in the guide, then the setup completing, shows the confirmation`() {
        val visible = mutableStateOf(true)
        val complete = mutableStateOf<Boolean?>(false)
        mountTracker(visible, complete)
        press()
        compose.runOnIdle { complete.value = true }
        eventually("the confirmation shown") { SoloistReady.visible.value }
        assertTrue(SoloistReady.celebratedForTest(context))
    }

    @Test fun `closing the guide forgets the press`() {
        val visible = mutableStateOf(true)
        val complete = mutableStateOf<Boolean?>(false)
        mountTracker(visible, complete)
        press()
        // «Later», or Back: the guide closes, and opens again later on a setup now complete.
        compose.runOnIdle { visible.value = false }
        compose.runOnIdle { complete.value = true; visible.value = true }
        settle()
        assertFalse(SoloistReady.visible.value)
    }

    @Test fun `Later, then the setup completing while the guide is shut, shows nothing`() {
        val visible = mutableStateOf(true)
        val complete = mutableStateOf<Boolean?>(false)
        mountTracker(visible, complete)
        // «Later» without pressing anything; the pairing finishes from the Spotify app meanwhile.
        compose.runOnIdle { visible.value = false }
        compose.runOnIdle { complete.value = true }
        compose.waitForIdle()
        assertFalse(SoloistReady.celebratedForTest(context))
        // Opened again: found complete, marked without a show.
        compose.runOnIdle { visible.value = true }
        settle()
        assertFalse(SoloistReady.visible.value)
    }

    // ---- The wave's host -------------------------------------------------------------------------

    @Test fun `the wave's host is there only in the builds that carry Soloist`() {
        var hosted: FluidSweepController? = null
        var bare: FluidSweepController? = null
        compose.setContent {
            Host {
                Column {
                    Box(Modifier.size(120.dp)) {
                        SoloistSweepRoot(packaged = true) {
                            hosted = LocalFluidSweepController.current
                            Text("with Soloist")
                        }
                    }
                    Box(Modifier.size(120.dp)) {
                        SoloistSweepRoot(packaged = false) {
                            bare = LocalFluidSweepController.current
                            Text("without Soloist")
                        }
                    }
                }
            }
        }
        compose.onNodeWithText("with Soloist").assertExists()
        compose.onNodeWithText("without Soloist").assertExists()
        compose.runOnIdle {
            assertTrue(hosted != null)
            assertNull(bare)
        }
    }
}
