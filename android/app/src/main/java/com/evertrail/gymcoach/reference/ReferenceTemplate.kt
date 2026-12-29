package com.evertrail.gymcoach.reference

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

data class ReferenceTemplate(
    val id: String,
    val name: String,
    val cameraView: String,          // "side" or "front"
    val primaryJoint: String,        // auto-picked from wri, sho, hip, knee
    val start: String,               // "bottom" or "top"
    val minRangeCm: Double,
    val minGapS: Double,
    val avgLiftS: Double,
    val avgLowerS: Double,
    val featureNames: List<String>,
    val featureWeights: DoubleArray,
    val canonicalCurve: Array<DoubleArray>, // [phase samples][features]
    val requiredJoints: List<String>,
    val toleranceDeg: Double = 14.0,
    val refRepCount: Int = 0,
    val turningPointIdx: Int = 25,
    // Statistical spread of the reference (z-score layer). All optional so
    // templates recorded before this layer still parse and compare.
    val truthTier: String = "user_recorded",
    val qualityScore: Double? = null,
    val refClipCount: Int = 1,
    val canonicalStd: Array<DoubleArray>? = null,       // [50][5] pooled std
    val canonicalWithinStd: Array<DoubleArray>? = null, // [50][5] within-lifter std, preferred for z
    val canonicalP10: Array<DoubleArray>? = null,       // [50][5]
    val canonicalP90: Array<DoubleArray>? = null,       // [50][5]
    val liftStdS: Double? = null,
    val lowerStdS: Double? = null,
    /** Bundled movement identity, shared by its camera views. A user
     * recording with the same name or file id has no such identity. */
    val baseExerciseId: String? = null
) {
    internal val isBenchPress: Boolean get() = baseExerciseId in BENCH_PRESS_IDS

    fun topWeightedSummary(): String {
        val pairs = featureNames.indices
            .map { i -> featureNames[i].removeSuffix("_deg") to featureWeights[i] }
            .filter { it.second > 0.05 }
            .sortedByDescending { it.second }
            .take(3)
        return pairs.joinToString(", ") { String.format(Locale.US, "%s %.0f%%", it.first, it.second * 100.0) }
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        baseExerciseId?.let { put("base_exercise_id", it) }
        put("name", name)
        put("camera_view", cameraView)
        put("primary_joint", primaryJoint)
        put("start", start)
        put("min_range_cm", minRangeCm)
        put("min_gap_s", minGapS)
        put("avg_lift_s", avgLiftS)
        put("avg_lower_s", avgLowerS)
        put("tolerance_deg", toleranceDeg)
        put("ref_rep_count", refRepCount)
        put("turning_point_idx", turningPointIdx)
        put("feature_names", JSONArray().apply { featureNames.forEach { put(it) } })
        put("feature_weights", JSONArray().apply { featureWeights.forEach { put(it) } })
        put("required_joints", JSONArray().apply { requiredJoints.forEach { put(it) } })
        put("canonical_curve", JSONArray().apply {
            canonicalCurve.forEach { row ->
                put(JSONArray().apply {
                    row.forEach { v -> put(if (v.isFinite()) v else JSONObject.NULL) }
                })
            }
        })
        put("truth_tier", truthTier)
        qualityScore?.takeIf { it.isFinite() }?.let { put("quality_score", it) }
        put("ref_clip_count", refClipCount)
        putMatrix(this, "canonical_std", canonicalStd)
        putMatrix(this, "canonical_within_std", canonicalWithinStd)
        putMatrix(this, "canonical_p10", canonicalP10)
        putMatrix(this, "canonical_p90", canonicalP90)
        liftStdS?.takeIf { it.isFinite() }?.let { put("lift_std_s", it) }
        lowerStdS?.takeIf { it.isFinite() }?.let { put("lower_std_s", it) }
        if (liftStdS != null || lowerStdS != null) {
            put("tempo_stats", JSONObject().apply {
                put("avg_lift_s", avgLiftS)
                put("avg_lower_s", avgLowerS)
                liftStdS?.takeIf { it.isFinite() }?.let { put("lift_std_s", it) }
                lowerStdS?.takeIf { it.isFinite() }?.let { put("lower_std_s", it) }
            })
        }
    }

    companion object {
        private val BENCH_PRESS_IDS = setOf(
            "bb_bench_press", "bb_incline_bench", "db_bench_press", "db_incline_press",
            "close_grip_bench", "decline_bb_bench", "decline_db_bench",
            "smith_bench_press", "smith_incline_press"
        )

        private fun putMatrix(json: JSONObject, key: String, mat: Array<DoubleArray>?) {
            if (mat == null) return
            json.put(key, JSONArray().apply {
                mat.forEach { row ->
                    put(JSONArray().apply {
                        row.forEach { v -> put(if (v.isFinite()) v else JSONObject.NULL) }
                    })
                }
            })
        }

        private fun parseMatrix(obj: JSONObject, key: String): Array<DoubleArray>? {
            if (!obj.has(key) || obj.isNull(key)) return null
            val arr = obj.optJSONArray(key) ?: return null
            if (arr.length() == 0) return null
            return Array(arr.length()) { i ->
                val row = arr.optJSONArray(i) ?: return null
                DoubleArray(row.length()) { j -> if (row.isNull(j)) Double.NaN else row.optDouble(j, Double.NaN) }
            }
        }

        private fun optFiniteDouble(obj: JSONObject?, key: String): Double? {
            if (obj == null || !obj.has(key) || obj.isNull(key)) return null
            val v = obj.optDouble(key, Double.NaN)
            return if (v.isFinite()) v else null
        }

        fun fromJson(obj: JSONObject): ReferenceTemplate {
            val fNamesArr = obj.getJSONArray("feature_names")
            val fNames = List(fNamesArr.length()) { fNamesArr.getString(it) }

            val fWeightsArr = obj.getJSONArray("feature_weights")
            val fWeights = DoubleArray(fWeightsArr.length()) { fWeightsArr.getDouble(it) }

            val reqArr = obj.getJSONArray("required_joints")
            val reqJoints = List(reqArr.length()) { reqArr.getString(it) }

            val curveArr = obj.getJSONArray("canonical_curve")
            val curve = Array(curveArr.length()) { i ->
                val row = curveArr.getJSONArray(i)
                DoubleArray(row.length()) { j -> if (row.isNull(j)) Double.NaN else row.getDouble(j) }
            }
            // Training-bundle schema tolerance: tempo stds may be nested under
            // tempo_stats, clip count may arrive as accepted_video_count, and
            // canonical_within_std may be absent (fall back to pooled std).
            val tempoStats = obj.optJSONObject("tempo_stats")
            val liftStd = optFiniteDouble(obj, "lift_std_s") ?: optFiniteDouble(tempoStats, "lift_std_s")
            val lowerStd = optFiniteDouble(obj, "lower_std_s") ?: optFiniteDouble(tempoStats, "lower_std_s")
            val cStd = parseMatrix(obj, "canonical_std")
            val cWithin = parseMatrix(obj, "canonical_within_std") ?: cStd
            val truthTier = if (obj.has("truth_tier") && !obj.isNull("truth_tier")) {
                obj.optString("truth_tier", "user_recorded").ifBlank { "user_recorded" }
            } else {
                "user_recorded"
            }
            val refClips = if (obj.has("ref_clip_count") && !obj.isNull("ref_clip_count")) {
                obj.optInt("ref_clip_count", 1)
            } else if (obj.has("accepted_video_count") && !obj.isNull("accepted_video_count")) {
                obj.optInt("accepted_video_count", 1)
            } else {
                1
            }
            return ReferenceTemplate(
                id = obj.getString("id"),
                baseExerciseId = obj.optString("base_exercise_id").takeIf { it.isNotBlank() },
                name = obj.getString("name"),
                cameraView = obj.getString("camera_view"),
                primaryJoint = obj.getString("primary_joint"),
                start = obj.getString("start"),
                minRangeCm = obj.getDouble("min_range_cm"),
                minGapS = obj.getDouble("min_gap_s"),
                avgLiftS = obj.getDouble("avg_lift_s"),
                avgLowerS = obj.getDouble("avg_lower_s"),
                featureNames = fNames,
                featureWeights = fWeights,
                canonicalCurve = curve,
                requiredJoints = reqJoints,
                toleranceDeg = obj.optDouble("tolerance_deg", 14.0),
                refRepCount = obj.optInt("ref_rep_count", 0),
                turningPointIdx = obj.optInt("turning_point_idx", 25),
                truthTier = truthTier,
                qualityScore = optFiniteDouble(obj, "quality_score"),
                refClipCount = refClips,
                canonicalStd = cStd,
                canonicalWithinStd = cWithin,
                canonicalP10 = parseMatrix(obj, "canonical_p10"),
                canonicalP90 = parseMatrix(obj, "canonical_p90"),
                liftStdS = liftStd,
                lowerStdS = lowerStd
            )
        }
    }
}

