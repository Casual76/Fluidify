package dev.lelonio.square.ui.settings

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.antigravity.fluidengine.feedback.FluidFeedbackRow
import dev.antigravity.fluidengine.feedback.FluidFeedbackTags
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.lelonio.square.ui.theme.SquareTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w440dp-h1000dp-mdpi")
class ProblemReportsUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun problemReportOpensFromItsRowAndOffersLocalZipPreparation() {
        compose.setContent {
            val modal = rememberFluidGlassModalHostState()
            val backdrop = rememberGlassBackdrop()
            CompositionLocalProvider(
                LocalFluidGlassModalHostState provides modal,
                LocalFluidMotionPolicy provides FluidMotionPolicy(0f),
            ) {
                SquareTheme(darkTheme = false, amoled = false, systemBars = false) {
                    FluidifyProblemReportHost {
                        FluidListGroup { FluidFeedbackRow(labels = problemReportLabels()) }
                        FluidGlassModalHost(modal, backdrop)
                    }
                }
            }
        }

        compose.onNodeWithTag(FluidFeedbackTags.Row).performClick()
        compose.onNodeWithTag(FluidFeedbackTags.Sheet).assertExists()
        compose.onNodeWithTag(FluidFeedbackTags.OpenIssue).assertDoesNotExist()
        compose.onNodeWithText("Prepare ZIP file").assertExists()
        compose.onNodeWithTag(FluidFeedbackTags.SendFile).assertIsNotEnabled()
        compose.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag(FluidFeedbackTags.Description)))
            .performTextInput("The title is cut off")
        compose.onNodeWithTag(FluidFeedbackTags.SendFile).assertIsEnabled()
    }

    /** F8.98 (FY-06): in German the row and the sheet speak German, not the engine's English. */
    @Config(qualifiers = "de-rDE-w440dp-h1000dp-mdpi")
    @Test fun problemReportSpeaksTheAppsLanguage() {
        compose.setContent {
            val modal = rememberFluidGlassModalHostState()
            val backdrop = rememberGlassBackdrop()
            CompositionLocalProvider(
                LocalFluidGlassModalHostState provides modal,
                LocalFluidMotionPolicy provides FluidMotionPolicy(0f),
            ) {
                SquareTheme(darkTheme = false, amoled = false, systemBars = false) {
                    FluidifyProblemReportHost {
                        FluidListGroup { FluidFeedbackRow(labels = problemReportLabels()) }
                        FluidGlassModalHost(modal, backdrop)
                    }
                }
            }
        }

        compose.onNodeWithText("Problem melden").assertExists()
        compose.onNodeWithTag(FluidFeedbackTags.Row).performClick()
        compose.onNodeWithTag(FluidFeedbackTags.Sheet).assertExists()
        compose.onNodeWithText("Was stimmt nicht?").assertExists()
        compose.onNodeWithText("What’s wrong?").assertDoesNotExist()
        compose.onNodeWithText("Report a problem").assertDoesNotExist()
    }
}
