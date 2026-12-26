@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.lelonio.square.playback

import android.os.Bundle
import android.os.Looper
import android.os.Process
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import androidx.media3.session.SessionError
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import dev.lelonio.square.R
import dev.lelonio.square.data.AccountLocalDataCoordinator
import dev.lelonio.square.data.AccountLocalDataFixture
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.HistoryAccess
import dev.lelonio.square.data.HistoryAccount
import dev.lelonio.square.data.RemotePlayback
import dev.lelonio.square.data.SpotifyNetworkPolicy
import dev.lelonio.square.ui.EXTRA_PLAY_NEXT
import dev.lelonio.square.ui.EXTRA_QUEUE_CYCLE_ANCHOR
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.ExecutionException

/** Real MediaBrowseTree callbacks with synthetic account authority and a recording Connect transport. */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = I06MediaBrowseIngressTest.Host::class)
class I06MediaBrowseIngressTest {
    class Host : android.app.Application(), CoreHost {
        override val qualityIsAutomatic = false
    }

    private fun track(uri: String, title: String = uri) = CatalogTrack(uri, title, "Artist", durationMs = 10_000)
    private fun item(uri: String, title: String = uri) = track(uri, title).toQueueItem()
    private val sink = object : SessionLikedTracks {
        override suspend fun isLiked(uri: String): Boolean? = error("not used")
        override suspend fun set(uri: String, liked: Boolean) = error("not used")
    }
    private inner class Harness(scope: CoroutineScope, val fixture: AccountLocalDataFixture,
        ensure: suspend (String?) -> Unit = {},
        tracks: suspend (String) -> List<CatalogTrack> = { emptyList() },
        downloaded: ((String) -> Boolean)? = null,
    ) : AutoCloseable {
        val context = dev.lelonio.square.data.accountDataTestContext()
        val player = ExoPlayer.Builder(context).build()
        val tree = MediaBrowseTree(context, scope, sink, fixture.accounts, ensure, downloaded) { _, node -> tracks(node) }
        var preparations = 0
        var plays = 0
        var interceptAdd: ((List<MediaItem>) -> Unit)? = null
        private val transport = object : androidx.media3.common.ForwardingPlayer(player) {
            override fun prepare() { preparations++ } // Do not open a synthetic URI in host tests.
            override fun play() { plays++; super.play() }
            override fun addMediaItems(mediaItems: List<MediaItem>) {
                val intercept = interceptAdd
                if (intercept == null) super.addMediaItems(mediaItems) else intercept(mediaItems)
            }
        }
        val session = MediaLibrarySession.Builder(context, transport, tree).build()
        val controller = MediaSession.ControllerInfo.createTestOnlyControllerInfo(
            context.packageName, Process.myPid(), Process.myUid(), 1, 1, true, Bundle.EMPTY, /* packageNameVerified, Media3 1.11 */ true)
        fun scoped(uri: String) = MediaItem.Builder()
            .setMediaId("sq/account/${fixture.accounts.capture()!!.requestSession}/sq/t/sq/recent/$uri")
            .setMediaMetadata(MediaMetadata.Builder().setTitle("Chosen").build()).build()
        fun set(items: List<MediaItem>, index: Int = 0, position: Long = 0) =
            tree.onSetMediaItems(session, controller, items.toMutableList(), index, position)
        fun queue() = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }
        fun add(items: List<MediaItem>) = tree.onAddMediaItems(session, controller, items.toMutableList())
        fun addConfirmed(item: MediaItem, destination: MediaLibrarySession = session) = addConfirmed(listOf(item), destination)
        fun addConfirmed(items: List<MediaItem>, destination: MediaLibrarySession = session) = tree.onCustomCommand(
            destination, controller, SessionCommand(I06_ENQUEUE_CONFIRMED, Bundle.EMPTY), i06QueueArgs(items))
        fun widget(action: String, epoch: Long = PlaybackService.mediaAccountEpoch,
            who: MediaSession.ControllerInfo = controller) = tree.onCustomCommand(session, who,
                SessionCommand(I06_WIDGET_TRANSPORT, Bundle.EMPTY), Bundle().apply {
                    putString(I06_WIDGET_ACTION, action); putLong(I06_WIDGET_ACCOUNT_EPOCH, epoch)
                })
        override fun close() { VideoPlaybackQueue.clear(); session.release(); player.release() }
    }
    private fun failure(future: ListenableFuture<*>): Throwable {
        try { future.get(); fail("Request should fail without changing playback") }
        catch (expected: ExecutionException) { return expected.cause!! }
        error("unreachable")
    }

    @Test fun confirmedAdditionRejectsTheLocalQueueThenWaitsForAnActualSpotifyOccurrence() = runTest {
        val fixture = AccountLocalDataFixture().also { it.connect() }
        Harness(this, fixture).use { h ->
            val song = item("spotify:track:a")
            h.player.setMediaItem(item("local:track:1"))
            val rejected = h.addConfirmed(song)
            runCurrent()
            assertTrue(failure(rejected) is I06QueueSourceMismatch)
            assertEquals("local:track:1", h.player.getMediaItemAt(0).mediaId)

            h.player.setMediaItem(song)
            val added = h.addConfirmed(song)
            runCurrent()
            assertEquals(SessionResult.RESULT_SUCCESS, added.get().resultCode)
            assertEquals(2, h.player.mediaItemCount)
            assertEquals(song.mediaId, h.player.getMediaItemAt(1).mediaId)
        }
    }

    /** F-10: an album is one addition, and it is confirmed only when all of it is there. */
    @Test fun aWholeBlockIsConfirmedOnceAllOfItIsInTheQueue() = runTest {
        val fixture = AccountLocalDataFixture().also { it.connect() }
        Harness(this, fixture).use { h ->
            h.player.setMediaItem(item("spotify:track:a"))
            val block = (1..300).map { item("spotify:track:b$it") } + item("spotify:track:a")
            var pending = emptyList<MediaItem>()
            h.interceptAdd = { pending = it; h.player.addMediaItems(it.take(3)) }
            val receipt = h.addConfirmed(block)
            runCurrent()
            assertFalse("three of them are not the album", receipt.isDone)
            h.player.addMediaItems(pending.drop(3))
            runCurrent()
            assertEquals(SessionResult.RESULT_SUCCESS, receipt.get().resultCode)
            assertEquals(1 + block.size, h.player.mediaItemCount)
        }
    }

    @Test fun anAdditionThatFailsIsNotBlamedOnTheConnection() {
        assertEquals(R.string.wf_root_queue_failed, i06FailureMessage(I06EnqueueRejected()))
        assertEquals(R.string.rete_coda_spotify_davanti, i06FailureMessage(I06QueueSourceMismatch(), "spotify:track:a"))
        assertEquals(R.string.rete_coda_file_davanti, i06FailureMessage(I06QueueSourceMismatch(), "local:track:1"))
        assertEquals(R.string.wf_i06_connection_failed, i06FailureMessage(IllegalStateException()))
    }

    /** The watch's way in: the same confirmed road, and an answer that is true in all three cases. */
    @Test fun aSongFromTheWatchIsQueuedOnlyWhenItIsThere() = runTest {
        val fixture = AccountLocalDataFixture().also { it.connect() }
        fun answer(outcome: Result<Unit>) = outcome.exceptionOrNull()
            ?.let { dev.lelonio.square.wear.PhoneWearBridge.queueFailure(it as Exception) }
        Harness(this, fixture).use { h ->
            suspend fun fromTheWatch(uri: String) = answer(runCatching { h.tree.enqueue({ h.session.player }, item(uri)) })

            h.player.setMediaItem(item("local:track:1"))
            assertEquals("queue-source", fromTheWatch("spotify:track:a"))
            assertEquals("the phone's files are left alone", 1, h.player.mediaItemCount)

            h.player.setMediaItem(item("spotify:track:initial"))
            assertNull(fromTheWatch("spotify:track:a"))
            assertEquals("spotify:track:a", h.player.getMediaItemAt(1).mediaId)

            h.interceptAdd = { } // taken in silence, as by a link lost at that very moment
            assertEquals("queue-unconfirmed", fromTheWatch("spotify:track:b"))
        }
    }

    @Test fun anotherSelectionCanRouteWhileAnAdditionAwaitsItsTimeline() = runTest {
        val fixture = AccountLocalDataFixture().also { it.connect() }
        Harness(this, fixture).use { h ->
            h.player.setMediaItem(item("spotify:track:initial"))
            var pending = emptyList<MediaItem>()
            h.interceptAdd = { pending = it }
            val receipt = h.addConfirmed(item("spotify:track:queued"))
            runCurrent()
            assertFalse(receipt.isDone)

            val next = h.set(listOf(item("spotify:track:next")))
            runCurrent()
            assertTrue("A selection can route before the earlier receipt arrives", next.isDone)
            assertEquals("spotify:track:next", next.get().mediaItems.single().mediaId)

            h.player.addMediaItems(pending)
            runCurrent()
            assertEquals(SessionResult.RESULT_SUCCESS, receipt.get().resultCode)
        }
    }

    @Test fun alreadyInsertedAdditionKeepsItsSuccessWhenAccountChanges() = runTest {
        val fixture = AccountLocalDataFixture().also { it.connect() }
        Harness(this, fixture).use { h ->
            h.player.setMediaItem(item("spotify:track:initial"))
            h.interceptAdd = { items ->
                h.player.addMediaItems(items)
                fixture.accounts.revoke()
            }
            val receipt = h.addConfirmed(item("spotify:track:queued"))
            runCurrent()
            assertEquals(SessionResult.RESULT_SUCCESS, receipt.get().resultCode)
            assertEquals(2, h.player.mediaItemCount)
        }
    }

    @Test fun remoteAdditionUsesOneConnectReceiptWithoutWaitingForTheMirror() = runTest {
        val fixture = AccountLocalDataFixture().also { it.connect() }
        val sent = mutableListOf<Pair<String, String>>()
        SpotifyNetworkPolicy.setManual(false)
        SpotifyNetworkPolicy.bindNative(enter = { AutoCloseable {} }) {}.use {
            Harness(this, fixture).use { h ->
                val player = LibrespotPlayer(org.robolectric.RuntimeEnvironment.getApplication(),
                    Looper.getMainLooper(), PlayQueue(),
                    fadeOutThen = { it() }, fadeIn = {},
                    refreshRemoteState = {},
                    remoteQueueCommand = { device, body -> sent += device to body },
                ).apply { shutdownEngineOnRelease = false }
                val session = MediaLibrarySession.Builder(h.context,
                    androidx.media3.common.ForwardingPlayer(player), h.tree).setId("remote-queue").build()
                try {
                    player.showRemote(RemotePlayback("pc", "PC", "spotify:track:initial", "Song", "Artist",
                        "Album", "", "", 0, 60_000, playing = true, shuffle = false,
                        repeatContext = false, repeatTrack = false))
                    val receipt = h.addConfirmed(listOf(item("spotify:track:queued"), item("spotify:track:then")), session).await()
                    assertEquals(SessionResult.RESULT_SUCCESS, receipt.resultCode)
                    assertEquals(1, player.mediaItemCount)
                    assertEquals("one song at a time, in order", listOf("spotify:track:queued", "spotify:track:then"),
                        sent.map { org.json.JSONObject(it.second).getJSONObject("command").getJSONObject("track").getString("uri") })
                    val (device, body) = sent.first()
                    assertEquals("pc", device)
                    val command = org.json.JSONObject(body).getJSONObject("command")
                    assertEquals("add_to_queue", command.getString("endpoint"))
                    assertEquals("spotify:track:queued", command.getJSONObject("track").getString("uri"))
                } finally {
                    session.release()
                    player.release()
                }
            }
        }
    }

    /** CB-4: the fifth fails and the first four stay there. It was a plain «couldn't add», and trying again doubled them. */
    @Test fun anAlbumHalfTakenByAnotherDeviceSaysHowMuchOfItIsThere() = runTest {
        val fixture = AccountLocalDataFixture().also { it.connect() }
        val sent = mutableListOf<String>()
        SpotifyNetworkPolicy.setManual(false)
        SpotifyNetworkPolicy.bindNative(enter = { AutoCloseable {} }) {}.use {
            Harness(this, fixture).use { h ->
                val player = LibrespotPlayer(org.robolectric.RuntimeEnvironment.getApplication(),
                    Looper.getMainLooper(), PlayQueue(), fadeOutThen = { it() }, fadeIn = {}, refreshRemoteState = {},
                    remoteQueueCommand = { _, body ->
                        if (sent.size == 4) throw java.io.IOException("Synthetic refusal")
                        sent += org.json.JSONObject(body).getJSONObject("command").getJSONObject("track").getString("uri")
                    },
                ).apply { shutdownEngineOnRelease = false }
                val session = MediaLibrarySession.Builder(h.context,
                    androidx.media3.common.ForwardingPlayer(player), h.tree).setId("half-an-album").build()
                try {
                    player.showRemote(RemotePlayback("pc", "PC", "spotify:track:initial", "Song", "Artist",
                        "Album", "", "", 0, 60_000, playing = true, shuffle = false,
                        repeatContext = false, repeatTrack = false))
                    val album = (1..14).map { item("spotify:track:$it") }
                    // Awaited as it comes: the other device answers from a thread of its own, not on the test's clock.
                    val half = h.addConfirmed(album, session).also { it.awaitDone() }
                    assertEquals(4, i06AwaitEnqueueReply(half, album.size))
                    assertEquals((1..4).map { "spotify:track:$it" }, sent)
                    // Asked again from there and still refused: none, which is a failure like any other.
                    assertTrue(failure(h.addConfirmed(album.drop(4), session).also { runCurrent(); it.awaitDone() }) is IllegalStateException)
                } finally {
                    session.release()
                    player.release()
                }
            }
        }
    }

    /** «Undo» on another device: it takes the song among those queued by hand, and that is what is said; or it does not. */
    @Test fun aSongPutBackOnAnotherDeviceSaysWhereItIsOrThatItIsNot() = runTest {
        val fixture = AccountLocalDataFixture().also { it.connect() }
        val sent = mutableListOf<String>()
        var refuses = false
        SpotifyNetworkPolicy.setManual(false)
        SpotifyNetworkPolicy.bindNative(enter = { AutoCloseable {} }) {}.use {
            Harness(this, fixture).use { h ->
                val player = LibrespotPlayer(org.robolectric.RuntimeEnvironment.getApplication(),
                    Looper.getMainLooper(), PlayQueue(), fadeOutThen = { it() }, fadeIn = {}, refreshRemoteState = {},
                    remoteQueueCommand = { _, body ->
                        if (refuses) throw java.io.IOException("Synthetic refusal")
                        sent += org.json.JSONObject(body).getJSONObject("command").getJSONObject("track").getString("uri")
                    },
                ).apply { shutdownEngineOnRelease = false }
                val session = MediaLibrarySession.Builder(h.context,
                    androidx.media3.common.ForwardingPlayer(player), h.tree).setId("undo-elsewhere").build()
                try {
                    player.showRemote(RemotePlayback("pc", "PC", "spotify:track:initial", "Song", "Artist",
                        "Album", "", "", 0, 60_000, playing = true, shuffle = false,
                        repeatContext = false, repeatTrack = false))
                    val row = QueueRow(item("spotify:track:out"), 1, before = "spotify:track:initial", after = null, copies = 1)
                    suspend fun undo() = h.tree.onCustomCommand(session, h.controller,
                        SessionCommand(QUEUE_PUT_BACK, Bundle.EMPTY), row.toArgs()).await().extras
                    assertEquals(QueuePutBack.ELSEWHERE.toResult().extras.toString(), undo().toString())
                    assertEquals(listOf("spotify:track:out"), sent)
                    refuses = true
                    assertEquals(QueuePutBack.NOT_NOW.toResult().extras.toString(), undo().toString())
                } finally {
                    session.release()
                    player.release()
                }
            }
        }
    }

    /** CB-8: the controller goes with the activity, and the addition does not: its answer is still to be had. */
    @Test fun theAnswerOutlivesTheControllerThatAsked() = runTest {
        val fixture = AccountLocalDataFixture().also { it.connect() }
        Harness(this, fixture).use { h ->
            h.player.setMediaItem(item("spotify:track:a"))
            val receipt = I06QueueReceipt.open()
            h.tree.onCustomCommand(h.session, h.controller, SessionCommand(I06_ENQUEUE_CONFIRMED, Bundle.EMPTY),
                i06QueueArgs(listOf(item("spotify:track:b"), item("spotify:track:c")), receipt))
            runCurrent()
            assertEquals(2, receipt.await(2))

            val refused = I06QueueReceipt.open()
            h.tree.onCustomCommand(h.session, h.controller, SessionCommand(I06_ENQUEUE_CONFIRMED, Bundle.EMPTY),
                i06QueueArgs(listOf(item("local:track:1")), refused))
            runCurrent()
            assertEquals(0, refused.await(1))
        }
    }

    private suspend fun ListenableFuture<*>.awaitDone() { runCatching { await() } }

    /** CB-4: nothing goes on arriving after whoever asked has been told it did not. */
    @Test fun aSlowDeviceStopsBeingAskedBeforeTheAnswerIsDue() = runTest {
        val asked = mutableListOf<Int>()
        val taken = i06AddInOrder(14, clock = { testScheduler.currentTime }) { at -> asked += at; delay(10_000); true }
        assertEquals("said as it is", asked.size, taken)
        assertTrue("$taken", taken in 1..13)
        assertTrue(testScheduler.currentTime < I06_ENQUEUE_REPLY_TIMEOUT_MS + 13 * I06_ENQUEUE_REPLY_PER_ITEM_MS)
        assertEquals("the one that fails is where it is asked from again", 5, i06AddInOrder(14, { 0L }) { it != 5 })
        assertEquals(2, i06AddInOrder(3, { 0L }) { if (it == 2) error("unreachable device") else true })
    }

    @Test fun controllerWaitExpiresAndCancelsTheOutstandingRequest() = runTest {
        val reply = SettableFuture.create<SessionResult>()
        assertEquals(0, i06AwaitEnqueueReply(reply))
        assertTrue(reply.isCancelled)
        assertEquals(I06_ENQUEUE_REPLY_TIMEOUT_MS, testScheduler.currentTime)
    }

    @Test fun browseProducedDuplicateRowSelectsItsOwnOccurrenceAndRejectsChangedShelf() = runTest {
        val fixture = AccountLocalDataFixture().also { it.connect() }
        var shelf = listOf(track("spotify:track:a"), track("spotify:track:b"),
            track("spotify:track:a"), track("spotify:track:c"))
        Harness(this, fixture, tracks = { shelf }).use { h ->
            val parent = "sq/account/${fixture.accounts.capture()!!.requestSession}/spotify:playlist:duplicates"
            val children = h.tree.onGetChildren(h.session, h.controller, parent, 0, 20, null)
            runCurrent()
            val rows = children.get().value!!
            assertNotEquals(rows[0].mediaId, rows[2].mediaId)
            val selected = h.set(listOf(rows[2]), position = 321)
            runCurrent()
            assertEquals(2, selected.get().startIndex)
            assertEquals(321L, selected.get().startPositionMs)
            shelf = shelf.drop(1)
            val stale = h.set(listOf(rows[2]))
            runCurrent()
            assertTrue(failure(stale) is IllegalArgumentException)
        }
    }

    /** Two songs asked for in the garage and one of them here: the other was a row like any other, with nothing to play. */
    @Test fun aDownloadedShelfHasOnlyTheSongsThatAreHere() = runTest {
        val fixture = AccountLocalDataFixture().also { it.connect() }
        val here = mutableSetOf("spotify:track:a")
        var asked = listOf("a", "waiting", "failed", "a", "waiting").map { track("spotify:track:$it") }
        Harness(this, fixture, tracks = { asked }, downloaded = { it in here }).use { h ->
            val shelf = "sq/account/${fixture.accounts.capture()!!.requestSession}/sq/d/spotify:playlist:trip"
            fun rows() = h.tree.onGetChildren(h.session, h.controller, shelf, 0, 20, null).also { runCurrent() }.get().value!!
            fun titles() = rows().map { it.mediaMetadata.title.toString().substringAfterLast(':') }
            assertEquals(listOf("a", "a"), titles())
            // The second time it comes, and not the first: the queue is what the shelf shows.
            val second = rows()[1]
            fun tapped() = h.set(listOf(second)).also { runCurrent() }.get()
            assertEquals(listOf("spotify:track:a", "spotify:track:a"), tapped().mediaItems.map { it.mediaId })
            assertEquals(1, tapped().startIndex)
            // Another arrives with the shelf open: the row tapped is still the one that was read.
            here += "spotify:track:waiting"
            assertEquals(listOf("a", "waiting", "a", "waiting"), tapped().mediaItems.map { it.mediaId.substringAfterLast(':') })
            assertEquals(2, tapped().startIndex)
            assertEquals(listOf("a", "waiting", "a", "waiting"), titles())
            // One more asked for, at the top as in Liked Songs, and waiting for the Wi-Fi: the shelf is as it was, and so
            // is the row. It is the song that was tapped, and not the other time it comes.
            asked = listOf(track("spotify:track:new")) + asked
            assertEquals(listOf("a", "waiting", "a", "waiting"), titles())
            assertEquals(2, tapped().startIndex)
            assertEquals("spotify:track:a", tapped().run { mediaItems[startIndex].mediaId })
            // Taken out of the collection it is not there to be played.
            asked = asked.filter { it.uri != "spotify:track:a" }
            val gone = h.set(listOf(second)); runCurrent()
            assertTrue(failure(gone) is IllegalArgumentException)
        }
    }

    @Test fun scopedLocalRecentResolvesBeforeBackendChoiceAndKeepsSelectedTrackIndexAndPosition() = runTest {
        val fixture = AccountLocalDataFixture().also { it.connect() }
        val backends = mutableListOf<String?>()
        Harness(this, fixture, { backends += it }, { listOf(track("spotify:track:a"),
            track("local:track:1"), track("spotify:track:b"), track("local:track:2")) }).use { h ->
            val request = h.set(listOf(h.scoped("local:track:2")), position = 5_123)
            runCurrent()
            val result = request.get()
            assertEquals(listOf("local:track:2"), backends)
            assertEquals(listOf("local:track:1", "local:track:2"), result.mediaItems.map { it.mediaId })
            assertEquals(1, result.startIndex); assertEquals(5_123L, result.startPositionMs)
            assertEquals("local:track:2", result.mediaItems[result.startIndex].localConfiguration!!.uri.toString())
            assertEquals(listOf(false, true), result.mediaItems.map {
                it.mediaMetadata.extras?.getBoolean(EXTRA_QUEUE_CYCLE_ANCHOR) == true })
        }
    }

    @Test fun scopedSpotifyRecentSelectsSpotifyAndRemapsOnlyItsOriginalOccurrence() = runTest {
        val fixture = AccountLocalDataFixture().also { it.connect() }
        val backends = mutableListOf<String?>()
        Harness(this, fixture, { backends += it }, { listOf(track("local:track:1"),
            track("spotify:track:a"), track("local:track:2"), track("spotify:track:b")) }).use { h ->
            val request = h.set(listOf(h.scoped("spotify:track:b")))
            runCurrent(); val result = request.get()
            assertEquals(listOf("spotify:track:b"), backends)
            assertEquals(listOf("spotify:track:a", "spotify:track:b"), result.mediaItems.map { it.mediaId })
            assertEquals(1, result.startIndex)
        }
    }

    @Test fun rawMixedQueueWithDuplicateUrisKeepsTheChosenOccurrenceAndCycleAnchor() = runTest {
        val fixture = AccountLocalDataFixture().also { it.connect() }
        Harness(this, fixture).use { h ->
            val request = h.set(listOf(item("spotify:track:a"), item("local:track:1", "first"),
                item("spotify:track:a"), item("local:track:1", "second")), 3, 123)
            runCurrent(); val result = request.get()
            assertTrue(org.robolectric.shadows.ShadowLog.getLogsForTag("SquarePlayer").any {
                it.msg == "session selection by ${h.controller.packageName}: 4 items at 3"
            })
            assertEquals(1, result.startIndex)
            assertEquals("second", result.mediaItems[result.startIndex].mediaMetadata.title.toString())
            assertEquals(listOf(false, true), result.mediaItems.map {
                it.mediaMetadata.extras?.getBoolean(EXTRA_QUEUE_CYCLE_ANCHOR) == true })
        }
    }

    /** «Play X» as Media3 hands it over from a car or an assistant: the words, and no id. */
    private fun spoken(words: String) = MediaItem.Builder().setRequestMetadata(
        MediaItem.RequestMetadata.Builder().setSearchQuery(words).build()).build()

    @Test fun aSpokenTitlePlaysWhatItFindsWithTheOthersBehindIt() = runTest {
        val fixture = AccountLocalDataFixture().also { it.connect() }
        val searched = mutableListOf<String>()
        dev.lelonio.square.data.RemoteConnect.clear() // Nobody knows yet where the music is.
        Harness(this, fixture, tracks = { node ->
            searched += node
            if (node.endsWith("Marea")) listOf(track("spotify:track:marea"), track("spotify:track:marea-live")) else emptyList()
        }).use { h ->
            h.player.setMediaItem(item("spotify:track:before"))
            val request = h.set(listOf(spoken(" Marea ")), androidx.media3.common.C.INDEX_UNSET, androidx.media3.common.C.TIME_UNSET)
            assertTrue("the car does not wait, and its next commands neither", request.get().mediaItems.isQueueAsItIs)
            runCurrent()
            assertEquals("nobody has pressed Play", listOf("spotify:track:before"), h.queue())
            assertTrue(SpokenRequest.plays()) // What the service's player does with the car's Play.
            runCurrent()
            assertEquals(listOf("spotify:track:marea", "spotify:track:marea-live"), h.queue())
            assertEquals(0, h.player.currentMediaItemIndex)
            assertEquals(1, h.plays)
            // Nothing by that name: what is playing is left alone.
            h.set(listOf(spoken("zzz")), androidx.media3.common.C.INDEX_UNSET)
            runCurrent()
            assertTrue(SpokenRequest.plays())
            runCurrent()
            assertEquals(listOf("spotify:track:marea", "spotify:track:marea-live"), h.queue())
            assertEquals(1, h.plays)
            assertEquals("the words, without the spaces around", listOf("sq/q/Marea", "sq/q/zzz"), searched)
        }
    }

    @Test fun aSpokenTitleIsNotPlayedOnTheAccountThatCameMeanwhile() = runTest {
        val fixture = AccountLocalDataFixture().also { it.connect() }
        val barrier = CompletableDeferred<Unit>()
        val backends = mutableListOf<String?>()
        Harness(this, fixture, { backends += it }, { barrier.await(); listOf(track("spotify:track:marea")) }).use { h ->
            h.set(listOf(spoken("Marea")), androidx.media3.common.C.INDEX_UNSET)
            runCurrent()
            assertTrue(SpokenRequest.plays())
            fixture.logout(); fixture.connect("account-b")
            barrier.complete(Unit); runCurrent()
            assertEquals(emptyList<String>(), h.queue())
            assertEquals(0, h.plays)
            assertTrue(backends.isEmpty())
        }
    }

    /** The widget's Play starts what there is, and the title comes over it; its other buttons decide. */
    @Test fun aTitleOutlivesTheWidgetsPlayAndNotItsPause() = runTest {
        val fixture = AccountLocalDataFixture().also { it.connect() }
        dev.lelonio.square.data.RemoteConnect.clear()
        Harness(this, fixture, tracks = { listOf(track("spotify:track:marea")) }).use { h ->
            h.player.setMediaItems(listOf(item("spotify:track:a"), item("spotify:track:b")))
            val app = MediaSession.ControllerInfo.createTestOnlyControllerInfo(
                "dev.pampa.fluidify", Process.myPid(), Process.myUid(), 1, 1, true, Bundle.EMPTY, true)
            for ((action, playing, stands) in listOf(Triple("play", false, true), Triple("toggle", false, true),
                Triple("toggle", true, false), Triple("pause", true, false), Triple("next", true, false))) {
                h.player.seekTo(0, 0); h.player.playWhenReady = playing
                val words = SpokenRequest(from = "a car")
                h.widget(action, who = app)
                runCurrent()
                assertEquals("$action, playing: $playing", stands, words.stands)
                assertEquals("$action, playing: $playing", stands || action == "next", h.player.playWhenReady)
                words.end()
            }
        }
    }

    /** The same phone with the app closed and opened again by a car: whose it is is known, and Spotify is not there yet. */
    private suspend fun justStarted(): AccountLocalDataFixture {
        val before = AccountLocalDataFixture().also { it.connect() }
        OfflineMode.setManual(false); OfflineMode.setNoSession(false)
        return AccountLocalDataFixture(before.receipt, before.kept).also {
            it.nativeReady = false
            assertEquals(AccountLocalDataCoordinator.Origin.LOCAL, it.accounts.capture()!!.origin)
        }
    }

    private suspend fun AccountLocalDataFixture.spotifyComes() {
        history = HistoryAccess(HistoryAccount("account-a"), 1); epoch = 1; nativeId = "account-a"; nativeReady = true
        assertTrue(accounts.verifyNativeAccount())
    }

    @Test fun aTitleSaidBeforeSpotifyIsThereWaitsForIt() = runTest {
        val fixture = justStarted()
        Harness(this, fixture, tracks = { listOf(track("spotify:track:marea"), track("spotify:track:marea-live")) }).use { h ->
            h.set(listOf(spoken("Marea")), androidx.media3.common.C.INDEX_UNSET)
            assertTrue(SpokenRequest.plays())
            advanceTimeBy(500); runCurrent()
            assertEquals(emptyList<String>(), h.queue())
            fixture.spotifyComes()
            advanceTimeBy(300); runCurrent()
            assertEquals("the first title of the drive was lost", listOf("spotify:track:marea", "spotify:track:marea-live"), h.queue())
        }
    }

    /** The list of playlists asked for by a car that has just been started: nothing yet is not the same as nothing. */
    @Test fun aCarThatComesBeforeSpotifyIsNotToldThereAreNoPlaylists() = runTest {
        val fixture = justStarted()
        Harness(this, fixture).use { h ->
            fun playlists() = h.tree.onGetChildren(h.session, h.controller,
                "sq/account/${fixture.accounts.capture()!!.requestSession}/sq/playlists", 0, 20, null)
            try {
                val asked = playlists()
                advanceTimeBy(500); runCurrent()
                assertFalse("an empty shelf, that a car keeps", asked.isDone)
                // The connection has just failed: there is nothing to wait for, and it is said at once.
                OfflineMode.setNoSession(true)
                advanceTimeBy(300); runCurrent()
                assertEquals(0, asked.get().value!!.size)
                val again = playlists()
                runCurrent()
                assertTrue(again.isDone)
                // And somebody else's account is not waited for on behalf of this one.
                OfflineMode.setNoSession(false)
                val stale = playlists()
                runCurrent()
                fixture.logout(); fixture.connect("account-b")
                advanceTimeBy(300); runCurrent()
                assertTrue(failure(stale) is kotlinx.coroutines.CancellationException)
            } finally { OfflineMode.setNoSession(false) }
        }
    }

    /** What the car is told again for, minutes later: its own account confirmed, and no other. */
    @Test fun theShelfIsToldAgainOnlyForItsOwnAccount() = runTest {
        for (mine in listOf(true, false)) {
            val fixture = justStarted()
            val asked = fixture.accounts.capture()!!
            val told = async { fixture.accounts.onceOnline(asked) }
            advanceTimeBy(60_000); runCurrent()
            assertFalse(told.isCompleted)
            if (mine) fixture.spotifyComes() else { fixture.logout(); fixture.connect("account-b") }
            runCurrent()
            assertEquals(mine, told.await())
        }
    }

    @Test fun selectedTrackRemovedFromRecentShelfStillDoesNotSubstituteTheFirstRemainingSong() = runTest {
        val fixture = AccountLocalDataFixture().also { it.connect() }
        val backends = mutableListOf<String?>()
        Harness(this, fixture, { backends += it }, { listOf(track("spotify:track:unrelated")) }).use { h ->
            val request = h.set(listOf(h.scoped("local:track:42")))
            runCurrent(); val result = request.get()
            assertEquals(listOf("local:track:42"), backends)
            assertEquals(listOf("local:track:42"), result.mediaItems.map { it.mediaId })
            assertEquals(0, result.startIndex)
        }
    }

    @Test fun localAdditionToSpotifyFailsTheWholeBlockWithoutSwitchingOrPlayingAnything() = runTest {
        val fixture = AccountLocalDataFixture().also { it.connect() }
        var swaps = 0
        Harness(this, fixture, { swaps++ }).use { h ->
            h.player.setMediaItems(listOf(item("spotify:track:current"), item("spotify:track:context")))
            h.player.seekTo(0, 7_000)
            val rejected = h.add(listOf(item("local:track:42")))
            runCurrent()
            assertTrue(failure(rejected) is I06QueueSourceMismatch)
            assertEquals(0, swaps); assertEquals(2, h.player.mediaItemCount)
            assertEquals("spotify:track:current", h.player.currentMediaItem!!.mediaId)
            assertEquals(7_000L, h.player.currentPosition); assertFalse(h.player.playWhenReady)
            assertEquals(0, h.preparations); assertEquals(0, h.plays)
            assertEquals(h.context.getString(dev.lelonio.square.R.string.rete_coda_spotify_davanti),
                org.robolectric.shadows.ShadowToast.getTextOfLatestToast())
        }
    }

    @Test fun mixedEnqueueCannotPartiallyInsertOnlyTheSpotifyPart() = runTest {
        val fixture = AccountLocalDataFixture().also { it.connect() }
        Harness(this, fixture).use { h ->
            h.player.setMediaItem(item("spotify:track:current"))
            val rejected = h.add(listOf(item("spotify:track:first"), item("local:track:42")))
            runCurrent()
            assertTrue(failure(rejected) is I06QueueSourceMismatch)
            assertEquals(1, h.player.mediaItemCount)
        }
    }

    @Test fun emptyQueueChoosesLocalBackendAndSuppliesAnActualPlaybackUri() = runTest {
        val fixture = AccountLocalDataFixture().also { it.connect() }
        val backends = mutableListOf<String?>()
        Harness(this, fixture, { backends += it }).use { h ->
            val request = h.add(listOf(h.scoped("local:track:42")))
            runCurrent()
            assertTrue(request.get().isEmpty()) // Delivered directly once, after successful admission.
            assertEquals(listOf("local:track:42"), backends)
            assertEquals(1, h.player.mediaItemCount)
            val added = h.player.currentMediaItem!!
            assertEquals("local:track:42", added.mediaId)
            assertEquals("local:track:42", added.localConfiguration!!.uri.toString())
            assertTrue(added.mediaMetadata.extras!!.getBoolean(EXTRA_QUEUE_CYCLE_ANCHOR))
            assertEquals(1, h.preparations); assertEquals(1, h.plays)
        }
    }

    @Test fun completeCollectionSurvivesCallbackThenCoreInsertsAllAfterEarlierManualItems() = runTest {
        val fixture = AccountLocalDataFixture().also { it.connect() }
        Harness(this, fixture).use { h ->
            val initial = listOf(item("spotify:track:current"), item("spotify:track:context"))
            h.player.setMediaItems(initial)
            val queue = PlayQueue().apply { replaceFromMediaItems(initial, 0) }
            queue.addFromMediaItems(2, listOf(track("spotify:track:manual").toQueueItem(playNext = true)))
            val block = listOf("one", "two", "three").map { track("spotify:track:$it").toQueueItem(playNext = true)
                .i06ForRequest(fixture.accounts.capture()!!.requestSession) }
            val request = h.add(block)
            runCurrent(); val accepted = request.get()
            assertEquals(3, accepted.size)
            assertTrue(accepted.all { it.mediaMetadata.extras!!.getBoolean(EXTRA_PLAY_NEXT) })
            queue.addFromMediaItems(queue.items.size, accepted)
            assertEquals(listOf("current", "manual", "one", "two", "three", "context"),
                queue.items.map { it.uri.substringAfterLast(':') })
            assertEquals(0, queue.currentIndex)
            assertFalse(h.player.playWhenReady)
        }
    }

    @Test fun slowBrowseExpansionCannotOverwriteALaterSelection() = runTest {
        val fixture = AccountLocalDataFixture().also { it.connect() }
        val barrier = CompletableDeferred<Unit>()
        val backends = mutableListOf<String?>()
        Harness(this, fixture, { backends += it }, { barrier.await(); listOf(track("local:track:42")) }).use { h ->
            val old = h.set(listOf(h.scoped("local:track:42")))
            runCurrent()
            val latest = h.set(listOf(item("spotify:track:latest")))
            runCurrent(); assertEquals("spotify:track:latest", latest.get().mediaItems.single().mediaId)
            barrier.complete(Unit); runCurrent()
            assertTrue(failure(old) is kotlinx.coroutines.CancellationException)
            assertEquals(listOf("spotify:track:latest"), backends)
        }
    }

    @Test fun staleBrowseHandleAndOldActivityRequestCannotBorrowNewAccount() = runTest {
        val fixture = AccountLocalDataFixture().also { it.connect() }
        var swaps = 0
        Harness(this, fixture, { swaps++ }).use { h ->
            val handle = h.scoped("local:track:42")
            val item = item("spotify:track:old").i06ForRequest(fixture.accounts.capture()!!.requestSession)
            fixture.logout(); fixture.connect("account-b")
            val browse = h.set(listOf(handle))
            runCurrent(); assertTrue(failure(browse) is kotlinx.coroutines.CancellationException)
            val activity = h.add(listOf(item))
            runCurrent(); assertTrue(failure(activity) is kotlinx.coroutines.CancellationException)
            assertEquals(0, swaps); assertEquals(0, h.player.mediaItemCount)
        }
    }


    @Test fun enqueueDuringVideoGoesOnceToTheDisplayedParkedQueueWithoutReplacingTheVideo() = runTest {
        val fixture = AccountLocalDataFixture().also { it.connect() }
        Harness(this, fixture).use { h ->
            val parked = ExoPlayer.Builder(h.context).build()
            try {
                parked.setMediaItem(item("spotify:track:current"))
                h.player.setMediaItem(item("spotify:track:video"))
                h.player.seekTo(0, 8_000)
                var changed = 0
                VideoPlaybackQueue.show(VideoQueueOwner(parked, PlaybackService.mediaAccountEpoch,
                    { _, _ -> error("enqueue must not select another track") }, { changed++ }))
                val request = h.add(listOf(track("spotify:track:one").toQueueItem(playNext = true),
                    track("spotify:track:two").toQueueItem(playNext = true)))
                runCurrent()
                assertTrue(request.get().isEmpty())
                assertEquals(listOf("spotify:track:current", "spotify:track:one", "spotify:track:two"),
                    (0 until parked.mediaItemCount).map { parked.getMediaItemAt(it).mediaId })
                assertEquals(1, changed); assertEquals(1, h.player.mediaItemCount)
                assertEquals("spotify:track:video", h.player.currentMediaItem!!.mediaId)
                assertEquals(8_000L, h.player.currentPosition)
                assertFalse(parked.playWhenReady)
            } finally { parked.release() }
        }
    }

    @Test fun invalidOriginalIndexFailsBeforeAnyBackendMutation() = runTest {
        val fixture = AccountLocalDataFixture().also { it.connect() }
        var swaps = 0
        Harness(this, fixture, { swaps++ }).use { h ->
            val request = h.set(listOf(item("local:track:1"), item("spotify:track:a")), 9)
            runCurrent()
            assertTrue(failure(request) is IllegalArgumentException)
            assertEquals(0, swaps)
        }
    }

    @Test fun emptySourceSwitchDoesNotResurrectTheOldParkedQueueBeforeTheRequestedAddition() = runTest {
        val fixture = AccountLocalDataFixture().also { it.connect() }
        lateinit var h: Harness
        h = Harness(this, fixture, { h.player.setMediaItem(item("spotify:track:old-parked")) })
        h.use {
            val request = h.add(listOf(item("local:track:42")))
            runCurrent()
            assertTrue(request.get().isEmpty())
            assertEquals(1, h.player.mediaItemCount)
            assertEquals("local:track:42", h.player.currentMediaItem!!.mediaId)
            assertEquals(1, h.preparations); assertEquals(1, h.plays)
        }
    }

    @Test fun emptyEnqueueDoesNotChooseAPlayerOrStartPlayback() = runTest {
        val fixture = AccountLocalDataFixture().also { it.connect() }
        var swaps = 0
        Harness(this, fixture, { swaps++ }).use { h ->
            val request = h.add(emptyList())
            runCurrent()
            assertTrue(request.get().isEmpty()); assertEquals(0, swaps)
            assertEquals(0, h.player.mediaItemCount); assertFalse(h.player.playWhenReady)
        }
    }

    @Test fun aBackendSwapAlreadyWaitingCannotFinishAfterTheLatestBrowseSelection() = runTest {
        val fixture = AccountLocalDataFixture().also { it.connect() }
        val barrier = CompletableDeferred<Unit>()
        val swaps = mutableListOf<String?>()
        Harness(this, fixture, { uri ->
            if (uri == "local:track:42") barrier.await()
            swaps += uri
        }).use { h ->
            val old = h.set(listOf(item("local:track:42")))
            runCurrent()
            val latest = h.set(listOf(item("spotify:track:latest")))
            runCurrent(); assertFalse(latest.isDone)
            barrier.complete(Unit); runCurrent()
            assertTrue(failure(old) is kotlinx.coroutines.CancellationException)
            assertEquals(listOf("local:track:42", "spotify:track:latest"), swaps)
            assertEquals("spotify:track:latest", latest.get().mediaItems.single().mediaId)
        }
    }

    @Test fun widgetCommandIsPrivateToOwnUidEvenWithATrustedClaimedApplicationPackage() = runTest {
        val fixture = AccountLocalDataFixture().also { it.connect() }
        Harness(this, fixture).use { h ->
            h.player.setMediaItems(listOf(item("spotify:track:one"), item("spotify:track:two")))
            val command = SessionCommand(I06_WIDGET_TRANSPORT, Bundle.EMPTY)
            val foreign = MediaSession.ControllerInfo.createTestOnlyControllerInfo(h.context.packageName,
                Process.myPid(), Process.myUid() + 100, 1, 1, true, Bundle.EMPTY, /* packageNameVerified, Media3 1.11 */ true)
            assertTrue(h.tree.onConnect(h.session, h.controller).availableSessionCommands.contains(command))
            assertFalse(h.tree.onConnect(h.session, foreign).availableSessionCommands.contains(command))
            val reply = h.widget("next", who = foreign)
            runCurrent()
            assertEquals(SessionError.ERROR_PERMISSION_DENIED, reply.get().resultCode)
            assertEquals("spotify:track:one", h.player.currentMediaItem!!.mediaId)
        }
    }

    @Test fun widgetAcknowledgementFollowsActualServicePlayerMutation() = runTest {
        val fixture = AccountLocalDataFixture().also { it.connect() }
        Harness(this, fixture).use { h ->
            h.player.setMediaItems(listOf(item("spotify:track:one"), item("spotify:track:two")))
            val next = h.widget("next")
            runCurrent()
            assertEquals(SessionResult.RESULT_SUCCESS, next.get().resultCode)
            assertEquals("spotify:track:two", h.player.currentMediaItem!!.mediaId)
            h.player.playWhenReady = true
            val pause = h.widget("toggle")
            runCurrent()
            assertEquals(SessionResult.RESULT_SUCCESS, pause.get().resultCode)
            assertFalse(h.player.playWhenReady)
        }
    }

    /** The card is drawn after the fact: «Pause» on music that somebody else had just stopped started it again. */
    @Test fun aButtonPressedLateDoesWhatItSaidAndNotTheOpposite() = runTest {
        val fixture = AccountLocalDataFixture().also { it.connect() }
        Harness(this, fixture).use { h ->
            fun press(action: String) = h.widget(action).also { runCurrent() }.get().resultCode
            h.player.setMediaItem(item("spotify:track:one"))
            repeat(2) {
                assertEquals(SessionResult.RESULT_SUCCESS, press("pause"))
                assertFalse("the music started again", h.player.playWhenReady)
            }
            assertEquals(0, h.plays)
            repeat(2) {
                assertEquals(SessionResult.RESULT_SUCCESS, press("play"))
                assertTrue("the music stopped", h.player.playWhenReady)
            }
            assertEquals(1, h.plays)
            // Nor does it go and get the queue that was left there, to have something to pause.
            h.player.playWhenReady = false
            h.player.clearMediaItems()
            assertEquals(SessionResult.RESULT_SUCCESS, press("pause"))
            assertEquals(0, h.player.mediaItemCount)
        }
    }

    @Test fun widgetUnavailableCommandAndStaleAccountReturnRealFailureWithoutMutation() = runTest {
        val fixture = AccountLocalDataFixture().also { it.connect() }
        Harness(this, fixture).use { h ->
            h.player.setMediaItem(item("spotify:track:one"))
            val unavailable = h.widget("next")
            runCurrent()
            assertEquals(SessionError.ERROR_NOT_SUPPORTED, unavailable.get().resultCode)
            val stale = h.widget("toggle", epoch = PlaybackService.mediaAccountEpoch - 1)
            runCurrent()
            assertEquals(SessionError.ERROR_PERMISSION_DENIED, stale.get().resultCode)
            assertEquals("spotify:track:one", h.player.currentMediaItem!!.mediaId)
            assertFalse(h.player.playWhenReady)
        }
    }

    @Test fun sameCredentialLineageSurvivesAccessPromotionButLogoutAndReturnCannotRenewIt() = runTest {
        val fixture = AccountLocalDataFixture().also { it.connect() }
        val original = fixture.accounts.capture()!!
        fixture.history = HistoryAccess(original.account, 99)
        fixture.accounts.historyChanged()
        val local = fixture.accounts.capture()!!
        assertNotSame(original, local)
        assertSame(local, i06CurrentPlaybackAccess(fixture.accounts, original, 7, 7))
        assertTrue(fixture.accounts.verifyNativeAccount())
        assertSame(fixture.accounts.capture(), i06CurrentPlaybackAccess(fixture.accounts, original, 7, 7))
        assertNull(i06CurrentPlaybackAccess(fixture.accounts, original, 7, 8))
        fixture.logout(); fixture.connect()
        assertNull(i06CurrentPlaybackAccess(fixture.accounts, original, 7, 7))
    }
}