object ReferenceTemplateStore {
    private fun dir(context: Context): File = File(context.filesDir, "templates").apply { mkdirs() }

    /**
     * Template IDs become file names, and IDs can arrive from imported JSON,
     * so reject anything that could escape the templates directory
     * (path separators, "..", absolute paths, NUL, blank).
     */
    fun sanitizeId(id: String): String {
        val clean = id.trim()
        require(clean.isNotEmpty()) { "Template id must not be blank" }
        require(!clean.contains('/') && !clean.contains('\\') && !clean.contains('\u0000')) {
            "Template id must not contain path separators"
        }
        require(clean != "." && clean != ".." && !clean.contains("..")) {
            "Template id must not contain '..'"
        }
        return clean
    }

    private fun fileFor(context: Context, id: String): File {
        val base = dir(context).canonicalFile
        val f = File(base, "${sanitizeId(id)}.json").canonicalFile
        require(f.parentFile == base) { "Template id escapes templates directory" }
        return f
    }

    fun listAll(context: Context): List<ReferenceTemplate> =
        dir(context).listFiles { f -> f.extension == "json" }
            ?.sortedBy { it.name }
            ?.mapNotNull { f ->
                try {
                    ReferenceTemplate.fromJson(JSONObject(f.readText()))
                } catch (_: Exception) {
                    null
                }
            } ?: emptyList()

