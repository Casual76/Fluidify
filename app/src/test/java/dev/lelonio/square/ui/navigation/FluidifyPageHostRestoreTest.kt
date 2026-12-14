// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.navigation

import android.app.Application
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.lelonio.square.ui.theme.SquareTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Engine R37 changed what `FluidPageHost` keeps across a recreation (rotation, theme, process
 * death): the stack has to be whole at the first composition after it, and a page taken off the
 * stack loses its saved state even when that happens after the recreation.
 *
 * Fluidify's nested hosts (Settings, the AirPods pages, the onboarding's AirPods page) all derive
 * the stack from a `rememberSaveable` value, as here, so it is whole at the first composition. The
 * first test guards that: a stack given one step late would make R37 count the open page as gone and
 * drop its state. The second guards what a user sees on reopening a page after a rotation.
 *
 * The stale state R37 fixes (engine `R37HostSavedStateTest`) needs a page taken off while two or more
 * pages cover it. Fluidify's stacks are never deeper than the root and one page, so that case cannot
 * happen here, and the second test passes on R36.1 too.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], application = Application::class, qualifiers = "w400dp-h800dp-mdpi")
class FluidifyPageHostRestoreTest {
    @get:Rule val compose = createComposeRule()

    private var setOpen: (String?) -> Unit = {}

    private fun content(restoration: StateRestorationTester) = restoration.setContent {
        SquareTheme(darkTheme = false, amoled = false, systemBars = false) {
            CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
                // The pattern of SettingsScreen and AirPodsSettingsPages: the open page is saved,
                // the stack is derived from it.
                var open by rememberSaveable { mutableStateOf<String?>(null) }
                SideEffect { setOpen = { open = it } }
                val stack = remember(open) { listOf(ROOT) + listOfNotNull(open) }
                FluidifyPageHost(stack = stack, onBack = { open = null }, modifier = Modifier.fillMaxSize()) { key ->
                    Box(Modifier.fillMaxSize()) {
                        if (key == PAGE) {
                            var count by rememberSaveable { mutableIntStateOf(0) }
                            Text("count=$count", Modifier.testTag(COUNTER).clickable { count++ })
                        } else {
                            Text("root")
                        }
                    }
                }
            }
        }
    }

    private fun open(page: String?) {
        compose.runOnIdle { setOpen(page) }
        compose.waitForIdle()
    }

    private fun tapCounter(times: Int) = repeat(times) { compose.onNodeWithTag(COUNTER).performClick() }

    @Test fun `an open page keeps its state across a recreation`() {
        val restoration = StateRestorationTester(compose)
        content(restoration)
        open(PAGE)
        tapCounter(3)
        compose.onNodeWithTag(COUNTER).assertTextEquals("count=3")

        restoration.emulateSavedInstanceStateRestore()
        compose.waitForIdle()

        compose.onNodeWithTag(COUNTER).assertTextEquals("count=3")
    }

    @Test fun `a page closed after a recreation and opened again starts afresh`() {
        val restoration = StateRestorationTester(compose)
        content(restoration)
        open(PAGE)
        tapCounter(3)

        restoration.emulateSavedInstanceStateRestore()
        compose.waitForIdle()
        open(null)
        compose.onNodeWithTag(COUNTER).assertDoesNotExist()
        open(PAGE)

        compose.onNodeWithTag(COUNTER).assertTextEquals("count=0")
    }

    private companion object {
        const val ROOT = "root"
        const val PAGE = "page"
        const val COUNTER = "restore-counter"
    }
}
