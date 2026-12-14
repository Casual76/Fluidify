package dev.lelonio.square.ui.wrapped

import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Fill
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.fill.Play
import com.adamglin.phosphoricons.regular.Check
import com.adamglin.phosphoricons.regular.Export
import com.adamglin.phosphoricons.regular.Queue
import com.adamglin.phosphoricons.regular.SpeakerHigh
import com.adamglin.phosphoricons.regular.SpeakerSlash
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape
import dev.antigravity.fluidengine.ui.fluid.FluidManifestoText
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.FluidPressFeedback
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import dev.antigravity.fluidengine.ui.fluid.FluidStories
import dev.antigravity.fluidengine.ui.fluid.FluidStoriesDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidStoriesLabels
import dev.antigravity.fluidengine.ui.fluid.FluidStory
import dev.antigravity.fluidengine.ui.fluid.FluidStoryScope
import dev.antigravity.fluidengine.ui.fluid.FluidTextStyles
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.antigravity.fluidengine.ui.fluid.output.rememberFluidShareImageRenderer
import dev.antigravity.fluidengine.ui.fluid.rememberFluidStoriesState
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Save
import dev.antigravity.fluidengine.ui.fluid.LocalFluidLabels
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareAction
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareItem
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareOptions
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareOutcome
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareSheet
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.LocalFluidHaptics
import dev.lelonio.square.R
import dev.lelonio.square.playback.SoloistFront
import dev.lelonio.square.playback.soloist.Soloist
import dev.lelonio.square.data.wrapped.WrappedFeed
import dev.lelonio.square.ui.components.Artwork
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.NumberFormat

/** Spotify's near-black, for a story that names no ground of its own. */
internal const val GROUND_FALLBACK = 0xFF121212L

/** The words' colour when a story names none: Spotify's lilac. */
internal const val ACCENT_FALLBACK = 0xFFA1A2F7L

/**
 * The year's Wrapped, one story at a time, over everything: the engine's story viewer
 * ([FluidStories], F8.99) with Spotify's stories in it.
 *
 * Square shows Spotify's stories in a dialog of its own (`WrappedStories.kt`, `e5aff719`, Lelonio,
 * GPL-3.0-or-later). In Fluidify the viewer is the engine's: the bars, the taps (mirrored right to
 * left), the finger held down, the pull down to close, Back, the system bars, the time a story
 * stays (longer with Android's «Time to take action»), TalkBack (no stepping on by itself, the
 * actions, the two buttons at the foot) and reduced motion. Under the words is the engine's aurora
 * in the story's colours (F8.99). What stays Fluidify's:
 * - the words, numbers and covers of each story, the minutes counted up from nothing, the titles in
 *   the engine's «manifesto» sizes ([FluidManifestoText], never off the screen);
 * - the music ([WrappedAudio]): the focus is held only while a preview really sounds; a pause is a
 *   decision and holds the music too, a finger held down is a look and does not;
 * - the stories close when the app goes out of sight (`ON_STOP`), so the listener's own song is
 *   free to play again;
 * - the song pill at the foot ([WRAPPED_SONG_ADDS_TO_QUEUE]), the mute button and «Share this
 *   story» ([WrappedShare]) at the top.
 *
 * Keep it composed and open it with [visible] (the engine's rule for every modal).
 */
