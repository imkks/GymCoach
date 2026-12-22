package com.evertrail.gymcoach.reference

import com.evertrail.gymcoach.profile.BodyProfile
import com.evertrail.gymcoach.trainer.CalibrateAndIdentify
import com.evertrail.gymcoach.trainer.CleaningAndAngles
import com.evertrail.gymcoach.trainer.KP
import com.evertrail.gymcoach.trainer.Motion
import com.evertrail.gymcoach.trainer.PoseTrack
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.sqrt

object TemplateExtractor {
    const val CURVE_LEN = 50
    val FEATURE_NAMES = listOf("elbow_deg", "shoulder_deg", "hip_deg", "knee_deg", "trunk_lean_deg")
    private val CANDIDATE_PRIMARY_JOINTS = listOf("wri", "sho", "hip", "knee")
    private val ALL_CHECK_JOINTS = listOf("sho", "elb", "wri", "hip", "knee", "ank")

    /** Extract 5 body-invariant angle trajectories per frame [T][5], using 3D only when requested. */
    fun extractFeatures(tr: PoseTrack, side: String, use3d: Boolean = false): Array<DoubleArray> {
        val elbow = CleaningAndAngles.jointAngle(tr, side, "sho", "elb", "wri", use3d)
        val shoulder = CleaningAndAngles.jointAngle(tr, side, "hip", "sho", "elb", use3d)
        val hip = CleaningAndAngles.jointAngle(tr, side, "sho", "hip", "knee", use3d)
        val knee = CleaningAndAngles.jointAngle(tr, side, "hip", "knee", "ank", use3d)
        val lean = CleaningAndAngles.trunkLean(tr)
        return Array(tr.size) { t ->
            doubleArrayOf(elbow[t], shoulder[t], hip[t], knee[t], lean[t])
        }
    }

    /** Linearly resample features from t0 to t1 onto m evenly spaced phase points (0..100%). */
    fun resampleCurve(features: Array<DoubleArray>, t0: Int, t1: Int, m: Int = CURVE_LEN): Array<DoubleArray> {
        val lo = t0.coerceIn(0, features.lastIndex)
        val hi = t1.coerceIn(lo, features.lastIndex)
        val nFeat = features[0].size
        val span = (hi - lo).toDouble()
        return Array(m) { k ->
            val pos = if (m > 1) lo + span * (k.toDouble() / (m - 1)) else lo.toDouble()
            val i0 = pos.toInt().coerceIn(lo, hi)
            val i1 = (i0 + 1).coerceIn(lo, hi)
            val frac = pos - i0
            DoubleArray(nFeat) { f ->
                val a = features[i0][f]
                val b = features[i1][f]
                when {
                    a.isFinite() && b.isFinite() -> a + frac * (b - a)
                    a.isFinite() -> a
                    b.isFinite() -> b
                    else -> Double.NaN
                }
            }
        }
    }

    private fun slugify(name: String): String {
        val slug = name.trim().lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
        return slug.ifBlank { "custom_exercise" }
    }

