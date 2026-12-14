package dev.lelonio.square.testing

import android.os.FileObserver
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

/**
 * Robolectric's own FileObserver shadow opens a java.nio WatchService, which on
 * Linux is one kernel inotify instance, as soon as a FileObserver is built, and
 * never closes it: not in stopWatching(), not in finalize(). Every test that
 * builds the app's credential observers (LocalSpotifyAuthority.forContext, at every SquareApplication start) therefore kept two or three
 * instances open until the test JVM exited, and a full run reached
 * fs.inotify.max_user_instances (128 on the VM): "User limit of inotify
 * instances reached" in whichever classes came next.
 *
 * This shadow, registered for every test of the module in robolectric.properties,
 * replaces it: a FileObserver in a test opens nothing and delivers no events.
 * No test relied on those events (Robolectric only delivers them from a
 * background thread, at an unknown time); a test about a credential change
 * calls the reaction itself. The app's code is untouched: on the device the
 * observers are the platform's own. See docs/piano-4.0/correzioni/INOTIFY.md.
 */
@Implements(FileObserver::class)
class QuietFileObserverShadow {
    @Implementation fun startWatching() = Unit
    @Implementation fun stopWatching() = Unit
}
