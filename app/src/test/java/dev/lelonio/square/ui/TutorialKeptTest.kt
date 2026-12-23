// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.lelonio.square.R
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.ui.settings.SettingsPage
import dev.lelonio.square.ui.settings.SettingsPageRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * G3-08, on the whole app: the guide opened again from the settings was gone when the activity was made again, for a
 * new language or the dark. Written by the reviewer of 23/12 (`RevDue.guidaRicreata`).
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = SquareApplication::class, qualifiers = "w400dp-h900dp-mdpi",
    shadows = [SquareAppPlayerTest.NoStartup::class])
class TutorialKeptTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<SquareApplication>()

    @After fun nothingPending() = SettingsPageRequest.consume()

    private fun settle() = repeat(6) { compose.mainClock.advanceTimeBy(500); compose.waitForIdle() }
    private fun there(id: Int) = compose.onAllNodesWithText(app.getString(id)).fetchSemanticsNodes().size
    private fun tap(id: Int) { compose.onNodeWithText(app.getString(id)).performClick(); compose.waitForIdle() }

    private fun reopen() {
        val lists = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollToIndex))
        lists[lists.fetchSemanticsNodes().size - 1].performScrollToNode(hasText(app.getString(R.string.see_setup_again)))
        compose.waitForIdle()
        tap(R.string.see_setup_again)
    }

    @Test fun theGuideStaysOpenOnItsStepAndDoesNotComeBackOnceClosed() {
        app.preferences.setOnboarded(true)
        SettingsPageRequest.request(SettingsPage.Account)
        val restoration = StateRestorationTester(compose)
        // Asked for once: a request that came again would close the guide by itself, as a message does.
        var shortcut by mutableStateOf<Pair<String, Int>?>("settings" to 1)
        restoration.setContent {
            SquareApp(player = null, openPlayer = 0, shortcut = shortcut, openSpotifyLogin = { _, _ -> null },
                onPlay = { _, _, _, _, _, _ -> }, onEnqueue = {}, onEnqueueAll = {}, onEnqueueWrapped = { _, _ -> })
        }
        settle()
        compose.runOnIdle { shortcut = null }
        reopen()
        repeat(2) { tap(R.string.next_step) }
        assertEquals("not on the key's step", 1, there(R.string.onboarding_key_title))
        restoration.emulateSavedInstanceStateRestore(); settle()
        assertEquals("the guide is gone", 1, there(R.string.onboarding_key_title))
        tap(R.string.skip)
        restoration.emulateSavedInstanceStateRestore(); settle()
        assertEquals("the guide is back by itself", 0, there(R.string.onboarding_key_title))
    }
}
