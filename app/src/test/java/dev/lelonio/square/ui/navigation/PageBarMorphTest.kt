package dev.lelonio.square.ui.navigation

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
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
import dev.antigravity.fluidengine.ui.fluidphysics.FluidMorphMenuHost
import dev.antigravity.fluidengine.ui.fluidphysics.LocalFluidMorphMenuState
import dev.antigravity.fluidengine.ui.fluidphysics.rememberFluidMorphMenuState
import dev.antigravity.fluidengine.ui.page.FluidPeerMove
import dev.lelonio.square.R
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.FriendListen
import dev.lelonio.square.data.OwnerState
import dev.lelonio.square.data.SearchItem
import dev.lelonio.square.ui.MainViewModel
import dev.lelonio.square.ui.home.HomeScreen
import dev.lelonio.square.ui.library.LibraryScreen
import dev.lelonio.square.ui.library.PlaylistScreen
import dev.lelonio.square.ui.theme.LocalPageEndInset
import dev.lelonio.square.ui.theme.SquareTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag

/**
 * The pages' buttons in the host's one bar (docs/piano-4.0/MORPH-TASTI.md): the account's picture
 * stays put between the home and the library, whose own buttons stand beside it; a record's Play
 * leaves the bar's capsule as the page closes and goes back as it opens.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = SquareApplication::class, qualifiers = "w411dp-h900dp-xhdpi")
class PageBarMorphTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private fun label(id: Int) = context.getString(id)

    private enum class Page { Home, Library, Record }
    private var stack by mutableStateOf(listOf(Page.Home))
    private var friends by mutableStateOf(emptyList<FriendListen>())
    private var saved by mutableStateOf<Boolean?>(false)
    private var known by mutableStateOf(true)
    private var download by mutableStateOf<OwnerState>(OwnerState.None)
    private var cover = "android.resource://android/${android.R.drawable.ic_media_play}"
    private var settingsOpened = 0
    private var plays = 0
    private var chosen = 0
    private val covers = linkedMapOf<String, String>()
    private val art = "android.resource://android/${android.R.drawable.ic_media_play}"
    private val ready = MainViewModel.UiState.Ready(
        "Prova", List(14) { CatalogPlaylist("spotify:playlist:$it", "Playlist $it", art) }, art,
    )

    private fun mount(dark: Boolean = false, inset: Dp = 0.dp, still: Boolean = false) {
        compose.setContent {
            SquareTheme(darkTheme = dark, amoled = false, systemBars = false) {
                val ground = rememberGlassBackdrop()
                val page = rememberGlassBackdrop()
                val menu = rememberFluidMorphMenuState()
                val modal = rememberFluidGlassModalHostState()
                val policy = if (still) FluidMotionPolicy(0f) else LocalFluidMotionPolicy.current
                CompositionLocalProvider(
                    LocalGlassBackdrop provides page,
                    LocalFluidCanvasBackdrop provides ground,
                    LocalFluidMorphMenuState provides menu,
                    LocalFluidGlassModalHostState provides modal,
                    LocalPageEndInset provides inset,
                    LocalFluidMotionPolicy provides policy,
                ) {
                    Box(Modifier.fillMaxSize().glassBackdropSource(page)) {
                        Box(Modifier.fillMaxSize().glassBackdropSource(ground).background(
                            Brush.verticalGradient(listOf(Color(0xFFB9A6E8), Color(0xFFF3D9E6))),
                        ))
                        FluidifyPageHost(
                            stack = stack,
                            onBack = { stack = stack.dropLast(1) },
                            peer = FluidPeerMove { from, to ->
                                if (from != Page.Record && to != Page.Record) to.ordinal.compareTo(from.ordinal) else 0
                            },
                        ) { shown ->
                            when (shown) {
                                Page.Home -> HomeScreen(
                                    state = ready, contentPadding = PaddingValues(0.dp), ground = ground,
                                    onLogIn = {}, onRetry = {}, onOpenPlaylist = {}, playlistOrder = emptyList(),
                                    recent = emptyList(), onPlayRecent = { _, _ -> }, onPlayFeed = { _, _, _ -> },
                                    feed = MainViewModel.FeedState(newReleases = List(8) {
                                        SearchItem("fixture:album:$it", "Album $it", "Fixture", art)
                                    }),
                                    onOpenItem = {}, onOpenSettings = { settingsOpened++ }, friends = friends,
                                )
                                Page.Library -> LibraryScreen(
                                    ready, PaddingValues(bottom = 80.dp), ground,
                                    onLogIn = {}, onRetry = {}, onOpenPlaylist = {},
                                    playlistOrder = emptyList(), canEdit = true,
                                    onOpenSettings = { settingsOpened++ },
                                )
                                Page.Record -> PlaylistScreen(
                                    MainViewModel.PlaylistState(
                                        uri = "spotify:playlist:x", name = "Una raccolta dal nome lungo", artworkUrl = cover,
                                        tracks = List(60) { CatalogTrack("spotify:track:$it", "Brano $it", "Artista") },
                                        saved = saved,
                                    ),
                                    PaddingValues(0.dp), null, onBack = { stack = stack.dropLast(1) },
                                    onPlay = { _, _, _ -> plays++ }, onPlayPrimary = { _, _ -> plays++ },
                                    onEnqueue = {}, shuffleOn = false, onToggleShuffle = {}, onAddToPlaylist = {},
                                    canDownload = known, downloadState = download,
                                    watchKept = if (known) false else null,
                                    pageActions = { listOf(FluidContextAction("Voce del menu") { chosen++ }) },
                                )
                            }
                        }
                    }
                    FluidGlassModalHost(modal, page)
                    FluidMorphMenuHost(menu, page)
                }
            }
        }
        compose.waitForIdle()
    }

    /**
     * The one that is on the page: the cover's buttons stay composed, and not placed, under a closed
     * header, which hides them from the eye, the finger and TalkBack but not from a test's finder.
     */
    private val placed = SemanticsMatcher("is placed") { it.layoutInfo.isPlaced }
    // Of the bar and the cover: every song of the list has a «…» of its own.
    private fun button(id: Int): SemanticsNodeInteraction =
        compose.onNode(hasContentDescription(label(id)) and placed and !hasAnyAncestor(hasTestTag("playlist-track-list")))
    private fun bounds(id: Int): Rect = button(id).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
    private val px get() = context.resources.displayMetrics.density

    /** The frames of one change, side by side in the report's folder: the eye is the judge of a morph. */
    private fun film(name: String, change: () -> Unit) {
        java.io.File("build/morph-tasti").mkdirs()
        compose.mainClock.autoAdvance = false
        compose.onRoot().captureRoboImage("build/morph-tasti/$name-0000.png")
        change()
        var at = 0
        for (until in listOf(50, 120, 180, 240, 300, 360, 440, 560, 1000)) {
            compose.mainClock.advanceTimeBy((until - at).toLong()); at = until
            compose.onRoot().captureRoboImage("build/morph-tasti/$name-${"%04d".format(until)}.png")
        }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
    }

    @Test fun theAccountStaysWhereItIsAndTheLibrarysButtonsStandBesideIt() {
        mount()
        val home = bounds(R.string.settings)
        film("home-libreria") { compose.runOnUiThread { stack = listOf(Page.Library) } }
        val library = bounds(R.string.settings)
        assertEquals(home.left, library.left, 1f)
        assertEquals(home.top, library.top, 1f)
        val layout = bounds(R.string.change_layout)
        val plus = bounds(R.string.new_playlist)
        assertTrue("plus, layout, account", plus.left < layout.left && layout.right <= library.left + 2f)
        // Near enough to be born from the picture: the engine's neighbour is within 16 dp.
        assertTrue("gap ${(library.center.x - layout.center.x) / px}", library.center.x - layout.center.x <= (46 + 16) * px)
        film("libreria-home") { compose.runOnUiThread { stack = listOf(Page.Home) } }
        button(R.string.new_playlist).assertDoesNotExist()
        button(R.string.settings).performClick()
        compose.runOnIdle { assertEquals(1, settingsOpened) }
    }

    @Test fun theAccountDoesNotLeaveWithTheScroll() {
        mount(still = true)
        val before = bounds(R.string.settings)
        compose.onRoot().performTouchInput { swipeUp() }
        compose.waitForIdle()
        assertEquals(before, bounds(R.string.settings))
    }

    @Test fun friendsComeOutOfTheAccountWhenSomebodyPlays() {
        mount()
        button(R.string.friends_listening).assertDoesNotExist()
        film("amici") {
            compose.runOnUiThread {
                friends = listOf(FriendListen("u", "Amica", null, "spotify:track:1", "Brano", "Artista", null, "Album", 0))
            }
        }
        assertTrue(bounds(R.string.friends_listening).center.x < bounds(R.string.settings).center.x)
    }

    @Config(qualifiers = "w1200dp-h800dp-mdpi")
    @Test fun noButtonStaysUnderTheNowPlayingPanel() {
        mount(inset = 340.dp, still = true)
        val edge = (1200 - 340) * px
        assertTrue(bounds(R.string.settings).right <= edge)
        compose.runOnIdle { stack = listOf(Page.Library) }
        for (id in listOf(R.string.settings, R.string.change_layout, R.string.new_playlist)) {
            assertTrue(label(id), bounds(id).right <= edge)
        }
        compose.runOnIdle { stack = listOf(Page.Library, Page.Record) }
        for (id in listOf(R.string.action_share, R.string.more)) assertTrue(label(id), bounds(id).right <= edge)
    }

    private fun close() = compose.onNodeWithTag("playlist-track-list").performTouchInput { swipeUp() }

    @Test fun playLeavesTheBarAsTheRecordClosesAndGoesBackAsItOpens() {
        stack = listOf(Page.Library, Page.Record)
        mount()
        button(R.string.action_share).assertIsDisplayed()
        button(R.string.search_in_tracks).assertDoesNotExist()
        java.io.File("build/morph-tasti").mkdirs()
        compose.onRoot().captureRoboImage("build/morph-tasti/raccolta-aperta.png")
        film("raccolta-chiude") {
            compose.onNodeWithTag("playlist-track-list").performTouchInput { swipeUp(durationMillis = 120) }
        }
        compose.onRoot().captureRoboImage("build/morph-tasti/raccolta-chiusa.png")
        button(R.string.action_share).assertDoesNotExist()
        val play = bounds(R.string.play)
        assertTrue("play is the last", play.left > bounds(R.string.shuffle).left)
        button(R.string.play).performClick()
        compose.runOnIdle { assertEquals(1, plays) }
        film("raccolta-riapre") {
            compose.onNodeWithTag("playlist-track-list").performTouchInput { swipeDown(durationMillis = 120) }
        }
        repeat(4) { compose.onNodeWithTag("playlist-track-list").performTouchInput { swipeDown() } }
        compose.waitForIdle()
        button(R.string.search_in_tracks).assertDoesNotExist()
        button(R.string.action_share).assertIsDisplayed()
    }

    /** The header closes from the bottom; the small title stays between the bar's buttons all the same. */
    @Test fun theClosedTitleStaysOnTheBarWhileTheHeaderOpensAgain() {
        stack = listOf(Page.Library, Page.Record)
        mount(still = true)
        close()
        compose.waitForIdle()
        val back = bounds(R.string.back)
        val title = compose.onNodeWithTag("record-closed-title")
        assertEquals(back.center.y, title.fetchSemanticsNode().boundsInRoot.center.y, 2 * px)
        // Back to the top of the list, then a little of the cover.
        compose.onNodeWithTag("playlist-track-list").performScrollToIndex(0)
        compose.onNodeWithTag("playlist-track-list").performTouchInput {
            down(center); moveBy(androidx.compose.ui.geometry.Offset(0f, viewConfiguration.touchSlop + 60 * px)); up()
        }
        compose.waitForIdle()
        assertEquals(back.center.y, title.fetchSemanticsNode().boundsInRoot.center.y, 2 * px)
    }

    @Test fun theDownloadTakesRoomInTheClosedBarOnlyWhileItHasSomethingToSay() {
        stack = listOf(Page.Library, Page.Record)
        mount(still = true)
        close()
        compose.waitForIdle()
        button(R.string.download).assertDoesNotExist()
        compose.runOnIdle { download = OwnerState.Running(0.2f, 3, 60) }
        assertTrue(bounds(R.string.remove_download).right <= bounds(R.string.play).left)
        // How far it has got is said beside it, in the closed title: the bar has no ring to look at.
        val count = context.resources.getQuantityString(R.plurals.wf_i09_download_count, 60, 3, 60)
        assertTrue(compose.onAllNodes(hasText(count, substring = true) and placed).fetchSemanticsNodes().isNotEmpty())
    }

    /** The answers about the page arrive after it: each button comes out of the one beside it. */
    @Test fun theCoversLateButtonsComeOutOfTheirNeighbours() {
        saved = null; known = false
        stack = listOf(Page.Library, Page.Record)
        mount()
        button(R.string.add_to_library).assertDoesNotExist()
        film("copertina-salva") { compose.runOnUiThread { saved = false } }
        // Two answers at once: the second button waits for the first to stand, or it would have nobody to come out of.
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { known = true }
        repeat(8) { compose.mainClock.advanceTimeByFrame(); compose.waitForIdle() }
        button(R.string.download).assertExists()
        button(R.string.watch_keep).assertDoesNotExist()
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.runOnIdle { known = false }
        compose.waitForIdle()
        button(R.string.download).assertDoesNotExist()
        film("copertina-scarica") { compose.runOnUiThread { known = true } }
        val order = listOf(R.string.shuffle, R.string.add_to_library, R.string.download, R.string.watch_keep).map { bounds(it).left }
        assertEquals(order.sorted(), order)
    }

    /** For the eye: the bar over a light and a dark cover, open and closed, on both sides of the theme. */
    @Test fun theBarOnCoversByDay() = onCovers(dark = false)
    @Test fun theBarOnCoversByNight() = onCovers(dark = true)

    private fun onCovers(dark: Boolean) {
        val side = if (dark) "notte" else "giorno"
        for ((name, top, bottom) in listOf(
            Triple("chiara", 0xFFFFF4D6.toInt(), 0xFFFFC46B.toInt()),
            Triple("scura", 0xFF0B1026.toInt(), 0xFF3B0F3F.toInt()),
        )) {
            val file = java.io.File(context.cacheDir, "copertina-$name.png")
            val bitmap = android.graphics.Bitmap.createBitmap(320, 320, android.graphics.Bitmap.Config.ARGB_8888)
            android.graphics.Canvas(bitmap).drawPaint(android.graphics.Paint().apply {
                shader = android.graphics.LinearGradient(0f, 0f, 320f, 320f, top, bottom, android.graphics.Shader.TileMode.CLAMP)
            })
            file.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            covers += name to file.toURI().toString()
        }
        coil.Coil.setImageLoader(
            coil.ImageLoader.Builder(context).dispatcher(kotlinx.coroutines.Dispatchers.Unconfined).allowHardware(false).build(),
        )
        stack = listOf(Page.Library, Page.Record)
        cover = covers.getValue("chiara")
        mount(dark = dark)
        java.io.File("build/morph-tasti").mkdirs()
        for ((name, url) in covers) {
            compose.runOnIdle { cover = url; stack = listOf(Page.Library) }
            compose.waitForIdle()
            compose.runOnIdle { stack = listOf(Page.Library, Page.Record) }
            repeat(10) { Thread.sleep(150); compose.waitForIdle() }
            compose.onRoot().captureRoboImage("build/morph-tasti/copertina-$name-$side-aperta.png")
            close()
            compose.waitForIdle()
            compose.onRoot().captureRoboImage("build/morph-tasti/copertina-$name-$side-chiusa.png")
        }
    }

    /** The large buttons end up under the closed header's title; unseen, they used to answer it. */
    @Test fun theClosedTitleIsNotPlay() {
        stack = listOf(Page.Library, Page.Record)
        mount(still = true)
        close()
        compose.waitForIdle()
        compose.onNode(hasText("Una raccolta dal nome lungo") and placed).assertIsDisplayed().performTouchInput {
            down(center); up()
        }
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(0, plays) }
    }

    @Test fun theDotsBecomeThePagesMenu() {
        stack = listOf(Page.Library, Page.Record)
        mount(still = true)
        button(R.string.more).performClick()
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/morph-tasti/menu.png")
        compose.onNodeWithText("Voce del menu").performClick()
        compose.runOnIdle { assertEquals(1, chosen) }
    }
}
