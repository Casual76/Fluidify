package dev.lelonio.square.ui.settings

import android.app.Application
import android.graphics.BitmapFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.account.AccountState
import dev.antigravity.fluidengine.diagnostics.FluidDiagnosticsConfig
import dev.antigravity.fluidengine.diagnostics.FluidDiagnosticsTags
import dev.antigravity.fluidengine.diagnostics.testing.FluidDiagnosticsTesting
import dev.antigravity.fluidengine.foundation.EngineConfig
import dev.antigravity.fluidengine.foundation.lab.FluidExperimentRequirement
import dev.antigravity.fluidengine.foundation.lab.FluidLab
import dev.antigravity.fluidengine.foundation.lab.FluidLabStore
import dev.antigravity.fluidengine.ui.fluid.FluidGlassPreference
import dev.antigravity.fluidengine.ui.fluid.FluidSliderRow
import dev.antigravity.fluidengine.ui.fluid.FluidSystemContrast
import dev.antigravity.fluidengine.ui.fluid.FluidToggleRow
import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasBackdrop
import dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasIsGlass
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassPreference
import dev.antigravity.fluidengine.ui.fluid.LocalFluidReduceTransparency
import dev.antigravity.fluidengine.ui.fluid.LocalFluidSystemContrast
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.lab.FluidLabTags
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.lelonio.square.FluidifyExperiments
import dev.lelonio.square.R
import dev.lelonio.square.captureForPixels
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.HistoryArchiveEntry
import dev.lelonio.square.data.HistorySession
import dev.lelonio.square.data.ListeningEvent
import dev.lelonio.square.ui.Oklch
import dev.lelonio.square.ui.library.history.ListeningHistoryPage
import dev.lelonio.square.ui.library.history.ListeningHistoryPhase
import dev.lelonio.square.ui.library.history.ListeningHistoryRequest
import dev.lelonio.square.ui.library.history.ListeningHistoryState
import dev.lelonio.square.ui.theme.LocalPageTone
import dev.lelonio.square.ui.theme.PictureTone
import dev.lelonio.square.ui.theme.SquareTheme
import dev.lelonio.square.ui.theme.veilFloor
import dev.lelonio.square.ui.veilStops
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [35], qualifiers = "it-rIT-w360dp-h800dp-xhdpi")
class SettingsGlassTest {
    @get:Rule val compose = createComposeRule()

    private enum class Theme { Light, Dark, Black }
    private data class Sample(val theme: Theme, val cover: Color, val clarity: Float) {
        val dark get() = theme != Theme.Light
        val black get() = theme == Theme.Black
        val preference get() = FluidGlassPreference.fromClarity(clarity)

        /** The page the app makes of this cover: the veil is as dense as the cover asks for. */
        val tone get() = PictureTone(cover, cover)
        val veil get() = veilStops(!dark, black, veilFloor(!dark, tone))
    }

    // Uniform covers survive the blur. Use the actual veil and a fresh accent for each cover.
    private val covers = listOf(
        Color(0xFFFF93C5), Color(0xFFFFF8E8), Color(0xFF090D27),
        Color(0xFF004DFF), Color(0xFF00FF78), Color(0xFF808080),
    )