@Composable
fun WrappedStories(
    visible: Boolean,
    stories: List<WrappedFeed.Story>,
    year: Int,
    onPlaySong: (WrappedFeed.Song) -> Unit,
    onDismiss: () -> Unit,
    songAddsToQueue: Boolean = WRAPPED_SONG_ADDS_TO_QUEUE,
    onQueueSong: (WrappedFeed.Song, (Boolean) -> Unit) -> Unit = { _, complete -> complete(false) },
    onSaveFile: (FluidShareItem) -> Boolean = { false },
) {
    if (stories.isEmpty()) return
    val context = LocalContext.current
    val haptics = LocalFluidHaptics.current
    val state = rememberFluidStoriesState()
    val index = state.index.coerceIn(0, stories.lastIndex)

    // One opening at a time: muted, the songs queued from the pill and the share in progress start
    // again at every opening.
    var muted by rememberSaveable { mutableStateOf(false) }
    var queued by rememberSaveable { mutableStateOf(listOf<String>()) }
    val activity = LocalActivity.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val opening = remember(visible, year) { Any() }
    var pendingSongs by remember(opening) { mutableStateOf(setOf<String>()) }
    var share by remember(opening) { mutableStateOf<WrappedShare.Prepared?>(null) }
    var request by remember(opening) { mutableStateOf<WrappedShareRequest?>(null) }
    var pausedForShare by rememberSaveable { mutableStateOf(false) }
    // Read in composition, like the viewer's own «a new opening starts from the first story»: a
    // rotation (the flag is saved) is not a new opening.
    var opened by rememberSaveable { mutableStateOf(false) }
    if (visible && !opened) {
        opened = true
        muted = false
        queued = emptyList()
    } else if (!visible && opened) {
        opened = false
    }
    val playSong by rememberUpdatedState(onPlaySong)
    val queueSong by rememberUpdatedState(onQueueSong)
    val currentOpening by rememberUpdatedState(opening)
    val currentStories by rememberUpdatedState(stories)
    val dismiss by rememberUpdatedState(onDismiss)

    fun discardUnsharedFile() {
        val prepared = share ?: return
        share = null
        if (!prepared.handedOff) CoroutineScope(Dispatchers.IO).launch { prepared.discard() }
    }
    fun endShare() {
        if (opening !== currentOpening) return
        request?.job?.cancel()
        request = null
        discardUnsharedFile()
        if (pausedForShare) {
            pausedForShare = false
            state.resume()
        }
    }
    fun closeViewer() {
        if (opening !== currentOpening) return
        endShare()
        dismiss()
    }

    // Only the interruption caused by sharing is cleared after recreation. A pause the
    // listener chose remains saved by the viewer.
    LaunchedEffect(opening, index, stories[index], request, state.paused) {
        val started = request
        if (started == null || started.index != index || started.story != stories[index]) {
            endShare()
        } else if (!state.paused) {
            pausedForShare = true
            state.pause()
        }
    }
    DisposableEffect(opening) {
        onDispose {
            request?.job?.cancel()
            discardUnsharedFile()
        }
    }

    // The music, for one opening: made when the stories open, released when they close.
    var audio by remember { mutableStateOf<WrappedAudio?>(null) }
    if (visible) {
        val scope = rememberCoroutineScope()
        val soloistFront by SoloistFront.active.collectAsStateWithLifecycle()
        val soloistStatus = Soloist.existing()?.engine?.status?.takeIf { soloistFront }
        val reconnecting = soloistStatus?.collectAsStateWithLifecycle()?.value?.reconnecting == true
        val session = remember { WrappedAudio(context, scope, focusRequestAllowed = !reconnecting) }
        DisposableEffect(session) {
            audio = session
            onDispose {
                session.release()
                if (audio === session) audio = null
            }
        }
        LaunchedEffect(session, reconnecting) { session.setFocusRequestAllowed(!reconnecting) }
        val story = stories[index]
        LaunchedEffect(session, story.audio) {
            session.play(story.audio)
            session.prefetch(stories.getOrNull(index + 1)?.audio)
        }
        // Paused with the button: a decision, so it holds the music too. Paused for a share: the
        // music goes on under the sheet.
        LaunchedEffect(session, state.paused, pausedForShare) { session.setPaused(state.paused && !pausedForShare) }
        LaunchedEffect(session, muted) { session.setMuted(muted) }

        // Out of sight (screen off, another app), the stories close: holding the music, and the
        // focus with it, while nobody is reading them would keep the listener's own song from
        // playing. The viewer itself only stops its clock.
        DisposableEffect(lifecycle, session, opening) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_STOP) {
                    session.release()
                    if (activity?.isChangingConfigurations == true) {
                        request?.job?.cancel()
                    } else {
                        closeViewer()
                    }
                }
            }
            lifecycle.addObserver(observer)
            onDispose { lifecycle.removeObserver(observer) }
        }
    }

    // A story as a picture (Alessio, 4/12): drawn off screen by the engine, then the engine's Share
    // sheet over the stories. Only on the listener's tap; one at a time. The story waits meanwhile.
    val renderer = rememberFluidShareImageRenderer()
    val notifications = dev.antigravity.fluidengine.ui.fluid.LocalFluidNotificationHostState.current
    val noticeScope = rememberCoroutineScope()
    val shareFailed = stringResource(R.string.wrapped_share_failed)
    val shareTitle = stringResource(R.string.wrapped_share)
    val heading = stringResource(R.string.wrapped_title, year)
    val signature = stringResource(R.string.app_name)
    fun startShare() {
        if (opening !== currentOpening || request != null || !visible) return
        val shown = state.index.coerceIn(0, stories.lastIndex)
        if (!state.paused) {
            pausedForShare = true
            state.pause()
        }
        request = WrappedShareRequest(shown, stories[shown])
    }
    val started = request
    LaunchedEffect(opening, started) {
        if (started == null || !visible || request !== started) return@LaunchedEffect
        started.job = currentCoroutineContext()[Job]
        fun stillViewing() = opening === currentOpening && request === started &&
            state.index == started.index && currentStories.getOrNull(started.index) == started.story &&
            lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        try {
            WrappedShare.prepare(renderer, started.story, year, heading, signature, shareTitle) { prepared ->
                stillViewing().also { if (it) share = prepared }
            }
            if (share == null && request === started) endShare()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failed: Exception) {
            val tell = stillViewing()
            // The story first, the notice after. `show` waits until the card is on screen, and
            // with another one up (an undo, a result) that can be a while: waited for here, the
            // story stayed paused and Share did nothing until the queue moved. And the notice in
            // a scope of its own, because `endShare` cancels this one.
            if (request === started) endShare()
            if (tell) {
                android.util.Log.w("FluidifyWrapped", "share: " + failed.javaClass.simpleName)
                if (notifications != null) {
                    noticeScope.launch {
                        notifications.show(
                            dev.antigravity.fluidengine.ui.fluid.FluidNotification.result(
                                success = false,
                                title = shareFailed,
                            ),
                        )
                    }
                } else {
                    android.widget.Toast.makeText(context, shareFailed, android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val numbers = remember { NumberFormat.getIntegerInstance() }
    val fluidStories = remember(stories, songAddsToQueue, opening, queued, pendingSongs) {
        stories.map { story ->
            val ground = Color(story.ground ?: GROUND_FALLBACK).copy(alpha = 1f)
            val song = story.song
            FluidStory(
                key = story.id,
                description = WrappedFeed.spoken(story) { numbers.format(it) },
                ground = ground,
                accent = story.accent?.let(::Color) ?: Color(ACCENT_FALLBACK),
                footer = if (song == null) null else ({
                    SongPill(
                        song = song,
                        ink = ink,
                        addsToQueue = songAddsToQueue,
                        queued = song.uri in queued,
                        pending = song.uri in pendingSongs,
                        onPlay = {
                            if (songAddsToQueue) {
                                if (opening === currentOpening && song.uri !in queued && song.uri !in pendingSongs) {
                                    pendingSongs = pendingSongs + song.uri
                                    queueSong(song) { added ->
                                        if (opening === currentOpening) {
                                            pendingSongs = pendingSongs - song.uri
                                            if (added) {
                                                queued = queued + song.uri
                                                haptics.play(FluidHapticEvent.Confirm)
                                            }
                                        }
                                    }
                                }
                            } else {
                                audio?.handOver()
                                playSong(song)
                                closeViewer()
                            }
                        },
                    )
                }),
            ) { StoryPage(story) }
        }
    }

    val prepared = share?.takeIf { visible && request?.story == stories[index] }
    FluidStories(
        visible = visible,
        stories = fluidStories,
        onDismissRequest = ::closeViewer,
        state = state,
        title = heading,
        labels = wrappedStoriesLabels(),
        actions = { scope ->
            if (stories.getOrNull(scope.index)?.audio != null) {
                StoryButton(
                    if (muted) PhosphorIcons.Regular.SpeakerSlash else PhosphorIcons.Regular.SpeakerHigh,
                    stringResource(if (muted) R.string.wrapped_unmute else R.string.wrapped_mute),
                    scope.ink,
                    onClick = { muted = !muted },
                )
            }
            StoryButton(PhosphorIcons.Regular.Export, shareTitle, scope.ink, onClick = ::startShare, enabled = request == null)
        },
    )
    val shareLabels = LocalFluidLabels.current.viewer.share
    FluidShareSheet(
        item = prepared?.item,
        onDismissRequest = ::endShare,
        labels = shareLabels,
        options = FluidShareOptions(saveToFiles = false),
        actions = listOf(FluidShareAction("wrapped-save", shareLabels.saveToFiles, FluidIcons.Save, dismisses = false) { item ->
            if (prepared != null && onSaveFile(item)) {
                prepared.handedOff = true
                endShare()
            }
        }),
        onShared = { outcome ->
            if (outcome !is FluidShareOutcome.Action) {
                prepared?.handedOff = true
            }
        },
    )
}

private class WrappedShareRequest(val index: Int, val story: WrappedFeed.Story) {
    var job: Job? = null
}

/** The viewer's own words (TalkBack's actions, the buttons) in the app's 8 languages. */
@Composable
private fun wrappedStoriesLabels(): FluidStoriesLabels {
    val next = stringResource(R.string.wrapped_next)
    val previous = stringResource(R.string.wrapped_previous)
    val pause = stringResource(R.string.wrapped_pause)
    val resume = stringResource(R.string.wrapped_resume)
    val close = stringResource(R.string.wrapped_close)
    val paused = stringResource(R.string.wrapped_paused)
    val position = stringResource(R.string.wrapped_position)
    return remember(next, previous, pause, resume, close, paused, position) {
        FluidStoriesLabels(
            next = next,
            previous = previous,
            pause = pause,
            resume = resume,
            close = close,
            paused = paused,
            position = { n, total -> String.format(position, n, total) },
        )
    }
}

/**
 * What the song pill at the foot of a story does. True (Alessio, 4/12): it adds the song to the
 * queue and the stories go on, so whatever was playing before them is not replaced. False: it
 * closes the stories and plays the song, replacing the queue like a song tapped anywhere else.
 */
const val WRAPPED_SONG_ADDS_TO_QUEUE = true

/** A button of the stories' top row, as the viewer draws its own: 48 dp, a veil of the story's ink. */
@Composable
private fun RowScope.StoryButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    ink: Color,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    Box(
        Modifier
            .size(FluidStoriesDefaults.ButtonSize)
            .fluidPressable(onClick = onClick, enabled = enabled, role = Role.Button, feedback = FluidPressFeedback.ExpandRound)
            .clip(CircleShape)
            .semantics { contentDescription = label }
            .graphicsLayer { alpha = if (enabled) 1f else 0.5f },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(FluidStoriesDefaults.ButtonFace)
                .clip(CircleShape)
                .background(ink.copy(alpha = FluidStoriesDefaults.ButtonFaceAlpha)),
        )
        Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(FluidStoriesDefaults.ButtonGlyph))
    }
}

/**
 * The words of a story, entering one after another. Mute for TalkBack: the viewer reads the story's
 * description, whole, instead.
 */
@Composable
private fun FluidStoryScope.StoryPage(story: WrappedFeed.Story) {
    val stepMillis = (STAGGER_MS * LocalFluidMotionPolicy.current.specScale).toLong()
    val reduced = reducedMotion
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val screen = maxHeight
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = screen)
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
            ) {
                story.blocks.forEachIndexed { n, block ->
                    Entering(delayMillis = stepMillis * n, reduced = reduced) {
                        when (block) {
                            is WrappedFeed.Block.Count -> CountUp(block.value, readableOn(ground, accent), reduced, Modifier.fillMaxWidth())
                            is WrappedFeed.Block.Line -> StoryLine(block, accent, ground)
                            is WrappedFeed.Block.Row -> StoryRow(block, accent, ground)
                            is WrappedFeed.Block.Covers -> StoryCovers(block.urls)
                        }
                    }
                }
            }
        }
    }
}

