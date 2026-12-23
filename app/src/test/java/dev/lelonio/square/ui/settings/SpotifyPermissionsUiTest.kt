package dev.lelonio.square.ui.settings

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.lelonio.square.ui.theme.SquareTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "it-rIT-w360dp-h800dp-port-mdpi")
class SpotifyPermissionsUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun scopeNamesStayWholeOrBreakAfterAHyphenAtTwoHundredPercent() {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 2f)) {
                SquareTheme(darkTheme = false, amoled = false, systemBars = false) {
                    Column(Modifier.width(320.dp).verticalScroll(rememberScrollState())) {
                        SpotifyPermissionsSection()
                    }
                }
            }
        }
        val nodes = compose.onAllNodes(
            SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult),
            useUnmergedTree = true,
        ).fetchSemanticsNodes()
        val layouts = mutableListOf<TextLayoutResult>()
        compose.runOnIdle {
            nodes.forEach { it.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts) }
        }
        // Every one the key's sign-in asks for (F-6): the page had stopped at six of twelve.
        val scopeNames = dev.lelonio.square.auth.SpotifyOAuth.WEB_API_SCOPES.toSet()
        val byName = layouts.associateBy { it.layoutInput.text.text.replace("\u200B", "") }
        assertEquals(scopeNames, byName.keys.intersect(scopeNames))
        for (name in scopeNames) {
            val result = byName.getValue(name)
            assertFalse(name, result.hasVisualOverflow)
            val text = result.layoutInput.text.text
            for (line in 0 until result.lineCount - 1) {
                val part = text.substring(result.getLineStart(line), result.getLineEnd(line))
                assertTrue("$name breaks after $part", part.trimEnd('\u200B').endsWith('-'))
            }
        }
    }

    @Test fun everyPermissionAskedForSaysWhatItIsFor() {
        val words = dev.lelonio.square.auth.SpotifyOAuth.WEB_API_SCOPES.map { scope ->
            checkNotNull(scopeText(scope)) { "$scope has no words" }
        }
        assertEquals("two permissions with the same words", words.size, words.toSet().size)
    }
}
