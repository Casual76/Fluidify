@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.lelonio.square.playback

import android.app.Application
import android.os.Bundle
import android.os.Looper
import android.os.Process
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

/** Real session connection/dispatch callbacks. No app startup, native engine or account network. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class MediaBrowseTreeTrustTest {
    private lateinit var app: Application
    private lateinit var player: ExoPlayer
    private lateinit var session: MediaLibrarySession
    private lateinit var tree: MediaBrowseTree
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val uri = "spotify:track:owned-cache-observation"
    private val like = "dev.lelonio.square.LIKE"
    private val read = "dev.lelonio.square.IS_LIKED"
    private val shuffle = "dev.lelonio.square.SHUFFLE"
    private val writes = mutableListOf<Pair<String, Boolean>>()
    private val reads = mutableListOf<String>()
    private val known = mutableSetOf(uri)

    @Before fun prepare() {
        app = ApplicationProvider.getApplicationContext()
        player = ExoPlayer.Builder(app).build()
        player.setMediaItem(MediaItem.fromUri(uri).buildUpon().setMediaId(uri).build())
        tree = MediaBrowseTree(app, scope, object : SessionLikedTracks {
            override suspend fun isLiked(uri: String): Boolean {
                reads += uri
                return uri in known
            }
            override suspend fun set(uri: String, liked: Boolean) {
                writes += uri to liked
                if (liked) known += uri else known -= uri
            }
        })
        session = MediaLibrarySession.Builder(app, player, tree).build()
    }

    @After fun release() {
        if (::session.isInitialized) session.release()
        if (::player.isInitialized) player.release()
        scope.cancel()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun controller(own: Boolean, trusted: Boolean = false, packageName: String = "third.party.controller") =
        MediaSession.ControllerInfo.createTestOnlyControllerInfo(
            packageName, Process.myPid(), Process.myUid() + if (own) 0 else 100,
            1, 1, trusted, Bundle.EMPTY, /* packageNameVerified, Media3 1.11 */ true)

    private fun command(action: String) = SessionCommand(action, Bundle.EMPTY)

    @Test fun untrustedConnectionCanReadButCannotControl() {
        val result = tree.onConnect(session, controller(own = false))
        assertTrue(result.isAccepted)
        assertFalse(result.availableSessionCommands.contains(command(like)))
        assertFalse(result.availableSessionCommands.contains(command(read)))
        assertFalse(result.availableSessionCommands.contains(command(shuffle)))
        assertFalse(result.availablePlayerCommands.contains(Player.COMMAND_PLAY_PAUSE))
        assertTrue(result.availablePlayerCommands.contains(Player.COMMAND_GET_CURRENT_MEDIA_ITEM))
    }

    @Test fun trustedMediaControllerCannotBorrowAccountAuthority() {
        val result = tree.onConnect(session, controller(own = false, trusted = true))
        assertTrue(result.isAccepted)
        assertFalse(result.availableSessionCommands.contains(command(like)))
        assertFalse(result.availableSessionCommands.contains(command(read)))
    }

    @Test fun claimedApplicationPackageDoesNotReplaceUidCheck() {
        val foreign = controller(own = false, trusted = true, packageName = app.packageName)
        assertFalse(tree.onConnect(session, foreign).availableSessionCommands.contains(command(like)))
        assertEquals(SessionError.ERROR_PERMISSION_DENIED,
            tree.onCustomCommand(session, foreign, command(read), Bundle.EMPTY).get(3, TimeUnit.SECONDS).resultCode)
    }

    @Test fun directForeignDispatchCannotBypassTheAccountCommandBoundary() {
        val foreign = controller(own = false)
        for (action in listOf(like, read)) {
            val reply = tree.onCustomCommand(session, foreign, command(action), Bundle().apply {
                putString("uri", uri)
                putBoolean("remove", true)
            }).get(3, TimeUnit.SECONDS)
            assertEquals(action, SessionError.ERROR_PERMISSION_DENIED, reply.resultCode)
        }
        assertEquals(setOf(uri), known)
        assertTrue(reads.isEmpty())
        assertTrue(writes.isEmpty())
    }

    @Test fun ownUidRetainsCommandsAndReachesTheLibraryRead() {
        val own = controller(own = true, packageName = app.packageName)
        val result = tree.onConnect(session, own)
        assertTrue(result.availableSessionCommands.contains(command(like)))
        assertTrue(result.availableSessionCommands.contains(command(read)))
        val reply = tree.onCustomCommand(session, own, command(read), Bundle().apply { putString("uri", uri) }).get(3, TimeUnit.SECONDS)
        assertEquals(SessionResult.RESULT_SUCCESS, reply.resultCode)
        assertTrue(reply.extras.getBoolean("liked"))
        assertEquals(listOf(uri), reads)
        assertTrue(writes.isEmpty())
    }

    @Test fun ownUidWriteReachesTheLibrarySinkOnce() {
        val own = controller(own = true, packageName = app.packageName)
        val reply = tree.onCustomCommand(session, own, command(like), Bundle().apply {
            putString("uri", uri)
            putBoolean("remove", true)
        }).get(3, TimeUnit.SECONDS)
        assertEquals(SessionResult.RESULT_SUCCESS, reply.resultCode)
        assertEquals(listOf(uri to false), writes)
        assertFalse(uri in known)
        assertTrue(reads.isEmpty())
    }

    @Test fun untrustedCustomTransportCannotChangePlayback() {
        val result = tree.onCustomCommand(session, controller(own = false), command(shuffle), Bundle.EMPTY)
        assertEquals(SessionError.ERROR_PERMISSION_DENIED, result.get(3, TimeUnit.SECONDS).resultCode)
        assertFalse(player.shuffleModeEnabled)
    }

    private fun installController(packageName: String, signature: String, flags: Int = 0) {
        val uid = if (packageName == app.packageName) Process.myUid() else Process.myUid() + 100
        val pkg = android.content.pm.PackageInfo().apply {
            this.packageName = packageName
            applicationInfo = android.content.pm.ApplicationInfo().apply {
                this.packageName = packageName
                this.uid = uid
                this.flags = flags
            }
            signatures = arrayOf(android.content.pm.Signature(signature))
        }
        shadowOf(app.packageManager).installPackage(pkg)
    }

    @Test fun pampaTransportRequiresMatchingCertificates() {
        installController(app.packageName, "002a")
        installController("dev.pampa.pampai", "002a")
        val pampa = controller(own = false, packageName = "dev.pampa.pampai")
        assertTrue(tree.onConnect(session, pampa).availablePlayerCommands.contains(Player.COMMAND_PLAY_PAUSE))
        assertFalse(tree.onConnect(session, pampa).availableSessionCommands.contains(command(like)))

        installController("dev.pampa.pampai", "004f")
        assertFalse(tree.onConnect(session, pampa).availablePlayerCommands.contains(Player.COMMAND_PLAY_PAUSE))
    }

    @Test fun androidAutoUsesItsInstalledSystemUid() {
        val name = "com.google.android.projection.gearhead"
        val auto = controller(own = false, packageName = name)
        installController(name, "003b")
        assertFalse(tree.onConnect(session, auto).availablePlayerCommands.contains(Player.COMMAND_PLAY_PAUSE))
        installController(name, "003b", android.content.pm.ApplicationInfo.FLAG_SYSTEM)
        assertTrue(tree.onConnect(session, auto).availablePlayerCommands.contains(Player.COMMAND_PLAY_PAUSE))
    }

    @Test fun trustedForeignTransportStillReachesThePlayer() {
        val foreign = controller(own = false, trusted = true)
        assertFalse(player.shuffleModeEnabled)
        assertEquals(SessionResult.RESULT_SUCCESS,
            tree.onCustomCommand(session, foreign, command(shuffle), Bundle.EMPTY).get(3, TimeUnit.SECONDS).resultCode)
        assertTrue(player.shuffleModeEnabled)
    }

    /** F-4: no control in the app could put a slowed song right again, so nobody outside it can slow one. */
    @Test fun nobodyIsOfferedTheSpeed() {
        for (who in listOf(controller(own = true, packageName = app.packageName), controller(own = false, trusted = true))) {
            assertFalse(tree.onConnect(session, who).availablePlayerCommands.contains(Player.COMMAND_SET_SPEED_AND_PITCH))
        }
        assertTrue(tree.onConnect(session, controller(own = true)).availablePlayerCommands.contains(Player.COMMAND_PLAY_PAUSE))
    }

    /** F-20: the first press of shuffle gave the notification the car's buttons, and the radio was gone. */
    @Test fun theNotificationKeepsItsRadioWhenShuffleIsPressed() {
        fun connect(hints: Bundle) = androidx.media3.session.MediaController.Builder(app, session.token)
            .setConnectionHints(hints).buildAsync().also { future ->
                val until = System.currentTimeMillis() + 5_000
                while (!future.isDone && System.currentTimeMillis() < until) shadowOf(Looper.getMainLooper()).idle()
            }.get(1, TimeUnit.SECONDS)
        val shade = connect(Bundle().apply { putBoolean(androidx.media3.session.MediaController.KEY_MEDIA_NOTIFICATION_CONTROLLER_FLAG, true) })
        val other = connect(Bundle.EMPTY)
        fun buttons(of: androidx.media3.session.MediaController) = of.mediaButtonPreferences.map { it.sessionCommand?.customAction }
        val radio = "dev.lelonio.square.RADIO"
        val again = "dev.lelonio.square.REPEAT"
        try {
            assertEquals(listOf(shuffle, radio), buttons(shade))
            assertEquals(listOf(shuffle, again), buttons(other))
            other.sendCustomCommand(command(shuffle), Bundle.EMPTY)
            repeat(20) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }
            assertTrue(player.shuffleModeEnabled)
            assertEquals(listOf(shuffle, radio), buttons(shade))
            assertEquals(listOf(shuffle, again), buttons(other))
        } finally {
            shade.release(); other.release()
        }
    }
}
