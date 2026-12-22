package com.evertrail.gymcoach.trainer

import com.evertrail.gymcoach.capture.LiveRepTracker
import com.evertrail.gymcoach.pose.BackendKind
import com.evertrail.gymcoach.pose.ModelDownloader
import com.evertrail.gymcoach.pose.PoseFrame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.PI
import kotlin.math.cos

/**
 * Regression tests for the V1 Phase 2 pipeline accuracy fixes:
 * required-joint gating, occlusion gap cap, best/worst rep indices,
 * LiveRepTracker thread-safety/bounds, model download validation.
 */
class AccuracyFixesTest {

    // ---- 2. Occlusion gap cap in clean() ----

    @Test
    fun cleanBridgesShortGapsButNotLongOcclusionsOrEdges() {
        val fps = 30.0
        val n = 180
        val x = Array(n) { DoubleArray(17) { 300.0 } }
        val y = Array(n) { DoubleArray(17) { 400.0 } }
        val conf = Array(n) { DoubleArray(17) { 0.95 } }
        // Joint 0 moves linearly; occlude it in three places.
        for (t in 0 until n) x[t][0] = 100.0 + t
        fun occlude(joint: Int, range: IntRange) {
            for (t in range) {
                conf[t][joint] = 0.0
                x[t][joint] = Double.NaN
                y[t][joint] = Double.NaN
            }
        }
        occlude(0, 20..29)    // 10 frames = 0.33s: short, bridge it
        occlude(0, 60..119)   // 60 frames = 2s: long occlusion, stay NaN
        occlude(1, 0..29)     // edge gap before first sighting: no hold
        occlude(2, 150..179)  // edge gap after last sighting: no hold

        val track = PoseTrack(VideoMeta("synth_gap", fps, 720, 1280, n), x, y, conf, BooleanArray(n) { true })
        val cleaned = CleaningAndAngles.clean(track)

        assertTrue("short gap should be interpolated", cleaned.x[25][0].isFinite())
        assertTrue("long occlusion must stay NaN", cleaned.x[90][0].isNaN())
        assertTrue("long occlusion must stay NaN (y)", cleaned.y[90][0].isNaN())
        assertTrue("leading edge must not be held", cleaned.x[10][1].isNaN())
        assertTrue("trailing edge must not be held", cleaned.x[170][2].isNaN())
        assertTrue("visible frames stay finite", cleaned.x[40][0].isFinite())
    }

    // ---- 1. Required-joint gating ----

    @Test
    fun squatWithHiddenAnklesCountsRepsButProducesNoScore() {
        // Side-view squat: shoulders/hips/knees visible and moving,
        // ankles (required for squat) completely hidden. Previously this
        // renormalized over visible checks and emitted a confident score.
        val fps = 30.0
        val n = 270 // 9s, 3 reps
        val x = Array(n) { DoubleArray(17) { 300.0 } }
        val y = Array(n) { DoubleArray(17) { 400.0 } }
        val conf = Array(n) { DoubleArray(17) { 0.95 } }
        for (t in 0 until n) {
            val depth = 0.5 - 0.5 * cos(2.0 * PI * (t / fps) / 3.0) // 0 top, 1 bottom
            x[t][KP.NOSE] = 300.0; y[t][KP.NOSE] = 180.0 + 120.0 * depth
            x[t][KP.L_SHO] = 300.0; y[t][KP.L_SHO] = 260.0 + 140.0 * depth
            x[t][KP.R_SHO] = 305.0; y[t][KP.R_SHO] = y[t][KP.L_SHO]
            x[t][KP.L_ELB] = 290.0; y[t][KP.L_ELB] = 360.0 + 140.0 * depth
            x[t][KP.R_ELB] = 295.0; y[t][KP.R_ELB] = y[t][KP.L_ELB]
            x[t][KP.L_WRI] = 290.0; y[t][KP.L_WRI] = 460.0 + 140.0 * depth
            x[t][KP.R_WRI] = 295.0; y[t][KP.R_WRI] = y[t][KP.L_WRI]
            x[t][KP.L_HIP] = 300.0; y[t][KP.L_HIP] = 480.0 + 110.0 * depth
            x[t][KP.R_HIP] = 305.0; y[t][KP.R_HIP] = y[t][KP.L_HIP]
            x[t][KP.L_KNEE] = 340.0; y[t][KP.L_KNEE] = 680.0 - 20.0 * depth
            x[t][KP.R_KNEE] = 345.0; y[t][KP.R_KNEE] = y[t][KP.L_KNEE]
            for (j in intArrayOf(KP.L_ANK, KP.R_ANK)) {
                conf[t][j] = 0.0
                x[t][j] = Double.NaN
                y[t][j] = Double.NaN
            }
        }
        val track = PoseTrack(VideoMeta("synth_squat_no_ank", fps, 720, 1280, n), x, y, conf, BooleanArray(n) { true })
        val res = WorkoutAnalyzer.analyze(track, heightCm = 175.0, exerciseOverride = "squat")

        assertTrue("reps still counted, got ${res.reps.size}", res.reps.size >= 2)
        assertNull("no confident set score without required joints", res.summary.score)
        assertTrue(res.reps.all { it.score == null && it.topFix == null })
        assertNull(res.summary.bestRep)
        assertNull(res.summary.worstRep)
        assertNull(res.summary.fixFirst)
        assertTrue(
            "every check reported not-measured",
            res.notMeasured.map { it.id }.containsAll(Exercises.PRESETS["squat"]!!.items.map { it.id })
        )
        assertTrue(res.warnings.any { it.contains("Required joint") })
    }

