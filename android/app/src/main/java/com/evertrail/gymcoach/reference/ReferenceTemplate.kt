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
    val canonicalCurve: Array<DoubleArray>, // [50][5]
    val requiredJoints: List<String>,
    val toleranceDeg: Double = 14.0,
    val refRepCount: Int = 0,
    val turningPointIdx: Int = 25,
    val truthTier: String = "user_recorded",
    val qualityScore: Double? = null,
    val refClipCount: Int = 1,
    val canonicalStd: Array<DoubleArray>? = null,
    val canonicalWithinStd: Array<DoubleArray>? = null,
    val canonicalP10: Array<DoubleArray>? = null,
    val canonicalP90: Array<DoubleArray>? = null,
    val liftStdS: Double? = null,
    val lowerStdS: Double? = null
) {
    fun hasStatisticalSpread(): Boolean = (canonicalWithinStd != null || canonicalStd != null)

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
    private const val ASSETS_DIR = "templates"
    private fun dir(context: Context): File = File(context.filesDir, "templates").apply { mkdirs() }

    private fun loadBundledTemplates(context: Context): Map<String, ReferenceTemplate> {
        val out = LinkedHashMap<String, ReferenceTemplate>()
        val files = runCatching { context.assets.list(ASSETS_DIR) }.getOrNull() ?: return out
        for (fileName in files) {
            if (!fileName.endsWith(".json") || fileName == "index.json") continue
            val tpl = runCatching {
                val text = context.assets.open("$ASSETS_DIR/$fileName").bufferedReader().use { it.readText() }
                ReferenceTemplate.fromJson(JSONObject(text))
            }.getOrNull()
            if (tpl != null) out[tpl.id] = tpl
        }
        return out
    }

    fun listAll(context: Context): List<ReferenceTemplate> {
        val merged = LinkedHashMap<String, ReferenceTemplate>(loadBundledTemplates(context))
        dir(context).listFiles { f -> f.extension == "json" }
            ?.sortedBy { it.name }
            ?.forEach { f ->
                val tpl = runCatching {
                    ReferenceTemplate.fromJson(JSONObject(f.readText()))
                }.getOrNull()
                if (tpl != null) merged[tpl.id] = tpl
            }
        return merged.values.sortedBy { it.name.lowercase(Locale.US) }
    }

    fun load(context: Context, id: String): ReferenceTemplate? {
        val f = File(dir(context), "$id.json")
        if (f.exists()) {
            return runCatching { ReferenceTemplate.fromJson(JSONObject(f.readText())) }.getOrNull()
        }
        return runCatching {
            val text = context.assets.open("$ASSETS_DIR/$id.json").bufferedReader().use { it.readText() }
            ReferenceTemplate.fromJson(JSONObject(text))
        }.getOrNull()
    }

    fun isUserSaved(context: Context, id: String): Boolean = File(dir(context), "$id.json").exists()

    fun save(context: Context, template: ReferenceTemplate) {
        File(dir(context), "${template.id}.json").writeText(template.toJson().toString(2))
    }

    /**
     * Import either a single ReferenceTemplate JSON object or a Python standards.json bundle
     * ({"exercises": [...]}) into filesDir/templates/.
     */
    fun importFromJsonString(context: Context, rawJson: String): List<ReferenceTemplate> {
        val root = JSONObject(rawJson.trim())
        val imported = ArrayList<ReferenceTemplate>()
        if (root.has("exercises")) {
            val arr = root.getJSONArray("exercises")
            for (i in 0 until arr.length()) {
                val itemObj = arr.optJSONObject(i) ?: continue
                val tpl = runCatching { ReferenceTemplate.fromJson(itemObj) }.getOrNull() ?: continue
                save(context, tpl)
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
        val f = File(dir(context), "$id.json")
        if (f.exists()) f.delete()
    }
}
