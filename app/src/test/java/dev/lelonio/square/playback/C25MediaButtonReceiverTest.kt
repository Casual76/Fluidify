package dev.lelonio.square.playback

import android.app.Application
import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import android.view.KeyEvent
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.PlaybackStore
import dev.lelonio.square.data.SavedPlayback
import org.robolectric.Shadows.shadowOf
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * C25 (from Square ab60ac26): a media button with the app closed reaches Media3's
 * receiver, which has exactly one session service to start with it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = C25MediaButtonReceiverTest.Host::class)
class C25MediaButtonReceiverTest {
    class Host : Application()

    @Test fun aMediaButtonWithTheAppClosedReachesMedia3sReceiver() {
        val context = RuntimeEnvironment.getApplication()
        val receivers = context.packageManager.queryBroadcastReceivers(
            Intent(Intent.ACTION_MEDIA_BUTTON).setPackage(context.packageName), 0,
        )
        val receiver = receivers.single { it.activityInfo.name == ColdMediaButtonReceiver::class.java.name }
        assertTrue(receiver.activityInfo.exported)
        assertEquals("android.permission.MEDIA_CONTENT_CONTROL", receiver.activityInfo.permission)
    }

    @Test fun theReceiverHasOneServiceToResumeIn() {
        val context = RuntimeEnvironment.getApplication()
        val services = context.packageManager.queryIntentServices(
            Intent("androidx.media3.session.MediaLibraryService").setPackage(context.packageName), 0,
        ).map { it.serviceInfo.name }
        assertEquals(listOf(PlaybackService::class.java.name), services)
    }
    private val context get() = RuntimeEnvironment.getApplication()
    private fun keyPress() = Intent(Intent.ACTION_MEDIA_BUTTON).putExtra(
        Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY),
    )

    private fun saveQueue() {
        PlaybackStore(context).save(SavedPlayback(
            listOf(CatalogTrack("spotify:track:c25", "Song", "Artist")), index = 0, positionMs = 12L,
        ))
    }

    @Test fun noQueueDoesNotRequestForegroundStart() {
        ColdMediaButtonReceiver { true }.onReceive(context, keyPress())
        assertNull(shadowOf(context).nextStartedService)
    }

    @Test fun revokedAccountDoesNotRequestForegroundStartEvenWithSavedQueue() {
        saveQueue()
        ColdMediaButtonReceiver { false }.onReceive(context, keyPress())
        assertNull(shadowOf(context).nextStartedService)
    }

    @Test fun unrelatedKeyDoesNotRequestForegroundStartWithAValidAccountAndQueue() {
        saveQueue()
        val key = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOLUME_UP)
        ColdMediaButtonReceiver { true }.onReceive(context, keyPress().putExtra(Intent.EXTRA_KEY_EVENT, key))
        assertNull(shadowOf(context).nextStartedService)
    }

    @Test fun admittedKeyStartsPlaybackServiceWithItsReceipt() {
        saveQueue()
        ColdMediaButtonReceiver { true }.onReceive(context, keyPress())
        val start = shadowOf(context).nextStartedService
        assertEquals(PlaybackService::class.java.name, start.component?.className)
        assertTrue(ColdMediaButtonReceiver.admitted(start))
    }

    @Test fun mediaKeyWithoutReceiverAdmissionIsRejected() {
        assertFalse(ColdMediaButtonReceiver.admitted(keyPress()))
    }
}
