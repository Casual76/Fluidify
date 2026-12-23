// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.onboarding

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.lelonio.square.R
import dev.lelonio.square.ui.MainViewModel
import dev.lelonio.square.ui.theme.SquareTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** F-1: the personal key says it is optional, and can be skipped without closing the guide. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "w360dp-h800dp-mdpi")
class OnboardingKeyStepTest {
    @get:Rule val compose = createComposeRule()
    private var finished = 0
    private var cancelled = 0

    private var logins = 0

    private fun show(
        webApi: MainViewModel.WebApiState = MainViewModel.WebApiState(),
        state: MainViewModel.UiState = MainViewModel.UiState.Ready("Fixture", emptyList()),
        signedIn: Boolean = state is MainViewModel.UiState.Ready,
    ) = compose.setContent {
        SquareTheme(darkTheme = true, amoled = false, systemBars = false) {
            CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
                OnboardingScreen(state = state, webApi = webApi,
                    onLogIn = { logins++ }, onClientIdChange = {}, onConnectWebApi = {}, language = "", onLanguage = {},
                    onFinish = { finished++ }, onOpenAirPods = {}, onCancelWebApi = { cancelled++ }, signedIn = signedIn)
            }
        }
    }

    private fun next() { compose.onNodeWithText(word(R.string.next_step)).performClick(); compose.waitForIdle() }

    @Test fun theKeySaysItIsOptionalAndIsSkippedOnItsOwn() {
        show()
        next(); next()
        compose.onNodeWithText(word(R.string.onboarding_key_title)).assertIsDisplayed()
        compose.onNodeWithText(word(R.string.onboarding_key_optional)).assertIsDisplayed()
        compose.onNodeWithText(word(R.string.onboarding_key_skip)).performClick()
        compose.waitForIdle()
        // The last page of the guide, not the end of it.
        compose.onNodeWithText(word(R.string.onboarding_done_title)).assertIsDisplayed()
        compose.runOnIdle { assertEquals(0, finished) }
        // And back is to where it was skipped from.
        compose.onNodeWithContentDescription(word(R.string.back)).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(word(R.string.onboarding_key_title)).assertIsDisplayed()
    }

    @Test fun skippedFromTheFormTheWaitingSignInIsGivenUp() {
        show(MainViewModel.WebApiState(connecting = true))
        next(); next(); next()
        val before = cancelled
        compose.onNodeWithText(word(R.string.onboarding_key_skip)).performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText(word(R.string.onboarding_done_title)).assertIsDisplayed()
        compose.runOnIdle { assertEquals(before + 1, cancelled) }
    }

    /** D-3: seen again with the library not loaded, it offered to sign in to whoever already is: a tap stops the music. */
    @Test fun whoeverIsInIsNotAskedToSignInWhenTheLibraryDidNotLoad() {
        show(state = MainViewModel.UiState.Failed("Offline"), signedIn = true)
        next()
        compose.onNodeWithText(word(R.string.log_in_with_spotify)).assertDoesNotExist()
        compose.onNodeWithText(word(R.string.onboarding_login_done)).assertExists()
    }

    /** G3b-06: got to without signing in, the last page said «All set» and «Start listening». */
    @Test fun withoutTheSignInTheLastPageAsksForItAndCanStillBeLeft() {
        show(state = MainViewModel.UiState.LoggedOut)
        next(); next()
        compose.onNodeWithText(word(R.string.onboarding_key_skip)).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(word(R.string.onboarding_done_title)).assertDoesNotExist()
        compose.onNodeWithText(word(R.string.onboarding_start)).assertDoesNotExist()
        compose.onNodeWithText(word(R.string.onboarding_missing_title)).assertIsDisplayed()
        compose.onNodeWithText(word(R.string.log_in_with_spotify)).performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1, logins); assertEquals(0, finished) }
        compose.onNodeWithText(word(R.string.onboarding_later)).performClick()
        compose.runOnIdle { assertEquals(1, finished) }
    }

    @Test fun aKeyAlreadyLinkedIsNotOfferedToBeSkipped() {
        show(MainViewModel.WebApiState(connected = true))
        next(); next()
        compose.onAllNodes(hasText(word(R.string.onboarding_key_skip))).fetchSemanticsNodes().let { assertEquals(0, it.size) }
    }

    private fun word(id: Int): String = RuntimeEnvironment.getApplication().getString(id)
}
