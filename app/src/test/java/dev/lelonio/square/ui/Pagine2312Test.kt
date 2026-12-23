// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.lelonio.square.R
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.FriendListen
import dev.lelonio.square.data.HomeShelf
import dev.lelonio.square.data.LocalLibrary
import dev.lelonio.square.data.SearchItem
import dev.lelonio.square.data.SearchResults
import dev.lelonio.square.ui.components.Artwork
import dev.lelonio.square.ui.components.FriendsPanel
import dev.lelonio.square.ui.components.SharedTrackCard
import dev.lelonio.square.ui.home.HomeScreen
import dev.lelonio.square.ui.library.LibraryScreen
import dev.lelonio.square.ui.library.PlaylistScreen
import dev.lelonio.square.ui.player.AddToPlaylistSheet
import dev.lelonio.square.ui.player.PlaylistPicker
import dev.lelonio.square.ui.requests.I07FeedSection
import dev.lelonio.square.ui.requests.I07FeedStatus
import dev.lelonio.square.ui.search.SearchScreen
import dev.lelonio.square.ui.theme.LocalPageEndInset
import dev.lelonio.square.ui.theme.SquareTheme
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import dev.lelonio.square.data.OwnerState
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.foundation.background
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.lelonio.square.ui.theme.pageFloor
import androidx.compose.material3.MaterialTheme
import dev.lelonio.square.ui.components.PlayingFilm
import dev.lelonio.square.ui.theme.LocalPageTone
import dev.lelonio.square.ui.theme.PictureTone
import dev.lelonio.square.ui.theme.artworkPageReference
import androidx.compose.ui.state.ToggleableState

