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
import androidx.lifecycle.ViewModel

/** Retains the result callback when the activity is recreated under an open Auth Tab. */
internal class SpotifyLoginBrowser : ViewModel() {
    private var onTabDismiss: (() -> Unit)? = null

    fun onTabResult(result: AuthTabIntent.AuthResult) {
        val dismiss = onTabDismiss
        onTabDismiss = null
        if (result.resultCode == AuthTabIntent.RESULT_CANCELED) dismiss?.invoke()
    }

    /** Opens the chosen browser and returns the scheme it will close on, if supported. */
    fun open(activity: Activity, launcher: ActivityResultLauncher<Intent>, url: Uri, onDismiss: () -> Unit): String? {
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
        // A replaced sign-in can still have an outstanding browser result.
        // Keep it tied to its own receiver until Android delivers it.
        if (onTabDismiss == null && provider != null && CustomTabsClient.isAuthTabSupported(activity, provider)) {
            val scheme = returnScheme(activity.packageName)
            val tab = AuthTabIntent.Builder().build().apply { intent.setPackage(provider) }
            onTabDismiss = onDismiss
            try {
                tab.launch(launcher, url, scheme)
                return scheme
            } catch (error: Exception) {
                onTabDismiss = null
                if (error !is ActivityNotFoundException) throw error
                // A browser can be removed or updated after capability discovery.
            }
        }
        val tab = CustomTabsIntent.Builder()
            .setSendToExternalDefaultHandlerEnabled(false)
            .build()
        for (browser in (listOfNotNull(provider) + browsers).distinct()) {
            try {
                tab.intent.setPackage(browser)
                tab.launchUrl(activity, url)
                return null
            } catch (_: ActivityNotFoundException) {
                // Try another browser if the selected package is no longer available.
            }
        }
        throw ActivityNotFoundException()
    }

    companion object {
        fun returnScheme(packageName: String): String = "$packageName.oauth"
    }
}
