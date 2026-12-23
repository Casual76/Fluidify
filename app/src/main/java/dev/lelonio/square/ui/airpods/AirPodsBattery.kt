// SPDX-License-Identifier: GPL-3.0-or-later
//
// The pictures of the earbuds and the case with a charge ring under each.
//
// Ported from LibrePods, Copyright (C) 2025 LibrePods contributors, GPL-3.0-or-later, pinned at
// 89356c08cea3db0b6b54792d9329d09a87cc85fa:
//   android/app/src/main/java/me/kavishdevar/librepods/presentation/components/BatteryView.kt
//   android/app/src/main/java/me/kavishdevar/librepods/presentation/components/BatteryIndicator.kt
//
// Kept from upstream: the layout (two equal columns no wider than 350 dp together, the picture
// centred over its indicator, 12 dp between them), the single indicator when both earbuds are
// within three points and in the same charging state, the 34 dp ring with a 4 dp round-capped
// stroke starting at twelve o'clock, the red fill at 25 % and under, the optimised-charging ring
// that stops at 80 % with its marker, and the bolt that scales in while charging.
//
// Changed here, and only this:
//  - colours come from the theme (accent and error instead of fixed greens and reds, the content
//    colour at low alpha for the track), and the bolt's motion from FluidMotion;
//  - the bolt and the L / R marks are not SF Pro glyphs: a Phosphor bolt, and the two letters the
//    app already translates, in a small disc. The case has no mark; it stands under its picture;
//  - a component that has not reported is "--" with no ring. Upstream draws 0 % for it, and an
//    empty ring is a reading of zero that nobody has taken;
//  - the case keeps its pair's last valid percentage, marked stale and without charging state;
//  - the pictures are nodpi resources laid out by their own aspect ratio.
package dev.lelonio.square.ui.airpods

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Fill
import com.adamglin.phosphoricons.fill.Lightning
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.lelonio.square.R
import dev.lelonio.square.airpods.BatteryValue
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.unit.isSpecified

/** AACP battery components, as the device numbers them. */
internal const val BatteryLeft = 4
internal const val BatteryRight = 2
internal const val BatteryCase = 8

/** AACP charging states that mean current is flowing (LibrePods `BatteryStatus`). */
private const val StatusCharging = 1
private const val StatusOptimizedCharging = 5

/** Dimming of a picture that stands for a device nobody is hearing from right now. */
internal const val AirPodsArtworkIdleAlpha = 0.38f

/** Fading of the ring and the percentage of a reading that is no longer current. Its label is not faded. */
internal const val AirPodsStaleReadingAlpha = 0.5f

/** Both earbuds read alike enough to be said once: upstream's rule, on received values only. */
internal fun earbudsReadAsOne(left: BatteryValue?, right: BatteryValue?): Boolean {
    val l = left?.percent ?: return false
    val r = right?.percent ?: return false
    return left.status == right.status && (l - r) in -3..3
}

/**
 * P10 (PRESTAZIONI.md, menu 1.f): the earbuds' pictures, decoded once for the process.
 *
 * `painterResource` decodes a PNG again in every new composition that asks for it, and the quick pane
 * is a new composition each time it opens: two decodes of 1.4 and 1.9 ms in the first frame of the
 * pane, measured, for pictures the capsule beside it had already decoded. Kept by resource and density,
 * a few megabytes at most; anything that is not a bitmap is left to `painterResource`.
 */
private object AirPodsPictures {
    private val cache = object : android.util.LruCache<String, androidx.compose.ui.graphics.ImageBitmap>(PictureCacheBytes) {
        override fun sizeOf(key: String, value: androidx.compose.ui.graphics.ImageBitmap) = value.width * value.height * 4
    }

    fun painter(resources: android.content.res.Resources, id: Int): androidx.compose.ui.graphics.painter.Painter? {
        val key = "$id@${resources.configuration.densityDpi}"
        val bitmap = cache.get(key) ?: runCatching {
            androidx.compose.ui.graphics.ImageBitmap.imageResource(resources, id)
        }.getOrNull()?.also { cache.put(key, it) } ?: return null
        return androidx.compose.ui.graphics.painter.BitmapPainter(bitmap)
    }
}

private const val PictureCacheBytes = 12 * 1024 * 1024

/** Shared by the capsule, battery and both copies of each listening-mode mark. */
@Composable
internal fun airPodsPainter(resource: Int): androidx.compose.ui.graphics.painter.Painter {
    val resources = androidx.compose.ui.platform.LocalResources.current
    val density = resources.configuration.densityDpi
    return androidx.compose.runtime.remember(resource, resources, density) {
        AirPodsPictures.painter(resources, resource)
    } ?: painterResource(resource)
}

/** One picture, as wide as it is given and as tall as its own proportions make it. */
@Composable
internal fun AirPodsPicture(resource: Int, modifier: Modifier = Modifier, live: Boolean = true,
    tag: String? = null) {
    val painter = airPodsPainter(resource)
    val size = painter.intrinsicSize
    val ratio = if (size.width > 0f && size.height > 0f) size.width / size.height else 1f
    Image(
        painter = painter,
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = modifier.aspectRatio(ratio)
            .then(if (tag == null) Modifier else Modifier.testTag(tag))
            .alpha(if (live) 1f else AirPodsArtworkIdleAlpha),
    )
}

