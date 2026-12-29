package com.evertrail.gymcoach.capture

import com.evertrail.gymcoach.pose.PoseFrame
import com.evertrail.gymcoach.profile.BodyProfile
import com.evertrail.gymcoach.profile.BodySegment
import com.evertrail.gymcoach.trainer.CleaningAndAngles
import com.evertrail.gymcoach.trainer.ExercisePreset
import com.evertrail.gymcoach.trainer.KP
import com.evertrail.gymcoach.trainer.Motion
import com.evertrail.gymcoach.trainer.PoseTrack
import com.evertrail.gymcoach.trainer.TrainingStyle
import com.evertrail.gymcoach.trainer.VideoMeta
import com.evertrail.gymcoach.trainer.WorkoutAnalyzer
import com.evertrail.gymcoach.video.BenchmarkMetrics
import com.evertrail.gymcoach.video.PoseRecording
import com.evertrail.gymcoach.video.WorkoutRunOutput
import kotlin.math.hypot

/**
 * Accumulates live pose frames and estimates reps on the fly.
 *
 * Threading: addFrame runs on the camera analyzer thread while
 * reset/finish/liveRepCount are called from the main thread, so every
 * public entry point is serialized on [lock]. finish() snapshots the
 * track under the lock and runs the (slow) analysis outside it, so a
 * concurrent reset can neither corrupt the snapshot nor block on scoring.
 *
 * Bounds: at most [MAX_FRAMES] frames are retained (further frames are
 * dropped, keeping the start of the set) so a forgotten recording cannot
 * grow memory without limit; live estimation downsamples long tracks to
 * at most [MAX_ESTIMATE_POINTS] height samples so its cost stays flat
 * instead of growing quadratically with set length.
 */
class LiveRepTracker {
    private val lock = Any()
    private val xs = ArrayList<DoubleArray>()
    private val ys = ArrayList<DoubleArray>()
    private val cs = ArrayList<DoubleArray>()
    private val valids = ArrayList<Boolean>()
    private val wxs = ArrayList<DoubleArray>()
    private val wys = ArrayList<DoubleArray>()
    private val wzs = ArrayList<DoubleArray>()
    private val outlines = ArrayList<Double>()
    private val timestampsMs = ArrayList<Long>()
    private var any3d = false
    private var imgW = 0
    private var imgH = 0
    private var poseNsTotal = 0L

    @Volatile
    var liveRepCount: Int = 0
        private set

    val frameCount: Int get() = synchronized(lock) { xs.size }

    fun reset() = synchronized(lock) {
        xs.clear(); ys.clear(); cs.clear(); valids.clear()
        wxs.clear(); wys.clear(); wzs.clear()
        outlines.clear()
        timestampsMs.clear()
        any3d = false
        imgW = 0; imgH = 0
        poseNsTotal = 0L
        liveRepCount = 0
    }

    companion object {
        /** ~6 min at 30 fps / ~3 min at 60 fps of retained frames. */
        const val MAX_FRAMES = 10_800
        const val MAX_ESTIMATE_POINTS = 1_800
    }

    fun addFrame(
        frame: PoseFrame,
        timestampMs: Long,
        poseNs: Long,
        imgW: Int,
        imgH: Int,
        preset: ExercisePreset,
        heightCm: Double,
        profile: BodyProfile?
    ): Int = synchronized(lock) {
        if (xs.size >= MAX_FRAMES) return liveRepCount
        this.imgW = imgW
        this.imgH = imgH
        poseNsTotal += poseNs
        xs.add(frame.x)
        ys.add(frame.y)
        cs.add(frame.conf)
        valids.add(frame.valid)
        timestampsMs.add(timestampMs)
        outlines.add(frame.backOutlinePct)
        if (frame.wx != null && frame.wy != null && frame.wz != null) {
            any3d = true
            wxs.add(frame.wx); wys.add(frame.wy); wzs.add(frame.wz)
        } else {
            wxs.add(DoubleArray(17) { Double.NaN })
            wys.add(DoubleArray(17) { Double.NaN })
            wzs.add(DoubleArray(17) { Double.NaN })
        }

        val n = xs.size
        if (n >= 20 && n % 8 == 0) {
            liveRepCount = estimateLiveReps(preset, heightCm, profile)
        }
        return liveRepCount
    }