    fun extract(
        raw: PoseTrack,
        name: String,
        heightCm: Double,
        profile: BodyProfile? = null,
        cameraViewOverride: String? = null,
        toleranceDeg: Double = 14.0,
        minConf: Double = 0.3
    ): ReferenceTemplate {
        require(name.isNotBlank()) { "Enter an exercise name first." }
        var tr = CleaningAndAngles.clean(raw, minConf = minConf)
        val side = CleaningAndAngles.pickSide(tr)
        val calib = CalibrateAndIdentify.calibrate(tr, heightCm, minConf, profile)
        if (profile != null) {
            tr = CleaningAndAngles.sanitizeWithProfile(tr, profile, calib.cmPerPx, minConf = minConf).first
        }
        val fps = tr.meta.fps
        val view = when (cameraViewOverride) {
            "side", "front" -> cameraViewOverride
            else -> {
                val detected = CleaningAndAngles.viewCheck(tr).first
                if (detected == "front") "front" else "side"
            }
        }

        // Auto-pick the joint with the largest clean vertical range of motion
        var bestJoint = ""
        var bestRom = -1.0
        var bestH = DoubleArray(0)
        for (jName in CANDIDATE_PRIMARY_JOINTS) {
            val jIdx = KP.sideJoint(side, jName)
            var vis = 0
            for (t in 0 until tr.size) {
                if (tr.conf[t][jIdx] >= minConf && tr.y[t][jIdx].isFinite()) vis++
            }
            if (tr.size == 0 || vis.toDouble() / tr.size < 0.6) continue
            val hCm = Motion.pointHeightCm(tr, calib, jName, side)
            val p95 = CleaningAndAngles.nanPercentile(hCm, 95.0)
            val p5 = CleaningAndAngles.nanPercentile(hCm, 5.0)
            val rom = if (p95.isFinite() && p5.isFinite()) p95 - p5 else 0.0
            if (rom > bestRom) {
                bestRom = rom
                bestJoint = jName
                bestH = hCm
            }
        }
        if (bestJoint.isEmpty() || bestRom < 8.0) {
            throw IllegalArgumentException(
                "Not enough clear motion detected in reference video (max ROM ${String.format(Locale.US, "%.1f", maxOf(0.0, bestRom))} cm)."
            )
        }

        val minRange = (0.45 * bestRom).coerceIn(8.0, 35.0)
        val reps = Motion.findReps(bestH, fps, "auto", minRange, minGapS = 0.8)
        if (reps.isEmpty()) {
            throw IllegalArgumentException(
                "No complete reps detected in reference clip. Film 2–5 clean reps with a brief pause between reps."
            )
        }

        val liftTimes = ArrayList<Double>()
        val lowerTimes = ArrayList<Double>()
        val repTimes = ArrayList<Double>()
        for (r in reps) {
            val (l0, l1) = if (r.start == "bottom") r.t0 to r.tMid else r.tMid to r.t1
            val (d0, d1) = if (r.start == "bottom") r.tMid to r.t1 else r.t0 to r.tMid
            liftTimes.add((l1 - l0) / fps)
            lowerTimes.add((d1 - d0) / fps)
            repTimes.add((r.t1 - r.t0) / fps)
        }
        val avgLiftS = CleaningAndAngles.nanMedian(liftTimes.toDoubleArray()).takeIf { it.isFinite() }?.coerceAtLeast(0.2)
            ?: liftTimes.average().coerceAtLeast(0.2)
        val avgLowerS = CleaningAndAngles.nanMedian(lowerTimes.toDoubleArray()).takeIf { it.isFinite() }?.coerceAtLeast(0.2)
            ?: lowerTimes.average().coerceAtLeast(0.2)
        val avgRepS = CleaningAndAngles.nanMedian(repTimes.toDoubleArray()).takeIf { it.isFinite() }?.coerceAtLeast(0.8)
            ?: repTimes.average().coerceAtLeast(0.8)
        val liftStdS = sampleStd(liftTimes.toDoubleArray())
        val lowerStdS = sampleStd(lowerTimes.toDoubleArray())
        val minGapS = (0.5 * avgRepS).coerceIn(0.8, 2.5)
        val start = reps[0].start

        val yawErr = CalibrateAndIdentify.estimateCameraYawDeg(tr, view, profile)
        val use3dAngles = tr.has3d && yawErr.isFinite() && yawErr > 20.0
        val features = extractFeatures(tr, side, use3d = use3dAngles)
        val resampledReps = reps.map { r -> resampleCurve(features, r.t0, r.t1, CURVE_LEN) }
        val canonical = Array(CURVE_LEN) { k ->
            DoubleArray(FEATURE_NAMES.size) { f ->
                CleaningAndAngles.nanMedian(DoubleArray(resampledReps.size) { r -> resampledReps[r][k][f] })
            }
        }

        // Statistical spread across this clip's reps, so self-recorded
        // templates get z-scores too (within = std here: one lifter).
        val canonicalStd = Array(CURVE_LEN) { k ->
            DoubleArray(FEATURE_NAMES.size) { f ->
                sampleStd(DoubleArray(resampledReps.size) { r -> resampledReps[r][k][f] }) ?: 0.0
            }
        }
        val canonicalP10 = Array(CURVE_LEN) { k ->
            DoubleArray(FEATURE_NAMES.size) { f ->
                CleaningAndAngles.nanPercentile(DoubleArray(resampledReps.size) { r -> resampledReps[r][k][f] }, 10.0)
            }
        }
        val canonicalP90 = Array(CURVE_LEN) { k ->
            DoubleArray(FEATURE_NAMES.size) { f ->
                CleaningAndAngles.nanPercentile(DoubleArray(resampledReps.size) { r -> resampledReps[r][k][f] }, 90.0)
            }
        }

        // Auto-weight joints: joints with larger active ROM in the reference rep get higher weight
        val rawWeights = DoubleArray(FEATURE_NAMES.size)
        for (f in FEATURE_NAMES.indices) {
            val col = DoubleArray(CURVE_LEN) { canonical[it][f] }
            val finiteFrac = col.count { it.isFinite() }.toDouble() / CURVE_LEN
            if (finiteFrac < 0.5) {
                rawWeights[f] = 0.0
            } else {
                val p95 = CleaningAndAngles.nanPercentile(col, 95.0)
                val p5 = CleaningAndAngles.nanPercentile(col, 5.0)
                val romF = if (p95.isFinite() && p5.isFinite()) p95 - p5 else 0.0
                rawWeights[f] = 0.15 + (romF / 60.0).coerceIn(0.0, 1.5)
            }
        }
        val wSum = rawWeights.sum()
        val normWeights = if (wSum > 1e-9) {
            DoubleArray(rawWeights.size) { rawWeights[it] / wSum }
        } else {
            DoubleArray(rawWeights.size) { 1.0 / rawWeights.size }
        }

        val reqJoints = ALL_CHECK_JOINTS.filter { jName ->
            val jIdx = KP.sideJoint(side, jName)
            var vis = 0
            for (t in 0 until tr.size) {
                if (tr.conf[t][jIdx] >= minConf && tr.x[t][jIdx].isFinite()) vis++
            }
            tr.size > 0 && vis.toDouble() / tr.size >= 0.7
        }

        val midFracs = reps.map { r ->
            val span = maxOf(1, r.t1 - r.t0).toDouble()
            ((r.tMid - r.t0) / span) * (CURVE_LEN - 1)
        }.toDoubleArray()
        val turningPointIdx = CleaningAndAngles.nanMedian(midFracs)
            .takeIf { it.isFinite() }?.roundToInt()?.coerceIn(5, CURVE_LEN - 6) ?: (CURVE_LEN / 2)

        return ReferenceTemplate(
            id = slugify(name),
            name = name.trim(),
            cameraView = view,
            primaryJoint = bestJoint,
            start = start,
            minRangeCm = minRange,
            minGapS = minGapS,
            avgLiftS = avgLiftS,
            avgLowerS = avgLowerS,
            featureNames = FEATURE_NAMES,
            featureWeights = normWeights,
            canonicalCurve = canonical,
            requiredJoints = reqJoints,
            toleranceDeg = toleranceDeg.coerceIn(8.0, 25.0),
            refRepCount = reps.size,
            turningPointIdx = turningPointIdx,
            truthTier = "user_recorded",
            refClipCount = 1,
            canonicalStd = canonicalStd,
            canonicalWithinStd = canonicalStd,
            canonicalP10 = canonicalP10,
            canonicalP90 = canonicalP90,
            liftStdS = liftStdS,
            lowerStdS = lowerStdS
        )
    }

    private fun sampleStd(values: DoubleArray): Double? {
        val finite = values.filter { it.isFinite() }
        if (finite.size < 2) return null
        val mean = finite.average()
        val sumSq = finite.sumOf { (it - mean) * (it - mean) }
        return sqrt(sumSq / (finite.size - 1))
    }
}
