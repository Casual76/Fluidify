package dev.lelonio.square.ui.settings

import android.app.Application
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.antigravity.fluidengine.foundation.EngineAppearanceItem
import dev.antigravity.fluidengine.foundation.EngineAppearanceOrigin
import dev.lelonio.square.ui.FluidifyTrace
import dev.lelonio.square.ui.RecompositionMark
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * VETRO, revisione (medio) and ricontrollo: the slider's value and origin are read where the slider is drawn, not
 * in the body that holds the control (in the app, `SettingsScreen` holds it and the list's builder draws it).
 *
 * The body here stands for the settings screen: it makes the control the way `rememberSharedGlass` does (three
 * states, none of them read) and hands it to a row that reads it. A drag (the draft), the store answering (the
 * stored value) and Pampa Store's origin changing wake the row and never the body. Not the whole `SettingsScreen`,
 * which needs the app's `SquareApplication`; the rule checked is the control's, the one the screen relies on.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], application = Application::class)
class SharedGlassControlTest {
    @get:Rule val compose = createComposeRule()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val stored = mutableStateOf<Float?>(0.5f)
    private val draft = mutableStateOf<Float?>(null)
    private val origin = mutableStateOf<EngineAppearanceOrigin?>(null)

    @Before fun reset() = FluidifyTrace.resetCounts()

    @After fun stop() = scope.cancel()

    @Composable
    private fun Row(control: SharedGlassControl) {
        RecompositionMark("glass-row")
        val local = control.origin?.isLocal(EngineAppearanceItem.Glass) == true
        Text("glass ${control.value} ${if (local) "local" else "shared"}")
    }

    @Test fun movingTheSliderWakesTheRowNotTheScreen() {
        val writer = SharedGlassWriter(write = {}, follow = {}, shown = MutableStateFlow(null), scope = scope)
        compose.setContent {
            RecompositionMark("settings-body")
            val control = remember { SharedGlassControl(writer, stored, origin, draft) }
            Row(control)
        }
        compose.onNodeWithText("glass 0.5 shared").assertExists()
        assertEquals(1, FluidifyTrace.count("settings-body"))
        // A drag.
        compose.runOnIdle { draft.value = 0.2f }
        compose.onNodeWithText("glass 0.2 shared").assertExists()
        // The store answers, the draft goes.
        compose.runOnIdle { stored.value = 0.2f; draft.value = null }
        compose.onNodeWithText("glass 0.2 shared").assertExists()
        // «Only in this app».
        compose.runOnIdle { origin.value = EngineAppearanceOrigin(shared = setOf(EngineAppearanceItem.Glass), local = setOf(EngineAppearanceItem.Glass)) }
        compose.onNodeWithText("glass 0.2 local").assertExists()
        assertTrue("the row did not follow", FluidifyTrace.count("glass-row") >= 3)
        assertEquals("the slider woke the screen's body", 1, FluidifyTrace.count("settings-body"))
    }
}
