// SPDX-License-Identifier: GPL-3.0-only
package dev.lelonio.square.ui.library.stats

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import dev.lelonio.square.R
import dev.lelonio.square.ui.theme.SquareTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [35], qualifiers = "en-rUS-w412dp-h892dp-xhdpi")
class ListeningStatsPageTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = androidx.test.core.app.ApplicationProvider.getApplicationContext<Application>()

    private fun monthStep(tag: String) = compose.onNodeWithTag(tag)

    private fun showReady(fontScale: Float = 1f) = compose.setContent {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
            SquareTheme(darkTheme = false, amoled = false, systemBars = false) {
                ListeningStatsPage(ListeningStatsFixtures.ready, ListeningStatsFixtures.period.month,
                    {}, {}, {}, {}, {}, demo = true)
            }
        }
    }

    /** The one section that opens: its title is the button, wherever its glass has grown to. */
    private fun pressDetails() {
        val title = hasText(context.getString(R.string.listening_stats_details)) and hasClickAction()
        compose.onNode(hasScrollAction()).performScrollToNode(title)
        compose.onNode(title).performClick()
    }

    private val parts = listOf("listening-stats-coverage", "listening-stats-calculation", "listening-stats-receipts-anchor")

    /** G1-29: three kinds of section on one page, two of glass and one that was only rows turning up. */
    @Test fun songHasCoverAndEverythingAboutTheNumbersIsInOneSectionThatOpens() {
        showReady()
        compose.onNode(hasScrollAction()).performScrollToNode(hasTestTag("listening-stats-song-cover"))
        compose.onNodeWithTag("listening-stats-song-cover").assertIsDisplayed()
        parts.forEach { compose.onNodeWithTag(it).assertDoesNotExist() }
        pressDetails()
        parts.forEach { compose.onNodeWithTag(it).assertExists() }
        compose.onNode(hasExpandAction()).assertDoesNotExist()
    }

    private fun hasExpandAction() = SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsActions.Expand)

    /** A2: over the list it covered a title or the numbers of a row at every moment. It is a line of the page. */
    private fun assertTheNoticeCoversNothing() {
        compose.onNode(hasScrollAction()).performScrollToNode(hasTestTag("listening-stats-partial"))
        val month = compose.onNodeWithTag("listening-stats-month").fetchSemanticsNode().boundsInRoot
        val notice = compose.onNodeWithTag("listening-stats-partial").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        org.junit.Assert.assertTrue("$notice under $month", notice.top >= month.bottom)
        val first = compose.onAllNodesWithText(context.getString(R.string.listening_stats_song), useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()
        if (first != null) org.junit.Assert.assertTrue("$notice over ${first.boundsInRoot}", notice.bottom <= first.boundsInRoot.top)
        // And it goes with them: nothing of it is left at the foot of the page.
        repeat(6) { compose.onNode(hasScrollAction()).performTouchInput { swipeUp() }; compose.waitForIdle() }
        compose.onAllNodes(hasTestTag("listening-stats-partial")).fetchSemanticsNodes().forEach {
            org.junit.Assert.assertTrue("still there: ${it.boundsInRoot}", it.boundsInRoot.height < 1f)
        }
    }

    @Test fun monthButtonsRemainUsableAndCannotAdvancePastCurrentMonth() {
        var previous = 0
        var next = 0
        compose.setContent {
            SquareTheme(darkTheme = false, amoled = false, systemBars = false) {
                ListeningStatsPage(ListeningStatsFixtures.ready, ListeningStatsFixtures.period.month,
                    { previous++ }, { next++ }, {}, {}, {}, demo = true)
            }
        }
        compose.onNodeWithTag("listening-stats-demo").assertExists()
        compose.onNodeWithTag("listening-stats-next").assertExists()
        monthStep("listening-stats-next").assertIsNotEnabled()
        monthStep("listening-stats-previous").assertIsEnabled().performClick()
        assertEquals(1, previous)
        assertEquals(0, next)
    }

    @Test fun chartRowsGiveRankAndCountTheirOwnColumnsWhereThereIsRoom() {
        showReady()
        val second = ListeningStatsFixtures.summary.tracks[1].track.name
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(second))
        // One row, one node: rank, name and count are read together and none is lost.
        compose.onNode(hasText(second) and hasText("2") and hasText("25 listens")).assertExists()
    }

    @Test @Config(qualifiers = "en-rUS-w320dp-h760dp-xhdpi")
    fun chartRowsKeepEveryWordOnANarrowPhoneWithLargeText() {
        showReady(fontScale = 2f)
        val second = ListeningStatsFixtures.summary.tracks[1].track.name
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(second))
        compose.onNode(hasText(second) and hasText("2") and hasText("25 listens")).assertExists()
        assertTheNoticeCoversNothing()
    }

    @Test fun loadingErrorEmptyAndAbsentAccountHaveSeparateSemanticsAndNoOldSong() {
        val shown = mutableStateOf(ListeningStatsFixtures.ready)
        compose.setContent {
            SquareTheme(darkTheme = false, amoled = false, systemBars = false) {
                ListeningStatsPage(shown.value, ListeningStatsFixtures.period.month, {}, {}, {}, {}, {}, demo = true)
            }
        }
        compose.onNode(hasScrollAction()).performScrollToNode(hasTestTag("listening-stats-song"))
        compose.onNodeWithTag("listening-stats-song").assertExists()
        val cases = listOf(
            ListeningStatsFixtures.ready.copy(content = StatsContent.Loading) to "loading",
            ListeningStatsFixtures.ready.copy(content = StatsContent.Error) to "error",
            ListeningStatsFixtures.empty() to "empty",
            ListeningStatsFixtures.noAccount() to "no-account",
        )
        cases.forEach { (state, tag) ->
            compose.runOnIdle { shown.value = state }
            compose.onNode(hasScrollAction()).performScrollToNode(hasTestTag("listening-stats-$tag"))
            compose.onNodeWithTag("listening-stats-$tag").assertExists()
            compose.onNodeWithTag("listening-stats-song").assertDoesNotExist()
        }
        compose.onNodeWithTag("listening-stats-reload").assertDoesNotExist()
    }

    @Test fun importedOnlyMonthNeverCreatesAMeasuredSpotifyMinute() {
        val stats = ListeningStatsFixtures.summary.copy(plays = 1, localPlays = 0, spotifyOnlyPlays = 1,
            measuredLocalMs = 0, tracks = emptyList(), artists = emptyList())
        compose.setContent {
            SquareTheme(darkTheme = false, amoled = false, systemBars = false) {
                ListeningStatsPage(ListeningStatsFixtures.ready.copy(content = StatsContent.Ready(stats)),
                    ListeningStatsFixtures.period.month, {}, {}, {}, {}, {}, demo = true)
            }
        }
        compose.onNodeWithTag("listening-stats-empty").assertDoesNotExist()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Minutes on this device"))
        compose.onNodeWithText("Minutes on this device").assertExists()
        compose.onNodeWithText("0").assertExists()
        compose.onNodeWithTag("listening-stats-partial").assertIsDisplayed()
        compose.onNodeWithTag("listening-stats-coverage").assertDoesNotExist()
        pressDetails()
        compose.onNodeWithText("Partial history").assertExists()
    }

    @Test
    @Config(qualifiers = "it-rIT-w412dp-h892dp-xhdpi")
    fun oneListenAndOneMinuteUseSingularInTheSummaryAndRankedRows() {
        val song = ListeningStatsFixtures.summary.tracks.first().copy(plays = 1, localPlays = 1, spotifyOnlyPlays = 0)
        val stats = ListeningStatsFixtures.summary.copy(
            plays = 1, localPlays = 1, spotifyOnlyPlays = 0, measuredLocalMs = 60_000,
            tracks = listOf(song), artists = listOf(song.track.artist to 1L),
        )
        compose.setContent {
            SquareTheme(darkTheme = false, amoled = false, systemBars = false) {
                ListeningStatsPage(
                    ListeningStatsFixtures.ready.copy(content = StatsContent.Ready(stats)),
                    ListeningStatsFixtures.period.month, {}, {}, {}, {}, {}, demo = true,
                )
            }
        }
        val page = compose.onNode(hasScrollAction())
        page.performScrollToNode(hasTestTag("listening-stats-song"))
        compose.onAllNodesWithText("1 ascolto").onFirst().assertExists()
        compose.onNodeWithText("1 ascolti").assertDoesNotExist()
        page.performScrollToNode(hasTestTag("listening-stats-totals"))
        compose.onNodeWithText("Ascolto").assertExists()
        compose.onNodeWithText("Minuto su questo dispositivo").assertExists()
        for (tag in listOf("listening-stats-tracks", "listening-stats-artists")) {
            page.performScrollToNode(hasTestTag(tag))
            compose.onNode(hasText("1 ascolto") and hasAnyAncestor(hasTestTag(tag))).assertExists()
        }
    }

    @Test fun detailsAreSecondaryAndCanClose() {
        compose.setContent {
            SquareTheme(darkTheme = false, amoled = false, systemBars = false) {
                ListeningStatsPage(ListeningStatsFixtures.ready, ListeningStatsFixtures.period.month,
                    {}, {}, {}, {}, {}, demo = true)
            }
        }
        compose.onNodeWithTag("listening-stats-coverage").assertDoesNotExist()
        compose.onNodeWithTag("listening-stats-partial").assertIsDisplayed()
        pressDetails()
        compose.onNodeWithTag("listening-stats-coverage").assertExists()
        pressDetails()
        compose.onNodeWithTag("listening-stats-coverage").assertDoesNotExist()
        assertTheNoticeCoversNothing()
    }

    /** B-10: «partial» over an error, a month being read or nobody signed in said it of nothing. */
    @Test fun theNoticeIsOnlyThereWithNumbersItSpeaksOf() {
        val shown = mutableStateOf(ListeningStatsFixtures.ready.copy(content = StatsContent.Error))
        compose.setContent {
            SquareTheme(darkTheme = false, amoled = false, systemBars = false) {
                ListeningStatsPage(shown.value, ListeningStatsFixtures.period.month, {}, {}, {}, {}, {})
            }
        }
        for (state in listOf(shown.value, ListeningStatsFixtures.empty(), ListeningStatsFixtures.noAccount())) {
            compose.runOnIdle { shown.value = state }
            compose.waitForIdle()
            compose.onNodeWithTag("listening-stats-partial").assertDoesNotExist()
        }
        compose.runOnIdle { shown.value = ListeningStatsFixtures.ready }
        compose.waitForIdle()
        compose.onNodeWithTag("listening-stats-partial").assertIsDisplayed()
    }

    /** On a phone on its side as well, where it floated in the middle of the page. */
    @Test @Config(qualifiers = "en-rUS-w780dp-h360dp-land-xhdpi")
    fun theNoticeIsInItsPlaceOnAPhoneOnItsSide() {
        showReady()
        val month = compose.onNodeWithTag("listening-stats-month").fetchSemanticsNode().boundsInRoot
        val notice = compose.onNodeWithTag("listening-stats-partial").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        org.junit.Assert.assertTrue("$notice under $month", notice.top >= month.bottom)
        compose.onNodeWithTag("listening-stats-song-cover").assertExists()
        org.junit.Assert.assertTrue(notice.bottom <= compose.onNodeWithTag("listening-stats-song").fetchSemanticsNode().boundsInRoot.top)
    }

    /** M5: the songs of the month are songs: they play, and have their menu. */
    /** The minutes are in the theme's second colour, which nobody measured: a dark blue on the dark, at 2.2:1. */
    @Test fun bothTotalsAreReadUnderAnyCover() {
        val covers = listOf(0xFF1D3FAE, 0xFFC4262E, 0xFF2E7D4F, 0xFFF5D547, 0xFF050507, 0xFFFCFCF7).map { androidx.compose.ui.graphics.Color(it) }
        val shown = mutableStateOf(Triple(covers[0], true, false))
        var pane = androidx.compose.ui.graphics.Color.Unspecified
        compose.setContent {
            val (cover, dark, amoled) = shown.value
            val tone = dev.lelonio.square.ui.theme.PictureTone(cover, cover)
            androidx.compose.runtime.key(shown.value) {
                CompositionLocalProvider(dev.lelonio.square.ui.theme.LocalPageTone provides tone) {
                    SquareTheme(seed = cover, darkTheme = dark, amoled = amoled, systemBars = false) {
                        pane = dev.lelonio.square.ui.theme.artworkGroupReference()
                        ListeningStatsPage(ListeningStatsFixtures.ready, ListeningStatsFixtures.period.month, {}, {}, {}, {}, {}, demo = true)
                    }
                }
            }
        }
        for (cover in covers) for ((dark, amoled) in listOf(false to false, true to false, true to true)) {
            compose.runOnIdle { shown.value = Triple(cover, dark, amoled) }
            compose.waitForIdle()
            compose.onNode(hasScrollAction()).performScrollToNode(hasTestTag("listening-stats-totals"))
            for (tag in listOf("listening-stats-plays", "listening-stats-minutes")) {
                val number = compose.onAllNodes(hasAnyAncestor(hasTestTag(tag)) and hasText("", substring = true), useUnmergedTree = true).onFirst()
                val out = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                number.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action!!.invoke(out)
                val contrast = dev.lelonio.square.ui.Oklch.contrast(out.first().layoutInput.style.color, pane)
                org.junit.Assert.assertTrue("$tag at $contrast:1 under $cover, dark=$dark, amoled=$amoled", contrast >= 4.5f)
            }
        }
    }

    /** A damaged history begins again from nothing: the page says why, and says nothing of it the rest of the time. */
    @Test fun aHistoryPutAsideIsSaidOnThePage() {
        val said = androidx.compose.runtime.mutableStateOf(false)
        compose.setContent {
            SquareTheme(darkTheme = false, amoled = false, systemBars = false) {
                ListeningStatsPage(ListeningStatsFixtures.ready, ListeningStatsFixtures.period.month, {}, {}, {}, {}, {},
                    historySetAside = said.value)
            }
        }
        compose.onNodeWithTag("listening-stats-set-aside").assertDoesNotExist()
        compose.runOnIdle { said.value = true }
        compose.onNodeWithText(context.getString(R.string.listening_stats_set_aside)).assertIsDisplayed()
    }

    @Test fun aSongOfTheMonthPlays() {
        val played = mutableListOf<String>()
        compose.setContent {
            SquareTheme(darkTheme = false, amoled = false, systemBars = false) {
                ListeningStatsPage(ListeningStatsFixtures.ready, ListeningStatsFixtures.period.month, {}, {}, {}, {}, {},
                    onPlay = { played += it.name })
            }
        }
        val second = ListeningStatsFixtures.summary.tracks[1].track.name
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(second))
        compose.onNodeWithText(second).performClick()
        assertEquals(listOf(second), played)
    }
}
