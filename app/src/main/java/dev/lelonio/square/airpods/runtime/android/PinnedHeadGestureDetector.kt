// SPDX-License-Identifier: GPL-3.0-or-later
// Adapted from LibrePods contributors (2025), utils/GestureDetector.kt, pinned 89356c08.
// Same smoothing/extrema/confidence algorithm, with two bounds upstream lacks: a movement
// older than MOVEMENT_WINDOW_MS no longer counts, and a yes or no must swing both ways, around
// where the head was resting and not around the sensor's zero. A third one keeps steps out: it
// must stand out from what the head was doing just before.
// Upstream listens only while a call rings; here the sensor can stay on for a whole session,
// where glances minutes apart would add up to a yes. Feedback/service coupling removed;
// caller owns explicit opt-in, packet format, timing and lifecycle. Raw units; physical NV.
package dev.lelonio.square.airpods.runtime.android
import java.util.Collections
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.*
/** After an accepted gesture nothing else counts for this long, except the answer to a call. */
internal const val GESTURE_PAUSE_MS = 3_000L

internal class PinnedHeadGestureDetector(private val nowMillis: () -> Long = { android.os.SystemClock.elapsedRealtime() }) {
    companion object {
        private const val TAG = "GestureDetector"

        private const val IMMEDIATE_FEEDBACK_THRESHOLD = 600
        private const val DIRECTION_CHANGE_SENSITIVITY = 150

        private const val FAST_MOVEMENT_THRESHOLD = 300.0
        private const val MIN_REQUIRED_EXTREMES = 3
        private const val MAX_REQUIRED_EXTREMES = 4

        private const val MAX_VALID_ORIENTATION_VALUE = 6000
        /** Two swings of even a slow nod fit: a whole one takes less than two seconds. */
        private const val MOVEMENT_WINDOW_MS = 2_000L
        /** A head still for this long, within the tolerance, is at rest: longer than any glance that
         * could be taken for half a nod. Whether the sensor itself rests at zero is not known. */
        private const val REST_MS = 1_500L
        private const val REST_TOLERANCE = 150.0
        /** How long the head must have been calm shortly before the movement: longer than half a
         * step, so that no moment of a walk looks calm. */
        private const val CALM_MS = 400L
        /** Calm means moving less than this share of the movement that follows. Not an absolute
         * bound: a wide nod is still one for who is walking lightly. */
        private const val CALM_SHARE = 0.35
    }

    private class Moment(val at: Long, val horizontal: Double, val vertical: Double)
    /** The samples of the last [CALM_MS], and how much they moved at each moment. */
    private val recent = ArrayDeque<Moment>()
    private val sway = ArrayDeque<Moment>()

    /** The position the head is held in, subtracted from every sample. */
    private var restHorizontal = 0.0
    private var restVertical = 0.0
    private var stillHorizontal = 0.0
    private var stillVertical = 0.0
    private var stillSince: Long? = null
    /** Starts over without forgetting how the head is held. */
    fun fresh() = PinnedHeadGestureDetector(nowMillis).also {
        it.restHorizontal = restHorizontal; it.restVertical = restVertical
        it.recent.addAll(recent); it.sway.addAll(sway)
    }

    private val horizontalBuffer = Collections.synchronizedList(ArrayList<Double>())
    private val verticalBuffer = Collections.synchronizedList(ArrayList<Double>())

    private val horizontalAvgBuffer = Collections.synchronizedList(ArrayList<Double>())
    private val verticalAvgBuffer = Collections.synchronizedList(ArrayList<Double>())

    private var prevHorizontal: Double = 0.0
    private var prevVertical: Double = 0.0

    private val horizontalPeaks = CopyOnWriteArrayList<Triple<Int, Double, Long>>()
    private val horizontalTroughs = CopyOnWriteArrayList<Triple<Int, Double, Long>>()
    private val verticalPeaks = CopyOnWriteArrayList<Triple<Int, Double, Long>>()
    private val verticalTroughs = CopyOnWriteArrayList<Triple<Int, Double, Long>>()

    /** Order of the extrema. The buffers slide, so a position in them stops growing at their end. */
    private var extremum = 0
    /** When each entry of [peakIntervals] and [movementSpeedIntervals] was measured. */
    private val intervalTimes = Collections.synchronizedList(ArrayList<Long>())

    private var lastPeakTime: Long = 0
    private val peakIntervals = Collections.synchronizedList(ArrayList<Double>())

    private val movementSpeedIntervals = Collections.synchronizedList(ArrayList<Long>())

    private val peakThreshold = 400
    private val directionChangeThreshold = DIRECTION_CHANGE_SENSITIVITY
    private val rhythmConsistencyThreshold = 0.5

    private var horizontalIncreasing: Boolean? = null
    private var verticalIncreasing: Boolean? = null

    private val minConfidenceThreshold = 0.7


