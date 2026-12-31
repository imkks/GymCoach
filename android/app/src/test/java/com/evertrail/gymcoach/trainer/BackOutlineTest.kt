package com.evertrail.gymcoach.trainer

import com.evertrail.gymcoach.capture.LiveRepTracker
import com.evertrail.gymcoach.pose.PoseFrame
import com.evertrail.gymcoach.video.VideoBenchmarkRunner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class BackOutlineTest {
    private fun silhouette(
        tilt: Double, bulge: Double, mirror: Boolean = false, front: Boolean = false,
        crop: Boolean = false, probability: Float = 1f, faceHidden: Boolean = false
    ): Double {
        // 200px torso, 400x400 image, 40px padding, half-resolution mask.
        val x = DoubleArray(17)
        val y = DoubleArray(17)
        val conf = DoubleArray(17) { 0.95 }
        val ax = if (crop) 20.0 else 200.0
        val dx = sin(tilt)
        val dy = cos(tilt)
        val nx = if (mirror) -dy else dy
        val ny = if (mirror) dx else -dx
        fun put(id: Int, along: Double, across: Double) {
            x[id] = ax + along * dx + across * nx
            y[id] = 200 + along * dy + across * ny
        }
        for (s in 0..1) {
            put(KP.L_SHO + s, -100.0, if (front) 60.0 - 120 * s else 0.0)
            put(KP.L_HIP + s, 100.0, 0.0)
            put(KP.L_EAR + s, -130.0, 0.0)
        }
        put(KP.NOSE, -130.0, 32.0)
        if (faceHidden) conf[KP.NOSE] = 0.1
        val mask = FloatBuffer.allocate(240 * 240)
        for (i in 0 until mask.capacity()) {
            val px = i % 240 * 2 - 40 - ax
            val py = i / 240 * 2 - 240
            val along = px * dx + py * dy
            val outward = -(px * nx + py * ny)
            val shape = 40 + bulge * (1 - along * along / 3600.0).coerceAtLeast(0.0)
            if (outward <= shape) mask.put(i, probability)
        }
        return BackOutline.measure(mask, 240, 240, 480, 480, 40, 40, x, y, conf)
    }

    @Test fun leanAndFacingDoNotBecomeOutlineChanges() {
        for (tilt in listOf(0.0, 0.4, 0.9, 1.3)) for (mirror in listOf(false, true)) {
            assertEquals(0.0, silhouette(tilt, 0.0, mirror), 1.5)
            assertEquals(9.0, silhouette(tilt, 20.0, mirror), 2.0)
        }
    }

    @Test fun unreliableContoursAreRejected() {
        assertTrue(silhouette(0.0, 10.0, front = true).isNaN())
        assertTrue(silhouette(0.0, 10.0, crop = true).isNaN())
        assertTrue(silhouette(0.0, 10.0, probability = 0.55f).isNaN())
        assertTrue(silhouette(0.0, 10.0, faceHidden = true).isNaN())
    }

    private fun hinge(startBent: Boolean = false, includeOutline: Boolean = true): PoseTrack {
        val n = 181
        val x = Array(n) { DoubleArray(17) { 360.0 } }
        val y = Array(n) { DoubleArray(17) { 150.0 } }
        val outlines = DoubleArray(n)
        for (t in 0 until n) {
            val cycle = (1 - cos(PI * t / 30)) / 2
            val bend = if (startBent) 1 - cycle else cycle
            val tilt = 1.4 * bend
            outlines[t] = 8.0 * bend
            for (s in 0..1) {
                x[t][KP.L_SHO + s] = 360 - 160 * sin(tilt)
                y[t][KP.L_SHO + s] = 420 - 160 * cos(tilt)
                x[t][KP.L_WRI + s] = x[t][KP.L_SHO + s]
                x[t][KP.L_ELB + s] = x[t][KP.L_SHO + s]
                y[t][KP.L_ELB + s] = y[t][KP.L_SHO + s] + 90
                y[t][KP.L_WRI + s] = y[t][KP.L_SHO + s] + 170
                y[t][KP.L_HIP + s] = 420.0
                y[t][KP.L_KNEE + s] = 560.0
                y[t][KP.L_ANK + s] = 700.0
            }
        }
        return PoseTrack(VideoMeta("hinge", 30.0, 720, 960, n), x, y,
            Array(n) { DoubleArray(17) { 0.95 } }, BooleanArray(n) { true },
            backOutlinePct = outlines.takeIf { includeOutline })
    }

    private fun review(track: PoseTrack, view: String = "side") =
        WorkoutAnalyzer.analyze(track, 175.0, "conventional-deadlift",
            analysisType = AnalysisTypes.REVIEW, selectedView = view)

    @Test fun compareBentAgainstOpenInEitherRepDirectionAndNeverScore() {
        for (startBent in listOf(true, false)) {
            val result = review(hinge(startBent))
            assertEquals(3, result.reps.size)
            assertNull(result.summary.score)
            assertNull(result.summary.fixFirst)
            assertTrue(result.reps.all { it.metrics.getValue("back_outline_change_pct") > 7 })
            assertTrue(result.reps.all { it.metrics.getValue("torso_lean_deg") > 70 })
            assertTrue(result.observations.single { it.id == "back_outline" }.text.contains("outward"))
            assertTrue(result.toJson().getJSONArray("observations").length() >= 2)
        }
    }

    @Test fun gapsAtTheTurnCannotBeFilledByPoseInterpolation() {
        val track = hinge()
        for (t in 25..35) track.backOutlinePct!![t] = Double.NaN
        val result = review(track)
        assertEquals(3, result.reps.size)
        assertFalse("back_outline_change_pct" in result.reps.first().metrics)
        assertTrue(result.observations.any { "2 of 3" in it.title })
    }

    @Test fun driftThroughAnEntireRepRequiresComparableTrunkAngles() {
        val track = hinge()
        track.backOutlinePct!!.indices.forEach { track.backOutlinePct[it] = if (it >= 115) 6.0 else 0.0 }
        val result = review(track)
        assertEquals(3, result.observations.single { it.id == "back_comparison" }.rep)
        val replay = VideoBenchmarkRunner.reviewFrames(result)
        assertTrue(result.reps.last().rep.tMid in replay)
        assertTrue(replay.size <= 8)
        // The same change with a much shallower last hinge is not comparable.
        for (t in 120 until track.size) {
            val tilt = 0.9 * (1 - cos(PI * t / 30)) / 2
            for (s in 0..1) {
                track.x[t][KP.L_SHO + s] = 360 - 160 * sin(tilt)
                track.y[t][KP.L_SHO + s] = 420 - 160 * cos(tilt)
            }
        }
        val different = review(track)
        assertEquals(3, different.reps.size)
        assertTrue(different.observations.none { it.id == "back_comparison" })
    }

    @Test fun unavailableMasksViewMismatchAndNoiseDoNotProduceClaims() {
        val noisy = hinge()
        noisy.backOutlinePct!!.indices.forEach { noisy.backOutlinePct[it] = if (it % 2 == 0) 15.0 else -8.0 }
        for (result in listOf(review(hinge(includeOutline = false)), review(hinge(), "front"), review(noisy))) {
            assertTrue(result.observations.any { it.id == "back_unavailable" })
            assertTrue(result.reps.none { "back_outline_change_pct" in it.metrics })
        }
        val stable = hinge().apply { backOutlinePct!!.fill(2.0) }
        val note = review(stable).observations.single { it.id == "back_outline" }
        assertNull(note.rep)
        assertTrue(note.text.contains("less than"))
    }

    @Test fun postSetLiveAnalysisRetainsOutlineAndDoesNotChangeFormGrade() {
        val track = hinge()
        val tracker = LiveRepTracker()
        for (t in 0 until track.size) {
            tracker.addFrame(PoseFrame(track.x[t], track.y[t], track.conf[t], true,
                backOutlinePct = track.backOutlinePct!![t]), (t * 1000L) / 30, 0, 720, 960,
                Exercises.PRESETS.getValue("deadlift"), 175.0, null)
        }
        val live = tracker.finish(175.0, "deadlift", "test", "CPU", null, null).result
        val plain = WorkoutAnalyzer.analyze(hinge(includeOutline = false), 175.0, "deadlift")
        assertEquals(3, live.reps.size)
        assertEquals(plain.summary.score, live.summary.score)
        assertTrue(live.observations.any { it.id == "back_outline" })
    }

    @Test fun optInOnlyForSupportedViewsAndScopes() {
        assertTrue(BackOutline.shouldCollect("barbell-back-squat", "side", AnalysisTypes.REVIEW))
        assertFalse(BackOutline.shouldCollect("barbell-bench-press", "side", AnalysisTypes.REVIEW))
        assertFalse(BackOutline.shouldCollect("deadlift", "diagonal", AnalysisTypes.FULL))
        for (scope in listOf(AnalysisTypes.COUNT_REPS, AnalysisTypes.RANGE_TEMPO)) {
            assertFalse(BackOutline.shouldCollect("deadlift", "side", scope))
            val result = WorkoutAnalyzer.analyze(hinge(), 175.0, "deadlift", analysisType = scope)
            assertTrue(result.observations.isEmpty())
            assertTrue(result.reps.none { "back_outline_change_pct" in it.metrics })
        }
    }
}
