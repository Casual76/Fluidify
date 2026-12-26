// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback.soloist

import android.content.Context
import dev.antigravity.fluidengine.vault.FluidVault
import dev.antigravity.fluidengine.vault.VaultAccess
import dev.antigravity.fluidengine.vault.VaultException
import dev.antigravity.fluidengine.vault.VaultSection
import java.io.File

/**
 * The listener's Soloist key, from Spotify's developer dashboard: personal,
 * never shared, never logged. Square keeps it in clear in `filesDir`; here it
 * is sealed with a Keystore key in the engine's vault (engine-vault, section
 * «soloist», this phone only, outside every backup), read only to start
 * Soloist and handed to it as its `-k` argument (Android hides one app's
 * processes, and so their command lines, from the others).
 */
interface SoloistKeyStore {
    /** The entire encrypted record, or null. Older versions stored only the secret here. */
    suspend fun get(): String?
    suspend fun set(record: String?)
}

class VaultSoloistKeyStore internal constructor(
    private val section: VaultSection,
) : SoloistKeyStore {
    constructor(context: Context) : this(FluidVault.get(context).section(SECTION, VaultAccess.Device()))

    override suspend fun get(): String? = section.values.getString(KEY)

    override suspend fun set(record: String?) {
        try {
            section.values.putString(KEY, record)
        } catch (error: VaultException) {
            if (!isUnrecoverableVaultError(error)) throw error
            section.reset()
            if (record != null) section.values.putString(KEY, record)
        }
    }

    companion object {
        private const val SECTION = "soloist"
        private const val KEY = "soloist.key"

        /** The old writer could leave this vault record before creating engine.json. */
        internal fun hasSavedRecord(context: Context): Boolean =
            File(context.noBackupFilesDir, "fluid-vault/${FluidVault.DefaultSection}/$SECTION/values.fv").isFile
    }
}

/**
 * True when the phone's Keystore key is permanently gone or the vault section/values are corrupt
 * (never for [VaultException.Unavailable] or [VaultException.UserLocked], where data may still be intact).
 */
internal fun isUnrecoverableVaultError(error: Throwable): Boolean =
    error is VaultException.Invalidated || error is VaultException.Corrupt

/** For tests and previews. */
class MemorySoloistKeyStore(private var record: String? = null) : SoloistKeyStore {
    override suspend fun get(): String? = record

    override suspend fun set(record: String?) {
        this.record = record
    }
}

internal class SoloistOwnedKey(val owner: String, val secret: String) {
    // A formerly valid bare key cannot contain a newline.
    fun encode(): String = "$owner\n$secret"

    companion object {
        private val digest = Regex("[0-9a-f]{64}")

        fun decode(record: String): SoloistOwnedKey? {
            val owner = record.substringBefore('\n')
            if (!digest.matches(owner)) return null
            val secret = record.substringAfter('\n', "")
            if (runCatching { SoloistKeys.normalize(secret) }.getOrNull() != secret) return null
            return SoloistOwnedKey(owner, secret)
        }
    }
}

object SoloistKeys {
    const val MAX_LENGTH = 512

    /**
     * The key as pasted, trimmed; null for none. Spotify does not document its
     * shape, so only what could not be one is refused: whitespace or control
     * characters inside (it is one command-line argument) and absurd lengths.
     */
    fun normalize(key: String?): String? {
        val trimmed = key?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        require(trimmed.length <= MAX_LENGTH) { "the key is too long" }
        require(trimmed.none { it.isWhitespace() || it.isISOControl() }) { "the key has spaces or control characters in it" }
        require(!trimmed.startsWith("-")) { "the key cannot start with a dash" }
        return trimmed
    }

    /**
     * [text] with every occurrence of [key] (and the `-k` argument after which it
     * goes) masked: for anything that may end in a log, the diagnostics or a
     * report.
     */
    fun redact(text: String, key: String?): String {
        var out = text
        if (!key.isNullOrEmpty() && key.length >= 4) out = out.replace(key, MASK)
        // Only as an argument of its own: not "-k" inside a longer word.
        return out.replace(Regex("""(?<!\S)(-k|--api-key)(\s+|=)\S+"""), "$1$2$MASK")
    }

    const val MASK = "‹chiave›"
}
