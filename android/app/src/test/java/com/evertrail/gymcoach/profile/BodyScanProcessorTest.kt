package com.evertrail.gymcoach.profile

import com.evertrail.gymcoach.trainer.CalibrateAndIdentify
import com.evertrail.gymcoach.trainer.CleaningAndAngles
import com.evertrail.gymcoach.trainer.Exercises
import com.evertrail.gymcoach.trainer.KP
import com.evertrail.gymcoach.trainer.PoseTrack
import com.evertrail.gymcoach.trainer.VideoMeta
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class BodyScanProcessorTest {

    /**
     * Standing synthetic track. Segment lengths in cm at [pxPerCm].
     * [shoHalfWidthCm] 20 = front view (shoulder width 40cm), ~0 = side view,
     * 13 = diagonal (width/torso ~0.5). [frameOverrides] can mutate a frame's
     * (x, y, conf) rows after the base pose is written.
     */
    private fun standingTrack(
        frames: Int = 25,
        pxPerCm: Double = 3.0,
        shoHalfWidthCm: Double = 20.0,
        neckCm: Double = 20.0,
        torsoCm: Double = 52.0,
        upperArmCm: Double = 33.0,
        forearmCm: Double = 26.0,
        thighCm: Double = 44.0,
        shinCm: Double = 44.0,
        hide: IntArray = intArrayOf(),
        frameOverrides: ((Int, Array<DoubleArray>, Array<DoubleArray>, Array<DoubleArray>) -> Unit)? = null
    ): PoseTrack {
        val x = Array(frames) { DoubleArray(17) { Double.NaN } }
        val y = Array(frames) { DoubleArray(17) { Double.NaN } }
        val conf = Array(frames) { DoubleArray(17) { 0.95 } }
        val cx = 360.0
        val shoY = 200.0
        val hipY = shoY + torsoCm * pxPerCm
        val kneeY = hipY + thighCm * pxPerCm
        val ankY = kneeY + shinCm * pxPerCm
        val hw = shoHalfWidthCm * pxPerCm
        for (t in 0 until frames) {
            x[t][KP.NOSE] = cx; y[t][KP.NOSE] = shoY - neckCm * pxPerCm
            x[t][KP.L_SHO] = cx - hw; y[t][KP.L_SHO] = shoY
            x[t][KP.R_SHO] = cx + hw; y[t][KP.R_SHO] = shoY
            x[t][KP.L_ELB] = cx - hw; y[t][KP.L_ELB] = shoY + upperArmCm * pxPerCm
            x[t][KP.R_ELB] = cx + hw; y[t][KP.R_ELB] = shoY + upperArmCm * pxPerCm
            x[t][KP.L_WRI] = cx - hw; y[t][KP.L_WRI] = y[t][KP.L_ELB] + forearmCm * pxPerCm
            x[t][KP.R_WRI] = cx + hw; y[t][KP.R_WRI] = y[t][KP.R_ELB] + forearmCm * pxPerCm
            x[t][KP.L_HIP] = cx - hw * 0.6; y[t][KP.L_HIP] = hipY
            x[t][KP.R_HIP] = cx + hw * 0.6; y[t][KP.R_HIP] = hipY
            x[t][KP.L_KNEE] = cx - hw * 0.6; y[t][KP.L_KNEE] = kneeY
            x[t][KP.R_KNEE] = cx + hw * 0.6; y[t][KP.R_KNEE] = kneeY
            x[t][KP.L_ANK] = cx - hw * 0.6; y[t][KP.L_ANK] = ankY
            x[t][KP.R_ANK] = cx + hw * 0.6; y[t][KP.R_ANK] = ankY
            for (j in hide) {
                conf[t][j] = 0.0
                x[t][j] = Double.NaN
                y[t][j] = Double.NaN
            }
            frameOverrides?.invoke(t, x, y, conf)
        }
        return PoseTrack(
            VideoMeta("synth", 30.0, 720, 1280, frames),
            x, y, conf, BooleanArray(frames) { true }
        )
    }

    @Test
    fun fullScanMeasuresAllSegmentsAndNeckIsVertical() {
        // Broad shoulders: nose->shoulder diagonal would be ~28cm, vertical is 20cm.
        val profile = BodyScanProcessor.scanFromFullClip(standingTrack(), heightCm = 180.0)
        assertEquals(BodySegment.ALL.toSet(), profile.measuredSegments)
        assertTrue(profile.assumedSegments.isEmpty())
        assertEquals(20.0, profile.neckCm, 1.0)
        assertEquals(52.0, profile.torsoCm, 1.5)
        assertEquals(44.0, profile.thighCm, 1.5)
        assertEquals(40.0, profile.shoulderWidthCm, 1.5)
        assertTrue("quality ${profile.qualityScore}", profile.qualityScore >= 80.0)
        assertTrue(profile.validFrameCount >= 5)
        assertTrue(profile.segmentCv.containsKey(BodySegment.TORSO))
    }

    @Test
    fun unmeasuredSegmentIsFlaggedAssumedNotSilent() {
        val track = standingTrack(hide = intArrayOf(KP.L_WRI, KP.R_WRI))
        val profile = BodyScanProcessor.scanFromFullClip(track, heightCm = 180.0)
        assertTrue(profile.isAssumed(BodySegment.FOREARM))
        assertFalse(profile.isMeasured(BodySegment.FOREARM))
        assertTrue(profile.isMeasured(BodySegment.TORSO))
        // Assumed value is the population fraction, and it is labelled as such.
        assertEquals(0.146 * 180.0, profile.forearmCm, 1e-6)
        assertTrue(profile.warnings.any { it.contains("Estimated from average") && it.contains("Forearm") })
        // Flags survive JSON round-trip.
        val roundTrip = BodyProfile.fromJson(profile.toJson())
        assertEquals(profile.measuredSegments, roundTrip.measuredSegments)
        assertEquals(profile.qualityScore, roundTrip.qualityScore, 1e-6)
        assertEquals(profile.warnings, roundTrip.warnings)
    }

    @Test
    fun diagonalTurnFramesDoNotPolluteArmMeasurement() {
        // 15 front frames with true 33cm upper arm, then 15 diagonal frames
        // (shoulder width/torso ~0.5) with foreshortened 15cm upper arm.
        // Pooling would drag the estimate down; front gating must not.
        val track = standingTrack(frames = 30) { t, x, y, _ ->
            if (t >= 15) {
                val cx = 360.0
                val hw = 13.0 * 3.0
                x[t][KP.L_SHO] = cx - hw; x[t][KP.R_SHO] = cx + hw
                x[t][KP.L_ELB] = cx - hw; x[t][KP.R_ELB] = cx + hw
                y[t][KP.L_ELB] = 200.0 + 15.0 * 3.0
                y[t][KP.R_ELB] = 200.0 + 15.0 * 3.0
                x[t][KP.L_WRI] = cx - hw; x[t][KP.R_WRI] = cx + hw
                y[t][KP.L_WRI] = y[t][KP.L_ELB] + 26.0 * 3.0
                y[t][KP.R_WRI] = y[t][KP.R_ELB] + 26.0 * 3.0
            }
        }
        val profile = BodyScanProcessor.scanFromFullClip(track, heightCm = 180.0)
        assertTrue(profile.isMeasured(BodySegment.UPPER_ARM))
        assertEquals(33.0, profile.upperArmCm, 2.0)
        assertEquals(40.0, profile.shoulderWidthCm, 2.0)
    }

    @Test
    fun implausibleCoreSegmentRejectsScanInsteadOfClamping() {
        // Thigh 85cm with 30cm torso: proportions no clamp should rescue.
        val track = standingTrack(torsoCm = 30.0, thighCm = 85.0)
        try {
            BodyScanProcessor.scanFromFullClip(track, heightCm = 180.0)
            fail("Expected implausible scan to be rejected")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("Scan rejected"))
        }
    }

    @Test
    fun implausibleHeightEntryIsRejectedWithUnitHint() {
        try {
            BodyScanProcessor.scanFromFullClip(standingTrack(), heightCm = 70.0)
            fail("Expected height in inches to be rejected")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("centimetres"))
        }
    }

    @Test
    fun splitScanConsistentEstimatorAndMeasuredFlags() {
        // Upper clip farther (2 px/cm), lower clip closer (3 px/cm).
        val upper = standingTrack(
            frames = 20, pxPerCm = 2.0,
            hide = intArrayOf(KP.L_KNEE, KP.R_KNEE, KP.L_ANK, KP.R_ANK)
        )
        val lower = standingTrack(frames = 20, pxPerCm = 3.0)
        val profile = BodyScanProcessor.scanFromSplitClips(upper, lower, heightCm = 180.0)
        assertEquals("split", profile.scanMethod)
        assertEquals(BodySegment.ALL.toSet(), profile.measuredSegments)
        assertEquals(52.0, profile.torsoCm, 1.5)
        assertEquals(44.0, profile.thighCm, 1.5)
        assertEquals(33.0, profile.upperArmCm, 1.5)
        assertEquals(20.0, profile.neckCm, 1.0)
        assertTrue(profile.qualityScore.isFinite())
    }

    @Test
    fun splitScanMissingLegsRejectsInsteadOfAssuming() {
        val upper = standingTrack(frames = 20, pxPerCm = 2.0)
        val lower = standingTrack(
            frames = 20, pxPerCm = 3.0,
            hide = intArrayOf(KP.L_KNEE, KP.R_KNEE, KP.L_ANK, KP.R_ANK)
        )
        try {
            BodyScanProcessor.scanFromSplitClips(upper, lower, heightCm = 180.0)
            fail("Expected split scan without legs to be rejected")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("Scan rejected"))
        }
    }

    @Test
    fun legacyProfileJsonLoadsAndStaysTrusted() {
        val legacy = JSONObject(
            """
            {"height_cm":180.0,"neck_cm":20.0,"torso_cm":52.0,"upper_arm_cm":33.0,
             "forearm_cm":26.0,"thigh_cm":44.0,"shin_cm":44.0,
             "shoulder_width_cm":40.0,"scan_method":"full"}
            """.trimIndent()
        )
        val profile = BodyProfile.fromJson(legacy)
        assertNull(profile.measuredSegments)
        assertTrue(BodySegment.ALL.all { profile.isMeasured(it) })
        assertTrue(profile.assumedSegments.isEmpty())
        assertEquals("Unknown", profile.qualityLabel)
    }

    @Test
    fun assumedSegmentsAreNotTrustedDownstream() {
        // Torso/thigh/forearm assumed (population), rest measured.
        val profile = BodyProfile(
            heightCm = 180.0, neckCm = 20.0, torsoCm = 0.288 * 180.0,
            upperArmCm = 33.0, forearmCm = 0.146 * 180.0,
            thighCm = 52.0, shinCm = 44.0,
            shoulderWidthCm = 40.0, scanMethod = "full",
            measuredSegments = setOf(
                BodySegment.NECK, BodySegment.UPPER_ARM,
                BodySegment.SHIN, BodySegment.SHOULDER_WIDTH
            )
        )
        // Waist-up calibration must not claim profile torso scaling.
        val waistUp = standingTrack(
            frames = 20, pxPerCm = 3.5, shoHalfWidthCm = 0.0,
            hide = intArrayOf(KP.L_KNEE, KP.R_KNEE, KP.L_ANK, KP.R_ANK)
        )
        val calib = CalibrateAndIdentify.calibrate(waistUp, heightCm = 180.0, profile = profile)
        // Measured upper arm may calibrate; assumed torso must not.
        assertFalse(
            "assumed torso used: ${calib.method}",
            calib.method == "profile_upper_body" || calib.method == "profile_torso" ||
                calib.method == "profile_full_chain"
        )

        // Bone filter must not mask frames using an assumed forearm length.
        val track = standingTrack(frames = 30, shoHalfWidthCm = 0.0)
        track.y[15][KP.L_WRI] = track.y[15][KP.L_ELB] + 2.5 * 26.0 * 3.0
        val (_, outliers) = CleaningAndAngles.sanitizeWithProfile(track, profile, cmPerPx = 1.0 / 3.0)
        assertEquals(0, outliers)

        // Femur/torso threshold adjustment must not fire from assumed thigh.
        val (_, notes) = Exercises.adjustForProfile(Exercises.PRESETS, profile)
        assertTrue(notes.none { it.contains("Squat") })
    }
}