    private var significantMotion = false
    private var lastSignificantMotionTime = 0L
    init { repeat(3) { horizontalAvgBuffer.add(0.0); verticalAvgBuffer.add(0.0) } }
    fun processHeadOrientation(horizontal: Int, vertical: Int) {
        if (abs(horizontal) > MAX_VALID_ORIENTATION_VALUE || abs(vertical) > MAX_VALID_ORIENTATION_VALUE) return
        val smoothHorizontal = applySmoothing(horizontal.toDouble(), horizontalAvgBuffer)
        val smoothVertical = applySmoothing(vertical.toDouble(), verticalAvgBuffer)
        measureSway(smoothHorizontal, smoothVertical)
        learnRest(smoothHorizontal, smoothVertical)
        horizontalBuffer.add(smoothHorizontal - restHorizontal)
        verticalBuffer.add(smoothVertical - restVertical)
        if (horizontalBuffer.size > 100) horizontalBuffer.removeAt(0)
        if (verticalBuffer.size > 100) verticalBuffer.removeAt(0)
        detectPeaksAndTroughs()
        listOf(horizontalPeaks, horizontalTroughs, verticalPeaks, verticalTroughs).forEach { while (it.size > 100) it.removeAt(0) }
    }
    private fun measureSway(horizontal: Double, vertical: Double) {
        val now = nowMillis()
        if (recent.isNotEmpty() && now - recent.last().at > CALM_MS) recent.clear()
        recent.addLast(Moment(now, horizontal, vertical))
        while (recent.size > 1 && recent[1].at <= now - CALM_MS) recent.removeFirst()
        if (recent.first().at <= now - CALM_MS) sway.addLast(Moment(now,
            (recent.maxOf { it.horizontal } - recent.minOf { it.horizontal }) / 2,
            (recent.maxOf { it.vertical } - recent.minOf { it.vertical }) / 2))
        while (sway.isNotEmpty() && sway.first().at < now - MOVEMENT_WINDOW_MS - CALM_MS) sway.removeFirst()
    }
    /** Steps swing the head like a nod, but one after the other: nothing was calm before the first
     * of the movements, at [since]. The calm of who stops walking comes after them. */
    private fun standsOut(amplitude: Double, isVertical: Boolean, since: Long) = sway.isEmpty() ||
        sway.any { it.at <= since && (if (isVertical) it.vertical else it.horizontal) <= amplitude * CALM_SHARE }
    private fun learnRest(horizontal: Double, vertical: Double) {
        val now = nowMillis()
        val since = stillSince
        if (since == null || abs(horizontal - stillHorizontal) > REST_TOLERANCE || abs(vertical - stillVertical) > REST_TOLERANCE) {
            stillHorizontal = horizontal; stillVertical = vertical; stillSince = now
            return
        }
        if (now - since < REST_MS || abs(stillHorizontal - restHorizontal) <= REST_TOLERANCE &&
            abs(stillVertical - restVertical) <= REST_TOLERANCE) return
        // Nothing moved for longer than a gesture lasts: start over around the new position.
        clearData()
        restHorizontal = stillHorizontal; restVertical = stillVertical
    }
    private fun applySmoothing(newValue: Double, buffer: MutableList<Double>): Double {
        synchronized(buffer) {
            buffer.add(newValue)
            if (buffer.size > 3) buffer.removeAt(0)
            return buffer.average()
        }
    }


    private fun forgetOldMovements() {
        val oldest = nowMillis() - MOVEMENT_WINDOW_MS
        listOf(horizontalPeaks, horizontalTroughs, verticalPeaks, verticalTroughs).forEach { list ->
            while (list.isNotEmpty() && list[0].third < oldest) list.removeAt(0)
        }
        while (intervalTimes.isNotEmpty() && intervalTimes[0] < oldest) {
            intervalTimes.removeAt(0); peakIntervals.removeAt(0); movementSpeedIntervals.removeAt(0)
        }
        if (lastPeakTime < oldest) lastPeakTime = 0
    }

    private fun rememberInterval(now: Long) {
        intervalTimes.add(now); peakIntervals.add((now - lastPeakTime) / 1000.0)
        movementSpeedIntervals.add(now - lastPeakTime)
        if (intervalTimes.size > 5) {
            intervalTimes.removeAt(0); peakIntervals.removeAt(0); movementSpeedIntervals.removeAt(0)
        }
    }

    private fun detectPeaksAndTroughs() {
        forgetOldMovements()
        if (horizontalBuffer.size < 4 || verticalBuffer.size < 4) return

        val hValues = horizontalBuffer.takeLast(4)
        val vValues = verticalBuffer.takeLast(4)
        val hVariance = calculateVariance(hValues)
        val vVariance = calculateVariance(vValues)

        processDirectionChanges(
            horizontalBuffer,
            horizontalIncreasing,
            hVariance,
            horizontalPeaks,
            horizontalTroughs
        )?.let { horizontalIncreasing = it }

        processDirectionChanges(
            verticalBuffer,
            verticalIncreasing,
            vVariance,
            verticalPeaks,
            verticalTroughs
        )?.let { verticalIncreasing = it }
    }

