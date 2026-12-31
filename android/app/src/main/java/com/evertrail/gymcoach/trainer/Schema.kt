package com.evertrail.gymcoach.trainer

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

/** COCO-17 keypoint indices matching engine/schema.py */
object KP {
    const val NOSE = 0
    const val L_EYE = 1; const val R_EYE = 2
    const val L_EAR = 3; const val R_EAR = 4
    const val L_SHO = 5; const val R_SHO = 6
    const val L_ELB = 7; const val R_ELB = 8
    const val L_WRI = 9; const val R_WRI = 10
    const val L_HIP = 11; const val R_HIP = 12
    const val L_KNEE = 13; const val R_KNEE = 14
    const val L_ANK = 15; const val R_ANK = 16

    fun sideJoint(side: String, name: String): Int = when (name) {
        "nose" -> NOSE
        else -> when ("${side}_$name") {
            "l_sho" -> L_SHO; "r_sho" -> R_SHO
            "l_elb" -> L_ELB; "r_elb" -> R_ELB
            "l_wri" -> L_WRI; "r_wri" -> R_WRI
            "l_hip" -> L_HIP; "r_hip" -> R_HIP
            "l_knee" -> L_KNEE; "r_knee" -> R_KNEE
            "l_ank" -> L_ANK; "r_ank" -> R_ANK
            else -> error("Unknown joint: ${side}_$name")
        }
    }
}

data class VideoMeta(
    val path: String,
    val fps: Double,
    val width: Int,
    val height: Int,
    val nFrames: Int
)

enum class TrainingStyle(val label: String) {
    CONTROLLED("Hypertrophy"),
    BALANCED("Balanced"),
    EXPLOSIVE("Explosive")
}

enum class AnalysisQuality(val label: String, val maxDimension: Int, val maxFps: Double) {
    FAST("480p Fast", 480, 20.0),
    BALANCED("720p Balanced", 720, 30.0),
    HIGH("1080p High", 1080, 30.0)
}

/**
 * Analysis scope chosen on the Analyze-a-video setup screen. The scope
 * is part of the result, not just the request: a [RANGE_TEMPO] or
 * [COUNT_REPS] result must never carry a full form score or form cue,
 * in the UI model or in the JSON sent to the AI coach. Null scope =
 * legacy/auto-detect run with no user selection. [REVIEW] compares
 * observations within the set without a score, fault or grading standard.
 *
 * [FULL] is only offered where the exercise's audit gate is A
 * (cue-ready); callers downgrade it before/at analysis when the
 * selected view's evidence does not support it, and the effective
 * scope is what [WorkoutResult.analysisType] records.
 */
object AnalysisTypes {
    const val FULL = "full"
    const val RANGE_TEMPO = "range_tempo"
    const val COUNT_REPS = "count_reps"
    const val REVIEW = "rep_review"

    /** Normalized scope, or null for legacy/unknown (no scoping). */
    fun normalize(value: String?): String? = when (value?.trim()?.lowercase()) {
        FULL -> FULL
        RANGE_TEMPO -> RANGE_TEMPO
        COUNT_REPS -> COUNT_REPS
        REVIEW -> REVIEW
        else -> null
    }
}

/** Camera views the setup screen can declare. */
object CameraViews {
    const val SIDE = "side"
    const val FRONT = "front"
    const val DIAGONAL = "diagonal"

    fun normalize(value: String?): String? = when (value?.trim()?.lowercase()) {
        SIDE -> SIDE
        FRONT -> FRONT
        DIAGONAL -> DIAGONAL
        else -> null
    }
}

/** 2D pixel keypoints [T][17], optional 3D world landmarks [T][17] in meters, and confidence [T][17]. */
class PoseTrack(
    val meta: VideoMeta,
    val x: Array<DoubleArray>,       // [T][17]
    val y: Array<DoubleArray>,       // [T][17]
    val conf: Array<DoubleArray>,    // [T][17]
    val valid: BooleanArray,         // [T]
    val wx: Array<DoubleArray>? = null, // [T][17] optional 3D world x (meters)
    val wy: Array<DoubleArray>? = null, // [T][17] optional 3D world y (meters)
    val wz: Array<DoubleArray>? = null, // [T][17] optional 3D world z (meters)
    /** Unsmoothable silhouette samples, in percent of torso length. Missing samples stay missing. */
    val backOutlinePct: DoubleArray? = null
) {
    val size: Int get() = x.size
    val has3d: Boolean get() = wx != null && wy != null && wz != null

    /** A pose model can predict coordinates outside the original camera frame. */
    internal fun observed(t: Int, joint: Int, minConf: Double): Boolean {
        val px = x[t][joint]
        val py = y[t][joint]
        return valid[t] && conf[t][joint].isFinite() && conf[t][joint] >= minConf &&
            px >= 0 && px < meta.width && py >= 0 && py < meta.height
    }
}

