// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.airpods.runtime.media

import android.content.Context
import dev.lelonio.square.airpods.runtime.automation.LoweredVolume
import dev.lelonio.square.airpods.runtime.storage.PairAddress

/**
 * Three numbers for each pair, on disk only while a level lowered by us has not been given back:
 * the control channel, the audio link or the process can end in the middle of a conversation, and
 * Android then keeps that low level for the pair.
 *
 * It lasts [LIFETIME_MS] from our last write. A day covers earbuds that died in the evening and come
 * back in the morning; later, whoever has listened at that level all along has made it their own.
 */
internal class LoweredVolumeMemory(context: Context,
    private val now: () -> Long = System::currentTimeMillis) {
    private val file = context.applicationContext.getSharedPreferences("airpods_lowered_volume_v1", Context.MODE_PRIVATE)

    fun remember(pair: PairAddress, value: LoweredVolume?) {
        val edit = file.edit()
        if (value == null) edit.remove(pair.value)
        else edit.putString(pair.value, listOf(value.baseline, value.written, value.maximum, now()).joinToString(","))
        edit.apply()
    }

    fun recall(pair: PairAddress): LoweredVolume? {
        val saved = file.getString(pair.value, null) ?: return null
        val parts = saved.split(",").mapNotNull(String::toLongOrNull)
        val value = parts.takeIf { it.size == 4 && now() - it[3] in 0 until LIFETIME_MS }
            ?.let { LoweredVolume(it[0].toInt(), it[1].toInt(), it[2].toInt()) }
            ?.takeIf { it.written in 0 until it.baseline && it.baseline <= it.maximum }
        if (value == null) remember(pair, null)
        return value
    }

    companion object { const val LIFETIME_MS = 24 * 60 * 60_000L }
}
