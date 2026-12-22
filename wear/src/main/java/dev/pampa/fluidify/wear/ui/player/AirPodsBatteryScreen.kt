package dev.pampa.fluidify.wear.ui.player

import android.os.SystemClock
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Fill
import com.adamglin.phosphoricons.fill.Lightning
import dev.antigravity.fluidengine.wear.ambient.LocalFluidWearAmbient
import dev.pampa.fluidify.wear.ui.common.WatchList
import dev.pampa.fluidify.wear.ui.common.WatchRow
import dev.pampa.fluidify.wear.R
import dev.pampa.fluidify.wear.link.AirPodsBatteryReceipt
import dev.pampa.fluidify.wear.link.LinkStatus
import dev.pampa.fluidify.wear.link.PhoneAccountSession
import dev.pampa.fluidify.wear.playback.PlaybackControls
import dev.pampa.fluidify.wear.protocol.PlaybackSource
import dev.pampa.fluidify.wear.ui.common.screenStarted
import dev.pampa.fluidify.wear.ui.theme.WearDimens
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow

/** Read-only: opening this screen never calls PlaybackControls or asks the phone for telemetry. */
@Composable
fun AirPodsBatteryScreen(controls: PlaybackControls) {
    val now by controls.nowPlaying.collectAsStateWithLifecycle()
    AirPodsBatteryContent(rememberAirPodsBatteryModel(controls), when {
        now.snapshot?.source == PlaybackSource.WATCH -> R.string.wf_i15_phone_headphones_only
        now.link != LinkStatus.CONNECTED -> R.string.wf_i15_phone_unavailable
        else -> R.string.wf_i15_no_fresh_reading
    })
}

/** The reading the phone last sent, for as long as it holds: what the screen shows, and what offers it. */
@Composable
internal fun rememberAirPodsBatteryModel(controls: PlaybackControls): AirPodsBatteryModel {
    val now by controls.nowPlaying.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val accounts = remember(context) { PhoneAccountSession.forContext(context) }
    val account by accounts.scope.collectAsStateWithLifecycle()
    val started = screenStarted()
    val ambient = LocalFluidWearAmbient.current
    var expiry by remember { mutableIntStateOf(0) }
    val receipt = now.received?.airPodsBatteryReceipt
    val leaseValid by (receipt?.lease?.current ?: remember { MutableStateFlow(false) }).collectAsStateWithLifecycle()
    val elapsed = SystemClock.elapsedRealtime()
    val model = remember(now, account, started, ambient.isAmbient, ambient.updateTick, expiry, leaseValid) {
        airPodsBatteryModel(now.received, now.link, account?.session, System.currentTimeMillis(), elapsed)
    }
    // One deadline per observed component, only while visible. This expires local display;
    // it neither polls the sensor/link nor keeps the watch or phone awake.
    LaunchedEffect(receipt, account, now.link, started, ambient.isAmbient, expiry, leaseValid) {
        if (started && !ambient.isAmbient && model.available) {
            val next = listOfNotNull(receipt?.leftExpiresAtElapsedMs, receipt?.rightExpiresAtElapsedMs,
                receipt?.caseExpiresAtElapsedMs).filter { it > SystemClock.elapsedRealtime() }.minOrNull()
            if (next != null) {
                delay((next - SystemClock.elapsedRealtime()).coerceAtLeast(1))
                expiry++
            }
        }
    }
    return model
}

@Composable
internal fun AirPodsBatteryContent(model: AirPodsBatteryModel, unavailable: Int) {
    WatchList(title = stringResource(R.string.orologio_battery_airpods)) {
        item(key = "phone-headphones") {
            WatchRow(title = stringResource(R.string.wf_i15_airpods),
                subtitle = stringResource(if (model.available) R.string.wf_i15_from_phone else unavailable),
                subtitleMaxLines = WearDimens.ExplanationLines)
        }
        item(key = "left") { BatteryRow(R.string.wf_i15_left, model.left, model.leftCharging, AirPodsBatteryReceipt.Component.LEFT in model.stale) }
        item(key = "right") { BatteryRow(R.string.wf_i15_right, model.right, model.rightCharging, AirPodsBatteryReceipt.Component.RIGHT in model.stale) }
        // A case never observed is absent, never a made-up zero or a claim it is connected.
        model.case?.let { percent ->
            item(key = "case") {
                BatteryRow(R.string.wf_i15_case, percent, model.caseCharging, AirPodsBatteryReceipt.Component.CASE in model.stale)
            }
        }
    }
}

/**
 * A row with the phone's battery ring as its icon: same colours, same threshold, same bolt. A
 * reading nobody has renewed in five minutes stays, faded, and says it is one, to TalkBack too.
 */
@Composable
private fun BatteryRow(label: Int, percent: Int?, charging: Boolean, stale: Boolean) {
    val unknown = stringResource(R.string.wf_i15_unknown)
    WatchRow(
        title = stringResource(label),
        subtitle = when {
            percent == null -> stringResource(R.string.orologio_unknown_short)
            stale -> stringResource(
                R.string.two_parts,
                stringResource(R.string.wf_i15_percent, percent),
                stringResource(R.string.orologio_battery_stale),
            )
            charging -> stringResource(
                R.string.two_parts,
                stringResource(R.string.wf_i15_percent, percent),
                stringResource(R.string.orologio_charging),
            )
            else -> stringResource(R.string.wf_i15_percent, percent)
        },
        subtitleMaxLines = WearDimens.ExplanationLines,
        leading = { BatteryRing(percent, charging) },
        modifier = Modifier.alpha(if (stale) StaleAlpha else 1f).semantics {
            liveRegion = LiveRegionMode.Polite
            // Two dashes read aloud say nothing.
            if (percent == null) stateDescription = unknown
        },
    )
}

@Composable
private fun BatteryRing(percent: Int?, charging: Boolean) {
    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = RingTrackAlpha)
    val fill = if (percent != null && percent <= LOW_PERCENT) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    Box(
        modifier = Modifier.size(RingSize).drawBehind {
            val width = RingStroke.toPx()
            inset(width / 2) {
                val stroke = Stroke(width = width, cap = StrokeCap.Round)
                drawArc(track, 0f, 360f, useCenter = false, style = stroke)
                if (percent != null && percent > 0) drawArc(fill, -90f, 360f * percent / 100f, useCenter = false, style = stroke)
            }
        },
        contentAlignment = Alignment.Center,
    ) {
        if (charging && percent != null) {
            Icon(PhosphorIcons.Fill.Lightning, contentDescription = null, tint = fill, modifier = Modifier.size(RingBolt))
        }
    }
}

/** At this percentage and under, the ring is red: the phone's own threshold (AirPodsBattery.kt). */
internal const val LOW_PERCENT = 25
private const val StaleAlpha = 0.6f
private val RingSize = 34.dp
private val RingStroke = 4.dp
private val RingBolt = 14.dp
private const val RingTrackAlpha = 0.14f
