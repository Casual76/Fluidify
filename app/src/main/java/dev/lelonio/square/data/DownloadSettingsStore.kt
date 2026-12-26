package dev.lelonio.square.data

import android.content.Context
import androidx.annotation.StringRes
import dev.lelonio.square.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * What a download should be, and when one is allowed to happen.
 *
 * Separate from [QualityStore] on purpose. Streaming quality is a running
 * negotiation with the connection — [Quality.Auto] moves it up and down as the
 * link changes — and a download is the opposite: it happens once, it is kept,
 * and dropping it to 96 kbps because the Wi-Fi was briefly poor would leave a
 * bad copy on the phone for good. So there is no Auto here.
 */
enum class DownloadQuality(
    val key: String,
    @StringRes val label: Int,
    val kbps: Int,
) {
    High("high", R.string.quality_high, 320),
    Medium("medium", R.string.quality_medium, 160),
    Low("low", R.string.quality_low, 96),
    ;

    companion object {
        fun from(key: String?): DownloadQuality =
            entries.firstOrNull { it.key == key } ?: High
    }
}

class DownloadSettingsStore(
    context: Context,
    private val accounts: AccountLocalDataCoordinator,
    private val onOfflineChanged: (Boolean) -> Unit = {},
) {

    private val prefs = context.applicationContext
        .getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    private fun saved(key: String) = runCatching { prefs.all[key] }.getOrNull()
    private val _quality = MutableStateFlow(DownloadQuality.from(saved(KEY_QUALITY) as? String))

    /** Defaults to the best available: a download is kept, so it may as well be good. */
    val quality: StateFlow<DownloadQuality> = _quality.asStateFlow()

    fun setQuality(value: DownloadQuality) {
        if (value == _quality.value) return
        _quality.value = value
        prefs.edit().putString(KEY_QUALITY, value.key).apply()
    }

    private val _wifiOnly = MutableStateFlow(saved(KEY_WIFI_ONLY) as? Boolean ?: true)

    /**
     * On by default.
     *
     * A playlist is hundreds of megabytes, and the tap that starts it looks
     * exactly like every other tap in the app. Someone who means to download on
     * mobile data can say so; someone who does not should not find out from
     * their bill.
     */
    val wifiOnly: StateFlow<Boolean> = _wifiOnly.asStateFlow()

    fun setWifiOnly(value: Boolean) {
        if (value == _wifiOnly.value) return
        _wifiOnly.value = value
        prefs.edit().putBoolean(KEY_WIFI_ONLY, value).apply()
    }

    private val _likedSongs = MutableStateFlow(false)
    private val _likedChoice = MutableStateFlow<Boolean?>(null)
    /** Missing or unreadable is neither a request to download nor permission to delete. */
    internal val likedChoice = _likedChoice.asStateFlow()

    private fun publishLiked(choice: Boolean?) {
        _likedSongs.value = choice == true
        _likedChoice.value = choice
    }

    /** Whether the whole of Liked Songs is kept offline, and kept in step. */
    val downloadLikedSongs: StateFlow<Boolean> = _likedSongs.asStateFlow()

    init {
        accounts.observe { access ->
            // The global legacy preference proves neither ownership nor new-account consent.
            publishLiked(access?.takeIf(accounts::isCurrent)?.let { saved(likedKey(it)) as? Boolean })
        }
    }

    fun setDownloadLikedSongs(value: Boolean) {
        accounts.capture()?.let { setLiked(it, value) }
    }

    internal fun setLiked(access: AccountLocalDataCoordinator.Access, value: Boolean, beforePublish: () -> Unit = {}) {
        accounts.use(access) {
            check(prefs.edit().putBoolean(likedKey(access), value).commit()) {
                "Could not persist account download consent"
            }
            try { beforePublish() } finally { if (accounts.isCurrent(access)) publishLiked(value) }
        }
    }

    /**
     * What 2.0 was told, before the accounts were told apart, is worth for [access]: it is being given the downloads
     * of then. Once, and for one account: the next one in starts from no. A choice made since is not touched. True
     * when Liked Songs are kept offline for it.
     */
    internal fun adoptOldConsent(access: AccountLocalDataCoordinator.Access): Boolean = accounts.use(access) {
        val old = saved(KEY_LIKED) as? Boolean
        if (old != null) {
            val edit = prefs.edit().remove(KEY_LIKED)
            if (old && !prefs.contains(likedKey(access))) edit.putBoolean(likedKey(access), true)
            // On a full disk it holds for now, and is looked at again at the next start.
            if (!edit.commit()) android.util.Log.w("DownloadSettings", "the consent of 2.0 was not written")
            publishLiked(saved(likedKey(access)) as? Boolean)
        }
        _likedSongs.value
    }

    private fun likedKey(access: AccountLocalDataCoordinator.Access) = "$KEY_LIKED:v2:${access.namespace}"

    // Independent of square_downloads. Remember an existing manual block on the first upgrade too.
    private val guard = context.applicationContext.getSharedPreferences("manual_offline_guard", Context.MODE_PRIVATE)
    private val _offline = MutableStateFlow(saved(KEY_OFFLINE)?.let { it != false } == true || guard.all[KEY_OFFLINE] == true)

    /**
     * The listener's own switch, which beats anything the app works out for
     * itself. Persisted, so a phone put into offline mode is still in it after
     * a restart — the alternative is an app that quietly starts streaming again
     * on mobile data overnight.
     */
    val offlineMode: StateFlow<Boolean> = _offline.asStateFlow()

    init {
        // Admission must see the persisted switch before any collector is scheduled.
        dev.lelonio.square.data.SpotifyNetworkPolicy.setManual(_offline.value)
        dev.lelonio.square.playback.OfflineMode.setManual(_offline.value)
        if (_offline.value && !guard.contains(KEY_OFFLINE)) guard.edit().putBoolean(KEY_OFFLINE, true).commit()
    }

    @Synchronized fun setOfflineMode(value: Boolean) {
        if (value == _offline.value) return
        dev.lelonio.square.data.SpotifyNetworkPolicy.setManual(value)
        dev.lelonio.square.playback.OfflineMode.setManual(value)
        _offline.value = value
        if (value) guard.edit().putBoolean(KEY_OFFLINE, true).commit()
        if (prefs.edit().putBoolean(KEY_OFFLINE, value).commit() && !value) guard.edit().remove(KEY_OFFLINE).commit()
        onOfflineChanged(value)
    }

    private companion object {
        const val FILE_NAME = "square_downloads"
        const val KEY_QUALITY = "quality"
        const val KEY_WIFI_ONLY = "wifi_only"
        const val KEY_LIKED = "liked_songs"
        const val KEY_OFFLINE = "offline_mode"
    }
}