private const val STAGGER_MS = 90L

/** A block that rises into place after the ones above it; with reduced motion, already there. */
@Composable
private fun Entering(delayMillis: Long, reduced: Boolean, content: @Composable () -> Unit) {
    val p = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (reduced) return@LaunchedEffect
        delay(delayMillis)
        p.animateTo(1f, FluidMotion.smooth())
    }
    Box(
        Modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = p.value.coerceIn(0f, 1f)
                translationY = (1f - p.value) * 24.dp.toPx()
            },
    ) { content() }
}

/**
 * Spotify's type scale, from its 1 (largest) to its 9. The three largest are the engine's
 * «manifesto» sizes (F8.99: 64, 52, 40 sp), which shrink by whole words rather than leave the
 * screen; the rest are the story's own sizes, copies of the nearest engine style.
 */
private fun manifestoOf(style: Int): TextStyle? = when (style) {
    1 -> FluidTextStyles.manifestoLarge
    2 -> FluidTextStyles.manifesto
    3 -> FluidTextStyles.manifestoSmall
    else -> null
}

private fun sizeOf(style: Int): TextUnit = when (style) {
    4 -> 28.sp
    5 -> 22.sp
    6 -> 19.sp
    7 -> 16.sp
    8 -> 15.sp
    else -> 13.sp
}

