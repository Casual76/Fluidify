package dev.lelonio.square.data

import dev.lelonio.square.auth.LocalSpotifyAuthority
import dev.lelonio.square.nativecore.NativeBridge
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/** Shared phone/Auto/Wear cache, including negative answers and pending reads, scoped to one login. */
class LikedTracks(
    private val gateway: Gateway,
    private val accounts: AccountLocalDataCoordinator? = null,
    private val now: () -> Long = android.os.SystemClock::elapsedRealtime,
    private val lookup: suspend (List<String>) -> List<Boolean>? = gateway::inLibrary,
) {
    internal companion object {
        const val TRUSTED_MS = 6L * 60 * 60 * 1000
        private const val WRITE_GRACE_MS = 2L * 60 * 1000
    }

    private val saved = MutableStateFlow<Set<String>>(emptySet())
    val state: StateFlow<Set<String>> = saved.asStateFlow()
    val known get() = state
    private val gate = Any()
    private val asked = mutableMapOf<String, Any>()
    private val negativeUntil = mutableMapOf<String, Long>()
    // Order reads and writes under the same lock, even within one millisecond.
    private var revision = 0L
    private var lastRead = 0L
    private var trustedUntil = 0L
    private var lastPrint: String? = null
    private data class Write(val revision: Long, val until: Long)
    private val written = mutableMapOf<String, Write>()
    private val controllers = java.util.concurrent.CopyOnWriteArrayList<(AccountLocalDataCoordinator.Access, String, Boolean) -> Unit>()
    private var binding: LocalSpotifyAuthority.Binding? = accounts?.capture()?.binding
    private val observation = accounts?.observe { access -> synchronized(gate) {
        if (binding != access?.binding) {
            binding = access?.binding
            asked.clear()
            negativeUntil.clear()
            written.clear()
            lastRead = 0L
            trustedUntil = 0L
            lastPrint = null
            saved.value = emptySet()
        }
    } }

    private fun <T> use(owner: AccountLocalDataCoordinator.Access?, block: () -> T): T =
        if (accounts == null) synchronized(gate) { block() }
        else accounts.use(checkNotNull(owner)) { synchronized(gate) { block() } }

    internal fun cached(uri: String): Boolean? = synchronized(gate) {
        when {
            uri in saved.value -> true
            now() < maxOf(trustedUntil, negativeUntil[uri] ?: 0L) -> false
            else -> null
        }
    }

    /** A disk copy can fill gaps before the first full read, never contradict an answer. */
    internal fun rememberCopy(owner: AccountLocalDataCoordinator.Access, tracks: List<CatalogTrack>) = use(owner) {
        if (trustedUntil != 0L) return@use
        val additions = tracks.map { it.uri }.filter { it !in negativeUntil && it !in saved.value }
        if (additions.isEmpty()) return@use
        additions.forEach { asked.remove(it) }
        saved.value = saved.value + additions
    }

    internal class Reading(val owner: AccountLocalDataCoordinator.Access, val start: Long, val startedAt: Long)

    internal fun beginRead(owner: AccountLocalDataCoordinator.Access) = use(owner) { Reading(owner, ++revision, now()) }

    /** True when a second paged read could confirm a removal on this very opening. */
    internal fun remember(read: Reading, list: TrackList): Boolean {
        val found = buildSet<String> {
            for (row in list.rows) {
                add(row.uri)
                row.also?.let { add(it) }
            }
        }
        val print = if (list.whole && !list.atOnce && found.isNotEmpty()) list.print else null
        return use(read.owner) {
            if (read.start <= lastRead) return@use false
            lastRead = read.start
            // Same rule as TrackList.sure: a moving page boundary can hide a song even at the right count.
            val sure = list.whole && (list.atOnce || print != null && print == lastPrint)
            lastPrint = print
            if (found.isEmpty()) return@use false
            val next = if (sure) found.toMutableSet() else (saved.value + found).toMutableSet()
            // A partial answer proves presence too. Only a newer or still-settling write can contradict it.
            written.entries.removeAll { it.value.revision <= read.start && it.value.until <= read.startedAt }
            for (uri in written.keys) {
                if (uri in saved.value) next += uri else next -= uri
            }
            if (sure) {
                trustedUntil = now() + TRUSTED_MS
                negativeUntil.clear()
                asked.clear()
            } else {
                next.forEach { negativeUntil.remove(it); asked.remove(it) }
            }
            val verify = !sure && print != null && saved.value.any { it !in found && it !in written }
            saved.value = next
            verify
        }
    }

    suspend fun isLiked(uri: String): Boolean? = ask(listOf(uri))[uri]

    /** The phone batches skips. Each answer has the same ticket check as a question from the car or watch. */
    internal suspend fun ask(
        uris: List<String>,
        reread: Boolean = false,
        fallback: suspend (List<String>) -> List<Boolean>? = { null },
    ): Map<String, Boolean> {
        val owner = accounts?.capture()
        if (accounts != null && owner == null) return emptyMap()
        val ticket = Any()
        val answers = mutableMapOf<String, Boolean>()
        val missing = use(owner) {
            uris.filter { uri ->
                if (!uri.startsWith("spotify:track:")) return@filter false
                val answer = cached(uri)
                when {
                    !reread && answer != null -> { answers[uri] = answer; false }
                    !reread && uri in asked -> false
                    else -> { asked[uri] = ticket; true }
                }
            }
        }
        if (missing.isEmpty()) return answers
        try {
            if (accounts != null && !accounts.isOnlineCurrent(checkNotNull(owner))) return answers
            val permit = SpotifyNetworkPolicy.capture()
            val result = lookup(missing) ?: fallback(missing) ?: return answers
            currentCoroutineContext().ensureActive()
            permit.check()
            if (accounts != null) accounts.requireOnline(checkNotNull(owner))
            if (result.size != missing.size) return answers
            use(owner) {
                missing.forEachIndexed { index, uri ->
                    if (asked[uri] === ticket) {
                        val answer = result[index]
                        if (reread) written[uri] = Write(++revision, now() + WRITE_GRACE_MS)
                        updateLocked(uri, answer)
                        answers[uri] = answer
                    }
                }
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { return answers }
        finally {
            // An obsolete question cannot erase B's pending lookup, even for the same URI.
            synchronized(gate) {
                for (uri in missing) if (asked[uri] === ticket) asked.remove(uri)
            }
        }
        return answers
    }

    /**
     * Asks the account again, whatever it had answered before: for a write nobody has said the end of. Null when
     * there is no answer to be had now.
     */
    internal suspend fun reread(uri: String): Boolean? = ask(listOf(uri), reread = true)[uri]

    suspend fun set(uri: String, liked: Boolean) {
        val owner = accounts?.captureOnline()
        if (accounts != null && owner == null) throw CancellationException("Liked account unavailable")
        val permit = SpotifyNetworkPolicy.capture()
        withContext(Dispatchers.IO) {
            permit.dispatchWithAdmission(admission = { enter ->
                if (accounts == null) enter()
                else accounts.use(checkNotNull(owner)) { accounts.requireOnline(owner); enter() }
            }, requireNativeScope = accounts != null) { NativeBridge.setLiked(uri, liked) }
        }
        confirm(owner, uri, liked, fromController = true)
    }

    /** The caller already admitted the write and its confirmation under the original account. */
    internal fun recordConfirmed(uri: String, liked: Boolean, fromController: Boolean = false) {
        val owner = accounts?.capture()
        if (accounts != null && owner == null) return
        confirm(owner, uri, liked, fromController)
    }

    /** The on-screen collection also needs to follow writes made outside the view model. */
    internal fun observeControllers(observer: (AccountLocalDataCoordinator.Access, String, Boolean) -> Unit): AutoCloseable {
        controllers += observer
        return AutoCloseable { controllers.remove(observer) }
    }

    private fun confirm(owner: AccountLocalDataCoordinator.Access?, uri: String, liked: Boolean, fromController: Boolean) {
        use(owner) {
            written[uri] = Write(++revision, now() + WRITE_GRACE_MS)
            updateLocked(uri, liked)
        }
        if (fromController && owner != null) controllers.forEach { it(owner, uri, liked) }
    }

    private fun updateLocked(uri: String, liked: Boolean) {
        // Whoever was asking meanwhile, the watch or the car, was asking about before (B-15): that answer, coming
        // after this one, emptied a heart the account had just taken.
        asked -= uri
        if (liked) negativeUntil.remove(uri) else negativeUntil[uri] = now() + TRUSTED_MS
        saved.value = if (liked) saved.value + uri else saved.value - uri
    }
}
