package dev.lelonio.square.data

/**
 * Making a playlist, private: with the engine, as Spotify's own clients do, so
 * it works without an application of the listener's own (Alessio, 3/12;
 * Square `53e50d63`), and with the Web API's `me/playlists` only as the
 * fallback.
 *
 * Making one is not idempotent, so the fallback is taken only when the engine
 * certainly made nothing: no engine at all, or an error raised before the
 * request left (the native side starts those with `unsent:`). Any other
 * failure of the first step — refused, timed out, unreadable — may have made
 * the playlist, and is reported rather than answered with a second one. Once
 * the playlist exists every later step (into the library, its name) is retried
 * on the same URI and never by making another.
 *
 * Each step is a function so the rules can be tested; see
 * SpotifyPlaylistCreationTest.
 */
internal class SpotifyPlaylistCreation(
    /** Whether the engine has a session to make it with. */
    private val engineReady: () -> Boolean,
    /** The playlist service's create; the new URI. Throws. */
    private val engineCreate: suspend (name: String) -> String,
    /** Into the library, private; never twice (see NativeBridge.keepNewPlaylist). Throws. */
    private val engineKeep: suspend (uri: String) -> Unit,
    /** Its name, again, in a change of its own. Throws. */
    private val engineName: suspend (uri: String, name: String) -> Unit,
    /** The Web API's own way, for when the engine certainly made nothing. */
    private val webCreate: suspend (name: String) -> CatalogPlaylist,
    /** The account that will own it, for the row the library shows. */
    private val accountId: String,
) {

    /** The playlist exists but could not be put into the library. */
    class NotKept(val uri: String, cause: Throwable) :
        IllegalStateException("The playlist was made but not added to the library", cause)

    suspend fun create(name: String): CatalogPlaylist {
        val title = name.trim()
        require(title.isNotEmpty()) { "A playlist needs a name" }
        if (!engineReady()) return webCreate(title)

        val uri = try {
            engineCreate(title)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            if (unsent(failure)) {
                android.util.Log.i(TAG, "engine made nothing; the Web API makes it")
                return webCreate(title)
            }
            throw failure
        }

        try {
            twice { engineKeep(uri) }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            throw NotKept(uri, failure)
        }
        // Spotify's own clients name a new playlist again in a change of its
        // own: without it, it can show as untitled (Square `53e50d63`). The
        // playlist is made and kept either way, so a refusal here is logged
        // rather than undoing anything.
        try {
            twice { engineName(uri, title) }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            android.util.Log.w(TAG, "new playlist not named again: ${failure.message}")
        }
        return CatalogPlaylist(uri, title, null, owner = accountId, editable = true)
    }

    private suspend fun twice(step: suspend () -> Unit) {
        try {
            step()
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (first: Exception) {
            android.util.Log.i(TAG, "retrying once: ${first.message}")
            step()
        }
    }

    companion object {
        private const val TAG = "SpotifyPlaylists"

        /** Whether an engine failure says nothing left the phone. */
        fun unsent(failure: Throwable): Boolean = failure.message?.startsWith("unsent:") == true
    }
}
