package com.evertrail.gymcoach.reference

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class StandardRepCounterTest {

    /**
     * Squat-like reference: knee angle 170° (standing) -> 80° (bottom) ->
     * 170°, ROM 90°. Other features nearly flat.
     */
    private fun template(kneeRom: Double = 90.0, minGapS: Double = 0.8): ReferenceTemplate {
        val curve = Array(50) { i ->
            val phase = i / 49.0
            val knee = 170.0 - kneeRom * sin(PI * phase)
            doubleArrayOf(150.0, 20.0, 160.0 - 0.3 * kneeRom * sin(PI * phase), knee, 10.0)
        }
        return ReferenceTemplate(
            id = "test_squat",
            name = "Test Squat",
            cameraView = "side",
            primaryJoint = "hip",
            start = "top",
            minRangeCm = 15.0,
            minGapS = minGapS,
            avgLiftS = 1.0,
            avgLowerS = 1.0,
            featureNames = listOf(
                "elbow_deg", "shoulder_deg", "hip_deg", "knee_deg", "trunk_lean_deg"
            ),
            featureWeights = doubleArrayOf(0.05, 0.05, 0.3, 0.5, 0.1),
            canonicalCurve = curve,
            requiredJoints = listOf("hip", "knee", "ank"),
            turningPointIdx = 25
        )
    }

    /** Knee-angle series: [reps] dips of [depthDeg] from 170°, 2s per rep at 30fps. */
    private fun kneeSeries(
        reps: Int,
        depthDeg: Double = 85.0,
        fps: Double = 30.0,
        noiseDeg: Double = 0.0
    ): DoubleArray {
        val framesPerRep = (2.0 * fps).toInt()
        val lead = fps.toInt()
        val total = lead * 2 + reps * framesPerRep
        return DoubleArray(total) { i ->
            val t = i - lead
            val base = if (t < 0 || t >= reps * framesPerRep) {
                170.0
            } else {
                val phase = (t % framesPerRep).toDouble() / framesPerRep
                170.0 - depthDeg * sin(PI * phase)
            }
            base + if (noiseDeg > 0.0) noiseDeg * sin(i * 2.39) else 0.0
        }
    }

    @Test
    fun `counting signal picks strongest weighted angle feature`() {
        val signal = StandardRepCounter.countingSignal(template())
        assertNotNull(signal)
        assertEquals("knee_deg", signal!!.featureName)
        assertEquals(90.0, signal.romDeg, 1.0)
        assertTrue(signal.turningDeg < signal.startDeg)
    }

    @Test
    fun `clean reps are counted`() {
        val result = StandardRepCounter.count(
            template(), kneeSeries(reps = 5), confidence = null, fps = 30.0
        )
        assertEquals(5, result.countedReps)
        assertEquals(0, result.partialReps)
        assertEquals(0, result.uncertainReps)
        assertNull(result.notCountableReason)
    }

    @Test
    fun `partial reps are rejected not counted`() {
        // 45° depth = 50% of the 90° reference ROM: segments, but below
        // the 60% excursion gate, so partial — never counted.
        val result = StandardRepCounter.count(
            template(), kneeSeries(reps = 4, depthDeg = 45.0),
            confidence = null, fps = 30.0
        )
        assertEquals(0, result.countedReps)
        assertEquals(4, result.partialReps)
    }

    @Test
    fun `shallow movement and noise do not invent reps`() {
        val shallow = StandardRepCounter.count(
            template(), kneeSeries(reps = 4, depthDeg = 20.0),
            confidence = null, fps = 30.0
        )
        assertEquals(0, shallow.countedReps)
        assertEquals(0, shallow.candidateReps)

        val noisy = StandardRepCounter.count(
            template(), kneeSeries(reps = 3, noiseDeg = 3.0),
            confidence = null, fps = 30.0
        )
        assertEquals(3, noisy.countedReps)
    }

    @Test
    fun `low confidence frames make reps uncertain`() {
        val series = kneeSeries(reps = 3)
        val confidence = DoubleArray(series.size) { 0.95 }
        // Knock out confidence for most of the middle rep (short gaps are
        // interpolated for segmentation, but coverage gating must refuse
        // to count what was not actually seen).
        val framesPerRep = 60
        val lead = 30
        for (i in lead + framesPerRep until lead + 2 * framesPerRep) {
            if (i % 3 != 0) confidence[i] = 0.1
        }
        val result = StandardRepCounter.count(
            template(), series, confidence = confidence, fps = 30.0
        )
        assertEquals(2, result.countedReps)
        assertEquals(1, result.uncertainReps)
    }

    @Test
    fun `long occlusion gap does not fabricate a rep`() {
        val series = kneeSeries(reps = 3)
        val confidence = DoubleArray(series.size) { 0.95 }
        val framesPerRep = 60
        val lead = 30
        // Entire middle rep invisible.
        for (i in lead + framesPerRep until lead + 2 * framesPerRep) {
            confidence[i] = 0.05
        }
        val result = StandardRepCounter.count(
            template(), series, confidence = confidence, fps = 30.0
        )
        assertEquals(2, result.countedReps)
        assertEquals(0, result.partialReps)
    }

    @Test
    fun `view mismatch makes every candidate uncertain`() {
        val result = StandardRepCounter.count(
            template(), kneeSeries(reps = 3), confidence = null,
            fps = 30.0, viewMatches = false
        )
        assertEquals(0, result.countedReps)
        assertEquals(3, result.uncertainReps)
    }

    @Test
    fun `tiny reference ROM is honestly not countable`() {
        val result = StandardRepCounter.count(
            template(kneeRom = 8.0), kneeSeries(reps = 3, depthDeg = 8.0),
            confidence = null, fps = 30.0
        )
        assertEquals(0, result.countedReps)
        assertNotNull(result.notCountableReason)
        assertTrue(StandardRepCounter.describe(result).startsWith("Reps not counted"))
    }

    @Test
    fun `describe names partial and uncertain reps`() {
        val text = StandardRepCounter.describe(
            RepCountResult(
                countedReps = 6, partialReps = 2, uncertainReps = 1,
                featureName = "knee_deg", referenceRomDeg = 90.0
            )
        )
        assertTrue(text.contains("6 reps counted"))
        assertTrue(text.contains("2 partial"))
        assertTrue(text.contains("1 uncertain"))
    }
}
