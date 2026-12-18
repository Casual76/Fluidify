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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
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
import dev.lelonio.square.data.OwnerState
import dev.lelonio.square.data.SearchItem
import dev.lelonio.square.ui.MainViewModel
import dev.lelonio.square.ui.home.HomeScreen
import dev.lelonio.square.ui.library.LibraryScreen
import dev.lelonio.square.ui.library.PlaylistScreen
import dev.lelonio.square.ui.theme.LocalPageEndInset
import dev.lelonio.square.ui.theme.SquareTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The review of 14f5ceba (docs/piano-4.0/revisioni/MORPH-AIRPODS8.md): its proofs, which failed on that commit and hold its
 * corrections since. The others only take pictures, for the eye.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = SquareApplication::class, qualifiers = "w411dp-h900dp-xhdpi")
class MorphAirPods8ReviewTest {
    @get:Rule val compose = createComposeRule()

    /**
     * Some of these tests read back the picture they have just taken, and Roborazzi writes one only when it records. So
     * this class always records, whatever the command line says, and leaves the setting as it found it.
     */
    @get:Rule val records = object : org.junit.rules.ExternalResource() {
        private val key = "roborazzi.test.record"
        private var was: String? = null
        override fun before() { was = System.getProperty(key); System.setProperty(key, "true") }
        override fun after() { was?.let { System.setProperty(key, it) } ?: System.clearProperty(key) }
    }
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private fun label(id: Int) = context.getString(id)
    private val px get() = context.resources.displayMetrics.density

    private enum class Page { Home, Library, Record }
    private var stack by mutableStateOf(listOf(Page.Home))
    private var inset by mutableStateOf(0.dp)
    private var shuffle by mutableStateOf(false)
    private var download by mutableStateOf<OwnerState>(OwnerState.None)
    private val art = "android.resource://android/${android.R.drawable.ic_media_play}"
    private val ready = MainViewModel.UiState.Ready(
        "Prova", List(14) { CatalogPlaylist("spotify:playlist:$it", "Playlist $it", art) }, art,
    )

