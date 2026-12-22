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

        var lSum = 0.0; var rSum = 0.0
        for (t in 0 until n) {
            lSum += cs[t][KP.L_SHO] + cs[t][KP.L_HIP]
            rSum += cs[t][KP.R_SHO] + cs[t][KP.R_HIP]
        }
        val side = if (lSum >= rSum) "l" else "r"
        val jIdx = if (preset.joint == "nose") KP.NOSE else KP.sideJoint(side, preset.joint)

        val torsoLens = DoubleArray(n) { t ->
            val shoOk = cs[t][KP.L_SHO] >= 0.3 || cs[t][KP.R_SHO] >= 0.3
            val hipOk = cs[t][KP.L_HIP] >= 0.3 || cs[t][KP.R_HIP] >= 0.3
            if (!shoOk || !hipOk) {
                Double.NaN
            } else {
                val sx = 0.5 * (xs[t][KP.L_SHO] + xs[t][KP.R_SHO])
                val sy = 0.5 * (ys[t][KP.L_SHO] + ys[t][KP.R_SHO])
                val hx = 0.5 * (xs[t][KP.L_HIP] + xs[t][KP.R_HIP])
                val hy = 0.5 * (ys[t][KP.L_HIP] + ys[t][KP.R_HIP])
                hypot(sx - hx, sy - hy)
            }
        }
        val medTorsoPx = CleaningAndAngles.nanMedian(torsoLens)
        // Measured torso only; an assumed torso is just the population value.
        val torsoCm = profile?.takeIf { it.isMeasured(BodySegment.TORSO) }?.torsoCm ?: (0.288 * heightCm)
        val cmPerPx = if (medTorsoPx.isFinite() && medTorsoPx > 5.0) torsoCm / medTorsoPx else heightCm / imgH.coerceAtLeast(1)

        val hCm = DoubleArray(n) { t ->
            if (cs[t][jIdx] < 0.3 || !ys[t][jIdx].isFinite()) Double.NaN
            else (imgH - ys[t][jIdx]) * cmPerPx
        }
        // Bound estimation cost on long sets: stride-sample the height
        // series to at most MAX_ESTIMATE_POINTS and scale fps to match.
        val stride = maxOf(1, (n + MAX_ESTIMATE_POINTS - 1) / MAX_ESTIMATE_POINTS)
        val hSampled = if (stride == 1) hCm else DoubleArray((n + stride - 1) / stride) { hCm[it * stride] }
        val fpsSampled = approxFps / stride
        val m = hSampled.size
        val okIdx = ArrayList<Int>()
        for (i in 0 until m) if (hSampled[i].isFinite()) okIdx.add(i)
        if (okIdx.size < 5) return liveRepCount

        val filled = DoubleArray(m)
        var ptr = 0
        for (i in 0 until m) {
            if (i <= okIdx.first()) {
                filled[i] = hSampled[okIdx.first()]
            } else if (i >= okIdx.last()) {
                filled[i] = hSampled[okIdx.last()]
            } else {
                while (ptr + 1 < okIdx.size && okIdx[ptr + 1] < i) ptr++
                val i0 = okIdx[ptr]
                val i1 = okIdx[ptr + 1]
                val frac = (i - i0).toDouble() / (i1 - i0).toDouble()
                filled[i] = hSampled[i0] + frac * (hSampled[i1] - hSampled[i0])
            }
        }
        val smoothed = CleaningAndAngles.savgolSmooth(
            filled,
            window = CleaningAndAngles.adaptiveSmoothWindow(fpsSampled)
        )
        return Motion.findReps(smoothed, fpsSampled, preset.start, preset.minRangeCm, preset.minGapS).size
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
                timestampsMs.firstOrNull(), timestampsMs.lastOrNull(),
                imgW, imgH, poseNsTotal
            )
        }
        val n = snap.x.size
        val elapsedMs = if (n >= 2) ((snap.lastMs ?: 0L) - (snap.firstMs ?: 0L)).coerceAtLeast(1L) else 1000L
        val fps = if (n >= 2) ((n - 1) * 1000.0 / elapsedMs).coerceIn(10.0, 60.0) else 30.0

        val meta = VideoMeta("live_camera", fps, snap.imgW.coerceAtLeast(16), snap.imgH.coerceAtLeast(16), n)
        val track = PoseTrack(
            meta = meta,
            x = snap.x, y = snap.y, conf = snap.conf, valid = snap.valid,
            wx = snap.wx, wy = snap.wy, wz = snap.wz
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
        return WorkoutRunOutput(bench, result, jsonStr, snapshots = emptyList())
    }

    private class Snapshot(
        val x: Array<DoubleArray>, val y: Array<DoubleArray>, val conf: Array<DoubleArray>,
        val valid: BooleanArray,
        val wx: Array<DoubleArray>?, val wy: Array<DoubleArray>?, val wz: Array<DoubleArray>?,
        val firstMs: Long?, val lastMs: Long?,
        val imgW: Int, val imgH: Int, val poseNsTotal: Long
    )
}
