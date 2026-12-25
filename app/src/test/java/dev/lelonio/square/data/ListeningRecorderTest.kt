// SPDX-License-Identifier: GPL-3.0-only
package dev.lelonio.square.data

import android.app.Application
import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.lelonio.square.playback.ListeningRecorder
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.lang.reflect.Proxy

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class ListeningRecorderTest {
    @Test fun serviceCallbacksSeparateSameUriRepeatsAndExcludeRemoteAudio() = exercise("spotify:track:one")

    @Test fun realLocalPlaybackFeedsTheSameAccountArchiveAndRecentProjection() = exercise("local:track:42")

    private fun exercise(uri: String) = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("listening-controls", 0).edit().clear().commit()
        val db = Room.inMemoryDatabaseBuilder(context, ListeningDatabase::class.java).build()
        val history = ListeningRepository(context, db)
        history.connect(HistoryAccount("recorder"))
        var remote = false
        val listeners = mutableListOf<Player.Listener>()
        val item = MediaItem.Builder().setMediaId(uri)
            .setMediaMetadata(MediaMetadata.Builder().setTitle("One").setArtist("One, Two").setExtras(
                android.os.Bundle().apply {
                    putStringArrayList(dev.lelonio.square.ui.EXTRA_ARTIST_NAMES, arrayListOf("One", "Two"))
                    putStringArrayList(dev.lelonio.square.ui.EXTRA_ARTIST_URIS, arrayListOf("uri1", "uri2"))
                }
            ).build()).build()
        val player = Proxy.newProxyInstance(Player::class.java.classLoader, arrayOf(Player::class.java)) { _, method, args ->
            when (method.name) {
                "getCurrentMediaItem" -> item
                "getDuration" -> 2_000L
                "getCurrentPosition" -> 0L
                "isPlaying" -> true
                "getPlaybackState" -> Player.STATE_READY
                "addListener" -> { listeners.add(args!![0] as Player.Listener); null }
                "removeListener" -> { listeners.remove(args!![0] as Player.Listener); null }
                else -> error("Unexpected player call ${method.name}")
            }
        } as Player
        val recorder = ListeningRecorder(history, this, { player }, { testScheduler.currentTime + 1_000 },
            { testScheduler.currentTime }, { remote })
        try {
            runCurrent()
            advanceTimeBy(2_000); runCurrent()
            listeners.toList().forEach { it.onMediaItemTransition(item, Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) }
            advanceTimeBy(2_000); runCurrent()
            remote = true
            listeners.toList().forEach { it.onIsPlayingChanged(true) }
            advanceTimeBy(10_000); runCurrent()
            recorder.stop(); runCurrent(); recorder.awaitCheckpoints()
            // Repository reads serialize with asynchronous checkpoint writes.
            val access = history.session.value.access!!
            val records = history.records(access, 0, 100_000).records
            assertEquals(2, records.size)
            assertTrue(records.all { it.track.uri == uri })
            assertEquals(listOf(uri), history.recentArchiveTracks(access, history.archiveChanges.value).map { it.uri })
            assertNotEquals(records[0].id, records[1].id)
            assertEquals(4_000L, history.aggregate(access, 0, 100_000).measuredLocalMs)
            assertEquals(2L, history.aggregate(access, 0, 100_000).localCountedPlays)
            assertEquals(listOf("One" to 2L, "Two" to 2L), history.aggregate(access, 0, 100_000).artists)
        } finally { recorder.stop(); runCurrent(); recorder.awaitCheckpoints(); db.close() }
    }

    /** A damaged history that cannot even be put aside: the song goes on, and once it is deleted it is written again. */
    @Test fun aDamagedHistoryNeverStopsTheMusic() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("listening-controls", 0).edit().clear().commit()
        val file = context.getDatabasePath(ListeningHistoryKeeper.NAME)
        file.parentFile!!.deleteRecursively()
        file.parentFile!!.mkdirs()
        file.writeBytes(ByteArray(8192) { 0x5A })
        repeat(ListeningHistoryKeeper.MAX_COPIES) { java.io.File("${file.path}.damaged-2026010$it-000000").writeText("old") }
        val keeper = ListeningHistoryKeeper(context)
        val db = keeper.open()
        val history = ListeningRepository(context, db, keeper)
        history.connect(HistoryAccount("recorder"))
        val item = MediaItem.Builder().setMediaId("spotify:track:one")
            .setMediaMetadata(MediaMetadata.Builder().setTitle("One").setArtist("One").build()).build()
        var asked = 0
        val player = Proxy.newProxyInstance(Player::class.java.classLoader, arrayOf(Player::class.java)) { _, method, _ ->
            when (method.name) {
                "getCurrentMediaItem" -> item
                "getCurrentMediaItemIndex" -> 0
                "getDuration" -> 100_000L
                "getCurrentPosition" -> testScheduler.currentTime
                "isPlaying" -> true.also { asked++ }
                "getPlaybackState" -> Player.STATE_READY
                "addListener", "removeListener" -> null
                // A pause or a stop would end here.
                else -> error("Unexpected player call ${method.name}")
            }
        } as Player
        val recorder = ListeningRecorder(history, this, { player }, { testScheduler.currentTime + 1_000 },
            { testScheduler.currentTime }, { false }, { null })
        try {
            runCurrent()
            advanceTimeBy(6_001); runCurrent(); recorder.awaitCheckpoints()
            assertTrue("the damage was met", keeper.stuck)
            val before = asked
            advanceTimeBy(6_001); runCurrent(); recorder.awaitCheckpoints()
            assertTrue("the recorder is still following", asked > before)
            history.deleteAccount(history.session.value.access!!)
            advanceTimeBy(12_001); runCurrent(); recorder.awaitCheckpoints()
            assertEquals(1, history.records(history.session.value.access!!, 0, 100_000).records.size)
        } finally { recorder.stop(); runCurrent(); recorder.awaitCheckpoints(); db.close() }
    }

    /** R-15 (21/12): a song begun on one player and ended on another is one listen, long enough to count. */
    @Test fun aSongThatChangesPlayerHalfwayIsOneListen() = handover(samePlace = true)

    @Test fun theSameSongChosenAgainOnAnotherPlayerIsAnotherListen() = handover(samePlace = false)

    private fun handover(samePlace: Boolean) = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("listening-controls", 0).edit().clear().commit()
        val db = Room.inMemoryDatabaseBuilder(context, ListeningDatabase::class.java).build()
        val history = ListeningRepository(context, db)
        history.connect(HistoryAccount("recorder"))
        val item = MediaItem.Builder().setMediaId("spotify:track:one")
            .setMediaMetadata(MediaMetadata.Builder().setTitle("One").setArtist("One").build()).build()
        var playing = true
        fun player(position: () -> Long) = Proxy.newProxyInstance(Player::class.java.classLoader, arrayOf(Player::class.java)) { _, method, _ ->
            when (method.name) {
                "getCurrentMediaItem" -> item
                "getCurrentMediaItemIndex" -> 0
                "getDuration" -> 100_000L
                "getCurrentPosition" -> position()
                "isPlaying" -> playing
                "getPlaybackState" -> Player.STATE_READY
                "addListener", "removeListener" -> null
                else -> error("Unexpected player call ${method.name}")
            }
        } as Player
        val first = player { testScheduler.currentTime }
        val second = player { if (samePlace) testScheduler.currentTime else 0L }
        var front = first
        val recorder = ListeningRecorder(history, this, { front }, { testScheduler.currentTime + 1_000 },
            { testScheduler.currentTime }, { false }, { null })
        try {
            runCurrent()
            advanceTimeBy(30_001); runCurrent()
            // The new player is there before it is heard.
            front = second
            playing = false
            advanceTimeBy(3_000); runCurrent()
            playing = true
            advanceTimeBy(30_001); runCurrent()
            recorder.stop(); runCurrent(); recorder.awaitCheckpoints()
            val access = history.session.value.access!!
            val listens = history.records(access, 0, 100_000).records
            assertEquals(if (samePlace) 1 else 2, listens.size)
            if (samePlace) assertTrue("$listens", listens.single().listenedMs!! >= 55_000)
        } finally { recorder.stop(); runCurrent(); recorder.awaitCheckpoints(); db.close() }
    }
}
