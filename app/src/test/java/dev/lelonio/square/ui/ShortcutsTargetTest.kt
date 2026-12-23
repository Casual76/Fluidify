// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui

import android.app.Application
import dev.lelonio.square.R
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser

/** F-33: each build's launcher shortcuts open that very build, and not the Fluidify beside it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class ShortcutsTargetTest {
    @Test fun everyShortcutTargetsTheApplicationItComesWith() {
        val app = RuntimeEnvironment.getApplication()
        val targets = mutableListOf<String>()
        app.resources.getXml(R.xml.shortcuts).use { xml ->
            while (xml.next() != XmlPullParser.END_DOCUMENT) {
                if (xml.eventType == XmlPullParser.START_TAG && xml.name == "intent") {
                    targets += xml.getAttributeValue("http://schemas.android.com/apk/res/android", "targetPackage")
                }
            }
        }
        assertEquals(List(3) { app.packageName }, targets)
    }
}
