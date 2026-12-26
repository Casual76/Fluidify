// SPDX-License-Identifier: GPL-3.0-or-later
@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.lelonio.square.playback

import android.content.Context
import android.os.Looper
import androidx.media3.session.MediaController
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.test.core.app.ApplicationProvider
import com.google.common.util.concurrent.ListenableFuture
import dev.lelonio.square.data.AccountLocalDataFixture
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.RemoteConnect
import dev.lelonio.square.data.RemotePlayback
import dev.lelonio.square.data.RemoteQueue
import dev.lelonio.square.data.RemoteQueueItem
import dev.lelonio.square.data.SpotifyNetworkPolicy
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * CB-2: «Undo» in the queue down the road the app takes, a [MediaController] over the session, with the built-in
 * player. Straight on the player it always worked: it was the controller's own guess that hid the song in the wrong place.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = PlaybackCoherenceTest.Host::class)
class QueuePutBackTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val songs = (0 until 30).map { CatalogTrack("spotify:track:$it", "Song $it", "Artist", durationMs = 180_000) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val queue = PlayQueue()
    private val requeued = java.util.concurrent.CopyOnWriteArrayList<String>()
    private val player by lazy {
        LibrespotPlayer(context, Looper.getMainLooper(), queue, fadeOutThen = { it() }, fadeIn = {},
            loadQueueCommand = { _, _, _, _, _, _, _ -> }, refreshRemoteState = {},
            remoteQueueCommand = { device, _ -> requeued.add(device) },
            airPodsPauseCommand = {}, airPodsPlayCommand = {}).also { it.shutdownEngineOnRelease = false }
    }
    private val fixture = AccountLocalDataFixture().also { runBlocking { it.connect() } }
    /** What Spotify has by the name that is said. */
    private var found = emptyList<CatalogTrack>()
    private val session by lazy {
        MediaLibrarySession.Builder(context, I05PlaybackIntentPlayer(player, {}, {}), MediaBrowseTree(context, scope, object : SessionLikedTracks {
            override suspend fun isLiked(uri: String) = false
            override suspend fun set(uri: String, liked: Boolean) = Unit
        }, fixture.accounts) { _, _ -> found }).setId(java.util.UUID.randomUUID().toString()).build()
    }
    private val controller by lazy { await(MediaController.Builder(context, session.token).buildAsync()) }

    @After fun release() {
        controller.release(); session.release(); player.release(); scope.cancel()
        settle()
    }

