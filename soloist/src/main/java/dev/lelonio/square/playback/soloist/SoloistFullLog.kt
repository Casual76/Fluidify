// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback.soloist

import dev.lelonio.square.playback.ConnectName
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Everything Soloist writes, kept whole in a private file: **test builds only**
 * (14/12). Its page shows its words cleaned ([SoloistScrub]); this is what
 * tells, at the next try on a phone, why something did not happen:
 *
 *     adb shell run-as dev.pampa.fluidify.e4 cat files/soloist/soloist.log
 *
 * Only a debuggable `.e4` build writes it ([allowed]): `run-as` reads nothing
 * from any other build, and a release build never has the file (the engine
 * deletes one it finds). It may name the account, so forgetting the pairing,
 * signing out or changing account deletes it too. The key is masked; the
 * rest is as Soloist, the launcher and libsqguard wrote it. Past one
 * megabyte the file becomes `soloist.log.1` and a new one starts.
 */
class SoloistFullLog(private val home: File, private val maxBytes: Long = MAX_BYTES) {
    private var out: FileOutputStream? = null
    private var size = 0L

    /** Moved on by [delete]: what a run started before writes after it is dropped (review of 14/12). */
    private var epoch = 0L

    val file: File get() = File(home, NAME)
    val previous: File get() = File(home, "$NAME.1")

    /** The current epoch, for a run to write with: see [line]. */
    @Synchronized
    fun epoch(): Long = epoch

    /** A line of the app's own, between Soloist's: a start, an exit. Dropped if [since] is an epoch before a [delete]. */
    @Synchronized
    fun mark(text: String, since: Long? = null) {
        if (since == null || since == epoch) write("==== ${stamp()} $text")
    }

    /**
     * One of Soloist's lines. Dropped if [since] is an epoch before a [delete]: the reader of a
     * Soloist being stopped still has lines in hand when «Forget» deletes the file, and they must
     * not bring it back. The check and the write are one step, under the same lock as [delete].
     */
    @Synchronized
    fun line(text: String, since: Long? = null) {
        if (since == null || since == epoch) write(text)
    }

    @Synchronized
    fun close() {
        runCatching { out?.close() }
        out = null
    }

    @Synchronized
    fun delete() {
        epoch++
        close()
        deleteIn(home)
    }

    private fun write(text: String) {
        runCatching {
            val bytes = (text + "\n").toByteArray(Charsets.UTF_8)
            if (out == null) open()
            if (size > 0 && size + bytes.size > maxBytes) {
                close()
                previous.delete()
                file.renameTo(previous)
                open()
            }
            val target = requireNotNull(out)
            target.write(bytes)
            target.flush()
            size += bytes.size
        }
    }

    private fun open(): FileOutputStream {
        home.mkdirs()
        val target = file
        size = if (target.isFile) target.length() else 0L
        return FileOutputStream(target, true).also { out = it }
    }

    private fun stamp(): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.ROOT).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date())

    companion object {
        const val NAME = "soloist.log"
        const val MAX_BYTES = 1L * 1024 * 1024

        /** A debuggable test build (debug, `.e4`): never `release`, never `dev` (not debuggable, so no `run-as`). */
        fun allowed(debuggable: Boolean, packageName: String): Boolean =
            debuggable && ConnectName.isTestBuild(packageName)

        fun deleteIn(home: File) {
            File(home, NAME).delete()
            File(home, "$NAME.1").delete()
        }
    }
}
