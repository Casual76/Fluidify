@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.lelonio.square.playback

import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ui.fluid.*
import dev.lelonio.square.R
import dev.lelonio.square.data.*
import dev.lelonio.square.ui.MainViewModel
import dev.lelonio.square.ui.library.PlaylistPlaybackActions
import dev.lelonio.square.ui.library.PlaylistScreen
import dev.lelonio.square.ui.player.QueueList
import dev.lelonio.square.ui.theme.SquareTheme
import org.junit.After
import org.junit.Assert.*
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Real Compose screens, store and Spotify producer; only JNI/output and service swap are hosted locally. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = PlaybackCoherenceTest.Host::class, qualifiers = "w400dp-h900dp-mdpi")
class PlaybackCoherenceTest {
    class Host : Application(), CoreHost { override val qualityIsAutomatic = false }
    @get:Rule val compose = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val players = mutableListOf<Player>()
    private val tracks = (0 until 500).map {
        CatalogTrack("spotify:track:$it", "Song $it", "Artist", durationMs = 180_000)
    }
    private data class Producer(val player: LibrespotPlayer, val queue: PlayQueue, val loads: MutableList<Pair<Int, Int>>,
        /** What the engine was told, in order: the tap itself, and not the confirmation the test gives after it. */
        val transport: MutableList<String>)

    private fun producer(items: List<CatalogTrack> = tracks.take(5), index: Int = 1): Producer {
        val q = PlayQueue()
        val loads = mutableListOf<Pair<Int, Int>>()
        val transport = mutableListOf<String>()
        val p = LibrespotPlayer(context, Looper.getMainLooper(), q,
            fadeOutThen = { it() }, fadeIn = {},
            loadQueueCommand = { _, i, _, pos, _, _, _ -> loads += i to pos },
            playCommand = { transport += "play" }, pauseCommand = { transport += "pause" },
            refreshRemoteState = {}, airPodsPauseCommand = {}, airPodsPlayCommand = {})
        p.shutdownEngineOnRelease = false
        players += p
        restore(p, SavedPlayback(items, index = index, positionMs = 12_345))
        return Producer(p, q, loads, transport)
    }

    private fun restore(p: LibrespotPlayer, state: SavedPlayback) {
        p.restore(state.tracks.map { PlayQueue.Track(it.uri, it.name, it.artist,
            durationMs = it.durationMs, artworkUri = null) }, state.shuffleOrder, state.index,
            state.positionMs, state.repeatMode, state.contextUri, state.contextOrdered, state.contextLabel)
        shadowOf(Looper.getMainLooper()).idle()
    }

    @After fun release() {
        VideoPlaybackQueue.clear()
        players.asReversed().forEach { it.release() }
        shadowOf(Looper.getMainLooper()).idle()
        PlaybackStore(context).clear()
    }

    private fun playlist(p: Producer, current: Boolean) {
        val actions = PlaylistPlaybackActions(current,
            start = { items, index, asContext ->
                restore(p.player, SavedPlayback(items, index = index, positionMs = 0,
                    contextUri = "spotify:playlist:A", contextOrdered = asContext))
            },
            togglePlayback = { if (p.player.playWhenReady) p.player.pause() else p.player.play() })
        compose.setContent {
            SquareTheme(darkTheme = false, amoled = false, systemBars = false) {
                CompositionLocalProvider(LocalGlassBackdrop provides rememberGlassBackdrop(),
                    LocalFluidGlassModalHostState provides rememberFluidGlassModalHostState(),
                    LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
                    PlaylistScreen(state = MainViewModel.PlaylistState(uri = "spotify:playlist:A", name = "A",
                        tracks = tracks.take(5), artworkUrl = "android.resource://android/${android.R.drawable.ic_media_play}"),
                        contentPadding = PaddingValues(0.dp), nowPlayingUri = tracks[1].uri,
                        onBack = {}, onPlay = actions::select, onPlayPrimary = actions::primary,
                        onEnqueue = {}, shuffleOn = false, onToggleShuffle = {}, playingThis = current,
                        onAddToPlaylist = {})
                }
            }
        }
    }

