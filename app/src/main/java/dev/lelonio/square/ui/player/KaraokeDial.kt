package dev.lelonio.square.ui.player

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Fill
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.fill.MicrophoneStage
import com.adamglin.phosphoricons.regular.MicrophoneStage
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasBackdrop
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.currentGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.glassControlSurface
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.LocalFluidHaptics
import dev.lelonio.square.R
import dev.lelonio.square.ui.components.controlTintOnPhoto
import dev.lelonio.square.ui.theme.LocalOnPicture
import kotlin.math.roundToInt

/**
 * How much of the singing to take away.
 *
 * Built in Fluidify on the Fluid Engine building blocks: [glassControlSurface] drives the
 * capsule's glass lens and native press response (without scaling a glass node from outside),
 * [FluidMotion.snappy] springs animate expansion and fill respecting [LocalFluidMotionPolicy],
 * [LocalFluidHaptics] provides open/close and drag-step feedback, and [lyricsPriorityVerticalDial]
 * arbitrates touches above the scrollable lyrics and player collapse drag.
 */
@Composable
fun KaraokeDial(
    amount: Float,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    /**
     * Bumped from outside to open it, for the times somebody arrives here on
     * purpose — tapping the badge over the cover is asking for this control,
     * and finding it closed would be arriving at the wrong place.
     */
    expandSignal: Int = 0,
) {
    var open by remember { mutableStateOf(false) }
    val change by rememberUpdatedState(onChange)
    val latest = rememberUpdatedState(amount)
    val openNow = remember { mutableStateOf(false) }
    val dragLevel = remember { mutableFloatStateOf(amount) }
    val lastDecile = remember { mutableIntStateOf((amount.coerceIn(0f, 1f) * 10f).roundToInt()) }
    val density = LocalDensity.current
    val haptics = LocalFluidHaptics.current
    val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
    val onPicture = LocalOnPicture.current

    // Closes itself after a moment's stillness, so nobody has to put it away.
    var lastTouch by remember { mutableLongStateOf(0L) }

    LaunchedEffect(expandSignal) {
        if (expandSignal > 0) {
            open = true
            openNow.value = true
            lastTouch = System.currentTimeMillis()
        }
    }

    LaunchedEffect(open, lastTouch) {
        if (!open) return@LaunchedEffect
        kotlinx.coroutines.delay(IDLE_MS)
        open = false
        openNow.value = false
    }

    val height by animateDpAsState(
        targetValue = if (open) OPEN_HEIGHT else CLOSED_SIZE,
        animationSpec = if (reducedMotion) snap() else FluidMotion.snappy(),
        label = "karaokeHeight",
    )
    val fill by animateFloatAsState(
        targetValue = if (open) amount.coerceIn(0f, 1f) else 0f,
        animationSpec = if (reducedMotion) snap() else FluidMotion.snappy(),
        label = "karaokeFill",
    )
    val travelPx = with(density) { OPEN_HEIGHT.toPx() } * 1.25f
    val label = stringResource(R.string.karaoke)
    val valueLabel = stringResource(R.string.wf_i13_karaoke_value, (amount.coerceIn(0f, 1f) * 100).roundToInt())
    val moreLabel = stringResource(R.string.wf_i13_karaoke_more)
    val lessLabel = stringResource(R.string.wf_i13_karaoke_less)
    val offLabel = stringResource(R.string.wf_i13_karaoke_off)
    val accessibleChange: (Float) -> Boolean = { value ->
        if (!value.isFinite()) false else {
            val bounded = value.coerceIn(0f, 1f).let { if (it < OFF_BELOW) 0f else it }
            if (bounded == latest.value) false else {
                change(bounded)
                true
            }
        }
    }
    // Tapping toggles the effect. Dragging still adjusts the amount from either
    // state, and an external expand signal only opens the control.
    var lastLevel by remember { mutableFloatStateOf(0.5f) }
    LaunchedEffect(amount) { if (amount > 0f) lastLevel = amount }
    val toggleKaraoke: () -> Unit = {
        val next = latest.value <= 0f
        change(if (next) lastLevel else 0f)
        open = next
        openNow.value = next
        lastTouch = System.currentTimeMillis()
        haptics.play(if (next) FluidHapticEvent.Open else FluidHapticEvent.Close)
    }

    Box(
        modifier
            .sizeIn(minWidth = TOUCH_TARGET, minHeight = TOUCH_TARGET)
            .semantics(mergeDescendants = true) {
                contentDescription = label
                stateDescription = valueLabel
                progressBarRangeInfo = ProgressBarRangeInfo(amount.coerceIn(0f, 1f), 0f..1f)
                onClick {
                    toggleKaraoke()
                    true
                }
                setProgress { accessibleChange(it) }
                customActions = listOf(
                    CustomAccessibilityAction(moreLabel) { accessibleChange(latest.value + 0.1f) },
                    CustomAccessibilityAction(lessLabel) { accessibleChange(latest.value - 0.1f) },
                    CustomAccessibilityAction(offLabel) { accessibleChange(0f) },
                )
            }
            .onKeyEvent { event ->
                val requested = when (event.key) {
                    Key.DirectionUp, Key.DirectionRight -> latest.value + 0.1f
                    Key.DirectionDown, Key.DirectionLeft -> latest.value - 0.1f
                    Key.MoveHome -> 0f
                    Key.MoveEnd -> 1f
                    else -> null
                }
                if (requested != null) {
                    if (event.type == KeyEventType.KeyDown) accessibleChange(requested)
                    true
                } else if (event.key == Key.Enter || event.key == Key.Spacebar || event.key == Key.NumPadEnter) {
                    if (event.type == KeyEventType.KeyUp) toggleKaraoke()
                    true
                } else false
            }
            .focusable()
            .lyricsPriorityVerticalDial(
                onDown = {
                    lastTouch = System.currentTimeMillis()
                    dragLevel.floatValue = latest.value
                    lastDecile.intValue = (latest.value.coerceIn(0f, 1f) * 10f).roundToInt()
                    openNow.value = open
                },
                onVerticalStep = { stepY, totalMoved, slop ->
                    if (!openNow.value && totalMoved >= slop) {
                        openNow.value = true
                        open = true
                        dragLevel.floatValue = latest.value
                        haptics.play(FluidHapticEvent.Open)
                    }
                    if (openNow.value) {
                        val previous = dragLevel.floatValue
                        var next = (previous - stepY / travelPx).coerceIn(0f, 1f)
                        if (next < OFF_BELOW) next = 0f
                        dragLevel.floatValue = next
                        val decile = (next * 10f).roundToInt()
                        if (previous > 0f && next == 0f) {
                            haptics.play(FluidHapticEvent.Threshold)
                        } else if (decile != lastDecile.intValue) {
                            haptics.play(FluidHapticEvent.DragTick)
                        }
                        lastDecile.intValue = decile
                        change(next)
                        lastTouch = System.currentTimeMillis()
                    }
                },
                onRelease = { wasTap ->
                    if (wasTap) toggleKaraoke()
                },
            ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Box(
            Modifier
                .width(CLOSED_SIZE)
                .height(height)
                .glassControlSurface(
                    backdrop = LocalFluidCanvasBackdrop.current ?: currentGlassBackdrop(),
                    shape = FluidCapsuleShape,
                    tint = if (onPicture) controlTintOnPhoto() else GlassDefaults.controlTint(),
                    optics = GlassDefaults.buttonOptics(),
                    // Not lit in the accent, as the translation button is not: the
                    // filled microphone says it is on, and the page's glyph on a pale
                    // accent taken from the cover would not be read.
                    selected = false,
                    interactive = true,
                )
                .clip(FluidCapsuleShape),
            contentAlignment = Alignment.BottomCenter,
        ) {
            if (fill > 0f) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(height * fill)
                        .background(GlassInk.copy(alpha = 0.24f)),
                )
            }

            Icon(
                if (amount > 0f) PhosphorIcons.Fill.MicrophoneStage
                else PhosphorIcons.Regular.MicrophoneStage,
                contentDescription = null,
                // The page's ink throughout: the filled glyph is what says it is
                // on, and a coloured one competed with the artwork behind it.
                tint = GlassInk,
                modifier = Modifier
                    .align(if (open) Alignment.BottomCenter else Alignment.Center)
                    .padding(bottom = if (open) 11.dp else 0.dp)
                    .size(20.dp),
            )
        }
    }
}

private val CLOSED_SIZE = 44.dp
private val TOUCH_TARGET = 48.dp
private val OPEN_HEIGHT = 136.dp

/** How long it stays open with nothing happening. */
private const val IDLE_MS = 2_600L

/** Under this there is nothing left to hear, so it reads as off. */
private const val OFF_BELOW = 0.04f
