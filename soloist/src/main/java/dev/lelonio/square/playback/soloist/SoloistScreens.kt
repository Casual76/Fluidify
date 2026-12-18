// SPDX-License-Identifier: GPL-3.0-or-later
// What the Soloist screens (S6) show, worked out without Android: the guide's
// three steps (Square 1e8b5716 and 8e847e28, with PR #277's exact device name
// and «could not start», and the lesson of #261), the Soloist page, the player's
// badge (Square d04a8883) and the log as it may leave the phone (FY-04/F8.94).
package dev.lelonio.square.playback.soloist

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

// ---------------------------------------------------------------- the guide

/** The guide's three steps, in order (Square's guide, 1e8b5716). */
enum class SoloistGuideStep { KEY, DOWNLOAD, PAIR }

/** What went wrong, said in the guide and on the Soloist page with a way out. */
enum class SoloistGuideProblem {
    /** Soloist signed in with another Spotify account than Fluidify's (Square #261): forget and pair again. */
    OTHER_ACCOUNT,

    /** Soloist does not start, or stops at once (two exits in 30 s, the launcher refused): «Retry». */
    NOT_STARTING,

    /** The build could not be fetched from Spotify: «Retry». */
    DOWNLOAD_FAILED,

    /** Nobody chose the phone in the Spotify app while it was announced: «Retry». */
    PAIRING_TIMED_OUT,

    /**
     * Connected by the PC, but Fluidify could not talk to Soloist in ten
     * minutes (14/12): Soloist is stopped, the session kept, «Retry».
     */
    NO_CONTROL,
}

/**
 * Where the pairing stands, as the guide says it (Alessio, 14/12: the step
 * said «connect» while the phone was connected). Only [NOT_CONNECTED] asks to
 * connect; the others say what is happening.
 */
enum class SoloistPairPhase {
    /** Never connected, or forgotten: how to connect, and «Connect». */
    NOT_CONNECTED,

    /** Soloist announced on the Wi-Fi, waiting for the Spotify app on the PC (or another phone). */
    WAITING_FOR_PC,

    /** The PC connected it; Fluidify is starting Soloist and reaching it. */
    CONNECTED_NO_CHANNEL,

    /** Connected, but Fluidify could not talk to Soloist: «Retry» ([SoloistGuideProblem.NO_CONTROL]). */
    CONNECTED_UNREACHABLE,

    /** Connected and confirmed: Soloist is ready. */
    READY,
    ;

    /** The PC has connected it: the step no longer asks to connect. */
    val connected: Boolean get() = this == CONNECTED_NO_CHANNEL || this == CONNECTED_UNREACHABLE || this == READY
}

/** Everything the guide depends on, read from the engine, the store and the guide's own actions. */
data class SoloistGuideFacts(
    val hasKey: Boolean,
    val hasBinary: Boolean,
    val downloading: Boolean = false,
    val downloadFailed: Boolean = false,
    val pairing: Boolean = false,
    /** Signed in now, or once (Soloist keeps its session), and confirmed for this account. */
    val signedIn: Boolean = false,
    /** The PC has signed Soloist in for this account (its session is kept), confirmed or not. */
    val paired: Boolean = false,
    /** Paired, but not reached in its ten minutes: stopped until «Retry». */
    val unreachable: Boolean = false,
    val account: AccountMatch = AccountMatch.UNKNOWN,
    val gaveUp: Boolean = false,
    val expired: Boolean = false,
    /** The guide asked for a pairing and Soloist was still not running a while later. */
    val notRunningAfterStart: Boolean = false,
    /** The guide asked for a pairing and it ended with nobody signed in. */
    val pairingTimedOut: Boolean = false,
)

data class SoloistGuideState(
    /** The first step not done yet (the last one once all are done). */
    val step: SoloistGuideStep,
    val keyDone: Boolean,
    val downloadDone: Boolean,
    val pairDone: Boolean,
    val problem: SoloistGuideProblem?,
    val pairPhase: SoloistPairPhase = if (pairDone) SoloistPairPhase.READY else SoloistPairPhase.NOT_CONNECTED,
) {
    val complete: Boolean get() = keyDone && downloadDone && pairDone

    fun done(step: SoloistGuideStep): Boolean = when (step) {
        SoloistGuideStep.KEY -> keyDone
        SoloistGuideStep.DOWNLOAD -> downloadDone
        SoloistGuideStep.PAIR -> pairDone
    }
}

object SoloistGuide {
    /** Where a Premium account creates its Soloist key (Spotify's Authentication page). */
    const val KEY_URL = "https://developer.spotify.com/dashboard/soloist"