    private fun mount(still: Boolean = false, fontScale: Float = 1f, rtl: Boolean = false, dark: Boolean = false) {
        compose.setContent {
            SquareTheme(darkTheme = dark, amoled = false, systemBars = false) {
                val ground = rememberGlassBackdrop()
                val page = rememberGlassBackdrop()
                val menu = rememberFluidMorphMenuState()
                val modal = rememberFluidGlassModalHostState()
                CompositionLocalProvider(
                    LocalGlassBackdrop provides page,
                    LocalFluidCanvasBackdrop provides ground,
                    LocalFluidMorphMenuState provides menu,
                    LocalFluidGlassModalHostState provides modal,
                    LocalPageEndInset provides inset,
                    LocalDensity provides Density(LocalDensity.current.density, fontScale),
                    LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
                    LocalFluidMotionPolicy provides if (still) FluidMotionPolicy(0f) else LocalFluidMotionPolicy.current,
                ) {
                    Box(Modifier.fillMaxSize().glassBackdropSource(page)) {
                        Box(Modifier.fillMaxSize().glassBackdropSource(ground).background(
                            Brush.verticalGradient(listOf(Color(0xFFB9A6E8), Color(0xFFF3D9E6))),
                        ))
                        FluidifyPageHost(
                            stack = stack, onBack = { stack = stack.dropLast(1) },
                            peer = FluidPeerMove { from, to ->
                                if (from != Page.Record && to != Page.Record) to.ordinal.compareTo(from.ordinal) else 0
                            },
                        ) { shown ->
                            when (shown) {
                                Page.Home -> HomeScreen(
                                    state = ready, contentPadding = PaddingValues(0.dp), ground = ground,
                                    onLogIn = {}, onRetry = {}, onLogOut = {}, onOpenPlaylist = {}, playlistOrder = emptyList(),
                                    recent = emptyList(), onPlayRecent = { _, _ -> }, onPlayFeed = { _, _, _ -> },
                                    feed = MainViewModel.FeedState(newReleases = List(8) {
                                        SearchItem("fixture:album:$it", "Album $it", "Fixture", art)
                                    }),
                                    onOpenItem = {}, onOpenSettings = {},
                                )
                                Page.Library -> LibraryScreen(
                                    ready, PaddingValues(bottom = 80.dp), ground,
                                    onLogIn = {}, onRetry = {}, onLogOut = {}, onOpenPlaylist = {},
                                    playlistOrder = emptyList(), canEdit = true, onOpenSettings = {},
                                )
                                Page.Record -> PlaylistScreen(
                                    MainViewModel.PlaylistState(
                                        uri = "spotify:playlist:x", name = "Una raccolta dal nome lungo", artworkUrl = art,
                                        tracks = List(60) { CatalogTrack("spotify:track:$it", "Brano $it", "Artista") },
                                        saved = false,
                                    ),
                                    PaddingValues(0.dp), null, onBack = { stack = stack.dropLast(1) },
                                    onPlay = { _, _, _ -> }, onPlayPrimary = { _, _ -> },
                                    onEnqueue = {}, shuffleOn = shuffle, onToggleShuffle = {}, onAddToPlaylist = {},
                                    onTrackMenu = {}, canDownload = true, downloadState = download, watchKept = false,
                                    pageActions = { listOf(FluidContextAction("Voce del menu") {}) },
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

    private val placed = SemanticsMatcher("is placed") { it.layoutInfo.isPlaced }
    private fun button(id: Int) = compose.onNode(hasContentDescription(label(id)) and placed)
    private fun shown(id: Int) = compose.onAllNodes(hasContentDescription(label(id)) and placed)
        .fetchSemanticsNodes().isNotEmpty()
    private fun bounds(id: Int): Rect = button(id).fetchSemanticsNode().boundsInRoot
    private fun shot(name: String) {
        java.io.File("build/morph-revisione").mkdirs()
        compose.onRoot().captureRoboImage("build/morph-revisione/$name.png")
    }

    /** The record open, then the list dragged by [dp]: the header takes all of it. Leaves the finger down. */
    private fun dragHeader(dp: Float) = compose.onNodeWithTag("playlist-track-list").performTouchInput {
        down(Offset(center.x, bottom - 20f)); moveBy(Offset(0f, -viewConfiguration.touchSlop)); moveBy(Offset(0f, -dp * px))
    }

    private fun firstRow() = compose.onAllNodes(hasText("Brano 0")).fetchSemanticsNodes().firstOrNull()?.positionInRoot?.y ?: Float.NaN

    /**
     * Finding 10. With one threshold, a header going two dp one way and two the other across it changed the bar's whole
     * set each time. Down is moved until the header has come down: in this harness every other
     * step of a finger going down is lost, and a plain back and forth would walk away from the threshold.
     */
    @Test fun aTremblingFingerAtTheThresholdDoesNotFlipTheBar() {
        stack = listOf(Page.Library, Page.Record)
        mount()
        dragHeader(120f)
        compose.waitForIdle()
        val list = compose.onNodeWithTag("playlist-track-list")
        var steps = 0
        while (!shown(R.string.search_in_tracks) && steps++ < 120) {
            list.performTouchInput { moveBy(Offset(0f, -1f * px)) }
            compose.waitForIdle()
        }
        assertTrue("threshold found after $steps", shown(R.string.search_in_tracks))
        var flips = 0
        var last = true
        val said = mutableListOf<String>()
        fun look() {
            val now = shown(R.string.search_in_tracks)
            if (now != last) flips++
            last = now
            said += "${firstRow()}:${if (now) "closed" else "open"}"
        }
        repeat(5) {
            val from = firstRow()
            var tries = 0
            while (firstRow() <= from && tries++ < 4) {
                list.performTouchInput { moveBy(Offset(0f, 2 * px)) }
                compose.waitForIdle()
            }
            look()
            list.performTouchInput { moveBy(Offset(0f, -2 * px)) }
            compose.waitForIdle()
            look()
        }
        println("REVIEW threshold $said")
        assertTrue("the bar changed set $flips times in ten steps of two dp: $said", flips <= 1)
    }

    /** For the eye: where the header can rest, what says which record this is. */
    @Test fun theHeaderRestingHalfWay() {
        stack = listOf(Page.Library, Page.Record)
        mount(still = true)
        dragHeader(0.45f * 364)
        compose.waitForIdle(); shot("mezza-045")
        compose.onNodeWithTag("playlist-track-list").performTouchInput { moveBy(Offset(0f, -0.15f * 364 * px)) }
        compose.waitForIdle(); shot("mezza-060")
        compose.onNodeWithTag("playlist-track-list").performTouchInput { moveBy(Offset(0f, -0.12f * 364 * px)); up() }
        compose.waitForIdle(); shot("mezza-072")
    }

    private fun frames(name: String, change: () -> Unit) {
        compose.mainClock.autoAdvance = false
        shot("$name-000")
        compose.runOnUiThread(change)
        var at = 0
        for (until in listOf(16, 48, 96, 160, 240, 320, 480, 800)) {
            compose.mainClock.advanceTimeBy((until - at).toLong()); at = until
            shot("$name-${"%03d".format(until)}")
        }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
    }

    /** For the eye: music starts on a tablet, the panel arrives with its whole width in one step. */
    @Config(qualifiers = "w1200dp-h800dp-mdpi")
    @Test fun thePanelArrives() { mount(); frames("pannello-arriva") { inset = 340.dp } }

    /** For the eye: the panel under a finger, four dp a frame (250 dp a second): the buttons run into each other. */
    @Config(qualifiers = "w1200dp-h800dp-mdpi")
    @Test fun thePanelUnderAFinger() = panelDrag("pannello-dito", still = false)

    /** Finding 2. The same at 750 dp a second. */
    @Config(qualifiers = "w1200dp-h800dp-mdpi")
    @Test fun thePanelUnderAQuickFinger() = panelDrag("pannello-dito-svelto", still = false, by = 12)

    /** Finding 2. The same with reduced motion, where the bar crossfades whole copies of itself. */
    @Config(qualifiers = "w1200dp-h800dp-mdpi")
    @Test fun thePanelUnderAFingerWithReducedMotion() = panelDrag("pannello-dito-ridotto", still = true)

    /** Whether the account's picture (near black) is drawn inside the button that answers for it. */
    private fun pictureSeen(name: String): Boolean {
        val box = bounds(R.string.settings)
        val image = android.graphics.BitmapFactory.decodeFile("build/morph-revisione/$name.png")
        var dark = 0
        for (x in box.left.toInt() until box.right.toInt()) for (y in box.top.toInt() until box.bottom.toInt()) {
            if (x !in 0 until image.width || y !in 0 until image.height) continue
            val c = image.getPixel(x, y)
            if (android.graphics.Color.red(c) < 90 && android.graphics.Color.green(c) < 90) dark++
        }
        return dark > 200
    }

    private fun panelDrag(name: String, still: Boolean, by: Int = 4) {
        inset = 340.dp
        stack = listOf(Page.Library)
        mount(still = still)
        compose.mainClock.autoAdvance = false
        shot("$name-000")
        assertTrue("at rest the picture is seen", pictureSeen("$name-000"))
        val missing = mutableListOf<Int>()
        repeat(30) { step ->
            compose.runOnUiThread { inset = (340 + by * (step + 1)).dp }
            compose.mainClock.advanceTimeBy(16)
            if (step % 6 == 5) {
                val shot = "$name-${"%03d".format(16 * (step + 1))}-inset-${340 + by * (step + 1)}"
                shot(shot)
                if (!pictureSeen(shot)) missing += 16 * (step + 1)
            }
        }
        compose.mainClock.advanceTimeBy(800)
        shot("$name-fermo")
        assertTrue("and again once the panel stands", pictureSeen("$name-fermo"))
        assertTrue("with the panel in the hand the account's picture is not where its button is, at ms $missing",
            missing.isEmpty())
    }

    /** For the eye: the closed bar with shuffle on and off. */
    @Test fun shuffleInTheClosedBar() {
        stack = listOf(Page.Library, Page.Record)
        mount(still = true)
        compose.onNodeWithTag("playlist-track-list").performTouchInput { swipeUp() }
        compose.waitForIdle(); shot("casuale-spento")
        compose.runOnIdle { shuffle = true }
        compose.waitForIdle(); shot("casuale-acceso")
        compose.runOnIdle { download = OwnerState.Running(0.2f, 3, 60) }
        compose.waitForIdle(); shot("casuale-e-scaricamento")
    }

    private fun narrow(name: String, fontScale: Float, rtl: Boolean = false) {
        stack = listOf(Page.Library, Page.Record)
        mount(still = true, fontScale = fontScale, rtl = rtl)
        shot("$name-aperta")
        val width = context.resources.configuration.screenWidthDp * px
        val cover = listOf(R.string.shuffle, R.string.add_to_library, R.string.download, R.string.watch_keep)
            .associateWith { bounds(it) }
        compose.onNodeWithTag("playlist-track-list").performTouchInput { swipeUp() }
        compose.runOnIdle { download = OwnerState.Running(0.2f, 3, 60) }
        compose.waitForIdle(); shot("$name-chiusa")
        val said = cover.map { (id, box) -> "${label(id)} ${(box.width / px).toInt()} dp" }
        println("REVIEW $name $said")
        assertTrue("cover buttons $said", cover.values.all { it.left >= 0f && it.right <= width && it.width >= 44 * px })
    }

    /** Finding 5, these four: the cover's row did not fit, and the last buttons were squeezed out. */
    @Config(qualifiers = "it-w360dp-h740dp-xhdpi")
    @Test fun theRecordOnANarrowPhone() = narrow("stretto-360", 1f)
    @Config(qualifiers = "it-w411dp-h900dp-xhdpi")
    @Test fun theRecordOnACommonPhoneInItalian() = narrow("comune-411", 1f)
    @Config(qualifiers = "it-w360dp-h740dp-xhdpi")
    @Test fun theRecordOnANarrowPhoneWithLargeText() = narrow("stretto-360-testo200", 2f)
    @Config(qualifiers = "it-w360dp-h740dp-xhdpi")
    @Test fun theRecordRightToLeft() = narrow("stretto-360-rtl", 1f, rtl = true)

    /** Finding 7. The opening and a finger write the same number: the header taken in hand while it opens by itself. */
    @Test fun aFingerOnTheHeaderStopsItsOwnOpening() {
        stack = listOf(Page.Library, Page.Record)
        mount()
        fun row() = compose.onAllNodes(hasText("Brano 0")).fetchSemanticsNodes().firstOrNull()?.positionInRoot?.y ?: Float.NaN
        dragHeader(380f)
        compose.onNodeWithTag("playlist-track-list").performTouchInput { advanceEventTime(400); up() }
        compose.waitForIdle()
        assertTrue("closed", shown(R.string.search_in_tracks))
        val shut = row()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("record-closed-title").performTouchInput { down(center); up() }
        var waited = 0
        while (row().let { it.isNaN() || it < shut + 40 * px } && waited < 2_000) { compose.mainClock.advanceTimeBy(16); waited += 16 }
        val before = row()
        compose.onNodeWithTag("playlist-track-list").performTouchInput {
            down(Offset(center.x, bottom - 20f)); moveBy(Offset(0f, -viewConfiguration.touchSlop)); moveBy(Offset(0f, -20 * px))
        }
        compose.mainClock.advanceTimeBy(32)
        val held = row()
        compose.mainClock.advanceTimeBy(800)
        val after = row()
        println("REVIEW header shut=$shut waited=$waited before=$before held=$held after=$after")
        assertTrue("the opening was caught under way", before > shut && waited < 2_000)
        assertTrue("under a still finger the header went from $held to $after", kotlin.math.abs(after - held) <= 2 * px)
    }

    private fun backGlass(name: String, still: Boolean) {
        stack = listOf(Page.Library, Page.Record)
        mount(still = still)
        compose.onNodeWithTag("playlist-track-list").performTouchInput { swipeUp() }
        compose.waitForIdle(); shot("$name-1-fermo")
        compose.mainClock.advanceTimeBy(1_000); shot("$name-2-un-secondo")
        compose.onNodeWithTag("playlist-track-list").performTouchInput { down(center); moveBy(Offset(0f, -viewConfiguration.touchSlop)); moveBy(Offset(0f, -40 * px)) }
        compose.waitForIdle(); shot("$name-3-scorre")
        compose.onNodeWithTag("playlist-track-list").performTouchInput { up() }
        compose.waitForIdle(); shot("$name-4-lascia")
    }

    /** For the eye: the back button's glass after the record has closed, with and without reduced motion. */
    @Test fun theBackGlassUnderItsArrow() = backGlass("indietro", still = false)
    @Test fun theBackGlassUnderItsArrowWithReducedMotion() = backGlass("indietro-ridotto", still = true)
}
