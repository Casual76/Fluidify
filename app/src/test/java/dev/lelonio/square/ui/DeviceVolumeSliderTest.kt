// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui

import android.app.Application
import android.content.Context
import android.media.AudioManager
import android.os.Looper
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.data.AccountLocalDataFixture
import dev.lelonio.square.data.RemoteConnect
import dev.lelonio.square.data.SpotifyNetworkPolicy
import dev.lelonio.square.playback.CoreHost
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/** B-6: the slider of this phone in the app's list of devices, from the finger to Android's volume. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = DeviceVolumeSliderTest.Host::class)
class DeviceVolumeSliderTest {
    class Host : Application(), CoreHost { override val qualityIsAutomatic = false }

    private val context get() = RuntimeEnvironment.getApplication()
    private val audio get() = context.getSystemService(AudioManager::class.java)
    private val account = AccountLocalDataFixture()
    private lateinit var policy: AutoCloseable
    private lateinit var model: MainViewModel

    @Before fun setup() {
        SpotifyNetworkPolicy.setManual(false)
        policy = SpotifyNetworkPolicy.bindNative(enter = { AutoCloseable {} }) {}
        runBlocking { account.connect() }
        val app = SquareApplication()
        ReflectionHelpers.callInstanceMethod<Unit>(app, "attachBaseContext",
            ReflectionHelpers.ClassParameter.from(Context::class.java, context))
        ReflectionHelpers.setField(app, "accountLocalData\$delegate", lazyOf(account.accounts))
        // The model as it is, without what it starts by itself when it is made: catalogue, session, sheets.
        val unsafe = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
        model = unsafe.javaClass.getMethod("allocateInstance", Class::class.java)
            .invoke(unsafe, MainViewModel::class.java) as MainViewModel
        ReflectionHelpers.setField(androidx.lifecycle.AndroidViewModel::class.java, model, "application", app)
        ReflectionHelpers.setField(model, "deviceVolumeRevisions", ConcurrentHashMap<String, Long>())
        ReflectionHelpers.setField(model, "_devices", MutableStateFlow(MainViewModel.DevicesState()))
        RemoteConnect.setSoloistDevice(PHONE)
    }

    @After fun release() {
        RemoteConnect.setSoloistDevice(null)
        RemoteConnect.clear()
        policy.close()
    }

    @Test fun thisPhoneInTheListMovesTheVolumeTheKeysMove() {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, max, 0)
        model.setDeviceVolume(PHONE, max / 3 * FULL / max)
        val limit = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (audio.getStreamVolume(AudioManager.STREAM_MUSIC) == max && System.nanoTime() < limit) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(max / 3, audio.getStreamVolume(AudioManager.STREAM_MUSIC))
        assertNull(ReflectionHelpers.getField<MutableStateFlow<MainViewModel.DevicesState>>(model, "_devices").value.error)
    }

    private companion object {
        const val PHONE = "0123456789abcdef0123456789abcdef01234567"

        /** The slider's own scale, Connect's. */
        const val FULL = 65_535
    }
}