    /** How long after asking for a pairing a Soloist that is not running counts as «does not start». */
    const val START_GRACE_MS = 20_000L

    /**
     * The guide as it stands. The pairing is done only when Soloist is signed
     * in **and** not to another account than the app's: signed in somewhere
     * else, the app cannot drive it (#261), and the guide says so instead of
     * calling it done.
     */
    fun state(facts: SoloistGuideFacts): SoloistGuideState {
        val keyDone = facts.hasKey
        val downloadDone = facts.hasBinary
        val pairDone = facts.signedIn && facts.account != AccountMatch.DIFFERENT
        val problem = when {
            facts.account == AccountMatch.DIFFERENT -> SoloistGuideProblem.OTHER_ACCOUNT
            !pairDone && facts.paired && facts.unreachable -> SoloistGuideProblem.NO_CONTROL
            !facts.hasBinary && facts.downloadFailed && !facts.downloading -> SoloistGuideProblem.DOWNLOAD_FAILED
            facts.hasBinary && facts.gaveUp && !facts.expired -> SoloistGuideProblem.NOT_STARTING
            facts.hasBinary && !pairDone && facts.notRunningAfterStart -> SoloistGuideProblem.NOT_STARTING
            // Connected by the PC, the pairing did not time out, whatever ended it (review of 14/12).
            !pairDone && facts.pairingTimedOut && !facts.pairing && !facts.paired -> SoloistGuideProblem.PAIRING_TIMED_OUT
            else -> null
        }
        val step = when {
            !keyDone -> SoloistGuideStep.KEY
            !downloadDone -> SoloistGuideStep.DOWNLOAD
            else -> SoloistGuideStep.PAIR
        }
        val phase = when {
            pairDone -> SoloistPairPhase.READY
            facts.account == AccountMatch.DIFFERENT -> SoloistPairPhase.NOT_CONNECTED
            facts.paired && facts.unreachable -> SoloistPairPhase.CONNECTED_UNREACHABLE
            facts.paired -> SoloistPairPhase.CONNECTED_NO_CHANNEL
            facts.pairing -> SoloistPairPhase.WAITING_FOR_PC
            else -> SoloistPairPhase.NOT_CONNECTED
        }
        return SoloistGuideState(step, keyDone, downloadDone, pairDone, problem, phase)
    }

    /**
     * Whether switching Soloist on in the Lab should open the guide: only when
     * something is left to do. A listener who switches it off and on again,
     * already set up, is not walked through it a second time.
     */
    fun opensOnSwitch(wasWanted: Boolean, wanted: Boolean, state: SoloistGuideState): Boolean =
        !wasWanted && wanted && !state.complete
}

// ----------------------------------------------------------------- the page

/** Who plays music on this phone now. */
enum class SoloistPlayingEngine { SOLOIST, BUILT_IN }

/** Why a lossless stream is not bit-perfect, first reason first. */
enum class BitPerfectBlock {
    /** Nothing plays through Soloist now. */
    NOT_PLAYING,

    /** The stream is not lossless (the quality chosen, the network, or the account). */
    NOT_LOSSLESS,

    /** Loudness normalisation changes the samples (it follows the app's setting). */
    NORMALIZATION,

    /** Android mixes the stream: bit-perfect takes a USB DAC and Android 14 or later. */
    MIXED_BY_ANDROID,
}

data class SoloistPageState(
    val engine: SoloistPlayingEngine,
    /** Why Fluidify's own player plays, when it does. */
    val reason: FallbackReason?,
    /** The account Soloist is signed in to (shown on the page; never in the log that leaves the phone). */
    val account: String?,
    val otherAccount: Boolean,
    /** The build's SHA-256, first 12 characters. */
    val buildSha: String?,
    val daysLeft: Int?,
    /** No word from Soloist yet: the days come from the build's date plus 90. */
    val daysEstimated: Boolean,
    val lossless: Boolean,
    val bitPerfect: Boolean,
    val bitPerfectBlock: BitPerfectBlock?,
    val lastError: String?,
    /** «Forget the pairing» makes sense: Soloist was signed in at least once. */
    val canForget: Boolean,
    /** «Retry» makes sense: Soloist gave up, or the build expired, or it is another account. */
    val canRetry: Boolean,
    /** A verified pairing for this account, even while the process is stopped. */
    val pairedWhileIdle: Boolean,
)

object SoloistPage {
    /** The first characters of a SHA-256 shown anywhere: enough to tell builds apart, no more. */
    const val SHA_SHOWN = 12

