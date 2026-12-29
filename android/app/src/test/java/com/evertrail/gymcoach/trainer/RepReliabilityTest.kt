package com.evertrail.gymcoach.trainer

import com.evertrail.gymcoach.capture.LiveRepTracker
import com.evertrail.gymcoach.data.transfer.CoachingData
import com.evertrail.gymcoach.data.transfer.CoachingLabels
import com.evertrail.gymcoach.llm.CoachFix
import com.evertrail.gymcoach.llm.CoachValidator
import com.evertrail.gymcoach.pose.PoseFrame
import com.evertrail.gymcoach.reference.DtwAligner
import com.evertrail.gymcoach.reference.TemplateExtractor
import com.evertrail.gymcoach.ui.screens.verdictText
import com.evertrail.gymcoach.video.BenchmarkMetrics
import com.evertrail.gymcoach.video.PoseRecording
import java.io.StringWriter
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class RepReliabilityTest {
    private val fps = 30.0

    @Test
    fun splitMotionIsNotARepAndCompleteRepsKeepTheirVideoTimestamps() {
        for (rate in listOf(15, 20, 30, 60)) {
            val cycle = DoubleArray(2 * rate + 1) { 25 * (1 - cos(PI * it / rate)) }
            val gap = DoubleArray(rate) { Double.NaN }
            val broken = cycle.copyOfRange(0, rate + 1) + gap + cycle.copyOfRange(rate, cycle.size)
            assertTrue(Motion.findReps(broken, rate.toDouble(), "bottom", 15.0, 1.5).isEmpty())
            val clip = gap + cycle + gap + broken + gap + cycle + gap
            val found = Motion.findReps(clip, rate.toDouble(), "auto", 15.0, 1.5)
            assertEquals(2, found.size)
            assertEquals(2 * rate, found.first().tMid)
            assertEquals(clip.lastIndex - 2 * rate, found.last().tMid)
            for (rep in found) {
                assertTrue((rep.e0..rep.e1).all { clip[it].isFinite() })
                assertTrue(rep.t0 < rep.holdLo && rep.holdHi < rep.t1)
            }
        }
    }

    @Test
    fun isolatedSpikeInAStationaryTrackIsNotARep() {
        val h = DoubleArray(120)
        h[50] = 75.0
        assertTrue(Motion.findReps(h, fps, "bottom", 15.0, 1.5).isEmpty())
    }

    // Three two-second curls. Both sides are visible, with constant bone lengths.
    private fun curls(): PoseTrack {
        val n = 181
        val x = Array(n) { DoubleArray(17) { 300.0 } }
        val y = Array(n) { DoubleArray(17) { 150.0 } }
        for (t in 0 until n) {
            val angle = Math.toRadians(175 - 130 * (1 - cos(PI * t / 30)) / 2)
            for (side in 0..1) {
                y[t][KP.L_SHO + side] = 210.0
                y[t][KP.L_HIP + side] = 360.0
                y[t][KP.L_KNEE + side] = 490.0
                y[t][KP.L_ANK + side] = 620.0
                y[t][KP.L_ELB + side] = 305.0
                y[t][KP.L_WRI + side] = 305 - 78 * cos(angle)
                x[t][KP.L_WRI + side] = 300 + 78 * sin(angle)
            }
        }
        return PoseTrack(VideoMeta("curls", fps, 720, 960, n), x, y,
            Array(n) { DoubleArray(17) { 0.95 } }, BooleanArray(n) { true })
    }

    @Test fun reviewIdentifiesAShorterLaterCurlAndKeepsTheCoachUnscored() {
        val clip = curls()
        for (t in 120 until clip.size) {
            val angle = Math.toRadians(175 - 90 * (1 - cos(PI * t / 30)) / 2)
            for (s in 0..1) {
                clip.y[t][KP.L_WRI + s] = 305 - 78 * cos(angle)
                clip.x[t][KP.L_WRI + s] = 300 + 78 * sin(angle)
            }
        }
        val result = WorkoutAnalyzer.analyze(clip, 175.0, "dumbbell-curl",
            analysisType = AnalysisTypes.REVIEW, selectedView = "side")
        assertEquals(3, result.reps.size)
        assertEquals(3, result.observations.single { it.id == "range_deg" }.rep)
        assertEquals(0.0, result.reps.last().metrics.getValue("arm_travel_deg"), 0.1)
        val json = result.toJson()
        val local = CoachValidator.fallbackReport(json)
        assertTrue("/100" !in local.summary && "Rep 3" in local.summary)
        val madeUp = local.copy(fixes = listOf(CoachFix("Fault", "", "", "", emptyList())))
        assertTrue(CoachValidator.validate(madeUp, json).isNotEmpty())
    }

    @Test fun pressAndPullUseOppositeTimingAndWeakTrackingWithholdsComparison() {
        val clip = curls()
        // Compress the flexion phase into a third of each cycle.
        for (t in 0 until clip.size) {
            val p = t % 60
            val phase = if (p <= 20) p / 20.0 else (60 - p) / 40.0
            val angle = Math.toRadians(175 - 130 * (1 - cos(PI * phase)) / 2)
            for (s in 0..1) {
                clip.y[t][KP.L_WRI + s] = 305 - 78 * cos(angle)
                clip.x[t][KP.L_WRI + s] = 300 + 78 * sin(angle)
            }
        }
        fun review(slug: String) = WorkoutAnalyzer.analyze(clip, 175.0, slug, analysisType = AnalysisTypes.REVIEW)
        val pull = review("lat-pulldown").reps.first().metrics
        val press = review("overhead-press").reps.first().metrics
        assertTrue(pull.getValue("lift_s") < pull.getValue("return_s"))
        assertEquals(pull.getValue("lift_s"), press.getValue("return_s"), 0.01)
        for (row in clip.conf) row.fill(0.35)
        val weak = review("push-up")
        assertEquals(3, weak.reps.size)
        assertTrue(weak.reps.all { it.trackingNote != null && it.metrics.isEmpty() })
        assertTrue(weak.observations.isEmpty())
    }

    private fun liveCount(tr: PoseTrack): Int {
        val tracker = LiveRepTracker()
        for (t in 0 until tr.size) {
            tracker.addFrame(PoseFrame(tr.x[t], tr.y[t], tr.conf[t], tr.valid[t]),
                (t * 1000 / fps).toLong(), 0L, 720, 960, Exercises.PRESETS.getValue("curl"), 175.0, null)
        }
        return tracker.liveRepCount
    }

    @Test fun exportPreservesRawTrackingAndIndependentCorrectionsWithoutFileIdentifiers() {
        val c = curls()
        val z = Array(c.size) { DoubleArray(17) { 0.125 } }
        val raw = PoseTrack(c.meta.copy(path = "content://private/example.mp4"), c.x, c.y, c.conf, c.valid,
            z, z, z, DoubleArray(c.size) { if (it == 50) -2.5 else Double.NaN })
        raw.valid[9] = false
        raw.x[9][KP.NOSE] = Double.NaN
        raw.x[100][KP.L_ELB] += 240.0
        val result = WorkoutAnalyzer.analyze(raw, 175.0, "curl", analysisType = AnalysisTypes.COUNT_REPS)
        val recording = PoseRecording(raw)
        val benchmark = BenchmarkMetrics("test", "CPU", c.size, 720, 960, 0, 0, 0, 0)
        fun export(actual: Int?): JSONObject {
            val labels = CoachingLabels("Dumbbell curl", "front", actual, "wrong_cue", "Rep 2 \"partial\"")
            val text = StringWriter().also {
                CoachingData.write(it, "test", recording, result, benchmark, "dumbbell-curl", labels)
            }.toString()
            assertTrue("private" !in text && "height_cm" !in text && "NaN" !in text)
            return JSONObject(text)
        }
        val file = export(0)
        assertEquals(CoachingData.SCHEMA, file.getString("schema"))
        val session = file.getJSONObject("session")
        assertEquals(0, session.getJSONObject("labels").getInt("actual_reps"))
        assertEquals("front", session.getJSONObject("labels").getString("view"))
        val engine = session.getJSONObject("engine")
        assertEquals(3, engine.getJSONObject("set").getInt("n_reps"))
        assertEquals(30, engine.getJSONArray("reps").getJSONObject(0).getInt("turn_frame"))
        assertEquals(0, engine.getJSONArray("reps").getJSONObject(0).getJSONObject("metrics").length())
        assertTrue(export(null).getJSONObject("session").getJSONObject("labels").isNull("actual_reps"))
        val frames = file.getJSONArray("frames")
        assertEquals(c.size, frames.length())
        assertTrue(!frames.getJSONObject(9).getBoolean("valid"))
        assertTrue(frames.getJSONObject(9).getJSONArray("x_px").isNull(KP.NOSE))
        assertEquals(-2.5, frames.getJSONObject(50).getDouble("back_outline_pct"), 0.0)
        assertEquals(0.125, frames.getJSONObject(50).getJSONArray("world_z_m").getDouble(0), 0.0)
        assertEquals(0.95, frames.getJSONObject(100).getJSONArray("confidence").getDouble(KP.L_ELB), 0.0)
        assertEquals(0.0, result.track.conf[100][KP.L_ELB], 0.0)
    }

    @Test fun exportUsesActualRelativeLiveTimeAndOmitsUnavailableWorldCoordinates() {
        val c = curls()
        val tracker = LiveRepTracker()
        for (t in 0 until c.size) tracker.addFrame(PoseFrame(c.x[t], c.y[t], c.conf[t], true),
            45000L + t * 33 + t % 2, 0, 720, 960, Exercises.PRESETS.getValue("curl"), 175.0, null)
        val out = tracker.finish(175.0, "curl", "test", "CPU", null, null)
        val writer = StringWriter()
        CoachingData.write(writer, "test", out.recording!!, out.result, out.benchmark, null,
            CoachingLabels("curl", "side", 3, "unrated", ""))
        val file = JSONObject(writer.toString())
        assertEquals("live", file.getJSONObject("session").getString("source"))
        val frames = file.getJSONArray("frames")
        assertEquals(0L, frames.getJSONObject(0).getLong("time_ms"))
        assertEquals(34L, frames.getJSONObject(1).getLong("time_ms"))
        assertTrue(!frames.getJSONObject(0).has("world_x_m"))
    }

    @Test
    fun invalidFramesWithStaleCoordinatesCannotConnectTwoHalfReps() {
        val clip = curls()
        for (t in 76..104) clip.valid[t] = false
        val result = WorkoutAnalyzer.analyze(clip, 175.0, "curl")
        assertEquals(listOf(30, 150), result.reps.map { it.rep.tMid })
        assertEquals(2, liveCount(clip))
        assertTrue(result.track.y[90][KP.L_WRI].isNaN())
    }

    @Test
    fun oneArmCurlUsesTheMovingWristEvenWhenBothLegsAreVisible() {
        val clip = curls()
        for (t in 0 until clip.size) {
            clip.x[t][KP.L_WRI] = clip.x[0][KP.L_WRI]
            clip.y[t][KP.L_WRI] = clip.y[0][KP.L_WRI]
        }
        val result = WorkoutAnalyzer.analyze(clip, 175.0, "curl")
        assertEquals("r", result.side)
        assertEquals(3, result.reps.size)
        assertEquals(3, liveCount(clip))
        assertEquals("curl", WorkoutAnalyzer.analyze(clip, 175.0, "auto").exercise)
    }

    @Test
    fun shortDropoutAwayFromTurnPreservesTheScore() {
        val clip = curls()
        for (t in 73..75) clip.valid[t] = false
        val result = WorkoutAnalyzer.analyze(clip, 175.0, "curl")
        assertEquals(3, result.reps.size)
        assertTrue(result.reps.all { it.score != null })
    }

    @Test
    fun highConfidenceSingleFrameGlitchesDoNotBecomeFormFaults() {
        val clip = curls()
        for (j in KP.L_ELB..KP.R_ELB) clip.x[100][j] += 240.0
        val result = WorkoutAnalyzer.analyze(clip, 175.0, "curl")
        assertEquals(3, result.reps.size)
        assertTrue(result.reps.all { it.items.first { row -> row.id == "elbow_pinned" }.passed == true })
        assertEquals(0.0, result.track.conf[100][KP.L_ELB], 0.0)
        assertEquals(0.95, clip.conf[100][KP.L_ELB], 0.0)
    }

    @Test
    fun croppedElbowsAtTheTurnOnlyInvalidateOneRep() {
        val clip = curls()
        // Still high confidence and below the interpolation limit.
        for (t in 84..96) {
            clip.x[t][KP.L_ELB] = -10.0
            clip.x[t][KP.R_ELB] = 730.0
        }
        for (scope in listOf(AnalysisTypes.FULL, AnalysisTypes.RANGE_TEMPO)) {
            val result = WorkoutAnalyzer.analyze(clip, 175.0, "curl", analysisType = scope)
            assertEquals(3, result.summary.nReps)
            val missed = result.reps[1]
            assertNull(missed.score)
            assertNull(missed.topFix)
            assertTrue(missed.metrics.isEmpty())
            assertTrue(missed.items.all { it.value == null && it.passed == null })
            assertTrue(result.reps[0].items.any { it.passed != null })
            assertTrue(result.reps[2].items.any { it.passed != null })
            if (scope == AnalysisTypes.FULL) {
                assertNotNull(result.summary.score)
                assertTrue(result.summary.worstRep != 2 && result.summary.bestRep != 2)
            } else assertNull(result.summary.score)
            val json = result.toJson().getJSONArray("reps").getJSONObject(1)
            assertTrue(json.getString("tracking_note").contains("elbow"))
            assertEquals(0, json.getJSONObject("metrics").length())
        }
    }

    @Test
    fun countOnlyAndUnmeasurableSetsNeverPraiseForm() {
        val clip = curls()
        val counted = WorkoutAnalyzer.analyze(clip, 175.0, "curl", analysisType = AnalysisTypes.COUNT_REPS)
        assertTrue(counted.verdictText(null).contains("without form checks"))
        assertNull(counted.summary.fixFirstRep)
        assertTrue(counted.reps.all { it.metrics.isEmpty() && it.topFix == null })
        for (t in 0 until clip.size) {
            clip.conf[t][KP.L_ELB] = 0.0
            clip.conf[t][KP.R_ELB] = 0.0
        }
        val result = WorkoutAnalyzer.analyze(clip, 175.0, "curl")
        assertEquals(3, result.reps.size)
        assertTrue(result.verdictText(null).contains("elbow"))
        assertNull(result.summary.score)
        assertNull(result.summary.fixFirst)
    }

    @Test
    fun templateDoesNotGivePerfectScoresForMissingAngles() {
        val template = TemplateExtractor.extract(curls(), "Curl", 175.0)
        val clip = curls()
        for (t in 0 until clip.size) {
            clip.conf[t][KP.L_ELB] = 0.0
            clip.conf[t][KP.R_ELB] = 0.0
        }
        val result = DtwAligner.analyzeAgainstTemplate(clip, template, 175.0)
        assertNull(result.setScore)
        assertNull(result.topRepeatedFix)
        assertTrue(result.notMeasured.any { it.id == "elbow_deg" })
    }

    @Test
    fun setCueUsesWeightedLossAndIdentifiesTheMeasuredExample() {
        val clip = curls()
        // Elbow drift in the last two reps, with the largest on rep three.
        for (t in 60 until clip.size) {
            val drift = (if (t < 120) 32 else 54) * (1 - cos(PI * t / 30)) / 2
            for (j in KP.L_ELB..KP.R_WRI) clip.x[t][j] += drift
        }
        val result = WorkoutAnalyzer.analyze(clip, 175.0, "curl")
        assertEquals("elbow_pinned", result.summary.repeated?.id)
        assertEquals(2, result.summary.repeated?.count)
        assertEquals(3, result.summary.fixFirstRep)
        assertEquals(result.reps[2].topFix, result.summary.fixFirst)
        assertEquals(3, result.toJson().getJSONObject("set").getInt("fix_first_rep"))
        val range = WorkoutAnalyzer.analyze(clip, 175.0, "curl", analysisType = AnalysisTypes.RANGE_TEMPO)
        assertNull(range.summary.score)
        assertTrue(range.reps.none { "elbow_travel_cm" in it.metrics })
        assertTrue(range.summary.fixFirst?.contains("drifted") != true)
    }

    @Test
    fun opposingTempoErrorsDoNotBecomeOneRepeatedMistake() {
        val lift = Exercises.CURL.single { it.id == "lift_time" }
        val rep = Rep(0, 30, 60, "bottom", 28, 32, 0, 60)
        val scored = listOf(0.4, 4.2).map {
            WorkoutAnalyzer.scoreRep(rep, mapOf("lift_s" to it), listOf(lift))
        }
        val summary = WorkoutAnalyzer.summarizeSet(scored)
        assertNull(summary.repeated)
        assertEquals(2, summary.fixFirstRep)
        assertEquals(scored.last().topFix, summary.fixFirst)
    }

    @Test
    fun squatDepthFeedbackReportsDistanceToTheSelectedViewsTarget() {
        val rep = Rep(0, 30, 60, "top", 28, 32, 0, 60)
        val metrics = mapOf("hip_below_knee_cm" to -10.0)
        for ((checks, shortfall) in listOf(Exercises.SQUAT to 10, Exercises.SQUAT_FRONT to 7)) {
            val depth = checks.single { it.id == "depth" }
            val result = WorkoutAnalyzer.scoreRep(rep, metrics, listOf(depth))
            assertTrue(result.topFix!!.contains(" $shortfall cm short"))
        }
    }
}
