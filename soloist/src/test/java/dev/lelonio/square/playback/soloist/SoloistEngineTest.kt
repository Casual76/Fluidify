// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback.soloist

import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit.SECONDS
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The engine against a fake Soloist: a "process" that writes the lines a real
 * one writes and exits with a chosen code, a WebSocket that answers as the
 * documented API does, an announcer that records. Nothing is run, nothing
 * goes on the network.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SoloistEngineTest {

    private val key = "test-key-0123456789"

    private class FakeProcess(lines: List<String>, private val code: Int) : SoloistProcess {
        override val output: InputStream = ByteArrayInputStream(lines.joinToString("\n", postfix = "\n").toByteArray())
        override val pid: Int = 4242
        var alive = true
        override fun isAlive() = alive
        override fun waitFor(): Int = code.also { alive = false }
        override fun waitFor(ms: Long) = true.also { alive = false }
        override fun terminate() {
            alive = false
        }
        override fun kill() {
            alive = false
        }
    }

    private class HoldingProcess(lines: List<String>, private val input: InputStream? = null) : SoloistProcess {
        private val gone = java.util.concurrent.CountDownLatch(1)
        private val head = ByteArrayInputStream(lines.joinToString("\n", postfix = "\n").toByteArray())
        override val output: InputStream = input ?: object : InputStream() {
            override fun read(): Int = head.read().takeIf { it >= 0 } ?: run { gone.await(); -1 }
            override fun read(b: ByteArray, off: Int, len: Int): Int = head.read(b, off, len).takeIf { it > 0 } ?: run { gone.await(); -1 }
        }
        override val pid: Int = 4343
        @Volatile var alive = true
        override fun isAlive() = alive
        override fun waitFor(): Int = 143.also { gone.await() }
        override fun waitFor(ms: Long) = gone.await(ms, java.util.concurrent.TimeUnit.MILLISECONDS)
        override fun terminate() {
            alive = false
            gone.countDown()
            input?.close()
        }
        override fun kill() = terminate()
    }

    private class FakeSoloist(
        val runs: MutableList<Pair<List<String>, Int>>,
        val holding: Boolean = false,
        /** From this many starts on, the processes stay up (a pairing that exits, then playback that runs). */
        val holdAfter: Int? = null,
    ) : SoloistLauncher {
        val finished = java.util.concurrent.CountDownLatch(1)
        val specs = mutableListOf<SoloistLaunchSpec>()
        val processes = mutableListOf<SoloistProcess>()
        var onStart: (() -> Unit)? = null
        var beforeApproval: (() -> Unit)? = null
        var input: InputStream? = null
        override fun start(spec: SoloistLaunchSpec): SoloistProcess {
            val (build, path) = requireNotNull(spec.build)
            beforeApproval?.invoke()
            streamVerifiedBuild(build, path, java.io.OutputStream.nullOutputStream(), spec.admit)
            specs += spec
            onStart?.invoke()
            val (lines, code) = if (runs.size > 1) runs.removeAt(0) else runs.first()
            val hold = holding || holdAfter != null && specs.size > holdAfter
            return (if (hold) HoldingProcess(lines, input) else FakeProcess(lines, code)).also { processes += it }
        }
    }

    private class FakeSocket(val answers: (String) -> List<String>) : SoloistConnector {
        val sent = mutableListOf<String>()
        val ports = mutableListOf<Int>()
        val callbacks = mutableListOf<Pair<(String) -> Unit, (Throwable?) -> Unit>>()
        override fun connect(port: Int, onText: (String) -> Unit, onClosed: (Throwable?) -> Unit): SoloistChannel {
            ports += port
            callbacks += onText to onClosed
            answers("open").forEach(onText)
            return object : SoloistChannel {
                override fun send(text: String): Boolean {
                    sent += text
                    answers(text).forEach(onText)
                    return true
                }
                override fun close() = Unit
            }
        }
    }

    private class FakeAnnouncer : SoloistAnnouncer {
        val announced = mutableListOf<Triple<String, Int, String>>()
        var withdrawn = 0
        override fun announce(name: String, port: Int, path: String) {
            announced += Triple(name, port, path)
        }
        override fun withdraw() {
            withdrawn++
        }
    }

    private inner class Host(override val home: File, var user: String? = "alice", override val fullLog: Boolean = false) : SoloistHost {
        override val nativeDir = File(home, "native")
        override val tmpDir = File(home, "tmp")
        override val testBuild = fullLog
        var audioOpened = 0
        var expired = 0
        var unusable = 0
        var networkAllowed = true
        var remotePolicy = SoloistRemotePolicy.NONE
        var elapsed = { 100L }
        var refreshPolicy: () -> Unit = {}
        var admit: (() -> Unit) -> Unit = { it() }
        override fun onExpired() {
            expired++
        }
        override fun onBinaryUnusable() {
            unusable++
        }
        override fun openAudio(): File = File(home, "pcm").also { audioOpened++ }
        override fun closeAudio() = Unit
        override fun supported() = true
        override fun wanted() = true
        @Volatile var online = true
        override fun online() = online
        override fun networkAllowed() = networkAllowed
        var device: String? = "Galaxy S25"
        var phone: String? = null
        override fun deviceName() = device
        override fun phoneName() = phone
        override fun appUsername() = user
        override fun prepareRuntime() {
            File(home, "data").mkdirs()
        }
        var resolverWrites = 0
        override fun writeResolver() { resolverWrites++ }
        var selectedQuality = SoloistQuality.LOSSLESS
        override fun quality() = selectedQuality
        override fun normalize() = false
        override fun freeBytes() = 20_000L * 1024 * 1024
        override fun policy() = remotePolicy
        override fun elapsedRealtime() = elapsed()
        override fun refreshBrake() = refreshPolicy()
        override fun admitWithBrake(block: () -> Unit) = admit(block)
    }

    private class Setup(val engine: SoloistEngine, val launcher: FakeSoloist, val socket: FakeSocket, val announcer: FakeAnnouncer, val scope: TestScope, val store: SoloistBuildStore, val host: SoloistHost)

    private fun setup(
        runs: List<Pair<List<String>, Int>>,
        paired: Boolean = true,
        user: String? = "alice",
        answers: (String) -> List<String> = { if (it == "open") listOf("""{"type":"auth_state","logged_in":true,"is_active":false}""") else emptyList() },
        holding: Boolean = false,
        wallClock: () -> Long = System::currentTimeMillis,
        keyStore: SoloistKeyStore = MemorySoloistKeyStore(ownedKey(user ?: "alice")),
        home: File = Files.createTempDirectory("soloist").toFile().apply { deleteOnExit() },
        holdAfter: Int? = null,
        fullLog: Boolean = false,
    ): Setup {
        val store = SoloistBuildStore(home, wallClock)
        val binary = File(home, "candidate").apply { writeBytes(ByteArray(64) { it.toByte() }) }
        store.install(binary, SoloistBuildStore.sha256(binary), "L0")
        if (paired && user != null) File(home, "engine.json").writeText("""{"paired":true,"owner":"${SoloistEngine.accountDigest(user)}"}""")
        val launcher = FakeSoloist(runs.toMutableList(), holding, holdAfter)
        val socket = FakeSocket(answers)
        val announcer = FakeAnnouncer()
        val scope = TestScope()
        val host = Host(home, user, fullLog)
        host.elapsed = { 100L + scope.testScheduler.currentTime }
        val engine = SoloistEngine(
            host = host,
            keys = keyStore,
            store = store,
            launcher = launcher,
            connector = socket,
            announcer = announcer,
            strays = { 0 },
            diagnostics = SoloistDiagnostics(),
            scope = scope,
            clock = { scope.testScheduler.currentTime },
            // The log is read on a thread of its own when Soloist stays up; all else inline.
            background = { name, work ->
                if ((holding || holdAfter != null) && name == "soloist-log") kotlin.concurrent.thread(isDaemon = true) {
                    try { work() } finally { launcher.finished.countDown() }
                } else work()
            },
        )
        return Setup(engine, launcher, socket, announcer, scope, store, host)
    }

    @Test fun clearingPlaybackCacheLeavesPairingAndDownloadsAlone() {
        val s = setup(listOf(emptyList<String>() to 0))
        val home = s.host.home
        val state = File(home, "engine.json").readText()
        val session = File(home, "data/session").apply { parentFile.mkdirs(); writeText("saved") }
        val copy = File(home, "downloads/local").apply { parentFile.mkdirs(); writeText("local") }
        val cache = File(home, "cache/a/b").apply { parentFile.mkdirs(); writeBytes(ByteArray(567)) }
        assertEquals(567L, s.engine.playbackCacheBytes())
        assertEquals(SoloistCacheResult.CLEARED, s.engine.clearPlaybackCache())
        assertFalse(cache.exists())
        assertEquals(0L, s.engine.playbackCacheBytes())
        assertEquals(state, File(home, "engine.json").readText())
        assertEquals("saved", session.readText())
        assertEquals("local", copy.readText())
    }

    @Test fun clearingPlaybackCacheWhileSoloistRunsDoesNotInterruptIt() {
        val s = setup(listOf(running to 0), holding = true)
        try {
            s.engine.start()
            s.engine.waitForLog("signed in") { s.engine.accountConfirmed() }
            val cache = File(s.host.home, "cache/row").apply { parentFile.mkdirs(); writeText("music") }
            assertEquals(SoloistCacheResult.BUSY, s.engine.clearPlaybackCache())
            assertEquals("music", cache.readText())
            assertTrue(s.engine.accountConfirmed())
        } finally { s.engine.stop() }
    }

    private val extraServer = listOf(
        "SQGUARD control listening",
        "I [ws] websocket server listening on 127.0.0.1:39001",
        "SQGUARD listen refused family=2 port=33469 where=any type=1",
        "test E [http] Failed to initialize webserver",
        "SQGUARD control connection accepted",
    )

    @Test fun guardedServerIsNotALastingErrorAfterSuccessfulAuthentication() {
        val s = setup(listOf((extraServer + "I [session] logged in as alice") to 0))
        s.engine.start()
        val log = s.engine.diagnostics.dump()
        assertTrue(log, "account confirmed" in log)
        assertTrue(log, "Failed to initialize webserver" in log)
        assertNull(s.engine.status.value.lastError)
    }

    @Test fun guardedServerKeepsThePreviousRealFailureWhenAccountWasConfirmedFirst() {
        val lines = listOf("I [session] logged in as alice", "test E [audio] Audio output failed") + extraServer
        val s = setup(listOf(lines to 0))
        s.engine.start()
        assertTrue("account confirmed" in s.engine.diagnostics.dump())
        assertEquals("Audio output failed", s.engine.status.value.lastError)
    }

    @Test fun guardedServerRemainsAnErrorWithoutAWorkingControlConnection() {
        val s = setup(listOf((extraServer + "I [session] logged in as alice") to 0), answers = { emptyList() })
        s.engine.start()
        assertEquals("Failed to initialize webserver", s.engine.status.value.lastError)
    }

    @Test fun guardedServerClearsOnlyWhenThePrivateChannelActuallyAuthenticates() {
        val lines = extraServer + "I [session] logged in as alice"
        val s = setup(listOf(lines to 0), answers = { emptyList() }, holding = true)
        try {
            s.engine.start()
            s.engine.waitForLog("the same account, still waiting for the channel") {
                s.engine.status.value.accountMatch == AccountMatch.SAME
            }
            assertEquals("Failed to initialize webserver", s.engine.status.value.lastError)
            s.socket.callbacks.single().first("""{"type":"auth_state","logged_in":true,"is_active":false}""")
            assertTrue(s.engine.accountConfirmed())
            assertNull(s.engine.status.value.lastError)
        } finally {
            s.engine.stop()
        }
    }

    @Test fun guardedServerOnThePairingProcessIsNotAnOptionalListener() {
        val s = setup(listOf(extraServer to 0), paired = false, holding = true)
        try {
            s.engine.startPairing()
            s.engine.waitForLog("the pairing process's error") { s.engine.status.value.lastError != null }
            assertEquals("Failed to initialize webserver", s.engine.status.value.lastError)
            assertTrue(s.engine.diagnostics.dump().contains("process reported a problem: Failed to initialize webserver"))
        } finally {
            s.engine.stop()
        }
    }

    @Test fun guardedServerDoesNotHideAnUnrelatedFailureOrAnUnexplainedServerError() {
        for (lines in listOf(
            extraServer.drop(1),
            extraServer.filterNot { "listen refused" in it },
            extraServer.map { it.replace("where=any", "where=loopback") },
            extraServer + "test E [http] Failed to initialize webserver",
        )) {
            val s = setup(listOf((lines + "I [session] logged in as alice") to 0))
            s.engine.start()
            assertEquals("Failed to initialize webserver", s.engine.status.value.lastError)
        }
        val later = setup(listOf((extraServer + listOf("test E [audio] Audio output failed",
            "I [session] logged in as alice")) to 0))
        later.engine.start()
        assertEquals("Audio output failed", later.engine.status.value.lastError)
    }

    @Test fun guardedServerCannotUseARefusalFromAPreviousProcess() {
        val first = extraServer.take(3)
        val next = listOf("I [session] logged in as alice", extraServer[1], "test E [http] Failed to initialize webserver")
        val s = setup(listOf(first to 1, next to 0))
        s.engine.start()
        s.scope.advanceTimeBy(SoloistCrashPolicy.RESTART_AFTER_MS + 1)
        assertEquals(2, s.launcher.specs.size)
        assertTrue("account confirmed" in s.engine.diagnostics.dump())
        assertEquals("Failed to initialize webserver", s.engine.status.value.lastError)
    }

    private val running = listOf(
        "\u001B[32mI [main] Spotify Soloist starting\u001B[0m",
        "I [core] client expires in 42 days",
        "I [session] logged in as alice",
        "I [ws] websocket server listening on 127.0.0.1:39001",
        "I [connect] device_id=0123456789abcdef",
    )

    @Test
    fun aRenewalThatStartsWhileStreamingCanRevokeTheBuildBeforeApproval() {
        val s = setup(listOf(running to 0))
        val host = s.host as Host
        val digest = requireNotNull(s.store.read().current).sha256
        val reading = java.util.concurrent.CountDownLatch(1)
        val release = java.util.concurrent.CountDownLatch(1)
        val approving = java.util.concurrent.CountDownLatch(1)
        val finished = java.util.concurrent.CountDownLatch(1)
        var renewal: Thread? = null
        val brake = SoloistBrake(host::elapsedRealtime) {
            if (Thread.currentThread() == renewal) {
                reading.countDown()
                check(release.await(5, java.util.concurrent.TimeUnit.SECONDS))
                host.remotePolicy = SoloistRemotePolicy(blockedSha256 = setOf(digest))
            }
        }
        host.refreshPolicy = { brake.refresh() }
        host.admit = { approve ->
            approving.countDown()
            brake.admit(approve)
        }
        s.launcher.beforeApproval = {
            renewal = kotlin.concurrent.thread(start = false, isDaemon = true) { brake.refresh(force = true) }
            renewal!!.start()
            check(reading.await(5, java.util.concurrent.TimeUnit.SECONDS))
        }
        val launch = kotlin.concurrent.thread(isDaemon = true) {
            s.engine.start()
            finished.countDown()
        }
        try {
            assertTrue(approving.await(5, java.util.concurrent.TimeUnit.SECONDS))
            assertFalse(finished.await(100, java.util.concurrent.TimeUnit.MILLISECONDS))
        } finally {
            release.countDown()
            launch.join(5_000)
            renewal?.join(5_000)
        }
        assertEquals(0L, finished.count)
        assertTrue(s.launcher.specs.isEmpty())
        assertFalse(s.engine.status.value.running)
    }

    @Test
    fun expiryAndClockRollbackAtApprovalPreventStarting() {
        for (rollBack in listOf(false, true)) {
            var now = 123_000L
            val s = setup(listOf(running to 0), wallClock = { now })
            s.launcher.beforeApproval = { now = if (rollBack) now - 1 else s.store.read().current!!.expiry() }
            s.engine.start()
            assertTrue(s.launcher.specs.isEmpty())
            assertFalse(s.engine.status.value.running)
            assertTrue(s.engine.status.value.expired)
            assertEquals(1, (s.host as Host).expired)
        }
    }

    @Test
    fun expiryTimerAndClockChangeStopTheRunningProcess() {
        for (rollBack in listOf(false, true)) {
            var now = 123_000L
            val s = setup(listOf(emptyList<String>() to 0), holding = true, wallClock = { now })
            val builds = s.store.read()
            val build = requireNotNull(builds.current).copy(expiresAt = now + 1_000)
            s.store.write(builds.copy(current = build, deadlines = mapOf(build.sha256 to build.expiry())))
            s.engine.start()
            s.scope.runCurrent()
            assertTrue(s.launcher.processes.single().isAlive())
            if (rollBack) {
                now--
                s.engine.onClockChanged()
            } else {
                now += 1_000
                s.scope.advanceTimeBy(1_001)
            }
            assertFalse(s.launcher.processes.single().isAlive())
            assertTrue(s.engine.status.value.expired)
            assertEquals(1, (s.host as Host).expired)
        }
    }

    @Test
    fun processExpiryKillsBeforeAccountConfirmationCanWriteTheBuildRegistry() {
        val input = PipedInputStream()
        val output = PipedOutputStream(input)
        val s = setup(listOf(emptyList<String>() to 0), holding = true)
        s.launcher.input = input
        val locked = CountDownLatch(1)
        val release = CountDownLatch(1)
        var renewal: Thread? = null
        fun log(vararg lines: String) {
            output.write(lines.joinToString("\n", postfix = "\n").toByteArray())
            output.flush()
        }
        try {
            s.engine.start()
            log("I [ws] websocket server listening on 127.0.0.1:39001")
            waitFor("socket sign in") { s.engine.status.value.loggedIn }
            renewal = kotlin.concurrent.thread(isDaemon = true) {
                synchronized(s.store) {
                    locked.countDown()
                    check(release.await(10, SECONDS))
                }
            }
            assertTrue(locked.await(5, SECONDS))
            log("I [session] logged in as alice")
            waitFor("confirmation waiting on the build registry") {
                Thread.getAllStackTraces().any { (thread, trace) ->
                    thread.state == Thread.State.BLOCKED && trace.any { it.methodName == "confirmLaunch" }
                }
            }
            log("I [core] client expires in 0 days")
            waitFor("process stopped with the registry still locked") { !s.launcher.processes.single().isAlive() }
            assertFalse(s.engine.accountConfirmed())
        } finally {
            release.countDown()
            renewal?.join(5_000)
            output.close()
        }
        waitFor("expiry written after the registry unlocks") { s.engine.status.value.expired }
        assertTrue(s.store.read().current!!.expiry() <= System.currentTimeMillis())
    }

    @Test
    fun reconnectSuspendsCommandsAndRefreshesStateAndQueueAfterFreshAuth() {
        val s = setup(listOf(running to 0, running to 0), holding = true)
        try {
            s.engine.start()
            waitFor("account and device") { s.engine.accountConfirmed() && s.engine.status.value.deviceId != null }
            val original = s.socket.callbacks.single()
            val oldTicket = requireNotNull(s.engine.controlTicket())
            original.second(null)
            assertTrue(s.engine.accountConfirmed())
            assertTrue(s.engine.decision().soloist)
            assertTrue(s.engine.status.value.reconnecting)
            assertEquals(null, s.engine.controlTicket())
            assertFalse(s.engine.send(SoloistMessages.pause()))
            s.scope.advanceTimeBy(501)
            assertEquals(2, s.socket.callbacks.size)
            assertEquals(1, s.launcher.processes.size)
            assertFalse(s.engine.status.value.reconnecting)
            assertEquals(listOf(SoloistMessages.getState(), SoloistMessages.getQueue()), s.socket.sent)
            assertFalse(s.engine.send(SoloistMessages.pause(), oldTicket))
            assertTrue(s.engine.send(SoloistMessages.pause()))
            original.first("""{"type":"auth_state","logged_in":false}""")
            assertTrue(s.engine.accountConfirmed())
            s.socket.callbacks.last().first("""{"type":"auth_state","logged_in":false}""")
            assertFalse(s.engine.accountConfirmed())
            // It starts again to be sure (R-17); what it says now is of the new run.
            s.scope.runCurrent()
            assertEquals(2, s.launcher.processes.size)
        } finally {
            s.engine.stop()
        }
    }

    @Test
    fun keySaveRefusesAnAccessThatChangedBeforeOrDuringTheWrite() = kotlinx.coroutines.runBlocking {
        var proof = 1
        val original = ownedKey("bob")
        var saved: String? = original
        val keys = object : SoloistKeyStore {
            override suspend fun get() = saved
            override suspend fun set(record: String?) {
                saved = record
                if (record == ownedKey("bob", "second-test-key")) proof++
            }
        }
        val s = setup(listOf(running to 0), paired = false, keyStore = keys)
        val captured = proof
        (s.host as Host).user = "bob"
        proof++
        assertFalse(s.engine.setKey("first-test-key") { proof == captured })
        assertEquals(original, saved)
        val current = proof
        assertFalse(s.engine.setKey("second-test-key") { proof == current })
        assertEquals(original, saved)
        assertTrue(s.engine.setKey("third-test-key") { true })
        assertEquals(ownedKey("bob", "third-test-key"), saved)
    }

    @Test
    fun restartKeepsOnlyAKeyAtomicallyBoundToTheVerifiedAccount() = kotlinx.coroutines.runBlocking {
        val keys = MemorySoloistKeyStore(key)
        val s = setup(listOf(running to 0), paired = false, keyStore = keys)
        s.engine.reconcileAccount("alice")
        assertEquals(null, keys.get())
        assertFalse(s.engine.facts().hasKey)
        assertTrue(s.engine.setKey(key) { true })
        val home = s.host.home
        assertFalse(File(home, "engine.json").exists())
        val reopened = setup(listOf(running to 0), paired = false, home = home, keyStore = keys)
        reopened.engine.reconcileAccount("alice")
        assertTrue(reopened.engine.facts().hasKey)
        val changed = setup(listOf(running to 0), paired = false, user = "bob", home = home, keyStore = keys)
        assertFalse(changed.engine.facts().hasKey)
        changed.engine.reconcileAccount("bob")
        assertEquals(null, keys.get())
        changed.engine.startPairing()
        assertTrue(changed.launcher.specs.isEmpty())
    }

    private fun ownedKey(user: String, secret: String = key): String =
        SoloistOwnedKey(SoloistEngine.accountDigest(user), secret).encode()

    @Test
    fun cancellingPairingReleasesTheNextSignInRetryAndCapsItsNativeDeadline() {
        val offline = listOf("E [http] CURL error: 6 (Could not resolve host)")
        val s = setup(listOf(offline to 0), paired = false, holding = true, answers = { emptyList() })
        try {
            s.engine.startPairing(timeoutMs = Long.MAX_VALUE)
            assertEquals(100L + SoloistEngine.PAIRING_TIMEOUT_MS, s.launcher.specs.single().pairingDeadline)
            fun retries() = s.engine.diagnostics.entries().count { it.message == SoloistDiagnostics.Event.NETWORK_RETRY.label }
            s.engine.waitForLog("first retry") { retries() == 1 }
            s.engine.stopPairing()
            assertFalse(s.launcher.processes.single().isAlive())
            s.engine.startPairing()
            s.engine.waitForLog("second retry") { retries() == 2 }
        } finally {
            s.engine.stopPairing()
        }
    }

    @Test
    fun networkStopKillsTheChildBeforeAStagedBuildCanChangeThePointer() {
        val s = setup(listOf(emptyList<String>() to 0), holding = true)
        val host = s.host as Host
        val store = s.store
        val original = store.read().current
        val candidate = File(host.home, "renewal").apply { writeText("different build") }
        val staged = java.util.concurrent.CountDownLatch(1)
        val permitCheck = java.util.concurrent.CountDownLatch(1)
        val network = SoloistNetwork()
        val initial = SoloistSwitch.current
        val manual = dev.lelonio.square.data.SpotifyNetworkPolicy.manual.value
        var result: Result<Boolean>? = null
        var writer: Thread? = null
        try {
            dev.lelonio.square.data.SpotifyNetworkPolicy.setManual(false)
            SoloistSwitch.set(SoloistChoice(wanted = true))
            s.engine.start()
            val lease = network.capture()
            writer = kotlin.concurrent.thread(isDaemon = true) {
                result = runCatching {
                    store.install(candidate, SoloistBuildStore.sha256(candidate), null) { replace ->
                        staged.countDown()
                        check(permitCheck.await(5, java.util.concurrent.TimeUnit.SECONDS))
                        lease.publish(replace)
                    }
                }
            }
            assertTrue(staged.await(5, java.util.concurrent.TimeUnit.SECONDS))
            host.networkAllowed = false
            s.engine.killForNetworkStop()
            network.cancel()
            s.engine.reevaluate()
            assertFalse(s.launcher.processes.single().isAlive())
            assertFalse(s.engine.status.value.running)
            assertEquals(original, store.read().current)
        } finally {
            permitCheck.countDown()
            writer?.join(5_000)
            SoloistSwitch.set(initial)
            dev.lelonio.square.data.SpotifyNetworkPolicy.setManual(manual)
            s.engine.stop()
        }
        assertTrue(result?.exceptionOrNull() is dev.lelonio.square.data.SpotifyNetworkPolicy.Offline)
        assertEquals(original, store.read().current)
    }

    @Test
    fun `a start runs the launcher with Soloist's arguments, the key never shown`() {
        val s = setup(listOf(running to 0))
        s.engine.start()
        val spec = s.launcher.specs.single()
        assertTrue(spec.command.first().endsWith("libsqlaunch.so"))
        val args = spec.command.dropWhile { it != "@BIN" }.drop(1)
        assertEquals("Galaxy S25 · Soloist (Fluidify)", args[args.indexOf("-n") + 1])
        assertEquals(key, args[args.indexOf("-k") + 1])
        assertEquals("100", args[args.indexOf("-i") + 1])
        assertEquals("127.0.0.1:" + SoloistArgs.CONTROL_PORT, args[args.indexOf("-w") + 1])
        assertEquals("glibc.pthread.rseq=0", spec.environment["GLIBC_TUNABLES"])
        assertTrue(spec.environment["SQUARE_PCM_FIFO"]!!.endsWith("pcm"))
        assertFalse(key in s.engine.diagnostics.dump())
        assertFalse("Galaxy" in s.engine.diagnostics.dump())
        assertEquals(listOf(39001), s.socket.ports)
    }

    @Test
    fun `what Soloist says is read, account, expiry, device and sign-in`() {
        val s = setup(listOf(running to 0), holding = true)
        s.engine.start()
        waitFor("account and device") { s.engine.accountConfirmed() && s.engine.status.value.deviceId != null }
        val status = s.engine.status.value
        assertEquals("alice", status.account)
        assertEquals(AccountMatch.SAME, status.accountMatch)
        assertEquals(42, status.expiresInDays)
        assertEquals("0123456789abcdef", status.deviceId)
        assertTrue(s.store.read().current?.expiresAt != null)
        assertTrue(s.engine.decision().soloist)
        s.engine.stop()
    }

    @Test
    fun `Soloist signed in to another account is not used, and says why`() {
        val s = setup(listOf(running.map { it.replace("as alice", "as bob") } to 0))
        s.engine.start()
        assertEquals(AccountMatch.DIFFERENT, s.engine.status.value.accountMatch)
        assertEquals(FallbackReason.OTHER_ACCOUNT, s.engine.decision().reason)
    }

    @Test
    fun `an exit soon after starting starts it again once, a second gives up`() {
        val s = setup(listOf(running to 1))
        s.engine.start()
        assertEquals(1, s.launcher.specs.size)
        s.scope.advanceTimeBy(1_999)
        s.scope.runCurrent()
        assertEquals(1, s.launcher.specs.size)
        s.scope.advanceTimeBy(2)
        s.scope.runCurrent()
        assertEquals(2, s.launcher.specs.size)
        assertTrue(s.engine.status.value.gaveUp)
        assertEquals(FallbackReason.GAVE_UP, s.engine.decision().reason)
        s.scope.advanceTimeBy(60_000)
        s.scope.runCurrent()
        assertEquals(2, s.launcher.specs.size)
        s.engine.retry()
        assertFalse(s.engine.status.value.gaveUp)
    }

    @Test
    fun `an expired build (exit 10) gives up at once`() {
        val s = setup(listOf(listOf("I [core] client expires in 0 days") to 10))
        s.engine.start()
        assertTrue(s.engine.status.value.expired)
        assertEquals(FallbackReason.EXPIRED, s.engine.decision().reason)
        assertEquals("the renewal is asked at once", 1, (s.host as Host).expired)
        assertTrue(s.store.read().current!!.expiry() <= System.currentTimeMillis())
        s.scope.advanceTimeBy(10_000)
        s.scope.runCurrent()
        assertEquals(1, s.launcher.specs.size)
    }

    @Test
    fun `a binary changed after its download is never started`() {
        val s = setup(listOf(running to 0))
        s.store.binary.appendBytes(byteArrayOf(1))
        assertEquals(FallbackReason.NO_BINARY, s.engine.decision().reason)
        s.engine.start()
        assertTrue(s.launcher.specs.isEmpty())
        // No build before it to go back to: the renewal is asked for a new one.
        assertEquals(1, (s.host as Host).unusable)
    }

    @Test
    fun `unpaired, Soloist starts only for the pairing and is announced only then, with its own name`() {
        val pairing = listOf(
            "I [zeroconf] ZeroConf service on port 43210 path /zc",
            "I [ws] websocket server listening on 127.0.0.1:39001",
        )
        val s = setup(listOf(pairing to 0), paired = false, answers = { emptyList() })
        s.engine.start()
        assertTrue("not paired: not started", s.launcher.specs.isEmpty())
        assertEquals(FallbackReason.NOT_SIGNED_IN, s.engine.decision().reason)
        s.engine.startPairing()
        assertEquals(1, s.launcher.specs.size)
        assertEquals(listOf(Triple("Galaxy S25 · Soloist (Fluidify)", 43210, "/zc")), s.announcer.announced)
        // The exit withdrew it; and the pairing times out by itself.
        assertTrue(s.announcer.withdrawn >= 1)
        s.scope.advanceTimeBy(SoloistEngine.PAIRING_TIMEOUT_MS + 1)
        s.scope.runCurrent()
        assertFalse(s.engine.status.value.pairing)
    }

    @Test
    fun `successful pairing exits before the private playback process starts`() {
        val pairing = listOf("I [zeroconf] ZeroConf service on port 43210 path /zc")
        val s = setup(listOf(pairing to 0, (pairing + running) to 0), paired = false)
        s.engine.startPairing()
        assertTrue(s.launcher.specs.single().pairing)
        assertTrue("--pair" in s.launcher.specs.single().command)
        assertFalse("-w" in s.launcher.specs.single().command)
        assertTrue(s.announcer.withdrawn >= 1)
        s.scope.advanceTimeBy(101)
        s.scope.runCurrent()
        assertEquals(2, s.launcher.specs.size)
        assertFalse(s.launcher.specs.last().pairing)
        assertEquals(1, s.announcer.announced.size)
        assertFalse(s.engine.status.value.pairing)
    }

    @Test
    fun `a sign-in without network starts Soloist again after 10 s`() {
        val offline = listOf("E [http] CURL error: 6 (Could not resolve host)")
        val s = setup(listOf(offline to 0), answers = { emptyList() })
        s.engine.start()
        assertTrue(s.engine.diagnostics.dump().contains("retrying sign-in after network error"))
    }

    @Test
    fun `the WebSocket's events reach the status, and nothing is sent once Soloist is gone`() {
        val s = setup(
            listOf(running to 0),
            answers = {
                if (it == "open") {
                    listOf(
                        """{"type":"auth_state","logged_in":true,"is_active":true}""",
                        """{"type":"volume_changed","volume":35}""",
                        """{"type":"error","message":"command requires authentication"}""",
                    )
                } else {
                    emptyList()
                }
            },
        )
        s.engine.start()
        assertEquals(35, s.engine.status.value.volume)
        assertTrue(s.engine.diagnostics.dump().contains("control error"))
        assertFalse(s.engine.send(SoloistMessages.pause()))
    }

    // A held process feeds the log on another thread. Read between complete
    // onLogEvent callbacks: the first observation of a mismatch precedes stop(),
    // and recording a connect attempt precedes scheduling its retry.
    private fun SoloistEngine.waitForLog(what: String, condition: () -> Boolean) {
        waitFor(what) { synchronized(this) { condition() } }
    }

    private fun waitFor(what: String, condition: () -> Boolean) {
        val until = System.nanoTime() + SECONDS.toNanos(5)
        while (!condition()) {
            check(System.nanoTime() < until) { "timed out waiting for $what" }
            Thread.sleep(10)
        }
    }

    @Test
    fun `a build expired while a newer one was installed starts with the newer one`() {
        val s = setup(listOf(listOf("I [core] client expires in 0 days") to 10))
        s.launcher.onStart = {
            if (s.launcher.specs.size == 1) {
                val newer = File(s.store.binary.parentFile, "newer").apply { writeBytes(ByteArray(80) { 7 }) }
                s.store.install(newer, SoloistBuildStore.sha256(newer), "L1")
            }
        }
        s.engine.start()
        assertFalse(s.engine.status.value.gaveUp)
        assertEquals(0, (s.host as Host).expired)
        s.scope.advanceTimeBy(SoloistCrashPolicy.RESTART_AFTER_MS + 1)
        s.scope.runCurrent()
        assertEquals(2, s.launcher.specs.size)
    }

    @Test
    fun `Soloist found signed in to another account is stopped`() {
        val s = setup(listOf(running.map { it.replace("as alice", "as bob") } to 0), holding = true)
        s.engine.start()
        s.engine.waitForLog("the account") { s.engine.status.value.otherAccount }
        s.scope.runCurrent()
        assertFalse(s.launcher.processes.single().isAlive())
        assertFalse(s.engine.status.value.running)
        assertEquals(FallbackReason.OTHER_ACCOUNT, s.engine.decision().reason)
    }

    @Test
    fun `a pairing that ends without a sign-in stops Soloist`() {
        val s = setup(listOf(listOf("I [zeroconf] ZeroConf service on port 43210 path /zc") to 0), paired = false, answers = { emptyList() }, holding = true)
        s.engine.startPairing()
        waitFor("the announcement") { s.engine.status.value.announced }
        assertTrue(s.launcher.processes.single().isAlive())
        s.scope.advanceTimeBy(SoloistEngine.PAIRING_TIMEOUT_MS + 1)
        s.scope.runCurrent()
        assertFalse(s.launcher.processes.single().isAlive())
        assertFalse(s.engine.status.value.announced)
        assertFalse(s.engine.status.value.pairing)
    }

    @Test
    fun `a stop that comes during the start leaves nothing running`() {
        val s = setup(listOf(running to 0), holding = true)
        s.launcher.onStart = { s.engine.stop() }
        s.engine.start()
        assertEquals(1, s.launcher.specs.size)
        assertFalse(s.launcher.processes.single().isAlive())
        assertFalse(s.engine.status.value.running)
        assertFalse(s.engine.diagnostics.dump().contains("started"))
    }

    @Test
    fun `a new build starts Soloist again when nothing plays`() {
        val s = setup(listOf(running to 0), holding = true)
        s.engine.start()
        waitFor("the start") { s.engine.status.value.running }
        s.engine.holdRestarts = { false }
        s.engine.onBuildInstalled()
        assertEquals(2, s.launcher.specs.size)
        assertFalse(s.launcher.processes.first().isAlive())
        assertTrue(s.launcher.processes.last().isAlive())
        s.engine.stop()
    }
    @Test
    fun unknownAccountCannotSendAndAConflictBeatsConnect() {
        val noName = running.filterNot { "logged in as" in it }
        val s = setup(listOf(noName to 0), holding = true)
        try {
            s.engine.start()
            waitFor("auth and Connect id") { s.engine.status.value.loggedIn && s.engine.status.value.deviceId != null }
            assertFalse(s.engine.send(SoloistMessages.play()))
            assertFalse(s.engine.accountConfirmed())
            s.engine.onAppDevices(true, "someone else")
            assertFalse(s.engine.accountConfirmed())
            s.engine.onAppDevices(true, "alice")
            assertTrue(s.engine.send(SoloistMessages.play()))
        } finally { s.engine.stop() }
    }

    @Test
    fun revokedRunningDigestStopsEvenWithAnAllowedCandidate() {
        val s = setup(listOf(running to 0), holding = true)
        try {
            s.engine.start()
            waitFor("ready") { s.engine.accountConfirmed() }
            val old = requireNotNull(s.store.read().current).sha256
            val candidate = File(s.store.binary.parentFile, "replacement").apply { writeText("different build") }
            s.store.install(candidate, SoloistBuildStore.sha256(candidate), null)
            (s.host as Host).remotePolicy = SoloistRemotePolicy(blockedSha256 = setOf(old))
            s.engine.reevaluate()
            assertFalse(s.launcher.processes.single().isAlive())
            assertFalse(s.engine.accountConfirmed())
        } finally { s.engine.stop() }
    }

    @Test
    fun logoutClearsAccountDataAndLateSocketCallbacksCannotReauthorize() {
        val s = setup(listOf(running to 0), holding = true)
        try {
            s.engine.start()
            waitFor("ready") { s.engine.accountConfirmed() }
            val callback = s.socket.callbacks.single().first
            val home = s.store.binary.parentFile
            File(home, "data/session").writeText("fixture")
            File(home, "cache").mkdirs()
            File(home, "cache/item").writeText("fixture")
            (s.host as Host).user = null
            s.engine.onAppAccountChanged()
            callback("""{"type":"auth_state","logged_in":true}""")
            assertFalse(s.engine.status.value.loggedIn)
            assertFalse(s.launcher.processes.single().isAlive())
            assertFalse(File(home, "data").exists())
            assertFalse(File(home, "cache").exists())
            assertTrue(s.engine.diagnostics.entries().isEmpty())
        } finally { s.engine.stop() }
    }

    @Test
    fun manualOfflineKillsTheProcessAndPreventsASecondLaunch() {
        val s = setup(listOf(running to 0), holding = true)
        try {
            s.engine.start()
            waitFor("ready") { s.engine.accountConfirmed() }
            (s.host as Host).networkAllowed = false
            assertFalse(s.engine.send(SoloistMessages.play()))
            s.engine.reevaluate()
            assertFalse(s.launcher.processes.single().isAlive())
            s.engine.start()
            assertEquals(1, s.launcher.specs.size)
        } finally { s.engine.stop() }
    }

    @Test
    fun revokeForNetworkStopInvalidatesSynchronouslyAndFinishNetworkStopTearsDownSafely() {
        val s = setup(listOf(running to 0), holding = true)
        val host = s.host as Host
        try {
            s.engine.start()
            waitFor("ready") { s.engine.accountConfirmed() }
            host.networkAllowed = false
            val revoked = s.engine.revokeForNetworkStop()
            assertTrue(revoked != null)
            // Revocation is non-blocking and logical: commands are immediately refused,
            // while process teardown happens when finishNetworkStop runs off the caller thread.
            assertFalse(s.engine.send(SoloistMessages.play()))
            assertTrue(s.launcher.processes.single().isAlive())
            s.engine.finishNetworkStop(revoked!!)
            assertFalse(s.launcher.processes.single().isAlive())
            assertFalse(s.engine.status.value.running)

            // Back online with a new session: a stale finishNetworkStop must not kill the newer session.
            host.networkAllowed = true
            s.engine.start()
            waitFor("restarted") { s.engine.accountConfirmed() }
            s.engine.finishNetworkStop(revoked)
            assertTrue(s.launcher.processes.last().isAlive())
            assertTrue(s.engine.status.value.running)
        } finally { s.engine.stop() }
    }

    @Test
    fun inMemoryClockRollbackWithinTheHourStopsRunningProcess() {
        var now = 1_000_000L
        val s = setup(listOf(emptyList<String>() to 0), holding = true, wallClock = { now })
        try {
            s.engine.start()
            s.scope.runCurrent()
            assertTrue(s.launcher.processes.single().isAlive())
            now += 5 * 60_000L
            assertEquals(now, s.store.effectiveNow())
            assertEquals(1_000_000L, s.store.read().clockFloor)
            // Roll back inside the hour (still above disk floor, below memClockFloor).
            now -= 2 * 60_000L
            s.engine.onClockChanged()
            assertFalse(s.launcher.processes.single().isAlive())
            assertTrue(s.engine.status.value.expired)
            assertEquals(1, (s.host as Host).expired)
            // Floor must be durably persisted on disk so a restarted process still rejects the rollback!
            assertEquals(1_300_000L, s.store.read().clockFloor)
            val restartedStore = SoloistBuildStore(s.host.home) { now }
            assertTrue(restartedStore.clockRolledBack())
            val restarted = setup(listOf(running to 0), home = s.host.home, wallClock = { now })
            restarted.engine.start()
            assertTrue(restarted.launcher.specs.isEmpty())
            assertFalse(restarted.engine.status.value.running)
        } finally { s.engine.stop() }
    }

    @Test
    fun offlineRevocationDoesNotBlockWhileLauncherAndPublishHoldRealLocks() {
        val initialSwitch = SoloistSwitch.current
        val wasManual = dev.lelonio.square.data.SpotifyNetworkPolicy.manual.value
        val controllerScope = kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default,
        )
        val engineLockEntered = CountDownLatch(1)
        val publishLockEntered = CountDownLatch(1)
        val releaseLocks = CountDownLatch(1)
        val now = java.util.concurrent.atomic.AtomicLong(1_000_000L)
        val inAdmit = java.util.concurrent.atomic.AtomicBoolean(false)
        val network = SoloistNetwork()
        val s = setup(
            listOf(running to 0),
            holding = true,
            wallClock = {
                if (inAdmit.get()) {
                    engineLockEntered.countDown()
                    check(releaseLocks.await(5, SECONDS))
                }
                now.get()
            },
        )
        val host = s.host as Host
        val launchDone = CountDownLatch(1)
        val stopFinished = CountDownLatch(1)
        val controller = SoloistNetworkController(
            scope = controllerScope,
            ioDispatcher = kotlinx.coroutines.Dispatchers.IO,
            isOffline = { dev.lelonio.square.data.SpotifyNetworkPolicy.manual.value },
            isWanted = { true },
            revokeRequests = { network.revoke() },
            cancelNetworkCalls = { upTo -> if (upTo != null) network.cancelCalls(upTo) else network.cancelCalls() },
            revokeEngine = { s.engine.revokeForNetworkStop() },
            finishEngineStop = { revoked ->
                if (revoked != null) s.engine.finishNetworkStop(revoked)
                s.engine.reevaluate()
                stopFinished.countDown()
            },
            cancelRenewal = {},
            scheduleRenewal = {},
        )
        val observer = dev.lelonio.square.data.SpotifyNetworkPolicy.observe { offline ->
            if (offline) host.networkAllowed = false
            controller.onNetworkChanged(offline)
        }
        // Inside spec.admit, synchronized(engine.lock) calls buildExpired(build) which calls wallClock().
        s.launcher.beforeApproval = { inAdmit.set(true) }
        var publisherThread: Thread? = null
        var launcherThread: Thread? = null
        try {
            dev.lelonio.square.data.SpotifyNetworkPolicy.setManual(false)
            SoloistSwitch.set(SoloistChoice(wanted = true))
            val lease = network.capture()
            publisherThread = kotlin.concurrent.thread(isDaemon = true) {
                lease.publish {
                    publishLockEntered.countDown()
                    check(releaseLocks.await(5, SECONDS))
                }
            }
            launcherThread = kotlin.concurrent.thread(isDaemon = true) {
                try {
                    s.engine.start()
                } finally {
                    inAdmit.set(false)
                    launchDone.countDown()
                }
            }
            assertTrue("publish must hold its real lock", publishLockEntered.await(5, SECONDS))
            assertTrue("launch must hold engine.lock inside admit", engineLockEntered.await(5, SECONDS))

            val started = System.nanoTime()
            dev.lelonio.square.data.SpotifyNetworkPolicy.setManual(true)
            val elapsedMs = (System.nanoTime() - started) / 1_000_000L
            assertTrue("offline observer blocked for ${elapsedMs}ms while real locks were held", elapsedMs < 500L)
            assertTrue(runCatching { lease.check() }.isFailure)

            releaseLocks.countDown()
            assertTrue(launchDone.await(5, SECONDS))
            assertTrue(stopFinished.await(5, SECONDS))
            assertTrue(s.launcher.specs.isEmpty())
            assertFalse(s.engine.status.value.running)
        } finally {
            releaseLocks.countDown()
            publisherThread?.join(5_000)
            launcherThread?.join(5_000)
            observer.close()
            SoloistSwitch.set(initialSwitch)
            dev.lelonio.square.data.SpotifyNetworkPolicy.setManual(wasManual)
            controllerScope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
            s.engine.stop()
        }
    }

    @Test
    fun concurrentRenewalCannotPrunePinnedBuildBeforeLauncherOpensIt() {
        val s = setup(listOf(running to 0), holding = true)
        val home = s.host.home
        val initialSha = requireNotNull(s.store.read().current).sha256
        s.store.confirmLaunch(initialSha)
        // Simulate two consecutive confirmed renewals arriving AFTER launch pinned initialSha
        // and BEFORE streamVerifiedBuild opens its binary file.
        s.launcher.beforeApproval = {
            val f2 = File(home, "r2").apply { writeText("renewal build two") }
            val sha2 = SoloistBuildStore.sha256(f2)
            s.store.install(f2, sha2, "L2")
            s.store.confirmLaunch(sha2)
            val f3 = File(home, "r3").apply { writeText("renewal build three") }
            val sha3 = SoloistBuildStore.sha256(f3)
            s.store.install(f3, sha3, "L3")
            // Even though current=sha3 and previous=sha2, initialSha is pinned by launchingSha!
            assertTrue(File(home, "build-$initialSha").isFile)
        }
        try {
            s.engine.start()
            waitFor("launched despite concurrent renewals") { s.engine.status.value.running }
            assertEquals(1, s.launcher.specs.size)
            assertEquals(initialSha, s.launcher.specs.single().build!!.first.sha256)
        } finally {
            s.engine.stop()
        }
        // After clean stop, initialSha is no longer running or launching, so prune removed it.
        assertFalse(File(home, "build-$initialSha").exists())
    }

    // ---- 14/12: connected by the PC, never reached by Fluidify (the S25) ------------------------

    private val pairLines = listOf("I [zeroconf] ZeroConf service on port 43210 path /zc")
    private val unanswered = listOf("I [api] api: websocket server listening on 127.0.0.1:39716")

    private fun Setup.home() = (host as Host).home
    private fun Setup.state() = File(home(), "engine.json").readText()

    /** The pairing process has exited 0 and its follower has finished with it (paired, restart scheduled). */
    private fun Setup.awaitPcSignIn() {
        waitFor("the PC's sign-in") { "\"paired\":true" in state() }
        synchronized(engine) {}
    }

    @Test
    fun `connected by the PC but never reached, Soloist stops and its session is kept until Retry`() {
        val s = setup(listOf(pairLines to 0, unanswered to 0), paired = false, answers = { emptyList() }, holdAfter = 1)
        val home = s.home()
        try {
            s.launcher.onStart = {
                if (s.launcher.specs.size == 1) File(home, "data/credentials.json").apply { parentFile?.mkdirs() }.writeText("fixture")
            }
            s.engine.startPairing()
            s.awaitPcSignIn()
            s.scope.advanceTimeBy(101)
            s.scope.runCurrent()
            assertEquals(2, s.launcher.specs.size)
            assertFalse(s.launcher.specs.last().pairing)
            s.engine.waitForLog("the control attempt") { s.socket.ports.isNotEmpty() }
            assertTrue("attempt still in progress", s.socket.callbacks.isNotEmpty())
            assertFalse(s.engine.accountConfirmed())

            s.scope.advanceTimeBy(SoloistEngine.PAIRING_TIMEOUT_MS)
            s.scope.runCurrent()
            // Stopped, not forgotten (Alessio's choice to confirm).
            assertFalse(s.launcher.processes.last().isAlive())
            assertFalse(s.engine.status.value.pairing)
            assertTrue(File(home, "data/credentials.json").isFile)
            assertTrue(s.engine.facts().unreachable)
            assertEquals(FallbackReason.NO_CONTROL, s.engine.decision().reason)
            val log = s.engine.diagnostics.dump()
            assertTrue(log, "pairing process ended: code 0, Soloist saved its session (1 files)" in log)
            assertTrue(log, SoloistDiagnostics.Event.NO_CONTROL.label in log)

            // Not started again by itself...
            s.engine.start()
            assertEquals(2, s.launcher.specs.size)
            // ...but on «Retry», with ten more minutes to be reached.
            s.engine.retry()
            assertFalse(s.engine.facts().unreachable)
            s.engine.start()
            assertEquals(3, s.launcher.specs.size)
            assertFalse(s.launcher.specs.last().pairing)
            s.engine.waitForLog("the second attempt") { s.socket.ports.size >= 2 }
            s.scope.advanceTimeBy(SoloistEngine.CONTROL_TIMEOUT_MS + 1)
            s.scope.runCurrent()
            assertFalse(s.launcher.processes.last().isAlive())
            assertTrue(s.engine.facts().unreachable)
            assertTrue(File(home, "data/credentials.json").isFile)

            // Signing out still deletes it all.
            (s.host as Host).user = null
            s.engine.onAppAccountChanged()
            assertFalse(File(home, "data").exists())
            assertFalse(s.engine.facts().unreachable)
        } finally {
            s.engine.stop()
        }
    }

    @Test
    fun `Soloist reached in time confirms the account and nothing is stopped`() {
        val s = setup(listOf(pairLines to 0, running to 0), paired = false, holdAfter = 1)
        try {
            s.engine.startPairing()
            s.awaitPcSignIn()
            s.scope.advanceTimeBy(101)
            s.scope.runCurrent()
            // The account is confirmed, then the pairing finished, on the log's thread.
            waitFor("confirmed") { s.engine.accountConfirmed() && !s.engine.status.value.pairing }
            s.scope.advanceTimeBy(SoloistEngine.PAIRING_TIMEOUT_MS + SoloistEngine.CONTROL_TIMEOUT_MS)
            s.scope.runCurrent()
            assertTrue(s.launcher.processes.last().isAlive())
            assertTrue("\"confirmed\":true" in s.state())
            assertFalse(s.engine.facts().unreachable)
            assertTrue(s.engine.diagnostics.dump().contains("control connection opened"))
        } finally {
            s.engine.stop()
        }
    }

    @Test
    fun `a pairing stopped after the PC's sign-in keeps the session, and the next start has its own ten minutes`() {
        val s = setup(listOf(pairLines to 0, unanswered to 0), paired = false, answers = { emptyList() }, holdAfter = 1)
        val home = s.home()
        try {
            s.engine.startPairing()
            s.awaitPcSignIn()
            File(home, "data/session").writeText("fixture")
            s.engine.stopPairing()
            assertFalse(s.engine.status.value.pairing)
            assertTrue(File(home, "data/session").isFile)
            assertEquals(FallbackReason.NOT_SIGNED_IN, s.engine.decision().reason)
            // The app opened again: playback, and the window to be reached.
            s.engine.start()
            assertEquals(2, s.launcher.specs.size)
            assertFalse(s.launcher.specs.last().pairing)
            s.scope.advanceTimeBy(SoloistEngine.CONTROL_TIMEOUT_MS + 1)
            s.scope.runCurrent()
            assertFalse(s.launcher.processes.last().isAlive())
            assertEquals(FallbackReason.NO_CONTROL, s.engine.decision().reason)
            assertTrue(File(home, "data/session").isFile)
        } finally {
            s.engine.stop()
        }
    }

    @Test
    fun `a pairing nobody answered is still forgotten whole`() {
        val s = setup(listOf(pairLines to 0), paired = false, answers = { emptyList() }, holding = true)
        val home = s.home()
        try {
            s.engine.startPairing()
            waitFor("the announcement") { s.engine.status.value.announced }
            File(home, "data/leftover").writeText("fixture")
            s.scope.advanceTimeBy(SoloistEngine.PAIRING_TIMEOUT_MS + 1)
            s.scope.runCurrent()
            assertFalse(File(home, "data").exists())
            assertFalse(s.engine.facts().unreachable)
            assertEquals(FallbackReason.NOT_SIGNED_IN, s.engine.decision().reason)
        } finally {
            s.engine.stop()
        }
    }

    @Test
    fun `Soloist's own words reach the page cleaned, and the last error is kept`() {
        val lines = listOf(
            "2026-12-14 14:21:40 E [cli] bad option -k $key",
            "2026-12-14 14:21:41 E [zeroconf] Unable to bind for alice at 192.168.1.20",
            "2026-12-14 14:21:42 W [net] slow answer from 10.0.0.2",
            "SQGUARD control bind matched family=ipv4 len=16 epoll=moved",
            "SQSECCOMP syscall=293",
        ) + running
        val s = setup(listOf(lines to 0))
        s.engine.start()
        val log = s.engine.diagnostics.dump()
        assertTrue(log, "process reported a problem: Unable to bind for [account] at [ip]" in log)
        assertTrue(log, "process warned: slow answer from [ip]" in log)
        assertTrue(log, "guard: control bind matched family=ipv4 len=16 epoll=moved" in log)
        assertTrue(log, "sandbox refused a system call: syscall 293" in log)
        assertTrue(log, "control connection attempt" in log && "control connection opened" in log)
        assertTrue(log, "exited: code 0, playback" in log)
        assertTrue(log, "account seen: same" in log)
        assertFalse(log, key in log)
        assertFalse(log, "alice" in log)
        assertFalse(log, "192.168" in log)
        assertEquals("Unable to bind for [account] at [ip]", s.engine.status.value.lastError)
    }

    @Test
    fun `a failed control connection says why, without an address`() {
        val failing = object : SoloistConnector {
            override fun connect(port: Int, onText: (String) -> Unit, onClosed: (Throwable?) -> Unit): SoloistChannel {
                // With an address in its words, as a connector's exception may have: it must not reach the log.
                onClosed(java.net.SocketTimeoutException("connect to 192.168.1.20 timed out"))
                return object : SoloistChannel {
                    override fun send(text: String) = false
                    override fun close() = Unit
                }
            }
        }
        val home = Files.createTempDirectory("soloist").toFile().apply { deleteOnExit() }
        val base = setup(listOf(running to 0), home = home, holding = true)
        val engine = SoloistEngine(
            host = base.host, keys = MemorySoloistKeyStore(ownedKey("alice")), store = base.store,
            launcher = base.launcher, connector = failing, announcer = base.announcer, strays = { 0 },
            diagnostics = SoloistDiagnostics(), scope = base.scope, clock = { base.scope.testScheduler.currentTime },
            background = { name, work -> if (name == "soloist-log") kotlin.concurrent.thread(isDaemon = true) { work() } else work() },
        )
        try {
            engine.start()
            waitFor("the failure") { "control connection failed" in engine.diagnostics.dump() }
            val log = engine.diagnostics.dump()
            assertTrue(log, "control connection failed: SocketTimeoutException: connect to [ip] timed out" in log)
            assertFalse(log, "192.168" in log)
            assertFalse(log, "control connection opened" in log)
        } finally {
            engine.stop()
        }
    }

    @Test fun playBeforeAuthenticationSupersedesAnUnsentPause() {
        val s = setup(listOf(running to 0), holding = true, answers = { emptyList() })
        try {
            s.engine.start()
            s.engine.waitForLog("socket") { s.socket.callbacks.isNotEmpty() }
            s.engine.requestFocusPause()
            s.engine.flushFocusPause()
            s.engine.onPlaySent()
            s.socket.callbacks.single().first("""{"type":"auth_state","logged_in":true,"is_active":true}""")
            assertFalse(SoloistMessages.pause() in s.socket.sent)
        } finally { s.engine.stop() }
    }

    @Test fun warmupRequiresLosslessAndAnAdmittedPairing() {
        val s = setup(emptyList())
        val host = s.host as Host
        assertTrue(s.engine.canWarmUp())
        host.selectedQuality = SoloistQuality.VERY_HIGH
        assertFalse(s.engine.canWarmUp())
        host.selectedQuality = SoloistQuality.LOSSLESS
        host.networkAllowed = false
        assertFalse(s.engine.canWarmUp())
        assertFalse(setup(emptyList(), paired = false).engine.canWarmUp())
        assertFalse(setup(emptyList(), user = null).engine.canWarmUp())
    }

    @Test fun theNamesOfTheSongsGoWithTheAccount() {
        val s = setup(listOf(running to 0), holding = true)
        try {
            s.engine.start()
            s.engine.waitForLog("socket") { s.socket.callbacks.isNotEmpty() }
            s.socket.callbacks.single().first("""{"type":"track_changed","item":{"uri":"spotify:track:abc","decorations":{"identity":{"name":"A song"}}}}""")
            assertEquals("A song", s.engine.named("spotify:track:abc")?.name)
            s.engine.forgetPairing()
            assertNull(s.engine.named("spotify:track:abc"))
        } finally { s.engine.stop() }
    }

    @Test fun debugPlayAndReplyContainOnlyPlaybackData() {
        val s = setup(listOf(running to 0), holding = true, fullLog = true)
        try {
            s.engine.start()
            s.engine.waitForLog("socket") { s.socket.callbacks.isNotEmpty() }
            val request = SoloistPlayRequest(listOf("spotify:track:abc", "spotify:track:def"), 1, 12345, false)
            val body = s.engine.connectPlay(request, false)
            assertFalse(body, "context://" in body)
            val linked = s.engine.connectPlay(request, true)
            assertEquals(SoloistMessages.connectPlay(request), linked)
            s.engine.connectPlay(request.copy(contextUri = "spotify:user:alice:collection"), true)
            s.socket.callbacks.single().first("""{"type":"queue_changed","upcoming":[{"item":{"uri":"spotify:track:next"}}]}""")
            s.socket.callbacks.single().first("""{"type":"playback_state","status":"playing","item":{"uri":"spotify:track:def"},"username":"alice"}""")
            s.socket.callbacks.single().first("""{"type":"error","message":"playback_error for alice"}""")
            repeat(3) {
                s.socket.callbacks.single().first("""{"type":"position_sync","position":{"position_ms":1234}}""")
                s.socket.callbacks.single().first("""{"type":"volume_changed","volume":40}""")
                s.socket.callbacks.single().first("""{"type":"lyrics_changed","owner":"alice"}""")
            }
            val log = File(s.home(), SoloistFullLog.NAME).readText()
            // The songs are numbered as the log meets them: the same one keeps its number.
            fun said(text: String) = text.replace("spotify:track:abc", "#1").replace("spotify:track:def", "#2")
            assertTrue(log, said(body) in log && said(linked) in log && "\"#3\"" in log &&
                "\"playback_state\",\"status\":\"playing\",\"uri\":\"#2\"" in log && "playback_error" in log)
            assertFalse(log, "alice" in log || "0123456789abcdef" in log || "spotify:" in log)
            // The types the S25 has never shown: their name, once.
            for (type in listOf("position_sync", "volume_changed", "lyrics_changed"))
                assertEquals(log, 1, log.split("{\"type\":\"$type\"}").size - 1)
        } finally { s.engine.stop() }
    }

    @Test
    fun `a test build keeps Soloist's whole output in its private file, the key masked, and forgetting deletes it`() {
        val lines = running + listOf("E [cli] bad option -k $key", "SQPCM 1 48000 2 alice", "E [audio] Pipewire initialization failed!!")
        val s = setup(listOf(lines to 0), fullLog = true)
        val file = File(s.home(), SoloistFullLog.NAME)
        s.engine.start()
        val text = file.readText()
        assertTrue(text, "start playback" in text && "exit code 0" in text)
        assertTrue(text, "SQPCM 1 48000 2" in text && "Pipewire initialization failed!!" in text)
        assertFalse(text, "alice" in text)
        assertFalse(text, key in text)
        s.engine.forgetPairing()
        assertFalse(file.exists())
    }

    @Test
    fun `a build that is not a test build never keeps it, and deletes one left behind`() {
        val home = Files.createTempDirectory("soloist").toFile().apply { deleteOnExit() }
        File(home, SoloistFullLog.NAME).writeText("old")
        File(home, "${SoloistFullLog.NAME}.1").writeText("older")
        val s = setup(listOf(running to 0), home = home)
        s.engine.start()
        assertEquals(1, s.launcher.specs.size)
        val play = SoloistPlayRequest(listOf("spotify:track:one"), 0, 0, false)
        assertEquals(SoloistMessages.connectPlay(play), s.engine.connectPlay(play, false))
        assertFalse(File(home, SoloistFullLog.NAME).exists())
        assertFalse(File(home, "${SoloistFullLog.NAME}.1").exists())
    }

    // ---- the review of 14/12 (Gemini 4 Neon) ----------------------------------------------------

    @Test
    fun `the ten minutes to be reached do not start again with each restart`() {
        // An unconfirmed session that cannot sign in: started again after 10 s, then every minute (CURL 6).
        val offline = listOf("E [http] CURL error: 6 (Could not resolve host)")
        val s = setup(listOf(offline to 0), holding = true, answers = { emptyList() })
        val home = s.home()
        File(home, "data").mkdirs()
        File(home, "data/credentials.json").writeText("fixture")
        fun retries() = s.engine.diagnostics.entries().count { it.message == SoloistDiagnostics.Event.NETWORK_RETRY.label }
        try {
            s.engine.start()
            s.engine.waitForLog("the first retry") { retries() == 1 }
            var waited = 0L
            while (!s.engine.facts().unreachable) {
                check(waited <= SoloistEngine.CONTROL_TIMEOUT_MS) {
                    "not stopped after ${waited / 1000} s and ${s.launcher.specs.size} starts: the restarts made the ten minutes start again"
                }
                s.scope.advanceTimeBy(30_000)
                s.scope.runCurrent()
                waited += 30_000
                if (!s.engine.facts().unreachable) s.engine.waitForLog("the restart's retry") { retries() == s.launcher.specs.size }
            }
            // Started again several times within the ten minutes, and stopped when they ended.
            assertTrue("${s.launcher.specs.size} starts", s.launcher.specs.size >= 5)
            assertFalse(s.launcher.processes.last().isAlive())
            assertTrue(File(home, "data/credentials.json").isFile)
            assertEquals(FallbackReason.NO_CONTROL, s.engine.decision().reason)
        } finally {
            s.engine.stop()
        }
    }

    @Test
    fun `ten minutes that end while a start waits for its approval stop it there, and nothing is started`() {
        // An unconfirmed session: its first start has ten minutes to be reached, then it exits by
        // itself, with no stop() that ends them.
        val s = setup(listOf(unanswered to 0), answers = { emptyList() })
        val host = s.host as Host
        val home = s.home()
        File(home, "data").mkdirs()
        File(home, "data/credentials.json").writeText("fixture")
        try {
            s.engine.start()
            assertEquals(1, s.launcher.specs.size)
            assertFalse(s.engine.facts().unreachable)
            // The next start passes the launch's own check in time; the ten minutes end while the
            // build is streamed, before the approval (final touches of 14/12).
            s.launcher.beforeApproval = { host.elapsed = { 100L + SoloistEngine.CONTROL_TIMEOUT_MS + 1 } }
            s.engine.start()
            assertEquals("a process approved after its ten minutes", 1, s.launcher.specs.size)
            assertFalse(s.engine.status.value.running)
            assertTrue(s.engine.facts().unreachable)
            assertEquals(FallbackReason.NO_CONTROL, s.engine.decision().reason)
            assertTrue(File(home, "data/credentials.json").isFile)
            val log = s.engine.diagnostics.dump()
            assertTrue(log, SoloistDiagnostics.Event.NO_CONTROL.label in log)
            assertFalse(log, SoloistDiagnostics.Event.START_FAILED.label in log)
            // Not started again by itself.
            s.launcher.beforeApproval = null
            s.engine.start()
            assertEquals(1, s.launcher.specs.size)
        } finally {
            s.engine.stop()
        }
    }

    @Test
    fun `Soloist that gives up after the PC's sign-in keeps the session`() {
        // The pairing exits 0 (the PC signed it in), then playback exits at once, twice: given up.
        val s = setup(listOf(pairLines to 0, emptyList<String>() to 1), paired = false, answers = { emptyList() })
        val home = s.home()
        s.launcher.onStart = {
            if (s.launcher.specs.size == 1) File(home, "data/credentials.json").apply { parentFile?.mkdirs() }.writeText("fixture")
        }
        s.engine.startPairing()
        assertTrue(s.state(), "\"paired\":true" in s.state())
        repeat(3) {
            s.scope.advanceTimeBy(SoloistCrashPolicy.RESTART_AFTER_MS + 1)
            s.scope.runCurrent()
        }
        assertTrue(s.engine.status.value.gaveUp)
        assertTrue(s.engine.status.value.pairing)
        // What the app asks again after any change: not a pairing nobody answered.
        s.engine.reevaluate()
        assertTrue(File(home, "data/credentials.json").isFile)
        assertFalse(s.engine.status.value.pairing)
        assertTrue(s.engine.facts().unreachable)
        // «Retry» starts it again, without a pairing.
        s.engine.retry()
        assertFalse(s.engine.status.value.gaveUp)
        assertFalse(s.engine.facts().unreachable)
    }

    @Test
    fun `Retry waits for a forgetting under way and never brings the session back`() {
        val s = setup(listOf(running to 0))
        File(s.home(), "engine.json").writeText("""{"paired":true,"owner":"${SoloistEngine.accountDigest("alice")}","unreachable":true}""")
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val retried = CountDownLatch(1)
        val forgetting = kotlin.concurrent.thread(isDaemon = true) {
            synchronized(s.engine) {
                entered.countDown()
                release.await(5, SECONDS)
                s.engine.forgetPairing()
            }
        }
        assertTrue(entered.await(5, SECONDS))
        val retrying = kotlin.concurrent.thread(isDaemon = true) {
            s.engine.retry()
            retried.countDown()
        }
        assertFalse("Retry did not wait for the engine's lock", retried.await(300, java.util.concurrent.TimeUnit.MILLISECONDS))
        release.countDown()
        forgetting.join(5_000)
        retrying.join(5_000)
        assertTrue(retried.await(5, SECONDS))
        assertFalse(s.state(), "\"paired\":true" in s.state())
        assertFalse(s.engine.facts().signedIn)
    }

    @Test
    fun `Retry leaves the state of another account alone`() {
        val s = setup(listOf(running to 0), user = "bob")
        val alice = """{"paired":true,"owner":"${SoloistEngine.accountDigest("alice")}","unreachable":true}"""
        File(s.home(), "engine.json").writeText(alice)
        s.engine.retry()
        assertEquals(alice, s.state())
    }

    private class FailingSocket(val now: () -> Long) : SoloistConnector {
        val attempts = java.util.Collections.synchronizedList(mutableListOf<Long>())
        @Volatile var waiting = false
        override val busy: Boolean get() = waiting
        override fun connect(port: Int, onText: (String) -> Unit, onClosed: (Throwable?) -> Unit): SoloistChannel {
            attempts += now()
            onClosed(java.io.IOException("Connection refused"))
            return object : SoloistChannel {
                override fun send(text: String) = false
                override fun close() = Unit
            }
        }
    }

    private fun failingEngine(socket: (TestScope) -> FailingSocket): Pair<SoloistEngine, Pair<TestScope, FailingSocket>> {
        val home = Files.createTempDirectory("soloist").toFile().apply { deleteOnExit() }
        val base = setup(listOf(running to 0), home = home, holding = true)
        val failing = socket(base.scope)
        val engine = SoloistEngine(
            host = base.host, keys = MemorySoloistKeyStore(ownedKey("alice")), store = base.store,
            launcher = base.launcher, connector = failing, announcer = base.announcer, strays = { 0 },
            diagnostics = SoloistDiagnostics(), scope = base.scope, clock = { base.scope.testScheduler.currentTime },
            background = { name, work -> if (name == "soloist-log") kotlin.concurrent.thread(isDaemon = true) { work() } else work() },
        )
        return engine to (base.scope to failing)
    }

    @Test
    fun `a control socket that keeps failing is tried again less and less often`() {
        val (engine, rest) = failingEngine { scope -> FailingSocket { scope.testScheduler.currentTime } }
        val (scope, socket) = rest
        try {
            engine.start()
            engine.waitForLog("the first attempt") { socket.attempts.isNotEmpty() }
            repeat(600) {
                scope.advanceTimeBy(100)
                scope.runCurrent()
            }
            // 14/12: one every half second, 120 a minute, and the log emptied in about 100 s.
            // Now 0.5, 1, 2, 4, 8, 16, 30 s apart: seven in the first minute.
            assertTrue("${socket.attempts.size} attempts in a minute", socket.attempts.size in 6..8)
            val gaps = socket.attempts.zipWithNext { a, b -> b - a }
            assertEquals(listOf(500L, 1_000L, 2_000L, 4_000L, 8_000L, 16_000L), gaps)
            val failures = engine.diagnostics.entries().count { it.message.startsWith(SoloistDiagnostics.Event.SOCKET_FAILED.label) }
            assertTrue("$failures failures", failures <= 8)
        } finally {
            engine.stop()
        }
    }

    @Test
    fun `no new control connection starts while an earlier one still waits`() {
        val (engine, rest) = failingEngine { scope -> FailingSocket { scope.testScheduler.currentTime } }
        val (scope, socket) = rest
        try {
            engine.start()
            engine.waitForLog("the first attempt") { socket.attempts.isNotEmpty() }
            // An abandoned connect still waits in the connector: nothing new for as long as it does.
            socket.waiting = true
            repeat(120) {
                scope.advanceTimeBy(1_000)
                scope.runCurrent()
            }
            assertEquals(1, socket.attempts.size)
            socket.waiting = false
            repeat(31) {
                scope.advanceTimeBy(1_000)
                scope.runCurrent()
            }
            // Free again: tried within the longest wait.
            assertTrue("${socket.attempts.size} attempts", socket.attempts.size >= 2)
            assertTrue(socket.attempts[1] >= 120_000)
        } finally {
            engine.stop()
        }
    }

    @Test
    fun `the whole log stays deleted after Forget, whatever the run still had to write`() {
        val pipe = PipedOutputStream()
        val s = setup(listOf(emptyList<String>() to 0), holding = true, fullLog = true)
        s.launcher.input = PipedInputStream(pipe, 64 * 1024)
        val file = File(s.home(), SoloistFullLog.NAME)
        try {
            s.engine.start()
            pipe.write("I [session] logged in as alice\n".toByteArray())
            pipe.flush()
            waitFor("the whole log") { file.isFile && "logged in as" in file.readText() }
            synchronized(s.engine) {
                // A line read while «Forget» is under way: its event waits for the engine, then the run ends.
                pipe.write("I [audio] codec: flac\n".toByteArray())
                pipe.flush()
                waitFor("the line read") { "codec: flac" in file.readText() }
                s.engine.forgetPairing()
            }
            // Soloist's output ends: the reader stops, and the run writes its exit.
            pipe.close()
            assertTrue("the log follower did not finish", s.launcher.finished.await(5, SECONDS))
            assertFalse("the whole log came back after Forget", file.exists())
        } finally {
            s.engine.stop()
        }
    }

    // ---- the re-check of 14/12 (Gemini 4 Neon, NEON-2) ------------------------------------------

    @Test
    fun `the phone's name never reaches the page, not even in part`() {
        val lines = listOf("2026-12-14 14:21:41 E [zeroconf] Unable to register Telefono di Marta · Soloist (Fluidify)") + running
        val s = setup(listOf(lines to 0))
        (s.host as Host).device = "Telefono di Marta"
        s.engine.start()
        assertEquals("Unable to register [device name] · Soloist (Fluidify)", s.engine.status.value.lastError)
        val log = s.engine.diagnostics.dump()
        assertFalse(log, "Marta" in log)
        // As the page copies it, with the phone's name to leave out: no piece of it is left to find.
        val copied = SoloistShareableLog.dump(s.engine.diagnostics.entries(), account = null, names = listOf("Telefono di Marta"))
        assertFalse(copied, "Marta" in copied)
    }

    @Test
    fun `the name the listener gave the phone is left out whole as well`() {
        val lines = listOf("2026-12-14 14:21:41 E [zeroconf] Unable to register Studio di Marta, retry in 2 s") + running
        val s = setup(listOf(lines to 0))
        (s.host as Host).phone = "Studio di Marta"
        s.engine.start()
        assertEquals("Unable to register [device name], retry in 2 s", s.engine.status.value.lastError)
    }

    private fun Setup.keepSession() {
        File(home(), "data").mkdirs()
        File(home(), "data/credentials.json").writeText("fixture")
    }

    @Test
    fun `a stop from outside ends the ten minutes, and the next start has ten of its own`() {
        val s = setup(listOf(unanswered to 0), holding = true, answers = { emptyList() })
        s.keepSession()
        try {
            s.engine.start()
            assertEquals(1, s.launcher.specs.size)
            s.scope.advanceTimeBy(60_000)
            s.scope.runCurrent()
            // Offline by hand, Soloist turned off in the Lab, the service released: a stop from outside.
            s.engine.stop()
            s.scope.advanceTimeBy(SoloistEngine.CONTROL_TIMEOUT_MS + 60_000)
            s.scope.runCurrent()
            assertFalse(s.engine.facts().unreachable)
            s.engine.start()
            assertEquals(2, s.launcher.specs.size)
            s.scope.advanceTimeBy(60_000)
            s.scope.runCurrent()
            // Not stopped at once for ten minutes that ended while it was off.
            assertTrue(s.launcher.processes.last().isAlive())
            assertFalse(s.engine.facts().unreachable)
            // Its own ten minutes still end.
            s.scope.advanceTimeBy(SoloistEngine.CONTROL_TIMEOUT_MS)
            s.scope.runCurrent()
            assertFalse(s.launcher.processes.last().isAlive())
            assertTrue(s.engine.facts().unreachable)
            assertTrue(File(s.home(), "data/credentials.json").isFile)
        } finally {
            s.engine.stop()
        }
    }

    @Test
    fun `ten minutes that end while a restart waits stop it there, and no Soloist is started for nothing`() {
        val s = setup(listOf(unanswered to 0), holding = true, answers = { emptyList() })
        s.keepSession()
        try {
            s.engine.start()
            s.scope.advanceTimeBy(SoloistEngine.CONTROL_TIMEOUT_MS - 1_000)
            s.scope.runCurrent()
            assertTrue(s.launcher.processes.last().isAlive())
            // Soloist ends on its own a second before the ten minutes (the system took its memory):
            // started again in two seconds, after them.
            s.launcher.processes.last().kill()
            waitFor("the exit") { "exited: code 143" in s.engine.diagnostics.dump() }
            synchronized(s.engine) {}
            s.scope.advanceTimeBy(1_001)
            s.scope.runCurrent()
            // Stopped when the ten minutes ended, while the restart waited.
            assertTrue(s.engine.facts().unreachable)
            assertEquals(FallbackReason.NO_CONTROL, s.engine.decision().reason)
            s.scope.advanceTimeBy(SoloistCrashPolicy.RESTART_AFTER_MS + 1)
            s.scope.runCurrent()
            // And no 33 MB process started only to be stopped.
            assertEquals(1, s.launcher.specs.size)
            assertTrue(File(s.home(), "data/credentials.json").isFile)
        } finally {
            s.engine.stop()
        }
    }

    private class SpeakingSocket(val now: () -> Long, val speaksAt: Int) : SoloistConnector {
        val attempts = java.util.Collections.synchronizedList(mutableListOf<Long>())
        override fun connect(port: Int, onText: (String) -> Unit, onClosed: (Throwable?) -> Unit): SoloistChannel {
            attempts += now()
            // This once Soloist says something on the channel before it drops.
            if (attempts.size == speaksAt) onText("""{"type":"pong"}""")
            onClosed(java.io.IOException("Connection reset"))
            return object : SoloistChannel {
                override fun send(text: String) = false
                override fun close() = Unit
            }
        }
    }

    @Test
    fun `the waits between tries go back to the first once Soloist speaks on the channel`() {
        val home = Files.createTempDirectory("soloist").toFile().apply { deleteOnExit() }
        val base = setup(listOf(running to 0), home = home, holding = true)
        val socket = SpeakingSocket({ base.scope.testScheduler.currentTime }, speaksAt = 5)
        val engine = SoloistEngine(
            host = base.host, keys = MemorySoloistKeyStore(ownedKey("alice")), store = base.store,
            launcher = base.launcher, connector = socket, announcer = base.announcer, strays = { 0 },
            diagnostics = SoloistDiagnostics(), scope = base.scope, clock = { base.scope.testScheduler.currentTime },
            background = { name, work -> if (name == "soloist-log") kotlin.concurrent.thread(isDaemon = true) { work() } else work() },
        )
        try {
            engine.start()
            engine.waitForLog("the first attempt") { socket.attempts.isNotEmpty() }
            repeat(300) {
                base.scope.advanceTimeBy(100)
                base.scope.runCurrent()
            }
            val gaps = socket.attempts.zipWithNext { a, b -> b - a }
            assertTrue("$gaps", gaps.size >= 6)
            // 0.5, 1, 2, 4 s: longer each time, until the fifth try, on which Soloist spoke...
            assertEquals(listOf(500L, 1_000L, 2_000L, 4_000L), gaps.take(4))
            // ...then the first wait again, and longer from there.
            assertEquals("$gaps", SoloistEngine.SOCKET_RETRY_FIRST_MS, gaps[4])
            assertTrue("$gaps", gaps[5] > gaps[4])
        } finally {
            engine.stop()
        }
    }

    @Test
    fun `the remote brake on the build during the pairing forgets the session, with Soloist already stopped`() {
        // As «Soloist that gives up after the PC's sign-in»: paired, not reached, given up, still pairing.
        val s = setup(listOf(pairLines to 0, emptyList<String>() to 1), paired = false, answers = { emptyList() })
        val home = s.home()
        s.launcher.onStart = {
            if (s.launcher.specs.size == 1) File(home, "data/credentials.json").apply { parentFile?.mkdirs() }.writeText("fixture")
        }
        s.engine.startPairing()
        repeat(3) {
            s.scope.advanceTimeBy(SoloistCrashPolicy.RESTART_AFTER_MS + 1)
            s.scope.runCurrent()
        }
        assertTrue(s.engine.status.value.gaveUp)
        assertTrue(s.engine.status.value.pairing)
        // The brake on this build, between two restarts: S8 forgets everything, as for a running Soloist.
        val sha = requireNotNull(s.store.read().current).sha256
        (s.host as Host).remotePolicy = SoloistRemotePolicy(blockedSha256 = setOf(sha))
        s.engine.reevaluate()
        assertFalse(File(home, "data").exists())
        assertFalse(s.engine.status.value.pairing)
        assertFalse(s.engine.facts().unreachable)
        assertFalse(s.engine.facts().signedIn)
    }

    /** R-5 (21/12): the phone leaves the Wi-Fi, and the name servers of home stay in Soloist's file. */
    @Test fun aNetworkChangeRewritesTheNameServers() {
        val s = setup(listOf(running to 0), holding = true)
        try {
            s.engine.start()
            waitFor("running") { s.engine.status.value.running }
            val host = s.host as Host
            val before = host.resolverWrites
            s.engine.checkQuality() // what SoloistLink.onNetwork asks for
            assertEquals(before + 1, host.resolverWrites)
        } finally { s.engine.stop() }
    }

    /** R-17 (21/12): one "not signed in" is not the end of a pairing made from a PC. */
    @Test fun oneWordOfBeingSignedOutKeepsThePairing() {
        val s = signedOut { true }
        try {
            // Signed in again after its new start, whatever comes next.
            waitFor("signed in again") { s.engine.accountConfirmed() }
            s.scope.advanceTimeBy(10 * 60_000)
            assertTrue(s.state(), s.state().contains("\"paired\":true"))
            assertEquals(2, s.launcher.processes.size)
        } finally { s.engine.stop() }
    }

    @Test fun aSoloistThatStaysSignedOutIsForgotten() {
        val s = signedOut { false }
        try {
            s.scope.advanceTimeBy(50_000)
            assertTrue(s.state(), s.state().contains("\"paired\":true"))
            s.scope.advanceTimeBy(20_000)
            assertFalse(s.state(), s.state().contains("\"paired\":true"))
        } finally { s.engine.stop() }
    }

    @Test fun withoutANetworkNoSignOutIsBelieved() {
        val s = signedOut(online = false) { false }
        try {
            s.scope.advanceTimeBy(60 * 60_000)
            assertTrue(s.state(), s.state().contains("\"paired\":true"))
            assertEquals("nothing to start again for without a network", 1, s.launcher.processes.size)
            (s.host as Host).online = true
            // It has some seconds to sign in by itself, with the music it has in memory (D-3).
            s.scope.advanceTimeBy(14_000)
            assertEquals(1, s.launcher.processes.size)
            assertTrue(s.engine.mayBeHeard())
            s.scope.advanceTimeBy(6_001)
            assertEquals(2, s.launcher.processes.size)
            assertFalse(s.engine.mayBeHeard())
        } finally { s.engine.stop() }
    }

    /** A-16: gone silent in the gap, Soloist starts over with the network and not before, and once. */
    @Test fun aSoloistGoneSilentStartsOverWithTheNetwork() {
        val s = setup(listOf(running to 0, running to 0, running to 0), holding = true)
        val host = s.host as Host
        try {
            s.engine.start()
            waitFor("signed in") { s.engine.accountConfirmed() }
            host.online = false
            repeat(3) {
                s.engine.restartSilent()
                s.engine.checkQuality()
            }
            assertEquals("started with no network", 1, s.launcher.processes.size)
            // The new network is not for lossless: one start is enough for both.
            host.selectedQuality = SoloistQuality.VERY_HIGH
            host.online = true
            s.engine.checkQuality()
            assertEquals(2, s.launcher.processes.size)
            waitFor("signed in again") { s.engine.accountConfirmed() }
            s.engine.checkQuality()
            assertEquals(2, s.launcher.processes.size)
        } finally { s.engine.stop() }
    }

    /** With no network, «not signed in» does not silence the music it still has: nobody else can be in that run. */
    @Test fun theMusicInMemoryIsHeardThoughSoloistSaysItIsOut() {
        val s = signedOut(online = false) { true }
        val host = s.host as Host
        try {
            assertFalse(s.engine.accountConfirmed())
            assertTrue(s.engine.mayBeHeard())
            // Another account in the app, or offline chosen by hand: not a sound more.
            host.user = "bob"
            assertFalse(s.engine.mayBeHeard())
            host.user = "alice"
            host.networkAllowed = false
            assertFalse(s.engine.mayBeHeard())
            host.networkAllowed = true
            assertTrue(s.engine.mayBeHeard())
            // The network is back: it has a while to sign in, and then the account has to be confirmed (D-3).
            host.online = true
            s.engine.checkQuality()
            assertTrue(s.engine.mayBeHeard())
            host.user = "bob"
            assertFalse(s.engine.mayBeHeard())
            host.user = "alice"
            s.scope.advanceTimeBy(20_001)
            waitFor("signed in again") { s.engine.accountConfirmed() }
            assertTrue(s.engine.mayBeHeard())
        } finally { s.engine.stop() }
        assertFalse(s.engine.mayBeHeard())
    }

    /** A2-5: the same word said twice does not take the music in memory back. */
    @Test fun beingOutSaidTwiceDoesNotSilenceTheMusicInMemory() {
        val s = signedOut(online = false) { true }
        try {
            repeat(2) {
                s.socket.callbacks.last().first("""{"type":"auth_state","logged_in":false,"is_active":false}""")
                assertTrue(s.engine.mayBeHeard())
            }
            // Nor is a run with music in memory started over for a network error.
            assertEquals(1, s.launcher.processes.size)
        } finally { s.engine.stop() }
    }

    /** A2-1: whoever may be heard can be paused and played again; with the network, not before the account is confirmed. */
    @Test fun theMusicInMemoryTakesPauseAndPlay() {
        val s = signedOut(online = false) { false }
        val host = s.host as Host
        try {
            assertTrue(s.engine.send(SoloistMessages.pause()))
            assertTrue(s.engine.send(SoloistMessages.play()))
            host.user = "bob"
            assertFalse("another account's app", s.engine.send(SoloistMessages.play()))
            host.user = "alice"
            host.online = true
            s.scope.advanceTimeBy(20_001)
            assertFalse(s.engine.send(SoloistMessages.play()))
        } finally { s.engine.stop() }
    }

    /** The same said with a network there may be a sign-out: silence at once, and a network lost later is no excuse. */
    @Test fun aSignOutWithANetworkIsSilence() {
        val s = signedOut { false }
        try {
            assertFalse(s.engine.mayBeHeard())
            (s.host as Host).online = false
            s.engine.checkQuality()
            assertFalse(s.engine.mayBeHeard())
        } finally { s.engine.stop() }
    }

    /** The log of a gap: what Soloist says, with states and times, and nothing of the song or of the person. */
    @Test fun aGapIsWrittenDownWithoutNames() {
        val s = setup(listOf(running to 0), holding = true, fullLog = true)
        val host = s.host as Host
        try {
            s.engine.start()
            waitFor("signed in") { s.engine.accountConfirmed() }
            val says = s.socket.callbacks.last().first
            fun state(status: String) = says("""{"type":"playback_state","status":"$status","item":{"uri":"spotify:track:secret","name":"A name"}}""")
            state("playing")
            var quiet = 0L
            s.engine.quietMs = { quiet }
            host.online = false
            s.engine.checkQuality()
            state("playing")
            quiet = 2_500
            state("buffering")
            says("""{"type":"auth_state","logged_in":false}""")
            state("spotify:track:secret")
            host.online = true
            quiet = 0
            says("""{"type":"auth_state","logged_in":true}""")
            state("playing")
            val lines = File(host.home, SoloistFullLog.NAME).readLines().filter { "gap:" in it }.map { it.substringAfter("gap: ") }
            assertEquals(listOf(
                "Soloist says (the network changes), network=no signed_in=yes quiet_ms=0",
                "Soloist says playing, network=no signed_in=yes quiet_ms=0",
                "Soloist says buffering, network=no signed_in=yes quiet_ms=2500",
                "Soloist says not signed in, network=no signed_in=no quiet_ms=2500",
                "Soloist says another state, network=no signed_in=no quiet_ms=2500",
                "Soloist says signed in, network=yes signed_in=yes quiet_ms=0, over",
            ), lines)
        } finally { s.engine.stop() }
    }

    /** A Soloist that was in and says it is out; [again] is what it says at its next start. */
    private fun signedOut(online: Boolean = true, again: () -> Boolean): Setup {
        var starts = 0
        val s = setup(listOf(running to 0, running to 0, running to 0), holding = true, answers = {
            if (it != "open") emptyList()
            else listOf("""{"type":"auth_state","logged_in":${starts++ == 0 || again()},"is_active":false}""")
        })
        s.engine.start()
        waitFor("signed in") { s.engine.accountConfirmed() }
        (s.host as Host).online = online
        s.socket.callbacks.last().first("""{"type":"auth_state","logged_in":false}""")
        s.scope.runCurrent()
        return s
    }

    /** R-7 (21/12): the channel stays down, nothing plays, and nobody started Soloist again. */
    @Test fun aChannelThatStaysDownStartsSoloistAgainUnlessItPlays() {
        for (playing in listOf(false, true)) {
            var open = true
            val s = setup(listOf(running to 0, running to 0), holding = true, answers = {
                if (it == "open" && open) listOf("""{"type":"auth_state","logged_in":true,"is_active":false}""") else emptyList()
            })
            try {
                s.engine.holdRestarts = { true }
                s.engine.start()
                waitFor("signed in") { s.engine.accountConfirmed() }
                s.socket.callbacks.last().first("""{"type":"playback_changed","status":"${if (playing) "playing" else "paused"}"}""")
                open = false
                s.socket.callbacks.last().second(null)
                s.scope.advanceTimeBy(14_000)
                assertEquals(1, s.launcher.processes.size)
                s.scope.advanceTimeBy(60_000)
                assertEquals(if (playing) 1 else 2, s.launcher.processes.size)
            } finally { s.engine.stop() }
        }
    }

    /** A gap of the network's is not a network that cannot carry the quality chosen. */
    @Test fun withoutANetworkNothingIsDecidedAboutTheQuality() {
        val s = setup(listOf(running to 0, running to 0), holding = true)
        try {
            s.engine.start()
            waitFor("signed in") { s.engine.accountConfirmed() }
            val host = s.host as Host
            host.online = false
            host.selectedQuality = SoloistQuality.VERY_HIGH
            val written = host.resolverWrites
            s.engine.checkQuality()
            assertFalse(s.engine.qualityWaits)
            assertEquals(written, host.resolverWrites)
            assertEquals(1, s.launcher.processes.size)
            host.online = true
            s.engine.holdRestarts = { true }
            s.engine.checkQuality()
            assertTrue(s.engine.qualityWaits)
            assertEquals(1, s.launcher.processes.size)
            s.engine.holdRestarts = { false }
            s.engine.onReleasedFront()
            assertFalse(s.engine.qualityWaits)
            assertEquals(2, s.launcher.processes.size)
        } finally { s.engine.stop() }
    }

    private class FaultyVaultKeystore(
        private val inner: dev.antigravity.fluidengine.vault.MemoryVaultKeystore,
    ) : dev.antigravity.fluidengine.vault.VaultKeystore by inner {
        @Volatile var failWith: dev.antigravity.fluidengine.vault.VaultException? = null
        override fun contains(alias: String): Boolean {
            failWith?.let { throw it }
            return inner.contains(alias)
        }
        override fun delete(alias: String) {
            failWith?.let { throw it }
            inner.delete(alias)
        }
        override fun createSecretKey(alias: String, spec: dev.antigravity.fluidengine.vault.VaultKeySpec) =
            failWith?.let { throw it } ?: inner.createSecretKey(alias, spec)
        override fun aesEncrypt(alias: String) =
            failWith?.let { throw it } ?: inner.aesEncrypt(alias)
        override fun aesDecrypt(alias: String, iv: ByteArray) =
            failWith?.let { throw it } ?: inner.aesDecrypt(alias, iv)
    }

    private fun vaultKeySetup(): Triple<File, FaultyVaultKeystore, Pair<dev.antigravity.fluidengine.vault.VaultSection, VaultSoloistKeyStore>> {
        val dir = Files.createTempDirectory("soloist-vault").toFile().apply { deleteOnExit() }
        val inner = dev.antigravity.fluidengine.vault.MemoryVaultKeystore()
        val keystore = FaultyVaultKeystore(inner)
        val vault = dev.antigravity.fluidengine.vault.FluidVault.create(dir, keystore)
        val section = vault.section("soloist", dev.antigravity.fluidengine.vault.VaultAccess.Device())
        val keys = VaultSoloistKeyStore(section)
        return Triple(dir, keystore, section to keys)
    }

    @Test
    fun lostPhoneKeyAllowsSavingRemovingAndClearingKey() = kotlinx.coroutines.runBlocking {
        val dir = Files.createTempDirectory("soloist-vault-lost").toFile().apply { deleteOnExit() }
        val keystore = dev.antigravity.fluidengine.vault.MemoryVaultKeystore()
        val section = dev.antigravity.fluidengine.vault.FluidVault.create(dir, keystore)
            .section("soloist", dev.antigravity.fluidengine.vault.VaultAccess.Device())
        val keys = VaultSoloistKeyStore(section)
        val initial = setup(listOf(running to 0), paired = false, keyStore = keys)
        assertTrue(initial.engine.setKey("old-key") { true })
        assertEquals(ownedKey("alice", "old-key"), keys.get())

        // Simulate phone change / Keystore wipe on a fresh process: files remain on disk, Keystore key is gone.
        keystore.wipe()
        section.lock()
        val afterWipe = setup(listOf(running to 0), paired = false, home = initial.host.home, keyStore = keys)
        assertTrue(runCatching { keys.get() }.exceptionOrNull() is dev.antigravity.fluidengine.vault.VaultException.Invalidated)
        assertFalse(afterWipe.engine.facts().hasKey)

        // Saving a new key recovers cleanly.
        assertTrue(afterWipe.engine.setKey("new-key") { true })
        assertEquals(ownedKey("alice", "new-key"), keys.get())
        assertTrue(afterWipe.engine.facts().hasKey)

        // Removing the key via setKey(null) («Togli») recovers cleanly when key is lost.
        keystore.wipe()
        section.lock()
        assertTrue(afterWipe.engine.setKey(null) { true })
        assertNull(keys.get())
        assertFalse(afterWipe.engine.facts().hasKey)

        // clearKey() also recovers cleanly when key is lost.
        assertTrue(afterWipe.engine.setKey("again-key") { true })
        keystore.wipe()
        section.lock()
        afterWipe.engine.clearKey()
        assertNull(keys.get())
        assertFalse(afterWipe.engine.facts().hasKey)
    }

    @Test
    fun corruptVaultRecordOrValuesAllowSavingRemovingAndClearingKey() = kotlinx.coroutines.runBlocking {
        val (dir, _, pair) = vaultKeySetup()
        val (section, keys) = pair
        val initial = setup(listOf(running to 0), paired = false, keyStore = keys)
        assertTrue(initial.engine.setKey("old-key") { true })

        // Corrupt section record (`soloist.key`) -> VaultException.CorruptSection on a fresh engine.
        File(dir, "soloist.key").writeBytes(byteArrayOf(1, 2, 3, 4))
        section.lock()
        val afterCorrupt = setup(listOf(running to 0), paired = false, home = initial.host.home, keyStore = keys)
        assertTrue(runCatching { keys.get() }.exceptionOrNull() is dev.antigravity.fluidengine.vault.VaultException.CorruptSection)
        assertFalse(afterCorrupt.engine.facts().hasKey)
        assertTrue(afterCorrupt.engine.setKey("after-corrupt-section") { true })
        assertEquals(ownedKey("alice", "after-corrupt-section"), keys.get())
        assertTrue(afterCorrupt.engine.facts().hasKey)

        // Corrupt section record + setKey(null) («Togli»).
        File(dir, "soloist.key").writeBytes(byteArrayOf(5, 6, 7, 8))
        section.lock()
        assertTrue(afterCorrupt.engine.setKey(null) { true })
        assertNull(keys.get())

        // Corrupt section record + clearKey().
        assertTrue(afterCorrupt.engine.setKey("before-clear") { true })
        File(dir, "soloist.key").writeBytes(byteArrayOf(9, 10, 11, 12))
        section.lock()
        afterCorrupt.engine.clearKey()
        assertNull(keys.get())

        // Corrupt values file (`soloist/values.fv`) -> VaultException.Corrupt.
        assertTrue(afterCorrupt.engine.setKey("before-corrupt-values") { true })
        File(dir, "soloist/values.fv").writeBytes(byteArrayOf(42, 43, 44, 45))
        section.lock()
        val valuesError = runCatching { keys.get() }.exceptionOrNull()
        assertTrue(valuesError is dev.antigravity.fluidengine.vault.VaultException.Corrupt &&
            valuesError !is dev.antigravity.fluidengine.vault.VaultException.CorruptSection)
        assertTrue(afterCorrupt.engine.setKey("after-corrupt-values") { true })
        assertEquals(ownedKey("alice", "after-corrupt-values"), keys.get())

        File(dir, "soloist/values.fv").writeBytes(byteArrayOf(42, 43, 44, 45))
        section.lock()
        assertTrue(afterCorrupt.engine.setKey(null) { true })
        assertNull(keys.get())

        assertTrue(afterCorrupt.engine.setKey("before-clear-values") { true })
        File(dir, "soloist/values.fv").writeBytes(byteArrayOf(42, 43, 44, 45))
        section.lock()
        afterCorrupt.engine.clearKey()
        assertNull(keys.get())
    }

    @Test
    fun transientInvalidationThatRecoversDuringResetKeepsOriginalKey() = kotlinx.coroutines.runBlocking {
        val dir = Files.createTempDirectory("soloist-vault-flap").toFile().apply { deleteOnExit() }
        val inner = dev.antigravity.fluidengine.vault.MemoryVaultKeystore()
        var failReadsLeft = 2 // 1 for readKey(), 1 for putString(); then reset()'s keepIfTheKeyIsBack() succeeds.
        val flapping = object : dev.antigravity.fluidengine.vault.VaultKeystore by inner {
            override fun aesDecrypt(alias: String, iv: ByteArray): dev.antigravity.fluidengine.vault.VaultCipherOp {
                if (failReadsLeft > 0) {
                    failReadsLeft--
                    throw dev.antigravity.fluidengine.vault.VaultException.Invalidated(
                        dev.antigravity.fluidengine.vault.VaultInvalidation.KeyLost,
                    )
                }
                return inner.aesDecrypt(alias, iv)
            }
        }
        val section = dev.antigravity.fluidengine.vault.FluidVault.create(dir, flapping)
            .section("soloist", dev.antigravity.fluidengine.vault.VaultAccess.Device())
        val keys = VaultSoloistKeyStore(section)
        val s = setup(listOf(running to 0), paired = false, keyStore = keys)
        assertTrue(s.engine.setKey("precious-key") { true })
        section.lock()

        val err = runCatching { s.engine.setKey("replacement-key") { true } }.exceptionOrNull()
        assertTrue("reset must abort with Unavailable if key answers again, got $err",
            err is dev.antigravity.fluidengine.vault.VaultException.Unavailable)
        assertEquals(ownedKey("alice", "precious-key"), keys.get())
    }

    @Test
    fun unavailableOrUserLockedVaultFailsWithoutTouchingSavedKey() = kotlinx.coroutines.runBlocking {
        val (_, keystore, pair) = vaultKeySetup()
        val (section, keys) = pair
        val s = setup(listOf(running to 0), paired = false, keyStore = keys)
        assertTrue(s.engine.setKey("precious-key") { true })

        for (error in listOf(
            dev.antigravity.fluidengine.vault.VaultException.Unavailable(
                dev.antigravity.fluidengine.vault.VaultUnavailability.KeystoreError,
            ),
            dev.antigravity.fluidengine.vault.VaultException.UserLocked(),
        )) {
            keystore.failWith = error
            section.lock()
            val saveErr = runCatching { s.engine.setKey("replacement-key") { true } }.exceptionOrNull()
            assertTrue("expected Unavailable for $error, got $saveErr", saveErr is dev.antigravity.fluidengine.vault.VaultException.Unavailable)
            val removeErr = runCatching { s.engine.setKey(null) { true } }.exceptionOrNull()
            assertTrue("expected Unavailable on remove for $error, got $removeErr", removeErr is dev.antigravity.fluidengine.vault.VaultException.Unavailable)
            val clearErr = runCatching { s.engine.clearKey() }.exceptionOrNull()
            assertTrue("expected Unavailable on clearKey for $error, got $clearErr", clearErr is dev.antigravity.fluidengine.vault.VaultException.Unavailable)

            // Once Keystore recovers, the original key must still be intact and untouched.
            keystore.failWith = null
            assertEquals(ownedKey("alice", "precious-key"), keys.get())
            assertTrue(s.engine.facts().hasKey)
        }
    }
}
