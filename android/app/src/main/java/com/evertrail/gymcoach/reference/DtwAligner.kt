package com.evertrail.gymcoach.reference

import com.evertrail.gymcoach.profile.BodyProfile
import com.evertrail.gymcoach.trainer.CalibrateAndIdentify
import com.evertrail.gymcoach.trainer.CleaningAndAngles
import com.evertrail.gymcoach.trainer.Motion
import com.evertrail.gymcoach.trainer.NotMeasuredItem
import com.evertrail.gymcoach.trainer.PoseTrack
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

data class JointKeyDiff(
    val joint: String,
    val phase: String,
    val userDeg: Double,
    val refDeg: Double,
    val diffDeg: Double,
    val weight: Double,
    val outsideTolerance: Boolean
)

data class DtwRepResult(
    val repIndex: Int,
    val startS: Double,
    val endS: Double,
    val liftS: Double,
    val lowerS: Double,
    val tempoLiftRatio: Double,
    val tempoLowerRatio: Double,
    val dtwMeanErrorDeg: Double,
    val score: Int,
    val keyDiffs: List<JointKeyDiff>,
    val topFix: String?
)

data class DtwAnalysisResult(
    val template: ReferenceTemplate,
    val view: String,
    val angleMode: String,
    val cameraYawErrorDeg: Double?,
    val profileUsed: Boolean,
    val reps: List<DtwRepResult>,
    val setScore: Int?,
    val topRepeatedFix: String?,
    val notMeasured: List<NotMeasuredItem>,
    val warnings: List<String>,
    val track: PoseTrack
) {
    /** Emits JSON directly compatible with CoachValidator.validate() and LlmCoachClient.askDeepSeek(). */
    fun toJson(): JSONObject {
        fun clean(v: Double?): Any =
            if (v == null || !v.isFinite()) JSONObject.NULL else (v * 100.0).roundToInt() / 100.0

        val setObj = JSONObject().apply {
            put("score", setScore ?: JSONObject.NULL)
            put("n_reps", reps.size)
            put("fix_first", topRepeatedFix ?: JSONObject.NULL)
            put("ref_lift_s", clean(template.avgLiftS))
            put("ref_lower_s", clean(template.avgLowerS))
        }
        val repsArr = JSONArray()
        reps.forEach { r ->
            val metrics = JSONObject().apply {
                put("lift_s", clean(r.liftS))
                put("lower_s", clean(r.lowerS))
                put("tempo_lift_ratio", clean(r.tempoLiftRatio))
                put("tempo_lower_ratio", clean(r.tempoLowerRatio))
                put("dtw_mean_error_deg", clean(r.dtwMeanErrorDeg))
            }
            val chkArr = JSONArray()
            val kdArr = JSONArray()
            r.keyDiffs.forEach { kd ->
                metrics.put("${kd.joint}_${kd.phase}", clean(kd.userDeg))
                chkArr.put(JSONObject().apply {
                    put("label", "${kd.joint} at ${kd.phase}")
                    put("value", clean(kd.userDeg))
                    put("passed", !kd.outsideTolerance)
                })
                kdArr.put(JSONObject().apply {
                    put("joint", kd.joint)
                    put("phase", kd.phase)
                    put("user_deg", clean(kd.userDeg))
                    put("ref_deg", clean(kd.refDeg))
                    put("diff_deg", clean(kd.diffDeg))
                    put("weight", clean(kd.weight))
                    put("outside_tolerance", kd.outsideTolerance)
                })
            }
            repsArr.put(JSONObject().apply {
                put("rep", r.repIndex)
                put("start_s", clean(r.startS))
                put("end_s", clean(r.endS))
                put("score", r.score)
                put("top_fix", r.topFix ?: JSONObject.NULL)
                put("metrics", metrics)
                put("checklist", chkArr)
                put("key_diffs", kdArr)
            })
        }
        val nmArr = JSONArray().apply {
            notMeasured.forEach { nm ->
                put(JSONObject().apply {
                    put("id", nm.id)
                    put("label", nm.label)
                    put("reason", nm.reason)
                })
            }
        }
        val warnArr = JSONArray().apply { warnings.forEach { put(it) } }
        return JSONObject().apply {
            put("exercise", template.name)
            put("mode", "reference_dtw")
            put("camera_view", view)
            put("angle_mode", angleMode)
            put("camera_yaw_error_deg", clean(cameraYawErrorDeg))
            put("profile_used", profileUsed)
            put("tolerance_deg", template.toleranceDeg)
            put("set", setObj)
            put("reps", repsArr)
            put("not_measured", nmArr)
            put("warnings", warnArr)
        }
    }
}

object DtwAligner {

    private fun frameCost(u: DoubleArray, r: DoubleArray, weights: DoubleArray): Double {
        var num = 0.0
        var den = 0.0
        for (f in weights.indices) {
            val w = weights[f]
            if (w <= 0.0 || !u[f].isFinite() || !r[f].isFinite()) continue
            num += w * abs(u[f] - r[f])
            den += w
        }
        return if (den > 0.0) num / den else 0.0
    }

