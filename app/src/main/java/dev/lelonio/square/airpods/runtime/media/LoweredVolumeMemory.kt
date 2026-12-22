// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.airpods.runtime.media

import android.content.Context
import android.database.ContentObserver
import android.media.AudioManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import dev.lelonio.square.airpods.runtime.automation.AirPodsAutomationCoordinator
import dev.lelonio.square.airpods.runtime.automation.LoweredVolume
import dev.lelonio.square.airpods.runtime.automation.MediaVolume
import dev.lelonio.square.airpods.runtime.storage.PairAddress
import java.io.Closeable

/**
 * The levels lowered by us and not given back, one for each pair: the control channel or the audio
 * link can end in the middle of a conversation, and Android then keeps that low level for the pair.
 *
 * In memory only, on purpose. A level may be raised again only if nobody has touched it since, and
 * that is known only while this process has been watching all along: after a new start nothing is
 * given back. For the same reason it is forgotten at the first movement, and after
 * [AirPodsAutomationCoordinator.LOWERED_LIFETIME_MILLIS] in any case.
 */
internal class LoweredVolumeMemory(
    private val now: () -> Long = SystemClock::elapsedRealtime,
    /** The phone's volume while its music goes to that pair, else null. */
    private val levelOn: (PairAddress) -> MediaVolume?,
    /** Called with the address of each setting that changes, while there is something to remember. */
    private val watch: ((Uri?) -> Unit) -> Closeable,
) {
    private class Kept(val value: LoweredVolume, val at: Long)
    private val kept = HashMap<PairAddress, Kept>()
    private var watching: Closeable? = null

    @Synchronized fun remember(pair: PairAddress, value: LoweredVolume?) {
        if (value == null) kept.remove(pair) else kept[pair] = Kept(value, now())
        prune()
    }

    @Synchronized fun recall(pair: PairAddress): LoweredVolume? {
        prune()
        return kept[pair]?.let { it.value.copy(ageMillis = now() - it.at) }
    }

    /** Android has one level for all Bluetooth headphones, and tells a movement half a second later.
     * While their level cannot be read, a change that may be theirs is taken for one. */
    @Synchronized internal fun moved(uri: Uri?) {
        if (!mayConcernVolume(uri)) return
        val name = uri?.pathSegments?.getOrNull(1)
        val perhapsTheirs = name == null || name.contains("a2dp", ignoreCase = true)
        kept.entries.removeAll { (pair, it) ->
            val level = levelOn(pair)
            if (level == null) perhapsTheirs else level != MediaVolume(it.value.written, it.value.maximum)
        }
        prune()
    }

    private fun prune() {
        kept.values.removeAll { now() - it.at >= AirPodsAutomationCoordinator.LOWERED_LIFETIME_MILLIS }
        if (kept.isEmpty()) { watching?.close(); watching = null }
        else if (watching == null) watching = watch(::moved)
    }

    companion object {
        private var process: Pair<Context, LoweredVolumeMemory>? = null
        /** The only one of this application: it outlives every session. */
        @Synchronized fun of(context: Context): LoweredVolumeMemory {
            val app = context.applicationContext
            return process?.takeIf { it.first === app }?.second ?: create(app).also { process = app to it }
        }

        private fun create(app: Context): LoweredVolumeMemory {
            val audio = app.getSystemService(AudioManager::class.java)
            return LoweredVolumeMemory(
                levelOn = { pair -> if (!audio.musicGoesTo(app, pair)) null else runCatching {
                    MediaVolume(audio.getStreamVolume(AudioManager.STREAM_MUSIC), audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC))
                }.getOrNull() },
                watch = { changed ->
                    val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
                        override fun onChange(selfChange: Boolean, uri: Uri?) = changed(uri)
                    }
                    app.contentResolver.registerContentObserver(Settings.System.CONTENT_URI, true, observer)
                    Closeable { app.contentResolver.unregisterContentObserver(observer) }
                })
        }
    }
}
