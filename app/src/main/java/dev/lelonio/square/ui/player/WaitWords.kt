// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.player

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.lelonio.square.playback.NetworkWait
import dev.lelonio.square.playback.words

/**
 * What the music is waited for, in words, and null while it is not (B-20).
 *
 * The same the notification says, from the same place. The wheel round Play turns for a song that takes two seconds and
 * for one that has been waiting for a network since the station: this is what tells them apart.
 */
@Composable
internal fun waitWords(): String? {
    val missing by NetworkWait.missing.collectAsStateWithLifecycle()
    return missing?.let { stringResource(it.words) }
}

/** Said by itself when it comes: nobody asked for this silence. */
internal fun Modifier.saidByItself(): Modifier = semantics { liveRegion = LiveRegionMode.Polite }

/**
 * The words of the wait on the line of the two times, between them: it is empty all the way across, the times stand
 * still for the same reason, and nothing has to move to make room. With letters so large that the three do not fit, the
 * words go under them, on a line that is there only for as long as they are.
 *
 * @param longest the longer of the two times, which says how much of the line is theirs.
 */
@Composable
internal fun WithWaitWords(longest: String, modifier: Modifier = Modifier, bar: @Composable () -> Unit) {
    val now = waitWords()
    val shown = animateFloatAsState(if (now != null) 1f else 0f, FluidMotion.crossFade(220), label = "wait-words")
    // What was said last, while it goes.
    val last = remember { mutableStateOf(now) }
    if (now != null) last.value = now
    val style = MaterialTheme.typography.labelMedium
    val times = rememberTextMeasurer()
    Layout(
        contents = listOf(
            bar,
            {
                val words = now ?: last.value.takeIf { shown.value > 0f }
                if (words != null) Text(
                    words,
                    style = style,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.graphicsLayer { alpha = shown.value }.then(if (now != null) Modifier.saidByItself() else Modifier),
                )
            },
        ),
        modifier = modifier,
    ) { (bars, lines), constraints ->
        val under = bars.map { it.measure(constraints) }
        val width = under.maxOf { it.width }
        val height = under.maxOf { it.height }
        val line = lines.firstOrNull()
            ?: return@Layout layout(width, height) { under.forEach { it.place(0, 0) } }
        val aside = times.measure(longest, style.copy(fontFeatureSettings = "tnum")).size.width + TimesInset.roundToPx() + TimesGap.roundToPx()
        val between = (width - aside * 2).coerceAtLeast(0)
        val fits = line.maxIntrinsicWidth(constraints.maxHeight) <= between
        val words = line.measure(constraints.copy(minWidth = 0, minHeight = 0, maxWidth = if (fits) between else width))
        layout(width, if (fits) height else height + words.height) {
            under.forEach { it.place(0, 0) }
            words.place((width - words.width) / 2, if (fits) height - words.height else height)
        }
    }
}

/** Where the engine's times begin, in from the two ends of its bar. */
private val TimesInset = 10.dp

/** The least between a time and the words. */
private val TimesGap = 8.dp
