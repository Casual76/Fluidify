package dev.lelonio.square.auth

import android.app.Activity
import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import android.net.Uri
import android.os.Bundle
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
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
    @Test fun triesTheNextBrowserIfTheFirstIsUnavailable() {
        val activity = Robolectric.buildActivity(BrowserActivity::class.java).setup().get()
        val probe = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.example.com"))
            .addCategory(Intent.CATEGORY_BROWSABLE)
        val packages = shadowOf(activity.packageManager)
        val browsers = listOf("test.first.browser", "test.second.browser")
        for (browser in browsers) {
            packages.addResolveInfoForIntent(probe, ResolveInfo().apply {
                activityInfo = ActivityInfo().apply {
                    packageName = browser
                    name = "$browser.BrowserActivity"
                }
                isDefault = true
                filter = IntentFilter(Intent.ACTION_VIEW).apply {
                    addCategory(Intent.CATEGORY_DEFAULT)
                    addCategory(Intent.CATEGORY_BROWSABLE)
                    addDataScheme("https")
                }
            })
        }
        val url = Uri.parse("https://accounts.spotify.com/authorize")
        val scheme = SpotifyLoginBrowser().open(activity, unsupportedAuthTab, url) {
            error("The browser fallback must not receive Auth Tab results")
        }
        assertNull(scheme)
        assertEquals(browsers, activity.attempts.map { it.`package` })
        assertEquals(url, activity.attempts.last().data)
    }

    class BrowserActivity : Activity() {
        val attempts = mutableListOf<Intent>()

        override fun startActivity(intent: Intent, options: Bundle?) {
            attempts += Intent(intent)
            if (attempts.size == 1) throw ActivityNotFoundException()
        }
    }

    private val unsupportedAuthTab = object : ActivityResultLauncher<Intent>() {
        override val contract = ActivityResultContracts.StartActivityForResult()
        override fun launch(input: Intent, options: ActivityOptionsCompat?) =
            error("These browsers do not advertise Auth Tab")
        override fun unregister() = Unit
    }
}
