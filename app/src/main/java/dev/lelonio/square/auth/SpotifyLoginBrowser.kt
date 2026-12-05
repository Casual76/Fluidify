package dev.lelonio.square.auth

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.result.ActivityResultLauncher
import androidx.browser.auth.AuthTabIntent
import androidx.browser.customtabs.CustomTabsClient
import androidx.browser.customtabs.CustomTabsIntent

internal object SpotifyLoginBrowser {
    fun returnScheme(packageName: String): String = "$packageName.oauth"

    /** Opens the chosen browser and returns the scheme it will close on, if supported. */
    fun open(activity: Activity, launcher: ActivityResultLauncher<Intent>, url: Uri): String? {
        val probe = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.example.com"))
            .addCategory(Intent.CATEGORY_BROWSABLE)
        val pm = activity.packageManager
        val defaultBrowser = pm.resolveActivity(probe, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
        val browsers = pm.queryIntentActivities(probe, PackageManager.MATCH_DEFAULT_ONLY or PackageManager.GET_RESOLVED_FILTER)
            .filter { it.filter?.countDataAuthorities() == 0 }
            .map { it.activityInfo.packageName }
            .distinct()
            .sortedBy { it != defaultBrowser }
        val provider = CustomTabsClient.getPackageName(activity, browsers, true)
        if (provider != null && CustomTabsClient.isAuthTabSupported(activity, provider)) {
            val scheme = returnScheme(activity.packageName)
            val tab = AuthTabIntent.Builder().build().apply { intent.setPackage(provider) }
            try {
                tab.launch(launcher, url, scheme)
                return scheme
            } catch (_: ActivityNotFoundException) {
                // A browser can be removed or updated after capability discovery.
            }
        }
        val browser = provider ?: browsers.firstOrNull() ?: throw ActivityNotFoundException()
        CustomTabsIntent.Builder()
            .setSendToExternalDefaultHandlerEnabled(false)
            .build().apply { intent.setPackage(browser) }.launchUrl(activity, url)
        return null
    }
}
