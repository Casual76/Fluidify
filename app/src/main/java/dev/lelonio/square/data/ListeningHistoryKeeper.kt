// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.data

import android.content.Context
import android.util.Log
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Opens the listening history, and keeps it when it is damaged. What SQLite calls damaged, Android deletes: the
 * listens measured here are nowhere else, so the file is put aside, beside the new one that is begun in its place.
 *
 * Only for a file that is really damaged. A full disk, a busy or a forbidden file never come through [Keeping]: they
 * stay errors of whoever was reading, and the file stays where it is.
 */
internal class ListeningHistoryKeeper(context: Context) : SupportSQLiteOpenHelper.Factory {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("listening-controls", Context.MODE_PRIVATE)
    private val main = app.getDatabasePath(NAME)
    // From the copies themselves, and not from a note written after them: an app killed in between says it all the same.
    private val unsaid = MutableStateFlow(notSaid())

    /** A history was put aside, and nobody has been told yet. */
    val setAside = unsaid.asStateFlow()

    /** Damaged, and with no way to put it aside: not worth opening again until the app starts anew. */
    @Volatile var stuck = false
        private set

    fun open(): ListeningDatabase =
        Room.databaseBuilder(app, ListeningDatabase::class.java, NAME).openHelperFactory(this).build()

    /** The person has been told: once is enough. */
    fun said() {
        prefs.edit().putStringSet(SAID, copies()).apply()
        unsaid.value = false
    }

    /** Something damaged is still on this device: a copy, or the file itself. */
    val hasDamaged: Boolean get() = stuck || copies().isNotEmpty()

    /**
     * The person asked for the history to be deleted: the copies go too, and the damaged file when it is still in its
     * place, so that the next one opened is new. False when something would not go.
     */
    @Synchronized fun discard(): Boolean {
        val own = if (stuck) PARTS.map { NAME + it } else emptyList()
        val left = main.parentFile?.listFiles().orEmpty().filter { it.name.startsWith(COPY) || it.name in own }.filterNot { it.delete() }
        if (left.isNotEmpty()) return false
        stuck = false
        prefs.edit().remove(SAID).apply()
        unsaid.value = false
        return true
    }

    override fun create(configuration: SupportSQLiteOpenHelper.Configuration): SupportSQLiteOpenHelper {
        // An empty file with a log beside it is not a new one: SQLite would throw the log away, and say nothing.
        if (main.isFile && main.length() == 0L && File(main.path + "-wal").length() > 0L) putAside(main)
        return FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(configuration.context).name(configuration.name)
                .callback(Keeping(configuration.callback)).noBackupDirectory(configuration.useNoBackupDirectory)
                .allowDataLossOnRecovery(false).build(),
        )
    }

    /** Room's own callback in everything but the damage. */
    private inner class Keeping(private val room: SupportSQLiteOpenHelper.Callback) : SupportSQLiteOpenHelper.Callback(room.version) {
        override fun onConfigure(db: SupportSQLiteDatabase) = room.onConfigure(db)
        override fun onCreate(db: SupportSQLiteDatabase) = room.onCreate(db)
        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = room.onUpgrade(db, oldVersion, newVersion)
        override fun onDowngrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = room.onDowngrade(db, oldVersion, newVersion)
        override fun onOpen(db: SupportSQLiteDatabase) = room.onOpen(db)
        override fun onCorruption(db: SupportSQLiteDatabase) {
            val file = db.path?.let(::File)
            // Not when it never opened: Android goes on with this same object, and a closed one opens no more.
            if (db.isOpen) try { db.close() } catch (failure: Exception) { Log.w(TAG, "damaged history not closed", failure) }
            if (file != null) putAside(file)
        }
    }

    /** Never throws, and never deletes, which is for [discard] alone: what cannot be moved stays where it is. */
    @Synchronized private fun putAside(damaged: File) {
        if (!damaged.isFile) return
        val stamp = COPY + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(Date())
        val name = listOf(stamp, "$stamp-2").firstOrNull { it !in copies() }
        if (name == null || copies().size >= MAX_COPIES) {
            stuck = true
            Log.w(TAG, "damaged history left where it is: ${copies().size} put aside already")
            return
        }
        // The log first: without it the file is only older, while a log left behind belongs to no file.
        val moved = mutableListOf<Pair<File, File>>()
        for (part in PARTS) {
            val from = File(damaged.path + part)
            val to = File(damaged.parentFile, name + part)
            if (!from.exists()) continue
            if (to.exists() || !from.renameTo(to)) {
                moved.asReversed().forEach { (was, now) -> now.renameTo(was) }
                stuck = true
                Log.w(TAG, "damaged history could not be put aside")
                return
            }
            moved += from to to
        }
        Log.w(TAG, "damaged history put aside as $name")
        unsaid.value = true
    }

    private fun copies(): Set<String> = main.parentFile?.list().orEmpty()
        .filter { name -> name.startsWith(COPY) && PARTS.none { it.isNotEmpty() && name.endsWith(it) } }.toSet()

    private fun notSaid(): Boolean = (copies() - prefs.getStringSet(SAID, null).orEmpty()).isNotEmpty()

    companion object {
        const val NAME = "listening-history.db"
        /** Of a disk that damages everything, no more than this is kept. */
        const val MAX_COPIES = 2
        private const val COPY = "$NAME.damaged-"
        private const val SAID = "history-set-aside-said"
        private const val TAG = "ListeningHistory"
        private val PARTS = listOf("-wal", "-shm", "-journal", "")
    }
}