    fun load(context: Context, id: String): ReferenceTemplate? {
        val f = try {
            fileFor(context, id)
        } catch (_: IllegalArgumentException) {
            return null
        }
        if (!f.exists()) return null
        return try {
            ReferenceTemplate.fromJson(JSONObject(f.readText()))
        } catch (_: Exception) {
            null
        }
    }

    fun save(context: Context, template: ReferenceTemplate) {
        fileFor(context, template.id).writeText(template.toJson().toString(2))
    }

    /**
     * Import either a single ReferenceTemplate JSON object or a Python
     * standards.json bundle ({"exercises": [...]}) into filesDir/templates/.
     * Entries that fail to parse or carry an unsafe id are skipped.
     */
    fun importFromJsonString(context: Context, rawJson: String): List<ReferenceTemplate> {
        val root = JSONObject(rawJson.trim())
        val imported = ArrayList<ReferenceTemplate>()
        if (root.has("exercises")) {
            val arr = root.getJSONArray("exercises")
            for (i in 0 until arr.length()) {
                val itemObj = arr.optJSONObject(i) ?: continue
                val tpl = runCatching { ReferenceTemplate.fromJson(itemObj) }.getOrNull() ?: continue
                if (runCatching { save(context, tpl) }.isFailure) continue
                imported.add(tpl)
            }
        } else {
            val tpl = ReferenceTemplate.fromJson(root)
            save(context, tpl)
            imported.add(tpl)
        }
        return imported
    }

    fun delete(context: Context, id: String) {
        val f = try {
            fileFor(context, id)
        } catch (_: IllegalArgumentException) {
            return
        }
        if (f.exists()) f.delete()
    }
}
