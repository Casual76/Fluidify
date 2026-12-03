// SPDX-License-Identifier: GPL-3.0-or-later
// The stop (destroy, then destroyForcibly) and the hunt for a Soloist left
// running follow Square's SoloistEngine.stop and killStrays (6de91320).
package dev.lelonio.square.playback.soloist

import java.io.File
import java.io.InputStream
import java.util.concurrent.TimeUnit

/** How Soloist is started: the command, its environment and its working dir. */
data class SoloistLaunchSpec(
    val command: List<String>,
    val environment: Map<String, String>,
    val directory: File,
) {
    /**
     * Soloist's own arguments (after the launcher's `@BIN`) as they may be
     * shown or logged: the key masked, the home written `~`, short enough for
     * one line of the diagnostics.
     */
    fun printable(key: String?): String = SoloistKeys.redact(
        command.dropWhile { it != "@BIN" }.drop(1).joinToString(" ").replace(directory.path, "~"),
        key,
    )
}

/** A running Soloist. */
interface SoloistProcess {
    /** What it writes, stdout and stderr together. */
    val output: InputStream
    val pid: Int?
    fun isAlive(): Boolean
    fun waitFor(): Int
    fun waitFor(ms: Long): Boolean
    fun terminate()
    fun kill()
}

fun interface SoloistLauncher {
    fun start(spec: SoloistLaunchSpec): SoloistProcess
}

/** The real one: a child process of the app. */
object ProcessLauncher : SoloistLauncher {
    override fun start(spec: SoloistLaunchSpec): SoloistProcess {
        val builder = ProcessBuilder(spec.command).directory(spec.directory).redirectErrorStream(true)
        builder.environment().putAll(spec.environment)
        return JavaProcess(builder.start())
    }

    private class JavaProcess(private val process: Process) : SoloistProcess {
        override val output: InputStream get() = process.inputStream
        override val pid: Int? = Regex("""pid=(\d+)""").find(process.toString())?.groupValues?.get(1)?.toIntOrNull()
        override fun isAlive() = process.isAlive
        override fun waitFor() = process.waitFor()
        override fun waitFor(ms: Long) = process.waitFor(ms, TimeUnit.MILLISECONDS)
        override fun terminate() = process.destroy()
        override fun kill() {
            process.destroyForcibly()
        }
    }
}

object SoloistStop {
    const val GRACE_MS = 3_000L
    const val FORCE_MS = 2_000L

    /** Asks it to stop (SIGTERM, so it can save its session), then kills it if it has not. True when it is gone. */
    fun stop(process: SoloistProcess): Boolean {
        if (!process.isAlive()) return true
        process.terminate()
        if (runCatching { process.waitFor(GRACE_MS) }.getOrDefault(false)) return true
        process.kill()
        return runCatching { process.waitFor(FORCE_MS) }.getOrDefault(false)
    }
}

/**
 * Soloists left running that the app has lost track of (an earlier run of the
 * app killed while Soloist went on): one holds Soloist's data dir, and every
 * new run stops at once ("another process already using the data dir", exit
 * 1) until it is gone. Found in [proc] among the app's own processes (the only
 * ones it can see): the launcher or glibc's loader as the first argument and
 * this home's data dir among the others, or the pid Soloist writes to
 * `soloist.pid` in its data dir.
 */
class SoloistStrays(
    private val proc: File = File("/proc"),
    private val myPid: () -> Int = { android.os.Process.myPid() },
    private val signalKill: (Int) -> Unit = { android.os.Process.sendSignal(it, android.os.Process.SIGNAL_KILL) },
) {
    fun find(home: File): List<Int> {
        val data = File(home, "data").path
        val fromFile = runCatching { File(data, "soloist.pid").readText().trim().toInt() }.getOrNull()
        return proc.listFiles { f -> f.name.all(Char::isDigit) }.orEmpty().mapNotNull { dir ->
            val pid = dir.name.toIntOrNull() ?: return@mapNotNull null
            if (pid == myPid()) return@mapNotNull null
            val args = runCatching { String(File(dir, "cmdline").readBytes()).split('\u0000') }.getOrNull() ?: return@mapNotNull null
            val first = args.firstOrNull().orEmpty()
            val ours = first.endsWith("libsqlaunch.so") || first.endsWith("libsqld.so")
            pid.takeIf { ours && (args.any { it == data || it.startsWith("$data/") } || pid == fromFile) }
        }
    }

    /** Kills them and waits up to [waitMs] for them to go; returns how many there were. */
    fun killAll(home: File, waitMs: Long = 3_000L): Int {
        val found = find(home)
        if (found.isEmpty()) return 0
        found.forEach { runCatching { signalKill(it) } }
        val until = System.currentTimeMillis() + waitMs
        while (System.currentTimeMillis() < until && found.any { File(proc, "$it").exists() }) Thread.sleep(50)
        return found.size
    }
}

/** Soloist's own arguments, after the launcher's `@BIN` (documented flags, Square's values). */
object SoloistArgs {
    fun of(name: String, home: File, cacheMb: Long, key: String, initialVolume: Int = 100): List<String> = listOf(
        "-n", name,
        "-D", File(home, "data").path,
        "-C", File(home, "cache").path,
        "-z", cacheMb.coerceAtLeast(100).toString(),
        // Full volume: Fluidify moves Android's volume, never Soloist's samples.
        "-i", initialVolume.coerceIn(0, 100).toString(),
        // Port 0: the system picks one; Soloist says it in data/ws.port.
        "-w", "127.0.0.1:0",
        "-v",
        "-k", key,
    )

    /** The WebSocket port Soloist chose, from `data/ws.port` (removed when it stops). */
    fun readPort(home: File): Int? = runCatching {
        File(home, "data/ws.port").readText().trim().toInt().takeIf { it in 1..65535 }
    }.getOrNull()
}
