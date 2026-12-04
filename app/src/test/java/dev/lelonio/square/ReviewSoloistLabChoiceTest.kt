package dev.lelonio.square

import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ApplicationInfo
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.foundation.lab.FluidExperimentRequirement
import dev.antigravity.fluidengine.foundation.lab.FluidLab
import dev.antigravity.fluidengine.foundation.lab.FluidLabStore
import dev.lelonio.square.playback.soloist.AndroidSoloistHost
import dev.lelonio.square.playback.soloist.SoloistRemotePolicy
import dev.lelonio.square.playback.soloist.SoloistSettings
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class ReviewSoloistLabChoiceTest {
    @Test fun runningAnUnpackagedBuildDoesNotEraseThePreviouslySavedChoice() {
        val key = FluidifyExperiments.SOLOIST_KEY
        val arm64 = FluidExperimentRequirement.arm64 { listOf("arm64-v8a") }
        val supported = FluidifyExperiments.soloist({ true }, arm64)
        val unsupported = FluidifyExperiments.soloist({ false }, arm64)
        val store = FluidLabStore.inMemory()
        FluidLab(listOf(supported), store).setEnabled(supported, true)
        assertTrue(store.readAll()[key] == true)
        val unpackaged = FluidLab(listOf(unsupported), store)
        assertFalse(FluidifyExperiments.isOffered(unsupported))
        assertTrue(unpackaged.state.value.isChosen(key))
        assertFalse(unpackaged.isEnabled(key))
        assertFalse(FluidifyExperiments.soloistChoice(unpackaged.state.value).wanted)
        val upgraded = FluidLab(listOf(supported), store)
        assertTrue(upgraded.state.value.isChosen(key))
    }

    @Test fun theAndroidEngineHostNormalizesBeforeThePlaybackLinkIsCreated() {
        val context = object : ContextWrapper(ApplicationProvider.getApplicationContext<Context>()) {
            override fun getApplicationInfo() = ApplicationInfo(super.getApplicationInfo()).apply {
                nativeLibraryDir = cacheDir.absolutePath
            }
        }
        val prefs = context.getSharedPreferences("soloist", Context.MODE_PRIVATE)
        val settings = SoloistSettings(context)
        val host = AndroidSoloistHost(context, settings, { SoloistRemotePolicy() }, { null }, null)
        assertTrue(host.normalize())
        prefs.edit().putBoolean("normalize", false).commit()
        assertTrue(host.normalize())
        assertTrue(settings.normalize)
    }

    @Test fun a32BitPhoneRetainsTheChoiceWhenSettingsHideTheRow() {
        val key = FluidifyExperiments.SOLOIST_KEY
        val supported = FluidifyExperiments.soloist({ true }, FluidExperimentRequirement.arm64 { listOf("arm64-v8a") })
        val unsupported = FluidifyExperiments.soloist({ true }, FluidExperimentRequirement.arm64 { listOf("armeabi-v7a") })
        val store = FluidLabStore.inMemory()
        FluidLab(listOf(supported), store).setEnabled(supported, true)
        val lab = FluidLab(listOf(unsupported), store)
        assertFalse(lab.experiments.any(FluidifyExperiments::isOffered))
        assertFalse(FluidifyExperiments.wantsManifest(lab))
        assertFalse(FluidifyExperiments.soloistChoice(lab.state.value).wanted)
        assertTrue(store.readAll()[key] == true)
        assertTrue(FluidLab(listOf(supported), store).isEnabled(key))
    }
}
