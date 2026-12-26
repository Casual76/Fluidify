// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasBackdrop
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.lelonio.square.R
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.DownloadState
import dev.lelonio.square.data.FriendListen
import dev.lelonio.square.data.HistoryAccess
import dev.lelonio.square.data.HistoryAccount
import dev.lelonio.square.data.HistoryArchiveEntry
import dev.lelonio.square.data.HistorySession
import dev.lelonio.square.data.HomeShelf
import dev.lelonio.square.data.ListeningEvent
import dev.lelonio.square.data.SearchItem
import dev.lelonio.square.data.SearchResults
import dev.lelonio.square.ui.components.FriendsPanel
import dev.lelonio.square.ui.components.SharedTrackCard
import dev.lelonio.square.ui.components.SongsNow
import dev.lelonio.square.ui.home.HomeScreen
import dev.lelonio.square.ui.library.BatchAdd
import dev.lelonio.square.ui.library.LibraryScreen
import dev.lelonio.square.ui.library.PlaylistScreen
import dev.lelonio.square.ui.library.history.ListeningHistoryPage
import dev.lelonio.square.ui.library.history.ListeningHistoryPhase
import dev.lelonio.square.ui.library.history.ListeningHistoryRequest
import dev.lelonio.square.ui.library.history.ListeningHistoryState
import dev.lelonio.square.ui.library.stats.ListeningStatsFixtures
import dev.lelonio.square.ui.library.stats.ListeningStatsPage
import dev.lelonio.square.ui.library.stats.StatsContent
import dev.lelonio.square.ui.library.stats.StatsTrack
import dev.lelonio.square.ui.player.AddToPlaylistSheet
import dev.lelonio.square.ui.player.PlaylistPicker
import dev.lelonio.square.ui.search.SearchScreen
import dev.lelonio.square.ui.theme.LocalPageEndInset
import dev.lelonio.square.ui.theme.LocalPageTone
import dev.lelonio.square.ui.theme.SquareTheme
import dev.lelonio.square.ui.theme.pageFloor
import dev.lelonio.square.ui.theme.rememberArtworkColor
import dev.lelonio.square.ui.theme.rememberArtworkTone
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The pages next to each other, and each of them left and come back to: what the review of 23/12 found by putting them
 * side by side (REV-PAGINE.md). One column, one air, one tile, one row, one bar; and nothing that starts again, half way
 * down, dark, or with the wrong song.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = SquareApplication::class, qualifiers = "it-rIT-w412dp-h915dp-mdpi",
    shadows = [SquareAppPlayerTest.NoStartup::class])
class PagineInsiemeTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<SquareApplication>()

    private val songs = List(60) { CatalogTrack("spotify:track:$it", "Canzone $it", "Banda $it", durationMs = 200_000L + it) }
    private val menu = listOf(FluidContextAction("Voce del menu") {})

    @Before fun covers() {
        coil.Coil.setImageLoader(coil.ImageLoader.Builder(app).dispatcher(kotlinx.coroutines.Dispatchers.Unconfined)
            .fetcherDispatcher(kotlinx.coroutines.Dispatchers.Unconfined).decoderDispatcher(kotlinx.coroutines.Dispatchers.Unconfined)
            .transformationDispatcher(kotlinx.coroutines.Dispatchers.Unconfined).build())
    }

    @Composable private fun Stage(font: Float, dark: Boolean, panel: Int, seed: Color? = null, content: @Composable () -> Unit) {
        val ground = rememberGlassBackdrop()
        val page = rememberGlassBackdrop()
        val modal = rememberFluidGlassModalHostState()
        val density = LocalDensity.current
        SquareTheme(seed = seed, darkTheme = dark, amoled = false, systemBars = false) {
            CompositionLocalProvider(LocalGlassBackdrop provides page, LocalFluidCanvasBackdrop provides ground, LocalFluidGlassModalHostState provides modal,
                LocalFluidMotionPolicy provides FluidMotionPolicy(0f), LocalPageEndInset provides panel.dp, LocalContentColor provides MaterialTheme.colorScheme.onSurface,
                LocalDensity provides Density(density.density, font)) {
                Box(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxSize().glassBackdropSource(ground).background(pageFloor))
                    content()
                    FluidGlassModalHost(modal, page)
                }
            }
        }
    }
    private fun show(font: Float = 1f, dark: Boolean = true, panel: Int = 0, content: @Composable () -> Unit) =
        compose.setContent { Stage(font, dark, panel) { content() } }

    private fun word(id: Int, vararg args: Any) = app.getString(id, *args)
    private fun SemanticsNodeInteraction.bounds(): Rect = fetchSemanticsNode().boundsInRoot
    private fun list() = compose.onAllNodes(hasScrollToNodeAction()).onFirst()
    private fun reach(text: String) = list().performScrollToNode(hasText(text))
    private fun text(value: String) = compose.onAllNodesWithText(value, useUnmergedTree = true).onLast()
    private fun row(value: String) = compose.onNode(hasText(value) and androidx.compose.ui.test.hasClickAction())
    private fun laidOut(value: String): TextLayoutResult {
        val out = mutableListOf<TextLayoutResult>()
        text(value).fetchSemanticsNode().config.getOrNull(SemanticsActions.GetTextLayoutResult)!!.action!!.invoke(out)
        return out.first()
    }
    private fun press(node: SemanticsNodeInteraction) {
        compose.runOnIdle { }
        node.fetchSemanticsNode().config[SemanticsActions.OnClick].action!!.invoke()
        compose.waitForIdle()
    }
    /** The songs on the page, from the top: which, and where. */
    private fun inSight() = compose.onAllNodes(hasText("Canzone ", substring = true), useUnmergedTree = true).fetchSemanticsNodes()
        .filter { it.boundsInRoot.height > 10f }
        .associate { it.config[SemanticsProperties.Text].first().text to it.boundsInRoot.top }

    // ------------------------------------------------------------------ the pages

    @Composable private fun Search(state: MainViewModel.SearchState, now: String? = null, offline: Boolean = false,
        downloaded: (CatalogTrack) -> DownloadState = { DownloadState.None }) = SearchScreen(
        state = state, webApi = MainViewModel.WebApiState(), contentPadding = PaddingValues(0.dp), nowPlayingUri = now, offline = offline,
        trackDownload = downloaded, onClientIdChange = {}, onConnectWebApi = {}, onPlayTrack = { _, _ -> }, history = emptyList(),
        onClearHistory = {}, onEnqueue = {}, trackActions = { menu }, onOpenContext = {})

    private fun answer(query: String, mark: String = "") = MainViewModel.SearchState(query = query, results = SearchResults(
        tracks = List(30) { CatalogTrack("spotify:track:$mark$it", "Canzone $mark$it", "Banda", durationMs = 1_000L) },
        artists = List(6) { SearchItem("spotify:artist:$mark$it", "Artista $mark$it", "Artista", null) },
        albums = List(6) { SearchItem("spotify:album:$mark$it", "Disco $mark$it", "Banda", null) }))

    @Composable private fun Record(state: MainViewModel.PlaylistState, onRetry: (() -> Unit)? = null) = PlaylistScreen(
        state = state, contentPadding = PaddingValues(top = 24.dp, bottom = 80.dp), nowPlayingUri = null, onBack = {}, onPlay = { _, _, _ -> },
        onEnqueue = {}, shuffleOn = false, onToggleShuffle = {}, onAddToPlaylist = {}, trackActions = { menu }, onRetry = onRetry)
    private val record = MainViewModel.PlaylistState(uri = "spotify:playlist:a", name = "Una playlist", tracks = songs)
    private fun albums(cover: String? = null) = List(4) { SearchItem("spotify:album:$it", "Disco $it", "2026", cover) }

    private val here = HistorySession(HistoryAccess(HistoryAccount("prova"), 1))
    private fun heard(query: String = "", reload: Long = 0) = ListeningHistoryState(ListeningHistoryRequest(here, query, 0, reload),
        ListeningHistoryPhase.READY, songs.mapIndexed { index, song ->
            val at = 1_798_000_000_000L - index * 3_600_000L
            HistoryArchiveEntry(ListeningEvent("e$index", song, at, at + song.durationMs, null, true, at), at)
        })
    @Composable private fun History(state: ListeningHistoryState, songs: SongsNow = SongsNow(actions = { menu })) =
        ListeningHistoryPage(state, {}, {}, {}, {}, onPlay = {}, songs = songs)

    private val month = ListeningStatsFixtures.ready.copy(content = StatsContent.Ready(ListeningStatsFixtures.summary.copy(
        tracks = List(5) { StatsTrack(songs[it], 31L - it * 5, 18, 13) }, artists = List(5) { "Banda $it" to 31L - it * 5 })))
    @Composable private fun Statistics(songs: SongsNow = SongsNow(actions = { menu }), onPlay: ((CatalogTrack) -> Unit)? = {}) =
        ListeningStatsPage(month, ListeningStatsFixtures.period.month, {}, {}, {}, {}, {}, onPlay = onPlay, songs = songs)

    @Composable private fun Library(playlists: List<CatalogPlaylist>, artists: List<SearchItem> = emptyList()) = LibraryScreen(
        MainViewModel.UiState.Ready("Prova", playlists), PaddingValues(bottom = 80.dp), rememberGlassBackdrop(), onLogIn = {}, onRetry = {},
        onOpenPlaylist = {}, playlistOrder = emptyList(), artists = artists)
    @Composable private fun Home(shelves: List<HomeShelf>, state: MainViewModel.UiState = MainViewModel.UiState.Ready("Prova", emptyList())) {
        val ground = rememberGlassBackdrop()
        Box(Modifier.fillMaxSize().glassBackdropSource(ground).background(pageFloor))
        HomeScreen(state = state, contentPadding = PaddingValues(0.dp),
            ground = ground, onLogIn = {}, onRetry = {}, onOpenPlaylist = {}, playlistOrder = emptyList(), recent = emptyList(),
            onPlayRecent = { _, _ -> }, onPlayFeed = { _, _, _ -> }, onOpenItem = {}, onOpenSettings = {}, feed = MainViewModel.FeedState(), shelves = shelves)
    }
    private fun lists(cover: String? = null, many: Int = 4) = List(many) { CatalogPlaylist("spotify:playlist:$it", "Lista $it", cover) }
    private val artists = List(3) { SearchItem("spotify:artist:$it", "Artista $it", "", null) }

    // ------------------------------------------------------------------ the same measures

    /** Four pages of rows and one column: 760 dp of them, with the margins outside (it was 720 in two of the four). */
    @Config(qualifiers = "it-rIT-sw800dp-w1280dp-h800dp-land-mdpi")
    @Test fun onATabletEveryPageOfRowsHasTheSameColumn() {
        var page by mutableStateOf(0)
        show {
            when (page) {
                0 -> Search(answer("a"))
                1 -> Record(record)
                2 -> History(heard())
                3 -> Statistics()
            }
        }
        val seen = (0..3).map { which ->
            compose.runOnIdle { page = which }
            compose.waitForIdle()
            reach("Canzone 0")
            // The dots end the row: the two sides of the column.
            text("Canzone 0").bounds().left to compose.onAllNodes(hasContentDescription(word(R.string.pagine_more_for, "Canzone 0"))).onLast().bounds().right
        }
        for ((left, right) in seen.dropLast(1)) {
            assertEquals("$seen", seen[0].first, left, 1f)
            assertEquals("$seen", seen[0].second, right, 1f)
        }
        assertEquals("$seen", 260f + 46f + 14f, seen[0].first, 1f)
        compose.runOnIdle { page = 3 }
        compose.waitForIdle()
        assertEquals("the statistics", 260f, compose.onNodeWithTag("listening-stats-song").bounds().left, 1f)
        assertEquals("the statistics", 1020f, compose.onNodeWithTag("listening-stats-song").bounds().right, 1f)
    }

    /** 20 over the name of a section and 8 under it: in four pages, with a button beside it or not. */
    @Test fun aSectionHasTheSameAirOnEveryPage() {
        var page by mutableStateOf(0)
        show {
            when (page) {
                0 -> Search(answer("a"))
                1 -> Record(record)
                2 -> Record(record.copy(kind = MainViewModel.DetailKind.ARTIST, tracks = songs.take(3), albums = albums(), singles = albums().map { it.copy(uri = it.uri + "s", title = "Singolo") }))
                3 -> Statistics()
                4 -> androidx.compose.foundation.layout.Column {
                    for (name in listOf("Uno", "Due")) dev.lelonio.square.ui.settings.Section(name) {
                        Box(Modifier.testTag("group $name")) { dev.lelonio.square.ui.settings.InfoRow("Versione", "4.0") }
                    }
                }
            }
        }
        fun air(over: Rect?, name: String, under: () -> Rect, what: String) {
            val title = text(name).bounds()
            if (over != null) assertEquals("over «$name» $what", 20f, title.top - over.bottom, 1f)
            assertEquals("under «$name» $what", 8f, under().top - title.bottom, 1f)
        }
        fun Rect.withItsMargin() = Rect(left, top - 2f, right, bottom + 2f)
        reach("Artista 0")
        air(row("Canzone 3").bounds().withItsMargin(), word(R.string.artists), { row("Artista 0").bounds().withItsMargin() }, "in Cerca")
        compose.runOnIdle { page = 1 }; compose.waitForIdle()
        reach("Canzone 0")
        air(null, word(R.string.tracks), { row("Canzone 0").bounds().withItsMargin() }, "in a playlist, with the order beside it")
        compose.runOnIdle { page = 2 }; compose.waitForIdle()
        list().performScrollToNode(hasText(word(R.string.singles_and_eps)))
        list().performTouchInput { swipe(Offset(200f, 500f), Offset(200f, 250f), 400) }; compose.waitForIdle()
        air(compose.onNodeWithText("Disco 0").bounds(), word(R.string.singles_and_eps), { compose.onAllNodesWithText("Singolo").onFirst().bounds() }, "on an artist's page")
        compose.runOnIdle { page = 3 }; compose.waitForIdle()
        reach("Canzone 0")
        air(null, word(R.string.listening_stats_song), { compose.onNodeWithTag("listening-stats-song").bounds() }, "in the statistics")
        air(compose.onNodeWithTag("listening-stats-totals").bounds(), word(R.string.listening_stats_tracks),
            { compose.onAllNodes(hasText("Canzone 0") and hasText("1")).onFirst().bounds().withItsMargin() }, "in the statistics")
        compose.runOnIdle { page = 4 }; compose.waitForIdle()
        air(compose.onNodeWithTag("group Uno").bounds(), "Due", { compose.onNodeWithTag("group Due").bounds() }, "in the settings")
    }

    /** A record on its artist's page is the tile of a playlist in Home: the same size, the same corner, the same name. */
    @Test fun aRecordIsTheSameTileInHomeAndOnItsArtistsPage() {
        val white = cover(Color.White)
        var page by mutableStateOf(0)
        show {
            if (page == 0) Home(listOf(HomeShelf("Mattina lenta", lists(white))))
            else Record(record.copy(kind = MainViewModel.DetailKind.ARTIST, tracks = songs.take(3), albums = albums(white)))
        }
        fun tile(name: String): List<Float> {
            repeat(3) { compose.waitForIdle(); Thread.sleep(30) }
            val at = compose.onNodeWithText(name).bounds()
            val name = laidOut(name).layoutInput.style
            return listOf(at.width, flat(at.left + at.width / 2, at.top + at.width / 2, at.width), name.fontSize.value, name.fontWeight!!.weight.toFloat())
        }
        reach("Mattina lenta")
        val home = tile("Lista 0")
        compose.runOnIdle { page = 1 }; compose.waitForIdle()
        list().performScrollToNode(hasText("Disco 0"))
        list().performTouchInput { swipe(Offset(200f, 500f), Offset(200f, 300f), 400) }
        val artist = tile("Disco 0")
        home.zip(artist).forEach { (a, b) -> assertEquals("Home $home, artist $artist", a, b, 1.5f) }
        assertEquals(152f, artist.first(), 0.5f)
    }

    /** Grid or list, the first cover is as far from the artists over it. */
    @Test fun theLibraryStartsAtTheSamePlaceInAListAndInAGrid() {
        val lists = lists()
        app.libraryView.grid = true
        var grid by mutableStateOf(true)
        show { androidx.compose.runtime.key(grid) { Library(lists, artists) } }
        val gaps = listOf(true, false).map { which ->
            app.libraryView.grid = which
            compose.runOnIdle { grid = which }
            compose.waitForIdle()
            val under = compose.onNodeWithText("Artista 0").bounds().bottom
            val first = compose.onNodeWithText("Lista 0").bounds()
            // A row's cover stands in its middle; a tile is its cover.
            (if (which) first.top else first.center.y - 23f) - under
        }
        assertEquals("grid and list $gaps", gaps[0], gaps[1], 1f)
        assertEquals("$gaps", 20f, gaps[0], 1f)
    }

    /** 17 and in the same weight, on every sheet and panel. */
    @Test fun everySheetIsNamedAlike() {
        var page by mutableStateOf(0)
        show {
            AddToPlaylistSheet(MainViewModel.AddToPlaylistState(open = page == 0, trackUri = "spotify:track:a", trackTitle = "Canzone", playlists = lists()), {}, {})
            FriendsPanel(visible = page == 1, friends = listOf(FriendListen("u", "Marta", null, "spotify:track:1", "Canzone", "Banda", null, "", 0L)), onOpenTrack = {}, onDismiss = {})
        }
        val names = listOf(R.string.add_to_playlist, R.string.friends_listening).mapIndexed { index, name ->
            compose.runOnIdle { page = index }
            compose.waitForIdle()
            laidOut(word(name)).layoutInput.style.let { it.fontSize.value to it.fontWeight }
        }
        assertEquals("$names", names[0], names[1])
        assertEquals(17f, names[0].first, 0f)
    }

    /** The note of the history starts where its field and its rows do. */
    @Test fun theNoteOfTheHistoryIsAtTheMargin() {
        show { History(heard()) }
        val note = compose.onAllNodes(hasText(word(R.string.wf_i14_scope)) or hasText(word(R.string.wf_i14_recording_paused)), useUnmergedTree = true).onFirst()
        assertEquals(20f, note.bounds().left, 0.6f)
    }

    /** Written as every other line of the app, and not in capitals. */
    @Test fun aSharedSongIsSaidAsTheRest() {
        for (language in listOf("it", "en", "de", "es", "fr", "pt", "tr")) {
            val said = app.createConfigurationContext(Configuration(app.resources.configuration).apply { setLocale(java.util.Locale.forLanguageTag(language)) })
                .getString(R.string.pagine_shared_song)
            assertTrue("$language: $said", said.drop(1) != said.drop(1).uppercase())
        }
    }

    /** Home had a wash of black over its top, before anything had moved: the only page that did. By day, where it is seen. */
    @Test fun theTopOfHomeIsThePagesOwn() {
        var page by mutableStateOf(0)
        show(dark = false) { if (page == 0) Home(listOf(HomeShelf("Scaffale", lists()))) else Library(lists()) }
        fun top() = Color(picture().getPixel(120, 8))
        val home = top()
        compose.runOnIdle { page = 1 }; compose.waitForIdle()
        assertEquals("the top of Home and of the library, at rest", Oklch.luminance(top()), Oklch.luminance(home), 0.01f)
    }

    /** And a lid over what went by under its bar. */
    @Test fun theBarOfHomeIsNoLid() {
        val white = cover(Color.White)
        show { Home(List(6) { HomeShelf("Scaffale $it", lists(white).map { row -> row.copy(uri = row.uri + it) }) }) }
        // Until a white cover is behind the lower half of the bar.
        repeat(40) {
            val under = compose.onAllNodes(hasText("Lista 0")).fetchSemanticsNodes().firstOrNull { it.positionInRoot.y in -100f..10f && it.size.height > 100 && it.boundsInRoot.height > 40f }
            if (under != null) return@repeat
            list().performTouchInput { down(Offset(200f, 600f)); repeat(8) { moveBy(Offset(0f, -6f)) }; up() }
            compose.waitForIdle()
        }
        repeat(4) { compose.waitForIdle(); Thread.sleep(30) }
        picture()
        val floor = Color(picture.getPixel(8, 300))
        val seen = (30..110).maxOf { x -> Oklch.contrast(Color(picture.getPixel(x, 40)), floor) }
        assertTrue("what goes by under the bar is not seen at all: $seen:1", seen >= 1.5f)
    }

    // ------------------------------------------------------------------ round at every density (P3)

    @Config(qualifiers = "it-rIT-w384dp-h832dp-420dpi")
    @Test fun anArtistIsRoundOnAnS25() = round()
    @Config(qualifiers = "it-rIT-w753dp-h1205dp-340dpi")
    @Test fun anArtistIsRoundOnATabS9() = round()

    private fun round() {
        val white = cover(Color.White)
        val density = app.resources.displayMetrics.density
        var page by mutableStateOf(0)
        app.libraryView.grid = false
        val singer = SearchItem("spotify:artist:a", "Una cantante", "Artista", white)
        show {
            if (page == 0) Search(MainViewModel.SearchState(query = "a", results = SearchResults(artists = listOf(singer))))
            else Library(lists(), listOf(singer))
        }
        fun cover(what: String, x: Float, y: Float, side: Float) {
            val flat = flat(x, y, side)
            // Along its top a circle is straight for a fifth of its side, and a square with soft corners for a third.
            assertTrue("$what at ${density * 160} dpi: straight for $flat of $side", flat / side < 0.29f)
        }
        repeat(3) { compose.waitForIdle(); Thread.sleep(30) }
        fun row() = compose.onAllNodesWithText("Una cantante").onLast().bounds()
        cover("in Cerca", row().left + (12 + 23) * density, row().center.y, 46 * density)
        compose.runOnIdle { page = 1 }
        repeat(3) { compose.waitForIdle(); Thread.sleep(30) }
        val face = compose.onAllNodesWithText("Una cantante").onFirst().bounds()
        cover("on the shelf of the library", face.center.x, face.top + 36 * density, 72 * density)
        press(compose.onNodeWithText(word(R.string.artists)))
        repeat(3) { compose.waitForIdle(); Thread.sleep(30) }
        cover("in the list of the library", row().left + (12 + 23) * density, row().center.y, 46 * density)
    }

    /** How long the top edge of a white picture is, one pixel down, in pixels: the picture round this point, [side] tall. */
    private fun flat(x: Float, y: Float, side: Float): Float {
        val shot = picture()
        fun white(px: Int, py: Int) = Color(shot.getPixel(px, py)).let { it.red > 0.6f && it.green > 0.6f && it.blue > 0.6f }
        val top = (y - side / 2 - 4).toInt().coerceAtLeast(0).until(y.toInt()).first { white(x.toInt(), it) }
        return (x - side / 2 - 2).toInt().coerceAtLeast(0).until((x + side / 2 + 2).toInt().coerceAtMost(shot.width)).count { white(it, top + 1) }.toFloat()
    }

    // ------------------------------------------------------------------ left and come back to

    /** P1: the player makes its backdrop anew at every opening, and it was a dark one that took its colour each time. */
    @Test fun thePlayersBackdropIsThereAtOnce() {
        val yellow = cover(Color(0xFFF2C81E))
        var open by mutableStateOf(false)
        compose.mainClock.autoAdvance = false
        compose.setContent { SquareTheme(darkTheme = true, amoled = false, systemBars = false) { Box(Modifier.fillMaxSize()) { if (open) AppBackdrop(yellow, alive = false, words = false) } } }
        step(100)
        repeat(2) { time ->
            open = true
            step(16); step(16); step(16)
            val first = middle()
            step(1_500)
            val last = middle()
            assertTrue("it is there: $last", last.red > 0.2f)
            assertTrue("opening ${time + 1}: $first, and then $last", abs(first.red - last.red) < 0.02f && abs(first.green - last.green) < 0.02f)
            open = false
            step(200)
        }
    }

    /** G1-44: on a page the first cover of the session does grow, out of the app's own light. */
    @Test fun thePagesBackdropGrows() {
        val yellow = cover(Color(0xFFF2C81E))
        var song by mutableStateOf<String?>(null)
        compose.mainClock.autoAdvance = false
        compose.setContent { SquareTheme(darkTheme = true, amoled = false, systemBars = false) { Box(Modifier.fillMaxSize()) { AppBackdrop(song, alive = false) } } }
        step(300)
        val before = middle()
        song = yellow
        step(16); step(16); step(16)
        val first = middle()
        step(2_000)
        val last = middle()
        assertTrue("$before, $first, $last", last.red - before.red > 0.08f)
        assertTrue("in one frame: $before, $first, $last", first.red - before.red < (last.red - before.red) * 0.4f)
    }

    /** P1: yellow, then a song with no cover, then blue: the yellow one was there again under the blue. */
    @Test fun aSongWithNoCoverIsNotFollowedByTheOneBeforeIt() {
        val yellow = cover(Color(0xFFF2C81E))
        val blue = cover(Color(0xFF1E46F2))
        var song by mutableStateOf<String?>(yellow)
        var player by mutableStateOf(true)
        compose.mainClock.autoAdvance = false
        compose.setContent { SquareTheme(darkTheme = true, amoled = false, systemBars = false) { Box(Modifier.fillMaxSize()) { AppBackdrop(song, alive = false, words = !player) } } }
        for (inPlayer in listOf(true, false)) {
            player = inPlayer; song = yellow
            step(2_000)
            assertTrue(middle().let { it.red > it.blue })
            song = null
            step(500)
            song = blue
            repeat(12) {
                step(50)
                val now = middle()
                assertTrue("in the player $inPlayer, after ${(it + 1) * 50} ms: $now", now.blue > now.green)
            }
        }
    }

    /** D3: another language, or the phone's own night, makes the activity again: the page is as it was left, and not violet. */
    @Test fun thePagesBackdropIsKeptWhenTheActivityIsMadeAgain() {
        val yellow = cover(Color(0xFFF2C81E))
        var there by mutableStateOf(true)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val kept = rememberSaveableStateHolder()
            SquareTheme(darkTheme = true, amoled = false, systemBars = false) {
                Box(Modifier.fillMaxSize()) { if (there) kept.SaveableStateProvider("page") { AppBackdrop(yellow, alive = false) } }
            }
        }
        // How light the cover is, which the veil over it goes by, is read on another thread: until that is in too.
        repeat(5) { step(600); Thread.sleep(60) }
        val before = middle()
        there = false; step(200)
        there = true; step(16); step(16); step(16)
        val after = middle()
        assertTrue("$before, and then $after", abs(before.red - after.red) < 0.02f && abs(before.blue - after.blue) < 0.02f)
    }

    /** D4: with the player open, a song with no cover and then one that has it: the page went dark, and the cover came at a stroke. */
    @Test fun inTheOpenPlayerACoverComesOutOfTheLightThatWasThere() {
        val yellow = cover(Color(0xFFF2C81E))
        val green = cover(Color(0xFF1EF246))
        var song by mutableStateOf<String?>(yellow)
        compose.mainClock.autoAdvance = false
        compose.setContent { SquareTheme(darkTheme = true, amoled = false, systemBars = false) { Box(Modifier.fillMaxSize()) { AppBackdrop(song, alive = false, words = false) } } }
        step(2_000)
        song = null
        step(800)
        val light = middle()
        song = green
        val seen = List(14) { step(if (it < 3) 16 else 80); middle() }
        val last = seen.last()
        assertTrue("$light, and at the end $last", last.green - light.green > 0.1f)
        for (now in seen) assertTrue("the light goes before the cover is there: $light, $seen", now.blue >= light.blue - 0.03f || now.green > light.green + 0.05f)
        assertTrue("at a stroke: $light, $seen", seen[2].green - light.green < (last.green - light.green) * 0.5f)
    }

    private fun step(ms: Long) {
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeBy(ms)
        shadowOf(android.os.Looper.getMainLooper()).idle()
    }
    private fun middle() = Color(picture().getPixel(206, 200))

    /** P2: the rows of the answer before stay while the next is on its way, and the list with them: it opened half way down. */
    @Test fun anotherAnswerIsReadFromItsTop() {
        var state by mutableStateOf(answer("da"))
        show { Search(state) }
        down(3)
        assertTrue("${inSight()}", "Canzone 0" !in inSight())
        compose.runOnIdle { state = state.copy(query = "daf", loading = true) }
        compose.waitForIdle()
        val waiting = inSight()
        compose.runOnIdle { state = answer("daf", "b") }
        compose.waitForIdle()
        assertTrue("${inSight()}, after $waiting", inSight().keys.contains("Canzone b0"))
        compose.onAllNodesWithText(word(R.string.feed_all)).onFirst().fetchSemanticsNode().boundsInRoot.let { assertTrue("the filters $it", it.height > 30f) }
    }

    /** And not the same answer, come back to from the page of an album. */
    @Test fun anAnswerIsWhereItWasLeft() = leftAndBack { Search(answer("da")) }

    /** A4: the «…» of a row opens an album now, and the way back was the top of the list. */
    @Test fun theHistoryIsWhereItWasLeft() = leftAndBack { History(heard()) }

    private fun leftAndBack(page: @Composable () -> Unit) {
        var there by mutableStateOf(true)
        show {
            val kept = rememberSaveableStateHolder()
            if (there) kept.SaveableStateProvider("page") { page() }
        }
        down(3)
        val before = inSight().ifEmpty { compose.onAllNodes(hasText("Disco", substring = true), useUnmergedTree = true).fetchSemanticsNodes().associate { it.config[SemanticsProperties.Text].first().text to it.boundsInRoot.top } }
        compose.runOnIdle { there = false }; compose.waitForIdle()
        compose.runOnIdle { there = true }; compose.waitForIdle()
        val after = inSight().ifEmpty { compose.onAllNodes(hasText("Disco", substring = true), useUnmergedTree = true).fetchSemanticsNodes().associate { it.config[SemanticsProperties.Text].first().text to it.boundsInRoot.top } }
        assertTrue("it had been scrolled: $before", "Canzone 0" !in before && before.isNotEmpty())
        assertEquals(before, after)
    }

    private fun down(times: Int) = repeat(times) {
        list().performTouchInput { swipe(Offset(200f, 600f), Offset(200f, 200f), 500) }
        compose.waitForIdle()
    }

    /** P4: closed with the phone upright, a record was closed twice over on its side, and the first touch threw the list on. */
    @Test fun aClosedRecordStaysWhereItIsWhenThePhoneIsTurned() {
        var turned by mutableStateOf(false)
        show {
            val (wide, tall) = if (turned) 780 to 360 else 412 to 800
            val window = Configuration(LocalConfiguration.current).apply { screenWidthDp = wide; screenHeightDp = tall; orientation = if (turned) 2 else 1 }
            CompositionLocalProvider(LocalConfiguration provides window) { Box(Modifier.requiredSize(wide.dp, tall.dp)) { Record(record) } }
        }
        val rows = compose.onNodeWithTag("playlist-track-list")
        repeat(6) { rows.performTouchInput { swipe(Offset(200f, 300f), Offset(200f, 20f), 600) }; compose.waitForIdle() }
        val closed = rows.bounds().top
        assertTrue("closed at $closed, over ${inSight()}", closed < 100f && "Canzone 0" !in inSight())
        for (side in listOf(true, false)) {
            compose.runOnIdle { turned = side }; compose.waitForIdle()
            assertEquals("turned $side, still closed", closed, rows.bounds().top, 1f)
            val before = inSight()
            rows.performTouchInput { down(Offset(300f, 150f)); moveBy(Offset(0f, -20f)); moveBy(Offset(0f, -10f)); moveBy(Offset(0f, -10f)) }
            compose.waitForIdle()
            val after = inSight()
            rows.performTouchInput { up() }; compose.waitForIdle()
            val both = before.keys.filter { it in after }
            assertTrue("turned $side: from $before to $after", both.isNotEmpty())
            for (song in both) assertTrue("turned $side: $song from ${before[song]} to ${after[song]}", before.getValue(song) - after.getValue(song) in 0f..41f)
        }
    }

    // ------------------------------------------------------------------ Cerca

    /** A7: with the first letter of other words «Artists» was «All» again, over rows nobody had asked for. */
    @Test fun aFilterStaysUntilTheNextAnswerIsThere() {
        var state by mutableStateOf(answer("da"))
        show { Search(state) }
        press(compose.onAllNodesWithText(word(R.string.artists)).onFirst())
        assertTrue("only artists", inSight().isEmpty())
        compose.runOnIdle { state = state.copy(query = "daf", loading = true) }; compose.waitForIdle()
        assertTrue("while waiting: ${inSight()}", inSight().isEmpty())
        compose.onNodeWithText("Artista 0").assertExists()
        compose.runOnIdle { state = answer("daf", "b") }; compose.waitForIdle()
        assertTrue("all of the new answer", "Canzone b0" in inSight())
        // And one chosen while the answer is on its way is for that answer.
        compose.runOnIdle { state = state.copy(query = "daft", loading = true) }; compose.waitForIdle()
        press(compose.onAllNodesWithText(word(R.string.artists)).onFirst())
        compose.runOnIdle { state = answer("daft", "c") }; compose.waitForIdle()
        assertTrue("${inSight()}", inSight().isEmpty())
        compose.onNodeWithText("Artista c0").assertExists()
    }

    /** With no connection a song that is not on the phone says so, as in a playlist. */
    @Test fun aSongThatCannotBeHeardSaysSoInCercaToo() {
        show { Search(answer("da"), offline = true, downloaded = { if (it.uri.endsWith(":1")) DownloadState.Done else DownloadState.None }) }
        fun said(song: String) = row(song).fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription).orEmpty()
        assertTrue(said("Canzone 0"), word(R.string.lettore_not_offline) in said("Canzone 0"))
        assertEquals("", said("Canzone 1"))
    }

    /** A8: the signs of a row are seen on the film of the song that is playing too, and the red one by night. */
    @Test fun theSignsOfARowAreSeenOnEveryCover() {
        val covers = listOf(0xFFFFFFFF, 0xFF808080, 0xFFE01020, 0xFF00696E, 0xFF5A3418, 0xFF000000).map { cover(Color(it)) }
        var song by mutableStateOf(covers[0])
        var dark by mutableStateOf(true)
        compose.setContent {
            val seed by rememberArtworkColor(song)
            val tone by rememberArtworkTone(song)
            CompositionLocalProvider(LocalPageTone provides tone) {
                Stage(1f, dark, 0, seed) {
                    AppBackdrop(song, alive = false)
                    Search(answer("da"), now = "spotify:track:0", downloaded = {
                        when (it.uri.removePrefix("spotify:track:")) { "0", "1" -> DownloadState.Done; "2" -> DownloadState.Failed("no"); else -> DownloadState.None }
                    })
                }
            }
        }
        for (side in listOf(true, false)) for ((index, url) in covers.withIndex()) {
            compose.runOnIdle { song = url; dark = side }
            repeat(5) { compose.mainClock.advanceTimeBy(500); compose.waitForIdle(); Thread.sleep(30) }
            val shot = picture()
            val signs = compose.onAllNodes(hasContentDescription(word(R.string.downloaded)) or hasContentDescription(word(R.string.wf_i09_file_failed)), useUnmergedTree = true)
                .fetchSemanticsNodes().map { it.boundsInRoot.center }
            assertEquals(3, signs.size)
            for ((which, at) in signs.withIndex()) {
                val ground = Color(shot.getPixel(at.x.toInt() - 10, at.y.toInt()))
                val best = (-6..6).maxOf { x -> (-6..6).maxOf { y -> Oklch.contrast(Color(shot.getPixel(at.x.toInt() + x, at.y.toInt() + y)), ground) } }
                assertTrue("cover $index, dark $side, sign $which: $best:1", best >= 3f)
            }
        }
    }

    // ------------------------------------------------------------------ one row, and its menu

    /** S2: a song of the history and of the statistics has the dots and the long press of every other list. */
    @Test fun theDotsAndTheLongPressAreInTheHistoryToo() = menus({ History(heard(), it) }, listOf("Canzone 1"))

    @Test fun andInTheStatistics() = menus({ Statistics(it) }, listOf("Canzone 1", "Canzone 0"))

    private fun menus(page: @Composable (SongsNow) -> Unit, rows: List<String>) {
        val asked = mutableListOf<String>()
        val songs = SongsNow(actions = { song -> listOf(FluidContextAction("Voce del menu") { asked += song.name }) })
        show { page(songs) }
        for (name in rows) {
            reach(name)
            val dots = compose.onAllNodes(hasContentDescription(word(R.string.pagine_more_for, name))).onFirst()
            for (way in listOf({ dots.performClick() }, { compose.onAllNodes(hasText(name) and androidx.compose.ui.test.hasClickAction()).onFirst().performTouchInput { longClick() } })) {
                way()
                compose.waitForIdle()
                compose.onNodeWithText("Voce del menu").performClick()
                compose.waitForIdle()
            }
            assertEquals(listOf(name, name), asked)
            asked.clear()
        }
    }

    /** A6: the song of the month is a song: it says when it is the one on now, and why it cannot be heard. */
    @Test fun theSongOfTheMonthSaysWhatARowSays() {
        var now by mutableStateOf<String?>(null)
        var offline by mutableStateOf(false)
        var played = 0
        show { Statistics(SongsNow(nowPlayingUri = { now }, playing = { true }, offline = { offline }, actions = { menu }), onPlay = { played++ }) }
        val card = compose.onNodeWithTag("listening-stats-song")
        fun said() = card.fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription).orEmpty()
        assertEquals("", said())
        card.performTouchInput { click(Offset(80f, 80f)) }; compose.waitForIdle()
        assertEquals(1, played)
        compose.runOnIdle { now = "spotify:track:0" }; compose.waitForIdle()
        assertEquals(word(R.string.now_playing), said())
        compose.onAllNodes(hasTestTag("playing-wave"), useUnmergedTree = true).fetchSemanticsNodes().let { assertEquals("on the card and on its row", 2, it.size) }
        compose.runOnIdle { now = null; offline = true }; compose.waitForIdle()
        assertTrue(said(), word(R.string.lettore_not_offline) in said())
        card.performTouchInput { click(Offset(80f, 80f)) }; compose.waitForIdle()
        assertEquals("not without a connection", 1, played)
    }

    /** A9: «23 dic 2026, 04:26 · Spotify» lost its end on a narrow phone with larger letters. */
    @Config(qualifiers = "it-rIT-w360dp-h780dp-mdpi")
    @Test fun whenASongWasHeardIsReadWhole() {
        show(font = 1.5f) { History(heard()) }
        val whens = compose.onAllNodes(hasText("Spotify", substring = true), useUnmergedTree = true).fetchSemanticsNodes().drop(1)
        assertTrue(whens.isNotEmpty())
        for (node in whens) {
            val out = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(out)
            val said = out.first()
            assertTrue("«${said.layoutInput.text}» in ${said.lineCount} lines of ${said.layoutInput.maxLines}, ${said.size}, wide ${said.didOverflowWidth}, tall ${said.didOverflowHeight}",
                !said.didOverflowHeight && (0 until said.lineCount).none(said::isLineEllipsized))
        }
    }

    // ------------------------------------------------------------------ the filters, the errors, the panel

    /** The row of filters goes to the chip that was chosen, by itself: it is cut off by the edge when it is pressed. */
    @Test fun theFilterThatWasChosenComesOutWhole() {
        app.libraryView.grid = true
        show { Library(lists()) }
        fun chip() = compose.onNodeWithText(word(R.string.downloads)).fetchSemanticsNode()
        assertTrue("cut off to begin with: ${chip().boundsInRoot}", chip().boundsInRoot.width < chip().size.width - 4f)
        press(compose.onNodeWithText(word(R.string.downloads)))
        compose.mainClock.advanceTimeBy(1_500); compose.waitForIdle()
        assertEquals("cut off: ${chip().boundsInRoot}", chip().size.width.toFloat(), chip().boundsInRoot.width, 0.5f)
    }

    /** A1: Home and the library that could not be read say it as every other page, with a symbol, and the way out under it. */
    @Test fun aPageThatCouldNotBeReadIsTheSameEverywhere() {
        val failed = MainViewModel.UiState.Failed("Non riesco a leggere la libreria.")
        var page by mutableStateOf(0)
        show {
            when (page) {
                0 -> Home(emptyList(), failed)
                1 -> LibraryScreen(failed, PaddingValues(0.dp), rememberGlassBackdrop(), onLogIn = {}, onRetry = {}, onOpenPlaylist = {}, playlistOrder = emptyList())
                2 -> Record(MainViewModel.PlaylistState(uri = "spotify:playlist:a", name = "Una playlist", error = failed.message), onRetry = {})
            }
        }
        val seen = (0..2).map { which ->
            compose.runOnIdle { page = which }; compose.waitForIdle()
            val title = laidOut(failed.message).layoutInput.style
            val retry = compose.onNodeWithText(word(R.string.retry)).bounds()
            listOf(title.fontSize.value, title.fontWeight?.weight, retry.height)
        }
        assertEquals("$seen", 1, seen.distinct().size)
        compose.runOnIdle { page = 0 }; compose.waitForIdle()
        compose.onNodeWithText(word(R.string.settings)).assertExists()
    }

    /** An artist has as many listeners in the player as on the page, and they are written alike: it was «1,2M» there. */
    @Test fun listenersAreCountedInThePlayerAsOnTheArtistsPage() {
        var page by mutableStateOf(0)
        show {
            if (page == 0) dev.lelonio.square.ui.player.ArtistInfoView(dev.lelonio.square.data.ArtistInfo(uri = "spotify:artist:a", name = "Banda", monthlyListeners = 1_240_000), loading = false)
            else Record(record.copy(kind = MainViewModel.DetailKind.ARTIST, tracks = songs.take(3), monthlyListeners = 1_240_000))
        }
        fun said() = compose.onAllNodes(hasText("ascoltatori", substring = true), useUnmergedTree = true).onFirst().fetchSemanticsNode()
            .config[SemanticsProperties.Text].first().text
        val player = said()
        compose.runOnIdle { page = 1 }; compose.waitForIdle()
        assertEquals(said(), player)
        assertTrue(player, "1,2 Mln" in player.replace('\u00a0', ' '))
    }

    /** B-11: with nobody signed in the history says so, and the way there is under it. */
    @Test fun theHistoryOfNobodySendsToTheSettings() {
        var sent = 0
        show { ListeningHistoryPage(ListeningHistoryState(ListeningHistoryRequest(HistorySession(null), "", 0, 0), ListeningHistoryPhase.NO_ACCOUNT), {}, {}, {}, {}, onSettings = { sent++ }) }
        compose.onNodeWithText(word(R.string.settings)).performClick(); compose.waitForIdle()
        assertEquals(1, sent)
    }

    /** S4: of the buttons on an artist's cover Play alone is solid. «Follow» is glass, as the others are. */
    @Test fun followIsNotAsLoudAsPlay() {
        val red = cover(Color(0xFFE01020))
        show { Record(record.copy(kind = MainViewModel.DetailKind.ARTIST, artworkUrl = red, following = false)) }
        repeat(5) { compose.waitForIdle(); Thread.sleep(40) }
        val shot = picture()
        fun side(at: Rect) = Color(shot.getPixel(at.left.toInt() + 14, at.center.y.toInt()))
        val follow = side(compose.onAllNodes(hasText(word(R.string.follow))).onFirst().bounds())
        val shuffle = side(compose.onAllNodes(hasContentDescription(word(R.string.shuffle))).onFirst().bounds())
        val play = side(compose.onAllNodes(hasText(word(R.string.play)) or hasContentDescription(word(R.string.play))).onFirst().bounds())
        fun apart(a: Color, b: Color) = abs(a.red - b.red) + abs(a.green - b.green) + abs(a.blue - b.blue)
        assertTrue("follow $follow, shuffle $shuffle, play $play", apart(follow, play) > apart(play, shuffle) / 4)
    }

    /** G1-10: over the songs, and not over the middle of a window the panel has a part of. */
    @Config(qualifiers = "it-rIT-sw800dp-w1280dp-h800dp-land-mdpi")
    @Test fun aRecordsNameStandsOverItsSongsBesideThePanel() {
        show(panel = 360) { Record(record) }
        assertEquals((1280f - 360f) / 2, text("Una playlist").bounds().center.x, 2f)
    }

    // ------------------------------------------------------------------ sheets

    /** A5: while an album was being copied «New playlist» made one with nothing in it. */
    @Test fun aNewPlaylistIsNotAskedForWhileAnAlbumIsBeingCopied() {
        val lists = lists().map { it.copy(editable = true) }
        var copy by mutableStateOf<BatchAdd?>(BatchAdd(lists[0], List(300) { "spotify:track:$it" }, added = 100))
        var asked = 0
        show {
            PlaylistPicker(MainViewModel.AddToPlaylistState(open = true, trackTitle = "Album", playlists = lists, batch = listOf("spotify:track:x")),
                onSelect = {}, batch = copy, onCreate = { asked++ })
        }
        val row = compose.onNodeWithTag("picker-new-playlist")
        row.assertIsNotEnabled()
        row.performTouchInput { click() }; compose.waitForIdle()
        assertEquals(0, asked)
        compose.runOnIdle { copy = copy!!.copy(added = 300, running = false) }; compose.waitForIdle()
        row.performClick(); compose.waitForIdle()
        assertEquals(1, asked)
    }

    /** Nobody can tell how far it got: it says so and asks, and does not start over on its own. */
    @Test fun aCopyThatCannotBeToldAsksBeforeStartingOver() {
        val lists = lists().map { it.copy(editable = true) }
        val songs = listOf("spotify:track:x", "spotify:track:y")
        val lost = BatchAdd(lists[0], songs, running = false, error = "Non si sa", inDoubt = true)
        var again = 0
        show {
            PlaylistPicker(MainViewModel.AddToPlaylistState(open = true, trackTitle = "Album", playlists = lists, batch = songs),
                onSelect = {}, batch = lost, onRestartBatch = { again++ })
        }
        compose.onNodeWithText(app.getString(R.string.batch_continue)).assertDoesNotExist()
        compose.onNodeWithText(app.getString(R.string.batch_restart_all, lists[0].name)).assertExists()
        assertEquals(0, again)
        compose.onNodeWithText(app.getString(R.string.batch_restart)).performClick(); compose.waitForIdle()
        assertEquals(1, again)
    }

    /** A5: asked for one song, with the sheet open for another by the time the playlist was there, it took the other. */
    @Test fun aNewPlaylistTakesTheSongItWasAskedFor() {
        val made = CatalogPlaylist("spotify:playlist:nuova", "Nuova", editable = true)
        val model = MainViewModel(app)
        @Suppress("UNCHECKED_CAST")
        (MainViewModel::class.java.getDeclaredField("_state").apply { isAccessible = true }.get(model) as MutableStateFlow<MainViewModel.UiState>)
            .value = MainViewModel.UiState.Ready("Prova", lists().map { it.copy(editable = true) } + made)
        model.openAddToPlaylist("spotify:track:a", "La prima")
        val then = model.newPlaylistRequest().then!!
        model.openAddToPlaylist("spotify:track:b", "La seconda")
        // Nobody is in here, and the sheet says so as it opens: any other word would be of an attempt on this song.
        val opened = model.addToPlaylist.value
        then(made)
        val left = model.addToPlaylist.value
        assertEquals("spotify:track:b", left.trackUri)
        assertTrue("the second one was not asked for: $left", left.open && left.busy == null && left.error == opened.error && left.done == null)
    }

    /** G1-42: two playlists of the same name, and the tick on the one that was pressed. */
    @Test fun theTickIsOnThePlaylistThatWasPressed() {
        val twins = List(2) { CatalogPlaylist("spotify:playlist:$it", "Uguale", editable = true) }
        var state by mutableStateOf(MainViewModel.AddToPlaylistState(open = true, trackUri = "spotify:track:a", trackTitle = "Canzone", playlists = twins))
        show { PlaylistPicker(state, onSelect = { state = state.copy(done = it.name) }) }
        fun ends(): List<Boolean> {
            val shot = picture()
            return compose.onAllNodesWithText("Uguale").fetchSemanticsNodes().map { it.boundsInRoot }.map { at ->
                val ground = Color(shot.getPixel(at.right.toInt() - 60, at.center.y.toInt()))
                (at.right.toInt() - 40 until at.right.toInt() - 8).any { x -> (-8..8).any { y -> Oklch.contrast(Color(shot.getPixel(x, at.center.y.toInt() + y)), ground) > 2f } }
            }
        }
        assertEquals(listOf(false, false), ends())
        compose.onAllNodesWithText("Uguale").onLast().performClick(); compose.waitForIdle()
        assertEquals(listOf(false, true), ends())
    }

    /** A3: in half of a split screen the longer answer went one letter to a line, and the song had no name. */
    @Config(qualifiers = "it-rIT-w411dp-h430dp-mdpi")
    @Test fun aSharedSongIsReadInHalfAScreen() {
        show(font = 2f) { SharedTrackCard(true, songs[0], {}, {}, {}) }
        assertTrue("the name of the song: ${text("Canzone 0").bounds()}", text("Canzone 0").bounds().height > 30f)
        for (answer in listOf(R.string.play, R.string.add_to_playlist)) {
            assertTrue("«${word(answer)}» in ${laidOut(word(answer)).lineCount} lines", laidOut(word(answer)).lineCount <= 2)
        }
    }

    private var picture: Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)

    @OptIn(ExperimentalRoborazziApi::class)
    private fun picture(): Bitmap {
        val keys = listOf("roborazzi.test.record" to "true", "robolectric.pixelCopyRenderMode" to "hardware")
        val was = keys.map { (key, _) -> System.getProperty(key) }
        keys.forEach { (key, value) -> System.setProperty(key, value) }
        try {
            val file = File("build/pagine-insieme.png").apply { parentFile?.mkdirs() }
            // What a page records of itself for its glass is one picture behind: the first is thrown away.
            repeat(2) { captureScreenRoboImage(file.path, RoborazziOptions(taskType = RoborazziTaskType.Record)) }
            return BitmapFactory.decodeFile(file.path).also { picture = it }
        } finally {
            keys.zip(was).forEach { (key, old) -> old?.let { System.setProperty(key.first, it) } ?: System.clearProperty(key.first) }
        }
    }

    private fun cover(colour: Color): String {
        val file = File(app.cacheDir, "insieme-${colour.value}.png")
        Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888).apply {
            eraseColor(android.graphics.Color.argb(255, (colour.red * 255).toInt(), (colour.green * 255).toInt(), (colour.blue * 255).toInt()))
        }.compress(Bitmap.CompressFormat.PNG, 100, file.outputStream())
        return file.toURI().toString()
    }
}
