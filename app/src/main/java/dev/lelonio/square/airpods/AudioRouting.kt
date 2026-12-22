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
 * phone's own Bluetooth address, so it takes two pieces of evidence: a list with exactly one
 * connected device, which should be the one receiving it, and then a source that names that device
 * while our own music plays. The list alone is not enough: the first one may have left before our
 * link was counted, and name only the other device.
 * Three things prove the lesson wrong, and nothing more is learnt in that session: a list without
 * that device; another device of the list named while our own music plays, before any confirmation;
 * the person pressing Play after a pause made for a source, and the same source being named again.
 * Without certainty about both, who we are and that the source is another device
 * of the list, a named source proves nothing. Nothing here is saved, traced or shown. */
internal class AudioRoutingTracker {
    private var self: HostAddress? = null
    private var confirmed = false
    private var contradicted = false
    private var connected = emptySet<HostAddress>()
    private var taker: HostAddress? = null
    private var disputed: HostAddress? = null

    /** True: the audio is on another device. False: it is on this phone. Null: no proof either way. */
    fun moved(signal: RoutingSignal, ourMusicPlays: Boolean = false): Boolean? = when (signal) {
        is RoutingSignal.Hosts -> {
            connected = signal.all
            val known = self
            if (known != null && signal.all.none(known::names)) distrust()
            else if (!contradicted) self = known ?: signal.all.singleOrNull()
            null
        }
        is RoutingSignal.Source -> named(signal.host, ourMusicPlays)
        RoutingSignal.OwnershipTaken -> { taker = null; true }
    }

    private fun named(host: HostAddress, ourMusicPlays: Boolean): Boolean? {
        val us = self ?: return null
        if (us.names(host)) {
            if (ourMusicPlays) { confirmed = true; disputed = null }
            return false.takeIf { confirmed }
        }
        // Our music is heard, and somebody else is named before us: that one may well be us.
        if (disputed?.names(host) == true ||
            !confirmed && ourMusicPlays && connected.any(host::names)) distrust()
        if (!confirmed || connected.none(host::names)) return null
        taker = host
        return true
    }

    /** The person started the music here again after a loss. If a source caused it, that device
     * named once more, with ours never named in between, is this very phone. */
    fun takenBack() { disputed = taker; taker = null }

    private fun distrust() { contradicted = true; confirmed = false; self = null }
}