    @Composable
    private fun Page(
        sample: Sample,
        contrast: Float = FluidSystemContrast.Standard,
        content: @Composable () -> Unit,
    ) {
        CompositionLocalProvider(LocalPageTone provides sample.tone) {
        SquareTheme(seed = sample.cover, darkTheme = sample.dark, amoled = sample.black, systemBars = false) {
            val ground = rememberGlassBackdrop()
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().glassBackdropSource(ground).background(sample.cover)
                    .background(Brush.verticalGradient(*sample.veil)))
                CompositionLocalProvider(
                    LocalFluidCanvasBackdrop provides ground,
                    LocalFluidGlassPreference provides sample.preference,
                    LocalFluidSystemContrast provides contrast,
                ) {
                    MaterialTheme(colorScheme = settingsColors()) {
                        Box(Modifier.fillMaxSize().settingsPageWash()) { content() }
                    }
                }
            }
        }
        }
    }

    @Test fun groupedRowsOverArtwork() {
        val samples = Theme.entries.flatMap { theme ->
            covers.flatMap { cover -> listOf(0f, 0.5f, 1f).map { Sample(theme, cover, it) } }
        }
        val current = mutableStateOf(samples.first())
        val output = File("build/settings-glass").apply { mkdirs() }
        val minima = mutableMapOf<String, Float>()
        // The smallest line there is, on the glass over a dark page: the pages' own ink there too, as decided on 22/12
        // (N-12), and over the lightest covers the new glass leaves it a hair under.
        val small = mutableMapOf<Theme, Float>()
        fun checkInk(name: String, ink: Color, background: Color) {
            val contrast = Oklch.contrast(ink.compositeOver(background), background)
            minima[name] = minOf(minima[name] ?: Float.MAX_VALUE, contrast)
        }
        compose.setContent {
            val sample = current.value
            key(sample) {
                Page(sample) {
                    Column(Modifier.padding(20.dp)) {
                        Section(null) {
                            check(LocalFluidCanvasIsGlass.current)
                            check(LocalFluidGlassPreference.current == sample.preference)
                            val colors = MaterialTheme.colorScheme
                            val tint = GlassDefaults.contentTint()
                            // Classic and the opaque fallback. Liquid optics need a device.
                            for ((_, veil) in sample.veil) {
                                val page = veil.compositeOver(sample.cover)
                                for (panel in listOf(tint.overlay.compositeOver(page), tint.fallback)) {
                                    val title = colors.onSurface.compositeOver(panel)
                                    val subtitle = colors.onSurfaceVariant.compositeOver(panel)
                                    check(Oklch.distance(title, subtitle) >= 0.02f &&
                                        Oklch.contrast(title, panel) > Oklch.contrast(subtitle, panel)) {
                                        "Indistinguishable title and subtitle: $sample on $panel"
                                    }
                                    checkInk("title", colors.onSurface, panel)
                                    checkInk("subtitle", colors.onSurfaceVariant, panel)
                                    checkInk("accent", colors.primary, panel)
                                    checkInk("error", colors.error, panel)
                                    checkInk("button", colors.onPrimary, colors.primary)
                                }
                            }
                            FluidListRow("Account", "Spotify", onClick = {})
                            FluidListDivider()
                            ChoiceRow("Italiano", true) {}
                            FluidListDivider()
                            FluidToggleRow("Canvas", true, {})
                            FluidListDivider()
                            FluidToggleRow("Download", false, {})
                            FluidListDivider()
                            FluidSliderRow("Vetro", sample.preference, {}, valueRange = 0f..FluidGlassPreference.Default)
                        }
                        Section(null) { StoreAccountRow(GlassStoreAvailability.Installed, AccountState.SignedOut) {} }
                    }
                }
            }
        }
        samples.forEachIndexed { index, sample ->
            compose.runOnIdle { current.value = sample }
            val file = File(output, "${sample.theme}-$index.png")
            compose.onRoot().captureForPixels(file.path)
            val bitmap = BitmapFactory.decodeFile(file.path)
            // Fixed 360 dp / xhdpi layout. Compare solid strokes against the empty part of the
            // same scanline so changes to the wash do not count as a change of ink.
            fun pixel(x: Int, y: Int) = Color(bitmap.getPixel(x, y))
            fun measure(name: String, xs: IntRange, ys: IntRange, backgroundX: Int = 310): Float {
                val contrast = ys.maxOf { y ->
                    val background = pixel(backgroundX, y)
                    xs.maxOf { x -> Oklch.contrast(pixel(x, y), background) }
                }
                minima[name] = minOf(minima[name] ?: Float.MAX_VALUE, contrast)
                return contrast
            }
            try {
                val title = measure("title pixels", 74..190, 96..125)
                val subtitle = measure("subtitle pixels", 74..162, 144..164)
                assertTrue("$sample: title=$title subtitle=$subtitle", title > subtitle)
                val line = measure("Pampa subtitle", 190..410, 866..889, 552)
                small[sample.theme] = minOf(small[sample.theme] ?: Float.MAX_VALUE, line)
                measure("avatar", 98..126, 840..872, 92)
                measure("chevron", 622..636, 120..144)
                measure("check", 610..638, 249..270)
                measure("switch on", 530..541, 370..379)
                measure("switch off track", 620..628, 482..490)
                if (sample.clarity > 0f) measure("slider", 195..205, 670..674, 65)
                if (sample.clarity < 1f) measure("slider track", 485..495, 670..674, 65)
                checkInk("divider", pixel(310, 204), pixel(310, 202))
            } finally {
                bitmap.recycle()
            }
        }
        println("SettingsGlass: ${samples.size} captures, minimum contrast $minima")
        for (name in listOf("title", "subtitle", "accent", "error", "button", "title pixels", "subtitle pixels")) {
            assertTrue("$name: $minima", minima.getValue(name) >= 4.5f)
        }
        for ((theme, line) in small) assertTrue("$theme: $small", line >= if (theme == Theme.Dark) 4.3f else 4.5f)
        for (name in listOf("avatar", "chevron", "check", "switch on", "slider")) {
            assertTrue("$name: $minima", minima.getValue(name) >= 3f)
        }
        // The engine deliberately draws fine separators and muted tracks. Check that they
        // survive rendering, without treating them as text or claiming 3:1 for these marks.
        for (name in listOf("divider", "switch off track", "slider track")) {
            assertTrue("$name: $minima", minima.getValue(name) >= 1.1f)
        }
    }

    /** N-12: these pages write in the ink of all the others, and leave it only where it would not be read. */
    @Test fun theQuietInkIsTheOneOfTheOtherPages() {
        val sample = mutableStateOf(Sample(Theme.Light, covers.first(), 0f))
        var here = Color.Unspecified
        var elsewhere = Color.Unspecified
        compose.setContent {
            CompositionLocalProvider(LocalPageTone provides sample.value.tone) {
                SquareTheme(seed = sample.value.cover, darkTheme = sample.value.dark, amoled = sample.value.black, systemBars = false) {
                    elsewhere = MaterialTheme.colorScheme.onSurfaceVariant
                    here = settingsColors().onSurfaceVariant
                }
            }
        }
        for (theme in Theme.entries) for (cover in covers) {
            compose.runOnIdle { sample.value = Sample(theme, cover, 0f) }
            compose.waitForIdle()
            assertEquals("${sample.value}", elsewhere, here)
        }
    }

    @Test fun sectionHeaderAndFootnoteReadOnThePageEvenWhenOnlyTheGlassGetsDenser() {
        val sample = mutableStateOf(Sample(Theme.Dark, covers[1], 0f))
        val contrast = mutableStateOf(FluidSystemContrast.Medium)
        compose.setContent {
            Page(sample.value, contrast.value) {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 90.dp)) {
                    Section("TEMA", "Nota sulla pagina") { InfoRow("App", "Fluidify") }
                }
            }
        }
        val output = File("build/settings-glass/captions").apply { mkdirs() }
        var weakest = Float.MAX_VALUE
        for (theme in Theme.entries) for ((index, cover) in covers.withIndex()) {
            for (level in listOf(FluidSystemContrast.Standard, FluidSystemContrast.Medium)) {
                compose.runOnIdle {
                    sample.value = Sample(theme, cover, 0f)
                    contrast.value = level
                }
                val file = File(output, "$theme-$index-$level.png")
                compose.onRoot().captureForPixels(file.path)
                val image = BitmapFactory.decodeFile(file.path)
                try {
                    // Both labels are short. The right edge of the same line is bare artwork.
                    for (text in listOf("TEMA", "Nota sulla pagina")) {
                        val bounds = compose.onNodeWithText(text).fetchSemanticsNode().boundsInRoot
                        val ratio = (bounds.top.toInt() until bounds.bottom.toInt()).maxOf { y ->
                            val page = Color(image.getPixel(image.width - 30, y))
                            (bounds.left.toInt() until image.width / 2).maxOf { x ->
                                Oklch.contrast(Color(image.getPixel(x, y)), page)
                            }
                        }
                        assertTrue("${file.name} $text: $ratio", ratio >= 4.5f)
                        weakest = minOf(weakest, ratio)
                        if (theme == Theme.Dark && index == 1 && level == FluidSystemContrast.Medium) {
                            println("SettingsGlass: dark, cream, medium contrast, $text: $ratio")
                        }
                    }
                } finally {
                    image.recycle()
                }
            }
        }
        println("SettingsGlass: weakest page caption $weakest")
    }

    private enum class Surface { Settings, Data, History }

    @Test fun labDiagnosticsAndHistoryUseTheFilmOnlyWithACanvasAndTransparencyEnabled() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val diagnostics = FluidDiagnosticsTesting.create(context, FluidDiagnosticsConfig("Fluidify"))
        val experiment = FluidifyExperiments.soloist(
            runtimePresent = { true },
            arm64 = FluidExperimentRequirement.arm64 { listOf("arm64-v8a") },
        )
        val lab = FluidLab(listOf(experiment), FluidLabStore.inMemory())
        val cover = covers.first()
        val theme = mutableStateOf(Theme.Light)
        val canvas = mutableStateOf(false)
        val reduced = mutableStateOf(false)
        val surface = mutableStateOf(Surface.Settings)
        val history = ListeningHistoryState(
            request = ListeningHistoryRequest(HistorySession(), "", 0, 0),
            phase = ListeningHistoryPhase.READY,
            entries = listOf(HistoryArchiveEntry(ListeningEvent("1", CatalogTrack("spotify:track:1", "Song", "Artist"), 1000), 1000)),
        )
        val output = File("build/settings-glass/groups").apply { mkdirs() }
        var fill = Color.Unspecified
        compose.setContent {
            SquareTheme(cover, darkTheme = theme.value != Theme.Light, amoled = theme.value == Theme.Black, systemBars = false) {
                val ground = rememberGlassBackdrop()
                val solid = MaterialTheme.colorScheme.surfaceContainerLow
                val film = GlassDefaults.contentTint().overlay
                fill = if (canvas.value && !reduced.value) film else solid
                check(solid.alpha == 1f && film.alpha > 0f && film.alpha < 1f)
                check(Oklch.distance(solid, film.compositeOver(cover)) > 0.02f)
                Box(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxSize().glassBackdropSource(ground).background(cover))
                    CompositionLocalProvider(
                        LocalFluidCanvasBackdrop provides ground.takeIf { canvas.value },
                        LocalFluidReduceTransparency provides reduced.value,
                    ) {
                        when (surface.value) {
                            Surface.Data -> SettingsDiagnosticsPage(diagnostics) {}
                            Surface.History -> ListeningHistoryPage(history, {}, {}, {}, {})
                            Surface.Settings -> MaterialTheme(colorScheme = settingsColors()) {
                                Column(Modifier.padding(20.dp)) {
                                    SettingsExperiments(lab) {}
                                    SettingsDiagnosticsGroup(diagnostics) {}
                                }
                            }
                        }
                    }
                }
            }
        }
        val backgrounds = listOf(false to false, true to false, true to true)
        for (mode in Theme.entries) for ((withCanvas, reduce) in backgrounds) for (screen in Surface.entries) {
            compose.runOnIdle {
                theme.value = mode
                canvas.value = withCanvas
                reduced.value = reduce
                surface.value = screen
            }
            val rows = when (screen) {
                Surface.Data -> listOf(
                    compose.onNodeWithText(context.getString(R.string.component_diag_crashes)),
                    compose.onNodeWithText(context.getString(R.string.component_diag_private)),
                )
                Surface.History -> listOf(compose.onNodeWithText("Song"))
                Surface.Settings -> listOf(
                    compose.onNodeWithTag(FluidLabTags.Section),
                    compose.onNodeWithTag(FluidDiagnosticsTags.Toggle),
                    compose.onNodeWithTag(FluidDiagnosticsTags.DataRow),
                )
            }
            val file = File(output, "$screen-$mode-canvas-$withCanvas-reduced-$reduce.png")
            compose.onRoot().captureForPixels(file.path)
            val bitmap = BitmapFactory.decodeFile(file.path)
            try {
                for (row in rows) {
                    // Inside the group's left margin, 8 dp beyond the page's 20 dp inset.
                    val y = row.fetchSemanticsNode().boundsInRoot.center.y.toInt()
                    val actual = Color(bitmap.getPixel(56, y))
                    val expected = fill.compositeOver(Color(bitmap.getPixel(8, y)))
                    assertTrue("${file.name} y=$y: $actual vs $expected", Oklch.distance(actual, expected) < 0.01f)
                }
            } finally {
                bitmap.recycle()
            }
        }
        compose.runOnIdle { surface.value = Surface.Settings }
        val note = compose.onNodeWithText(context.getString(R.string.lab_section_footnote))
        note.assertExists()
        compose.runOnIdle {
            lab.applyRemote(EngineConfig(flags = mapOf("experiment.soloist.hidden" to true), fetchedAtEpochMillis = 1))
        }
        compose.onNodeWithTag(FluidLabTags.Section).assertDoesNotExist()
        note.assertDoesNotExist()
    }

    @Test fun watchErrorsOpenOnThePageOutsideTheUpdateGlass() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        compose.setContent {
            Page(Sample(Theme.Dark, covers.first(), 1f)) {
                Column {
                    WatchUpdateGroup(allowInstall = true, installForm = {
                        check(!LocalFluidCanvasIsGlass.current)
                        check(LocalFluidCanvasBackdrop.current != null)
                        WatchInstallField("", {}, R.string.watch_install_address, R.string.watch_install_not_found)
                        WatchInstallField("", {}, R.string.watch_install_code, R.string.salto_watch_code_invalid)
                    }) { open ->
                        check(LocalFluidCanvasIsGlass.current)
                        InfoRow("App", "Fluidify")
                        if (open != null) ActionRow("Install", false, open)
                    }
                }
            }
        }
        compose.onNodeWithText("Install").performClick().assertDoesNotExist()
        for (message in listOf(R.string.watch_install_not_found, R.string.salto_watch_code_invalid)) {
            compose.onNodeWithText(context.getString(message), useUnmergedTree = true).assertExists()
        }
    }

    @Test fun openingAndScrollingGlassGroupsCostsNoExtraRowCompositions() {
        val glass = mutableStateOf<Boolean?>(null)
        // Local counters also run in release, where the app turns off FluidifyTrace.
        val pageRuns = IntArray(2)
        val groupRuns = Array(2) { IntArray(24) }
        compose.setContent {
            Page(Sample(Theme.Light, covers.first(), 1f)) {
                glass.value?.let { enabled ->
                    key(enabled) {
                        val variant = if (enabled) 1 else 0
                        SideEffect { pageRuns[variant]++ }
                        LazyColumn(Modifier.testTag("settings")) {
                            items(24, key = { it }) { index ->
                                val rows: @Composable ColumnScope.() -> Unit = {
                                    SideEffect { groupRuns[variant][index]++ }
                                    check(LocalFluidCanvasIsGlass.current == enabled)
                                    FluidListRow("Account $index", "Spotify", onClick = {})
                                    FluidListDivider()
                                    ChoiceRow("Italiano", true) {}
                                }
                                if (enabled) Section(null, content = rows)
                                else Column(Modifier.padding(vertical = 10.dp)) { FluidListGroup(content = rows) }
                            }
                        }
                    }
                }
            }
        }
        fun counts(enabled: Boolean): List<Int> {
            compose.runOnIdle { glass.value = enabled }
            compose.waitForIdle()
            val variant = if (enabled) 1 else 0
            val opened = groupRuns[variant][0]
            for (index in listOf(1, 2, 6, 12, 20, 0)) compose.onNodeWithTag("settings").performScrollToIndex(index)
            compose.waitForIdle()
            val rowRuns = groupRuns[variant].sum()
            assertTrue(opened > 0 && rowRuns > opened)
            return listOf(opened, pageRuns[variant], rowRuns)
        }
        val before = counts(false)
        val after = counts(true)
        println("SettingsGlass: first group, page, total group contents, opaque=$before glass=$after")
        assertTrue("$before -> $after", after.zip(before).all { (now, old) -> now <= old })
        assertEquals(1, after[1])
    }
}
