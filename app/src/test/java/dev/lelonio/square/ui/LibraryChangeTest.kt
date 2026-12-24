// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationHost
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidNotificationHostState
import dev.lelonio.square.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What is said of a change to the library, and the way back from it, on the real host (F-7, F-11, CA-2). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "w360dp-h800dp-mdpi")
class LibraryChangeTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private val asked = mutableListOf<Boolean>()

    private fun change(uri: String, keep: Boolean, answer: (Boolean) -> Boolean?) {
        lateinit var notices: FluidNotificationHostState
        lateinit var scope: CoroutineScope
        compose.setContent {
            notices = rememberFluidNotificationHostState()
            scope = rememberCoroutineScope()
            Box(Modifier.fillMaxSize()) { FluidNotificationHost(notices, Modifier.align(Alignment.TopCenter)) }
        }
        compose.waitForIdle()
        compose.runOnIdle {
            scope.launch { changeLibrary(context, notices, uri, "Discovery", keep) { asked += it; answer(it) } }
        }
        compose.mainClock.advanceTimeBy(900)
    }

    private fun says(id: Int, vararg with: Any) =
        compose.onNodeWithText(context.getString(id, *with), useUnmergedTree = true).assertIsDisplayed()

    private fun undo() {
        compose.onNodeWithText(context.getString(R.string.undo), useUnmergedTree = true).performClick()
        compose.mainClock.advanceTimeBy(1_500)
    }

    @Test fun lettingGoIsSaidAndUndone() {
        change("spotify:album:one", keep = false) { true }
        says(R.string.library_no_longer_in, "Discovery")
        undo()
        compose.runOnIdle { assertEquals(listOf(false, true), asked) }
        compose.onNodeWithText(context.getString(R.string.action_failed), useUnmergedTree = true).assertDoesNotExist()
    }

    @Test fun anUndoThatDoesNotGetThroughIsSaid() {
        change("spotify:album:one", keep = false) { keep -> !keep }
        undo()
        compose.runOnIdle { assertEquals(listOf(false, true), asked) }
        says(R.string.action_failed)
    }

    @Test fun aRefusalIsSaidAndOffersNothingToUndo() {
        change("spotify:artist:one", keep = false) { false }
        says(R.string.action_failed)
        compose.onNodeWithText(context.getString(R.string.undo), useUnmergedTree = true).assertDoesNotExist()
    }

    /** The network went before the answer: that has been said, and «it did not work» may well be false. */
    @Test fun whatNobodyKnowsIsNotCalledAFailure() {
        change("spotify:album:one", keep = false) { null }
        for (id in listOf(R.string.action_failed, R.string.undo)) {
            compose.onNodeWithText(context.getString(id), useUnmergedTree = true).assertDoesNotExist()
        }
        compose.runOnIdle { assertEquals("and it is not tried again", listOf(false), asked) }
    }

    @Test fun keepingIsSaid() {
        change("spotify:artist:one", keep = true) { true }
        says(R.string.artist_now_followed, "Discovery")
        compose.runOnIdle { assertEquals(listOf(true), asked) }
    }
}
