// SPDX-License-Identifier: GPL-3.0-or-later
// Adapted from Square (Lelonio, GPL-3.0-or-later): SoloistRuntime.kt at 62633757
// (fa0666d7, 1e8b5716, 1649147f, ae351ca4, 8e847e28). Not taken: the copy of
// anything staged in the external files dir (executable from there even in a
// release build), and the key kept in clear in filesDir.
package dev.lelonio.square.playback.soloist

import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import dev.lelonio.square.soloist.BuildConfig
import java.io.File

/**
 * Where Soloist and its runtime live, and the command that starts it.
 *
 * The runtime is Debian 13's glibc (loader, libc and the few libraries Soloist
 * links), patched for Android's app sandbox by soloist/runtime/tools/
 * rebuild_glibc.py, and four small programs of ours built from
 * soloist/runtime/c: the launcher (`libsqlaunch.so`, which runs Soloist from a
 * memfd), `libpulse.so.0` (`libsqpulse.so`, the audio, to the app), and the
 * seccomp net and its guard (`libsqaudit.so`, `libsqguard.so`). They ship in
 * the APK as native libraries and the installer extracts them to the native
 * library dir, the only place an app targeting API 29+ may run code from;
 * `lib/` in Soloist's home holds links to them under glibc's names.
 *
 * Soloist itself is Spotify's: never in the APK, downloaded by the phone from
 * Spotify's CDN ([SoloistDownload]) into [binary], and never run from
 * anywhere else (nothing from the external files dir, unlike Square).
 */
object SoloistRuntime {

    /** glibc's names for the libraries the APK installs under its own (Square's names, kept). */
    val LINKS: Map<String, String> = linkedMapOf(
        "ld-linux-aarch64.so.1" to "libsqld.so",
        "libc.so.6" to "libsqc.so",
        "libm.so.6" to "libsqm.so",
        "libpthread.so.0" to "libsqpthread.so",
        "libdl.so.2" to "libsqdl.so",
        "librt.so.1" to "libsqrt.so",
        "libgcc_s.so.1" to "libsqgcc.so",
        "libatomic.so.1" to "libsqatomic.so",
        "libpulse.so.0" to "libsqpulse.so",
    )

    /** Every library of the runtime: the eight above and the launcher and seccomp helpers. */
    val LIBRARIES: List<String> = LINKS.values.toList() + listOf("libsqlaunch.so", "libsqaudit.so", "libsqguard.so")

    fun home(context: Context) = File(context.filesDir, "soloist")

    /** Soloist's own binary, where it runs from. */
    fun binary(context: Context) = File(home(context), "soloist")

    fun nativeDir(context: Context) = File(context.applicationInfo.nativeLibraryDir)

    /**
     * Whether this build and this phone can run Soloist at all: a build made
     * with `-Pfluidify.soloist=true`, a 64-bit ARM phone (Spotify's binary and
     * the runtime are arm64 only, as in Square since ae351ca4) and the runtime
     * where the installer puts it.
     */
    /** Whether this build carries Soloist's runtime (`-Pfluidify.soloist=true`): a constant, no disk. */
    val packaged: Boolean get() = BuildConfig.SOLOIST_RUNTIME

    fun isSupported(context: Context): Boolean =
        BuildConfig.SOLOIST_RUNTIME &&
            Build.SUPPORTED_64_BIT_ABIS.contains("arm64-v8a") &&
            missingLibraries(nativeDir(context)).isEmpty()

    /** The runtime's libraries not found in [nativeDir]: empty when it is whole. */
    fun missingLibraries(nativeDir: File): List<String> = LIBRARIES.filterNot { File(nativeDir, it).isFile }

    /** Prepares Soloist's home: links, certificates, data and cache dirs. Returns the home. */
    fun install(context: Context): File {
        val dir = home(context)
        dir.mkdirs()
        linkLibraries(nativeDir(context), dir)
        writeCertificates(dir, CA_DIRS)
        File(dir, "data").mkdirs()
        File(dir, "cache").mkdirs()
        return dir
    }

    /**
     * `lib/` as glibc's loader looks for it: links to the native library dir,
     * which moves with every install of the APK, so they are made again when
     * it has. Mapping a library through a link maps the file it points to.
     */
    fun linkLibraries(nativeDir: File, home: File, link: (target: String, name: String) -> Unit = ::symlink) {
        val marker = File(home, "runtime.version")
        val lib = File(home, "lib")
        if (marker.isFile && marker.readText() == nativeDir.path && File(lib, "libc.so.6").exists()) return
        lib.deleteRecursively()
        lib.mkdirs()
        LINKS.forEach { (name, installed) ->
            runCatching { link(File(nativeDir, installed).path, File(lib, name).path) }
        }
        marker.writeText(nativeDir.path)
    }

    private fun symlink(target: String, name: String) = android.system.Os.symlink(target, name)

