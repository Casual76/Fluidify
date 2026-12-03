// SPDX-License-Identifier: GPL-3.0-or-later
// The rules follow Square's (SoloistEngine: isEnabled, giveUp, retry and the
// relaunch after an exit, 82820389; the sign-in retry, 45a76710; the cache
// size, 3e64d78e; d04a8883 and f54c4b8a for downloads and local files), written
// again as pure functions. The Connect name, the account check and the
// renewal are Fluidify's (plan, 4.2 and Alessio's D3).
package dev.lelonio.square.playback.soloist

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
    val account: AccountMatch = AccountMatch.UNKNOWN,
    val gaveUp: Boolean = false,
    val expired: Boolean = false,
    val online: Boolean = true,
)

/** What a track is, for the choice of its engine. */
enum class TrackKind { STREAM, DOWNLOADED, LOCAL_FILE }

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
            !facts.signedIn -> FallbackReason.NOT_SIGNED_IN
            facts.account == AccountMatch.DIFFERENT -> FallbackReason.OTHER_ACCOUNT
            !facts.online -> FallbackReason.OFFLINE
            else -> null
        }
        return if (reason == null) EngineDecision(SoloistEngineChoice.SOLOIST) else EngineDecision(SoloistEngineChoice.LIBRESPOT, reason)
    }

    /** One track's engine: Soloist cannot play a download (offline) or a local file (d04a8883, f54c4b8a). */
    fun forTrack(engine: EngineDecision, kind: TrackKind): EngineDecision = when {
        !engine.soloist -> engine
        kind == TrackKind.DOWNLOADED -> EngineDecision(SoloistEngineChoice.LIBRESPOT, FallbackReason.DOWNLOADED_TRACK)
        kind == TrackKind.LOCAL_FILE -> EngineDecision(SoloistEngineChoice.LIBRESPOT, FallbackReason.LOCAL_FILE)
        else -> engine
    }

    /** Whether Soloist should be running (in the background) even while librespot plays. */
    fun shouldRun(facts: SoloistFacts, pairing: Boolean): Boolean =
        facts.wanted && facts.supported && !facts.suspended && facts.hasKey && facts.hasBinary &&
            !facts.expired && !facts.gaveUp && (facts.signedIn || pairing)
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
        if (seenInAppDevices == true) return AccountMatch.SAME
        if (!soloistUser.isNullOrBlank() && !appUser.isNullOrBlank()) {
            return if (soloistUser.trim().equals(appUser.trim(), ignoreCase = true)) AccountMatch.SAME else AccountMatch.DIFFERENT
        }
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
    const val MAX_LENGTH = 64

    fun of(deviceName: String?, testBuild: Boolean): String {
        val suffix = if (testBuild) " · Soloist (Fluidify prova)" else " · Soloist (Fluidify)"
        val phone = deviceName?.replace(Regex("[\\p{Cntrl}]"), "")?.trim().orEmpty().ifEmpty { "Android" }
        return phone.take(MAX_LENGTH - suffix.length).trimEnd() + suffix
    }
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

    /** Expired (or no build at all while Soloist is wanted): renew now; librespot meanwhile. */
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

    /**
     * @param expiresAt when the build in use ends (null: not known yet, it has not run).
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
    ): RenewalStep {
        if (!hasBinary) return RenewalStep.RENEW_NOW
        if (expiresAt != null && expiresAt <= now) return RenewalStep.RENEW_NOW
        val left = expiresAt?.let { it - now }
        if (newerAvailable && accepted) return RenewalStep.RENEW
        if (newerAvailable && left != null && left <= AUTO_DAYS * SoloistBuildStore.DAY_MS) return RenewalStep.RENEW
        if (newerAvailable && left != null && left <= ASK_DAYS * SoloistBuildStore.DAY_MS && !asked) return RenewalStep.ASK
        if (now - checkedAt >= CHECK_EVERY_MS) return RenewalStep.CHECK
        return RenewalStep.NOTHING
    }

    /** Whole days left, rounded up (what the Soloist page shows); null when not known. */
    fun daysLeft(now: Long, expiresAt: Long?): Int? =
        expiresAt?.let { ((it - now + SoloistBuildStore.DAY_MS - 1) / SoloistBuildStore.DAY_MS).toInt().coerceAtLeast(0) }
}

object SoloistCache {
    /**
     * How many MB Soloist may keep of what it plays: a tenth of the free space,
     * between 300 MB and 2 GB (a lossless song is 25–35 MB; Square, 3e64d78e).
     */
    fun sizeMb(freeBytes: Long): Long = (freeBytes / (1024 * 1024) / 10).coerceIn(300L, 2048L)
}
