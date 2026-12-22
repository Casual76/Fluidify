// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback

import dev.lelonio.square.playback.soloist.MemorySoloistKeyStore
import dev.lelonio.square.playback.soloist.QualityNetwork
import dev.lelonio.square.playback.soloist.SoloistAnnouncer
import dev.lelonio.square.playback.soloist.SoloistBuildStore
import dev.lelonio.square.playback.soloist.SoloistChannel
import dev.lelonio.square.playback.soloist.SoloistDiagnostics
import dev.lelonio.square.playback.soloist.SoloistEngine
import dev.lelonio.square.playback.soloist.SoloistHost
import dev.lelonio.square.playback.soloist.SoloistProcess
import dev.lelonio.square.playback.soloist.SoloistQuality
import dev.lelonio.square.playback.soloist.SoloistRemotePolicy
import java.io.File
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent

/**
 * The real [SoloistEngine] over a Soloist that is up and signed in, with the
 * phone's network in the test's hands: what the service decides when the
 * network goes away is decided here by the same code as on a phone.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class SoloistTestEngine(private val home: File, metered: Boolean = false) : AutoCloseable {
    @Volatile var online = true
    @Volatile var metered = metered
    @Volatile var resolverWrites = 0
    val processes = CopyOnWriteArrayList<Process>()
    private val texts = CopyOnWriteArrayList<(String) -> Unit>()

    /** What Soloist was told on its channel. */
    val sent = CopyOnWriteArrayList<String>()
    val scope = TestScope()

    val engine = SoloistEngine(
        host = Host(), keys = MemorySoloistKeyStore(), store = SoloistBuildStore(home).also { store ->
            val build = File(home, "build").apply { writeText("test build") }
            store.install(build, SoloistBuildStore.sha256(build), null)
            File(home, "engine.json").writeText("""{"paired":true,"owner":"$OWNER"}""")
        },
        launcher = { Process().also(processes::add) },
        connector = { _, onText, _ ->
            texts += onText
            object : SoloistChannel {
                override fun send(text: String) = sent.add(text)
                override fun close() = Unit
            }
        },
        announcer = object : SoloistAnnouncer {
            override fun announce(name: String, port: Int, path: String) = Unit
            override fun withdraw() = Unit
        },
        strays = { 0 }, diagnostics = SoloistDiagnostics(), scope = scope,
        background = { name, work ->
            if (name == "soloist-log") kotlin.concurrent.thread(isDaemon = true) { work() } else work()
        },
    )

    init {
        check(runBlocking { engine.setKey("fixture-key") { true } })
        engine.start()
        signIn(1)
    }

    /** The [run]th Soloist reaches the app and says it is signed in. */
    fun signIn(run: Int) {
        val limit = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (texts.size < run || engine.status.value.deviceId == null) {
            check(System.nanoTime() < limit) { "Soloist did not come up" }
            scope.runCurrent()
            Thread.sleep(5)
        }
        texts.last()("""{"type":"auth_state","logged_in":true,"is_active":true}""")
        scope.runCurrent()
    }

    /** Whether anybody follows Soloist's words yet: one said before that is lost, and nothing happens for it. */
    val followed: Boolean
        get() = (SoloistEngine::class.java.getDeclaredField("_events").apply { isAccessible = true }.get(engine)
            as MutableSharedFlow<*>).subscriptionCount.value > 0

    /** What Soloist says on its own channel. */
    fun says(json: String) {
        texts.last()(json)
        scope.runCurrent()
    }

    override fun close() = engine.stop(force = true)

    inner class Process : SoloistProcess {
        override val output = PipedInputStream()
        private val writer = PipedOutputStream(output)
        private val gone = CountDownLatch(1)

        init {
            writer.write(
                """
                I [session] logged in as alice
                I [ws] websocket server listening on 127.0.0.1:39001
                I [connect] device_id=0123456789abcdef
                """.trimIndent().plus("\n").toByteArray(),
            )
            writer.flush()
        }

        override val pid = 1234
        override fun isAlive() = gone.count != 0L
        override fun waitFor(): Int = 0.also { gone.await() }
        override fun waitFor(ms: Long) = gone.await(ms, TimeUnit.MILLISECONDS)
        override fun terminate() = kill()
        override fun kill() {
            runCatching { writer.close() }
            gone.countDown()
        }
    }

    private inner class Host : SoloistHost {
        override val home: File get() = this@SoloistTestEngine.home
        override val nativeDir: File get() = home
        override val tmpDir: File get() = home
        override val testBuild = false
        override fun openAudio(): File? = null
        override fun closeAudio() = Unit
        override fun supported() = true
        override fun wanted() = true
        override fun online() = online
        override fun deviceName() = "Test"
        override fun appUsername() = "alice"
        override fun prepareRuntime() = Unit
        override fun writeResolver() { resolverWrites++ }
        // As Android's host: without a network nothing says it is not metered.
        override fun quality() = if (metered || !online) SoloistQuality.VERY_HIGH else SoloistQuality.LOSSLESS
        override fun qualityNetwork() = QualityNetwork(metered = metered || !online)
        override fun normalize() = false
        override fun freeBytes() = Long.MAX_VALUE
        override fun policy() = SoloistRemotePolicy.NONE
        override fun elapsedRealtime() = android.os.SystemClock.elapsedRealtime()
    }

    private companion object {
        val OWNER = java.security.MessageDigest.getInstance("SHA-256").digest("alice".toByteArray())
            .joinToString("") { "%02x".format(it) }
    }
}
