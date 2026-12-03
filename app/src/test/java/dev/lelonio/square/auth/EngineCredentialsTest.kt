package dev.lelonio.square.auth

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** C10: an empty or broken credentials file is not a credential. Synthetic bytes only. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class EngineCredentialsTest {
    private fun file(text: String?): File {
        val dir = Files.createTempDirectory("engine-credentials").toFile()
        return dir.resolve("credentials.json").also { if (text != null) it.writeText(text) }
    }

    @Test fun aMissingFileIsNoCredential() = assertFalse(EngineCredentials.readable(file(null)))

    @Test fun anEmptyFileLeftByAnInterruptedWriteIsNoCredential() =
        assertFalse(EngineCredentials.readable(file("")))

    @Test fun aTruncatedFileIsNoCredential() =
        assertFalse(EngineCredentials.readable(file("""{"username":"account-a","auth_ty""")))

    @Test fun anEmptyObjectIsNoCredential() = assertFalse(EngineCredentials.readable(file("{}")))

    @Test fun aCredentialWithoutItsBlobIsNoCredential() =
        assertFalse(EngineCredentials.readable(file("""{"username":"account-a","auth_type":1,"auth_data":""}""")))

    @Test fun aWholeFileIsACredential() =
        assertTrue(EngineCredentials.readable(file("""{"username":"account-a","auth_type":1,"auth_data":"c3ludGhldGlj"}""")))
}
