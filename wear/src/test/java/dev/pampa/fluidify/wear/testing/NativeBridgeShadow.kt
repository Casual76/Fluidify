package dev.pampa.fluidify.wear.testing

import android.content.Context
import dev.lelonio.square.nativecore.NativeBridge
import dev.lelonio.square.nativecore.NativeEvents
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

/**
 * The engine under the watch's own service, for the tests that start the real one. It takes a queue
 * only once it has been started, as the native one does, and plays at once what it is given.
 * Everything else of the bridge answers with nothing.
 */
@Implements(NativeBridge::class)
class NativeBridgeShadow {
    @Implementation fun initContext(context: Context) = Unit
    @Implementation fun setAudioOutput(output: Any) = Unit
    @Implementation fun setDownloadRoot(path: String) = Unit
    @Implementation fun setDeviceType(kind: String) = Unit
    @Implementation fun isConnected(): Boolean = false
    @Implementation fun isEstablished(): Boolean = established

    @Implementation fun start(clientId: String, deviceName: String, deviceId: String, accessToken: String, credentialsDir: String,
        cacheDir: String, language: String, bitrateKbps: Int, crossfadeMs: Int, listener: NativeEvents) {
        starts++
        while (held) Thread.sleep(5)
        check(!refuses) { "the engine does not start" }
        onStart(accessToken, credentialsDir)
        events = listener
    }

    @Implementation fun shutdown() { events = null; shutdowns++ }

    @Implementation fun loadQueue(uris: List<String>, index: Int, startPlaying: Boolean, positionMs: Int, contextUri: String, playAsContext: Boolean) =
        load(uris, index, startPlaying, positionMs)

    @Implementation fun loadOwnedQueue(uris: List<String>, index: Int, startPlaying: Boolean, positionMs: Int, contextUri: String,
        playAsContext: Boolean, restoreNonce: String) = load(uris, index, startPlaying, positionMs)

    @Implementation fun play() { say("playing") }
    @Implementation fun pause() { say("paused") }
    @Implementation fun playingHere(): String = playingHere
    @Implementation fun tracksMetadata(urisJson: String): String = names

    private fun load(uris: List<String>, index: Int, playing: Boolean, positionMs: Int) {
        check(events != null) { "engine not started" }
        loads += uris
        song = uris[index]; place = positionMs.toLong()
        say(if (playing) "playing" else "paused")
    }

    private fun say(what: String) { if (!silent) checkNotNull(events) { "engine not started" }.onEvent(what, song, place) }

    companion object {
        @Volatile var events: NativeEvents? = null
        @Volatile var starts = 0
        @Volatile var shutdowns = 0
        @Volatile var onStart: (String, String) -> Unit = { _, _ -> }

        /** The start takes its time, for as long as this is true. */
        @Volatile var held = false
        @Volatile var refuses = false

        /** The account has the watch among its devices. */
        @Volatile var established = false

        /** It takes what it is told and answers nothing, as the real one with a song it cannot have. */
        @Volatile var silent = false

        /** What it plays by its own word, and the names of songs asked for, as the real one writes them. */
        @Volatile var playingHere = "{}"
        @Volatile var names = "[]"
        val loads: MutableList<List<String>> = java.util.concurrent.CopyOnWriteArrayList()
        @Volatile private var song = ""
        @Volatile private var place = 0L

        fun reset() { events = null; starts = 0; shutdowns = 0; onStart = { _, _ -> }; held = false; refuses = false; established = false; silent = false; playingHere = "{}"; names = "[]"; loads.clear(); song = ""; place = 0 }
    }
}