    /** Where Android keeps its trusted roots: the Conscrypt APEX (updatable), then the system's. */
    val CA_DIRS = listOf(File("/apex/com.android.conscrypt/cacerts"), File("/system/etc/security/cacerts"))

    /**
     * The phone's trusted roots, as the one bundle Soloist reads
     * (`SSL_CERT_FILE`): Android's store is a directory of PEM files, kept up
     * to date by the system. Only the system's roots, never the user's.
     */
    fun writeCertificates(home: File, dirs: List<File>) {
        val out = File(home, "ca.pem")
        val source = dirs.firstOrNull { it.isDirectory && !it.list().isNullOrEmpty() } ?: return
        val files = source.listFiles().orEmpty()
        val newest = files.maxOfOrNull { it.lastModified() } ?: 0
        if (out.isFile && out.length() > 0 && out.lastModified() >= newest) return
        val pem = StringBuilder()
        files.sortedBy { it.name }.forEach { file ->
            val text = runCatching { file.readText() }.getOrNull() ?: return@forEach
            val begin = text.indexOf(PEM_BEGIN)
            val end = text.indexOf(PEM_END)
            if (begin >= 0 && end > begin) pem.append(text, begin, end + PEM_END.length).append('\n')
        }
        if (pem.isNotEmpty()) {
            val tmp = File(home, "ca.pem.tmp")
            tmp.writeText(pem.toString())
            tmp.renameTo(out)
        }
    }

    private const val PEM_BEGIN = "-----BEGIN CERTIFICATE-----"
    private const val PEM_END = "-----END CERTIFICATE-----"

    /**
     * The line every run starts with: the launcher, which puts Soloist in a
     * memfd, then glibc's loader on it; Soloist's own arguments follow.
     */
    fun command(nativeDir: File, home: File, binary: File = File(home, "soloist")): List<String> = listOf(
        File(nativeDir, "libsqlaunch.so").path,
        binary.path,
        File(nativeDir, "libsqld.so").path,
        "--library-path", File(home, "lib").path,
        "@BIN",
    )

    /** The environment Soloist runs in (added to the app's own). */
    fun environment(nativeDir: File, home: File, tmp: File, fifo: File?): Map<String, String> = buildMap {
        // rseq is refused by the app sandbox's seccomp filter; glibc then
        // does without it (Square's README, "glibc patches").
        put("GLIBC_TUNABLES", "glibc.pthread.rseq=0")
        // Renamed for the launcher, which runs under Android's linker and
        // hands them to glibc's under their own names; see launch.c.
        put("SQ_LD_AUDIT", File(nativeDir, "libsqaudit.so").path)
        put("SQ_LD_PRELOAD", File(nativeDir, "libsqguard.so").path)
        put("SSL_CERT_FILE", File(home, "ca.pem").path)
        put("HOME", home.path)
        put("TMPDIR", tmp.path)
        if (fifo != null) put("SQUARE_PCM_FIFO", fifo.path)
    }

    /**
     * The name servers, where the patched libc looks for them: `r` in the
     * working dir (`/proc/self/cwd/r`), /etc/resolv.conf being a path Android
     * does not have. Soloist's working dir is its home.
     *
     * Written when Soloist starts, and again at every change of network while it
     * runs (R-5, 21/12): with the Wi-Fi's servers only, a phone that had left
     * home asked the router it had left behind. glibc looks at the file before
     * each search and reads it again when it is another one.
     */
    fun writeResolver(context: Context, home: File) {
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        val active = runCatching { connectivity?.activeNetwork }.getOrNull()
        val servers = runCatching {
            connectivity?.getLinkProperties(active)?.dnsServers?.mapNotNull { it.hostAddress }
        }.getOrNull().orEmpty()
        val file = File(home, "r")
        // No network at all says nothing of the next one: its own word will come.
        if (active == null && file.isFile) return
        replaceResolver(file, resolverText(servers))
    }

    /** [text] in [file], never half written: a new file under the same name, and only when it says something new. */
    internal fun replaceResolver(file: File, text: String) {
        if (runCatching { file.readText() }.getOrNull() == text) return
        val next = File(file.parentFile, "${file.name}.new")
        next.writeText(text)
        if (!next.renameTo(file)) {
            file.writeText(text)
            next.delete()
        }
    }

    /** resolv.conf for [servers] (scope ids dropped); public resolvers when Android gives none. */
    fun resolverText(servers: List<String>): String {
        val clean = servers.map { it.substringBefore('%').trim() }.filter { it.isNotEmpty() }.distinct()
        return clean.ifEmpty { FALLBACK_DNS }.joinToString("") { "nameserver $it\n" }
    }

    /** As Square: Cloudflare's, only when the active network says nothing. */
    val FALLBACK_DNS = listOf("1.1.1.1", "1.0.0.1")
}
