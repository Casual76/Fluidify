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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.account.AccountState
import dev.antigravity.fluidengine.ui.fluid.FluidGlassPreference
import dev.antigravity.fluidengine.ui.fluid.FluidSliderRow
import dev.antigravity.fluidengine.ui.fluid.FluidToggleRow
import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasBackdrop
import dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasIsGlass
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassPreference
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.lelonio.square.captureForPixels
import dev.lelonio.square.ui.FluidifyTrace
import dev.lelonio.square.ui.Oklch
import dev.lelonio.square.ui.RecompositionMark
import dev.lelonio.square.ui.theme.SquareTheme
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
    }

    // Uniform covers survive the blur. Use the actual veil and a fresh accent for each cover.
    private val covers = listOf(
        Color(0xFFFF93C5), Color(0xFFFFF8E8), Color(0xFF090D27),
        Color(0xFF004DFF), Color(0xFF00FF78), Color(0xFF808080),
    )

    @Composable
    private fun Page(sample: Sample, content: @Composable () -> Unit) {
        SquareTheme(seed = sample.cover, darkTheme = sample.dark, amoled = sample.black, systemBars = false) {
            MaterialTheme(colorScheme = settingsColors()) {
                val ground = rememberGlassBackdrop()
                Box(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxSize().glassBackdropSource(ground).background(sample.cover)
                        .background(Brush.verticalGradient(*veilStops(!sample.dark, sample.black))))
                    CompositionLocalProvider(
                        LocalFluidCanvasBackdrop provides ground,
                        LocalFluidGlassPreference provides sample.preference,
                        content = content,
                    )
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
                            for ((_, veil) in veilStops(!sample.dark, sample.black)) {
                                val page = veil.compositeOver(sample.cover)
                                for (panel in listOf(tint.overlay.compositeOver(page), tint.fallback)) {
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
            fun measure(name: String, xs: IntRange, ys: IntRange, backgroundX: Int = 310) {
                val contrast = ys.maxOf { y ->
                    val background = pixel(backgroundX, y)
                    xs.maxOf { x -> Oklch.contrast(pixel(x, y), background) }
                }
                minima[name] = minOf(minima[name] ?: Float.MAX_VALUE, contrast)
            }
            try {
                measure("title pixels", 74..190, 96..125)
                measure("subtitle pixels", 74..162, 144..164)
                measure("Pampa subtitle", 190..410, 866..889, 552)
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
        for (name in listOf("title", "subtitle", "accent", "error", "button", "title pixels", "subtitle pixels", "Pampa subtitle")) {
            assertTrue("$name: $minima", minima.getValue(name) >= 4.5f)
        }
        for (name in listOf("avatar", "chevron", "check", "switch on", "slider")) {
            assertTrue("$name: $minima", minima.getValue(name) >= 3f)
        }
        // The engine deliberately draws fine separators and muted tracks. Check that they
        // survive rendering, without treating them as text or claiming 3:1 for these marks.
        for (name in listOf("divider", "switch off track", "slider track")) {
            assertTrue("$name: $minima", minima.getValue(name) > 1f)
        }
    }

    @Test fun openingAndScrollingGlassGroupsCostsNoExtraRowCompositions() {
        val glass = mutableStateOf<Boolean?>(null)
        FluidifyTrace.resetCounts()
        compose.setContent {
            Page(Sample(Theme.Light, covers.first(), 1f)) {
                glass.value?.let { enabled ->
                    key(enabled) {
                        RecompositionMark("page-$enabled")
                        LazyColumn(Modifier.testTag("settings")) {
                            items(24, key = { it }) { index ->
                                val rows: @Composable ColumnScope.() -> Unit = {
                                    RecompositionMark("rows-$enabled-$index")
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
            val opened = FluidifyTrace.count("rows-$enabled-0")
            for (index in listOf(1, 2, 6, 12, 20, 0)) compose.onNodeWithTag("settings").performScrollToIndex(index)
            compose.waitForIdle()
            val rowRuns = (0..23).sumOf { FluidifyTrace.count("rows-$enabled-$it") }
            assertTrue(opened > 0 && rowRuns > opened)
            return listOf(opened, FluidifyTrace.count("page-$enabled"), rowRuns)
        }
        val before = counts(false)
        val after = counts(true)
        println("SettingsGlass: first group, page, total group contents, opaque=$before glass=$after")
        assertTrue("$before -> $after", after.zip(before).all { (now, old) -> now <= old })
        assertEquals(1, after[1])
    }
}