data class Calibration(
    val cmPerPx: Double,
    val floorY: Double,
    val heightPx: Double,
    val heightCm: Double,
    val nFrames: Int,
    val method: String,
    val upright: Boolean = true
)

data class Rep(
    val t0: Int,
    val tMid: Int,
    val t1: Int,
    val start: String,      // "bottom" or "top"
    val holdLo: Int,
    val holdHi: Int,
    val e0: Int,
    val e1: Int
)

data class CheckSpec(
    val id: String,
    val label: String,
    val metric: String,
    val kind: String,       // "ge", "le", "range"
    val at: String,         // "start", "mid", "end"
    val weight: Double = 1.0,
    val good: Double = Double.NaN,
    val bad: Double = Double.NaN,
    val range: DoubleArray? = null,
    val fix: String = "",
    val fixLo: String = "",
    val fixHi: String = ""
)

data class ExercisePreset(
    val name: String,
    val label: String,
    val joint: String,      // "wri", "sho", or "hip"
    val start: String,      // "bottom", "top", or "auto"
    val minRangeCm: Double,
    val minGapS: Double,
    val view: String,
    val items: List<CheckSpec>,
    val requiredJoints: List<String> = emptyList(),
    val optionalJoints: List<String> = emptyList()
)

data class NotMeasuredItem(
    val id: String,
    val label: String,
    val reason: String
)

data class ScoredItem(
    val id: String,
    val label: String,
    val at: String,
    val value: Double?,
    val score: Double?,
    val passed: Boolean?,
    val weight: Double,
    val fix: String?,
    /** Opposite sides of a range need different coaching cues. */
    val belowRange: Boolean = false
)

data class ScoredRep(
    val rep: Rep,
    val metrics: Map<String, Double>,
    val items: List<ScoredItem>,
    val score: Int?,
    val topFix: String?,
    val topItem: String?,
    val trackingNote: String? = null
)

data class RepeatedMistake(
    val id: String,
    val label: String,
    val count: Int,
    val nReps: Int,
    val exampleFix: String
)

data class SetSummary(
    val score: Int?,
    val repeated: RepeatedMistake?,
    val nReps: Int,
    val bestRep: Int?,
    val worstRep: Int?,
    val fixFirst: String?,
    val velocityLossPct: Double? = null,
    val scoreTrendDelta: Int? = null,
    /** One-based index of the rep whose measurement appears in fixFirst. */
    val fixFirstRep: Int? = null
)

/** Descriptive feedback kept separate from the graded checklist. */
data class CoachingObservation(val id: String, val title: String, val text: String, val rep: Int? = null)