    @Test
    fun scoreRepRefusesRenormalizedScoreOnLowCoverage() {
        val dummyRep = Rep(0, 30, 60, "bottom", 28, 32, 0, 60)
        // Only tempo measured: a minority of curl check weight.
        val scored = WorkoutAnalyzer.scoreRep(
            dummyRep,
            mapOf("lift_s" to 1.5, "lower_s" to 2.5),
            Exercises.CURL
        )
        assertNull(scored.score)
    }

    // ---- 3. Best/worst rep indices ----

    @Test
    fun bestWorstRepIndicesSkipNullScoreReps() {
        fun rep(score: Int?) = ScoredRep(
            Rep(0, 30, 60, "bottom", 28, 32, 0, 60),
            emptyMap(), emptyList(), score, null, null
        )
        val summary = WorkoutAnalyzer.summarizeSet(listOf(rep(null), rep(50), rep(null), rep(90)))
        assertEquals(4, summary.bestRep)
        assertEquals(2, summary.worstRep)
        assertEquals(70, summary.score)
    }

    // ---- 4. LiveRepTracker thread-safety + bounds ----

    private fun stillFrame(): PoseFrame {
        val x = DoubleArray(17) { 300.0 }
        val y = DoubleArray(17) { 400.0 }
        y[KP.L_SHO] = 260.0; y[KP.R_SHO] = 260.0
        y[KP.L_HIP] = 480.0; y[KP.R_HIP] = 480.0
        return PoseFrame(x, y, DoubleArray(17) { 0.95 }, true)
    }

    @Test
    fun liveRepTrackerConcurrentAddResetFinishDoesNotCorrupt() {
        val tracker = LiveRepTracker()
        val preset = Exercises.PRESETS["curl"]!!
        val errors = ConcurrentLinkedQueue<Throwable>()
        val start = CountDownLatch(1)
        val threads = ArrayList<Thread>()
        repeat(4) { w ->
            threads += Thread {
                try {
                    start.await()
                    for (i in 0 until 300) {
                        tracker.addFrame(stillFrame(), (w * 300 + i) * 33L, 1_000_000L, 720, 1280, preset, 175.0, null)
                        tracker.liveRepCount
                        tracker.frameCount
                    }
                } catch (t: Throwable) { errors.add(t) }
            }
        }
        threads += Thread {
            try {
                start.await()
                repeat(20) {
                    tracker.reset()
                    Thread.sleep(1)
                }
            } catch (t: Throwable) { errors.add(t) }
        }
        threads.forEach { it.start() }
        start.countDown()
        threads.forEach { it.join(30_000) }
        assertTrue("concurrent use raised: $errors", errors.isEmpty())
        assertTrue(tracker.frameCount <= LiveRepTracker.MAX_FRAMES)

        // After a reset the tracker is deterministic again.
        tracker.reset()
        repeat(10) { i ->
            tracker.addFrame(stillFrame(), i * 33L, 1_000_000L, 720, 1280, preset, 175.0, null)
        }
        assertEquals(10, tracker.frameCount)
    }

