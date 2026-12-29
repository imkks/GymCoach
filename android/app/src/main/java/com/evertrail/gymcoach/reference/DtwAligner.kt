package com.evertrail.gymcoach.reference

import com.evertrail.gymcoach.profile.BodyProfile
import com.evertrail.gymcoach.trainer.CalibrateAndIdentify
import com.evertrail.gymcoach.trainer.CleaningAndAngles
import com.evertrail.gymcoach.trainer.KP
import com.evertrail.gymcoach.trainer.Motion
import com.evertrail.gymcoach.trainer.NotMeasuredItem
import com.evertrail.gymcoach.trainer.PoseTrack
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class JointKeyDiff(
    val joint: String,
    val phase: String,
    val userDeg: Double,
    val refDeg: Double,
    val diffDeg: Double,
    val weight: Double,
    val outsideTolerance: Boolean,
    val refP10: Double? = null,
    val refP90: Double? = null,
    val refStd: Double? = null,
    val zScore: Double? = null,
    val outsideP10P90: Boolean = false
)

/**
 * Set-level trait: user set median vs reference median at one key phase.
 * Angle traits use joint = feature name (e.g. "knee_deg") and degrees;
 * tempo traits use joint = "tempo_lift"/"tempo_lower", phase =
 * "concentric"/"eccentric", and seconds in the *Deg fields.
 */
