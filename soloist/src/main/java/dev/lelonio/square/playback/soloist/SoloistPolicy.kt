// SPDX-License-Identifier: GPL-3.0-or-later
// The rules follow Square's (SoloistEngine: isEnabled, giveUp, retry and the
// relaunch after an exit, 82820389; the sign-in retry, 45a76710; the cache
// size, 3e64d78e; d04a8883 and f54c4b8a for downloads and local files), written
// again as pure functions. The Connect name, the account check and the
// renewal are Fluidify's (plan, 4.2 and Alessio's D3).
package dev.lelonio.square.playback.soloist

import dev.lelonio.square.playback.ConnectName

/** Who plays: Soloist, or librespot (always there as the fallback). */
enum class SoloistEngineChoice { SOLOIST, LIBRESPOT }

/** Why librespot plays when Soloist was chosen; shown on the Soloist page and in the diagnostics. */
enum class FallbackReason {
    NOT_WANTED,
    UNSUPPORTED,
    SUSPENDED,
    NO_KEY,
    NO_BINARY,
    NOT_SIGNED_IN,
    OTHER_ACCOUNT,

    /** Connected by the PC, but Fluidify could not talk to Soloist in ten minutes: stopped until «Retry» (14/12). */
    NO_CONTROL,
    GAVE_UP,
    EXPIRED,
    OFFLINE,
    DOWNLOADED_TRACK,
    LOCAL_FILE,
}

/** Everything the choice depends on, read by the engine. */
data class SoloistFacts(
    val wanted: Boolean,
    val supported: Boolean,
    val suspended: Boolean = false,
    val hasKey: Boolean,
    val hasBinary: Boolean,
    val signedIn: Boolean,
    /** Signed in, but not reached in its ten minutes (SoloistEngine.noControl): it waits for «Retry». */
    val unreachable: Boolean = false,
    val account: AccountMatch = AccountMatch.UNKNOWN,
    val gaveUp: Boolean = false,
    val expired: Boolean = false,
    val online: Boolean = true,
    val networkAllowed: Boolean = true,
)

/** What a track is, for the choice of its engine. */
enum class TrackKind { STREAM, DOWNLOADED, LOCAL_FILE }

/** Applies only when the current account has a local Spotify copy. */
enum class SoloistDownloads(val key: String) {
    WIFI("wifi"), ONLINE("online"), NEVER("never");

    fun allows(network: DownloadNetwork): Boolean = network.validated && when (this) {
        WIFI -> network.wifi && !network.metered && !network.roaming
        ONLINE -> true
        NEVER -> false
    }

    companion object {
        fun from(key: String?) = entries.firstOrNull { it.key == key } ?: WIFI
    }
}

/** Unobserved capabilities must not make a download eligible for streaming. */
data class DownloadNetwork(
    val validated: Boolean = false,
    val wifi: Boolean = false,
    val metered: Boolean = true,
    val roaming: Boolean = true,
)

data class EngineDecision(val engine: SoloistEngineChoice, val reason: FallbackReason? = null) {
    val soloist get() = engine == SoloistEngineChoice.SOLOIST
}

object SoloistFallback {

    /**
     * Whether Soloist plays at all now (the plan's table 1.7): chosen, possible on
     * this phone and build, not suspended by Fluidify, with a key, a checked
     * binary, an account signed in that is the app's own, not given up on, not
     * expired, and online. Anything else: librespot, with the reason.
     */
    fun decide(facts: SoloistFacts): EngineDecision {
        val reason = when {
            !facts.wanted -> FallbackReason.NOT_WANTED
            !facts.supported -> FallbackReason.UNSUPPORTED
            facts.suspended -> FallbackReason.SUSPENDED
            !facts.hasKey -> FallbackReason.NO_KEY
            !facts.hasBinary -> FallbackReason.NO_BINARY
            facts.expired -> FallbackReason.EXPIRED
            facts.gaveUp -> FallbackReason.GAVE_UP
            facts.account == AccountMatch.DIFFERENT -> FallbackReason.OTHER_ACCOUNT
            facts.unreachable -> FallbackReason.NO_CONTROL
            !facts.signedIn -> FallbackReason.NOT_SIGNED_IN
            facts.account != AccountMatch.SAME -> FallbackReason.NOT_SIGNED_IN
            !facts.online || !facts.networkAllowed -> FallbackReason.OFFLINE
            else -> null
        }
        return if (reason == null) EngineDecision(SoloistEngineChoice.SOLOIST) else EngineDecision(SoloistEngineChoice.LIBRESPOT, reason)
    }

    /** One track's engine: Soloist cannot play a download (offline) or a local file (d04a8883, f54c4b8a). */
    fun forTrack(engine: EngineDecision, kind: TrackKind, streamDownload: Boolean = false): EngineDecision = when {
        !engine.soloist -> engine
        kind == TrackKind.DOWNLOADED && !streamDownload -> EngineDecision(SoloistEngineChoice.LIBRESPOT, FallbackReason.DOWNLOADED_TRACK)
        kind == TrackKind.LOCAL_FILE -> EngineDecision(SoloistEngineChoice.LIBRESPOT, FallbackReason.LOCAL_FILE)
        else -> engine
    }

