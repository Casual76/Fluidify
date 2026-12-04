package dev.lelonio.square.data.wrapped

import java.time.LocalDate
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * When the Wrapped is asked for, for whom, and what is kept: the rules of [WrappedLoader] with a
 * fake session and a fake network. Invented accounts and answers.
 */
class WrappedLoaderTest {

    private val december = LocalDate.parse("2026-12-04")

    private class Rig(
        var account: String? = "account-a",
        var offline: Boolean = false,
        var answer: () -> WrappedLoader.Answer = { WrappedLoader.Answer.Bytes(WrappedProto.yearFeed(2026)) },
    ) {
        var now = 1_000_000L
        var fetches = 0
        var sessions = 0
        var accountChanges = 0
        val asked = mutableListOf<Pair<String, String>>()
        lateinit var loader: WrappedLoader

        init {
            loader = WrappedLoader(
                offline = { offline },
                session = {
                    sessions++
                    account?.let { WrappedLoader.Session(it, "token-of-$it") }
                },
                fetch = { session, language ->
                    fetches++
                    asked += session.token to language
                    answer()
                },
                clock = { now },
                onAccountChanged = { accountChanges++ },
            )
        }
    }

    @Test fun asksOnceAndKeepsTheAnswerForTheAccountThatAsked() = runTest {
        val r = Rig()
        r.loader.load(2026, december, "it-IT")
        val ready = r.loader.status.value as WrappedStatus.Ready
        assertEquals("account-a", ready.account)
        assertEquals(2026, ready.year)
        assertEquals("it-IT", ready.language)
        assertEquals(listOf("token-of-account-a" to "it-IT"), r.asked)

        r.loader.load(2026, december, "it-IT")
        assertEquals(1, r.fetches)
    }

    @Test fun anotherAccountStartsAgainFromNothing() = runTest {
        val r = Rig()
        r.loader.load(2026, december, "it-IT")
        r.account = "account-b"
        r.answer = { WrappedLoader.Answer.Refused }
        r.loader.load(2026, december, "it-IT")
        assertEquals(1, r.accountChanges)
        assertEquals(2, r.fetches)
        val absent = r.loader.status.value as WrappedStatus.Absent
        assertEquals("account-b", absent.account)
    }

    @Test fun forgetDropsTheAnswerAndOneStillOnItsWay() = runTest {
        val r = Rig()
        r.loader.load(2026, december, "it-IT")
        r.loader.forget()
        assertEquals(WrappedStatus.Unasked, r.loader.status.value)

        // A sign-out while the answer travels: it lands for nobody.
        r.answer = {
            r.loader.forget()
            WrappedLoader.Answer.Bytes(WrappedProto.yearFeed(2026))
        }
        r.loader.load(2026, december, "it-IT")
        assertEquals(WrappedStatus.Unasked, r.loader.status.value)
    }

    @Test fun offlineAsksNothingAtAll() = runTest {
        val r = Rig(offline = true)
        r.loader.load(2026, december, "it-IT")
        assertEquals(0, r.sessions)
        assertEquals(0, r.fetches)
        assertEquals(WrappedStatus.Unasked, r.loader.status.value)
    }

    @Test fun aSessionNotReadyYetIsWaitedFor() = runTest {
        var tries = 0
        val r = Rig()
        val loader = WrappedLoader(
            offline = { false },
            session = { if (++tries < 4) null else WrappedLoader.Session("account-a", "token") },
            fetch = { _, _ -> r.fetches++; WrappedLoader.Answer.Bytes(WrappedProto.yearFeed(2026)) },
        )
        loader.load(2026, december, "it-IT")
        assertEquals(4, tries)
        assertEquals(1, r.fetches)
        assertTrue(loader.status.value is WrappedStatus.Ready)
    }

