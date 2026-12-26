package dev.pampa.fluidify.wear.standalone

import android.content.Context
import dev.pampa.fluidify.wear.link.PhoneLink
import kotlinx.coroutines.flow.MutableSharedFlow

/**
 * Everything the watch needs to play on its own, made when first asked for.
 *
 * None of it is touched while the watch only remotes the phone: the native
 * library is not even loaded until [engine] starts it.
 */
class Standalone(context: Context, link: PhoneLink) {
    val prefs = StandalonePrefs(context)
    val network = NetworkBroker(context, prefs)
    val router = OutputRouter(context, prefs)
    val auth = WatchAuth(context, link, prefs)
    val engine = WatchEngine(context, auth, network, prefs)
    val queueMemory = WatchQueueMemory()
    val wait = WatchWait()

    /** Whether a call or an alarm holds the music played here, to give it back at its end. Set by the service. */
    var heldByACall: () -> Boolean = { false }

    /** A song played here is over by itself; see LibrespotPlayer.onSongEnded. */
    val songEnds = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
}