    /**
     * Whether Soloist should be running (in the background) even while
     * librespot plays. Asked again at every change of these facts: what
     * should not run is stopped (see SoloistEngine.reevaluate).
     */
    fun shouldRun(facts: SoloistFacts, pairing: Boolean): Boolean =
        facts.networkAllowed && facts.wanted && facts.supported && !facts.suspended && facts.hasKey && facts.hasBinary &&
            !facts.expired && !facts.gaveUp && !facts.unreachable && (facts.signedIn || pairing) &&
            // Signed in to someone else's account, it is that account's speaker:
            // its owner could play on this phone and turn it up from anywhere.
            facts.account != AccountMatch.DIFFERENT
}

/** What to do after Soloist stopped without being asked to. */
sealed interface ExitAction {
    data class Restart(val afterMs: Long) : ExitAction

    data class GiveUp(val expired: Boolean) : ExitAction
}

/**
 * Square's rule: an exit soon after a start (within [SOON_MS]) twice in a row,
 * or an expired build, gives up until something changes; otherwise Soloist is
 * started again after [RESTART_AFTER_MS].
 */
class SoloistCrashPolicy {
    private var soonExits = 0

    fun onExit(code: Int?, ranForMs: Long, expiredSaid: Boolean): ExitAction {
        if (code == EXIT_EXPIRED || expiredSaid) return ExitAction.GiveUp(expired = true)
        soonExits = if (ranForMs < SOON_MS) soonExits + 1 else 1
        return if (soonExits >= 2) ExitAction.GiveUp(expired = false) else ExitAction.Restart(RESTART_AFTER_MS)
    }

    /** Something changed that may let it run (a key, a build, the choice made again). */
    fun reset() {
        soonExits = 0
    }

    companion object {
        /** Spotify's documented exit code for an expired build. */
        const val EXIT_EXPIRED = 10
        const val SOON_MS = 30_000L
        const val RESTART_AFTER_MS = 2_000L
    }
}

/**
 * Soloist started without the network never signs in afterwards (its resolver
 * stays without an answer, "CURL error: 6"): started again after 10 s, and
 * then at most once a minute (Square, 45a76710).
 */
class SignInRetry(private val now: () -> Long) {
    private var lastRestart = Long.MIN_VALUE / 2
    private var pending = false

    /** The wait before the next restart, or null if one is already waiting. */
    fun onNetworkError(): Long? {
        if (pending) return null
        pending = true
        return maxOf(FIRST_MS, lastRestart + MINUTE_MS - now())
    }

    fun onRestarted() {
        pending = false
        lastRestart = now()
    }

    fun onSignedIn() {
        pending = false
    }

    fun onCancelled() {
        pending = false
    }

    companion object {
        const val FIRST_MS = 10_000L
        const val MINUTE_MS = 60_000L
    }
}

/** Whether Soloist is signed in to the account the app is signed in to. */
enum class AccountMatch { SAME, DIFFERENT, UNKNOWN }

/**
 * The lesson of Square's issue #261: Soloist signed in to another account than
 * the app's cannot be driven by the app (its Connect commands go to the app's
 * account). Two signals, either one enough:
 *  - the name in Soloist's log ("logged in as …"), against the app's
 *    username: equal is the same account, different is another;
 *  - Soloist's device seen (or not) in the app's account's Connect device list
 *    once both have been up a while (S5 gives this).
 * The WebSocket's auth_state carries no user, so with neither the answer is
 * [AccountMatch.UNKNOWN], which does not stop Soloist.
 */
object SoloistAccountCheck {
    fun match(soloistUser: String?, appUser: String?, seenInAppDevices: Boolean? = null): AccountMatch {
        if (!soloistUser.isNullOrBlank() && !appUser.isNullOrBlank()) {
            return if (soloistUser.trim().equals(appUser.trim(), ignoreCase = true)) AccountMatch.SAME else AccountMatch.DIFFERENT
        }
        if (appUser.isNullOrBlank()) return AccountMatch.UNKNOWN
        if (seenInAppDevices == true) return AccountMatch.SAME
        if (seenInAppDevices == false) return AccountMatch.DIFFERENT
        return AccountMatch.UNKNOWN
    }
}

/**
 * Soloist's Connect name: one of its own, never librespot's, so the Spotify
 * app lists two phones by two names and the guide can say exactly which to
 * pick (Square's #261 and its open PR #277). The test build says so.
 */
object SoloistConnectName {
    const val MAX_LENGTH = ConnectName.MAX_LENGTH

    fun of(deviceName: String?, testBuild: Boolean): String =
        ConnectName.of(deviceName, testBuild, playerLabel = "Soloist")
}

/** What the renewal of the binary should do now. */
enum class RenewalStep {
    /** Nothing: the build has time, or was checked today. */
    NOTHING,

    /** Ask the CDN (once a day) whether there is a newer build. */
    CHECK,

    /** A newer build is there and the build in use ends within a week: ask the listener. */
    ASK,

    /** Two days or less left, and still not renewed: renew without asking. */
    RENEW,

