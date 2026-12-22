// SPDX-License-Identifier: GPL-3.0-or-later
// Frame layouts derived from LibrePods contributors (2025), pinned AACPManager.kt:507-559 and 1097-1190.
package dev.lelonio.square.airpods

/** Another device's Bluetooth address, or this phone's. In memory only: it has no readable form. */
internal class HostAddress private constructor(private val bytes: List<Byte>) {
    override fun equals(other: Any?) = other is HostAddress && other.bytes == bytes
    override fun hashCode() = bytes.hashCode()
    /** The two frames are documented with opposite byte orders, never seen on our own earbuds: an
     * address read backwards is still the same device. */
    fun names(other: HostAddress) = other.bytes == bytes || other.bytes == bytes.reversed()
    override fun toString() = "<private>"
    companion object {
        /** Null for an address that names nobody. */
        fun of(frame: ByteArray, from: Int, reversed: Boolean): HostAddress? {
            val bytes = frame.slice(from until from + 6).let { if (reversed) it.reversed() else it }
            return HostAddress(bytes).takeIf { bytes.any { it != 0.toByte() } && bytes.any { it != (-1).toByte() } }
        }
    }
}

/** Smart routing RX as decoded (0x0E audio source, 0x11 routing response, 0x2E connected devices).
 * It names other people's devices: it lives only between the decoder and the tracker of one
 * session, and is never published or printed. */
internal data class AudioRouting(val signal: RoutingSignal) : AacpEvent

/** What a smart-routing frame says, before anyone decides whether it concerns this phone. */
internal sealed interface RoutingSignal {
    /** 0x0E: who plays, on a call or with media. A frame that names no source is not evidence. */
    data class Source(val host: HostAddress) : RoutingSignal
    /** 0x2E: who is connected to the earbuds. Only a list: it says nothing about the audio. */
    data class Hosts(val all: Set<HostAddress>) : RoutingSignal
    /** 0x11 with SetOwnershipToFalse: the audio was taken from the device that receives it. */
    data object OwnershipTaken : RoutingSignal

    companion object {
        private val TAKEN = "SetOwnershipToFalse".toByteArray(Charsets.US_ASCII).toList()
        private const val OPACK_FALSE: Byte = 2

        fun parse(frame: ByteArray): RoutingSignal? = when (frame[4].toInt() and 255) {
            0x0e -> if (frame.size < 13 || frame[12].toInt() !in 1..2) null
                else HostAddress.of(frame, 6, reversed = true)?.let(::Source)
            0x2e -> {
                val count = frame.getOrNull(8)?.toInt()?.and(255) ?: 0
                if (count == 0 || frame.size < 9 + count * 8) null
                else List(count) { HostAddress.of(frame, 9 + it * 8, reversed = false) }
                    .takeIf { hosts -> null !in hosts && hosts.toSet().size == count }
                    ?.let { Hosts(it.filterNotNull().toSet()) }
            }
            0x11 -> {
                val text = frame.drop(12)
                val at = java.util.Collections.indexOfSubList(text, TAKEN)
                // OPACK writes the value right after its key: an explicit false takes nothing.
                if (at < 0 || text.getOrNull(at + TAKEN.size) == OPACK_FALSE) null else OwnershipTaken
            }
            else -> null
        }
    }
}

/** Decides, for one session, whether the audio left this phone. Android never tells an app the
 * phone's own Bluetooth address, so it is learnt only from certain evidence: a list with exactly
 * one connected device, which is the one receiving it. A list without that device proves the
 * lesson wrong, and nothing more is learnt in that session. Without certainty about both, who we
 * are and that the source is another device of the list, a named source proves nothing.
 * Nothing here is saved, traced or shown. */
internal class AudioRoutingTracker {
    private var self: HostAddress? = null
    private var contradicted = false
    private var connected = emptySet<HostAddress>()

    /** True: the audio is on another device. False: it is on this phone. Null: no proof either way. */
    fun moved(signal: RoutingSignal): Boolean? = when (signal) {
        is RoutingSignal.Hosts -> {
            connected = signal.all
            val known = self
            if (known != null && signal.all.none(known::names)) contradicted = true
            self = if (contradicted) null else known ?: signal.all.singleOrNull()
            null
        }
        is RoutingSignal.Source -> self?.let { us ->
            if (us.names(signal.host)) false else true.takeIf { connected.any(signal.host::names) }
        }
        RoutingSignal.OwnershipTaken -> true
    }
}
