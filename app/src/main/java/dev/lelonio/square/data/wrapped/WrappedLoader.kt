package dev.lelonio.square.data.wrapped

import java.time.LocalDate
import java.time.Month
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Where the account's Wrapped stands. */
sealed interface WrappedStatus {
    /** Not asked yet, or forgotten (a sign-out). */
    data object Unasked : WrappedStatus

    data object Asking : WrappedStatus

    /** [account]'s Wrapped for [year], read in [language]. */
    data class Ready(
        val account: String,
        val year: Int,
        val language: String,
        val stories: List<WrappedFeed.Story>,
        /** The account's own Wrapped playlists the answer points to. */
        val playlists: List<WrappedFeed.Playlist>,
    ) : WrappedStatus

    /**
     * Spotify had nothing for [account] in [season] when asked on [day] at [at]: no Wrapped yet,
     * none for this account, or last year's still in the feed. Asked again on another day, or
     * after [WrappedLoader.ABSENT_RETRY_MS].
     */
    data class Absent(
        val account: String,
        val season: Int,
        val language: String,
        val day: LocalDate,
        val at: Long,
    ) : WrappedStatus

    /** The network or the server failed [failures] times in a row: asked again at [retryAt]. */
    data class Failed(
        val account: String,
        val season: Int,
        val failures: Int,
        val retryAt: Long,
    ) : WrappedStatus
}

/**
 * The rules of asking for the Wrapped, without the network or the native session, so they are
 * tried on the computer (`WrappedLoaderTest`); [SpotifyWrapped] gives it the real ones.
 *
 * - Asked only for the account the native session holds now: another account starts again from
 *   nothing ([onAccountChanged]), and [forget] (a sign-out) drops everything, answers on their way
 *   included.
 * - Nothing is asked in manual offline mode.
 * - "Nothing" is not for ever: asked again the next day, or after a few hours.
 * - A failure is asked again later and later (1, 5, 15, then 60 minutes).
 * - The year comes from the answer ([WrappedFeed.year]); last year's stories are not this year's.
 * - The answer is read off the main thread.
 */
