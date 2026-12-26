// SPDX-License-Identifier: GPL-3.0-or-later
@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.lelonio.square.wear

import android.app.Application
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.data.AccountLocalDataFixture
import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.DownloadStore
import dev.lelonio.square.data.SearchItem
import dev.lelonio.square.data.TrackList
import dev.lelonio.square.data.accountDataTestContext
import dev.lelonio.square.playback.SleepTimer
import dev.lelonio.square.playback.SoloistFront
import dev.lelonio.square.ui.SquareAppPlayerTest
import dev.lelonio.square.update.word
import dev.pampa.fluidify.wear.protocol.*
import dev.pampa.fluidify.wear.protocol.logic.TransferPreference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PolymorphicKind
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.SerialKind
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import vecchia.v201.WearCodec as Codec201

/** Everything in [bytes] that 2.0.1 does not read back as it was written, by path. Empty: it lost nothing. */
private fun <T> lostBy201(bytes: ByteArray, old: KSerializer<T>): Set<String> {
    val lost = sortedSetOf<String>()
    fun compare(sent: JsonElement, read: JsonElement?, path: String) {
        when {
            sent is JsonObject && read is JsonObject -> sent.forEach { (key, value) -> compare(value, read[key], if (path.isEmpty()) key else "$path.$key") }
            sent is JsonArray && read is JsonArray && sent.size == read.size -> sent.forEachIndexed { i, value -> compare(value, read[i], "$path[]") }
            sent != read -> lost += path
        }
    }
    val read = Codec201.decode(old, bytes)
    compare(WearCodec.json.parseToJsonElement(bytes.decodeToString()), Codec201.json.encodeToJsonElement(old, read), "")
    return lost
}

/** The two shapes of a message, all the way down: what one has and the other does not, or has as something else. */
private fun shapes(new: SerialDescriptor, old: SerialDescriptor): Set<String> {
    val found = sortedSetOf<String>()
    val seen = mutableSetOf<String>()
    fun walk(a: SerialDescriptor, b: SerialDescriptor, path: String) {
        if (a.kind != b.kind || a.isNullable != b.isNullable) { found += "$path: ${b.kind} -> ${a.kind}"; return }
        if (!seen.add("$path ${a.serialName}") || path.count { it == '.' } > 8) return
        when (a.kind) {
            SerialKind.ENUM, StructureKind.CLASS, StructureKind.OBJECT -> {
                val mine = (0 until a.elementsCount).associateBy(a::getElementName)
                val its = (0 until b.elementsCount).associateBy(b::getElementName)
                (mine.keys - its.keys).forEach { found += "+$path.$it" }
                (its.keys - mine.keys).forEach { found += "-$path.$it" }
                if (a.kind == StructureKind.CLASS) for (name in mine.keys intersect its.keys) {
                    if (a.isElementOptional(mine.getValue(name)) && !b.isElementOptional(its.getValue(name))) found += "$path.$name: may now be missing"
                    walk(a.getElementDescriptor(mine.getValue(name)), b.getElementDescriptor(its.getValue(name)), "$path.$name")
                }
            }
            StructureKind.LIST, StructureKind.MAP -> for (i in 0 until a.elementsCount) walk(a.getElementDescriptor(i), b.getElementDescriptor(i), "$path[]")
            is PolymorphicKind -> Unit // JsonElement: the page inside is compared on its own
            else -> Unit
        }
    }
    walk(new, old, new.serialName.substringAfterLast('.'))
    return found
}

