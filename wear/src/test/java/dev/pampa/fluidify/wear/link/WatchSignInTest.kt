// SPDX-License-Identifier: GPL-3.0-or-later
package dev.pampa.fluidify.wear.link

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.google.android.gms.wearable.Node
import dev.pampa.fluidify.wear.WearApp
import dev.pampa.fluidify.wear.downloads.WatchDownloadAuthority
import dev.pampa.fluidify.wear.protocol.AccountState
import dev.pampa.fluidify.wear.protocol.AuthErrors
import dev.pampa.fluidify.wear.protocol.AuthGrant
import dev.pampa.fluidify.wear.protocol.AuthReason
import dev.pampa.fluidify.wear.protocol.AuthRequest
import dev.pampa.fluidify.wear.protocol.WearCodec
import dev.pampa.fluidify.wear.protocol.WearPaths
import dev.pampa.fluidify.wear.standalone.AuthState
import dev.pampa.fluidify.wear.standalone.Route
import dev.pampa.fluidify.wear.standalone.Standalone
import dev.pampa.fluidify.wear.testing.NativeBridgeShadow
import dev.pampa.fluidify.wear.testing.QuietFileObserverShadow
import java.io.File
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities
import org.robolectric.util.ReflectionHelpers

/** Real account publication, request correlation and engine lifecycle. Synthetic phone and native handshake. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = WearApp::class, shadows = [NativeBridgeShadow::class, QuietFileObserverShadow::class])
class WatchSignInTest {
    private val app get() = ApplicationProvider.getApplicationContext<WearApp>()
    private val account = AccountState(true, "synthetic", 100, "session", WatchDownloadAuthority.namespace("synthetic"))
    private val phone = object : Node {
        override fun getId() = "phone"
        override fun getDisplayName() = "Phone"
        override fun isNearby() = true
    }
    private val asked = mutableListOf<AuthRequest>()
    private var answer: (AuthRequest) -> AuthGrant? = { null }
    private fun grant(request: AuthRequest) = AuthGrant(request.id, true, "synthetic-access", "client",
        account.username, System.currentTimeMillis() + 60_000, accountSession = request.accountSession)

    @Before fun prepare() {
        NativeBridgeShadow.reset()
        val manager = app.getSystemService(ConnectivityManager::class.java)
        val network = ShadowNetworkCapabilities.newInstance()
        shadowOf(network).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        shadowOf(network).addTransportType(NetworkCapabilities.TRANSPORT_BLUETOOTH)
        shadowOf(manager).setNetworkCapabilities(manager.allNetworks.first(), network)
        lateinit var link: PhoneLink
        link = PhoneLink(app, app.scope, WatchState(app), ArtStore(app),
            connectedNodes = { listOf(phone) }, capabilityNodes = { setOf(phone) },
            sendMessage = { _, path, bytes ->
                if (path == WearPaths.AUTH_REQUEST) {
                    val request = WearCodec.decode(AuthRequest.serializer(), bytes)
                    asked += request
                    answer(request)?.let(link::onAuthGrant)
                }
            })
        ReflectionHelpers.setField(app, "link\$delegate", lazyOf(link))
        ReflectionHelpers.setField(app, "standalone\$delegate", lazyOf(Standalone(app, link)))
        NativeBridgeShadow.onStart = { token, directory ->
            check(token == "synthetic-access")
            File(directory, "reusable/credentials.json").apply { parentFile!!.mkdirs() }
                .writeText("""{"auth_type":1,"username":"synthetic","auth_data":"AQ=="}""")
        }
    }

    @After fun reset() = NativeBridgeShadow.reset()

    private fun settle(until: () -> Boolean) {
        repeat(300) {
            shadowOf(Looper.getMainLooper()).idle()
            if (until()) return
            Thread.sleep(10)
        }
        assertTrue("watch did not settle", until())
    }

    @Test fun theSameSessionPublishedAfterRenewalStartsOnceWithoutPlayingOrTransferring() {
        answer = { AuthGrant(it.id, false, error = AuthErrors.UNAVAILABLE, accountSession = it.accountSession) }
        app.onPhoneAccount(account)
        settle { asked.size == 1 }
        assertFalse(app.standalone.auth.hasCredential)
        assertEquals(0, NativeBridgeShadow.starts)
        answer = ::grant
        app.onPhoneAccount(account.copy(changedAtEpochMs = 101))
        settle { NativeBridgeShadow.shutdowns == 1 && app.standalone.network.route.value == Route.NONE }
        assertEquals(AuthState.SIGNED_IN, app.standalone.auth.state.value)
        assertTrue(asked.all { it.reason == AuthReason.FIRST_LOGIN && it.accountSession == account.localDataSession })
        app.onPhoneAccount(account.copy(changedAtEpochMs = 102))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(2, asked.size)
        assertEquals(1, NativeBridgeShadow.starts)
        assertTrue(NativeBridgeShadow.loads.isEmpty())
    }

    @Test fun neitherAnUnrelatedGrantNorALateAnswerAfterLogoutStartsTheEngine() {
        answer = { grant(it).copy(username = "different") }
        app.onPhoneAccount(account)
        settle { asked.size == 1 }
        answer = { null }
        app.onPhoneAccount(account.copy(changedAtEpochMs = 101))
        settle { asked.size == 2 }
        app.onPhoneAccount(AccountState(false, changedAtEpochMs = 102))
        app.link.onAuthGrant(grant(asked.last()))
        settle { app.standalone.auth.state.value == AuthState.SIGNED_OUT }
        assertFalse(app.standalone.auth.hasCredential)
        assertEquals(0, NativeBridgeShadow.starts)
        assertTrue(NativeBridgeShadow.loads.isEmpty())
    }

    @Test fun logoutWhileWaitingForTheRadioRejectsAnAlreadyReceivedGrant() {
        val manager = shadowOf(app.getSystemService(ConnectivityManager::class.java))
        manager.clearAllNetworks()
        val before = manager.networkCallbacks.toSet()
        answer = ::grant
        app.onPhoneAccount(account)
        settle { asked.size == 1 && manager.networkCallbacks.any { it !in before } }
        app.onPhoneAccount(AccountState(false, changedAtEpochMs = 102))
        val route = org.robolectric.shadows.ShadowNetwork.newInstance(999)
        val internet = ShadowNetworkCapabilities.newInstance()
        shadowOf(internet).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        shadowOf(internet).addTransportType(NetworkCapabilities.TRANSPORT_BLUETOOTH)
        manager.networkCallbacks.toList().filterNot { it in before }.forEach { it.onCapabilitiesChanged(route, internet) }
        settle { app.standalone.auth.state.value == AuthState.SIGNED_OUT }
        assertEquals(0, NativeBridgeShadow.starts)
        assertFalse(app.standalone.auth.hasCredential)
    }
}
