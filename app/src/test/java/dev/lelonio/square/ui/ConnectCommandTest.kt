// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui

import android.os.Looper
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import dev.lelonio.square.R
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.data.AccountLocalDataFixture
import dev.lelonio.square.data.ConnectCommandLease
import dev.lelonio.square.data.Gateway
import dev.lelonio.square.data.LikedTracks
import dev.lelonio.square.data.PathfinderKeys
import dev.lelonio.square.data.RemoteConnect
import dev.lelonio.square.data.RemoteQueue
import dev.lelonio.square.data.SpotifyNetworkPolicy
import dev.lelonio.square.playback.SpokenRequest
import dev.lelonio.square.testing.NativeAccount
import dev.lelonio.square.testing.SignedInApp
import dev.lelonio.square.testing.StillKeys
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = SquareApplication::class,
    shadows = [SignedInApp::class, NativeAccount::class, StillKeys::class, ConnectCommandTest.Commands::class])
class ConnectCommandTest {
    @Implements(RemoteConnect::class)
    class Commands {
        @Implementation fun isThisPhone(deviceId: String) = deviceId == "phone"
        @Implementation fun transferTo(deviceId: String, lease: ConnectCommandLease, stillCurrent: () -> Boolean): Boolean {
            transferredTo = deviceId
            return false
        }
        @Implementation fun setPlaying(deviceId: String, playing: Boolean, lease: ConnectCommandLease,
            stillCurrent: () -> Boolean) = false
        companion object { @Volatile var transferredTo: String? = null }
    }

    private val app: SquareApplication get() = ApplicationProvider.getApplicationContext()
    private val store = ViewModelStore()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var policy: AutoCloseable
    private lateinit var model: MainViewModel

    @Before fun prepare() {
        SpotifyNetworkPolicy.setManual(false)
        policy = SpotifyNetworkPolicy.bindNative(enter = { AutoCloseable {} }) {}
        val account = AccountLocalDataFixture()
        runBlocking { account.connect() }
        SignedInApp.account = account
        SignedInApp.likedTracks = LikedTracks(Gateway(PathfinderKeys(app)), account.accounts) { null }
        NativeAccount.connected = { true }
        Commands.transferredTo = null
        model = ViewModelProvider(store, ViewModelProvider.AndroidViewModelFactory(app))[MainViewModel::class.java]
        shadowOf(Looper.getMainLooper()).idle()
        ReflectionHelpers.getField<MutableStateFlow<Boolean>>(RemoteConnect, "_elsewhere").value = true
        ReflectionHelpers.getField<MutableStateFlow<RemoteConnect.Projection>>(RemoteConnect, "_projection").value =
            RemoteConnect.Projection(null, RemoteQueue(), SpotifyNetworkPolicy.capture(), elsewhere = true, activeDeviceId = "living-room")
    }

    @After fun close() {
        store.clear()
        scope.cancel()
        RemoteConnect.clear()
        policy.close()
    }

    private fun until(done: () -> Boolean) {
        val limit = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (!done()) {
            check(System.nanoTime() < limit) { "No command result: ${model.devices.value}" }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
    }

    @Test fun anUnavailableSpeakerEndsTheSpinnerWithAMessage() {
        model.transferPlayback("kitchen")
        until { Commands.transferredTo != null && model.devices.value.switchingTo == null }
        assertEquals("kitchen", Commands.transferredTo)
        assertEquals(app.words.getString(R.string.wf_i11_transfer_unconfirmed), model.devices.value.error)
        assertEquals("living-room", RemoteConnect.projection.value.activeDeviceId)
    }

    @Test fun anUnconfirmedReturnToThisPhoneAlsoSaysSo() {
        var answered = false
        scope.launch {
            val request = RemoteConnect.requests.first() as RemoteConnect.TransferRequest.HereConfirmed
            answered = request.done.complete(false)
        }
        model.transferPlayback("phone")
        until { answered && model.devices.value.switchingTo == null }
        assertEquals(app.words.getString(R.string.wf_i11_transfer_unconfirmed), model.devices.value.error)
        assertEquals("living-room", RemoteConnect.projection.value.activeDeviceId)
        // The acquisition timer expired. The same list of devices now reports this phone as active.
        ReflectionHelpers.getField<MutableStateFlow<RemoteConnect.Projection>>(RemoteConnect, "_projection").value =
            RemoteConnect.Projection(null, RemoteQueue(), SpotifyNetworkPolicy.capture(), activeDeviceId = "phone")
        until { model.devices.value.error == null }
    }

    @Test fun aNegativeReceiptCannotContradictTheAlreadyActiveDevice() {
        model.transferPlayback("living-room")
        until { Commands.transferredTo != null && model.devices.value.switchingTo == null }
        assertNull(model.devices.value.error)
    }

    /** A title asked for by voice and still being looked for: the pause came later, wherever the music is, and it counts. */
    @Test fun aPauseForTheSpeakerWinsOverATitleStillBeingLookedFor() {
        val spoken = SpokenRequest()
        model.setRemotePlaying("living-room", true)
        assertTrue("a Play is what the words asked for too", spoken.stands)
        model.setRemotePlaying("living-room", false)
        assertFalse(spoken.stands)
    }

    @Test fun aRefusedPauseIsSaidOnThePhone() {
        var notice: String? = null
        scope.launch { notice = AppNotices.stream.first().text }
        model.setRemotePlaying("living-room", false)
        until { notice != null }
        assertEquals(app.words.getString(R.string.wf_i11_command_unconfirmed), notice)
    }
}
