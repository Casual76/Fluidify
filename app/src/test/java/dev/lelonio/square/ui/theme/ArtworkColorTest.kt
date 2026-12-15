package dev.lelonio.square.ui.theme

import android.app.Application
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.os.Looper
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil.Coil
import coil.ImageLoader
import coil.decode.DataSource
import coil.intercept.Interceptor
import coil.request.ErrorResult
import coil.request.ImageResult
import coil.request.SuccessResult
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class)
class ArtworkColorTest {
    @get:Rule val compose = createComposeRule()

    // Coil dispatches back from IO to Android's main looper. Advancing
    // Compose's frame clock alone can leave those callbacks queued in Robolectric.
    private fun awaitCover(condition: () -> Boolean) {
        compose.waitUntil(5_000) {
            shadowOf(Looper.getMainLooper()).idle()
            condition()
        }
    }

    @Test fun uncachedTrackKeepsThePreviousSeedAndPaletteUntilItsCoverArrives() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val reading = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        Coil.setImageLoader(ImageLoader.Builder(app).components {
            add(object : Interceptor {
                override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
                    val rgb = when (chain.request.data) {
                        "cover:first" -> android.graphics.Color.RED
                        "cover:second" -> {
                            reading.complete(Unit)
                            release.await()
                            android.graphics.Color.GREEN
                        }
                        else -> return ErrorResult(null, chain.request, IllegalStateException("Missing cover"))
                    }
                    val bitmap = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).apply { eraseColor(rgb) }
                    return SuccessResult(BitmapDrawable(app.resources, bitmap), chain.request, DataSource.MEMORY)
                }
            })
        }.build())
        try {
            var url by mutableStateOf<String?>("cover:first")
            val seeds = mutableListOf<Color?>()
            val palettes = mutableListOf<List<Color>>()
            compose.setContent {
                val seed = rememberArtworkColor(url).value
                val palette = rememberArtworkPalette(url).value
                // Record every committed input to the theme, including the first
                // composition for a new URL, before LaunchedEffect can run.
                SideEffect {
                    seeds += seed
                    palettes.add(palette)
                }
                SquareTheme(seed = seed, darkTheme = false, amoled = false, systemBars = false) {}
            }
            awaitCover { seeds.lastOrNull() != null && !palettes.lastOrNull().isNullOrEmpty() }
            val first = seeds.last()
            val original = palettes.last()
            val start = seeds.size
            compose.runOnIdle { url = "cover:second" }
            awaitCover { reading.isCompleted }
            compose.mainClock.advanceTimeBy(160)
            compose.runOnIdle {
                assertEquals(first, seeds.last())
                assertEquals(original, palettes.last())
                release.complete(Unit)
            }
            awaitCover { (seeds.last()?.green ?: 0f) > .8f && palettes.last() != original }
            assertTrue(seeds.size > start)
            assertFalse("a null seed restores the default brand: $seeds", seeds.drop(start).contains(null))
            assertTrue(palettes.drop(start).all { it.isNotEmpty() })

            compose.runOnIdle { url = "cover:missing" }
            awaitCover { seeds.last() == null && palettes.last().isEmpty() }
            compose.runOnIdle { url = "cover:first" }
            awaitCover { seeds.last() == first && palettes.last() == original }
            compose.runOnIdle { url = null }
            compose.runOnIdle {
                assertNull(seeds.last())
                assertTrue(palettes.last().isEmpty())
            }
        } finally {
            release.complete(Unit)
            Coil.reset()
        }
    }
}