    /**
     * Sakoe-Chiba banded DTW aligning userCurve [N][F] to refCurve [M][F].
     * Returns (meanPathCostDeg, optimalPath).
     */
    private fun jointTolerance(featureName: String, baseTol: Double): Double =
        if (featureName == "trunk_lean_deg") (baseTol * 0.7).coerceAtLeast(6.0) else baseTol

    fun alignDtw(
        userCurve: Array<DoubleArray>,
        refCurve: Array<DoubleArray>,
        weights: DoubleArray,
        bandFrac: Double = 0.32
    ): Pair<Double, List<Pair<Int, Int>>> {
        val n = userCurve.size
        val m = refCurve.size
        val band = maxOf(5, (bandFrac * max(n, m)).toInt())
        val inf = 1e12
        val dp = Array(n + 1) { DoubleArray(m + 1) { inf } }
        val prevI = Array(n + 1) { IntArray(m + 1) }
        val prevJ = Array(n + 1) { IntArray(m + 1) }
        dp[0][0] = 0.0

        for (i in 1..n) {
            val jLo = maxOf(1, i - band)
            val jHi = minOf(m, i + band)
            for (j in jLo..jHi) {
                val cost = frameCost(userCurve[i - 1], refCurve[j - 1], weights)
                var best = dp[i - 1][j - 1]
                var bi = i - 1
                var bj = j - 1
                if (dp[i - 1][j] < best) { best = dp[i - 1][j]; bi = i - 1; bj = j }
                if (dp[i][j - 1] < best) { best = dp[i][j - 1]; bi = i; bj = j - 1 }
                dp[i][j] = best + cost
                prevI[i][j] = bi
                prevJ[i][j] = bj
            }
        }

        val path = ArrayList<Pair<Int, Int>>()
        var ci = n
        var cj = m
        while (ci > 0 && cj > 0) {
            path.add((ci - 1) to (cj - 1))
            val pi = prevI[ci][cj]
            val pj = prevJ[ci][cj]
            if (pi == ci && pj == cj) break
            ci = pi
            cj = pj
        }
        path.reverse()
        val meanCost = if (path.isNotEmpty() && dp[n][m] < inf / 2.0) dp[n][m] / path.size else 0.0
        return meanCost to path
    }

