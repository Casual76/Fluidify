// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.auth

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import androidx.test.core.app.ApplicationProvider
import dev.lelonio.square.testing.FakeAndroidKeyStore
import java.io.File
import java.time.Duration
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock

/** The real encrypted preferences and the real files; only the phone's Keystore is made up ([FakeAndroidKeyStore]). */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class TokenFileTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val own = "square_tokens"
    private val web = "spot_webapi_tokens"
    private fun file(name: String) = File(context.dataDir, "shared_prefs/$name.xml")
    private fun aside(name: String) = File(context.noBackupFilesDir, "$name.damaged.xml")
    private fun raw(name: String) = context.getSharedPreferences(name, Context.MODE_PRIVATE)

    @Before fun begin() {
        FakeAndroidKeyStore.install()
        listOf(own, web, "spot_webapi").forEach { raw(it).edit().clear().commit(); file(it).delete(); aside(it).delete() }
        TokenFile.begunAnew.clear()
    }
    @After fun end() = FakeAndroidKeyStore.remove()

    private fun tokens(name: String) = SpotifyOAuth.Tokens(name, "refresh-$name", System.currentTimeMillis() + 3_600_000)
    private fun store(name: String = own) = TokenStore(context, name)
    private fun TokenStore.token() = runBlocking { validAccessToken() }
    /** What the app did until 3.0.0, in the constructor and with nothing around it. */
    private fun asBefore(name: String) = EncryptedSharedPreferences.create(context, name,
        MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV, EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)

    /** The file came with the transfer, and the key stayed in the old phone: the new one makes its own. */
    @Test fun aFileOfAnotherPhoneIsPutAsideAndTheAppStarts() {
        store().save(tokens("old"))
        val old = file(own).readBytes()
        FakeAndroidKeyStore.keys.clear()
        assertThrows(Exception::class.java) { asBefore(own) }
        assertArrayEquals("which is how the app closed at every start", old, file(own).readBytes())

        val store = store()
        assertFalse(store.isLoggedIn)
        assertArrayEquals(old, aside(own).readBytes())
        store.save(tokens("new"))
        assertEquals("new", store.token())
        assertEquals("and at the next start", "new", store().token())
    }

    /** One file is damaged, the other is good, and the key is of both. */
    @Test fun theOtherFileAndTheKeyAreNotTouched() {
        store(own).save(tokens("mine"))
        store(web).save(tokens("web"))
        val good = file(web).readBytes()
        val key = FakeAndroidKeyStore.keys.values.single()
        val keyset = raw(own).all.keys.first { it.startsWith("__androidx_security_crypto") }
        raw(own).edit().putString(keyset, "00ff00ff").commit()

        assertFalse(store(own).isLoggedIn)
        assertTrue(aside(own).isFile)
        assertEquals("web", store(web).token())
        assertArrayEquals(good, file(web).readBytes())
        assertFalse(aside(web).exists())
        assertSame(key, FakeAndroidKeyStore.keys.values.single())
    }

    /** A value alone is damaged: found at the opening, and not by whoever asks for the token. */
    @Test fun aDamagedValueIsFoundAtOnce() {
        store().save(tokens("mine"))
        val value = raw(own).all.keys.first { !it.startsWith("__androidx_security_crypto") }
        raw(own).edit().putString(value, "AAAA").commit()
        assertFalse(store().isLoggedIn)
        assertTrue(aside(own).isFile)
    }

    @Test fun aKeystoreThatDoesNotAnswerTouchesNothingAndPutsNobodyOut() {
        store().save(tokens("mine"))
        val before = file(own).readBytes()
        FakeAndroidKeyStore.ill = true
        assertThrows(Exception::class.java) { asBefore(own) }
        val store = store()
        assertTrue("still in", store.isLoggedIn)
        assertThrows(IllegalStateException::class.java) { store.token() }
        ShadowSystemClock.advanceBy(Duration.ofSeconds(11))
        assertThrows("tried again, and still ill", IllegalStateException::class.java) { store.token() }
        assertArrayEquals(before, file(own).readBytes())
        assertFalse(aside(own).exists())

        FakeAndroidKeyStore.ill = false
        ShadowSystemClock.advanceBy(Duration.ofSeconds(11))
        assertEquals("the same app, a moment later", "mine", store.token())
        assertArrayEquals(before, file(own).readBytes())
    }

    /** An ill Keystore that says the key is not there: the library makes another over it, and the session is lost for good. */
    @Test fun aKeyThatIsSaidNotToBeThereIsNotReplaced() {
        store().save(tokens("mine"))
        val before = file(own).readBytes()
        val key = FakeAndroidKeyStore.keys.values.single()
        FakeAndroidKeyStore.forgetful = true
        val store = store()
        assertTrue("still in", store.isLoggedIn)
        ShadowSystemClock.advanceBy(Duration.ofSeconds(11))
        assertThrows(IllegalStateException::class.java) { store.token() }
        assertSame(key, FakeAndroidKeyStore.keys.values.single())
        assertArrayEquals(before, file(own).readBytes())
        assertFalse(aside(own).exists())

        FakeAndroidKeyStore.forgetful = false
        ShadowSystemClock.advanceBy(Duration.ofSeconds(11))
        assertEquals("back by itself", "mine", store.token())

        // What the library does when nobody asks first.
        FakeAndroidKeyStore.forgetful = true
        assertThrows(Exception::class.java) { asBefore(own) }
        FakeAndroidKeyStore.forgetful = false
        assertNotSame(key, FakeAndroidKeyStore.keys.values.single())
    }

    /** Up to Android 11 an ill Keystore has no key to give and says nothing else; it takes a new one, over the good one too. */
    @Test fun aKeystoreThatHasNothingToGiveIsNotBelievedAtOnce() {
        store().save(tokens("mine"))
        val before = file(own).readBytes()
        val key = FakeAndroidKeyStore.keys.getValue(MasterKey.DEFAULT_MASTER_KEY_ALIAS)
        FakeAndroidKeyStore.silent = true
        val store = store()
        assertTrue("still in", store.isLoggedIn)
        ShadowSystemClock.advanceBy(Duration.ofSeconds(11))
        assertThrows(IllegalStateException::class.java) { store.token() }
        assertSame("not written over", key, FakeAndroidKeyStore.keys[MasterKey.DEFAULT_MASTER_KEY_ALIAS])
        assertArrayEquals(before, file(own).readBytes())
        assertFalse(aside(own).exists())
        FakeAndroidKeyStore.silent = false
        ShadowSystemClock.advanceBy(Duration.ofSeconds(11))
        assertEquals("back by itself", "mine", store.token())
        assertSame(key, FakeAndroidKeyStore.keys[MasterKey.DEFAULT_MASTER_KEY_ALIAS])

        // What the library does when nobody makes sure first.
        FakeAndroidKeyStore.silent = true
        assertThrows(Exception::class.java) { asBefore(own) }
        assertNotSame(key, FakeAndroidKeyStore.keys[MasterKey.DEFAULT_MASTER_KEY_ALIAS])
    }

    /** The new phone, with nothing made there yet: the key is really missing, and the app does not wait for it. */
    @Test fun aKeyThatIsReallyMissingIsNotWaitedFor() {
        store().save(tokens("old"))
        val old = file(own).readBytes()
        FakeAndroidKeyStore.keys.clear()
        val store = store()
        assertFalse(store.isLoggedIn)
        assertArrayEquals(old, aside(own).readBytes())
        assertEquals("the one tried with is gone", listOf(MasterKey.DEFAULT_MASTER_KEY_ALIAS), FakeAndroidKeyStore.keys.keys.toList())
        store.save(tokens("new"))
        assertEquals("new", store().token())
    }

    /** The key answers whenever it is asked how it is, and not when it is needed: the file is as good as before. */
    @Test fun aKeystoreThatComesAndGoesIsNotTheFilesFault() {
        store().save(tokens("mine"))
        val before = file(own).readBytes()
        // Every pattern of a few askings, the first and the third included: none may cost the file.
        for (pattern in 1 until 64) {
            FakeAndroidKeyStore.failsAt = (1..6).filter { pattern shr (it - 1) and 1 == 1 }.toSet()
            val store = store()
            FakeAndroidKeyStore.failsAt = emptySet()
            assertTrue("$pattern: still in", store.isLoggedIn)
            ShadowSystemClock.advanceBy(Duration.ofSeconds(11))
            assertEquals("$pattern: back by itself", "mine", store.token())
            assertArrayEquals("$pattern", before, file(own).readBytes())
            assertFalse("$pattern", aside(own).exists())
        }
    }

    /** Nobody was ever in: an ill Keystore does not make somebody up. */
    @Test fun aNewPhoneWithAnIllKeystoreHasNobodyIn() {
        FakeAndroidKeyStore.ill = true
        assertFalse(store().isLoggedIn)
    }

    @Test fun whoSignsInMeanwhileIsWrittenWhenItCanBe() {
        store().save(tokens("before"))
        FakeAndroidKeyStore.ill = true
        val store = store()
        store.save(tokens("meanwhile"))
        assertEquals("meanwhile", store.token())
        assertFalse("the session of before is gone, as at every sign-in",
            raw(own).all.keys.any { !it.startsWith("__androidx_security_crypto") })
        FakeAndroidKeyStore.ill = false
        ShadowSystemClock.advanceBy(Duration.ofSeconds(11))
        assertEquals("meanwhile", store.token())
        assertEquals("on the disk too", "meanwhile", store().token())
    }

    /** The Keystore is back, and the disk does not take the new sign-in the first time: it is not given for written. */
    @Test fun aSignInThatCouldNotBeWrittenIsWrittenLater() {
        var refusals = 0
        val balky = object : android.content.ContextWrapper(context) {
            override fun getApplicationContext(): Context = this
            override fun getSharedPreferences(name: String, mode: Int) = refusing(super.getSharedPreferences(name, mode)) {
                (refusals > 0).also { if (it) refusals-- }
            }
        }
        FakeAndroidKeyStore.ill = true
        val store = TokenStore(balky, own)
        store.save(tokens("meanwhile"))
        FakeAndroidKeyStore.ill = false
        refusals = 1
        ShadowSystemClock.advanceBy(Duration.ofSeconds(11))
        assertEquals("meanwhile", store.token())
        assertEquals("it was tried, and refused", 0, refusals)
        assertFalse("and is not on the disk", store().isLoggedIn)
        ShadowSystemClock.advanceBy(Duration.ofSeconds(11))
        assertEquals("meanwhile", store.token())
        assertEquals("now it is", "meanwhile", store().token())
    }

    /** [real], where a writing of tokens (and not of the file's own keys) is not taken when [refuse] says so. */
    private fun refusing(real: SharedPreferences, refuse: () -> Boolean): SharedPreferences = proxy(real) { call, args, result ->
        if (call.name != "edit") result() else {
            val editor = result() as SharedPreferences.Editor
            var tokens = false
            proxy(editor) { edit, values, done ->
                if (edit.name.startsWith("put") && !(values!![0] as String).startsWith("__androidx_security_crypto")) tokens = true
                if (edit.name == "commit" && tokens && refuse()) false else done()
            }
        }
    }
    /** What gives back the object itself gives back the stand-in, or the next call would go past it. */
    private inline fun <reified T : Any> proxy(real: T, crossinline on: (java.lang.reflect.Method, Array<Any?>?, () -> Any?) -> Any?): T {
        lateinit var made: Any
        made = java.lang.reflect.Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, args ->
            on(method, args) { if (args == null) method.invoke(real) else method.invoke(real, *args) }.let { if (it === real) made else it }
        }
        return made as T
    }

    @Test fun whoSignsOutMeanwhileIsOut() {
        store().save(tokens("mine"))
        FakeAndroidKeyStore.ill = true
        val store = store()
        assertTrue(store.clear())
        assertFalse(store.isLoggedIn)
        FakeAndroidKeyStore.ill = false
        assertFalse("at the next start as well", store().isLoggedIn)
    }

    @Test fun aGoodFileIsOpenedAsBefore() {
        store().save(tokens("mine"))
        val before = file(own).readBytes()
        assertTrue(TokenFile.open(context, own) is EncryptedSharedPreferences)
        assertEquals("mine", store().token())
        assertArrayEquals(before, file(own).readBytes())
        assertFalse(aside(own).exists())
    }

    /** The personal key was in the file: Settings says it has expired, and it is connected again with one tap. */
    @Test fun aLostKeyIsSaidAsOneThatExpired() {
        raw("spot_webapi").edit().putString("client_id", "synthetic").commit()
        store(web).save(tokens("web"))
        assertFalse(WebApiAccount(context).keyLost)
        FakeAndroidKeyStore.keys.clear()
        val account = WebApiAccount(context)
        assertTrue(account.keyLost)
        assertEquals("synthetic", account.clientId.value)
        account.tokens.save(tokens("again"))
        assertFalse(account.keyLost)
    }

    /** What only this phone's key opens stays on this phone, and so do the listens it has still to send; the rest moves as before. */
    @Test fun theTwoFilesDoNotMoveToAnotherPhone() {
        val root = generateSequence(File(checkNotNull(System.getProperty("user.dir"))).absoluteFile) { it.parentFile }
            .first { it.resolve("settings.gradle.kts").isFile && it.resolve("soloist/src/main").isDirectory }
        val rules = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(root.resolve("soloist/src/main/res/xml/soloist_data_extraction.xml"))
        for (way in listOf("cloud-backup", "device-transfer")) {
            val nodes = (rules.getElementsByTagName(way).item(0) as org.w3c.dom.Element).getElementsByTagName("exclude")
            val out = (0 until nodes.length).map { nodes.item(it) as org.w3c.dom.Element }
                .map { it.getAttribute("domain") to it.getAttribute("path") }
            assertEquals(way, listOf("file" to "soloist/", "file" to "listens/", "sharedpref" to "$own.xml",
                "sharedpref" to "$web.xml"), out)
        }
    }
}