/**
 * The ring, the bolt and the percentage of one received reading.
 *
 * A stale reading is faded, has a short label and can never carry a charging state.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun AirPodsBatteryIndicator(
    percent: Int,
    status: Int,
    modifier: Modifier = Modifier,
    side: String? = null,
    stale: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val fill = if (percent > 25) dev.lelonio.square.ui.actionAccent(word = false) else scheme.error
    val track = LocalContentColor.current.copy(alpha = 0.14f)
    val charging = !stale && (status == StatusCharging || status == StatusOptimizedCharging)
    val bolt by animateFloatAsState(
        targetValue = if (charging) 1f else 0f,
        animationSpec = FluidMotion.standard(),
        label = "airpods battery bolt",
    )

    val fade = if (stale) AirPodsStaleReadingAlpha else 1f
    Column(modifier.padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.padding(bottom = 4.dp).alpha(fade), contentAlignment = Alignment.Center) {
            val strokeWidthPx = with(LocalDensity.current) { 4.dp.toPx() }
            val gapFromCenterPx = with(LocalDensity.current) { 8.sp.toPx() }
            val optimizedLimit = 0.8f
            val progress = percent.coerceIn(0, 100) / 100f

            Canvas(Modifier.size(BatteryRingSize).testTag("airpods-ring")) {
                // A stroke straddles the path. Keep both halves inside the layer.
                inset(strokeWidthPx / 2) {
                    val startAngle = -90f
                    val stroke = Stroke(width = strokeWidthPx, cap = StrokeCap.Round)
                    val radius = size.minDimension / 2

                    if (!stale && status == StatusOptimizedCharging && progress <= optimizedLimit) {
                        drawArc(track, startAngle, 360f * optimizedLimit, useCenter = false, style = stroke)
                        drawArc(fill, startAngle, 360f * min(progress, optimizedLimit), useCenter = false, style = stroke)

                        // The marker at 80 %, from the ring toward the centre.
                        val angleRad = Math.toRadians((startAngle + 360f * optimizedLimit).toDouble())
                        val arcRadius = radius - strokeWidthPx
                        val outerX = center.x + arcRadius * cos(angleRad).toFloat()
                        val outerY = center.y + arcRadius * sin(angleRad).toFloat()
                        val dirX = center.x - outerX
                        val dirY = center.y - outerY
                        val length = sqrt(dirX * dirX + dirY * dirY)
                        val normX = dirX / length
                        val normY = dirY / length
                        drawLine(
                            color = if (percent >= 80) fill else track,
                            start = Offset(outerX - normX * strokeWidthPx / 2, outerY - normY * strokeWidthPx / 2),
                            end = Offset(center.x - normX * gapFromCenterPx, center.y - normY * gapFromCenterPx),
                            strokeWidth = strokeWidthPx,
                            cap = StrokeCap.Round,
                        )
                    } else {
                        drawArc(track, 0f, 360f, useCenter = false, style = stroke)
                        drawArc(fill, startAngle, 360f * progress, useCenter = false, style = stroke)
                    }
                }
            }

            if (charging) Icon(
                PhosphorIcons.Fill.Lightning,
                contentDescription = null,
                tint = fill,
                modifier = Modifier.size(14.dp).graphicsLayer { scaleX = bolt; scaleY = bolt },
            )
        }

        Spacer(Modifier.height(4.dp))

        FlowRow(Modifier.alpha(fade), horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (side != null) SideMark(side)
            Text(
                stringResource(R.string.airpods_feature_percent, percent),
                modifier = Modifier.width(IntrinsicSize.Max),
                style = MaterialTheme.typography.labelLarge,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
        }
        if (stale) Text(stringResource(R.string.airpods_header_not_live),
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

/** The same footprint as an indicator, for a component that has not reported: no ring, "--". */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun AirPodsBatteryUnknown(modifier: Modifier = Modifier, side: String? = null) {
    Column(modifier.padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.padding(bottom = 4.dp).size(BatteryRingSize))
        Spacer(Modifier.height(4.dp))
        FlowRow(Modifier.alpha(0.5f), horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (side != null) SideMark(side)
            Text(stringResource(R.string.airpods_ui_missing), style = MaterialTheme.typography.labelLarge,
                textAlign = TextAlign.Center, maxLines = 1)
        }
    }
}

private val BatteryRingSize: Dp = 34.dp

/** "L" or "R" in a disc, where upstream prints a circled SF Pro letter. */
@Composable
private fun SideMark(letter: String) {
    val scheme = MaterialTheme.colorScheme
    val size = 16.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
    Box(Modifier.size(size).background(scheme.inverseSurface, CircleShape), contentAlignment = Alignment.Center) {
        Text(letter, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold,
            color = scheme.inverseOnSurface, maxLines = 1,
            modifier = Modifier.clearAndSetSemantics { })
    }
}

