package dev.pampa.fluidify.wear.link

import android.content.Context
import dev.pampa.fluidify.wear.protocol.PlaybackSnapshot
import dev.pampa.fluidify.wear.protocol.WearCodec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import java.io.File
import kotlin.math.abs

/** A snapshot from the phone and the moment it arrived, on this watch's clock. */
@Serializable
data class ReceivedSnapshot(
    val snapshot: PlaybackSnapshot,
    val receivedAtMs: Long,
    /** How far ahead the watch's clock was of the phone's when this arrived; see [ClockOffset]. */
    val clockOffsetMs: Long? = null,
    /** Process-local receipt; optimistic copy preserves it, disk never restores it. */
    @kotlinx.serialization.Transient
    val airPodsBatteryReceipt: AirPodsBatteryReceipt? = null,
)

/**
 * The last thing the phone said about what is playing.
 *
 * Kept on disk as well as in memory, because the watch app is opened cold far
 * more often than it is left open: the first frame should show the song that
 * was playing, not a spinner waiting for Bluetooth. A snapshot older than the
 * one held is ignored ([PlaybackSnapshot.seq] only grows), which is what makes a
 * late delivery of a stale DataItem harmless.
 */
class WatchState(private val file: File) {

    constructor(context: Context) : this(File(context.filesDir, "last-snapshot.json"))

    private val airPodsBatteries = AirPodsBatteryReceiver()
    private val _current = MutableStateFlow(load())

    val current: StateFlow<ReceivedSnapshot?> = _current.asStateFlow()

    /** Told of every snapshot accepted, for the surfaces outside the app. */
    @Volatile
    var onAccepted: ((ReceivedSnapshot) -> Unit)? = null

    private val offset = dev.pampa.fluidify.wear.protocol.logic.ClockOffset()
    @Volatile private var clockOffsetMs: Long? = null

    /**
     * Learns the phone's clock from a message. The estimate is kept exactly, but the state is only
     * re-emitted when it moved by [CLOCK_STEP_MS] or more from the one the screens hold: every hello
     * and ack lands here, and a few milliseconds of drift in the estimate are no news worth a
     * recomposition of everything that shows what is playing (the position is extrapolated from
     * this offset, and 50 ms of it is below what a progress ring can show).
     */
    @Synchronized fun observeClock(sentAtRemoteMs: Long, receivedAtMs: Long = System.currentTimeMillis(),
        elapsedAtMs: Long = android.os.SystemClock.elapsedRealtime()) {
        if (sentAtRemoteMs <= 0) return
        airPodsBatteries.observeClock(sentAtRemoteMs, receivedAtMs, elapsedAtMs)
        val estimate = offset.observe(sentAtRemoteMs, receivedAtMs)
        clockOffsetMs = estimate
        _current.update { held ->
            val shown = held?.clockOffsetMs
            if (held == null) null else {
                val receipt = receiptOf(held, receivedAtMs, elapsedAtMs)
                val displayOffset = if (shown != null && abs(estimate - shown) < CLOCK_STEP_MS) shown else estimate
                if (displayOffset == shown && receipt == held.airPodsBatteryReceipt) held
                else held.copy(clockOffsetMs = displayOffset, airPodsBatteryReceipt = receipt)
            }
        }
    }

    @Synchronized fun beginAirPodsBatteryContact(node: String, wallMs: Long = System.currentTimeMillis(),
        elapsedMs: Long = android.os.SystemClock.elapsedRealtime()) {
        airPodsBatteries.beginContact(node, wallMs, elapsedMs)
    }

    @Synchronized fun confirmAirPodsBatteryContact(remoteMs: Long, node: String,
        wallMs: Long = System.currentTimeMillis(), elapsedMs: Long = android.os.SystemClock.elapsedRealtime()) {
        airPodsBatteries.confirmContact(node, remoteMs, wallMs, elapsedMs)
        _current.update { held ->
            held?.copy(airPodsBatteryReceipt = airPodsBatteries.accept(held.snapshot, wallMs, elapsedMs))
        }
    }

    /** A live account ingress, after PhoneAccountSession accepted its ordering/correlation. */
    @Synchronized fun observeAirPodsBatteryAccount(account: dev.pampa.fluidify.wear.protocol.AccountState,
        receivedAtMs: Long = System.currentTimeMillis(), elapsedAtMs: Long = android.os.SystemClock.elapsedRealtime()) {
        airPodsBatteries.observeAccount(account)
        _current.update { held -> held?.copy(airPodsBatteryReceipt = receiptOf(held, receivedAtMs, elapsedAtMs)) }
    }

    /**
     * The battery of the state already held, looked at again. Read when it was new, it stays read: it
     * is judged once more only when the clock or the account under it has changed. Judged at every
     * answer of the phone, a state more than five minutes old was thrown away, and an old reading,
     * which is shown as one, went with it.
     */
    private fun receiptOf(held: ReceivedSnapshot, wallMs: Long, elapsedMs: Long): AirPodsBatteryReceipt? =
        held.airPodsBatteryReceipt?.takeIf { it.isCurrent(wallMs, elapsedMs) }
            ?: airPodsBatteries.accept(held.snapshot, wallMs, elapsedMs)

    /**
     * Takes [snapshot] if it is newer than the one held. Synchronized: the listener's thread and
     * the main thread's catch-up both deliver, and a check-then-set between them could put an
     * older snapshot over a newer one.
     */
    @Synchronized
    fun accept(snapshot: PlaybackSnapshot, receivedAtMs: Long = System.currentTimeMillis(),
        elapsedAtMs: Long = android.os.SystemClock.elapsedRealtime()): Boolean {
        val held = _current.value
        // A phone whose clock went backwards restarts its counter lower; a snapshot sent well
        // after the held one is still news.
        val newer = held == null || snapshot.seq > held.snapshot.seq ||
            snapshot.sentAtEpochMs > held.snapshot.sentAtEpochMs + RESTART_GRACE_MS
        if (!newer) return false
        val received = ReceivedSnapshot(snapshot, receivedAtMs, clockOffsetMs ?: held?.clockOffsetMs ?: 0L,
            airPodsBatteries.accept(snapshot, receivedAtMs, elapsedAtMs))
        _current.value = received
        runCatching {
            // Playback remains cached. Battery values/authority do not survive a watch process.
            val cache = received.copy(snapshot = snapshot.copy(airPodsBattery = null), airPodsBatteryReceipt = null)
            file.writeBytes(WearCodec.encode(ReceivedSnapshot.serializer(), cache))
        }
        onAccepted?.invoke(received)
        return true
    }

    private fun load(): ReceivedSnapshot? = runCatching {
        if (!file.isFile) return null
        WearCodec.decodeOrNull(ReceivedSnapshot.serializer(), file.readBytes())?.let {
            it.copy(snapshot = it.snapshot.copy(airPodsBattery = null), airPodsBatteryReceipt = null)
        }
    }.getOrNull()

    private companion object {
        const val RESTART_GRACE_MS = 60_000L

        /** The least change of the clock estimate worth telling the screens about. */
        const val CLOCK_STEP_MS = 50L
    }
}
