package dev.pampa.fluidify.wear.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.wear.compose.foundation.pager.PagerState
import androidx.wear.compose.foundation.pager.VerticalPager
import androidx.wear.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeDown
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.wear.compose.foundation.BasicSwipeToDismissBox
import dev.pampa.fluidify.wear.R
import dev.pampa.fluidify.wear.WearApp
import dev.pampa.fluidify.wear.protocol.DeviceInfo
import dev.pampa.fluidify.wear.protocol.DeviceKind
import dev.pampa.fluidify.wear.protocol.DeviceList
import dev.pampa.fluidify.wear.protocol.LibrarySection
import dev.pampa.fluidify.wear.screenshots.FakeControls
import dev.pampa.fluidify.wear.screenshots.Watch44
import dev.pampa.fluidify.wear.screenshots.WatchFrame
import dev.pampa.fluidify.wear.screenshots.sampleSnapshot
import dev.pampa.fluidify.wear.ui.browse.HomeScreen
import dev.pampa.fluidify.wear.ui.browse.SectionScreen
import dev.pampa.fluidify.wear.ui.sheets.OutputScreen
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Pulling a list down to refresh it, with a finger, where the list really is: it must not take the
 * gesture that leads out of the screen. (The first of the two went unseen: the only test there was
 * looked for TalkBack's action.)
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "it-$Watch44")
class OrologioGesturesTest {
    @get:Rule val compose = createComposeRule()
    private val app: WearApp get() = ApplicationProvider.getApplicationContext()

    @Test fun fromTheHomeAPullLeadsBackToThePlayer() {
        lateinit var pager: PagerState
        compose.setContent {
            WatchFrame {
                pager = rememberPagerState(initialPage = 1) { 2 }
                VerticalPager(state = pager, rotaryScrollableBehavior = null) { page ->
                    if (page == 0) Box(Modifier.fillMaxSize())
                    else HomeScreen(app, load = false, onSearch = {}, onLibrary = {}, onOpen = { _, _ -> })
                }
            }
        }
        compose.waitForIdle()
        compose.onRoot().performTouchInput { swipeDown(startY = height * .25f, endY = height * .9f) }
        compose.waitForIdle()
        assertEquals(0, pager.currentPage)
    }

    private fun swipedAwayToTheRight(slant: Float, screen: @Composable () -> Unit): Int {
        var dismissed = 0
        compose.setContent {
            WatchFrame {
                BasicSwipeToDismissBox(onDismissed = { dismissed++ }, modifier = Modifier.fillMaxSize()) { background ->
                    if (!background) screen()
                }
            }
        }
        compose.waitForIdle()
        // A thumb's swipe is never level: it drops a little as it goes.
        compose.onRoot().performTouchInput {
            swipe(Offset(width * .1f, height * .4f), Offset(width * .95f, height * (.4f + slant)), durationMillis = 250)
        }
        compose.waitForIdle()
        return dismissed
    }

    @Test fun theOutputsAreStillSwipedAway() {
        var asked = 0
        assertEquals(1, swipedAwayToTheRight(slant = .15f) {
            OutputScreen(FakeControls(sampleSnapshot()), load = { asked++; Result.success(DeviceList(listOf(DeviceInfo("tv", "TV", DeviceKind.TV)))) }, onChosen = {})
        })
        assertEquals("and nothing was asked again on the way", 1, asked)
    }

    @Test fun aLibrarySectionIsStillSwipedAway() {
        assertEquals(1, swipedAwayToTheRight(slant = .15f) {
            SectionScreen(app, LibrarySection.PLAYLISTS, "Playlist", onOpen = { _, _ -> }, onPlayTrack = {})
        })
    }

    @Test fun withNobodySignedInAPullLightsNothing() {
        compose.setContent {
            WatchFrame { SectionScreen(app, LibrarySection.PLAYLISTS, "Playlist", onOpen = { _, _ -> }, onPlayTrack = {}) }
        }
        compose.waitForIdle()
        compose.onNodeWithText(app.getString(R.string.engine_needs_phone)).assertIsDisplayed()
        compose.onNodeWithText(app.getString(R.string.loading)).assertDoesNotExist()
        compose.onRoot().performTouchInput { swipeDown(startY = height * .25f, endY = height * .9f) }
        compose.waitForIdle()
        compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Aggiornamento in corso")).assertDoesNotExist()
    }

    @Test fun aPullOnTheOutputsAsksAgain() {
        var asked = 0
        compose.setContent {
            WatchFrame {
                BasicSwipeToDismissBox(onDismissed = {}, modifier = Modifier.fillMaxSize()) { background ->
                    if (!background) OutputScreen(FakeControls(sampleSnapshot()),
                        load = { asked++; Result.success(DeviceList(listOf(DeviceInfo("tv", "TV", DeviceKind.TV)))) }, onChosen = {})
                }
            }
        }
        compose.waitForIdle()
        compose.onRoot().performTouchInput { swipeDown(startY = height * .25f, endY = height * .9f) }
        compose.waitForIdle()
        assertEquals(2, asked)
    }
}
