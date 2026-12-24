// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.home

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.Image
import android.media.ImageReader
import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasBackdrop
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.data.SearchItem
import dev.lelonio.square.ui.MainViewModel
import dev.lelonio.square.ui.Oklch
import dev.lelonio.square.ui.SquareAppPlayerTest
import dev.lelonio.square.ui.theme.SquareTheme
import dev.lelonio.square.ui.theme.pageFloor
import java.io.File
import java.time.Duration
import java.util.Queue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

/**
 * The bar of Home over the releases that go by under it (D1): the app's name is the engine's title, which turns light or
 * dark with what is behind it, as on every other page. Written in its own ink by the page it was at 2.2 on a black cover
 * by day and on a white one by night.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = SquareApplication::class, qualifiers = "it-rIT-w412dp-h915dp-mdpi",
    instrumentedPackages = ["dev.antigravity.fluidengine.ui.glass.field"],
    shadows = [SquareAppPlayerTest.NoStartup::class, HomeBarTest.OneReading::class])
class HomeBarTest {
    @get:Rule val compose = createComposeRule()

    @Test fun itsNameIsReadOnABlackCoverByDay() = read(dark = false, cover = Color.Black)
    @Test fun andOnAWhiteOneByNight() = read(dark = true, cover = Color.White)

    private fun read(dark: Boolean, cover: Color) {
        page(dark, cover)
        settle()
        val disc = compose.onNodeWithTag("home-brand").fetchSemanticsNode().boundsInRoot
        val rest = name(docked = false)
        assertTrue("beside its disc at rest: ${rest.left}, $disc", rest.left in disc.left + 44f..disc.left + 70f)
        // Until a cover is behind the whole of the bar.
        val list = compose.onAllNodes(hasScrollToNodeAction()).onFirst()
        list.performTouchInput { down(Offset(200f, 700f)); moveBy(Offset(0f, -viewConfiguration.touchSlop)); repeat(60) { moveBy(Offset(0f, -5f)) }; up() }
        compose.waitForIdle()
        settle()
        val now = name(docked = true)
        val ground = picture().let { shot -> Color(shot.getPixel(now.right.toInt() + 6, now.middle.toInt())) }
        assertTrue("the cover is behind it: $ground", Oklch.contrast(ground, cover) < 4f)
        val contrast = Oklch.contrast(now.ink, ground)
        assertTrue("$contrast:1, ${now.ink} on $ground", contrast >= 4.5f)
        assertEquals("in the middle of the bar", 206f, (now.left + now.right) / 2, 3f)
        assertTrue("its disc is of the page, and gone with it",
            compose.onAllNodes(hasTestTag("home-brand")).fetchSemanticsNodes().none { it.boundsInRoot.height > 0f })
    }

    private class Name(val left: Float, val right: Float, val middle: Float, val ink: Color)

    /** The word as it is drawn: the engine has one in the page and one in the bar, and shows one of them. */
    private fun name(docked: Boolean): Name {
        val shot = picture()
        val style = compose.onAllNodes(hasText("Fluidify"), useUnmergedTree = true).fetchSemanticsNodes()
            .minBy { it.size.width }.let { node -> mutableListOf<TextLayoutResult>().also { node.config.getOrNull(SemanticsActions.GetTextLayoutResult)!!.action!!.invoke(it) }.first() }
        val ink = style.layoutInput.style.color
        fun like(x: Int, y: Int) = Color(shot.getPixel(x, y)).let { Oklch.contrast(it, ink) < 1.12f }
        // Only where nothing else is in that ink: the header's line at rest, the bar once the page has gone.
        val rows = if (docked) 12..34 else compose.onNodeWithTag("home-brand").fetchSemanticsNode().boundsInRoot.let { it.top.toInt() + 6..it.bottom.toInt() - 6 }
        val from = if (docked) 150 else 65
        val columns = (from..262).filter { x -> rows.any { y -> like(x, y) } }
        // In the bar over a cover of its own ink there would be no word to find.
        assertTrue("no word in $ink", columns.isNotEmpty())
        return Name(columns.first().toFloat(), columns.last().toFloat(), (rows.first + rows.last) / 2f, ink)
    }

    private fun page(dark: Boolean, colour: Color) {
        val app = ApplicationProvider.getApplicationContext<SquareApplication>()
        coil.Coil.setImageLoader(coil.ImageLoader.Builder(app).dispatcher(kotlinx.coroutines.Dispatchers.Unconfined)
            .fetcherDispatcher(kotlinx.coroutines.Dispatchers.Unconfined).decoderDispatcher(kotlinx.coroutines.Dispatchers.Unconfined)
            .transformationDispatcher(kotlinx.coroutines.Dispatchers.Unconfined).build())
        val file = File(app.cacheDir, "bar.png")
        Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888).apply { eraseColor(if (colour == Color.Black) android.graphics.Color.BLACK else android.graphics.Color.WHITE) }
            .compress(Bitmap.CompressFormat.PNG, 100, file.outputStream())
        compose.setContent {
            SquareTheme(darkTheme = dark, amoled = false, systemBars = false) {
                val ground = rememberGlassBackdrop()
                CompositionLocalProvider(LocalGlassBackdrop provides rememberGlassBackdrop(), LocalFluidCanvasBackdrop provides ground,
                    LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                    Box(Modifier.fillMaxSize()) {
                        Box(Modifier.fillMaxSize().glassBackdropSource(ground).background(pageFloor))
                        HomeScreen(state = MainViewModel.UiState.Ready("Prova", emptyList()), contentPadding = PaddingValues(), ground = ground,
                            onLogIn = {}, onRetry = {}, onOpenPlaylist = {}, playlistOrder = emptyList(), recent = emptyList(),
                            onPlayRecent = { _, _ -> }, onPlayFeed = { _, _, _ -> }, onOpenItem = {}, onOpenSettings = {},
                            feed = MainViewModel.FeedState(newReleases = List(6) { SearchItem("spotify:album:$it", "Disco", "Banda", file.toURI().toString()) }))
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------ the engine's probe, in a test

    /** The engine reads what is behind the bar off an `ImageReader`, on a thread of its own. Here the test does. */
    private fun settle() = repeat(6) {
        compose.mainClock.advanceTimeBy(200)
        picture()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(120))
        Thread.sleep(25)
        val type = Class.forName(READER)
        fun field(name: String) = type.getDeclaredField(name).apply { isAccessible = true }
        fun method(name: String, first: Class<*>? = null) = type.declaredMethods
            .first { it.name == name && (first == null || it.parameterTypes.firstOrNull() == first) }.apply { isAccessible = true }
        for (reader in (field("readers").get(null) as Map<*, *>).values.toList()) {
            val asked = field("pending").get(reader) as Queue<*>
            while (asked.isNotEmpty()) {
                val image = (field("reader").get(reader) as ImageReader).acquireNextImage() ?: break
                val batch = asked.poll()!!
                val mask = batch.javaClass.getDeclaredField("mask").apply { isAccessible = true }.getLong(batch)
                val stats = method("read", Image::class.java).invoke(reader, image, mask)
                image.close()
                method("deliver").invoke(reader, batch, stats)
            }
        }
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(60))
        compose.waitForIdle()
    }

    /** Robolectric's reader gives the same image over and over, and the engine's thread went on taking it for ever. */
    @Implements(className = READER, isInAndroidSdk = false)
    class OneReading { @Implementation fun drain(source: ImageReader) = Unit }

    @OptIn(ExperimentalRoborazziApi::class)
    private fun picture(): Bitmap {
        val keys = listOf("roborazzi.test.record" to "true", "robolectric.pixelCopyRenderMode" to "hardware")
        val was = keys.map { (key, _) -> System.getProperty(key) }
        keys.forEach { (key, value) -> System.setProperty(key, value) }
        try {
            val file = File("build/home-bar.png").apply { parentFile?.mkdirs() }
            // What a page records of itself for its glass is one picture behind: the first is thrown away.
            repeat(2) { captureScreenRoboImage(file.path, RoborazziOptions(taskType = RoborazziTaskType.Record)) }
            return BitmapFactory.decodeFile(file.path)
        } finally {
            keys.zip(was).forEach { (key, old) -> old?.let { System.setProperty(key.first, it) } ?: System.clearProperty(key.first) }
        }
    }

    private companion object { const val READER = "dev.antigravity.fluidengine.ui.glass.field.GlassProbeWindowReader" }
}
