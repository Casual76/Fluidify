// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback

import android.app.Application
import android.os.Looper
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import dev.lelonio.square.playback.soloist.MemorySoloistKeyStore
import dev.lelonio.square.playback.soloist.SoloistAnnouncer
import dev.lelonio.square.playback.soloist.SoloistBuildStore
import dev.lelonio.square.playback.soloist.SoloistChannel
import dev.lelonio.square.playback.soloist.SoloistDiagnostics
import dev.lelonio.square.playback.soloist.SoloistEngine
import dev.lelonio.square.playback.soloist.SoloistHost
import dev.lelonio.square.playback.soloist.SoloistMessages
import dev.lelonio.square.playback.soloist.SoloistPlayer
import dev.lelonio.square.playback.soloist.SoloistProcess
import dev.lelonio.square.playback.soloist.SoloistQuality
import dev.lelonio.square.playback.soloist.SoloistRemotePolicy
import java.io.File
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, manifest = Config.NONE, sdk = [35])
@LooperMode(LooperMode.Mode.PAUSED)
@UnstableApi
@OptIn(ExperimentalCoroutinesApi::class)
class SoloistReconnectPlayerTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun pauseIsUnavailableUntilTheSocketReturnsAndOnlyAnEchoShowsThePause() {
        val scope = TestScope()
        val home = folder.newFolder()
        val build = File(home, "build").apply { writeText("test build") }
        val store = SoloistBuildStore(home)
        store.install(build, SoloistBuildStore.sha256(build), null)
        val process = Process()
        File(home, "engine.json").writeText("""{"paired":true,"owner":"$OWNER"}""")
        val callbacks = mutableListOf<SocketCallbacks>()
        val sent = mutableListOf<String>()
        val logFinished = CountDownLatch(1)
        val engine = SoloistEngine(
            host = Host(home), keys = MemorySoloistKeyStore(), store = store,
            launcher = { process },
            connector = { _, onText, onClosed ->
                callbacks += SocketCallbacks(onText, onClosed)
                object : SoloistChannel {
                    override fun send(text: String): Boolean = sent.add(text)
                    override fun close() = Unit
                }
            },
            announcer = object : SoloistAnnouncer {
                override fun announce(name: String, port: Int, path: String) = Unit
                override fun withdraw() = Unit
            },
            strays = { 0 }, diagnostics = SoloistDiagnostics(), scope = scope,
            background = { name, work ->
                if (name == "soloist-log") kotlin.concurrent.thread(isDaemon = true) {
                    try {
                        work()
                    } finally {
                        logFinished.countDown()
                    }
                } else work()
            },
        )
        val looper = Looper.getMainLooper()
        var player: SoloistPlayer? = null
        try {
            assertTrue(runBlocking { engine.setKey("fixture-key") { true } })
            engine.start()
            scope.runCurrent()
            val timeout = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
            while (engine.status.value.deviceId == null) {
                check(System.nanoTime() < timeout) { "Soloist did not read the test process log" }
                Thread.sleep(5)
            }
            val first = callbacks.single()
            first.text(AUTH)
            val actual = SoloistPlayer(looper, engine, audio = null, sender = { false }, io = scope)
            player = actual
            scope.runCurrent()
            first.text(PLAYING)
            shadowOf(looper).idle()
            assertTrue(actual.isPlaying)
            sent.clear()

            first.close(null)
            shadowOf(looper).idle()
            assertFalse(actual.isCommandAvailable(Player.COMMAND_PLAY_PAUSE))
            assertFalse(actual.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM))
            actual.pause()
            scope.runCurrent()
            assertTrue(actual.playWhenReady)
            assertTrue(actual.isPlaying)
            assertTrue(sent.isEmpty())

            scope.advanceTimeBy(501)
            assertFalse(actual.isCommandAvailable(Player.COMMAND_PLAY_PAUSE))
            val second = callbacks.last()
            second.text(AUTH)
            second.text(PLAYING)
            second.text("""{"type":"queue_changed","upcoming":[{"item":{"uri":"spotify:track:two"}}]}""")
            shadowOf(looper).idle()
            assertTrue(actual.isCommandAvailable(Player.COMMAND_PLAY_PAUSE))
            assertEquals(2, actual.mediaItemCount)
            assertEquals(listOf(SoloistMessages.getState(), SoloistMessages.getQueue()), sent)
            actual.pause()
            scope.runCurrent()
            assertEquals(SoloistMessages.pause(), sent.last())
            assertTrue(actual.isPlaying)
            second.text("""{"type":"playback_changed","status":"paused"}""")
            shadowOf(looper).idle()
            assertFalse(actual.isPlaying)
        } finally {
            player?.release()
            engine.stop(force = true)
            logFinished.await(5, TimeUnit.SECONDS)
        }
    }

    private class SocketCallbacks(val text: (String) -> Unit, val close: (Throwable?) -> Unit)

    private class Process : SoloistProcess {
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
        }

        override val pid = 1234
        override fun isAlive() = gone.count != 0L
        override fun waitFor(): Int = 0.also { gone.await() }
        override fun waitFor(ms: Long) = gone.await(ms, TimeUnit.MILLISECONDS)
        override fun terminate() = kill()
        override fun kill() {
            writer.close()
            gone.countDown()
        }
    }

    private class Host(override val home: File) : SoloistHost {
        override val nativeDir get() = home
        override val tmpDir get() = home
        override val testBuild = true
        override fun openAudio(): File? = null
        override fun closeAudio() = Unit
        override fun supported() = true
        override fun wanted() = true
        override fun online() = true
        override fun deviceName() = "Test"
        override fun appUsername() = "alice"
        override fun prepareRuntime() = Unit
        override fun writeResolver() = Unit
        override fun quality() = SoloistQuality.LOSSLESS
        override fun normalize() = false
        override fun freeBytes() = Long.MAX_VALUE
        override fun policy() = SoloistRemotePolicy.NONE
    }

    private companion object {
        val OWNER = java.security.MessageDigest.getInstance("SHA-256").digest("alice".toByteArray())
            .joinToString("") { "%02x".format(it) }
        const val AUTH = """{"type":"auth_state","logged_in":true,"is_active":true}"""
        const val PLAYING = """{"type":"playback_state","status":"playing","item":{"uri":"spotify:track:one","name":"One"}}"""
    }
}