    /**
     * Renew now, librespot playing meanwhile: no build, a build expired, a
     * build whose file is broken, or one the brake refuses.
     */
    RENEW_NOW,
}

/**
 * Alessio's choice (D3): seven days before the build ends a notification asks
 * to update; without an answer, from two days before it updates by itself, so
 * an app opened late does not find Soloist stopped. The checks on the
 * download always apply.
 */
object SoloistRenewal {
    const val ASK_DAYS = 7
    const val AUTO_DAYS = 2
    const val CHECK_EVERY_MS = 24L * 60 * 60 * 1000

    /** Spotify: "builds expire 90 days after their build date". */
    const val LIFETIME_DAYS = 90L

    /**
     * @param expiresAt when the build in use ends: Soloist's word, or the estimate of [SoloistBuild.expiry].
     * @param broken the build is recorded but its file is missing or changed.
     * @param blocked the brake refuses the build in use.
     * @param newerAvailable the CDN said there is a newer build (since the last check).
     * @param asked the listener was already asked about this build.
     */
    fun step(
        now: Long,
        hasBinary: Boolean,
        expiresAt: Long?,
        checkedAt: Long,
        newerAvailable: Boolean,
        asked: Boolean,
        accepted: Boolean,
        broken: Boolean = false,
        blocked: Boolean = false,
    ): RenewalStep {
        if (!hasBinary || broken || blocked) return RenewalStep.RENEW_NOW
        if (expiresAt != null && expiresAt <= now) return RenewalStep.RENEW_NOW
        val left = expiresAt?.let { it - now }
        if (newerAvailable && accepted) return RenewalStep.RENEW
        if (newerAvailable && left != null && left <= AUTO_DAYS * SoloistBuildStore.DAY_MS) return RenewalStep.RENEW
        if (newerAvailable && left != null && left <= ASK_DAYS * SoloistBuildStore.DAY_MS && !asked) return RenewalStep.ASK
        // A check "in the future" is a clock set back: asked again.
        if (checkedAt > now || now - checkedAt >= CHECK_EVERY_MS) return RenewalStep.CHECK
        return RenewalStep.NOTHING
    }

    /** Whole days left, rounded up (what the Soloist page shows); null when not known. */
    fun daysLeft(now: Long, expiresAt: Long?): Int? =
        expiresAt?.let { ((it - now + SoloistBuildStore.DAY_MS - 1) / SoloistBuildStore.DAY_MS).toInt().coerceAtLeast(0) }
}

/**
 * The quality Soloist actually streams at: what the listener chose for the
 * network the phone is on, lowered a step at a time when the network does
 * not keep up (Alessio: the quality goes down by itself if the network cannot
 * hold the one chosen), and raised back after a quiet while or a change of
 * network. Soloist reads its quality only when it starts, so a change waits
 * for a moment when nothing plays ([restartNow]).
 *
 * Pure: the engine feeds it Soloist's status and the network, S4 the moments.
 */
class SoloistQualityWatch(private val now: () -> Long) {
    private val stalls = ArrayDeque<Long>()
    private var lowered = 0
    private var loweredAt = 0L
    private var network: QualityNetwork? = null

    /** Soloist is buffering while it should play: a stall of the network. */
    @Synchronized
    fun onBuffering() {
        val t = now()
        stalls.addLast(t)
        while (stalls.isNotEmpty() && stalls.first() < t - STALL_WINDOW_MS) stalls.removeFirst()
        if (stalls.size >= STALLS_TO_LOWER && lowered < MAX_STEPS_DOWN) {
            lowered++
            loweredAt = t
            stalls.clear()
        }
    }

    /** Another network: the listener's choice for it, as it is. */
    @Synchronized
    fun onNetwork(network: QualityNetwork) {
        if (network != this.network) {
            this.network = network
            lowered = 0
            stalls.clear()
        }
    }

    /** The quality to start Soloist with: [wanted] lowered by the stalls seen, never below normal. */
    @Synchronized
    fun effective(wanted: SoloistQuality): SoloistQuality {
        if (lowered > 0 && now() - loweredAt >= RECOVER_MS) {
            lowered--
            loweredAt = now()
        }
        val levels = SoloistQuality.entries
        return levels[(levels.indexOf(wanted) - lowered).coerceAtLeast(0)]
    }

    companion object {
        const val STALL_WINDOW_MS = 5 * 60_000L
        const val STALLS_TO_LOWER = 2
        const val MAX_STEPS_DOWN = 3
        const val RECOVER_MS = 30 * 60_000L

        /** Whether Soloist, started at [running], should start again at [wanted]: only when nothing is playing. */
        fun restartNow(running: SoloistQuality?, wanted: SoloistQuality, playing: Boolean): Boolean =
            running != null && running != wanted && !playing
    }
}

object SoloistCache {
    /**
     * How many MB Soloist may keep of what it plays: a tenth of the free space,
     * between 300 MB and 2 GB (a lossless song is 25–35 MB; Square, 3e64d78e).
     */
    fun sizeMb(freeBytes: Long): Long = (freeBytes / (1024 * 1024) / 10).coerceIn(300L, 2048L)
}
