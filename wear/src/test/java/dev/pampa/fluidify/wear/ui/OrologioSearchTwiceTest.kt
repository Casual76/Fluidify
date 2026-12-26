package dev.pampa.fluidify.wear.ui

import android.app.Activity
import android.app.RemoteInput
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.app.ActivityOptionsCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.pampa.fluidify.wear.R
import dev.pampa.fluidify.wear.WearApp
import dev.pampa.fluidify.wear.protocol.LibraryItem
import dev.pampa.fluidify.wear.protocol.LibraryKind
import dev.pampa.fluidify.wear.protocol.LibraryPage
import dev.pampa.fluidify.wear.protocol.LibraryShelf
import dev.pampa.fluidify.wear.screenshots.Watch44
import dev.pampa.fluidify.wear.screenshots.WatchFrame
import dev.pampa.fluidify.wear.ui.browse.SearchScreen
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Two searches in a row on the watch, and the phone slower with the first: what shows is what was asked last. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "it-$Watch44")
class OrologioSearchTwiceTest {
    @get:Rule val compose = createComposeRule()
    private val app: WearApp get() = ApplicationProvider.getApplicationContext()

    /** Wear's own input screen, which says [say]. */
    private var request = -1
    private val keyboard = object : ActivityResultRegistryOwner {
        override val activityResultRegistry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                request = requestCode
            }
        }
    }

    private val answers = mutableMapOf<String, CompletableDeferred<Result<LibraryPage>>>()
    private fun found(title: String) = Result.success(LibraryPage(listOf(LibraryShelf("", listOf(
        LibraryItem("spotify:track:${title.length}", title, "Artista", LibraryKind.TRACK))))))

    private fun say(words: String) {
        val said = Intent()
        RemoteInput.addResultsToIntent(arrayOf(RemoteInput.Builder("query").build()), said, Bundle().apply { putCharSequence("query", words) })
        compose.runOnIdle { keyboard.activityResultRegistry.dispatchResult(request, Activity.RESULT_OK, said) }
        compose.waitForIdle()
    }

    private fun answer(words: String, page: Result<LibraryPage>) {
        compose.runOnIdle { answers.getValue(words).complete(page) }
        compose.waitForIdle()
    }

    @Before fun askTwice() {
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides keyboard) {
                WatchFrame {
                    SearchScreen(app, onOpen = { _, _ -> }, onPlaying = {},
                        search = { words -> answers.getOrPut(words) { CompletableDeferred() }.await() })
                }
            }
        }
        compose.waitForIdle()
        say("alba")
        compose.onNodeWithText("alba").performClick()
        compose.waitForIdle()
        say("onde")
        assertEquals(setOf("alba", "onde"), answers.keys)
    }

    @Test fun theAnswerToTheWordsBeforeIsNotPutUnderTheNewOnes() {
        answer("onde", found("Onde lunghe"))
        answer("alba", found("Alba di vetro"))
        compose.onNodeWithText("onde").assertExists()
        compose.onNodeWithText("Onde lunghe").assertExists()
        compose.onNodeWithText("Alba di vetro").assertDoesNotExist()
    }

    @Test fun norDoesItsFailureHideWhatWasFound() {
        answer("onde", found("Onde lunghe"))
        answer("alba", Result.failure(IllegalStateException("timeout")))
        compose.onNodeWithText("Onde lunghe").assertExists()
        compose.onNodeWithText(app.getString(R.string.retry)).assertDoesNotExist()
    }

    /** And while the last one is still on its way, the first is not shown as if it were its answer. */
    @Test fun anAnswerToTheWordsBeforeDoesNotEndTheWait() {
        answer("alba", found("Alba di vetro"))
        compose.onNodeWithText("Alba di vetro").assertDoesNotExist()
        answer("onde", found("Onde lunghe"))
        compose.onNodeWithText("Onde lunghe").assertExists()
    }
}
