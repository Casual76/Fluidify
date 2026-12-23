@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package dev.lelonio.square.playback

import android.app.Application
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Looper
import androidx.media3.common.Player
import dev.lelonio.square.airpods.runtime.AirPodsMediaGesture
import dev.lelonio.square.airpods.runtime.automation.*
import dev.lelonio.square.airpods.runtime.media.LocalAirPodsMediaBridge
import dev.lelonio.square.airpods.runtime.media.MediaCandidate
import dev.lelonio.square.airpods.runtime.media.ExternalBestEffortProvider
import dev.lelonio.square.airpods.runtime.media.ExternalMediaFacts
import dev.lelonio.square.airpods.runtime.storage.PairAddress
import java.io.Closeable
import java.lang.reflect.Proxy
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, manifest = Config.NONE, sdk = [35])
class PlaybackAirPodsMediaBridgeTest {
    private val pair = PairAddress("AA:BB:CC:DD:EE:FF")
    private val device = AirPodsRoutedDevice(7, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, pair.value)
    private fun route(active: Boolean = true, generation: Long = 1) = AirPodsOutputRoute(generation, listOf(device), active)

    @Test fun exactAddressAndSingleActualOutputRequired() {
        val evidence = AirPodsRouteEvidence()
        assertNull(evidence.read(route(), PairAddress("00:11:22:33:44:55"), true, setOf(7)))
        assertNull(evidence.read(route().copy(devices = listOf(device, device.copy(id = 8))), pair, true, setOf(7, 8)))
        assertNull(evidence.read(route().copy(devices = listOf(device.copy(address = null))), pair, true, setOf(7)))
        assertNull(evidence.read(route(), pair, true, emptySet()))
        assertNotNull(evidence.read(route(), pair, true, setOf(7)))
    }
    @Test fun pausedRouteRequiresPriorActiveEvidenceAndInvalidates() {
        val evidence = AirPodsRouteEvidence()
        val noCurrentRoute = route(false).copy(devices = emptyList())
        assertNull(evidence.read(route(false), pair, false, setOf(7)))
        val initial = evidence.read(route(), pair, true, setOf(7))
        assertNotNull(initial)
        assertEquals(initial, evidence.read(noCurrentRoute, pair, false, setOf(7)))
        evidence.invalidate() // same invalidation used by device, routing, focus and account callbacks
        assertNull(evidence.read(noCurrentRoute, pair, false, setOf(7)))
        evidence.read(route(), pair, true, setOf(7))
        assertNull(evidence.read(noCurrentRoute.copy(generation = 2), pair, false, setOf(7)))
        evidence.read(route(), pair, true, setOf(7))
        assertNull(evidence.read(noCurrentRoute, pair, false, emptySet()))
    }
    @Test fun contradictoryRouteCannotRetainOldEvidence() {
        val evidence = AirPodsRouteEvidence()
        evidence.read(route(), pair, true, setOf(7))
        assertNull(evidence.read(route(false).copy(devices = listOf(device.copy(type = AudioDeviceInfo.TYPE_BUILTIN_SPEAKER))), pair, false, setOf(7)))
        assertNull(evidence.read(route(false).copy(devices = emptyList()), pair, false, setOf(7)))
    }
    @Test fun onlyTheExoSinkCarriesTheProofAcrossItsOwnNewTrackOnTheSameDevice() {
        for (exo in listOf(false, true)) {
            val evidence = AirPodsRouteEvidence(sameDeviceAcrossTracks = exo)
            val first = evidence.read(route(generation = 2), pair, true, setOf(7))
            assertEquals("audiotrack:2:7", first)
            // The flush of a seek: no track, then a new track on the same device, not started yet.
            val gap = evidence.read(route(false, 3).copy(devices = emptyList()), pair, false, setOf(7))
            val created = evidence.read(route(false, 4), pair, false, setOf(7))
            val playing = evidence.read(route(true, 4), pair, true, setOf(7))
            if (exo) {
                assertEquals(first, gap); assertEquals(first, created); assertEquals(first, playing)
            } else { // librespot: unchanged, every new track is a new proof
                assertNull(gap); assertNull(created); assertEquals("audiotrack:4:7", playing)
            }
        }
    }
    @Test fun exoCarryNeverCrossesToAnotherOutput() {
        val speaker = device.copy(id = 2, type = AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, address = null)
        for (other in listOf(speaker, device.copy(id = 9))) {
            val evidence = AirPodsRouteEvidence(sameDeviceAcrossTracks = true)
            evidence.read(route(generation = 2), pair, true, setOf(7, 9))
            assertNull(evidence.read(route(false, 3).copy(devices = listOf(other)), pair, false, setOf(7, 9)))
            // The chain is broken: the AirPods again are a new proof with a new id.
            assertNull(evidence.read(route(false, 4), pair, false, setOf(7, 9)))
            assertEquals("audiotrack:4:7", evidence.read(route(true, 4), pair, true, setOf(7, 9)))
        }
        val evidence = AirPodsRouteEvidence(sameDeviceAcrossTracks = true)
        evidence.read(route(generation = 2), pair, true, setOf(7))
        // Playing with a silent renderer is not carried, nor a device that disconnected.
        assertNull(evidence.read(route(false, 3), pair, true, setOf(7)))
        evidence.read(route(generation = 4), pair, true, setOf(7))
        assertNull(evidence.read(route(false, 5).copy(devices = emptyList()), pair, false, emptySet()))
    }
    private class Raw {
        var playing = true
        var ready: Boolean? = null
        var mediaItems = 1
        var pauses = 0
        var plays = 0
        var listeners = 0
        var paused: () -> Unit = {}
        val player = Proxy.newProxyInstance(Player::class.java.classLoader, arrayOf(Player::class.java)) { _, method, args ->
            when (method.name) {
                "getApplicationLooper" -> Looper.getMainLooper()
                "isPlaying" -> playing
                "getPlayWhenReady" -> ready ?: playing
                "getMediaItemCount" -> mediaItems
                "isCommandAvailable" -> true
                "getPlaybackState" -> Player.STATE_READY
                "getVolume" -> 1f
                "pause" -> { pauses++; playing = false; paused(); null }
                "play" -> { plays++; playing = true; null }
                "setPlayWhenReady" -> { playing = args!![0] as Boolean; null }
                "addListener" -> { listeners++; null }
                "removeListener" -> { listeners--; null }
                "equals" -> false
                "hashCode" -> 17
                "toString" -> "test player"
                else -> null
            }
        } as Player
    }
    private class Fixture {
        val raw = Raw()
        var epoch = 1L
        var remote = false
        var route: AirPodsOutputRoute? = null
        val context = RuntimeEnvironment.getApplication()
        val sink = AirPodsExoOutput()
        val track = android.media.AudioTrack.Builder()
            .setAudioFormat(android.media.AudioFormat.Builder().setSampleRate(44100)
                .setEncoding(android.media.AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(android.media.AudioFormat.CHANNEL_OUT_STEREO).build())
            .setBufferSizeInBytes(4096).build()
        init {
            track.play(); sink.trackCreated(track)
            AirPodsExoOutputs.bind(raw.player, sink)
            raw.paused = { track.pause(); sink.paused() }
        }
        val provider = PlaybackAirPodsProvider(context, raw.player, null, { epoch }, { false },
            { route }, { setOf(7) }, { remote }, onGesture = { gestures++ })
        var gestures = 0
    }
    @Test fun accountSwitchInFlightRemoteAndUnknownRouteRejectEffects() {
        val f = Fixture()
        try {
            assertFalse(f.provider.read(pair)!!.routedToPair)
            f.route = route()
            val old = f.provider.read(pair)!!.target
            f.epoch++
            assertFalse(f.provider.execute(old, MediaAction.PAUSE, null, 1))
            assertEquals(0, f.raw.pauses)
            val fresh = f.provider.read(pair)!!.target
            f.remote = true
            assertFalse(f.provider.execute(fresh, MediaAction.PAUSE, null, 1))
            assertFalse(f.provider.read(pair)!!.routedToPair)
        } finally { f.provider.close() }
    }
    @Test fun anotherOutputThatComesOrGoesIsNotAChoiceOfVolume() {
        val f = Fixture()
        val audio = f.context.getSystemService(android.media.AudioManager::class.java)
        val callback = org.robolectric.util.ReflectionHelpers.getField<android.media.AudioDeviceCallback>(f.provider, "deviceCallback")
        try {
            audio.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, 10, 0)
            f.route = route()
            val target = f.provider.read(pair)!!.target
            assertTrue(f.provider.execute(target, MediaAction.SET_VOLUME, 4, 11))
            val before = f.provider.read(pair)!!
            callback.onAudioDevicesAdded(emptyArray()); callback.onAudioDevicesRemoved(emptyArray())
            val after = f.provider.read(pair)!!
            assertEquals(before.target, after.target); assertTrue(after.routedToPair)
            assertEquals("nobody moved the volume", before.volumeRevision, after.volumeRevision)
            assertEquals(4, after.volume!!.current)
            assertTrue("a pause of ours is no longer sure of its output", after.transportRevision > before.transportRevision)
            audio.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, 6, 0)
            callback.onAudioDevicesAdded(emptyArray())
            assertTrue("a real move still is one", f.provider.read(pair)!!.volumeRevision > after.volumeRevision)
        } finally { f.provider.close() }
    }
    /** B-10: a command of the person is told apart from what the player does by itself. */
    @Test fun onlyTheSessionAndTheGesturesCountAsCommandsOfThePerson() {
        val f = Fixture()
        try {
            f.route = route()
            fun commands() = f.provider.read(pair)!!.commandRevision
            val start = commands()
            f.sink.command() // focus, a next track, the app itself
            assertTrue(f.provider.execute(f.provider.read(pair)!!.target, MediaAction.PAUSE, null, 21))
            assertEquals(start, commands())
            f.provider.sessionPlayer.play()
            assertEquals(start + 1, commands())
            f.provider.sessionPlayer.seekToNextMediaItem()
            assertEquals(start + 2, commands())
            assertEquals("the session tells of these by itself", 0, f.gestures)
            assertTrue(f.provider.gesture(f.provider.read(pair)!!.target, dev.lelonio.square.airpods.runtime.AirPodsMediaGesture.NEXT))
            assertEquals(start + 3, commands())
            assertEquals("the wait for the network begins anew", 1, f.gestures)
        } finally { f.provider.close() }
    }
    /** B-5: the renderer can stay on while the player is paused. */
    @Test fun ourOutputIsKnownToBeOnWhateverThePlayerSays() {
        val f = Fixture()
        try {
            f.raw.playing = false
            assertTrue(f.provider.outputOn())
            f.track.pause()
            assertFalse(f.provider.outputOn())
        } finally { f.provider.close() }
        assertFalse(f.provider.outputOn())
    }
    @Test fun aSettingThatIsNotTheVolumeWakesNobody() {
        val f = Fixture()
        var changes = 0
        val observation = f.provider.observe { changes++ }
        fun changesFor(uri: android.net.Uri?): Int {
            changes = 0
            org.robolectric.Shadows.shadowOf(f.context.contentResolver)
                .getContentObservers(android.provider.Settings.System.CONTENT_URI).toList().forEach { it.dispatchChange(false, uri) }
            org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idle()
            return changes
        }
        try {
            org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertEquals(0, changesFor(android.provider.Settings.System.getUriFor(android.provider.Settings.System.SCREEN_BRIGHTNESS)))
            assertEquals(1, changesFor(android.provider.Settings.System.getUriFor("volume_music_bt_a2dp")))
            assertEquals(1, changesFor(null))
        } finally { observation.close(); f.provider.close() }
    }
    @Test fun onlyKnownEmptyLocalPlayerReportsNonparticipantEvidence() {
        val f = Fixture()
        try {
            f.raw.playing = false; f.raw.mediaItems = 0
            val empty = f.provider.read(pair)!!
            assertEquals(Playback.UNKNOWN, empty.playback)
            assertTrue(empty.knownEmptyLocal)
            assertFalse(empty.routedToPair)
            f.raw.ready = true // Pending PLAY with no item is still uncertain.
            assertFalse(f.provider.read(pair)!!.knownEmptyLocal)
            f.raw.ready = false; f.raw.mediaItems = 1
            assertFalse(f.provider.read(pair)!!.knownEmptyLocal)
            f.raw.mediaItems = 0; f.remote = true
            assertFalse(f.provider.read(pair)!!.knownEmptyLocal)
            f.remote = false; f.raw.playing = true
            assertFalse(f.provider.read(pair)!!.knownEmptyLocal)
        } finally { f.provider.close() }
    }
    @Test fun actualEmptyLocalProviderDoesNotInvalidateExternalOwnedPause() {
        val f = Fixture()
        try {
            f.raw.playing = false; f.raw.mediaItems = 0
            val external = ExternalBestEffortProvider(AutomationClock { 100L })
            external.configure(true)
            var target = MediaCandidate(MediaTarget("other.music", "one", 1, "unverified", "external-1"),
                Playback.PLAYING, MediaVolume(8, 10), false, true, false, false,
                unavailableReason = "SESSION_ACTIVE_ROUTE_UNOBSERVABLE")
            var facts = ExternalMediaFacts(true, true, true, true, "pair-route", false)
            fun read() = external.candidates(listOf(f.provider.read(pair)!!, target), facts)
            val playing = read().last()
            assertTrue(playing.routedToPair)
            external.requested(playing, MediaAction.PAUSE, null, 42)
            target = target.copy(playback = Playback.PAUSED)
            facts = facts.copy(exactPairStreaming = false)
            read() // Same fresh-read-before-correlation order as AndroidMediaEnvironment.
            external.playbackObserved(playing.target, Playback.PAUSED)
            val paused = read().last()
            assertTrue(paused.routedToPair)
            assertEquals(42L, paused.correlatedPauseEffect)
            assertNull(paused.observedPauseEffect)
            assertEquals(RouteEvidence.EXTERNAL_HISTORICAL_INFERENCE, paused.routeEvidence)
            // A nonempty pending local renderer is a real UNKNOWN contender and revokes C6.
            f.raw.mediaItems = 1; f.raw.ready = true
            assertFalse(read().last().routedToPair)
            assertNull(read().last().correlatedPauseEffect)
        } finally { f.provider.close() }
    }
    @Test fun appliedSinkPauseOwnsReceiptAndAllowsOwnResume() {
        val f = Fixture()
        try {
            f.route = route()
            val target = f.provider.read(pair)!!.target
            assertTrue(f.provider.execute(target, MediaAction.PAUSE, null, 42))
            assertEquals(42L, f.provider.read(pair)!!.observedPauseEffect)
            assertEquals(RouteEvidence.LOCAL_HISTORICAL_RENDERER, f.provider.read(pair)!!.routeEvidence)
            assertTrue(f.provider.execute(target, MediaAction.PLAY, null, 43))
            assertEquals(1, f.raw.plays)
        } finally { f.provider.close() }
    }
    @Test fun matchingPlayerStateWithoutSinkApplicationCannotResume() {
        val f = Fixture()
        try {
            f.route = route(); f.raw.paused = {}
            val target = f.provider.read(pair)!!.target
            assertTrue(f.provider.execute(target, MediaAction.PAUSE, null, 42))
            assertNull(f.provider.read(pair)!!.observedPauseEffect)
            assertFalse(f.provider.execute(target, MediaAction.PLAY, null, 43))
        } finally { f.provider.close() }
    }
    @Test fun manualSameStatePauseRevokesAppliedReceipt() {
        val f = Fixture()
        try {
            f.route = route(); val target = f.provider.read(pair)!!.target
            f.provider.execute(target, MediaAction.PAUSE, null, 42)
            assertNotNull(f.provider.read(pair)!!.observedPauseEffect)
            f.provider.sessionPlayer.pause()
            assertNull(f.provider.read(pair)!!.observedPauseEffect)
            assertFalse(f.provider.execute(target, MediaAction.PLAY, null, 43))
        } finally { f.provider.close() }
    }
    @Test fun delegatedSeekIntentsRevokePauseButPreserveStreamVolumeEvenWithoutStateCallback() {
        val commands: List<(Player) -> Unit> = listOf(
            { it.seekBack() }, { it.seekForward() },
            { it.seekToDefaultPosition() }, { it.seekToDefaultPosition(0) },
        )
        val f = Fixture(); f.route = route()
        try {
            commands.forEachIndexed { index, command ->
                f.raw.playing = true; f.track.play()
                val target = f.provider.read(pair)!!.target
                assertTrue(f.provider.execute(target, MediaAction.SET_VOLUME, 1, 100L + index))
                assertTrue(f.provider.execute(target, MediaAction.PAUSE, null, 200L + index))
                val owned = f.provider.read(pair)!!
                assertNotNull(owned.observedPauseEffect)
                assertNotNull(owned.observedVolumeEffect)
                // This fake has no seek state callbacks: the explicit application
                // command must still revoke, including a same-position seek.
                command(f.provider.sessionPlayer)
                val after = f.provider.read(pair)!!
                assertTrue(after.transportRevision > owned.transportRevision)
                assertNull(after.observedPauseEffect)
                assertEquals(owned.observedVolumeEffect, after.observedVolumeEffect)
                assertEquals(owned.volumeRevision, after.volumeRevision)
                assertEquals(owned.volume, after.volume)
                assertFalse(f.provider.execute(target, MediaAction.PLAY, null, 300L + index))
            }
            assertEquals(0, f.raw.plays)
        } finally { f.provider.close(); f.track.release() }
    }
    @Test fun manualPauseAlreadyPausedHasRevisionAndCleanupNeverPlays() {
        val f = Fixture()
        f.route = route()
        val before = f.provider.read(pair)!!.transportRevision
        f.raw.playing = false
        f.provider.sessionPlayer.pause()
        assertTrue(f.provider.read(pair)!!.transportRevision > before)
        f.provider.close(); f.provider.close()
        assertEquals(0, f.raw.plays)
        assertEquals(0, f.raw.listeners)
        assertNull(f.provider.read(pair))
    }
    @Test fun streamMusicAppliedWriteHasReceiptAndManualWriteRevokesIt() {
        val f = Fixture()
        try {
            f.route = route()
            val c = f.provider.read(pair)!!
            assertFalse(c.foreignDuckActive)
            assertTrue(f.provider.execute(c.target, MediaAction.SET_VOLUME, 1, 66))
            assertEquals(66L, f.provider.read(pair)!!.observedVolumeEffect)
            val manager = f.context.getSystemService(AudioManager::class.java)
            val max = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val wanted = minOf(2, max)
            assertTrue(f.provider.execute(c.target, MediaAction.SET_VOLUME, wanted, null))
            assertEquals(manager.getStreamVolume(AudioManager.STREAM_MUSIC), f.provider.read(pair)!!.volume!!.current)
            assertNull(f.provider.read(pair)!!.observedVolumeEffect)
            assertFalse(f.provider.execute(c.target, MediaAction.SET_VOLUME, max + 1, null))
        } finally { f.provider.close() }
    }
    @Test fun earRemovalThroughCoordinatorAndAppliedSinkResumesOnReinsertion() {
        val f = Fixture(); f.route = route()
        val session = AutomationSession("pair", 1)
        val effects = mutableListOf<MediaEffect>()
        val coordinator = AirPodsAutomationCoordinator(object : MediaHost {
            override fun submit(effect: MediaEffect): Boolean { effects.add(effect); return true }
            override fun cancel(lease: Long) {}
            override fun cancelEffect(effect: MediaEffect) {}
        }, AutomationClock { 0 })
        var sequence = 0L
        fun observe() {
            val c = f.provider.read(pair)!!
            coordinator.onMedia(MediaSnapshot(session, ++sequence, c.target, c.playback, c.volume,
                true, true, c.routedToPair, observedPauseEffect = c.observedPauseEffect,
                foreignDuckActive = c.foreignDuckActive))
        }
        try {
            coordinator.configure(AutomationConfig("pair", enabled = true, earEnabled = true), 1)
            observe(); coordinator.onEar(session, EarState.BOTH); coordinator.onEar(session, EarState.NONE)
            val pause = effects.single()
            assertTrue(f.provider.execute(pause.target, pause.action, pause.volume, pause.id))
            observe(); assertTrue(coordinator.status().ownsPause)
            coordinator.onEar(session, EarState.BOTH)
            val play = effects.last(); assertEquals(MediaAction.PLAY, play.action)
            assertTrue(f.provider.execute(play.target, play.action, play.volume, play.id))
            assertEquals(1, f.raw.plays)
        } finally { f.provider.close() }
    }
    @Test fun caDuckReadbackSurvivesOwnSettingsNotificationAndRestoresOneStreamMusicDomain() {
        val f = Fixture(); f.route = route()
        val session = AutomationSession("pair", 1)
        val effects = mutableListOf<MediaEffect>()
        val coordinator = AirPodsAutomationCoordinator(object : MediaHost {
            override fun submit(effect: MediaEffect): Boolean { effects.add(effect); return true }
            override fun cancel(lease: Long) {}
            override fun cancelEffect(effect: MediaEffect) {}
        }, AutomationClock { 0 })
        var sequence = 0L
        fun observe() {
            val c = f.provider.read(pair)!!
            coordinator.onMedia(MediaSnapshot(session, ++sequence, c.target, c.playback, c.volume,
                true, true, true, observedVolumeEffect = c.observedVolumeEffect, foreignDuckActive = c.foreignDuckActive))
        }
        fun applyLast() {
            val effect = effects.last()
            assertTrue(f.provider.execute(effect.target, effect.action, effect.volume, effect.id)); observe()
        }
        try {
            val manager = f.context.getSystemService(AudioManager::class.java)
            manager.setStreamVolume(AudioManager.STREAM_MUSIC, manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC), 0)
            val initial = f.provider.read(pair)!!.volume!!.current
            coordinator.configure(AutomationConfig("pair", enabled = true, conversationEnabled = true,
                conversationDuck = true, volumePercent = 40, rampMillis = 0), 1)
            observe(); coordinator.onConversation(session, false); coordinator.onConversation(session, true)
            applyLast(); assertTrue(f.provider.read(pair)!!.volume!!.current < initial)
            // Android may persist and notify after setStreamVolume has returned.
            f.context.contentResolver.notifyChange(android.provider.Settings.System.getUriFor("volume_music"), null)
            org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idle()
            observe()
            coordinator.onConversation(session, false); applyLast()
            assertEquals(initial, f.provider.read(pair)!!.volume!!.current)
            assertEquals(0, f.raw.plays)
        } finally { f.provider.close() }
    }
    @Test fun settingsNotificationWithoutControlledApplicationCannotCreateVolumeReceipt() {
        val f = Fixture(); f.route = route()
        try {
            assertNull(f.provider.read(pair)!!.observedVolumeEffect)
            f.context.contentResolver.notifyChange(android.provider.Settings.System.CONTENT_URI, null)
            org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertNull(f.provider.read(pair)!!.observedVolumeEffect)
        } finally { f.provider.close() }
    }
    @Test fun observedManualVolumeDivergencePermanentlyRevokesEvenBeforeSettingsCallback() {
        val f = Fixture(); f.route = route()
        try {
            val target = f.provider.read(pair)!!.target
            assertTrue(f.provider.execute(target, MediaAction.SET_VOLUME, 1, 67))
            assertEquals(67L, f.provider.read(pair)!!.observedVolumeEffect)
            val manager = f.context.getSystemService(AudioManager::class.java)
            manager.setStreamVolume(AudioManager.STREAM_MUSIC, 2, 0)
            assertNull(f.provider.read(pair)!!.observedVolumeEffect)
            manager.setStreamVolume(AudioManager.STREAM_MUSIC, 1, 0)
            assertNull(f.provider.read(pair)!!.observedVolumeEffect)
            f.context.contentResolver.notifyChange(android.provider.Settings.System.CONTENT_URI, null)
            org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertNull(f.provider.read(pair)!!.observedVolumeEffect)
        } finally { f.provider.close() }
    }
    private class FakeBridge(private val candidate: MediaCandidate? = null) : LocalAirPodsMediaBridge, Closeable {
        var callback: (() -> Unit)? = null
        var closed = 0
        override fun read(pair: PairAddress): MediaCandidate? = candidate
        override fun observe(changed: () -> Unit): Closeable {
            callback = changed
            return Closeable { callback = null }
        }
        override fun execute(target: MediaTarget, action: MediaAction, value: Int?, effectId: Long?) = false
        override fun gesture(target: MediaTarget, action: AirPodsMediaGesture) = false
        override fun close() { closed++ }
    }
    @Test fun noServiceAndStaleProviderDestroyNeverDetachReplacement() {
        assertNull(PlaybackAirPodsMediaBridge.read(pair))
        val first = FakeBridge()
        val oldLease = PlaybackAirPodsMediaBridge.attach(first)
        val staleCallback = first.callback!!
        val second = FakeBridge()
        val lease = PlaybackAirPodsMediaBridge.attach(second)
        var changes = 0
        val observer = PlaybackAirPodsMediaBridge.observe { changes++ }
        try {
            staleCallback(); oldLease.close()
            assertEquals(0, changes)
            assertEquals(1, first.closed)
            assertEquals(0, second.closed)
            second.callback!!()
            assertEquals(1, changes)
        } finally { observer.close(); lease.close() }
        assertEquals(1, second.closed)
        assertNull(PlaybackAirPodsMediaBridge.read(pair))
    }
    @Test fun idleRetentionRequiresAttachedProviderAndCurrentPolicyLease() {
        val target = MediaTarget("fluidify", "session", 1, "pair-route", "account")
        fun bridge(value: MediaTarget) = FakeBridge(MediaCandidate(value, Playback.PAUSED,
            null, true, true, true, false))
        PlaybackAirPodsMediaBridge.retainAutomation(target)
        assertFalse(PlaybackAirPodsMediaBridge.keepsPlaybackAlive)
        val first = PlaybackAirPodsMediaBridge.attach(bridge(target))
        try {
            PlaybackAirPodsMediaBridge.read(pair)
            PlaybackAirPodsMediaBridge.retainAutomation(target)
            assertTrue(PlaybackAirPodsMediaBridge.keepsPlaybackAlive)
            PlaybackAirPodsMediaBridge.retainAutomation(null)
            assertFalse(PlaybackAirPodsMediaBridge.keepsPlaybackAlive)
            PlaybackAirPodsMediaBridge.retainAutomation(target)
            val newTarget = target.copy(sessionGeneration = 2)
            val second = PlaybackAirPodsMediaBridge.attach(bridge(newTarget))
            try {
                assertFalse("replacement cannot inherit old automation", PlaybackAirPodsMediaBridge.keepsPlaybackAlive)
                PlaybackAirPodsMediaBridge.retainAutomation(target)
                assertFalse("old policy cannot republish before new provider read", PlaybackAirPodsMediaBridge.keepsPlaybackAlive)
                PlaybackAirPodsMediaBridge.read(pair)
                PlaybackAirPodsMediaBridge.retainAutomation(target)
                assertFalse("old policy cannot republish after new provider read", PlaybackAirPodsMediaBridge.keepsPlaybackAlive)
                PlaybackAirPodsMediaBridge.retainAutomation(newTarget)
                first.close()
                assertTrue("stale detach cannot revoke new policy", PlaybackAirPodsMediaBridge.keepsPlaybackAlive)
            } finally { second.close() }
            assertFalse(PlaybackAirPodsMediaBridge.keepsPlaybackAlive)
        } finally { first.close() }
    }
    @Test fun manualTransportDuringAppliedDuckRestoresStreamWithoutAutomaticPlayback() {
        val commands: List<(Player) -> Unit> = listOf(
            { it.pause() }, { it.seekTo(0L) }, { it.seekToNext() }, { it.seekToPreviousMediaItem() },
        )
        for (command in commands) {
            val f = Fixture(); f.route = route()
            val manager = f.context.getSystemService(AudioManager::class.java)
            val baseline = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            manager.setStreamVolume(AudioManager.STREAM_MUSIC, baseline, 0)
            val session = AutomationSession("pair", 1)
            val effects = mutableListOf<MediaEffect>()
            val coordinator = AirPodsAutomationCoordinator(object : MediaHost {
                override fun submit(effect: MediaEffect): Boolean { effects.add(effect); return true }
                override fun cancel(lease: Long) {}
                override fun cancelEffect(effect: MediaEffect) {}
            }, AutomationClock { 0L })
            var sequence = 0L
            var previous: MediaCandidate? = null
            fun observe(): MediaCandidate {
                val c = f.provider.read(pair)!!
                coordinator.onMedia(MediaSnapshot(session, ++sequence, c.target, c.playback, c.volume,
                    c.permitted, true, c.routedToPair,
                    transportOverride = previous?.transportRevision?.let { it != c.transportRevision } == true,
                    volumeOverride = previous?.volumeRevision?.let { it != c.volumeRevision } == true,
                    observedPauseEffect = c.observedPauseEffect, observedVolumeEffect = c.observedVolumeEffect,
                    foreignDuckActive = c.foreignDuckActive))
                previous = c
                return c
            }
            fun applyLast() {
                val effect = effects.last()
                assertTrue(f.provider.execute(effect.target, effect.action, effect.volume, effect.id))
                observe()
            }
            try {
                coordinator.configure(AutomationConfig("pair", enabled = true, conversationEnabled = true,
                    conversationPause = false, conversationDuck = true, rampMillis = 0), 1)
                observe()
                coordinator.onConversation(session, true); applyLast()
                val ducked = observe()
                assertTrue(ducked.volume!!.current < baseline)
                command(f.provider.sessionPlayer)
                val after = observe()
                assertTrue(after.transportRevision > ducked.transportRevision)
                assertEquals(ducked.volumeRevision, after.volumeRevision)
                assertEquals(ducked.observedVolumeEffect, after.observedVolumeEffect)
                coordinator.onConversation(session, false); applyLast()
                assertEquals(listOf(MediaAction.SET_VOLUME, MediaAction.SET_VOLUME), effects.map { it.action })
                assertEquals(baseline, manager.getStreamVolume(AudioManager.STREAM_MUSIC))
                assertEquals(0, f.raw.plays)
                assertFalse(coordinator.status().volumeOwned)
                assertFalse(coordinator.status().rampActive)
            } finally { f.provider.close(); f.track.release() }
        }
    }

    @Test fun explicitSamePlayerVolumeStillRevokesStreamReceipt() {
        val f = Fixture(); f.route = route()
        try {
            val target = f.provider.read(pair)!!.target
            assertTrue(f.provider.execute(target, MediaAction.SET_VOLUME, 1, 91))
            val ducked = f.provider.read(pair)!!
            f.provider.sessionPlayer.volume = 1f // Same player volume, explicit user intent.
            val after = f.provider.read(pair)!!
            assertTrue(after.volumeRevision > ducked.volumeRevision)
            assertEquals(ducked.volume, after.volume)
            assertNull(after.observedVolumeEffect)
        } finally { f.provider.close(); f.track.release() }
    }

}
