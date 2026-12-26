package dev.lelonio.square.wear

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.WorkManager
import dev.antigravity.fluidengine.foundation.AvailableAppUpdate
import dev.antigravity.fluidengine.foundation.UpdateChannel
import dev.lelonio.square.update.word
import dev.pampa.fluidify.wear.protocol.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = Application::class)
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class WatchUpdateCoordinatorTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val prefs get() = context.getSharedPreferences("square_watch", Context.MODE_PRIVATE)
    private val apk get() = File(context.filesDir, "watch-ready.apk")
    private fun setup() {
        apk.writeText("verified cached APK")
        val offer = UpdateOffer("9.0.0", sizeBytes = apk.length(), sha256 = "a".repeat(64))
        prefs.edit().clear().putString("offer", WearCodec.json.encodeToString(UpdateOffer.serializer(), offer))
            .putString("offer_node", "watch").putLong("offer_at", System.currentTimeMillis()).commit()
    }
    @Test fun receivedProgressSurvivesSettingsRecreationAndLateProgressCannotUndoInstallation() = runTest(UnconfinedTestDispatcher()) {
        setup()
        val updates = WatchUpdateCoordinator(context, WearLink(context), backgroundScope)
        updates.onStatus("watch", UpdateStatus(UpdatePhase.RECEIVING, "9.0.0", 0.42f))
        assertEquals(0.42f, (updates.state.value as WatchUpdateCoordinator.State.Sending).progress!!, 0f)
        updates.onStatus("watch", UpdateStatus(UpdatePhase.RECEIVING, "9.0.0", 0.1f))
        assertEquals(0.42f, (updates.state.value as WatchUpdateCoordinator.State.Sending).progress!!, 0f)
        updates.onStatus("watch", UpdateStatus(UpdatePhase.INSTALLING, "9.0.0"))
        updates.onStatus("watch", UpdateStatus(UpdatePhase.RECEIVING, "9.0.0", 0.99f))
        assertTrue(updates.state.value is WatchUpdateCoordinator.State.Installing)
    }
    @Test fun failedInstallKeepsThePhoneCopyAndOnlySuccessRemovesIt() = runTest(UnconfinedTestDispatcher()) {
        setup()
        val updates = WatchUpdateCoordinator(context, WearLink(context), backgroundScope)
        updates.onStatus("watch", UpdateStatus(UpdatePhase.FAILED, "9.0.0", reason = "install"))
        assertTrue(apk.isFile)
        updates.onStatus("watch", UpdateStatus(UpdatePhase.INSTALLED, "9.0.0"))
        assertFalse(apk.exists())
    }
    @Test fun anAcceptThatWaitsForPlaybackIsNotARequestToSendAgain() = runTest(UnconfinedTestDispatcher()) {
        setup()
        val updates = WatchUpdateCoordinator(context, WearLink(context), backgroundScope)
        updates.onStatus("watch", UpdateStatus(UpdatePhase.ACCEPT, "9.0.0", reason = UpdateStatus.REASON_WAITING_PLAYBACK))
        // The APK is the watch's already: this is a wait, not a transfer to start (which would
        // enqueue the send worker, which this test has no WorkManager for).
        assertEquals(WatchUpdateCoordinator.State.WaitingForPlayback("9.0.0"), updates.state.value)
        assertTrue(apk.isFile)
    }
    @Test fun aDeclineBecauseAutomaticUpdatesAreOffIsNotAFailure() = runTest(UnconfinedTestDispatcher()) {
        setup()
        val updates = WatchUpdateCoordinator(context, WearLink(context), backgroundScope)
        updates.onStatus("watch", UpdateStatus(UpdatePhase.DECLINE, "9.0.0", reason = "auto-update-off"))
        assertEquals(WatchUpdateCoordinator.State.AutoUpdateOff, updates.state.value)
        updates.onStatus("watch", UpdateStatus(UpdatePhase.DECLINE, "9.0.0", reason = "busy"))
        assertEquals(WatchUpdateCoordinator.State.Failed("busy"), updates.state.value)
    }
    /** The watch says no, and «Waiting for the watch» stayed in the shade for good, with a bar that goes round and round. */
    @Test fun theShadeStopsWaitingWhenTheWatchHasAnswered() = runTest(UnconfinedTestDispatcher()) {
        val manager = context.getSystemService(android.app.NotificationManager::class.java)
        fun shown() = org.robolectric.Shadows.shadowOf(manager).getNotification(WatchUpdateNotifications.ID)
        for (answer in listOf(UpdateStatus(UpdatePhase.DECLINE, "9.0.0", reason = "already-current"),
            UpdateStatus(UpdatePhase.DECLINE, "9.0.0", reason = "auto-update-off"),
            UpdateStatus(UpdatePhase.ACCEPT, "9.0.0", reason = UpdateStatus.REASON_WAITING_PLAYBACK))) {
            setup()
            val updates = WatchUpdateCoordinator(context, WearLink(context), backgroundScope)
            WatchUpdateNotifications.show(context, WatchUpdateCoordinator.State.Offered("9.0.0"))
            assertNotNull(shown())
            updates.onStatus("watch", answer)
            assertNull("$answer", shown())
        }
        // The good news is not taken back by the next check, that finds nothing newer: it goes by itself.
        WatchUpdateNotifications.show(context, WatchUpdateCoordinator.State.Installed("9.0.0"))
        WatchUpdateNotifications.show(context, WatchUpdateCoordinator.State.UpToDate("9.0.0"))
        assertNotNull(shown())
    }
    @Test fun installedCarriesTheNotesAndLeavesAnOutcomeThatSurvivesARestart() = runTest(UnconfinedTestDispatcher()) {
        setup()
        prefs.edit().putString("offer_notes", "Novita: tutto nuovo").commit()
        val updates = WatchUpdateCoordinator(context, WearLink(context), backgroundScope)
        updates.onStatus("watch", UpdateStatus(UpdatePhase.INSTALLED, "9.0.0"))
        assertEquals(WatchUpdateCoordinator.State.Installed("9.0.0", "Novita: tutto nuovo"), updates.state.value)
        // A new process: the state is Idle again, the outcome is not.
        val reborn = WatchUpdateCoordinator(context, WearLink(context), backgroundScope)
        assertTrue(reborn.state.value is WatchUpdateCoordinator.State.Idle)
        val outcome = reborn.lastOutcome()!!
        assertEquals("9.0.0", outcome.version)
        assertEquals("Novita: tutto nuovo", outcome.changelog)
        assertTrue(outcome.atMs > 0)
    }
    @Test fun changingTheChannelForgetsWhatWasLearnedOnTheOtherOne() = runTest(UnconfinedTestDispatcher()) {
        setup()
        prefs.edit().putLong("checked_at", System.currentTimeMillis())
            .putString("outcome_version", "1.6.4").putLong("outcome_at", 1L).commit()
        val updates = WatchUpdateCoordinator(context, WearLink(context), backgroundScope)
        updates.onChannelChanged()
        // The gate is open again, so the next hello or page open checks at once.
        assertFalse(prefs.contains("checked_at"))
        assertNull(updates.lastOutcome())
        assertTrue(updates.state.value is WatchUpdateCoordinator.State.Idle)
    }
    /** A beta the watch was too far to take is not kept for it by somebody who has gone back to Stable. */
    @Test fun aBetaThatHasNotLeftDoesNotGoToAWatchOnStable() = runTest(UnconfinedTestDispatcher()) {
        val stable = UpdateChannel.STABLE
        val beta = UpdateChannel.BETA
        for ((kept, chosen, stays) in listOf(Triple(UpdateChannels.BETA, stable, false),
            Triple(UpdateChannels.BETA, beta, true), Triple(UpdateChannels.STABLE, stable, true))) {
            setup()
            val offer = UpdateOffer("9.0.0", sizeBytes = apk.length(), sha256 = "a".repeat(64), channel = kept)
            prefs.edit().putString("offer", WearCodec.json.encodeToString(UpdateOffer.serializer(), offer)).commit()
            WatchUpdateCoordinator(context, WearLink(context), backgroundScope, channel = { chosen }).onChannelChanged()
            assertEquals("$kept, and then $chosen", stays, apk.isFile)
            assertEquals("$kept, and then $chosen", stays, prefs.contains("offer"))
        }
        // One already on its way arrives: it is a newer build all the same.
        setup()
        val offer = UpdateOffer("9.0.0", sizeBytes = apk.length(), sha256 = "a".repeat(64), channel = UpdateChannels.BETA)
        prefs.edit().putString("offer", WearCodec.json.encodeToString(UpdateOffer.serializer(), offer)).commit()
        val updates = WatchUpdateCoordinator(context, WearLink(context), backgroundScope, channel = { stable })
        updates.onStatus("watch", UpdateStatus(UpdatePhase.RECEIVING, "9.0.0", 0.42f))
        updates.onChannelChanged()
        assertTrue(apk.isFile)
        assertTrue(updates.state.value is WatchUpdateCoordinator.State.Sending)
    }
    private val newBuild = AvailableAppUpdate("9.1.0", "", "", "watch-download.apk", "https://example.invalid/a.apk", 3, "a".repeat(64))

    /** With Stable chosen while a beta was still coming down to the phone, it went on to the watch as a stable one. */
    @Test fun aBetaStillComingDownStopsHereOnceStableIsChosen() = runTest(UnconfinedTestDispatcher()) {
        for ((line, chosenThen, goesOn) in listOf(Triple(UpdateChannel.BETA, UpdateChannel.STABLE, false),
            Triple(UpdateChannel.BETA, UpdateChannel.BETA, true), Triple(UpdateChannel.STABLE, UpdateChannel.BETA, true),
            Triple(UpdateChannel.STABLE, UpdateChannel.STABLE, true))) {
            val what = "found on $line, and then $chosenThen"
            prefs.edit().clear().commit()
            apk.delete()
            var chosen = line
            val here = CompletableDeferred<Unit>()
            val coming = File(context.cacheDir, "coming.apk").apply { writeText("a build") }
            val updates = WatchUpdateCoordinator(context, WearLink(context), backgroundScope, channel = { chosen },
                fetch = { _, progress -> progress(.5f); here.await(); coming })
            val job = async { updates.downloadAndOffer(newBuild, "watch", false, line.word) }
            updates.state.first { it is WatchUpdateCoordinator.State.Downloading }
            delay(1) // the shade follows the state, a step behind
            assertNotNull(what, shown())
            chosen = chosenThen
            if (chosenThen != line) updates.onChannelChanged()
            here.complete(Unit)
            assertEquals(what, !goesOn, job.await())
            // What goes on is looked at before it is offered, and this one is no build at all.
            assertEquals(what, if (goesOn) WatchUpdateCoordinator.State.Failed("checksum") else WatchUpdateCoordinator.State.Idle, updates.state.value)
            assertFalse(what, coming.exists())
            assertFalse(what, prefs.contains("offer"))
            delay(1)
            if (!goesOn) assertNull("«downloading» stayed in the shade", shown())
        }
    }
    @Test fun aBetaWaitingForTheWifiIsNotEvenDownloadedOnStable() = runTest(UnconfinedTestDispatcher()) {
        prefs.edit().clear().commit()
        val updates = WatchUpdateCoordinator(context, WearLink(context), backgroundScope, fetch = { _, _ -> error("downloaded") })
        // Null: the version before did not write it on the job.
        for (line in listOf(UpdateChannels.BETA, null)) {
            assertTrue("$line", updates.downloadAndOffer(newBuild, "watch", false, line))
            assertTrue("$line", updates.state.value is WatchUpdateCoordinator.State.Idle)
        }
        assertFalse(updates.downloadAndOffer(newBuild, "watch", false, UpdateChannels.STABLE))
        assertEquals(WatchUpdateCoordinator.State.Failed("downloaded"), updates.state.value)
    }
    private fun shown() = org.robolectric.Shadows.shadowOf(context.getSystemService(android.app.NotificationManager::class.java))
        .getNotification(WatchUpdateNotifications.ID)

    @Test fun aDownloadThatIsCalledOffIsNotShownAsGoingOn() = runTest(UnconfinedTestDispatcher()) {
        prefs.edit().clear().commit()
        val updates = WatchUpdateCoordinator(context, WearLink(context), backgroundScope,
            fetch = { _, progress -> progress(.5f); awaitCancellation() })
        val job = launch { updates.downloadAndOffer(newBuild, "watch", false, UpdateChannels.STABLE) }
        updates.state.first { it is WatchUpdateCoordinator.State.Downloading }
        delay(1)
        assertNotNull(shown())
        job.cancelAndJoin()
        assertTrue(updates.state.value is WatchUpdateCoordinator.State.Idle)
        delay(1)
        assertNull(shown())
    }
    /** The file is here, and is still to be looked through: called off then, it was «downloading» until the app was closed. */
    @Test fun aDownloadCalledOffWhileItsFileIsLookedThroughIsOverToo() = runTest(UnconfinedTestDispatcher()) {
        prefs.edit().clear().commit()
        val coming = File(context.cacheDir, "coming.apk").apply { writeText("a build") }
        val updates = WatchUpdateCoordinator(context, WearLink(context), backgroundScope,
            fetch = { _, progress -> progress(1f); currentCoroutineContext().cancel(); coming })
        launch { updates.downloadAndOffer(newBuild, "watch", false, UpdateChannels.STABLE) }.join()
        assertTrue("${updates.state.value}", updates.state.value is WatchUpdateCoordinator.State.Idle)
        assertFalse(coming.exists())
        delay(1)
        assertNull(shown())
    }
    /** The line is the one the build was found on, whatever is chosen by the time the job runs. */
    @Test fun theDownloadCarriesTheLineItsBuildWasFoundOn() = runBlocking {
        runCatching { WorkManager.initialize(context, androidx.work.Configuration.Builder().build()) }
        prefs.edit().clear().commit()
        for (line in UpdateChannel.entries) {
            val updates = WatchUpdateCoordinator(context, WearLink(context), this, channel = { line },
                newerThan = { _, _ -> Result.success(newBuild) }, nameOf = { "Orologio" })
            updates.onWatchHello("watch", Hello(Role.WATCH, "1.0.0", 1))
            updates.helloWork!!.join()
            val manager = WorkManager.getInstance(context)
            val job = withContext(Dispatchers.IO) { manager.getWorkInfosForUniqueWork("watch-update-download").get() }.single()
            val input = withContext(Dispatchers.IO) {
                (manager as androidx.work.impl.WorkManagerImpl).workDatabase.workSpecDao().getWorkSpec(job.id.toString())!!.input
            }
            assertEquals(line.word, input.getString("channel"))
        }
        coroutineContext.cancelChildren()
    }
    /** Stable is chosen while the manifest is being read: what it said of the beta is not for this watch. */
    @Test fun aBetaFoundAsStableWasBeingChosenIsLookedForAgain() = runTest(UnconfinedTestDispatcher()) {
        prefs.edit().clear().putBoolean("auto_update", false).commit()
        var chosen = UpdateChannel.BETA
        val asked = mutableListOf<UpdateChannel>()
        val updates = WatchUpdateCoordinator(context, WearLink(context), backgroundScope, channel = { chosen },
            newerThan = { _, line -> asked += line; chosen = UpdateChannel.STABLE; Result.success(newBuild.takeIf { line == UpdateChannel.BETA }) },
            nameOf = { "Orologio" })
        updates.onWatchHello("watch", Hello(Role.WATCH, "1.0.0", 1))
        updates.helloWork!!.join()
        assertNull(updates.check())
        assertEquals(listOf(UpdateChannel.BETA, UpdateChannel.STABLE), asked)
        assertTrue(updates.state.value is WatchUpdateCoordinator.State.UpToDate)
    }
    /** With no network the build kept here is offered again, but not a beta to who has left the betas. */
    @Test fun aBetaKeptHereIsNotOfferedOnStableWhenTheManifestCannotBeRead() = runTest(UnconfinedTestDispatcher()) {
        for ((chosen, offered) in listOf(UpdateChannel.STABLE to false, UpdateChannel.BETA to true)) {
            setup()
            val offer = UpdateOffer("9.0.0", sizeBytes = apk.length(), sha256 = "a".repeat(64), channel = UpdateChannels.BETA)
            prefs.edit().putString("offer", WearCodec.json.encodeToString(UpdateOffer.serializer(), offer)).putBoolean("auto_update", false).commit()
            val updates = WatchUpdateCoordinator(context, WearLink(context), backgroundScope, channel = { chosen },
                newerThan = { _, _ -> Result.failure(java.io.IOException("no network")) }, nameOf = { "Orologio" })
            updates.onWatchHello("watch", Hello(Role.WATCH, "1.0.0", 1))
            updates.helloWork!!.join()
            updates.checkAndPushAndWait()
            // Offering begins with a look at the file, which is not what the offer says.
            assertEquals("$chosen", WatchUpdateCoordinator.State.Failed(if (offered) "checksum" else "no network"), updates.state.value)
        }
    }
    @Test fun unrelatedWatchCannotChangeProgressOrRemoveTheCachedApk() = runTest(UnconfinedTestDispatcher()) {
        setup()
        val updates = WatchUpdateCoordinator(context, WearLink(context), backgroundScope)
        updates.onStatus("other", UpdateStatus(UpdatePhase.INSTALLED, "9.0.0"))
        assertTrue(updates.state.value is WatchUpdateCoordinator.State.Idle)
        assertTrue(apk.exists())
    }
    @Test fun changingAutomaticUpdatesTellsTheWatchOnce() = runTest(UnconfinedTestDispatcher()) {
        prefs.edit().clear().commit()
        var told = 0
        val updates = WatchUpdateCoordinator(context, WearLink(context), backgroundScope, onAutoUpdateChanged = { told++ })
        assertTrue(updates.autoUpdate)
        updates.autoUpdate = true
        assertEquals(0, told)
        updates.autoUpdate = false
        assertFalse(updates.autoUpdate)
        assertEquals(1, told)
    }
    @Test fun aChoiceNobodyCouldBeToldWaitsForTheNextTimeAndIsNotLost() = runTest(UnconfinedTestDispatcher()) {
        prefs.edit().clear().commit()
        val left = mutableListOf<PhoneSettings>()
        var reachable = false
        fun coordinator() = WatchUpdateCoordinator(context, WearLink(context), backgroundScope,
            putSettings = { settings -> if (reachable) left += settings; reachable })
        coordinator().autoUpdate = false // no watch near, no Play Services: nothing got through
        assertTrue(left.isEmpty())
        reachable = true
        val later = coordinator() // another process, another day
        later.publishPendingSettings()
        assertEquals(false, left.single().autoUpdate)
        assertEquals("when it was chosen, not when it was sent", later.settingsSetAt, left.single().setAtEpochMs)
        later.publishPendingSettings()
        assertEquals("said once", 1, left.size)
        // The release line goes the same way, as a later choice.
        later.onChannelChanged()
        assertEquals(2, left.size)
        assertTrue(left[1].setAtEpochMs > left[0].setAtEpochMs)
    }
}
