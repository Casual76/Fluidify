package dev.lelonio.square.wear

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.pampa.fluidify.wear.protocol.*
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
        val stable = dev.antigravity.fluidengine.foundation.UpdateChannel.STABLE
        val beta = dev.antigravity.fluidengine.foundation.UpdateChannel.BETA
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