    fun state(
        status: SoloistStatus,
        decision: EngineDecision?,
        /** Soloist is the session's player now (SoloistFront). */
        front: Boolean,
        build: SoloistBuild?,
        now: Long,
        audio: SoloistAudioState,
        normalize: Boolean,
        signedInOnce: Boolean,
        savedPairingConfirmed: Boolean = false,
        localReason: FallbackReason? = null,
    ): SoloistPageState {
        val playing = front && status.running
        val lossless = playing && SoloistBadges.lossless(status, audio)
        val block = when {
            !playing -> BitPerfectBlock.NOT_PLAYING
            !lossless -> BitPerfectBlock.NOT_LOSSLESS
            normalize -> BitPerfectBlock.NORMALIZATION
            !audio.bitPerfect -> BitPerfectBlock.MIXED_BY_ANDROID
            else -> null
        }
        // The current track can still belong to the built-in player after
        // pairing succeeds. An idle process also loses its live account facts
        // without losing the verified pairing on disk.
        val pairedWhileIdle = signedInOnce && savedPairingConfirmed &&
            !status.running && !status.pairing && !status.otherAccount
        val reason = if (playing) null else decision?.reason?.takeUnless {
            it == FallbackReason.NOT_SIGNED_IN && pairedWhileIdle
        } ?: localReason
        return SoloistPageState(
            engine = if (playing) SoloistPlayingEngine.SOLOIST else SoloistPlayingEngine.BUILT_IN,
            reason = reason,
            account = status.account,
            otherAccount = status.otherAccount,
            buildSha = build?.sha256?.take(SHA_SHOWN),
            daysLeft = SoloistRenewal.daysLeft(now, build?.expiry()),
            daysEstimated = build != null && !build.expiryKnown,
            lossless = lossless,
            bitPerfect = block == null,
            bitPerfectBlock = block,
            lastError = status.lastError,
            canForget = signedInOnce || status.loggedIn || status.account != null,
            canRetry = status.gaveUp || status.expired || status.otherAccount || decision?.reason == FallbackReason.NO_CONTROL,
            pairedWhileIdle = pairedWhileIdle,
        )
    }
}

// ---------------------------------------------------------------- the badge

/**
 * The player's quality badge while Soloist plays (Square d04a8883 had «FLAC»
 * and «OGG» in its player). Lossless says so («FLAC 24/44.1»), and whether it
 * reaches the DAC untouched; anything else is just «Soloist», which is also
 * why the effects are gone.
 */
data class SoloistBadge(
    val lossless: Boolean,
    /** 16 or 24 when the lattice test proved it, else null. */
    val bits: Int?,
    val rateHz: Int,
    val bitPerfect: Boolean,
)

object SoloistBadges {
    /** FLAC from Soloist's log, or samples proven lossless by the lattice test (S3). */
    fun lossless(status: SoloistStatus, audio: SoloistAudioState): Boolean =
        status.codec?.contains("flac", ignoreCase = true) == true || audio.lattice != null

    /**
     * Null while nothing plays through Soloist. Bit-perfect only when the
     * stream is lossless, proven so by the lattice test, untouched by the
     * normalisation ([normalize]) and opened bit-perfect on the DAC.
     */
    fun of(status: SoloistStatus, audio: SoloistAudioState, front: Boolean, normalize: Boolean): SoloistBadge? {
        if (!front || !status.running) return null
        val lossless = lossless(status, audio)
        val bits = when (audio.lattice) {
            "24-bit" -> 24
            "16-bit" -> 16
            else -> null
        }
        val bitPerfect = lossless && audio.bitPerfect && !normalize && audio.lattice != null
        return SoloistBadge(lossless = lossless, bits = bits.takeIf { lossless }, rateHz = audio.rate, bitPerfect = bitPerfect)
    }

    /**
     * «FLAC 24/44.1», «FLAC 16/44.1», «FLAC» (bits not proven yet), with the
     * decimal separator of [locale]. Null when the badge is not lossless.
     */
    fun format(badge: SoloistBadge, locale: Locale): String? {
        if (!badge.lossless) return null
        val bits = badge.bits ?: return "FLAC"
        if (badge.rateHz <= 0) return "FLAC $bits"
        val khz = badge.rateHz / 1000.0
        val rate = if (badge.rateHz % 1000 == 0) "${badge.rateHz / 1000}" else String.format(locale, "%.1f", khz)
        return "FLAC $bits/$rate"
    }
}

