// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.auth

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.io.File
import java.io.IOException
import java.security.Key
import java.security.KeyStore
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Opens an encrypted file of tokens, and never takes the app down with it.
 *
 * A file that this phone's key does not open (it came from another phone, or is damaged) is copied where nothing
 * carries it away, and begun anew: from there on it is a session that has expired. When it is the Keystore that does
 * not answer, the file is not touched: see [Waiting]. The key belongs to every such file, and is never deleted.
 */
internal object TokenFile {
    private const val TAG = "TokenFile"
    private const val ALGORITHM = "AES/GCM/NoPadding"
    private const val PROBE = "fluidify_keystore_probe"

    /** The files begun anew since the app started. */
    val begunAnew: MutableSet<String> = ConcurrentHashMap.newKeySet()

    fun open(context: Context, name: String): SharedPreferences {
        val raw = context.getSharedPreferences(name, Context.MODE_PRIVATE)
        return tryOpen(context, name, raw) ?: Waiting(raw) { tryOpen(context, name, raw) }
    }

    /** Null while the Keystore does not answer, or when a file that cannot be read cannot be put aside either. */
    private fun tryOpen(context: Context, name: String, raw: SharedPreferences): SharedPreferences? {
        // Twice, and with an error that speaks of what is written: an ill Keystore may well answer in between.
        repeat(2) {
            val failure = try { return decrypt(context, name, raw) } catch (failure: Exception) { failure }
            // Its kind and nothing else: a message may quote what it was reading.
            Log.w(TAG, "$name not opened: ${failure.javaClass.simpleName}")
            if (raw.all.isEmpty() || !isOfTheFile(failure) || !keystoreAnswers()) return null
        }
        val written = File(context.dataDir, "shared_prefs/$name.xml")
        val aside = runCatching { written.copyTo(File(context.noBackupFilesDir, "$name.damaged.xml"), overwrite = true) }
        // Emptied through Android, which has the file in memory: a new one under it would not be seen.
        if (aside.isFailure || !raw.edit().clear().commit()) return null
        Log.w(TAG, "$name put aside and begun anew")
        begunAnew += name
        return runCatching { decrypt(context, name, raw) }.getOrNull()
    }

    /** Closed by another key, or with nothing in it that can be understood. Of anything else the file is not to blame. */
    private fun isOfTheFile(failure: Exception) =
        failure is IOException || generateSequence<Throwable>(failure) { it.cause }.any { it is AEADBadTagException }

    /** The whole of it is read, so that a damaged value is found here and not in the middle of something. */
    private fun decrypt(context: Context, name: String, raw: SharedPreferences): SharedPreferences {
        // Asked for first, and it throws when the Keystore is ill. MasterKey only asks whether the name is there, and to
        // that an ill one answers no: a new key would take the place of the good one, and no file would open any more.
        if (masterKey() == null && raw.all.isNotEmpty()) {
            // No key, under a file that one has closed: before believing it, the Keystore shows that it keeps keys.
            tryTheKeystore()
            masterKey()
        }
        return EncryptedSharedPreferences.create(
            context, name,
            MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        ).also {
            // The Keystore has no part in this: the file's own keys are open by now.
            try { it.all } catch (failure: RuntimeException) { throw IOException(failure) }
        }
    }

    private fun keystore() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    /** Null when there is none. Up to Android 11 also when the Keystore does not answer: it throws only from 12. */
    private fun masterKey(): Key? = keystore().getKey(MasterKey.DEFAULT_MASTER_KEY_ALIAS, null)