@Composable
private fun storyStyle(size: TextUnit, weight: Int) = (
    if (size.value >= 20f) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.bodyLarge
    ).copy(
    fontSize = size,
    lineHeight = size * 1.1f,
    fontWeight = FontWeight(weight.coerceIn(100, 900)),
)

@Composable
internal fun StoryLine(line: WrappedFeed.Block.Line, accent: Color, ground: Color) {
    val box = line.box
    val color = readableOn(box?.let { Color(it.color).compositeOver(ground) } ?: ground, line.color?.let(::Color) ?: accent)
    val shadowed = box == null && color.luminance() > 0.5f && ground.luminance() < 0.5f
    val shadow = if (shadowed) Shadow(Color.Black.copy(alpha = 0.35f), blurRadius = 14f) else null
    val align = if (line.centered) TextAlign.Center else TextAlign.Start
    val manifesto = manifestoOf(line.style)
    if (manifesto != null) {
        FluidManifestoText(
            line.text,
            style = manifesto.copy(fontWeight = FontWeight(line.weight.coerceIn(100, 900)), shadow = shadow),
            color = color,
            textAlign = align,
            modifier = Modifier.fillMaxWidth().wrapIn(box),
        )
    } else {
        Text(
            line.text,
            color = color,
            style = storyStyle(sizeOf(line.style), line.weight).copy(shadow = shadow),
            textAlign = align,
            modifier = Modifier.fillMaxWidth().wrapIn(box),
        )
    }
}