    private fun estimateLiveReps(preset: ExercisePreset, heightCm: Double, profile: BodyProfile?): Int {
        val n = xs.size
        if (n < 15) return 0
        val elapsedMs = timestampsMs.last() - timestampsMs.first()
        val approxFps = if (elapsedMs > 100L) ((n - 1) * 1000.0 / elapsedMs).coerceIn(10.0, 60.0) else 30.0

        val stride = maxOf(1, (n + MAX_ESTIMATE_POINTS - 1) / MAX_ESTIMATE_POINTS)
        val m = (n + stride - 1) / stride
        val fpsSampled = approxFps / stride
        val sample = PoseTrack(
            VideoMeta("live_camera", fpsSampled, imgW, imgH, m),
            Array(m) { xs[it * stride] }, Array(m) { ys[it * stride] },
            Array(m) { cs[it * stride] }, BooleanArray(m) { valids[it * stride] }
        )
        val side = CleaningAndAngles.pickSide(sample, preset.joint, preset.requiredJoints)
        val jIdx = KP.sideJoint(side, preset.joint)
        val sho = KP.sideJoint(side, "sho")
        val hip = KP.sideJoint(side, "hip")
        val torsoLens = DoubleArray(m) { t ->
            if (sample.observed(t, sho, 0.3) && sample.observed(t, hip, 0.3)) {
                hypot(sample.x[t][sho] - sample.x[t][hip], sample.y[t][sho] - sample.y[t][hip])
            } else Double.NaN
        }
        val medTorsoPx = CleaningAndAngles.nanMedian(torsoLens)
        // Measured torso only; an assumed torso is just the population value.
        val torsoCm = profile?.takeIf { it.isMeasured(BodySegment.TORSO) }?.torsoCm ?: (0.288 * heightCm)
        val cmPerPx = if (medTorsoPx.isFinite() && medTorsoPx > 5.0) torsoCm / medTorsoPx else heightCm / imgH.coerceAtLeast(1)

        val hCm = DoubleArray(m) { t ->
            if (sample.observed(t, jIdx, 0.3) && !CleaningAndAngles.isolatedJump(sample, t, jIdx, 0.3)) {
                (imgH - sample.y[t][jIdx]) * cmPerPx
            } else Double.NaN
        }
        val smoothed = CleaningAndAngles.cleanSignal(hCm, fpsSampled)
        return Motion.findReps(smoothed, fpsSampled, preset.start, preset.minRangeCm, preset.minGapS)
            .count { rep -> Motion.hasCoverage(rep, fpsSampled) { hCm[it].isFinite() } }
    }

    fun finish(
        heightCm: Double,
        exerciseKey: String,
        backendLabel: String,
        activeAccel: String,
        profile: BodyProfile?,
        overridesJson: String?,
        trainingStyle: TrainingStyle = TrainingStyle.BALANCED
    ): WorkoutRunOutput {
        val t0 = System.nanoTime()
        // Snapshot under lock; analysis below runs unlocked on the copy.
        val snap = synchronized(lock) {
            Snapshot(
                xs.toTypedArray(), ys.toTypedArray(), cs.toTypedArray(),
                valids.toBooleanArray(),
                if (any3d) wxs.toTypedArray() else null,
                if (any3d) wys.toTypedArray() else null,
                if (any3d) wzs.toTypedArray() else null,
                outlines.toDoubleArray(),
                LongArray(timestampsMs.size) { timestampsMs[it] - timestampsMs.first() },
                imgW, imgH, poseNsTotal
            )
        }
        val n = snap.x.size
        val elapsedMs = if (n >= 2) snap.times.last().coerceAtLeast(1L) else 1000L
        val fps = if (n >= 2) ((n - 1) * 1000.0 / elapsedMs).coerceIn(10.0, 60.0) else 30.0

        val meta = VideoMeta("live_camera", fps, snap.imgW.coerceAtLeast(16), snap.imgH.coerceAtLeast(16), n)
        val track = PoseTrack(
            meta = meta,
            x = snap.x, y = snap.y, conf = snap.conf, valid = snap.valid,
            wx = snap.wx, wy = snap.wy, wz = snap.wz, backOutlinePct = snap.outlines
        )
        val result = WorkoutAnalyzer.analyze(
            raw = track,
            heightCm = heightCm,
            exerciseOverride = exerciseKey,
            overridesJson = overridesJson,
            profile = profile,
            trainingStyle = trainingStyle
        )
        val jsonStr = result.toJson().toString(2)
        val mathMs = (System.nanoTime() - t0) / 1_000_000
        val poseMs = snap.poseNsTotal / 1_000_000
        val bench = BenchmarkMetrics(
            backendLabel = backendLabel,
            activeAccel = activeAccel,
            framesProcessed = n,
            videoWidth = meta.width,
            videoHeight = meta.height,
            decodeMs = 0L,
            poseMs = poseMs,
            mathMs = mathMs,
            totalMs = poseMs + mathMs
        )
        return WorkoutRunOutput(bench, result, jsonStr, snapshots = emptyList(),
            recording = PoseRecording(track, snap.times, trainingStyle, !overridesJson.isNullOrBlank()))
    }

    private class Snapshot(
        val x: Array<DoubleArray>, val y: Array<DoubleArray>, val conf: Array<DoubleArray>,
        val valid: BooleanArray,
        val wx: Array<DoubleArray>?, val wy: Array<DoubleArray>?, val wz: Array<DoubleArray>?,
        val outlines: DoubleArray,
        val times: LongArray,
        val imgW: Int, val imgH: Int, val poseNsTotal: Long
    )
}