    /** Makes a key under another name, and throws unless it is there afterwards. One left behind is used again. */
    @Synchronized private fun tryTheKeystore() {
        val made = KeyGenParameterSpec.Builder(PROBE, KeyProperties.PURPOSE_ENCRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build()
        KeyGenerator.getInstance("AES", "AndroidKeyStore").apply { init(made) }.generateKey()
        checkNotNull(keystore().getKey(PROBE, null)) { "The Keystore does not keep keys" }
        runCatching { keystore().deleteEntry(PROBE) }
    }

    /** Whether the master key closes and opens something now: if it does, a file it does not open is not its own. */
    private fun keystoreAnswers(): Boolean = runCatching {
        val key = masterKey() as SecretKey
        val text = ByteArray(16) { it.toByte() }
        val closing = Cipher.getInstance(ALGORITHM).apply { init(Cipher.ENCRYPT_MODE, key) }
        val closed = closing.doFinal(text)
        Cipher.getInstance(ALGORITHM).apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, closing.iv)) }
            .doFinal(closed).contentEquals(text)
    }.getOrDefault(false)

    /**
     * The tokens while the Keystore does not answer. Whoever was in is still in, with a token that cannot be read yet;
     * the file is tried again now and then. A new sign-in is kept in memory until it can be written, and a sign-out
     * empties the file at once, which needs no key.
     */
    private class Waiting(private val raw: SharedPreferences, private val open: () -> SharedPreferences?) : SharedPreferences {
        private val memory = mutableMapOf<String, Any>()
        private var opened: SharedPreferences? = null
        private var triedAt = SystemClock.elapsedRealtime()

        @Synchronized private fun now(): SharedPreferences? {
            if (opened == null && SystemClock.elapsedRealtime() - triedAt >= AGAIN_MS) {
                // Open again only with the new sign-in in it: until that is written, the memory is all there is.
                opened = open()?.takeIf { memory.isEmpty() || write(it.edit(), memory).commit() }
                triedAt = SystemClock.elapsedRealtime()
            }
            return opened
        }
        private fun write(into: SharedPreferences.Editor, values: Map<String, Any?>) = into.apply {
            values.forEach { (key, value) -> if (value is Long) putLong(key, value) else putString(key, value as String?) }
        }

        override fun contains(key: String) = now()?.contains(key) ?: synchronized(this) {
            key in memory || memory.isEmpty() && raw.all.keys.any { !it.startsWith("__androidx_security_crypto") }
        }
        override fun getString(key: String, default: String?) = now().let { if (it != null) it.getString(key, default) else held(key) as String? ?: default }
        override fun getLong(key: String, default: Long) = now().let { if (it != null) it.getLong(key, default) else held(key) as Long? ?: default }
        @Synchronized private fun held(key: String) = memory[key]
        override fun edit(): SharedPreferences.Editor = now()?.edit() ?: Edits()

        private inner class Edits : SharedPreferences.Editor {
            private val values = mutableMapOf<String, Any?>()
            private var clear = false
            override fun putString(key: String, value: String?): SharedPreferences.Editor = also { values[key] = value }
            override fun putLong(key: String, value: Long): SharedPreferences.Editor = also { values[key] = value }
            override fun remove(key: String): SharedPreferences.Editor = also { values[key] = null }
            override fun clear(): SharedPreferences.Editor = also { clear = true }
            override fun commit(): Boolean = synchronized(this@Waiting) {
                if (clear && !raw.edit().clear().commit()) return false
                if (clear) memory.clear()
                values.forEach { (key, value) -> if (value == null) memory.remove(key) else memory[key] = value }
                true
            }
            override fun apply() { commit() }
            override fun putStringSet(key: String, value: MutableSet<String>?): SharedPreferences.Editor = unused()
            override fun putInt(key: String, value: Int): SharedPreferences.Editor = unused()
            override fun putFloat(key: String, value: Float): SharedPreferences.Editor = unused()
            override fun putBoolean(key: String, value: Boolean): SharedPreferences.Editor = unused()
        }

        override fun getAll(): MutableMap<String, *> = unused()
        override fun getStringSet(key: String, default: MutableSet<String>?): MutableSet<String>? = unused()
        override fun getInt(key: String, default: Int): Int = unused()
        override fun getFloat(key: String, default: Float): Float = unused()
        override fun getBoolean(key: String, default: Boolean): Boolean = unused()
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?): Unit = unused()
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?): Unit = unused()
        private fun unused(): Nothing = error("Not a thing of TokenStore's")
    }

    private const val AGAIN_MS = 10_000L
}