/** Spotify's pill behind a line or a row, at its own colour, corner and padding. */
private fun Modifier.wrapIn(box: WrappedFeed.Pill?, extraVertical: Dp = 0.dp): Modifier =
    if (box == null) {
        this
    } else {
        this
            .clip(ContinuousCornerShape(box.radius.dp))
            .background(Color(box.color))
            .padding(horizontal = box.horizontal.dp, vertical = box.vertical.dp + extraVertical)
    }

@Composable
internal fun StoryRow(row: WrappedFeed.Block.Row, accent: Color, ground: Color) {
    val ink = readableOn(row.box?.let { Color(it.color).compositeOver(ground) } ?: ground, accent)
    Row(
        Modifier.fillMaxWidth().wrapIn(row.box, extraVertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            row.rank,
            color = ink,
            style = storyStyle(22.sp, 400),
            textAlign = TextAlign.Center,
            modifier = Modifier.width(36.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                row.name,
                color = ink,
                style = storyStyle(19.sp, 800),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            row.detail?.let {
                Text(it, color = ink, style = storyStyle(15.sp, 400), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun StoryCovers(urls: List<String>) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
    ) {
        if (urls.size == 1) {
            Artwork(url = urls.first(), title = "", modifier = Modifier.size(220.dp), corner = FluidRadius.Card, decodeSize = 220.dp)
        } else {
            urls.take(4).forEach { url ->
                Artwork(url = url, title = "", modifier = Modifier.size(72.dp), corner = FluidRadius.Small, decodeSize = 72.dp)
            }
        }
    }
}

/** The minutes, counted up from nothing as the story opens; with reduced motion, the number. Never off the screen. */
@Composable
internal fun CountUp(value: Long, accent: Color, reduced: Boolean, modifier: Modifier = Modifier) {
    val shown = remember { Animatable(if (reduced) value.toFloat() else 0f) }
    val scale = LocalFluidMotionPolicy.current.specScale
    LaunchedEffect(value, reduced) {
        if (reduced) {
            shown.snapTo(value.toFloat())
        } else {
            shown.animateTo(value.toFloat(), tween((COUNT_MS * scale).toInt(), easing = FluidMotion.EaseOut))
        }
    }
    val numbers = remember { NumberFormat.getIntegerInstance() }
    FluidManifestoText(
        numbers.format(shown.value.toLong()),
        style = FluidTextStyles.manifestoNumeric,
        color = accent,
        textAlign = TextAlign.Center,
        maxLines = 1,
        modifier = modifier,
    )
}

private const val COUNT_MS = 1_800

@Composable
private fun SongPill(
    song: WrappedFeed.Song, ink: Color, addsToQueue: Boolean, queued: Boolean, pending: Boolean, onPlay: () -> Unit,
) {
    val playLabel = stringResource(
        when {
            queued -> R.string.wrapped_song_queued
            addsToQueue -> R.string.wrapped_queue_song
            else -> R.string.wrapped_play_song
        },
        song.name,
    )
    Row(
        Modifier
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .widthIn(max = FluidStoriesDefaults.ContentMaxWidth)
            .fillMaxWidth()
            .clip(FluidCapsuleShape)
            .background(ink.copy(alpha = 0.12f))
            .fluidPressable(onClick = onPlay, enabled = !queued && !pending, role = Role.Button)
            .semantics(mergeDescendants = true) {
                contentDescription = playLabel
                // Said when it changes to «… added to the queue».
                liveRegion = LiveRegionMode.Polite
            }
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(
            url = song.cover,
            title = song.name,
            modifier = Modifier.size(40.dp).clip(CircleShape),
            corner = 20.dp,
            decodeSize = 40.dp,
        )
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(
                song.name,
                color = ink,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (song.artist.isNotBlank()) {
                Text(
                    song.artist,
                    color = ink,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Icon(
            when {
                queued -> PhosphorIcons.Regular.Check
                addsToQueue -> PhosphorIcons.Regular.Queue
                else -> PhosphorIcons.Fill.Play
            },
            contentDescription = null,
            tint = ink,
            modifier = Modifier.padding(end = 10.dp).size(20.dp),
        )
    }
}

/** Opaque text for Spotify content and the exported image, with the highest contrast on [ground]. */
internal fun blackOrWhiteOn(ground: Color): Color {
    val light = ground.luminance() + 0.05f
    return if (light / 0.05f >= 1.05f / light) Color.Black else Color.White
}

/** [preferred] if it reads on [ground] (4.5:1), otherwise black or white, whichever does. */
internal fun readableOn(ground: Color, preferred: Color): Color {
    fun contrast(a: Color, b: Color): Float {
        val la = a.luminance() + 0.05f
        val lb = b.luminance() + 0.05f
        return if (la > lb) la / lb else lb / la
    }
    if (contrast(preferred.compositeOver(ground), ground) >= 4.5f) return preferred
    return blackOrWhiteOn(ground)
}
