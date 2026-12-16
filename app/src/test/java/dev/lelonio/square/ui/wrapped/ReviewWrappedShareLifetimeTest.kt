package dev.lelonio.square.ui.wrapped

import android.app.Activity
import android.app.ActivityManager
import android.content.Intent
import android.graphics.BitmapFactory
import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasTestTag
import androidx.lifecycle.Lifecycle
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil.Coil
import coil.ImageLoader
import coil.intercept.Interceptor
import coil.request.ErrorResult
import coil.request.ImageResult
import coil.size.Size
import dev.antigravity.fluidengine.foundation.memory.FluidMemoryLimits
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidStoriesTags
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareFiles
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareSheetTags
import dev.antigravity.fluidengine.ui.glass.quality.android.FluidGlassResources
import dev.lelonio.square.R
import dev.lelonio.square.data.wrapped.WrappedFeed
import dev.lelonio.square.ui.theme.SquareTheme
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = ReviewWrappedShareApplication::class, qualifiers = "w400dp-h900dp-xhdpi")
class ReviewWrappedShareLifetimeTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val source = Uri.parse("content://review.wrapped/synthetic.png")
    private val app get() = RuntimeEnvironment.getApplication()
    private val visible = mutableStateOf(true)
    private val story = WrappedFeed.Story(
        id = "synthetic",
        title = "Synthetic story",
        accent = null,
        blocks = listOf(
            WrappedFeed.Block.Line("Synthetic story", style = 3, color = null),
            WrappedFeed.Block.Covers(listOf("https://example.invalid/synthetic.png")),
        ),
        song = null,
    )

    @Test fun anExportCompletedAfterClosingTheViewerDoesNotOpenASheet() {
        val uriBuilt = AtomicBoolean()
        FluidShareFiles.overrideUrisForTesting { uriBuilt.set(true); source }
        try {
            withBlockedCover { release ->
                setViewer()
                tap(R.string.wrapped_share)
                compose.waitUntil(5_000) { coverStarted.get() }
                compose.onNodeWithContentDescription(app.getString(R.string.wrapped_resume)).assertExists()
                tap(R.string.wrapped_close)
                compose.waitUntil(5_000) { coverCancelled.get() }
                release.complete(Unit)
                settle()
                compose.onNodeWithTag(FluidStoriesTags.Root).assertDoesNotExist()
                compose.onNodeWithTag(FluidShareSheetTags.Sheet).assertDoesNotExist()
                assertFalse(uriBuilt.get())
            }
        } finally {
            FluidShareFiles.overrideUrisForTesting(null)
        }
    }

    @Test fun stoppingTheActivityAbandonsPreparationWithNoSheetOnReturn() {
        withBlockedCover {
            setViewer()
            tap(R.string.wrapped_share)
            compose.waitUntil(5_000) { coverStarted.get() }
            compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
            assertFalse(visible.value)
            compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
            compose.waitUntil(5_000) { coverCancelled.get() }
            settle()
            compose.onNodeWithTag(FluidShareSheetTags.Sheet).assertDoesNotExist()
        }
    }

    @Test fun anInterruptedShareResumesTheStoryAfterStateRestoration() {
        val uriBuilt = AtomicBoolean()
        FluidShareFiles.overrideUrisForTesting { uriBuilt.set(true); source }
        try {
            withBlockedCover { release ->
                val content = viewerContent(story)
                compose.mainClock.autoAdvance = false
                compose.setContent(content)
                settle()
                tap(R.string.wrapped_share)
                compose.waitUntil(5_000) { coverStarted.get() }
                compose.onNodeWithContentDescription(app.getString(R.string.wrapped_resume)).assertExists()
                compose.activityRule.scenario.recreate()
                compose.setContent(content)
                settle()
                assertTrue("The viewer remains open on activity recreation", visible.value)
                compose.onNodeWithTag(FluidStoriesTags.Root).assertExists()
                compose.onNodeWithContentDescription(app.getString(R.string.wrapped_pause)).assertExists()
                release.complete(Unit)
                settle()
                compose.onNodeWithTag(FluidShareSheetTags.Sheet).assertDoesNotExist()
                assertFalse(uriBuilt.get())
            }
        } finally {
            FluidShareFiles.overrideUrisForTesting(null)
        }
    }

    @Test fun aFilesProviderRuntimeFailureReturnsARejectedCopy() = runTest {
        val destination = Uri.parse("content://review.wrapped/document/refused.png")
        var attempted = false
        shadowOf(app.contentResolver).registerInputStreamSupplier(source) { byteArrayOf(1).inputStream() }
        shadowOf(app.contentResolver).registerOutputStream(destination, object : java.io.OutputStream() {
            override fun write(value: Int) {
                attempted = true
                throw UnsupportedOperationException("Provider refused the write")
            }
        })

        assertFalse(copyWrappedFile(app.contentResolver, source, destination))
        assertTrue(attempted)
    }

    @Test fun theFilesPickerWritesThePngAfterTheActivityStopsAndTheStoriesClose() {
        val png = AtomicReference<ByteArray>()
        val destination = Uri.parse("content://review.wrapped/document/saved.png")
        val copied = AtomicReference<ByteArray>()
        val output = object : ByteArrayOutputStream() {
            override fun close() { copied.set(toByteArray()); super.close() }
        }
        FluidShareFiles.overrideUrisForTesting { file ->
            png.set(file.readBytes())
            shadowOf(app.contentResolver).registerInputStreamSupplier(source) { png.get().inputStream() }
            source
        }
        shadowOf(app.contentResolver).registerOutputStream(destination, output)
        try {
            // The PNG still comes from the real off-screen renderer; this fixture has no network art.
            setViewer(story.copy(blocks = story.blocks.filterIsInstance<WrappedFeed.Block.Line>()))
            // A large host suite can put the shared Robolectric JVM under artificial heap
            // pressure. Give this synthetic phone room for a full-size export.
            compose.runOnIdle { FluidGlassResources.get(app).budget.updateLimits(FluidMemoryLimits.Full) }
            tap(R.string.wrapped_share)
            // With the test clock stopped, keep giving the modal host frames while the
            // real renderer and disk dispatchers finish.
            compose.waitUntil(20_000) {
                settle()
                val renderFailure = ShadowLog.getLogsForTag("FluidifyWrapped").lastOrNull()
                check(renderFailure == null) { renderFailure?.msg.orEmpty() }
                png.get() != null
            }
            compose.waitUntil(10_000) {
                settle()
                compose.onAllNodes(hasTestTag(FluidShareSheetTags.action("wrapped-save"))).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithTag(FluidShareSheetTags.action("wrapped-save")).performClick()
            val request = shadowOf(compose.activity).nextStartedActivityForResult
            assertNotNull(request)
            assertEquals(Intent.ACTION_CREATE_DOCUMENT, request.intent.action)
            assertEquals(WrappedShare.MIME, request.intent.type)

            compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
            assertFalse(visible.value)
            compose.runOnUiThread {
                shadowOf(compose.activity).receiveResult(request.intent, Activity.RESULT_OK, Intent().setData(destination))
            }
            compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
            compose.waitUntil(15_000) { copied.get() != null }
            org.junit.Assert.assertArrayEquals(png.get(), copied.get())
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(copied.get(), 0, copied.get().size, opts)
            assertEquals(1080, opts.outWidth)
            assertEquals(1920, opts.outHeight)
            settle()
            compose.onNodeWithTag(FluidShareSheetTags.Sheet).assertDoesNotExist()
        } finally {
            FluidShareFiles.overrideUrisForTesting(null)
        }
    }

    @Test fun pressingBackWhileTheShareSheetIsOpenClosesOnlyTheSheet() {
        val png = AtomicReference<ByteArray>()
        val thumbnailOpened = AtomicBoolean()
        FluidShareFiles.overrideUrisForTesting { file ->
            val bytes = file.readBytes()
            // The sheet's native bitmap decoder reopens the URI to sample its thumbnail.
            shadowOf(app.contentResolver).registerInputStreamSupplier(source) {
                thumbnailOpened.set(true)
                bytes.inputStream()
            }
            png.set(bytes)
            source
        }
        try {
            setViewer(story.copy(blocks = story.blocks.filterIsInstance<WrappedFeed.Block.Line>()))
            compose.runOnIdle { FluidGlassResources.get(app).budget.updateLimits(FluidMemoryLimits.Full) }
            tap(R.string.wrapped_share)
            compose.waitUntil(20_000) {
                settle()
                val renderFailure = ShadowLog.getLogsForTag("FluidifyWrapped").lastOrNull()
                check(renderFailure == null) { renderFailure?.msg.orEmpty() }
                png.get() != null
            }
            compose.waitUntil(10_000) {
                settle()
                compose.onAllNodes(hasTestTag(FluidShareSheetTags.Sheet)).fetchSemanticsNodes().isNotEmpty() &&
                    thumbnailOpened.get()
            }
            compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
            settle()
            compose.onNodeWithTag(FluidShareSheetTags.Sheet).assertDoesNotExist()
            assertTrue("Stories must remain open after Back closes the share sheet", visible.value)
            compose.onNodeWithTag(FluidStoriesTags.Root).assertExists()

            compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
            settle()
            assertFalse("A second Back must close the stories viewer", visible.value)
            compose.onNodeWithTag(FluidStoriesTags.Root).assertDoesNotExist()
        } finally {
            FluidShareFiles.overrideUrisForTesting(null)
        }
    }

    private val coverStarted = AtomicBoolean()
    private val coverCancelled = AtomicBoolean()

    private fun withBlockedCover(test: (CompletableDeferred<Unit>) -> Unit) {
        val release = CompletableDeferred<Unit>()
        Coil.setImageLoader(ImageLoader.Builder(app).components {
            add(object : Interceptor {
                override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
                    if (chain.size == Size(512, 512)) {
                        coverStarted.set(true)
                        try {
                            release.await()
                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                            coverCancelled.set(true)
                            throw cancelled
                        }
                    }
                    return ErrorResult(null, chain.request, IllegalStateException("Synthetic missing cover"))
                }
            })
        }.build())
        try {
            test(release)
        } finally {
            release.complete(Unit)
            Coil.reset()
        }
    }

    private fun setViewer(story: WrappedFeed.Story = this.story) {
        compose.mainClock.autoAdvance = false
        compose.setContent(viewerContent(story))
        settle()
    }

    private fun viewerContent(story: WrappedFeed.Story): @androidx.compose.runtime.Composable () -> Unit = {
        SquareTheme(darkTheme = true, amoled = false, systemBars = false) {
            val saveFile = rememberWrappedFileSave()
            val ground = rememberGlassBackdrop()
            val host = rememberFluidGlassModalHostState()
            CompositionLocalProvider(
                LocalGlassBackdrop provides ground,
                LocalFluidGlassModalHostState provides host,
                LocalFluidMotionPolicy provides FluidMotionPolicy(0f),
            ) {
                Box(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxSize().glassBackdropSource(ground))
                    WrappedStories(visible.value, listOf(story), 2026, {}, { visible.value = false }, onSaveFile = saveFile)
                    FluidGlassModalHost(host, ground)
                }
            }
        }
    }

    private fun tap(id: Int) {
        compose.onNodeWithContentDescription(app.getString(id)).performClick()
        settle()
    }

    private fun settle() { compose.mainClock.advanceTimeBy(500) }
}
class ReviewWrappedShareApplication : Application() {
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        val manager = shadowOf(getSystemService(ActivityManager::class.java)!!)
        manager.setIsLowRamDevice(false)
        manager.setMemoryClass(1024)
        manager.setMemoryInfo(ActivityManager.MemoryInfo().apply {
            totalMem = 8L shl 30
            availMem = 4L shl 30
            threshold = 128L shl 20
        })
    }
}
