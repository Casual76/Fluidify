package dev.lelonio.square.ui.wrapped

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import dev.antigravity.fluidengine.ui.fluid.output.FluidShareImageFormat
import dev.antigravity.fluidengine.ui.fluid.output.FluidShareImageRenderer
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareFiles
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareItem
import dev.lelonio.square.ui.theme.readableOn
import dev.lelonio.square.R
import dev.lelonio.square.data.wrapped.WrappedFeed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/**
 * A story of the Wrapped as a vertical picture (9:16, 1080 × 1920) for a chat or someone's
 * stories (Alessio, 4/12), with the engine's share tools: [FluidShareImageRenderer] draws it off
 * screen, and the engine's Share sheet (`FluidShareSheet`, over the stories) sends the
 * [FluidShareItem]: copy, save to Files, or an app (Android's sheet, without Fluidify in it).
 * Only ever on the listener's tap: nothing leaves the phone unless they pick something there.
 *
 * The picture is drawn once in software, so it has no moving parts: Spotify's ground with two
 * still glows of the story's colour instead of the live aurora, the minutes as their number, and
 * the covers decoded before drawing (a picture still loading would come out blank).
 */
internal object WrappedShare {
    /** The covers a story shows, as pictures drawn already. A cover that does not load is left out. */
    suspend fun covers(context: Context, story: WrappedFeed.Story): Map<String, ImageBitmap> {
        val urls = buildList {
            story.blocks.filterIsInstance<WrappedFeed.Block.Covers>().forEach { block -> addAll(block.urls.take(4)) }
            story.song?.cover?.let(::add)
        }.distinct()
        val loader = context.imageLoader
        return urls.mapNotNull { url ->
            val request = ImageRequest.Builder(context)
                .data(url)
                .size(COVER_PX)
                // A software picture: the share image is drawn on a software canvas.
                .allowHardware(false)
                .build()
            val drawable = (loader.execute(request) as? SuccessResult)?.drawable ?: return@mapNotNull null
            val bitmap = (drawable as? BitmapDrawable)?.bitmap ?: runCatching { drawable.toBitmap() }.getOrNull()
            bitmap?.let { url to it.asImageBitmap() }
        }.toMap()
    }

    class Prepared(val item: FluidShareItem, private val file: File) {
        var handedOff = false
        fun discard() {
            file.delete()
            file.parentFile?.delete()
        }
    }

    /** The caller takes ownership only if this opening can still present the finished image. */
    suspend fun prepare(
        renderer: FluidShareImageRenderer,
        story: WrappedFeed.Story,
        year: Int,
        title: String,
        signature: String,
        shareTitle: String,
        present: (Prepared) -> Boolean,
    ) {
        val context = renderer.context
        val covers = covers(context, story)
        currentCoroutineContext().ensureActive()
        val bitmap = renderer.render(FluidShareImageFormat.Story) {
            StoryShareImage(story = story, title = title, signature = signature, covers = covers)
        }
        var file: File? = null
        try {
            val prepared = withContext(Dispatchers.IO) {
                val output = FluidShareFiles.newFile(context, fileName(year, story))
                file = output
                if (!output.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }) {
                    throw IOException("Could not write Wrapped image")
                }
                Prepared(FluidShareItem.file(context, output, MIME, title = shareTitle), output)
            }
            if (present(prepared)) file = null
        } finally {
            bitmap.recycle()
            file?.let { output ->
                withContext(NonCancellable + Dispatchers.IO) {
                    output.delete()
                    output.parentFile?.delete()
                }
            }
        }
    }

    /** «Wrapped-2026-3.png»: the year and the story's place, never the account or the words. */
    internal fun fileName(year: Int, story: WrappedFeed.Story): String =
        "Wrapped-$year-${story.id.filter { it.isLetterOrDigit() || it == '-' }.take(24).ifEmpty { "story" }}.png"

    const val MIME = "image/png"
    private const val COVER_PX = 512
}

/** The story as it is shared: its words on its ground, its song at the foot, the app's name under it. */
@Composable
internal fun StoryShareImage(
    story: WrappedFeed.Story,
    title: String,
    signature: String,
    covers: Map<String, ImageBitmap>,
) {
    val ground = Color(story.ground ?: GROUND_FALLBACK).copy(alpha = 1f)
    val accent = story.accent?.let(::Color) ?: readableOn(ground, Color(ACCENT_FALLBACK))
    val ink = blackOrWhiteOn(ground)
    Box(
        Modifier
            .fillMaxSize()
            .background(ground)
            .background(
                Brush.radialGradient(
                    listOf(accent.copy(alpha = 0.45f), Color.Transparent),
                    center = Offset(0f, 0f),
                    radius = 900f,
                ),
            )
            .background(
                Brush.radialGradient(
                    listOf(accent.copy(alpha = 0.30f), Color.Transparent),
                    center = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY),
                    radius = 1100f,
                ),
            ),
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 28.dp)) {
            Text(
                title,
                color = ink,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Column(
                Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
            ) {
                story.blocks.forEach { block ->
                    when (block) {
                        is WrappedFeed.Block.Count -> CountUp(block.value, readableOn(ground, accent), reduced = true, Modifier.fillMaxWidth())
                        is WrappedFeed.Block.Line -> StoryLine(block, accent, ground)
                        is WrappedFeed.Block.Row -> StoryRow(block, accent, ground)
                        is WrappedFeed.Block.Covers -> ShareCovers(block.urls, covers)
                    }
                }
            }
            story.song?.let { song ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(ContinuousCornerShape(24.dp))
                        .background(ink.copy(alpha = 0.12f))
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    covers[song.cover]?.let { cover ->
                        Image(cover, null, Modifier.size(40.dp).clip(androidx.compose.foundation.shape.CircleShape), contentScale = ContentScale.Crop)
                        Spacer(Modifier.width(12.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(song.name, color = ink, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (song.artist.isNotBlank()) {
                            Text(song.artist, color = ink, style = MaterialTheme.typography.bodySmall,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            Text(
                signature,
                color = ink,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            )
        }
    }
}

@Composable
private fun ShareCovers(urls: List<String>, covers: Map<String, ImageBitmap>) {
    val shown = urls.take(4).mapNotNull { covers[it] }
    if (shown.isEmpty()) return
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)) {
        val side = if (shown.size == 1) 200.dp else 68.dp
        val corner = if (shown.size == 1) FluidRadius.Card else FluidRadius.Small
        shown.forEach { cover ->
            Image(cover, null, Modifier.size(side).clip(ContinuousCornerShape(corner)), contentScale = ContentScale.Crop)
        }
    }
}

