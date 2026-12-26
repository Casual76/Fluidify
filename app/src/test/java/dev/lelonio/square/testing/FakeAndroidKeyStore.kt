// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.testing

import android.security.keystore.KeyGenParameterSpec
import java.io.InputStream
import java.io.OutputStream
import java.security.Key
import java.security.KeyStoreSpi
import java.security.Provider
import java.security.ProviderException
import java.security.SecureRandom
import java.security.Security
import java.security.cert.Certificate
import java.security.spec.AlgorithmParameterSpec
import java.util.Collections
import java.util.Date
import java.util.Enumeration
import javax.crypto.KeyGenerator
import javax.crypto.KeyGeneratorSpi
import javax.crypto.SecretKey

/**
 * The AndroidKeyStore that Robolectric does not have, as far as the encrypted preferences need it: real AES keys, kept
 * in memory. What a phone's own Keystore answers when it is ill is not known from here: [ill] is one way of it.
 */
object FakeAndroidKeyStore {
    val keys = mutableMapOf<String, SecretKey>()
    /** Every use of a key fails, and the key is still there. */
    @Volatile var ill = false
    /** Android 12 and later, for a moment: the key cannot be had, its name is said not to be there, and a new one is made gladly. */
    @Volatile var forgetful = false
    /** The same up to Android 11: no key and no name, without a word, and none can be made. */
    @Volatile var silent = false
    /** Comes and goes: which of the next askings for a key fail, the first being 1. */
    var failsAt = emptySet<Int>()
        set(value) { field = value; asked = 0 }
    private var asked = 0

    fun install() {
        keys.clear()
        ill = false
        forgetful = false
        silent = false
        failsAt = emptySet()
        Security.removeProvider(NAME)
        Security.addProvider(Fake())
    }
    fun remove() = Security.removeProvider(NAME)

    private const val NAME = "AndroidKeyStore"

    @Suppress("DEPRECATION")
    private class Fake : Provider(NAME, 1.0, "in memory, for the tests") {
        init {
            put("KeyStore.$NAME", Store::class.java.name)
            put("KeyGenerator.AES", Generator::class.java.name)
        }
    }

    class Store : KeyStoreSpi() {
        override fun engineGetKey(alias: String, password: CharArray?): Key? {
            if (ill || ++asked in failsAt) throw ProviderException("the Keystore does not answer")
            if (forgetful) throw java.security.UnrecoverableKeyException("Failed to obtain information about key")
            return if (silent) null else keys[alias]
        }
        override fun engineContainsAlias(alias: String) = !forgetful && !silent && alias in keys
        override fun engineIsKeyEntry(alias: String) = alias in keys
        override fun engineDeleteEntry(alias: String) { keys.remove(alias) }
        override fun engineAliases(): Enumeration<String> = Collections.enumeration(keys.keys)
        override fun engineSize() = keys.size
        override fun engineLoad(stream: InputStream?, password: CharArray?) = Unit
        override fun engineStore(stream: OutputStream?, password: CharArray?) = Unit
        override fun engineIsCertificateEntry(alias: String) = false
        override fun engineGetCertificate(alias: String): Certificate? = null
        override fun engineGetCertificateChain(alias: String): Array<Certificate>? = null
        override fun engineGetCertificateAlias(cert: Certificate?): String? = null
        override fun engineGetCreationDate(alias: String) = Date(0)
        override fun engineSetKeyEntry(alias: String, key: Key, password: CharArray?, chain: Array<out Certificate>?) { keys[alias] = key as SecretKey }
        override fun engineSetKeyEntry(alias: String, key: ByteArray, chain: Array<out Certificate>?) = throw UnsupportedOperationException()
        override fun engineSetCertificateEntry(alias: String, cert: Certificate?) = throw UnsupportedOperationException()
    }

    class Generator : KeyGeneratorSpi() {
        private var alias = ""
        override fun engineInit(params: AlgorithmParameterSpec, random: SecureRandom?) { alias = (params as KeyGenParameterSpec).keystoreAlias }
        override fun engineInit(random: SecureRandom?) = throw UnsupportedOperationException()
        override fun engineInit(size: Int, random: SecureRandom?) = throw UnsupportedOperationException()
        override fun engineGenerateKey(): SecretKey {
            if (ill || silent) throw ProviderException("the Keystore does not answer")
            // Not from this provider: that would be this very generator.
            val from = Security.getProviders("KeyGenerator.AES").first { it.name != NAME }
            return KeyGenerator.getInstance("AES", from).apply { init(256) }.generateKey().also { keys[alias] = it }
        }
    }
}
