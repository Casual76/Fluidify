package dev.lelonio.square.ui.navigation

import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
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
import dev.lelonio.square.R
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.OwnerState
import dev.lelonio.square.ui.MainViewModel
import dev.lelonio.square.ui.library.LibraryScreen
import dev.lelonio.square.ui.library.PlaylistScreen
import dev.lelonio.square.ui.theme.LocalPageEndInset
import dev.lelonio.square.ui.theme.SquareTheme
import java.util.Locale
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The second look, at the corrections of eb95998d (docs/piano-4.0/revisioni/MORPH-AIRPODS8.md, «Ricontrollo»). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = SquareApplication::class, qualifiers = "w480dp-h900dp-xhdpi")
class MorphAirPods8RecheckTest {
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
    private val px get() = context.resources.displayMetrics.density

    private enum class Page { Library, Record }
    private var stack by mutableStateOf(listOf(Page.Library, Page.Record))
    private var language by mutableStateOf("it")
    private var width by mutableStateOf(411)
    private var playing by mutableStateOf(false)
    private var saved by mutableStateOf<Boolean?>(false)
    private var canDownload by mutableStateOf(true)
    private var watch by mutableStateOf<Boolean?>(null)
    private var following by mutableStateOf<Boolean?>(null)
    private var inset by mutableStateOf(0.dp)
    private var download by mutableStateOf<OwnerState>(OwnerState.None)
    private var cover by mutableStateOf<String?>(null)
    private val art = "android.resource://android/${android.R.drawable.ic_media_play}"
    private val ready = MainViewModel.UiState.Ready(
        "Prova", List(14) { CatalogPlaylist("spotify:playlist:$it", "Playlist $it", art) }, art,
    )

