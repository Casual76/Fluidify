// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.auth

import dev.lelonio.square.auth.TokenStore.Renewal
import dev.lelonio.square.data.AccountLocalDataFixture
import dev.lelonio.square.data.SpotifyNetworkPolicy
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class PlaybackRenewalTest {
    private val account = AccountLocalDataFixture()
    private val prefs = memoryPreferences()
    private val key = UUID.randomUUID().toString()
    private val candidate = SpotifyOAuth.Tokens("synthetic", "new-refresh", 1_000_000, "streaming")
    private val refreshing = CompletableDeferred<Unit>()
    private val refresh = CompletableDeferred<SpotifyOAuth.Tokens>()
    private fun store() = TokenStore(prefs, key, { SpotifyOAuth.CLIENT_ID }, { _, _ ->
        refreshing.complete(Unit)
        refresh.await()
    }, { 100L }, account.authority)
    private val tokens = store()

    @After fun reset() { SpotifyNetworkPolicy.setManual(false) }

    private suspend fun renew(
        identify: suspend (String) -> String = { "account-a" },
        atLogin: suspend (String) -> String = { throw IOException("no native network in this test") },
        authorize: suspend () -> SpotifyOAuth.Tokens = { candidate },
    ): Renewal {
        val binding = checkNotNull(account.accounts.capture()).binding
        val permit = SpotifyNetworkPolicy.capture()
        return tokens.renewForPlayback(binding, tokens.generation, permit, { token, permission ->
            assertSame(permit, permission)
            identify(token)
        }, { token, permission ->
            assertSame(permit, permission)
            atLogin(token)
        }) { permission ->
            assertSame(permit, permission)
            authorize()
        }
    }

    @Test fun anIdentityFromMeIsFinalAndAnUncertainOneCannotBeSaved() = runBlocking {
        val playing = account.connect()
        var calls = 0
        val fallback: suspend (String) -> String = { calls++; playing.account.id }
        assertEquals(Renewal.DIFFERENT_ACCOUNT, renew({ "account-b" }, fallback))
        assertTrue(runCatching { renew({ error("invalid profile") }, fallback) }.isFailure)
        assertTrue(runCatching { renew({ throw CancellationException() }, fallback) }.exceptionOrNull() is CancellationException)
        assertTrue(runCatching { renew({ throw SpotifyNetworkPolicy.Offline() }, fallback) }.isFailure)
        assertEquals(0, calls)
        assertTrue(prefs.all.isEmpty())
        assertEquals(Renewal.SAVED, renew({ playing.account.id }, fallback))
        assertEquals(0, calls)
    }

    @Test fun fallbackAlsoRequiresAnExactCurrentIdentityBeforeSaving() = runBlocking {
        val playing = account.connect()
        val timeout: suspend (String) -> String = { throw java.net.SocketTimeoutException() }
        assertEquals(Renewal.DIFFERENT_ACCOUNT, renew(timeout, { "account-b" }))
        assertTrue(runCatching { renew(timeout, { " " }) }.isFailure)
        assertTrue(runCatching { renew(timeout, { throw IOException() }) }.isFailure)
        assertTrue(prefs.all.isEmpty())
        assertSame(playing, account.accounts.captureOnline())
        assertEquals(Renewal.SAVED, renew(timeout, { token ->
            assertEquals(candidate.accessToken, token)
            assertTrue(prefs.all.isEmpty())
            playing.account.id
        }))
        assertSame(playing, account.accounts.captureOnline())
        assertEquals(candidate.accessToken, tokens.validAccessToken())
    }

    @Test fun noHandshakeAfterLogoutAndNoCommitIfLogoutOrOfflineOvertakesIt() = runBlocking {
        account.connect()
        assertEquals(Renewal.STALE, renew({
            store().clear()
            throw SpotifyOAuth.IdentityRefused(403)
        }, { error("must not start") }))
        account.connect()
        assertEquals(Renewal.STALE, renew({ throw IOException() }, {
            account.logout()
            account.connect()
            "account-a"
        }))
        assertTrue(runCatching { renew({ throw IOException() }, {
            SpotifyNetworkPolicy.setManual(true)
            SpotifyNetworkPolicy.setManual(false)
            "account-a"
        }) }.exceptionOrNull() is SpotifyNetworkPolicy.Offline)
        assertTrue(prefs.all.isEmpty())
    }

    @Test fun onlyOAuthChangesAfterTheCandidateItselfHasBeenIdentified() = runBlocking {
        val playing = account.connect()
        val before = account.receipt
        val generation = tokens.generation
        assertEquals(Renewal.SAVED, renew(identify = {
            assertEquals(candidate.accessToken, it)
            assertFalse(tokens.isLoggedIn)
            assertTrue(prefs.all.isEmpty())
            playing.account.id
        }))
        assertSame(playing, account.accounts.captureOnline())
        assertEquals(before, account.receipt)
        assertEquals(generation + 1, tokens.generation)
        assertEquals(candidate.accessToken, store().validAccessToken())
        assertEquals(setOf("streaming"), store().granted)
        assertTrue(runCatching { store().validAccessToken(expectedGeneration = generation) }
            .exceptionOrNull() is CancellationException)
    }

    @Test fun anotherAccountOrAnUnverifiableAnswerNeverReachesStorage() = runBlocking {
        val playing = account.connect()
        val generation = tokens.generation
        assertEquals(Renewal.DIFFERENT_ACCOUNT, renew(identify = { "account-b" }))
        assertTrue(runCatching { renew(identify = { " " }) }.isFailure)
        assertTrue(runCatching { renew(identify = { throw SpotifyOAuth.IdentityRefused(403) }) }.isFailure)
        assertTrue(runCatching { renew { candidate.copy(expiresAtMillis = 99L) } }.isFailure)
        assertEquals(generation, tokens.generation)
        assertTrue(prefs.all.isEmpty())
        assertSame(playing, account.accounts.captureOnline())
    }

    @Test fun aNativeCredentialRewrittenDuringVerificationCannotReceiveTheAnswer() = runBlocking {
        account.connect()
        assertEquals(Renewal.STALE, renew(identify = {
            account.kept = checkNotNull(account.kept).copy(fingerprint = "replacement")
            "account-a"
        }))
        assertTrue(prefs.all.isEmpty())
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test fun settingsFollowExpiryAndTheNextSignInWithoutReopeningThePage() = runTest {
        val store = TokenStore(prefs, key, { SpotifyOAuth.CLIENT_ID }, { _, _ -> error("no refresh") },
            { testScheduler.currentTime }, account.authority)
        store.save(candidate.copy(refreshToken = null, expiresAtMillis = 61_000L))
        val available = mutableListOf<Boolean>()
        backgroundScope.launch { store.availability.collect { available += it } }
        testScheduler.runCurrent()
        assertEquals(listOf(true), available)
        testScheduler.advanceTimeBy(1_000L)
        testScheduler.runCurrent()
        assertEquals(listOf(true, false), available)
        val playing = account.connect()
        assertEquals(Renewal.SAVED, store.renewForPlayback(playing.binding, store.generation,
            SpotifyNetworkPolicy.capture(), { _, _ -> playing.account.id }) { candidate })
        testScheduler.runCurrent()
        assertEquals(listOf(true, false, true), available)
        assertSame(playing, account.accounts.captureOnline())
    }

    @Test fun browserClosedOrNetworkLostLeavesEverythingAsItWas() = runBlocking {
        val playing = account.connect()
        val generation = tokens.generation
        assertTrue(runCatching { renew { throw SpotifyOAuth.BrowserDismissed() } }
            .exceptionOrNull() is SpotifyOAuth.BrowserDismissed)
        assertTrue(runCatching { renew(identify = { throw IOException() }) }.exceptionOrNull() is IOException)
        assertTrue(runCatching { renew(identify = {
            SpotifyNetworkPolicy.setManual(true)
            SpotifyNetworkPolicy.setManual(false)
            playing.account.id
        }) }.exceptionOrNull() is SpotifyNetworkPolicy.Offline)
        assertEquals(generation, tokens.generation)
        assertTrue(prefs.all.isEmpty())
        assertSame(playing, account.accounts.captureOnline())
    }

    @Test fun logoutDuringBrowserOrIdentityCheckEvenWithSameAccountBackDiscardsTheAnswer() = runBlocking {
        account.connect()
        var asked = false
        assertEquals(Renewal.STALE, renew(identify = { asked = true; "account-a" }) {
            store().clear()
            candidate
        })
        assertFalse(asked)
        account.connect()
        assertEquals(Renewal.STALE, renew(identify = {
            account.logout()
            account.connect()
            "account-a"
        }))
        assertTrue(prefs.all.isEmpty())
    }

    @Test fun cancellationAndANewerAttemptBothWinOverLateIdentityAnswers() = runBlocking {
        account.connect()
        val checking = CompletableDeferred<Unit>()
        val reply = CompletableDeferred<String>()
        val first = async { renew(identify = { checking.complete(Unit); withContext(NonCancellable) { reply.await() } }) }
        checking.await()
        first.cancel()
        reply.complete("account-a")
        first.join()
        assertTrue(prefs.all.isEmpty())
        assertEquals(Renewal.STALE, renew(identify = {
            assertEquals(Renewal.DIFFERENT_ACCOUNT, renew(identify = { "account-b" }))
            "account-a"
        }))
        assertTrue(prefs.all.isEmpty())
    }

    @Test fun aRefreshAlreadyInFlightCannotEraseANewGrant() = runBlocking {
        tokens.save(candidate.copy(accessToken = "old", expiresAtMillis = 0))
        val playing = account.connect()
        val old = async { runCatching { store().validAccessToken() } }
        refreshing.await()
        assertEquals(Renewal.SAVED, renew())
        refresh.completeExceptionally(SpotifyOAuth.SessionExpired("refused"))
        assertTrue(old.await().exceptionOrNull() is CancellationException)
        assertEquals(candidate.accessToken, tokens.validAccessToken())
        assertSame(playing, account.accounts.captureOnline())
    }
}