/**
 * A phone of this version, and a watch still on 2.0.1: what this phone writes, read by 2.0.1's own code
 * (`tests/versioni-vecchie/v201`), value by value. The other way round is in [OrologioVecchioTest].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = WatchSelectionTest.Host::class)
@OptIn(ExperimentalCoroutinesApi::class)
class TelefonoNuovoOrologio201Test {
    private val context get() = RuntimeEnvironment.getApplication() as Application
    private val opened = mutableListOf<ExoPlayer>()
    private val hello201 = Hello(Role.WATCH, "2.0.1", 24)
    private val art = "https://i.scdn.co/image/ab67616d0000b273"
    private val battery = AirPodsBatterySnapshot("s", "g", AirPodsBatteryLevel(80, 1, charging = true), AirPodsBatteryLevel(70, 1, stale = true), AirPodsBatteryLevel(5, 2))

    @Before fun clean() { context.getSharedPreferences("square_watch", 0).edit().clear().commit() }
    @After fun close() { SoloistFront.active.value = false; SleepTimer.cancel(); opened.forEach { it.release() } }

    // --- 1. What is playing ---------------------------------------------------------------------

    /** The player as the service hands it over; nothing is really opened. */
    private inner class Playing(val exo: ExoPlayer, var going: Boolean = true, var at: Long = 61_500, var length: Long = 200_040,
        var state: Int = Player.STATE_READY) : ForwardingPlayer(exo) {
        override fun isPlaying() = going && state == Player.STATE_READY
        override fun getPlayWhenReady() = going
        override fun getCurrentPosition() = at
        override fun getDuration() = length
        override fun getPlaybackState() = state
    }
    private fun player(vararg items: MediaItem) = Playing(ExoPlayer.Builder(context).build().also { opened += it; it.setMediaItems(items.toList()) })
    private fun song(uri: String, title: String, cover: String? = "$art$title", extras: Bundle? = null) = MediaItem.Builder().setMediaId(uri).setUri("https://example.invalid/song").setMediaMetadata(
        MediaMetadata.Builder().setTitle(title).setArtist("Artista $title").setAlbumTitle("Album $title").setArtworkUri(cover?.let(Uri::parse)).setExtras(extras).build()).build()
    private fun from(uri: String, label: String) = Bundle().apply {
        putString(dev.lelonio.square.ui.EXTRA_CONTEXT_URI, uri); putString(dev.lelonio.square.ui.EXTRA_CONTEXT_LABEL, label)
        putString(dev.lelonio.square.ui.EXTRA_ARTIST_URI, "spotify:artist:a")
    }
    private fun TelefonoVero.says(): ByteArray { runBlocking { bridge.publishNow(force = true) }; return items.getValue(WearPaths.STATE) }
    private fun read(bytes: ByteArray) = Codec201.decode(vecchia.v201.PlaybackSnapshot.serializer(), bytes)
    private fun lost(bytes: ByteArray) = lostBy201(bytes, vecchia.v201.PlaybackSnapshot.serializer())
    private fun signedIn() = TelefonoVero(context).also { runBlocking { it.account.connect("alba") } }

    @Test fun aSongPlayingWithEverything() {
        val phone = signedIn()
        val player = player(song("spotify:track:uno", "Uno", extras = from("spotify:playlist:p", "Mia")), song("spotify:track:due", "Due"))
        player.exo.setShuffleOrder(androidx.media3.exoplayer.source.ShuffleOrder.UnshuffledShuffleOrder(2))
        player.shuffleModeEnabled = true
        player.repeatMode = Player.REPEAT_MODE_ONE
        SleepTimer.inMinutes(20)
        phone.bridge.attach(player)
        ReflectionHelpers.setField(phone.bridge, "likedLookup", "spotify:track:uno" to true)
        ReflectionHelpers.setField(phone.bridge, "albumLookup", "spotify:track:uno" to "spotify:album:al")
        val before = System.currentTimeMillis()
        val sent = phone.says()
        val read = read(sent)
        assertEquals(setOf("phoneEngine"), lost(sent))
        assertEquals(vecchia.v201.PlaybackSource.PHONE, read.source)
        val track = read.track!!
        assertEquals(listOf("spotify:track:uno", "Uno", "Artista Uno", "spotify:artist:a", "Album Uno", "spotify:album:al", 200_040L, "ab67616d0000b273Uno", "${art}Uno"),
            listOf(track.uri, track.title, track.artist, track.artistUri, track.album, track.albumUri, track.durationMs, track.artKey, track.artUrl))
        assertEquals(61_500L, read.positionMs)
        assertTrue(read.sampledAtEpochMs >= before && read.speed == 1f)
        assertTrue(read.isPlaying && read.playWhenReady && !read.buffering && read.shuffle && read.hasNext)
        assertEquals(vecchia.v201.RepeatMode.ONE, read.repeat)
        assertEquals(true, read.liked)
        assertEquals("spotify:playlist:p" to "Mia", read.context!!.uri to read.context!!.label)
        val now = WearCodec.decode(PlaybackSnapshot.serializer(), sent)
        assertEquals(now.device!!.volume, read.device!!.volume, 0f)
        assertTrue(read.device!!.isThisPhone && read.device!!.canSetVolume && read.device!!.kind == vecchia.v201.DeviceKind.PHONE)
        assertEquals("as it was sent; what it says is another matter, below", now.sleep!!.endsAtEpochMs, read.sleep!!.endsAtEpochMs)
        assertEquals("ab67616d0000b273Due", read.nextArtKey)
        assertEquals("spotify:track:due" to "Due", read.nextTrack!!.uri to read.nextTrack!!.title)

        // And with the fields that came after 2.0.1 full.
        val full = WearCodec.encode(PlaybackSnapshot.serializer(), now.copy(airPodsBattery = battery, offline = true, systemMediaControls = true, buffering = true, hasPrevious = true))
        assertEquals(setOf("phoneEngine", "airPodsBattery"), lost(full))
        assertEquals(read.copy(offline = true, systemMediaControls = true, buffering = true, hasPrevious = true), read(full))
    }

    @Test fun pausedNothingLoadedAndSoloist() {
        val phone = signedIn()
        assertNull(read(phone.says()).track)
        assertEquals(emptySet<String>(), lost(phone.says()))
        val player = player(song("spotify:track:uno", "Uno"))
        phone.bridge.attach(player)
        ReflectionHelpers.setField(phone.bridge, "likedLookup", "spotify:track:uno" to false)
        player.going = false
        for (soloist in listOf(false, true)) {
            SoloistFront.active.value = soloist
            val sent = phone.says()
            assertEquals(setOf("phoneEngine"), lost(sent))
            val read = read(sent)
            assertEquals(if (soloist) PhoneEngine.SOLOIST else PhoneEngine.BUILT_IN, WearCodec.decode(PlaybackSnapshot.serializer(), sent).phoneEngine)
            assertEquals("the phone, whichever of its players", vecchia.v201.PlaybackSource.PHONE, read.source)
            assertEquals(listOf(false, false, false, false, 61_500L), listOf(read.isPlaying, read.playWhenReady, read.liked, read.hasNext, read.positionMs))
        }
        player.going = true
        player.state = Player.STATE_BUFFERING
        assertTrue(read(phone.says()).run { buffering && playWhenReady && !isPlaying })
        phone.bridge.detach()
        assertEquals(vecchia.v201.PlaybackSource.NONE, read(phone.says()).source)
    }

    /** An episode, and a file of the phone's own: no heart, no address of the cover that a watch could open. */
    @Test fun anEpisodeAndAFile() {
        val phone = signedIn()
        phone.bridge.attach(player(song("spotify:episode:e", "Puntata")))
        read(phone.says()).run { assertEquals("spotify:episode:e", track!!.uri); assertNull(liked) }
        phone.bridge.attach(player(song("content://media/external/audio/7", "File", cover = "content://media/external/audio/albumart/7")).apply { length = androidx.media3.common.C.TIME_UNSET })
        val sent = phone.says()
        assertEquals(setOf("phoneEngine"), lost(sent))
        read(sent).run {
            assertEquals("File", track!!.title); assertEquals(0L, track!!.durationMs); assertNull(track!!.artUrl); assertNull(liked)
            assertEquals(artKeyOf("content://media/external/audio/albumart/7"), track!!.artKey)
        }
    }

    /** 2.0.1's own state and screen model: each word newer than the one before, the song moving, and the phone followed. */
    @Test fun whatTheWatchDoesWithIt() = runTest(UnconfinedTestDispatcher()) {
        val phone = signedIn()
        val player = player(song("spotify:track:uno", "Uno"), song("spotify:track:due", "Due"))
        phone.bridge.attach(player)
        val file = java.io.File.createTempFile("ultimo", ".json").apply { delete() }
        val state = vecchia.v201.WatchState(file)
        assertTrue(state.accept(read(phone.says())))
        val held = state.current.value!!
        assertTrue(vecchia.v201.PhonePlaybackPriority.shouldFollow(vecchia.v201.NowPlaying(held, vecchia.v201.LinkStatus.CONNECTED), "watch", Long.MIN_VALUE, System.currentTimeMillis()))
        val later = held.receivedAtMs + 10_000
        assertEquals(71_500.0, vecchia.v201.NowPlaying(held, vecchia.v201.LinkStatus.CONNECTED).positionAt(later).toDouble(), 1_000.0)
        player.going = false
        assertTrue("newer", state.accept(read(phone.says())))
        assertFalse("the one before is not news", state.accept(held.snapshot))
        assertEquals("kept over a restart", state.current.value, vecchia.v201.WatchState(file).current.value)
    }

    // --- 2. Answers to the commands -------------------------------------------------------------

    /** 2.0.1's own remote control, over the real bridge: it asks, this phone answers, and it reads the answer. */
    private inner class Remote(val phone: TelefonoVero, scope: CoroutineScope, var answer: ((vecchia.v201.Command) -> CommandAck)? = null) : vecchia.v201.CommandChannel {
        override val status = MutableStateFlow(vecchia.v201.LinkStatus.CONNECTED)
        val file = java.io.File.createTempFile("stato", ".json").apply { delete() }
        val state = vecchia.v201.WatchState(file)
        var last: vecchia.v201.CommandAck? = null
        override suspend fun send(command: vecchia.v201.Command): vecchia.v201.CommandAck {
            val asked = WearCodec.decode(CommandEnvelope.serializer(), Codec201.encode(vecchia.v201.CommandEnvelope.serializer(), vecchia.v201.CommandEnvelope(7, command)))
            val bytes = WearCodec.encode(CommandAck.serializer(), answer?.invoke(command) ?: runBlocking { phone.command("orologio", asked) })
            assertEquals(emptySet<String>(), lostBy201(bytes, vecchia.v201.CommandAck.serializer()))
            phone.items[WearPaths.STATE]?.let { state.accept(read(it)) }
            return Codec201.decode(vecchia.v201.CommandAck.serializer(), bytes).also { last = it }
        }
        val remote = vecchia.v201.PhoneRemote(scope, state, this)
        val errors = mutableListOf<String>().also { list -> scope.launch { remote.errors.collect(list::add) } }
    }

    @Test fun commandsDoneAndTheirAnswer() = runTest(UnconfinedTestDispatcher()) {
        val phone = signedIn()
        phone.bridge.updates.onWatchHello("orologio", hello201)
        val player = player(song("spotify:track:uno", "Uno"), song("spotify:track:due", "Due"))
        phone.bridge.attach(player)
        phone.says()
        val watch = Remote(phone, backgroundScope)
        watch.state.accept(read(phone.items.getValue(WearPaths.STATE)))
        watch.remote.setShuffle(true)
        assertTrue(watch.last!!.ok && watch.last!!.error == null && watch.last!!.id == 7L)
        assertEquals("the state it answers with is the one it left", watch.state.current.value!!.snapshot.seq, watch.last!!.appliedSeq)
        assertTrue(watch.remote.nowPlaying.value.snapshot!!.shuffle && player.shuffleModeEnabled)
        watch.remote.setRepeat(vecchia.v201.RepeatMode.ALL)
        assertEquals(vecchia.v201.RepeatMode.ALL, watch.remote.nowPlaying.value.snapshot!!.repeat)
        watch.remote.sleep(atTrackEnd = true)
        assertTrue(watch.state.current.value!!.snapshot.sleep!!.atTrackEnd)
        assertEquals(emptyList<String>(), watch.errors)
    }

    /** Every reason this phone can give, those from after 2.0.1 too: the guess is taken back, and something is said. */
    @Test fun everyReasonIsHeard() = runTest(UnconfinedTestDispatcher()) {
        val reasons = AckErrors::class.java.declaredFields.filter { it.type == String::class.java }.map { it.get(null) as String } + "account-changed"
        val known = Class.forName("vecchia.v201.AckErrors").declaredFields.filter { it.type == String::class.java }.map { it.get(null) as String }
        assertEquals("the new ones, each «That didn't work» on 2.0.1",
            setOf("phone-outdated", "phone-signed-out", "controls-reconnecting", "queue-source", "queue-unconfirmed", "account-changed"), reasons.toSet() - known.toSet())
        val phone = signedIn()
        phone.bridge.attach(player(song("spotify:track:uno", "Uno")))
        val first = read(phone.says())
        for (reason in reasons) {
            val watch = Remote(phone, backgroundScope) { CommandAck(7, false, reason) }
            watch.state.accept(first)
            watch.remote.setShuffle(true)
            assertEquals(listOf(reason), watch.errors)
            assertFalse("$reason: taken back", watch.remote.nowPlaying.value.snapshot!!.shuffle)
        }
        // And one said by the bridge itself, to a watch whose account changed.
        val refused = Remote(phone, backgroundScope)
        refused.state.accept(first)
        refused.remote.playContext("spotify:playlist:p")
        assertEquals(listOf("account-changed"), refused.errors)
    }

    // --- 3. The questions, over the bridge ------------------------------------------------------

    @Test fun theQueueAndARefusal() {
        val phone = signedIn()
        phone.bridge.updates.onWatchHello("orologio", hello201)
        fun ask(method: RpcMethod): Pair<ByteArray, vecchia.v201.RpcResponse> {
            phone.question("orologio", RpcRequest(3, method))
            val bytes = phone.sent.last { it.first == WearPaths.RPC_REPLY }.second
            return bytes to Codec201.decode(vecchia.v201.RpcResponse.serializer(), bytes)
        }
        ask(RpcMethod.Queue()).second.let { empty ->
            assertEquals(vecchia.v201.QueueWindow(-1, 0, emptyList()), vecchia.v201.rispostaLetta(empty, vecchia.v201.QueueWindow.serializer()).getOrThrow())
        }
        phone.bridge.attach(player(*(0 until 300).map { song("spotify:track:$it", "Brano $it") }.toTypedArray()).also { it.exo.seekTo(100, 0) })
        val (bytes, answer) = ask(RpcMethod.Queue())
        assertEquals(setOf("accountSession"), lostBy201(bytes, vecchia.v201.RpcResponse.serializer()))
        val window = vecchia.v201.rispostaLetta(answer, vecchia.v201.QueueWindow.serializer()).getOrThrow()
        assertEquals(listOf(100, 300, 64), listOf(window.currentIndex, window.total, window.items.size))
        assertEquals(vecchia.v201.QueueEntry(97, "spotify:track:97", "Brano 97", "Artista Brano 97", artKeyOf("${art}Brano 97"), "${art}Brano 97"), window.items.first())
        val devices = ask(RpcMethod.Devices)
        assertEquals(setOf("accountSession"), lostBy201(devices.first, vecchia.v201.RpcResponse.serializer()))
        vecchia.v201.rispostaLetta(devices.second, vecchia.v201.DeviceList.serializer()).getOrThrow().run {
            assertEquals("phone", activeId); assertTrue(this.devices.single().isThisPhone)
        }
        // The keys of the downloads are refused: 2.0.1 goes on as if the phone had none.
        val refused = vecchia.v201.rispostaLetta(ask(RpcMethod.Downloads(listOf("spotify:track:1"))).second, vecchia.v201.PhoneDownloads.serializer())
        assertEquals("account-changed", refused.exceptionOrNull()!!.message)
    }

    // --- 4. Account, hello, updates, downloads --------------------------------------------------

    /** The account said to a watch that signed itself in under 2.0.1: nothing of it changes, nor of its credential. */
    @Test fun theSameAccountStaysIn() = runBlocking {
        val phone = signedIn()
        phone.bridge.auth.publishAccount(force = true)
        val bytes = phone.items.getValue(WearPaths.ACCOUNT)
        assertEquals(setOf("localDataNamespace", "localDataSession"), lostBy201(bytes, vecchia.v201.AccountState.serializer()))
        fun watch() = vecchia.v201.AccessoOrologio("alba", hasCredential = true)
        fun said() = Codec201.decode(vecchia.v201.AccountState.serializer(), phone.items.getValue(WearPaths.ACCOUNT))
        watch().run { arriva(said()); assertTrue(hasCredential); assertEquals("alba", username) }
        phone.account.connect("bruno"); phone.bridge.auth.publishAccount(force = true)
        assertTrue(watch().forgets(said()))
        phone.account.logout(); phone.bridge.auth.publishAccount(force = true)
        watch().run { arriva(said()); assertFalse(hasCredential) }
    }

    @Test fun theFirstUpdateFrom201KeepsTheWatchSignedIn() = runBlocking {
        // What 2.0.1 left on the phone: the engine's credential, and no receipt of this version's.
        val left = AccountLocalDataFixture(kept = dev.lelonio.square.auth.LocalSpotifyAuthority.KeptIdentity("alba", "di 2.0.1"))
        val phone = TelefonoVero(context, left)
        phone.bridge.auth.publishAccount(force = true)
        val said = Codec201.decode(vecchia.v201.AccountState.serializer(), phone.items.getValue(WearPaths.ACCOUNT))
        assertEquals(true to "alba", said.signedIn to said.username)
    }

    /** Known: the watch's first sign-in is refused, and 2.0.1 reads a refusal it can say, not a sign-out. */
    @Test fun theFirstSignInIsRefusedAndNotTakenForASignOut() = runBlocking {
        val phone = signedIn()
        val asked = WearCodec.decode(AuthRequest.serializer(), Codec201.encode(vecchia.v201.AuthRequest.serializer(), vecchia.v201.AuthRequest(9)))
        val bytes = WearCodec.encode(AuthGrant.serializer(), i11WearAuthGrant(asked, phone.account.accounts.captureRequest(asked.accountSession)?.let { I11WearRequestSession(phone.account.accounts, it) },
            { true }, { "x" }, { true }, "client"))
        val read = Codec201.decode(vecchia.v201.AuthGrant.serializer(), bytes)
        assertEquals(vecchia.v201.AuthGrant(9, false, error = vecchia.v201.AuthErrors.UNAVAILABLE), read)
        val good = WearCodec.encode(AuthGrant.serializer(), AuthGrant(9, true, "x", "client", "alba", 5, accountSession = "s"))
        assertEquals(setOf("accountSession"), lostBy201(good, vecchia.v201.AuthGrant.serializer()))
    }

    @Test fun theHello() {
        val phone = signedIn()
        val bytes = WearCodec.encode(Hello.serializer(), phone.bridge.ownHello(wantsReply = true).copy(autoUpdate = false, settingsSetAtEpochMs = 5))
        assertEquals(setOf("autoUpdate", "settingsSetAtEpochMs"), lostBy201(bytes, vecchia.v201.Hello.serializer()))
        val own = vecchia.v201.Hello(vecchia.v201.Role.WATCH, "2.0.1", 24)
        assertEquals(vecchia.v201.LinkStatus.CONNECTED, vecchia.v201.statoDopoIlSaluto(own, Codec201.decode(vecchia.v201.Hello.serializer(), bytes)))
        for (channel in dev.antigravity.fluidengine.foundation.UpdateChannel.entries) {
            assertEquals("the line of updates it follows", channel.word, vecchia.v201.UpdateChannels.parse(channel.word))
        }
    }

    @Test fun updatesAndDownloads() {
        val offer = UpdateOffer("3.0.0", 40, 20_000_000, "a".repeat(64), requestedByUser = true, channel = UpdateChannels.STABLE, changelog = "Novità", downloadUrl = "https://example.invalid/a.apk")
        assertEquals(emptySet<String>(), lostBy201(WearCodec.encode(UpdateOffer.serializer(), offer), vecchia.v201.UpdateOffer.serializer()))
        for (result in listOf(UpdateCheckReply.UP_TO_DATE, UpdateCheckReply.UPDATE, UpdateCheckReply.FAILED))
            assertEquals(emptySet<String>(), lostBy201(WearCodec.encode(UpdateCheckReply.serializer(), UpdateCheckReply(result, "3.0.0")), vecchia.v201.UpdateCheckReply.serializer()))
        for (preference in TransferPreference.entries) {
            val request = DownloadRequest("spotify:playlist:p", "Mia", false, art, 320, preference, "s", "n", "id")
            val bytes = WearCodec.encode(DownloadRequest.serializer(), request)
            assertEquals(setOf("accountNamespace", "accountSession", "requestId"), lostBy201(bytes, vecchia.v201.DownloadRequest.serializer()))
        }
    }

    // --- 5. Outside the content -----------------------------------------------------------------

    private fun constants(type: Class<*>) = type.declaredFields.filter { java.lang.reflect.Modifier.isStatic(it.modifiers) && !it.name.startsWith("$") && (it.type == String::class.java || it.type == Int::class.java) }
        .associate { it.isAccessible = true; it.name to it.get(null) }

    @Test fun theSamePathsLimitsAndVersion() {
        for (name in listOf("WearPaths", "ProtocolVersion", "Features", "RpcLimits", "AuthErrors", "UpdateChannels", "RpcKt", "WearCodec")) {
            val old = constants(Class.forName("vecchia.v201.$name"))
            assertFalse(name, old.isEmpty())
            assertEquals(name, old, constants(Class.forName("dev.pampa.fluidify.wear.protocol.$name")))
        }
        assertEquals("fluidify_phone", vecchia.v201.WearPaths.CAPABILITY_PHONE)
        assertTrue("declared by this app", vecchia.v201.WearPaths.CAPABILITY_PHONE in
            java.io.File("src/main/res/values/wear.xml").readText().substringAfter("android_wear_capabilities").substringAfter("<item>"))
        assertEquals(vecchia.v201.WearPaths.rpcStream(4), WearPaths.rpcStream(4))
        assertEquals(vecchia.v201.WearPaths.art("k"), WearPaths.art("k"))
        for (url in listOf(null, "", "${art}x", "https://x.example/a.jpg", "content://a/7")) assertEquals(vecchia.v201.artKeyOf(url), artKeyOf(url))
    }

    /** The shape of every message this phone sends, field by field: only additions, each with a default, and no new enum value it reads. */
    @Test fun onlyAdditions() {
        val found = shapes(PlaybackSnapshot.serializer().descriptor, vecchia.v201.PlaybackSnapshot.serializer().descriptor) +
            shapes(CommandAck.serializer().descriptor, vecchia.v201.CommandAck.serializer().descriptor) +
            shapes(RpcResponse.serializer().descriptor, vecchia.v201.RpcResponse.serializer().descriptor) +
            shapes(QueueWindow.serializer().descriptor, vecchia.v201.QueueWindow.serializer().descriptor) +
            shapes(DeviceList.serializer().descriptor, vecchia.v201.DeviceList.serializer().descriptor) +
            shapes(LibraryPage.serializer().descriptor, vecchia.v201.LibraryPage.serializer().descriptor) +
            shapes(ContextPage.serializer().descriptor, vecchia.v201.ContextPage.serializer().descriptor) +
            shapes(LikedAnswer.serializer().descriptor, vecchia.v201.LikedAnswer.serializer().descriptor) +
            shapes(PhoneDownloads.serializer().descriptor, vecchia.v201.PhoneDownloads.serializer().descriptor) +
            shapes(FileHeader.serializer().descriptor, vecchia.v201.FileHeader.serializer().descriptor) +
            shapes(DownloadRequest.serializer().descriptor, vecchia.v201.DownloadRequest.serializer().descriptor) +
            shapes(AccountState.serializer().descriptor, vecchia.v201.AccountState.serializer().descriptor) +
            shapes(AuthGrant.serializer().descriptor, vecchia.v201.AuthGrant.serializer().descriptor) +
            shapes(Hello.serializer().descriptor, vecchia.v201.Hello.serializer().descriptor) +
            shapes(UpdateOffer.serializer().descriptor, vecchia.v201.UpdateOffer.serializer().descriptor) +
            shapes(UpdateCheckReply.serializer().descriptor, vecchia.v201.UpdateCheckReply.serializer().descriptor) +
            shapes(AudioLightTelemetry.serializer().descriptor, vecchia.v201.AudioLightTelemetry.serializer().descriptor) +
            shapes(ThumbHeader.serializer().descriptor, vecchia.v201.ThumbHeader.serializer().descriptor)
        assertEquals(setOf("+PlaybackSnapshot.airPodsBattery", "+PlaybackSnapshot.phoneEngine", "+RpcResponse.accountSession",
            "+ContextPage.rows", "+ContextPage.whole", "+FileHeader.accountSession", "+DownloadRequest.accountSession",
            "+DownloadRequest.accountNamespace", "+DownloadRequest.requestId", "+AccountState.localDataSession",
            "+AccountState.localDataNamespace", "+AuthGrant.accountSession", "+Hello.autoUpdate", "+Hello.settingsSetAtEpochMs"), found)
    }

    /** Over [RPC_MESSAGE_LIMIT] it goes gzipped on a channel: packed here, unpacked by 2.0.1. */
    @Test fun anAnswerTooBigForAMessage() {
        val page = ContextPage("spotify:playlist:p", "Lunga", tracks = (1..200).map { LibraryItem("spotify:track:$it", "Titolo $it ".repeat(40), "Artista", LibraryKind.TRACK, "k$it", art) }, total = 2_000, rows = 2_000)
        val whole = WearCodec.encode(RpcResponse.serializer(), RpcResponse(4, true, payload = WearCodec.json.encodeToJsonElement(ContextPage.serializer(), page), accountSession = "s"))
        assertTrue(whole.size > RPC_MESSAGE_LIMIT)
        val read = Codec201.decode(vecchia.v201.RpcResponse.serializer(), Codec201.gunzip(WearCodec.gzip(whole)))
        val shown = vecchia.v201.rispostaLetta(read, vecchia.v201.ContextPage.serializer()).getOrThrow()
        assertEquals(page.tracks.map { it.uri to it.title }, shown.tracks.map { it.uri to it.title })
        assertEquals(2_000, shown.total)
    }

    // --- Download requests, and the account that is away for a moment ------------------------------

    private val wants = listOf(DownloadRequest("spotify:playlist:prima", "Prima"), DownloadRequest("spotify:playlist:seconda", "Seconda"),
        DownloadRequest("spotify:playlist:prima", keep = false))
    private fun heard(version: Long) = Hello(Role.WATCH, "x", version, wantsReply = false)

    /**
     * The phone's real queue and receipts, and the watch at the other end: 2.0.1 does what it is asked (its
     * WatchDownloads.onRequest) and says nothing back, a later one says that it did.
     */
    private inner class Queue(scope: kotlinx.coroutines.test.TestScope, var version: Long, var known: Boolean = true) {
        val account = PendingWatchDownloads.Scope("alba", "s")
        val disk = mutableMapOf<String, String>()
        val arrived = mutableListOf<Pair<String, Boolean>>()
        val kept get() = arrived.fold(emptySet<String>()) { had, (owner, keep) -> if (keep) had + owner else had - owner }
        var near = true
        val receipts = WatchDownloadReceipts({ !predatesAccountSession(if (known) version else 0) }) { true }
        private suspend fun send(request: DownloadRequest) = receipts.deliver(request) {
            if (near) {
                val bytes = WearCodec.encode(DownloadRequest.serializer(), request)
                val read = Codec201.decode(vecchia.v201.DownloadRequest.serializer(), bytes)
                arrived += read.owner!! to read.keep
                if (!predatesAccountSession(version)) receipts.onAck(DownloadPlanAck(request.requestId!!, request.accountSession, request.accountNamespace, true))
            }
            near
        }
        val queue = PendingWatchDownloads({ disk[it] }, { name, value -> disk[name] = value }, { send(it) }, { _, request -> send(request) },
            { account }, { true }, { true }, { _, block -> block() }, StandardTestDispatcher(scope.testScheduler))
    }

    @Test fun everyDownloadRequestArrivesOnceAndInOrder() = runTest(StandardTestDispatcher()) {
        for (version in listOf(24L, 25L, 26L, 29L, 40L)) {
            val watch = Queue(this, version)
            wants.forEach { watch.queue.request(it) }
            repeat(3) { watch.queue.flush("orologio") } // hellos
            assertEquals("$version", wants.map { it.owner to it.keep }, watch.arrived)
            assertEquals("$version", setOf("spotify:playlist:seconda"), watch.kept)
            assertEquals("$version", 0, watch.queue.waiting.value)
        }
    }

    @Test fun requestsMadeWhileTheWatchIsAwayOrNotHeardYet() = runTest(StandardTestDispatcher()) {
        val away = Queue(this, 24).apply { near = false }
        wants.forEach { away.queue.request(it) }
        assertEquals(3, away.queue.waiting.value)
        away.near = true
        away.queue.flush("orologio")
        assertEquals(wants.map { it.owner to it.keep }, away.arrived)
        // This version's first minutes: no hello yet, so a receipt is waited for, and the hello lets the rest go.
        val unheard = Queue(this, 24, known = false)
        wants.forEach { unheard.queue.request(it) }
        assertEquals(3, unheard.queue.waiting.value)
        unheard.known = true
        unheard.queue.flush("orologio")
        assertEquals(setOf("spotify:playlist:seconda"), unheard.kept)
        assertEquals(0, unheard.queue.waiting.value)
        // Asked of a 2.0.1 that was away, and updated before it came back.
        val updated = Queue(this, 24).apply { near = false }
        wants.forEach { updated.queue.request(it) }
        updated.version = 40; updated.near = true
        updated.queue.flush("orologio")
        assertEquals(wants.map { it.owner to it.keep }, updated.arrived)
        assertEquals(0, updated.queue.waiting.value)
    }

    /** The same over the real bridge, whose word on the watch's version is the watch's own hello. */
    @Test fun theBridgeAsksForAReceiptOnlyOfAWatchThatSendsThem() = runBlocking {
        for (version in listOf(24L, 29L, 40L)) {
            context.getSharedPreferences("watch_downloads_remote", 0).edit().clear().commit()
            context.getSharedPreferences("square_watch", 0).edit().clear().commit()
            val phone = TelefonoVero(context)
            val access = phone.account.connect("alba")
            wants.forEach { phone.bridge.watchDownloads.request(it, access) }
            assertEquals(3, phone.bridge.watchDownloads.waiting.value)
            synchronized(phone.sent) { phone.sent.clear() }
            phone.bridge.onHello("orologio", heard(version))
            val asked = phone.sent.filter { it.first == WearPaths.DOWNLOAD_PLAN }.map { Codec201.decode(vecchia.v201.DownloadRequest.serializer(), it.second) }.map { it.owner to it.keep }
            if (version < 26) assertEquals(wants.map { it.owner to it.keep }, asked)
            else assertEquals("nobody answered: the first again, and the rest wait", listOf(wants[0], wants[0]).map { it.owner to it.keep }, asked)
            assertEquals(if (version < 26) 0 else 3, phone.bridge.watchDownloads.waiting.value)
        }
    }

    /** Two downloads and a removal, left in the queue by the process before (this version's, or the one before it) and sent at the hello. */
    @Test fun whatWaitedFromBeforeGoesAtTheFirstHello() = runBlocking {
        for (version in listOf(24L, 27L, 29L, 40L)) {
            context.getSharedPreferences("watch_downloads_remote", 0).edit().clear().commit()
            context.getSharedPreferences("square_watch", 0).edit().clear().commit()
            val before = TelefonoVero(context)
            val access = before.account.connect("alba")
            wants.forEach { before.bridge.watchDownloads.request(it, access) }
            val phone = TelefonoVero(context, before.account)
            val asked = mutableListOf<Pair<String?, Boolean>>()
            phone.arrives = { path, bytes ->
                if (path == WearPaths.DOWNLOAD_PLAN) {
                    val request = WearCodec.decode(DownloadRequest.serializer(), bytes)
                    asked += request.owner to request.keep
                    if (version >= 26) phone.bridge.watchDownloads.onPlanAck(WearCodec.encode(DownloadPlanAck.serializer(),
                        DownloadPlanAck(request.requestId!!, request.accountSession, request.accountNamespace, true)))
                }
            }
            phone.bridge.onHello("orologio", heard(version))
            assertEquals("$version", wants.map { it.owner to it.keep }, asked)
            assertEquals("$version", 0, phone.bridge.watchDownloads.waiting.value)
            phone.bridge.onHello("orologio", heard(version))
            assertEquals("$version: and not again", 3, asked.size)
        }
    }

    private val credential get() = java.io.File(context.filesDir, "librespot/reusable/credentials.json")
    private fun engineHasItsCredential() { credential.parentFile!!.mkdirs(); credential.writeText("""{"username":"alba","auth_type":1,"auth_data":"AQID"}""") }

    /** A phone and a watch that are both "alba"; [version] 0 is a watch this phone has not heard since it was updated. */
    private inner class Both(version: Long) {
        val phone = signedIn()
        val watch = vecchia.v201.AccessoOrologio("alba", hasCredential = true)
        init {
            engineHasItsCredential()
            if (version > 0) phone.bridge.updates.onWatchHello("orologio", heard(version)) else assertEquals(0L, phone.bridge.updates.watchVersionCode)
            hears()
            assertTrue(watch.hasCredential)
        }
        fun hears(afterMs: Long = 0) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(afterMs))
            watch.arriva(Codec201.decode(vecchia.v201.AccountState.serializer(), phone.items.getValue(WearPaths.ACCOUNT)))
        }
        fun tokenRefused() {
            val prefs = context.getSharedPreferences("token-di-prova", 0).apply { edit().putString("refresh_token", "sintetico").commit() }
            val tokens = dev.lelonio.square.auth.TokenStore(prefs, "token-di-prova", { "client" },
                { _, _ -> throw dev.lelonio.square.auth.SpotifyOAuth.SessionExpired("invalid_grant") }, System::currentTimeMillis, phone.account.authority)
            assertTrue(runBlocking { runCatching { tokens.validAccessToken() } }.exceptionOrNull() is dev.lelonio.square.auth.SpotifyOAuth.SessionExpired)
            assertNull(phone.account.accounts.capture())
        }
    }

    /** The phone's token refused while its engine is in: 2.0.1's phone went on saying "signed in", and the watch must not go. */
    @Test fun aRefusedTokenDoesNotSignAnOldWatchOut() = runBlocking {
        for (version in listOf(0L, 24L)) Both(version).run {
            tokenRefused()
            hears(10_000)
            phone.bridge.auth.publishAccount(force = true) // a hello meanwhile
            hears()
            assertTrue("$version", watch.hasCredential)
            assertTrue(phone.account.accounts.verifyNativeAccount())
            hears()
            assertTrue("$version", watch.hasCredential)
            assertTrue("and it is answered again", phone.bridge.auth.told(phone.account.accounts.capture()!!))
        }
        for (version in listOf(29L, 40L)) Both(version).run {
            tokenRefused()
            hears()
            assertFalse("$version: as before", Codec201.decode(vecchia.v201.AccountState.serializer(), phone.items.getValue(WearPaths.ACCOUNT)).signedIn)
        }
    }

    @Test fun aRealSignOutStillArrives() = runBlocking {
        for (version in listOf(0L, 24L, 29L, 40L)) {
            // Asked for by the person, even with the credential not gone yet.
            Both(version).run { phone.account.logout(); hears(); phone.bridge.signedOut(); hears(); assertFalse("$version", watch.hasCredential) }
            // Spotify's own word: the credential is thrown away a moment after the account.
            Both(version).run { phone.account.logout(); hears(); credential.delete(); hears(6_000); assertFalse("$version", watch.hasCredential) }
            // Much later: at the next hello, as 2.0.1's phone did.
            Both(version).run { phone.account.logout(); hears(6_000); credential.delete(); phone.bridge.auth.publishAccount(force = true); hears(); assertFalse("$version", watch.hasCredential) }
            // Another account on the phone.
            Both(version).run { phone.account.connect("bruno"); hears(); assertFalse("$version", watch.hasCredential) }
        }
    }

    // --- The sleep timer ----------------------------------------------------------------------------

    private fun clockMoves(minutes: Long) = org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMinutes(minutes))

    /** The hour the music stops, for a watch of each age; it was the time since the phone was turned on, in 2.0.1 too. */
    @Test fun theSleepTimerSaysTheHour() {
        val phone = signedIn()
        phone.bridge.attach(player(song("spotify:track:uno", "Uno")))
        SleepTimer.inMinutes(20)
        fun hours(bytes: ByteArray) = listOf(read(bytes).sleep!!.endsAtEpochMs!!,
            vecchia.beta7.WearCodec.decode(vecchia.beta7.PlaybackSnapshot.serializer(), bytes).sleep!!.endsAtEpochMs!!,
            WearCodec.decode(PlaybackSnapshot.serializer(), bytes).sleep!!.endsAtEpochMs!!)
        fun wall() = System.currentTimeMillis()
        val first = hours(phone.says())
        first.forEach { assertEquals((wall() + 20 * 60_000L).toDouble(), it.toDouble(), 5_000.0) }
        Thread.sleep(30)
        assertEquals("the same hour, not news every time", first, hours(phone.says()))
        // The phone's clock and the time that passes part by ten minutes: somebody has set it.
        clockMoves(10)
        hours(phone.says()).forEach { assertEquals((wall() + 10 * 60_000L).toDouble(), it.toDouble(), 5_000.0) }
        SleepTimer.atEndOfTrack()
        read(phone.says()).sleep!!.run { assertTrue(atTrackEnd); assertNull(endsAtEpochMs) }
        SleepTimer.cancel()
        assertNull(read(phone.says()).sleep)
    }

    @Test fun settingThePhonesClockTellsTheWatch() {
        val phone = signedIn()
        phone.bridge.attach(player(song("spotify:track:uno", "Uno")))
        fun settle() = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2))
        SleepTimer.inMinutes(20)
        settle()
        val before = read(phone.items.getValue(WearPaths.STATE)).sleep!!.endsAtEpochMs!!
        clockMoves(10)
        context.sendBroadcast(android.content.Intent(android.content.Intent.ACTION_TIME_CHANGED))
        settle()
        assertEquals((before - 10 * 60_000L).toDouble(), read(phone.items.getValue(WearPaths.STATE)).sleep!!.endsAtEpochMs!!.toDouble(), 5_000.0)
        SleepTimer.cancel()
        settle()
        assertFalse(org.robolectric.Shadows.shadowOf(context).registeredReceivers.any { it.intentFilter.hasAction(android.content.Intent.ACTION_TIME_CHANGED) &&
            it.broadcastReceiver.javaClass.name.contains("PhoneWearBridge") })
    }

    // --- The second reading of a long list -----------------------------------------------------------

    private val long = "spotify:playlist:lunga"
    /** What 2.0.1 says of its downloads, as it leaves it in the Data Layer: [long] with so many songs, or not at all. */
    private fun says(songs: Int?, at: Long = 1) = Codec201.encode(vecchia.v201.WatchDownloads.serializer(), vecchia.v201.WatchDownloads(
        listOfNotNull(vecchia.v201.WatchDownloadOwner("spotify:album:altro", "Altro", tracks = 9), songs?.let { vecchia.v201.WatchDownloadOwner(long, "Lunga", tracks = it) }), updatedAtEpochMs = at))
    /** A process just born, of a phone that knows its watch is of [version], with this in the Data Layer (null: mute). */
    private fun justBorn(item: ByteArray?, version: Long = 24, silent: Boolean = false): TelefonoVero {
        signedIn().bridge.updates.onWatchHello("orologio", heard(version))
        return signedIn().also { phone -> if (!silent) phone.fromTheWatch = item?.let { mapOf(WearPaths.DOWNLOAD_STATUS to it) } ?: emptyMap() }
    }
    private fun TelefonoVero.starts(): Boolean {
        synchronized(sent) { sent.clear() }
        val started = runBlocking { bridge.watchDownloads.startOldWatch(long) }
        val asked = sent.filter { it.first == WearPaths.DOWNLOAD_PLAN }
        assertEquals(if (started) 1 else 0, asked.size)
        // Nothing in it for the watch to change.
        asked.forEach { assertEquals(vecchia.v201.DownloadRequest(), Codec201.decode(vecchia.v201.DownloadRequest.serializer(), it.second)) }
        return started
    }

    /** At night it is the watch that wakes the phone: what it has is in the Data Layer, and not in memory. */
    @Test fun aWatchWithTheSongsIsLeftToTheNightByAProcessJustBorn() = assertFalse(justBorn(says(300)).starts())

    @Test fun aPlaylistJustKeptIsReadAgainSoonByAProcessJustBorn() {
        assertTrue("its first pass is over", justBorn(says(0)).starts())
        assertTrue("its last word is from before", justBorn(says(null)).starts())
    }

    @Test fun withNoWordOfTheWatchThereIsNoHurry() {
        assertFalse("mute", justBorn(null, silent = true).starts())
        assertFalse("it has never said", justBorn(null).starts())
    }

    @Test fun theLastWordCounts() {
        val phone = justBorn(says(300, at = 5))
        phone.bridge.watchDownloads.onStatus(says(0, at = 2))
        assertFalse("newer in the Data Layer", phone.starts())
        val heard = justBorn(null, silent = true)
        heard.bridge.watchDownloads.onStatus(says(0))
        assertTrue("heard, and the Data Layer mute", heard.starts())
    }

    @Test fun onlyA201IsStartedAgainAndNotAtOnce() {
        runCatching { androidx.work.WorkManager.initialize(context, androidx.work.Configuration.Builder().build()) }
        for (version in listOf(24L, 29L, 41L)) {
            val uri = "$long$version"
            val phone = justBorn(says(0), version)
            phone.bridge.watchDownloads.askAgain(uri)
            val work = androidx.work.WorkManager.getInstance(context).getWorkInfosForUniqueWork("${WatchAskAgainWorker.WORK}/$uri").get()
            assertEquals("$version", if (version == 24L) 1 else 0, work.size)
            assertEquals("$version", version == 24L, phone.starts())
            assertTrue(work.all { it.initialDelayMillis == 90_000L })
        }
    }

    // --- What 2.0.1 left in the queue ---------------------------------------------------------------

    private val left get() = context.getSharedPreferences("watch_downloads_remote", 0)
    private val old = listOf(vecchia.v201.DownloadRequest("spotify:playlist:prima", "Prima"), vecchia.v201.DownloadRequest("spotify:playlist:seconda", "Seconda"),
        vecchia.v201.DownloadRequest("spotify:playlist:prima", keep = false), vecchia.v201.DownloadRequest(qualityKbps = 320))
    private fun from201(requests: List<vecchia.v201.DownloadRequest>) =
        Codec201.json.encodeToString(kotlinx.serialization.builtins.ListSerializer(vecchia.v201.DownloadRequest.serializer()), requests)

    /** A phone on which 2.0.1 left [requests], with [who] in when it was replaced; null: nobody. */
    private fun after201(requests: List<vecchia.v201.DownloadRequest>, who: String? = "alba"): AccountLocalDataFixture {
        left.edit().clear().putString("pending", from201(requests)).commit()
        context.getSharedPreferences("square_watch", 0).edit().clear().commit()
        return AccountLocalDataFixture(kept = who?.let { dev.lelonio.square.auth.LocalSpotifyAuthority.KeptIdentity(it, "di 2.0.1") },
            who = java.io.File.createTempFile("chi", "").apply { delete() })
    }
    /** The phone at the hello of a watch of [version], and what it asked it: whether to keep, and of what (a setting: null). */
    private fun hello(account: AccountLocalDataFixture, version: Long): List<Pair<String?, Boolean>> {
        val asked = mutableListOf<Pair<String?, Boolean>>()
        val phone = TelefonoVero(context, account)
        phone.arrives = { path, bytes -> if (path == WearPaths.DOWNLOAD_PLAN) {
            val request = WearCodec.decode(DownloadRequest.serializer(), bytes)
            asked += request.owner to request.keep
            if (version >= 26) phone.bridge.watchDownloads.onPlanAck(WearCodec.encode(DownloadPlanAck.serializer(),
                DownloadPlanAck(request.requestId!!, request.accountSession, request.accountNamespace, true)))
        } }
        runBlocking { phone.bridge.onHello("orologio", heard(version)) }
        return asked
    }

    /** What of [old] goes: the last word on each collection, when it is to keep it, and the settings. */
    private val goes = listOf("spotify:playlist:seconda" to true, null to true)

    @Test fun whatThe201PhoneLeftWaitingGoes() = runBlocking {
        for (version in listOf(24L, 29L, 41L)) {
            val account = after201(old)
            account.connect("alba")
            assertEquals("$version: kept and then removed does not come back", goes, hello(account, version))
            assertEquals("$version: once", emptyList<Any>(), hello(account, version))
            // Nothing in it but what goes: nothing stays. And removed and then kept is kept.
            val again = after201(listOf(old[0].copy(keep = false), old[0], old[1]))
            again.connect("alba")
            assertEquals("$version", listOf(old[0], old[1]).map { it.owner to it.keep }, hello(again, version))
            assertTrue("the removal stays where it was", "false" in left.getString("pending", "")!!)
            val only = after201(listOf(old[1]))
            only.connect("alba")
            assertEquals(1, hello(only, version).size)
            assertFalse(left.contains("pending"))
        }
    }

    /** Removed on the phone in 2.0.1 with the watch away, and kept again from the wrist while 3.0.0 looked elsewhere. */
    @Test fun anOldRemovalDoesNotDeleteWhatWasKeptAgainFromTheWrist() = runBlocking {
        val uri = "spotify:playlist:prima"
        val song = "spotify:track:" + "1".padStart(22, '0')
        val store = vecchia.v201.WatchDownloadStore(dev.lelonio.square.data.accountDataTestContext())
        store.keep(uri, "Prima"); store.setTracks(uri, listOf(song))
        store.partFile(song)!!.run { parentFile!!.mkdirs(); writeText("audio") }
        assertTrue(store.adopt(song, "{}") && store.has(song))
        val account = after201(listOf(vecchia.v201.DownloadRequest(uri, keep = false)))
        account.connect("alba")
        // 2.0.1's WatchDownloads.onRequest, with whatever arrives.
        for ((owner, keep) in hello(account, 24)) if (owner != null) { if (keep) store.keep(owner, "") else store.drop(owner) }
        store.invalidateAll()
        assertTrue("still in the list", store.isKept(uri))
        assertTrue("and on the disk", store.has(song))
    }

    /** 3.0.0 has been there: what it asked since is newer, and an old removal could take away what was asked again. */
    @Test fun afterThreeZeroZeroTheNewerWordWins() = runBlocking {
        val more = old + vecchia.v201.DownloadRequest("spotify:playlist:terza", "Terza")
        val account = after201(more)
        val namespace = account.connect("alba").namespace
        left.edit().putString("pending/$namespace", """[{"owner":"spotify:playlist:terza","keep":false,"requestId":"a"},{"owner":"spotify:playlist:quarta","requestId":"b"}]""").commit()
        assertEquals(listOf("spotify:playlist:seconda" to true, "spotify:playlist:terza" to false, "spotify:playlist:quarta" to true), hello(account, 41))
        assertEquals("and the old word does not come back when the newer has gone", emptyList<Any>(), hello(account, 41))
        // Everything 3.0.0 asked has gone already: an empty queue says that something was asked.
        val gone = after201(more)
        left.edit().putString("pending/${gone.connect("alba").namespace}", "[]").commit()
        assertEquals(listOf("spotify:playlist:seconda" to true, "spotify:playlist:terza" to true), hello(gone, 24))
        assertTrue("the removals stay where they were", "spotify:playlist:prima" in left.getString("pending", "")!!)
    }

    @Test fun inDoubtTheyStayWhereTheyAre() = runBlocking {
        fun untouched() = assertEquals(from201(old), left.getString("pending", null))
        // Another person is in now; and when who was there comes back, they are there.
        val account = after201(old)
        account.connect("bruno")
        assertEquals(emptyList<Any>(), hello(account, 24)); untouched()
        account.connect("alba")
        assertEquals(goes, hello(account, 24))
        // Nobody was in, or nobody looked.
        val nobody = after201(old, who = null)
        nobody.connect("alba")
        assertEquals(emptyList<Any>(), hello(nobody, 24)); untouched()
        after201(old)
        val notLooked = AccountLocalDataFixture().apply { connect("alba") }
        assertEquals(emptyList<Any>(), hello(notLooked, 24)); untouched()
        // Somebody else's Liked Songs among them.
        val two = after201(old + vecchia.v201.DownloadRequest("spotify:user:bruno:collection", "Preferiti"))
        two.connect("alba")
        assertEquals(emptyList<Any>(), hello(two, 24))
        val own = after201(old + vecchia.v201.DownloadRequest("spotify:user:alba:collection", "Preferiti"))
        own.connect("alba")
        assertEquals(goes.size + 1, hello(own, 24).size)
        // Unreadable.
        val broken = after201(old).apply { connect("alba") }
        left.edit().putString("pending", "[{").commit()
        assertEquals(emptyList<Any>(), hello(broken, 24))
        assertEquals("[{", left.getString("pending", null))
    }
}

