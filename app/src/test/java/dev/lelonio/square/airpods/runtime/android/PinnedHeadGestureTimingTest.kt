// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.airpods.runtime.android

import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.*
import org.junit.Test

/** Synthetic movements: amplitudes and rates are invented, the real sensor scale is not verified. */
class PinnedHeadGestureTimingTest {
    private class Head(val stepMs: Long = 40) {
        var now = 1_000L
        val detector = PinnedHeadGestureDetector { now }
        var answer: Boolean? = null
        fun sample(horizontal: Int, vertical: Int) {
            detector.processHeadOrientation(horizontal, vertical)
            now += stepMs
            if (answer == null) answer = detector.detect()
        }
        fun rest(ms: Long) = repeat((ms / stepMs).toInt()) { sample(0, 0) }
        /** [swings] whole oscillations of [periodMs] each. */
        fun shake(periodMs: Long, swings: Double, vertical: Boolean, amplitude: Int = 1_500): Boolean? {
            rest(400)
            repeat((periodMs * swings / stepMs).toInt()) { i ->
                val value = (amplitude * sin(2 * PI * i * stepMs / periodMs)).toInt()
                if (vertical) sample(0, value) else sample(value, 0)
            }
            rest(400)
            return answer
        }
        /** Head down for [holdMs], then back up. */
        fun glance(holdMs: Long = 1_000) {
            repeat((holdMs / stepMs).toInt()) { sample(0, -1_800) }
            rest(1_000)
        }
    }

    @Test fun realNodsAndShakesFastAndSlowKeepTheirMeaning() {
        for (period in listOf(400L, 500L, 700L, 900L, 1_100L)) {
            assertEquals("nod every $period ms", true, Head().shake(period, 3.0, vertical = true))
            assertEquals("shake every $period ms", false, Head().shake(period, 3.0, vertical = false))
        }
    }
    @Test fun isolatedGlancesMinutesApartAreNotANod() {
        for (pause in listOf(20_000L, 45_000L, 300_000L)) {
            val head = Head()
            repeat(6) { head.glance(); head.rest(pause) }
            assertNull("glances every $pause ms", head.answer)
        }
    }
    @Test fun glancesBroughtCloserStillLackTheOppositeSwing() {
        val head = Head()
        repeat(6) { head.glance(holdMs = 400) }
        assertNull(head.answer)
    }
    @Test fun aGlanceLongBeforeDoesNotCompleteAShorterMovement() {
        val head = Head()
        head.glance(); head.rest(30_000)
        assertNull(head.shake(700, 0.5, vertical = true))
    }
    @Test fun aRealNodAfterAnOldGlanceIsStillRecognised() {
        val head = Head()
        head.glance(); head.rest(30_000)
        assertNull(head.answer)
        assertEquals(true, head.shake(700, 3.0, vertical = true))
    }
}