    private fun settle() = repeat(20) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(2) }
    private fun <T> await(future: ListenableFuture<T>): T {
        val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (!future.isDone && System.nanoTime() < until) shadowOf(Looper.getMainLooper()).idle()
        return future.get(1, TimeUnit.SECONDS)
    }

    private fun play(count: Int, at: Int = 0) {
        controller.setMediaItems(songs.take(count).map { it.toQueueItem() }, at, 0)
        settle()
    }
    private fun queueByHand(vararg which: Int) = which.forEach {
        controller.addMediaItem(songs[it].toQueueItem(playNext = true)); settle()
    }
    private fun ids() = queue.items.map { it.uri.substringAfterLast(':').toInt() }
    private fun shown() = (0 until controller.mediaItemCount).map { controller.getMediaItemAt(it).mediaId.substringAfterLast(':').toInt() }
    private fun takeOut(index: Int) = checkNotNull(DisplayedPlaybackQueue(controller).remove(index)).also { settle() }
    private fun undo(removed: RemovedQueueItem): QueuePutBack {
        val answer = scope.async { removed.putBack() }
        val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (!answer.isCompleted && System.nanoTime() < until) settle()
        return runBlocking { answer.await() }.also { settle() }
    }

    @Test fun aSongOfTheListGoesBackToItsPlace() {
        play(6)
        val removed = takeOut(3)
        assertEquals(listOf(0, 1, 2, 4, 5), ids())
        assertEquals(QueuePutBack.IN_PLACE, undo(removed))
        assertEquals((0..5).toList(), ids())
        assertEquals("and the app shows what the player has", ids(), shown())
    }

    @Test fun aSongQueuedByHandGoesBackBeforeTheOthers() {
        play(3)
        queueByHand(10, 11, 12)
        assertEquals(listOf(0, 10, 11, 12, 1, 2), ids())
        val removed = takeOut(1)
        assertEquals(QueuePutBack.IN_PLACE, undo(removed))
        assertEquals(listOf(0, 10, 11, 12, 1, 2), ids())
        assertEquals(ids(), shown())
    }

    /** CB-6: the same playlist opened again has the same songs side by side, and the song is already there. */
    @Test fun aQueueChosenAgainIsAnotherQueue() {
        play(6)
        val removed = takeOut(3)
        play(6, at = 1)
        assertEquals(QueuePutBack.GONE, undo(removed))
        assertEquals((0..5).toList(), ids())
    }

    /** A title that nobody finds leaves the queue as it was, and «Undo» with it. One that comes is another queue. */
    @Test fun onlyATitleThatComesMakesItAnotherQueue() {
        fun say(words: String) = controller.setMediaItem(androidx.media3.common.MediaItem.Builder().setRequestMetadata(
            androidx.media3.common.MediaItem.RequestMetadata.Builder().setSearchQuery(words).build()).build())
        play(6)
        val removed = takeOut(3)
        say("nothing by that name"); controller.play(); settle()
        assertEquals(QueuePutBack.IN_PLACE, undo(removed))
        assertEquals((0..5).toList(), ids())
        val again = takeOut(3)
        found = listOf(songs[20], songs[21])
        say("a title"); controller.play(); settle()
        assertEquals(listOf(20, 21), ids())
        assertEquals(QueuePutBack.GONE, undo(again))
        assertEquals(listOf(20, 21), ids())
    }

    /** C-2: the removal did not get through, and the row is back by itself: «Undo» has nothing to put. */
    @Test fun aRowThatNeverLeftIsNotPutBackTwice() {
        play(6)
        fun put(row: QueueRow) = runBlocking { putBackInto(player, row)() }.also { settle() }
        fun row(copies: Int) = QueueRow(player.getMediaItemAt(3), 3, before = songs[2].uri, after = songs[4].uri, copies = copies)
        assertEquals(QueuePutBack.IN_PLACE, put(row(copies = 1)))
        assertEquals((0..5).toList(), ids())
        // It had left one of two: the other is no reason to leave it out.
        assertEquals(QueuePutBack.IN_PLACE, put(row(copies = 2)))
        assertEquals(2, ids().count { it == 3 })
    }

    @Test fun undoBeforeTheSpeakerPublishesTheRemovalRestoresTheSongOnce() = undoOnSpeaker(repeating = false)

    @Test fun undoRestoresOneCopyWhenTheNextLapStillHasTheSameUid() = undoOnSpeaker(repeating = true)

    @org.robolectric.annotation.Implements(dev.lelonio.square.nativecore.NativeBridge::class)
    class RefusedEdit {
        @org.robolectric.annotation.Implementation
        fun remoteQueueEdit(deviceId: String, op: String, uid: String, before: String) {
            throw java.io.IOException("refused")
        }
    }

    @Test @Config(shadows = [RefusedEdit::class])
    fun undoAfterARefusedRemovalFindsTheSongStillInPlace() = undoOnSpeaker(repeating = false, refused = true)

    private fun undoOnSpeaker(repeating: Boolean, refused: Boolean = false) {
        SpotifyNetworkPolicy.setManual(false)
        val policy = SpotifyNetworkPolicy.bindNative(enter = { AutoCloseable {} }) {}
        val projection = org.robolectric.util.ReflectionHelpers.getField<kotlinx.coroutines.flow.MutableStateFlow<RemoteConnect.Projection>>(
            RemoteConnect, "_projection")
        val now = RemotePlayback("speaker", "Speaker", songs[0].uri, "Now", "Artist", "", "", "", 0, 60_000,
            playing = true, shuffle = false, repeatContext = false, repeatTrack = false)
        fun publish(vararg ids: Int) {
            val rows = RemoteQueue(ids.map { RemoteQueueItem(songs[it].uri, "u$it", "Track", "Artist", "", "") })
            projection.value = RemoteConnect.Projection(now, rows, SpotifyNetworkPolicy.capture(), true, "speaker")
            player.showRemote(now, rows)
            settle()
        }
        try {
            if (repeating) publish(0, 1, 2, 0, 1, 2) else publish(0, 1, 2)
            val row = QueueRow(songs[1].toQueueItem(), 1, songs[0].uri, songs[2].uri, copies = if (repeating) 2 else 1,
                device = "speaker", uid = "u1")
            if (refused) RemoteConnect.removeFromQueue("speaker", projection.value.queue.items[1])
            val answer = scope.async { controller.putBack(row) }
            settle()
            if (!refused) {
                assertEquals(false, answer.isCompleted)
                if (repeating) publish(0, 2, 0, 1, 2) else publish(0, 2)
            }
            shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
            val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
            while (!answer.isCompleted && System.nanoTime() < until) settle()
            check(answer.isCompleted)
            assertEquals(if (refused) QueuePutBack.IN_PLACE else QueuePutBack.ELSEWHERE, runBlocking { answer.await() })
            assertEquals(if (refused) emptyList() else listOf("speaker"), requeued)
        } finally { RemoteConnect.clear(); policy.close() }
    }

    /** What the service itself refuses, whoever sends it: the account that took the song out is not this one. */
    @Test fun aSongOfAnotherAccountIsNotPutBack() {
        play(6)
        val row = QueueRow(songs[9].toQueueItem(), 3, before = songs[2].uri, after = songs[3].uri,
            epoch = PlaybackService.mediaAccountEpoch + 1)
        val answer = scope.async { controller.putBack(row) }
        val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (!answer.isCompleted && System.nanoTime() < until) settle()
        assertEquals(QueuePutBack.GONE, runBlocking { answer.await() })
        assertEquals((0..5).toList(), ids())
    }
}
