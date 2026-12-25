// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.data

import android.app.Application
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import java.io.File
import java.util.concurrent.CyclicBarrier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * DataStore raised over the engine's 1.1.1 (`constraints` in app/build.gradle.kts): the files that 1.1.1 wrote
 * are read the same, and a first launch does not fall. The files in resources/datastore-1.1.1 were written by the
 * library's 1.1.1: `fluid_engine` with the engine classes of Fluidify 2.0.1 (a055257f), `ogni_tipo` with every type.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class DataStoreFilesTest {
    @get:Rule val folder = TemporaryFolder()

    private suspend fun <T> open(file: File, use: suspend (DataStore<Preferences>) -> T): T {
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        return try { use(PreferenceDataStoreFactory.create(scope = scope) { file }) } finally { scope.coroutineContext.job.cancelAndJoin() }
    }

    private fun old(name: String) = folder.newFile(name).also { file ->
        file.writeBytes(checkNotNull(javaClass.getResourceAsStream("/datastore-1.1.1/$name")).use { it.readBytes() })
    }

    private fun Preferences.plain() = asMap().entries.associate { (key, value) -> key.name to if (value is ByteArray) value.toList() else value }

    private fun readsTheSame(name: String, expected: Map<String, Any>) = runBlocking {
        val file = old(name)
        assertEquals(expected, open(file) { it.data.first().plain() })
        // A write keeps all the rest, and the file is read again from the disk.
        open(file) { store -> store.edit { it[stringPreferencesKey("nuovo")] = "sì" } }
        assertEquals(expected + ("nuovo" to "sì"), open(file) { it.data.first().plain() })
    }

    @Test fun everyTypeWrittenBeforeIsReadTheSame() = readsTheSame("ogni_tipo.preferences_pb", mapOf(
        "intero" to -7, "lungo" to Long.MAX_VALUE, "virgola" to 0.35f, "doppio" to Math.PI, "si" to true, "no" to false,
        "testo" to "Perché così — «è» 🎧", "vuoto" to "", "insieme" to setOf("uno", "due", "tré"),
        "insieme vuoto" to emptySet<String>(), "byte" to listOf<Byte>(0, 1, -1, 127, -128),
    ))

    @Test fun theEnginesFileOf201IsReadTheSame() = readsTheSame("fluid_engine.preferences_pb", mapOf(
        "theme_mode" to "AMOLED", "accent_mode" to "CUSTOM_PRESET", "custom_accent_name" to "corallo",
        "dynamic_color_enabled" to false, "amoled_enabled" to true, "haptics_enabled" to false,
        "engine_manifest_json" to """{"schema":1,"nota":"perché così — è €"}""", "engine_manifest_fetched_at" to 1_750_000_000_123L,
    ))

    /** With 1.1.1 a read begun while the first write made the file threw FileNotFoundException, 7 to 13 times in 3000. */
    @Test fun aReadDuringTheFirstWriteDoesNotFall() = runBlocking {
        val key = intPreferencesKey("k")
        repeat(3_000) { round ->
            open(File(folder.root, "primo$round.preferences_pb")) { store ->
                val gate = CyclicBarrier(2)
                val write = async(Dispatchers.IO) { gate.await(); store.edit { it[key] = round } }
                val read = async(Dispatchers.IO) {
                    gate.await()
                    // Later and later, up to a millisecond: the file appears somewhere in there.
                    val until = System.nanoTime() + (round % 200) * 5_000L
                    while (System.nanoTime() < until) Thread.onSpinWait()
                    runCatching { store.data.first() }.exceptionOrNull()
                }
                write.await()
                assertNull("round $round", read.await())
                assertEquals(round, store.data.first()[key])
            }
        }
    }
}
