package dev.pampa.fluidify.wear.ui

import android.Manifest
import android.app.Application
import android.content.Context
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.core.app.ActivityOptionsCompat
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.pampa.fluidify.wear.R
import dev.pampa.fluidify.wear.WearApp
import dev.pampa.fluidify.wear.screenshots.FakeControls
import dev.pampa.fluidify.wear.screenshots.Watch44
import dev.pampa.fluidify.wear.screenshots.WatchFrame
import dev.pampa.fluidify.wear.screenshots.sampleSnapshot
import dev.pampa.fluidify.wear.system.FirstRunPrefs
import dev.pampa.fluidify.wear.ui.more.MoreScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** F-27 with the finger: turning the proposal on without the notifications' permission, and coming back with it. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "it-$Watch44")
class OrologioPermissionTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val app: WearApp get() = ApplicationProvider.getApplicationContext()
    private fun text(id: Int) = app.getString(id)
    private val asked = mutableListOf<Any?>()
    private val system = object : ActivityResultRegistryOwner {
        override val activityResultRegistry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) { asked += input }
        }
    }
    private val switch get() = compose.onNode(hasText(text(R.string.orologio_name_headphone_prompt)) and isToggleable())

    @Before fun setUp() {
        shadowOf(app as Application).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT)
        shadowOf(app as Application).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun open() {
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides system) {
                WatchFrame { MoreScreen(FakeControls(sampleSnapshot()), onOutput = {}, standalone = app.standalone) }
            }
        }
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(text(R.string.orologio_name_headphone_prompt)))
    }

    @Test fun turningItOnAsksForThePermissionTheFirstTime() {
        open()
        switch.assertIsOff().performClick()
        compose.waitForIdle()
        assertEquals(listOf<Any?>(Manifest.permission.POST_NOTIFICATIONS), asked)
        switch.assertIsOff()
        assertTrue("the choice is kept for when it can be", app.standalone.prefs.headphonePrompt)
    }

    @Test fun refusedForGoodItOpensTheSettingsAndIsOnWhenThePermissionComesBack() {
        app.getSharedPreferences(FirstRunPrefs.NAME, Context.MODE_PRIVATE).edit().putBoolean(FirstRunPrefs.KEY_ASKED_NOTIFICATIONS, true).commit()
        open()
        switch.assertIsOff().performClick()
        compose.waitForIdle()
        assertEquals(emptyList<Any?>(), asked)
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, shadowOf(compose.activity).nextStartedActivity.action)
        // Out to the settings, the permission given there, and back.
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        shadowOf(app as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitForIdle()
        switch.assertIsOn()
        compose.onNode(hasText(text(R.string.notifications_blocked))).assertDoesNotExist()
    }
}
