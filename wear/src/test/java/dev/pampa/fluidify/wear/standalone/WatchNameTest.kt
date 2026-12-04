package dev.pampa.fluidify.wear.standalone

import android.app.Application
import android.content.ContextWrapper
import android.provider.Settings
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowBuild

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class WatchNameTest {
    @Test fun connectUsesTheModelEvenWhenTheWatchHasAPersonalName() {
        val app = RuntimeEnvironment.getApplication()
        Settings.Global.putString(app.contentResolver, Settings.Global.DEVICE_NAME, "Personal watch")
        for (test in listOf(false, true)) {
            val context = object : ContextWrapper(app) {
                override fun getPackageName() = "dev.pampa.fluidify" + if (test) ".e4" else ""
            }
            val suffix = if (test) " (Fluidify prova)" else " (Fluidify)"
            for (model in listOf("SM-L300", "SM-L310", "SM-L305F", "SM-L315U")) {
                ShadowBuild.setModel(model)
                assertEquals(model, "Galaxy Watch7" + suffix, WatchName.connectName(context))
            }
        }
    }
}