data class TraitComparison(
    val joint: String,
    val phase: String,
    val userMedianDeg: Double,
    val refMedianDeg: Double,
    val diffDeg: Double,
    val refP10Deg: Double?,
    val refP90Deg: Double?,
    val refStdDeg: Double?,
    val zScore: Double?,
    val weight: Double,
    val outsideTolerance: Boolean,
    val outsideP10P90: Boolean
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
    val topFix: String?,
    val turnFrame: Int? = null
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
    val track: PoseTrack,
    val traitComparisons: List<TraitComparison> = emptyList(),
    val rmsZScore: Double? = null,
    /** Generic angle-signal rep count with honesty gating; null when not computed. */
    val repCount: RepCountResult? = null,
    /** Calibration used for the comparison (for WorkoutResult conversion). */
    val calibration: com.evertrail.gymcoach.trainer.Calibration? = null,
    /** Body side the features were extracted from ("l"/"r"). */
    val side: String = ""
) {
    /** Emits JSON directly compatible with CoachValidator.validate() and LlmCoachClient.askDeepSeek(). */
    fun toJson(): JSONObject {
        fun clean(v: Double?): Any =
            if (v == null || !v.isFinite()) JSONObject.NULL else (v * 100.0).roundToInt() / 100.0

        val setObj = JSONObject().apply {
            put("score", setScore ?: JSONObject.NULL)
            put("rms_z_score", clean(rmsZScore))
            put("n_reps", reps.size)
            repCount?.let { rc ->
                put("counted_reps", rc.countedReps)
                put("partial_reps", rc.partialReps)
                put("uncertain_reps", rc.uncertainReps)
                put("rep_count_feature", rc.featureName ?: JSONObject.NULL)
                put("rep_count_reference_rom_deg", clean(rc.referenceRomDeg))
            }
            put("fix_first", topRepeatedFix ?: JSONObject.NULL)
            put("ref_lift_s", clean(template.avgLiftS))
            put("ref_lower_s", clean(template.avgLowerS))
            put("ref_truth_tier", template.truthTier)
            put("ref_clip_count", template.refClipCount)
            put("ref_rep_count", template.refRepCount)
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
                    put("ref_p10", clean(kd.refP10))
                    put("ref_p90", clean(kd.refP90))
                    put("ref_std", clean(kd.refStd))
                    put("z_score", clean(kd.zScore))
                    put("weight", clean(kd.weight))
                    put("outside_tolerance", kd.outsideTolerance)
                    put("outside_p10_p90", kd.outsideP10P90)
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
        val traitArr = JSONArray().apply {
            traitComparisons.forEach { tc ->
                val isTempo = tc.joint == "tempo_lift" || tc.joint == "tempo_lower"
                put(JSONObject().apply {
                    put("trait", "${tc.joint}@${tc.phase}")
                    put("joint", tc.joint)
                    put("phase", tc.phase)
                    put("unit", if (isTempo) "s" else "deg")
                    put("user_median", clean(tc.userMedianDeg))
                    put("ref_median", clean(tc.refMedianDeg))
                    put("diff", clean(tc.diffDeg))
                    put("ref_p10", clean(tc.refP10Deg))
                    put("ref_p90", clean(tc.refP90Deg))
                    put("ref_std", clean(tc.refStdDeg))
                    put("z_score", clean(tc.zScore))
                    put("weight", clean(tc.weight))
                    put("outside_tolerance", tc.outsideTolerance)
                    put("outside_p10_p90", tc.outsideP10P90)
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
            put("trait_comparisons", traitArr)
            put("reps", repsArr)
            put("not_measured", nmArr)
            put("warnings", warnArr)
        }
    }
}

object DtwAligner {
    // Floors keep tiny reference spread from exploding z-scores.
    private const val MIN_Z_STD_DEG = 3.0
    private const val MIN_Z_STD_TEMPO_S = 0.25
    // Below this many reference reps p10/p90 is near-degenerate; never
    // claim the user is outside the envelope.
    private const val MIN_REPS_FOR_ENVELOPE = 5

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
        val calib = CalibrateAndIdentify.calibrate(tr, heightCm, minConf, profile)
        if (profile != null) {
            tr = CleaningAndAngles.sanitizeWithProfile(tr, profile, calib.cmPerPx, minConf = minConf).first
        }
        val fps = tr.meta.fps
        val motionJoint = if (template.isBenchPress) "wri" else template.primaryJoint
        val trackingJoints = if (template.isBenchPress) listOf("sho", "elb", "wri") else template.requiredJoints
        val side = CleaningAndAngles.pickSide(tr, motionJoint, trackingJoints, minConf)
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
        val visible = template.featureNames.mapIndexed { f, name ->
            val ids = StandardRepCounter.featureJoints(name, side)
            BooleanArray(tr.size) { t ->
                features[t][f].isFinite() && ids.all { tr.observed(t, it, minConf) }
            }
        }

        // Generic rep count from the reference curve's strongest angle
        // signal, honesty-gated on confidence, excursion vs reference ROM,
        // and camera view. Independent of the height-based DTW segmentation
        // below so scoring behavior does not change.
        val viewMatches = when {
            yawErr.isFinite() -> yawErr <= 25.0
            else -> view == template.cameraView
        }
        val repCount = StandardRepCounter.countFromTrack(
            tr, template, side, use3d = use3dAngles, viewMatches = viewMatches
        )

        val h = Motion.pointHeightCm(tr, calib, motionJoint, side)
        val reps = Motion.findReps(h, fps, template.start, template.minRangeCm, template.minGapS)
        val primary = KP.sideJoint(side, motionJoint)
        // Leg positions in bench references vary with setup. Compare
        // pressing range using only the elbow and shoulder observations.
        val comparisonWeights = template.featureWeights.copyOf()
        if (template.isBenchPress) {
            template.featureNames.forEachIndexed { i, name ->
                if (name != "elbow_deg" && name != "shoulder_deg") comparisonWeights[i] = 0.0
            }
        }
        val totalWeight = comparisonWeights.sum()

        val turnIdx = template.turningPointIdx.coerceIn(5, (template.canonicalCurve.lastIndex - 5).coerceAtLeast(5))
        // Sample just inside the endpoints, at 4% and 96% of either
        // a 50-sample user/V1 curve or a 101-sample V2 curve.
        val last = template.canonicalCurve.lastIndex
        val inset = (0.04 * last).roundToInt()
        val endPhase = if (template.isBenchPress && template.start == "bottom") "return" else "lockout"
        val keyPhases = listOf(inset to "start", turnIdx to "turning_point", last - inset to endPhase)
        val tol = template.toleranceDeg
        val scoredReps = ArrayList<DtwRepResult>()

        for (rep in reps) {
            if (!Motion.hasCoverage(rep, fps) { tr.observed(it, primary, minConf) }) continue
            // Renormalizing only the remaining angles can produce a
            // perfect score when the main motion was never observed.
            val activeWeights = comparisonWeights.copyOf()
            for (f in activeWeights.indices) {
                if (!Motion.hasCoverage(rep, fps, visible[f]::get)) activeWeights[f] = 0.0
            }
            val wSum = activeWeights.sum()
            if (wSum <= 1e-9 || wSum < 0.5 * totalWeight) continue
            for (f in activeWeights.indices) activeWeights[f] /= wSum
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
            if (excessCount == 0) continue
            val meanExcess = excessSum / excessCount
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
                    val jName = template.featureNames[f]
                    val jTol = jointTolerance(jName, tol)
                    val p10 = matrixValue(template.canonicalP10, ri, f)
                    val p90 = matrixValue(template.canonicalP90, ri, f)
                    val sVal = (matrixValue(template.canonicalWithinStd, ri, f)
                        ?: matrixValue(template.canonicalStd, ri, f))?.takeIf { it >= 0.0 }
                    val zVal = sVal?.let { diff / max(it, MIN_Z_STD_DEG) }
                    val outsideEnv = template.refRepCount >= MIN_REPS_FOR_ENVELOPE &&
                        p10 != null && p90 != null && (u < p10 || u > p90)
                    keyDiffs.add(
                        JointKeyDiff(
                            joint = jName,
                            phase = phaseName,
                            userDeg = u,
                            refDeg = r,
                            diffDeg = diff,
                            weight = w,
                            outsideTolerance = abs(diff) > jTol,
                            refP10 = p10,
                            refP90 = p90,
                            refStd = sVal,
                            zScore = zVal,
                            outsideP10P90 = outsideEnv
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
                    repIndex = scoredReps.size + 1,
                    startS = rep.t0 / fps,
                    endS = rep.t1 / fps,
                    liftS = liftS,
                    lowerS = lowerS,
                    tempoLiftRatio = if (template.avgLiftS > 0.05) liftS / template.avgLiftS else 1.0,
                    tempoLowerRatio = if (template.avgLowerS > 0.05) lowerS / template.avgLowerS else 1.0,
                    dtwMeanErrorDeg = meanErr,
                    score = score,
                    keyDiffs = keyDiffs,
                    turnFrame = rep.tMid,
                    topFix = topFix
                )
            )
        }

        if (scoredReps.size < reps.size) {
            warnings.add("Only ${scoredReps.size} of ${reps.size} movements had enough joint tracking for a reference comparison.")
        } else if (reps.size < 2 && repCount.countedReps < 2) {
            warnings.add("Fewer than 2 reps detected. Make sure the clip shows the full set.")
        }
        val measured = scoredReps.flatMap { it.keyDiffs }.mapTo(mutableSetOf()) { it.joint }
        val notMeasured = template.featureNames.mapIndexedNotNull { f, name ->
            if (comparisonWeights[f] <= 0.0 || name in measured) null
            else NotMeasuredItem(name, name, "No complete rep had enough data for this comparison")
        }
        val setScore = if (scoredReps.isNotEmpty()) scoredReps.map { it.score }.average().roundToInt() else null

        // Set-level trait comparisons: user set median vs reference median,
        // z against within-lifter std (floored). Z prioritizes feedback;
        // it does not feed the score.
        val groupedKd = LinkedHashMap<Pair<String, String>, MutableList<JointKeyDiff>>()
        for (r in scoredReps) {
            for (kd in r.keyDiffs) {
                groupedKd.getOrPut(kd.joint to kd.phase) { ArrayList() }.add(kd)
            }
        }
        val traitComparisons = ArrayList<TraitComparison>()
        for ((jp, items) in groupedKd) {
            val (jName, phaseName) = jp
            val userMed = CleaningAndAngles.nanMedian(items.map { it.userDeg }.toDoubleArray())
            val refMed = CleaningAndAngles.nanMedian(items.map { it.refDeg }.toDoubleArray())
            if (!userMed.isFinite() || !refMed.isFinite()) continue
            val diff = userMed - refMed
            fun medOrNull(vals: List<Double>): Double? =
                if (vals.isEmpty()) null
                else CleaningAndAngles.nanMedian(vals.toDoubleArray()).takeIf { it.isFinite() }
            val p10Med = medOrNull(items.mapNotNull { it.refP10 })
            val p90Med = medOrNull(items.mapNotNull { it.refP90 })
            val stdMed = medOrNull(items.mapNotNull { it.refStd })
            val wVal = medOrNull(items.map { it.weight }) ?: 0.0
            traitComparisons.add(
                TraitComparison(
                    joint = jName,
                    phase = phaseName,
                    userMedianDeg = userMed,
                    refMedianDeg = refMed,
                    diffDeg = diff,
                    refP10Deg = p10Med,
                    refP90Deg = p90Med,
                    refStdDeg = stdMed,
                    zScore = stdMed?.let { diff / max(it, MIN_Z_STD_DEG) },
                    weight = wVal,
                    outsideTolerance = abs(diff) > jointTolerance(jName, tol),
                    outsideP10P90 = template.refRepCount >= MIN_REPS_FOR_ENVELOPE &&
                        p10Med != null && p90Med != null && (userMed < p10Med || userMed > p90Med)
                )
            )
        }
        if (scoredReps.isNotEmpty()) {
            val tempoSpecs = listOf(
                Triple("tempo_lift", "concentric", scoredReps.map { it.liftS }.toDoubleArray() to (template.avgLiftS to template.liftStdS)),
                Triple("tempo_lower", "eccentric", scoredReps.map { it.lowerS }.toDoubleArray() to (template.avgLowerS to template.lowerStdS))
            )
            for ((tJoint, tPhase, data) in tempoSpecs) {
                val (uArr, refPair) = data
                val (refVal, rawStd) = refPair
                if (refVal <= 0.05) continue
                val uMed = CleaningAndAngles.nanMedian(uArr)
                if (!uMed.isFinite()) continue
                val diff = uMed - refVal
                val sVal = rawStd?.takeIf { it.isFinite() && it >= 0.0 }
                val zVal = sVal?.let { diff / max(it, MIN_Z_STD_TEMPO_S) }
                traitComparisons.add(
                    TraitComparison(
                        joint = tJoint,
                        phase = tPhase,
                        userMedianDeg = uMed,
                        refMedianDeg = refVal,
                        diffDeg = diff,
                        refP10Deg = null,
                        refP90Deg = null,
                        refStdDeg = sVal,
                        zScore = zVal,
                        weight = 0.1,
                        outsideTolerance = zVal != null && abs(zVal) >= 2.0,
                        outsideP10P90 = sVal != null && abs(diff) > max(sVal * 1.5, MIN_Z_STD_TEMPO_S)
                    )
                )
            }
        }
        traitComparisons.sortByDescending { tc ->
            val z = tc.zScore
            if (z != null && z.isFinite()) tc.weight * abs(z) else tc.weight * abs(tc.diffDeg)
        }

        val angleZ = traitComparisons
            .filter { it.joint != "tempo_lift" && it.joint != "tempo_lower" }
            .mapNotNull { it.zScore?.takeIf { z -> z.isFinite() } }
        val rmsZScore = if (angleZ.isNotEmpty()) sqrt(angleZ.sumOf { it * it } / angleZ.size) else null

        val worstTrait = traitComparisons
            .filter { it.joint != "tempo_lift" && it.joint != "tempo_lower" && it.outsideTolerance }
            .maxByOrNull { tc ->
                val z = tc.zScore
                if (z != null && z.isFinite()) tc.weight * abs(z)
                else tc.weight * (abs(tc.diffDeg) - jointTolerance(tc.joint, tol))
            }
        val topRepeatedFix = worstTrait?.let { tc ->
            val signStr = if (tc.diffDeg >= 0) "+" else ""
            val zPart = tc.zScore?.let { String.format(Locale.US, ", z=%+.1f", it) } ?: ""
            String.format(
                Locale.US,
                "At %s: %s median %.0f° vs ref %.0f° (%s%.0f°%s)",
                tc.phase.replace('_', ' '), tc.joint, tc.userMedianDeg, tc.refMedianDeg,
                signStr, tc.diffDeg, zPart
            )
        } ?: scoredReps.firstNotNullOfOrNull { it.topFix }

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
            track = tr,
            traitComparisons = traitComparisons,
            rmsZScore = rmsZScore,
            repCount = repCount,
            calibration = calib,
            side = side
        )
    }

    private fun matrixValue(mat: Array<DoubleArray>?, row: Int, col: Int): Double? {
        if (mat == null || row !in mat.indices) return null
        val r = mat[row]
        if (col !in r.indices) return null
        val v = r[col]
        return if (v.isFinite()) v else null
    }
}
