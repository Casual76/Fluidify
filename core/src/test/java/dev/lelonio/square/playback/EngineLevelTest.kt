// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback

import org.junit.Assert.assertEquals
import org.junit.Test

/** A-7 (22/12): a notification during the last seconds of a sleep timer, in every order. */
class EngineLevelTest {
    private var volume = 60_000
    private val level = EngineLevel({ volume }, { volume = it })

    @Test fun aNotificationThatBeginsDuringTheFadeLeavesNothingBehind() {
        level.fade = 0.5f
        level.duck = 0.3f
        assertEquals(9_000, volume)
        level.fade = 1f // the timer has paused the music and lets go
        assertEquals(18_000, volume)
        level.duck = 1f
        assertEquals(60_000, volume)
    }

    @Test fun aNotificationThatEndsDuringTheFadeDoesNotBringTheMusicBackUp() {
        level.duck = 0.3f
        level.fade = 0.5f
        level.duck = 1f
        assertEquals(30_000, volume)
        level.fade = 0f
        assertEquals(0, volume)
        level.fade = 1f
        assertEquals(60_000, volume)
    }

    @Test fun theLevelPutBackIsTheOneFoundEachTime() {
        level.duck = 0.3f
        level.duck = 1f
        volume = 40_000 // turned down from a PC, where Android's volume is fixed
        level.fade = 0.5f
        assertEquals(20_000, volume)
        level.fade = 1f
        assertEquals(40_000, volume)
    }

    @Test fun anEngineThatIsNotThereIsLeftAlone() {
        var written = 0
        val none = EngineLevel({ null }, { written++ })
        none.duck = 0.3f
        none.duck = 1f
        assertEquals(0, written)
    }
}
