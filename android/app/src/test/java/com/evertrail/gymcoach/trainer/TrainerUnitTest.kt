package com.evertrail.gymcoach.trainer

import com.evertrail.gymcoach.capture.LiveRepTracker
import com.evertrail.gymcoach.capture.PreflightEvaluator
import com.evertrail.gymcoach.llm.CoachEvidence
import com.evertrail.gymcoach.llm.CoachFix
import com.evertrail.gymcoach.llm.CoachReport
import com.evertrail.gymcoach.llm.CoachValidator
import com.evertrail.gymcoach.pose.PoseFrame
import com.evertrail.gymcoach.pose.RtmPoseOnnxBackend
import com.evertrail.gymcoach.profile.BodyProfile
import com.evertrail.gymcoach.profile.BodyScanProcessor
import com.evertrail.gymcoach.reference.DtwAligner
import com.evertrail.gymcoach.reference.ReferenceTemplate
import com.evertrail.gymcoach.reference.ReferenceTemplateStore
import com.evertrail.gymcoach.reference.TemplateExtractor
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class TrainerUnitTest {

    @Test
    fun angle90Degrees() {
        val deg = CleaningAndAngles.angle(
            doubleArrayOf(0.0), doubleArrayOf(1.0),
            doubleArrayOf(0.0), doubleArrayOf(0.0),
            doubleArrayOf(1.0), doubleArrayOf(0.0)
        )
        assertEquals(90.0, deg[0], 1e-6)
    }

    @Test
    fun angle3dRotated90Degrees() {
        // Two orthonormal 3D vectors rotated in space: u = (1, 1, 0)/sqrt(2), v = (0, 0, 1)
        val s = 1.0 / sqrt(2.0)
        val deg = CleaningAndAngles.angle3d(
            doubleArrayOf(s + 2.0), doubleArrayOf(s + 3.0), doubleArrayOf(-1.0),
            doubleArrayOf(2.0), doubleArrayOf(3.0), doubleArrayOf(-1.0),
            doubleArrayOf(2.0), doubleArrayOf(3.0), doubleArrayOf(0.0)
        )
        assertEquals(90.0, deg[0], 1e-6)
    }

    @Test
    fun findRepsBothOrders() {
        val fps = 30.0
        val n = (12 * fps).toInt()
        val hTop = DoubleArray(n) { i -> 100.0 + 20.0 * cos(2.0 * PI * (i / fps) / 3.0) }
        val topReps = Motion.findReps(hTop, fps, "top", 10.0, 1.5)
        assertEquals(4, topReps.size)
        assertTrue(topReps.all { it.t0 < it.tMid && it.tMid < it.t1 })

        val hBot = DoubleArray(n) { i -> -hTop[i] + 200.0 }
        val botReps = Motion.findReps(hBot, fps, "bottom", 10.0, 1.5)
        assertEquals(4, botReps.size)
        assertTrue(botReps.all { it.t0 < it.tMid && it.tMid < it.t1 })
    }

    @Test
    fun findRepsAutoStartAndSpeedRefine() {
        val fps = 30.0
        val n = (12 * fps).toInt()
        // Starts at top (peak at t=0)
        val hTop = DoubleArray(n) { i -> 100.0 + 20.0 * cos(2.0 * PI * (i / fps) / 3.0) }
        val autoTop = Motion.findReps(hTop, fps, "auto", 10.0, 1.5)
        assertEquals(4, autoTop.size)
        assertTrue(autoTop.all { it.start == "top" && it.t0 < it.tMid && it.tMid < it.t1 })

        // Starts at bottom (valley at t=0)
        val hBot = DoubleArray(n) { i -> -hTop[i] + 200.0 }
        val autoBot = Motion.findReps(hBot, fps, "auto", 10.0, 1.5)
        assertEquals(4, autoBot.size)
        assertTrue(autoBot.all { it.start == "bottom" && it.t0 < it.tMid && it.tMid < it.t1 })
    }

    @Test
    fun itemScoresAndTopFix() {
        val metrics = mapOf(
            "elbow_max_deg" to 175.0,
            "elbow_min_deg" to 45.0,
            "elbow_travel_cm" to 3.0,
            "lean_change_max_deg" to 14.0,
            "shoulder_rise_cm" to 0.5,
            "lift_s" to 1.5,
            "top_hold_s" to 0.8,
            "lower_s" to 2.5
        )
        val dummyRep = Rep(0, 30, 60, "bottom", 28, 32, 0, 60)
        val scored = WorkoutAnalyzer.scoreRep(dummyRep, metrics, Exercises.CURL)
        assertEquals("no_swing", scored.topItem)
        assertTrue(scored.topFix?.lowercase()?.contains("swing") == true)
        assertTrue((scored.score ?: 100) < 100)
    }

    @Test
    fun allTenPresetsAndOverrides() {
        val expected = setOf(
            "curl", "squat", "squat_front", "pushup", "press",
            "deadlift", "row", "pullup", "lunge", "lateral_raise"
        )
        assertEquals(expected, Exercises.PRESETS.keys)

        val ovJson = """{"curl": {"min_range_cm": 12, "items": {"no_swing": {"good": 3, "bad": 10, "weight": 2.5}}}}"""
        val patched = Exercises.withOverrides(ovJson)
        val curl = patched["curl"]!!
        assertEquals(12.0, curl.minRangeCm, 1e-9)
        val noSwing = curl.items.first { it.id == "no_swing" }
        assertEquals(3.0, noSwing.good, 1e-9)
        assertEquals(10.0, noSwing.bad, 1e-9)
        assertEquals(2.5, noSwing.weight, 1e-9)
        // Original PRESETS remains unchanged
        assertEquals(15.0, Exercises.PRESETS["curl"]!!.minRangeCm, 1e-9)
    }

    @Test
    fun pressSkipsHiddenLegsAsNotMeasured() {
        // Synthetic side-view overhead press where knees & ankles are hidden (conf = 0.0)
        val fps = 30.0
        val tCount = 240 // 8 seconds, 3 press reps
        val x = Array(tCount) { DoubleArray(17) { 300.0 } }
        val y = Array(tCount) { DoubleArray(17) { 400.0 } }
        val conf = Array(tCount) { DoubleArray(17) { 0.95 } }
        val valid = BooleanArray(tCount) { true }

        for (t in 0 until tCount) {
            val sec = t / fps
            val phase = 0.5 - 0.5 * cos(2.0 * PI * sec / 2.5) // 0 at rack, 1 overhead
            // Upper body in view (side view: l/r shoulders overlapped)
            x[t][KP.NOSE] = 300.0; y[t][KP.NOSE] = 180.0
            x[t][KP.L_SHO] = 300.0; y[t][KP.L_SHO] = 260.0
            x[t][KP.R_SHO] = 305.0; y[t][KP.R_SHO] = 260.0
            x[t][KP.L_HIP] = 300.0; y[t][KP.L_HIP] = 460.0
            x[t][KP.R_HIP] = 305.0; y[t][KP.R_HIP] = 460.0
            // Arm moves from rack (shoulder height) to overhead
            val elbAngle = phase * (PI * 0.9)
            x[t][KP.L_ELB] = 330.0; y[t][KP.L_ELB] = 340.0 - 160.0 * phase
            x[t][KP.R_ELB] = 335.0; y[t][KP.R_ELB] = y[t][KP.L_ELB]
            x[t][KP.L_WRI] = 320.0 + 15.0 * sin(elbAngle); y[t][KP.L_WRI] = 240.0 - 200.0 * phase
            x[t][KP.R_WRI] = x[t][KP.L_WRI] + 5.0; y[t][KP.R_WRI] = y[t][KP.L_WRI]
            // Knees & ankles completely hidden
            for (j in intArrayOf(KP.L_KNEE, KP.R_KNEE, KP.L_ANK, KP.R_ANK)) {
                conf[t][j] = 0.0
                x[t][j] = Double.NaN
                y[t][j] = Double.NaN
            }
        }
        val track = PoseTrack(VideoMeta("synth_press", fps, 720, 1280, tCount), x, y, conf, valid)
        val res = WorkoutAnalyzer.analyze(track, heightCm = 175.0, exerciseOverride = "press")
        assertEquals("torso_fallback", res.calibration.method)
        assertTrue("Expected >= 2 reps, got ${res.reps.size}", res.reps.size >= 2)
        assertNotNull(res.summary.score)
        val nmIds = res.notMeasured.map { it.id }
        assertTrue("Expected no_leg_drive in notMeasured, got $nmIds", "no_leg_drive" in nmIds)
        val json = res.toJson()
        assertEquals("2D", json.getString("angle_mode"))
        assertTrue(json.getJSONArray("not_measured").length() >= 1)
    }

    @Test
    fun autoDetectFailureThrowsTypedExceptionAndOverrideRecovers() {
        // Standing still: no joint ranges, so identifyExercise returns
        // "unknown"/"no clear pattern". Auto must surface the typed
        // fallback exception (UI offers pick-and-rerun), never a raw
        // IllegalArgumentException string; an explicit pick on the
        // same track must analyze fine.
        val fps = 30.0
        val tCount = 90
        val x = Array(tCount) { DoubleArray(17) { 300.0 } }
        val y = Array(tCount) { DoubleArray(17) { 400.0 } }
        val conf = Array(tCount) { DoubleArray(17) { 0.95 } }
        val valid = BooleanArray(tCount) { true }
        for (t in 0 until tCount) {
            x[t][KP.NOSE] = 300.0; y[t][KP.NOSE] = 180.0
            x[t][KP.L_SHO] = 295.0; y[t][KP.L_SHO] = 260.0
            x[t][KP.R_SHO] = 305.0; y[t][KP.R_SHO] = 260.0
            x[t][KP.L_ELB] = 290.0; y[t][KP.L_ELB] = 360.0
            x[t][KP.R_ELB] = 310.0; y[t][KP.R_ELB] = 360.0
            x[t][KP.L_WRI] = 290.0; y[t][KP.L_WRI] = 460.0
            x[t][KP.R_WRI] = 310.0; y[t][KP.R_WRI] = 460.0
            x[t][KP.L_HIP] = 295.0; y[t][KP.L_HIP] = 480.0
            x[t][KP.R_HIP] = 305.0; y[t][KP.R_HIP] = 480.0
            x[t][KP.L_KNEE] = 295.0; y[t][KP.L_KNEE] = 680.0
            x[t][KP.R_KNEE] = 305.0; y[t][KP.R_KNEE] = 680.0
            x[t][KP.L_ANK] = 295.0; y[t][KP.L_ANK] = 880.0
            x[t][KP.R_ANK] = 305.0; y[t][KP.R_ANK] = 880.0
        }
        val track = PoseTrack(VideoMeta("synth_still", fps, 720, 1280, tCount), x, y, conf, valid)
        try {
            WorkoutAnalyzer.analyze(track, heightCm = 175.0, exerciseOverride = "auto")
            fail("expected ExerciseNotIdentifiedException")
        } catch (e: ExerciseNotIdentifiedException) {
            assertEquals("no clear pattern", e.identWhy)
            assertTrue("squat" in e.presetKeys)
            assertFalse(e.message!!.contains("IllegalArgument"))
        }
        val res = WorkoutAnalyzer.analyze(track, heightCm = 175.0, exerciseOverride = "squat")
        assertEquals("squat", res.exercise)
    }

    @Test
    fun coachValidatorAcceptsMeasuredAndFlagsHallucinated() {
        val workoutJson = JSONObject(
            """
            {
              "exercise": "curl",
              "set": {"score": 78, "n_reps": 3},
              "reps": [
                {
                  "rep": 1,
                  "score": 82,
                  "metrics": {"lean_change_max_deg": 11.5, "lower_s": 1.2},
                  "checklist": [{"label": "No torso swing", "value": 11.5, "passed": false}]
                }
              ]
            }
            """.trimIndent()
        )
        val good = CoachReport(
            summary = "Solid set, watch your torso swing.",
            fixes = listOf(
                CoachFix(
                    title = "Stop swinging",
                    why = "Your torso leaned 11.5 deg.",
                    cue = "Brace your abs",
                    drill = "Wall curls",
                    evidence = listOf(CoachEvidence("lean_change_max_deg", 11.5))
                )
            ),
            goodNews = "Good effort!",
            notMeasuredNote = "",
            safetyNote = "Stop if anything hurts and consult a professional."
        )
        assertTrue(CoachValidator.validate(good, workoutJson).isEmpty())

        val bad = good.copy(
            fixes = listOf(
                CoachFix(
                    title = "Fake stat",
                    why = "Made up number.",
                    cue = "Keep steady",
                    drill = "Tempo curls",
                    evidence = listOf(CoachEvidence("lean_change_max_deg", 42.0))
                )
            ),
            safetyNote = ""
        )
        val problems = CoachValidator.validate(bad, workoutJson)
        assertFalse(problems.isEmpty())
        assertTrue(problems.any { it.contains("42.0") })
        assertTrue(problems.any { it.contains("safety_note") })
    }

    private fun makeStandingTrack(
        frames: Int,
        pxPerCm: Double,
        heightCm: Double = 180.0,
        shoHalfWidthCm: Double = 20.0,
        torsoCm: Double = 52.0,
        thighCm: Double = 44.0,
        shinCm: Double = 44.0,
        neckCm: Double = 20.0,
        upperArmCm: Double = 33.0,
        forearmCm: Double = 26.0,
        hideLegs: Boolean = false
    ): PoseTrack {
        val x = Array(frames) { DoubleArray(17) }
        val y = Array(frames) { DoubleArray(17) }
        val conf = Array(frames) { DoubleArray(17) { 0.95 } }
        val valid = BooleanArray(frames) { true }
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
            if (hideLegs) {
                for (j in intArrayOf(KP.L_KNEE, KP.R_KNEE, KP.L_ANK, KP.R_ANK)) {
                    conf[t][j] = 0.0
                    x[t][j] = Double.NaN
                    y[t][j] = Double.NaN
                }
            }
        }
        return PoseTrack(VideoMeta("synth_scan_$heightCm", 30.0, 720, 1280, frames), x, y, conf, valid)
    }

    @Test
    fun bodyScanFullClipExtractsAccurateSegments() {
        val track = makeStandingTrack(frames = 25, pxPerCm = 3.0, heightCm = 180.0, shoHalfWidthCm = 0.0)
        val profile = BodyScanProcessor.scanFromFullClip(track, heightCm = 180.0)
        assertEquals("full", profile.scanMethod)
        assertEquals(52.0, profile.torsoCm, 2.0)
        assertEquals(33.0, profile.upperArmCm, 1.5)
        assertEquals(26.0, profile.forearmCm, 1.5)
        assertEquals(44.0, profile.thighCm, 2.0)
        assertEquals(44.0, profile.shinCm, 2.0)
        // JSON round-trip check
        val roundTrip = BodyProfile.fromJson(profile.toJson())
        assertEquals(profile.torsoCm, roundTrip.torsoCm, 1e-6)
        assertEquals(profile.thighToTorso, roundTrip.thighToTorso, 1e-6)
        assertEquals(profile.scanMethod, roundTrip.scanMethod)
    }

    @Test
    fun bodyScanSplitClipsLinksViaSharedTorso() {
        // Upper clip at 2.0 px/cm (farther), lower clip at 3.0 px/cm (closer)
        val upper = makeStandingTrack(frames = 20, pxPerCm = 2.0, shoHalfWidthCm = 0.0, hideLegs = true)
        val lower = makeStandingTrack(frames = 20, pxPerCm = 3.0, shoHalfWidthCm = 0.0, hideLegs = false)
        val profile = BodyScanProcessor.scanFromSplitClips(upper, lower, heightCm = 180.0)
        assertEquals("split", profile.scanMethod)
        // Shared torso link must recover exact proportions regardless of clip scale difference
        assertEquals(44.0 / 52.0, profile.thighToTorso, 0.03)
        assertEquals(52.0, profile.torsoCm, 1.5)
        assertEquals(33.0, profile.upperArmCm, 1.5)
        assertEquals(44.0, profile.thighCm, 1.5)
        assertEquals(44.0, profile.shinCm, 1.5)
    }

    @Test
    fun profileCalibrationWorksWaistUp() {
        val profile = BodyProfile(
            heightCm = 180.0, neckCm = 20.0, torsoCm = 52.0,
            upperArmCm = 33.0, forearmCm = 26.0,
            thighCm = 44.0, shinCm = 44.0,
            shoulderWidthCm = 40.0, scanMethod = "full"
        )
        val waistUp = makeStandingTrack(frames = 20, pxPerCm = 3.5, shoHalfWidthCm = 0.0, hideLegs = true)
        val calib = CalibrateAndIdentify.calibrate(waistUp, heightCm = 180.0, profile = profile)
        assertEquals("profile_upper_body", calib.method)
        assertEquals(1.0 / 3.5, calib.cmPerPx, 0.01)
    }

    @Test
    fun boneLengthSanityFilterRejectsStretchedOutlier() {
        val profile = BodyProfile(
            heightCm = 180.0, neckCm = 20.0, torsoCm = 52.0,
            upperArmCm = 33.0, forearmCm = 26.0,
            thighCm = 44.0, shinCm = 44.0,
            shoulderWidthCm = 40.0, scanMethod = "full"
        )
        val track = makeStandingTrack(frames = 30, pxPerCm = 3.0, shoHalfWidthCm = 0.0)
        val trueWristY = track.y[15][KP.L_WRI]
        // Inject a 2.5x stretched wrist glitch on frame 15
        track.y[15][KP.L_WRI] = track.y[15][KP.L_ELB] + 2.5 * 26.0 * 3.0
        val (sanitized, outliers) = CleaningAndAngles.sanitizeWithProfile(track, profile, cmPerPx = 1.0 / 3.0)
        assertTrue("Expected >= 1 outlier detected, got $outliers", outliers >= 1)
        assertEquals(trueWristY, sanitized.y[15][KP.L_WRI], 0.05 * trueWristY)
    }

    @Test
    fun cameraYawAndAnatomyAdjustedSquatThreshold() {
        // 1. Pure side view -> yaw ~0 deg
        val sideTrack = makeStandingTrack(frames = 20, pxPerCm = 3.0, shoHalfWidthCm = 0.0)
        val sideYaw = CalibrateAndIdentify.estimateCameraYawDeg(sideTrack, "side")
        assertEquals(0.0, sideYaw, 1.0)

        // 2. Diagonal view on expected "side" exercise -> yaw > 25 deg
        val diagTrack = makeStandingTrack(frames = 20, pxPerCm = 3.0, shoHalfWidthCm = 15.0)
        val diagYaw = CalibrateAndIdentify.estimateCameraYawDeg(diagTrack, "side")
        assertTrue("Expected diagonal yaw > 25 deg, got $diagYaw", diagYaw > 25.0)

        // 3. Long-femur BodyProfile shifts squat torso lean threshold upward
        val longFemur = BodyProfile(
            heightCm = 180.0, neckCm = 20.0, torsoCm = 50.0,
            upperArmCm = 33.0, forearmCm = 26.0,
            thighCm = 52.0, shinCm = 44.0, // thigh/torso = 1.04
            shoulderWidthCm = 40.0, scanMethod = "full"
        )
        val baseTorso = Exercises.PRESETS["squat"]!!.items.first { it.id == "torso" }
        val (adjusted, notes) = Exercises.adjustForProfile(Exercises.PRESETS, longFemur)
        val adjTorso = adjusted["squat"]!!.items.first { it.id == "torso" }
        assertTrue("Expected adjusted squat torso good > base, got ${adjTorso.good}", adjTorso.good > baseTorso.good)
        assertTrue("Expected adjustment notes", notes.any { it.contains("Squat") })
    }

    @Test
    fun preflightFlagsMissingAnklesForSquatButPassesCurl() {
        val waistUp = makeStandingTrack(frames = 1, pxPerCm = 3.0, shoHalfWidthCm = 0.0, hideLegs = true)
        val pf = PoseFrame(waistUp.x[0], waistUp.y[0], waistUp.conf[0], valid = true)

        val squatState = PreflightEvaluator.evaluate(pf, 720, 1280, Exercises.PRESETS["squat"]!!)
        assertFalse(squatState.ready)
        assertTrue("Expected 'ank' in missingRequired, got ${squatState.missingRequired}", "ank" in squatState.missingRequired)
        assertTrue("Expected 'Step back' prompt, got '${squatState.prompt}'", squatState.prompt.contains("Step back"))

        val curlState = PreflightEvaluator.evaluate(pf, 720, 1280, Exercises.PRESETS["curl"]!!)
        assertTrue("Expected curl preflight ready without legs, got '${curlState.prompt}'", curlState.ready)
    }

    @Test
    fun preflightFlagsOffAxisYawOver25Deg() {
        val diag = makeStandingTrack(frames = 1, pxPerCm = 3.0, shoHalfWidthCm = 15.0)
        val pf = PoseFrame(diag.x[0], diag.y[0], diag.conf[0], valid = true)
        val state = PreflightEvaluator.evaluate(pf, 720, 1280, Exercises.PRESETS["squat"]!!)
        assertFalse(state.ready)
        assertNotNull(state.yawErrorDeg)
        assertTrue("Expected yaw > 25, got ${state.yawErrorDeg}", state.yawErrorDeg!! > 25.0)
        assertTrue("Expected 'sideways' prompt, got '${state.prompt}'", state.prompt.contains("sideways"))
    }

    @Test
    fun liveRepTrackerCountsAndScoresSet() {
        val tracker = LiveRepTracker()
        val preset = Exercises.PRESETS["squat"]!!
        val fps = 30.0
        val frames = 240 // 8s -> 3 squat reps (~2.5s each)
        var lastCount = 0
        for (t in 0 until frames) {
            val sec = t / fps
            val phase = 0.5 - 0.5 * cos(2.0 * PI * sec / 2.5) // 0 standing, 1 bottom
            val x = DoubleArray(17) { 360.0 }
            val y = DoubleArray(17)
            val conf = DoubleArray(17) { 0.95 }
            val drop = 140.0 * phase
            y[KP.NOSE] = 160.0 + drop
            y[KP.L_SHO] = 240.0 + drop; y[KP.R_SHO] = y[KP.L_SHO]
            y[KP.L_ELB] = 330.0 + drop; y[KP.R_ELB] = y[KP.L_ELB]
            y[KP.L_WRI] = 400.0 + drop; y[KP.R_WRI] = y[KP.L_WRI]
            y[KP.L_HIP] = 400.0 + drop; y[KP.R_HIP] = y[KP.L_HIP]
            x[KP.L_HIP] = 360.0 - 40.0 * phase; x[KP.R_HIP] = x[KP.L_HIP]
            x[KP.L_KNEE] = 360.0 + 50.0 * phase; x[KP.R_KNEE] = x[KP.L_KNEE]
            y[KP.L_KNEE] = 530.0; y[KP.R_KNEE] = 530.0
            y[KP.L_ANK] = 660.0; y[KP.R_ANK] = 660.0
            val pf = PoseFrame(x, y, conf, valid = true)
            lastCount = tracker.addFrame(pf, (t * 1000.0 / fps).toLong(), 15_000_000L, 720, 1280, preset, 175.0, null)
        }
        assertTrue("Expected live rep count >= 2, got $lastCount", lastCount >= 2)
        val out = tracker.finish(175.0, "squat", "MediaPipe Full", "GPU", null, null)
        assertTrue("Expected scored reps >= 2, got ${out.result.reps.size}", out.result.reps.size >= 2)
        assertNotNull(out.result.summary.score)
    }

    private fun makeCurlTrack(
        durationS: Double,
        periodS: Double,
        topElbowDeg: Double,
        fps: Double = 30.0
    ): PoseTrack {
        val frames = (durationS * fps).toInt()
        val pxPerCm = 3.0
        val track = makeStandingTrack(frames = frames, pxPerCm = pxPerCm, shoHalfWidthCm = 0.0)
        val foreLen = 26.0 * pxPerCm
        for (t in 0 until frames) {
            val sec = t / fps
            val phase = 0.5 - 0.5 * cos(2.0 * PI * sec / periodS) // 0 bottom, 1 top
            val elbowDeg = 175.0 + (topElbowDeg - 175.0) * phase
            val rad = Math.toRadians(elbowDeg)
            val wx = track.x[t][KP.L_ELB] + foreLen * sin(rad)
            val wy = track.y[t][KP.L_ELB] - foreLen * cos(rad)
            track.x[t][KP.L_WRI] = wx; track.y[t][KP.L_WRI] = wy
            track.x[t][KP.R_WRI] = wx; track.y[t][KP.R_WRI] = wy
        }
        return track
    }

    @Test
    fun templateExtractorBuildsCanonicalCurveAndWeights() {
        val refClip = makeCurlTrack(durationS = 8.0, periodS = 2.5, topElbowDeg = 45.0)
        val tpl = TemplateExtractor.extract(refClip, name = "Demo Curl", heightCm = 180.0)
        assertEquals("demo_curl", tpl.id)
        assertEquals("wri", tpl.primaryJoint)
        assertEquals(TemplateExtractor.CURVE_LEN, tpl.canonicalCurve.size)
        assertTrue("Expected >= 2 ref reps, got ${tpl.refRepCount}", tpl.refRepCount >= 2)
        val elbowIdx = tpl.featureNames.indexOf("elbow_deg")
        assertTrue(
            "Expected elbow_deg to have highest weight, weights=${tpl.featureWeights.toList()}",
            tpl.featureWeights[elbowIdx] >= tpl.featureWeights.maxOrNull()!! - 1e-9
        )
        // JSON round-trip check
        val rt = ReferenceTemplate.fromJson(tpl.toJson())
        assertEquals(tpl.id, rt.id)
        assertEquals(tpl.primaryJoint, rt.primaryJoint)
        assertEquals(tpl.canonicalCurve.size, rt.canonicalCurve.size)
        assertEquals(tpl.featureWeights[elbowIdx], rt.featureWeights[elbowIdx], 1e-6)
    }

    @Test
    fun dtwAlignerScoresGoodRepHighRegardlessOfTempo() {
        val refClip = makeCurlTrack(durationS = 8.0, periodS = 2.5, topElbowDeg = 45.0)
        val tpl = TemplateExtractor.extract(refClip, name = "Demo Curl", heightCm = 180.0)
        // Same clean form, 1.5x slower tempo (period 3.75s)
        val slowGoodClip = makeCurlTrack(durationS = 12.0, periodS = 3.75, topElbowDeg = 45.0)
        val res = DtwAligner.analyzeAgainstTemplate(slowGoodClip, tpl, heightCm = 180.0)
        assertTrue("Expected >= 2 reps, got ${res.reps.size}", res.reps.size >= 2)
        assertNotNull(res.setScore)
        assertTrue("Expected clean slower curl score >= 85, got ${res.setScore}", res.setScore!! >= 85)
        assertTrue(
            "Expected tempoLiftRatio > 1.2 for slower set, got ${res.reps[0].tempoLiftRatio}",
            res.reps[0].tempoLiftRatio > 1.2
        )
    }

    @Test
    fun dtwAlignerFlagsFormErrorOutsideToleranceBand() {
        val refClip = makeCurlTrack(durationS = 8.0, periodS = 2.5, topElbowDeg = 45.0)
        val tpl = TemplateExtractor.extract(refClip, name = "Demo Curl", heightCm = 180.0, toleranceDeg = 14.0)
        // Half curl: stops at 95 deg instead of 45 deg (+50 deg error at turning point)
        val halfCurlClip = makeCurlTrack(durationS = 8.0, periodS = 2.5, topElbowDeg = 95.0)
        val res = DtwAligner.analyzeAgainstTemplate(halfCurlClip, tpl, heightCm = 180.0)
        assertTrue("Expected >= 2 reps, got ${res.reps.size}", res.reps.size >= 2)
        assertTrue("Expected reduced score < 85 for half curl, got ${res.setScore}", (res.setScore ?: 100) < 85)
        val badElbow = res.reps[0].keyDiffs.any { it.joint == "elbow_deg" && it.outsideTolerance }
        assertTrue("Expected elbow_deg flagged outsideTolerance", badElbow)
        assertTrue(
            "Expected topFix mentioning elbow_deg, got '${res.reps[0].topFix}'",
            res.reps[0].topFix?.contains("elbow_deg") == true
        )
    }

    @Test
    fun dtwJsonValidatesWithCoachValidator() {
        val refClip = makeCurlTrack(durationS = 8.0, periodS = 2.5, topElbowDeg = 45.0)
        val tpl = TemplateExtractor.extract(refClip, name = "Demo Curl", heightCm = 180.0)
        val userClip = makeCurlTrack(durationS = 8.0, periodS = 2.5, topElbowDeg = 90.0)
        val res = DtwAligner.analyzeAgainstTemplate(userClip, tpl, heightCm = 180.0)
        val json = res.toJson()
        assertEquals("reference_dtw", json.getString("mode"))

        val measuredScore = res.setScore!!.toDouble()
        val good = CoachReport(
            summary = "Good effort on Demo Curl.",
            fixes = listOf(
                CoachFix(
                    title = "Curl higher",
                    why = "Set score was ${res.setScore}.",
                    cue = "Squeeze to top",
                    drill = "Pause at top",
                    evidence = listOf(CoachEvidence("score", measuredScore))
                )
            ),
            goodNews = "Solid tempo",
            notMeasuredNote = "",
            safetyNote = "Stop if anything hurts."
        )
        assertTrue(CoachValidator.validate(good, json).isEmpty())

        val hallucinated = good.copy(
            fixes = listOf(
                CoachFix(
                    title = "Made up",
                    why = "Fake number",
                    cue = "Test",
                    drill = "Test",
                    evidence = listOf(CoachEvidence("elbow_deg", 1234.0))
                )
            )
        )
        assertFalse(CoachValidator.validate(hallucinated, json).isEmpty())
    }

    @Test
    fun adaptiveSmoothWindowScalesWithFps() {
        assertEquals(9, CleaningAndAngles.adaptiveSmoothWindow(30.0))
        assertEquals(7, CleaningAndAngles.adaptiveSmoothWindow(24.0))
        assertEquals(5, CleaningAndAngles.adaptiveSmoothWindow(12.0))
        assertEquals(5, CleaningAndAngles.adaptiveSmoothWindow(15.0))
        assertEquals(9, CleaningAndAngles.adaptiveSmoothWindow(60.0))
    }

    private fun makeSquatTrackWithStance(
        frames: Int = 240,
        fps: Double = 30.0,
        ankleSepTorsoRatio: Double = 0.0,
        shoHalfWidthCm: Double = 0.0,
        withCorrupted3d: Boolean = false
    ): PoseTrack {
        val pxPerCm = 3.0
        val torsoPx = 50.0 * pxPerCm // 150 px
        val x = Array(frames) { DoubleArray(17) { 360.0 } }
        val y = Array(frames) { DoubleArray(17) }
        val conf = Array(frames) { DoubleArray(17) { 0.95 } }
        val valid = BooleanArray(frames) { true }
        val wx = if (withCorrupted3d) Array(frames) { DoubleArray(17) { 0.0 } } else null
        val wy = if (withCorrupted3d) Array(frames) { DoubleArray(17) { 0.0 } } else null
        val wz = if (withCorrupted3d) Array(frames) { DoubleArray(17) { 0.0 } } else null
        val ankSepPx = ankleSepTorsoRatio * torsoPx
        val hw = shoHalfWidthCm * pxPerCm

        for (t in 0 until frames) {
            val sec = t / fps
            val phase = 0.5 - 0.5 * cos(2.0 * PI * sec / 2.5) // 0 standing, 1 bottom
            val drop = 140.0 * phase
            x[t][KP.NOSE] = 360.0; y[t][KP.NOSE] = 170.0 + drop
            x[t][KP.L_SHO] = 360.0 - hw; y[t][KP.L_SHO] = 250.0 + drop
            x[t][KP.R_SHO] = 360.0 + hw; y[t][KP.R_SHO] = 250.0 + drop
            x[t][KP.L_ELB] = 360.0 - hw; y[t][KP.L_ELB] = 340.0 + drop
            x[t][KP.R_ELB] = 360.0 + hw; y[t][KP.R_ELB] = 340.0 + drop
            x[t][KP.L_WRI] = 360.0 - hw; y[t][KP.L_WRI] = 410.0 + drop
            x[t][KP.R_WRI] = 360.0 + hw; y[t][KP.R_WRI] = 410.0 + drop
            x[t][KP.L_HIP] = 360.0 - 40.0 * phase; y[t][KP.L_HIP] = 400.0 + drop
            x[t][KP.R_HIP] = 360.0 - 40.0 * phase; y[t][KP.R_HIP] = 400.0 + drop
            x[t][KP.L_KNEE] = 360.0 + 55.0 * phase; y[t][KP.L_KNEE] = 530.0
            x[t][KP.R_KNEE] = 360.0 + 55.0 * phase; y[t][KP.R_KNEE] = 530.0
            x[t][KP.L_ANK] = 360.0 - ankSepPx * 0.5; y[t][KP.L_ANK] = 660.0
            x[t][KP.R_ANK] = 360.0 + ankSepPx * 0.5; y[t][KP.R_ANK] = 660.0

            if (withCorrupted3d) {
                // Intentionally biased 3D z-coordinates forming a sharp ~90 deg knee angle at all times
                wx!![t][KP.L_HIP] = 0.0; wy!![t][KP.L_HIP] = 0.4; wz!![t][KP.L_HIP] = 0.0
                wx[t][KP.L_KNEE] = 0.0; wy[t][KP.L_KNEE] = 0.0; wz[t][KP.L_KNEE] = 0.0
                wx[t][KP.L_ANK] = 0.0; wy[t][KP.L_ANK] = 0.0; wz[t][KP.L_ANK] = 0.4
                wx[t][KP.R_HIP] = 0.0; wy[t][KP.R_HIP] = 0.4; wz[t][KP.R_HIP] = 0.0
                wx[t][KP.R_KNEE] = 0.0; wy[t][KP.R_KNEE] = 0.0; wz[t][KP.R_KNEE] = 0.0
                wx[t][KP.R_ANK] = 0.0; wy[t][KP.R_ANK] = 0.0; wz[t][KP.R_ANK] = 0.4
                // Valid shoulders/hips/elbows/wrists so 3D angle calculations remain finite
                wx[t][KP.L_SHO] = 0.0; wy[t][KP.L_SHO] = 0.8; wz[t][KP.L_SHO] = 0.0
                wx[t][KP.R_SHO] = 0.0; wy[t][KP.R_SHO] = 0.8; wz[t][KP.R_SHO] = 0.0
                wx[t][KP.L_ELB] = 0.0; wy[t][KP.L_ELB] = 0.6; wz[t][KP.L_ELB] = 0.1
                wx[t][KP.R_ELB] = 0.0; wy[t][KP.R_ELB] = 0.6; wz[t][KP.R_ELB] = 0.1
                wx[t][KP.L_WRI] = 0.0; wy[t][KP.L_WRI] = 0.4; wz[t][KP.L_WRI] = 0.2
                wx[t][KP.R_WRI] = 0.0; wy[t][KP.R_WRI] = 0.4; wz[t][KP.R_WRI] = 0.2
            }
        }
        return PoseTrack(VideoMeta("synth_squat_stance", fps, 720, 1280, frames), x, y, conf, valid, wx, wy, wz)
    }

    @Test
    fun identifyExerciseSeparatesSquatFromLunge() {
        val modStanceSquat = makeSquatTrackWithStance(ankleSepTorsoRatio = 0.6)
        val (id1, _) = CalibrateAndIdentify.identifyExercise(modStanceSquat)
        assertEquals("squat", id1)

        val splitStanceLunge = makeSquatTrackWithStance(ankleSepTorsoRatio = 1.0)
        val (id2, _) = CalibrateAndIdentify.identifyExercise(splitStanceLunge)
        assertEquals("lunge", id2)
    }

    @Test
    fun workoutAnalyzerPrefers2dOnSquareViewAndUses3dWhenYawed() {
        val squareWith3d = makeSquatTrackWithStance(shoHalfWidthCm = 0.0, withCorrupted3d = true)
        val squareRes = WorkoutAnalyzer.analyze(squareWith3d, heightCm = 175.0, exerciseOverride = "squat")
        assertEquals("2D", squareRes.angleMode)

        val yawedWith3d = makeSquatTrackWithStance(shoHalfWidthCm = 15.0, withCorrupted3d = true)
        val yawedRes = WorkoutAnalyzer.analyze(yawedWith3d, heightCm = 175.0, exerciseOverride = "squat")
        assertEquals("3D (yaw-compensated)", yawedRes.angleMode)
    }

    @Test
    fun liveRepTrackerIgnoresSingleLowConfSpike() {
        val tracker = LiveRepTracker()
        val preset = Exercises.PRESETS["squat"]!!
        val fps = 30.0
        val frames = 240
        var lastCount = 0
        for (t in 0 until frames) {
            val sec = t / fps
            val phase = 0.5 - 0.5 * cos(2.0 * PI * sec / 2.5)
            val x = DoubleArray(17) { 360.0 }
            val y = DoubleArray(17)
            val conf = DoubleArray(17) { 0.95 }
            val drop = 140.0 * phase
            y[KP.NOSE] = 160.0 + drop
            y[KP.L_SHO] = 240.0 + drop; y[KP.R_SHO] = y[KP.L_SHO]
            y[KP.L_ELB] = 330.0 + drop; y[KP.R_ELB] = y[KP.L_ELB]
            y[KP.L_WRI] = 400.0 + drop; y[KP.R_WRI] = y[KP.L_WRI]
            y[KP.L_HIP] = 400.0 + drop; y[KP.R_HIP] = y[KP.L_HIP]
            x[KP.L_HIP] = 360.0 - 40.0 * phase; x[KP.R_HIP] = x[KP.L_HIP]
            x[KP.L_KNEE] = 360.0 + 50.0 * phase; x[KP.R_KNEE] = x[KP.L_KNEE]
            y[KP.L_KNEE] = 530.0; y[KP.R_KNEE] = 530.0
            y[KP.L_ANK] = 660.0; y[KP.R_ANK] = 660.0
            // Inject a huge low-confidence glitch spike on frame 100
            if (t == 100) {
                y[KP.L_HIP] = -5000.0
                y[KP.R_HIP] = -5000.0
                conf[KP.L_HIP] = 0.05
                conf[KP.R_HIP] = 0.05
            }
            val pf = PoseFrame(x, y, conf, valid = true)
            lastCount = tracker.addFrame(pf, (t * 1000.0 / fps).toLong(), 15_000_000L, 720, 1280, preset, 175.0, null)
        }
        assertTrue("Expected live rep count >= 2 despite glitch spike, got $lastCount", lastCount >= 2)
        val cleanOut = tracker.finish(175.0, "squat", "MediaPipe Full", "CPU", null, null)
        assertTrue("Expected scored reps >= 2, got ${cleanOut.result.reps.size}", cleanOut.result.reps.size >= 2)
    }

    @Test
    fun perRepBaselineIgnoresWalkInLean() {
        val fps = 30.0
        val walkInFrames = 30 // 1.0s bent over picking up dumbbells
        val repFrames = 240   // 8.0s -> 3 upright curls
        val total = walkInFrames + repFrames
        val pxPerCm = 3.0
        val tr = makeStandingTrack(frames = total, pxPerCm = pxPerCm, shoHalfWidthCm = 0.0)
        val foreLen = 26.0 * pxPerCm
        for (t in 0 until total) {
            if (t < walkInFrames) {
                // Strong forward torso lean (~35 deg) during first second only
                val torsoPx = 52.0 * pxPerCm
                val leanRad = Math.toRadians(35.0)
                val sx = tr.x[t][KP.L_HIP] + torsoPx * sin(leanRad)
                val sy = tr.y[t][KP.L_HIP] - torsoPx * cos(leanRad)
                tr.x[t][KP.L_SHO] = sx; tr.y[t][KP.L_SHO] = sy
                tr.x[t][KP.R_SHO] = sx; tr.y[t][KP.R_SHO] = sy
                tr.x[t][KP.NOSE] = sx + 20.0; tr.y[t][KP.NOSE] = sy - 50.0
                tr.x[t][KP.L_ELB] = sx; tr.y[t][KP.L_ELB] = sy + 33.0 * pxPerCm
                tr.x[t][KP.R_ELB] = sx; tr.y[t][KP.R_ELB] = sy + 33.0 * pxPerCm
                tr.x[t][KP.L_WRI] = sx; tr.y[t][KP.L_WRI] = tr.y[t][KP.L_ELB] + foreLen
                tr.x[t][KP.R_WRI] = sx; tr.y[t][KP.R_WRI] = tr.y[t][KP.L_ELB] + foreLen
            } else {
                val sec = (t - walkInFrames) / fps
                val phase = 0.5 - 0.5 * cos(2.0 * PI * sec / 2.5)
                val elbowDeg = 175.0 + (45.0 - 175.0) * phase
                val rad = Math.toRadians(elbowDeg)
                val wx = tr.x[t][KP.L_ELB] + foreLen * sin(rad)
                val wy = tr.y[t][KP.L_ELB] - foreLen * cos(rad)
                tr.x[t][KP.L_WRI] = wx; tr.y[t][KP.L_WRI] = wy
                tr.x[t][KP.R_WRI] = wx; tr.y[t][KP.R_WRI] = wy
            }
        }
        val res = WorkoutAnalyzer.analyze(tr, heightCm = 180.0, exerciseOverride = "curl")
        assertTrue("Expected >= 2 curl reps, got ${res.reps.size}", res.reps.size >= 2)
        val firstRep = res.reps[0]
        val leanDelta = firstRep.metrics["lean_change_max_deg"] ?: 999.0
        assertTrue("Expected per-rep lean change < 6 deg ignoring walk-in, got $leanDelta", leanDelta < 6.0)
        val noSwing = firstRep.items.first { it.id == "no_swing" }
        assertEquals(true, noSwing.passed)
    }

    @Test
    fun signedPushupBodyLineDistinguishesSagFromPike() {
        val frames = 10
        fun makeHorizontalPushup(hipDyPx: Double): PoseTrack {
            val x = Array(frames) { DoubleArray(17) }
            val y = Array(frames) { DoubleArray(17) }
            val conf = Array(frames) { DoubleArray(17) { 0.95 } }
            val valid = BooleanArray(frames) { true }
            for (t in 0 until frames) {
                x[t][KP.L_SHO] = 200.0; y[t][KP.L_SHO] = 400.0
                x[t][KP.R_SHO] = 200.0; y[t][KP.R_SHO] = 400.0
                x[t][KP.L_HIP] = 350.0; y[t][KP.L_HIP] = 400.0 + hipDyPx
                x[t][KP.R_HIP] = 350.0; y[t][KP.R_HIP] = 400.0 + hipDyPx
                x[t][KP.L_ANK] = 500.0; y[t][KP.L_ANK] = 400.0
                x[t][KP.R_ANK] = 500.0; y[t][KP.R_ANK] = 400.0
            }
            return PoseTrack(VideoMeta("synth_pushup", 30.0, 720, 1280, frames), x, y, conf, valid)
        }
        val sagDev = CleaningAndAngles.signedBodyLineDevDeg(makeHorizontalPushup(+60.0), "l")[0]
        val pikeDev = CleaningAndAngles.signedBodyLineDevDeg(makeHorizontalPushup(-60.0), "l")[0]
        assertTrue("Expected positive sag deviation, got $sagDev", sagDev > 20.0)
        assertTrue("Expected negative pike deviation, got $pikeDev", pikeDev < -20.0)

        val bodyLineSpec = Exercises.PUSHUP.first { it.id == "body_line" }
        val dummyRep = Rep(0, 5, 9, "top", 4, 6, 0, 9)
        val sagScored = WorkoutAnalyzer.scoreRep(dummyRep, mapOf("body_line_signed_deg" to sagDev), listOf(bodyLineSpec))
        val pikeScored = WorkoutAnalyzer.scoreRep(dummyRep, mapOf("body_line_signed_deg" to pikeDev), listOf(bodyLineSpec))
        assertTrue("Expected sagging cue, got ${sagScored.topFix}", sagScored.topFix?.contains("sagging") == true)
        assertTrue("Expected piking cue, got ${pikeScored.topFix}", pikeScored.topFix?.contains("piking") == true)
    }

    @Test
    fun trainingStyleAdjustsLowerThresholdAndWeights() {
        val controlled = Exercises.applyTrainingStyle(Exercises.PRESETS, TrainingStyle.CONTROLLED)
        val explosive = Exercises.applyTrainingStyle(Exercises.PRESETS, TrainingStyle.EXPLOSIVE)
        val cLower = controlled["curl"]!!.items.first { it.id == "lower_time" }
        val eLower = explosive["curl"]!!.items.first { it.id == "lower_time" }
        val bLower = Exercises.PRESETS["curl"]!!.items.first { it.id == "lower_time" }
        assertTrue("Controlled lower good (${cLower.good}) should exceed balanced (${bLower.good})", cLower.good > bLower.good)
        assertTrue("Explosive lower good (${eLower.good}) should be below balanced (${bLower.good})", eLower.good < bLower.good)
        assertTrue("Controlled lower weight (${cLower.weight}) should exceed explosive (${eLower.weight})", cLower.weight > eLower.weight)
    }

    @Test
    fun setSummaryComputesVelocityLossForSlowingReps() {
        val fps = 30.0
        val durations = listOf(1.6, 2.4, 3.6) // progressively slower reps -> velocity drops
        val pxPerCm = 3.0
        val foreLen = 26.0 * pxPerCm
        val total = (durations.sum() * fps).toInt() + 10
        val tr = makeStandingTrack(frames = total, pxPerCm = pxPerCm, shoHalfWidthCm = 0.0)
        var t = 0
        for (dur in durations) {
            val nRep = (dur * fps).toInt()
            for (k in 0 until nRep) {
                if (t >= total) break
                val phase = 0.5 - 0.5 * cos(2.0 * PI * k / nRep)
                val elbowDeg = 175.0 + (45.0 - 175.0) * phase
                val rad = Math.toRadians(elbowDeg)
                val wx = tr.x[t][KP.L_ELB] + foreLen * sin(rad)
                val wy = tr.y[t][KP.L_ELB] - foreLen * cos(rad)
                tr.x[t][KP.L_WRI] = wx; tr.y[t][KP.L_WRI] = wy
                tr.x[t][KP.R_WRI] = wx; tr.y[t][KP.R_WRI] = wy
                t++
            }
        }
        val res = WorkoutAnalyzer.analyze(tr, heightCm = 180.0, exerciseOverride = "curl")
        assertTrue("Expected >= 2 reps, got ${res.reps.size}", res.reps.size >= 2)
        val vl = res.summary.velocityLossPct
        assertNotNull("Expected non-null velocityLossPct", vl)
        assertTrue("Expected positive velocity drop for slowing reps, got $vl", vl!! > 10.0)
    }

    @Test
    fun asymmetricDtwTemplateStoresTurningPointAndKeyDiffs() {
        val fps = 30.0
        val repLen = (4.0 * fps).toInt() // 1s up, 3s down
        val upLen = (1.0 * fps).toInt()
        val numReps = 3
        val total = repLen * numReps
        val pxPerCm = 3.0
        val foreLen = 26.0 * pxPerCm
        val tr = makeStandingTrack(frames = total, pxPerCm = pxPerCm, shoHalfWidthCm = 0.0)
        for (r in 0 until numReps) {
            for (k in 0 until repLen) {
                val t = r * repLen + k
                val phase = if (k < upLen) {
                    0.5 - 0.5 * cos(PI * k / upLen)
                } else {
                    0.5 + 0.5 * cos(PI * (k - upLen) / (repLen - upLen))
                }
                val elbowDeg = 175.0 + (45.0 - 175.0) * phase
                val rad = Math.toRadians(elbowDeg)
                val wx = tr.x[t][KP.L_ELB] + foreLen * sin(rad)
                val wy = tr.y[t][KP.L_ELB] - foreLen * cos(rad)
                tr.x[t][KP.L_WRI] = wx; tr.y[t][KP.L_WRI] = wy
                tr.x[t][KP.R_WRI] = wx; tr.y[t][KP.R_WRI] = wy
            }
        }
        val tpl = TemplateExtractor.extract(tr, name = "Tempo Curl", heightCm = 180.0)
        assertTrue("Expected early turning point (< 20) for 1s-up/3s-down curl, got ${tpl.turningPointIdx}", tpl.turningPointIdx < 20)
        val rt = ReferenceTemplate.fromJson(tpl.toJson())
        assertEquals(tpl.turningPointIdx, rt.turningPointIdx)

        val dtwJson = DtwAligner.analyzeAgainstTemplate(tr, tpl, heightCm = 180.0).toJson()
        val repsArr = dtwJson.getJSONArray("reps")
        assertTrue(repsArr.length() >= 2)
        assertTrue(repsArr.getJSONObject(0).getJSONArray("key_diffs").length() > 0)
    }

    @Test
    fun rtmPoseDecodeSimccMatchesMmposeScoresAndCoords() {
        val simccX = Array(17) { FloatArray(384) }
        val simccY = Array(17) { FloatArray(512) }
        // Joints 0..5 clearly visible (peaks 0.72 / 0.68 -> conf 0.68)
        for (j in 0..5) {
            simccX[j][192] = 0.72f // crop x = 96 (center of 192)
            simccY[j][256] = 0.68f // crop y = 128 (center of 256)
        }
        // Joint 6 occluded (peaks 0.12 / 0.18 -> conf 0.12)
        simccX[6][100] = 0.12f
        simccY[6][100] = 0.18f

        val pf = RtmPoseOnnxBackend.decodeSimcc(
            simccX = simccX,
            simccY = simccY,
            boxLeft = 100f,
            boxTop = 200f,
            boxWidth = 384f,
            boxHeight = 512f
        )
        assertTrue("Expected frame valid with 6 visible joints", pf.valid)
        assertEquals(0.68, pf.conf[0], 1e-4)
        assertEquals(100.0 + 192.0, pf.x[0], 1e-3)
        assertEquals(200.0 + 256.0, pf.y[0], 1e-3)
        assertEquals(0.12, pf.conf[6], 1e-4)
        assertTrue("Expected occluded joint < 0.3", pf.conf[6] < 0.3)
    }

    @Test
    fun referenceTemplateRoundTripsStatisticalFieldsFromTrainingSchema() {
        val base = makeCurlTrack(durationS = 8.0, periodS = 2.5, topElbowDeg = 45.0)
        val tpl = TemplateExtractor.extract(base, name = "Stats Curl", heightCm = 180.0)
        val pyJson = tpl.toJson().apply {
            put("truth_tier", "gold_multi_video")
            put("quality_score", 92.5)
            put("ref_clip_count", 4)
            put("tempo_stats", JSONObject().apply {
                put("avg_lift_s", tpl.avgLiftS)
                put("lift_std_s", 0.32)
                put("avg_lower_s", tpl.avgLowerS)
                put("lower_std_s", 0.41)
            })
            remove("lift_std_s")
            remove("lower_std_s")
        }
        val parsed = ReferenceTemplate.fromJson(pyJson)
        assertEquals("gold_multi_video", parsed.truthTier)
        assertEquals(92.5, parsed.qualityScore!!, 1e-4)
        assertEquals(4, parsed.refClipCount)
        assertEquals(0.32, parsed.liftStdS!!, 1e-4)
        assertEquals(0.41, parsed.lowerStdS!!, 1e-4)
        assertNotNull(parsed.canonicalWithinStd)
        assertNotNull(parsed.canonicalP10)
        assertNotNull(parsed.canonicalP90)
        assertEquals(TemplateExtractor.CURVE_LEN, parsed.canonicalWithinStd!!.size)

        val roundTrip = ReferenceTemplate.fromJson(parsed.toJson())
        assertEquals(parsed.truthTier, roundTrip.truthTier)
        assertEquals(parsed.refClipCount, roundTrip.refClipCount)
        assertEquals(parsed.liftStdS!!, roundTrip.liftStdS!!, 1e-4)
        assertEquals(parsed.lowerStdS!!, roundTrip.lowerStdS!!, 1e-4)
        assertEquals(parsed.canonicalP10!![25][0], roundTrip.canonicalP10!![25][0], 1e-4)
    }

    @Test
    fun dtwAlignerComputesSetMediansZScoresAndRmsZ() {
        val refClip = makeCurlTrack(durationS = 8.0, periodS = 2.5, topElbowDeg = 45.0)
        val tpl = TemplateExtractor.extract(refClip, name = "Demo Curl", heightCm = 180.0, toleranceDeg = 14.0)
        val cleanClip = makeCurlTrack(durationS = 8.0, periodS = 2.6, topElbowDeg = 47.0)
        val flawedClip = makeCurlTrack(durationS = 8.0, periodS = 2.5, topElbowDeg = 95.0)

        val goodRes = DtwAligner.analyzeAgainstTemplate(cleanClip, tpl, heightCm = 180.0)
        val badRes = DtwAligner.analyzeAgainstTemplate(flawedClip, tpl, heightCm = 180.0)

        assertNotNull(goodRes.rmsZScore)
        assertNotNull(badRes.rmsZScore)
        assertTrue("Expected low RMS z for clean curl, got ${goodRes.rmsZScore}", goodRes.rmsZScore!! < 1.5)
        assertTrue("Expected high RMS z for flawed half curl, got ${badRes.rmsZScore}", badRes.rmsZScore!! > 2.0)
        assertTrue("Expected traitComparisons populated", badRes.traitComparisons.isNotEmpty())
        val worstAngle = badRes.traitComparisons.first {
            it.joint != "tempo_lift" && it.joint != "tempo_lower" && it.outsideTolerance
        }
        assertNotNull(worstAngle.zScore)
        assertTrue("Expected fix text with z=, got '${badRes.topRepeatedFix}'", badRes.topRepeatedFix?.contains("z=") == true)

        val json = badRes.toJson()
        assertTrue(json.has("trait_comparisons"))
        assertTrue(json.getJSONObject("set").has("rms_z_score"))
        val report = CoachReport(
            summary = "Top elbow angle was higher than reference median.",
            fixes = listOf(
                CoachFix(
                    title = "Curl higher",
                    why = "At turning point, elbow angle median deviated from reference.",
                    cue = "Pull wrists to shoulders",
                    drill = "Pause at top",
                    evidence = listOf(
                        CoachEvidence("ref_median", worstAngle.refMedianDeg),
                        CoachEvidence("z_score", worstAngle.zScore!!)
                    )
                )
            ),
            goodNews = "Steady tempo",
            notMeasuredNote = "",
            safetyNote = "Stop if anything hurts."
        )
        val problems = CoachValidator.validate(report, json)
        assertTrue("Expected CoachValidator to accept z_score and ref_median, got $problems", problems.isEmpty())
    }

    @Test
    fun oldTemplateWithoutStatsStillParsesAndCompares() {
        val base = makeCurlTrack(durationS = 8.0, periodS = 2.5, topElbowDeg = 45.0)
        val tpl = TemplateExtractor.extract(base, name = "Legacy Curl", heightCm = 180.0)
        val legacyJson = tpl.toJson().apply {
            // Simulate a template saved before the z-score layer existed.
            listOf(
                "truth_tier", "quality_score", "ref_clip_count",
                "canonical_std", "canonical_within_std", "canonical_p10", "canonical_p90",
                "lift_std_s", "lower_std_s", "tempo_stats"
            ).forEach { remove(it) }
        }
        val parsed = ReferenceTemplate.fromJson(legacyJson)
        assertEquals("user_recorded", parsed.truthTier)
        assertEquals(1, parsed.refClipCount)
        assertTrue(parsed.canonicalStd == null && parsed.canonicalWithinStd == null)
        assertTrue(parsed.canonicalP10 == null && parsed.canonicalP90 == null)
        assertTrue(parsed.liftStdS == null && parsed.lowerStdS == null)

        val res = DtwAligner.analyzeAgainstTemplate(base, parsed, heightCm = 180.0)
        assertTrue(res.rmsZScore == null)
        assertTrue(res.traitComparisons.all { it.zScore == null && !it.outsideP10P90 })
        assertNotNull(res.setScore)
    }

    @Test
    fun templateIdSanitizationRejectsPathTraversal() {
        assertEquals("bb_back_squat", ReferenceTemplateStore.sanitizeId("bb_back_squat"))
        assertEquals("my-template.v1", ReferenceTemplateStore.sanitizeId(" my-template.v1 "))
        for (bad in listOf("../evil", "..\\evil", "a/b", "a\\b", "..", ".", "", "   ", "/abs/path", "x/../../y")) {
            try {
                ReferenceTemplateStore.sanitizeId(bad)
                fail("Expected sanitizeId to reject '$bad'")
            } catch (_: IllegalArgumentException) {
                // expected
            }
        }
    }
}
