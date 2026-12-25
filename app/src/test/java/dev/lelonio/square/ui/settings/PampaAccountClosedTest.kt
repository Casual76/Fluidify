// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.settings

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.ProviderInfo
import android.content.pm.Signature
import android.net.Uri
import android.os.Bundle
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.antigravity.fluidengine.account.AccountClientConfig
import dev.antigravity.fluidengine.account.AccountProtocol
import dev.antigravity.fluidengine.account.PampaAccount
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.rememberFluidUpdateController
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.lelonio.square.R
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.ui.MainViewModel
import dev.lelonio.square.ui.SquareAppPlayerTest
import dev.lelonio.square.ui.theme.SquareTheme
import java.util.concurrent.atomic.AtomicInteger
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowContentResolver

/**
 * The Pampa account in the settings, with Pampa Store absent, old, closed, open, and with somebody in (engine R39.4).
 *
 * The whole page over the engine's real client; the Store is a provider that answers what [Store.state] says.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = SquareApplication::class, qualifiers = "w400dp-h3000dp-mdpi",
    shadows = [SquareAppPlayerTest.NoStartup::class])
class PampaAccountClosedTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<SquareApplication>()
    private val store = Store()
    private val front = object : LifecycleOwner {
        override val lifecycle = LifecycleRegistry(this)
    }

    @Before fun nothingRemembered() {
        // The engine's copy on disk is one for the whole process.
        Class.forName("dev.antigravity.fluidengine.account.DataStoreAccountCache").getDeclaredField("instance")
            .apply { isAccessible = true }.set(null, null)
        app.getSharedPreferences("pampa_account_hint", Context.MODE_PRIVATE).edit().clear().commit()
        // And so is its client: one left by another class watches the Store from an application that is gone.
        PampaAccount::class.java.getDeclaredField("stopWatchingStore").apply { isAccessible = true }.set(PampaAccount, null)
        restart()
    }

    @After fun forget() = restart()

    /** A new process, as far as the engine's client goes. */
    private fun restart() = PampaAccount.configure(AccountClientConfig(devBuild = false))

    private fun word(id: Int) = app.getString(id)
    private fun shows(text: String) = compose.onAllNodesWithText(text, substring = true, useUnmergedTree = true)
        .fetchSemanticsNodes().isNotEmpty()
    private fun wait(what: String, until: () -> Boolean) {
        runCatching { compose.waitUntil(10_000, until) }.onFailure { throw AssertionError("never: $what", it) }
    }

    private val invite get() = word(R.string.component_account_sign_in)
    private val title get() = word(R.string.component_account)

    /** Every word the account has in the settings, whatever the state of the Store. */
    private fun assertNoAccount(what: String) {
        for (text in listOf(R.string.component_account, R.string.component_account_sign_in, R.string.component_account_store,
            R.string.component_account_update, R.string.component_account_unavailable)) {
            assertFalse("$what: «${word(text)}»", shows(word(text)))
        }
        assertTrue("$what: the rest of the page went too", shows(word(R.string.page_playback)) && shows(word(R.string.about)))
    }

    private fun open() {
        compose.runOnUiThread { front.lifecycle.currentState = Lifecycle.State.RESUMED }
        compose.setContent {
            val updates = rememberFluidUpdateController(updater = app.updater,
                currentVersion = dev.lelonio.square.update.FluidifyUpdates.currentVersion)
            val ground = rememberGlassBackdrop()
            SquareTheme(darkTheme = true, amoled = false, systemBars = false) {
                CompositionLocalProvider(dev.lelonio.square.update.LocalUpdateController provides updates,
                    LocalGlassBackdrop provides ground, LocalFluidMotionPolicy provides FluidMotionPolicy(0f),
                    LocalLifecycleOwner provides front) {
                    Box {
                        SettingsScreen(
                            state = MainViewModel.UiState.Ready("Fixture", emptyList()), webApi = MainViewModel.WebApiState(),
                            contentPadding = PaddingValues(0.dp), ground = ground, deviceName = "Phone",
                            onClientIdChange = {}, onConnectWebApi = {}, onDisconnectWebApi = {}, onLogOut = {},
                            onShowTutorial = {}, language = "", onLanguage = {}, showLocalFiles = false, onShowLocalFiles = {},
                            onBack = {}, onOpenAirPods = {},
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun awayAndBack() {
        compose.runOnUiThread { front.lifecycle.currentState = Lifecycle.State.STARTED }
        compose.waitForIdle()
        compose.runOnUiThread { front.lifecycle.currentState = Lifecycle.State.RESUMED }
    }

    @Test fun withNoStoreTheRowIsTheOneItAlwaysWas() {
        open()
        wait("the row that offers Pampa Store") { shows(word(R.string.component_account_store)) }
        assertFalse(shows(invite))
    }

    @Test fun aStoreFromBeforeTheAccountAsksToBeUpdated() {
        install(provider = false)
        open()
        wait("the row that asks for the update") { shows(word(R.string.component_account_update)) }
        assertFalse(shows(invite))
    }

    /** 1.9.1 answers, and does not know the word: as before. */
    @Test fun aStoreThatDoesNotSayStillInvites() {
        store.state = """{"signedIn":false}"""
        install()
        open()
        wait("the invitation") { shows(invite) }
        assertTrue(shows(title))
    }

    @Test fun closedThereIsNothingAndItComesBackWhenTheStoreOpens() {
        store.state = CLOSED
        install()
        open()
        wait("the page asking the Store") { store.asked.get() >= 2 }
        compose.waitForIdle()
        assertNoAccount("closed")

        // Opened while the app was behind it, and the Store's notice got lost: coming back is enough.
        store.state = OPEN
        awayAndBack()
        wait("the invitation, back") { shows(invite) }

        // And closed again the same way.
        store.state = CLOSED
        awayAndBack()
        wait("the invitation gone") { !shows(invite) }
        assertNoAccount("closed again")
    }

    @Test fun whoeverIsInStaysThereWithTheAccountClosed() {
        store.state = IN
        install()
        open()
        wait("the name") { shows("Ada Lovelace") }
        assertFalse(shows(invite))
    }

    /** Until the Store has answered nobody is invited: what it said last time may no longer be so. */
    @Test fun aStoreThatIsNotReadyInvitesNobodyYet() {
        store.state = """{"ok":false,"reason":"unavailable"}"""
        install()
        open()
        wait("the page asking the Store") { store.asked.get() >= 2 }
        compose.waitForIdle()
        assertNoAccount("not ready")
        store.state = OPEN
        awayAndBack()
        wait("the invitation") { shows(invite) }
        assertEquals(1, compose.onAllNodesWithText(invite, substring = true, useUnmergedTree = true).fetchSemanticsNodes().size)
    }

    @Suppress("DEPRECATION")
    private fun install(provider: Boolean = true) {
        val packages = shadowOf(app.packageManager)
        val key = arrayOf(Signature("cafe"))
        val info = ApplicationInfo().apply { packageName = STORE }
        packages.installPackage(PackageInfo().apply {
            packageName = STORE; versionName = "2.0.0"; applicationInfo = info; signatures = key
        })
        packages.getInternalMutablePackageInfo(app.packageName).signatures = key
        if (!provider) return
        val authority = STORE + AccountProtocol.AUTHORITY_SUFFIX
        packages.addOrUpdateProvider(ProviderInfo().apply {
            name = Store::class.java.name; packageName = STORE; this.authority = authority; applicationInfo = info
            metaData = Bundle().apply { putInt(AccountProtocol.META_HOST, 1) }
        })
        ShadowContentResolver.registerProviderInternal(authority, store)
    }

    private class Store : ContentProvider() {
        @Volatile var state = OPEN
        val asked = AtomicInteger()

        override fun onCreate() = true
        override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
            val answer = when (method) {
                AccountProtocol.METHOD_NEGOTIATE -> """{"protocol":1,"capabilities":["state"]}"""
                AccountProtocol.METHOD_STATE -> state.also { asked.incrementAndGet() }
                else -> return null
            }
            return Bundle().apply { putString(AccountProtocol.KEY_JSON, answer) }
        }
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, order: String?) = null
    }

    private companion object {
        const val STORE = "com.pampa.store"
        const val CLOSED = """{"signedIn":false,"accountOpen":false}"""
        const val OPEN = """{"signedIn":false,"accountOpen":true}"""
        const val IN = """{"signedIn":true,"accountId":"acc_1","displayName":"Ada Lovelace","accountOpen":false}"""
    }
}
