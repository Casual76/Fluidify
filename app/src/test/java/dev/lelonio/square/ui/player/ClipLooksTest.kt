// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.player

import androidx.compose.ui.graphics.Color
import dev.lelonio.square.ui.theme.PictureTone
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** How a Canvas is measured for the glass on it: A-7 and A-15. */
@OptIn(ExperimentalCoroutinesApi::class)
class ClipLooksTest {
    private val dark = PictureTone(Color(0xFF101010), Color(0xFF303030))
    private val white = PictureTone(Color(0xFFE0E0E0), Color.White)

    /** The first frame is said to be there before it can be read: asked again, and not for ever. */
    @Test fun aFrameThatIsNotThereYetIsAskedForAgain() = runTest {
        val told = mutableListOf<Long>()
        val late = ClipLooks(look = { white.takeIf { currentTime >= 120 } }, tell = { told += currentTime })
        late.go(playing = false)
        assertEquals("$told", 1, told.size)
        assertTrue("$told", told.single() < 200)
        var asked = 0
        ClipLooks(look = { asked++; null }, tell = {}).go(playing = false)
        assertTrue("$asked", asked in 2..6)
    }

    /** Opened on a paused song: the clip is dark where it stands, and white two seconds into the music. */
    @Test fun aClipOpenedInAPauseIsLookedAtAgainWhenItMoves() = runTest {
        val told = mutableListOf<PictureTone>()
        var moving = false
        var movedFor = 0L
        val looks = ClipLooks(look = { if (moving && currentTime - movedFor > 1_000) white else dark }, tell = { told += it })
        val paused = launch { looks.go(playing = false) }
        advanceTimeBy(10_000)
        assertEquals("measured where it stands", listOf(dark), told)
        paused.cancel()

        moving = true
        movedFor = currentTime
        looks.go(playing = true)
        assertEquals("measured again once it moves", Color.White, told.last().lightest)
        assertEquals("and never narrower than it was", dark.darkest, told.last().darkest)
    }

    /** The first with nothing of the clip on the screen yet, and no other for as long as it is coming up. */
    @Test fun threeLooksAndNoneInTheMiddleOfTheClipsComingUp() = runTest {
        val at = mutableListOf<Long>()
        val looks = ClipLooks(look = { at += currentTime; dark }, tell = {})
        looks.go(playing = true)
        looks.go(playing = true)
        assertEquals("$at", 3, at.size)
        assertTrue("the first at ${at.first()} ms", at.first() <= 60)
        assertTrue("the second at ${at[1]} ms", at[1] > 700)
        // N-13: a Canvas of eight seconds can turn white in the last of them.
        assertTrue("the last at ${at.last()} ms", at.last() in 6_500L..8_000L)
    }
}
