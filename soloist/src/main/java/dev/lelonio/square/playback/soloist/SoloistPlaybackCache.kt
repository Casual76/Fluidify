// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback.soloist

import java.io.File
import java.nio.file.FileVisitResult.CONTINUE
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes

enum class SoloistCacheResult { CLEARED, BUSY, ERROR }

/** The volatile playback directory only. Never follow a link to session data or another store. */
internal object SoloistPlaybackCache {
    fun inspect(home: File, clear: Boolean = false): Long {
        val cache = home.toPath().resolve("cache")
        if (Files.notExists(cache, NOFOLLOW_LINKS)) return 0L
        check(Files.isDirectory(cache, NOFOLLOW_LINKS))
        var bytes = 0L
        Files.walkFileTree(cache, object : SimpleFileVisitor<Path>() {
            override fun visitFile(file: Path, attrs: BasicFileAttributes): java.nio.file.FileVisitResult {
                if (attrs.isRegularFile) bytes += attrs.size()
                if (clear) Files.deleteIfExists(file)
                return CONTINUE
            }

            override fun postVisitDirectory(dir: Path, exc: java.io.IOException?): java.nio.file.FileVisitResult {
                if (exc != null) throw exc
                if (clear && dir != cache) Files.deleteIfExists(dir)
                return CONTINUE
            }
        })
        return bytes
    }
}