    private fun localized(tag: String): Context = context.createConfigurationContext(
        Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag(tag)) })
    private fun said(id: Int, tag: String = language) = localized(tag).getString(id)

    private fun mount(still: Boolean = false, fontScale: Float = 1f, whole: Boolean = false) {
        compose.setContent {
            val inLanguage = androidx.compose.runtime.remember(language) { localized(language) }
            SquareTheme(darkTheme = false, amoled = false, systemBars = false) {
                val ground = rememberGlassBackdrop()
                val page = rememberGlassBackdrop()
                val menu = rememberFluidMorphMenuState()
                val modal = rememberFluidGlassModalHostState()
                CompositionLocalProvider(
                    LocalContext provides inLanguage,
                    LocalConfiguration provides inLanguage.resources.configuration,
                    androidx.compose.ui.platform.LocalResources provides inLanguage.resources,
                    LocalGlassBackdrop provides page,
                    LocalFluidCanvasBackdrop provides ground,
                    LocalFluidMorphMenuState provides menu,
                    LocalFluidGlassModalHostState provides modal,
                    LocalPageEndInset provides inset,
                    LocalDensity provides Density(LocalDensity.current.density, fontScale),
                    LocalFluidMotionPolicy provides if (still) FluidMotionPolicy(0f) else LocalFluidMotionPolicy.current,
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopStart) {
                    Box((if (whole) Modifier.fillMaxSize() else Modifier.requiredWidth(width.dp).fillMaxHeight()).glassBackdropSource(page)) {
                        Box(Modifier.fillMaxSize().glassBackdropSource(ground).background(
                            Brush.verticalGradient(listOf(Color(0xFFB9A6E8), Color(0xFFF3D9E6))),
                        ))
                        FluidifyPageHost(stack = stack, onBack = { stack = stack.dropLast(1) }) { shown ->
                            if (shown == Page.Library) LibraryScreen(
                                ready, PaddingValues(bottom = 80.dp), ground,
                                onLogIn = {}, onRetry = {}, onLogOut = {}, onOpenPlaylist = {},
                                playlistOrder = emptyList(), canEdit = true, onOpenSettings = {},
                            ) else PlaylistScreen(
                                MainViewModel.PlaylistState(
                                    uri = "spotify:playlist:x", name = "Una raccolta", artworkUrl = cover ?: art,
                                    tracks = List(60) { CatalogTrack("spotify:track:$it", "Brano $it", "Artista") },
                                    saved = saved, following = following,
                                    kind = if (following != null) MainViewModel.DetailKind.ARTIST else MainViewModel.DetailKind.PLAYLIST,
                                ),
                                PaddingValues(0.dp), null, onBack = { stack = stack.dropLast(1) },
                                onPlay = { _, _, _ -> }, onPlayPrimary = { _, _ -> },
                                onEnqueue = {}, shuffleOn = false, onToggleShuffle = {}, onAddToPlaylist = {},
                                onTrackMenu = {}, canDownload = canDownload, downloadState = download, watchKept = watch,
                                playingThis = playing,
                                pageActions = { listOf(FluidContextAction("Voce") {}) },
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
    private fun all(id: Int) = compose.onAllNodes(hasContentDescription(said(id)) and placed).fetchSemanticsNodes()
    private fun shot(name: String) {
        java.io.File("build/morph-ricontrollo").mkdirs()
        compose.onRoot().captureRoboImage("build/morph-ricontrollo/$name.png")
    }

    private data class Row(val boxes: List<Rect>, val words: Boolean, val play: Rect)

    /** The cover's row as it stands: its boxes, and whether Play has its word. */
    private fun row(): Row {
        val label = said(if (playing) R.string.pause else R.string.play)
        val tap = SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)
        val wordy = compose.onAllNodes(hasText(label) and tap and placed).fetchSemanticsNodes()
        val disc = compose.onAllNodes(hasContentDescription(label) and tap and placed).fetchSemanticsNodes()
        val play = (wordy + disc).first()
        val ids = listOfNotNull(R.string.shuffle, R.string.add_to_library.takeIf { saved == false },
            R.string.download.takeIf { canDownload }, R.string.watch_keep.takeIf { watch != null })
        val boxes = ids.map { id -> all(id).firstOrNull()?.boundsInRoot ?: Rect.Zero } + play.boundsInRoot +
            listOfNotNull(following?.let { f ->
                compose.onAllNodes(hasText(said(if (f) R.string.following else R.string.follow)) and placed)
                    .fetchSemanticsNodes().firstOrNull()?.boundsInRoot ?: Rect.Zero
            })
        return Row(boxes, wordy.isNotEmpty(), play.boundsInRoot)
    }

    private val languages = listOf("en", "it", "de", "fr", "es", "pt", "tr", "hi")
    private val widths = listOf(320, 344, 360, 375, 384, 393, 400, 411, 420, 428, 432, 440, 448, 460, 480)

    private fun sweep(what: String, fontScale: Float = 1f): Pair<List<String>, List<String>> {
        mount(still = true, fontScale = fontScale)
        val broken = mutableListOf<String>(); val flips = mutableListOf<String>()
        for (tag in languages) for (w in widths) {
            val forms = listOf(false, true).map { p ->
                compose.runOnIdle { language = tag; width = w; playing = p }
                compose.waitForIdle()
                val r = row()
                val name = "$tag $w ${if (p) "pause" else "play"}"
                val lines = r.boxes.map { (it.center.y / px).toInt() }.let { ys -> ys.max() - ys.min() }
                // Below: allowed only where not even the discs alone would stand side by side.
                if (lines > 4 && r.words) broken += "$name: two lines because of the word"
                if (r.boxes.any { it.left < 0 || it.right > w * px }) broken += "$name: outside"
                if (r.boxes.any { it.width < 44 * px }) broken += "$name: squeezed ${r.boxes.map { (it.width / px).toInt() }}"
                r
            }
            if (forms[0].words != forms[1].words) {
                flips += "$tag $w: Play ${(forms[0].play.width / px).toInt()} dp, Pause ${(forms[1].play.width / px).toInt()} dp, " +
                    "shuffle moves ${((forms[1].boxes[0].left - forms[0].boxes[0].left) / px).toInt()} dp"
            }
        }
        println("RECHECK $what broken=$broken\nRECHECK $what flips=$flips")
        return broken to flips
    }

    @Test fun theRowFitsWithAWatch() { watch = false; val (b, _) = sweep("watch"); assertTrue("$b", b.isEmpty()) }
    @Test fun theRowFitsWithoutAWatch() { val (b, _) = sweep("phone only"); assertTrue("$b", b.isEmpty()) }
    /** R2, these two: an artist's row went to a second line for a few points. */
    @Test fun theRowFitsOnAnArtist() {
        saved = null; canDownload = false; following = false
        val (b, _) = sweep("artist"); assertTrue("$b", b.isEmpty())
    }
    @Test fun theRowFitsOnAnArtistAlreadyFollowed() {
        saved = null; canDownload = false; following = true
        val (b, _) = sweep("artist followed"); assertTrue("$b", b.isEmpty())
    }
    @Test fun theRowFitsWithLargerLetters() { watch = false; val (b, _) = sweep("watch 130%", 1.3f); assertTrue("$b", b.isEmpty()) }

    /** R1. Play and Pause are the same button: pressing it must not change its shape and slide the row. */
    @Test fun playKeepsItsShapeWhenItBecomesPause() {
        val (_, flips) = sweep("shape")
        assertTrue("Play changes shape: $flips", flips.isEmpty())
    }

    /** For the eye: the press that turns the disc into a pill. */
    @Test fun thePressThatChangesPlay() {
        watch = false; language = "it"; width = 420
        mount()
        compose.mainClock.autoAdvance = false
        shot("play-000")
        compose.runOnUiThread { playing = true }
        var at = 0
        for (t in listOf(32, 96, 160, 320, 800)) { compose.mainClock.advanceTimeBy((t - at).toLong()); at = t; shot("play-%03d".format(t)) }
    }

    /** R3. With the count in the button's spoken name, every song that ended redrew the bar with reduced motion. */
    private fun songsArrive(still: Boolean): Pair<Int, Int> {
        width = 411
        mount(still = still)
        compose.onNodeWithTag("playlist-track-list").performTouchInput { swipeUp() }
        compose.runOnIdle { download = OwnerState.Running(0.2f, 3, 60) }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        val search = { all(R.string.search_in_tracks) }
        val before = search().map { it.id }
        shot("scarica-$still-000")
        var changed = 0; var double = 0
        repeat(4) { n ->
            val was = search().map { it.id }.toSet()
            compose.runOnUiThread { download = OwnerState.Running(0.2f, 4 + n, 60) }
            repeat(6) { f ->
                compose.mainClock.advanceTimeBy(32)
                val now = search()
                if (now.size > 1) double++
                if (n == 0) shot("scarica-$still-%03d".format(32 * (f + 1)))
            }
            compose.mainClock.advanceTimeBy(600)
            if (search().map { it.id }.toSet() != was) changed++
        }
        println("RECHECK songs still=$still before=$before changed=$changed double=$double")
        return changed to double
    }
    @Test fun aSongThatArrivesLeavesTheBarAlone() { val r = songsArrive(false); assertTrue("$r", r == 0 to 0) }
    @Test fun aSongThatArrivesLeavesTheBarAloneWithReducedMotion() { val r = songsArrive(true); assertTrue("$r", r == 0 to 0) }

    /** Whether the account's picture (near black) is drawn inside the button that answers for it. */
    private fun pictureSeen(name: String): Boolean {
        val box = all(R.string.settings).first().boundsInRoot
        val image = android.graphics.BitmapFactory.decodeFile("build/morph-ricontrollo/$name.png")
        var dark = 0
        for (x in box.left.toInt() until box.right.toInt()) for (y in box.top.toInt() until box.bottom.toInt()) {
            if (x !in 0 until image.width || y !in 0 until image.height) continue
            val c = image.getPixel(x, y)
            if (android.graphics.Color.red(c) < 90 && android.graphics.Color.green(c) < 90) dark++
        }
        return dark > 200
    }

    /** The panel moved slowly, or in steps: every four dp come more than 140 ms after the ones before. */
    private fun slowPanel(name: String, still: Boolean, by: Int, every: Long, holds: Boolean = true) {
        inset = 340.dp; stack = listOf(Page.Library)
        mount(still = still, whole = true)
        compose.mainClock.autoAdvance = false
        shot("$name-000"); assertTrue("at rest", pictureSeen("$name-000"))
        val missing = mutableListOf<String>()
        repeat(8) { step ->
            compose.runOnUiThread { inset = (340 + by * (step + 1)).dp }
            repeat((every / 32).toInt()) { f ->
                compose.mainClock.advanceTimeBy(32)
                val shot = "$name-${step}-$f"
                shot(shot)
                if (!pictureSeen(shot)) missing += "$step/$f"
            }
        }
        compose.mainClock.advanceTimeBy(1_000)
        shot("$name-fermo")
        println("RECHECK $name missing=$missing settled=${pictureSeen("$name-fermo")}")
        if (holds) assertTrue("picture missing at $missing", missing.isEmpty())
    }
    @Config(qualifiers = "w1200dp-h800dp-mdpi")
    @Test fun aPanelMovedSlowly() = slowPanel("lento", false, 4, 192)
    /** For the eye, these two: R4, and FY-87 (the engine's). They print the frames without the picture. */
    @Config(qualifiers = "w1200dp-h800dp-mdpi")
    @Test fun aPanelMovedSlowlyWithReducedMotion() = slowPanel("lento-ridotto", true, 4, 192, holds = false)
    @Config(qualifiers = "w1200dp-h800dp-mdpi")
    @Test fun aPanelMovedInSteps() = slowPanel("scatti", false, 40, 256, holds = false)

    /** Reopening: between the two thresholds, what names the record and which buttons are there. */
    @Test fun reopeningThroughTheTwoThresholds() {
        width = 411
        mount(still = true)
        val list = compose.onNodeWithTag("playlist-track-list")
        list.performTouchInput { down(Offset(center.x, bottom - 20f)); moveBy(Offset(0f, -viewConfiguration.touchSlop)); moveBy(Offset(0f, -200 * px)) }
        compose.waitForIdle()
        fun rowY() = compose.onAllNodes(hasText("Brano 0")).fetchSemanticsNodes().firstOrNull()?.positionInRoot?.y ?: Float.NaN
        val seen = mutableListOf<String>()
        var tries = 0; var last = rowY()
        while (tries++ < 60 && all(R.string.search_in_tracks).isNotEmpty()) {
            list.performTouchInput { moveBy(Offset(0f, 3 * px)) }
            compose.waitForIdle()
            if (rowY() != last) {
                last = rowY()
                val small = compose.onAllNodes(androidx.compose.ui.test.hasTestTag("record-closed-title")).fetchSemanticsNodes().isNotEmpty()
                seen += "${(last / px).toInt()}:small=$small"
                if (!small && seen.count { it.endsWith("false") } in 1..3) shot("riapre-${(last / px).toInt()}")
            }
        }
        println("RECHECK reopening $seen")
    }

    /** For the eye: the artist's row where it goes on below. */
    @Test fun theArtistsRowOnAPhoneOf393() {
        saved = null; canDownload = false; following = true; language = "it"; width = 393
        mount(still = true); shot("artista-it-393")
        compose.runOnIdle { playing = true }; compose.waitForIdle(); shot("artista-it-393-pausa")
    }

    /** FY-88: the same closing, scrolled in different times; the glass's own rest beside each picture. */
    private fun backAfter(name: String, ms: Long) {
        width = 411
        mount(still = true)
        compose.onNodeWithTag("playlist-track-list").performTouchInput { swipeUp(durationMillis = ms) }
        compose.waitForIdle(); compose.mainClock.advanceTimeBy(1_000)
        shot(name)
        println("RECHECK $name rest=${dev.antigravity.fluidengine.ui.fluid.FluidGlassContainerDiagnostics.lastRest}")
    }
    @Test fun theBackGlassAfter40() = backAfter("indietro-40", 40)
    @Test fun theBackGlassAfter200() = backAfter("indietro-200", 200)
    @Test fun theBackGlassAfter800() = backAfter("indietro-800", 800)

    /** For the eye, finding 11: two answers together, then two answers [apart] ms from each other. */
    private fun lateButtons(name: String, apart: Int) {
        width = 480; language = "en"; canDownload = false; watch = null
        mount()
        compose.mainClock.autoAdvance = false
        shot("$name-000")
        compose.runOnUiThread { canDownload = true; if (apart == 0) watch = false }
        for (t in 40..800 step 40) {
            if (t == apart) compose.runOnUiThread { watch = false }
            compose.mainClock.advanceTimeBy(40)
            shot("$name-%03d".format(t))
        }
    }
    // The download is what the watch depends on: without it there is none.
    @Test fun twoAnswersTogether() = lateButtons("insieme", 0)
    @Test fun twoAnswersCloseToEachOther() = lateButtons("vicine", 120)

    /** The closed bar changed by something else while the page moves, with reduced motion: the back button's glass (FY-88). */
    @Test fun musicPausesWhileThePageMovesWithReducedMotion() {
        width = 411; playing = true
        mount(still = true)
        val list = compose.onNodeWithTag("playlist-track-list")
        list.performTouchInput { swipeUp(durationMillis = 400) }
        compose.waitForIdle(); shot("pausa-scorrendo-0")
        compose.mainClock.autoAdvance = false
        list.performTouchInput { down(Offset(center.x, bottom - 40f)); moveBy(Offset(0f, -viewConfiguration.touchSlop)) }
        repeat(30) { n ->
            list.performTouchInput { moveBy(Offset(0f, -8 * px)) }
            if (n == 8) compose.runOnUiThread { playing = false }
            compose.mainClock.advanceTimeBy(16)
        }
        shot("pausa-scorrendo-1")
        list.performTouchInput { up() }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle(); compose.mainClock.advanceTimeBy(1_000); shot("pausa-scorrendo-2")
    }

    /** With reduced motion the bar keeps the open set over the closed header while the page moves: is it read there? */
    @Test fun theHeldSetOverTheClosedHeader() {
        val file = java.io.File(context.cacheDir, "scura.png")
        val bitmap = android.graphics.Bitmap.createBitmap(320, 320, android.graphics.Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(0xFF1A1030.toInt())
        file.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        coil.Coil.setImageLoader(coil.ImageLoader.Builder(context).dispatcher(kotlinx.coroutines.Dispatchers.Unconfined).allowHardware(false).build())
        cover = file.toURI().toString(); width = 411
        mount(still = true)
        compose.waitForIdle(); shot("tenuta-0-aperta")
        val list = compose.onNodeWithTag("playlist-track-list")
        list.performTouchInput { down(Offset(center.x, bottom - 20f)); moveBy(Offset(0f, -viewConfiguration.touchSlop)); moveBy(Offset(0f, -500 * px)) }
        compose.mainClock.advanceTimeBy(500); shot("tenuta-1-dito")
        println("RECHECK held share=${all(R.string.copy_link).size} search=${all(R.string.search_in_tracks).size} play=${all(R.string.play).size}")
        list.performTouchInput { advanceEventTime(400); up() }
        compose.waitForIdle(); shot("tenuta-2-lasciata")
        println("RECHECK let go share=${all(R.string.copy_link).size} search=${all(R.string.search_in_tracks).size} play=${all(R.string.play).size}")
    }
}
