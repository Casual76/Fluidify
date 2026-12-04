package dev.lelonio.square.playback

import android.app.Application
import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
        ).map { it.activityInfo.name }
        assertTrue("receivers: $receivers", "androidx.media3.session.MediaButtonReceiver" in receivers)
    }

    @Test fun theReceiverHasOneServiceToResumeIn() {
        val context = RuntimeEnvironment.getApplication()
        val services = context.packageManager.queryIntentServices(
            Intent("androidx.media3.session.MediaLibraryService").setPackage(context.packageName), 0,
        ).map { it.serviceInfo.name }
        assertEquals(listOf(PlaybackService::class.java.name), services)
    }
}
