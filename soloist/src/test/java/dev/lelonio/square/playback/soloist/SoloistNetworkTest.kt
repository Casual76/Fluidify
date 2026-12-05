package dev.lelonio.square.playback.soloist

import dev.lelonio.square.data.SpotifyNetworkPolicy
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SoloistNetworkTest {
    @Test
    fun offlineAndSwitchOffInvalidateTheOriginalRequest() {
        val network = SoloistNetwork()
        val initial = SoloistSwitch.current
        val wasManual = SpotifyNetworkPolicy.manual.value
        val started = CountDownLatch(1)
        val finish = CountDownLatch(1)
        val observer = SpotifyNetworkPolicy.observe { if (it) network.cancel() }
        try {
            SpotifyNetworkPolicy.setManual(false)
            SoloistSwitch.set(SoloistChoice(wanted = true))
            val lease = network.capture()
            val fakeClient = OkHttpClient.Builder().addInterceptor {
                started.countDown()
                check(finish.await(5, TimeUnit.SECONDS))
                throw IOException("fixture")
            }.build()
            val call = fakeClient.newCall(Request.Builder().url("https://example.invalid").build())
            val thread = kotlin.concurrent.thread(isDaemon = true) { runCatching { lease.execute(call) { Unit } } }
            assertTrue(started.await(5, TimeUnit.SECONDS))
            SpotifyNetworkPolicy.setManual(true)
            assertTrue(call.isCanceled())
            assertTrue(runCatching { network.capture() }.isFailure)
            SpotifyNetworkPolicy.setManual(false)
            assertTrue(runCatching { lease.check() }.isFailure)
            val queued = network.capture()
            SoloistSwitch.set(SoloistChoice())
            network.cancel()
            assertFalse(network.allowed())
            SoloistSwitch.set(SoloistChoice(wanted = true))
            assertTrue(runCatching { queued.check() }.isFailure)
            finish.countDown()
            thread.join(5_000)
            assertFalse(thread.isAlive)
        } finally {
            finish.countDown()
            observer.close()
            SoloistSwitch.set(initial)
            SpotifyNetworkPolicy.setManual(wasManual)
        }
    }
}
