// SPDX-License-Identifier: GPL-3.0-or-later
//
// The listening-mode selector: a pill of marks with a thumb that can be dragged along it.
//
// Ported from LibrePods, Copyright (C) 2025 LibrePods contributors, GPL-3.0-or-later, pinned at
// 89356c08cea3db0b6b54792d9329d09a87cc85fa:
//   android/app/src/main/java/me/kavishdevar/librepods/presentation/components/NoiseControlSettings.kt
//     (the `DesignSystem.Apple` branch: the one with the draggable thumb)
//   android/app/src/main/java/me/kavishdevar/librepods/presentation/components/NoiseControlButton.kt
//
// Kept from upstream: the 60 dp pill, one equal slot per mode in the order Off, Transparency,
// Adaptive, Noise Cancellation, the 40 dp marks, the thumb inset by 3 dp, the 1 dp dividers inset
// by 10 dp that disappear beside the thumb, the labels under the pill, the horizontal `draggable`
// clamped to the pill with the release rounding to the nearest slot, and a low-bounce spring.
//
// Changed here: shared effective state owns selection (local accepted intent, then RX), with a
// waiting ring for the in-flight request. The draggable stays on the pill, above clickable marks in the
// pointer ancestry. During a drag the thumb follows the finger directly; after release it follows
// the effective state. A later contradictory RX animates it to the newly effective slot.
// Model filtering, theme colours, FluidMotion and the capsule shape remain Fluidify's adapters.
package dev.lelonio.square.ui.airpods

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.fluidRowPressable
import dev.lelonio.square.R
import dev.lelonio.square.airpods.ListeningMode
import kotlin.math.roundToInt

/** Upstream's reading order of the modes, whatever order the wire values are in. */
internal val noiseControlOrder: List<ListeningMode> =
    listOf(ListeningMode.OFF, ListeningMode.TRANSPARENCY, ListeningMode.ADAPTIVE, ListeningMode.ANC)

/** The slot a release at [offsetPx] lands on: the nearest one, inside the pill. */
internal fun noiseControlSlot(offsetPx: Float, slotWidthPx: Float, count: Int): Int =
    if (slotWidthPx <= 0f || count <= 0) 0 else (offsetPx / slotWidthPx).roundToInt().coerceIn(0, count - 1)

/**
 * @param modes the modes this device has, in any order; drawn in [noiseControlOrder].
 * @param effective the shared display value, including accepted local intent; null when unavailable.
 * @param onRequest returns the request for a mode, or null when that mode cannot be asked for
 *   now (or is already effective, which there is nothing to ask for). A slot without a request
 *   has no click action at all, and a release on it does nothing.
 * @param tagPrefix each slot is tagged "$tagPrefix-$wire".
 */