/**
 * One hand on every page: the same margins, the same row of a song, the same tiles, and nothing that jumps, is cut
 * off or cannot be read (the reviews G1 and G1G2-bis of 21/12). Through the real pages, and only by what is on them.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
// The real application: a page's cover asks it for the picture.
@Config(sdk = [36], application = SquareApplication::class, qualifiers = "it-rIT-w412dp-h915dp-mdpi",
    shadows = [SquareAppPlayerTest.NoStartup::class])
class Pagine2312Test {
    @get:Rule val compose = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<SquareApplication>()
    private val context: Context get() = app

    private val songs = List(5) { CatalogTrack("spotify:track:$it", "Canzone $it", "Banda $it", durationMs = 200_000L + it) }
    private val menu = listOf(FluidContextAction("Riproduci adesso") {})

    @Before fun covers() {
        coil.Coil.setImageLoader(coil.ImageLoader.Builder(context).dispatcher(kotlinx.coroutines.Dispatchers.Unconfined)
            .fetcherDispatcher(kotlinx.coroutines.Dispatchers.Unconfined)
            .decoderDispatcher(kotlinx.coroutines.Dispatchers.Unconfined).build())
    }

    private fun show(font: Float = 1f, dark: Boolean = true, amoled: Boolean = false, panel: Int = 0, content: @Composable () -> Unit) = compose.setContent {
        val ground = rememberGlassBackdrop()
        val modal = rememberFluidGlassModalHostState()
        val density = LocalDensity.current
        SquareTheme(darkTheme = dark, amoled = amoled, systemBars = false) {
            CompositionLocalProvider(LocalGlassBackdrop provides ground, LocalFluidGlassModalHostState provides modal,
                LocalFluidMotionPolicy provides FluidMotionPolicy(0f), LocalPageEndInset provides panel.dp,
                LocalDensity provides Density(density.density, font)) {
                Box(Modifier.fillMaxSize()) { content(); FluidGlassModalHost(modal, ground) }
            }
        }
    }

    private fun word(id: Int, vararg args: Any) = context.getString(id, *args)
    private fun SemanticsNodeInteraction.bounds(): Rect = fetchSemanticsNode().boundsInRoot
    private fun reach(text: String) = compose.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText(text))
    private fun text(value: String) = compose.onNodeWithText(value, useUnmergedTree = true)
    /** The name of a section, which a filter over it may have too; written in capitals by the engine's own. */
    private fun section(value: String) = compose.onAllNodesWithText(value, ignoreCase = true, useUnmergedTree = true).onLast()
    private fun laidOut(value: String): TextLayoutResult {
        val out = mutableListOf<TextLayoutResult>()
        compose.onAllNodesWithText(value, useUnmergedTree = true).onLast().fetchSemanticsNode()
            .config.getOrNull(SemanticsActions.GetTextLayoutResult)!!.action!!.invoke(out)
        return out.first()
    }

    // ------------------------------------------------------------------ the pages

    @Composable private fun Home(feed: MainViewModel.FeedState = MainViewModel.FeedState(), playlists: List<CatalogPlaylist> = emptyList(),
        shelves: List<HomeShelf> = emptyList(), recent: List<CatalogTrack> = emptyList()) = HomeScreen(
        state = MainViewModel.UiState.Ready("Prova", playlists), contentPadding = PaddingValues(0.dp), ground = rememberGlassBackdrop(),
        onLogIn = {}, onRetry = {}, onOpenPlaylist = {}, playlistOrder = emptyList(), recent = recent,
        onPlayRecent = { _, _ -> }, onPlayFeed = { _, _, _ -> }, onOpenItem = {}, onOpenSettings = {}, feed = feed, shelves = shelves)

    @Composable private fun Library(playlists: List<CatalogPlaylist> = emptyList(), albums: List<CatalogPlaylist> = emptyList(),
        artists: List<SearchItem> = emptyList()) = LibraryScreen(
        MainViewModel.UiState.Ready("Prova", playlists), PaddingValues(bottom = 80.dp), rememberGlassBackdrop(),
        onLogIn = {}, onRetry = {}, onOpenPlaylist = {}, playlistOrder = emptyList(), albums = albums, artists = artists)

    @Composable private fun Record(state: MainViewModel.PlaylistState, now: String? = null) = PlaylistScreen(
        state = state, contentPadding = PaddingValues(0.dp), nowPlayingUri = now, onBack = {}, onPlay = { _, _, _ -> },
        onEnqueue = {}, shuffleOn = false, onToggleShuffle = {}, onAddToPlaylist = {}, trackActions = { menu })

    @Composable private fun Search(state: MainViewModel.SearchState, now: String? = null) = SearchScreen(
        state = state, webApi = MainViewModel.WebApiState(), contentPadding = PaddingValues(0.dp), nowPlayingUri = now,
        onClientIdChange = {}, onConnectWebApi = {}, onPlayTrack = { _, _ -> }, history = emptyList(), onClearHistory = {},
        onEnqueue = {}, trackActions = { menu }, onOpenContext = {})

    private val found = MainViewModel.SearchState(query = "canzone", results = SearchResults(tracks = songs,
        artists = listOf(SearchItem("spotify:artist:a", "Una cantante", "Artista", null))))
    private val list = MainViewModel.PlaylistState(uri = "spotify:playlist:a", name = "Una playlist", tracks = songs)

    // ------------------------------------------------------------------ one margin, one title, one row

    /** G1-16, G1-17, G1-18: a title and what it names start at the same place, on every page. */
    @Test fun aSectionAndItsRowsStartAtTheMarginOfThePage() {
        show { Search(found) }
        assertEquals("section of Cerca", Margin, section(word(R.string.tracks)).bounds().left, 0.6f)
        assertEquals("a name in Cerca", Margin + CoverAndGap, text("Canzone 0").bounds().left, 0.6f)
        assertEquals("an artist in Cerca", Margin + CoverAndGap, text("Una cantante").bounds().left, 0.6f)
    }

    @Test fun andSoTheyDoInAPlaylist() {
        show { Record(list) }
        reach("Canzone 0")
        assertEquals("section of a playlist", Margin, section(word(R.string.tracks)).bounds().left, 0.6f)
        assertEquals("a name in a playlist", Margin + CoverAndGap, text("Canzone 0").bounds().left, 0.6f)
    }

    @Test fun andInTheLibrary() {
        app.libraryView.grid = true
        show { Library(List(4) { CatalogPlaylist("spotify:playlist:$it", "Lista $it") }) }
        assertEquals("search", Margin, compose.onNodeWithTag("wf_i09_library_search").bounds().left, 0.6f)
        assertEquals("first filter", Margin, compose.onNodeWithText(word(R.string.library_all)).bounds().left, 0.6f)
    }

    @Test fun andInHome() {
        show { Home(shelves = listOf(HomeShelf("Mattina lenta", List(4) { CatalogPlaylist("spotify:playlist:$it", "Lista $it") }))) }
        reach("Mattina lenta")
        assertEquals("heading", Margin, text("Mattina lenta").bounds().left, 0.6f)
        assertEquals("tile", Margin, compose.onNodeWithText("Lista 0").bounds().left, 0.6f)
    }

    /** S1: 28 in Home, 17 on the other pages, and never in capitals. */
    @Test fun aSectionIsNamedInOneSizeOutsideHome() {
        show { Search(found) }
        val out = mutableListOf<TextLayoutResult>()
        section(word(R.string.tracks)).fetchSemanticsNode().config.getOrNull(SemanticsActions.GetTextLayoutResult)!!.action!!.invoke(out)
        assertEquals(word(R.string.tracks), out.first().layoutInput.text.text)
        assertEquals(17f, out.first().layoutInput.style.fontSize.value, 0f)
    }

    /** S2: the dots are on every song of a playlist too, and raise the menu of the long press. */
    @Test fun everySongOfAPlaylistHasItsDots() {
        show { Record(list) }
        reach("Canzone 1")
        val dots = compose.onAllNodes(hasContentDescription(word(R.string.more)))
        val row = text("Canzone 1").bounds()
        val index = dots.fetchSemanticsNodes().indexOfFirst { it.boundsInRoot.center.y in row.top - 20f..row.bottom + 40f }
        assertTrue("no «…» beside the song", index >= 0)
        assertTrue("48 dp to touch", dots[index].fetchSemanticsNode().size.height >= 48)
        dots[index].performClick()
        compose.onNodeWithText("Riproduci adesso").assertExists()
    }

    /** S3: the song that is playing says so in Cerca as it does in a playlist. */
    @Test fun theSongThatIsPlayingSaysSoInCercaToo() {
        show { Search(found, now = "spotify:track:1") }
        val row = compose.onNodeWithText("Canzone 1").fetchSemanticsNode()
        assertEquals(word(R.string.now_playing), row.config.getOrNull(SemanticsProperties.StateDescription))
        assertEquals("the title is bold", 700, laidOut("Canzone 1").layoutInput.style.fontWeight!!.weight)
    }

    /** On the film of the song that is playing the artist was at 4.4:1 by day, and less by night. */
    @Test fun itsQuietLineIsReadOnItsFilmToo() {
        val night = mutableStateOf(false)
        var film = Color.Unspecified
        compose.setContent {
            // The page as its cover makes it, at the worst: a black one on paper, a white one by night.
            val cover = if (night.value) Color.White else Color.Black
            CompositionLocalProvider(LocalPageTone provides PictureTone(cover, cover)) {
                SquareTheme(seed = Color.Gray, darkTheme = night.value, amoled = false, systemBars = false) {
                    film = MaterialTheme.colorScheme.onSurface.copy(alpha = PlayingFilm).compositeOver(artworkPageReference())
                    CompositionLocalProvider(LocalGlassBackdrop provides rememberGlassBackdrop(),
                        LocalFluidGlassModalHostState provides rememberFluidGlassModalHostState()) { Search(found, now = songs[0].uri) }
                }
            }
        }
        for (dark in listOf(false, true)) {
            compose.runOnIdle { night.value = dark }
            compose.waitForIdle()
            val out = mutableListOf<TextLayoutResult>()
            compose.onAllNodes(hasText("Banda 0", substring = true), useUnmergedTree = true).onFirst().fetchSemanticsNode()
                .config.getOrNull(SemanticsActions.GetTextLayoutResult)!!.action!!.invoke(out)
            val contrast = Oklch.contrast(out.first().layoutInput.style.color.compositeOver(film), film)
            assertTrue("$contrast:1, by night=$dark", contrast >= 4.5f)
        }
    }

    // ------------------------------------------------------------------ Home

    /** S5: a song and a playlist are tiles of one size. */
    @Test fun theTilesOfHomeAreAllOfOneSize() {
        show { Home(MainViewModel.FeedState(topTracks = songs, jumpBackIn = listOf(SearchItem("spotify:album:a", "Un disco", "Banda", null)))) }
        reach("Canzone 0")
        val song = compose.onNodeWithText("Canzone 0").bounds().width
        reach("Un disco")
        assertEquals(compose.onNodeWithText("Un disco").bounds().width, song, 0f)
        assertEquals(152f, song, 0f)
    }

    /** G1-27: what comes takes the place that was kept for it, and the page does not move under the finger. */
    @Config(qualifiers = "it-rIT-w412dp-h3000dp-mdpi")
    @Test fun aPlaceholderIsAsTallAsWhatItStandsFor() {
        val feed = mutableStateOf(MainViewModel.FeedState(sections = I07FeedSection.entries.associateWith { I07FeedStatus.LOADING }))
        show { Home(feed.value, recent = songs) }
        // The last heading there is, under a placeholder of each kind.
        fun last() = text(word(R.string.play_again)).bounds().top
        val before = last()
        val item = { kind: String -> List(3) { SearchItem("spotify:$kind:$it", "$kind $it", "Banda", null) } }
        compose.runOnIdle {
            feed.value = MainViewModel.FeedState(topTracks = songs, jumpBackIn = item("playlist"),
                newReleases = item("album").take(1), topArtists = item("artist"))
        }
        compose.waitForIdle()
        assertEquals("the page moved", before, last(), 8f)
    }

    /** G1-43: a name with nothing under it, and songs heard again among the new releases. */
    @Test fun homeNamesOnlyWhatItHas() {
        show { Home(recent = songs) }
        compose.onNodeWithText(word(R.string.your_playlists)).assertDoesNotExist()
        compose.onNodeWithText(word(R.string.feed_releases)).performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText(word(R.string.play_again)).assertDoesNotExist()
    }

    /** B-08: a long heading ends before the now-playing panel, as the shelf under it does. */
    @Config(qualifiers = "it-rIT-w1000dp-h700dp-mdpi")
    @Test fun aLongHeadingStaysOutFromUnderThePanel() {
        val long = "Ancora dai tuoi ascolti di questa settimana, e un titolo di sezione molto lungo che continua"
        show(panel = 360) { Home(shelves = listOf(HomeShelf(long, listOf(CatalogPlaylist("spotify:playlist:a", "Lista"))))) }
        reach(long)
        assertTrue("under the panel: ${text(long).bounds()}", text(long).bounds().right <= 1000f - 360f)
    }

    // ------------------------------------------------------------------ the library

    /** G1-24: «0 album» over a blank page. */
    @Test fun aFilterWithNothingUnderItSaysWhy() {
        show { Library(listOf(CatalogPlaylist("spotify:playlist:a", "Lista"))) }
        compose.onNodeWithText(word(R.string.albums)).performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText(word(R.string.pagine_empty_albums)).assertExists()
        compose.onNodeWithText(word(R.string.downloads)).performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText(word(R.string.pagine_empty_downloads)).assertExists()
    }

    private val artists = List(6) { SearchItem("spotify:artist:$it", "Artista $it", "Artista", null) }

    /** G1-30: the shelf of the artists ended at the margin, in the middle of a face, where those of Home go on. */
    @Test fun theArtistsOfTheLibraryRunToTheEdge() {
        show { Library(listOf(CatalogPlaylist("spotify:playlist:a", "Lista")), artists = artists) }
        assertEquals(412f, compose.onNodeWithText("Artista 4").bounds().right, 0.5f)
    }

    /** G1-26: a face is round in every list, and under this filter it was the square of an album. */
    @Test fun anArtistIsRoundUnderItsOwnFilterToo() {
        app.libraryView.grid = true
        show { Library(listOf(CatalogPlaylist("spotify:playlist:a", "Lista")), artists = artists) }
        compose.onNodeWithText(word(R.string.artists)).performScrollTo().performClick()
        compose.waitForIdle()
        val tile = compose.onNodeWithText("Artista 0").bounds()
        val shot = picture()
        fun at(share: Float) = Color(shot.getPixel((tile.left + tile.width * share).toInt(), (tile.top + tile.width * share).toInt()))
        val page = Color(shot.getPixel(6, tile.top.toInt()))
        // A tenth of the way in from its corner: inside a square with round corners, outside a circle.
        assertTrue("the corner of a square: ${at(0.1f)} on $page", Oklch.contrast(at(0.1f), page) < 1.25f)
        assertTrue("and there is a picture", Oklch.contrast(at(0.3f), page) > 1.4f)
    }

    /** The row of filters went back to its start at every choice, with the chip just pressed cut off at its end. */
    @Test fun theFilterThatWasChosenIsSeenWhole() {
        show { Library(listOf(CatalogPlaylist("spotify:playlist:a", "Lista"))) }
        compose.onNodeWithText(word(R.string.downloads)).performScrollTo().performClick()
        compose.waitForIdle()
        val chip = compose.onNodeWithText(word(R.string.downloads)).fetchSemanticsNode()
        assertEquals("cut off: ${chip.boundsInRoot}", chip.size.width.toFloat(), chip.boundsInRoot.width, 0.5f)
    }

    /** B-05: the order the library is in, whole, with letters of twice the size. */
    @Test fun theOrderIsReadWholeWithLargeLetters() {
        app.libraryView.order = "recent"
        show(font = 2f) { Library(List(30) { CatalogPlaylist("spotify:playlist:$it", "Lista $it") }) }
        assertTrue("«${word(R.string.recently_opened)}» is cut off", !laidOut(word(R.string.recently_opened)).hasVisualOverflow &&
            !laidOut(word(R.string.recently_opened)).isLineEllipsized(0))
    }

    /** M5: in «Tutto», what each row is. */
    @Test fun aRowOfTheLibrarySaysWhatItIs() {
        app.libraryView.grid = false
        show { Library(listOf(CatalogPlaylist("spotify:playlist:a", "Lista")), albums = listOf(CatalogPlaylist("spotify:album:a", "Disco"))) }
        reach("Disco")
        compose.onNode(hasText("Disco") and hasText(word(R.string.album))).assertExists()
        compose.onNode(hasText("Lista") and hasText(word(R.string.playlist))).assertExists()
    }

    // ------------------------------------------------------------------ a record's page

    private fun play() = compose.onAllNodes(hasText(word(R.string.play)) or hasContentDescription(word(R.string.play))).onFirst()

    /** B-03: with no song there is nothing to play, and the button says so. */
    @Test fun playIsOffUntilThereIsASong() {
        val page = mutableStateOf(list.copy(tracks = emptyList()))
        show { Record(page.value) }
        play().assertIsNotEnabled()
        compose.runOnIdle { page.value = list }
        compose.waitForIdle()
        play().assertIsEnabled()
    }

    /** G1-04: a button that is on was fainter than one that is off, and TalkBack said the same of both. */
    @Test fun theShuffleThatIsOnIsSeenByNight() = lit(dark = true)
    @Test fun andByDay() = lit(dark = false)

    private fun lit(dark: Boolean) {
        val on = mutableStateOf(false)
        show(dark = dark) {
            PlaylistScreen(state = list, contentPadding = PaddingValues(0.dp), nowPlayingUri = null, onBack = {}, onPlay = { _, _, _ -> },
                onEnqueue = {}, shuffleOn = on.value, onToggleShuffle = {}, onAddToPlaylist = {}, trackActions = { menu },
                canDownload = true, downloadState = if (on.value) OwnerState.Complete else OwnerState.None)
        }
        /** Of a button: the glass beside its sign, and how well the sign is read on it. */
        fun look(vararg names: Int): Pair<Color, Float> {
            val button = compose.onAllNodes(names.map { hasContentDescription(word(it)) }.reduce { a, b -> a or b }).onFirst().bounds()
            val shot = picture()
            val y = button.center.y.toInt()
            // Between the rim and the sign, on its left.
            val glass = Color(shot.getPixel((button.center.x - 17f).toInt(), y))
            return glass to (-11..11).flatMap { dx -> (-11..11).map { dy -> Color(shot.getPixel(button.center.x.toInt() + dx, y + dy)) } }
                .maxOf { Oklch.contrast(it, glass) }
        }
        val off = look(R.string.shuffle)
        val notKept = look(R.string.download, R.string.remove_download)
        fun said() = compose.onNode(hasContentDescription(word(R.string.shuffle))).fetchSemanticsNode().config.getOrNull(SemanticsProperties.ToggleableState)
        val saidOff = said()
        compose.runOnIdle { on.value = true }
        compose.waitForIdle()
        val now = look(R.string.shuffle)
        val kept = look(R.string.download, R.string.remove_download)
        assertTrue("shuffle: ${now.second}:1 when on, ${off.second}:1 when off", now.second >= 4.5f)
        assertTrue("downloaded: ${kept.second}:1, ${notKept.second}:1 before", kept.second >= 4.5f)
        val apart = Oklch.contrast(now.first, off.first)
        assertTrue("the glass that is on is the one that is off: $apart:1", apart >= 1.2f)
        assertEquals("what TalkBack says", listOf(ToggleableState.Off, ToggleableState.On), listOf(saidOff, said()))
    }

    /** G1-10: on a phone lying on its side Play was under the edge of the screen, with every song. */
    @Config(qualifiers = "it-rIT-w780dp-h360dp-land-mdpi")
    @Test fun playIsOnTheScreenOfAPhoneOnItsSide() {
        show { Record(list) }
        val button = play().bounds()
        // The bar and the player, still at their full height, take the last 130.
        assertTrue("$button in 360", button.bottom <= 360f - 130f && button.height > 40f)
        assertTrue("the first section too", section(word(R.string.tracks)).bounds().top < 360f)
    }

    /** On a phone on its side the songs are a strip under the player, and a finger on the rest of the page did nothing. */
    @Config(qualifiers = "it-rIT-w780dp-h360dp-land-mdpi")
    @Test fun thePageGoesUnderAFingerOnItsHeaderToo() {
        show { Record(list.copy(tracks = List(30) { songs[0].copy(uri = "spotify:track:$it", name = "Canzone $it") })) }
        val before = text("Canzone 0").bounds().top
        compose.onRoot().performTouchInput { swipe(Offset(60f, 190f), Offset(60f, 40f), 300) }
        compose.waitForIdle()
        assertTrue("the header is as it was", text("Canzone 1").bounds().top < before)
        // Closed, what is left of it is the bar's; it opens again from the songs, as it always has.
        repeat(3) { compose.onRoot().performTouchInput { swipe(Offset(60f, 100f), Offset(60f, 340f), 300) }; compose.waitForIdle() }
        assertEquals("and it opens again", before, text("Canzone 0").bounds().top, 1f)
    }

    /** G1-37: on two lines, with long words or large letters, the second was at the left under a title in the middle. */
    @Test fun whatARecordIsStandsInTheMiddleUnderItsName() {
        show { Record(list) }
        val out = mutableListOf<TextLayoutResult>()
        compose.onNode(hasText(word(R.string.playlist), substring = true) and hasText("·", substring = true), useUnmergedTree = true)
            .fetchSemanticsNode().config.getOrNull(SemanticsActions.GetTextLayoutResult)!!.action!!.invoke(out)
        assertEquals(androidx.compose.ui.text.style.TextAlign.Center, out.first().layoutInput.style.textAlign)
    }

    /** G1-40: «69.0M» is English in every language. */
    @Test fun aLongNumberIsShortenedAsTheLanguageDoes() {
        show { Record(list.copy(uri = "spotify:artist:a", kind = MainViewModel.DetailKind.ARTIST, monthlyListeners = 69_000_000)) }
        compose.onAllNodes(hasText("69", substring = true) and hasText("Mln", substring = true)).onFirst().assertExists()
    }

    /** B-01: a title of two lines, over a black sleeve on paper and a white one by night. */
    @Test fun aLongTitleIsReadOverABlackSleeveOnPaper() = titleOver(Color.Black, dark = false, font = 1f)
    @Test fun andWithLettersOfTwiceTheSize() = titleOver(Color.Black, dark = false, font = 2f)
    @Test fun andOverAWhiteOneByNight() = titleOver(Color.White, dark = true, font = 2f)

    /** G1-35: over the light a cover throws on the card, its quiet words were at 2.6:1 under a black one on paper. */
    @Test fun aSharedSongIsReadUnderABlackSleeveOnPaper() = sharedUnder(Color.Black, dark = false)
    @Test fun andUnderAWhiteOneByNight() = sharedUnder(Color.White, dark = true)

    private fun sharedUnder(sleeve: Color, dark: Boolean) {
        val file = File(context.cacheDir, "shared-${sleeve.value}.png")
        Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(sleeve.toArgbInt()) }
            .compress(Bitmap.CompressFormat.PNG, 100, file.outputStream())
        val song = CatalogTrack("spotify:track:1", "Titolo", "Artista", album = "Album", artworkUrl = file.toURI().toString())
        show(dark = dark) {
            // The page under the card, for its glass to stand on.
            Box(Modifier.fillMaxSize().glassBackdropSource(LocalGlassBackdrop.current!!).background(pageFloor))
            SharedTrackCard(true, song, {}, {}, {})
        }
        repeat(4) { compose.waitForIdle(); Thread.sleep(40) }
        val shot = picture()
        for (line in listOf(word(R.string.shared_song), "Artista", "Album")) {
            val at = text(line).bounds()
            val behind = Color(shot.getPixel((at.left - 4f).toInt(), at.center.y.toInt()))
            val ink = laidOut(line).layoutInput.style.color
            val contrast = Oklch.contrast(ink.compositeOver(behind), behind)
            assertTrue("«$line» at $contrast:1 on $behind", contrast >= 4.5f)
        }
    }

    /** Going up for a long name, the fade took away what keeps the bar's signs readable on a white cover: 2.7:1. */
    @Test fun andTheSignsOfItsBarAreSeenAsUnderAShortOne() {
        val file = File(context.cacheDir, "sleeve-white.png")
        Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.WHITE) }
            .compress(Bitmap.CompressFormat.PNG, 100, file.outputStream())
        val name = mutableStateOf("Una playlist")
        val about = mutableStateOf("")
        // Letters of twice the size and a line about it: the words that make the fade go up the most.
        show(font = 2f, amoled = true) { Record(list.copy(name = name.value, artworkUrl = file.toURI().toString(), description = about.value)) }
        /** How well the sign is read on the glass, on whichever side of it that is lighter. */
        fun sign(): Float {
            repeat(4) { compose.waitForIdle(); Thread.sleep(40) }
            val at = compose.onNode(hasContentDescription(word(R.string.action_share))).bounds().center
            val shot = picture()
            val ink = dev.lelonio.square.ui.theme.inkOn(Color.Black)
            return listOf(-15, 15).minOf { Oklch.contrast(ink, Color(shot.getPixel(at.x.toInt() + it, at.y.toInt()))) }
        }
        val short = sign()
        compose.runOnIdle {
            name.value = "Viaggi immaginari e altre storie lunghissime da ascoltare in treno di notte"
            about.value = "Le canzoni con cui cominciare la giornata senza fretta, scelte una per una."
        }
        val long = sign()
        assertTrue("$long:1 under a long name, $short:1 under a short one", long >= short - 0.05f)
    }

    private fun titleOver(sleeve: Color, dark: Boolean, font: Float) {
        val file = File(context.cacheDir, "sleeve-${sleeve.value}.png")
        Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(sleeve.toArgbInt()) }
            .compress(Bitmap.CompressFormat.PNG, 100, file.outputStream())
        val name = "Viaggi immaginari e altre storie lunghissime da ascoltare in treno di notte"
        show(font, dark) {
            Record(list.copy(name = name, artworkUrl = file.toURI().toString(), description = "Le canzoni con cui cominciare la giornata."))
        }
        repeat(4) { compose.waitForIdle(); Thread.sleep(40) }
        val title = compose.onAllNodesWithText(name, useUnmergedTree = true).onFirst().bounds()
        val shot = picture()
        // The sleeve is all of one colour, so what is beside the first line is what is behind it.
        val behind = Color(shot.getPixel((title.left - 3f).toInt().coerceAtLeast(2), (title.top + 6f).toInt()))
        val ink = dev.lelonio.square.ui.theme.inkOn(if (dark) Color.Black else Color.White)
        val contrast = Oklch.contrast(ink, behind)
        assertTrue("$contrast:1, ink over ${Integer.toHexString(shot.getPixel(2, title.top.toInt()))}", contrast >= 4.5f)
    }

    // ------------------------------------------------------------------ the app around them

    /** G1-39: two rows of the library, one over the other: one of the two pages lost the bar and the player. */
    @Test fun theStatisticsKeepTheBarAsTheHistoryDoes() {
        app.preferences.setOnboarded(true)
        val model = MainViewModel(app)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            SquareApp(player = null, openPlayer = 0, openSpotifyLogin = { _, _ -> null }, onPlay = { _, _, _, _, _, _ -> },
                onEnqueue = {}, onEnqueueAll = {}, onEnqueueWrapped = { _, _ -> }, viewModel = model)
        }
        fun signedIn() {
            @Suppress("UNCHECKED_CAST")
            (MainViewModel::class.java.getDeclaredField("_state").apply { isAccessible = true }.get(model)
                as MutableStateFlow<MainViewModel.UiState>).value = MainViewModel.UiState.Ready("Prova", emptyList())
            compose.mainClock.advanceTimeBy(1_500)
        }
        signedIn()
        for (entry in listOf("wf_i14_library_entry", "listening-stats-entry")) {
            compose.onAllNodes(hasContentDescription(word(R.string.library))).onFirst().performClick()
            compose.mainClock.advanceTimeBy(1_500)
            signedIn()
            compose.onNodeWithTag(entry).fetchSemanticsNode().config[SemanticsActions.OnClick].action!!.invoke()
            compose.mainClock.advanceTimeBy(1_500)
            compose.onNodeWithTag(entry).assertDoesNotExist()
            compose.onAllNodes(hasContentDescription(word(R.string.library))).onFirst().assertExists()
        }
    }

    // ------------------------------------------------------------------ sheets and panels

    /** G1-08: «Added to…» came in over the list, and every row went down under the finger. */
    @Test fun nothingMovesWhenASongHasBeenAdded() {
        val lists = List(4) { CatalogPlaylist("spotify:playlist:$it", "Lista $it", editable = true) }
        val state = mutableStateOf(MainViewModel.AddToPlaylistState(open = true, trackUri = "spotify:track:a", trackTitle = "Canzone", playlists = lists))
        show { PlaylistPicker(state.value, onSelect = {}) }
        val before = compose.onNodeWithText("Lista 2").bounds().top
        compose.runOnIdle { state.value = state.value.copy(done = "Lista 1") }
        compose.waitForIdle()
        compose.onNodeWithText(word(R.string.added_to, "Lista 1")).assertExists()
        assertEquals(before, compose.onNodeWithText("Lista 2").bounds().top, 0f)
    }

    /** On a phone on its side the sheet stopped at half its height, with the title, the search and not one playlist. */
    @Config(qualifiers = "it-rIT-w780dp-h360dp-land-mdpi")
    @Test fun theSheetShowsThePlaylistsOnAPhoneOnItsSide() {
        val lists = List(6) { CatalogPlaylist("spotify:playlist:$it", "Lista $it", editable = true) }
        show { AddToPlaylistSheet(MainViewModel.AddToPlaylistState(open = true, trackUri = "spotify:track:a", trackTitle = "Canzone", playlists = lists), {}, {}) }
        val seen = compose.onAllNodes(hasText("Lista ", substring = true)).fetchSemanticsNodes().count { it.boundsInRoot.height >= 44f }
        assertTrue("$seen playlists in sight", seen >= 2)
    }

    /** G1-02: a song from a link, on a phone on its side: the cover and two buttons, and which song it was a scroll away. */
    @Config(qualifiers = "it-rIT-w780dp-h360dp-land-mdpi")
    @Test fun aSharedSongSaysItsNameOnAPhoneOnItsSide() {
        show { SharedTrackCard(true, songs[0].copy(album = "Un disco"), {}, {}, {}) }
        for (name in listOf("Canzone 0", "Banda 0", word(R.string.play), word(R.string.add_to_playlist))) {
            val node = compose.onNodeWithText(name, useUnmergedTree = true).fetchSemanticsNode()
            assertEquals("$name is cut off", node.size.height.toFloat(), node.boundsInRoot.height, 1f)
        }
    }

    /** The button that adds a friend was cut in half there. */
    @Config(qualifiers = "it-rIT-w780dp-h360dp-land-mdpi")
    @Test fun aFriendCanBeAddedOnAPhoneOnItsSide() {
        val shown = mutableStateOf(friends)
        show { FriendsPanel(visible = true, friends = shown.value, onOpenTrack = {}, onDismiss = {}) }
        for (list in listOf(friends, emptyList())) {
            compose.runOnIdle { shown.value = list }
            compose.waitForIdle()
            val button = compose.onNodeWithText(word(R.string.add_friend)).performScrollTo().fetchSemanticsNode()
            assertEquals("${list.size} friends", button.size.height.toFloat(), button.boundsInRoot.height, 1f)
            assertTrue("${button.size}", button.size.height >= 40)
        }
    }

    /** G1-42: an account with hundreds of playlists drew them all as the sheet opened. */
    @Test fun theSheetDrawsOnlyTheRowsThereIsRoomFor() {
        val lists = List(300) { CatalogPlaylist("spotify:playlist:$it", "Lista $it", editable = true) }
        show { PlaylistPicker(MainViewModel.AddToPlaylistState(open = true, trackUri = "spotify:track:a", trackTitle = "Canzone", playlists = lists), onSelect = {}) }
        val drawn = compose.onAllNodes(hasText("Lista ", substring = true)).fetchSemanticsNodes().size
        assertTrue("$drawn rows", drawn in 1..40)
    }

    private val friends = List(8) { FriendListen("u$it", "Amico $it", null, "spotify:track:$it", "Canzone $it", "Banda", null, "", 0L) }

    /** G1-12: with the keyboard up, the field being typed in had no room left under the friends. */
    @Config(qualifiers = "it-rIT-w412dp-h500dp-mdpi")
    @Test fun theFieldForAFriendStaysOnTheScreen() {
        show { FriendsPanel(visible = true, friends = friends, onOpenTrack = {}, onDismiss = {}) }
        val field = compose.onNode(hasSetTextAction()).bounds()
        assertTrue("field $field", field.height >= 38f && field.bottom <= 500f)
    }

    /** B-04: two dots of what it asks for, with letters of twice the size. */
    @Test fun theFieldForAFriendIsAsWideAsThePanel() {
        show(font = 2f) { FriendsPanel(visible = true, friends = friends.take(1), onOpenTrack = {}, onDismiss = {}) }
        val field = compose.onNode(hasSetTextAction()).bounds()
        assertTrue("field $field", field.width >= 260f)
    }

    /** G1-41: the name of the friend just added stood in the way of the next. */
    @Test fun theFieldIsEmptyAfterAFriendHasBeenAdded() {
        val state = mutableStateOf(MainViewModel.AddFriend.IDLE)
        show { FriendsPanel(visible = true, friends = friends.take(1), onOpenTrack = {}, onDismiss = {}, addState = state.value) }
        compose.onNode(hasSetTextAction()).performTextInputCompat("marta")
        compose.runOnIdle { state.value = MainViewModel.AddFriend.DONE }
        compose.waitForIdle()
        assertEquals("", compose.onNode(hasSetTextAction()).fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
    }

    /** G1-15: a purple sign on a purple tile, by day. */
    @Test fun theSignOnTheAppsOwnTilesIsSeenByDay() {
        show(dark = false) { Artwork(LocalLibrary.COVER, "File", Modifier.size(200.dp)) }
        val shot = picture()
        val ground = Color(shot.getPixel(12, 100))
        val best = (40 until 160).maxOf { x -> Oklch.contrast(Color(shot.getPixel(x, 100)), ground) }
        assertTrue("$best:1", best >= 3f)
    }

    private fun SemanticsNodeInteraction.performTextInputCompat(value: String) {
        fetchSemanticsNode().config[SemanticsActions.SetText].action!!.invoke(androidx.compose.ui.text.AnnotatedString(value))
        compose.waitForIdle()
    }

    private fun Color.toArgbInt() = android.graphics.Color.argb(255, (red * 255).toInt(), (green * 255).toInt(), (blue * 255).toInt())

    @OptIn(ExperimentalRoborazziApi::class)
    private fun picture(): Bitmap {
        val keys = listOf("roborazzi.test.record" to "true", "robolectric.pixelCopyRenderMode" to "hardware")
        val was = keys.map { (key, _) -> System.getProperty(key) }
        keys.forEach { (key, value) -> System.setProperty(key, value) }
        try {
            val file = File(context.cacheDir, "pagine.png")
            captureScreenRoboImage(file.path, RoborazziOptions(taskType = RoborazziTaskType.Record))
            return BitmapFactory.decodeFile(file.path)
        } finally {
            keys.zip(was).forEach { (key, old) -> old?.let { System.setProperty(key.first, it) } ?: System.clearProperty(key.first) }
        }
    }

    private companion object {
        /** The margin of every page, and from there to a name: the cover and the air beside it. */
        const val Margin = 20f
        const val CoverAndGap = 46f + 14f
    }
}