/**
 * LibrePods' `BatteryView` on the facts of [s].
 *
 * Read aloud as one sentence per component; the pictures are decoration. While nothing in this
 * session vouches for the device (not connected, or a model nobody reported) the pictures are
 * dimmed, and they are the placeholder when the model is unknown.
 *
 * @param pictureMax how tall a picture is, where the room is little; the charge under it is never made smaller. At 0
 *   there are no pictures.
 */
@Composable
internal fun AirPodsBatteryView(s: AirPodsUiState, modifier: Modifier = Modifier,
    pictureMax: Dp = Dp.Unspecified) {
    // One height for both, and not a largest one: with nothing under them the earbuds came out a third of the case (M-2).
    val picture = if (pictureMax.isSpecified) Modifier.height(pictureMax) else Modifier.fillMaxWidth()
    val pictured = !pictureMax.isSpecified || pictureMax > 0.dp
    val choice = s.artworkChoice()
    val live = choice.known && s.homeVisible
    val left = s.batteryReading(BatteryLeft)
    val right = s.batteryReading(BatteryRight)
    val case = s.caseBatteryReading()
    val single = left?.live == right?.live && earbudsReadAsOne(left?.value, right?.value)
    // Room for two readings side by side when the text is large. Never by what they say: the
    // pictures would change size by themselves as the two charges come closer or move apart.
    // Without pictures there is nothing to move, and the room goes to the side that has two of them to say.
    val earbudWeight = when {
        !pictured -> if (single) 1f else 1.5f
        LocalDensity.current.fontScale > 1.3f -> 2f
        else -> 1f
    }
    val leftLetter = stringResource(R.string.airpods_ui_left_short)
    val rightLetter = stringResource(R.string.airpods_ui_right_short)
    val spoken = listOf(
        R.string.airpods_feature_left to left, R.string.airpods_feature_right to right,
    ).map { (name, value) ->
        value?.value?.percent?.let { stringResource(R.string.airpods_feature_battery_accessibility, stringResource(name), it) +
            if (value.live) "" else " " + stringResource(R.string.airpods_header_not_live) }
            ?: (stringResource(name) + " " + stringResource(R.string.airpods_ui_missing))
    }.joinToString(". ") + ". " + stringResource(R.string.airpods_feature_case) + " " +
        (case?.let { stringResource(R.string.airpods_feature_percent, it.percent) +
            if (!it.live) " " + stringResource(R.string.airpods_header_not_live) else "" }
            ?: stringResource(R.string.airpods_ui_missing))

    Box(modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = spoken },
        contentAlignment = Alignment.Center) {
        Row(
            Modifier.widthIn(max = 350.dp).height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(earbudWeight).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // Its own height when it is given: shared out, some of it went to the empty readings under it.
                if (pictured) Box((if (pictureMax.isSpecified) Modifier.height(pictureMax) else Modifier.weight(1f))
                    .fillMaxWidth(), contentAlignment = Alignment.Center) {
                    AirPodsPicture(choice.artwork.buds, picture, live, "airpods-picture-buds")
                }
                Box(Modifier.fillMaxWidth().testTag("airpods-battery-earbuds"), contentAlignment = Alignment.Center) {
                    if (single && left != null && right != null) {
                        // The lower of the two, as upstream: the pair lasts as long as its weaker side.
                        AirPodsBatteryIndicator(min(left.value.percent ?: 0, right.value.percent ?: 0), left.value.status,
                            Modifier.testTag("airpods-battery-pair"), stale = !left.live)
                    } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                        BatteryCell(left, leftLetter, Modifier.weight(1f).testTag("airpods-battery-$BatteryLeft"))
                        Spacer(Modifier.width(16.dp))
                        BatteryCell(right, rightLetter, Modifier.weight(1f).testTag("airpods-battery-$BatteryRight"))
                    }
                }
            }
            Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // Its own height when it is given: shared out, some of it went to the empty readings under it.
                if (pictured) Box((if (pictureMax.isSpecified) Modifier.height(pictureMax) else Modifier.weight(1f))
                    .fillMaxWidth(), contentAlignment = Alignment.Center) {
                    AirPodsPicture(choice.artwork.case, picture, live && case?.live == true,
                        "airpods-picture-case")
                }
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (case != null) AirPodsBatteryIndicator(case.percent, case.status,
                        Modifier.testTag("airpods-battery-$BatteryCase"), stale = !case.live)
                    else AirPodsBatteryUnknown(Modifier.testTag("airpods-battery-$BatteryCase"))
                }
            }
        }
    }
}

@Composable
private fun BatteryCell(reading: BatteryReading?, side: String?, modifier: Modifier = Modifier) {
    val percent = reading?.value?.percent
    if (reading != null && percent != null) AirPodsBatteryIndicator(percent, reading.value.status, modifier, side,
        stale = !reading.live)
    else AirPodsBatteryUnknown(modifier, side)
}