/** The pages, from the phone's real source of them, to 2.0.1's screens and downloads. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = SquareApplication::class, shadows = [SquareAppPlayerTest.NoStartup::class])
class PagineTelefonoNuovoOrologio201Test {
    private val app get() = ApplicationProvider.getApplicationContext<SquareApplication>()
    private val fixture = AccountLocalDataFixture()
    private val art = "https://i.scdn.co/image/ab"
    private fun songs(n: Int) = (1..n).map { CatalogTrack("spotify:track:$it", "Brano $it", "Banda", artworkUrl = art) }

    private fun shown(page: LibraryPage): vecchia.v201.LibraryPage {
        val bytes = WearCodec.encode(LibraryPage.serializer(), page)
        assertEquals(emptySet<String>(), lostBy201(bytes, vecchia.v201.LibraryPage.serializer()))
        return Codec201.decode(vecchia.v201.LibraryPage.serializer(), bytes)
    }
    private fun shown(page: ContextPage) = Codec201.decode(vecchia.v201.ContextPage.serializer(), WearCodec.encode(ContextPage.serializer(), page).also {
        assertTrue((lostBy201(it, vecchia.v201.ContextPage.serializer()) - setOf("rows", "whole")).isEmpty())
    })

    @Test fun albumsAndArtists() = runBlocking {
        val access = fixture.connect()
        val library = WearLibrarySource(app, fixture.accounts, engineUp = { true },
            albumsOf = { listOf(CatalogPlaylist("spotify:album:b", "B", art)) }, artistsOf = { listOf(SearchItem("spotify:artist:z", "Zoe", "Artista", art)) })
        shown(library.section(access, LibrarySection.ALBUMS)).shelves.single().items.single().run {
            assertEquals(listOf("spotify:album:b", "B", vecchia.v201.LibraryKind.ALBUM, "ab", art), listOf(uri, title, kind, artKey, artUrl)) }
        shown(library.section(access, LibrarySection.ARTISTS)).shelves.single().items.single().run {
            assertEquals(listOf("spotify:artist:z", "Zoe", vecchia.v201.LibraryKind.ARTIST), listOf(uri, title, kind)) }
        val none = WearLibrarySource(app, fixture.accounts, engineUp = { true }, albumsOf = { emptyList() }, artistsOf = { null })
        assertTrue(shown(none.section(access, LibrarySection.ALBUMS)).shelves.single().items.isEmpty())
        assertNotNull(shown(none.section(access, LibrarySection.ARTISTS)).unavailableReason)
    }

    /** Home and search are this same page: every kind of row and shelf there is, empty ones too. */
    @Test fun everyKindOfRow() {
        val page = LibraryPage(listOf(LibraryShelf("", LibraryKind.entries.map { LibraryItem("spotify:x:$it", "$it", "sotto", it, "k", art, pinned = true, editable = false) }), LibraryShelf("Vuoto", emptyList())))
        assertEquals(LibraryKind.entries.map { it.name }, shown(page).shelves[0].items.map { it.kind.name })
        assertTrue(shown(LibraryPage(emptyList())).shelves.isEmpty())
        assertEquals("perché", shown(LibraryPage(emptyList(), "perché")).unavailableReason)
    }

    private fun library(whole: Boolean, songs: List<CatalogTrack>, stillEmpty: Boolean) = DownloadStore(accountDataTestContext(), fixture.accounts).let { store ->
        val read = if (whole) TrackList(songs.map { dev.lelonio.square.data.TrackRow(it.uri, it) }, whole = true) else TrackList.ofContext(songs.map { it.uri }, songs)
        WearLibrarySource(app, fixture.accounts, { store }, stillEmpty = { stillEmpty }) { read }
    }
    private suspend fun kept(library: WearLibrarySource, access: dev.lelonio.square.data.AccountLocalDataCoordinator.Access, uri: String) =
        vecchia.v201.CompleteTrackList.read(2_000, 200) { offset, limit -> shown(library.context(access, uri, offset, limit)) }

    @Test fun aListOnTheScreen() = runBlocking {
        val access = fixture.connect()
        val page = shown(library(false, songs(250), false).context(access, "spotify:album:a", 0, 100))
        assertEquals(100, page.tracks.size)
        assertEquals(listOf(vecchia.v201.LibraryKind.TRACK, "Brano 1", "Banda", art), page.tracks[0].run { listOf(kind, title, subtitle, artUrl) })
        assertNull(page.unavailableReason)
        assertTrue(shown(library(false, emptyList(), false).context(access, "spotify:playlist:vuota", 0, 100)).tracks.isEmpty())
    }

    /** What 2.0.1 keeps in step: a whole list is taken, and one that may be cut takes nothing away. */
    @Test fun aListItKeeps() = runBlocking {
        val access = fixture.connect()
        assertEquals((1..450).map { "spotify:track:$it" }, kept(library(true, songs(450), false), access, "spotify:playlist:p")!!.second)
        assertNull(kept(library(false, songs(30), false), access, "spotify:album:a"))
        assertEquals(30, kept(library(false, songs(30), true), access, "spotify:album:a")!!.second.size)
    }
}