    @Test fun nothingIsAskedAgainTheSameDayAfterSomeHoursOrTheNextDay() = runTest {
        val r = Rig(answer = { WrappedLoader.Answer.Refused })
        r.loader.load(2026, december, "it-IT")
        assertTrue(r.loader.status.value is WrappedStatus.Absent)
        assertEquals(WrappedLoader.ABSENT_RETRY_MS, r.loader.nextAttemptIn(r.now))

        r.now += 60 * 60 * 1000L
        r.loader.load(2026, december, "it-IT")
        assertEquals(1, r.fetches)

        r.now += WrappedLoader.ABSENT_RETRY_MS
        r.loader.load(2026, december, "it-IT")
        assertEquals(2, r.fetches)

        // The day Spotify opens it: asked at once, whatever the hour.
        r.answer = { WrappedLoader.Answer.Bytes(WrappedProto.yearFeed(2026)) }
        r.now += 60 * 1000L
        r.loader.load(2026, december.plusDays(1), "it-IT")
        assertEquals(3, r.fetches)
        assertTrue(r.loader.status.value is WrappedStatus.Ready)
        assertEquals(null, r.loader.nextAttemptIn(r.now))
    }

    @Test fun failuresAreAskedAgainLaterAndLater() = runTest {
        val r = Rig(answer = { WrappedLoader.Answer.Failed })
        r.loader.load(2026, december, "it-IT")
        var failed = r.loader.status.value as WrappedStatus.Failed
        assertEquals(1, failed.failures)
        assertEquals(60_000L, r.loader.nextAttemptIn(r.now))

        r.now += 30_000L
        r.loader.load(2026, december, "it-IT")
        assertEquals(1, r.fetches)

        r.now += 30_000L
        r.loader.load(2026, december, "it-IT")
        failed = r.loader.status.value as WrappedStatus.Failed
        assertEquals(2, failed.failures)
        assertEquals(5 * 60_000L, r.loader.nextAttemptIn(r.now))

        assertEquals(15 * 60_000L, WrappedLoader.retryDelay(3))
        assertEquals(60 * 60_000L, WrappedLoader.retryDelay(9))
    }

    @Test fun lastYearsStoriesAreNotShownAsThisYears() = runTest {
        val r = Rig(answer = { WrappedLoader.Answer.Bytes(WrappedProto.yearFeed(2025)) })
        r.loader.load(2026, december, "it-IT")
        assertTrue(r.loader.status.value is WrappedStatus.Absent)
    }

    @Test fun anAnswerThatNamesNoYearIsTakenOnlyFromDecember() = runTest {
        val november = Rig(answer = { WrappedLoader.Answer.Bytes(WrappedProto.yearFeed(null)) })
        november.loader.load(2026, LocalDate.parse("2026-11-20"), "it-IT")
        assertTrue(november.loader.status.value is WrappedStatus.Absent)

        val inDecember = Rig(answer = { WrappedLoader.Answer.Bytes(WrappedProto.yearFeed(null)) })
        inDecember.loader.load(2026, december, "it-IT")
        assertEquals(2026, (inDecember.loader.status.value as WrappedStatus.Ready).year)

        val inJanuary = Rig(answer = { WrappedLoader.Answer.Bytes(WrappedProto.yearFeed(null)) })
        inJanuary.loader.load(2026, LocalDate.parse("2027-01-10"), "it-IT")
        assertEquals(2026, (inJanuary.loader.status.value as WrappedStatus.Ready).year)
    }

    @Test fun anotherLanguageAsksAgain() = runTest {
        val r = Rig()
        r.loader.load(2026, december, "it-IT")
        r.loader.load(2026, december, "en-GB")
        assertEquals(listOf("it-IT", "en-GB"), r.asked.map { it.second })
        assertEquals("en-GB", (r.loader.status.value as WrappedStatus.Ready).language)
    }

    @Test fun anAnswerWithoutStoriesIsNothingNotAFailure() = runTest {
        val r = Rig(answer = { WrappedLoader.Answer.Bytes(ByteArray(0)) })
        r.loader.load(2026, december, "it-IT")
        assertTrue(r.loader.status.value is WrappedStatus.Absent)
    }
}
