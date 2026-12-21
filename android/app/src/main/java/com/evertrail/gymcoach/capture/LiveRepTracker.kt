package com.evertrail.gymcoach.capture

import com.evertrail.gymcoach.pose.PoseFrame
import com.evertrail.gymcoach.profile.BodyProfile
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

class LiveRepTracker {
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

    var liveRepCount: Int = 0
        private set

    val frameCount: Int get() = xs.size

    fun reset() {
        xs.clear(); ys.clear(); cs.clear(); valids.clear()
        wxs.clear(); wys.clear(); wzs.clear()
        timestampsMs.clear()
        any3d = false
        imgW = 0; imgH = 0
        poseNsTotal = 0L
        liveRepCount = 0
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
    ): Int {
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
        val torsoCm = profile?.torsoCm ?: (0.288 * heightCm)
        val cmPerPx = if (medTorsoPx.isFinite() && medTorsoPx > 5.0) torsoCm / medTorsoPx else heightCm / imgH.coerceAtLeast(1)

        val hCm = DoubleArray(n) { t ->
            if (cs[t][jIdx] < 0.3 || !ys[t][jIdx].isFinite()) Double.NaN
            else (imgH - ys[t][jIdx]) * cmPerPx
        }
        val okIdx = ArrayList<Int>()
        for (i in 0 until n) if (hCm[i].isFinite()) okIdx.add(i)
        if (okIdx.size < 5) return liveRepCount

        val filled = DoubleArray(n)
        var ptr = 0
        for (i in 0 until n) {
            if (i <= okIdx.first()) {
                filled[i] = hCm[okIdx.first()]
            } else if (i >= okIdx.last()) {
                filled[i] = hCm[okIdx.last()]
            } else {
                while (ptr + 1 < okIdx.size && okIdx[ptr + 1] < i) ptr++
                val i0 = okIdx[ptr]
                val i1 = okIdx[ptr + 1]
                val frac = (i - i0).toDouble() / (i1 - i0).toDouble()
                filled[i] = hCm[i0] + frac * (hCm[i1] - hCm[i0])
            }
        }
        val smoothed = CleaningAndAngles.savgolSmooth(
            filled,
            window = CleaningAndAngles.adaptiveSmoothWindow(approxFps)
        )
        return Motion.findReps(smoothed, approxFps, preset.start, preset.minRangeCm, preset.minGapS).size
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
        val n = xs.size
        val elapsedMs = if (n >= 2) (timestampsMs.last() - timestampsMs.first()).coerceAtLeast(1L) else 1000L
        val fps = if (n >= 2) ((n - 1) * 1000.0 / elapsedMs).coerceIn(10.0, 60.0) else 30.0

        val meta = VideoMeta("live_camera", fps, imgW.coerceAtLeast(16), imgH.coerceAtLeast(16), n)
        val track = PoseTrack(
            meta = meta,
            x = xs.toTypedArray(),
            y = ys.toTypedArray(),
            conf = cs.toTypedArray(),
            valid = valids.toBooleanArray(),
            wx = if (any3d) wxs.toTypedArray() else null,
            wy = if (any3d) wys.toTypedArray() else null,
            wz = if (any3d) wzs.toTypedArray() else null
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
        val poseMs = poseNsTotal / 1_000_000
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
}