internal class WrappedLoader(
    private val offline: () -> Boolean,
    private val session: suspend () -> Session?,
    private val fetch: suspend (Session, String) -> Answer,
    private val clock: () -> Long = System::currentTimeMillis,
    private val onAccountChanged: () -> Unit = {},
) {
    /** The account the native session holds, and a token for spclient. */
    data class Session(val account: String, val token: String)

    sealed interface Answer {
        class Bytes(val bytes: ByteArray) : Answer

        /** Spotify said no: no Wrapped for this account, or the feed is closed. */
        data object Refused : Answer

        /** The network or the server failed: worth asking again later. */
        data object Failed : Answer
    }

    enum class Outcome { DONE, NO_TOKEN, SKIPPED }

    private val _status = MutableStateFlow<WrappedStatus>(WrappedStatus.Unasked)
    val status: StateFlow<WrappedStatus> = _status.asStateFlow()

    private val lock = Mutex()

    /** Bumped by [forget], so an answer that left before a sign-out is dropped when it lands. */
    @Volatile private var generation = 0L

    /**
     * Asks for [season]'s Wrapped if the rules say so. The native session's token comes a moment
     * after the home on a cold start, so a missing token is waited for (up to a minute).
     */
    suspend fun load(season: Int, today: LocalDate, language: String) {
        repeat(TOKEN_TRIES) { attempt ->
            when (loadOnce(season, today, language)) {
                Outcome.DONE, Outcome.SKIPPED -> return
                Outcome.NO_TOKEN -> if (attempt < TOKEN_TRIES - 1) delay(TOKEN_WAIT_MS)
            }
        }
    }

    suspend fun loadOnce(season: Int, today: LocalDate, language: String): Outcome = lock.withLock {
        if (offline()) return Outcome.SKIPPED
        val generationAtStart = generation
        val current = session() ?: return Outcome.NO_TOKEN
        if (generation != generationAtStart) return Outcome.SKIPPED
        if (accountOf(_status.value).let { it != null && it != current.account }) {
            _status.value = WrappedStatus.Unasked
            onAccountChanged()
        }
        val before = _status.value
        if (!shouldAsk(before, current.account, season, today, language, clock())) return Outcome.SKIPPED

        _status.value = WrappedStatus.Asking
        val answer = fetch(current, language)
        // A sign-out while the answer travelled: it belongs to nobody now.
        if (generation != generationAtStart) return Outcome.SKIPPED

        _status.value = when (answer) {
            is Answer.Bytes -> withContext(Dispatchers.Default) { read(answer.bytes, current.account, season, today, language) }
            Answer.Refused -> WrappedStatus.Absent(current.account, season, language, today, clock())
            Answer.Failed -> {
                val failures = (before as? WrappedStatus.Failed)?.takeIf { it.account == current.account }?.failures?.plus(1) ?: 1
                WrappedStatus.Failed(current.account, season, failures, clock() + retryDelay(failures))
            }
        }
        Outcome.DONE
    }

    private fun read(bytes: ByteArray, account: String, season: Int, today: LocalDate, language: String): WrappedStatus {
        val absent = WrappedStatus.Absent(account, season, language, today, clock())
        val stories = runCatching { WrappedFeed.parse(bytes) }.getOrDefault(emptyList())
        if (stories.isEmpty()) return absent
        val year = runCatching { WrappedFeed.year(bytes) }.getOrNull()
        if (!acceptedYear(year, season, today)) return absent
        val playlists = runCatching { WrappedFeed.playlists(bytes) }.getOrDefault(emptyList())
        return WrappedStatus.Ready(account, year ?: season, language, stories, playlists)
    }

    /**
     * When to ask again by itself, from [now]: after a failure's wait or a "nothing"'s few hours;
     * null when there is nothing to wait for.
     */
    fun nextAttemptIn(now: Long): Long? = when (val s = _status.value) {
        is WrappedStatus.Absent -> (s.at + ABSENT_RETRY_MS - now).coerceAtLeast(0)
        is WrappedStatus.Failed -> (s.retryAt - now).coerceAtLeast(0)
        else -> null
    }

    /** A sign-out: nothing of this account's year stays, and nothing on its way lands. */
    fun forget() {
        generation++
        _status.value = WrappedStatus.Unasked
    }

    companion object {
        /** How long "nothing" holds before asking again on the same day. */
        const val ABSENT_RETRY_MS = 6L * 60 * 60 * 1000

        const val TOKEN_TRIES = 30
        const val TOKEN_WAIT_MS = 2_000L

        private fun accountOf(status: WrappedStatus): String? = when (status) {
            is WrappedStatus.Ready -> status.account
            is WrappedStatus.Absent -> status.account
            is WrappedStatus.Failed -> status.account
            else -> null
        }

        /** 1, 5, 15, then 60 minutes. */
        fun retryDelay(failures: Int): Long = when {
            failures <= 1 -> 60_000L
            failures == 2 -> 5 * 60_000L
            failures == 3 -> 15 * 60_000L
            else -> 60 * 60_000L
        }

        /**
         * Whether an answer of [year] is [season]'s Wrapped. An answer that names no year is taken
         * only from December, when the season's Wrapped is surely the one Spotify serves; in the
         * second half of November it could still be last year's.
         */
        fun acceptedYear(year: Int?, season: Int, today: LocalDate): Boolean = when {
            year != null -> year == season
            else -> today.month != Month.NOVEMBER
        }

        fun shouldAsk(
            status: WrappedStatus,
            account: String,
            season: Int,
            today: LocalDate,
            language: String,
            now: Long,
        ): Boolean = when (status) {
            WrappedStatus.Unasked -> true
            WrappedStatus.Asking -> false
            is WrappedStatus.Ready -> status.account != account || status.year != season || status.language != language
            is WrappedStatus.Absent -> status.account != account || status.season != season ||
                status.language != language || status.day != today || now - status.at >= ABSENT_RETRY_MS
            is WrappedStatus.Failed -> status.account != account || status.season != season || now >= status.retryAt
        }
    }
}
