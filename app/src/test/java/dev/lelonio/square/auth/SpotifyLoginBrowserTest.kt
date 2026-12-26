package dev.lelonio.square.auth

import android.app.Activity
import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Bundle
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.browser.auth.AuthTabIntent
import androidx.browser.customtabs.CustomTabsService
import androidx.core.app.ActivityOptionsCompat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SpotifyLoginBrowserTest {
    @Test fun onlyRenewalAsksForConsentAgainAndKeepsTheSamePkceRequest() {
        fun request(showDialog: Boolean) = SpotifyOAuth.authorizationUri(
            SpotifyOAuth.CLIENT_ID, listOf("streaming", "user-read-private"), SpotifyOAuth.REDIRECT_URI,
            "challenge", "state", showDialog,
        )
        val normal = request(false)
        val renewal = request(true)
        assertNull(normal.getQueryParameter("show_dialog"))
        assertEquals(listOf("true"), renewal.getQueryParameters("show_dialog"))
        assertEquals(normal.queryParameterNames + "show_dialog", renewal.queryParameterNames)
        normal.queryParameterNames.forEach { name ->
            assertEquals(normal.getQueryParameters(name), renewal.getQueryParameters(name))
        }
    }

    @Test fun triesTheNextBrowserIfTheFirstIsUnavailable() {
        val activity = Robolectric.buildActivity(BrowserActivity::class.java).setup().get()
        val browsers = listOf("test.first.browser", "test.second.browser")
        browsers.forEach { addBrowser(activity, it) }
        val authTab = RecordingLauncher()
        val scheme = SpotifyLoginBrowser().open(activity, authTab, url) {
            error("The browser fallback must not receive Auth Tab results")
        }
        assertNull(scheme)
        assertEquals(0, authTab.launches.size)
        assertEquals(browsers, activity.attempts.map { it.`package` })
        assertEquals(url, activity.attempts.last().data)
    }

    @Test fun onlyCancellationNotifiesTheAttemptThatLaunchedTheAuthTab() {
        val activity = Robolectric.buildActivity(BrowserActivity::class.java).setup().get()
        val providerPackage = "test.auth.browser"
        addBrowser(activity, providerPackage)
        val packages = shadowOf(activity.packageManager)
        val action = CustomTabsService.ACTION_CUSTOM_TABS_CONNECTION
        val service = ResolveInfo().apply {
            serviceInfo = ServiceInfo().apply {
                packageName = providerPackage
                name = "$providerPackage.TabsService"
            }
            filter = IntentFilter(action).apply { addCategory(CustomTabsService.CATEGORY_AUTH_TAB) }
        }
        packages.addResolveInfoForIntent(Intent(action).setPackage(providerPackage), service)
        packages.addResolveInfoForIntent(Intent(action), service)

        val browser = SpotifyLoginBrowser()
        val authTab = RecordingLauncher()
        val dismissed = mutableListOf<Int>()
        val expectedScheme = SpotifyLoginBrowser.returnScheme(activity.packageName)
        assertEquals(expectedScheme, browser.open(activity, authTab, url) { dismissed += 1 })
        browser.onTabResult(AuthTabIntent.RESULT_OK)
        assertEquals(expectedScheme, browser.open(activity, authTab, url) { dismissed += 2 })
        browser.onTabResult(AuthTabIntent.RESULT_CANCELED)
        assertEquals(listOf(2), dismissed)
        assertEquals(listOf(url, url), authTab.launches.map { it.data })
        assertEquals(listOf(providerPackage, providerPackage), authTab.launches.map { it.`package` })
        assertEquals(0, activity.attempts.size)
    }

    private val url = Uri.parse("https://accounts.spotify.com/authorize")

    private fun addBrowser(activity: Activity, browser: String) {
        val probe = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.example.com"))
            .addCategory(Intent.CATEGORY_BROWSABLE)
        shadowOf(activity.packageManager).addResolveInfoForIntent(probe, ResolveInfo().apply {
            activityInfo = ActivityInfo().apply {
                packageName = browser
                name = "$browser.BrowserActivity"
            }
            filter = IntentFilter(Intent.ACTION_VIEW).apply {
                addCategory(Intent.CATEGORY_DEFAULT)
                addCategory(Intent.CATEGORY_BROWSABLE)
                addDataScheme("https")
            }
        })
    }

    class BrowserActivity : Activity() {
        val attempts = mutableListOf<Intent>()

        override fun startActivity(intent: Intent, options: Bundle?) {
            attempts += Intent(intent)
            if (attempts.size == 1) throw ActivityNotFoundException()
        }
    }

    private class RecordingLauncher : ActivityResultLauncher<Intent>() {
        val launches = mutableListOf<Intent>()
        override val contract = ActivityResultContracts.StartActivityForResult()
        override fun launch(input: Intent, options: ActivityOptionsCompat?) {
            launches += Intent(input)
        }
        override fun unregister() = Unit
    }
}