    fun analyzeAgainstTemplate(
        raw: PoseTrack,
        template: ReferenceTemplate,
        heightCm: Double,
        profile: BodyProfile? = null,
        minConf: Double = 0.3
    ): DtwAnalysisResult {
        var tr = CleaningAndAngles.clean(raw, minConf = minConf)
        val side = CleaningAndAngles.pickSide(tr)
        val calib = CalibrateAndIdentify.calibrate(tr, heightCm, minConf, profile)
        if (profile != null) {
            tr = CleaningAndAngles.sanitizeWithProfile(tr, profile, calib.cmPerPx, minConf = minConf).first
        }
        val fps = tr.meta.fps
        val (view, _) = CleaningAndAngles.viewCheck(tr)
        val yawErr = CalibrateAndIdentify.estimateCameraYawDeg(tr, template.cameraView, profile)
        val warnings = ArrayList<String>()
        if (yawErr.isFinite() && yawErr > 25.0) {
            warnings.add(
                "Camera is ~${yawErr.roundToInt()}° off reference ${template.cameraView} view (limit ~25°). Re-film to match the demo angle."
            )
        } else if (!yawErr.isFinite() && view != template.cameraView) {
            warnings.add("Camera looks $view, but reference was filmed from ${template.cameraView} view.")
        }

        val use3dAngles = tr.has3d && yawErr.isFinite() && yawErr > 20.0
        val features = TemplateExtractor.extractFeatures(tr, side, use3d = use3dAngles)
        val nFeat = template.featureNames.size
        val activeWeights = template.featureWeights.copyOf()
        val notMeasured = ArrayList<NotMeasuredItem>()

        for (f in 0 until nFeat) {
            if (template.featureWeights[f] <= 0.0) continue
            var finiteCount = 0
            for (t in 0 until tr.size) if (features[t][f].isFinite()) finiteCount++
            val frac = if (tr.size > 0) finiteCount.toDouble() / tr.size else 0.0
            if (frac < 0.5) {
                activeWeights[f] = 0.0
                val name = template.featureNames[f]
                notMeasured.add(NotMeasuredItem(name, name, "Not visible in user clip (${(frac * 100).roundToInt()}% frames)"))
            }
        }
        val wSum = activeWeights.sum()
        if (wSum > 1e-9) {
            for (f in activeWeights.indices) activeWeights[f] /= wSum
        }

        val h = Motion.pointHeightCm(tr, calib, template.primaryJoint, side)
        val reps = Motion.findReps(h, fps, template.start, template.minRangeCm, template.minGapS)
        if (reps.size < 2) {
            warnings.add("Fewer than 2 reps detected. Make sure the clip shows the full set.")
        }

        val turnIdx = template.turningPointIdx.coerceIn(5, (template.canonicalCurve.lastIndex - 5).coerceAtLeast(5))
        val keyPhases = listOf(2 to "start", turnIdx to "turning_point", 47 to "lockout")
        val tol = template.toleranceDeg
        val scoredReps = ArrayList<DtwRepResult>()

        reps.forEachIndexed { idx, rep ->
            val userCurve = TemplateExtractor.resampleCurve(features, rep.t0, rep.t1, template.canonicalCurve.size)
            val (meanErr, path) = alignDtw(userCurve, template.canonicalCurve, activeWeights)

            // Excess error strictly outside each joint's body-proportion tolerance band
            var excessSum = 0.0
            var excessCount = 0
            for ((ui, ri) in path) {
                var num = 0.0; var den = 0.0
                for (f in activeWeights.indices) {
                    val w = activeWeights[f]
                    val u = userCurve[ui][f]; val r = template.canonicalCurve[ri][f]
                    if (w <= 0.0 || !u.isFinite() || !r.isFinite()) continue
                    val jTol = jointTolerance(template.featureNames[f], tol)
                    val excess = max(0.0, abs(u - r) - jTol)
                    num += w * excess
                    den += w
                }
                if (den > 0.0) {
                    excessSum += num / den
                    excessCount++
                }
            }
            val meanExcess = if (excessCount > 0) excessSum / excessCount else 0.0
            val score = (100.0 * (1.0 - (meanExcess / 30.0).coerceIn(0.0, 1.0))).roundToInt()

            val (lift0, lift1) = if (rep.start == "bottom") rep.t0 to rep.tMid else rep.tMid to rep.t1
            val (lower0, lower1) = if (rep.start == "bottom") rep.tMid to rep.t1 else rep.t0 to rep.tMid
            val liftS = (lift1 - lift0) / fps
            val lowerS = (lower1 - lower0) / fps

            val keyDiffs = ArrayList<JointKeyDiff>()
            for ((targetRefIdx, phaseName) in keyPhases) {
                val safeRef = targetRefIdx.coerceIn(0, template.canonicalCurve.lastIndex)
                val pair = path.minByOrNull { abs(it.second - safeRef) } ?: continue
                val ui = pair.first
                val ri = pair.second
                for (f in activeWeights.indices) {
                    val w = activeWeights[f]
                    if (w <= 0.0) continue
                    val u = userCurve[ui][f]
                    val r = template.canonicalCurve[ri][f]
                    if (!u.isFinite() || !r.isFinite()) continue
                    val diff = u - r
                    val jTol = jointTolerance(template.featureNames[f], tol)
                    keyDiffs.add(
                        JointKeyDiff(
                            joint = template.featureNames[f],
                            phase = phaseName,
                            userDeg = u,
                            refDeg = r,
                            diffDeg = diff,
                            weight = w,
                            outsideTolerance = abs(diff) > jTol
                        )
                    )
                }
            }

            val worst = keyDiffs
                .filter { it.outsideTolerance }
                .maxByOrNull { it.weight * (abs(it.diffDeg) - jointTolerance(it.joint, tol)) }
            val topFix = worst?.let {
                val signStr = if (it.diffDeg >= 0) "+" else ""
                String.format(
                    Locale.US,
                    "At %s: %s %.0f° vs ref %.0f° (%s%.0f°)",
                    it.phase.replace('_', ' '), it.joint, it.userDeg, it.refDeg, signStr, it.diffDeg
                )
            }

            scoredReps.add(
                DtwRepResult(
                    repIndex = idx + 1,
                    startS = rep.t0 / fps,
                    endS = rep.t1 / fps,
                    liftS = liftS,
                    lowerS = lowerS,
                    tempoLiftRatio = if (template.avgLiftS > 0.05) liftS / template.avgLiftS else 1.0,
                    tempoLowerRatio = if (template.avgLowerS > 0.05) lowerS / template.avgLowerS else 1.0,
                    dtwMeanErrorDeg = meanErr,
                    score = score,
                    keyDiffs = keyDiffs,
                    topFix = topFix
                )
            )
        }

        val setScore = if (scoredReps.isNotEmpty()) scoredReps.map { it.score }.average().roundToInt() else null
        val topRepeatedFix = scoredReps.firstNotNullOfOrNull { it.topFix }
        return DtwAnalysisResult(
            template = template,
            view = view,
            angleMode = if (use3dAngles) "3D (yaw-compensated)" else "2D",
            cameraYawErrorDeg = if (yawErr.isFinite()) yawErr else null,
            profileUsed = profile != null,
            reps = scoredReps,
            setScore = setScore,
            topRepeatedFix = topRepeatedFix,
            notMeasured = notMeasured,
            warnings = warnings,
            track = tr
        )
    }
}
