package dev.lelonio.square.data

import android.content.Context
import dev.antigravity.fluidengine.foundation.UpdateChannel
import dev.lelonio.square.update.updateChannelOf
import dev.lelonio.square.update.word
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Light, dark, or whatever the phone is doing.
 *
 * Stored by its [key] rather than by ordinal, so reordering this enum — or
 * dropping a value — cannot silently turn somebody's setting into a different
 * one.
 */
enum class AppThemeMode(val key: String) {
    System("system"),
    Light("light"),
    Dark("dark"),

    /**
     * Dark, with the page floor at true black.
     *
     * Not a fourth palette but the dark one standing on nothing: on an OLED panel a black pixel is
     * an *unlit* pixel, so the page stops being a very dark grey and starts being the edge of the
     * screen. Everything glass keeps working, and keeps working better — a translucent film reads
     * more clearly against black than against near-black, which is the whole trick.
     */
    Amoled("amoled"),
}

/**
 * Small UI choices that should survive the screen being left.
 *
 * Kept as strings rather than as an enum so this module does not have to know
 * about the screens that use it, and so a value written by an older version that
 * no longer exists reads back as "not set" instead of crashing.
 */
class PreferencesStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    /** How one page's tracks are ordered, and which way round (L11). */
    data class TrackOrder(val sort: String? = null, val descending: Boolean = false) {
        /** Spotify's own order, forwards: nothing worth remembering. */
        val isSpotifyOrder: Boolean get() = (sort == null || sort == ORIGINAL_ORDER) && !descending
    }

    private val _trackOrders = MutableStateFlow(readTrackOrders())

    /**
     * Each playlist, album or artist page's own order, by its address (L11,
     * from Square d188e86a by Lelonio).
     *
     * It used to be one order for every page, so sorting one playlist by date
     * re-sorted the next one opened. A page with no entry here starts as
     * [unsortedOrder] says. At most [MAX_TRACK_ORDERS] pages are remembered,
     * the ones sorted most recently.
     */
    val trackOrders: StateFlow<Map<String, TrackOrder>> = _trackOrders.asStateFlow()

    /**
     * What a page never sorted starts with: Spotify's order (Alessio's open
     * question; the single order of the versions before is kept, unused, in
     * [KEY_LEGACY_TRACK_ORDER], so the other answer is this one function).
     */
    fun unsortedOrder(): TrackOrder = TrackOrder()

    fun setTrackSort(uri: String, value: String) =
        remember(uri, (_trackOrders.value[uri] ?: TrackOrder()).copy(sort = value))

    fun setTrackSortDescending(uri: String, value: Boolean) =
        remember(uri, (_trackOrders.value[uri] ?: TrackOrder()).copy(descending = value))

    /**
     * Writes one page's order. Spotify's order forwards is the same as no
     * entry, so it removes the entry instead; past [MAX_TRACK_ORDERS] pages the
     * one sorted longest ago is forgotten.
     */
    private fun remember(uri: String, order: TrackOrder) {
        val recent = trackOrderPages().filterNot { it == uri }
        val edit = prefs.edit()
        val kept: List<String>
        if (order.isSpotifyOrder) {
            kept = recent
            _trackOrders.value = _trackOrders.value - uri
            edit.remove(KEY_TRACK_ORDER + uri).remove(KEY_TRACK_DIRECTION + uri)
        } else {
            kept = (listOf(uri) + recent).take(MAX_TRACK_ORDERS)
            val dropped = recent.drop(MAX_TRACK_ORDERS - 1)
            _trackOrders.value = _trackOrders.value - dropped.toSet() + (uri to order)
            dropped.forEach { edit.remove(KEY_TRACK_ORDER + it).remove(KEY_TRACK_DIRECTION + it) }
            edit.putString(KEY_TRACK_ORDER + uri, order.sort ?: ORIGINAL_ORDER)
                .putBoolean(KEY_TRACK_DIRECTION + uri, order.descending)
        }
        edit.putString(KEY_TRACK_ORDER_PAGES, kept.joinToString("\n")).apply()
    }

    /** The pages with an order, most recently sorted first. */
    private fun trackOrderPages(): List<String> =
        prefs.getString(KEY_TRACK_ORDER_PAGES, null).orEmpty().split('\n').filter { it.isNotBlank() }

    private fun readTrackOrders(): Map<String, TrackOrder> {
        // Once: the single order of the versions before belongs to no page.
        // Moved aside rather than lost, so [unsortedOrder] can still use it.
        if (prefs.contains(KEY_TRACK_SORT_OLD) || prefs.contains(KEY_TRACK_DESC_OLD)) {
            val old = runCatching { prefs.getString(KEY_TRACK_SORT_OLD, null) }.getOrNull()
            val oldDescending = runCatching { prefs.getBoolean(KEY_TRACK_DESC_OLD, false) }.getOrDefault(false)
            prefs.edit()
                .apply { if (old != null) putString(KEY_LEGACY_TRACK_ORDER, "$old,$oldDescending") }
                .remove(KEY_TRACK_SORT_OLD).remove(KEY_TRACK_DESC_OLD)
                .apply()
        }
        val known = prefs.all.keys.filter { it.startsWith(KEY_TRACK_ORDER) }.map { it.removePrefix(KEY_TRACK_ORDER) }
        val listed = trackOrderPages()
        // Written before the list existed (the first L11 build): last in the list.
        val pages = (listed + known.filterNot { it in listed }).take(MAX_TRACK_ORDERS)
        return pages.associateWith { uri ->
            TrackOrder(
                sort = runCatching { prefs.getString(KEY_TRACK_ORDER + uri, null) }.getOrNull(),
                descending = runCatching { prefs.getBoolean(KEY_TRACK_DIRECTION + uri, false) }
                    .getOrDefault(false),
            )
        }.filterValues { !it.isSpotifyOrder }
    }

    /**
     * This phone's Connect id, made once and kept for good.
     *
     * A uuid rather than anything drawn from the hardware: it identifies an
     * install to one account's device list and nothing else, and there is no
     * reason for it to survive the app being removed.
     */
    fun deviceId(): String = prefs.getString(KEY_DEVICE_ID, null) ?: run {
        val id = java.util.UUID.randomUUID().toString()
        prefs.edit().putString(KEY_DEVICE_ID, id).apply()
        id
    }

    private val _onboarded = MutableStateFlow(prefs.getBoolean(KEY_ONBOARDED, false))

    /**
     * Whether the welcome tutorial has been finished at least once.
     *
     * Kept apart from "is the app configured": the setup can be undone later —
     * logging out, unlinking the Web API application — and re-running the whole
     * tutorial at that point would be answering a question nobody asked. The
     * tutorial stays reachable from the settings instead.
     */
    val onboarded: StateFlow<Boolean> = _onboarded.asStateFlow()

    fun setOnboarded(value: Boolean) {
        _onboarded.value = value
        prefs.edit().putBoolean(KEY_ONBOARDED, value).apply()
    }

    /**
     * Whether the player was open when the app was last left.
     *
     * Read straight rather than as a flow: the answer decides what the *first*
     * composed frame is, so it has to be available before anything is drawn. A
     * value that arrives a moment later is what produced the flash of the home
     * page this replaced.
     */
    fun playerWasOpen(): Boolean = prefs.getBoolean(KEY_PLAYER_OPEN, false)

    fun setPlayerOpen(value: Boolean) {
        prefs.edit().putBoolean(KEY_PLAYER_OPEN, value).apply()
    }

    /**
     * Which size the now-playing panel was left at on a wide window: 0 beside
     * the page, 1 the height of it, 2 with the words and the queue opened out.
     *
     * A layout choice rather than a place you went, so it is kept the way the
     * player's own openness is — read straight, for the first frame.
     */
    fun panelReach(): Int = prefs.getInt(KEY_PANEL_REACH, 0)

    fun setPanelReach(value: Int) {
        prefs.edit().putInt(KEY_PANEL_REACH, value).apply()
    }

    private val _canvasEnabled = MutableStateFlow(prefs.getBoolean(KEY_CANVAS, true))

    /**
     * Whether a track's Canvas is fetched and shown behind the player.
     *
     * On by default — it is the one thing the player has that a list of songs
     * does not. Off is for data, for battery, and for anyone who would rather
     * look at the cover.
     */
    val canvasEnabled: StateFlow<Boolean> = _canvasEnabled.asStateFlow()

    fun setCanvasEnabled(value: Boolean) {
        _canvasEnabled.value = value
        prefs.edit().putBoolean(KEY_CANVAS, value).apply()
    }

    private val _keepPlayerScreenOn = MutableStateFlow(prefs.getBoolean(KEY_PLAYER_SCREEN_ON, false))

    /** Opt-in only; fullscreen also requires actual playback and foreground. */
    val keepPlayerScreenOn: StateFlow<Boolean> = _keepPlayerScreenOn.asStateFlow()

    fun setKeepPlayerScreenOn(value: Boolean) {
        _keepPlayerScreenOn.value = value
        prefs.edit().putBoolean(KEY_PLAYER_SCREEN_ON, value).apply()
    }

    private val _keepPlayingOnClose = MutableStateFlow(prefs.getBoolean(KEY_KEEP_PLAYING, false))

    /**
     * Whether the music survives the app being swiped out of the recents (R10,
     * from Square 951f8bf1 by Lelonio).
     *
     * Off by default, and deliberately: a player that goes on after the app has
     * been dismissed is a player the gesture did not reach, and the notification
     * is then the only way to stop it. But the same gesture is easy to make by
     * accident, and losing the song for it is worse for the people who asked, so
     * it is a choice rather than a rule. Read by the playback service when the
     * task goes; see PlaybackService.onTaskRemoved.
     */
    val keepPlayingOnClose: StateFlow<Boolean> = _keepPlayingOnClose.asStateFlow()

    fun setKeepPlayingOnClose(value: Boolean) {
        _keepPlayingOnClose.value = value
        prefs.edit().putBoolean(KEY_KEEP_PLAYING, value).apply()
    }

    /**
     * The name and the picture the account was last seen wearing.
     *
     * Kept because the library can come up without a session — see
     * `MainViewModel.offlineLibrary` — and the account is still the same
     * account. Blanking the header on every bad handshake is what made the
     * profile look like it went missing at random, which is exactly what it
     * looked like from the outside.
     *
     * Read straight, like the player's own last pose: it decides what the first
     * composed frame says.
     */
    fun lastProfile(): Pair<String, String?>? {
        val name = prefs.getString(KEY_PROFILE_NAME, null) ?: return null
        return name to prefs.getString(KEY_PROFILE_AVATAR, null)
    }

    fun setLastProfile(name: String, avatarUrl: String?) {
        prefs.edit()
            .putString(KEY_PROFILE_NAME, name)
            .putString(KEY_PROFILE_AVATAR, avatarUrl)
            .apply()
    }

    fun clearLastProfile() {
        prefs.edit().remove(KEY_PROFILE_NAME).remove(KEY_PROFILE_AVATAR).apply()
    }

    /** When the manifest was last asked about a newer release. See [UpdateChecker]. */
    fun lastUpdateCheck(): Long = prefs.getLong(KEY_LAST_UPDATE_CHECK, 0L)

    fun setLastUpdateCheck(value: Long) {
        prefs.edit().putLong(KEY_LAST_UPDATE_CHECK, value).apply()
    }

    /**
     * The version the user has already been told about and dismissed.
     *
     * One version rather than a set: releases only move forward, so a newer one
     * than the dismissed one is news again, and an older one cannot appear.
     */
    fun skippedUpdate(): String? = prefs.getString(KEY_SKIPPED_UPDATE, null)

    fun setSkippedUpdate(value: String) {
        prefs.edit().putString(KEY_SKIPPED_UPDATE, value).apply()
    }

    private val _updateChannel = MutableStateFlow(updateChannelOf(prefs.getString(KEY_UPDATE_CHANNEL, null)))

    /**
     * Which release line the app, and through it the watch, follows for updates.
     *
     * One setting for both: the phone checks the manifest for itself and for the watch, and tells
     * the watch which line it is on (see Hello.updateChannel) so that the watch's own checks, when
     * the phone is away, agree. Stable unless chosen; going back to it from beta never downgrades,
     * it only means the next version offered is the next stable one.
     */
    val updateChannel: StateFlow<UpdateChannel> = _updateChannel.asStateFlow()

    fun setUpdateChannel(value: UpdateChannel) {
        _updateChannel.value = value
        prefs.edit().putString(KEY_UPDATE_CHANNEL, value.word).apply()
    }

    private val _showLocalFiles = MutableStateFlow(prefs.getBoolean(KEY_LOCAL_FILES, false))

    /**
     * Whether the phone's own music gets a shelf in the library.
     *
     * Off unless asked for. It used to be unconditional, on the reasoning that a
     * file on this phone is there whichever service is signed in — true, but it
     * put a folder at the head of every library for the many listeners who have
     * no local music at all, and made them look at it every time. A shelf that
     * is empty for most people is a setting, not a default.
     */
    val showLocalFiles: StateFlow<Boolean> = _showLocalFiles.asStateFlow()

    fun setShowLocalFiles(value: Boolean) {
        _showLocalFiles.value = value
        prefs.edit().putBoolean(KEY_LOCAL_FILES, value).apply()
    }

    private val _themeMode = MutableStateFlow(readThemeMode())

    /** Which side the app paints on, and whether it is the phone's decision. */
    val themeMode: StateFlow<AppThemeMode> = _themeMode.asStateFlow()

    fun setThemeMode(value: AppThemeMode) {
        _themeMode.value = value
        prefs.edit().putString(KEY_THEME, value.key).apply()
    }

    /**
     * Read straight, without the flow.
     *
     * The theme has to be decided on the very first composition or the app opens
     * on the wrong side and corrects itself a frame later, which is a flash of
     * the other colour on every cold start. Same reason [playerWasOpen] exists.
     */
    fun readThemeMode(): AppThemeMode =
        AppThemeMode.entries.firstOrNull { it.key == prefs.getString(KEY_THEME, null) }
            ?: AppThemeMode.System

    private companion object {
        const val FILE_NAME = "square_preferences"
        const val KEY_THEME = "theme_mode"
        const val KEY_LOCAL_FILES = "show_local_files"
        const val KEY_CANVAS = "canvas"
        const val KEY_PLAYER_SCREEN_ON = "keep_player_screen_on"
        const val KEY_KEEP_PLAYING = "keep_playing_on_close"
        /** Followed by the page's address; see [trackOrders]. */
        const val KEY_TRACK_ORDER = "track_order:"
        const val KEY_TRACK_DIRECTION = "track_direction:"
        /** TrackSort.ORIGINAL's name, which this module cannot see. */
        const val ORIGINAL_ORDER = "ORIGINAL"
        /** The pages with an order, most recently sorted first, one per line. */
        const val KEY_TRACK_ORDER_PAGES = "track_order_pages"
        /** At most this many pages keep their own order (L11). */
        const val MAX_TRACK_ORDERS = 200
        /** The one order of the versions before L11, and where it is kept now. */
        const val KEY_TRACK_SORT_OLD = "track_sort"
        const val KEY_TRACK_DESC_OLD = "track_sort_descending"
        const val KEY_LEGACY_TRACK_ORDER = "track_order_legacy"
        const val KEY_DEVICE_ID = "device_id"
        const val KEY_ONBOARDED = "onboarded"
        const val KEY_PLAYER_OPEN = "player_open"
        const val KEY_PANEL_REACH = "panel_reach"
        const val KEY_LAST_UPDATE_CHECK = "last_update_check"
        const val KEY_SKIPPED_UPDATE = "skipped_update"
        const val KEY_UPDATE_CHANNEL = "update_channel"
        const val KEY_PROFILE_NAME = "profile_name"
        const val KEY_PROFILE_AVATAR = "profile_avatar"
    }
}