    @Test
    fun liveRepTrackerCapsRetainedFrames() {
        val tracker = LiveRepTracker()
        val preset = Exercises.PRESETS["curl"]!!
        val frame = stillFrame()
        repeat(LiveRepTracker.MAX_FRAMES + 500) { i ->
            tracker.addFrame(frame, i * 33L, 1_000_000L, 720, 1280, preset, 175.0, null)
        }
        assertEquals(LiveRepTracker.MAX_FRAMES, tracker.frameCount)
    }

    // ---- 5. Model download validation ----

    private fun tempFile(bytes: ByteArray): File {
        val f = File.createTempFile("model_test", ".bin")
        f.deleteOnExit()
        f.writeBytes(bytes)
        return f
    }

    @Test
    fun modelValidationRejectsTruncatedAndWrongFormatFiles() {
        // HTML error page / truncated junk, even if >100 KB.
        val junk = tempFile(ByteArray(200_000) { '<'.code.toByte() })
        assertFalse(ModelDownloader.isValidModelFile(junk, BackendKind.MEDIAPIPE_FULL))
        assertFalse(ModelDownloader.isValidModelFile(junk, BackendKind.RTMPOSE_S))

        // Zip without a .tflite inside is not a MediaPipe task bundle.
        val noTflite = File.createTempFile("model_test", ".task").apply { deleteOnExit() }
        ZipOutputStream(noTflite.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("readme.txt"))
            zip.write(ByteArray(1_100_000))
            zip.closeEntry()
        }
        assertFalse(ModelDownloader.isValidModelFile(noTflite, BackendKind.MEDIAPIPE_FULL))

        // Valid task bundle shape: zip containing a .tflite, plausible size.
        val task = File.createTempFile("model_test", ".task").apply { deleteOnExit() }
        ZipOutputStream(task.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("pose_landmarker.tflite"))
            // Incompressible payload so the bundle file itself clears the
            // minimum-size gate (zeros would zip down to a few KB).
            zip.write(java.util.Random(42).let { r -> ByteArray(1_100_000).also { r.nextBytes(it) } })
            zip.closeEntry()
        }
        assertTrue(ModelDownloader.isValidModelFile(task, BackendKind.MEDIAPIPE_FULL))

        // Real MediaPipe .task bundles carry a 2-byte prefix before the
        // first PK signature; Android ZipFile rejects those, the
        // signature-scan validation must accept them.
        val prefixed = File.createTempFile("model_test", ".task").apply { deleteOnExit() }
        prefixed.outputStream().use { out ->
            out.write(byteArrayOf(0, 0))
            task.inputStream().use { it.copyTo(out) }
        }
        assertTrue(ModelDownloader.isValidModelFile(prefixed, BackendKind.MEDIAPIPE_FULL))
        // Same file is too small to be the Heavy model.
        assertFalse(ModelDownloader.isValidModelFile(task, BackendKind.MEDIAPIPE_HEAVY))

        // ONNX protobuf starts with ir_version tag 0x08.
        val onnx = tempFile(ByteArray(1_100_000) { 1 }.also { it[0] = 0x08 })
        assertTrue(ModelDownloader.isValidModelFile(onnx, BackendKind.RTMPOSE_S))
        val notOnnx = tempFile(ByteArray(1_100_000) { 1 })
        assertFalse(ModelDownloader.isValidModelFile(notOnnx, BackendKind.RTMPOSE_S))

        // Missing file is invalid (triggers download path).
        assertFalse(ModelDownloader.isValidModelFile(File("/nonexistent/model.task"), BackendKind.MEDIAPIPE_FULL))
    }
}