    private fun processDirectionChanges(
        buffer: List<Double>,
        isIncreasing: Boolean?,
        variance: Double,
        peaks: MutableList<Triple<Int, Double, Long>>,
        troughs: MutableList<Triple<Int, Double, Long>>
    ): Boolean? {
        if (buffer.size < 2) return isIncreasing

        val current = buffer.last()
        val prev = buffer[buffer.size - 2]
        var increasing = isIncreasing ?: (current > prev)

        val dynamicThreshold = max(50.0, min(directionChangeThreshold.toDouble(), variance / 3))

        val now = nowMillis()

        if (increasing && current < prev - dynamicThreshold) {
            if (abs(prev) > peakThreshold) {
                peaks.add(Triple(++extremum, prev, now))
                if (lastPeakTime > 0) rememberInterval(now)
                lastPeakTime = now
            }
            increasing = false
        } else if (!increasing && current > prev + dynamicThreshold) {
            if (abs(prev) > peakThreshold) {
                troughs.add(Triple(++extremum, prev, now))
                if (lastPeakTime > 0) rememberInterval(now)
                lastPeakTime = now
            }
            increasing = true
        }

        return increasing
    }

    private fun calculateVariance(values: List<Double>): Double {
        if (values.size <= 1) return 0.0

        val mean = values.average()
        val squaredDiffs = values.map { (it - mean) * (it - mean) }
        return squaredDiffs.average()
    }


    private fun calculateRhythmConsistency(): Double {
        if (peakIntervals.size < 2) return 0.0

        val meanInterval = peakIntervals.average()
        if (meanInterval == 0.0) return 0.0

        val variances = peakIntervals.map { (it / meanInterval - 1.0).pow(2) }
        val consistency = 1.0 - min(1.0, variances.average() / rhythmConsistencyThreshold)
        return max(0.0, consistency)
    }


    private fun calculateConfidenceScore(extremes: List<Triple<Int, Double, Long>>, isVertical: Boolean): Double {
        if (extremes.size < getRequiredExtremes()) return 0.0

        val sortedExtremes = extremes.sortedBy { it.first }

        val recent = sortedExtremes.takeLast(getRequiredExtremes())

        val avgAmplitude = recent.map { abs(it.second) }.average()
        if (!standsOut(avgAmplitude, isVertical, recent.first().third)) return 0.0
        val amplitudeFactor = min(1.0, avgAmplitude / 600)

        val rhythmFactor = calculateRhythmConsistency()

        val signs = recent.map { if (it.second > 0) 1 else -1 }
        // Three glances down are three movements the same way: never an answer.
        if ((1 until signs.size).any { signs[it] == signs[it - 1] }) return 0.0

        val isolationFactor = if (isVertical) {
            val vertAmplitude = recent.map { abs(it.second) }.average()
            val horizVals = horizontalBuffer.takeLast(recent.size * 2)
            val horizAmplitude = horizVals.map { abs(it) }.average()
            min(1.0, vertAmplitude / (horizAmplitude + 0.1) * 1.2)
        } else {
            val horizAmplitude = recent.map { abs(it.second) }.average()
            val vertVals = verticalBuffer.takeLast(recent.size * 2)
            val vertAmplitude = vertVals.map { abs(it) }.average()
            min(1.0, horizAmplitude / (vertAmplitude + 0.1) * 1.2)
        }

        return (
            amplitudeFactor * 0.4 +
            rhythmFactor * 0.2 +
            0.2 + // alternation, now required
            isolationFactor * 0.2
        )
    }

    private fun getRequiredExtremes(): Int {
        if (movementSpeedIntervals.isEmpty()) return MIN_REQUIRED_EXTREMES

        val avgInterval = movementSpeedIntervals.average()

        return if (avgInterval < FAST_MOVEMENT_THRESHOLD) {
            MAX_REQUIRED_EXTREMES
        } else {
            MIN_REQUIRED_EXTREMES
        }
    }

    fun detect(): Boolean? {
        val requiredExtremes = getRequiredExtremes()

        if (verticalPeaks.size + verticalTroughs.size >= requiredExtremes) {
            val allExtremes = (verticalPeaks + verticalTroughs).sortedBy { it.first }

            val confidence = calculateConfidenceScore(allExtremes, isVertical = true)


            if (confidence >= minConfidenceThreshold) {
                return true
            }
        }

        if (horizontalPeaks.size + horizontalTroughs.size >= requiredExtremes) {
            val allExtremes = (horizontalPeaks + horizontalTroughs).sortedBy { it.first }

            val confidence = calculateConfidenceScore(allExtremes, isVertical = false)


            if (confidence >= minConfidenceThreshold) {
                return false
            }
        }

        return null
    }

    private fun clearData() {
        horizontalBuffer.clear()
        verticalBuffer.clear()
        horizontalPeaks.clear()
        horizontalTroughs.clear()
        verticalPeaks.clear()
        verticalTroughs.clear()
        peakIntervals.clear()
        movementSpeedIntervals.clear()
        intervalTimes.clear()
        horizontalIncreasing = null
        verticalIncreasing = null
        lastPeakTime = 0
        significantMotion = false
        lastSignificantMotionTime = 0L
    }

    private fun Double.pow(exponent: Int): Double = this.pow(exponent.toDouble())
}