    @Test fun firstPlaylistRowChoosesThatRowEvenInThePlayingContext() {
        val p = producer()
        playlist(p, current = true)
        compose.onNodeWithText("Song 0").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals("row zero must select its track", tracks[0].uri, p.player.currentMediaItem?.mediaId)
            assertEquals(0, p.queue.currentIndex)
            assertEquals(0L, p.player.currentPosition)
        }
    }

    @Test fun primaryControlPausesAndResumesWithoutReplacingTheQueue() {
        val p = producer()
        p.player.play()
        p.player.onEvent("playing", tracks[1].uri, 12_345)
        shadowOf(Looper.getMainLooper()).idle()
        playlist(p, current = true)
        p.transport.clear()
        compose.onAllNodesWithText(context.getString(R.string.pause)).onFirst().performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.runOnIdle {
            assertEquals("the tap reached the engine", listOf("pause"), p.transport)
            p.player.onEvent("paused", tracks[1].uri, 12_345)
            shadowOf(Looper.getMainLooper()).idle()
            assertFalse(p.player.playWhenReady)
            assertEquals(1, p.queue.currentIndex)
            assertEquals(12_345L, p.player.currentPosition)
        }
        p.transport.clear()
        // JNI is replaced, so confirmations above and below enter the real native-event parser.
        compose.onAllNodesWithText(context.getString(R.string.pause)).onFirst().performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.runOnIdle {
            assertEquals(listOf("play"), p.transport)
            p.player.onEvent("playing", tracks[1].uri, 12_345)
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(p.player.playWhenReady); assertEquals(1, p.queue.currentIndex)
        }
    }

    @Test fun primaryControlStartsTheFirstRowForAnotherContext() {
        val p = producer()
        playlist(p, current = false)
        compose.onAllNodesWithText(context.getString(R.string.play)).onFirst().performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.runOnIdle { assertEquals(0, p.queue.currentIndex); assertEquals(0L, p.player.currentPosition) }
    }

    private fun roundTrip(index: Int, shuffle: List<Int>? = null) {
        val expected = SavedPlayback(tracks, shuffle, index, 47_321, Player.REPEAT_MODE_ALL,
            "spotify:playlist:long", true, "Long playlist", "owned-occurrence", "history-fence")
        val store = PlaybackStore(context)
        store.save(expected)
        val loaded = PlaybackStore(context).load()!!
        val restored = producer(items = tracks.take(1), index = 0)
        restore(restored.player, loaded)
        val order = shuffle?.map(tracks::get) ?: tracks
        assertEquals("restored current track", order[index].uri, restored.player.currentMediaItem?.mediaId)
        assertEquals(47_321L, restored.player.currentPosition)
        assertEquals("restored continuation", order.drop(index).map { it.uri }, restored.queue.items.drop(index).map { it.uri })
        assertEquals(expected, loaded)
        assertEquals(shuffle, restored.queue.shuffleOrder)
        assertEquals(index to 47_321, restored.loads.last())
        assertFalse(restored.player.playWhenReady)
    }

    @Test fun longUnshuffledQueueRestoresTrackPastTwoHundredAndItsContinuation() = roundTrip(349)
    @Test fun longUnshuffledQueueKeepsTheContinuationEvenNearTheBeginning() = roundTrip(3)
    @Test fun shuffledQueueKeepsItsExactPermutationAndOccurrence() = roundTrip(349, tracks.indices.reversed().toList())

    private fun video(p: Producer): ExoPlayer {
        val video = ExoPlayer.Builder(context).build().also { players += it }
        video.setMediaItem(MediaItem.Builder().setMediaId(tracks[1].uri).setUri("file:///not-opened-video.mp4").build())
        VideoPlaybackQueue.show(VideoQueueOwner(p.player, PlaybackService.mediaAccountEpoch,
            handOver = { snapshot, selected ->
                // Host the service's swap locally; selection must still reach the actual Spotify producer.
                if (snapshot.isCurrent()) {
                    VideoPlaybackQueue.clear()
                    selected(p.player)
                }
            }, changed = {}))
        return video
    }

    @Test fun videoQueueSelectionReachesTheSpotifyProducerFromTheRealQueueRow() {
        val p = producer()
        val video = video(p)
        compose.setContent {
            SquareTheme(darkTheme = false, amoled = false, systemBars = false) {
                CompositionLocalProvider(LocalGlassBackdrop provides rememberGlassBackdrop(),
                    LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
                    val displayed = rememberDisplayedPlaybackQueue(video)
                    QueueList(displayed.entries, displayed::select, displayed::remove, displayed::move)
                }
            }
        }
        compose.onNodeWithText("Song 3").performClick()
        compose.runOnIdle {
            assertEquals(3, p.queue.currentIndex)
            assertEquals(tracks[3].uri, p.player.currentMediaItem?.mediaId)
            assertEquals(1, video.mediaItemCount)
        }
    }

    /**
     * F-9: holding a song of the queue opens the menu it has everywhere else, on the album and the artist the queue
     * knows. «Play» goes to that row: from a list it starts a list of its own, and here it would have thrown away
     * the queue it was pressed in.
     */
    @Test fun aSongOfTheQueueHasTheMenuOfEveryListAndPlayGoesToItsRow() {
        val p = producer()
        p.player.restore(tracks.take(5).map { PlayQueue.Track(it.uri, it.name, it.artist, artistUri = "spotify:artist:a",
            albumUri = "spotify:album:r", durationMs = it.durationMs, artworkUri = null) }, null, 1, 12_345, 0, null, false, "")
        shadowOf(Looper.getMainLooper()).idle()
        val opened = mutableListOf<String>()
        var gone = 0
        var asked = 0
        p.transport.clear()
        fun menu(asked: dev.lelonio.square.ui.TrackMenuRequest) = dev.lelonio.square.ui.components.trackContextActions(
            track = asked.track, word = { id, name -> if (name == null) context.getString(id) else context.getString(id, name) },
            kept = false, onPlay = asked.playHere ?: { fail("a list of one song in place of the queue") },
            onQueue = {}, onAddToPlaylist = {}, onOpen = { opened += it.uri }, onFindAlbum = { opened += "looked up" },
            onDownload = {}, onShare = {}, onCopyLink = {})
        compose.setContent {
            SquareTheme(darkTheme = false, amoled = false, systemBars = false) {
                val backdrop = rememberGlassBackdrop()
                val modal = rememberFluidGlassModalHostState()
                val displayed = rememberDisplayedPlaybackQueue(p.player)
                CompositionLocalProvider(LocalGlassBackdrop provides backdrop, LocalFluidGlassModalHostState provides modal,
                    LocalFluidMotionPolicy provides FluidMotionPolicy(0f),
                    dev.lelonio.square.ui.player.LocalQueueActions provides { entry ->
                        asked++
                        menu(dev.lelonio.square.ui.queueMenuRequest(displayed, entry) { gone++ })
                    }) {
                    androidx.compose.foundation.layout.Box {
                        QueueList(displayed.entries, displayed::select, { displayed.remove(it) }, displayed::move)
                        FluidGlassModalHost(modal, backdrop)
                    }
                }
            }
        }
        compose.runOnIdle { assertEquals("a menu nobody has opened (D-12)", 0, asked) }
        compose.onNodeWithText("Song 3").performTouchInput { longClick() }
        compose.onNodeWithText(context.getString(R.string.go_to_album)).performClick()
        compose.runOnIdle { assertEquals(listOf("spotify:album:r"), opened) }
        compose.onNodeWithText("Song 3").performTouchInput { longClick() }
        compose.onNodeWithText(context.getString(R.string.play)).performClick()
        compose.runOnIdle {
            assertEquals(3, p.queue.currentIndex)
            assertEquals("the queue is the one it was", tracks.take(5).map { it.uri }, p.queue.items.map { it.uri })
            // It was paused: the same word starts the music in every other list (D-2).
            assertTrue("«Play» left it silent", p.player.playWhenReady)
            assertEquals(3, p.loads.last().first)
            assertEquals(0, gone)
        }
    }

    /** C-5: the menu open, and the queue under it goes on, is put in another order, or loses the song. */
    @Test fun playFindsTheSongInTheQueueAsItIsNow() {
        val twice = listOf(tracks[0], tracks[1], tracks[2], tracks[3], tracks[2], tracks[5])
        fun queue(): Pair<Producer, DisplayedPlaybackQueue> {
            val p = producer(twice, index = 0)
            return p to DisplayedPlaybackQueue(p.player, videoOwner = null)
        }
        fun settle() = shadowOf(Looper.getMainLooper()).idle()

        // Of two copies the one that was held, and it plays.
        queue().let { (p, menu) ->
            assertTrue(menu.play(menu.entries[4])); settle()
            assertEquals(4, p.queue.currentIndex)
            assertTrue(p.player.playWhenReady)
        }
        // The song in front has ended meanwhile: the rows are where they were.
        queue().let { (p, menu) ->
            p.player.seekTo(1, 0L); settle()
            assertFalse(menu.isCurrent())
            assertTrue(menu.play(menu.entries[4])); settle()
            assertEquals(4, p.queue.currentIndex)
            assertTrue(p.player.playWhenReady)
        }
        // Moved: the song, and not whatever has its place now.
        queue().let { (p, menu) ->
            p.player.moveMediaItem(3, 1); settle()
            assertTrue(menu.play(menu.entries[3])); settle()
            assertEquals(tracks[3].uri, p.player.currentMediaItem?.mediaId)
        }
        // Moved, and there are two of it: not a guess.
        queue().let { (p, menu) ->
            p.player.moveMediaItem(1, 5); settle()
            assertFalse(menu.play(menu.entries[2])); settle()
            assertEquals(tracks[0].uri, p.player.currentMediaItem?.mediaId)
        }
        // Gone from it: it is said, and nothing is played in its place.
        queue().let { (p, menu) ->
            var gone = 0
            val asked = dev.lelonio.square.ui.queueMenuRequest(menu, menu.entries[5]) { gone++ }
            p.player.removeMediaItem(5); settle()
            asked.playHere!!(); settle()
            assertEquals("silence, and not a word", 1, gone)
            assertEquals(0, p.queue.currentIndex)
            assertFalse(p.player.playWhenReady)
        }
        // Another account's queue is not touched.
        val p = producer(twice, index = 0)
        var epoch = 7L
        val menu = DisplayedPlaybackQueue(p.player, videoOwner = null, epoch = 7L, currentEpoch = { epoch })
        epoch = 8L
        assertFalse(menu.play(menu.entries[3]))
        assertEquals(0, p.queue.currentIndex)
    }

    /** With no connection «Play» on a song that is not here says why; the one in front is being heard, and is not «not here». */
    @Test fun theSongInFrontIsNeverCalledNotDownloaded() {
        val p = producer()
        val displayed = DisplayedPlaybackQueue(p.player, videoOwner = null)
        assertEquals(listOf(true, false, false, false),
            displayed.entries.map { dev.lelonio.square.ui.queueMenuRequest(displayed, it) {}.let { asked ->
                asked.playable(offline = true, downloaded = false) } })
    }

    @Test fun videoQueueRemovalChangesSpotifyAndRefreshesTheDisplayedRows() {
        val p = producer()
        val video = video(p)
        lateinit var displayed: DisplayedPlaybackQueue
        compose.setContent { displayed = rememberDisplayedPlaybackQueue(video) }
        compose.runOnIdle { displayed.remove(3) }
        compose.runOnIdle {
            assertEquals(listOf(0, 1, 2, 4).map { tracks[it].uri }, p.queue.items.map { it.uri })
            assertEquals(listOf(1, 2, 4).map { tracks[it].uri }, displayed.entries.map { it.uri })
            assertEquals(1, video.mediaItemCount)
        }
    }

    @Test fun videoQueueMoveUsesAbsoluteIndicesAndKeepsDuplicateOccurrences() {
        val items = listOf(tracks[0], tracks[1], tracks[2], tracks[2].copy(name = "Second occurrence"), tracks[4])
        val p = producer(items)
        val video = video(p)
        val displayed = DisplayedPlaybackQueue(video)
        displayed.move(3, 2)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(listOf("Song 0", "Song 1", "Second occurrence", "Song 2", "Song 4"), p.queue.items.map { it.title })
        assertEquals(1, p.queue.currentIndex)
        assertEquals(1, video.mediaItemCount)
        displayed.remove(2) // A callback retained from before the move must not remove the new occupant.
        assertEquals(5, p.queue.items.size)
    }

    @Test fun openingAStableQueueReadsEachRowOnce() {
        val player = producer(tracks, 0).player
        shadowOf(Looper.getMainLooper()).idle()
        var windows = 0
        var items = 0
        val timeline = object : androidx.media3.exoplayer.source.ForwardingTimeline(player.currentTimeline) {
            override fun getWindow(index: Int, window: Timeline.Window, defaultPositionProjectionUs: Long): Timeline.Window {
                windows++
                return super.getWindow(index, window, defaultPositionProjectionUs)
            }
        }
        val counted = object : Player by player {
            override fun getCurrentTimeline(): Timeline = timeline
            override fun getMediaItemAt(index: Int): MediaItem {
                items++
                return player.getMediaItemAt(index)
            }
        }
        lateinit var displayed: DisplayedPlaybackQueue
        compose.setContent { displayed = rememberDisplayedPlaybackQueue(counted) }
        compose.runOnIdle {
            assertEquals(tracks.map { it.uri }, displayed.entries.map { it.uri })
            assertEquals(90_000_000L, displayed.timing!!.remaining(0)!!.milliseconds)
            assertEquals("timeline=$windows items=$items", tracks.size, windows + items)
        }
    }

    @Test fun videoQueueRejectsCallbacksFromAnOldAccountOrOwner() {
        val p = producer()
        val video = video(p)
        var epoch = 7L
        val binding = VideoQueueOwner(p.player, epoch, { _, _ -> fail("stale selection") }, {})
        VideoPlaybackQueue.show(binding)
        val displayed = DisplayedPlaybackQueue(video, binding, epoch, { epoch })
        epoch++
        displayed.remove(2); displayed.move(2, 3); displayed.select(3)
        assertEquals(5, p.queue.items.size)
        val current = DisplayedPlaybackQueue(video, binding, 7L, { 7L })
        VideoPlaybackQueue.clear()
        current.remove(2); current.move(2, 3); current.select(3)
        assertEquals(5, p.queue.items.size)
    }

    @Test fun consecutiveDragCrossingsUseTheUpdatedProductionQueueConnection() {
        val p = producer()
        val video = video(p)
        val dragStates = mutableListOf<Boolean>()
        compose.setContent {
            SquareTheme(darkTheme = false, amoled = false, systemBars = false) {
                CompositionLocalProvider(LocalGlassBackdrop provides rememberGlassBackdrop(),
                    LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
                    val displayed = rememberDisplayedPlaybackQueue(video)
                    QueueList(displayed.entries, displayed::select, displayed::remove, displayed::move,
                        onReorderingChange = { dragStates += it })
                }
            }
        }
        // The clickable row merges its children; target the actual grip icon, not that row.
        val grips = compose.onAllNodesWithContentDescription(context.getString(R.string.reorder), useUnmergedTree = true)
        val row = grips[1].fetchSemanticsNode().boundsInRoot.center.y - grips[0].fetchSemanticsNode().boundsInRoot.center.y
        val start = grips[0].fetchSemanticsNode().boundsInRoot.center
        assertTrue("queue row height: $row", row > 0f)
        compose.onRoot().performTouchInput { down(start); moveBy(Offset(0f, row * 1.3f), delayMillis = 32) }
        compose.waitForIdle()
        compose.runOnIdle {
            assertTrue("drag states=$dragStates row=$row start=$start root=${compose.onRoot().fetchSemanticsNode().boundsInRoot}", dragStates.contains(true))
            // The rows move under the finger; the player is asked once, when the row is put down (G2-21).
            assertEquals("nothing asked while it is held", tracks.take(5).map { it.uri }, p.queue.items.map { it.uri })
        }
        compose.onRoot().performTouchInput { moveBy(Offset(0f, row)) }
        compose.waitForIdle()
        compose.onRoot().performTouchInput { up() }
        compose.runOnIdle {
            assertEquals(listOf(0, 1, 3, 4, 2).map { tracks[it].uri }, p.queue.items.map { it.uri })
            assertEquals(1, video.mediaItemCount)
        }
    }

    /** R-7: while Soloist reconnects no song is taken out or moved, and one can still be chosen. */
    @Test fun aQueueThatRefusesEditsIsNotAskedForAny() {
        val p = producer()
        val before = p.queue.items.map { it.uri }
        val displayed = DisplayedPlaybackQueue(p.player, refusesEdits = { true })
        displayed.move(4, 2)
        displayed.remove(3)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(before, p.queue.items.map { it.uri })
        displayed.select(3)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(before[3], p.player.currentMediaItem?.mediaId)
    }

    @Test fun ordinaryQueueRetainsSelectionRemovalAndMoveWithoutVideo() {
        val p = producer()
        DisplayedPlaybackQueue(p.player).move(4, 2)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(listOf(0, 1, 4, 2, 3).map { tracks[it].uri }, p.queue.items.map { it.uri })
        // Neither the song that is playing, nor anything into its place (B-1).
        DisplayedPlaybackQueue(p.player).move(1, 3)
        DisplayedPlaybackQueue(p.player).move(3, 1)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(listOf(0, 1, 4, 2, 3).map { tracks[it].uri }, p.queue.items.map { it.uri })
        DisplayedPlaybackQueue(p.player).remove(3)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(listOf(0, 1, 4, 3).map { tracks[it].uri }, p.queue.items.map { it.uri })
        DisplayedPlaybackQueue(p.player).select(3)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(tracks[3].uri, p.player.currentMediaItem?.mediaId)
        assertEquals(3, p.queue.currentIndex)
    }

    /** F-15: a song swiped out of the queue goes back where it was, though the queue has moved meanwhile. */
    @Test fun aSongTakenOutGoesBackWhereItWas() {
        val p = producer()
        val removed = checkNotNull(DisplayedPlaybackQueue(p.player).remove(3))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("Song 3", removed.title)
        assertEquals(listOf(0, 1, 2, 4).map { tracks[it].uri }, p.queue.items.map { it.uri })
        DisplayedPlaybackQueue(p.player).move(3, 2)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(QueuePutBack.IN_PLACE, runBlocking { removed.putBack() })
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("before the song it stood before", listOf(0, 1, 3, 4, 2).map { tracks[it].uri }, p.queue.items.map { it.uri })
    }

    /** Soloist reconnecting takes nothing out: it is refused here, and the app says so instead of nothing. */
    @Test fun aQueueThatCannotBeEditedNowAnswersThatNothingWasTakenOut() {
        val p = producer()
        var refuses = true
        fun displayed() = DisplayedPlaybackQueue(p.player, refusesEdits = { refuses })
        assertNull(displayed().remove(3))
        displayed().move(3, 2)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals((0..4).map { tracks[it].uri }, p.queue.items.map { it.uri })
        refuses = false
        assertNotNull(displayed().remove(3))
    }

    /** One queued by hand asks to play next: put back, it must not jump the others. */
    @Test fun aSongQueuedByHandGoesBackToItsOwnPlace() {
        val p = producer(tracks.take(3), index = 0)
        listOf(10, 11, 12).forEach {
            p.player.addMediaItem(tracks[it].toQueueItem(playNext = true))
            shadowOf(Looper.getMainLooper()).idle()
        }
        val queued = p.queue.items.map { it.uri }
        val at = queued.indexOf(tracks[10].uri)
        val removed = checkNotNull(DisplayedPlaybackQueue(p.player).remove(at))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(QueuePutBack.IN_PLACE, runBlocking { removed.putBack() })
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(queued, p.queue.items.map { it.uri })
    }

    @Test fun aSongIsNotPutBackIntoAnotherQueueOrAnotherAccount() {
        val p = producer()
        val removed = checkNotNull(DisplayedPlaybackQueue(p.player).remove(3))
        restore(p.player, SavedPlayback(tracks.drop(100).take(5), index = 1, positionMs = 0))
        assertEquals(QueuePutBack.GONE, runBlocking { removed.putBack() })
        assertEquals(5, p.queue.items.size)

        var epoch = 7L
        val again = checkNotNull(DisplayedPlaybackQueue(p.player, null, epoch, { epoch }, { null }).remove(3))
        epoch = 8L
        assertEquals(QueuePutBack.GONE, runBlocking { again.putBack() })
        assertEquals(4, p.queue.items.size)
    }

    /**
     * A speaker on the second of three songs that says only which one it is on: the card had Next out, and Previous
     * wound that song back instead of asking the speaker, that knows what came before.
     */
    @Test fun theCardAsksTheOtherDeviceForTheSongBeforeAndTheOneAfter() {
        val asked = mutableListOf<String>()
        fun recorded(p: Player) = object : androidx.media3.common.ForwardingPlayer(p) {
            override fun seekToNextMediaItem() { asked += "next" }
            override fun seekToPreviousMediaItem() { asked += "previous" }
            override fun seekTo(positionMs: Long) { asked += "from the start" }
        }
        val p = producer(tracks.take(1), index = 0)
        val card = recorded(p.player)
        // The only song of this phone's own queue: there is no other, and Previous starts it over.
        assertFalse(NextSong.available(card))
        assertFalse(NextSong.go(card))
        assertTrue(PreviousSong.go(card))
        assertEquals(listOf("from the start"), asked)

        asked.clear()
        p.player.showRemote(RemotePlayback("speaker", "Speaker", "spotify:track:second", "Second", "Artist", "Album", "", "",
            40_000, 180_000, playing = true, shuffle = false, repeatContext = false, repeatTrack = false))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1, card.mediaItemCount)
        assertTrue("Next is lit", NextSong.available(card))
        assertTrue(NextSong.go(card))
        assertTrue(PreviousSong.go(card))
        assertEquals(listOf("next", "previous"), asked)
    }

    /**
     * B-6: «previous» on the card, on the first song of the queue, with the player nearly everybody has. The proof
     * there was asked an ExoPlayer, which declares a command this one does not.
     */
    @Test fun theCardsPreviousStartsTheFirstSongOverWithTheBuiltInPlayer() {
        val p = producer(index = 0)
        assertFalse(p.player.hasPreviousMediaItem())
        assertEquals(12_345L, p.player.currentPosition)
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate)
        val tree = MediaBrowseTree(context, scope, object : SessionLikedTracks {
            override suspend fun isLiked(uri: String) = false
            override suspend fun set(uri: String, liked: Boolean) = Unit
        })
        val session = androidx.media3.session.MediaLibraryService.MediaLibrarySession.Builder(context, p.player, tree).build()
        try {
            assertTrue("the button is lit", PreviousSong.available(p.player))
            val card = androidx.media3.session.MediaSession.ControllerInfo.createTestOnlyControllerInfo(
                "dev.pampa.fluidify", android.os.Process.myPid(), android.os.Process.myUid(), 1, 1, true, android.os.Bundle.EMPTY, true)
            val answer = tree.onCustomCommand(session, card,
                androidx.media3.session.SessionCommand(I06_WIDGET_TRANSPORT, android.os.Bundle.EMPTY),
                android.os.Bundle().apply {
                    putLong(I06_WIDGET_ACCOUNT_EPOCH, PlaybackService.mediaAccountEpoch)
                    putString(I06_WIDGET_ACTION, "previous")
                })
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(androidx.media3.session.SessionResult.RESULT_SUCCESS,
                answer.get(3, java.util.concurrent.TimeUnit.SECONDS).resultCode)
            assertEquals(0L, p.player.currentPosition)
        } finally {
            session.release()
            scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
        }
    }

    @Test @Config(shadows = [dev.lelonio.square.wear.WatchSelectionTest.Speaker::class])
    fun aRefusedMediaSessionPauseTellsThePhoneAndKeepsTheSpeakerPlaying() {
        SpotifyNetworkPolicy.setManual(false)
        val player = producer().player
        var notices = 0
        player.onRemotePlaybackRefused = { notices++ }
        dev.lelonio.square.wear.WatchSelectionTest.Speaker.send = { _, _ -> throw java.io.IOException("refused") }
        player.showRemote(RemotePlayback("pc", "PC", "spotify:track:now", "Now", "Artist", "", "", "", 0, 60_000,
            playing = true, shuffle = false, repeatContext = false, repeatTrack = false))
        shadowOf(Looper.getMainLooper()).idle()
        player.pause()
        val until = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(3)
        while (notices == 0 && System.nanoTime() < until) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
        assertEquals(1, notices)
        assertTrue(player.playWhenReady)
    }

    /** B-18: a queue on another device has the length and the rating of the songs that were looked up. */
    @Test fun aQueueElsewhereSaysHowLongASongIsOnceItIsKnown() {
        val p = producer()
        p.player.showRemote(RemotePlayback("pc", "PC", "spotify:track:now", "Now", "Artist", "Album", "", "", 0, 60_000,
            playing = true, shuffle = false, repeatContext = false, repeatTrack = false),
            RemoteQueue(listOf(
                RemoteQueueItem("spotify:track:now", "u0", "Now", "Artist", "Album", ""),
                RemoteQueueItem("spotify:track:next", "u1", "Next", "Artist", "Album", "", durationMs = 185_000, explicit = true),
                RemoteQueueItem("spotify:track:then", "u2", "Then", "Artist", "Album", ""),
            )))
        shadowOf(Looper.getMainLooper()).idle()
        val rows = DisplayedPlaybackQueue(p.player).entries
        assertEquals(listOf(60_000L, 185_000L, 0L), rows.map { it.durationMs })
        assertEquals(listOf(false, true, false), rows.map { it.explicit })
    }
}
