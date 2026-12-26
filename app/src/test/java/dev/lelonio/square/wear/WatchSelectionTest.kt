// SPDX-License-Identifier: GPL-3.0-or-later
@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.lelonio.square.wear

import android.app.Application
import android.content.Context
import android.os.Bundle
import android.os.Looper
import android.os.Process
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.data.AccountLocalDataFixture
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.RemoteConnect
import dev.lelonio.square.data.RemoteQueue
import dev.lelonio.square.data.SpotifyNetworkPolicy
import dev.lelonio.square.playback.CoreHost
import dev.lelonio.square.playback.MediaBrowseTree
import dev.lelonio.square.playback.SessionLikedTracks
import dev.lelonio.square.playback.SpokenRequest
import dev.lelonio.square.playback.toQueueItem
import dev.pampa.fluidify.wear.protocol.AckErrors
import dev.pampa.fluidify.wear.protocol.Command
import dev.pampa.fluidify.wear.protocol.CommandAck
import dev.pampa.fluidify.wear.protocol.CommandEnvelope
import dev.pampa.fluidify.wear.protocol.RepeatMode
import dev.pampa.fluidify.wear.protocol.WearCodec
import dev.pampa.fluidify.wear.protocol.WearPaths
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.util.ReflectionHelpers

/** A playlist chosen on the watch, through the real [PhoneWearBridge] and [MediaBrowseTree], to the player. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = WatchSelectionTest.Host::class)
class WatchSelectionTest {
    class Host : Application(), CoreHost { override val qualityIsAutomatic = false }

    private val context get() = RuntimeEnvironment.getApplication()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val account = AccountLocalDataFixture()
    private lateinit var bridge: PhoneWearBridge
    private lateinit var tree: MediaBrowseTree
    private lateinit var player: ExoPlayer
    private lateinit var session: MediaLibrarySession
    private lateinit var policy: AutoCloseable
    private val chosen = mutableListOf<String?>()

    /** The lists the watch asks for, each read when it is let through. */
    private val lists = mutableMapOf<String, CompletableDeferred<List<CatalogTrack>>>()

    @Before fun setup() {
        SpotifyNetworkPolicy.setManual(false)
        policy = SpotifyNetworkPolicy.bindNative(enter = { AutoCloseable {} }) {}
        runBlocking { account.connect() }
        val app = SquareApplication()
        ReflectionHelpers.callInstanceMethod<Unit>(app, "attachBaseContext",
            ReflectionHelpers.ClassParameter.from(Context::class.java, context))
        ReflectionHelpers.setField(app, "accountLocalData\$delegate", lazyOf(account.accounts))
        player = ExoPlayer.Builder(context).build()
        val transport = object : ForwardingPlayer(player) {
            override fun prepare() = Unit // no synthetic address is opened here
        }
        val liked = object : SessionLikedTracks {
            override suspend fun isLiked(uri: String): Boolean? = null
            override suspend fun set(uri: String, liked: Boolean) = Unit
        }
        tree = MediaBrowseTree(context, scope, liked, account.accounts, { chosen += it }) { _, _ -> emptyList() }
        session = MediaLibrarySession.Builder(context, transport, tree).setId("watch-selection").build()
        bridge = PhoneWearBridge(app)
        bridge.browseTree = tree
        bridge.tracksOf = { uri -> lists.getValue(uri).await() }
        bridge.attach(transport)
        settle()
    }

    @After fun release() {
        bridge.detach()
        scope.cancel()
        session.release()
        player.release()
        policy.close()
    }

    private fun settle() = shadowOf(Looper.getMainLooper()).idle()

    @Implements(dev.lelonio.square.nativecore.NativeBridge::class)
    class Speaker {
        @Implementation fun remoteCommand(deviceId: String, body: String) = send(deviceId, body)
        companion object {
            lateinit var send: (String, String) -> Unit
        }
    }

    private fun playingOn(id: String): RemoteConnect.Projection {
        val target = RemoteConnect.Projection(null, RemoteQueue(), SpotifyNetworkPolicy.capture(),
            elsewhere = true, activeDeviceId = id)
        ReflectionHelpers.getField<MutableStateFlow<RemoteConnect.Projection>>(RemoteConnect, "_projection").value = target
        ReflectionHelpers.getField<MutableStateFlow<Boolean>>(RemoteConnect, "_elsewhere").value = true
        return target
    }

    @Test @Config(shadows = [Speaker::class])
    fun aRefusedSpeakerPauseIsNotAcknowledgedWhenItIsOnlyQueued() {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val sent = java.util.concurrent.CopyOnWriteArrayList<Pair<String, String>>()
        Speaker.send = { id, body ->
            sent.add(id to body)
            entered.countDown()
            check(release.await(5, TimeUnit.SECONDS))
            throw java.io.IOException("speaker refused")
        }
        playingOn("speaker")
        try {
            val asked = I11WearRequestSession(account.accounts, checkNotNull(account.accounts.capture()))
            val result = scope.async { bridge.apply(Command.Pause, asked) }
            settle()
            assertTrue(entered.await(3, TimeUnit.SECONDS))
            assertFalse("a queued pause is not a receipt", result.isCompleted)
            release.countDown()
            assertEquals(AckErrors.INTERNAL, result.answer())
            assertEquals("speaker", sent.single().first)
            assertTrue(sent.single().second.contains("\"pause\""))
        } finally {
            release.countDown()
            RemoteConnect.clear()
        }
    }

    @Test @Config(shadows = [Speaker::class])
    fun twoMoreTapsWhileASpeakerIsSlowSendOnlyTheLastAndDoNotHoldUpTheLibraryOrVolume() {
        val phone = TelefonoVero(context, account).apply { fromTheWatch = emptyMap() }
        val wire = checkNotNull(account.accounts.capture()).requestSession
        val replies = java.util.concurrent.ConcurrentHashMap<Long, CommandAck>()
        phone.arrives = { path, data ->
            if (path == WearPaths.ACK) {
                val ack = WearCodec.decode(CommandAck.serializer(), data)
                replies[ack.id] = ack
            }
        }
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val sent = java.util.concurrent.CopyOnWriteArrayList<String>()
        Speaker.send = { _, body ->
            sent.add(body)
            entered.countDown()
            check(release.await(8, TimeUnit.SECONDS))
        }
        fun press(id: Long, command: Command) = scope.async {
            phone.bridge.onCommand("watch", CommandEnvelope(id, command, wire))
        }
        playingOn("speaker")
        try {
            val first = press(1, Command.Pause)
            settle()
            assertTrue(entered.await(3, TimeUnit.SECONDS))
            assertTrue("the listener is already free", first.isCompleted)
            press(2, Command.Pause).answer()
            press(3, Command.Play).answer()
            press(4, Command.SetPinned("spotify:playlist:x", true)).answer()
            press(5, Command.SetVolume(0.5f, PhoneWearBridge.PHONE_DEVICE_ID)).answer()
            assertTrue(replies.containsKey(4L) && replies.containsKey(5L))
            assertEquals(1, sent.size)
            assertFalse(replies.containsKey(1L))
            release.countDown()
            val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
            while (replies.size < 5 && System.nanoTime() < until) { settle(); Thread.sleep(5) }
            assertEquals(5, replies.size)
            assertEquals(true, replies[1L]?.ok)
            assertEquals(false, replies[2L]?.ok)
            assertEquals(true, replies[3L]?.ok)
            assertEquals(2, sent.size)
            assertTrue(sent[0].contains("\"pause\"") && sent[1].contains("\"resume\""))
        } finally { release.countDown(); RemoteConnect.clear() }
    }

    @Test @Config(shadows = [Speaker::class])
    fun aSlowPauseCannotBeOvertakenBySkipsSelectionOrTransfer() {
        val phone = TelefonoVero(context, account).apply { fromTheWatch = emptyMap() }
        val wire = checkNotNull(account.accounts.capture()).requestSession
        val order = java.util.concurrent.CopyOnWriteArrayList<String>()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        Speaker.send = { _, body ->
            val name = org.json.JSONObject(body).getJSONObject("command").getString("endpoint")
            if (name == "pause") { entered.countDown(); check(release.await(8, TimeUnit.SECONDS)) }
            order.add(name)
        }
        val remote = dev.lelonio.square.data.RemotePlayback("speaker", "Speaker", "spotify:track:now", "Now",
            "Artist", "", "", "", 0, 60_000, true, false, false, false)
        playingOn("speaker")
        ReflectionHelpers.getField<MutableStateFlow<dev.lelonio.square.data.RemotePlayback?>>(RemoteConnect, "_playback").value = remote
        player.setMediaItem(MediaItem.fromUri("file:///synthetic"))
        phone.bridge.attach(session.player)
        phone.bridge.browseTree = tree
        phone.bridge.tracksOf = { order.add("selection"); emptyList() }
        val transfer = scope.async {
            val request = RemoteConnect.requests.first() as RemoteConnect.TransferRequest.HereConfirmed
            order.add("transfer")
            request.done.complete(true)
        }
        fun press(id: Long, command: Command) = scope.async {
            phone.bridge.onCommand("watch", CommandEnvelope(id, command, wire))
        }.answer()
        try {
            press(1, Command.Pause)
            assertTrue(entered.await(3, TimeUnit.SECONDS))
            press(2, Command.Next)
            press(3, Command.Previous)
            press(4, Command.PlayContext("spotify:playlist:test"))
            press(5, Command.Transfer(PhoneWearBridge.PHONE_DEVICE_ID))
            press(6, Command.Play)
            settle()
            assertTrue(order.isEmpty())
            release.countDown()
            val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
            while (order.size < 5 && System.nanoTime() < until) { settle(); Thread.sleep(5) }
            repeat(20) { settle(); Thread.sleep(5) }
            // The account goes on naming the speaker for a moment, and the last Play is not for it.
            assertEquals(listOf("pause", "skip_next", "skip_prev", "selection", "transfer"), order)
            assertFalse(player.playWhenReady)
            RemoteConnect.clear()
            while (!player.playWhenReady && System.nanoTime() < until) { settle(); Thread.sleep(5) }
            assertTrue("it is for the phone", player.playWhenReady)
            assertEquals(5, order.size)
        } finally {
            release.countDown()
            transfer.cancel()
            phone.bridge.detach()
            RemoteConnect.clear()
        }
    }

    @Test @Config(shadows = [Speaker::class])
    fun pauseQueuedBehindThisPhonePausesThePhoneAfterTheTransfer() {
        val phone = TelefonoVero(context, account).apply { fromTheWatch = emptyMap() }
        val wire = checkNotNull(account.accounts.capture()).requestSession
        val reply = CompletableDeferred<CommandAck>()
        phone.arrives = { path, data ->
            if (path == WearPaths.ACK) {
                val ack = WearCodec.decode(CommandAck.serializer(), data)
                if (ack.id == 2L) reply.complete(ack)
            }
        }
        val sent = java.util.concurrent.CopyOnWriteArrayList<String>()
        Speaker.send = { device, _ -> sent.add(device) }
        var pauses = 0
        phone.bridge.attach(object : ForwardingPlayer(player) {
            override fun pause() { pauses++ }
        })
        playingOn("speaker")
        val transfer = scope.async { RemoteConnect.requests.first() as RemoteConnect.TransferRequest.HereConfirmed }
        fun press(id: Long, command: Command) = scope.async {
            phone.bridge.onCommand("watch", CommandEnvelope(id, command, wire))
        }.answer()
        try {
            press(1, Command.Transfer(PhoneWearBridge.PHONE_DEVICE_ID))
            val request = transfer.answer()
            press(2, Command.Pause)
            settle()
            assertFalse(reply.isCompleted)
            assertEquals(0, pauses)
            RemoteConnect.clear() // The speaker is no longer active when the transfer succeeds.
            request.done.complete(true)
            assertTrue(reply.answer().ok)
            assertEquals(1, pauses)
            assertTrue(sent.isEmpty())
        } finally {
            transfer.cancel()
            phone.bridge.detach()
            RemoteConnect.clear()
        }
    }

    /**
     * The move is taken, and for a moment the account goes on naming the speaker of before. What is pressed right after
     * is not for that one: it waits to hear where the music is, and with no word of it says that it was not done.
     */
    @Test @Config(shadows = [Speaker::class])
    fun whatIsPressedRightAfterAMoveIsNotForTheSpeakerThatWasLeft() {
        val ownId = ReflectionHelpers.getField<String>(RemoteConnect, "ownId")
        for (to in listOf("phone", "playlist", "kitchen", "nobody says")) {
            val phone = TelefonoVero(context, account).apply { fromTheWatch = emptyMap() }
            val wire = checkNotNull(account.accounts.capture()).requestSession
            val replies = java.util.concurrent.ConcurrentHashMap<Long, CommandAck>()
            phone.arrives = { path, data ->
                if (path == WearPaths.ACK) WearCodec.decode(CommandAck.serializer(), data).let { replies[it.id] = it }
            }
            val sent = java.util.concurrent.CopyOnWriteArrayList<String>()
            Speaker.send = { device, _ -> sent.add(device) }
            var pauses = 0
            ReflectionHelpers.setField(RemoteConnect, "ownId", "this-phone")
            phone.bridge.attach(object : ForwardingPlayer(session.player) { override fun pause() { pauses++ } })
            phone.bridge.browseTree = tree
            phone.bridge.tracksOf = { songs("one") }
            playingOn("speaker")
            ReflectionHelpers.getField<MutableStateFlow<List<dev.lelonio.square.data.RemoteDevice>>>(RemoteConnect, "_devices").value =
                listOf(dev.lelonio.square.data.RemoteDevice("kitchen", "Kitchen", "Speaker", -1, active = false, isThisPhone = false))
            val mover = scope.async {
                when (val asked = RemoteConnect.requests.first()) {
                    is RemoteConnect.TransferRequest.HereConfirmed -> asked.done.complete(true)
                    is RemoteConnect.TransferRequest.To -> asked.done!!.complete(true)
                    else -> error("not from the watch: $asked")
                }
            }
            fun press(id: Long, command: Command) = scope.async {
                phone.bridge.onCommand("watch", CommandEnvelope(id, command, wire))
            }.answer()
            fun answered(id: Long): CommandAck {
                val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
                while (!replies.containsKey(id)) {
                    check(System.nanoTime() < until) { "$to: the watch is not answered" }
                    settle(); Thread.sleep(5)
                }
                return replies.getValue(id)
            }
            try {
                press(1, when (to) {
                    "playlist" -> Command.PlayContext("spotify:playlist:test")
                    "kitchen" -> Command.Transfer("kitchen")
                    else -> Command.Transfer(PhoneWearBridge.PHONE_DEVICE_ID)
                })
                assertTrue("$to: ${answered(1)}", answered(1).ok)
                press(2, Command.Pause)
                repeat(20) { settle(); Thread.sleep(5) }
                assertFalse("$to: said before anybody knows", replies.containsKey(2L))
                assertEquals(to, emptyList<String>(), sent.toList())
                assertEquals(to, 0, pauses)
                when (to) {
                    "kitchen" -> playingOn("kitchen")
                    "nobody says" -> shadowOf(Looper.getMainLooper()).idleFor(9, TimeUnit.SECONDS)
                    else -> RemoteConnect.clear()
                }
                assertEquals(to, to != "nobody says", answered(2).ok)
                assertEquals(to, if (to == "kitchen") listOf("kitchen") else emptyList(), sent.toList())
                assertEquals(to, if (to == "phone" || to == "playlist") 1 else 0, pauses)
                if (to == "kitchen") {
                    // The player here has heard nothing of the move, as for a moment on a phone.
                    press(3, Command.SeekTo(42_000))
                    assertTrue(answered(3).ok)
                    assertEquals(listOf("kitchen", "kitchen"), sent.toList())
                }
            } finally {
                mover.cancel()
                phone.bridge.detach()
                RemoteConnect.clear()
                ReflectionHelpers.setField(RemoteConnect, "ownId", ownId)
            }
        }
    }

    /**
     * The phone's music on its way to the watch, and a pause before it gets there: the watch lets the move go and sends
     * the pause to the phone. It is done there and then, for the account may never name the watch.
     */
    @Test @Config(shadows = [Speaker::class])
    fun aPauseBehindAMoveThatNeverComesStopsThePhoneAtOnce() {
        val ownId = ReflectionHelpers.getField<String>(RemoteConnect, "ownId")
        val phone = TelefonoVero(context, account).apply { fromTheWatch = emptyMap() }
        val wire = checkNotNull(account.accounts.capture()).requestSession
        val replies = java.util.concurrent.ConcurrentHashMap<Long, CommandAck>()
        phone.arrives = { path, data ->
            if (path == WearPaths.ACK) WearCodec.decode(CommandAck.serializer(), data).let { replies[it.id] = it }
        }
        val sent = java.util.concurrent.CopyOnWriteArrayList<String>()
        Speaker.send = { device, _ -> sent.add(device) }
        RemoteConnect.clear()
        ReflectionHelpers.setField(RemoteConnect, "ownId", "this-phone")
        ReflectionHelpers.getField<MutableStateFlow<List<dev.lelonio.square.data.RemoteDevice>>>(RemoteConnect, "_devices").value =
            listOf(dev.lelonio.square.data.RemoteDevice("wrist", "Watch", "Smartwatch", -1, active = false, isThisPhone = false))
        player.setMediaItem(MediaItem.fromUri("file:///synthetic"))
        player.playWhenReady = true
        phone.bridge.attach(session.player)
        val mover = scope.async { (RemoteConnect.requests.first() as RemoteConnect.TransferRequest.To).done!!.complete(true) }
        fun press(id: Long, command: Command) {
            scope.async { phone.bridge.onCommand("watch", CommandEnvelope(id, command, wire)) }.answer()
            val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
            while (!replies.containsKey(id)) {
                check(System.nanoTime() < until) { "$command is not answered" }
                settle(); Thread.sleep(5)
            }
            assertTrue("$command: ${replies[id]}", replies.getValue(id).ok)
        }
        try {
            press(1, Command.Transfer("wrist"))
            press(2, Command.Pause)
            assertFalse("the phone goes on", player.playWhenReady)
            assertTrue("$sent", sent.isEmpty())
        } finally {
            mover.cancel()
            phone.bridge.detach()
            RemoteConnect.clear()
            ReflectionHelpers.setField(RemoteConnect, "ownId", ownId)
        }
    }

    /**
     * A title asked for by voice is still being looked for. What is pressed on the wrist is a decision from when it is
     * pressed, and not from when the speaker has let it through: in both directions.
     */
    @Test @Config(shadows = [Speaker::class])
    fun theWristCountsFromWhenItIsPressed() {
        val phone = TelefonoVero(context, account).apply { fromTheWatch = emptyMap() }
        val wire = checkNotNull(account.accounts.capture()).requestSession
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val sent = java.util.concurrent.CopyOnWriteArrayList<String>()
        Speaker.send = { _, body ->
            entered.countDown()
            check(release.await(8, TimeUnit.SECONDS))
            sent.add(org.json.JSONObject(body).getJSONObject("command").getString("endpoint"))
        }
        player.setMediaItem(MediaItem.fromUri("file:///synthetic"))
        phone.bridge.attach(session.player)
        playingOn("speaker")
        fun press(id: Long, command: Command) = scope.async {
            phone.bridge.onCommand("watch", CommandEnvelope(id, command, wire))
        }.answer()
        try {
            press(1, Command.Play)
            assertTrue(entered.await(3, TimeUnit.SECONDS))
            for ((id, later) in listOf(Command.SetShuffle(true), Command.SetRepeat(RepeatMode.ALL)).withIndex()) {
                val words = SpokenRequest()
                press(10L + id, later)
                assertTrue("$later is nothing against a title", words.stands)
            }
            val before = SpokenRequest()
            press(2, Command.Pause)
            assertFalse("it waits behind the first, and the title does not", before.stands)
            assertTrue(sent.isEmpty())
            val after = SpokenRequest()
            release.countDown()
            val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
            while ("pause" !in sent && System.nanoTime() < until) { settle(); Thread.sleep(5) }
            repeat(20) { settle(); Thread.sleep(5) }
            assertEquals("pause", sent.last())
            assertTrue("sent after these words, and pressed before them", after.stands)
        } finally {
            release.countDown()
            phone.bridge.detach()
            RemoteConnect.clear()
        }
    }

    /** With the music on the phone, a Play on the wrist starts it, and a title still being looked for comes over it. */
    @Test @Config(shadows = [Speaker::class])
    fun aPlayOnTheWristIsNotAgainstATitle() {
        Speaker.send = { device, _ -> error("nothing is for $device") }
        val phone = TelefonoVero(context, account).apply { fromTheWatch = emptyMap() }
        val wire = checkNotNull(account.accounts.capture()).requestSession
        RemoteConnect.clear()
        player.setMediaItem(MediaItem.fromUri("file:///synthetic"))
        phone.bridge.attach(session.player)
        try {
            val cases = listOf(Triple(Command.Play, false, true), Triple(Command.TogglePlay, false, true),
                Triple(Command.TogglePlay, true, false), Triple(Command.Pause, true, false))
            for ((id, case) in cases.withIndex()) {
                val (command, playing, stands) = case
                player.playWhenReady = playing
                val words = SpokenRequest(from = "a car")
                scope.async { phone.bridge.onCommand("watch", CommandEnvelope(id + 1L, command, wire)) }.answer()
                assertEquals("$command, playing: $playing", stands, words.stands)
                assertEquals("$command, playing: $playing", stands, player.playWhenReady)
                words.end()
            }
        } finally { phone.bridge.detach() }
    }

    @Test @Config(shadows = [Speaker::class])
    fun aChangeOfDeviceAfterTheSendCannotTurnItsReceiptIntoARefusal() {
        playingOn("first")
        Speaker.send = { _, _ -> playingOn("second") }
        try {
            val asked = I11WearRequestSession(account.accounts, checkNotNull(account.accounts.capture()))
            assertNull(scope.async { bridge.apply(Command.Pause, asked) }.answer())
        } finally { RemoteConnect.clear() }
    }

    @Test @Config(shadows = [Speaker::class])
    fun aHandoverDoesNotRedirectTheCommandToAnotherSpeaker() {
        val sent = java.util.concurrent.CopyOnWriteArrayList<String>()
        Speaker.send = { id, _ -> sent.add(id) }
        try {
            val asked = I11WearRequestSession(account.accounts, checkNotNull(account.accounts.capture()))
            val first = playingOn("first")
            playingOn("second")
            assertEquals(AckErrors.INTERNAL, scope.async { bridge.apply(Command.Play, asked, first) }.answer())
            assertTrue(sent.isEmpty())
            var forced: Boolean? = null
            assertNull(scope.async { bridge.apply(Command.Play, asked) { forced = it } }.answer())
            assertEquals(listOf("second"), sent)
            assertNull("an accepted command is not an observed state", forced)
        } finally { RemoteConnect.clear() }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test @Config(shadows = [Speaker::class])
    fun anUnansweredCommandReturnsBeforeTheWatchDeadlineWithoutASecondSend() = runTest {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val sends = java.util.concurrent.atomic.AtomicInteger()
        Speaker.send = { _, _ ->
            sends.incrementAndGet()
            entered.countDown()
            check(release.await(5, TimeUnit.SECONDS))
        }
        playingOn("speaker")
        try {
            val lease = dev.lelonio.square.data.accountConnectLease(account.accounts, checkNotNull(account.accounts.capture()))
            val turns = dev.lelonio.square.playback.SpeakerCommands()
            val first = turns.next(replaceable = true)
            val result = async {
                first.run {
                    dev.lelonio.square.playback.PlaybackTransport.setRemotePlaying(backgroundScope, "speaker", false, lease)
                }
            }
            runCurrent()
            assertTrue(entered.await(3, TimeUnit.SECONDS))
            val following = async { turns.next(replaceable = false).run { true } }
            runCurrent()
            assertFalse(following.isCompleted)
            advanceTimeBy(7_500)
            runCurrent()
            assertTrue(result.isCompleted)
            assertTrue(following.isCompleted && following.await())
            assertFalse(result.await())
            assertEquals(1, sends.get())
        } finally {
            release.countDown()
            RemoteConnect.clear()
        }
    }

    private fun songs(vararg names: String) = names.map { CatalogTrack("spotify:track:$it", it, "Artist") }

    private fun watchAsksFor(playlist: String, shuffle: Boolean = false, song: String? = null) =
        CompletableDeferred<List<CatalogTrack>>().also { lists[playlist] = it }.let {
            val asked = I11WearRequestSession(account.accounts, checkNotNull(account.accounts.capture()), requireNativeScope = false)
            scope.async { runCatching { bridge.apply(Command.PlayContext(playlist, song, shuffle = shuffle), asked) } }
        }

    private fun <T> kotlinx.coroutines.Deferred<T>.answer(): T {
        val limit = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (!isCompleted) {
            check(System.nanoTime() < limit) { "the watch is not answered" }
            settle()
            Thread.sleep(5)
        }
        return runBlocking { await() }
    }

    private fun phoneChooses(vararg names: String) {
        val controller = MediaSession.ControllerInfo.createTestOnlyControllerInfo(
            context.packageName, Process.myPid(), Process.myUid(), 1, 1, true, Bundle.EMPTY, true)
        val result = tree.onSetMediaItems(session, controller, songs(*names).map { it.toQueueItem() }.toMutableList(), 0, 0L)
        settle()
        // What Media3 does with the answer.
        val list = result.get(5, TimeUnit.SECONDS)
        session.player.setMediaItems(list.mediaItems, list.startIndex, 0L)
        session.player.play()
    }

    private fun playing() = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId.substringAfterLast(':') }

    @Test fun aPlaylistChosenOnTheWatchPlays() {
        val asked = watchAsksFor("spotify:playlist:watch", shuffle = true)
        lists.getValue("spotify:playlist:watch").complete(songs("one", "two"))
        assertNull(asked.answer().getOrThrow())
        assertEquals(listOf("one", "two"), playing())
        assertEquals("the player that can play it is asked for first", listOf("spotify:track:one"), chosen)
        assertTrue(player.playWhenReady)
        assertTrue(player.shuffleModeEnabled)
    }

    /** The watch shows the list it had read before: a song taken out since does not start another in its place. */
    @Test fun aSongNoLongerInTheListDoesNotStartAnother() {
        phoneChooses("playing", "after")
        val gone = watchAsksFor("spotify:playlist:watch", song = "spotify:track:gone")
        lists.getValue("spotify:playlist:watch").complete(songs("one", "two"))
        assertEquals(AckErrors.NOT_FOUND, gone.answer().getOrThrow())
        assertEquals(listOf("playing", "after"), playing())

        val there = watchAsksFor("spotify:playlist:watch", song = "spotify:track:two")
        lists.getValue("spotify:playlist:watch").complete(songs("one", "two"))
        assertNull(there.answer().getOrThrow())
        assertEquals("spotify:track:two", player.currentMediaItem?.mediaId)
    }

    /** A-11: the watch's list is still being read when another is chosen on the phone: the phone's is newer. */
    @Test fun aListChosenOnThePhoneMeanwhileWins() {
        val asked = watchAsksFor("spotify:playlist:watch")
        settle()
        phoneChooses("newer")
        lists.getValue("spotify:playlist:watch").complete(songs("one", "two"))
        assertTrue("the watch is told it plays", asked.answer().let { it.isFailure || it.getOrNull() == AckErrors.CONTEXT })
        assertEquals(listOf("newer"), playing())
    }

    /** Two playlists tapped on the watch, and the first is the slower to be read. */
    @Test fun theLastOfTwoPlaylistsWins() {
        val first = watchAsksFor("spotify:playlist:first")
        val second = watchAsksFor("spotify:playlist:second")
        lists.getValue("spotify:playlist:second").complete(songs("second"))
        assertNull(second.answer().getOrThrow())
        lists.getValue("spotify:playlist:first").complete(songs("first"))
        assertTrue(first.answer().isFailure)
        assertEquals(listOf("second"), playing())
    }
}