// ------------------------------------------------- the log, as it may leave

/**
 * Soloist's diagnostic record as it may leave the phone: the page's «Copy»
 * and «Report a problem» (engine R25, `FluidDiagnostics.addSection`, [report]).
 * The engine's filter of personal data does not know user names and takes
 * long bare numbers for phone numbers (F8.94), so here:
 *  - the account's name is never written ([account] and «logged in as …»),
 *    nor the other [names] given (the phone's own name, which the listener
 *    chooses and Soloist announces when it pairs);
 *  - a SHA-256 or any long hex run keeps its first 12 characters;
 *  - a run of 7 digits or more is grouped by threes with «_» (12_345_678).
 * The key never got in to begin with (SoloistKeys.redact on every line).
 */
object SoloistShareableLog {
    private val loggedIn = Regex("""(?i)(logged in as\s+)\S+""")
    private val hex = Regex("""\b[0-9a-fA-F]{20,}\b""")
    // Not inside a word: a SHA cut to 12 characters ("0123456789ab…") stays as it is.
    private val digits = Regex("""(?<![0-9A-Za-z_])[0-9]{7,}(?![0-9A-Za-z_])""")

    fun line(text: String, account: String?, names: List<String> = emptyList()): String {
        var out = loggedIn.replace(text) { it.groupValues[1] + "[account]" }
        if (!account.isNullOrBlank() && account.length >= 2) {
            out = out.replace(Regex(Regex.escape(account), RegexOption.IGNORE_CASE), "[account]")
        }
        names.filter { it.isNotBlank() && it.length >= 2 }.sortedByDescending { it.length }.forEach { name ->
            out = out.replace(Regex(Regex.escape(name), RegexOption.IGNORE_CASE), "[device name]")
        }
        out = hex.replace(out) { it.value.take(SoloistPage.SHA_SHOWN) + "…" }
        out = digits.replace(out) { group(it.value) }
        return out
    }

    /** Groups a long run of digits by threes from the right: 1234567 → 1_234_567. */
    fun group(run: String): String = run.reversed().chunked(3).joinToString("_").reversed()

    /** The whole record, oldest first, local time for the page and its copy, UTC for reports. */
    fun dump(
        entries: List<SoloistDiagnostics.Entry>,
        account: String?,
        limitChars: Int = 24_000,
        names: List<String> = emptyList(),
        zone: TimeZone = TimeZone.getDefault(),
        showOffset: Boolean = true,
    ): String {
        val pattern = if (showOffset) "yyyy-MM-dd HH:mm:ss XXX" else "yyyy-MM-dd HH:mm:ss"
        val format = SimpleDateFormat(pattern, Locale.ROOT).apply { timeZone = zone }
        val lines = entries.map { "${format.format(Date(it.at))} ${it.kind.name.lowercase()} ${line(it.message, account, names)}" }
        // The newest lines matter most: what is cut is the oldest.
        val kept = ArrayDeque<String>()
        var size = 0
        for (l in lines.asReversed()) {
            if (size + l.length + 1 > limitChars) break
            kept.addFirst(l)
            size += l.length + 1
        }
        return kept.joinToString("\n")
    }

    /**
     * Below the engine's 24 000 characters a section may have (F8.94), with room
     * for the header and for the filter's marks, so the engine never has to cut
     * the middle out: what is left out is the oldest, here.
     */
    const val REPORT_LIMIT = 22_000

    /**
     * Soloist's section of «Report a problem» (engine R25, F8.94): a line on
     * the switch and the build, then the log ([dump]). [made] is false when
     * nothing in this process has used Soloist yet: its log lives in memory,
     * so it is empty, and the section says why instead of being blank.
     */
    fun report(
        choice: SoloistChoice,
        made: Boolean,
        buildSha: String?,
        entries: List<SoloistDiagnostics.Entry>,
        account: String?,
        names: List<String> = emptyList(),
    ): String {
        val switch = when {
            !choice.wanted -> "off"
            choice.remoteOff -> "on, suspended from afar"
            else -> "on"
        }
        val build = buildSha?.take(SoloistPage.SHA_SHOWN) ?: "none"
        val header = "Soloist: $switch; build: $build; events: ${entries.size}"
        val body = when {
            !made -> "Soloist has not run since Fluidify started: its log is kept only while the app runs."
            entries.isEmpty() -> "No events yet."
            else -> dump(entries, account, REPORT_LIMIT, names, TimeZone.getTimeZone("UTC"), showOffset = false)
        }
        return "$header\n$body"
    }
}