data class WorkoutResult(
    val exercise: String,
    val label: String,
    val view: String,
    val side: String,
    val calibration: Calibration,
    val reps: List<ScoredRep>,
    val summary: SetSummary,
    val warnings: List<String>,
    val fps: Double,
    val track: PoseTrack,
    val notMeasured: List<NotMeasuredItem> = emptyList(),
    val angleMode: String = "2D",
    val cameraYawErrorDeg: Double? = null,
    val profileUsed: Boolean = false,
    val sanitizedOutliers: Int = 0,
    val anatomyAdjustments: List<String> = emptyList(),
    /**
     * Effective analysis scope ([AnalysisTypes]) after any honest
     * downgrade; null for legacy/auto-detect runs. Scoped runs have
     * their score/cues withheld in [summary]/[reps] to match.
     */
    val analysisType: String? = null,
    /** Scope the user asked for, when it differs from [analysisType]. */
    val requestedAnalysisType: String? = null,
    /** Camera view the user declared ([CameraViews]); [view] is detected. */
    val selectedView: String? = null,
    /** Bundled standard record used, for standards-comparison runs. */
    val standardId: String? = null,
    /** Audit gate letter ("A"/"B"/"C") of [standardId], when used. */
    val standardGate: String? = null,
    val observations: List<CoachingObservation> = emptyList()
) {
    /** Compact ~2-5 KB JSON ready to send to an LLM, matching engine/trainer/run.py to_json(). */
    fun toJson(): JSONObject {
        fun clean(v: Double?): Any =
            if (v == null || !v.isFinite()) JSONObject.NULL else (v * 1000.0).roundToInt() / 1000.0

        val calObj = JSONObject().apply {
            put("cm_per_px", (calibration.cmPerPx * 10000.0).roundToInt() / 10000.0)
            put("method", calibration.method)
            put("height_cm", (calibration.heightCm * 10.0).roundToInt() / 10.0)
            put("upright", calibration.upright)
        }
        val setObj = JSONObject().apply {
            put("score", summary.score ?: JSONObject.NULL)
            put("n_reps", summary.nReps)
            put("best_rep", summary.bestRep ?: JSONObject.NULL)
            put("worst_rep", summary.worstRep ?: JSONObject.NULL)
            put("fix_first", summary.fixFirst ?: JSONObject.NULL)
            put("fix_first_rep", summary.fixFirstRep ?: JSONObject.NULL)
            put("velocity_loss_pct", clean(summary.velocityLossPct))
            put("score_trend_delta", summary.scoreTrendDelta ?: JSONObject.NULL)
            if (summary.repeated != null) {
                put("repeated", JSONObject().apply {
                    put("id", summary.repeated.id)
                    put("label", summary.repeated.label)
                    put("count", summary.repeated.count)
                    put("n_reps", summary.repeated.nReps)
                    put("example_fix", summary.repeated.exampleFix)
                })
            } else {
                put("repeated", JSONObject.NULL)
            }
        }
        val repsArr = JSONArray()
        reps.forEachIndexed { idx, r ->
            val mObj = JSONObject()
            r.metrics.forEach { (k, v) -> mObj.put(k, clean(v)) }
            val chkArr = JSONArray()
            r.items.forEach { it ->
                chkArr.put(JSONObject().apply {
                    put("id", it.id)
                    put("label", it.label)
                    put("value", clean(it.value))
                    put("score", clean(it.score))
                    put("passed", it.passed ?: JSONObject.NULL)
                    put("fix", it.fix ?: JSONObject.NULL)
                })
            }
            repsArr.put(JSONObject().apply {
                put("rep", idx + 1)
                put("start_s", ((r.rep.t0 / fps) * 100.0).roundToInt() / 100.0)
                put("end_s", ((r.rep.t1 / fps) * 100.0).roundToInt() / 100.0)
                put("score", r.score ?: JSONObject.NULL)
                put("top_fix", r.topFix ?: JSONObject.NULL)
                r.trackingNote?.let { put("tracking_note", it) }
                put("metrics", mObj)
                put("checklist", chkArr)
            })
        }
        val nmArr = JSONArray()
        notMeasured.forEach { nm ->
            nmArr.put(JSONObject().apply {
                put("id", nm.id)
                put("label", nm.label)
                put("reason", nm.reason)
            })
        }
        val warnArr = JSONArray()
        warnings.forEach { warnArr.put(it) }
        val adjArr = JSONArray()
        anatomyAdjustments.forEach { adjArr.put(it) }
        return JSONObject().apply {
            put("exercise", exercise)
            put("camera_view", view)
            // Scope travels with the measurements so no consumer (UI,
            // persistence, LLM coach) can present a range/tempo or
            // rep-count run as a full form check.
            put("analysis_type", analysisType ?: JSONObject.NULL)
            put("requested_analysis_type", requestedAnalysisType ?: JSONObject.NULL)
            put("selected_view", selectedView ?: JSONObject.NULL)
            put("standard_id", standardId ?: JSONObject.NULL)
            put("standard_gate", standardGate ?: JSONObject.NULL)
            put("angle_mode", angleMode)
            put("camera_yaw_error_deg", clean(cameraYawErrorDeg))
            put("profile_used", profileUsed)
            put("sanitized_outliers", sanitizedOutliers)
            put("anatomy_adjustments", adjArr)
            put("calibration", calObj)
            put("set", setObj)
            put("reps", repsArr)
            put("not_measured", nmArr)
            if (observations.isNotEmpty()) put("observations", JSONArray().apply {
                observations.forEach { o ->
                    put(JSONObject().put("id", o.id).put("title", o.title).put("text", o.text)
                        .put("rep", o.rep ?: JSONObject.NULL))
                }
            })
            put("warnings", warnArr)
        }
    }
}