@Composable
internal fun AirPodsNoiseControl(
    modes: Collection<ListeningMode>,
    effective: ListeningMode?,
    onRequest: (ListeningMode) -> (() -> Unit)?,
    tagPrefix: String,
    modifier: Modifier = Modifier,
    // The selected local request carries a ring and an accessible pending state until settled.
    awaiting: ListeningMode? = null,
    /** Where every line counts, on a phone on its side: no air around it, and names on two lines at most. */
    tight: Boolean = false,
) {
    val shown = remember(modes) { noiseControlOrder.filter { it in modes } }
    if (shown.isEmpty()) return
    val ink = LocalContentColor.current
    val pill = ink.copy(alpha = 0.08f)
    val thumb = ink.copy(alpha = 0.18f)
    val divider = ink.copy(alpha = 0.12f)
    BoxWithConstraints(modifier.fillMaxWidth().padding(vertical = if (tight) 0.dp else 8.dp)) {
        val density = LocalDensity.current
        val count = shown.size
        val slotWidth = maxWidth / count
        val slotWidthPx = with(density) { slotWidth.toPx() }
        val measurer = rememberTextMeasurer()
        val labelStyle = MaterialTheme.typography.labelSmall
        val labels = shown.map { modeLabel(it.wire) }
        // A wide word only changes its own label. Measure using the actual
        // density/font scale, reserving a pixel for weighted-row rounding.
        val slotTextWidth = (slotWidthPx - with(density) { 4.dp.toPx() } - 1f).coerceAtLeast(1f)
        // The one name that can be shorter: where the whole of it has no room, it was cut in the middle of a word with
        // no hyphen, «Cancella / zione del / rumore» (G3-48). TalkBack always says the whole one.
        val shortNames = shown.map { if (it == ListeningMode.ANC) stringResource(R.string.settings_airpods_anc_short) else null }
        // Android finds no place to break some of these, and left «Trasparenz / a», «Geräusc / hunterdr / ückung» and
        // «Désactiv / é»: it is told where.
        val brokenNames = shown.map { mode ->
            stringResource(when (mode) {
                ListeningMode.OFF -> R.string.settings_airpods_off_broken
                ListeningMode.ANC -> R.string.settings_airpods_anc_broken
                ListeningMode.TRANSPARENCY -> R.string.settings_airpods_transparency_broken
                ListeningMode.ADAPTIVE -> R.string.settings_airpods_adaptive_broken
            })
        }
        val lines = remember(labels, shortNames, brokenNames, slotTextWidth, labelStyle, measurer, density, tight) {
            val bounds = Constraints(maxWidth = slotTextWidth.toInt().coerceAtLeast(1))
            /** The label on whole words, at least at the minimum size, or null and the style it came down to. */
            fun whole(label: String): Pair<String?, TextStyle> {
                val balanced = noiseControlLabelLines(label, slotTextWidth) {
                    measurer.measure(it, labelStyle).size.width.toFloat()
                }
                val width = measurer.measure(balanced, labelStyle).size.width
                val scale = (slotTextWidth / width.coerceAtLeast(1)).coerceIn(0.8f, 1f)
                val style = if (scale == 1f) labelStyle else labelStyle.copy(
                    fontSize = labelStyle.fontSize * scale, lineHeight = labelStyle.lineHeight * scale, letterSpacing = 0.sp)
                return balanced.takeIf { measurer.measure(it, style).size.width <= slotTextWidth } to style
            }
            labels.mapIndexed { index, label ->
                // Prefer whole words. If two lines no longer fit at the minimum size,
                // let Android break the original label using the active locale.
                val (balanced, style) = whole(label)
                if (balanced != null) return@mapIndexed balanced to style
                val localized = style.copy(lineBreak = LineBreak.Paragraph, hyphens = Hyphens.Auto)
                val broken = brokenNames[index]
                val short = shortNames[index]?.let(::whole)
                // A piece wider than its place is cut anywhere: then the short name, where there is one.
                val pieces = broken.replace("\u00AD", "- ").split(' ').maxOf { measurer.measure(it, localized).size.width }
                if ((short?.first == null || pieces <= slotTextWidth) &&
                    measurer.measure(broken, localized, constraints = bounds).lineCount <= if (tight && short?.first != null) 2 else 3) return@mapIndexed broken to localized
                short?.first?.let { it to short.second } ?: (label to style)
            }
        }
        val effectiveIndex = shown.indexOf(effective)
        val targetOffset = slotWidthPx * effectiveIndex.coerceAtLeast(0)

        var dragging by remember(shown) { mutableStateOf(false) }
        var dragOffset by remember(shown) { mutableFloatStateOf(0f) }
        val request by rememberUpdatedState(onRequest)
        val current by rememberUpdatedState(effective)

        // Read dragOffset directly in layout: no animation frame may trail the finger.
        val position = remember(shown) { Animatable(targetOffset) }
        val motion = FluidMotion.fluid<Float>()
        LaunchedEffect(targetOffset, dragging) {
            if (!dragging) position.animateTo(targetOffset, motion)
        }
        val thumbPresence by animateFloatAsState(
            targetValue = if (effectiveIndex >= 0) 1f else 0f,
            animationSpec = FluidMotion.standard(),
            label = "airpods noise control thumb presence",
        )
        Column(Modifier.fillMaxWidth()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(60.dp)
                    .testTag("$tagPrefix-track")
                    .background(pill, FluidCapsuleShape)
                    .draggable(
                        orientation = Orientation.Horizontal,
                        // Admission gates stay authoritative; pending never disables a gesture.
                        enabled = effectiveIndex >= 0 && shown.any { onRequest(it) != null },
                        state = rememberDraggableState { delta ->
                            if (dragging) dragOffset = (dragOffset + delta).coerceIn(0f, slotWidthPx * (count - 1))
                        },
                        onDragStarted = { start ->
                            // Only the thumb is picked up, as upstream: a movement that begins on
                            // another slot is not a drag of this control.
                            if (noiseControlSlot(start.x - slotWidthPx / 2f, slotWidthPx, count) == noiseControlSlot(position.value, slotWidthPx, count)) {
                                dragOffset = position.value
                                dragging = true
                                position.stop()
                            }
                        },
                        onDragStopped = {
                            if (dragging) {
                                val mode = shown[noiseControlSlot(dragOffset, slotWidthPx, count)]
                                position.snapTo(dragOffset)
                                // Dispatch before releasing the draft. Only the shared effective value
                                // may settle selection; dispatch itself is not an acceptance receipt.
                                if (mode != current) request(mode)?.invoke()
                                dragging = false
                            }
                        },
                    ),
            ) {
                Box(
                    Modifier
                        .width(slotWidth)
                        .fillMaxHeight()
                        .offset { IntOffset((if (dragging) dragOffset else position.value).roundToInt(), 0) }
                        .testTag("$tagPrefix-thumb")
                        .graphicsLayer { alpha = thumbPresence },
                ) {
                    Box(Modifier.fillMaxSize().padding(3.dp).background(thumb, FluidCapsuleShape))
                }
                Row(Modifier.fillMaxWidth()) {
                    shown.forEachIndexed { index, mode ->
                        if (index > 0) {
                            // A divider next to the thumb would cut into it.
                            val beside = effectiveIndex >= 0 && (effectiveIndex == index - 1 || effectiveIndex == index)
                            Box(
                                Modifier
                                    .padding(vertical = 10.dp)
                                    .width(1.dp)
                                    .fillMaxHeight()
                                    .alpha(if (beside) 0f else 1f)
                                    .background(divider),
                            )
                        }
                        val label = modeLabel(mode.wire)
                        val ask = onRequest(mode)
                        val isEffective = mode == effective
                        val pending = mode == awaiting
                        val pendingDescription = if (pending) stringResource(R.string.airpods_state_awaiting_confirmation) else null
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .testTag("$tagPrefix-${mode.wire}")
                                .semantics(mergeDescendants = true) {
                                    text = AnnotatedString(label)
                                    role = Role.RadioButton
                                    selected = isEffective
                                    if (pendingDescription != null) stateDescription = pendingDescription
                                    // The effective mode has nothing to ask for; that is not "disabled".
                                    if (ask == null && !isEffective) disabled()
                                }
                                // The effective mode stays legible while nothing can be asked for.
                                .alpha(if (ask != null || isEffective) 1f else 0.5f)
                                .then(if (pending) Modifier.border(1.5.dp, ink.copy(alpha = 0.7f), FluidCapsuleShape) else Modifier)
                                .fluidRowPressable(onClick = ask, shape = FluidCapsuleShape),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                painter = airPodsPainter(modeIconRes(mode.wire)),
                                contentDescription = null,
                                tint = ink,
                                modifier = Modifier.size(40.dp),
                            )
                        }
                    }
                }
            }

            Row(Modifier.fillMaxWidth().padding(top = if (tight) 0.dp else 4.dp).testTag("$tagPrefix-labels").clearAndSetSemantics { }) {
                lines.forEachIndexed { index, (text, style) ->
                    val mode = shown[index]
                    Text(text, style = style, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).testTag("$tagPrefix-label-${mode.wire}")
                            .fluidRowPressable(onClick = onRequest(mode), shape = FluidCapsuleShape)
                            .padding(horizontal = 2.dp))
                }
            }
        }
    }
}

/** Balance two lines at word boundaries before trying the platform's line breaker. */
internal fun noiseControlLabelLines(label: String, width: Float, measure: (String) -> Float): String {
    if (measure(label) <= width) return label
    val split = label.indices.filter { label[it] == ' ' }.minByOrNull {
        maxOf(measure(label.substring(0, it)), measure(label.substring(it + 1)))
    } ?: return label
    return label.replaceRange(split, split + 1, "\n")
}
