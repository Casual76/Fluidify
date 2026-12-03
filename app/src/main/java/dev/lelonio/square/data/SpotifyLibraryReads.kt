package dev.lelonio.square.data

/**
 * Whether something is in the account's library: an artist or a person
 * followed, an album or a song saved, a playlist kept (the tick on the follow
 * button and on the plus; C2, C3).
 *
 * A playlist is asked of the rootlist, the list of lists, where the plus puts
 * it, and never of the gateway: `areEntitiesInLibrary` does not look there and
 * says no for every playlist, which put a plus on the account's own playlists
 * and made each tap add another copy (Square `f915b407`). Everything else is
 * asked of the gateway first. Then, for both, the Web API's
 * `me/library/contains`, which replaced the per-kind questions in March 2026,
 * and the old per-kind question for a credential it still answers.
 *
 * Null when nobody will say, which leaves the button off rather than wrong.
 * Each road is a function so the order can be tested; see
 * SpotifyLibraryReadsTest.
 */
internal class SpotifyLibraryReads(
    /** The URIs of the playlists in the rootlist, or null when it could not be read. */
    private val rootlist: suspend () -> List<String>?,
    /** The gateway's lookup, one answer per URI, or null. */
    private val gatewayLookup: suspend (List<String>) -> List<Boolean>?,
    /** Whether there is a Web API application to ask at all. */
    private val webApiReady: () -> Boolean,
    /** `me/library/contains`; throws when refused. */
    private val webContains: suspend (String) -> List<Boolean>,
    /** The old per-kind question; throws when refused, null when there is none for the kind. */
    private val legacy: suspend (kind: String, id: String) -> Boolean?,
) {

    suspend fun kept(uri: String): Boolean? {
        val kind = SpotifyLibraryWrites.kindOf(uri) ?: return null
        when (kind) {
            "playlist" -> rootlist()?.let { return uri in it }
            // People are not in the gateway's library lookup.
            "user" -> Unit
            else -> gatewayLookup(listOf(uri))?.singleOrNull()?.let { return it }
        }
        if (!webApiReady()) return null
        quietly { webContains(uri).singleOrNull() }?.let { return it }
        return quietly { legacy(kind, uri.substringAfterLast(':')) }
    }

    private suspend fun <T> quietly(block: suspend () -> T): T? = try {
        block()
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (refused: Exception) {
        android.util.Log.i(TAG, "cannot tell what is kept: ${refused.message}")
        null
    }

    private companion object {
        const val TAG = "SpotifyLibrary"
    }
}
