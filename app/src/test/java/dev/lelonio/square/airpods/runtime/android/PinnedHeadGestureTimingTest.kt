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
        /** How the head is held: what the sensor reports while nothing moves. */
        var tilt = 0
        fun rest(ms: Long) = repeat((ms / stepMs).toInt()) { sample(0, tilt) }
        /** [swings] whole oscillations of [periodMs] each. */
        fun shake(periodMs: Long, swings: Double, vertical: Boolean, amplitude: Int = 1_500): Boolean? {
            rest(400)
            repeat((periodMs * swings / stepMs).toInt()) { i ->
                val value = (amplitude * sin(2 * PI * i * stepMs / periodMs)).toInt()
                if (vertical) sample(0, tilt + value) else sample(value, tilt)
            }
            rest(400)
            return answer
        }
        /** Head down for [holdMs], then back up. */
        fun glance(holdMs: Long = 1_000) {
            repeat((holdMs / stepMs).toInt()) { sample(0, tilt - 1_800) }
            rest(1_000)
        }
    }

    @Test fun realNodsAndShakesFastAndSlowKeepTheirMeaning() {
        for (period in listOf(400L, 500L, 700L, 900L, 1_100L)) {
            assertEquals("nod every $period ms", true, Head().shake(period, 3.0, vertical = true))
            assertEquals("shake every $period ms", false, Head().shake(period, 3.0, vertical = false))
        }
    }
    @Test fun aTiltedHeadNodsAndShakesLikeAStraightOne() {
        for (tilt in listOf(-2_500, -1_200, 900, 1_200, 2_500)) for (period in listOf(400L, 700L, 1_100L))
            for (vertical in listOf(true, false)) {
                val head = Head().also { it.tilt = tilt; it.rest(3_000) }
                assertNull("tilt $tilt at rest", head.answer)
                assertEquals("tilt $tilt, every $period ms", vertical, head.shake(period, 3.0, vertical))
            }
    }
    @Test fun aHeadThatTiltsAndStaysOrGlancesFromATiltIsNotAnswering() {
        val reading = Head()
        repeat(6) { reading.rest(4_000); reading.tilt = if (reading.tilt == 0) -1_800 else 0 }
        assertNull("down to the phone and up again", reading.answer)
        for (hold in listOf(400L, 1_000L, 1_400L, 1_600L, 3_000L)) {
            val head = Head().also { it.tilt = 1_200; it.rest(3_000) }
            repeat(6) { head.glance(hold) }
            assertNull("glances of $hold ms from a tilt", head.answer)
        }
    }
    @Test fun startingOverKeepsHowTheHeadIsHeld() {
        val head = Head().also { it.tilt = 2_500; it.rest(3_000) }
        val kept = head.detector.fresh()
        var answer: Boolean? = null
        repeat(60) { i ->
            kept.processHeadOrientation(0, 2_500 + (1_500 * sin(2 * PI * i * 40 / 700)).toInt()); head.now += 40
            if (answer == null) answer = kept.detect()
        }
        assertEquals(true, answer)
    }
    /** B-8: a minute of steps, with the pause that follows each accepted gesture. */
    private fun yesWhileWalking(amplitude: Int, tilt: Int, stepMs: Long): Int {
        var now = 1_000L; var detector = PinnedHeadGestureDetector { now }
        var yes = 0; var quietUntil = 0L
        fun sample(value: Int) {
            detector.processHeadOrientation(0, tilt + value); now += 40
            if (detector.detect() == null) return
            detector = detector.fresh()
            if (now >= quietUntil) { yes++; quietUntil = now + GESTURE_PAUSE_MS }
        }
        repeat(75) { sample(0) }
        repeat(60_000 / 40) { sample((amplitude * sin(2 * PI * it * 40 / stepMs)).toInt()) }
        return yes
    }
    @Test fun aWalkIsNotAStringOfNods() {
        for (tilt in listOf(0, 1_200)) for (step in listOf(450L, 550L, 650L, 800L))
            for (amplitude in listOf(300, 500, 700, 1_200)) {
                val yes = yesWhileWalking(amplitude, tilt, step)
                assertTrue("$amplitude every $step ms, tilt $tilt: $yes", yes <= if (amplitude < 500) 0 else 1)
            }
    }
    /** C-3: the last steps are followed by calm, not preceded by it. */
    @Test fun stoppingAfterAWalkIsNotANod() {
        for (tilt in listOf(0, 1_200)) for (step in listOf(450L, 550L, 650L, 800L)) for (amplitude in listOf(700, 900, 1_200))
            for (last in 0 until step step 80) {
                var now = 1_000L; var detector = PinnedHeadGestureDetector { now }
                fun sample(value: Int): Boolean? {
                    detector.processHeadOrientation(0, tilt + value); now += 40
                    return detector.detect()?.also { detector = detector.fresh() }
                }
                fun walking(t: Long) = (amplitude * sin(2 * PI * t / step)).toInt()
                repeat(75) { sample(0) }
                for (t in 0 until 10_000L + last step 40) sample(walking(t))
                repeat(50) { assertNull("$amplitude every $step ms, tilt $tilt, stopped at $last", sample(0)) }
            }
    }
    @Test fun aWideNodIsStillOneWhileWalkingLightly() {
        for (step in listOf(450L, 550L, 650L)) for (period in listOf(500L, 700L, 900L)) for (vertical in listOf(true, false)) {
            var now = 1_000L; val detector = PinnedHeadGestureDetector { now }
            var answer: Boolean? = null
            fun sample(gesture: Double) {
                val walking = 300 * sin(2 * PI * now / step)
                detector.processHeadOrientation(if (vertical) 0 else gesture.toInt(), (walking + if (vertical) gesture else 0.0).toInt())
                now += 40
                if (answer == null) answer = detector.detect()
            }
            repeat(100) { sample(0.0) }
            assertNull(answer)
            repeat((period * 3 / 40).toInt()) { sample(1_800 * sin(2 * PI * it * 40 / period)) }
            assertEquals("step $step nod $period", vertical, answer)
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
