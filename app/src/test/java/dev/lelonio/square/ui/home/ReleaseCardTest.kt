// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.home

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import coil.Coil
import coil.EventListener
import coil.ImageLoader
import coil.intercept.Interceptor
import coil.request.ImageRequest
import coil.request.ImageResult
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.lelonio.square.data.SearchItem
import dev.lelonio.square.ui.Oklch
import dev.lelonio.square.ui.theme.SquareTheme
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The card of a release: its cover out of focus behind it, and the words in the ink that is read on it. By what is on
 * the screen, on the oldest Android there is, on the last one without a blur of its own and on the newest.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [26, 30, 36], application = Application::class, qualifiers = "it-rIT-w412dp-h915dp-xhdpi")
class ReleaseCardTest {
    @get:Rule val compose = createComposeRule()
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    /** The covers put out of focus, one by one. */
    private val blurred = AtomicInteger()
    /** Held back until it is completed: only the cover behind, and not the sharp one on it. */
    private val arrived = CompletableDeferred<Unit>()

    @After fun loader() = Coil.reset()

    private fun load(late: Boolean = false) = Coil.setImageLoader(ImageLoader.Builder(context).components {
        if (late) add(object : Interceptor {
            override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
                if (chain.request.transformations.isNotEmpty()) arrived.await()
                return chain.proceed(chain.request)
            }
        })
    }.eventListener(object : EventListener {
        override fun transformStart(request: ImageRequest, input: Bitmap) { blurred.incrementAndGet() }
    }).build())

    /** A cover of its own for every test: what has been softened once is kept. */
    private fun cover(draw: Canvas.() -> Unit): String {
        val file = File.createTempFile("cover", ".png", context.cacheDir)
        val bitmap = Bitmap.createBitmap(640, 640, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).draw()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return file.toURI().toString()
    }
    private fun plain(colour: Int) = cover { drawColor(colour) }
    private fun paint(colour: Int) = Paint().apply { color = colour }

    private fun show(content: @Composable () -> Unit) = compose.setContent {
        SquareTheme(darkTheme = true, amoled = false, systemBars = false) {
            CompositionLocalProvider(LocalGlassBackdrop provides rememberGlassBackdrop(),
                LocalFluidGlassModalHostState provides rememberFluidGlassModalHostState(),
                LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
                Box(Modifier.fillMaxSize().background(Color(0xFF444444))) { content() }
            }
        }
    }

    @Composable private fun Card(url: String?) = FeedCard(SearchItem("spotify:album:a", TITLE, ARTIST, url), { emptyList() }) {}

    /** Until [covers] have been put out of focus, and then for what is drawn of them. */
    private fun settle(covers: Int = 0) {
        compose.waitUntil(15_000) {
            shadowOf(Looper.getMainLooper()).idle()
            blurred.get() >= covers
        }
        repeat(12) {
            Thread.sleep(25)
            shadowOf(Looper.getMainLooper()).idle()
            compose.waitForIdle()
        }
    }

    private fun bounds(words: String): Rect = compose.onNodeWithText(words, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    /** How a line is written: whether its letters are the dark ones, and how well they are read. */
    private data class Line(val dark: Boolean, val contrast: Float)
    private fun line(words: String, shot: Bitmap = picture()): Line {
        val at = bounds(words)
        // Beside the first letter and beside the last: the worse of the two.
        val grounds = listOf(at.left - 5f, at.right + 5f).map { Color(shot.getPixel(it.toInt(), at.center.y.toInt())) }
        val ground = grounds.first()
        var ink = ground
        for (x in at.left.toInt() until at.right.toInt()) for (y in at.top.toInt() until at.bottom.toInt()) {
            val pixel = Color(shot.getPixel(x, y))
            if (Oklch.contrast(pixel, ground) > Oklch.contrast(ink, ground)) ink = pixel
        }
        return Line(Oklch.luminance(ink) < Oklch.luminance(ground), grounds.minOf { Oklch.contrast(ink, it) })
    }

    /** It was the cover read at 24 dp and enlarged: its drawing, and its name, were still there behind the words. */
    @Test fun theCoverBehindIsOutOfFocus() {
        load()
        // Bars of 40 points of 640: 23 dp of the card each.
        val url = cover {
            drawColor(android.graphics.Color.WHITE)
            for (bar in 0 until 640 step 80) drawRect(bar.toFloat(), 0f, bar + 40f, 640f, paint(android.graphics.Color.BLACK))
        }
        show { Card(url) }
        settle(covers = 1)
        val shot = picture()
        val density = context.resources.displayMetrics.density
        // From the side of the card to where the shadow of the sharp cover begins, half way down it.
        val shades = ((20 + 6) * density).toInt().until(((20 + 50) * density).toInt()).map { Color(shot.getPixel(it, (120 * density).toInt())).red }
        assertTrue("the bars are there, from ${shades.min()} to ${shades.max()}", shades.max() - shades.min() < 0.12f)
        assertTrue("and it is their grey: ${shades.average()}", shades.average() in 0.35..0.65)
    }

    /** By the part of the cover that is under them, whatever there is above. */
    @Test fun theWordsAreReadOnThePartOfTheCoverUnderThem() {
        load()
        val white = android.graphics.Color.WHITE
        val black = android.graphics.Color.BLACK
        val covers = listOf(plain(white) to true, plain(0xFFF5D547.toInt()) to true, plain(0xFF1D3FA8.toInt()) to false, plain(black) to false,
            cover { drawColor(black); drawRect(0f, 0f, 640f, 300f, paint(white)) } to false,
            cover { drawColor(white); drawRect(0f, 0f, 640f, 300f, paint(black)) } to true)
        var which by mutableIntStateOf(0)
        show { Card(covers[which].first) }
        covers.forEachIndexed { index, (_, dark) ->
            compose.runOnIdle { which = index }
            settle(covers = index + 1)
            val shot = picture()
            for (words in listOf(TITLE, ARTIST)) {
                val line = line(words, shot)
                assertEquals("cover $index, «$words»", dark, line.dark)
                assertTrue("cover $index, «$words» at ${line.contrast}:1", line.contrast >= 4.5f)
            }
        }
    }

    /**
     * The covers of the review, 39 of them: plain ones, two halves, a chessboard, a light in the dark, a hole in the
     * light and twelve of circles at random (P5). With the blur alone eleven were under 4.5.
     */
    @Test fun theCoversOfTheReviewAreAllRead() {
        val size = 480f
        val covers = linkedMapOf<String, Canvas.() -> Unit>()
        for (colour in listOf(0xFFFFFF, 0, 0x404040, 0x808080, 0xC0C0C0, 0xE01020, 0xFF7A00, 0xFFE600, 0x9BFF00, 0x00A03C, 0x00696E, 0x00E5FF, 0x0030FF,
            0x0A1240, 0x6A00D8, 0xFF00C8, 0xFFB0D0, 0x5A3418)) covers["%06x".format(colour)] = { drawColor(colour or (0xFF shl 24)) }
        fun halves(a: Int, b: Int, over: Boolean) { covers["%06x %06x $over".format(a, b)] = {
            drawColor(a or (0xFF shl 24))
            if (over) drawRect(0f, size / 2, size, size, paint(b or (0xFF shl 24))) else drawRect(size / 2, 0f, size, size, paint(b or (0xFF shl 24)))
        } }
        halves(0xFFFFFF, 0, true); halves(0, 0xFFFFFF, true); halves(0, 0xFFFFFF, false); halves(0xFFE600, 0x0A1240, true); halves(0x0A1240, 0xFFE600, true); halves(0x00E5FF, 0, false)
        covers["a chessboard"] = { for (x in 0..3) for (y in 0..3) drawRect(x * 120f, y * 120f, x * 120f + 120, y * 120f + 120, paint(if ((x + y) % 2 == 0) -1 else 0xFF shl 24)) }
        for ((name, inner, outer) in listOf(Triple("a light", -1, 0xFF shl 24), Triple("a hole", 0xFF shl 24, -1))) covers[name] = {
            drawColor(outer)
            drawPaint(Paint().apply { shader = android.graphics.RadialGradient(240f, 330f, 200f, inner, outer, android.graphics.Shader.TileMode.CLAMP) })
        }
        val random = java.util.Random(7)
        for (index in 1..12) {
            val circles = List(26) { Triple(random.nextFloat() * size, random.nextFloat() * size, 30 + random.nextFloat() * 130) to (random.nextInt(0x1000000) or (0xFF shl 24)) }
            covers["circles $index"] = { drawColor(circles[0].second); for ((at, colour) in circles) drawCircle(at.first, at.second, at.third, paint(colour)) }
        }
        assertEquals(39, covers.size)
        // The card of a phone, and where its words are when the name takes one line and when it takes two.
        val card = androidx.compose.ui.unit.IntSize(372, 327)
        for ((name, draw) in covers) {
            val whole = Bitmap.createBitmap(480, 480, Bitmap.Config.ARGB_8888).also { Canvas(it).draw() }
            val small = Bitmap.createScaledBitmap(whole, dev.lelonio.square.ui.components.CoverBlurSide, dev.lelonio.square.ui.components.CoverBlurSide, true)
            val soft = runBlocking { dev.lelonio.square.ui.components.CoverBlur.transform(small, coil.size.Size.ORIGINAL) }
            val behind = dev.lelonio.square.ui.components.softCoverOf(soft)
            for (bottom in listOf(307f, 343f)) {
                val height = card.height + if (bottom > 310f) 36 else 0
                val words = behind.wordsAt(androidx.compose.ui.unit.IntSize(card.width, height), 248f, bottom)
                assertTrue("$name: ${words.film}", words.film.alpha <= 0.145f)
                val scale = 372f / soft.width
                val hidden = (soft.height - height / scale) / 2f
                val worst = ((hidden + 248 / scale).toInt()..(hidden + bottom / scale).toInt().coerceAtMost(soft.height - 1)).minOf { y ->
                    (soft.width / 8 until soft.width * 7 / 8).minOf { x -> Oklch.contrast(words.ink, words.ground(Color(soft.getPixel(x, y)).copy(alpha = 1f))) }
                }
                assertTrue("$name: $worst:1", worst >= 4.5f)
            }
        }
    }

    /** Never the ink of one ground on the other: neither before a light cover is there, nor in the frame it comes in. */
    @Test fun aCoverThatComesLateChangesTheWordsOnceAndWithIt() {
        load(late = true)
        val url = plain(android.graphics.Color.WHITE)
        show { Card(url) }
        settle()
        val seen = mutableListOf(line(TITLE))
        assertEquals("light words while there is no cover", false, seen.first().dark)
        compose.mainClock.autoAdvance = false
        arrived.complete(Unit)
        repeat(14) {
            Thread.sleep(20)
            shadowOf(Looper.getMainLooper()).idle()
            // Between the cover that has come and the frame it is composed in: something else has the screen drawn.
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            seen += line(TITLE)
            compose.mainClock.advanceTimeByFrame()
            seen += line(TITLE)
        }
        assertTrue("it has come: $seen", seen.last().dark)
        assertTrue("read in every frame: $seen", seen.all { it.contrast >= 4.5f })
        assertEquals("one change: $seen", 1, seen.zipWithNext().count { (a, b) -> a.dark != b.dark })
    }

    @Test fun aCoverThatDoesNotComeLeavesLightWordsOnTheDarkGround() {
        load()
        val missing = File(context.cacheDir, "none.png").toURI().toString()
        var url by androidx.compose.runtime.mutableStateOf<String?>(missing)
        show { Card(url) }
        for (address in listOf(missing, null)) {
            compose.runOnIdle { url = address }
            settle()
            for (words in listOf(TITLE, ARTIST)) line(words).let {
                assertEquals("$address, «$words»", false, it.dark)
                assertTrue("$address, «$words» at ${it.contrast}:1", it.contrast >= 4.5f)
            }
        }
    }

    /** Neither light nor dark: whichever ink it is, it is the same at every redraw. */
    @Test fun aCoverInTheMiddleKeepsItsInk() {
        load()
        val url = plain(0xFF777777.toInt())
        var redraw by mutableIntStateOf(0)
        show {
            Box { Card(url); Box(Modifier.fillMaxWidth().height((redraw % 3).dp).background(Color.Red)) }
        }
        settle(covers = 1)
        val seen = List(6) {
            compose.runOnIdle { redraw++ }
            compose.waitForIdle()
            line(ARTIST)
        }
        assertEquals("$seen", 1, seen.map { it.dark }.distinct().size)
        assertTrue("$seen", seen.all { it.contrast >= 4.5f })
    }

    /** One blur for a cover, however many times the card goes by; and when it is back its words have their ink already. */
    @Test fun scrollingNeverBlursAgain() {
        load()
        val url = plain(android.graphics.Color.WHITE)
        val list = LazyListState()
        show {
            LazyColumn(Modifier.fillMaxSize(), state = list) {
                item { Card(url) }
                items(30) { Box(Modifier.fillMaxWidth().height(200.dp)) }
            }
        }
        settle(covers = 1)
        assertEquals(1, blurred.get())
        repeat(3) {
            compose.runOnIdle { runBlocking { list.scrollToItem(25) } }
            compose.waitForIdle()
            compose.onNodeWithText(TITLE, useUnmergedTree = true).assertDoesNotExist()
            compose.mainClock.autoAdvance = false
            compose.runOnUiThread { runBlocking { list.scrollToItem(0) } }
            compose.mainClock.advanceTimeByFrame()
            val back = line(TITLE)
            assertTrue("back with $back", back.dark && back.contrast >= 4.5f)
            compose.mainClock.autoAdvance = true
            settle()
        }
        assertEquals("blurred once", 1, blurred.get())
    }

    @OptIn(ExperimentalRoborazziApi::class)
    private fun picture(): Bitmap {
        val keys = listOf("roborazzi.test.record" to "true", "robolectric.pixelCopyRenderMode" to "hardware")
        val was = keys.map { (key, _) -> System.getProperty(key) }
        keys.forEach { (key, value) -> System.setProperty(key, value) }
        try {
            val file = File(context.cacheDir, "release.png")
            captureScreenRoboImage(file.path, RoborazziOptions(taskType = RoborazziTaskType.Record))
            return BitmapFactory.decodeFile(file.path)
        } finally {
            keys.zip(was).forEach { (key, old) -> old?.let { System.setProperty(key.first, it) } ?: System.clearProperty(key.first) }
        }
    }

    private companion object {
        const val TITLE = "Ore piccole"
        const val ARTIST = "Aurora Viola"
    }
}
