// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidUpdateController
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.FriendListen
import dev.lelonio.square.playback.soloist.SoloistGuideState
import dev.lelonio.square.playback.soloist.SoloistGuideStep
import dev.lelonio.square.ui.airpods.AirPodsQuickOverlay
import dev.lelonio.square.ui.airpods.AirPodsSettingsPage
import dev.lelonio.square.ui.airpods.AirPodsSettingsPages
import dev.lelonio.square.ui.airpods.uiFixture
import dev.lelonio.square.ui.components.FriendsPanel
import dev.lelonio.square.ui.components.SharedTrackCard
import dev.lelonio.square.ui.downloads.LegacyDownloadsChoiceContent
import dev.lelonio.square.ui.library.BatchAdd
import dev.lelonio.square.ui.player.AddToPlaylistSheet
import dev.lelonio.square.ui.player.DeviceList
import dev.lelonio.square.ui.settings.I10WebApiAccess
import dev.lelonio.square.ui.settings.I10WebApiRequest
import dev.lelonio.square.ui.settings.SettingsPage
import dev.lelonio.square.ui.settings.SettingsPageRequest
import dev.lelonio.square.ui.settings.SettingsScreen
import dev.lelonio.square.ui.soloist.SoloistGuideSheet
import dev.lelonio.square.ui.theme.SquareTheme
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Sheets, alerts and settings on a phone 360 dp wide, in German, with letters of every size: no word is broken into a
 * few letters to a line, which is what is left of a button that shares its row with something wider.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = SquareApplication::class, qualifiers = "de-w360dp-h2400dp-mdpi",
    shadows = [SquareAppPlayerTest.NoStartup::class])
class NarrowSheetsTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<SquareApplication>()
    private var shown by mutableIntStateOf(0)

    @After fun nothingPending() = SettingsPageRequest.consume()

    private val list = CatalogPlaylist("spotify:playlist:1", "Lieblingslieder", editable = true)
    private val song = CatalogTrack("spotify:track:1", "Donaudampfschifffahrt", "Die Band", album = "Ein Album")

    private val sheets: List<Pair<String, @Composable () -> Unit>> = buildList {
        val menus = RootMenus()
        add("delete playlist" to { menus.deleting.value = list; DeletePlaylistAlert(menus) {} })
        add("name playlist" to { dev.antigravity.fluidengine.ui.fluid.FluidPromptAlert(
            title = app.getString(dev.lelonio.square.R.string.new_playlist), initialValue = "",
            confirmLabel = app.getString(dev.lelonio.square.R.string.create),
            cancelLabel = app.getString(dev.lelonio.square.R.string.cancel), onConfirm = {}, onDismissRequest = {}) })
        add("old downloads" to { LegacyDownloadsChoiceContent("Alessandra", {}, {}, null) })
        for (stopped in listOf(false, true)) add("add to playlist, stopped $stopped" to {
            AddToPlaylistSheet(MainViewModel.AddToPlaylistState(open = true, trackUri = song.uri, trackTitle = song.name,
                playlists = List(4) { list.copy(uri = "spotify:playlist:$it") }), {}, {},
                batch = BatchAdd(list, listOf("a", "b", "c"), added = 1, running = !stopped, stopped = stopped), onCreate = {})
        })
        for (friends in listOf(emptyList(), listOf(FriendListen("u", "Marta", null, song.uri, song.name, "Die Band", null, "", 0L)))) {
            add("friends ${friends.size}" to { FriendsPanel(visible = true, friends = friends, onOpenTrack = {}, onDismiss = {}) })
        }
        add("shared song" to { SharedTrackCard(true, song, {}, {}, {}) })
        add("personal key" to { I10WebApiAccess(I10WebApiRequest(), MainViewModel.WebApiState(), {}, {}, {}, {}, {}, {}) })
        add("artist's key" to { I10WebApiAccess(I10WebApiRequest(list), MainViewModel.WebApiState(), {}, {}, {}, {}, {}, {}) })
        for (step in SoloistGuideStep.entries) add("Soloist's guide $step" to {
            SoloistGuideSheet(visible = true, onClose = {}, state = SoloistGuideState(step, keyDone = step != SoloistGuideStep.KEY,
                downloadDone = step == SoloistGuideStep.PAIR, pairDone = false, problem = null))
        })
        add("devices" to { DeviceList(MainViewModel.DevicesState(open = true, devices = listOf(
            MainViewModel.SpotifyDevice("a", "Wohnzimmerlautsprecher", "SPEAKER", isActive = true, volume = 30_000),
            MainViewModel.SpotifyDevice("b", "Arbeitszimmerrechner", "COMPUTER", isActive = false))), {}, {}, onContinueOnWatch = {}) })
        add("AirPods, quick" to { AirPodsQuickOverlay(uiFixture(), true, {}, {}, {}) })
        for (page in AirPodsSettingsPage.entries) add("AirPods, $page" to {
            AirPodsSettingsPages(uiFixture(), {}, PaddingValues(0.dp), rememberGlassBackdrop(), {}, start = page) })
        for (page in listOf(null) + (SettingsPage.entries - SettingsPage.Soloist)) add("settings, ${page ?: "list"}" to {
            if (page != null) SettingsPageRequest.request(page)
            SettingsScreen(
                state = MainViewModel.UiState.Ready("Alessandra", emptyList()), webApi = MainViewModel.WebApiState(),
                contentPadding = PaddingValues(0.dp), ground = rememberGlassBackdrop(), deviceName = "Telefon",
                onClientIdChange = {}, onConnectWebApi = {}, onDisconnectWebApi = {}, onLogOut = {},
                onShowTutorial = {}, language = "", onLanguage = {}, showLocalFiles = false, onShowLocalFiles = {},
                onBack = {}, onOpenAirPods = {},
            )
        })
    }

    private fun everySheet() {
        app.applicationInfo.nativeLibraryDir = app.cacheDir.resolve("fixture-native").absolutePath
        compose.setContent {
            val updates = rememberFluidUpdateController(updater = app.updater,
                currentVersion = dev.lelonio.square.update.FluidifyUpdates.currentVersion)
            SquareTheme(darkTheme = true, amoled = false, systemBars = false) {
                key(shown) {
                    val ground = rememberGlassBackdrop()
                    val modal = rememberFluidGlassModalHostState()
                    CompositionLocalProvider(dev.lelonio.square.update.LocalUpdateController provides updates,
                        LocalGlassBackdrop provides ground, LocalFluidGlassModalHostState provides modal,
                        LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
                        Box(Modifier.fillMaxSize()) { sheets[shown].second(); FluidGlassModalHost(modal, ground) }
                    }
                }
            }
        }
        val torn = mutableListOf<String>()
        for (index in sheets.indices) {
            compose.runOnIdle { shown = index }
            compose.waitForIdle()
            val texts = texts()
            assertTrue("${sheets[index].first}: nothing to read", texts.isNotEmpty())
            texts.forEach { text -> torn(text)?.let { torn += "${sheets[index].first}: $it" } }
        }
        assertTrue(torn.distinct().joinToString("\n", "words in pieces:\n"), torn.isEmpty())
    }

    private fun texts(): List<TextLayoutResult> = compose.onAllNodes(
        SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes()
        .flatMap { node -> mutableListOf<TextLayoutResult>().also {
            node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(it) } }

    /**
     * A word cut in two in less than [SQUEEZED]: what it shares its row with left it too little. German at 200% also has
     * words longer than a whole row, which are cut wherever they stand.
     */
    private fun torn(layout: TextLayoutResult): String? {
        val text = layout.layoutInput.text.text
        if (layout.size.width >= SQUEEZED) return null
        for (line in 0 until layout.lineCount - 1) {
            val start = layout.getLineStart(line)
            val end = layout.getLineEnd(line)
            if (end !in 1 until text.length || !text[end - 1].isLetter() || !text[end].isLetter()) continue
            val from = (end - 1 downTo 0).firstOrNull { !text[it].isLetter() }?.plus(1) ?: 0
            val to = (end until text.length).firstOrNull { !text[it].isLetter() } ?: text.length
            return "«$text» in ${layout.size.width} px: «${text.substring(from, end)}|${text.substring(end, to)}»"
        }
        return null
    }

    /** The check itself sees a button left with no room. */
    @Test fun aWordWithNoRoomIsSeen() {
        compose.setContent {
            Box(Modifier.width(30.dp)) { androidx.compose.material3.Text("Speichern") }
        }
        assertTrue(texts().joinToString { l -> "${l.size}: " + (0 until l.lineCount).map { l.layoutInput.text.text.substring(l.getLineStart(it), l.getLineEnd(it)) } },
            texts().mapNotNull(::torn).isNotEmpty())
    }

    @Test fun noWordIsInPieces() = everySheet()
    @Config(fontScale = 1.3f) @Test fun norWithLargeText() = everySheet()
    @Config(fontScale = 2f) @Test fun norWithTheLargest() = everySheet()
    @Config(qualifiers = "it-w360dp-h2400dp-mdpi", fontScale = 2f) @Test fun norInItalian() = everySheet()

    private companion object {
        /** Half of what a sheet leaves to its words at 360 dp. */
        const val SQUEEZED = 150
    }
}
